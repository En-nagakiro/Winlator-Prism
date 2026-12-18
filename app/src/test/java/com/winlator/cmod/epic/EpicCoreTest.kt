package com.winlator.cmod.epic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.util.zip.Deflater

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class EpicCoreTest {
    private fun le32(value: Int) = byteArrayOf(
        (value and 0xFF).toByte(), ((value shr 8) and 0xFF).toByte(),
        ((value shr 16) and 0xFF).toByte(), ((value shr 24) and 0xFF).toByte()
    )

    private fun le64(value: Long) = ByteArray(8) { index -> ((value shr (index * 8)) and 0xFF).toByte() }

    private fun fstring(value: String): ByteArray {
        if (value.isEmpty()) return le32(0)
        val bytes = value.toByteArray(Charsets.US_ASCII)
        return le32(bytes.size + 1) + bytes + byteArrayOf(0)
    }

    private fun ByteArrayOutputStream.u32(value: Int) = write(le32(value))
    private fun ByteArrayOutputStream.u64(value: Long) = write(le64(value))

    @Test
    fun parsesBinaryManifestAndBuildsChunkPath() {
        val guid = le32(1) + le32(2) + le32(3) + le32(4)
        val chunkSha = ByteArray(20) { (it + 1).toByte() }
        val meta = ByteArrayOutputStream().apply {
            u32(0) // metaSize placeholder
            write(1) // dataVersion
            u32(18) // featureLevel
            write(0) // isFileData
            u32(0) // appId
            write(fstring("TestGame"))
            write(fstring("1.0"))
            write(fstring("Game.exe"))
            write(fstring(""))
            u32(0) // prereq count
            write(fstring(""))
            write(fstring(""))
            write(fstring(""))
            write(fstring("build"))
        }.toByteArray().also { bytes ->
            val size = le32(bytes.size)
            System.arraycopy(size, 0, bytes, 0, 4)
        }
        val cdl = ByteArrayOutputStream().apply {
            u32(0) // size placeholder
            write(1) // version
            u32(1) // count
            write(guid)
            u64(0x1122334455667788L)
            write(chunkSha)
            write(5) // group
            u32(4) // window size
            u64(10) // compressed file size
        }.toByteArray().also { bytes ->
            val size = le32(bytes.size)
            System.arraycopy(size, 0, bytes, 0, 4)
        }
        val fml = ByteArrayOutputStream().apply {
            u32(0) // size placeholder
            write(0) // version
            u32(1) // count
            write(fstring("Game.exe"))
            write(fstring(""))
            write(ByteArray(20) { 7 })
            write(4) // executable flag
            u32(0) // install tags
            u32(1) // chunk parts
            u32(28) // part size
            write(guid)
            u32(0) // offset
            u32(4) // length
        }.toByteArray().also { bytes ->
            val size = le32(bytes.size)
            System.arraycopy(size, 0, bytes, 0, 4)
        }
        val body = meta + cdl + fml
        val header = ByteArrayOutputStream().apply {
            u32(0x44BEC00C)
            u32(41)
            u32(body.size)
            u32(body.size)
            write(ByteArray(20))
            write(0) // storedAs
            u32(18)
        }.toByteArray()
        val manifest = EpicManifestParser.parse(header + body)
        assertEquals("TestGame", manifest.meta.appName)
        assertEquals("Game.exe", manifest.meta.launchExe)
        assertEquals("1.0", manifest.meta.buildVersion)
        assertEquals(1, manifest.chunks.size)
        assertEquals(1, manifest.files.size)
        assertEquals("Game.exe", manifest.files[0].filename)
        assertEquals(4L, manifest.files[0].fileSize)
        assertEquals(EpicManifestParser.guidNum(guid), manifest.chunks[0].guidNum)
        assertEquals("ChunksV4/05/1122334455667788_00000001000000020000000300000004.chunk", manifest.chunks[0].path)
        assertNotNull(manifest.chunk(manifest.chunks[0].guidNum))
    }

    @Test
    fun parsesCompressedChunkAndVerifiesHash() {
        val data = "hello epic chunk".toByteArray()
        val sha = MessageDigest.getInstance("SHA-1").digest(data)
        val deflater = Deflater()
        deflater.setInput(data)
        deflater.finish()
        val compressed = ByteArray(64)
        val compressedSize = deflater.deflate(compressed)
        deflater.end()
        val headerSize = 66
        val chunk = ByteArrayOutputStream().apply {
            u32(0xB1FE3AA2.toInt())
            u32(3)
            u32(headerSize)
            u32(compressedSize)
            write(ByteArray(16) { 1 })
            u64(42)
            write(1) // compressed
            write(sha)
            write(3) // both hashes
            u32(data.size)
            write(compressed, 0, compressedSize)
        }.toByteArray()
        val parsed = EpicManifestParser.parseChunk(chunk, sha)
        assertTrue(parsed.contentEquals(data))
    }

    @Test
    fun extractsAuthorizationCodeFromJsonUrlAndRawValue() {
        val json = """{"redirectUrl":"https://example.test","authorizationCode":"abc1234567890abcdef"}"""
        assertEquals("abc1234567890abcdef", EpicApi.parseAuthorizationCode(json))
        assertEquals(
            "abc1234567890abcdef",
            EpicApi.parseAuthorizationCode("https://www.epicgames.com/id/api/redirect?authorizationCode=abc1234567890abcdef")
        )
        assertEquals("abcdef1234567890", EpicApi.parseAuthorizationCode("abcdef1234567890"))
    }
}
