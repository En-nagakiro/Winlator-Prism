package com.winlator.cmod.container;

import android.os.Environment;

import com.winlator.cmod.box64.Box64Preset;
import com.winlator.cmod.core.AudioOutputSettings;
import com.winlator.cmod.core.DefaultVersion;
import com.winlator.cmod.core.EnvVars;
import com.winlator.cmod.core.FileUtils;
import com.winlator.cmod.core.KeyValueSet;
import com.winlator.cmod.core.WineInfo;
import com.winlator.cmod.core.VideoDecoderSettings;
import com.winlator.cmod.core.WineThemeManager;
import com.winlator.cmod.core.model.AudioConfig;
import com.winlator.cmod.core.model.ContainerConfig;
import com.winlator.cmod.core.model.ContainerJsonCodec;
import com.winlator.cmod.core.model.DisplayConfig;
import com.winlator.cmod.core.model.DisplayServer;
import com.winlator.cmod.core.model.DriveMapping;
import com.winlator.cmod.core.model.DxWrapperConfig;
import com.winlator.cmod.core.model.EmulatorConfig;
import com.winlator.cmod.core.model.FrameGenConfig;
import com.winlator.cmod.core.model.GraphicsConfig;
import com.winlator.cmod.core.model.InputConfig;
import com.winlator.cmod.core.model.RendererBackend;
import com.winlator.cmod.core.model.SurfaceFormat;
import com.winlator.cmod.core.model.VideoConfig;
import com.winlator.cmod.core.model.WineConfig;
import com.winlator.cmod.fexcore.FEXCorePreset;
import com.winlator.cmod.winhandler.WinHandler;
import com.winlator.cmod.xenvironment.ImageFs;
import com.winlator.cmod.xserver.ScreenInfo;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

public class Container {
    public static final String DEFAULT_DISPLAY_DRIVER = "egl";
    public static final String DEFAULT_ENV_VARS = "WRAPPER_MAX_IMAGE_COUNT=0 ZINK_DESCRIPTORS=lazy ZINK_DEBUG=compact MESA_SHADER_CACHE_DISABLE=false MESA_SHADER_CACHE_MAX_SIZE=512MB mesa_glthread=true WINEESYNC=1 FD_MESA_DEBUG=hiprio,sysmem TU_DEBUG=noconform,sysmem VKD3D_SHADER_MODEL=6_6";
    public static final String DEFAULT_SCREEN_SIZE = "1280x720";
    public static final String DEFAULT_GRAPHICS_DRIVER = "wrapper";
    public static final String DEFAULT_AUDIO_DRIVER = "alsa-oboe";
    public static final String DEFAULT_EMULATOR = "FEXCore";
    public static final String DEFAULT_DXWRAPPER = "dxvk+vkd3d";
    public static final int DEFAULT_FRAME_RATE = 60;
    public static final String DEFAULT_DXWRAPPERCONFIG = "version=" + DefaultVersion.DXVK + ",framerate=" + DEFAULT_FRAME_RATE + ",async=0,asyncCache=0" + ",vkd3dVersion=" + DefaultVersion.VKD3D + ",vkd3dLevel=12_1" + ",ddrawrapper=" + Container.DEFAULT_DDRAWRAPPER + ",csmt=3" + ",gpuName=NVIDIA GeForce GTX 480" + ",videoMemorySize=2048" + ",strict_shader_math=1" + ",OffscreenRenderingMode=fbo" + ",renderer=gl";
    public static final String DEFAULT_GRAPHICSDRIVERCONFIG =
            "vulkanVersion=1.3" + ";version=" + ";blacklistedExtensions=" + ";maxDeviceMemory=0" + ";presentMode=mailbox" + ";syncFrame=0" + ";disablePresentWait=0" + ";resourceType=auto" + ";bcnEmulation=auto" + ";bcnEmulationType=compute" + ";bcnEmulationCache=0" + ";gpuName=Device";
    public static final String DEFAULT_DDRAWRAPPER = "none";
    public static final String DEFAULT_WINCOMPONENTS = "direct3d=1,directsound=0,directmusic=0,directshow=0,directplay=0,xaudio=0,vcrun2010=1";
    public static final String FALLBACK_WINCOMPONENTS = "direct3d=1,directsound=1,directmusic=1,directshow=1,directplay=1,xaudio=1,vcrun2010=1";
    public static final String DEFAULT_DRIVES = "F:"+Environment.getExternalStorageDirectory().getAbsolutePath()+"D:"+Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
    public static final byte STARTUP_SELECTION_NORMAL = 0;
    public static final byte STARTUP_SELECTION_ESSENTIAL = 1;
    public static final byte STARTUP_SELECTION_AGGRESSIVE = 2;
    public static final byte MAX_DRIVE_LETTERS = 26;
    public final int id;
    private String name;
    private String screenSize = DEFAULT_SCREEN_SIZE;
    private String envVars = DEFAULT_ENV_VARS;
    private String graphicsDriver = DEFAULT_GRAPHICS_DRIVER;
    private String graphicsDriverConfig = DEFAULT_GRAPHICSDRIVERCONFIG;
    private String dxwrapper = DEFAULT_DXWRAPPER;
    private String dxwrapperConfig = "";
    private String wincomponents = DEFAULT_WINCOMPONENTS;
    private String audioDriver = DEFAULT_AUDIO_DRIVER;
    private String drives = DEFAULT_DRIVES;
    private String wineVersion = WineInfo.MAIN_WINE_VERSION.identifier();
    private boolean showFPS;
    private boolean rendererNative = false;
    private String rendererPresentMode = "fifo";
    private String rendererDriverId = "system";
    private int rendererFilterMode = 0;
    private boolean rendererSwapRB = false;
    private boolean fullscreenStretched;
    private byte startupSelection = STARTUP_SELECTION_ESSENTIAL;
    private String cpuList;
    private String cpuListWoW64;
    private boolean syncCpuTopology = false;
    private String desktopTheme = WineThemeManager.DEFAULT_DESKTOP_THEME;
    private String fexcoreVersion;
    private String fexcorePreset = FEXCorePreset.INTERMEDIATE;
    private String box64Preset = Box64Preset.COMPATIBILITY;
    private File rootDir;
    private JSONObject extraData;
    private String midiSoundFont = "";
    private int inputType = WinHandler.DEFAULT_INPUT_TYPE;
    private String lc_all = "";
    private String box64Version;
    private String emulator;
    private boolean exclusiveXInput = true;
    private boolean forceSsbs = true;
    private Integer primaryController;
    private String controllerMapping;
    private final LinkedHashMap<String, String> unknownTopLevel = new LinkedHashMap<>();
    private ContainerManager containerManager;



