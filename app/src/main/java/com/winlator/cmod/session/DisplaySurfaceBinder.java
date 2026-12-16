package com.winlator.cmod.session;

import android.app.PictureInPictureParams;
import android.content.SharedPreferences;
import android.graphics.Rect;
import android.os.Build;
import android.os.Handler;
import android.util.Log;
import android.util.Rational;
import android.view.Display;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.winlator.cmod.R;
import com.winlator.cmod.XServerDisplayActivity;
import com.winlator.cmod.container.Container;
import com.winlator.cmod.container.Shortcut;
import com.winlator.cmod.contents.AdrenotoolsManager;
import com.winlator.cmod.core.AppUtils;
import com.winlator.cmod.core.EnvVars;
import com.winlator.cmod.core.config.RendererOptionsConfig;
import com.winlator.cmod.display.AndroidDisplayInputSink;
import com.winlator.cmod.display.NativeDisplayInputSink;
import com.winlator.cmod.lsfg.LosslessScaling;
import com.winlator.cmod.math.Mathf;
import com.winlator.cmod.widget.MagnifierView;
import com.winlator.cmod.widget.NativeX11View;
import com.winlator.cmod.widget.TouchpadView;
import com.winlator.cmod.widget.VulkanRendererControls;
import com.winlator.cmod.widget.XServerRendererView;
import com.winlator.cmod.winhandler.WinHandler;
import com.winlator.cmod.xserver.ScreenInfo;

import java.io.File;

/**
 * Owns the single-track NativeX11View surface binding, display/refresh-rate configuration,
 * immersive cutout bounds, PiP mode, magnifier zoom, soft-stretch/fullscreen toggles,
 * cursor visibility, and orientation-change launch handoff.
 */
public final class DisplaySurfaceBinder {
    private static final String TAG = "DisplaySurfaceBinder";

    private final XServerDisplayActivity activity;
    private XServerRendererView xServerView;
    private AndroidDisplayInputSink inputSink;
    private MagnifierView magnifierView;

    private boolean performanceMode;
    private boolean presentRR;
    private boolean precisePresentation;
    private int textureFilter;
    private float refreshRate = 60.0f;
    private boolean softStretchEnabled = false;
    private boolean isCursorHidden = false;

    private Runnable configChangedCallback;
    private Runnable resumeDisplayRefreshRunnable;

    public DisplaySurfaceBinder(@NonNull XServerDisplayActivity activity) {
        this.activity = activity;
    }

    @Nullable
    public XServerRendererView getXServerView() {
        return xServerView;
    }

    @Nullable
    public AndroidDisplayInputSink getInputSink() {
        return inputSink;
    }

    public boolean isPerformanceMode() {
        return performanceMode;
    }

    public boolean isPresentRR() {
        return presentRR;
    }

    public boolean isPrecisePresentation() {
        return precisePresentation;
    }

    public int getTextureFilter() {
        return textureFilter;
    }

    public float getRefreshRate() {
        return refreshRate;
    }

    public void setRefreshRate(float refreshRate) {
        this.refreshRate = refreshRate;
    }

    public boolean isCursorHidden() {
        return isCursorHidden;
    }

    public void setCursorHidden(boolean cursorHidden) {
        this.isCursorHidden = cursorHidden;
    }

    public boolean isSoftStretchEnabled() {
        return softStretchEnabled;
    }

    public void setConfigChangedCallback(@Nullable Runnable callback) {
        this.configChangedCallback = callback;
    }

    public void configureWindowRefreshRate(@NonNull SharedPreferences preferences) {
        if (preferences.getBoolean("high_refresh_rate_mode", false)) {
            refreshRate = com.winlator.cmod.ui.PrismDisplayRefreshHelper.applyHighestRefreshRate(activity);
        } else {
            Display display = activity.getWindowManager().getDefaultDisplay();
            refreshRate = display != null ? display.getRefreshRate() : 60.0f;
        }
    }

