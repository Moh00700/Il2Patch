package app.il2patch

import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.animation.DecelerateInterpolator
import android.widget.LinearLayout
import android.widget.HorizontalScrollView
import android.widget.ScrollView
import android.widget.TextView
import com.google.android.material.R as MR
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.materialswitch.MaterialSwitch

// Reusable view builders: text, buttons, cards, chips, dropdowns, pages.
// These are extension functions of MainActivity: same code as before, moved out of the 3,000-line class.

internal fun MainActivity.tv(text: CharSequence, style: Int = MR.style.TextAppearance_Material3_BodyMedium) =
    TextView(this).apply { this.text = text; setTextAppearance(style); typeface = fontBody(); setTextColor(cOnSurface().toInt()) } // default: light gray in dark mode, never theme-dark

// No emoji in titles. Titles are clean text, 22sp bold.
// Emoji made every card look like a 2018 tutorial app.
internal fun MainActivity.cleanText(s: String): String {
    // Strip leading emoji / symbols / numbers like "📂  1 — ", "🔍  ", "1️⃣ "
    var r = s.trim()
    // Remove leading non-letter runs (emoji, digits, dashes)
    while (r.isNotEmpty() && (!r[0].isLetter() || r[0] == '\u2139')) r = r.drop(1).trimStart() // ℹ is 'letterlike' so isLetter() keeps it — drop it too
    // Collapse "1 — Open" -> "Open"
    if (r.length > 2 && r[0].isDigit()) r = r.drop(1).trimStart('—','-',' ').trimStart()
    return r.ifEmpty { s }
}

internal fun MainActivity.title(t: String) = tv(cleanText(t), MR.style.TextAppearance_Material3_TitleLarge).apply {
    typeface = fontTitle(); setTextColor(cOnSurface().toInt()); setPadding(0, 0, 0, dp(2)); textSize = 22f; letterSpacing = -0.01f
}

internal fun MainActivity.subtitle(t: String) = tv(t, MR.style.TextAppearance_Material3_BodyMedium).apply {
    // NO maxLines / ellipsize — the 2-line cap cut subtitles off mid-sentence, e.g.
    // "…Best for…" under "Make the function return a value". Subtitles wrap fully now.
    typeface = fontBody(); setTextColor(cOnVariant().toInt()); setPadding(0, 0, 0, dp(8)); setLineSpacing(0f, 1.15f); textSize = 14f
}

// Section header: coloured by location, e.g. "💎  1  FILES" in Find, "✏️  VALUE" in Patch
internal fun MainActivity.label(t: String, color: Int = cPrimary()) = tv(cleanText(t).uppercase(), MR.style.TextAppearance_Material3_LabelLarge).apply {
    typeface = fontTitle(); letterSpacing = 0.12f; setTextColor(color.toInt()); setPadding(dp(4), dp(16), 0, dp(6)); textSize = 13f
}

internal fun MainActivity.hint(t: String, color: Int = cOnVariant()) = tv(t, MR.style.TextAppearance_Material3_BodySmall).apply {
    typeface = fontBody(); setTextColor(color.toInt()); setLineSpacing(0f, 1.2f)
}

internal fun MainActivity.hintSuccess(t: String) = hint(t, cSuccess())

internal fun MainActivity.toggle(v: View) {
    if (v.visibility == View.VISIBLE) v.visibility = View.GONE
    else { v.visibility = View.VISIBLE; if (!UiFlags.noAnim) { v.alpha = 0f; v.animate().alpha(1f).setDuration(200).start() } }
}

