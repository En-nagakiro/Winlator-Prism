package com.winlator.cmod.core

import android.util.Log
import com.winlator.cmod.container.Container
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Locale

/**
 * Maintains critical Windows Side-by-Side (WinSxS) assemblies inside a Wine prefix:
 *
 * 1. **Microsoft.Windows.Common-Controls 6.0**:
 *    Wine 11 / Proton 11 splits `comctl32` into v5 (`comctl32.dll`) and v6 (`comctl32_v6.dll`),
 *    where `TaskDialog`/`TaskDialogIndirect` (ordinals 344/345) live exclusively in v6 and are
 *    only resolved via WinSxS. Missing assemblies abort modern games/launchers with
 *    `unimplemented function COMCTL32.dll.345` and strip manifest compatibility contexts
 *    (causing `GetVersionEx` to fall back to Windows 8).
 *    Synchronizes assemblies against the active Wine/Proton build on every launch without ever
 *    modifying `WINEDLLOVERRIDES` or local game proxy DLLs.
 *
 * 2. **Microsoft.VC80 / VC90 OpenMP & MFC WinSxS manifests**:
 *    Native VC++ 2005/2008 OpenMP (`vcomp*.dll`) and MFC (`mfc80*.dll`, `mfc90*.dll`) DLLs placed
 *    in `system32`/`syswow64` fail initialization with `R6034` unless loaded through a matching
 *    WinSxS assembly manifest. Only acts on native PE DLLs carrying genuine major version 8/9
 *    `VS_FIXEDFILEINFO` resources, publishing all DLLs atomically before writing the manifest.
 */
object PrismWineSxsHelper {
    private const val TAG = "PrismWineSxs"

    private const val COMCTL_V6_SRC = "comctl32_v6.dll"
    private const val COMCTL_DST = "comctl32.dll"
    private const val COMCTL_ASSEMBLY =
        "microsoft.windows.common-controls_6595b64144ccf1df_6.0.2600.2982_none_deadbeef"
    private const val STAMP_FILE = ".prism_src_stamp"
    private const val TMP_SUFFIX = ".prismtmp"

    private val ALL_ARCHES = listOf("amd64", "arm64", "x86")

    private val COMCTL_WINDOW_CLASSES = listOf(
        "Button", "ButtonListBox", "ComboBoxEx32", "ComboLBox", "ComboBox", "Edit", "ListBox",
        "NativeFontCtl", "ReBarWindow32", "ScrollBar", "Static", "SysAnimate32", "SysDateTimePick32",
        "SysHeader32", "SysIPAddress32", "SysLink", "SysListView32", "SysMonthCal32", "SysPager",
        "SysTabControl32", "SysTreeView32", "ToolbarWindow32", "msctls_hotkey32", "msctls_progress32",
        "msctls_statusbar32", "msctls_trackbar32", "msctls_updown32", "tooltips_class32",
    )

    private const val VC_PUBLIC_KEY_TOKEN = "1fc8b3b9a1e18e3b"
    private const val MACHINE_I386 = 0x014c
    private const val MACHINE_AMD64 = 0x8664
    private const val RT_VERSION = 16
    private const val VS_FFI_SIGNATURE = 0xFEEF04BDL

    private data class VcAssemblySpec(val name: String, val major: Int, val dlls: List<String>)

    private val VC_ASSEMBLIES = listOf(
        VcAssemblySpec("Microsoft.VC80.OpenMP", 8, listOf("vcomp.dll")),
        VcAssemblySpec("Microsoft.VC80.MFC", 8, listOf("mfc80.dll", "mfc80u.dll", "mfcm80.dll", "mfcm80u.dll")),
        VcAssemblySpec("Microsoft.VC90.OpenMP", 9, listOf("vcomp90.dll")),
        VcAssemblySpec("Microsoft.VC90.MFC", 9, listOf("mfc90.dll", "mfc90u.dll", "mfcm90.dll", "mfcm90u.dll")),
    )

    private val SYSTEM_DIRS = listOf("system32", "syswow64")

