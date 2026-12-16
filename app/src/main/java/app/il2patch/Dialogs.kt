package app.il2patch

import android.content.res.ColorStateList
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.progressindicator.LinearProgressIndicator
import com.google.android.material.R as MR

// Styled dialogs: What's new, Update available (+ download progress), Open-source licences.
// Same look as the technical details card: small caps labels, coloured dots, mono for data.

/** ScrollView that is only as tall as its content, up to maxPx. */
internal class CappedScroll(context: android.content.Context, private val maxPx: Int) : ScrollView(context) {
    override fun onMeasure(w: Int, h: Int) {
        super.onMeasure(w, View.MeasureSpec.makeMeasureSpec(maxPx, View.MeasureSpec.AT_MOST))
    }
}

internal fun MainActivity.dialogButton(text: String, kind: Int): MaterialButton {
    val b = if (kind == 2) MaterialButton(this, null, MR.attr.materialButtonOutlinedStyle) else MaterialButton(this)
    b.apply {
        this.text = text; isAllCaps = false; typeface = fontBodyMedium(); textSize = Ui.TEXT_BODY
        cornerRadius = dp(Ui.R_FIELD); maxLines = 1; isSingleLine = true; minWidth = 0
        setPadding(dp(8), 0, dp(8), 0)
        when (kind) {
            0 -> { backgroundTintList = ColorStateList.valueOf(primaryFill()); setTextColor(primaryText()) }
            3 -> { backgroundTintList = ColorStateList.valueOf(android.graphics.Color.TRANSPARENT); strokeWidth = 0; setTextColor(cOnVariant()) }
        }
    }
    return b
}

/** Scrollable content on top, ONE horizontal button row pinned under it (buttons share the width by weight). */
internal fun MainActivity.dialogShell(content: View, vararg buttons: Pair<MaterialButton, Float>): LinearLayout {
    val maxH = minOf(dp(440), resources.displayMetrics.heightPixels * 55 / 100)
    val scroll = CappedScroll(this, maxH).apply { addView(content); isVerticalScrollBarEnabled = true }
    val row = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(16), dp(10), dp(16), dp(16))
        buttons.forEachIndexed { i, (b, w) ->
            addView(b, LinearLayout.LayoutParams(0, WRAP_CONTENT, w).apply { if (i < buttons.size - 1) marginEnd = dp(6) })
        }
    }
    return LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        addView(scroll, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        addView(row, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
    }
}

private fun MainActivity.tagColor(tag: String): Int = when (tag.uppercase()) {
    "NEW" -> cSuccess()
    "FIX" -> cWarning()
    else -> cPrimary()
}

private fun MainActivity.bodyText(t: String, size: Float = 13.5f, color: Int = cOnSurface()): TextView =
    TextView(this).apply { text = t; typeface = fontBody(); textSize = size; setTextColor(color); setLineSpacing(0f, 1.15f) }

/** Tappable "Full changelog" row at the bottom of a changelog dialog. */
private fun MainActivity.changelogLink(url: String): View = TextView(this).apply {
    text = "Full changelog on GitHub  ↗"; typeface = fontBodyMedium(); textSize = Ui.TEXT_BODY; setTextColor(cPrimary())
    gravity = Gravity.CENTER; setPadding(dp(Ui.BLOCK_H), dp(Ui.BLOCK_V), dp(Ui.BLOCK_H), dp(Ui.BLOCK_V)); background = outlineDrawable(Ui.R_FIELD)
    isClickable = true; isFocusable = true
    setOnClickListener { openUrl(url) }
}

/** The changelog / release notes: one row per item with a small coloured dot (green NEW, orange FIX, purple otherwise). */
internal fun MainActivity.changelogView(sections: List<ChangelogDoc.Section>, header: View?, fullUrl: String): LinearLayout {
    val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(Ui.SIDE_DIALOG), dp(4), dp(Ui.SIDE_DIALOG), dp(8)) }
    header?.let { col.addView(it) }
    for (s in sections) {
        s.title?.let { col.addView(label(it).apply { setPadding(0, dp(14), 0, dp(4)) }) }
        for (item in s.items) {
            val dot = TextView(this).apply {
                text = "●"; textSize = 9f; setTextColor(item.tag?.let { tagColor(it) } ?: cPrimary()); setPadding(0, dp(5), 0, 0)
            }
            col.addView(LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(6), 0, dp(6))
                addView(dot, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginEnd = dp(10) })
                addView(bodyText(item.text.replaceFirstChar { c -> c.uppercase() }), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            })
        }
    }
    col.addView(changelogLink(fullUrl), LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(14) })
    return col
}

