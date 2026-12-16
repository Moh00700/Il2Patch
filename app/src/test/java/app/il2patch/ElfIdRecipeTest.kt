package app.il2patch

import org.junit.Assert.*
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class ElfIdRecipeTest {
    private fun note(owner: String, type: Int, desc: ByteArray): ByteArray {
        val name = owner.toByteArray() + byteArrayOf(0)
        val bb = ByteBuffer.allocate(12 + ((name.size + 3) and 3.inv()) + ((desc.size + 3) and 3.inv())).order(ByteOrder.LITTLE_ENDIAN)
        bb.putInt(name.size).putInt(desc.size).putInt(type); bb.put(name); while (bb.position() % 4 != 0) bb.put(0)
        bb.put(desc); return bb.array()
    }
    @Test fun findsBuildId() {
        val id = ByteArray(20) { (it + 1).toByte() }
        val notes = note("Other", 1, byteArrayOf(1, 2, 3)) + note("GNU", 3, id)
        assertEquals(id.joinToString("") { "%02x".format(it) }, ElfId.parseNotes(notes))
    }
    @Test fun noBuildId() = assertNull(ElfId.parseNotes(note("GNU", 1, byteArrayOf(1, 2, 3, 4))))
    @Test fun garbageIsSafe() = assertNull(ElfId.parseNotes(byteArrayOf(1, 2, 3)))
    @Test fun fallbackIsSize() {
        val f = java.io.File.createTempFile("elfx", ".so"); f.writeBytes(ByteArray(10)); assertEquals("len:10", ElfId.fingerprint(f)); f.delete()
    }
    @Test fun recipeRoundTrip() {
        val t = Recipe.encode("Gems + no ads", "bid:abcd", "0x123 return int 999\n0x456 ret")
        val d = Recipe.decode("hi, try this:\n$t")!!
        assertEquals("Gems + no ads", d.name); assertEquals("bid:abcd", d.game); assertEquals("0x123 return int 999\n0x456 ret", d.patches)
    }
    @Test fun recipeRejectsOther() { assertNull(Recipe.decode("hello")); assertNull(Recipe.decode("IL2RECIPE1\nname: a\n")) }
    @Test fun playgroundShowsBytes() {
        val r = Playground.run("mov w0, #1; ret", true)
        assertTrue(r.contains("20 00 80 52") && r.contains("C0 03 5F D6")); assertTrue(r.contains("ret"))
        assertTrue(Playground.run("bogus x", true).startsWith("Error"))
    }
}
