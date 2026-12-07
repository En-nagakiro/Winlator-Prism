package com.winlator.cmod.session;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Handler;
import android.os.SystemClock;
import android.util.Log;
import android.widget.ImageView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.preference.PreferenceManager;

import com.winlator.cmod.R;
import com.winlator.cmod.XServerDisplayActivity;
import com.winlator.cmod.container.Container;
import com.winlator.cmod.container.Shortcut;
import com.winlator.cmod.core.AppUtils;
import com.winlator.cmod.core.ContainerSessionGate;
import com.winlator.cmod.core.GameSaveManager;
import com.winlator.cmod.core.PreloaderDialog;
import com.winlator.cmod.core.PrismCrashRecovery;
import com.winlator.cmod.core.PrismNotificationIds;
import com.winlator.cmod.core.ProcessHelper;
import com.winlator.cmod.services.NotificationService;
import com.winlator.cmod.steam.SteamAchievements;
import com.winlator.cmod.steam.SteamCloud;
import com.winlator.cmod.steam.SteamSession;
import com.winlator.cmod.steam.SteamSocial;
import com.winlator.cmod.stores.StoreSessions;
import com.winlator.cmod.ui.UiStrings;
import com.winlator.cmod.xenvironment.XEnvironment;

import java.lang.ref.WeakReference;

/**
 * Owns session lifecycle, FSM exit CAS guard, prefix lease, playtime accounting,
 * foreground notification, pause/resume guest suspend policy, Steam exit sync,
 * and early-crash / manual-rescue reporting for XServerDisplayActivity.
 */
public final class SessionLifecycleAndCrashHandler {
    private static final String TAG = "SessionLifecycle";
    private static final long SAVE_INTERVAL_MS = 60_000L;

    public static final String NOTIFICATION_CHANNEL_ID = PrismNotificationIds.NOTIFICATION_CHANNEL_ID;
    public static final int NOTIFICATION_ID = PrismNotificationIds.SESSION_NOTIFICATION_ID;

    private final XServerDisplayActivity activity;
    private final GameSessionStateMachine stateMachine = new GameSessionStateMachine();

    private Handler handler;
    private PreloaderDialog preloaderDialog;
    private SharedPreferences playtimePrefs;
    private String shortcutName;
    private Runnable savePlaytimeRunnable;

    private long startTime;
    private long guestLaunchElapsedMs = 0L;
    private volatile boolean hasMappedGameWindow = false;
    private volatile boolean launchCancelled = false;
    private volatile boolean ownsSteamSessionPause = false;
    private boolean activityResumed = false;
    private boolean isPaused = false;

    private long prefixLeaseToken = 0L;
    private int prefixLeaseContainerId = -1;

    public SessionLifecycleAndCrashHandler(@NonNull XServerDisplayActivity activity) {
        this.activity = activity;
    }

    public GameSessionStateMachine getStateMachine() {
        return stateMachine;
    }

    public boolean isStopping() {
        return stateMachine.isStopping();
    }

    public boolean isActivityResumed() {
        return activityResumed;
    }

    public boolean isPaused() {
        return isPaused;
    }

    public boolean isLaunchCancelled() {
        return launchCancelled;
    }

    public boolean hasMappedGameWindow() {
        return hasMappedGameWindow;
    }

    @Nullable
    public PreloaderDialog getPreloaderDialog() {
        return preloaderDialog;
    }

    public void markSteamSessionPaused() {
        ownsSteamSessionPause = true;
    }

    public void markGameWindowMapped() {
        hasMappedGameWindow = true;
        stateMachine.onFirstFrameMapped();
    }

    public void recordGuestLaunchStarted() {
        guestLaunchElapsedMs = SystemClock.elapsedRealtime();
        stateMachine.onRunning(hasMappedGameWindow);
    }

    public void setBootStage(@NonNull BootStage stage) {
        stateMachine.onStage(stage);
        if (preloaderDialog != null) {
            int dialogStage;
            switch (stage) {
                case PREPARE_ENV:
                    dialogStage = PreloaderDialog.STAGE_PREPARE_ENV;
                    break;
                case LOAD_DRIVER:
                    dialogStage = PreloaderDialog.STAGE_LOAD_DRIVER;
                    break;
                case START_WINDOW:
                default:
                    dialogStage = PreloaderDialog.STAGE_START_WINDOW;
                    break;
            }
            preloaderDialog.setStage(dialogStage);
        }
    }

