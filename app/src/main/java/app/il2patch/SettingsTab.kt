package app.il2patch

import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.widget.TextView
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.appcompat.app.AppCompatDelegate
import com.google.android.material.button.MaterialButton
import java.io.File

// Settings tab and the licences screen.
// These are extension functions of MainActivity: same code as before, moved out of the 3,000-line class.

// ---------- SETTINGS (tab restored — Log stays removed) ----------
internal fun MainActivity.settingsPage(): ScrollView {
    // Theme: the same segmented chips used in Find (System / Dark / Light)
    val modes = listOf(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM, AppCompatDelegate.MODE_NIGHT_YES, AppCompatDelegate.MODE_NIGHT_NO)
    val themeButtons = ArrayList<MaterialButton>()
    val themeRow = singleChipRow(listOf("System", "Dark", "Light"), themeButtons,
        modes.indexOf(prefs.getInt("night", AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM)).coerceAtLeast(0),
        { i -> prefs.edit().putInt("night", modes[i]).apply(); AppCompatDelegate.setDefaultNightMode(modes[i]); recreate() }, topMargin = 12)
    themeRow.visibility = if (pal() == null) View.VISIBLE else View.GONE // System / Dark / Light only applies to Classic
    val themeTiles = themePicker()

    val rva = sw("", prefs.getBoolean("def_rva", true)).apply {
        setOnCheckedChangeListener { _, c ->
            prefs.edit().putBoolean("def_rva", c).apply()
            if (rvaSwitchReady) rvaSwitch.isChecked = c
        }
    }
    val effects = sw("", prefs.getBoolean("gems", true)).apply {
        setOnCheckedChangeListener { _, c ->
            prefs.edit().putBoolean("gems", c).apply(); gemsEnabled = c
            if (gemsViewReady) {
                if (c) { gemsView.visibility = View.VISIBLE; gemsView.start() }
                else { gemsView.stop(); gemsView.visibility = View.GONE }
            }
        }
    }
    autoSwitch.text = ""
    val prefList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    listOf(
        prefRow("#", "Use RVA by default", "Find and Patch treat addresses as RVAs, not raw file offsets", rva),
        prefRow("💎", "Falling effects", "Diamonds and gems drifting in the background", effects),
        prefRow("💾", "Save changes straight to the file", "ON writes every patch at once. OFF keeps patches in memory until you save. Only affects .so files; an APK changes only when you build it.", autoSwitch)
    ).forEachIndexed { i, r -> if (i > 0) prefList.addView(aboutDivider()); prefList.addView(r, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)) }

    // Motion & feel: haptics, animations and density
    val noAnimSwitch = prefSwitch("no_anim", false) { UiFlags.noAnim = it || systemAnimationsOff() }
    val feelList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    listOf(
        prefRow("📳", "Haptic feedback", "A light tap on buttons and when you switch tabs", prefSwitch("haptic", true) { if (it) tick(feelList) }),
        prefRow("🚫", "Disable animations", "Pages and buttons change instantly. Also follows Android\u2019s own animation setting", noAnimSwitch),
        prefRow("📏", "Compact mode", "Tighter cards and spacing, so more fits on screen", prefSwitch("compact", false) { recreate() }),
        prefRow("⛶", "Full screen", "Hides the status bar while Il2Patch is open. Swipe down from the top to peek at it", prefSwitch("fullscreen", false) { applySystemBars() })
    ).forEachIndexed { i, r -> if (i > 0) feelList.addView(aboutDivider()); feelList.addView(r, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)) }

    // Performance preset: one tap sets the effects and animation switches
    val perfButtons = ArrayList<MaterialButton>()
    val perfRow = singleChipRow(listOf("Auto", "Lite", "Balanced"), perfButtons, prefs.getInt("perf", 0).coerceIn(0, 2), { i ->
        val lowRam = (getSystemService(android.content.Context.ACTIVITY_SERVICE) as android.app.ActivityManager).isLowRamDevice
        val lite = i == 1 || (i == 0 && lowRam)
        perfButtons.forEachIndexed { j, b -> paintSingleChip(b, j == i) }
        prefs.edit().putInt("perf", i).apply()
        // Flip the two switches in place: their listeners save the values and apply them live, so the page does not reload.
        effects.isChecked = !lite
        noAnimSwitch.isChecked = lite
    }, topMargin = 12)

    // Updates
    val freqButtons = ArrayList<MaterialButton>()
    val freqRow = singleChipRow(listOf("Every open", "Daily", "Manual"), freqButtons, prefs.getInt("upd_freq", 1).coerceIn(0, 2), { i ->
        freqButtons.forEachIndexed { j, b -> paintSingleChip(b, j == i) }
        prefs.edit().putInt("upd_freq", i).apply()
    }, topMargin = 12)
    val wifiRow = prefRow("📶", "Download updates on Wi-Fi only", "Asks before downloading on mobile data", prefSwitch("wifi_only", false) {})

    // Text size
    val sizeLabel = TextView(this).apply { text = fontPct().toString() + "%"; typeface = fontBodyMedium(); textSize = 14f; setTextColor(cPrimary()); gravity = Gravity.CENTER }
    val sizeSlider = com.google.android.material.slider.Slider(this).apply {
        valueFrom = 80f; valueTo = 130f; stepSize = 5f; value = fontPct().toFloat()
        trackActiveTintList = android.content.res.ColorStateList.valueOf(cPrimary())
        thumbTintList = android.content.res.ColorStateList.valueOf(cPrimary())
        trackInactiveTintList = android.content.res.ColorStateList.valueOf((cPrimary() and 0x00FFFFFF) or 0x33000000)
        haloTintList = android.content.res.ColorStateList.valueOf((cPrimary() and 0x00FFFFFF) or 0x33000000)
        addOnChangeListener { _, v, _ -> sizeLabel.text = v.toInt().toString() + "%" }
        addOnSliderTouchListener(object : com.google.android.material.slider.Slider.OnSliderTouchListener {
            override fun onStartTrackingTouch(slider: com.google.android.material.slider.Slider) {}
            override fun onStopTrackingTouch(slider: com.google.android.material.slider.Slider) {
                val pct = slider.value.toInt()
                if (pct != fontPct()) { prefs.edit().putInt("font_pct", pct).apply(); recreate() }
            }
        })
    }
    val sizeEnds = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        addView(hint("Compact"), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        addView(sizeLabel, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        addView(hint("Large").apply { gravity = Gravity.END }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
    }

    // Signing key: the same key = a re-patched game installs over the old one and keeps its data
    val keyInfo = SigningKeys.info(this)
    val keyStatus = when {
        keyInfo == null -> "A key is created on your first build"
        keyInfo.portable -> "Portable key  " + keyInfo.fingerprint.take(23)
        else -> "This phone's own key (cannot be exported)  " + keyInfo.fingerprint.take(23)
    }
    val keyRow = row(
        btn("Export key", 1) {
            if (keyInfo != null && !keyInfo.portable) {
                themedDialog().setTitle("Cannot export this key").setMessage("This phone's own key is locked inside Android and cannot leave it. Switch to a portable key to be able to back it up. Games patched with the old key will need one uninstall.")
                    .setPositiveButton("OK", null).show()
            } else askPassword("Choose a password for the key file", true) { pw -> pendingKeyPw = pw; createDoc(MainActivity.REQ_EXPORT_KEY, "application/octet-stream", "il2patch_signing_key.il2key") }
        },
        btn("Import key", 1) {
            themedDialog().setTitle("Import a signing key?").setMessage("The imported key replaces the current one. Use it to get your old key back after reinstalling or on a new phone.")
                .setPositiveButton("Choose file") { _, _ -> pickText(MainActivity.REQ_IMPORT_KEY) }.setNegativeButton("Cancel", null).show()
        }).top(12)
    val newKeyBtn = btn(if (keyInfo != null && !keyInfo.portable) "Switch to a portable key" else "Create a new key", 3) {
        themedDialog().setTitle("Create a new signing key?").setMessage("Games you patched before with the current key will not update over themselves any more. Each needs one uninstall (its data is lost). Export the current key first if you may want it back.")
            .setPositiveButton("Create") { _, _ -> bg { SigningKeys.createNew(this); toast("New signing key created"); ui { recreate() } } }
            .setNegativeButton("Cancel", null).show()
    }.top(8)

    // Backup and recovery
    val backupRow = row(btn("Back up settings", 0) { createDoc(MainActivity.REQ_EXPORT_SETTINGS, "application/json", "il2patch_settings.json") },
        btn("Restore", 1) { pickText(MainActivity.REQ_IMPORT_SETTINGS) }).top(12)
    val resetRow = aboutRow("♻️", "Reset all settings", aboutSub("Theme, text size and switches go back to default. Profiles and presets are kept.")) {
        themedDialog().setTitle("Reset all settings?")
            .setMessage("Appearance, behaviour and update options return to their defaults. Your profiles, presets and favourites are not touched.")
            .setPositiveButton("Reset") { _, _ ->
                val e = prefs.edit(); SettingsBackup.SETTING_KEYS.forEach { e.remove(it) }; e.apply()
                UiFlags.noAnim = false
                AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM)
                recreate()
            }.setNegativeButton("Cancel", null).show()
    }

    val updateStatus = hint("Checks GitHub Releases for a newer build.").also { updateStatusText = it }
    return page(
        label("APPEARANCE", cPrimary()),
        card(title("Theme"), subtitle(if (pal() == null) "Classic follows System / Dark / Light" else "Colour theme: " + pal()!!.name), themeTiles, themeRow),
        card(title("Text size"), subtitle("Scales all text in the app"), sizeSlider, sizeEnds),
        card(title("Performance"), subtitle("Auto picks Lite on low-memory phones. Lite turns off falling effects and animations."), perfRow),
        label("PREFERENCES", cPrimary()),
        card(prefList),
        label("MOTION & FEEL", cPrimary()),
        card(feelList),
        label("UPDATES", cSuccess()),
        card(title("Check for updates"), subtitle("When Il2Patch looks for a new version"), freqRow, wifiRow.top(8)),
        label("BACKUP", cPrimary()),
        card(callout("🔒", "Your data stays on this phone. A backup is one small .json file with your settings, profiles and presets. No game files are included."), backupRow),
        label("SIGNING KEY", cPrimary()),
        card(title("Signing key"), subtitle(keyStatus),
            callout("🔑", "Every patched APK is signed with this key. Keep the same key and a game you patch again installs over the old one and keeps its saved data. Export it and store the file safely; anyone with the file and its password can sign as you."),
            keyRow, newKeyBtn),
        label("STORAGE", cPrimary()),
        card(aboutRow("🧹", "Clear cache", aboutSub("Removes the copies of metadata and APKs the app made")) { clearCache() }),
        label("RECOVERY", cWarning()),
        card(resetRow),
        *supportViews().toTypedArray(),
        label("ABOUT", cPrimary()),
        aboutCard(updateStatus)
    )
}

