package com.winlator.cmod.core.config;

import com.winlator.cmod.core.EnvVars;
import com.winlator.cmod.core.KeyValueSet;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.util.HashMap;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

@RunWith(RobolectricTestRunner.class)
public class CoreConfigParsersTest {

    @Test
    public void graphicsDriverConfigRoundTripsAndHandlesEmptyValues() {
        String raw = "vulkanVersion=1.3;version=turnip-26.0.0;blacklistedExtensions=;maxDeviceMemory=4096";
        HashMap<String, String> parsed = GraphicsDriverConfigParser.parseGraphicsDriverConfig(raw);
        assertEquals("1.3", parsed.get("vulkanVersion"));
        assertEquals("turnip-26.0.0", parsed.get("version"));
        assertEquals("", parsed.get("blacklistedExtensions"));
        assertEquals("4096", parsed.get("maxDeviceMemory"));
        assertEquals("turnip-26.0.0", GraphicsDriverConfigParser.getVersion(raw));
        assertEquals("", GraphicsDriverConfigParser.getExtensionsBlacklist(raw));

        parsed.put("version", "turnip-27.0.0");
        String serialized = GraphicsDriverConfigParser.toGraphicsDriverConfig(parsed);
        assertEquals("turnip-27.0.0", GraphicsDriverConfigParser.getVersion(serialized));
        assertEquals("4096", GraphicsDriverConfigParser.parseGraphicsDriverConfig(serialized).get("maxDeviceMemory"));
        assertNull(GraphicsDriverConfigParser.getVersion(""));
    }

    @Test
    public void dxvkConfigParserAppliesExpectedEnvVars() {
        KeyValueSet defaultCfg = DxvkConfigParser.parseConfig("");
        assertFalse(defaultCfg.get("version").isEmpty());
        assertEquals("60", defaultCfg.get("framerate"));

        KeyValueSet custom = DxvkConfigParser.parseConfig(
                "version=2.3.1,framerate=45,maxFrameLatency=1,async=1,asyncCache=1,vkd3dLevel=12_0");
        EnvVars env = new EnvVars();
        DxvkConfigParser.setEnvVars("/tmp/cache", custom, env);
        assertEquals("45", env.get("DXVK_FRAME_RATE"));
        assertEquals("dxgi.maxFrameRate = 45; d3d9.maxFrameRate = 45; dxgi.maxFrameLatency = 1", env.get("DXVK_CONFIG"));
        assertEquals("1", env.get("DXVK_ASYNC"));
        assertEquals("1", env.get("DXVK_GPLASYNCCACHE"));
        assertEquals("12_0", env.get("VKD3D_FEATURE_LEVEL"));
        assertEquals("/tmp/cache", env.get("DXVK_STATE_CACHE_PATH"));
    }

    @Test
    public void wineD3dLookupReadsGpuIds() {
        String json = "[{\"name\":\"NVIDIA GeForce GTX 480\",\"vendorID\":\"10de\",\"deviceID\":\"06c0\"}]";
        assertEquals("06c0", WineD3DConfigParser.lookupGpuField(json, "GTX 480", "deviceID"));
        assertEquals("10de", WineD3DConfigParser.lookupGpuField(json, "GTX 480", "vendorID"));
        assertEquals("", WineD3DConfigParser.lookupGpuField(json, "Missing GPU", "deviceID"));
    }

    @Test
    public void rendererOptionsMapsPresentMode() {
        assertEquals(1, RendererOptionsConfig.toVkPresentMode("mailbox"));
        assertEquals(2, RendererOptionsConfig.toVkPresentMode("fifo"));
        assertEquals(2, RendererOptionsConfig.toVkPresentMode(null));
    }

    @Test
    public void driverRepoConfigFiltersDeprecatedReposAndRespectsLimit() {
        List<DriverRepo> defaults = DriverRepoConfig.parseDriverReposJson("", 0);
        assertEquals(2, defaults.size());
        assertEquals(1, DriverRepoConfig.parseDriverReposJson("", 1).size());

        String customJson = "["
                + "{\"name\":\"Kimchi Turnip\",\"url\":\"https://api.github.com/repos/K11MCH1/AdrenoToolsDrivers/releases\"},"
                + "{\"name\":\"Weab-Chan\",\"url\":\"https://api.github.com/repos/Weab-chan/freedreno_turnip-CI/releases\"},"
                + "{\"name\":\"Custom Turnip\",\"url\":\"https://example.com/releases\"}"
                + "]";
        List<DriverRepo> filtered = DriverRepoConfig.parseDriverReposJson(customJson, 0);
        assertEquals(1, filtered.size());
        assertTrue("Custom Turnip".equals(filtered.get(0).name));
    }
}
