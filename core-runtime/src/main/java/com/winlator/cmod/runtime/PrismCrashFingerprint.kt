package com.winlator.cmod.runtime

import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Locale

/**
 * Pure, read-only crash log fingerprinter for Wine / Proton / DXVK / VKD3D / Mesa / FEX / Box64.
 *
 * Scans the tail of guest stdout/stderr (capped per line to avoid catastrophic regex backtracking)
 * and extracts the highest-priority diagnostic signal with a deterministic 16-hex-char hash.
 */
object PrismCrashFingerprint {
    const val TAIL_CHARS: Int = PrismGuestOutputTail.MAX_CHARS
    const val MAX_LINE_CHARS: Int = PrismGuestOutputTail.MAX_LINE_CHARS
    private const val MAX_SAMPLE_LINES = 5
    private const val MAX_SAMPLE_CHARS = 200
    private const val MAX_FRAMES = 3
    private const val MAX_CODE_CHARS = 96
    private const val MAX_MODULE_CHARS = 64
    private const val MAX_FRAME_CHARS = 120
    private const val EXCEPTION_SCAN_LINES = 200

    data class Fingerprint(
        val component: String,
        val kind: String,
        val code: String,
        val module: String,
        val frames: List<String>,
        val sample: List<String>,
        val hash: String,
    ) {
        fun formatSummary(): String = buildString {
            append(component).append('/').append(kind)
            if (code.isNotEmpty()) append(' ').append(code)
            if (module.isNotEmpty() && !code.contains(module, ignoreCase = true)) {
                append(" (").append(module).append(')')
            }
            append(" [").append(hash).append(']')
        }
    }

    private class Hit(
        val priority: Int,
        val index: Int,
        val component: String,
        val kind: String,
        val code: String,
        val module: String = "",
        val frames: List<String> = emptyList(),
        val extraLines: List<Int> = emptyList(),
    )

    private val BOX64_OPCODE = Regex("""Unimplemented Opcode \(([0-9A-Fa-fxX\s]+)\)((?:\s+[0-9A-Fa-f]{2}\b)+)""")
    private val BOX64_SYSCALL = Regex("""Unsupported Syscall 0x[0-9a-fA-F]+h \((\d+)\)""")
    private val FEX_INSTRUCTION = Regex(
        """(?:Unhandled|Unknown|Invalid or Unknown|Unimplemented)(?: x86(?:-64)?)? (?:instruction|opcode)[:\s]*(.*)""",
        RegexOption.IGNORE_CASE,
    )
    private val FEX_SYSCALL = Regex("""(?:Unhandled|Unimplemented|Unsupported) syscall[:\s#]*(\d+)""", RegexOption.IGNORE_CASE)
    private val INSTRUCTION_BYTES = Regex("""(?:\b[0-9a-fA-F]{2}\b[ ,]*){2,}""")
    private val SIGNAL = Regex("""\b(SIGILL|SIGSEGV|SIGBUS|SIGFPE|SIGABRT)\b""")

    private val ESYNC_FD_EXHAUSTED = Regex("""eventfd:\s*Too many open files""", RegexOption.IGNORE_CASE)
    private val VKD3D_SHADER_E5017 = Regex("""(?:vkd3d|d3dcompiler).*E5017|E5017.*flatten""", RegexOption.IGNORE_CASE)
    private val ASSERTION = Regex("""([^\s:]+\.(?:c|cc|cpp|cxx|h|hpp)):(\d+):.*?[Aa]ssertion [`'"](.+?)['"] failed""")
    private val SOURCE_FILE = Regex("""([\w\-]+\.(?:c|cc|cpp|cxx|h|hpp)):\d+""")
    private val DEVICE_LOST = Regex("""VK_ERROR_DEVICE_LOST|\bdevice lost\b|\bgpu hang\b""", RegexOption.IGNORE_CASE)

