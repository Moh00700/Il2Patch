package app.il2patch

import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

class ElfSymbolsTest {
    private val names = listOf("Java_com_game_Wallet_getCoins", "_ZN4Game7Premium9isPremiumEv", "helper")

    private fun strtab(): Pair<ByteArray, List<Int>> {
        val bos = java.io.ByteArrayOutputStream(); bos.write(0)
        val idx = ArrayList<Int>()
        for (n in names) { idx.add(bos.size()); bos.write(n.toByteArray()); bos.write(0) }
        return Pair(bos.toByteArray(), idx)
    }

    private fun symtab(idx: List<Int>): ByteArray {
        val b = ByteBuffer.allocate(24 * (names.size + 3)).order(ByteOrder.LITTLE_ENDIAN)
        b.position(24) // symbol 0 = null
        for (i in names.indices) { b.putInt(idx[i]); b.put(0x12.toByte()); b.put(0); b.putShort(5); b.putLong(0x1000L + i * 0x20); b.putLong(0x20) }
        // an undefined function and a data object: both must be ignored
        b.putInt(idx[0]); b.put(0x12.toByte()); b.put(0); b.putShort(0); b.putLong(0x9000); b.putLong(0)
        b.putInt(idx[2]); b.put(0x11.toByte()); b.put(0); b.putShort(5); b.putLong(0x9100); b.putLong(8)
        return b.array()
    }

    private fun sectionElf(): File {
        val (str, idx) = strtab(); val sym = symtab(idx)
        val strOff = 64; val symOff = strOff + str.size; val shoff = (symOff + sym.size + 7) / 8 * 8
        val b = ByteBuffer.allocate(shoff + 3 * 64).order(ByteOrder.LITTLE_ENDIAN)
        b.put(byteArrayOf(0x7F, 'E'.code.toByte(), 'L'.code.toByte(), 'F'.code.toByte(), 2, 1, 1, 0))
        b.putShort(16, 3); b.putShort(18, 0xB7.toShort()); b.putLong(0x28, shoff.toLong())
        b.putShort(0x3A, 64); b.putShort(0x3C, 3)
        b.position(strOff); b.put(str); b.put(sym)
        fun sh(i: Int, type: Int, off: Int, size: Int, link: Int) {
            val p = shoff + i * 64; b.putInt(p + 4, type); b.putLong(p + 24, off.toLong()); b.putLong(p + 32, size.toLong()); b.putInt(p + 40, link)
        }
        sh(1, 11, symOff, sym.size, 2); sh(2, 3, strOff, str.size, 0)
        return File.createTempFile("sec", ".so").apply { writeBytes(b.array()); deleteOnExit() }
    }

    /** No section headers: only PT_LOAD + PT_DYNAMIC. gnu = DT_GNU_HASH instead of DT_HASH. */
    private fun dynElf(gnu: Boolean): File {
        val (str, idx) = strtab(); val sym = symtab(idx)
        val nsym = names.size + 3
        val hashBytes: ByteArray = if (gnu) {
            val g = ByteBuffer.allocate(16 + 8 + 4 + 4 * nsym).order(ByteOrder.LITTLE_ENDIAN)
            g.putInt(1); g.putInt(1); g.putInt(1); g.putInt(0); g.putLong(-1L); g.putInt(1)
            for (i in 1 until nsym) g.putInt(if (i == nsym - 1) 1 else 0) // chain: last symbol ends it
            g.array()
        } else ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putInt(1).putInt(nsym).array()
        val phoff = 64; val phsz = 56 * 2
        val strOff = phoff + phsz; val symOff = strOff + str.size; val hashOff = symOff + sym.size
        val dynOff = (hashOff + hashBytes.size + 7) / 8 * 8; val dynSize = 16 * 5
        val total = dynOff + dynSize
        val b = ByteBuffer.allocate(total).order(ByteOrder.LITTLE_ENDIAN)
        b.put(byteArrayOf(0x7F, 'E'.code.toByte(), 'L'.code.toByte(), 'F'.code.toByte(), 2, 1, 1, 0))
        b.putShort(16, 3); b.putShort(18, 0xB7.toShort()); b.putLong(32, phoff.toLong()); b.putShort(54, 56); b.putShort(56, 2)
        // PT_LOAD whole file at vaddr = file offset
        b.putInt(phoff, 1); b.putLong(phoff + 8, 0); b.putLong(phoff + 16, 0); b.putLong(phoff + 32, total.toLong())
        b.putInt(phoff + 56, 2); b.putLong(phoff + 56 + 8, dynOff.toLong()); b.putLong(phoff + 56 + 32, dynSize.toLong())
        b.position(strOff); b.put(str); b.put(sym); b.put(hashBytes)
        b.position(dynOff)
        b.putLong(if (gnu) 0x6ffffef5L else 4L).putLong(hashOff.toLong())
        b.putLong(5).putLong(strOff.toLong()); b.putLong(6).putLong(symOff.toLong()); b.putLong(10).putLong(str.size.toLong()); b.putLong(0).putLong(0)
        return File.createTempFile("dyn", ".so").apply { writeBytes(b.array()); deleteOnExit() }
    }

