package app.il2patch

import org.junit.Assert
import org.junit.Test

class BatchTest {
    @Test fun parsesAssemblyLine() {
        val (ops, errs) = Batch.parse("1A2B3C: mov w0, #1; ret", true)
        Assert.assertTrue(errs.toString(), errs.isEmpty())
        Assert.assertEquals(1, ops.size)
        Assert.assertEquals(0x1A2B3CL, ops[0].offset)
        Assert.assertNull(ops[0].pattern)
        Assert.assertNull(ops[0].old)
        Assert.assertArrayEquals(Asm.assemble("mov w0, #1; ret", true), ops[0].new)
    }

    @Test fun parsesRawHexAndZeroXPrefix() {
        val (ops, errs) = Batch.parse("0x10: 1F 20 03 D5", true)
        Assert.assertTrue(errs.isEmpty())
        Assert.assertEquals(0x10L, ops[0].offset)
        Assert.assertArrayEquals(byteArrayOf(0x1F, 0x20, 0x03, 0xD5.toByte()), ops[0].new)
    }

    @Test fun parsesOldBytesCheck() {
        val (ops, errs) = Batch.parse("20: 00 00 80 52 => 20 00 80 52", true)
        Assert.assertTrue(errs.isEmpty())
        Assert.assertArrayEquals(byteArrayOf(0, 0, 0x80.toByte(), 0x52), ops[0].old)
        Assert.assertArrayEquals(byteArrayOf(0x20, 0, 0x80.toByte(), 0x52), ops[0].new)
    }

    @Test fun parsesReturnShortcut() {
        val (ops, errs) = Batch.parse("1A2B70: return long 10000", true)
        Assert.assertTrue(errs.isEmpty())
        Assert.assertArrayEquals(Asm.returnValue("long", "10000", true), ops[0].new)
    }

    @Test fun parsesFindWithDelta() {
        val (ops, errs) = Batch.parse("find FD 7B ?? A9 +4: nop", true)
        Assert.assertTrue(errs.toString(), errs.isEmpty())
        Assert.assertNull(ops[0].offset)
        Assert.assertEquals(4, ops[0].pattern!!.bytes.size)
        Assert.assertEquals(4L, ops[0].delta)
    }

    @Test fun findWithoutDeltaPatchesAtTheMatch() {
        val (ops, _) = Batch.parse("find FD 7B ?? A9: nop", true)
        Assert.assertEquals(0L, ops[0].delta)
    }

    @Test fun ignoresBlankLinesAndComments() {
        val text = "# comment\n\n// another\n10: nop  // trailing comment\n"
        val (ops, errs) = Batch.parse(text, true)
        Assert.assertTrue(errs.isEmpty())
        Assert.assertEquals(1, ops.size)
        Assert.assertEquals(4, ops[0].line)
    }

    @Test fun reportsErrorsWithLineNumbers() {
        val (ops, errs) = Batch.parse("10: nop\nno colon here\nZZ: nop\n20: bogus", true)
        Assert.assertEquals(1, ops.size)
        Assert.assertEquals(3, errs.size)
        Assert.assertTrue(errs[0], errs[0].startsWith("line 2:"))
        Assert.assertTrue(errs[1], errs[1].startsWith("line 3:"))
        Assert.assertTrue(errs[2], errs[2].startsWith("line 4:"))
    }

    @Test fun usesArm32WhenNot64Bit() {
        val (ops, errs) = Batch.parse("10: ret", false)
        Assert.assertTrue(errs.isEmpty())
        Assert.assertArrayEquals(byteArrayOf(0x1E, 0xFF.toByte(), 0x2F, 0xE1.toByte()), ops[0].new)
    }
}
