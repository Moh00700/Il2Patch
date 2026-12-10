package app.il2patch

import org.junit.Assert.*
import org.junit.Test

class BatchReportTest {
    private val ok = """
        line 3: would patch 0x11FA3C4  08 00 44 39 68 00 00 34 -> 00 00 80 52 C0 03 5F D6
        line 5: already applied at 0x11FA3A4
        Check OK: 2 patch(es) would be applied. Tap Apply list to apply them.
    """.trimIndent()

    @Test fun parsesPatchSkipAndVerdict() {
        val p = BatchReport.parse(ok)
        assertEquals(1, p.patches); assertEquals(1, p.skipped); assertEquals(0, p.errors)
        assertTrue(p.verdictOk); assertTrue(p.verdict!!.startsWith("Check OK"))
        val r = p.rows[0]
        assertEquals(3, r.line); assertEquals("0x11FA3C4", r.addr)
        assertEquals("08 00 44 39 68 00 00 34", r.old); assertEquals("00 00 80 52 C0 03 5F D6", r.new)
        assertFalse(r.applied)
    }
    @Test fun appliedRowsAreMarked() {
        val p = BatchReport.parse("line 1: patch 0x10  00 00 -> 01 02\nApplied 1 patch(es).")
        assertTrue(p.rows[0].applied); assertTrue(p.verdictOk)
    }
    @Test fun errorsAndFailureVerdict() {
        val p = BatchReport.parse("ERR line 4: pattern not found\nERR line 2: missing ':'\nERR something odd\nNothing applied: 3 error(s).")
        assertEquals(3, p.errors); assertFalse(p.verdictOk)
        assertEquals(0, p.rows[2].line); assertEquals("something odd", p.rows[2].msg)
        assertEquals(listOf(2, 4, 0).sorted(), BatchReport.sorted(p.rows).map { it.line }.sorted())
        assertEquals(BatchReport.Kind.ERROR, BatchReport.sorted(p.rows)[0].kind)
    }
    @Test fun errorsSortFirst() {
        val p = BatchReport.parse("line 1: would patch 0x10  00 -> 01\nERR line 2: bad\nline 3: already applied at 0x20")
        assertEquals(listOf(2, 1, 3), BatchReport.sorted(p.rows).map { it.line })
    }
    @Test fun emptyAndNothingYet() {
        val p = BatchReport.parse("Nothing yet.")
        assertTrue(p.rows.isEmpty()); assertNull(p.verdict); assertEquals(listOf("Nothing yet."), p.other)
    }
}
