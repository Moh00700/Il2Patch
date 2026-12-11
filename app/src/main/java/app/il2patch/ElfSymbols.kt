package app.il2patch

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

// Generic ELF Analyse: reads the named functions of ANY .so (exported or in the symbol table) so they can be
// matched with the same name hints as IL2CPP. No metadata needed. Pure Kotlin, no Android classes.

object ElfSymbols {
    class Sym(val name: String, val addr: Long, val size: Long, val thumb: Boolean)
    class Result(val syms: List<Sym>, val source: String)

    private class Reader(val r: RandomAccessFile) {
        val len = r.length()
        fun bytes(off: Long, n: Int): ByteArray? {
            if (off < 0 || n < 0 || off + n > len) return null
            val b = ByteArray(n); r.seek(off); r.readFully(b); return b
        }
        fun buf(off: Long, n: Int): ByteBuffer? = bytes(off, n)?.let { ByteBuffer.wrap(it).order(ByteOrder.LITTLE_ENDIAN) }
    }

    private const val MAX_TABLE = 64L shl 20 // never read more than 64 MB for one table

    fun read(file: File): Result {
        RandomAccessFile(file, "r").use { raf ->
            val rd = Reader(raf)
            val h = rd.buf(0, 64) ?: return Result(emptyList(), "none")
            if (h.get(0) != 0x7F.toByte() || h.get(1) != 'E'.code.toByte()) return Result(emptyList(), "none")
            val is64 = h.get(4).toInt() == 2
            val machine = h.getShort(18).toInt() and 0xFFFF
            val fromSections = bySections(rd, h, is64, machine)
            if (fromSections.isNotEmpty()) return Result(fromSections, "symbol table")
            val fromDyn = byDynamic(rd, h, is64, machine, ElfInfo.parse(file))
            return Result(fromDyn, if (fromDyn.isEmpty()) "none" else "dynamic table")
        }
    }

    // ---- via section headers (.symtab / .dynsym + their string tables)
    private fun bySections(rd: Reader, h: ByteBuffer, is64: Boolean, machine: Int): List<Sym> {
        val shoff = if (is64) h.getLong(0x28) else h.getInt(0x20).toLong() and 0xFFFFFFFFL
        val shentsize = (if (is64) h.getShort(0x3A) else h.getShort(0x2E)).toInt() and 0xFFFF
        val shnum = (if (is64) h.getShort(0x3C) else h.getShort(0x30)).toInt() and 0xFFFF
        if (shoff <= 0 || shnum == 0 || shentsize < (if (is64) 64 else 40) || shnum > 4096) return emptyList()
        val table = rd.buf(shoff, shentsize * shnum) ?: return emptyList()
        class Sec(val type: Int, val off: Long, val size: Long, val link: Int, val entsize: Long)
        val secs = (0 until shnum).map { i ->
            val b = i * shentsize
            if (is64) Sec(table.getInt(b + 4), table.getLong(b + 24), table.getLong(b + 32), table.getInt(b + 40), table.getLong(b + 56))
            else Sec(table.getInt(b + 4), table.getInt(b + 16).toLong() and 0xFFFFFFFFL, table.getInt(b + 20).toLong() and 0xFFFFFFFFL,
                table.getInt(b + 24), table.getInt(b + 36).toLong() and 0xFFFFFFFFL)
        }
        val out = LinkedHashMap<String, Sym>()
        // .symtab (type 2) first: it is the fullest. .dynsym (type 11) adds anything it lacks.
        for (wantType in intArrayOf(2, 11)) for (s in secs) {
            if (s.type != wantType || s.link !in secs.indices || s.size > MAX_TABLE) continue
            val str = secs[s.link]
            if (str.size > MAX_TABLE) continue
            val symBuf = rd.buf(s.off, s.size.toInt()) ?: continue
            val strBuf = rd.bytes(str.off, str.size.toInt()) ?: continue
            collect(symBuf, strBuf, is64, machine, out)
        }
        return out.values.toList()
    }

