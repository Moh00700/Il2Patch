package app.il2patch

/**
 * Small AArch64 disassembler for the first instructions of a function.
 * It knows the instructions that show up at the start of game methods (and the ones Il2Patch writes);
 * anything else is shown as ".word 0x…" so it never lies about what it does not understand.
 */
object Disasm {
    private fun x(n: Int, sf: Boolean, sp: Boolean = false) =
        if (n == 31) (if (sp) (if (sf) "sp" else "wsp") else (if (sf) "xzr" else "wzr")) else (if (sf) "x$n" else "w$n")
    private fun hex(v: Long) = if (v < 0) "-0x" + java.lang.Long.toHexString(-v) else "0x" + java.lang.Long.toHexString(v)
    private fun sext(v: Int, bits: Int): Long = ((v.toLong() shl (64 - bits)) shr (64 - bits))
    private val COND = arrayOf("eq", "ne", "hs", "lo", "mi", "pl", "vs", "vc", "hi", "ls", "ge", "lt", "gt", "le", "al", "nv")

    private fun fpImm(imm8: Int): String {
        val sign = if (imm8 and 0x80 != 0) -1.0 else 1.0
        val e3 = (((imm8 shr 6) and 1) xor 1 shl 2) or ((imm8 shr 4) and 3)
        val frac = (16 + (imm8 and 15)) / 16.0
        val v = sign * frac * Math.pow(2.0, (e3 - 3).toDouble())
        return if (v == Math.floor(v) && Math.abs(v) < 1e6) "%.1f".format(java.util.Locale.US, v) else v.toString()
    }

