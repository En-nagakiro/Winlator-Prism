package com.winlator.cmod;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.widget.FrameLayout;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.preference.PreferenceManager;

import com.winlator.cmod.container.Container;
import com.winlator.cmod.container.ContainerHost;
import com.winlator.cmod.container.Shortcut;
import com.winlator.cmod.core.AppUtils;
import com.winlator.cmod.core.EnvVars;
import com.winlator.cmod.core.PreloaderDialog;
import com.winlator.cmod.display.AndroidDisplayInputSink;
import com.winlator.cmod.inputcontrols.ExternalController;
import com.winlator.cmod.session.DisplaySurfaceBinder;
import com.winlator.cmod.session.ExitReason;
import com.winlator.cmod.session.GameSessionController;
import com.winlator.cmod.session.GameSessionState;
import com.winlator.cmod.session.RuntimeAssetExtractor;
import com.winlator.cmod.session.SessionHudAndSidebarCoordinator;
import com.winlator.cmod.session.SessionInputCoordinator;
import com.winlator.cmod.session.SessionLifecycleAndCrashHandler;
import com.winlator.cmod.ui.report.PrismLiveTelemetrySnapshot;
import com.winlator.cmod.widget.InputControlsView;
import com.winlator.cmod.widget.TouchpadView;
import com.winlator.cmod.widget.XServerRendererView;
import com.winlator.cmod.winhandler.WinHandler;

import kotlinx.coroutines.flow.StateFlow;

/**
 * Thin Android Activity shell for game display sessions.
 * Wires Intent/window setup, OS lifecycle & input dispatch, and delegates session
 * responsibilities to the 5 cohesive controllers in com.winlator.cmod.session.
 */
public class XServerDisplayActivity extends AppCompatActivity implements ContainerHost {

    public static String NOTIFICATION_CHANNEL_ID = SessionLifecycleAndCrashHandler.NOTIFICATION_CHANNEL_ID;
    public static int NOTIFICATION_ID = SessionLifecycleAndCrashHandler.NOTIFICATION_ID;

    private final SessionLifecycleAndCrashHandler lifecycleHandler = new SessionLifecycleAndCrashHandler(this);
    private final DisplaySurfaceBinder displayBinder = new DisplaySurfaceBinder(this);
    private final SessionHudAndSidebarCoordinator hudSidebarCoordinator =
            new SessionHudAndSidebarCoordinator(this, lifecycleHandler, displayBinder);
    private final SessionInputCoordinator inputCoordinator =
            new SessionInputCoordinator(this, lifecycleHandler, displayBinder);
    private final GameSessionController sessionController = new GameSessionController(
            this, lifecycleHandler, displayBinder, inputCoordinator, hudSidebarCoordinator);

    protected Container container;
    private Shortcut shortcut;
    private boolean graphicsControlsReady;
    private SharedPreferences preferences;
    private Handler handler;