// ---------- LOG (tab removed — log still kept in memory) ----------
internal fun MainActivity.clearCache() {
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

// ---------- ABOUT: one header, then a tidy list of rows instead of six big buttons ----------
internal fun MainActivity.aboutRow(icon: String, name: String, sub: View, onClick: () -> Unit): View {
    val sel = android.util.TypedValue()
    theme.resolveAttribute(android.R.attr.selectableItemBackground, sel, true)
    return LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; minimumHeight = dp(if (compactOn()) 46 else 56)
        setPadding(dp(4), dp(if (compactOn()) 4 else 8), dp(4), dp(if (compactOn()) 4 else 8)); setBackgroundResource(sel.resourceId)
        addView(TextView(context).apply {
            text = icon; textSize = 16f; gravity = Gravity.CENTER
            background = GradientDrawable().apply { cornerRadius = dp(Ui.R_CONTROL).toFloat(); setColor((cPrimary() and 0x00FFFFFF) or 0x1F000000) }
        }, LinearLayout.LayoutParams(dp(38), dp(38)).apply { marginEnd = dp(12) })
        addView(LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(TextView(context).apply { text = name; typeface = fontBodyMedium(); textSize = 15f; setTextColor(cOnSurface()) })
            addView(sub)
        }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        addView(TextView(context).apply { text = "›"; textSize = 22f; setTextColor(cOnVariant()) })
        setOnClickListener { onClick() }
    }
}

