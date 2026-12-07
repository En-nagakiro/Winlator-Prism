package com.winlator.cmod.ui.library

import android.graphics.Bitmap
import androidx.compose.ui.BiasAlignment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class PrismArtworkAndStorageStatsTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun portraitHeroReusesDownloadedCoverAndTopBiasesVerticalPoster() {
        val item = LibraryItem(
            id = "local-ddlc",
            shortcutPath = "/tmp/Doki Doki Literature Club Plus.desktop",
            name = "Doki Doki Literature Club Plus",
            containerName = "Proton 11.0-7",
            coverPath = "/sdcard/Winlator/covers/DDLC.png",
            bannerPath = "/sdcard/Winlator/banners/DDLC.png",
            iconPath = "/sdcard/Winlator/icons/DDLC.png",
            fallbackIcon = null,
            favorite = false,
            lastRunAt = 0L
        )
        assertEquals(
            "Portrait hero must reuse downloaded cover rather than cropping wide banner",
            "/sdcard/Winlator/covers/DDLC.png",
            libraryPosterPath(item, preferBanner = false)
        )
        assertEquals(
            "Banner fallback still works when no cover exists",
            "/sdcard/Winlator/banners/DDLC.png",
            libraryPosterPath(item.copy(coverPath = null), preferBanner = false)
        )
        assertEquals(
            "User custom artwork always overrides auto-downloaded cover and banner",
            "/sdcard/Winlator/icons/DDLC.user.png",
            libraryPosterPath(item.copy(iconPath = "/sdcard/Winlator/icons/DDLC.user.png"), preferBanner = false)
        )

        val tallCover = Bitmap.createBitmap(600, 900, Bitmap.Config.ARGB_8888)
        val wideBanner = Bitmap.createBitmap(920, 430, Bitmap.Config.ARGB_8888)
        try {
            assertEquals(BiasAlignment(0f, -0.88f), resolvePortraitHeroAlignment(tallCover))
            assertEquals(BiasAlignment(0f, -0.15f), resolvePortraitHeroAlignment(wideBanner))
        } finally {
            tallCover.recycle()
            wideBanner.recycle()
        }
    }

    @Test
    fun detailArtworkReusesCoverInPortraitBannerInLandscapeAndPrioritizesUserArtwork() {
        val ext = tempFolder.newFolder("ext")
        val cover = File(ext, "Winlator/covers/DDLC.png").apply { parentFile!!.mkdirs(); writeBytes(byteArrayOf(1)) }
        val banner = File(ext, "Winlator/banners/DDLC.png").apply { parentFile!!.mkdirs(); writeBytes(byteArrayOf(1)) }
        val shortcutPath = "/data/user/0/com.winlator.prism/files/home/Desktop/DDLC.desktop"

        assertEquals(
            cover.path,
            resolveDetailArtworkPath(banner.path, shortcutPath, landscape = false, externalStorageDir = ext)
        )
        assertEquals(
            banner.path,
            resolveDetailArtworkPath(banner.path, shortcutPath, landscape = true, externalStorageDir = ext)
        )

        val userArt = File(ext, "Winlator/icons/DDLC.user.png").apply { parentFile!!.mkdirs(); writeBytes(byteArrayOf(1)) }
        assertEquals(
            userArt.path,
            resolveDetailArtworkPath(banner.path, shortcutPath, landscape = false, externalStorageDir = ext)
        )
        assertEquals(
            userArt.path,
            resolveDetailArtworkPath(banner.path, shortcutPath, landscape = true, externalStorageDir = ext)
        )
    }

    @Test
    fun dedicatedGameFolderIsAllowedAndMeasuredAccurately() {
        val ext = tempFolder.newFolder("storage_root")
        val download = File(ext, "Download").apply { mkdirs() }
        val ddlcDir = File(download, "Doki Doki Literature Club Plus").apply { mkdirs() }
        val exe = File(ddlcDir, "Doki Doki Literature Club Plus.exe").apply { writeBytes(ByteArray(1024)) }
        File(ddlcDir, "Doki Doki Literature Club Plus_Data/sharedassets0.assets").apply {
            parentFile!!.mkdirs()
            writeBytes(ByteArray(4096))
        }
        File(ddlcDir, "MonoBleedingEdge/mono.dll").apply {
            parentFile!!.mkdirs()
            writeBytes(ByteArray(512))
        }
        File(ddlcDir, "_CommonRedist/vcredist.exe").apply {
            parentFile!!.mkdirs()
            writeBytes(ByteArray(256))
        }

        val resolved = GameStatsLoader.resolveGameDirectory(exe)!!
        assertEquals(ddlcDir.canonicalFile, resolved.canonicalFile)
        assertFalse(
            "Dedicated Unity game folder must not be rejected as broad",
            GameStatsLoader.isBroadOrSharedDirectory(
                dir = resolved,
                explicitBroadDirs = listOf(ext, download),
                storageRoots = listOf(ext, download)
            )
        )

        val (bytes, truncated) = GameStatsLoader.folderSize(resolved)
        assertFalse(truncated)
        assertEquals(1024L + 4096L + 512L + 256L, bytes)
    }

    @Test
    fun sharedHubFoldersAndMixedMultiGameFoldersAreRejected() {
        val ext = tempFolder.newFolder("shared_storage")
        val download = File(ext, "Download").apply { mkdirs() }
        val roots = listOf(ext, download)

        val gamesDir = File(ext, "Games").apply { mkdirs() }
        val dlGamesDir = File(download, "Games").apply { mkdirs() }
        val quarkDir = File(download, "QuarkDownload").apply { mkdirs() }
        val cnGamesDir = File(download, "PC游戏").apply { mkdirs() }
        val progFilesX86 = File(ext, "drive_c/Program Files (x86)").apply { mkdirs() }
        val directGameDir = File(download, "Game").apply { mkdirs() }

        for (broad in listOf(gamesDir, dlGamesDir, quarkDir, cnGamesDir, progFilesX86, directGameDir)) {
            assertTrue(
                "${broad.name} must be detected as a shared/broad folder",
                GameStatsLoader.isBroadOrSharedDirectory(broad, roots, roots)
            )
        }

        // Nested legitimate game subfolder named "Game" inside a dedicated game folder must NOT be rejected
        val nestedGameSubdir = File(download, "SomeRPG/Game").apply { mkdirs() }
        assertFalse(
            "Dedicated game's own nested Game/ directory must not be falsely rejected",
            GameStatsLoader.isBroadOrSharedDirectory(nestedGameSubdir, roots, roots)
        )

        // Arbitrary folder holding two Unity *_Data directories (mixed multi-game extraction)
        val mixedUnity = File(download, "MyCustomDir").apply { mkdirs() }
        File(mixedUnity, "DDLC_Data").mkdirs()
        File(mixedUnity, "HollowKnight_Data").mkdirs()
        assertTrue(
            "Folder containing multiple Unity *_Data directories must be rejected",
            GameStatsLoader.isBroadOrSharedDirectory(mixedUnity, roots, roots)
        )

        // Arbitrary folder holding two unrelated sibling game subfolders with their own executables
        val mixedSiblings = File(download, "Unsorted").apply { mkdirs() }
        File(mixedSiblings, "AlphaGame/Alpha.exe").apply { parentFile!!.mkdirs(); writeBytes(byteArrayOf(1)) }
        File(mixedSiblings, "BetaGame/Beta.exe").apply { parentFile!!.mkdirs(); writeBytes(byteArrayOf(1)) }
        assertTrue(
            "Folder containing multiple sibling game directories must be rejected",
            GameStatsLoader.isBroadOrSharedDirectory(mixedSiblings, roots, roots)
        )

        // Arbitrary folder that is an ancestor of another shortcut's game subfolder
        val parentOfOtherShortcut = File(download, "CollectionX").apply { mkdirs() }
        val otherShortcutExe = File(parentOfOtherShortcut, "OtherTitle/OtherTitle.exe").apply {
            parentFile!!.mkdirs()
            writeBytes(byteArrayOf(1))
        }
        assertTrue(
            "Folder containing another shortcut's nested game directory must be rejected",
            GameStatsLoader.isBroadOrSharedDirectory(
                dir = parentOfOtherShortcut,
                explicitBroadDirs = roots,
                storageRoots = roots,
                siblingExeFiles = listOf(otherShortcutExe)
            )
        )

        // Folder with Android storage-root fingerprint (DCIM + Android)
        val phoneBackup = File(download, "PhoneCopy").apply { mkdirs() }
        File(phoneBackup, "Android").mkdirs()
        File(phoneBackup, "DCIM").mkdirs()
        assertTrue(
            "Folder with Android storage root markers must be rejected",
            GameStatsLoader.isBroadOrSharedDirectory(phoneBackup, roots, roots)
        )
    }

    @Test
    fun binarySubdirClimbsToDedicatedGameRootOnly() {
        val ext = tempFolder.newFolder("ue_storage")
        val games = File(ext, "Games").apply { mkdirs() }
        val ueExe = File(games, "MyUnrealGame/Binaries/Win64/MyUnrealGame-Win64-Shipping.exe").apply {
            parentFile!!.mkdirs()
            writeBytes(byteArrayOf(1))
        }
        val resolved = GameStatsLoader.resolveGameDirectory(ueExe)!!
        assertEquals("MyUnrealGame", resolved.name)
        assertFalse(GameStatsLoader.isBroadOrSharedDirectory(resolved, listOf(ext), listOf(ext)))

        val looseWin64Exe = File(games, "Win64/DDLC.exe").apply {
            parentFile!!.mkdirs()
            writeBytes(byteArrayOf(1))
        }
        val climbed = GameStatsLoader.resolveGameDirectory(looseWin64Exe)!!
        assertEquals("Games", climbed.name)
        assertTrue(GameStatsLoader.isBroadOrSharedDirectory(climbed, listOf(ext), listOf(ext)))
    }
}
