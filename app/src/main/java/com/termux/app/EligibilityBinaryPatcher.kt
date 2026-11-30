package com.termux.app

import android.system.Os
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.channels.FileChannel

/**
 * Architecture-aware ELF binary patcher for Antigravity eligibility gates.
 *
 * Ported from QNIX-Dev/eligibility-antigravity-patcher (MIT License) for Android
 * ELF binaries (arm64 / x64), targeting both CLI (`handleAuthResult`) and
 * Manager/Hub (`PersonalAuthValidator.Validate`) machine-code gates with strict
 * unique-signature validation, pristine `.agybak` backup management, atomic writes,
 * and post-write verification.
 */
object EligibilityBinaryPatcher {

    const val BACKUP_SUFFIX = ".agybak"

    enum class Arch { X64, ARM64 }

    enum class GateState { UNPATCHED, PATCHED }

    data class ElfInfo(
        val arch: Arch?,
        val execRanges: List<LongRange>
    )

    data class GateMatch(
        val gateName: String,
        val state: GateState,
        val writeOffset: Long,
        val fixBytes: ByteArray
    )

    data class PatchOutcome(
        val anyChanged: Boolean,
        val alreadyPatched: Boolean,
        val matchedAnyGate: Boolean,
        val appliedGates: List<String> = emptyList(),
        val error: String? = null
    )

    private class SignatureNotFoundException(msg: String) : Exception(msg)
    private class SignatureAmbiguousException(msg: String) : Exception(msg)

    private data class GateSpec(
        val name: String,
        val arch: Arch,
        val writeOffsetDelta: Int,
        val fixBytes: ByteArray,
        val matchLen: Int,
        val matchesUnpatched: (ByteBuffer, Int, Int) -> Boolean,
        val matchesPatched: (ByteBuffer, Int, Int) -> Boolean
    )

    // --- CLI_GATE_X64 (52 bytes, offset +9, 4-byte fix) ---
    // test rcx,rcx ; je rel32 ; cmp byte[rcx+8],0 ; jne rel32 ; mov rax,rcx ; nop ;
    // call rel32 ; mov [rsp+0xe0],rax ; mov [rsp+0xe8],rbx ; mov [rsp+0xf0],rcx
    private val CLI_X64_TAIL = byteArrayOf(
        0x48, 0x89.toByte(), 0x84.toByte(), 0x24, 0xe0.toByte(), 0x00, 0x00, 0x00,
        0x48, 0x89.toByte(), 0x9c.toByte(), 0x24, 0xe8.toByte(), 0x00, 0x00, 0x00,
        0x48, 0x89.toByte(), 0x8c.toByte(), 0x24, 0xf0.toByte(), 0x00, 0x00, 0x00
    )

    private fun matchCliX64Common(buf: ByteBuffer, off: Int): Boolean {
        if (buf.get(off) != 0x48.toByte() || buf.get(off + 1) != 0x85.toByte() || buf.get(off + 2) != 0xc9.toByte()) return false
        if (buf.get(off + 3) != 0x0f.toByte() || buf.get(off + 4) != 0x84.toByte()) return false
        if (buf.get(off + 13) != 0x0f.toByte() || buf.get(off + 14) != 0x85.toByte()) return false
        if (buf.get(off + 19) != 0x48.toByte() || buf.get(off + 20) != 0x89.toByte() ||
            buf.get(off + 21) != 0xc8.toByte() || buf.get(off + 22) != 0x90.toByte()
        ) return false
        if (buf.get(off + 23) != 0xe8.toByte()) return false
        for (i in CLI_X64_TAIL.indices) {
            if (buf.get(off + 28 + i) != CLI_X64_TAIL[i]) return false
        }
        return true
    }

