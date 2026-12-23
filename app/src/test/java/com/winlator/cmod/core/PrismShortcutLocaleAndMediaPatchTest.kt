package com.winlator.cmod.core

import android.content.Context
import com.winlator.cmod.container.Container
import com.winlator.cmod.container.Shortcut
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
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], shadows = [PrismShortcutLocaleAndMediaPatchTest.GpuShadow::class])
class PrismShortcutLocaleAndMediaPatchTest {
    @Implements(value = GPUInformation::class, isInAndroidSdk = false)
    class GpuShadow {
        companion object {
            @JvmStatic @Implementation fun __staticInitializer__() {}
            @JvmStatic @Implementation fun getRenderer(driver: String?, context: Context?): String = "Test GPU"
        }
    }

    @get:Rule
    val tempFolder = TemporaryFolder()

    private var sequence = 0

    private fun newContainer(locale: String): Container {
        val root = tempFolder.newFolder("container_${sequence++}")
        return Container(1).apply {
            setRootDir(root)
            setName("Test")
            setScreenSize("1280x720")
            setLC_ALL(locale)
        }
    }

    private fun newJapaneseKirikiriGame(): File {
        val dir = tempFolder.newFolder("ゲーム_${sequence++}")
        File(dir, "data.xp3").writeText("xp3")
        return File(dir, "ゲーム.exe").apply { writeBytes(byteArrayOf(1)) }
    }

    private fun newTvp2KirikiriGame(): File {
        val dir = tempFolder.newFolder("tvp2_${sequence++}")
        File(dir, "data.xp3").writeText("xp3")
        val marker = "TVP(KIRIKIRI) 2 core".toByteArray(Charsets.UTF_16LE)
        return File(dir, "tvp2_game.exe").apply {
            writeBytes(ByteArray(64) + marker + ByteArray(64))
        }
    }

    private fun writeDesktopShortcut(
        container: Container,
        name: String,
        exeFile: File,
        extras: String = "",
    ): File {
        val desktopDir = container.getDesktopDir()
        desktopDir.mkdirs()
        val file = File(desktopDir, "$name.desktop")
        val content = buildString {
            appendLine("[Desktop Entry]")
            appendLine("Name=$name")
            appendLine("Exec=env WINEPREFIX=\"${container.rootDir.absolutePath}/.wine\" wine \"${exeFile.absolutePath}\"")
            appendLine("Type=Application")
            appendLine("Icon=$name")
            appendLine("container_id:${container.id}")
            if (extras.isNotEmpty()) {
                appendLine()
                appendLine("[Extra Data]")
                append(extras)
                if (!extras.endsWith("\n")) appendLine()
            }
        }
        file.writeText(content)
        return file
    }

    @Test
    fun newJapaneseVnShortcutOverridesInheritedContainerDefaultLocale() {
        val container = newContainer("zh_CN.UTF-8")
        val exe = newJapaneseKirikiriGame()
        val desktop = writeDesktopShortcut(container, "七人の魔女", exe)
        val shortcut = Shortcut(container, desktop)

        // Shortcut construction snapshots the container default into lc_all.
        assertEquals("zh_CN.UTF-8", shortcut.getExtra("lc_all"))

        PrismGameCompatEngine.applyAutoDetectionToNewShortcut(shortcut, exe)

        assertEquals("galgame", shortcut.getExtra("prismSceneProfile"))
        assertEquals("ja_JP.UTF-8", shortcut.getExtra("lc_all"))
        assertEquals("1", shortcut.getExtra(PrismGameCompatEngine.EXTRA_LOCALE_AUTO))
        assertEquals("ja_JP.UTF-8", shortcut.getExtra("lc_all", container.getLC_ALL()))
    }

    @Test
    fun legacyAutoDetectedShortcutIsMigratedOnlyWhenLocaleIsStillInherited() {
        val container = newContainer("zh_CN.UTF-8")
        val exe = newJapaneseKirikiriGame()
        val legacy = Shortcut(
            container,
            writeDesktopShortcut(
                container,
                "Legacy",
                exe,
                "gameSettingsSnapshot=1\nprismSceneProfile=galgame\nlc_all=zh_CN.UTF-8\n",
            ),
        )
        assertTrue(PrismGameCompatEngine.applyLaunchLocaleAutoDetection(legacy))
        assertEquals("ja_JP.UTF-8", legacy.getExtra("lc_all"))
        assertEquals("1", legacy.getExtra(PrismGameCompatEngine.EXTRA_LOCALE_AUTO))

        val explicitOther = Shortcut(
            container,
            writeDesktopShortcut(
                container,
                "ExplicitOther",
                exe,
                "gameSettingsSnapshot=1\nprismSceneProfile=galgame\nlc_all=en_US.UTF-8\n",
            ),
        )
        assertFalse(PrismGameCompatEngine.applyLaunchLocaleAutoDetection(explicitOther))
        assertEquals("en_US.UTF-8", explicitOther.getExtra("lc_all"))

        val explicitFollow = Shortcut(
            container,
            writeDesktopShortcut(
                container,
                "ExplicitFollow",
                exe,
                "gameSettingsSnapshot=1\nprismSceneProfile=galgame\nlc_all=zh_CN.UTF-8\nprismLocaleExplicit=1\n",
            ),
        )
        assertFalse(PrismGameCompatEngine.applyLaunchLocaleAutoDetection(explicitFollow))
        assertEquals("zh_CN.UTF-8", explicitFollow.getExtra("lc_all"))
    }

