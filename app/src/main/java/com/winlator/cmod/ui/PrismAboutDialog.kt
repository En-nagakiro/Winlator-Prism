package com.winlator.cmod.ui

import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.view.WindowManager
import androidx.activity.ComponentDialog
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.winlator.cmod.BuildConfig
import com.winlator.cmod.R
import com.winlator.cmod.core.AppUtils
import com.winlator.cmod.core.ProcessHelper
import com.winlator.cmod.ui.theme.LocalPrismVisualTokens
import com.winlator.cmod.ui.theme.WinZOverlayTheme
import com.winlator.cmod.ui.theme.technicalMonospace

private data class AboutCreditLink(
    val title: String,
    val detail: String,
    val url: String? = null
)

private val UpstreamCredits = listOf(
    AboutCreditLink("Winlator Ludashi 5.0", "StevenMXZ · pipetto-crypto (Bionic)", "https://github.com/StevenMXZ/Winlator-Ludashi"),
    AboutCreditLink("Original Winlator", "brunodev85", "https://www.winlator.org"),
    AboutCreditLink("GLIBC Fork", "longjunyu2", "https://github.com/longjunyu2/winlator/tree/use-glibc-instead-of-proot"),
    AboutCreditLink("Big Picture Music", "Dale Melvin Blevens III (Fumer)", null)
)

private val OpenSourceComponents = listOf(
    AboutCreditLink("Wine", "winehq.org", "https://www.winehq.org"),
    AboutCreditLink("Box64", "ptitSeb/box64", "https://github.com/ptitSeb/box64"),
    AboutCreditLink("FEXCore (FEX-Emu)", "FEX-Emu/FEX", "https://github.com/FEX-Emu/FEX"),
    AboutCreditLink("Mesa (Turnip / Zink / Wrapper)", "xMeM/mesa", "https://github.com/xMeM/mesa/tree/wrapper"),
    AboutCreditLink("DXVK", "doitsujin/dxvk", "https://github.com/doitsujin/dxvk"),
    AboutCreditLink("VKD3D", "wine/vkd3d", "https://gitlab.winehq.org/wine/vkd3d"),
    AboutCreditLink("D8VK", "AlpyneDreams/d8vk", "https://github.com/AlpyneDreams/d8vk"),
    AboutCreditLink("CNC-DDraw", "FunkyFr3sh/cnc-ddraw", "https://github.com/FunkyFr3sh/cnc-ddraw"),
    AboutCreditLink("dxwrapper", "elishacloud/dxwrapper", "https://github.com/elishacloud/dxwrapper"),
    AboutCreditLink("libadrenotools", "bylaws/libadrenotools", "https://github.com/bylaws/libadrenotools"),
    AboutCreditLink("Termux Packages", "termux/termux-packages", "https://github.com/termux/termux-packages")
)

object PrismAboutDialog {
    const val GITHUB_RELEASES_URL = "https://github.com/En-nagakiro/Winlator-Prism/releases"
    const val CNB_RELEASES_URL = "https://cnb.cool/En-nagakiro/Winlator-Prism/-/releases"

    @JvmStatic
    fun formatVersionLabel(versionName: String, isLite: Boolean): String {
        val clean = versionName.trim().removePrefix("v").removePrefix("V")
        return if (isLite) "v$clean · Lite" else "v$clean"
    }

