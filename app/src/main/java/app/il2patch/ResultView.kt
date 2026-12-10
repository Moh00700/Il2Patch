package app.il2patch

import android.graphics.Typeface
import android.view.View
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import android.widget.TextView
import com.google.android.material.R as MR

// Shared look for the small result cards (Bytes, Value, Search): the plain text kept in [store]
// is drawn as a verdict line, key/value rows, was/now bytes, a hex dump or a list of matches.
// [store] is never shown itself; it is still what gets saved, restored and set by the patch code.

internal fun MainActivity.styledResult(store: TextView, onHit: ((ResultReport.Hit) -> Unit)? = null): LinearLayout {
    val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    store.addTextChangedListener(object : android.text.TextWatcher {
        override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        override fun afterTextChanged(s: android.text.Editable?) { renderResult(box, store.text.toString(), onHit) }
    })
    renderResult(box, store.text.toString(), onHit)
    return box
}

internal fun MainActivity.renderResult(box: LinearLayout, raw: String, onHit: ((ResultReport.Hit) -> Unit)?) {
    box.removeAllViews()
    val p = ResultReport.parse(raw)
    val mono = fontMono()
    fun cell(t: String, color: Int, size: Float = 12f, bold: Boolean = false, selectable: Boolean = true): TextView =
        tv(t, MR.style.TextAppearance_Material3_BodySmall).apply {
            typeface = if (bold) Typeface.create(mono, Typeface.BOLD) else mono; textSize = size; setTextColor(color); setTextIsSelectable(selectable)
        }
    if (p.isEmpty) {
        box.addView(cell(p.message ?: "Nothing yet.", cOnVariant())); return
    }
    p.headline?.let {
        val col = when (p.tone) { ResultReport.Tone.GOOD -> cSuccess(); ResultReport.Tone.WARN -> cWarning(); else -> cPrimary() }
        box.addView(cell((if (p.tone == ResultReport.Tone.GOOD) "✓  " else "●  ") + it, col, 13f, true))
    }
    if (p.facts.isNotEmpty()) {
        for ((k, v) in p.facts) box.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(3), 0, dp(3))
            addView(tv(k, MR.style.TextAppearance_Material3_BodySmall).apply { setTextColor(cOnVariant()); textSize = 12.5f },
                LinearLayout.LayoutParams(0, WRAP_CONTENT, 0.4f))
            addView(cell(v, cOnSurface()), LinearLayout.LayoutParams(0, WRAP_CONTENT, 0.6f))
        })
    }
    if (p.old != null || p.new != null) {
        box.addView(label("Bytes").top(10))
        p.old?.let { box.addView(byteRow("was", it, cOnVariant()).top(3)) }
        p.new?.let { box.addView(byteRow("now", it, cSuccess())) }
    }
    if (p.dump.isNotEmpty()) {
        box.addView(label("Hex dump  ·  offset, 8 bytes, text").top(10))
        box.addView(cell(p.dump.joinToString("\n"), cOnSurface(), 11f).top(4))
    }
    if (p.hits.isNotEmpty()) {
        box.addView(label("Matches  ·  " + p.hits.size + if (onHit != null) "  ·  tap one to use it" else "").top(2))
        for (h in p.hits) box.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(6), 0, dp(6))
            addView(cell("●", cPrimary(), 10f, selectable = false), LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginEnd = dp(8) })
            addView(cell("File " + h.file, cOnSurface(), selectable = false), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            if (h.rva != null) addView(cell("RVA " + h.rva, cOnVariant(), selectable = false), LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
            if (onHit != null) { isClickable = true; setOnClickListener { onHit(h) } }
        })
    }
    for (t in p.other) box.addView(cell(t, cWarning(), 12f).top(6))
}
