package app.il2patch

import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert
import org.junit.Test

class ElfViewTest {
    private fun view(is64: Boolean, plant: Map<Int, Long>): ElfView {
        val buf = ByteBuffer.allocate(256).order(ByteOrder.LITTLE_ENDIAN)
        for ((off, v) in plant) if (is64) buf.putLong(off, v) else buf.putInt(off, v.toInt())
        return ElfView(buf, ElfInfo(is64, if (is64) 0xB7 else 0x28, listOf(ElfInfo.Segment(0, 0x1000, 256))))
    }

    @Test fun findsEverySlotForEveryTargetInOnePass() {
        val v = view(true, mapOf(0 to 0x5000L, 16 to 0x6000L, 40 to 0x5000L, 64 to 0x7777L))
        val r = v.findPointersToAny(listOf(0x5000L, 0x6000L, 0x9999L))
        Assert.assertEquals(listOf(0x1000L, 0x1028L), r[0x5000L])
        Assert.assertEquals(listOf(0x1010L), r[0x6000L])
        Assert.assertNull(r[0x9999L])           // not present
        Assert.assertNull(r[0x7777L])           // present in the file but not asked for
    }

    @Test fun worksForThirtyTwoBitLibraries() {
        val v = view(false, mapOf(0 to 0x5000L, 12 to 0x5000L))
        Assert.assertEquals(listOf(0x1000L, 0x100CL), v.findPointersToAny(listOf(0x5000L))[0x5000L])
    }

    @Test fun noTargetsMeansNoWork() {
        Assert.assertTrue(view(true, emptyMap()).findPointersToAny(emptyList()).isEmpty())
    }
}
