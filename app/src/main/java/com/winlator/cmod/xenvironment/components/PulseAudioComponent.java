package com.winlator.cmod.xenvironment.components;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.os.Looper;

import com.winlator.cmod.core.AppUtils;
import com.winlator.cmod.core.FileUtils;
import com.winlator.cmod.core.ProcessHelper;
import com.winlator.cmod.core.TarCompressorUtils;
import com.winlator.cmod.xconnector.UnixSocketConfig;
import com.winlator.cmod.xenvironment.EnvironmentComponent;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;

public class PulseAudioComponent extends EnvironmentComponent {
    private static final String LIBS_STAMP_FILE = ".libs-stamp";
    // GN binaries retain the original SONAMEs inside their private runtime.
    static final String[] LIBRARY_NAMES = {
            "libltdl.so",
            "libpulseaudio.so",
            "libpulse.so",
            "libpulsecommon-13.0.so",
            "libpulsecore-13.0.so",
            "libsndfile.so"
    };
    private static final String[] GN_LIBRARY_NAMES = {
            "libgn_ltdl.so",
            "libgn_pulseaudio.so",
            "libgn_pulse.so",
            "libgn_pulsecommon-13.0.so",
            "libgn_pulsecore-13.0.so",
            "libgn_sndfile.so"
    };

    private final UnixSocketConfig socketConfig;
    private static int pid = -1;
    private static final Object lock = new Object();

    public PulseAudioComponent(UnixSocketConfig socketConfig) {
        this.socketConfig = socketConfig;
    }

    @Override
    public void start() {
        synchronized (lock) {
            stop();
            pid = execPulseAudio();
        }
    }

    @Override
    public void stop() {
        synchronized (lock) {
            if (pid != -1) {
                int targetPid = pid;
                pid = -1;
                boolean onMainThread = Looper.myLooper() == Looper.getMainLooper();
                try {
                    // Send SIGTERM first so libsubreaper cleanly stops and reaps libpulseaudio.so
                    // instead of orphaning the audio daemon via immediate SIGKILL on subreaper.
                    ProcessHelper.terminateProcess(targetPid);
                } catch (Throwable ignored) {}
                if (!onMainThread) {
                    if (!waitForExit(targetPid, 600L)) {
                        try {
                            ProcessHelper.killProcess(targetPid);
                        } catch (Throwable ignored) {}
                        waitForExit(targetPid, 150L);
                    }
                }
            }
            cleanupSocketFile();
        }
    }

    private void cleanupSocketFile() {
        if (socketConfig != null && socketConfig.path != null && !socketConfig.path.isEmpty()) {
            File socketFile = new File(socketConfig.path);
            if (socketFile.exists()) {
                socketFile.delete();
            }
        }
    }

