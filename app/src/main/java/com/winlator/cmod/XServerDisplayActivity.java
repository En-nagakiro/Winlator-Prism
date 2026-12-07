package com.winlator.cmod;

import static com.winlator.cmod.core.AppUtils.showToast;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.PictureInPictureParams;
import android.graphics.Rect;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.util.Rational;
import android.util.TypedValue;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.KeyEvent;
import android.view.InputDevice;
import android.view.MotionEvent;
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
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;
import androidx.core.view.GravityCompat;
import androidx.drawerlayout.widget.DrawerLayout;
import androidx.preference.PreferenceManager;

import com.winlator.cmod.container.Container;
import com.winlator.cmod.container.ContainerManager;
import com.winlator.cmod.container.Shortcut;
import com.winlator.cmod.contentdialog.ContentDialog;
import com.winlator.cmod.contentdialog.DebugDialog;
import com.winlator.cmod.core.PrismNotificationIds;
import com.winlator.cmod.core.PrismPaths;
import com.winlator.cmod.core.config.DxvkConfigParser;
import com.winlator.cmod.core.config.GraphicsDriverConfigParser;
import com.winlator.cmod.core.config.RendererOptionsConfig;
import com.winlator.cmod.core.config.WineD3DConfigParser;
import com.winlator.cmod.contents.ContentProfile;
import com.winlator.cmod.contents.ContentsManager;
import com.winlator.cmod.contents.AdrenotoolsManager;
import com.winlator.cmod.core.AppUtils;
import com.winlator.cmod.core.DefaultVersion;
import com.winlator.cmod.core.AudioOutputSettings;
import com.winlator.cmod.core.EnvVars;
import com.winlator.cmod.core.FileUtils;
import com.winlator.cmod.core.GameSaveManager;
import com.winlator.cmod.core.GPUInformation;
import com.winlator.cmod.core.KeyValueSet;
import com.winlator.cmod.core.OnExtractFileListener;
import com.winlator.cmod.core.PreloaderDialog;
import com.winlator.cmod.core.ProcessHelper;
import com.winlator.cmod.core.StringUtils;
import com.winlator.cmod.core.TarCompressorUtils;
import com.winlator.cmod.core.WineInfo;
import com.winlator.cmod.core.WineRegistryEditor;
import com.winlator.cmod.core.WineRequestHandler;
import com.winlator.cmod.core.WineStartMenuCreator;
import com.winlator.cmod.core.WineThemeManager;
import com.winlator.cmod.core.WineUtils;
import com.winlator.cmod.core.WinlatorLogcatLogger;
import com.winlator.cmod.inputcontrols.ControlsProfile;
import com.winlator.cmod.inputcontrols.ExternalController;
import com.winlator.cmod.inputcontrols.InputControlsManager;
import com.winlator.cmod.inputcontrols.PrismControlsConfig;
import com.winlator.cmod.lsfg.LosslessScaling;
import com.winlator.cmod.math.Mathf;
import com.winlator.cmod.math.XForm;
import com.winlator.cmod.midi.MidiHandler;
import com.winlator.cmod.midi.MidiManager;
import com.winlator.cmod.session.BootStage;
import com.winlator.cmod.session.DisplaySurfaceBinder;
import com.winlator.cmod.session.ExitReason;
import com.winlator.cmod.session.SessionHudAndSidebarCoordinator;
import com.winlator.cmod.session.SessionInputCoordinator;
import com.winlator.cmod.session.SessionLifecycleAndCrashHandler;
import com.winlator.cmod.widget.FrameRating;
import com.winlator.cmod.widget.SeekBar;
import com.winlator.cmod.widget.WinlatorHUD;
import com.winlator.cmod.widget.InputControlsView;
import com.winlator.cmod.widget.LogView;
import com.winlator.cmod.widget.MagnifierView;
import com.winlator.cmod.widget.PrismImeBridgeView;
import com.winlator.cmod.widget.TouchpadView;
import com.winlator.cmod.widget.XServerRendererView;
import com.winlator.cmod.widget.NativeX11View;
import com.winlator.cmod.widget.VulkanRendererControls;
import com.winlator.cmod.winhandler.MouseEventFlags;
import com.winlator.cmod.winhandler.TaskManagerSidebar;
import com.winlator.cmod.winhandler.WinHandler;
import com.winlator.cmod.xconnector.UnixSocketConfig;
import com.winlator.cmod.xenvironment.ImageFs;
import com.winlator.cmod.xenvironment.XEnvironment;
import com.winlator.cmod.xenvironment.components.ALSAComponent;
import com.winlator.cmod.xenvironment.components.GuestProgramLauncherComponent;
import com.winlator.cmod.xenvironment.components.NativeX11Component;
import com.winlator.cmod.xenvironment.components.PulseAudioComponent;
import com.winlator.cmod.xenvironment.components.SysVSharedMemoryComponent;
import com.winlator.cmod.display.AndroidDisplayInputSink;
import com.winlator.cmod.display.NativeDisplayInputSink;
import com.winlator.cmod.display.PointerButton;
import com.winlator.cmod.xserver.ScreenInfo;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileReader;
import java.io.IOException;
import java.io.InputStream;
import java.lang.ref.WeakReference;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import cn.sherlock.com.sun.media.sound.SF2Soundbank;

public class XServerDisplayActivity extends AppCompatActivity implements com.winlator.cmod.container.ContainerHost {

    private static final HashMap<String, Boolean> WINE_XRANDR_SUPPORT_CACHE = new HashMap<>();
    private final Object startupLock = new Object();

    public static String NOTIFICATION_CHANNEL_ID = SessionLifecycleAndCrashHandler.NOTIFICATION_CHANNEL_ID;
    public static int NOTIFICATION_ID = SessionLifecycleAndCrashHandler.NOTIFICATION_ID;
    private final SessionLifecycleAndCrashHandler lifecycleHandler = new SessionLifecycleAndCrashHandler(this);
    private final DisplaySurfaceBinder displayBinder = new DisplaySurfaceBinder(this);
    private final SessionHudAndSidebarCoordinator hudSidebarCoordinator =
            new SessionHudAndSidebarCoordinator(this, lifecycleHandler, displayBinder);
    private final SessionInputCoordinator inputCoordinator =
            new SessionInputCoordinator(this, lifecycleHandler, displayBinder);

    private XEnvironment environment;
    private ContainerManager containerManager;
    protected Container container;
    private ImageFs imageFs;
    private boolean graphicsControlsReady;
    private Shortcut shortcut;
    private String graphicsDriver = Container.DEFAULT_GRAPHICS_DRIVER;
    private HashMap<String, String> graphicsDriverConfig;
    private String audioDriver = Container.DEFAULT_AUDIO_DRIVER;
    private String emulator = Container.DEFAULT_EMULATOR;
    private String dxwrapper = Container.DEFAULT_DXWRAPPER;
    private KeyValueSet dxwrapperConfig;
    private String startupSelection;
    private WineInfo wineInfo;
    private final EnvVars envVars = new EnvVars();
    private boolean firstTimeBoot = false;
    private SharedPreferences preferences;
    private OnExtractFileListener onExtractFileListener;
    private WinHandler winHandler;
    private WineRequestHandler wineRequestHandler;
    private short taskAffinityMask = 0;
    private short taskAffinityMaskWoW64 = 0;
    private String wineCpuTopologyValue = "";
    private ContentsManager contentsManager;
    private MidiHandler midiHandler;
    private String midiSoundFont = "";
    private String lc_all = "";
    private String vkbasaltConfig = "";
    private Handler handler;
    private boolean isDarkMode;
    private GuestProgramLauncherComponent guestProgramLauncherComponent;
    private EnvVars overrideEnvVars;

    public void markSteamSessionPaused() { lifecycleHandler.markSteamSessionPaused(); }

    public boolean isGraphicsControlsReady() { return graphicsControlsReady; }

    public void setGraphicsControlsReady(boolean ready) { graphicsControlsReady = ready; }