    public void initDisplayConfig(
            @NonNull Container container,
            @Nullable Shortcut shortcut,
            @NonNull String screenSize,
            @NonNull WinHandler winHandler,
            boolean relativeMouseMovement) {
        performanceMode = shortcut != null
                ? shortcut.getDisplayXPerformanceMode() : container.getDisplayXPerformanceMode();
        presentRR = shortcut != null
                ? shortcut.getDisplayXPresentAtRefreshRate() : container.getDisplayXPresentAtRefreshRate();
        precisePresentation = false; // Choreographer frame timelines are selected automatically.
        textureFilter = shortcut != null
                ? shortcut.getRendererFilterMode() : container.getRendererFilterMode();
        if (textureFilter != 1) textureFilter = 0;

        inputSink = new NativeDisplayInputSink(new ScreenInfo(screenSize));
        inputSink.setWinHandler(winHandler);
        inputSink.setRelativeMouseMovement(relativeMouseMovement);
    }

    public boolean isDisplayXEnabled(@Nullable Container container, @Nullable Shortcut shortcut) {
        if (shortcut != null) return shortcut.getUseDisplayX();
        return container != null && container.getUseDisplayX();
    }

    public String getSelectedSurfaceFormat(@Nullable Container container, @Nullable Shortcut shortcut) {
        if (shortcut != null) return shortcut.getSurfaceFormat();
        return container != null ? container.getSurfaceFormat() : "rgba8";
    }

    @NonNull
    public XServerRendererView createAndAttachDisplayView(
            @NonNull FrameLayout rootView,
            @Nullable Container container,
            @Nullable Shortcut shortcut,
            @NonNull Runnable onReadyCallback) {
        rootView.setFitsSystemWindows(false);
        rootView.setPadding(0, 0, 0, 0);

        boolean useDisplayX = isDisplayXEnabled(container, shortcut);
        boolean useEGL = !useDisplayX && (shortcut != null
                ? shortcut.getRendererNative()
                : (container != null && container.getRendererNative()));

        EnvVars nativeStartupVars = new EnvVars();
        if (shortcut != null) nativeStartupVars.putAll(shortcut.getEffectiveEnvVars());
        else if (container != null) nativeStartupVars.putAll(container.getEnvVars());
        String nativeValidation = nativeStartupVars.get("WINLATOR_VULKAN_VALIDATION");
        boolean validationEnabled = SessionLifecycleAndCrashHandler.parseBoolean(nativeValidation);

        String driverId = shortcut != null ? shortcut.getRendererDriverId()
                : (container != null ? container.getRendererDriverId() : "system");
        String driverPath = "";
        String libraryName = "";
        if (!useEGL && !useDisplayX && driverId != null && !driverId.isEmpty()
                && !"system".equalsIgnoreCase(driverId)) {
            AdrenotoolsManager manager = new AdrenotoolsManager(activity);
            driverPath = manager.getDriverPath(driverId);
            libraryName = manager.ensureDriverLibrary(driverId);
            if (libraryName.isEmpty()) {
                Log.w("LudashiX11", "Selected renderer driver is unavailable: " + driverId);
                driverPath = "";
            }
        }

        String presentMode = shortcut != null ? shortcut.getRendererPresentMode()
                : (container != null ? container.getRendererPresentMode() : "fifo");
        if (useDisplayX) {
            presentMode = shortcut != null
                    ? shortcut.getDisplayXPresentMode()
                    : (container != null ? container.getDisplayXPresentMode() : "auto");
        }

        int displayXFlags = ((shortcut != null ? shortcut.getTrueDisplayX()
                : container != null && container.getTrueDisplayX()) ? 1 : 0)
                | ((shortcut != null ? shortcut.getDisplayXPerformanceMode()
                : container != null && container.getDisplayXPerformanceMode()) ? 2 : 0)
                | ((shortcut != null ? shortcut.getDisplayXPresentAtRefreshRate()
                : container != null && container.getDisplayXPresentAtRefreshRate()) ? 4 : 0);

        NativeX11View nativeView = new NativeX11View(
                activity,
                inputSink,
                validationEnabled,
                driverPath,
                libraryName,
                AppUtils.getNativeLibDir(activity),
                useDisplayX && "auto".equals(presentMode) ? 1 : RendererOptionsConfig.toVkPresentMode(presentMode),
                shortcut != null ? shortcut.getRendererSwapRB()
                        : container != null && container.getRendererSwapRB(),
                useDisplayX ? 2 : useEGL ? 1 : 0,
                displayXFlags);
        nativeView.setFilterMode(shortcut != null ? shortcut.getRendererFilterMode()
                : (container != null ? container.getRendererFilterMode() : 0));
        nativeView.setReadyCallback(onReadyCallback);

        xServerView = nativeView;
        xServerView.setCursorVisible(false);
        xServerView.setFpsLimit(
                com.winlator.cmod.core.PrismFrameRatePolicy.resolveEffectiveFpsLimit(container, shortcut));

        configureVulkanInitialEffects(container, shortcut);

        if (shortcut != null) {
            xServerView.setUnviewableWMClasses("explorer.exe");
        }

        rootView.addView(xServerView);
        return xServerView;
    }