private fun MainActivity.versionHeader(line: String, sub: String): View = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL; setPadding(dp(Ui.BLOCK_H), dp(Ui.BLOCK_V), dp(Ui.BLOCK_H), dp(Ui.BLOCK_V))
    background = outlineDrawable(Ui.R_FIELD)
    addView(TextView(context).apply { text = line; typeface = Typeface.create(fontMono(), Typeface.BOLD); textSize = 14f; setTextColor(cPrimary()) })
    addView(hint(sub).apply { setPadding(0, dp(2), 0, 0) })
}

// ---------- What's new ----------
internal fun MainActivity.showChangelogDialog(v: String, text: String) {
    var sections = ChangelogDoc.parse(text)
    if (ChangelogDoc.itemCount(sections) == 0) sections = ChangelogDoc.parse(changelogText())
    val content = changelogView(sections, versionHeader("v$v", "You are on this version."), "https://github.com/Moh00700/Il2Patch/blob/main/CHANGELOG.md")
    val ok = dialogButton("Got it", 0)
    val dialog = themedDialog().setTitle("What's new").setView(dialogShell(content, ok to 1f)).create()
    ok.setOnClickListener { dialog.dismiss() }
    dialog.show()
}

// ---------- Shared "hero" header for the three update dialogs ----------
private fun tintOf(c: Int, a: Int) = (c and 0x00FFFFFF) or (a shl 24)

/** Round badge with a glyph, a centred title and a version pill. */
private fun MainActivity.heroHeader(glyph: String, accent: Int, title: String, pill: String): LinearLayout =
    LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setPadding(0, dp(18), 0, dp(4))
        addView(TextView(context).apply {
            text = glyph; gravity = Gravity.CENTER; textSize = 28f
            typeface = Typeface.create(fontTitle(), Typeface.BOLD); setTextColor(accent)
            background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.OVAL
                setColor(tintOf(accent, 0x26)); setStroke(dp(2), tintOf(accent, 0x80))
            }
        }, LinearLayout.LayoutParams(dp(64), dp(64)))
        addView(TextView(context).apply {
            text = title; typeface = fontTitle(); textSize = 22f; setTextColor(cOnSurface()); gravity = Gravity.CENTER; letterSpacing = -0.01f
        }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = dp(14) })
        addView(TextView(context).apply {
            text = pill; typeface = Typeface.create(fontMono(), Typeface.BOLD); textSize = 13f; setTextColor(cPrimary())
            setPadding(dp(14), dp(5), dp(14), dp(5))
            background = android.graphics.drawable.GradientDrawable().apply { cornerRadius = dp(Ui.R_PILL).toFloat(); setColor(tintOf(cPrimary(), 0x26)) }
        }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = dp(10) })
    }

// ---------- Update available ----------
internal fun MainActivity.showUpdateDialog(tag: String, notes: String, apkUrl: String?) {
    val sections = ChangelogDoc.parse(notes, stopAtEarlier = true)
    val header = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        addView(heroHeader("↑", cPrimary(), "Update available", "v" + appVersion() + "  →  " + tag))
    }
    val content = changelogView(sections, header, "https://github.com/Moh00700/Il2Patch/releases/tag/$tag")
    val download = dialogButton("Download", 0)
    val view = dialogButton("View release", 2)
    val later = dialogButton("Later", 3)
    val dialog = themedDialog()
        .setView(dialogShell(content, download to 1f, view to 1f, later to 0.6f)).create()
    download.setOnClickListener {
        dialog.dismiss()
        if (apkUrl == null) { openUrl("https://github.com/Moh00700/Il2Patch/releases/latest"); return@setOnClickListener }
        if (!apkUrl.startsWith("https://github.com/Moh00700/Il2Patch/releases/download/")) { openUrl(apkUrl); return@setOnClickListener }
        startUpdateDownload(tag, apkUrl)
    }
    // Later = snooze until tomorrow (same-day silent checks skip it, manual still works).
    later.setOnClickListener {
        val today = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())
        prefs.edit().putString("dismissed_update_tag", tag).putString("dismissed_update_day", today).apply()
        dialog.dismiss()
    }
    view.setOnClickListener { dialog.dismiss(); openUrl("https://github.com/Moh00700/Il2Patch/releases/tag/$tag") }
    dialog.show()
}

