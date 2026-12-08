package com.barnabas.absorb.wear.update

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import com.barnabas.absorb.wear.MainActivity
import com.barnabas.absorb.wear.R
import com.barnabas.absorb.wear.playback.PlaybackManager
import com.barnabas.absorb.wear.sync.PlayerCommandClient
import com.barnabas.absorb.wear.sync.WearPaths
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Keeps a sideloaded watch app on the phone app's build, once "Auto update"
 * is turned on in the watch's settings. The phone names its build and where
 * that build's watch APK is ([WearPaths.APP_UPDATE]); the watch downloads it
 * and installs it over itself. Only the GitHub build asks for the install
 * permission, so the Play and dev builds never show the setting and tell the
 * phone they can't.
 *
 * Wear OS has no screen for the "install unknown apps" permission, so it is
 * granted once over adb: `appops set <package> REQUEST_INSTALL_PACKAGES allow`.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
object WatchUpdate {
    private const val TAG = "WatchUpdate"
    private const val PREFS = "watch_update"
    private const val KEY_OFFER = "offer"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_NOTICED = "noticed"
    private const val KEY_FAILED_CODE = "failedCode"
    private const val KEY_FAILED_AT = "failedAt"
    private const val KEY_INSTALLING = "installing"
    private const val RETRY_AFTER_MS = 6 * 60 * 60 * 1000L
    private const val MAX_BYTES = 200L * 1024 * 1024
    private const val CHANNEL_ID = "updates"
    private const val NOTIFICATION_ID = 4711
    const val ACTION_RESULT = "com.barnabas.absorb.wear.update.RESULT"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val running = AtomicBoolean(false)
    private lateinit var appContext: Context
    private lateinit var prefs: SharedPreferences

    private val _enabled = MutableStateFlow(false)
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()

    /** Whether the watch lets this app install updates. */
    private val _allowed = MutableStateFlow(false)
    val allowed: StateFlow<Boolean> = _allowed.asStateFlow()

    /** Where a check or an update stands, for the settings page. Null
     *  before anything has been looked at. */
    private val _status = MutableStateFlow<String?>(null)
    val status: StateFlow<String?> = _status.asStateFlow()

    /** Said once when the phone and the watch are on different builds and
     *  nothing here is going to fix it. */
    private val _notice = MutableStateFlow<String?>(null)
    val notice: StateFlow<String?> = _notice.asStateFlow()

    /** A check asked for by hand installs what it finds, switch or not. */
    @Volatile
    private var asked = false

    /** Whether this build can update itself at all, which decides if the
     *  setting is shown. */
    val available: Boolean get() = ::appContext.isInitialized && canUpdate()

    /** What grants the permission, typed on a computer the watch is
     *  connected to over adb. */
    val allowCommand: String
        get() = "adb shell appops set ${appContext.packageName} REQUEST_INSTALL_PACKAGES allow"

    fun setEnabled(on: Boolean) {
        prefs.edit().putBoolean(KEY_ENABLED, on).apply()
        _enabled.value = on
        scope.launch {
            report()
            attempt()
            lookForMismatch()
        }
    }

    /** Asks the phone which build it is on, and updates to it when it is
     *  newer. The phone answers with an offer ([onOffer]). */
    fun check() {
        if (!::appContext.isInitialized) return
        asked = true
        _status.value = "Asking the phone"
        scope.launch {
            report()
            val sent = PlayerCommandClient(appContext).checkUpdate()
            if (!sent) {
                asked = false
                _status.value = "Phone not reachable"
                return@launch
            }
            delay(20_000)
            if (asked && _status.value == "Asking the phone") {
                asked = false
                _status.value = "No answer from the phone"
            }
        }
    }

    fun dismissNotice() {
        _notice.value = null
    }

    private fun watchBuild(): Long = (installedCode() - 1_000_000) / 10

    /** Shows the notice once for each pairing of builds that don't match. */
    private fun lookForMismatch() {
        val offer = prefs.getString(KEY_OFFER, null)?.let { runCatching { JSONObject(it) }.getOrNull() } ?: return
        val phone = offer.optLong("build")
        val watch = try {
            watchBuild()
        } catch (e: Exception) {
            return
        }
        if (phone <= 0 || watch <= 0 || phone == watch) {
            _notice.value = null
            return
        }
        val behind = watch < phone
        // On its way already: nothing to tell.
        if (behind && _enabled.value && allowedNow() && offer.optString("url").isNotEmpty()) return
        val pair = "$phone:$watch:${_enabled.value}"
        if (prefs.getString(KEY_NOTICED, null) == pair) return
        prefs.edit().putString(KEY_NOTICED, pair).apply()
        _notice.value = when {
            !behind -> "Absorb on the phone is older than on this watch. Update it on the phone."
            !_enabled.value -> "Absorb on the phone is newer than on this watch. Turn on Auto update in Settings to keep up."
            !allowedNow() -> "Absorb on the phone is newer than on this watch. Auto update still needs permission, see Settings."
            else -> "Absorb on the phone is newer than on this watch, and the new watch app isn't out yet."
        }
    }

