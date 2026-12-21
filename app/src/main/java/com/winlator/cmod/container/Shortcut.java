package com.winlator.cmod.container;

import com.winlator.cmod.core.VideoDecoderSettings;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Environment;
import android.util.Log;

import com.winlator.cmod.core.EnvVars;
import com.winlator.cmod.core.FileUtils;
import com.winlator.cmod.core.model.ContainerConfig;
import com.winlator.cmod.core.model.ContainerJsonCodec;
import com.winlator.cmod.core.model.EffectiveLaunchConfigResolver;
import com.winlator.cmod.core.model.ShortcutDesktopCodec;
import com.winlator.cmod.core.model.ShortcutOverrideSpec;

import java.io.IOException;
import java.nio.file.Files;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public class Shortcut {
    public final Container container;
    public final String name;
    public final String path;
    public Bitmap icon;
    public final File file;
    public File iconFile;
    public final String wmClass;
    private final JSONObject extraData = new JSONObject();
    private final List<String> desktopEntryLines = new ArrayList<>();
    private String cachedIconName = "";
    private String cachedContainerIdLine;
    private Bitmap coverArt;
    private String customCoverArtPath;

    private static final String COVER_ART_DIR = "app_data/cover_arts/";

    public Shortcut(Container container, File file) {
        this.container = container;
        this.file = file;

        String rawContent = FileUtils.readString(file);
        ShortcutOverrideSpec spec = ShortcutDesktopCodec.decode(rawContent != null ? rawContent : "", file.getPath());

        desktopEntryLines.addAll(spec.getDesktopEntryLines());
        cachedIconName = spec.getIconName();
        cachedContainerIdLine = spec.getContainerIdLine();

        for (Map.Entry<String, String> entry : spec.getOverrides().entrySet()) {
            try {
                extraData.put(entry.getKey(), entry.getValue());
            } catch (JSONException ignored) {}
        }
        if (extraData.has("wincomponents")) {
            String rawComp = getExtra("wincomponents", "");
            putExtra("wincomponents", ContainerJsonCodec.formatWinComponents(
                    ContainerJsonCodec.parseWinComponents(rawComp)));
        }

        Bitmap icon = null;
        File iconFile = null;
        File[] iconDirs = {container.getIconsDir(64), container.getIconsDir(48), container.getIconsDir(32), container.getIconsDir(16)};
        if (!cachedIconName.isEmpty()) {
            for (File iconDir : iconDirs) {
                File potentialIcon = new File(iconDir, cachedIconName + ".png");
                if (!potentialIcon.exists()) potentialIcon = new File(iconDir, cachedIconName + ".ico");
                if (potentialIcon.isFile()) {
                    icon = BitmapFactory.decodeFile(potentialIcon.getPath());
                    iconFile = potentialIcon;
                    break;
                }
            }
        }

        try {
            File externalStorage = Environment.getExternalStorageDirectory();
            File customIconsDir = new File(externalStorage, "Winlator/icons");
            String baseName = FileUtils.getBasename(file.getPath());
            File userIcon = new File(customIconsDir, baseName + ".user.png");
            File customIcon = userIcon.isFile() ? userIcon : new File(customIconsDir, baseName + ".png");

            if (customIcon.isFile()) {
                Bitmap customBitmap = BitmapFactory.decodeFile(customIcon.getAbsolutePath());
                if (customBitmap != null) {
                    icon = customBitmap;
                    iconFile = customIcon;
                }
            }
        } catch (Exception e) {}

        this.name = spec.getName();
        this.icon = icon;
        this.iconFile = iconFile;
        this.path = spec.getTargetPath();
        this.wmClass = spec.getWmClass();

        this.customCoverArtPath = getExtra("customCoverArtPath");
        loadCoverArt();

        boolean hasExec = false;
        for (String line : desktopEntryLines) {
            if (line.trim().startsWith("Exec=")) {
                hasExec = true;
                break;
            }
        }
        // Snapshot only real internal game shortcuts, not external exports.
        if (hasExec && container.getDesktopDir().equals(file.getParentFile())) {
            try { preserveGameSettings(); }
            catch (RuntimeException e) { Log.w("Shortcut", "Unable to preserve game settings", e); }
        }
    }

    public synchronized ShortcutOverrideSpec toOverrideSpec() {
        Map<String, String> overrides = new LinkedHashMap<>();
        for (Iterator<String> it = extraData.keys(); it.hasNext(); ) {
            String key = it.next();
            try {
                overrides.put(key, extraData.getString(key));
            } catch (JSONException ignored) {}
        }
        return new ShortcutOverrideSpec(
                file.getPath(),
                name != null ? name : "",
                path != null ? path : "",
                cachedIconName != null ? cachedIconName : "",
                wmClass != null ? wmClass : "",
                "1".equals(overrides.get(SETTINGS_SNAPSHOT)),
                overrides,
                new ArrayList<>(desktopEntryLines),
                cachedContainerIdLine
        );
    }

    public synchronized ContainerConfig resolveEffectiveConfig() {
        return EffectiveLaunchConfigResolver.resolve(container.toConfig(), toOverrideSpec());
    }

    private static final String SETTINGS_SNAPSHOT = "gameSettingsSnapshot";

    private static String flag(boolean value) { return value ? "1" : "0"; }

    private synchronized void keepSetting(String key, String value) {
        if (!extraData.has(key) && value != null) putExtra(key, value);
    }

    // Migrate existing games before changing their container's defaults.
    public static boolean migrateRetiredBundledFexCore(Shortcut shortcut, Context context) {
        if (shortcut == null) return false;
        String version = shortcut.getExtra("fexcoreVersion", null);
        if (!com.winlator.cmod.core.DefaultVersion.isRetiredBundledFexCoreVersion(version)) return false;
        if (context != null && com.winlator.cmod.contents.ContentsManager.hasInstalledContentVersion(
                context,
                com.winlator.cmod.contents.ContentProfile.ContentType.CONTENT_TYPE_FEXCORE,
                version)) {
            return false;
        }
        shortcut.putExtra("fexcoreVersion", com.winlator.cmod.core.DefaultVersion.FEXCORE);
        shortcut.saveData();
        return true;
    }

    public static void preserveContainerGameSettings(Container container) {
        File[] files = container.getDesktopDir().listFiles(f ->
                f.isFile() && f.getName().endsWith(".desktop"));
        if (files == null) return;
        for (File file : files) {
            try {
                boolean migrated = false;
                for (String line : FileUtils.readLines(file)) {
                    if ((SETTINGS_SNAPSHOT + "=1").equals(line.trim())) {
                        migrated = true;
                        break;
                    }
                }
                if (!migrated) new Shortcut(container, file).preserveGameSettings();
            } catch (RuntimeException e) {
                Log.w("Shortcut", "Unable to preserve game settings", e);
            }
        }
    }

    public String getEffectiveEnvVars() {
        return new EnvVars(resolveEffectiveConfig().getEnv()).toEscapedString();
    }

    public synchronized void preserveGameSettings() {
        if ("1".equals(getExtra(SETTINGS_SNAPSHOT)) || !file.isFile()
                || !file.getName().endsWith(".desktop") || path.isEmpty()) return;
        String environment = getEffectiveEnvVars();
        int effectiveFps = com.winlator.cmod.core.PrismFrameRatePolicy.resolveEffectiveFpsLimit(container, this);
        String snapshotDxWrapperConfig = com.winlator.cmod.core.PrismFrameRatePolicy.withDxWrapperFramerate(
                container.getDXWrapperConfig(), effectiveFps);
        // Evaluate all effective values before writing any aliases.
        String[][] values = {
            {"screenSize", container.getScreenSize()},
            {"graphicsDriver", container.getGraphicsDriver()},
            {"graphicsDriverConfig", container.getGraphicsDriverConfig()},
            {"dxwrapper", container.getDXWrapper()},
            {"dxwrapperConfig", snapshotDxWrapperConfig},
            {"emulator", container.getEmulator()},
            {"fexcoreVersion", container.getFEXCoreVersion()},
            {"fexcorePreset", container.getFEXCorePreset()},
            {"box64Version", container.getBox64Version()},
            {"box64Preset", container.getBox64Preset()},
            {"audioDriver", getAudioDriver()},
            {"builtinDecoder", getBuiltinDecoder()},
            {"softwareDecoding", flag(getSoftwareDecoding())},
            {"wincomponents", container.getWinComponents()},
            {"lc_all", container.getLC_ALL()},
            {"midiSoundFont", container.getMIDISoundFont()},
            {"cpuList", container.getCPUList(true)},
            {"syncCpuTopology", flag(container.isSyncCpuTopology())},
            {"inputType", String.valueOf(container.getInputType())},
            {"exclusiveXInput", flag(container.isExclusiveXInput())},
            {"startupSelection", String.valueOf(container.getStartupSelection())},
            {"fullscreenStretched", flag(container.isFullscreenStretched())},
            {"softStretch", container.getExtra("softStretch", "0")},
            {"simTouchScreen", container.getExtra("simTouchScreen", "0")},
            {"hudMode", container.getExtra("hudMode").isEmpty()
                    ? (container.isShowFPS() ? "2" : "0") : container.getExtra("hudMode")},
            {"displayServer", container.getExtra("displayServer", "native")},
            {"freedrenoVersion", container.getExtra("freedrenoVersion", "Bundled")},
            {"rendererNative", flag(getRendererNative())},
            {"useDisplayX", flag(getUseDisplayX())},
            {"surfaceFormat", getSurfaceFormat()},
            {"trueDisplayX", flag(getTrueDisplayX())},
            {"displayXPerformanceMode", flag(getDisplayXPerformanceMode())},
            {"displayXPresentAtRefreshRate", flag(getDisplayXPresentAtRefreshRate())},
            {"displayXPresentMode", getDisplayXPresentMode()},
            {"displayXDynamicRange", getDisplayXDynamicRange()},
            {"displayXPrecisePresentation", flag(getDisplayXPrecisePresentation())},
            {"rendererPresentMode", getRendererPresentMode()},
            {"rendererDriverId", getRendererDriverId()},
            {"rendererFilterMode", String.valueOf(getRendererFilterMode())},
            {"rendererSwapRB", flag(getRendererSwapRB())},
            {"graphicsSharpness", container.getExtra("graphicsSharpness", "50")},
            {"graphicsPostFXMode", container.getExtra("graphicsPostFXMode", "0")},
            {"graphicsColorMode", container.getExtra("graphicsColorMode", "0")},
            {"frameGenEngine", container.getExtra("frameGenEngine", "wfg")},
            {"frameGen", container.getExtra("frameGen", "0")},
            {"frameGenMultiplier", container.getExtra("frameGenMultiplier", "2")},
            {"frameGenTargetRate", container.getExtra("frameGenTargetRate", "-1")},
            {"frameGenFlowScale", container.getExtra("frameGenFlowScale", "70")},
            {"alsaAudioApi", container.getExtra("alsaAudioApi", "auto")},
            {"alsaBufferSize", container.getExtra("alsaBufferSize", "auto")},
            {"pulseLatencyMs", container.getExtra("pulseLatencyMs", "auto")}
        };
        // Do not mix a game-specific limiter with the container's FPS preset.
        if (!extraData.has(com.winlator.cmod.core.PrismFrameRatePolicy.EXTRA_LIMIT)
                && !extraData.has(com.winlator.cmod.core.PrismFrameRatePolicy.EXTRA_LEGACY_ENABLED)
                && !extraData.has(com.winlator.cmod.core.PrismFrameRatePolicy.EXTRA_LEGACY_PRESET)) {
            keepSetting(com.winlator.cmod.core.PrismFrameRatePolicy.EXTRA_LIMIT, String.valueOf(effectiveFps));
        }
        for (String[] value : values) keepSetting(value[0], value[1]);
        // Missing SSBS intentionally means Container Default in this editor.
        putExtra("envVars", environment);
        putExtra("autoMesaGlVersionOverride", "0");
        putExtra(SETTINGS_SNAPSHOT, "1");
        saveData();
    }

    private void loadCoverArt() {
        if (customCoverArtPath != null && !customCoverArtPath.isEmpty()) {
            File customCoverArtFile = new File(customCoverArtPath);
            if (customCoverArtFile.isFile()) {
                this.coverArt = BitmapFactory.decodeFile(customCoverArtFile.getPath());
                return;
            }
        }
        File defaultCoverArtFile = new File(COVER_ART_DIR, this.name + ".png");
        if (defaultCoverArtFile.isFile()) {
            this.coverArt = BitmapFactory.decodeFile(defaultCoverArtFile.getPath());
        }
    }

    public Bitmap getCoverArt() { return coverArt; }
    public void setCoverArt(Bitmap coverArt) { this.coverArt = coverArt; }
    public String getCustomCoverArtPath() { return customCoverArtPath; }

    public void setCustomCoverArtPath(String customCoverArtPath) {
        this.customCoverArtPath = customCoverArtPath;
        putExtra("customCoverArtPath", customCoverArtPath);
        saveData();
    }

    public String getBuiltinDecoder() {
        return resolveEffectiveConfig().getVideo().getBuiltinDecoder();
    }

    public void setBuiltinDecoder(String value) {
        putExtra("builtinDecoder", VideoDecoderSettings.normalizeDecoder(value));
    }

    public boolean getSoftwareDecoding() {
        return resolveEffectiveConfig().getVideo().getSoftwareDecoding();
    }

    public void setSoftwareDecoding(boolean value) { putExtra("softwareDecoding", value ? "1" : "0"); }

    public String getAudioDriver() {
        return resolveEffectiveConfig().getAudio().getDriver();
    }

    public synchronized String getExtra(String name) { return getExtra(name, ""); }

    public synchronized String getExtra(String name, String fallback) {
        try { return extraData.has(name) ? extraData.getString(name) : fallback; }
        catch (JSONException e) { return fallback; }
    }

    public synchronized void putExtra(String name, String value) {
        try {
            if (value != null) {
                extraData.put(name, value);
            }
            else extraData.remove(name);
        }
        catch (JSONException e) {}
    }

    public synchronized void saveData() {
        if (!file.getName().endsWith(".desktop")) return;

        String rawOnDisk = FileUtils.readString(file);
        ShortcutOverrideSpec onDisk = ShortcutDesktopCodec.decode(rawOnDisk != null ? rawOnDisk : "", file.getPath());
        List<String> headerLines = new ArrayList<>(onDisk.getDesktopEntryLines());
        String containerIdLine = onDisk.getContainerIdLine();
        boolean hasExecOrName = false;
        for (String line : headerLines) {
            String trimmed = line.trim();
            if (trimmed.startsWith("Exec=") || trimmed.startsWith("Name=")) {
                hasExecOrName = true;
                break;
            }
        }

        if (!hasExecOrName) {
            if (!desktopEntryLines.isEmpty()) {
                Log.w("Shortcut", "Detected empty/corrupted [Desktop Entry] on disk, restoring cached entry for " + file.getName());
                headerLines.clear();
                headerLines.addAll(desktopEntryLines);
                if (containerIdLine == null) containerIdLine = cachedContainerIdLine;
            } else if (path != null && !path.isEmpty()) {
                Log.w("Shortcut", "Refusing to overwrite shortcut without Exec=/Name=: " + file.getName());
                return;
            }
        } else {
            desktopEntryLines.clear();
            desktopEntryLines.addAll(headerLines);
            if (containerIdLine != null) cachedContainerIdLine = containerIdLine;
        }

        Map<String, String> overrides = new LinkedHashMap<>();
        for (Iterator<String> keys = extraData.keys(); keys.hasNext(); ) {
            String key = keys.next();
            try {
                overrides.put(key, extraData.getString(key));
            } catch (JSONException ignored) {}
        }

        ShortcutOverrideSpec toWrite = new ShortcutOverrideSpec(
                file.getPath(),
                name != null ? name : "",
                path != null ? path : "",
                cachedIconName != null ? cachedIconName : "",
                wmClass != null ? wmClass : "",
                "1".equals(overrides.get(SETTINGS_SNAPSHOT)),
                overrides,
                headerLines,
                containerIdLine
        );
        FileUtils.writeString(file, ShortcutDesktopCodec.encode(toWrite));
    }

    public void genUUID() {
        if (getExtra("uuid").equals("")) {
            putExtra("uuid", UUID.randomUUID().toString());
            saveData();
        }
    }

    public void saveCustomCoverArt(Bitmap coverArt) {
        try {
            File coverArtDir = new File(container.getRootDir(), COVER_ART_DIR);
            if (!coverArtDir.exists()) {
                coverArtDir.mkdirs();
            }

            File coverFile = new File(coverArtDir, this.name + ".png");
            if (FileUtils.saveBitmapToFile(coverArt, coverFile)) {
                this.coverArt = coverArt;
                setCustomCoverArtPath(coverFile.getPath());
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    public void removeCustomCoverArt() {
        if (customCoverArtPath != null && !customCoverArtPath.isEmpty()) {
            File customCoverArtFile = new File(customCoverArtPath);
            if (customCoverArtFile.exists()) customCoverArtFile.delete();
        }

        this.customCoverArtPath = null;
        this.coverArt = null;
        putExtra("customCoverArtPath", null);
        saveData();
    }

    public boolean cloneToContainer(Container newContainer) {
        try {
            File newShortcutFile = new File(newContainer.getDesktopDir(), this.file.getName());
            ArrayList<String> lines = FileUtils.readLines(this.file);
            StringBuilder updatedContent = new StringBuilder();
            boolean containerIdFound = false;

            for (String line : lines) {
                if (line.startsWith("container_id:")) {
                    updatedContent.append("container_id:").append(newContainer.id).append("\n");
                    containerIdFound = true;
                } else {
                    updatedContent.append(line).append("\n");
                }
            }

            if (!containerIdFound) {
                updatedContent.append("container_id:").append(newContainer.id).append("\n");
            }

            FileUtils.writeString(newShortcutFile, updatedContent.toString());

            if (this.iconFile != null && this.iconFile.isFile()) {
                File newIconFile = new File(newContainer.getIconsDir(64), this.iconFile.getName());
                FileUtils.copy(this.iconFile, newIconFile);
            }

            return true;
        } catch (Exception e) {
            Log.e("Shortcut", "Failed to clone shortcut to new container", e);
            return false;
        }
    }

    public int getContainerId() {
        return container.id;
    }

    public String getExecutable() {
        String exe = "";
        try {
            List<String> lines = Files.readAllLines(file.toPath());
            for (String line : lines) {
                if (line.startsWith("Exec")) {
                    exe = line.substring(line.lastIndexOf("\\") + 1, line.length()).replaceAll("\\s+$", "");
                    break;
                }
            }
        }
        catch (IOException e) {
            throw new RuntimeException(e);
        }

        return exe;
    }

    public boolean getRendererNative() {
        return resolveEffectiveConfig().getDisplay().getRendererNative();
    }
    public void setRendererNative(boolean v) { putExtra("rendererNative", v ? "1" : "0"); }

    public boolean getUseDisplayX() {
        return resolveEffectiveConfig().getDisplay().getUseDisplayX();
    }
    public void setUseDisplayX(boolean v) { putExtra("useDisplayX", v ? "1" : "0"); }

    public boolean getTrueDisplayX() {
        return resolveEffectiveConfig().getDisplay().getTrueDisplayX();
    }
    public void setTrueDisplayX(boolean v) { putExtra("trueDisplayX", v ? "1" : "0"); }

    public String getSurfaceFormat() {
        return resolveEffectiveConfig().getDisplay().getSurfaceFormat().getWireValue();
    }
    public void setSurfaceFormat(String value) {
        putExtra("surfaceFormat", "bgra8".equalsIgnoreCase(value) ? "bgra8" : "rgba8");
    }

    public boolean getDisplayXPerformanceMode() {
        return resolveEffectiveConfig().getDisplay().getDisplayXPerformanceMode();
    }
    public void setDisplayXPerformanceMode(boolean v) {
        putExtra("displayXPerformanceMode", v ? "1" : "0");
    }

    public boolean getDisplayXPresentAtRefreshRate() {
        return resolveEffectiveConfig().getDisplay().getDisplayXPresentAtRefreshRate();
    }
    public void setDisplayXPresentAtRefreshRate(boolean v) {
        putExtra("displayXPresentAtRefreshRate", v ? "1" : "0");
    }

    public boolean getDisplayXBackPressure() {
        String v = getExtra("displayXBackPressure", null);
        if (v == null) v = getLegacyDisplayXValue("backPressure");
        return v != null ? v.equals("1") : container.getDisplayXBackPressure();
    }

    public String getDisplayXPresentMode() {
        return resolveEffectiveConfig().getDisplay().getDisplayXPresentMode();
    }

    public void setDisplayXPresentMode(String value) {
        putExtra("displayXPresentMode", Container.normalizeDisplayXPresentMode(value));
    }
    public void setDisplayXBackPressure(boolean v) {
        putExtra("displayXBackPressure", v ? "1" : "0");
    }

    public boolean getDisplayXPrecisePresentation() {
        return resolveEffectiveConfig().getDisplay().getDisplayXPrecisePresentation();
    }
    public void setDisplayXPrecisePresentation(boolean v) {
        putExtra("displayXPrecisePresentation", v ? "1" : "0");
    }

    public String getDisplayXDynamicRange() {
        return resolveEffectiveConfig().getDisplay().getDisplayXDynamicRange();
    }
    public void setDisplayXDynamicRange(String value) {
        putExtra("displayXDynamicRange", "hdr".equalsIgnoreCase(value) ? "hdr" : "sdr");
    }

    private String getLegacyDisplayXValue(String key) {
        return Container.legacyDisplayXValue(getExtra("displayxConfig", null), key);
    }

    public String getRendererPresentMode() {
        return resolveEffectiveConfig().getDisplay().getPresentMode();
    }
    public void setRendererPresentMode(String v) { putExtra("rendererPresentMode", v != null ? v : "fifo"); }

    public String getRendererDriverId() {
        return resolveEffectiveConfig().getDisplay().getRendererDriverId();
    }
    public void setRendererDriverId(String v) { putExtra("rendererDriverId", v != null ? v : ""); }

    public int getRendererFilterMode() {
        return resolveEffectiveConfig().getDisplay().getFilterMode();
    }
    public void setRendererFilterMode(int v) { putExtra("graphicsFilterMode", null); putExtra("rendererFilterMode", String.valueOf(v)); }

    public boolean getRendererSwapRB() {
        return resolveEffectiveConfig().getDisplay().getSwapRB();
    }
    public void setRendererSwapRB(boolean v) { putExtra("rendererSwapRB", v ? "1" : "0"); }
}
