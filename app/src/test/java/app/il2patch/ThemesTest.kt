package app.il2patch

import org.junit.Assert.*
import org.junit.Test

class ThemesTest {
    @Test fun idsAreUniqueAndFindable() {
        assertEquals(Themes.all.size, Themes.all.map { it.id }.toSet().size)
        Themes.all.forEach { assertSame(it, Themes.byId(it.id)) }
        assertNull(Themes.byId(Themes.CLASSIC)); assertNull(Themes.byId(null)); assertNull(Themes.byId("nope"))
    }
    @Test fun textIsReadableOnEveryBackground() {
        for (p in Themes.all) {
            val solidBg = Themes.blend(p.bg, if (p.dark) 0xFF000000.toInt() else 0xFFFFFFFF.toInt(), 1f)
            assertTrue(p.id + " body text", Themes.contrast(p.onSurface, solidBg) >= 7.0)
            assertTrue(p.id + " secondary text", Themes.contrast(p.onVariant, solidBg) >= 4.5)
            assertTrue(p.id + " text on dialog", Themes.contrast(p.onSurface, p.dialog) >= 7.0)
            assertTrue(p.id + " button text", Themes.contrast(p.onPrimary, p.primary) >= 4.5)
            assertTrue(p.id + " accent on bg", Themes.contrast(p.primary, solidBg) >= 3.0)
        }
    }
    @Test fun dialogBackgroundsAreOpaque() = Themes.all.forEach { assertEquals(it.id, 0xFF, it.dialog ushr 24) }
    @Test fun darkFlagMatchesBackground() = Themes.all.forEach { assertEquals(it.id, it.dark, Themes.luminance(it.bg) < 0.4) }
    @Test fun blendEndpoints() {
        assertEquals(0xFF102030.toInt(), Themes.blend(0xFF102030.toInt(), 0xFFFFFFFF.toInt(), 1f))
        assertEquals(0xFFFFFFFF.toInt(), Themes.blend(0xFF102030.toInt(), 0xFFFFFFFF.toInt(), 0f))
    }
}
