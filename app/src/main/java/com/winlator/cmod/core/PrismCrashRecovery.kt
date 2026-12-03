package com.winlator.cmod.core

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.activity.ComponentDialog
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.winlator.cmod.R
import com.winlator.cmod.components.WindowsComponents
import com.winlator.cmod.container.ContainerManager
import com.winlator.cmod.container.Shortcut
import com.winlator.cmod.ui.theme.WinZTheme
import com.winlator.cmod.ui.uiStr
import java.io.File

/**
 * Detects premature game termination (< 15s without user exit), black-screen exits
 * (no visible game window mapped), or manual in-game Rescue triggers, and persists the
 * event synchronously to SharedPreferences so it survives Winlator's System.exit(0)
 * restart when returning to MainActivity.
 */
object PrismCrashRecovery {
    private const val PREFS_NAME = "prism_crash_recovery"
    private const val EARLY_EXIT_THRESHOLD_MS = 15_000L
    private const val BLACK_SCREEN_MIN_MS = 3_000L
    private const val BLACK_SCREEN_MAX_MS = 60_000L
    private const val PENDING_TTL_MS = 5 * 60_000L

    private const val KEY_PATH = "shortcut_path"
    private const val KEY_CONTAINER = "container_id"
    private const val KEY_NAME = "game_name"
    private const val KEY_EXIT_CODE = "exit_code"
    private const val KEY_RUNTIME_MS = "runtime_ms"
    private const val KEY_BLACK_SCREEN = "black_screen"
    private const val KEY_RECORDED_AT = "recorded_at"

    data class PendingCrash(
        val shortcutPath: String,
        val containerId: Int,
        val gameName: String,
        val exitCode: Int,
        val runtimeMs: Long,
        val blackScreenNoWindow: Boolean = false
    )

    private fun save(context: Context?, crash: PendingCrash) {
        if (context == null) return
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_PATH, crash.shortcutPath)
            .putInt(KEY_CONTAINER, crash.containerId)
            .putString(KEY_NAME, crash.gameName)
            .putInt(KEY_EXIT_CODE, crash.exitCode)
            .putLong(KEY_RUNTIME_MS, crash.runtimeMs)
            .putBoolean(KEY_BLACK_SCREEN, crash.blackScreenNoWindow)
            .putLong(KEY_RECORDED_AT, System.currentTimeMillis())
            .commit()
    }

    @JvmStatic
    fun consumePending(context: Context?): PendingCrash? {
        if (context == null) return null
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val path = prefs.getString(KEY_PATH, null) ?: return null
        val containerId = prefs.getInt(KEY_CONTAINER, -1)
        val recordedAt = prefs.getLong(KEY_RECORDED_AT, 0L)
        val crash = PendingCrash(
            shortcutPath = path,
            containerId = containerId,
            gameName = prefs.getString(KEY_NAME, null).orEmpty().ifBlank { File(path).nameWithoutExtension },
            exitCode = prefs.getInt(KEY_EXIT_CODE, 0),
            runtimeMs = prefs.getLong(KEY_RUNTIME_MS, 1000L),
            blackScreenNoWindow = prefs.getBoolean(KEY_BLACK_SCREEN, false)
        )
        prefs.edit().clear().commit()
        if (containerId <= 0 || System.currentTimeMillis() - recordedAt > PENDING_TTL_MS) return null
        return crash
    }

    @JvmStatic
    fun recordIfEarlyCrash(
        context: Context?,
        shortcutPath: String?,
        containerId: Int,
        gameName: String?,
        exitCode: Int,
        runtimeMs: Long,
        userInitiatedExit: Boolean
    ) {
        if (userInitiatedExit || shortcutPath.isNullOrBlank() || containerId <= 0) return
        if (runtimeMs <= 0L || runtimeMs >= EARLY_EXIT_THRESHOLD_MS) return
        save(
            context,
            PendingCrash(
                shortcutPath = shortcutPath,
                containerId = containerId,
                gameName = gameName.orEmpty().ifBlank { File(shortcutPath).nameWithoutExtension },
                exitCode = exitCode,
                runtimeMs = runtimeMs,
                blackScreenNoWindow = false
            )
        )
    }

    @JvmStatic
    fun recordBlackScreenExit(
        context: Context?,
        shortcutPath: String?,
        containerId: Int,
        gameName: String?,
        runtimeMs: Long
    ) {
        if (shortcutPath.isNullOrBlank() || containerId <= 0) return
        if (runtimeMs < BLACK_SCREEN_MIN_MS || runtimeMs > BLACK_SCREEN_MAX_MS) return
        save(
            context,
            PendingCrash(
                shortcutPath = shortcutPath,
                containerId = containerId,
                gameName = gameName.orEmpty().ifBlank { File(shortcutPath).nameWithoutExtension },
                exitCode = 0,
                runtimeMs = runtimeMs,
                blackScreenNoWindow = true
            )
        )
    }

    @JvmStatic
    fun recordManualRescue(
        context: Context?,
        shortcutPath: String?,
        containerId: Int,
        gameName: String?,
        runtimeMs: Long
    ) {
        if (shortcutPath.isNullOrBlank() || containerId <= 0) return
        save(
            context,
            PendingCrash(
                shortcutPath = shortcutPath,
                containerId = containerId,
                gameName = gameName.orEmpty().ifBlank { File(shortcutPath).nameWithoutExtension },
                exitCode = 0,
                runtimeMs = runtimeMs.coerceAtLeast(1000L),
                blackScreenNoWindow = true
            )
        )
    }

    @JvmStatic
    fun clear(context: Context?) {
        context?.applicationContext
            ?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.edit()?.clear()?.commit()
    }

    @JvmStatic
    fun showIfPending(activity: Activity) {
        val crash = consumePending(activity) ?: return
        if (activity.isFinishing || activity.isDestroyed) return

        val shortcutFile = File(crash.shortcutPath)
        if (!shortcutFile.isFile) return
        val manager = ContainerManager(activity)
        val container = manager.getContainerById(crash.containerId) ?: return
        val shortcut = Shortcut(container, shortcutFile)

        val dialog = ComponentDialog(activity)
        dialog.setCanceledOnTouchOutside(true)
        dialog.setContentView(ComposeView(activity).apply {
            setContent {
                WinZTheme {
                    CrashRecoveryDialogContent(
                        crash = crash,
                        shortcut = shortcut,
                        onApplyAndRelaunch = { toastMsg ->
                            shortcut.saveData()
                            dialog.dismiss()
                            Toast.makeText(activity, toastMsg, Toast.LENGTH_LONG).show()
                            val intent = Intent().apply {
                                setClassName(activity.packageName, "com.winlator.cmod.XServerDisplayActivity")
                                putExtra("container_id", container.id)
                                putExtra("shortcut_path", shortcut.file.absolutePath)
                            }
                            activity.startActivity(intent)
                        },
                        onOpenComponents = {
                            dialog.dismiss()
                            WindowsComponents.show(activity, container)
                        },
                        onDismiss = { dialog.dismiss() }
                    )
                }
            }
        })
        dialog.show()
    }
}