    private val CLI_GATE_X64 = GateSpec(
        name = "cli-x64",
        arch = Arch.X64,
        writeOffsetDelta = 9,
        fixBytes = byteArrayOf(0x48, 0x85.toByte(), 0xc9.toByte(), 0x90.toByte()),
        matchLen = 52,
        matchesUnpatched = { buf, off, _ ->
            matchCliX64Common(buf, off) &&
                buf.get(off + 9) == 0x80.toByte() && buf.get(off + 10) == 0x79.toByte() &&
                buf.get(off + 11) == 0x08.toByte() && buf.get(off + 12) == 0x00.toByte()
        },
        matchesPatched = { buf, off, _ ->
            matchCliX64Common(buf, off) &&
                buf.get(off + 9) == 0x48.toByte() && buf.get(off + 10) == 0x85.toByte() &&
                buf.get(off + 11) == 0xc9.toByte() && buf.get(off + 12) == 0x90.toByte()
        }
    )

    // --- CLI_GATE_ARM64 (28 bytes, offset 0, 4-byte fix, requires cbnz x1 / cbz x0 prefix) ---
    // ldrb w2,[x0,#8] ; tbnz w2,#0,eligible ; bl failure_builder ; stp x0..x7
    private val CLI_ARM64_TAIL = byteArrayOf(
        0xe0.toByte(), 0x87.toByte(), 0x0e, 0xa9.toByte(),
        0xe2.toByte(), 0x8f.toByte(), 0x0f, 0xa9.toByte(),
        0xe4.toByte(), 0x97.toByte(), 0x10, 0xa9.toByte(),
        0xe6.toByte(), 0x9f.toByte(), 0x11, 0xa9.toByte()
    )

    private fun readU32LE(buf: ByteBuffer, off: Int): Long {
        val b0 = buf.get(off).toLong() and 0xffL
        val b1 = buf.get(off + 1).toLong() and 0xffL
        val b2 = buf.get(off + 2).toLong() and 0xffL
        val b3 = buf.get(off + 3).toLong() and 0xffL
        return b0 or (b1 shl 8) or (b2 shl 16) or (b3 shl 24)
    }

    private fun matchCliArm64Common(buf: ByteBuffer, off: Int, segStart: Int): Boolean {
        if (off - 8 < segStart) return false
        val b4 = buf.get(off + 4).toInt() and 0xff
        val b6 = buf.get(off + 6).toInt() and 0xff
        val b7 = buf.get(off + 7).toInt() and 0xff
        val b11 = buf.get(off + 11).toInt() and 0xff
        if ((b4 and 0x1f) != 0x02) return false
        if (b6 > 0x07 || b7 != 0x37) return false
        if (b11 !in 0x94..0x97) return false
        for (i in CLI_ARM64_TAIL.indices) {
            if (buf.get(off + 12 + i) != CLI_ARM64_TAIL[i]) return false
        }
        val cbnzX1 = readU32LE(buf, off - 8)
        val cbzX0 = readU32LE(buf, off - 4)
        return (cbnzX1 and 0xff00001fL) == 0xb5000001L &&
            (cbzX0 and 0xff00001fL) == 0xb4000000L
    }

    private val CLI_GATE_ARM64 = GateSpec(
        name = "cli-arm64",
        arch = Arch.ARM64,
        writeOffsetDelta = 0,
        fixBytes = byteArrayOf(0x22, 0x00, 0x80.toByte(), 0x52),
        matchLen = 28,
        matchesUnpatched = { buf, off, segStart ->
            buf.get(off) == 0x02.toByte() && buf.get(off + 1) == 0x20.toByte() &&
                buf.get(off + 2) == 0x40.toByte() && buf.get(off + 3) == 0x39.toByte() &&
                matchCliArm64Common(buf, off, segStart)
        },
        matchesPatched = { buf, off, segStart ->
            buf.get(off) == 0x22.toByte() && buf.get(off + 1) == 0x00.toByte() &&
                buf.get(off + 2) == 0x80.toByte() && buf.get(off + 3) == 0x52.toByte() &&
                matchCliArm64Common(buf, off, segStart)
        }
    )

    // --- MANAGER_GATE_X64 (15 bytes, offset 0, 6-byte fix) ---
    // cmp byte[rax+8],0 ; je rel8 ; mov rdx,[rsp+0x70] ; mov [rax+0x60],rdx
    private val MANAGER_X64_TAIL = byteArrayOf(
        0x48, 0x8b.toByte(), 0x54, 0x24, 0x70,
        0x48, 0x89.toByte(), 0x50, 0x60
    )

