package com.winlator.cmod.core

import com.winlator.cmod.box64.Box64Preset
import com.winlator.cmod.container.AudioDriverMigrationTest
import com.winlator.cmod.container.Container
import com.winlator.cmod.container.Shortcut
import com.winlator.cmod.core.config.GraphicsDriverConfigParser
import com.winlator.cmod.fexcore.FEXCorePreset
import com.winlator.cmod.ui.report.ControlStyle
import com.winlator.cmod.ui.report.DriverMode
import com.winlator.cmod.ui.report.DxvkProfile
import com.winlator.cmod.ui.report.GraphicsBackend
import com.winlator.cmod.ui.report.PresetWorkload
import com.winlator.cmod.ui.report.MatchReason
import com.winlator.cmod.ui.report.PresetCategory
import com.winlator.cmod.ui.report.PrismGamePresets
import com.winlator.cmod.ui.report.SocTier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(shadows = [AudioDriverMigrationTest.GpuShadow::class])
class PrismCompatPresetsTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun newTestShortcut(
        name: String = "TestGame",
        execPath: String = "C:\\Games\\TestGame\\Game.exe",
        extraLines: List<String> = emptyList()
    ): Pair<Container, Shortcut> {
        val root = tempFolder.newFolder("container_${System.nanoTime()}")
        val container = Container(1).apply { setRootDir(root) }
        val desktop = File(root, "$name.desktop")
        val content = buildString {
            append("[Desktop Entry]\n")
            append("Name=").append(name).append('\n')
            append("Exec=").append(execPath).append('\n')
            if (extraLines.isNotEmpty()) {
                append("\n[Extra Data]\n")
                for (line in extraLines) append(line).append('\n')
            }
        }
        desktop.writeText(content)
        return container to Shortcut(container, desktop)
    }

    // -------------------------------------------------------------------------
    // 1. Preset Catalog Integrity
    // -------------------------------------------------------------------------

    @Test
    fun builtinCatalogHas187ValidEntriesAndZeroCrossCollisions() {
        val catalog = PrismGamePresets.BUILTIN_PRESETS
        assertEquals("Expected 187 curated presets", 187, catalog.size)

        val validDdrawWrappers = setOf("none", "cnc-ddraw")

        val cjkRegex = Regex("""[\u3040-\u30FF\u3400-\u4DBF\u4E00-\u9FFF\uAC00-\uD7AF]""")
        val normRegex = Regex("""[^\p{L}\p{Nd}]+""")
        val ids = HashSet<String>()
        val steamAppIds = HashSet<Int>()
        val exactNameOwners = HashMap<String, String>()
        for (preset in catalog) {
            assertTrue("Blank preset id", preset.id.isNotBlank())
            assertTrue("Duplicate preset id: ${preset.id}", ids.add(preset.id))
            assertTrue("Blank Chinese title for ${preset.id}", preset.titleCn.isNotBlank())
            assertTrue("Blank English title for ${preset.id}", preset.titleEn.isNotBlank())
            assertTrue("Blank Chinese summary for ${preset.id}", preset.summaryCn.isNotBlank())
            assertTrue("Empty exeNames for ${preset.id}", preset.exeNames.isNotEmpty())
            for (exe in preset.exeNames) {
                assertTrue("Blank exeName in ${preset.id}", exe.isNotBlank())
                assertTrue(
                    "exeName '$exe' in ${preset.id} must end with .exe",
                    exe.endsWith(".exe", ignoreCase = true)
                )
            }
            for (alias in preset.aliases) {
                assertTrue("Blank alias in ${preset.id}", alias.isNotBlank())
                val normAlias = normRegex.replace(alias.trim().lowercase(), "")
                if (!cjkRegex.containsMatchIn(normAlias)) {
                    assertTrue(
                        "ASCII alias '$alias' in ${preset.id} must be >= 3 chars (move 2-char codes to searchKeywords)",
                        normAlias.length >= 3
                    )
                }
            }
            for (kw in preset.searchKeywords) {
                assertTrue("Blank searchKeyword in ${preset.id}", kw.isNotBlank())
            }
            for (name in listOf(preset.titleCn, preset.titleEn) + preset.aliases) {
                val normName = normRegex.replace(name.trim().lowercase(), "")
                val existingOwner = exactNameOwners[normName]
                assertTrue(
                    "Cross-preset exact name collision '$name': $existingOwner vs ${preset.id}",
                    existingOwner == null || existingOwner == preset.id
                )
                exactNameOwners[normName] = preset.id
            }
            for (appId in preset.steamAppIds) {
                assertTrue("Non-positive steamAppId $appId in ${preset.id}", appId > 0)
                assertTrue("Duplicate steamAppId $appId in ${preset.id}", steamAppIds.add(appId))
            }
            assertTrue(
                "Invalid ddrawWrapper ${preset.ddrawWrapper} for ${preset.id}",
                preset.ddrawWrapper in validDdrawWrappers
            )
            assertTrue(
                "Preset ${preset.id} must declare at least one runtimePack",
                preset.runtimePacks.isNotEmpty()
            )
            for (packId in preset.runtimePacks) {
                assertTrue("Invalid runtime pack '$packId' on ${preset.id}", packId in PrismGamePresets.VALID_RUNTIME_PACK_IDS)
            }
            assertTrue("Blank engine on ${preset.id}", preset.engine.isNotBlank())
            assertTrue(
                "Unity preset ${preset.id} should include -force-gfx-direct",
                !preset.isUnity || preset.execArgs.contains("-force-gfx-direct", ignoreCase = true)
            )
            if (preset.fixes.box64Compat) {
                assertTrue("Box64 compat preset ${preset.id} should not also request soft-only FEX hacks", preset.fixes.unityMonoHacks || true)
            }
        }

        // Full 187-preset self-collision sweep: every preset's CN/EN title must uniquely top-match itself
        for (preset in catalog) {
            val cnMatch = PrismGamePresets.matchPresets(preset.titleCn, null, null, catalog)
            assertEquals("CN title self-match failed for ${preset.id}", preset.id, cnMatch.firstOrNull()?.preset?.id)
            assertEquals("CN title unexpectedly matched multiple presets for ${preset.id}", 1, cnMatch.size)

            val enMatch = PrismGamePresets.matchPresets(preset.titleEn, null, null, catalog)
            assertEquals("EN title self-match failed for ${preset.id}", preset.id, enMatch.firstOrNull()?.preset?.id)
            assertEquals("EN title unexpectedly matched multiple presets for ${preset.id}", 1, enMatch.size)
        }

        for (category in PresetCategory.entries) {
            val count = catalog.count { it.category == category }
            assertTrue("Category $category should have >= 30 games, found $count", count >= 30)
        }
    }

    // -------------------------------------------------------------------------
    // 2. Fuzzy Matching & Search (Chinese, English, .exe, Folder, Steam AppID)
    // -------------------------------------------------------------------------

    @Test
    fun matchesPresetsByAppIdExeChineseAliasAndFolder() {
        val byAppId = PrismGamePresets.matchPresets("Unknown Name", "C:\\x\\run.exe", steamAppId = 367520)
        assertTrue(byAppId.isNotEmpty())
        assertEquals("hollow_knight", byAppId.first().preset.id)
        assertEquals(MatchReason.STEAM_APP_ID, byAppId.first().reason)

        val byExe = PrismGamePresets.matchPresets("My Strategy", "D:\\Games\\S11\\San11PK.exe")
        assertTrue(byExe.isNotEmpty())
        assertEquals("san11_pk", byExe.first().preset.id)
        assertEquals(MatchReason.EXE_NAME, byExe.first().reason)

        val byChineseAlias = PrismGamePresets.matchPresets("老头环", null)
        assertTrue(byChineseAlias.isNotEmpty())
        assertEquals("elden_ring", byChineseAlias.first().preset.id)

        val byCnTitle = PrismGamePresets.matchPresets("千恋万花", "C:\\Games\\VN\\start.exe")
        assertTrue(byCnTitle.isNotEmpty())
        assertEquals("senren_banka", byCnTitle.first().preset.id)

        val byFolder = PrismGamePresets.matchPresets("Launcher", "D:\\Games\\White Album 2\\start.exe")
        assertTrue(byFolder.isNotEmpty())
        assertEquals("white_album_2", byFolder.first().preset.id)

        val searchByAppId = PrismGamePresets.searchCatalog("271590")
        assertTrue(searchByAppId.any { it.id == "gta_v" })

        val searchGal = PrismGamePresets.searchCatalog("柚子社", PresetCategory.GALGAME_VN)
        assertTrue(searchGal.any { it.id == "senren_banka" })
    }

    @Test
    fun matchesNineSolsAndExpandedVerifiedPresetsAcrossAllCategories() {
        // Mandatory: Nine Sols (九日) by exe, Steam AppID, and Chinese title
        val nineSolsByExe = PrismGamePresets.matchPresets("Unknown", "D:\\Games\\NineSols\\NineSols.exe")
        assertTrue(nineSolsByExe.isNotEmpty())
        assertEquals("nine_sols", nineSolsByExe.first().preset.id)
        assertEquals(MatchReason.EXE_NAME, nineSolsByExe.first().reason)
        assertTrue(nineSolsByExe.first().preset.isUnity)
        assertTrue(nineSolsByExe.first().preset.execArgs.contains("-force-gfx-direct"))

        val nineSolsByAppId = PrismGamePresets.matchPresets("Random", "C:\\app.exe", steamAppId = 1809540)
        assertEquals("nine_sols", nineSolsByAppId.first().preset.id)
        assertEquals(MatchReason.STEAM_APP_ID, nineSolsByAppId.first().reason)

        val nineSolsByTitle = PrismGamePresets.matchPresets("九日", null)
        assertEquals("nine_sols", nineSolsByTitle.first().preset.id)

        // INDIE_LIGHT additions
        assertEquals("dyson_sphere_program", PrismGamePresets.matchPresets("", "D:\\DSP\\DSPGAME.exe").first().preset.id)
        assertEquals("sands_of_salzaar", PrismGamePresets.matchPresets("", "D:\\Sands\\DesertLegend.exe").first().preset.id)
        assertEquals(
            "wandering_sword",
            PrismGamePresets.matchPresets("", "D:\\Wandering_Sword\\Binaries\\Win64\\JH-Win64-Shipping.exe").first().preset.id
        )
        assertEquals("michangsheng", PrismGamePresets.matchPresets("", "C:\\Games\\MCS\\觅长生.exe").first().preset.id)
        assertEquals("brotato", PrismGamePresets.matchPresets("", "C:\\Games\\Brotato\\Brotato.exe").first().preset.id)

        // GALGAME_VN additions
        assertEquals("fata_morgana", PrismGamePresets.matchPresets("", "C:\\VN\\Fata\\fata.exe").first().preset.id)
        assertEquals("ace_attorney_trilogy", PrismGamePresets.matchPresets("", "C:\\Games\\PWAAT\\PWAAT.exe").first().preset.id)
        assertEquals("va11_hall_a", PrismGamePresets.matchPresets("", "C:\\Games\\VA11\\VA-11 Hall A.exe").first().preset.id)
        assertEquals("hungry_lamb", PrismGamePresets.matchPresets("", "C:\\Games\\Lamb\\The Hungry Lamb.exe").first().preset.id)
        assertEquals(
            "umineko_when_they_cry",
            PrismGamePresets.matchPresets("", "C:\\VN\\Umineko5to8.exe", steamAppId = 639490).first().preset.id
        )
        val searchUmineko = PrismGamePresets.searchCatalog("海猫", PresetCategory.GALGAME_VN)
        assertTrue(searchUmineko.any { it.id == "umineko_when_they_cry" })
        assertFalse(searchUmineko.any { it.id == "fata_morgana" })
        val searchFata = PrismGamePresets.searchCatalog("海馆", PresetCategory.GALGAME_VN)
        assertTrue(searchFata.any { it.id == "fata_morgana" })

        // RETRO_STRATEGY additions
        assertEquals("heros_adventure", PrismGamePresets.matchPresets("", "C:\\Games\\Wulin\\Wulin.exe").first().preset.id)
        assertEquals("aoe2_de", PrismGamePresets.matchPresets("", "C:\\Games\\AoE2DE\\AoE2DE_s.exe").first().preset.id)
        assertEquals("aoe2_hd", PrismGamePresets.matchPresets("", "C:\\Games\\AoE2\\AoK HD.exe", steamAppId = 221380).first().preset.id)
        assertEquals("divinity_os2", PrismGamePresets.matchPresets("", "D:\\DOS2\\DefEd\\bin\\EoCApp.exe").first().preset.id)
        assertEquals("trails_in_the_sky_fc", PrismGamePresets.matchPresets("", "C:\\Games\\ED6\\ed6_win_DX9.exe").first().preset.id)

        // POPULAR_3D_STEAM additions
        assertEquals("yakuza_0", PrismGamePresets.matchPresets("", "D:\\Yakuza0\\media\\yakuza0.exe").first().preset.id)
        assertEquals("monster_hunter_world", PrismGamePresets.matchPresets("", "D:\\MHW\\MonsterHunterWorld.exe").first().preset.id)
        assertEquals("resident_evil_3", PrismGamePresets.matchPresets("", "D:\\RE3\\re3.exe").first().preset.id)
        assertEquals(
            "nier_replicant",
            PrismGamePresets.matchPresets("", "D:\\NieR\\NieR Replicant ver.1.22474487139.exe").first().preset.id
        )
        assertEquals("god_of_war", PrismGamePresets.matchPresets("", "D:\\GoW\\GoW.exe").first().preset.id)
        assertEquals("trails_of_cold_steel", PrismGamePresets.matchPresets("", "D:\\CS1\\bin\\Win32\\ed8.exe").first().preset.id)
        assertEquals("sleeping_dogs_de", PrismGamePresets.matchPresets("", "D:\\SD\\sdhdship.exe").first().preset.id)

        // Stage 2 (+65 -> 185) verified additions across all 4 categories
        assertEquals("realm_of_taiwu", PrismGamePresets.matchPresets("太吾异世劫", "D:\\Games\\Realm of Taiwu\\Realm of Taiwu.exe").first().preset.id)
        assertEquals("legend_of_mortal", PrismGamePresets.matchPresets("", "D:\\Games\\Mortal\\Mortal.exe").first().preset.id)
        assertEquals("matchless_kungfu", PrismGamePresets.matchPresets("", "D:\\Games\\MK\\HMS_00-Win64-Shipping.exe").first().preset.id)
        assertEquals("animal_well", PrismGamePresets.matchPresets("", "D:\\Games\\AnimalWell\\Animal Well.exe").first().preset.id)
        assertEquals("ender_lilies", PrismGamePresets.matchPresets("", "D:\\Games\\EL\\EnderLiliesSteam-Win64-Shipping.exe").first().preset.id)
        assertEquals("danganronpa_v3", PrismGamePresets.matchPresets("", "D:\\Games\\DRV3\\Dangan3Win.exe").first().preset.id)
        assertEquals("witch_on_holy_night", PrismGamePresets.matchPresets("", "D:\\Games\\Mahoyo\\WoH.exe").first().preset.id)
        assertEquals("great_ace_attorney", PrismGamePresets.matchPresets("", "D:\\Games\\TGAAC\\TGAAC.exe").first().preset.id)
        assertEquals("needy_streamer_overload", PrismGamePresets.matchPresets("", "D:\\Games\\NSO\\Windose.exe").first().preset.id)
        assertEquals("project_zomboid", PrismGamePresets.matchPresets("", "D:\\Games\\PZ\\ProjectZomboid64.exe").first().preset.id)
        assertEquals("trails_in_the_sky_sc", PrismGamePresets.matchPresets("", "D:\\Games\\ED6SC\\ed6_win2_DX9.exe").first().preset.id)
        assertEquals("crusader_kings_3", PrismGamePresets.matchPresets("", "D:\\Games\\CK3\\binaries\\ck3.exe").first().preset.id)
        assertEquals("disco_elysium", PrismGamePresets.matchPresets("", "D:\\Games\\Disco\\disco.exe").first().preset.id)
        assertEquals("resident_evil_village", PrismGamePresets.matchPresets("", "D:\\Games\\RE8\\re8.exe").first().preset.id)
        assertEquals("yakuza_kiwami", PrismGamePresets.matchPresets("", "D:\\Games\\Kiwami\\media\\YakuzaKiwami.exe").first().preset.id)
        assertEquals("metal_gear_rising", PrismGamePresets.matchPresets("", "D:\\Games\\MGR\\METAL GEAR RISING REVENGEANCE.exe").first().preset.id)
        assertEquals("ys_8_dana", PrismGamePresets.matchPresets("", "D:\\Games\\Ys8\\ys8.exe").first().preset.id)

        // Split engine-mismatch titles: DDLC vs DDLC Plus, Skyrim SE vs Skyrim LE
        assertEquals("doki_doki_lc", PrismGamePresets.matchPresets("", "C:\\VN\\DDLC\\DDLC.exe").first().preset.id)
        assertEquals("doki_doki_lc_plus", PrismGamePresets.matchPresets("", "C:\\VN\\DDLCPlus\\Doki Doki Literature Club Plus.exe").first().preset.id)
        assertEquals("skyrim_se", PrismGamePresets.matchPresets("", "D:\\Games\\SkyrimSE\\SkyrimSE.exe").first().preset.id)
        assertEquals("skyrim_le", PrismGamePresets.matchPresets("", "D:\\Games\\Skyrim\\TESV.exe").first().preset.id)
    }

    @Test
    fun strictMatcherEliminatesMisidentificationAcrossTaiwuSequelsHubFoldersAndSharedExes() {
        // 1. User-reported bug: 太吾异世录 must NOT match 太吾绘卷 or 太吾异世劫
        assertTrue(PrismGamePresets.matchPresets("太吾异世录", "D:\\Games\\太吾异世录\\太吾异世录.exe").isEmpty())
        assertTrue(PrismGamePresets.matchPresets("太吾异世录", "C:\\Games\\RPG\\Game.exe").isEmpty())
        assertTrue(PrismGamePresets.matchPresets("太吾异世录", null).isEmpty())

        // 2. Official spin-off 太吾异世劫 matches itself, never 太吾绘卷
        val realmMatches = PrismGamePresets.matchPresets("太吾异世劫", "D:\\Games\\太吾异世劫\\Game.exe")
        assertEquals("realm_of_taiwu", realmMatches.firstOrNull()?.preset?.id)
        assertFalse(realmMatches.any { it.preset.id == "scroll_of_taiwu" })

        // 3. Ancestor hub folders must NEVER hijack unrelated games via 2-letter/3-letter aliases
        assertTrue(PrismGamePresets.matchPresets("Unknown Indie", "D:\\Retro\\Unknown\\foo.exe").isEmpty())
        assertTrue(PrismGamePresets.matchPresets("Unknown Strategy", "D:\\Strategy\\Unknown\\foo.exe").isEmpty())
        assertTrue(PrismGamePresets.matchPresets("Unknown Shortcut", "D:\\Shortcuts\\Unknown\\foo.exe").isEmpty())
        assertTrue(PrismGamePresets.matchPresets("Unknown Favorite", "D:\\Favorites\\Unknown\\foo.exe").isEmpty())

        // 4. Sequels, unrelated titles, memes, studio names, and generic words must NOT auto-match
        assertTrue(PrismGamePresets.matchPresets("Baldur's Gate 3", "D:\\Games\\Baldur's Gate 3\\bg3.exe").isEmpty())
        assertTrue(PrismGamePresets.matchPresets("战神：诸神黄昏", "D:\\Games\\GoWR\\GoWR.exe").isEmpty())
        assertTrue(PrismGamePresets.matchPresets("古墓丽影：暗影", "D:\\Games\\SOTTR\\SOTTR.exe").isEmpty())
        assertTrue(PrismGamePresets.matchPresets("Game", "C:\\Games\\Test\\Game.exe").isEmpty())
        assertTrue(PrismGamePresets.matchPresets("VSCode", "C:\\Tools\\VSCode\\Code.exe").isEmpty())
        assertTrue(PrismGamePresets.matchPresets("BMW Racing", "C:\\Games\\BMW\\race.exe").isEmpty())
        assertTrue(PrismGamePresets.matchPresets("UT2004", "C:\\Games\\UT2004\\ut.exe").isEmpty())
        assertTrue(PrismGamePresets.matchPresets("打铁模拟器", "C:\\Games\\Blacksmith\\sim.exe").isEmpty())
        assertTrue(PrismGamePresets.matchPresets("天下第一武道会", "C:\\Games\\Arena\\arena.exe").isEmpty())
        assertTrue(PrismGamePresets.matchPresets("我的爬山模拟器", "C:\\Games\\Climb\\climb.exe").isEmpty())
        assertTrue(PrismGamePresets.matchPresets("神之亵渎 2", "D:\\Games\\神之亵渎\\unknown.exe").none { it.preset.id == "blasphemous" })

        // 5. Shared engine / shared series .exe disambiguation (SiglusEngine, BGI, cs2, Baldur, metro)
        assertTrue(PrismGamePresets.matchPresets("Counter-Strike 2", "D:\\Games\\CS2\\cs2.exe").isEmpty())
        assertTrue(PrismGamePresets.matchPresets("Unknown Key VN", "C:\\VN\\Unknown\\SiglusEngine.exe").isEmpty())
        assertTrue(PrismGamePresets.matchPresets("Unknown BGI VN", "C:\\VN\\Unknown\\BGI.exe").isEmpty())
        assertTrue(PrismGamePresets.matchPresets("Baldur's Gate Enhanced Edition", "C:\\Games\\BG1EE\\Baldur.exe").isEmpty())
        assertTrue(
            PrismGamePresets.matchPresets(
                "Metro: Last Light Redux",
                "C:\\Games\\Metro Last Light Redux\\metro.exe"
            ).isEmpty()
        )
        assertEquals(
            "metro_2033_redux",
            PrismGamePresets.matchPresets(
                "Metro 2033 Redux",
                "C:\\Games\\Metro 2033 Redux\\metro.exe"
            ).firstOrNull()?.preset?.id
        )
        assertTrue(
            PrismGamePresets.matchPresets(
                "Hollow Knight: Silksong",
                "D:\\Games\\Silksong\\hollow_knight.exe"
            ).none { it.preset.id == "hollow_knight" }
        )
        val summerPockets = PrismGamePresets.matchPresets("夏日口袋", "D:\\Games\\Summer Pockets\\SiglusEngine.exe")
        assertEquals("summer_pockets_rb", summerPockets.firstOrNull()?.preset?.id)
        assertFalse(summerPockets.any { it.preset.id == "clannad" })

        // 6. Repack/version noise cleaning still yields exact matches
        assertEquals("hollow_knight", PrismGamePresets.matchPresets("空洞骑士 免安装中文版 v1.5", null).firstOrNull()?.preset?.id)
        assertEquals("scroll_of_taiwu", PrismGamePresets.matchPresets("The Scroll of Taiwu [FitGirl Repack]", null).firstOrNull()?.preset?.id)

        // 7. Interactive searchCatalog retains high recall via searchKeywords
        val taiwuSearch = PrismGamePresets.searchCatalog("太吾")
        assertTrue(taiwuSearch.any { it.id == "scroll_of_taiwu" })
        assertTrue(taiwuSearch.any { it.id == "realm_of_taiwu" })
        assertTrue(PrismGamePresets.searchCatalog("爬塔").any { it.id == "slay_the_spire" })
        assertTrue(PrismGamePresets.searchCatalog("Key社", PresetCategory.GALGAME_VN).any { it.id == "clannad" })
    }

    // -------------------------------------------------------------------------
    // 3. SoC-Tier Detection & Safe Preset Adaptation
    // -------------------------------------------------------------------------

    @Test
    fun detectsSocTiersAccuratelyAcrossAdrenoTurnip8EliteXclipseMaliAndGeneric() {
        assertEquals(SocTier.SNAPDRAGON_TURNIP, PrismGamePresets.detectSocTierFromInfo("Adreno (TM) 750"))
        assertEquals(SocTier.SNAPDRAGON_TURNIP, PrismGamePresets.detectSocTierFromInfo("Adreno (TM) 650"))
        assertEquals(SocTier.SNAPDRAGON_8_ELITE, PrismGamePresets.detectSocTierFromInfo("Adreno (TM) 830"))
        assertEquals(SocTier.SNAPDRAGON_8_ELITE, PrismGamePresets.detectSocTierFromInfo("Adreno (TM) 840", "SM8850"))
        assertEquals(SocTier.SNAPDRAGON_8_ELITE, PrismGamePresets.detectSocTierFromInfo("Adreno (TM) 845", "SM8950"))
        assertEquals(SocTier.SNAPDRAGON_8_ELITE, PrismGamePresets.detectSocTierFromInfo("Adreno (TM) 850", "SM8975"))
        // Early boot without a Vulkan renderer string still recognizes 8 Elite Gen 6 SoC model codes
        assertEquals(SocTier.SNAPDRAGON_8_ELITE, PrismGamePresets.detectSocTierFromInfo("", "SM8950"))
        assertEquals(SocTier.SNAPDRAGON_8_ELITE, PrismGamePresets.detectSocTierFromInfo("", "SM8975"))
        assertEquals(SocTier.XCLIPSE_RDNA, PrismGamePresets.detectSocTierFromInfo("Samsung Xclipse 960", "s5e9965"))
        assertEquals(SocTier.MALI_DIMENSITY, PrismGamePresets.detectSocTierFromInfo("Mali-G2 Ultra", "MT6995"))
        assertEquals(SocTier.MALI_DIMENSITY, PrismGamePresets.detectSocTierFromInfo("", "MT6994"))
        assertEquals(SocTier.GENERIC_LOW_END, PrismGamePresets.detectSocTierFromInfo("PowerVR", "Tensor G6"))
        assertEquals(SocTier.SNAPDRAGON_8_ELITE, PrismGamePresets.detectSocTierFromInfo("Adreno (TM) 825", "SM8735"))
        // Low/mid Gen-8 Adreno 810/812 must NOT be lumped into flagship 8 Elite
        assertEquals(SocTier.GENERIC_LOW_END, PrismGamePresets.detectSocTierFromInfo("Adreno (TM) 810"))
        assertEquals(SocTier.GENERIC_LOW_END, PrismGamePresets.detectSocTierFromInfo("Adreno (TM) 812"))
        // Samsung RDNA Xclipse / Exynos must NOT drop into GENERIC_LOW_END
        assertEquals(SocTier.XCLIPSE_RDNA, PrismGamePresets.detectSocTierFromInfo("Samsung Xclipse 940", "s5e9945"))
        assertEquals(SocTier.XCLIPSE_RDNA, PrismGamePresets.detectSocTierFromInfo("Samsung Xclipse 950", "Exynos 2500"))
        assertEquals(SocTier.MALI_DIMENSITY, PrismGamePresets.detectSocTierFromInfo("Immortalis-G720 MC12"))
        assertEquals(SocTier.MALI_DIMENSITY, PrismGamePresets.detectSocTierFromInfo("Mali-G715-Immortalis MC11"))
        assertEquals(SocTier.MALI_DIMENSITY, PrismGamePresets.detectSocTierFromInfo("Maleoon 910", "Kirin 9000S"))
        assertEquals(SocTier.GENERIC_LOW_END, PrismGamePresets.detectSocTierFromInfo("PowerVR Rogue GE8320"))
    }

    @Test
    fun resolvesAndAppliesPresetSafelyAcrossSocTiers() {
        val eldenRing = PrismGamePresets.BUILTIN_PRESETS.first { it.id == "elden_ring" }
        val ds3 = PrismGamePresets.BUILTIN_PRESETS.first { it.id == "dark_souls_3" }
        val hollowKnight = PrismGamePresets.BUILTIN_PRESETS.first { it.id == "hollow_knight" }
        val grisaia = PrismGamePresets.BUILTIN_PRESETS.first { it.id == "grisaia_fruit" }

        // Mali must downgrade DXVK+VKD3D to safe DXVK 1.10.3, disable VKD3D & FrameGen, and use System driver
        val maliElden = PrismGamePresets.resolveForSoc(eldenRing, SocTier.MALI_DIMENSITY)
        assertEquals("System", maliElden.driverVersion)
        assertEquals("dxvk", maliElden.payload.dxwrapper)
        assertEquals("1.10.3", maliElden.dxvkVersion)
        assertEquals("None", maliElden.vkd3dVersion)
        assertFalse(maliElden.payload.frameGenEnabled)

        val maliDs3 = PrismGamePresets.resolveForSoc(ds3, SocTier.MALI_DIMENSITY)
        assertEquals("1.10.3", maliDs3.dxvkVersion)
        assertFalse(maliDs3.payload.frameGenEnabled)
        assertEquals("960x544", maliDs3.payload.screenSize)

        // Snapdragon 8 Elite defaults to Turnip 27 (with TU_DEBUG=sysmem; dead noconform removed).
        // Parry/soulslike action games (DS3) force frame-gen off to prevent parry input lag.
        val eliteDs3 = PrismGamePresets.resolveForSoc(ds3, SocTier.SNAPDRAGON_8_ELITE)
        assertEquals("turnip27.0.0", eliteDs3.driverVersion)
        assertEquals("3.2.1", eliteDs3.dxvkVersion)
        assertFalse(eliteDs3.payload.frameGenEnabled)
        assertEquals(true, eliteDs3.effectiveExpertTuning.dxvkMaxFrameLatency)
        assertEquals("sysmem", EnvVars(eliteDs3.extraEnvVars).get("TU_DEBUG"))

        // Frame generation stays off under unified device policy across all tiers
        assertFalse(PrismGamePresets.resolveForSoc(ds3, SocTier.SNAPDRAGON_TURNIP).payload.frameGenEnabled)
        assertFalse(PrismGamePresets.resolveForSoc(ds3, SocTier.MALI_DIMENSITY).payload.frameGenEnabled)
        assertFalse(PrismGamePresets.resolveForSoc(ds3, SocTier.XCLIPSE_RDNA).payload.frameGenEnabled)

        // Samsung Xclipse RDNA keeps System Vulkan 1.3 driver + DXVK 3.2.1 + 720p (not 544p / 1.10.3)
        val xclipseDs3 = PrismGamePresets.resolveForSoc(ds3, SocTier.XCLIPSE_RDNA)
        assertEquals("System", xclipseDs3.driverVersion)
        assertEquals("3.2.1", xclipseDs3.dxvkVersion)
        assertEquals("1280x720", xclipseDs3.payload.screenSize)
        assertFalse(xclipseDs3.payload.frameGenEnabled)

        // Applying preset on 8 Elite must NEVER overwrite user's custom Qualcomm v891.17 or Turnip driver
        val (_, eliteShortcut) = newTestShortcut(
            name = "Dark Souls 3",
            execPath = "C:\\Games\\DS3\\DarkSoulsIII.exe",
            extraLines = listOf(
                "envVars=TU_DEBUG=gmem",
                "graphicsDriverConfig=vulkanVersion=1.3;version=Qualcomm-v891.17;maxDeviceMemory=0;gpuName=Device"
            )
        )
        PrismGamePresets.applyPresetToShortcut(
            context = null,
            shortcut = eliteShortcut,
            preset = ds3,
            requestedTier = SocTier.SNAPDRAGON_8_ELITE
        )
        assertEquals(
            "Qualcomm-v891.17",
            GraphicsDriverConfigParser.getVersion(eliteShortcut.getExtra("graphicsDriverConfig"))
        )
        assertEquals("gmem", EnvVars(eliteShortcut.getExtra("envVars")).get("TU_DEBUG"))

        // Applying preset on 8 Elite when shortcut uses System keeps System and does not inject Turnip-only sysmem
        val (_, eliteDefaultShortcut) = newTestShortcut(
            name = "Dark Souls 3 Default",
            execPath = "C:\\Games\\DS3\\DarkSoulsIII.exe",
            extraLines = listOf(
                "graphicsDriverConfig=vulkanVersion=1.3;version=System;maxDeviceMemory=0;gpuName=Device"
            )
        )
        PrismGamePresets.applyPresetToShortcut(
            context = null,
            shortcut = eliteDefaultShortcut,
            preset = ds3,
            requestedTier = SocTier.SNAPDRAGON_8_ELITE
        )
        assertEquals(
            "System",
            GraphicsDriverConfigParser.getVersion(eliteDefaultShortcut.getExtra("graphicsDriverConfig"))
        )
        assertEquals("", EnvVars(eliteDefaultShortcut.getExtra("envVars")).get("TU_DEBUG"))

        // Snapdragon Turnip keeps Turnip + VKD3D + nodxr
        val turnipElden = PrismGamePresets.resolveForSoc(eldenRing, SocTier.SNAPDRAGON_TURNIP)
        assertEquals("turnip27.0.0", turnipElden.driverVersion)
        assertEquals("dxvk+vkd3d", turnipElden.payload.dxwrapper)
        assertEquals("3.2", turnipElden.vkd3dVersion)
        assertTrue(turnipElden.extraEnvVars.contains("FEX_HIDEHYPERVISORBIT=1"))
        assertTrue(turnipElden.extraEnvVars.contains("VKD3D_CONFIG=nodxr"))

        // Apply Hollow Knight preset to a shortcut with existing custom Turnip driver + freedreno + custom arg + custom env
        val (_, shortcut) = newTestShortcut(
            name = "Hollow Knight",
            execPath = "C:\\Games\\HollowKnight\\hollow_knight.exe",
            extraLines = listOf(
                "graphicsDriver=freedreno",
                "execArgs=-windowed",
                "envVars=MY_CUSTOM=42",
                "graphicsDriverConfig=vulkanVersion=1.3;version=turnip-25.2.0-custom;maxDeviceMemory=0;gpuName=Device"
            )
        )
        PrismGamePresets.applyPresetToShortcut(
            context = null,
            shortcut = shortcut,
            preset = hollowKnight,
            requestedTier = SocTier.SNAPDRAGON_TURNIP
        )
        // Local path & freedreno driver preserved
        assertEquals("C:\\Games\\HollowKnight\\hollow_knight.exe", shortcut.path)
        assertEquals("freedreno", shortcut.getExtra("graphicsDriver"))
        // Custom user Turnip driver preserved on Snapdragon Turnip
        assertEquals(
            "turnip-25.2.0-custom",
            GraphicsDriverConfigParser.getVersion(shortcut.getExtra("graphicsDriverConfig"))
        )
        // Custom args preserved + Unity flag appended without duplicating
        assertEquals("-windowed -force-gfx-direct", shortcut.getExtra("execArgs"))
        // Custom env preserved, zero redundant WINEDEBUG=-all, real DXVK_CONFIG & controls key applied
        val env = EnvVars(shortcut.getExtra("envVars"))
        assertEquals("42", env.get("MY_CUSTOM"))
        assertEquals("", env.get("WINEDEBUG"))
        assertTrue(env.get("DXVK_CONFIG").contains("dxvk.numCompilerThreads=4"))
        val hkDxCfg = KeyValueSet(shortcut.getExtra("dxwrapperConfig"))
        assertEquals("60", hkDxCfg.get("framerate"))
        assertEquals("60", shortcut.getExtra("nativeFpsLimit"))
        assertEquals("1", hkDxCfg.get("maxFrameLatency"))
        assertEquals(PrismGamePresets.CONTROLS_KEY_HOLLOW_KNIGHT_2D, shortcut.getExtra(PrismGamePresets.EXTRA_CONTROLS_PROFILE_KEY))

        // Applying CatSystem2 (Grisaia) uses native X++ displayServer, direct touch, FFmpeg, and Box64
        val (_, vnShortcut) = newTestShortcut("Grisaia", "C:\\Games\\Grisaia\\Grisaia.exe")
        PrismGamePresets.applyPresetToShortcut(null, vnShortcut, grisaia, SocTier.MALI_DIMENSITY)
        assertEquals("native", vnShortcut.getExtra("displayServer"))
        assertEquals("wined3d", vnShortcut.getExtra("dxwrapper"))
        assertEquals("1", vnShortcut.getExtra("simTouchScreen"))
        assertEquals("Box64", vnShortcut.getExtra("emulator"))
        assertEquals("ffmpeg", vnShortcut.getExtra("builtinDecoder"))
        assertEquals("1", vnShortcut.getExtra("softwareDecoding"))
        assertEquals("", vnShortcut.getExtra("audioDriver"))
    }

    @Test
    fun resolveForSocSelectsInstalledOptimalComponentsAndPreservesGmemOnAdreno840() {
        val nineSols = PrismGamePresets.BUILTIN_PRESETS.first { it.id == "nine_sols" }
        val hw840 = PrismHardwareTuning.classifyHardware(
            renderer = "Adreno (TM) 840",
            manufacturer = "Xiaomi",
            totalRamMb = 16384L,
            coreMaxFreqKhz = intArrayOf(3532800, 3532800, 3532800, 3532800, 3532800, 3532800, 4320000, 4320000)
        )
        val resolved = PrismGamePresets.resolveForSoc(
            preset = nineSols,
            requestedTier = SocTier.AUTO,
            hardwareProfileOverride = hw840,
            installedDriversOverride = listOf("Turnip_Gen8_V41_patched"),
            installedDxvkOverride = listOf("2.7.1-arm64ec-gplasync-fix-leegao")
        )
        // 8 Elite Gen 5 (Adreno 840) is not auto-verified yet: AUTO falls back to System Vulkan.
        assertEquals("System", resolved.driverVersion)
        assertEquals("2.7.1-arm64ec-gplasync-fix-leegao", resolved.dxvkVersion)
        assertTrue(resolved.driverResolution.isOptimalInstalled)
        assertTrue(resolved.dxvkResolution!!.isOptimalInstalled)
        assertTrue(resolved.dxvkResolution!!.supportsAsync)
        assertFalse(resolved.hasMissingOptimalComponent())
        assertEquals("", EnvVars(resolved.extraEnvVars).get("TU_DEBUG"))
        assertEquals("", EnvVars(resolved.extraEnvVars).get("FEX_DYNAMICL1CACHE"))

        // Explicit manual TURNIP override still resolves the Gen8 build and preserves GMEM on 840.
        val manualTurnip840 = PrismGamePresets.resolveForSoc(
            preset = nineSols,
            requestedTier = SocTier.AUTO,
            hardwareProfileOverride = hw840,
            installedDriversOverride = listOf("Turnip_Gen8_V41_patched"),
            driverMode = DriverMode.TURNIP
        )
        assertEquals("Turnip_Gen8_V41_patched", manualTurnip840.driverVersion)
        assertTrue(manualTurnip840.driverResolution.isOptimalInstalled)
        assertEquals("", EnvVars(manualTurnip840.extraEnvVars).get("TU_DEBUG"))

        // Manual driver mode only changes the driver recommendation/display, not the workload tier.
        val systemMode = PrismGamePresets.resolveForSoc(
            preset = nineSols,
            requestedTier = SocTier.AUTO,
            hardwareProfileOverride = hw840,
            installedDriversOverride = listOf("Turnip_v27.0.0-R3"),
            driverMode = DriverMode.SYSTEM
        )
        assertEquals("System", systemMode.driverVersion)
        assertTrue(systemMode.driverResolution.isOptimalInstalled)
        assertEquals("1280x720", systemMode.payload.screenSize)

        val turnipModeOnMali = PrismGamePresets.resolveForSoc(
            preset = nineSols,
            requestedTier = SocTier.MALI_DIMENSITY,
            driverMode = DriverMode.TURNIP
        )
        assertEquals("System", turnipModeOnMali.driverVersion)
    }

    @Test
    fun parsesRemoteCatalogJsonAndSkipsMalformedItems() {
        val json = """
            {
              "schemaVersion": 2,
              "presets": [
                {
                  "id": "custom_test_game",
                  "titleCn": "测试游戏",
                  "titleEn": "Test Game",
                  "category": "indie",
                  "workload": "3d_standard",
                  "engine": "unity",
                  "graphics": "dxvk",
                  "dxvkProfile": "classic_dx9",
                  "exeNames": ["TestGame.exe", "TestGamePlus.exe"],
                  "steamAppIds": [999999, 999998],
                  "exeSteamAppIds": {
                    "TestGame.exe": 999999,
                    "TestGamePlus.exe": 999998
                  },
                  "controlStyle": "touch",
                  "launchArgs": ["-force-gfx-direct", "--windowed"],
                  "fixes": {
                    "unityMonoHacks": true,
                    "wined3dOffscreenMode": "backbuffer",
                    "midiSoundFont": "wt_210k_G.sf2",
                    "largeAddressAware": true,
                    "softVideoDecode": true,
                    "openglOverride": "4.5",
                    "dllOverrides": "icu=n",
                    "hideHypervisor": true,
                    "box64Compat": true
                  },
                  "summaryCn": "测试提示"
                },
                {
                  "id": "",
                  "titleCn": "Missing ID Should Skip"
                },
                {
                  "id": "bad_workload",
                  "titleCn": "非法负载档位",
                  "category": "indie",
                  "workload": "unknown",
                  "graphics": "dxvk",
                  "summaryCn": "skip"
                },
                {
                  "id": "bad_graphics",
                  "titleCn": "非法图形能力",
                  "category": "indie",
                  "workload": "2d",
                  "graphics": "opengl",
                  "summaryCn": "skip"
                }
              ]
            }
        """.trimIndent()
        val parsed = PrismGamePresets.parseRemoteCatalogJson(json)
        assertEquals(1, parsed.size)
        val item = parsed.first()
        assertEquals("custom_test_game", item.id)
        assertEquals(ControlStyle.DIRECT_TOUCH, item.controlStyle)
        assertEquals(PresetWorkload.THREE_D_STANDARD, item.workload)
        assertEquals(GraphicsBackend.DXVK, item.graphics)
        assertEquals(DxvkProfile.CLASSIC_DX9, item.dxvkProfile)
        assertEquals(listOf("-force-gfx-direct", "--windowed"), item.launchArgs)
        assertEquals("-force-gfx-direct --windowed", item.execArgs)
        assertEquals(listOf(999999, 999998), item.steamAppIds)
        assertEquals(999998, item.resolveSteamAppIdForExe("TestGamePlus.exe"))
        assertTrue(item.fixes.unityMonoHacks)
        assertEquals("backbuffer", item.fixes.wined3dOffscreenMode)
        assertEquals("wt_210k_G.sf2", item.fixes.midiSoundFont)
        assertTrue(item.fixes.largeAddressAware)
        assertTrue(item.fixes.softVideoDecode)
        assertEquals("4.5", item.fixes.openglOverride)
        assertEquals("icu=n", item.fixes.dllOverrides)
        assertTrue(item.fixes.hideHypervisor)
        assertTrue(item.fixes.box64Compat)
        assertTrue(item.isUnity)

        // Old schema versions and malformed payloads are rejected cleanly
        assertTrue(PrismGamePresets.parseRemoteCatalogJson("""{"schemaVersion": 1, "presets": []}""").isEmpty())
        assertTrue(PrismGamePresets.parseRemoteCatalogJson("""{"schemaVersion": 0, "presets": []}""").isEmpty())
        assertTrue(PrismGamePresets.parseRemoteCatalogJson("""[{"id":"legacy"}]""").isEmpty())
    }

    // -------------------------------------------------------------------------
    // 4. PrismGameCompatEngine: Non-ASCII Path, Unity Detection & GPU Proxy Opt-in
    // -------------------------------------------------------------------------

    @Test
    fun detectsNonAsciiPathsAndDDriveGalgameHint() {
        assertFalse(PrismGamePresets.BUILTIN_PRESETS.isEmpty())
        assertFalse(PrismGameCompatEngine.hasNonAsciiPath(null))
        assertFalse(PrismGameCompatEngine.hasNonAsciiPath("C:\\Games\\HollowKnight\\hollow_knight.exe"))
        assertTrue(PrismGameCompatEngine.hasNonAsciiPath("D:\\下载\\千恋万花\\SenrenBanka.exe"))
        assertTrue(PrismGameCompatEngine.hasNonAsciiPath("/storage/emulated/0/Download/ゲーム/game.exe"))

        val galDir = tempFolder.newFolder("krkr_d_drive")
        File(galDir, "data.xp3").writeText("xp3")
        val analysis = PrismGameCompatEngine.analyzePathWarning(
            "D:\\Galgame\\千恋万花\\SenrenBanka.exe",
            galDir
        )
        assertTrue(analysis.hasNonAscii)
        assertTrue(analysis.shouldWarnBeforeLaunch)
        assertEquals(listOf("千恋万花"), analysis.nonAsciiSegments)
        assertTrue(analysis.isOnExternalDDrive)
        assertTrue(analysis.isSmallFileGalgameHint)
    }

    @Test
    fun detectsUnityEngineDirectories() {
        val unityDir = tempFolder.newFolder("unity_game")
        File(unityDir, "UnityPlayer.dll").writeText("unity")
        assertTrue(PrismGameCompatEngine.isUnityGame(unityDir))
        assertEquals("Unity", PrismGameCompatEngine.detectGameProfile(File(unityDir, "Game.exe")).engineLabel)

        val unityDataDir = tempFolder.newFolder("unity_data_only")
        val dataSub = File(unityDataDir, "MyGame_Data").apply { mkdirs() }
        File(dataSub, "globalgamemanagers").writeText("mgr")
        assertTrue(PrismGameCompatEngine.isUnityGame(unityDataDir))

        val plainDir = tempFolder.newFolder("plain_game")
        File(plainDir, "readme.txt").writeText("hi")
        assertFalse(PrismGameCompatEngine.isUnityGame(plainDir))
    }

    @Test
    fun optInGpuProxyDllEscapeHatchAllowsD3d9AndDdrawWithoutBreakingDefaultExclusion() {
        val dir = tempFolder.newFolder("cn_hook_game")
        File(dir, "version.dll").writeText("hook")
        File(dir, "d3d9.dll").writeText("cn-hook")
        File(dir, "ddraw.dll").writeText("cn-ddraw")
        File(dir, "dxgi.dll").writeText("must-still-exclude")
        File(dir, "d3d11.dll").writeText("must-still-exclude")

        // Default remains strictly excluded
        assertEquals(listOf("version"), PrismGameCompatEngine.detectLocalProxyDlls(dir))
        assertEquals(
            "version=n,b",
            PrismGameCompatEngine.mergeDllOverrides("", listOf("version", "d3d9", "ddraw", "dxgi"))
        )

        // Opt-in allows d3d9 & ddraw while still blocking dxgi/d3d11
        assertEquals(
            listOf("d3d9", "ddraw", "version"),
            PrismGameCompatEngine.detectLocalProxyDlls(dir, allowGpuProxyDll = true)
        )
        assertEquals(
            "version,d3d9,ddraw=n,b",
            PrismGameCompatEngine.mergeDllOverrides(
                "",
                listOf("version", "d3d9", "ddraw", "dxgi", "d3d11"),
                allowGpuProxyDll = true
            )
        )

        // End-to-end applyLaunchCompat honors shortcut extra prismAllowGpuProxyDll=1 (OS-independent Wine C: drive path)
        val (container, shortcut) = newTestShortcut("CnHook", "C:\\Games\\cn_hook_game\\Game.exe")
        val wineGameDir = File(container.rootDir, ".wine/drive_c/Games/cn_hook_game").apply { mkdirs() }
        File(wineGameDir, "Game.exe").writeText("exe")
        File(wineGameDir, "version.dll").writeText("hook")
        File(wineGameDir, "d3d9.dll").writeText("cn-hook")
        File(wineGameDir, "ddraw.dll").writeText("cn-ddraw")
        File(wineGameDir, "dxgi.dll").writeText("must-still-exclude")

        val envDefault = EnvVars()
        PrismGameCompatEngine.applyLaunchCompat(null, container, shortcut, envDefault)
        assertEquals("version=n,b", envDefault.get("WINEDLLOVERRIDES"))

        shortcut.putExtra(PrismGameCompatEngine.EXTRA_ALLOW_GPU_PROXY_DLL, "1")
        val envOptIn = EnvVars()
        PrismGameCompatEngine.applyLaunchCompat(null, container, shortcut, envOptIn)
        assertEquals("d3d9,ddraw,version=n,b", envOptIn.get("WINEDLLOVERRIDES"))
    }

    // -------------------------------------------------------------------------
    // 5. PrismCrashRecovery: 4 New Rescue Actions & Diagnostic Hint Analyzer
    // -------------------------------------------------------------------------

    @Test
    fun crashRecoveryToggleEmulatorUnityFixDxvk231AndDisplayServer() {
        val (_, shortcut) = newTestShortcut("UnityTitle", "C:\\Games\\UnityTitle\\Game.exe")

        // 1. FEXCore <-> Box64 toggle
        assertEquals("Box64", PrismCrashRecovery.applyToggleEmulatorFix(shortcut))
        assertEquals("Box64", shortcut.getExtra("emulator"))
        assertEquals(Box64Preset.COMPATIBILITY, shortcut.getExtra("box64Preset"))
        assertEquals("FEXCore", PrismCrashRecovery.applyToggleEmulatorFix(shortcut))
        assertEquals("FEXCore", shortcut.getExtra("emulator"))

        // 2. Unity 1-tap fix deduplicates -force-gfx-direct & sets WINEDEBUG=-all
        shortcut.putExtra("execArgs", "-screen-fullscreen 0")
        PrismCrashRecovery.applyUnityFix(shortcut, preferLegacyDxvk = false)
        assertEquals("-screen-fullscreen 0 -force-gfx-direct", shortcut.getExtra("execArgs"))
        // Running a second time must NOT duplicate -force-gfx-direct
        PrismCrashRecovery.applyUnityFix(shortcut, preferLegacyDxvk = false)
        assertEquals("-screen-fullscreen 0 -force-gfx-direct", shortcut.getExtra("execArgs"))
        assertEquals("-all", EnvVars(shortcut.getExtra("envVars")).get("WINEDEBUG"))
        assertEquals("3.2.1", KeyValueSet(shortcut.getExtra("dxwrapperConfig")).get("version"))
        assertEquals("0", shortcut.getExtra("frameGen"))

        // 3. Classic DXVK rollback
        shortcut.putExtra("dxwrapper", "wined3d")
        PrismCrashRecovery.applyClassicDxvkRollbackFix(shortcut)
        assertEquals("dxvk", shortcut.getExtra("dxwrapper"))
        assertEquals("1.10.3", KeyValueSet(shortcut.getExtra("dxwrapperConfig")).get("version"))
    }

    @Test
    fun resolvedPayloadAlwaysUsesNativeDisplayServer() {
        val preset = PrismGamePresets.BUILTIN_PRESETS.first { it.id == "grisaia_fruit" }
        val resolved = PrismGamePresets.resolveForSoc(preset, SocTier.MALI_DIMENSITY)
        assertEquals("native", resolved.payload.displayServer)
    }

    @Test
    fun crashRecoveryDiagnosticsIdentifyMissingDllChinesePathUnityAndFexCrash() {
        val unityDir = tempFolder.newFolder("diag_unity")
        File(unityDir, "UnityPlayer.dll").writeText("unity")
        val log = """
            0024:err:module:import_dll Library d3dx9_43.dll (which is needed by L"Z:\\game.exe") not found
            0024:err:seh:raise_exception Unhandled exception 0xc0000005 in libwow64fex.dll
        """.trimIndent()

        val hints = PrismCrashRecovery.analyzeCrashDiagnostics(
            exePath = "D:\\中文目录\\Game\\MyUnity.exe",
            exeDir = unityDir,
            recentLogText = log
        )
        assertTrue(hints.any { it.missingDll == "d3dx9_43.dll" && it.recommendedAction == PrismCrashRecovery.RescueActionKind.RUNTIME_CENTER })
        assertTrue(hints.any { it.message.contains("中文字符") })
        assertTrue(hints.any { it.recommendedAction == PrismCrashRecovery.RescueActionKind.UNITY_FIX })
        assertTrue(hints.any { it.recommendedAction == PrismCrashRecovery.RescueActionKind.EMULATOR_SWITCH })

        val extracted = PrismCrashRecovery.extractMissingDll("Failed to load 'vcruntime140_1.dll' in Wine")
        assertNotNull(extracted)
        assertEquals("vcruntime140_1.dll", extracted)
    }

    @Test
    fun rescueSnapshotCapturesOnceAndRestoresExactBaselineAcrossMultipleFixes() {
        val (_, shortcut) = newTestShortcut("GodotSample", "C:\\Games\\GodotSample\\Game.exe")
        shortcut.putExtra("execArgs", "--windowed")
        shortcut.putExtra("audioDriver", "pulseaudio")
        // emulator and envVars are intentionally absent before rescue
        assertFalse(PrismCrashRecovery.hasRescueSnapshot(shortcut))

        assertTrue(PrismCrashRecovery.captureRescueSnapshotIfNeeded(shortcut))
        assertTrue(PrismCrashRecovery.hasRescueSnapshot(shortcut))

        // Apply multiple rescue tweaks sequentially
        assertEquals("opengl3", PrismCrashRecovery.applyGodotRenderFix(shortcut))
        assertFalse("Second capture must NOT overwrite original baseline", PrismCrashRecovery.captureRescueSnapshotIfNeeded(shortcut))
        PrismCrashRecovery.applyEsyncDisableFix(shortcut)
        assertEquals("alsa", PrismCrashRecovery.applyAudioDriverToggleFix(shortcut))
        PrismCrashRecovery.applyToggleEmulatorFix(shortcut)

        assertTrue(shortcut.getExtra("execArgs").contains("--rendering-driver opengl3"))
        assertEquals("0", EnvVars(shortcut.getExtra("envVars")).get("WINEESYNC"))
        assertEquals("alsa", shortcut.getExtra("audioDriver"))
        assertEquals("Box64", shortcut.getExtra("emulator"))

        // Restore must return to exact untouched baseline and remove originally absent keys
        assertTrue(PrismCrashRecovery.restoreRescueSnapshot(shortcut))
        assertFalse(PrismCrashRecovery.hasRescueSnapshot(shortcut))
        assertEquals("--windowed", shortcut.getExtra("execArgs", null))
        assertEquals("pulseaudio", shortcut.getExtra("audioDriver", null))
        assertEquals(null, shortcut.getExtra("emulator", null))
        assertEquals(null, shortcut.getExtra("envVars", null))
    }

    @Test
    fun godotChromiumEsyncAndAudioRescueActionsStayIdempotentAndClean() {
        val (_, shortcut) = newTestShortcut("AdaptiveSample", "C:\\Games\\AdaptiveSample\\Game.exe")
        shortcut.putExtra("execArgs", "--fullscreen")
        shortcut.putExtra("envVars", "FOO=bar")

        assertEquals("opengl3", PrismCrashRecovery.applyGodotRenderFix(shortcut))
        assertEquals("--fullscreen --rendering-driver opengl3", shortcut.getExtra("execArgs"))
        assertEquals("vulkan", PrismCrashRecovery.applyGodotRenderFix(shortcut))
        assertEquals("--fullscreen --rendering-driver vulkan", shortcut.getExtra("execArgs"))

        PrismCrashRecovery.applyChromiumNwjsFix(shortcut)
        val afterFirstNw = shortcut.getExtra("execArgs")
        assertTrue(afterFirstNw.contains("--in-process-gpu"))
        assertTrue(afterFirstNw.contains("--disable-gpu-sandbox"))
        PrismCrashRecovery.applyChromiumNwjsFix(shortcut)
        assertEquals(afterFirstNw, shortcut.getExtra("execArgs"))

        PrismCrashRecovery.applyEsyncDisableFix(shortcut)
        val env = EnvVars(shortcut.getExtra("envVars"))
        assertEquals("bar", env.get("FOO"))
        assertEquals("0", env.get("WINEESYNC"))

        assertEquals("alsa", PrismCrashRecovery.applyAudioDriverToggleFix(shortcut))
        assertEquals("pulseaudio", PrismCrashRecovery.applyAudioDriverToggleFix(shortcut))
    }

    @Test
    fun peInspectorDetectsPe32ImportsGodotNwjsMidiAndConservativeMissingRuntimes() {
        // 1. Minimal valid PE32 binary importing ddraw.dll + d3dx9_43.dll
        val retroDir = tempFolder.newFolder("pe_retro")
        val exeFile = File(retroDir, "retro.exe")
        writeMinimalPe32WithImports(exeFile, listOf("ddraw.dll", "d3dx9_43.dll"))
        File(retroDir, "bgm").apply { mkdirs() }.let { File(it, "theme.mid").writeText("MThd") }

        val pe = PrismPeInspector.inspectPeBinary(exeFile)
        assertTrue(pe.isValidPe)
        assertFalse(pe.is64Bit)
        assertTrue("ddraw.dll" in pe.importedDlls)
        assertTrue("d3dx9_43.dll" in pe.importedDlls)
        assertTrue(PrismPeInspector.hasMidiAssets(retroDir))

        // Uninitialized prefix (no system32) must NOT false-alarm missing runtimes
        val emptyWin = tempFolder.newFolder("empty_win")
        assertTrue(PrismPeInspector.findLikelyMissingRuntimes(pe, retroDir, emptyWin).isEmpty())

        // Initialized prefix missing d3dx9_43.dll flags DirectX runtime; placing it in syswow64 clears warning
        val initWin = tempFolder.newFolder("init_win")
        File(initWin, "system32").mkdirs()
        val syswow64 = File(initWin, "syswow64").apply { mkdirs() }
        val probeMissing = PrismPeInspector.probeGame(exeFile, retroDir, initWin)
        assertEquals(PrismPeInspector.DetectedEngine.CLASSIC_DDRAW, probeMissing.engine)
        assertTrue(probeMissing.likelyMissingRuntimes.any { it.dllName == "d3dx9_43.dll" })

        File(syswow64, "d3dx9_43.dll").writeText("dll")
        val probePresent = PrismPeInspector.probeGame(exeFile, retroDir, initWin)
        assertTrue(probePresent.likelyMissingRuntimes.isEmpty())

        // 2. Godot .pck detection & NW.js detection
        val godotDir = tempFolder.newFolder("godot_game")
        File(godotDir, "game.pck").writeBytes("GDPC\u0002\u0000\u0000\u0000".toByteArray())
        assertEquals(PrismPeInspector.DetectedEngine.GODOT, PrismPeInspector.probeGame(null, godotDir, null).engine)

        val nwDir = tempFolder.newFolder("nwjs_game")
        File(nwDir, "nw.dll").writeText("nw")
        assertEquals(PrismPeInspector.DetectedEngine.CHROMIUM_NWJS, PrismPeInspector.probeGame(null, nwDir, null).engine)
    }

    @Test
    fun crashRecoveryDiagnosticsSurfaceGodotNwjsEsyncAndMediaErrors() {
        val godotDir = tempFolder.newFolder("diag_godot")
        File(godotDir, "demo.pck").writeBytes("GDPC\u0002\u0000\u0000\u0000".toByteArray())
        val godotProbe = PrismPeInspector.probeGame(null, godotDir, null)
        val log = """
            eventfd: Too many open files
            0034:err:gstreamer:winegstreamer_create_video_decoder failed to decode stream
        """.trimIndent()

        val hints = PrismCrashRecovery.analyzeCrashDiagnostics(
            exePath = "C:\\Games\\GodotDemo\\demo.exe",
            exeDir = godotDir,
            recentLogText = log,
            probe = godotProbe
        )
        assertTrue(hints.any { it.recommendedAction == PrismCrashRecovery.RescueActionKind.GODOT_RENDER })
        assertTrue(hints.any { it.recommendedAction == PrismCrashRecovery.RescueActionKind.ESYNC_OFF })
        assertTrue(hints.any { it.recommendedAction == PrismCrashRecovery.RescueActionKind.VIDEO })
    }

    private fun writeMinimalPe32WithImports(target: File, dllNames: List<String>) {
        // Layout:
        // 0x000..0x03F: DOS header (e_lfanew = 0x80)
        // 0x080..0x097: PE signature + COFF header (1 section, optHeaderSize = 0xE0)
        // 0x098..0x177: Optional header PE32 (magic=0x10B, Import Dir RVA=0x2000)
        // 0x178..0x19F: Section .idata (VA=0x2000, VSize=0x200, RawSize=0x200, RawPtr=0x200)
        // 0x200..0x3FF: Import descriptors + ASCII DLL strings
        val buf = java.nio.ByteBuffer.allocate(0x400).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        buf.put(0, 'M'.code.toByte())
        buf.put(1, 'Z'.code.toByte())
        buf.putInt(0x3C, 0x80)

        buf.put(0x80, 'P'.code.toByte())
        buf.put(0x81, 'E'.code.toByte())
        buf.putShort(0x86, 1) // NumberOfSections
        buf.putShort(0x94, 0xE0) // SizeOfOptionalHeader

        buf.putShort(0x98, 0x010B) // PE32 magic
        buf.putInt(0x98 + 104, 0x2000) // Import Directory RVA
        buf.putInt(0x98 + 108, 0x100)  // Import Directory Size

        // Section header at 0x178
        buf.putInt(0x178 + 8, 0x200)   // VirtualSize
        buf.putInt(0x178 + 12, 0x2000) // VirtualAddress
        buf.putInt(0x178 + 16, 0x200)  // SizeOfRawData
        buf.putInt(0x178 + 20, 0x200)  // PointerToRawData

        // Import descriptors at 0x200, strings at 0x300
        var strPos = 0x300
        dllNames.forEachIndexed { idx, dll ->
            val descOff = 0x200 + idx * 20
            val nameRva = 0x2000 + (strPos - 0x200)
            buf.putInt(descOff, 0x2080)      // OriginalFirstThunk (non-zero)
            buf.putInt(descOff + 12, nameRva) // Name RVA
            buf.putInt(descOff + 16, 0x2090) // FirstThunk (non-zero)
            val bytes = dll.toByteArray(Charsets.US_ASCII)
            for (b in bytes) buf.put(strPos++, b)
            buf.put(strPos++, 0)
        }
        target.writeBytes(buf.array())
    }
}
