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

/** Active colour theme, or null for Classic (the original look, driven by System / Dark / Light). */
/** Night mode to apply: a theme forces Dark or Light, Classic uses the saved System / Dark / Light choice. */
internal fun MainActivity.savedNightMode(): Int =
    pal()?.let { if (it.dark) androidx.appcompat.app.AppCompatDelegate.MODE_NIGHT_YES else androidx.appcompat.app.AppCompatDelegate.MODE_NIGHT_NO }
        ?: prefs.getInt("night", androidx.appcompat.app.AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM)

internal fun MainActivity.pal(): Palette? = Themes.byId(prefs.getString("theme_id", Themes.CLASSIC))

// MODERN COLORS — hardcoded, NOT from themes.xml.
// Why: themes.xml in your repo still has the OLD purple/grey. If we read from
// MaterialColors.getColor(), the old theme wins and the app still looks old.
// Light and dark palettes.
internal fun MainActivity.cPrimary(): Int = pal()?.primary ?: if (isNightNow()) 0xFFC4B5FD.toInt() else 0xFF4A44D6.toInt() // demo lavender

internal fun MainActivity.cOnPrimaryContainer(): Int = pal()?.onSurface ?: if (isNightNow()) 0xFFE8E8E8.toInt() else 0xFF1A1A1A.toInt()

internal fun MainActivity.cPrimaryContainer(): Int = pal()?.card2 ?: if (isNightNow()) 0xFF303030.toInt() else 0xFFE8E0FF.toInt() // demo card-2

internal fun MainActivity.cOnSurface(): Int = pal()?.onSurface ?: if (isNightNow()) 0xFFE8E8E8.toInt() else 0xFF1E1B2E.toInt() // main text: light gray, lighter than #2B2B2B bg

internal fun MainActivity.cOnVariant(): Int = pal()?.onVariant ?: if (isNightNow()) 0xFFBFBFBF.toInt() else 0xFF5A5A6A.toInt() // secondary text: mid light gray

internal fun MainActivity.cError(): Int = if (isNightNow()) 0xFFF2B8B5.toInt() else 0xFFB3261E.toInt()

internal fun MainActivity.cSuccess(): Int = if (isNightNow()) 0xFF4ADE80.toInt() else 0xFF167045.toInt() // darkened for contrast (>= 4.5:1) on the light card colours

internal fun MainActivity.cWarning(): Int = if (isNightNow()) 0xFFFBBF24.toInt() else 0xFF8F5400.toInt() // darkened for contrast (>= 4.5:1) on the light card colours

// ---- Design system ----
// Light: white bg, pastel cards. Dark: near-black bg, gradient cards.
// All cards 28dp, all buttons pill 28dp, floating pill bottom nav.
internal fun MainActivity.isNight(): Boolean = isNightNow()

// Page background: DARK GRAY 0xFF2B2B2B in dark mode — not black, not purple.
// Cards sit one shade lighter so they still read as cards.
internal fun MainActivity.cBg(): Int = pal()?.bg ?: if (isNight()) 0xFF2B2B2B.toInt() else 0xFFFFFFFF.toInt()

internal fun MainActivity.cCardBg(): Int = pal()?.card ?: if (isNight()) 0xFF242424.toInt() else 0xFFF2F0FA.toInt() // demo card

internal fun MainActivity.cCardBg2(): Int = pal()?.card2 ?: if (isNight()) 0xFF303030.toInt() else 0xFFE8E0F5.toInt() // demo card-2

internal fun MainActivity.gradDrawable(start: Int, end: Int, radiusDp: Int = 28): GradientDrawable =
    GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(start, end)).apply { cornerRadius = dp(radiusDp).toFloat() }

internal fun MainActivity.pillDrawable(color: Int, radiusDp: Int = 28): GradientDrawable =
    GradientDrawable().apply { setColor(color); cornerRadius = dp(radiusDp).toFloat() }

// Demo: hairline border #3D3D3D + demo gradient teal -> sky -> blue
internal fun MainActivity.cBorder(): Int = pal()?.border ?: if (isNight()) 0xFF3D3D3D.toInt() else 0xFFCFCFCF.toInt() // outline must be visible on white too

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
internal fun MainActivity.primaryText(): Int = pal()?.onPrimary ?: if (isNightNow()) 0xFF1E1B2E.toInt() else 0xFFFFFFFF.toInt()

internal fun MainActivity.primaryFill(): Int = pal()?.primary ?: if (isNightNow()) 0xFFC4B5FD.toInt() else 0xFF4A44D6.toInt()

/** Page background: a solid colour, or a soft gradient for themes that define two colours. */
internal fun MainActivity.bgDrawable(): android.graphics.drawable.Drawable {
    val p = pal()
    return if (p != null && p.bgEnd != p.bg) GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(p.bg, p.bgEnd))
    else android.graphics.drawable.ColorDrawable(cBg())
}

/** Opaque dialog surface with rounded corners (null = leave the Material default, used by Classic). */
internal fun MainActivity.dialogBgOrNull(): android.graphics.drawable.Drawable? = pal()?.let {
    GradientDrawable().apply { setColor(it.dialog); cornerRadius = dp(28).toFloat(); setStroke(dp(1), it.border) }
}

