package app.il2patch

/** Try-it box: type assembly, see the bytes it becomes and how they read back. */
object Playground {
    fun run(text: String, is64: Boolean): String {
        if (text.isBlank()) return "Type some assembly, for example:  mov w0, #1; ret"
        val bytes = try { Asm.assemble(text, is64) } catch (e: AsmError) { return "Error: " + (e.message ?: "cannot assemble") } catch (e: Exception) { return "Error: " + (e.message ?: e.javaClass.simpleName) }
        val hex = bytes.joinToString(" ") { "%02X".format(it) }
        return "BYTES\n$hex\n\nREADS BACK AS\n" + Disasm.listing(bytes, 0L, 16, is64)
    }
}
