package com.winlator.cmod.container

import android.content.Context
import com.winlator.cmod.core.FileUtils
import com.winlator.cmod.core.GPUInformation
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], shadows = [ContainerShortcutDelegationTest.GpuShadow::class])
class ContainerShortcutDelegationTest {

    @Implements(value = GPUInformation::class, isInAndroidSdk = false)
    class GpuShadow {
        companion object {
            @JvmStatic
            @Implementation
            fun __staticInitializer__() {}

            @JvmStatic
            @Implementation
            fun getRenderer(driver: String?, context: Context?): String = "Test GPU"
        }
    }

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun containerJsonRoundTripPreservesUnknownTopLevelAndExtras() {
        val root = tempFolder.newFolder("container_1")
        val sourceJson = """
            {
              "id": 1,
              "name": "Container-1",
              "screenSize": "1280x720",
              "envVars": "WINEESYNC=1 TU_DEBUG=noconform,sysmem MESA_SHADER_CACHE_MAX_SIZE=512MB",
              "graphicsDriver": "wrapper",
              "graphicsDriverConfig": "vulkanVersion=1.3;version=turnip27.0.0;presentMode=mailbox;customGfxKey=enabled",
              "emulator": "FEXCore",
              "dxwrapper": "dxvk+vkd3d",
              "dxwrapperConfig": "version=2.3.1,framerate=60,async=1,customDxKey=hello",
              "audioDriver": "alsa-oboe",
              "wincomponents": "direct3d=1,directsound=0,directmusic=0,directshow=0,directplay=0,xaudio=0,vcrun2010=1",
              "drives": "F:/storage/emulated/0D:/storage/emulated/0/Download",
              "fexcoreVersion": "2611",
              "fexcorePreset": "INTERMEDIATE",
              "box64Preset": "COMPATIBILITY",
              "wineVersion": "proton-11.0-7-arm64ec",
              "extraData": {
                "hudMode": "2",
                "frameGenEngine": "wfg",
                "frameGen": "1",
                "frameGenMultiplier": "3",
                "openGlDefaultInitialized": "1",
                "customFutureExtra": "prism-v6"
              },
              "futureTopLevelFlag": true,
              "futureTopLevelObj": {"tag": "preserve-me"}
            }
        """.trimIndent()

        val c1 = Container(1)
        c1.setRootDir(root)
        c1.loadData(JSONObject(sourceJson))
        c1.saveData()

        val persistedText = FileUtils.readString(c1.configFile)
        val persisted = JSONObject(persistedText)
        assertEquals("prism-v6", persisted.getJSONObject("extraData").getString("customFutureExtra"))
        assertEquals("1", persisted.getJSONObject("extraData").getString("openGlDefaultInitialized"))
        assertTrue(persisted.getBoolean("futureTopLevelFlag"))
        assertEquals("preserve-me", persisted.getJSONObject("futureTopLevelObj").getString("tag"))

        val c2 = Container(1)
        c2.setRootDir(root)
        c2.loadData(persisted)
        assertEquals("Container-1", c2.name)
        assertEquals("1280x720", c2.screenSize)
        assertEquals("prism-v6", c2.getExtra("customFutureExtra"))
        assertEquals("2", c2.getExtra("hudMode"))
        assertEquals("3", c2.getExtra("frameGenMultiplier"))
        assertTrue(c2.graphicsDriverConfig.contains("customGfxKey=enabled"))
        assertTrue(c2.dxWrapperConfig.contains("customDxKey=hello"))
    }

    @Test
    fun containerHasEnvVarUsesSpaceAwareLookupEvenWithCommasInValues() {
        val c = Container(1)
        c.setEnvVars("WINEESYNC=1 TU_DEBUG=noconform,sysmem FOO=bar")
        assertTrue(c.hasEnvVar("WINEESYNC"))
        assertTrue(c.hasEnvVar("WINEESYNC=1"))
        assertTrue(c.hasEnvVar("tu_debug=noconform,sysmem"))
        assertTrue(c.hasEnvVar("FOO=bar"))
        assertFalse(c.hasEnvVar("WINEESYNC=0"))
        assertFalse(c.hasEnvVar("sysmem"))
        assertFalse(c.hasEnvVar("MISSING"))
    }

    @Test
    fun shortcutDesktopCodecPreservesContainerIdLineRestoresCorruptedHeaderAndResolvesEffectiveConfig() {
        val root = tempFolder.newFolder("container_shortcut")
        val container = Container(7)
        container.setRootDir(root)
        container.setEnvVars("BASE=1 MESA_GL_VERSION_OVERRIDE=4.6")
        container.putExtra("autoMesaGlVersionOverride", "1")
        container.setAudioDriver("alsa-oboe")
        container.setDisplayXPresentMode("fifo")

        val desktopDir = container.desktopDir
        assertTrue(desktopDir.isDirectory || desktopDir.mkdirs())
        val shortcutFile = File(desktopDir, "MyGame.desktop")
        FileUtils.writeString(
            shortcutFile,
            """
                [Desktop Entry]
                Name=My Game
                Exec=env WINEPREFIX="/home/xuser/.wine" wine C:\\Games\\My\ Game\\game.exe
                StartupWMClass=game.exe

                [Extra Data]
                audioDriver=pulseaudio
                displayXPresentMode=mailbox
                envVars=GAME_OPT=1
                container_id:7
            """.trimIndent() + "\n"
        )

        val shortcut = Shortcut(container, shortcutFile)
        assertEquals("pulse-audio-gn", shortcut.audioDriver)
        assertEquals("mailbox", shortcut.displayXPresentMode)
        assertEquals("1", shortcut.getExtra("gameSettingsSnapshot"))
        // Automatic Mesa override stripped during initial snapshot merge, custom env preserved
        assertTrue(shortcut.effectiveEnvVars.contains("BASE=1"))
        assertTrue(shortcut.effectiveEnvVars.contains("GAME_OPT=1"))
        assertFalse(shortcut.effectiveEnvVars.contains("MESA_GL_VERSION_OVERRIDE"))

        val savedAfterSnapshot = FileUtils.readString(shortcutFile)
        assertTrue("container_id line must be preserved", savedAfterSnapshot.contains("container_id:7"))

        // Simulate corrupted/empty header on disk: saveData() must restore cached [Desktop Entry]
        FileUtils.writeString(shortcutFile, "")
        shortcut.putExtra("customNote", "recovered")
        shortcut.saveData()
        val recovered = FileUtils.readString(shortcutFile)
        assertTrue(recovered.contains("Exec=env WINEPREFIX="))
        assertTrue(recovered.contains("customNote=recovered"))
        assertTrue(recovered.contains("container_id:7"))

        val resolved = shortcut.resolveEffectiveConfig()
        assertEquals("pulse-audio-gn", resolved.audio.driver)
        assertEquals("mailbox", resolved.display.displayXPresentMode)
    }
}
