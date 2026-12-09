package com.winlator.cmod.core.config;

import com.winlator.cmod.core.EnvVars;
import com.winlator.cmod.core.KeyValueSet;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class DxvkConfigParser {
    public static final String FALLBACK_DXVK_VERSION = "2.3.1";
    public static final String FALLBACK_VKD3D_VERSION = "None";
    public static final int MAX_FPS_LIMIT = 1000;
    private static final Pattern SEMVER = Pattern.compile("(\\d+)\\.(\\d+)");

    private DxvkConfigParser() {}

    public static String getDefaultConfig() {
        return getDefaultConfig(FALLBACK_DXVK_VERSION, FALLBACK_VKD3D_VERSION);
    }

    public static String getDefaultConfig(String dxvkVersion, String vkd3dVersion) {
        String dxvk = (dxvkVersion != null && !dxvkVersion.isEmpty()) ? dxvkVersion : FALLBACK_DXVK_VERSION;
        String vkd3d = (vkd3dVersion != null && !vkd3dVersion.isEmpty()) ? vkd3dVersion : FALLBACK_VKD3D_VERSION;
        return "version=" + dxvk
                + ",framerate=60,async=0,asyncCache=0"
                + ",vkd3dVersion=" + vkd3d
                + ",vkd3dLevel=12_1"
                + ",ddrawrapper=none"
                + ",csmt=3"
                + ",gpuName=NVIDIA GeForce GTX 480"
                + ",videoMemorySize=2048"
                + ",strict_shader_math=1"
                + ",OffscreenRenderingMode=fbo"
                + ",renderer=gl";
    }

    public static KeyValueSet parseConfig(Object config) {
        return parseConfig(config, FALLBACK_DXVK_VERSION, FALLBACK_VKD3D_VERSION);
    }

    public static KeyValueSet parseConfig(Object config, String defaultDxvkVersion, String defaultVkd3dVersion) {
        String data = config != null && !config.toString().isEmpty()
                ? config.toString()
                : getDefaultConfig(defaultDxvkVersion, defaultVkd3dVersion);
        return new KeyValueSet(data);
    }

    public static int parseFpsLimit(String raw) {
        if (raw == null) return 0;
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) return 0;
        try {
            int parsed = Integer.parseInt(trimmed);
            if (parsed <= 0) return 0;
            return Math.min(parsed, MAX_FPS_LIMIT);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    public static boolean supportsVkd3dFrameRate(String vkd3dVersion) {
        if (vkd3dVersion == null) return false;
        String trimmed = vkd3dVersion.trim();
        if (trimmed.isEmpty() || "None".equalsIgnoreCase(trimmed)) return false;
        Matcher m = SEMVER.matcher(trimmed);
        if (!m.find()) return false;
        try {
            int major = Integer.parseInt(m.group(1));
            int minor = Integer.parseInt(m.group(2));
            return major > 2 || (major == 2 && minor >= 13);
        } catch (NumberFormatException e) {
            return false;
        }
    }

    public static void setEnvVars(String stateCachePath, KeyValueSet config, EnvVars envVars) {
        applyWrapperEnvVars(config, envVars);
        if (stateCachePath != null && !stateCachePath.isEmpty() && envVars != null) {
            envVars.put("DXVK_STATE_CACHE_PATH", stateCachePath);
        }
    }

    public static void applyWrapperEnvVars(KeyValueSet config, EnvVars envVars) {
        if (config == null || envVars == null) return;
        StringBuilder content = new StringBuilder();

        int fpsLimit = parseFpsLimit(config.get("framerate"));
        if (fpsLimit > 0) {
            String framerate = String.valueOf(fpsLimit);
            content.append("dxgi.maxFrameRate=").append(framerate)
                    .append(";d3d9.maxFrameRate=").append(framerate);
            envVars.put("DXVK_FRAME_RATE", framerate);
            if (supportsVkd3dFrameRate(config.get("vkd3dVersion"))) {
                envVars.put("VKD3D_FRAME_RATE", framerate);
            }
        }

        String maxFrameLatency = config.get("maxFrameLatency");
        if (!maxFrameLatency.isEmpty() && !maxFrameLatency.equals("0")) {
            if (content.length() > 0) content.append(';');
            content.append("dxgi.maxFrameLatency=1");
        }

        String async = config.get("async");
        if (!async.isEmpty() && !async.equals("0")) {
            envVars.put("DXVK_ASYNC", "1");
        }

        String asyncCache = config.get("asyncCache");
        if (!asyncCache.isEmpty() && !asyncCache.equals("0")) {
            envVars.put("DXVK_GPLASYNCCACHE", "1");
        }

        if (content.length() > 0) {
            envVars.mergeKeyValue("DXVK_CONFIG", content.toString(), ";");
        }

        String vkd3dLevel = config.get("vkd3dLevel");
        if (!vkd3dLevel.isEmpty()) {
            envVars.put("VKD3D_FEATURE_LEVEL", vkd3dLevel);
        }
    }
}