    private fun matchManagerX64Tail(buf: ByteBuffer, off: Int): Boolean {
        for (i in MANAGER_X64_TAIL.indices) {
            if (buf.get(off + 6 + i) != MANAGER_X64_TAIL[i]) return false
        }
        return true
    }

    private val MANAGER_GATE_X64 = GateSpec(
        name = "manager-x64",
        arch = Arch.X64,
        writeOffsetDelta = 0,
        fixBytes = byteArrayOf(0xc6.toByte(), 0x40, 0x08, 0x01, 0x90.toByte(), 0x90.toByte()),
        matchLen = 15,
        matchesUnpatched = { buf, off, _ ->
            buf.get(off) == 0x80.toByte() && buf.get(off + 1) == 0x78.toByte() &&
                buf.get(off + 2) == 0x08.toByte() && buf.get(off + 3) == 0x00.toByte() &&
                buf.get(off + 4) == 0x74.toByte() &&
                matchManagerX64Tail(buf, off)
        },
        matchesPatched = { buf, off, _ ->
            buf.get(off) == 0xc6.toByte() && buf.get(off + 1) == 0x40.toByte() &&
                buf.get(off + 2) == 0x08.toByte() && buf.get(off + 3) == 0x01.toByte() &&
                buf.get(off + 4) == 0x90.toByte() && buf.get(off + 5) == 0x90.toByte() &&
                matchManagerX64Tail(buf, off)
        }
    )

    // --- MANAGER_GATE_ARM64 (16 bytes, offset 0, 8-byte fix) ---
    // ldrb w3,[x0,#8] ; tbz w3,#0,skip ; ldp x3,x4,[sp,#0x80] ; stp x3,x4,[x0,#0x60]
    private val MANAGER_ARM64_TAIL = byteArrayOf(
        0xe3.toByte(), 0x13, 0x48, 0xa9.toByte(),
        0x03, 0x10, 0x06, 0xa9.toByte()
    )

    private fun matchManagerArm64Tail(buf: ByteBuffer, off: Int): Boolean {
        for (i in MANAGER_ARM64_TAIL.indices) {
            if (buf.get(off + 8 + i) != MANAGER_ARM64_TAIL[i]) return false
        }
        return true
    }

    private val MANAGER_GATE_ARM64 = GateSpec(
        name = "manager-arm64",
        arch = Arch.ARM64,
        writeOffsetDelta = 0,
        fixBytes = byteArrayOf(0x23, 0x00, 0x80.toByte(), 0x52, 0x03, 0x20, 0x00, 0x39),
        matchLen = 16,
        matchesUnpatched = { buf, off, _ ->
            buf.get(off) == 0x03.toByte() && buf.get(off + 1) == 0x20.toByte() &&
                buf.get(off + 2) == 0x40.toByte() && buf.get(off + 3) == 0x39.toByte() &&
                ((buf.get(off + 4).toInt() and 0x1f) == 0x03) &&
                ((buf.get(off + 6).toInt() and 0xff) <= 0x07) &&
                (buf.get(off + 7).toInt() and 0xff) == 0x36 &&
                matchManagerArm64Tail(buf, off)
        },
        matchesPatched = { buf, off, _ ->
            buf.get(off) == 0x23.toByte() && buf.get(off + 1) == 0x00.toByte() &&
                buf.get(off + 2) == 0x80.toByte() && buf.get(off + 3) == 0x52.toByte() &&
                buf.get(off + 4) == 0x03.toByte() && buf.get(off + 5) == 0x20.toByte() &&
                buf.get(off + 6) == 0x00.toByte() && buf.get(off + 7) == 0x39.toByte() &&
                matchManagerArm64Tail(buf, off)
        }
    )

    private val ALL_GATES = listOf(CLI_GATE_X64, CLI_GATE_ARM64, MANAGER_GATE_X64, MANAGER_GATE_ARM64)

