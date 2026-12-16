package app.il2patch

import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.google.android.material.R as MR
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar

// Find tab: suggestions list, search, filters, cards and patch-all actions.
// These are extension functions of MainActivity: same code as before, moved out of the 3,000-line class.

internal fun MainActivity.hintTier(s: Suggestion): Int {
    val m = (s.cls + "." + s.method).lowercase()
    if (m.contains("save") || m.contains("verify") || m.contains("purchase") || m.contains("check") || s.category == "Save" || s.category == "Settings") return 2 // risky
    if (m.startsWith("get") || m.startsWith("is") || m.startsWith("has") || s.kind == "bool") return 0 // safe getter
    return 1 // powerful setter / action
}

internal fun MainActivity.whyText(s: Suggestion): String {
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
        "Integrity" -> "controls a root / tamper / signature check"
        else -> "controls " + s.category.lowercase()
    }
    return when (tier) {
        0 -> "Safe: $what. Patching its return value usually just works."
        2 -> "Risky: $what. Backup first, test in-game, Undo if it breaks."
        else -> "Powerful: $what. Test in-game, Undo if it breaks."
    }
}

internal fun MainActivity.markPatched(s: Suggestion) { patchedKeys.add(sugKey(s)); patchedRvas.add(s.rva); appliedSugs[sugKey(s)] = s }

internal fun MainActivity.clearPatched() { patchedKeys.clear(); patchedRvas.clear(); appliedSugs.clear() }

internal fun MainActivity.isUiClass(s: Suggestion): Boolean =
    s.cls.contains("Btn", ignoreCase = true) || s.cls.contains("View", ignoreCase = true)

// Cats visible for the current group: All -> all 20, otherwise that group's cats.
internal fun MainActivity.groupCats(): List<String> = if (selectedGroup == "All") cats else chipGroups[selectedGroup] ?: cats

/** Counts and "Showing N of M" only mean something after Analyse has run. */
internal fun MainActivity.analysed(): Boolean = st.dump != null

internal fun MainActivity.categoryNameOf(display: String): String = display.substringBefore(" • ").trim()

// Closed-pill summary: "⭐ Favorites" | "All categories • N" | "Resources • 69" |
// "Resources, Ads • 283" | "Resources + 2 more • 400"
internal fun MainActivity.categoryDisplay(): String {
    if (showFavsOnly) return "⭐ Favorites"
    val total = st.suggestions.size
    val chosen = selectedCats.filter { it in groupCats() }
    val ok = analysed()
    if (chosen.isEmpty() || chosen.size >= groupCats().size) return if (ok) "All categories • $total" else "All categories"
    val n = st.suggestions.count { it.category in chosen }
    val tail = if (ok) " • $n" else ""
    return if (chosen.size == 1) "${chosen[0]}$tail"
    else if (chosen.size == 2) "${chosen[0]}, ${chosen[1]}$tail"
    else "${chosen[0]} + ${chosen.size - 1} more$tail"
}