internal fun MainActivity.btn(text: String, kind: Int = 2, f: () -> Unit): MaterialButton {
    val b = when (kind) {
        1 -> MaterialButton(this).apply { backgroundTintList = android.content.res.ColorStateList.valueOf(cTonalFill()); setTextColor(cPrimary().toInt()) } // tonal: purple tint + purple text so it never looks disabled
        2 -> MaterialButton(this, null, MR.attr.materialButtonOutlinedStyle).apply { setTextColor(cPrimary().toInt()) } // outline, lavender/dark-purple text — never white
        3 -> MaterialButton(this).apply { backgroundTintList = android.content.res.ColorStateList.valueOf(cDangerFill()); setTextColor(cError().toInt()) } // danger
        else -> MaterialButton(this).apply { backgroundTintList = android.content.res.ColorStateList.valueOf(primaryFill()); setTextColor(primaryText()) } // primary
    }
    b.text = text; b.isAllCaps = false
    b.maxLines = 1; b.ellipsize = android.text.TextUtils.TruncateAt.END // 1 line, always — "Restore original…" wrapped and got its bottom cut off
    b.minimumWidth = 0
    b.typeface = fontBodyMedium(); b.textSize = 13.5f; b.cornerRadius = dp(28); b.minimumHeight = dp(48); b.height = dp(48) // same height for every style
    b.insetTop = 0; b.insetBottom = 0
    b.setPadding(dp(8), 0, dp(8), 0)
    b.setOnClickListener { v ->
        tick(v)
        if (!UiFlags.noAnim) v.animate().scaleX(0.96f).scaleY(0.96f).setDuration(70).withEndAction {
            v.animate().scaleX(1f).scaleY(1f).setDuration(120).start()
        }.start()
        f()
    }
    return b
}

// ---------- COMPACT suggestion-card buttons — ONE row, NOTHING clipped ----------
// The normal btn() is 56dp tall with big padding, and row() splits the width
// EQUALLY — that is why "Apply fix" got squeezed and the card needed 2 rows.
// These compact buttons size to their OWN text (wrap content), use 12sp text
// and 8dp side padding, and sit in a wrap-content row with 4dp gaps — so all 5
// controls fit on one row on a 360dp-wide phone with every label fully visible.
internal fun MainActivity.compactBtn(text: String, kind: Int = 2, f: () -> Unit): MaterialButton {
    val b = if (kind == 0) MaterialButton(this).apply { backgroundTintList = android.content.res.ColorStateList.valueOf(primaryFill()); setTextColor(primaryText()) } // filled = Apply fix
    else MaterialButton(this, null, MR.attr.materialButtonOutlinedStyle) // outline = star / Copy / Edit
    b.text = text; b.isAllCaps = false
    b.typeface = fontBodyMedium(); b.textSize = 12.5f
    b.cornerRadius = dp(Ui.R_SMALL); b.minimumHeight = dp(44); b.minimumWidth = 0 // 44dp: easier to hit than the old 32dp
    b.setPadding(dp(6), 0, dp(6), 0)
    b.insetTop = 0; b.insetBottom = 0
    b.maxLines = 1 // NO ellipsize — the button is as wide as its text, so nothing is ever cut
    b.setOnClickListener { v ->
        tick(v)
        if (!UiFlags.noAnim) v.animate().scaleX(0.96f).scaleY(0.96f).setDuration(70).withEndAction {
            v.animate().scaleX(1f).scaleY(1f).setDuration(120).start()
        }.start()
        f()
    }
    return b
}

internal fun MainActivity.row(vararg views: View): LinearLayout = LinearLayout(this).apply {
    orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(8), 0, 0)
    views.forEachIndexed { i, v -> addView(v, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { if (i > 0) marginStart = dp(8) }) }
}

// ONE chip look everywhere: selected = demo gradient (teal -> sky -> blue),
// unselected = transparent + hairline outline. Same painter for Find categories,
// Patch Value/Bytes/List/Search, and Patch long/int/bool/float/double.
// (MaterialButtonToggleGroup is NOT used anymore — it forces a joined pill bar
// with dividers and its own checked colour, which is why Patch never matched Find.)
internal fun MainActivity.paintSingleChip(b: MaterialButton, selected: Boolean) {
    b.backgroundTintList = null // NEVER let Material tint + a null background decide the colour — that was the black-chip bug
    if (selected) { b.background = pillDrawable(primaryFill(), 24); b.setTextColor(primaryText()) }
    else { b.background = outlineDrawable(24); b.setTextColor(cChipText()) }
}