    public void initOnCreate(@NonNull Handler mainHandler, @NonNull PreloaderDialog preloader) {
        this.handler = mainHandler;
        this.preloaderDialog = preloader;
        this.startTime = System.currentTimeMillis();
        this.savePlaytimeRunnable = new Runnable() {
            @Override
            public void run() {
                savePlaytimeData();
                if (handler != null) handler.postDelayed(this, SAVE_INTERVAL_MS);
            }
        };
    }

    public void initPlaytime(@Nullable String resolvedShortcutName) {
        this.playtimePrefs = activity.getSharedPreferences("playtime_stats", Context.MODE_PRIVATE);
        this.shortcutName = resolvedShortcutName;
        incrementPlayCount();
    }

    public void configureLaunchPreloader(@NonNull Runnable onCancelExit) {
        if (preloaderDialog == null) return;
        boolean removeLoadingBarWhenBootingGames = PreferenceManager.getDefaultSharedPreferences(activity)
                .getBoolean("remove_loading_bar_when_booting_games", false);
        preloaderDialog.setLaunchCancel(() -> {
            if (isStopping()) return;
            launchCancelled = true;
            preloaderDialog.close();
            onCancelExit.run();
        });
        if (!removeLoadingBarWhenBootingGames) {
            preloaderDialog.show(R.string.starting_up);
        }
    }

    public void closePreloaderOnUiThread() {
        if (preloaderDialog != null) {
            preloaderDialog.closeOnUiThread();
        }
    }

    public boolean acquirePrefixLease(@NonNull Container container) {
        final WeakReference<XServerDisplayActivity> activityRef = new WeakReference<>(activity);
        long leaseToken = ContainerSessionGate.startOrRecover(
                container.id,
                activity,
                () -> {
                    XServerDisplayActivity host = activityRef.get();
                    return host != null && !host.isFinishing() && !host.isDestroyed();
                },
                () -> !ProcessHelper.listRunningWineProcesses().isEmpty());
        if (leaseToken == 0L) {
            int busyResId = ContainerSessionGate.isSessionActive(container.id)
                    ? R.string.prism_container_session_busy
                    : R.string.prism_container_components_busy;
            Toast.makeText(activity, busyResId, Toast.LENGTH_LONG).show();
            return false;
        }
        synchronized (this) {
            prefixLeaseToken = leaseToken;
            prefixLeaseContainerId = container.id;
        }
        StoreSessions.pauseForGame();
        return true;
    }

    public synchronized void releasePrefixLease() {
        if (prefixLeaseToken != 0L && prefixLeaseContainerId >= 0) {
            ContainerSessionGate.stop(prefixLeaseContainerId, prefixLeaseToken);
            prefixLeaseToken = 0L;
            prefixLeaseContainerId = -1;
        }
    }

    public void createNotificationChannel() {
        String name = "Winlator";
        String description = UiStrings.get(R.string.ui_winlator_xserver_messages);
        int importance = NotificationManager.IMPORTANCE_HIGH;
        NotificationChannel channel = new NotificationChannel(NOTIFICATION_CHANNEL_ID, name, importance);
        channel.setDescription(description);
        NotificationManager notificationManager = activity.getSystemService(NotificationManager.class);
        if (notificationManager != null) {
            notificationManager.createNotificationChannel(channel);
        }
    }

    public void showSessionNotification() {
        createNotificationChannel();
        Intent notificationIntent = new Intent(activity, XServerDisplayActivity.class);
        PendingIntent pendingIntent = PendingIntent.getActivity(
                activity, 0, notificationIntent, PendingIntent.FLAG_IMMUTABLE);
        NotificationCompat.Builder builder = new NotificationCompat.Builder(activity, NOTIFICATION_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_ab_gear_0011)
                .setContentTitle("Winlator")
                .setContentText("Winlator is running, do not kill or swipe this notification")
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setContentIntent(pendingIntent)
                .setAutoCancel(false)
                .setOngoing(true)
                .addAction(R.drawable.icon_exit, "Exit", NotificationService.exitPendingIntent(activity));
        NotificationManagerCompat.from(activity).notify(NOTIFICATION_ID, builder.build());
    }

