package com.winlator.cmod.core

import android.content.Context
import android.util.Log
import com.winlator.cmod.container.Container
import com.winlator.cmod.xenvironment.ImageFs
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets
import java.util.Locale

/**
 * Runtime PE `.rsrc` RT_STRING localizer for Wine explorer.exe and shell32.dll.
 *
 * Keeps upstream Proton/Wine archives completely untouched (preserving SHA-256 verification)
 * while localizing the Start button, Run/Exit menu items, Desktop, My Computer, and Control Panel
 * display strings on Chinese locales. Strictly preserves exact resource block sizes and never
 * touches SHGetFolderPathW filesystem path IDs (45..95).
 */
object WinePeLocalizer {
    private const val TAG = "WinePeLocalizer"
    private const val RT_STRING = 6
    private const val MARKER_NAME = ".leopard_pe_zh_v2"

    private val EXPLORER_ZH: Map<Int, String> = mapOf(
        1 to "Wine 资源管理器",
        2 to "位置:",
        3 to "开始",
        4 to "运行(&R)",
        5 to "退出桌面(&X)",
        6 to "确定要关闭所有程序并退出虚拟桌面吗？",
    )

    // Virtual shell display labels only — NEVER touch SHGetFolderPathW path IDs (45..95).
    private val SHELL32_ZH: Map<Int, String> = mapOf(
        20 to "桌面",
        21 to "我的电脑",
        22 to "控制面板",
        143 to "Wine 控制面板",
    )

    private val APPWIZ_CPL_ZH: Map<Int, String> = mapOf(
        1 to "添加/删除程序",
        2 to "安装或卸载计算机上的程序。",
        3 to "应用程序",
        6 to "名称",
        7 to "发布者",
        8 to "版本",
        12 to "卸载(&R)",
        13 to "修改/卸载(&M)",
        14 to "正在下载...",
        15 to "正在安装...",
    )

    private val DESK_CPL_ZH: Map<Int, String> = mapOf(
        1 to "显示设置",
        2 to "配置显示器与显示设备。",
    )

    private val JOY_CPL_ZH: Map<Int, String> = mapOf(
        1 to "游戏控制器",
        2 to "测试并配置游戏控制器。",
    )

    private val INETCPL_CPL_ZH: Map<Int, String> = mapOf(
        1 to "Internet 选项",
        2 to "配置 Wine 浏览器及相关网络设置",
    )

    private val TARGET_SPECS: List<Pair<String, Map<Int, String>>> = listOf(
        "explorer.exe" to EXPLORER_ZH,
        "shell32.dll" to SHELL32_ZH,
        "appwiz.cpl" to APPWIZ_CPL_ZH,
        "desk.cpl" to DESK_CPL_ZH,
        "joy.cpl" to JOY_CPL_ZH,
        "inetcpl.cpl" to INETCPL_CPL_ZH,
    )

    @JvmStatic
    fun ensureLocalized(context: Context?, container: Container?) {
        if (context == null || container == null) return
        if (!isChineseLocale(context)) return

        try {
            val imageFs = ImageFs.find(context)
            val optDir = File(imageFs.rootDir, "opt")
            if (optDir.isDirectory) {
                optDir.listFiles()?.forEach { wineDir ->
                    if (wineDir.isDirectory && (wineDir.name.startsWith("proton") || wineDir.name.startsWith("wine"))) {
                        patchWineTree(wineDir)
                    }
                }
            }
            patchPrefixTree(File(container.rootDir, ".wine"))
        } catch (e: Exception) {
            Log.w(TAG, "Wine PE localization skipped due to error", e)
        }
    }

    private fun isChineseLocale(context: Context): Boolean {
        val locales = context.resources.configuration.locales
        val primary = if (!locales.isEmpty) locales[0] else Locale.getDefault()
        return primary.language.equals("zh", ignoreCase = true)
    }

