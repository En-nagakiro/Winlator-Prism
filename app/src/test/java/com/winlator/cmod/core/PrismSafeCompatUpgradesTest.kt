package com.winlator.cmod.core

import com.winlator.cmod.ui.DeviceDiagnosticsSnapshot
import com.winlator.cmod.ui.PrismDiagnosticsBuilder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

class PrismSafeCompatUpgradesTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun commonControlsV6InstallsSplitBuildAndPrunesStaleArchesOnSwitch() {
        val prefix = tempFolder.newFolder("prefix")
        val wine11 = tempFolder.newFolder("wine11_lib")
        File(wine11, "aarch64-windows").mkdirs()
        File(wine11, "i386-windows").mkdirs()
        File(wine11, "aarch64-windows/comctl32.dll").writeText("V5_ARM64_STUB")
        File(wine11, "aarch64-windows/comctl32_v6.dll").writeText("V6_ARM64_REAL_PAYLOAD")
        File(wine11, "i386-windows/comctl32.dll").writeText("V5_X86_STUB")
        File(wine11, "i386-windows/comctl32_v6.dll").writeText("V6_X86_REAL_PAYLOAD")

        val installed = PrismWineSxsHelper.ensureCommonControlsV6InPrefix(wine11, "arm64ec", prefix)
        assertEquals(3, installed)

        val winsxs = File(prefix, "drive_c/windows/winsxs")
        val amd64Dll = File(winsxs, "amd64_microsoft.windows.common-controls_6595b64144ccf1df_6.0.2600.2982_none_deadbeef/comctl32.dll")
        val arm64Dll = File(winsxs, "arm64_microsoft.windows.common-controls_6595b64144ccf1df_6.0.2600.2982_none_deadbeef/comctl32.dll")
        val x86Dll = File(winsxs, "x86_microsoft.windows.common-controls_6595b64144ccf1df_6.0.2600.2982_none_deadbeef/comctl32.dll")
        val amd64Manifest = File(winsxs, "manifests/amd64_microsoft.windows.common-controls_6595b64144ccf1df_6.0.2600.2982_none_deadbeef.manifest")

        assertEquals("V6_ARM64_REAL_PAYLOAD", amd64Dll.readText())
        assertEquals("V6_ARM64_REAL_PAYLOAD", arm64Dll.readText())
        assertEquals("V6_X86_REAL_PAYLOAD", x86Dll.readText())
        assertTrue(amd64Manifest.isFile)
        assertTrue(amd64Manifest.readText().contains("<windowClass>SysListView32</windowClass>"))

        // Second run with unchanged Wine build must be idempotent (0 copies).
        assertEquals(0, PrismWineSxsHelper.ensureCommonControlsV6InPrefix(wine11, "arm64ec", prefix))

        // Switch to older non-split x86_64 Proton 10 build: updates amd64/x86 and prunes arm64.
        val wine10 = tempFolder.newFolder("wine10_lib")
        File(wine10, "x86_64-windows").mkdirs()
        File(wine10, "i386-windows").mkdirs()
        File(wine10, "x86_64-windows/comctl32.dll").writeText("PROTON10_AMD64_V6")
        File(wine10, "i386-windows/comctl32.dll").writeText("PROTON10_X86_V6")

