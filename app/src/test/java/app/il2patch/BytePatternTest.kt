package app.il2patch

import org.junit.Assert
import org.junit.Test

class BytePatternTest {
    @Test fun parsesWildcards() {
        val p = BytePattern.parse("FD 7B ?? A9")!!
        Assert.assertEquals(4, p.bytes.size)
        Assert.assertArrayEquals(booleanArrayOf(true, true, false, true), p.mask)
        Assert.assertEquals(0xFD.toByte(), p.bytes[0])
    }

    @Test fun acceptsSingleQuestionMarkAndPackedHex() {
        val p = BytePattern.parse("FD7B ? A9")!!
        Assert.assertArrayEquals(booleanArrayOf(true, true, false, true), p.mask)
    }

    @Test fun rejectsBadPatterns() {
        Assert.assertNull(BytePattern.parse(""))
        Assert.assertNull(BytePattern.parse("?? ??"))   // nothing to match on
        Assert.assertNull(BytePattern.parse("ABC"))      // odd digit count
        Assert.assertNull(BytePattern.parse("ZZ 11"))
    }
}
