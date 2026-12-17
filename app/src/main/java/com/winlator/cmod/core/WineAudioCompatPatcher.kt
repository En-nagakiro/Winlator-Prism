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
