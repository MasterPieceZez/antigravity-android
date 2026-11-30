package com.termux.app

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

class EligibilityBinaryPatcherTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    /**
     * Builds a minimal valid ELF64 little-endian binary with:
     *  - Segment 0: PT_LOAD, PF_R | PF_X (flags = 5) containing [code]
     *  - Segment 1 (optional): PT_LOAD, PF_R | PF_W (flags = 6, non-executable) containing [data]
     */
    private fun buildElf64(machine: Int, code: ByteArray, data: ByteArray = ByteArray(0)): ByteArray {
        val ehdrSize = 64
        val phEntSize = 56
        val phNum = if (data.isNotEmpty()) 2 else 1
        val codeOff = ehdrSize + phEntSize * phNum
        val dataOff = codeOff + code.size
        val totalSize = dataOff + data.size

        val buf = ByteBuffer.allocate(totalSize).order(ByteOrder.LITTLE_ENDIAN)
        // e_ident
        buf.put(0x7f)
        buf.put('E'.code.toByte())
        buf.put('L'.code.toByte())
        buf.put('F'.code.toByte())
        buf.put(2) // ELFCLASS64
        buf.put(1) // ELFDATA2LSB
        buf.put(1) // EV_CURRENT
        buf.position(16)
        buf.putShort(2) // ET_EXEC
        buf.putShort(machine.toShort()) // e_machine
        buf.putInt(1) // e_version
        buf.putLong(0x400000L) // e_entry
        buf.putLong(ehdrSize.toLong()) // e_phoff
        buf.putLong(0L) // e_shoff
        buf.putInt(0) // e_flags
        buf.putShort(ehdrSize.toShort()) // e_ehsize
        buf.putShort(phEntSize.toShort()) // e_phentsize
        buf.putShort(phNum.toShort()) // e_phnum
        buf.putShort(0) // e_shentsize
        buf.putShort(0) // e_shnum
        buf.putShort(0) // e_shstrndx

        // Program header 0: PT_LOAD executable
        buf.position(ehdrSize)
        buf.putInt(1) // p_type = PT_LOAD
        buf.putInt(5) // p_flags = PF_R | PF_X
        buf.putLong(codeOff.toLong()) // p_offset
        buf.putLong(0x400000L + codeOff) // p_vaddr
        buf.putLong(0x400000L + codeOff) // p_paddr
        buf.putLong(code.size.toLong()) // p_filesz
        buf.putLong(code.size.toLong()) // p_memsz
        buf.putLong(0x1000L) // p_align

        if (data.isNotEmpty()) {
            buf.putInt(1) // p_type = PT_LOAD
            buf.putInt(6) // p_flags = PF_R | PF_W (non-executable)
            buf.putLong(dataOff.toLong())
            buf.putLong(0x500000L + dataOff)
            buf.putLong(0x500000L + dataOff)
            buf.putLong(data.size.toLong())
            buf.putLong(data.size.toLong())
            buf.putLong(0x1000L)
        }

        buf.position(codeOff)
        buf.put(code)
        if (data.isNotEmpty()) {
            buf.position(dataOff)
            buf.put(data)
        }
        return buf.array()
    }

    private fun cliX64Sample(): ByteArray = byteArrayOf(
        0x48, 0x85.toByte(), 0xc9.toByte(), // test rcx, rcx
        0x0f, 0x84.toByte(), 0x11, 0x22, 0x00, 0x00, // je eligible
        0x80.toByte(), 0x79, 0x08, 0x00, // cmp byte ptr [rcx+8], 0
        0x0f, 0x85.toByte(), 0x33, 0x44, 0x00, 0x00, // jne eligible
        0x48, 0x89.toByte(), 0xc8.toByte(), 0x90.toByte(), // mov rax, rcx; nop
        0xe8.toByte(), 0x55, 0x66, 0x00, 0x00, // call IneligibilityFromResult
        0x48, 0x89.toByte(), 0x84.toByte(), 0x24, 0xe0.toByte(), 0x00, 0x00, 0x00,
        0x48, 0x89.toByte(), 0x9c.toByte(), 0x24, 0xe8.toByte(), 0x00, 0x00, 0x00,
        0x48, 0x89.toByte(), 0x8c.toByte(), 0x24, 0xf0.toByte(), 0x00, 0x00, 0x00
    )

    private fun cliArm64Sample(withOuterPrefix: Boolean = true): ByteArray {
        val prefix = if (withOuterPrefix) {
            byteArrayOf(
                0x41, 0x01, 0x00, 0xb5.toByte(), // cbnz x1, #0x28
                0x20, 0x02, 0x00, 0xb4.toByte()  // cbz x0, #0x44
            )
        } else {
            byteArrayOf(
                0x1f, 0x20, 0x03, 0xd5.toByte(), // nop
                0x1f, 0x20, 0x03, 0xd5.toByte()  // nop
            )
        }
        val body = byteArrayOf(
            0x02, 0x20, 0x40, 0x39, // ldrb w2, [x0, #8]
            0x22, 0x01, 0x00, 0x37, // tbnz w2, #0, eligible
            0x10, 0x00, 0x00, 0x94.toByte(), // bl IneligibilityFromResult
            0xe0.toByte(), 0x87.toByte(), 0x0e, 0xa9.toByte(),
            0xe2.toByte(), 0x8f.toByte(), 0x0f, 0xa9.toByte(),
            0xe4.toByte(), 0x97.toByte(), 0x10, 0xa9.toByte(),
            0xe6.toByte(), 0x9f.toByte(), 0x11, 0xa9.toByte()
        )
        return prefix + body
    }

    private fun managerX64Sample(): ByteArray = byteArrayOf(
        0x80.toByte(), 0x78, 0x08, 0x00, // cmp byte ptr [rax+8], 0
        0x74, 0x1a, // je skip
        0x48, 0x8b.toByte(), 0x54, 0x24, 0x70, // mov rdx, [rsp+0x70]
        0x48, 0x89.toByte(), 0x50, 0x60 // mov [rax+0x60], rdx
    )

    private fun managerArm64Sample(): ByteArray = byteArrayOf(
        0x03, 0x20, 0x40, 0x39, // ldrb w3, [x0, #8]
        0x43, 0x01, 0x00, 0x36, // tbz w3, #0, skip
        0xe3.toByte(), 0x13, 0x48, 0xa9.toByte(), // ldp x3, x4, [sp, #0x80]
        0x03, 0x10, 0x06, 0xa9.toByte() // stp x3, x4, [x0, #0x60]
    )

    @Test
    fun patchAndRestore_arm64CombinedCliAndManagerGates() {
        val padding = ByteArray(64) { 0x1f }
        val originalBytes = buildElf64(
            machine = 0xb7, // EM_AARCH64
            code = padding + cliArm64Sample() + padding + managerArm64Sample() + padding
        )
        val bin = tempFolder.newFile("agy")
        bin.writeBytes(originalBytes)

        val info = EligibilityBinaryPatcher.parseElfExecutableInfo(bin)
        assertNotNull(info)
        assertEquals(EligibilityBinaryPatcher.Arch.ARM64, info!!.arch)

        val outcome = EligibilityBinaryPatcher.patchElfBinary(bin)
        assertTrue("Expected patch to succeed: ${outcome.error}", outcome.anyChanged)
        assertTrue(outcome.matchedAnyGate)
        assertEquals(setOf("cli-arm64", "manager-arm64"), outcome.appliedGates.toSet())
        assertTrue(File(bin.parentFile, "agy.agybak").isFile)

        // Second call is idempotent
        val second = EligibilityBinaryPatcher.patchElfBinary(bin)
        assertFalse(second.anyChanged)
        assertTrue(second.alreadyPatched)

        // Restore brings back exact byte-for-byte original
        assertTrue(EligibilityBinaryPatcher.restoreFromBackup(bin))
        assertArrayEquals(originalBytes, bin.readBytes())
        assertFalse(File(bin.parentFile, "agy.agybak").exists())
    }

    @Test
    fun patchAndRestore_x64CombinedCliAndManagerGates() {
        val padding = ByteArray(32) { 0x90.toByte() }
        val originalBytes = buildElf64(
            machine = 0x3e, // EM_X86_64
            code = padding + cliX64Sample() + padding + managerX64Sample() + padding
        )
        val bin = tempFolder.newFile("agy_x64")
        bin.writeBytes(originalBytes)

        val outcome = EligibilityBinaryPatcher.patchElfBinary(bin)
        assertTrue("Expected x64 patch to succeed: ${outcome.error}", outcome.anyChanged)
        assertEquals(setOf("cli-x64", "manager-x64"), outcome.appliedGates.toSet())

        assertTrue(EligibilityBinaryPatcher.restoreFromBackup(bin))
        assertArrayEquals(originalBytes, bin.readBytes())
    }

    @Test
    fun arm64CliGate_requiresOuterCbnzCbzPrefix() {
        val originalBytes = buildElf64(
            machine = 0xb7,
            code = ByteArray(32) + cliArm64Sample(withOuterPrefix = false) + ByteArray(32)
        )
        val bin = tempFolder.newFile("agy_noprefix")
        bin.writeBytes(originalBytes)

        val outcome = EligibilityBinaryPatcher.patchElfBinary(bin)
        assertFalse(outcome.anyChanged)
        assertFalse(outcome.matchedAnyGate)
        assertArrayEquals(originalBytes, bin.readBytes())
    }

    @Test
    fun nonExecutableSegmentMatch_isIgnored() {
        val originalBytes = buildElf64(
            machine = 0xb7,
            code = ByteArray(64) { 0x1f },
            data = ByteArray(32) + managerArm64Sample() + ByteArray(32)
        )
        val bin = tempFolder.newFile("agy_data_only")
        bin.writeBytes(originalBytes)

        val outcome = EligibilityBinaryPatcher.patchElfBinary(bin)
        assertFalse(outcome.anyChanged)
        assertFalse(outcome.matchedAnyGate)
        assertArrayEquals(originalBytes, bin.readBytes())
    }

    @Test
    fun duplicateSignature_isRejectedAsAmbiguousWithoutModifyingFile() {
        val padding = ByteArray(16) { 0x1f }
        val originalBytes = buildElf64(
            machine = 0xb7,
            code = padding + managerArm64Sample() + padding + managerArm64Sample() + padding
        )
        val bin = tempFolder.newFile("agy_dup")
        bin.writeBytes(originalBytes)

        val outcome = EligibilityBinaryPatcher.patchElfBinary(bin)
        assertFalse(outcome.anyChanged)
        assertTrue(outcome.matchedAnyGate)
        assertNotNull(outcome.error)
        assertArrayEquals(originalBytes, bin.readBytes())
    }
}