    fun parseElfExecutableInfo(file: File): ElfInfo? {
        if (!file.isFile || file.length() < 64L) return null
        return runCatching {
            RandomAccessFile(file, "r").use { raf ->
                val fileSize = raf.length()
                val ident = ByteArray(16)
                raf.readFully(ident)
                if (ident[0] != 0x7f.toByte() || ident[1] != 'E'.code.toByte() ||
                    ident[2] != 'L'.code.toByte() || ident[3] != 'F'.code.toByte()
                ) {
                    return null
                }
                val elfClass = ident[4].toInt() and 0xff
                val dataOrder = ident[5].toInt() and 0xff
                val littleEndian = when (dataOrder) {
                    1 -> true
                    2 -> false
                    else -> return null
                }

                fun readU16(arr: ByteArray, off: Int): Int {
                    val b0 = arr[off].toInt() and 0xff
                    val b1 = arr[off + 1].toInt() and 0xff
                    return if (littleEndian) b0 or (b1 shl 8) else (b0 shl 8) or b1
                }

                fun readU32(arr: ByteArray, off: Int): Long {
                    val b0 = arr[off].toLong() and 0xffL
                    val b1 = arr[off + 1].toLong() and 0xffL
                    val b2 = arr[off + 2].toLong() and 0xffL
                    val b3 = arr[off + 3].toLong() and 0xffL
                    return if (littleEndian) {
                        b0 or (b1 shl 8) or (b2 shl 16) or (b3 shl 24)
                    } else {
                        (b0 shl 24) or (b1 shl 16) or (b2 shl 8) or b3
                    }
                }

                fun readU64(arr: ByteArray, off: Int): Long {
                    val lo = readU32(arr, off)
                    val hi = readU32(arr, off + 4)
                    return if (littleEndian) lo or (hi shl 32) else (lo shl 32) or hi
                }

                val hdrSize = if (elfClass == 2) 64 else if (elfClass == 1) 52 else return null
                val header = ByteArray(hdrSize)
                raf.seek(0)
                raf.readFully(header)

                val machine = readU16(header, 18)
                val arch = when (machine) {
                    0x3e -> Arch.X64
                    0xb7 -> Arch.ARM64
                    else -> null
                }

                val phoff = if (elfClass == 2) readU64(header, 32) else readU32(header, 28)
                val phentsize = if (elfClass == 2) readU16(header, 54) else readU16(header, 42)
                val phnum = if (elfClass == 2) readU16(header, 56) else readU16(header, 44)
                if (phentsize < 32 || phnum <= 0 || phoff < 0 || phoff + phentsize.toLong() * phnum > fileSize) {
                    return null
                }

                val rawRanges = mutableListOf<LongRange>()
                val entry = ByteArray(phentsize)
                for (i in 0 until phnum) {
                    raf.seek(phoff + i.toLong() * phentsize)
                    raf.readFully(entry)
                    val pType: Long
                    val pFlags: Long
                    val pOffset: Long
                    val pFilesz: Long
                    if (elfClass == 2) {
                        pType = readU32(entry, 0)
                        pFlags = readU32(entry, 4)
                        pOffset = readU64(entry, 8)
                        pFilesz = readU64(entry, 32)
                    } else {
                        pType = readU32(entry, 0)
                        pOffset = readU32(entry, 4)
                        pFilesz = readU32(entry, 16)
                        pFlags = readU32(entry, 24)
                    }
                    if (pType == 1L && (pFlags and 1L) != 0L && pFilesz > 0L) {
                        val start = pOffset.coerceAtLeast(0L)
                        val end = (pOffset + pFilesz).coerceAtMost(fileSize)
                        if (start < end) {
                            rawRanges.add(start until end)
                        }
                    }
                }
                if (rawRanges.isEmpty()) return null
                ElfInfo(arch, mergeRanges(rawRanges))
            }
        }.getOrNull()
    }

    private fun mergeRanges(ranges: List<LongRange>): List<LongRange> {
        val sorted = ranges.sortedBy { it.first }
        val out = mutableListOf<LongRange>()
        for (r in sorted) {
            if (out.isNotEmpty() && r.first <= out.last().last + 1L) {
                val prev = out.removeAt(out.lastIndex)
                out.add(prev.first..maxOf(prev.last, r.last))
            } else {
                out.add(r)
            }
        }
        return out
    }

