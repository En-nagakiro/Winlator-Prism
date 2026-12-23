package com.winlator.cmod.core

import com.winlator.cmod.contents.AdrenotoolsManager
import com.winlator.cmod.contents.ContentProfile
import com.winlator.cmod.contents.ContentsManager
import com.winlator.cmod.contents.RemoteDriverCatalog
import com.winlator.cmod.ui.report.DriverMode
import com.winlator.cmod.ui.report.PrismComponentQuickInstaller
import com.winlator.cmod.ui.report.PrismGamePresets
import com.winlator.cmod.ui.report.SocTier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class PrismComponentQuickInstallerTest {

    private val realContentsJson = """
        [
          {"type":"DXVK","verName":"1.10.3-async","verCode":1,"remoteUrl":"https://github.com/StevenMXZ/Winlator-Contents/raw/refs/heads/main/DXVK/dxvk-1.10.3-async.wcp"},
          {"type":"DXVK","verName":"11.1-sarek-async","verCode":1,"remoteUrl":"https://github.com/StevenMXZ/Winlator-Contents/raw/refs/heads/main/DXVK/dxvk-11.1-sarek-async.wcp"},
          {"type":"DXVK","verName":"1.12.0-sarek","verCode":1,"remoteUrl":"https://github.com/StevenMXZ/Winlator-Contents/raw/refs/heads/main/DXVK/dxvk-sarek-1.12.0.wcp"},
          {"type":"DXVK","verName":"2.3.1-gplasync","verCode":1,"remoteUrl":"https://github.com/StevenMXZ/Winlator-Contents/raw/refs/heads/main/DXVK/dxvk-2.3.1-gplasync.wcp"},
          {"type":"DXVK","verName":"2.4.1-arm64ec-gplasync","verCode":1,"remoteUrl":"https://github.com/StevenMXZ/Winlator-Contents/raw/refs/heads/main/DXVK/dxvk-2.4.1-arm64ec-gplasync.wcp"},
          {"type":"DXVK","verName":"2.6.2-arm64ec-gplasync","verCode":0,"remoteUrl":"https://github.com/StevenMXZ/Winlator-Contents/raw/refs/heads/main/DXVK/dxvk-2.6.2-arm64ec-gplasync.wcp"},
          {"type":"DXVK","verName":"2.7.1-gplasync","verCode":1,"remoteUrl":"https://github.com/StevenMXZ/Winlator-Contents/raw/refs/heads/main/DXVK/dxvk-2.7.1-gplasync.wcp"},
          {"type":"DXVK","verName":"2.7.1-arm64ec-gplasync-fix-leegao","verCode":1,"remoteUrl":"https://github.com/StevenMXZ/Winlator-Contents/raw/refs/heads/main/DXVK/dxvk-2.7.1-arm64ec-gplasync-fix-leegao.wcp"},
          {"type":"DXVK","verName":"3.1-a6xx","verCode":1,"remoteUrl":"https://github.com/StevenMXZ/Winlator-Contents/raw/refs/heads/main/DXVK/dxvk-3.1-a6xx.wcp"},
          {"type":"DXVK","verName":"3.1-arm64ec-gplasync","verCode":1,"remoteUrl":"https://github.com/StevenMXZ/Winlator-Contents/raw/refs/heads/main/DXVK/dxvk-gplasync-arm64ec-3.1.1-1.wcp"},
          {"type":"DXVK","verName":"3.2.1-arm64ec","verCode":1,"remoteUrl":"https://github.com/StevenMXZ/Winlator-Contents/raw/refs/heads/main/DXVK/dxvk-3.2.1-arm64ec.wcp"},
          {"type":"VKD3D","verName":"2.12-proton","verCode":1,"remoteUrl":"https://github.com/StevenMXZ/Winlator-Contents/raw/refs/heads/main/VKD3D/vkd3d-proton-2.12.wcp"},
          {"type":"VKD3D","verName":"2.14.1-arm64ec","verCode":0,"remoteUrl":"https://github.com/StevenMXZ/Winlator-Contents/raw/refs/heads/main/VKD3D/vkd3d-2.14.1-arm64ec.wcp"},
          {"type":"VKD3D","verName":"proton-3.0a.wcp","verCode":0,"remoteUrl":"https://github.com/StevenMXZ/Winlator-Contents/raw/refs/heads/main/VKD3D/vkd3d-proton-3.0a.wcp"},
          {"type":"VKD3D","verName":"arm64ec-3.0a.wcp","verCode":0,"remoteUrl":"https://github.com/StevenMXZ/Winlator-Contents/raw/refs/heads/main/VKD3D/vkd3d-arm64ec-3.0a.wcp"},
          {"type":"VKD3D","verName":"proton-3.0b-2763dd2","verCode":0,"remoteUrl":"https://github.com/StevenMXZ/Winlator-Contents/raw/refs/heads/main/VKD3D/vkd3d-proton-3.0b-2763dd2.wcp"},
          {"type":"VKD3D","verName":"3.0.1-gamesir","verCode":0,"remoteUrl":"https://github.com/StevenMXZ/Winlator-Contents/raw/refs/heads/main/VKD3D/vkd3d-3.0.1-Gamesir.wcp"}
        ]
    """.trimIndent()

    private val realDriverEntries = listOf(
        RemoteDriverCatalog.Entry(
            "StevenMXZ Turnip Drivers",
            "Qualcomm driver v891.17",
            "https://github.com/StevenMXZ/freedreno_turnip-CI/releases/download/v891.17/v891.17.zip"
        ),
        RemoteDriverCatalog.Entry(
            "StevenMXZ Turnip Drivers",
            "Qualcomm driver v886.6",
            "https://github.com/StevenMXZ/freedreno_turnip-CI/releases/download/v886.6/v886.6.zip"
        ),
        RemoteDriverCatalog.Entry(
            "StevenMXZ Turnip Drivers",
            "Qualcomm Driver v863.1",
            "https://github.com/StevenMXZ/freedreno_turnip-CI/releases/download/v863.1_a7xx/v863.1.zip"
        ),
        RemoteDriverCatalog.Entry(
            "StevenMXZ Turnip Drivers",
            "Turnip v27.0.0-R4",
            "https://github.com/StevenMXZ/freedreno_turnip-CI/releases/download/v27-r4/Turnip_v27.0.0-R4.zip"
        ),
        RemoteDriverCatalog.Entry(
            "StevenMXZ Turnip Drivers",
            "Turnip v27.0.0-R4 Unified",
            "https://github.com/StevenMXZ/freedreno_turnip-CI/releases/download/v27-r4/Turnip_v27.0.0-R4-Unified.zip"
        ),
        RemoteDriverCatalog.Entry(
            "StevenMXZ Turnip Drivers",
            "Turnip v27.0.0-R4 OneUI",
            "https://github.com/StevenMXZ/freedreno_turnip-CI/releases/download/v27-r4/Turnip_v27.0.0-R4-Oneui.zip"
        ),
        RemoteDriverCatalog.Entry(
            "StevenMXZ Turnip Drivers",
            "Turnip v27.0.0-R4 Patch",
            "https://github.com/StevenMXZ/freedreno_turnip-CI/releases/download/v27.0.0-R4-patch/Turnip_v27.0.0-R4-patch.zip"
        ),
        RemoteDriverCatalog.Entry(
            "StevenMXZ Turnip Drivers",
            "Turnip Gen8 V41",
            "https://github.com/StevenMXZ/freedreno_turnip-CI/releases/download/v27-r4/Turnip_Gen8_V41.zip"
        ),
        RemoteDriverCatalog.Entry(
            "StevenMXZ Turnip Drivers",
            "Turnip Gen8 V41 Patched",
            "https://github.com/StevenMXZ/freedreno_turnip-CI/releases/download/v27-r4/Turnip_Gen8_V41_patched.zip"
        ),
        RemoteDriverCatalog.Entry(
            "StevenMXZ Turnip Drivers",
            "Turnip v27.0.0-R3",
            "https://github.com/StevenMXZ/freedreno_turnip-CI/releases/download/v40/Turnip_v27.0.0-R3.zip"
        ),
        RemoteDriverCatalog.Entry(
            "StevenMXZ Turnip Drivers",
            "Turnip_Gen8_V39",
            "https://github.com/StevenMXZ/freedreno_turnip-CI/releases/download/v39/Turnip_Gen8_V39.zip"
        ),
        RemoteDriverCatalog.Entry(
            "StevenMXZ Turnip Drivers",
            "Turnip_Gen8_V39_Patched",
            "https://github.com/StevenMXZ/freedreno_turnip-CI/releases/download/v39/Turnip_Gen8_V39_Patched.zip"
        ),
        RemoteDriverCatalog.Entry(
            "StevenMXZ Turnip Drivers",
            "Turnip_v27.0.0-R2-Oneui",
            "https://github.com/StevenMXZ/freedreno_turnip-CI/releases/download/v39/Turnip_v27.0.0-R2-Oneui.zip"
        ),
        RemoteDriverCatalog.Entry(
            "StevenMXZ Turnip Drivers",
            "Turnip_v27.0.0-R2",
            "https://github.com/StevenMXZ/freedreno_turnip-CI/releases/download/v39/Turnip_v27.0.0-R2.zip"
        ),
        RemoteDriverCatalog.Entry(
            "StevenMXZ Turnip Drivers",
            "Gamesir Turnip Drivers (Rutabaga)",
            "https://github.com/StevenMXZ/freedreno_turnip-CI/releases/download/gamesir/Turnip-Rutabaga-v3.zip"
        ),
        RemoteDriverCatalog.Entry(
            "StevenMXZ Turnip Drivers",
            "Turnip_v26.3.0-R6-Oneui",
            "https://github.com/StevenMXZ/freedreno_turnip-CI/releases/download/v37/Turnip_v26.3.0-R6-Oneui.zip"
        ),
        RemoteDriverCatalog.Entry(
            "StevenMXZ Turnip Drivers",
            "Turnip_v26.3.0-R6",
            "https://github.com/StevenMXZ/freedreno_turnip-CI/releases/download/v37/Turnip_v26.3.0-R6.zip"
        ),
        RemoteDriverCatalog.Entry(
            "Whitebelyash Drivers",
            "mainline-turnip-sync-V32",
            "https://github.com/whitebelyash/AdrenoToolsDrivers/releases/download/tu_v32/mainline-turnip-sync-V32.zip"
        ),
        RemoteDriverCatalog.Entry(
            "Whitebelyash Drivers",
            "mainline-turnip-V32",
            "https://github.com/whitebelyash/AdrenoToolsDrivers/releases/download/tu_v32/mainline-turnip-V32.zip"
        ),
        RemoteDriverCatalog.Entry(
            "Whitebelyash Drivers",
            "stable-turnip-sync-V2",
            "https://github.com/whitebelyash/AdrenoToolsDrivers/releases/download/stu_v2/stable-turnip-sync-V2.zip"
        ),
        RemoteDriverCatalog.Entry(
            "Whitebelyash Drivers",
            "stable-turnip-V2",
            "https://github.com/whitebelyash/AdrenoToolsDrivers/releases/download/stu_v2/stable-turnip-V2.zip"
        )
    )

    @Test
    fun matchesAllRealDxvkAndVkd3dRemoteProfilesFromContentsJson() {
        val parsed = PrismComponentQuickInstaller.parseRemoteContentProfiles(realContentsJson)
        assertEquals(17, parsed.size)

        val dxvkCases = listOf(
            "3.2.1-arm64ec" to "dxvk-3.2.1-arm64ec.wcp",
            "2.7.1-arm64ec-gplasync-fix-leegao" to "dxvk-2.7.1-arm64ec-gplasync-fix-leegao.wcp",
            "2.4.1-arm64ec-gplasync" to "dxvk-2.4.1-arm64ec-gplasync.wcp",
            "1.12.0-sarek" to "dxvk-sarek-1.12.0.wcp",
            "sarek-1.12.0" to "dxvk-sarek-1.12.0.wcp",
            "11.1-sarek-async" to "dxvk-11.1-sarek-async.wcp",
            "3.1-a6xx" to "dxvk-3.1-a6xx.wcp",
            "3.1-arm64ec-gplasync" to "dxvk-gplasync-arm64ec-3.1.1-1.wcp",
            "dxvk-2.7.1-gplasync" to "dxvk-2.7.1-gplasync.wcp",
            "1.10.3-async" to "dxvk-1.10.3-async.wcp"
        )
        for ((req, expectedFile) in dxvkCases) {
            val matched = PrismComponentQuickInstaller.matchRemoteContentProfile(
                parsed, ContentProfile.ContentType.CONTENT_TYPE_DXVK, req
            )
            assertNotNull("Expected DXVK match for '$req'", matched)
            assertTrue("Expected $expectedFile for '$req', got ${matched?.remoteUrl}",
                matched!!.remoteUrl.endsWith("/$expectedFile"))
        }

        val vkd3dCases = listOf(
            "2.14.1-arm64ec" to "vkd3d-2.14.1-arm64ec.wcp",
            "3.0.1-gamesir" to "vkd3d-3.0.1-Gamesir.wcp",
            "3.0.1-Gamesir" to "vkd3d-3.0.1-Gamesir.wcp",
            "proton-3.0b-2763dd2" to "vkd3d-proton-3.0b-2763dd2.wcp",
            "proton-3.0a" to "vkd3d-proton-3.0a.wcp",
            "arm64ec-3.0a" to "vkd3d-arm64ec-3.0a.wcp"
        )
        for ((req, expectedFile) in vkd3dCases) {
            val matched = PrismComponentQuickInstaller.matchRemoteContentProfile(
                parsed, ContentProfile.ContentType.CONTENT_TYPE_VKD3D, req
            )
            assertNotNull("Expected VKD3D match for '$req'", matched)
            assertTrue("Expected $expectedFile for '$req', got ${matched?.remoteUrl}",
                matched!!.remoteUrl.endsWith("/$expectedFile"))
        }

        // Strict isolation: DXVK must never match VKD3D, and nonexistent variant must return null
        assertNull(
            PrismComponentQuickInstaller.matchRemoteContentProfile(
                parsed, ContentProfile.ContentType.CONTENT_TYPE_DXVK, "3.0.1-gamesir"
            )
        )
        assertNull(
            PrismComponentQuickInstaller.matchRemoteContentProfile(
                parsed, ContentProfile.ContentType.CONTENT_TYPE_DXVK, "2.9.9-nonexistent"
            )
        )

        // Chain fallback skips missing top item and picks first available
        val chainHit = PrismComponentQuickInstaller.matchRemoteContentProfileChain(
            parsed,
            ContentProfile.ContentType.CONTENT_TYPE_DXVK,
            listOf("2.9.9-unreleased", "2.7.1-arm64ec-gplasync-fix-leegao", "2.4.1-arm64ec-gplasync")
        )
        assertEquals("2.7.1-arm64ec-gplasync-fix-leegao", chainHit?.verName)
    }

    @Test
    fun matchesAllRealAdrenoToolsDriverAssetsWithoutVariantMixups() {
        val exactDriverExpectations = listOf(
            Triple("Turnip_v27.0.0-R4.zip", PrismHardwareTuning.REPO_STEVENMXZ_TURNIP, "Turnip_v27.0.0-R4.zip"),
            Triple("Turnip_v27.0.0-R4-Unified.zip", PrismHardwareTuning.REPO_STEVENMXZ_TURNIP, "Turnip_v27.0.0-R4-Unified.zip"),
            Triple("Turnip_v27.0.0-R4-Oneui.zip", PrismHardwareTuning.REPO_STEVENMXZ_TURNIP, "Turnip_v27.0.0-R4-Oneui.zip"),
            Triple("Turnip_v27.0.0-R4-patch.zip", PrismHardwareTuning.REPO_STEVENMXZ_TURNIP, "Turnip_v27.0.0-R4-patch.zip"),
            Triple("Turnip_Gen8_V41.zip", PrismHardwareTuning.REPO_STEVENMXZ_TURNIP, "Turnip_Gen8_V41.zip"),
            Triple("Turnip_Gen8_V41_patched.zip", PrismHardwareTuning.REPO_STEVENMXZ_TURNIP, "Turnip_Gen8_V41_patched.zip"),
            Triple("Turnip_v27.0.0-R3.zip", PrismHardwareTuning.REPO_STEVENMXZ_TURNIP, "Turnip_v27.0.0-R3.zip"),
            Triple("Turnip_Gen8_V39_Patched.zip", PrismHardwareTuning.REPO_STEVENMXZ_TURNIP, "Turnip_Gen8_V39_Patched.zip"),
            Triple("Turnip_v26.3.0-R6.zip", PrismHardwareTuning.REPO_STEVENMXZ_TURNIP, "Turnip_v26.3.0-R6.zip"),
            Triple("Turnip_v26.3.0-R6-Oneui.zip", PrismHardwareTuning.REPO_STEVENMXZ_TURNIP, "Turnip_v26.3.0-R6-Oneui.zip"),
            Triple("Turnip_v27.0.0-R2-Oneui.zip", PrismHardwareTuning.REPO_STEVENMXZ_TURNIP, "Turnip_v27.0.0-R2-Oneui.zip"),
            Triple("Turnip-Rutabaga-v3.zip", PrismHardwareTuning.REPO_STEVENMXZ_TURNIP, "Turnip-Rutabaga-v3.zip"),
            Triple("v891.17.zip", PrismHardwareTuning.REPO_STEVENMXZ_TURNIP, "v891.17.zip"),
            Triple("v886.6.zip", PrismHardwareTuning.REPO_STEVENMXZ_TURNIP, "v886.6.zip"),
            Triple("v863.1.zip", PrismHardwareTuning.REPO_STEVENMXZ_TURNIP, "v863.1.zip"),
            Triple("stable-turnip-V2.zip", PrismHardwareTuning.REPO_WHITEBELYASH_TURNIP, "stable-turnip-V2.zip"),
            Triple("mainline-turnip-V32.zip", PrismHardwareTuning.REPO_WHITEBELYASH_TURNIP, "mainline-turnip-V32.zip")
        )

        for ((hint, repo, expectedZip) in exactDriverExpectations) {
            val matched = PrismComponentQuickInstaller.matchRemoteDriverAsset(realDriverEntries, hint, repo)
            assertNotNull("Expected driver asset match for '$hint'", matched)
            assertTrue("Expected $expectedZip for '$hint', got ${matched?.url}",
                matched!!.url.endsWith("/$expectedZip"))
        }

        // Verify EVERY downloadable DriverSpec declared in PrismHardwareTuning resolves cleanly
        for (family in GpuFamily.entries) {
            val allSpecs = PrismHardwareTuning.preferredDriversFor(family) + PrismHardwareTuning.alternativeDriversFor(family)
            for (spec in allSpecs) {
                if (spec.assetFileHint.isBlank() || spec.idOrToken.equals("System", ignoreCase = true)) continue
                val matched = PrismComponentQuickInstaller.matchRemoteDriverAsset(
                    realDriverEntries, spec.assetFileHint, spec.repoHint
                )
                assertNotNull("DriverSpec ${spec.idOrToken} (${spec.assetFileHint}) for $family must match real repo asset", matched)
                assertTrue(matched!!.url.endsWith("/${spec.assetFileHint}"))
            }
        }
    }

    @Test
    fun buildPlanRespectsHardwareRulesAndProprietaryFallbackLookup() {
        val catalog = PrismGamePresets.getCatalog(null)
        val sekiro = catalog.first { it.id == "sekiro" }
        val hollowKnight = catalog.first { it.id == "hollow_knight" }

        // 1. Adreno 840 (8 Elite Gen 5) with NO remote components installed -> AUTO falls back to System driver,
        // bundled DXVK 3.2.1 is already sufficient, so no driver/DXVK download is requested.
        val hw840 = PrismHardwareTuning.classifyHardware(
            renderer = "Adreno (TM) 840",
            manufacturer = "Xiaomi",
            totalRamMb = 16384L,
            coreMaxFreqKhz = intArrayOf(3532800, 3532800, 3532800, 3532800, 3532800, 3532800, 4320000, 4320000)
        )
        val resolvedFallback = PrismGamePresets.resolveForSoc(
            preset = sekiro,
            requestedTier = SocTier.AUTO,
            detectedTier = SocTier.SNAPDRAGON_8_ELITE,
            hardwareProfileOverride = hw840,
            installedDriversOverride = emptyList(),
            installedDxvkOverride = emptyList(),
            installedVkd3dOverride = emptyList()
        )
        val planFallback = PrismComponentQuickInstaller.buildPlanForResolved(resolvedFallback)
        assertNull(planFallback.driverSpec)
        assertTrue(planFallback.isEmpty())
        assertTrue("Bundled DXVK 3.2.1 must satisfy 3.2.1-arm64ec without extra download", planFallback.dxvkPreferred.isEmpty())

        // Explicit manual TURNIP on 840 still offers the Gen8 V41 patched driver package.
        val resolvedManualTurnip = PrismGamePresets.resolveForSoc(
            preset = sekiro,
            requestedTier = SocTier.AUTO,
            detectedTier = SocTier.SNAPDRAGON_8_ELITE,
            hardwareProfileOverride = hw840,
            installedDriversOverride = emptyList(),
            installedDxvkOverride = emptyList(),
            installedVkd3dOverride = emptyList(),
            driverMode = DriverMode.TURNIP
        )
        val planManualTurnip = PrismComponentQuickInstaller.buildPlanForResolved(resolvedManualTurnip)
        assertEquals("Turnip_Gen8_V41_patched.zip", planManualTurnip.driverSpec?.assetFileHint)

        // 2. Same game when AUTO system driver + optimal DXVK ARE installed -> plan is empty
        val resolvedOptimal = PrismGamePresets.resolveForSoc(
            preset = sekiro,
            requestedTier = SocTier.AUTO,
            detectedTier = SocTier.SNAPDRAGON_8_ELITE,
            hardwareProfileOverride = hw840,
            installedDriversOverride = listOf("Turnip_Gen8_V41_patched"),
            installedDxvkOverride = listOf(resolvedFallback.dxvkResolution?.preferredVersion ?: "2.7.1-arm64ec-gplasync-fix-leegao"),
            installedVkd3dOverride = emptyList()
        )
        val planOptimal = PrismComponentQuickInstaller.buildPlanForResolved(resolvedOptimal)
        assertTrue("Plan should be empty once optimal components are installed", planOptimal.isEmpty())

        // 3. Adreno 6xx Unity game -> DXVK plan strictly enforces Sarek/a6xx and NEVER suggests 3.1-arm64ec-gplasync
        val hw650 = PrismHardwareTuning.classifyHardware(
            renderer = "Adreno (TM) 650",
            manufacturer = "OnePlus",
            totalRamMb = 8192L,
            coreMaxFreqKhz = intArrayOf(1804800, 1804800, 1804800, 1804800, 2419200, 2419200, 2419200, 2841600)
        )
        val resolvedA6xx = PrismGamePresets.resolveForSoc(
            preset = hollowKnight,
            requestedTier = SocTier.AUTO,
            detectedTier = SocTier.SNAPDRAGON_TURNIP,
            hardwareProfileOverride = hw650,
            installedDriversOverride = emptyList(),
            installedDxvkOverride = emptyList(),
            installedVkd3dOverride = emptyList()
        )
        val planA6xx = PrismComponentQuickInstaller.buildPlanForResolved(resolvedA6xx)
        assertEquals("Turnip_v27.0.0-R4-Unified.zip", planA6xx.driverSpec?.assetFileHint)
        assertEquals("1.12.0-sarek", planA6xx.dxvkPreferred.firstOrNull())
        assertTrue(planA6xx.dxvkPreferred.none { it.contains("3.1-arm64ec") })

        // 4. Unity presets resolve to the UNITY_DX11 policy chain, which contains no DXVK 3.1.* builds
        val unityChain = PrismGamePresets.dxvkChainForPreset(hollowKnight)
        assertTrue("Unity policy chain should keep 2.3.1-gplasync", "2.3.1-gplasync" in unityChain)
        assertTrue(
            "Unity policy chain must not include DXVK 3.1.*",
            unityChain.none { it.startsWith("3.1") || it.contains("-3.1") }
        )
        val unityTurnipResolved = PrismGamePresets.resolveForSoc(
            preset = hollowKnight,
            requestedTier = SocTier.AUTO,
            detectedTier = SocTier.SNAPDRAGON_8_ELITE,
            hardwareProfileOverride = hw840,
            installedDriversOverride = emptyList(),
            installedDxvkOverride = emptyList(),
            installedVkd3dOverride = emptyList()
        )
        val unityTurnipPlan = PrismComponentQuickInstaller.buildPlanForResolved(unityTurnipResolved)
        assertTrue(
            "Bundled DXVK 3.2.1 should satisfy Unity chain without forcing extra DXVK download",
            unityTurnipPlan.dxvkPreferred.isEmpty()
        )

        // 5. Cooperative cancellation short-circuits installPlan cleanly without network I/O
        val cancelledResult = PrismComponentQuickInstaller.installPlan(
            context = RuntimeEnvironment.getApplication(),
            plan = unityTurnipPlan,
            isCancelled = { true }
        )
        assertTrue(cancelledResult.outcomes.isEmpty())

        // 6. Local installed driver matcher avoids redundant 15-34 MB downloads & preserves variant flags
        val qcomSpec = PrismComponentQuickInstaller.findProprietaryFallbackDriver(GpuFamily.ADRENO_83X)!!
        assertEquals(
            "Qualcomm_v891.17",
            PrismComponentQuickInstaller.findLocalInstalledDriverMatch(listOf("Qualcomm_v891.17"), qcomSpec)
        )
        val nonOneUiSpec = PrismHardwareTuning.preferredDriversFor(GpuFamily.ADRENO_7XX_FLAGSHIP).first()
        assertNull(
            "Non-OneUI spec must not match OneUI installed driver",
            PrismComponentQuickInstaller.findLocalInstalledDriverMatch(listOf("Turnip_v26.3.0-R6-Oneui"), nonOneUiSpec)
        )

        // 7. Proprietary Qualcomm fallback lookup
        assertEquals("v891.17.zip", PrismComponentQuickInstaller.findProprietaryFallbackDriver(GpuFamily.ADRENO_83X)?.assetFileHint)
        assertEquals("v886.6.zip", PrismComponentQuickInstaller.findProprietaryFallbackDriver(GpuFamily.ADRENO_7XX_FLAGSHIP)?.assetFileHint)
        assertEquals("v863.1.zip", PrismComponentQuickInstaller.findProprietaryFallbackDriver(GpuFamily.ADRENO_6XX)?.assetFileHint)
        assertNull(PrismComponentQuickInstaller.findProprietaryFallbackDriver(GpuFamily.MALI_IMMORTALIS))
        assertNull(PrismComponentQuickInstaller.findProprietaryFallbackDriver(GpuFamily.XCLIPSE_RDNA))
    }

    @Test
    fun contentsManagerGetProfileByEntryNameToleratesCasingDrift() {
        val context = RuntimeEnvironment.getApplication()
        val vkd3dDir = File(ContentsManager.getContentTypeDir(context, ContentProfile.ContentType.CONTENT_TYPE_VKD3D), "3.0.1-Gamesir-0")
        vkd3dDir.mkdirs()
        val profileJson = File(vkd3dDir, ContentsManager.PROFILE_NAME)
        try {
            profileJson.writeText(
                """{"type":"VKD3D","versionName":"3.0.1-Gamesir","versionCode":0,"description":"VKD3D","files":[]}"""
            )
            val manager = ContentsManager(context)
            manager.syncContents()

            val exact = manager.getProfileByEntryName("vkd3d-3.0.1-Gamesir")
            val lower = manager.getProfileByEntryName("vkd3d-3.0.1-gamesir")
            assertNotNull(exact)
            assertNotNull("Lowercase lookup from contents.json verName must resolve installed mixed-case VKD3D", lower)
            assertEquals("3.0.1-Gamesir", lower?.verName)
        } finally {
            FileUtils.delete(vkd3dDir)
        }
    }

    @Test
    fun lowerPriorityInstalledDriverStillOffersTopRecommendedDriverFor8Gen2() {
        val sekiro = PrismGamePresets.getCatalog(null).first { it.id == "sekiro" }
        val hw8g2 = PrismHardwareTuning.classifyHardware("Adreno (TM) 740", "Xiaomi", 12288L, intArrayOf(), "SM8550")
        assertEquals(GpuFamily.ADRENO_7XX_FLAGSHIP, hw8g2.gpuFamily)

        // Removed 26.3.0-R6 is no longer part of built-in preferences; it must not be selected as an optimal fallback.
        val resolvedWithR6 = PrismGamePresets.resolveForSoc(
            preset = sekiro,
            requestedTier = SocTier.AUTO,
            hardwareProfileOverride = hw8g2,
            installedDriversOverride = listOf("Turnip_v26.3.0-R6"),
            installedDxvkOverride = emptyList(),
            installedVkd3dOverride = emptyList()
        )
        assertEquals(PrismHardwareTuning.BUNDLED_TURNIP_DRIVER, resolvedWithR6.driverVersion)
        assertFalse(resolvedWithR6.driverResolution.isOptimalInstalled)
        assertEquals("Turnip_v27.0.0-R4.zip", resolvedWithR6.driverResolution.missingDownloadHint)

        // A remaining lower-priority fallback (R4-patch) stays selected for display/normal apply, while top R4 is still offered.
        val resolvedWithPatch = PrismGamePresets.resolveForSoc(
            preset = sekiro,
            requestedTier = SocTier.AUTO,
            hardwareProfileOverride = hw8g2,
            installedDriversOverride = listOf("Turnip_v27.0.0-R4-patch"),
            installedDxvkOverride = emptyList(),
            installedVkd3dOverride = emptyList()
        )
        assertEquals("Turnip_v27.0.0-R4-patch", resolvedWithPatch.driverVersion)
        assertFalse(resolvedWithPatch.driverResolution.isOptimalInstalled)
        assertEquals("Turnip_v27.0.0-R4", resolvedWithPatch.driverResolution.preferredVersion)
        assertEquals("Turnip_v27.0.0-R4.zip", resolvedWithPatch.driverResolution.missingDownloadHint)
        val planWithPatch = PrismComponentQuickInstaller.buildPlanForResolved(resolvedWithPatch)
        assertEquals("Turnip_v27.0.0-R4.zip", planWithPatch.driverSpec?.assetFileHint)

        // Once top R4 is installed, the driver download suggestion disappears.
        val resolvedWithR4 = PrismGamePresets.resolveForSoc(
            preset = sekiro,
            requestedTier = SocTier.AUTO,
            hardwareProfileOverride = hw8g2,
            installedDriversOverride = listOf("Turnip_v27.0.0-R4"),
            installedDxvkOverride = listOf("3.2.1-arm64ec"),
            installedVkd3dOverride = emptyList()
        )
        assertEquals("Turnip_v27.0.0-R4", resolvedWithR4.driverVersion)
        assertTrue(resolvedWithR4.driverResolution.isOptimalInstalled)
        assertEquals("", resolvedWithR4.driverResolution.missingDownloadHint)
    }

    @Test
    fun quickInstallNeverSilentlyAppliesInstalledFallbackInsteadOfRequestedPrimary() {
        val app = RuntimeEnvironment.getApplication()
        PrismHardwareTuning.resetRulesCacheForTest()
        val hw8g2 = PrismHardwareTuning.classifyHardware("Adreno (TM) 740", "Xiaomi", 12288L, intArrayOf(), "SM8550")
        val sekiro = PrismGamePresets.getCatalog(null).first { it.id == "sekiro" }
        val resolved = PrismGamePresets.resolveForSoc(
            preset = sekiro,
            requestedTier = SocTier.AUTO,
            hardwareProfileOverride = hw8g2,
            installedDriversOverride = listOf("Turnip v27.0.0-R4-patch"),
            installedDxvkOverride = listOf("3.2.1-arm64ec"),
            installedVkd3dOverride = emptyList()
        )
        val plan = PrismComponentQuickInstaller.buildPlanForResolved(resolved)
        assertEquals("Turnip_v27.0.0-R4.zip", plan.driverSpec?.assetFileHint)

        // Simulate the user's device: fallback R4-patch is installed, while the clicked top R4 package is not.
        val driverDir = File(app.filesDir, "contents/adrenotools/Turnip v27.0.0-R4-patch").apply { mkdirs() }
        File(driverDir, "meta.json").writeText(
            """{"name":"Turnip v27.0.0-R4-patch","driverVersion":"Vulkan 1.4.370","libraryName":"libvulkan_freedreno.so"}"""
        )
        val remoteCacheFile = File(app.cacheDir, "prism-remote-driver-catalog.json")
        try {
            // Keep the remote catalog offline/deterministic: it only lists the fallback, never top R4.
            RemoteDriverCatalog::class.java
                .getDeclaredMethod("clearCache", android.content.Context::class.java)
                .apply { isAccessible = true }
                .invoke(null, app)
            val repos = RemoteDriverCatalog.loadDriverRepos(app, 0)
            val fingerprint = buildString {
                for (repo in repos) append(repo.name ?: "").append('|').append(repo.apiUrl ?: "").append('\n')
            }
            val entries = JSONArray().put(
                JSONObject()
                    .put("repository", "StevenMXZ Turnip Drivers")
                    .put("name", "Turnip_v27.0.0-R4-patch")
                    .put("url", "https://example.invalid/Turnip_v27.0.0-R4-patch.zip")
            )
            remoteCacheFile.writeText(
                JSONObject()
                    .put("fingerprint", fingerprint)
                    .put("timestamp", System.currentTimeMillis())
                    .put("entries", entries)
                    .toString()
            )

            val result = PrismComponentQuickInstaller.installPlan(app, plan)
            val driverOutcome = result.outcomes.firstOrNull()
            assertNotNull(driverOutcome)
            assertFalse("Clicking R4 must not succeed by reusing an installed fallback", driverOutcome!!.ok)
            assertNull(driverOutcome.installedId)
            assertTrue(
                "Error should name the requested R4 package, got: ${driverOutcome.error}",
                driverOutcome.error.orEmpty().contains("Turnip v27.0.0-R4")
            )
        } finally {
            driverDir.deleteRecursively()
            remoteCacheFile.delete()
            RemoteDriverCatalog::class.java
                .getDeclaredMethod("clearCache", android.content.Context::class.java)
                .apply { isAccessible = true }
                .invoke(null, app)
            PrismHardwareTuning.resetRulesCacheForTest()
        }
    }

    @Test
    fun gen8V41PatchedMetaNameWithReorderedWordsMatchesRequestedSpec() {
        val patchedSpec = PrismHardwareTuning.preferredDriversFor(GpuFamily.ADRENO_83X).first()
        val plainSpec = PrismHardwareTuning.preferredDriversFor(GpuFamily.ADRENO_83X)
            .first { it.idOrToken == "Turnip_Gen8_V41" }
        assertEquals("Turnip_Gen8_V41_patched", patchedSpec.idOrToken)

        // AdrenoTools derives the installed folder id from meta.json "name", which is
        // "Turnip Gen8 patched V41" for Turnip_Gen8_V41_patched.zip.
        assertEquals(
            "Turnip Gen8 patched V41",
            PrismComponentQuickInstaller.findLocalInstalledDriverMatch(
                listOf("Turnip Gen8 patched V41"), patchedSpec
            )
        )
        assertEquals(
            "Turnip Gen8 V41",
            PrismComponentQuickInstaller.findLocalInstalledDriverMatch(
                listOf("Turnip Gen8 V41"), plainSpec
            )
        )
        assertNull(
            PrismComponentQuickInstaller.findLocalInstalledDriverMatch(
                listOf("Turnip Gen8 V41"), patchedSpec
            )
        )
        assertNull(
            PrismComponentQuickInstaller.findLocalInstalledDriverMatch(
                listOf("Turnip Gen8 patched V41"), plainSpec
            )
        )

        // Patch suffix drift: meta name "R4-patched" vs asset hint "R4-patch.zip"
        val patchSpec = PrismHardwareTuning.preferredDriversFor(GpuFamily.ADRENO_7XX_FLAGSHIP)
            .first { it.idOrToken == "Turnip_v27.0.0-R4-patch" }
        assertEquals(
            "Turnip v27.0.0-R4-patched",
            PrismComponentQuickInstaller.findLocalInstalledDriverMatch(
                listOf("Turnip v27.0.0-R4-patched"), patchSpec
            )
        )
    }

    @Test
    fun unifiedAndPlainTurnipPackagesAreNotCrossMatched() {
        val unifiedSpec = PrismHardwareTuning.preferredDriversFor(GpuFamily.ADRENO_6XX).first()
        val plainR4Spec = PrismHardwareTuning.preferredDriversFor(GpuFamily.ADRENO_7XX_FLAGSHIP).first()
        assertEquals("Turnip_v27.0.0-R4-Unified", unifiedSpec.idOrToken)
        assertEquals("Turnip_v27.0.0-R4", plainR4Spec.idOrToken)

        assertNotNull(
            PrismComponentQuickInstaller.findLocalInstalledDriverMatch(
                listOf("Turnip v27.0.0-R4 Unified"), unifiedSpec
            )
        )
        assertNull(
            PrismComponentQuickInstaller.findLocalInstalledDriverMatch(
                listOf("Turnip v27.0.0-R4 Unified"), plainR4Spec
            )
        )
        assertNull(
            PrismComponentQuickInstaller.findLocalInstalledDriverMatch(
                listOf("Turnip v27.0.0-R4"), unifiedSpec
            )
        )

        val adreno7xxWithUnified = PrismHardwareTuning.resolveInstalledDriver(
            null, GpuFamily.ADRENO_7XX_FLAGSHIP, listOf("Turnip v27.0.0-R4 Unified")
        )
        assertFalse(adreno7xxWithUnified.isOptimalInstalled)
        assertEquals("Turnip_v27.0.0-R4.zip", adreno7xxWithUnified.missingDownloadHint)

        val adreno6xxWithUnified = PrismHardwareTuning.resolveInstalledDriver(
            null, GpuFamily.ADRENO_6XX, listOf("Turnip v27.0.0-R4 Unified")
        )
        assertTrue(adreno6xxWithUnified.isOptimalInstalled)
    }
}
