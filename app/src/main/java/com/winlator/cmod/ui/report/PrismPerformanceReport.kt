package com.winlator.cmod.ui.report

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.SystemClock
import android.provider.MediaStore
import androidx.compose.runtime.Immutable
import androidx.core.content.FileProvider
import com.winlator.cmod.BuildConfig
import com.winlator.cmod.R
import com.winlator.cmod.ui.uiStr
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class PrismTelemetryPoint(
    val elapsedSec: Int,
    val nativeFps: Float,
    val outputFps: Float,
    val powerW: Float,
    val tempC: Float,
    val fgActive: Boolean
)

@Immutable
data class PrismLiveTelemetrySnapshot(
    val recentOutputFps: List<Float> = emptyList(),
    val recentNativeFps: List<Float> = emptyList(),
    val currentOutputFps: Float = 0f,
    val currentNativeFps: Float = 0f,
    val powerW: Float = 0f,
    val tempC: Float = 0f,
    val fgActive: Boolean = false,
    val fgEngine: String = "WFG",
    val fgMultiplier: Int = 2
) {
    val hasSamples: Boolean get() = recentOutputFps.isNotEmpty() || currentOutputFps > 0.5f
}

enum class PrismReportTheme {
    PURE_WHITE,
    CHARCOAL_GOLD
}

data class PrismReportPalette(
    val bg: Int,
    val surface: Int,
    val hairline: Int,
    val ink: Int,
    val muted: Int,
    val faint: Int,
    val accent: Int,
    val accentSoft: Int,
    val accentRing: Int,
    val accentArea: Int,
    val baseline: Int,
    val onAccent: Int,
    val isDark: Boolean
)

data class PrismReportSnapshot(
    val gameTitle: String,
    val deviceModel: String,
    val gpuName: String,
    val backendLine: String,
    val screenSize: String,
    val runtimeTitle: String,
    val timestampMs: Long,
    val durationSec: Int,
    val hasFrameGen: Boolean,
    val frameGenEngine: String,
    val frameGenMultiplier: Int,
    val avgNativeFps: Float,
    val avgOutputFps: Float,
    val onePctLowNative: Float,
    val onePctLowOutput: Float,
    val avgPowerW: Float,
    val peakTempC: Float,
    val points: List<PrismTelemetryPoint>,
    val configCode: String,
    val screenshotPath: String? = null
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("gameTitle", gameTitle)
        put("deviceModel", deviceModel)
        put("gpuName", gpuName)
        put("backendLine", backendLine)
        put("screenSize", screenSize)
        put("runtimeTitle", runtimeTitle)
        put("timestampMs", timestampMs)
        put("durationSec", durationSec)
        put("hasFrameGen", hasFrameGen)
        put("frameGenEngine", frameGenEngine)
        put("frameGenMultiplier", frameGenMultiplier)
        put("avgNativeFps", avgNativeFps.toDouble())
        put("avgOutputFps", avgOutputFps.toDouble())
        put("onePctLowNative", onePctLowNative.toDouble())
        put("onePctLowOutput", onePctLowOutput.toDouble())
        put("avgPowerW", avgPowerW.toDouble())
        put("peakTempC", peakTempC.toDouble())
        put("configCode", configCode)
        if (!screenshotPath.isNullOrBlank()) put("screenshotPath", screenshotPath)
        val arr = JSONArray()
        for (pt in points) {
            arr.put(JSONObject().apply {
                put("t", pt.elapsedSec)
                put("n", pt.nativeFps.toDouble())
                put("o", pt.outputFps.toDouble())
                put("p", pt.powerW.toDouble())
                put("c", pt.tempC.toDouble())
                put("fg", if (pt.fgActive) 1 else 0)
            })
        }
        put("points", arr)
    }

    companion object {
        fun fromJson(obj: JSONObject): PrismReportSnapshot {
            val arr = obj.optJSONArray("points") ?: JSONArray()
            val pts = ArrayList<PrismTelemetryPoint>(arr.length())
            for (i in 0 until arr.length()) {
                val p = arr.optJSONObject(i) ?: continue
                pts.add(
                    PrismTelemetryPoint(
                        elapsedSec = p.optInt("t", i),
                        nativeFps = p.optDouble("n", 0.0).toFloat(),
                        outputFps = p.optDouble("o", 0.0).toFloat(),
                        powerW = p.optDouble("p", 0.0).toFloat(),
                        tempC = p.optDouble("c", 0.0).toFloat(),
                        fgActive = p.optInt("fg", 0) == 1
                    )
                )
            }
            return PrismReportSnapshot(
                gameTitle = obj.optString("gameTitle", "Winlator Prism"),
                deviceModel = obj.optString("deviceModel", Build.MODEL.orEmpty()),
                gpuName = obj.optString("gpuName", ""),
                backendLine = obj.optString("backendLine", "Vulkan"),
                screenSize = obj.optString("screenSize", "1280x720"),
                runtimeTitle = obj.optString("runtimeTitle", ""),
                timestampMs = obj.optLong("timestampMs", System.currentTimeMillis()),
                durationSec = obj.optInt("durationSec", 0),
                hasFrameGen = obj.optBoolean("hasFrameGen", false),
                frameGenEngine = obj.optString("frameGenEngine", "WFG"),
                frameGenMultiplier = obj.optInt("frameGenMultiplier", 2).coerceIn(2, 4),
                avgNativeFps = obj.optDouble("avgNativeFps", 0.0).toFloat(),
                avgOutputFps = obj.optDouble("avgOutputFps", 0.0).toFloat(),
                onePctLowNative = obj.optDouble("onePctLowNative", 0.0).toFloat(),
                onePctLowOutput = obj.optDouble("onePctLowOutput", 0.0).toFloat(),
                avgPowerW = obj.optDouble("avgPowerW", 0.0).toFloat(),
                peakTempC = obj.optDouble("peakTempC", 0.0).toFloat(),
                points = pts,
                configCode = obj.optString("configCode", ""),
                screenshotPath = obj.optString("screenshotPath", "").ifBlank { null }
            )
        }
    }
}