// Category picker: same styled bottom sheet as the other dropdowns, but with
// CHECKBOXES — tapping a row toggles it and STAYS OPEN, so you can tick
// several categories. Done applies, All ticks/unticks everything.
internal fun MainActivity.showMultiCategoryDialog() {
    val dlg = android.app.Dialog(this)
    val chosen = (if (showFavsOnly) emptySet() else selectedCats.filter { it in groupCats() }).toMutableSet()
    var favs = showFavsOnly
    val outer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(10), 0, dp(10), dp(10)) }
    val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(10), dp(8), dp(10), dp(12)) }
    col.background = GradientDrawable().apply { setColor(cCardBg()); cornerRadius = dp(24).toFloat(); setStroke(dp(1), cBorder()) }
    outer.addView(col, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
    col.addView(View(this).apply { background = GradientDrawable().apply { setColor(cBorder()); cornerRadius = dp(2).toFloat() } },
        LinearLayout.LayoutParams(dp(36), dp(4)).apply { gravity = Gravity.CENTER_HORIZONTAL; bottomMargin = dp(8) })
    val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(12), dp(4), dp(12), dp(8)) }
    head.addView(TextView(this).apply { text = "CATEGORY"; textSize = 11f; letterSpacing = 0.12f; typeface = fontTitle(); setTextColor(cPrimary()) }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
    head.addView(TextView(this).apply { text = "none ticked = all"; textSize = 11f; typeface = fontMono(); setTextColor(cOnVariant()) })
    col.addView(head)
    val bulk = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(dp(4), 0, dp(4), dp(8)) }
    col.addView(bulk, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
    val scroll = android.widget.ScrollView(this)
    val listCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    val rows = ArrayList<() -> Unit>()
    fun addRow(label: String, isSel: () -> Boolean, onTap: () -> Unit) {
        val (name, count) = splitCount(label)
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(12), 0, dp(12), 0); minimumHeight = dp(50) }
        val box = TextView(this).apply { textSize = 13f; typeface = fontTitle(); gravity = Gravity.CENTER }
        val tv = TextView(this).apply { text = name; textSize = 15f; typeface = fontBodyMedium(); maxLines = 2 }
        val cnt = TextView(this).apply { textSize = 12f; typeface = fontMono(); setPadding(dp(9), dp(2), dp(9), dp(2)) }
        fun paint() {
            val sel = isSel()
            box.text = if (sel) "✓" else ""
            box.setTextColor(primaryText())
            box.background = if (sel) GradientDrawable().apply { setColor(primaryFill()); cornerRadius = dp(7).toFloat() }
                else GradientDrawable().apply { setColor(android.graphics.Color.TRANSPARENT); cornerRadius = dp(7).toFloat(); setStroke(dp(2), if (pal() == null && isNight()) 0xFF6A6A6A.toInt() else cBorder()) }
            tv.setTextColor(if (sel) cPrimary() else cOnSurface())
            cnt.setTextColor(if (sel) cPrimary() else cOnVariant())
            cnt.background = GradientDrawable().apply { setColor(cSubtleFill()); cornerRadius = dp(10).toFloat() }
            row.background = if (sel) GradientDrawable().apply { setColor(cPrimaryContainer()); cornerRadius = dp(Ui.R_FIELD).toFloat() } else null
        }
        paint(); rows.add(::paint)
        row.addView(box, LinearLayout.LayoutParams(dp(22), dp(22)).apply { marginEnd = dp(12) })
        row.addView(tv, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        if (count != null) { cnt.text = count; row.addView(cnt, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginStart = dp(8) }) }
        row.setOnClickListener { onTap(); rows.forEach { it() } }
        listCol.addView(row, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { bottomMargin = dp(2) })
    }
    addRow("⭐ Favorites", { favs }, { favs = !favs; if (favs) chosen.clear() })
    groupCats().forEach { c ->
        val n = st.suggestions.count { it.category == c }
        addRow(if (analysed()) "$c • $n" else c, { !favs && c in chosen }, { favs = false; if (c in chosen) chosen.remove(c) else chosen.add(c) })
    }
    bulk.addView(compactBtn("Check all", 2) { favs = false; chosen.clear(); chosen.addAll(groupCats()); rows.forEach { it() } },
        LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { marginEnd = dp(4) })
    bulk.addView(compactBtn("Uncheck all", 2) { favs = false; chosen.clear(); rows.forEach { it() } },
        LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { marginStart = dp(4) })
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
    dlg.setContentView(outer)
    dlg.window?.let { w -> w.setBackgroundDrawableResource(android.R.color.transparent); w.setLayout(android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.WRAP_CONTENT); w.setGravity(Gravity.BOTTOM) }
    dlg.show()
}

