package com.winlator.cmod.core

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets
import java.util.Locale

/**
 * Lightweight, strictly bounds-checked PE32/PE32+ import inspector and game-engine
 * fingerprinter used by Compat Rescue to tailor troubleshooting advice to the actual game
 * instead of applying rigid one-size-fits-all tweaks.
 */
object PrismPeInspector {
    private const val MAX_SECTIONS = 96
    private const val MAX_IMPORTS = 256
    private const val MAX_DLL_NAME_LEN = 128
    private const val MAX_DIR_ENTRIES_SCAN = 256

    enum class DetectedEngine {
        UNKNOWN,
        UNITY,
        GODOT,
        CHROMIUM_NWJS,
        UNREAL,
        MODERN_DX12,
        GALGAME_VN,
        CLASSIC_DDRAW,
        CLASSIC_DX9,
        LEGACY_OPENGL
    }

    data class PeInspectionResult(
        val isValidPe: Boolean = false,
        val is64Bit: Boolean = false,
        val importedDlls: Set<String> = emptySet(),
        val hasGodotEmbeddedPck: Boolean = false
    ) {
        companion object {
            val EMPTY = PeInspectionResult()
        }
    }

    data class MissingRuntimeHint(
        val dllName: String,
        val runtimePackage: String
    )

    data class GameCompatibilityProbe(
        val engine: DetectedEngine,
        val engineDisplayLabel: String?,
        val pe: PeInspectionResult,
        val hasMidiAssets: Boolean,
        val likelyMissingRuntimes: List<MissingRuntimeHint>
    )

    private data class PeSection(
        val virtualAddress: Long,
        val virtualSize: Long,
        val rawDataOffset: Long,
        val rawDataSize: Long
    )

    private val MIDI_SUBDIR_NAMES = setOf("bgm", "music", "midi", "sound", "audio", "data", "se")

