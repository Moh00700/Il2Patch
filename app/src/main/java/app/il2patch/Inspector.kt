package app.il2patch

import android.graphics.Typeface
import android.text.InputType
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

// Code inspector: browse ARM64 code, follow branches, see who calls a function, make a signature,
// find constants, keep notes. The scanning itself is in CodeScan.kt (pure, unit tested).

// ---------------- shared helpers ----------------

/** Runs [f] on every chunk of executable code: (bytes, length, address of the first byte). */
internal fun MainActivity.forEachCodeChunk(f: (ByteArray, Int, Long) -> Unit) {
    val p = st.patcher ?: return
    val e = st.elf ?: return
    val segs = e.segments.filter { it.exec }.ifEmpty { e.segments }
    for (s in segs) {
        var done = 0L
        while (done < s.fileSize) {
            val n = minOf(1L shl 20, s.fileSize - done).toInt()
            val b = p.read(s.fileOff + done, n)
            if (b.isEmpty()) break
            f(b, b.size, s.vaddr + done)
            done += n
        }
    }
}

/** Method start addresses from Analyse, cached. Null until Analyse has run. Call from a background thread. */
internal fun MainActivity.addrMap(): AddrMap? {
    val d = st.dump ?: return null
    if (AppState.addrMapFor === d) return AppState.addrMap
    val l = ArrayList<Pair<Long, String>>()
    try { d.forEachMethod { r -> if (r.rva > 0) l.add(r.rva to (r.cls + "." + r.name)) } } catch (_: Exception) { return null }
    val m = AddrMap(l)
    AppState.addrMap = m; AppState.addrMapFor = d
    return m
}

/** Every B / BL in the file, indexed by target. The first call scans the whole library (a few seconds). */
internal fun MainActivity.callIndex(): CallIndex? {
    val p = st.patcher ?: return null
    val key = p.file.absolutePath + ":" + p.file.length()
    AppState.callIndex?.let { if (AppState.callIndexKey == key) return it }
    val b = CallIndex.Builder()
    forEachCodeChunk { c, n, v -> CodeScan.edges(c, n, v) { s, t -> b.add(s, t) } }
    val ix = b.build()
    AppState.callIndex = ix; AppState.callIndexKey = key
    return ix
}

private fun MainActivity.notesKey(): String = "notes::" + (currentGameId() ?: "none")
internal fun MainActivity.notesList(): List<Notes.Entry> = Notes.parse(prefs.getString(notesKey(), "") ?: "")
internal fun MainActivity.saveNotes(l: List<Notes.Entry>) { prefs.edit().putString(notesKey(), Notes.serialize(l)).apply() }

private fun addrLabel(a: Long): String = "%X  ".format(a) + (AppState.addrMap?.label(a)?.takeIf { !it.startsWith("0x") } ?: "")

internal fun MainActivity.showAddrList(title: String, items: List<Pair<String, Long?>>, onPick: (Long) -> Unit) {
    val shown = items.take(400)
    themedDialog().setTitle(title)
        .setItems(shown.map { it.first }.toTypedArray()) { _, i -> shown[i].second?.let(onPick) }
        .setNegativeButton("Close", null).show()
}

// ---------------- the inspector ----------------

internal fun MainActivity.openInspector(start: Long) {
    val e = st.elf; val p = st.patcher
    if (e == null || p == null) return toast("Load a game file first")
    if (e.machine != 0xB7) return toast("The inspector reads ARM64 code only (this file is ${e.archName()})")
    if (e.toFile(start) == null) return toast("That address is not inside the code of this file")
    bg { addrMap(); ui { showInspector(start) } }
}

