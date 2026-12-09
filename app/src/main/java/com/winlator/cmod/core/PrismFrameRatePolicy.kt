package com.winlator.cmod.core

import com.winlator.cmod.container.Container
import com.winlator.cmod.container.Shortcut

/**
 * Single source of truth for resolving and persisting the unified frame-rate cap
 * across external container/shortcut settings (`dxwrapperConfig["framerate"]`),
 * in-game sidebar controls (`nativeFpsLimit`), presets, and legacy extras
 * (`nativeFpsLimiterEnabled`, `graphicsFpsPreset`).
 */
object PrismFrameRatePolicy {
    const val EXTRA_LIMIT = "nativeFpsLimit"
    const val EXTRA_LEGACY_ENABLED = "nativeFpsLimiterEnabled"
    const val EXTRA_LEGACY_PRESET = "graphicsFpsPreset"
    const val EXTRA_DXWRAPPER_CONFIG = "dxwrapperConfig"
    const val KEY_FRAMERATE = "framerate"
    const val MAX_FPS_LIMIT = 1000

    private val LEGACY_PRESET_VALUES = intArrayOf(0, 30, 60, 90, 120)

    data class TargetFpsInputs(
        val nativeFpsLimit: String? = null,
        val nativeFpsLimiterEnabled: String? = null,
        val legacyGraphicsFpsPreset: String? = null,
        val dxwrapperConfig: String? = null
    )

    @JvmStatic
    fun clampFpsLimit(fps: Int): Int = fps.coerceIn(0, MAX_FPS_LIMIT)

    @JvmStatic
    fun parseFpsLimit(raw: String?): Int {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return 0
        val parsed = trimmed.toIntOrNull() ?: return 0
        return clampFpsLimit(parsed)
    }

    @JvmStatic
    fun parseLegacyPreset(raw: String?): Int {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return 0
        val index = trimmed.toIntOrNull() ?: return 0
        return if (index in LEGACY_PRESET_VALUES.indices) LEGACY_PRESET_VALUES[index] else 0
    }

    @JvmStatic
    fun parseDxWrapperFramerate(dxwrapperConfig: String?): Int? {
        if (dxwrapperConfig.isNullOrBlank()) return null
        val raw = KeyValueSet(dxwrapperConfig).get(KEY_FRAMERATE).trim()
        if (raw.isEmpty()) return null
        return parseFpsLimit(raw)
    }

    @JvmStatic
    fun withDxWrapperFramerate(dxwrapperConfig: String?, fpsLimit: Int): String {
        val clamped = clampFpsLimit(fpsLimit)
        val base = dxwrapperConfig?.takeIf { it.isNotBlank() } ?: Container.DEFAULT_DXWRAPPERCONFIG
        val set = KeyValueSet(base)
        set.put(KEY_FRAMERATE, clamped.toString())
        return set.toString()
    }

    @JvmStatic
    fun fromContainer(container: Container?): TargetFpsInputs? {
        if (container == null) return null
        return TargetFpsInputs(
            nativeFpsLimit = container.getExtra(EXTRA_LIMIT, ""),
            nativeFpsLimiterEnabled = container.getExtra(EXTRA_LEGACY_ENABLED, ""),
            legacyGraphicsFpsPreset = container.getExtra(EXTRA_LEGACY_PRESET, ""),
            dxwrapperConfig = container.dxWrapperConfig
        )
    }

    @JvmStatic
    fun fromShortcut(shortcut: Shortcut?): TargetFpsInputs? {
        if (shortcut == null) return null
        return TargetFpsInputs(
            nativeFpsLimit = shortcut.getExtra(EXTRA_LIMIT, ""),
            nativeFpsLimiterEnabled = shortcut.getExtra(EXTRA_LEGACY_ENABLED, ""),
            legacyGraphicsFpsPreset = shortcut.getExtra(EXTRA_LEGACY_PRESET, ""),
            dxwrapperConfig = shortcut.getExtra(EXTRA_DXWRAPPER_CONFIG, "")
        )
    }

    private fun resolveExplicitNativeFps(inputs: TargetFpsInputs?): Int? {
        if (inputs == null) return null
        if (inputs.nativeFpsLimiterEnabled?.trim() == "0") return 0
        val explicit = inputs.nativeFpsLimit?.trim().orEmpty()
        if (explicit.isNotEmpty()) return parseFpsLimit(explicit)
        val legacyFps = parseLegacyPreset(inputs.legacyGraphicsFpsPreset)
        if (legacyFps > 0) return legacyFps
        return null
    }