    /**
     * Inspects a Windows PE executable (.exe) for bitness, imported DLL names, and Godot's
     * trailing `GDPC` PCK trailer. Never throws; returns [PeInspectionResult.EMPTY] on errors.
     */
    @JvmStatic
    fun inspectPeBinary(exeFile: File?): PeInspectionResult {
        if (exeFile == null || !exeFile.isFile || exeFile.length() < 64L) {
            return PeInspectionResult.EMPTY
        }
        return runCatching {
            RandomAccessFile(exeFile, "r").use { raf ->
                val fileLen = raf.length()
                val dosHeader = ByteArray(64)
                raf.seek(0L)
                raf.readFully(dosHeader)
                if (dosHeader[0].toInt() != 'M'.code || dosHeader[1].toInt() != 'Z'.code) {
                    return@use PeInspectionResult.EMPTY
                }

                val hasGodotPck = checkTrailingGdpcMagic(raf, fileLen)

                val peOffset = u32(dosHeader, 0x3C)
                if (peOffset < 64L || peOffset + 24L > fileLen) {
                    return@use PeInspectionResult(hasGodotEmbeddedPck = hasGodotPck)
                }

                val coffHeader = ByteArray(24)
                raf.seek(peOffset)
                raf.readFully(coffHeader)
                if (coffHeader[0].toInt() != 'P'.code ||
                    coffHeader[1].toInt() != 'E'.code ||
                    coffHeader[2].toInt() != 0 ||
                    coffHeader[3].toInt() != 0
                ) {
                    return@use PeInspectionResult(hasGodotEmbeddedPck = hasGodotPck)
                }

                val numSections = u16(coffHeader, 6).coerceAtMost(MAX_SECTIONS)
                val optHeaderSize = u16(coffHeader, 20)
                val optOffset = peOffset + 24L
                if (optHeaderSize < 96 || optOffset + optHeaderSize > fileLen) {
                    return@use PeInspectionResult(isValidPe = true, hasGodotEmbeddedPck = hasGodotPck)
                }

                val optBuf = ByteArray(optHeaderSize.coerceAtMost(4096))
                raf.seek(optOffset)
                raf.readFully(optBuf)
                val magic = u16(optBuf, 0)
                val is64Bit = when (magic) {
                    0x010B -> false
                    0x020B -> true
                    else -> return@use PeInspectionResult(isValidPe = false, hasGodotEmbeddedPck = hasGodotPck)
                }

                // Import Table DataDirectory entry is index 1 (offset 104 for PE32, 120 for PE32+)
                val importDirOffset = if (is64Bit) 120 else 104
                val importRva = if (optBuf.size >= importDirOffset + 8) u32(optBuf, importDirOffset) else 0L

                val sections = ArrayList<PeSection>(numSections)
                val secTableOffset = optOffset + optHeaderSize.toLong()
                if (numSections > 0 && secTableOffset + numSections * 40L <= fileLen) {
                    val secBytes = ByteArray(numSections * 40)
                    raf.seek(secTableOffset)
                    raf.readFully(secBytes)
                    for (i in 0 until numSections) {
                        val base = i * 40
                        sections.add(
                            PeSection(
                                virtualAddress = u32(secBytes, base + 12),
                                virtualSize = u32(secBytes, base + 8),
                                rawDataSize = u32(secBytes, base + 16),
                                rawDataOffset = u32(secBytes, base + 20)
                            )
                        )
                    }
                }

                val imports = LinkedHashSet<String>()
                if (importRva > 0L && sections.isNotEmpty()) {
                    val importFileOffset = rvaToFileOffset(importRva, sections)
                    if (importFileOffset != null && importFileOffset + 20L <= fileLen) {
                        val desc = ByteArray(20)
                        for (i in 0 until MAX_IMPORTS) {
                            val off = importFileOffset + i * 20L
                            if (off + 20L > fileLen) break
                            raf.seek(off)
                            raf.readFully(desc)
                            val origFirstThunk = u32(desc, 0)
                            val nameRva = u32(desc, 12)
                            val firstThunk = u32(desc, 16)
                            if (origFirstThunk == 0L && nameRva == 0L && firstThunk == 0L) break
                            if (nameRva > 0L) {
                                val nameOff = rvaToFileOffset(nameRva, sections)
                                if (nameOff != null && nameOff < fileLen) {
                                    val dll = readAsciiCString(raf, nameOff, fileLen)
                                        .trim()
                                        .lowercase(Locale.ROOT)
                                    if (dll.endsWith(".dll")) {
                                        imports.add(dll)
                                    }
                                }
                            }
                        }
                    }
                }

                PeInspectionResult(
                    isValidPe = true,
                    is64Bit = is64Bit,
                    importedDlls = imports,
                    hasGodotEmbeddedPck = hasGodotPck
                )
            }
        }.getOrDefault(PeInspectionResult.EMPTY)
    }

    @JvmStatic
    fun isGodotGame(exeFile: File?, exeDir: File?, pe: PeInspectionResult? = null): Boolean {
        val inspected = pe ?: inspectPeBinary(exeFile)
        if (inspected.hasGodotEmbeddedPck) return true
        val dir = exeDir?.takeIf { it.isDirectory } ?: exeFile?.parentFile?.takeIf { it.isDirectory } ?: return false
        val entries = dir.listFiles() ?: return false
        var scanned = 0
        for (entry in entries) {
            if (++scanned > MAX_DIR_ENTRIES_SCAN) break
            if (!entry.isFile) continue
            val lower = entry.name.lowercase(Locale.ROOT)
            if (lower.endsWith(".pck") && fileStartsWithGdpc(entry)) return true
            if (lower.startsWith("libgodot") || lower.startsWith("godot") && lower.endsWith(".dll")) return true
        }
        return false
    }