    private void configureVulkanInitialEffects(@Nullable Container container, @Nullable Shortcut shortcut) {
        if (!supportsVulkanRendererEffects()) return;
        VulkanRendererControls vkRenderer = (VulkanRendererControls) xServerView;
        vkRenderer.setFilterMode(shortcut != null ? shortcut.getRendererFilterMode()
                : (container != null ? container.getRendererFilterMode() : 0));

        String containerFrameGen = container != null ? container.getExtra("frameGen", "0") : "0";
        String containerMultiplier = container != null
                ? container.getExtra("frameGenMultiplier", "2") : "2";
        String containerTargetRate = container != null
                ? container.getExtra("frameGenTargetRate", "-1") : "-1";
        String containerFlowScale = container != null
                ? container.getExtra("frameGenFlowScale", "70") : "70";
        boolean frameGenRequested = "1".equals(shortcut != null
                ? shortcut.getExtra("frameGen", containerFrameGen) : containerFrameGen);
        int frameGenMultiplier = SessionLifecycleAndCrashHandler.safeParseInt(shortcut != null
                ? shortcut.getExtra("frameGenMultiplier", containerMultiplier)
                : containerMultiplier);
        int frameGenTargetRate = SessionLifecycleAndCrashHandler.safeParseInt(shortcut != null
                ? shortcut.getExtra("frameGenTargetRate", containerTargetRate)
                : containerTargetRate);
        int frameGenFlowScale = SessionLifecycleAndCrashHandler.safeParseInt(shortcut != null
                ? shortcut.getExtra("frameGenFlowScale", containerFlowScale)
                : containerFlowScale);
        if (frameGenMultiplier < 2 || frameGenMultiplier > 4) frameGenMultiplier = 2;
        if (frameGenTargetRate < -1) frameGenTargetRate = -1;
        if (frameGenFlowScale < 25 || frameGenFlowScale > 100) frameGenFlowScale = 70;

        String containerEngine = container != null ? container.getExtra("frameGenEngine", "wfg") : "wfg";
        String frameGenEngine = shortcut != null
                ? shortcut.getExtra("frameGenEngine", containerEngine) : containerEngine;
        boolean useWfg = "wfg".equals(frameGenEngine);
        vkRenderer.setFrameGenerationEngine(useWfg ? "wfg" : "lsfg");
        File frameGenCache = frameGenRequested && !useWfg
                ? LosslessScaling.resolveCacheFile(activity, true) : null;
        if (frameGenRequested && !useWfg && frameGenCache == null) {
            Log.w("XServerDisplayActivity",
                    "LSFG requested but Lossless.dll shaders have not been imported");
        }
        float panelRefreshRate = activity.getWindowManager().getDefaultDisplay().getRefreshRate();
        vkRenderer.setFrameGenerationConfig(
                frameGenRequested && (useWfg || frameGenCache != null),
                frameGenCache != null ? frameGenCache.getAbsolutePath() : null,
                frameGenMultiplier, frameGenTargetRate, frameGenFlowScale,
                panelRefreshRate);
    }