    @JvmStatic
    fun openReleasesPage(activity: Activity) {
        if (activity.isFinishing || activity.isDestroyed) return
        val opened = runCatching {
            activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(GITHUB_RELEASES_URL)))
        }.isSuccess
        if (!opened) {
            AppUtils.showToast(activity, UiStrings.get(R.string.prism_release_open_failed))
        }
    }

    @JvmStatic
    fun show(activity: Activity) {
        if (activity.isFinishing || activity.isDestroyed) return
        val versionName = try {
            activity.packageManager.getPackageInfo(activity.packageName, 0).versionName ?: BuildConfig.VERSION_NAME
        } catch (_: PackageManager.NameNotFoundException) {
            BuildConfig.VERSION_NAME
        }
        val subreaperActive = runCatching { ProcessHelper.isSubreaperAvailable() }.getOrDefault(false)

        val dialog = ComponentDialog(activity)
        dialog.setCanceledOnTouchOutside(true)
        dialog.setContentView(ComposeView(activity).apply {
            setBackgroundColor(AndroidColor.TRANSPARENT)
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                WinZOverlayTheme {
                    key(LocalConfiguration.current.locales.toLanguageTags()) {
                        PrismAboutCard(
                            versionName = versionName,
                            subreaperActive = subreaperActive,
                            onDismiss = dialog::dismiss
                        )
                    }
                }
            }
        })
        dialog.show()
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(AndroidColor.TRANSPARENT))
            setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT)
        }
    }
}

