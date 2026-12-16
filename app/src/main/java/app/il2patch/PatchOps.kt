package app.il2patch

import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import android.widget.ScrollView
import com.google.android.material.R as MR
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.nio.ByteBuffer

// Applying patches, history/undo, verification, the Patch tab and batch patching.
// These are extension functions of MainActivity: same code as before, moved out of the 3,000-line class.

// 3. Patch history — one row per patch, each with its own Undo.
internal fun MainActivity.recordHistory(e: HistEntry) { history.add(e); lastPatch = e; refreshHistory() }

internal fun MainActivity.refreshHistory() {
    if (!historyListReady) return
    runOnUiThread { // recordHistory runs inside bg{} — views must only change on the UI thread
        if (clearHistoryBtnReady) clearHistoryBtn.visibility = if (history.isEmpty()) View.GONE else View.VISIBLE
        historyList.removeAllViews()
        if (history.isEmpty()) {
            historyList.addView(emptyState("🩹", "No patches yet", "Patches you apply show up here so you can undo them."))
        } else {
            history.reversed().forEach { e ->
                historyList.addView(row(
                    tv("${e.label}\n0x%X  %s → %s".format(e.off, Hex.fmt(e.old), Hex.fmt(e.new)), MR.style.TextAppearance_Material3_BodySmall).apply { typeface = fontMono(); setTextColor(cOnSurface().toInt()) },
                    btn("Undo", 2) { undoHistoryEntry(e) }.apply { maxLines = 1 }))
            }
        }
    }
}

internal fun MainActivity.undoHistoryEntry(e: HistEntry) {
    val p = st.patcher ?: return toast("Open a file first")
    bg {
        p.write(e.off, e.old)
        // Only touch the original file if this patch was written to it.
        val ji = p.journal.indexOfLast { it.off == e.off && it.old.contentEquals(e.old) && it.new.contentEquals(e.new) }
        if (ji >= 0) { if (p.journal[ji].through) writeThrough(e.off, e.old); p.journal.removeAt(ji) }
        history.remove(e)
        ui { refreshHistory(); renderSuggestions() }
        setStatus("Undid ${e.label}"); toast("Undid ${e.label}")
    }
}

// 6. Recently patched — newest first, max 10, in prefs so it survives rotation.
internal fun MainActivity.recentEntries(): List<List<String>> =
    (prefs.getString("recent", "") ?: "").lines().filter { it.isNotEmpty() }.map { it.split("|||") }

internal fun MainActivity.recordRecent(label: String, rvaHex: String, kind: String, value: String) {
    val list = recentEntries().toMutableList()
    list.removeAll { it.getOrNull(1) == rvaHex }
    list.add(0, listOf(label, rvaHex, kind, value))
    prefs.edit().putString("recent", list.take(10).joinToString("\n") { it.joinToString("|||") }).apply()
    refreshRecent()
}

internal fun MainActivity.refreshRecent() {
    if (!recentListReady) return
    runOnUiThread { // recordRecent runs inside bg{} — views must only change on the UI thread
        recentList.removeAllViews()
        val list = recentEntries()
        if (list.isEmpty()) {
            recentList.addView(emptyState("🕘", "Nothing patched yet", "Your latest patches appear here for one-tap reuse."))
        } else {
            list.forEach { e ->
                val label = e.getOrNull(0) ?: ""; val rvaHex = e.getOrNull(1) ?: ""
                val kind = e.getOrNull(2) ?: ""; val value = e.getOrNull(3) ?: ""
                val lbl = tv(label.replace(".", ".\u200B").replace("_", "_\u200B"), MR.style.TextAppearance_Material3_BodyMedium).apply { typeface = fontBodyMedium(); setTextColor(cOnSurface().toInt()); maxLines = 3; textSize = 13.5f }
                val use = compactBtn("Use", 2) {
                    offsetField.text = rvaHex; rvaSwitch.isChecked = true
                    val ti = types.indexOf(kind); if (ti >= 0) selectType(ti)
                    valueField.text = value; goPatch(0)
                }
                val line = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(4), 0, dp(4)) }
                line.addView(lbl, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
                line.addView(use, LinearLayout.LayoutParams(WRAP_CONTENT, dp(40)).apply { leftMargin = dp(8) })
                recentList.addView(line)
            }
        }
    }
}

