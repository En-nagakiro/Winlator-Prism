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

@RunWith(RobolectricTestRunner::class)
@Config(shadows = [PrismAudioCompatFixesTest.GpuShadow::class])
class PrismAudioCompatFixesTest {
    @Implements(value = GPUInformation::class, isInAndroidSdk = false)
    class GpuShadow {
        companion object {
            @JvmStatic @Implementation fun __staticInitializer__() {}
            @JvmStatic @Implementation fun getRenderer(driver: String?, context: Context?): String = "Test GPU"
        }
    }
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun patchMsacm32FileReplacesLargestSizeWithFormatTagIdempotently() {
        val fakePe = ByteArray(8192)
        fakePe[0] = 'M'.code.toByte()
        fakePe[1] = 'Z'.code.toByte()
        val sig = byteArrayOf(
            0x0f, 0xb7.toByte(), 0x07,
            0x89.toByte(), 0x45, 0x84.toByte(),
            0x8d.toByte(), 0x85.toByte(), 0x7c, 0xff.toByte(), 0xff.toByte(), 0xff.toByte(),
            0x6a, 0x02,
            0x50,
            0x56,
            0xe8.toByte(),
        )
        val offset = 0x104c
        System.arraycopy(sig, 0, fakePe, offset, sig.size)

        val dll = tempFolder.newFile("msacm32.dll")
        dll.writeBytes(fakePe)

        assertTrue("First patch must modify matching Wine msacm32.dll", WineAudioCompatPatcher.patchMsacm32File(dll))
        val patched = dll.readBytes()
        assertEquals(0x01.toByte(), patched[offset + 13])

        assertFalse("Second patch must be a no-op", WineAudioCompatPatcher.patchMsacm32File(dll))
    }

    @Test
    fun patchMsacm32FileInstallsFormatTagCacheFilterCaveEvenAfterPatchA() {
        val fakePe = ByteArray(0x4000) { 0xcc.toByte() }
        val bb = java.nio.ByteBuffer.wrap(fakePe).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        fakePe[0] = 'M'.code.toByte()
        fakePe[1] = 'Z'.code.toByte()
        bb.putInt(0x3c, 0x80)
        fakePe[0x80] = 'P'.code.toByte()
        fakePe[0x81] = 'E'.code.toByte()
        fakePe[0x82] = 0
        fakePe[0x83] = 0
        bb.putShort(0x80 + 6, 1) // 1 section
        bb.putShort(0x80 + 20, 0xe0) // optional header size
        val sec = 0x80 + 24 + 0xe0
        ".text".toByteArray().copyInto(fakePe, sec)
        bb.putInt(sec + 8, 0x2000) // VirtualSize
        bb.putInt(sec + 12, 0x1000) // VirtualAddress
        bb.putInt(sec + 16, 0x3000) // SizeOfRawData
        bb.putInt(sec + 20, 0x1000) // PointerToRawData
        bb.putInt(sec + 36, 0x60000020) // CODE | EXECUTE | READ

        val loopSig = byteArrayOf(
            0xb8.toByte(), 0x00, 0x02, 0x00, 0x00,
            0x8b.toByte(), 0x76, 0x18,
            0x85.toByte(), 0xf6.toByte(),
            0x0f, 0x84.toByte(), 0x79, 0xfe.toByte(), 0xff.toByte(), 0xff.toByte(),
            0x83.toByte(), 0x7e, 0x28, 0x00,
            0x78, 0xef.toByte(),
            0x6a, 0x00,
            0x56,
            0x57,
            0xe8.toByte(),
        )
        val findSig = byteArrayOf(
            0x66, 0x90.toByte(),
            0x55,
            0x89.toByte(), 0xe5.toByte(),
            0x57,
            0x56,
            0x8b.toByte(), 0x55, 0x08,
            0x8b.toByte(), 0x42, 0x24,
            0x85.toByte(), 0xc0.toByte(),
            0x74, 0x19,
        )
        val loopOff = 0x1500
        val findOff = 0x2200
        System.arraycopy(loopSig, 0, fakePe, loopOff, loopSig.size)
        System.arraycopy(findSig, 0, fakePe, findOff, findSig.size)

        val dll = tempFolder.newFile("msacm32_patch_b.dll")
        dll.writeBytes(fakePe)

        assertTrue("Patch B must install cave trampoline", WineAudioCompatPatcher.patchMsacm32File(dll))
        val patched = dll.readBytes()
        assertEquals(0xe9.toByte(), patched[loopOff + 16])
        assertEquals(0x90.toByte(), patched[loopOff + 21])
        // Cave should start at aligned padStart (0x1000 + 0x2000 = 0x3000) with `cmpl $0, 0x28(%esi)`
        assertEquals(0x83.toByte(), patched[0x3000])
        assertEquals(0x7e.toByte(), patched[0x3001])
        assertFalse("Second run must be idempotent", WineAudioCompatPatcher.patchMsacm32File(dll))
    }