    data class PeVersionInfo(
        val machine: Int,
        val fileVersion: Long,
    ) {
        val majorVersion: Int get() = ((fileVersion ushr 48) and 0xFFFFL).toInt()
    }

    private data class NativeVcDll(val file: File, val version: Long)

    @JvmStatic
    fun ensureLaunchWinSxS(container: Container?, wineInfo: WineInfo?, activeWinePath: String?) {
        if (container?.rootDir == null) return
        val prefixWineDir = File(container.rootDir, ".wine")
        if (!prefixWineDir.isDirectory) return

        val resolvedWinePath = activeWinePath?.takeIf { it.isNotBlank() } ?: wineInfo?.path
        val wineArch = wineInfo?.getArch()
        if (!resolvedWinePath.isNullOrBlank()) {
            try {
                val updated = ensureCommonControlsV6InPrefix(
                    wineLibDir = File(resolvedWinePath, "lib/wine"),
                    wineArch = wineArch,
                    prefixWineDir = prefixWineDir,
                )
                if (updated > 0) {
                    logInfo("Synchronized $updated Common-Controls v6 WinSxS assembly(s) for arch=${wineArch ?: "unknown"}")
                }
            } catch (e: Exception) {
                logWarn("Common-Controls v6 WinSxS maintenance failed", e)
            }
        }

        try {
            val windowsDir = File(prefixWineDir, "drive_c/windows")
            val vcInstalled = ensureVcSideBySideAssemblies(windowsDir)
            if (vcInstalled > 0) {
                logInfo("Synchronized $vcInstalled VC80/VC90 WinSxS assembly(s)")
            }
        } catch (e: Exception) {
            logWarn("VC80/VC90 WinSxS maintenance failed", e)
        }
    }

    /**
     * Ensures `Microsoft.Windows.Common-Controls` 6.0 assemblies inside [prefixWineDir] match
     * [wineLibDir] and [wineArch], pruning stale assemblies from previously active Wine builds.
     *
     * @return number of assemblies installed or updated.
     */
    @JvmStatic
    fun ensureCommonControlsV6InPrefix(
        wineLibDir: File,
        wineArch: String?,
        prefixWineDir: File,
    ): Int {
        if (!wineLibDir.isDirectory || !prefixWineDir.isDirectory) return 0
        val winsxsDir = File(prefixWineDir, "drive_c/windows/winsxs")
        val arches = targetArchesForWine(wineArch)

        // Decided per build: on Wine 11+ split builds `comctl32.dll` is v5 and must never be
        // copied into the v6 WinSxS assembly even if an arch's `comctl32_v6.dll` is absent.
        val isSplitBuild = arches.any { (_, peDir) -> File(File(wineLibDir, peDir), COMCTL_V6_SRC).isFile }
        val srcName = if (isSplitBuild) COMCTL_V6_SRC else COMCTL_DST

        val sources = LinkedHashMap<String, File>()
        for ((arch, peDir) in arches) {
            val src = File(File(wineLibDir, peDir), srcName)
            if (src.isFile) {
                sources[arch] = src
            }
        }
        if (sources.isEmpty()) return 0

        var updated = 0
        for ((arch, src) in sources) {
            val name = "${arch}_$COMCTL_ASSEMBLY"
            val asmDir = File(winsxsDir, name)
            val dst = File(asmDir, COMCTL_DST)
            val stampFile = File(asmDir, STAMP_FILE)
            val expectedStamp = buildSourceStamp(src)

            val needsCopy = !dst.isFile ||
                dst.length() != src.length() ||
                readTrimmedOrNull(stampFile) != expectedStamp

            if (needsCopy) {
                if (!atomicCopy(src, dst)) {
                    logWarn("Failed to install $name from ${src.path}", null)
                    continue
                }
                atomicWriteText(stampFile, expectedStamp)
                updated++
            }

            // Always publish manifest AFTER the DLL is guaranteed on disk.
            if (dst.isFile) {
                val manifestFile = File(winsxsDir, "manifests/$name.manifest")
                val expectedManifest = commonControlsManifestText(arch)
                if (!manifestFile.isFile || readTextOrNull(manifestFile) != expectedManifest) {
                    atomicWriteText(manifestFile, expectedManifest)
                }
            }
        }

        // Prune assemblies for architectures not served by the current Wine build.
        for (arch in ALL_ARCHES) {
            if (sources.containsKey(arch)) continue
            val name = "${arch}_$COMCTL_ASSEMBLY"
            val manifestFile = File(winsxsDir, "manifests/$name.manifest")
            if (manifestFile.exists()) manifestFile.delete()
            val staleDir = File(winsxsDir, name)
            if (staleDir.exists()) staleDir.deleteRecursively()
        }

        return updated
    }

