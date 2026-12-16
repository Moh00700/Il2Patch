package app.il2patch

import org.junit.Assert.*
import org.junit.Test

class DumpCsTest {
    private fun row(name: String, flags: Int, rva: Long) = MethodRow("Assembly-CSharp", "Game", "Player", name, rva, rva, "int", listOf("int"), listOf("n"), flags and 0x10 != 0, 1, flags, 12)
    @Test fun modifiers() {
        assertEquals("public static", DumpCs.modifiers(0x16, true))
        assertEquals("private virtual", DumpCs.modifiers(0x41, false))
        assertEquals("public abstract", DumpCs.modifiers(0x406, false))
        assertEquals("", DumpCs.modifiers(0, false))
    }
    @Test fun typeLayout() {
        val t = DumpCs.type(listOf(row("GetHp", 6, 0x1A2B3C), row("Gone", 0x406, -1)), 12)
        assertTrue(t.startsWith("// Namespace: Game\nclass Player // TypeDefIndex: 12\n{\n\t// Methods\n"))
        assertTrue(t.contains("\t// RVA: 0x1A2B3C Offset: 0x1A2B3C VA: 0x1A2B3C\n\tpublic int GetHp(int n) { }"))
        assertTrue(t.contains("// RVA: -1 Offset: -1 VA: 0x0\n\tpublic abstract int Gone(int n);"))
    }
    @Test fun suggestionsGrouped() {
        val s = Suggestion("Currency", "Wallet", "GetGems", 0x100, 0x100, "int", "()", "int", "999", "n", 5)
        val t = DumpCs.suggestions(listOf(s), 29, "ARM64")
        assertTrue(t.contains("class Wallet\n{")); assertTrue(t.contains("// Currency | patch: return int 999 | batch: 100: return int 999"))
        assertTrue(t.contains("int GetGems() { }"))
    }
}