// Demo "Showing N of M" line: bold, N in lavender.
internal fun MainActivity.updateShowingLine(shown: Int, total: Int) {
    if (!showingTextReady) return
    showingText.visibility = if (analysed()) View.VISIBLE else View.GONE // hidden until Analyse has run
    val full = "Showing $shown of $total"
    val span = android.text.SpannableString(full)
    val start = "Showing ".length; val end = start + shown.toString().length
    span.setSpan(android.text.style.ForegroundColorSpan(cPrimary()), start, end, android.text.Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
    span.setSpan(android.text.style.StyleSpan(android.graphics.Typeface.BOLD), 0, full.length, android.text.Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
    showingText.text = span
}

// ================= ALL-12 FEATURES helpers =================
internal fun MainActivity.sugKey(s: Suggestion) = s.cls + "." + s.method + "@0x" + "%X".format(s.rva)

internal fun MainActivity.favKeys(): MutableSet<String> =
    (prefs.getString("favs", "") ?: "").split("|||").filter { it.isNotEmpty() }.toMutableSet()

internal fun MainActivity.saveFavs(keys: Set<String>) { prefs.edit().putString("favs", keys.joinToString("|||")).apply() }

// 9. Patch every checked suggestion in Find, one after another.
internal fun MainActivity.patchSelected() {
    val p = st.patcher ?: return toast("Open a file first")
    val chosen = st.suggestions.filter { sugKey(it) in selectedKeys }
    if (chosen.isEmpty()) return toast("Tick some suggestions first")
    val auto = autoSwitch.isChecked
    bg {
        var done = 0
        for (s in chosen) {
            try {
                val off = toFileOffset(s.rva, true) ?: continue
                val data = Asm.assemble(s.patch(), is64(), thumbFor(s.rva, true))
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

internal fun MainActivity.findPage(): ScrollView {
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
    analyzeBar = com.google.android.material.progressindicator.LinearProgressIndicator(this).apply {
        isIndeterminate = true; visibility = View.GONE
        setIndicatorColor(primaryFill()); trackColor = cBorder(); trackThickness = dp(6); trackCornerRadius = dp(3)
    }
    val run = card(
        title("Analyse"),
        subtitle("Finds the methods that control gems, coins, ads, premium and more. Names are hints — always test in-game."),
        row(btn("Analyse", 0) { doAnalyze() }, cancelAnalyzeBtn).top(12), analyzeBar.top(12), sumText.top(10),
        techBtn!!.top(8), techBox.top(8))
    // GROUP / CATEGORY / FILTER are DROPDOWNS in ONE card, identical to the live demo.
    selectedCats.clear(); selectedCats.addAll(groupCats()) // default: all categories of the group
    val groupNames = listOf("All") + chipGroups.keys.toList()
    val groupView = dropdownField("Group", "All groups — includes Unlocks & Timers.", selectedGroup,
        { groupNames },
        { g -> selectedGroup = g; showFavsOnly = false; selectedCats.clear(); selectedCats.addAll(groupCats()); selectedCategoryDisplay = categoryDisplay(); refreshCatChipLabels(); sugLimit = 25; renderSuggestions() },
        { v -> groupDropdownValue = v }, { h -> groupHelperText = h }, showHelper = false)
    val categoryView = dropdownField("Category", "Tick one or several categories • Favorites is always available.", selectedCategoryDisplay,
        { listOf("⭐ Favorites") + groupCats().map { c -> if (analysed()) "$c • ${st.suggestions.count { it.category == c }}" else c } },
        { /* single-pick path unused — the multi dialog below owns picking */ },
        { v -> categoryDropdownValue = v }, { h -> categoryHelperText = h },
        onOpen = { showMultiCategoryDialog() }, showHelper = false)
    val filterView = dropdownField("Filter", "", listOf("All", "Patched", "New")[findFilterMode.coerceIn(0, 2)] + (if (analysed()) " (${st.suggestions.size})" else ""),
        { val total = st.suggestions.size; val p = st.suggestions.count { sugKey(it) in patchedKeys || it.rva in patchedRvas }
          if (analysed()) listOf("All ($total)", "Patched ($p)", "New (${total - p})") else listOf("All", "Patched", "New") },
        { picked ->
            findFilterMode = when { picked.startsWith("Patched") -> 1; picked.startsWith("New") -> 2; else -> 0 }
            sugLimit = 25; renderSuggestions()
        },
        { v -> filterDropdownValue = v }, showHelper = false)
    val sortNames = listOf("By category", "Best match first", "Name A–Z", "Address")
    val sortView = dropdownField("Sort", "", sortNames[findSortMode.coerceIn(0, 3)],
        { sortNames },
        { picked -> findSortMode = sortNames.indexOf(picked).coerceAtLeast(0); sugLimit = 25; renderSuggestions() },
        { v -> sortDropdownValue = v }, showHelper = false)
    // Search history as a pill dropdown (demo: "🕘 Search history ⌄") — now with
    // its own "SEARCH HISTORY" label above the pill, same lavender caps style
    // as Group / Category / Filter, so it reads as a fourth dropdown, not a stray button.
    val historyPill = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(16), 0, dp(14), 0) }
    historyPill.background = fieldBoxDrawable()
    historyPill.layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, dp(52)).apply { topMargin = dp(8) } // sits right under the search box, same height
    val historyPillLabel = TextView(this).apply { text = "🕘  Search history"; textSize = 15f; typeface = fontBodyMedium(); setTextColor(cOnSurface()) }
    val historyChev = TextView(this).apply { text = "⌄"; textSize = 18f; typeface = fontTitle(); setTextColor(cPrimary()); setPadding(dp(8), 0, 0, dp(4)) }
    historyPill.addView(historyPillLabel, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)); historyPill.addView(historyChev)
    historyPill.setOnClickListener {
        val h = (prefs.getString("search_history", "") ?: "").split("|||").filter { it.isNotEmpty() }
        if (h.isEmpty()) toast("No searches yet")
        else showDropdownDialog("Recent searches", h, "", "Clear history", { prefs.edit().remove("search_history").apply(); toast("Search history cleared") }) { picked ->
            filterField.text = picked; sugLimit = 25; renderSuggestions()
        }
    }
    val filtersCard = card(groupView, categoryView, filterView, sortView)
    showingText = TextView(this).apply { visibility = View.GONE; text = "Showing 0 of 0"; textSize = 15f; typeface = fontTitle(); setTextColor(cOnSurface()); setPadding(dp(4), dp(8), 0, dp(4)) }
    // Search box: the explanation now lives ABOVE the box as its label, replacing
    // the old "SEARCH SUGGESTIONS" label — no helper text under the box anymore,
    // so the box sits straight above "Showing N of M". Field helper = null.
    filterField = newField("Search suggestions...", 1, false, null)
    // Same look as the Search history / Group fields: outlined, 14dp corners, no fill.
    filterField.layout.apply {
        setBoxCornerRadii(dp(Ui.R_FIELD).toFloat(), dp(Ui.R_FIELD).toFloat(), dp(Ui.R_FIELD).toFloat(), dp(Ui.R_FIELD).toFloat())
        boxBackgroundColor = android.graphics.Color.TRANSPARENT
        setBoxStrokeColor(cFieldStroke())
    }
    sugList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    emptyCard = LinearLayout(this).apply { layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(8); bottomMargin = dp(8) } }
    fillEmptyState(emptyCard, "🔍", "No suggestions yet", "Load a game on Start, then tap Analyse.", "Go to Start", { go(0) })
    moreBtn = btn("Show more", 2) { sugLimit += 25; renderSuggestions() }
    moreBtn.visibility = View.GONE
    // 9. Patch every ticked suggestion in one go. 6. Recently patched, one tap to reuse.
    patchSelectedBtn = btn("Patch selected", 2) { patchSelected() }
    recentList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    val profCard = card(
        title("Smart profiles"),
        subtitle("Save what you patched by function name. After a game update, run Analyse and apply it again; addresses are found automatically."),
        row(btn("Save", 2) { saveSmartProfile() }, btn("Apply", 2) { applySmartProfile() }),
        row(btn("Export", 2) { exportSmartProfile() }, btn("Import", 2) { pickText(MainActivity.REQ_IMPORT_SMART) }).top(4))
    val exp = card(
        title("Export"),
        subtitle("Save results as JSON so you can share them, compare two versions of a game, or keep a backup of what you found."),
        row(btn("Suggestions", 2) { exportSuggestions() }.apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END }, btn("Everything", 2) { exportJson() }.apply { maxLines = 1 }),
        row(btn("Suggestions .cs", 2) { exportCs(true) }.apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END }, btn("Everything .cs", 2) { exportCs(false) }.apply { maxLines = 1 }).top(4))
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
        emptyCard, sugList.top(0), moreBtn.top(4),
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