/**
 * Silent 1Hz session telemetry recorder with negligible memory (~80 KB max) and CPU cost.
 * Works both when WinlatorHUD is visible and when the user plays with the HUD hidden.
 */
class PrismSessionRecorder(
    private val context: Context,
    private val gameTitle: String,
    private val screenSize: String,
    private val runtimeTitle: String,
    private val backendTag: String,
    private val configCode: String,
    private val configuredFgEngine: String,
    private val configuredFgMultiplier: Int
) {
    private val startedElapsedMs = SystemClock.elapsedRealtime()
    private val points = CopyOnWriteArrayList<PrismTelemetryPoint>()
    private val onePctLowsNative = CopyOnWriteArrayList<Float>()

    @Volatile private var paused = false
    @Volatile private var lastHudSampleMs = 0L
    @Volatile private var detectedGpu = ""
    @Volatile private var detectedRenderer = ""
    @Volatile private var activeFgTag = configuredFgEngine.uppercase(Locale.US)
    @Volatile private var activeFgSeen = false

    fun setPaused(value: Boolean) {
        paused = value
    }

    fun updateHardwareInfo(gpu: String?, renderer: String?) {
        if (!gpu.isNullOrBlank()) detectedGpu = gpu.trim()
        if (!renderer.isNullOrBlank()) detectedRenderer = renderer.trim()
    }

    fun recordFromHud(
        nativeFps: Float,
        outputFps: Float,
        onePctLow: Float,
        powerW: Float,
        tempC: Float,
        fgActive: Boolean,
        fgTag: String?,
        gpuName: String?,
        rendererName: String?
    ) {
        if (paused) return
        val now = SystemClock.elapsedRealtime()
        if (now - lastHudSampleMs < 850L) return
        lastHudSampleMs = now
        updateHardwareInfo(gpuName, rendererName)
        if (!fgTag.isNullOrBlank()) activeFgTag = fgTag.uppercase(Locale.US)
        if (fgActive) activeFgSeen = true
        if (onePctLow > 1f) onePctLowsNative.add(onePctLow)
        appendPoint(nativeFps, outputFps, powerW, tempC, fgActive)
    }

    fun recordFallbackSample(
        nativeFps: Float,
        outputFps: Float,
        fgActive: Boolean,
        fgTag: String?,
        gpuName: String?,
        rendererName: String?
    ) {
        if (paused) return
        val now = SystemClock.elapsedRealtime()
        // Skip fallback if WinlatorHUD already fed a fresher sample within 1.8s.
        if (now - lastHudSampleMs < 1800L) return
        updateHardwareInfo(gpuName, rendererName)
        if (!fgTag.isNullOrBlank()) activeFgTag = fgTag.uppercase(Locale.US)
        if (fgActive) activeFgSeen = true
        val (powerW, tempC) = sampleBatteryTelemetry()
        appendPoint(nativeFps, outputFps, powerW, tempC, fgActive)
    }

    private fun appendPoint(nativeFps: Float, outputFps: Float, powerW: Float, tempC: Float, fgActive: Boolean) {
        if (nativeFps < 1.5f && outputFps < 1.5f) return
        val cleanNative = nativeFps.coerceIn(0f, 2400f)
        val cleanOutput = max(cleanNative, outputFps.coerceIn(0f, 2400f))
        val elapsedSec = max(1, ((SystemClock.elapsedRealtime() - startedElapsedMs) / 1000L).toInt())
        if (points.size >= 7200) points.removeAt(0)
        points.add(
            PrismTelemetryPoint(
                elapsedSec = elapsedSec,
                nativeFps = cleanNative,
                outputFps = cleanOutput,
                powerW = if (powerW in 0.2f..35f) powerW else 0f,
                tempC = if (tempC in 15f..85f) tempC else 0f,
                fgActive = fgActive
            )
        )
    }

    private fun sampleBatteryTelemetry(): Pair<Float, Float> {
        var powerW = 0f
        var tempC = 0f
        try {
            val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
            val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val tempRaw = intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1) ?: -1
            if (tempRaw > 0) tempC = tempRaw / 10f
            val voltMv = intent?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1) ?: -1
            val currentUa = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW) ?: Int.MIN_VALUE
            if (voltMv > 0 && currentUa != Int.MIN_VALUE && currentUa != 0) {
                val ma = kotlin.math.abs(currentUa).let { if (it < 20000) it.toFloat() else it / 1000f }
                val dual = context.getSharedPreferences("winlator_hud", Context.MODE_PRIVATE)
                    .getBoolean("hud_dual_cell_correction", false)
                powerW = (voltMv / 1000f) * (ma / 1000f) * if (dual) 2f else 1f
            }
        } catch (_: Throwable) {
        }
        return powerW to tempC
    }

    fun elapsedSeconds(): Int = max(1, ((SystemClock.elapsedRealtime() - startedElapsedMs) / 1000L).toInt())

    /**
     * Thread-safe read-only telemetry slice covering the latest [windowSize] 1Hz samples
     * for the in-game floating Cockpit Sidebar sparkline (zero background cost when closed).
     */
    fun snapshotRecentTelemetry(windowSize: Int = 18): PrismLiveTelemetrySnapshot {
        val safeWindow = windowSize.coerceIn(2, 60)
        val all = points.toList()
        if (all.isEmpty()) {
            return PrismLiveTelemetrySnapshot(
                fgEngine = activeFgTag.ifBlank { "WFG" },
                fgMultiplier = configuredFgMultiplier.coerceIn(2, 4)
            )
        }
        val tail = if (all.size > safeWindow) all.subList(all.size - safeWindow, all.size) else all
        val last = tail.last()
        val estMult = if (last.fgActive && last.nativeFps > 1f) {
            (last.outputFps / last.nativeFps).roundToInt().coerceIn(2, 4)
        } else {
            configuredFgMultiplier.coerceIn(2, 4)
        }
        return PrismLiveTelemetrySnapshot(
            recentOutputFps = tail.map { it.outputFps },
            recentNativeFps = tail.map { it.nativeFps },
            currentOutputFps = last.outputFps,
            currentNativeFps = last.nativeFps,
            powerW = last.powerW,
            tempC = last.tempC,
            fgActive = last.fgActive,
            fgEngine = activeFgTag.ifBlank { "WFG" },
            fgMultiplier = estMult
        )
    }

    /**
     * Lightweight per-game avg FPS recorder: runs on session finish even for short sessions
     * (<120s) so Library cards and Bento Detail display recent FPS without waiting for a full report.
     */
    fun saveGameAvgFpsIfValid(): Int {
        val raw = points.toList()
        if (raw.isEmpty()) return 0
        val validNative = raw.map { it.nativeFps }.filter { it > 1.5f }
        val validOutput = raw.map { it.outputFps }.filter { it > 1.5f }
        if (validNative.isEmpty() && validOutput.isEmpty()) return 0
        val avgNative = if (validNative.isNotEmpty()) validNative.average().toFloat() else 0f
        val avgOutput = if (validOutput.isNotEmpty()) validOutput.average().toFloat() else avgNative
        val effective = if (activeFgSeen && avgOutput > avgNative * 1.12f) avgOutput else max(avgNative, avgOutput)
        if (effective < 1.5f) return 0
        return PrismGameFpsStore.record(context, gameTitle, effective)
    }

    fun buildSnapshot(screenshotPath: String? = null): PrismReportSnapshot {
        val raw = points.toList()
        val durationSec = elapsedSeconds()
        val validNative = raw.map { it.nativeFps }.filter { it > 1.5f }
        val validOutput = raw.map { it.outputFps }.filter { it > 1.5f }
        val avgNative = if (validNative.isNotEmpty()) validNative.average().toFloat() else 0f
        val avgOutput = if (validOutput.isNotEmpty()) validOutput.average().toFloat() else avgNative

        val low1Native = computeLow1(validNative, onePctLowsNative.toList())
        val ratio = if (avgNative > 1f) (avgOutput / avgNative).coerceIn(1f, 4f) else 1f
        val low1Output = if (activeFgSeen && avgOutput > avgNative * 1.15f) {
            min(avgOutput, low1Native * ratio)
        } else {
            computeLow1(validOutput, emptyList())
        }

        val validPowers = raw.map { it.powerW }.filter { it > 0.2f }
        val avgPower = if (validPowers.isNotEmpty()) validPowers.average().toFloat() else 0f
        val peakTemp = raw.map { it.tempC }.filter { it > 15f }.maxOrNull() ?: 0f

        val downsampled = downsample(raw, 64)
        val hasFg = activeFgSeen && (avgOutput > avgNative * 1.12f || raw.any { it.fgActive })
        val estMult = if (hasFg && avgNative > 1f) {
            (avgOutput / avgNative).roundToInt().coerceIn(2, 4)
        } else {
            configuredFgMultiplier.coerceIn(2, 4)
        }

        val backendParts = ArrayList<String>(4)
        backendParts.add(backendTag)
        if (detectedRenderer.isNotBlank()) backendParts.add(detectedRenderer)
        if (runtimeTitle.isNotBlank()) backendParts.add(runtimeTitle)
        if (hasFg) backendParts.add("$activeFgTag ${estMult}x")

        val modelLabel = buildDeviceLabel()
        val gpuClean = detectedGpu.removePrefix("(").removeSuffix(")").trim()

        return PrismReportSnapshot(
            gameTitle = gameTitle.ifBlank { "Winlator Prism" },
            deviceModel = modelLabel,
            gpuName = gpuClean,
            backendLine = backendParts.joinToString(" · "),
            screenSize = screenSize.replace("x", "×"),
            runtimeTitle = runtimeTitle,
            timestampMs = System.currentTimeMillis(),
            durationSec = durationSec,
            hasFrameGen = hasFg,
            frameGenEngine = activeFgTag,
            frameGenMultiplier = estMult,
            avgNativeFps = avgNative,
            avgOutputFps = avgOutput,
            onePctLowNative = low1Native,
            onePctLowOutput = low1Output,
            avgPowerW = avgPower,
            peakTempC = peakTemp,
            points = downsampled,
            configCode = configCode,
            screenshotPath = screenshotPath
        )
    }

    fun saveIfQualified(screenshot: Bitmap? = null) {
        saveGameAvgFpsIfValid()
        val duration = elapsedSeconds()
        if (duration < 120 || points.size < 10) return
        val savedShot = screenshot?.let { PrismReportStore.saveCachedScreenshot(context, it) }
        val snapshot = buildSnapshot(screenshotPath = savedShot)
        PrismReportStore.saveLastReport(context, snapshot)
    }

    private fun computeLow1(fpsSamples: List<Float>, hudLows: List<Float>): Float {
        if (hudLows.size >= 5) {
            val sorted = hudLows.sorted()
            return sorted[(sorted.size * 0.10f).toInt().coerceIn(0, sorted.lastIndex)]
        }
        if (fpsSamples.isEmpty()) return 0f
        val sorted = fpsSamples.sorted()
        val takeCount = max(1, ceil(sorted.size * 0.05).toInt())
        return sorted.take(takeCount).average().toFloat()
    }

    private fun downsample(src: List<PrismTelemetryPoint>, maxPoints: Int): List<PrismTelemetryPoint> {
        if (src.size <= maxPoints) return src
        val out = ArrayList<PrismTelemetryPoint>(maxPoints)
        val step = src.size.toFloat() / maxPoints
        for (i in 0 until maxPoints) {
            val from = (i * step).toInt().coerceIn(0, src.lastIndex)
            val to = (((i + 1) * step).toInt()).coerceIn(from + 1, src.size)
            val slice = src.subList(from, to)
            out.add(
                PrismTelemetryPoint(
                    elapsedSec = slice.last().elapsedSec,
                    nativeFps = slice.map { it.nativeFps }.average().toFloat(),
                    outputFps = slice.map { it.outputFps }.average().toFloat(),
                    powerW = slice.map { it.powerW }.average().toFloat(),
                    tempC = slice.maxOf { it.tempC },
                    fgActive = slice.any { it.fgActive }
                )
            )
        }
        return out
    }

    private fun buildDeviceLabel(): String {
        val brand = Build.BRAND.orEmpty().trim()
        val model = Build.MODEL.orEmpty().trim()
        if (model.isBlank()) return brand.ifBlank { "Android" }
        return if (brand.isNotBlank() && !model.startsWith(brand, ignoreCase = true)) {
            "${brand.replaceFirstChar { it.uppercase() }} $model"
        } else {
            model
        }
    }
}

