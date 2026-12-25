package com.winlator.cmod.core

import android.content.Context
import com.winlator.cmod.container.Container
import com.winlator.cmod.container.Shortcut
import com.winlator.cmod.contents.ContentProfile
import com.winlator.cmod.contents.ContentsManager

/**
 * Migrates legacy DXVK 2.3.1 / VKD3D 2.14.1 variant strings (e.g. 2.3.1, 2.3.1-gplasync,
 * 2.3.1-arm64ec-gplasync) that are no longer bundled or available upstream. Locally installed
 * copies are always preserved for users who deliberately keep them.
 */
object PrismRetiredComponents {
    private val RETIRED_DXVK_231_REGEX = Regex("""(?<![0-9.])2\.3\.1(?![0-9])""")
    private val RETIRED_VKD3D_2141_REGEX = Regex("""(?<![0-9.])2\.14\.1(?![0-9])""")

    @JvmStatic
    fun isRetiredDxvkVersion(version: String?): Boolean {
        if (version.isNullOrBlank()) return false
        return RETIRED_DXVK_231_REGEX.containsMatchIn(version.trim())
    }

    @JvmStatic
    fun isRetiredVkd3dVersion(version: String?): Boolean {
        if (version.isNullOrBlank()) return false
        return RETIRED_VKD3D_2141_REGEX.containsMatchIn(version.trim())
    }

    @JvmStatic
    fun isDxvkInstalledLocally(context: Context?, version: String): Boolean {
        val v = version.trim()
        if (context == null || v.isEmpty()) return false
        return runCatching {
            val mgr = ContentsManager(context.applicationContext)
            mgr.syncContents()
            val exact = mgr.getProfileByEntryName("dxvk-$v")
            if (exact != null && hasInstallFiles(context, exact)) return true
            val key = ContentsManager.normalizeVersionKey(v, ContentProfile.ContentType.CONTENT_TYPE_DXVK)
            mgr.getInstalledProfiles(ContentProfile.ContentType.CONTENT_TYPE_DXVK).any { profile ->
                val verName = profile.verName?.trim().orEmpty()
                verName.isNotEmpty() &&
                    ContentsManager.normalizeVersionKey(verName, ContentProfile.ContentType.CONTENT_TYPE_DXVK) == key &&
                    hasInstallFiles(context, profile)
            }
        }.getOrDefault(false)
    }

    @JvmStatic
    fun isVkd3dInstalledLocally(context: Context?, version: String): Boolean {
        val v = version.trim()
        if (context == null || v.isEmpty()) return false
        return runCatching {
            val mgr = ContentsManager(context.applicationContext)
            mgr.syncContents()
            val exact = mgr.getProfileByEntryName("vkd3d-$v")
            if (exact != null && hasInstallFiles(context, exact)) return true
            val key = ContentsManager.normalizeVersionKey(v, ContentProfile.ContentType.CONTENT_TYPE_VKD3D)
            mgr.getInstalledProfiles(ContentProfile.ContentType.CONTENT_TYPE_VKD3D).any { profile ->
                val verName = profile.verName?.trim().orEmpty()
                verName.isNotEmpty() &&
                    ContentsManager.normalizeVersionKey(verName, ContentProfile.ContentType.CONTENT_TYPE_VKD3D) == key &&
                    hasInstallFiles(context, profile)
            }
        }.getOrDefault(false)
    }

    private fun hasInstallFiles(context: Context, profile: ContentProfile): Boolean {
        val files = profile.fileList ?: return false
        if (files.isEmpty()) return false
        return files.all { file ->
            val source = file.source?.trim().orEmpty()
            source.isNotEmpty() &&
                ContentsManager.getSourceFile(context.applicationContext, profile, source).exists()
        }
    }

    @JvmStatic
    fun sanitizeDxvkVersion(context: Context?, version: String): String {
        val v = version.trim()
        if (!isRetiredDxvkVersion(v)) return v
        return if (isDxvkInstalledLocally(context, v)) v else DefaultVersion.DXVK
    }

    @JvmStatic
    fun sanitizeVkd3dVersion(context: Context?, version: String): String {
        val v = version.trim()
        if (!isRetiredVkd3dVersion(v)) return v
        return if (isVkd3dInstalledLocally(context, v)) v else "3.2"
    }

    @JvmStatic
    fun sanitizeDxWrapperConfig(context: Context?, rawConfig: String?): String {
        val raw = rawConfig.orEmpty()
        if (raw.isBlank()) return raw
        val cfg = KeyValueSet(raw)
        var changed = false
        val currentDxvk = cfg.get("version").trim()
        val fixedDxvk = sanitizeDxvkVersion(context, currentDxvk)
        if (fixedDxvk != currentDxvk) {
            cfg.put("version", fixedDxvk)
            cfg.put("async", "0")
            cfg.put("asyncCache", "0")
            changed = true
        }
        val currentVkd3d = cfg.get("vkd3dVersion").trim()
        val fixedVkd3d = sanitizeVkd3dVersion(context, currentVkd3d)
        if (fixedVkd3d != currentVkd3d) {
            cfg.put("vkd3dVersion", fixedVkd3d)
            changed = true
        }
        return if (changed) cfg.toString() else raw
    }

    @JvmStatic
    fun sanitizeShortcutDxConfig(context: Context?, shortcut: Shortcut?): Boolean {
        if (shortcut == null) return false
        val raw = shortcut.getExtra("dxwrapperConfig", null) ?: return false
        if (raw.isBlank()) return false
        val fixed = sanitizeDxWrapperConfig(context, raw)
        if (fixed == raw) return false
        shortcut.putExtra("dxwrapperConfig", fixed)
        shortcut.saveData()
        return true
    }

    @JvmStatic
    fun sanitizeContainerDxConfig(context: Context?, container: Container?): Boolean {
        if (container == null) return false
        val raw = container.dxWrapperConfig ?: return false
        if (raw.isBlank()) return false
        val fixed = sanitizeDxWrapperConfig(context, raw)
        if (fixed == raw) return false
        container.setDXWrapperConfig(fixed)
        container.saveData()
        return true
    }
}
