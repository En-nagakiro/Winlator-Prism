package com.winlator.cmod.core

import android.content.Context
import android.util.Log
import com.winlator.cmod.container.Container
import com.winlator.cmod.xenvironment.ImageFs
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets
import java.util.concurrent.ConcurrentHashMap

/**
 * Runtime audio compatibility helpers for Proton/Wine on Android:
 *
 * 1. Patches two bugs in Wine's 32-bit `msacm32.dll` (`_acmFormatSuggest@20`) that break legacy
 *    32-bit ACM codecs such as `vorbis.acm` (2001, widely bundled with Japanese visual novels):
 *    a) When `ACM_FORMATSUGGESTF_WFORMATTAG` is set (e.g. target = PCM), Wine queries
 *       `acmFormatTagDetailsW(..., ACM_FORMATTAGDETAILSF_LARGESTSIZE)`. `vorbis.acm` ignores
 *       `dwFormatTag == 1` on `LARGESTSIZE`, overwrites it with `0x6750`, and returns
 *       `cbFormatSize = 0x8006` (32774 bytes), causing `acmFormatSuggest` to reject standard
 *       18-byte `WAVEFORMATEX` buffers with `MMSYSERR_INVALPARAM` (11). Switching that call to
 *       `ACM_FORMATTAGDETAILSF_FORMATTAG` (1) restores valid PCM format sizing.
 *    b) `_acmFormatSuggest@20` iterates all ACM drivers without filtering by
 *       `MSACM_FindFormatTagInCache(padid, pwfxSrc->wFormatTag, NULL)`. Because local drivers
 *       (`acmDriverAddA`) are inserted at the head of the driver list, `vorbis.acm` receives
 *       `ACMDM_FORMAT_SUGGEST` for unrelated formats like MS-ADPCM (`wFormatTag = 2`), where
 *       `vorbis.acm` has a 2001 bug (`jne` jumps past `mov ebx, 0x200` and returns `0` success
 *       after writing `wBitsPerSample = 4` into `pwfxDst`), starving `msacm.msadpcm` and causing
 *       `acmStreamOpen` to fail with `ACMERR_NOTPOSSIBLE` (512). Inserting a small `.text` cave
 *       calling `_MSACM_FindFormatTagInCache` matches Windows `msacm32.dll` and Wine's own
 *       `acmStreamOpen` behavior.
 *
 * 2. Patches Wine's `quartz.dll` (`direct_sound_SetFocusWindow`) to return `S_OK` (0) instead of
 *    `E_NOTIMPL` (0x80004001). Legacy DirectShow audio engines such as Koei's `S10Pwma.dll`
 *    (Romance of the Three Kingdoms X / PK) abort WMA BGM initialization if
 *    `IAMDirectSound::SetFocusWindow(hwnd, FALSE)` fails, leaving in-game BGM completely silent.
 *    Supports i386, x86_64, and ARM64/ARM64EC PE binaries via string-anchored dynamic patching.
 *
 * 3. Detects FFmpeg SONAME mismatches between Proton's `winedmo.so` (e.g. `libavcodec.so.62`)
 *    and the container imagefs `usr/lib` (e.g. `libavcodec.so.61`), preventing `WINE_USE_DMO=1`
 *    from breaking audio/video playback when `winedmo.so` cannot be loaded.
 */
object WineAudioCompatPatcher {
    private const val TAG = "WineAudioCompat"

    // Patch A: inside _acmFormatSuggest@20 (ACM_FORMATSUGGESTF_WFORMATTAG branch):
    //   0f b7 07             movzwl (%edi), %eax
    //   89 45 84             mov    %eax, -0x7c(%ebp)
    //   8d 85 7c ff ff ff    lea    -0x84(%ebp), %eax
    //   6a 02                push   $0x2  (LARGESTSIZE -> 0x01 FORMATTAG)
    //   50                   push   %eax
    //   56                   push   %esi
    //   e8                   call   _acmFormatTagDetailsW@12
    private val MSACM_SUGGEST_LARGESTSIZE_SIG = byteArrayOf(
        0x0f, 0xb7.toByte(), 0x07,
        0x89.toByte(), 0x45, 0x84.toByte(),
        0x8d.toByte(), 0x85.toByte(), 0x7c, 0xff.toByte(), 0xff.toByte(), 0xff.toByte(),
        0x6a, 0x02,
        0x50,
        0x56,
        0xe8.toByte(),
    )
    private const val PUSH_IMM_OFFSET = 13

    // Patch B: inside _acmFormatSuggest@20 driver-enumeration loop:
    //   b8 00 02 00 00       mov    $0x200, %eax        ; skip_target (off + 0)
    //   8b 76 18             mov    0x18(%esi), %esi
    //   85 f6                test   %esi, %esi
    //   0f 84 79 fe ff ff    je     ret_epilogue
    //   83 7e 28 00          cmpl   $0x0, 0x28(%esi)    ; hook_site (off + 16)
    //   78 ef                js     next_driver
    //   6a 00                push   $0x0                ; cont_target (off + 22)
    //   56                   push   %esi
    //   57                   push   %edi
    //   e8                   call   _acmDriverOpen@12
    private val MSACM_SUGGEST_LOOP_SIG = byteArrayOf(
        0xb8.toByte(), 0x00, 0x02, 0x00, 0x00,
        0x8b.toByte(), 0x76, 0x18,
        0x85.toByte(), 0xf6.toByte(),
        0x0f, 0x84.toByte(), 0x79, 0xfe.toByte(), 0xff.toByte(), 0xff.toByte(),
        0x83.toByte(), 0x7e, 0x28, 0x00,
        0x78, 0xef.toByte(),
        0x6a, 0x00,
        0x56,
        0x57,
        0xe8.toByte(),
    )
    private const val LOOP_HOOK_OFFSET = 16

    // Prologue of _MSACM_FindFormatTagInCache(padid, dwFormatTag, pIndex):
    //   66 90                xchg   %ax, %ax
    //   55                   push   %ebp
    //   89 e5                mov    %esp, %ebp
    //   57                   push   %edi
    //   56                   push   %esi
    //   8b 55 08             mov    0x8(%ebp), %edx
    //   8b 42 24             mov    0x24(%edx), %eax
    //   85 c0                test   %eax, %eax
    //   74 19                je     +0x19
    private val MSACM_FIND_TAG_SIG = byteArrayOf(
        0x66, 0x90.toByte(),
        0x55,
        0x89.toByte(), 0xe5.toByte(),
        0x57,
        0x56,
        0x8b.toByte(), 0x55, 0x08,
        0x8b.toByte(), 0x42, 0x24,
        0x85.toByte(), 0xc0.toByte(),
        0x74, 0x19,
    )

    private const val CAVE_REQUIRED_BYTES = 48

    private const val PE_MACHINE_I386 = 0x014c
    private const val PE_MACHINE_AMD64 = 0x8664
    private const val PE_MACHINE_ARM64 = 0xaa64
    private const val PE_SCN_MEM_EXECUTE = 0x20000000

    private val QUARTZ_SET_FOCUS_WINDOW_STR =
        "direct_sound_SetFocusWindow\u0000".toByteArray(StandardCharsets.US_ASCII)
    private val X86_MOV_EAX_E_NOTIMPL = byteArrayOf(0xb8.toByte(), 0x01, 0x40, 0x00, 0x80.toByte())
    private const val ARM64_MOV_W0_4001 = 0x52880020
    private const val ARM64_MOVK_W0_8000_LSL16 = 0x72b00000
    private const val ARM64_MOV_W0_WZR = 0x2a1f03e0
    private const val ARM64_NOP = 0xd503201f.toInt()
    private const val ARM64_RET = 0xd65f03c0.toInt()

    private val GSTREAMER_GET_STREAM_NAME_STR =
        "stream_config_GetStreamName\u0000".toByteArray(StandardCharsets.US_ASCII)
    private val I386_GSTREAMER_I386_E_NOTIMPL_RETURN = byteArrayOf(
        0xb8.toByte(), 0x01, 0x40, 0x00, 0x80.toByte(), 0xc2.toByte(), 0x0c, 0x00,
    )
    // stdcall HRESULT WINAPI stream_config_GetStreamName(iface, WCHAR *name, WORD *len):
    //   if (!len) return E_POINTER;
    //   *len = 1; if (name) name[0] = 0; return S_OK;
    private val WINE_GSTREAMER_I386_PATCH = byteArrayOf(
        0x8b.toByte(), 0x44, 0x24, 0x0c, // mov eax, [esp+0xc]
        0x85.toByte(), 0xc0.toByte(), // test eax, eax
        0x74, 0x17, // je fail
        0x66, 0xc7.toByte(), 0x00, 0x01, 0x00, // mov word ptr [eax], 1
        0x8b.toByte(), 0x4c, 0x24, 0x08, // mov ecx, [esp+8]
        0x85.toByte(), 0xc9.toByte(), // test ecx, ecx
        0x74, 0x05, // je done
        0x66, 0xc7.toByte(), 0x01, 0x00, 0x00, // mov word ptr [ecx], 0
        0x31, 0xc0.toByte(), // xor eax, eax
        0xc2.toByte(), 0x0c, 0x00, // ret 0xc
        0xb8.toByte(), 0x03, 0x40, 0x00, 0x80.toByte(), // mov eax, 0x80004003 (E_POINTER)
        0xc2.toByte(), 0x0c, 0x00, // ret 0xc
    )
    // ARM64/ARM64EC equivalent:
    //   cbz x2, fail; mov w3, #1; strh w3, [x2]; cbz x1, done; strh wzr, [x1];
    //   done: mov w0, wzr; ret; fail: mov w0, #0x4003; movk w0, #0x8000, lsl #16; ret
    private val WINE_GSTREAMER_ARM64_PATCH = littleEndianInts(
        0xb40000e2.toInt(), // cbz x2, fail
        0x52800023, // mov w3, #1
        0x79000043, // strh w3, [x2]
        0xb4000041.toInt(), // cbz x1, done
        0x7900003f, // strh wzr, [x1]
        0x2a1f03e0, // mov w0, wzr
        0xd65f03c0.toInt(), // ret
        0x52880060, // mov w0, #0x4003
        0x72b00000, // movk w0, #0x8000, lsl #16
        0xd65f03c0.toInt(), // ret
    )

