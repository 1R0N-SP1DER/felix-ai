package com.felix.faze

import org.junit.Assert.assertEquals
import org.junit.Test

class DownloadsTextTest {
    @Test fun percentAndBytes() {
        assertEquals(50, DownloadsText.percent(50, 100))
        assertEquals(0, DownloadsText.percent(5, 0))
        assertEquals("1.5 GB", DownloadsText.bytes(1_500_000_000L))
        assertEquals("700 MB", DownloadsText.bytes(700_000_000L))
        assertEquals("2.5 MB/s", DownloadsText.speed(2_500_000L))
    }
    @Test fun eta() {
        assertEquals(-1L, DownloadsText.etaSeconds(10, 100, 0))
        assertEquals(90L, DownloadsText.etaSeconds(10, 100, 1))
        assertEquals("1 min left", DownloadsText.eta(90))
        assertEquals("30s left", DownloadsText.eta(30))
        assertEquals("1 h 1 min left", DownloadsText.eta(3700))
        assertEquals("", DownloadsText.eta(-1))
    }
    @Test fun summary() {
        assertEquals("Nothing downloading", DownloadsText.summary(0, 0, 0, 0))
        assertEquals("2 downloading at 3.0 MB/s  ·  1 paused", DownloadsText.summary(2, 1, 0, 3_000_000))
        assertEquals("1 failed", DownloadsText.summary(0, 0, 1, 0))
    }
}
