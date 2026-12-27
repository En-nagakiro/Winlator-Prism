package com.winlator.cmod.session;

import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.content.res.Configuration;
import android.os.Handler;
import android.util.Log;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.winlator.cmod.XServerDisplayActivity;
import com.winlator.cmod.container.Container;
import com.winlator.cmod.container.ContainerManager;
import com.winlator.cmod.container.Shortcut;
import com.winlator.cmod.contents.ContentProfile;
import com.winlator.cmod.contents.ContentsManager;
import com.winlator.cmod.core.AudioOutputSettings;
import com.winlator.cmod.core.DefaultVersion;
import com.winlator.cmod.core.EnvVars;
import com.winlator.cmod.core.FileUtils;
import com.winlator.cmod.core.KeyValueSet;
import com.winlator.cmod.core.OnExtractFileListener;
import com.winlator.cmod.core.OpenGLDriverDefaults;
import com.winlator.cmod.core.PrismFrameRatePolicy;
import com.winlator.cmod.core.PrismGameCompatEngine;
import com.winlator.cmod.core.PrismPaths;
import com.winlator.cmod.core.ProcessHelper;
import com.winlator.cmod.core.WineInfo;
import com.winlator.cmod.core.WineRequestHandler;
import com.winlator.cmod.core.WineStartMenuCreator;
import com.winlator.cmod.core.WineThemeManager;
import com.winlator.cmod.core.WineUtils;
import com.winlator.cmod.core.config.DxvkConfigParser;
import com.winlator.cmod.core.config.GraphicsDriverConfigParser;
import com.winlator.cmod.display.AndroidDisplayInputSink;
import com.winlator.cmod.midi.MidiHandler;
import com.winlator.cmod.midi.MidiManager;
import com.winlator.cmod.steam.SteamLaunch;
import com.winlator.cmod.widget.NativeX11View;
import com.winlator.cmod.winhandler.WinHandler;
import com.winlator.cmod.xconnector.UnixSocketConfig;
import com.winlator.cmod.xenvironment.ImageFs;
import com.winlator.cmod.xenvironment.XEnvironment;
import com.winlator.cmod.xenvironment.components.ALSAComponent;
import com.winlator.cmod.xenvironment.components.GuestProgramLauncherComponent;
import com.winlator.cmod.xenvironment.components.NativeX11Component;
import com.winlator.cmod.xenvironment.components.PulseAudioComponent;
import com.winlator.cmod.xenvironment.components.SysVSharedMemoryComponent;
import com.winlator.cmod.xserver.ScreenInfo;

import java.io.File;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

import cn.sherlock.com.sun.media.sound.SF2Soundbank;

/**
 * Orchestrates game session initialization, container/shortcut resolution, Wine system
 * file setup, runtime asset extraction, XEnvironment + GuestProgramLauncherComponent
 * boot pipeline, MIDI initialization, and process CPU task affinity.
 */
public final class GameSessionController {
    private static final String DX_TAG = "DXWrapperExtraction";

    private final XServerDisplayActivity activity;
    private final SessionLifecycleAndCrashHandler lifecycle;
    private final DisplaySurfaceBinder displayBinder;
    private final SessionInputCoordinator inputCoordinator;
    private final SessionHudAndSidebarCoordinator hudSidebarCoordinator;
    private final RuntimeAssetExtractor assetExtractor;
    private final Object startupLock = new Object();

    private ContainerManager containerManager;
    private ContentsManager contentsManager;
    private ImageFs imageFs;
    private XEnvironment environment;
    private GuestProgramLauncherComponent guestProgramLauncherComponent;
    private WinHandler winHandler;
    private WineRequestHandler wineRequestHandler;
    private MidiHandler midiHandler;

    private WineInfo wineInfo;
    private String graphicsDriver = Container.DEFAULT_GRAPHICS_DRIVER;
    private HashMap<String, String> graphicsDriverConfig;
    private String audioDriver = Container.DEFAULT_AUDIO_DRIVER;
    private String emulator = Container.DEFAULT_EMULATOR;
    private String dxwrapper = Container.DEFAULT_DXWRAPPER;
    private KeyValueSet dxwrapperConfig;
    private int initialFpsLimit = 0;
    private String startupSelection;
    private final EnvVars envVars = new EnvVars();
    private EnvVars overrideEnvVars;
    private OnExtractFileListener onExtractFileListener;

    private boolean firstTimeBoot = false;
    private int taskAffinityMask = 0;
    private int taskAffinityMaskWoW64 = 0;
    private String wineCpuTopologyValue = "";
    private String midiSoundFont = "";
    private String lc_all = "";
    private String vkbasaltConfig = "";
    private String controlsProfile = "";