    @Test
    fun legacyMigrationSkipsChinesePatchedVisualNovels() {
        val container = newContainer("zh_CN.UTF-8")
        val exe = newJapaneseKirikiriGame()
        File(exe.parentFile, "patch_chs.txt").writeText("cn patch")
        val shortcut = Shortcut(
            container,
            writeDesktopShortcut(
                container,
                "Patched",
                exe,
                "gameSettingsSnapshot=1\nprismSceneProfile=galgame\nlc_all=zh_CN.UTF-8\n",
            ),
        )
        assertFalse(PrismGameCompatEngine.applyLaunchLocaleAutoDetection(shortcut))
        assertEquals("zh_CN.UTF-8", shortcut.getExtra("lc_all"))
    }

    // -------------------------------------------------------------------------
    // WMV IWMStreamConfig::GetStreamName Wine patch
    // -------------------------------------------------------------------------

    // -------------------------------------------------------------------------
    // Legacy TVP2 / KiriKiri 2 CNC-DDraw auto compatibility
    // -------------------------------------------------------------------------

    @Test
    fun newTvp2KirikiriShortcutAutoEnablesCncDdrawAndJapaneseLocale() {
        val container = newContainer("zh_CN.UTF-8")
        val exe = newTvp2KirikiriGame()
        val shortcut = Shortcut(container, writeDesktopShortcut(container, "Tvp2", exe))

        assertTrue(PrismGameCompatEngine.isLegacyTvp2Core(exe))
        PrismGameCompatEngine.applyAutoDetectionToNewShortcut(shortcut, exe)

        assertEquals("galgame", shortcut.getExtra("prismSceneProfile"))
        assertEquals("1", shortcut.getExtra(PrismGameCompatEngine.EXTRA_DDRAW_COMPAT_AUTO))
        val dxCfg = KeyValueSet(shortcut.getExtra("dxwrapperConfig", shortcut.container.dxWrapperConfig))
        assertEquals("cnc-ddraw", dxCfg.get("ddrawrapper").trim())
    }

    @Test
    fun genericKirikiriShortcutDoesNotForceCncDdraw() {
        val container = newContainer("ja_JP.UTF-8")
        val exe = newJapaneseKirikiriGame()
        val shortcut = Shortcut(container, writeDesktopShortcut(container, "GenericKrkr", exe))

        assertFalse(PrismGameCompatEngine.isLegacyTvp2Core(exe))
        PrismGameCompatEngine.applyAutoDetectionToNewShortcut(shortcut, exe)

        val dxCfg = KeyValueSet(shortcut.getExtra("dxwrapperConfig", shortcut.container.dxWrapperConfig))
        assertFalse("cnc-ddraw".equals(dxCfg.get("ddrawrapper").trim(), ignoreCase = true))
    }

    @Test
    fun legacyAutoShortcutMigrationEnablesCncDdrawButRespectsExplicitChoice() {
        val container = newContainer("ja_JP.UTF-8")
        val exe = newTvp2KirikiriGame()
        val legacy = Shortcut(
            container,
            writeDesktopShortcut(
                container, "LegacyTvp2", exe,
                "gameSettingsSnapshot=1\nprismSceneProfile=galgame\n",
            ),
        )
        assertTrue(PrismGameCompatEngine.applyLaunchCncDdrawAutoDetection(legacy))
        assertEquals(
            "cnc-ddraw",
            KeyValueSet(legacy.getExtra("dxwrapperConfig", legacy.container.dxWrapperConfig)).get("ddrawrapper").trim(),
        )
        assertEquals("1", legacy.getExtra(PrismGameCompatEngine.EXTRA_DDRAW_COMPAT_AUTO))

        val explicit = Shortcut(
            container,
            writeDesktopShortcut(
                container, "ExplicitDdraw", exe,
                "gameSettingsSnapshot=1\nprismSceneProfile=galgame\nprismDdrawCompatExplicit=1\n",
            ),
        )
        assertFalse(PrismGameCompatEngine.applyLaunchCncDdrawAutoDetection(explicit))
        assertFalse(
            "cnc-ddraw".equals(
                KeyValueSet(explicit.getExtra("dxwrapperConfig", explicit.container.dxWrapperConfig)).get("ddrawrapper").trim(),
                ignoreCase = true,
            ),
        )
    }

