package com.barnabas.absorb.wear.download

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.util.Log
import androidx.media3.common.util.UnstableApi
import com.barnabas.absorb.wear.api.InProgressItem
import com.barnabas.absorb.wear.auth.CredentialStore
import com.barnabas.absorb.wear.playback.PlaybackManager
import com.barnabas.absorb.wear.player.PlayerState
import com.barnabas.absorb.wear.sync.PlayerSyncService
import com.barnabas.absorb.wear.sync.WearPaths
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import org.json.JSONObject

/**
 * Keeps books on the watch without being asked: the ones Absorb has
 * downloaded on the phone, and any book that gets played, here or on the
 * phone. Off unless turned on in Settings.
 *
 * A book taken off the watch by hand is left off: it is remembered until the
 * phone no longer has it, and a played book is only fetched when it becomes
 * the playing book, not every time it carries on.
 */
@UnstableApi
object AutoDownload {
    private const val TAG = "AbsorbWearDownload"
    private const val PREFS = "absorb_wear_auto_download"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_PHONE = "phone_downloads"
    private const val KEY_PLAYED = "played"
    private const val KEY_DECLINED = "declined"
    private const val KEY_LAST_PLAYED = "last_played"
    private const val KEY_PHONE_LIST = "phone_list"

    /** One book or episode the phone has downloaded. */
    data class PhoneBook(val itemId: String, val episodeId: String?, val title: String?, val author: String?) {
        val key: String get() = keepKey(itemId, episodeId)
    }

    private var prefs: SharedPreferences? = null
    private lateinit var appContext: Context
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val starting = Mutex()

    /** Set once the kept books are read and the download manager is up;
     *  nothing is fetched before then. */
    @Volatile
    private var ready = false

    /** Books that could not be started this run, so a list that keeps
     *  arriving does not keep asking the server for them. */
    private val failed = HashSet<String>()

    private val _enabled = MutableStateFlow(false)
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()
    private val _phoneDownloads = MutableStateFlow(true)
    val phoneDownloads: StateFlow<Boolean> = _phoneDownloads.asStateFlow()
    private val _played = MutableStateFlow(true)
    val played: StateFlow<Boolean> = _played.asStateFlow()

    fun init(context: Context) {
        if (prefs != null) return
        appContext = context.applicationContext
        val p = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs = p
        _enabled.value = p.getBoolean(KEY_ENABLED, false)
        _phoneDownloads.value = p.getBoolean(KEY_PHONE, true)
        _played.value = p.getBoolean(KEY_PLAYED, true)
        // The watch's own player: a book counts as played once it is playing.
        scope.launch {
            PlaybackManager.uiState
                .map { if (it.isPlaying && it.itemId != null) it else null }
                .distinctUntilChanged { a, b -> a?.itemId == b?.itemId && a?.episodeId == b?.episodeId }
                .collect { s -> if (s != null) onPlayed(s.itemId!!, s.episodeId, s.title, s.author) }
        }
    }

    /** The downloads are loaded: fetch whatever the phone listed meanwhile. */
    fun onDownloadsReady() {
        ready = true
        scope.launch { catchUp() }
    }

    fun setEnabled(on: Boolean) {
        _enabled.value = on
        prefs?.edit()?.putBoolean(KEY_ENABLED, on)?.apply()
        if (on) scope.launch { catchUp() }
    }

    fun setPhoneDownloads(on: Boolean) {
        _phoneDownloads.value = on
        prefs?.edit()?.putBoolean(KEY_PHONE, on)?.apply()
        if (on) scope.launch { catchUp() }
    }

    fun setPlayed(on: Boolean) {
        _played.value = on
        prefs?.edit()?.putBoolean(KEY_PLAYED, on)?.apply()
    }

    /** The phone's list as it last arrived, then whatever it has now. */
    private suspend fun catchUp() {
        if (!ready || !_enabled.value || !_phoneDownloads.value) return
        val items = try {
            val uri = Uri.Builder().scheme("wear").authority("*").path(WearPaths.PLAYER_DOWNLOADS).build()
            Wearable.getDataClient(appContext).getDataItems(uri).await()
        } catch (e: Exception) {
            Log.w(TAG, "could not read the phone's downloads", e)
            null
        }
        var read = false
        if (items != null) {
            try {
                for (item in items) {
                    val payload = DataMapItem.fromDataItem(item).dataMap.getByteArray(PlayerSyncService.KEY_PAYLOAD) ?: continue
                    onPhoneDownloads(payload)
                    read = true
                    break
                }
            } finally {
                items.release()
            }
        }
        if (!read) syncPhoneList()
    }

