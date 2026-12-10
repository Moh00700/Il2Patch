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
        assertAsmError { Asm.assemble("mov w0, #4294967296", true) }   // does not fit 32 bits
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

    @Test fun bigMovBecomesMovzPlusMovk() {
        // 70000 = 0x11170: movz w0,#0x1170 ; movk w0,#1,lsl #16
        Assert.assertArrayEquals(bytes(0x00, 0x2E, 0x82, 0x52, 0x20, 0x00, 0xA0, 0x72), Asm.assemble("mov w0, #70000", true))
    }

    @Test fun bigMovMatchesReturnInt() {
        val viaMov = Asm.assemble("mov w0, #70000; ret", true)
        Assert.assertArrayEquals(Asm.assemble("return int 70000", true), viaMov)
    }

    private fun hx(b: ByteArray) = b.joinToString(" ") { "%02X".format(it) }

    @Test fun thumbRetAndNop() {
        org.junit.Assert.assertEquals("70 47", hx(Asm.assemble("ret", false, true)))
        org.junit.Assert.assertEquals("70 47", hx(Asm.assemble("bx lr", false, true)))
        org.junit.Assert.assertEquals("00 BF", hx(Asm.assemble("nop", false, true)))
    }
    @Test fun thumbMovw() {
        org.junit.Assert.assertEquals("40 F2 01 00 70 47", hx(Asm.assemble("mov r0, #1; ret", false, true)))
        org.junit.Assert.assertEquals("40 F2 E7 30 70 47", hx(Asm.assemble("reti 999", false, true)))
    }
    @Test fun thumbReturnValues() {
        org.junit.Assert.assertEquals("40 F2 E7 30 70 47", hx(Asm.returnValue("int", "999", false, true)))
        org.junit.Assert.assertEquals("45 F2 78 60 C1 F2 34 20 70 47", hx(Asm.returnValue("int", "0x12345678", false, true)))
        org.junit.Assert.assertEquals("40 F2 01 00 70 47", hx(Asm.returnValue("bool", "true", false, true)))
        // long: low word in r0, high word in r1
        org.junit.Assert.assertEquals("40 F2 01 00 40 F2 00 01 70 47", hx(Asm.returnValue("long", "1", false, true)))
    }
    @Test fun armModeUnchangedByThumbFlagOff() {
        org.junit.Assert.assertEquals("1E FF 2F E1", hx(Asm.assemble("ret", false, false)))
        org.junit.Assert.assertEquals(4, Asm.assemble("ret", true, true).size) // arm64 ignores the thumb flag
    }
    @Test fun thumbBatchUsesCallback() {
        val (ops, errs) = Batch.parse("1000: ret", false) { true }
        org.junit.Assert.assertTrue(errs.isEmpty()); org.junit.Assert.assertEquals("70 47", hx(ops[0].new))
        val (ops2, _) = Batch.parse("1000: ret", false)
        org.junit.Assert.assertEquals("1E FF 2F E1", hx(ops2[0].new))
    }
}
