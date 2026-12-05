package com.felix.faze

import android.media.AudioManager
import org.junit.Assert.assertEquals
import org.junit.Test

class BeepGuardTest {
    @Test
    fun musicIsOnlyMutedWhenNothingIsPlaying() {
        assertEquals(listOf(AudioManager.STREAM_NOTIFICATION, AudioManager.STREAM_SYSTEM, AudioManager.STREAM_MUSIC), BeepGuard.streams(false))
        assertEquals(listOf(AudioManager.STREAM_NOTIFICATION, AudioManager.STREAM_SYSTEM), BeepGuard.streams(true))
    }
}
