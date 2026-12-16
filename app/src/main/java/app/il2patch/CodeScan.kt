package app.il2patch

/**
 * ARM64 code scanning used by the Code inspector: branch targets, who calls whom, constants and signatures.
 * Everything here works on plain byte arrays so it can be tested without a phone.
 */
object CodeScan {
    const val RET = 0xD65F03C0.toInt()

    fun word(b: ByteArray, i: Int): Int =
        (b[i].toInt() and 0xFF) or ((b[i + 1].toInt() and 0xFF) shl 8) or ((b[i + 2].toInt() and 0xFF) shl 16) or ((b[i + 3].toInt() and 0xFF) shl 24)

    private fun sext(v: Int, bits: Int): Long = (v.toLong() shl (64 - bits)) shr (64 - bits)

    fun isBl(w: Int) = (w ushr 26) == 0x25
    fun isB(w: Int) = (w ushr 26) == 0x05

    /** Target of B / BL, else null. */
    fun callTarget(w: Int, pc: Long): Long? =
        if (isBl(w) || isB(w)) pc + sext(w and 0x3FFFFFF, 26) * 4 else null

    /** Target of any direct branch worth following: B, BL, B.cond, CBZ/CBNZ, TBZ/TBNZ. */
    fun branchTarget(w: Int, pc: Long): Long? {
        callTarget(w, pc)?.let { return it }
        if (w and 0xFF000010.toInt() == 0x54000000) return pc + sext((w shr 5) and 0x7FFFF, 19) * 4
        if (w and 0x7E000000 == 0x34000000) return pc + sext((w shr 5) and 0x7FFFF, 19) * 4
        if (w and 0x7E000000 == 0x36000000) return pc + sext((w shr 5) and 0x3FFF, 14) * 4
        return null
    }

    /** Calls every B / BL in [len] bytes of [chunk] (first byte at address [vaddr]) as sink(source, target). */
    fun edges(chunk: ByteArray, len: Int, vaddr: Long, sink: (Long, Long) -> Unit) {
        var i = 0
        while (i + 4 <= len) {
            val pc = vaddr + i
            callTarget(word(chunk, i), pc)?.let { sink(pc, it) }
            i += 4
        }
    }

    /**
     * Functions called from the function that starts at [start]; [code] holds its bytes. Approximate:
     * it stops at the first RET, and an unconditional B counts as a call only when it jumps back before [start].
     */
    fun callees(code: ByteArray, start: Long): List<Long> {
        val out = LinkedHashSet<Long>()
        var i = 0
        while (i + 4 <= code.size) {
            val w = word(code, i); val pc = start + i
            if (w == RET) break
            if (isBl(w)) out.add(callTarget(w, pc)!!)
            else if (isB(w)) { val t = callTarget(w, pc)!!; if (t < start) out.add(t) }
            i += 4
        }
        return out.toList()
    }

    // ---- constants

    class ConstHit(val addr: Long, val kind: String)

    /** MOV (and MOVZ+MOVK pairs up to 32 bits) and CMP with immediate that produce [value]. */
    fun constants(chunk: ByteArray, len: Int, vaddr: Long, value: Long, sink: (ConstHit) -> Unit) {
        if (value < 0) return
        var i = 0
        while (i + 4 <= len) {
            val w = word(chunk, i); val pc = vaddr + i
            if (w and 0x7F800000 == 0x52800000) { // MOVZ
                val hw = (w shr 21) and 3; val imm = ((w shr 5) and 0xFFFF).toLong() shl (hw * 16)
                if (imm == value) sink(ConstHit(pc, "mov"))
                else if (hw == 0 && value > 0xFFFF && value <= 0xFFFFFFFFL && i + 8 <= len) {
                    val n = word(chunk, i + 4)
                    if (n and 0x7F800000 == 0x72800000 && ((n shr 21) and 3) == 1 && (n and 31) == (w and 31)) {
                        val full = imm or (((n shr 5) and 0xFFFF).toLong() shl 16)
                        if (full == value) sink(ConstHit(pc, "mov+movk"))
                    }
                }
            } else if (w and 0x7F00001F == 0x7100001F) { // CMP Rn, #imm12 {, LSL #12}
                val imm = ((w shr 10) and 0xFFF).toLong() shl (if ((w shr 22) and 1 == 1) 12 else 0)
                if (imm == value) sink(ConstHit(pc, "cmp"))
            }
            i += 4
        }
    }

    // ---- signatures