// ---------- Download progress ----------
internal class DownloadUi(val dialog: AlertDialog, val bar: LinearProgressIndicator, val label: TextView, val cancel: MaterialButton)

internal fun MainActivity.showDownloadDialog(tag: String, onCancel: () -> Unit): DownloadUi {
    val bar = LinearProgressIndicator(this).apply {
        isIndeterminate = true; max = 1000
        setIndicatorColor(primaryFill()); trackColor = cBorder(); trackThickness = dp(8); trackCornerRadius = dp(4)
    }
    val label = TextView(this).apply { text = "Connecting…"; typeface = fontMono(); textSize = 12.5f; setTextColor(cOnVariant()); gravity = Gravity.CENTER }
    val col = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; setPadding(dp(Ui.SIDE_DIALOG), dp(4), dp(Ui.SIDE_DIALOG), dp(6))
        addView(heroHeader("↓", cPrimary(), "Downloading", "v" + appVersion() + "  →  " + tag))
        addView(bar, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(Ui.SIDE_DIALOG) })
        addView(label, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(10) })
        addView(hint("From GitHub. The file is checked before you can install it.").apply { gravity = Gravity.CENTER; setPadding(0, dp(6), 0, dp(4)) },
            LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
    }
    val cancel = dialogButton("Cancel", 2)
    val dialog = themedDialog()
        .setView(dialogShell(col, cancel to 1f)).setCancelable(false).create()
    cancel.setOnClickListener { cancel.isEnabled = false; cancel.text = "Cancelling…"; onCancel() }
    dialog.show()
    return DownloadUi(dialog, bar, label, cancel)
}

internal fun MainActivity.showUpdateReadyDialog(tag: String, verified: Boolean, onInstall: () -> Unit) {
    val accent: Int = if (verified) cSuccess() else cWarning()
    fun tint(c: Int, a: Int) = tintOf(c, a)
    val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setPadding(dp(Ui.SIDE_DIALOG), dp(4), dp(Ui.SIDE_DIALOG), dp(6)) }
    col.addView(heroHeader(if (verified) "✓" else "!", accent, "Update ready", "v" + appVersion() + "  →  " + tag))

    // Verification card
    col.addView(LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; setPadding(dp(Ui.BLOCK_H), dp(Ui.BLOCK_V), dp(Ui.BLOCK_H), dp(Ui.BLOCK_V))
        background = android.graphics.drawable.GradientDrawable().apply {
            cornerRadius = dp(Ui.R_FIELD).toFloat(); setColor(tint(accent, 0x14)); setStroke(dp(1), tint(accent, 0x55))
        }
        addView(TextView(context).apply {
            text = if (verified) "VERIFIED" else "NOT VERIFIED"
            typeface = Typeface.create(fontMono(), Typeface.BOLD); textSize = 12f; letterSpacing = 0.1f; setTextColor(accent)
        })
        addView(bodyText(
            if (verified) "Downloaded and checked. It is signed with the same key as the installed app, so it will update in place and keep your settings."
            else "Downloaded, but this Android version cannot check the signing key. Install only if you trust the source.",
            13f, cOnVariant()).apply { setPadding(0, dp(4), 0, 0) })
    }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(18); bottomMargin = dp(4) })

    val install = dialogButton("Install now", 0); val later = dialogButton("Later", 2)
    val dialog = themedDialog()
        .setView(dialogShell(col, install to 1.3f, later to 1f)).create()
    install.setOnClickListener { dialog.dismiss(); onInstall() }
    later.setOnClickListener { dialog.dismiss() }
    dialog.show()
}