    @Test
    fun tvp2CncDdrawUsesPrismGdiConfigUnlessUserOverridePresent() {
        val container = newContainer("ja_JP.UTF-8")
        val exe = newTvp2KirikiriGame()
        val shortcut = Shortcut(
            container,
            writeDesktopShortcut(
                container, "Tvp2Env", exe,
                "prismSceneProfile=galgame\ndxwrapperConfig=version=3.2.1,ddrawrapper=cnc-ddraw\n",
            ),
        )
        val defaultEnv = EnvVars("CNC_DDRAW_CONFIG_FILE=C:\\windows\\syswow64\\ddraw.ini")
        PrismGameCompatEngine.applyCncDdrawGdiConfigEnv(shortcut, exe, defaultEnv)
        assertEquals("C:\\windows\\syswow64\\prism-cnc-ddraw-gdi.ini", defaultEnv.get("CNC_DDRAW_CONFIG_FILE"))

        val customEnv = EnvVars("CNC_DDRAW_CONFIG_FILE=D:\\ddraw.ini")
        PrismGameCompatEngine.applyCncDdrawGdiConfigEnv(shortcut, exe, customEnv)
        assertEquals("D:\\ddraw.ini", customEnv.get("CNC_DDRAW_CONFIG_FILE"))

        val nonTvpExe = newJapaneseKirikiriGame()
        val nonTvpEnv = EnvVars("CNC_DDRAW_CONFIG_FILE=C:\\windows\\syswow64\\ddraw.ini")
        PrismGameCompatEngine.applyCncDdrawGdiConfigEnv(shortcut, nonTvpExe, nonTvpEnv)
        assertEquals("C:\\windows\\syswow64\\ddraw.ini", nonTvpEnv.get("CNC_DDRAW_CONFIG_FILE"))
    }

    @Test
    fun legacyMailboxRendererPresentModeMigratesOnceToFifoWithoutTouchingDriverMode() {
        val container = newContainer("en_US.UTF-8")
        val exe = newJapaneseKirikiriGame()
        val shortcut = Shortcut(
            container,
            writeDesktopShortcut(
                container, "LegacyMailbox", exe,
                "rendererPresentMode=mailbox\n" +
                    "graphicsDriverConfig=vulkanVersion=1.3;version=;presentMode=mailbox;syncFrame=0\n",
            ),
        )
        assertTrue(PrismGameCompatEngine.applyLaunchPresentModeMigration(shortcut))
        assertEquals("fifo", shortcut.getRendererPresentMode())
        // Driver/guest WSI present mode must be preserved; only 呈像模式 migrates.
        assertTrue(shortcut.getExtra("graphicsDriverConfig", "").contains("presentMode=mailbox"))

        // The one-time marker must not override a deliberate later opt-in.
        shortcut.setRendererPresentMode("mailbox")
        shortcut.saveData()
        assertFalse(PrismGameCompatEngine.applyLaunchPresentModeMigration(shortcut))
        assertEquals("mailbox", shortcut.getRendererPresentMode())
    }

