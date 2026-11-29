package com.felix.faze

import org.junit.Assert.assertEquals
import org.junit.Test

class A11yAccessTest {
    @Test fun addsOurServiceToAnEmptyList() {
        assertEquals(A11yAccess.SERVICE, A11yAccess.merged(null))
        assertEquals(A11yAccess.SERVICE, A11yAccess.merged("null"))
        assertEquals(A11yAccess.SERVICE, A11yAccess.merged(""))
    }

    @Test fun keepsOtherServices() {
        assertEquals("a/b:" + A11yAccess.SERVICE, A11yAccess.merged("a/b"))
    }

    @Test fun doesNotAddItTwice() {
        val on = "a/b:" + A11yAccess.SERVICE
        assertEquals(on, A11yAccess.merged(on))
        assertEquals("com.felix.faze/.FazeAccessibilityService", A11yAccess.merged("com.felix.faze/.FazeAccessibilityService"))
    }
}
