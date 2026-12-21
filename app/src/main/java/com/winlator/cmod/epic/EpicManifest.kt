package com.winlator.cmod.epic

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.Base64
import java.util.Locale
import java.util.zip.Inflater

class EpicManifestException(message: String) : Exception(message)

data class EpicManifestMeta(
    val appName: String,
    val buildVersion: String,
    val launchExe: String,
    val launchCommand: String,
    val dataVersion: Int,
    val featureLevel: Int
)

data class EpicChunkInfo(
    val guidBytes: ByteArray,
    val guidNum: Long,
    val hash: Long,
    val shaHash: ByteArray,
    val groupNum: Int,
    val windowSize: Int,
    val fileSize: Long,
    val path: String
)

data class EpicChunkPart(val guidNum: Long, val offset: Int, val size: Int)

data class EpicFileManifest(
    val filename: String,
    val symlinkTarget: String,
    val shaHash: ByteArray,
    val flags: Int,
    val parts: List<EpicChunkPart>,
    val fileSize: Long,
    val tags: List<String> = emptyList()
)

data class EpicManifest(
    val meta: EpicManifestMeta,
    val chunks: List<EpicChunkInfo>,
    val files: List<EpicFileManifest>,
    val version: Int
) {
    private val chunkMap by lazy { chunks.associateBy { it.guidNum } }
    fun chunk(guidNum: Long): EpicChunkInfo? = chunkMap[guidNum]
}

/** Parser for Epic's binary build manifests and chunk containers (format used by Legendary). */
object EpicManifestParser {
    private const val MANIFEST_MAGIC = 0x44BEC00C
    private const val CHUNK_MAGIC = 0xB1FE3AA2.toInt()

    fun parse(bytes: ByteArray): EpicManifest {
        val reader = LeReader(bytes)
        if (reader.u32().toInt() != MANIFEST_MAGIC) throw EpicManifestException("Invalid Epic manifest header")
        val headerSize = reader.u32().toIntChecked()
        reader.u32() // uncompressed size
        reader.u32() // compressed size
        val shaHash = reader.bytes(20)
        val storedAs = reader.u8()
        val version = reader.u32().toIntChecked()
        if (version >= 22) {
            reader.bytes(16)
            reader.bytes(16)
        }
        if (headerSize < reader.position || headerSize > bytes.size) {
            throw EpicManifestException("Invalid Epic manifest header size")
        }
        reader.seek(headerSize)
        val payload = reader.bytes(bytes.size - headerSize)
        if (storedAs and 0x2 != 0) {
            throw EpicManifestException("Encrypted Epic manifests are not supported yet")
        }
        val data = if (storedAs and 0x1 != 0) zlibDecompress(payload) else payload
        if (shaHash.any { it.toInt() != 0 } && !MessageDigest.getInstance("SHA-1").digest(data).contentEquals(shaHash)) {
            throw EpicManifestException("Epic manifest hash mismatch")
        }
        val body = LeReader(data)
        val meta = readMeta(body)
        val chunks = readChunkDataList(body, version)
        val files = readFileManifestList(body)
        return EpicManifest(meta, chunks, files, version)
    }

    private fun readMeta(reader: LeReader): EpicManifestMeta {
        val start = reader.position
        val metaSize = reader.u32().toIntChecked()
        val dataVersion = reader.u8()
        val featureLevel = reader.u32().toIntChecked()
        reader.u8() // isFileData
        reader.u32() // appId
        val appName = reader.fString()
        val buildVersion = reader.fString()
        val launchExe = reader.fString()
        val launchCommand = reader.fString()
        val prereqCount = reader.u32().toIntChecked()
        checkCount(prereqCount)
        repeat(prereqCount) { reader.fString() }
        reader.fString() // prereqName
        reader.fString() // prereqPath
        reader.fString() // prereqArgs
        if (dataVersion >= 1) reader.fString() // buildId
        if (dataVersion >= 2) {
            reader.fString() // uninstallActionPath
            reader.fString() // uninstallActionArgs
        }
        val end = start + metaSize
        if (end < start || end > reader.size) throw EpicManifestException("Invalid manifest metadata size")
        reader.seek(end)
        return EpicManifestMeta(appName, buildVersion, launchExe, launchCommand, dataVersion, featureLevel)
    }

