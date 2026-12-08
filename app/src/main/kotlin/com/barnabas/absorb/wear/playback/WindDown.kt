package com.barnabas.absorb.wear.playback

import android.media.AudioAttributes
import android.media.MediaPlayer
import android.util.Log
import com.barnabas.absorb.wear.R
import com.barnabas.absorb.wear.auth.CredentialStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The sleep wind down for a book playing on the watch, set like the
 * phone's: the chime, the volume eased down over the wind down length,
 * then a pause. When play stops some other way first nothing more
 * happens, and the volume always goes back afterwards.
 */
object WindDown {
    private const val TAG = "AbsorbWearSleep"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var job: Job? = null

    val running: Boolean get() = job?.isActive == true

    /** The wind down length in the settings, in millis; none when both
     *  the fade and the chime are off, as on the phone. */
    val lengthMs: Long
        get() {
            val s = PlaybackManager.settings
            if (!s.sleepFadeOut && !s.sleepChime) return 0L
            return s.sleepFadeSec.coerceAtLeast(0) * 1000L
        }

    /** Winds down over [durationMs], pauses, then calls [onPaused]. */
    fun start(durationMs: Long = lengthMs, onPaused: () -> Unit = {}) {
        job?.cancel()
        val s = PlaybackManager.settings
        val mine = scope.launch {
            val startVolume = PlaybackManager.volume
            try {
                Log.i(TAG, "winding down over ${durationMs / 1000}s (fade ${s.sleepFadeOut}, chime ${s.sleepChime})")
                if (s.sleepChime) chime(s.sleepChimeVolume)
                val began = System.currentTimeMillis()
                while (true) {
                    if (!PlaybackManager.uiState.value.isPlaying) {
                        Log.i(TAG, "play stopped during the wind down")
                        return@launch
                    }
                    val left = durationMs - (System.currentTimeMillis() - began)
                    if (left <= 0L) break
                    if (s.sleepFadeOut) PlaybackManager.volume = startVolume * left / durationMs
                    delay(250)
                }
                PlaybackManager.pause()
                // Let the pause land before the volume comes back up.
                delay(400)
                Log.i(TAG, "wind down done, paused")
                onPaused()
            } finally {
                PlaybackManager.volume = startVolume
            }
        }
        job = mine
        mine.invokeOnCompletion { if (job === mine) job = null }
    }

    /** Stops a wind down under way and puts the volume back. */
    fun cancel() {
        job?.cancel()
        job = null
    }

    private fun chime(volume: Double) {
        try {
            val player = MediaPlayer.create(
                CredentialStore.applicationContext,
                R.raw.bell,
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build(),
                0,
            ) ?: return
            // The phone's slider runs 0.5 to 3; full here is its top.
            val v = (volume / 3.0).toFloat().coerceIn(0.05f, 1f)
            player.setVolume(v, v)
            player.setOnCompletionListener { it.release() }
            player.start()
        } catch (e: Exception) {
            Log.w(TAG, "chime failed", e)
        }
    }
}
