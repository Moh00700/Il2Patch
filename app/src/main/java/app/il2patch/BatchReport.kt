package app.il2patch

/**
 * Reads the plain-text result of Check / Apply list into rows the screen can draw as a tidy list.
 * The plain text stays the source of truth (it is what gets saved, restored and copied).
 */
object BatchReport {
    enum class Kind { PATCH, SKIP, ERROR }

    class Row(
        val kind: Kind,
        val line: Int,          // line number in the patch list (0 = not tied to a line)
        val addr: String,       // "0x11FA3C4" or ""
        val old: String,        // bytes before, hex text
        val new: String,        // bytes after, hex text
        val msg: String,        // error text / note
        val applied: Boolean    // true = already written, false = only checked
    )

    class Parsed(val rows: List<Row>, val verdict: String?, val verdictOk: Boolean, val other: List<String>) {
        val patches get() = rows.count { it.kind == Kind.PATCH }
        val skipped get() = rows.count { it.kind == Kind.SKIP }
        val errors get() = rows.count { it.kind == Kind.ERROR }
    }

    private val patchRe = Regex("^line (\\d+): (would patch|patch) (0x[0-9A-Fa-f]+)\\s+(.*?) -> (.*)$")
    private val skipRe = Regex("^line (\\d+): already applied at (0x[0-9A-Fa-f]+)\\s*$")
    private val errRe = Regex("^ERR (?:line (\\d+): )?(.*)$")

    fun parse(raw: String): Parsed {
        val rows = ArrayList<Row>(); val other = ArrayList<String>()
        var verdict: String? = null; var ok = true
        for (l in raw.lines().map { it.trimEnd() }.filter { it.isNotBlank() }) {
            val mp = patchRe.find(l)
            if (mp != null) {
                rows.add(Row(Kind.PATCH, mp.groupValues[1].toInt(), mp.groupValues[3], mp.groupValues[4], mp.groupValues[5], "", mp.groupValues[2] == "patch"))
                continue
            }
            val ms = skipRe.find(l)
            if (ms != null) { rows.add(Row(Kind.SKIP, ms.groupValues[1].toInt(), ms.groupValues[2], "", "", "already applied", true)); continue }
            val me = errRe.find(l)
            if (me != null) { rows.add(Row(Kind.ERROR, me.groupValues[1].toIntOrNull() ?: 0, "", "", "", me.groupValues[2], false)); continue }
            when {
                l.startsWith("Check OK") || l.startsWith("Applied ") -> { verdict = l; ok = true }
                l.startsWith("Nothing applied") -> { verdict = l; ok = false }
                else -> other.add(l)
            }
        }
        return Parsed(rows, verdict, ok, other)
    }

    /** Errors first, then everything else in list order. */
    fun sorted(rows: List<Row>): List<Row> = rows.sortedWith(compareBy({ it.kind != Kind.ERROR }, { it.line }))
}