internal fun MainActivity.catColor(c: String): Int = Hints.colorFor(c)

internal fun MainActivity.catEmoji(c: String): String = Hints.emojiFor(c)

internal fun MainActivity.effectText(s: Suggestion): String = when (s.kind) {
    "bool" -> "Always returns " + s.value
    else -> "Always returns " + s.value + " (" + s.kind + ")"
}

internal fun MainActivity.suggestionCard(s: Suggestion, favs: Set<String> = favKeys()): View {
    val col = catColor(s.category)
    val key = sugKey(s)
    val patched = key in patchedKeys || s.rva in patchedRvas
    val tier = hintTier(s)
    val tierColor = when (tier) { 0 -> cSuccess(); 2 -> cError(); else -> cWarning() }
    val tierLabel = when (tier) { 0 -> "Safe · try first"; 2 -> "Risky · back up first"; else -> "Powerful · test in game" }

    // ---- header: [tick] [category] [✓ Patched] ......... RVA  ☆
    val check = CheckBox(this).apply {
        isChecked = key in selectedKeys
        contentDescription = "Select ${s.cls}.${s.method}"
        minimumWidth = dp(44); minimumHeight = dp(48); setPadding(0, 0, 0, 0); scaleX = 0.85f; scaleY = 0.85f
        setOnCheckedChangeListener { _, c -> if (c) selectedKeys.add(key) else selectedKeys.remove(key); refreshPatchSelectedBtn() }
    }
    val pill = tv("${catEmoji(s.category)}  ${s.category.uppercase()}" + if (isUiClass(s)) " • UI" else "", MR.style.TextAppearance_Material3_LabelSmall).apply {
        typeface = fontTitle(); letterSpacing = 0.08f; setTextColor(col.toInt())
        background = GradientDrawable().apply { setColor((col and 0x00FFFFFF) or 0x26000000); cornerRadius = dp(8).toFloat() }
        setPadding(dp(8), dp(2), dp(8), dp(2))
    }
    val star = TextView(this).apply {
        text = if (key in favs) "★" else "☆"; textSize = 20f; setTextColor(if (key in favs) cWarning() else cOnVariant())
        setPadding(dp(10), dp(8), dp(4), dp(8)); minimumWidth = dp(48); minimumHeight = dp(48); gravity = Gravity.CENTER
        contentDescription = if (key in favs) "Remove from favorites" else "Add to favorites"
        setOnClickListener {
            val f2 = favKeys(); if (key in f2) f2.remove(key) else f2.add(key); saveFavs(f2)
            renderSuggestions(); toast(if (key in f2) "Added to Favorites" else "Removed from Favorites")
        }
    }
    val top = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        addView(check, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginEnd = dp(4) })
        addView(pill)
        if (patched) addView(TextView(context).apply {
            text = "✓ PATCHED"; typeface = fontTitle(); textSize = 10.5f; letterSpacing = 0.06f; setTextColor(cSuccess()); setPadding(dp(8), dp(2), dp(8), dp(2))
            background = GradientDrawable().apply { setColor((cSuccess() and 0x00FFFFFF) or 0x26000000); cornerRadius = dp(8).toFloat() }
        }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginStart = dp(6) })
        addView(View(context), LinearLayout.LayoutParams(0, 1, 1f))
        addView(hint("0x%X".format(s.rva)).apply { typeface = fontMono() })
        addView(star)
    }

    // ---- title: readable method name, owner + return type underneath
    val nm = SugText.name(s.cls, s.method)
    val titleV = TextView(this).apply {
        text = nm.title; typeface = Typeface.create(fontMono(), Typeface.BOLD); textSize = 15f; setTextColor(cOnSurface()); setPadding(0, dp(10), 0, 0)
    }
    val owner = if (nm.badge != null) (nm.badge + if (nm.owner.isNotEmpty()) " in " + nm.owner else "") else nm.owner
    val sub = listOf(owner, "returns " + s.ret).filter { it.isNotBlank() }.joinToString("  ·  ")
    val subV = hint(sub).apply { setPadding(0, dp(2), 0, 0) }
    val noteV = if (s.note.isNotBlank()) hint(s.note).apply { setPadding(0, dp(2), 0, 0) } else null

    // ---- result box: what the patch does
    val (eMain, eUnit) = SugText.effect(s.kind, s.value)
    val box = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(12), dp(9), dp(12), dp(9))
        background = GradientDrawable().apply { setColor((cSuccess() and 0x00FFFFFF) or 0x14000000); cornerRadius = dp(Ui.R_CONTROL).toFloat(); setStroke(dp(1), (cSuccess() and 0x00FFFFFF) or 0x66000000) }
        addView(TextView(context).apply { text = "▶"; textSize = 10f; setTextColor(cSuccess()) }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginEnd = dp(8) })
        addView(TextView(context).apply { text = eMain; typeface = fontMono(); textSize = 13.5f; setTextColor(cSuccess()) })
        if (eUnit != null) addView(TextView(context).apply { text = eUnit; typeface = fontMono(); textSize = 12f; setTextColor(cOnVariant()) }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginStart = dp(8) })
    }

    // ---- risk row: ● Powerful · test in game ........ Details ▾ (the long explanation is hidden until asked for)
    val why = hint(whyText(s)).apply { visibility = View.GONE; setPadding(dp(2), dp(4), 0, 0) }
    val details = TextView(this).apply { text = "Details ▾"; textSize = 12f; typeface = fontBodyMedium(); setTextColor(cPrimary()); setPadding(dp(8), dp(6), 0, dp(6)) }
    // "Current code": the first instructions of the function as they are in the file right now
    // (after a patch it shows the new code). Read only when the card is opened.
    val code = TextView(this).apply {
        visibility = View.GONE; typeface = fontMono(); textSize = 11.5f; setTextColor(cOnSurface()); setPadding(dp(10), dp(8), dp(10), dp(8))
        background = outlineDrawable(Ui.R_SMALL)
    }
    details.setOnClickListener {
        val open = why.visibility != View.VISIBLE
        why.visibility = if (open) View.VISIBLE else View.GONE
        if (open && code.text.isEmpty()) {
            val p = st.patcher
            val bytes = try { p?.read(s.fileOff, 16) } catch (e: Exception) { null }
            code.text = if (bytes == null || bytes.isEmpty()) "Code preview not available."
                else "CURRENT CODE\n" + Disasm.listing(bytes, s.rva, 4, is64()) + afterPatchListing(s)
        }
        code.visibility = if (open && code.text.isNotEmpty()) View.VISIBLE else View.GONE
        details.text = if (open) "Details ▴" else "Details ▾"
    }
    val risk = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(8), 0, 0)
        addView(TextView(context).apply { text = "●  " + tierLabel.uppercase(); typeface = fontTitle(); textSize = 11f; letterSpacing = 0.04f; setTextColor(tierColor) })
        addView(View(context), LinearLayout.LayoutParams(0, 1, 1f))
        addView(details)
    }

    // ---- actions: [copy] [edit] [ Apply fix | Undo ]
    fun iconBtn(glyph: String, desc: String, f: () -> Unit) = MaterialButton(this, null, MR.attr.materialButtonOutlinedStyle).apply {
        text = glyph; textSize = 15f; contentDescription = desc; isAllCaps = false
        minimumWidth = 0; minWidth = 0; insetTop = 0; insetBottom = 0; setPadding(0, 0, 0, 0); cornerRadius = dp(Ui.R_CONTROL)
        setOnClickListener { f() }
    }
    val copy = iconBtn("📋", "Copy patch line") { copyText("patch", "0x%X  %s.%s  %s".format(s.rva, s.cls, s.method, s.patch())) }
    val edit = iconBtn("✏️", "Edit in the Patch tab") { applySuggestion(s) }
    val inspect = iconBtn("🔬", "Inspect code") { openInspector(s.rva) }
    lateinit var ap: MaterialButton
    if (patched) {
        ap = compactBtn("Undo", 2) {
            val off = toFileOffset(s.rva, true)
            val e = if (off == null) null else history.lastOrNull { it.off == off }
            if (e == null) toast("Not found in this session's history. Use Start → Undo.")
            else { patchedKeys.remove(key); patchedRvas.remove(s.rva); appliedSugs.remove(key); undoHistoryEntry(e) }
        }
    } else ap = compactBtn("Apply fix", 0) { quickApply(s) { ap.text = "Applied ✓" } }
    ap.textSize = 13.5f; ap.cornerRadius = dp(Ui.R_CONTROL)
    val actions = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(10), 0, 0)
        addView(copy, LinearLayout.LayoutParams(dp(44), dp(44)))
        addView(edit, LinearLayout.LayoutParams(dp(44), dp(44)).apply { marginStart = dp(8) })
        addView(inspect, LinearLayout.LayoutParams(dp(44), dp(44)).apply { marginStart = dp(8) })
        addView(ap, LinearLayout.LayoutParams(0, dp(44), 1f).apply { marginStart = dp(8) })
    }

    val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    body.addView(top); body.addView(titleV); body.addView(subV); noteV?.let { body.addView(it) }
    body.addView(box, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(10) })
    body.addView(risk); body.addView(why); body.addView(code, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(6) }); body.addView(actions)
    return accentCard(tierColor, body)
}

