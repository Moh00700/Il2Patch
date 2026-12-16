package app.il2patch

import android.content.Intent
import android.content.SharedPreferences
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.progressindicator.LinearProgressIndicator
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import java.io.BufferedWriter
import kotlin.math.sin
import kotlin.random.Random
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import org.json.JSONObject
import java.io.OutputStreamWriter
import app.il2patch.ui.theme.Il2PatchTheme

class MainActivity : AppCompatActivity() {
    companion object {
        internal const val REQ_PICK = 1
        internal const val REQ_SAVE_COPY = 2
        internal const val REQ_BUILD_APK = 3
        internal const val REQ_LOAD_PATCHES = 4
        internal const val REQ_SAVE_PATCHES = 5
        internal const val REQ_PICK_META = 6
        internal const val REQ_SAVE_JSON = 7
        internal const val REQ_SAVE_SUGG = 8
        internal const val REQ_EXPORT_PROFILE = 9
        internal const val REQ_IMPORT_PROFILE = 10
        internal const val REQ_EXPORT_PRESET = 11
        internal const val REQ_IMPORT_PRESET = 12
        internal const val REQ_EXPORT_SMART = 13
        internal const val REQ_IMPORT_SMART = 14
        internal const val REQ_EXPORT_SETTINGS = 15
        internal const val REQ_IMPORT_SETTINGS = 16
        internal const val REQ_EXPORT_KEY = 17
        internal const val REQ_IMPORT_KEY = 18
        internal const val REQ_SAVE_DUMP_CS = 19
        internal const val REQ_SAVE_SUGG_CS = 20
    }