    // ---- via PT_DYNAMIC (library with no section headers)
    private fun byDynamic(rd: Reader, h: ByteBuffer, is64: Boolean, machine: Int, elf: ElfInfo?): List<Sym> {
        if (elf == null) return emptyList()
        val phoff = if (is64) h.getLong(32) else h.getInt(28).toLong() and 0xFFFFFFFFL
        val phentsize = (if (is64) h.getShort(54) else h.getShort(42)).toInt() and 0xFFFF
        val phnum = (if (is64) h.getShort(56) else h.getShort(44)).toInt() and 0xFFFF
        if (phnum == 0 || phnum > 512 || phentsize < 32) return emptyList()
        val ph = rd.buf(phoff, phentsize * phnum) ?: return emptyList()
        var dynOff = -1L; var dynSize = 0L
        for (i in 0 until phnum) {
            val b = i * phentsize
            if (ph.getInt(b) == 2) { // PT_DYNAMIC
                if (is64) { dynOff = ph.getLong(b + 8); dynSize = ph.getLong(b + 32) }
                else { dynOff = ph.getInt(b + 4).toLong() and 0xFFFFFFFFL; dynSize = ph.getInt(b + 16).toLong() and 0xFFFFFFFFL }
            }
        }
        if (dynOff < 0 || dynSize <= 0 || dynSize > (1 shl 20)) return emptyList()
        val dyn = rd.buf(dynOff, dynSize.toInt()) ?: return emptyList()
        var symtab = 0L; var strtab = 0L; var strsz = 0L; var hash = 0L; var gnu = 0L
        val step = if (is64) 16 else 8
        var p = 0
        while (p + step <= dyn.capacity()) {
            val tag = if (is64) dyn.getLong(p) else dyn.getInt(p).toLong()
            val v = if (is64) dyn.getLong(p + 8) else dyn.getInt(p + 4).toLong() and 0xFFFFFFFFL
            when (tag) { 4L -> hash = v; 5L -> strtab = v; 6L -> symtab = v; 10L -> strsz = v; 0x6ffffef5L -> gnu = v }
            if (tag == 0L) break
            p += step
        }
        if (symtab == 0L || strtab == 0L || strsz <= 0 || strsz > MAX_TABLE) return emptyList()
        val symOff = elf.toFile(symtab) ?: return emptyList()
        val strOff = elf.toFile(strtab) ?: return emptyList()
        val entSize = if (is64) 24 else 16
        val count: Long = when {
            hash != 0L -> elf.toFile(hash)?.let { rd.buf(it, 8)?.getInt(4)?.toLong()?.and(0xFFFFFFFFL) } ?: 0L
            gnu != 0L -> elf.toFile(gnu)?.let { gnuSymCount(rd, it, is64) } ?: 0L
            else -> 0L
        }
        if (count <= 0 || count * entSize > MAX_TABLE) return emptyList()
        val symBuf = rd.buf(symOff, (count * entSize).toInt()) ?: return emptyList()
        val strBuf = rd.bytes(strOff, strsz.toInt()) ?: return emptyList()
        val out = LinkedHashMap<String, Sym>()
        collect(symBuf, strBuf, is64, machine, out)
        return out.values.toList()
    }

    /** Number of dynamic symbols from a DT_GNU_HASH table (the table does not store it directly). */
    private fun gnuSymCount(rd: Reader, off: Long, is64: Boolean): Long {
        val hd = rd.buf(off, 16) ?: return 0
        val nbuckets = hd.getInt(0).toLong() and 0xFFFFFFFFL
        val symoffset = hd.getInt(4).toLong() and 0xFFFFFFFFL
        val bloom = hd.getInt(8).toLong() and 0xFFFFFFFFL
        if (nbuckets > (1 shl 22) || bloom > (1 shl 22)) return 0
        val bucketsOff = off + 16 + bloom * (if (is64) 8 else 4)
        val buckets = rd.buf(bucketsOff, (nbuckets * 4).toInt()) ?: return 0
        var maxSym = 0L
        for (i in 0 until nbuckets.toInt()) maxSym = maxOf(maxSym, buckets.getInt(i * 4).toLong() and 0xFFFFFFFFL)
        if (maxSym < symoffset) return symoffset
        val chainOff = bucketsOff + nbuckets * 4
        var idx = maxSym
        while (true) {
            val w = rd.buf(chainOff + (idx - symoffset) * 4, 4) ?: return idx + 1
            if ((w.getInt(0) and 1) != 0) return idx + 1
            idx++
            if (idx - symoffset > (1 shl 22)) return 0
        }
    }

