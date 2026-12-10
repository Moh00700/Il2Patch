package app.il2patch

/**
 * Reads the plain-text results of the Bytes, Value and Search tabs (preview, patched, read, matches)
 * into pieces the screen can draw as a tidy card. The plain text stays the source of truth.
 */
object ResultReport {
    enum class Tone { GOOD, WARN, NEUTRAL }

    class Hit(val file: String, val rva: String?)

    class Parsed(
        val headline: String?, val tone: Tone, val facts: List<Pair<String, String>>,
        val old: String?, val new: String?, val dump: List<String>, val hits: List<Hit>,
        val message: String?, val other: List<String>
    ) {
        val isEmpty get() = headline == null && facts.isEmpty() && old == null && new == null && dump.isEmpty() && hits.isEmpty() && other.isEmpty()
    }

    private val patchedRe = Regex("^Patched file offset (0x[0-9A-Fa-f]+)$")
    private val offsetRe = Regex("^file offset (0x[0-9A-Fa-f]+)$")
    private val writtenRe = Regex("^(\\d+) bytes written at file offset (0x[0-9A-Fa-f]+)$")
    private val nowRe = Regex("^Function now returns (.+)$")
    private val wouldRe = Regex("^Function would return (.+)$")
    private val hitRe = Regex("^file (0x[0-9A-Fa-f]+)(?:\\s+RVA (0x[0-9A-Fa-f]+))?$")
    private val dumpRe = Regex("^[0-9A-Fa-f]{8}  .*")

    fun parse(raw: String): Parsed {
        var headline: String? = null; var tone = Tone.NEUTRAL
        val facts = ArrayList<Pair<String, String>>(); val dump = ArrayList<String>(); val hits = ArrayList<Hit>(); val other = ArrayList<String>()
        var old: String? = null; var new: String? = null; var message: String? = null
        for (l in raw.lines().map { it.trimEnd() }.filter { it.isNotBlank() }) {
            val patched = patchedRe.find(l); val off = offsetRe.find(l); val written = writtenRe.find(l)
            val now = nowRe.find(l); val would = wouldRe.find(l); val hit = hitRe.find(l)
            when {
                l == "Nothing yet." || l == "No matches." -> message = l
                l.startsWith("Preview") -> { headline = "Preview: nothing written yet"; tone = Tone.WARN }
                patched != null -> { headline = "Patched"; tone = Tone.GOOD; facts.add("File offset" to patched.groupValues[1]) }
                now != null -> { headline = "Patched"; tone = Tone.GOOD; facts.add("Now returns" to now.groupValues[1]) }
                would != null -> facts.add("Would return" to would.groupValues[1])
                written != null -> { facts.add("Bytes written" to written.groupValues[1]); facts.add("File offset" to written.groupValues[2]) }
                off != null -> facts.add("File offset" to off.groupValues[1])
                l.startsWith("old: ") -> old = l.removePrefix("old: ")
                l.startsWith("new: ") -> new = l.removePrefix("new: ")
                hit != null -> hits.add(Hit(hit.groupValues[1], hit.groupValues[2].ifEmpty { null }))
                dumpRe.matches(l) -> dump.add(l)
                else -> other.add(l)
            }
        }
        if (dump.isNotEmpty() && headline == null) headline = "Bytes read"
        return Parsed(headline, tone, facts, old, new, dump, hits, message, other)
    }
}
