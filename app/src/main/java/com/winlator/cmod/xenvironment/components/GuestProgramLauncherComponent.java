package com.winlator.cmod.xenvironment.components;

import android.app.Service;
import android.content.Context;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import android.net.LinkProperties;
import android.net.Network;
import android.os.Looper;
import android.util.Log;

import androidx.preference.PreferenceManager;

import com.winlator.cmod.box64.Box64Preset;
import com.winlator.cmod.box64.Box64PresetManager;
import com.winlator.cmod.container.Container;
import com.winlator.cmod.container.Shortcut;
import com.winlator.cmod.contents.ContentProfile;
import com.winlator.cmod.contents.ContentsManager;
import com.winlator.cmod.core.Callback;
import com.winlator.cmod.core.DefaultVersion;
import com.winlator.cmod.core.EnvVars;
import com.winlator.cmod.core.FileUtils;
import com.winlator.cmod.core.GPUInformation;
import com.winlator.cmod.core.GpuFamily;
import com.winlator.cmod.core.PrismHardwareTuning;
import com.winlator.cmod.core.PrismPaths;
import com.winlator.cmod.core.ProcessHelper;
import com.winlator.cmod.core.TarCompressorUtils;
import com.winlator.cmod.core.WineInfo;
import com.winlator.cmod.core.config.GraphicsDriverConfigParser;
import com.winlator.cmod.core.model.ContainerConfig;
import com.winlator.cmod.core.model.ContainerJsonCodec;
import com.winlator.cmod.core.model.DisplayConfig;
import com.winlator.cmod.core.model.DisplayServer;
import com.winlator.cmod.core.model.EffectiveLaunchConfigResolver;
import com.winlator.cmod.fexcore.FEXCorePreset;
import com.winlator.cmod.fexcore.FEXCorePresetManager;
import com.winlator.cmod.inputcontrols.FakeInputWriter;
import com.winlator.cmod.runtime.AndroidProcessSignaler;
import com.winlator.cmod.runtime.LaunchEnvironmentSnapshot;
import com.winlator.cmod.runtime.LaunchPreferencesSnapshot;
import com.winlator.cmod.runtime.PreloadCopyTask;
import com.winlator.cmod.runtime.PrismGuestOutputTail;
import com.winlator.cmod.runtime.RuntimeAssetOp;
import com.winlator.cmod.runtime.RuntimeLaunchSpec;
import com.winlator.cmod.runtime.RuntimeLaunchSpecBuilder;
import com.winlator.cmod.runtime.SubreaperSessionHandle;
import com.winlator.cmod.runtime.SubreaperSessionLauncher;
import com.winlator.cmod.xenvironment.EnvironmentComponent;
import com.winlator.cmod.xenvironment.ImageFs;
import com.winlator.cmod.xenvironment.SuspendableComponent;

import java.io.File;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import kotlin.Unit;
import kotlin.jvm.functions.Function1;

public class GuestProgramLauncherComponent extends EnvironmentComponent implements SuspendableComponent {
    private static final String TAG = "GuestProgramLauncherComponent";

    private String guestExecutable;
    private List<String> guestCommandArgs;
    private String[] bindingPaths;
    private EnvVars envVars;
    private WineInfo wineInfo;
    private String box64Preset = Box64Preset.COMPATIBILITY;
    private String fexcorePreset = FEXCorePreset.INTERMEDIATE;
    private String wineCpuTopology = "";
    private boolean xrandrCapable = false;
    private Callback<Integer> terminationCallback;
    private final Object sessionLock = new Object();
    private SubreaperSessionHandle sessionHandle;
    private final ContentsManager contentsManager;
    private final ContentProfile wineProfile;
    private Container container;
    private final Shortcut shortcut;

    public GuestProgramLauncherComponent(ContentsManager contentsManager, ContentProfile wineProfile, Shortcut shortcut) {
        this.contentsManager = contentsManager;
        this.wineProfile = wineProfile;
        this.shortcut = shortcut;
    }

    public void setWineInfo(WineInfo wineInfo) {
        this.wineInfo = wineInfo;
    }

