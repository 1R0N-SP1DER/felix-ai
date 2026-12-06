package com.felix.faze

import org.junit.Assert.assertEquals
import org.junit.Test

class EnginePickTest {
    @Test fun autoUsesTheSpeedTestResultAndFallsBackToCpu() {
        assertEquals("cpu", EnginePick.choose("auto", "", true, false))
        assertEquals("gpu", EnginePick.choose("auto", "gpu", true, false))
        assertEquals("cpu", EnginePick.choose("auto", "cpu", true, false))
    }

    @Test fun aChosenModeIsHonouredUnlessTheGpuIsMissingOrBroken() {
        assertEquals("gpu", EnginePick.choose("gpu", "cpu", true, false))
        assertEquals("cpu", EnginePick.choose("cpu", "gpu", true, false))
        assertEquals("cpu", EnginePick.choose("gpu", "gpu", false, false))
        assertEquals("cpu", EnginePick.choose("gpu", "gpu", true, true))
    }

    @Test fun theServersSpeedIsReadAndTheFasterOneWins() {
        assertEquals(7.5, EnginePick.parseSpeed("""{"content":"x","timings":{"predicted_per_second":7.5,"prompt_per_second":40}}"""), 0.001)
        assertEquals(0.0, EnginePick.parseSpeed("nonsense"), 0.0)
        assertEquals("gpu", EnginePick.fastest(7.0, 7.4))
        assertEquals("cpu", EnginePick.fastest(7.0, 7.0))
        assertEquals("cpu", EnginePick.fastest(7.0, 0.0))
        assertEquals("CPU: 7.0 tokens a second, GPU: 4.5. Using the CPU.", EnginePick.summary(7.0, 4.5))
    }
}
