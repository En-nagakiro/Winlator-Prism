package com.winlator.cmod.contentdialog;

import android.content.Context;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Spinner;

import com.winlator.cmod.R;
import com.winlator.cmod.container.Container;
import com.winlator.cmod.core.AppUtils;
import com.winlator.cmod.core.EnvVars;
import com.winlator.cmod.core.FileUtils;
import com.winlator.cmod.core.KeyValueSet;
import com.winlator.cmod.core.StringUtils;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;

public class WineD3DConfigDialog extends ContentDialog {
    public static String DEFAULT_CONFIG = Container.DEFAULT_DXWRAPPERCONFIG;
    public static String[] csmtValues = { "Enabled", "Disabled" };
    public static String[] strictShaderMathValues = { "Enabled", "Disabled" };
    public static String[] offscreenRenderingModeValues = { "fbo", "backbuffer" };
    public static String[] rendererValues = { "gl", "vulkan", "gdi" };
    private Context context;

    public WineD3DConfigDialog(View anchor) {
        super(anchor.getContext(), R.layout.wined3d_config_dialog);
        context = anchor.getContext();
        findViewById(R.id.FrameLayout).getLayoutParams().width = AppUtils.getPreferredDialogWidth(context);
        setIcon(R.drawable.icon_settings);
        setTitle("WineD3D " + context.getString(R.string.configuration));

        final Spinner sCSMT = findViewById(R.id.SCSMT);
        final Spinner sGPUName = findViewById(R.id.SGPUName);
        final Spinner sVideoMemorySize = findViewById(R.id.SVideoMemorySize);
        final Spinner sStrictShaderMath = findViewById(R.id.SStrictShaderMath);
        final Spinner sOffscreenRenderingMode = findViewById(R.id.SOffscreenRenderingMode);
        final Spinner sRenderer = findViewById(R.id.SRenderer);

        ArrayAdapter<String> csmtAdapter = new ArrayAdapter<>(context, android.R.layout.simple_spinner_dropdown_item, csmtValues);
        sCSMT.setAdapter(csmtAdapter);

        ArrayAdapter<String> ssmAdapter = new ArrayAdapter<>(context, android.R.layout.simple_spinner_dropdown_item, strictShaderMathValues);
        sStrictShaderMath.setAdapter(ssmAdapter);

        ArrayAdapter<String> ormAdapter = new ArrayAdapter<>(context, android.R.layout.simple_spinner_dropdown_item, offscreenRenderingModeValues);
        sOffscreenRenderingMode.setAdapter(ormAdapter);

        ArrayAdapter<String> rendererAdapter = new ArrayAdapter<>(context, android.R.layout.simple_spinner_dropdown_item, rendererValues);
        sRenderer.setAdapter(rendererAdapter);

        loadGPUNameSpinner(sGPUName);

        KeyValueSet config = parseConfig(anchor.getTag());

        sCSMT.setSelection(config.get("csmt").equals("3") ? 0 : 1);
        sStrictShaderMath.setSelection(config.get("strict_shader_math").equals("1") ? 0 : 1);
        AppUtils.setSpinnerSelectionFromValue(sOffscreenRenderingMode, config.get("OffscreenRenderingMode"));
        AppUtils.setSpinnerSelectionFromValue(sGPUName, config.get("gpuName"));
        AppUtils.setSpinnerSelectionFromValue(sRenderer, config.get("renderer"));
        AppUtils.setSpinnerSelectionFromNumber(sVideoMemorySize, config.get("videoMemorySize"));

        setOnConfirmCallback(() -> {
            config.put("csmt", sCSMT.getSelectedItem().toString().equals("Enabled") ? "3": "0");
            config.put("strict_shader_math", sStrictShaderMath.getSelectedItem().toString().equals("Enabled") ? "1" : "0");
            config.put("OffscreenRenderingMode", sOffscreenRenderingMode.getSelectedItem().toString());
            config.put("gpuName", sGPUName.getSelectedItem().toString());
            config.put("videoMemorySize", StringUtils.parseNumber(sVideoMemorySize.getSelectedItem().toString()));
            config.put("renderer", sRenderer.getSelectedItem().toString());
            anchor.setTag(config.toString());
        });

    }

    public static KeyValueSet parseConfig(Object config) {
        String data = config != null && !config.toString().isEmpty() ? config.toString() :  DEFAULT_CONFIG;
        return new KeyValueSet(data);
    }

    private void loadGPUNameSpinner(Spinner spinner)  {
        String gpuNameList = FileUtils.readString(context, "gpu_cards.json");
        ArrayList<String> entries = new ArrayList<>();

        try {
            JSONArray jarray = new JSONArray(gpuNameList);
            for (int i = 0; i < jarray.length(); i++) {
                JSONObject jobj = jarray.getJSONObject(i);
                String gpuName = jobj.getString("name");
                entries.add(gpuName);
            }
            ArrayAdapter<String> adapter = new ArrayAdapter<>(context, android.R.layout.simple_spinner_dropdown_item, entries);
            spinner.setAdapter(adapter);
        }
        catch (JSONException e) {
        }
    }

    public static String getDeviceIdFromGPUName(Context context, String gpuName) {
        String gpuNameList = FileUtils.readString(context, "gpu_cards.json");
        return resolveGpuFieldFromJson(gpuNameList, gpuName, "deviceID");
    }

    public static String getVendorIdFromGPUName(Context context, String gpuName) {
        String gpuNameList = FileUtils.readString(context, "gpu_cards.json");
        return resolveGpuFieldFromJson(gpuNameList, gpuName, "vendorID");
    }

    public static String resolveGpuFieldFromJson(String gpuCardsJson, String gpuName, String field) {
        if (gpuCardsJson == null || gpuCardsJson.isEmpty() || gpuName == null || gpuName.trim().isEmpty()) {
            return "";
        }
        String query = gpuName.trim();
        String partialMatch = "";
        try {
            JSONArray jsonArray = new JSONArray(gpuCardsJson);
            for (int i = 0; i < jsonArray.length(); i++) {
                JSONObject jobj = jsonArray.getJSONObject(i);
                String name = jobj.optString("name", "");
                if (name.equalsIgnoreCase(query)) {
                    return jobj.optString(field, "");
                }
                if (partialMatch.isEmpty() && name.contains(query)) {
                    partialMatch = jobj.optString(field, "");
                }
            }
        }
        catch (JSONException e) {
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

    public static void setEnvVars(Context context, KeyValueSet config, EnvVars vars) {
        KeyValueSet defaults = new KeyValueSet(DEFAULT_CONFIG);
        String gpuName = configOrDefault(config, defaults, "gpuName", "NVIDIA GeForce GTX 480");
        String deviceID = getDeviceIdFromGPUName(context, gpuName);
        String vendorID = getVendorIdFromGPUName(context, gpuName);
        vars.put("WINE_D3D_CONFIG", buildWineD3DConfig(config, deviceID, vendorID));
    }
}