private fun MainActivity.showInspector(start: Long) {
    val e = st.elf ?: return
    val p = st.patcher ?: return
    var cur = start and 3L.inv()
    val back = ArrayList<Long>()
    val page = 36
    val head = TextView(this).apply { typeface = Typeface.create(fontMono(), Typeface.BOLD); textSize = 13f; setTextColor(cPrimary()) }
    val noteView = TextView(this).apply { textSize = 12f; typeface = fontBody(); setTextColor(cWarning()); visibility = View.GONE }
    val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    val scroll = ScrollView(this).apply { addView(list) }
    lateinit var renderFn: () -> Unit

    fun goTo(a: Long, push: Boolean) {
        if (e.toFile(a) == null) return toast("That address is outside the code in this file")
        if (push) back.add(cur)
        cur = a and 3L.inv()
        renderFn(); scroll.scrollTo(0, 0)
    }

    renderFn = {
        list.removeAllViews()
        val off = e.toFile(cur)
        val bytes = if (off == null) null else try { p.read(off, page * 4) } catch (_: Exception) { null }
        val notes = notesList()
        val map = AppState.addrMap
        head.text = "0x%X   %s".format(cur, map?.label(cur)?.takeIf { !it.startsWith("0x") } ?: "")
        val n0 = Notes.get(notes, cur)
        noteView.text = if (n0 == null) "" else (if (n0.star) "★ " else "✎ ") + n0.text
        noteView.visibility = if (n0 == null) View.GONE else View.VISIBLE
        if (bytes == null || bytes.size < 4) {
            list.addView(TextView(this).apply { text = "Nothing to show at this address."; setTextColor(cOnVariant()) })
        } else {
            for (i in 0 until bytes.size / 4) {
                val pc = cur + i * 4L
                val w = CodeScan.word(bytes, i * 4)
                val t = CodeScan.branchTarget(w, pc)
                val note = Notes.get(notes, pc)
                var s = "%X  %08X  %s".format(pc, w, Disasm.arm64(w, pc))
                if (t != null && map != null) s += "   ; " + map.label(t)
                if (note != null) s += "   ; " + (if (note.star) "★ " else "") + note.text
                list.addView(TextView(this).apply {
                    text = s; typeface = fontMono(); textSize = 11.5f; setPadding(0, dp(5), 0, dp(5))
                    setTextColor(if (t != null) cPrimary() else cOnSurface())
                    if (t != null) setOnClickListener { goTo(t, true) }
                    setOnLongClickListener { editNote(pc) { renderFn() }; true }
                })
            }
        }
    }

    val navRow = row(
        compactBtn("◀ Back", 2) { if (back.isNotEmpty()) { cur = back.removeAt(back.size - 1); renderFn(); scroll.scrollTo(0, 0) } },
        compactBtn("▲", 2) { goTo(cur - 4L * (page / 2), false) },
        compactBtn("▼", 2) { goTo(cur + 4L * (page / 2), false) },
        compactBtn("Go to…", 2) {
            val input = EditText(this).apply { hint = "Address, hex"; typeface = fontMono(); inputType = InputType.TYPE_CLASS_TEXT }.also { tintEdit(it) }
            themedDialog().setTitle("Go to address").setView(input)
                .setPositiveButton("Go") { _, _ -> parseHexLong(input.text.toString())?.let { goTo(it, true) } ?: toast("Type an address in hex") }
                .setNegativeButton("Cancel", null).show()
        })
    val toolRow = row(
        compactBtn("Who calls", 1) { showXrefs(cur) { goTo(it, true) } },
        compactBtn("Call tree", 1) { showCallTree(cur) { goTo(it, true) } },
        compactBtn("Signature", 1) { showSignature(cur) },
        compactBtn("Note ★", 1) { editNote(cur) { renderFn() } })

    val root = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(8), dp(18), 0)
        addView(head); addView(noteView)
        addView(scroll, LinearLayout.LayoutParams(MATCH_PARENT, dp(320)).apply { topMargin = dp(6) })
        addView(navRow, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(8) })
        addView(toolRow, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(4) })
        addView(TextView(context).apply { text = "Tap a blue line to follow the branch. Long-press a line to add a note."; textSize = 11.5f; setTextColor(cOnVariant()); setPadding(0, dp(8), 0, 0) })
    }
    renderFn()
    themedDialog().setTitle("Code inspector").setView(root).setNegativeButton("Close", null).show()
}

// ---------------- who calls / call tree ----------------

internal fun MainActivity.showXrefs(target: Long, onPick: (Long) -> Unit) {
    setStatus("Scanning code for callers…"); toast("Scanning code. The first time takes a few seconds.")
    bg {
        val ix = callIndex() ?: return@bg toast("Load a game file first")
        val callers = ix.callersOf(target)
        ui {
            setStatus("Ready")
            if (callers.isEmpty()) toast("Nothing branches straight to 0x%X. The game may call it through a table (virtual or delegate calls).".format(target))
            else showAddrList("Called from (${callers.size})", callers.map { addrLabel(it) to it }, onPick)
        }
    }
}

internal fun MainActivity.showCallTree(at: Long, onPick: (Long) -> Unit) {
    setStatus("Building the call tree…"); toast("Scanning code. The first time takes a few seconds.")
    bg {
        val ix = callIndex() ?: return@bg toast("Load a game file first")
        val p = st.patcher ?: return@bg
        val e = st.elf ?: return@bg
        val m = AppState.addrMap
        fun fn(a: Long): Long = m?.find(a)?.first ?: a
        val startFn = fn(at)
        val items = ArrayList<Pair<String, Long?>>()
        val callers = ix.callersOf(startFn).map { fn(it) }.distinct()
        items.add("▲ CALLED BY (${callers.size})" to null)
        for (c in callers.take(40)) {
            items.add(("   " + addrLabel(c)) to c)
            for (cc in ix.callersOf(c).map { fn(it) }.distinct().take(6)) items.add(("        ↑ " + addrLabel(cc)) to cc)
        }
        val off = e.toFile(startFn)
        val callees = if (off == null) emptyList() else CodeScan.callees(p.read(off, 8192), startFn)
        items.add("▼ CALLS (${callees.size})" to null)
        for (c in callees.take(40)) {
            items.add(("   " + addrLabel(c)) to c)
            val o2 = e.toFile(c)
            if (o2 != null) for (cc in CodeScan.callees(p.read(o2, 4096), c).take(6)) items.add(("        ↓ " + addrLabel(cc)) to cc)
        }
        ui { setStatus("Ready"); showAddrList("Call tree: " + addrLabel(startFn).trim(), items, onPick) }
    }
}

