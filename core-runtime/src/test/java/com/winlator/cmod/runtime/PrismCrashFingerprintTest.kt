package com.winlator.cmod.runtime

import com.winlator.cmod.core.model.ContainerConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File

class PrismCrashFingerprintTest {

    @Before
    fun setUp() {
        PrismGuestOutputTail.reset()
    }

    @Test
    fun outputTailEnforcesLineCapAndRingCapacity() {
        val hugeLine = "x".repeat(PrismGuestOutputTail.MAX_LINE_CHARS + 500)
        PrismGuestOutputTail.append(hugeLine)
        assertEquals(PrismGuestOutputTail.MAX_LINE_CHARS, PrismGuestOutputTail.snapshot().length)

        PrismGuestOutputTail.reset()
        val chunk = "A".repeat(2000)
        repeat(200) { idx ->
            PrismGuestOutputTail.append("line-$idx-$chunk")
        }
        val snap = PrismGuestOutputTail.snapshot()
        assertTrue(snap.length <= PrismGuestOutputTail.MAX_CHARS)
        assertTrue(snap.contains("line-199-"))
        assertTrue(!snap.contains("line-0-"))
    }

    @Test
    fun extractsWineUnimplementedStubDeterministicallyAcrossAddresses() {
        val logA = "00a4:err:module:foo\nwine: Call from 0x0000000140012340 to unimplemented function COMCTL32.dll.345, aborting"
        val logB = "01bc:err:module:foo\nwine: Call from 0x00007ffb99887766 to unimplemented function COMCTL32.dll.345, aborting"

        val fpA = PrismCrashFingerprint.extract(logA)
        val fpB = PrismCrashFingerprint.extract(logB)
        assertNotNull(fpA)
        assertNotNull(fpB)
        assertEquals("wine", fpA!!.component)
        assertEquals("unimplemented", fpA.kind)
        assertEquals("comctl32.dll.345", fpA.code)
        assertEquals(fpA.hash, fpB!!.hash)
    }

    @Test
    fun extractsBox64OpcodeWithHighestPriority() {
        val log = """
            err:module:import_dll Library foo.dll not found
            Error: Unimplemented Opcode (66 0F 3A) 66 0F 3A 0B C0 01
        """.trimIndent()
        val fp = PrismCrashFingerprint.extract(log)
        assertNotNull(fp)
        assertEquals("box64", fp!!.component)
        assertEquals("unimplemented", fp.kind)
        assertEquals("66 0F 3A 0B C0 01", fp.code)
    }

    @Test
    fun extractsEsyncVkd3dDeviceLostAndBacktrace() {
        val esync = PrismCrashFingerprint.extract("esync: eventfd: Too many open files")
        assertNotNull(esync)
        assertEquals("wine", esync!!.component)
        assertEquals("esync_fd_exhausted", esync.kind)

        val shader = PrismCrashFingerprint.extract("err:vkd3d_shader: E5017: Flatten 'if' conditionals branches")
        assertNotNull(shader)
        assertEquals("vkd3d", shader!!.component)
        assertEquals("shader_compile", shader.kind)
        assertEquals("E5017", shader.code)

        val devLost = PrismCrashFingerprint.extract("err:   DxvkSubmissionQueue: VK_ERROR_DEVICE_LOST in dxvk_queue.cpp:142")
        assertNotNull(devLost)
        assertEquals("dxvk", devLost!!.component)
        assertEquals("device_lost", devLost.kind)

        val bt = """
            wine: Unhandled page fault on read access to 00000000 at address 0x10203040
            Backtrace:
              0 0x00401234 FooFunc+0x12 in libwow64fex (+0x1234)
              1 0x00405678 BarFunc+0x08 in game.exe (+0x5678)
        """.trimIndent()
        val exc = PrismCrashFingerprint.extract(bt)
        assertNotNull(exc)
        assertEquals("fex", exc!!.component)
        assertEquals("exception", exc.kind)
        assertEquals("c0000005", exc.code)
        assertEquals("libwow64fex", exc.module)
        assertEquals(2, exc.frames.size)
    }

    @Test
    fun cleanExitWithBenignLogProducesNullFingerprint() {
        val fp = PrismCrashFingerprint.extract("info:  Game initialized normally\ninfo:  Shutdown complete", exitCode = 0)
        assertNull(fp)
    }

    @Test
    fun runtimeLaunchSpecSynchronizesBothFexSmcKeysWithUserPrecedence() {
        val baseConfig = ContainerConfig(
            id = 1,
            name = "Test",
            env = mapOf("FEX_SMCCHECKS" to "full"),
        )
        val snap = LaunchEnvironmentSnapshot(
            imageFsRoot = File("/tmp/imagefs"),
            winePath = File("/tmp/imagefs/opt/proton-11.0-7-arm64ec"),
            winePrefix = File("/tmp/container/.wine"),
            nativeLibDir = File("/tmp/native"),
            isArm64EC = true,
            isProton = true,
            isXrandrCapable = true,
            gpuRendererString = "Adreno (TM) 740",
            primaryDns = "8.8.8.8",
            existingHostLibs = emptySet(),
            subreaperExecutablePath = null,
            box64PresetEnv = emptyMap(),
            fexcorePresetEnv = mapOf("FEX_SMCCHECKS" to "none", "FEX_SMC_CHECKS" to "none"),
            prefs = LaunchPreferencesSnapshot(false, false, false, "", true, false),
            appLocale = "zh_CN",
            wineCpuTopology = "",
            compatEnvOverrides = emptyMap(),
            guestCommandArgs = listOf("explorer.exe"),
        )

        val spec = RuntimeLaunchSpecBuilder.build(baseConfig, snap)
        assertEquals("full", spec.env["FEX_SMCCHECKS"])
        assertEquals("full", spec.env["FEX_SMC_CHECKS"])
    }
}