// One row, NO scroll, NO clipping: weighted chips fill the card exactly.
// 5 type chips: ~60dp each on a 360dp phone — "double" fits. 4 seg chips: ~77dp each.
internal fun MainActivity.singleChipRow(labels: List<String>, buttons: ArrayList<MaterialButton>, initial: Int, onPick: (Int) -> Unit, topMargin: Int = 4, scroll: Boolean = false): View {
    buttons.clear()
    val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
    labels.forEachIndexed { idx, label ->
        val b = MaterialButton(this, null, MR.attr.materialButtonOutlinedStyle)
        b.id = View.generateViewId(); b.text = label; b.isAllCaps = false; b.isCheckable = true
        b.typeface = fontBodyMedium(); styleSegButton(b)
        b.setPadding(if (scroll) dp(16) else dp(4), 0, if (scroll) dp(16) else dp(4), 0)
        if (!scroll) { // weighted chips share the width exactly: shrink the text a little on narrow phones instead of cutting it
            b.maxLines = 1
            b.setAutoSizeTextTypeUniformWithConfiguration(10, 13, 1, android.util.TypedValue.COMPLEX_UNIT_SP)
        }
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

internal fun MainActivity.selectSeg(i: Int) {
    curSeg = i
    segButtons.forEachIndexed { idx, b -> paintSingleChip(b, idx == i) }
    if (sectionsReady) showSeg(i)
}

internal fun MainActivity.selectType(i: Int) {
    curType = i
    typeButtons.forEachIndexed { idx, b -> paintSingleChip(b, idx == i) }
}

internal fun MainActivity.styleSegButton(b: MaterialButton) {
    b.cornerRadius = dp(24); b.textSize = 13f; b.isAllCaps = false
    b.insetTop = 0; b.insetBottom = 0
    b.minimumWidth = 0; b.minWidth = 0 // MaterialButton's default min-width pushes the last segment (Search) off-screen
    b.setPadding(dp(4), 0, dp(4), 0)
}

/** Outlined field look shared by the dropdowns, the search box and Search history: no fill, thin border, 14dp corners. */
internal fun MainActivity.fieldBoxDrawable(): GradientDrawable = GradientDrawable().apply {
    setColor(android.graphics.Color.TRANSPARENT); cornerRadius = dp(Ui.R_FIELD).toFloat()
    setStroke(dp(1), cFieldStroke())
}

/** Small muted label: "GROUP", "CATEGORY" ... */
internal fun MainActivity.fieldLabel(text: String): TextView = TextView(this).apply {
    this.text = text.uppercase(); textSize = 11f; letterSpacing = 0.12f; typeface = fontTitle(); setTextColor(cPrimary()); setPadding(dp(2), dp(12), 0, dp(6))
}

// Styled picker panel: a rounded sheet at the bottom with a grab handle, a title line, and one row per
// option. Selected row = tinted with a check. Trailing counts ("Ads • 12") become small number pills.
// Optional [clearLabel] adds a "clear" action under the list (used by Search history).
internal fun MainActivity.showDropdownDialog(titleText: String, items: List<String>, current: String, clearLabel: String? = null, onClear: (() -> Unit)? = null, onPick: (String) -> Unit) {
    val dlg = android.app.Dialog(this)
    val outer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(10), 0, dp(10), dp(10)) }
    val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(10), dp(8), dp(10), dp(10)) }
    col.background = GradientDrawable().apply { setColor(cCardBg()); cornerRadius = dp(24).toFloat(); setStroke(dp(1), cBorder()) }
    outer.addView(col, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
    col.addView(View(this).apply { background = GradientDrawable().apply { setColor(cBorder()); cornerRadius = dp(2).toFloat() } },
        LinearLayout.LayoutParams(dp(36), dp(4)).apply { gravity = Gravity.CENTER_HORIZONTAL; bottomMargin = dp(8) })
    val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(12), dp(4), dp(12), dp(8)) }
    head.addView(TextView(this).apply { text = titleText.uppercase(); textSize = 11f; letterSpacing = 0.12f; typeface = fontTitle(); setTextColor(cPrimary()) }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
    head.addView(TextView(this).apply { text = "${items.size} options"; textSize = 11f; typeface = fontMono(); setTextColor(cOnVariant()) })
    col.addView(head)
    val scroll = android.widget.ScrollView(this)
    val listCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    items.forEach { item ->
        val isSel = categoryNameOf(item) == categoryNameOf(current) || item == current
        val (name, count) = splitCount(item)
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(12), 0, dp(12), 0); minimumHeight = dp(50) }
        if (isSel) row.background = GradientDrawable().apply { setColor(cPrimaryContainer()); cornerRadius = dp(Ui.R_FIELD).toFloat() }
        row.addView(TextView(this).apply { text = "●"; textSize = 8f; setTextColor(if (isSel) cPrimary() else cBorder()) }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginEnd = dp(12) })
        row.addView(TextView(this).apply { text = name; textSize = 15f; typeface = fontBodyMedium(); setTextColor(if (isSel) cPrimary() else cOnSurface()); maxLines = 2 }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        if (count != null) row.addView(TextView(this).apply {
            text = count; textSize = 12f; typeface = fontMono(); setTextColor(if (isSel) cPrimary() else cOnVariant()); setPadding(dp(9), dp(2), dp(9), dp(2))
            background = GradientDrawable().apply { setColor(cSubtleFill()); cornerRadius = dp(10).toFloat() }
        }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginStart = dp(8) })
        if (isSel) row.addView(TextView(this).apply { text = "✓"; textSize = 16f; typeface = fontTitle(); setTextColor(cPrimary()) }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginStart = dp(10) })
        row.setOnClickListener { dlg.dismiss(); onPick(item) }
        listCol.addView(row, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { bottomMargin = dp(2) })
    }
    scroll.addView(listCol)
    col.addView(scroll, LinearLayout.LayoutParams(MATCH_PARENT, minOf(items.size * dp(52), (resources.displayMetrics.heightPixels * 0.55f).toInt())))
    if (clearLabel != null && onClear != null) {
        col.addView(btn(clearLabel, 2) { dlg.dismiss(); onClear() }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(8) })
    }
    dlg.setContentView(outer)
    dlg.window?.let { w ->
        w.setBackgroundDrawableResource(android.R.color.transparent)
        w.setLayout(android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.WRAP_CONTENT)
        w.setGravity(Gravity.BOTTOM)
    }
    dlg.show()
}

