package app.il2patch

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DisasmTest {
    private fun d(w: Long, pc: Long = 0x1000) = Disasm.arm64(w.toInt(), pc)

    @Test fun basics() {
        assertEquals("ret", d(0xD65F03C0))
        assertEquals("nop", d(0xD503201F))
        assertEquals("mov x29, sp", d(0x910003FD))
        assertEquals("sub sp, sp, #0x20", d(0xD10083FF))
        assertEquals("cmp w0, #0x0", d(0x7100001F))
        assertEquals("mov x0, x1", d(0xAA0103E0))
    }

    @Test fun movesAndFloats() {
        assertEquals("mov w0, #0x1", d(0x52800020))
        assertEquals("mov x0, #0x0", d(0xD2800000))
        assertEquals("fmov s0, #1.0", d(0x1E2E1000))
        assertEquals("fmov s0, #2.0", d(0x1E201000))
        assertEquals("fmov s0, w0", d(0x1E270000))
        assertEquals("fmov d0, x0", d(0x9E670000))
    }

    @Test fun branches() {
        assertEquals("bl 0x1000", d(0x94000000))
        assertEquals("b 0x1008", d(0x14000002))
        assertEquals("b.ne 0x1008", d(0x54000041))
        assertEquals("cbz x0, 0x1008", d(0xB4000040))
    }

    @Test fun memory() {
        assertEquals("stp x29, x30, [sp, #-0x10]!", d(0xA9BF7BFD))
        assertEquals("ldp x29, x30, [sp], #0x10", d(0xA8C17BFD))
        assertEquals("ldr x0, [x1, #0x8]", d(0xF9400420))
    }

    @Test fun roundTripsWhatAsmWrites() {
        val b = Asm.returnValue("int", "999999", true)
        val text = Disasm.listing(b, 0x2000, 4)
        assertTrue(text, text.contains("mov w0, #0x423f") || text.contains("movk"))
        assertTrue(text, text.contains("ret"))
    }

    @Test fun unknownIsShownRawAndThumbIsHonest() {
        assertEquals(".word 0x00000000", d(0x00000000))
        assertTrue(Disasm.listing(byteArrayOf(0x70, 0x47), 0x10, 2, is64 = false).contains("raw bytes only"))
    }
}