// 2. Preview — show old → new WITHOUT writing anything.
internal fun MainActivity.previewBytes() {
    val p = st.patcher ?: return toast("Open a file first")
    val v = parseHexLong(offsetField.text) ?: return toast("Offset must be hex")
    val off = toFileOffset(v, rvaSwitch.isChecked) ?: return toast("Address is not inside the file")
    val data = try { resolveBytes(bytesField.text) { thumbFor(v, rvaSwitch.isChecked) } } catch (e: Exception) { return toast("Bytes: ${e.message}") }
    if (off < 0 || off + data.size > p.size()) return toast("Patch runs past the end of the file")
    val old = p.read(off, data.size)
    show(patchResult, "Preview — NOT written yet\nfile offset 0x%X\nold: %s\nnew: %s".format(off, Hex.fmt(old), Hex.fmt(data)))
}

internal fun MainActivity.previewValue() {
    val p = st.patcher ?: return toast("Open a file first")
    val v = parseHexLong(offsetField.text) ?: return toast("Offset must be hex")
    val off = toFileOffset(v, rvaSwitch.isChecked) ?: return toast("Address is not inside the file")
    val type = selectedType(); val valueTxt = valueField.text.trim()
    val data = try { Asm.returnValue(type, valueTxt, is64(), thumbFor(v, rvaSwitch.isChecked)) } catch (e: Exception) { return toast("Value: ${e.message}") }
    if (off < 0 || off + data.size > p.size()) return toast("Patch runs past the end of the file")
    val old = p.read(off, data.size)
    show(returnResult, "Preview — NOT written yet\nFunction would return $type $valueTxt\nold: %s\nnew: %s".format(Hex.fmt(old), Hex.fmt(data)))
}

// NEW: Verify last patch — re-read the bytes from the file and confirm they still
// match what was written. Catches "patched, then file reloaded / overwritten" confusion.
internal fun MainActivity.verifyLastPatch() {
    val e = lastPatch ?: return toast("No patch yet this session")
    val p = st.patcher ?: return toast("Open a file first")
    bg {
        val now = p.read(e.off, e.new.size)
        val ok = now.contentEquals(e.new)
        ui {
            themedDialog().setTitle(if (ok) "✓ Verified — patch is in the file" else "✗ NOT in the file")
                .setMessage("Address: 0x%X\n\nExpected:\n%s\n\nActually in file now:\n%s\n\n%s".format(e.off, Hex.fmt(e.new), Hex.fmt(now), if (ok) "The patch landed and is still there." else "Something changed the file after patching — re-apply it, or the file was reloaded."))
                .setPositiveButton("OK", null).show()
        }
    }
}

// 2. NEW: Verify EVERY patch in this session's history, not just the last one.
internal fun MainActivity.verifyAllPatches() {
    if (history.isEmpty()) return toast("No patches yet this session")
    val p = st.patcher ?: return toast("Open a file first")
    bg {
        val lines = ArrayList<String>(); var okN = 0
        for (e in history) {
            val now = p.read(e.off, e.new.size)
            val ok = now.contentEquals(e.new); if (ok) okN++
            lines.add((if (ok) "✓ " else "✗ ") + "${e.label}  0x%X".format(e.off) + if (ok) "" else "  (file now holds ${Hex.fmt(now)})")
        }
        val msg = "Checked ${history.size} patch(es): $okN still in the file, ${history.size - okN} changed.\n\n" + lines.joinToString("\n")
        ui { themedDialog().setTitle(if (okN == history.size) "✓ All patches verified" else "⚠ Some patches changed").setMessage(msg).setPositiveButton("OK", null).show() }
    }
}

// 6. NEW: Original vs patched — every change this session, from the history.
internal fun MainActivity.showDiff() {
    if (history.isEmpty()) return toast("No patches yet this session")
    val msg = StringBuilder("Changes this session (${history.size}):\n\n")
    history.reversed().forEach { e ->
        msg.append("${e.label}\n0x%X\n  was: ${Hex.fmt(e.old)}\n  now: ${Hex.fmt(e.new)}\n\n".format(e.off))
    }
    msg.append("Undo any single one from Start → Patch history, or Undo all to revert everything.")
    themedDialog().setTitle("All changes — original vs patched").setMessage(msg.toString()).setPositiveButton("OK", null).show()
}

