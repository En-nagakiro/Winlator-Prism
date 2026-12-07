package com.winlator.cmod.core.model

/**
 * Immutable parsed representation of a Winlator/Prism `*.desktop` shortcut file.
 * Preserves `[Desktop Entry]` lines, `[Extra Data]` overrides, `gameSettingsSnapshot`,
 * and any trailing `container_id:<id>` line for external frontend compatibility.
 */
data class ShortcutOverrideSpec(
    val desktopFilePath: String = "",
    val name: String = "",
    val targetPath: String = "",
    val iconName: String = "",
    val wmClass: String = "",
    val isSnapshotted: Boolean = false,
    val overrides: Map<String, String> = emptyMap(),
    val desktopEntryLines: List<String> = emptyList(),
    val containerIdLine: String? = null,
) {
    fun getExtra(key: String, fallback: String = ""): String = overrides[key] ?: fallback

    fun getExtraOrNull(key: String): String? = overrides[key]

    fun withExtra(key: String, value: String?): ShortcutOverrideSpec {
        val next = LinkedHashMap(overrides)
        if (value == null) next.remove(key) else next[key] = value
        return copy(
            overrides = next,
            isSnapshotted = next[SETTINGS_SNAPSHOT_KEY] == "1",
        )
    }

    companion object {
        const val SETTINGS_SNAPSHOT_KEY = "gameSettingsSnapshot"
    }
}
