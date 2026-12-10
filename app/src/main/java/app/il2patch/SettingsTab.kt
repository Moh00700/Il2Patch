package app.il2patch

import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatDelegate
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.io.File

// Settings tab and the licences screen.
// These are extension functions of MainActivity: same code as before, moved out of the 3,000-line class.

// ---------- SETTINGS (tab restored — Log stays removed) ----------
internal fun MainActivity.settingsPage(): ScrollView {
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
            if (rvaSwitchReady) rvaSwitch.isChecked = c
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
                    if (gemsViewReady) {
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

internal fun MainActivity.showLicenses() {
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
