package com.winlator.cmod.ui.library

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import com.winlator.cmod.steam.SteamArtwork
import com.winlator.cmod.steam.SteamStoreAssets
import org.json.JSONArray
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.charset.StandardCharsets

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class PrismOfficialArtworkFetcherTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        PrismOfficialArtworkFetcher.resetCachesForTest()
        context.getSharedPreferences(PrismOfficialArtworkFetcher.PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
    }

    @After
    fun tearDown() {
        PrismOfficialArtworkFetcher.resetCachesForTest()
    }

    private fun encodeTestPng(width: Int, height: Int, color: Int): ByteArray {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(color)
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        bmp.recycle()
        return out.toByteArray()
    }

    @Test
    fun steamArtworkBuildsOfficialPortraitAndLandscapeChainsAcrossCdnHosts() {
        val dynamic = SteamStoreAssets(
            libraryCapsule2x = "93637c3435/library_capsule_2x.jpg",
            libraryHero2x = "70d7e70ae2/library_hero_2x.jpg",
            rawPageBackground = "page_bg_raw.jpg"
        )

        val portrait = SteamArtwork.portraitAssetPaths(dynamic)
        assertEquals("93637c3435/library_capsule_2x.jpg", portrait[0])
        assertEquals("library_600x900_2x.jpg", portrait[1])
        assertEquals("library_600x900.jpg", portrait[2])
        assertTrue(portrait.indexOf("capsule_616x353.jpg") < portrait.indexOf("header.jpg"))

        val landscape = SteamArtwork.landscapeAssetPaths(dynamic)
        assertEquals("70d7e70ae2/library_hero_2x.jpg", landscape[0])
        assertEquals("library_hero_2x.jpg", landscape[1])
        assertEquals("library_hero.jpg", landscape[2])
        assertEquals("page_bg_raw.jpg", landscape[3])
        assertTrue(landscape.indexOf("capsule_616x353.jpg") < landscape.indexOf("header.jpg"))

        val unhashedHosts = SteamArtwork.cdnUrlsForAsset(367520, "library_hero.jpg")
        assertEquals(
            listOf(
                "https://shared.fastly.steamstatic.com/store_item_assets/steam/apps/367520/library_hero.jpg",
                "https://shared.steamstatic.com/store_item_assets/steam/apps/367520/library_hero.jpg",
                "https://cdn.cloudflare.steamstatic.com/steam/apps/367520/library_hero.jpg",
                "https://cdn.akamai.steamstatic.com/steam/apps/367520/library_hero.jpg"
            ),
            unhashedHosts
        )

        val hashedHosts = SteamArtwork.cdnUrlsForAsset(1030300, "70d7e70ae2/library_hero_2x.jpg")
        assertEquals(
            listOf(
                "https://shared.fastly.steamstatic.com/store_item_assets/steam/apps/1030300/70d7e70ae2/library_hero_2x.jpg",
                "https://shared.steamstatic.com/store_item_assets/steam/apps/1030300/70d7e70ae2/library_hero_2x.jpg",
                "https://shared.akamai.steamstatic.com/store_item_assets/steam/apps/1030300/70d7e70ae2/library_hero_2x.jpg"
            ),
            hashedHosts
        )
    }

    @Test
    fun appIdResolvesOfflineFromExplicitDiskMarkerAndPresets() {
        var httpCalls = 0
        PrismOfficialArtworkFetcher.httpFetcher = { _, _ ->
            httpCalls++
            PrismOfficialArtworkFetcher.HttpResult(404)
        }

        // 1. Explicit Steam AppID wins with zero HTTP calls
        val explicit = PrismOfficialArtworkFetcher.resolveSteamAppId(
            context = context,
            gameTitle = "Unknown Title",
            exePath = null,
            explicitSteamAppId = 1809540
        )
        assertEquals(PrismOfficialArtworkFetcher.AppIdLookupResult.Found(1809540), explicit)

        // 2. Local steam_appid.txt next to Unreal Binaries/Win64 exe resolves offline
        val gameRoot = tempFolder.newFolder("MySteamGame")
        val exe = File(gameRoot, "Binaries/Win64/Game-Win64-Shipping.exe").apply {
            parentFile!!.mkdirs()
            writeBytes(byteArrayOf(1))
        }
        File(gameRoot, "steam_appid.txt").writeText("1245620\n", StandardCharsets.UTF_8)
        val fromDisk = PrismOfficialArtworkFetcher.resolveSteamAppId(
            context = context,
            gameTitle = "Generic Launcher",
            exePath = exe.path,
            resolvedExeFile = exe
        )
        assertEquals(PrismOfficialArtworkFetcher.AppIdLookupResult.Found(1245620), fromDisk)

        // 3. Valve test AppID 480 (Spacewar) in steam_appid.txt is ignored
        val spacewarDir = tempFolder.newFolder("SpacewarCrack")
        val spacewarExe = File(spacewarDir, "Game.exe").apply { writeBytes(byteArrayOf(1)) }
        File(spacewarDir, "steam_appid.txt").writeText("480", StandardCharsets.UTF_8)
        assertNull(PrismOfficialArtworkFetcher.readSteamAppIdFromDirectory(spacewarExe))

        // 4. PrismGamePresets resolves Chinese/English titles offline
        val presetCn = PrismOfficialArtworkFetcher.resolveSteamAppId(
            context = context,
            gameTitle = "空洞骑士",
            exePath = "D:/Games/HollowKnight/hollow_knight.exe"
        )
        assertEquals(PrismOfficialArtworkFetcher.AppIdLookupResult.Found(367520), presetCn)
        assertEquals("Offline resolution should not perform any HTTP requests", 0, httpCalls)
    }

    @Test
    fun titleCleaningAndSteamStoreSearchScoringRejectsSoundtracksAndNoise() {
        assertEquals("Nine Sols", PrismOfficialArtworkFetcher.cleanTitleForSearch("Nine Sols v1.0.2 [FitGirl Repack]"))
        assertEquals("九日", PrismOfficialArtworkFetcher.cleanTitleForSearch("九日 免安装中文版 v1.1"))
        assertEquals("Cyberpunk 2077", PrismOfficialArtworkFetcher.cleanTitleForSearch("Cyberpunk 2077 (v2.12 Portable)"))

        val nineSolsItems = JSONArray(
            """
            [
              {"id": 1913930, "name": "Nine Sols Soundtrack", "type": "app"},
              {"id": 1809540, "name": "Nine Sols", "type": "app"}
            ]
            """.trimIndent()
        )
        assertEquals(1809540, PrismOfficialArtworkFetcher.selectBestSteamSearchMatch("Nine Sols", nineSolsItems))

        val cnItems = JSONArray(
            """
            [
              {"id": 1913930, "name": "九日原声带", "type": "app"},
              {"id": 1809540, "name": "九日", "type": "app"}
            ]
            """.trimIndent()
        )
        assertEquals(1809540, PrismOfficialArtworkFetcher.selectBestSteamSearchMatch("九日", cnItems))

        val acronymItems = JSONArray("""[{"id": 271590, "name": "Grand Theft Auto V", "type": "app"}]""")
        assertEquals(271590, PrismOfficialArtworkFetcher.selectBestSteamSearchMatch("GTAV", acronymItems))

        // Titles containing "ost" or "demo" as substrings (Ghost, Frostpunk, Demon) must NOT be penalized
        val ghostItems = JSONArray("""[{"id": 2215430, "name": "Ghost of Tsushima DIRECTOR'S CUT", "type": "app"}]""")
        assertEquals(2215430, PrismOfficialArtworkFetcher.selectBestSteamSearchMatch("Ghost of Tsushima", ghostItems))
        val demonItems = JSONArray("""[{"id": 1490890, "name": "Demon Slayer -Kimetsu no Yaiba- The Hinokami Chronicles", "type": "app"}]""")
        assertEquals(1490890, PrismOfficialArtworkFetcher.selectBestSteamSearchMatch("Demon Slayer", demonItems))

        val unrelatedItems = JSONArray("""[{"id": 999999, "name": "Completely Unrelated Simulator", "type": "app"}]""")
        assertNull(PrismOfficialArtworkFetcher.selectBestSteamSearchMatch("White Album 2", unrelatedItems))
    }

    @Test
    fun downloaderUsesCdnFallbackHostCooldownAndFastAdvanceOn404() {
        val heroBytes = encodeTestPng(640, 206, Color.rgb(30, 90, 180))
        val requestedUrls = ArrayList<String>()

        PrismOfficialArtworkFetcher.httpFetcher = { url, _ ->
            requestedUrls.add(url)
            when {
                url.contains("IStoreBrowseService/GetItems") -> PrismOfficialArtworkFetcher.HttpResult(
                    code = 200,
                    bytes = """
                        {"response":{"store_items":[{"assets":{"library_hero":"library_hero.jpg"}}]}}
                    """.trimIndent().toByteArray(StandardCharsets.UTF_8)
                )
                url.startsWith("https://shared.fastly.steamstatic.com/") ->
                    PrismOfficialArtworkFetcher.HttpResult(code = 0, transportError = true)
                url.endsWith("/library_hero_2x.jpg") ->
                    PrismOfficialArtworkFetcher.HttpResult(code = 404)
                url.startsWith("https://shared.steamstatic.com/") && url.endsWith("/library_hero.jpg") ->
                    PrismOfficialArtworkFetcher.HttpResult(code = 200, bytes = heroBytes)
                else -> PrismOfficialArtworkFetcher.HttpResult(code = 404)
            }
        }

        val outFile = File(tempFolder.root, "Winlator/banners/HollowKnight.png")
        val outcome = PrismOfficialArtworkFetcher.downloadOfficialSteamArtworkToPng(
            appId = 367520,
            kind = PrismOfficialArtworkFetcher.ArtworkKind.BANNER,
            destFile = outFile
        )
        assertEquals(PrismOfficialArtworkFetcher.OfficialFetchOutcome.DOWNLOADED_OFFICIAL, outcome)
        assertTrue(outFile.isFile && outFile.length() > 0L)

        // Verify shared.fastly was tried only ONCE (then cooled down) and 404 on library_hero_2x
        // immediately advanced to library_hero without hitting cloudflare/akamai for the 404 asset.
        assertEquals(1, requestedUrls.count { it.startsWith("https://shared.fastly.steamstatic.com/") })
        assertEquals(0, requestedUrls.count { it.contains("cdn.cloudflare.steamstatic.com") && it.endsWith("library_hero_2x.jpg") })
    }

    @Test
    fun cacheVersioningUpgradesLegacyArtworkOnceProtectsCustomArtAndAvoidsInfiniteRetries() {
        val cover = File(tempFolder.root, "Winlator/covers/DDLC.png").apply {
            parentFile!!.mkdirs()
            writeBytes(encodeTestPng(300, 450, Color.MAGENTA))
        }
        val userArt = File(tempFolder.root, "Winlator/icons/DDLC.user.png")

        // 1. Pre-existing legacy SteamGridDB cover (no v2 marker) is eligible for one-time official upgrade
        assertTrue(
            PrismOfficialArtworkFetcher.shouldFetchOrUpgrade(
                context, PrismOfficialArtworkFetcher.ArtworkKind.COVER, "DDLC", cover, userArt
            )
        )

        // 2. When user custom artwork exists, auto-fetch/upgrade is strictly blocked
        userArt.parentFile!!.mkdirs()
        userArt.writeBytes(encodeTestPng(256, 256, Color.GREEN))
        assertFalse(
            PrismOfficialArtworkFetcher.shouldFetchOrUpgrade(
                context, PrismOfficialArtworkFetcher.ArtworkKind.COVER, "DDLC", cover, userArt
            )
        )
        userArt.delete()

        // 3. After official download succeeds, both current session and fresh app launch return false
        PrismOfficialArtworkFetcher.markOfficialSaved(
            context, PrismOfficialArtworkFetcher.ArtworkKind.COVER, "DDLC", cover
        )
        assertFalse(
            PrismOfficialArtworkFetcher.shouldFetchOrUpgrade(
                context, PrismOfficialArtworkFetcher.ArtworkKind.COVER, "DDLC", cover, null
            )
        )
        // Simulate cold app restart (in-memory session set cleared, SharedPreferences persisted)
        PrismOfficialArtworkFetcher.resetCachesForTest()
        assertFalse(
            PrismOfficialArtworkFetcher.shouldFetchOrUpgrade(
                context, PrismOfficialArtworkFetcher.ArtworkKind.COVER, "DDLC", cover, null
            )
        )

        // 4. Non-Steam game with preserved legacy art does not re-check after restart
        val nonSteamCover = File(tempFolder.root, "Winlator/covers/WhiteAlbum2.png").apply {
            writeBytes(encodeTestPng(300, 450, Color.CYAN))
        }
        PrismOfficialArtworkFetcher.markPreserved(
            context, PrismOfficialArtworkFetcher.ArtworkKind.COVER, "WhiteAlbum2", nonSteamCover
        )
        PrismOfficialArtworkFetcher.resetCachesForTest()
        assertFalse(
            PrismOfficialArtworkFetcher.shouldFetchOrUpgrade(
                context, PrismOfficialArtworkFetcher.ArtworkKind.COVER, "WhiteAlbum2", nonSteamCover, null
            )
        )

        // 5. Offline failure suppresses duplicate checks in-session, then allows retry after cold restart
        val offlineBanner = File(tempFolder.root, "Winlator/banners/OfflineGame.png").apply {
            parentFile!!.mkdirs()
            writeBytes(encodeTestPng(460, 215, Color.GRAY))
        }
        assertTrue(
            PrismOfficialArtworkFetcher.shouldFetchOrUpgrade(
                context, PrismOfficialArtworkFetcher.ArtworkKind.BANNER, "OfflineGame", offlineBanner, null
            )
        )
        PrismOfficialArtworkFetcher.markSessionChecked(
            PrismOfficialArtworkFetcher.ArtworkKind.BANNER, "OfflineGame", offlineBanner
        )
        assertFalse(
            PrismOfficialArtworkFetcher.shouldFetchOrUpgrade(
                context, PrismOfficialArtworkFetcher.ArtworkKind.BANNER, "OfflineGame", offlineBanner, null
            )
        )
        PrismOfficialArtworkFetcher.resetCachesForTest()
        assertTrue(
            PrismOfficialArtworkFetcher.shouldFetchOrUpgrade(
                context, PrismOfficialArtworkFetcher.ArtworkKind.BANNER, "OfflineGame", offlineBanner, null
            )
        )
    }

    @Test
    fun steamLibraryBannerCacheUpgradesLegacyHeaderOnceToHero() {
        val steamBanner = File(tempFolder.root, "steam-art/367520-banner.jpg").apply {
            parentFile!!.mkdirs()
            writeBytes(encodeTestPng(460, 215, Color.DKGRAY))
        }
        assertTrue(
            PrismOfficialArtworkFetcher.shouldFetchOrUpgradeSteamCache(context, 367520, isBanner = true, target = steamBanner)
        )

        val heroBytes = encodeTestPng(1920, 620, Color.rgb(20, 40, 80))
        PrismOfficialArtworkFetcher.httpFetcher = { url, _ ->
            when {
                url.contains("IStoreBrowseService/GetItems") -> PrismOfficialArtworkFetcher.HttpResult(404)
                url.endsWith("/library_hero.jpg") -> PrismOfficialArtworkFetcher.HttpResult(200, heroBytes)
                else -> PrismOfficialArtworkFetcher.HttpResult(404)
            }
        }

        val outcome = PrismOfficialArtworkFetcher.downloadSteamLibraryArtwork(
            context = context,
            appId = 367520,
            isBanner = true,
            destFile = steamBanner
        )
        assertEquals(PrismOfficialArtworkFetcher.OfficialFetchOutcome.DOWNLOADED_OFFICIAL, outcome)
        PrismOfficialArtworkFetcher.resetCachesForTest()
        assertFalse(
            PrismOfficialArtworkFetcher.shouldFetchOrUpgradeSteamCache(context, 367520, isBanner = true, target = steamBanner)
        )
    }

    @Test
    fun storeAssetsJsonParserExtractsHashed2024Paths() {
        val sample = """
            {
              "response": {
                "store_items": [
                  {
                    "appid": 1030300,
                    "assets": {
                      "library_capsule": "93637c34351160eaa7d7ff0cce69cb4312abb819/library_capsule.jpg",
                      "library_capsule_2x": "93637c34351160eaa7d7ff0cce69cb4312abb819/library_capsule_2x.jpg",
                      "library_hero": "70d7e70ae2fd0f8a46661d4a425cd84479dc7a61/library_hero.jpg",
                      "library_hero_2x": "70d7e70ae2fd0f8a46661d4a425cd84479dc7a61/library_hero_2x.jpg",
                      "header": "7983574d464e6559ac7e24275727f73a8bcca1f3/header.jpg"
                    }
                  }
                ]
              }
            }
        """.trimIndent()
        val parsed = PrismOfficialArtworkFetcher.parseStoreAssetsJson(sample)
        assertNotNull(parsed)
        assertEquals("93637c34351160eaa7d7ff0cce69cb4312abb819/library_capsule_2x.jpg", parsed!!.libraryCapsule2x)
        assertEquals("70d7e70ae2fd0f8a46661d4a425cd84479dc7a61/library_hero_2x.jpg", parsed.libraryHero2x)
        assertEquals("7983574d464e6559ac7e24275727f73a8bcca1f3/header.jpg", parsed.header)
    }

    @Test
    fun taiwuMisidentificationAndHardenedSteamSearchScoring() {
        // 1. Offline + online: 太吾异世录 must NOT resolve to 838350 (太吾绘卷) or 3452720 (太吾异世劫)
        PrismOfficialArtworkFetcher.httpFetcher = { url, _ ->
            if (url.contains("storesearch")) {
                PrismOfficialArtworkFetcher.HttpResult(
                    code = 200,
                    bytes = """{"items":[{"id":838350,"name":"太吾绘卷：天幕心帷","type":"app"},{"id":3452720,"name":"太吾异世劫","type":"app"}]}"""
                        .toByteArray(StandardCharsets.UTF_8)
                )
            } else {
                PrismOfficialArtworkFetcher.HttpResult(404)
            }
        }
        val yishilu = PrismOfficialArtworkFetcher.resolveSteamAppId(
            context = context,
            gameTitle = "太吾异世录",
            exePath = "D:/Games/太吾异世录/太吾异世录.exe"
        )
        assertEquals(PrismOfficialArtworkFetcher.AppIdLookupResult.NotFound, yishilu)

        // 2. Official spin-off 太吾异世劫 resolves 3452720 cleanly (never hijacked by 838350)
        val yishijie = PrismOfficialArtworkFetcher.resolveSteamAppId(
            context = context,
            gameTitle = "太吾异世劫",
            exePath = "D:/Games/太吾异世劫/Game.exe"
        )
        assertEquals(PrismOfficialArtworkFetcher.AppIdLookupResult.Found(3452720), yishijie)

        // 3. Hard installment-number veto & prefix boundary protection in selectBestSteamSearchMatch
        assertNull(
            PrismOfficialArtworkFetcher.selectBestSteamSearchMatch(
                "Dark Souls 2",
                JSONArray("""[{"id":374320,"name":"DARK SOULS III","type":"app"}]""")
            )
        )
        assertNull(
            PrismOfficialArtworkFetcher.selectBestSteamSearchMatch(
                "Resident Evil 4",
                JSONArray("""[{"id":883710,"name":"Resident Evil 2","type":"app"}]""")
            )
        )
        assertNull(
            PrismOfficialArtworkFetcher.selectBestSteamSearchMatch(
                "Grand Theft Auto IV",
                JSONArray("""[{"id":271590,"name":"Grand Theft Auto V","type":"app"}]""")
            )
        )
        assertNull(
            PrismOfficialArtworkFetcher.selectBestSteamSearchMatch(
                "Hades 2",
                JSONArray("""[{"id":1145360,"name":"Hades","type":"app"}]""")
            )
        )
        assertNull(
            PrismOfficialArtworkFetcher.selectBestSteamSearchMatch(
                "Portal",
                JSONArray("""[{"id":620,"name":"Portal 2","type":"app"}]""")
            )
        )
        assertNull(
            PrismOfficialArtworkFetcher.selectBestSteamSearchMatch(
                "War",
                JSONArray("""[{"id":230410,"name":"Warframe","type":"app"}]""")
            )
        )
        assertNull(
            PrismOfficialArtworkFetcher.selectBestSteamSearchMatch(
                "Star",
                JSONArray("""[{"id":413150,"name":"Stardew Valley","type":"app"}]""")
            )
        )
        assertNull(
            PrismOfficialArtworkFetcher.selectBestSteamSearchMatch(
                "The",
                JSONArray("""[{"id":518790,"name":"theHunter: Call of the Wild","type":"app"}]""")
            )
        )
        assertNull(
            PrismOfficialArtworkFetcher.selectBestSteamSearchMatch(
                "太吾",
                JSONArray("""[{"id":3452720,"name":"太吾异世劫","type":"app"},{"id":838350,"name":"太吾绘卷：天幕心帷","type":"app"}]""")
            )
        )
        assertNull(
            PrismOfficialArtworkFetcher.selectBestSteamSearchMatch(
                "战神：诸神黄昏",
                JSONArray("""[{"id":1593500,"name":"战神","type":"app"}]""")
            )
        )

        // Ordinary single-word Title-Case/lowercase names must NOT accidentally match unrelated multi-word initials
        assertNull(
            PrismOfficialArtworkFetcher.selectBestSteamSearchMatch(
                "Doom",
                JSONArray("""[{"id":999001,"name":"Dragons Of Old Magic","type":"app"}]""")
            )
        )
        assertNull(
            PrismOfficialArtworkFetcher.selectBestSteamSearchMatch(
                "Salt",
                JSONArray("""[{"id":999002,"name":"Shadows And Light Tactics","type":"app"}]""")
            )
        )
        assertFalse(PrismOfficialArtworkFetcher.isAcceptableExternalTitleMatch("Doom", "Dragons Of Old Magic"))
        assertEquals(
            1687950,
            PrismOfficialArtworkFetcher.selectBestSteamSearchMatch(
                "P5R",
                JSONArray("""[{"id":1687950,"name":"Persona 5 Royal","type":"app"}]""")
            )
        )

        // 4. Positive hardened matches: DLC rejection, NFKC/NFD diacritic folding, CJK numeral & bilingual exact
        assertEquals(
            838350,
            PrismOfficialArtworkFetcher.selectBestSteamSearchMatch(
                "Scroll of Taiwu",
                JSONArray(
                    """[
                      {"id":838350,"name":"The Scroll of Taiwu : Beyond The Dome","type":"app"},
                      {"id":4975570,"name":"The Scroll of Taiwu - Chicken Incarnation DLC","type":"app"}
                    ]"""
                )
            )
        )
        assertEquals(
            2322010,
            PrismOfficialArtworkFetcher.selectBestSteamSearchMatch(
                "God of War Ragnarok",
                JSONArray("""[{"id":2322010,"name":"God of War Ragnarök","type":"app"}]""")
            )
        )
        assertEquals(
            1543030,
            PrismOfficialArtworkFetcher.selectBestSteamSearchMatch(
                "仙剑奇侠传 7",
                JSONArray("""[{"id":1543030,"name":"仙剑奇侠传七","type":"app"}]""")
            )
        )
        assertEquals(
            1296830,
            PrismOfficialArtworkFetcher.selectBestSteamSearchMatch(
                "暖雪",
                JSONArray("""[{"id":1296830,"name":"暖雪 Warm Snow","type":"app"}]""")
            )
        )

        // 5. Shared external fallback verifier (SteamGridDB / TheGamesDB)
        assertFalse(PrismOfficialArtworkFetcher.isAcceptableExternalTitleMatch("太吾异世录", "太吾绘卷"))
        assertFalse(PrismOfficialArtworkFetcher.isAcceptableExternalTitleMatch("太吾异世录", "The Scroll of Taiwu"))
        assertFalse(PrismOfficialArtworkFetcher.isAcceptableExternalTitleMatch("Dark Souls 2", "DARK SOULS III"))
        assertFalse(PrismOfficialArtworkFetcher.isAcceptableExternalTitleMatch("Nine Sols", "Nine Sols Soundtrack"))
        assertFalse(PrismOfficialArtworkFetcher.isAcceptableExternalTitleMatch("Hades 2", "Hades"))
        assertTrue(PrismOfficialArtworkFetcher.isAcceptableExternalTitleMatch("Nine Sols", "Nine Sols"))
        assertTrue(PrismOfficialArtworkFetcher.isAcceptableExternalTitleMatch("暖雪", "暖雪 Warm Snow"))
        assertTrue(PrismOfficialArtworkFetcher.isAcceptableExternalTitleMatch("God of War Ragnarok", "God of War Ragnarök"))
        assertTrue(
            PrismOfficialArtworkFetcher.isAcceptableExternalTitleMatch(
                "Ghost of Tsushima",
                "Ghost of Tsushima DIRECTOR'S CUT"
            )
        )
    }

    @Test
    fun schemaV3EvictsStaleAutoArtPreservesUserArtAndPreventsCachePollution() {
        val coversDir = File(tempFolder.root, "Winlator/covers").apply { mkdirs() }
        val bannersDir = File(tempFolder.root, "Winlator/banners").apply { mkdirs() }
        val iconsDir = File(tempFolder.root, "Winlator/icons").apply { mkdirs() }
        val prefs = context.getSharedPreferences(PrismOfficialArtworkFetcher.PREFS_NAME, Context.MODE_PRIVATE)

        // 1. Simulate a stale v2 misidentified Prism auto-downloaded cover for 太吾异世录
        val staleCover = File(coversDir, "TaiwuYishilu.png").apply {
            writeBytes(encodeTestPng(300, 450, Color.RED))
        }
        prefs.edit()
            .putInt("ver:cover:TaiwuYishilu", 2)
            .putString("src:cover:TaiwuYishilu", PrismOfficialArtworkFetcher.SOURCE_OFFICIAL_STEAM)
            .putString("sig:cover:TaiwuYishilu", "${staleCover.lastModified()}:${staleCover.length()}")
            .apply()

        // v2 < v3 triggers re-evaluation
        assertTrue(
            PrismOfficialArtworkFetcher.shouldFetchOrUpgrade(
                context, PrismOfficialArtworkFetcher.ArtworkKind.COVER, "TaiwuYishilu", staleCover, null
            )
        )
        // Safe eviction removes the proven Prism v2 auto-downloaded file and stamps v3 no_official_match
        assertTrue(
            PrismOfficialArtworkFetcher.evictAutoGeneratedArtworkIfStale(context, "TaiwuYishilu", staleCover)
        )
        assertFalse(staleCover.exists())
        assertEquals(3, prefs.getInt("ver:cover:TaiwuYishilu", 0))
        assertEquals(PrismOfficialArtworkFetcher.SOURCE_NO_OFFICIAL_MATCH, prefs.getString("src:cover:TaiwuYishilu", null))

        // After cold restart, evicted slot respects negative TTL (no infinite retry loop)
        PrismOfficialArtworkFetcher.resetCachesForTest()
        assertFalse(
            PrismOfficialArtworkFetcher.shouldFetchOrUpgrade(
                context, PrismOfficialArtworkFetcher.ArtworkKind.COVER, "TaiwuYishilu", staleCover, null
            )
        )

        // 2. User-placed file (mismatched sig or unversioned) and *.user.png must NEVER be evicted
        val userPlacedCover = File(coversDir, "ManualGame.png").apply {
            writeBytes(encodeTestPng(300, 450, Color.BLUE))
        }
        assertFalse(
            PrismOfficialArtworkFetcher.evictAutoGeneratedArtworkIfStale(context, "ManualGame", userPlacedCover)
        )
        assertTrue(userPlacedCover.exists())

        val userCustomArt = File(iconsDir, "ManualGame.user.png").apply {
            writeBytes(encodeTestPng(300, 450, Color.GREEN))
        }
        assertFalse(
            PrismOfficialArtworkFetcher.evictAutoGeneratedArtworkIfStale(context, "ManualGame", userCustomArt)
        )
        assertTrue(userCustomArt.exists())

        // 3. Banner path inference works on 3-arg evictAutoGeneratedArtworkIfStale
        val staleBanner = File(bannersDir, "TaiwuYishilu.png").apply {
            writeBytes(encodeTestPng(640, 206, Color.YELLOW))
        }
        prefs.edit()
            .putInt("ver:banner:TaiwuYishilu", 2)
            .putString("src:banner:TaiwuYishilu", PrismOfficialArtworkFetcher.SOURCE_STEAMGRID_FALLBACK)
            .putString("sig:banner:TaiwuYishilu", "${staleBanner.lastModified()}:${staleBanner.length()}")
            .apply()
        assertTrue(
            PrismOfficialArtworkFetcher.evictAutoGeneratedArtworkIfStale(context, "TaiwuYishilu", staleBanner)
        )
        assertFalse(staleBanner.exists())

        // 4. Identity change (rename / exe change) triggers refresh on auto-generated cover, and clearArtworkCacheForShortcut resets all state
        val renamedCover = File(coversDir, "GameSlot.png").apply {
            writeBytes(encodeTestPng(300, 450, Color.CYAN))
        }
        val oldId = PrismOfficialArtworkFetcher.buildShortcutIdentity("Old Game", "C:/Games/Old/old.exe", null)
        val newId = PrismOfficialArtworkFetcher.buildShortcutIdentity("New Game", "C:/Games/New/new.exe", null)
        PrismOfficialArtworkFetcher.markOfficialSaved(
            context, PrismOfficialArtworkFetcher.ArtworkKind.COVER, "GameSlot", renamedCover,
            identity = oldId, resolvedAppId = 1809540
        )
        PrismOfficialArtworkFetcher.resetCachesForTest()
        assertFalse(
            PrismOfficialArtworkFetcher.shouldFetchOrUpgrade(
                context, PrismOfficialArtworkFetcher.ArtworkKind.COVER, "GameSlot", renamedCover, null, oldId
            )
        )
        assertTrue(
            PrismOfficialArtworkFetcher.shouldFetchOrUpgrade(
                context, PrismOfficialArtworkFetcher.ArtworkKind.COVER, "GameSlot", renamedCover, null, newId
            )
        )
        PrismOfficialArtworkFetcher.clearArtworkCacheForShortcut(context, "GameSlot", "Old Game", "old.exe")
        assertEquals(0, prefs.getInt("ver:cover:GameSlot", 0))

        // 5. Folder-fallback hit must NOT pollute the shortcut title's appid_v3 cache key
        PrismOfficialArtworkFetcher.resetCachesForTest()
        PrismOfficialArtworkFetcher.httpFetcher = { url, _ ->
            when {
                url.contains("term=abc") -> PrismOfficialArtworkFetcher.HttpResult(
                    200, """{"items":[]}""".toByteArray(StandardCharsets.UTF_8)
                )
                url.contains("term=Unlisted+Odyssey") || url.contains("term=Unlisted%20Odyssey") -> PrismOfficialArtworkFetcher.HttpResult(
                    200, """{"items":[{"id":999888,"name":"Unlisted Odyssey","type":"app"}]}""".toByteArray(StandardCharsets.UTF_8)
                )
                else -> PrismOfficialArtworkFetcher.HttpResult(404)
            }
        }
        val resolved = PrismOfficialArtworkFetcher.resolveSteamAppId(
            context = context,
            gameTitle = "abc",
            exePath = "D:/Games/Unlisted Odyssey/abc.exe"
        )
        assertEquals(PrismOfficialArtworkFetcher.AppIdLookupResult.Found(999888), resolved)
        // Folder key cached 999888, title key "abc" cached -1 (NOT polluted with 999888!)
        assertEquals(999888, prefs.getInt("appid_v3:unlistedodyssey", 0))
        assertEquals(-1, prefs.getInt("appid_v3:abc", 0))
    }
}