    private fun patchWineTree(wineDir: File) {
        val marker = File(wineDir, MARKER_NAME)
        if (marker.isFile) return
        var anyPatched = false
        for (arch in arrayOf("aarch64-windows", "x86_64-windows", "i386-windows")) {
            val libDir = File(wineDir, "lib/wine/$arch")
            if (!libDir.isDirectory) continue
            for ((name, map) in TARGET_SPECS) {
                anyPatched = patchPeFile(File(libDir, name), map) || anyPatched
            }
        }
        if (anyPatched) {
            runCatching { marker.createNewFile() }
        }
    }

    private fun patchPrefixTree(winePrefix: File) {
        if (!winePrefix.isDirectory) return
        val marker = File(winePrefix, MARKER_NAME)
        if (marker.isFile) return
        var anyPatched = false
        for (sub in arrayOf("drive_c/windows/system32", "drive_c/windows/syswow64")) {
            val dir = File(winePrefix, sub)
            if (!dir.isDirectory) continue
            for ((name, map) in TARGET_SPECS) {
                anyPatched = patchPeFile(File(dir, name), map) || anyPatched
            }
        }
        if (anyPatched) {
            runCatching { marker.createNewFile() }
        }
    }

    private data class DirEntry(val id: Int, val isSubdir: Boolean, val offset: Int)

    internal fun patchPeFile(file: File, replacements: Map<Int, String>): Boolean {
        if (!file.isFile || !file.canRead() || !file.canWrite() || file.length() < 512) return false
        val data = file.readBytes()
        if (!patchPeBytesInPlace(data, replacements)) return false
        RandomAccessFile(file, "rw").use { raf ->
            raf.seek(0)
            raf.write(data)
        }
        Log.i(TAG, "Localized Wine PE display strings: ${file.absolutePath}")
        return true
    }

    internal fun patchPeBytesInPlace(data: ByteArray, replacements: Map<Int, String>): Boolean {
        if (data.size < 0x100 || data[0] != 'M'.code.toByte() || data[1] != 'Z'.code.toByte()) return false
        val bb = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        val peOff = bb.getInt(0x3C)
        if (peOff <= 0 || peOff + 24 >= data.size) return false
        if (data[peOff] != 'P'.code.toByte() || data[peOff + 1] != 'E'.code.toByte() ||
            data[peOff + 2] != 0.toByte() || data[peOff + 3] != 0.toByte()
        ) return false

        val numSections = bb.getShort(peOff + 6).toInt() and 0xFFFF
        val optSize = bb.getShort(peOff + 20).toInt() and 0xFFFF
        val secTable = peOff + 24 + optSize

        var rsrcRva = -1
        var rsrcRaw = -1
        var rsrcSize = -1
        for (i in 0 until numSections) {
            val off = secTable + i * 40
            if (off + 40 > data.size) break
            val name = String(data, off, 8, StandardCharsets.US_ASCII).trimEnd('\u0000')
            if (name == ".rsrc") {
                rsrcRva = bb.getInt(off + 12)
                rsrcSize = bb.getInt(off + 16)
                rsrcRaw = bb.getInt(off + 20)
                break
            }
        }
        if (rsrcRaw < 0 || rsrcSize <= 0 || rsrcRaw + rsrcSize > data.size) return false

        fun parseDir(relOff: Int): List<DirEntry> {
            val base = rsrcRaw + relOff
            if (base < rsrcRaw || base + 16 > rsrcRaw + rsrcSize) return emptyList()
            val numNamed = bb.getShort(base + 12).toInt() and 0xFFFF
            val numId = bb.getShort(base + 14).toInt() and 0xFFFF
            val total = numNamed + numId
            val list = ArrayList<DirEntry>(total)
            for (i in 0 until total) {
                val eOff = base + 16 + i * 8
                if (eOff + 8 > rsrcRaw + rsrcSize) break
                val nameOrId = bb.getInt(eOff)
                val dataOrSub = bb.getInt(eOff + 4)
                val isSub = (dataOrSub and Int.MIN_VALUE) != 0
                list.add(DirEntry(nameOrId, isSub, dataOrSub and 0x7FFFFFFF))
            }
            return list
        }

        val targetBlocks = replacements.keys.map { (it / 16) + 1 }.toSet()
        var modified = false

        val rootEntries = parseDir(0)
        val rtStringEntry = rootEntries.firstOrNull { it.id == RT_STRING && it.isSubdir } ?: return false

        for (blockEntry in parseDir(rtStringEntry.offset)) {
            if (!blockEntry.isSubdir || blockEntry.id !in targetBlocks) continue
            val blockId = blockEntry.id
            for (langEntry in parseDir(blockEntry.offset)) {
                if (langEntry.isSubdir) continue
                val dataEntryOff = rsrcRaw + langEntry.offset
                if (dataEntryOff + 16 > rsrcRaw + rsrcSize) continue
                val dataRva = bb.getInt(dataEntryOff)
                val dataSize = bb.getInt(dataEntryOff + 4)
                val fileOff = rsrcRaw + (dataRva - rsrcRva)
                if (fileOff < rsrcRaw || fileOff + dataSize > data.size || dataSize < 32) continue

                val patchedBlock = rebuildStringBlockInPlace(data, fileOff, dataSize, blockId, replacements)
                if (patchedBlock != null) {
                    System.arraycopy(patchedBlock, 0, data, fileOff, dataSize)
                    modified = true
                }
            }
        }
        return modified
    }

