package app.il2patch

/** A patch list as plain text that can be sent in any chat app and pasted into Il2Patch on another phone. */
object Recipe {
    const val MAGIC = "IL2RECIPE1"
    class Data(val name: String, val game: String, val patches: String)

    fun encode(name: String, game: String, patches: String): String {
        val n = name.replace('\n', ' ').trim()
        val g = game.replace('\n', ' ').trim()
        return "$MAGIC\nname: $n\ngame: $g\n---\n" + patches.trim() + "\n"
    }

    /** Null when [text] is not a recipe. Tolerates extra text around it (a chat message, quotes). */
    fun decode(text: String): Data? {
        val lines = text.replace("\r", "").lines()
        val start = lines.indexOfFirst { it.trim() == MAGIC }
        if (start < 0) return null
        var name = ""; var game = ""; var i = start + 1
        while (i < lines.size && lines[i].trim() != "---") {
            val l = lines[i].trim()
            if (l.startsWith("name:")) name = l.removePrefix("name:").trim()
            else if (l.startsWith("game:")) game = l.removePrefix("game:").trim()
            i++
        }
        if (i >= lines.size) return null
        val body = lines.drop(i + 1).joinToString("\n").trim()
        if (name.isEmpty() || body.isEmpty()) return null
        return Data(name, game, body)
    }
}