    /** Which bits of an instruction stay the same when the game moves (a rebuilt game changes addresses, not opcodes). */
    private fun keepMask(prevWasAdrp: Boolean, w: Int): Int = when {
        isBl(w) || isB(w) -> 0xFC000000.toInt()
        w and 0xFF000010.toInt() == 0x54000000 -> 0xFF00001F.toInt()
        w and 0x7E000000 == 0x34000000 -> 0xFF00001F.toInt()
        w and 0x7E000000 == 0x36000000 -> 0xFFF8001F.toInt()
        w and 0x9F000000.toInt() == 0x90000000.toInt() || w and 0x9F000000.toInt() == 0x10000000 -> 0x9F00001F.toInt()
        w and 0x3B000000 == 0x18000000 -> 0xFF00001F.toInt()
        prevWasAdrp && (w and 0x7F000000 == 0x11000000 || w and 0x3B000000 == 0x39000000) -> 0xFFC003FF.toInt()
        else -> -1
    }

    private fun isAdrp(w: Int) = w and 0x9F000000.toInt() == 0x90000000.toInt()

    /** "FD 7B BF A9 ?? ?? ?? ??" for the first [count] instructions of [code]. */
    fun signature(code: ByteArray, count: Int): String {
        val toks = ArrayList<String>()
        var prevAdrp = false
        var k = 0
        while (k < count && k * 4 + 4 <= code.size) {
            val w = word(code, k * 4)
            val keep = keepMask(prevAdrp, w)
            for (b in 0 until 4) {
                val m = (keep ushr (b * 8)) and 0xFF
                toks.add(if (m == 0xFF) "%02X".format(code[k * 4 + b]) else "??")
            }
            prevAdrp = isAdrp(w)
            k++
        }
        while (toks.isNotEmpty() && toks.last() == "??") toks.removeAt(toks.size - 1)
        return toks.joinToString(" ")
    }
}

/** Sorted (target, source) pairs of every B / BL in the library: who calls what, queried by binary search. */
class CallIndex private constructor(private val keys: LongArray) {
    val size: Int get() = keys.size

    class Builder {
        private var a = LongArray(1 shl 16); private var n = 0
        fun add(src: Long, target: Long) {
            if (src < 0 || target < 0 || src > 0xFFFFFFFFL || target > 0xFFFFFFFFL) return
            if (n == a.size) a = a.copyOf(n * 2)
            a[n++] = (target shl 32) or src
        }
        fun build(): CallIndex { val r = a.copyOf(n); r.sort(); return CallIndex(r) }
    }

    /** Addresses of the branch instructions that jump to [target]. */
    fun callersOf(target: Long, max: Int = 500): List<Long> {
        if (target < 0 || target > 0xFFFFFFFFL) return emptyList()
        val lo = target shl 32
        var l = 0; var h = keys.size
        while (l < h) { val m = (l + h) ushr 1; if (keys[m] < lo) l = m + 1 else h = m }
        val out = ArrayList<Long>()
        while (l < keys.size && (keys[l] ushr 32) == target && out.size < max) { out.add(keys[l] and 0xFFFFFFFFL); l++ }
        return out
    }
}

/** Method start addresses, so any address can be shown as "Class.Method+0x10". */
class AddrMap(entries: List<Pair<Long, String>>) {
    private val sorted = entries.sortedBy { it.first }
    private val starts = LongArray(sorted.size) { sorted[it].first }

    /** The method that starts at or before [addr], or null. */
    fun find(addr: Long): Pair<Long, String>? {
        var l = 0; var h = starts.size
        while (l < h) { val m = (l + h) ushr 1; if (starts[m] <= addr) l = m + 1 else h = m }
        return if (l == 0) null else sorted[l - 1]
    }

    fun label(addr: Long): String {
        val f = find(addr) ?: return "0x%X".format(addr)
        val d = addr - f.first
        return if (d > 0x4000) "0x%X".format(addr) else f.second + (if (d == 0L) "" else "+0x%X".format(d))
    }
}

/** Per-game notes and bookmarks, stored as text: "ADDR(hex) TAB star(0/1) TAB text" per line. */
object Notes {
    class Entry(val rva: Long, val text: String, val star: Boolean)

    fun parse(s: String): List<Entry> = s.lines().mapNotNull { line ->
        val p = line.split('\t', limit = 3)
        if (p.size < 3) return@mapNotNull null
        val a = p[0].toLongOrNull(16) ?: return@mapNotNull null
        Entry(a, p[2], p[1] == "1")
    }

    fun serialize(l: List<Entry>): String =
        l.sortedBy { it.rva }.joinToString("\n") { "%X\t%s\t%s".format(it.rva, if (it.star) "1" else "0", it.text) }

    fun get(l: List<Entry>, rva: Long): Entry? = l.firstOrNull { it.rva == rva }

    /** Adds or replaces the entry for [rva]; empty text and no star removes it. */
    fun set(l: List<Entry>, rva: Long, text: String, star: Boolean): List<Entry> {
        val clean = text.replace('\n', ' ').replace('\t', ' ').trim()
        val rest = l.filter { it.rva != rva }
        return if (clean.isEmpty() && !star) rest else rest + Entry(rva, clean, star)
    }
}