    private val WINEDBG_UNHANDLED = Regex("""Unhandled exception: (.+?) in (?:32|64)-bit code \(0x[0-9a-fA-F]+\)""")
    private val WINE_UNHANDLED = Regex("""wine: Unhandled (.+?) at address (?:0x)?[0-9a-fA-F]+""")
    private val WINE_STUB = Regex("""Call from (?:0x)?[0-9a-fA-F]+ to unimplemented function ([^\s,]+)""")
    private val UNIMPLEMENTED_CALLED = Regex("""unimplemented function (\S+) called""")
    private val EXCEPTION_CODE = Regex("""[Ee]xception [Cc]ode:?\s*(?:0x)?([0-9a-fA-F]{8})""")
    private val BACKTRACE = Regex("""^\s*Backtrace:""")
    private val FRAME = Regex("""^\s*(?:=>)?\s*(\d+)\s+0x[0-9a-fA-F]+\s+(.*)$""")
    private val FRAME_MODULE = Regex("""\bin\s+([^\s(]+)(?:\s+\(\+0x([0-9a-fA-F]+)\))?""")
    private val FRAME_SYMBOL = Regex("""^([A-Za-z_?@$][\w?@$:<>~]*)\+0x([0-9a-fA-F]+)""")

    private val IMPORT_FAILED = Regex(
        """err:module:import_dll (?:Library|Loading library)\s+['"]?([^\s'"]+\.dll)['"]?.*?(not found|failed)""",
        RegexOption.IGNORE_CASE,
    )
    private val MODULE_NOT_FOUND = Regex(
        """(?:Module|Library)\s+['"]?([A-Za-z0-9_.\-]+\.dll)['"]?\s+(?:not found|failed)""",
        RegexOption.IGNORE_CASE,
    )
    private val WINESERVER_LOST = Regex(
        """wine client error:|wineserver.*(?:crash|died|killed|terminated)|server_protocol_error""",
        RegexOption.IGNORE_CASE,
    )
    private val MESA_ERROR = Regex("""(?:MESA(?:-LOADER)?|TU|turnip):\s*error:\s*(.*)""", RegexOption.IGNORE_CASE)
    private val VKD3D_ERR = Regex("""(?:^|:)err:((?:vkd3d|d3d12|dxil)\w*):?\s*(.*)""", RegexOption.IGNORE_CASE)
    private val DXVK_ERROR = Regex("""DxvkError:?\s*(.*)""")
    private val MEDIA_ERROR = Regex(
        """(?:winegstreamer|winedmo|mfplat).*?(?:err:|error|failed|missing|cannot load)""",
        RegexOption.IGNORE_CASE,
    )

    private val LONG_HEX = Regex("""\b(?:0x[0-9a-fA-F]{6,}|(?=[0-9a-fA-F]*\d)[0-9a-fA-F]{6,})\b""")
    private val WINE_TID = Regex("""^(?:[0-9]+\.[0-9]+:)?(?:[0-9a-fA-F]{4,8}:){1,2}(?=(?:err|warn|fixme|trace|info):)""")
    private val THREAD_ID = Regex("""\b(thread|tid|pid)([ =:]+)(?:0x)?[0-9a-fA-F]+\b""", RegexOption.IGNORE_CASE)
    private val PID_PREFIX = Regex("""^\[?\d+\]?\|""")
    private val DIGITS = Regex("""\d+""")

    private val DESC_CODES = listOf(
        "page fault" to "c0000005",
        "access violation" to "c0000005",
        "illegal instruction" to "c000001d",
        "privileged instruction" to "c0000096",
        "stack overflow" to "c00000fd",
        "divide by zero" to "c0000094",
        "division by zero" to "c0000094",
        "integer overflow" to "c0000095",
        "datatype misalignment" to "c0000002",
        "floating point" to "c0000090",
        "assertion failed" to "c0000420",
        "stack buffer overrun" to "c0000409",
    )

