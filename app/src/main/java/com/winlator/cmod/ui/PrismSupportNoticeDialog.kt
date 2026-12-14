package com.winlator.cmod.ui

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.view.WindowManager
import androidx.activity.ComponentDialog
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.preference.PreferenceManager
import com.winlator.cmod.BuildConfig
import com.winlator.cmod.R
import com.winlator.cmod.SettingsFragment
import com.winlator.cmod.core.AppUtils
import com.winlator.cmod.core.ProcessHelper
import com.winlator.cmod.ui.onboarding.OnboardingGpuStatus
import com.winlator.cmod.ui.onboarding.detectOnboardingGpuStatus
import com.winlator.cmod.ui.theme.LocalPrismVisualTokens
import com.winlator.cmod.ui.theme.WinZOverlayTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.lang.ref.WeakReference

object PrismSupportNoticeDialog {
    const val PREF_SUPPRESS_STARTUP = "prism_support_notice_dismissed"

    private var activeDialogRef: WeakReference<ComponentDialog>? = null

    @JvmStatic
    fun isStartupSuppressed(context: Context): Boolean =
        PreferenceManager.getDefaultSharedPreferences(context)
            .getBoolean(PREF_SUPPRESS_STARTUP, false)

    @JvmStatic
    fun setStartupSuppressed(context: Context, suppressed: Boolean) {
        PreferenceManager.getDefaultSharedPreferences(context)
            .edit()
            .putBoolean(PREF_SUPPRESS_STARTUP, suppressed)
            .apply()
    }

    @JvmStatic
    fun shouldShowOnLaunch(
        suppressed: Boolean,
        isFreshCreate: Boolean,
        editInputControls: Boolean,
        selectedMenuItemId: Int,
        bigPictureMode: Boolean,
        installingImageFs: Boolean
    ): Boolean = !suppressed
        && isFreshCreate
        && !editInputControls
        && selectedMenuItemId == 0
        && !bigPictureMode
        && !installingImageFs

    @JvmStatic
    fun showIfNeededOnLaunch(
        activity: Activity,
        isFreshCreate: Boolean,
        editInputControls: Boolean,
        selectedMenuItemId: Int,
        bigPictureMode: Boolean,
        installingImageFs: Boolean
    ) {
        if (activity.isFinishing || activity.isDestroyed) return
        if (!shouldShowOnLaunch(
                suppressed = isStartupSuppressed(activity),
                isFreshCreate = isFreshCreate,
                editInputControls = editInputControls,
                selectedMenuItemId = selectedMenuItemId,
                bigPictureMode = bigPictureMode,
                installingImageFs = installingImageFs
            )
        ) {
            return
        }
        show(activity, fromSettings = false)
    }

