package app.il2patch

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.content.SharedPreferences
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import androidx.core.content.res.ResourcesCompat
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import android.text.InputType
import android.text.TextUtils
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.animation.DecelerateInterpolator
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.HorizontalScrollView
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import com.google.android.material.R as MR
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.navigation.NavigationBarView
import com.google.android.material.progressindicator.LinearProgressIndicator
import com.google.android.material.snackbar.Snackbar
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import java.io.BufferedWriter
import kotlin.math.sin
import kotlin.random.Random
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.nio.ByteBuffer
import app.il2patch.ui.theme.Il2PatchTheme

class MainActivity : AppCompatActivity() {
    companion object {
        private const val REQ_PICK = 1
        private const val REQ_SAVE_COPY = 2
        private const val REQ_BUILD_APK = 3
        private const val REQ_LOAD_PATCHES = 4
        private const val REQ_SAVE_PATCHES = 5
        private const val REQ_PICK_META = 6
        private const val REQ_SAVE_JSON = 7
        private const val REQ_SAVE_SUGG = 8
        private const val REQ_EXPORT_PROFILE = 9
        private const val REQ_IMPORT_PROFILE = 10
        private const val REQ_EXPORT_PRESET = 11
        private const val REQ_IMPORT_PRESET = 12
        private const val REQ_EXPORT_SMART = 13
        private const val REQ_IMPORT_SMART = 14
    }

    private val st = AppState
    private lateinit var work: File
    private lateinit var prefs: SharedPreferences
    private var busy = 0
    private lateinit var progress: LinearProgressIndicator
    private lateinit var statusText: TextView
    private lateinit var nav: BottomNavigationView
    private lateinit var selBar: LinearLayout     // floating "N selected — Patch / Clear" bar on Find
    private lateinit var selBarText: TextView
    private lateinit var pages: List<View>
    private val navIds = listOf(R.id.nav_start, R.id.nav_find, R.id.nav_patch, R.id.nav_settings)
    private var curPage = 0
    private lateinit var hintText: TextView
    private lateinit var targetCard: MaterialCardView
    private lateinit var offsetField: Field
    private lateinit var rvaSwitch: MaterialSwitch
    private val segButtons = ArrayList<MaterialButton>() // Patch Value/Bytes/List/Search — plain chips, NOT a toggle group
    private lateinit var sections: List<View>
    private var curSeg = 0
    private lateinit var filesInfoStatus: TextView // beside "Files Info:" — "No Files Loaded." when empty
    // Import choice: ONE route at a time. APK route (top button) or folder route (libil2cpp.so / metadata rows).
    private var apkPick = false
    private var apkImportBtn: MaterialButton? = null
    private var libImportBtn: MaterialButton? = null
    private var metaImportBtn: MaterialButton? = null
    private var closeFilesBtn: MaterialButton? = null
    private var importNote: TextView? = null
    private lateinit var filesInfoBody: LinearLayout // rebuilt by refreshFilesInfo()
    private lateinit var autoSwitch: MaterialSwitch
    private lateinit var bytesField: Field
    private lateinit var lenField: Field
    private lateinit var patchResult: TextView
    private val typeButtons = ArrayList<MaterialButton>() // Patch long/int/bool/float/double — plain chips
    private var curType = 0
    private val types = listOf("long", "int", "bool", "float", "double")
    private lateinit var valueField: Field
    private lateinit var returnResult: TextView
    private lateinit var batchField: Field
    private lateinit var dryCheck: MaterialSwitch
    private lateinit var batchResult: TextView
    private lateinit var patternField: Field
    private lateinit var searchResult: TextView
    private lateinit var gemsView: GemsView
    private var gemsEnabled = true
    private lateinit var metaText: TextView
    private lateinit var sumText: TextView
    private lateinit var techBox: LinearLayout // Find: the technical-details report, shown as a tidy table
    // (catGroup removed — Find chips are plain buttons now, selection lives in selectedCats)
    private val cats = listOf(
        "Resources", "Ads", "Premium", "Unlocks", "Timers", "Tutorial", "Achievements", "God Mode", "Damage",
        "Stats", "Weapons", "Movement", "Enemy", "Map", "Save", "Shop", "Daily", "Settings", "Vehicle", "Bars"
    )
    private lateinit var filterField: Field
    private lateinit var sugList: LinearLayout
    private lateinit var emptyText: TextView
    private lateinit var moreBtn: MaterialButton
    private var sugLimit = 25 // 25 shown first, +25 per "Show more" tap
    // Search debounce: typing "gems" fired 4 full rebuilds (sort + recount + rebuild
    // every card). Now it waits 150ms after the last keystroke and rebuilds once.
    private val filterDebounce = Runnable { sugLimit = 25; renderSuggestions() }
    // ---------- ALL-12 FEATURES state (all in-memory / prefs / app-private files — no AppState change) ----------
    private class HistEntry(val off: Long, val old: ByteArray, val new: ByteArray, val label: String, val time: Long = System.currentTimeMillis())
    private val history = ArrayList<HistEntry>() // 3. patch history, this session
    private var backupFile: File? = null // 1. auto-backup of the pristine file
    private var lastPatch: HistEntry? = null // 8. last patch, for Compare
    private var showFavsOnly = false // 5. Favorites filter
    private var findFilterMode = 0 // Phase 3: 0=All, 1=Patched, 2=Unpatched
    private var selectedGroup = "All"
    private val chipGroups = mapOf(
        "Money" to listOf("Resources", "Shop", "Daily", "Premium"),
        "Gameplay" to listOf("God Mode", "Damage", "Stats", "Weapons", "Movement", "Enemy", "Vehicle", "Map", "Bars"),
        "Annoyances" to listOf("Ads", "Tutorial", "Achievements"),
        "System" to listOf("Save", "Settings")
    )
    private fun hintTier(s: Suggestion): Int {
        val m = (s.cls + "." + s.method).lowercase()
        if (m.contains("save") || m.contains("verify") || m.contains("purchase") || m.contains("check") || s.category == "Save" || s.category == "Settings") return 2 // risky
        if (m.startsWith("get") || m.startsWith("is") || m.startsWith("has") || s.kind == "bool") return 0 // safe getter
        return 1 // powerful setter / action
    }
    private fun whyText(s: Suggestion): String {
        val tier = hintTier(s)
        val what = when (s.category) {
            "Resources" -> "controls a currency / resource the shop shows"
            "Ads" -> "controls whether an ad shows"
            "Premium" -> "controls premium / VIP status"
            "Unlocks" -> "controls whether something is unlocked"
            "Timers" -> "controls a wait / cooldown timer"
            "God Mode" -> "controls health / invincibility"
            "Damage" -> "controls damage dealt"
            "Stats" -> "controls a player stat"
            "Weapons" -> "controls a weapon"
            "Movement" -> "controls speed / movement"
            "Enemy" -> "controls enemies"
            "Map" -> "controls the map / location"
            "Save" -> "writes your save — backup first"
            "Shop" -> "controls shop prices / buying"
            "Daily" -> "controls daily rewards"
            "Settings" -> "controls a game setting — can affect checks"
            else -> "controls " + s.category.lowercase()
        }
        return when (tier) {
            0 -> "Safe: $what. Patching its return value usually just works."
            2 -> "Risky: $what. Backup first, test in-game, Undo if it breaks."
            else -> "Powerful: $what. Test in-game, Undo if it breaks."
        }
    }
    private val selectedKeys = LinkedHashSet<String>() // 9. batch selection in Find
    private val patchedKeys = HashSet<String>() // 11. patched-this-session markers
    private val appliedSugs = LinkedHashMap<String, Suggestion>() // same, kept whole so a smart profile can be saved
    private fun markPatched(s: Suggestion) { patchedKeys.add(sugKey(s)); patchedRvas.add(s.rva); appliedSugs[sugKey(s)] = s }
    private fun clearPatched() { patchedKeys.clear(); patchedRvas.clear(); appliedSugs.clear() }
    private val patchedRvas = HashSet<Long>() // same, by RVA — patching from the Patch tab (by address) never added a sugKey, so New showed everything
    private lateinit var historyList: LinearLayout // Start: patch history rows
    private lateinit var clearHistoryBtn: MaterialButton // Start: hidden when history is empty
    private lateinit var recentList: LinearLayout // Find: recently patched rows
    private lateinit var patchSelectedBtn: MaterialButton // Find: "Patch selected (n)"
    private lateinit var patchAllBtn: MaterialButton // Find: hidden when no suggestions
    private lateinit var addBatchBtn: MaterialButton // Find: hidden when no suggestions
    private lateinit var techDetailsBtn: MaterialButton // Find: hidden until something is analysed
    private var analyzing = false // guards double-tap Analyze
    @Volatile private var cancelAnalyze = false // 3. Cancel Analyze flag — checked on every analyzer progress callback
    private lateinit var cancelAnalyzeBtn: MaterialButton // 3. Find: Cancel button, only visible while analyzing
    private class AnalyzeCancelled : Exception("cancelled by user") // 3. thrown from the analyze callback to stop the loop early
    private var pendingProfileExport: String? = null // 4. profile name waiting for the save-file picker

    private val presets = listOf(
        "ARM64: return true" to "mov w0, #1; ret",
        "ARM64: return false / 0" to "mov w0, #0; ret",
        "ARM64: return int 999" to "reti 999",
        "ARM64: return float 1.0" to "retf 1.0",
        "ARM64: NOP" to "nop",
        "ARM64: RET only" to "ret",
        "ARM32: return true" to "mov r0, #1; bx lr",
        "ARM32: return false / 0" to "mov r0, #0; bx lr",
        "ARM32: NOP" to "nop",
        "Any arch: return long 10000" to "return long 10000"
    )