    private val DXVK_MODULES = setOf("d3d11", "dxgi", "d3d9", "d3d10core", "d3d10", "d3d10_1", "d3d8", "dxvk")
    private val VKD3D_MODULES = setOf("d3d12", "d3d12core", "vkd3d", "vkd3d-proton")
    private val FEX_MODULES = setOf("libarm64ecfex", "libwow64fex", "xtajit", "xtajit64", "fexcore")

    @JvmStatic
    @JvmOverloads
    fun extract(tail: String?, exitCode: Int? = null): Fingerprint? {
        if (tail.isNullOrBlank()) return null
        val text = if (tail.length > TAIL_CHARS) tail.substring(tail.length - TAIL_CHARS) else tail
        val lines = text.lines().map { it.trimEnd('\r').take(MAX_LINE_CHARS) }
        val hits = ArrayList<Hit>()
        for (i in lines.indices) {
            matchLine(lines, i)?.let(hits::add)
        }
        val best = hits.maxWithOrNull(compareBy<Hit>({ it.priority }, { it.index }))
            ?: return if (exitCode != null && exitCode != 0) {
                build(
                    component = "guest",
                    kind = "exit_code",
                    code = "exit_$exitCode",
                    module = "",
                    frames = emptyList(),
                    sample = lines.filter { it.isNotBlank() }.takeLast(MAX_SAMPLE_LINES)
                        .map { normalizeLine(it).take(MAX_SAMPLE_CHARS) },
                )
            } else {
                null
            }

        val sampleIdx = LinkedHashSet<Int>()
        sampleIdx.add(best.index)
        sampleIdx.addAll(best.extraLines)
        hits.asSequence()
            .filter { it !== best }
            .sortedWith(compareByDescending<Hit> { it.priority }.thenByDescending { it.index })
            .forEach { sampleIdx.add(it.index) }
        val sample = sampleIdx.take(MAX_SAMPLE_LINES).map { normalizeLine(lines[it]).take(MAX_SAMPLE_CHARS) }
        return build(best.component, best.kind, best.code, best.module, best.frames, sample)
    }

    @JvmStatic
    fun normalizeLine(line: String): String {
        var s = line.trim()
        s = WINE_TID.replace(s, "")
        s = PID_PREFIX.replace(s, "")
        s = THREAD_ID.replace(s) { "${it.groupValues[1]}${it.groupValues[2]}…" }
        s = LONG_HEX.replace(s, "0x…")
        return s
    }