    @JvmStatic
    fun isChromiumNwjsGame(exeDir: File?): Boolean {
        val dir = exeDir?.takeIf { it.isDirectory } ?: return false
        val entries = dir.listFiles() ?: return false
        var hasResourcesPak = false
        var hasIcuDat = false
        var scanned = 0
        for (entry in entries) {
            if (++scanned > MAX_DIR_ENTRIES_SCAN) break
            val lower = entry.name.lowercase(Locale.ROOT)
            if (entry.isFile) {
                if (lower == "nw.dll" || lower == "nw.exe" || lower == "chrome_elf.dll" || lower == "nw_elf.dll") {
                    return true
                }
                if (lower == "resources.pak" || lower == "nw_100_percent.pak") hasResourcesPak = true
                if (lower == "icudtl.dat") hasIcuDat = true
            }
        }
        if (hasResourcesPak && hasIcuDat) return true
        if (File(dir, "www/js/rpg_core.js").isFile || File(dir, "js/rmmz_core.js").isFile) return true
        return false
    }

    @JvmStatic
    fun hasMidiAssets(exeDir: File?): Boolean {
        val dir = exeDir?.takeIf { it.isDirectory } ?: return false
        val entries = dir.listFiles() ?: return false
        var scanned = 0
        for (entry in entries) {
            if (++scanned > MAX_DIR_ENTRIES_SCAN) break
            val lower = entry.name.lowercase(Locale.ROOT)
            if (entry.isFile && (lower.endsWith(".mid") || lower.endsWith(".midi") || lower.endsWith(".rmi"))) {
                return true
            }
            if (entry.isDirectory && lower in MIDI_SUBDIR_NAMES) {
                val sub = entry.listFiles() ?: continue
                var subScanned = 0
                for (child in sub) {
                    if (++subScanned > 96) break
                    if (!child.isFile) continue
                    val cl = child.name.lowercase(Locale.ROOT)
                    if (cl.endsWith(".mid") || cl.endsWith(".midi") || cl.endsWith(".rmi")) {
                        return true
                    }
                }
            }
        }
        return false
    }

    /**
     * Conservatively checks only well-known redistributable runtime DLLs imported by [pe].
     * Skips entirely if [containerWindowsDir] is absent or uninitialized (no `system32`) to avoid
     * false alarms before a container's first boot.
     */
    @JvmStatic
    fun findLikelyMissingRuntimes(
        pe: PeInspectionResult,
        exeDir: File?,
        containerWindowsDir: File?
    ): List<MissingRuntimeHint> {
        if (!pe.isValidPe || pe.importedDlls.isEmpty() || containerWindowsDir == null) return emptyList()
        val system32 = File(containerWindowsDir, "system32")
        if (!system32.isDirectory) return emptyList()
        val syswow64 = File(containerWindowsDir, "syswow64")

        val localDlls = exeDir?.takeIf { it.isDirectory }
            ?.listFiles()
            ?.asSequence()
            ?.take(MAX_DIR_ENTRIES_SCAN)
            ?.filter { it.isFile && it.name.endsWith(".dll", ignoreCase = true) }
            ?.map { it.name.lowercase(Locale.ROOT) }
            ?.toSet()
            .orEmpty()

        val searchDirs = if (pe.is64Bit) {
            listOf(system32)
        } else {
            listOfNotNull(syswow64.takeIf { it.isDirectory }, system32)
        }

        val results = ArrayList<MissingRuntimeHint>()
        val seenPackages = HashSet<String>()
        for (dll in pe.importedDlls) {
            val pkg = classifyRedistributableDll(dll) ?: continue
            if (dll in localDlls) continue
            val presentInPrefix = searchDirs.any { dir ->
                File(dir, dll).isFile || dir.list()?.any { it.equals(dll, ignoreCase = true) } == true
            }
            if (!presentInPrefix && seenPackages.add(pkg)) {
                results.add(MissingRuntimeHint(dllName = dll, runtimePackage = pkg))
            }
        }
        return results
    }