    /** Appends named, defined functions of one symbol table to [out] (first definition of a name wins). */
    private fun collect(sy: ByteBuffer, str: ByteArray, is64: Boolean, machine: Int, out: MutableMap<String, Sym>) {
        val ent = if (is64) 24 else 16
        val n = sy.capacity() / ent
        for (i in 1 until n) {
            val b = i * ent
            val nameIdx: Int; val info: Int; val shndx: Int; val value: Long; val size: Long
            if (is64) {
                nameIdx = sy.getInt(b); info = sy.get(b + 4).toInt() and 0xFF; shndx = sy.getShort(b + 6).toInt() and 0xFFFF
                value = sy.getLong(b + 8); size = sy.getLong(b + 16)
            } else {
                nameIdx = sy.getInt(b); value = sy.getInt(b + 4).toLong() and 0xFFFFFFFFL; size = sy.getInt(b + 8).toLong() and 0xFFFFFFFFL
                info = sy.get(b + 12).toInt() and 0xFF; shndx = sy.getShort(b + 14).toInt() and 0xFFFF
            }
            val type = info and 0xF
            if ((type != 2 && type != 10) || shndx == 0 || value == 0L || nameIdx <= 0 || nameIdx >= str.size) continue
            var e = nameIdx; while (e < str.size && str[e] != 0.toByte()) e++
            if (e == nameIdx) continue
            val name = String(str, nameIdx, e - nameIdx, Charsets.ISO_8859_1)
            val thumb = machine == 0x28 && (value and 1L) == 1L
            val addr = if (machine == 0x28) value and 1L.inv() else value
            if (!out.containsKey(name)) out[name] = Sym(name, addr, size, thumb)
        }
    }
}

/** Splits a native function name into (namespace, class, method): JNI and Itanium C++ names; others stay as they are. */
object NativeName {
    data class Parts(val ns: String, val cls: String, val method: String)

    fun split(raw: String): Parts {
        if (raw.startsWith("Java_")) jni(raw)?.let { return it }
        if (raw.startsWith("_ZN")) cpp(raw)?.let { return it }
        if (raw.startsWith("_Z") && raw.length > 2 && raw[2].isDigit()) cppFree(raw)?.let { return it }
        return Parts("", "", raw)
    }

    private fun jni(raw: String): Parts? {
        val body = raw.removePrefix("Java_").substringBefore("__") // "__sig" = overload signature
        val parts = ArrayList<String>(); val sb = StringBuilder()
        var i = 0
        while (i < body.length) {
            val c = body[i]
            if (c == '_' && i + 1 < body.length) {
                when (body[i + 1]) {
                    '1' -> { sb.append('_'); i += 2; continue }
                    '2' -> { sb.append(';'); i += 2; continue }
                    '3' -> { sb.append('['); i += 2; continue }
                    '0' -> if (i + 6 <= body.length) {
                        val code = body.substring(i + 2, i + 6).toIntOrNull(16)
                        if (code != null) { sb.append(code.toChar()); i += 6; continue }
                    }
                }
                parts.add(sb.toString()); sb.setLength(0); i++; continue
            }
            if (c == '_') { parts.add(sb.toString()); sb.setLength(0); i++; continue }
            sb.append(c); i++
        }
        parts.add(sb.toString())
        val p = parts.filter { it.isNotEmpty() }
        if (p.size < 2) return null
        return Parts(p.dropLast(2).joinToString("."), p[p.size - 2], p.last())
    }