    @JvmStatic
    fun show(activity: Activity, fromSettings: Boolean) {
        if (activity.isFinishing || activity.isDestroyed) return
        if (activeDialogRef?.get()?.isShowing == true) return

        val (versionName, versionCode) = readPackageVersion(activity)
        val subreaperActive = runCatching { ProcessHelper.isSubreaperAvailable() }.getOrDefault(false)

        val dialog = ComponentDialog(activity)
        dialog.setCanceledOnTouchOutside(fromSettings)
        dialog.setOnDismissListener {
            if (activeDialogRef?.get() === dialog) {
                activeDialogRef = null
            }
        }
        dialog.setContentView(ComposeView(activity).apply {
            setBackgroundColor(AndroidColor.TRANSPARENT)
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                WinZOverlayTheme {
                    key(LocalConfiguration.current.locales.toLanguageTags()) {
                        val gpuStatus by produceState<OnboardingGpuStatus?>(initialValue = null, key1 = activity) {
                            value = withContext(Dispatchers.IO) {
                                runCatching { detectOnboardingGpuStatus(activity) }.getOrNull()
                            }
                        }
                        var suppressed by remember { mutableStateOf(isStartupSuppressed(activity)) }
                        SupportNoticeCard(
                            fromSettings = fromSettings,
                            suppressed = suppressed,
                            onSuppressedChange = { checked ->
                                suppressed = checked
                                setStartupSuppressed(activity, checked)
                            },
                            onCopyDeviceInfo = {
                                val summary = buildCurrentDeviceDiagnostics(
                                    versionName = versionName,
                                    versionCode = versionCode,
                                    gpuStatus = gpuStatus,
                                    subreaperActive = subreaperActive
                                )
                                copyTextToClipboard(activity, summary)
                                AppUtils.showToast(activity, UiStrings.get(R.string.prism_support_notice_copied))
                            },
                            onDismiss = dialog::dismiss
                        )
                    }
                }
            }
        })
        activeDialogRef = WeakReference(dialog)
        dialog.show()
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(AndroidColor.TRANSPARENT))
            setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT)
        }
    }

    private fun readPackageVersion(context: Context): Pair<String, Long> = try {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        val name = info.versionName ?: BuildConfig.VERSION_NAME
        val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) info.longVersionCode else @Suppress("DEPRECATION") info.versionCode.toLong()
        name to code
    } catch (_: PackageManager.NameNotFoundException) {
        BuildConfig.VERSION_NAME to BuildConfig.VERSION_CODE.toLong()
    }

    private fun buildCurrentDeviceDiagnostics(
        versionName: String,
        versionCode: Long,
        gpuStatus: OnboardingGpuStatus?,
        subreaperActive: Boolean
    ): String {
        val soc = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Build.SOC_MODEL.orEmpty().trim().takeIf { it.isNotEmpty() && !it.equals("unknown", ignoreCase = true) }
        } else {
            null
        } ?: Build.HARDWARE.orEmpty().trim()

        val driverLabel = gpuStatus?.let { status ->
            if (status.turnipSupported && status.driverVersion.isNotBlank()) {
                "Turnip (${status.driverVersion})"
            } else if (status.driverVersion.isNotBlank()) {
                status.driverVersion
            } else {
                "System"
            }
        }.orEmpty()

        return formatDeviceDiagnostics(
            versionName = versionName,
            versionCode = versionCode,
            manufacturer = Build.MANUFACTURER.orEmpty(),
            model = Build.MODEL.orEmpty(),
            androidRelease = Build.VERSION.RELEASE.orEmpty(),
            sdkInt = Build.VERSION.SDK_INT,
            soc = soc,
            gpuRenderer = gpuStatus?.renderer.orEmpty(),
            driverSummary = driverLabel,
            subreaperActive = subreaperActive,
            logsPath = "${SettingsFragment.DEFAULT_WINLATOR_PATH}/logs"
        )
    }

    @JvmStatic
    fun formatDeviceDiagnostics(
        versionName: String,
        versionCode: Long,
        manufacturer: String,
        model: String,
        androidRelease: String,
        sdkInt: Int,
        soc: String,
        gpuRenderer: String,
        driverSummary: String,
        subreaperActive: Boolean,
        logsPath: String
    ): String {
        val cleanManufacturer = manufacturer.trim()
        val cleanModel = model.trim()
        val deviceName = when {
            cleanManufacturer.isEmpty() -> cleanModel.ifEmpty { "Unknown" }
            cleanModel.startsWith(cleanManufacturer, ignoreCase = true) -> cleanModel
            else -> "$cleanManufacturer $cleanModel".trim()
        }
        val cleanSoc = soc.trim().ifEmpty { "Unknown" }
        val cleanGpu = gpuRenderer.trim().ifEmpty { "Unknown" }
        val cleanDriver = driverSummary.trim().ifEmpty { "Unknown" }
        val cleanLogsPath = logsPath.trim().ifEmpty { "Winlator/logs" }
        return buildString {
            appendLine("App: Winlator Prism v$versionName (code $versionCode)")
            appendLine("Device: $deviceName")
            appendLine("Android: ${androidRelease.trim().ifEmpty { "Unknown" }} (API $sdkInt)")
            appendLine("SoC: $cleanSoc")
            appendLine("GPU: $cleanGpu")
            appendLine("Driver: $cleanDriver")
            appendLine("Subreaper: ${if (subreaperActive) "Active" else "Inactive"}")
            append("Logs: $cleanLogsPath")
        }
    }

    private fun copyTextToClipboard(context: Context, text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        cm.setPrimaryClip(ClipData.newPlainText("Winlator Prism Device Info", text))
    }
}