    private fun resolveGateInChannel(
        channel: FileChannel,
        ranges: List<LongRange>,
        gate: GateSpec
    ): GateMatch {
        var unpatchedOff = -1L
        var patchedOff = -1L

        for (range in ranges) {
            val segStart = range.first
            val segLen = (range.last - range.first + 1L)
            if (segLen < gate.matchLen) continue
            if (segLen > Int.MAX_VALUE.toLong()) continue

            val buf = channel.map(FileChannel.MapMode.READ_ONLY, segStart, segLen)
            val limit = segLen.toInt() - gate.matchLen
            var pos = 0
            while (pos <= limit) {
                if (gate.matchesUnpatched(buf, pos, 0)) {
                    if (unpatchedOff >= 0L) {
                        throw SignatureAmbiguousException("${gate.name} unpatched signature is not unique")
                    }
                    unpatchedOff = segStart + pos
                    pos += gate.matchLen
                    continue
                }
                if (gate.matchesPatched(buf, pos, 0)) {
                    if (patchedOff >= 0L) {
                        throw SignatureAmbiguousException("${gate.name} patched signature is not unique")
                    }
                    patchedOff = segStart + pos
                    pos += gate.matchLen
                    continue
                }
                pos++
            }
        }

        if (unpatchedOff >= 0L && patchedOff >= 0L) {
            throw SignatureAmbiguousException("${gate.name} has both patched and unpatched signatures")
        }
        if (patchedOff >= 0L) {
            return GateMatch(gate.name, GateState.PATCHED, patchedOff + gate.writeOffsetDelta, gate.fixBytes)
        }
        if (unpatchedOff >= 0L) {
            return GateMatch(gate.name, GateState.UNPATCHED, unpatchedOff + gate.writeOffsetDelta, gate.fixBytes)
        }
        throw SignatureNotFoundException("${gate.name} signature not found")
    }

    fun inspectGates(file: File): List<GateMatch> {
        val info = parseElfExecutableInfo(file) ?: return emptyList()
        val arch = info.arch ?: return emptyList()
        val candidates = ALL_GATES.filter { it.arch == arch }
        val matches = mutableListOf<GateMatch>()
        RandomAccessFile(file, "r").use { raf ->
            val ch = raf.channel
            for (gate in candidates) {
                try {
                    matches.add(resolveGateInChannel(ch, info.execRanges, gate))
                } catch (_: SignatureNotFoundException) {
                    // Not every binary carries every gate (e.g. language_server has only MANAGER_GATE).
                }
            }
        }
        return matches
    }

    private fun filesEqual(a: File, b: File): Boolean {
        if (!a.isFile || !b.isFile || a.length() != b.length()) return false
        val bufA = ByteArray(256 * 1024)
        val bufB = ByteArray(256 * 1024)
        FileInputStream(a).use { inA ->
            FileInputStream(b).use { inB ->
                while (true) {
                    val nA = inA.read(bufA)
                    if (nA < 0) return inB.read() < 0
                    var off = 0
                    while (off < nA) {
                        val nB = inB.read(bufB, off, nA - off)
                        if (nB <= 0) return false
                        off += nB
                    }
                    for (i in 0 until nA) {
                        if (bufA[i] != bufB[i]) return false
                    }
                }
            }
        }
    }

