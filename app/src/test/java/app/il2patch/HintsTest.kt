package app.il2patch

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HintsTest {
    private fun row(cls: String, name: String, ret: String) =
        MethodRow("Assembly-CSharp", "", cls, name, 0x1000, 0x1000, ret, emptyList(), emptyList(), false, 1)

    private fun first(cls: String, name: String, ret: String, cat: String): Suggestion? =
        Hints.classify(row(cls, name, ret)).firstOrNull { it.category == cat }

    @Test fun existingHintsStillWork() {
        val gems = first("Wallet", "GetGems", "int", "Resources")!!
        assertEquals("999999", gems.value)
        val prem = first("Store", "IsPremium", "bool", "Premium")!!
        assertEquals("true", prem.value)
    }

    @Test fun integrityChecksReturnFalseWhenSomethingBadIsDetected() {
        assertEquals("false", first("Security", "IsRooted", "bool", "Integrity")!!.value)
        assertEquals("false", first("Guard", "IsEmulator", "bool", "Integrity")!!.value)
        assertEquals("false", first("Guard", "IsDebuggerAttached", "bool", "Integrity")!!.value)
        assertEquals("false", first("Guard", "IsTampered", "bool", "Integrity")!!.value)
    }

    @Test fun integrityChecksReturnTrueWhenTheSignatureIsGood() {
        assertEquals("true", first("Guard", "IsSignatureValid", "bool", "Integrity")!!.value)
        assertEquals("true", first("Guard", "IsGenuine", "bool", "Integrity")!!.value)
        assertEquals("false", first("Guard", "IsSignatureInvalid", "bool", "Integrity")!!.value)
    }

    @Test fun integrityOnlyForBoolChecks() {
        assertTrue(Hints.classify(row("Security", "GetRootPath", "string")).none { it.category == "Integrity" })
        assertTrue(Hints.classify(row("Security", "CheckRoot", "void")).none { it.category == "Integrity" })
    }

    @Test fun reviveHints() {
        assertEquals("true", first("Player", "CanRevive", "bool", "God Mode")!!.value)
        assertEquals("999999", first("Player", "GetReviveCount", "int", "God Mode")!!.value)
    }

    @Test fun moreCurrencyWords() {
        assertEquals("999999", first("Inventory", "GetBoosterCount", "int", "Resources")!!.value)
        assertEquals("999999", first("Wallet", "GetSouls", "int", "Resources")!!.value)
    }

    @Test fun everyCategoryHasAnEmojiAndColour() {
        assertTrue(Hints.CATEGORIES.containsKey("Integrity"))
        for ((name, info) in Hints.CATEGORIES) assertTrue(name, info.emoji.isNotEmpty())
    }
}
