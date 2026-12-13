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
        prefRow("💎🪙", "Falling effects", "Gems and coins drifting in the background", effects),
        prefRow("💾", "Save changes straight to the file", "ON writes every patch at once. OFF keeps patches in memory until you save. Only affects .so files; an APK changes only when you build it.", autoSwitch)
    ).forEachIndexed { i, r -> if (i > 0) prefList.addView(aboutDivider()); prefList.addView(r, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)) }

    val updateStatus = hint("Checks GitHub Releases for a newer build.").also { updateStatusText = it }
    return page(
        label("APPEARANCE", cPrimary()),
        card(title("Theme"), subtitle("How Il2Patch looks"), themeRow),
        label("PREFERENCES", cPrimary()),
        card(prefList),
        label("STORAGE", cPrimary()),
        card(aboutRow("🧹", "Clear cache", aboutSub("Removes the copies of metadata and APKs the app made")) { clearCache() }),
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
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; minimumHeight = dp(56)
        setPadding(dp(4), dp(8), dp(4), dp(8)); setBackgroundResource(sel.resourceId)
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
