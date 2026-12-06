package com.felix.faze

import org.junit.Assert.assertTrue
import org.junit.Test

class DiagnoseTest {
    @Test fun exitCodesBecomeReasons() {
        assertTrue(Diagnose.explain("exit code 0\nversion: 1").startsWith("runs fine"))
        assertTrue(Diagnose.explain("exit code 132").contains("illegal instruction"))
        assertTrue(Diagnose.explain("exit code 126").contains("refused"))
        assertTrue(Diagnose.explain("exit code 127").contains("not found"))
        assertTrue(Diagnose.explain("nothing").startsWith("no result"))
    }
    @Test fun githubClientIdIsBuiltIn() { assertTrue(GITHUB_CLIENT_ID.startsWith("Iv")) }
}