    public static boolean shouldSuspendGuestOnPause(@Nullable Shortcut shortcut) {
        return shortcut == null
                || shortcut.getExtra("steamAppId").isEmpty()
                || !"RealSteam".equals(shortcut.getExtra("steamLaunchMode", "RealSteam"));
    }

    public void toggleManualPause(@Nullable ImageView pauseIcon) {
        if (isPaused) {
            ProcessHelper.resumeAllWineProcesses();
            if (pauseIcon != null) pauseIcon.setImageResource(R.drawable.icon_pause);
            isPaused = false;
            stateMachine.onResumed();
        } else {
            ProcessHelper.pauseAllWineProcesses();
            if (pauseIcon != null) pauseIcon.setImageResource(R.drawable.icon_play);
            isPaused = true;
            stateMachine.onPaused();
        }
    }

    public void handleOnResume(
            boolean inPip,
            @Nullable Shortcut shortcut,
            @Nullable XEnvironment environment,
            @NonNull Runnable onResumeSurfaceAndUi) {
        activityResumed = true;
        NotificationService.releaseKeepAliveWakeLock();

        if (!inPip) {
            // Respect user's manual Pause button across screen lock/unlock cycles,
            // and avoid SIGCONT on RealSteam sessions that stay running in background.
            if (!isPaused && shouldSuspendGuestOnPause(shortcut)) {
                ProcessHelper.resumeAllWineProcesses();
                if (environment != null) environment.onResume();
                stateMachine.onResumed();
            }
        }
        onResumeSurfaceAndUi.run();
        startTime = System.currentTimeMillis();
        if (handler != null && savePlaytimeRunnable != null) {
            handler.removeCallbacks(savePlaytimeRunnable);
            handler.postDelayed(savePlaytimeRunnable, SAVE_INTERVAL_MS);
        }
    }

    public void handleOnPauseBeforeSuper(@NonNull Runnable onPauseUiAndOverlays) {
        activityResumed = false;
        onPauseUiAndOverlays.run();
    }

    public void handleOnPauseAfterSuper(
            boolean inPip,
            @Nullable SharedPreferences preferences,
            @Nullable Shortcut shortcut,
            @Nullable XEnvironment environment,
            @NonNull Runnable onPauseDisplay) {
        boolean pauseWineInBackground = preferences == null
                || preferences.getBoolean("pause_resume_wine", true);
        boolean suspendGuest = pauseWineInBackground && shouldSuspendGuestOnPause(shortcut);

        if (!inPip) {
            onPauseDisplay.run();
            if (suspendGuest) {
                if (!isPaused) {
                    if (environment != null) environment.onPause();
                    ProcessHelper.pauseAllWineProcesses();
                    stateMachine.onPaused();
                }
            } else if (!activity.isFinishing()) {
                // User opted out of background pause or RealSteam needs active heartbeats:
                // keep Wine running smoothly with a bounded WakeLock while backgrounded.
                NotificationService.acquireKeepAliveWakeLock(activity);
            }
        }

        savePlaytimeData();
        if (handler != null && savePlaytimeRunnable != null) {
            handler.removeCallbacks(savePlaytimeRunnable);
        }
    }

    public void handleOnStop() {
        savePlaytimeData();
        if (handler != null && savePlaytimeRunnable != null) {
            handler.removeCallbacks(savePlaytimeRunnable);
        }
    }

    public void savePlaytimeData() {
        if (playtimePrefs == null) return;
        long endTime = System.currentTimeMillis();
        long playtime = Math.max(0L, endTime - startTime);

        SharedPreferences.Editor editor = playtimePrefs.edit();
        String playtimeKey = shortcutName + "_playtime";

        long totalPlaytime = playtimePrefs.getLong(playtimeKey, 0) + playtime;
        editor.putLong(playtimeKey, totalPlaytime);
        editor.apply();

        startTime = System.currentTimeMillis();
    }

