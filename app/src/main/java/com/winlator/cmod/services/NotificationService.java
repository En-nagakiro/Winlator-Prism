package com.winlator.cmod.services;

import android.app.ActivityManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;
import android.os.SystemClock;
import android.util.Log;

import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;

import com.winlator.cmod.MainActivity;
import com.winlator.cmod.R;
import com.winlator.cmod.core.ProcessHelper;

import java.util.concurrent.atomic.AtomicBoolean;

public class NotificationService extends Service {
    private static final String TAG = "WinlatorNotification";
    public static final String ACTION_EXIT = "com.winlator.cmod.action.EXIT";
    private static boolean isRunning = false;
    private final AtomicBoolean exiting = new AtomicBoolean(false);
    public static PowerManager.WakeLock wakeLock = null;

    public static boolean isRunning() {
        return isRunning;
    }

    public static boolean ensureStarted(android.content.Context context) {
        if (context == null || isRunning) return false;
        if (Build.VERSION.SDK_INT >= 33
                && ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            return false;
        }
        try {
            ContextCompat.startForegroundService(context, new Intent(context, NotificationService.class));
            return true;
        } catch (SecurityException | IllegalStateException e) {
            Log.w(TAG, "Unable to start foreground NotificationService", e);
            return false;
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        // Handle Exit before checking the notification permission. The action must still
        // work when the user has disabled notifications after the service started.
        if (intent != null && ACTION_EXIT.equals(intent.getAction())) {
            exitApplication();
            return START_NOT_STICKY;
        }
        if (exiting.get()) return START_NOT_STICKY;

        if (Build.VERSION.SDK_INT >= 33
                && ContextCompat.checkSelfPermission(this, android.Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            Log.w(TAG, "POST_NOTIFICATIONS permission not granted on API " + Build.VERSION.SDK_INT
                    + "; stopping NotificationService instead of starting foreground keep-alive. "
                    + "Grant notification permission so OEM/Android background policies do not kill running games.");
            // Satisfy the startForegroundService() contract before stopping so Android
            // does not throw ForegroundServiceDidNotStartInTimeException.
            try {
                ensureNotificationChannel();
                Notification stub = new NotificationCompat.Builder(this, com.winlator.cmod.core.PrismNotificationIds.NOTIFICATION_CHANNEL_ID)
                        .setSmallIcon(R.drawable.winlator_mark)
                        .setContentTitle(getString(R.string.app_name))
                        .setPriority(NotificationCompat.PRIORITY_LOW)
                        .build();
                startForegroundCompat(stub);
                stopForeground(STOP_FOREGROUND_REMOVE);
            } catch (SecurityException | IllegalStateException e) {
                Log.w(TAG, "Unable to complete foreground handshake before stopping", e);
            }
            isRunning = false;
            stopSelf();
            return START_NOT_STICKY;
        }

        ensureNotificationChannel();

        Intent launchIntent = new Intent(this, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent contentIntent = PendingIntent.getActivity(
                this, 0, launchIntent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        PendingIntent exitPendingIntent = exitPendingIntent(this);

        Notification notification = new NotificationCompat.Builder(this, com.winlator.cmod.core.PrismNotificationIds.NOTIFICATION_CHANNEL_ID)
                .setSmallIcon(R.drawable.winlator_mark)
                .setContentTitle(getString(R.string.app_name))
                .setContentText(getString(R.string.prism_notif_running))
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setContentIntent(contentIntent)
                .addAction(R.drawable.icon_exit, getString(R.string.exit), exitPendingIntent)
                .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
                .setOngoing(true)
                .build();

        try {
            startForegroundCompat(notification);
            isRunning = true;
        } catch (SecurityException | IllegalStateException e) {
            Log.e(TAG, "Failed to start foreground notification service on API " + Build.VERSION.SDK_INT, e);
            isRunning = false;
            stopSelf();
        }
        return START_NOT_STICKY;
    }

    private void startForegroundCompat(Notification notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                    com.winlator.cmod.core.PrismNotificationIds.MAIN_NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            );
        } else {
            startForeground(com.winlator.cmod.core.PrismNotificationIds.MAIN_NOTIFICATION_ID, notification);
        }
    }

    private void ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
        NotificationManager manager = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (manager != null && manager.getNotificationChannel(com.winlator.cmod.core.PrismNotificationIds.NOTIFICATION_CHANNEL_ID) == null) {
            NotificationChannel channel = new NotificationChannel(
                    com.winlator.cmod.core.PrismNotificationIds.NOTIFICATION_CHANNEL_ID,
                    getString(R.string.app_name),
                    NotificationManager.IMPORTANCE_LOW
            );
            manager.createNotificationChannel(channel);
        }
    }

    public static synchronized void acquireKeepAliveWakeLock(android.content.Context context) {
        try {
            if (wakeLock == null && context != null) {
                PowerManager pm = (PowerManager) context.getApplicationContext().getSystemService(POWER_SERVICE);
                if (pm != null) {
                    wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "WinlatorPrism::KeepAlive");
                    wakeLock.setReferenceCounted(false);
                }
            }
            if (wakeLock != null && !wakeLock.isHeld()) {
                // Bounded 4-hour safety timeout prevents indefinite battery drain if process crashes.
                wakeLock.acquire(4L * 60L * 60L * 1000L);
            }
        } catch (Throwable ignored) {}
    }

