package com.winlator.cmod.core.config;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.winlator.cmod.core.EnvVars;
import com.winlator.cmod.core.KeyValueSet;

public final class WineD3DConfigParser {
    private WineD3DConfigParser() {}

    public static KeyValueSet parseConfig(Object config) {
        return parseConfig(config, DxvkConfigParser.getDefaultConfig());
    }

    public static KeyValueSet parseConfig(Object config, String defaultConfig) {
        String data = config != null && !config.toString().isEmpty() ? config.toString() : defaultConfig;
        return new KeyValueSet(data);
    }

    public static String getDeviceIdFromGPUName(String gpuCardsJson, String gpuName) {
        return lookupGpuField(gpuCardsJson, gpuName, "deviceID");
    }

    public static String getVendorIdFromGPUName(String gpuCardsJson, String gpuName) {
        return lookupGpuField(gpuCardsJson, gpuName, "vendorID");
    }

    public static String lookupGpuField(String gpuCardsJson, String gpuName, String field) {
        if (gpuCardsJson == null || gpuCardsJson.isEmpty() || gpuName == null) return "";
        String value = "";
        try {
            JsonElement root = JsonParser.parseString(gpuCardsJson);
            if (!root.isJsonArray()) return "";
            JsonArray jsonArray = root.getAsJsonArray();
            for (JsonElement element : jsonArray) {
                if (!element.isJsonObject()) continue;
                JsonObject jobj = element.getAsJsonObject();
                if (jobj.has("name") && !jobj.get("name").isJsonNull()
                        && jobj.get("name").getAsString().contains(gpuName)
                        && jobj.has(field) && !jobj.get(field).isJsonNull()) {
                    value = jobj.get(field).getAsString();
                }
            }
        } catch (Exception ignored) {
        }
        return value;
    }

    public static void setEnvVars(String gpuCardsJson, KeyValueSet config, EnvVars vars) {
        String gpuName = config.get("gpuName");
        String deviceID = getDeviceIdFromGPUName(gpuCardsJson, gpuName);
        String explicitVendor = config.get("vendorID");
        String vendorID = "";
        if (!explicitVendor.isEmpty()) {
            vendorID = getVendorIdFromGPUName(gpuCardsJson, explicitVendor);
            if (vendorID.isEmpty()) vendorID = explicitVendor;
        }
        if (vendorID.isEmpty()) {
            vendorID = getVendorIdFromGPUName(gpuCardsJson, gpuName);
        }
        String wined3dConfig = "csmt=0x" + config.get("csmt")
                + ",strict_shader_math=0x" + config.get("strict_shader_math")
                + ",OffscreenRenderingMode=" + config.get("OffscreenRenderingMode")
                + ",VideoMemorySize=" + config.get("videoMemorySize")
                + ",VideoPciDeviceID=" + deviceID
                + ",VideoPciVendorID=" + vendorID
                + ",renderer=" + config.get("renderer");
        vars.put("WINE_D3D_CONFIG", wined3dConfig);
    }
}