    private fun readChunkDataList(reader: LeReader, manifestVersion: Int): List<EpicChunkInfo> {
        val start = reader.position
        val size = reader.u32().toIntChecked()
        reader.u8() // version
        val count = reader.u32().toIntChecked()
        checkCount(count)
        val guids = Array(count) { reader.bytes(16) }
        val hashes = LongArray(count) { reader.u64() }
        val shaHashes = Array(count) { reader.bytes(20) }
        val groups = IntArray(count) { reader.u8() }
        val windowSizes = IntArray(count) { reader.u32().toIntChecked() }
        val fileSizes = LongArray(count) { reader.i64() }
        val secretGuids = if (manifestVersion >= 22) Array(count) { reader.bytes(16) } else null
        if (manifestVersion >= 22) {
            repeat(count) { reader.u32() }
            repeat(count) { reader.bytes(16) }
        }
        val end = start + size
        if (end < start || end > reader.size) throw EpicManifestException("Invalid chunk data list size")
        reader.seek(end)
        return (0 until count).map { index ->
            val guid = guids[index]
            val hash = hashes[index]
            val secret = secretGuids?.get(index)
            val path = chunkPath(manifestVersion, secret, hash, guid, groups[index])
            EpicChunkInfo(
                guidBytes = guid,
                guidNum = computeGuidNum(guid),
                hash = hash,
                shaHash = shaHashes[index],
                groupNum = groups[index],
                windowSize = windowSizes[index],
                fileSize = fileSizes[index],
                path = path
            )
        }
    }

    private fun readFileManifestList(reader: LeReader): List<EpicFileManifest> {
        val start = reader.position
        val size = reader.u32().toIntChecked()
        val version = reader.u8()
        val count = reader.u32().toIntChecked()
        checkCount(count)
        val names = Array(count) { reader.fString() }
        val symlinks = Array(count) { reader.fString() }
        val hashes = Array(count) { reader.bytes(20) }
        val flags = IntArray(count) { reader.u8() }
        val allTags = Array(count) {
            val tagCount = reader.u32().toIntChecked()
            checkCount(tagCount)
            List(tagCount) { reader.fString() }
        }
        val allParts = Array(count) { index ->
            val partCount = reader.u32().toIntChecked()
            checkCount(partCount)
            val parts = ArrayList<EpicChunkPart>(partCount)
            for (partIndex in 0 until partCount) {
                val partStart = reader.position
                val partSize = reader.u32().toIntChecked()
                val guid = reader.bytes(16)
                val offset = reader.u32().toIntChecked()
                val partLength = reader.u32().toIntChecked()
                parts.add(EpicChunkPart(computeGuidNum(guid), offset, partLength))
                val consumed = reader.position - partStart
                if (partSize > consumed) reader.skip(partSize - consumed)
            }
            parts
        }
        if (version >= 1) {
            repeat(count) {
                val hasMd5 = reader.u32().toIntChecked()
                if (hasMd5 != 0) reader.skip(16)
            }
            repeat(count) { reader.fString() }
        }
        if (version >= 2) repeat(count) { reader.skip(32) }
        val end = start + size
        if (end < start || end > reader.size) throw EpicManifestException("Invalid file manifest list size")
        reader.seek(end)
        return (0 until count).map { index ->
            val parts = allParts[index]
            EpicFileManifest(
                filename = names[index],
                symlinkTarget = symlinks[index],
                shaHash = hashes[index],
                flags = flags[index],
                parts = parts,
                fileSize = parts.sumOf { it.size.toLong() },
                tags = allTags[index]
            )
        }
    }

    fun parseChunk(bytes: ByteArray, expectedSha1: ByteArray?): ByteArray {
        val reader = LeReader(bytes)
        if (reader.u32().toInt() != CHUNK_MAGIC) throw EpicManifestException("Invalid Epic chunk header")
        val headerVersion = reader.u32().toIntChecked()
        val headerSize = reader.u32().toIntChecked()
        val compressedSize = reader.u32().toIntChecked()
        reader.bytes(16) // guid
        reader.u64() // hash
        val storedAs = reader.u8()
        val headerSha1 = if (headerVersion >= 2) {
            val sha = reader.bytes(20)
            reader.u8() // hash type
            sha
        } else null
        if (headerVersion >= 3) reader.u32()
        if (headerVersion >= 4) {
            reader.bytes(16)
            reader.bytes(16)
        }
        if (headerSize < reader.position || compressedSize < 0 || headerSize + compressedSize > bytes.size) {
            throw EpicManifestException("Invalid Epic chunk size")
        }
        if (storedAs and 0x2 != 0) throw EpicManifestException("Encrypted Epic chunks are not supported yet")
        val payload = bytes.copyOfRange(headerSize, headerSize + compressedSize)
        val data = if (storedAs and 0x1 != 0) zlibDecompress(payload) else payload
        val expected = expectedSha1?.takeIf { hash -> hash.any { it.toInt() != 0 } }
        if (expected != null && !MessageDigest.getInstance("SHA-1").digest(data).contentEquals(expected)) {
            throw EpicManifestException("Epic chunk SHA1 mismatch")
        }
        if (headerSha1 != null && headerSha1.any { it.toInt() != 0 } &&
            !MessageDigest.getInstance("SHA-1").digest(data).contentEquals(headerSha1)) {
            throw EpicManifestException("Epic chunk header hash mismatch")
        }
        return data
    }

