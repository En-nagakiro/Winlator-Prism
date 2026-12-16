package com.winlator.cmod.feature.stores.steam.ludashisteam

import android.content.Context
import timber.log.Timber
import java.io.File

object CaBundleExtractor {

    private const val OUT_NAME = "ludashisteam_cacert_v2.pem"
    private const val APEX_CA_DIR = "/apex/com.android.conscrypt/cacerts"
    private const val SYS_CA_DIR = "/system/etc/security/cacerts"

    private const val BEGIN_CERT = "-----BEGIN CERTIFICATE-----"
    private const val END_CERT = "-----END CERTIFICATE-----"

    /**
     * Ensures a clean PEM CA bundle exists by scanning Android 14+ Conscrypt APEX roots first
     * and falling back/merging with the legacy system trust store.
     */
    fun ensureBundle(context: Context): String {
        val out = File(context.filesDir, OUT_NAME)
        return extractBundle(out, listOf(File(APEX_CA_DIR), File(SYS_CA_DIR)))
    }

    internal fun extractPemBlocks(text: String): List<String> {
        val blocks = ArrayList<String>()
        var cursor = 0
        while (cursor < text.length) {
            val start = text.indexOf(BEGIN_CERT, cursor)
            if (start < 0) break
            val end = text.indexOf(END_CERT, start + BEGIN_CERT.length)
            if (end < 0) break
            val blockEnd = end + END_CERT.length
            val block = text.substring(start, blockEnd).trim()
            if (block.length > BEGIN_CERT.length + END_CERT.length) {
                blocks.add(block)
            }
            cursor = blockEnd
        }
        return blocks
    }

    internal fun extractBundle(
        out: File,
        sourceDirs: List<File>,
        forceRefresh: Boolean = false
    ): String {
        if (!forceRefresh && out.isFile && out.length() > 1024) {
            return out.absolutePath
        }

        val uniqueCerts = LinkedHashSet<String>()
        var scannedFiles = 0
        for (dir in sourceDirs) {
            if (!dir.isDirectory) continue
            val files = dir.listFiles { f -> f.isFile && (f.name.endsWith(".0") || f.name.endsWith(".pem") || f.name.endsWith(".crt")) }
                ?: continue
            for (file in files) {
                scannedFiles++
                try {
                    val blocks = extractPemBlocks(file.readText())
                    uniqueCerts.addAll(blocks)
                } catch (e: Exception) {
                    Timber.w(e, "LudashiSteam CA: skipped %s", file.path)
                }
            }
        }

        if (uniqueCerts.isEmpty()) {
            Timber.w("LudashiSteam CA bundle: no valid certificates found in %s", sourceDirs.joinToString())
            return ""
        }

        val parent = out.parentFile
        if (parent != null && !parent.exists()) parent.mkdirs()
        val temp = File(out.parentFile ?: File("."), "${out.name}.tmp")
        try {
            temp.bufferedWriter().use { writer ->
                for (cert in uniqueCerts) {
                    writer.write(cert)
                    writer.newLine()
                }
            }
            if (!temp.renameTo(out)) {
                out.writeBytes(temp.readBytes())
                temp.delete()
            }
        } catch (e: Exception) {
            temp.delete()
            Timber.e(e, "LudashiSteam CA: bundle write failed")
            return ""
        }

        Timber.i(
            "LudashiSteam CA bundle ready: %s (%d unique certs from %d files, %d bytes)",
            out.absolutePath,
            uniqueCerts.size,
            scannedFiles,
            out.length()
        )
        return out.absolutePath
    }
}