    @Test
    fun patchMsacm32FileSkipsNonPeOrNonMatchingBinary() {
        val nonPe = tempFolder.newFile("not_pe.bin")
        nonPe.writeBytes(ByteArray(8192) { 0x41 })
        assertFalse(WineAudioCompatPatcher.patchMsacm32File(nonPe))

        val otherPe = tempFolder.newFile("other.dll")
        val bytes = ByteArray(8192)
        bytes[0] = 'M'.code.toByte()
        bytes[1] = 'Z'.code.toByte()
        otherPe.writeBytes(bytes)
        assertFalse(WineAudioCompatPatcher.patchMsacm32File(otherPe))
    }

    @Test
    fun isWinedmoCompatibleRejectsMismatchedFfmpegSoname() {
        val wineDir = tempFolder.newFolder("proton-11")
        val unixDir = File(wineDir, "lib/wine/aarch64-unix").apply { mkdirs() }
        val winedmo = File(unixDir, "winedmo.so")
        winedmo.writeText("\u007fELF\u0000libavcodec.so.62\u0000libavformat.so.62\u0000libavutil.so.60\u0000")

        val libDir = tempFolder.newFolder("usr_lib")
        File(libDir, "libavcodec.so.61").writeText("old")
        File(libDir, "libavformat.so.61").writeText("old")
        File(libDir, "libavutil.so.59").writeText("old")

        assertFalse(
            "winedmo.so linked against FFmpeg 8 (.62) must be rejected when imagefs only has FFmpeg 7 (.61)",
            WineAudioCompatPatcher.isWinedmoCompatible(wineDir.absolutePath, libDir),
        )

        File(libDir, "libavcodec.so.62").writeText("new")
        File(libDir, "libavformat.so.62").writeText("new")
        File(libDir, "libavutil.so.60").writeText("new")

        assertTrue(
            "winedmo.so should be accepted once matching SONAMEs exist",
            WineAudioCompatPatcher.isWinedmoCompatible(wineDir.absolutePath, libDir),
        )
    }

    @Test
    fun configureGstreamerEnvSetsPluginPathsScannerAndRegistry() {
        val rootDir = tempFolder.newFolder("imagefs")
        val scanner = File(rootDir, "usr/libexec/gstreamer-1.0/gst-plugin-scanner")
        scanner.parentFile!!.mkdirs()
        scanner.writeBytes(byteArrayOf(1, 2, 3))

        val env = EnvVars()
        WineAudioCompatPatcher.configureGstreamerEnv(env, rootDir)

        val expectedPlugins = File(rootDir, "usr/lib/gstreamer-1.0").path
        assertEquals(expectedPlugins, env.get("GST_PLUGIN_PATH"))
        assertEquals(expectedPlugins, env.get("GST_PLUGIN_SYSTEM_PATH"))
        assertEquals(scanner.path, env.get("GST_PLUGIN_SCANNER"))
        assertTrue(env.get("GST_REGISTRY").endsWith("registry-prism1.bin"))
    }

