package com.winlator.cmod.session;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.winlator.cmod.components.ComponentUndo;
import com.winlator.cmod.container.Container;
import com.winlator.cmod.container.Shortcut;
import com.winlator.cmod.contents.AdrenotoolsManager;
import com.winlator.cmod.contents.ContentProfile;
import com.winlator.cmod.contents.ContentsManager;
import com.winlator.cmod.contents.OpenGLDriverManager;
import com.winlator.cmod.core.DefaultVersion;
import com.winlator.cmod.core.EnvVars;
import com.winlator.cmod.core.FileUtils;
import com.winlator.cmod.core.GPUInformation;
import com.winlator.cmod.core.KeyValueSet;
import com.winlator.cmod.core.OnExtractFileListener;
import com.winlator.cmod.core.TarCompressorUtils;
import com.winlator.cmod.core.WineInfo;
import com.winlator.cmod.core.WineUtils;
import com.winlator.cmod.core.config.DxvkConfigParser;
import com.winlator.cmod.core.config.WineD3DConfigParser;
import com.winlator.cmod.xenvironment.ImageFs;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Extracts and stages runtime graphics drivers, OpenGL libraries, DXWrapper (DXVK/VKD3D/DDraw),
 * WinComponents, and common container pattern patches into the Wine prefix / ImageFs root.
 */
public final class RuntimeAssetExtractor {
    private static final String DX_TAG = "DXWrapperExtraction";
    private static final String GFX_TAG = "GraphicsDriverExtraction";
    public static final String CNC_DDRAW_DEFAULT_CONFIG_FILE = "C:\\windows\\syswow64\\ddraw.ini";
    public static final String CNC_DDRAW_GDI_CONFIG_FILE = "C:\\windows\\syswow64\\prism-cnc-ddraw-gdi.ini";
    private static final String CNC_DDRAW_CACHE_SIGNATURE = "cnc-gdi-v1";
    private static final String DXVK_CACHE_SIGNATURE = "dxvk-frontend-v2";
    /** D3D10 front-end DLLs shipped by legacy DXVK 1.x but dropped from DXVK 2.x/3.x packages. */
    private static final String[] DXVK_LEGACY_FRONTEND_DLLS = {"d3d10.dll", "d3d10_1.dll"};
    private static final String CNC_DDRAW_GDI_CONFIG_CONTENT =
            "; Managed by Winlator Prism. Override CNC_DDRAW_CONFIG_FILE to use a custom config.\r\n" +
            "[ddraw]\r\n" +
            "renderer=gdi\r\n" +
            "maxfps=60\r\n" +
            "vsync=false\r\n";
    private static final Pattern SEMVER_LOOSE = Pattern.compile("(\\d+)\\.(\\d+)(?:\\.(\\d+))?");

    private final Context context;
    private String openGlLibraryPath;

    public RuntimeAssetExtractor(@NonNull Context context) {
        this.context = context;
    }

    public static String getSelectedOpenGLDriver(@Nullable String graphicsDriver) {
        return "freedreno".equalsIgnoreCase(graphicsDriver) ? "freedreno" : "zink";
    }

    public static String formatWrapperVulkanVersion(
            @Nullable String configuredVersion,
            @Nullable String actualVersion) {
        String base = configuredVersion == null || configuredVersion.isEmpty() ? "1.3" : configuredVersion;
        if (actualVersion == null || actualVersion.isEmpty() || "Unknown".equals(actualVersion)) {
            return base + ".0";
        }
        String[] versionParts = actualVersion.split("\\.", -1);
        return base + "." + (versionParts.length == 3 ? versionParts[2] : "0");
    }