    private fun writeSyntheticPe(
        file: File,
        machine: Int,
        imageBase: Long,
        pe32Plus: Boolean,
        code: ByteArray,
        rdata: ByteArray,
        relocRvas: List<Int> = emptyList(),
    ): File {
        val bytes = ByteArray(0x5000)
        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        bytes[0] = 'M'.code.toByte()
        bytes[1] = 'Z'.code.toByte()
        val peOff = 0x80
        bb.putInt(0x3c, peOff)
        bytes[peOff] = 'P'.code.toByte()
        bytes[peOff + 1] = 'E'.code.toByte()
        bb.putShort(peOff + 4, machine.toShort())
        bb.putShort(peOff + 6, 2) // 2 sections
        val optSize = if (pe32Plus) 0xf0 else 0xe0
        bb.putShort(peOff + 20, optSize.toShort())
        val optOff = peOff + 24
        if (pe32Plus) {
            bb.putShort(optOff, 0x020b)
            bb.putLong(optOff + 24, imageBase)
        } else {
            bb.putShort(optOff, 0x010b)
            bb.putInt(optOff + 28, imageBase.toInt())
        }
        val sec = optOff + optSize
        ".text".toByteArray().copyInto(bytes, sec)
        bb.putInt(sec + 8, 0x3000)
        bb.putInt(sec + 12, 0x1000)
        bb.putInt(sec + 16, 0x3000)
        bb.putInt(sec + 20, 0x1000)
        bb.putInt(sec + 36, 0x60000020)
        val sec2 = sec + 40
        ".rdata".toByteArray().copyInto(bytes, sec2)
        bb.putInt(sec2 + 8, 0x1000)
        bb.putInt(sec2 + 12, 0x4000)
        bb.putInt(sec2 + 16, 0x1000)
        bb.putInt(sec2 + 20, 0x4000)
        bb.putInt(sec2 + 36, 0x40000040)

        System.arraycopy(code, 0, bytes, 0x1200, code.size)
        System.arraycopy(rdata, 0, bytes, 0x4080, rdata.size)
        if (relocRvas.isNotEmpty()) {
            val relocRaw = 0x4100
            val entries = relocRvas.map { (3 shl 12) or (it and 0xfff) }.toMutableList()
            if (entries.size % 2 != 0) entries.add(0)
            val blockRva = relocRvas.first() and 0xfff.inv()
            val blockSize = 8 + entries.size * 2
            bb.putInt(relocRaw, blockRva)
            bb.putInt(relocRaw + 4, blockSize)
            entries.forEachIndexed { index, entry ->
                bb.putShort(relocRaw + 8 + index * 2, entry.toShort())
            }
            val dirOff = optOff + (if (pe32Plus) 112 else 96) + 5 * 8
            bb.putInt(dirOff, relocRaw)
            bb.putInt(dirOff + 4, blockSize)
        }
        file.writeBytes(bytes)
        return file
    }

    @Test
    fun patchWineGstreamerReplacesI386GetStreamNameStubIdempotently() {
        val code = ByteArray(0x200) { 0xcc.toByte() }
        val bb = ByteBuffer.wrap(code).order(ByteOrder.LITTLE_ENDIAN)
        val entry = 0
        // testb $1, debug; je return_stub; push ebp; mov ebp, esp
        code[entry] = 0xf6.toByte()
        code[entry + 1] = 0x05
        bb.putInt(entry + 2, 0x10041000)
        code[entry + 6] = 0x01
        code[entry + 7] = 0x74
        code[entry + 8] = 0x27 // je +0x27 -> entry+0x30
        code[entry + 9] = 0x55
        code[entry + 10] = 0x89.toByte()
        code[entry + 11] = 0xe5.toByte()
        // mov dword ptr [esp+8], stream_config_GetStreamName
        code[entry + 0x18] = 0xc7.toByte()
        code[entry + 0x19] = 0x44
        code[entry + 0x1a] = 0x24
        code[entry + 0x1b] = 0x08
        bb.putInt(entry + 0x1c, 0x10004080)
        // mov eax, E_NOTIMPL; ret 0xc
        code[entry + 0x30] = 0xb8.toByte()
        bb.putInt(entry + 0x31, 0x80004001.toInt())
        code[entry + 0x35] = 0xc2.toByte()
        code[entry + 0x36] = 0x0c
        code[entry + 0x37] = 0x00

        val dll = writeSyntheticPe(
            tempFolder.newFile("winegstreamer_i386.dll"),
            machine = 0x014c,
            imageBase = 0x10000000L,
            pe32Plus = false,
            code = code,
            rdata = "stream_config_GetStreamName\u0000".toByteArray(StandardCharsets.US_ASCII),
        )

        assertTrue(WineAudioCompatPatcher.patchWineGstreamerFile(dll))
        val patched = dll.readBytes()
        val got = patched.copyOfRange(0x1200, 0x1200 + 39)
        val expected = ByteBuffer.wrap(got).order(ByteOrder.LITTLE_ENDIAN)
        // 8b 44 24 0c 85 c0 74 17 ...
        assertEquals(0x0c24448b, expected.getInt(0))
        assertEquals(0x1774c085, expected.getInt(4))
        assertFalse("Second patch must be a no-op", WineAudioCompatPatcher.patchWineGstreamerFile(dll))
    }