    @Test
    fun strategyRetroPresetUses1024x768AndFfmpegSoftwareDecoding() {
        val containerDir = tempFolder.newFolder("container-1")
        val container = Container(1).apply { setRootDir(containerDir) }
        val desktopFile = tempFolder.newFile("SAN10PK.desktop")
        desktopFile.writeText(
            """
            [Desktop Entry]
            Name=SAN10PK
            Exec=wine "D:\\SAN10PK.exe"
            Type=Application
            """.trimIndent(),
        )
        val shortcut = Shortcut(container, desktopFile)

        PrismGameCompatEngine.applyScenePresetToShortcut(
            shortcut,
            PrismGameCompatEngine.SceneProfile.STRATEGY_RETRO,
        )

        assertEquals("1024x768", shortcut.getExtra("screenSize"))
        assertEquals("ffmpeg", shortcut.getExtra("builtinDecoder"))
        assertEquals("1", shortcut.getExtra("softwareDecoding"))
        assertTrue(
            "STRATEGY_RETRO must keep builtin DirectShow (directshow=0) so FFmpeg decodes legacy media",
            shortcut.getExtra("wincomponents").contains("directshow=0"),
        )
    }

    @Test
    fun patchQuartzFilePatchesI386SetFocusWindowIdempotently() {
        val pe = ByteArray(0x4000) { 0xcc.toByte() }
        val bb = java.nio.ByteBuffer.wrap(pe).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        pe[0] = 'M'.code.toByte()
        pe[1] = 'Z'.code.toByte()
        bb.putInt(0x3c, 0x80)
        pe[0x80] = 'P'.code.toByte()
        pe[0x81] = 'E'.code.toByte()
        pe[0x82] = 0
        pe[0x83] = 0
        bb.putShort(0x80 + 4, 0x014c) // i386
        bb.putShort(0x80 + 6, 2) // 2 sections (.text, .rdata)
        bb.putShort(0x80 + 20, 0xe0) // PE32 optional header size
        bb.putShort(0x80 + 24, 0x010b) // PE32 magic
        bb.putInt(0x80 + 24 + 28, 0x10000000) // ImageBase

        val sec0 = 0x80 + 24 + 0xe0
        ".text".toByteArray().copyInto(pe, sec0)
        bb.putInt(sec0 + 8, 0x1000)
        bb.putInt(sec0 + 12, 0x1000)
        bb.putInt(sec0 + 16, 0x1000)
        bb.putInt(sec0 + 20, 0x1000)
        bb.putInt(sec0 + 36, 0x60000020)

        val sec1 = sec0 + 40
        ".rdata".toByteArray().copyInto(pe, sec1)
        bb.putInt(sec1 + 8, 0x1000)
        bb.putInt(sec1 + 12, 0x2000)
        bb.putInt(sec1 + 16, 0x1000)
        bb.putInt(sec1 + 20, 0x2000)
        bb.putInt(sec1 + 36, 0x40000040)

        val strOff = 0x2080
        "direct_sound_SetFocusWindow\u0000".toByteArray().copyInto(pe, strOff)
        val strVa = 0x10002080

        val codeOff = 0x1200
        // mov dword ptr [esp+8], strVa; nop*8; mov eax, 0x80004001; ret 0xc
        pe[codeOff] = 0xc7.toByte()
        pe[codeOff + 1] = 0x44
        pe[codeOff + 2] = 0x24
        pe[codeOff + 3] = 0x08
        bb.putInt(codeOff + 4, strVa)
        for (i in 8 until 16) pe[codeOff + i] = 0x90.toByte()
        val movOff = codeOff + 16
        pe[movOff] = 0xb8.toByte()
        bb.putInt(movOff + 1, 0x80004001.toInt())
        pe[movOff + 5] = 0xc2.toByte()
        pe[movOff + 6] = 0x0c
        pe[movOff + 7] = 0x00

        val dll = tempFolder.newFile("quartz_i386.dll")
        dll.writeBytes(pe)

        assertTrue(WineAudioCompatPatcher.patchQuartzFile(dll))
        val patched = java.nio.ByteBuffer.wrap(dll.readBytes()).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        assertEquals(0, patched.getInt(movOff + 1))
        assertFalse("Second run must be idempotent", WineAudioCompatPatcher.patchQuartzFile(dll))
    }