    public WineInfo getWineInfo() {
        return this.wineInfo;
    }

    public Container getContainer() {
        return this.container;
    }

    public void setContainer(Container container) {
        this.container = container;
    }

    public Callback<Integer> getTerminationCallback() {
        return terminationCallback;
    }

    public void setTerminationCallback(Callback<Integer> terminationCallback) {
        this.terminationCallback = terminationCallback;
    }

    public String getGuestExecutable() {
        return guestExecutable;
    }

    public void setGuestExecutable(String guestExecutable) {
        this.guestExecutable = guestExecutable;
    }

    public List<String> getGuestCommandArgs() {
        return guestCommandArgs;
    }

    public void setGuestCommandArgs(List<String> guestCommandArgs) {
        this.guestCommandArgs = guestCommandArgs != null ? new ArrayList<>(guestCommandArgs) : null;
    }

    public void setXrandrCapable(boolean xrandrCapable) {
        this.xrandrCapable = xrandrCapable;
    }

    public void setWineCpuTopology(String wineCpuTopology) {
        this.wineCpuTopology = wineCpuTopology != null ? wineCpuTopology : "";
    }

    public String[] getBindingPaths() {
        return bindingPaths;
    }

    public void setBindingPaths(String[] bindingPaths) {
        this.bindingPaths = bindingPaths;
    }

    public EnvVars getEnvVars() {
        return envVars;
    }

    public void setEnvVars(EnvVars envVars) {
        this.envVars = envVars;
    }

    public String getBox64Preset() {
        return box64Preset;
    }

    public void setBox64Preset(String box64Preset) {
        this.box64Preset = box64Preset;
    }

    public void setFEXCorePreset(String fexcorePreset) {
        this.fexcorePreset = fexcorePreset;
    }

    public SubreaperSessionHandle getSessionHandle() {
        synchronized (sessionLock) {
            return sessionHandle;
        }
    }

    public int getPid() {
        synchronized (sessionLock) {
            return sessionHandle != null ? sessionHandle.getPid() : -1;
        }
    }

    @Override
    public void start() {
        synchronized (sessionLock) {
            RuntimeLaunchSpec spec = buildLaunchSpec();
            applyRuntimeArchives(spec);
            applyBatchedUserRegistry(spec);
            stagePreloadLibraries(spec.getPreloadStaging());
            cleanupStaleTempLocks(spec.getStaleLockDir());
            prepareNeutralInputEvent(spec.getNeutralEventFile());
            launchGuestSession(spec);
        }
    }

    @Override
    public void stop() {
        SubreaperSessionHandle handle;
        synchronized (sessionLock) {
            handle = sessionHandle;
            sessionHandle = null;
        }
        if (handle != null) {
            boolean onMainThread = Looper.myLooper() == Looper.getMainLooper();
            if (onMainThread) {
                // On abnormal UI-thread destroy, send SIGTERM to libsubreaper so it cleans up
                // its isolated child process group asynchronously without risking an ANR or
                // orphaning grandchildren via immediate SIGKILL on subreaper.
                int pid = handle.getPid();
                if (pid > 0 && handle.isAlive()) {
                    try {
                        ProcessHelper.terminateProcess(pid);
                    } catch (Throwable ignored) {}
                    handle.awaitExit(200L);
                }
            } else {
                // Allow > 1100 ms so libsubreaper's internal SIGTERM (800 ms) -> SIGKILL (300 ms)
                // process-group reap cycle finishes before Java escalates to SIGKILL on subreaper.
                handle.terminateGracefully(1600L);
            }
            handle.close();
        }
    }

    @Override
    public void suspendProcess() {
        SubreaperSessionHandle handle;
        synchronized (sessionLock) {
            handle = sessionHandle;
        }
        if (handle != null) {
            handle.suspend();
        }
    }

    @Override
    public void resumeProcess() {
        SubreaperSessionHandle handle;
        synchronized (sessionLock) {
            handle = sessionHandle;
        }
        if (handle != null) {
            handle.resume();
        }
    }