/** Dialog builder that follows the colour theme. */
internal fun MainActivity.themedDialog(): com.google.android.material.dialog.MaterialAlertDialogBuilder =
    com.google.android.material.dialog.MaterialAlertDialogBuilder(this).also { b -> dialogBgOrNull()?.let { b.setBackground(it) } }

/** Colour theme for an input: cursor, selection handles, highlight and underline follow the accent (themes only). */
internal fun MainActivity.tintEdit(e: android.widget.EditText) {
    if (pal() == null) return
    val c = cPrimary()
    e.highlightColor = (c and 0x00FFFFFF) or 0x55000000
    e.backgroundTintList = android.content.res.ColorStateList.valueOf(c)
    e.setTextColor(cOnSurface()); e.setHintTextColor(cOnVariant())
    if (android.os.Build.VERSION.SDK_INT >= 29) {
        e.textCursorDrawable?.mutate()?.setTint(c)
        e.textSelectHandle?.mutate()?.setTint(c)
        e.textSelectHandleLeft?.mutate()?.setTint(c)
        e.textSelectHandleRight?.mutate()?.setTint(c)
    }
}

// ---- Display and behaviour switches (Settings) ----
internal fun MainActivity.hapticOn(): Boolean = prefs.getBoolean("haptic", true)
internal fun MainActivity.compactOn(): Boolean = prefs.getBoolean("compact", false)
internal fun MainActivity.noAnimOn(): Boolean = prefs.getBoolean("no_anim", false) || systemAnimationsOff()

/** True when Android's own "Remove animations" / animator scale 0 is on, so the app follows it. */
internal fun MainActivity.systemAnimationsOff(): Boolean = try {
    android.provider.Settings.Global.getFloat(contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
} catch (_: Exception) { false }
internal fun MainActivity.fontPct(): Int = prefs.getInt("font_pct", 100).coerceIn(80, 130)

/** A light tick when haptics are on. */
internal fun MainActivity.tick(v: View) {
    if (hapticOn()) v.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP)
}

// Small colours that used to be hard-coded in several files. Classic returns the original values.
internal fun MainActivity.cFieldStroke(): Int = if (pal() == null && isNight()) 0xFF5A5A5A.toInt() else cBorder()
internal fun MainActivity.cChipText(): Int = pal()?.onSurface ?: if (isNightNow()) 0xFFE8E8E8.toInt() else 0xFF1E1B2E.toInt()
internal fun MainActivity.cTonalFill(): Int = pal()?.let { Themes.blend(it.primary, it.card2, 0.22f) } ?: if (isNightNow()) 0xFF352F4F.toInt() else 0xFFE8E0FF.toInt()
internal fun MainActivity.cDangerFill(): Int = pal()?.let { Themes.blend(cError(), it.card2, 0.22f) } ?: if (isNightNow()) 0xFF3D2323.toInt() else 0xFFFDECEA.toInt()
internal fun MainActivity.cSubtleFill(): Int = if (isNight()) 0x22FFFFFF else 0x14000000
internal fun MainActivity.cSwitchOnTrack(): Int = primaryFill()
internal fun MainActivity.cSwitchOnThumb(): Int = pal()?.onPrimary ?: if (isNightNow()) 0xFF1E1B2E.toInt() else 0xFFFFFFFF.toInt()
internal fun MainActivity.cSwitchOffTrack(): Int = pal()?.let { Themes.blend(it.onSurface, it.bg, 0.18f) } ?: if (isNightNow()) 0xFF3D3D3D.toInt() else 0xFFD9D9E3.toInt()
internal fun MainActivity.cSwitchOffThumb(): Int = pal()?.onVariant ?: if (isNightNow()) 0xFF8A8A8A.toInt() else 0xFF6B6B7A.toInt()

// System bars (the black circles in the screenshots): status bar + Android nav bar must
// match the app theme, and their ICONS must flip too. Light theme = dark icons on
// white bars, dark theme = light icons on dark bars. Without this the icons are
// white-on-white (light) or grey-on-dark (dark) = invisible.
internal fun MainActivity.applySystemBars() {
    val night = isNightNow()
    val p = pal()
    window.statusBarColor = p?.bg ?: if (night) 0xFF2B2B2B.toInt() else 0xFFFFFFFF.toInt()
    window.navigationBarColor = p?.bgEnd ?: if (night) 0xFF242424.toInt() else 0xFFFFFFFF.toInt()
    @Suppress("DEPRECATION")
    val flags = window.decorView.systemUiVisibility
    @Suppress("DEPRECATION")
    window.decorView.systemUiVisibility = if (night) flags and View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR.inv() and View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR.inv()
        else flags or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
    // Full screen (Settings): hide the status bar; a swipe from the top shows it briefly.
    val fullscreen = prefs.getBoolean("fullscreen", false)
    if (android.os.Build.VERSION.SDK_INT >= 28) {
        // Without this the camera cut-out area stays a black bar when the status bar is hidden.
        val lp = window.attributes
        lp.layoutInDisplayCutoutMode = if (fullscreen) android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            else android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_DEFAULT
        window.attributes = lp
    }
    val bars = androidx.core.view.WindowInsetsControllerCompat(window, window.decorView)
    if (fullscreen) {
        bars.systemBarsBehavior = androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        bars.hide(androidx.core.view.WindowInsetsCompat.Type.statusBars())
    } else bars.show(androidx.core.view.WindowInsetsCompat.Type.statusBars())
}

internal fun MainActivity.isNightNow(): Boolean =
    (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