        val updatedOnSwitch = PrismWineSxsHelper.ensureCommonControlsV6InPrefix(wine10, "x86_64", prefix)
        assertEquals(2, updatedOnSwitch)
        assertEquals("PROTON10_AMD64_V6", amd64Dll.readText())
        assertEquals("PROTON10_X86_V6", x86Dll.readText())
        assertFalse(arm64Dll.parentFile?.exists() == true)
        assertFalse(File(winsxs, "manifests/arm64_microsoft.windows.common-controls_6595b64144ccf1df_6.0.2600.2982_none_deadbeef.manifest").exists())
    }

    @Test
    fun vcSideBySideGeneratesAssembliesOnlyForNativeVersionedPeDlls() {
        val winDir = tempFolder.newFolder("windows")
        val sys32 = File(winDir, "system32").apply { mkdirs() }
        val syswow64 = File(winDir, "syswow64").apply { mkdirs() }

        // Native x86 VC80 OpenMP vcomp.dll (8.0.50727.6195)
        File(syswow64, "vcomp.dll").writeBytes(buildSyntheticPeWithVersion(machine = 0x014c, pe32Plus = false, major = 8, minor = 0, build = 50727, rev = 6195))
        // Native amd64 VC90 MFC mfc90u.dll (9.0.30729.6161)
        File(sys32, "mfc90u.dll").writeBytes(buildSyntheticPeWithVersion(machine = 0x8664, pe32Plus = true, major = 9, minor = 0, build = 30729, rev = 6161))
        // Non-native / unversioned stub (Wine builtin simulation) must be skipped
        File(syswow64, "vcomp90.dll").writeBytes(ByteArray(128))

        val count = PrismWineSxsHelper.ensureVcSideBySideAssemblies(winDir)
        assertEquals(2, count)

        val winsxs = File(winDir, "winsxs")
        val vc80Name = "x86_microsoft.vc80.openmp_1fc8b3b9a1e18e3b_8.0.50727.6195_none_deadbeef"
        val vc90Name = "amd64_microsoft.vc90.mfc_1fc8b3b9a1e18e3b_9.0.30729.6161_none_deadbeef"

        assertTrue(File(winsxs, "$vc80Name/vcomp.dll").isFile)
        val vc80Manifest = File(winsxs, "manifests/$vc80Name.manifest")
        assertTrue(vc80Manifest.isFile)
        assertTrue(vc80Manifest.readText().contains("<noInheritable/>"))
        assertTrue(vc80Manifest.readText().contains("name=\"Microsoft.VC80.OpenMP\" version=\"8.0.50727.6195\""))

        assertTrue(File(winsxs, "$vc90Name/mfc90u.dll").isFile)
        assertTrue(File(winsxs, "manifests/$vc90Name.manifest").isFile)
        assertFalse(winsxs.listFiles()?.any { it.name.contains("vc90.openmp") } == true)

        // Second pass is idempotent.
        assertEquals(0, PrismWineSxsHelper.ensureVcSideBySideAssemblies(winDir))
    }

    @Test
    fun dotNetCoreDetectorAppliesDefaultsWithoutOverridingExplicitUserEnv() {
        val gameDir = tempFolder.newFolder("stardew_like")
        File(gameDir, "MyGame.runtimeconfig.json").writeText("{}")
        assertTrue(PrismGameCompatEngine.isDotNetCoreGame(gameDir))

        val freshEnv = EnvVars()
        assertTrue(PrismGameCompatEngine.applyDotNetCoreCompat(gameDir, freshEnv))
        assertEquals("true", freshEnv.get("DOTNET_SYSTEM_GLOBALIZATION_USENLS"))
        assertEquals("0", freshEnv.get("DOTNET_EnableWriteXorExecute"))

        // Explicit user overrides must remain untouched.
        val userEnv = EnvVars()
        userEnv.put("DOTNET_EnableWriteXorExecute", "1")
        userEnv.put("DOTNET_SYSTEM_GLOBALIZATION_USENLS", "false")
        assertFalse(PrismGameCompatEngine.applyDotNetCoreCompat(gameDir, userEnv))
        assertEquals("1", userEnv.get("DOTNET_EnableWriteXorExecute"))
        assertEquals("false", userEnv.get("DOTNET_SYSTEM_GLOBALIZATION_USENLS"))

        val plainDir = tempFolder.newFolder("plain_game")
        File(plainDir, "game.exe").writeText("MZ")
        assertFalse(PrismGameCompatEngine.isDotNetCoreGame(plainDir))
    }

    @Test
    fun crashRecoveryAndDiagnosticsIntegrateFingerprintHints() {
        val comctlHints = PrismCrashRecovery.analyzeCrashDiagnostics(
            exePath = "C:\\Game\\app.exe",
            exeDir = null,
            recentLogText = "wine: Call from 0x140001000 to unimplemented function COMCTL32.dll.345, aborting",
        )
        assertTrue(comctlHints.any { it.message.contains("comctl32.dll.345", ignoreCase = true) })

        val shaderHints = PrismCrashRecovery.analyzeCrashDiagnostics(
            exePath = "C:\\Game\\dr2.exe",
            exeDir = null,
            recentLogText = "err:vkd3d_shader: E5017: Flatten 'if' conditionals branches",
        )
        assertTrue(shaderHints.any {
            it.message.contains("E5017") && it.recommendedAction == PrismCrashRecovery.RescueActionKind.RUNTIME_CENTER
        })

        val snapshot = DeviceDiagnosticsSnapshot(
            versionName = "6.0.0-caustic",
            versionCode = 600,
            manufacturer = "Meizu",
            model = "21 Note",
            androidRelease = "15",
            sdkInt = 35,
            soc = "SM8550",
            gpuRenderer = "Adreno 740",
            driverSummary = "Turnip",
            subreaperActive = true,
            useDri3 = true,
            disableXinputGlobal = false,
            winlatorLogsEnabled = false,
            wineDebugEnabled = false,
            box64LogsEnabled = false,
            logsPath = "/sdcard/Winlator/logs",
            recentLogFiles = emptyList(),
            installedComponents = emptyList(),
            lastCrashSummary = "Game: Test | ExitCode: 1\nSignature: wine/unimplemented comctl32.dll.345 [0123456789abcdef]",
        )
        val report = PrismDiagnosticsBuilder.formatReport(snapshot)
        assertTrue(report.contains("[Last Crash Fingerprint]"))
        assertTrue(report.contains("comctl32.dll.345"))
    }

    /**
     * Synthesizes a minimal valid PE binary with a single `.rsrc` section containing a
     * 3-level RT_VERSION (16) -> 1 -> 1033 resource directory pointing to a `VS_FIXEDFILEINFO` block.
     */
    private fun buildSyntheticPeWithVersion(
        machine: Int,
        pe32Plus: Boolean,
        major: Int,
        minor: Int,
        build: Int,
        rev: Int,
    ): ByteArray {
        val peOff = 0x80
        val optSize = if (pe32Plus) 0xF0 else 0xE0
        val rsrcRva = 0x1000
        val rsrcRawOff = 0x200
        val rsrcSize = 0x200
        val totalSize = rsrcRawOff + rsrcSize
        val buf = ByteBuffer.allocate(totalSize).order(ByteOrder.LITTLE_ENDIAN)

        // DOS header
        buf.putShort(0, 0x5A4D)
        buf.putInt(0x3C, peOff)

        // PE header
        buf.putInt(peOff, 0x00004550)
        buf.putShort(peOff + 4, machine.toShort())
        buf.putShort(peOff + 6, 1) // NumberOfSections
        buf.putShort(peOff + 20, optSize.toShort())

        // Optional header
        val optOff = peOff + 24
        buf.putShort(optOff, (if (pe32Plus) 0x020B else 0x010B).toShort())
        val dataDirBase = optOff + if (pe32Plus) 0x70 else 0x60
        buf.putInt(dataDirBase + 2 * 8, rsrcRva)
        buf.putInt(dataDirBase + 2 * 8 + 4, rsrcSize)

        // Section table (.rsrc)
        val secOff = optOff + optSize
        buf.putInt(secOff + 8, rsrcSize)
        buf.putInt(secOff + 12, rsrcRva)
        buf.putInt(secOff + 16, rsrcSize)
        buf.putInt(secOff + 20, rsrcRawOff)

        // Resource tree inside .rsrc:
        // 0x00: Root dir (1 ID entry: type=16 -> subdir at 0x18)
        buf.putShort(rsrcRawOff + 14, 1)
        buf.putInt(rsrcRawOff + 16, 16) // RT_VERSION
        buf.putInt(rsrcRawOff + 20, 0x80000018.toInt())

        // 0x18: Type dir (1 ID entry: id=1 -> subdir at 0x30)
        buf.putShort(rsrcRawOff + 0x18 + 14, 1)
        buf.putInt(rsrcRawOff + 0x18 + 16, 1)
        buf.putInt(rsrcRawOff + 0x18 + 20, 0x80000030.toInt())

        // 0x30: Name dir (1 ID entry: lang=1033 -> data entry at 0x48)
        buf.putShort(rsrcRawOff + 0x30 + 14, 1)
        buf.putInt(rsrcRawOff + 0x30 + 16, 1033)
        buf.putInt(rsrcRawOff + 0x30 + 20, 0x48)

        // 0x48: IMAGE_RESOURCE_DATA_ENTRY -> RVA = rsrcRva + 0x60, size = 0x80
        buf.putInt(rsrcRawOff + 0x48, rsrcRva + 0x60)
        buf.putInt(rsrcRawOff + 0x48 + 4, 0x80)

        // 0x60: VS_VERSIONINFO + VS_FIXEDFILEINFO at 0x70
        val ffiOff = rsrcRawOff + 0x70
        buf.putInt(ffiOff, 0xFEEF04BD.toInt())
        buf.putInt(ffiOff + 4, 0x00010000)
        buf.putInt(ffiOff + 8, (major shl 16) or (minor and 0xFFFF))
        buf.putInt(ffiOff + 12, (build shl 16) or (rev and 0xFFFF))

        val parsed = PrismWineSxsHelper.readPeFileVersion(
            tempFolder.newFile("probe_${machine}_${major}.tmp").apply { writeBytes(buf.array()) }
        )
        assertNotNull(parsed)
        assertEquals(major, parsed!!.majorVersion)

        return buf.array()
    }
}
