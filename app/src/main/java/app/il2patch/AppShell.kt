package app.il2patch

import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.LinearLayout
import com.google.android.material.R as MR
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.navigation.NavigationBarView
import com.google.android.material.progressindicator.LinearProgressIndicator

// Top-level UI: header, bottom navigation and page switching.
// These are extension functions of MainActivity: same code as before, moved out of the 3,000-line class.

internal fun MainActivity.buildUi(): View {
    // ONE GemsView for the whole app, created here so it exists before any page.
    gemsView = newGemsView(this)
    val root = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setBackgroundColor(android.graphics.Color.TRANSPARENT) // cBg() lives on the outer frame
    }
    root.addView(header())
    progress = LinearProgressIndicator(this).apply { isIndeterminate = true; visibility = View.INVISIBLE }
    root.addView(progress, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
    offsetField = newField("Function address (hex)", 1, true,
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
            setColor(if (isNightNow()) 0xFF202020.toInt() else 0xF8FFFFFF.toInt())
            cornerRadius = dp(32).toFloat()
            setStroke(dp(1), (cPrimary() and 0x00FFFFFF) or 0x40000000) // faint violet edge instead of a plain grey one
        }
        // A deeper violet pill, a little wider and taller than the default, so the active tab is easy to spot.
        itemActiveIndicatorColor = android.content.res.ColorStateList.valueOf(if (isNightNow()) 0xFF4A3F7A.toInt() else 0xFFDDD3FF.toInt())
        itemActiveIndicatorWidth = dp(72); itemActiveIndicatorHeight = dp(36)
        itemPaddingTop = dp(10); itemPaddingBottom = dp(10)
        // BUG FIX (screenshot): icon and label live on DIFFERENT backgrounds.
        // Icon sits on the lavender pill -> dark icon. Label sits on the dark-gray
        // nav bar -> light-gray label. Using one colour for both made the
        // selected label near-black on dark gray = invisible ("Start").
        val iconSel = if (isNightNow()) 0xFFF1E8FF.toInt() else 0xFF3A33B8.toInt() // bright icon on the violet pill
        val iconUnsel = if (isNightNow()) 0xFFBFBFBF.toInt() else 0xFF5A5A6A.toInt()
        val labelSel = cPrimary() // the active label takes the accent colour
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
            if (i >= 0 && i != curPage) { nav.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK); go(i) }; true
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

internal fun MainActivity.go(i: Int, animate: Boolean = true) {
    val old = curPage; curPage = i
    // Gems: ALL tabs, only the Settings toggle turns them off.
    if (gemsViewReady) {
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

internal fun MainActivity.goPatch(seg: Int) { go(2); selectSeg(seg) }

internal fun MainActivity.showSeg(i: Int) {
    curSeg = i
    sections.forEachIndexed { j, s ->
        if (j == i) { if (s.visibility != View.VISIBLE) { s.visibility = View.VISIBLE; s.enter() } }
        else s.visibility = View.GONE
    }
    targetCard.visibility = if (i == 0 || i == 1) View.VISIBLE else View.GONE
}

internal fun MainActivity.refreshHint() {
    if (!hintTextReady) return
    hintText.text = when {
        st.patcher == null -> "Step 1: open libil2cpp.so or the game's APK."
        st.dump == null -> "Step 2: go to Find and tap Analyse. The app lists functions worth patching."
        else -> "Step 3: in Find, tap Apply fix on a function, then save from this page."
    }
}
