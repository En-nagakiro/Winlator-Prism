package com.winlator.cmod.steam

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import com.winlator.cmod.R
import com.winlator.cmod.ui.uiStr
import java.util.concurrent.ConcurrentHashMap

internal object SteamDownloadNotifications {
    private val last = ConcurrentHashMap<Int, Long>()

    fun channel(context: Context, id: String) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(id, uiStr(R.string.ludashi_download_channel), NotificationManager.IMPORTANCE_LOW).apply {
                description = uiStr(R.string.ludashi_download_channel_help)
            }
        )
    }

    fun build(
        context: Context,
        channel: String,
        game: String,
        done: Long = 0,
        total: Long = 0,
        stage: String = "",
        ongoing: Boolean = true,
        showProgress: Boolean = true
    ): Notification {
        val open = Intent(context, SteamActivity::class.java).putExtra("steam_tab", 1)
        val pending = PendingIntent.getActivity(
            context,
            310,
            open,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val detail = listOf(game, stage).filter { it.isNotBlank() }.joinToString(" · ") +
            if (showProgress && total > 0) " · ${progress(done, total) / 10}%" else ""
        return Notification.Builder(context, channel)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("Prism · Steam")
            .setSubText(uiStr(R.string.ludashi_downloads))
            .setContentText(detail)
            .setStyle(Notification.BigTextStyle().bigText(detail))
            .setContentIntent(pending)
            .setOnlyAlertOnce(true)
            .setOngoing(ongoing)
            .setAutoCancel(!ongoing)
            .apply {
                if (ongoing && showProgress) {
                    if (total > 0) setProgress(1000, progress(done, total), false)
                    else setProgress(0, 0, true)
                }
            }
            .build()
    }

    fun progress(done: Long, total: Long): Int =
        if (total <= 0) 0 else (done.toDouble() / total * 1000).toInt().coerceIn(0, 1000)

    fun update(
        context: Context,
        id: Int,
        channel: String,
        game: String,
        done: Long,
        total: Long,
        stage: String,
        force: Boolean = false,
        active: Boolean = true
    ) {
        val now = SystemClock.elapsedRealtime()
        if (!force && now - (last[id] ?: -2000L) < 1000) return
        last[id] = now
        runCatching {
            context.getSystemService(NotificationManager::class.java)
                .notify(id, build(context, channel, game, done, total, stage, showProgress = active))
        }
    }
}