// ---------- Open-source licences ----------
internal fun MainActivity.showLicenses() {
    val raw = try { resources.openRawResource(R.raw.third_party_licenses).bufferedReader().use { it.readText() } } catch (e: Exception) { null }
    if (raw == null) { toast("Could not load the licence text."); return }
    val doc = LicenseDoc.parse(raw)
    val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(Ui.SIDE_DIALOG), dp(4), dp(Ui.SIDE_DIALOG), dp(8)) }
    if (doc.intro.isNotEmpty()) col.addView(hint(doc.intro).apply { setPadding(0, 0, 0, dp(4)) })
    for (g in doc.groups) {
        col.addView(label(g.title.substringBefore(" (")).apply { setPadding(0, dp(14), 0, dp(4)) })
        g.title.substringAfter(" (", "").removeSuffix(")").takeIf { it.isNotEmpty() }?.let { col.addView(hint(it).apply { setPadding(dp(4), 0, 0, dp(6)) }) }
        for (e in g.entries) {
            val box = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; setPadding(dp(14), dp(10), dp(14), dp(10)); background = outlineDrawable(Ui.R_FIELD)
                addView(TextView(context).apply { text = e.name; typeface = fontBodyMedium(); textSize = 14f; setTextColor(cOnSurface()) })
                for (n in e.notes) addView(hint(n).apply { setPadding(0, dp(2), 0, 0) })
                e.url?.let { u ->
                    addView(TextView(context).apply {
                        text = u; typeface = fontMono(); textSize = 11f; setTextColor(cPrimary()); setPadding(0, dp(6), 0, 0)
                        setOnClickListener { openUrl(u) }
                    })
                }
            }
            col.addView(box, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { bottomMargin = dp(8) })
        }
    }
    if (doc.texts.isNotEmpty()) {
        col.addView(label("Full licence texts").apply { setPadding(0, dp(14), 0, dp(4)) })
        for (t in doc.texts) {
            val body = TextView(this).apply {
                text = t.body; typeface = fontMono(); textSize = 10.5f; setTextColor(cOnVariant()); setTextIsSelectable(true)
                setPadding(dp(14), dp(4), dp(14), dp(12)); visibility = View.GONE
            }
            val head = TextView(this).apply {
                text = "▸  " + t.title; typeface = fontBodyMedium(); textSize = 13f; setTextColor(cPrimary())
                setPadding(dp(14), dp(10), dp(14), dp(10)); background = outlineDrawable(Ui.R_FIELD)
            }
            head.setOnClickListener {
                val open = body.visibility != View.VISIBLE
                body.visibility = if (open) View.VISIBLE else View.GONE
                head.text = (if (open) "▾  " else "▸  ") + t.title
            }
            col.addView(head, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { bottomMargin = dp(4) })
            col.addView(body, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        }
    }
    val close = dialogButton("Close", 0)
    val dialog = themedDialog().setTitle("Open-source licences").setView(dialogShell(col, close to 1f)).create()
    close.setOnClickListener { dialog.dismiss() }
    dialog.show()
}

// ---------- Architecture picker (APK / bundle with several libil2cpp.so) ----------
/** items = (path of the library, size in bytes), best choice first. */
internal fun MainActivity.showAbiDialog(items: List<Pair<String, Long>>, onPick: (Int) -> Unit) {
    val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(Ui.SIDE_DIALOG), dp(4), dp(Ui.SIDE_DIALOG), dp(8)) }
    col.addView(hint("This APK has more than one libil2cpp.so. Pick the one that matches the phone the game runs on.").apply { setPadding(0, 0, 0, dp(8)) })
    val cancel = dialogButton("Cancel", 2)
    val dialog = themedDialog().setTitle("Choose the architecture")
        .setView(dialogShell(col, cancel to 1f)).setCancelable(false).create()
    items.forEachIndexed { i, (path, size) ->
        val abi = AbiPick.abiOf(path).ifEmpty { path }
        val patchable = abi == "arm64-v8a" || abi == "armeabi-v7a"
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            addView(TextView(context).apply { text = "●"; textSize = 10f; setTextColor(if (patchable) cSuccess() else cOnVariant()) },
                LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginEnd = dp(8) })
            addView(TextView(context).apply { text = abi; typeface = Typeface.create(fontMono(), Typeface.BOLD); textSize = 14f; setTextColor(cOnSurface()) })
            addView(View(context), LinearLayout.LayoutParams(0, 1, 1f))
            addView(TextView(context).apply { text = AbiPick.sizeText(size); typeface = fontMono(); textSize = 12f; setTextColor(cOnVariant()) })
        }
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(Ui.BLOCK_H), dp(Ui.BLOCK_V), dp(Ui.BLOCK_H), dp(Ui.BLOCK_V)); background = outlineDrawable(Ui.R_FIELD)
            isClickable = true; isFocusable = true
            addView(top)
            addView(hint(AbiPick.describe(abi)).apply { setPadding(dp(18), dp(3), 0, 0) })
            if (i == 0 && patchable) addView(TextView(context).apply {
                text = "RECOMMENDED"; typeface = fontTitle(); textSize = 10.5f; letterSpacing = 0.08f; setTextColor(cSuccess()); setPadding(dp(18), dp(6), 0, 0)
            })
            setOnClickListener { dialog.dismiss(); onPick(i) }
        }
        col.addView(card, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { bottomMargin = dp(8) })
    }
    cancel.setOnClickListener { dialog.dismiss(); toast("Nothing loaded") }
    dialog.show()
}