    public void applyGeneralPatches(
            @NonNull ImageFs imageFs,
            @NonNull WineInfo wineInfo,
            @NonNull Container container) {
        File rootDir = imageFs.getRootDir();
        TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, context, "container_pattern_common.tzst", rootDir);
        WineUtils.applySystemTweaks(context, wineInfo);
        container.putExtra("graphicsDriver", null);
        container.putExtra("desktopTheme", null);
    }

    public void applyOpenGLDriverEnvVars(@Nullable String graphicsDriver, @NonNull EnvVars envVars) {
        boolean freedreno = "freedreno".equals(getSelectedOpenGLDriver(graphicsDriver));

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

    private static boolean isDxvkSarekVersion(String version) {
        return version != null && version.toLowerCase(Locale.ROOT).contains("sarek");
    }

    public void extractGraphicsDriverFiles(
            @NonNull ImageFs imageFs,
            @NonNull SharedPreferences preferences,
            @NonNull Container container,
            @Nullable Shortcut shortcut,
            @Nullable String graphicsDriver,
            @Nullable HashMap<String, String> graphicsDriverConfig,
            @Nullable String dxwrapper,
            @Nullable KeyValueSet dxwrapperConfig,
            @Nullable String selectedSurfaceFormat,
            @Nullable String vkbasaltConfig,
            boolean firstTimeBoot,
            @NonNull EnvVars envVars) {
        String adrenoToolsDriverId = getGraphicsDriverOption(graphicsDriverConfig, "version", "");
        Log.d(GFX_TAG, "Adrenotools DriverID: " + adrenoToolsDriverId);

        File rootDir = imageFs.getRootDir();

        if (dxwrapper != null && dxwrapper.contains("dxvk")) {
            File cacheBaseDir = new File(imageFs.cache_path);
            String stateCachePath = DxvkConfigParser.prepareDxvkStateCachePath(cacheBaseDir);
            if (stateCachePath.isEmpty()) stateCachePath = cacheBaseDir.getAbsolutePath();
            DxvkConfigParser.setEnvVars(stateCachePath, dxwrapperConfig, envVars);
            String version = dxwrapperConfig != null ? dxwrapperConfig.get("version") : "";
            if (isDxvkSarekVersion(version)) {
                Log.d(GFX_TAG, "Disabling Wrapper PATCH_OPCONSTCOMP SPIR-V pass");
                envVars.put("WRAPPER_NO_PATCH_OPCONSTCOMP", "1");
            }
        } else {
            WineD3DConfigParser.setEnvVars(FileUtils.readString(context, "gpu_cards.json"), dxwrapperConfig, envVars);
        }

        // DRI3 is mandatory on native X++; keep hardware WSI path always active.
        envVars.put("VK_ICD_FILENAMES", imageFs.getShareDir() + "/vulkan/icd.d/wrapper_icd.aarch64.json");

        // Refresh existing containers that may have received the CI-repacked
        // Gamescope wrapper instead of the repository's common wrapper asset.
        File graphicsRuntimeMarker = new File(rootDir,
                "usr/lib/.winlator-graphics-runtime-1d15b822-25b50a11-v7-bti-09585d59");
        if (firstTimeBoot || !graphicsRuntimeMarker.isFile()) {
            Log.d("XServerDisplayActivity", "Installing paired Pipetto wrapper and common graphics runtime");
            TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, context, "graphics_driver/wrapper.tzst", rootDir);
            TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, context, "graphics_driver/extra_libs.tzst", rootDir);
            FileUtils.writeString(graphicsRuntimeMarker,
                    "wrapper=1d15b822;extra_libs=25b50a11;opengl=split-v1;bti=lazy-v1;displayx=09585d59a463d2cea86837a95551fd02ee3c6e3ed3c64d9f7cae1d7bee57c75a");
        }

        extractOpenGLDriver(imageFs, container, shortcut, graphicsDriver, envVars);

        AdrenotoolsManager drivers = new AdrenotoolsManager(context);
        String actualVersion = "";
        if (!drivers.ensureDriverLibrary(adrenoToolsDriverId).isEmpty()) {
            actualVersion = GPUInformation.getVulkanVersion(adrenoToolsDriverId, context);
            if (!actualVersion.isEmpty() && !"Unknown".equals(actualVersion)) {
                drivers.setDriverById(envVars, imageFs, adrenoToolsDriverId);
            }
        }
        if (actualVersion.isEmpty() || "Unknown".equals(actualVersion)) {
            if (!"System".equalsIgnoreCase(adrenoToolsDriverId)) {
                Log.w(GFX_TAG, "Using system Vulkan because driver is unavailable: " + adrenoToolsDriverId);
            }
            actualVersion = GPUInformation.getVulkanVersion("System", context);
        }
        String vulkanVersion = getGraphicsDriverOption(graphicsDriverConfig, "vulkanVersion", "1.3");
        envVars.put("WRAPPER_VK_VERSION", formatWrapperVulkanVersion(vulkanVersion, actualVersion));

        String blacklistedExtensions = getGraphicsDriverOption(graphicsDriverConfig, "blacklistedExtensions", "");
        envVars.put("WRAPPER_EXTENSION_BLACKLIST", blacklistedExtensions);

        String gpuName = getGraphicsDriverOption(graphicsDriverConfig, "gpuName", "Device");
        String dxvkVersion = dxwrapperConfig != null ? dxwrapperConfig.get("version") : "";
        if (!gpuName.isEmpty() && !"Device".equals(gpuName) && !isDxvkSarekVersion(dxvkVersion)) {
            String gpuCardsJson = FileUtils.readString(context, "gpu_cards.json");
            envVars.put("WRAPPER_DEVICE_NAME", gpuName);
            envVars.put("WRAPPER_DEVICE_ID", WineD3DConfigParser.getDeviceIdFromGPUName(gpuCardsJson, gpuName));
            envVars.put("WRAPPER_VENDOR_ID", WineD3DConfigParser.getVendorIdFromGPUName(gpuCardsJson, gpuName));
        }

        String maxDeviceMemory = getGraphicsDriverOption(graphicsDriverConfig, "maxDeviceMemory", "0").trim();
        if (!maxDeviceMemory.isEmpty()) {
            try {
                int maxMem = Integer.parseInt(maxDeviceMemory);
                if (maxMem > 0) envVars.put("WRAPPER_VMEM_MAX_SIZE", String.valueOf(maxMem));
            } catch (NumberFormatException ignored) {}
        }

        String presentMode = getGraphicsDriverOption(graphicsDriverConfig, "presentMode", "mailbox");
        if (presentMode.isEmpty()) presentMode = "mailbox";
        if (presentMode.contains("immediate")) {
            envVars.put("WRAPPER_MAX_IMAGE_COUNT", "1");
        }
        envVars.put("MESA_VK_WSI_PRESENT_MODE", presentMode);

        String resourceType = getGraphicsDriverOption(graphicsDriverConfig, "resourceType", "auto");
        if (resourceType.isEmpty()) resourceType = "auto";
        envVars.put("WRAPPER_RESOURCE_TYPE", resourceType);

        String syncFrame = getGraphicsDriverOption(graphicsDriverConfig, "syncFrame", "0");
        if ("1".equals(syncFrame)) envVars.mergeTokens("MESA_VK_WSI_DEBUG", "forcesync", ",");

        String disablePresentWait = getGraphicsDriverOption(graphicsDriverConfig, "disablePresentWait", "0");
        if (disablePresentWait.isEmpty()) disablePresentWait = "0";
        envVars.put("WRAPPER_DISABLE_PRESENT_WAIT", disablePresentWait);

        String bcnEmulation = getGraphicsDriverOption(graphicsDriverConfig, "bcnEmulation", "auto");
        if (bcnEmulation.isEmpty()) bcnEmulation = "auto";
        String bcnEmulationType = getGraphicsDriverOption(graphicsDriverConfig, "bcnEmulationType", "compute");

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

        String bcnEmulationCache = getGraphicsDriverOption(graphicsDriverConfig, "bcnEmulationCache", "0");
        if (bcnEmulationCache.isEmpty()) bcnEmulationCache = "0";
        envVars.put("WRAPPER_USE_BCN_CACHE", bcnEmulationCache);

        if ("rgba8".equals(selectedSurfaceFormat)) {
            envVars.put("WRAPPER_SURFACE_FORMAT", "rgba8");
        }

        if (vkbasaltConfig != null && !vkbasaltConfig.isEmpty()) {
            envVars.put("ENABLE_VKBASALT", "1");
            envVars.put("VKBASALT_CONFIG", vkbasaltConfig);
        }
    }

    private void extractOpenGLDriver(
            @NonNull ImageFs imageFs,
            @NonNull Container container,
            @Nullable Shortcut shortcut,
            @Nullable String graphicsDriver,
            @NonNull EnvVars envVars) {
        String selectedDriver = getSelectedOpenGLDriver(graphicsDriver);
        String version = shortcut != null
                ? shortcut.getExtra("freedrenoVersion", container.getExtra("freedrenoVersion", "Bundled"))
                : container.getExtra("freedrenoVersion", "Bundled");
        try {
            File directory = new OpenGLDriverManager(context).resolve(selectedDriver, version);
            openGlLibraryPath = directory.getAbsolutePath() + ":" + imageFs.getLibDir() + ":/system/lib64";
            envVars.put("LD_LIBRARY_PATH", openGlLibraryPath);
        } catch (Exception error) {
            throw new IllegalStateException("Cannot load selected OpenGL driver: " + error.getMessage(), error);
        }
    }

    private static String getGraphicsDriverOption(
            @Nullable HashMap<String, String> graphicsDriverConfig,
            @NonNull String key,
            @NonNull String defaultValue) {
        if (graphicsDriverConfig == null) return defaultValue;
        String value = graphicsDriverConfig.get(key);
        return value != null ? value : defaultValue;
    }

    public void extractDXWrapperFiles(
            @NonNull ImageFs imageFs,
            @NonNull ContentsManager contentsManager,
            @NonNull WineInfo wineInfo,
            @Nullable OnExtractFileListener onExtractFileListener,
            @NonNull EnvVars envVars,
            @Nullable String dxwrapper) {
        final String[] dlls = {"d3d10.dll", "d3d10_1.dll", "d3d10core.dll", "d3d11.dll", "d3d12.dll",
                "d3d12core.dll", "d3d8.dll", "d3d9.dll", "dxgi.dll", "ddraw.dll", "d3dimm.dll"};

        File rootDir = imageFs.getRootDir();
        File windowsDir = new File(rootDir, ImageFs.WINEPREFIX + "/drive_c/windows");

        if (dxwrapper == null || dxwrapper.isEmpty()) return;
        if (dxwrapper.contains("dxvk")) {
            Log.d(DX_TAG, "Extracting DXVK wrapper files, version: " + dxwrapper);

            String[] parts = dxwrapper.split(";", -1);
            String dxvkWrapper = parts.length > 0 && !parts[0].isEmpty() && !"dxvk-".equals(parts[0])
                    ? parts[0] : "dxvk-" + DefaultVersion.DXVK;
            String vkd3dWrapper = parts.length > 1 && !parts[1].isEmpty() && !"vkd3d-".equals(parts[1])
                    ? parts[1] : "vkd3d-" + DefaultVersion.VKD3D;
            String ddrawrapper = parts.length > 2 && !parts[2].isEmpty()
                    ? parts[2] : Container.DEFAULT_DDRAWRAPPER;

            // Legacy DXVK 1.x packages ship d3d10.dll/d3d10_1.dll whose 32-bit import expects the
            // decorated D3D10CoreCreateDevice@20 export. Modern DXVK only ships d3d10core.dll with the
            // undecorated export, so leaving those stale front-end DLLs in the prefix crashes DX10.1
            // games after downgrading to 1.x and switching back. Restore pristine Wine files first;
            // DXVK 1.x archives still overwrite them with their matching versions below.
            Log.d(DX_TAG, "Restoring original D3D10 front-end DLLs before applying DXVK");
            restoreOriginalDllFiles(imageFs, wineInfo, DXVK_LEGACY_FRONTEND_DLLS);

            ContentProfile dxvkProfile = contentsManager.getProfileByEntryName(dxvkWrapper);
            if (dxvkProfile != null) {
                Log.d(DX_TAG, "Applying user-defined DXVK content profile: " + dxvkWrapper);
                contentsManager.applyContent(dxvkProfile);
            } else {
                Log.d(DX_TAG, "Extracting fallback DXVK .tzst archive: " + dxvkWrapper);
                TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, context,
                        "dxwrapper/" + dxvkWrapper + ".tzst", windowsDir, onExtractFileListener);

                if (compareVersion(dxvkWrapper, "2.4") < 0) {
                    Log.d(DX_TAG, "Extracting d8vk as part of DXVK version " + dxvkWrapper);
                    TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, context,
                            "dxwrapper/d8vk-" + DefaultVersion.D8VK + ".tzst", windowsDir, onExtractFileListener);
                }
            }

            if (vkd3dWrapper.contains("None")) {
                Log.d(DX_TAG, "No VKD3D has been selected, restoring original d3d12");
                restoreOriginalDllFiles(imageFs, wineInfo, "d3d12.dll", "d3d12core.dll");
            } else {
                ContentProfile vkd3dProfile = contentsManager.getProfileByEntryName(vkd3dWrapper);
                if (vkd3dProfile != null) {
                    Log.d(DX_TAG, "Applying user-defined VKD3D content profile: " + vkd3dWrapper);
                    contentsManager.applyContent(vkd3dProfile);
                } else {
                    Log.d(DX_TAG, "Extracting fallback VKD3D .tzst archive: " + vkd3dWrapper);
                    TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, context,
                            "dxwrapper/" + vkd3dWrapper + ".tzst", windowsDir, onExtractFileListener);
                }
            }

            if ("none".equalsIgnoreCase(ddrawrapper) || "wined3d".equalsIgnoreCase(ddrawrapper)) {
                Log.d(DX_TAG, "No DDRaw wrapper has been selected, restoring original ddraw files");
                restoreOriginalDllFiles(imageFs, wineInfo, "ddraw.dll", "d3dimm.dll");
            } else {
                extractDDrawWrapperArchive(ddrawrapper, windowsDir, envVars, onExtractFileListener);
            }

            Log.d(DX_TAG, "Finished extraction of DXVK wrapper files, version: " + dxwrapper);
        } else if (dxwrapper.contains("wined3d")) {
            Log.d(DX_TAG, "Restoring original DLL files for wined3d.");
            restoreOriginalDllFiles(imageFs, wineInfo, dlls);

            String[] parts = dxwrapper.split(";", -1);
            String ddrawrapper = parts.length > 1 && !parts[1].isEmpty()
                    ? parts[1] : Container.DEFAULT_DDRAWRAPPER;
            if (!"none".equalsIgnoreCase(ddrawrapper) && !"wined3d".equalsIgnoreCase(ddrawrapper)) {
                extractDDrawWrapperArchive(ddrawrapper, windowsDir, envVars, onExtractFileListener);
            }
        }
    }

    private void extractDDrawWrapperArchive(
            @Nullable String ddrawrapper,
            @NonNull File windowsDir,
            @NonNull EnvVars envVars,
            @Nullable OnExtractFileListener onExtractFileListener) {
        if (ddrawrapper == null || ddrawrapper.isEmpty()) return;
        if (shouldExportCncDdrawConfig(ddrawrapper)) {
            envVars.put("CNC_DDRAW_CONFIG_FILE", CNC_DDRAW_DEFAULT_CONFIG_FILE);
        }
        Log.d(DX_TAG, "Extracting ddrawrapper " + ddrawrapper);
        TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, context,
                "ddrawrapper/" + ddrawrapper + ".tzst", windowsDir, onExtractFileListener);
        if (shouldExportCncDdrawConfig(ddrawrapper)) {
            writeCncDdrawGdiConfig(windowsDir);
        }
    }

    /**
     * Writes a Prism-managed CNC-DDraw config that uses the GDI renderer.
     * On ARM64/Wine the automatic Direct3D9/OpenGL paths can fail to present frames for TVP2/DirectDraw
     * titles while GDI is reliable; capping maxfps also avoids Wine's unimplemented D3DKMT vblank probe.
     */
    public static void writeCncDdrawGdiConfig(@NonNull File windowsDir) {
        File configDir = new File(windowsDir, "syswow64");
        if (!configDir.exists() && !configDir.mkdirs()) {
            Log.w(DX_TAG, "Unable to create CNC-DDraw config directory: " + configDir);
            return;
        }
        File configFile = new File(configDir, "prism-cnc-ddraw-gdi.ini");
        try (java.io.FileOutputStream out = new java.io.FileOutputStream(configFile)) {
            out.write(CNC_DDRAW_GDI_CONFIG_CONTENT.getBytes(java.nio.charset.StandardCharsets.US_ASCII));
        } catch (Exception e) {
            Log.w(DX_TAG, "Unable to write CNC-DDraw GDI config", e);
        }
    }

    public static String resolveEffectiveDxWrapperCacheKey(
            @Nullable String baseDxWrapper,
            @Nullable KeyValueSet dxwrapperConfig) {
        if (baseDxWrapper == null || baseDxWrapper.isEmpty()) return "";
        String ddrawrapper = dxwrapperConfig != null ? dxwrapperConfig.get("ddrawrapper") : "";
        if (ddrawrapper == null || ddrawrapper.isEmpty()) ddrawrapper = Container.DEFAULT_DDRAWRAPPER;
        String ddrawCache = shouldExportCncDdrawConfig(ddrawrapper)
                ? ddrawrapper + ";" + CNC_DDRAW_CACHE_SIGNATURE
                : ddrawrapper;
        if (baseDxWrapper.contains("dxvk")) {
            String dxvkVer = dxwrapperConfig != null ? dxwrapperConfig.get("version") : "";
            if (dxvkVer == null || dxvkVer.isEmpty()) dxvkVer = DefaultVersion.DXVK;
            String vkd3dVer = dxwrapperConfig != null ? dxwrapperConfig.get("vkd3dVersion") : "";
            if (vkd3dVer == null || vkd3dVer.isEmpty()) vkd3dVer = DefaultVersion.VKD3D;
            return "dxvk-" + dxvkVer + ";vkd3d-" + vkd3dVer + ";" + ddrawCache + ";" + DXVK_CACHE_SIGNATURE;
        }
        if (baseDxWrapper.contains("wined3d")) {
            return "wined3d;" + ddrawCache;
        }
        return baseDxWrapper;
    }

    public static boolean shouldExportCncDdrawConfig(@Nullable String ddrawrapper) {
        return ddrawrapper != null && "cnc-ddraw".equalsIgnoreCase(ddrawrapper.trim());
    }

    public static void applyImmediatePresentImageCount(
            @Nullable EnvVars envVars,
            @Nullable java.util.Map<String, String> graphicsDriverConfig) {
        if (envVars == null || graphicsDriverConfig == null) return;
        applyImmediatePresentImageCountForMode(envVars, graphicsDriverConfig.get("presentMode"));
    }

    public static void applyImmediatePresentImageCount(
            @Nullable EnvVars envVars,
            @Nullable KeyValueSet graphicsDriverConfig) {
        if (envVars == null || graphicsDriverConfig == null) return;
        applyImmediatePresentImageCountForMode(envVars, graphicsDriverConfig.get("presentMode"));
    }

    private static void applyImmediatePresentImageCountForMode(
            @Nullable EnvVars envVars,
            @Nullable String presentMode) {
        if (envVars == null || presentMode == null) return;
        if (!presentMode.toLowerCase(Locale.ROOT).contains("immediate")) return;
        String existing = envVars.get("WRAPPER_MAX_IMAGE_COUNT").trim();
        if (existing.isEmpty() || "0".equals(existing)) {
            envVars.put("WRAPPER_MAX_IMAGE_COUNT", "1");
        }
    }

    public void extractWinComponentFiles(
            @NonNull ImageFs imageFs,
            @NonNull WineInfo wineInfo,
            @NonNull Container container,
            @Nullable Shortcut shortcut,
            boolean firstTimeBoot,
            @Nullable OnExtractFileListener onExtractFileListener) {
        Log.d("XServerDisplayActivity", "Extracting WinComponents");
        File rootDir = imageFs.getRootDir();
        File windowsDir = new File(rootDir, ImageFs.WINEPREFIX + "/drive_c/windows");
        File systemRegFile = new File(rootDir, ImageFs.WINEPREFIX + "/system.reg");

        try {
            JSONObject wincomponentsJSONObject = new JSONObject(
                    FileUtils.readString(context, "wincomponents/wincomponents.json"));
            ArrayList<String> dlls = new ArrayList<>();
            String wincomponents = shortcut != null
                    ? shortcut.getExtra("wincomponents", container.getWinComponents())
                    : container.getWinComponents();

            Iterator<String[]> oldWinComponentsIter = new KeyValueSet(
                    container.getExtra("wincomponents", Container.FALLBACK_WINCOMPONENTS)).iterator();

            for (String[] wincomponent : new KeyValueSet(wincomponents)) {
                if (wincomponent[1].equals(oldWinComponentsIter.next()[1]) && !firstTimeBoot) {
                    continue;
                }
                String identifier = wincomponent[0];
                boolean useNative = wincomponent[1].equals("1");

                if (firstTimeBoot && ComponentUndo.keepsLegacyComponent(
                        container.getRootDir(), wincomponentsJSONObject.getJSONArray(identifier))) continue;

                if (useNative) {
                    TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, context,
                            "wincomponents/" + identifier + ".tzst", windowsDir, onExtractFileListener);
                } else {
                    JSONArray dlnames = wincomponentsJSONObject.getJSONArray(identifier);
                    for (int i = 0; i < dlnames.length(); i++) {
                        String dlname = dlnames.getString(i);
                        dlls.add(!dlname.endsWith(".exe") ? dlname + ".dll" : dlname);
                    }
                }
                Log.d("XServerDisplayActivity", "Setting wincomponent " + identifier + " to " + useNative);
                WineUtils.overrideWinComponentDlls(context, container, identifier, useNative);
                WineUtils.setWinComponentRegistryKeys(systemRegFile, identifier, useNative, context);
            }

            if (!dlls.isEmpty()) {
                restoreOriginalDllFiles(imageFs, wineInfo, dlls.toArray(new String[0]));
            }
        } catch (JSONException ignored) {}
    }

    private void restoreOriginalDllFiles(
            @NonNull ImageFs imageFs,
            @NonNull WineInfo wineInfo,
            final String... dlls) {
        File rootDir = imageFs.getRootDir();
        File windowsDir = new File(rootDir, ImageFs.WINEPREFIX + "/drive_c/windows");
        File system32dlls = wineInfo.isArm64EC()
                ? new File(imageFs.getWinePath() + "/lib/wine/aarch64-windows")
                : new File(imageFs.getWinePath() + "/lib/wine/x86_64-windows");
        File syswow64dlls = new File(imageFs.getWinePath() + "/lib/wine/i386-windows");

        for (String dll : dlls) {
            FileUtils.copy(new File(system32dlls, dll), new File(windowsDir, "system32/" + dll));
            FileUtils.copy(new File(syswow64dlls, dll), new File(windowsDir, "syswow64/" + dll));
        }
    }

    private static int compareVersion(String varA, String varB) {
        int[] a = parseSemverLoose(varA);
        int[] b = parseSemverLoose(varB);
        if (a[0] != b[0]) return a[0] - b[0];
        if (a[1] != b[1]) return a[1] - b[1];
        return a[2] - b[2];
    }

    private static int[] parseSemverLoose(@Nullable String s) {
        if (s == null) return new int[]{0, 0, 0};
        Matcher m = SEMVER_LOOSE.matcher(s);
        String g1 = null, g2 = null, g3 = null;
        while (m.find()) {
            g1 = m.group(1);
            g2 = m.group(2);
            g3 = m.group(3);
        }
        if (g1 == null || g2 == null) return new int[]{0, 0, 0};
        return new int[]{
                SessionLifecycleAndCrashHandler.safeParseInt(g1),
                SessionLifecycleAndCrashHandler.safeParseInt(g2),
                SessionLifecycleAndCrashHandler.safeParseInt(g3)
        };
    }
}