    private RuntimeLaunchSpec buildLaunchSpec() {
        Context context = environment.getContext();
        ImageFs imageFs = environment.getImageFs();
        File rootDir = imageFs.getRootDir();
        File winePathDir = new File(imageFs.getWinePath());
        File winePrefixDir = new File(imageFs.wineprefix);
        File nativeLibDir = new File(context.getApplicationInfo().nativeLibraryDir);

        SharedPreferences preferences = PreferenceManager.getDefaultSharedPreferences(context);
        LaunchPreferencesSnapshot prefs = new LaunchPreferencesSnapshot(
                preferences.getBoolean("enable_box64_logs", false),
                ProcessHelper.PRINT_DEBUG,
                preferences.getBoolean("enable_wine_debug", false),
                preferences.getString("wine_debug_channels", PrismPaths.DEFAULT_WINE_DEBUG_CHANNELS),
                preferences.getBoolean("share_android_clipboard", true),
                preferences.getBoolean("open_with_android_browser", false)
        );

        ContainerConfig effective = resolveEffectiveConfig(container, shortcut);
        // Single-track native X++ always enforces NATIVE_X11 regardless of legacy persisted flags.
        if (effective.getDisplay().getDisplayServer() != DisplayServer.NATIVE_X11) {
            DisplayConfig normalizedDisplay = new DisplayConfig(
                    effective.getDisplay().getScreenSize(),
                    DisplayServer.NATIVE_X11,
                    effective.getDisplay().getRendererBackend(),
                    effective.getDisplay().getRendererNative(),
                    effective.getDisplay().getUseDisplayX(),
                    effective.getDisplay().getSurfaceFormat(),
                    effective.getDisplay().getPresentMode(),
                    effective.getDisplay().getRendererDriverId(),
                    effective.getDisplay().getFilterMode(),
                    effective.getDisplay().getSwapRB(),
                    effective.getDisplay().getFullscreenStretched(),
                    effective.getDisplay().getSimTouchScreen(),
                    effective.getDisplay().getTrueDisplayX(),
                    effective.getDisplay().getDisplayXPerformanceMode(),
                    effective.getDisplay().getDisplayXPresentAtRefreshRate(),
                    effective.getDisplay().getDisplayXPresentMode(),
                    effective.getDisplay().getDisplayXDynamicRange(),
                    effective.getDisplay().getDisplayXPrecisePresentation(),
                    effective.getDisplay().getFrameGen(),
                    effective.getDisplay().getPostFxMode(),
                    effective.getDisplay().getColorMode(),
                    effective.getDisplay().getSharpness(),
                    effective.getDisplay().getFpsLimit(),
                    effective.getDisplay().getFpsLimiterEnabled(),
                    effective.getDisplay().getFpsPreset(),
                    effective.getDisplay().getHudMode(),
                    effective.getDisplay().getShowFPS()
            );
            effective = new ContainerConfig(
                    effective.getId(),
                    effective.getName(),
                    effective.getSchemaVersion(),
                    normalizedDisplay,
                    effective.getGraphics(),
                    effective.getDxWrapper(),
                    effective.getEmulator(),
                    effective.getAudio(),
                    effective.getVideo(),
                    effective.getInput(),
                    effective.getWine(),
                    effective.getDrives(),
                    effective.getEnv(),
                    effective.getWinComponents(),
                    effective.getUnknownExtras(),
                    effective.getUnknownTopLevel()
            );
        }

        boolean isArm64EC = wineInfo != null && wineInfo.isArm64EC();
        boolean isProton = wineInfo != null && "proton".equals(wineInfo.type);
        String gpuRenderer = GPUInformation.getRenderer(null, null);
        String primaryDns = resolvePrimaryDns(context);
        Set<String> existingHostLibs = probeExistingHostLibs(imageFs, nativeLibDir);

        String subreaperPath = ProcessHelper.getSubreaperPath();
        if (subreaperPath == null) {
            File subreaper = new File(nativeLibDir, "libsubreaper.so");
            if (subreaper.isFile() && subreaper.canExecute()) {
                subreaperPath = subreaper.getAbsolutePath();
            }
        }

        Map<String, String> box64Env = Box64PresetManager.getEnvVars("box64", context, box64Preset).toMap();
        Map<String, String> fexcoreEnv = FEXCorePresetManager.getEnvVars(context, fexcorePreset).toMap();
        Map<String, String> compatOverrides = envVars != null ? new LinkedHashMap<>(envVars.toMap()) : Collections.emptyMap();

        String activeDriverVersion = "";
        if (container != null) {
            String rawGfx = shortcut != null
                    ? shortcut.getExtra("graphicsDriverConfig", container.getGraphicsDriverConfig())
                    : container.getGraphicsDriverConfig();
            if (rawGfx != null && !rawGfx.isEmpty()) {
                String parsedVer = GraphicsDriverConfigParser.parseGraphicsDriverConfig(rawGfx).get("version");
                if (parsedVer != null) activeDriverVersion = parsedVer;
            }
        }

        List<String> commandArgs = resolveGuestCommandArgs();
        EnvVars gstEnv = new EnvVars();
        com.winlator.cmod.core.WineAudioCompatPatcher.configureGstreamerEnv(gstEnv, rootDir);
        String gstPluginScannerPath = gstEnv.has("GST_PLUGIN_SCANNER") ? gstEnv.get("GST_PLUGIN_SCANNER") : null;
        String gstRegistryPath = gstEnv.has("GST_REGISTRY") ? gstEnv.get("GST_REGISTRY") : null;
        boolean winedmoCompatible = com.winlator.cmod.core.WineAudioCompatPatcher.isWinedmoCompatible(
                imageFs.getWinePath(), imageFs.getLibDir());
        if (!winedmoCompatible) {
            EnvVars probeVideo = new EnvVars();
            com.winlator.cmod.core.VideoDecoderSettings.apply(
                    probeVideo,
                    effective.getVideo().getBuiltinDecoder(),
                    effective.getVideo().getSoftwareDecoding());
            if (probeVideo.has("WINE_USE_DMO")) {
                Log.w("GuestLauncher", "Disabling WINE_USE_DMO: winedmo.so FFmpeg SONAME is incompatible with imagefs libs; falling back to GStreamer");
            }
        }
        LaunchEnvironmentSnapshot snapshot = new LaunchEnvironmentSnapshot(
                rootDir,
                winePathDir,
                winePrefixDir,
                nativeLibDir,
                isArm64EC,
                isProton,
                xrandrCapable,
                gpuRenderer,
                primaryDns,
                existingHostLibs,
                subreaperPath,
                box64Env,
                fexcoreEnv,
                prefs,
                Locale.getDefault().toString(),
                wineCpuTopology,
                compatOverrides,
                commandArgs,
                android.os.Build.MANUFACTURER != null ? android.os.Build.MANUFACTURER : "",
                activeDriverVersion,
                PrismHardwareTuning.needsTurnipSysmemForRenderer(gpuRenderer),
                gstPluginScannerPath,
                gstRegistryPath,
                winedmoCompatible
        );
        return RuntimeLaunchSpecBuilder.build(effective, snapshot);
    }

