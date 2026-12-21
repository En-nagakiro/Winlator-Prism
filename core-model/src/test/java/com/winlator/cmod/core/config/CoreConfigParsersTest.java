package com.winlator.cmod.core.config;

import com.winlator.cmod.core.EnvVars;
import com.winlator.cmod.core.KeyValueSet;

import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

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
        assertEquals("3.2.1", defaultCfg.get("version"));
        assertEquals("60", defaultCfg.get("framerate"));

        KeyValueSet custom = DxvkConfigParser.parseConfig(
                "version=2.3.1,framerate=45,maxFrameLatency=1,async=1,asyncCache=1,vkd3dVersion=2.14.1,vkd3dLevel=12_0");
        EnvVars env = new EnvVars();
        DxvkConfigParser.setEnvVars("/tmp/cache", custom, env);
        assertEquals("45", env.get("DXVK_FRAME_RATE"));
        assertEquals("45", env.get("VKD3D_FRAME_RATE"));
        assertEquals("dxgi.maxFrameRate=45;d3d9.maxFrameRate=45;dxgi.maxFrameLatency=1", env.get("DXVK_CONFIG"));
        assertEquals("1", env.get("DXVK_ASYNC"));
        assertEquals("1", env.get("DXVK_GPLASYNCCACHE"));
        assertEquals("12_0", env.get("VKD3D_FEATURE_LEVEL"));
        assertEquals("/tmp/cache", env.get("DXVK_STATE_CACHE_PATH"));
        assertTrue(DxvkConfigParser.supportsVkd3dFrameRate("2.14.1"));
        assertFalse(DxvkConfigParser.supportsVkd3dFrameRate("2.8"));
    }

    @Test
    public void dxvkManagedConfigWritesVramCapsAndRespectsUserConfigFile() throws Exception {
        HashMap<String, String> graphicsConfig = new HashMap<>();
        graphicsConfig.put("maxDeviceMemory", "0");
        assertEquals("", DxvkConfigParser.buildManagedDxvkConf(graphicsConfig));

        graphicsConfig.put("maxDeviceMemory", "4096");
        String content = DxvkConfigParser.buildManagedDxvkConf(graphicsConfig);
        assertTrue(content.contains("dxgi.maxDeviceMemory = 4096"));
        assertTrue(content.contains("dxgi.maxSharedMemory = 4096"));

        graphicsConfig.put("maxSharedMemory", "2048");
        content = DxvkConfigParser.buildManagedDxvkConf(graphicsConfig);
        assertTrue(content.contains("dxgi.maxSharedMemory = 2048"));

        File tempRoot = Files.createTempDirectory("prism-dxvk-config").toFile();
        try {
            EnvVars env = new EnvVars();
            assertTrue(DxvkConfigParser.applyManagedConfig(tempRoot, graphicsConfig, env));
            File confFile = new File(tempRoot, DxvkConfigParser.MANAGED_CONFIG_DIR_RELATIVE
                    + "/" + DxvkConfigParser.MANAGED_CONFIG_FILE_NAME);
            assertTrue(confFile.isFile());
            assertTrue(new String(Files.readAllBytes(confFile.toPath()), StandardCharsets.UTF_8)
                    .contains("dxgi.maxDeviceMemory = 4096"));
            assertEquals(DxvkConfigParser.MANAGED_CONFIG_WINDOWS_PATH, env.get("DXVK_CONFIG_FILE"));

            // Existing user DXVK_CONFIG_FILE is preserved.
            EnvVars userEnv = new EnvVars();
            userEnv.put("DXVK_CONFIG_FILE", "D:\\Games\\custom.conf");
            assertFalse(DxvkConfigParser.applyManagedConfig(tempRoot, graphicsConfig, userEnv));
            assertEquals("D:\\Games\\custom.conf", userEnv.get("DXVK_CONFIG_FILE"));

            // No VRAM cap -> no managed file / env var.
            HashMap<String, String> noCap = new HashMap<>();
            noCap.put("maxDeviceMemory", "0");
            EnvVars noCapEnv = new EnvVars();
            assertFalse(DxvkConfigParser.applyManagedConfig(tempRoot, noCap, noCapEnv));
            assertEquals("", noCapEnv.get("DXVK_CONFIG_FILE"));

            File stateCacheBase = Files.createTempDirectory("prism-dxvk-cache").toFile();
            try {
                String stateCachePath = DxvkConfigParser.prepareDxvkStateCachePath(stateCacheBase);
                File stateCacheDir = new File(stateCachePath);
                assertTrue(stateCacheDir.isDirectory());
                assertEquals(DxvkConfigParser.DXVK_STATE_CACHE_DIR_NAME, stateCacheDir.getName());
            } finally {
                File stateCacheDir = new File(stateCacheBase, DxvkConfigParser.DXVK_STATE_CACHE_DIR_NAME);
                if (stateCacheDir.isDirectory()) {
                    for (File f : stateCacheDir.listFiles()) f.delete();
                    stateCacheDir.delete();
                }
                stateCacheBase.delete();
            }
        } finally {
            File configDir = new File(tempRoot, DxvkConfigParser.MANAGED_CONFIG_DIR_RELATIVE);
            File configFile = new File(configDir, DxvkConfigParser.MANAGED_CONFIG_FILE_NAME);
            if (configFile.isFile()) configFile.delete();
            if (configDir.isDirectory()) configDir.delete();
            // Delete empty parent directories up to tempRoot.
            File p = configDir.getParentFile();
            while (p != null && !p.equals(tempRoot) && p.delete()) p = p.getParentFile();
            tempRoot.delete();
        }
    }

    @Test
    public void wineD3dLookupReadsGpuIds() {
        String json = "[{\"name\":\"NVIDIA GeForce GTX 480\",\"vendorID\":\"10de\",\"deviceID\":\"06c0\"}]";
        assertEquals("06c0", WineD3DConfigParser.lookupGpuField(json, "GTX 480", "deviceID"));
        assertEquals("10de", WineD3DConfigParser.lookupGpuField(json, "GTX 480", "vendorID"));
        assertEquals("", WineD3DConfigParser.lookupGpuField(json, "Missing GPU", "deviceID"));
    }

    @Test
    public void wineD3dSetEnvVarsResolvesVendorIdFromGpuNameAndPreservesExplicitVendorOverride() {
        String json = "["
                + "{\"name\":\"NVIDIA GeForce GTX 480\",\"vendorID\":\"10de\",\"deviceID\":\"06c0\"},"
                + "{\"name\":\"AMD Radeon RX 6800\",\"vendorID\":\"1002\",\"deviceID\":\"73bf\"}"
                + "]";

        // Standard config without explicit vendorID resolves both deviceID and vendorID from gpuName.
        KeyValueSet standard = DxvkConfigParser.parseConfig(
                "csmt=3,strict_shader_math=1,OffscreenRenderingMode=fbo,videoMemorySize=2048,"
                        + "gpuName=NVIDIA GeForce GTX 480,renderer=gl");
        EnvVars env1 = new EnvVars();
        WineD3DConfigParser.setEnvVars(json, standard, env1);
        assertEquals(
                "csmt=0x3,strict_shader_math=0x1,OffscreenRenderingMode=fbo,VideoMemorySize=2048,"
                        + "VideoPciDeviceID=06c0,VideoPciVendorID=10de,renderer=gl",
                env1.get("WINE_D3D_CONFIG"));

        // Legacy explicit vendorID holding a GPU name substring still resolves via gpu_cards.json.
        KeyValueSet namedVendor = new KeyValueSet(standard.toString());
        namedVendor.put("vendorID", "RX 6800");
        EnvVars env2 = new EnvVars();
        WineD3DConfigParser.setEnvVars(json, namedVendor, env2);
        assertTrue(env2.get("WINE_D3D_CONFIG").contains("VideoPciDeviceID=06c0,VideoPciVendorID=1002"));

        // Explicit raw PCI vendor hex ID passes through verbatim.
        KeyValueSet hexVendor = new KeyValueSet(standard.toString());
        hexVendor.put("vendorID", "8086");
        EnvVars env3 = new EnvVars();
        WineD3DConfigParser.setEnvVars(json, hexVendor, env3);
        assertTrue(env3.get("WINE_D3D_CONFIG").contains("VideoPciDeviceID=06c0,VideoPciVendorID=8086"));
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