    private const val WMREADER_CAVE_BYTES = 128
    private const val WMREADER_RUNTIME_CAVE_BYTES = 256
    private val WMREADER_FORMAT_SIG = hexBytes("83bc378800000002759e837dec008d4437108d8d")
    private val WMREADER_CLOSE_SIG = hexBytes("897df06a006a01ff7174ff15882e0510")
    private val WMREADER_READ_THREAD_SIG = hexBytes("8b44241c85c00f849b00000083ec14f20f1044243cf2")
    private val WMREADER_LOOKUP_PREFIX = byteArrayOf(
        0x0f, 0xb7.toByte(), 0x4c, 0x24, 0x54,
        0x66, 0x41,
        0x0f, 0xb7.toByte(), 0xc1.toByte(),
        0x0f, 0x84.toByte(),
    )
    private val WMREADER_EPILOGUE_SIG = byteArrayOf(
        0x8b.toByte(), 0x7c, 0x24, 0x54, 0x47, 0x31, 0xf6.toByte(), 0xb0.toByte(), 0x01,
        0x8b.toByte(), 0x55, 0x20, 0x85.toByte(), 0xd2.toByte(),
    )
    // Proton's 32-bit winegstreamer forces the gstgl upload/convert/deinterlace/download
    // pipeline for uncompressed video because 32-bit ORC conversion is slow. On ARM64EC
    // WoW64 the GStreamer libraries are 64-bit and ORC is fast, while the extra GL context
    // and per-frame GPU readback wreck 1080p WMV playback. These two call sites pass
    // enable_opengl to wg_parser_create from init_stream and the reinit_stream inlined into
    // reader_SetReadStreamSamples; force the enable_opengl argument to FALSE in both.
    private val GSTREAMER_I386_INIT_OPENGL_SIG =
        byteArrayOf(0x0f, 0xb6.toByte(), 0xc3.toByte(), 0x50, 0x6a, 0x00, 0xe8.toByte())
    private val GSTREAMER_I386_REINIT_OPENGL_SIG =
        byteArrayOf(0x0f, 0xb6.toByte(), 0x45, 0xf0.toByte(), 0x50, 0x53, 0xe8.toByte())

    private data class PeSection(
        val virtualSize: Int,
        val rva: Int,
        val rawSize: Int,
        val rawOff: Int,
        val characteristics: Int,
    )

    private val LIBAV_SONAME_REGEX = Regex("""lib(?:avcodec|avformat|avutil|swresample|swscale)\.so\.\d+""")

    private const val STAMP_FILE_REL_PATH = "usr/var/cache/prism-audio-patch-stamps-v1.txt"
    private val stampLock = Any()
    private val memoryStamps = ConcurrentHashMap<String, String>()
    @Volatile
    private var loadedStampPath: String? = null

    private fun resolveStampFile(imageFs: ImageFs): File =
        File(imageFs.rootDir, STAMP_FILE_REL_PATH)

    private fun loadStampFileIfNeeded(stampFile: File?) {
        if (stampFile == null) return
        val path = stampFile.absolutePath
        if (loadedStampPath == path) return
        synchronized(stampLock) {
            if (loadedStampPath == path) return
            memoryStamps.clear()
            if (stampFile.isFile) {
                runCatching {
                    stampFile.readLines(StandardCharsets.UTF_8).forEach { line ->
                        val sep = line.indexOf('=')
                        if (sep > 0) {
                            memoryStamps[line.substring(0, sep)] = line.substring(sep + 1)
                        }
                    }
                }
            }
            loadedStampPath = path
        }
    }

    private fun saveStampFile(stampFile: File?) {
        if (stampFile == null) return
        synchronized(stampLock) {
            runCatching {
                stampFile.parentFile?.mkdirs()
                val body = memoryStamps.entries.sortedBy { it.key }
                    .joinToString("\n") { "${it.key}=${it.value}" }
                FileUtils.writeString(stampFile, body)
            }
        }
    }

    @JvmStatic
    internal fun resetStampCacheForTesting() {
        synchronized(stampLock) {
            memoryStamps.clear()
            loadedStampPath = null
        }
    }

    /**
     * Runs [patchFn] on [file] only when its `length|lastModified` signature is not yet recorded
     * in [stampFile] under [kind]. Avoids re-reading multi-MB Wine DLLs on every launch while
     * automatically re-checking whenever a Wine build or container DLL is updated.
     */
    @JvmStatic
    fun patchFileWithStamp(
        file: File?,
        kind: String,
        stampFile: File?,
        patchFn: (File) -> Boolean,
    ): Boolean {
        if (file == null || !file.isFile || !file.canRead() || !file.canWrite()) return false
        loadStampFileIfNeeded(stampFile)
        val key = "$kind|${file.absolutePath}"
        val beforeSig = "${file.length()}|${file.lastModified()}"
        if (memoryStamps[key] == beforeSig) {
            return false
        }
        val patched = patchFn(file)
        val afterSig = "${file.length()}|${file.lastModified()}"
        memoryStamps[key] = afterSig
        saveStampFile(stampFile)
        return patched
    }