    private fun matchLine(lines: List<String>, i: Int): Hit? {
        val line = lines[i]
        if (line.isBlank()) return null
        val lower = line.lowercase(Locale.ROOT)

        BOX64_OPCODE.find(line)?.let { m ->
            val opBytes = compactHexBytes(m.groupValues[2]).ifEmpty { m.groupValues[1].uppercase(Locale.ROOT) }
            return Hit(100, i, "box64", "unimplemented", opBytes)
        }
        BOX64_SYSCALL.find(line)?.let { m ->
            return Hit(98, i, "box64", "unimplemented_syscall", "syscall_${m.groupValues[1]}")
        }
        if (!lower.contains("box64")) {
            FEX_INSTRUCTION.find(line)?.let { m ->
                if (lower.contains("fex") || lower.contains("instruction") || lower.contains("opcode")) {
                    val rest = m.groupValues[1]
                    val code = INSTRUCTION_BYTES.find(rest)?.let { compactHexBytes(it.value) }?.ifEmpty { null }
                        ?: normalizeCode(rest)
                    return Hit(100, i, "fex", "unimplemented", code)
                }
            }
            FEX_SYSCALL.find(line)?.let { m ->
                if (lower.contains("fex")) {
                    return Hit(98, i, "fex", "unimplemented_syscall", "syscall_${m.groupValues[1]}")
                }
            }
        }

        if (ESYNC_FD_EXHAUSTED.containsMatchIn(line)) {
            return Hit(95, i, "wine", "esync_fd_exhausted", "eventfd_emfile")
        }

        if (VKD3D_SHADER_E5017.containsMatchIn(line)) {
            return Hit(92, i, "vkd3d", "shader_compile", "E5017")
        }

        ASSERTION.find(line)?.let { m ->
            val file = m.groupValues[1].substringAfterLast('/')
            return Hit(90, i, componentForPath(m.groupValues[1]), "assert", "$file:${m.groupValues[2]}", file)
        }

        if (DEVICE_LOST.containsMatchIn(line)) {
            val component = when {
                VKD3D_ERR.containsMatchIn(line) || lower.contains("vkd3d") || lower.contains("d3d12") -> "vkd3d"
                lower.contains("dxvk") || lower.contains("dxgi") || lower.contains("d3d11") || lower.contains("d3d9") -> "dxvk"
                else -> "mesa"
            }
            val file = SOURCE_FILE.find(line)?.groupValues?.get(1).orEmpty()
            return Hit(85, i, component, "device_lost", if (file.isNotEmpty()) file else "VK_ERROR_DEVICE_LOST", file)
        }

        WINEDBG_UNHANDLED.find(line)?.let { m -> return parseWineException(lines, i, m.groupValues[1], 82) }
        WINE_UNHANDLED.find(line)?.let { m -> return parseWineException(lines, i, m.groupValues[1], 80) }

        WINE_STUB.find(line)?.let { m ->
            val (dll, fn) = splitDllFunction(m.groupValues[1])
            return Hit(75, i, "wine", "unimplemented", "$dll.$fn", dll)
        }
        UNIMPLEMENTED_CALLED.find(line)?.let { m ->
            val (dll, fn) = splitDllFunction(m.groupValues[1])
            return Hit(74, i, "wine", "unimplemented", "$dll.$fn", dll)
        }

        if (lower.contains("fex") || lower.contains("box64")) {
            SIGNAL.find(line)?.let { m ->
                val comp = if (lower.contains("box64")) "box64" else "fex"
                return Hit(70, i, comp, "signal", m.groupValues[1])
            }
        }

        IMPORT_FAILED.find(line)?.let { m ->
            val dll = m.groupValues[1].trim()
            if (!dll.equals("ntdll.dll", ignoreCase = true)) {
                return Hit(65, i, "wine", "missing_dll", dll.lowercase(Locale.ROOT), dll.lowercase(Locale.ROOT))
            }
        }
        MODULE_NOT_FOUND.find(line)?.let { m ->
            val dll = m.groupValues[1].trim()
            if (!dll.equals("ntdll.dll", ignoreCase = true)) {
                return Hit(63, i, "wine", "missing_dll", dll.lowercase(Locale.ROOT), dll.lowercase(Locale.ROOT))
            }
        }

        if (WINESERVER_LOST.containsMatchIn(line)) {
            return Hit(60, i, "wine", "wineserver_lost", "wineserver_lost")
        }

        DXVK_ERROR.find(line)?.let { m ->
            return Hit(55, i, "dxvk", "error", normalizeCode(m.groupValues[1]))
        }
        VKD3D_ERR.find(line)?.let { m ->
            return Hit(55, i, "vkd3d", "error", normalizeCode(m.groupValues[2]))
        }
        MESA_ERROR.find(line)?.let { m ->
            return Hit(55, i, "mesa", "error", normalizeCode(m.groupValues[1]))
        }

        if (MEDIA_ERROR.containsMatchIn(line)) {
            return Hit(50, i, "media", "decoder_error", normalizeCode(line))
        }

        return null
    }

