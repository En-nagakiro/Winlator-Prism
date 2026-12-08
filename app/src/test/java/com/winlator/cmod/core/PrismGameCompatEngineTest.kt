package com.winlator.cmod.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class PrismGameCompatEngineTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    // -------------------------------------------------------------------------
    // 1. analyzePathWarning: Galgame path keyword false-positive guards
    // -------------------------------------------------------------------------

    @Test
    fun analyzePathWarningDoesNotFlagUnrelatedPathsAsGalgame() {
        val gogGalaxy = PrismGameCompatEngine.analyzePathWarning(
            "D:\\GOG Galaxy\\Games\\Witcher3\\witcher3.exe"
        )
        assertTrue(gogGalaxy.isOnExternalDDrive)
        assertFalse("GOG Galaxy must not match 'gal' as galgame", gogGalaxy.isSmallFileGalgameHint)

        val galactic = PrismGameCompatEngine.analyzePathWarning(
            "D:\\Games\\Galactic Civilizations IV\\GC4.exe"
        )
        assertFalse(galactic.isSmallFileGalgameHint)

        val witchSpringCn = PrismGameCompatEngine.analyzePathWarning(
            "D:\\Games\\魔女之泉R 汉化版\\WitchSpringR.exe"
        )
        assertTrue(witchSpringCn.hasNonAscii)
        assertFalse("Generic '魔女'/'汉化' must not trigger galgame hint", witchSpringCn.isSmallFileGalgameHint)

        val taiwuYishilu = PrismGameCompatEngine.analyzePathWarning(
            "D:\\Games\\太吾异世录\\太吾异世录.exe"
        )
        assertTrue(taiwuYishilu.hasNonAscii)
        assertFalse(taiwuYishilu.isSmallFileGalgameHint)

        val bgImage = PrismGameCompatEngine.analyzePathWarning(
            "D:\\Games\\BgImageEditor\\editor.exe"
        )
        assertFalse("Substring 'bgi' inside 'BgImageEditor' must not match BGI", bgImage.isSmallFileGalgameHint)
    }

    @Test
    fun analyzePathWarningStillDetectsGenuineGalgamePathsAndDirectories() {
        val galDir = tempFolder.newFolder("senren_dir")
        File(galDir, "data.xp3").writeText("xp3")

        val byToken = PrismGameCompatEngine.analyzePathWarning("D:\\Gal\\MyVN\\start.exe")
        assertTrue(byToken.isSmallFileGalgameHint)

        val byGalgameWord = PrismGameCompatEngine.analyzePathWarning("D:\\Galgame\\SenrenBanka\\SenrenBanka.exe")
        assertTrue(byGalgameWord.isSmallFileGalgameHint)

        val byCnTitle = PrismGameCompatEngine.analyzePathWarning("D:\\Games\\千恋万花\\SenrenBanka.exe")
        assertTrue(byCnTitle.isSmallFileGalgameHint)

        val byDirContent = PrismGameCompatEngine.analyzePathWarning("D:\\Games\\UnknownVN\\start.exe", galDir)
        assertTrue(byDirContent.isSmallFileGalgameHint)
    }

    // -------------------------------------------------------------------------
    // 2. detectGameProfile: Negative false-positive guards
    // -------------------------------------------------------------------------

    @Test
    fun detectGameProfileDoesNotMisclassifyModernAndUnrelatedGames() {
        // 1. Taiko no Tatsujin (modern rhythm game) must NOT trigger Taikou 5 / CNC-DDraw
        val taikoPlainDir = tempFolder.newFolder("TaikoNoTatsujin")
        val taikoExe = File(taikoPlainDir, "TaikoNoTatsujin.exe").apply { writeBytes(byteArrayOf(1)) }
        val taikoPlainResult = PrismGameCompatEngine.detectGameProfile(taikoExe)
        assertNull("TaikoNoTatsujin.exe must not match STRATEGY_RETRO", taikoPlainResult.profile)

        // Passing directory itself named TaikoNoTatsujin must not treat folder name as exe name
        assertNull(PrismGameCompatEngine.detectGameProfile(taikoPlainDir).profile)

        val taikoUnityDir = tempFolder.newFolder("TaikoUnity")
        File(taikoUnityDir, "UnityPlayer.dll").writeText("unity")
        val taikoUnityExe = File(taikoUnityDir, "TaikoNoTatsujin.exe").apply { writeBytes(byteArrayOf(1)) }
        val taikoUnityResult = PrismGameCompatEngine.detectGameProfile(taikoUnityExe)
        assertEquals(PrismGameCompatEngine.SceneProfile.ACTION_3D, taikoUnityResult.profile)
        assertEquals("Unity", taikoUnityResult.engineLabel)

        // 2. Counter-Strike 2 (cs2.exe) must NOT trigger CatSystem2 / GALGAME
        val cs2Dir = tempFolder.newFolder("cs2_win64")
        File(cs2Dir, "engine2.dll").writeText("s2")
        File(cs2Dir, "tier0.dll").writeText("s2")
        File(cs2Dir, "scene.int").writeText("dummy")
        val cs2Exe = File(cs2Dir, "cs2.exe").apply { writeBytes(byteArrayOf(1)) }
        val cs2Result = PrismGameCompatEngine.detectGameProfile(cs2Exe)
        assertNull("Source 2 cs2.exe must not match CatSystem2", cs2Result.profile)

        val cs2MinimalDir = tempFolder.newFolder("cs2_minimal")
        File(cs2MinimalDir, "custom.int").writeText("dummy")
        val cs2MinimalExe = File(cs2MinimalDir, "cs2.exe").apply { writeBytes(byteArrayOf(1)) }
        assertNull(
            "cs2.exe with an unrelated .int file must not match CatSystem2",
            PrismGameCompatEngine.detectGameProfile(cs2MinimalExe).profile
        )

        // 3. Unreal game with .int localization files must NOT trigger CatSystem2
        val unrealRoot = tempFolder.newFolder("UnrealGame")
        File(unrealRoot, "Engine/Binaries").mkdirs()
        val unrealBin = File(unrealRoot, "MyGame/Binaries/Win64").apply { mkdirs() }
        File(unrealBin, "scene.int").writeText("loc")
        val unrealExe = File(unrealBin, "MyGame-Win64-Shipping.exe").apply { writeBytes(byteArrayOf(1)) }
        val unrealResult = PrismGameCompatEngine.detectGameProfile(unrealExe)
        assertEquals(PrismGameCompatEngine.SceneProfile.ACTION_3D, unrealResult.profile)
        assertEquals("Unreal", unrealResult.engineLabel)

        // 4. Unity game with GameData folder + .pack file (e.g. Taiwu) must NOT trigger QLIE
        val taiwuUnityDir = tempFolder.newFolder("TaiwuUnity")
        File(taiwuUnityDir, "UnityPlayer.dll").writeText("unity")
        File(taiwuUnityDir, "GameData").mkdirs()
        File(taiwuUnityDir, "GameData/data0.pack").writeText("pack")
        val taiwuUnityExe = File(taiwuUnityDir, "The Scroll Of Taiwu.exe").apply { writeBytes(byteArrayOf(1)) }
        val taiwuUnityResult = PrismGameCompatEngine.detectGameProfile(taiwuUnityExe)
        assertEquals(PrismGameCompatEngine.SceneProfile.ACTION_3D, taiwuUnityResult.profile)
        assertEquals("Unity", taiwuUnityResult.engineLabel)

        // 5. Plain unknown title (太吾异世录) has no profile override
        val taiwuYishiluDir = tempFolder.newFolder("TaiwuYishilu")
        val taiwuYishiluExe = File(taiwuYishiluDir, "太吾异世录.exe").apply { writeBytes(byteArrayOf(1)) }
        val taiwuYishiluResult = PrismGameCompatEngine.detectGameProfile(taiwuYishiluExe)
        assertNull(taiwuYishiluResult.profile)
        assertNull(taiwuYishiluResult.engineLabel)

        // 6. Unrelated HD_Launcher.exe (without Heroes 3 files) must NOT trigger Heroes / Classic SLG
        val genericHdDir = tempFolder.newFolder("GenericHD")
        val genericHdExe = File(genericHdDir, "HD_Launcher.exe").apply { writeBytes(byteArrayOf(1)) }
        assertNull(PrismGameCompatEngine.detectGameProfile(genericHdExe).profile)

        // 7. Single generic data01.arc (e.g. Capcom archive) without BGI corroboration must NOT trigger BGI
        val capcomDir = tempFolder.newFolder("CapcomArc")
        File(capcomDir, "data01.arc").writeText("arc")
        val capcomExe = File(capcomDir, "Game3D.exe").apply { writeBytes(byteArrayOf(1)) }
        assertNull(PrismGameCompatEngine.detectGameProfile(capcomExe).profile)
    }

    // -------------------------------------------------------------------------
    // 3. detectGameProfile: True-positive engine detection & locale cues
    // -------------------------------------------------------------------------

    @Test
    fun detectGameProfileAccuratelyIdentifiesRealVisualNovelAndRetroEngines() {
        // Kirikiri + Japanese kana + non-patch word 'benchmarks.txt' still suggests ja_JP
        val krkrDir = tempFolder.newFolder("krkr_jp")
        File(krkrDir, "data.xp3").writeText("xp3")
        File(krkrDir, "benchmarks.txt").writeText("not a chs patch")
        val krkrExe = File(krkrDir, "ゲーム.exe").apply { writeBytes(byteArrayOf(1)) }
        val krkrRes = PrismGameCompatEngine.detectGameProfile(krkrExe)
        assertEquals(PrismGameCompatEngine.SceneProfile.GALGAME, krkrRes.profile)
        assertEquals("Kirikiri", krkrRes.engineLabel)
        assertTrue("Word 'benchmarks.txt' must not suppress Japanese locale hint", krkrRes.suggestJapaneseLocale)

        // Genuine _chs patch suppresses Japanese locale suggestion
        val siglusDir = tempFolder.newFolder("siglus_chs")
        File(siglusDir, "ゲーム.pck").writeText("pck")
        val siglusExe = File(siglusDir, "SiglusEngine_chs.exe").apply { writeBytes(byteArrayOf(1)) }
        val siglusRes = PrismGameCompatEngine.detectGameProfile(siglusExe)
        assertEquals(PrismGameCompatEngine.SceneProfile.GALGAME, siglusRes.profile)
        assertEquals("SiglusEngine", siglusRes.engineLabel)
        assertFalse(siglusRes.suggestJapaneseLocale)

        // Real BGI / Ethornell
        val bgiDir = tempFolder.newFolder("bgi_real")
        File(bgiDir, "sysgrp.arc").writeText("bgi")
        val bgiRes = PrismGameCompatEngine.detectGameProfile(File(bgiDir, "Aokana.exe"))
        assertEquals(PrismGameCompatEngine.SceneProfile.GALGAME, bgiRes.profile)
        assertEquals("BGI / Ethornell", bgiRes.engineLabel)

        // Real QLIE (GameData/*.pack)
        val qlieDir = tempFolder.newFolder("qlie_real")
        File(qlieDir, "GameData").mkdirs()
        File(qlieDir, "GameData/data0.pack").writeText("qlie")
        val qlieRes = PrismGameCompatEngine.detectGameProfile(File(qlieDir, "game.exe"))
        assertEquals(PrismGameCompatEngine.SceneProfile.GALGAME, qlieRes.profile)
        assertEquals("QLIE", qlieRes.engineLabel)

        // Real CatSystem2 (Grisaia)
        val cs2VnDir = tempFolder.newFolder("catsystem2_real")
        File(cs2VnDir, "scene.int").writeText("cs2")
        val cs2VnRes = PrismGameCompatEngine.detectGameProfile(File(cs2VnDir, "Grisaia.exe"))
        assertEquals(PrismGameCompatEngine.SceneProfile.GALGAME, cs2VnRes.profile)
        assertEquals("CatSystem2", cs2VnRes.engineLabel)

        // Real Taikou Risshiden V (Taiko5.exe)
        val taiko5Dir = tempFolder.newFolder("taiko5_real")
        val taiko5Res = PrismGameCompatEngine.detectGameProfile(File(taiko5Dir, "Taiko5.exe"))
        assertEquals(PrismGameCompatEngine.SceneProfile.STRATEGY_RETRO, taiko5Res.profile)
        assertEquals("Classic 2D / DDraw", taiko5Res.engineLabel)

        // Real KOEI San11PK
        val san11Dir = tempFolder.newFolder("san11_real")
        val san11Res = PrismGameCompatEngine.detectGameProfile(File(san11Dir, "San11PK.exe"))
        assertEquals(PrismGameCompatEngine.SceneProfile.STRATEGY_RETRO, san11Res.profile)
        assertEquals("KOEI Strategy", san11Res.engineLabel)

        // Real Heroes 3 HD_Launcher.exe corroborated by Data/H3bitmap.lod
        val h3Dir = tempFolder.newFolder("heroes3_real")
        File(h3Dir, "Data").mkdirs()
        File(h3Dir, "Data/H3bitmap.lod").writeText("lod")
        val h3Res = PrismGameCompatEngine.detectGameProfile(File(h3Dir, "HD_Launcher.exe"))
        assertEquals(PrismGameCompatEngine.SceneProfile.STRATEGY_RETRO, h3Res.profile)
        assertEquals("Heroes / Classic SLG", h3Res.engineLabel)
    }
}
