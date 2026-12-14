package app.il2patch

import org.junit.Assert.*
import org.junit.Test

class SafetyTest {
    private val mb = 1L shl 20
    @Test fun loadEstimates() {
        assertEquals(0, SpaceCheck.forLoad(0, true, false))
        assertEquals(500 * mb + 256 * mb, SpaceCheck.forLoad(500 * mb, true, false))
        assertEquals(2000 * mb + 128 * mb, SpaceCheck.forLoad(1000 * mb, false, true))
        assertEquals(100 * mb + 64 * mb, SpaceCheck.forLoad(100 * mb, false, false))
    }
    @Test fun buildEstimateUsesBundleWhenPresent() {
        assertEquals(300 * mb + 128 * mb, SpaceCheck.forBuild(100 * mb, 0))
        assertEquals(600 * mb + 128 * mb, SpaceCheck.forBuild(100 * mb, 200 * mb))
    }
    @Test fun problemOnlyWhenShort() {
        assertNull(SpaceCheck.problem(100 * mb, 100 * mb, "load"))
        assertNull(SpaceCheck.problem(0, 0, "load"))
        val m = SpaceCheck.problem(3L shl 30, 500 * mb, "build the APK")!!
        assertTrue(m.contains("3.0 GB")); assertTrue(m.contains("500 MB")); assertTrue(m.contains("build the APK"))
    }
    @Test fun crashEntryHasHeaderAndCause() {
        val e = CrashLog.entry("2026-12-14 20:00:00", "1.0.9", "Pixel 8 (API 34)", "main", RuntimeException("boom", IllegalStateException("inner")))
        assertTrue(e.startsWith("=== 2026-12-14 20:00:00  v1.0.9")); assertTrue(e.contains("RuntimeException: boom")); assertTrue(e.contains("Caused by: java.lang.IllegalStateException: inner"))
    }
    @Test fun logIsCappedAtEntryBoundary() {
        var log = ""
        for (i in 1..200) log = CrashLog.append(log, "=== entry $i ===\n" + "x".repeat(300), 5000)
        assertTrue(log.length <= 5000)
        assertTrue(log.startsWith("=== entry"))
        assertTrue(log.contains("=== entry 200 ==="))
        assertFalse(log.contains("=== entry 1 ==="))
    }
}