object PrismReportStore {
    private fun dir(context: Context): File = File(context.cacheDir, "prism-reports").apply { mkdirs() }
    private fun jsonFile(context: Context): File = File(dir(context), "last_report.json")
    private fun shotFile(context: Context): File = File(dir(context), "last_screenshot.jpg")

    @JvmStatic
    fun hasLastReport(context: Context): Boolean = jsonFile(context).isFile

    @JvmStatic
    fun saveCachedScreenshot(context: Context, bitmap: Bitmap): String? = runCatching {
        val out = shotFile(context)
        FileOutputStream(out).use { fos ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 90, fos)
        }
        out.absolutePath
    }.getOrNull()

    @JvmStatic
    fun saveLastReport(context: Context, snapshot: PrismReportSnapshot) {
        runCatching {
            jsonFile(context).writeText(snapshot.toJson().toString(), Charsets.UTF_8)
        }
    }

    @JvmStatic
    fun loadLastReport(context: Context): PrismReportSnapshot? = runCatching {
        val file = jsonFile(context)
        if (!file.isFile) return null
        PrismReportSnapshot.fromJson(JSONObject(file.readText(Charsets.UTF_8)))
    }.getOrNull()

    @JvmStatic
    fun loadScreenshot(path: String?): Bitmap? = runCatching {
        if (path.isNullOrBlank()) null else BitmapFactory.decodeFile(path)
    }.getOrNull()
}

