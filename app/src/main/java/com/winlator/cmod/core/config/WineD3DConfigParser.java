package com.winlator.cmod.core.config;

import android.content.Context;

import com.winlator.cmod.core.EnvVars;
import com.winlator.cmod.core.FileUtils;
import com.winlator.cmod.core.KeyValueSet;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

public final class WineD3DConfigParser {
    private WineD3DConfigParser() {}

    public static KeyValueSet parseConfig(Object config) {
        String data = config != null && !config.toString().isEmpty()
                ? config.toString()
                : DxvkConfigParser.getDefaultConfig();
        return new KeyValueSet(data);
    }

    public static String getDeviceIdFromGPUName(Context context, String gpuName) {
        return lookupGpuField(FileUtils.readString(context, "gpu_cards.json"), gpuName, "deviceID");
    }

    public static String getVendorIdFromGPUName(Context context, String gpuName) {
        return lookupGpuField(FileUtils.readString(context, "gpu_cards.json"), gpuName, "vendorID");
    }

    public static String lookupGpuField(String gpuCardsJson, String gpuName, String field) {
        if (gpuCardsJson == null || gpuCardsJson.isEmpty() || gpuName == null) return "";
        String value = "";
        try {
            JSONArray jsonArray = new JSONArray(gpuCardsJson);
            for (int i = 0; i < jsonArray.length(); i++) {
                JSONObject jobj = jsonArray.getJSONObject(i);
                if (jobj.getString("name").contains(gpuName)) {
                    value = jobj.getString(field);
                }
            }
        } catch (JSONException ignored) {
        }
        return value;
    }

    public static void setEnvVars(Context context, KeyValueSet config, EnvVars vars) {
        String deviceID = getDeviceIdFromGPUName(context, config.get("gpuName"));
        String vendorID = getVendorIdFromGPUName(context, config.get("vendorID"));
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
