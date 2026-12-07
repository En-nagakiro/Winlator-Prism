package com.winlator.cmod.session;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Build;
import android.os.Handler;
import android.os.SystemClock;
import android.view.PixelCopy;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.winlator.cmod.BuildConfig;
import com.winlator.cmod.XServerDisplayActivity;
import com.winlator.cmod.container.Container;
import com.winlator.cmod.container.Shortcut;
import com.winlator.cmod.core.FileUtils;
import com.winlator.cmod.core.ProtonPackageManager;
import com.winlator.cmod.ui.report.PrismConfigCode;
import com.winlator.cmod.ui.report.PrismLiveTelemetrySnapshot;
import com.winlator.cmod.ui.report.PrismReportDialogHost;
import com.winlator.cmod.ui.report.PrismReportSnapshot;
import com.winlator.cmod.ui.report.PrismReportStore;
import com.winlator.cmod.ui.report.PrismSessionRecorder;
import com.winlator.cmod.widget.NativeX11View;
import com.winlator.cmod.widget.VulkanRendererControls;
import com.winlator.cmod.widget.WinlatorHUD;
import com.winlator.cmod.widget.XServerRendererView;

import java.io.File;
import java.util.function.Supplier;

/**
 * Tracks live FPS/GPU/FrameGen session telemetry, feeds ModernSidebar live sparkline
 * snapshots, captures PixelCopy screenshots for the Prism Performance Report, and
 * persists qualified session reports once on exit.
 */
public final class SessionTelemetryTracker {
    private final XServerDisplayActivity activity;
    private final SessionLifecycleAndCrashHandler lifecycle;
    private final DisplaySurfaceBinder displayBinder;
    private final Supplier<String> hudGraphicsFallbackSupplier;

    private Handler handler;
    private PrismSessionRecorder prismSessionRecorder = null;
    private boolean prismTelemetrySaved = false;
    private long prismLastFallbackFrames = -1L;
    private long prismLastFallbackGenFrames = -1L;
    private long prismLastFallbackTs = 0L;

    private final Runnable prismFallbackTick = new Runnable() {
        @Override
        public void run() {
            if (BuildConfig.IS_LITE || prismSessionRecorder == null || lifecycle.isStopping()) return;
            sampleFallbackTelemetry();
            if (handler != null) handler.postDelayed(this, 1000L);
        }
    };

    public SessionTelemetryTracker(
            @NonNull XServerDisplayActivity activity,
            @NonNull SessionLifecycleAndCrashHandler lifecycle,
            @NonNull DisplaySurfaceBinder displayBinder,
            @NonNull Supplier<String> hudGraphicsFallbackSupplier) {
        this.activity = activity;
        this.lifecycle = lifecycle;
        this.displayBinder = displayBinder;
        this.hudGraphicsFallbackSupplier = hudGraphicsFallbackSupplier;
    }

    public void attachHandler(@NonNull Handler mainHandler) {
        this.handler = mainHandler;
    }