    private fun binaryBackupMatchesCurrent(current: File, backup: File): Boolean {
        if (!current.isFile || !backup.isFile || current.length() != backup.length()) return false
        val savedMatches = runCatching { inspectGates(backup) }.getOrNull() ?: return false
        val currentMatches = runCatching { inspectGates(current) }.getOrNull() ?: return false
        if (savedMatches.isEmpty() || savedMatches.size != currentMatches.size) return false

        val replacements = mutableListOf<Pair<Long, ByteArray>>()
        val currentByName = currentMatches.associateBy { it.gateName }
        for (saved in savedMatches) {
            if (saved.state != GateState.UNPATCHED) return false
            val cur = currentByName[saved.gateName] ?: return false
            if (cur.writeOffset != saved.writeOffset) return false
            if (cur.state == GateState.PATCHED) {
                replacements.add(saved.writeOffset to saved.fixBytes)
            }
        }
        if (replacements.isEmpty()) return false

        val chunkSize = 256 * 1024
        val savedBuf = ByteArray(chunkSize)
        val curBuf = ByteArray(chunkSize)
        var pos = 0L
        FileInputStream(backup).use { inSaved ->
            FileInputStream(current).use { inCur ->
                while (true) {
                    val n = inSaved.read(savedBuf)
                    if (n <= 0) break
                    var readCur = 0
                    while (readCur < n) {
                        val r = inCur.read(curBuf, readCur, n - readCur)
                        if (r <= 0) return false
                        readCur += r
                    }
                    for ((repOff, fix) in replacements) {
                        val start = maxOf(repOff, pos)
                        val end = minOf(repOff + fix.size.toLong(), pos + n.toLong())
                        if (start < end) {
                            var p = start
                            while (p < end) {
                                savedBuf[(p - pos).toInt()] = fix[(p - repOff).toInt()]
                                p++
                            }
                        }
                    }
                    for (i in 0 until n) {
                        if (savedBuf[i] != curBuf[i]) return false
                    }
                    pos += n.toLong()
                }
            }
        }
        return true
    }

    private fun getFileMode(file: File): Int {
        return runCatching { Os.stat(file.absolutePath).st_mode and 0b111111111111 }
            .getOrDefault(0b111101101)
    }

    private fun copyFileAtomic(src: File, dst: File, mode: Int): Boolean {
        val pid = runCatching { Os.getpid() }.getOrDefault(0)
        val tmp = File(dst.parentFile, "${dst.name}.agypatch.$pid.tmp")
        return try {
            FileInputStream(src).use { input ->
                FileOutputStream(tmp).use { output ->
                    val buf = ByteArray(256 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        output.write(buf, 0, n)
                    }
                    output.flush()
                    runCatching { output.fd.sync() }
                }
            }
            runCatching { Os.chmod(tmp.absolutePath, mode) }
            if (!tmp.renameTo(dst)) {
                tmp.delete()
                false
            } else {
                true
            }
        } catch (_: Exception) {
            runCatching { tmp.delete() }
            false
        }
    }

    private fun ensurePristineBackup(target: File): File? {
        val bak = File(target.parentFile, target.name + BACKUP_SUFFIX)
        if (bak.isFile) {
            if (filesEqual(target, bak)) {
                val bakGates = runCatching { inspectGates(bak) }.getOrNull() ?: return null
                if (bakGates.none { it.state == GateState.PATCHED }) {
                    return bak
                }
                return null
            }
            if (binaryBackupMatchesCurrent(target, bak)) {
                return bak
            }
        }
        val currentGates = runCatching { inspectGates(target) }.getOrNull() ?: return null
        if (currentGates.any { it.state == GateState.PATCHED }) {
            // Current binary already patched without a valid pristine backup; refuse to overwrite backup.
            return null
        }
        val mode = getFileMode(target)
        if (!copyFileAtomic(target, bak, mode)) return null
        if (!filesEqual(target, bak)) {
            runCatching { bak.delete() }
            return null
        }
        return bak
    }

