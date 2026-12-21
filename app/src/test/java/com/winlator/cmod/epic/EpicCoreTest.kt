package com.winlator.cmod.epic

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.nio.file.Files
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.Deflater
import kotlin.concurrent.thread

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
            u32(1) // install tags
            write(fstring("Windows"))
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
        assertEquals(listOf("Windows"), manifest.files[0].tags)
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

    @Test
    fun detectsOwnershipTokenRequirementFromCatalogAndMergesLaunchArgs() {
        val required = JSONObject()
            .put("customAttributes", JSONObject().put("OwnershipToken", JSONObject().put("type", "STRING").put("value", "true")))
        val optional = JSONObject()
            .put("customAttributes", JSONObject().put("OwnershipToken", JSONObject().put("value", "false")))
            .put("requiresOwnershipToken", false)
        assertTrue(EpicApi.catalogRequiresOwnershipToken(required))
        assertFalse(EpicApi.catalogRequiresOwnershipToken(optional))
        assertTrue(EpicApi.catalogRequiresOwnershipToken(JSONObject().put("requiresOwnershipToken", true)))

        val merged = EpicLaunch.mergeArguments(
            "-force-gfx-direct -AUTH_PASSWORD=old -epicapp=old -epicovt=C:\\old.ovt -custom=1",
            listOf("-AUTH_LOGIN=unused", "-AUTH_PASSWORD=new", "-epicusername=John Doe")
        )
        assertTrue(merged.contains("-force-gfx-direct"))
        assertTrue(merged.contains("-custom=1"))
        assertTrue(merged.contains("-AUTH_PASSWORD=new"))
        assertTrue(merged.contains("-epicusername=\"John Doe\""))
        assertFalse(merged.contains("old"))
        assertFalse(merged.contains("-epicapp=old"))
        assertFalse(merged.contains("-epicovt="))
    }

    @Test
    fun filtersManifestFilesByTagsAndPrefixes() {
        val meta = EpicManifestMeta("App", "1", "Game.exe", "", 1, 18)
        fun file(name: String, tags: List<String> = emptyList()) = EpicFileManifest(
            filename = name,
            symlinkTarget = "",
            shaHash = ByteArray(20),
            flags = 0,
            parts = emptyList(),
            fileSize = 10,
            tags = tags
        )
        val manifest = EpicManifest(
            meta,
            emptyList(),
            listOf(
                file("Game.exe"),
                file("DLC/lang_en.pak", listOf("English", "Windows")),
                file("DLC/lang_fr.pak", listOf("French", "Windows")),
                file("Optional/content.bin")
            ),
            18
        )
        assertEquals(4, EpicInstallFilter.filter(manifest, EpicInstallOptions()).size)
        assertEquals(
            listOf("Game.exe", "DLC/lang_en.pak", "Optional/content.bin"),
            EpicInstallFilter.filter(manifest, EpicInstallOptions(installTags = setOf("english"))).map { it.filename }
        )
        assertEquals(
            listOf("Game.exe", "DLC/lang_en.pak", "DLC/lang_fr.pak"),
            EpicInstallFilter.filter(manifest, EpicInstallOptions(excludePrefixes = listOf("Optional/"))).map { it.filename }
        )
        assertEquals(
            listOf("DLC/lang_en.pak", "DLC/lang_fr.pak"),
            EpicInstallFilter.filter(manifest, EpicInstallOptions(includePrefixes = listOf("DLC"))).map { it.filename }
        )
    }

    @Test
    fun chunkCachePersistsStreamsAndRejectsCorruption() {
        val dir = Files.createTempDirectory("epic-cache-test").toFile()
        try {
            val data = "hello epic cache".toByteArray()
            val sha = MessageDigest.getInstance("SHA-1").digest(data)
            val guid = ByteArray(16) { (it + 1).toByte() }
            val info = EpicChunkInfo(
                guidBytes = guid,
                guidNum = EpicManifestParser.guidNum(guid),
                hash = 42,
                shaHash = sha,
                groupNum = 0,
                windowSize = 0,
                fileSize = data.size.toLong(),
                path = "ChunksV4/test.chunk"
            )
            val cache = EpicChunkCache(dir)
            cache.store(info, data)
            assertTrue(cache.has(info))
            val output = ByteArrayOutputStream()
            assertTrue(cache.copyPart(info, 0, data.size, output))
            assertTrue(output.toByteArray().contentEquals(data))
            val slice = ByteArrayOutputStream()
            assertTrue(cache.copyPart(info, 2, 4, slice))
            assertEquals("llo ", slice.toString(Charsets.UTF_8.name()))

            cache.fileFor(info).writeBytes(byteArrayOf(1, 2, 3))
            assertFalse(cache.copyPart(info, 0, data.size, ByteArrayOutputStream()))
            assertFalse(cache.has(info))

            val guid2 = ByteArray(16) { 9 }
            val info2 = info.copy(guidBytes = guid2, guidNum = EpicManifestParser.guidNum(guid2))
            cache.store(info, data)
            cache.store(info2, data)
            cache.prune(setOf(EpicChunkCache.chunkKey(info)))
            assertTrue(cache.has(info))
            assertFalse(cache.has(info2))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun installJournalRoundTripsAndFindsRecoverableJob() {
        val root = Files.createTempDirectory("epic-journal-test").toFile()
        try {
            val one = File(root, "one").apply { mkdirs() }
            val two = File(root, "two").apply { mkdirs() }
            EpicInstallJournal.write(
                one,
                EpicInstallJournal(
                    appName = "One", title = "One", manifestHash = "abc",
                    phase = "downloading", totalBytes = 100, doneBytes = 25, totalFiles = 4, completedFiles = 1
                )
            )
            Thread.sleep(5)
            EpicInstallJournal.write(
                two,
                EpicInstallJournal(
                    appName = "Two", title = "Two", manifestHash = "def",
                    phase = "failed", totalBytes = 200, doneBytes = 50, totalFiles = 6, completedFiles = 2,
                    error = "network"
                )
            )
            val loaded = EpicInstallJournal.load(one)
            assertNotNull(loaded)
            assertEquals("downloading", loaded!!.phase)
            assertEquals(25L, loaded.doneBytes)
            val recovered = EpicInstallJournal.findRecoverable(root)
            assertNotNull(recovered)
            assertEquals("Two", recovered!!.second.appName)
            assertEquals("network", recovered.second.error)
            EpicInstallJournal.delete(one)
            assertNull(EpicInstallJournal.load(one))
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun downloaderRetriesHttp403AndReusesPersistentChunkCache() {
        val data = "downloaded chunk payload".toByteArray()
        val sha = MessageDigest.getInstance("SHA-1").digest(data)
        val guid = ByteArray(16) { (it + 3).toByte() }
        val info = EpicChunkInfo(
            guidBytes = guid,
            guidNum = EpicManifestParser.guidNum(guid),
            hash = 7,
            shaHash = sha,
            groupNum = 0,
            windowSize = 0,
            fileSize = data.size.toLong(),
            path = "ChunksV4/test.chunk"
        )
        val manifest = EpicManifest(
            EpicManifestMeta("TestGame", "1.0", "Game.exe", "", 1, 18),
            listOf(info),
            listOf(
                EpicFileManifest(
                    filename = "Game.exe",
                    symlinkTarget = "",
                    shaHash = sha,
                    flags = 0,
                    parts = listOf(EpicChunkPart(info.guidNum, 0, data.size)),
                    fileSize = data.size.toLong()
                )
            ),
            18
        )
        val chunkContainer = ByteArrayOutputStream().apply {
            u32(0xB1FE3AA2.toInt())
            u32(1) // header version
            u32(41) // header size
            u32(data.size)
            write(guid)
            u64(0)
            write(0) // stored uncompressed
            write(data)
        }.toByteArray()
        val requests = AtomicInteger(0)
        var failFirst = true
        val server = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
        val port = server.localPort
        val serverThread = thread(start = true, isDaemon = true) {
            while (!server.isClosed) {
                val socket = runCatching { server.accept() }.getOrNull() ?: break
                runCatching {
                    socket.use { client ->
                        val reader = client.getInputStream().bufferedReader()
                        var line = reader.readLine()
                        while (!line.isNullOrEmpty()) line = reader.readLine()
                        val count = requests.incrementAndGet()
                        val output = client.getOutputStream()
                        if (failFirst && count == 1) {
                            output.write("HTTP/1.1 403 Forbidden\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
                        } else {
                            output.write(
                                ("HTTP/1.1 200 OK\r\nContent-Length: ${chunkContainer.size}\r\nConnection: close\r\n\r\n")
                                    .toByteArray()
                            )
                            output.write(chunkContainer)
                        }
                        output.flush()
                    }
                }
            }
        }
        val dir = Files.createTempDirectory("epic-downloader-test").toFile()
        try {
            val jobInfo = EpicInstallJobInfo(
                appName = "TestGame", title = "TestGame", namespace = "ns",
                catalogItemId = "cat", buildVersion = "1.0", manifestHash = "hash",
                options = EpicInstallOptions(maxRetries = 3)
            )
            EpicDownloader(
                manifest = manifest,
                baseUrls = listOf("http://127.0.0.1:$port"),
                installDir = dir,
                concurrency = 2,
                options = jobInfo.options,
                jobInfo = jobInfo
            ).install()
            assertEquals(data.toList(), File(dir, "Game.exe").readBytes().toList())
            assertEquals(2, requests.get())
            assertFalse(File(dir, ".epic-chunk-cache").exists())
            assertEquals("complete", EpicInstallJournal.load(dir)?.phase)
            EpicInstallJournal.delete(dir)

            // A persisted chunk cache entry is reused without hitting the network again.
            File(dir, "Game.exe").delete()
            failFirst = false
            val before = requests.get()
            val cache = EpicChunkCache(dir)
            cache.store(info, data)
            EpicDownloader(
                manifest = manifest,
                baseUrls = listOf("http://127.0.0.1:$port"),
                installDir = dir,
                concurrency = 2,
                options = jobInfo.options,
                jobInfo = jobInfo
            ).install()
            assertEquals(data.toList(), File(dir, "Game.exe").readBytes().toList())
            assertEquals(before, requests.get())
        } finally {
            runCatching { server.close() }
            serverThread.join(500)
            dir.deleteRecursively()
        }
    }
}