internal fun MainActivity.aboutSub(t: String): View = TextView(this).apply {
    text = t; textSize = 12.5f; typeface = fontBody(); setTextColor(cOnVariant())
}

internal fun MainActivity.aboutDivider(): View = View(this).apply {
    setBackgroundColor((cBorder() and 0x00FFFFFF) or 0x99000000.toInt())
    layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, dp(1)).apply { marginStart = dp(54) }
}

internal fun MainActivity.aboutCard(updateStatus: View): View {
    val header = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        addView(TextView(context).apply { text = "Il2Patch"; typeface = fontTitle(); textSize = Ui.TEXT_TITLE; setTextColor(cOnSurface()) })
        addView(TextView(context).apply {
            text = "v" + appVersion(); typeface = Typeface.create(fontMono(), Typeface.BOLD); textSize = 12.5f; setTextColor(cPrimary())
            setPadding(dp(10), dp(3), dp(10), dp(3))
            background = GradientDrawable().apply { cornerRadius = dp(Ui.R_PILL).toFloat(); setColor((cPrimary() and 0x00FFFFFF) or 0x26000000) }
        }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginStart = dp(10) })
    }
    val rows = listOf(
        aboutRow("❓", "Help & FAQ", aboutSub("Questions, fixes and how to patch")) { showHelp() },
        aboutRow("✨", "What's new", aboutSub("The latest changes")) { showChangelog(force = true) },
        aboutRow("⬆️", "Check for updates", updateStatus) { checkForUpdate(silent = false) },
        aboutRow("📋", "Copy diagnostics", aboutSub("Paste into a bug report. No file paths.")) { copyToClipboard("Il2Patch diagnostics", diagnosticsText()); toast("Diagnostics copied") },
        aboutRow("📜", "Open-source licences", aboutSub("Libraries used by the app")) { showLicenses() },
        aboutRow("🐙", "GitHub", aboutSub("Moh00700/Il2Patch · source, releases, issues")) { openUrl("https://github.com/Moh00700/Il2Patch") }
    )
    val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    rows.forEachIndexed { i, r -> if (i > 0) list.addView(aboutDivider()); list.addView(r, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)) }
    return card(
        header,
        subtitle("Patch offline Unity games you own. Backups: newest 3 kept in the app folder."),
        list.top(12))
}