    /**
     * Patches all matching unpatched ELF eligibility gates in [target].
     * Returns [PatchOutcome.matchedAnyGate] = false if the binary has no recognized
     * ELF gate signatures (allowing caller to decide whether to use legacy fallback).
     */
    fun patchElfBinary(target: File): PatchOutcome {
        val matches = try {
            inspectGates(target)
        } catch (e: SignatureAmbiguousException) {
            return PatchOutcome(
                anyChanged = false,
                alreadyPatched = false,
                matchedAnyGate = true,
                error = e.message
            )
        } catch (e: Exception) {
            return PatchOutcome(
                anyChanged = false,
                alreadyPatched = false,
                matchedAnyGate = false,
                error = e.message
            )
        }

        if (matches.isEmpty()) {
            return PatchOutcome(anyChanged = false, alreadyPatched = false, matchedAnyGate = false)
        }

        val toPatch = matches.filter { it.state == GateState.UNPATCHED }
        if (toPatch.isEmpty()) {
            return PatchOutcome(
                anyChanged = false,
                alreadyPatched = true,
                matchedAnyGate = true,
                appliedGates = matches.map { it.gateName }
            )
        }

        val backup = ensurePristineBackup(target) ?: return PatchOutcome(
            anyChanged = false,
            alreadyPatched = false,
            matchedAnyGate = true,
            error = "Could not create or verify pristine backup ${target.name}$BACKUP_SUFFIX"
        )

        val origMode = getFileMode(target)
        val pid = runCatching { Os.getpid() }.getOrDefault(0)
        val tmp = File(target.parentFile, "${target.name}.agypatch.$pid.tmp")
        try {
            val chunkSize = 256 * 1024
            val buf = ByteArray(chunkSize)
            var pos = 0L
            FileInputStream(target).use { input ->
                FileOutputStream(tmp).use { output ->
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        for (m in toPatch) {
                            val start = maxOf(m.writeOffset, pos)
                            val end = minOf(m.writeOffset + m.fixBytes.size.toLong(), pos + n.toLong())
                            if (start < end) {
                                var p = start
                                while (p < end) {
                                    buf[(p - pos).toInt()] = m.fixBytes[(p - m.writeOffset).toInt()]
                                    p++
                                }
                            }
                        }
                        output.write(buf, 0, n)
                        pos += n.toLong()
                    }
                    output.flush()
                    runCatching { output.fd.sync() }
                }
            }

            // Verify staged file before replacing target
            val stagedMatches = inspectGates(tmp)
            val stagedByName = stagedMatches.associateBy { it.gateName }
            val verifiedStaged = toPatch.all { orig ->
                val st = stagedByName[orig.gateName]
                st != null && st.state == GateState.PATCHED && st.writeOffset == orig.writeOffset
            }
            if (!verifiedStaged) {
                runCatching { tmp.delete() }
                return PatchOutcome(
                    anyChanged = false,
                    alreadyPatched = false,
                    matchedAnyGate = true,
                    error = "Post-patch verification failed on staged binary"
                )
            }

            runCatching { Os.chmod(tmp.absolutePath, origMode) }
            if (!tmp.renameTo(target)) {
                runCatching { tmp.delete() }
                return PatchOutcome(
                    anyChanged = false,
                    alreadyPatched = false,
                    matchedAnyGate = true,
                    error = "Atomic rename failed"
                )
            }

            // Final verification on live target
            val finalMatches = inspectGates(target)
            val finalByName = finalMatches.associateBy { it.gateName }
            val verifiedFinal = toPatch.all { orig ->
                val st = finalByName[orig.gateName]
                st != null && st.state == GateState.PATCHED && st.writeOffset == orig.writeOffset
            }
            if (!verifiedFinal) {
                copyFileAtomic(backup, target, origMode)
                return PatchOutcome(
                    anyChanged = false,
                    alreadyPatched = false,
                    matchedAnyGate = true,
                    error = "Final verification failed; rolled back from backup"
                )
            }

            return PatchOutcome(
                anyChanged = true,
                alreadyPatched = false,
                matchedAnyGate = true,
                appliedGates = toPatch.map { it.gateName }
            )
        } catch (e: Exception) {
            runCatching { tmp.delete() }
            return PatchOutcome(
                anyChanged = false,
                alreadyPatched = false,
                matchedAnyGate = true,
                error = e.message
            )
        }
    }

    /**
     * Restores [target] from its pristine `.agybak` backup if present and valid.
     * Returns true if restored, false if no valid backup existed.
     */
    fun restoreFromBackup(target: File): Boolean {
        val bak = File(target.parentFile, target.name + BACKUP_SUFFIX)
        if (!bak.isFile) return false
        val bakMatches = runCatching { inspectGates(bak) }.getOrNull() ?: return false
        if (bakMatches.isNotEmpty() && bakMatches.any { it.state != GateState.UNPATCHED }) {
            return false
        }
        val origMode = getFileMode(target)
        if (!copyFileAtomic(bak, target, origMode)) return false
        if (!filesEqual(bak, target)) return false
        runCatching { bak.delete() }
        return true
    }
}
