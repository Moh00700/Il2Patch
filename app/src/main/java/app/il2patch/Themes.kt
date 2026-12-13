package app.il2patch

/** One colour theme. All values are ARGB ints. Pure data: no Android classes, so it is unit-tested on the JVM. */
class Palette(
    val id: String, val name: String, val dark: Boolean,
    val bg: Int, val bgEnd: Int,          // page background (bgEnd != bg = soft gradient, top-left to bottom-right)
    val card: Int, val card2: Int,        // card fill, stronger fill (tonal things, nav bar)
    val border: Int,
    val primary: Int, val onPrimary: Int, // accent colour and the text colour that sits ON a primary-filled button
    val onSurface: Int, val onVariant: Int,
    val dialog: Int,                      // OPAQUE dialog background (cards may be translucent)
    val glass: Boolean = false
)

object Themes {
    const val CLASSIC = "classic"

    val all: List<Palette> = listOf(
        Palette("glass", "Glass", true, 0xFF171B3D.toInt(), 0xFF0E4452.toInt(), 0x1FFFFFFF, 0x33FFFFFF, 0x45FFFFFF,
            0xFF9ED8FF.toInt(), 0xFF06243A.toInt(), 0xFFF4F7FF.toInt(), 0xFFC3CDE3.toInt(), 0xFF232B52.toInt(), glass = true),
        Palette("frost", "Frost", false, 0xFFE4ECFF.toInt(), 0xFFF3E6FF.toInt(), 0x99FFFFFF.toInt(), 0xCCFFFFFF.toInt(), 0x5596A0C8,
            0xFF4A5BD6.toInt(), 0xFFFFFFFF.toInt(), 0xFF1B2140.toInt(), 0xFF50587A.toInt(), 0xFFF4F6FF.toInt(), glass = true),
        Palette("midnight", "Midnight", true, 0xFF000000.toInt(), 0xFF000000.toInt(), 0xFF0E0E0E.toInt(), 0xFF1A1A1A.toInt(), 0xFF2A2A2A.toInt(),
            0xFF8AB4FF.toInt(), 0xFF00122E.toInt(), 0xFFEDEDED.toInt(), 0xFF9A9A9A.toInt(), 0xFF141414.toInt()),
        Palette("ocean", "Ocean", true, 0xFF0B1E2D.toInt(), 0xFF0A2E3E.toInt(), 0xFF112B3E.toInt(), 0xFF17384F.toInt(), 0xFF24506B.toInt(),
            0xFF5EEAD4.toInt(), 0xFF04201C.toInt(), 0xFFE6F4F8.toInt(), 0xFF9FBCC9.toInt(), 0xFF133247.toInt()),
        Palette("forest", "Forest", true, 0xFF101A14.toInt(), 0xFF101A14.toInt(), 0xFF16251C.toInt(), 0xFF1E3326.toInt(), 0xFF2F4D3A.toInt(),
            0xFF86EFAC.toInt(), 0xFF05210F.toInt(), 0xFFE7F3EA.toInt(), 0xFFA5BFAE.toInt(), 0xFF1A2D21.toInt()),
        Palette("sunset", "Sunset", true, 0xFF1F1420.toInt(), 0xFF2E1A16.toInt(), 0xFF2A1B2B.toInt(), 0xFF38222F.toInt(), 0xFF54343F.toInt(),
            0xFFFFA77A.toInt(), 0xFF2E1100.toInt(), 0xFFF7E9E4.toInt(), 0xFFCDB0A8.toInt(), 0xFF331F2F.toInt()),
        Palette("cyber", "Cyber", true, 0xFF0A0A12.toInt(), 0xFF0A0A12.toInt(), 0xFF12121F.toInt(), 0xFF1B1B2E.toInt(), 0xFF3A1F4F.toInt(),
            0xFF00F0FF.toInt(), 0xFF001418.toInt(), 0xFFEFEFFF.toInt(), 0xFFA9A9C8.toInt(), 0xFF171726.toInt()),
        Palette("sand", "Sand", false, 0xFFFBF6EE.toInt(), 0xFFFBF6EE.toInt(), 0xFFF1E8D8.toInt(), 0xFFE8DCC6.toInt(), 0xFFD6C7AA.toInt(),
            0xFF8A4B14.toInt(), 0xFFFFFFFF.toInt(), 0xFF2B2216.toInt(), 0xFF6B5B44.toInt(), 0xFFFBF6EE.toInt()),
        Palette("mint", "Mint", false, 0xFFF2FBF6.toInt(), 0xFFF2FBF6.toInt(), 0xFFE0F3E8.toInt(), 0xFFCDE9D9.toInt(), 0xFFB5D7C4.toInt(),
            0xFF0F766E.toInt(), 0xFFFFFFFF.toInt(), 0xFF10261E.toInt(), 0xFF456458.toInt(), 0xFFF2FBF6.toInt())
    )

    /** null = Classic (the original look, which follows the System / Dark / Light chips). */
    fun byId(id: String?): Palette? = all.firstOrNull { it.id == id }

    /** Mix [a] over [b]: t = 0 gives b, t = 1 gives a. Result is opaque when b is opaque. */
    fun blend(a: Int, b: Int, t: Float): Int {
        fun ch(shift: Int): Int {
            val x = (a ushr shift) and 0xFF; val y = (b ushr shift) and 0xFF
            return (y + (x - y) * t).toInt().coerceIn(0, 255)
        }
        return (ch(24) shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }

    /** Relative luminance 0..1 (sRGB), used to check text contrast in tests. */
    fun luminance(c: Int): Double {
        fun lin(v: Int): Double { val s = v / 255.0; return if (s <= 0.03928) s / 12.92 else Math.pow((s + 0.055) / 1.055, 2.4) }
        return 0.2126 * lin((c shr 16) and 0xFF) + 0.7152 * lin((c shr 8) and 0xFF) + 0.0722 * lin(c and 0xFF)
    }

    fun contrast(a: Int, b: Int): Double {
        val la = luminance(a); val lb = luminance(b)
        return (maxOf(la, lb) + 0.05) / (minOf(la, lb) + 0.05)
    }
}