    internal val st = AppState
    internal lateinit var work: File
    internal lateinit var prefs: SharedPreferences
    internal var busy = 0
    internal lateinit var progress: LinearProgressIndicator
    internal lateinit var statusText: TextView
    internal lateinit var nav: BottomNavigationView
    internal lateinit var selBar: LinearLayout     // floating "N selected — Patch / Clear" bar on Find
    internal lateinit var selBarText: TextView
    internal lateinit var pages: List<View>
    internal val navIds = listOf(R.id.nav_start, R.id.nav_find, R.id.nav_patch, R.id.nav_settings)
    internal var curPage = 0
    internal lateinit var hintText: TextView
    internal lateinit var targetCard: MaterialCardView
    internal lateinit var offsetField: Field
    internal lateinit var rvaSwitch: MaterialSwitch
    internal val segButtons = ArrayList<MaterialButton>() // Patch Value/Bytes/List/Search — plain chips, NOT a toggle group
    internal lateinit var sections: List<View>
    internal var curSeg = 0
    internal lateinit var filesInfoStatus: TextView // beside "Files Info:" — "No Files Loaded." when empty
    // Import choice: ONE route at a time. APK route (top button) or folder route (libil2cpp.so / metadata rows).
    internal var apkPick = false
    internal var apkImportBtn: MaterialButton? = null
    internal var libImportBtn: MaterialButton? = null
    internal var metaImportBtn: MaterialButton? = null
    internal var closeFilesBtn: MaterialButton? = null
    internal var importNote: TextView? = null
    internal lateinit var filesInfoBody: LinearLayout // rebuilt by refreshFilesInfo()
    internal lateinit var autoSwitch: MaterialSwitch
    internal lateinit var bytesField: Field
    internal lateinit var lenField: Field
    internal lateinit var patchResult: TextView
    internal val typeButtons = ArrayList<MaterialButton>() // Patch long/int/bool/float/double — plain chips
    internal var curType = 0
    internal val types = listOf("long", "int", "bool", "float", "double")
    internal lateinit var valueField: Field
    internal lateinit var returnResult: TextView
    internal lateinit var batchField: Field
    internal lateinit var dryCheck: MaterialSwitch
    internal lateinit var batchResult: TextView // plain text of the last Check/Apply; not shown itself (see batchBox)
    internal lateinit var batchBox: LinearLayout // the Result card contents, drawn from batchResult
    internal lateinit var patternField: Field
    internal lateinit var searchResult: TextView
    internal lateinit var gemsView: GemsView
    internal var gemsEnabled = true
    internal lateinit var metaText: TextView
    internal lateinit var sumText: TextView
    internal lateinit var techBox: LinearLayout // Find: the technical-details report, shown as a tidy table
    // (catGroup removed — Find chips are plain buttons now, selection lives in selectedCats)
    internal val cats = listOf(
        "Resources", "Ads", "Premium", "Unlocks", "Timers", "Tutorial", "Achievements", "God Mode", "Damage",
        "Stats", "Weapons", "Movement", "Enemy", "Map", "Save", "Shop", "Daily", "Settings", "Vehicle", "Bars", "Integrity"
    )
    internal lateinit var filterField: Field
    internal lateinit var sugList: LinearLayout
    internal lateinit var emptyCard: LinearLayout // Find: shown instead of the list when there is nothing to show
    internal lateinit var moreBtn: MaterialButton
    internal var sugLimit = 25 // 25 shown first, +25 per "Show more" tap
    // Search debounce: typing "gems" fired 4 full rebuilds (sort + recount + rebuild
    // every card). Now it waits 150ms after the last keystroke and rebuilds once.
    internal val filterDebounce = Runnable { sugLimit = 25; renderSuggestions() }
    internal val history = ArrayList<HistEntry>() // 3. patch history, this session
    internal var backupFile: File? = null // 1. auto-backup of the pristine file
    internal var lastPatch: HistEntry? = null // 8. last patch, for Compare
    internal var showFavsOnly = false // 5. Favorites filter
    internal var findSortMode = 0 // 0 = by category (default), 1 = best match first, 2 = name A-Z, 3 = address
    internal lateinit var sortDropdownValue: TextView
    internal val sortDropdownValueReady: Boolean get() = ::sortDropdownValue.isInitialized
    internal var findFilterMode = 0 // Phase 3: 0=All, 1=Patched, 2=Unpatched
    internal var selectedGroup = "All"
    internal val chipGroups = mapOf(
        "Money" to listOf("Resources", "Shop", "Daily", "Premium"),
        "Gameplay" to listOf("God Mode", "Damage", "Stats", "Weapons", "Movement", "Enemy", "Vehicle", "Map", "Bars"),
        "Annoyances" to listOf("Ads", "Tutorial", "Achievements"),
        "System" to listOf("Save", "Settings", "Integrity")
    )
    internal val selectedKeys = LinkedHashSet<String>() // 9. batch selection in Find
    internal val expandedGroups = HashSet<String>() // Find: folded runs of similar cards that the user opened
    internal val patchedKeys = HashSet<String>() // 11. patched-this-session markers
    internal val appliedSugs = LinkedHashMap<String, Suggestion>() // same, kept whole so a smart profile can be saved
    internal val patchedRvas = HashSet<Long>() // same, by RVA — patching from the Patch tab (by address) never added a sugKey, so New showed everything
    internal lateinit var historyList: LinearLayout // Start: patch history rows
    internal lateinit var clearHistoryBtn: MaterialButton // Start: hidden when history is empty
    internal lateinit var recentList: LinearLayout // Find: recently patched rows
    internal lateinit var patchSelectedBtn: MaterialButton // Find: "Patch selected (n)"
    internal lateinit var patchAllBtn: MaterialButton // Find: hidden when no suggestions
    internal lateinit var addBatchBtn: MaterialButton // Find: hidden when no suggestions
    internal lateinit var techDetailsBtn: MaterialButton // Find: hidden until something is analysed
    internal var analyzing = false // guards double-tap Analyze

    @Volatile internal var cancelAnalyze = false // 3. Cancel Analyze flag — checked on every analyzer progress callback

