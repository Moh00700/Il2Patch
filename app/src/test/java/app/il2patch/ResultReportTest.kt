package app.il2patch

import org.junit.Assert.*
import org.junit.Test

class ResultReportTest {
    @Test fun emptyStates() {
        assertEquals("Nothing yet.", ResultReport.parse("Nothing yet.").message)
        assertEquals("No matches.", ResultReport.parse("No matches.").message)
        assertTrue(ResultReport.parse("Nothing yet.").isEmpty)
    }
    @Test fun bytesPreview() {
        val p = ResultReport.parse("Preview — NOT written yet\nfile offset 0x11FA3C4\nold: 08 00 44 39\nnew: 00 00 80 52")
        assertEquals(ResultReport.Tone.WARN, p.tone); assertTrue(p.headline!!.startsWith("Preview"))
        assertEquals(listOf("File offset" to "0x11FA3C4"), p.facts)
        assertEquals("08 00 44 39", p.old); assertEquals("00 00 80 52", p.new)
    }
    @Test fun bytesPatched() {
        val p = ResultReport.parse("Patched file offset 0x10\nold: 00\nnew: 01")
        assertEquals("Patched", p.headline); assertEquals(ResultReport.Tone.GOOD, p.tone)
        assertEquals("0x10", p.facts[0].second)
    }
    @Test fun valuePreviewAndPatched() {
        val a = ResultReport.parse("Preview — NOT written yet\nFunction would return bool false\nold: 01\nnew: 02")
        assertEquals("Would return" to "bool false", a.facts[0])
        val b = ResultReport.parse("Function now returns int 999\n8 bytes written at file offset 0x2A\nold: 01\nnew: 02")
        assertEquals("Patched", b.headline)
        assertEquals(listOf("Now returns" to "int 999", "Bytes written" to "8", "File offset" to "0x2A"), b.facts)
    }
    @Test fun readDump() {
        val p = ResultReport.parse("file offset 0x1000\n00001000  7F 45 4C 46 02 01 01 00  .ELF....\n00001008  00 00 00 00 00 00 00 00  ........")
        assertEquals("Bytes read", p.headline); assertEquals(2, p.dump.size); assertEquals("0x1000", p.facts[0].second)
    }
    @Test fun searchHits() {
        val p = ResultReport.parse("file 0x11FA3C4   RVA 0x11FE3C4\nfile 0x500")
        assertEquals(2, p.hits.size)
        assertEquals("0x11FA3C4", p.hits[0].file); assertEquals("0x11FE3C4", p.hits[0].rva); assertNull(p.hits[1].rva)
    }
}