    /** One instruction word at address [pc]. */
    fun arm64(w: Int, pc: Long): String {
        val rd = w and 31; val rn = (w shr 5) and 31; val rm = (w shr 16) and 31
        val sf = (w ushr 31) == 1
        when (w) {
            0xD503201F.toInt() -> return "nop"
            0xD65F03C0.toInt() -> return "ret"
        }
        // BR / BLR / RET Xn
        if (w and 0xFFFFFC1F.toInt() == 0xD61F0000.toInt()) return "br x$rn"
        if (w and 0xFFFFFC1F.toInt() == 0xD63F0000.toInt()) return "blr x$rn"
        if (w and 0xFFFFFC1F.toInt() == 0xD65F0000.toInt()) return "ret x$rn"
        // B / BL
        if (w and 0x7C000000 == 0x14000000) {
            val t = pc + sext(w and 0x3FFFFFF, 26) * 4
            return (if (sf) "bl " else "b ") + hex(t)
        }
        // B.cond
        if (w and 0xFF000010.toInt() == 0x54000000) return "b." + COND[w and 15] + " " + hex(pc + sext((w shr 5) and 0x7FFFF, 19) * 4)
        // CBZ / CBNZ
        if (w and 0x7E000000 == 0x34000000) {
            val nz = (w shr 24) and 1 == 1
            return (if (nz) "cbnz " else "cbz ") + x(rd, sf) + ", " + hex(pc + sext((w shr 5) and 0x7FFFF, 19) * 4)
        }
        // TBZ / TBNZ
        if (w and 0x7E000000 == 0x36000000) {
            val nz = (w shr 24) and 1 == 1
            val bit = (((w ushr 31) and 1) shl 5) or ((w shr 19) and 31)
            return (if (nz) "tbnz " else "tbz ") + x(rd, bit >= 32) + ", #$bit, " + hex(pc + sext((w shr 5) and 0x3FFF, 14) * 4)
        }
        // MOVN / MOVZ / MOVK
        if (w and 0x1F800000 == 0x12800000) {
            val opc = (w shr 29) and 3; val hw = (w shr 21) and 3; val imm = (w shr 5) and 0xFFFF
            when (opc) {
                0 -> return "movn " + x(rd, sf) + ", #" + hex(imm.toLong()) + (if (hw != 0) ", lsl #${hw * 16}" else "")
                2 -> return if (hw == 0) "mov " + x(rd, sf) + ", #" + hex(imm.toLong())
                     else "movz " + x(rd, sf) + ", #" + hex(imm.toLong()) + ", lsl #${hw * 16}"
                3 -> return "movk " + x(rd, sf) + ", #" + hex(imm.toLong()) + (if (hw != 0) ", lsl #${hw * 16}" else "")
            }
        }
        // ADD / SUB (immediate), CMP / CMN aliases, MOV to / from sp
        if (w and 0x1F000000 == 0x11000000) {
            val sub = (w shr 30) and 1 == 1; val s = (w shr 29) and 1 == 1
            var imm = ((w shr 10) and 0xFFF).toLong(); if ((w shr 22) and 1 == 1) imm = imm shl 12
            if (s && rd == 31) return (if (sub) "cmp " else "cmn ") + x(rn, sf, sp = true) + ", #" + hex(imm)
            if (!sub && !s && imm == 0L && (rd == 31 || rn == 31)) return "mov " + x(rd, sf, sp = true) + ", " + x(rn, sf, sp = true)
            return (if (sub) "sub" else "add") + (if (s) "s " else " ") + x(rd, sf, sp = !s) + ", " + x(rn, sf, sp = true) + ", #" + hex(imm)
        }
        // MOV (register) = ORR Rd, ZR, Rm
        if (w and 0x7FE0FFE0 == 0x2A0003E0) return "mov " + x(rd, sf) + ", " + x(rm, sf)
        // ADR / ADRP
        if (w and 0x1F000000 == 0x10000000) {
            val page = (w ushr 31) == 1
            val imm = (sext((w shr 5) and 0x7FFFF, 19) shl 2) or ((w shr 29) and 3).toLong()
            return if (page) "adrp x$rd, " + hex((pc and 0xFFF.toLong().inv()) + (imm shl 12)) else "adr x$rd, " + hex(pc + imm)
        }
        // LDR / STR (unsigned offset, GPR)
        if (w and 0x3F000000 == 0x39000000 && (w shr 30) and 3 >= 2) {
            val size = (w shr 30) and 3; val opc = (w shr 22) and 3
            if (opc <= 1) {
                val imm = (((w shr 10) and 0xFFF) shl size).toLong()
                val is64 = size == 3
                return (if (opc == 1) "ldr " else "str ") + x(rd, is64) + ", [" + x(rn, true, sp = true) + (if (imm != 0L) ", #" + hex(imm) else "") + "]"
            }
        }
        // LDP / STP (64-bit and 32-bit, offset / pre / post)
        if (w and 0x3E000000 == 0x28000000 && (w shr 26) and 1 == 0) {
            val opc = (w ushr 30) and 3
            if (opc <= 2 && opc != 1) {
                val is64 = opc == 2; val mode = (w shr 23) and 3; val ld = (w shr 22) and 1 == 1
                val imm = sext((w shr 15) and 0x7F, 7) * (if (is64) 8 else 4)
                val rt2 = (w shr 10) and 31
                val base = x(rn, true, sp = true); val name = if (ld) "ldp " else "stp "
                val regs = name + x(rd, is64) + ", " + x(rt2, is64) + ", "
                return when (mode) {
                    1 -> "$regs[$base], #" + hex(imm)
                    3 -> "$regs[$base, #" + hex(imm) + "]!"
                    2 -> "$regs[$base" + (if (imm != 0L) ", #" + hex(imm) else "") + "]"
                    else -> ".word 0x%08x".format(w)
                }
            }
        }
        // FMOV (scalar, immediate)
        if (w and 0xFF201FE0.toInt() == 0x1E201000) {
            val d = ((w shr 22) and 3) == 1
            return "fmov " + (if (d) "d" else "s") + rd + ", #" + fpImm((w shr 13) and 0xFF)
        }
        // FMOV between general and FP registers
        if (w and 0xFFFFFC00.toInt() == 0x1E270000) return "fmov s$rd, w$rn"
        if (w and 0xFFFFFC00.toInt() == 0x1E260000) return "fmov w$rd, s$rn"
        if (w and 0xFFFFFC00.toInt() == 0x9E670000.toInt()) return "fmov d$rd, x$rn"
        if (w and 0xFFFFFC00.toInt() == 0x9E660000.toInt()) return "fmov x$rd, d$rn"
        return ".word 0x%08x".format(w)
    }

    /** [count] instructions starting at [pc], one per line, with address and raw bytes. */
    fun listing(bytes: ByteArray, pc: Long, count: Int = 4, is64: Boolean = true): String {
        val sb = StringBuilder()
        if (!is64) {
            // 32-bit ARM/Thumb: no decoder; show the raw bytes honestly.
            val n = minOf(bytes.size, count * 4)
            return "%X:  %s".format(pc, bytes.take(n).joinToString(" ") { "%02X".format(it) }) + "\n(32-bit code: raw bytes only)"
        }
        var i = 0; var k = 0
        while (i + 4 <= bytes.size && k < count) {
            val w = (bytes[i].toInt() and 0xFF) or ((bytes[i + 1].toInt() and 0xFF) shl 8) or
                ((bytes[i + 2].toInt() and 0xFF) shl 16) or ((bytes[i + 3].toInt() and 0xFF) shl 24)
            sb.append("%X:  %08X  %s\n".format(pc + i, w, arm64(w, pc + i)))
            i += 4; k++
        }
        return sb.toString().trimEnd()
    }
}
