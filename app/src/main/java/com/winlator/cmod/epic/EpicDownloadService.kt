package com.winlator.cmod.epic

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import com.winlator.cmod.R

class EpicDownloadService : Service() {
    private var finished = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        EpicDownloadNotifications.channel(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val appName = intent?.getStringExtra(EXTRA_APP_NAME).orEmpty()
        val title = EpicSession.state.value.activeTitle.ifBlank { appName }
        val notification = EpicDownloadNotifications.build(this, title, stage = "Preparing")
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (error: RuntimeException) {
            android.util.Log.e("EpicDownloadService", "Failed to start foreground service", error)
            stopSelf()
            return START_NOT_STICKY
        }
        if (!EpicSettings.enabled(this) || appName.isBlank()) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (!finished) {
            EpicSession.runDownloadAsync(applicationContext, appName) {
                finished = true
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        if (!finished) EpicSession.cancelDownload()
        super.onDestroy()
    }

    companion object {
        const val NOTIFICATION_ID = 312
        private const val EXTRA_APP_NAME = "epic_app_name"

        fun start(context: Context, appName: String) {
            val intent = Intent(context, EpicDownloadService::class.java).putExtra(EXTRA_APP_NAME, appName)
            try {
                context.startForegroundService(intent)
            } catch (error: RuntimeException) {
                android.util.Log.e("EpicDownloadService", "Cannot start Epic download service", error)
            }
        }
    }
}