/**
 * Lightweight capped per-game average FPS persistence (`filesDir/prism_game_fps.json`).
 * Stores up to [MAX_ENTRIES] most recently updated titles so the Console Library and
 * Bento Detail can render e.g. `60 FPS` without requiring a >=120s full report.
 */
object PrismGameFpsStore {
    const val FILE_NAME = "prism_game_fps.json"
    const val MAX_ENTRIES = 200

    private data class FpsEntry(val fps: Int, val updatedAt: Long)

    private val lock = Any()
    private var cachedPath: String? = null
    private var cachedLastModified: Long = -1L
    private var cachedLength: Long = -1L
    private var cachedEntries: LinkedHashMap<String, FpsEntry>? = null

    private fun storeFile(context: Context): File = File(context.filesDir, FILE_NAME)

    internal fun normalizeKey(gameTitle: String?): String = gameTitle?.trim().orEmpty()

    @JvmStatic
    fun record(context: Context, gameTitle: String?, avgFps: Float): Int {
        val key = normalizeKey(gameTitle)
        if (key.isEmpty() || !avgFps.isFinite() || avgFps < 1.5f) return 0
        val file = storeFile(context.applicationContext)
        return synchronized(lock) {
            val map = loadEntriesLocked(file)
            val rounded = avgFps.roundToInt().coerceIn(1, 999)
            map[key] = FpsEntry(rounded, System.currentTimeMillis())
            trimToCap(map, MAX_ENTRIES)
            writeEntriesAtomic(file, map)
            cachedPath = file.absolutePath
            cachedLastModified = file.lastModified()
            cachedLength = file.length()
            cachedEntries = map
            rounded
        }
    }

    @JvmStatic
    fun getAvgFps(context: Context, gameTitle: String?): Int {
        val key = normalizeKey(gameTitle)
        if (key.isEmpty()) return 0
        val file = storeFile(context.applicationContext)
        return synchronized(lock) {
            loadEntriesLocked(file)[key]?.fps ?: 0
        }
    }

    @JvmStatic
    fun getAll(context: Context): Map<String, Int> {
        val file = storeFile(context.applicationContext)
        return synchronized(lock) {
            loadEntriesLocked(file).mapValues { it.value.fps }
        }
    }

    internal fun clearCacheForTest() {
        synchronized(lock) {
            cachedPath = null
            cachedLastModified = -1L
            cachedLength = -1L
            cachedEntries = null
        }
    }

    internal fun recordToFile(
        file: File,
        gameTitle: String?,
        avgFps: Float,
        nowMs: Long = System.currentTimeMillis(),
        maxEntries: Int = MAX_ENTRIES
    ): Int {
        val key = normalizeKey(gameTitle)
        if (key.isEmpty() || !avgFps.isFinite() || avgFps < 1.5f) return 0
        val map = readEntriesFromFile(file)
        val rounded = avgFps.roundToInt().coerceIn(1, 999)
        map[key] = FpsEntry(rounded, nowMs)
        trimToCap(map, maxEntries.coerceAtLeast(1))
        writeEntriesAtomic(file, map)
        return rounded
    }

    internal fun loadFromFile(file: File): Map<String, Int> =
        readEntriesFromFile(file).mapValues { it.value.fps }

    private fun loadEntriesLocked(file: File): LinkedHashMap<String, FpsEntry> {
        val mtime = if (file.isFile) file.lastModified() else -1L
        val len = if (file.isFile) file.length() else -1L
        if (cachedPath == file.absolutePath &&
            cachedEntries != null &&
            cachedLastModified == mtime &&
            cachedLength == len
        ) {
            return cachedEntries!!
        }
        val loaded = readEntriesFromFile(file)
        cachedPath = file.absolutePath
        cachedLastModified = mtime
        cachedLength = len
        cachedEntries = loaded
        return loaded
    }