    public void init(@Nullable WinlatorHUD modernHud) {
        Container container = activity.getContainer();
        Shortcut shortcut = activity.getShortcut();
        if (BuildConfig.IS_LITE || container == null) return;

        String title = shortcut != null && shortcut.name != null && !shortcut.name.isEmpty()
                ? shortcut.name
                : (container.getName() != null ? container.getName() : "Winlator Prism");
        String screen = shortcut != null
                ? shortcut.getExtra("screenSize", container.getScreenSize())
                : container.getScreenSize();
        String runtimeTitle = "";
        if (container.getWineVersion() != null) {
            ProtonPackageManager.PackageInfo pkg = ProtonPackageManager.getPackage(container.getWineVersion());
            runtimeTitle = pkg != null ? pkg.title : container.getWineVersion();
        }
        String backendTag = "X++";
        String configCode = shortcut != null
                ? PrismConfigCode.encodeFromShortcut(shortcut)
                : PrismConfigCode.encodeFromContainer(container, title);
        String fgEngine = shortcut != null
                ? shortcut.getExtra("frameGenEngine", container.getExtra("frameGenEngine", "wfg"))
                : container.getExtra("frameGenEngine", "wfg");
        int fgMult = SessionLifecycleAndCrashHandler.safeParseInt(shortcut != null
                ? shortcut.getExtra("frameGenMultiplier", container.getExtra("frameGenMultiplier", "2"))
                : container.getExtra("frameGenMultiplier", "2"));
        if (fgMult < 2 || fgMult > 4) fgMult = 2;

        prismSessionRecorder = new PrismSessionRecorder(
                activity.getApplicationContext(), title, screen, runtimeTitle, backendTag, configCode, fgEngine, fgMult
        );
        prismTelemetrySaved = false;
        prismLastFallbackFrames = -1L;
        prismLastFallbackGenFrames = -1L;
        prismLastFallbackTs = 0L;

        XServerRendererView xServerView = displayBinder.getXServerView();
        if (xServerView instanceof NativeX11View) {
            ((NativeX11View) xServerView).setSilentTelemetryEnabled(true);
        }
        attachToModernHud(modernHud);
        if (handler != null) {
            handler.removeCallbacks(prismFallbackTick);
            handler.postDelayed(prismFallbackTick, 1000L);
        }
    }

    public void attachToModernHud(@Nullable WinlatorHUD modernHud) {
        if (BuildConfig.IS_LITE || modernHud == null || prismSessionRecorder == null) return;
        modernHud.setTelemetryListener((nativeFps, outputFps, onePctLow, powerW, tempC, fgActive, fgTag, gpuName, rendererName) -> {
            if (prismSessionRecorder != null) {
                prismSessionRecorder.recordFromHud(nativeFps, outputFps, onePctLow, powerW, tempC,
                        fgActive, fgTag, gpuName, rendererName);
            }
        });
    }

    public void onHostResume() {
        if (!BuildConfig.IS_LITE && prismSessionRecorder != null) {
            prismSessionRecorder.setPaused(false);
            if (handler != null) {
                handler.removeCallbacks(prismFallbackTick);
                handler.postDelayed(prismFallbackTick, 1000L);
            }
        }
    }

    public void onHostPause() {
        if (!BuildConfig.IS_LITE && prismSessionRecorder != null) {
            prismSessionRecorder.setPaused(true);
            if (handler != null) handler.removeCallbacks(prismFallbackTick);
        }
    }

    private void sampleFallbackTelemetry() {
        XServerRendererView xServerView = displayBinder.getXServerView();
        if (BuildConfig.IS_LITE || prismSessionRecorder == null || xServerView == null) return;
        long now = SystemClock.elapsedRealtime();
        long curFrames = -1L;
        String gpu = null;
        String rend = null;

        if (xServerView instanceof NativeX11View) {
            String[] snap = ((NativeX11View) xServerView).sampleHudSnapshot();
            if (snap != null && snap.length == 4) {
                long win = 0L;
                try { win = Long.parseLong(snap[0]); } catch (Exception ignored) {}
                if (win != 0L) {
                    try { curFrames = Long.parseLong(snap[1]); } catch (Exception ignored) {}
                    rend = snap[2];
                    gpu = snap[3];
                }
            }
        }

        boolean fgActive = false;
        String fgTag = "WFG";
        long curGen = 0L;
        if (xServerView instanceof VulkanRendererControls) {
            VulkanRendererControls ctrl = (VulkanRendererControls) xServerView;
            fgActive = ctrl.isFrameGenerationEnabled();
            fgTag = "lsfg".equalsIgnoreCase(ctrl.getFrameGenerationEngine()) ? "LSFG" : "WFG";
            curGen = ctrl.getGeneratedFrameCount();
        }

        if (curFrames >= 0L) {
            if (prismLastFallbackFrames >= 0L && prismLastFallbackTs > 0L
                    && now > prismLastFallbackTs && curFrames >= prismLastFallbackFrames) {
                float dtSec = (now - prismLastFallbackTs) / 1000f;
                if (dtSec >= 0.4f) {
                    long df = curFrames - prismLastFallbackFrames;
                    long dg = (fgActive && prismLastFallbackGenFrames >= 0L && curGen >= prismLastFallbackGenFrames)
                            ? (curGen - prismLastFallbackGenFrames) : 0L;
                    float nativeFps = df / dtSec;
                    float outputFps = fgActive ? ((df + dg) / dtSec) : nativeFps;
                    prismSessionRecorder.recordFallbackSample(nativeFps, outputFps, fgActive, fgTag, gpu,
                            (rend != null && !rend.isEmpty()) ? rend : hudGraphicsFallbackSupplier.get());
                }
            }
            prismLastFallbackFrames = curFrames;
            prismLastFallbackGenFrames = curGen;
            prismLastFallbackTs = now;
        }
    }