/** Signature of a card: cards with the same one are "similar" and long runs of them are folded. */
internal fun MainActivity.sugSignature(s: Suggestion): String = "${s.category}|${hintTier(s)}|${s.kind}|${s.value}|${s.note}"

internal fun MainActivity.saveSearchHistory() {
    val q = filterField.text.trim(); if (q.length < 2) return
    val h = (prefs.getString("search_history", "") ?: "").split("|||").filter { it.isNotEmpty() && it != q }
    prefs.edit().putString("search_history", (listOf(q) + h).take(10).joinToString("|||")).apply()
}

internal fun MainActivity.refreshCatChipLabels() {
    // Demo: dropdown values + helper lines update on every render.
    if (!categoryDropdownValueReady) return
    val counts = HashMap<String, Int>()
    for (s in st.suggestions) { val c = s.category; counts[c] = (counts[c] ?: 0) + 1 }
    // Keep the ticked set, dropping any category the current group no longer
    // offers (e.g. group changed) — never fall back to a single category.
    // System is LAST in the All group, so it sits at the bottom of the picker;
    // scroll the picker to the end to tick it.
    if (!showFavsOnly) { selectedCats.retainAll(groupCats()); if (selectedCats.isEmpty()) selectedCats.addAll(groupCats()) }
    selectedCategoryDisplay = categoryDisplay()
    if (categoryDropdownValue.text.toString() != selectedCategoryDisplay) categoryDropdownValue.text = selectedCategoryDisplay
    if (groupDropdownValueReady && groupDropdownValue.text.toString() != selectedGroup) groupDropdownValue.text = selectedGroup
    if (filterDropdownValueReady) {
        val total = st.suggestions.size
        val p = st.suggestions.count { sugKey(it) in patchedKeys || it.rva in patchedRvas }
        val fName = if (!analysed()) listOf("All", "Patched", "New")[findFilterMode.coerceIn(0, 2)]
            else when (findFilterMode) { 1 -> "Patched ($p)"; 2 -> "New (${total - p})"; else -> "All ($total)" }
        if (filterDropdownValue.text.toString() != fName) filterDropdownValue.text = fName
    }
    if (groupHelperTextReady) groupHelperText.text = if (selectedGroup == "All") "All groups — includes Unlocks & Timers." else "Group: $selectedGroup — ${groupCats().size} categories."
    if (categoryHelperTextReady) categoryHelperText.text = "${groupCats().size} categories in this group • tick one or several • Favorites is always available."
}

