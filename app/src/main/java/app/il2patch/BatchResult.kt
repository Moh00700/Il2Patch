package app.il2patch

import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import android.widget.TextView
import com.google.android.material.R as MR

// The Patch list "Result" card: the plain text from Check / Apply list drawn as a tidy list
// (same look as the technical details table). batchResult keeps the plain text for saving and copying.

internal fun MainActivity.renderBatch() {
    batchBox.removeAllViews()
    val raw = batchResult.text.toString()
    val p = BatchReport.parse(raw)
    val mono = fontMono()
    fun cell(t: String, color: Int, size: Float = 12f, bold: Boolean = false): TextView =
        tv(t, MR.style.TextAppearance_Material3_BodySmall).apply {
            typeface = if (bold) Typeface.create(mono, Typeface.BOLD) else mono; textSize = size; setTextColor(color)
        }
    fun kv(k: String, v: String, vColor: Int = cOnSurface()) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(3), 0, dp(3))
        addView(tv(k, MR.style.TextAppearance_Material3_BodySmall).apply { setTextColor(cOnVariant()); textSize = 12.5f },
            LinearLayout.LayoutParams(0, WRAP_CONTENT, 0.34f))
        addView(cell(v, vColor), LinearLayout.LayoutParams(0, WRAP_CONTENT, 0.66f))
    }
    if (p.rows.isEmpty() && p.verdict == null) {
        batchBox.addView(cell(if (p.other.isEmpty()) "Nothing yet." else p.other.joinToString("\n"), cOnVariant()))
        return
    }
    val verdictColor = if (p.verdictOk) cSuccess() else cError()
    p.verdict?.let { batchBox.addView(cell((if (p.verdictOk) "✓  " else "✗  ") + it, verdictColor, 13f, true)) }
    batchBox.addView(label("Summary").top(12))
    batchBox.addView(kv("Patches", p.patches.toString(), if (p.patches > 0) cSuccess() else cOnSurface()))
    batchBox.addView(kv("Already applied", p.skipped.toString(), if (p.skipped > 0) cWarning() else cOnSurface()))
    batchBox.addView(kv("Errors", p.errors.toString(), if (p.errors > 0) cError() else cOnSurface()))
    if (p.rows.isNotEmpty()) {
        batchBox.addView(label("Lines  ·  " + p.rows.size + if (p.errors > 0) "  ·  ${p.errors} with errors" else "").top(14))
        for (r in BatchReport.sorted(p.rows)) {
            val col = when (r.kind) {
                BatchReport.Kind.ERROR -> cError()
                BatchReport.Kind.SKIP -> cWarning()
                BatchReport.Kind.PATCH -> cSuccess()
            }
            val status = when (r.kind) {
                BatchReport.Kind.ERROR -> "error"
                BatchReport.Kind.SKIP -> "already applied"
                BatchReport.Kind.PATCH -> if (r.applied) "patched" else "ready"
            }
            batchBox.addView(LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; setPadding(0, dp(7), 0, dp(7))
                addView(LinearLayout(this@renderBatch).apply {
                    orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                    addView(cell("●", col, 10f), LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginEnd = dp(8) })
                    addView(cell(if (r.line > 0) "Line ${r.line}" else "Problem", cOnSurface(), 12.5f, true), LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
                    addView(cell(status, col, 11.5f), LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginStart = dp(8) })
                    addView(View(this@renderBatch), LinearLayout.LayoutParams(0, 1, 1f))
                    if (r.addr.isNotEmpty()) addView(cell(r.addr, cOnVariant(), 11.5f), LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
                })
                when (r.kind) {
                    BatchReport.Kind.ERROR -> addView(cell(r.msg, cError(), 12f).top(3))
                    BatchReport.Kind.PATCH -> {
                        addView(byteRow("was", r.old, cOnVariant()).top(3))
                        addView(byteRow("now", r.new, cSuccess()))
                    }
                    else -> {}
                }
            })
        }
    }
    if (p.other.isNotEmpty()) for (t in p.other) batchBox.addView(cell(t, cWarning(), 12f).top(6))
}

internal fun MainActivity.byteRow(k: String, bytes: String, color: Int) = LinearLayout(this).apply {
    orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(1), 0, dp(1))
    addView(tv(k, MR.style.TextAppearance_Material3_BodySmall).apply { typeface = fontMono(); textSize = 11.5f; setTextColor(cOnVariant()) },
        LinearLayout.LayoutParams(dp(34), WRAP_CONTENT))
    addView(tv(bytes, MR.style.TextAppearance_Material3_BodySmall).apply { typeface = fontMono(); textSize = 11.5f; setTextColor(color) },
        LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
}
