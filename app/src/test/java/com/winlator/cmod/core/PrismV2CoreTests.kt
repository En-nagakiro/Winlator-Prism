package com.winlator.cmod.core

import android.os.ParcelFileDescriptor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

@RunWith(RobolectricTestRunner::class)
class PrismV2CoreTests {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun filesProviderWriteModeTruncatesToPreventCorruptSaves() {
        val wMode = WinlatorFilesProvider.resolveOpenMode("w")
        assertTrue((wMode and ParcelFileDescriptor.MODE_TRUNCATE) != 0)
        assertTrue((wMode and ParcelFileDescriptor.MODE_CREATE) != 0)

        val wtMode = WinlatorFilesProvider.resolveOpenMode("wt")
        assertTrue((wtMode and ParcelFileDescriptor.MODE_TRUNCATE) != 0)

        val waMode = WinlatorFilesProvider.resolveOpenMode("wa")
        assertEquals(0, waMode and ParcelFileDescriptor.MODE_TRUNCATE)

        val rwMode = WinlatorFilesProvider.resolveOpenMode("rw")
        assertEquals(0, rwMode and ParcelFileDescriptor.MODE_TRUNCATE)
    }

    @Test
    fun filesProviderDeletesNonEmptyDirectoryRecursively() {
        val saveDir = tempFolder.newFolder("save_slot_01")
        val nested = File(saveDir, "sub").apply { mkdirs() }
        File(nested, "data.sav").writeText("save-content")
        assertTrue(WinlatorFilesProvider.deleteRecursivelySafe(saveDir))
        assertFalse(saveDir.exists())
    }

    @Test
    fun compatEngineDetectsProxyDllsAndExcludesGraphicsWrappers() {
        val dir = tempFolder.newFolder("vn_game")
        File(dir, "version.dll").writeText("stub")
        File(dir, "WINMM.DLL").writeText("stub")
        File(dir, "dinput8.dll").writeText("stub")
        File(dir, "d3d9.dll").writeText("must-exclude")
        File(dir, "dxgi.dll").writeText("must-exclude")
        File(dir, "ddraw.dll").writeText("must-exclude")
        File(dir, "unrelated.dll").writeText("ignore")

        val found = PrismGameCompatEngine.detectLocalProxyDlls(dir)
        assertEquals(listOf("dinput8", "version", "winmm"), found)

        val merged = PrismGameCompatEngine.mergeDllOverrides("lsteamclient=;version=b", found)
        assertEquals("lsteamclient=;version=b;dinput8,winmm=n,b", merged)
    }

    @Test
    fun compatEngineDetectsVisualNovelAndStrategyEngines() {
        val krkrDir = tempFolder.newFolder("krkr_title")
        val krkrExe = File(krkrDir, "Game.exe").apply { writeText("exe") }
        File(krkrDir, "data.xp3").writeText("xp3")
        File(krkrDir, "シナリオ.xp3").writeText("jp")
        val vn = PrismGameCompatEngine.detectGameProfile(krkrExe)
        assertEquals(PrismGameCompatEngine.SceneProfile.GALGAME, vn.profile)
        assertEquals("Kirikiri", vn.engineLabel)
        assertTrue(vn.suggestJapaneseLocale)

        // Adding a Chinese patch proxy DLL suppresses forcing Japanese locale
        File(krkrDir, "version.dll").writeText("chs-hook")
        val vnCn = PrismGameCompatEngine.detectGameProfile(krkrExe)
        assertFalse(vnCn.suggestJapaneseLocale)

        val sanDir = tempFolder.newFolder("san10_title")
        val sanExe = File(sanDir, "San10PK.exe").apply { writeText("exe") }
        val slg = PrismGameCompatEngine.detectGameProfile(sanExe)
        assertEquals(PrismGameCompatEngine.SceneProfile.STRATEGY_RETRO, slg.profile)
        assertEquals("KOEI Strategy", slg.engineLabel)
    }

    @Test
    fun crashRecoveryPersistsAcrossProcessRestart() {
        val ctx = org.robolectric.RuntimeEnvironment.getApplication()
        PrismCrashRecovery.clear(ctx)
        PrismCrashRecovery.recordManualRescue(ctx, "/tmp/demo.desktop", 1, "DemoVN", 4200L)
        val restored = PrismCrashRecovery.consumePending(ctx)
        assertEquals("/tmp/demo.desktop", restored?.shortcutPath)
        assertEquals("DemoVN", restored?.gameName)
        assertEquals(1, restored?.containerId)
        assertTrue(restored?.blackScreenNoWindow == true)
        assertEquals(null, PrismCrashRecovery.consumePending(ctx))
    }
}