/** A settings row with a switch on the right; tapping anywhere on the row flips it. */
internal fun MainActivity.prefRow(icon: String, name: String, sub: String, sw: com.google.android.material.materialswitch.MaterialSwitch): View {
    val row = aboutRow(icon, name, aboutSub(sub).apply { (this as TextView).maxLines = 4 }) { sw.toggle() }
    val g = row as LinearLayout
    g.removeViewAt(g.childCount - 1) // drop the › arrow
    (sw.parent as? android.view.ViewGroup)?.removeView(sw)
    g.addView(sw, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginStart = dp(8) })
    return row
}

// ---------- Colour themes: a row of swatches (Classic + the Themes list) ----------
/** A round theme swatch: top half = page background, bottom-left = card, bottom-right = accent. Selected gets a ring and a tick. */
private class ThemeDot(context: android.content.Context, val bg1: Int, val bg2: Int, val card: Int, val accent: Int,
                       val selected: Boolean, val ring: Int, val tickColor: Int, val edge: Int) : View(context) {
    private val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    private val d = resources.displayMetrics.density
    override fun onDraw(canvas: android.graphics.Canvas) {
        val cx = width / 2f; val cy = height / 2f
        val r = minOf(width, height) / 2f - 4f * d
        val clip = android.graphics.Path().apply { addCircle(cx, cy, r, android.graphics.Path.Direction.CW) }
        canvas.save(); canvas.clipPath(clip)
        p.style = android.graphics.Paint.Style.FILL
        p.shader = android.graphics.LinearGradient(cx - r, cy - r, cx + r, cy, bg1, bg2, android.graphics.Shader.TileMode.CLAMP)
        canvas.drawRect(cx - r, cy - r, cx + r, cy, p)
        p.shader = null
        p.color = card; canvas.drawRect(cx - r, cy, cx, cy + r, p)
        p.color = accent; canvas.drawRect(cx, cy, cx + r, cy + r, p)
        canvas.restore()
        p.style = android.graphics.Paint.Style.STROKE; p.strokeWidth = 1f * d; p.color = edge
        canvas.drawCircle(cx, cy, r, p)
        if (selected) {
            p.strokeWidth = 3f * d; p.color = ring
            canvas.drawCircle(cx, cy, r + 3f * d, p)
            p.style = android.graphics.Paint.Style.FILL; p.color = ring
            canvas.drawCircle(cx, cy, r * 0.38f, p)
            p.color = tickColor; p.textSize = r * 0.55f; p.textAlign = android.graphics.Paint.Align.CENTER; p.isFakeBoldText = true
            canvas.drawText("\u2713", cx, cy + r * 0.19f, p)
        }
    }
}