    /** Looks again at whether the permission has been granted. */
    fun refresh() {
        if (!::appContext.isInitialized) return
        val before = _allowed.value
        _allowed.value = allowedNow()
        if (_allowed.value != before) {
            scope.launch {
                report()
                attempt()
            }
        }
    }

    private fun allowedNow(): Boolean = canUpdate() && appContext.packageManager.canRequestPackageInstalls()

    fun init(context: Context) {
        attach(context)
        scope.launch {
            report()
            attempt()
            lookForMismatch()
        }
    }

    private fun attach(context: Context) {
        if (::appContext.isInitialized) return
        appContext = context.applicationContext
        prefs = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        _enabled.value = prefs.getBoolean(KEY_ENABLED, false)
        _allowed.value = allowedNow()
    }

    /** Whether this build may install packages at all. */
    private fun canUpdate(): Boolean = try {
        appContext.packageManager
            .getPackageInfo(appContext.packageName, PackageManager.GET_PERMISSIONS)
            .requestedPermissions
            ?.contains(Manifest.permission.REQUEST_INSTALL_PACKAGES) == true
    } catch (e: Exception) {
        false
    }

    private fun installedCode(): Long =
        appContext.packageManager.getPackageInfo(appContext.packageName, 0).longVersionCode

    /** The phone's offer: JSON `{"build":n,"versionName":"..","url":".."}`. */
    fun onOffer(context: Context, payload: ByteArray) {
        attach(context)
        prefs.edit().putString(KEY_OFFER, payload.decodeToString()).apply()
        scope.launch {
            report()
            attempt()
            lookForMismatch()
        }
    }

    /** Tells the phone which build this is and whether it can update itself,
     *  so the phone's setting can say what is missing. */
    private suspend fun report() {
        val payload = try {
            JSONObject()
                .put("versionCode", installedCode())
                .put("canUpdate", canUpdate())
                .put("enabled", _enabled.value)
                .put("allowed", allowedNow())
                .put("packageName", appContext.packageName)
                .toString()
        } catch (e: Exception) {
            Log.w(TAG, "could not describe this build", e)
            return
        }
        val request = PutDataMapRequest.create(WearPaths.WATCH_APP).apply {
            dataMap.putByteArray("payload", payload.toByteArray(Charsets.UTF_8))
            dataMap.putLong("issuedAt", System.currentTimeMillis())
        }.asPutDataRequest()
        try {
            Wearable.getDataClient(appContext).putDataItem(request).await()
        } catch (e: Exception) {
            Log.w(TAG, "build not reported to the phone", e)
        }
    }

    private fun playingHere(): Boolean = PlaybackManager.uiState.value.isPlaying

    private suspend fun attempt() {
        if (!running.compareAndSet(false, true)) return
        try {
            val byHand = asked
            asked = false
            if (!_enabled.value && !byHand) return
            val offer = prefs.getString(KEY_OFFER, null)?.let { runCatching { JSONObject(it) }.getOrNull() } ?: return
            val url = offer.optString("url")
            val build = offer.optLong("build")
            if (build <= 0) return
            // The watch's version code is a million plus the phone build
            // times ten, plus a revision for watch-only rebuilds.
            val wanted = 1_000_000 + build * 10
            val installed = installedCode()
            if (installed >= wanted) {
                if (byHand) _status.value = if (installed - wanted < 10) "Up to date" else "Newer than the phone"
                return
            }
            if (url.isEmpty()) {
                if (byHand) _status.value = "The new watch app isn't out yet"
                return
            }
            _allowed.value = allowedNow()
            if (!_allowed.value) {
                if (byHand) _status.value = "Needs permission"
                return
            }
            if (!byHand &&
                prefs.getLong(KEY_FAILED_CODE, 0) == wanted &&
                System.currentTimeMillis() - prefs.getLong(KEY_FAILED_AT, 0) < RETRY_AFTER_MS
            ) {
                return
            }
            // Installing closes the app, which would stop a book mid-sentence.
            if (playingHere()) {
                if (byHand) _status.value = "Waiting for the book to stop"
                return
            }
            _status.value = "Downloading"

            val file = File(appContext.cacheDir, "absorb-update.apk")
            try {
                download(url, file)
                val archive = appContext.packageManager.getPackageArchiveInfo(file.path, 0)
                if (archive == null || archive.packageName != appContext.packageName) {
                    throw IllegalStateException("downloaded file is not this app")
                }
                if (archive.longVersionCode <= installed) {
                    throw IllegalStateException("downloaded build ${archive.longVersionCode} is not newer than $installed")
                }
                if (playingHere()) {
                    file.delete()
                    _status.value = "Waiting for the book to stop"
                    return
                }
                _status.value = "Installing"
                prefs.edit().putLong(KEY_INSTALLING, archive.longVersionCode).apply()
                install(file)
                Log.i(TAG, "handed build ${archive.longVersionCode} to the installer")
            } catch (e: Exception) {
                Log.w(TAG, "update to build $build did not go through", e)
                file.delete()
                failed(wanted)
                _status.value = "Couldn't update"
            }
        } finally {
            running.set(false)
        }
    }