    private fun check(r: ElfSymbols.Result) {
        assertEquals(3, r.syms.size)
        assertEquals(names, r.syms.map { it.name })
        assertEquals(0x1000L, r.syms[0].addr); assertEquals(0x1020L, r.syms[1].addr)
    }

    @Test fun readsSectionTables() { val r = ElfSymbols.read(sectionElf()); check(r); assertEquals("symbol table", r.source) }
    @Test fun readsDynamicWithDtHash() { val r = ElfSymbols.read(dynElf(false)); check(r); assertEquals("dynamic table", r.source) }
    @Test fun readsDynamicWithGnuHash() { check(ElfSymbols.read(dynElf(true))) }
    @Test fun notElfIsEmpty() { val f = File.createTempFile("xxx", ".so").apply { writeText("hello"); deleteOnExit() }; assertTrue(ElfSymbols.read(f).syms.isEmpty()) }

    @Test fun jniNames() {
        assertEquals(NativeName.Parts("com.game", "Wallet", "getCoins"), NativeName.split("Java_com_game_Wallet_getCoins"))
        assertEquals(NativeName.Parts("com.ex", "My_Class", "do_it"), NativeName.split("Java_com_ex_My_1Class_do_1it"))
        assertEquals("getCoins", NativeName.split("Java_com_game_Wallet_getCoins__I").method)
    }

    @Test fun cppNames() {
        assertEquals(NativeName.Parts("Game", "Wallet", "getCoins"), NativeName.split("_ZN4Game6Wallet8getCoinsEv"))
        assertEquals(NativeName.Parts("Game", "Level", "isLocked"), NativeName.split("_ZNK4Game5Level8isLockedEv"))
        assertEquals("~Wallet", NativeName.split("_ZN4Game6WalletD1Ev").method)
        assertEquals("Wallet", NativeName.split("_ZN4Game6WalletC2Ev").method)
        assertEquals(NativeName.Parts("", "", "isAdsOn"), NativeName.split("_Z7isAdsOnv"))
        assertEquals(NativeName.Parts("", "", "plain_c_function"), NativeName.split("plain_c_function"))
    }

    @Test fun analysisUsesHintsAndKeepsRest() {
        val syms = ElfSymbols.read(sectionElf()).syms
        val out = GenericAnalysis.run(syms) { it }
        assertEquals(3, out.named)
        val premium = out.suggestions.firstOrNull { it.method == "isPremium" }
        assertNotNull(premium); assertEquals("Premium", premium!!.category); assertEquals("bool", premium.kind)
        assertTrue(out.suggestions.any { it.category == "Functions" && it.method == "helper" })
        assertEquals(out.suggestions.size, out.suggestions.map { it.rva }.toSet().size)
    }

    @Test fun runtimeNoiseIsDropped() {
        assertTrue(GenericAnalysis.isNoise("_ZNSt6__ndk18ios_base6xallocEv"))
        assertTrue(GenericAnalysis.isNoise("__cxa_throw"))
        assertFalse(GenericAnalysis.isNoise("Java_com_game_Wallet_getCoins"))
        val out = GenericAnalysis.run(listOf(ElfSymbols.Sym("_ZNSt6__ndk18ios_base6xallocEv", 0x10, 4, false), ElfSymbols.Sym("helper", 0x20, 4, false))) { it }
        assertEquals(1, out.named); assertEquals(1, out.suggestions.size)
    }
}