// 8. Compare — last patch, old vs new, side by side in a dialog.
internal fun MainActivity.compareLastPatch() {
    val e = lastPatch ?: return toast("No patch yet this session")
    themedDialog().setTitle("Compare — ${e.label}")
        .setMessage("Address: 0x%X\n\nOLD (before):\n%s\n\nNEW (after):\n%s\n\n%s".format(e.off, Hex.fmt(e.old), Hex.fmt(e.new), if (e.old.contentEquals(e.new)) "Identical — nothing actually changed." else "Bytes differ — the patch landed."))
        .setPositiveButton("OK", null).show()
}

// ---------- PATCH TAB ----------
internal fun MainActivity.patchPage(): ScrollView {
    // Type chips: separate gradient/outline chips, same as Find categories (no toggle group)
    val typeRow = singleChipRow(types, typeButtons, curType, { selectType(it) }, 12)
    valueField = newField("Value, e.g. 10000", 1, true,
        "💡 What should the function return? For gems = 999999, for bool = true / false, for price = 0.")
    returnResult = resultText()
    val returnBox = styledResult(returnResult)
    val value = section(
        card(
            title("🟢  Make the function return a value"),
            subtitle("Easiest patch. The function stops running its old code and just returns your value. Best for getters: GetGems, IsPremium, GetHealth."),
            hint("① Pick the return type (Find shows it).  ② Type the value.  ③ Tap Patch function."),
            typeRow, valueField.asView(),
            row(btn("Preview", 2) { previewValue() }, btn("Patch function", 0) { doReturnValue() }).top(12),
            row(btn("Save preset", 2) { saveCurrentAsPreset() }, btn("Apply preset", 2) { applyPresetDialog() }).top(4),
            row(btn("Export", 2) { exportPresetDialog() }, btn("Import", 2) { pickText(MainActivity.REQ_IMPORT_PRESET) }).top(4)),
        card(title("📋  Result"), subtitle("If it says “runs past end”, your address is wrong."), returnBox)
    )
    bytesField = newField("New bytes: hex or assembly", 3, true,
        "Two ways: HEX like 1F 20 03 D5  OR  assembly like mov w0, #1; ret. Tap Presets if you're not sure.")
    lenField = newField("Bytes to read", 1, true, "How many bytes to show when you tap Read. 64 is enough to see the start of a function.")
    if (lenField.text.isBlank()) lenField.text = "64"
    patchResult = resultText()
    val patchBox = styledResult(patchResult)
    val bytes = section(
        card(
            title("🟠  Write bytes"),
            subtitle("For when you know exactly what bytes / assembly you want. Advanced — use Value tab if you're unsure."),
            bytesField.asView(),
            row(btn("Presets", 2) { showPresets() }, btn("Preview", 2) { previewBytes() }, btn("Apply", 0) { doPatch() }),
            btn("Assembly playground", 2) { showPlayground() }.top(4)),
        card(title("👀  Read bytes"), subtitle("See what's really at the address before you change it."), lenField.asView(), btn("Read at address", 1) { doRead() }.top(8)),
        card(title("📋  Result"), patchBox)
    )
    batchField = newField("Patch list", 9, true,
        "One patch per line. # = comment (ignored).")
    // The list box scrolls on its own (fixed ~10 lines tall) so you don't have to scroll the whole page.
    batchField.edit.apply {
        textSize = 12.5f
        maxLines = 10; isVerticalScrollBarEnabled = true; scrollBarStyle = View.SCROLLBARS_INSIDE_INSET
        setOnTouchListener { v, ev ->
            if (v.canScrollVertically(1) || v.canScrollVertically(-1)) v.parent.requestDisallowInterceptTouchEvent(true)
            if (ev.action == android.view.MotionEvent.ACTION_UP || ev.action == android.view.MotionEvent.ACTION_CANCEL) v.parent.requestDisallowInterceptTouchEvent(false)
            false
        }
    }
    dryCheck = sw("Dry run", false) // not shown any more: the Check and Apply list buttons decide; kept so saved state still restores
    batchResult = resultText()
    batchBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    batchResult.addTextChangedListener(object : android.text.TextWatcher {
        override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        override fun afterTextChanged(s: android.text.Editable?) { renderBatch() }
    })
    renderBatch()
    val list = section(
        card(
            title("🔵  Patch list"),
            subtitle("Patch many functions at once. Perfect for applying everything you picked in Find."),
            patchFormatGuide(),
            batchField.asView(),
            hint("Check first: it tests every line and changes nothing. If it says 0 errors, tap Apply list. Nothing is applied if any line fails.").top(4),
            row(btn("Check", 1) { runBatch(true) }, btn("Apply list", 0) { runBatch(false) }).top(8),
            row(btn("Clear", 2) { batchField.text = "" }, btn("Profiles…", 2) { showProfilesMenu() }).top(4),
            row(btn("Load .txt", 2) { pickText(MainActivity.REQ_LOAD_PATCHES) }, btn("Save .txt", 2) { saveText() }).top(4)),
        card(title("📋  Result"), batchBox, btn("Copy result", 2) { copyToClipboard("Il2Patch patch result", batchResult.text.toString()); toast("Result copied") }.top(10))
    )
    patternField = newField("Bytes with ?? wildcards", 1, true,
        "🔍 Example: FD 7B ?? A9 ?? ?? 00 91  —  ?? means “any byte”.")
    searchResult = resultText()
    val searchBox = styledResult(searchResult) { h ->
        val f = parseHexLong(h.file); val v = h.rva?.let { parseHexLong(it) }
        val use = if (rvaSwitch.isChecked && v != null) v else f
        if (use != null) { offsetField.text = "%X".format(use); goPatch(0) }
    }
    val inspectField = newField("Address (hex)", 1, true, "Opens the code at this address. Use an RVA, like the ones Find shows.")
    val search = section(
        card(
            title("🟣  Find a byte pattern"),
            subtitle("Find code by its bytes, not its address — survives game updates."),
            patternField.asView(), btn("Search", 2) { doFind() }.top(8),
            hint("Tap a match to use it as your target address.").top(6)),
        card(title("🎯  Matches"), searchBox),
        card(title("🔬  Code inspector"),
            subtitle("Read code like a disassembler: follow branches, see who calls a function, make a signature and keep notes."),
            inspectField.asView(),
            row(btn("Open", 0) { val a = parseHexLong(inspectField.text); if (a == null) toast("Type an address in hex") else openInspector(a) },
                btn("Find constant", 2) { findConstantDialog() }).top(8),
            btn("Notes & bookmarks", 2) { showNotesList() }.top(4))
    )
    // 8. Compare — last patch, old vs new, side by side.
    val compare = section(
        card(title("🔍  Compare last patch"),
            subtitle("See exactly what the last patch changed — old bytes vs new bytes."),
            row(btn("Compare last patch", 2) { compareLastPatch() }, btn("Verify last patch", 2) { verifyLastPatch() }).top(4),
            row(btn("Verify ALL patches", 2) { verifyAllPatches() }, btn("View all changes", 2) { showDiff() }).top(4))
    )
    sections = listOf(value, bytes, list, search, compare)
    // Segment chips: separate gradient/outline chips, same as Find categories (no toggle group)
    val segRowView = singleChipRow(listOf("Value", "Bytes", "List", "Search"), segButtons, curSeg, { selectSeg(it) }, 4)
    targetCard.layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = 0; bottomMargin = dp(12) }
    (segRowView.layoutParams as? LinearLayout.LayoutParams)?.bottomMargin = dp(12) // gap between the tab chips and the first card on every segment
    val pg = page(
        segRowView, targetCard, *sections.toTypedArray())
    selectSeg(curSeg); return pg
}