// One dropdown: small lavender caps label, an outlined field (value + chevron), optional grey helper line.
// Tapping opens the styled picker panel (showDropdownDialog).
internal fun MainActivity.dropdownField(labelText: String, helperText: String, initial: String, getItems: () -> List<String>, onPick: (String) -> Unit, onValue: (TextView) -> Unit, onHelper: ((TextView) -> Unit)? = null, onOpen: (() -> Unit)? = null, showHelper: Boolean = true): View {
    val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(fieldLabel(labelText))
    val pill = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(16), 0, dp(14), 0) }
    pill.background = fieldBoxDrawable()
    pill.layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, dp(52))
    val value = TextView(this).apply { text = initial; textSize = 15f; typeface = fontBodyMedium(); setTextColor(cOnSurface()); maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }
    val chev = TextView(this).apply { text = "⌄"; textSize = 18f; typeface = fontTitle(); setTextColor(cPrimary()); setPadding(dp(8), 0, 0, dp(4)) }
    pill.addView(value, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)); pill.addView(chev)
    pill.setOnClickListener {
        if (onOpen != null) onOpen()
        else showDropdownDialog(labelText, getItems(), value.text.toString()) { picked -> value.text = picked; onPick(picked) }
    }
    col.addView(pill)
    if (showHelper) {
        val helper = TextView(this).apply { text = helperText; textSize = 12f; typeface = fontBody(); setTextColor(cOnVariant()); setPadding(dp(2), dp(4), 0, dp(4)) }
        col.addView(helper)
        onHelper?.invoke(helper)
    }
    onValue(value)
    return col
}

