package app.il2patch

import org.junit.Assert.*
import org.junit.Test

class SettingsBackupTest {
    @Test fun roundTripKeepsSettingsAndData() {
        val prefs = mapOf("night" to 2, "gems" to false, "theme_id" to "glass", "profile::MyGame" to "a\nb",
            "profile_names" to "MyGame", "font_pct" to 115)
        val back = SettingsBackup.parse(SettingsBackup.export(prefs, "1.0.1"))!!
        assertEquals(prefs.size, back.size)
        assertEquals(2, back["night"]); assertEquals(false, back["gems"]); assertEquals("a\nb", back["profile::MyGame"])
    }
    @Test fun gameFilesAndTransientKeysAreNeverExported() {
        val json = SettingsBackup.export(mapOf("last_uri" to "content://x", "last_meta_path" to "/p", "tips_seen" to true, "night" to 1), "1")
        assertFalse(json.contains("last_uri")); assertFalse(json.contains("last_meta_path")); assertFalse(json.contains("tips_seen"))
        assertTrue(json.contains("night"))
    }
    @Test fun parseRejectsOtherJson() {
        assertNull(SettingsBackup.parse("not json"))
        assertNull(SettingsBackup.parse("{\"name\":\"x\",\"patches\":\"y\"}"))
        assertNull(SettingsBackup.parse("{\"app\":\"il2patch-settings\"}"))
    }
    @Test fun parseDropsUnknownKeys() {
        val m = SettingsBackup.parse("{\"app\":\"il2patch-settings\",\"data\":{\"night\":1,\"evil\":\"x\",\"last_uri\":\"y\"}}")!!
        assertEquals(setOf("night"), m.keys)
    }
}