internal fun MainActivity.is64() = st.elf?.machine != 0x28

/**
 * 32-bit ARM only: is the code at [addr] Thumb? The mode is a property of each function, so it is only
 * known for functions found by Analyse. For anything else we refuse to guess: wrong code crashes the game.
 * (Raw hex bytes never need this.) Throws with a clear message when the mode is unknown.
 */
internal fun MainActivity.thumbFor(addr: Long?, isRva: Boolean): Boolean {
    if (is64()) return false
    val rva = if (addr == null) null else if (isRva) addr else st.elf?.toVaddr(addr)
    return rva?.let { st.dump?.thumbMode(it) }
        ?: throw IllegalStateException("32-bit library: this address is not a function found by Analyse, so I can't tell if it is Thumb or ARM code. Run Analyse first, or enter raw hex bytes.")
}

internal fun MainActivity.parseHexLong(s: String): Long? = s.trim().removePrefix("0x").removePrefix("0X").toLongOrNull(16)

internal fun MainActivity.toFileOffset(v: Long, rva: Boolean): Long? {
    val e = st.elf; return if (rva && e != null) e.toFile(v) else v
}

internal fun MainActivity.resolveBytes(text: String, thumb: () -> Boolean = { false }): ByteArray = Hex.parse(text) ?: Asm.assemble(text, is64(), thumb())

