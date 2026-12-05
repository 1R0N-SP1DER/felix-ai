package com.felix.faze

import android.content.Context
import android.media.AudioManager
import android.os.Handler
import android.os.Looper

/**
 * Android's speech recogniser plays a little beep each time it starts or stops listening. Muting the sound streams for the moment
 * around those calls silences it. Music is left alone while something is playing, and everything is put back right afterwards.
 */
class BeepGuard(context: Context) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private val muted = ArrayList<Int>()
    private val restore = Runnable { unmute() }

    /** Silence the beep streams for [ms] milliseconds (main thread). Calling it again extends the quiet. */
    fun hush(ms: Long = 900) {
        val am = audio ?: return
        main.removeCallbacks(restore)
        for (s in streams(am.isMusicActive)) {
            if (s in muted) continue
            try {
                if (!am.isStreamMute(s)) { am.adjustStreamVolume(s, AudioManager.ADJUST_MUTE, 0); muted.add(s) }
            } catch (e: Exception) { /* Do Not Disturb can refuse to touch some streams: the beep is then the lesser problem */ }
        }
        main.postDelayed(restore, ms)
    }

    /** Put the sound back now (and when live dictation ends). */
    fun unmute() {
        main.removeCallbacks(restore)
        val am = audio ?: return
        for (s in muted) try { am.adjustStreamVolume(s, AudioManager.ADJUST_UNMUTE, 0) } catch (e: Exception) { }
        muted.clear()
    }

    companion object {
        /** The recogniser's beep comes out of the notification, system or music stream depending on the phone; the music one is skipped while music plays. */
        fun streams(musicActive: Boolean): List<Int> =
            listOf(AudioManager.STREAM_NOTIFICATION, AudioManager.STREAM_SYSTEM) + if (musicActive) emptyList() else listOf(AudioManager.STREAM_MUSIC)
    }
}