    /** The phone's downloads changed, or arrived for the first time. */
    fun onPhoneDownloads(payload: ByteArray) {
        val raw = payload.decodeToString()
        if (parse(raw) == null) return
        prefs?.edit()?.putString(KEY_PHONE_LIST, raw)?.apply()
        scope.launch { syncPhoneList() }
    }

    private suspend fun syncPhoneList() {
        if (!ready || !_enabled.value || !_phoneDownloads.value) return
        val creds = CredentialStore.credentials.value ?: return
        val (server, books) = parse(prefs?.getString(KEY_PHONE_LIST, null) ?: return) ?: return
        if (server.isNotEmpty() && !sameServer(server, creds.serverUrl)) {
            Log.i(TAG, "the phone's downloads are for another server; not fetching them")
            return
        }
        // A book the phone let go of may be fetched again if it comes back.
        val onPhone = books.map { it.key }.toSet()
        val declined = declined()
        val still = declined.intersect(onPhone)
        if (still.size != declined.size) saveDeclined(still)
        for (book in books) {
            if (book.key in still) continue
            fetch(book.itemId, book.episodeId, book.title, book.author, "downloaded on the phone")
        }
    }

    /** Each state the phone pushes: its playing book is one that is played. */
    fun onPhoneState(state: PlayerState) {
        if (!state.hasBook || !state.isPlaying) return
        val itemId = state.itemId ?: return
        onPlayed(itemId, state.episodeId, state.title, state.author)
    }

    private fun onPlayed(itemId: String, episodeId: String?, title: String?, author: String?) {
        val p = prefs ?: return
        if (!ready) return
        val key = keepKey(itemId, episodeId)
        if (p.getString(KEY_LAST_PLAYED, null) == key) return
        p.edit().putString(KEY_LAST_PLAYED, key).apply()
        if (!_enabled.value || !_played.value) return
        scope.launch { fetch(itemId, episodeId, title, author, "played") }
    }

    /** The user took [key] off the watch; it stays off. */
    fun onRemovedByHand(key: String) {
        saveDeclined(declined() + key)
    }

    /** The user asked for [key] themselves, so it is wanted again. */
    fun onKeptByHand(key: String) {
        val declined = declined()
        if (key in declined) saveDeclined(declined - key)
    }

    private suspend fun fetch(itemId: String, episodeId: String?, title: String?, author: String?, why: String) {
        val key = keepKey(itemId, episodeId)
        starting.withLock {
            if (DownloadStore[key] != null || key in failed) return
            val creds = CredentialStore.credentials.value ?: return
            val item = InProgressItem(
                id = itemId,
                media = InProgressItem.Media(
                    metadata = InProgressItem.Metadata(
                        title = if (episodeId == null) title else author,
                        authorName = if (episodeId == null) author else null,
                    ),
                ),
                recentEpisode = episodeId?.let { InProgressItem.RecentEpisode(id = it, title = title) },
            )
            Log.i(TAG, "keeping $key on its own: $why")
            val error = BookDownloads.start(creds, item, byHand = false)
            if (error != null) {
                failed += key
                Log.w(TAG, "could not keep $key: $error")
            }
        }
    }

    private fun declined(): Set<String> = prefs?.getStringSet(KEY_DECLINED, null)?.toSet() ?: emptySet()

    private fun saveDeclined(keys: Set<String>) {
        prefs?.edit()?.putStringSet(KEY_DECLINED, keys)?.apply()
    }

    private fun sameServer(a: String, b: String) = a.trimEnd('/').equals(b.trimEnd('/'), ignoreCase = true)

    /** `{"serverUrl":"..","items":[{"itemId","episodeId","title","author"}]}` */
    private fun parse(raw: String): Pair<String, List<PhoneBook>>? = try {
        val obj = JSONObject(raw)
        val arr = obj.optJSONArray("items")
        val list = ArrayList<PhoneBook>(arr?.length() ?: 0)
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val id = o.optString("itemId")
                if (id.isBlank()) continue
                list += PhoneBook(
                    itemId = id,
                    episodeId = o.optString("episodeId").ifBlank { null },
                    title = o.optString("title").ifBlank { null },
                    author = o.optString("author").ifBlank { null },
                )
            }
        }
        obj.optString("serverUrl") to list
    } catch (e: Exception) {
        Log.w(TAG, "the phone's downloads were unreadable", e)
        null
    }
}
