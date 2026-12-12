package app.il2patch

// Pure parsers (no Android) behind the What's new, Update available and Open-source licences dialogs.
// They turn the plain text (CHANGELOG.md / Release notes / third_party_licenses.txt) into small lists
// that the dialogs draw as styled cards. Unit-tested in DocParsersTest.

object ChangelogDoc {
    data class Item(val tag: String?, val text: String)
    data class Section(val title: String?, val items: List<Item>)

    private val tagRe = Regex("^([A-Za-z][A-Za-z0-9 ]{0,15}):\\s+(.+)$")

    /** Markdown / bullet text -> sections of items. "# " title lines are skipped; with stopAtEarlier the
     *  "## Earlier" section and everything after it is dropped (the update dialog shows only the latest). */
    fun parse(raw: String, stopAtEarlier: Boolean = false): List<Section> {
        val out = ArrayList<Section>()
        var title: String? = null
        var items = ArrayList<Item>()
        fun flush() { if (items.isNotEmpty()) out.add(Section(title, items)); items = ArrayList() }
        for (line in raw.lines()) {
            val l = line.trim()
            if (l.isEmpty()) continue
            // GitHub adds "**Full Changelog**: <compare url>" to release notes; the dialog has its own button for that.
            if (l.replace("*", "").trim().startsWith("Full Changelog", ignoreCase = true)) continue
            if (l.startsWith("## ")) {
                if (stopAtEarlier && l.contains("Earlier", ignoreCase = true)) break
                flush(); title = l.removePrefix("## ").trim(); continue
            }
            if (l.startsWith("# ")) continue
            val body = when {
                l.startsWith("- ") -> l.substring(2).trim()
                l.startsWith("• ") -> l.substring(2).trim()
                l.startsWith("* ") -> l.substring(2).trim()
                else -> l
            }
            if (body.isEmpty()) continue
            val m = tagRe.find(body)
            items.add(if (m != null) Item(m.groupValues[1].trim(), m.groupValues[2].trim()) else Item(null, body))
        }
        flush()
        return out
    }

    fun itemCount(sections: List<Section>): Int = sections.sumOf { it.items.size }
}

object LicenseDoc {
    data class Entry(val name: String, val notes: List<String>, val url: String?)
    data class Group(val title: String, val entries: List<Entry>)
    data class Text(val title: String, val body: String)
    data class Doc(val title: String, val intro: String, val groups: List<Group>, val texts: List<Text>)

    private val urlRe = Regex("https?://[^\\s)]+")
    private val headRe = Regex("^[A-Z][A-Z ]+( \\(.*\\))?$")

    fun parse(raw: String): Doc {
        val lines = raw.lines()
        val sep = lines.indexOfFirst { it.trim().startsWith("=====") }
        val head = if (sep >= 0) lines.subList(0, sep) else lines
        val tail = if (sep >= 0) lines.subList(sep, lines.size) else emptyList()

        var title = ""
        val intro = ArrayList<String>()
        val groups = ArrayList<Group>()
        var gTitle: String? = null
        var entries = ArrayList<Entry>()
        var eName: String? = null
        var eLines = ArrayList<String>()
        fun endEntry() {
            val n = eName ?: return
            fun bare(x: String) = x.trim().removePrefix("(").removeSuffix(")")
            val urlLines = eLines.map { bare(it) }.filter { urlRe.matchEntire(it) != null }
            val url = urlLines.lastOrNull() ?: urlRe.find(eLines.joinToString("\n"))?.value
            val notes = eLines.map { it.trim() }.filter { it.isNotEmpty() && urlRe.matchEntire(bare(it)) == null }
            entries.add(Entry(n, notes, url)); eName = null; eLines = ArrayList()
        }
        fun endGroup() { endEntry(); val t = gTitle; if (t != null) groups.add(Group(t, entries)); entries = ArrayList(); gTitle = null }
        for (line in head) {
            val l = line.trimEnd()
            val t = l.trim()
            if (title.isEmpty() && t.isNotEmpty()) { title = t; continue }
            if (t.isNotEmpty() && headRe.matches(t) && !l.startsWith(" ")) { endGroup(); gTitle = t; continue }
            if (gTitle == null) { if (t.isNotEmpty()) intro.add(t); continue }
            if (l.startsWith("- ")) { endEntry(); eName = l.substring(2).trim(); continue }
            if (eName != null && t.isNotEmpty()) eLines.add(l)
        }
        endGroup()

        val texts = ArrayList<Text>()
        var cur = ArrayList<String>()
        fun endText() {
            val body = cur.dropWhile { it.isBlank() }
            if (body.isNotEmpty()) texts.add(Text(body.first().trim(), body.drop(1).joinToString("\n").trim()))
            cur = ArrayList()
        }
        for (line in tail) { if (line.trim().startsWith("=====")) endText() else cur.add(line) }
        endText()
        return Doc(title, intro.joinToString(" "), groups, texts)
    }
}

