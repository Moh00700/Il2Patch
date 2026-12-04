package app.il2patch

import java.io.File
import org.junit.After
import org.junit.Assert
import org.junit.Before
import org.junit.Test

class PatcherTest {
    private lateinit var file: File

    @Before fun setUp() {
        file = File.createTempFile("il2patch", ".bin")
        file.writeBytes(ByteArray(64) { it.toByte() })
    }

    @After fun tearDown() { file.delete() }

    @Test fun readsTheRequestedRange() {
        val p = Patcher(file)
        Assert.assertEquals(64L, p.size())
        Assert.assertArrayEquals(byteArrayOf(4, 5, 6), p.read(4, 3))
    }

    @Test fun readIsClippedAtEndOfFile() {
        val p = Patcher(file)
        Assert.assertEquals(4, p.read(60, 100).size)
        Assert.assertEquals(0, p.read(64, 10).size)
        Assert.assertEquals(0, p.read(500, 10).size)
    }

    @Test fun writeChangesOnlyThoseBytes() {
        val p = Patcher(file)
        p.write(8, byteArrayOf(0x1F, 0x20, 0x03, 0xD5.toByte()))
        Assert.assertArrayEquals(byteArrayOf(0x1F, 0x20, 0x03, 0xD5.toByte()), p.read(8, 4))
        Assert.assertArrayEquals(byteArrayOf(7), p.read(7, 1))
        Assert.assertArrayEquals(byteArrayOf(12), p.read(12, 1))
        Assert.assertEquals(64L, p.size())
    }

    @Test fun journalCanUndoAWrite() {
        val p = Patcher(file)
        val old = p.read(16, 4)
        val new = byteArrayOf(1, 2, 3, 4)
        p.write(16, new)
        p.journal.add(Patcher.Rec(16, old, new))
        val rec = p.journal.removeAt(p.journal.size - 1)
        p.write(rec.off, rec.old)
        Assert.assertArrayEquals(old, p.read(16, 4))
        Assert.assertEquals(0, p.journal.size)
    }

    @Test fun findsExactPattern() {
        val p = Patcher(file)
        Assert.assertEquals(listOf(10L), p.find(BytePattern.parse("0A 0B 0C")!!, 10))
    }

    @Test fun findHonoursWildcards() {
        val p = Patcher(file)
        Assert.assertEquals(listOf(20L), p.find(BytePattern.parse("14 ?? 16")!!, 10))
    }

    @Test fun findReturnsEmptyWhenNothingMatches() {
        val p = Patcher(file)
        Assert.assertTrue(p.find(BytePattern.parse("FF EE DD")!!, 10).isEmpty())
    }

    @Test fun findStopsAtMax() {
        file.writeBytes(ByteArray(40) { 0x55 })
        val p = Patcher(file)
        Assert.assertEquals(3, p.find(BytePattern.parse("55 55")!!, 3).size)
    }

    @Test fun findWorksAcrossTheChunkBoundary() {
        // A match straddling the 1 MiB read chunk must still be found.
        val big = ByteArray((1 shl 20) + 64)
        val at = (1 shl 20) - 2
        big[at] = 0xAA.toByte(); big[at + 1] = 0xBB.toByte(); big[at + 2] = 0xCC.toByte(); big[at + 3] = 0xDD.toByte()
        file.writeBytes(big)
        Assert.assertEquals(listOf(at.toLong()), Patcher(file).find(BytePattern.parse("AA BB CC DD")!!, 10))
    }
}
