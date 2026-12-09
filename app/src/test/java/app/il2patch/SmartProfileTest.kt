package app.il2patch

import org.junit.Assert.*
import org.junit.Test

class SmartProfileTest {
    private fun s(cls: String, m: String, rva: Long, params: String = "", ret: String = "int", kind: String = "int", v: String = "1") =
        Suggestion("Resources", cls, m, rva, rva, ret, params, kind, v, "", 5)

    @Test fun matchesAfterAddressesMove() {
        val saved = listOf(ProfileEntry("Wallet", "GetGems", "", "int", "int", "999999"))
        val r = SmartProfile.resolve(saved, listOf(s("Wallet", "GetGems", 0x9000), s("Wallet", "GetCoins", 0x9100)))
        assertEquals(1, r.matched.size); assertEquals(0x9000L, r.matched[0].second.rva); assertTrue(r.missing.isEmpty())
    }
    @Test fun overloadsPickByParams() {
        val saved = listOf(ProfileEntry("A", "Add", "int", "int", "int", "5"))
        val r = SmartProfile.resolve(saved, listOf(s("A", "Add", 1, ""), s("A", "Add", 2, "int")))
        assertEquals(2L, r.matched[0].second.rva)
    }
    @Test fun ambiguousOverloadIsMissingNotGuessed() {
        val saved = listOf(ProfileEntry("A", "Add", "float", "int", "int", "5"))
        val r = SmartProfile.resolve(saved, listOf(s("A", "Add", 1, ""), s("A", "Add", 2, "int")))
        assertTrue(r.matched.isEmpty()); assertEquals(1, r.missing.size)
    }
    @Test fun removedMethodIsMissing() {
        val r = SmartProfile.resolve(listOf(ProfileEntry("A", "Gone", "", "int", "int", "1")), listOf(s("A", "Here", 1)))
        assertEquals(1, r.missing.size)
    }
    @Test fun sameTargetOnlyOnce() {
        val e = ProfileEntry("A", "X", "", "int", "int", "1")
        val r = SmartProfile.resolve(listOf(e, e), listOf(s("A", "X", 7)))
        assertEquals(1, r.matched.size); assertEquals(1, r.missing.size)
    }
    @Test fun savedValueWins() {
        val e = ProfileEntry("A", "X", "", "int", "int", "777")
        val t = SmartProfile.withSavedValue(e, s("A", "X", 7, v = "1"))
        assertEquals("777", t.value); assertEquals(7L, t.rva)
    }
    @Test fun searchAndExclude() {
        val q = SmartProfile.Query.parse("gem add -premium")
        assertTrue(q.matches("wallet.addgems", "1a2b"))
        assertFalse(q.matches("wallet.getgems", "1a2b"))
        assertFalse(q.matches("wallet.addgems premium", "1a2b"))
    }
    @Test fun searchByAddress() {
        assertTrue(SmartProfile.Query.parse("0x1a2").matches("x.y", "1a2b3c"))
        assertFalse(SmartProfile.Query.parse("zz").matches("x.y", "1a2b3c"))
        assertTrue(SmartProfile.Query.parse("").isEmpty)
    }
}
