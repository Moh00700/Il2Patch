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
    gemsView.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    val root = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setBackgroundColor(android.graphics.Color.TRANSPARENT) // cBg() lives on the outer frame
    }
    root.addView(header())
    progress = LinearProgressIndicator(this).apply { isIndeterminate = true; visibility = View.INVISIBLE; setIndicatorColor(primaryFill()) }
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
        // Rounded-rectangle bar with a thin grey border; the selected tab gets a wide muted-purple pill.
        val night = isNightNow()
        val pl = pal()
        background = GradientDrawable().apply {
            setColor(pl?.card2 ?: if (night) 0xFF303030.toInt() else 0xF8FFFFFF.toInt())
            cornerRadius = dp(28).toFloat()
            setStroke(dp(1), pl?.border ?: if (night) 0xFF777777.toInt() else 0xFFC9C5D0.toInt())
        }
        itemActiveIndicatorColor = android.content.res.ColorStateList.valueOf(pl?.let { Themes.blend(it.primary, it.card2, 0.3f) } ?: if (night) 0xFF5A5468.toInt() else 0xFFE3DDF5.toInt())
        itemActiveIndicatorWidth = dp(78); itemActiveIndicatorHeight = dp(40)
        itemPaddingTop = dp(10); itemPaddingBottom = dp(10)
        val iconSel = pl?.primary ?: if (night) 0xFFEBDDFF.toInt() else 0xFF3A33B8.toInt()
        val iconUnsel = pl?.onVariant ?: if (night) 0xFFBDBDBD.toInt() else 0xFF5A5A6A.toInt()
        val labelSel = pl?.onSurface ?: if (night) 0xFFFFFFFF.toInt() else 0xFF1C1B1F.toInt()
        val labelUnsel = pl?.onVariant ?: if (night) 0xFFBDBDBD.toInt() else 0xFF5A5A6A.toInt()
        itemIconTintList = android.content.res.ColorStateList(
            arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
            intArrayOf(iconSel, iconUnsel)
        )
        itemTextColor = android.content.res.ColorStateList(
            arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
            intArrayOf(labelSel, labelUnsel)
        )
        itemTextAppearanceActive = MR.style.TextAppearance_Material3_LabelLarge
        itemTextAppearanceInactive = MR.style.TextAppearance_Material3_LabelMedium
        elevation = dp(8).toFloat()
        setOnItemSelectedListener { item ->
            val i = navIds.indexOf(item.itemId)
            if (i >= 0 && i != curPage) { if (hapticOn()) nav.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK); go(i) }; true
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
        background = bgDrawable()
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
        if (j == i) { p.visibility = View.VISIBLE; if (animate && !noAnimOn() && j != old) p.enter() }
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
