package com.winlator.cmod.core

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.charset.StandardCharsets

class ProcessHelperHardeningTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @After
    fun tearDown() {
        ProcessHelper.removeAllDebugCallbacks()
    }

    @Test
    fun printDebugDefaultsToFalse() {
        assertFalse(ProcessHelper.PRINT_DEBUG)
    }

    @Test
    fun debugCallbackDispatchUsesSnapshotSafeAgainstSelfRemoval() {
        val seen = ArrayList<String>()
        lateinit var selfRemoving: Callback<String>
        selfRemoving = Callback { line ->
            seen.add(line)
            ProcessHelper.removeDebugCallback(selfRemoving)
        }
        assertFalse(ProcessHelper.hasDebugCallbacks())
        ProcessHelper.addDebugCallback(selfRemoving)
        assertTrue(ProcessHelper.hasDebugCallbacks())

        ProcessHelper.dispatchDebugLine("hello-1")
        ProcessHelper.dispatchDebugLine("hello-2")

        assertEquals(listOf("hello-1"), seen)
        assertFalse(ProcessHelper.hasDebugCallbacks())
    }

    private fun writeFakeProc(procRoot: File, pid: Int, comm: String, state: Char, cmdlineArgs: List<String>) {
        val dir = File(procRoot, pid.toString()).apply { mkdirs() }
        File(dir, "stat").writeText("$pid ($comm) $state 1 1 1 0 -1 0\n", StandardCharsets.UTF_8)
        File(dir, "cmdline").writeBytes(cmdlineArgs.joinToString("\u0000").toByteArray(StandardCharsets.UTF_8))
    }

    @Test
    fun procScanHandlesUppercaseExeLongCmdlineZombiesAndSupportDaemons() {
        val proc = tempFolder.newFolder("proc")
        // Self Android JVM process (must be skipped even if cmdline mentions wine).
        writeFakeProc(proc, 100, "com.winlator.p", 'S', listOf("com.winlator.prism", "wine"))
        // Uppercase .EXE game binary (MudRunner.EXE).
        writeFakeProc(proc, 201, "MudRunner.EXE", 'R', listOf("C:\\Games\\MudRunner\\MudRunner.EXE"))
        // Truncated comm + >700 byte cmdline path (UnityCrashHandler64.exe).
        val deepDir = "C:\\" + "VeryLongSteamLibraryPathSegment\\".repeat(25)
        writeFakeProc(proc, 202, "UnityCrashHandl", 'S', listOf("${deepDir}UnityCrashHandler64.exe", "--attach"))
        // Zombie wineserver (must be ignored).
        writeFakeProc(proc, 203, "wineserver (old)", 'Z', listOf("/data/user/0/app/imagefs/opt/proton/bin/wineserver"))
        // Live wineserver.
        writeFakeProc(proc, 204, "wineserver", 'S', listOf("/data/user/0/app/imagefs/opt/proton/bin/wineserver"))
        // libsubreaper wrapping wine (excluded from Wine list, included in support list).
        writeFakeProc(
            proc,
            205,
            "libsubreaper.so",
            'S',
            listOf("/data/app/lib/arm64/libsubreaper.so", "/data/user/0/app/opt/proton/bin/wine", "explorer.exe"),
        )
        // libpulseaudio daemon (excluded from Wine list, included in support list).
        writeFakeProc(proc, 206, "libpulseaudio.s", 'S', listOf("/data/user/0/app/pulseaudio-gn/libpulseaudio.so", "--system=false"))

        val winePids = ProcessHelper.listRunningWineProcesses(proc, 100).toSet()
        assertEquals(setOf("201", "202", "204"), winePids)

        val allSupportPids = ProcessHelper.listRunningGuestSupportProcesses(proc, 100).toSet()
        assertEquals(setOf("201", "202", "204", "205", "206"), allSupportPids)

        assertTrue(ProcessHelper.isProcessAlive(proc, 204))
        assertFalse(ProcessHelper.isProcessAlive(proc, 203))
        assertFalse(ProcessHelper.isProcessAlive(proc, 999))
    }

    @Test
    fun terminateAndReapKillsGuestsBeforeSubreaperWrapper() {
        val proc = tempFolder.newFolder("proc-order")
        writeFakeProc(proc, 301, "libsubreaper.so", 'S', listOf("/app/lib/libsubreaper.so", "/opt/wine", "game.exe"))
        writeFakeProc(proc, 302, "wineserver", 'S', listOf("/opt/proton/bin/wineserver"))
        writeFakeProc(proc, 303, "libpulseaudio.s", 'S', listOf("/pulse/libpulseaudio.so"))

        val events = ArrayList<String>()
        val clean = ProcessHelper.terminateAndReapGuestProcesses(
            proc,
            100,
            true,
            0L,
            0L,
            Callback { pid -> events.add("TERM:$pid") },
            Callback { pid ->
                events.add("KILL:$pid")
                File(proc, pid.toString()).deleteRecursively()
            },
        )

        assertTrue(clean)
        // SIGTERM must notify subreaper first so it can cleanly tear down its process group.
        assertEquals("TERM:301", events.first())
        // SIGKILL must hit guest/daemon processes BEFORE libsubreaper so children are not orphaned.
        val killSubreaperIdx = events.indexOf("KILL:301")
        val killWineIdx = events.indexOf("KILL:302")
        val killPulseIdx = events.indexOf("KILL:303")
        assertTrue("Expected KILL for all processes, got $events", killSubreaperIdx >= 0 && killWineIdx >= 0 && killPulseIdx >= 0)
        assertTrue("Expected wineserver killed before subreaper: $events", killWineIdx < killSubreaperIdx)
        assertTrue("Expected pulseaudio killed before subreaper: $events", killPulseIdx < killSubreaperIdx)
    }

    @Test
    fun wineRegistryEditorSkipsCloneAndRewriteWhenValuesMatch() {
        val dir = tempFolder.newFolder("reg")
        val userReg = File(dir, "user.reg")
        userReg.writeText(
            "WINE REGISTRY Version 2\n\n" +
                "[Software\\\\Wine\\\\DirectInput\\\\Joysticks] 1700000000\n" +
                "\"Generic HID Gamepad 0\"=\"disabled\"\n" +
                "\"Generic HID Gamepad 1\"=\"override\"\n\n",
            StandardCharsets.UTF_8,
        )
        assertTrue(userReg.setLastModified(1700000000000L))
        val originalStamp = userReg.lastModified()

        WineRegistryEditor(userReg).use { editor ->
            editor.setStringValue("Software\\Wine\\DirectInput\\Joysticks", "Generic HID Gamepad 0", "disabled")
            editor.setStringValue("Software\\Wine\\DirectInput\\Joysticks", "Generic HID Gamepad 1", "override")
        }

        assertEquals(originalStamp, userReg.lastModified())
        assertEquals(listOf("user.reg"), dir.list()?.toList())

        // Verify actual value changes still persist properly.
        WineRegistryEditor(userReg).use { editor ->
            editor.setStringValue("Software\\Wine\\DirectInput\\Joysticks", "Generic HID Gamepad 0", "override")
        }
        WineRegistryEditor(userReg).use { editor ->
            assertEquals("override", editor.getStringValue("Software\\Wine\\DirectInput\\Joysticks", "Generic HID Gamepad 0"))
            assertEquals("override", editor.getStringValue("Software\\Wine\\DirectInput\\Joysticks", "Generic HID Gamepad 1"))
        }
        assertEquals(listOf("user.reg"), dir.list()?.toList())
    }
}
