package com.winlator.cmod.components

import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.Locale
import java.util.Properties
import java.util.UUID

data class CachedDownloadResult(
    val ok: Boolean,
    val fromCache: Boolean = false,
    val checksumMismatch: Boolean = false
)

/**
 * Reusable cache of downloaded component packages across containers.
 *
 * Only the original downloaded file is cached. Installing a component into a container
 * still happens explicitly and remains tracked per container by component_installs and
 * ComponentUndo; nothing from this cache is applied automatically to a new container.
 */
class ComponentDownloadCache(private val root: File) {
    /**
     * Fetches [url] into [target], reusing a verified cached copy when available.
     * [download] receives a temporary file path and a fraction progress callback.
     */
    fun fetch(
        url: String,
        target: File,
        variant: String = "",
        expectedSha256: String? = null,
        progress: (Float) -> Unit = {},
        download: (File, (Float) -> Unit) -> Boolean
    ): CachedDownloadResult {
        val key = cacheKey(url, variant)
        val payload = File(root, "$key.bin")
        val metadata = File(root, "$key.meta")
        val expected = normalizeExpectedSha256(expectedSha256)

        val cached = synchronized(this) {
            if (copyVerifiedCache(url, payload, metadata, expected, target)) true
            else {
                if (payload.exists()) payload.delete()
                if (metadata.exists()) metadata.delete()
                false
            }
        }
        if (cached) {
            progress(1f)
            return CachedDownloadResult(ok = true, fromCache = true)
        }

        root.mkdirs()
        val part = File(root, "$key.${UUID.randomUUID()}.part")
        try {
            val downloaded = download(part) { fraction -> progress(fraction.coerceIn(0f, 1f)) }
            if (!downloaded || !part.isFile || part.length() <= 0L) {
                part.delete()
                return CachedDownloadResult(ok = false)
            }
            val digest = sha256(part)
            if (expected != null && digest != expected) {
                part.delete()
                return CachedDownloadResult(ok = false, checksumMismatch = true)
            }
            synchronized(this) {
                if (!replace(part, payload)) {
                    part.delete()
                    return CachedDownloadResult(ok = false)
                }
                val tempMeta = File(root, "$key.${UUID.randomUUID()}.meta.part")
                try {
                    writeMetadata(tempMeta, url, payload, digest)
                    if (!replace(tempMeta, metadata)) {
                        tempMeta.delete()
                        payload.delete()
                        return CachedDownloadResult(ok = false)
                    }
                } catch (e: Exception) {
                    tempMeta.delete()
                    payload.delete()
                    return CachedDownloadResult(ok = false)
                }
            }
            if (!copyFile(payload, target)) return CachedDownloadResult(ok = false)
            return CachedDownloadResult(ok = true)
        } catch (e: Exception) {
            part.delete()
            return CachedDownloadResult(ok = false)
        }
    }

    private fun copyVerifiedCache(
        url: String,
        payload: File,
        metadata: File,
        expectedSha256: String?,
        target: File
    ): Boolean {
        if (!payload.isFile || payload.length() <= 0L || !metadata.isFile) return false
        val props = loadMetadata(metadata) ?: return false
        if (props.getProperty("url") != url) return false
        if (props.getProperty("size")?.toLongOrNull() != payload.length()) return false
        val recordedSha = props.getProperty("sha256")?.trim()?.lowercase(Locale.ROOT).orEmpty()
        if (recordedSha.length != 64) return false
        if (expectedSha256 != null && recordedSha != expectedSha256) return false
        val actualSha = runCatching { sha256(payload) }.getOrNull() ?: return false
        if (actualSha != recordedSha) return false
        return copyFile(payload, target)
    }

    private fun loadMetadata(file: File): Properties? = runCatching {
        Properties().apply { FileInputStream(file).use { load(it) } }
    }.getOrNull()

    private fun writeMetadata(file: File, url: String, payload: File, digest: String) {
        val props = Properties().apply {
            setProperty("url", url)
            setProperty("name", url.substringBefore('?').substringAfterLast('/'))
            setProperty("size", payload.length().toString())
            setProperty("sha256", digest)
            setProperty("createdAt", System.currentTimeMillis().toString())
        }
        FileOutputStream(file).use { props.store(it, null) }
    }

    private fun copyFile(source: File, target: File): Boolean = try {
        target.parentFile?.mkdirs()
        FileInputStream(source).use { input ->
            FileOutputStream(target).use { output -> input.copyTo(output) }
        }
        true
    } catch (e: Exception) {
        target.delete()
        false
    }

    private fun replace(source: File, target: File): Boolean = try {
        try {
            Files.move(source.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } catch (e: AtomicMoveNotSupportedException) {
            Files.move(source.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
        true
    } catch (e: Exception) {
        false
    }

    private fun normalizeExpectedSha256(value: String?): String? =
        value?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.length == 64 }

    companion object {
        const val DIR_NAME = "component-packages"

        fun dirFor(cacheDir: File): File = File(cacheDir, DIR_NAME)

        internal fun cacheKey(url: String, variant: String): String =
            sha256Bytes("${url.trim()}\u0000${variant.trim()}".toByteArray(Charsets.UTF_8))

        private fun sha256(file: File): String {
            val md = MessageDigest.getInstance("SHA-256")
            FileInputStream(file).use { input ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    md.update(buffer, 0, count)
                }
            }
            return hex(md.digest())
        }

        private fun sha256Bytes(bytes: ByteArray): String =
            hex(MessageDigest.getInstance("SHA-256").digest(bytes))

        private fun hex(bytes: ByteArray): String =
            bytes.joinToString("") { "%02x".format(it) }
    }
}