internal fun MainActivity.isWritable(uri: Uri): Boolean =
    checkCallingOrSelfUriPermission(uri, Intent.FLAG_GRANT_WRITE_URI_PERMISSION) == PackageManager.PERMISSION_GRANTED ||
        contentResolver.persistedUriPermissions.any { it.uri == uri && it.isWritePermission }

internal fun MainActivity.writeThrough(off: Long, data: ByteArray) {
    val uri = st.srcUri ?: return; if (st.apkFile != null) return
    val pfd = contentResolver.openFileDescriptor(uri, "rw") ?: throw IllegalStateException("cannot open original for writing")
    ParcelFileDescriptor.AutoCloseOutputStream(pfd).use { os ->
        val ch = os.channel; ch.position(off); ch.write(ByteBuffer.wrap(data)); ch.force(true)
    }
}

internal fun MainActivity.sha256(f: File): String = FileInputStream(f).use { sha256(it) }

internal fun MainActivity.sha256(i: InputStream): String {
    val d = java.security.MessageDigest.getInstance("SHA-256")
    val b = ByteArray(8192); while (true) { val n = i.read(b); if (n < 0) break; d.update(b, 0, n) }
    return d.digest().joinToString("") { "%02x".format(it) }
}

internal fun MainActivity.applyOne(p: Patcher, off: Long, data: ByteArray, auto: Boolean, label: String = "Patch"): ByteArray {
    st.elf?.let { if (!it.isPatchableArch) throw IllegalStateException(archNote(it) ?: "Unsupported library type") }
    val old = p.read(off, data.size)
    if (old.contentEquals(data)) { toast("Already applied: $label"); return old }
    val src = st.srcUri
    val through = auto && (src == null || st.apkFile != null || isWritable(src))
    if (auto && !through && !readOnlyWarned) { readOnlyWarned = true; toast("The original is read-only, so changes stay in the app copy. Use Save copy, or re-import the file to grant write access.") }
    p.write(off, data); p.journal.add(Patcher.Rec(off, old, data, through))
    if (through) writeThrough(off, data)
    recordHistory(HistEntry(off, old, data, label)) // 3. history + 8. last patch for Compare
    return old
}

internal fun MainActivity.selectedType(): String = types[curType.coerceIn(types.indices)]

internal fun MainActivity.doRead() {
    val p = st.patcher ?: return toast("Open a file first")
    val v = parseHexLong(offsetField.text) ?: return toast("Offset must be hex")
    val off = toFileOffset(v, rvaSwitch.isChecked) ?: return toast("Address is not inside the file")
    val len = (lenField.text.toIntOrNull() ?: 64).coerceIn(1, 4096)
    bg { val b = p.read(off, len); show(patchResult, "file offset 0x%X\n%s".format(off, Hex.dump(b, off))) }
}