internal fun MainActivity.updateSelBar() {
    if (!selBarReady) return
    selBarText.text = "${selectedKeys.size} selected"
    selBar.visibility = if (selectedKeys.isNotEmpty() && curPage == 1) View.VISIBLE else View.GONE
    // The floating "N selected" bar covers the bottom of the list; give the list room for it only while it shows.
    (pages.getOrNull(1) as? android.widget.ScrollView)?.getChildAt(0)?.let { c ->
        val want = if (selBar.visibility == View.VISIBLE) dp(84) else dp(20)
        if (c.paddingBottom != want) c.setPadding(c.paddingLeft, c.paddingTop, c.paddingRight, want)
    }
}

internal fun MainActivity.refreshPatchSelectedBtn() {
    updateSelBar()
    if (!patchSelectedBtnReady) return
    patchSelectedBtn.text = if (selectedKeys.isEmpty()) "Patch selected" else "Patch selected (${selectedKeys.size})"
}

internal fun MainActivity.paintFilterButtons() {
    // All / Patched / New is a dropdown now; void functions are never suggested.
}

internal fun MainActivity.renderSuggestions() {
    if (!sugListReady) return
    paintFilterButtons()
    // Dropdowns stay as picked — nothing to show/hide per render.
    refreshCatChipLabels()
    sugList.removeAllViews()
    val favs = favKeys() // parsed ONCE per render, shared by filter + all cards
    val list = filteredSuggestions(favs = favs)
    updateShowingLine(list.take(sugLimit).size, list.size)
    if (list.isEmpty()) {
        when {
            st.dump == null -> if (st.patcher == null) fillEmptyState(emptyCard, "🔍", "No suggestions yet", "Load a game on Start, then tap Analyse.", "Go to Start", { go(0) })
                else fillEmptyState(emptyCard, "🔍", "Ready to analyse", "Tap Analyse at the top of this tab to find gems, ads and premium functions.")
            st.suggestions.isEmpty() -> fillEmptyState(emptyCard, "🤷", "Nothing found", "No functions with matching names were found in this game. Try the Patch tab with an address.")
            showFavsOnly -> fillEmptyState(emptyCard, "⭐", "No favorites yet", "Tap the star on a card to keep it here.")
            filterField.text.trim().isNotEmpty() -> fillEmptyState(emptyCard, "🔎", "No matches", "Nothing matches \"${filterField.text.trim()}\". Clear the search to see everything.", "Clear search", { filterField.text = ""; sugLimit = 25; renderSuggestions() })
            findFilterMode == 1 -> fillEmptyState(emptyCard, "🩹", "Nothing patched yet", "Patch something and it shows here.")
            findFilterMode == 2 -> fillEmptyState(emptyCard, "✅", "Nothing new", "Everything here is already patched.")
            else -> fillEmptyState(emptyCard, "🧰", "No matches", "Change the group, category or filter.")
        }
        emptyCard.visibility = View.VISIBLE; moreBtn.visibility = View.GONE
        // Nothing to patch yet — hide the action buttons instead of leaving
        // tappable buttons that do nothing (same rule as Clear history).
        if (patchSelectedBtnReady) patchSelectedBtn.visibility = View.GONE
        if (patchAllBtnReady) patchAllBtn.visibility = View.GONE
        if (addBatchBtnReady) addBatchBtn.visibility = View.GONE
        if (techDetailsBtnReady) techDetailsBtn.visibility = if (st.dump == null) View.GONE else View.VISIBLE
        return
    }
    emptyCard.visibility = View.GONE
    if (patchSelectedBtnReady) patchSelectedBtn.visibility = View.VISIBLE
    if (patchAllBtnReady) patchAllBtn.visibility = View.VISIBLE
    if (addBatchBtnReady) addBatchBtn.visibility = View.VISIBLE
    if (techDetailsBtnReady) techDetailsBtn.visibility = View.VISIBLE
    val shown = list.take(sugLimit)
    // Long runs of near-identical cards (same category, risk, value and note) fold: first 3 stay, the rest sit behind one row.
    val runs = SugFold.runs(shown.map { sugSignature(it) })
    var added = 0
    shown.forEachIndexed { i, s ->
        val run = runs.firstOrNull { i >= it.start && i < it.start + it.count }
        val folded = run != null && run.key !in expandedGroups && i >= run.start + 3
        if (run != null && i == run.start + 3 && run.key !in expandedGroups) sugList.addView(foldRow(run, shown[i]))
        if (!folded) { val c = suggestionCard(s, favs); sugList.addView(c); if (added < 10) c.enter(added * 30L); added++ }
    }
    if (list.size > sugLimit) { moreBtn.text = "Show more (" + (list.size - sugLimit) + " left)"; moreBtn.visibility = View.VISIBLE }
    else moreBtn.visibility = View.GONE
    refreshPatchSelectedBtn()
}