    public void incrementPlayCount() {
        if (playtimePrefs == null) return;
        SharedPreferences.Editor editor = playtimePrefs.edit();
        String playCountKey = shortcutName + "_play_count";
        int playCount = playtimePrefs.getInt(playCountKey, 0) + 1;
        editor.putInt(playCountKey, playCount);
        editor.apply();
    }

    public void onGuestTerminated(
            @Nullable Integer status,
            @Nullable Container container,
            @Nullable Shortcut shortcut,
            @NonNull Runnable onExit) {
        int exitCode = status != null ? status : -1;
        if (!isStopping() && !launchCancelled && shortcut != null && container != null
                && !(exitCode == 0 && hasMappedGameWindow)) {
            long runtimeMs = guestLaunchElapsedMs > 0L
                    ? SystemClock.elapsedRealtime() - guestLaunchElapsedMs
                    : 0L;
            PrismCrashRecovery.recordIfEarlyCrash(
                    activity,
                    shortcut.file != null ? shortcut.file.getAbsolutePath() : null,
                    container.id,
                    shortcut.name,
                    exitCode,
                    runtimeMs,
                    false,
                    hasMappedGameWindow);
        }
        onExit.run();
    }

    public void recordBlackScreenExitIfNeeded(@Nullable Container container, @Nullable Shortcut shortcut) {
        if (shortcut != null && container != null && !hasMappedGameWindow && guestLaunchElapsedMs > 0L) {
            long runtimeMs = SystemClock.elapsedRealtime() - guestLaunchElapsedMs;
            PrismCrashRecovery.recordBlackScreenExit(
                    activity,
                    shortcut.file != null ? shortcut.file.getAbsolutePath() : null,
                    container.id,
                    shortcut.name,
                    runtimeMs);
        }
    }

    public void recordManualCrashRescue(@Nullable Container container, @Nullable Shortcut shortcut) {
        if (shortcut != null && container != null) {
            long runtimeMs = guestLaunchElapsedMs > 0L
                    ? SystemClock.elapsedRealtime() - guestLaunchElapsedMs
                    : 1000L;
            PrismCrashRecovery.recordManualRescue(
                    activity,
                    shortcut.file != null ? shortcut.file.getAbsolutePath() : null,
                    container.id,
                    shortcut.name,
                    runtimeMs);
        }
    }

    public void onStartupFailure(@NonNull String message, boolean recoverable, @NonNull Runnable onExit) {
        stateMachine.onCrash(message, recoverable);
        activity.runOnUiThread(() -> {
            Toast.makeText(activity, message, Toast.LENGTH_LONG).show();
            onExit.run();
        });
    }

    public void exit(
            @NonNull ExitReason reason,
            @Nullable Integer exitCode,
            @NonNull Object startupLock,
            @Nullable Shortcut shortcut,
            @NonNull Runnable onBeforeExitTeardown,
            @NonNull Runnable onStopRuntimeComponents) {
        if (!stateMachine.tryBeginStop(reason, exitCode)) return;
        onBeforeExitTeardown.run();
        NotificationManagerCompat.from(activity).cancel(NOTIFICATION_ID);
        boolean removeLoadingBar = PreferenceManager.getDefaultSharedPreferences(activity)
                .getBoolean("remove_loading_bar_when_booting_games", false);
        if (!removeLoadingBar && preloaderDialog != null) {
            preloaderDialog.showOnUiThread(R.string.shutdown);
        }

        savePlaytimeData();
        if (handler != null && savePlaytimeRunnable != null) {
            handler.removeCallbacks(savePlaytimeRunnable);
        }

        final boolean awaitSteamCloud = !launchCancelled
                && shortcut != null
                && "RealSteam".equals(shortcut.getExtra("steamLaunchMode"))
                && !shortcut.getExtra("steamAppId").isEmpty();
        String threadName = launchCancelled
                ? "CancelGameLaunch"
                : (awaitSteamCloud ? "SteamCloudShutdown" : "ExitGameSession");
        new Thread(() -> {
            try {
                synchronized (startupLock) {
                    // Wait for any in-flight startup step to notice isStopping() and unwind.
                }
                if (awaitSteamCloud) {
                    SteamCloud.awaitShutdown(activity, shortcut);
                }
            } finally {
                activity.runOnUiThread(() -> finishExitAfterSteam(shortcut, onStopRuntimeComponents));
            }
        }, threadName).start();
    }