    @Test
    fun patchQuartzFilePatchesAmd64SetFocusWindowIdempotently() {
        val pe = ByteArray(0x4000) { 0xcc.toByte() }
        val bb = java.nio.ByteBuffer.wrap(pe).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        pe[0] = 'M'.code.toByte()
        pe[1] = 'Z'.code.toByte()
        bb.putInt(0x3c, 0x80)
        pe[0x80] = 'P'.code.toByte()
        pe[0x81] = 'E'.code.toByte()
        pe[0x82] = 0
        pe[0x83] = 0
        bb.putShort(0x80 + 4, 0x8664.toShort()) // amd64
        bb.putShort(0x80 + 6, 2)
        bb.putShort(0x80 + 20, 0xf0) // PE32+ optional header size
        bb.putShort(0x80 + 24, 0x020b) // PE32+ magic
        bb.putLong(0x80 + 24 + 24, 0x180000000L)

        val sec0 = 0x80 + 24 + 0xf0
        ".text".toByteArray().copyInto(pe, sec0)
        bb.putInt(sec0 + 8, 0x1000)
        bb.putInt(sec0 + 12, 0x1000)
        bb.putInt(sec0 + 16, 0x1000)
        bb.putInt(sec0 + 20, 0x1000)
        bb.putInt(sec0 + 36, 0x60000020)

        val sec1 = sec0 + 40
        ".rdata".toByteArray().copyInto(pe, sec1)
        bb.putInt(sec1 + 8, 0x1000)
        bb.putInt(sec1 + 12, 0x2000)
        bb.putInt(sec1 + 16, 0x1000)
        bb.putInt(sec1 + 20, 0x2000)
        bb.putInt(sec1 + 36, 0x40000040)

        val strRva = 0x2140
        "direct_sound_SetFocusWindow\u0000".toByteArray().copyInto(pe, strRva)

        val leaOff = 0x1300
        // lea r8, [rip + disp32] -> 4c 8d 05 disp32; nop*13; mov eax, 0x80004001; add rsp, 0x28; ret
        pe[leaOff] = 0x4c
        pe[leaOff + 1] = 0x8d.toByte()
        pe[leaOff + 2] = 0x05
        bb.putInt(leaOff + 3, strRva - (leaOff + 7))
        for (i in 7 until 20) pe[leaOff + i] = 0x90.toByte()
        val movOff = leaOff + 20
        pe[movOff] = 0xb8.toByte()
        bb.putInt(movOff + 1, 0x80004001.toInt())
        pe[movOff + 5] = 0x48
        pe[movOff + 6] = 0x83.toByte()
        pe[movOff + 7] = 0xc4.toByte()
        pe[movOff + 8] = 0x28
        pe[movOff + 9] = 0xc3.toByte()

        val dll = tempFolder.newFile("quartz_x64.dll")
        dll.writeBytes(pe)

        assertTrue(WineAudioCompatPatcher.patchQuartzFile(dll))
        val patched = java.nio.ByteBuffer.wrap(dll.readBytes()).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        assertEquals(0, patched.getInt(movOff + 1))
        assertFalse(WineAudioCompatPatcher.patchQuartzFile(dll))
    }