@Composable
private fun PrismAboutCard(
    versionName: String,
    subreaperActive: Boolean,
    onDismiss: () -> Unit
) {
    val tokens = LocalPrismVisualTokens.current
    val uriHandler = LocalUriHandler.current
    val maxCardHeight = PrismEdgeLayout.dialogMaxHeightDp(
        LocalConfiguration.current.screenHeightDp,
        fraction = 0.86f,
        minPreferredDp = 300f
    ).dp
    val subreaperLabel = uiStr(if (subreaperActive) R.string.prism_subreaper_active else R.string.prism_subreaper_inactive)
    val versionLabel = PrismAboutDialog.formatVersionLabel(versionName, BuildConfig.IS_LITE)
    val iconShape = RoundedCornerShape(15.dp)

    val backdropInteraction = remember { MutableInteractionSource() }
    val cardInteraction = remember { MutableInteractionSource() }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = backdropInteraction,
                indication = null,
                onClick = onDismiss
            ),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier
                .padding(horizontal = 16.dp, vertical = 14.dp)
                .widthIn(max = 460.dp)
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
                    .padding(horizontal = 20.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // App & runtime spec header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Image(
                        painter = painterResource(R.drawable.winlator_launcher_full),
                        contentDescription = "Winlator Prism",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(54.dp)
                            .clip(iconShape)
                            .then(
                                if (tokens.isProTitanium) {
                                    Modifier.prismSpectralBorder(iconShape, width = 1.dp, alpha = 0.85f)
                                } else {
                                    Modifier.border(
                                        0.75.dp,
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.42f),
                                        iconShape
                                    )
                                }
                            )
                    )
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            text = uiStr(R.string.prism_about_title),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = if (tokens.isProTitanium) FontWeight.Bold else FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = versionLabel,
                            style = MaterialTheme.typography.labelMedium.technicalMonospace(),
                            color = if (tokens.isProTitanium) MaterialTheme.colorScheme.onSurfaceVariant
                            else MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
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

                Text(
                    text = uiStr(R.string.prism_about_tagline),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                // License & process isolation spec pills
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AboutStatusChip(
                        text = uiStr(R.string.prism_about_license),
                        accent = true
                    )
                    AboutStatusChip(
                        text = uiStr(R.string.prism_about_subreaper_chip, subreaperLabel),
                        accent = subreaperActive,
                        statusDot = subreaperActive,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                }

                // Scrollable credits body
                val projectLinks = listOf(
                    AboutCreditLink(
                        title = uiStr(R.string.prism_about_github_title),
                        detail = "En-nagakiro/Winlator-Prism",
                        url = "https://github.com/En-nagakiro/Winlator-Prism"
                    ),
                    AboutCreditLink(
                        title = uiStr(R.string.prism_about_cnb_title),
                        detail = "cnb.cool/En-nagakiro/Winlator-Prism",
                        url = PrismAboutDialog.CNB_RELEASES_URL
                    ),
                    AboutCreditLink(
                        title = uiStr(R.string.prism_about_bilibili_title),
                        detail = "理塘在逃丁真 · UID 1601243445",
                        url = "https://space.bilibili.com/1601243445"
                    )
                )

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = uiStr(R.string.prism_about_project_section).uppercase(),
                        style = MaterialTheme.typography.labelMedium,
                        letterSpacing = 1.1.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 4.dp, top = 2.dp)
                    )
                    AboutCreditGroup(projectLinks) { url ->
                        runCatching { uriHandler.openUri(url) }
                    }

                    Text(
                        text = uiStr(R.string.prism_about_upstream_section).uppercase(),
                        style = MaterialTheme.typography.labelMedium,
                        letterSpacing = 1.1.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 4.dp, top = 4.dp)
                    )
                    AboutCreditGroup(UpstreamCredits) { url ->
                        runCatching { uriHandler.openUri(url) }
                    }

                    Text(
                        text = uiStr(R.string.prism_about_components_section).uppercase(),
                        style = MaterialTheme.typography.labelMedium,
                        letterSpacing = 1.1.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 4.dp, top = 4.dp)
                    )
                    AboutCreditGroup(OpenSourceComponents) { url ->
                        runCatching { uriHandler.openUri(url) }
                    }
                }

                Button(
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth().height(44.dp),
                    shape = if (tokens.isProTitanium) CircleShape else RoundedCornerShape(13.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    Text(
                        text = uiStr(R.string.prism_upd_close),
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

@Composable
private fun AboutStatusChip(
    text: String,
    accent: Boolean,
    statusDot: Boolean = false,
    modifier: Modifier = Modifier
) {
    val tokens = LocalPrismVisualTokens.current
    val bg = when {
        tokens.isProTitanium && accent && !statusDot -> MaterialTheme.colorScheme.primary
        tokens.isProTitanium -> MaterialTheme.colorScheme.surfaceVariant
        accent -> MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
        else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f)
    }
    val border = when {
        tokens.isProTitanium && accent && !statusDot -> null
        tokens.isProTitanium -> BorderStroke(tokens.cardBorderWidth, tokens.cardBorderColor)
        accent -> BorderStroke(0.65.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.34f))
        else -> BorderStroke(0.65.dp, MaterialTheme.colorScheme.outlineVariant)
    }
    val fg = when {
        tokens.isProTitanium && accent && !statusDot -> MaterialTheme.colorScheme.onPrimary
        tokens.isProTitanium -> MaterialTheme.colorScheme.onSurface
        accent -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = bg,
        border = border
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            if (statusDot) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(tokens.statusGreen)
                )
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall.technicalMonospace(),
                fontWeight = FontWeight.SemiBold,
                color = fg,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun AboutCreditGroup(
    items: List<AboutCreditLink>,
    onOpenUrl: (String) -> Unit
) {
    val tokens = LocalPrismVisualTokens.current
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (tokens.isProTitanium) 0.55f else 0.42f),
        border = BorderStroke(tokens.cardBorderWidth, tokens.cardBorderColor)
    ) {
        Column(Modifier.fillMaxWidth()) {
            items.forEachIndexed { idx, item ->
                if (idx > 0) {
                    AtelierHairlineDivider(insetStart = 12.dp, insetEnd = 12.dp)
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(
                            if (item.url != null) Modifier.clickable { onOpenUrl(item.url) }
                            else Modifier
                        )
                        .padding(horizontal = 13.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Text(
                            text = item.title,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = item.detail,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (item.url != null) {
                        Spacer(Modifier.width(8.dp))
                        Icon(
                            Icons.AutoMirrored.Outlined.OpenInNew,
                            contentDescription = null,
                            tint = if (tokens.isProTitanium) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f)
                            else MaterialTheme.colorScheme.primary.copy(alpha = 0.78f),
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
            }
        }
    }
}