    @Override
    public void onConfigurationChanged(@NonNull Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        hudSidebarCoordinator.onConfigurationChanged(newConfig);
        displayBinder.onConfigurationChanged(handler);
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        applyImmersiveDisplayBounds();
        AppUtils.keepScreenOn(this);

        setContentView(R.layout.xserver_display_activity);

        preferences = PreferenceManager.getDefaultSharedPreferences(this);
        displayBinder.configureWindowRefreshRate(preferences);
        isDarkMode = preferences.getBoolean("dark_mode", false);

        boolean xinputDisabledFromShortcut = false;

        handler = new Handler(Looper.getMainLooper());
        lifecycleHandler.initOnCreate(handler, new PreloaderDialog(this));
        inputCoordinator.initOnCreate(handler, preferences);

        contentsManager = new ContentsManager(this);
        contentsManager.syncContents();

        boolean enableLogs = preferences.getBoolean("enable_wine_debug", false)
                || preferences.getBoolean("enable_box64_logs", false);
        boolean enableWinlatorLogs = preferences.getBoolean("enable_winlator_logs", false);

        hudSidebarCoordinator.initDrawerAndSidebar(handler, enableLogs, new SessionHudAndSidebarCoordinator.SidebarActionCallbacks() {
            @Override public void onSetupSidebarInputControls() { setupSidebarInputControls(); }
            @Override public void onOpenKeyboardFromSidebar() { inputCoordinator.openSoftKeyboard(true); }
            @Override public void onShowVibrationDialog() { inputCoordinator.showVibrationDialog(winHandler); }
            @Override public void onBindSidebarMouseSwitches() { inputCoordinator.bindSidebarMouseSwitches(); }
            @Override public TouchpadView getTouchpadView() { return inputCoordinator.getTouchpadView(); }
            @Override public void onExitClicked() {
                lifecycleHandler.recordBlackScreenExitIfNeeded(container, shortcut);
                exit(ExitReason.USER_EXIT, null);
            }
        });

        imageFs = ImageFs.find(this);

        File devInputDir = new File(imageFs.getRootDir(), "dev/input");
        if (devInputDir.exists() || devInputDir.mkdirs()) {
            for (int i = 0; i < 4; i++) {
                File eventFile = new File(devInputDir, "event" + i);
                if (eventFile.exists())
                    eventFile.delete();
            }
        }

        winHandler = new WinHandler(this);
        wineRequestHandler = new WineRequestHandler(this);
        winHandler.setFakeInputPath(devInputDir.getAbsolutePath());

        String screenSize = Container.DEFAULT_SCREEN_SIZE;
        containerManager = new ContainerManager(this);
        container = containerManager.getContainerById(getIntent().getIntExtra("container_id", 0));

        String shortcutPath = getIntent().getStringExtra("shortcut_path");
        Log.d("XServerDisplayActivity", "Shortcut Path: " + shortcutPath);

        int containerId = getIntent().getIntExtra("container_id", 0);
        Log.d("XServerDisplayActivity", "Container ID from Intent: " + containerId);
        if (containerId == 0) {
            Log.d("XServerDisplayActivity", "Container ID is 0, attempting to parse from .desktop file");

        }

        if (containerId == 0 && shortcutPath != null && !shortcutPath.isEmpty()) {
            File shortcutFile = new File(shortcutPath);
            containerId = parseContainerIdFromDesktopFile(shortcutFile);
            Log.d("XServerDisplayActivity", "Parsed Container ID from .desktop file: " + containerId);
        }

        String resolvedShortcutName = getIntent().getStringExtra("shortcut_name");

        if (shortcutPath != null && !shortcutPath.isEmpty()) {
            if (resolvedShortcutName == null || resolvedShortcutName.isEmpty()) {
                resolvedShortcutName = parseShortcutNameFromDesktopFile(new File(shortcutPath));
                Log.d("XServerDisplayActivity", "Parsed Shortcut Name from .desktop file: " + resolvedShortcutName);
            }
        } else {
            Log.d("XServerDisplayActivity", "No shortcut path provided, skipping shortcut parsing.");
        }

        lifecycleHandler.initPlaytime(resolvedShortcutName);

        Log.d("XServerDisplayActivity", "Final Container ID: " + containerId);

        container = containerManager.getContainerById(containerId);

        if (container == null) {
            Log.e("XServerDisplayActivity", "Failed to retrieve container with ID: " + containerId);
            finish();
            return;
        }

        if (!lifecycleHandler.acquirePrefixLease(container)) {
            finish();
            return;
        }
        containerManager.activateContainer(container);

        if (shortcutPath != null && !shortcutPath.isEmpty()) {
            shortcut = new Shortcut(container, new File(shortcutPath));
            if (!com.winlator.cmod.steam.SteamLaunch.canLaunch(this, shortcut)) {
                android.widget.Toast.makeText(this, "Configure the Steam game first, then enable Steam and sign in if required.", android.widget.Toast.LENGTH_LONG).show();
                lifecycleHandler.releasePrefixLease();
                finish(); return;
            }
        }

        if (shortcut == null) Shortcut.preserveContainerGameSettings(container);

        taskAffinityMask = (short) ProcessHelper.getAffinityMask(container.getCPUList(true));
        taskAffinityMaskWoW64 = (short) ProcessHelper.getAffinityMask(container.getCPUListWoW64(true));

        String affinityCpuList = container.getCPUList(true);

        if (shortcut != null) {
            affinityCpuList = shortcut.getExtra("cpuList", container.getCPUList(true));
            taskAffinityMask = (short) ProcessHelper.getAffinityMask(affinityCpuList);
            taskAffinityMaskWoW64 = taskAffinityMask;
        }

        boolean syncCpuTopology = shortcut != null
                ? shortcut.getExtra("syncCpuTopology", container.isSyncCpuTopology() ? "1" : "").equals("1")
                : container.isSyncCpuTopology();

        wineCpuTopologyValue = "";
        if (syncCpuTopology && affinityCpuList != null && !affinityCpuList.isEmpty()) {
            int coreCount = affinityCpuList.split(",").length;
            wineCpuTopologyValue = coreCount + ":" + affinityCpuList;
        }

        String wmClass = shortcut != null ? shortcut.getExtra("wmClass", "") : "";
        Log.d("XServerDisplayActivity", "Startup wmClass: " + wmClass);

        firstTimeBoot = container.getExtra("imgVersion").isEmpty();

        String wineVersion = container.getWineVersion();
        wineInfo = WineInfo.fromIdentifier(this, contentsManager, wineVersion);

        imageFs.setWinePath(wineInfo.path);

        hudSidebarCoordinator.initDebugLogging(enableLogs, enableWinlatorLogs, getExecutable());

        graphicsDriver = container.getGraphicsDriver();
        String graphicsDriverConfig = container.getGraphicsDriverConfig();
        audioDriver = Container.normalizeAudioDriver(container.getAudioDriver());
        emulator = container.getEmulator();
        midiSoundFont = container.getMIDISoundFont();
        dxwrapper = container.getDXWrapper();
        String dxwrapperConfig = container.getDXWrapperConfig();
        screenSize = container.getScreenSize();
        winHandler.setInputType((byte) container.getInputType());
        lc_all = container.getLC_ALL();

        Intent intent = getIntent();
        Log.d("XServerDisplayActivity", "Intent Extras: " + intent.getExtras());

        if (shortcut != null) {
            shortcut.putExtra("lastRunAt", String.valueOf(System.currentTimeMillis()));
            shortcut.saveData();

            graphicsDriver = shortcut.getExtra("graphicsDriver", container.getGraphicsDriver());
            graphicsDriverConfig = shortcut.getExtra("graphicsDriverConfig", container.getGraphicsDriverConfig());
            audioDriver = shortcut.getAudioDriver();
            emulator = shortcut.getExtra("emulator", container.getEmulator());
            dxwrapper = shortcut.getExtra("dxwrapper", container.getDXWrapper());
            dxwrapperConfig = shortcut.getExtra("dxwrapperConfig", container.getDXWrapperConfig());
            screenSize = shortcut.getExtra("screenSize", container.getScreenSize());
            lc_all = shortcut.getExtra("lc_all", container.getLC_ALL());
            midiSoundFont = shortcut.getExtra("midiSoundFont", container.getMIDISoundFont());
            String inputType = shortcut.getExtra("inputType");
            if (!inputType.isEmpty())
                winHandler.setInputType(Byte.parseByte(inputType));
            String xinputDisabledString = shortcut.getExtra("disableXinput", "false");
            xinputDisabledFromShortcut = SessionLifecycleAndCrashHandler.parseBoolean(xinputDisabledString);

            winHandler.setXInputDisabled(xinputDisabledFromShortcut);
            String sharpnessEffect = shortcut.getExtra("sharpnessEffect", "None");
            if (!sharpnessEffect.equals("None")) {
                double sharpnessLevel = Double.parseDouble(shortcut.getExtra("sharpnessLevel", "100"));
                double sharpnessDenoise = Double.parseDouble(shortcut.getExtra("sharpnessDenoise", "100"));
                vkbasaltConfig = "effects=" + sharpnessEffect.toLowerCase() + ";" + "casSharpness="
                        + sharpnessLevel / 100 + ";" + "dlsSharpness=" + sharpnessLevel / 100 + ";" + "dlsDenoise="
                        + sharpnessDenoise / 100 + ";" + "enableOnLaunch=True";
            }
            Log.d("XServerDisplayActivity", "XInput Disabled from Shortcut: " + xinputDisabledFromShortcut);
        }
        inputCoordinator.applyInitialPointerSettings(container, shortcut);

        this.graphicsDriverConfig = GraphicsDriverConfigParser.parseGraphicsDriverConfig(graphicsDriverConfig);
        this.dxwrapperConfig = DxvkConfigParser.parseConfig(dxwrapperConfig, DefaultVersion.DXVK, DefaultVersion.VKD3D);

        if (!wineInfo.isWin64()) {
            onExtractFileListener = (file, size) -> {
                String path = file.getPath();
                if (path.contains("system32/"))
                    return null;
                return new File(path.replace("syswow64/", "system32/"));
            };
        }

        lifecycleHandler.configureLaunchPreloader(() -> exit(ExitReason.CANCELLED, null));

        displayBinder.initDisplayConfig(
                container, shortcut, screenSize, winHandler, inputCoordinator.isRelativeMouseMovement());

        if (!midiSoundFont.equals("")) {
            try {
                final InputStream in;
                if (midiSoundFont.equals(MidiManager.DEFAULT_SF2_FILE)) {
                    in = getAssets().open(MidiManager.SF2_ASSETS_DIR + "/" + midiSoundFont);
                } else {
                    in = null;
                }
                MidiManager.OnMidiLoadedCallback callback = new MidiManager.OnMidiLoadedCallback() {
                    @Override
                    public void onSuccess(SF2Soundbank soundbank) {
                        midiHandler = new MidiHandler();
                        midiHandler.setSoundBank(soundbank);
                        midiHandler.start();
                    }

                    @Override
                    public void onFailed(Exception e) {
                        if (in != null) {
                            try {
                                in.close();
                            } catch (Exception e2) {
                            }
                        }
                    }
                };
                if (midiSoundFont.equals(MidiManager.DEFAULT_SF2_FILE)) {
                    MidiManager.load(in, callback);
                } else {
                    MidiManager.load(new File(MidiManager.getSoundFontDir(this), midiSoundFont), callback);
                }
            } catch (Exception e) {
            }
        }

        String controlsProfile = shortcut != null ? shortcut.getExtra("controlsProfile", "") : "";

        lifecycleHandler.showSessionNotification();

        Runnable runnable = () -> {
            if (lifecycleHandler.isStopping() || isFinishing() || isDestroyed()) return;
            setupUI();
            setupSidebarInputControls();
            if (controlsProfile.isEmpty()) {
                inputCoordinator.simulateConfirmInputControlsDialog(winHandler);
            }
            Executors.newSingleThreadExecutor().execute(() -> {
                synchronized (startupLock) {
                    if (lifecycleHandler.isStopping()) return;
                    try {
                        lifecycleHandler.setBootStage(BootStage.PREPARE_ENV);
                        setupWineSystemFiles();
                        if (lifecycleHandler.isStopping()) return;
                        lifecycleHandler.setBootStage(BootStage.LOAD_DRIVER);
                        try {
                            extractGraphicsDriverFiles();
                        } catch (IllegalStateException error) {
                            Log.e("OpenGLDriver", "Driver startup failed", error);
                            lifecycleHandler.onStartupFailure(error.getMessage(), true,
                                    () -> exit(ExitReason.LAUNCH_FAILURE, -1));
                            return;
                        }
                        if (lifecycleHandler.isStopping()) return;
                        lifecycleHandler.setBootStage(BootStage.START_WINDOW);
                        try {
                            setupXEnvironment();
                        } catch (IllegalStateException e) {
                            Log.e("LudashiX11", "Display startup failed", e);
                            lifecycleHandler.onStartupFailure(e.getMessage(), true,
                                    () -> exit(ExitReason.LAUNCH_FAILURE, -1));
                        }
                    } catch (Throwable t) {
                        Log.e("XServerDisplayActivity", "Container startup failed", t);
                        String message = t.getMessage();
                        if (message == null || message.trim().isEmpty()) {
                            message = t.getClass().getSimpleName();
                        }
                        lifecycleHandler.onStartupFailure(message, false,
                                () -> exit(ExitReason.LAUNCH_FAILURE, -1));
                    }
                }
            });
        };

        final AtomicBoolean launchStarted = new AtomicBoolean(false);
        final Runnable launchOnce = () -> {
            displayBinder.setConfigChangedCallback(null);
            if (launchStarted.compareAndSet(false, true)) {
                runnable.run();
            }
        };

        AndroidDisplayInputSink sink = displayBinder.getInputSink();
        if (sink != null && sink.getScreenInfo().height > sink.getScreenInfo().width) {
            boolean alreadyPortrait = getResources().getConfiguration().orientation == Configuration.ORIENTATION_PORTRAIT;
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
            if (alreadyPortrait) {
                launchOnce.run();
            } else {
                displayBinder.setConfigChangedCallback(launchOnce);
                handler.postDelayed(launchOnce, 500L);
            }
        } else {
            launchOnce.run();
        }
    }