object UpdateProgress {
    /** "3.2 / 12.0 MB  ·  27%" (total <= 0 = unknown size: only the MB downloaded). */
    fun label(done: Long, total: Long): String {
        fun mb(b: Long) = String.format(java.util.Locale.US, "%.1f", b / 1048576.0)
        return if (total > 0) mb(done) + " / " + mb(total) + " MB  ·  " + percent(done, total) + "%" else mb(done) + " MB"
    }
    fun percent(done: Long, total: Long): Int = if (total <= 0) 0 else ((done * 100) / total).toInt().coerceIn(0, 100)
}

object AbiPick {
    private val order = listOf("arm64-v8a", "armeabi-v7a", "x86_64", "x86")
    /** "lib/arm64-v8a/libil2cpp.so" -> "arm64-v8a" ("" when the path has no abi folder). */
    fun abiOf(path: String): String = path.split("/").let { if (it.size >= 3 && it[0] == "lib") it[1] else "" }
    fun rank(abi: String): Int = order.indexOf(abi).let { if (it < 0) 99 else it }
    /** Short plain-words description of an architecture, and whether this app can patch it. */
    fun describe(abi: String): String = when (abi) {
        "arm64-v8a" -> "64-bit ARM  ·  almost every modern phone"
        "armeabi-v7a" -> "32-bit ARM  ·  older phones and some games"
        "x86_64" -> "64-bit Intel  ·  emulators. Cannot be patched here"
        "x86" -> "32-bit Intel  ·  old emulators. Cannot be patched here"
        else -> "Unknown architecture"
    }
    fun sizeText(size: Long): String = if (size > 0) String.format(java.util.Locale.US, "%.1f MB", size / 1048576.0) else ""
    fun label(path: String, size: Long, recommended: Boolean): String {
        val abi = abiOf(path).ifEmpty { path }
        val mb = if (size > 0) String.format(java.util.Locale.US, "  ·  %.1f MB", size / 1048576.0) else ""
        return abi + mb + if (recommended) "  (recommended)" else ""
    }
}

/** "Ads • 12" / "All (0)" -> ("Ads", "12"). Items without a trailing count give (item, null). */
internal fun splitCount(item: String): Pair<String, String?> {
    val m = Regex("^(.*?)\\s*(?:•\\s*|\\()(\\d+)\\)?$").find(item.trim()) ?: return Pair(item, null)
    return Pair(m.groupValues[1].ifBlank { item }, m.groupValues[2])
}

/** Text for the Find suggestion cards: readable names for compiler-generated members, and the effect line. */
object SugText {
    class Name(val title: String, val owner: String, val badge: String?)

    /** "<GetNextStarChance>b__139_0" in "<>c" -> title "GetNextStarChance", badge "lambda", owner "closure". */
    fun name(cls: String, method: String): Name {
        val m = Regex("^<([^>]+)>([a-z])__.*").find(method)
        val title: String; val badge: String?
        if (m != null) {
            title = m.groupValues[1]
            badge = when (m.groupValues[2]) { "b", "c" -> "lambda"; "d" -> "coroutine"; "g" -> "local function"; else -> "generated" }
        } else { title = method; badge = null }
        val owner = when {
            cls.isBlank() -> ""
            cls.startsWith("<>c") -> "closure"
            cls.startsWith("<") -> Regex("^<([^>]*)>").find(cls)?.groupValues?.get(1)?.ifEmpty { "generated" } ?: cls
            else -> cls
        }
        return Name(title, owner, badge)
    }

    /** ("Returns 999999", "float") or ("Returns true", null) for bool. */
    fun effect(kind: String, value: String): Pair<String, String?> =
        if (kind == "bool") Pair("Returns $value", null) else Pair("Returns $value", kind)
}

/** Folds long runs of near-identical suggestion cards: show the first [keep], hide the rest behind one row. */
object SugFold {
    class Run(val key: String, val start: Int, val count: Int)

    fun runs(keys: List<String>, minRun: Int = 6): List<Run> {
        val out = ArrayList<Run>()
        var i = 0
        while (i < keys.size) {
            var j = i
            while (j < keys.size && keys[j] == keys[i]) j++
            if (j - i >= minRun) out.add(Run(keys[i], i, j - i))
            i = j
        }
        return out
    }
}