    private void finishExitAfterSteam(
            @Nullable Shortcut shortcut,
            @NonNull Runnable onStopRuntimeComponents) {
        onStopRuntimeComponents.run();

        boolean cleanupScheduled = false;
        try {
            Thread cleanupThread = new Thread(() -> {
                try {
                    ProcessHelper.terminateAllWineProcesses();

                    long start = System.currentTimeMillis();
                    while (!ProcessHelper.listRunningWineProcesses().isEmpty()) {
                        long elapsed = System.currentTimeMillis() - start;
                        if (elapsed >= 1500L) {
                            for (String pid : ProcessHelper.listRunningWineProcesses()) {
                                try {
                                    ProcessHelper.killProcess(Integer.parseInt(pid));
                                } catch (NumberFormatException ignored) {}
                            }
                            break;
                        }
                        try {
                            Thread.sleep(50L);
                        } catch (InterruptedException ignored) {
                            break;
                        }
                    }
                    if (shortcut != null && GameSaveManager.shouldAutoBackup(activity, shortcut)) {
                        GameSaveManager.BackupResult saveResult = GameSaveManager.backup(shortcut, true);
                        if (saveResult.ok) {
                            Log.i("GameSaveManager", "Auto backup completed: " + saveResult.fileCount + " files");
                        } else {
                            Log.w("GameSaveManager", "Auto backup skipped/failed: " + saveResult.error);
                        }
                    }
                } finally {
                    releasePrefixLease();
                    closePreloaderOnUiThread();
                    activity.runOnUiThread(this::finishGameActivity);
                }
            }, "ExitProcessCleanup");
            cleanupThread.setDaemon(true);
            cleanupThread.start();
            cleanupScheduled = true;
        } finally {
            if (!cleanupScheduled) {
                releasePrefixLease();
                closePreloaderOnUiThread();
                finishGameActivity();
            }
        }
    }

    private void finishGameActivity() {
        Uri referrer = activity.getReferrer();
        boolean externalLaunch = referrer != null
                && "android-app".equals(referrer.getScheme())
                && referrer.getHost() != null
                && !activity.getPackageName().equals(referrer.getHost());
        if (activity.isTaskRoot()) {
            activity.finishAndRemoveTask();
        } else if (externalLaunch) {
            // A singleTask launch can reuse a Ludashi task with MainActivity below it.
            activity.moveTaskToBack(true);
            activity.finish();
        } else {
            AppUtils.restartApplication(activity.getApplicationContext());
        }
    }

    public void handleOnDestroy(
            @Nullable Shortcut shortcut,
            @NonNull Runnable onDestroyUiCleanup,
            @NonNull Runnable onAbnormalStopRuntimeComponents) {
        activityResumed = false;
        onDestroyUiCleanup.run();
        NotificationService.releaseKeepAliveWakeLock();
        NotificationManagerCompat.from(activity).cancel(NOTIFICATION_ID);

        // Defensive teardown if Activity is destroyed abnormally without passing through exit().
        if (stateMachine.tryBeginStop(ExitReason.ABNORMAL_DESTROY, null)) {
            onAbnormalStopRuntimeComponents.run();
            releasePrefixLease();
        }
        if (ownsSteamSessionPause) {
            ownsSteamSessionPause = false;
            if (shortcut != null && !shortcut.getExtra("steamAppId").isEmpty()) {
                SteamSocial.closeGuest();
                SteamAchievements.stop();
            }
            SteamSession.endGame(activity.getApplicationContext());
        }
    }

    public static boolean parseBoolean(@Nullable String value) {
        return "true".equalsIgnoreCase(value) || "1".equals(value) || "yes".equalsIgnoreCase(value);
    }

    public static int safeParseInt(@Nullable String s) {
        if (s == null || s.isEmpty()) return 0;
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }
}
