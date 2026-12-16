package app.il2patch

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * A short fingerprint of a libil2cpp.so: its GNU build-id when it has one, otherwise its size.
 * A saved profile remembers it, so loading that profile on another version of the game can warn
 * that the addresses probably point at different code.
 */
object ElfId {
    fun fingerprint(file: File): String {
        val id = try { buildId(file) } catch (_: Exception) { null }
        return if (id != null) "bid:$id" else "len:" + file.length()
    }

    fun buildId(file: File): String? {
        RandomAccessFile(file, "r").use { r ->
            val head = ByteArray(64)
            val n = r.read(head)
            if (n < 52 || head[0] != 0x7F.toByte() || head[1] != 'E'.code.toByte() || head[2] != 'L'.code.toByte() || head[3] != 'F'.code.toByte()) return null
            val is64 = head[4].toInt() == 2
            val bb = ByteBuffer.wrap(head).order(ByteOrder.LITTLE_ENDIAN)
            val phoff: Long; val phentsize: Int; val phnum: Int
            if (is64) {
                if (n < 64) return null
                phoff = bb.getLong(32); phentsize = bb.getShort(54).toInt() and 0xFFFF; phnum = bb.getShort(56).toInt() and 0xFFFF
            } else {
                phoff = bb.getInt(28).toLong() and 0xFFFFFFFFL; phentsize = bb.getShort(42).toInt() and 0xFFFF; phnum = bb.getShort(44).toInt() and 0xFFFF
            }
            if (phnum == 0 || phnum > 512 || phentsize < 32 || phoff <= 0 || phoff + phentsize.toLong() * phnum > r.length()) return null
            val table = ByteArray(phentsize * phnum)
            r.seek(phoff); r.readFully(table)
            val tb = ByteBuffer.wrap(table).order(ByteOrder.LITTLE_ENDIAN)
            for (i in 0 until phnum) {
                val b = i * phentsize
                if (tb.getInt(b) != 4) continue // PT_NOTE
                val off: Long; val size: Long
                if (is64) { off = tb.getLong(b + 8); size = tb.getLong(b + 32) }
                else { off = tb.getInt(b + 4).toLong() and 0xFFFFFFFFL; size = tb.getInt(b + 16).toLong() and 0xFFFFFFFFL }
                if (size <= 0 || size > 65536 || off < 0 || off + size > r.length()) continue
                val notes = ByteArray(size.toInt())
                r.seek(off); r.readFully(notes)
                parseNotes(notes)?.let { return it }
            }
        }
        return null
    }

    /** Finds the GNU build-id (note type 3, owner "GNU") inside the bytes of one note segment. */
    fun parseNotes(notes: ByteArray): String? {
        val nb = ByteBuffer.wrap(notes).order(ByteOrder.LITTLE_ENDIAN)
        var p = 0
        while (p + 12 <= notes.size) {
            val nameSz = nb.getInt(p); val descSz = nb.getInt(p + 4); val type = nb.getInt(p + 8)
            if (nameSz < 0 || descSz < 0) return null
            val nameAt = p + 12
            val descAt = nameAt + ((nameSz + 3) and 3.inv())
            val next = descAt + ((descSz + 3) and 3.inv())
            if (descAt.toLong() + descSz > notes.size || next < p) return null
            if (type == 3 && nameSz == 4 && String(notes, nameAt, 3) == "GNU" && descSz in 1..64)
                return (0 until descSz).joinToString("") { "%02x".format(notes[descAt + it]) }
            p = next
        }
        return null
    }

    /** Short form for messages. */
    fun short(fp: String): String = if (fp.startsWith("bid:")) "build " + fp.substring(4, minOf(fp.length, 12)) else fp.replace("len:", "size ") + " bytes"
}