    @JvmStatic
    fun classifyRedistributableDll(dllLower: String): String? = when {
        dllLower == "vcruntime140.dll" ||
            dllLower == "vcruntime140_1.dll" ||
            dllLower == "msvcp140.dll" ||
            dllLower == "concrt140.dll" ||
            dllLower == "mfc140u.dll" ||
            dllLower == "mfc140.dll" -> "Visual C++ 2015–2022"

        dllLower == "msvcr120.dll" || dllLower == "msvcp120.dll" || dllLower == "mfc120u.dll" ->
            "Visual C++ 2013"

        dllLower == "msvcr110.dll" || dllLower == "msvcp110.dll" ->
            "Visual C++ 2012"

        dllLower == "msvcr100.dll" || dllLower == "msvcp100.dll" || dllLower == "mfc100u.dll" ->
            "Visual C++ 2010"

        dllLower.startsWith("d3dx9_") ||
            dllLower.startsWith("d3dx10_") ||
            dllLower.startsWith("d3dx11_") ||
            dllLower == "d3dcompiler_43.dll" ||
            dllLower == "d3dcompiler_47.dll" -> "DirectX 9/10/11 Runtime"

        dllLower == "xaudio2_7.dll" || dllLower == "x3daudio1_7.dll" || dllLower == "xapofx1_5.dll" ->
            "DirectX Audio (XAudio2)"

        else -> null
    }

    @JvmStatic
    fun probeGame(
        exeFile: File?,
        exeDir: File?,
        containerWindowsDir: File?
    ): GameCompatibilityProbe {
        val pe = inspectPeBinary(exeFile)
        val dir = exeDir ?: exeFile?.parentFile
        val compatDetect = if (exeFile != null || dir != null) {
            PrismGameCompatEngine.detectGameProfile(exeFile ?: dir)
        } else {
            null
        }

        val engine: DetectedEngine
        val label: String?
        when {
            isGodotGame(exeFile, dir, pe) -> {
                engine = DetectedEngine.GODOT
                label = "Godot"
            }

            isChromiumNwjsGame(dir) -> {
                engine = DetectedEngine.CHROMIUM_NWJS
                label = "NW.js / RPG Maker"
            }

            PrismGameCompatEngine.isUnityGame(dir) -> {
                engine = DetectedEngine.UNITY
                label = "Unity"
            }

            isUnrealDir(dir, exeFile?.name?.lowercase(Locale.ROOT).orEmpty()) -> {
                if (pe.isValidPe && "d3d12.dll" in pe.importedDlls && "d3d11.dll" !in pe.importedDlls) {
                    engine = DetectedEngine.MODERN_DX12
                    label = "Unreal / DX12"
                } else {
                    engine = DetectedEngine.UNREAL
                    label = "Unreal Engine"
                }
            }

            compatDetect?.profile == PrismGameCompatEngine.SceneProfile.GALGAME -> {
                engine = DetectedEngine.GALGAME_VN
                label = compatDetect.engineLabel ?: "Visual Novel"
            }

            compatDetect?.profile == PrismGameCompatEngine.SceneProfile.STRATEGY_RETRO -> {
                engine = DetectedEngine.CLASSIC_DDRAW
                label = compatDetect.engineLabel ?: "DirectDraw (2D)"
            }

            pe.isValidPe &&
                "ddraw.dll" in pe.importedDlls &&
                "d3d11.dll" !in pe.importedDlls &&
                "d3d12.dll" !in pe.importedDlls &&
                "vulkan-1.dll" !in pe.importedDlls -> {
                engine = DetectedEngine.CLASSIC_DDRAW
                label = "DirectDraw (2D)"
            }

            pe.isValidPe &&
                "d3d12.dll" in pe.importedDlls &&
                "d3d11.dll" !in pe.importedDlls -> {
                engine = DetectedEngine.MODERN_DX12
                label = "DirectX 12"
            }

            pe.isValidPe &&
                !pe.is64Bit &&
                ("d3d9.dll" in pe.importedDlls || "d3d8.dll" in pe.importedDlls) &&
                "d3d11.dll" !in pe.importedDlls &&
                "d3d12.dll" !in pe.importedDlls &&
                "vulkan-1.dll" !in pe.importedDlls -> {
                engine = DetectedEngine.CLASSIC_DX9
                label = "DirectX 8/9 (32-bit)"
            }

            pe.isValidPe &&
                "opengl32.dll" in pe.importedDlls &&
                "d3d9.dll" !in pe.importedDlls &&
                "d3d10.dll" !in pe.importedDlls &&
                "d3d11.dll" !in pe.importedDlls &&
                "d3d12.dll" !in pe.importedDlls &&
                "vulkan-1.dll" !in pe.importedDlls -> {
                engine = DetectedEngine.LEGACY_OPENGL
                label = "OpenGL"
            }

            else -> {
                engine = DetectedEngine.UNKNOWN
                label = compatDetect?.engineLabel
            }
        }

        val midi = hasMidiAssets(dir)
        val missingRuntimes = findLikelyMissingRuntimes(pe, dir, containerWindowsDir)
        return GameCompatibilityProbe(
            engine = engine,
            engineDisplayLabel = label,
            pe = pe,
            hasMidiAssets = midi,
            likelyMissingRuntimes = missingRuntimes
        )
    }