// ---------- Help & FAQ ----------
internal fun MainActivity.showHelp() {
    val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(Ui.SIDE_DIALOG), dp(18), dp(Ui.SIDE_DIALOG), dp(6)) }
    col.addView(TextView(this).apply { text = "Help & FAQ"; typeface = fontTitle(); textSize = Ui.TEXT_TITLE; setTextColor(cOnSurface()) })
    col.addView(hint("Tap a question to open the answer.").apply { setPadding(0, dp(2), 0, dp(10)) })
    HelpDoc.items.forEach { item ->
        val answer = TextView(this).apply {
            text = item.answer; textSize = Ui.TEXT_BODY; typeface = fontBody(); setTextColor(cOnVariant()); setLineSpacing(0f, 1.15f)
            visibility = View.GONE; setPadding(dp(14), 0, dp(14), dp(12))
        }
        val arrow = TextView(this).apply { text = "▾"; textSize = 14f; setTextColor(cPrimary()) }
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; minimumHeight = dp(48)
            setPadding(dp(14), dp(10), dp(14), dp(10))
            addView(TextView(context).apply { text = item.question; typeface = fontBodyMedium(); textSize = Ui.TEXT_BODY; setTextColor(cOnSurface()) },
                LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            addView(arrow)
        }
        val block = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; background = outlineDrawable(Ui.R_FIELD)
            addView(head); addView(answer)
        }
        head.setOnClickListener {
            val open = answer.visibility != View.VISIBLE
            answer.visibility = if (open) View.VISIBLE else View.GONE; arrow.text = if (open) "▴" else "▾"
        }
        col.addView(block, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { bottomMargin = dp(8) })
    }
    val more = dialogButton("Report a problem", 2); val close = dialogButton("Close", 0)
    val dialog = themedDialog().setView(dialogShell(col, more to 1f, close to 0.7f)).create()
    more.setOnClickListener { dialog.dismiss(); openUrl("https://github.com/Moh00700/Il2Patch/issues/new/choose") }
    close.setOnClickListener { dialog.dismiss() }
    dialog.show()
}

/** Type assembly and see the bytes and how they read back. Nothing is written to any file. */
internal fun MainActivity.showPlayground() {
    val input = android.widget.EditText(this).apply {
        hint = "mov w0, #1; ret"; minLines = 2; gravity = android.view.Gravity.TOP; typeface = fontMono()
    }.also { tintEdit(it) }
    val out = TextView(this).apply { typeface = fontMono(); textSize = 12.5f; setTextColor(cOnSurface()); setPadding(0, dp(10), 0, 0) }
    fun refresh() { out.text = Playground.run(input.text.toString(), is64()) }
    input.addTextChangedListener(object : android.text.TextWatcher {
        override fun afterTextChanged(e: android.text.Editable?) { refresh() }
        override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
    })
    refresh()
    val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(8), dp(20), 0); addView(input); addView(out) }
    themedDialog().setTitle("Assembly playground").setView(col)
        .setPositiveButton("Use these bytes") { _, _ ->
            try { bytesField.text = Asm.assemble(input.text.toString(), is64()).joinToString(" ") { "%02X".format(it) }; toast("Bytes copied to the Write bytes box") }
            catch (e: Exception) { toast("Fix the error first") }
        }.setNegativeButton("Close", null).show()
}