    private List<String> resolveGuestCommandArgs() {
        if (guestCommandArgs != null && !guestCommandArgs.isEmpty()) {
            return new ArrayList<>(guestCommandArgs);
        }
        if (guestExecutable != null && !guestExecutable.trim().isEmpty()) {
            return EnvVars.tokenizeEnvString(guestExecutable);
        }
        return Collections.emptyList();
    }

    private void launchGuestSession(RuntimeLaunchSpec spec) {
        Log.d("GuestLauncher", "Final LD_PRELOAD: " + spec.getEnv().get("LD_PRELOAD"));
        Log.d(TAG, "Launching guest argv: " + spec.getArgv());

        PrismGuestOutputTail.reset();
        Function1<String, Unit> outputListener = line -> {
            PrismGuestOutputTail.append(line);
            if (ProcessHelper.hasDebugCallbacks()) {
                ProcessHelper.dispatchDebugLine(line);
            }
            return Unit.INSTANCE;
        };

        SubreaperSessionLauncher launcher = new SubreaperSessionLauncher(
                AndroidProcessSignaler.INSTANCE,
                outputListener
        );
        final SubreaperSessionHandle[] handleRef = new SubreaperSessionHandle[1];
        SubreaperSessionHandle launched = launcher.launch(spec, status -> {
            SubreaperSessionHandle finished;
            synchronized (sessionLock) {
                finished = handleRef[0];
                if (sessionHandle == finished) {
                    sessionHandle = null;
                }
            }
            if (finished != null) {
                finished.close();
            }
            Callback<Integer> cb = terminationCallback;
            if (cb != null) {
                cb.call(status);
            }
            return Unit.INSTANCE;
        });
        handleRef[0] = launched;
        sessionHandle = launched;
        Log.d(TAG, "Guest session started with pid=" + launched.getPid());
    }

