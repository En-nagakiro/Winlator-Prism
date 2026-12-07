package com.winlator.cmod.core

object PrismPaths {
    const val DEFAULT_WINE_DEBUG_CHANNELS = "warn,err,fixme"
    const val WINLATOR_DIR_NAME = "Winlator"
    const val SHORTCUTS_DIR_NAME = "Shortcuts"

    @Volatile
    private var externalStorageRoot: String = "/storage/emulated/0"

    @JvmStatic
    fun setExternalStorageRoot(root: String?) {
        if (!root.isNullOrBlank()) {
            externalStorageRoot = root.trimEnd('/', '\\')
        }
    }

    @JvmStatic
    fun defaultWinlatorPath(): String = defaultWinlatorPath(externalStorageRoot)

    @JvmStatic
    fun defaultWinlatorPath(externalRoot: String): String =
        "${externalRoot.trimEnd('/', '\\')}/$WINLATOR_DIR_NAME"

    @JvmStatic
    fun defaultShortcutExportPath(): String = defaultShortcutExportPath(externalStorageRoot)

    @JvmStatic
    fun defaultShortcutExportPath(externalRoot: String): String =
        "${defaultWinlatorPath(externalRoot)}/$SHORTCUTS_DIR_NAME"
}