/** Card with a thin coloured strip on its left edge (used for the risk level on suggestion cards). */
internal fun MainActivity.accentCard(accent: Int, body: LinearLayout): MaterialCardView {
    val c = MaterialCardView(this, null, MR.attr.materialCardViewFilledStyle)
    val wrap = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
    wrap.addView(View(this).apply { setBackgroundColor(accent) }, LinearLayout.LayoutParams(dp(4), MATCH_PARENT))
    body.setPadding(dp(14), dp(12), dp(16), dp(14))
    wrap.addView(body, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
    c.addView(wrap); c.radius = dp(20).toFloat()
    c.setCardBackgroundColor(cCardBg()); c.cardElevation = 0f
    c.strokeWidth = dp(1); c.strokeColor = cBorder()
    c.layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { bottomMargin = dp(12) }
    return c
}

internal fun MainActivity.card(vararg children: View): MaterialCardView {
    val c = MaterialCardView(this, null, MR.attr.materialCardViewFilledStyle)
    val col = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        if (compactOn()) setPadding(dp(14), dp(10), dp(14), dp(10)) else setPadding(dp(20), dp(16), dp(20), dp(16))
    }
    children.forEach { col.addView(it) }
    c.addView(col); c.radius = dp(Ui.R_CARD).toFloat()
    c.setCardBackgroundColor(cCardBg())
    c.cardElevation = 0f
    c.strokeWidth = dp(1); c.strokeColor = cBorder() // demo: outlined card, no shadow
    c.layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { bottomMargin = dp(if (compactOn()) 8 else 14) }
    return c
}

// Switches: old Material default = lavender track + WHITE thumb in dark = thumb
// vanishes. Now: ON = lavender track + DARK thumb (dark) / dark-purple track +
// WHITE thumb (light). OFF = grey track + mid-grey thumb, visible on both.
internal fun MainActivity.sw(text: String, checked: Boolean) = MaterialSwitch(this).apply {
    this.text = text; isChecked = checked; typeface = fontBody(); setTextColor(cOnSurface().toInt())
    thumbTintList = android.content.res.ColorStateList(arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()), intArrayOf(cSwitchOnThumb(), cSwitchOffThumb()))
    trackTintList = android.content.res.ColorStateList(arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()), intArrayOf(cSwitchOnTrack(), cSwitchOffTrack()))
}.top(4)

internal fun MainActivity.resultText() = tv("Nothing yet.", MR.style.TextAppearance_Material3_BodySmall).apply {
    typeface = fontMono(); textSize = 12f; setTextIsSelectable(true); setTextColor(cOnVariant().toInt())
}

// No per-tab gemPage any more — ONE global GemsView behind the whole app
// (see buildUi). Every page is transparent so gems show in the gaps.

internal fun MainActivity.page(vararg views: View) = ScrollView(this).apply {
    setBackgroundColor(android.graphics.Color.TRANSPARENT) // global gems + cBg() behind
    val col = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL; setPadding(dp(if (compactOn()) 14 else Ui.SIDE_PAGE), dp(8), dp(if (compactOn()) 14 else Ui.SIDE_PAGE), dp(20)) // the bottom bar sits BELOW the page, so only a small gap is needed (Find adds room for its floating "N selected" bar)
    }
    views.forEach { col.addView(it) }; addView(col); clipToPadding = false
    // Wide screens (tablets, landscape): keep the content in a centred column about 640dp wide
    // instead of stretching cards and buttons edge to edge. Phones in portrait keep the 20dp sides.
    addOnLayoutChangeListener { _, l, _, r, _, _, _, _, _ ->
        val side = maxOf(dp(if (compactOn()) 14 else Ui.SIDE_PAGE), ((r - l) - dp(640)) / 2)
        if (col.paddingLeft != side) col.post { col.setPadding(side, col.paddingTop, side, col.paddingBottom) }
    }
}

