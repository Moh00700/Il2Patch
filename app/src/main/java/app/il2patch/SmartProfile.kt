package app.il2patch

/**
 * One patched function, remembered by NAME instead of address.
 * Addresses (RVAs) change in every game update; class + method + parameters usually do not,
 * so a profile saved on one version can be re-applied to the next one.
 */
data class ProfileEntry(
    val cls: String,
    val method: String,
    val params: String,
    val ret: String,
    val kind: String,
    val value: String
) {
    companion object {
        fun of(s: Suggestion) = ProfileEntry(s.cls, s.method, s.params, s.ret, s.kind, s.value)
    }
}

object SmartProfile {
    /** Result of matching a saved profile against the suggestions of the currently loaded game. */
    class Resolved(
        val matched: List<Pair<ProfileEntry, Suggestion>>,
        val missing: List<ProfileEntry>
    )

    /**
     * Match each entry to exactly one suggestion:
     *  1. same class + method + parameters (+ return type)
     *  2. same class + method + parameters
     *  3. same class + method, only if that name is unique (overloads would be a guess)
     * Anything else is reported as missing instead of patching the wrong function.
     */
    fun resolve(entries: List<ProfileEntry>, suggestions: List<Suggestion>): Resolved {
        val byName = suggestions.groupBy { it.cls + "\u0000" + it.method }
        val matched = ArrayList<Pair<ProfileEntry, Suggestion>>()
        val missing = ArrayList<ProfileEntry>()
        val used = HashSet<Long>()
        for (e in entries) {
            val c = byName[e.cls + "\u0000" + e.method].orEmpty()
            val pick = c.firstOrNull { it.params == e.params && it.ret == e.ret }
                ?: c.firstOrNull { it.params == e.params }
                ?: c.singleOrNull()
            if (pick == null || !used.add(pick.rva)) missing.add(e) else matched.add(e to pick)
        }
        return Resolved(matched, missing)
    }

    /** The suggestion with the profile's saved return type and value, so the saved choice wins. */
    fun withSavedValue(e: ProfileEntry, s: Suggestion) = Suggestion(
        s.category, s.cls, s.method, s.rva, s.fileOff, s.ret, s.params, e.kind, e.value, s.note, s.score
    )

    /** Search text: words must ALL match; a word starting with "-" must NOT match. */
    class Query private constructor(private val yes: List<String>, private val no: List<String>) {
        val isEmpty get() = yes.isEmpty() && no.isEmpty()
        /** [hay] is the lower-case searchable text, [rvaHex] the lower-case hex address. */
        fun matches(hay: String, rvaHex: String): Boolean {
            fun hit(t: String): Boolean {
                if (hay.contains(t)) return true
                val h = t.removePrefix("0x")
                return h.length >= 3 && h.all { it in '0'..'9' || it in 'a'..'f' } && rvaHex.contains(h)
            }
            return yes.all { hit(it) } && no.none { hit(it) }
        }
        companion object {
            fun parse(q: String): Query {
                val yes = ArrayList<String>(); val no = ArrayList<String>()
                for (w in q.lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }) {
                    if (w.length > 1 && w.startsWith("-")) no.add(w.substring(1)) else yes.add(w)
                }
                return Query(yes, no)
            }
        }
    }
}
