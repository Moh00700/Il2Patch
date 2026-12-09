package app.il2patch

import java.util.Locale

/** Turns the analyser's plain-text report into labelled rows so the UI can show it as a tidy table. */
internal object TechReport {
    class Row(val key: String, val value: String)
    /** status: "ok", "differs" (code table size differs from metadata) or "missing". */
    class Asm(val name: String, val status: String, val codeEntries: Int, val methods: Int, val note: String)
    class Parsed(val ok: Boolean, val summary: List<Row>, val assemblies: List<Asm>, val notes: List<String>, val raw: String)

    private fun n(s: String): String = try { String.format(Locale.US, "%,d", s.toLong()) } catch (_: Exception) { s }

    private val reMetaVersion = Regex("""^Metadata version: (.+)$""")
    private val reAssemblies = Regex("""^Assemblies: (\d+), type definitions: (\d+)$""")
    private val reTypeDef = Regex("""^Type definition size: (\d+) bytes.*$""")
    private val reMethodDef = Regex("""^Method definition size: (\d+) bytes, methods in metadata: (\d+)$""")
    private val reAnalysed = Regex("""^Assemblies analysed: (\d+) of (\d+).*$""")
    private val reLibrary = Regex("""^Library: (\S+), (\d+) load segments$""")
    private val reReloc = Regex("""^Relocations: (.*?),\s*(\d+) relative entries$""")
    private val reTypeTable = Regex("""^Type table: (\d+) entries at (0x[0-9A-Fa-f]+)$""")
    private val reMethods = Regex("""^Methods: (\d+), with code address: (\d+)$""")
    private val reNames = Regex("""^Found (\d+) assembly name strings.*$""")
    private val reAsmOk = Regex("""^\s+(.+?): (ok|count differs) \((\d+) code entries, (\d+) methods\)$""")
    private val reAsmMissing = Regex("""^\s+(.+?): (name not found in the library|no code module found)$""")

    fun parse(raw: String): Parsed {
        val ok = raw.trimStart().startsWith("Done.")
        val summary = ArrayList<Row>(); val asms = ArrayList<Asm>(); val notes = ArrayList<String>()
        if (!ok) return Parsed(false, summary, asms, notes, raw)
        for (line in raw.lines().drop(1)) {
            if (line.isBlank()) continue
            var m: MatchResult?
            m = reAsmOk.matchEntire(line); if (m != null) {
                asms.add(Asm(m.groupValues[1], if (m.groupValues[2] == "ok") "ok" else "differs", m.groupValues[3].toInt(), m.groupValues[4].toInt(), "")); continue }
            m = reAsmMissing.matchEntire(line); if (m != null) { asms.add(Asm(m.groupValues[1], "missing", 0, 0, m.groupValues[2])); continue }
            val t = line.trim()
            m = reMetaVersion.matchEntire(t); if (m != null) { summary.add(Row("Metadata version", m.groupValues[1])); continue }
            m = reAssemblies.matchEntire(t); if (m != null) { summary.add(Row("Assemblies", m.groupValues[1])); summary.add(Row("Type definitions", n(m.groupValues[2]))); continue }
            m = reTypeDef.matchEntire(t); if (m != null) { summary.add(Row("Type record size", m.groupValues[1] + " bytes")); continue }
            m = reMethodDef.matchEntire(t); if (m != null) { summary.add(Row("Method record size", m.groupValues[1] + " bytes")); summary.add(Row("Methods in metadata", n(m.groupValues[2]))); continue }
            m = reAnalysed.matchEntire(t); if (m != null) { summary.add(Row("Analysed", m.groupValues[1] + " of " + m.groupValues[2])); continue }
            m = reLibrary.matchEntire(t); if (m != null) { summary.add(Row("Library", m.groupValues[1] + " · " + m.groupValues[2] + " segments")); continue }
            m = reReloc.matchEntire(t); if (m != null) { summary.add(Row("Relocations", m.groupValues[1] + " · " + n(m.groupValues[2]) + " entries")); continue }
            if (t.startsWith("Relocations: ")) { summary.add(Row("Relocations", t.removePrefix("Relocations: "))); continue }
            m = reTypeTable.matchEntire(t); if (m != null) { summary.add(Row("Type table", n(m.groupValues[1]) + " entries @ " + m.groupValues[2])); continue }
            if (t.startsWith("Type table NOT found")) { summary.add(Row("Type table", "not found")); notes.add(t); continue }
            m = reMethods.matchEntire(t); if (m != null) { summary.add(Row("Methods", n(m.groupValues[1]))); summary.add(Row("With code address", n(m.groupValues[2]))); continue }
            m = reNames.matchEntire(t); if (m != null) { summary.add(Row("Name strings found", m.groupValues[1])); continue }
            notes.add(t)
        }
        return Parsed(true, summary, asms, notes, raw)
    }

    /** Problems first, then the biggest assemblies. */
    fun sorted(a: List<Asm>): List<Asm> = a.sortedWith(compareBy<Asm>({ if (it.status == "ok") 1 else 0 }, { -it.methods }, { it.name }))
}
