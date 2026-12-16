package com.winlator.cmod.session;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.LocaleList;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.CheckBox;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.Switch;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.view.GravityCompat;
import androidx.drawerlayout.widget.DrawerLayout;

import com.winlator.cmod.BuildConfig;
import com.winlator.cmod.R;
import com.winlator.cmod.XServerDisplayActivity;
import com.winlator.cmod.container.Container;
import com.winlator.cmod.container.Shortcut;
import com.winlator.cmod.contentdialog.DebugDialog;
import com.winlator.cmod.core.ProcessHelper;
import com.winlator.cmod.core.RuntimeBackendProbe;
import com.winlator.cmod.core.WineInfo;
import com.winlator.cmod.core.WinlatorLogcatLogger;
import com.winlator.cmod.ui.ModernSidebarController;
import com.winlator.cmod.ui.ModernSidebarHost;
import com.winlator.cmod.ui.SidebarLocalization;
import com.winlator.cmod.ui.UiStrings;
import com.winlator.cmod.ui.report.PrismLiveTelemetrySnapshot;
import com.winlator.cmod.widget.FrameRating;
import com.winlator.cmod.widget.LogView;
import com.winlator.cmod.widget.NativeX11View;
import com.winlator.cmod.widget.SeekBar;
import com.winlator.cmod.widget.TouchpadView;
import com.winlator.cmod.widget.WinlatorHUD;
import com.winlator.cmod.widget.XServerRendererView;
import com.winlator.cmod.winhandler.TaskManagerSidebar;

import java.io.File;
import java.util.HashMap;

/**
 * Coordinates the DrawerLayout / ModernSidebar shell, TaskManagerSidebar, Classic/Modern HUD,
 * live RuntimeBackendProbe status polling, DebugDialog/Logcat, SidebarGraphicsBinder, and
 * SessionTelemetryTracker.
 */
public final class SessionHudAndSidebarCoordinator {
    private static final int[] SIDEBAR_PANEL_IDS = {
            R.id.LLSubInput,
            R.id.LLSubMouse,
            R.id.LLSubFPS,
            R.id.LLSubGraphics,
            R.id.LLSubScreen,
            R.id.LLSubTaskManager
    };

    private static final int[] SIDEBAR_ITEM_IDS = {
            R.id.BTItemInput,
            R.id.BTItemMouse,
            R.id.BTItemFPS,
            R.id.BTItemGraphics,
            R.id.BTItemScreen,
            R.id.BTItemTaskManager
    };

    private final XServerDisplayActivity activity;
    private final SessionLifecycleAndCrashHandler lifecycle;
    private final DisplaySurfaceBinder displayBinder;
    private final SidebarGraphicsBinder graphicsBinder;
    private final SessionTelemetryTracker telemetryTracker;

    private DrawerLayout drawerLayout;
    private ModernSidebarController modernSidebar;
    private View llSubTaskManager;
    private TaskManagerSidebar taskManagerSidebar;
    private FrameRating classicHud = null;
    private WinlatorHUD modernHud = null;
    private DebugDialog debugDialog;
    private WinlatorLogcatLogger winlatorLogcatLogger;
    private LocaleList sidebarLocales;

    private int activeSidebarItemId = R.id.BTItemFPS;
    private int activeSidebarPanelId = R.id.LLSubFPS;

    private volatile RuntimeBackendProbe.FexMode runtimeFexMode = RuntimeBackendProbe.FexMode.NA;
    private volatile boolean runtimeStatusProbeRunning;
    private volatile boolean runtimeStatusProbeStopped;
    private Thread runtimeStatusProbeThread;

    public SessionHudAndSidebarCoordinator(
            @NonNull XServerDisplayActivity activity,
            @NonNull SessionLifecycleAndCrashHandler lifecycle,
            @NonNull DisplaySurfaceBinder displayBinder) {
        this.activity = activity;
        this.lifecycle = lifecycle;
        this.displayBinder = displayBinder;
        this.graphicsBinder = new SidebarGraphicsBinder(activity, displayBinder, this::refreshSidebarControls);
        this.telemetryTracker = new SessionTelemetryTracker(
                activity, lifecycle, displayBinder, activity::getHudGraphicsFallback);
    }

    public SidebarGraphicsBinder getGraphicsBinder() {
        return graphicsBinder;
    }