    private fun ids(rest: String, nested: Boolean): List<String>? {
        val out = ArrayList<String>()
        var i = 0
        while (i < rest.length) {
            val c = rest[i]
            when {
                c.isDigit() -> {
                    var j = i; while (j < rest.length && rest[j].isDigit()) j++
                    val n = rest.substring(i, j).toIntOrNull() ?: return null
                    if (n <= 0 || j + n > rest.length) return null
                    out.add(rest.substring(j, j + n)); i = j + n
                    if (!nested) return out
                }
                c == 'C' && i + 1 < rest.length && rest[i + 1] in '1'..'3' && out.isNotEmpty() -> { out.add(out.last()); i += 2 }
                c == 'D' && i + 1 < rest.length && rest[i + 1] in '0'..'2' && out.isNotEmpty() -> { out.add("~" + out.last()); i += 2 }
                c == 'S' && rest.startsWith("St", i) && out.isEmpty() -> { out.add("std"); i += 2 }
                c == 'E' -> return out
                (c == 'K' || c == 'V' || c == 'r') && out.isEmpty() -> i++
                else -> return if (out.isEmpty()) null else out // templates (I...E) etc: keep what was read so far
            }
        }
        return out
    }

    private fun fromIds(l: List<String>): Parts? = when {
        l.isEmpty() -> null
        l.size == 1 -> Parts("", "", l[0])
        else -> Parts(l.dropLast(2).joinToString("::"), l[l.size - 2], l.last())
    }

    private fun cpp(raw: String): Parts? = ids(raw.substring(3), true)?.let { fromIds(it) }
    private fun cppFree(raw: String): Parts? = ids(raw.substring(2), false)?.let { fromIds(it) }
}

/** Builds Find-tab suggestions from named native functions. Same name rules as IL2CPP; the return type is unknown. */
object GenericAnalysis {
    class Output(val suggestions: List<Suggestion>, val thumb: Map<Long, Boolean>, val named: Int)

    private val noisePrefix = listOf("_ZNSt", "_ZNKSt", "_ZSt", "_ZNSs", "_ZN9__gnu", "_ZN10__cxxabiv", "_Znw", "_Zna", "_Zdl", "_Zda",
        "__cxa", "__gxx", "__aeabi", "__gnu", "_Unwind", "__emutls", "__atomic", "__sync", "__ndk")

    /** C++ runtime / compiler helpers (libc++, cxxabi, ...): never what you want to patch, and they bury the real names. */
    fun isNoise(name: String): Boolean = name.contains("__ndk1") || noisePrefix.any { name.startsWith(it) }

    fun run(all: List<ElfSymbols.Sym>, toFile: (Long) -> Long?): Output {
        val syms = all.filter { !isNoise(it.name) }
        val hinted = ArrayList<Suggestion>()
        val plain = ArrayList<Suggestion>()
        val thumb = HashMap<Long, Boolean>()
        for (s in syms) {
            thumb[s.addr] = s.thumb
            val p = NativeName.split(s.name)
            val off = toFile(s.addr) ?: -1L
            val row = MethodRow("native", p.ns, p.cls, p.method, s.addr, off, "?", emptyList(), emptyList(), false, 0L)
            val found = Hints.classify(row)
            if (found.isNotEmpty()) hinted.addAll(found)
            else plain.add(Suggestion("Functions", p.cls, p.method, s.addr, off, "?", "()", "", "",
                "Name has no known hint and the return type is unknown. Plain return = does nothing (fine for void functions). Read the bytes first.", 1))
        }
        val ranked = Hints.rank(hinted).distinctBy { it.rva }
        val seen = ranked.map { it.rva }.toHashSet()
        val rest = plain.filter { it.rva !in seen }.distinctBy { it.rva }.sortedWith(compareBy({ it.cls }, { it.method }))
        return Output(ranked + rest, thumb, syms.size)
    }
}