// One method = one card. The analyzer emits one Suggestion per keyword match,
// so get_QuestFocusGroupChangeAllowed matched BOTH Bars and Daily and showed twice
// with the same RVA 0x225C6E0. First occurrence wins (Bars sorts before Daily).

/** "▸ 9 more similar" row that opens a folded run of cards. */
internal fun MainActivity.foldRow(run: SugFold.Run, sample: Suggestion): View = TextView(this).apply {
    val hidden = run.count - 3
    text = "▸  $hidden more similar  ·  ${sample.category}, " + SugText.effect(sample.kind, sample.value).first.lowercase()
    typeface = fontBodyMedium(); textSize = 13f; setTextColor(cPrimary()); gravity = Gravity.CENTER
    setPadding(dp(14), dp(14), dp(14), dp(14)); background = outlineDrawable(Ui.R_FIELD)
    isClickable = true; isFocusable = true
    layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { bottomMargin = dp(12) }
    setOnClickListener { expandedGroups.add(run.key); renderSuggestions() }
}

internal fun MainActivity.dedupByRva(list: List<Suggestion>): List<Suggestion> = list.distinctBy { it.rva }

internal fun MainActivity.filteredSuggestions(cat: String? = null, favs: Set<String> = favKeys()): List<Suggestion> {
    val query = SmartProfile.Query.parse(filterField.text.trim())
    val q = if (query.isEmpty) "" else "x"
    // 4. Typing a name searches ALL categories — a name search should never be
    //    hidden because its category chip is off. 5. Favorites also ignores chips.
    val ignoreCats = q.isNotEmpty() || showFavsOnly
    // Defensive: empty selectedCats (e.g. render fired mid-rebuild) must NOT
    // filter everything out — chips default to all-checked, so empty means "all".
    val activeCats = if (selectedCats.isEmpty()) cats.toSet() else selectedCats
    if (hayList !== st.suggestions) { hayMap.clear(); hayList = st.suggestions }
    return st.suggestions.filter {
        (it.ret != "void") && // void functions are never suggested, anywhere
            (ignoreCats || (if (cat == null) it.category in activeCats else it.category == cat)) &&
            (showFavsOnly.not() || sugKey(it) in favs) &&
            (q.isEmpty() || run {
                val rvaHex = "%X".format(it.rva).lowercase()
                val hay = hayMap.getOrPut(it) {
                    (it.cls + "." + it.method + " " + it.category + " " + it.kind + " " + it.value + " " + it.ret + " " +
                        whyText(it) + " " + (it.note ?: "")).lowercase()
                }
                query.matches(hay, rvaHex)
            }) &&
            (findFilterMode == 0 || (findFilterMode == 1 && (sugKey(it) in patchedKeys || it.rva in patchedRvas)) || (findFilterMode == 2 && sugKey(it) !in patchedKeys && it.rva !in patchedRvas))
    }.distinctBy { it.rva } // safety net: even if a stale list ever contains a dup RVA, render it once
        .let { l ->
            when (findSortMode) {
                1 -> l.sortedWith(compareBy<Suggestion>({ isUiClass(it) }, { -it.score }, { it.cls }, { it.method }))
                2 -> l.sortedWith(compareBy({ it.method.lowercase() }, { it.cls }))
                3 -> l.sortedBy { it.rva }
                else -> l.sortedWith(compareBy({ isUiClass(it) }, { it.category }, { it.cls }, { it.method }))
            }
        }
}

