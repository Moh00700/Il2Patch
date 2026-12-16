package app.il2patch

/**
 * Settings + saved data in one small JSON file. Pure Kotlin (own tiny JSON reader/writer for a flat object),
 * so it is unit-tested on the JVM without Android. Nothing about loaded games is included.
 */
object SettingsBackup {
    const val MARKER = "il2patch-settings"
    /** Settings that "Reset all settings" puts back to default. */
    val SETTING_KEYS = setOf("night", "theme_id", "def_rva", "gems", "def_auto", "haptic", "no_anim", "compact", "fullscreen", "font_pct", "upd_freq", "wifi_only", "perf")
    /** User data worth keeping across phones. */
    private val DATA_KEYS = setOf("profile_names", "presets_v2", "smart_profiles", "favs", "search_history")

    fun isBackedUp(key: String) = key in SETTING_KEYS || key in DATA_KEYS || key.startsWith("profile::") || key.startsWith("profile_fp::") || key.startsWith("notes::")

    /** [all] is SharedPreferences.getAll(). Unknown keys and unsupported value types are left out. */
    fun export(all: Map<String, *>, version: String): String {
        val sb = StringBuilder("{\n  \"app\": ").append(quote(MARKER)).append(",\n  \"version\": ").append(quote(version)).append(",\n  \"data\": {")
        var first = true
        for (k in all.keys.sorted()) {
            if (!isBackedUp(k)) continue
            val v = all[k]
            val text = when (v) { is Boolean, is Int, is Long -> v.toString(); is Float -> v.toString(); is String -> quote(v); else -> continue }
            sb.append(if (first) "\n    " else ",\n    ").append(quote(k)).append(": ").append(text); first = false
        }
        return sb.append(if (first) "}\n}" else "\n  }\n}").toString()
    }

    /** Returns the entries to restore (String / Boolean / Int / Long / Float), or null if [text] is not a settings backup. */
    fun parse(text: String): Map<String, Any>? {
        val root = (Reader(text).readValue() as? Map<*, *>) ?: return null
        if (root["app"] != MARKER) return null
        val data = root["data"] as? Map<*, *> ?: return null
        val out = LinkedHashMap<String, Any>()
        for ((k, v) in data) {
            if (k !is String || !isBackedUp(k) || v == null) continue
            when (v) {
                is Boolean, is String, is Int, is Long -> out[k] = v
                is Double -> out[k] = v.toFloat()
            }
        }
        return out
    }

    private fun quote(s: String): String {
        val sb = StringBuilder("\"")
        for (c in s) when {
            c == '"' -> sb.append("\\\""); c == '\\' -> sb.append("\\\\")
            c == '\n' -> sb.append("\\n"); c == '\r' -> sb.append("\\r"); c == '\t' -> sb.append("\\t")
            c < ' ' -> sb.append(String.format("\\u%04x", c.code))
            else -> sb.append(c)
        }
        return sb.append('"').toString()
    }

    /** Minimal JSON reader: objects, arrays, strings, numbers, true/false/null. Returns null on any syntax error. */
    private class Reader(val s: String) {
        var i = 0
        fun readValue(): Any? = try { val v = value(); ws(); if (i == s.length) v else null } catch (_: Exception) { null }
        private fun ws() { while (i < s.length && s[i].isWhitespace()) i++ }
        private fun value(): Any? {
            ws()
            return when (val c = s[i]) {
                '{' -> { i++; val m = LinkedHashMap<String, Any?>(); ws()
                    if (s[i] == '}') { i++; return m }
                    while (true) { ws(); val k = str(); ws(); expect(':'); m[k] = value(); ws()
                        if (s[i] == ',') { i++; continue }; expect('}'); return m } ; @Suppress("UNREACHABLE_CODE") m }
                '[' -> { i++; val l = ArrayList<Any?>(); ws()
                    if (s[i] == ']') { i++; return l }
                    while (true) { l.add(value()); ws(); if (s[i] == ',') { i++; continue }; expect(']'); return l } ; @Suppress("UNREACHABLE_CODE") l }
                '"' -> str()
                't' -> lit("true", true); 'f' -> lit("false", false); 'n' -> lit("null", null)
                else -> if (c == '-' || c.isDigit()) num() else throw IllegalArgumentException("bad json")
            }
        }
        private fun expect(c: Char) { if (s[i] != c) throw IllegalArgumentException("expected $c"); i++ }
        private fun lit(w: String, v: Any?): Any? { if (!s.startsWith(w, i)) throw IllegalArgumentException("bad literal"); i += w.length; return v }
        private fun num(): Any {
            val st = i; i++
            while (i < s.length && (s[i].isDigit() || s[i] in ".eE+-")) i++
            val t = s.substring(st, i)
            return t.toIntOrNull() ?: t.toLongOrNull() ?: t.toDouble()
        }
        private fun str(): String {
            expect('"'); val sb = StringBuilder()
            while (true) {
                val c = s[i++]
                when (c) {
                    '"' -> return sb.toString()
                    '\\' -> when (val e = s[i++]) {
                        'n' -> sb.append('\n'); 'r' -> sb.append('\r'); 't' -> sb.append('\t'); 'b' -> sb.append('\b')
                        'u' -> { sb.append(s.substring(i, i + 4).toInt(16).toChar()); i += 4 }
                        else -> sb.append(e)
                    }
                    else -> sb.append(c)
                }
            }
        }
    }
}