internal fun MainActivity.themePicker(): View {
    val current = prefs.getString("theme_id", Themes.CLASSIC) ?: Themes.CLASSIC
    val perRow = 5
    val grid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, dp(10), 0, 0) }
    var rowView: LinearLayout? = null
    var inRow = 0
    fun dot(id: String, name: String, bg1: Int, bg2: Int, card: Int, accent: Int) {
        val selected = id == current
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            contentDescription = name + (if (selected) ", selected" else "")
            addView(ThemeDot(context, bg1, bg2, card, accent, selected, cPrimary(), primaryText(), cBorder()), LinearLayout.LayoutParams(dp(52), dp(52)))
            addView(TextView(context).apply {
                text = name; textSize = 11f; gravity = Gravity.CENTER; maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END
                typeface = if (selected) fontBodyMedium() else fontBody(); setTextColor(if (selected) cPrimary() else cOnVariant())
            }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = dp(2) })
            setOnClickListener {
                if (id == current) return@setOnClickListener
                prefs.edit().putString("theme_id", id).apply()
                AppCompatDelegate.setDefaultNightMode(savedNightMode())
                recreate()
            }
        }
        if (inRow == 0) {
            rowView = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, 0, 0, dp(8)) }
            grid.addView(rowView, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        }
        rowView!!.addView(col, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        inRow = (inRow + 1) % perRow
    }
    dot(Themes.CLASSIC, "Classic", 0xFF2B2B2B.toInt(), 0xFF2B2B2B.toInt(), 0xFF303030.toInt(), 0xFFC4B5FD.toInt())
    Themes.all.forEach { dot(it.id, it.name, it.bg, it.bgEnd, if (it.glass) Themes.blend(it.card2, it.bg, 0.6f) else it.card2, it.primary) }
    while (inRow != 0) { rowView!!.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f)); inRow = (inRow + 1) % perRow }
    return grid
}

/** A settings switch stored in prefs under [key]; [after] runs on every change. */
internal fun MainActivity.prefSwitch(key: String, default: Boolean, after: (Boolean) -> Unit): com.google.android.material.materialswitch.MaterialSwitch =
    sw("", prefs.getBoolean(key, default)).apply {
        setOnCheckedChangeListener { _, c -> prefs.edit().putBoolean(key, c).apply(); after(c) }
    }

/** Password prompt. With [confirm] it asks twice and needs at least 6 characters (used when exporting a key). */
internal fun MainActivity.askPassword(title: String, confirm: Boolean, onOk: (CharArray) -> Unit) {
    val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(Ui.SIDE_DIALOG), dp(8), dp(Ui.SIDE_DIALOG), 0) }
    fun field(h: String) = android.widget.EditText(this).apply {
        hint = h; inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD; tintEdit(this)
    }
    val a = field("Password"); val b = if (confirm) field("Repeat password") else null
    box.addView(a); b?.let { box.addView(it) }
    themedDialog().setTitle(title).setView(box).setNegativeButton("Cancel", null).setPositiveButton("OK") { _, _ ->
        val p = a.text.toString()
        when {
            p.isEmpty() -> toast("Enter a password")
            confirm && p.length < 6 -> toast("Use at least 6 characters")
            confirm && p != b!!.text.toString() -> toast("The two passwords do not match")
            else -> onOk(p.toCharArray())
        }
    }.show()
}

/** "Support the project" card. Empty while Support.KOFI_URL is not set. */
internal fun MainActivity.supportViews(): List<View> {
    if (!Support.enabled()) return emptyList()
    return listOf(
        label("SUPPORT", cPrimary()),
        card(
            title("☕  Support Il2Patch"),
            subtitle("Il2Patch is free, with no ads and no tracking. If it saves you time, your support pays for new features, fixes after game updates and more testing."),
            btn("Support on Ko-fi", 0) { openUrl(Support.KOFI_URL) }.top(12),
            hint("Completely optional. The app works exactly the same either way.").top(8))
    )
}