    private fun readEntriesFromFile(file: File): LinkedHashMap<String, FpsEntry> {
        val out = LinkedHashMap<String, FpsEntry>()
        if (!file.isFile) return out
        runCatching {
            val root = JSONObject(file.readText(Charsets.UTF_8))
            val entriesObj = root.optJSONObject("entries") ?: root
            val keys = entriesObj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val clean = normalizeKey(key)
                if (clean.isEmpty()) continue
                val child = entriesObj.optJSONObject(key)
                val fps = child?.optInt("fps", 0) ?: entriesObj.optInt(key, 0)
                val ts = child?.optLong("ts", 0L) ?: 0L
                if (fps in 1..999) {
                    out[clean] = FpsEntry(fps, ts)
                }
            }
        }
        return out
    }

    private fun trimToCap(map: LinkedHashMap<String, FpsEntry>, cap: Int) {
        if (map.size <= cap) return
        val toRemove = map.entries
            .sortedBy { it.value.updatedAt }
            .take(map.size - cap)
            .map { it.key }
        for (k in toRemove) map.remove(k)
    }

    private fun writeEntriesAtomic(file: File, map: Map<String, FpsEntry>) {
        runCatching {
            file.parentFile?.mkdirs()
            val entriesObj = JSONObject()
            for ((k, v) in map) {
                entriesObj.put(k, JSONObject().apply {
                    put("fps", v.fps)
                    put("ts", v.updatedAt)
                })
            }
            val root = JSONObject().put("entries", entriesObj)
            val tmp = File(file.parentFile, "${file.name}.tmp")
            tmp.writeText(root.toString(), Charsets.UTF_8)
            if (!tmp.renameTo(file)) {
                file.writeText(root.toString(), Charsets.UTF_8)
                tmp.delete()
            }
        }
    }
}

/**
 * Dual-Theme Atelier Performance Report Renderer (`v2.0`):
 * - Pure Gallery White (#FFFFFF) × Brushed Champagne Bronze (#8C6D46)
 * - Leica Charcoal (#141310) × Champagne Gold (#D4BA8B)
 * Zero QR clutter, razor-sharp 1080×1380 print output.
 */
object PrismReportPosterRenderer {
    private val PURE_WHITE_PALETTE = PrismReportPalette(
        bg = 0xFFFFFFFF.toInt(),
        surface = 0xFFF7F5F0.toInt(),
        hairline = 0xFFE6E1D8.toInt(),
        ink = 0xFF1C1B18.toInt(),
        muted = 0xFF6E6A60.toInt(),
        faint = 0xFFA29D92.toInt(),
        accent = 0xFF8C6D46.toInt(),
        accentSoft = 0x188C6D46,
        accentRing = 0x458C6D46,
        accentArea = 0x1C8C6D46,
        baseline = 0xFF9C968A.toInt(),
        onAccent = 0xFFFCFBF8.toInt(),
        isDark = false
    )

    private val CHARCOAL_GOLD_PALETTE = PrismReportPalette(
        bg = 0xFF141310.toInt(),
        surface = 0xFF1E1C18.toInt(),
        hairline = 0xFF332F28.toInt(),
        ink = 0xFFF4F0E8.toInt(),
        muted = 0xFFA39D91.toInt(),
        faint = 0xFF706B60.toInt(),
        accent = 0xFFD4BA8B.toInt(),
        accentSoft = 0x22D4BA8B,
        accentRing = 0x55D4BA8B,
        accentArea = 0x24D4BA8B,
        baseline = 0xFF8C867B.toInt(),
        onAccent = 0xFF1A1610.toInt(),
        isDark = true
    )

    @JvmStatic
    fun paletteFor(theme: PrismReportTheme): PrismReportPalette = when (theme) {
        PrismReportTheme.PURE_WHITE -> PURE_WHITE_PALETTE
        PrismReportTheme.CHARCOAL_GOLD -> CHARCOAL_GOLD_PALETTE
    }

    @JvmStatic
    fun editionBadgeText(): String = if (BuildConfig.IS_LITE) "LITE" else "v2.0"

    @JvmStatic
    fun editionTitleText(): String = if (BuildConfig.IS_LITE) "Winlator Prism 5.0 Lite" else "Winlator Prism 5.0"

    @JvmOverloads
    fun renderStyleB(
        context: Context,
        report: PrismReportSnapshot,
        screenshot: Bitmap?,
        showFrameGen: Boolean,
        theme: PrismReportTheme = PrismReportTheme.PURE_WHITE
    ): Bitmap {
        val pal = paletteFor(theme)
        val w = 1080
        val h = 1380
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(pal.bg)
        val canvas = Canvas(bmp)
        canvas.drawColor(pal.bg)

        val pad = 56f
        val contentW = w - pad * 2f
        var y = 54f

        // 1. Top Masthead: Architectural Hairline "prism" + PERFORMANCE REPORT + date/duration
        drawHairlinePrismWordmark(canvas, pad, y + 4f, 174f, 48f, pal.ink, pal.accent)

        val pMetaRight = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = pal.muted
            textSize = 24f
            letterSpacing = 0.16f
            textAlign = Paint.Align.RIGHT
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        canvas.drawText("PERFORMANCE REPORT", w - pad, y + 24f, pMetaRight)

        val dateStr = SimpleDateFormat("yyyy.MM.dd", Locale.US).format(Date(report.timestampMs))
        val durStr = formatDuration(context, report.durationSec)
        val pDate = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = pal.faint
            textSize = 25f
            textAlign = Paint.Align.RIGHT
            fontFeatureSettings = "tnum"
        }
        canvas.drawText("$dateStr · $durStr", w - pad, y + 54f, pDate)

        y += 88f