    private fun failed(code: Long) {
        prefs.edit()
            .putLong(KEY_FAILED_CODE, code)
            .putLong(KEY_FAILED_AT, System.currentTimeMillis())
            .remove(KEY_INSTALLING)
            .apply()
    }

    private fun download(url: String, into: File) {
        var address = URL(url)
        var hops = 0
        while (true) {
            if (address.protocol != "https") throw IllegalStateException("update is not served over https")
            val connection = address.openConnection() as HttpURLConnection
            try {
                connection.connectTimeout = 15_000
                connection.readTimeout = 30_000
                connection.instanceFollowRedirects = false
                val code = connection.responseCode
                if (code in 300..399) {
                    val next = connection.getHeaderField("Location")
                    if (next == null || ++hops > 5) throw IllegalStateException("update download was redirected too often")
                    address = URL(address, next)
                    continue
                }
                if (code != 200) throw IllegalStateException("update download answered $code")
                var total = 0L
                connection.inputStream.use { input ->
                    into.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            total += read
                            if (total > MAX_BYTES) throw IllegalStateException("update download is too large")
                            output.write(buffer, 0, read)
                        }
                    }
                }
                return
            } finally {
                connection.disconnect()
            }
        }
    }

    private fun install(file: File) {
        val installer = appContext.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        params.setAppPackageName(appContext.packageName)
        params.setSize(file.length())
        if (Build.VERSION.SDK_INT >= 31) {
            params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val id = installer.createSession(params)
        installer.openSession(id).use { session ->
            session.openWrite("update", 0, file.length()).use { out ->
                file.inputStream().use { it.copyTo(out) }
                session.fsync(out)
            }
            val result = Intent(appContext, WatchUpdateReceiver::class.java).setAction(ACTION_RESULT)
            val pending = PendingIntent.getBroadcast(
                appContext,
                id,
                result,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
            )
            session.commit(pending.intentSender)
        }
    }

    /** The installer's answer to [install]. Where the watch still wants a
     *  tap, a notification opens its prompt. */
    fun onResult(context: Context, intent: Intent) {
        attach(context)
        when (val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, Int.MIN_VALUE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT) ?: return
                val open = PendingIntent.getActivity(
                    appContext,
                    0,
                    confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
                notify(
                    appContext.getString(R.string.update_ready_title),
                    appContext.getString(R.string.update_ready_text),
                    open,
                )
            }
            PackageInstaller.STATUS_SUCCESS -> Unit
            else -> {
                Log.w(TAG, "installer said no ($status): ${intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)}")
                _status.value = "Couldn't update"
                File(appContext.cacheDir, "absorb-update.apk").delete()
                failed(prefs.getLong(KEY_INSTALLING, 0))
            }
        }
    }

    /** Runs in the new build right after an update, however it got there. */
    fun onReplaced(context: Context, done: () -> Unit) {
        attach(context)
        File(appContext.cacheDir, "absorb-update.apk").delete()
        val ours = prefs.getLong(KEY_INSTALLING, 0) != 0L
        prefs.edit().remove(KEY_INSTALLING).remove(KEY_FAILED_CODE).remove(KEY_FAILED_AT).apply()
        if (ours) {
            val version = try {
                appContext.packageManager.getPackageInfo(appContext.packageName, 0).versionName
            } catch (e: Exception) {
                null
            }
            val open = PendingIntent.getActivity(
                appContext,
                0,
                Intent(appContext, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE,
            )
            notify(
                appContext.getString(R.string.update_done_title),
                if (version == null) "" else appContext.getString(R.string.update_done_text, version),
                open,
            )
        }
        scope.launch {
            try {
                report()
            } finally {
                done()
            }
        }
    }

    private fun notify(title: String, text: String, open: PendingIntent) {
        try {
            val manager = appContext.getSystemService(NotificationManager::class.java)
            if (manager.getNotificationChannel(CHANNEL_ID) == null) {
                manager.createNotificationChannel(
                    NotificationChannel(
                        CHANNEL_ID,
                        appContext.getString(R.string.updates_channel_name),
                        NotificationManager.IMPORTANCE_DEFAULT,
                    ),
                )
            }
            manager.notify(
                NOTIFICATION_ID,
                NotificationCompat.Builder(appContext, CHANNEL_ID)
                    .setSmallIcon(R.mipmap.ic_launcher)
                    .setContentTitle(title)
                    .setContentText(text)
                    .setContentIntent(open)
                    .setAutoCancel(true)
                    .build(),
            )
        } catch (e: Exception) {
            Log.w(TAG, "update notice not shown", e)
        }
    }
}

/** Hears the installer's answer and the system's word that the app was
 *  replaced. Declared only in the GitHub build's manifest. */
class WatchUpdateReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            WatchUpdate.ACTION_RESULT -> WatchUpdate.onResult(context, intent)
            Intent.ACTION_MY_PACKAGE_REPLACED -> {
                val pending = goAsync()
                WatchUpdate.onReplaced(context) { pending.finish() }
            }
        }
    }
}