    @Test
    fun patchQuartzFilePatchesDualArm64EcEntriesIdempotently() {
        val pe = ByteArray(0x6000)
        val bb = java.nio.ByteBuffer.wrap(pe).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        pe[0] = 'M'.code.toByte()
        pe[1] = 'Z'.code.toByte()
        bb.putInt(0x3c, 0x80)
        pe[0x80] = 'P'.code.toByte()
        pe[0x81] = 'E'.code.toByte()
        pe[0x82] = 0
        pe[0x83] = 0
        bb.putShort(0x80 + 4, 0xaa64.toShort()) // arm64 / arm64ec
        bb.putShort(0x80 + 6, 2)
        bb.putShort(0x80 + 20, 0xf0)
        bb.putShort(0x80 + 24, 0x020b)
        bb.putLong(0x80 + 24 + 24, 0x180000000L)

        val sec0 = 0x80 + 24 + 0xf0
        ".text".toByteArray().copyInto(pe, sec0)
        bb.putInt(sec0 + 8, 0x2000)
        bb.putInt(sec0 + 12, 0x1000)
        bb.putInt(sec0 + 16, 0x2000)
        bb.putInt(sec0 + 20, 0x1000)
        bb.putInt(sec0 + 36, 0x60000020)

        val sec1 = sec0 + 40
        ".rdata".toByteArray().copyInto(pe, sec1)
        bb.putInt(sec1 + 8, 0x2000)
        bb.putInt(sec1 + 12, 0x3000)
        bb.putInt(sec1 + 16, 0x2000)
        bb.putInt(sec1 + 20, 0x3000)
        bb.putInt(sec1 + 36, 0x40000040)

        val str1Rva = 0x3618
        val str2Rva = 0x4818
        "direct_sound_SetFocusWindow\u0000".toByteArray().copyInto(pe, str1Rva)
        "direct_sound_SetFocusWindow\u0000".toByteArray().copyInto(pe, str2Rva)

        fun encodeAdrp(rd: Int, pcRva: Int, targetPage: Int): Int {
            val imm = (targetPage - (pcRva and 0xfff.inv())) shr 12
            val immlo = imm and 0x3
            val immhi = (imm ushr 2) and 0x7ffff
            return (0x90000000.toInt()) or (immlo shl 29) or (immhi shl 5) or (rd and 0x1f)
        }
        fun encodeAddImm(rd: Int, rn: Int, imm12: Int): Int =
            (0x91000000.toInt()) or ((imm12 and 0xfff) shl 10) or ((rn and 0x1f) shl 5) or (rd and 0x1f)

        // Entry 1 (native ARM64): ADRP x2, 0x3000; ADD x2, x2, #0x618; ... mov w0, #0x4001; movk w0, #0x8000, lsl #16; ldr; ret
        val fn1 = 0x1100
        bb.putInt(fn1, encodeAdrp(2, fn1, 0x3000))
        bb.putInt(fn1 + 4, encodeAddImm(2, 2, 0x618))
        bb.putInt(fn1 + 16, 0x52880020)
        bb.putInt(fn1 + 20, 0x72b00000)
        bb.putInt(fn1 + 24, 0xf84107fe.toInt())
        bb.putInt(fn1 + 28, 0xd65f03c0.toInt())

        // Entry 2 (ARM64EC #direct_sound_SetFocusWindow): ADRP x2, 0x4000; ADD x2, x2, #0x818; ... mov/movk; ldr; add sp; ret
        val fn2 = 0x2200
        bb.putInt(fn2, encodeAdrp(2, fn2, 0x4000))
        bb.putInt(fn2 + 4, encodeAddImm(2, 2, 0x818))
        bb.putInt(fn2 + 24, 0x52880020)
        bb.putInt(fn2 + 28, 0x72b00000)
        bb.putInt(fn2 + 32, 0xf94013fe.toInt())
        bb.putInt(fn2 + 36, 0x9100c3ff.toInt())
        bb.putInt(fn2 + 40, 0xd65f03c0.toInt())

        val dll = tempFolder.newFile("quartz_arm64ec.dll")
        dll.writeBytes(pe)

        assertTrue(WineAudioCompatPatcher.patchQuartzFile(dll))
        val patched = java.nio.ByteBuffer.wrap(dll.readBytes()).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        assertEquals(0x2a1f03e0, patched.getInt(fn1 + 16))
        assertEquals(0xd503201f.toInt(), patched.getInt(fn1 + 20))
        assertEquals(0x2a1f03e0, patched.getInt(fn2 + 24))
        assertEquals(0xd503201f.toInt(), patched.getInt(fn2 + 28))
        assertFalse(WineAudioCompatPatcher.patchQuartzFile(dll))
    }

    @Test
    fun patchQuartzFileSkipsNativeWindowsDllWithoutWineString() {
        val pe = ByteArray(0x4000)
        val bb = java.nio.ByteBuffer.wrap(pe).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        pe[0] = 'M'.code.toByte()
        pe[1] = 'Z'.code.toByte()
        bb.putInt(0x3c, 0x80)
        pe[0x80] = 'P'.code.toByte()
        pe[0x81] = 'E'.code.toByte()
        bb.putShort(0x80 + 4, 0x014c)
        bb.putShort(0x80 + 6, 1)
        bb.putShort(0x80 + 20, 0xe0)
        bb.putShort(0x80 + 24, 0x010b)
        bb.putInt(0x80 + 24 + 28, 0x10000000)
        val dll = tempFolder.newFile("native_quartz.dll")
        dll.writeBytes(pe)

        assertFalse(WineAudioCompatPatcher.patchQuartzFile(dll))
    }
}
