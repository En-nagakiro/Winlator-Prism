package com.winlator.cmod.components

import java.io.File
import java.nio.file.Files
import java.security.MessageDigest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ComponentDownloadCacheTest {
    private fun tempDir(): File = Files.createTempDirectory("component-cache-test").toFile()

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    @Test
    fun reusesVerifiedPackageAcrossTargetsWithoutDownloadingAgain() {
        val root = tempDir()
        try {
            val cache = ComponentDownloadCache(root)
            val bytes = "wine-mono-package".toByteArray()
            var downloads = 0
            val progress = ArrayList<Float>()

            val firstTarget = File(root, "container-a/mono.msi")
            val first = cache.fetch("https://example.test/mono.msi", firstTarget, "rev-1", progress = { progress += it }) { file, report ->
                downloads++
                file.writeBytes(bytes)
                report(0.5f)
                true
            }
            assertTrue(first.ok)
            assertFalse(first.fromCache)
            assertEquals(1, downloads)
            assertArrayEquals(bytes, firstTarget.readBytes())
            assertTrue(progress.isNotEmpty())

            val secondTarget = File(root, "container-b/mono.msi")
            var secondDownloads = 0
            val secondProgress = ArrayList<Float>()
            val second = cache.fetch("https://example.test/mono.msi", secondTarget, "rev-1", progress = { secondProgress += it }) { _, _ ->
                secondDownloads++
                false
            }
            assertTrue(second.ok)
            assertTrue(second.fromCache)
            assertEquals(0, secondDownloads)
            assertArrayEquals(bytes, secondTarget.readBytes())
            assertEquals(listOf(1f), secondProgress)

            firstTarget.delete()
            val thirdTarget = File(root, "container-c/mono.msi")
            val third = cache.fetch("https://example.test/mono.msi", thirdTarget, "rev-1") { _, _ -> false }
            assertTrue(third.ok && third.fromCache)
            assertArrayEquals(bytes, thirdTarget.readBytes())
            assertTrue(root.listFiles().orEmpty().none { it.name.endsWith(".part") })
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun catalogRevisionChangesUseANewCacheEntry() {
        val root = tempDir()
        try {
            val cache = ComponentDownloadCache(root)
            val firstTarget = File(root, "a/pkg.msi")
            assertTrue(cache.fetch("https://example.test/pkg.msi", firstTarget, "v1") { file, _ ->
                file.writeBytes("older".toByteArray()); true
            }.ok)

            val secondTarget = File(root, "b/pkg.msi")
            var downloads = 0
            val second = cache.fetch("https://example.test/pkg.msi", secondTarget, "v2") { file, _ ->
                downloads++
                file.writeBytes("newer".toByteArray()); true
            }
            assertTrue(second.ok)
            assertFalse(second.fromCache)
            assertEquals(1, downloads)
            assertArrayEquals("newer".toByteArray(), secondTarget.readBytes())
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun corruptedCachePayloadIsDiscardedAndDownloadedAgain() {
        val root = tempDir()
        try {
            val cache = ComponentDownloadCache(root)
            val good = "good-package".toByteArray()
            assertTrue(cache.fetch("https://example.test/pkg.zip", File(root, "first/pkg.zip")) { file, _ ->
                file.writeBytes(good); true
            }.ok)
            val payload = root.listFiles().orEmpty().first { it.name.endsWith(".bin") }
            payload.writeBytes("evil-package".toByteArray())

            var downloads = 0
            val target = File(root, "second/pkg.zip")
            val result = cache.fetch("https://example.test/pkg.zip", target) { file, _ ->
                downloads++
                file.writeBytes(good); true
            }
            assertTrue(result.ok)
            assertFalse(result.fromCache)
            assertEquals(1, downloads)
            assertArrayEquals(good, target.readBytes())

            val cachedAgain = cache.fetch("https://example.test/pkg.zip", File(root, "third/pkg.zip")) { _, _ -> false }
            assertTrue(cachedAgain.ok && cachedAgain.fromCache)
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun expectedSnapshotChecksumReplacesStaleCacheEntry() {
        val root = tempDir()
        try {
            val cache = ComponentDownloadCache(root)
            val oldBytes = "old-archive".toByteArray()
            val newBytes = "new-archive".toByteArray()
            assertTrue(cache.fetch("https://example.test/files.tar.xz", File(root, "old/files.tar.xz")) { file, _ ->
                file.writeBytes(oldBytes); true
            }.ok)

            var downloads = 0
            val target = File(root, "new/files.tar.xz")
            val result = cache.fetch(
                "https://example.test/files.tar.xz",
                target,
                expectedSha256 = sha256(newBytes)
            ) { file, _ ->
                downloads++
                file.writeBytes(newBytes); true
            }
            assertTrue(result.ok)
            assertFalse(result.fromCache)
            assertEquals(1, downloads)
            assertArrayEquals(newBytes, target.readBytes())

            val freshTarget = File(root, "fresh/files.tar.xz")
            val fresh = cache.fetch(
                "https://example.test/files.tar.xz",
                freshTarget,
                expectedSha256 = sha256(newBytes)
            ) { _, _ -> false }
            assertTrue(fresh.ok && fresh.fromCache)
            assertArrayEquals(newBytes, freshTarget.readBytes())
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun failedOrWrongChecksumDownloadLeavesNoCacheEntry() {
        val root = tempDir()
        try {
            val cache = ComponentDownloadCache(root)
            val target = File(root, "container/pkg.msi")
            val failed = cache.fetch("https://example.test/pkg.msi", target) { file, _ ->
                file.writeBytes("partial".toByteArray())
                false
            }
            assertFalse(failed.ok)
            assertFalse(target.exists())
            assertTrue(root.listFiles().orEmpty().isEmpty())

            val bytes = "payload".toByteArray()
            val mismatch = cache.fetch(
                "https://example.test/pkg.msi",
                target,
                expectedSha256 = sha256("other".toByteArray())
            ) { file, _ ->
                file.writeBytes(bytes)
                true
            }
            assertFalse(mismatch.ok)
            assertTrue(mismatch.checksumMismatch)
            assertTrue(root.listFiles().orEmpty().isEmpty())
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun missingMetadataFallsBackToDownload() {
        val root = tempDir()
        try {
            val cache = ComponentDownloadCache(root)
            val bytes = "package".toByteArray()
            assertTrue(cache.fetch("https://example.test/pkg.zip", File(root, "a/pkg.zip")) { file, _ ->
                file.writeBytes(bytes); true
            }.ok)
            root.listFiles().orEmpty().first { it.name.endsWith(".meta") }.delete()

            var downloads = 0
            val target = File(root, "b/pkg.zip")
            val result = cache.fetch("https://example.test/pkg.zip", target) { file, _ ->
                downloads++
                file.writeBytes(bytes); true
            }
            assertTrue(result.ok)
            assertFalse(result.fromCache)
            assertEquals(1, downloads)
            assertArrayEquals(bytes, target.readBytes())
        } finally {
            root.deleteRecursively()
        }
    }
}
