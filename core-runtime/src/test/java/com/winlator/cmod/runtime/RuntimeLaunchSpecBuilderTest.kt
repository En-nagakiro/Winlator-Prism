package com.winlator.cmod.runtime

import com.winlator.cmod.core.AudioOutputSettings
import com.winlator.cmod.core.DefaultVersion
import com.winlator.cmod.core.model.AudioConfig
import com.winlator.cmod.core.model.ContainerConfig
import com.winlator.cmod.core.model.ContainerJsonCodec
import com.winlator.cmod.core.model.DisplayConfig
import com.winlator.cmod.core.model.DisplayServer
import com.winlator.cmod.core.model.DriveMapping
import com.winlator.cmod.core.model.EmulatorConfig
import com.winlator.cmod.core.model.SurfaceFormat
import com.winlator.cmod.core.model.VideoConfig
import com.winlator.cmod.core.model.WineConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class RuntimeLaunchSpecBuilderTest {

    private fun baseSnapshot(
        isArm64EC: Boolean = true,
        isProton: Boolean = true,
        isXrandrCapable: Boolean = true,
        gpuRendererString: String? = "Adreno (TM) 650",
        subreaperPath: String? = "/data/app/lib/arm64/libsubreaper.so",
        existingHostLibs: Set<String> = setOf(
            "/data/user/0/com.winlator.prism/files/imagefs/usr/lib/libandroid-sysvshm.so",
            "/data/app/lib/arm64/libfusedircache.so",
            "/data/app/lib/arm64/libfakeinput.so",
            "/system/lib64/libjpeg.so",
            "/system_ext/lib64/libcrypto.so",
        ),
        box64PresetEnv: Map<String, String> = mapOf("BOX64_DYNAREC_BIGBLOCK" to "1"),
        fexcorePresetEnv: Map<String, String> = mapOf("FEX_TSOENABLED" to "1"),
        prefs: LaunchPreferencesSnapshot = LaunchPreferencesSnapshot(),
        appLocale: String = "zh_CN",
        wineCpuTopology: String = "",
        compatEnvOverrides: Map<String, String> = emptyMap(),
        guestCommandArgs: List<String> = listOf("wine", "explorer", "/desktop=shell,1280x720", "C:\\My Games\\Nine Sols.exe"),
    ): LaunchEnvironmentSnapshot = LaunchEnvironmentSnapshot(
        imageFsRoot = File("/data/user/0/com.winlator.prism/files/imagefs"),
        winePath = File("/data/user/0/com.winlator.prism/files/imagefs/opt/proton-11.0-7-arm64ec"),
        winePrefix = File("/data/user/0/com.winlator.prism/files/imagefs/home/xuser/.wine"),
        nativeLibDir = File("/data/app/lib/arm64"),
        isArm64EC = isArm64EC,
        isProton = isProton,
        isXrandrCapable = isXrandrCapable,
        gpuRendererString = gpuRendererString,
        primaryDns = "223.5.5.5",
        existingHostLibs = existingHostLibs,
        subreaperExecutablePath = subreaperPath,
        box64PresetEnv = box64PresetEnv,
        fexcorePresetEnv = fexcorePresetEnv,
        prefs = prefs,
        appLocale = appLocale,
        wineCpuTopology = wineCpuTopology,
        compatEnvOverrides = compatEnvOverrides,
        guestCommandArgs = guestCommandArgs,
    )

    @Test
    fun wineCpuTopologyIsAlsoExposedAsProtonCpuTopologyAndRespectsUserOverride() {
        val topology = "6:0,1,2,3,4,5"
        val spec = RuntimeLaunchSpecBuilder.build(
            ContainerConfig(id = 1),
            baseSnapshot(wineCpuTopology = topology),
        )
        assertEquals(topology, spec.env["WINE_CPU_TOPOLOGY"])
        assertEquals(topology, spec.env["PROTON_CPU_TOPOLOGY"])

        val overrideSpec = RuntimeLaunchSpecBuilder.build(
            ContainerConfig(id = 1, env = linkedMapOf("PROTON_CPU_TOPOLOGY" to "2:6,7")),
            baseSnapshot(wineCpuTopology = topology),
        )
        assertEquals(topology, overrideSpec.env["WINE_CPU_TOPOLOGY"])
        assertEquals("2:6,7", overrideSpec.env["PROTON_CPU_TOPOLOGY"])
    }

    @Test
    fun ldPreloadPlacesFuseDirCacheStrictlyBeforeFakeInputAndDeduplicates() {
        val cfg = ContainerConfig(
            id = 1,
            env = linkedMapOf(
                "LD_PRELOAD" to "/custom/user.so:/system/lib64/libjpeg.so",
                "MANGOHUD" to "1",
                "MANGOHUD_CONFIG" to "fps",
            ),
        )
        val spec = RuntimeLaunchSpecBuilder.build(cfg, baseSnapshot())

        val preload = spec.env.getValue("LD_PRELOAD").split(':')
        val sysvIdx = preload.indexOf("/data/user/0/com.winlator.prism/files/imagefs/usr/lib/libandroid-sysvshm.so")
        val fuseIdx = preload.indexOf("/data/user/0/com.winlator.prism/files/imagefs/usr/lib/libfusedircache.so")
        val fakeIdx = preload.indexOf("/data/user/0/com.winlator.prism/files/imagefs/usr/lib/libfakeinput.so")
        val jpegIdx = preload.indexOf("/system/lib64/libjpeg.so")
        val cryptoIdx = preload.indexOf("/system_ext/lib64/libcrypto.so")
        val userIdx = preload.indexOf("/custom/user.so")

        assertTrue("sysvshm must be first", sysvIdx == 0)
        assertTrue("libfusedircache must strictly precede libfakeinput", fuseIdx in 1 until fakeIdx)
        assertTrue("libjpeg after libfakeinput", fakeIdx < jpegIdx)
        assertTrue("libcrypto after libjpeg", jpegIdx < cryptoIdx)
        assertTrue("user LD_PRELOAD appended last", cryptoIdx < userIdx)
        assertEquals("duplicate libjpeg must be deduplicated", preload.size, preload.distinct().size)

        // MANGOHUD* must be stripped.
        assertFalse(spec.env.containsKey("MANGOHUD"))
        assertFalse(spec.env.containsKey("MANGOHUD_CONFIG"))

        // Preload staging plan copies both fusedircache and fakeinput atomically.
        assertEquals(2, spec.preloadStaging.size)
        assertEquals("libfusedircache.so", spec.preloadStaging[0].destination.name)
        assertTrue(spec.preloadStaging[0].atomic)
        assertEquals("libfakeinput.so", spec.preloadStaging[1].destination.name)
    }

    @Test
    fun prismFuseDirCacheZeroOmitsFuseDirCacheFromPreloadAndStaging() {
        val cfg = ContainerConfig(
            id = 1,
            env = mapOf("PRISM_FUSE_DIRCACHE" to "0"),
        )
        val spec = RuntimeLaunchSpecBuilder.build(cfg, baseSnapshot())

        val preload = spec.env.getValue("LD_PRELOAD")
        assertFalse(preload.contains("libfusedircache.so"))
        assertTrue(preload.contains("libfakeinput.so"))
        assertEquals(listOf("libfakeinput.so"), spec.preloadStaging.map { it.destination.name })
    }

    @Test
    fun maliForcesBox64Mmap32ZeroAndNonArm64Mmap32SetsDisablePlaced() {
        val cfg = ContainerConfig(id = 1)

        val maliSpec = RuntimeLaunchSpecBuilder.build(
            cfg,
            baseSnapshot(
                isArm64EC = false,
                gpuRendererString = "Mali-G78",
                box64PresetEnv = mapOf("BOX64_MMAP32" to "1"),
            ),
        )
        assertEquals("0", maliSpec.env["BOX64_MMAP32"])
        assertNull(maliSpec.env["WRAPPER_DISABLE_PLACED"])

        val adrenoNonArm64Spec = RuntimeLaunchSpecBuilder.build(
            cfg,
            baseSnapshot(
                isArm64EC = false,
                gpuRendererString = "Adreno (TM) 650",
                box64PresetEnv = mapOf("BOX64_MMAP32" to "1"),
            ),
        )
        assertEquals("1", adrenoNonArm64Spec.env["BOX64_MMAP32"])
        assertEquals("1", adrenoNonArm64Spec.env["WRAPPER_DISABLE_PLACED"])
        // Non-ARM64EC launches through box64 with structured argv preserving spaces in exe path.
        assertEquals("/data/app/lib/arm64/libsubreaper.so", adrenoNonArm64Spec.argv[0])
        assertEquals("/data/user/0/com.winlator.prism/files/imagefs/usr/bin/box64", adrenoNonArm64Spec.argv[1])
        assertEquals("C:\\My Games\\Nine Sols.exe", adrenoNonArm64Spec.argv.last())
    }

    @Test
    fun arm64ecSetsHoDllForceSsbsAndProtonOffscreenCheckWithoutLdd() {
        val fexCfg = ContainerConfig(
            id = 1,
            emulator = EmulatorConfig(emulator = "FEXCore", forceSsbs = true),
            env = mapOf("WINE_FORCE_SSBS" to "0"), // saved compat flag must win
        )
        val fexSpec = RuntimeLaunchSpecBuilder.build(fexCfg, baseSnapshot(isArm64EC = true, isProton = true))
        assertEquals("libwow64fex.dll", fexSpec.env["HODLL"])
        assertEquals("1", fexSpec.env["WINE_FORCE_SSBS"])
        assertEquals("100", fexSpec.env["WINE_OFFSCREEN_CHECK_MS"])
        assertEquals("1", fexSpec.env["BOX64_NOBANNER"])
        assertEquals("/data/user/0/com.winlator.prism/files/imagefs/home/xuser", fexSpec.env["HOME"])
        assertEquals("zh_CN.UTF-8", fexSpec.env["LC_ALL"])
        assertEquals("zh_CN.UTF-8", fexSpec.env["LANG"])
        assertEquals(
            listOf(
                "/data/app/lib/arm64/libsubreaper.so",
                "/data/user/0/com.winlator.prism/files/imagefs/opt/proton-11.0-7-arm64ec/bin/wine",
                "explorer",
                "/desktop=shell,1280x720",
                "C:\\My Games\\Nine Sols.exe",
            ),
            fexSpec.argv,
        )
        // Confirm zero ldd / checkDependencies spawn anywhere in argv or env.
        assertFalse(fexSpec.argv.any { it.contains("ldd") })

        val boxCfg = ContainerConfig(
            id = 1,
            emulator = EmulatorConfig(emulator = "Box64", forceSsbs = false),
            env = mapOf("WINE_OFFSCREEN_CHECK_MS" to "250"),
        )
        val boxSpec = RuntimeLaunchSpecBuilder.build(boxCfg, baseSnapshot(isArm64EC = true, isProton = true))
        assertEquals("wowbox64.dll", boxSpec.env["HODLL"])
        assertEquals("0", boxSpec.env["WINE_FORCE_SSBS"])
        assertEquals("250", boxSpec.env["WINE_OFFSCREEN_CHECK_MS"])
    }

    @Test
    fun displayXEnvSetsAndStripsVulkanLayersCleanly() {
        val enabledCfg = ContainerConfig(
            id = 1,
            display = DisplayConfig(
                useDisplayX = true,
                trueDisplayX = true,
                surfaceFormat = SurfaceFormat.RGBA8,
                displayXPresentMode = "mailbox",
                displayXDynamicRange = "hdr",
            ),
        )
        val enabledSpec = RuntimeLaunchSpecBuilder.build(enabledCfg, baseSnapshot())
        assertEquals("rgba8", enabledSpec.env["WRAPPER_SURFACE_FORMAT"])
        assertEquals("rgba8", enabledSpec.env["DISPLAYX_SURFACE_FORMAT"])
        assertEquals("mailbox", enabledSpec.env["DISPLAYX_PRESENT_MODE"])
        assertEquals(RuntimeLaunchSpecBuilder.DISPLAYX_VK_LAYER, enabledSpec.env["VK_INSTANCE_LAYERS"])
        assertEquals("1", enabledSpec.env["DXVK_HDR"])

        val disabledCfg = ContainerConfig(
            id = 1,
            display = DisplayConfig(
                useDisplayX = false,
                trueDisplayX = false,
                surfaceFormat = SurfaceFormat.BGRA8,
            ),
            env = mapOf(
                "VK_INSTANCE_LAYERS" to "VK_LAYER_OTHER:${RuntimeLaunchSpecBuilder.DISPLAYX_VK_LAYER}:VK_LAYER_SECOND",
            ),
        )
        val disabledSpec = RuntimeLaunchSpecBuilder.build(disabledCfg, baseSnapshot())
        assertEquals("bgra8", disabledSpec.env["WRAPPER_SURFACE_FORMAT"])
        assertNull(disabledSpec.env["DISPLAYX_SURFACE_FORMAT"])
        assertNull(disabledSpec.env["DISPLAYX_PRESENT_MODE"])
        assertEquals("VK_LAYER_OTHER:VK_LAYER_SECOND", disabledSpec.env["VK_INSTANCE_LAYERS"])
        assertNull(disabledSpec.env["DXVK_HDR"])
    }

    @Test
    fun videoAudioAndBatchedRegistryMutationsApplyCorrectly() {
        val cfg = ContainerConfig(
            id = 1,
            display = DisplayConfig(displayServer = DisplayServer.NATIVE_X11),
            audio = AudioConfig(
                driver = AudioConfig.PULSE_DRIVER,
                pulseLatencyMs = "45",
            ),
            video = VideoConfig(
                builtinDecoder = "ffmpeg",
                softwareDecoding = true,
            ),
            wine = WineConfig(lcAll = "ja_JP.UTF-8"),
            drives = listOf(DriveMapping('D', "/storage/emulated/0/Download")),
        )
        val spec = RuntimeLaunchSpecBuilder.build(cfg, baseSnapshot(isXrandrCapable = true))
        assertEquals("1", spec.env["WINE_USE_DMO"])
        assertEquals("1", spec.env["WINE_DO_NOT_CREATE_DXGI_DEVICE_MANAGER"])
        assertEquals("45", spec.env["PULSE_LATENCY_MSEC"])
        assertTrue(spec.env.getValue("PULSE_SERVER").endsWith("/usr/tmp/.sound/PS0"))
        assertEquals("ja_JP.UTF-8", spec.env["LC_ALL"])
        assertEquals(listOf("/storage/emulated/0/Download"), spec.bindingPaths)

        assertEquals(
            listOf(
                RegistryMutation.SetString(RuntimeLaunchSpecBuilder.WINE_DRIVERS_KEY, "Audio", "pulse"),
                RegistryMutation.SetString(RuntimeLaunchSpecBuilder.WINE_X11_DRIVER_KEY, "EmulateModelist", "Y"),
                RegistryMutation.SetString(RuntimeLaunchSpecBuilder.WINE_X11_DRIVER_KEY, "EmulateModeset", "Y"),
                RegistryMutation.SetString(RuntimeLaunchSpecBuilder.WINE_X11_DRIVER_KEY, "ClientSideWithRender", "N"),
            ),
            spec.registryOps,
        )

        // Verify batched registry application writes all mutations in a single open/close pass.
        val recorded = ArrayList<String>()
        var closedCount = 0
        val sink = object : RuntimeLaunchSpecBuilder.RegistryEditorSink {
            override fun setStringValue(key: String, name: String, value: String) {
                recorded.add("SET:$key:$name=$value")
            }

            override fun removeValue(key: String, name: String) {
                recorded.add("DEL:$key:$name")
            }

            override fun close() {
                closedCount++
            }
        }
        RuntimeLaunchSpecBuilder.applyRegistryMutations(sink, spec.registryOps)
        assertEquals(1, closedCount)
        assertEquals(
            listOf(
                "SET:${RuntimeLaunchSpecBuilder.WINE_DRIVERS_KEY}:Audio=pulse",
                "SET:${RuntimeLaunchSpecBuilder.WINE_X11_DRIVER_KEY}:EmulateModelist=Y",
                "SET:${RuntimeLaunchSpecBuilder.WINE_X11_DRIVER_KEY}:EmulateModeset=Y",
                "SET:${RuntimeLaunchSpecBuilder.WINE_X11_DRIVER_KEY}:ClientSideWithRender=N",
            ),
            recorded,
        )

        // Non-XRandR + ALSA removes EmulateModelist/EmulateModeset and sets Audio=alsa.
        val alsaCfg = cfg.copy(
            audio = AudioConfig(
                driver = AudioConfig.DEFAULT_DRIVER,
                alsaAudioApi = AudioOutputSettings.OPENSL_ES,
                alsaBufferSize = "2048",
            ),
            video = VideoConfig(builtinDecoder = "gstreamer", softwareDecoding = false),
        )
        val alsaSpec = RuntimeLaunchSpecBuilder.build(alsaCfg, baseSnapshot(isXrandrCapable = false))
        assertEquals("1", alsaSpec.env["ALSA_USE_SLES"])
        assertEquals("2048", alsaSpec.env["ALSA_BUFFER_SIZE"])
        assertNull(alsaSpec.env["WINE_USE_DMO"])
        assertNull(alsaSpec.env["WINE_DO_NOT_CREATE_DXGI_DEVICE_MANAGER"])
        assertTrue(alsaSpec.registryOps.contains(RegistryMutation.SetString(RuntimeLaunchSpecBuilder.WINE_DRIVERS_KEY, "Audio", "alsa")))
        assertTrue(alsaSpec.registryOps.contains(RegistryMutation.RemoveValue(RuntimeLaunchSpecBuilder.WINE_X11_DRIVER_KEY, "EmulateModelist")))
        assertTrue(alsaSpec.registryOps.contains(RegistryMutation.RemoveValue(RuntimeLaunchSpecBuilder.WINE_X11_DRIVER_KEY, "EmulateModeset")))
    }

    @Test
    fun omittedBox64VersionResolvesToWowBox64OnArm64ECAndBox64OnNonArm64EC() {
        val decodedOmitted = ContainerJsonCodec.decode("""{"id": 2, "name": "OmittedBox64", "emulator": "FEXCore"}""")
        assertEquals("", decodedOmitted.emulator.box64Version)

        // ARM64EC: omitted box64Version must resolve to DefaultVersion.WOWBOX64 (0.4.2), NOT 0.4.5.
        val arm64Spec = RuntimeLaunchSpecBuilder.build(decodedOmitted, baseSnapshot(isArm64EC = true))
        val wowboxOp = arm64Spec.runtimeArchives.first { it.kind == RuntimeAssetOp.Kind.WOWBOX64 }
        assertEquals(DefaultVersion.WOWBOX64, wowboxOp.version)
        assertEquals("wowbox64/wowbox64-${DefaultVersion.WOWBOX64}.tzst", wowboxOp.bundledAsset)
        assertTrue(wowboxOp.destination.path.replace('\\', '/').endsWith("/drive_c/windows/system32"))

        val fexOp = arm64Spec.runtimeArchives.first { it.kind == RuntimeAssetOp.Kind.FEXCORE }
        assertEquals(DefaultVersion.FEXCORE, fexOp.version)
        assertEquals("fexcore/fexcore-${DefaultVersion.FEXCORE}.tzst", fexOp.bundledAsset)
        assertEquals(baseSnapshot().imageFsRoot, fexOp.destination)

        // Non-ARM64EC: omitted box64Version must resolve to DefaultVersion.BOX64 (0.4.5).
        val nonArm64Spec = RuntimeLaunchSpecBuilder.build(decodedOmitted, baseSnapshot(isArm64EC = false))
        assertEquals(1, nonArm64Spec.runtimeArchives.size)
        val boxOp = nonArm64Spec.runtimeArchives.single()
        assertEquals(RuntimeAssetOp.Kind.BOX64, boxOp.kind)
        assertEquals(DefaultVersion.BOX64, boxOp.version)
        assertEquals("box64/box64-${DefaultVersion.BOX64}.tzst", boxOp.bundledAsset)
        assertEquals(baseSnapshot().imageFsRoot, boxOp.destination)

        // Default ContainerConfig() behaves identically to omitted JSON.
        val defaultArm64Spec = RuntimeLaunchSpecBuilder.build(ContainerConfig(id = 3), baseSnapshot(isArm64EC = true))
        assertEquals(
            "wowbox64/wowbox64-${DefaultVersion.WOWBOX64}.tzst",
            defaultArm64Spec.runtimeArchives.first { it.kind == RuntimeAssetOp.Kind.WOWBOX64 }.bundledAsset,
        )
    }

    @Test
    fun armMaliAndImmortalisForceBox64Mmap32Zero() {
        val cfg = ContainerConfig(id = 4)

        val maliSpec = RuntimeLaunchSpecBuilder.build(cfg, baseSnapshot(gpuRendererString = "Mali-G715"))
        assertEquals("0", maliSpec.env["BOX64_MMAP32"])

        val immortalisSpec = RuntimeLaunchSpecBuilder.build(cfg, baseSnapshot(gpuRendererString = "Immortalis-G720 MC12"))
        assertEquals("0", immortalisSpec.env["BOX64_MMAP32"])

        val adrenoSpec = RuntimeLaunchSpecBuilder.build(cfg, baseSnapshot(gpuRendererString = "Adreno (TM) 830"))
        assertNull(adrenoSpec.env["BOX64_MMAP32"])

        val xclipseSpec = RuntimeLaunchSpecBuilder.build(cfg, baseSnapshot(gpuRendererString = "Samsung Xclipse 940"))
        assertNull(xclipseSpec.env["BOX64_MMAP32"])
    }

    @Test
    fun mergesCompositeEnvKeysAppliesAdaptiveTurnipSysmemAndStripsNonSamsungUbwc() {
        val cfg = ContainerConfig(
            id = 5,
            env = linkedMapOf(
                "DXVK_CONFIG" to "dxvk.numCompilerThreads=4",
                "WINEDLLOVERRIDES" to "d3dx9_43=n,b",
                "MESA_VK_WSI_DEBUG" to "sw",
                "VKD3D_CONFIG" to "nodxr",
                "FD_DEV_FEATURES" to "other_flag=1:enable_tp_ubwc_flag_hint=1:foo=0",
            ),
        )
        val snap = baseSnapshot(
            gpuRendererString = "Adreno (TM) 830",
            compatEnvOverrides = linkedMapOf(
                "DXVK_CONFIG" to "dxgi.maxFrameRate=60;d3d9.maxFrameRate=60",
                "WINEDLLOVERRIDES" to "icu=n",
                "MESA_VK_WSI_DEBUG" to "forcesync",
                "VKD3D_CONFIG" to "single_queue,nodxr",
            ),
        ).copy(
            deviceManufacturer = "Xiaomi",
            activeGraphicsDriverVersion = "Turnip_v27.0.0-R3",
        )

        val spec = RuntimeLaunchSpecBuilder.build(cfg, snap)
        assertEquals("dxvk.numCompilerThreads=4;dxgi.maxFrameRate=60;d3d9.maxFrameRate=60", spec.env["DXVK_CONFIG"])
        assertEquals("d3dx9_43=n,b;icu=n", spec.env["WINEDLLOVERRIDES"])
        assertEquals("sw,forcesync", spec.env["MESA_VK_WSI_DEBUG"])
        assertEquals("nodxr,single_queue", spec.env["VKD3D_CONFIG"])
        assertEquals("sysmem", spec.env["TU_DEBUG"])
        assertEquals("other_flag=1:foo=0", spec.env["FD_DEV_FEATURES"])

        // Samsung preserves enable_tp_ubwc_flag_hint=1; Adreno 840 keeps GMEM (no sysmem).
        val samsungSpec = RuntimeLaunchSpecBuilder.build(
            cfg,
            snap.copy(
                gpuRendererString = "Adreno (TM) 840",
                deviceManufacturer = "samsung",
            ),
        )
        assertNull(samsungSpec.env["TU_DEBUG"])
        assertEquals("other_flag=1:enable_tp_ubwc_flag_hint=1:foo=0", samsungSpec.env["FD_DEV_FEATURES"])
    }
}