    private fun chunkPath(version: Int, secretGuid: ByteArray?, hash: Long, guid: ByteArray, groupNum: Int): String {
        val dir = when {
            version >= 22 -> "ChunksV5"
            version >= 15 -> "ChunksV4"
            version >= 6 -> "ChunksV3"
            version >= 3 -> "ChunksV2"
            else -> "Chunks"
        }
        val group = groupNum.toString().padStart(2, '0')
        if (version >= 22) {
            val secret = secretGuid?.takeIf { bytes -> bytes.any { it.toInt() != 0 } }
                ?.let { base64UrlNoPadding(it) } ?: "plain"
            val hashBytes = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putLong(hash).array()
            return "$dir/$secret/$group/${base64UrlNoPadding(hashBytes)}_${base64UrlNoPadding(guid)}.chunk"
        }
        val guidHex = buildString(16) {
            for (offset in 0 until 16 step 4) {
                val value = guid.readU32(offset)
                append(String.format(Locale.US, "%08X", value))
            }
        }
        return String.format(Locale.US, "%s/%s/%016X_%s.chunk", dir, group, hash, guidHex)
    }

    fun guidNum(guid: ByteArray): Long = computeGuidNum(guid)

    private fun checkCount(count: Int) {
        if (count < 0 || count > 5_000_000) throw EpicManifestException("Invalid manifest entry count")
    }

    private class LeReader(private val data: ByteArray) {
        var position = 0
            private set
        val size: Int get() = data.size

        fun u8(): Int {
            ensure(1)
            return data[position++].toInt() and 0xFF
        }

        fun u32(): Long {
            ensure(4)
            val value = (data[position].toLong() and 0xFF) or
                ((data[position + 1].toLong() and 0xFF) shl 8) or
                ((data[position + 2].toLong() and 0xFF) shl 16) or
                ((data[position + 3].toLong() and 0xFF) shl 24)
            position += 4
            return value
        }

        fun i64(): Long {
            ensure(8)
            var value = 0L
            for (index in 0 until 8) {
                value = value or ((data[position + index].toLong() and 0xFF) shl (index * 8))
            }
            position += 8
            return value
        }

        fun u64(): Long = i64()

        fun u32Int(): Int = u32().toIntChecked()

        fun bytes(count: Int): ByteArray {
            ensure(count)
            val result = data.copyOfRange(position, position + count)
            position += count
            return result
        }

        fun skip(count: Int) {
            if (count < 0) throw EpicManifestException("Invalid manifest skip")
            ensure(count)
            position += count
        }

        fun seek(target: Int) {
            if (target < 0 || target > data.size) throw EpicManifestException("Invalid manifest offset")
            position = target
        }

        fun fString(): String {
            val length = u32().toInt()
            if (length == 0) return ""
            if (length < 0) {
                val charCount = -length
                if (charCount > 16_000_000) throw EpicManifestException("Invalid manifest string length")
                val byteCount = (charCount - 1) * 2
                val text = String(bytes(byteCount), Charsets.UTF_16LE)
                skip(2)
                return text
            }
            val byteCount = length - 1
            if (byteCount < 0 || byteCount > 16_000_000) throw EpicManifestException("Invalid manifest string length")
            val text = String(bytes(byteCount), Charsets.US_ASCII)
            skip(1)
            return text
        }

        private fun ensure(count: Int) {
            if (count < 0 || position + count > data.size) throw EpicManifestException("Unexpected end of Epic manifest")
        }
    }
}

private fun computeGuidNum(guid: ByteArray): Long {
    val g0 = guid.readU32(0)
    val g1 = guid.readU32(4)
    val g2 = guid.readU32(8)
    val g3 = guid.readU32(12)
    return g3.toLong() or (g2.toLong() shl 32) or (g1.toLong() shl 64) or (g0.toLong() shl 96)
}

private fun ByteArray.readU32(offset: Int): Long =
    (this[offset].toLong() and 0xFF) or
        ((this[offset + 1].toLong() and 0xFF) shl 8) or
        ((this[offset + 2].toLong() and 0xFF) shl 16) or
        ((this[offset + 3].toLong() and 0xFF) shl 24)

private fun Long.toIntChecked(): Int {
    if (this < 0 || this > Int.MAX_VALUE) throw EpicManifestException("Manifest value out of range")
    return toInt()
}

private fun base64UrlNoPadding(bytes: ByteArray): String =
    Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)

private fun zlibDecompress(input: ByteArray): ByteArray {
    val inflater = Inflater()
    try {
        inflater.setInput(input)
        val output = ByteArrayOutputStream(input.size.coerceAtLeast(64))
        val buffer = ByteArray(64 * 1024)
        while (!inflater.finished()) {
            val count = inflater.inflate(buffer)
            if (count > 0) output.write(buffer, 0, count)
            else if (inflater.needsInput() || inflater.needsDictionary()) {
                throw EpicManifestException("Truncated zlib stream")
            }
        }
        return output.toByteArray()
    } finally {
        inflater.end()
    }
}
