package app.il2patch

import org.junit.Assert.*
import org.junit.Test

class ChecksumsTest {
    private val h = "a".repeat(64)
    private val sums = "$h  Il2Patch-v1.0.5.apk\n" + "b".repeat(64) + " *other.zip\nnot a line\n"
    @Test fun parsesLines() { val m = Checksums.parse(sums); assertEquals(2, m.size); assertEquals(h, m["Il2Patch-v1.0.5.apk"]); assertTrue(m.containsKey("other.zip")) }
    @Test fun ok() = assertEquals(Checksums.Result.OK, Checksums.check(sums, "Il2Patch-v1.0.5.apk", h.uppercase()))
    @Test fun mismatch() = assertEquals(Checksums.Result.MISMATCH, Checksums.check(sums, "Il2Patch-v1.0.5.apk", "c".repeat(64)))
    @Test fun notListed() = assertEquals(Checksums.Result.NOT_LISTED, Checksums.check(sums, "x.apk", h))
    @Test fun hashesFile() {
        val f = java.io.File.createTempFile("csum", ".bin"); f.writeText("abc")
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", Checksums.sha256(f)); f.delete()
    }
}
