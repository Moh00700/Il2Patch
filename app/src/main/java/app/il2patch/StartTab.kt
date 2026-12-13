package app.il2patch

import android.content.pm.PackageManager
import android.os.Build
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import android.widget.TextView
import com.google.android.material.R as MR
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import java.io.File

// Start tab: file pickers, Analyse and the technical details view.
// These are extension functions of MainActivity: same code as before, moved out of the 3,000-line class.

// ---------- START TAB ----------
internal fun MainActivity.startPage(): View {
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
        row(btn("Undo last", 2) { undo(false) }, btn("Undo all", 2) { confirmUndoAll() }).top(12))
    // Files Info sits right under the two import rows, structured, in load order.
    filesInfoStatus = tv("", MR.style.TextAppearance_Material3_BodyLarge).apply {
        typeface = fontBodyMedium(); setTextColor(cOnVariant().toInt()); setPadding(dp(8), 0, 0, 0)
    }
    filesInfoBody = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    val filesInfoHeader = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        addView(title("Loaded files"))
        addView(filesInfoStatus)
    }
    val infoCard = card(filesInfoHeader, filesInfoBody.top(8))
    refreshFilesInfo() // empty state shows "Files Info:  No Files Loaded."
    // 12. Continue with last game — only when nothing is open right now.
    // Short name, not the raw filename twice: "1Loot_Road_...-v1.23.1.apk"
    // used to appear once as the game AND once inside the metadata line,
    // a 6-line wall of the same text. Metadata is just ✓ / not saved yet.
    val lastUri = prefs.getString("last_uri", null); val lastName = prefs.getString("last_name", null)
    val shortGame = (lastName ?: "").removeSuffix(".apk").removeSuffix(".xapk").removeSuffix(".apks").removeSuffix(".apkm").removeSuffix(".zip")
        .replace('_', ' ').trim().ifEmpty { "last game" }
    val kind = when {
        (lastName ?: "").endsWith(".apk", true) -> "APK"
        (lastName ?: "").endsWith(".xapk", true) || (lastName ?: "").endsWith(".apks", true) || (lastName ?: "").endsWith(".apkm", true) -> "Bundle"
        (lastName ?: "").endsWith(".so", true) -> "Library"
        else -> null
    }
    val hasMetaSaved = !prefs.getString("last_meta_name", null).isNullOrEmpty()
    val facts = listOfNotNull(kind, prefs.getString("last_arch", null), if (hasMetaSaved) "metadata ✓" else "no metadata yet")
    var continueRef: View? = null
    val continueCard = if (st.patcher == null && !lastUri.isNullOrEmpty()) card(
        label("Continue where you left off", cPrimary()),
        LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            addView(TextView(context).apply {
                text = "🎮"; textSize = 22f; gravity = Gravity.CENTER
                background = GradientDrawable().apply { cornerRadius = dp(Ui.R_FIELD).toFloat(); setColor((cPrimary() and 0x00FFFFFF) or 0x26000000) }
            }, LinearLayout.LayoutParams(dp(48), dp(48)).apply { marginEnd = dp(12) })
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                addView(TextView(context).apply {
                    text = shortGame; typeface = fontTitle(); textSize = 16f; setTextColor(cOnSurface()); maxLines = 2; ellipsize = TextUtils.TruncateAt.END
                })
                addView(TextView(context).apply {
                    text = facts.joinToString("  ·  "); typeface = fontBody(); textSize = 12.5f; setTextColor(cOnVariant()); setPadding(0, dp(2), 0, 0)
                })
            }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        }.top(8),
        row(
            btn("Continue", 0) {
                try { restoreLastMetadata(); loadSource(Uri.parse(lastUri)) } catch (e: Exception) { toast("That file is gone — pick it again") }
            },
            btn("Clear", 2) { forgetLastGame(); continueRef?.visibility = View.GONE }
        ).top(12)).also { continueRef = it } else null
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
    if (!prefs.getBoolean("tips_seen", false)) startViews.add(tipsCard())
    if (continueCard != null) startViews.add(continueCard)
    startViews.add(apkCard)
    startViews.add(label("Or import extracted files", cPrimary()))
    startViews.addAll(listOf(libRow, metaRow, importHint, importNote!!, closeFilesBtn!!, infoCard, outputCard, undoCard, backupCard, historyCard))
    return page(*startViews.toTypedArray())
}

// First-run card: four steps, shown until the person taps "Got it".
internal fun MainActivity.tipsCard(): View {
    lateinit var c: View
    val steps = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    HelpDoc.steps.forEachIndexed { i, t ->
        steps.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(4), 0, dp(4))
            addView(TextView(context).apply {
                text = "${i + 1}"; gravity = Gravity.CENTER; typeface = fontTitle(); textSize = 12f; setTextColor(cPrimary())
                background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor((cPrimary() and 0x00FFFFFF) or 0x26000000) }
            }, LinearLayout.LayoutParams(dp(24), dp(24)).apply { marginEnd = dp(10); topMargin = dp(1) })
            addView(hint(t).apply { setTextColor(cOnSurface()) }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        })
    }
    c = card(
        title("Welcome to Il2Patch"),
        subtitle("Four steps. You can open this again under Settings → Help & FAQ."),
        steps.top(8),
        row(btn("Got it", 0) { prefs.edit().putBoolean("tips_seen", true).apply(); c.visibility = View.GONE },
            btn("Open help", 2) { showHelp() }).top(10))
    return c
}

// Summary under Analyze: ONE line only — "Finished Analysing: N suggestions".
// Shorter than "Finished Analysing (N suggestions)" — no parentheses, no trailing
// sentence — so it fits one row inside the card even at 4-digit counts.
// Per-category counts already live inside the chips ("Resources • 12"), so the
// old "Found 114 resources, 400 ads, ..." wall is gone.
internal fun MainActivity.summaryLine(): String {
    if (st.dump == null) return "Nothing analysed yet."
    return "Finished Analysing: ${st.suggestions.size} suggestions"
}

// Technical details as a tidy table: labelled summary rows, an assemblies list (problems first), notes.
internal fun MainActivity.showTech(raw: String) {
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

internal fun MainActivity.doAnalyze() {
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
    if (analyzeBarReady) analyzeBar.visibility = View.VISIBLE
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
            an.analyze { if (cancelAnalyze) throw AnalyzeCancelled(); setStatus(it); ui { if (analyzing) sumText.text = it } }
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
        } finally { analyzing = false; PatchService.stop(this); ui { if (cancelAnalyzeBtnReady) cancelAnalyzeBtn.visibility = View.GONE; if (analyzeBarReady) analyzeBar.visibility = View.GONE } }
    }
}