    // ---------- Material You helpers ----------
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    // MODERN COLORS — hardcoded, NOT from themes.xml.
    // Why: themes.xml in your repo still has the OLD purple/grey. If we read from
    // MaterialColors.getColor(), the old theme wins and the app still looks old.
    // Light and dark palettes.
    private fun cPrimary(): Int = if (isNightNow()) 0xFFC4B5FD.toInt() else 0xFF4A44D6.toInt() // demo lavender
    private fun cOnPrimaryContainer(): Int = if (isNightNow()) 0xFFE8E8E8.toInt() else 0xFF1A1A1A.toInt()
    private fun cPrimaryContainer(): Int = if (isNightNow()) 0xFF303030.toInt() else 0xFFE8E0FF.toInt() // demo card-2
    private fun cOnSurface(): Int = if (isNightNow()) 0xFFE8E8E8.toInt() else 0xFF1E1B2E.toInt() // main text: light gray, lighter than #2B2B2B bg
    private fun cOnVariant(): Int = if (isNightNow()) 0xFFBFBFBF.toInt() else 0xFF5A5A6A.toInt() // secondary text: mid light gray
    private fun cError(): Int = if (isNightNow()) 0xFFF2B8B5.toInt() else 0xFFB3261E.toInt()
    private fun cSuccess(): Int = if (isNightNow()) 0xFF4ADE80.toInt() else 0xFF1E8E5A.toInt() // green was too dark on #2B2B2B
    private fun cWarning(): Int = if (isNightNow()) 0xFFFBBF24.toInt() else 0xFFB26A00.toInt() // orange was too dark on #2B2B2B
    // ---- Design system ----
    // Light: white bg, pastel cards. Dark: near-black bg, gradient cards.
    // All cards 28dp, all buttons pill 28dp, floating pill bottom nav.
    private fun isNight(): Boolean = isNightNow()
    // Page background: DARK GRAY 0xFF2B2B2B in dark mode — not black, not purple.
    // Cards sit one shade lighter so they still read as cards.
    private fun cBg(): Int = if (isNight()) 0xFF2B2B2B.toInt() else 0xFFFFFFFF.toInt()
    private fun cCardBg(): Int = if (isNight()) 0xFF242424.toInt() else 0xFFF2F0FA.toInt() // demo card
    private fun cCardBg2(): Int = if (isNight()) 0xFF303030.toInt() else 0xFFE8E0F5.toInt() // demo card-2
    private fun gradDrawable(start: Int, end: Int, radiusDp: Int = 28): GradientDrawable =
        GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(start, end)).apply { cornerRadius = dp(radiusDp).toFloat() }
    private fun pillDrawable(color: Int, radiusDp: Int = 28): GradientDrawable =
        GradientDrawable().apply { setColor(color); cornerRadius = dp(radiusDp).toFloat() }
    // Demo: hairline border #3D3D3D + demo gradient teal -> sky -> blue
    private fun cBorder(): Int = if (isNight()) 0xFF3D3D3D.toInt() else 0xFFCFCFCF.toInt() // outline must be visible on white too
    private fun outlineDrawable(radiusDp: Int = 14): GradientDrawable =
        GradientDrawable().apply { setColor(android.graphics.Color.TRANSPARENT); cornerRadius = dp(radiusDp).toFloat(); setStroke(dp(1), cBorder()) }

    // Fonts = demo Combo 3: Space Grotesk titles, Manrope body, JetBrains Mono code.
    // Loaded by NAME so the app still builds/runs if the font files are not added yet:
    // add res/font/space_grotesk_bold.ttf, manrope_regular.ttf, manrope_semibold.ttf,
    // jetbrains_mono_regular.ttf (Google Fonts, free) and the demo fonts appear.
    // Without them it falls back to the system fonts below — no crash.
    private val fontCache = mutableMapOf<String, Typeface>()
    private fun loadFont(resName: String, fallback: Typeface): Typeface = fontCache.getOrPut(resName) {
        try {
            val id = resources.getIdentifier(resName, "font", packageName)
            if (id != 0) ResourcesCompat.getFont(this, id) ?: fallback else fallback
        } catch (e: Exception) { fallback }
    }
    private fun fontTitle(): Typeface = loadFont("space_grotesk_bold", Typeface.create("sans-serif-medium", Typeface.BOLD))
    private fun fontBody(): Typeface = loadFont("manrope_regular", Typeface.create("sans-serif", Typeface.NORMAL))
    private fun fontBodyMedium(): Typeface = loadFont("manrope_semibold", Typeface.create("sans-serif-medium", Typeface.NORMAL))
    private fun fontMono(): Typeface = loadFont("jetbrains_mono_regular", Typeface.MONOSPACE)

    private fun tv(text: CharSequence, style: Int = MR.style.TextAppearance_Material3_BodyMedium) =
        TextView(this).apply { this.text = text; setTextAppearance(style); typeface = fontBody(); setTextColor(cOnSurface().toInt()) } // default: light gray in dark mode, never theme-dark

    // No emoji in titles. Titles are clean text, 22sp bold.
    // Emoji made every card look like a 2018 tutorial app.
    private fun cleanText(s: String): String {
        // Strip leading emoji / symbols / numbers like "📂  1 — ", "🔍  ", "1️⃣ "
        var r = s.trim()
        // Remove leading non-letter runs (emoji, digits, dashes)
        while (r.isNotEmpty() && (!r[0].isLetter() || r[0] == '\u2139')) r = r.drop(1).trimStart() // ℹ is 'letterlike' so isLetter() keeps it — drop it too
        // Collapse "1 — Open" -> "Open"
        if (r.length > 2 && r[0].isDigit()) r = r.drop(1).trimStart('—','-',' ').trimStart()
        return r.ifEmpty { s }
    }
    private fun title(t: String) = tv(cleanText(t), MR.style.TextAppearance_Material3_TitleLarge).apply {
        typeface = fontTitle(); setTextColor(cOnSurface().toInt()); setPadding(0, 0, 0, dp(2)); textSize = 22f; letterSpacing = -0.01f
    }
    private fun subtitle(t: String) = tv(t, MR.style.TextAppearance_Material3_BodyMedium).apply {
        // NO maxLines / ellipsize — the 2-line cap cut subtitles off mid-sentence, e.g.
        // "…Best for…" under "Make the function return a value". Subtitles wrap fully now.
        typeface = fontBody(); setTextColor(cOnVariant().toInt()); setPadding(0, 0, 0, dp(8)); setLineSpacing(0f, 1.15f); textSize = 14f
    }
    // Section header: coloured by location, e.g. "💎  1  FILES" in Find, "✏️  VALUE" in Patch
    private fun label(t: String, color: Int = cPrimary()) = tv(cleanText(t).uppercase(), MR.style.TextAppearance_Material3_LabelLarge).apply {
        typeface = fontTitle(); letterSpacing = 0.12f; setTextColor(color.toInt()); setPadding(dp(4), dp(16), 0, dp(6)); textSize = 13f
    }
    private fun hint(t: String, color: Int = cOnVariant()) = tv(t, MR.style.TextAppearance_Material3_BodySmall).apply {
        typeface = fontBody(); setTextColor(color.toInt()); setLineSpacing(0f, 1.2f)
    }
    private fun hintSuccess(t: String) = hint(t, cSuccess())


    private fun <T : View> T.top(v: Int): T {
        layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(v) }; return this
    }
    private fun View.enter(delay: Long = 0) {
        alpha = 0f; translationY = dp(14).toFloat()
        animate().alpha(1f).translationY(0f).setStartDelay(delay).setDuration(260)
            .setInterpolator(DecelerateInterpolator()).start()
    }
    private fun toggle(v: View) {
        if (v.visibility == View.VISIBLE) v.visibility = View.GONE
        else { v.visibility = View.VISIBLE; v.alpha = 0f; v.animate().alpha(1f).setDuration(200).start() }
    }
    // Button palette — contrast-safe in BOTH themes. The old bug: Material default =
    // light-lavender fill + WHITE text. In dark mode that is white-on-lavender =
    // invisible ("Restore original" in your screenshot). Rule: primary fill is
    // lavender in dark -> DARK text, dark-purple in light -> WHITE text. Never white-on-lavender.
    private fun primaryText(): Int = if (isNightNow()) 0xFF1E1B2E.toInt() else 0xFFFFFFFF.toInt()
    private fun primaryFill(): Int = if (isNightNow()) 0xFFC4B5FD.toInt() else 0xFF4A44D6.toInt()
    private fun btn(text: String, kind: Int = 2, f: () -> Unit): MaterialButton {
        val b = when (kind) {
            1 -> MaterialButton(this).apply { backgroundTintList = android.content.res.ColorStateList.valueOf(if (isNightNow()) 0xFF352F4F.toInt() else 0xFFE8E0FF.toInt()); setTextColor(cPrimary().toInt()) } // tonal: purple tint + purple text so it never looks disabled
            2 -> MaterialButton(this, null, MR.attr.materialButtonOutlinedStyle).apply { setTextColor(cPrimary().toInt()) } // outline, lavender/dark-purple text — never white
            3 -> MaterialButton(this).apply { backgroundTintList = android.content.res.ColorStateList.valueOf(if (isNightNow()) 0xFF3D2323.toInt() else 0xFFFDECEA.toInt()); setTextColor(cError().toInt()) } // danger
            else -> MaterialButton(this).apply { backgroundTintList = android.content.res.ColorStateList.valueOf(primaryFill()); setTextColor(primaryText()) } // primary
        }
        b.text = text; b.isAllCaps = false
        b.maxLines = 1; b.ellipsize = android.text.TextUtils.TruncateAt.END // 1 line, always — "Restore original…" wrapped and got its bottom cut off
        b.minimumWidth = 0
        b.typeface = fontBodyMedium(); b.textSize = 13.5f; b.cornerRadius = dp(28); b.minimumHeight = dp(48); b.height = dp(48) // same height for every style
        b.insetTop = 0; b.insetBottom = 0
        b.setPadding(dp(8), 0, dp(8), 0)
        b.setOnClickListener { v ->
            v.animate().scaleX(0.96f).scaleY(0.96f).setDuration(70).withEndAction {
                v.animate().scaleX(1f).scaleY(1f).setDuration(120).start()
            }.start(); f()
        }
        return b
    }
    // ---------- COMPACT suggestion-card buttons — ONE row, NOTHING clipped ----------
    // The normal btn() is 56dp tall with big padding, and row() splits the width
    // EQUALLY — that is why "Apply fix" got squeezed and the card needed 2 rows.
    // These compact buttons size to their OWN text (wrap content), use 12sp text
    // and 8dp side padding, and sit in a wrap-content row with 4dp gaps — so all 5
    // controls fit on one row on a 360dp-wide phone with every label fully visible.
    private fun compactBtn(text: String, kind: Int = 2, f: () -> Unit): MaterialButton {
        val b = if (kind == 0) MaterialButton(this).apply { backgroundTintList = android.content.res.ColorStateList.valueOf(primaryFill()); setTextColor(primaryText()) } // filled = Apply fix
        else MaterialButton(this, null, MR.attr.materialButtonOutlinedStyle) // outline = star / Copy / Edit
        b.text = text; b.isAllCaps = false
        b.typeface = fontBodyMedium(); b.textSize = 12.5f
        b.cornerRadius = dp(10); b.minimumHeight = dp(32); b.minimumWidth = 0
        b.setPadding(dp(6), 0, dp(6), 0)
        b.insetTop = 0; b.insetBottom = 0
        b.maxLines = 1 // NO ellipsize — the button is as wide as its text, so nothing is ever cut
        b.setOnClickListener { v ->
            v.animate().scaleX(0.96f).scaleY(0.96f).setDuration(70).withEndAction {
                v.animate().scaleX(1f).scaleY(1f).setDuration(120).start()
            }.start(); f()
        }
        return b
    }
    private fun row(vararg views: View): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(8), 0, 0)
        views.forEachIndexed { i, v -> addView(v, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { if (i > 0) marginStart = dp(8) }) }
    }
    // ONE chip look everywhere: selected = demo gradient (teal -> sky -> blue),
    // unselected = transparent + hairline outline. Same painter for Find categories,
    // Patch Value/Bytes/List/Search, and Patch long/int/bool/float/double.
    // (MaterialButtonToggleGroup is NOT used anymore — it forces a joined pill bar
    // with dividers and its own checked colour, which is why Patch never matched Find.)
    private fun paintSingleChip(b: MaterialButton, selected: Boolean) {
        b.backgroundTintList = null // NEVER let Material tint + a null background decide the colour — that was the black-chip bug
        if (selected) { b.background = pillDrawable(primaryFill(), 24); b.setTextColor(primaryText()) }
        else { b.background = outlineDrawable(24); b.setTextColor(if (isNightNow()) 0xFFE8E8E8.toInt() else 0xFF1E1B2E.toInt()) }
    }
    // One row, NO scroll, NO clipping: weighted chips fill the card exactly.
    // 5 type chips: ~60dp each on a 360dp phone — "double" fits. 4 seg chips: ~77dp each.
    private fun singleChipRow(labels: List<String>, buttons: ArrayList<MaterialButton>, initial: Int, onPick: (Int) -> Unit, topMargin: Int = 4, scroll: Boolean = false): View {
        buttons.clear()
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        labels.forEachIndexed { idx, label ->
            val b = MaterialButton(this, null, MR.attr.materialButtonOutlinedStyle)
            b.id = View.generateViewId(); b.text = label; b.isAllCaps = false; b.isCheckable = true
            b.typeface = fontBodyMedium(); styleSegButton(b)
            b.setPadding(if (scroll) dp(16) else dp(4), 0, if (scroll) dp(16) else dp(4), 0)
            b.setOnClickListener { onPick(idx) }
            buttons.add(b)
            row.addView(b, if (scroll) LinearLayout.LayoutParams(WRAP_CONTENT, dp(48)).apply { if (idx > 0) marginStart = dp(6) }
                else LinearLayout.LayoutParams(0, dp(48), 1f).apply { if (idx > 0) marginStart = dp(6) })
        }
        buttons.forEachIndexed { idx, b -> paintSingleChip(b, idx == initial) }
        row.layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { this.topMargin = dp(topMargin) }
        if (!scroll) return row
        return HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(row)
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { this.topMargin = dp(topMargin) }
        }
    }
    private fun selectSeg(i: Int) {
        curSeg = i
        segButtons.forEachIndexed { idx, b -> paintSingleChip(b, idx == i) }
        if (::sections.isInitialized) showSeg(i)
    }
    private fun selectType(i: Int) {
        curType = i
        typeButtons.forEachIndexed { idx, b -> paintSingleChip(b, idx == i) }
    }
    private fun styleSegButton(b: MaterialButton) {
        b.cornerRadius = dp(24); b.textSize = 13f; b.isAllCaps = false
        b.insetTop = 0; b.insetBottom = 0
        b.minimumWidth = 0; b.minWidth = 0 // MaterialButton's default min-width pushes the last segment (Search) off-screen
        b.setPadding(dp(4), 0, dp(4), 0)
    }
    private fun isUiClass(s: Suggestion): Boolean =
        s.cls.contains("Btn", ignoreCase = true) || s.cls.contains("View", ignoreCase = true)
    private val selectedCats = mutableSetOf<String>()
    // Dropdown state (Find) — identical to the live Find Dropdowns demo.
    private var selectedCategoryDisplay = "All categories" // closed-pill summary of selectedCats — rebuilt by categoryDisplay(), never hand-set
    private lateinit var groupDropdownValue: TextView
    private lateinit var categoryDropdownValue: TextView
    private lateinit var filterDropdownValue: TextView
    private lateinit var groupHelperText: TextView
    private lateinit var categoryHelperText: TextView
    private lateinit var showingText: TextView
    // Cats visible for the current group: All -> all 20, otherwise that group's cats.
    private fun groupCats(): List<String> = if (selectedGroup == "All") cats else chipGroups[selectedGroup] ?: cats
    private fun categoryNameOf(display: String): String = display.substringBefore(" • ").trim()
    // Closed-pill summary: "⭐ Favorites" | "All categories • N" | "Resources • 69" |
    // "Resources, Ads • 283" | "Resources + 2 more • 400"
    private fun categoryDisplay(): String {
        if (showFavsOnly) return "⭐ Favorites"
        val total = st.suggestions.size
        val chosen = selectedCats.filter { it in groupCats() }
        if (chosen.isEmpty() || chosen.size >= groupCats().size) return "All categories • $total"
        val n = st.suggestions.count { it.category in chosen }
        return if (chosen.size == 1) "${chosen[0]} • $n"
        else if (chosen.size == 2) "${chosen[0]}, ${chosen[1]} • $n"
        else "${chosen[0]} + ${chosen.size - 1} more • $n"
    }
    // Category picker: same styled bottom sheet as the other dropdowns, but with
    // CHECKBOXES — tapping a row toggles it and STAYS OPEN, so you can tick
    // several categories. Done applies, All ticks/unticks everything.
    private fun showMultiCategoryDialog() {
        val dlg = android.app.Dialog(this)
        val chosen = (if (showFavsOnly) emptySet() else selectedCats.filter { it in groupCats() }).toMutableSet()
        var favs = showFavsOnly
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(8), dp(12), dp(8), dp(12)) }
        col.background = GradientDrawable().apply { setColor(cCardBg()); cornerRadius = dp(20).toFloat(); setStroke(dp(1), cBorder()) }
        col.addView(TextView(this).apply { text = "CATEGORY"; textSize = 11f; letterSpacing = 0.15f; typeface = fontTitle(); setTextColor(cPrimary()); setPadding(dp(16), dp(4), dp(16), dp(8)) })
        val scroll = android.widget.ScrollView(this)
        val listCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val rows = ArrayList<() -> Unit>()
        fun addRow(label: String, isSel: () -> Boolean, onTap: () -> Unit) {
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(16), dp(14), dp(16), dp(14)) }
            val box = TextView(this).apply { textSize = 18f; typeface = fontTitle(); setTextColor(cPrimary()); setPadding(0, 0, dp(12), 0) }
            val tv = TextView(this).apply { text = label; textSize = 15f; typeface = fontBodyMedium(); setTextColor(cOnSurface()) }
            fun paint() { box.text = if (isSel()) "☑" else "☐"; row.background = if (isSel()) GradientDrawable().apply { setColor(cPrimaryContainer()); cornerRadius = dp(12).toFloat() } else null; tv.setTextColor(if (isSel()) cPrimary() else cOnSurface()) }
            paint(); rows.add(::paint)
            row.addView(box); row.addView(tv, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            row.setOnClickListener { onTap(); rows.forEach { it() } }
            listCol.addView(row)
        }
        addRow("⭐ Favorites", { favs }, { favs = !favs; if (favs) chosen.clear() })
        groupCats().forEach { c ->
            val n = st.suggestions.count { it.category == c }
            addRow("$c • $n", { !favs && c in chosen }, { favs = false; if (c in chosen) chosen.remove(c) else chosen.add(c) })
        }
        scroll.addView(listCol)
        // List scrolls inside a capped height, so the Done button below is always on screen.
        val maxListH = (resources.displayMetrics.heightPixels * 0.6f).toInt()
        col.addView(scroll, LinearLayout.LayoutParams(MATCH_PARENT, minOf((groupCats().size + 1) * dp(52), maxListH)))
        col.addView(btn("Done", 0) {
            dlg.dismiss()
            showFavsOnly = favs
            if (favs) selectedCats.clear()
            else { selectedCats.clear(); selectedCats.addAll(if (chosen.isEmpty()) groupCats() else chosen) } // nothing ticked = show all, never an empty list
            selectedCategoryDisplay = categoryDisplay(); sugLimit = 25; renderSuggestions()
        }.top(8))
        dlg.setContentView(col)
        dlg.window?.let { w -> w.setBackgroundDrawableResource(android.R.color.transparent); w.setLayout(android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.WRAP_CONTENT); w.setGravity(Gravity.BOTTOM) }
        dlg.show()
    }
    // Styled dropdown panel — NOT the stock PopupMenu (that was the pitch-black,
    // square, narrow menu in the screenshots). Bottom sheet, rounded 20dp, card-2
    // background (#303030, lighter than the page), selected row = lavender text + ✓.
    private fun showDropdownDialog(titleText: String, items: List<String>, current: String, onPick: (String) -> Unit) {
        val dlg = android.app.Dialog(this)
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(8), dp(12), dp(8), dp(12)) }
        col.background = GradientDrawable().apply { setColor(cCardBg()); cornerRadius = dp(20).toFloat(); setStroke(dp(1), cBorder()) } // same black as Scan card, not gray
        val titleV = TextView(this).apply { text = titleText.uppercase(); textSize = 11f; letterSpacing = 0.15f; typeface = fontTitle(); setTextColor(cPrimary()); setPadding(dp(16), dp(4), dp(16), dp(8)) }
        col.addView(titleV)
        val scroll = android.widget.ScrollView(this)
        val listCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        items.forEach { item ->
            val isSel = categoryNameOf(item) == categoryNameOf(current) || item == current
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(16), dp(14), dp(16), dp(14)) }
            if (isSel) row.background = GradientDrawable().apply { setColor(cPrimaryContainer()); cornerRadius = dp(12).toFloat() }
            val tv = TextView(this).apply { text = item; textSize = 15f; typeface = fontBodyMedium(); setTextColor(if (isSel) cPrimary() else cOnSurface()) }
            val check = TextView(this).apply { text = if (isSel) "✓" else ""; textSize = 16f; typeface = fontTitle(); setTextColor(cPrimary()); setPadding(dp(8), 0, 0, 0) }
            row.addView(tv, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)); row.addView(check)
            row.setOnClickListener { dlg.dismiss(); onPick(item) }
            listCol.addView(row)
        }
        scroll.addView(listCol)
        col.addView(scroll, LinearLayout.LayoutParams(MATCH_PARENT, minOf(items.size * dp(52), (resources.displayMetrics.heightPixels * 0.6f).toInt())))
        dlg.setContentView(col)
        dlg.window?.let { w ->
            w.setBackgroundDrawableResource(android.R.color.transparent)
            w.setLayout(android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.WRAP_CONTENT)
            w.setGravity(Gravity.BOTTOM)
        }
        dlg.show()
    }
    // One dropdown, EXACTLY like the demo: lavender caps label above, dark pill field
    // (#3D3D3D, 56dp, bold white text, lavender chevron), grey helper line below.
    // Tapping opens the styled dropdown panel (showDropdownDialog) — no stock PopupMenu, no AutoComplete filtering bug.
    private fun dropdownField(labelText: String, helperText: String, initial: String, getItems: () -> List<String>, onPick: (String) -> Unit, onValue: (TextView) -> Unit, onHelper: ((TextView) -> Unit)? = null, onOpen: (() -> Unit)? = null, showHelper: Boolean = true): View {
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val lab = TextView(this).apply { text = labelText.uppercase(); textSize = 11f; letterSpacing = 0.15f; typeface = fontTitle(); setTextColor(cPrimary()); setPadding(0, dp(12), 0, dp(6)) }
        col.addView(lab)
        val pill = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(16), 0, dp(16), 0) }
        pill.background = GradientDrawable().apply { setColor(if (isNight()) 0xFF404040.toInt() else cCardBg2()); cornerRadius = dp(28).toFloat(); setStroke(dp(1), if (isNight()) 0xFF5A5A5A.toInt() else cBorder()) } // lighter than card, visible border — not black
        pill.layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, dp(56))
        val value = TextView(this).apply { text = initial; textSize = 15f; typeface = fontBodyMedium(); setTextColor(cOnSurface()) }
        val chev = TextView(this).apply { text = "⌄"; textSize = 18f; typeface = fontTitle(); setTextColor(cPrimary()); setPadding(dp(8), 0, 0, 0) }
        pill.addView(value, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)); pill.addView(chev)
        pill.setOnClickListener {
            if (onOpen != null) onOpen()
            else showDropdownDialog(labelText, getItems(), value.text.toString()) { picked -> value.text = picked; onPick(picked) }
        }
        col.addView(pill)
        // Group / Category have no helper line anymore (the "All groups — ..." /
        // "N categories in this group • ..." texts are gone). Filter never had one.
        // When showHelper is false the helper TextView is not created at all, so
        // refreshCatChipLabels' guarded helper writes simply do nothing.
        if (showHelper) {
            val helper = TextView(this).apply { text = helperText; textSize = 12f; typeface = fontBody(); setTextColor(cOnVariant()); setPadding(0, dp(4), 0, dp(4)) }
            col.addView(helper)
            onHelper?.invoke(helper)
        }
        onValue(value)
        return col
    }
    // Demo "Showing N of M" line: bold, N in lavender.
    private fun updateShowingLine(shown: Int, total: Int) {
        if (!::showingText.isInitialized) return
        val full = "Showing $shown of $total"
        val span = android.text.SpannableString(full)
        val start = "Showing ".length; val end = start + shown.toString().length
        span.setSpan(android.text.style.ForegroundColorSpan(cPrimary()), start, end, android.text.Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
        span.setSpan(android.text.style.StyleSpan(android.graphics.Typeface.BOLD), 0, full.length, android.text.Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
        showingText.text = span
    }
    private fun card(vararg children: View): MaterialCardView {
        val c = MaterialCardView(this, null, MR.attr.materialCardViewFilledStyle)
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(16), dp(20), dp(16))
        }
        children.forEach { col.addView(it) }
        c.addView(col); c.radius = dp(24).toFloat()
        c.setCardBackgroundColor(cCardBg())
        c.cardElevation = 0f
        c.strokeWidth = dp(1); c.strokeColor = cBorder() // demo: outlined card, no shadow
        c.layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { bottomMargin = dp(14) }
        return c
    }
    // Switches: old Material default = lavender track + WHITE thumb in dark = thumb
    // vanishes. Now: ON = lavender track + DARK thumb (dark) / dark-purple track +
    // WHITE thumb (light). OFF = grey track + mid-grey thumb, visible on both.
    private fun sw(text: String, checked: Boolean) = MaterialSwitch(this).apply {
        this.text = text; isChecked = checked; typeface = fontBody(); setTextColor(cOnSurface().toInt())
        val night = isNightNow()
        thumbTintList = android.content.res.ColorStateList(arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()), intArrayOf(if (night) 0xFF1E1B2E.toInt() else 0xFFFFFFFF.toInt(), if (night) 0xFF8A8A8A.toInt() else 0xFF6B6B7A.toInt()))
        trackTintList = android.content.res.ColorStateList(arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()), intArrayOf(if (night) 0xFFC4B5FD.toInt() else 0xFF4A44D6.toInt(), if (night) 0xFF3D3D3D.toInt() else 0xFFD9D9E3.toInt()))
    }.top(4)
    private fun resultText() = tv("Nothing yet.", MR.style.TextAppearance_Material3_BodySmall).apply {
        typeface = fontMono(); textSize = 12f; setTextIsSelectable(true); setTextColor(cOnVariant().toInt())
    }
    // ---------- FALLING GEMS — background only, ALL tabs, FULL page ----------
    // ONE GemsView lives behind the whole app (buildUi): behind header, pages,
    // and bottom nav, so gems fall top-to-bottom across the full screen, not
    // just inside one tab's body. Gems are NEVER drawn over cards/text/tabs:
    // the content sits on top of GemsView, and the cards are opaque, so gems
    // only peek through the gaps between cards. ~45 gems / coins / diamonds.
    // Gem lives at MainActivity level — Kotlin forbids ANY class declared
    // inside an inner class, so it cannot live inside GemsView.
    private class Gem(var x: Float, var y: Float, var size: Float, var speed: Float,
        var sway: Float, var phase: Float, var type: Int, var color: Int, var alpha: Int,
        var rot: Float, var rotSpeed: Float)
    private inner class GemsView(context: android.content.Context) : View(context) {
        private val gems = ArrayList<Gem>()
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1.5f }
        private var running = false
        private val tick = object : Runnable {
            override fun run() {
                if (!running) return
                update(); invalidate(); postDelayed(this, 32)
            }
        }
        // 0 = diamond (clear), 1 = coin (gold), 2 = gem purple, 3 = gem teal
        private val palette = listOf(0xFFE8E8FF.toInt() to 95, 0xFFFFC94D.toInt() to 95, 0xFFB388FF.toInt() to 110, 0xFF5EEAD4.toInt() to 110)
        private fun spawn(initial: Boolean): Gem {
            val w = width.coerceAtLeast(1).toFloat(); val h = height.coerceAtLeast(1).toFloat()
            val (col, al) = palette[Random.nextInt(palette.size)]
            return Gem(
                x = Random.nextFloat() * w,
                y = if (initial) Random.nextFloat() * h else -40f,
                size = Random.nextFloat() * 16f + 10f, // 10-26: big enough to see clearly
                speed = Random.nextFloat() * 1.3f + 0.9f, // ~8-12s to cross screen
                sway = Random.nextFloat() * 18f + 6f,
                phase = Random.nextFloat() * 6.28f,
                type = palette.indexOfFirst { it.first == col },
                color = col, alpha = al,
                rot = Random.nextFloat() * 360f, rotSpeed = (Random.nextFloat() - 0.5f) * 1.2f
            )
        }
        private fun ensure() { if (gems.isEmpty() && width > 0) repeat(42) { gems.add(spawn(true)) } }
        private fun update() {
            ensure()
            val h = height.toFloat()
            gems.forEachIndexed { i, g ->
                g.y += g.speed; g.rot += g.rotSpeed
                g.x += sin(g.phase + g.y / 90f) * 0.25f
                if (g.y > h + 40f) gems[i] = spawn(false)
            }
        }
        fun start() { if (running) return; running = true; ensure(); post(tick) }
        fun stop() { running = false; removeCallbacks(tick) }
        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            ensure()
            gems.forEach { g ->
                val twinkle = (0.75f + 0.25f * sin(g.phase + g.y / 60f)).coerceIn(0.5f, 1f)
                paint.color = g.color; paint.alpha = (g.alpha * twinkle).toInt()
                canvas.save(); canvas.translate(g.x, g.y); canvas.rotate(g.rot)
                when (g.type) {
                    1 -> { // gold coin: circle + inner ring
                        canvas.drawCircle(0f, 0f, g.size, paint)
                        stroke.color = 0xFFB8860B.toInt(); stroke.alpha = (g.alpha * twinkle).toInt()
                        canvas.drawCircle(0f, 0f, g.size * 0.55f, stroke)
                    }
                    2, 3 -> { // gem: teardrop / hexagon-ish diamond
                        val path = Path().apply {
                            moveTo(0f, -g.size); lineTo(g.size * 0.7f, 0f); lineTo(0f, g.size)
                            lineTo(-g.size * 0.7f, 0f); close()
                        }
                        canvas.drawPath(path, paint)
                    }
                    else -> { // diamond: 4-point sparkle
                        val path = Path().apply {
                            moveTo(0f, -g.size); lineTo(g.size * 0.35f, -g.size * 0.35f); lineTo(g.size, 0f)
                            lineTo(g.size * 0.35f, g.size * 0.35f); lineTo(0f, g.size)
                            lineTo(-g.size * 0.35f, g.size * 0.35f); lineTo(-g.size, 0f)
                            lineTo(-g.size * 0.35f, -g.size * 0.35f); close()
                        }
                        canvas.drawPath(path, paint)
                    }
                }
                canvas.restore()
            }
        }
    }
    // No per-tab gemPage any more — ONE global GemsView behind the whole app
    // (see buildUi). Every page is transparent so gems show in the gaps.

    private fun page(vararg views: View) = ScrollView(this).apply {
        setBackgroundColor(android.graphics.Color.TRANSPARENT) // global gems + cBg() behind
        val col = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(8), dp(20), dp(72)) // 72dp bottom: just clears the floating nav (~64dp) + a small gap — was 96dp, left a big empty strip at the bottom of every tab
        }
        views.forEach { col.addView(it) }; addView(col); clipToPadding = false
    }
    private fun section(vararg views: View) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; views.forEach { addView(it) }
    }
    // Field with helper text underneath — every field explains itself
    private inner class Field(hintText: String, lines: Int = 1, mono: Boolean = false, helper: String? = null) {
        val layout = TextInputLayout(this@MainActivity)
        val edit = TextInputEditText(layout.context)
        val helperView: TextView? = helper?.let { hint(it) }
        init {
            layout.hint = hintText
            edit.setTextColor(cOnSurface().toInt()) // typed text: light gray in dark mode
            layout.setHintTextColor(android.content.res.ColorStateList.valueOf(cOnVariant().toInt()))
            if (mono) edit.typeface = fontMono() else edit.typeface = fontBody()
            if (lines > 1) {
                edit.minLines = lines; edit.gravity = Gravity.TOP
                edit.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            } else edit.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            layout.addView(edit)
            layout.layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(8) }
        }
        var text: String
            get() = edit.text?.toString() ?: ""
            set(v) { edit.setText(v) }
        fun asView(): View {
            if (helperView == null) return layout
            val col = LinearLayout(this@MainActivity).apply { orientation = LinearLayout.VERTICAL }
            col.addView(layout)
            helperView.setPadding(dp(4), dp(2), 0, dp(4))
            col.addView(helperView)
            return col
        }
    }
    private fun toast(msg: String) {
        runOnUiThread {
            val s = Snackbar.make(findViewById(android.R.id.content), msg, Snackbar.LENGTH_LONG)
            if (::nav.isInitialized) s.setAnchorView(nav); s.show()
        }
    }

    // ---------- MERGED: Material You helpers (added, no old logic changed) ----------
    // Snackbar with Undo - shows after a patch, lets user undo 1 change instantly.
    private fun snackbarWithUndo(msg: String, undoAction: (() -> Unit)? = null) {
        runOnUiThread {
            val s = Snackbar.make(findViewById(android.R.id.content), msg, Snackbar.LENGTH_LONG)
            if (undoAction != null) {
                s.setAction("Undo") { undoAction() }
            }
            // Material You: use theme colors for snackbar
            s.setBackgroundTint(Il2PatchTheme.snackbarBackground(this))
            s.setTextColor(Il2PatchTheme.snackbarText(this))
            s.setActionTextColor(Il2PatchTheme.snackbarAction(this))
            s.show()
        }
    }
    // Show a patch result + offer Undo in one place. Call this after applyOne / doPatch / doReturnValue / flip.
    private fun showPatchedWithUndo(count: Int = 1) {
        snackbarWithUndo("Applied $count patch(es) - tap Undo to revert") { undo(false) }
    }
    private fun ui(block: () -> Unit) { runOnUiThread { if (!isFinishing && !isDestroyed) block() } } // a dialog/snackbar after Back would crash
    private fun show(v: TextView, s: String) { runOnUiThread { v.text = s } }
    private fun setStatus(s: String) { st.status = s; runOnUiThread { statusText.text = s } }
    private fun logError(what: String, e: Throwable) {
        log(what + ": " + e + "\n" + e.stackTrace.take(12).joinToString("\n") { "    at $it" })
    }
    private fun copyToClipboard(label: String, text: String) {
        (getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager)
            .setPrimaryClip(android.content.ClipData.newPlainText(label, text))
    }
    // Everything useful for a bug report. File NAMES only: no paths, no URIs.
    private fun diagnosticsText(): String {
        val sb = StringBuilder()
        sb.append("Il2Patch v").append(appVersion()).append("  |  Android ").append(Build.VERSION.RELEASE)
            .append(" (API ").append(Build.VERSION.SDK_INT).append(")  |  ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL).append('\n')
        sb.append("File: ").append(st.srcName.ifEmpty { "none" }).append("  |  Metadata: ").append(st.metaName.ifEmpty { "none" }).append('\n')
        st.elf?.let { sb.append("Library: ").append(it.archName()).append('\n') }
        if (st.dumpReport.isNotBlank()) sb.append("\n--- Analyse report ---\n").append(st.dumpReport).append('\n')
        if (st.log.isNotBlank()) sb.append("\n--- Log (newest first) ---\n").append(st.log)
        return sb.toString()
    }
    private fun log(msg: String) { st.log = (msg + "\n" + st.log).take(20000) } // kept in memory; Files Info card shows the structured version
    // ---------- FILES INFO card (Start, under Undo all) ----------
    // Exact layout, in order:
    //   Files Info: [No Files Loaded. if empty]
    //   Loaded libil2cpp.so  (bold)
    //   <bytes> bytes
    //   ELF ... / Not an ELF file...
    //   <blank> <blank>
    //   Loaded global-metadata.dat  (bold)
    //   Analysing done: <methods> methods, <suggestions> suggestions
    // Nothing else lives in this card — no raw log, no mode line.
    private fun filesInfoLine(text: String, bold: Boolean): TextView =
        tv(text, MR.style.TextAppearance_Material3_BodyLarge).apply {
            typeface = if (bold) android.graphics.Typeface.DEFAULT_BOLD else fontBody()
            setTextColor(if (bold) cOnSurface().toInt() else cOnVariant().toInt())
        }
    private fun isPackageName(n: String): Boolean { val l = n.lowercase(); return l.endsWith(".apk") || l.endsWith(".apks") || l.endsWith(".xapk") || l.endsWith(".apkm") }
    // APK loaded -> folder buttons off. Folder files loaded -> APK button off. "Close loaded files" switches route.
    private fun updateImportButtons() {
        val apkLoaded = st.apkFile != null
        val folderLoaded = st.apkFile == null && (st.patcher != null || st.metaFile != null)
        fun set(b: MaterialButton?, on: Boolean) { b?.isEnabled = on; b?.alpha = if (on) 1f else 0.4f }
        set(apkImportBtn, !folderLoaded); set(libImportBtn, !apkLoaded); set(metaImportBtn, !apkLoaded)
        closeFilesBtn?.visibility = if (apkLoaded || folderLoaded) View.VISIBLE else View.GONE
        importNote?.let {
            it.text = when {
                apkLoaded -> "An APK is loaded, so the folder import is off. Tap Close loaded files to switch."
                folderLoaded -> "Files from a folder are loaded, so the APK import is off. Tap Close loaded files to switch."
                else -> ""
            }
            it.visibility = if (it.text.isEmpty()) View.GONE else View.VISIBLE
        }
    }
    private fun closeFiles() {
        MaterialAlertDialogBuilder(this).setTitle("Close loaded files?")
            .setMessage("Patches that were not saved to a file or built into an APK are lost. Your backups stay.")
            .setPositiveButton("Close") { _, _ ->
                bg {
                    st.dump?.close(); st.dump = null; st.suggestions = emptyList(); st.dumpReport = ""
                    st.patcher = null; st.elf = null; st.apkFile = null; st.apkEntry = null; st.bundleFile = null; st.bundleInner = null
                    st.srcUri = null; st.srcName = ""; st.metaFile = null; st.metaName = ""
                    history.clear(); clearPatched(); lastPatch = null; selectedKeys.clear()
                    File(cacheDir, "input.apk").delete(); File(cacheDir, "input.bundle").delete()
                    clearMetaCopies()
                    prefs.edit().remove("last_meta_path").remove("last_meta_name").apply() // a closed game's metadata must not come back with the next file
                    ui {
                        refreshHistory(); renderSuggestions(); sumText.text = summaryLine(); showTech("")
                        if (::metaText.isInitialized) metaText.text = "APK: found automatically. For a plain .so, pick global-metadata.dat."
                        refreshHint(); refreshFilesInfo(); refreshPatchSelectedBtn()
                    }
                    setStatus("Files closed.")
                }
            }.setNegativeButton("Cancel", null).show()
    }
    private fun refreshFilesInfo() {
        updateImportButtons()
        if (!::filesInfoBody.isInitialized) return
        filesInfoBody.removeAllViews()
        val hasLib = st.patcher != null
        val hasMeta = st.metaFile != null
        filesInfoStatus.text = if (!hasLib && !hasMeta) "No Files Loaded." else ""
        filesInfoStatus.visibility = if (!hasLib && !hasMeta) View.VISIBLE else View.GONE
        if (hasLib) {
            val label = (if (st.apkFile != null) (st.apkEntry ?: "libil2cpp.so") else st.srcName.ifEmpty { "libil2cpp.so" }).substringAfterLast('/') // file name only, no folders
            filesInfoBody.addView(filesInfoLine("Loaded $label", true))
            filesInfoBody.addView(filesInfoLine("File Size: %.2f MB".format(st.patcher!!.size() / 1048576.0), false))
            val e = st.elf
            filesInfoBody.addView(filesInfoLine(if (e == null) "Not an ELF file (raw hex editing only)" else "ELF ${e.archName()}, ${e.segments.size} loadable segments", false))
        }
        if (hasMeta) {
            if (hasLib) { repeat(2) { filesInfoBody.addView(View(this).apply { layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, dp(9)) }) } } // 2 spaces
            filesInfoBody.addView(filesInfoLine("Loaded global-metadata.dat", true))
            filesInfoBody.addView(filesInfoLine("File Size: %.2f MB".format((st.metaFile?.length() ?: 0L) / 1048576.0), false))
            val d = st.dump
            if (d != null) filesInfoBody.addView(filesInfoLine("Analysing done: ${d.resolvedMethods} methods, ${st.suggestions.size} suggestions", false))
            else filesInfoBody.addView(filesInfoLine("Analysing not run yet.", false))
        }
    }

    // ================= ALL-12 FEATURES helpers =================
    private fun sugKey(s: Suggestion) = s.cls + "." + s.method + "@0x" + "%X".format(s.rva)
    private fun favKeys(): MutableSet<String> =
        (prefs.getString("favs", "") ?: "").split("|||").filter { it.isNotEmpty() }.toMutableSet()
    private fun saveFavs(keys: Set<String>) { prefs.edit().putString("favs", keys.joinToString("|||")).apply() }
    private fun copyText(label: String, text: String) {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(label, text)); toast("Copied: $text")
    }
    // 1. Auto-backup: timestamped, newest 3 overall, identical content stored once, in filesDir/backups/
    private fun backupDir(): File = File(filesDir, "backups").apply { mkdirs() }
    private fun backupOriginal() {
        try {
            val name = (st.srcName.ifEmpty { "libil2cpp.so" }).replace(Regex("[^A-Za-z0-9._-]"), "_")
            val stamp = java.text.SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", java.util.Locale.US).format(java.util.Date())
            val sha = sha256(work)
            val all = backupDir().listFiles()?.filter { it.name.endsWith(".bak") } ?: emptyList()
            // Same bytes as ANY existing backup (whatever the source file was called)? Reuse it, store nothing new.
            val same = all.filter { prefs.getString("bak_sha_" + it.name, null) == sha }.maxByOrNull { it.name }
            if (same != null) { backupFile = same; prefs.edit().putString("orig_sha", sha).putString("orig_name", name).apply(); return }
            val b = File(backupDir(), "${stamp}__$name.bak")
            FileInputStream(work).use { i -> FileOutputStream(b).use { o -> copyStream(i, o, "Backing up original") } }
            backupFile = b
            prefs.edit().putString("orig_sha", sha).putString("orig_name", name).putString("bak_sha_" + b.name, sha).apply()
            // Keep only the newest 3 backups overall (each is a full copy, often 70+ MB).
            val keep = (all + b).sortedByDescending { it.name }
            keep.drop(3).forEach { old -> old.delete(); prefs.edit().remove("bak_sha_" + old.name).apply() }
        } catch (e: Exception) { log("Backup failed: $e") }
    }
    private fun restoreBackup() {
        val list = backupDir().listFiles()?.filter { it.name.endsWith(".bak") }?.sortedByDescending { it.name } ?: emptyList()
        if (list.isEmpty()) return toast("No backup yet — load a file first")
        val labels = list.map { f ->
            val stamp = f.name.substringBefore("__").replace('_', ' ').replace(Regex("(\\d\\d)-(\\d\\d)-(\\d\\d)$"), "$1:$2")
            val nm = f.name.substringAfter("__").removeSuffix(".bak").let { if (it.length > 30) it.take(14) + "…" + it.takeLast(14) else it }
            "$stamp\n$nm  (${f.length() / (1024 * 1024)} MB)"
        }.toTypedArray()
        val totalMb = list.sumOf { it.length() } / (1024 * 1024)
        MaterialAlertDialogBuilder(this).setTitle("Backups — $totalMb MB used")
            .setItems(labels) { _, i ->
                val f = list[i]
                MaterialAlertDialogBuilder(this).setTitle(f.name.removeSuffix(".bak"))
                    .setPositiveButton("Restore") { _, _ -> if (st.patcher == null) toast("Open a file first, then restore") else restoreBackupFile(f) }
                    .setNegativeButton("Delete") { _, _ ->
                        if (f.delete()) { toast("Backup deleted"); if (backupFile == f) backupFile = null } else toast("Could not delete it")
                    }
                    .setNeutralButton("Cancel", null).show()
            }
            .setNeutralButton("Delete all") { _, _ ->
                MaterialAlertDialogBuilder(this).setTitle("Delete all backups?").setMessage("This frees $totalMb MB. Restore will no longer be possible until you load a file again.")
                    .setPositiveButton("Delete all") { _, _ -> list.forEach { it.delete() }; backupFile = null; toast("All backups deleted") }
                    .setNegativeButton("Cancel", null).show()
            }
            .setNegativeButton("Close", null).show()
    }
    private fun restoreBackupFile(b: File) {
        // The backup may be written back to YOUR original file only if it is the backup of the file that is
        // loaded now (same checksum as the pristine copy taken at load). Any other backup only restores the
        // in-app working copy, so we can never overwrite a different game's file.
        val bakSha = prefs.getString("bak_sha_" + b.name, null)
        val sameFile = bakSha != null && bakSha == prefs.getString("orig_sha", null)
        bg {
            FileInputStream(b).use { i -> FileOutputStream(work).use { o -> copyStream(i, o, "Restoring backup") } }
            st.patcher = Patcher(work)
            history.clear(); clearPatched(); lastPatch = null
            ui { refreshFilesInfo(); refreshHistory(); renderSuggestions(); refreshRecent() }
            val uri = st.srcUri
            var note = ""
            if (uri != null && st.apkFile == null) {
                note = when {
                    !sameFile -> " (in the app only: this backup is of a different file)"
                    !isWritable(uri) -> " (in the app only: the original file is read-only)"
                    else -> try {
                        val current = try { contentResolver.openInputStream(uri)?.use { sha256(it) } } catch (_: Exception) { null }
                        if (current == bakSha) " (the original file was already unmodified)"
                        else {
                            (contentResolver.openOutputStream(uri, "wt") ?: throw IllegalStateException("cannot open original for writing")).use { o ->
                                FileInputStream(b).use { i -> copyStream(i, o, "Writing original back") }
                            }
                            " and written back to the original file"
                        }
                    } catch (e: Exception) { log("Write-back failed: $e"); " in the app, but writing the original FAILED: ${e.message ?: e.javaClass.simpleName}" }
                }
            }
            setStatus("Original restored from backup"); toast("Restored: ${b.name}$note")
        }
    }
    // Continue-with-last-game fix: the .so was remembered (last_uri) but metadata was only in
    // memory (st.metaFile). The picked metadata IS copied to filesDir/meta_*.dat, so remember
    // that copy's path + name in prefs and restore it on start / on Continue.
    // "Continue with last game" -> Clear: forget the remembered game and its saved metadata copy.
    private fun forgetLastGame() {
        prefs.edit().remove("last_uri").remove("last_name").remove("last_meta_path").remove("last_meta_name").apply()
        if (st.metaFile == null) clearMetaCopies()
        toast("Cleared")
    }
    // Metadata copies (20-40 MB each) live in filesDir/meta so backup rules can exclude them.
    private fun metaDir(): File = File(filesDir, "meta").apply { mkdirs() }
    private fun clearMetaCopies() {
        metaDir().listFiles()?.forEach { it.delete() }
        filesDir.listFiles { f -> f.name.startsWith("meta_") }?.forEach { it.delete() } // copies from older versions
    }
    private fun restoreLastMetadata(): Boolean {
        if (st.metaFile != null && st.metaFile!!.exists()) return true
        val path = prefs.getString("last_meta_path", null) ?: return false
        val f = File(path)
        if (!f.exists() || !isValidMetadata(f)) { prefs.edit().remove("last_meta_path").remove("last_meta_name").apply(); return false }
        st.metaFile = f; st.metaName = prefs.getString("last_meta_name", "global-metadata.dat") ?: "global-metadata.dat"
        return true
    }
    private fun isValidMetadata(f: File): Boolean {
        if (f.length() < 4) return false
        val b = ByteArray(4); FileInputStream(f).use { it.read(b) }
        return b[0] == 0xAF.toByte() && b[1] == 0x1B.toByte() && b[2] == 0xB1.toByte() && b[3] == 0xFA.toByte()
    }
    // 3. Patch history — one row per patch, each with its own Undo.
    private fun recordHistory(e: HistEntry) { history.add(e); lastPatch = e; refreshHistory() }
    private fun refreshHistory() {
        if (!::historyList.isInitialized) return
        runOnUiThread { // recordHistory runs inside bg{} — views must only change on the UI thread
            if (::clearHistoryBtn.isInitialized) clearHistoryBtn.visibility = if (history.isEmpty()) View.GONE else View.VISIBLE
            historyList.removeAllViews()
            if (history.isEmpty()) {
                historyList.addView(hint("No patches yet this session."))
            } else {
                history.reversed().forEach { e ->
                    historyList.addView(row(
                        tv("${e.label}\n0x%X  %s → %s".format(e.off, Hex.fmt(e.old), Hex.fmt(e.new)), MR.style.TextAppearance_Material3_BodySmall).apply { typeface = fontMono(); setTextColor(cOnSurface().toInt()) },
                        btn("Undo", 2) { undoHistoryEntry(e) }.apply { maxLines = 1 }))
                }
            }
        }
    }
    private fun undoHistoryEntry(e: HistEntry) {
        val p = st.patcher ?: return toast("Open a file first")
        bg {
            p.write(e.off, e.old)
            // Only touch the original file if this patch was written to it.
            val ji = p.journal.indexOfLast { it.off == e.off && it.old.contentEquals(e.old) && it.new.contentEquals(e.new) }
            if (ji >= 0) { if (p.journal[ji].through) writeThrough(e.off, e.old); p.journal.removeAt(ji) }
            history.remove(e)
            ui { refreshHistory(); renderSuggestions() }
            setStatus("Undid ${e.label}"); toast("Undid ${e.label}")
        }
    }
    // 6. Recently patched — newest first, max 10, in prefs so it survives rotation.
    private fun recentEntries(): List<List<String>> =
        (prefs.getString("recent", "") ?: "").lines().filter { it.isNotEmpty() }.map { it.split("|||") }
    private fun recordRecent(label: String, rvaHex: String, kind: String, value: String) {
        val list = recentEntries().toMutableList()
        list.removeAll { it.getOrNull(1) == rvaHex }
        list.add(0, listOf(label, rvaHex, kind, value))
        prefs.edit().putString("recent", list.take(10).joinToString("\n") { it.joinToString("|||") }).apply()
        refreshRecent()
    }
    private fun refreshRecent() {
        if (!::recentList.isInitialized) return
        runOnUiThread { // recordRecent runs inside bg{} — views must only change on the UI thread
            recentList.removeAllViews()
            val list = recentEntries()
            if (list.isEmpty()) {
                recentList.addView(hint("Nothing patched yet."))
            } else {
                list.forEach { e ->
                    val label = e.getOrNull(0) ?: ""; val rvaHex = e.getOrNull(1) ?: ""
                    val kind = e.getOrNull(2) ?: ""; val value = e.getOrNull(3) ?: ""
                    val lbl = tv(label.replace(".", ".\u200B").replace("_", "_\u200B"), MR.style.TextAppearance_Material3_BodyMedium).apply { typeface = fontBodyMedium(); setTextColor(cOnSurface().toInt()); maxLines = 3; textSize = 13.5f }
                    val use = compactBtn("Use", 2) {
                        offsetField.text = rvaHex; rvaSwitch.isChecked = true
                        val ti = types.indexOf(kind); if (ti >= 0) selectType(ti)
                        valueField.text = value; goPatch(0)
                    }
                    val line = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(4), 0, dp(4)) }
                    line.addView(lbl, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
                    line.addView(use, LinearLayout.LayoutParams(WRAP_CONTENT, dp(40)).apply { leftMargin = dp(8) })
                    recentList.addView(line)
                }
            }
        }
    }
    // 9. Patch every checked suggestion in Find, one after another.
    private fun patchSelected() {
        val p = st.patcher ?: return toast("Open a file first")
        val chosen = st.suggestions.filter { sugKey(it) in selectedKeys }
        if (chosen.isEmpty()) return toast("Tick some suggestions first")
        val auto = autoSwitch.isChecked
        bg {
            var done = 0
            for (s in chosen) {
                try {
                    val off = toFileOffset(s.rva, true) ?: continue
                    val data = Asm.assemble(s.patch(), is64())
                    if (off < 0 || off + data.size > p.size()) continue
                    val old = applyOne(p, off, data, auto, s.cls + "." + s.method) // history recorded inside applyOne
                    recordRecent(s.cls + "." + s.method, "%X".format(s.rva), s.kind, s.value)
                    markPatched(s); done++
                } catch (e: Exception) { log("Patch selected: ${s.method} failed: ${e.message}") }
            }
            selectedKeys.clear()
            ui { renderSuggestions(); refreshRecent() }
            setStatus("Patched $done selected"); toast("Patched $done function(s)"); log("Patch selected: $done applied")
        }
    }
    // 2. Preview — show old → new WITHOUT writing anything.
    private fun previewBytes() {
        val p = st.patcher ?: return toast("Open a file first")
        val v = parseHexLong(offsetField.text) ?: return toast("Offset must be hex")
        val off = toFileOffset(v, rvaSwitch.isChecked) ?: return toast("Address is not inside the file")
        val data = try { resolveBytes(bytesField.text) } catch (e: Exception) { return toast("Bytes: ${e.message}") }
        if (off < 0 || off + data.size > p.size()) return toast("Patch runs past the end of the file")
        val old = p.read(off, data.size)
        show(patchResult, "Preview — NOT written yet\nfile offset 0x%X\nold: %s\nnew: %s".format(off, Hex.fmt(old), Hex.fmt(data)))
    }
    private fun previewValue() {
        val p = st.patcher ?: return toast("Open a file first")
        val v = parseHexLong(offsetField.text) ?: return toast("Offset must be hex")
        val off = toFileOffset(v, rvaSwitch.isChecked) ?: return toast("Address is not inside the file")
        val type = selectedType(); val valueTxt = valueField.text.trim()
        val data = try { Asm.returnValue(type, valueTxt, is64()) } catch (e: Exception) { return toast("Value: ${e.message}") }
        if (off < 0 || off + data.size > p.size()) return toast("Patch runs past the end of the file")
        val old = p.read(off, data.size)
        show(returnResult, "Preview — NOT written yet\nFunction would return $type $valueTxt\nold: %s\nnew: %s".format(Hex.fmt(old), Hex.fmt(data)))
    }
    // NEW: Verify last patch — re-read the bytes from the file and confirm they still
    // match what was written. Catches "patched, then file reloaded / overwritten" confusion.
    private fun verifyLastPatch() {
        val e = lastPatch ?: return toast("No patch yet this session")
        val p = st.patcher ?: return toast("Open a file first")
        bg {
            val now = p.read(e.off, e.new.size)
            val ok = now.contentEquals(e.new)
            ui {
                MaterialAlertDialogBuilder(this).setTitle(if (ok) "✓ Verified — patch is in the file" else "✗ NOT in the file")
                    .setMessage("Address: 0x%X\n\nExpected:\n%s\n\nActually in file now:\n%s\n\n%s".format(e.off, Hex.fmt(e.new), Hex.fmt(now), if (ok) "The patch landed and is still there." else "Something changed the file after patching — re-apply it, or the file was reloaded."))
                    .setPositiveButton("OK", null).show()
            }
        }
    }
    // 2. NEW: Verify EVERY patch in this session's history, not just the last one.
    private fun verifyAllPatches() {
        if (history.isEmpty()) return toast("No patches yet this session")
        val p = st.patcher ?: return toast("Open a file first")
        bg {
            val lines = ArrayList<String>(); var okN = 0
            for (e in history) {
                val now = p.read(e.off, e.new.size)
                val ok = now.contentEquals(e.new); if (ok) okN++
                lines.add((if (ok) "✓ " else "✗ ") + "${e.label}  0x%X".format(e.off) + if (ok) "" else "  (file now holds ${Hex.fmt(now)})")
            }
            val msg = "Checked ${history.size} patch(es): $okN still in the file, ${history.size - okN} changed.\n\n" + lines.joinToString("\n")
            ui { MaterialAlertDialogBuilder(this).setTitle(if (okN == history.size) "✓ All patches verified" else "⚠ Some patches changed").setMessage(msg).setPositiveButton("OK", null).show() }
        }
    }
    // 6. NEW: Original vs patched — every change this session, from the history.
    private fun showDiff() {
        if (history.isEmpty()) return toast("No patches yet this session")
        val msg = StringBuilder("Changes this session (${history.size}):\n\n")
        history.reversed().forEach { e ->
            msg.append("${e.label}\n0x%X\n  was: ${Hex.fmt(e.old)}\n  now: ${Hex.fmt(e.new)}\n\n".format(e.off))
        }
        msg.append("Undo any single one from Start → Patch history, or Undo all to revert everything.")
        MaterialAlertDialogBuilder(this).setTitle("All changes — original vs patched").setMessage(msg.toString()).setPositiveButton("OK", null).show()
    }
    // 8. Compare — last patch, old vs new, side by side in a dialog.
    private fun compareLastPatch() {
        val e = lastPatch ?: return toast("No patch yet this session")
        MaterialAlertDialogBuilder(this).setTitle("Compare — ${e.label}")
            .setMessage("Address: 0x%X\n\nOLD (before):\n%s\n\nNEW (after):\n%s\n\n%s".format(e.off, Hex.fmt(e.old), Hex.fmt(e.new), if (e.old.contentEquals(e.new)) "Identical — nothing actually changed." else "Bytes differ — the patch landed."))
            .setPositiveButton("OK", null).show()
    }
    // 7. Patch profiles per game — the whole Patch-list text saved under a name.
    private fun profileNames(): List<String> =
        (prefs.getString("profile_names", "") ?: "").split("|||").filter { it.isNotEmpty() }
    // 4. NEW: profiles as shareable .json files. Prefs-only profiles die when app data
    // is cleared — a file survives, and can be sent to someone with the same game.
    private fun exportProfile() {
        val names = profileNames()
        if (names.isEmpty()) return toast("No saved profiles yet")
        MaterialAlertDialogBuilder(this).setTitle("Export profile as file")
            .setItems(names.toTypedArray()) { _, i ->
                pendingProfileExport = names[i]
                createDoc(REQ_EXPORT_PROFILE, "application/json", names[i].replace(Regex("[^A-Za-z0-9._-]"), "_") + "_profile.json")
            }.setNegativeButton("Cancel", null).show()
    }
    private fun importProfileJson(text: String) {
        try {
            val j = JSONObject(text)
            val name = j.getString("name"); val patches = j.getString("patches")
            if (name.isBlank() || patches.isBlank()) return toast("That file is not an Il2Patch profile")
            val names = (profileNames() + name).distinct()
            prefs.edit().putString("profile_names", names.joinToString("|||")).putString("profile::$name", patches).apply()
            batchField.text = patches; goPatch(2)
            toast("Imported profile: $name — tap Check first")
        } catch (e: Exception) { toast("Could not read that profile file: ${e.message}") }
    }
    private fun saveProfile() {
        val input = EditText(this).apply { hint = "Profile name, e.g. MyGame — gems + no ads" }
        MaterialAlertDialogBuilder(this).setTitle("Save patch profile").setView(input)
            .setPositiveButton("Save") { _, _ ->
                val name = input.text.toString().trim()
                if (name.isEmpty()) return@setPositiveButton toast("Type a name first")
                if (batchField.text.isEmpty()) return@setPositiveButton toast("Patch list is empty — nothing to save")
                val names = (profileNames() + name).distinct()
                prefs.edit().putString("profile_names", names.joinToString("|||"))
                    .putString("profile::$name", batchField.text).apply()
                toast("Profile saved: $name")
            }.setNegativeButton("Cancel", null).show()
    }
    private fun loadProfile() {
        val names = profileNames()
        if (names.isEmpty()) return toast("No saved profiles yet")
        MaterialAlertDialogBuilder(this).setTitle("Load patch profile")
            .setItems(names.toTypedArray()) { _, i ->
                val name = names[i]
                batchField.text = prefs.getString("profile::$name", "") ?: ""
                goPatch(2); toast("Loaded profile: $name — tap Check first")
            }.setNeutralButton("Delete…") { _, _ ->
                MaterialAlertDialogBuilder(this).setTitle("Delete a profile")
                    .setItems(names.toTypedArray()) { _, j ->
                        val name = names[j]
                        prefs.edit().remove("profile::$name")
                            .putString("profile_names", (profileNames() - name).joinToString("|||")).apply()
                        toast("Deleted profile: $name")
                    }.setNegativeButton("Cancel", null).show()
            }.setNegativeButton("Cancel", null).show()
    }

    // FIX: every bg() call used to spawn its own raw Thread, so Quick Apply, Batch and
    // Undo could all run AT THE SAME TIME and fight over the same journal / patcher /
    // log — classic ConcurrentModificationException / lost-patch race. Now ONE single
    // background thread runs all jobs in order: no races, and a quick patch can never
    // slip in halfway through an Analyse or a Batch. (bg tasks never block waiting for
    // the UI thread, so serializing them cannot deadlock.)
    private val bgExec = java.util.concurrent.Executors.newSingleThreadExecutor()
    private fun bg(block: () -> Unit) {
        runOnUiThread { busy++; progress.visibility = View.VISIBLE }
        bgExec.execute {
            try { block() }
            catch (e: OutOfMemoryError) { toast("Not enough memory for this step. Close other apps and try again."); logError("Out of memory", e) }
            catch (e: Throwable) { toast("Error: ${e.message ?: e.javaClass.simpleName}"); logError("Error", e) }
            finally { runOnUiThread { busy--; if (busy <= 0) progress.visibility = View.INVISIBLE } }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        prefs = getSharedPreferences("ui", MODE_PRIVATE)
        // THEME FIX: ONE source only — prefs "ui" key "night" (int). Do NOT call
        // Il2PatchTheme.applySavedTheme() here: it reads a different prefs file
        // (il2patch_settings / "theme") and overwrites this mode back to system.
        AppCompatDelegate.setDefaultNightMode(prefs.getInt("night", AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM))
        super.onCreate(savedInstanceState)
        applySystemBars()
        window.decorView.setBackgroundColor(if ((resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES) 0xFF2B2B2B.toInt() else 0xFFFFFFFF.toInt())
        work = File(filesDir, "work.bin")
        setContentView(buildUi())
        restore(savedInstanceState)
        showChangelogIfNew()
        checkForUpdate(silent = true) // update dialog only if a newer Release exists
    }
    // System bars (the black circles in the screenshots): status bar + Android nav bar must
    // match the app theme, and their ICONS must flip too. Light theme = dark icons on
    // white bars, dark theme = light icons on dark bars. Without this the icons are
    // white-on-white (light) or grey-on-dark (dark) = invisible.
    private fun applySystemBars() {
        val night = isNightNow()
        window.statusBarColor = if (night) 0xFF2B2B2B.toInt() else 0xFFFFFFFF.toInt()
        window.navigationBarColor = if (night) 0xFF242424.toInt() else 0xFFFFFFFF.toInt()
        @Suppress("DEPRECATION")
        val flags = window.decorView.systemUiVisibility
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = if (night) flags and View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR.inv() and View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR.inv()
            else flags or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
    }
    private fun appVersion(): String = try { packageManager.getPackageInfo(packageName, 0).versionName ?: "?" } catch (_: Exception) { "?" }
    // Changelog text — keep in sync with CHANGELOG.md at the repo root
    // (the workflow puts that file into every GitHub Release).
    private fun changelogText(): String = "• NEW: In-app updates — Settings > Check for updates, plus an automatic check on app open. If a newer Release exists, a dialog shows the notes and downloads the APK\n• FIX: Settings > What's new button did nothing — now it forces the dialog open\n• FIX: About version now matches the Release (v1.0.<run>)\n• Find: SEARCH SUGGESTIONS box under Search history — searches Class, Method, RVA, category, return type\n• Find: cards now show Class: / Method: on two lines, no more one long name\n• Find: SHOWING line removed, search under FIX removed\n• Start: metadata no longer loads before you tap Continue — Files Info shows No Files Loaded until then\n• Settings: last card no longer hides under the bottom nav\n• About: version now matches the Release (v1.0.<run>)\n• Timestamped backups — last 5 kept, restore any date\n• Verify All patches + SHA shown in Files Info\n• Presets: save Address + Type + Value, 1-tap apply, export/import .json"
    // ---------- IN-APP UPDATE CHECK (GitHub Releases) ----------
    private var latestTag: String? = null
    private var latestApkUrl: String? = null
    private var latestNotes: String = ""
    private lateinit var updateStatusText: TextView
    private fun runNumberOf(version: String): Int =
        version.trim().removePrefix("v").substringAfterLast(".").toIntOrNull() ?: 0
    private fun checkForUpdate(silent: Boolean) {
        // Silent = on app open, at most once a day. Manual = Settings button, always.
        // BUG WAS HERE: "today" was marked checked BEFORE the network call, so if
        // you opened the app once before a release existed, every later open that
        // day skipped the check. Now it's only marked AFTER a successful fetch.
        val today = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())
        if (silent && prefs.getString("last_update_check", "") == today) return
        bg {
            try {
                val conn = java.net.URL("https://api.github.com/repos/Moh00700/Il2Patch/releases/latest").openConnection() as java.net.HttpURLConnection
                conn.setRequestProperty("Accept", "application/vnd.github+json")
                conn.setRequestProperty("User-Agent", "Il2Patch")
                conn.connectTimeout = 8000; conn.readTimeout = 8000
                if (conn.responseCode != 200) { if (!silent) toast("Update check failed (GitHub ${conn.responseCode})"); return@bg }
                val json = conn.inputStream.bufferedReader().readText(); conn.disconnect()
                val rel = JSONObject(json)
                val tag = rel.optString("tag_name", "").ifEmpty { return@bg }
                val body = rel.optString("body", "")
                var apk: String? = null
                val assets = rel.optJSONArray("assets")
                if (assets != null) for (k in 0 until assets.length()) {
                    val u = assets.optJSONObject(k)?.optString("browser_download_url", "") ?: ""
                    if (u.endsWith(".apk")) { apk = u; break }
                }
                latestTag = tag; latestApkUrl = apk; latestNotes = body
                // Only now, after a successful fetch, count today as checked.
                prefs.edit().putString("last_update_check", today).apply()
                val current = runNumberOf(appVersion()); val latest = runNumberOf(tag)
                ui {
                    if (::updateStatusText.isInitialized) updateStatusText.text =
                        if (latest > current) "Update available: $tag" else "You're on the latest version ($tag)"
                    if (latest <= current) { if (!silent) toast("You're up to date — ${appVersion()}"); return@ui }
                    // Later = snooze until tomorrow, not dismiss forever.
                    if (silent && prefs.getString("dismissed_update_tag", "") == tag
                        && prefs.getString("dismissed_update_day", "") == today) return@ui
                    showUpdateDialog(tag, body, apk)
                }
            } catch (e: Exception) { if (!silent) toast("Update check failed — no internet?") }
        }
    }
    // Release body is raw CHANGELOG.md: "# Il2Patch…", "## Latest", "- FIX:…".
    // The update dialog must show cleaned LATEST only — no "#", no "##", no "-",
    // no Earlier section, blank line between every item, never cut mid-item.
    private fun cleanReleaseNotes(raw: String): String {
        val out = mutableListOf<String>()
        for (line in raw.lines()) {
            val l = line.trim()
            if (l.isEmpty()) continue
            if (l.startsWith("## ") && l.contains("Earlier", ignoreCase = true)) break // Earlier cut here
            if (l.startsWith("# ")) continue // dialog title already says what's new
            out.add(when {
                l.startsWith("## ") -> l.removePrefix("## ").uppercase()
                l.startsWith("- ") -> "• " + l.removePrefix("- ")
                l.startsWith("• ") -> l
                else -> l
            })
        }
        // No length cut: the notes area is a ScrollView, so all Latest items
        // show. The old 1400-char cut silently dropped the last items.
        return out.joinToString("\n\n").trim()
    }
    private fun showUpdateDialog(tag: String, notes: String, apkUrl: String?) {
        // Custom view, NOT setMessage + 3 dialog buttons: Material stacks those
        // buttons vertically when the message is long, and Download fell off-screen.
        // Now: scrollable notes on top, ONE horizontal button row pinned at the bottom.
        val cleaned = cleanReleaseNotes(notes)
        val msg = if (cleaned.isNotEmpty()) cleaned else "A newer build is on GitHub."
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(8), dp(24), dp(8))
            addView(TextView(context).apply {
                text = msg + "\n\nCurrent: v" + appVersion()
                textSize = 15f; setTextColor(cOnSurface().toInt())
            }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        }
        val scroll = ScrollView(this).apply {
            addView(body)
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, dp(340))
        }
        // BUG WAS HERE (screenshot 01/12): the dialog root had no width, so the
        // button row measured WRAP_CONTENT and the weighted Download button got
        // ~0 width — its text wrapped one letter per line. Fix: root + row are
        // MATCH_PARENT, ALL three buttons share the row by weight, and every
        // button is single-line with minWidth 0 so none can be squeezed.
        val downloadBtn = MaterialButton(this).apply {
            text = "Download"; isAllCaps = false; typeface = fontBodyMedium(); textSize = 13.5f
            cornerRadius = dp(14); maxLines = 1; isSingleLine = true; minWidth = 0
            setPadding(dp(8), 0, dp(8), 0)
            backgroundTintList = android.content.res.ColorStateList.valueOf(primaryFill()); setTextColor(primaryText())
        }
        val viewBtn = MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = "View release"; isAllCaps = false; typeface = fontBodyMedium(); textSize = 13.5f
            cornerRadius = dp(14); maxLines = 1; isSingleLine = true; minWidth = 0
            setPadding(dp(8), 0, dp(8), 0)
        }
        // No materialButtonTextStyle attr exists — a plain MaterialButton with a
        // transparent background is the text-button look.
        val laterBtn = MaterialButton(this).apply {
            text = "Later"; isAllCaps = false; typeface = fontBodyMedium(); textSize = 13.5f
            cornerRadius = dp(14); maxLines = 1; isSingleLine = true; minWidth = 0
            setPadding(dp(8), 0, dp(8), 0)
            backgroundTintList = android.content.res.ColorStateList.valueOf(android.graphics.Color.TRANSPARENT)
            strokeWidth = 0; setTextColor(cOnVariant().toInt())
        }
        val btnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
            setPadding(dp(16), dp(12), dp(16), dp(16))
            addView(downloadBtn, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { marginEnd = dp(6) })
            addView(viewBtn, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { marginEnd = dp(6) })
            addView(laterBtn, LinearLayout.LayoutParams(0, WRAP_CONTENT, 0.6f))
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
            addView(scroll, LinearLayout.LayoutParams(MATCH_PARENT, dp(340)))
            addView(btnRow)
        }
        val dialog = MaterialAlertDialogBuilder(this).setTitle("Update available — $tag").setView(root).create()
        downloadBtn.setOnClickListener {
            dialog.dismiss()
            if (apkUrl == null) { openUrl("https://github.com/Moh00700/Il2Patch/releases/latest"); return@setOnClickListener }
            if (!apkUrl.startsWith("https://github.com/Moh00700/Il2Patch/releases/download/")) { openUrl(apkUrl); return@setOnClickListener }
            downloadUpdate(tag, apkUrl)
        }
        // Later = snooze until tomorrow (same-day silent checks skip it, manual still works).
        laterBtn.setOnClickListener {
            val today = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())
            prefs.edit().putString("dismissed_update_tag", tag).putString("dismissed_update_day", today).apply()
            dialog.dismiss()
        }
        viewBtn.setOnClickListener { dialog.dismiss(); openUrl("https://github.com/Moh00700/Il2Patch/releases/tag/$tag") }
        dialog.show()
    }

    // SHA-256 of every signing certificate of an installed app / an APK file.
    private fun signerHashes(info: android.content.pm.PackageInfo?): Set<String> {
        if (info == null) return emptySet()
        val sigs = if (Build.VERSION.SDK_INT >= 28) info.signingInfo?.apkContentsSigners else info.signatures
        return sigs?.map { sg -> java.security.MessageDigest.getInstance("SHA-256").digest(sg.toByteArray()).joinToString("") { "%02x".format(it) } }?.toSet() ?: emptySet()
    }
    // Downloads the release APK ourselves and installs it only if it is Il2Patch signed with the SAME key
    // as the installed app, so a tampered release can never be offered for install.
    private fun downloadUpdate(tag: String, apkUrl: String) {
        bg {
            val dir = File(cacheDir, "update").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
            val out = File(dir, "Il2Patch-" + tag.replace(Regex("[^A-Za-z0-9._-]"), "_") + ".apk")
            setStatus("Downloading $tag...")
            val conn = java.net.URL(apkUrl).openConnection() as java.net.HttpURLConnection
            conn.connectTimeout = 15000; conn.readTimeout = 30000; conn.setRequestProperty("User-Agent", "Il2Patch")
            if (conn.responseCode != 200) { val c = conn.responseCode; conn.disconnect(); return@bg toast("Download failed (GitHub $c)") }
            conn.inputStream.use { i -> FileOutputStream(out).use { o -> copyStream(i, o, "Downloading update") } }
            conn.disconnect()
            val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
            val archive = packageManager.getPackageArchiveInfo(out.absolutePath, flags)
            if (archive == null || archive.packageName != packageName) { out.delete(); return@bg toast("That file is not an Il2Patch update, so it was deleted.") }
            val mine = signerHashes(packageManager.getPackageInfo(packageName, flags))
            val theirs = signerHashes(archive)
            if (mine.isNotEmpty() && theirs.isNotEmpty() && mine != theirs) {
                out.delete(); return@bg toast("Update rejected: it is signed with a different key than the installed app.")
            }
            val verified = mine.isNotEmpty() && theirs.isNotEmpty()
            setStatus("Update $tag downloaded.")
            ui {
                MaterialAlertDialogBuilder(this).setTitle("Update $tag ready")
                    .setMessage(if (verified) "Downloaded and verified: it is signed with the same key as this app."
                                else "Downloaded, but this Android version cannot check the signing key. Install only if you trust the source.")
                    .setNegativeButton("Later", null)
                    .setPositiveButton("Install") { _, _ ->
                        try {
                            val uri = androidx.core.content.FileProvider.getUriForFile(this, "$packageName.fileprovider", out)
                            startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                        } catch (e: Exception) { toast("Could not start the installer: ${e.message}") }
                    }.show()
            }
        }
    }
    private fun openUrl(url: String) {
        try { startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url))) }
        catch (e: Exception) { toast("Couldn't open browser") }
    }
    private fun showChangelogIfNew() { showChangelog(force = false) }
    private fun showChangelog(force: Boolean) {
        val v = appVersion(); val seen = prefs.getString("seen_version", "")
        if (!force && seen == v) return
        prefs.edit().putString("seen_version", v).apply()
        // First install: show only when the user ASKED for it (force).
        // The old code returned here even when forced — that is why the
        // Settings button did nothing after it cleared seen_version.
        if (!force && seen.isNullOrEmpty()) return
        // Single source of truth is CHANGELOG.md on GitHub — both the
        // auto-popup and the Settings button fetch it, so you only
        // ever edit that ONE file.
        // on GitHub. Fetch it — so you only ever edit that ONE file.
        // No internet / fetch fails = fall back to the built-in copy.
        bg {
            try {
                // Try main, then master — wrong branch = 404 = silent fallback to old text.
                var raw = ""
                for (branch in listOf("main", "master")) {
                    try {
                        val c = java.net.URL("https://raw.githubusercontent.com/Moh00700/Il2Patch/$branch/CHANGELOG.md").openConnection() as java.net.HttpURLConnection
                        c.setRequestProperty("User-Agent", "Il2Patch")
                        c.connectTimeout = 8000; c.readTimeout = 8000
                        if (c.responseCode == 200) { raw = c.inputStream.bufferedReader().readText(); c.disconnect(); break }
                        c.disconnect()
                    } catch (e: Exception) { /* try next branch */ }
                }
                // "# Il2Patch — What's new" is skipped: the dialog already has that title.
                // "## Latest" / "## Earlier" become headers. EVERY item gets a blank
                // line after it — that is what was missing in the crammed dialog.
                val cleaned = raw.lines()
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                    .filter { !it.startsWith("# ") }
                    .joinToString("\n\n") { line ->
                        when {
                            line.startsWith("## ") -> line.removePrefix("## ").uppercase()
                            line.startsWith("- ") -> "• " + line.removePrefix("- ")
                            else -> line
                        }
                    }.trim()
                ui { showChangelogDialog(v, if (cleaned.isNotEmpty()) cleaned else changelogText()) }
            } catch (e: Exception) { ui { showChangelogDialog(v, changelogText()) } }
        }
    }
    private fun showChangelogDialog(v: String, text: String) {
        MaterialAlertDialogBuilder(this).setTitle("What's new in v$v")
            .setMessage(text)
            .setPositiveButton("Got it", null).show()
    }
    private fun isNightNow(): Boolean =
        (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
    private fun header(): View {
        // Header: logo, then the app name, then a small grey tagline below.
        // Top-right: Search -> Find, Gear -> Settings (Log tab removed).
        // Demo header: CENTERED title + subtitle, no top-right buttons
        val outer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(20), dp(16), dp(20), dp(8))
            setBackgroundColor(android.graphics.Color.TRANSPARENT) // global gems show through
        }
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER
        }
        // Title: "Il" coloured + "2Patch" plain — built from 2 TextViews so the gradient colour is exact
        val titleRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        // Il2 = light-purple gradient, same bold font for both parts
        val il2Part = tv("Il2", MR.style.TextAppearance_Material3_TitleLarge).apply {
            typeface = fontTitle(); textSize = 34f; letterSpacing = -0.02f
            // True gradient: light purple #E9D5FF -> #A78BFA, applied once width is known
            post {
                paint.shader = android.graphics.LinearGradient(0f, 0f, width.toFloat(), 0f,
                    intArrayOf(0xFFE9D5FF.toInt(), 0xFFC4B5FD.toInt(), 0xFFA78BFA.toInt()), // demo logo gradient
                    null, android.graphics.Shader.TileMode.CLAMP)
                invalidate()
            }
        }
        val patchPart = tv("Patch", MR.style.TextAppearance_Material3_TitleLarge).apply {
            typeface = fontTitle(); textSize = 34f; letterSpacing = -0.02f
            setTextColor(if (isNightNow()) 0xFFFFFFFF.toInt() else 0xFF1E1B2E.toInt()) // Patch: white on dark bg, near-black on white bg — never white-on-white
        }
        // App icon LEFT of the title, SAME height as the title text (34sp ≈ 44dp tall).
        // Loads res/drawable/ic_app_logo.png if you added it (the transparent logo);
        // otherwise falls back to the launcher icon, otherwise a lavender square — never blank, never crash.
        val logoView = android.widget.ImageView(this).apply {
            val logoId = resources.getIdentifier("ic_app_logo", "drawable", packageName)
                .takeIf { it != 0 }
                ?: resources.getIdentifier("ic_launcher", "mipmap", packageName).takeIf { it != 0 }
                ?: 0
            if (logoId != 0) setImageResource(logoId)
            else { // fallback: lavender rounded square with Il2 — only shows if no logo file exists
                background = GradientDrawable().apply {
                    setColor(0xFFC4B5FD.toInt()); cornerRadius = dp(12).toFloat()
                }
            }
            scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
            adjustViewBounds = true
        }
        titleRow.addView(logoView, LinearLayout.LayoutParams(dp(44), dp(44)).apply { marginEnd = dp(10) })
        titleRow.addView(il2Part); titleRow.addView(patchPart)
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
        col.addView(titleRow)
        val tagline = hint("Patch offline single-player games you own.", cOnVariant()).apply { textSize = 15f; gravity = Gravity.CENTER; setPadding(0, dp(8), 0, 0) }
        col.addView(tagline)
        row.addView(col, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
        // Demo has NO top-right buttons — Find/Settings live in the bottom nav
        outer.addView(row)
        statusText = hint(st.status, cOnSurface()).apply { visibility = View.GONE }
        outer.addView(statusText)
        return outer
    }


    private fun buildUi(): View {
        // ONE GemsView for the whole app, created here so it exists before any page.
        gemsView = GemsView(this)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(android.graphics.Color.TRANSPARENT) // cBg() lives on the outer frame
        }
        root.addView(header())
        progress = LinearProgressIndicator(this).apply { isIndeterminate = true; visibility = View.INVISIBLE }
        root.addView(progress, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        offsetField = Field("Function address (hex)", 1, true,
            "📌 Example: 1A2B3C — copy it from Find (RVA) or from Ghidra. Do NOT type a file offset here when RVA is ON.")
        rvaSwitch = sw("RVA — ON = address from Find, OFF = raw file offset", prefs.getBoolean("def_rva", true))
        targetCard = card(
            title("🎯  Target address"),
            subtitle("This is the function every Patch button below will edit. Fill it from Find, or type it by hand."),
            offsetField.asView(), rvaSwitch
        )
        autoSwitch = sw("Write each change straight into the original file", prefs.getBoolean("def_auto", true)).apply {
            // Lives in Settings > Defaults > Undo Changes now — it saves itself, no duplicate switch.
            setOnCheckedChangeListener { _, c -> prefs.edit().putBoolean("def_auto", c).apply() }
        }
        gemsEnabled = prefs.getBoolean("gems", true)
        pages = listOf(startPage(), findPage(), patchPage(), settingsPage())
        val frame = FrameLayout(this)
        pages.forEach { frame.addView(it, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT)) }
        root.addView(frame, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        // Floating bar: appears on Find while suggestions are ticked, so you never scroll to the bottom to patch them.
        selBarText = tv("", MR.style.TextAppearance_Material3_TitleSmall).apply { typeface = fontBodyMedium(); setTextColor(cOnSurface().toInt()) }
        selBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(20), dp(8), dp(12), dp(8)); visibility = View.GONE; elevation = dp(8).toFloat()
            background = GradientDrawable().apply { setColor(cCardBg()); cornerRadius = dp(32).toFloat(); setStroke(dp(1), cPrimary()) }
            addView(selBarText, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            addView(compactBtn("Clear") { selectedKeys.clear(); renderSuggestions() })
            addView(btn("Patch", 0) { patchSelected() }, LinearLayout.LayoutParams(WRAP_CONTENT, dp(48)).apply { marginStart = dp(8) })
        }
        frame.addView(selBar, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, Gravity.BOTTOM).apply { setMargins(dp(16), 0, dp(16), dp(12)) })
        // Floating pill bottom nav: floats above content,
        // rounded 32dp, soft shadow. Selected tab gets indigo pill highlight via theme.
        nav = BottomNavigationView(this).apply {
            inflateMenu(R.menu.nav)
            menu.removeItem(R.id.nav_log) // Settings stays, Log is removed
            labelVisibilityMode = NavigationBarView.LABEL_VISIBILITY_LABELED
            // Demo bottom bar: outlined dark pill. Selected tab gets a MUTED purple pill
            // (#6B5F7D in the demo) behind its icon, not bright lavender.
            background = GradientDrawable().apply {
                setColor(if (isNightNow()) 0xFF242424.toInt() else 0xF2FFFFFF.toInt())
                cornerRadius = dp(32).toFloat()
                setStroke(dp(1), cBorder())
            }
            itemActiveIndicatorColor = android.content.res.ColorStateList.valueOf(if (isNightNow()) 0xFF6B5F7D.toInt() else 0xFFC4B5FD.toInt())
            // BUG FIX (screenshot): icon and label live on DIFFERENT backgrounds.
            // Icon sits on the lavender pill -> dark icon. Label sits on the dark-gray
            // nav bar -> light-gray label. Using one colour for both made the
            // selected label near-black on dark gray = invisible ("Start").
            val iconSel = if (isNightNow()) 0xFFE9D5FF.toInt() else 0xFF1E1B2E.toInt() // light lavender icon on muted pill
            val iconUnsel = if (isNightNow()) 0xFFBFBFBF.toInt() else 0xFF5A5A6A.toInt()
            val labelSel = if (isNightNow()) 0xFFE8E8E8.toInt() else 0xFF1E1B2E.toInt()
            val labelUnsel = if (isNightNow()) 0xFFBFBFBF.toInt() else 0xFF5A5A6A.toInt()
            itemIconTintList = android.content.res.ColorStateList(
                arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                intArrayOf(iconSel, iconUnsel)
            )
            itemTextColor = android.content.res.ColorStateList(
                arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                intArrayOf(labelSel, labelUnsel)
            )
            itemTextAppearanceActive = MR.style.TextAppearance_Material3_LabelMedium
            itemTextAppearanceInactive = MR.style.TextAppearance_Material3_LabelMedium
            elevation = dp(8).toFloat()
            setOnItemSelectedListener { item ->
                val i = navIds.indexOf(item.itemId)
                if (i >= 0 && i != curPage) go(i); true
            }
        }
        val navWrap = FrameLayout(this).apply {
            setPadding(dp(16), dp(4), dp(16), dp(12))
            addView(nav, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        }
        root.addView(navWrap, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        // FULL-SCREEN layer: dark-gray bg -> GemsView (full height, behind
        // header + pages + bottom nav) -> content on top. Gems fall from the
        // very top of the screen to the very bottom on EVERY tab.
        val full = FrameLayout(this).apply {
            setBackgroundColor(cBg())
            addView(gemsView, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
            addView(root, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        }
        go(0, false); refreshHint()
        if (gemsEnabled) { gemsView.visibility = View.VISIBLE; gemsView.start() }
        return full
    }
    private fun go(i: Int, animate: Boolean = true) {
        val old = curPage; curPage = i
        // Gems: ALL tabs, only the Settings toggle turns them off.
        if (::gemsView.isInitialized) {
            if (gemsEnabled) { gemsView.visibility = View.VISIBLE; gemsView.start() }
            else { gemsView.stop(); gemsView.visibility = View.GONE }
        }
        pages.forEachIndexed { j, p ->
            if (j == i) { p.visibility = View.VISIBLE; if (animate && j != old) p.enter() }
            else { p.animate().cancel(); p.visibility = View.GONE }
        }
        if (nav.selectedItemId != navIds[i]) nav.selectedItemId = navIds[i]
        updateSelBar()
    }
    private fun goPatch(seg: Int) { go(2); selectSeg(seg) }
    private fun showSeg(i: Int) {
        curSeg = i
        sections.forEachIndexed { j, s ->
            if (j == i) { if (s.visibility != View.VISIBLE) { s.visibility = View.VISIBLE; s.enter() } }
            else s.visibility = View.GONE
        }
        targetCard.visibility = if (i == 0 || i == 1) View.VISIBLE else View.GONE
    }
    private fun refreshHint() {
        if (!::hintText.isInitialized) return
        hintText.text = when {
            st.patcher == null -> "Step 1: open libil2cpp.so or the game's APK."
            st.dump == null -> "Step 2: go to Find and tap Analyse. The app lists functions worth patching."
            else -> "Step 3: in Find, tap Apply fix on a function, then save from this page."
        }
    }

    // ---------- START TAB ----------
    private fun startPage(): View {
        hintText = tv("", MR.style.TextAppearance_Material3_BodyLarge).apply {
            typeface = fontBodyMedium(); setTextColor(cOnPrimaryContainer().toInt())
        }
        // ---- METADATA ROW — exactly mockup: icon square + title + subtitle + gradient Edit pill ----
        fun mockupRow(icon: String, titleText: String, subtitleText: String, actionText: String, onClick: () -> Unit): MaterialCardView {
            // Demo: line glyph in a tinted square. lib = lavender code glyph, meta = blue database glyph
            val isLib = titleText.contains("libil2cpp")
            val glyph = if (isLib) "⟨/⟩" else "≣"
            val tint = if (isLib) 0xFFC4B5FD.toInt() else 0xFF93C5FD.toInt()
            val iconV = TextView(this).apply {
                text = glyph; textSize = 20f; gravity = Gravity.CENTER
                setTextColor(tint)
                background = GradientDrawable().apply {
                    setColor((tint and 0x00FFFFFF) or 0x33000000)
                    cornerRadius = dp(16).toFloat()
                }
                setPadding(dp(8), dp(8), dp(8), dp(8))
            }
            val tV = tv(titleText, MR.style.TextAppearance_Material3_TitleMedium).apply {
                typeface = fontTitle(); textSize = 15f
                // Full text, never "…": 2 lines is enough for "global-metadata.dat"
                // to show as "global-metadata." / "dat". Truncating hid what the row is.
                maxLines = 1; ellipsize = TextUtils.TruncateAt.MIDDLE
                setTextColor(cOnSurface().toInt())
            }
            val sV = tv(subtitleText, MR.style.TextAppearance_Material3_BodySmall).apply {
                textSize = 13f; maxLines = 2; ellipsize = TextUtils.TruncateAt.END // subtitle must explain the row, not hide it
                setTextColor(cOnVariant().toInt())
                alpha = 1f
            }
            val mid = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; setPadding(dp(10), 0, dp(6), 0)
                addView(tV); addView(sV)
            }
            // BOTH Import buttons identical: same gradient, same white text, same size.
            // No outline variant — the metadata Import was outline, the lib one was gradient.
            val btn = MaterialButton(this).apply {
                text = actionText; isAllCaps = false; typeface = fontBodyMedium(); textSize = 14.5f
                cornerRadius = dp(16); minimumHeight = dp(52)
                backgroundTintList = android.content.res.ColorStateList.valueOf(primaryFill()); setTextColor(primaryText())
                setPadding(dp(10), 0, dp(10), 0)
                setOnClickListener { onClick() }
            }
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(16), dp(16), dp(16), dp(16))
                addView(iconV, LinearLayout.LayoutParams(dp(48), dp(48)))
                addView(mid, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
                addView(btn, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
            }
            return MaterialCardView(this, null, MR.attr.materialCardViewFilledStyle).apply {
                addView(row); radius = dp(24).toFloat()
                // Demo: outlined dark card, NOT a purple gradient card
                setCardBackgroundColor(cCardBg())
                cardElevation = 0f; strokeWidth = dp(1); strokeColor = cBorder()
                layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { bottomMargin = dp(12) }
                setOnClickListener { onClick() }
            }
        }
        // Do NOT restore metadata here: this runs while the Start page is being built,
        // before the user taps Continue. Restoring here made Files Info show the metadata
        // as loaded even though the .so was not loaded yet. Metadata is restored only
        // on Continue tap and in finishLoad(), after a file is actually loaded.
        val metaSub = if (st.metaName.isEmpty()) "Game metadata file" else "\u2713 " + st.metaName
        // Mockup subtitles: short + honest. File name replaces the subtitle once picked.
        val libSub = if (st.srcName.isEmpty()) "Native code library" else "\u2713 " + st.srcName
        val libRow = mockupRow("⟨/⟩", "libil2cpp.so", libSub, "Import") { pickFile(false) }
        // Was "Metadata / Edit" — now the real file name + Import button
        val metaRow = mockupRow("≣", "global-metadata.dat", metaSub, "Import") { pickMeta() }
        // ONE Undo card: last change or everything (replaces the two big cards).
        val undoCard = card(
            title("Undo"),
            subtitle("Revert the last patch, or every patch of this session."),
            row(btn("Undo last", 1) { undo(false) }, btn("Undo all", 3) { undo(true) }).top(12))
        // Files Info sits right under the two import rows, structured, in load order.
        filesInfoStatus = tv("", MR.style.TextAppearance_Material3_BodyLarge).apply {
            typeface = fontBodyMedium(); setTextColor(cOnVariant().toInt()); setPadding(dp(8), 0, 0, 0)
        }
        filesInfoBody = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val filesInfoHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            addView(title("Files Info:"))
            addView(filesInfoStatus)
        }
        val infoCard = card(filesInfoHeader, filesInfoBody.top(8))
        refreshFilesInfo() // empty state shows "Files Info:  No Files Loaded."
        // 12. Continue with last game — only when nothing is open right now.
        // Short name, not the raw filename twice: "1Loot_Road_...-v1.23.1.apk"
        // used to appear once as the game AND once inside the metadata line,
        // a 6-line wall of the same text. Metadata is just ✓ / not saved yet.
        val lastUri = prefs.getString("last_uri", null); val lastName = prefs.getString("last_name", null)
        val shortGame = (lastName ?: "").removeSuffix(".apk").removeSuffix(".xapk").removeSuffix(".zip")
            .replace('_', ' ').trim().ifEmpty { "last game" }
        val metaLine = if (!prefs.getString("last_meta_name", null).isNullOrEmpty()) "Metadata: ✓ saved" else "Metadata: not saved yet — import it after Continue"
        var continueRef: View? = null
        val continueCard = if (st.patcher == null && !lastUri.isNullOrEmpty()) card(
            title("Continue with last game?"),
            subtitle("Pick up where you left off:\n$shortGame\n$metaLine").apply { maxLines = 4; ellipsize = TextUtils.TruncateAt.END },
            row(
                btn("Continue", 0) {
                    try { restoreLastMetadata(); loadSource(Uri.parse(lastUri)) } catch (e: Exception) { toast("That file is gone — pick it again") }
                },
                btn("Clear", 2) { forgetLastGame(); continueRef?.visibility = View.GONE }
            ).top(8)).also { continueRef = it } else null
        // 1. Auto-backup — pristine copy made the moment the file loaded.
        val backupCard = card(
            title("Backup"),
            subtitle("Auto-backup saved on load. Newest 3 kept in the app folder. Restore picks a date — a bad patch never loses your game."),
            row(btn("Backups", 2) { restoreBackup() }, btn("Verify all", 2) { verifyAllPatches() }))
        // Patches go into a working copy; these buttons write it out.
        val outputCard = card(
            title("Save patched file"),
            subtitle("Opened an APK: tap Build patched APK. Opened a .so: tap Save a copy."),
            row(btn("Build patched APK", 2) { buildApk() }, btn("Save a copy", 2) { saveCopy() }))
        // 3. Patch history — every patch this session, each with its own Undo.
        historyList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val historyCard = card(
            title("Patch history"),
            subtitle("Every patch this session. Undo just one, without touching the rest."),
            historyList.top(4),
            btn("Clear history", 2) { history.clear(); refreshHistory() }.top(4).also { clearHistoryBtn = it })
        refreshHistory()
        // Short tip right under the two import rows (was a bold 5-line block at the very top).
        val importHint = hint("Use these two only if you already extracted libil2cpp.so and global-metadata.dat. For an APK, use the button above.").apply { textSize = 13f; gravity = Gravity.START; setPadding(dp(8), 0, dp(8), dp(12)) }
        // Route 1: straight from the APK / bundle. Route 2 (the two rows below): loose files from a folder.
        val apkCard = card(
            title("Import from APK"),
            subtitle("Pick the game's .apk, .apks, .xapk or .apkm. libil2cpp.so and global-metadata.dat are found automatically."),
            btn("Choose APK or bundle", 0) { pickFile(true) }.top(12).also { apkImportBtn = it })
        importNote = hint("").apply { visibility = View.GONE; setPadding(dp(8), 0, dp(8), dp(8)) }
        closeFilesBtn = btn("Close loaded files", 2) { closeFiles() }.also { it.visibility = View.GONE; it.layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { bottomMargin = dp(14) } }
        fun firstButton(v: View): MaterialButton? {
            if (v is MaterialButton) return v
            if (v is android.view.ViewGroup) for (i in 0 until v.childCount) firstButton(v.getChildAt(i))?.let { return it }
            return null
        }
        libImportBtn = firstButton(libRow); metaImportBtn = firstButton(metaRow)
        val startViews = mutableListOf<View>()
        if (continueCard != null) startViews.add(continueCard)
        startViews.add(apkCard)
        startViews.add(label("Or import extracted files", cPrimary()))
        startViews.addAll(listOf(libRow, metaRow, importHint, importNote!!, closeFilesBtn!!, infoCard, outputCard, undoCard, backupCard, historyCard))
        return page(*startViews.toTypedArray())
    }

    private fun findPage(): ScrollView {
        metaText = hint(if (st.metaName.isEmpty()) "APK: found automatically. For a plain .so, pick global-metadata.dat." else "Metadata: ${st.metaName}")
        // Metadata pick removed from Find — import it once on Start (global-metadata.dat row).
        // metaText is kept as a plain object so the metadata import + clearCache don't crash.
        // Finished Analysing line: ONE row, no wrap, no scroll, never out of the card border.
        // Single line + END ellipsize, so even a huge count stays inside the card.
        sumText = tv(summaryLine(), MR.style.TextAppearance_Material3_BodyLarge).apply { typeface = fontBodyMedium(); setTextColor(cOnSurface().toInt()); maxLines = 1; isSingleLine = true; ellipsize = TextUtils.TruncateAt.END; textSize = 15f }
        techBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
        showTech(st.dumpReport)
        cancelAnalyzeBtn = btn("Cancel", 3) { cancelAnalyze = true; toast("Cancelling Analyse…") }.apply { visibility = View.GONE }
        // Toggle buttons flip their own label: Show -> Hide and back, same as Show / Hide.
        // var + captured ref: btn()'s click lambda takes no view argument, so `it` would not compile here.
        var techBtn: MaterialButton? = null
        techBtn = btn("Show technical details", 2) {
            toggle(techBox)
            techBtn?.text = if (techBox.visibility == View.VISIBLE) "Hide technical details" else "Show technical details"
        }
        techDetailsBtn = techBtn!!
        val run = card(
            title("Analyse"),
            subtitle("Finds the methods that control gems, coins, ads, premium and more. Names are hints — always test in-game."),
            row(btn("Analyse", 0) { doAnalyze() }, cancelAnalyzeBtn).top(12), sumText.top(12),
            techBtn!!.top(8), techBox.top(8))
        // GROUP / CATEGORY / FILTER are DROPDOWNS in ONE card, identical to the live demo.
        selectedCats.clear(); selectedCats.addAll(groupCats()) // default: all categories of the group
        val groupNames = listOf("All") + chipGroups.keys.toList()
        val groupView = dropdownField("Group", "All groups — includes Unlocks & Timers.", selectedGroup,
            { groupNames },
            { g -> selectedGroup = g; showFavsOnly = false; selectedCats.clear(); selectedCats.addAll(groupCats()); selectedCategoryDisplay = categoryDisplay(); refreshCatChipLabels(); sugLimit = 25; renderSuggestions() },
            { v -> groupDropdownValue = v }, { h -> groupHelperText = h }, showHelper = false)
        val categoryView = dropdownField("Category", "Tick one or several categories • Favorites is always available.", selectedCategoryDisplay,
            { listOf("⭐ Favorites") + groupCats().map { c -> "$c • ${st.suggestions.count { it.category == c }}" } },
            { /* single-pick path unused — the multi dialog below owns picking */ },
            { v -> categoryDropdownValue = v }, { h -> categoryHelperText = h },
            onOpen = { showMultiCategoryDialog() }, showHelper = false)
        val filterView = dropdownField("Filter", "", listOf("All", "Patched", "New")[findFilterMode.coerceIn(0, 2)] + " (${st.suggestions.size})",
            { val total = st.suggestions.size; val p = st.suggestions.count { sugKey(it) in patchedKeys || it.rva in patchedRvas }; listOf("All ($total)", "Patched ($p)", "New (${total - p})") },
            { picked ->
                findFilterMode = when { picked.startsWith("Patched") -> 1; picked.startsWith("New") -> 2; else -> 0 }
                sugLimit = 25; renderSuggestions()
            },
            { v -> filterDropdownValue = v }, showHelper = false)
        // Search history as a pill dropdown (demo: "🕘 Search history ⌄") — now with
        // its own "SEARCH HISTORY" label above the pill, same lavender caps style
        // as Group / Category / Filter, so it reads as a fourth dropdown, not a stray button.
        val historyLabel = TextView(this).apply { text = "SEARCH HISTORY"; textSize = 11f; letterSpacing = 0.15f; typeface = fontTitle(); setTextColor(cPrimary()); setPadding(0, dp(12), 0, dp(6)) }
        val historyPill = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(16), 0, dp(16), 0) }
        historyPill.background = GradientDrawable().apply { setColor(if (isNight()) 0xFF404040.toInt() else cCardBg2()); cornerRadius = dp(28).toFloat(); setStroke(dp(1), if (isNight()) 0xFF5A5A5A.toInt() else cBorder()) }
        historyPill.layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, dp(56)).apply { topMargin = dp(8) } // sits right under the search box, same height
        val historyPillLabel = TextView(this).apply { text = "Search history"; textSize = 14f; typeface = fontBodyMedium(); setTextColor(cOnSurface()) }
        val historyChev = TextView(this).apply { text = "⌄"; textSize = 18f; typeface = fontTitle(); setTextColor(cPrimary()); setPadding(dp(8), 0, 0, 0) }
        historyPill.addView(historyPillLabel, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)); historyPill.addView(historyChev)
        historyPill.setOnClickListener {
            val h = (prefs.getString("search_history", "") ?: "").split("|||").filter { it.isNotEmpty() }
            if (h.isEmpty()) toast("No searches yet")
            else MaterialAlertDialogBuilder(this).setTitle("Recent searches").setItems(h.toTypedArray()) { _, i -> filterField.text = h[i]; sugLimit = 25; renderSuggestions() }.setNegativeButton("Clear") { _, _ -> prefs.edit().remove("search_history").apply(); toast("Search history cleared") }.show()
        }
        val filtersCard = card(groupView, categoryView, filterView)
        showingText = TextView(this).apply { text = "Showing 0 of 0"; textSize = 15f; typeface = fontTitle(); setTextColor(cOnSurface()); setPadding(dp(4), dp(8), 0, dp(4)) }
        // Search box: the explanation now lives ABOVE the box as its label, replacing
        // the old "SEARCH SUGGESTIONS" label — no helper text under the box anymore,
        // so the box sits straight above "Showing N of M". Field helper = null.
        filterField = Field("Search suggestions...", 1, false, null)
        // Same look as the Search history / Group pills: rounded 28dp, same fill and border.
        filterField.layout.apply {
            setBoxCornerRadii(dp(28).toFloat(), dp(28).toFloat(), dp(28).toFloat(), dp(28).toFloat())
            boxBackgroundColor = if (isNight()) 0xFF404040.toInt() else cCardBg2()
            setBoxStrokeColor(if (isNight()) 0xFF5A5A5A.toInt() else cBorder())
        }
        sugList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        emptyText = hint("Run Analyse to see suggestions.").apply { setPadding(dp(4), dp(8), 0, dp(8)) }
        moreBtn = btn("Show more", 2) { sugLimit += 25; renderSuggestions() }
        moreBtn.visibility = View.GONE
        // 9. Patch every ticked suggestion in one go. 6. Recently patched, one tap to reuse.
        patchSelectedBtn = btn("Patch selected", 2) { patchSelected() }
        recentList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val profCard = card(
            title("Smart profiles"),
            subtitle("Save what you patched by function name. After a game update, run Analyse and apply it again; addresses are found automatically."),
            row(btn("Save", 2) { saveSmartProfile() }, btn("Apply", 2) { applySmartProfile() }),
            row(btn("Export", 2) { exportSmartProfile() }, btn("Import", 2) { pickText(REQ_IMPORT_SMART) }).top(4))
        val exp = card(
            title("Export"),
            subtitle("Save results as JSON so you can share them, compare two versions of a game, or keep a backup of what you found."),
            row(btn("Suggestions", 2) { exportSuggestions() }.apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END }, btn("Everything", 2) { exportJson() }.apply { maxLines = 1 }))
        // Option 9 (Search-first) - exactly like the demo: SEARCH on top, then labelled
        // GROUP / CATEGORY / FILTER rows, then a SHOWING line. Nothing else moved.
        val pg = page(
            label("SCAN", cPrimary()), run, // was green cSuccess() — now lavender like EXPORT
            // "2 FIX" header removed — it was a stray label with no FIX content under
            // it. GROUP / CATEGORY / FILTER stay exactly as they were.
            // Label above the box = the explanation itself (not uppercased — label()
            // would force "SEARCH INSIDE THE CARDS BELOW..." into caps). Same
            // padding as the other section labels, normal sentence case.
            tv("Search class, method, RVA, category or return type, e.g. getGems, 225C6E0, Ads. Leave empty to see everything.", MR.style.TextAppearance_Material3_BodyMedium).apply {
                typeface = fontBodyMedium(); setTextColor(cOnSurface().toInt()); setPadding(dp(4), dp(16), 0, dp(6)); setLineSpacing(0f, 1.25f)
            }.top(8),
            filterField.asView(),
            historyPill,
            filtersCard.apply { (layoutParams as LinearLayout.LayoutParams).topMargin = dp(8) },
            showingText,
            emptyText, sugList.top(0), moreBtn.top(4),
            patchSelectedBtn.top(4),
            btn("Patch all in a category", 2) { patchAllInCategory() }.top(4).also { patchAllBtn = it },
            btn("Add shown to Batch list", 2) { sendToBatch() }.top(8).also { addBatchBtn = it },
            label("RECENTLY PATCHED", cPrimary()),
            card(title("Recently patched"), subtitle("Tap Use to fill one in again in Patch."),
                recentList.top(4)),
            label("PROFILES", cPrimary()), profCard,
            label("EXPORT", cPrimary()), exp
        )
        filterField.edit.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) {
                filterField.edit.removeCallbacks(filterDebounce)
                filterField.edit.postDelayed(filterDebounce, 150)
            }
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        })
        // Search history: save a search only when it is finished (keyboard Done, or leaving
        // the box), not on every key press, so "ge", "get", "getg" are not all stored.
        filterField.edit.imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH
        filterField.edit.setOnEditorActionListener { _, _, _ -> saveSearchHistory(); false }
        filterField.edit.setOnFocusChangeListener { _, focused -> if (!focused) saveSearchHistory() }
        renderSuggestions(); refreshRecent()
        return pg
    }

    // Summary under Analyze: ONE line only — "Finished Analysing: N suggestions".
    // Shorter than "Finished Analysing (N suggestions)" — no parentheses, no trailing
    // sentence — so it fits one row inside the card even at 4-digit counts.
    // Per-category counts already live inside the chips ("Resources • 12"), so the
    // old "Found 114 resources, 400 ads, ..." wall is gone.
    private fun summaryLine(): String {
        if (st.dump == null) return "Nothing analysed yet."
        return "Finished Analysing: ${st.suggestions.size} suggestions"
    }
    private fun catColor(c: String): Int = Hints.colorFor(c)
    private fun catEmoji(c: String): String = Hints.emojiFor(c)
    private fun effectText(s: Suggestion): String = when (s.kind) {
        "bool" -> "Always returns " + s.value
        else -> "Always returns " + s.value + " (" + s.kind + ")"
    }
    private fun suggestionCard(s: Suggestion, favs: Set<String> = favKeys()): View {
        val col = catColor(s.category)
        val pill = tv("${catEmoji(s.category)}  ${s.category.uppercase()}" + if (isUiClass(s)) " • UI" else "", MR.style.TextAppearance_Material3_LabelSmall).apply {
            typeface = fontTitle(); letterSpacing = 0.08f; setTextColor(col.toInt())
            background = GradientDrawable().apply { setColor((col and 0x00FFFFFF) or 0x26000000); cornerRadius = dp(8).toFloat() }
            setPadding(dp(8), dp(2), dp(8), dp(2))
        }
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            addView(pill); addView(View(context), LinearLayout.LayoutParams(0, 1, 1f))
            addView(hint("RVA 0x%X".format(s.rva)).apply { typeface = fontMono() })
        }
        // Split "QuestBoard.get__HasClaimableAchievements" into two labelled lines:
        // Class: QuestBoard
        // Method: get__HasClaimableAchievements
        // Long method names wrap onto the next line instead of running off the card.
        val classV = tv("Class: " + s.cls, MR.style.TextAppearance_Material3_TitleSmall).apply {
            typeface = fontBodyMedium(); setTextColor(cOnSurface().toInt()); setPadding(0, dp(8), 0, 0)
        }
        val methodV = tv("Method: " + s.method, MR.style.TextAppearance_Material3_TitleSmall).apply {
            typeface = fontBodyMedium(); setTextColor(cOnSurface().toInt()); setPadding(0, dp(2), 0, 0)
        }
        // Tier row: ● Safe / Powerful / Risky + WHY line — the user no longer has to guess.
        val tier = hintTier(s)
        val tierLabel = when (tier) { 0 -> "●  SAFE — TRY FIRST"; 2 -> "●  RISKY — BACKUP FIRST"; else -> "●  POWERFUL — TEST IT" }
        val tierColor = when (tier) { 0 -> cSuccess(); 2 -> cError(); else -> cWarning() }
        val tierV = tv(tierLabel, MR.style.TextAppearance_Material3_LabelSmall).apply { typeface = fontTitle(); setTextColor(tierColor.toInt()) }
        val whyV = tv(whyText(s), MR.style.TextAppearance_Material3_BodySmall).apply { typeface = fontBody(); setTextColor(cOnVariant().toInt()); setPadding(0, dp(2), 0, 0) }
        // Effect line is coloured: green = safe return-value patch, orange = check what it does first
        val effect = tv(effectText(s), MR.style.TextAppearance_Material3_BodyMedium).apply {
            typeface = fontBodyMedium(); setTextColor(cSuccess().toInt())
        }
        // ONE row: [☐] [★] [Copy] [Apply fix] [Edit] — compact buttons, own widths, nothing clipped.
        val key = sugKey(s)
        val check = CheckBox(this).apply {
            isChecked = key in selectedKeys
            minimumWidth = 0; setPadding(0, 0, 0, 0)
            scaleX = 0.85f; scaleY = 0.85f // smaller tick box = ~8dp saved, still tappable
            setOnCheckedChangeListener { _, c -> if (c) selectedKeys.add(key) else selectedKeys.remove(key); refreshPatchSelectedBtn() }
        }
        val star = compactBtn(if (key in favs) "★" else "☆") {
            val f2 = favKeys(); if (key in f2) f2.remove(key) else f2.add(key); saveFavs(f2)
            renderSuggestions(); toast(if (key in f2) "Added to Favorites" else "Removed from Favorites")
        }
        val copy = compactBtn("Copy") { copyText("patch", "0x%X  %s.%s  %s".format(s.rva, s.cls, s.method, s.patch())) }
        lateinit var ap: MaterialButton
        ap = compactBtn("Apply fix", 2) { quickApply(s) { ap.text = "Applied ✓" } }
        val edit = compactBtn("Edit") { applySuggestion(s) }
        // ONE row, NO scroll, NO clipping: weighted row fills the card exactly.
        // Weights: ☐ 0.7 / ☆ 0.9 / Copy 1.0 / Apply fix 1.5 / Edit 0.9 = 5.0
        // On a 360dp phone with 16dp card padding: ~328dp inside -> Apply fix ~98dp,
        // Copy ~65dp, Edit ~59dp — every label fully visible, nothing out of border.
        val actions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(8), 0, 0)
            fun addW(v: View, w: Float) = addView(v, LinearLayout.LayoutParams(0, WRAP_CONTENT, w).apply { if (childCount > 0) marginStart = dp(4) })
            addW(check, 0.7f); addW(star, 0.9f); addW(copy, 1.0f); addW(ap, 1.5f); addW(edit, 0.9f)
        }
        val patchedMark = if (key in patchedKeys) hintSuccess("✓ Patched this session") else null // 11. patched marker
        return if (patchedMark != null) card(top, classV, methodV, tierV, whyV, effect, hint("returns " + s.ret + "   " + s.note).top(2), patchedMark, actions)
        else card(top, classV, methodV, tierV, whyV, effect, hint("returns " + s.ret + "   " + s.note).top(2), actions)
    }
    private fun saveSearchHistory() {
        val q = filterField.text.trim(); if (q.length < 2) return
        val h = (prefs.getString("search_history", "") ?: "").split("|||").filter { it.isNotEmpty() && it != q }
        prefs.edit().putString("search_history", (listOf(q) + h).take(10).joinToString("|||")).apply()
    }
    private fun refreshCatChipLabels() {
        // Demo: dropdown values + helper lines update on every render.
        if (!::categoryDropdownValue.isInitialized) return
        val counts = HashMap<String, Int>()
        for (s in st.suggestions) { val c = s.category; counts[c] = (counts[c] ?: 0) + 1 }
        // Keep the ticked set, dropping any category the current group no longer
        // offers (e.g. group changed) — never fall back to a single category.
        // System is LAST in the All group, so it sits at the bottom of the picker;
        // scroll the picker to the end to tick it.
        if (!showFavsOnly) { selectedCats.retainAll(groupCats()); if (selectedCats.isEmpty()) selectedCats.addAll(groupCats()) }
        selectedCategoryDisplay = categoryDisplay()
        if (categoryDropdownValue.text.toString() != selectedCategoryDisplay) categoryDropdownValue.text = selectedCategoryDisplay
        if (::groupDropdownValue.isInitialized && groupDropdownValue.text.toString() != selectedGroup) groupDropdownValue.text = selectedGroup
        if (::filterDropdownValue.isInitialized) {
            val total = st.suggestions.size
            val p = st.suggestions.count { sugKey(it) in patchedKeys || it.rva in patchedRvas }
            val fName = when (findFilterMode) { 1 -> "Patched ($p)"; 2 -> "New (${total - p})"; else -> "All ($total)" }
            if (filterDropdownValue.text.toString() != fName) filterDropdownValue.text = fName
        }
        if (::groupHelperText.isInitialized) groupHelperText.text = if (selectedGroup == "All") "All groups — includes Unlocks & Timers." else "Group: $selectedGroup — ${groupCats().size} categories."
        if (::categoryHelperText.isInitialized) categoryHelperText.text = "${groupCats().size} categories in this group • tick one or several • Favorites is always available."
    }
    private fun updateSelBar() {
        if (!::selBar.isInitialized) return
        selBarText.text = "${selectedKeys.size} selected"
        selBar.visibility = if (selectedKeys.isNotEmpty() && curPage == 1) View.VISIBLE else View.GONE
    }
    private fun refreshPatchSelectedBtn() {
        updateSelBar()
        if (!::patchSelectedBtn.isInitialized) return
        patchSelectedBtn.text = if (selectedKeys.isEmpty()) "Patch selected" else "Patch selected (${selectedKeys.size})"
    }
    // Technical details as a tidy table: labelled summary rows, an assemblies list (problems first), notes.
    private fun showTech(raw: String) {
        techBox.removeAllViews()
        if (raw.isBlank()) return
        val p = TechReport.parse(raw)
        val mono = fontMono()
        fun cell(t: String, color: Int, size: Float = 12f, bold: Boolean = false) = tv(t, MR.style.TextAppearance_Material3_BodySmall).apply {
            typeface = if (bold) Typeface.create(mono, Typeface.BOLD) else mono; textSize = size; setTextColor(color)
        }
        fun kv(k: String, v: String) = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(3), 0, dp(3))
            addView(tv(k, MR.style.TextAppearance_Material3_BodySmall).apply { setTextColor(cOnVariant()); textSize = 12.5f },
                LinearLayout.LayoutParams(0, WRAP_CONTENT, 0.42f))
            addView(cell(v, cOnSurface()), LinearLayout.LayoutParams(0, WRAP_CONTENT, 0.58f))
        }
        if (!p.ok) {
            techBox.addView(label("Analysis failed", cError()))
            techBox.addView(cell(p.raw, cOnSurface(), 11.5f).apply { setTextIsSelectable(true) }.top(6))
        } else {
            techBox.addView(label("Summary"))
            for (row in p.summary) techBox.addView(kv(row.key, row.value))
            if (p.assemblies.isNotEmpty()) {
                val bad = p.assemblies.count { it.status != "ok" }
                techBox.addView(label("Assemblies  ·  " + p.assemblies.size + if (bad > 0) "  ·  $bad with problems" else "").top(14))
                for (a in TechReport.sorted(p.assemblies)) {
                    val col = when (a.status) { "ok" -> cSuccess(); "differs" -> cWarning(); else -> cError() }
                    val right = when (a.status) {
                        "ok" -> String.format(java.util.Locale.US, "%,d", a.methods)
                        "differs" -> "count differs"
                        else -> "not found"
                    }
                    techBox.addView(LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(3), 0, dp(3))
                        addView(cell("●", col, 10f), LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginEnd = dp(8) })
                        addView(cell(a.name.removeSuffix(".dll"), cOnSurface()).apply {
                            maxLines = 1; isSingleLine = true; ellipsize = android.text.TextUtils.TruncateAt.MIDDLE
                        }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
                        addView(cell(right, if (a.status == "ok") cOnVariant() else col), LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginStart = dp(8) })
                    })
                }
            }
            if (p.notes.isNotEmpty()) {
                techBox.addView(label("Notes").top(14))
                for (t in p.notes) techBox.addView(cell(t, cWarning(), 12f).top(4))
            }
        }
        techBox.addView(btn("Copy report", 2) {
            val head = "Il2Patch v" + appVersion() + "  |  Android " + Build.VERSION.RELEASE + "  |  " + Build.MANUFACTURER + " " + Build.MODEL + "\n\n"
            copyToClipboard("Il2Patch report", head + raw)
            toast("Report copied")
        }.top(14))
    }
    private fun paintFilterButtons() {
        // All / Patched / New is a dropdown now; void functions are never suggested.
    }
    private fun renderSuggestions() {
        if (!::sugList.isInitialized) return
        paintFilterButtons()
        // Dropdowns stay as picked — nothing to show/hide per render.
        refreshCatChipLabels()
        sugList.removeAllViews()
        val favs = favKeys() // parsed ONCE per render, shared by filter + all cards
        val list = filteredSuggestions(favs = favs)
        updateShowingLine(list.take(sugLimit).size, list.size)
        if (list.isEmpty()) {
            emptyText.text = when {
                st.dump == null -> "Run Analyse to see suggestions."
                st.suggestions.isEmpty() -> "No non-void functions with matching names were found."
                showFavsOnly -> "No favorites yet — tap ⭐ on a card to favorite it, then it shows here."
                filterField.text.trim().isNotEmpty() -> "No matches for \"${filterField.text.trim()}\". Clear the search to see everything."
                findFilterMode == 1 -> "Nothing patched yet — patch something and it shows here."
                findFilterMode == 2 -> "Nothing new — everything here is already patched."
                else -> "No matches. Change the filters."
            }
            emptyText.visibility = View.VISIBLE; moreBtn.visibility = View.GONE
            // Nothing to patch yet — hide the action buttons instead of leaving
            // tappable buttons that do nothing (same rule as Clear history).
            if (::patchSelectedBtn.isInitialized) patchSelectedBtn.visibility = View.GONE
            if (::patchAllBtn.isInitialized) patchAllBtn.visibility = View.GONE
            if (::addBatchBtn.isInitialized) addBatchBtn.visibility = View.GONE
            if (::techDetailsBtn.isInitialized) techDetailsBtn.visibility = if (st.dump == null) View.GONE else View.VISIBLE
            return
        }
        emptyText.visibility = View.GONE
        if (::patchSelectedBtn.isInitialized) patchSelectedBtn.visibility = View.VISIBLE
        if (::patchAllBtn.isInitialized) patchAllBtn.visibility = View.VISIBLE
        if (::addBatchBtn.isInitialized) addBatchBtn.visibility = View.VISIBLE
        if (::techDetailsBtn.isInitialized) techDetailsBtn.visibility = View.VISIBLE
        list.take(sugLimit).forEachIndexed { i, s ->
            val c = suggestionCard(s, favs); sugList.addView(c); if (i < 10) c.enter(i * 30L)
        }
        if (list.size > sugLimit) { moreBtn.text = "Show more (" + (list.size - sugLimit) + " left)"; moreBtn.visibility = View.VISIBLE }
        else moreBtn.visibility = View.GONE
        refreshPatchSelectedBtn()
    }
    private fun pickMeta() {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT).apply { addCategory(Intent.CATEGORY_OPENABLE); type = "*/*" }
        @Suppress("DEPRECATION") startActivityForResult(i, REQ_PICK_META)
    }
    private fun extractMetaFromApk(apk: File): File? {
        val out = File(metaDir(), "meta_apk.dat")
        java.util.zip.ZipFile(apk).use { z ->
            val e = z.entries().toList().firstOrNull { it.name.endsWith("global-metadata.dat") } ?: return null
            z.getInputStream(e).use { i -> FileOutputStream(out).use { o -> copyStream(i, o, "Extracting metadata") } }
        }
        return out
    }
    private fun doAnalyze() {
        if (st.patcher == null) { toast("Open libil2cpp.so or the APK first"); go(0); return }
        if (analyzing) { toast("Already analysing — wait for it to finish"); return } // double-tap guard
        analyzing = true
        // Android 13+: ask once so the Analyze progress notification can actually show.
        // If the user says no, Analyze still runs — the notification just stays hidden.
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 99)
        }
        // Foreground service: WITHOUT this, Android kills the app when the user locks
        // the screen mid-Analyze (10-60s) and the job dies halfway. PatchService
        // existed with 0 callers — now it actually runs for Analyse + Build APK.
        PatchService.start(this, PatchService.JOB_ANALYZE, "Analysing game...")
        cancelAnalyze = false; cancelAnalyzeBtn.visibility = View.VISIBLE
        bg {
            try {
            st.dump?.close(); st.dump = null; st.suggestions = emptyList(); ui { renderSuggestions() }
            var mf = st.metaFile; val apk = st.apkFile
            if (mf == null && apk != null) {
                mf = extractMetaFromApk(apk)
                if (mf != null) { st.metaFile = mf; st.metaName = "global-metadata.dat (from the APK)"; ui { metaText.text = "Metadata: ${st.metaName}"; refreshFilesInfo() } }
            }
            if (mf == null) { toast("Pick global-metadata.dat first"); return@bg }
            var an: Il2CppAnalyzer? = null
            try {
                an = Il2CppAnalyzer(mf, work)
                an.analyze { if (cancelAnalyze) throw AnalyzeCancelled(); setStatus(it) }
                // Second layer: if the analyzer swallowed the throw, this still cancels —
                // results are discarded before they can ever reach st.suggestions.
                if (cancelAnalyze) throw AnalyzeCancelled()
                val sg = dedupByRva(an.suggestions())
                st.dump = an; st.suggestions = sg
                st.dumpReport = "Done.\n" + an.diag.toString()
                setStatus("Analysing done: ${an.resolvedMethods} methods")
                log("Analysing done: ${an.resolvedMethods} methods, ${sg.size} suggestions")
                ui { sumText.text = summaryLine(); showTech(st.dumpReport); sugLimit = 25; renderSuggestions(); refreshHint(); refreshFilesInfo()
                    toast("Analysed: ${sg.size} suggestions") }
            } catch (e: AnalyzeCancelled) {
                // 3. Cancelled: throw from the callback stops the analyzer loop early,
                // and the flag check right after analyze() catches the case where the
                // analyzer swallowed the throw. Cancel always wins, never half-applies.
                setStatus("Analyse cancelled"); log("Analyse cancelled by user"); an?.close()
                ui { sumText.text = "Analyse cancelled. Tap Analyse to try again." }
            } catch (e: Exception) {
                val rep = "Analysing failed:\n" + (e.message ?: e.toString()) + "\n\n" + (an?.diag ?: "")
                st.dumpReport = rep; setStatus("Analysing failed"); log(rep); an?.close()
                ui { sumText.text = "Analysing failed. Details below."; showTech(rep); techBox.visibility = View.VISIBLE }
            }
            } finally { analyzing = false; PatchService.stop(this); ui { if (::cancelAnalyzeBtn.isInitialized) cancelAnalyzeBtn.visibility = View.GONE } }
        }
    }
    // One method = one card. The analyzer emits one Suggestion per keyword match,
    // so get_QuestFocusGroupChangeAllowed matched BOTH Bars and Daily and showed twice
    // with the same RVA 0x225C6E0. First occurrence wins (Bars sorts before Daily).

    private fun dedupByRva(list: List<Suggestion>): List<Suggestion> = list.distinctBy { it.rva }
    private fun filteredSuggestions(cat: String? = null, favs: Set<String> = favKeys()): List<Suggestion> {
        val query = SmartProfile.Query.parse(filterField.text.trim())
        val q = if (query.isEmpty) "" else "x"
        // 4. Typing a name searches ALL categories — a name search should never be
        //    hidden because its category chip is off. 5. Favorites also ignores chips.
        val ignoreCats = q.isNotEmpty() || showFavsOnly
        // Defensive: empty selectedCats (e.g. render fired mid-rebuild) must NOT
        // filter everything out — chips default to all-checked, so empty means "all".
        val activeCats = if (selectedCats.isEmpty()) cats.toSet() else selectedCats
        return st.suggestions.filter {
            (it.ret != "void") && // void functions are never suggested, anywhere
                (ignoreCats || (if (cat == null) it.category in activeCats else it.category == cat)) &&
                (showFavsOnly.not() || sugKey(it) in favs) &&
                (q.isEmpty() || run {
                    val rvaHex = "%X".format(it.rva).lowercase()
                    val hay = (it.cls + "." + it.method + " " + it.category + " " + it.kind + " " + it.value + " " + it.ret + " " +
                        whyText(it) + " " + (it.note ?: "")).lowercase()
                    query.matches(hay, rvaHex)
                }) &&
                (findFilterMode == 0 || (findFilterMode == 1 && (sugKey(it) in patchedKeys || it.rva in patchedRvas)) || (findFilterMode == 2 && sugKey(it) !in patchedKeys && it.rva !in patchedRvas))
        }.distinctBy { it.rva } // safety net: even if a stale list ever contains a dup RVA, render it once
            .sortedWith(compareBy({ isUiClass(it) }, { it.category }, { it.cls + "." + it.method }))
    }
    private fun quickApply(s: Suggestion, done: () -> Unit) {
        val p = st.patcher ?: return toast("Open a file first")
        val off = toFileOffset(s.rva, true) ?: return toast("Address is not inside the file")
        val data = try { Asm.assemble(s.patch(), is64()) } catch (e: Exception) { return toast("Value: ${e.message}") }
        if (off < 0 || off + data.size > p.size()) return toast("Patch runs past the end of the file")
        val auto = autoSwitch.isChecked
        bg {
            val old = applyOne(p, off, data, auto, s.cls + "." + s.method)
            markPatched(s)
            recordRecent(s.cls + "." + s.method, "%X".format(s.rva), s.kind, s.value)
            log("0x%X  %s.%s -> %s  (was %s)".format(off, s.cls, s.method, s.patch(), Hex.fmt(old)))
            setStatus("${p.journal.size} change(s) this session")
            ui {
                done(); renderSuggestions(); refreshRecent()
                val sb = Snackbar.make(findViewById(android.R.id.content), "Patched " + s.method, Snackbar.LENGTH_LONG)
                sb.setAnchorView(nav); sb.setAction("Undo") { undo(false) }; sb.show()
            }
        }
    }
    private fun applySuggestion(s: Suggestion) {
        offsetField.text = "%X".format(s.rva); rvaSwitch.isChecked = true
        val i = types.indexOf(s.kind); if (i >= 0) selectType(i)
        valueField.text = s.value; goPatch(0)
        toast("Filled in ${s.cls}.${s.method}. Change it if you like, then apply.")
    }
    // 1. NEW: Patch ALL suggestions in one category — category picker, then a CONFIRM
    // dialog listing every function first, so nothing is patched blind. Same per-patch
    // path as Apply fix (applyOne): history, recent, patched marker, write-through.
    private fun patchAllInCategory() {
        if (st.suggestions.isEmpty()) return toast("Nothing yet. Run Analyse first.")
        if (st.patcher == null) return toast("Open a file first")
        val withCounts = cats.map { c -> c to st.suggestions.count { it.category == c } }.filter { it.second > 0 }
        if (withCounts.isEmpty()) return toast("No patchable suggestions found.")
        MaterialAlertDialogBuilder(this).setTitle("Patch all in a category")
            .setItems(withCounts.map { "${it.first} • ${it.second}" }.toTypedArray()) { _, i ->
                val (cat, n) = withCounts[i]
                val list = st.suggestions.filter { it.category == cat }
                val preview = list.take(30).joinToString("\n") { "${it.cls}.${it.method}  →  ${it.patch()}" } +
                    if (list.size > 30) "\n… and ${list.size - 30} more" else ""
                MaterialAlertDialogBuilder(this).setTitle("Patch all $n in $cat?")
                    .setMessage("Every one of these will be patched:\n\n$preview\n\nIf the game misbehaves, Start → Undo all reverts everything.")
                    .setPositiveButton("Patch all ($n)") { _, _ -> applyAllInCategory(list) }
                    .setNegativeButton("Cancel", null).show()
            }.setNegativeButton("Cancel", null).show()
    }
    private fun applyAllInCategory(list: List<Suggestion>) {
        val p = st.patcher ?: return toast("Open a file first")
        val auto = autoSwitch.isChecked
        bg {
            var applied = 0; var skipped = 0
            for (s in list) {
                val off = toFileOffset(s.rva, true)
                val data = try { Asm.assemble(s.patch(), is64()) } catch (_: Exception) { skipped++; continue }
                if (off == null || off < 0 || off + data.size > p.size()) { skipped++; continue }
                applyOne(p, off, data, auto, s.cls + "." + s.method)
                markPatched(s)
                recordRecent(s.cls + "." + s.method, "%X".format(s.rva), s.kind, s.value)
                applied++
            }
            log("Patch all: $applied applied, $skipped skipped")
            setStatus("$applied patch(es) applied, $skipped skipped")
            ui { renderSuggestions(); refreshRecent(); toast("Patched $applied, skipped $skipped") }
        }
    }
    private fun sendToBatch() {
        if (st.suggestions.isEmpty()) return toast("Nothing yet. Run Analyse first.")
        // Exactly what the current search / Group / Category / Filter show: nothing more, nothing duplicated.
        val list = filteredSuggestions()
        if (list.isEmpty()) return toast("No matches. Change the filters.")
        fun add() {
            val sb = StringBuilder()
            for ((cat, items) in list.groupBy { it.category }) {
                sb.append("# --- ").append(cat).append(" (").append(items.size).append(", review every line) ---\n")
                for (s in items) {
                    sb.append("# ").append(s.cls).append('.').append(s.method).append(s.params).append("  returns ").append(s.ret).append('\n')
                    sb.append(s.batchLine()).append('\n')
                }
            }
            val old = batchField.text
            batchField.text = old + (if (old.isEmpty()) "" else "\n") + sb
            goPatch(2); toast("Added ${list.size} patch(es). Delete lines you do not want and tap Check first.")
        }
        if (list.size > 100) MaterialAlertDialogBuilder(this).setTitle("Add ${list.size} patches?")
            .setMessage("That is a lot. Narrow it with the search box or Category first, or add them all and delete lines you don't want.")
            .setPositiveButton("Add all") { _, _ -> add() }.setNegativeButton("Cancel", null).show()
        else add()
    }
    private fun exportJson() {
        if (st.dump == null) return toast("Run Analyse first")
        createDoc(REQ_SAVE_JSON, "application/json", st.srcName.removeSuffix(".so").removeSuffix(".apk") + "_dump.json")
    }
    private fun exportSuggestions() {
        if (st.dump == null || st.suggestions.isEmpty()) return toast("No suggestions to export yet")
        createDoc(REQ_SAVE_SUGG, "application/json", st.srcName.removeSuffix(".so").removeSuffix(".apk") + "_suggestions.json")
    }

    // ---------- PATCH TAB ----------
    private fun patchPage(): ScrollView {
        // Type chips: separate gradient/outline chips, same as Find categories (no toggle group)
        val typeRow = singleChipRow(types, typeButtons, curType, { selectType(it) }, 12, scroll = true)
        valueField = Field("Value, e.g. 10000", 1, true,
            "💡 What should the function return? For gems = 999999, for bool = true / false, for price = 0.")
        returnResult = resultText()
        val value = section(
            card(
                title("🟢  Make the function return a value"),
                subtitle("Easiest patch. The function stops running its old code and just returns your value. Best for getters: GetGems, IsPremium, GetHealth."),
                hint("① Pick the return type (Find shows it).  ② Type the value.  ③ Tap Patch function."),
                typeRow, valueField.asView(),
                row(btn("Preview", 2) { previewValue() }, btn("Patch function", 0) { doReturnValue() }).top(12),
                row(btn("Save preset", 2) { saveCurrentAsPreset() }, btn("Apply preset", 2) { applyPresetDialog() }).top(4),
                row(btn("Export", 2) { exportPresetDialog() }, btn("Import", 2) { pickText(REQ_IMPORT_PRESET) }).top(4)),
            card(title("📋  Result"), subtitle("If it says “runs past end”, your address is wrong."), returnResult)
        )
        bytesField = Field("New bytes: hex or assembly", 3, true,
            "Two ways: HEX like 1F 20 03 D5  OR  assembly like mov w0, #1; ret. Tap Presets if you're not sure.")
        lenField = Field("Bytes to read", 1, true, "How many bytes to show when you tap Read. 64 is enough to see the start of a function.")
        if (lenField.text.isBlank()) lenField.text = "64"
        patchResult = resultText()
        val bytes = section(
            card(
                title("🟠  Write bytes"),
                subtitle("For when you know exactly what bytes / assembly you want. Advanced — use Value tab if you're unsure."),
                bytesField.asView(),
                row(btn("Presets", 2) { showPresets() }, btn("Preview", 2) { previewBytes() }, btn("Apply", 0) { doPatch() })),
            card(title("👀  Read bytes"), subtitle("See what's really at the address before you change it."), lenField.asView(), btn("Read at address", 1) { doRead() }.top(8)),
            card(title("📋  Result"), patchResult)
        )
        batchField = Field("Patch list", 9, true,
            "One patch per line. # = comment (ignored).")
        // The list box scrolls on its own (fixed ~10 lines tall) so you don't have to scroll the whole page.
        batchField.edit.apply {
            maxLines = 10; isVerticalScrollBarEnabled = true; scrollBarStyle = View.SCROLLBARS_INSIDE_INSET
            setOnTouchListener { v, ev ->
                if (v.canScrollVertically(1) || v.canScrollVertically(-1)) v.parent.requestDisallowInterceptTouchEvent(true)
                if (ev.action == android.view.MotionEvent.ACTION_UP || ev.action == android.view.MotionEvent.ACTION_CANCEL) v.parent.requestDisallowInterceptTouchEvent(false)
                false
            }
        }
        dryCheck = sw("Dry run", false) // not shown any more: the Check and Apply list buttons decide; kept so saved state still restores
        batchResult = resultText()
        val list = section(
            card(
                title("🔵  Patch list"),
                subtitle("Patch many functions at once. Perfect for applying everything you picked in Find."),
                hint("Format — one per line, numbers in HEX:\n1A2B3C: mov w0, #1; ret\n1A2B50: 1F 20 03 D5\n1A2B60: 00 00 80 52 => 20 00 80 52\n1A2B70: return long 10000\nfind FD 7B ?? A9 +4: nop\n# comment").apply { typeface = fontMono() },
                batchField.asView(),
                hint("Check first: it tests every line and changes nothing. If it says 0 errors, tap Apply list. Nothing is applied if any line fails.").top(4),
                row(btn("Check", 1) { runBatch(true) }, btn("Apply list", 0) { runBatch(false) }).top(8),
                row(btn("Clear", 2) { batchField.text = "" }, btn("Profiles…", 2) { showProfilesMenu() }).top(4),
                row(btn("Load .txt", 2) { pickText(REQ_LOAD_PATCHES) }, btn("Save .txt", 2) { saveText() }).top(4)),
            card(title("📋  Result"), batchResult)
        )
        patternField = Field("Bytes with ?? wildcards", 1, true,
            "🔍 Example: FD 7B ?? A9 ?? ?? 00 91  —  ?? means “any byte”.")
        searchResult = resultText()
        val search = section(
            card(
                title("🟣  Find a byte pattern"),
                subtitle("Find code by its bytes, not its address — survives game updates."),
                patternField.asView(), btn("Search", 2) { doFind() }.top(8),
                hint("Tap a match to use it as your target address.").top(6)),
            card(title("🎯  Matches"), searchResult)
        )
        // 8. Compare — last patch, old vs new, side by side.
        val compare = section(
            card(title("🔍  Compare last patch"),
                subtitle("See exactly what the last patch changed — old bytes vs new bytes."),
                row(btn("Compare last patch", 2) { compareLastPatch() }, btn("Verify last patch", 2) { verifyLastPatch() }).top(4),
                row(btn("Verify ALL patches", 2) { verifyAllPatches() }, btn("View all changes", 2) { showDiff() }).top(4))
        )
        sections = listOf(value, bytes, list, search, compare)
        // Segment chips: separate gradient/outline chips, same as Find categories (no toggle group)
        val segRowView = singleChipRow(listOf("Value", "Bytes", "List", "Search"), segButtons, curSeg, { selectSeg(it) }, 4)
        targetCard.layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = 0; bottomMargin = dp(12) }
        (segRowView.layoutParams as? LinearLayout.LayoutParams)?.bottomMargin = dp(12) // gap between the tab chips and the first card on every segment
        val pg = page(
            segRowView, targetCard, *sections.toTypedArray())
        selectSeg(curSeg); return pg
    }


    // ---------- SETTINGS (tab restored — Log stays removed) ----------
    private fun settingsPage(): ScrollView {
        fun themeBtn(text: String, mode: Int): MaterialButton = MaterialButton(this).apply {
            this.text = text; isAllCaps = false; typeface = fontBodyMedium(); textSize = 14.5f
            cornerRadius = dp(16); minimumHeight = dp(44)
            val active = prefs.getInt("night", AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM) == mode
            backgroundTintList = android.content.res.ColorStateList.valueOf(if (active) primaryFill() else 0x00000000.toInt())
            setTextColor(if (active) primaryText() else if (isNightNow()) 0xFFE8E8E8.toInt() else 0xFF1E1B4B.toInt())
            setPadding(dp(16), 0, dp(16), 0)
            setOnClickListener {
                prefs.edit().putInt("night", mode).apply()
                AppCompatDelegate.setDefaultNightMode(mode)
                recreate()
            }
        }
        val rva = sw("Use RVA by default", prefs.getBoolean("def_rva", true)).apply {
            setOnCheckedChangeListener { _, c ->
                prefs.edit().putBoolean("def_rva", c).apply()
                if (::rvaSwitch.isInitialized) rvaSwitch.isChecked = c
            }
        }
        return page(
            label("APPEARANCE", cPrimary()),
            card(title("Theme"), subtitle("How Il2Patch looks"),
                row(themeBtn("System", AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM),
                    themeBtn("Dark", AppCompatDelegate.MODE_NIGHT_YES),
                    themeBtn("Light", AppCompatDelegate.MODE_NIGHT_NO))),
            label("DEFAULTS", cPrimary()),
            card(title("Patch defaults"), subtitle("These are used when Find / Patch open."),
                rva),
            label("EFFECTS", cPrimary()),
            // Diamonds, Coins and Gems — ONE row: label left, toggle right, nothing stacked.
            // Switch has no text of its own (the label IS the text), so the whole row fits.
            card(LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                addView(title("Falling effects"), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { marginEnd = dp(8) })
                addView(sw("", prefs.getBoolean("gems", true)).apply {
                    setOnCheckedChangeListener { _, c ->
                        prefs.edit().putBoolean("gems", c).apply(); gemsEnabled = c
                        if (::gemsView.isInitialized) {
                            if (c) { gemsView.visibility = View.VISIBLE; gemsView.start() }
                            else { gemsView.stop(); gemsView.visibility = View.GONE }
                        }
                    }
                }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
            }),
            // Undo Changes — NOT under Defaults anymore. Stands alone as its own section.
            label("SAVING", cPrimary()),
            card(title("Saving"),
                autoSwitch,
                hint("ON = every patch is written immediately, OFF = patches wait in memory until you save. Only affects .so files — APKs change only when you tap Build patched APK.").top(4)),
            label("🧹  STORAGE", cPrimary()),
            card(title("Clear cache"), subtitle("Clears metadata + APK copies"),
                btn("Clear cache", 2) { clearCache() }),
            label("ABOUT", cPrimary()),
            card(title("Il2Patch  v" + appVersion()), subtitle("For offline games you own. Patch libil2cpp.so / APKs you own.\nBackups: newest 3 kept, in the app folder"),
                btn("GitHub: Moh00700/Il2Patch", 2) { openUrl("https://github.com/Moh00700/Il2Patch") }.top(8),
                btn("What's new", 2) { showChangelog(force = true) }.top(8),
                btn("Check for updates", 2) { checkForUpdate(silent = false) }.top(8),
                btn("Copy diagnostics", 2) { copyToClipboard("Il2Patch diagnostics", diagnosticsText()); toast("Diagnostics copied") }.top(8),
                btn("Open-source licences", 2) { showLicenses() }.top(8),
                hint("Checks GitHub Releases for a newer build.").top(4).also { updateStatusText = it })
        )
    }

    private fun showLicenses() {
        val text = try { resources.openRawResource(R.raw.third_party_licenses).bufferedReader().use { it.readText() } }
        catch (e: Exception) { "Could not load the licence text." }
        val body = TextView(this).apply {
            this.text = text; textSize = 11.5f; typeface = fontMono(); setTextColor(cOnSurface()); setTextIsSelectable(true)
            setPadding(dp(20), dp(12), dp(20), dp(12))
        }
        MaterialAlertDialogBuilder(this).setTitle("Open-source licences")
            .setView(ScrollView(this).apply { addView(body) }).setPositiveButton("Close", null).show()
    }

    // ---------- LOG (tab removed — log still kept in memory) ----------
    private fun clearCache() {
        bg {
            st.dump?.close(); st.dump = null; st.suggestions = emptyList(); st.dumpReport = ""; st.metaFile?.delete(); st.metaFile = null; st.metaName = ""
            clearMetaCopies()
            File(cacheDir, "update").deleteRecursively()
            prefs.edit().remove("last_meta_path").remove("last_meta_name").apply()
            File(cacheDir, "input.apk").delete(); File(cacheDir, "signed.apk").delete(); File(cacheDir, "input.bundle").delete(); for (n in listOf("probe.apk", "unsigned.apk", "bundle_in.apk", "bundle_out.apk")) File(cacheDir, n).delete(); st.bundleFile = null; st.bundleInner = null
            ui { metaText.text = "APK: found automatically. For a plain .so, pick global-metadata.dat."; sumText.text = summaryLine(); showTech(""); renderSuggestions(); refreshFilesInfo() }
            setStatus("Cache cleared."); toast("Cache cleared")
        }
    }
    override fun onPause() { if (::gemsView.isInitialized) gemsView.stop(); super.onPause() } // gems: stop when backgrounded — was animating (and burning battery) behind other apps
    override fun onResume() { super.onResume(); applySystemBars(); if (gemsEnabled && ::gemsView.isInitialized) { gemsView.visibility = View.VISIBLE; gemsView.start() } }
    override fun onDestroy() { if (::gemsView.isInitialized) gemsView.stop(); bgExec.shutdown(); super.onDestroy() } // executor threads are non-daemon — without shutdown the process would linger after exit
    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("tab", curPage); outState.putInt("seg", curSeg)
        outState.putString("off", offsetField.text); outState.putString("bytes", bytesField.text)
        outState.putString("len", lenField.text); outState.putString("value", valueField.text)
        outState.putString("batch", batchField.text); outState.putString("pattern", patternField.text)
        outState.putBoolean("rva", rvaSwitch.isChecked); outState.putBoolean("auto", autoSwitch.isChecked)
        outState.putBoolean("dry", dryCheck.isChecked)
        outState.putInt("type", curType)
        outState.putString("r1", patchResult.text.toString()); outState.putString("r2", returnResult.text.toString())
        outState.putString("r3", batchResult.text.toString()); outState.putString("r4", searchResult.text.toString())
    }
    private fun restore(b: Bundle?) {
        refreshFilesInfo()
        showTech(st.dumpReport); refreshHint(); if (b == null) return
        offsetField.text = b.getString("off") ?: ""; bytesField.text = b.getString("bytes") ?: ""
        lenField.text = b.getString("len") ?: "64"; valueField.text = b.getString("value") ?: ""
        batchField.text = b.getString("batch") ?: ""; patternField.text = b.getString("pattern") ?: ""
        rvaSwitch.isChecked = b.getBoolean("rva", true); autoSwitch.isChecked = b.getBoolean("auto", true)
        dryCheck.isChecked = b.getBoolean("dry", false)
        val ti = b.getInt("type", 0); if (ti in types.indices) selectType(ti)
        patchResult.text = b.getString("r1") ?: "Nothing yet."; returnResult.text = b.getString("r2") ?: "Nothing yet."
        batchResult.text = b.getString("r3") ?: "Nothing yet."; searchResult.text = b.getString("r4") ?: "Nothing yet."
        val si = b.getInt("seg", 0); if (si in 0..3) selectSeg(si)
        go(b.getInt("tab", 0).coerceIn(0, 3), false)
    }

    private fun pickFile(apk: Boolean = false) {
        apkPick = apk
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE); type = "*/*"
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }
        @Suppress("DEPRECATION") startActivityForResult(i, REQ_PICK)
    }
    private fun pickText(req: Int) {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT).apply { addCategory(Intent.CATEGORY_OPENABLE); type = "*/*" }
        @Suppress("DEPRECATION") startActivityForResult(i, req)
    }
    private fun createDoc(req: Int, mime: String, title: String) {
        val i = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE); type = mime; putExtra(Intent.EXTRA_TITLE, title)
        }
        @Suppress("DEPRECATION") startActivityForResult(i, req)
    }
    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION") super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        when (requestCode) {
            REQ_PICK -> {
                val pickedName = queryName(uri)
                if (apkPick && !isPackageName(pickedName)) return toast("That is not an APK or bundle. Use the libil2cpp.so row for loose files.")
                if (!apkPick && isPackageName(pickedName)) return toast("That is an APK. Use Import from APK at the top.")
                if (!apkPick && !pickedName.lowercase().endsWith(".so")) return toast("Pick a .so file (libil2cpp.so).")
                // Persist only what the provider really granted. Asking for READ|WRITE when only READ was
                // granted throws, and the old silent catch meant NOTHING was persisted ("Continue with last game" then broke).
                val rw = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                val granted = (data?.flags ?: 0) and rw
                try { contentResolver.takePersistableUriPermission(uri, if (granted != 0) granted else Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                catch (_: Exception) { try { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: Exception) {} }
                loadSource(uri)
            }
            REQ_SAVE_COPY -> bg {
                (contentResolver.openOutputStream(uri, "wt") ?: return@bg toast("Could not open that location")).use { o -> FileInputStream(work).use { i -> copyStream(i, o, "Saving") } }
                setStatus("Copy saved."); toast("Copy saved")
            }
            REQ_BUILD_APK -> {
                val inApk = st.apkFile; val entry = st.apkEntry; if (inApk == null || entry == null) return
                PatchService.start(this, PatchService.JOB_BUILD_APK, "Building patched APK...")
                bg {
                    try {
                        val signed = File(cacheDir, "signed.apk")
                        val bundle = st.bundleFile; val inner = st.bundleInner
                        if (bundle != null && inner != null) ApkTools.buildSignedBundle(this, bundle, inner, entry, work, signed) { setStatus(it) }
                        else ApkTools.buildSignedApk(this, inApk, entry, work, signed) { setStatus(it) }
                        (contentResolver.openOutputStream(uri, "wt") ?: return@bg toast("Could not open that location")).use { o -> FileInputStream(signed).use { i -> copyStream(i, o, "Writing APK") } }
                        signed.delete(); ui { showBuiltDialog(uri, st.bundleFile != null) }; setStatus("Patched APK saved."); log(if (st.bundleFile != null) "Patched bundle written. Uninstall the original app, then install it with a split-APK installer (e.g. SAI)." else "Patched APK written. Uninstall the original app, then install this one."); toast("Patched APK saved. Uninstall the original first.")
                    } finally { PatchService.stop(this) }
                }
            }
            REQ_LOAD_PATCHES -> bg {
                val t = (contentResolver.openInputStream(uri) ?: return@bg toast("Could not open that file")).bufferedReader().use { it.readText() }
                ui { batchField.text = t }; log("Loaded patch list (${t.lines().size} lines)")
            }
            REQ_SAVE_PATCHES -> { val t = batchField.text; bg { (contentResolver.openOutputStream(uri, "wt") ?: return@bg toast("Could not open that location")).use { it.write(t.toByteArray()) }; toast("Patch list saved") } }
            REQ_PICK_META -> bg {
                val name = queryName(uri)
                if (isPackageName(name)) return@bg toast("That is an APK. Use Import from APK at the top.")
                if (!name.lowercase().endsWith(".dat")) return@bg toast("Pick a .dat file (global-metadata.dat).")
                st.dump?.close(); st.dump = null
                val old = st.metaFile; val f = File(metaDir(), "meta_" + System.currentTimeMillis() + ".dat")
                (contentResolver.openInputStream(uri) ?: return@bg toast("Could not open that file")).use { i -> FileOutputStream(f).use { o -> copyStream(i, o, "Loading metadata") } }
                // FIX: picking an APK/XAPK/ZIP here used to fail the magic check, because an
                // APK is a ZIP (starts with PK), not raw global-metadata.dat (AF 1B B1 FA).
                // Now: if the picked file is not valid metadata, try extracting
                // global-metadata.dat from inside it before rejecting it.
                var metaFile = f; var displayName = name
                if (!isValidMetadata(f)) {
                    val extracted = try { extractMetaFromApk(f) } catch (_: Exception) { null }
                    if (extracted != null && isValidMetadata(extracted)) {
                        f.delete(); metaFile = extracted; displayName = "global-metadata.dat (from $name)"
                    } else {
                        extracted?.delete(); f.delete()
                        ui { toast("No global-metadata.dat found — pick the real file, or an APK/XAPK containing it") }; return@bg
                    }
                }
                if (old != null && old != metaFile) old.delete()
                st.metaFile = metaFile; st.metaName = displayName
                prefs.edit().putString("last_meta_path", metaFile.absolutePath).putString("last_meta_name", displayName).apply()
                ui { metaText.text = "Metadata: $displayName (${metaFile.length()} bytes)"; refreshFilesInfo() }; setStatus("Metadata loaded: $displayName"); log("Metadata loaded: $displayName")
            }
            REQ_SAVE_SUGG -> {
                val an = st.dump ?: return; val sg = st.suggestions
                bg {
                    setStatus("Writing JSON...")
                    val os1 = contentResolver.openOutputStream(uri, "wt") ?: return@bg toast("Could not open that location")
                    BufferedWriter(OutputStreamWriter(os1, Charsets.UTF_8), 1 shl 16).use { an.writeSuggestionsJson(it, sg) }
                    setStatus("Suggestions saved."); toast("Suggestions JSON saved")
                }
            }
            REQ_EXPORT_PROFILE -> {
                val name = pendingProfileExport ?: return
                bg {
                    val os = contentResolver.openOutputStream(uri, "wt") ?: return@bg toast("Could not open that location")
                    val j = JSONObject().put("name", name).put("patches", prefs.getString("profile::$name", "") ?: "").put("app", "Il2Patch").toString(2)
                    os.use { it.write(j.toByteArray(Charsets.UTF_8)) }
                    toast("Profile exported: $name")
                }
            }
            REQ_IMPORT_PROFILE -> bg {
                val text = (contentResolver.openInputStream(uri) ?: return@bg toast("Could not open that file")).bufferedReader().use { it.readText() }
                ui { importProfileJson(text) }
            }
            REQ_EXPORT_SMART -> {
                val j = pendingSmartExport ?: return
                bg { (contentResolver.openOutputStream(uri, "wt") ?: return@bg toast("Could not open that location")).use { it.write(j.toString(2).toByteArray(Charsets.UTF_8)) }; toast("Profile exported") }
            }
            REQ_IMPORT_SMART -> bg {
                val text = (contentResolver.openInputStream(uri) ?: return@bg toast("Could not open that file")).bufferedReader().use { it.readText() }
                try {
                    val j = JSONObject(text); val name = j.getString("name")
                    if (name.isBlank() || j.getJSONArray("entries").length() == 0) return@bg toast("That file is not a smart profile")
                    entriesOf(j) // validates every entry
                    val l = smartProfiles(); l.removeAll { it.optString("name") == name }; l.add(j); saveSmartProfiles(l)
                    toast("Imported smart profile: $name")
                } catch (e: Exception) { toast("Not a smart profile file: ${e.message}") }
            }
            REQ_EXPORT_PRESET -> {
                val j = pendingPresetExport ?: return
                bg { (contentResolver.openOutputStream(uri, "wt") ?: return@bg toast("Could not open that location")).use { it.write(j.toString(2).toByteArray(Charsets.UTF_8)) }; toast("Preset exported") }
            }
            REQ_IMPORT_PRESET -> bg {
                val text = (contentResolver.openInputStream(uri) ?: return@bg toast("Could not open that file")).bufferedReader().use { it.readText() }
                try { val j = JSONObject(text); val l = presetList(); l.removeAll { it.optString("name") == j.optString("name") }; l.add(j); savePresetList(l); ui { toast("Imported preset: ${j.optString("name")}") } }
                catch (e: Exception) { toast("Not a preset file: ${e.message}") }
            }
            REQ_SAVE_JSON -> {
                val an = st.dump ?: return; val sg = st.suggestions
                bg {
                    setStatus("Writing JSON...")
                    val os2 = contentResolver.openOutputStream(uri, "wt") ?: return@bg toast("Could not open that location")
                    BufferedWriter(OutputStreamWriter(os2, Charsets.UTF_8), 1 shl 16).use { an.writeJson(it, sg) }
                    setStatus("JSON saved."); toast("JSON saved.")
                }
            }
        }
    }
    private fun copyStream(input: InputStream, output: OutputStream, label: String) {
        val buf = ByteArray(1 shl 16); var total = 0L; var next = 8L shl 20
        while (true) {
            val n = input.read(buf); if (n < 0) break
            output.write(buf, 0, n); total += n
            if (total >= next) { next += 8L shl 20; setStatus("$label... ${total shr 20} MB") }
        }
    }
    private fun queryName(uri: Uri): String {
        var n = "file.bin"
        contentResolver.query(uri, null, null, null, null)?.use { c ->
            if (c.moveToFirst()) { val i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME); if (i >= 0) n = c.getString(i) ?: n }
        }
        return n
    }
    private fun loadSource(uri: Uri) {
        bg {
            st.dump?.close(); st.dump = null; st.suggestions = emptyList(); st.dumpReport = ""
            // New file: drop the previous game's undo history so it can't be written into this one.
            history.clear(); clearPatched(); lastPatch = null
            ui { showTech(""); sumText.text = summaryLine(); refreshHistory(); renderSuggestions(); refreshHint() }
            readOnlyWarned = false
            val name = queryName(uri); st.srcUri = uri; st.srcName = name; st.patcher = null
            prefs.edit().putString("last_uri", uri.toString()).putString("last_name", name).apply() // 12. remember last game
            val lname = name.lowercase()
            if (lname.endsWith(".apks") || lname.endsWith(".xapk") || lname.endsWith(".apkm")) {
                val bf = File(cacheDir, "input.bundle")
                (contentResolver.openInputStream(uri) ?: return@bg toast("Could not open that file")).use { i -> FileOutputStream(bf).use { o -> copyStream(i, o, "Copying bundle") } }
                autoPickFromBundle(bf)
            } else if (lname.endsWith(".apk")) {
                st.bundleFile = null; st.bundleInner = null
                val f = File(cacheDir, "input.apk")
                (contentResolver.openInputStream(uri) ?: return@bg toast("Could not open that file")).use { i -> FileOutputStream(f).use { o -> copyStream(i, o, "Copying APK") } }
                st.apkFile = f; st.apkEntry = null
                // No picker: libil2cpp.so is auto-picked from the APK (arm64 first),
                // and global-metadata.dat is pulled out in the same step. The old
                // "Pick the file to patch" dialog listed every .so in the APK
                // (Firebase, AppLovin, burst, ...) and made you hunt for the one
                // that matters. It only still appears if the APK has no libil2cpp.so.
                autoPickFromApk(f)
            } else {
                st.apkFile = null; st.apkEntry = null; st.bundleFile = null; st.bundleInner = null
                (contentResolver.openInputStream(uri) ?: return@bg toast("Could not open that file")).use { i -> FileOutputStream(work).use { o -> copyStream(i, o, "Loading") } }
                finishLoad(name, restoreMeta = false)
            }
        }
    }
    // Split bundle (.apks / .xapk / .apkm): libil2cpp.so usually sits in a config split
    // (e.g. split_config.arm64_v8a.apk) while global-metadata.dat sits in base.apk.
    // Find both, then continue as a normal APK load. Runs inside loadSource's bg{}.
    private fun autoPickFromBundle(bundle: File) {
        val inners = try { ApkTools.listInnerApks(bundle) } catch (e: Exception) { ui { toast("Could not read this bundle: ${e.message}") }; return }
        if (inners.isEmpty()) { ui { toast("No APK files found inside this bundle") }; return }
        val inApk = File(cacheDir, "input.apk"); val probe = File(cacheDir, "probe.apk")
        var libInner: String? = null; var metaFile: File? = null
        try {
            for (n in inners) {
                if (libInner != null && metaFile != null) break
                java.util.zip.ZipFile(bundle).use { z ->
                    val e = z.getEntry(n) ?: return@use
                    z.getInputStream(e).use { i -> FileOutputStream(probe).use { o -> copyStream(i, o, "Scanning ${n.substringAfterLast('/')}") } }
                }
                if (metaFile == null) {
                    val m = try { extractMetaFromApk(probe) } catch (_: Exception) { null }
                    if (m != null && isValidMetadata(m)) metaFile = m
                }
                if (libInner == null && ApkTools.listCandidates(probe).any { it.endsWith("libil2cpp.so") }) {
                    probe.copyTo(inApk, true); libInner = n
                }
            }
        } catch (e: Exception) { ui { toast("Could not scan this bundle: ${e.message}") }; return }
        finally { probe.delete() }
        if (libInner == null) { ui { toast("No libil2cpp.so found in this bundle") }; setStatus("No libil2cpp.so found."); return }
        st.bundleFile = bundle; st.bundleInner = libInner; st.apkFile = inApk; st.apkEntry = null
        if (metaFile != null) {
            val old = st.metaFile; if (old != null && old != metaFile) old.delete()
            st.metaFile = metaFile; st.metaName = "global-metadata.dat (from ${st.srcName})"
            prefs.edit().putString("last_meta_path", metaFile.absolutePath).putString("last_meta_name", st.metaName).apply()
        }
        autoPickFromApk(inApk)
    }
    // APK import, no picking: find libil2cpp.so, preferring arm64-v8a, extract it
    // to work, and pull global-metadata.dat out of the same APK — so one APK
    // pick loads BOTH files. Runs inside loadSource's bg{} — never on the UI thread.
    private fun autoPickFromApk(apk: File) {
        val names = ApkTools.listCandidates(apk)
        val abiRank = listOf("arm64-v8a", "armeabi-v7a", "x86_64", "x86")
        // lib/<abi>/libil2cpp.so — rank by ABI, arm64 first. Split APKs can carry
        // one libil2cpp.so per ABI; picking arm64 on an arm64 phone is always right.
        val lib = names.filter { it.endsWith("libil2cpp.so") }
            .minByOrNull { e -> abiRank.indexOf(e.split("/").getOrNull(1) ?: "").let { if (it < 0) 99 else it } }
            ?: names.firstOrNull { it.endsWith("libil2cpp.so") }
        if (lib == null) { ui { showEntryDialog(names) }; return } // no libil2cpp.so: let the user pick another .so
        try {
            java.util.zip.ZipFile(apk).use { z ->
                val e = z.getEntry(lib) ?: run { ui { showEntryDialog(names) }; return }
                z.getInputStream(e).use { i -> FileOutputStream(work).use { o -> copyStream(i, o, "Extracting libil2cpp.so") } }
            }
        } catch (e: Exception) { ui { toast("Could not read libil2cpp.so from this APK: ${e.message}") }; return }
        st.apkEntry = lib
        // Metadata from the same APK — no second pick. Replaces any older metadata
        // (it belongs to whatever game was loaded before, not this APK).
        try {
            val mf = extractMetaFromApk(apk)
            if (mf != null && isValidMetadata(mf)) {
                val old = st.metaFile; if (old != null && old != mf) old.delete()
                st.metaFile = mf; st.metaName = "global-metadata.dat (from ${st.srcName})"
                prefs.edit().putString("last_meta_path", mf.absolutePath).putString("last_meta_name", st.metaName).apply()
            }
        } catch (_: Exception) { /* metadata stays as-is — Analyse will ask for it */ }
        finishLoad("${st.srcName} > $lib (auto) + metadata")
    }
    private fun showEntryDialog(names: List<String>) {
        if (names.isEmpty()) { toast("No .so files found in this APK"); setStatus("No .so files found."); return }
        MaterialAlertDialogBuilder(this).setTitle("Pick the file to patch")
            .setItems(names.toTypedArray()) { _, i -> extractEntry(names[i]) }
            .setNegativeButton("Cancel", null).show()
    }
    private fun extractEntry(name: String) {
        val af = st.apkFile ?: return
        bg {
            java.util.zip.ZipFile(af).use { z ->
                val e = z.getEntry(name)
                z.getInputStream(e).use { i -> FileOutputStream(work).use { o -> copyStream(i, o, "Extracting") } }
            }
            st.apkEntry = name; finishLoad("${st.srcName} > $name")
        }
    }
    private fun finishLoad(label: String, restoreMeta: Boolean = true) {
        backupOriginal() // 1. pristine backup BEFORE any patch can touch the file
        val p = Patcher(work); st.patcher = p
        val e = ElfInfo.parse(work); st.elf = e
        val desc = if (e == null) "Not an ELF file (raw hex editing only)" else "ELF ${e.archName()}, ${e.segments.size} loadable segments"
        if (restoreMeta) restoreLastMetadata() // loose .so from a folder: metadata only if YOU import it
        ui { patchResult.text = "Nothing yet."; refreshHint(); refreshFilesInfo(); if (::metaText.isInitialized && st.metaName.isNotEmpty()) metaText.text = "Metadata: ${st.metaName}" }
        setStatus("Ready: $label"); log("Loaded $label")
    }

    private fun is64() = st.elf?.machine != 0x28
    private fun parseHexLong(s: String): Long? = s.trim().removePrefix("0x").removePrefix("0X").toLongOrNull(16)
    private fun toFileOffset(v: Long, rva: Boolean): Long? {
        val e = st.elf; return if (rva && e != null) e.toFile(v) else v
    }
    private fun resolveBytes(text: String): ByteArray = Hex.parse(text) ?: Asm.assemble(text, is64())
    // Can we write to the picked original? (Some providers only grant read access.)
    private var readOnlyWarned = false
    private fun isWritable(uri: Uri): Boolean =
        checkCallingOrSelfUriPermission(uri, Intent.FLAG_GRANT_WRITE_URI_PERMISSION) == PackageManager.PERMISSION_GRANTED ||
            contentResolver.persistedUriPermissions.any { it.uri == uri && it.isWritePermission }
    private fun writeThrough(off: Long, data: ByteArray) {
        val uri = st.srcUri ?: return; if (st.apkFile != null) return
        val pfd = contentResolver.openFileDescriptor(uri, "rw") ?: throw IllegalStateException("cannot open original for writing")
        ParcelFileDescriptor.AutoCloseOutputStream(pfd).use { os ->
            val ch = os.channel; ch.position(off); ch.write(ByteBuffer.wrap(data)); ch.force(true)
        }
    }
    private fun sha256(f: File): String = FileInputStream(f).use { sha256(it) }
    private fun sha256(i: InputStream): String {
        val d = java.security.MessageDigest.getInstance("SHA-256")
        val b = ByteArray(8192); while (true) { val n = i.read(b); if (n < 0) break; d.update(b, 0, n) }
        return d.digest().joinToString("") { "%02x".format(it) }
    }
    private fun applyOne(p: Patcher, off: Long, data: ByteArray, auto: Boolean, label: String = "Patch"): ByteArray {
        val old = p.read(off, data.size)
        if (old.contentEquals(data)) { toast("Already applied: $label"); return old }
        val src = st.srcUri
        val through = auto && (src == null || st.apkFile != null || isWritable(src))
        if (auto && !through && !readOnlyWarned) { readOnlyWarned = true; toast("The original is read-only, so changes stay in the app copy. Use Save copy, or re-import the file to grant write access.") }
        p.write(off, data); p.journal.add(Patcher.Rec(off, old, data, through))
        if (through) writeThrough(off, data)
        recordHistory(HistEntry(off, old, data, label)) // 3. history + 8. last patch for Compare
        return old
    }
    private fun selectedType(): String = types[curType.coerceIn(types.indices)]
    private fun showPresets() {
        MaterialAlertDialogBuilder(this).setTitle("Presets")
            .setItems(presets.map { it.first }.toTypedArray()) { _, i -> bytesField.text = presets[i].second }
            .setNegativeButton("Close", null).show()
    }
    // Phase 2: structured preset name + RVA + type + value, prefs JSON, exportable.
    private fun presetList(): MutableList<JSONObject> =
        try { val a = org.json.JSONArray(prefs.getString("presets_v2", "[]") ?: "[]"); MutableList(a.length()) { a.getJSONObject(it) } }
        catch (_: Exception) { mutableListOf() }
    private fun savePresetList(l: List<JSONObject>) { prefs.edit().putString("presets_v2", org.json.JSONArray(l).toString()).apply() }
    private fun saveCurrentAsPreset() {
        val input = EditText(this).apply { hint = "Preset name, e.g. Infinite Gems" }
        MaterialAlertDialogBuilder(this).setTitle("Save current patch as preset").setView(input)
            .setPositiveButton("Save") { _, _ ->
                val name = input.text.toString().trim(); if (name.isEmpty()) return@setPositiveButton toast("Type a name first")
                if (offsetField.text.isBlank() || valueField.text.isBlank()) return@setPositiveButton toast("Fill Address + Value first (Value tab)")
                val j = JSONObject().put("name", name).put("rva", offsetField.text.trim()).put("type", selectedType()).put("value", valueField.text.trim())
                val l = presetList(); l.removeAll { it.optString("name") == name }; l.add(j); savePresetList(l)
                toast("Preset saved: $name")
            }.setNegativeButton("Cancel", null).show()
    }
    private fun applyPresetDialog() {
        val l = presetList(); if (l.isEmpty()) return toast("No presets yet — fill Address + Value, then Save as preset")
        MaterialAlertDialogBuilder(this).setTitle("Apply preset — 1 tap")
            .setItems(l.map { "${it.optString("name")}  •  ${it.optString("rva")} → ${it.optString("value")}" }.toTypedArray()) { _, i ->
                val j = l[i]; offsetField.text = j.optString("rva"); rvaSwitch.isChecked = true
                val ti = types.indexOf(j.optString("type")); if (ti >= 0) selectType(ti); valueField.text = j.optString("value"); goPatch(0)
                toast("Preset loaded: ${j.optString("name")} — tap Patch function")
            }.setNeutralButton("Delete…") { _, _ ->
                MaterialAlertDialogBuilder(this).setTitle("Delete a preset")
                    .setItems(l.map { it.optString("name") }.toTypedArray()) { _, k -> val nl = presetList(); nl.removeAt(k); savePresetList(nl); toast("Deleted preset") }
                    .setNegativeButton("Cancel", null).show()
            }.setNegativeButton("Cancel", null).show()
    }
    private var pendingPresetExport: JSONObject? = null
    private fun exportPresetDialog() {
        val l = presetList(); if (l.isEmpty()) return toast("No presets to export")
        MaterialAlertDialogBuilder(this).setTitle("Export preset as .json")
            .setItems(l.map { it.optString("name") }.toTypedArray()) { _, i ->
                pendingPresetExport = l[i]
                createDoc(REQ_EXPORT_PRESET, "application/json", l[i].optString("name").replace(Regex("[^A-Za-z0-9._-]"), "_") + "_preset.json")
            }.setNegativeButton("Cancel", null).show()
    }
    private fun doRead() {
        val p = st.patcher ?: return toast("Open a file first")
        val v = parseHexLong(offsetField.text) ?: return toast("Offset must be hex")
        val off = toFileOffset(v, rvaSwitch.isChecked) ?: return toast("Address is not inside the file")
        val len = (lenField.text.toIntOrNull() ?: 64).coerceIn(1, 4096)
        bg { val b = p.read(off, len); show(patchResult, "file offset 0x%X\n%s".format(off, Hex.dump(b, off))) }
    }
    private fun doPatch() {
        val p = st.patcher ?: return toast("Open a file first")
        val v = parseHexLong(offsetField.text) ?: return toast("Offset must be hex")
        val off = toFileOffset(v, rvaSwitch.isChecked) ?: return toast("Address is not inside the file")
        val data = try { resolveBytes(bytesField.text) } catch (e: Exception) { return toast("Bytes: ${e.message}") }
        if (off < 0 || off + data.size > p.size()) return toast("Patch runs past the end of the file")
        val auto = autoSwitch.isChecked
        bg {
            val old = applyOne(p, off, data, auto, "Bytes @ 0x%X".format(off))
            recordRecent("Bytes @ 0x%X".format(off), "%X".format(v), "bytes", bytesField.text)
            show(patchResult, "Patched file offset 0x%X\nold: %s\nnew: %s".format(off, Hex.fmt(old), Hex.fmt(data)))
            log("0x%X  %s -> %s".format(off, Hex.fmt(old), Hex.fmt(data))); setStatus("${p.journal.size} change(s) this session")
        }
    }
    private fun doReturnValue() {
        val p = st.patcher ?: return toast("Open a file first")
        val v = parseHexLong(offsetField.text) ?: return toast("Offset must be hex")
        val off = toFileOffset(v, rvaSwitch.isChecked) ?: return toast("Address is not inside the file")
        val type = selectedType(); val valueTxt = valueField.text.trim()
        val data = try { Asm.returnValue(type, valueTxt, is64()) } catch (e: Exception) { return toast("Value: ${e.message}") }
        if (off < 0 || off + data.size > p.size()) return toast("Patch runs past the end of the file")
        val auto = autoSwitch.isChecked
        bg {
            val old = applyOne(p, off, data, auto, "Return $type $valueTxt")
            recordRecent("Return $type $valueTxt", "%X".format(v), type, valueTxt)
            val msg = "Function now returns " + type + " " + valueTxt + "\n" + data.size + " bytes written at file offset 0x%X\nold: %s\nnew: %s"
            show(returnResult, msg.format(off, Hex.fmt(old), Hex.fmt(data)))
            log("0x%X  return %s %s".format(off, type, valueTxt)); setStatus("${p.journal.size} change(s) this session")
        }
    }
    // ---------- SMART PROFILES: patches remembered by class + method name, not address ----------
    // The old profiles above store raw addresses and break on a game update. These store the
    // function names, so after an update Analyse once, then "Apply profile" patches the same
    // functions at their new addresses. Functions that no longer exist are listed, never guessed.
    private fun smartProfiles(): MutableList<JSONObject> =
        try { val a = org.json.JSONArray(prefs.getString("smart_profiles", "[]") ?: "[]"); MutableList(a.length()) { a.getJSONObject(it) } }
        catch (_: Exception) { mutableListOf() }
    private fun saveSmartProfiles(l: List<JSONObject>) { prefs.edit().putString("smart_profiles", org.json.JSONArray(l).toString()).apply() }
    private fun entriesOf(j: JSONObject): List<ProfileEntry> {
        val a = j.getJSONArray("entries")
        return List(a.length()) { val o = a.getJSONObject(it)
            ProfileEntry(o.getString("cls"), o.getString("method"), o.optString("params"), o.optString("ret"), o.getString("kind"), o.getString("value")) }
    }
    private fun saveSmartProfile() {
        val list = appliedSugs.values.toList()
        if (list.isEmpty()) return toast("Patch some suggestions first. A profile remembers what you patched in Find.")
        val labels = list.map { "${it.cls}.${it.method} → ${it.patch()}" }.toTypedArray()
        val checked = BooleanArray(list.size) { true }
        val input = EditText(this).apply { hint = "Profile name, e.g. Gems + no ads"; setPadding(dp(20), dp(8), dp(20), dp(8)) }
        MaterialAlertDialogBuilder(this).setTitle("Save smart profile").setView(input)
            .setMultiChoiceItems(labels, checked) { _, i, c -> checked[i] = c }
            .setPositiveButton("Save") { _, _ ->
                val name = input.text.toString().trim()
                if (name.isEmpty()) return@setPositiveButton toast("Type a name first")
                val chosen = list.filterIndexed { i, _ -> checked[i] }
                if (chosen.isEmpty()) return@setPositiveButton toast("Tick at least one patch")
                val arr = org.json.JSONArray()
                for (s in chosen) arr.put(JSONObject().put("cls", s.cls).put("method", s.method).put("params", s.params).put("ret", s.ret).put("kind", s.kind).put("value", s.value))
                val j = JSONObject().put("name", name).put("app", "Il2Patch").put("game", st.srcName).put("saved", System.currentTimeMillis()).put("entries", arr)
                val l = smartProfiles(); l.removeAll { it.optString("name") == name }; l.add(j); saveSmartProfiles(l)
                toast("Saved \"$name\" with ${chosen.size} patch(es)")
            }.setNegativeButton("Cancel", null).show()
    }
    private fun applySmartProfile() {
        val l = smartProfiles(); if (l.isEmpty()) return toast("No smart profiles yet")
        if (st.dump == null || st.suggestions.isEmpty()) return toast("Run Analyse first, then apply a profile")
        if (st.patcher == null) return toast("Open a file first")
        MaterialAlertDialogBuilder(this).setTitle("Apply smart profile")
            .setItems(l.map { it.optString("name") + "  •  " + it.getJSONArray("entries").length() }.toTypedArray()) { _, i ->
                val j = l[i]; val r = SmartProfile.resolve(entriesOf(j), st.suggestions)
                if (r.matched.isEmpty()) {
                    MaterialAlertDialogBuilder(this).setTitle("Nothing matched")
                        .setMessage("None of the ${r.missing.size} functions in this profile exist in the loaded game. Is it the same game?").setPositiveButton("OK", null).show()
                    return@setItems
                }
                val msg = StringBuilder("Will patch ${r.matched.size}:\n")
                r.matched.take(30).forEach { (e, s) -> msg.append("\n${s.cls}.${s.method} → ${e.kind.ifEmpty { "ret" }} ${e.value}") }
                if (r.matched.size > 30) msg.append("\n… and ${r.matched.size - 30} more")
                if (r.missing.isNotEmpty()) { msg.append("\n\nNot found, skipped (${r.missing.size}):"); r.missing.take(15).forEach { msg.append("\n${it.cls}.${it.method}") } }
                MaterialAlertDialogBuilder(this).setTitle("Apply \"${j.optString("name")}\"?").setMessage(msg.toString())
                    .setPositiveButton("Patch ${r.matched.size}") { _, _ -> applyAllInCategory(r.matched.map { (e, s) -> SmartProfile.withSavedValue(e, s) }) }
                    .setNegativeButton("Cancel", null).show()
            }.setNeutralButton("Delete…") { _, _ ->
                MaterialAlertDialogBuilder(this).setTitle("Delete a smart profile")
                    .setItems(l.map { it.optString("name") }.toTypedArray()) { _, k -> val nl = smartProfiles(); nl.removeAt(k); saveSmartProfiles(nl); toast("Deleted profile") }
                    .setNegativeButton("Cancel", null).show()
            }.setNegativeButton("Cancel", null).show()
    }
    private var pendingSmartExport: JSONObject? = null
    private fun exportSmartProfile() {
        val l = smartProfiles(); if (l.isEmpty()) return toast("No smart profiles to export")
        MaterialAlertDialogBuilder(this).setTitle("Export smart profile as .json")
            .setItems(l.map { it.optString("name") }.toTypedArray()) { _, i ->
                pendingSmartExport = l[i]
                createDoc(REQ_EXPORT_SMART, "application/json", l[i].optString("name").replace(Regex("[^A-Za-z0-9._-]"), "_") + "_smart_profile.json")
            }.setNegativeButton("Cancel", null).show()
    }
    // One menu instead of four profile buttons: named profiles inside the app, or as .json files.
    private fun showProfilesMenu() {
        val items = arrayOf("Save this list as a profile", "Load a profile", "Export a profile as a file", "Import a profile from a file")
        MaterialAlertDialogBuilder(this).setTitle("Profiles").setItems(items) { _, i ->
            when (i) {
                0 -> saveProfile()
                1 -> loadProfile()
                2 -> exportProfile()
                else -> pickText(REQ_IMPORT_PROFILE)
            }
        }.setNegativeButton("Close", null).show()
    }
    private fun runBatch(dry: Boolean) {
        val p = st.patcher ?: return toast("Open a file first")
        val text = batchField.text; val rva = rvaSwitch.isChecked
        val auto = autoSwitch.isChecked; val is64 = is64()
        bg {
            val out = ArrayList<String>(); var failed = 0
            val (ops, errs) = Batch.parse(text, is64)
            for (e in errs) { failed++; out.add("ERR $e") }
            val planned = ArrayList<Pair<Batch.Op, Long>>()
            for (op in ops) {
                try {
                    val base: Long
                    if (op.pattern != null) {
                        val m = p.find(op.pattern, 2)
                        if (m.isEmpty()) throw IllegalStateException("pattern not found")
                        if (m.size > 1) throw IllegalStateException("pattern matches more than once, make it longer")
                        base = m[0]
                    } else {
                        val v = op.offset!!
                        base = toFileOffset(v, rva) ?: throw IllegalStateException("address 0x%X is not in a file-backed segment".format(v))
                    }
                    val off = base + op.delta
                    if (off < 0 || off + op.new.size > p.size()) throw IllegalStateException("outside the file")
                    val cur = p.read(off, op.new.size)
                    if (op.old != null && !cur.contentEquals(op.old)) throw IllegalStateException("old bytes differ (found ${Hex.fmt(cur)})")
                    if (cur.contentEquals(op.new)) { out.add("line ${op.line}: already applied at 0x%X".format(off)); continue }
                    planned.add(Pair(op, off))
                    out.add("line ${op.line}: ${if (dry) "would patch" else "patch"} 0x%X  %s -> %s".format(off, Hex.fmt(cur), Hex.fmt(op.new)))
                } catch (e: Exception) { failed++; out.add("ERR line ${op.line}: ${e.message}") }
            }
            if (failed > 0) out.add("Nothing applied: $failed error(s).")
            else if (dry) out.add("Check OK: ${planned.size} patch(es) would be applied. Tap Apply list to apply them.")
            else { for ((op, off) in planned) applyOne(p, off, op.new, auto, "Batch line ${op.line}"); out.add("Applied ${planned.size} patch(es)."); setStatus("${p.journal.size} change(s) this session") }
            show(batchResult, out.joinToString("\n")); log("Batch: ${out.last()}"); if (!dry) showPatchedWithUndo(planned.size)
        }
    }
    private fun doFind() {
        val p = st.patcher ?: return toast("Open a file first")
        val pat = BytePattern.parse(patternField.text) ?: return toast("Bad pattern")
        setStatus("Searching...")
        bg {
            val hits = p.find(pat, 200); val e = st.elf
            val labels = hits.map {
                val v = e?.toVaddr(it)
                if (v != null) "file 0x%X   RVA 0x%X".format(it, v) else "file 0x%X".format(it)
            }
            setStatus("${hits.size} match(es)${if (hits.size >= 200) " (first 200)" else ""}")
            ui {
                if (hits.isEmpty()) searchResult.text = "No matches."
                else {
                    searchResult.text = labels.joinToString("\n")
                    MaterialAlertDialogBuilder(this).setTitle("${hits.size} match(es), tap to use")
                        .setItems(labels.toTypedArray()) { _, i ->
                            val f = hits[i]; val v = e?.toVaddr(f)
                            val use = if (rvaSwitch.isChecked && v != null) v else f
                            offsetField.text = "%X".format(use); goPatch(0)
                        }.setNegativeButton("Close", null).show()
                }
            }
        }
    }
    private fun undo(all: Boolean) {
        val p = st.patcher ?: return toast("Open a file first")
        bg {
            var n = if (all) p.journal.size else minOf(1, p.journal.size)
            if (n == 0) { toast("Nothing to undo"); return@bg }
            val total = n
            while (n > 0) { val r = p.journal.removeAt(p.journal.size - 1); p.write(r.off, r.old); if (r.through) writeThrough(r.off, r.old); n-- }
            if (all) history.clear() else if (history.isNotEmpty()) history.removeAt(history.size - 1)
            ui { refreshHistory() }
            log("Undid $total change(s)"); setStatus("${p.journal.size} change(s) this session")
        }
    }
    private fun saveCopy() {
        if (st.patcher == null) return toast("Open a file first")
        val entry = st.apkEntry; val name = if (entry != null) entry.substringAfterLast('/') else st.srcName
        createDoc(REQ_SAVE_COPY, "application/octet-stream", name)
    }
    private fun buildApk() {
        if (st.patcher == null || st.apkFile == null || st.apkEntry == null) return toast("Open an .apk and pick a file inside it first")
        val bundleExt = listOf(".apks", ".xapk", ".apkm").firstOrNull { st.srcName.lowercase().endsWith(it) }
        if (st.bundleFile != null && bundleExt != null) createDoc(REQ_BUILD_APK, "application/octet-stream", st.srcName.dropLast(bundleExt.length) + "_patched" + bundleExt)
        else createDoc(REQ_BUILD_APK, "application/vnd.android.package-archive", st.srcName.removeSuffix(".apk") + "_patched.apk")
    }
    // After Build patched APK: offer Install (single APK) and Share straight away.
    private fun showBuiltDialog(uri: Uri, isBundle: Boolean) {
        val b = MaterialAlertDialogBuilder(this).setTitle(if (isBundle) "Patched bundle saved" else "Patched APK saved")
            .setMessage(if (isBundle) "Install it with a split-APK installer such as SAI. Uninstall the original game first (the signature differs)."
                        else "Uninstall the original game first (the signature differs), then tap Install.")
            .setNegativeButton("Done", null)
            .setNeutralButton("Share") { _, _ ->
                try {
                    startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("application/octet-stream").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Share patched file"))
                } catch (e: Exception) { toast("Could not share: ${e.message}") }
            }
        if (!isBundle) b.setPositiveButton("Install") { _, _ ->
            try {
                startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
            } catch (e: Exception) { toast("Could not start the installer — open the saved file from your Files app") }
        }
        b.show()
    }
    private fun saveText() { createDoc(REQ_SAVE_PATCHES, "text/plain", "patches.txt") }
}