internal fun MainActivity.doPatch() {
    val p = st.patcher ?: return toast("Open a file first")
    val v = parseHexLong(offsetField.text) ?: return toast("Offset must be hex")
    val off = toFileOffset(v, rvaSwitch.isChecked) ?: return toast("Address is not inside the file")
    val data = try { resolveBytes(bytesField.text) { thumbFor(v, rvaSwitch.isChecked) } } catch (e: Exception) { return toast("Bytes: ${e.message}") }
    if (off < 0 || off + data.size > p.size()) return toast("Patch runs past the end of the file")
    val auto = autoSwitch.isChecked
    bg {
        val old = applyOne(p, off, data, auto, "Bytes @ 0x%X".format(off))
        recordRecent("Bytes @ 0x%X".format(off), "%X".format(v), "bytes", bytesField.text)
        show(patchResult, "Patched file offset 0x%X\nold: %s\nnew: %s".format(off, Hex.fmt(old), Hex.fmt(data)))
        log("0x%X  %s -> %s".format(off, Hex.fmt(old), Hex.fmt(data))); setStatus("${p.journal.size} change(s) this session")
    }
}

internal fun MainActivity.doReturnValue() {
    val p = st.patcher ?: return toast("Open a file first")
    val v = parseHexLong(offsetField.text) ?: return toast("Offset must be hex")
    val off = toFileOffset(v, rvaSwitch.isChecked) ?: return toast("Address is not inside the file")
    val type = selectedType(); val valueTxt = valueField.text.trim()
    val data = try { Asm.returnValue(type, valueTxt, is64(), thumbFor(v, rvaSwitch.isChecked)) } catch (e: Exception) { return toast("Value: ${e.message}") }
    if (off < 0 || off + data.size > p.size()) return toast("Patch runs past the end of the file")
    val auto = autoSwitch.isChecked
    bg {
        val old = applyOne(p, off, data, auto, "Return $type $valueTxt")
        recordRecent("Return $type $valueTxt", "%X".format(v), type, valueTxt)
        val msg = "Function now returns " + type + " " + valueTxt + "\n" + data.size + " bytes written at file offset 0x%X\nold: %s\nnew: %s"
        show(returnResult, msg.format(off, Hex.fmt(old), Hex.fmt(data)))
        log("0x%X  return %s %s".format(off, type, valueTxt)); setStatus("${p.journal.size} change(s) this session")
    }
}

internal fun MainActivity.runBatch(dry: Boolean) {
    val p = st.patcher ?: return toast("Open a file first")
    val text = batchField.text; val rva = rvaSwitch.isChecked
    val auto = autoSwitch.isChecked; val is64 = is64()
    bg {
        val out = ArrayList<String>(); var failed = 0
        val (ops, errs) = Batch.parse(text, is64) { a -> thumbFor(a, rva) }
        for (e in errs) { failed++; out.add("ERR $e") }
        val planned = ArrayList<Pair<Batch.Op, Long>>()
        for (op in ops) {
            try {
                val base: Long
                if (op.pattern != null) {
                    val m = p.find(op.pattern, 2)
                    if (m.isEmpty()) throw IllegalStateException("pattern not found")
                    if (m.size > 1) throw IllegalStateException("pattern matches more than once, make it longer")
                    base = m[0]
                } else {
                    val v = op.offset!!
                    base = toFileOffset(v, rva) ?: throw IllegalStateException("address 0x%X is not in a file-backed segment".format(v))
                }
                val off = base + op.delta
                if (off < 0 || off + op.new.size > p.size()) throw IllegalStateException("outside the file")
                val cur = p.read(off, op.new.size)
                if (op.old != null && !cur.contentEquals(op.old)) throw IllegalStateException("old bytes differ (found ${Hex.fmt(cur)})")
                if (cur.contentEquals(op.new)) { out.add("line ${op.line}: already applied at 0x%X".format(off)); continue }
                planned.add(Pair(op, off))
                out.add("line ${op.line}: ${if (dry) "would patch" else "patch"} 0x%X  %s -> %s".format(off, Hex.fmt(cur), Hex.fmt(op.new)))
            } catch (e: Exception) { failed++; out.add("ERR line ${op.line}: ${e.message}") }
        }
        if (failed > 0) out.add("Nothing applied: $failed error(s).")
        else if (dry) out.add("Check OK: ${planned.size} patch(es) would be applied. Tap Apply list to apply them.")
        else { for ((op, off) in planned) applyOne(p, off, op.new, auto, "Batch line ${op.line}"); out.add("Applied ${planned.size} patch(es)."); setStatus("${p.journal.size} change(s) this session") }
        show(batchResult, out.joinToString("\n")); log("Batch: ${out.last()}"); if (!dry) showPatchedWithUndo(planned.size)
    }
}