    private fun rebuildStringBlockInPlace(
        data: ByteArray,
        fileOff: Int,
        dataSize: Int,
        blockId: Int,
        replacements: Map<Int, String>,
    ): ByteArray? {
        val strings = Array(16) { "" }
        var pos = fileOff
        val end = fileOff + dataSize
        for (i in 0 until 16) {
            if (pos + 2 > end) return null
            val charLen = (data[pos].toInt() and 0xFF) or ((data[pos + 1].toInt() and 0xFF) shl 8)
            pos += 2
            val byteLen = charLen * 2
            if (pos + byteLen > end) return null
            strings[i] = if (charLen > 0) String(data, pos, byteLen, StandardCharsets.UTF_16LE) else ""
            pos += byteLen
        }

        var changed = false
        for (i in 0 until 16) {
            val strId = (blockId - 1) * 16 + i
            val replacement = replacements[strId] ?: continue
            if (strings[i] != replacement) {
                strings[i] = replacement
                changed = true
            }
        }
        if (!changed) return null

        // Encode all 16 entries; shrink any replaced string only if total exceeds exact dataSize.
        fun encodeAll(): ByteArray {
            val baos = ByteArrayOutputStream(dataSize)
            for (s in strings) {
                val utf16 = s.toByteArray(StandardCharsets.UTF_16LE)
                val chars = utf16.size / 2
                baos.write(chars and 0xFF)
                baos.write((chars ushr 8) and 0xFF)
                baos.write(utf16)
            }
            return baos.toByteArray()
        }

        var encoded = encodeAll()
        if (encoded.size > dataSize) {
            // Trim excess characters from the longest replaced entry in this block to preserve exact block size
            var overflowChars = (encoded.size - dataSize + 1) / 2
            for (i in 0 until 16) {
                if (overflowChars <= 0) break
                val strId = (blockId - 1) * 16 + i
                if (strId in replacements && strings[i].length > 2) {
                    val trim = minOf(overflowChars, strings[i].length - 2)
                    strings[i] = strings[i].dropLast(trim)
                    overflowChars -= trim
                }
            }
            encoded = encodeAll()
            if (encoded.size > dataSize) return null
        }

        val padded = ByteArray(dataSize)
        System.arraycopy(encoded, 0, padded, 0, encoded.size)
        return padded
    }
}
