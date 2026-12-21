package com.winlator.cmod.session;

import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.winlator.cmod.container.Shortcut;
import com.winlator.cmod.core.EnvVars;
import com.winlator.cmod.core.FileUtils;
import com.winlator.cmod.core.WineInfo;
import com.winlator.cmod.steam.SteamLaunch;
import com.winlator.cmod.xserver.ScreenInfo;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;

/**
 * Pure static helpers for Wine launch command argument construction, desktop-file
 * metadata parsing, executable name resolution, and Wine XRandR binary probing.
 */
public final class SessionLaunchHelpers {
    private static final HashMap<String, Boolean> WINE_XRANDR_SUPPORT_CACHE = new HashMap<>();

    private SessionLaunchHelpers() {}

    public static ArrayList<String> buildWineCommandArgs(
            @NonNull ScreenInfo screenInfo,
            @Nullable Shortcut shortcut,
            @NonNull EnvVars overrideVars) {
        return buildWineCommandArgs(screenInfo, shortcut, overrideVars, null);
    }

    public static ArrayList<String> buildWineCommandArgs(
            @NonNull ScreenInfo screenInfo,
            @Nullable Shortcut shortcut,
            @NonNull EnvVars overrideVars,
            @Nullable String launcherArgumentsOverride) {
        ArrayList<String> args = new ArrayList<>();
        args.add("wine");
        args.add("explorer");
        args.add("/desktop=shell," + screenInfo);
        args.add("winhandler.exe");

        if (shortcut != null) {
            String execArgs = launcherArgumentsOverride != null
                    ? launcherArgumentsOverride
                    : SteamLaunch.launcherArguments(shortcut);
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

    public static String getExecutable(@Nullable Shortcut shortcut) {
        String filename = "wfm.exe";
        if (shortcut != null && shortcut.path != null) {
            String cleanPath = shortcut.path.replace("\"", "");
            int lastSeparator = Math.max(cleanPath.lastIndexOf('/'), cleanPath.lastIndexOf('\\'));
            filename = lastSeparator != -1 ? cleanPath.substring(lastSeparator + 1) : cleanPath;
        }
        return filename;
    }

    public static boolean isSelectedWineXrandrCapable(@Nullable WineInfo wineInfo) {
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

    static boolean fileContainsAny(File file, String... markers) {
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

    public static int parseContainerIdFromDesktopFile(@NonNull File desktopFile) {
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

    public static String parseShortcutNameFromDesktopFile(@NonNull File desktopFile) {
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
}