    internal lateinit var analyzeBar: com.google.android.material.progressindicator.LinearProgressIndicator // Find: moving bar while Analyse runs
    internal val analyzeBarReady: Boolean get() = ::analyzeBar.isInitialized
    // Search text per suggestion, built once per Analyse result instead of on every keystroke.
    internal var hayList: List<Suggestion>? = null
    internal val hayMap = java.util.IdentityHashMap<Suggestion, String>()
    internal lateinit var cancelAnalyzeBtn: MaterialButton // 3. Find: Cancel button, only visible while analyzing
    internal var pendingProfileExport: String? = null // 4. profile name waiting for the save-file picker
    internal val presets = listOf(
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
    // Fonts = demo Combo 3: Space Grotesk titles, Manrope body, JetBrains Mono code.
    // Loaded by NAME so the app still builds/runs if the font files are not added yet:
    // add res/font/space_grotesk_bold.ttf, manrope_regular.ttf, manrope_semibold.ttf,
    // jetbrains_mono_regular.ttf (Google Fonts, free) and the demo fonts appear.
    // Without them it falls back to the system fonts below — no crash.
    internal val fontCache = mutableMapOf<String, Typeface>()
    internal val selectedCats = mutableSetOf<String>()
    // Dropdown state (Find) — identical to the live Find Dropdowns demo.
    internal var selectedCategoryDisplay = "All categories" // closed-pill summary of selectedCats — rebuilt by categoryDisplay(), never hand-set
    internal lateinit var groupDropdownValue: TextView
    internal lateinit var categoryDropdownValue: TextView
    internal lateinit var filterDropdownValue: TextView
    internal lateinit var groupHelperText: TextView
    internal lateinit var categoryHelperText: TextView
    internal lateinit var showingText: TextView

    // ---------- FALLING GEMS — background only, ALL tabs, FULL page ----------
    // ONE GemsView lives behind the whole app (buildUi): behind header, pages,
    // and bottom nav, so gems fall top-to-bottom across the full screen, not
    // just inside one tab's body. Gems are NEVER drawn over cards/text/tabs:
    // the content sits on top of GemsView, and the cards are opaque, so gems
    // only peek through the gaps between cards. ~45 gems / diamonds.
    // Gem lives at MainActivity level — Kotlin forbids ANY class declared
    // inside an inner class, so it cannot live inside GemsView.
    internal class Gem(var x: Float, var y: Float, var size: Float, var speed: Float,
        var sway: Float, var phase: Float, var type: Int, var color: Int, var alpha: Int,
        var rot: Float, var rotSpeed: Float)

    internal inner class GemsView(context: android.content.Context) : View(context) {
        private val gems = ArrayList<Gem>()
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
            private var running = false
        private val tick = object : Runnable {
            override fun run() {
                if (!running) return
                update(); invalidate(); postDelayed(this, 32)
            }
        }
        // 0 = diamond (clear), 1 = gem purple, 2 = gem teal (no coins)
        private val palette = listOf(0xFFE8E8FF.toInt() to 95, 0xFFB388FF.toInt() to 110, 0xFF5EEAD4.toInt() to 110)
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
                    1, 2 -> { // gem: teardrop / hexagon-ish diamond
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

    // Field with helper text underneath — every field explains itself
    internal inner class Field(hintText: String, lines: Int = 1, mono: Boolean = false, helper: String? = null) {
        val layout = TextInputLayout(this@MainActivity)
        val edit = TextInputEditText(layout.context)
        val helperView: TextView? = helper?.let { hint(it) }
        init {
            layout.hint = hintText
            // Same look as the Find fields: outlined, 14dp corners, no fill.
            layout.setBoxCornerRadii(dp(Ui.R_FIELD).toFloat(), dp(Ui.R_FIELD).toFloat(), dp(Ui.R_FIELD).toFloat(), dp(Ui.R_FIELD).toFloat())
            layout.boxBackgroundColor = android.graphics.Color.TRANSPARENT
            layout.setBoxStrokeColor(cFieldStroke())
            edit.setTextColor(cOnSurface().toInt()) // typed text: light gray in dark mode
            tintEdit(edit)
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

    // FIX: every bg() call used to spawn its own raw Thread, so Quick Apply, Batch and
    // Undo could all run AT THE SAME TIME and fight over the same journal / patcher /
    // log — classic ConcurrentModificationException / lost-patch race. Now ONE single
    // background thread runs all jobs in order: no races, and a quick patch can never
    // slip in halfway through an Analyse or a Batch. (bg tasks never block waiting for
    // the UI thread, so serializing them cannot deadlock.)
    internal val bgExec = java.util.concurrent.Executors.newSingleThreadExecutor()

    override fun onCreate(savedInstanceState: Bundle?) {
        prefs = getSharedPreferences("ui", MODE_PRIVATE)
        // THEME FIX: ONE source only — prefs "ui" key "night" (int). Do NOT call
        // Il2PatchTheme.applySavedTheme() here: it reads a different prefs file
        // (il2patch_settings / "theme") and overwrites this mode back to system.
        AppCompatDelegate.setDefaultNightMode(savedNightMode())
        super.onCreate(savedInstanceState)
        UiFlags.noAnim = noAnimOn()
        applySystemBars()
        window.decorView.background = bgDrawable()
        work = File(filesDir, "work.bin")
        setContentView(buildUi())
        restore(savedInstanceState)
        showChangelogIfNew()
        checkForUpdate(silent = true) // update dialog only if a newer Release exists
    }

    // ---------- IN-APP UPDATE CHECK (GitHub Releases) ----------
    internal var latestTag: String? = null
    internal var latestApkUrl: String? = null
    internal var latestNotes: String = ""
    internal lateinit var updateStatusText: TextView

    override fun onPause() { if (::gemsView.isInitialized) gemsView.stop(); super.onPause() } // gems: stop when backgrounded — was animating (and burning battery) behind other apps

    internal var pendingKeyPw: CharArray? = null // password chosen for the key export, until the file location is picked

    // Text size: Settings > Text size scales every sp value by this percentage on top of the system font size.
    override fun attachBaseContext(newBase: android.content.Context) {
        val pct = newBase.getSharedPreferences("ui", MODE_PRIVATE).getInt("font_pct", 100).coerceIn(80, 130)
        if (pct == 100) return super.attachBaseContext(newBase)
        val cfg = Configuration(newBase.resources.configuration)
        cfg.fontScale = android.content.res.Resources.getSystem().configuration.fontScale * pct / 100f
        super.attachBaseContext(newBase.createConfigurationContext(cfg))
    }

    override fun applyOverrideConfiguration(overrideConfiguration: Configuration?) {
        val pct = getSharedPreferences("ui", MODE_PRIVATE).getInt("font_pct", 100).coerceIn(80, 130)
        if (overrideConfiguration != null && pct != 100) {
            overrideConfiguration.fontScale = android.content.res.Resources.getSystem().configuration.fontScale * pct / 100f
        }
        super.applyOverrideConfiguration(overrideConfiguration)
    }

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

    internal fun restore(b: Bundle?) {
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
                if (lowOnSpace(SpaceCheck.forBuild(inApk.length(), st.bundleFile?.length() ?: 0L), "build the patched APK")) return
                PatchService.start(this, PatchService.JOB_BUILD_APK, "Building patched APK...")
                bg {
                    try {
                        val signed = File(cacheDir, "signed.apk")
                        val bundle = st.bundleFile; val inner = st.bundleInner
                        if (bundle != null && inner != null) ApkTools.buildSignedBundle(this, bundle, inner, entry, work, signed) { setStatus(it) }
                        else ApkTools.buildSignedApk(this, inApk, entry, work, signed) { setStatus(it) }
                        val wrote = (contentResolver.openOutputStream(uri, "wt") ?: run { signed.delete(); return@bg toast("Could not open that location") }).use { o -> FileInputStream(signed).use { i -> copyStream(i, o, "Writing APK") } }
                        // Make sure the file at the chosen location is complete before calling it done.
                        val onDisk = try { contentResolver.openFileDescriptor(uri, "r")?.use { it.statSize } ?: -1L } catch (_: Exception) { -1L }
                        if (wrote != signed.length() || (onDisk > 0 && onDisk != signed.length())) {
                            signed.delete()
                            throw java.io.IOException("The saved APK is incomplete (wrote $wrote of ${signed.length()} bytes). Free some space and try again.")
                        }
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
            REQ_EXPORT_KEY -> {
                val pw = pendingKeyPw ?: return; pendingKeyPw = null
                bg {
                    val bytes = SigningKeys.exportKey(this, pw) ?: return@bg toast("This key cannot be exported")
                    (contentResolver.openOutputStream(uri, "wt") ?: return@bg toast("Could not open that location")).use { it.write(bytes) }
                    toast("Signing key exported. Keep the file and its password safe.")
                }
            }
            REQ_IMPORT_KEY -> bg {
                val bytes = (contentResolver.openInputStream(uri) ?: return@bg toast("Could not open that file")).use { it.readBytes() }
                if (bytes.size > 100_000) return@bg toast("That is not a signing key file")
                ui { askPassword("Password of the key file", false) { pw ->
                    bg {
                        if (SigningKeys.importKey(this, bytes, pw)) { toast("Signing key imported"); ui { recreate() } }
                        else toast("Wrong password, or not a Il2Patch key file")
                    }
                } }
            }
            REQ_EXPORT_SETTINGS -> bg {
                val text = SettingsBackup.export(prefs.all, appVersion())
                (contentResolver.openOutputStream(uri, "wt") ?: return@bg toast("Could not open that location")).use { it.write(text.toByteArray(Charsets.UTF_8)) }
                toast("Settings backed up")
            }
            REQ_IMPORT_SETTINGS -> bg {
                val text = (contentResolver.openInputStream(uri) ?: return@bg toast("Could not open that file")).bufferedReader().use { it.readText() }
                val entries = SettingsBackup.parse(text) ?: return@bg toast("That is not an Il2Patch settings backup")
                val e = prefs.edit()
                for ((k, v) in entries) {
                    when (v) {
                        is Boolean -> e.putBoolean(k, v)
                        is Int -> e.putInt(k, v)
                        is Long -> e.putLong(k, v)
                        is Float -> e.putFloat(k, v)
                        is String -> e.putString(k, v)
                    }
                }
                e.apply()
                ui { toast("Settings restored (" + entries.size + " items)"); recreate() }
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
            REQ_SAVE_DUMP_CS, REQ_SAVE_SUGG_CS -> {
                val an = st.dump ?: return; val sg = st.suggestions; val onlySugg = requestCode == REQ_SAVE_SUGG_CS
                bg {
                    setStatus("Writing .cs...")
                    val os3 = contentResolver.openOutputStream(uri, "wt") ?: return@bg toast("Could not open that location")
                    BufferedWriter(OutputStreamWriter(os3, Charsets.UTF_8), 1 shl 16).use { if (onlySugg) an.writeSuggestionsCs(it, sg) else an.writeDumpCs(it) }
                    setStatus(".cs saved."); toast(".cs saved.")
                }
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

    // Can we write to the picked original? (Some providers only grant read access.)
    internal var readOnlyWarned = false
    internal var pendingPresetExport: JSONObject? = null
    internal var pendingSmartExport: JSONObject? = null

    // ::x.isInitialized only works inside this class, so the extension files ask through these.
    internal val sectionsReady: Boolean get() = ::sections.isInitialized
    internal val navReady: Boolean get() = ::nav.isInitialized
    internal val metaTextReady: Boolean get() = ::metaText.isInitialized
    internal val filesInfoBodyReady: Boolean get() = ::filesInfoBody.isInitialized
    internal val historyListReady: Boolean get() = ::historyList.isInitialized
    internal val clearHistoryBtnReady: Boolean get() = ::clearHistoryBtn.isInitialized
    internal val recentListReady: Boolean get() = ::recentList.isInitialized
    internal val updateStatusTextReady: Boolean get() = ::updateStatusText.isInitialized
    internal val cancelAnalyzeBtnReady: Boolean get() = ::cancelAnalyzeBtn.isInitialized
    internal val showingTextReady: Boolean get() = ::showingText.isInitialized
    internal val categoryDropdownValueReady: Boolean get() = ::categoryDropdownValue.isInitialized
    internal val groupDropdownValueReady: Boolean get() = ::groupDropdownValue.isInitialized
    internal val filterDropdownValueReady: Boolean get() = ::filterDropdownValue.isInitialized
    internal val groupHelperTextReady: Boolean get() = ::groupHelperText.isInitialized
    internal val categoryHelperTextReady: Boolean get() = ::categoryHelperText.isInitialized
    internal val selBarReady: Boolean get() = ::selBar.isInitialized
    internal val patchSelectedBtnReady: Boolean get() = ::patchSelectedBtn.isInitialized
    internal val sugListReady: Boolean get() = ::sugList.isInitialized
    internal val patchAllBtnReady: Boolean get() = ::patchAllBtn.isInitialized
    internal val addBatchBtnReady: Boolean get() = ::addBatchBtn.isInitialized
    internal val techDetailsBtnReady: Boolean get() = ::techDetailsBtn.isInitialized
    internal val rvaSwitchReady: Boolean get() = ::rvaSwitch.isInitialized
    internal val gemsViewReady: Boolean get() = ::gemsView.isInitialized
    internal val hintTextReady: Boolean get() = ::hintText.isInitialized
    // Inner classes can only be created from inside MainActivity.
    internal fun newField(hintText: String, lines: Int = 1, mono: Boolean = false, helper: String? = null) = Field(hintText, lines, mono, helper)
    internal fun newGemsView(context: android.content.Context) = GemsView(context)
}