        // 2. Framed 16:9 Live Capture Still
        val stillH = 492f
        val stillRect = RectF(pad, y, w - pad, y + stillH)
        val stillRadius = 30f
        canvas.save()
        val clipPath = Path().apply { addRoundRect(stillRect, stillRadius, stillRadius, Path.Direction.CW) }
        canvas.clipPath(clipPath)
        if (screenshot != null && !screenshot.isRecycled) {
            drawCenterCrop(canvas, screenshot, stillRect)
            val scrim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    0f, stillRect.bottom - 140f, 0f, stillRect.bottom,
                    Color.TRANSPARENT, 0x8A0D0C0A.toInt(), Shader.TileMode.CLAMP
                )
            }
            canvas.drawRect(stillRect, scrim)
        } else {
            val fallbackGrad = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    stillRect.left, stillRect.top, stillRect.right, stillRect.bottom,
                    intArrayOf(0xFF191714.toInt(), 0xFF2A251D.toInt(), 0xFF12110E.toInt()),
                    null, Shader.TileMode.CLAMP
                )
            }
            canvas.drawRect(stillRect, fallbackGrad)
        }
        val pStillMeta = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xCCFFFFFF.toInt()
            textSize = 25f
            textAlign = Paint.Align.RIGHT
            fontFeatureSettings = "tnum"
        }
        canvas.drawText("${report.screenSize} · $durStr", stillRect.right - 26f, stillRect.bottom - 24f, pStillMeta)
        canvas.restore()

        val pBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2f
            color = pal.hairline
        }
        canvas.drawRoundRect(stillRect, stillRadius, stillRadius, pBorder)

        y += stillH + 46f

        // 3. Game Title + Champagne Accent Engine Badge + Hardware Line
        val fgEffective = showFrameGen && report.hasFrameGen
        val badgeText = when {
            fgEffective -> "${report.frameGenEngine} ${report.frameGenMultiplier}x"
            report.hasFrameGen -> uiStr(R.string.prism_report_native_mode)
            else -> "Vulkan"
        }
        val pBadgeText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = pal.accent
            textSize = 26f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val badgePadH = 26f
        val badgeW = pBadgeText.measureText(badgeText) + badgePadH * 2f
        val badgeH = 48f
        val badgeRect = RectF(w - pad - badgeW, y - 34f, w - pad, y - 34f + badgeH)
        canvas.drawRoundRect(badgeRect, badgeH / 2f, badgeH / 2f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = pal.accentSoft })
        canvas.drawRoundRect(badgeRect, badgeH / 2f, badgeH / 2f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = 2f; color = pal.accentRing
        })
        val badgeTextY = badgeRect.centerY() - (pBadgeText.descent() + pBadgeText.ascent()) / 2f
        canvas.drawText(badgeText, badgeRect.left + badgePadH, badgeTextY, pBadgeText)

        val pTitle = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = pal.ink
            textSize = 46f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val maxTitleW = contentW - badgeW - 24f
        val titleEllipsized = ellipsize(report.gameTitle, pTitle, maxTitleW)
        canvas.drawText(titleEllipsized, pad, y + 6f, pTitle)

        val hwSubtitle = buildString {
            append(report.deviceModel)
            if (report.gpuName.isNotBlank()) append(" · ").append(report.gpuName)
        }
        val pSub = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = pal.muted
            textSize = 27f
        }
        canvas.drawText(ellipsize(hwSubtitle, pSub, contentW), pad, y + 48f, pSub)

        y += 84f

        // 4. Smooth FPS Curve Card
        val chartCardH = 310f
        val chartCard = RectF(pad, y, w - pad, y + chartCardH)
        canvas.drawRoundRect(chartCard, 28f, 28f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = pal.surface })
        canvas.drawRoundRect(chartCard, 28f, 28f, pBorder)

        val pChartLabel = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = pal.muted
            textSize = 25f
        }
        canvas.drawText(uiStr(R.string.prism_report_curve_label), chartCard.left + 32f, chartCard.top + 46f, pChartLabel)

        val curveSub = if (fgEffective) {
            uiStr(R.string.prism_report_native_baseline, report.avgNativeFps.roundToInt(), report.frameGenEngine, report.frameGenMultiplier)
        } else {
            uiStr(R.string.prism_report_native_mode)
        }
        val pChartSub = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = pal.accent
            textSize = 25f
            textAlign = Paint.Align.RIGHT
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            fontFeatureSettings = "tnum"
        }
        canvas.drawText(curveSub, chartCard.right - 32f, chartCard.top + 46f, pChartSub)

        drawFpsCurve(
            canvas = canvas,
            bounds = RectF(chartCard.left + 32f, chartCard.top + 74f, chartCard.right - 32f, chartCard.bottom - 26f),
            report = report,
            showFrameGen = fgEffective,
            pal = pal
        )

        y += chartCardH + 28f

        // 5. 4-Column Tabular Metric Strip
        val metricH = 148f
        val metricRect = RectF(pad, y, w - pad, y + metricH)
        canvas.drawRoundRect(metricRect, 28f, 28f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = pal.surface })
        canvas.drawRoundRect(metricRect, 28f, 28f, pBorder)

        val displayAvgFps = if (fgEffective) report.avgOutputFps else report.avgNativeFps
        val displayLow1 = if (fgEffective) report.onePctLowOutput else report.onePctLowNative
        val metrics = listOf(
            Triple(uiStr(R.string.prism_report_avg_fps), if (displayAvgFps > 0.5f) String.format(Locale.US, "%.1f", displayAvgFps) else "--", pal.accent),
            Triple(uiStr(R.string.prism_report_one_pct_low), if (displayLow1 > 0.5f) String.format(Locale.US, "%.0f", displayLow1) else "--", pal.ink),
            Triple(uiStr(R.string.prism_report_avg_power), if (report.avgPowerW > 0.2f) String.format(Locale.US, "%.1f W", report.avgPowerW) else "--", pal.ink),
            Triple(uiStr(R.string.prism_report_peak_temp), if (report.peakTempC > 15f) String.format(Locale.US, "%.1f°C", report.peakTempC) else "--", pal.ink)
        )
        val colW = contentW / 4f
        val pMetLbl = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = pal.muted
            textSize = 24f
            textAlign = Paint.Align.CENTER
        }
        val pMetVal = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 40f
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            fontFeatureSettings = "tnum"
        }
        metrics.forEachIndexed { idx, (label, value, colorInt) ->
            val cx = metricRect.left + colW * (idx + 0.5f)
            if (idx > 0) {
                val divX = metricRect.left + colW * idx
                canvas.drawLine(divX, metricRect.top + 32f, divX, metricRect.bottom - 32f, pBorder)
            }
            canvas.drawText(label, cx, metricRect.top + 54f, pMetLbl)
            pMetVal.color = colorInt
            canvas.drawText(value, cx, metricRect.top + 112f, pMetVal)
        }

        y += metricH + 34f

        // 6. Clean Minimalist Footer (Zero QR clutter!)
        canvas.drawLine(pad, y, w - pad, y, pBorder)
        y += 38f
        val pFooterTitle = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = pal.ink
            textSize = 26f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val pFooterSub = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = pal.muted
            textSize = 23f
        }
        canvas.drawText(editionTitleText(), pad, y + 6f, pFooterTitle)
        canvas.drawText(ellipsize(report.backendLine, pFooterSub, contentW - 150f), pad, y + 40f, pFooterSub)

        val pTagRight = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = pal.accent
            textSize = 24f
            letterSpacing = 0.14f
            textAlign = Paint.Align.RIGHT
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            fontFeatureSettings = "tnum"
        }
        canvas.drawText(editionBadgeText(), w - pad, y + 26f, pTagRight)

        return bmp
    }

    private fun drawFpsCurve(
        canvas: Canvas,
        bounds: RectF,
        report: PrismReportSnapshot,
        showFrameGen: Boolean,
        pal: PrismReportPalette
    ) {
        val labelPadL = 78f
        val labelPadB = 34f
        val plot = RectF(bounds.left + labelPadL, bounds.top + 8f, bounds.right, bounds.bottom - labelPadB)

        val samples = report.points
        val primaryVals = samples.map { if (showFrameGen) it.outputFps else it.nativeFps }
        val peak = primaryVals.maxOrNull() ?: 60f
        val (maxY, refTop, refMid) = computeFpsScale(peak)

        val pGrid = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.8f
            color = pal.hairline
            pathEffect = DashPathEffect(floatArrayOf(7f, 7f), 0f)
        }
        val pAxis = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = pal.faint
            textSize = 21f
            fontFeatureSettings = "tnum"
        }

        val yTop = plot.bottom - (refTop / maxY) * plot.height()
        val yMid = plot.bottom - (refMid / maxY) * plot.height()
        canvas.drawLine(plot.left, yTop, plot.right, yTop, pGrid)
        canvas.drawLine(plot.left, yMid, plot.right, yMid, pGrid)
        canvas.drawText(refTop.toString(), bounds.left, yTop + 7f, pAxis)
        canvas.drawText(refMid.toString(), bounds.left, yMid + 7f, pAxis)

        // Start / Mid / End timestamps
        canvas.drawText("00:00", plot.left, bounds.bottom - 2f, pAxis)
        val midStr = formatClock(report.durationSec / 2)
        val endStr = formatClock(report.durationSec)
        val pAxisMid = Paint(pAxis).apply { textAlign = Paint.Align.CENTER }
        val pAxisEnd = Paint(pAxis).apply { textAlign = Paint.Align.RIGHT }
        canvas.drawText(midStr, plot.centerX(), bounds.bottom - 2f, pAxisMid)
        canvas.drawText(endStr, plot.right, bounds.bottom - 2f, pAxisEnd)

        if (samples.size < 2) {
            val flatY = plot.bottom - (min(maxY, if (showFrameGen) report.avgOutputFps else report.avgNativeFps) / maxY) * plot.height()
            val pLine = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE; strokeWidth = 4.5f; color = pal.accent; strokeCap = Paint.Cap.ROUND
            }
            canvas.drawLine(plot.left, flatY, plot.right, flatY, pLine)
            return
        }

        val linePath = Path()
        val areaPath = Path()
        primaryVals.forEachIndexed { i, v ->
            val x = plot.left + (i.toFloat() / (primaryVals.size - 1)) * plot.width()
            val y = plot.bottom - (v.coerceIn(0f, maxY) / maxY) * plot.height()
            if (i == 0) {
                linePath.moveTo(x, y)
                areaPath.moveTo(x, plot.bottom)
                areaPath.lineTo(x, y)
            } else {
                linePath.lineTo(x, y)
                areaPath.lineTo(x, y)
            }
        }
        areaPath.lineTo(plot.right, plot.bottom)
        areaPath.close()

        canvas.drawPath(areaPath, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = pal.accentArea })

        // Dashed native baseline curve when WFG/LSFG output curve is active
        if (showFrameGen) {
            val basePath = Path()
            samples.forEachIndexed { i, pt ->
                val x = plot.left + (i.toFloat() / (samples.size - 1)) * plot.width()
                val y = plot.bottom - (pt.nativeFps.coerceIn(0f, maxY) / maxY) * plot.height()
                if (i == 0) basePath.moveTo(x, y) else basePath.lineTo(x, y)
            }
            canvas.drawPath(basePath, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 2.8f
                color = pal.baseline
                pathEffect = DashPathEffect(floatArrayOf(9f, 7f), 0f)
            })
        }

        canvas.drawPath(linePath, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 4.6f
            color = pal.accent
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        })
    }

    private fun drawHairlinePrismWordmark(
        canvas: Canvas,
        x: Float,
        y: Float,
        w: Float,
        h: Float,
        inkColor: Int,
        accentColor: Int
    ) {
        val sx = w / 132f
        val sy = h / 36f
        val letters = Path().apply {
            moveTo(x + 8f * sx, y + 31.5f * sy); lineTo(x + 8f * sx, y + 12f * sy)
            moveTo(x + 8f * sx, y + 18f * sy)
            cubicTo(x + 8f * sx, y + 12.4f * sy, x + 13f * sx, y + 10.4f * sy, x + 18f * sx, y + 10.4f * sy)
            cubicTo(x + 23.6f * sx, y + 10.4f * sy, x + 27.6f * sx, y + 14f * sy, x + 27.6f * sx, y + 19.5f * sy)
            cubicTo(x + 27.6f * sx, y + 25f * sy, x + 23.6f * sx, y + 28.2f * sy, x + 18f * sx, y + 28.2f * sy)
            cubicTo(x + 13f * sx, y + 28.2f * sy, x + 8f * sx, y + 25.5f * sy, x + 8f * sx, y + 20f * sy)

            moveTo(x + 39f * sx, y + 28.2f * sy); lineTo(x + 39f * sx, y + 11.4f * sy)
            moveTo(x + 39f * sx, y + 17.6f * sy)
            cubicTo(x + 40.6f * sx, y + 12.8f * sy, x + 44.6f * sx, y + 10.8f * sy, x + 49.6f * sx, y + 11.2f * sy)

            moveTo(x + 60f * sx, y + 28.2f * sy); lineTo(x + 60f * sx, y + 12f * sy)

            moveTo(x + 84f * sx, y + 14.2f * sy)
            cubicTo(x + 82.4f * sx, y + 11.5f * sy, x + 79f * sx, y + 10.4f * sy, x + 75.5f * sx, y + 10.8f * sy)
            cubicTo(x + 71.4f * sx, y + 11.2f * sy, x + 69.5f * sx, y + 13.5f * sy, x + 70f * sx, y + 15.9f * sy)
            cubicTo(x + 70.5f * sx, y + 18.2f * sy, x + 74f * sx, y + 18.8f * sy, x + 77.8f * sx, y + 19.4f * sy)
            cubicTo(x + 82f * sx, y + 20f * sy, x + 85f * sx, y + 21.5f * sy, x + 84.8f * sx, y + 24.4f * sy)
            cubicTo(x + 84.5f * sx, y + 27.3f * sy, x + 81f * sx, y + 28.6f * sy, x + 76.5f * sx, y + 28.4f * sy)
            cubicTo(x + 72.8f * sx, y + 28.2f * sy, x + 70.2f * sx, y + 26.8f * sy, x + 69.2f * sx, y + 24.8f * sy)

            moveTo(x + 96f * sx, y + 28.2f * sy); lineTo(x + 96f * sx, y + 11.4f * sy)
            moveTo(x + 96f * sx, y + 17f * sy)
            cubicTo(x + 97.5f * sx, y + 12.4f * sy, x + 101f * sx, y + 10.8f * sy, x + 104.5f * sx, y + 10.8f * sy)
            cubicTo(x + 108.5f * sx, y + 10.8f * sy, x + 110.8f * sx, y + 13.2f * sy, x + 111f * sx, y + 17.5f * sy)
            lineTo(x + 111f * sx, y + 28.2f * sy)
            moveTo(x + 111f * sx, y + 17f * sy)
            cubicTo(x + 112.5f * sx, y + 12.4f * sy, x + 116f * sx, y + 10.8f * sy, x + 119.5f * sx, y + 10.8f * sy)
            cubicTo(x + 123.5f * sx, y + 10.8f * sy, x + 126f * sx, y + 13.2f * sy, x + 126f * sx, y + 17.5f * sy)
            lineTo(x + 126f * sx, y + 28.2f * sy)
        }
        canvas.drawPath(letters, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.1f * ((sx + sy) * 0.5f)
            color = inkColor
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        })
        val diamond = Path().apply {
            moveTo(x + 60f * sx, y + 3.8f * sy)
            lineTo(x + 62.8f * sx, y + 6.7f * sy)
            lineTo(x + 60f * sx, y + 9.6f * sy)
            lineTo(x + 57.2f * sx, y + 6.7f * sy)
            close()
        }
        canvas.drawPath(diamond, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accentColor })
    }

    private fun drawCenterCrop(canvas: Canvas, src: Bitmap, dst: RectF) {
        val srcRatio = src.width.toFloat() / max(1, src.height)
        val dstRatio = dst.width() / max(1f, dst.height())
        val srcRect = if (srcRatio > dstRatio) {
            val cropW = (src.height * dstRatio).toInt()
            val left = (src.width - cropW) / 2
            Rect(left, 0, left + cropW, src.height)
        } else {
            val cropH = (src.width / dstRatio).toInt()
            val top = (src.height - cropH) / 2
            Rect(0, top, src.width, top + cropH)
        }
        canvas.drawBitmap(src, srcRect, dst, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
    }

    private fun ellipsize(text: String, paint: Paint, maxWidth: Float): String {
        if (paint.measureText(text) <= maxWidth) return text
        var end = text.length
        while (end > 1 && paint.measureText(text.substring(0, end) + "…") > maxWidth) end--
        return text.substring(0, end) + "…"
    }

    fun formatDuration(context: Context, sec: Int): String =
        if (sec >= 60) context.getString(R.string.prism_report_duration_min, max(1, (sec + 30) / 60))
        else context.getString(R.string.prism_report_duration_sec, max(1, sec))

    fun formatClock(sec: Int): String {
        val m = max(0, sec) / 60
        val s = max(0, sec) % 60
        return String.format(Locale.US, "%02d:%02d", m, s)
    }
}