@Composable
private fun SupportNoticeCard(
    fromSettings: Boolean,
    suppressed: Boolean,
    onSuppressedChange: (Boolean) -> Unit,
    onCopyDeviceInfo: () -> Unit,
    onDismiss: () -> Unit
) {
    val tokens = LocalPrismVisualTokens.current
    val maxCardHeight = (LocalConfiguration.current.screenHeightDp * 0.88f).dp.coerceAtLeast(360.dp)
    val backdropInteraction = remember { MutableInteractionSource() }
    val cardInteraction = remember { MutableInteractionSource() }
    val buttonShape = if (tokens.isProTitanium) CircleShape else RoundedCornerShape(13.dp)

    val policyItems = listOf(
        uiStr(R.string.prism_support_notice_policy_1),
        uiStr(R.string.prism_support_notice_policy_2),
        uiStr(R.string.prism_support_notice_policy_3),
        uiStr(R.string.prism_support_notice_policy_4)
    )
    val troubleshootItems = listOf(
        uiStr(R.string.prism_support_notice_ts_1),
        uiStr(R.string.prism_support_notice_ts_2),
        uiStr(R.string.prism_support_notice_ts_3),
        uiStr(R.string.prism_support_notice_ts_4),
        uiStr(R.string.prism_support_notice_ts_5)
    )
    val reportItems = listOf(
        uiStr(R.string.prism_support_notice_report_1),
        uiStr(R.string.prism_support_notice_report_2),
        uiStr(R.string.prism_support_notice_report_3)
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = backdropInteraction,
                indication = null,
                onClick = { if (fromSettings) onDismiss() }
            ),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier
                .padding(horizontal = 14.dp, vertical = 12.dp)
                .widthIn(max = 500.dp)
                .fillMaxWidth()
                .heightIn(max = maxCardHeight)
                .clickable(
                    interactionSource = cardInteraction,
                    indication = null,
                    onClick = {}
                )
                .atelierTopSpecular(isLight = tokens.isLight, cornerInsetDp = 24.dp),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface,
            border = BorderStroke(tokens.cardBorderWidth, tokens.cardBorderColor),
            shadowElevation = tokens.cardShadowElevation,
            tonalElevation = 0.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = uiStr(R.string.prism_support_notice_title),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = uiStr(R.string.prism_support_notice_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(34.dp)) {
                        Icon(
                            Icons.Outlined.Close,
                            contentDescription = uiStr(R.string.ui_close),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    NoticeSectionCard(
                        icon = Icons.Outlined.WarningAmber,
                        title = uiStr(R.string.prism_support_notice_policy_title),
                        items = policyItems,
                        footer = uiStr(R.string.prism_support_notice_policy_footer),
                        emphasizeWarning = true
                    )

                    NoticeSectionCard(
                        icon = Icons.Outlined.Build,
                        title = uiStr(R.string.prism_support_notice_ts_title),
                        items = troubleshootItems,
                        footer = null,
                        emphasizeWarning = false
                    )

                    NoticeSectionCard(
                        icon = Icons.Outlined.BugReport,
                        title = uiStr(R.string.prism_support_notice_report_title),
                        items = reportItems,
                        footer = uiStr(R.string.prism_support_notice_report_footer),
                        emphasizeWarning = false
                    )
                }

                AtelierHairlineDivider()

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSuppressedChange(!suppressed) }
                        .padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = suppressed,
                        onCheckedChange = onSuppressedChange,
                        colors = CheckboxDefaults.colors(
                            checkedColor = MaterialTheme.colorScheme.primary,
                            uncheckedColor = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = uiStr(R.string.prism_support_notice_dont_show),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = onCopyDeviceInfo,
                        modifier = Modifier.weight(1f).height(44.dp),
                        shape = buttonShape,
                        border = BorderStroke(tokens.cardBorderWidth, tokens.cardBorderColor),
                        contentPadding = PaddingValues(horizontal = 10.dp)
                    ) {
                        Icon(
                            Icons.Outlined.ContentCopy,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = uiStr(R.string.prism_support_notice_copy_info),
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Button(
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f).height(44.dp),
                        shape = buttonShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        contentPadding = PaddingValues(horizontal = 10.dp)
                    ) {
                        Text(
                            text = uiStr(R.string.prism_support_notice_ack),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun NoticeSectionCard(
    icon: ImageVector,
    title: String,
    items: List<String>,
    footer: String?,
    emphasizeWarning: Boolean
) {
    val tokens = LocalPrismVisualTokens.current
    val warningColor = MaterialTheme.colorScheme.error
    val containerColor = if (emphasizeWarning) {
        warningColor.copy(alpha = if (tokens.isLight) 0.08f else 0.14f)
    } else {
        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (tokens.isProTitanium) 0.52f else 0.40f)
    }
    val borderColor = if (emphasizeWarning) {
        warningColor.copy(alpha = if (tokens.isLight) 0.36f else 0.48f)
    } else {
        tokens.cardBorderColor
    }
    val titleColor = if (emphasizeWarning) warningColor else MaterialTheme.colorScheme.onSurface

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = containerColor,
        border = BorderStroke(if (emphasizeWarning) 1.dp else tokens.cardBorderWidth, borderColor)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 13.dp, vertical = 11.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = titleColor,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.2.sp,
                    color = titleColor
                )
            }
            items.forEach { line ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Text(
                        text = "•",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Bold,
                        color = if (emphasizeWarning) warningColor else MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = line,
                        style = MaterialTheme.typography.bodySmall,
                        lineHeight = 18.sp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.92f),
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            if (!footer.isNullOrBlank()) {
                Text(
                    text = footer,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    color = if (emphasizeWarning) warningColor else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
        }
    }
}
