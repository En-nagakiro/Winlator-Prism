package com.winlator.cmod.core.config;

import com.winlator.cmod.core.EnvVars;
import com.winlator.cmod.core.KeyValueSet;

public final class DxvkConfigParser {
    public static final String FALLBACK_DXVK_VERSION = "2.3.1";
    public static final String FALLBACK_VKD3D_VERSION = "None";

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

    public static void setEnvVars(String stateCachePath, KeyValueSet config, EnvVars envVars) {
        StringBuilder content = new StringBuilder();

        String framerate = config.get("framerate");
        if (!framerate.isEmpty() && !framerate.equals("0")) {
            content.append("dxgi.maxFrameRate = ").append(framerate).append("; ");
            content.append("d3d9.maxFrameRate = ").append(framerate);
            envVars.put("DXVK_FRAME_RATE", framerate);
        }

        String maxFrameLatency = config.get("maxFrameLatency");
        if (!maxFrameLatency.isEmpty() && !maxFrameLatency.equals("0")) {
            if (content.length() > 0) content.append("; ");
            content.append("dxgi.maxFrameLatency = 1");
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
            envVars.put("DXVK_CONFIG", content.toString());
        }

        envVars.put("VKD3D_FEATURE_LEVEL", config.get("vkd3dLevel"));
        envVars.put("DXVK_STATE_CACHE_PATH", stateCachePath);
    }
}