    public GameSessionController(
            @NonNull XServerDisplayActivity activity,
            @NonNull SessionLifecycleAndCrashHandler lifecycle,
            @NonNull DisplaySurfaceBinder displayBinder,
            @NonNull SessionInputCoordinator inputCoordinator,
            @NonNull SessionHudAndSidebarCoordinator hudSidebarCoordinator) {
        this.activity = activity;
        this.lifecycle = lifecycle;
        this.displayBinder = displayBinder;
        this.inputCoordinator = inputCoordinator;
        this.hudSidebarCoordinator = hudSidebarCoordinator;
        this.assetExtractor = new RuntimeAssetExtractor(activity);
    }

    public Object getStartupLock() {
        return startupLock;
    }

    @Nullable
    public XEnvironment getEnvironment() {
        return environment;
    }

    @Nullable
    public WinHandler getWinHandler() {
        return winHandler;
    }

    @Nullable
    public WineInfo getWineInfo() {
        return wineInfo;
    }

    public String getEmulator() {
        return emulator;
    }

    public String getGraphicsDriver() {
        return graphicsDriver;
    }

    @Nullable
    public HashMap<String, String> getGraphicsDriverConfig() {
        return graphicsDriverConfig;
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

    /**
     * Resolves container/shortcut from the launch Intent, acquires the prefix lease,
     * parses effective container+shortcut overrides, initializes input/display config,
     * and starts optional MIDI SoundFont loading.
     *
     * @return true if launch may proceed, false if the Activity should finish immediately.
     */
    public boolean initializeSession(
            @NonNull Intent intent,
            @NonNull SharedPreferences preferences,
            boolean enableLogs,
            boolean enableWinlatorLogs,
            @NonNull Runnable onCancelExit) {
        contentsManager = new ContentsManager(activity);
        contentsManager.syncContents();

        imageFs = ImageFs.find(activity);
        containerManager = new ContainerManager(activity);
        String shortcutPath = intent.getStringExtra("shortcut_path");
        Log.d("XServerDisplayActivity", "Shortcut Path: " + shortcutPath);

        int containerId = intent.getIntExtra("container_id", 0);
        Log.d("XServerDisplayActivity", "Container ID from Intent: " + containerId);
        if (containerId == 0) {
            Log.d("XServerDisplayActivity", "Container ID is 0, attempting to parse from .desktop file");
            if (shortcutPath != null && !shortcutPath.isEmpty()) {
                containerId = SessionLaunchHelpers.parseContainerIdFromDesktopFile(new File(shortcutPath));
                Log.d("XServerDisplayActivity", "Parsed Container ID from .desktop file: " + containerId);
            }
        }

        String resolvedShortcutName = intent.getStringExtra("shortcut_name");
        if (shortcutPath != null && !shortcutPath.isEmpty()) {
            if (resolvedShortcutName == null || resolvedShortcutName.isEmpty()) {
                resolvedShortcutName = SessionLaunchHelpers.parseShortcutNameFromDesktopFile(new File(shortcutPath));
                Log.d("XServerDisplayActivity", "Parsed Shortcut Name from .desktop file: " + resolvedShortcutName);
            }
        } else {
            Log.d("XServerDisplayActivity", "No shortcut path provided, skipping shortcut parsing.");
        }

        lifecycle.initPlaytime(resolvedShortcutName);

        Log.d("XServerDisplayActivity", "Final Container ID: " + containerId);
        Container container = containerManager.getContainerById(containerId);
        activity.setSessionTarget(container, null);
        if (container == null) {
            Log.e("XServerDisplayActivity", "Failed to retrieve container with ID: " + containerId);
            return false;
        }

        if (!lifecycle.acquirePrefixLease(container)) {
            return false;
        }

        winHandler = new WinHandler(activity);
        wineRequestHandler = new WineRequestHandler(activity);
        File devInputDir = new File(imageFs.getRootDir(), "dev/input");
        if (devInputDir.exists() || devInputDir.mkdirs()) {
            for (int i = 0; i < 4; i++) {
                File eventFile = new File(devInputDir, "event" + i);
                if (eventFile.exists()) eventFile.delete();
            }
        }
        winHandler.setFakeInputPath(devInputDir.getAbsolutePath());

        containerManager.activateContainer(container);

        Shortcut shortcut = null;
        if (shortcutPath != null && !shortcutPath.isEmpty()) {
            shortcut = new Shortcut(container, new File(shortcutPath));
            Shortcut.migrateRetiredBundledFexCore(shortcut, activity);
            com.winlator.cmod.core.PrismRetiredComponents.sanitizeShortcutDxConfig(activity, shortcut);
            PrismGameCompatEngine.applyLaunchLocaleAutoDetection(shortcut);
            PrismGameCompatEngine.applyLaunchCncDdrawAutoDetection(shortcut);
            PrismGameCompatEngine.applyLaunchPresentModeMigration(shortcut);
            com.winlator.cmod.ui.report.PrismGamePresets.applyLaunchEngineBaselineWrapperMigration(shortcut);
            activity.setSessionTarget(container, shortcut);
            if (!SteamLaunch.canLaunch(activity, shortcut)) {
                Toast.makeText(activity,
                        "Configure the Steam game first, then enable Steam and sign in if required.",
                        Toast.LENGTH_LONG).show();
                lifecycle.releasePrefixLease();
                return false;
            }
        }

        if (shortcut == null) Shortcut.preserveContainerGameSettings(container);

        resolveAffinityAndTopology(container, shortcut);

        String wmClass = shortcut != null ? shortcut.getExtra("wmClass", "") : "";
        Log.d("XServerDisplayActivity", "Startup wmClass: " + wmClass);

        firstTimeBoot = container.getExtra("imgVersion").isEmpty();
        wineInfo = WineInfo.fromIdentifier(activity, contentsManager, container.getWineVersion());
        imageFs.setWinePath(wineInfo.path);

        hudSidebarCoordinator.initDebugLogging(enableLogs, enableWinlatorLogs,
                SessionLaunchHelpers.getExecutable(shortcut));

        graphicsDriver = container.getGraphicsDriver();
        String rawGraphicsDriverConfig = container.getGraphicsDriverConfig();
        audioDriver = Container.normalizeAudioDriver(container.getAudioDriver());
        emulator = container.getEmulator();
        midiSoundFont = container.getMIDISoundFont();
        dxwrapper = container.getDXWrapper();
        String rawDxwrapperConfig = container.getDXWrapperConfig();
        String screenSize = container.getScreenSize();
        winHandler.setInputType((byte) container.getInputType());
        lc_all = container.getLC_ALL();

        Log.d("XServerDisplayActivity", "Intent Extras: " + intent.getExtras());

        if (shortcut != null) {
            shortcut.putExtra("lastRunAt", String.valueOf(System.currentTimeMillis()));
            shortcut.saveData();

            graphicsDriver = shortcut.getExtra("graphicsDriver", container.getGraphicsDriver());
            rawGraphicsDriverConfig = shortcut.getExtra("graphicsDriverConfig", container.getGraphicsDriverConfig());
            audioDriver = shortcut.getAudioDriver();
            emulator = shortcut.getExtra("emulator", container.getEmulator());
            dxwrapper = shortcut.getExtra("dxwrapper", container.getDXWrapper());
            rawDxwrapperConfig = shortcut.getExtra("dxwrapperConfig", container.getDXWrapperConfig());
            screenSize = shortcut.getExtra("screenSize", container.getScreenSize());
            lc_all = shortcut.getExtra("lc_all", container.getLC_ALL());
            midiSoundFont = shortcut.getExtra("midiSoundFont", container.getMIDISoundFont());
            String inputType = shortcut.getExtra("inputType");
            if (!inputType.isEmpty()) winHandler.setInputType(Byte.parseByte(inputType));

            boolean xinputDisabled = SessionLifecycleAndCrashHandler.parseBoolean(
                    shortcut.getExtra("disableXinput", "false"));
            winHandler.setXInputDisabled(xinputDisabled);

            String sharpnessEffect = shortcut.getExtra("sharpnessEffect", "None");
            if (!sharpnessEffect.equals("None")) {
                double sharpnessLevel = Double.parseDouble(shortcut.getExtra("sharpnessLevel", "100"));
                double sharpnessDenoise = Double.parseDouble(shortcut.getExtra("sharpnessDenoise", "100"));
                vkbasaltConfig = "effects=" + sharpnessEffect.toLowerCase() + ";casSharpness="
                        + sharpnessLevel / 100 + ";dlsSharpness=" + sharpnessLevel / 100 + ";dlsDenoise="
                        + sharpnessDenoise / 100 + ";enableOnLaunch=True";
            }
            Log.d("XServerDisplayActivity", "XInput Disabled from Shortcut: " + xinputDisabled);
        }

        inputCoordinator.applyInitialPointerSettings(container, shortcut);
        graphicsDriverConfig = GraphicsDriverConfigParser.parseGraphicsDriverConfig(rawGraphicsDriverConfig);
        dxwrapperConfig = DxvkConfigParser.parseConfig(rawDxwrapperConfig, DefaultVersion.DXVK, DefaultVersion.VKD3D);
        initialFpsLimit = PrismFrameRatePolicy.resolveEffectiveFpsLimit(container, shortcut);
        dxwrapperConfig.put(PrismFrameRatePolicy.KEY_FRAMERATE, String.valueOf(initialFpsLimit));

        if (!wineInfo.isWin64()) {
            onExtractFileListener = (file, size) -> {
                String path = file.getPath();
                if (path.contains("system32/")) return null;
                return new File(path.replace("syswow64/", "system32/"));
            };
        }

        String launchDisplayLabel = "X++";
        boolean launchUseDisplayX = displayBinder.isDisplayXEnabled(container, shortcut);
        boolean launchUseEgl = !launchUseDisplayX && (shortcut != null
                ? shortcut.getRendererNative()
                : container.getRendererNative());
        String launchRendererLabel = launchUseDisplayX ? "DisplayX" : (launchUseEgl ? "EGL" : "Vulkan");
        String launchRendererDriverId = shortcut != null
                ? shortcut.getRendererDriverId()
                : container.getRendererDriverId();
        boolean nonSystemRendererDriver = launchRendererDriverId != null
                && !launchRendererDriverId.trim().isEmpty()
                && !"system".equalsIgnoreCase(launchRendererDriverId.trim());
        lifecycle.configureLaunchPreloader(
                onCancelExit,
                com.winlator.cmod.ui.PrismLaunchStages.buildDiagnosticSummary(
                        launchDisplayLabel, launchRendererLabel, graphicsDriver, launchRendererDriverId),
                nonSystemRendererDriver
        );
        displayBinder.initDisplayConfig(
                container, shortcut, screenSize, winHandler, inputCoordinator.isRelativeMouseMovement());

        startMidiIfConfigured();
        controlsProfile = shortcut != null ? shortcut.getExtra("controlsProfile", "") : "";
        return true;
    }

    public void launchSession(
            @NonNull Handler handler,
            @NonNull SharedPreferences preferences,
            @NonNull Runnable onSetupUi,
            @NonNull Runnable onSetupSidebarInputControls,
            @NonNull java.util.function.BiConsumer<ExitReason, Integer> onExit) {
        lifecycle.showSessionNotification();

        Runnable startBootSequence = () -> {
            if (lifecycle.isStopping() || activity.isFinishing() || activity.isDestroyed()) return;
            onSetupUi.run();
            onSetupSidebarInputControls.run();
            if (activity.getShortcut() == null && !inputCoordinator.isSimulateTouchScreen()) {
                inputCoordinator.simulateConfirmInputControlsDialog(winHandler);
            }
            Thread bootThread = new Thread(
                    () -> runBootPipeline(preferences, onExit),
                    "GameSessionBoot");
            bootThread.setDaemon(true);
            bootThread.start();
        };

        final AtomicBoolean launchStarted = new AtomicBoolean(false);
        final Runnable launchOnce = () -> {
            displayBinder.setConfigChangedCallback(null);
            if (launchStarted.compareAndSet(false, true)) {
                startBootSequence.run();
            }
        };

        AndroidDisplayInputSink sink = displayBinder.getInputSink();
        if (sink != null && sink.getScreenInfo().height > sink.getScreenInfo().width) {
            boolean alreadyPortrait =
                    activity.getResources().getConfiguration().orientation == Configuration.ORIENTATION_PORTRAIT;
            activity.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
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

    private void runBootPipeline(
            @NonNull SharedPreferences preferences,
            @NonNull java.util.function.BiConsumer<ExitReason, Integer> onExit) {
        synchronized (startupLock) {
            if (lifecycle.isStopping()) return;
            Container container = activity.getContainer();
            Shortcut shortcut = activity.getShortcut();
            try {
                lifecycle.setBootStage(BootStage.PREPARE_ENV);
                setupWineSystemFiles(container, shortcut);
                if (lifecycle.isStopping()) return;

                lifecycle.setBootStage(BootStage.LOAD_DRIVER);
                try {
                    assetExtractor.extractGraphicsDriverFiles(
                            imageFs,
                            preferences,
                            container,
                            shortcut,
                            graphicsDriver,
                            graphicsDriverConfig,
                            dxwrapper,
                            dxwrapperConfig,
                            displayBinder.getSelectedSurfaceFormat(container, shortcut),
                            vkbasaltConfig,
                            firstTimeBoot,
                            envVars);
                } catch (IllegalStateException error) {
                    Log.e("OpenGLDriver", "Driver startup failed", error);
                    lifecycle.onStartupFailure(error.getMessage(), true,
                            () -> onExit.accept(ExitReason.LAUNCH_FAILURE, -1));
                    return;
                }
                if (lifecycle.isStopping()) return;

                lifecycle.setBootStage(BootStage.START_WINDOW);
                try {
                    setupXEnvironment(preferences, container, shortcut, onExit);
                } catch (IllegalStateException e) {
                    Log.e("LudashiX11", "Display startup failed", e);
                    lifecycle.onStartupFailure(e.getMessage(), true,
                            () -> onExit.accept(ExitReason.LAUNCH_FAILURE, -1));
                }
            } catch (Throwable t) {
                Log.e("XServerDisplayActivity", "Container startup failed", t);
                String message = t.getMessage();
                if (message == null || message.trim().isEmpty()) {
                    message = t.getClass().getSimpleName();
                }
                lifecycle.onStartupFailure(message, false,
                        () -> onExit.accept(ExitReason.LAUNCH_FAILURE, -1));
            }
        }
    }

    private void resolveAffinityAndTopology(@NonNull Container container, @Nullable Shortcut shortcut) {
        String containerCpuList = container.getCPUList(true);
        String containerCpuListWoW64 = container.getCPUListWoW64(true);
        String shortcutCpuList = shortcut != null ? shortcut.getExtra("cpuList", "") : "";
        String shortcutCpuListWoW64 = shortcut != null ? shortcut.getExtra("cpuListWoW64", "") : "";

        String affinityCpuList = !shortcutCpuList.trim().isEmpty() ? shortcutCpuList.trim() : containerCpuList;
        int[] affinityMasks = resolveTaskAffinityMasks(
                containerCpuList,
                containerCpuListWoW64,
                shortcutCpuList,
                shortcutCpuListWoW64);
        taskAffinityMask = affinityMasks[0];
        taskAffinityMaskWoW64 = affinityMasks[1];

        boolean syncCpuTopology = shortcut != null
                ? shortcut.getExtra("syncCpuTopology", container.isSyncCpuTopology() ? "1" : "").equals("1")
                : container.isSyncCpuTopology();

        wineCpuTopologyValue = "";
        if (syncCpuTopology && affinityCpuList != null && !affinityCpuList.isEmpty()) {
            int coreCount = affinityCpuList.split(",").length;
            wineCpuTopologyValue = coreCount + ":" + affinityCpuList;
        }
    }

    public static int[] resolveTaskAffinityMasks(
            @Nullable String containerCpuList,
            @Nullable String containerCpuListWoW64,
            @Nullable String shortcutCpuList,
            @Nullable String shortcutCpuListWoW64) {
        String effectiveCpu = (shortcutCpuList != null && !shortcutCpuList.trim().isEmpty())
                ? shortcutCpuList.trim()
                : (containerCpuList != null ? containerCpuList.trim() : "");
        String effectiveWoW64 = (shortcutCpuListWoW64 != null && !shortcutCpuListWoW64.trim().isEmpty())
                ? shortcutCpuListWoW64.trim()
                : (containerCpuListWoW64 != null ? containerCpuListWoW64.trim() : "");
        return new int[]{
                ProcessHelper.getAffinityMask(effectiveCpu),
                ProcessHelper.getAffinityMask(effectiveWoW64)
        };
    }

    public int getInitialFpsLimit() {
        return initialFpsLimit;
    }

    private void startMidiIfConfigured() {
        if (midiSoundFont.isEmpty()) return;
        try {
            final InputStream in = midiSoundFont.equals(MidiManager.DEFAULT_SF2_FILE)
                    ? activity.getAssets().open(MidiManager.SF2_ASSETS_DIR + "/" + midiSoundFont)
                    : null;
            MidiManager.OnMidiLoadedCallback callback = new MidiManager.OnMidiLoadedCallback() {
                @Override
                public void onSuccess(SF2Soundbank soundbank) {
                    if (lifecycle.isStopping() || activity.isFinishing() || activity.isDestroyed()) return;
                    midiHandler = new MidiHandler();
                    midiHandler.setSoundBank(soundbank);
                    midiHandler.start();
                }

                @Override
                public void onFailed(Exception e) {
                    if (in != null) {
                        try { in.close(); } catch (Exception ignored) {}
                    }
                }
            };
            if (midiSoundFont.equals(MidiManager.DEFAULT_SF2_FILE)) {
                MidiManager.load(in, callback);
            } else {
                MidiManager.load(new File(MidiManager.getSoundFontDir(activity), midiSoundFont), callback);
            }
        } catch (Exception ignored) {}
    }

    private void setupWineSystemFiles(@NonNull Container container, @Nullable Shortcut shortcut) {
        String imgVersion = String.valueOf(imageFs.getVersion());
        boolean containerDataChanged = false;

        if (!container.getExtra("imgVersion").equals(imgVersion)) {
            assetExtractor.applyGeneralPatches(imageFs, wineInfo, container);
            container.putExtra("imgVersion", imgVersion);
            containerDataChanged = true;
        }

        String resolvedDxwrapper = this.dxwrapper;
        String ddrawrapper = dxwrapperConfig != null ? dxwrapperConfig.get("ddrawrapper") : "";
        if (ddrawrapper == null || ddrawrapper.isEmpty()) ddrawrapper = Container.DEFAULT_DDRAWRAPPER;

        if (resolvedDxwrapper != null && resolvedDxwrapper.contains("dxvk")) {
            // Migrate removed legacy DXVK variants to their bundled base versions unless user-installed.
            String selectedDXVK = dxwrapperConfig.get("version");
            String bundledFallback = null;
            if ("1.10.3-arm64ec-async".equals(selectedDXVK) || "1.11.1-sarek".equals(selectedDXVK)) {
                bundledFallback = "1.10.3";
            } else if (com.winlator.cmod.core.PrismRetiredComponents.isRetiredDxvkVersion(selectedDXVK)) {
                // Bundled DXVK 2.3.1 variants were retired; keep user-installed copies but migrate
                // legacy configs to the device-appropriate bundled fallback.
                bundledFallback = DefaultVersion.DXVK;
            }
            if (bundledFallback != null
                    && !com.winlator.cmod.core.PrismRetiredComponents.isDxvkInstalledLocally(activity, selectedDXVK)) {
                Log.w(DX_TAG, "DXVK " + selectedDXVK + " is no longer bundled; using " + bundledFallback);
                dxwrapperConfig.put("version", bundledFallback);
                dxwrapperConfig.put("async", "0");
                dxwrapperConfig.put("asyncCache", "0");
            }

            // Bundled VKD3D 2.14.1 was retired; keep user-installed copies, migrate legacy configs to 3.2.
            String selectedVKD3D = dxwrapperConfig.get("vkd3dVersion");
            if (com.winlator.cmod.core.PrismRetiredComponents.isRetiredVkd3dVersion(selectedVKD3D)
                    && !com.winlator.cmod.core.PrismRetiredComponents.isVkd3dInstalledLocally(activity, selectedVKD3D)) {
                Log.w(DX_TAG, "VKD3D " + selectedVKD3D + " is no longer bundled; using 3.2");
                dxwrapperConfig.put("vkd3dVersion", "3.2");
            }
        }

        resolvedDxwrapper = RuntimeAssetExtractor.resolveEffectiveDxWrapperCacheKey(resolvedDxwrapper, dxwrapperConfig);

        if (RuntimeAssetExtractor.shouldExportCncDdrawConfig(ddrawrapper)) {
            envVars.put("CNC_DDRAW_CONFIG_FILE", RuntimeAssetExtractor.CNC_DDRAW_DEFAULT_CONFIG_FILE);
        }

        if (!resolvedDxwrapper.equals(container.getExtra("dxwrapper"))) {
            assetExtractor.extractDXWrapperFiles(
                    imageFs, contentsManager, wineInfo, onExtractFileListener, envVars, resolvedDxwrapper);
            container.putExtra("dxwrapper", resolvedDxwrapper);
            containerDataChanged = true;
        }

        String wincomponents = shortcut != null
                ? shortcut.getExtra("wincomponents", container.getWinComponents())
                : container.getWinComponents();
        if (!wincomponents.equals(container.getExtra("wincomponents"))) {
            assetExtractor.extractWinComponentFiles(
                    imageFs, wineInfo, container, shortcut, firstTimeBoot, onExtractFileListener);
            container.putExtra("wincomponents", wincomponents);
            containerDataChanged = true;
        }

        String desktopTheme = container.getDesktopTheme();
        ScreenInfo screenInfo = displayBinder.getInputSink().getScreenInfo();
        if (!(desktopTheme + "," + screenInfo).equals(container.getExtra("desktopTheme"))) {
            WineThemeManager.apply(activity, new WineThemeManager.ThemeInfo(desktopTheme), screenInfo);
            container.putExtra("desktopTheme", desktopTheme + "," + screenInfo);
            containerDataChanged = true;
        }

        WineStartMenuCreator.create(activity, container);
        WineUtils.createDosdevicesSymlinks(container);
        WineUtils.ensureChineseFontSupport(activity, container);
        com.winlator.cmod.core.PrismWineSxsHelper.ensureLaunchWinSxS(
                container, wineInfo, imageFs.getWinePath());
        com.winlator.cmod.core.WineAudioCompatPatcher.ensureMsacm32FormatSuggestCompatibility(
                activity, container, imageFs.getWinePath());
        com.winlator.cmod.core.WineAudioCompatPatcher.ensureQuartzDirectSoundFocusCompatibility(
                activity, container, imageFs.getWinePath());
        com.winlator.cmod.core.WineAudioCompatPatcher.ensureWineGstreamerStreamNameCompatibility(
                activity, container, imageFs.getWinePath());

        int inputType = container.getInputType();
        if (shortcut != null) {
            String shortcutInputType = shortcut.getExtra("inputType");
            if (!shortcutInputType.isEmpty()) inputType = Byte.parseByte(shortcutInputType);
        }
        boolean dinputEnabled = (inputType & WinHandler.FLAG_INPUT_TYPE_DINPUT) == WinHandler.FLAG_INPUT_TYPE_DINPUT;

        boolean exclusiveXInput = container.isExclusiveXInput();
        if (shortcut != null) {
            String extra = shortcut.getExtra("exclusiveXInput");
            if (!extra.isEmpty()) exclusiveXInput = extra.equals("1");
        }
        Log.d("XServerDisplayActivity", "Input config: inputType=" + inputType
                + " dinputEnabled=" + dinputEnabled
                + " exclusiveXInput=" + exclusiveXInput);
        WineUtils.setJoystickRegistryKeys(container, dinputEnabled, exclusiveXInput);
        WineUtils.setWinebusOptions(container);

        startupSelection = shortcut != null
                ? shortcut.getExtra("startupSelection", String.valueOf(container.getStartupSelection()))
                : String.valueOf(container.getStartupSelection());

        containerDataChanged |= WineUtils.applyStartupSelection(container, startupSelection);
        if (containerDataChanged) container.saveData();
    }

    private void setupXEnvironment(
            @NonNull SharedPreferences preferences,
            @Nullable Container container,
            @Nullable Shortcut shortcut,
            @NonNull java.util.function.BiConsumer<ExitReason, Integer> onExit) {
        String effectiveLocale = lc_all != null ? lc_all.trim() : "";
        if (effectiveLocale.isEmpty()) {
            Locale appLoc = activity.getResources().getConfiguration().getLocales().isEmpty()
                    ? Locale.getDefault()
                    : activity.getResources().getConfiguration().getLocales().get(0);
            if (appLoc != null && "zh".equalsIgnoreCase(appLoc.getLanguage())) {
                String country = appLoc.getCountry();
                effectiveLocale = ("TW".equalsIgnoreCase(country) || "HK".equalsIgnoreCase(country)
                        || "MO".equalsIgnoreCase(country)) ? "zh_TW.UTF-8" : "zh_CN.UTF-8";
            }
        }
        envVars.put("LC_ALL", effectiveLocale);
        if (!effectiveLocale.isEmpty()) envVars.put("LANG", effectiveLocale);
        envVars.put("WINEPREFIX", imageFs.wineprefix);

        boolean enableWineDebug = preferences.getBoolean("enable_wine_debug", false);
        String wineDebugChannels = preferences.getString("wine_debug_channels", PrismPaths.DEFAULT_WINE_DEBUG_CHANNELS);
        envVars.put("WINEDEBUG", enableWineDebug && !wineDebugChannels.isEmpty()
                ? "+" + wineDebugChannels.replace(",", ",+")
                : "-all");

        String rootPath = imageFs.getRootDir().getPath();
        // Reap any stale guest/support daemons left behind by a previous abnormal exit BEFORE
        // clearing imagefs/tmp so a live wineserver or PulseAudio instance never collides with
        // fresh X11/SHM/PulseAudio sockets or prefix locks.
        if (!ProcessHelper.listRunningGuestSupportProcesses().isEmpty()) {
            Log.w("GameSessionController", "Sweeping stale guest/support processes before launch");
            ProcessHelper.terminateAndReapGuestProcesses(true, 400L, 300L);
        }
        FileUtils.clear(imageFs.getTmpDir());

        guestProgramLauncherComponent = new GuestProgramLauncherComponent(
                contentsManager,
                container != null ? contentsManager.getProfileByEntryName(container.getWineVersion()) : null,
                shortcut);

        if (container != null) {
            guestProgramLauncherComponent.setContainer(container);
            guestProgramLauncherComponent.setWineInfo(wineInfo);
            guestProgramLauncherComponent.setXrandrCapable(SessionLaunchHelpers.isSelectedWineXrandrCapable(wineInfo));
            guestProgramLauncherComponent.setWineCpuTopology(wineCpuTopologyValue);

            String launchArgsOverride = null;
            if (shortcut != null && !shortcut.getExtra("epicAppName").trim().isEmpty()) {
                launchArgsOverride = com.winlator.cmod.epic.EpicLaunch.prepareLaunchArguments(activity, shortcut);
            }
            ArrayList<String> guestArgs = SessionLaunchHelpers.buildWineCommandArgs(
                    displayBinder.getInputSink().getScreenInfo(), shortcut, getOverrideEnvVars(),
                    launchArgsOverride);
            guestProgramLauncherComponent.setGuestCommandArgs(guestArgs);
            guestProgramLauncherComponent.setGuestExecutable(String.join(" ", guestArgs));

            OpenGLDriverDefaults.migrateAutomaticMesaOverride(container);
            if (shortcut != null) OpenGLDriverDefaults.migrateAutomaticMesaOverride(shortcut);
            envVars.putAllMergingCompositeKeys(shortcut != null ? shortcut.getEffectiveEnvVars() : container.getEnvVars());
            RuntimeAssetExtractor.applyImmediatePresentImageCount(envVars, graphicsDriverConfig);
            GuestProgramLauncherComponent.stripUnsafeFdDevFeatures(envVars, android.os.Build.MANUFACTURER);

            assetExtractor.applyOpenGLDriverEnvVars(graphicsDriver, envVars);

            if (!wineCpuTopologyValue.isEmpty()) envVars.put("WINE_CPU_TOPOLOGY", wineCpuTopologyValue);
            if (!envVars.has("WINEESYNC")) envVars.put("WINEESYNC", "1");
            if (!envVars.has("WINE_FAST_YIELD")) envVars.put("WINE_FAST_YIELD", "1");

            ArrayList<String> bindingPaths = new ArrayList<>();
            for (String[] drive : container.drivesIterator()) {
                bindingPaths.add(drive[1]);
            }
            guestProgramLauncherComponent.setBindingPaths(bindingPaths.toArray(new String[0]));

            guestProgramLauncherComponent.setBox64Preset(shortcut != null
                    ? shortcut.getExtra("box64Preset", container.getBox64Preset())
                    : container.getBox64Preset());
            guestProgramLauncherComponent.setFEXCorePreset(shortcut != null
                    ? shortcut.getExtra("fexcorePreset", container.getFEXCorePreset())
                    : container.getFEXCorePreset());
        }

        if (overrideEnvVars != null) {
            envVars.putAll(overrideEnvVars);
            overrideEnvVars.clear();
        }

        // Generate per-container dxvk.conf (VRAM caps) and expose it via DXVK_CONFIG_FILE unless
        // the user/container/shortcut already supplied an explicit config path.
        if (container != null && dxwrapper != null && dxwrapper.contains("dxvk")) {
            try {
                DxvkConfigParser.applyManagedConfig(container.getRootDir(), graphicsDriverConfig, envVars);
            } catch (Exception e) {
                Log.w("DXVK", "Unable to apply managed dxvk.conf", e);
            }
        }

        // Enable the tested offscreen check cache for Proton; keep per-game/container overrides.
        if (wineInfo != null && "proton".equals(wineInfo.type) && !envVars.has("WINE_OFFSCREEN_CHECK_MS")) {
            envVars.put("WINE_OFFSCREEN_CHECK_MS", "100");
        }

        environment = new XEnvironment(activity, imageFs);
        environment.addComponent(new SysVSharedMemoryComponent(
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
            environment.addComponent(new ALSAComponent(activity, imageFs));
        } else if (audioDriver.equals("pulse-audio-gn")) {
            envVars.put("PULSE_SERVER", rootPath + UnixSocketConfig.PULSE_SERVER_PATH);
            environment.addComponent(new PulseAudioComponent(
                    UnixSocketConfig.createSocket(rootPath, UnixSocketConfig.PULSE_SERVER_PATH)));
        }

        if (lifecycle.isStopping()) return;
        SteamLaunch.apply(activity, shortcut, envVars);
        PrismGameCompatEngine.applyLaunchCompat(activity, container, shortcut, envVars);
        guestProgramLauncherComponent.setEnvVars(envVars);
        guestProgramLauncherComponent.setTerminationCallback(status -> activity.runOnUiThread(() ->
                lifecycle.onGuestTerminated(status, container, shortcut,
                        () -> onExit.accept(ExitReason.GUEST_EXITED, status))));

        environment.addComponent(guestProgramLauncherComponent);
        lifecycle.recordGuestLaunchStarted();

        File devInputDir = new File(imageFs.getRootDir(), "dev/input");
        if (!devInputDir.exists()) devInputDir.mkdirs();

        if (winHandler != null) winHandler.preAssignConnectedControllers();

        if (lifecycle.isStopping()) return;
        environment.startEnvironmentComponents();
        winHandler.start();
        if (wineRequestHandler != null) wineRequestHandler.start();
        dxwrapperConfig = null;
    }

    public void assignNativeTaskAffinity(int processId, @Nullable String className, boolean wow64) {
        if (className != null && !className.isEmpty()
                && !className.equalsIgnoreCase("explorer.exe")
                && !className.equalsIgnoreCase("winhandler.exe")) {
            lifecycle.markGameWindowMapped();
        }
        int processAffinity = wow64 ? taskAffinityMaskWoW64 : taskAffinityMask;
        if (processAffinity == 0 || winHandler == null) return;
        if (processId > 0) {
            winHandler.setProcessAffinity(processId, processAffinity);
        } else if (className != null && !className.isEmpty()) {
            winHandler.setProcessAffinity(className, processAffinity);
        }
    }

    public void stopGuestProgram() {
        try {
            if (guestProgramLauncherComponent != null) guestProgramLauncherComponent.stop();
        } catch (Throwable ignored) {}
    }

    public void stopRuntimeComponents() {
        // Stop guest processes first (while X11/SHM/audio/IPC are still alive so wineserver
        // and DXVK/Mesa can flush caches cleanly), then stop IPC handlers and remaining
        // XEnvironment components in LIFO order (Audio -> NativeX11 -> SysVSharedMemory).
        stopGuestProgram();
        try { if (midiHandler != null) midiHandler.stop(); } catch (Throwable ignored) {}
        try { if (winHandler != null) winHandler.stop(); } catch (Throwable ignored) {}
        try { if (wineRequestHandler != null) wineRequestHandler.stop(); } catch (Throwable ignored) {}
        try { if (environment != null) environment.stopEnvironmentComponents(); } catch (Throwable ignored) {}
    }
}
