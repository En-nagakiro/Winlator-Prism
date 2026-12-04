package com.winlator.cmod.ui.settings

internal enum class DxvkAsyncMode { NONE, ASYNC, GPL_ASYNC }

internal fun dxvkAsyncMode(version: String): DxvkAsyncMode = when {
    version.contains("gplasync", ignoreCase = true) -> DxvkAsyncMode.GPL_ASYNC
    version.contains("async", ignoreCase = true) -> DxvkAsyncMode.ASYNC
    else -> DxvkAsyncMode.NONE
}

internal fun envValue(raw: String, key: String): String? = raw
    .split(' ')
    .firstOrNull { it.startsWith("$key=") }
    ?.substringAfter('=')

internal fun envPut(raw: String, key: String, value: String?): String {
    val prefix = "$key="
    val items = raw.split(' ').filter(String::isNotBlank).filterNot { it.startsWith(prefix) }.toMutableList()
    if (!value.isNullOrBlank()) items.add("$key=${value.replace(" ", "")}")
    return items.joinToString(" ")
}

internal fun envTokens(raw: String, key: String): List<String> {
    val value = envValue(raw, key) ?: return emptyList()
    val unique = linkedMapOf<String, String>()
    value.split(',').forEach { token ->
        val cleaned = token.trim()
        if (cleaned.isNotEmpty()) unique.putIfAbsent(cleaned.lowercase(), cleaned)
    }
    return unique.values.toList()
}

internal fun envHasToken(raw: String, key: String, token: String): Boolean =
    envTokens(raw, key).any { it.equals(token.trim(), ignoreCase = true) }

internal fun envMergeTokens(
    raw: String,
    key: String,
    add: Collection<String> = emptyList(),
    remove: Collection<String> = emptyList()
): String {
    val removeSet = remove.map { it.trim().lowercase() }.filter(String::isNotEmpty).toSet()
    val merged = linkedMapOf<String, String>()
    envTokens(raw, key).forEach { token ->
        val lower = token.lowercase()
        if (lower !in removeSet) merged.putIfAbsent(lower, token)
    }
    add.forEach { token ->
        val cleaned = token.trim().replace(" ", "")
        if (cleaned.isNotEmpty()) {
            val lower = cleaned.lowercase()
            if (lower !in removeSet) merged.putIfAbsent(lower, cleaned)
        }
    }
    return envPut(raw, key, merged.values.joinToString(",").ifEmpty { null })
}

internal fun envMergeTuDebug(
    raw: String,
    add: Collection<String> = emptyList(),
    remove: Collection<String> = emptyList()
): String = envMergeTokens(raw, "TU_DEBUG", add = add, remove = remove)

internal fun resolveTuRenderingMode(raw: String): String = when {
    envValue(raw, "TU_AUTOTUNE_ALGO").equals("profiled", ignoreCase = true) -> "Autotuner Profiled"
    envHasToken(raw, "TU_DEBUG", "gmem") -> "Gmem"
    envHasToken(raw, "TU_DEBUG", "sysmem") -> "Sysmem"
    else -> "None"
}

internal fun applyTuRenderingMode(raw: String, mode: String): String {
    var next = envPut(raw, "TU_AUTOTUNE_ALGO", null)
    next = when (mode) {
        "Sysmem" -> envMergeTuDebug(next, add = listOf("sysmem"), remove = listOf("gmem"))
        "Gmem" -> envMergeTuDebug(next, add = listOf("gmem"), remove = listOf("sysmem"))
        "Autotuner Profiled" -> envPut(
            envMergeTuDebug(next, remove = listOf("sysmem", "gmem")),
            "TU_AUTOTUNE_ALGO",
            "profiled"
        )
        else -> envMergeTuDebug(next, remove = listOf("sysmem", "gmem"))
    }
    return next
}

internal fun isVmFingerprintHidden(raw: String): Boolean =
    envHasToken(raw, "TU_DEBUG", "deck_emu") && envValue(raw, "FEX_HIDEHYPERVISORBIT") == "1"

internal fun applyHideVmFingerprint(raw: String, enabled: Boolean): String = if (enabled) {
    envPut(envMergeTuDebug(raw, add = listOf("deck_emu")), "FEX_HIDEHYPERVISORBIT", "1")
} else {
    envPut(envMergeTuDebug(raw, remove = listOf("deck_emu")), "FEX_HIDEHYPERVISORBIT", null)
}

internal fun cleanContainerEnvironment(raw: String): String {
    if (raw.isBlank()) return ""
    val cleaned = mutableListOf<String>()
    val seenTuTokens = linkedMapOf<String, String>()
    var tuIndex = -1
    for (entry in raw.split(' ')) {
        val trimmed = entry.trim()
        if (trimmed.isEmpty()) continue
        val eq = trimmed.indexOf('=')
        if (eq <= 0) continue
        val key = trimmed.substring(0, eq)
        val value = trimmed.substring(eq + 1)
        if (key == "TU_DEBUG") {
            if (tuIndex == -1) {
                tuIndex = cleaned.size
                cleaned.add("")
            }
            value.split(',').forEach { token ->
                val t = token.trim()
                if (t.isNotEmpty()) seenTuTokens.putIfAbsent(t.lowercase(), t)
            }
        } else {
            cleaned.add("$key=$value")
        }
    }
    if (tuIndex != -1) {
        if (seenTuTokens.isEmpty()) {
            cleaned.removeAt(tuIndex)
        } else {
            cleaned[tuIndex] = "TU_DEBUG=${seenTuTokens.values.joinToString(",")}"
        }
    }
    return cleaned.joinToString(" ")
}

internal fun initialCpuSelection(configured: String?, cpuCount: Int, fallback: String): List<Boolean> {
    val count = cpuCount.coerceAtLeast(1)
    val raw = configured?.takeIf { it.isNotBlank() } ?: fallback
    val set = raw.split(',').map(String::trim).filter(String::isNotEmpty).toSet()
    return List(count) { set.isEmpty() || it.toString() in set }
}

internal fun defaultNewContainerDxWrapperConfig(
    baseConfig: String,
    defaultFrameRate: Int = 60,
    dxvkVersionOverride: String? = null
): String {
    var result = writeConfig(baseConfig, "framerate", defaultFrameRate.coerceAtLeast(0).toString(), ',')
    if (!dxvkVersionOverride.isNullOrBlank()) {
        result = writeConfig(result, "version", dxvkVersionOverride, ',')
    }
    return result
}

internal fun isTurnipDriver(version: String): Boolean {
    val value = version.lowercase()
    return value.contains("turnip") || value.startsWith("tu-") || value.startsWith("mesa-turnip")
}