    private void applyBatchedUserRegistry(RuntimeLaunchSpec spec) {
        File userReg = spec.getUserRegFile();
        File parent = userReg.getParentFile();
        if (parent != null && parent.isDirectory()) {
            RuntimeLaunchSpecBuilder.applyRegistryMutations(userReg, spec.getRegistryOps());
        }
        if (container != null) {
            String effectiveAudio = shortcut != null ? shortcut.getAudioDriver() : container.getAudioDriver();
            if (effectiveAudio != null && !effectiveAudio.equals(container.getExtra("audioDriver"))) {
                container.putExtra("audioDriver", effectiveAudio);
                container.saveData();
            }
        }
    }

    public static String resolveEffectiveFexCoreVersion(String configuredVersion, boolean hasInstalledProfile) {
        if (configuredVersion == null || configuredVersion.isEmpty())
            return DefaultVersion.FEXCORE;
        if (!hasInstalledProfile && DefaultVersion.isRetiredBundledFexCoreVersion(configuredVersion))
            return DefaultVersion.FEXCORE;
        return configuredVersion;
    }

    private void applyRuntimeArchives(RuntimeLaunchSpec spec) {
        if (container == null) return;
        Context context = environment.getContext();
        File rootDir = environment.getImageFs().getRootDir();
        boolean containerDataChanged = false;

        String rawConfiguredBox64 = shortcut != null
                ? shortcut.getExtra("box64Version", container.getBox64Version())
                : container.getBox64Version();

        for (RuntimeAssetOp op : spec.getRuntimeArchives()) {
            switch (op.getKind()) {
                case BOX64: {
                    String version = op.getVersion();
                    boolean retiredBundledBox64 = "0.4.2".equals(rawConfiguredBox64);
                    Log.d(TAG, "box64Version: " + version);
                    if (!Objects.equals(version, container.getExtra("box64Version"))) {
                        boolean applied = applyRuntimeContent(
                                ContentProfile.ContentType.CONTENT_TYPE_BOX64,
                                version,
                                context,
                                op.getBundledAsset(),
                                op.getDestination());
                        if (applied) {
                            container.putExtra("box64Version", version);
                            containerDataChanged = true;
                        } else {
                            Log.e(TAG, "Unable to apply Box64 version " + version);
                        }
                    }
                    if (retiredBundledBox64 && Objects.equals(version, container.getExtra("box64Version"))) {
                        if ("0.4.2".equals(container.getBox64Version())) {
                            container.setBox64Version(version);
                            containerDataChanged = true;
                        }
                        if (shortcut != null && "0.4.2".equals(shortcut.getExtra("box64Version", null))) {
                            shortcut.putExtra("box64Version", version);
                            shortcut.saveData();
                        }
                    }
                    File box64File = new File(rootDir, "usr/bin/box64");
                    if (box64File.exists()) {
                        FileUtils.chmod(box64File, 0755);
                    }
                    break;
                }
                case WOWBOX64: {
                    String version = op.getVersion();
                    Log.d(TAG, "box64Version in use: " + version);
                    if (!Objects.equals(version, container.getExtra("box64Version"))) {
                        boolean applied = applyRuntimeContent(
                                ContentProfile.ContentType.CONTENT_TYPE_WOWBOX64,
                                version,
                                context,
                                op.getBundledAsset(),
                                op.getDestination());
                        if (applied) {
                            container.putExtra("box64Version", version);
                            containerDataChanged = true;
                        } else {
                            Log.e(TAG, "Unable to apply WOWBox64 version " + version);
                        }
                    }
                    break;
                }
                case FEXCORE: {
                    String version = op.getVersion();
                    String bundledAsset = op.getBundledAsset();
                    Log.d(TAG, "fexcoreVersion in use: " + version);
                    ContentProfile fexcoreProfile = resolveInstalledRuntimeProfile(
                            ContentProfile.ContentType.CONTENT_TYPE_FEXCORE, version);
                    String resolvedFexcoreVersion = resolveEffectiveFexCoreVersion(version, fexcoreProfile != null);
                    boolean retiredBundledFexCore = !Objects.equals(resolvedFexcoreVersion, version);
                    if (retiredBundledFexCore) {
                        version = resolvedFexcoreVersion;
                        bundledAsset = "fexcore/fexcore-" + version + ".tzst";
                        fexcoreProfile = resolveInstalledRuntimeProfile(
                                ContentProfile.ContentType.CONTENT_TYPE_FEXCORE, version);
                    }
                    boolean fexcoreFilesMissing = fexcoreProfile != null
                            && !contentsManager.isContentApplied(fexcoreProfile);
                    boolean bundledUnixlibs = fexcoreProfile == null
                            && DefaultVersion.FEXCORE.equals(version);
                    String bundledFexRevision = DefaultVersion.FEXCORE + "-unixlibs";
                    File unixlibDir = new File(rootDir, "usr/lib/wine/aarch64-unix");
                    boolean bundledUnixlibsMissing = bundledUnixlibs
                            && (!bundledFexRevision.equals(container.getExtra("fexcoreBundledRevision"))
                            || !new File(unixlibDir, "libarm64ecfex.so").isFile()
                            || !new File(unixlibDir, "libwow64fex.so").isFile());
                    if (!Objects.equals(version, container.getExtra("fexcoreVersion"))
                            || fexcoreFilesMissing || bundledUnixlibsMissing) {
                        if (fexcoreFilesMissing) {
                            Log.w(TAG, "FEXCore files are missing or incomplete; reapplying " + version);
                        }
                        boolean applied = applyRuntimeContent(
                                ContentProfile.ContentType.CONTENT_TYPE_FEXCORE,
                                version,
                                context,
                                bundledAsset,
                                op.getDestination());
                        if (applied) {
                            container.putExtra("fexcoreVersion", version);
                            if (bundledUnixlibs) container.putExtra("fexcoreBundledRevision", bundledFexRevision);
                            containerDataChanged = true;
                        } else {
                            Log.e(TAG, "Unable to apply FEXCore version " + version);
                        }
                    }
                    if (retiredBundledFexCore && Objects.equals(version, container.getExtra("fexcoreVersion"))) {
                        if (DefaultVersion.isRetiredBundledFexCoreVersion(container.getFEXCoreVersion())) {
                            container.setFEXCoreVersion(version);
                        }
                        if (shortcut != null && DefaultVersion.isRetiredBundledFexCoreVersion(
                                shortcut.getExtra("fexcoreVersion", null))) {
                            shortcut.putExtra("fexcoreVersion", version);
                            shortcut.saveData();
                        }
                        containerDataChanged = true;
                    }
                    break;
                }
            }
        }

        if (containerDataChanged) {
            container.saveData();
        }
        File box64File = new File(rootDir, "usr/bin/box64");
        if (box64File.exists()) {
            FileUtils.chmod(box64File, 0755);
        }
    }

