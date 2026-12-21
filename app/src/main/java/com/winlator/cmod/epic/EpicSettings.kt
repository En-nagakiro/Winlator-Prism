package com.winlator.cmod.epic

import android.content.Context
import java.io.File

/** Settings for the experimental Epic Games integration. */
object EpicSettings {
    private const val PREFS = "epic-settings"

    fun enabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, 0).getBoolean("enabled", true)

    fun setEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS, 0).edit().putBoolean("enabled", enabled).commit()
        if (!enabled) EpicSession.shutdown(context)
    }

    fun experimentalNoticeAccepted(context: Context): Boolean =
        context.getSharedPreferences(PREFS, 0).getBoolean("experimental-notice-accepted", false)

    fun setExperimentalNoticeAccepted(context: Context) {
        context.getSharedPreferences(PREFS, 0).edit().putBoolean("experimental-notice-accepted", true).apply()
    }

    fun root(context: Context): File =
        context.getSharedPreferences(PREFS, 0).getString("download-root", null)
            ?.let(::File) ?: File(context.filesDir, "epic-library/common")

    fun setRoot(context: Context, directory: File?) {
        check(!EpicSession.downloading) { "Pause the Epic download before changing the folder" }
        if (directory == null) {
            context.getSharedPreferences(PREFS, 0).edit().remove("download-root").apply()
            return
        }
        require(directory.isAbsolute) { "Choose an absolute filesystem path" }
        val base = directory.canonicalFile
        val root = (if (base.name == "PrismEpic") base else File(base, "PrismEpic")).apply {
            check(mkdirs() || isDirectory) { "Cannot create Epic library folder" }
        }
        val probe = File.createTempFile(".prism-epic-write-", ".tmp", root)
        try {
            probe.writeText("Epic library")
        } finally {
            probe.delete()
        }
        context.getSharedPreferences(PREFS, 0).edit().putString("download-root", root.path).apply()
    }

    fun downloadDirectory(context: Context, appName: String): File {
        val safe = appName.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "game" }
        val target = File(root(context), safe).canonicalFile
        require(target.parentFile == root(context).canonicalFile) { "Unsafe Epic download directory" }
        return target
    }

    fun setLibraryAdded(context: Context, appName: String, added: Boolean) {
        context.getSharedPreferences(PREFS, 0).edit().putBoolean("library-added-$appName", added).apply()
    }

    fun libraryAdded(context: Context, appName: String): Boolean =
        context.getSharedPreferences(PREFS, 0).getBoolean("library-added-$appName", false)

    fun favorite(context: Context, appName: String): Boolean =
        context.getSharedPreferences(PREFS, 0).getBoolean("favorite-$appName", false)

    fun installOptions(context: Context, appName: String): EpicInstallOptions {
        val prefs = context.getSharedPreferences(PREFS, 0)
        fun values(name: String): Set<String> =
            prefs.getStringSet("$name-$appName", emptySet())?.toSet().orEmpty()
        return EpicInstallOptions(
            installTags = values("install-tags"),
            includePrefixes = values("include-prefixes").toList().sorted(),
            excludePrefixes = values("exclude-prefixes").toList().sorted()
        )
    }

    fun setInstallOptions(context: Context, appName: String, options: EpicInstallOptions) {
        context.getSharedPreferences(PREFS, 0).edit()
            .putStringSet("install-tags-$appName", options.installTags.toSet())
            .putStringSet("include-prefixes-$appName", options.includePrefixes.toSet())
            .putStringSet("exclude-prefixes-$appName", options.excludePrefixes.toSet())
            .apply()
    }
}