    @Test
    fun patchWineGstreamerNeutralizesRelocationOverlappingI386Patch() {
        val code = ByteArray(0x200) { 0xcc.toByte() }
        val bb = ByteBuffer.wrap(code).order(ByteOrder.LITTLE_ENDIAN)
        val entry = 0
        code[entry] = 0xf6.toByte()
        code[entry + 1] = 0x05
        bb.putInt(entry + 2, 0x10041000)
        code[entry + 6] = 0x01
        code[entry + 7] = 0x74
        code[entry + 8] = 0x27
        code[entry + 9] = 0x55
        code[entry + 10] = 0x89.toByte()
        code[entry + 11] = 0xe5.toByte()
        code[entry + 0x18] = 0xc7.toByte()
        code[entry + 0x19] = 0x44
        code[entry + 0x1a] = 0x24
        code[entry + 0x1b] = 0x08
        bb.putInt(entry + 0x1c, 0x10004080)
        code[entry + 0x30] = 0xb8.toByte()
        bb.putInt(entry + 0x31, 0x80004001.toInt())
        code[entry + 0x35] = 0xc2.toByte()
        code[entry + 0x36] = 0x0c
        code[entry + 0x37] = 0x00

        val dll = writeSyntheticPe(
            tempFolder.newFile("winegstreamer_i386_reloc.dll"),
            machine = 0x014c,
            imageBase = 0x10000000L,
            pe32Plus = false,
            code = code,
            rdata = "stream_config_GetStreamName\u0000".toByteArray(StandardCharsets.US_ASCII),
            relocRvas = listOf(0x1202, 0x1231),
        )

        assertTrue(WineAudioCompatPatcher.patchWineGstreamerFile(dll))
        val patched = dll.readBytes()
        val out = ByteBuffer.wrap(patched).order(ByteOrder.LITTLE_ENDIAN)
        val relocRaw = 0x4100
        assertEquals(0x1000, out.getInt(relocRaw))
        assertEquals(0, out.getShort(relocRaw + 8).toInt())
        assertEquals(0x3231, out.getShort(relocRaw + 10).toInt() and 0xffff)
        assertFalse("Second patch must be a no-op", WineAudioCompatPatcher.patchWineGstreamerFile(dll))
    }

    @Test
    fun patchWineGstreamerRepairsRelocationForLegacyPatchedI386File() {
        val code = ByteArray(0x200) { 0xcc.toByte() }
        val bb = ByteBuffer.wrap(code).order(ByteOrder.LITTLE_ENDIAN)
        code[0] = 0xf6.toByte()
        code[1] = 0x05
        bb.putInt(2, 0x10041000)
        code[6] = 0x01
        code[7] = 0x74
        code[8] = 0x3b
        code[9] = 0x55
        code[10] = 0x89.toByte()
        code[11] = 0xe5.toByte()
        // String reference lives beyond the 39-byte patch area, like the real Wine stub.
        code[0x2c] = 0xc7.toByte()
        code[0x2d] = 0x44
        code[0x2e] = 0x24
        code[0x2f] = 0x08
        bb.putInt(0x30, 0x10004080)
        code[0x44] = 0xb8.toByte()
        bb.putInt(0x45, 0x80004001.toInt())
        code[0x49] = 0xc2.toByte()
        code[0x4a] = 0x0c
        code[0x4b] = 0x00

        val dll = writeSyntheticPe(
            tempFolder.newFile("winegstreamer_i386_legacy.dll"),
            machine = 0x014c,
            imageBase = 0x10000000L,
            pe32Plus = false,
            code = code,
            rdata = "stream_config_GetStreamName\u0000".toByteArray(StandardCharsets.US_ASCII),
            relocRvas = listOf(0x1202),
        )
        val legacyPatch = "8b44240c85c0741766c70001008b4c240885c9740566c701000031c0c20c00b803400080c20c00"
            .chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        val raw = dll.readBytes()
        System.arraycopy(legacyPatch, 0, raw, 0x1200, legacyPatch.size)
        dll.writeBytes(raw)

        assertTrue("Legacy patch needs relocation repair", WineAudioCompatPatcher.patchWineGstreamerFile(dll))
        val repaired = dll.readBytes()
        val out = ByteBuffer.wrap(repaired).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(0, out.getShort(0x4108).toInt())
        assertEquals(0x0c24448b, out.getInt(0x1200))
        assertFalse("Second patch must be a no-op", WineAudioCompatPatcher.patchWineGstreamerFile(dll))
    }