    private ContentProfile resolveInstalledRuntimeProfile(ContentProfile.ContentType type, String version) {
        if (contentsManager == null || version == null || version.isEmpty()) return null;
        ContentProfile exact = contentsManager.getProfileByEntryName(type + "-" + version);
        if (exact != null && exact.remoteUrl == null) return exact;

        ContentProfile bestMatch = null;
        for (ContentProfile profile : contentsManager.getInstalledProfiles(type)) {
            String entryName = ContentsManager.getEntryName(profile);
            int separator = entryName.indexOf('-');
            String versionId = separator >= 0 ? entryName.substring(separator + 1) : profile.verName;
            if (version.equals(versionId) || version.equals(profile.verName)) {
                if (bestMatch == null || profile.verCode > bestMatch.verCode) bestMatch = profile;
            }
        }
        return bestMatch;
    }

    private boolean applyRuntimeContent(
            ContentProfile.ContentType type,
            String version,
            Context context,
            String bundledAsset,
            File destination) {
        ContentProfile profile = resolveInstalledRuntimeProfile(type, version);
        if (profile != null) return contentsManager.applyContent(profile);
        if (type == ContentProfile.ContentType.CONTENT_TYPE_FEXCORE
                && DefaultVersion.FEXCORE.equals(version)) {
            destination = environment.getImageFs().getRootDir();
        }
        return TarCompressorUtils.extract(
                TarCompressorUtils.Type.ZSTD,
                context,
                bundledAsset,
                destination);
    }