    public Container(int id) {
        this.id = id;
        this.name = "Container-"+id;
    }

    public Container(int id, ContainerManager containerManager) {
        this.id = id;
        this.name = "Container-"+id;
        this.containerManager = containerManager;
    }

    public ContainerManager getManager() {
        return containerManager;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getScreenSize() {
        return screenSize;
    }

    public void setScreenSize(String screenSize) {
        this.screenSize = screenSize;
    }

    public String getEnvVars() {
        return envVars;
    }

    public void setEnvVars(String envVars) {
        this.envVars = envVars != null ? envVars : "";
    }

    public String getGraphicsDriver() {
        return graphicsDriver;
    }

    public void setGraphicsDriver(String graphicsDriver) {
        this.graphicsDriver = graphicsDriver;
    }

    public String getGraphicsDriverConfig() {
        return this.graphicsDriverConfig;
    }

    public void setGraphicsDriverConfig(String graphicsDriverConfig) {
        this.graphicsDriverConfig = graphicsDriverConfig;
    }

    public boolean isRendererNative() { return rendererNative; }
    public boolean getRendererNative() { return rendererNative; }
    public void setRendererNative(boolean v) { this.rendererNative = v; }
    public String getRendererPresentMode() { return rendererPresentMode; }
    public void setRendererPresentMode(String v) { this.rendererPresentMode = v != null ? v : "fifo"; }
    public String getRendererDriverId() { return rendererDriverId; }
    public void setRendererDriverId(String v) { this.rendererDriverId = v != null ? v : ""; }
    public int getRendererFilterMode() { return rendererFilterMode; }
    public void setRendererFilterMode(int v) {
        this.rendererFilterMode = v;
        putExtra("graphicsFilterMode", null);
    }
    public boolean getRendererSwapRB() { return rendererSwapRB; }
    public void setRendererSwapRB(boolean v) { this.rendererSwapRB = v; }

    public boolean getUseDisplayX() {
        return "1".equals(getExtra("useDisplayX", "0"));
    }
    public void setUseDisplayX(boolean v) {
        putExtra("useDisplayX", v ? "1" : "0");
    }

    public boolean getTrueDisplayX() {
        String value = getExtra("trueDisplayX", null);
        if (value != null) return "1".equals(value);
        String backend = legacyDisplayXValue(getExtra("displayxConfig", null), "backend");
        if (backend != null) return "displayx".equalsIgnoreCase(backend);
        return "1".equals(legacyDisplayXValue(getExtra("displayxConfig", null), "trueDisplayX"));
    }
    public void setTrueDisplayX(boolean v) {
        putExtra("trueDisplayX", v ? "1" : "0");
    }

    public String getSurfaceFormat() {
        String value = getExtra("surfaceFormat", null);
        if (value == null || value.isEmpty()) value = getUseDisplayX() ? "rgba8" : "bgra8";
        return "bgra8".equalsIgnoreCase(value) ? "bgra8" : "rgba8";
    }
    public void setSurfaceFormat(String value) {
        putExtra("surfaceFormat", "bgra8".equalsIgnoreCase(value) ? "bgra8" : "rgba8");
    }

    public boolean getDisplayXPerformanceMode() {
        return "1".equals(getExtra("displayXPerformanceMode", "1"));
    }
    public void setDisplayXPerformanceMode(boolean v) {
        putExtra("displayXPerformanceMode", v ? "1" : "0");
    }

    public boolean getDisplayXPresentAtRefreshRate() {
        String value = getExtra("displayXPresentAtRefreshRate", null);
        if (value == null) value = legacyDisplayXValue(getExtra("displayxConfig", null), "presentRR");
        return "1".equals(value);
    }
    public void setDisplayXPresentAtRefreshRate(boolean v) {
        putExtra("displayXPresentAtRefreshRate", v ? "1" : "0");
    }

    public boolean getDisplayXBackPressure() {
        return "1".equals(getExtra("displayXBackPressure", "0"));
    }

    public String getDisplayXPresentMode() {
        String value = getExtra("displayXPresentMode", null);
        if (value == null || value.isEmpty())
            value = legacyDisplayXValue(getExtra("displayxConfig", null), "presentMode");
        if (value == null || value.isEmpty()) {
            String previous = getExtra("displayXBackPressure", null);
            return previous != null ? ("1".equals(previous) ? "fifo" : "mailbox") : "auto";
        }
        return normalizeDisplayXPresentMode(value);
    }

    public void setDisplayXPresentMode(String value) {
        putExtra("displayXPresentMode", normalizeDisplayXPresentMode(value));
    }

    static String normalizeDisplayXPresentMode(String value) {
        return "fifo".equalsIgnoreCase(value) ? "fifo" : "mailbox".equalsIgnoreCase(value) ? "mailbox" : "auto";
    }
    public String getDisplayXDynamicRange() {
        String value = getExtra("displayXDynamicRange", null);
        if (value == null) value = legacyDisplayXValue(getExtra("displayxConfig", null), "dynamicRange");
        return "hdr".equalsIgnoreCase(value) ? "hdr" : "sdr";
    }
    public void setDisplayXDynamicRange(String value) {
        putExtra("displayXDynamicRange", "hdr".equalsIgnoreCase(value) ? "hdr" : "sdr");
    }

    static String legacyDisplayXValue(String config, String key) {
        if (config == null || config.isEmpty()) return null;
        for (String entry : config.split(",")) {
            int separator = entry.indexOf('=');
            if (separator == key.length() && entry.substring(0, separator).equals(key)) {
                String value = entry.substring(separator + 1);
                return value.isEmpty() ? null : value;
            }
        }
        return null;
    }
    public void setDisplayXBackPressure(boolean v) {
        putExtra("displayXBackPressure", v ? "1" : "0");
    }

    public boolean getDisplayXPrecisePresentation() {
        return "1".equals(getExtra("displayXPrecisePresentation", "0"));
    }
    public void setDisplayXPrecisePresentation(boolean v) {
        putExtra("displayXPrecisePresentation", v ? "1" : "0");
    }

    public String getDXWrapper() {
        return dxwrapper;
    }

    public void setDXWrapper(String dxwrapper) {
        this.dxwrapper = dxwrapper;
    }

    public String getDXWrapperConfig() {
        return dxwrapperConfig;
    }

    public void setDXWrapperConfig(String dxwrapperConfig) {
        this.dxwrapperConfig = dxwrapperConfig != null ? dxwrapperConfig : "";
    }

    public String getAudioDriver() {
        return audioDriver;
    }

    public static String normalizeAudioDriver(String audioDriver) {
        if (audioDriver == null || audioDriver.trim().isEmpty()) return DEFAULT_AUDIO_DRIVER;
        String value = com.winlator.cmod.core.StringUtils.parseIdentifier(audioDriver.trim());
        switch (value) {
            case "pulseaudio":
            case "pulse-audio":
            case "pulse-audio-gn":
                return "pulse-audio-gn";
            default:
                // ALSA and the retired Oboe backend now use the direct ALSA–Oboe plugin.
                return DEFAULT_AUDIO_DRIVER;
        }
    }

    public static String getAudioDriverLabel(String audioDriver) {
        return "pulse-audio-gn".equals(normalizeAudioDriver(audioDriver)) ? "PulseAudio-GN" : "Alsa-Oboe";
    }

    public void setAudioDriver(String audioDriver) {
        this.audioDriver = normalizeAudioDriver(audioDriver);
    }

    public String getBuiltinDecoder() {
        return VideoDecoderSettings.decoder(getExtra("builtinDecoder", null),
                VideoDecoderSettings.value(wincomponents, "builtinDecoder", false),
                VideoDecoderSettings.value(envVars, "WINE_USE_DMO", true), VideoDecoderSettings.DEFAULT_DECODER);
    }

    public void setBuiltinDecoder(String value) { putExtra("builtinDecoder", VideoDecoderSettings.normalizeDecoder(value)); }

    public boolean getSoftwareDecoding() {
        return VideoDecoderSettings.software(getExtra("softwareDecoding", null),
                VideoDecoderSettings.value(wincomponents, "softwareDecoding", false),
                VideoDecoderSettings.value(envVars, "WINE_DO_NOT_CREATE_DXGI_DEVICE_MANAGER", true), false);
    }

    public void setSoftwareDecoding(boolean value) { putExtra("softwareDecoding", value ? "1" : "0"); }

    public String getWinComponents() {
        return wincomponents;
    }

    public void setWinComponents(String wincomponents) {
        this.wincomponents = wincomponents;
    }

    public String getDrives() {
        return drives;
    }

    public void setDrives(String drives) {
        this.drives = drives;
    }

    public String getLC_ALL() {
        return lc_all;
    }

    public void setLC_ALL(String lc_all) {
        this.lc_all = lc_all;
    }

    public boolean isFullscreenStretched() { return fullscreenStretched; }

    public boolean isShowFPS() {
        return showFPS;
    }

    public void setFullscreenStretched(boolean fullscreenStretched) { this.fullscreenStretched = fullscreenStretched; }

    public void setShowFPS(boolean showFPS) {
        this.showFPS = showFPS;
    }

    public byte getStartupSelection() {
        return startupSelection;
    }

    public void setStartupSelection(byte startupSelection) {
        this.startupSelection = startupSelection;
    }

    public String getCPUList() {
        return getCPUList(false);
    }

    public String getCPUList(boolean allowFallback) {
        return cpuList != null ? cpuList : (allowFallback ? getFallbackCPUList() : null);
    }

    public void setCPUList(String cpuList) {
        this.cpuList = cpuList != null && !cpuList.isEmpty() ? cpuList : null;
    }

    public String getCPUListWoW64() {
        return getCPUListWoW64(false);
    }

    public String getCPUListWoW64(boolean allowFallback) {
        return cpuListWoW64 != null ? cpuListWoW64 : (allowFallback ? getFallbackCPUListWoW64() : null);
    }

    public void setCPUListWoW64(String cpuListWoW64) {
        this.cpuListWoW64 = cpuListWoW64 != null && !cpuListWoW64.isEmpty() ? cpuListWoW64 : null;
    }

    public boolean isSyncCpuTopology() {
        return syncCpuTopology;
    }

    public void setSyncCpuTopology(boolean syncCpuTopology) {
        this.syncCpuTopology = syncCpuTopology;
    }

    public void setFEXCoreVersion(String version) {
        this.fexcoreVersion = version;
    }

    public String getFEXCoreVersion() {
        return this.fexcoreVersion;
    }

    public void setFEXCorePreset(String preset) {
        this.fexcorePreset = preset;
    }

    public String getFEXCorePreset() {
        return fexcorePreset;
    }

    public String getBox64Preset() {
        return box64Preset;
    }

    public void setBox64Preset(String box64Preset) {
        this.box64Preset = box64Preset;
    }

    public String getBox64Version() { return box64Version; }

    public void setBox64Version(String version) { this.box64Version = version; }

    public void setEmulator(String emulator) {
        this.emulator = emulator;
    }

    public String getEmulator() {
        return this.emulator;
    }

    public File getRootDir() {
        return rootDir;
    }

    public void setRootDir(File rootDir) {
        this.rootDir = rootDir;
    }

    public synchronized void setExtraData(JSONObject extraData) {
        this.extraData = extraData;
    }

    public synchronized String getExtra(String name) {
        return getExtra(name, "");
    }

    public synchronized String getExtra(String name, String fallback) {
        try {
            return extraData != null && extraData.has(name) ? extraData.getString(name) : fallback;
        }
        catch (JSONException e) {
            return fallback;
        }
    }

    public synchronized void putExtra(String name, Object value) {
        if (extraData == null) extraData = new JSONObject();
        try {
            if (value != null) {
                extraData.put(name, value);
            }
            else extraData.remove(name);
        }
        catch (JSONException e) {}
    }

    public String getWineVersion() {
        return wineVersion;
    }

    public void setWineVersion(String wineVersion) {
        this.wineVersion = wineVersion;
    }

    public File getConfigFile() {
        return new File(rootDir, ".container");
    }

    public File getDesktopDir() {
        return new File(rootDir, ".wine/drive_c/users/"+ImageFs.USER+"/Desktop/");
    }

    public File getStartMenuDir() {
        return new File(rootDir, ".wine/drive_c/ProgramData/Microsoft/Windows/Start Menu/");
    }

    public File getIconsDir(int size) {
        return new File(rootDir, ".local/share/icons/hicolor/"+size+"x"+size+"/apps/");
    }

    public String getDesktopTheme() {
        return desktopTheme;
    }

    public void setDesktopTheme(String desktopTheme) {
        this.desktopTheme = desktopTheme;
    }

    public String getMIDISoundFont() {
        return midiSoundFont;
    }

    public void setMidiSoundFont(String fileName) {
        midiSoundFont = fileName;
    }

    public int getInputType() {
        return inputType;
    }

    public void setInputType(int inputType) {
        this.inputType = inputType;
    }


    public boolean isExclusiveXInput() {
        return exclusiveXInput;
    }

    public void setExclusiveXInput(boolean exclusiveXInput) {
        this.exclusiveXInput = exclusiveXInput;
    }

    public boolean isForceSsbs() { return forceSsbs; }

    public void setForceSsbs(boolean forceSsbs) { this.forceSsbs = forceSsbs; }


    public Iterable<String[]> drivesIterator() {
        return drivesIterator(drives);
    }

    public static Iterable<String[]> drivesIterator(final String drives) {
        final int[] index = {drives.indexOf(":")};
        final String[] item = new String[2];
        return () -> new Iterator<String[]>() {
            @Override
            public boolean hasNext() {
                return index[0] != -1;
            }

            @Override
            public String[] next() {
                item[0] = String.valueOf(drives.charAt(index[0]-1));
                int nextIndex = drives.indexOf(":", index[0]+1);
                item[1] = drives.substring(index[0]+1, nextIndex != -1 ? nextIndex-1 : drives.length());
                index[0] = nextIndex;
                return item;
            }
        };
    }

    public synchronized ContainerConfig toConfig() {
        Map<String, String> unknownExtras = new LinkedHashMap<>();
        if (extraData != null) {
            for (Iterator<String> it = extraData.keys(); it.hasNext(); ) {
                String key = it.next();
                if (!ContainerJsonCodec.isKnownExtraKey(key)) {
                    String val = extraData.optString(key, null);
                    if (val != null) unknownExtras.put(key, val);
                }
            }
            if (extraData.has("displayXBackPressure") && !extraData.has("displayXPresentMode")) {
                String bp = extraData.optString("displayXBackPressure", null);
                if (bp != null) unknownExtras.put("displayXBackPressure", bp);
            }
        }

        boolean useDisplayX = getUseDisplayX();
        int effectiveFilterMode = rendererFilterMode;
        String gfxFilterExtra = getExtra("graphicsFilterMode", null);
        if (gfxFilterExtra != null && !gfxFilterExtra.isEmpty()) {
            try { effectiveFilterMode = Integer.parseInt(gfxFilterExtra); }
            catch (NumberFormatException ignored) {}
        }

        int hudMode = parseIntOrDefault(getExtra("hudMode", null), showFPS ? 2 : 0);
        String fpsEnabledRaw = getExtra("nativeFpsLimiterEnabled", null);
        Boolean fpsLimiterEnabled = fpsEnabledRaw != null ? "1".equals(fpsEnabledRaw) : null;

        FrameGenConfig frameGen = new FrameGenConfig(
                nonBlankOrDefault(getExtra("frameGenEngine", null), "wfg"),
                "1".equals(getExtra("frameGen", "0")),
                parseIntOrDefault(getExtra("frameGenMultiplier", null), 2),
                parseIntOrDefault(getExtra("frameGenTargetRate", null), -1),
                parseIntOrDefault(getExtra("frameGenFlowScale", null), 70)
        );

        DisplayConfig display = new DisplayConfig(
                new ScreenInfo(screenSize != null && !screenSize.isEmpty() ? screenSize : DEFAULT_SCREEN_SIZE),
                DisplayServer.fromWire(getExtra("displayServer", null)),
                RendererBackend.fromFlags(useDisplayX, rendererNative),
                rendererNative,
                useDisplayX,
                SurfaceFormat.fromWire(getSurfaceFormat(), useDisplayX ? SurfaceFormat.RGBA8 : SurfaceFormat.BGRA8),
                rendererPresentMode != null ? rendererPresentMode : "fifo",
                rendererDriverId != null ? rendererDriverId : "system",
                effectiveFilterMode,
                rendererSwapRB,
                fullscreenStretched,
                "1".equals(getExtra("simTouchScreen", "0")),
                getTrueDisplayX(),
                getDisplayXPerformanceMode(),
                getDisplayXPresentAtRefreshRate(),
                getDisplayXPresentMode(),
                getDisplayXDynamicRange(),
                getDisplayXPrecisePresentation(),
                frameGen,
                parseIntOrDefault(getExtra("graphicsPostFXMode", null), 0),
                parseIntOrDefault(getExtra("graphicsColorMode", null), 0),
                parseIntOrDefault(getExtra("graphicsSharpness", null), 50),
                parseIntOrDefault(getExtra("nativeFpsLimit", null), 0),
                fpsLimiterEnabled,
                parseIntOrDefault(getExtra("graphicsFpsPreset", null), 0),
                hudMode,
                showFPS
        );

        GraphicsConfig graphics = ContainerJsonCodec.parseGraphicsConfig(
                GraphicsConfig.normalizeLegacyDriver(graphicsDriver),
                graphicsDriverConfig != null ? graphicsDriverConfig : "",
                nonBlankOrDefault(getExtra("freedrenoVersion", null), "Bundled")
        );

        DxWrapperConfig dxWrapperCfg = ContainerJsonCodec.parseDxWrapperConfig(
                DxWrapperConfig.normalizeLegacyWrapper(dxwrapper),
                dxwrapperConfig != null ? dxwrapperConfig : ""
        );

        EmulatorConfig emulatorCfg = new EmulatorConfig(
                nonBlankOrDefault(emulator, EmulatorConfig.DEFAULT_EMULATOR),
                box64Version != null ? box64Version : "",
                box64Preset != null ? box64Preset : Box64Preset.COMPATIBILITY,
                fexcoreVersion != null ? fexcoreVersion : EmulatorConfig.DEFAULT_FEXCORE_VERSION,
                fexcorePreset != null ? fexcorePreset : FEXCorePreset.INTERMEDIATE,
                forceSsbs,
                cpuList != null ? cpuList : "",
                cpuListWoW64 != null ? cpuListWoW64 : "",
                syncCpuTopology
        );

        AudioConfig audioCfg = new AudioConfig(
                AudioConfig.normalizeDriver(audioDriver),
                nonBlankOrDefault(getExtra(AudioOutputSettings.API, null), AudioOutputSettings.AUTO),
                nonBlankOrDefault(getExtra(AudioOutputSettings.BUFFER, null), AudioOutputSettings.AUTO),
                nonBlankOrDefault(getExtra(AudioOutputSettings.LATENCY, null), AudioOutputSettings.AUTO),
                midiSoundFont != null ? midiSoundFont : ""
        );

        VideoConfig videoCfg = new VideoConfig(getBuiltinDecoder(), getSoftwareDecoding());

        InputConfig inputCfg = new InputConfig(
                inputType,
                exclusiveXInput,
                primaryController,
                controllerMapping,
                getExtra("mouseWarpOverride", null)
        );

        WineConfig wineCfg = new WineConfig(
                nonBlankOrDefault(wineVersion, WineConfig.MAIN_WINE_VERSION),
                startupSelection,
                lc_all != null ? lc_all : "",
                desktopTheme != null ? desktopTheme : WineConfig.DEFAULT_DESKTOP_THEME
        );

        return new ContainerConfig(
                id,
                name != null ? name : ("Container-" + id),
                ContainerConfig.CURRENT_SCHEMA_VERSION,
                display,
                graphics,
                dxWrapperCfg,
                emulatorCfg,
                audioCfg,
                videoCfg,
                inputCfg,
                wineCfg,
                DriveMapping.parseAll(drives),
                new EnvVars(envVars).toMap(),
                ContainerJsonCodec.parseWinComponents(wincomponents),
                unknownExtras,
                new LinkedHashMap<>(unknownTopLevel)
        );
    }

    private static int parseIntOrDefault(String value, int fallback) {
        if (value == null || value.isEmpty()) return fallback;
        try { return Integer.parseInt(value.trim()); }
        catch (NumberFormatException e) { return fallback; }
    }

    private static String nonBlankOrDefault(String value, String fallback) {
        return (value != null && !value.trim().isEmpty()) ? value : fallback;
    }

    public synchronized void saveData() {
        FileUtils.writeString(getConfigFile(), ContainerJsonCodec.encode(toConfig()));
    }


    public synchronized void loadData(JSONObject data) throws JSONException {
        wineVersion = WineInfo.MAIN_WINE_VERSION.identifier();
        dxwrapperConfig = "";
        ContainerConfig config = ContainerJsonCodec.decode(data.toString());

        if (data.has("name")) setName(config.getName());
        if (data.has("screenSize")) setScreenSize(config.getDisplay().getScreenSize().toString());
        if (data.has("envVars")) setEnvVars(new EnvVars(config.getEnv()).toEscapedString());
        if (data.has("cpuList")) setCPUList(config.getEmulator().getCpuList());
        if (data.has("cpuListWoW64")) setCPUListWoW64(config.getEmulator().getCpuListWoW64());
        if (data.has("syncCpuTopology")) setSyncCpuTopology(config.getEmulator().getSyncCpuTopology());
        if (data.has("graphicsDriver")) setGraphicsDriver(config.getGraphics().getDriver());
        if (data.has("graphicsDriverConfig")) {
            setGraphicsDriverConfig(ContainerJsonCodec.formatGraphicsConfig(config.getGraphics()));
        }
        if (data.has("rendererNative")) rendererNative = config.getDisplay().getRendererNative();
        if (data.has("rendererPresentMode")) rendererPresentMode = config.getDisplay().getPresentMode();
        if (data.has("rendererDriverId")) rendererDriverId = config.getDisplay().getRendererDriverId();
        if (data.has("rendererFilterMode")) rendererFilterMode = config.getDisplay().getFilterMode();
        if (data.has("rendererSwapRB")) rendererSwapRB = config.getDisplay().getSwapRB();
        if (data.has("emulator")) setEmulator(config.getEmulator().getEmulator());
        if (data.has("wincomponents") || data.has("dxcomponents")) {
            setWinComponents(ContainerJsonCodec.formatWinComponents(config.getWinComponents()));
        }
        if (data.has("dxwrapper")) setDXWrapper(config.getDxWrapper().getWrapper());
        if (data.has("dxwrapperConfig")) {
            String rawDx = data.optString("dxwrapperConfig", "");
            setDXWrapperConfig(rawDx.isEmpty() ? "" : ContainerJsonCodec.formatDxWrapperConfig(config.getDxWrapper()));
        }
        if (data.has("drives")) setDrives(DriveMapping.formatAll(config.getDrives()));
        if (data.has("showFPS")) setShowFPS(config.getDisplay().getShowFPS());
        if (data.has("fullscreenStretched")) setFullscreenStretched(config.getDisplay().getFullscreenStretched());
        if (data.has("inputType")) setInputType(config.getInput().getInputType());
        if (data.has("startupSelection")) setStartupSelection(config.getWine().getStartupSelection());
        if (data.has("wineVersion")) setWineVersion(config.getWine().getWineVersion());
        if (data.has("box64Version")) setBox64Version(config.getEmulator().getBox64Version());
        if (data.has("fexcoreVersion")) setFEXCoreVersion(config.getEmulator().getFexcoreVersion());
        if (data.has("fexcorePreset")) setFEXCorePreset(config.getEmulator().getFexcorePreset());
        if (data.has("box64Preset")) setBox64Preset(config.getEmulator().getBox64Preset());
        if (data.has("audioDriver")) setAudioDriver(config.getAudio().getDriver());
        if (data.has("desktopTheme")) setDesktopTheme(config.getWine().getDesktopTheme());
        if (data.has("midiSoundFont")) setMidiSoundFont(config.getAudio().getMidiSoundFont());
        if (data.has("lc_all")) setLC_ALL(config.getWine().getLcAll());
        if (data.has("exclusiveXInput")) setExclusiveXInput(config.getInput().getExclusiveXInput());
        if (data.has("forceSsbs")) setForceSsbs(config.getEmulator().getForceSsbs());

        primaryController = config.getInput().getPrimaryController();
        controllerMapping = config.getInput().getControllerMapping();
        unknownTopLevel.clear();
        unknownTopLevel.putAll(config.getUnknownTopLevel());

        if (data.has("extraData")) {
            setExtraData(data.getJSONObject("extraData"));
        }
        if (!VideoConfig.DEFAULT_DECODER.equals(config.getVideo().getBuiltinDecoder())
                && getExtra("builtinDecoder", null) == null) {
            putExtra("builtinDecoder", config.getVideo().getBuiltinDecoder());
        }
        if (config.getVideo().getSoftwareDecoding() && getExtra("softwareDecoding", null) == null) {
            putExtra("softwareDecoding", "1");
        }
    }

    public static void checkObsoleteOrMissingProperties(JSONObject data) {
        try {
            if (data.has("dxcomponents")) {
                data.put("wincomponents", data.getString("dxcomponents"));
                data.remove("dxcomponents");
            }
            if (data.has("dxwrapper")) {
                data.put("dxwrapper", DxWrapperConfig.normalizeLegacyWrapper(data.getString("dxwrapper")));
            }
            if (data.has("graphicsDriver")) {
                data.put("graphicsDriver", GraphicsConfig.normalizeLegacyDriver(data.getString("graphicsDriver")));
            }
            if (data.has("wincomponents")) {
                data.put("wincomponents", ContainerJsonCodec.formatWinComponents(
                        ContainerJsonCodec.parseWinComponents(data.getString("wincomponents"))));
            }
        }
        catch (JSONException e) {}
    }

    public static String getFallbackCPUList() {
        String cpuList = "";
        int numProcessors = Runtime.getRuntime().availableProcessors();
        for (int i = 0; i < numProcessors; i++) cpuList += (!cpuList.isEmpty() ? "," : "")+i;
        return cpuList;
    }

    public static String getFallbackCPUListWoW64() {
        return getFallbackCPUListWoW64(Runtime.getRuntime().availableProcessors());
    }

    public static String getFallbackCPUListWoW64(int numProcessors) {
        if (numProcessors <= 1) return "0";
        StringBuilder cpuList = new StringBuilder();
        int start = Math.max(1, numProcessors / 2);
        for (int i = start; i < numProcessors; i++) {
            if (cpuList.length() > 0) cpuList.append(',');
            cpuList.append(i);
        }
        return cpuList.toString();
    }

    // Space-aware environment variable check (fixes legacy comma-split bug).
    public boolean hasEnvVar(String keyValue) {
        return EnvVars.hasEnvVar(envVars, keyValue);
    }

}