// ---------------- signature ----------------

internal fun MainActivity.showSignature(start: Long) {
    val p = st.patcher ?: return
    val e = st.elf ?: return
    val off = e.toFile(start) ?: return toast("That address is not inside the code of this file")
    setStatus("Making a signature…")
    bg {
        val code = p.read(off, 200)
        var sig = ""; var matches = 0
        for (n in intArrayOf(10, 16, 24, 36, 48)) {
            if (n * 4 > code.size + 16 && sig.isNotEmpty()) break
            val s = CodeScan.signature(code, n)
            val pat = BytePattern.parse(s) ?: continue
            sig = s; matches = p.find(pat, 3).size
            if (matches == 1) break
        }
        ui {
            setStatus("Ready")
            if (sig.isEmpty()) return@ui toast("Could not make a signature here")
            val verdict = when {
                matches == 1 -> "Unique in this file. It should still find this function after a game update, as long as the code itself does not change."
                matches == 0 -> "Not found again, so the file may have changed while reading."
                else -> "Matches $matches or more places, so it is not unique. Pick a different function or add bytes by hand."
            }
            themedDialog().setTitle("Signature at 0x%X".format(start))
                .setMessage(sig + "\n\n" + verdict)
                .setPositiveButton("Use in Search") { _, _ -> patternField.text = sig; goPatch(3) }
                .setNeutralButton("Copy") { _, _ -> copyText("signature", sig); toast("Signature copied") }
                .setNegativeButton("Close", null).show()
        }
    }
}

// ---------------- notes and bookmarks ----------------

internal fun MainActivity.editNote(rva: Long, after: () -> Unit) {
    val old = Notes.get(notesList(), rva)
    val input = EditText(this).apply { hint = "Note, e.g. gem counter"; setText(old?.text ?: "") }.also { tintEdit(it) }
    val star = android.widget.CheckBox(this).apply { text = "★ Bookmark"; isChecked = old?.star ?: false; setTextColor(cOnSurface()) }
    val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(8), dp(20), 0); addView(input); addView(star) }
    themedDialog().setTitle("Note at 0x%X".format(rva)).setView(col)
        .setPositiveButton("Save") { _, _ -> saveNotes(Notes.set(notesList(), rva, input.text.toString(), star.isChecked)); after() }
        .setNeutralButton("Remove") { _, _ -> saveNotes(Notes.set(notesList(), rva, "", false)); after() }
        .setNegativeButton("Cancel", null).show()
}

internal fun MainActivity.showNotesList() {
    val l = notesList()
    if (l.isEmpty()) return toast("No notes yet. Long-press a line in the inspector to add one.")
    bg {
        addrMap()
        ui {
            showAddrList("Notes & bookmarks", l.sortedWith(compareBy({ !it.star }, { it.rva })).map {
                ((if (it.star) "★ " else "✎ ") + addrLabel(it.rva).trim() + (if (it.text.isEmpty()) "" else "  —  " + it.text)) to it.rva
            }) { openInspector(it) }
        }
    }
}

// ---------------- find a constant ----------------

internal fun MainActivity.findConstantDialog() {
    if (st.patcher == null || st.elf == null) return toast("Load a game file first")
    val input = EditText(this).apply { hint = "e.g. 1000 or 0x3E8"; typeface = fontMono(); inputType = InputType.TYPE_CLASS_TEXT }.also { tintEdit(it) }
    themedDialog().setTitle("Find a constant")
        .setMessage("Finds code that loads or compares this number (mov, mov + movk, cmp). Whole numbers up to 4294967295.")
        .setView(input)
        .setPositiveButton("Search") { _, _ ->
            val t = input.text.toString().trim()
            val v = if (t.startsWith("0x", true)) t.substring(2).toLongOrNull(16) else t.toLongOrNull()
            if (v == null || v < 0 || v > 0xFFFFFFFFL) toast("Enter a whole number from 0 to 4294967295") else runConstantSearch(v)
        }.setNegativeButton("Cancel", null).show()
}

private fun MainActivity.runConstantSearch(value: Long) {
    if (st.elf?.machine != 0xB7) return toast("Constant search reads ARM64 code only")
    setStatus("Searching for $value…"); toast("Searching the code…")
    bg {
        val hits = ArrayList<CodeScan.ConstHit>()
        forEachCodeChunk { c, n, v -> if (hits.size < 400) CodeScan.constants(c, n, v, value) { if (hits.size < 400) hits.add(it) } }
        addrMap()
        ui {
            setStatus("Ready")
            if (hits.isEmpty()) toast("Nothing loads or compares $value directly")
            else showAddrList("$value found in ${hits.size}${if (hits.size >= 400) "+" else ""} places",
                hits.map { (addrLabel(it.addr).trim() + "   [" + it.kind + "]") to it.addr }) { openInspector(it) }
        }
    }
}
