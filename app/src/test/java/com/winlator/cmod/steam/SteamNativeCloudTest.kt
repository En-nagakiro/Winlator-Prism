package com.winlator.cmod.steam

import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.nio.file.Files

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [28])
class SteamNativeCloudTest {
    private fun roots(): Map<String, File> {
        val dir = File(RuntimeEnvironment.getApplication().filesDir, "cloud-paths").apply { mkdirs() }
        return mapOf("steamuserdata" to File(dir, "remote"), "winappdatalocallow" to File(dir, "LocalLow"), "root" to File(dir, "home"))
    }
    @Test fun resolvesRemoteAndWindowsPathsWithoutStartingWine() {
        val r = roots()
        assertEquals(File(r.getValue("steamuserdata"), "slot1.sav").canonicalFile, SteamNativeCloud.resolve("remote/slot1.sav", r, 76561198000000001L))
        assertEquals(File(r.getValue("winappdatalocallow"), "Studio/Game/76561198000000001/save.dat").canonicalFile,
            SteamNativeCloud.resolve("%WinAppDataLocalLow%/Studio/Game/{64BitSteamID}/save.dat", r, 76561198000000001L))
        assertEquals(File(r.getValue("root"), "Game/save").canonicalFile, SteamNativeCloud.resolve("ROOT_MOD/Game/save", r, 1))
    }
    @Test fun rejectsTraversalUnknownPlatformsAndUnexpandedRoots() {
        val r = roots()
        listOf("../file", "%WinAppDataLocalLow%/../../bad", "/etc/passwd", "C:/Windows/file", "%LinuxHome%/.save", "%WinAppDataLocalLow%/{UnknownID}/file").forEach {
            assertThrows(it, IllegalArgumentException::class.java) { SteamNativeCloud.resolve(it, r, 1) }
        }
    }
    @Test fun refusesSymlinkEscapesInsideTheSaveDirectory() {
        val r = roots(); val base = r.getValue("steamuserdata").apply { mkdirs() }
        val outside = File(base.parentFile, "outside").apply { mkdirs() }
        Files.createSymbolicLink(File(base, "link").toPath(), outside.toPath())
        assertThrows(IllegalArgumentException::class.java) { SteamNativeCloud.resolve("link/save.dat", r, 1) }
    }
    @Test fun socialIsOffByDefaultAndExplicitChoiceIsPreserved() {
        val context = RuntimeEnvironment.getApplication()
        SteamSettings.setEnabled(context, true)
        context.getSharedPreferences("steam-settings", 0).edit().remove("social").commit()
        assertFalse(SteamSocial.enabled(context))
        context.getSharedPreferences("steam-settings", 0).edit().putBoolean("social", true).commit()
        assertTrue(SteamSocial.enabled(context))
    }

    @Test fun ufsWildcardStarDotStarMatchesExtensionlessFilesAndPairedSiblingsOnly() {
        val dir = File(RuntimeEnvironment.getApplication().cacheDir, "ufs-discovery-test").apply {
            deleteRecursively()
            mkdirs()
        }
        try {
            // *.* matches extensionless files (Loop Hero), while loop*.* still requires a dot.
            val loopDir = File(dir, "loop").apply { mkdirs() }
            listOf("loop_save0", "loop_config", "loop_save0.bak").forEach { File(loopDir, it).writeText(it) }
            val starDotStar = SteamNativeCloud.compileUfsRule(org.json.JSONObject("""{"pattern":"*.*"}"""))
            assertEquals(
                setOf("loop_save0", "loop_config", "loop_save0.bak"),
                SteamNativeCloud.discoverUfsMatchingFiles(loopDir, starDotStar, recursive = false).map { it.name }.toSet(),
            )
            val prefixDot = SteamNativeCloud.compileUfsRule(org.json.JSONObject("""{"pattern":"loop*.*"}"""))
            assertEquals(
                setOf("loop_save0.bak"),
                SteamNativeCloud.discoverUfsMatchingFiles(loopDir, prefixDot, recursive = false).map { it.name }.toSet(),
            )

            // Siblings only pair with matched primary files (GameNative #2535): orphan other.tga / notes.txt excluded.
            val savesDir = File(dir, "saves").apply { mkdirs() }
            listOf("slot1.save", "slot1.txt", "slot1.TGA", "slot2.save", "other.tga", "notes.txt", "steam_autocloud.vdf")
                .forEach { File(savesDir, it).writeText(it) }
            val pairedRule = SteamNativeCloud.compileUfsRule(
                org.json.JSONObject("""{"pattern":"*.save","siblings":"txt; .tga, ../evil, *"}""")
            )
            assertEquals(
                setOf("slot1.save", "slot1.txt", "slot1.TGA", "slot2.save"),
                SteamNativeCloud.discoverUfsMatchingFiles(savesDir, pairedRule, recursive = false).map { it.name }.toSet(),
            )

            // Object-shaped siblings map works and rejects traversal tokens.
            val objDir = File(dir, "obj").apply { mkdirs() }
            listOf("profile.bin", "profile.bak", "profile.meta", "other.bak").forEach { File(objDir, it).writeText(it) }
            val objRule = SteamNativeCloud.compileUfsRule(
                org.json.JSONObject("""{"pattern":"profile.bin","siblings":{"0":"bak","1":".meta","2":"../evil"}}""")
            )
            assertEquals(
                setOf("profile.bin", "profile.bak", "profile.meta"),
                SteamNativeCloud.discoverUfsMatchingFiles(objDir, objRule, recursive = false).map { it.name }.toSet(),
            )
        } finally {
            dir.deleteRecursively()
        }
    }
}