internal fun MainActivity.section(vararg views: View) = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL; views.forEach { addView(it) }
}

internal fun MainActivity.header(): View {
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
                (pal()?.let { intArrayOf(Themes.blend(0xFFFFFFFF.toInt(), it.primary, 0.35f), it.primary, Themes.blend(it.primary, it.bg, 0.8f)) } ?: intArrayOf(0xFFE9D5FF.toInt(), 0xFFC4B5FD.toInt(), 0xFFA78BFA.toInt())), // logo gradient
                null, android.graphics.Shader.TileMode.CLAMP)
            invalidate()
        }
    }
    val patchPart = tv("Patch", MR.style.TextAppearance_Material3_TitleLarge).apply {
        typeface = fontTitle(); textSize = 34f; letterSpacing = -0.02f
        setTextColor(pal()?.onSurface ?: if (isNightNow()) 0xFFFFFFFF.toInt() else 0xFF1E1B2E.toInt()) // Patch: white on dark bg, near-black on white bg — never white-on-white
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
                setColor(cPrimary()); cornerRadius = dp(Ui.R_CONTROL).toFloat()
            }
        }
        scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
        adjustViewBounds = true
        contentDescription = "Il2Patch logo"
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

/** Fills [box] with an "empty" message: icon, heading, one line of help and an optional button. */
internal fun MainActivity.fillEmptyState(box: LinearLayout, icon: String, heading: String, body: String,
                                         actionLabel: String? = null, action: (() -> Unit)? = null, compact: Boolean = false) {
    box.removeAllViews()
    box.orientation = LinearLayout.VERTICAL; box.gravity = Gravity.CENTER_HORIZONTAL
    val v = dp(if (compact) 14 else 24)
    box.setPadding(dp(20), v, dp(20), v)
    box.background = outlineDrawable(Ui.R_FIELD)
    box.addView(TextView(this).apply { text = icon; textSize = if (compact) 22f else 34f; gravity = Gravity.CENTER },
        LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
    box.addView(TextView(this).apply {
        text = heading; typeface = fontTitle(); textSize = if (compact) 15f else 17f; setTextColor(cOnSurface()); gravity = Gravity.CENTER
    }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = dp(6) })
    box.addView(hint(body).apply { gravity = Gravity.CENTER; setPadding(0, dp(4), 0, 0) },
        LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
    if (actionLabel != null && action != null) {
        box.addView(btn(actionLabel, 1) { action() }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(14) })
    }
}

/** A ready-made empty-state box (for lists that fill it once). */
internal fun MainActivity.emptyState(icon: String, heading: String, body: String, compact: Boolean = true): LinearLayout =
    LinearLayout(this).also { fillEmptyState(it, icon, heading, body, compact = compact) }

internal fun <T : View> T.top(v: Int): T {
    layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = (v * resources.displayMetrics.density).toInt() }; return this
}

internal fun View.enter(delay: Long = 0) {
    if (UiFlags.noAnim) { alpha = 1f; translationY = 0f; return }
    alpha = 0f; translationY = (14 * resources.displayMetrics.density).toInt().toFloat()
    animate().alpha(1f).translationY(0f).setStartDelay(delay).setDuration(260)
        .setInterpolator(DecelerateInterpolator()).start()
}

/** Tinted info box with an icon, used for short explanations ("Your data stays on this phone"). */
internal fun MainActivity.callout(icon: String, text: String, color: Int = cPrimary()): View = LinearLayout(this).apply {
    orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
    setPadding(dp(14), dp(12), dp(14), dp(12))
    background = GradientDrawable().apply { cornerRadius = dp(Ui.R_FIELD).toFloat(); setColor((color and 0x00FFFFFF) or 0x1F000000) }
    addView(TextView(context).apply { this.text = icon; textSize = 18f }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginEnd = dp(12) })
    addView(TextView(context).apply { this.text = text; textSize = Ui.TEXT_SMALL; typeface = fontBody(); setTextColor(cOnSurface()); setLineSpacing(0f, 1.15f) },
        LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
}.top(10)
