package app.il2patch

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert
import org.junit.Test

class ElfInfoTest {
    @Test fun convertsBetweenVaddrAndFileOffset() {
        val elf = ElfInfo(true, 0xB7, listOf(ElfInfo.Segment(0x1000, 0x401000, 0x2000)))
        Assert.assertEquals(0x1010L, elf.toFile(0x401010))
        Assert.assertEquals(0x401010L, elf.toVaddr(0x1010))
        Assert.assertNull(elf.toFile(0x100))         // before the segment
        Assert.assertNull(elf.toFile(0x403000))      // one past the end
    }

    @Test fun picksTheRightSegment() {
        val elf = ElfInfo(true, 0xB7, listOf(
            ElfInfo.Segment(0x0, 0x0, 0x1000),
            ElfInfo.Segment(0x1000, 0x5000, 0x1000)
        ))
        Assert.assertEquals(0x1800L, elf.toFile(0x5800))
    }

    @Test fun namesTheArchitecture() {
        Assert.assertEquals("ARM64", ElfInfo(true, 0xB7, emptyList()).archName())
        Assert.assertEquals("ARM32", ElfInfo(false, 0x28, emptyList()).archName())
        Assert.assertEquals("x86_64", ElfInfo(true, 0x3E, emptyList()).archName())
    }

    @Test fun parsesAMinimalElf64() {
        val b = ByteBuffer.allocate(120).order(ByteOrder.LITTLE_ENDIAN)
        b.put(0, 0x7F); b.put(1, 'E'.code.toByte()); b.put(2, 'L'.code.toByte()); b.put(3, 'F'.code.toByte())
        b.put(4, 2)                 // 64-bit
        b.put(5, 1); b.put(6, 1)    // little-endian, ELF version 1
        b.putShort(18, 0xB7.toShort())
        b.putLong(32, 64)           // e_phoff
        b.putShort(54, 56)          // e_phentsize
        b.putShort(56, 1)           // e_phnum
        b.putInt(64, 1)             // PT_LOAD
        b.putLong(64 + 8, 0x1000)   // p_offset
        b.putLong(64 + 16, 0x401000) // p_vaddr
        b.putLong(64 + 32, 0x2000)  // p_filesz
        val f = File.createTempFile("il2patch", ".elf")
        try {
            f.writeBytes(b.array())
            val elf = ElfInfo.parse(f)!!
            Assert.assertTrue(elf.is64)
            Assert.assertEquals("ARM64", elf.archName())
            Assert.assertEquals(1, elf.segments.size)
            Assert.assertEquals(0x1010L, elf.toFile(0x401010))
        } finally { f.delete() }
    }

    @Test fun rejectsFilesThatAreNotElf() {
        val f = File.createTempFile("il2patch", ".bin")
        try {
            f.writeBytes(ByteArray(128) { 1 })
            Assert.assertNull(ElfInfo.parse(f))
            f.writeBytes(ByteArray(10))
            Assert.assertNull(ElfInfo.parse(f))
        } finally { f.delete() }
    }

    @Test fun rejectsBigEndianElf() {
        val b = ByteArray(120)
        b[0] = 0x7F; b[1] = 'E'.code.toByte(); b[2] = 'L'.code.toByte(); b[3] = 'F'.code.toByte()
        b[4] = 2; b[5] = 2; b[6] = 1   // EI_DATA = 2 (big-endian)
        val f = File.createTempFile("il2patch", ".elf")
        try { f.writeBytes(b); Assert.assertNull(ElfInfo.parse(f)) } finally { f.delete() }
    }

    @Test fun abiNamesAndPatchableArch() {
        val arm64 = ElfInfo(true, 0xB7, emptyList()); val arm32 = ElfInfo(false, 0x28, emptyList())
        val x64 = ElfInfo(true, 0x3E, emptyList()); val x86 = ElfInfo(false, 0x03, emptyList())
        Assert.assertEquals("arm64-v8a", arm64.abiName()); Assert.assertEquals("armeabi-v7a", arm32.abiName())
        Assert.assertEquals("x86_64", x64.abiName()); Assert.assertEquals("x86", x86.abiName())
        Assert.assertNull(ElfInfo(true, 0x99, emptyList()).abiName())
        Assert.assertTrue(arm64.isPatchableArch); Assert.assertTrue(arm32.isPatchableArch)
        Assert.assertFalse(x64.isPatchableArch); Assert.assertFalse(x86.isPatchableArch)
    }
}