    private fun parseWineException(lines: List<String>, startIdx: Int, desc: String, priority: Int): Hit {
        val descLower = desc.lowercase(Locale.ROOT)
        var code = DESC_CODES.firstOrNull { descLower.contains(it.first) }?.second
            ?: EXCEPTION_CODE.find(desc)?.groupValues?.get(1)?.lowercase(Locale.ROOT)
            ?: normalizeCode(desc)

        val frames = ArrayList<String>(MAX_FRAMES)
        val extra = ArrayList<Int>()
        var primaryModule = ""
        var inBacktrace = false
        val end = minOf(lines.size, startIdx + EXCEPTION_SCAN_LINES)

        for (j in (startIdx + 1) until end) {
            val l = lines[j]
            if (!inBacktrace) {
                EXCEPTION_CODE.find(l)?.let { m ->
                    if (code.length != 8) code = m.groupValues[1].lowercase(Locale.ROOT)
                }
                if (BACKTRACE.containsMatchIn(l)) {
                    inBacktrace = true
                    extra.add(j)
                }
                continue
            }
            val fm = FRAME.find(l) ?: break
            val body = fm.groupValues[2].trim()
            val mod = FRAME_MODULE.find(body)?.groupValues?.get(1)?.lowercase(Locale.ROOT).orEmpty()
            val sym = FRAME_SYMBOL.find(body)?.groupValues?.get(1).orEmpty()
            val label = when {
                mod.isNotEmpty() && sym.isNotEmpty() -> "$mod:$sym"
                mod.isNotEmpty() -> mod
                sym.isNotEmpty() -> sym
                else -> normalizeLine(body).take(48)
            }
            if (primaryModule.isEmpty() && mod.isNotEmpty()) {
                primaryModule = mod
            }
            if (frames.size < MAX_FRAMES && label.isNotEmpty()) {
                frames.add(label)
                extra.add(j)
            }
            if (frames.size >= MAX_FRAMES) break
        }

        val stem = primaryModule.removeSuffix(".dll").removeSuffix(".so").removeSuffix(".exe")
        val component = when {
            stem in FEX_MODULES -> "fex"
            stem in DXVK_MODULES -> "dxvk"
            stem in VKD3D_MODULES -> "vkd3d"
            else -> "wine"
        }
        return Hit(priority, startIdx, component, "exception", code, primaryModule, frames, extra)
    }

    private fun splitDllFunction(raw: String): Pair<String, String> {
        val clean = raw.trim().trimEnd(',', ';', ')')
        val dot = clean.lastIndexOf('.')
        return if (dot > 0 && dot < clean.length - 1) {
            clean.substring(0, dot).lowercase(Locale.ROOT) to clean.substring(dot + 1)
        } else {
            clean.lowercase(Locale.ROOT) to ""
        }
    }

    private fun componentForPath(path: String): String {
        val lower = path.lowercase(Locale.ROOT)
        return when {
            lower.contains("fex") -> "fex"
            lower.contains("box64") -> "box64"
            lower.contains("vkd3d") -> "vkd3d"
            lower.contains("dxvk") -> "dxvk"
            lower.contains("mesa") || lower.contains("freedreno") || lower.contains("turnip") -> "mesa"
            else -> "wine"
        }
    }

    private fun compactHexBytes(raw: String): String =
        raw.trim().split(Regex("[\\s,]+")).filter { it.isNotEmpty() }.joinToString(" ") { it.uppercase(Locale.ROOT) }

    private fun normalizeCode(raw: String): String =
        DIGITS.replace(normalizeLine(raw), "#").trim().take(MAX_CODE_CHARS)

    private fun build(
        component: String,
        kind: String,
        code: String,
        module: String,
        frames: List<String>,
        sample: List<String>,
    ): Fingerprint {
        val c = code.take(MAX_CODE_CHARS)
        val m = module.take(MAX_MODULE_CHARS)
        val f = frames.take(MAX_FRAMES).map { it.take(MAX_FRAME_CHARS) }
        val hash = sha256Hex("$component|$kind|$c|$m|${f.joinToString(",")}").take(16)
        return Fingerprint(
            component = component,
            kind = kind,
            code = c,
            module = m,
            frames = f,
            sample = sample,
            hash = hash,
        )
    }

    private fun sha256Hex(input: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(StandardCharsets.UTF_8))
        val sb = StringBuilder(bytes.size * 2)
        for (b in bytes) {
            sb.append(Character.forDigit((b.toInt() ushr 4) and 0xF, 16))
            sb.append(Character.forDigit(b.toInt() and 0xF, 16))
        }
        return sb.toString()
    }
}