    private int parseContainerIdFromDesktopFile(File desktopFile) {
        int containerId = 0;
        if (desktopFile.exists()) {
            try (BufferedReader reader = new BufferedReader(new FileReader(desktopFile))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    if (line.startsWith("container_id:")) {
                        containerId = Integer.parseInt(line.split(":")[1].trim());
                        break;
                    }
                }
            } catch (IOException | NumberFormatException e) {
                Log.e("XServerDisplayActivity", "Error parsing container_id from .desktop file", e);
            }
        }
        return containerId;
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == MainActivity.EDIT_INPUT_CONTROLS_REQUEST_CODE && resultCode == Activity.RESULT_OK) {
            inputCoordinator.onControlsEditorReturned();
        }
    }

    static boolean shouldSuspendGuestOnPause(Shortcut shortcut) {
        return SessionLifecycleAndCrashHandler.shouldSuspendGuestOnPause(shortcut);
    }

    @Override
    public void onResume() {
        super.onResume();
        boolean inPip = isInPictureInPictureMode();
        lifecycleHandler.handleOnResume(inPip, shortcut, environment, () -> {
            if (!inputCoordinator.isImeOpen()) {
                applyImmersiveDisplayBounds();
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
                environment,
                displayBinder::onPauseDisplay);
    }

    @Override
    public void onPictureInPictureModeChanged(boolean isInPictureInPictureMode,
            Configuration newConfig) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig);
        displayBinder.onPictureInPictureModeChanged(isInPictureInPictureMode);
    }

    public void exitSteamLaunchFailure() {
        exit(ExitReason.LAUNCH_FAILURE, -1);
    }

    private void exit() {
        exit(ExitReason.USER_EXIT, null);
    }

    private void exit(ExitReason reason, @Nullable Integer exitCode) {
        lifecycleHandler.exit(
                reason,
                exitCode,
                startupLock,
                shortcut,
                () -> {
                    inputCoordinator.releaseHeldKeys();
                    saveSidebarGraphicsState();
                    hudSidebarCoordinator.getTelemetryTracker().persistOnce();
                },
                this::stopRuntimeComponents);
    }

    private void stopRuntimeComponents() {
        inputCoordinator.releaseIme();
        displayBinder.forceCleanup();
        try { if (midiHandler != null) midiHandler.stop(); } catch (Throwable ignored) {}
        try { if (environment != null) environment.stopEnvironmentComponents(); } catch (Throwable ignored) {}
        try { if (winHandler != null) winHandler.stop(); } catch (Throwable ignored) {}
        try { if (wineRequestHandler != null) wineRequestHandler.stop(); } catch (Throwable ignored) {}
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
    protected void onStop() {
        super.onStop();
        lifecycleHandler.handleOnStop();
    }

    @Override
    public void onBackPressed() {
        if (inputCoordinator.handleBackPressed()) return;
        if (environment != null) {
            hudSidebarCoordinator.toggleDrawer();
        }
    }

    private void applyImmersiveDisplayBounds() {
        displayBinder.applyImmersiveDisplayBounds();
    }

    public void onRendererSurfaceChanged() {
        displayBinder.onRendererSurfaceChanged(inputCoordinator.getTouchpadView());
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        inputCoordinator.onWindowFocusChanged(hasFocus);
    }

    private void setupWineSystemFiles() {
        String imgVersion = String.valueOf(imageFs.getVersion());
        boolean containerDataChanged = false;

        if (!container.getExtra("imgVersion").equals(imgVersion)) {
            applyGeneralPatches(container);
            container.putExtra("imgVersion", imgVersion);
            containerDataChanged = true;
        }

        String dxwrapper = this.dxwrapper;

        if (dxwrapper.contains("dxvk")) {
            // These optional DXVK variants are no longer bundled with the APK.
            // Keep user-installed versions working, but migrate legacy selections at launch
            // to their bundled base version instead of attempting extraction of a missing asset.
            String selectedDXVK = dxwrapperConfig.get("version");
            String bundledFallback = null;
            if ("1.10.3-arm64ec-async".equals(selectedDXVK) || "1.11.1-sarek".equals(selectedDXVK)) {
                bundledFallback = "1.10.3";
            } else if ("2.3.1-arm64ec-gplasync".equals(selectedDXVK)) {
                bundledFallback = "2.3.1";
            }
            if (bundledFallback != null
                    && contentsManager.getProfileByEntryName("dxvk-" + selectedDXVK) == null) {
                Log.w(TAG, "DXVK " + selectedDXVK + " is no longer bundled; using " + bundledFallback);
                dxwrapperConfig.put("version", bundledFallback);
                // An old async-specific selection must not leave async-specific switches enabled.
                dxwrapperConfig.put("async", "0");
                dxwrapperConfig.put("asyncCache", "0");
            }
            String dxvkVer = dxwrapperConfig.get("version");
            if (dxvkVer.isEmpty()) dxvkVer = DefaultVersion.DXVK;
            String vkd3dVer = dxwrapperConfig.get("vkd3dVersion");
            if (vkd3dVer.isEmpty()) vkd3dVer = DefaultVersion.VKD3D;
            String ddrawrapper = dxwrapperConfig.get("ddrawrapper");
            if (ddrawrapper.isEmpty()) ddrawrapper = Container.DEFAULT_DDRAWRAPPER;
            String dxvkWrapper = "dxvk-" + dxvkVer;
            String vkd3dWrapper = "vkd3d-" + vkd3dVer;
            dxwrapper = dxvkWrapper + ";" + vkd3dWrapper + ";" + ddrawrapper;
        }

        if (!dxwrapper.equals(container.getExtra("dxwrapper"))) {
            extractDXWrapperFiles(dxwrapper);
            container.putExtra("dxwrapper", dxwrapper);
            containerDataChanged = true;
        }

        String wincomponents = shortcut != null ? shortcut.getExtra("wincomponents", container.getWinComponents())
                : container.getWinComponents();
        if (!wincomponents.equals(container.getExtra("wincomponents"))) {
            extractWinComponentFiles();
            container.putExtra("wincomponents", wincomponents);
            containerDataChanged = true;
        }

        String desktopTheme = container.getDesktopTheme();
        ScreenInfo screenInfo = displayBinder.getInputSink().getScreenInfo();
        if (!(desktopTheme + "," + screenInfo).equals(container.getExtra("desktopTheme"))) {
            WineThemeManager.apply(this, new WineThemeManager.ThemeInfo(desktopTheme), screenInfo);
            container.putExtra("desktopTheme", desktopTheme + "," + screenInfo);
            containerDataChanged = true;
        }

        WineStartMenuCreator.create(this, container);
        WineUtils.createDosdevicesSymlinks(container);
        WineUtils.ensureChineseFontSupport(this, container);

        int inputType = container.getInputType();
        if (shortcut != null) {
            String shortcutInputType = shortcut.getExtra("inputType");
            if (!shortcutInputType.isEmpty()) {
                inputType = Byte.parseByte(shortcutInputType);
            }
        }
        boolean dinputEnabled = (inputType & WinHandler.FLAG_INPUT_TYPE_DINPUT) == WinHandler.FLAG_INPUT_TYPE_DINPUT;

        boolean exclusiveXInput = container.isExclusiveXInput();
        if (shortcut != null) {
            String extra = shortcut.getExtra("exclusiveXInput");
            if (!extra.isEmpty())
                exclusiveXInput = extra.equals("1");
        }

        WineUtils.setJoystickRegistryKeys(container, dinputEnabled, exclusiveXInput);

        if (shortcut != null)
            startupSelection = shortcut.getExtra("startupSelection", String.valueOf(container.getStartupSelection()));
        else
            startupSelection = String.valueOf(container.getStartupSelection());

        containerDataChanged |= WineUtils.applyStartupSelection(container, startupSelection);
        if (containerDataChanged)
            container.saveData();
    }

    private void setupXEnvironment() throws PackageManager.NameNotFoundException {

        String effectiveLocale = (lc_all != null) ? lc_all.trim() : "";
        if (effectiveLocale.isEmpty()) {
            java.util.Locale appLoc = getResources().getConfiguration().getLocales().isEmpty()
                    ? java.util.Locale.getDefault()
                    : getResources().getConfiguration().getLocales().get(0);
            if (appLoc != null && "zh".equalsIgnoreCase(appLoc.getLanguage())) {
                String country = appLoc.getCountry();
                if ("TW".equalsIgnoreCase(country) || "HK".equalsIgnoreCase(country) || "MO".equalsIgnoreCase(country)) {
                    effectiveLocale = "zh_TW.UTF-8";
                } else {
                    effectiveLocale = "zh_CN.UTF-8";
                }
            }
        }
        envVars.put("LC_ALL", effectiveLocale);
        if (!effectiveLocale.isEmpty()) {
            envVars.put("LANG", effectiveLocale);
        }
        envVars.put("WINEPREFIX", imageFs.wineprefix);

        boolean enableWineDebug = preferences.getBoolean("enable_wine_debug", false);
        String wineDebugChannels = preferences.getString("wine_debug_channels",
                PrismPaths.DEFAULT_WINE_DEBUG_CHANNELS);
        envVars.put("WINEDEBUG", enableWineDebug && !wineDebugChannels.isEmpty()
                ? "+" + wineDebugChannels.replace(",", ",+")
                : "-all");

        String rootPath = imageFs.getRootDir().getPath();
        FileUtils.clear(imageFs.getTmpDir());

        guestProgramLauncherComponent = new GuestProgramLauncherComponent(
                contentsManager,
                contentsManager.getProfileByEntryName(container.getWineVersion()),
                shortcut);

        if (container != null) {
            if (Byte.parseByte(startupSelection) == Container.STARTUP_SELECTION_AGGRESSIVE) {

            }
            guestProgramLauncherComponent.setContainer(this.container);
            guestProgramLauncherComponent.setWineInfo(this.wineInfo);
            guestProgramLauncherComponent.setXrandrCapable(isSelectedWineXrandrCapable());
            guestProgramLauncherComponent.setWineCpuTopology(wineCpuTopologyValue);

            ArrayList<String> guestArgs = buildWineCommandArgs();
            guestProgramLauncherComponent.setGuestCommandArgs(guestArgs);
            guestProgramLauncherComponent.setGuestExecutable(String.join(" ", guestArgs));

            com.winlator.cmod.core.OpenGLDriverDefaults.migrateAutomaticMesaOverride(container);
            if (shortcut != null)
                com.winlator.cmod.core.OpenGLDriverDefaults.migrateAutomaticMesaOverride(shortcut);
            envVars.putAll(shortcut != null ? shortcut.getEffectiveEnvVars() : container.getEnvVars());

            applyOpenGLDriverEnvVars();

            if (!wineCpuTopologyValue.isEmpty()) {
                envVars.put("WINE_CPU_TOPOLOGY", wineCpuTopologyValue);
            }

            if (!envVars.has("WINEESYNC")) {
                envVars.put("WINEESYNC", "1");
            }
            if (!envVars.has("WINE_FAST_YIELD")) {
                envVars.put("WINE_FAST_YIELD", "1");
            }

            ArrayList<String> bindingPaths = new ArrayList<>();
            for (String[] drive : container.drivesIterator()) {
                bindingPaths.add(drive[1]);
            }

            guestProgramLauncherComponent.setBindingPaths(bindingPaths.toArray(new String[0]));

            guestProgramLauncherComponent.setBox64Preset(
                    shortcut != null
                            ? shortcut.getExtra("box64Preset", container.getBox64Preset())
                            : container.getBox64Preset());

            guestProgramLauncherComponent.setFEXCorePreset(
                    shortcut != null
                            ? shortcut.getExtra("fexcorePreset", container.getFEXCorePreset())
                            : container.getFEXCorePreset());
        }

        if (overrideEnvVars != null) {
            envVars.putAll(overrideEnvVars);
            overrideEnvVars.clear();
        }

        // Enable the tested offscreen check cache for Proton; keep per-game/container overrides.
        if (wineInfo != null && "proton".equals(wineInfo.type)
                && !envVars.has("WINE_OFFSCREEN_CHECK_MS")) {
            envVars.put("WINE_OFFSCREEN_CHECK_MS", "100");
        }

        environment = new XEnvironment(this, imageFs);
        environment.addComponent(
                new SysVSharedMemoryComponent(
                        UnixSocketConfig.createSocket(rootPath, UnixSocketConfig.SYSVSHM_SERVER_PATH)));
        NativeX11View nativeView = (NativeX11View) displayBinder.getXServerView();
        nativeView.setDiagnosticsEnabled(
                "1".equals(envVars.get("WINLATOR_X11")),
                !"0".equals(envVars.get("WINLATOR_X11_CMD_CACHE")));
        environment.addComponent(new NativeX11Component(nativeView));
        envVars.put("WINLATOR_NATIVE_X11", "1");

        if (container != null) {
            String api = container.getExtra(AudioOutputSettings.API, AudioOutputSettings.AUTO);
            String buffer = container.getExtra(AudioOutputSettings.BUFFER, AudioOutputSettings.AUTO);
            String latency = container.getExtra(AudioOutputSettings.LATENCY, AudioOutputSettings.AUTO);
            AudioOutputSettings.apply(envVars, audioDriver,
                    shortcut != null ? shortcut.getExtra(AudioOutputSettings.API, api) : api,
                    shortcut != null ? shortcut.getExtra(AudioOutputSettings.BUFFER, buffer) : buffer,
                    shortcut != null ? shortcut.getExtra(AudioOutputSettings.LATENCY, latency) : latency);
        }
        if (audioDriver.equals("alsa-oboe")) {
            environment.addComponent(new ALSAComponent(this, imageFs));
        } else if (audioDriver.equals("pulse-audio-gn")) {
            envVars.put("PULSE_SERVER", rootPath + UnixSocketConfig.PULSE_SERVER_PATH);
            environment.addComponent(
                    new PulseAudioComponent(
                            UnixSocketConfig.createSocket(rootPath, UnixSocketConfig.PULSE_SERVER_PATH)));
        }

        if (lifecycleHandler.isStopping()) return;
        com.winlator.cmod.steam.SteamLaunch.apply(this, shortcut, envVars);
        com.winlator.cmod.core.PrismGameCompatEngine.applyLaunchCompat(this, container, shortcut, envVars);
        guestProgramLauncherComponent.setEnvVars(envVars);
        guestProgramLauncherComponent.setTerminationCallback((status) -> runOnUiThread(() ->
                lifecycleHandler.onGuestTerminated(status, container, shortcut,
                        () -> exit(ExitReason.GUEST_EXITED, status))));

        environment.addComponent(guestProgramLauncherComponent);
        lifecycleHandler.recordGuestLaunchStarted();

        File devInputDir = new File(imageFs.getRootDir(), "dev/input");
        if (devInputDir.exists() || devInputDir.mkdirs()) {

        }

        if (lifecycleHandler.isStopping()) return;
        environment.startEnvironmentComponents();

        winHandler.start();

        if (wineRequestHandler != null)
            wineRequestHandler.start();

        dxwrapperConfig = null;

    }

    private boolean isDisplayXEnabled() {
        return displayBinder.isDisplayXEnabled(container, shortcut);
    }

    private String getSelectedSurfaceFormat() {
        return displayBinder.getSelectedSurfaceFormat(container, shortcut);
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
                winHandler);
        hudSidebarCoordinator.setupInitialHud(rootView, renderer, graphicsDriverConfig);
        displayBinder.applyInitialStretchMode(container, shortcut, inputCoordinator.getTouchpadView());
        inputCoordinator.finishInputSetupAfterStretch(shortcut, winHandler);

        setupSidebarHudControls();
        hudSidebarCoordinator.getGraphicsBinder().setupControls();
    }

    private final ActivityResultLauncher<Intent> controlsEditorActivityResultLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(),
            result -> inputCoordinator.onControlsEditorReturned());

    private String parseShortcutNameFromDesktopFile(File desktopFile) {
        String shortcutName = "";
        if (desktopFile.exists()) {
            try (BufferedReader reader = new BufferedReader(new FileReader(desktopFile))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    if (line.startsWith("Name=")) {
                        shortcutName = line.split("=")[1].trim();
                        break;
                    }
                }
            } catch (IOException e) {
                Log.e("XServerDisplayActivity", "Error reading shortcut name from .desktop file", e);
            }
        }
        return shortcutName;
    }

    public void cancelSidebarRuntimeStatus() {
        hudSidebarCoordinator.cancelSidebarRuntimeStatus();
    }

    public void requestSidebarRuntimeStatus() {
        hudSidebarCoordinator.requestSidebarRuntimeStatus(wineInfo, emulator);
    }

    public String getActiveRendererName() {
        return displayBinder.getActiveRendererName(container, shortcut);
    }

    public String[][] getSidebarRuntimeStatusRows() {
        return hudSidebarCoordinator.getSidebarRuntimeStatusRows(wineInfo, emulator);
    }

    public boolean isSidebarFullscreenStretched() {
        return displayBinder.isSidebarFullscreenStretched();
    }

    public boolean isSidebarSoftStretchSupported() {
        return displayBinder.isSidebarSoftStretchSupported();
    }

    public int getSidebarDisplayMode() {
        return displayBinder.getSidebarDisplayMode();
    }

    public void setSidebarFullscreenStretched(boolean stretch) {
        displayBinder.setSidebarFullscreenStretched(stretch, inputCoordinator.getTouchpadView());
    }

    public void setSidebarDisplayMode(int mode) {
        displayBinder.setSidebarDisplayMode(mode, inputCoordinator.getTouchpadView());
    }

    public void refreshSidebarControls() {
        hudSidebarCoordinator.refreshSidebarControls();
    }

    private void setupSidebarHudControls() {
        hudSidebarCoordinator.setupSidebarHudControls(graphicsDriverConfig);
    }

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

    private void setupSidebarInputControls() {
        inputCoordinator.setupSidebarInputControls(
                winHandler,
                hudSidebarCoordinator::closeDrawers,
                controlsEditorActivityResultLauncher::launch);
    }

    public void onPhysicalControllerConnectionChanged(boolean hasPhysicalController) {
        inputCoordinator.onPhysicalControllerConnectionChanged(hasPhysicalController, winHandler);
    }

    public String getHudGraphicsFallback() {
        return hudSidebarCoordinator.getHudGraphicsFallback(graphicsDriver);
    }

    private String openGlLibraryPath;

    private String getSelectedOpenGLDriver() {
        return "freedreno".equalsIgnoreCase(graphicsDriver) ? "freedreno" : "zink";
    }

    private void extractOpenGLDriver(File rootDir) {
        String selectedDriver = getSelectedOpenGLDriver();
        String version = shortcut != null ? shortcut.getExtra("freedrenoVersion", container.getExtra("freedrenoVersion", "Bundled"))
                : container.getExtra("freedrenoVersion", "Bundled");
        try {
            File directory = new com.winlator.cmod.contents.OpenGLDriverManager(this).resolve(selectedDriver, version);
            openGlLibraryPath = directory.getAbsolutePath() + ":" + imageFs.getLibDir() + ":/system/lib64";
            envVars.put("LD_LIBRARY_PATH", openGlLibraryPath);
        } catch (Exception error) {
            throw new IllegalStateException("Cannot load selected OpenGL driver: " + error.getMessage(), error);
        }
    }

    private void applyOpenGLDriverEnvVars() {
        boolean freedreno = "freedreno".equals(getSelectedOpenGLDriver());

        envVars.remove("GALLIUM_DRIVER");
        if (openGlLibraryPath != null) envVars.put("LD_LIBRARY_PATH", openGlLibraryPath);
        envVars.put("MESA_LOADER_DRIVER_OVERRIDE", freedreno ? "kgsl" : "zink");

        if (freedreno) {
            envVars.remove("ZINK_DESCRIPTORS");
            envVars.remove("ZINK_DEBUG");
            envVars.remove("ZINK_INLINE_UNIFORMS");
            if (!envVars.has("FD_MESA_DEBUG")) envVars.put("FD_MESA_DEBUG", "hiprio,sysmem");
            if (!envVars.has("vblank_mode")) envVars.put("vblank_mode", "0");
        } else {
            if (!envVars.has("ZINK_DESCRIPTORS")) envVars.put("ZINK_DESCRIPTORS", "lazy");
            if (!envVars.has("ZINK_DEBUG")) envVars.put("ZINK_DEBUG", "compact");
        }
    }

    private String getGraphicsDriverOption(String key, String defaultValue) {
        if (graphicsDriverConfig == null) return defaultValue;
        String value = graphicsDriverConfig.get(key);
        return value != null ? value : defaultValue;
    }

    private void extractGraphicsDriverFiles() {
        String adrenoToolsDriverId = getGraphicsDriverOption("version", "");

        Log.d("GraphicsDriverExtraction", "Adrenotools DriverID: " + adrenoToolsDriverId);

        File rootDir = imageFs.getRootDir();

        if (dxwrapper != null && dxwrapper.contains("dxvk")) {
            DxvkConfigParser.setEnvVars(getFilesDir() + "/imagefs/" + ImageFs.CACHE_PATH, dxwrapperConfig, envVars);
            String version = dxwrapperConfig != null ? dxwrapperConfig.get("version") : "";
            if ("1.11.1-sarek".equals(version)) {
                Log.d("GraphicsDriverExtraction", "Disabling Wrapper PATCH_OPCONSTCOMP SPIR-V pass");
                envVars.put("WRAPPER_NO_PATCH_OPCONSTCOMP", "1");
            }
        } else {
            WineD3DConfigParser.setEnvVars(FileUtils.readString(this, "gpu_cards.json"), dxwrapperConfig, envVars);
        }

        boolean useDRI3 = preferences.getBoolean("use_dri3", true);
        if (!useDRI3) {
            envVars.put("MESA_VK_WSI_DEBUG", "sw");
        }

        envVars.put("VK_ICD_FILENAMES", imageFs.getShareDir() + "/vulkan/icd.d/wrapper_icd.aarch64.json");

        // Refresh existing containers that may have received the CI-repacked
        // Gamescope wrapper instead of the repository's common wrapper asset.
        File graphicsRuntimeMarker = new File(rootDir,
                "usr/lib/.winlator-graphics-runtime-1d15b822-25b50a11-v7-bti-09585d59");
        if (firstTimeBoot || !graphicsRuntimeMarker.isFile()) {
            Log.d("XServerDisplayActivity", "Installing paired Pipetto wrapper and common graphics runtime");
            TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, this, "graphics_driver/wrapper" + ".tzst",
                    rootDir);
            TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, this, "layers" + ".tzst", rootDir);
            TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, this, "graphics_driver/extra_libs" + ".tzst",
                    rootDir);
            FileUtils.writeString(graphicsRuntimeMarker,
                    "wrapper=1d15b822;extra_libs=25b50a11;layers=9d57736d;opengl=split-v1;bti=lazy-v1;displayx=09585d59a463d2cea86837a95551fd02ee3c6e3ed3c64d9f7cae1d7bee57c75a");
        }

        extractOpenGLDriver(rootDir);

        AdrenotoolsManager drivers = new AdrenotoolsManager(this);
        String actualVersion = "";
        if (!drivers.ensureDriverLibrary(adrenoToolsDriverId).isEmpty()) {
            actualVersion = GPUInformation.getVulkanVersion(adrenoToolsDriverId, this);
            if (!actualVersion.isEmpty() && !"Unknown".equals(actualVersion)) {
                drivers.setDriverById(envVars, imageFs, adrenoToolsDriverId);
            }
        }
        if (actualVersion.isEmpty() || "Unknown".equals(actualVersion)) {
            if (!"System".equalsIgnoreCase(adrenoToolsDriverId)) {
                Log.w("GraphicsDriverExtraction", "Using system Vulkan because driver is unavailable: " + adrenoToolsDriverId);
            }
            actualVersion = GPUInformation.getVulkanVersion("System", this);
        }
        String vulkanVersion = getGraphicsDriverOption("vulkanVersion", "1.3");
        envVars.put("WRAPPER_VK_VERSION", formatWrapperVulkanVersion(vulkanVersion, actualVersion));

        String blacklistedExtensions = getGraphicsDriverOption("blacklistedExtensions", "");
        envVars.put("WRAPPER_EXTENSION_BLACKLIST", blacklistedExtensions);

        String gpuName = getGraphicsDriverOption("gpuName", "Device");
        String dxvkVersion = dxwrapperConfig != null ? dxwrapperConfig.get("version") : "";
        if (!gpuName.isEmpty() && !"Device".equals(gpuName) && !"1.11.1-sarek".equals(dxvkVersion)) {
            String gpuCardsJson = FileUtils.readString(this, "gpu_cards.json");
            envVars.put("WRAPPER_DEVICE_NAME", gpuName);
            envVars.put("WRAPPER_DEVICE_ID", WineD3DConfigParser.getDeviceIdFromGPUName(gpuCardsJson, gpuName));
            envVars.put("WRAPPER_VENDOR_ID", WineD3DConfigParser.getVendorIdFromGPUName(gpuCardsJson, gpuName));
        }

        String maxDeviceMemory = getGraphicsDriverOption("maxDeviceMemory", "0").trim();
        if (!maxDeviceMemory.isEmpty()) {
            try {
                int maxMem = Integer.parseInt(maxDeviceMemory);
                if (maxMem > 0) envVars.put("WRAPPER_VMEM_MAX_SIZE", String.valueOf(maxMem));
            } catch (NumberFormatException ignored) {}
        }

        String presentMode = getGraphicsDriverOption("presentMode", "mailbox");
        if (presentMode.isEmpty()) presentMode = "mailbox";
        if (presentMode.contains("immediate")) {
            envVars.put("WRAPPER_MAX_IMAGE_COUNT", "1");
        }
        envVars.put("MESA_VK_WSI_PRESENT_MODE", presentMode);

        String resourceType = getGraphicsDriverOption("resourceType", "auto");
        if (resourceType.isEmpty()) resourceType = "auto";
        envVars.put("WRAPPER_RESOURCE_TYPE", resourceType);

        String syncFrame = getGraphicsDriverOption("syncFrame", "0");
        if ("1".equals(syncFrame))
            envVars.put("MESA_VK_WSI_DEBUG", "forcesync");

        String disablePresentWait = getGraphicsDriverOption("disablePresentWait", "0");
        if (disablePresentWait.isEmpty()) disablePresentWait = "0";
        envVars.put("WRAPPER_DISABLE_PRESENT_WAIT", disablePresentWait);

        String bcnEmulation = getGraphicsDriverOption("bcnEmulation", "auto");
        if (bcnEmulation.isEmpty()) bcnEmulation = "auto";
        String bcnEmulationType = getGraphicsDriverOption("bcnEmulationType", "compute");

        switch (bcnEmulation) {
            case "auto" -> {
                if ("compute".equals(bcnEmulationType) && GPUInformation.getVendorID(null, null) != 0x5143) {
                    envVars.put("ENABLE_BCN_COMPUTE", "1");
                    envVars.put("BCN_COMPUTE_AUTO", "1");
                }
                envVars.put("WRAPPER_EMULATE_BCN", "3");
            }
            case "full" -> {
                if ("compute".equals(bcnEmulationType) && GPUInformation.getVendorID(null, null) != 0x5143) {
                    envVars.put("ENABLE_BCN_COMPUTE", "1");
                    envVars.put("BCN_COMPUTE_AUTO", "0");
                }
                envVars.put("WRAPPER_EMULATE_BCN", "2");
            }
            case "none" -> envVars.put("WRAPPER_EMULATE_BCN", "0");
            default -> envVars.put("WRAPPER_EMULATE_BCN", "1");
        }

        String bcnEmulationCache = getGraphicsDriverOption("bcnEmulationCache", "0");
        if (bcnEmulationCache.isEmpty()) bcnEmulationCache = "0";
        envVars.put("WRAPPER_USE_BCN_CACHE", bcnEmulationCache);

        if ("rgba8".equals(getSelectedSurfaceFormat())) {
            envVars.put("WRAPPER_SURFACE_FORMAT", "rgba8");
        }

        if (vkbasaltConfig != null && !vkbasaltConfig.isEmpty()) {
            envVars.put("ENABLE_VKBASALT", "1");
            envVars.put("VKBASALT_CONFIG", vkbasaltConfig);
        }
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
        boolean handledBySession = inputCoordinator.dispatchGenericMotionEvent(event, winHandler);
        boolean handledBySuper = super.dispatchGenericMotionEvent(event);
        return handledBySession || handledBySuper;
    }

    static String formatWrapperVulkanVersion(String configuredVersion, String actualVersion) {
        String base = configuredVersion == null || configuredVersion.isEmpty() ? "1.3" : configuredVersion;
        if (actualVersion == null || actualVersion.isEmpty() || "Unknown".equals(actualVersion)) {
            return base + ".0";
        }
        String[] versionParts = actualVersion.split("\\.", -1);
        return base + "." + (versionParts.length == 3 ? versionParts[2] : "0");
    }

    static boolean isSidebarKey(KeyEvent event) {
        return SessionInputCoordinator.isSidebarKey(event);
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (inputCoordinator.dispatchKeyEventBeforeSuper(event, winHandler)) return true;
        return !ExternalController.isControllerKeyEvent(event) && super.dispatchKeyEvent(event);
    }

    public InputControlsView getInputControlsView() {
        return inputCoordinator.getInputControlsView();
    }

    private static final String TAG = "DXWrapperExtraction";

    private void extractDXWrapperFiles(String dxwrapper) {
        final String[] dlls = { "d3d10.dll", "d3d10_1.dll", "d3d10core.dll", "d3d11.dll", "d3d12.dll", "d3d12core.dll",
                "d3d8.dll", "d3d9.dll", "dxgi.dll", "ddraw.dll", "d3dimm.dll" };

        File rootDir = imageFs.getRootDir();
        File windowsDir = new File(rootDir, ImageFs.WINEPREFIX + "/drive_c/windows");

        if (dxwrapper == null || dxwrapper.isEmpty()) return;
        if (dxwrapper.contains("dxvk")) {
            Log.d(TAG, "Extracting DXVK wrapper files, version: " + dxwrapper);

            String[] parts = dxwrapper.split(";", -1);
            String dxvkWrapper = parts.length > 0 && !parts[0].isEmpty() && !"dxvk-".equals(parts[0])
                    ? parts[0] : "dxvk-" + DefaultVersion.DXVK;
            String vkd3dWrapper = parts.length > 1 && !parts[1].isEmpty() && !"vkd3d-".equals(parts[1])
                    ? parts[1] : "vkd3d-" + DefaultVersion.VKD3D;
            String ddrawrapper = parts.length > 2 && !parts[2].isEmpty()
                    ? parts[2] : Container.DEFAULT_DDRAWRAPPER;

            ContentProfile dxvkProfile = contentsManager.getProfileByEntryName(dxvkWrapper);
            if (dxvkProfile != null) {
                Log.d(TAG, "Applying user-defined DXVK content profile: " + dxvkWrapper);
                contentsManager.applyContent(dxvkProfile);
            } else {
                Log.d(TAG, "Extracting fallback DXVK .tzst archive: " + dxvkWrapper);
                TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, this, "dxwrapper/" + dxvkWrapper + ".tzst",
                        windowsDir, onExtractFileListener);

                if (compareVersion(dxvkWrapper, "2.4") < 0) {
                    Log.d(TAG, "Extracting d8vk as part of DXVK version " + dxvkWrapper);
                    TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, this,
                            "dxwrapper/d8vk-" + DefaultVersion.D8VK + ".tzst", windowsDir, onExtractFileListener);
                }
            }

            if (vkd3dWrapper.contains("None")) {
                Log.d(TAG, "No VKD3D has been selected, restoring original d3d12");
                restoreOriginalDllFiles(new String[] { "d3d12.dll", "d3d12core.dll" });
            } else {
                ContentProfile vkd3dProfile = contentsManager.getProfileByEntryName(vkd3dWrapper);
                if (vkd3dProfile != null) {
                    Log.d(TAG, "Applying user-defined VKD3D content profile: " + vkd3dWrapper);
                    contentsManager.applyContent(vkd3dProfile);
                } else {
                    Log.d(TAG, "Extracting fallback VKD3D .tzst archive: " + vkd3dWrapper);
                    TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, this,
                            "dxwrapper/" + vkd3dWrapper + ".tzst", windowsDir, onExtractFileListener);
                }
            }

            Log.d(TAG, "Extracting nglide wrapper");
            TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, this, "ddrawrapper/nglide.tzst", windowsDir,
                    onExtractFileListener);

            if ("none".equalsIgnoreCase(ddrawrapper)) {
                Log.d(TAG, "No DDRaw wrapper has been selected, restoring original ddraw files");
                restoreOriginalDllFiles(new String[] { "ddraw.dll", "d3dimm.dll" });
            } else {
                if (ddrawrapper.equals("cnc-ddraw"))
                    envVars.put("CNC_DDRAW_CONFIG_FILE", "C:\\windows\\syswow64\\ddraw.ini");

                Log.d(TAG, "Extracting ddrawrapper " + ddrawrapper);
                TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, this, "ddrawrapper/" + ddrawrapper + ".tzst",
                        windowsDir, onExtractFileListener);
            }

            Log.d(TAG, "Finished extraction of DXVK wrapper files, version: " + dxwrapper);
        } else if (dxwrapper.contains("wined3d")) {
            Log.d(TAG, "Restoring original DLL files for wined3d.");
            restoreOriginalDllFiles(dlls);
        }
    }

    private static int compareVersion(String varA, String varB) {
        int[] a = parseSemverLoose(varA);
        int[] b = parseSemverLoose(varB);

        if (a[0] != b[0])
            return a[0] - b[0];
        if (a[1] != b[1])
            return a[1] - b[1];
        return a[2] - b[2];
    }

    private static final Pattern SEMVER_LOOSE = Pattern.compile("(\\d+)\\.(\\d+)(?:\\.(\\d+))?");

    private static int[] parseSemverLoose(String s) {
        if (s == null)
            return new int[] { 0, 0, 0 };

        Matcher m = SEMVER_LOOSE.matcher(s);

        String g1 = null, g2 = null, g3 = null;
        while (m.find()) {
            g1 = m.group(1);
            g2 = m.group(2);
            g3 = m.group(3);
        }

        if (g1 == null || g2 == null) {
            return new int[] { 0, 0, 0 };
        }

        int major = safeParseInt(g1);
        int minor = safeParseInt(g2);
        int patch = safeParseInt(g3);
        return new int[] { major, minor, patch };
    }

    private static int safeParseInt(String s) {
        return SessionLifecycleAndCrashHandler.safeParseInt(s);
    }

    private void extractWinComponentFiles() {
        Log.d("XServerDisplayActivity", "Extracting WinComponents");
        File rootDir = imageFs.getRootDir();
        File windowsDir = new File(rootDir, ImageFs.WINEPREFIX + "/drive_c/windows");
        File systemRegFile = new File(rootDir, ImageFs.WINEPREFIX + "/system.reg");

        try {
            JSONObject wincomponentsJSONObject = new JSONObject(
                    FileUtils.readString(this, "wincomponents/wincomponents.json"));
            ArrayList<String> dlls = new ArrayList<>();
            String wincomponents = shortcut != null ? shortcut.getExtra("wincomponents", container.getWinComponents())
                    : container.getWinComponents();

            Iterator<String[]> oldWinComponentsIter = new KeyValueSet(
                    container.getExtra("wincomponents", Container.FALLBACK_WINCOMPONENTS)).iterator();

            for (String[] wincomponent : new KeyValueSet(wincomponents)) {
                if (wincomponent[1].equals(oldWinComponentsIter.next()[1]) && !firstTimeBoot)
                    continue;
                String identifier = wincomponent[0];
                boolean useNative = wincomponent[1].equals("1");

                if (firstTimeBoot && com.winlator.cmod.components.ComponentUndo.keepsLegacyComponent(
                        container.getRootDir(), wincomponentsJSONObject.getJSONArray(identifier))) continue;

                if (useNative) {
                    TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, this,
                            "wincomponents/" + identifier + ".tzst", windowsDir, onExtractFileListener);
                } else {
                    JSONArray dlnames = wincomponentsJSONObject.getJSONArray(identifier);
                    for (int i = 0; i < dlnames.length(); i++) {
                        String dlname = dlnames.getString(i);
                        dlls.add(!dlname.endsWith(".exe") ? dlname + ".dll" : dlname);
                    }
                }
                Log.d("XServerDisplayActivity",
                        "Setting wincomponent " + identifier + " to " + String.valueOf(useNative));
                WineUtils.overrideWinComponentDlls(this, container, identifier, useNative);
                WineUtils.setWinComponentRegistryKeys(systemRegFile, identifier, useNative, this);
            }

            if (!dlls.isEmpty())
                restoreOriginalDllFiles(dlls.toArray(new String[0]));
        } catch (JSONException e) {
        }
    }

    private void restoreOriginalDllFiles(final String... dlls) {
        File rootDir = imageFs.getRootDir();
        File windowsDir = new File(rootDir, ImageFs.WINEPREFIX + "/drive_c/windows");
        File system32dlls = null;
        File syswow64dlls = null;

        if (wineInfo.isArm64EC())
            system32dlls = new File(imageFs.getWinePath() + "/lib/wine/aarch64-windows");
        else
            system32dlls = new File(imageFs.getWinePath() + "/lib/wine/x86_64-windows");

        syswow64dlls = new File(imageFs.getWinePath() + "/lib/wine/i386-windows");

        for (String dll : dlls) {
            File srcFile = new File(system32dlls, dll);
            File dstFile = new File(windowsDir, "system32/" + dll);
            FileUtils.copy(srcFile, dstFile);
            srcFile = new File(syswow64dlls, dll);
            dstFile = new File(windowsDir, "syswow64/" + dll);
            FileUtils.copy(srcFile, dstFile);
        }
    }

    private ArrayList<String> buildWineCommandArgs() {
        ArrayList<String> args = new ArrayList<>();
        args.add("wine");
        args.add("explorer");
        args.add("/desktop=shell," + displayBinder.getInputSink().getScreenInfo());
        args.add("winhandler.exe");

        EnvVars overrideVars = getOverrideEnvVars();
        if (shortcut != null) {
            String execArgs = com.winlator.cmod.steam.SteamLaunch.launcherArguments(shortcut);
            if (shortcut.path.endsWith(".lnk")) {
                args.add(shortcut.path);
                if (!execArgs.isEmpty()) args.addAll(EnvVars.tokenizeEnvString(execArgs));
            } else {
                String fullPath = shortcut.path.replace("\"", "");
                String exeDir;
                String filename;

                if (fullPath.contains("\\")) {
                    int lastSlash = fullPath.lastIndexOf("\\");
                    if (lastSlash != -1) {
                        exeDir = fullPath.substring(0, lastSlash);
                        filename = fullPath.substring(lastSlash + 1);
                    } else {
                        exeDir = "D:\\";
                        filename = fullPath;
                    }
                } else {
                    exeDir = FileUtils.getDirname(fullPath);
                    filename = FileUtils.getName(fullPath);
                }

                int dotIndex = filename.lastIndexOf(".");
                int spaceIndex = (dotIndex != -1) ? filename.indexOf(" ", dotIndex) : -1;
                String inlineArgs = "";
                if (spaceIndex != -1) {
                    inlineArgs = filename.substring(spaceIndex + 1);
                    filename = filename.substring(0, spaceIndex);
                }

                args.add("/dir");
                args.add(exeDir);
                args.add(filename);
                if (!inlineArgs.isEmpty()) args.addAll(EnvVars.tokenizeEnvString(inlineArgs));
                if (!execArgs.isEmpty()) args.addAll(EnvVars.tokenizeEnvString(execArgs));
            }
        } else {
            if (overrideVars.has("EXTRA_EXEC_ARGS")) {
                String extra = overrideVars.get("EXTRA_EXEC_ARGS");
                overrideVars.remove("EXTRA_EXEC_ARGS");
                if (!extra.isEmpty()) args.addAll(EnvVars.tokenizeEnvString(extra));
            } else {
                args.add("wfm.exe");
            }
        }
        return args;
    }

    private String getExecutable() {
        String filename = "wfm.exe";
        if (shortcut != null && shortcut.path != null) {
            String cleanPath = shortcut.path.replace("\"", "");
            int lastSlash = cleanPath.lastIndexOf('/');
            int lastBackslash = cleanPath.lastIndexOf('\\');
            int lastSeparator = Math.max(lastSlash, lastBackslash);
            if (lastSeparator != -1) {
                filename = cleanPath.substring(lastSeparator + 1);
            } else {
                filename = cleanPath;
            }
        }
        return filename;
    }

    public AndroidDisplayInputSink getInputSink() {
        return displayBinder.getInputSink();
    }

    public WinHandler getWinHandler() {
        return winHandler;
    }

    public XServerRendererView getXServerView() {
        return displayBinder.getXServerView();
    }

    public Container getContainer() {
        return container;
    }

    public Shortcut getShortcut() {
        return shortcut;
    }

    public void setDXWrapper(String dxwrapper) {
        this.dxwrapper = dxwrapper;
    }

    public EnvVars getOverrideEnvVars() {
        if (overrideEnvVars == null) {
            overrideEnvVars = new EnvVars();
        }
        return overrideEnvVars;
    }

    private boolean isSelectedWineXrandrCapable() {
        if (wineInfo == null || wineInfo.path == null || wineInfo.path.isEmpty()) return false;

        String cacheKey = wineInfo.identifier() + "@" + wineInfo.path;
        synchronized (WINE_XRANDR_SUPPORT_CACHE) {
            Boolean cached = WINE_XRANDR_SUPPORT_CACHE.get(cacheKey);
            if (cached != null) return cached;
        }

        File winex11 = new File(wineInfo.path, "lib/wine/aarch64-unix/winex11.so");
        if (!winex11.isFile()) {
            winex11 = new File(wineInfo.path, "lib/wine/x86_64-unix/winex11.so");
        }

        boolean capable = winex11.isFile()
                && fileContainsAny(winex11, "libXrandr.so", "RRQueryVersion")
                && !fileContainsAny(winex11, "XRandR support not compiled in.");

        synchronized (WINE_XRANDR_SUPPORT_CACHE) {
            WINE_XRANDR_SUPPORT_CACHE.put(cacheKey, capable);
        }
        return capable;
    }

    private static boolean fileContainsAny(File file, String... markers) {
        byte[][] needles = new byte[markers.length][];
        int maxNeedle = 0;
        for (int i = 0; i < markers.length; i++) {
            needles[i] = markers[i].getBytes(StandardCharsets.US_ASCII);
            maxNeedle = Math.max(maxNeedle, needles[i].length);
        }

        final int chunkSize = 64 * 1024;
        byte[] buffer = new byte[chunkSize + maxNeedle];
        try (FileInputStream input = new FileInputStream(file)) {
            int carry = 0;
            int read;
            while ((read = input.read(buffer, carry, chunkSize)) != -1) {
                int length = carry + read;
                for (byte[] needle : needles) {
                    if (indexOfBytes(buffer, length, needle) >= 0) return true;
                }

                carry = Math.min(length, maxNeedle - 1);
                System.arraycopy(buffer, length - carry, buffer, 0, carry);
            }
        } catch (IOException e) {
            return false;
        }
        return false;
    }

    private static int indexOfBytes(byte[] haystack, int haystackLength, byte[] needle) {
        if (needle.length == 0 || needle.length > haystackLength) return -1;

        outer:
        for (int i = 0; i <= haystackLength - needle.length; i++) {
            for (int j = 0; j < needle.length; j++) {
                if (haystack[i + j] != needle[j]) continue outer;
            }
            return i;
        }
        return -1;
    }

    private void applyGeneralPatches(Container container) {
        File rootDir = imageFs.getRootDir();
        TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, this, "container_pattern_common.tzst", rootDir);
        WineUtils.applySystemTweaks(this, wineInfo);
        container.putExtra("graphicsDriver", null);
        container.putExtra("desktopTheme", null);
    }

    public void setRefreshRate(float refreshRate) {
        displayBinder.setRefreshRate(refreshRate);
    }

    public float getRefreshRate() {
        return displayBinder.getRefreshRate();
    }

    private int getHudMode() {
        return hudSidebarCoordinator.getHudMode();
    }

    public boolean isShowFPS() {
        return hudSidebarCoordinator.isShowFPS();
    }

    public int getSidebarPointerMode() {
        return inputCoordinator.getSidebarPointerMode();
    }

    public void setSidebarPointerMode(int mode) {
        inputCoordinator.setSidebarPointerMode(mode);
    }

    public boolean isTouchAssistPillEnabled() {
        return inputCoordinator.isTouchAssistPillEnabled();
    }

    public void setTouchAssistPillEnabled(boolean enabled) {
        inputCoordinator.setTouchAssistPillEnabled(enabled);
    }

    public boolean isTouchLongPressRightClickEnabled() {
        return inputCoordinator.isTouchLongPressRightClickEnabled();
    }

    public void setTouchLongPressRightClickEnabled(boolean enabled) {
        inputCoordinator.setTouchLongPressRightClickEnabled(enabled);
    }

    public boolean isTouchVisualRippleEnabled() {
        return inputCoordinator.isTouchVisualRippleEnabled();
    }

    public void setTouchVisualRippleEnabled(boolean enabled) {
        inputCoordinator.setTouchVisualRippleEnabled(enabled);
    }

    public boolean isShortcutSession() {
        return shortcut != null && container != null;
    }

    public void triggerSidebarCrashRescue() {
        hudSidebarCoordinator.closeDrawers();
        lifecycleHandler.recordManualCrashRescue(container, shortcut);
        exit(ExitReason.CRASH_RESCUE, null);
    }

    public void assignNativeTaskAffinity(int processId, String className, boolean wow64) {
        if (className != null && !className.isEmpty()
                && !className.equalsIgnoreCase("explorer.exe")
                && !className.equalsIgnoreCase("winhandler.exe")) {
            lifecycleHandler.markGameWindowMapped();
        }
        if (taskAffinityMask == 0 || taskAffinityMaskWoW64 == 0)
            return;
        int processAffinity = wow64 ? taskAffinityMaskWoW64 : taskAffinityMask;

        if (processId > 0) {
            winHandler.setProcessAffinity(processId, processAffinity);
        } else if (!className.isEmpty()) {
            winHandler.setProcessAffinity(className, processAffinity);
        }
    }

    public com.winlator.cmod.ui.report.PrismLiveTelemetrySnapshot getSidebarLiveTelemetrySnapshot() {
        return hudSidebarCoordinator.getSidebarLiveTelemetrySnapshot();
    }

}