internal fun MainActivity.doFind() {
    val p = st.patcher ?: return toast("Open a file first")
    val pat = BytePattern.parse(patternField.text) ?: return toast("Bad pattern")
    setStatus("Searching...")
    bg {
        val hits = p.find(pat, 200); val e = st.elf
        val labels = hits.map {
            val v = e?.toVaddr(it)
            if (v != null) "file 0x%X   RVA 0x%X".format(it, v) else "file 0x%X".format(it)
        }
        setStatus("${hits.size} match(es)${if (hits.size >= 200) " (first 200)" else ""}")
        ui {
            if (hits.isEmpty()) searchResult.text = "No matches."
            else {
                searchResult.text = labels.joinToString("\n")
                themedDialog().setTitle("${hits.size} match(es), tap to use")
                    .setItems(labels.toTypedArray()) { _, i ->
                        val f = hits[i]; val v = e?.toVaddr(f)
                        val use = if (rvaSwitch.isChecked && v != null) v else f
                        offsetField.text = "%X".format(use); goPatch(0)
                    }.setNegativeButton("Close", null).show()
            }
        }
    }
}

internal fun MainActivity.undo(all: Boolean) {
    val p = st.patcher ?: return toast("Open a file first")
    bg {
        var n = if (all) p.journal.size else minOf(1, p.journal.size)
        if (n == 0) { toast("Nothing to undo"); return@bg }
        val total = n
        while (n > 0) { val r = p.journal.removeAt(p.journal.size - 1); p.write(r.off, r.old); if (r.through) writeThrough(r.off, r.old); n-- }
        if (all) history.clear() else if (history.isNotEmpty()) history.removeAt(history.size - 1)
        ui { refreshHistory() }
        log("Undid $total change(s)"); setStatus("${p.journal.size} change(s) this session")
    }
}

// "Undo all" reverts every change of this session, so ask first.
internal fun MainActivity.confirmUndoAll() {
    val p = st.patcher ?: return toast("Open a file first")
    val n = p.journal.size
    if (n == 0) return toast("Nothing to undo")
    themedDialog().setTitle("Undo all $n change(s)?")
        .setMessage("Every patch made in this session will be reverted to the original bytes.")
        .setPositiveButton("Undo all") { _, _ -> undo(true) }
        .setNegativeButton("Cancel", null).show()
}

// Format reference above the Patch list editor: one row per line type, tap a row to add it to the list.
internal fun MainActivity.patchFormatGuide(): View {
    val rows = listOf(
        "1A2B3C: mov w0, #1; ret" to "Write assembly",
        "1A2B50: 1F 20 03 D5" to "Write raw bytes",
        "1A2B60: 00 00 80 52 => 20 00 80 52" to "Only if the old bytes match",
        "1A2B70: return long 10000" to "Make a function return a value",
        "find FD 7B ?? A9 +4: nop" to "Find a pattern, patch at +4",
        "# comment" to "Ignored")
    val box = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; setPadding(dp(14), dp(10), dp(14), dp(10)); background = outlineDrawable(Ui.R_FIELD)
    }
    box.addView(tv("FORMAT  ·  one per line, numbers in HEX", MR.style.TextAppearance_Material3_LabelLarge).apply {
        typeface = fontTitle(); textSize = 11.5f; letterSpacing = 0.08f; setTextColor(cPrimary())
    })
    for ((ex, what) in rows) {
        box.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(0, dp(7), 0, dp(3))
            addView(tv(ex, MR.style.TextAppearance_Material3_BodySmall).apply { typeface = fontMono(); textSize = 12f; setTextColor(cOnSurface()) })
            addView(hint(what).apply { textSize = 11.5f })
            setOnClickListener {
                val t = batchField.text
                batchField.text = (if (t.isEmpty() || t.endsWith("\n")) t else t + "\n") + ex
                batchField.edit.setSelection(batchField.text.length)
            }
        })
    }
    box.addView(hint("Tap an example to add it to the list.").apply { textSize = 11.5f; setPadding(0, dp(6), 0, 0) })
    return box
}