internal fun MainActivity.quickApply(s: Suggestion, done: () -> Unit) {
    val p = st.patcher ?: return toast("Open a file first")
    val off = toFileOffset(s.rva, true) ?: return toast("Address is not inside the file")
    val data = try { Asm.assemble(s.patch(), is64(), thumbFor(s.rva, true)) } catch (e: Exception) { return toast("Value: ${e.message}") }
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

internal fun MainActivity.applySuggestion(s: Suggestion) {
    offsetField.text = "%X".format(s.rva); rvaSwitch.isChecked = true
    val i = types.indexOf(s.kind); if (i >= 0) selectType(i)
    valueField.text = s.value; goPatch(0)
    toast("Filled in ${s.cls}.${s.method}. Change it if you like, then apply.")
}

// 1. NEW: Patch ALL suggestions in one category — category picker, then a CONFIRM
// dialog listing every function first, so nothing is patched blind. Same per-patch
// path as Apply fix (applyOne): history, recent, patched marker, write-through.
internal fun MainActivity.patchAllInCategory() {
    if (st.suggestions.isEmpty()) return toast("Nothing yet. Run Analyse first.")
    if (st.patcher == null) return toast("Open a file first")
    val withCounts = cats.map { c -> c to st.suggestions.count { it.category == c } }.filter { it.second > 0 }
    if (withCounts.isEmpty()) return toast("No patchable suggestions found.")
    themedDialog().setTitle("Patch all in a category")
        .setItems(withCounts.map { "${it.first} • ${it.second}" }.toTypedArray()) { _, i ->
            val (cat, n) = withCounts[i]
            val list = st.suggestions.filter { it.category == cat }
            val preview = list.take(30).joinToString("\n") { "${it.cls}.${it.method}  →  ${it.patch()}" } +
                if (list.size > 30) "\n… and ${list.size - 30} more" else ""
            themedDialog().setTitle("Patch all $n in $cat?")
                .setMessage("Every one of these will be patched:\n\n$preview\n\nIf the game misbehaves, Start → Undo all reverts everything.")
                .setPositiveButton("Patch all ($n)") { _, _ -> applyAllInCategory(list) }
                .setNegativeButton("Cancel", null).show()
        }.setNegativeButton("Cancel", null).show()
}

internal fun MainActivity.applyAllInCategory(list: List<Suggestion>) {
    val p = st.patcher ?: return toast("Open a file first")
    val auto = autoSwitch.isChecked
    bg {
        var applied = 0; var skipped = 0
        for (s in list) {
            val off = toFileOffset(s.rva, true)
            val data = try { Asm.assemble(s.patch(), is64(), thumbFor(s.rva, true)) } catch (_: Exception) { skipped++; continue }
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

internal fun MainActivity.sendToBatch() {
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
    if (list.size > 100) themedDialog().setTitle("Add ${list.size} patches?")
        .setMessage("That is a lot. Narrow it with the search box or Category first, or add them all and delete lines you don't want.")
        .setPositiveButton("Add all") { _, _ -> add() }.setNegativeButton("Cancel", null).show()
    else add()
}

internal fun MainActivity.exportJson() {
    if (st.dump == null) return toast("Run Analyse first")
    createDoc(MainActivity.REQ_SAVE_JSON, "application/json", st.srcName.removeSuffix(".so").removeSuffix(".apk") + "_dump.json")
}

internal fun MainActivity.exportSuggestions() {
    if (st.dump == null || st.suggestions.isEmpty()) return toast("No suggestions to export yet")
    createDoc(MainActivity.REQ_SAVE_SUGG, "application/json", st.srcName.removeSuffix(".so").removeSuffix(".apk") + "_suggestions.json")
}

/** "AFTER YOUR PATCH" lines for the Details box (ARM64 only, where the app can really read the code back). */
internal fun MainActivity.afterPatchListing(s: Suggestion): String {
    if (!is64()) return ""
    return try {
        val nb = Asm.assemble(s.patch(), true)
        "\n\nAFTER YOUR PATCH\n" + Disasm.listing(nb, s.rva, maxOf(1, minOf(nb.size / 4, 6)), true)
    } catch (_: Exception) { "" }
}

/** dump.cs-style export (same layout as Il2CppDumper, methods only). */
internal fun MainActivity.exportCs(onlySuggestions: Boolean) {
    if (st.dump == null) return toast("Run Analyse first")
    if (onlySuggestions && st.suggestions.isEmpty()) return toast("No suggestions to export yet")
    val base = st.srcName.removeSuffix(".so").removeSuffix(".apk")
    createDoc(if (onlySuggestions) MainActivity.REQ_SAVE_SUGG_CS else MainActivity.REQ_SAVE_DUMP_CS, "application/octet-stream", if (onlySuggestions) base + "_suggestions.cs" else "dump.cs")
}