    private static Set<String> probeExistingHostLibs(ImageFs imageFs, File nativeLibDir) {
        Set<String> existing = new LinkedHashSet<>();
        File libDir = imageFs.getLibDir();
        File[] candidates = new File[]{
                new File(libDir, "libandroid-sysvshm.so"),
                new File(nativeLibDir, "libfusedircache.so"),
                new File(libDir, "libfusedircache.so"),
                new File(nativeLibDir, "libfakeinput.so"),
                new File(libDir, "libfakeinput.so"),
                new File("/system/lib64/libjpeg.so"),
                new File("/system_ext/lib64/libjpeg.so"),
                new File("/system/lib64/libcrypto.so"),
                new File("/system_ext/lib64/libcrypto.so"),
                new File(libDir, "libcrypto.so.3"),
        };
        for (File candidate : candidates) {
            if (candidate.exists()) {
                existing.add(candidate.getPath());
            }
        }
        return existing;
    }

    private static void stagePreloadLibraries(List<PreloadCopyTask> tasks) {
        for (PreloadCopyTask task : tasks) {
            File src = task.getSource();
            File dest = task.getDestination();
            try {
                if (!src.exists()) {
                    Log.e("GuestLauncher", src.getName() + " NOT FOUND in APK: " + src.getAbsolutePath());
                    continue;
                }
                boolean needsCopy = !dest.isFile()
                        || dest.length() != src.length()
                        || dest.lastModified() < src.lastModified();
                if (!needsCopy) continue;

                File parent = dest.getParentFile();
                if (parent != null && !parent.isDirectory()) parent.mkdirs();

                if (task.getAtomic()) {
                    File tmp = new File(parent, "." + dest.getName() + ".tmp");
                    try {
                        Files.copy(src.toPath(), tmp.toPath(), StandardCopyOption.REPLACE_EXISTING);
                        FileUtils.chmod(tmp, task.getExecutableMode());
                        tmp.setLastModified(src.lastModified());
                        Files.move(tmp.toPath(), dest.toPath(), StandardCopyOption.REPLACE_EXISTING);
                    } finally {
                        if (tmp.exists()) tmp.delete();
                    }
                } else {
                    FileUtils.copy(src, dest);
                    FileUtils.chmod(dest, task.getExecutableMode());
                    dest.setLastModified(src.lastModified());
                }
                Log.d("GuestLauncher", "Updated " + dest.getName() + " in imagefs");
            } catch (Exception e) {
                Log.e("GuestLauncher", "Failed to copy " + dest.getName() + ": " + e.getMessage());
            }
        }
    }

