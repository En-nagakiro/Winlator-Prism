package com.winlator.cmod.core.model

import com.winlator.cmod.core.ShortcutNames

/**
 * Pure-JVM codec for Winlator/Prism `*.desktop` shortcut files.
 *
 * Preserves `[Desktop Entry]`, `[Extra Data]`, `gameSettingsSnapshot=1`,
 * and any trailing `container_id:<id>` line, while guarding against overwriting
 * valid desktop entries with empty headers.
 */
object ShortcutDesktopCodec {

    @JvmStatic
    @JvmOverloads
    fun decode(content: String, desktopFilePath: String = ""): ShortcutOverrideSpec {
        var section = ""
        var execArgs = ""
        var desktopName = ""
        var iconName = ""
        var wmClass = ""
        var containerIdLine: String? = null
        val desktopEntryLines = ArrayList<String>()
        val overrides = LinkedHashMap<String, String>()

        for (rawLine in content.lineSequence()) {
            val cleanRaw = rawLine.trimEnd('\r')
            if (cleanRaw.startsWith("container_id:")) {
                if (containerIdLine == null) containerIdLine = cleanRaw
            }
            val line = cleanRaw.trim()
            if (line.isEmpty() || line.startsWith("#")) continue
            if (line.startsWith("[")) {
                val endIdx = line.indexOf(']')
                if (endIdx > 1) section = line.substring(1, endIdx)
                continue
            }

            if (section == "Desktop Entry" && !cleanRaw.startsWith("container_id:")) {
                desktopEntryLines.add(cleanRaw)
            }
            val eq = line.indexOf('=')
            if (eq == -1) continue
            val key = line.substring(0, eq)
            val value = line.substring(eq + 1)

            when (section) {
                "Desktop Entry" -> when (key) {
                    "Exec" -> execArgs = value
                    "Name" -> desktopName = value
                    "Icon" -> iconName = value
                    "StartupWMClass" -> wmClass = value
                }
                "Extra Data" -> overrides[key] = value
            }
        }

        // Migrate legacy video decoder keys embedded inside shortcut wincomponents/dxcomponents
        val legacyComponents = overrides["wincomponents"] ?: overrides["dxcomponents"]
        if (!legacyComponents.isNullOrEmpty()) {
            val dec = ContainerJsonCodec.extractKeyFromCsvOrEnv(legacyComponents, "builtinDecoder", false)
            val sw = ContainerJsonCodec.extractKeyFromCsvOrEnv(legacyComponents, "softwareDecoding", false)
            if (dec != null && !overrides.containsKey("builtinDecoder")) {
                overrides["builtinDecoder"] = VideoConfig.normalizeDecoder(dec)
            }
            if (sw != null && !overrides.containsKey("softwareDecoding")) {
                overrides["softwareDecoding"] = if (sw == "1" || sw.equals("true", ignoreCase = true)) "1" else "0"
            }
        }
        if (overrides.containsKey("dxcomponents") && !overrides.containsKey("wincomponents")) {
            overrides["wincomponents"] = overrides.remove("dxcomponents")!!
        }
        overrides["dxwrapper"]?.let {
            overrides["dxwrapper"] = DxWrapperConfig.normalizeLegacyWrapper(it)
        }
        overrides["graphicsDriver"]?.let {
            overrides["graphicsDriver"] = GraphicsConfig.normalizeLegacyDriver(it)
        }

        val targetPath = if (execArgs.contains("wine ")) {
            unescapeDesktopPath(execArgs.substring(execArgs.lastIndexOf("wine ") + 4))
        } else {
            execArgs
        }

        val basename = basenameWithoutExt(desktopFilePath)
        val resolvedName = if (basename.isNotEmpty()) {
            ShortcutNames.resolve(
                basename,
                desktopName,
                overrides.containsKey("gogGameId") || overrides.containsKey("ludashiStore"),
                overrides["storeDisplayName"] ?: "",
            )
        } else {
            desktopName
        }

        return ShortcutOverrideSpec(
            desktopFilePath = desktopFilePath,
            name = resolvedName,
            targetPath = targetPath,
            iconName = iconName,
            wmClass = wmClass,
            isSnapshotted = overrides[ShortcutOverrideSpec.SETTINGS_SNAPSHOT_KEY] == "1",
            overrides = overrides,
            desktopEntryLines = desktopEntryLines,
            containerIdLine = containerIdLine,
        )
    }

    @JvmStatic
    fun encode(spec: ShortcutOverrideSpec): String {
        val headerLines = if (spec.desktopEntryLines.any {
                val t = it.trim()
                t.startsWith("Exec=") || t.startsWith("Name=")
            }
        ) {
            spec.desktopEntryLines
        } else {
            buildFallbackDesktopEntryLines(spec)
        }

        val sb = StringBuilder("[Desktop Entry]\n")
        for (line in headerLines) {
            sb.append(line).append('\n')
        }

        if (spec.overrides.isNotEmpty()) {
            sb.append("\n[Extra Data]\n")
            for ((k, v) in spec.overrides) {
                sb.append(k).append('=').append(v).append('\n')
            }
        }

        val cidLine = spec.containerIdLine
        if (!cidLine.isNullOrEmpty()) {
            sb.append(cidLine).append('\n')
        }
        return sb.toString()
    }

    private fun buildFallbackDesktopEntryLines(spec: ShortcutOverrideSpec): List<String> {
        val lines = ArrayList<String>()
        if (spec.name.isNotEmpty()) lines.add("Name=${spec.name}")
        if (spec.targetPath.isNotEmpty()) lines.add("Exec=env WINEPREFIX=\"/home/xuser/.wine\" wine ${escapeDesktopPath(spec.targetPath)}")
        if (spec.iconName.isNotEmpty()) lines.add("Icon=${spec.iconName}")
        if (spec.wmClass.isNotEmpty()) lines.add("StartupWMClass=${spec.wmClass}")
        return lines
    }

    private fun basenameWithoutExt(path: String): String {
        if (path.isEmpty()) return ""
        val sep = maxOf(path.lastIndexOf('/'), path.lastIndexOf('\\'))
        val file = if (sep >= 0) path.substring(sep + 1) else path
        val dot = file.lastIndexOf('.')
        return if (dot > 0) file.substring(0, dot) else file
    }

    private fun unescapeDesktopPath(value: String): String =
        value.trim().replace("\\ ", " ")

    private fun escapeDesktopPath(value: String): String =
        value.replace(" ", "\\ ")
}