    @JvmStatic
    fun ensureMsacm32FormatSuggestCompatibility(context: Context?, container: Container?, activeWinePath: String?) {
        if (context == null) return
        try {
            val candidates = LinkedHashSet<File>()
            val imageFs = ImageFs.find(context)
            if (!activeWinePath.isNullOrBlank()) {
                candidates.add(File(activeWinePath, "lib/wine/i386-windows/msacm32.dll"))
            } else {
                val optDir = File(imageFs.rootDir, "opt")
                if (optDir.isDirectory) {
                    optDir.listFiles()?.forEach { wineDir ->
                        if (wineDir.isDirectory && (wineDir.name.startsWith("proton") || wineDir.name.startsWith("wine"))) {
                            candidates.add(File(wineDir, "lib/wine/i386-windows/msacm32.dll"))
                        }
                    }
                }
            }
            if (container?.rootDir != null) {
                candidates.add(File(container.rootDir, ".wine/drive_c/windows/syswow64/msacm32.dll"))
            }
            candidates.add(File(imageFs.rootDir, "${ImageFs.WINEPREFIX}/drive_c/windows/syswow64/msacm32.dll"))

            val stampFile = resolveStampFile(imageFs)
            for (dll in candidates) {
                if (patchFileWithStamp(dll, "msacm32_v1", stampFile, ::patchMsacm32File)) {
                    Log.i(TAG, "Applied msacm32 acmFormatSuggest compatibility patches: ${dll.absolutePath}")
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "msacm32 compatibility check skipped due to error", e)
        }
    }

    /**
     * Applies both `acmFormatSuggest` compatibility patches to Wine's 32-bit `msacm32.dll`
     * independently and idempotently.
     *
     * @return true if the file was modified; false if already patched, non-matching, or inaccessible.
     */
    @JvmStatic
    fun patchMsacm32File(file: File?): Boolean {
        if (file == null || !file.isFile || !file.canRead() || !file.canWrite()) return false
        val len = file.length()
        if (len < 4096L || len > 4L * 1024L * 1024L) return false

        val bytes = file.readBytes()
        if (bytes.size < 0x100 || bytes[0] != 'M'.code.toByte() || bytes[1] != 'Z'.code.toByte()) return false

        var modified = false

        // Patch A: LARGESTSIZE (2) -> FORMATTAG (1) when ACM_FORMATSUGGESTF_WFORMATTAG is set.
        val matchA = findUnique(bytes, MSACM_SUGGEST_LARGESTSIZE_SIG)
        if (matchA >= 0) {
            bytes[matchA + PUSH_IMM_OFFSET] = 0x01
            modified = true
        }

        // Patch B: Filter drivers by MSACM_FindFormatTagInCache(padid, pwfxSrc->wFormatTag, NULL).
        val matchLoop = findUnique(bytes, MSACM_SUGGEST_LOOP_SIG)
        val matchFind = findUnique(bytes, MSACM_FIND_TAG_SIG)
        if (matchLoop >= 0 && matchFind >= 0) {
            if (applyFormatTagCacheFilterCave(bytes, matchLoop, matchFind)) {
                modified = true
            }
        }

        if (!modified) return false

        RandomAccessFile(file, "rw").use { raf ->
            raf.seek(0L)
            raf.write(bytes)
        }
        return true
    }

    private fun applyFormatTagCacheFilterCave(bytes: ByteArray, matchLoop: Int, matchFind: Int): Boolean {
        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val eLfanew = bb.getInt(0x3c)
        if (eLfanew < 0x40 || eLfanew + 24 >= bytes.size) return false
        if (bytes[eLfanew] != 'P'.code.toByte() || bytes[eLfanew + 1] != 'E'.code.toByte()) return false

        val numSections = bb.getShort(eLfanew + 6).toInt() and 0xffff
        val optHdrSize = bb.getShort(eLfanew + 20).toInt() and 0xffff
        val firstSecOff = eLfanew + 24 + optHdrSize
        if (firstSecOff + numSections * 40 > bytes.size) return false

        // Locate executable `.text` section covering matchLoop & matchFind.
        var textSecOff = -1
        var textVSize = 0
        var textRva = 0
        var textRawSize = 0
        var textRawOff = 0
        for (i in 0 until numSections) {
            val sh = firstSecOff + i * 40
            val vsz = bb.getInt(sh + 8)
            val rva = bb.getInt(sh + 12)
            val rsz = bb.getInt(sh + 16)
            val roff = bb.getInt(sh + 20)
            val chars = bb.getInt(sh + 36)
            val isExec = (chars and 0x20000000) != 0
            if (isExec && matchLoop >= roff && matchLoop < roff + rsz && matchFind >= roff && matchFind < roff + rsz) {
                textSecOff = sh
                textVSize = vsz
                textRva = rva
                textRawSize = rsz
                textRawOff = roff
                break
            }
        }
        if (textSecOff < 0) return false

        // Find an aligned >= CAVE_REQUIRED_BYTES run of 0xCC or 0x00 padding after textVSize inside textRawSize.
        val padStart = ((textRawOff + textVSize + 15) and 15.inv())
        val padEnd = minOf(textRawOff + textRawSize, bytes.size)
        if (padStart + CAVE_REQUIRED_BYTES > padEnd) return false

        var caveOff = -1
        var pos = padStart
        while (pos + CAVE_REQUIRED_BYTES <= padEnd) {
            var ok = true
            for (k in 0 until CAVE_REQUIRED_BYTES) {
                val b = bytes[pos + k]
                if (b != 0xcc.toByte() && b != 0x00.toByte()) {
                    ok = false
                    break
                }
            }
            if (ok) {
                caveOff = pos
                break
            }
            pos += 16
        }
        if (caveOff < 0) return false

        // All offsets are within the same `.text` section, so file delta == RVA delta!
        val hookOff = matchLoop + LOOP_HOOK_OFFSET
        val skipTarget = matchLoop
        val contTarget = hookOff + 6

        val cave = ByteBuffer.allocate(CAVE_REQUIRED_BYTES).order(ByteOrder.LITTLE_ENDIAN)
        // cmpl $0x0, 0x28(%esi)
        cave.put(byteArrayOf(0x83.toByte(), 0x7e, 0x28, 0x00))
        // js skipTarget
        cave.put(byteArrayOf(0x0f, 0x88.toByte()))
        cave.putInt(skipTarget - (caveOff + cave.position() + 4))
        // mov 0x0c(%ebp), %eax  (pwfxSrc)
        cave.put(byteArrayOf(0x8b.toByte(), 0x45, 0x0c))
        // movzwl (%eax), %eax   (pwfxSrc->wFormatTag)
        cave.put(byteArrayOf(0x0f, 0xb7.toByte(), 0x00))
        // push $0x0; push %eax; push %esi
        cave.put(byteArrayOf(0x6a, 0x00, 0x50, 0x56))
        // call _MSACM_FindFormatTagInCache
        cave.put(0xe8.toByte())
        cave.putInt(matchFind - (caveOff + cave.position() + 4))
        // add $0x0c, %esp; test %eax, %eax
        cave.put(byteArrayOf(0x83.toByte(), 0xc4.toByte(), 0x0c, 0x85.toByte(), 0xc0.toByte()))
        // je skipTarget
        cave.put(byteArrayOf(0x0f, 0x84.toByte()))
        cave.putInt(skipTarget - (caveOff + cave.position() + 4))
        // jmp contTarget
        cave.put(0xe9.toByte())
        cave.putInt(contTarget - (caveOff + cave.position() + 4))

        val caveLen = cave.position()
        System.arraycopy(cave.array(), 0, bytes, caveOff, caveLen)

        // Hook site: jmp caveOff; nop
        bytes[hookOff] = 0xe9.toByte()
        bb.putInt(hookOff + 1, caveOff - (hookOff + 5))
        bytes[hookOff + 5] = 0x90.toByte()

        // Ensure .text VirtualSize covers the cave bytes.
        val neededVSize = (caveOff - textRawOff) + caveLen
        if (textVSize < neededVSize) {
            bb.putInt(textSecOff + 8, neededVSize)
        }
        return true
    }

    @JvmStatic
    fun ensureQuartzDirectSoundFocusCompatibility(context: Context?, container: Container?, activeWinePath: String?) {
        if (context == null) return
        try {
            val candidates = LinkedHashSet<File>()
            fun addWineQuartzCandidates(wineRoot: File) {
                candidates.add(File(wineRoot, "lib/wine/i386-windows/quartz.dll"))
                candidates.add(File(wineRoot, "lib/wine/x86_64-windows/quartz.dll"))
                candidates.add(File(wineRoot, "lib/wine/aarch64-windows/quartz.dll"))
            }

            val imageFs = ImageFs.find(context)
            if (!activeWinePath.isNullOrBlank()) {
                addWineQuartzCandidates(File(activeWinePath))
            } else {
                val optDir = File(imageFs.rootDir, "opt")
                if (optDir.isDirectory) {
                    optDir.listFiles()?.forEach { wineDir ->
                        if (wineDir.isDirectory && (wineDir.name.startsWith("proton") || wineDir.name.startsWith("wine"))) {
                            addWineQuartzCandidates(wineDir)
                        }
                    }
                }
                val installedWineDir = imageFs.installedWineDir
                if (installedWineDir.isDirectory) {
                    installedWineDir.listFiles()?.forEach { wineDir ->
                        if (wineDir.isDirectory) {
                            addWineQuartzCandidates(wineDir)
                        }
                    }
                }
            }
            if (container?.rootDir != null) {
                candidates.add(File(container.rootDir, ".wine/drive_c/windows/syswow64/quartz.dll"))
                candidates.add(File(container.rootDir, ".wine/drive_c/windows/system32/quartz.dll"))
            }
            candidates.add(File(imageFs.rootDir, "${ImageFs.WINEPREFIX}/drive_c/windows/syswow64/quartz.dll"))
            candidates.add(File(imageFs.rootDir, "${ImageFs.WINEPREFIX}/drive_c/windows/system32/quartz.dll"))

            val stampFile = resolveStampFile(imageFs)
            for (dll in candidates) {
                if (patchFileWithStamp(dll, "quartz_v1", stampFile, ::patchQuartzFile)) {
                    Log.i(TAG, "Applied quartz direct_sound_SetFocusWindow compatibility patch: ${dll.absolutePath}")
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "quartz compatibility check skipped due to error", e)
        }
    }

    /**
     * Patches Wine's `quartz.dll` so `direct_sound_SetFocusWindow` returns `S_OK` (0) instead of
     * `E_NOTIMPL` (0x80004001). Locates every reference to the Wine debug string
     * `"direct_sound_SetFocusWindow\0"` inside executable sections so it works across i386,
     * x86_64, ARM64, and ARM64EC builds without hardcoded offsets, and leaves native Windows
     * `quartz.dll` untouched. Idempotent.
     *
     * @return true if the file was modified; false if already patched, non-matching, or inaccessible.
     */
    @JvmStatic
    fun patchQuartzFile(file: File?): Boolean {
        if (file == null || !file.isFile || !file.canRead() || !file.canWrite()) return false
        val len = file.length()
        if (len < 4096L || len > 16L * 1024L * 1024L) return false

        val bytes = file.readBytes()
        if (bytes.size < 0x100 || bytes[0] != 'M'.code.toByte() || bytes[1] != 'Z'.code.toByte()) return false

        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val eLfanew = bb.getInt(0x3c)
        if (eLfanew < 0x40 || eLfanew + 24 >= bytes.size) return false
        if (bytes[eLfanew] != 'P'.code.toByte() || bytes[eLfanew + 1] != 'E'.code.toByte() ||
            bytes[eLfanew + 2] != 0.toByte() || bytes[eLfanew + 3] != 0.toByte()
        ) {
            return false
        }

        val machine = bb.getShort(eLfanew + 4).toInt() and 0xffff
        if (machine != PE_MACHINE_I386 && machine != PE_MACHINE_AMD64 && machine != PE_MACHINE_ARM64) {
            return false
        }
        val numSections = bb.getShort(eLfanew + 6).toInt() and 0xffff
        val optHdrSize = bb.getShort(eLfanew + 20).toInt() and 0xffff
        val optOff = eLfanew + 24
        if (optHdrSize < 32 || optOff + optHdrSize + numSections * 40 > bytes.size) return false

        val optMagic = bb.getShort(optOff).toInt() and 0xffff
        val imageBase: Long = when (optMagic) {
            0x10b -> bb.getInt(optOff + 28).toLong() and 0xffffffffL
            0x20b -> bb.getLong(optOff + 24)
            else -> return false
        }

        val sections = ArrayList<PeSection>(numSections)
        val firstSecOff = optOff + optHdrSize
        for (i in 0 until numSections) {
            val sh = firstSecOff + i * 40
            val vsz = bb.getInt(sh + 8)
            val rva = bb.getInt(sh + 12)
            val rsz = bb.getInt(sh + 16)
            val roff = bb.getInt(sh + 20)
            val chars = bb.getInt(sh + 36)
            sections.add(PeSection(vsz, rva, rsz, roff, chars))
        }

        // Find all mapped occurrences of "direct_sound_SetFocusWindow\0" (ARM64EC DLLs contain two).
        val strRvas = LinkedHashSet<Int>()
        var searchFrom = 0
        while (true) {
            val pos = indexOf(bytes, QUARTZ_SET_FOCUS_WINDOW_STR, searchFrom)
            if (pos < 0) break
            val sec = sections.firstOrNull { pos >= it.rawOff && pos < it.rawOff + it.rawSize }
            if (sec != null) {
                strRvas.add(sec.rva + (pos - sec.rawOff))
            }
            searchFrom = pos + 1
        }
        if (strRvas.isEmpty()) return false

        var modified = false
        for (sec in sections) {
            if ((sec.characteristics and PE_SCN_MEM_EXECUTE) == 0) continue
            val secStart = sec.rawOff
            val secEnd = minOf(sec.rawOff + sec.rawSize, bytes.size)
            if (secStart < 0 || secStart >= secEnd) continue

            for (strRva in strRvas) {
                when (machine) {
                    PE_MACHINE_I386 -> {
                        if (patchQuartzI386(bytes, bb, secStart, secEnd, imageBase + (strRva.toLong() and 0xffffffffL))) {
                            modified = true
                        }
                    }
                    PE_MACHINE_AMD64 -> {
                        if (patchQuartzAmd64(bytes, bb, sec, secStart, secEnd, strRva)) {
                            modified = true
                        }
                    }
                    PE_MACHINE_ARM64 -> {
                        if (patchQuartzArm64(bb, sec, secStart, secEnd, strRva)) {
                            modified = true
                        }
                    }
                }
            }
        }

        if (!modified) return false

        RandomAccessFile(file, "rw").use { raf ->
            raf.seek(0L)
            raf.write(bytes)
        }
        return true
    }

    private fun patchQuartzI386(
        bytes: ByteArray,
        bb: ByteBuffer,
        secStart: Int,
        secEnd: Int,
        strVa: Long,
    ): Boolean {
        val vaBytes = ByteArray(4)
        ByteBuffer.wrap(vaBytes).order(ByteOrder.LITTLE_ENDIAN).putInt(strVa.toInt())
        var modified = false
        var pos = secStart
        while (pos <= secEnd - 4) {
            val hit = indexOf(bytes, vaBytes, pos)
            if (hit < 0 || hit > secEnd - 4) break
            val scanLimit = minOf(hit + 4 + 64, secEnd - 5)
            var p = hit + 4
            while (p <= scanLimit) {
                if (isInt3PaddingRun(bytes, p, secEnd)) break
                if (matchesBytesAt(bytes, p, X86_MOV_EAX_E_NOTIMPL) &&
                    hasX86RetNearby(bytes, p + 5, minOf(p + 21, secEnd), allowStdcall12 = true)
                ) {
                    bb.putInt(p + 1, 0)
                    modified = true
                    break
                }
                p++
            }
            pos = hit + 4
        }
        return modified
    }

    private fun patchQuartzAmd64(
        bytes: ByteArray,
        bb: ByteBuffer,
        sec: PeSection,
        secStart: Int,
        secEnd: Int,
        strRva: Int,
    ): Boolean {
        var modified = false
        var off = secStart
        while (off <= secEnd - 7) {
            val b0 = bytes[off].toInt() and 0xff
            if ((b0 == 0x48 || b0 == 0x4c) &&
                bytes[off + 1] == 0x8d.toByte() &&
                (bytes[off + 2].toInt() and 0xc7) == 0x05
            ) {
                val disp = bb.getInt(off + 3)
                val nextRva = sec.rva + (off - sec.rawOff) + 7
                if (nextRva + disp == strRva) {
                    val scanLimit = minOf(off + 7 + 80, secEnd - 5)
                    var p = off + 7
                    while (p <= scanLimit) {
                        if (isInt3PaddingRun(bytes, p, secEnd)) break
                        if (matchesBytesAt(bytes, p, X86_MOV_EAX_E_NOTIMPL) &&
                            hasX86RetNearby(bytes, p + 5, minOf(p + 21, secEnd), allowStdcall12 = false)
                        ) {
                            bb.putInt(p + 1, 0)
                            modified = true
                            break
                        }
                        p++
                    }
                }
            }
            off++
        }
        return modified
    }

    private fun patchQuartzArm64(
        bb: ByteBuffer,
        sec: PeSection,
        secStart: Int,
        secEnd: Int,
        strRva: Int,
    ): Boolean {
        val targetPage = (strRva.toLong() and 0xffffffffL) and 0xfffL.inv()
        val targetLo = strRva and 0xfff
        var modified = false
        var off = (secStart + 3) and 3.inv()
        while (off <= secEnd - 8) {
            val insn = bb.getInt(off)
            if ((insn and 0x9f000000.toInt()) == 0x90000000.toInt()) {
                val rd = insn and 0x1f
                val immlo = (insn ushr 29) and 0x3
                val immhi = (insn ushr 5) and 0x7ffff
                val imm21 = (immhi shl 2) or immlo
                val signedImm = if ((imm21 and (1 shl 20)) != 0) imm21 - (1 shl 21) else imm21
                val pcRva = (sec.rva + (off - sec.rawOff)).toLong() and 0xffffffffL
                val page = (pcRva and 0xfffL.inv()) + (signedImm.toLong() shl 12)
                if (page == targetPage) {
                    var matchedAddOff = -1
                    for (k in 1..4) {
                        val addOff = off + k * 4
                        if (addOff > secEnd - 4) break
                        val insn2 = bb.getInt(addOff)
                        if ((insn2 and 0xffc00000.toInt()) == 0x91000000.toInt()) {
                            val rn = (insn2 ushr 5) and 0x1f
                            val imm12 = (insn2 ushr 10) and 0xfff
                            if (rn == rd && imm12 == targetLo) {
                                matchedAddOff = addOff
                                break
                            }
                        }
                    }
                    if (matchedAddOff >= 0) {
                        val scanLimit = minOf(matchedAddOff + 80, secEnd - 8)
                        var p = matchedAddOff + 4
                        while (p <= scanLimit) {
                            val cur = bb.getInt(p)
                            if (cur == ARM64_RET) break
                            if (cur == ARM64_MOV_W0_4001 && bb.getInt(p + 4) == ARM64_MOVK_W0_8000_LSL16) {
                                var hasRet = false
                                var r = p + 8
                                val retLimit = minOf(p + 24, secEnd - 4)
                                while (r <= retLimit) {
                                    if (bb.getInt(r) == ARM64_RET) {
                                        hasRet = true
                                        break
                                    }
                                    r += 4
                                }
                                if (hasRet) {
                                    bb.putInt(p, ARM64_MOV_W0_WZR)
                                    bb.putInt(p + 4, ARM64_NOP)
                                    modified = true
                                    break
                                }
                            }
                            p += 4
                        }
                    }
                }
            }
            off += 4
        }
        return modified
    }

    @JvmStatic
    fun ensureWineGstreamerStreamNameCompatibility(context: Context?, container: Container?, activeWinePath: String?) {
        if (context == null) return
        try {
            val candidates = LinkedHashSet<File>()
            fun addWineGstreamerCandidates(wineRoot: File) {
                candidates.add(File(wineRoot, "lib/wine/i386-windows/winegstreamer.dll"))
                candidates.add(File(wineRoot, "lib/wine/aarch64-windows/winegstreamer.dll"))
                candidates.add(File(wineRoot, "lib/wine/x86_64-windows/winegstreamer.dll"))
            }

            val imageFs = ImageFs.find(context)
            if (!activeWinePath.isNullOrBlank()) {
                addWineGstreamerCandidates(File(activeWinePath))
            } else {
                val optDir = File(imageFs.rootDir, "opt")
                if (optDir.isDirectory) {
                    optDir.listFiles()?.forEach { wineDir ->
                        if (wineDir.isDirectory && (wineDir.name.startsWith("proton") || wineDir.name.startsWith("wine"))) {
                            addWineGstreamerCandidates(wineDir)
                        }
                    }
                }
                val installedWineDir = imageFs.installedWineDir
                if (installedWineDir.isDirectory) {
                    installedWineDir.listFiles()?.forEach { wineDir ->
                        if (wineDir.isDirectory) addWineGstreamerCandidates(wineDir)
                    }
                }
            }
            if (container?.rootDir != null) {
                candidates.add(File(container.rootDir, ".wine/drive_c/windows/syswow64/winegstreamer.dll"))
                candidates.add(File(container.rootDir, ".wine/drive_c/windows/system32/winegstreamer.dll"))
            }
            candidates.add(File(imageFs.rootDir, "${ImageFs.WINEPREFIX}/drive_c/windows/syswow64/winegstreamer.dll"))
            candidates.add(File(imageFs.rootDir, "${ImageFs.WINEPREFIX}/drive_c/windows/system32/winegstreamer.dll"))

            val stampFile = resolveStampFile(imageFs)
            for (dll in candidates) {
                if (patchFileWithStamp(dll, "winegstreamer_streamname_v2", stampFile, ::patchWineGstreamerFile)) {
                    Log.i(TAG, "Applied winegstreamer GetStreamName compatibility patch: ${dll.absolutePath}")
                }
                if (patchFileWithStamp(dll, "winegstreamer_wmreader_stream_v1", stampFile, ::patchWineGstreamerWmReaderFile)) {
                    Log.i(TAG, "Applied winegstreamer WMReader compressed stream mapping patch: ${dll.absolutePath}")
                }
                if (patchFileWithStamp(dll, "winegstreamer_wmreader_runtime_v1", stampFile, ::patchWineGstreamerWmReaderRuntimeFile)) {
                    Log.i(TAG, "Applied winegstreamer WMReader format/shutdown patch: ${dll.absolutePath}")
                }
                if (patchFileWithStamp(dll, "winegstreamer_disable_gl_v1", stampFile, ::patchWineGstreamerDisableOpenGlFile)) {
                    Log.i(TAG, "Applied winegstreamer CPU video output patch: ${dll.absolutePath}")
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "winegstreamer compatibility check skipped due to error", e)
        }
    }

    /**
     * Replaces Wine's stub `IWMStreamConfig::GetStreamName` in `winegstreamer.dll` with a minimal
     * implementation returning `S_OK` and an empty stream name (`*len = 1`), or `E_POINTER` when
     * `len` is null. Windows Media components expect this query to succeed; Wine's `E_NOTIMPL`
     * stub causes games to leave the length buffer untouched and crash with invalid-parameter
     * `0xc0000417` during WMV/ASF setup. Supports i386 and ARM64/ARM64EC Wine builds via
     * string-anchored dynamic patching and leaves native Windows DLLs untouched. Idempotent.
     */
    @JvmStatic
    fun patchWineGstreamerFile(file: File?): Boolean {
        if (file == null || !file.isFile || !file.canRead() || !file.canWrite()) return false
        val len = file.length()
        if (len < 4096L || len > 16L * 1024L * 1024L) return false

        val bytes = file.readBytes()
        if (bytes.size < 0x100 || bytes[0] != 'M'.code.toByte() || bytes[1] != 'Z'.code.toByte()) return false

        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val eLfanew = bb.getInt(0x3c)
        if (eLfanew < 0x40 || eLfanew + 24 >= bytes.size) return false
        if (bytes[eLfanew] != 'P'.code.toByte() || bytes[eLfanew + 1] != 'E'.code.toByte() ||
            bytes[eLfanew + 2] != 0.toByte() || bytes[eLfanew + 3] != 0.toByte()
        ) {
            return false
        }

        val machine = bb.getShort(eLfanew + 4).toInt() and 0xffff
        val isI386 = machine == PE_MACHINE_I386
        val isArm64 = machine == PE_MACHINE_ARM64 || machine == 0xa641 || machine == 0xa64e
        if (!isI386 && !isArm64) return false

        val numSections = bb.getShort(eLfanew + 6).toInt() and 0xffff
        val optHdrSize = bb.getShort(eLfanew + 20).toInt() and 0xffff
        val optOff = eLfanew + 24
        if (optHdrSize < 32 || optOff + optHdrSize + numSections * 40 > bytes.size) return false

        val optMagic = bb.getShort(optOff).toInt() and 0xffff
        val imageBase: Long = when (optMagic) {
            0x10b -> bb.getInt(optOff + 28).toLong() and 0xffffffffL
            0x20b -> bb.getLong(optOff + 24)
            else -> return false
        }

        val sections = ArrayList<PeSection>(numSections)
        val firstSecOff = optOff + optHdrSize
        for (i in 0 until numSections) {
            val sh = firstSecOff + i * 40
            sections.add(
                PeSection(
                    bb.getInt(sh + 8),
                    bb.getInt(sh + 12),
                    bb.getInt(sh + 16),
                    bb.getInt(sh + 20),
                    bb.getInt(sh + 36),
                )
            )
        }

        val strRvas = LinkedHashSet<Int>()
        var searchFrom = 0
        while (true) {
            val pos = indexOf(bytes, GSTREAMER_GET_STREAM_NAME_STR, searchFrom)
            if (pos < 0) break
            val sec = sections.firstOrNull { pos >= it.rawOff && pos < it.rawOff + it.rawSize }
            if (sec != null) strRvas.add(sec.rva + (pos - sec.rawOff))
            searchFrom = pos + 1
        }
        if (strRvas.isEmpty()) return false

        var modified = false
        if (isI386) {
            for (strRva in strRvas) {
                val strVa = imageBase + (strRva.toLong() and 0xffffffffL)
                if (strVa > 0xffffffffL) continue
                val vaBytes = ByteArray(4)
                ByteBuffer.wrap(vaBytes).order(ByteOrder.LITTLE_ENDIAN).putInt(strVa.toInt())
                for (sec in sections) {
                    if ((sec.characteristics and PE_SCN_MEM_EXECUTE) == 0) continue
                    val secStart = sec.rawOff
                    val secEnd = minOf(sec.rawOff + sec.rawSize, bytes.size)
                    if (secStart < 0 || secStart >= secEnd) continue
                    var pos = secStart
                    while (pos <= secEnd - 4) {
                        val hit = indexOf(bytes, vaBytes, pos)
                        if (hit < 0 || hit > secEnd - 4) break
                        val scanFrom = maxOf(secStart, hit - 0x80)
                        var p = hit - 1
                        var patchAt = -1
                        while (p >= scanFrom) {
                            if (p + WINE_GSTREAMER_I386_PATCH.size <= secEnd &&
                                matchesBytesAt(bytes, p, WINE_GSTREAMER_I386_PATCH)
                            ) {
                                patchAt = p
                                break
                            }
                            if (isI386GstreamerStubEntry(bytes, p, secEnd)) {
                                System.arraycopy(
                                    WINE_GSTREAMER_I386_PATCH, 0, bytes, p, WINE_GSTREAMER_I386_PATCH.size
                                )
                                patchAt = p
                                modified = true
                                break
                            }
                            p--
                        }
                        if (patchAt >= 0) {
                            val patchRva = sec.rva + (patchAt - sec.rawOff)
                            // The original stub contains an absolute-address immediate inside the patched
                            // range. Leftover PE base relocations would add the load delta onto our code
                            // bytes at DLL load time, corrupting the first instructions (observed as an
                            // illegal instruction at +0x2cc51 in i386 winegstreamer). Drop those now-unused
                            // relocation entries so patched code survives relocation.
                            if (neutralizeBaseRelocationsInRange(
                                    bytes, bb, sections, optOff, optMagic,
                                    patchRva, patchRva + WINE_GSTREAMER_I386_PATCH.size
                                )
                            ) {
                                modified = true
                            }
                        }
                        pos = hit + 4
                    }
                }
            }
        } else {
            for (strRva in strRvas) {
                for (sec in sections) {
                    if ((sec.characteristics and PE_SCN_MEM_EXECUTE) == 0) continue
                    val secStart = maxOf(0, sec.rawOff)
                    val secEnd = minOf(sec.rawOff + sec.rawSize, bytes.size)
                    if (secStart >= secEnd) continue
                    val targetPage = strRva and 0xfff.inv()
                    var i = 0
                    while (i <= secEnd - secStart - 4) {
                        val insn = bb.getInt(secStart + i)
                        if ((insn and 0x9f000000.toInt()) == 0x90000000.toInt()) {
                            val rd = insn and 0x1f
                            val immlo = (insn ushr 29) and 0x3
                            val immhi = (insn ushr 5) and 0x7ffff
                            var imm21 = (immhi shl 2) or immlo
                            if ((imm21 and (1 shl 20)) != 0) imm21 -= (1 shl 21)
                            val pcRva = sec.rva.toLong() + i.toLong()
                            val page = ((pcRva and 0xfffL.inv()) + (imm21.toLong() shl 12)).toInt()
                            if (page == targetPage) {
                                var k = 1
                                while (k <= 12) {
                                    val j = i + k * 4
                                    if (j > secEnd - secStart - 4) break
                                    val insn2 = bb.getInt(secStart + j)
                                    if ((insn2 and 0xff800000.toInt()) == 0x91000000.toInt()) {
                                        val rn = (insn2 ushr 5) and 0x1f
                                        val imm12 = (insn2 ushr 10) and 0xfff
                                        val shift = (insn2 ushr 22) and 0x3
                                        val addr = page + (imm12 shl (if (shift == 1) 12 else 0))
                                        if (rn == rd && addr == strRva) {
                                            val scanMin = maxOf(0, j - 0x80)
                                            var p = j - 4
                                            while (p >= scanMin) {
                                                if (p + WINE_GSTREAMER_ARM64_PATCH.size <= secEnd - secStart &&
                                                    matchesBytesAt(bytes, secStart + p, WINE_GSTREAMER_ARM64_PATCH)
                                                ) {
                                                    break
                                                }
                                                if (isArm64GstreamerStubEntry(bb, secStart, p, secEnd, j)) {
                                                    System.arraycopy(
                                                        WINE_GSTREAMER_ARM64_PATCH,
                                                        0,
                                                        bytes,
                                                        secStart + p,
                                                        WINE_GSTREAMER_ARM64_PATCH.size,
                                                    )
                                                    modified = true
                                                    break
                                                }
                                                p -= 4
                                            }
                                            break
                                        }
                                    }
                                    k++
                                }
                            }
                        }
                        i += 4
                    }
                }
            }
        }

        if (!modified) return false
        RandomAccessFile(file, "rw").use { raf ->
            raf.seek(0L)
            raf.write(bytes)
        }
        return true
    }

    /**
     * Proton's WMReader `reinit_stream()` reverses the parser stream binding when switching
     * decoded/compressed output (`wg_parser_get_stream(count - i - 1)`), so parser stream
     * numbers no longer match reader stream indexes. `reader_GetNextSample()` still looks up
     * the reader stream via `wg_buffer.stream + 1`; for compressed WMV with audio+video streams
     * this hands a video buffer to the audio stream object and trips the map-size assertion in
     * `wg_parser_stream_copy_buffer` (`offset + size <= stream->map_info.size`).
     *
     * This patches the i386 `winegstreamer.dll` inlined `wm_reader_read_stream_sample` lookup
     * (use the requested stream pointer when present, preserve legacy path for stream 0) and the
     * returned stream number (use the reader stream `index + 1`). Idempotent.
     */
    @JvmStatic
    fun patchWineGstreamerWmReaderFile(file: File?): Boolean {
        if (file == null || !file.isFile || !file.canRead() || !file.canWrite()) return false
        val len = file.length()
        if (len < 4096L || len > 16L * 1024L * 1024L) return false

        val bytes = file.readBytes()
        if (bytes.size < 0x100 || bytes[0] != 'M'.code.toByte() || bytes[1] != 'Z'.code.toByte()) return false
        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val eLfanew = bb.getInt(0x3c)
        if (eLfanew < 0x40 || eLfanew + 24 >= bytes.size) return false
        if (bytes[eLfanew] != 'P'.code.toByte() || bytes[eLfanew + 1] != 'E'.code.toByte() ||
            bytes[eLfanew + 2] != 0.toByte() || bytes[eLfanew + 3] != 0.toByte()
        ) return false
        if ((bb.getShort(eLfanew + 4).toInt() and 0xffff) != PE_MACHINE_I386) return false

        val numSections = bb.getShort(eLfanew + 6).toInt() and 0xffff
        val optHdrSize = bb.getShort(eLfanew + 20).toInt() and 0xffff
        val optOff = eLfanew + 24
        if (optHdrSize < 32 || optOff + optHdrSize + numSections * 40 > bytes.size) return false
        val firstSecOff = optOff + optHdrSize

        var lookupOff = -1
        var lookupCount = 0
        var epilogueOff = -1
        var epilogueCount = 0
        var textSecOff = -1
        var textVSize = 0
        var textRawOff = 0
        var textRawSize = 0

        for (i in 0 until numSections) {
            val sh = firstSecOff + i * 40
            val vsize = bb.getInt(sh + 8)
            val rva = bb.getInt(sh + 12)
            val rsize = bb.getInt(sh + 16)
            val roff = bb.getInt(sh + 20)
            val chars = bb.getInt(sh + 36)
            if ((chars and 0x20000000) == 0) continue
            val secStart = maxOf(0, roff)
            val secEnd = minOf(roff + rsize, bytes.size)
            if (secStart >= secEnd) continue

            var pos = secStart
            while (pos + 48 <= secEnd) {
                if (isWmReaderLookupSite(bytes, pos)) {
                    lookupOff = pos
                    lookupCount++
                    textSecOff = sh
                    textVSize = vsize
                    textRawOff = roff
                    textRawSize = rsize
                }
                pos++
            }
        }
        if (lookupCount != 1 || lookupOff < 0 || textSecOff < 0) return false

        val epiStart = maxOf(textRawOff, lookupOff + 0x100)
        val epiEnd = minOf(textRawOff + textRawSize, bytes.size) - WMREADER_EPILOGUE_SIG.size
        var ep = epiStart
        while (ep <= epiEnd) {
            if (matchesBytesAt(bytes, ep, WMREADER_EPILOGUE_SIG)) {
                epilogueOff = ep
                epilogueCount++
            }
            ep++
        }
        if (epilogueCount != 1 || epilogueOff < 0) return false

        val jeTarget = lookupOff + 16 + bb.getInt(lookupOff + 12)
        val jaTarget = lookupOff + 29 + bb.getInt(lookupOff + 25)
        if (jeTarget != jaTarget || jeTarget < textRawOff || jeTarget >= textRawOff + textRawSize) return false
        val afterLookup = lookupOff + 41

        // Allocate a cave from the aligned 0xCC/0x00 tail padding of `.text`.
        val padStart = (textRawOff + textVSize + 15) and 15.inv()
        val padEnd = minOf(textRawOff + textRawSize, bytes.size)
        if (padStart + WMREADER_CAVE_BYTES > padEnd) return false
        var caveOff = -1
        var scan = padStart
        while (scan + WMREADER_CAVE_BYTES <= padEnd) {
            var ok = true
            for (k in 0 until WMREADER_CAVE_BYTES) {
                val b = bytes[scan + k]
                if (b != 0xcc.toByte() && b != 0x00.toByte()) {
                    ok = false
                    break
                }
            }
            if (ok) {
                caveOff = scan
                break
            }
            scan += 16
        }
        if (caveOff < 0) return false

        val cave = ByteArray(WMREADER_CAVE_BYTES)
        var wp = 0
        fun emit(vararg values: Int) {
            for (v in values) cave[wp++] = v.toByte()
        }
        fun emitRel32(targetAbsolute: Int) {
            val rel = targetAbsolute - (caveOff + wp + 4)
            cave[wp++] = (rel and 0xff).toByte()
            cave[wp++] = (rel ushr 8 and 0xff).toByte()
            cave[wp++] = (rel ushr 16 and 0xff).toByte()
            cave[wp++] = (rel ushr 24 and 0xff).toByte()
        }

        // Cave 1: reader_GetNextSample stream lookup. [esp+0x38] holds the requested wm_stream*.
        emit(0x8b, 0x7c, 0x24, 0x38)             // mov edi, [esp+0x38]
        emit(0x85, 0xff)                          // test edi, edi
        emit(0x74, 0x00)                          // jz legacy (patched below)
        val jz1 = wp - 1
        emit(0x81, 0xc7, 0xc8, 0x00, 0x00, 0x00)  // add edi, 0xc8
        emit(0xe9); emitRel32(afterLookup)        // jmp afterLookup
        val legacy1 = wp
        cave[jz1] = (legacy1 - (jz1 + 1)).toByte()
        emit(0x0f, 0xb7, 0x4c, 0x24, 0x54)        // movzx ecx, word [esp+0x54]
        emit(0x66, 0x41)                          // inc cx
        emit(0x0f, 0xb7, 0xc1)                    // movzx eax, cx
        emit(0x0f, 0x84); emitRel32(jeTarget)     // je invalid
        emit(0x66, 0x3b, 0x8b, 0x88, 0x00, 0x00, 0x00) // cmp cx, [ebx+0x88]
        emit(0x0f, 0x87); emitRel32(jeTarget)     // ja invalid
        emit(0x69, 0xf8, 0xc8, 0x00, 0x00, 0x00)  // imul edi, eax, 0xc8
        emit(0x03, 0xbb, 0x84, 0x00, 0x00, 0x00)  // add edi, [ebx+0x84]
        emit(0xe9); emitRel32(afterLookup)

        wp = (wp + 7) and 7.inv()
        val cave2Off = caveOff + wp

        // Cave 2: returned stream number. Use reader stream index + 1 when a stream was requested.
        emit(0x8b, 0x7c, 0x24, 0x38)              // mov edi, [esp+0x38]
        emit(0x85, 0xff)                           // test edi, edi
        emit(0x74, 0x00)                           // jz legacy
        val jz2 = wp - 1
        emit(0x0f, 0xb7, 0xbf, 0x8c, 0x00, 0x00, 0x00) // movzx edi, word [edi+0x8c]
        emit(0x47)                                 // inc edi
        emit(0xe9); emitRel32(epilogueOff + 5)     // jmp after inc edi
        val legacy2 = wp
        cave[jz2] = (legacy2 - (jz2 + 1)).toByte()
        emit(0x8b, 0x7c, 0x24, 0x54)               // mov edi, [esp+0x54]
        emit(0x47)                                 // inc edi
        emit(0xe9); emitRel32(epilogueOff + 5)

        // Copy cave and install both hooks.
        System.arraycopy(cave, 0, bytes, caveOff, wp)
        bytes[lookupOff] = 0xe9.toByte()
        bb.putInt(lookupOff + 1, caveOff - (lookupOff + 5))
        bytes[epilogueOff] = 0xe9.toByte()
        bb.putInt(epilogueOff + 1, cave2Off - (epilogueOff + 5))

        // Extend `.text` VirtualSize so the cave is covered by the mapped section.
        val neededVSize = (caveOff - textRawOff) + wp
        if (neededVSize > textVSize) {
            bb.putInt(textSecOff + 8, neededVSize)
        }

        RandomAccessFile(file, "rw").use { raf ->
            raf.seek(0L)
            raf.write(bytes)
        }
        return true
    }

    /**
     * Proton's WMReader `reinit_stream()` reverses the parser stream bindings when compressed
     * output is toggled, but leaves each `wm_stream.format` paired with the old parser stream.
     * The stream type and max-sample-size metadata are then swapped between audio and video;
     * `wm_reader_read_stream_sample()` caps "audio" buffers at 16 KiB and splits compressed video
     * frames (observed as corrupted WMV3 keyframes / false colors in AVGEngineV2 titles).
     *
     * Also guards `read_thread()` after it wakes from `read_sem` during `reader_Close()`. Proton
     * sets the shutdown flag only after `wg_parser_disconnect()` and wakes the reader first, so
     * the reader can issue a final `IStream::Seek/Read` after the game has torn down the object
     * owning its custom IStream (observed as `R6025 - pure virtual function call`). The close hook
     * marks shutdown before releasing the semaphore; the reader hook aborts the pending parser
     * read request and exits instead of touching the IStream.
     *
     * Idempotent; leaves already-patched or non-matching binaries untouched.
     */
    @JvmStatic
    fun patchWineGstreamerWmReaderRuntimeFile(file: File?): Boolean {
        if (file == null || !file.isFile || !file.canRead() || !file.canWrite()) return false
        val len = file.length()
        if (len < 4096L || len > 16L * 1024L * 1024L) return false

        val bytes = file.readBytes()
        if (bytes.size < 0x100 || bytes[0] != 'M'.code.toByte() || bytes[1] != 'Z'.code.toByte()) return false
        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val eLfanew = bb.getInt(0x3c)
        if (eLfanew < 0x40 || eLfanew + 24 >= bytes.size) return false
        if (bytes[eLfanew] != 'P'.code.toByte() || bytes[eLfanew + 1] != 'E'.code.toByte() ||
            bytes[eLfanew + 2] != 0.toByte() || bytes[eLfanew + 3] != 0.toByte()
        ) return false
        if ((bb.getShort(eLfanew + 4).toInt() and 0xffff) != PE_MACHINE_I386) return false

        val numSections = bb.getShort(eLfanew + 6).toInt() and 0xffff
        val optHdrSize = bb.getShort(eLfanew + 20).toInt() and 0xffff
        val optOff = eLfanew + 24
        if (optHdrSize < 32 || optOff + optHdrSize + numSections * 40 > bytes.size) return false
        val firstSecOff = optOff + optHdrSize

        var textSecOff = -1
        var textRawOff = 0
        var textRawSize = 0
        var textVSize = 0
        for (i in 0 until numSections) {
            val sh = firstSecOff + i * 40
            val vsize = bb.getInt(sh + 8)
            val rsize = bb.getInt(sh + 16)
            val roff = bb.getInt(sh + 20)
            val chars = bb.getInt(sh + 36)
            if ((chars and PE_SCN_MEM_EXECUTE) == 0) continue
            val start = maxOf(0, roff)
            val end = minOf(roff + rsize, bytes.size)
            if (start >= end) continue
            val hasAll = listOf(WMREADER_FORMAT_SIG, WMREADER_CLOSE_SIG, WMREADER_READ_THREAD_SIG).all { sig ->
                var pos = start
                while (pos + sig.size <= end) {
                    if (matchesBytesAt(bytes, pos, sig)) break
                    pos++
                }
                pos + sig.size <= end && matchesBytesAt(bytes, pos, sig)
            }
            if (hasAll) {
                textSecOff = sh
                textRawOff = roff
                textRawSize = rsize
                textVSize = vsize
                break
            }
        }
        if (textSecOff < 0) return false
        val textStart = maxOf(0, textRawOff)
        val textEnd = minOf(textRawOff + textRawSize, bytes.size)
        if (textStart >= textEnd) return false

        fun findUniqueInText(sig: ByteArray): Int {
            var first = -1
            var count = 0
            var pos = textStart
            while (pos + sig.size <= textEnd) {
                if (matchesBytesAt(bytes, pos, sig)) {
                    if (count == 0) first = pos
                    count++
                    if (count > 1) return -1
                }
                pos++
            }
            return if (count == 1) first else -1
        }

        val formatSite = findUniqueInText(WMREADER_FORMAT_SIG)
        val closeSite = findUniqueInText(WMREADER_CLOSE_SIG)
        val readThreadSite = findUniqueInText(WMREADER_READ_THREAD_SIG)
        if (formatSite < 0 || closeSite < 0 || readThreadSite < 0) return false

        val pushDataCallOff = readThreadSite - 0xc0
        if (pushDataCallOff < textStart || pushDataCallOff + 8 > textEnd) return false
        if (bytes[pushDataCallOff] != 0xe8.toByte() ||
            bytes[pushDataCallOff + 5] != 0x83.toByte() ||
            bytes[pushDataCallOff + 6] != 0xc4.toByte() ||
            bytes[pushDataCallOff + 7] != 0x10.toByte()
        ) return false
        val pushDataOff = pushDataCallOff + 5 + bb.getInt(pushDataCallOff + 1)
        if (pushDataOff < textStart || pushDataOff >= textEnd) return false

        val padStart = (textRawOff + textVSize + 15) and 15.inv()
        val padEnd = minOf(textRawOff + textRawSize, bytes.size)
        if (padStart + WMREADER_RUNTIME_CAVE_BYTES > padEnd) return false
        var caveOff = -1
        var scan = padStart
        while (scan + WMREADER_RUNTIME_CAVE_BYTES <= padEnd) {
            var ok = true
            for (k in 0 until WMREADER_RUNTIME_CAVE_BYTES) {
                val b = bytes[scan + k]
                if (b != 0xcc.toByte() && b != 0x00.toByte()) {
                    ok = false
                    break
                }
            }
            if (ok) {
                caveOff = scan
                break
            }
            scan += 16
        }
        if (caveOff < 0) return false

        val cave = ByteArray(WMREADER_RUNTIME_CAVE_BYTES)
        var wp = 0
        fun emit(vararg values: Int) {
            for (v in values) cave[wp++] = v.toByte()
        }
        fun putCaveInt(off: Int, value: Int) {
            cave[off] = (value and 0xff).toByte()
            cave[off + 1] = (value ushr 8 and 0xff).toByte()
            cave[off + 2] = (value ushr 16 and 0xff).toByte()
            cave[off + 3] = (value ushr 24 and 0xff).toByte()
        }
        fun emitRel32Placeholder(): Int {
            val p = wp
            emit(0, 0, 0, 0)
            return p
        }
        fun patchRel32(fieldPos: Int, targetFileOff: Int) {
            putCaveInt(fieldPos, targetFileOff - (caveOff + fieldPos + 4))
        }
        fun emitE9(targetFileOff: Int) {
            emit(0xe9)
            val p = emitRel32Placeholder()
            patchRel32(p, targetFileOff)
        }
        fun emitE8(targetFileOff: Int) {
            emit(0xe8)
            val p = emitRel32Placeholder()
            patchRel32(p, targetFileOff)
        }
        fun emitJccPlaceholder(cc: Int): Int {
            emit(0x0f, cc)
            return emitRel32Placeholder()
        }
        fun alignCave8() {
            while ((wp and 7) != 0) emit(0xcc)
        }

        // Cave 1: pair each reader stream's format with its (reversed) parser stream.
        val formatCaveOff = caveOff + wp
        emit(0x8b, 0x85, 0x68, 0xff, 0xff, 0xff) // mov eax, [ebp-0x98] ; parser format.major_type
        emit(0x83, 0xf8, 0x01)
        val skipFields = mutableListOf<Int>()
        skipFields.add(emitJccPlaceholder(0x82)) // jb skip
        emit(0x83, 0xf8, 0x0a)
        skipFields.add(emitJccPlaceholder(0x87)) // ja skip
        emit(0x31, 0xd2, 0x83, 0xf8, 0x05, 0x0f, 0x93, 0xc2) // audio=0 / video=1 in dl
        emit(0x8b, 0x44, 0x37, 0x10) // mov eax, [edi+esi+0x10] ; stream->format.major_type
        emit(0x83, 0xf8, 0x01)
        skipFields.add(emitJccPlaceholder(0x82))
        emit(0x83, 0xf8, 0x0a)
        skipFields.add(emitJccPlaceholder(0x87))
        emit(0x31, 0xc9, 0x83, 0xf8, 0x05, 0x0f, 0x93, 0xc1) // category in cl
        emit(0x39, 0xd1)
        skipFields.add(emitJccPlaceholder(0x84)) // je skip
        emit(0x8b, 0x4d, 0x08, 0x0f, 0xb7, 0x81, 0x88, 0x00, 0x00, 0x00) // ecx=reader; eax=stream_count
        emit(0x48, 0x29, 0xd8, 0x39, 0xd8) // dec eax; sub eax,ebx; cmp eax,ebx (mirror index)
        skipFields.add(emitJccPlaceholder(0x84)) // je skip
        emit(0x69, 0xc0, 0xc8, 0x00, 0x00, 0x00, 0x01, 0xf8, 0x83, 0xc0, 0x10) // mirror format ptr
        emit(0x8d, 0x54, 0x37, 0x10) // lea edx, [edi+esi+0x10]
        emit(0xb9, 0x1e, 0x00, 0x00, 0x00) // mov ecx, 30 dwords (0x78 bytes)
        val swapLoopAbs = caveOff + wp
        emit(0xff, 0x30, 0xff, 0x32, 0x8f, 0x00, 0x8f, 0x02)
        emit(0x83, 0xc0, 0x04, 0x83, 0xc2, 0x04, 0x49)
        val loopBack = emitJccPlaceholder(0x85)
        patchRel32(loopBack, swapLoopAbs)
        val skipAbs = caveOff + wp
        for (field in skipFields) patchRel32(field, skipAbs)
        emit(0x83, 0xbc, 0x37, 0x88, 0x00, 0x00, 0x00, 0x02) // cmp [edi+esi+0x88], 2
        val originalJneTarget = formatSite + 10 + bytes[formatSite + 9].toInt()
        val jneField = emitJccPlaceholder(0x85)
        patchRel32(jneField, originalJneTarget)
        emitE9(formatSite + 10)

        // Cave 2: reader_Close sets read_thread_shutdown before waking the read thread.
        alignCave8()
        val closeCaveOff = caveOff + wp
        emit(0xc6, 0x41, 0x78, 0x01) // mov byte ptr [ecx+0x78], 1
        emit(0x89, 0x7d, 0xf0) // mov [ebp-0x10], edi (overwritten original)
        emit(0x6a, 0x00) // push 0 (overwritten original)
        emitE9(closeSite + 5)

        // Cave 3: read_thread aborts a pending read when shutdown was requested.
        alignCave8()
        val threadCaveOff = caveOff + wp
        emit(0x80, 0x7e, 0x3c, 0x00) // cmp byte ptr [esi+0x3c], 0  (esi = reader+0x40)
        val shutdownField = emitJccPlaceholder(0x85)
        emit(0x8b, 0x44, 0x24, 0x1c, 0x85, 0xc0) // mov eax, [esp+0x1c]; test eax,eax
        emitE9(readThreadSite + 6)
        patchRel32(shutdownField, caveOff + wp)
        emit(0x8b, 0x45, 0x08) // mov eax, reader
        emit(0x6a, 0x00, 0x6a, 0x00) // size=0, data=NULL
        emit(0xff, 0xb0, 0x84, 0x00, 0x00, 0x00)
        emit(0xff, 0xb0, 0x80, 0x00, 0x00, 0x00)
        emitE8(pushDataOff) // wg_parser_push_data(parser, NULL, 0)
        emit(0x83, 0xc4, 0x10)
        emit(0x8b, 0x75, 0x08, 0x8d, 0x5e, 0x40) // esi=reader; ebx=&reader->shutdown_cs
        emitE9(readThreadSite - 0xb8) // jump to existing shutdown check / cleanup path
        if (wp > WMREADER_RUNTIME_CAVE_BYTES) return false

        System.arraycopy(cave, 0, bytes, caveOff, wp)
        fun installHook(site: Int, target: Int, length: Int) {
            bytes[site] = 0xe9.toByte()
            bb.putInt(site + 1, target - (site + 5))
            for (k in 5 until length) bytes[site + k] = 0x90.toByte()
        }
        installHook(formatSite, formatCaveOff, 10)
        installHook(closeSite, closeCaveOff, 5)
        installHook(readThreadSite, threadCaveOff, 6)

        val neededVSize = (caveOff - textRawOff) + wp
        if (neededVSize > textVSize) {
            bb.putInt(textSecOff + 8, neededVSize)
        }

        RandomAccessFile(file, "rw").use { raf ->
            raf.seek(0L)
            raf.write(bytes)
        }
        return true
    }

    /**
     * Proton enables its gstgl upload/colorconvert/deinterlace/download pipeline for every
     * uncompressed video decoder in 32-bit Wine (`enable_opengl = sizeof(void *) == 4`) to
     * avoid slow 32-bit ORC conversion. Under ARM64EC WoW64 the GStreamer libraries are
     * native 64-bit builds, so that workaround only adds an extra GL context and a full
     * 1080p GPU readback per frame. Patch the two `wg_parser_create(..., enabled_opengl)`
     * argument loads in the i386 `winegstreamer.dll` to pass FALSE so video uses the
     * regular CPU `videoconvert` path. Idempotent; skips non-i386 and unpatched binaries.
     */
    @JvmStatic
    fun patchWineGstreamerDisableOpenGlFile(file: File?): Boolean {
        if (file == null || !file.isFile || !file.canRead() || !file.canWrite()) return false
        val len = file.length()
        if (len < 4096L || len > 16L * 1024L * 1024L) return false

        val bytes = file.readBytes()
        if (bytes.size < 0x100 || bytes[0] != 'M'.code.toByte() || bytes[1] != 'Z'.code.toByte()) return false
        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val eLfanew = bb.getInt(0x3c)
        if (eLfanew < 0x40 || eLfanew + 24 >= bytes.size) return false
        if (bytes[eLfanew] != 'P'.code.toByte() || bytes[eLfanew + 1] != 'E'.code.toByte() ||
            bytes[eLfanew + 2] != 0.toByte() || bytes[eLfanew + 3] != 0.toByte()
        ) return false
        if ((bb.getShort(eLfanew + 4).toInt() and 0xffff) != PE_MACHINE_I386) return false

        val numSections = bb.getShort(eLfanew + 6).toInt() and 0xffff
        val optHdrSize = bb.getShort(eLfanew + 20).toInt() and 0xffff
        val firstSecOff = eLfanew + 24 + optHdrSize
        if (optHdrSize < 32 || firstSecOff + numSections * 40 > bytes.size) return false

        var initMatch = -1
        var initCount = 0
        var reinitMatch = -1
        var reinitCount = 0
        for (i in 0 until numSections) {
            val sh = firstSecOff + i * 40
            val rsize = bb.getInt(sh + 16)
            val roff = bb.getInt(sh + 20)
            val chars = bb.getInt(sh + 36)
            if ((chars and PE_SCN_MEM_EXECUTE) == 0) continue
            val start = maxOf(0, roff)
            val end = minOf(roff + rsize, bytes.size)
            var p = start
            while (p + GSTREAMER_I386_INIT_OPENGL_SIG.size <= end) {
                if (matchesBytesAt(bytes, p, GSTREAMER_I386_INIT_OPENGL_SIG)) {
                    initMatch = p
                    initCount++
                }
                p++
            }
            p = start
            while (p + GSTREAMER_I386_REINIT_OPENGL_SIG.size <= end) {
                if (matchesBytesAt(bytes, p, GSTREAMER_I386_REINIT_OPENGL_SIG)) {
                    reinitMatch = p
                    reinitCount++
                }
                p++
            }
        }
        if (initCount != 1 || reinitCount != 1 || initMatch < 0 || reinitMatch < 0) return false

        // movzx eax, bl / push eax / push 0 / call -> xor eax, eax / nop / push eax / push 0 / call
        bytes[initMatch] = 0x31
        bytes[initMatch + 1] = 0xc0.toByte()
        bytes[initMatch + 2] = 0x90.toByte()
        // movzx eax, byte ptr [ebp-0x10] / push eax / push ebx / call
        // -> xor eax, eax / nop / nop / push eax / push ebx / call
        bytes[reinitMatch] = 0x31
        bytes[reinitMatch + 1] = 0xc0.toByte()
        bytes[reinitMatch + 2] = 0x90.toByte()
        bytes[reinitMatch + 3] = 0x90.toByte()

        RandomAccessFile(file, "rw").use { raf ->
            raf.seek(0L)
            raf.write(bytes)
        }
        return true
    }

    private fun isWmReaderLookupSite(bytes: ByteArray, p: Int): Boolean {
        if (p < 0 || p + 48 > bytes.size) return false
        if (!matchesBytesAt(bytes, p, WMREADER_LOOKUP_PREFIX)) return false
        val cmpOffset = byteArrayOf(0x66, 0x3b, 0x8b.toByte(), 0x88.toByte(), 0x00, 0x00, 0x00)
        if (!matchesBytesAt(bytes, p + 16, cmpOffset)) return false
        if (bytes[p + 23] != 0x0f.toByte() || bytes[p + 24] != 0x87.toByte()) return false
        val imulOffset = byteArrayOf(0x69, 0xf8.toByte(), 0xc8.toByte(), 0x00, 0x00, 0x00)
        if (!matchesBytesAt(bytes, p + 29, imulOffset)) return false
        val addOffset = byteArrayOf(0x03, 0xbb.toByte(), 0x84.toByte(), 0x00, 0x00, 0x00)
        if (!matchesBytesAt(bytes, p + 35, addOffset)) return false
        val afterLookup = byteArrayOf(0x89.toByte(), 0xf8.toByte(), 0x05, 0x38, 0xff.toByte(), 0xff.toByte(), 0xff.toByte())
        return matchesBytesAt(bytes, p + 41, afterLookup)
    }

    private fun rvaToRawOffset(sections: List<PeSection>, rva: Int): Int? {
        for (sec in sections) {
            if (sec.rawSize > 0 && rva >= sec.rva && rva < sec.rva + sec.rawSize) {
                return sec.rawOff + (rva - sec.rva)
            }
        }
        return null
    }

    /**
     * Clears PE base relocation entries whose target bytes overlap the patched range, replacing
     * them with IMAGE_REL_BASED_ABSOLUTE. Wine's static import stubs keep the absolute-address
     * immediates of their trace bodies in `.reloc`; overwriting such bytes without dropping the
     * corresponding relocation makes the PE loader add the image base delta to patched code.
     */
    private fun neutralizeBaseRelocationsInRange(
        bytes: ByteArray,
        bb: ByteBuffer,
        sections: List<PeSection>,
        optOff: Int,
        optMagic: Int,
        rangeStartRva: Int,
        rangeEndRva: Int,
    ): Boolean {
        if (rangeEndRva <= rangeStartRva || bytes.size < 0x100) return false
        val dataDirOff = optOff + (if (optMagic == 0x20b) 112 else 96)
        val relocDirOff = dataDirOff + 5 * 8
        if (relocDirOff + 8 > bytes.size) return false
        val relocRva = bb.getInt(relocDirOff)
        val relocSize = bb.getInt(relocDirOff + 4)
        if (relocRva <= 0 || relocSize < 8 || relocSize > bytes.size) return false
        val relocRaw = rvaToRawOffset(sections, relocRva) ?: return false
        if (relocRaw < 0 || relocRaw + relocSize > bytes.size) return false

        var modified = false
        var blockOff = relocRaw
        val relocEnd = relocRaw + relocSize
        while (blockOff + 8 <= relocEnd) {
            val blockRva = bb.getInt(blockOff)
            val blockSize = bb.getInt(blockOff + 4)
            if (blockSize < 8 || blockOff + blockSize > relocEnd) break
            var entryOff = blockOff + 8
            val blockEnd = blockOff + blockSize
            while (entryOff + 2 <= blockEnd) {
                val entry = bb.getShort(entryOff).toInt() and 0xffff
                val type = entry ushr 12
                val rva = blockRva + (entry and 0xfff)
                if (type != 0) {
                    val width = when (type) {
                        3, 4 -> 4
                        10 -> 8
                        else -> 2
                    }
                    if (rva < rangeEndRva && rva + width > rangeStartRva) {
                        bytes[entryOff] = 0
                        bytes[entryOff + 1] = 0
                        modified = true
                    }
                }
                entryOff += 2
            }
            blockOff += blockSize
        }
        return modified
    }

    private fun isI386GstreamerStubEntry(bytes: ByteArray, p: Int, secEnd: Int): Boolean {
        if (p < 0 || p + 12 > secEnd) return false
        if (bytes[p] != 0xf6.toByte() || bytes[p + 1] != 0x05.toByte()) return false
        if (bytes[p + 6] != 0x01.toByte() || bytes[p + 7] != 0x74.toByte()) return false
        if (bytes[p + 9] != 0x55.toByte() || bytes[p + 10] != 0x89.toByte() || bytes[p + 11] != 0xe5.toByte()) {
            return false
        }
        val jeTarget = p + 9 + bytes[p + 8].toInt()
        if (jeTarget < p || jeTarget + I386_GSTREAMER_I386_E_NOTIMPL_RETURN.size > secEnd) return false
        return matchesBytesAt(bytes, jeTarget, I386_GSTREAMER_I386_E_NOTIMPL_RETURN)
    }

    private fun isArm64GstreamerStubEntry(
        bb: ByteBuffer,
        secStart: Int,
        p: Int,
        secEnd: Int,
        xrefOffset: Int,
    ): Boolean {
        val secLen = secEnd - secStart
        if (p < 0 || p + 4 > secLen || xrefOffset < p || xrefOffset > p + 0x80) return false
        val first = bb.getInt(secStart + p)
        if ((first and 0xffe00c00.toInt()) != 0xf8000c00.toInt()) return false
        if (((first ushr 5) and 0x1f) != 31 || (first and 0x1f) != 30) return false
        val limit = minOf(p + 0x80, secLen - 4)
        var sawMov = false
        var sawMovk = false
        var q = p
        while (q <= limit) {
            val ins = bb.getInt(secStart + q)
            if (ins == 0x52880020) sawMov = true
            if (ins == 0x72b00000) sawMovk = true
            if (ins == ARM64_RET && sawMov && sawMovk) return true
            q += 4
        }
        return false
    }

    private fun hexBytes(hex: String): ByteArray {
        val out = ByteArray(hex.length / 2)
        for (i in out.indices) {
            out[i] = hex.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
        return out
    }

    private fun littleEndianInts(vararg words: Int): ByteArray {
        val out = ByteArray(words.size * 4)
        val buffer = ByteBuffer.wrap(out).order(ByteOrder.LITTLE_ENDIAN)
        for (word in words) buffer.putInt(word)
        return out
    }

    private fun isInt3PaddingRun(bytes: ByteArray, offset: Int, limit: Int): Boolean {
        if (offset + 4 > limit) return false
        return bytes[offset] == 0xcc.toByte() &&
            bytes[offset + 1] == 0xcc.toByte() &&
            bytes[offset + 2] == 0xcc.toByte() &&
            bytes[offset + 3] == 0xcc.toByte()
    }

    private fun matchesBytesAt(haystack: ByteArray, offset: Int, needle: ByteArray): Boolean {
        if (offset < 0 || offset + needle.size > haystack.size) return false
        for (i in needle.indices) {
            if (haystack[offset + i] != needle[i]) return false
        }
        return true
    }

    private fun hasX86RetNearby(bytes: ByteArray, from: Int, toExclusive: Int, allowStdcall12: Boolean): Boolean {
        var i = from
        while (i < toExclusive) {
            val b = bytes[i].toInt() and 0xff
            if (b == 0xc3) return true
            if (allowStdcall12 && b == 0xc2 && i + 2 < toExclusive &&
                bytes[i + 1] == 0x0c.toByte() && bytes[i + 2] == 0x00.toByte()
            ) {
                return true
            }
            i++
        }
        return false
    }

    /**
     * Configures GStreamer plugin discovery paths relative to [rootDir] so `libgstreamer-1.0.so`
     * never falls back to hardcoded build-time paths from another package ID (e.g. `com.winlator`).
     */
    @JvmStatic
    fun configureGstreamerEnv(execEnvVars: EnvVars, rootDir: File) {
        val pluginDir = File(rootDir, "usr/lib/gstreamer-1.0").path
        execEnvVars.put("GST_PLUGIN_PATH", pluginDir)
        execEnvVars.put("GST_PLUGIN_SYSTEM_PATH", pluginDir)

        val scanner = File(rootDir, "usr/libexec/gstreamer-1.0/gst-plugin-scanner")
        if (scanner.isFile) {
            runCatching { FileUtils.chmod(scanner, 0x1ed) } // 0755 (rwxr-xr-x)
            execEnvVars.put("GST_PLUGIN_SCANNER", scanner.path)
        }

        val cacheDir = File(rootDir, "usr/var/cache/gstreamer-1.0")
        if (cacheDir.isDirectory || cacheDir.mkdirs()) {
            execEnvVars.put("GST_REGISTRY", File(cacheDir, "registry-prism1.bin").path)
        }
    }

    /**
     * Checks whether Wine's `winedmo.so` (FFmpeg decoder backend enabled by `WINE_USE_DMO=1`) can
     * satisfy all `libav*.so.<N>` dynamic library dependencies from [libDir].
     */
    @JvmStatic
    fun isWinedmoCompatible(winePath: String?, libDir: File?): Boolean {
        if (winePath.isNullOrBlank() || libDir == null || !libDir.isDirectory) return false
        val candidates = arrayOf(
            File(winePath, "lib/wine/aarch64-unix/winedmo.so"),
            File(winePath, "lib/wine/x86_64-unix/winedmo.so"),
        )
        val winedmo = candidates.firstOrNull { it.isFile } ?: return false
        val needed = extractRequiredLibavSonames(winedmo)
        if (needed.isEmpty()) return true
        return needed.all { soname -> File(libDir, soname).exists() }
    }

    @JvmStatic
    fun extractRequiredLibavSonames(soFile: File?): Set<String> {
        if (soFile == null || !soFile.isFile || soFile.length() > 4L * 1024L * 1024L) return emptySet()
        val text = String(soFile.readBytes(), StandardCharsets.ISO_8859_1)
        return LIBAV_SONAME_REGEX.findAll(text).map { it.value }.toSet()
    }

    private fun findUnique(haystack: ByteArray, needle: ByteArray): Int {
        val first = indexOf(haystack, needle, 0)
        if (first < 0) return -1
        if (indexOf(haystack, needle, first + 1) >= 0) return -1
        return first
    }

    private fun indexOf(haystack: ByteArray, needle: ByteArray, fromIndex: Int): Int {
        val limit = haystack.size - needle.size
        if (fromIndex < 0 || fromIndex > limit) return -1
        outer@ for (i in fromIndex..limit) {
            for (j in needle.indices) {
                if (haystack[i + j] != needle[j]) continue@outer
            }
            return i
        }
        return -1
    }
}
