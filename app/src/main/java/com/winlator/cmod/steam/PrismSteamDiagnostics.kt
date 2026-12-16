package com.winlator.cmod.steam

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.winlator.cmod.R
import com.winlator.cmod.ui.uiStr

enum class SteamDiagnosticCategory {
    NONE,
    NETWORK_TIMEOUT,
    AUTH_OR_GUARD,
    DISK_OR_PERMISSION,
    REGION_OR_CDN,
    GENERIC
}

object PrismSteamDiagnostics {
    @JvmStatic
    fun classify(rawError: String?, stalledZeroSpeed: Boolean = false): SteamDiagnosticCategory {
        val text = rawError.orEmpty().trim().lowercase()
        if (text.isEmpty()) {
            return if (stalledZeroSpeed) SteamDiagnosticCategory.NETWORK_TIMEOUT else SteamDiagnosticCategory.NONE
        }
        return when {
            containsAny(
                text,
                "no space", "enospc", "disk full", "permission denied", "eacces",
                "read-only", "cannot create", "failed to write", "i/o error"
            ) -> SteamDiagnosticCategory.DISK_OR_PERMISSION

            containsAny(
                text,
                "invalid password", "invalidpassword", "twofactor", "two-factor", "steam guard",
                "guard", "expired", "unauthorized", "rate limit", "ratelimit", "captcha",
                "invalid login", "account disabled", "access denied", "not logged"
            ) -> SteamDiagnosticCategory.AUTH_OR_GUARD

            containsAny(
                text,
                "cdn", "depot", "manifest", "content server", "chunk",
                "http 403", "http 404", "http 502", "http 503", "http 504",
                "status 403", "status 503", "no download", "no servers"
            ) -> SteamDiagnosticCategory.REGION_OR_CDN

            containsAny(
                text,
                "timed out", "timeout", "dns", "resolve", "connection refused",
                "connection reset", "unexpected eof", "eof", "tls", "ssl", "handshake",
                "network", "unreachable", "broken pipe", "socket", "disconnect",
                "connect failed", "unable to connect", "connection closed"
            ) -> SteamDiagnosticCategory.NETWORK_TIMEOUT

            stalledZeroSpeed -> SteamDiagnosticCategory.NETWORK_TIMEOUT
            else -> SteamDiagnosticCategory.GENERIC
        }
    }

    @JvmStatic
    fun hintRes(category: SteamDiagnosticCategory): Int = when (category) {
        SteamDiagnosticCategory.NETWORK_TIMEOUT -> R.string.prism_steam_diag_network
        SteamDiagnosticCategory.AUTH_OR_GUARD -> R.string.prism_steam_diag_auth
        SteamDiagnosticCategory.DISK_OR_PERMISSION -> R.string.prism_steam_diag_disk
        SteamDiagnosticCategory.REGION_OR_CDN -> R.string.prism_steam_diag_cdn
        SteamDiagnosticCategory.GENERIC -> R.string.prism_steam_diag_generic
        SteamDiagnosticCategory.NONE -> 0
    }

    private fun containsAny(haystack: String, vararg needles: String): Boolean =
        needles.any { haystack.contains(it) }
}

@Composable
fun SteamDiagnosticHintBanner(
    rawError: String?,
    stalledZeroSpeed: Boolean = false,
    modifier: Modifier = Modifier
) {
    val category = PrismSteamDiagnostics.classify(rawError, stalledZeroSpeed)
    val resId = PrismSteamDiagnostics.hintRes(category)
    if (resId == 0) return

    val amber = Color(0xFFFF9F0A)
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = amber.copy(alpha = 0.12f),
        border = BorderStroke(0.75.dp, amber.copy(alpha = 0.36f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.Info,
                contentDescription = null,
                tint = amber,
                modifier = Modifier.padding(top = 1.dp).size(16.dp)
            )
            Text(
                text = uiStr(resId),
                style = MaterialTheme.typography.bodySmall,
                lineHeight = 17.sp,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}