    private final ActivityResultLauncher<Intent> controlsEditorActivityResultLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(),
            result -> inputCoordinator.onControlsEditorReturned());

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        displayBinder.applyImmersiveDisplayBounds();
        AppUtils.keepScreenOn(this);

        setContentView(R.layout.xserver_display_activity);

        preferences = PreferenceManager.getDefaultSharedPreferences(this);
        displayBinder.configureWindowRefreshRate(preferences);

        handler = new Handler(Looper.getMainLooper());
        lifecycleHandler.initOnCreate(handler, new PreloaderDialog(this));
        inputCoordinator.initOnCreate(handler, preferences);
        inputCoordinator.setSidebarOpenSupplier(hudSidebarCoordinator::isSidebarOpen);

        boolean enableLogs = preferences.getBoolean("enable_wine_debug", false)
                || preferences.getBoolean("enable_box64_logs", false);
        boolean enableWinlatorLogs = preferences.getBoolean("enable_winlator_logs", false);

        hudSidebarCoordinator.initDrawerAndSidebar(handler, enableLogs,
                new SessionHudAndSidebarCoordinator.SidebarActionCallbacks() {
                    @Override public void onSetupSidebarInputControls() { setupSidebarInputControls(); }
                    @Override public void onOpenKeyboardFromSidebar() { inputCoordinator.openSoftKeyboard(true); }
                    @Override public void onShowVibrationDialog() {
                        inputCoordinator.showVibrationDialog(sessionController.getWinHandler());
                    }
                    @Override public void onBindSidebarMouseSwitches() { inputCoordinator.bindSidebarMouseSwitches(); }
                    @Override public TouchpadView getTouchpadView() { return inputCoordinator.getTouchpadView(); }
                    @Override public void onReleasePointerForSidebar() { inputCoordinator.releasePointerForSidebar(); }
                    @Override public void onRestorePointerAfterSidebar() { inputCoordinator.restorePointerAfterSidebar(); }
                    @Override public void onExitClicked() {
                        lifecycleHandler.recordBlackScreenExitIfNeeded(container, shortcut);
                        exit(ExitReason.USER_EXIT, null);
                    }
                });

        if (!sessionController.initializeSession(
                getIntent(), preferences, enableLogs, enableWinlatorLogs,
                () -> exit(ExitReason.CANCELLED, null))) {
            finish();
            return;
        }

        sessionController.launchSession(
                handler,
                preferences,
                this::setupUI,
                this::setupSidebarInputControls,
                this::exit);
    }

    private void setupUI() {
        FrameLayout rootView = findViewById(R.id.FLXServerDisplay);
        final XServerRendererView renderer = displayBinder.createAndAttachDisplayView(
                rootView,
                container,
                shortcut,
                () -> {
                    lifecycleHandler.closePreloaderOnUiThread();
                    lifecycleHandler.getStateMachine().onRunning(lifecycleHandler.hasMappedGameWindow());
                    displayBinder.applyCursorVisibility(inputCoordinator.isSimulateTouchScreen());
                    runOnUiThread(inputCoordinator::maybeShowDirectTouchGestureHint);
                });

        inputCoordinator.attachInputViews(
                rootView,
                renderer,
                hudSidebarCoordinator.getDrawerLayout(),
                hudSidebarCoordinator::openDrawer,
                sessionController.getWinHandler());
        hudSidebarCoordinator.setupInitialHud(rootView, renderer, sessionController.getGraphicsDriverConfig());
        displayBinder.applyInitialStretchMode(container, shortcut, inputCoordinator.getTouchpadView());
        inputCoordinator.finishInputSetupAfterStretch(shortcut, sessionController.getWinHandler());

        setupSidebarHudControls();
        hudSidebarCoordinator.getGraphicsBinder().setupControls();
    }

    @Override
    public void onConfigurationChanged(@NonNull Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        hudSidebarCoordinator.onConfigurationChanged(newConfig);
        displayBinder.onConfigurationChanged(handler);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == MainActivity.EDIT_INPUT_CONTROLS_REQUEST_CODE && resultCode == Activity.RESULT_OK) {
            inputCoordinator.onControlsEditorReturned();
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        boolean inPip = isInPictureInPictureMode();
        lifecycleHandler.handleOnResume(inPip, shortcut, sessionController.getEnvironment(), () -> {
            if (!inputCoordinator.isImeOpen()) {
                displayBinder.applyImmersiveDisplayBounds();
            }
            displayBinder.onResume(inPip, handler, lifecycleHandler, inputCoordinator.getTouchpadView());
            hudSidebarCoordinator.onResume();
        });
    }

    @Override
    public void onPause() {
        lifecycleHandler.handleOnPauseBeforeSuper(() -> {
            displayBinder.onPauseBeforeSuper(handler);
            inputCoordinator.onPause();
            hudSidebarCoordinator.onPause();
        });
        super.onPause();
        lifecycleHandler.handleOnPauseAfterSuper(
                isInPictureInPictureMode(),
                preferences,
                shortcut,
                sessionController.getEnvironment(),
                displayBinder::onPauseDisplay);
    }

    @Override
    protected void onStop() {
        super.onStop();
        lifecycleHandler.handleOnStop();
    }

    @Override
    protected void onDestroy() {
        lifecycleHandler.handleOnDestroy(
                shortcut,
                () -> {
                    displayBinder.onDestroy(handler);
                    inputCoordinator.onDestroy();
                    hudSidebarCoordinator.onDestroy();
                },
                this::stopRuntimeComponents);
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        if (inputCoordinator.handleBackPressed()) return;
        if (sessionController.getEnvironment() != null) {
            hudSidebarCoordinator.toggleDrawer();
        }
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        inputCoordinator.onWindowFocusChanged(hasFocus);
    }

    @Override
    public void onPictureInPictureModeChanged(boolean isInPictureInPictureMode, Configuration newConfig) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig);
        displayBinder.onPictureInPictureModeChanged(isInPictureInPictureMode);
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
        if (inputCoordinator.shouldSwallowTouchEvent(
                hudSidebarCoordinator.isDrawerOpen(),
                hudSidebarCoordinator.isDebugDialogShowing())) {
            return true;
        }
        return super.dispatchTouchEvent(event);
    }

    @Override
    public boolean dispatchGenericMotionEvent(MotionEvent event) {
        if (hudSidebarCoordinator.isSidebarOpen()) {
            return super.dispatchGenericMotionEvent(event);
        }
        if (inputCoordinator.dispatchGenericMotionEvent(event, sessionController.getWinHandler())) {
            return true;
        }
        return super.dispatchGenericMotionEvent(event);
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (inputCoordinator.dispatchKeyEventBeforeSuper(event, sessionController.getWinHandler())) return true;
        return !ExternalController.isControllerKeyEvent(event) && super.dispatchKeyEvent(event);
    }

    private void exit(ExitReason reason, @Nullable Integer exitCode) {
        lifecycleHandler.exit(
                reason,
                exitCode,
                sessionController.getStartupLock(),
                shortcut,
                () -> {
                    inputCoordinator.releaseHeldKeys();
                    inputCoordinator.releaseIme();
                    saveSidebarGraphicsState();
                    hudSidebarCoordinator.getTelemetryTracker().persistOnce();
                },
                sessionController::stopGuestProgram,
                this::stopRuntimeComponents);
    }

    private void stopRuntimeComponents() {
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {
            inputCoordinator.releaseIme();
        }
        // LIFO teardown: stop guest & runtime environment BEFORE display fallback cleanup.
        sessionController.stopRuntimeComponents();
        displayBinder.forceCleanup();
    }

    // --- Session & Test Facade ---

    public StateFlow<GameSessionState> getSessionState() {
        return lifecycleHandler.getStateMachine().getState();
    }

    public void setSessionTarget(@Nullable Container container, @Nullable Shortcut shortcut) {
        this.container = container;
        this.shortcut = shortcut;
    }

    public boolean isGraphicsControlsReady() { return graphicsControlsReady; }

    public void setGraphicsControlsReady(boolean ready) { graphicsControlsReady = ready; }

    public void markSteamSessionPaused() { lifecycleHandler.markSteamSessionPaused(); }

    public void exitSteamLaunchFailure() { exit(ExitReason.LAUNCH_FAILURE, -1); }

    @Override
    public Container getContainer() { return container; }

    public Shortcut getShortcut() { return shortcut; }

    public AndroidDisplayInputSink getInputSink() { return displayBinder.getInputSink(); }

    public WinHandler getWinHandler() { return sessionController.getWinHandler(); }

    public XServerRendererView getXServerView() { return displayBinder.getXServerView(); }

    public InputControlsView getInputControlsView() { return inputCoordinator.getInputControlsView(); }

    public float getControlsCameraSensitivity() { return inputCoordinator.getControlsCameraSensitivity(); }

    public void setControlsCameraSensitivity(float value) { inputCoordinator.setControlsCameraSensitivity(value); }

    public void setDXWrapper(String dxwrapper) { sessionController.setDXWrapper(dxwrapper); }

    public EnvVars getOverrideEnvVars() { return sessionController.getOverrideEnvVars(); }

    public void onRendererSurfaceChanged() {
        displayBinder.onRendererSurfaceChanged(inputCoordinator.getTouchpadView());
    }

    public void assignNativeTaskAffinity(int processId, String className, boolean wow64) {
        sessionController.assignNativeTaskAffinity(processId, className, wow64);
    }

    public void onPhysicalControllerConnectionChanged(boolean hasPhysicalController) {
        inputCoordinator.onPhysicalControllerConnectionChanged(hasPhysicalController, sessionController.getWinHandler());
    }

    public void cancelSidebarRuntimeStatus() { hudSidebarCoordinator.cancelSidebarRuntimeStatus(); }

    public void requestSidebarRuntimeStatus() {
        hudSidebarCoordinator.requestSidebarRuntimeStatus(sessionController.getWineInfo(), sessionController.getEmulator());
    }

    public String getActiveRendererName() { return displayBinder.getActiveRendererName(container, shortcut); }

    public String[][] getSidebarRuntimeStatusRows() {
        return hudSidebarCoordinator.getSidebarRuntimeStatusRows(sessionController.getWineInfo(), sessionController.getEmulator());
    }

    public boolean isSidebarFullscreenStretched() { return displayBinder.isSidebarFullscreenStretched(); }

    public boolean isSidebarSoftStretchSupported() { return displayBinder.isSidebarSoftStretchSupported(); }

    public int getSidebarDisplayMode() { return displayBinder.getSidebarDisplayMode(); }

    public void setSidebarFullscreenStretched(boolean stretch) {
        displayBinder.setSidebarFullscreenStretched(stretch, inputCoordinator.getTouchpadView());
    }

    public static int resolvePersistedDisplayMode(Shortcut shortcut, Container container, boolean softStretchSupported) {
        return DisplaySurfaceBinder.resolvePersistedDisplayMode(shortcut, container, softStretchSupported);
    }

    public static void persistSidebarDisplayMode(Shortcut shortcut, Container container, int mode) {
        DisplaySurfaceBinder.persistSidebarDisplayMode(shortcut, container, mode);
    }

    public static void persistShortcutControlsProfile(com.winlator.cmod.container.Shortcut sc, com.winlator.cmod.inputcontrols.ControlsProfile profile) {
        com.winlator.cmod.session.SessionInputControlsBinder.persistShortcutControlsProfile(sc, profile);
    }

    public String getSidebarFrameGenerationEngine() {
        return displayBinder.getSidebarFrameGenerationEngine(container, shortcut);
    }

    public void setSidebarDisplayMode(int mode) {
        displayBinder.setSidebarDisplayMode(mode, inputCoordinator.getTouchpadView());
    }

    public void setRefreshRate(float refreshRate) { displayBinder.setRefreshRate(refreshRate); }

    public float getRefreshRate() { return displayBinder.getRefreshRate(); }

    public void refreshSidebarControls() { hudSidebarCoordinator.refreshSidebarControls(); }

    public String getHudGraphicsFallback() {
        return hudSidebarCoordinator.getHudGraphicsFallback(sessionController.getGraphicsDriver());
    }

    public boolean isShowFPS() { return hudSidebarCoordinator.isShowFPS(); }

    public PrismLiveTelemetrySnapshot getSidebarLiveTelemetrySnapshot() {
        return hudSidebarCoordinator.getSidebarLiveTelemetrySnapshot();
    }

    public int getSidebarPointerMode() { return inputCoordinator.getSidebarPointerMode(); }

    public void setSidebarPointerMode(int mode) { inputCoordinator.setSidebarPointerMode(mode); }

    public boolean isTouchAssistPillEnabled() { return inputCoordinator.isTouchAssistPillEnabled(); }

    public void setTouchAssistPillEnabled(boolean enabled) { inputCoordinator.setTouchAssistPillEnabled(enabled); }

    public boolean isDirectRightClickMode() { return inputCoordinator.isDirectRightClickMode(); }

    public void setDirectRightClickMode(boolean enabled) { inputCoordinator.setDirectRightClickMode(enabled); }

    public boolean isTouchLongPressRightClickEnabled() { return inputCoordinator.isTouchLongPressRightClickEnabled(); }

    public void setTouchLongPressRightClickEnabled(boolean enabled) {
        inputCoordinator.setTouchLongPressRightClickEnabled(enabled);
    }

    public boolean isTouchVisualRippleEnabled() { return inputCoordinator.isTouchVisualRippleEnabled(); }

    public void setTouchVisualRippleEnabled(boolean enabled) { inputCoordinator.setTouchVisualRippleEnabled(enabled); }

    public boolean isShortcutSession() { return shortcut != null && container != null; }

    public void triggerSidebarCrashRescue() {
        hudSidebarCoordinator.closeDrawers();
        lifecycleHandler.recordManualCrashRescue(container, shortcut);
        exit(ExitReason.CRASH_RESCUE, null);
    }

    private void setupSidebarInputControls() {
        inputCoordinator.setupSidebarInputControls(
                sessionController.getWinHandler(),
                hudSidebarCoordinator::closeDrawers,
                controlsEditorActivityResultLauncher::launch);
    }

    private void setupSidebarHudControls() {
        hudSidebarCoordinator.setupSidebarHudControls(sessionController.getGraphicsDriverConfig());
    }

    private int getHudMode() { return hudSidebarCoordinator.getHudMode(); }

    private String getGraphicsPreference(String key) {
        return hudSidebarCoordinator.getGraphicsBinder().getGraphicsPreference(key);
    }

    private void saveSidebarFrameGeneration(boolean enabled) {
        hudSidebarCoordinator.getGraphicsBinder().saveSidebarFrameGeneration(enabled);
    }

    private void saveSidebarFrameGenerationSettings(int multiplier, int targetRate, int flowScale) {
        hudSidebarCoordinator.getGraphicsBinder().saveSidebarFrameGenerationSettings(multiplier, targetRate, flowScale);
    }

    private void saveSidebarGraphicsState() {
        hudSidebarCoordinator.getGraphicsBinder().saveSidebarGraphicsState();
    }

    static boolean shouldSuspendGuestOnPause(Shortcut shortcut) {
        return SessionLifecycleAndCrashHandler.shouldSuspendGuestOnPause(shortcut);
    }

    static boolean isSidebarKey(KeyEvent event) {
        return SessionInputCoordinator.isSidebarKey(event);
    }

    static String formatWrapperVulkanVersion(String configuredVersion, String actualVersion) {
        return RuntimeAssetExtractor.formatWrapperVulkanVersion(configuredVersion, actualVersion);
    }
}
