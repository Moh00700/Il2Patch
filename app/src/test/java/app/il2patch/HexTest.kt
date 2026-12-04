package app.il2patch

import org.junit.Assert
import org.junit.Test

class HexTest {
    @Test fun parsesSpacedHex() {
        Assert.assertArrayEquals(byteArrayOf(0x1F, 0x20, 0x03, 0xD5.toByte()), Hex.parse("1F 20 03 D5"))
    }

    @Test fun parsesPrefixedAndCommaHex() {
        val want = byteArrayOf(0x1F, 0x20, 0x03, 0xD5.toByte())
        Assert.assertArrayEquals(want, Hex.parse("0x1F2003D5"))
        Assert.assertArrayEquals(want, Hex.parse("1f,20,03,d5"))
    }

    @Test fun rejectsNonHex() {
        Assert.assertNull(Hex.parse(""))
        Assert.assertNull(Hex.parse("1F 2"))      // odd number of digits
        Assert.assertNull(Hex.parse("mov w0, #1")) // assembly is not hex
        Assert.assertNull(Hex.parse("ZZ"))
    }

    @Test fun formatsUppercaseWithSpaces() {
        Assert.assertEquals("1F 20 03 D5", Hex.fmt(byteArrayOf(0x1F, 0x20, 0x03, 0xD5.toByte())))
        Assert.assertEquals("", Hex.fmt(ByteArray(0)))
    }

    @Test fun roundTrips() {
        val b = ByteArray(16) { (it * 17).toByte() }
        Assert.assertArrayEquals(b, Hex.parse(Hex.fmt(b)))
    }

    @Test fun dumpShowsOffsetHexAndAscii() {
        val out = Hex.dump("Hi!".toByteArray(), 0x10)
        Assert.assertTrue(out, out.startsWith("00000010  48 69 21 "))
        Assert.assertTrue(out, out.endsWith("Hi!"))
    }
}