    public SessionTelemetryTracker getTelemetryTracker() {
        return telemetryTracker;
    }

    @Nullable
    public DrawerLayout getDrawerLayout() {
        return drawerLayout;
    }

    public boolean isDrawerOpen() {
        return drawerLayout != null && drawerLayout.isDrawerOpen(GravityCompat.START);
    }

    public boolean isSidebarOpen() {
        return drawerLayout != null
                && (drawerLayout.isDrawerOpen(GravityCompat.START)
                || drawerLayout.isDrawerVisible(GravityCompat.START));
    }

    public void openDrawer() {
        if (drawerLayout != null && !drawerLayout.isDrawerOpen(GravityCompat.START)) {
            drawerLayout.openDrawer(GravityCompat.START);
        }
    }

    public void closeDrawers() {
        if (drawerLayout != null) drawerLayout.closeDrawers();
    }

    public void toggleDrawer() {
        if (drawerLayout == null) return;
        if (!drawerLayout.isDrawerOpen(GravityCompat.START)) {
            drawerLayout.openDrawer(GravityCompat.START);
        } else {
            drawerLayout.closeDrawers();
        }
    }

    public boolean isDebugDialogShowing() {
        return debugDialog != null && debugDialog.isShowing();
    }

    public void initDrawerAndSidebar(
            @NonNull Handler mainHandler,
            boolean enableLogs,
            @NonNull SidebarActionCallbacks callbacks) {
        telemetryTracker.attachHandler(mainHandler);
        sidebarLocales = activity.getResources().getConfiguration().getLocales();

        drawerLayout = activity.findViewById(R.id.DrawerLayout);
        drawerLayout.setOnApplyWindowInsetsListener((view, windowInsets) -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                return WindowInsets.CONSUMED;
            }
            return windowInsets.replaceSystemWindowInsets(0, 0, 0, 0);
        });
        drawerLayout.setDrawerLockMode(DrawerLayout.LOCK_MODE_LOCKED_CLOSED);
        drawerLayout.addDrawerListener(new DrawerLayout.SimpleDrawerListener() {
            @Override
            public void onDrawerSlide(View drawerView, float slideOffset) {
                if (slideOffset > 0f) callbacks.onReleasePointerForSidebar();
            }

            @Override
            public void onDrawerOpened(View drawerView) {
                callbacks.onReleasePointerForSidebar();
                if (modernSidebar != null) modernSidebar.onOpened(lifecycle.isPaused());
                else openSidebarPanel(activeSidebarItemId, activeSidebarPanelId);
            }

            @Override
            public void onDrawerClosed(View drawerView) {
                if (modernSidebar != null) modernSidebar.onClosed();
                hideAllSidebarPanels();
                callbacks.onRestorePointerAfterSidebar();
            }
        });

        llSubTaskManager = activity.findViewById(R.id.LLSubTaskManager);
        wireSidebarListeners(enableLogs, callbacks);
        modernSidebar = ModernSidebarHost.attach(activity);
    }

    public void initDebugLogging(boolean enableLogs, boolean enableWinlatorLogs, @NonNull String executableName) {
        ProcessHelper.removeAllDebugCallbacks();
        if (enableLogs || enableWinlatorLogs) LogView.setFilename(executableName);
        if (enableLogs) {
            ProcessHelper.addDebugCallback(debugDialog = new DebugDialog(activity));
        }
        if (enableWinlatorLogs) {
            winlatorLogcatLogger = new WinlatorLogcatLogger(LogView.getWinlatorLogFile(activity));
            winlatorLogcatLogger.start();
            ProcessHelper.addDebugCallback(winlatorLogcatLogger);
        }
    }

    public void onConfigurationChanged(@NonNull Configuration newConfig) {
        ModernSidebarHost.applyAdaptiveDrawerWidth(activity);
        if (sidebarLocales != null && !sidebarLocales.equals(newConfig.getLocales())) {
            sidebarLocales = newConfig.getLocales();
            UiStrings.invalidate();
            SidebarLocalization.refresh(activity.findViewById(R.id.IngameSidebarRoot));
            if (modernSidebar != null) modernSidebar.onLocaleChanged();
        }
    }

    public void setupInitialHud(
            @NonNull FrameLayout rootView,
            @NonNull XServerRendererView renderer,
            @Nullable HashMap<String, String> graphicsDriverConfig) {
        Container container = activity.getContainer();
        if (container != null) {
            int hudMode = getHudMode();
            if (hudMode == 1) {
                classicHud = new FrameRating(activity, graphicsDriverConfig);
                classicHud.setVisibility(View.GONE);
                rootView.addView(classicHud);
                renderer.setFrameRating(classicHud);
                classicHud.enableByUser();
            } else if (hudMode == 2) {
                modernHud = new WinlatorHUD(activity);
                modernHud.setVisibility(View.GONE);
                rootView.addView(modernHud);
                modernHud.enableByUser();
                renderer.setFrameRating(modernHud);
            }
        }
        if (!BuildConfig.IS_LITE) telemetryTracker.init(modernHud);
    }

    public void onResume() {
        if (modernHud != null) modernHud.onHostResume();
        telemetryTracker.onHostResume();
    }

    public void onPause() {
        if (taskManagerSidebar != null) taskManagerSidebar.stop();
        if (modernHud != null) modernHud.onHostPause();
        telemetryTracker.onHostPause();
    }

    public void onDestroy() {
        runtimeStatusProbeStopped = true;
        if (runtimeStatusProbeThread != null) runtimeStatusProbeThread.interrupt();
        if (debugDialog != null) {
            ProcessHelper.removeDebugCallback(debugDialog);
            try { if (debugDialog.isShowing()) debugDialog.dismiss(); } catch (Throwable ignored) {}
            debugDialog = null;
        }
        if (winlatorLogcatLogger != null) {
            ProcessHelper.removeDebugCallback(winlatorLogcatLogger);
            winlatorLogcatLogger.stop();
            winlatorLogcatLogger = null;
        }
        if (taskManagerSidebar != null) taskManagerSidebar.stop();
        telemetryTracker.persistOnce();
    }

    public interface SidebarActionCallbacks {
        void onSetupSidebarInputControls();
        void onOpenKeyboardFromSidebar();
        void onShowVibrationDialog();
        void onBindSidebarMouseSwitches();
        @Nullable TouchpadView getTouchpadView();
        void onReleasePointerForSidebar();
        void onRestorePointerAfterSidebar();
        void onExitClicked();
    }

    private void wireSidebarListeners(boolean enableLogs, @NonNull SidebarActionCallbacks callbacks) {
        View btItemLogs = activity.findViewById(R.id.BTItemLogs);
        if (btItemLogs != null) {
            btItemLogs.setVisibility(enableLogs ? View.VISIBLE : View.GONE);
        }

        toggleOnClick(R.id.BTItemInput, R.id.LLSubInput);
        toggleOnClick(R.id.BTItemMouse, R.id.LLSubMouse);
        toggleOnClick(R.id.BTItemFPS, R.id.LLSubFPS);
        toggleOnClick(R.id.BTItemGraphics, R.id.LLSubGraphics);
        toggleOnClick(R.id.BTItemScreen, R.id.LLSubScreen);
        openSidebarPanel(R.id.BTItemFPS, R.id.LLSubFPS);

        ViewGroup btItemPause = activity.findViewById(R.id.BTItemPause);
        if (btItemPause != null) {
            ImageView pauseIcon = (ImageView) btItemPause.getChildAt(0);
            btItemPause.setOnClickListener(v -> {
                lifecycle.toggleManualPause(pauseIcon);
                closeDrawers();
            });
        }

        View btSubKeyboard = activity.findViewById(R.id.BTSubKeyboard);
        if (btSubKeyboard != null) {
            btSubKeyboard.setOnClickListener(v -> {
                closeDrawers();
                callbacks.onOpenKeyboardFromSidebar();
            });
        }

        callbacks.onSetupSidebarInputControls();

        View btSubVibration = activity.findViewById(R.id.BTSubVibration);
        if (btSubVibration != null) {
            btSubVibration.setOnClickListener(v -> {
                callbacks.onShowVibrationDialog();
                closeDrawers();
            });
        }

        callbacks.onBindSidebarMouseSwitches();

        View btItemPipMode = activity.findViewById(R.id.BTItemPipMode);
        if (btItemPipMode != null) {
            btItemPipMode.setOnClickListener(v -> {
                displayBinder.enterPipMode();
                closeDrawers();
            });
        }

        View btItemToggleFullscreen = activity.findViewById(R.id.BTItemToggleFullscreen);
        if (btItemToggleFullscreen != null) {
            btItemToggleFullscreen.setOnClickListener(v -> {
                displayBinder.setSidebarDisplayMode(
                        displayBinder.isSidebarFullscreenStretched() ? 0 : 1,
                        callbacks.getTouchpadView());
                closeDrawers();
            });
        }

        View btItemMagnifier = activity.findViewById(R.id.BTItemMagnifier);
        if (btItemMagnifier != null) {
            btItemMagnifier.setOnClickListener(v -> {
                displayBinder.openMagnifier();
                closeDrawers();
            });
        }

        View btItemSoftStretch = activity.findViewById(R.id.BTItemSoftStretch);
        if (btItemSoftStretch != null) {
            btItemSoftStretch.setOnClickListener(v -> {
                if (displayBinder.isSidebarSoftStretchSupported()) {
                    displayBinder.setSidebarDisplayMode(
                            displayBinder.isSoftStretchEnabled() ? 1 : 2,
                            callbacks.getTouchpadView());
                }
                closeDrawers();
            });
        }

        View btItemTaskManager = activity.findViewById(R.id.BTItemTaskManager);
        if (btItemTaskManager != null) {
            btItemTaskManager.setOnClickListener(v -> {
                openSidebarPanel(R.id.BTItemTaskManager, R.id.LLSubTaskManager);
                View taskPanel = llSubTaskManager != null
                        ? llSubTaskManager : activity.findViewById(R.id.LLSubTaskManager);
                if (taskPanel != null) {
                    if (taskManagerSidebar == null) {
                        taskManagerSidebar = new TaskManagerSidebar(activity, taskPanel);
                    }
                    taskManagerSidebar.start();
                }
            });
        }

        if (btItemLogs != null) {
            btItemLogs.setOnClickListener(v -> {
                if (debugDialog != null) debugDialog.show();
                closeDrawers();
            });
        }

        View btItemExit = activity.findViewById(R.id.BTItemExit);
        if (btItemExit != null) {
            btItemExit.setOnClickListener(v -> {
                closeDrawers();
                callbacks.onExitClicked();
            });
        }
    }

    // Read-only diagnostics adapted from squalle0nhart's Ludashi Plus.
    // The bounded probe runs away from the UI thread and stops with the Activity.
    public void cancelSidebarRuntimeStatus() {
        if (runtimeStatusProbeThread != null) runtimeStatusProbeThread.interrupt();
    }

    public void requestSidebarRuntimeStatus(@Nullable WineInfo wineInfo, @Nullable String emulator) {
        Container container = activity.getContainer();
        if (runtimeStatusProbeRunning || runtimeStatusProbeStopped || container == null) return;
        runtimeStatusProbeRunning = true;
        final File root = container.getRootDir();
        runtimeStatusProbeThread = new Thread(() -> {
            try {
                for (int i = 0; i < 15 && !runtimeStatusProbeStopped; i++) {
                    runtimeFexMode = RuntimeBackendProbe.detect(root);
                    activity.runOnUiThread(() -> {
                        if (!activity.isFinishing() && !activity.isDestroyed() && modernSidebar != null) {
                            modernSidebar.onRuntimeStatusChanged();
                        }
                    });
                    if (wineInfo == null || !wineInfo.isArm64EC()
                            || !"fexcore".equalsIgnoreCase(emulator)
                            || runtimeFexMode != RuntimeBackendProbe.FexMode.NA) break;
                    Thread.sleep(1000L);
                }
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            } finally {
                runtimeStatusProbeRunning = false;
            }
        }, "runtime-status-probe");
        runtimeStatusProbeThread.setDaemon(true);
        runtimeStatusProbeThread.start();
    }

    public String[][] getSidebarRuntimeStatusRows(@Nullable WineInfo wineInfo, @Nullable String emulator) {
        Container container = activity.getContainer();
        Shortcut shortcut = activity.getShortcut();
        String renderer = displayBinder.getActiveRendererName(container, shortcut);
        XServerRendererView xServerView = displayBinder.getXServerView();
        Switch upscaler = activity.findViewById(R.id.SWEnableFSR);
        Spinner mode = activity.findViewById(R.id.SPUpscalerMode);
        boolean upscalerAvailable = displayBinder.supportsVulkanRendererEffects();
        boolean upscalerActive = upscalerAvailable && upscaler != null && upscaler.isChecked();
        boolean arm64ec = wineInfo != null && wineInfo.isArm64EC();
        boolean fex = arm64ec && "fexcore".equalsIgnoreCase(emulator);
        String version = container == null ? "" : shortcut != null
                ? shortcut.getExtra("fexcoreVersion", container.getFEXCoreVersion()) : container.getFEXCoreVersion();
        boolean detected = runtimeFexMode != RuntimeBackendProbe.FexMode.NA;
        boolean unixlibs = runtimeFexMode == RuntimeBackendProbe.FexMode.UNIXLIB;
        return new String[][]{
                {activity.getString(R.string.ui_renderer),
                        xServerView == null ? activity.getString(R.string.sidebar_starting) : renderer,
                        xServerView == null ? "off" : "active"},
                {activity.getString(R.string.sidebar_upscaler),
                        !upscalerAvailable ? activity.getString(R.string.sidebar_unavailable)
                                : upscalerActive && mode != null
                                ? activity.getString(R.string.sidebar_1_s_active, mode.getSelectedItem())
                                : activity.getString(R.string.ui_off),
                        upscalerActive ? "active" : "off"},
                {"FEXCore",
                        !arm64ec ? activity.getString(R.string.sidebar_not_applicable)
                                : !fex ? activity.getString(R.string.sidebar_off_1_s, emulator)
                                : (version == null ? "" : version + " ") + (detected
                                ? activity.getString(R.string.sidebar_active)
                                : activity.getString(R.string.sidebar_not_detected)),
                        fex ? detected ? "active" : "warning" : "off"},
                {"Unixlibs",
                        !fex ? activity.getString(R.string.sidebar_not_applicable)
                                : unixlibs ? activity.getString(R.string.sidebar_active)
                                : detected ? activity.getString(R.string.sidebar_off_dll_mode)
                                : activity.getString(R.string.sidebar_not_detected),
                        unixlibs ? "active" : fex && !detected ? "warning" : "off"}
        };
    }

    public void refreshSidebarControls() {
        if (modernSidebar != null) modernSidebar.onRuntimeStatusChanged();
    }

    public String getHudGraphicsFallback(@Nullable String graphicsDriver) {
        String backend = displayBinder.getActiveRendererName(activity.getContainer(), activity.getShortcut());
        if ("DisplayX".equals(backend) || "DisplayX+".equals(backend)) return backend;
        return "freedreno".equalsIgnoreCase(graphicsDriver) ? "freedreno" : backend;
    }

    public int getHudMode() {
        Container container = activity.getContainer();
        Shortcut shortcut = activity.getShortcut();
        if (container == null) return 0;
        String base = container.getExtra("hudMode");
        String mode = shortcut != null ? shortcut.getExtra("hudMode", base) : base;
        if (mode.isEmpty()) return container.isShowFPS() ? 2 : 0;
        int parsed = SessionLifecycleAndCrashHandler.safeParseInt(mode);
        return parsed == 1 || parsed == 2 ? parsed : 0;
    }

    public boolean isShowFPS() {
        return getHudMode() != 0;
    }

    @NonNull
    public PrismLiveTelemetrySnapshot getSidebarLiveTelemetrySnapshot() {
        return telemetryTracker.getLiveTelemetrySnapshot();
    }

    public void setupSidebarHudControls(@Nullable HashMap<String, String> graphicsDriverConfig) {
        Switch swHudMaster = activity.findViewById(R.id.SWHudMaster);
        Spinner spHudStyle = activity.findViewById(R.id.SPHudStyle);
        LinearLayout llHudStyleRow = activity.findViewById(R.id.LLHudStyleRow);
        LinearLayout llModernOptions = activity.findViewById(R.id.LLModernHudOptions);
        CheckBox cbFps = activity.findViewById(R.id.CBHudFps);
        CheckBox cbGpu = activity.findViewById(R.id.CBHudGpu);
        CheckBox cbCpuRam = activity.findViewById(R.id.CBHudCpuRam);
        CheckBox cbRam = activity.findViewById(R.id.CBHudRam);
        CheckBox cbBattTemp = activity.findViewById(R.id.CBHudBattTemp);
        CheckBox cbRenderer = activity.findViewById(R.id.CBHudRenderer);
        SeekBar sbScale = activity.findViewById(R.id.SBHudScale);
        SeekBar sbAlpha = activity.findViewById(R.id.SBHudAlpha);
        View btPerfReport = activity.findViewById(R.id.BTPerformanceReport);
        View btResetHud = activity.findViewById(R.id.BTResetHud);

        if (btPerfReport != null) {
            if (BuildConfig.IS_LITE) {
                btPerfReport.setVisibility(View.GONE);
            } else {
                btPerfReport.setOnClickListener(v -> {
                    closeDrawers();
                    telemetryTracker.openPerformanceReport(modernHud);
                });
            }
        }

        int currentMode = getHudMode();
        boolean hudOn = currentMode != 0;
        // An off HUD has no selected style yet; the first activation uses Modern.
        boolean isModern = currentMode != 1;

        if (spHudStyle != null) {
            ArrayAdapter<String> styleAdapter = createSidebarSpinnerAdapter(
                    activity, new String[]{"Classic", "Modern"}, new int[]{R.string.ui_classic, R.string.ui_modern});
            styleAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
            spHudStyle.setAdapter(styleAdapter);
            spHudStyle.setSelection(isModern ? 1 : 0, false);
        }
        if (llHudStyleRow != null) llHudStyleRow.setVisibility(hudOn ? View.VISIBLE : View.GONE);
        if (llModernOptions != null) llModernOptions.setVisibility(hudOn && isModern ? View.VISIBLE : View.GONE);

        if (modernHud != null) {
            syncModernHudSidebarUI(cbFps, cbGpu, cbCpuRam, cbRam, cbBattTemp, cbRenderer, sbScale, sbAlpha);
        }
        if (sbScale != null) sbScale.setOnValueChangeListener((sb, v, isFinal) -> {
            if (modernHud != null) modernHud.setHudScale(1f + (v - 50f) / 50f, isFinal);
        });
        if (sbAlpha != null) sbAlpha.setOnValueChangeListener((sb, v, isFinal) -> {
            if (modernHud != null) modernHud.setHudAlpha(v / 100f, isFinal);
        });
        if (btResetHud != null) btResetHud.setOnClickListener(v -> {
            if (swHudMaster != null && swHudMaster.isChecked()
                    && spHudStyle != null && spHudStyle.getSelectedItemPosition() == 1) {
                if (modernHud != null) {
                    modernHud.forceReset();
                    syncModernHudSidebarUI(cbFps, cbGpu, cbCpuRam, cbRam, cbBattTemp, cbRenderer, sbScale, sbAlpha);
                }
            }
        });

        if (swHudMaster != null) {
            swHudMaster.setChecked(hudOn);
            swHudMaster.setOnCheckedChangeListener((btn, checked) -> {
                int style = resolveSelectedStyle(spHudStyle);
                if (checked) {
                    enableHudLazily(style, graphicsDriverConfig);
                    if (llHudStyleRow != null) llHudStyleRow.setVisibility(View.VISIBLE);
                    if (llModernOptions != null) {
                        llModernOptions.setVisibility(style == 2 ? View.VISIBLE : View.GONE);
                    }
                    if (style == 2 && modernHud != null) {
                        syncModernHudSidebarUI(cbFps, cbGpu, cbCpuRam, cbRam, cbBattTemp, cbRenderer, sbScale, sbAlpha);
                    }
                    saveHudModeToContainer(style);
                } else {
                    if (classicHud != null) classicHud.disableByUser();
                    if (modernHud != null) modernHud.disableByUser();
                    if (llHudStyleRow != null) llHudStyleRow.setVisibility(View.GONE);
                    if (llModernOptions != null) llModernOptions.setVisibility(View.GONE);
                    saveHudModeToContainer(0);
                }
            });
        }

        if (spHudStyle != null) {
            spHudStyle.post(() -> spHudStyle.setOnItemSelectedListener(
                    new AdapterView.OnItemSelectedListener() {
                        @Override
                        public void onItemSelected(AdapterView<?> p, View v, int pos, long id) {
                            if (swHudMaster == null || !swHudMaster.isChecked()) return;
                            int newStyle = (pos == 1) ? 2 : 1;
                            if (classicHud != null) classicHud.disableByUser(false);
                            if (modernHud != null) modernHud.disableByUser(false);
                            enableHudLazily(newStyle, graphicsDriverConfig);
                            if (llModernOptions != null) {
                                llModernOptions.setVisibility(newStyle == 2 ? View.VISIBLE : View.GONE);
                            }
                            if (newStyle == 2 && modernHud != null) {
                                syncModernHudSidebarUI(cbFps, cbGpu, cbCpuRam, cbRam, cbBattTemp, cbRenderer, sbScale, sbAlpha);
                            }
                            saveHudModeToContainer(newStyle);
                        }

                        @Override
                        public void onNothingSelected(AdapterView<?> p) {}
                    }
            ));
        }
    }

    private void syncModernHudSidebarUI(
            CheckBox cbFps, CheckBox cbGpu, CheckBox cbCpuRam,
            CheckBox cbRam, CheckBox cbBattTemp, CheckBox cbRenderer,
            SeekBar sbScale, SeekBar sbAlpha) {
        if (modernHud == null) return;
        for (CheckBox box : new CheckBox[]{cbFps, cbGpu, cbCpuRam, cbRam, cbBattTemp, cbRenderer}) {
            if (box != null) box.setOnCheckedChangeListener(null);
        }
        modernHud.syncCheckboxes(cbFps, cbGpu, cbCpuRam, cbBattTemp, cbRenderer, cbRam);
        bindModernHudCheckboxes(cbFps, cbGpu, cbCpuRam, cbRam, cbBattTemp, cbRenderer);
        if (sbScale != null) sbScale.setValue((modernHud.getHudScale() - 1f) * 50f + 50f);
        if (sbAlpha != null) sbAlpha.setValue(modernHud.getHudAlpha() * 100f);
    }

    private void enableHudLazily(int style, @Nullable HashMap<String, String> graphicsDriverConfig) {
        FrameLayout rootView = activity.findViewById(R.id.FLXServerDisplay);
        final XServerRendererView renderer = displayBinder.getXServerView();
        if (rootView == null || renderer == null) return;

        if (style == 2) {
            if (modernHud == null) {
                modernHud = new WinlatorHUD(activity);
                modernHud.setVisibility(View.GONE);
                rootView.addView(modernHud);
            }
            renderer.setFrameRating(modernHud);
            modernHud.enableByUser();
            telemetryTracker.attachToModernHud(modernHud);
        } else {
            if (classicHud == null) {
                classicHud = new FrameRating(activity, graphicsDriverConfig);
                classicHud.setVisibility(View.GONE);
                rootView.addView(classicHud);
            }
            renderer.setFrameRating(classicHud);
            classicHud.enableByUser();
        }
    }

    private void bindModernHudCheckboxes(
            CheckBox cbFps, CheckBox cbGpu, CheckBox cbCpuRam,
            CheckBox cbRam, CheckBox cbBattTemp, CheckBox cbRenderer) {
        if (modernHud == null) return;
        if (cbFps != null) cbFps.setOnCheckedChangeListener((b, v) -> modernHud.toggleElement(0, v));
        if (cbGpu != null) cbGpu.setOnCheckedChangeListener((b, v) -> modernHud.toggleElement(2, v));
        if (cbCpuRam != null) cbCpuRam.setOnCheckedChangeListener((b, v) -> modernHud.toggleElement(3, v));
        if (cbRam != null) cbRam.setOnCheckedChangeListener((b, v) -> modernHud.toggleElement(7, v));
        if (cbBattTemp != null) cbBattTemp.setOnCheckedChangeListener((b, v) -> modernHud.toggleElement(4, v));
        if (cbRenderer != null) cbRenderer.setOnCheckedChangeListener((b, v) -> modernHud.toggleElement(6, v));
    }

    private int resolveSelectedStyle(@Nullable Spinner spHudStyle) {
        if (spHudStyle == null) return 2;
        return spHudStyle.getSelectedItemPosition() == 1 ? 2 : 1;
    }

    private void saveHudModeToContainer(int mode) {
        Container container = activity.getContainer();
        Shortcut shortcut = activity.getShortcut();
        if (container == null) return;
        if (shortcut != null) {
            shortcut.putExtra("hudMode", String.valueOf(mode));
            shortcut.saveData();
        } else {
            container.putExtra("hudMode", String.valueOf(mode));
            container.setShowFPS(mode != 0);
            container.saveData();
        }
        XServerRendererView xServerView = displayBinder.getXServerView();
        if (xServerView instanceof NativeX11View) {
            ((NativeX11View) xServerView).setHudMode(mode);
        }
    }

    private void hideAllSidebarPanels() {
        if (taskManagerSidebar != null) taskManagerSidebar.stop();
        for (int panelId : SIDEBAR_PANEL_IDS) {
            View panel = activity.findViewById(panelId);
            if (panel != null) panel.setVisibility(View.GONE);
        }
    }

    private void setSidebarActiveItem(int activeId) {
        float density = activity.getResources().getDisplayMetrics().density;
        for (int itemId : SIDEBAR_ITEM_IDS) {
            View item = activity.findViewById(itemId);
            if (item == null) continue;
            if (itemId == activeId) {
                GradientDrawable background = new GradientDrawable();
                background.setColor(Color.parseColor("#0F2D42"));
                background.setStroke((int) (1.1f * density), Color.parseColor("#0288D1"));
                background.setCornerRadius(density * 15);
                item.setBackground(background);
                item.animate().scaleX(1.025f).scaleY(1.025f).setDuration(105).start();
            } else {
                TypedValue outValue = new TypedValue();
                activity.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, outValue, true);
                item.setBackgroundResource(outValue.resourceId);
                item.animate().scaleX(1.0f).scaleY(1.0f).setDuration(90).start();
            }
        }
    }

    private void openSidebarPanel(int parentId, int subId) {
        hideAllSidebarPanels();
        View sub = subId == R.id.LLSubTaskManager && llSubTaskManager != null
                ? llSubTaskManager : activity.findViewById(subId);
        if (sub != null) {
            sub.setVisibility(View.VISIBLE);
            if (modernSidebar != null) {
                // The old sidebar is only a binding tree under Compose. Avoid
                // invisible animations and drawing invalidations on its panels.
                sub.animate().cancel();
                sub.setAlpha(1.0f);
                sub.setTranslationX(0.0f);
            } else {
                float density = activity.getResources().getDisplayMetrics().density;
                sub.setAlpha(0.0f);
                sub.setTranslationX(-8.0f * density);
                sub.animate().alpha(1.0f).translationX(0.0f).setDuration(130).start();
            }
        }
        // This updates hidden old rail buttons; Compose owns its own rail.
        if (modernSidebar == null) setSidebarActiveItem(parentId);
        if (parentId != R.id.BTItemMouse && parentId != R.id.BTItemPause) {
            activeSidebarItemId = parentId;
            activeSidebarPanelId = subId;
        }
    }

    private void toggleOnClick(int parentId, int subId) {
        View parent = activity.findViewById(parentId);
        View sub = activity.findViewById(subId);
        if (parent != null && sub != null) {
            parent.setOnClickListener(v -> openSidebarPanel(parentId, subId));
        }
    }

    public static ArrayAdapter<String> createSidebarSpinnerAdapter(
            @NonNull Context context,
            @NonNull String[] items,
            @Nullable int[] labels) {
        return new ArrayAdapter<String>(context, android.R.layout.simple_spinner_item, items) {
            @Nullable
            @Override
            public String getItem(int position) {
                return labels != null && labels[position] != 0
                        ? context.getString(labels[position]) : super.getItem(position);
            }

            @NonNull
            @Override
            public View getView(int position, @Nullable View convertView, @NonNull ViewGroup parent) {
                TextView view = (TextView) super.getView(position, convertView, parent);
                view.setTextColor(Color.parseColor("#EEF7FF"));
                view.setTextSize(14);
                view.setSingleLine(true);
                return view;
            }

            @Override
            public View getDropDownView(int position, @Nullable View convertView, @NonNull ViewGroup parent) {
                TextView view = (TextView) super.getDropDownView(position, convertView, parent);
                view.setTextColor(Color.parseColor("#EEF7FF"));
                view.setBackgroundColor(Color.parseColor("#0E2231"));
                view.setTextSize(14);
                return view;
            }
        };
    }
}