    public static synchronized void releaseKeepAliveWakeLock() {
        try {
            if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();
        } catch (Throwable ignored) {}
    }

    public static PendingIntent exitPendingIntent(android.content.Context context) {
        return PendingIntent.getService(context, 1,
                new Intent(context, NotificationService.class).setAction(ACTION_EXIT),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private void exitApplication() {
        if (!exiting.compareAndSet(false, true)) return;

        com.winlator.cmod.steam.SteamService.shutdown(this);
        androidx.core.app.NotificationManagerCompat.from(this).cancel(com.winlator.cmod.core.PrismNotificationIds.SESSION_NOTIFICATION_ID);
        // Do not block the service main thread while terminating Wine processes.
        new Thread(() -> {
            try {
                ProcessHelper.terminateAllWineProcesses();
                long deadline = SystemClock.uptimeMillis() + 1500;
                while (SystemClock.uptimeMillis() < deadline
                        && !ProcessHelper.listRunningWineProcesses().isEmpty()) {
                    Thread.sleep(50);
                }
                ProcessHelper.killAllWineProcesses();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                ProcessHelper.killAllWineProcesses();
            } catch (Exception e) {
                Log.w(TAG, "Unable to stop all Wine processes cleanly", e);
            } finally {
                // Remove the persistent notification and all Winlator tasks before
                // terminating the app process, including when a game is active.
                stopForeground(STOP_FOREGROUND_REMOVE);
                stopSelf();
                ActivityManager manager = (ActivityManager) getSystemService(ACTIVITY_SERVICE);
                if (manager != null) {
                    for (ActivityManager.AppTask task : manager.getAppTasks()) {
                        task.finishAndRemoveTask();
                    }
                }
                android.os.Process.killProcess(android.os.Process.myPid());
            }
        }, "WinlatorNotificationExit").start();
    }

    @Override
    public void onTaskRemoved(Intent rootIntent) {
        com.winlator.cmod.steam.SteamService.shutdown(this);
        androidx.core.app.NotificationManagerCompat.from(this).cancel(com.winlator.cmod.core.PrismNotificationIds.SESSION_NOTIFICATION_ID);
        // Clean up Wine/Subreaper child processes so swiping the task never leaves background zombies.
        try {
            ProcessHelper.terminateAllWineProcesses();
            long deadline = SystemClock.uptimeMillis() + 400;
            while (SystemClock.uptimeMillis() < deadline
                    && !ProcessHelper.listRunningWineProcesses().isEmpty()) {
                Thread.sleep(40);
            }
            ProcessHelper.killAllWineProcesses();
        } catch (Throwable ignored) {
            try { ProcessHelper.killAllWineProcesses(); } catch (Throwable ignored2) {}
        }
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
        isRunning = false;
        releaseKeepAliveWakeLock();
        android.os.Process.killProcess(android.os.Process.myPid());
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        isRunning = false;
        releaseKeepAliveWakeLock();
        wakeLock = null;
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
