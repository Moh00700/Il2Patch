package app.il2patch

import org.junit.Assert
import org.junit.Test

class AsmTest {
    private fun bytes(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }

    private fun assertAsmError(block: () -> Unit) {
        try {
            block()
            Assert.fail("expected AsmError")
        } catch (e: AsmError) {
            // expected
        }
    }

    // ---------- ARM64 ----------
    @Test fun arm64NopAndRet() {
        Assert.assertArrayEquals(bytes(0x1F, 0x20, 0x03, 0xD5), Asm.assemble("nop", true))
        Assert.assertArrayEquals(bytes(0xC0, 0x03, 0x5F, 0xD6), Asm.assemble("ret", true))
    }

    @Test fun arm64MovThenRet() {
        Assert.assertArrayEquals(
            bytes(0x20, 0x00, 0x80, 0x52, 0xC0, 0x03, 0x5F, 0xD6),
            Asm.assemble("mov w0, #1; ret", true)
        )
    }

    @Test fun arm64NewlineSeparatesInstructionsToo() {
        Assert.assertArrayEquals(Asm.assemble("mov w0, #1; ret", true), Asm.assemble("mov w0, #1\nret", true))
    }

    @Test fun arm64MovNegativeUsesMovn() {
        Assert.assertArrayEquals(bytes(0x00, 0x00, 0x80, 0x12), Asm.assemble("mov w0, #-1", true))
    }

    @Test fun arm64HexImmediate() {
        Assert.assertArrayEquals(Asm.assemble("mov w0, #255", true), Asm.assemble("mov w0, #0xFF", true))
    }

    @Test fun arm64X0Move() {
        // movz x0, #1  = D2800020
        Assert.assertArrayEquals(bytes(0x20, 0x00, 0x80, 0xD2), Asm.assemble("mov x0, #1", true))
    }

    @Test fun arm64RejectsBadInput() {
        assertAsmError { Asm.assemble("", true) }
        assertAsmError { Asm.assemble("blah w0, w1", true) }
        assertAsmError { Asm.assemble("mov w0, #70000", true) }   // does not fit 16 bits
        assertAsmError { Asm.assemble("mov w99, #1", true) }
        assertAsmError { Asm.assemble("mov w0, #zzz", true) }
    }

    // ---------- return <type> <value> ----------
    @Test fun returnBoolTrueAndFalse() {
        Assert.assertArrayEquals(
            bytes(0x20, 0x00, 0x80, 0x52, 0xC0, 0x03, 0x5F, 0xD6),
            Asm.returnValue("bool", "true", true)
        )
        Assert.assertArrayEquals(
            bytes(0x00, 0x00, 0x80, 0x52, 0xC0, 0x03, 0x5F, 0xD6),
            Asm.returnValue("bool", "false", true)
        )
    }

    @Test fun returnLongTenThousand() {
        // movz x0, #0x2710 = D284E200
        Assert.assertArrayEquals(
            bytes(0x00, 0xE2, 0x84, 0xD2, 0xC0, 0x03, 0x5F, 0xD6),
            Asm.returnValue("long", "10000", true)
        )
    }

    @Test fun returnFloatOneUsesFmov() {
        // movz w0, #0x3F80, lsl 16 ; fmov s0, w0 ; ret
        Assert.assertArrayEquals(
            bytes(0x00, 0xF0, 0xA7, 0x52, 0x00, 0x00, 0x27, 0x1E, 0xC0, 0x03, 0x5F, 0xD6),
            Asm.returnValue("float", "1.0", true)
        )
    }

    @Test fun returnViaAssembleLine() {
        Assert.assertArrayEquals(Asm.returnValue("bool", "true", true), Asm.assemble("return bool true", true))
    }

    @Test fun returnValueEndsWithRetOnArm64() {
        for ((type, v) in listOf("int" to "999999", "long" to "123456789012", "float" to "2.5", "double" to "2.5", "bool" to "true")) {
            val b = Asm.returnValue(type, v, true)
            Assert.assertTrue("$type size", b.size >= 8 && b.size % 4 == 0)
            Assert.assertArrayEquals("$type ends with ret", bytes(0xC0, 0x03, 0x5F, 0xD6), b.copyOfRange(b.size - 4, b.size))
        }
    }

    @Test fun returnValueRejectsBadInput() {
        assertAsmError { Asm.returnValue("bool", "maybe", true) }
        assertAsmError { Asm.returnValue("int", "", true) }
        assertAsmError { Asm.returnValue("int", "99999999999", true) }
        assertAsmError { Asm.returnValue("float", "abc", true) }
        assertAsmError { Asm.returnValue("string", "x", true) }
    }

    // ---------- ARM32 ----------
    @Test fun arm32RetAndNop() {
        Assert.assertArrayEquals(bytes(0x1E, 0xFF, 0x2F, 0xE1), Asm.assemble("ret", false))
        Assert.assertArrayEquals(bytes(0x00, 0xF0, 0x20, 0xE3), Asm.assemble("nop", false))
    }

    @Test fun arm32ReturnBoolTrue() {
        // movw r0, #1 ; bx lr
        Assert.assertArrayEquals(
            bytes(0x01, 0x00, 0x00, 0xE3, 0x1E, 0xFF, 0x2F, 0xE1),
            Asm.returnValue("bool", "true", false)
        )
    }

    @Test fun arm32RejectsArm64Registers() {
        assertAsmError { Asm.assemble("mov w0, #1", false) }
    }

    // ---------- add/sub flipping ----------
    @Test fun flipsAddImmediateToSub() {
        val add = 0x91000420L.toInt()   // add x0, x1, #1
        val r = Asm.flipAddSub(add)!!
        Assert.assertEquals(0xD1000420L.toInt(), r.first)
        Assert.assertEquals("add (immediate) -> sub", r.second)
    }

    @Test fun flippingTwiceGivesBackTheOriginal() {
        val add = 0x91000420L.toInt()
        val sub = Asm.flipAddSub(add)!!.first
        Assert.assertEquals(add, Asm.flipAddSub(sub)!!.first)
    }

    @Test fun neverTouchesStackPointer() {
        Assert.assertNull(Asm.flipAddSub(0x910043FFL.toInt())) // add sp, sp, #16
    }

    @Test fun ignoresOtherInstructions() {
        Assert.assertNull(Asm.flipAddSub(0xD503201FL.toInt())) // nop
    }

    @Test fun scanFindsSubsAndStopsAtRet() {
        val sub = byteArrayOf(0x20, 0x04, 0x00, 0xD1.toByte())           // sub x0, x1, #1
        val ret = byteArrayOf(0xC0.toByte(), 0x03, 0x5F, 0xD6.toByte())
        val found = Asm.scanForSubCandidates(sub + ret + sub)
        Assert.assertEquals(1, found.size)
        Assert.assertEquals(0, found[0].first)
        Assert.assertEquals("sub (immediate) -> add", found[0].second)
    }
}
