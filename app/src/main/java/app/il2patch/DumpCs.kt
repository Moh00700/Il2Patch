package app.il2patch

/**
 * Text in the layout of Il2CppDumper's dump.cs: "// Image", "// Namespace", the class line with its
 * TypeDefIndex, then every method with a "// RVA: … Offset: … VA: …" comment above it.
 * Il2Patch reads methods only, so there are no fields, properties or base classes in this output.
 */
object DumpCs {
    fun hex(v: Long): String = if (v < 0) "-1" else "0x%X".format(v)

    /** "public static", "private virtual", … from the metadata method flags. */
    fun modifiers(flags: Int, isStatic: Boolean): String {
        if (flags == 0) return if (isStatic) "static" else ""
        val access = when (flags and 7) { 1 -> "private"; 2 -> "private protected"; 3 -> "internal"; 4 -> "protected"; 5 -> "protected internal"; 6 -> "public"; else -> "" }
        val parts = ArrayList<String>()
        if (access.isNotEmpty()) parts.add(access)
        if (flags and 0x10 != 0) parts.add("static")
        if (flags and 0x400 != 0) parts.add("abstract") else if (flags and 0x40 != 0 && flags and 0x20 == 0) parts.add("virtual")
        return parts.joinToString(" ")
    }

    private fun addressComment(rva: Long, off: Long) =
        if (rva > 0) "// RVA: ${hex(rva)} Offset: ${hex(off)} VA: ${hex(rva)}" else "// RVA: -1 Offset: -1 VA: 0x0"

    fun methodLine(r: MethodRow): String {
        val mods = modifiers(r.flags, r.isStatic)
        val abstract = r.flags and 0x400 != 0
        return (if (mods.isEmpty()) "" else "$mods ") + r.ret + " " + r.name + r.paramText() + (if (abstract) ";" else " { }")
    }

    /** One class: [rows] are the methods of the same type. */
    fun type(rows: List<MethodRow>, typeIndex: Int): String {
        if (rows.isEmpty()) return ""
        val sb = StringBuilder()
        sb.append("// Namespace: ").append(rows[0].ns).append('\n')
        sb.append("class ").append(rows[0].cls).append(" // TypeDefIndex: ").append(typeIndex).append("\n{\n")
        sb.append("\t// Methods\n")
        for (r in rows) sb.append('\n').append('\t').append(addressComment(r.rva, r.fileOff)).append("\n\t").append(methodLine(r)).append('\n')
        return sb.append("}\n\n").toString()
    }

    /** The suggestions in the same layout, grouped by class, each with its category and patch line in comments. */
    fun suggestions(sugg: List<Suggestion>, version: Int, arch: String): String {
        val sb = StringBuilder("// Il2Patch suggestions, dump.cs layout\n// Metadata version: $version  Arch: $arch\n// Guesses from names: verify before use.\n\n")
        val byClass = sugg.distinctBy { it.rva }.sortedWith(compareBy({ it.cls }, { it.method })).groupBy { it.cls }
        for ((cls, list) in byClass) {
            sb.append("class ").append(cls).append("\n{\n")
            for (s in list) {
                sb.append("\n\t// ").append(s.category).append(" | patch: ").append(s.patch()).append(" | batch: ").append(s.batchLine()).append('\n')
                if (s.note.isNotBlank()) sb.append("\t// ").append(s.note.replace('\n', ' ')).append('\n')
                sb.append('\t').append(addressComment(s.rva, s.fileOff)).append("\n\t")
                sb.append(s.ret).append(' ').append(s.method).append(if (s.params.startsWith("(")) s.params else "(" + s.params + ")").append(" { }\n")
            }
            sb.append("}\n\n")
        }
        return sb.toString()
    }
}
