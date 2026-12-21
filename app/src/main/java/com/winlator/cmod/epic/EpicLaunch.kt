package com.winlator.cmod.epic

import android.content.Context
import android.util.Log
import com.winlator.cmod.container.Shortcut
import com.winlator.cmod.core.EnvVars
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.util.Locale

/** Builds Epic launcher authentication arguments at launch time without persisting secrets. */
object EpicLaunch {
    private const val TAG = "EpicLaunch"
    private val MANAGED_ARG_PREFIXES = listOf(
        "-auth_login=", "-auth_password=", "-auth_type=",
        "-epicapp=", "-epicenv=", "-epicusername=", "-epicuserid=",
        "-epiclocale=", "-epicsandboxid=", "-epicovt=", "-epicdeploymentid="
    )

    @JvmStatic
    fun prepareLaunchArguments(context: Context, shortcut: Shortcut): String? {
        val appName = shortcut.getExtra("epicAppName").trim()
        if (appName.isEmpty() || !EpicSettings.enabled(context)) return null
        if (EpicCredentials.load(context) == null) return null
        return try {
            val token = EpicApi.validToken(context)
            val exchangeCode = EpicApi.exchangeLaunchCode(context)
            val record = EpicGames.info(context, appName)
            val cached = EpicSession.state.value.games.firstOrNull { it.appName == appName }
                ?: EpicGames.loadCachedGames(context).firstOrNull { it.appName == appName }
            val namespace = shortcut.getExtra("epicNamespace").trim()
                .ifBlank { cached?.namespace.orEmpty() }
                .ifBlank { record?.optString("namespace").orEmpty() }
            val catalogItemId = shortcut.getExtra("epicCatalogItemId").trim()
                .ifBlank { cached?.catalogItemId.orEmpty() }
                .ifBlank { record?.optString("catalogItemId").orEmpty() }
            val requiresOwnershipToken = cached?.requiresOwnershipToken == true ||
                record?.optBoolean("requiresOwnershipToken", false) == true
            val runtimeArgs = mutableListOf(
                "-AUTH_LOGIN=unused",
                "-AUTH_PASSWORD=$exchangeCode",
                "-AUTH_TYPE=exchangecode",
                "-epicapp=$appName",
                "-epicenv=Prod",
                "-EpicPortal",
                "-epicusername=${token.displayName}",
                "-epicuserid=${token.accountId}",
                "-epiclocale=${launchLocale()}",
                "-epicsandboxid=$namespace"
            )
            if (requiresOwnershipToken && namespace.isNotBlank() && catalogItemId.isNotBlank()) {
                prepareOwnershipToken(context, shortcut, appName, namespace, catalogItemId)?.let(runtimeArgs::add)
            }
            mergeArguments(shortcut.getExtra("execArgs").orEmpty(), runtimeArgs)
        } catch (error: Exception) {
            Log.w(TAG, "Epic launch authentication unavailable, falling back to static args", error)
            null
        }
    }

    private fun prepareOwnershipToken(
        context: Context,
        shortcut: Shortcut,
        appName: String,
        namespace: String,
        catalogItemId: String
    ): String? {
        val record = EpicGames.info(context, appName)
        val installDir = record?.optString("installPath")?.takeIf { it.isNotBlank() }?.let(::File)
            ?: EpicSettings.downloadDirectory(context, appName)
        val storeDir = File(installDir, ".egstore")
        if (!storeDir.isDirectory && !storeDir.mkdirs()) {
            throw EpicApiException("Cannot create Epic ownership token directory")
        }
        val fileName = "${safePart(namespace)}_${safePart(catalogItemId)}.ovt"
        val tokenFile = File(storeDir, fileName)
        val bytes = EpicApi.fetchOwnershipToken(context, namespace, catalogItemId)
        val temp = File(storeDir, "$fileName.tmp")
        FileOutputStream(temp).use { output ->
            output.write(bytes)
            output.fd.sync()
        }
        if (!temp.renameTo(tokenFile)) {
            temp.copyTo(tokenFile, overwrite = true)
            temp.delete()
        }
        // Keep the standard C:\EpicGames\<app> link available to Wine for the -epicovt path.
        runCatching {
            val link = File(shortcut.container.rootDir, ".wine/drive_c/EpicGames/${EpicGames.safeName(appName)}")
            link.parentFile?.mkdirs()
            if (!Files.exists(link.toPath())) {
                if (Files.isSymbolicLink(link.toPath())) link.delete()
                Files.createSymbolicLink(link.toPath(), installDir.canonicalFile.toPath())
            }
        }
        return "-epicovt=C:\\EpicGames\\${EpicGames.safeName(appName)}\\.egstore\\$fileName"
    }

    private fun safePart(value: String): String =
        value.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "token" }

    private fun launchLocale(): String {
        val tag = Locale.getDefault().toLanguageTag().replace('_', '-')
        return tag.ifBlank { "en-US" }
    }

    internal fun mergeArguments(storedArgs: String, runtimeArgs: List<String>): String {
        val kept = EnvVars.tokenizeEnvString(storedArgs).filterNot(::isManagedArgument)
        val merged = ArrayList<String>(kept.size + runtimeArgs.size)
        merged.addAll(kept)
        merged.addAll(runtimeArgs)
        return merged.joinToString(" ") { quoteArgument(it) }
    }

    private fun isManagedArgument(token: String): Boolean {
        val lower = token.lowercase(Locale.ROOT)
        if (lower == "-epicportal") return true
        return MANAGED_ARG_PREFIXES.any { lower.startsWith(it) }
    }

    private fun quoteArgument(token: String): String {
        if (token.none { it.isWhitespace() || it == '"' || it == '\'' }) return token
        val eq = token.indexOf('=')
        if (eq > 0) {
            return token.substring(0, eq + 1) + quoteValue(token.substring(eq + 1))
        }
        return quoteValue(token)
    }

    private fun quoteValue(value: String): String {
        if (value.none { it.isWhitespace() || it == '"' || it == '\'' }) return value
        return "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
    }
}