    /**
     * Generates WinSxS assemblies and manifests for native VC++ 2005/2008 OpenMP and MFC DLLs
     * already present in `system32`/`syswow64` under [windowsDir].
     *
     * @return number of assemblies installed or updated.
     */
    @JvmStatic
    fun ensureVcSideBySideAssemblies(windowsDir: File?): Int {
        if (windowsDir == null || !windowsDir.isDirectory) return 0
        val winsxsDir = File(windowsDir, "winsxs")
        var installed = 0

        for (spec in VC_ASSEMBLIES) {
            val grouped = collectNativeVcDlls(windowsDir, spec)
            for ((arch, dlls) in grouped) {
                if (installVcAssembly(winsxsDir, spec, arch, dlls)) {
                    installed++
                }
            }
        }
        return installed
    }

    internal fun targetArchesForWine(wineArch: String?): List<Pair<String, String>> =
        when (wineArch?.trim()?.lowercase(Locale.ROOT)) {
            "arm64ec" -> listOf(
                "amd64" to "aarch64-windows",
                "arm64" to "aarch64-windows",
                "x86" to "i386-windows",
            )
            "x86_64", "amd64" -> listOf(
                "amd64" to "x86_64-windows",
                "x86" to "i386-windows",
            )
            "aarch64", "arm64" -> listOf(
                "arm64" to "aarch64-windows",
                "x86" to "i386-windows",
            )
            else -> listOf("x86" to "i386-windows")
        }

    internal fun commonControlsManifestText(arch: String): String = buildString {
        append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n")
        append("<assembly xmlns=\"urn:schemas-microsoft-com:asm.v1\" manifestVersion=\"1.0\">\n")
        append("  <assemblyIdentity type=\"win32\" name=\"Microsoft.Windows.Common-Controls\" ")
        append("version=\"6.0.2600.2982\" processorArchitecture=\"$arch\" ")
        append("publicKeyToken=\"6595b64144ccf1df\"/>\n")
        append("  <file name=\"comctl32.dll\">\n")
        for (cls in COMCTL_WINDOW_CLASSES) {
            append("    <windowClass>$cls</windowClass>\n")
        }
        append("  </file>\n")
        append("</assembly>\n")
    }

    internal fun vcManifestText(name: String, version: String, arch: String, dllNames: List<String>): String =
        buildString {
            append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n")
            append("<assembly xmlns=\"urn:schemas-microsoft-com:asm.v1\" manifestVersion=\"1.0\">\n")
            append("    <noInheritable/>\n")
            append("    <assemblyIdentity type=\"win32\" name=\"$name\" version=\"$version\" ")
            append("processorArchitecture=\"$arch\" publicKeyToken=\"$VC_PUBLIC_KEY_TOKEN\"/>\n")
            for (dll in dllNames) {
                append("    <file name=\"$dll\"/>\n")
            }
            append("</assembly>\n")
        }

    private fun collectNativeVcDlls(windowsDir: File, spec: VcAssemblySpec): Map<String, List<NativeVcDll>> {
        val byArch = LinkedHashMap<String, MutableList<NativeVcDll>>()
        for (sysDir in SYSTEM_DIRS) {
            val dir = File(windowsDir, sysDir)
            if (!dir.isDirectory) continue
            for (dllName in spec.dlls) {
                val file = File(dir, dllName)
                if (!file.isFile) continue
                val info = readPeFileVersion(file) ?: continue
                if (info.majorVersion != spec.major) continue
                val arch = when (info.machine) {
                    MACHINE_I386 -> "x86"
                    MACHINE_AMD64 -> "amd64"
                    else -> continue
                }
                val bucket = byArch.getOrPut(arch) { ArrayList() }
                if (bucket.none { it.file.name.equals(dllName, ignoreCase = true) }) {
                    bucket.add(NativeVcDll(file, info.fileVersion))
                }
            }
        }
        return byArch
    }