    private fun isUnrealDir(dir: File?, exeLower: String): Boolean {
        if (dir == null || !dir.isDirectory) return false
        if (File(dir, "Engine/Binaries").isDirectory) return true
        if (exeLower.endsWith("-win64-shipping.exe") || exeLower.endsWith("-win32-shipping.exe")) return true
        val dirName = dir.name.lowercase(Locale.ROOT)
        val parent = dir.parentFile
        if ((dirName == "win64" || dirName == "win32") && parent?.name.equals("binaries", ignoreCase = true)) {
            val gameRoot = parent?.parentFile
            if (gameRoot != null && (
                    File(gameRoot, "Engine/Binaries").isDirectory ||
                    gameRoot.parentFile?.let { File(it, "Engine/Binaries").isDirectory } == true
                )
            ) {
                return true
            }
        }
        return false
    }

    private fun checkTrailingGdpcMagic(raf: RandomAccessFile, fileLen: Long): Boolean {
        if (fileLen < 16L) return false
        val tail = ByteArray(4)
        raf.seek(fileLen - 4L)
        raf.readFully(tail)
        return tail[0].toInt() == 'G'.code &&
            tail[1].toInt() == 'D'.code &&
            tail[2].toInt() == 'P'.code &&
            tail[3].toInt() == 'C'.code
    }

    private fun fileStartsWithGdpc(file: File): Boolean = runCatching {
        if (file.length() < 4L) return@runCatching false
        RandomAccessFile(file, "r").use { raf ->
            val hdr = ByteArray(4)
            raf.readFully(hdr)
            hdr[0].toInt() == 'G'.code &&
                hdr[1].toInt() == 'D'.code &&
                hdr[2].toInt() == 'P'.code &&
                hdr[3].toInt() == 'C'.code
        }
    }.getOrDefault(false)

    private fun rvaToFileOffset(rva: Long, sections: List<PeSection>): Long? {
        for (sec in sections) {
            val span = maxOf(sec.virtualSize, sec.rawDataSize)
            if (span <= 0L) continue
            if (rva >= sec.virtualAddress && rva < sec.virtualAddress + span) {
                val delta = rva - sec.virtualAddress
                if (delta < sec.rawDataSize) {
                    return sec.rawDataOffset + delta
                }
            }
        }
        return null
    }

    private fun readAsciiCString(raf: RandomAccessFile, offset: Long, fileLen: Long): String {
        val len = minOf(MAX_DLL_NAME_LEN.toLong(), fileLen - offset).toInt()
        if (len <= 0) return ""
        val buf = ByteArray(len)
        raf.seek(offset)
        val read = raf.read(buf)
        if (read <= 0) return ""
        var end = 0
        while (end < read && buf[end].toInt() != 0) end++
        return String(buf, 0, end, StandardCharsets.US_ASCII)
    }

    private fun u16(bytes: ByteArray, offset: Int): Int =
        ByteBuffer.wrap(bytes, offset, 2).order(ByteOrder.LITTLE_ENDIAN).short.toInt() and 0xFFFF

    private fun u32(bytes: ByteArray, offset: Int): Long =
        ByteBuffer.wrap(bytes, offset, 4).order(ByteOrder.LITTLE_ENDIAN).int.toLong() and 0xFFFFFFFFL
}