    private fun writeSyntheticWmReaderPe(file: File): File {
        val rawOff = 0x1000
        val rawSize = 0x2000
        val bytes = ByteArray(rawOff + rawSize) { 0xcc.toByte() }
        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        bytes[0] = 'M'.code.toByte()
        bytes[1] = 'Z'.code.toByte()
        val peOff = 0x80
        bb.putInt(0x3c, peOff)
        bytes[peOff] = 'P'.code.toByte()
        bytes[peOff + 1] = 'E'.code.toByte()
        bytes[peOff + 2] = 0
        bytes[peOff + 3] = 0
        bb.putShort(peOff + 4, 0x014c.toShort())
        bb.putShort(peOff + 6, 1)
        val optSize = 0xe0
        bb.putShort(peOff + 20, optSize.toShort())
        val optOff = peOff + 24
        bb.putShort(optOff, 0x010b)
        bb.putInt(optOff + 28, 0x10000000)
        val sec = optOff + optSize
        ".text".toByteArray().copyInto(bytes, sec)
        bb.putInt(sec + 8, 0x800)
        bb.putInt(sec + 12, 0x1000)
        bb.putInt(sec + 16, 0x2000)
        bb.putInt(sec + 20, 0x1000)
        bb.putInt(sec + 36, 0x60000020)

        val p = 0x1200
        val prefix = byteArrayOf(
            0x0f, 0xb7.toByte(), 0x4c, 0x24, 0x54,
            0x66, 0x41,
            0x0f, 0xb7.toByte(), 0xc1.toByte(),
            0x0f, 0x84.toByte(),
        )
        prefix.copyInto(bytes, p)
        val invalid = 0x1400
        bb.putInt(p + 12, invalid - (p + 16))
        byteArrayOf(0x66, 0x3b, 0x8b.toByte(), 0x88.toByte(), 0x00, 0x00, 0x00).copyInto(bytes, p + 16)
        bytes[p + 23] = 0x0f
        bytes[p + 24] = 0x87.toByte()
        bb.putInt(p + 25, invalid - (p + 29))
        byteArrayOf(0x69, 0xf8.toByte(), 0xc8.toByte(), 0x00, 0x00, 0x00).copyInto(bytes, p + 29)
        byteArrayOf(0x03, 0xbb.toByte(), 0x84.toByte(), 0x00, 0x00, 0x00).copyInto(bytes, p + 35)
        byteArrayOf(0x89.toByte(), 0xf8.toByte(), 0x05, 0x38, 0xff.toByte(), 0xff.toByte(), 0xff.toByte()).copyInto(bytes, p + 41)

        val epilogue = byteArrayOf(
            0x8b.toByte(), 0x7c, 0x24, 0x54, 0x47, 0x31, 0xf6.toByte(), 0xb0.toByte(), 0x01,
            0x8b.toByte(), 0x55, 0x20, 0x85.toByte(), 0xd2.toByte(),
        )
        epilogue.copyInto(bytes, 0x1600)
        file.writeBytes(bytes)
        return file
    }

    @Test
    fun patchWineGstreamerWmReaderUsesRequestedStreamAndReaderIndex() {
        val dll = writeSyntheticWmReaderPe(tempFolder.newFile("winegstreamer_wmreader.dll"))
        assertTrue(WineAudioCompatPatcher.patchWineGstreamerWmReaderFile(dll))
        val out = dll.readBytes()
        val outBb = ByteBuffer.wrap(out).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(0xe9.toByte(), out[0x1200])
        assertEquals(0xe9.toByte(), out[0x1600])
        val caveOff = 0x1200 + 5 + outBb.getInt(0x1201)
        assertEquals(0x1800, caveOff)
        assertEquals(0x8b, outBb.get(caveOff).toInt() and 0xff)
        assertEquals(0x7c, outBb.get(caveOff + 1).toInt() and 0xff)
        assertEquals(0x24, outBb.get(caveOff + 2).toInt() and 0xff)
        assertEquals(0x38, outBb.get(caveOff + 3).toInt() and 0xff)
        assertFalse("Second patch must be a no-op", WineAudioCompatPatcher.patchWineGstreamerWmReaderFile(dll))
    }

    private fun writeSyntheticWmReaderRuntimePe(file: File): File {
        val rawOff = 0x1000
        val rawSize = 0x4000
        val bytes = ByteArray(rawOff + rawSize) { 0xcc.toByte() }
        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        bytes[0] = 'M'.code.toByte()
        bytes[1] = 'Z'.code.toByte()
        val peOff = 0x80
        bb.putInt(0x3c, peOff)
        bytes[peOff] = 'P'.code.toByte()
        bytes[peOff + 1] = 'E'.code.toByte()
        bytes[peOff + 2] = 0
        bytes[peOff + 3] = 0
        bb.putShort(peOff + 4, 0x014c.toShort())
        bb.putShort(peOff + 6, 1)
        val optSize = 0xe0
        bb.putShort(peOff + 20, optSize.toShort())
        val optOff = peOff + 24
        bb.putShort(optOff, 0x010b)
        bb.putInt(optOff + 28, 0x10000000)
        val sec = optOff + optSize
        ".text".toByteArray().copyInto(bytes, sec)
        bb.putInt(sec + 8, 0x1800)
        bb.putInt(sec + 12, 0x1000)
        bb.putInt(sec + 16, rawSize)
        bb.putInt(sec + 20, rawOff)
        bb.putInt(sec + 36, 0x60000020)

        hexToBytes("897df06a006a01ff7174ff15882e0510").copyInto(bytes, 0x1300)
        hexToBytes("83bc378800000002759e837dec008d4437108d8d").copyInto(bytes, 0x1700)
        val callOff = 0x1b40
        bytes[callOff] = 0xe8.toByte()
        bb.putInt(callOff + 1, 0x1100 - (callOff + 5))
        bytes[callOff + 5] = 0x83.toByte()
        bytes[callOff + 6] = 0xc4.toByte()
        bytes[callOff + 7] = 0x10
        hexToBytes("8b44241c85c00f849b00000083ec14f20f1044243cf2").copyInto(bytes, 0x1c00)
        file.writeBytes(bytes)
        return file
    }