    public void applyInitialStretchMode(
            @Nullable Container container,
            @Nullable Shortcut shortcut,
            @Nullable TouchpadView touchpadView) {
        if (xServerView == null) return;
        int persistedDisplayMode = resolvePersistedDisplayMode(shortcut, container, isSidebarSoftStretchSupported());
        if (persistedDisplayMode != 0) {
            if (persistedDisplayMode == 2 && xServerView instanceof VulkanRendererControls) {
                ((VulkanRendererControls) xServerView).setStretchMode(1);
                softStretchEnabled = true;
            }
            xServerView.toggleFullscreen();
            if (touchpadView != null) touchpadView.toggleFullscreen();
        }
        View initSoftButton = activity.findViewById(R.id.BTItemSoftStretch);
        if (initSoftButton != null) initSoftButton.setSelected(softStretchEnabled);
    }

    public void applyImmersiveDisplayBounds() {
        Window window = activity.getWindow();
        if (window != null) {
            WindowManager.LayoutParams params = window.getAttributes();
            int desiredCutoutMode = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
                    ? WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                    : WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            if (params.layoutInDisplayCutoutMode != desiredCutoutMode) {
                params.layoutInDisplayCutoutMode = desiredCutoutMode;
                window.setAttributes(params);
            }
        }
        AppUtils.hideSystemUI(activity);
    }

    public void onRendererSurfaceChanged(@Nullable TouchpadView touchpadView) {
        if (touchpadView != null) {
            touchpadView.updateTransformNow();
        }
    }

    /**
     * Clamps a game resolution to Android's Picture-in-Picture legal aspect-ratio range
     * (~0.4184 to 2.39) so ultra-wide (21.5:9/22:9+) or tall portrait sessions never crash PiP.
     */
    @NonNull
    public static Rational clampPipAspectRatio(int width, int height) {
        if (width <= 0 || height <= 0) return new Rational(16, 9);
        double ratio = (double) width / (double) height;
        if (ratio > 2.38) return new Rational(238, 100);
        if (ratio < 0.42) return new Rational(100, 238);
        return new Rational(width, height);
    }