internal fun computeFpsScale(peak: Float): Triple<Float, Int, Int> {
    if (peak <= 36f) return Triple(40f, 30, 15)
    if (peak <= 66f) return Triple(68f, 60, 30)
    if (peak <= 125f) return Triple(130f, 120, 60)
    if (peak <= 180f) return Triple(190f, 180, 90)
    if (peak <= 260f) return Triple(260f, 240, 120)
    val step = if (peak > 800f) 200 else 100
    val refTop = (ceil((peak * 1.08f) / step).toInt() * step).coerceAtLeast(300)
    return Triple(refTop * 1.05f, refTop, refTop / 2)
}

object PrismReportExporter {
    fun saveToGallery(context: Context, bitmap: Bitmap, gameTitle: String): Uri? {
        val safeName = gameTitle.replace(Regex("""[^\p{L}\p{N}_-]+"""), "_").take(28).ifBlank { "Session" }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val fileName = "Prism_${safeName}_${stamp}.png"
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                    put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                    put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/WinlatorPrism")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return null
                resolver.openOutputStream(uri)?.use { out ->
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                }
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                uri
            } else {
                val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "WinlatorPrism")
                dir.mkdirs()
                val file = File(dir, fileName)
                FileOutputStream(file).use { out -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, out) }
                Uri.fromFile(file)
            }
        }.getOrNull()
    }

    fun prepareShareUri(context: Context, bitmap: Bitmap): Uri? = runCatching {
        val dir = File(context.cacheDir, "prism-reports").apply { mkdirs() }
        val file = File(dir, "share_prism_report.png")
        FileOutputStream(file).use { out -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, out) }
        FileProvider.getUriForFile(context, "${context.packageName}.tileprovider", file)
    }.getOrNull()

    fun launchShareIntent(context: Context, uri: Uri, gameTitle: String) {
        runCatching {
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_TEXT, "$gameTitle · Winlator Prism 5.0")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(intent, uiStr(R.string.prism_report_share)))
        }
    }

    fun sharePoster(context: Context, bitmap: Bitmap, gameTitle: String) {
        val uri = prepareShareUri(context, bitmap) ?: return
        launchShareIntent(context, uri, gameTitle)
    }
}