    private fun hexToBytes(hex: String): ByteArray {
        return ByteArray(hex.length / 2) { i ->
            hex.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
    }

    @Test
    fun patchWineGstreamerWmReaderAlignsFormatsAndGuardsShutdown() {
        val dll = writeSyntheticWmReaderRuntimePe(tempFolder.newFile("winegstreamer_wmreader_runtime.dll"))
        assertTrue(WineAudioCompatPatcher.patchWineGstreamerWmReaderRuntimeFile(dll))
        val out = dll.readBytes()
        val obb = ByteBuffer.wrap(out).order(ByteOrder.LITTLE_ENDIAN)

        // Format alignment hook at reinit_stream loop.
        val formatSite = 0x1700
        assertEquals(0xe9.toByte(), out[formatSite])
        val formatCave = formatSite + 5 + obb.getInt(formatSite + 1)
        assertTrue(formatCave >= 0x2800)
        assertEquals(0x8b, obb.get(formatCave).toInt() and 0xff)
        assertEquals(0x85, obb.get(formatCave + 1).toInt() and 0xff)
        assertEquals(0x68, obb.get(formatCave + 2).toInt() and 0xff)

        // reader_Close marks read_thread_shutdown before waking the read thread.
        val closeSite = 0x1300
        assertEquals(0xe9.toByte(), out[closeSite])
        val closeCave = closeSite + 5 + obb.getInt(closeSite + 1)
        assertEquals(0xc6, obb.get(closeCave).toInt() and 0xff)
        assertEquals(0x41, obb.get(closeCave + 1).toInt() and 0xff)
        assertEquals(0x78, obb.get(closeCave + 2).toInt() and 0xff)
        assertEquals(0x01, obb.get(closeCave + 3).toInt() and 0xff)
        assertEquals(0xe9.toByte(), out[closeCave + 9])
        assertEquals(closeSite + 5, closeCave + 14 + obb.getInt(closeCave + 10))

        // read_thread aborts the pending parser read request on shutdown.
        val threadSite = 0x1c00
        assertEquals(0xe9.toByte(), out[threadSite])
        val threadCave = threadSite + 5 + obb.getInt(threadSite + 1)
        assertEquals(0x80, obb.get(threadCave).toInt() and 0xff)
        assertEquals(0x7e, obb.get(threadCave + 1).toInt() and 0xff)
        assertEquals(0x3c, obb.get(threadCave + 2).toInt() and 0xff)
        var callIndex = -1
        for (i in 0 until 96) {
            if (obb.get(threadCave + i) == 0xe8.toByte()) {
                val target = threadCave + i + 5 + obb.getInt(threadCave + i + 1)
                if (target == 0x1100) {
                    callIndex = i
                    break
                }
            }
        }
        assertTrue("Expected wg_parser_push_data call in cave", callIndex >= 0)
        assertEquals(0x90, obb.get(threadSite + 5).toInt() and 0xff)
        var foundTailJmp = false
        for (i in 0 until 96) {
            if (obb.get(threadCave + i) == 0xe9.toByte()) {
                val target = threadCave + i + 5 + obb.getInt(threadCave + i + 1)
                if (target == threadSite - 0xb8) {
                    foundTailJmp = true
                    break
                }
            }
        }
        assertTrue("Expected jump back to read_thread shutdown cleanup", foundTailJmp)

        // .text VirtualSize extended to cover the cave and second run is idempotent.
        val sec = 0x80 + 24 + 0xe0
        assertTrue(obb.getInt(sec + 8) > 0x1800)
        assertFalse("Second patch must be a no-op", WineAudioCompatPatcher.patchWineGstreamerWmReaderRuntimeFile(dll))
    }

    @Test
    fun patchWineGstreamerReplacesArm64GetStreamNameStubIdempotently() {
        val code = ByteArray(0x200)
        val bb = ByteBuffer.wrap(code).order(ByteOrder.LITTLE_ENDIAN)
        // str x30, [sp, #-0x10]!
        bb.putInt(0, 0xf81f0ffe.toInt())
        val adrpPc = 0x1200 + 0x10
        val imm = (0x4000 - (adrpPc and 0xfff.inv())) shr 12
        val adrp = 0x90000000.toInt() or ((imm and 0x3) shl 29) or (((imm shr 2) and 0x7ffff) shl 5) or 2
        bb.putInt(0x10, adrp)
        // add x2, x2, #0x80
        bb.putInt(0x14, 0x91020042.toInt())
        // mov w0, #0x4001; movk w0, #0x8000, lsl #16; ldr x30, [sp], #0x10; ret
        bb.putInt(0x40, 0x52880020)
        bb.putInt(0x44, 0x72b00000)
        bb.putInt(0x48, 0xf84107fe.toInt())
        bb.putInt(0x4c, 0xd65f03c0.toInt())

        val dll = writeSyntheticPe(
            tempFolder.newFile("winegstreamer_arm64.dll"),
            machine = 0xaa64,
            imageBase = 0x180000000L,
            pe32Plus = true,
            code = code,
            rdata = "stream_config_GetStreamName\u0000".toByteArray(StandardCharsets.US_ASCII),
        )

        assertTrue(WineAudioCompatPatcher.patchWineGstreamerFile(dll))
        val patched = ByteBuffer.wrap(dll.readBytes()).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(0xb40000e2.toInt(), patched.getInt(0x1200))
        assertEquals(0x52800023, patched.getInt(0x1204))
        assertEquals(0x7900003f, patched.getInt(0x1210))
        assertFalse("Second patch must be a no-op", WineAudioCompatPatcher.patchWineGstreamerFile(dll))
    }

    @Test
    fun patchWineGstreamerDisablesOpenGlVideoConversionForI386() {
        val code = ByteArray(0x200) { 0xcc.toByte() }
        val initSig = hexToBytes("0fb6c3506a00e8")
        val reinitSig = hexToBytes("0fb645f05053e8")
        initSig.copyInto(code, 0x10)
        reinitSig.copyInto(code, 0x40)
        val dll = writeSyntheticPe(
            tempFolder.newFile("winegstreamer_i386_opengl.dll"),
            machine = 0x014c,
            imageBase = 0x10000000L,
            pe32Plus = false,
            code = code,
            rdata = ByteArray(0),
        )

        assertTrue(WineAudioCompatPatcher.patchWineGstreamerDisableOpenGlFile(dll))
        val patched = dll.readBytes()
        assertEquals(0x31, patched[0x1200 + 0x10].toInt() and 0xff)
        assertEquals(0xc0, patched[0x1200 + 0x11].toInt() and 0xff)
        assertEquals(0x90, patched[0x1200 + 0x12].toInt() and 0xff)
        assertEquals(0x50, patched[0x1200 + 0x13].toInt() and 0xff)
        assertEquals(0x6a, patched[0x1200 + 0x14].toInt() and 0xff)
        assertEquals(0x00, patched[0x1200 + 0x15].toInt() and 0xff)
        assertEquals(0xe8, patched[0x1200 + 0x16].toInt() and 0xff)
        assertEquals(0x31, patched[0x1200 + 0x40].toInt() and 0xff)
        assertEquals(0xc0, patched[0x1200 + 0x41].toInt() and 0xff)
        assertEquals(0x90, patched[0x1200 + 0x42].toInt() and 0xff)
        assertEquals(0x90, patched[0x1200 + 0x43].toInt() and 0xff)
        assertEquals(0x50, patched[0x1200 + 0x44].toInt() and 0xff)
        assertEquals(0x53, patched[0x1200 + 0x45].toInt() and 0xff)
        assertFalse("Second patch must be a no-op", WineAudioCompatPatcher.patchWineGstreamerDisableOpenGlFile(dll))

        val arm64Dll = writeSyntheticPe(
            tempFolder.newFile("winegstreamer_arm64_opengl.dll"),
            machine = 0xaa64,
            imageBase = 0x180000000L,
            pe32Plus = true,
            code = code,
            rdata = ByteArray(0),
        )
        assertFalse("ARM64 winegstreamer does not use the 32-bit OpenGL workaround",
            WineAudioCompatPatcher.patchWineGstreamerDisableOpenGlFile(arm64Dll))
    }

    @Test
    fun patchWineGstreamerSkipsNativeDllWithoutWineString() {
        val dll = writeSyntheticPe(
            tempFolder.newFile("native_winegstreamer.dll"),
            machine = 0x014c,
            imageBase = 0x10000000L,
            pe32Plus = false,
            code = ByteArray(0x200),
            rdata = "native\u0000".toByteArray(StandardCharsets.US_ASCII),
        )
        assertFalse(WineAudioCompatPatcher.patchWineGstreamerFile(dll))
    }
}
