package com.winlator.cmod.core.config;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.winlator.cmod.core.EnvVars;
import com.winlator.cmod.core.KeyValueSet;

public final class WineD3DConfigParser {
    public static final String DEFAULT_CONFIG = DxvkConfigParser.getDefaultConfig();

    private WineD3DConfigParser() {}

    public static KeyValueSet parseConfig(Object config) {
        return parseConfig(config, DEFAULT_CONFIG);
    }

    public static KeyValueSet parseConfig(Object config, String defaultConfig) {
        String data = config != null && !config.toString().isEmpty() ? config.toString() : defaultConfig;
        return new KeyValueSet(data);
    }

    public static String getDeviceIdFromGPUName(String gpuCardsJson, String gpuName) {
        return resolveGpuFieldFromJson(gpuCardsJson, gpuName, "deviceID");
    }

    public static String getVendorIdFromGPUName(String gpuCardsJson, String gpuName) {
        return resolveGpuFieldFromJson(gpuCardsJson, gpuName, "vendorID");
    }

    public static String lookupGpuField(String gpuCardsJson, String gpuName, String field) {
        return resolveGpuFieldFromJson(gpuCardsJson, gpuName, field);
    }

    public static String resolveGpuFieldFromJson(String gpuCardsJson, String gpuName, String field) {
        if (gpuCardsJson == null || gpuCardsJson.isEmpty() || gpuName == null || gpuName.trim().isEmpty()) {
            return "";
        }
        String query = gpuName.trim();
        String partialMatch = "";
        try {
            JsonElement root = JsonParser.parseString(gpuCardsJson);
            if (!root.isJsonArray()) return "";
            JsonArray jsonArray = root.getAsJsonArray();
            for (JsonElement element : jsonArray) {
                if (!element.isJsonObject()) continue;
                JsonObject jobj = element.getAsJsonObject();
                if (!jobj.has("name") || jobj.get("name").isJsonNull()) continue;
                String name = jobj.get("name").getAsString();
                String fieldValue = (jobj.has(field) && !jobj.get(field).isJsonNull())
                        ? jobj.get(field).getAsString() : "";
                if (name.equalsIgnoreCase(query)) {
                    return fieldValue;
                }
                if (partialMatch.isEmpty() && name.contains(query)) {
                    partialMatch = fieldValue;
                }
            }
        } catch (Exception ignored) {
        }
        return partialMatch;
    }

    public static String buildWineD3DConfig(KeyValueSet config, String deviceID, String vendorID) {
        KeyValueSet defaults = new KeyValueSet(DEFAULT_CONFIG);
        String csmt = configOrDefault(config, defaults, "csmt", "3");
        String strictShaderMath = configOrDefault(config, defaults, "strict_shader_math", "1");
        String offscreenMode = configOrDefault(config, defaults, "OffscreenRenderingMode", "fbo");
        String videoMemorySize = configOrDefault(config, defaults, "videoMemorySize", "2048");
        String renderer = configOrDefault(config, defaults, "renderer", "gl");
        return "csmt=0x" + csmt
                + ",strict_shader_math=0x" + strictShaderMath
                + ",OffscreenRenderingMode=" + offscreenMode
                + ",VideoMemorySize=" + videoMemorySize
                + ",VideoPciDeviceID=" + (deviceID != null ? deviceID : "")
                + ",VideoPciVendorID=" + (vendorID != null ? vendorID : "")
                + ",renderer=" + renderer;
    }

    private static String configOrDefault(KeyValueSet config, KeyValueSet defaults, String key, String fallback) {
        String val = config != null ? config.get(key) : "";
        if (val != null && !val.trim().isEmpty()) return val.trim();
        String def = defaults.get(key);
        return def != null && !def.trim().isEmpty() ? def.trim() : fallback;
    }

    public static void setEnvVars(String gpuCardsJson, KeyValueSet config, EnvVars vars) {
        if (vars == null) return;
        KeyValueSet defaults = new KeyValueSet(DEFAULT_CONFIG);
        String gpuName = configOrDefault(config, defaults, "gpuName", "NVIDIA GeForce GTX 480");
        String deviceID = getDeviceIdFromGPUName(gpuCardsJson, gpuName);
        String explicitVendor = config != null ? config.get("vendorID") : "";
        String vendorID = "";
        if (explicitVendor != null && !explicitVendor.trim().isEmpty()) {
            vendorID = getVendorIdFromGPUName(gpuCardsJson, explicitVendor);
            if (vendorID.isEmpty()) vendorID = explicitVendor.trim();
        }
        if (vendorID.isEmpty()) {
            vendorID = getVendorIdFromGPUName(gpuCardsJson, gpuName);
        }
        vars.put("WINE_D3D_CONFIG", buildWineD3DConfig(config, deviceID, vendorID));
    }
}
