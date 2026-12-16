package app.il2patch

import org.junit.Assert.*
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class CodeScanTest {
    private fun code(vararg w: Int): ByteArray { val bb = ByteBuffer.allocate(w.size * 4).order(ByteOrder.LITTLE_ENDIAN); w.forEach { bb.putInt(it) }; return bb.array() }

    @Test fun branchTargets() {
        assertEquals(0x1010L, CodeScan.callTarget(0x94000004.toInt(), 0x1000))
        assertEquals(0x0FFCL, CodeScan.callTarget(0x17FFFFFF, 0x1000))
        assertEquals(0x1008L, CodeScan.branchTarget(0x54000040, 0x1000)) // b.eq +8
        assertNull(CodeScan.branchTarget(0xD65F03C0.toInt(), 0))
    }
    @Test fun edgesAndIndex() {
        val b = CallIndex.Builder()
        CodeScan.edges(code(0xD503201F.toInt(), 0x94000003.toInt(), 0x94000002.toInt()), 12, 0x1000) { s, t -> b.add(s, t) }
        val ix = b.build()
        assertEquals(listOf(0x1004L, 0x1008L), ix.callersOf(0x1010)) // both calls land on 0x1010
        assertTrue(ix.callersOf(0x1234).isEmpty())
    }
    @Test fun calleesStopAtRet() {
        val c = code(0x94000004.toInt(), 0xD65F03C0.toInt(), 0x94000010.toInt())
        assertEquals(listOf(0x2010L), CodeScan.callees(c, 0x2000))
    }
    @Test fun constants() {
        val hits = ArrayList<CodeScan.ConstHit>()
        CodeScan.constants(code(0x52807D00, 0x52800C81, 0x72A24681, 0x7101911F), 16, 0x100, 1000) { hits.add(it) }
        assertEquals(listOf(0x100L), hits.map { it.addr })
        hits.clear(); CodeScan.constants(code(0x52800C81, 0x72A24681), 8, 0x100, 0x12340064) { hits.add(it) }
        assertEquals("mov+movk", hits.single().kind)
        hits.clear(); CodeScan.constants(code(0x7101911F), 4, 0x100, 100) { hits.add(it) }
        assertEquals("cmp", hits.single().kind)
    }
    @Test fun signatureWildcardsAddresses() {
        // stp x29,x30,[sp,#-16]! ; adrp x0 ; add x0,x0,#0x10 ; bl ; ret
        val sig = CodeScan.signature(code(0xA9BF7BFD.toInt(), 0x90000000.toInt(), 0x91004000.toInt(), 0x94000010.toInt(), 0xD65F03C0.toInt()), 5)
        assertEquals("FD 7B BF A9 ?? ?? ?? ?? 00 ?? ?? 91 ?? ?? ?? ?? C0 03 5F D6", sig)
        assertNotNull(BytePattern.parse(sig))
    }
    @Test fun addrMapLabels() {
        val m = AddrMap(listOf(0x2000L to "A.Foo", 0x1000L to "B.Bar"))
        assertEquals("B.Bar", m.label(0x1000)); assertEquals("A.Foo+0x10", m.label(0x2010))
        assertEquals("0x500", m.label(0x500)); assertEquals("0x9000", m.label(0x9000))
    }
    @Test fun notesRoundTrip() {
        var l = Notes.set(emptyList(), 0x1A2B, "gem counter", true)
        l = Notes.set(l, 0x10, "x", false)
        val back = Notes.parse(Notes.serialize(l))
        assertEquals(2, back.size); assertTrue(Notes.get(back, 0x1A2B)!!.star); assertEquals("gem counter", Notes.get(back, 0x1A2B)!!.text)
        assertEquals(1, Notes.set(back, 0x10, "", false).size)
    }
}