    private static boolean waitForExit(int targetPid, long timeoutMs) {
        if (!ProcessHelper.isProcessAlive(targetPid)) return true;
        long deadline = System.nanoTime() + timeoutMs * 1_000_000L;
        while (System.nanoTime() < deadline) {
            try {
                Thread.sleep(25L);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
            if (!ProcessHelper.isProcessAlive(targetPid)) return true;
        }
        return !ProcessHelper.isProcessAlive(targetPid);
    }

    static boolean shouldCopyLibraries(File dst, String expectedStamp, String[] libNames) {
        if (dst == null || !dst.isDirectory() || expectedStamp == null || expectedStamp.isEmpty()) {
            return true;
        }
        File stampFile = new File(dst, LIBS_STAMP_FILE);
        if (!stampFile.isFile()) return true;
        String stored = FileUtils.readString(stampFile);
        if (stored == null || !expectedStamp.equals(stored.trim())) return true;
        for (String libName : libNames) {
            File libFile = new File(dst, libName);
            if (!libFile.isFile() || libFile.length() <= 0L) return true;
        }
        return false;
    }

    static void writeLibrariesStamp(File dst, String stamp) {
        if (dst == null || stamp == null || stamp.isEmpty()) return;
        FileUtils.writeString(new File(dst, LIBS_STAMP_FILE), stamp);
    }

    private static String computeApkLibraryStamp(Context context) {
        try {
            PackageInfo info = context.getPackageManager().getPackageInfo(context.getPackageName(), 0);
            String sourceDir = context.getApplicationInfo() != null ? context.getApplicationInfo().sourceDir : "";
            long apkLength = (sourceDir != null && !sourceDir.isEmpty()) ? new File(sourceDir).length() : 0L;
            return info.getLongVersionCode() + ":" + info.lastUpdateTime + ":" + apkLength;
        } catch (Throwable ignored) {
            String sourceDir = context.getApplicationInfo() != null ? context.getApplicationInfo().sourceDir : "";
            if (sourceDir != null && !sourceDir.isEmpty()) {
                File apk = new File(sourceDir);
                return apk.lastModified() + ":" + apk.length();
            }
            return "";
        }
    }

    private void copyFromLibraryDir(Context context, File dst) {
        String currentStamp = computeApkLibraryStamp(context);
        if (!shouldCopyLibraries(dst, currentStamp, LIBRARY_NAMES)) {
            return;
        }
        String[] sourceNames = GN_LIBRARY_NAMES;
        for (int i = 0; i < LIBRARY_NAMES.length; i++) {
            String path = "lib/arm64-v8a/" + sourceNames[i];
            ClassLoader loader = PulseAudioComponent.class.getClassLoader();
            URL resource = loader != null ? loader.getResource(path) : null;
            Path destination = Paths.get(dst.getAbsolutePath(), LIBRARY_NAMES[i]);
            try (InputStream input = resource != null ? resource.openStream() : null) {
                if (input == null) {
                    throw new IllegalStateException("Missing PulseAudio library: " + sourceNames[i]);
                }
                Files.copy(input, destination, StandardCopyOption.REPLACE_EXISTING);
                FileUtils.chmod(destination.toFile(), 0771);
            } catch (IOException error) {
                throw new RuntimeException(error);
            }
        }
        writeLibrariesStamp(dst, currentStamp);
    }

    private int execPulseAudio() {
        Context context = environment.getContext();
        String runtimeName = "pulseaudio-gn";
        String assetName = "pulseaudio-gamenative-20260612.tzst";
        String markerName = ".gamenative-20260612";

        File workingDir = new File(context.getFilesDir(), runtimeName);
        File versionMarker = new File(workingDir, markerName);
        if (!versionMarker.isFile()) {
            FileUtils.delete(workingDir);
            workingDir.mkdirs();
            FileUtils.chmod(workingDir, 0771);
            boolean extracted = TarCompressorUtils.extract(
                    TarCompressorUtils.Type.ZSTD,
                    context,
                    assetName,
                    workingDir);
            if (!extracted) {
                throw new IllegalStateException("Unable to extract " + assetName);
            }
            FileUtils.writeString(versionMarker, assetName);
        }

        File configDir = new File(workingDir, ".config");
        if (configDir.exists()) FileUtils.delete(configDir);

        cleanupSocketFile();

        File configFile = new File(workingDir, "default.pa");
        FileUtils.writeString(configFile, String.join("\n",
                "load-module module-native-protocol-unix auth-anonymous=1 auth-cookie-enabled=false socket=\"" + socketConfig.path + "\"",
                "load-module module-aaudio-sink volume=1.0 performance_mode=1 low_latency=true"
        ));

        String archName = AppUtils.getArchName();
        File modulesDir = new File(workingDir, "modules");
        String systemLibPath = archName.equals("arm64") ? "/system/lib64" : "/system/lib";

        ArrayList<String> envVars = new ArrayList<>();
        envVars.add("LD_LIBRARY_PATH=" + systemLibPath + ":" + modulesDir + ":" + workingDir.getAbsolutePath());
        envVars.add("HOME=" + workingDir);
        envVars.add("TMPDIR=" + environment.getTmpDir());

        copyFromLibraryDir(context, workingDir);

        String command = workingDir.getAbsolutePath() + "/libpulseaudio.so";
        command += " --system=false";
        command += " --disable-shm=true";
        command += " --fail=false";
        command += " -n --file=default.pa";
        command += " --daemonize=false";
        command += " --use-pid-file=false";
        command += " --exit-idle-time=-1";

        return ProcessHelper.exec(command, envVars.toArray(new String[0]), workingDir);
    }
}