    public void enterPipMode() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || inputSink == null) return;
        int w = inputSink.getScreenInfo().width;
        int h = inputSink.getScreenInfo().height;
        PictureInPictureParams.Builder builder = new PictureInPictureParams.Builder()
                .setAspectRatio(clampPipAspectRatio(w, h));
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && xServerView != null) {
            int[] loc = new int[2];
            xServerView.getLocationOnScreen(loc);
            Rect hint = new Rect(loc[0], loc[1],
                    loc[0] + xServerView.getWidth(), loc[1] + xServerView.getHeight());
            builder.setSourceRectHint(hint);
        }
        try {
            activity.enterPictureInPictureMode(builder.build());
        } catch (IllegalArgumentException | IllegalStateException e) {
            Log.w(TAG, "Unable to enter Picture-in-Picture mode for " + w + "x" + h, e);
        }
    }

    public void onPictureInPictureModeChanged(boolean isInPictureInPictureMode) {
        if (xServerView == null) return;
        xServerView.setPipMode(isInPictureInPictureMode);
        if (!isInPictureInPictureMode) {
            xServerView.post(() -> {
                if (xServerView == null) return;
                int w = xServerView.getWidth();
                int h = xServerView.getHeight();
                if (w > 0 && h > 0) xServerView.onSurfaceChanged(w, h);
            });
        }
    }

    public void applyCursorVisibility(boolean simulateTouchScreen) {
        if (xServerView != null) {
            xServerView.setCursorVisible(!isCursorHidden && !simulateTouchScreen);
        }
    }

    public boolean supportsVulkanRendererEffects() {
        return xServerView instanceof NativeX11View && ((NativeX11View) xServerView).isVulkanBackend();
    }

    public String getActiveRendererName(@Nullable Container container, @Nullable Shortcut shortcut) {
        String renderer = xServerView instanceof NativeX11View
                ? ((NativeX11View) xServerView).getBackendName()
                : (isDisplayXEnabled(container, shortcut) ? "DisplayX" : "Vulkan");
        boolean trueDisplayX = shortcut != null
                ? shortcut.getTrueDisplayX()
                : container != null && container.getTrueDisplayX();
        return "DisplayX".equals(renderer) && trueDisplayX ? "DisplayX+" : renderer;
    }

    public boolean isSidebarFullscreenStretched() {
        return xServerView != null && xServerView.isFullscreen();
    }

    public boolean isSidebarSoftStretchSupported() {
        return supportsVulkanRendererEffects();
    }

    public int getSidebarDisplayMode() {
        return softStretchEnabled && isSidebarSoftStretchSupported()
                ? 2
                : (isSidebarFullscreenStretched() ? 1 : 0);
    }

    public void setSidebarFullscreenStretched(boolean stretch, @Nullable TouchpadView touchpadView) {
        setSidebarDisplayMode(stretch ? 1 : 0, touchpadView);
    }

    public static int resolvePersistedDisplayMode(
            @Nullable Shortcut shortcut,
            @Nullable Container container,
            boolean softStretchSupported) {
        boolean stretch = false;
        String shortcutStretch = shortcut != null ? shortcut.getExtra("fullscreenStretched", null) : null;
        if (shortcutStretch != null && !shortcutStretch.isEmpty()) {
            stretch = "1".equals(shortcutStretch);
        } else if (container != null) {
            stretch = container.isFullscreenStretched();
        }
        if (!stretch) return 0;

        boolean soft = false;
        String shortcutSoft = shortcut != null ? shortcut.getExtra("softStretch", null) : null;
        if (shortcutSoft != null && !shortcutSoft.isEmpty()) {
            soft = "1".equals(shortcutSoft);
        } else if (container != null) {
            soft = "1".equals(container.getExtra("softStretch", "0"));
        }
        return (soft && softStretchSupported) ? 2 : 1;
    }

    public static void persistSidebarDisplayMode(
            @Nullable Shortcut shortcut,
            @Nullable Container container,
            int mode) {
        boolean fullscreen = mode != 0;
        boolean soft = mode == 2;
        if (shortcut != null) {
            shortcut.putExtra("fullscreenStretched", fullscreen ? "1" : "0");
            shortcut.putExtra("softStretch", soft ? "1" : "0");
            shortcut.saveData();
        } else if (container != null) {
            container.setFullscreenStretched(fullscreen);
            container.putExtra("softStretch", soft ? "1" : "0");
            container.saveData();
        }
    }

    public String getSidebarFrameGenerationEngine(@Nullable Container container, @Nullable Shortcut shortcut) {
        if (xServerView instanceof VulkanRendererControls) {
            String active = ((VulkanRendererControls) xServerView).getFrameGenerationEngine();
            if (active != null && !active.trim().isEmpty()) return active.trim();
        }
        String containerEngine = container != null ? container.getExtra("frameGenEngine", "wfg") : "wfg";
        return shortcut != null ? shortcut.getExtra("frameGenEngine", containerEngine) : containerEngine;
    }

    public void setSidebarDisplayMode(int mode, @Nullable TouchpadView touchpadView) {
        if (xServerView == null || mode < 0 || mode > 2
                || (mode == 2 && !isSidebarSoftStretchSupported())) return;
        boolean newSoft = mode == 2;
        if (xServerView instanceof VulkanRendererControls) {
            ((VulkanRendererControls) xServerView).setStretchMode(newSoft ? 1 : 0);
        }
        softStretchEnabled = newSoft;
        boolean fullscreen = mode != 0;
        if (xServerView.isFullscreen() != fullscreen) {
            xServerView.toggleFullscreen();
            if (touchpadView != null) touchpadView.toggleFullscreen();
        }
        View softButton = activity.findViewById(R.id.BTItemSoftStretch);
        if (softButton != null) softButton.setSelected(newSoft);
        persistSidebarDisplayMode(activity.getShortcut(), activity.getContainer(), mode);
    }

    public void toggleFullscreen(@Nullable TouchpadView touchpadView) {
        if (xServerView != null) {
            xServerView.toggleFullscreen();
            if (touchpadView != null) touchpadView.toggleFullscreen();
        }
    }

    public void openMagnifier() {
        if (xServerView == null || magnifierView != null) return;
        final XServerRendererView renderer = xServerView;
        FrameLayout flContainer = activity.findViewById(R.id.FLXServerDisplay);
        if (flContainer == null) return;
        magnifierView = new MagnifierView(activity);
        magnifierView.setZoomButtonCallback(value -> {
            renderer.setMagnifierZoom(Mathf.clamp(renderer.getMagnifierZoom() + value, 1.0f, 3.0f));
            magnifierView.setZoomValue(renderer.getMagnifierZoom());
        });
        magnifierView.setZoomValue(renderer.getMagnifierZoom());
        magnifierView.setHideButtonCallback(() -> {
            renderer.setMagnifierZoom(1.0f);
            flContainer.removeView(magnifierView);
            magnifierView = null;
        });
        flContainer.addView(magnifierView);
    }

    public void onConfigurationChanged(@Nullable Handler handler) {
        if (configChangedCallback != null) {
            Runnable callback = configChangedCallback;
            configChangedCallback = null;
            if (handler != null) handler.removeCallbacks(callback);
            callback.run();
        }
    }

    public void onResume(
            boolean inPip,
            @Nullable Handler handler,
            @NonNull SessionLifecycleAndCrashHandler lifecycle,
            @Nullable TouchpadView touchpadView) {
        if (inPip) return;
        if (xServerView != null) xServerView.onResume();
        if (handler != null) {
            if (resumeDisplayRefreshRunnable != null) {
                handler.removeCallbacks(resumeDisplayRefreshRunnable);
            }
            resumeDisplayRefreshRunnable = () -> {
                if (lifecycle.isStopping() || activity.isFinishing() || activity.isDestroyed()) return;
                if (xServerView != null) xServerView.requestRender();
                if (touchpadView != null) touchpadView.updateTransformNow();
            };
            handler.postDelayed(resumeDisplayRefreshRunnable, 150L);
        }
    }

    public void onPauseBeforeSuper(@Nullable Handler handler) {
        if (handler != null && resumeDisplayRefreshRunnable != null) {
            handler.removeCallbacks(resumeDisplayRefreshRunnable);
        }
    }

    public void onPauseDisplay() {
        if (xServerView != null) xServerView.onPause();
    }

    public void onDestroy(@Nullable Handler handler) {
        if (handler != null) {
            if (resumeDisplayRefreshRunnable != null) {
                handler.removeCallbacks(resumeDisplayRefreshRunnable);
            }
            if (configChangedCallback != null) {
                handler.removeCallbacks(configChangedCallback);
                configChangedCallback = null;
            }
        }
    }

    public void forceCleanup() {
        try {
            if (xServerView != null) xServerView.forceCleanup();
        } catch (Throwable ignored) {}
    }
}