    private static void prepareNeutralInputEvent(File event0) {
        File devInputDir = event0.getParentFile();
        if (devInputDir != null && !devInputDir.isDirectory()) {
            devInputDir.mkdirs();
        }
        FakeInputWriter.prepareNeutralEventFile(event0);
    }

    public static boolean isAdreno8xxRenderer(String gpuRenderer) {
        if (gpuRenderer == null) return false;
        GpuFamily family = PrismHardwareTuning.classifyGpuFamily(gpuRenderer);
        return family == GpuFamily.ADRENO_85X
                || family == GpuFamily.ADRENO_845
                || family == GpuFamily.ADRENO_84X
                || family == GpuFamily.ADRENO_83X
                || family == GpuFamily.ADRENO_825
                || family == GpuFamily.ADRENO_810_812;
    }

    public static void applyAdaptiveTurnipDebug(EnvVars execEnvVars, String gpuRenderer) {
        applyAdaptiveTurnipDebug(execEnvVars, gpuRenderer, "");
    }

    public static void applyAdaptiveTurnipDebug(EnvVars execEnvVars, String gpuRenderer, String graphicsDriverVersion) {
        RuntimeLaunchSpecBuilder.applyAdaptiveTurnipDebug(
                execEnvVars,
                gpuRenderer,
                graphicsDriverVersion,
                PrismHardwareTuning.needsTurnipSysmemForRenderer(gpuRenderer)
        );
    }

    public static void stripUnsafeFdDevFeatures(EnvVars envVars, String manufacturer) {
        RuntimeLaunchSpecBuilder.stripUnsafeFdDevFeatures(envVars, manufacturer);
    }

    static void configureDisplayXEnvironment(EnvVars execEnvVars, Container container, Shortcut shortcut) {
        ContainerConfig effective = resolveEffectiveConfig(container, shortcut);
        RuntimeLaunchSpecBuilder.configureDisplayXEnvironment(execEnvVars, effective);
    }

    private static ContainerConfig resolveEffectiveConfig(Container container, Shortcut shortcut) {
        if (shortcut != null) {
            return shortcut.resolveEffectiveConfig();
        }
        if (container != null) {
            return container.toConfig();
        }
        return ContainerJsonCodec.decode("{\"id\":1}");
    }

    private static String resolvePrimaryDns(Context context) {
        String fallback = "zh".equalsIgnoreCase(Locale.getDefault().getLanguage())
                ? "223.5.5.5" : "8.8.4.4";
        try {
            ConnectivityManager cm = (ConnectivityManager) context.getSystemService(Service.CONNECTIVITY_SERVICE);
            if (cm == null) return fallback;
            Network active = cm.getActiveNetwork();
            if (active == null) return fallback;
            LinkProperties props = cm.getLinkProperties(active);
            if (props == null) return fallback;
            List<InetAddress> dnsServers = props.getDnsServers();
            if (dnsServers == null || dnsServers.isEmpty()) return fallback;

            for (InetAddress addr : dnsServers) {
                if (addr instanceof Inet4Address) {
                    String host = addr.getHostAddress();
                    if (host != null && !host.isEmpty() && !host.startsWith("127.")) return host;
                }
            }
            for (InetAddress addr : dnsServers) {
                if (addr != null) {
                    String host = addr.getHostAddress();
                    if (host != null && !host.isEmpty()) {
                        int scopeIdx = host.indexOf('%');
                        return scopeIdx > 0 ? host.substring(0, scopeIdx) : host;
                    }
                }
            }
        } catch (Throwable t) {
            Log.w(TAG, "DNS resolution fallback: " + t.getMessage());
        }
        return fallback;
    }

    private static void cleanupStaleTempLocks(File tmpDir) {
        try {
            if (!ProcessHelper.listRunningWineProcesses().isEmpty()) return;
            if (tmpDir == null || !tmpDir.isDirectory()) return;
            File[] locks = tmpDir.listFiles((dir, name) -> name.startsWith(".X") && name.endsWith("-lock"));
            if (locks != null) {
                for (File f : locks) f.delete();
            }
        } catch (Throwable ignored) {}
    }
}