    public void openPerformanceReport(@Nullable WinlatorHUD modernHud) {
        if (BuildConfig.IS_LITE) return;
        if (prismSessionRecorder == null) init(modernHud);
        if (prismSessionRecorder == null) return;
        final PrismReportSnapshot snapshot = prismSessionRecorder.buildSnapshot(null);

        XServerRendererView xServerView = displayBinder.getXServerView();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && xServerView != null
                && xServerView.getWidth() > 0 && xServerView.getHeight() > 0
                && xServerView.getHolder() != null && xServerView.getHolder().getSurface() != null
                && xServerView.getHolder().getSurface().isValid()
                && handler != null) {
            int capW = Math.min(1280, xServerView.getWidth());
            int capH = Math.max(1, Math.round(capW * (xServerView.getHeight() / (float) xServerView.getWidth())));
            final Bitmap bmp = Bitmap.createBitmap(capW, capH, Bitmap.Config.ARGB_8888);
            try {
                PixelCopy.request(xServerView, bmp, copyResult -> activity.runOnUiThread(() -> {
                    Bitmap finalShot = (copyResult == PixelCopy.SUCCESS) ? bmp : loadShortcutCoverFallback();
                    if (finalShot != bmp) bmp.recycle();
                    if (finalShot != null) {
                        String path = PrismReportStore.saveCachedScreenshot(activity.getApplicationContext(), finalShot);
                        PrismReportSnapshot savedSnap = prismSessionRecorder.buildSnapshot(path);
                        PrismReportStore.saveLastReport(activity.getApplicationContext(), savedSnap);
                        PrismReportDialogHost.show(activity, savedSnap, finalShot, null);
                    } else {
                        PrismReportDialogHost.show(activity, snapshot, null, null);
                    }
                }), handler);
                return;
            } catch (Throwable ignored) {
                bmp.recycle();
            }
        }
        Bitmap fallback = loadShortcutCoverFallback();
        PrismReportDialogHost.show(activity, snapshot, fallback, null);
    }

    @Nullable
    private Bitmap loadShortcutCoverFallback() {
        Shortcut shortcut = activity.getShortcut();
        if (shortcut == null || shortcut.file == null) return null;
        try {
            File dir = shortcut.file.getParentFile();
            if (dir != null) {
                String base = FileUtils.getBasename(shortcut.file.getPath());
                File banner = new File(dir, base + ".banner.png");
                if (banner.isFile()) return BitmapFactory.decodeFile(banner.getAbsolutePath());
                File cover = new File(dir, base + ".cover.png");
                if (cover.isFile()) return BitmapFactory.decodeFile(cover.getAbsolutePath());
            }
            return shortcut.icon;
        } catch (Throwable ignored) {
            return null;
        }
    }

    @NonNull
    public PrismLiveTelemetrySnapshot getLiveTelemetrySnapshot() {
        if (prismSessionRecorder == null) {
            return new PrismLiveTelemetrySnapshot();
        }
        return prismSessionRecorder.snapshotRecentTelemetry(18);
    }

    public void persistOnce() {
        if (BuildConfig.IS_LITE || prismTelemetrySaved || prismSessionRecorder == null) return;
        prismTelemetrySaved = true;
        if (handler != null) handler.removeCallbacks(prismFallbackTick);
        try {
            prismSessionRecorder.saveIfQualified(loadShortcutCoverFallback());
        } catch (Throwable ignored) {}
    }
}