@Composable
private fun CrashRecoveryDialogContent(
    crash: PrismCrashRecovery.PendingCrash,
    shortcut: Shortcut,
    onApplyAndRelaunch: (String) -> Unit,
    onOpenComponents: () -> Unit,
    onDismiss: () -> Unit
) {
    val currentWrapper = shortcut.getExtra("dxwrapper", shortcut.container.dxWrapper)
    val isWineD3d = currentWrapper.equals("wined3d", ignoreCase = true)
    val currentLocale = shortcut.getExtra("lc_all", shortcut.container.getLC_ALL())
    val isJpLocale = currentLocale.equals("ja_JP.UTF-8", ignoreCase = true)
    val secs = (crash.runtimeMs / 1000.0).coerceAtLeast(0.1)

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
        tonalElevation = 4.dp,
        modifier = Modifier.fillMaxWidth().padding(12.dp)
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                uiStr(R.string.prism_crash_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                if (crash.blackScreenNoWindow)
                    uiStr(R.string.prism_crash_summary_blackscreen, crash.gameName)
                else
                    uiStr(R.string.prism_crash_summary, crash.gameName, String.format("%.1f", secs), crash.exitCode),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            RecoveryActionCard(
                title = if (isWineD3d) uiStr(R.string.prism_crash_fix_dxvk) else uiStr(R.string.prism_crash_fix_wined3d),
                subtitle = if (isWineD3d) uiStr(R.string.prism_crash_fix_dxvk_sub) else uiStr(R.string.prism_crash_fix_wined3d_sub),
                onClick = {
                    if (isWineD3d) {
                        shortcut.putExtra("dxwrapper", "dxvk")
                        val cfg = KeyValueSet(shortcut.getExtra("dxwrapperConfig", shortcut.container.dxWrapperConfig))
                        cfg.put("version", "1.10.3")
                        shortcut.putExtra("dxwrapperConfig", cfg.toString())
                        onApplyAndRelaunch(uiStr(R.string.prism_crash_retrying_dxvk))
                    } else {
                        shortcut.putExtra("dxwrapper", "wined3d")
                        val cfg = KeyValueSet(shortcut.getExtra("dxwrapperConfig", shortcut.container.dxWrapperConfig))
                        cfg.put("ddrawrapper", "cnc-ddraw")
                        shortcut.putExtra("dxwrapperConfig", cfg.toString())
                        onApplyAndRelaunch(uiStr(R.string.prism_crash_retrying_wined3d))
                    }
                }
            )

            RecoveryActionCard(
                title = if (isJpLocale) uiStr(R.string.prism_crash_fix_locale_cn) else uiStr(R.string.prism_crash_fix_locale_jp),
                subtitle = uiStr(R.string.prism_crash_fix_locale_sub),
                onClick = {
                    val next = if (isJpLocale) "zh_CN.UTF-8" else "ja_JP.UTF-8"
                    shortcut.putExtra("lc_all", next)
                    onApplyAndRelaunch(uiStr(R.string.prism_crash_retrying_locale, next))
                }
            )

            RecoveryActionCard(
                title = uiStr(R.string.prism_crash_fix_video),
                subtitle = uiStr(R.string.prism_crash_fix_video_sub),
                onClick = {
                    shortcut.putExtra("builtinDecoder", "ffmpeg")
                    shortcut.putExtra("softwareDecoding", "1")
                    shortcut.putExtra("frameGen", "0")
                    onApplyAndRelaunch(uiStr(R.string.prism_crash_retrying_video))
                }
            )

            RecoveryActionCard(
                title = uiStr(R.string.prism_crash_fix_runtime),
                subtitle = uiStr(R.string.prism_crash_fix_runtime_sub),
                onClick = onOpenComponents
            )

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onDismiss) { Text(uiStr(R.string.prism_crash_dismiss)) }
            }
        }
    }
}

@Composable
private fun RecoveryActionCard(title: String, subtitle: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 11.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
