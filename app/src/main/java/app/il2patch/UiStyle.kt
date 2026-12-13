package app.il2patch

import android.content.res.Configuration
import android.graphics.Typeface
import androidx.core.content.res.ResourcesCompat
import android.graphics.drawable.GradientDrawable
import android.view.View
import com.google.android.material.color.MaterialColors

// Colours, drawables, fonts and night-mode check.
// These are extension functions of MainActivity: same code as before, moved out of the 3,000-line class.

// ---------- Material You helpers ----------
internal fun MainActivity.dp(v: Int) = (v * resources.displayMetrics.density).toInt()

// MODERN COLORS — hardcoded, NOT from themes.xml.
// Why: themes.xml in your repo still has the OLD purple/grey. If we read from
// MaterialColors.getColor(), the old theme wins and the app still looks old.
// Light and dark palettes.
internal fun MainActivity.cPrimary(): Int = if (isNightNow()) 0xFFC4B5FD.toInt() else 0xFF4A44D6.toInt() // demo lavender

internal fun MainActivity.cOnPrimaryContainer(): Int = if (isNightNow()) 0xFFE8E8E8.toInt() else 0xFF1A1A1A.toInt()

internal fun MainActivity.cPrimaryContainer(): Int = if (isNightNow()) 0xFF303030.toInt() else 0xFFE8E0FF.toInt() // demo card-2

internal fun MainActivity.cOnSurface(): Int = if (isNightNow()) 0xFFE8E8E8.toInt() else 0xFF1E1B2E.toInt() // main text: light gray, lighter than #2B2B2B bg

internal fun MainActivity.cOnVariant(): Int = if (isNightNow()) 0xFFBFBFBF.toInt() else 0xFF5A5A6A.toInt() // secondary text: mid light gray

internal fun MainActivity.cError(): Int = if (isNightNow()) 0xFFF2B8B5.toInt() else 0xFFB3261E.toInt()

internal fun MainActivity.cSuccess(): Int = if (isNightNow()) 0xFF4ADE80.toInt() else 0xFF167045.toInt() // darkened for contrast (>= 4.5:1) on the light card colours

internal fun MainActivity.cWarning(): Int = if (isNightNow()) 0xFFFBBF24.toInt() else 0xFF8F5400.toInt() // darkened for contrast (>= 4.5:1) on the light card colours

// ---- Design system ----
// Light: white bg, pastel cards. Dark: near-black bg, gradient cards.
// All cards 28dp, all buttons pill 28dp, floating pill bottom nav.
internal fun MainActivity.isNight(): Boolean = isNightNow()

// Page background: DARK GRAY 0xFF2B2B2B in dark mode — not black, not purple.
// Cards sit one shade lighter so they still read as cards.
internal fun MainActivity.cBg(): Int = if (isNight()) 0xFF2B2B2B.toInt() else 0xFFFFFFFF.toInt()

internal fun MainActivity.cCardBg(): Int = if (isNight()) 0xFF242424.toInt() else 0xFFF2F0FA.toInt() // demo card

internal fun MainActivity.cCardBg2(): Int = if (isNight()) 0xFF303030.toInt() else 0xFFE8E0F5.toInt() // demo card-2

internal fun MainActivity.gradDrawable(start: Int, end: Int, radiusDp: Int = 28): GradientDrawable =
    GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(start, end)).apply { cornerRadius = dp(radiusDp).toFloat() }

internal fun MainActivity.pillDrawable(color: Int, radiusDp: Int = 28): GradientDrawable =
    GradientDrawable().apply { setColor(color); cornerRadius = dp(radiusDp).toFloat() }

// Demo: hairline border #3D3D3D + demo gradient teal -> sky -> blue
internal fun MainActivity.cBorder(): Int = if (isNight()) 0xFF3D3D3D.toInt() else 0xFFCFCFCF.toInt() // outline must be visible on white too

internal fun MainActivity.outlineDrawable(radiusDp: Int = Ui.R_FIELD): GradientDrawable =
    GradientDrawable().apply { setColor(android.graphics.Color.TRANSPARENT); cornerRadius = dp(radiusDp).toFloat(); setStroke(dp(1), cBorder()) }

internal fun MainActivity.loadFont(resName: String, fallback: Typeface): Typeface = fontCache.getOrPut(resName) {
    try {
        val id = resources.getIdentifier(resName, "font", packageName)
        if (id != 0) ResourcesCompat.getFont(this, id) ?: fallback else fallback
    } catch (e: Exception) { fallback }
}

internal fun MainActivity.fontTitle(): Typeface = loadFont("space_grotesk_bold", Typeface.create("sans-serif-medium", Typeface.BOLD))

internal fun MainActivity.fontBody(): Typeface = loadFont("manrope_regular", Typeface.create("sans-serif", Typeface.NORMAL))

internal fun MainActivity.fontBodyMedium(): Typeface = loadFont("manrope_semibold", Typeface.create("sans-serif-medium", Typeface.NORMAL))

internal fun MainActivity.fontMono(): Typeface = loadFont("jetbrains_mono_regular", Typeface.MONOSPACE)

// Button palette — contrast-safe in BOTH themes. The old bug: Material default =
// light-lavender fill + WHITE text. In dark mode that is white-on-lavender =
// invisible ("Restore original" in your screenshot). Rule: primary fill is
// lavender in dark -> DARK text, dark-purple in light -> WHITE text. Never white-on-lavender.
internal fun MainActivity.primaryText(): Int = if (isNightNow()) 0xFF1E1B2E.toInt() else 0xFFFFFFFF.toInt()

internal fun MainActivity.primaryFill(): Int = if (isNightNow()) 0xFFC4B5FD.toInt() else 0xFF4A44D6.toInt()

// System bars (the black circles in the screenshots): status bar + Android nav bar must
// match the app theme, and their ICONS must flip too. Light theme = dark icons on
// white bars, dark theme = light icons on dark bars. Without this the icons are
// white-on-white (light) or grey-on-dark (dark) = invisible.
internal fun MainActivity.applySystemBars() {
    val night = isNightNow()
    window.statusBarColor = if (night) 0xFF2B2B2B.toInt() else 0xFFFFFFFF.toInt()
    window.navigationBarColor = if (night) 0xFF242424.toInt() else 0xFFFFFFFF.toInt()
    @Suppress("DEPRECATION")
    val flags = window.decorView.systemUiVisibility
    @Suppress("DEPRECATION")
    window.decorView.systemUiVisibility = if (night) flags and View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR.inv() and View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR.inv()
        else flags or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
}

internal fun MainActivity.isNightNow(): Boolean =
    (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