    /**
     * Resolves the effective FPS cap for a launch or editor session.
     *
     * Precedence:
     * 1. Explicit `nativeFpsLimit` (including `"0"` for explicit Off) or legacy non-zero
     *    `graphicsFpsPreset` / `nativeFpsLimiterEnabled="0"` on the shortcut.
     * 2. Pre-existing `dxwrapperConfig["framerate"]` on the shortcut (reconciling legacy
     *    shortcuts where FPS was only configured outside, while avoiding a stale copied
     *    `framerate=0` overriding an explicit container sidebar `nativeFpsLimit`).
     * 3. Explicit `nativeFpsLimit` / legacy sidebar extra on the container.
     * 4. `dxwrapperConfig["framerate"]` on the container.
     * 5. `0` (Unlimited) when neither target defines any FPS setting.
     */
    @JvmStatic
    fun resolveEffectiveFpsLimit(container: TargetFpsInputs?, shortcut: TargetFpsInputs?): Int {
        if (shortcut != null) {
            resolveExplicitNativeFps(shortcut)?.let { return it }
            val shortcutWrapperFps = parseDxWrapperFramerate(shortcut.dxwrapperConfig)
            if (shortcutWrapperFps != null) {
                if (shortcutWrapperFps > 0) return shortcutWrapperFps
                val containerNative = resolveExplicitNativeFps(container)
                val containerWrapperFps = parseDxWrapperFramerate(container?.dxwrapperConfig)
                if (containerNative != null && (containerWrapperFps == null || containerWrapperFps == 0)) {
                    return containerNative
                }
                return 0
            }
        }
        resolveExplicitNativeFps(container)?.let { return it }
        return parseDxWrapperFramerate(container?.dxwrapperConfig) ?: 0
    }

    @JvmStatic
    fun resolveContainerFpsLimit(container: Container?): Int =
        resolveEffectiveFpsLimit(fromContainer(container), null)

    @JvmStatic
    fun resolveEffectiveFpsLimit(container: Container?, shortcut: Shortcut?): Int =
        resolveEffectiveFpsLimit(fromContainer(container), fromShortcut(shortcut))

    @JvmStatic
    @JvmOverloads
    fun writeContainerFpsLimit(container: Container?, fpsLimit: Int, save: Boolean = false) {
        if (container == null) return
        val clamped = clampFpsLimit(fpsLimit)
        container.setDXWrapperConfig(withDxWrapperFramerate(container.dxWrapperConfig, clamped))
        container.putExtra(EXTRA_LIMIT, clamped.toString())
        container.putExtra(EXTRA_LEGACY_ENABLED, null)
        container.putExtra(EXTRA_LEGACY_PRESET, null)
        if (save) container.saveData()
    }

    @JvmStatic
    @JvmOverloads
    fun writeShortcutFpsLimit(shortcut: Shortcut?, fpsLimit: Int, save: Boolean = false) {
        if (shortcut == null) return
        val clamped = clampFpsLimit(fpsLimit)
        val baseConfig = shortcut.getExtra(EXTRA_DXWRAPPER_CONFIG, "")
            .ifBlank { shortcut.container?.dxWrapperConfig.orEmpty() }
            .ifBlank { Container.DEFAULT_DXWRAPPERCONFIG }
        shortcut.putExtra(EXTRA_DXWRAPPER_CONFIG, withDxWrapperFramerate(baseConfig, clamped))
        shortcut.putExtra(EXTRA_LIMIT, clamped.toString())
        shortcut.putExtra(EXTRA_LEGACY_ENABLED, null)
        shortcut.putExtra(EXTRA_LEGACY_PRESET, null)
        if (save) shortcut.saveData()
    }

    @JvmStatic
    @JvmOverloads
    fun writeActiveTargetFpsLimit(
        container: Container?,
        shortcut: Shortcut?,
        fpsLimit: Int,
        save: Boolean = true
    ) {
        if (shortcut != null) {
            writeShortcutFpsLimit(shortcut, fpsLimit, save)
        } else {
            writeContainerFpsLimit(container, fpsLimit, save)
        }
    }
}