    private fun installVcAssembly(
        winsxsDir: File,
        spec: VcAssemblySpec,
        arch: String,
        dlls: List<NativeVcDll>,
    ): Boolean {
        if (dlls.isEmpty()) return false
        val version = formatVersion(dlls.maxOf { it.version })
        val asmName = "${arch}_${spec.name.lowercase(Locale.ROOT)}_${VC_PUBLIC_KEY_TOKEN}_${version}_none_deadbeef"
        val asmDir = File(winsxsDir, asmName)
        var changed = false

        // Publish every DLL before touching the manifest so an incomplete assembly can never
        // break activation context resolution.
        for (dll in dlls) {
            val dst = File(asmDir, dll.file.name)
            if (dst.isFile && dst.length() == dll.file.length()) continue
            if (!atomicCopy(dll.file, dst)) {
                logWarn("Aborted VC WinSxS manifest for $asmName: failed copying ${dll.file.name}", null)
                return false
            }
            changed = true
        }

        for (dll in dlls) {
            if (!File(asmDir, dll.file.name).isFile) return false
        }

        val manifestFile = File(winsxsDir, "manifests/$asmName.manifest")
        val text = vcManifestText(spec.name, version, arch, dlls.map { it.file.name })
        if (!manifestFile.isFile || readTextOrNull(manifestFile) != text) {
            if (!atomicWriteText(manifestFile, text)) return false
            changed = true
        }
        return changed
    }

