package com.barnabas.absorb.wear.download

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import com.barnabas.absorb.wear.playback.PlaybackManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * A kept book is taken off the watch once it is finished playing here. On
 * when the phone has "Delete finished downloads" on (while the watch follows
 * the phone's settings), or when it is turned on for the watch alone.
 */
object DeleteFinished {
    private const val TAG = "AbsorbWearDownload"
    private const val PREFS = "absorb_wear_delete_finished"
    private const val KEY_OWN = "own"
    private const val KEY_PHONE = "phone"

    private var prefs: SharedPreferences? = null

    private val _own = MutableStateFlow(false)
    val own: StateFlow<Boolean> = _own.asStateFlow()
    private val _phone = MutableStateFlow(false)
    val phone: StateFlow<Boolean> = _phone.asStateFlow()

    fun init(context: Context) {
        if (prefs != null) return
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs = p
        _own.value = p.getBoolean(KEY_OWN, false)
        _phone.value = p.getBoolean(KEY_PHONE, false)
    }

    fun setOwn(on: Boolean) {
        _own.value = on
        prefs?.edit()?.putBoolean(KEY_OWN, on)?.apply()
    }

    fun adoptPhone(on: Boolean) {
        if (_phone.value == on) return
        _phone.value = on
        prefs?.edit()?.putBoolean(KEY_PHONE, on)?.apply()
    }

    val active: Boolean
        get() = _own.value || (PlaybackManager.followPhone.value && _phone.value)

    /** The book filed under [key] just played to its end on the watch. */
    fun onFinished(key: String) {
        if (!active || DownloadStore[key] == null) return
        Log.i(TAG, "deleting $key from the watch, it was finished")
        BookDownloads.remove(key)
    }
}