    /**
     * Bounds-checked PE parser extracting `COFF.Machine` and the `VS_FIXEDFILEINFO` 64-bit
     * file version from the `.rsrc` `RT_VERSION` (16) resource directory.
     */
    internal fun readPeFileVersion(file: File): PeVersionInfo? {
        if (!file.isFile) return null
        val fileLen = file.length()
        if (fileLen < 0x40L || fileLen > 64L * 1024L * 1024L) return null

        return try {
            RandomAccessFile(file, "r").use { raf ->
                if (readU16Le(raf, 0L) != 0x5A4D) return null // MZ
                val peOff = readU32Le(raf, 0x3CL)
                if (peOff <= 0L || peOff + 24L > fileLen) return null
                if (readU32Le(raf, peOff) != 0x00004550L) return null // PE\0\0

                val machine = readU16Le(raf, peOff + 4L)
                val sectionCount = readU16Le(raf, peOff + 6L)
                val optSize = readU16Le(raf, peOff + 20L)
                val optOff = peOff + 24L
                if (optOff + optSize > fileLen || optSize < 0x60) return null

                val magic = readU16Le(raf, optOff)
                val dataDirBase = when (magic) {
                    0x010B -> optOff + 0x60L // PE32
                    0x020B -> optOff + 0x70L // PE32+
                    else -> return null
                }
                val rsrcDirOff = dataDirBase + 2L * 8L // IMAGE_DIRECTORY_ENTRY_RESOURCE = 2
                if (rsrcDirOff + 8L > optOff + optSize) return null
                val rsrcRva = readU32Le(raf, rsrcDirOff)
                val rsrcSize = readU32Le(raf, rsrcDirOff + 4L)
                if (rsrcRva == 0L || rsrcSize == 0L) return null

                val sectionsOff = optOff + optSize
                var rsrcRawBase = -1L
                var rsrcVirtBase = -1L
                var rsrcRawSize = 0L
                for (i in 0 until sectionCount) {
                    val sec = sectionsOff + i.toLong() * 40L
                    if (sec + 40L > fileLen) break
                    val vsize = readU32Le(raf, sec + 8L)
                    val va = readU32Le(raf, sec + 12L)
                    val rawSize = readU32Le(raf, sec + 16L)
                    val rawPtr = readU32Le(raf, sec + 20L)
                    val span = maxOf(vsize, rawSize)
                    if (rsrcRva >= va && rsrcRva < va + span) {
                        rsrcVirtBase = va
                        rsrcRawBase = rawPtr + (rsrcRva - va)
                        rsrcRawSize = minOf(rsrcSize, rawSize)
                        break
                    }
                }
                if (rsrcRawBase < 0L || rsrcRawBase + 16L > fileLen) return null

                val versionData = findVersionResourceData(raf, fileLen, rsrcRawBase, rsrcVirtBase, rsrcRva)
                    ?: return null
                val (dataRawOff, dataSize) = versionData
                if (dataRawOff < 0L || dataSize < 52L || dataRawOff + dataSize > fileLen) return null

                val cappedSize = minOf(dataSize, 64L * 1024L).toInt()
                val buf = ByteArray(cappedSize)
                raf.seek(dataRawOff)
                raf.readFully(buf)

                val fixedOff = findFixedFileInfoOffset(buf)
                if (fixedOff < 0 || fixedOff + 16 > buf.size) return null
                val ms = readU32LeFromBytes(buf, fixedOff + 8)
                val ls = readU32LeFromBytes(buf, fixedOff + 12)
                PeVersionInfo(machine = machine, fileVersion = (ms shl 32) or (ls and 0xFFFFFFFFL))
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun findVersionResourceData(
        raf: RandomAccessFile,
        fileLen: Long,
        rsrcRawBase: Long,
        rsrcVirtBase: Long,
        rsrcRva: Long,
    ): Pair<Long, Long>? {
        val typeEntryOff = findResourceSubdir(raf, fileLen, rsrcRawBase, rsrcRawBase, wantedId = RT_VERSION)
            ?: return null
        val nameEntryOff = findResourceSubdir(raf, fileLen, rsrcRawBase, typeEntryOff, wantedId = null)
            ?: return null
        val langDataEntryOff = findResourceDataEntry(raf, fileLen, rsrcRawBase, nameEntryOff)
            ?: return null
        if (langDataEntryOff + 16L > fileLen) return null

        val dataRva = readU32Le(raf, langDataEntryOff)
        val dataSize = readU32Le(raf, langDataEntryOff + 4L)
        if (dataRva < rsrcVirtBase) return null
        val sectionRawStart = rsrcRawBase - (rsrcRva - rsrcVirtBase)
        val dataRawOff = sectionRawStart + (dataRva - rsrcVirtBase)
        return dataRawOff to dataSize
    }

    private fun findResourceSubdir(
        raf: RandomAccessFile,
        fileLen: Long,
        rsrcRawBase: Long,
        dirOff: Long,
        wantedId: Int?,
    ): Long? {
        if (dirOff < 0L || dirOff + 16L > fileLen) return null
        val namedCount = readU16Le(raf, dirOff + 12L)
        val idCount = readU16Le(raf, dirOff + 14L)
        val total = minOf(namedCount + idCount, 256)
        for (i in 0 until total) {
            val entry = dirOff + 16L + i.toLong() * 8L
            if (entry + 8L > fileLen) break
            val id = readU32Le(raf, entry)
            val offsetToData = readU32Le(raf, entry + 4L)
            val isDir = (offsetToData and 0x80000000L) != 0L
            if (!isDir) continue
            if (wantedId != null) {
                if ((id and 0x80000000L) != 0L || id.toInt() != wantedId) continue
            }
            return rsrcRawBase + (offsetToData and 0x7FFFFFFFL)
        }
        return null
    }

    private fun findResourceDataEntry(
        raf: RandomAccessFile,
        fileLen: Long,
        rsrcRawBase: Long,
        dirOff: Long,
    ): Long? {
        if (dirOff < 0L || dirOff + 16L > fileLen) return null
        val namedCount = readU16Le(raf, dirOff + 12L)
        val idCount = readU16Le(raf, dirOff + 14L)
        val total = minOf(namedCount + idCount, 256)
        for (i in 0 until total) {
            val entry = dirOff + 16L + i.toLong() * 8L
            if (entry + 8L > fileLen) break
            val offsetToData = readU32Le(raf, entry + 4L)
            val isDir = (offsetToData and 0x80000000L) != 0L
            if (!isDir) {
                return rsrcRawBase + (offsetToData and 0x7FFFFFFFL)
            }
        }
        return null
    }

    private fun findFixedFileInfoOffset(buf: ByteArray): Int {
        var i = 0
        while (i + 16 <= buf.size) {
            if (readU32LeFromBytes(buf, i) == VS_FFI_SIGNATURE) return i
            i += 4
        }
        return -1
    }

    private fun readU16Le(raf: RandomAccessFile, offset: Long): Int {
        raf.seek(offset)
        val b0 = raf.read()
        val b1 = raf.read()
        if (b0 < 0 || b1 < 0) throw IOException("Unexpected EOF")
        return b0 or (b1 shl 8)
    }

    private fun readU32Le(raf: RandomAccessFile, offset: Long): Long {
        raf.seek(offset)
        val b0 = raf.read().toLong()
        val b1 = raf.read().toLong()
        val b2 = raf.read().toLong()
        val b3 = raf.read().toLong()
        if (b0 < 0L || b1 < 0L || b2 < 0L || b3 < 0L) throw IOException("Unexpected EOF")
        return b0 or (b1 shl 8) or (b2 shl 16) or (b3 shl 24)
    }

    private fun readU32LeFromBytes(buf: ByteArray, offset: Int): Long {
        return (buf[offset].toLong() and 0xFFL) or
            ((buf[offset + 1].toLong() and 0xFFL) shl 8) or
            ((buf[offset + 2].toLong() and 0xFFL) shl 16) or
            ((buf[offset + 3].toLong() and 0xFFL) shl 24)
    }

    private fun formatVersion(version: Long): String {
        val v1 = (version ushr 48) and 0xFFFFL
        val v2 = (version ushr 32) and 0xFFFFL
        val v3 = (version ushr 16) and 0xFFFFL
        val v4 = version and 0xFFFFL
        return "$v1.$v2.$v3.$v4"
    }

    private fun buildSourceStamp(src: File): String {
        val path = runCatching { src.canonicalPath }.getOrDefault(src.absolutePath)
        return "$path|${src.length()}|${src.lastModified()}"
    }

    private fun readTrimmedOrNull(file: File): String? =
        readTextOrNull(file)?.trim()

    private fun readTextOrNull(file: File): String? =
        if (!file.isFile) null else runCatching { file.readText(StandardCharsets.UTF_8) }.getOrNull()

    private fun atomicCopy(src: File, dst: File): Boolean {
        val parent = dst.parentFile ?: return false
        if (!parent.isDirectory && !parent.mkdirs()) return false
        val tmp = File(parent, dst.name + TMP_SUFFIX)
        return try {
            Files.copy(src.toPath(), tmp.toPath(), StandardCopyOption.REPLACE_EXISTING)
            moveReplacing(tmp, dst)
        } catch (e: Exception) {
            logWarn("atomicCopy failed for ${dst.path}", e)
            tmp.delete()
            false
        }
    }

    private fun atomicWriteText(dst: File, content: String): Boolean {
        val parent = dst.parentFile ?: return false
        if (!parent.isDirectory && !parent.mkdirs()) return false
        val tmp = File(parent, dst.name + TMP_SUFFIX)
        return try {
            tmp.writeText(content, StandardCharsets.UTF_8)
            moveReplacing(tmp, dst)
        } catch (e: Exception) {
            logWarn("atomicWriteText failed for ${dst.path}", e)
            tmp.delete()
            false
        }
    }

    private fun moveReplacing(src: File, dst: File): Boolean {
        return try {
            Files.move(src.toPath(), dst.toPath(), StandardCopyOption.REPLACE_EXISTING)
            true
        } catch (_: Exception) {
            if (dst.exists()) dst.delete()
            val ok = src.renameTo(dst)
            if (!ok) src.delete()
            ok
        }
    }

    private fun logInfo(msg: String) {
        runCatching { Log.i(TAG, msg) }
    }

    private fun logWarn(msg: String, err: Throwable?) {
        runCatching {
            if (err != null) Log.w(TAG, msg, err) else Log.w(TAG, msg)
        }
    }
}
