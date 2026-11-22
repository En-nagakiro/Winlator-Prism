package com.winlator.cmod.widget;

import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.BatteryManager;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.Process;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

import com.winlator.cmod.R;
import com.winlator.cmod.XServerDisplayActivity;
import com.winlator.cmod.container.Container;
import com.winlator.cmod.core.CPUStatus;
import com.winlator.cmod.core.GPUInformation;
import com.winlator.cmod.widget.gpu.KgslLoadFallback;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;

public class WinlatorHUD extends View {
    public static final String PREFS = "winlator_hud";
    private static final String KEY_X = "hud_x";
    private static final String KEY_Y = "hud_y";
    private static final String KEY_VIS = "hud_vis";
    public static final String KEY_SHOW = "hud_show";
    private static final String KEY_SHOW_V2 = "hud_show_v2";
    private static final String KEY_SHOW_V3 = "hud_show_v3";
    private static final String KEY_SCALE = "hud_scale";
    private static final String KEY_ALPHA = "hud_alpha_int";
    private static final String KEY_VERT = "hud_vertical";
    public static final String KEY_DUAL_CELL = "hud_dual_cell_correction";

    public static final int SHOW_FPS = 1;
    public static final int SHOW_GPU_USAGE = 1 << 1;
    public static final int SHOW_CPU_USAGE = 1 << 2;
    public static final int SHOW_POWER = 1 << 3;
    public static final int SHOW_RENDERER = 1 << 5;
    public static final int SHOW_RAM = 1 << 6;
    public static final int SHOW_GPU_NAME = 1 << 7;
    public static final int SHOW_CPU_TEMP = 1 << 8;
    public static final int SHOW_BATTERY_TEMP = 1 << 9;
    public static final int SHOW_CHARGE_STATE = 1 << 10;
    public static final int SHOW_GRAPH = 1 << 11;
    public static final int SHOW_BADGE = 1 << 12;

    public static final int SHOW_GPU = SHOW_GPU_USAGE;
    public static final int SHOW_CPU = SHOW_CPU_USAGE;
    public static final int SHOW_BATT = SHOW_POWER;

    private static final int LEGACY_SHOW_DEFAULT = 0x6F;
    private static final int SHOW_DEFAULT = SHOW_FPS | SHOW_GPU_USAGE | SHOW_CPU_USAGE
            | SHOW_POWER | SHOW_RENDERER | SHOW_RAM | SHOW_GPU_NAME | SHOW_CPU_TEMP
            | SHOW_BATTERY_TEMP | SHOW_CHARGE_STATE | SHOW_GRAPH | SHOW_BADGE;

    private static final int C_BG = Color.argb(212, 0x13, 0x12, 0x0F);
    private static final int C_BORDER = Color.argb(128, 0xD4, 0xBA, 0x8B);
    private static final int C_BADGE_BG = Color.argb(200, 0x29, 0x24, 0x1B);
    private static final int C_BADGE_FG = Color.rgb(0xD4, 0xBA, 0x8B);
    private static final int C_LSFG_BG = Color.argb(190, 0x14, 0x35, 0x26);
    private static final int C_LSFG_FG = Color.rgb(0x4A, 0xDE, 0x80);
    private static final int C_GRAPH_BG = Color.argb(178, 0x1C, 0x1A, 0x16);
    private static final int C_GRAPH_GRID60 = Color.argb(86, 0x4A, 0xDE, 0x80);
    private static final int C_GRAPH_GRID30 = Color.argb(86, 0xFB, 0xBF, 0x24);
    private static final int C_WHITE = Color.rgb(0xF3, 0xEF, 0xE7);
    private static final int C_MUTED = Color.rgb(0x9E, 0x98, 0x8C);
    private static final int C_GPU_NAME = Color.rgb(0xE8, 0xD5, 0xB0);
    private static final int C_GPU_USAGE = Color.rgb(0xC9, 0xA8, 0xF5);
    private static final int C_CPU = Color.rgb(0x93, 0xC5, 0xFD);
    private static final int C_BATT = Color.rgb(0xFB, 0x92, 0x3C);
    private static final int C_CHG = Color.rgb(0x4A, 0xDE, 0x80);
    private static final int C_TEMP = Color.rgb(0xFB, 0x71, 0x85);
    private static final int C_FPS = Color.rgb(0x4A, 0xDE, 0x80);
    private static final int C_FPS_FG = Color.rgb(0x00, 0xE6, 0x76);
    private static final int C_REND = Color.rgb(0xE8, 0xD5, 0xB0);
    private static final int C_RAM = Color.rgb(0x86, 0xEF, 0xAC);
    private static final int C_SEP = Color.rgb(0x4A, 0x45, 0x3C);
    private static final int C_WARN = Color.rgb(0xFB, 0xBF, 0x24);
    private static final int C_HOT = Color.rgb(0xF8, 0x71, 0x71);

    private static final int TEXT_FLAGS = Paint.ANTI_ALIAS_FLAG
            | Paint.SUBPIXEL_TEXT_FLAG | Paint.LINEAR_TEXT_FLAG;
    private static final long STATS_INTERVAL_MS = 1500L;
    private static final long BATT_REGISTER_INTERVAL_NS = 5_000_000_000L;
    private static final float DRAG_THRESH = 10f;

    private static final String[] GPU_STATIC_PATHS = {
            "/sys/class/kgsl/kgsl-3d0/gpubusy",
            "/sys/class/kgsl/kgsl-3d0/gpu_busy_percentage",
            "/sys/class/kgsl/kgsl-3d0/devfreq/gpu_load",
            "/sys/class/misc/mali0/device/utilisation",
            "/sys/class/misc/mali0/device/utilization",
            "/sys/class/misc/mali0/device/gpuinfo",
            "/sys/devices/platform/mali/utilization",
            "/sys/kernel/gpu/gpu_busy",
            "/sys/devices/platform/gpusysfs/gpu_busy",
            "/sys/class/misc/pvrsrvkm/device/utilisation",
            "/sys/class/pvr/utilisation",
            "/sys/class/pvr/gpu_utilisation",
            "/sys/class/drm/card0/device/gpu_busy_percent",
            "/sys/class/devfreq/gpu/load",
            "/sys/kernel/ged/hal/gpu_utilization",
            "/sys/module/ged/parameters/gpu_loading",
            "/proc/mtk_mali/utilization"
    };

    private static final String[] GPU_USAGE_FILES = {
            "gpu_busy_percentage", "gpu_busy_percent", "gpu_load", "utilisation",
            "utilization", "load", "gpu_busy", "gpuinfo"
    };

    private static final String[] GPU_NODE_TOKENS = {
            "gpu", "mali", "g3d", "kgsl", "panfrost", "pvr", "powervr", "xclipse", "sgpu"
    };

    private static final String[] CURRENT_CHANNELS = {
            "/sys/class/power_supply/battery/current_now",
            "/sys/class/power_supply/bms/current_now",
            "/sys/class/power_supply/main/current_now"
    };

    private static final String[] VOLTAGE_CHANNELS = {
            "/sys/class/power_supply/battery/voltage_now",
            "/sys/class/power_supply/bms/voltage_now",
            "/sys/class/power_supply/main/voltage_now"
    };

    private static final String[] POWER_CHANNELS = {
            "/sys/class/power_supply/battery/power_now",
            "/sys/class/power_supply/bms/power_now",
            "/sys/class/power_supply/main/power_now"
    };

    private float TS, TSR, PAD, CORNER, DENSITY;
    private float GRAPH_H, CARD_MIN_W;

    private final Paint pBg = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pBorder = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pBadgeBg = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pBadgeText = new Paint(TEXT_FLAGS);
    private final Paint pGraphBg = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pGraphGrid = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pGraphLine = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pGraphFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pGraphLabel = new Paint(TEXT_FLAGS);
    private final Paint pDynVal = new Paint(TEXT_FLAGS);
    private final Paint pMuted = new Paint(TEXT_FLAGS);
    private final Paint pVal = new Paint(TEXT_FLAGS);
    private final Paint pGpuName = new Paint(TEXT_FLAGS);
    private final Paint pGpuUsage = new Paint(TEXT_FLAGS);
    private final Paint pCpu = new Paint(TEXT_FLAGS);
    private final Paint pBat = new Paint(TEXT_FLAGS);
    private final Paint pTmp = new Paint(TEXT_FLAGS);
    private final Paint pFps = new Paint(TEXT_FLAGS);
    private final Paint pRend = new Paint(TEXT_FLAGS);
    private final Paint pRam = new Paint(TEXT_FLAGS);
    private final Paint pSep = new Paint(TEXT_FLAGS);
    private final Paint pChg = new Paint(TEXT_FLAGS);
    private final RectF bgRect = new RectF();
    private final RectF pillRect = new RectF();
    private final RectF graphRect = new RectF();
    private final Path graphPath = new Path();
    private final Path graphFillPath = new Path();

    private String lblRam = "RAM ", lblPwr = "PWR ", lblBat = "BAT ", lblChg = "CHG", lblBadge = "PRISM";
    private float wLabelGpu, wLabelCpu, wLabelRam, wLabelPwr, wLabelTmp, wLabelFps, wSep;
    private float wVal100pct, wValCpuTemp, wValFps, wValWatt, wValTemp, wChg, wChgStandalone;
    private float wInnerSpace;

    private volatile String strGpu = "N/A", strCpuUsage = "N/A", strCpuTemp = "";
    private volatile String strRam = "N/A", strPwr = "N/A", strTmp = "", strFps = "0";
    private volatile String strRend = "Vulkan", gpuNameLabel = "";
    private volatile String strOnePctLow = "--", strFrameTime = "--ms";

    private static final int FT_RING_SIZE = 120;
    private static final int GRAPH_POINTS = 60;
    private final Object ftLock = new Object();
    private final float[] ftRing = new float[FT_RING_SIZE];
    private int ftHead = 0;
    private int ftCount = 0;
    private long lastFrameEventNs = 0L;
    private final float[] graphSamples = new float[GRAPH_POINTS];
    private int graphCount = 0;
    private float snapFrameTimeMs = 0f;
    private float snapOnePctLow = 0f;

    private volatile float wDynGpu, wDynCpuUsage, wDynCpuTemp, wDynRam, wDynPwr;
    private volatile float wDynTmp, wDynFps, wDynRend, wDynGpuName;

    private int lastBgAlpha = -1;
    private volatile int showMask = SHOW_DEFAULT;
    private float hudAlpha = 1f;
    private volatile boolean userEnabled = false;
    private volatile boolean rendererActive = false;
    private boolean vertical = true;

    private final SharedPreferences prefs;
    private final Handler uiHandler = new Handler(Looper.getMainLooper());
    private final SharedPreferences.OnSharedPreferenceChangeListener prefListener =
            (sharedPreferences, key) -> {
                if (!KEY_SHOW.equals(key)) return;
                uiHandler.post(() -> {
                    // Read the latest value: several toggles may change before this runs.
                    int newMask = sharedPreferences.getInt(KEY_SHOW, SHOW_DEFAULT);
                    if (showMask == newMask) return;
                    showMask = newMask;
                    if ((newMask & SHOW_GPU_USAGE) == 0) stopGpuSampling();
                    requestRelayout();
                });
            };

    private final AtomicInteger frameAccum = new AtomicInteger(0);
    private long lastFpsNs = 0;
    private float snapFps = 0;
    private String generatedFpsText = "";
    private final Paint pGenerated = new Paint(TEXT_FLAGS);
    private VulkanRendererControls frameGenerationSource = null;
    private long lastGeneratedFrames = 0;
    public interface TelemetryListener {
        void onSample(float nativeFps, float outputFps, float onePctLow, float powerW, float tempC,
                      boolean fgActive, String fgTag, String gpuName, String rendererName);
    }

    private volatile TelemetryListener telemetryListener = null;

    public void setTelemetryListener(TelemetryListener listener) {
        this.telemetryListener = listener;
    }

    private boolean generatedCounterPrimed = false;
    private boolean frameGenerationActive = false;
    private String frameGenTag = "WFG";

    private int snapGpu = -1, snapCpu = -1, snapCpuTemp = -1, snapMw = -1;
    private int snapTmp = -1, snapPct = -1, snapRam = -1;
    private volatile boolean snapCharging = false;

    private volatile String rendererLabel = "Vulkan";
    private boolean isNative = false;
    private boolean mesaRendererActive = false;

    private float touchX, touchY, startX, startY;
    private boolean dragging = false;
    private long touchDownMs = 0;
    private boolean redrawScheduled = false;

    private HandlerThread statsThread = null;
    private Handler statsHandler = null;
    private final Runnable statsRunnable = this::doStats;

    private final BatteryManager batteryManager;
    private final IntentFilter batteryIntentFilter = new IntentFilter(Intent.ACTION_BATTERY_CHANGED);
    private Intent cachedBatteryIntent = null;
    private long lastBatteryRegisterNs = 0;

    private String[] gpuPaths = new String[0];
    private boolean gpuUnavailable;
    private int gpuConsecutiveFailures;
    private Long lastMaliGpuInfoMs;
    private long lastMaliGpuInfoWallMs;
    private boolean battFailed = false;

    private final Runnable redrawRunnable = () -> {
        redrawScheduled = false;
        try {
            snapshot();
            invalidate();
        } catch (Exception ignored) {}
        if (getVisibility() == VISIBLE) scheduleRedraw();
    };

    public WinlatorHUD(Context context) {
        this(context, null);
    }

    public WinlatorHUD(Context context, AttributeSet attrs) {
        super(context, attrs);
        prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        batteryManager = (BatteryManager) context.getSystemService(Context.BATTERY_SERVICE);

        float density = context.getResources().getDisplayMetrics().density;
        DENSITY = density;
        TS = 12f * density;
        TSR = 10.5f * density;
        PAD = 7f * density;
        CORNER = 8f * density;
        GRAPH_H = 40f * density;
        CARD_MIN_W = 248f * density;

        lblRam = safeStr(context, R.string.prism_hud_label_ram, "RAM") + " ";
        lblPwr = safeStr(context, R.string.prism_hud_label_pwr, "PWR") + " ";
        lblBat = safeStr(context, R.string.prism_hud_label_bat, "BAT") + " ";
        lblChg = safeStr(context, R.string.prism_hud_label_chg, "CHG");
        lblBadge = safeStr(context, R.string.prism_hud_badge_text, "PRISM");

        initPaints(density);
        detectGpuPathsOnce();
        detectGpuNameOnce();
        setPivotX(0f);
        setPivotY(0f);
        loadPrefs();
        refreshBackendRenderer(false);
        setLayerType(LAYER_TYPE_HARDWARE, null);
    }

    private static String safeStr(Context context, int resId, String fallback) {
        try {
            String s = context.getString(resId);
            return (s != null && !s.isEmpty()) ? s : fallback;
        } catch (Throwable ignored) {
            return fallback;
        }
    }

    private void initPaints(float density) {
        Typeface mono = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD);
        Typeface sansBold = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD);
        pBg.setStyle(Paint.Style.FILL);
        pBg.setColor(C_BG);

        pBorder.setStyle(Paint.Style.STROKE);
        pBorder.setStrokeWidth(Math.max(1f, density));
        pBorder.setColor(C_BORDER);

        pBadgeBg.setStyle(Paint.Style.FILL);
        pBadgeText.setTextSize(9.5f * density);
        pBadgeText.setTypeface(sansBold);

        pGraphBg.setStyle(Paint.Style.FILL);
        pGraphBg.setColor(C_GRAPH_BG);
        pGraphGrid.setStyle(Paint.Style.STROKE);
        pGraphGrid.setStrokeWidth(Math.max(1f, 0.75f * density));
        pGraphLine.setStyle(Paint.Style.STROKE);
        pGraphLine.setStrokeWidth(Math.max(1.5f, 1.6f * density));
        pGraphLine.setStrokeCap(Paint.Cap.ROUND);
        pGraphLine.setStrokeJoin(Paint.Join.ROUND);
        pGraphFill.setStyle(Paint.Style.FILL);
        pGraphLabel.setTextSize(8.5f * density);
        pGraphLabel.setTypeface(mono);
        pGraphLabel.setColor(C_MUTED);

        pDynVal.setTextSize(TS); pDynVal.setTypeface(mono); pDynVal.setColor(C_WHITE);
        pMuted.setTextSize(TSR); pMuted.setTypeface(mono); pMuted.setColor(C_MUTED);

        pVal.setTextSize(TS); pVal.setTypeface(mono); pVal.setColor(C_WHITE);
        pGpuName.setTextSize(TSR); pGpuName.setTypeface(mono); pGpuName.setColor(C_GPU_NAME);
        pGpuUsage.setTextSize(TS); pGpuUsage.setTypeface(mono); pGpuUsage.setColor(C_GPU_USAGE);
        pCpu.setTextSize(TS); pCpu.setTypeface(mono); pCpu.setColor(C_CPU);
        pBat.setTextSize(TS); pBat.setTypeface(sansBold); pBat.setColor(C_BATT);
        pTmp.setTextSize(TS); pTmp.setTypeface(sansBold); pTmp.setColor(C_TEMP);
        pFps.setTextSize(TS); pFps.setTypeface(mono); pFps.setColor(C_FPS);
        pRend.setTextSize(TSR); pRend.setTypeface(mono); pRend.setColor(C_REND);
        pRam.setTextSize(TS); pRam.setTypeface(sansBold); pRam.setColor(C_RAM);
        pSep.setTextSize(TS); pSep.setTypeface(mono); pSep.setColor(C_SEP);
        pChg.setTextSize(TSR); pChg.setTypeface(sansBold); pChg.setColor(C_CHG);

        wLabelGpu = pGpuUsage.measureText("GPU ");
        wLabelCpu = pCpu.measureText("CPU ");
        wLabelRam = pRam.measureText(lblRam);
        wLabelPwr = pBat.measureText(lblPwr);
        wLabelTmp = pTmp.measureText(lblBat);
        wLabelFps = pFps.measureText("FPS ");
        wSep = pSep.measureText(" | ");
        wInnerSpace = pVal.measureText(" ");

        wVal100pct = pVal.measureText("100%");
        wValCpuTemp = pVal.measureText("150°C");
        wValFps = pVal.measureText("999 1%L 999") + 4f * density;
        wValWatt = pVal.measureText("99.9W");
        wValTemp = pVal.measureText("150°C");
        wChg = pChg.measureText(" " + lblChg);
        wChgStandalone = pChg.measureText(lblChg);

        wDynGpu = pVal.measureText(strGpu);
        wDynCpuUsage = pVal.measureText(strCpuUsage);
        wDynCpuTemp = pVal.measureText(strCpuTemp);
        wDynRam = pVal.measureText(strRam);
        wDynPwr = pVal.measureText(strPwr);
        wDynTmp = pVal.measureText(strTmp);
        wDynFps = pVal.measureText(strFps);
        wDynRend = pRend.measureText(strRend);
        wDynGpuName = 0f;
    }

    private void detectGpuNameOnce() {
        try {
            String name = sanitizeGpuName(GPUInformation.getRenderer(null, getContext()));
            if (isUsefulGpuName(name)) {
                gpuNameLabel = name;
                wDynGpuName = pGpuName.measureText(gpuNameLabel);
            }
        } catch (Throwable ignored) {}
    }

    private String sanitizeGpuName(String name) {
        if (name == null) return "";
        return name.trim().replaceFirst("(?i)^wrapper\\s*[:\\-]?\\s*", "").trim();
    }

    private boolean isUsefulGpuName(String name) {
        if (name == null) return false;
        String value = name.trim();
        if (value.isEmpty()) return false;
        String lower = value.toLowerCase(Locale.US);
        return !"unknown".equals(lower) && !"device".equals(lower) && !"n/a".equals(lower);
    }

    private String resolveBackendRenderer() {
        try {
            Context context = getContext();
            if (context instanceof XServerDisplayActivity) {
                XServerDisplayActivity activity = (XServerDisplayActivity) context;
                XServerRendererView view = activity.getXServerView();

                if (view != null) return activity.getHudGraphicsFallback();
            }
        } catch (Throwable ignored) {}
        return "Vulkan";
    }

    private String readShortcutExtra(String path, String key) {
        if (path == null || path.isEmpty()) return null;
        File file = new File(path);
        if (!file.isFile()) return null;

        try (BufferedReader reader = new BufferedReader(new FileReader(file))) {
            boolean inExtraData = false;
            String line;
            while ((line = reader.readLine()) != null) {
                line = line.trim();
                if (line.startsWith("[") && line.endsWith("]")) {
                    inExtraData = "[Extra Data]".equals(line);
                    continue;
                }
                if (!inExtraData) continue;
                String prefix = key + "=";
                if (line.startsWith(prefix)) return line.substring(prefix.length()).trim();
            }
        } catch (Exception ignored) {}
        return null;
    }
    private void refreshBackendRenderer(boolean relayout) {
        if (mesaRendererActive) return;
        rendererLabel = resolveBackendRenderer();
        strRend = rendererLabel;
        wDynRend = pRend.measureText(strRend);
        if (relayout) requestRelayout();
    }

    private void detectGpuPathsOnce() {
        LinkedHashSet<String> found = new LinkedHashSet<>();
        for (String path : GPU_STATIC_PATHS) {
            try {
                if (new File(path).canRead()) found.add(path);
            } catch (Exception ignored) {}
        }

        scanGpuNodesOnce(new File("/sys/class/devfreq"), found);
        scanGpuNodesOnce(new File("/sys/devices/virtual/devfreq"), found);
        scanPlatformGpuNodesOnce(new File("/sys/devices/platform"), found);

        gpuPaths = found.toArray(new String[0]);
        gpuUnavailable = gpuPaths.length == 0;
    }

    private void scanGpuNodesOnce(File root, LinkedHashSet<String> found) {
        try {
            if (!root.isDirectory()) return;
            File[] nodes = root.listFiles(File::isDirectory);
            if (nodes == null) return;
            for (File node : nodes) {
                if (!looksLikeGpuNode(node.getPath())) continue;
                addGpuUsageFiles(node, found);
            }
        } catch (Exception ignored) {}
    }

    private void scanPlatformGpuNodesOnce(File root, LinkedHashSet<String> found) {
        try {
            if (!root.isDirectory()) return;
            File[] nodes = root.listFiles(File::isDirectory);
            if (nodes == null) return;
            for (File node : nodes) {
                if (!looksLikeGpuNode(node.getName())) continue;
                addGpuUsageFiles(node, found);
            }
        } catch (Exception ignored) {}
    }

    private void addGpuUsageFiles(File node, LinkedHashSet<String> found) {
        for (String fileName : GPU_USAGE_FILES) {
            File candidate = new File(node, fileName);
            if (candidate.canRead()) found.add(candidate.getPath());
        }
    }

    private boolean looksLikeGpuNode(String path) {
        String lower = path.toLowerCase(Locale.US);
        for (String token : GPU_NODE_TOKENS) {
            if (lower.contains(token)) return true;
        }
        return false;
    }

    private void recordFrameBatch(int count) {
        if (count <= 0) return;
        long now = System.nanoTime();
        synchronized (ftLock) {
            if (lastFrameEventNs != 0L) {
                long deltaNs = now - lastFrameEventNs;
                if (deltaNs > 200_000L && deltaNs < 5_000_000_000L) {
                    float perFrameMs = (deltaNs / 1_000_000f) / count;
                    perFrameMs = Math.max(1.0f, Math.min(200.0f, perFrameMs));
                    int samplesToPush = Math.min(count, 8);
                    for (int i = 0; i < samplesToPush; i++) {
                        ftRing[ftHead] = perFrameMs;
                        ftHead = (ftHead + 1) % FT_RING_SIZE;
                        if (ftCount < FT_RING_SIZE) ftCount++;
                    }
                }
            }
            lastFrameEventNs = now;
        }
    }

    public void onFrame() {
        if (!rendererActive && !userEnabled) return;
        frameAccum.incrementAndGet();
        recordFrameBatch(1);
    }

    public void onNativeFrames(long count) {
        if (userEnabled && count > 0) {
            int clamped = (int) Math.min(count, Integer.MAX_VALUE);
            frameAccum.addAndGet(clamped);
            recordFrameBatch(clamped);
        }
    }

    public void update() {
        onFrame();
    }

    public void setIsNative(boolean n) {
        isNative = n;
        if (!mesaRendererActive) uiHandler.post(() -> refreshBackendRenderer(true));
    }

    private void doStats() {
        try {
            readStats();
        } catch (Exception ignored) {}

        if (userEnabled && statsHandler != null) {
            statsHandler.postDelayed(statsRunnable, STATS_INTERVAL_MS);
        }
        uiHandler.post(this::invalidate);
    }

    private void readStats() {
        int mask = showMask;
        if ((mask & SHOW_GPU_USAGE) != 0 && userEnabled && isShown()) readGpu();
        else KgslLoadFallback.stop();
        if ((mask & (SHOW_CPU_USAGE | SHOW_CPU_TEMP)) != 0) readCpu();
        if ((mask & SHOW_RAM) != 0) readRam();
        if ((mask & (SHOW_POWER | SHOW_BATTERY_TEMP | SHOW_CHARGE_STATE)) != 0) readBattery();
    }

    private void readGpu() {
        int value = -1;
        boolean fromSysfs = false;
        if (!gpuUnavailable) {
            for (String path : gpuPaths) {
                value = readGpuSample(path);
                if (value >= 0) break;
            }
            fromSysfs = value >= 0;
            if (fromSysfs) gpuConsecutiveFailures = 0;
            else if (++gpuConsecutiveFailures >= 3) gpuUnavailable = true;
        }
        if (fromSysfs) KgslLoadFallback.stop();
        else {
            Integer fallback = KgslLoadFallback.busyPercent();
            if (fallback != null) value = fallback;
        }

        if (value >= 0) {
            if (value != snapGpu) {
                snapGpu = value;
                strGpu = value + "%";
                wDynGpu = pVal.measureText(strGpu);
            }
            return;
        }

        snapGpu = -1;
        strGpu = "N/A";
        wDynGpu = pVal.measureText(strGpu);
    }

    private int readGpuSample(String path) {
        try {
            if (path.endsWith("/gpubusy")) {
                String line = readFirstLine(path);
                if (line == null) return -1;
                String[] parts = line.trim().split("\\s+");
                if (parts.length < 2) return -1;
                long busy = Long.parseLong(parts[0]);
                long total = Long.parseLong(parts[1]);
                return total > 0L ? clampPercent((int) ((busy * 100L) / total)) : -1;
            }

            if (path.endsWith("/gpuinfo")) {
                String line = readFirstLine(path);
                if (line == null) return -1;
                String[] parts = line.trim().split("\\s+");
                long gpuMs = Long.parseLong(parts[parts.length - 1]);
                long nowMs = SystemClock.elapsedRealtime();
                Long oldGpuMs = lastMaliGpuInfoMs;
                long oldWallMs = lastMaliGpuInfoWallMs;
                lastMaliGpuInfoMs = gpuMs;
                lastMaliGpuInfoWallMs = nowMs;
                if (oldGpuMs == null || oldWallMs <= 0L) return -1;
                long wallDelta = nowMs - oldWallMs;
                long gpuDelta = Math.max(0L, gpuMs - oldGpuMs);
                return wallDelta > 0L
                        ? clampPercent((int) ((gpuDelta * 100L) / wallDelta)) : -1;
            }

            if (path.endsWith("/proc/mtk_mali/utilization")) {
                try (BufferedReader reader = new BufferedReader(new FileReader(path))) {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        int idx = line.indexOf("ACTIVE=");
                        if (idx < 0) continue;
                        int start = idx + 7;
                        int end = line.indexOf(' ', start);
                        String token = end > start
                                ? line.substring(start, end) : line.substring(start);
                        token = token.replaceAll("[^0-9]", "");
                        if (!token.isEmpty()) {
                            return clampPercent(Integer.parseInt(token));
                        }
                    }
                }
                return -1;
            }

            return readPercent(path);
        } catch (Exception ignored) {
            return -1;
        }
    }

    private int readPercent(String path) {
        String line = readFirstLine(path);
        if (line == null) return -1;
        for (String token : line.trim().split("\\s+")) {
            String digits = token.replaceAll("[^0-9]", "");
            if (!digits.isEmpty()) {
                try {
                    return clampPercent(Integer.parseInt(digits));
                } catch (Exception ignored) {
                    return -1;
                }
            }
        }
        return -1;
    }

    private String readFirstLine(String path) {
        try (BufferedReader reader = new BufferedReader(new FileReader(path))) {
            return reader.readLine();
        } catch (Exception ignored) {
            return null;
        }
    }

    private int clampPercent(int value) {
        return Math.max(0, Math.min(100, value));
    }

    private void readCpu() {
        int usage = CPUStatus.getCpuUsagePercent();
        int temp = CPUStatus.getCpuTempC();
        if (usage == snapCpu && temp == snapCpuTemp) return;

        snapCpu = usage;
        snapCpuTemp = temp;
        strCpuUsage = usage >= 0 ? usage + "%" : "N/A";
        strCpuTemp = temp > 0 ? temp + "°C" : "N/A";
        wDynCpuUsage = pVal.measureText(strCpuUsage);
        wDynCpuTemp = pVal.measureText(strCpuTemp);
    }

    private void readRam() {
        try (BufferedReader reader = new BufferedReader(new FileReader("/proc/meminfo"))) {
            long total = -1;
            long avail = -1;
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.startsWith("MemTotal:")) {
                    total = parseMeminfoKb(line);
                } else if (line.startsWith("MemAvailable:")) {
                    avail = parseMeminfoKb(line);
                    break;
                }
            }

            int value = (total > 0 && avail >= 0)
                    ? (int) (100L * (total - avail) / total) : -1;
            if (value != snapRam) {
                snapRam = value;
                strRam = value >= 0 ? value + "%" : "N/A";
                wDynRam = pVal.measureText(strRam);
            }
        } catch (Exception e) {
            if (snapRam != -1) {
                snapRam = -1;
                strRam = "N/A";
                wDynRam = pVal.measureText(strRam);
            }
        }
    }

    private long parseMeminfoKb(String line) {
        try {
            return Long.parseLong(line.trim().split("\\s+")[1]);
        } catch (Exception e) {
            return -1;
        }
    }

    private void readBattery() {
        if (battFailed) return;

        try {
            long now = System.nanoTime();
            if (cachedBatteryIntent == null
                    || now - lastBatteryRegisterNs >= BATT_REGISTER_INTERVAL_NS) {
                cachedBatteryIntent = getContext().registerReceiver(null, batteryIntentFilter);
                lastBatteryRegisterNs = now;
            }

            Intent batt = cachedBatteryIntent;
            if (batt == null) return;

            int rawTemp = batt.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0);
            int tempC = rawTemp > 0 ? Math.round(rawTemp / 10f) : -1;
            if (tempC != snapTmp) {
                snapTmp = tempC;
                strTmp = tempC > 0 ? tempC + "°C" : "N/A";
                wDynTmp = pVal.measureText(strTmp);
            }

            snapPct = batt.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
            int status = batt.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
            boolean charging = status == BatteryManager.BATTERY_STATUS_CHARGING
                    || status == BatteryManager.BATTERY_STATUS_FULL;

            int voltageMv = batt.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0);
            if (voltageMv <= 0) {
                long voltageUv = readFirstSysFsLong(VOLTAGE_CHANNELS);
                if (voltageUv != 0L) {
                    voltageMv = (int) (Math.abs(voltageUv) / 1000L);
                }
            }

            float amps = getBatteryCurrentAmps();
            float watts = (amps > 0f && voltageMv > 0)
                    ? (voltageMv / 1000f) * amps : -1f;

            if (watts <= 0f) {
                long powerUw = readFirstSysFsLong(POWER_CHANNELS);
                if (powerUw != 0L) watts = Math.abs(powerUw) / 1_000_000f;
            }

            if (watts > 0f && prefs.getBoolean(KEY_DUAL_CELL, false)) {
                watts *= 2f;
            }

            int mw = watts > 0f ? Math.round(watts * 1000f) : -1;
            boolean chargingChanged = charging != snapCharging;
            snapCharging = charging;

            if (mw != snapMw || chargingChanged) {
                snapMw = mw;
                strPwr = mw > 0
                        ? String.format(Locale.US, "%.1fW", mw / 1000f) : "N/A";
                wDynPwr = pVal.measureText(strPwr);
            }
        } catch (Exception e) {
            battFailed = true;
        }
    }

    private float getBatteryCurrentAmps() {
        long raw = 0L;
        if (batteryManager != null) {
            raw = batteryManager.getLongProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW);
        }
        if (raw == 0L || raw == Long.MIN_VALUE) raw = readFirstSysFsLong(CURRENT_CHANNELS);
        if (raw == 0L || raw == Long.MIN_VALUE) return -1f;

        long magnitude = Math.abs(raw);
        return magnitude < 20000L ? magnitude / 1000f : magnitude / 1_000_000f;
    }

    private long readFirstSysFsLong(String[] paths) {
        for (String path : paths) {
            long value = readSysFsLong(path);
            if (value != 0L && value != Long.MIN_VALUE) return value;
        }
        return 0L;
    }

    private long readSysFsLong(String path) {
        try (BufferedReader reader = new BufferedReader(new FileReader(path))) {
            String line = reader.readLine();
            return line != null ? Long.parseLong(line.trim()) : 0L;
        } catch (Exception e) {
            return 0L;
        }
    }

    private void snapshot() {
        long now = System.nanoTime();
        if (lastFpsNs == 0) lastFpsNs = now;
        long dt = now - lastFpsNs;
        if (dt < 350_000_000L) return;

        int frames = frameAccum.getAndSet(0);
        long generated = sampleGeneratedFrames();
        snapFps = frames * 1_000_000_000f / dt;
        float outputFps = frameGenerationActive ? ((frames + generated) * 1_000_000_000f / dt) : snapFps;
        generatedFpsText = frameGenerationActive ? " -> " + Math.round(outputFps) : "";
        lastFpsNs = now;

        // Compute real frametime & 1% Low FPS from per-frame ring buffer
        synchronized (ftLock) {
            if (frames > 0 && ftCount == 0) {
                float fallbackMs = Math.max(1.0f, Math.min(200.0f, (dt / 1_000_000f) / frames));
                ftRing[ftHead] = fallbackMs;
                ftHead = (ftHead + 1) % FT_RING_SIZE;
                ftCount = 1;
            }
            if (ftCount > 0 && snapFps > 0.5f) {
                int n = ftCount;
                float[] copy = new float[n];
                int start = (ftHead - n + FT_RING_SIZE) % FT_RING_SIZE;
                float sum = 0f;
                for (int i = 0; i < n; i++) {
                    float v = ftRing[(start + i) % FT_RING_SIZE];
                    copy[i] = v;
                    sum += v;
                }
                int gCount = Math.min(n, GRAPH_POINTS);
                int gStart = n - gCount;
                for (int i = 0; i < gCount; i++) {
                    graphSamples[i] = copy[gStart + i];
                }
                graphCount = gCount;

                snapFrameTimeMs = sum / n;
                Arrays.sort(copy);
                int p99Idx = Math.min(n - 1, Math.max(0, (int) Math.ceil(n * 0.99) - 1));
                float p99Ms = Math.max(1.0f, copy[p99Idx]);
                snapOnePctLow = 1000f / p99Ms;
                strOnePctLow = (n >= 5) ? Integer.toString(Math.max(1, Math.round(snapOnePctLow))) : "--";
                strFrameTime = String.format(Locale.US, "%.1fms", snapFrameTimeMs);
            } else {
                snapFrameTimeMs = 0f;
                snapOnePctLow = 0f;
                strOnePctLow = "--";
                strFrameTime = "--ms";
            }
        }

        strFps = Integer.toString(Math.max(0, Math.round(snapFps)));
        String fpsDisplay = strFps + generatedFpsText
                + ((showMask & SHOW_GRAPH) != 0 ? " 1%L " + strOnePctLow : "");
        float width = pVal.measureText(fpsDisplay);
        if (width != wDynFps) {
            wDynFps = width;
            requestRelayout();
        }
        TelemetryListener tl = telemetryListener;
        if (tl != null) {
            float powerW = snapMw > 0 ? (snapMw / 1000f) : 0f;
            float tempC = snapTmp > 0 ? snapTmp : 0f;
            tl.onSample(snapFps, outputFps, snapOnePctLow, powerW, tempC,
                    frameGenerationActive, frameGenTag, gpuNameLabel, rendererLabel);
        }
    }

    private int colorForFps(float fps) {
        if (fps <= 0.5f) return C_MUTED;
        if (fps >= 55f) return C_FPS;
        if (fps >= 30f) return C_CPU;
        return C_HOT;
    }

    private int colorForTempC(int tempC) {
        if (tempC <= 0) return C_MUTED;
        if (tempC >= 43) return C_HOT;
        if (tempC >= 38) return C_WARN;
        return C_WHITE;
    }

    private int colorForPowerMw(int mw) {
        if (mw <= 0) return C_MUTED;
        if (mw >= 7000) return C_HOT;
        if (mw >= 4000) return C_WARN;
        return C_FPS;
    }

    private void drawBadgePill(Canvas canvas, String text, float rightX, float topY, int bgColor, int fgColor) {
        float tw = pBadgeText.measureText(text);
        float ph = TSR + 4f * DENSITY;
        float pw = tw + 8f * DENSITY;
        pillRect.set(rightX - pw, topY, rightX, topY + ph);
        pBadgeBg.setColor(bgColor);
        canvas.drawRoundRect(pillRect, ph * 0.4f, ph * 0.4f, pBadgeBg);
        pBadgeText.setColor(fgColor);
        canvas.drawText(text, pillRect.left + 4f * DENSITY, pillRect.bottom - 3.2f * DENSITY, pBadgeText);
    }

    private float drawLeftPill(Canvas canvas, String text, float leftX, float topY, int bgColor, int fgColor) {
        float tw = pBadgeText.measureText(text);
        float ph = TSR + 4f * DENSITY;
        float pw = tw + 8f * DENSITY;
        pillRect.set(leftX, topY, leftX + pw, topY + ph);
        pBadgeBg.setColor(bgColor);
        canvas.drawRoundRect(pillRect, ph * 0.4f, ph * 0.4f, pBadgeBg);
        pBadgeText.setColor(fgColor);
        canvas.drawText(text, pillRect.left + 4f * DENSITY, pillRect.bottom - 3.2f * DENSITY, pBadgeText);
        return pw;
    }

    private void drawFrametimeGraph(Canvas canvas, float left, float top, float width, float height) {
        graphRect.set(left, top, left + width, top + height);
        float r = 4f * DENSITY;
        canvas.drawRoundRect(graphRect, r, r, pGraphBg);

        // Scale 0..50ms (16.7ms = 60fps line, 33.3ms = 30fps line)
        float maxMs = 50f;
        float y60 = top + height * (1f - 16.7f / maxMs);
        float y30 = top + height * (1f - 33.3f / maxMs);

        pGraphGrid.setColor(C_GRAPH_GRID60);
        canvas.drawLine(left + 2f, y60, left + width - 2f, y60, pGraphGrid);
        pGraphGrid.setColor(C_GRAPH_GRID30);
        canvas.drawLine(left + 2f, y30, left + width - 2f, y30, pGraphGrid);

        // Reference labels on right edge
        float lblX = left + width - pGraphLabel.measureText("33ms") - 3f * DENSITY;
        canvas.drawText("33ms", lblX, y30 - 1.5f * DENSITY, pGraphLabel);
        canvas.drawText("16ms", lblX, y60 - 1.5f * DENSITY, pGraphLabel);

        int count = graphCount;
        if (count < 2) {
            canvas.drawText("Frametime", left + 4f * DENSITY, top + height * 0.58f, pGraphLabel);
            return;
        }

        float plotLeft = left + 2f * DENSITY;
        float plotW = Math.max(4f, width - 4f * DENSITY);
        float plotTop = top + 2f * DENSITY;
        float plotH = Math.max(4f, height - 4f * DENSITY);
        float stepX = plotW / Math.max(1, GRAPH_POINTS - 1);
        int startIdx = GRAPH_POINTS - count;

        graphPath.reset();
        graphFillPath.reset();
        float firstX = plotLeft + startIdx * stepX;
        float lastX = firstX;
        for (int i = 0; i < count; i++) {
            float ms = Math.max(1f, Math.min(maxMs, graphSamples[i]));
            float px = plotLeft + (startIdx + i) * stepX;
            float py = plotTop + plotH * (1f - ms / maxMs);
            if (i == 0) {
                graphPath.moveTo(px, py);
                graphFillPath.moveTo(px, top + height);
                graphFillPath.lineTo(px, py);
            } else {
                graphPath.lineTo(px, py);
                graphFillPath.lineTo(px, py);
            }
            lastX = px;
        }
        graphFillPath.lineTo(lastX, top + height);
        graphFillPath.close();

        int lineColor = colorForFps(snapFps);
        pGraphFill.setShader(new LinearGradient(
                0, top, 0, top + height,
                Color.argb(85, Color.red(lineColor), Color.green(lineColor), Color.blue(lineColor)),
                Color.argb(8, Color.red(lineColor), Color.green(lineColor), Color.blue(lineColor)),
                Shader.TileMode.CLAMP));
        canvas.drawPath(graphFillPath, pGraphFill);
        pGraphLine.setColor(lineColor);
        canvas.drawPath(graphPath, pGraphLine);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (getVisibility() != VISIBLE) return;

        try {
            int targetAlpha = (int) (210 * hudAlpha);
            if (targetAlpha != lastBgAlpha) {
                pBg.setAlpha(targetAlpha);
                pBorder.setAlpha(Math.min(255, (int) (135 * hudAlpha)));
                lastBgAlpha = targetAlpha;
            }

            if (vertical) drawVertical(canvas);
            else drawHorizontal(canvas);
        } catch (Exception ignored) {}
    }

    private void drawHorizontal(Canvas canvas) {
        float x = PAD;
        float baseline = PAD + TS;
        float contentWidth = Math.min(getWidth(), measureHorizontalContent());

        bgRect.set(0.5f, 0.5f, contentWidth - 0.5f, getHeight() - 0.5f);
        canvas.drawRoundRect(bgRect, CORNER, CORNER, pBg);
        canvas.drawRoundRect(bgRect, CORNER, CORNER, pBorder);

        boolean hasGroup = false;

        if ((showMask & SHOW_BADGE) != 0) {
            float pillTop = (getHeight() - (TSR + 4f * DENSITY)) * 0.5f;
            float pw = drawLeftPill(canvas, lblBadge, x, pillTop, C_BADGE_BG, C_BADGE_FG);
            x += pw + 6f * DENSITY;
        }

        if ((showMask & SHOW_RENDERER) != 0) {
            String tag = isNative ? ("X++ " + strRend) : strRend;
            canvas.drawText(tag, x, baseline, pRend);
            x += pRend.measureText(tag);
            hasGroup = true;
        }

        if ((showMask & SHOW_GPU_NAME) != 0 && !gpuNameLabel.isEmpty()) {
            if (hasGroup) x += drawSep(canvas, x, baseline);
            canvas.drawText(gpuNameLabel, x, baseline, pGpuName);
            x += wDynGpuName;
            hasGroup = true;
        }

        if ((showMask & SHOW_GPU_USAGE) != 0) {
            if (hasGroup) x += drawSep(canvas, x, baseline);
            canvas.drawText("GPU ", x, baseline, pGpuUsage);
            x += wLabelGpu;
            canvas.drawText(strGpu, x, baseline, pVal);
            x += wDynGpu;
            hasGroup = true;
        }

        if ((showMask & (SHOW_CPU_USAGE | SHOW_CPU_TEMP)) != 0) {
            if (hasGroup) x += drawSep(canvas, x, baseline);
            canvas.drawText("CPU ", x, baseline, pCpu);
            x += wLabelCpu;

            if ((showMask & SHOW_CPU_USAGE) != 0) {
                canvas.drawText(strCpuUsage, x, baseline, pVal);
                x += wDynCpuUsage;
            }

            if ((showMask & SHOW_CPU_TEMP) != 0) {
                if ((showMask & SHOW_CPU_USAGE) != 0) x += wInnerSpace;
                pDynVal.setColor(colorForTempC(snapCpuTemp));
                canvas.drawText(strCpuTemp, x, baseline, pDynVal);
                x += wDynCpuTemp;
            }
            hasGroup = true;
        }

        if ((showMask & SHOW_RAM) != 0) {
            if (hasGroup) x += drawSep(canvas, x, baseline);
            canvas.drawText(lblRam, x, baseline, pRam);
            x += wLabelRam;
            canvas.drawText(strRam, x, baseline, pVal);
            x += wDynRam;
            hasGroup = true;
        }

        if ((showMask & SHOW_POWER) != 0) {
            if (hasGroup) x += drawSep(canvas, x, baseline);
            canvas.drawText(lblPwr, x, baseline, pBat);
            x += wLabelPwr;
            pDynVal.setColor(colorForPowerMw(snapMw));
            canvas.drawText(strPwr, x, baseline, pDynVal);
            x += wDynPwr;

            if ((showMask & SHOW_CHARGE_STATE) != 0 && snapCharging) {
                canvas.drawText(" " + lblChg, x, baseline, pChg);
                x += wChg;
            }
            hasGroup = true;
        } else if ((showMask & SHOW_CHARGE_STATE) != 0 && snapCharging) {
            if (hasGroup) x += drawSep(canvas, x, baseline);
            canvas.drawText(lblChg, x, baseline, pChg);
            x += wChgStandalone;
            hasGroup = true;
        }

        if ((showMask & SHOW_BATTERY_TEMP) != 0) {
            if (hasGroup) x += drawSep(canvas, x, baseline);
            canvas.drawText(lblBat, x, baseline, pTmp);
            x += wLabelTmp;
            pDynVal.setColor(colorForTempC(snapTmp));
            canvas.drawText(strTmp, x, baseline, pDynVal);
            x += wDynTmp;
            hasGroup = true;
        }

        if ((showMask & SHOW_FPS) != 0) {
            if (hasGroup) x += drawSep(canvas, x, baseline);
            canvas.drawText("FPS ", x, baseline, pFps);
            x += wLabelFps;
            drawFps(canvas, x, baseline);
        }
    }

    private void drawVertical(Canvas canvas) {
        float lineH = TS + PAD * 1.45f;
        float width = Math.min(getWidth(), measureVerticalReserved());
        float height = getHeight();

        bgRect.set(0.5f, 0.5f, width - 0.5f, height - 0.5f);
        canvas.drawRoundRect(bgRect, CORNER, CORNER, pBg);
        canvas.drawRoundRect(bgRect, CORNER, CORNER, pBorder);

        float y = PAD;

        // Top header bar: X++/X11 + LSFG pill + optional tiny Snow Prism badge
        boolean hasHeader = ((showMask & SHOW_RENDERER) != 0) || ((showMask & SHOW_BADGE) != 0) || frameGenerationActive;
        if (hasHeader) {
            float pillX = PAD;
            if ((showMask & SHOW_RENDERER) != 0) {
                String backendTag = isNative ? "X++" : "X11";
                pillX += drawLeftPill(canvas, backendTag, pillX, y, C_BADGE_BG, C_REND) + 5f * DENSITY;
                if (strRend != null && !strRend.isEmpty()) {
                    canvas.drawText(strRend, pillX, y + TSR + 1.5f * DENSITY, pRend);
                    pillX += pRend.measureText(strRend) + 6f * DENSITY;
                }
            }
            if (frameGenerationActive) {
                drawLeftPill(canvas, frameGenTag, pillX, y, C_LSFG_BG, C_LSFG_FG);
            }
            if ((showMask & SHOW_BADGE) != 0) {
                drawBadgePill(canvas, lblBadge, width - PAD, y, C_BADGE_BG, C_BADGE_FG);
            }
            y += TSR + 8f * DENSITY;
        }

        // Hero FPS + 1% Low + Frametime row
        if ((showMask & SHOW_FPS) != 0) {
            float fx = PAD;
            canvas.drawText("FPS ", fx, y + TS, pFps);
            fx += wLabelFps;
            pDynVal.setColor(colorForFps(snapFps));
            canvas.drawText(strFps, fx, y + TS, pDynVal);
            fx += pDynVal.measureText(strFps);
            if (!generatedFpsText.isEmpty()) {
                pGenerated.set(pVal);
                pGenerated.setColor(C_LSFG_FG);
                canvas.drawText(generatedFpsText, fx, y + TS, pGenerated);
                fx += pGenerated.measureText(generatedFpsText);
            }
            if ((showMask & SHOW_GRAPH) != 0) {
                String lowTag = "  1%L " + strOnePctLow;
                canvas.drawText(lowTag, fx, y + TS, pMuted);
                float msW = pMuted.measureText(strFrameTime);
                float msX = Math.max(fx + pMuted.measureText(lowTag) + 8f * DENSITY, width - PAD - msW);
                canvas.drawText(strFrameTime, msX, y + TS, pMuted);
            }
            y += lineH;
        }

        // Real-time Frametime Waveform Graph
        if ((showMask & SHOW_GRAPH) != 0) {
            drawFrametimeGraph(canvas, PAD, y + 1f * DENSITY, width - PAD * 2, GRAPH_H);
            y += GRAPH_H + PAD * 0.9f;
        }

        if ((showMask & SHOW_GPU_NAME) != 0 && !gpuNameLabel.isEmpty()) {
            canvas.drawText(gpuNameLabel, PAD, y + TSR, pGpuName);
            y += TSR + PAD * 1.1f;
        }

        if ((showMask & SHOW_GPU_USAGE) != 0) {
            canvas.drawText("GPU ", PAD, y + TS, pGpuUsage);
            canvas.drawText(strGpu, PAD + wLabelGpu, y + TS, pVal);
            y += lineH;
        }

        if ((showMask & (SHOW_CPU_USAGE | SHOW_CPU_TEMP)) != 0) {
            float x = PAD;
            canvas.drawText("CPU ", x, y + TS, pCpu);
            x += wLabelCpu;

            if ((showMask & SHOW_CPU_USAGE) != 0) {
                canvas.drawText(strCpuUsage, x, y + TS, pVal);
                x += wDynCpuUsage;
            }

            if ((showMask & SHOW_CPU_TEMP) != 0) {
                if ((showMask & SHOW_CPU_USAGE) != 0) x += wInnerSpace;
                pDynVal.setColor(colorForTempC(snapCpuTemp));
                canvas.drawText(strCpuTemp, x, y + TS, pDynVal);
            }
            y += lineH;
        }

        if ((showMask & SHOW_RAM) != 0) {
            canvas.drawText(lblRam, PAD, y + TS, pRam);
            canvas.drawText(strRam, PAD + wLabelRam, y + TS, pVal);
            y += lineH;
        }

        if ((showMask & SHOW_POWER) != 0) {
            canvas.drawText(lblPwr, PAD, y + TS, pBat);
            float x = PAD + wLabelPwr;
            pDynVal.setColor(colorForPowerMw(snapMw));
            canvas.drawText(strPwr, x, y + TS, pDynVal);
            x += wDynPwr;
            if ((showMask & SHOW_CHARGE_STATE) != 0 && snapCharging) {
                canvas.drawText(" " + lblChg, x, y + TS, pChg);
            }
            y += lineH;
        } else if ((showMask & SHOW_CHARGE_STATE) != 0 && snapCharging) {
            canvas.drawText(lblChg, PAD, y + TS, pChg);
            y += lineH;
        }

        if ((showMask & SHOW_BATTERY_TEMP) != 0) {
            canvas.drawText(lblBat, PAD, y + TS, pTmp);
            pDynVal.setColor(colorForTempC(snapTmp));
            canvas.drawText(strTmp, PAD + wLabelTmp, y + TS, pDynVal);
        }
    }

    private void drawFps(Canvas canvas, float x, float y) {
        pDynVal.setColor(colorForFps(snapFps));
        canvas.drawText(strFps, x, y, pDynVal);
        float cursor = x + pDynVal.measureText(strFps);
        if (!generatedFpsText.isEmpty()) {
            pGenerated.set(pVal);
            pGenerated.setColor(C_LSFG_FG);
            canvas.drawText(generatedFpsText, cursor, y, pGenerated);
            cursor += pGenerated.measureText(generatedFpsText);
        }
        if ((showMask & SHOW_GRAPH) != 0) {
            canvas.drawText(" 1%L " + strOnePctLow, cursor, y, pMuted);
        }
    }

    private float drawSep(Canvas canvas, float x, float baseline) {
        canvas.drawText(" | ", x, baseline, pSep);
        return wSep;
    }

    private float measureHorizontalContent() {
        float width = PAD * 2;
        int groups = 0;

        if ((showMask & SHOW_BADGE) != 0) {
            width += pBadgeText.measureText(lblBadge) + 14f * DENSITY;
        }
        if ((showMask & SHOW_RENDERER) != 0) {
            String tag = isNative ? ("X++ " + strRend) : strRend;
            width += pRend.measureText(tag);
            groups++;
        }
        if ((showMask & SHOW_GPU_NAME) != 0 && !gpuNameLabel.isEmpty()) {
            width += wDynGpuName;
            groups++;
        }
        if ((showMask & SHOW_GPU_USAGE) != 0) {
            width += wLabelGpu + wDynGpu;
            groups++;
        }
        if ((showMask & (SHOW_CPU_USAGE | SHOW_CPU_TEMP)) != 0) {
            width += wLabelCpu;
            if ((showMask & SHOW_CPU_USAGE) != 0) width += wDynCpuUsage;
            if ((showMask & SHOW_CPU_TEMP) != 0) {
                if ((showMask & SHOW_CPU_USAGE) != 0) width += wInnerSpace;
                width += wDynCpuTemp;
            }
            groups++;
        }
        if ((showMask & SHOW_RAM) != 0) {
            width += wLabelRam + wDynRam;
            groups++;
        }
        if ((showMask & SHOW_POWER) != 0) {
            width += wLabelPwr + wDynPwr;
            if ((showMask & SHOW_CHARGE_STATE) != 0 && snapCharging) width += wChg;
            groups++;
        } else if ((showMask & SHOW_CHARGE_STATE) != 0 && snapCharging) {
            width += wChgStandalone;
            groups++;
        }
        if ((showMask & SHOW_BATTERY_TEMP) != 0) {
            width += wLabelTmp + wDynTmp;
            groups++;
        }
        if ((showMask & SHOW_FPS) != 0) {
            width += wLabelFps + wDynFps;
            groups++;
        }

        if (groups > 1) width += (groups - 1) * wSep;
        return width;
    }

    private float measureHorizontalReserved() {
        float width = PAD * 2;
        int groups = 0;

        if ((showMask & SHOW_BADGE) != 0) {
            width += pBadgeText.measureText(lblBadge) + 14f * DENSITY;
        }
        if ((showMask & SHOW_RENDERER) != 0) {
            String tag = isNative ? ("X++ " + strRend) : strRend;
            width += Math.max(wDynRend, pRend.measureText(tag));
            groups++;
        }
        if ((showMask & SHOW_GPU_NAME) != 0 && !gpuNameLabel.isEmpty()) {
            width += wDynGpuName;
            groups++;
        }
        if ((showMask & SHOW_GPU_USAGE) != 0) {
            width += wLabelGpu + Math.max(wVal100pct, wDynGpu);
            groups++;
        }
        if ((showMask & (SHOW_CPU_USAGE | SHOW_CPU_TEMP)) != 0) {
            width += wLabelCpu;
            if ((showMask & SHOW_CPU_USAGE) != 0) {
                width += Math.max(wVal100pct, wDynCpuUsage);
            }
            if ((showMask & SHOW_CPU_TEMP) != 0) {
                if ((showMask & SHOW_CPU_USAGE) != 0) width += wInnerSpace;
                width += Math.max(wValCpuTemp, wDynCpuTemp);
            }
            groups++;
        }
        if ((showMask & SHOW_RAM) != 0) {
            width += wLabelRam + Math.max(wVal100pct, wDynRam);
            groups++;
        }
        if ((showMask & SHOW_POWER) != 0) {
            width += wLabelPwr + Math.max(wValWatt, wDynPwr);
            if ((showMask & SHOW_CHARGE_STATE) != 0) width += wChg;
            groups++;
        } else if ((showMask & SHOW_CHARGE_STATE) != 0) {
            width += wChgStandalone;
            groups++;
        }
        if ((showMask & SHOW_BATTERY_TEMP) != 0) {
            width += wLabelTmp + Math.max(wValTemp, wDynTmp);
            groups++;
        }
        if ((showMask & SHOW_FPS) != 0) {
            width += wLabelFps + Math.max(wValFps, wDynFps);
            groups++;
        }

        if (groups > 1) width += (groups - 1) * wSep;
        return width;
    }

    private float measureVerticalContent() {
        float width = PAD * 2;

        if ((showMask & SHOW_RENDERER) != 0) {
            width = Math.max(width, PAD * 2 + wDynRend);
        }
        if ((showMask & SHOW_GPU_NAME) != 0 && !gpuNameLabel.isEmpty()) {
            width = Math.max(width, PAD * 2 + wDynGpuName);
        }
        if ((showMask & SHOW_GPU_USAGE) != 0) {
            width = Math.max(width, PAD * 2 + wLabelGpu + wDynGpu);
        }
        if ((showMask & (SHOW_CPU_USAGE | SHOW_CPU_TEMP)) != 0) {
            float row = wLabelCpu;
            if ((showMask & SHOW_CPU_USAGE) != 0) row += wDynCpuUsage;
            if ((showMask & SHOW_CPU_TEMP) != 0) {
                if ((showMask & SHOW_CPU_USAGE) != 0) row += wInnerSpace;
                row += wDynCpuTemp;
            }
            width = Math.max(width, PAD * 2 + row);
        }
        if ((showMask & SHOW_RAM) != 0) {
            width = Math.max(width, PAD * 2 + wLabelRam + wDynRam);
        }
        if ((showMask & SHOW_POWER) != 0) {
            float row = wLabelPwr + wDynPwr;
            if ((showMask & SHOW_CHARGE_STATE) != 0 && snapCharging) row += wChg;
            width = Math.max(width, PAD * 2 + row);
        } else if ((showMask & SHOW_CHARGE_STATE) != 0 && snapCharging) {
            width = Math.max(width, PAD * 2 + wChgStandalone);
        }
        if ((showMask & SHOW_BATTERY_TEMP) != 0) {
            width = Math.max(width, PAD * 2 + wLabelTmp + wDynTmp);
        }
        if ((showMask & SHOW_FPS) != 0) {
            width = Math.max(width, PAD * 2 + wLabelFps + wDynFps);
        }
        return width;
    }

    private float measureVerticalReserved() {
        float width = CARD_MIN_W;

        // Guarantee header row (X++ + renderer + LSFG + Snow Prism badge) never collides
        float headerW = PAD * 2;
        if ((showMask & SHOW_RENDERER) != 0) {
            headerW += pBadgeText.measureText("X++") + 14f * DENSITY + wDynRend + 10f * DENSITY;
        }
        if (frameGenerationActive) {
            headerW += pBadgeText.measureText(frameGenTag) + 14f * DENSITY;
        }
        if ((showMask & SHOW_BADGE) != 0) {
            headerW += pBadgeText.measureText(lblBadge) + 16f * DENSITY;
        }
        width = Math.max(width, headerW);

        // Guarantee FPS + 1%L + ms row never collides
        if ((showMask & SHOW_FPS) != 0) {
            float fpsRowW = PAD * 2 + wLabelFps + Math.max(wValFps, wDynFps);
            if ((showMask & SHOW_GRAPH) != 0) {
                fpsRowW += pMuted.measureText("  1%L 999  99.9ms") + 8f * DENSITY;
            }
            width = Math.max(width, fpsRowW);
        }
        if ((showMask & SHOW_GPU_NAME) != 0 && !gpuNameLabel.isEmpty()) {
            width = Math.max(width, PAD * 2 + wDynGpuName);
        }
        if ((showMask & SHOW_GPU_USAGE) != 0) {
            width = Math.max(width,
                    PAD * 2 + wLabelGpu + Math.max(wVal100pct, wDynGpu));
        }
        if ((showMask & (SHOW_CPU_USAGE | SHOW_CPU_TEMP)) != 0) {
            float row = wLabelCpu;
            if ((showMask & SHOW_CPU_USAGE) != 0) {
                row += Math.max(wVal100pct, wDynCpuUsage);
            }
            if ((showMask & SHOW_CPU_TEMP) != 0) {
                if ((showMask & SHOW_CPU_USAGE) != 0) row += wInnerSpace;
                row += Math.max(wValCpuTemp, wDynCpuTemp);
            }
            width = Math.max(width, PAD * 2 + row);
        }
        if ((showMask & SHOW_RAM) != 0) {
            width = Math.max(width,
                    PAD * 2 + wLabelRam + Math.max(wVal100pct, wDynRam));
        }
        if ((showMask & SHOW_POWER) != 0) {
            float row = wLabelPwr + Math.max(wValWatt, wDynPwr);
            if ((showMask & SHOW_CHARGE_STATE) != 0) row += wChg;
            width = Math.max(width, PAD * 2 + row);
        } else if ((showMask & SHOW_CHARGE_STATE) != 0) {
            width = Math.max(width, PAD * 2 + wChgStandalone);
        }
        if ((showMask & SHOW_BATTERY_TEMP) != 0) {
            width = Math.max(width,
                    PAD * 2 + wLabelTmp + Math.max(wValTemp, wDynTmp));
        }
        if ((showMask & SHOW_FPS) != 0) {
            width = Math.max(width,
                    PAD * 2 + wLabelFps + Math.max(wValFps, wDynFps));
        }
        return width;
    }

    private float measureVerticalHeight() {
        float lineH = TS + PAD * 1.45f;
        float h = PAD * 2;
        boolean hasHeader = ((showMask & SHOW_RENDERER) != 0) || ((showMask & SHOW_BADGE) != 0) || frameGenerationActive;
        if (hasHeader) h += TSR + 8f * DENSITY;
        if ((showMask & SHOW_FPS) != 0) h += lineH;
        if ((showMask & SHOW_GRAPH) != 0) h += GRAPH_H + PAD * 0.9f;
        if ((showMask & SHOW_GPU_NAME) != 0 && !gpuNameLabel.isEmpty()) h += TSR + PAD * 1.1f;
        if ((showMask & SHOW_GPU_USAGE) != 0) h += lineH;
        if ((showMask & (SHOW_CPU_USAGE | SHOW_CPU_TEMP)) != 0) h += lineH;
        if ((showMask & SHOW_RAM) != 0) h += lineH;
        if ((showMask & SHOW_POWER) != 0) h += lineH;
        else if ((showMask & SHOW_CHARGE_STATE) != 0 && snapCharging) h += lineH;
        if ((showMask & SHOW_BATTERY_TEMP) != 0) h += lineH;
        return Math.max(lineH + PAD, h);
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        float lineH = TS + PAD * 2;
        float width = vertical ? Math.max(CARD_MIN_W, measureVerticalReserved()) : measureHorizontalReserved();
        float height = vertical ? measureVerticalHeight() : lineH;
        setMeasuredDimension((int) Math.ceil(width), (int) Math.ceil(height));
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        setPivotX(0f);
        setPivotY(0f);
        post(() -> clampToParentBounds(true));
    }

    private void clampToParentBounds(boolean persist) {
        if (!(getParent() instanceof View)) return;
        View parent = (View) getParent();
        int parentW = parent.getWidth();
        int parentH = parent.getHeight();
        if (parentW <= 0 || parentH <= 0) return;

        int viewW = getWidth() > 0 ? getWidth() : getMeasuredWidth();
        int viewH = getHeight() > 0 ? getHeight() : getMeasuredHeight();
        if (viewW <= 0 || viewH <= 0) return;

        setPivotX(0f);
        setPivotY(0f);
        float sx = getScaleX() > 0.05f ? getScaleX() : 1f;
        float sy = getScaleY() > 0.05f ? getScaleY() : 1f;
        float visW = viewW * sx;
        float visH = viewH * sy;

        float margin = Math.max(4f, 6f * DENSITY);
        float maxX = Math.max(margin, parentW - visW - margin);
        float maxY = Math.max(margin, parentH - visH - margin);
        float clampedX = Math.max(margin, Math.min(getX(), maxX));
        float clampedY = Math.max(margin, Math.min(getY(), maxY));

        if (Math.abs(clampedX - getX()) > 0.5f || Math.abs(clampedY - getY()) > 0.5f) {
            setX(clampedX);
            setY(clampedY);
            if (persist) savePosition();
        }
    }

    private float countVerticalRows() {
        float rows = 0;
        if ((showMask & SHOW_RENDERER) != 0) rows++;
        if ((showMask & SHOW_GPU_NAME) != 0 && !gpuNameLabel.isEmpty()) rows++;
        if ((showMask & SHOW_GPU_USAGE) != 0) rows++;
        if ((showMask & (SHOW_CPU_USAGE | SHOW_CPU_TEMP)) != 0) rows++;
        if ((showMask & SHOW_RAM) != 0) rows++;
        if ((showMask & SHOW_POWER) != 0) rows++;
        else if ((showMask & SHOW_CHARGE_STATE) != 0 && snapCharging) rows++;
        if ((showMask & SHOW_BATTERY_TEMP) != 0) rows++;
        if ((showMask & SHOW_FPS) != 0) rows++;
        return Math.max(1, rows);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (event.getPointerCount() > 1) return true;
                touchX = event.getRawX();
                touchY = event.getRawY();
                startX = getX();
                startY = getY();
                dragging = false;
                touchDownMs = System.currentTimeMillis();
                return true;

            case MotionEvent.ACTION_MOVE:
                float dx = event.getRawX() - touchX;
                float dy = event.getRawY() - touchY;
                if (!dragging && Math.hypot(dx, dy) > DRAG_THRESH) dragging = true;
                if (dragging) {
                    setX(startX + dx);
                    setY(startY + dy);
                    clampToParentBounds(false);
                }
                return true;

            case MotionEvent.ACTION_POINTER_UP:
            case MotionEvent.ACTION_CANCEL:
                dragging = false;
                touchDownMs = 0;
                return true;

            case MotionEvent.ACTION_UP:
                if (event.getPointerCount() > 1) {
                    dragging = false;
                    return true;
                }

                if (dragging) {
                    clampToParentBounds(false);
                    savePosition();
                } else if (touchDownMs > 0
                        && System.currentTimeMillis() - touchDownMs < 300) {
                    vertical = !vertical;
                    prefs.edit().putBoolean(KEY_VERT, vertical).apply();
                    requestRelayout();
                    post(() -> clampToParentBounds(true));
                    uiHandler.postDelayed(this::ensureVisible, 250);
                }
                dragging = false;
                return true;

            default:
                return false;
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        prefs.registerOnSharedPreferenceChangeListener(prefListener);
        post(() -> clampToParentBounds(true));
        if (userEnabled) {
            uiHandler.removeCallbacks(redrawRunnable);
            redrawScheduled = false;
            setVisibility(VISIBLE);
            scheduleRedraw();
        }
    }

    public void onHostPause() {
        uiHandler.removeCallbacks(redrawRunnable);
        redrawScheduled = false;
        if (statsHandler != null) {
            statsHandler.removeCallbacks(statsRunnable);
            statsHandler.post(KgslLoadFallback::stop);
        } else {
            KgslLoadFallback.stop();
        }
    }

    public void onHostResume() {
        if (userEnabled && getVisibility() == VISIBLE) {
            startStatsThread();
            scheduleRedraw();
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        prefs.unregisterOnSharedPreferenceChangeListener(prefListener);
        uiHandler.removeCallbacks(redrawRunnable);
        stopStatsThread();
        redrawScheduled = false;
    }

    private void startStatsThread() {
        if (statsThread == null) {
            statsThread = new HandlerThread("WinlatorHUD-stats", Process.THREAD_PRIORITY_BACKGROUND);
            statsThread.start();
            statsHandler = new Handler(statsThread.getLooper());
        }
        statsHandler.removeCallbacks(statsRunnable);
        statsHandler.post(statsRunnable);
    }

    private void stopGpuSampling() {
        if (statsHandler != null) statsHandler.post(KgslLoadFallback::stop);
        else KgslLoadFallback.stop();
    }

    private void stopStatsThread() {
        if (statsHandler != null) {
            statsHandler.removeCallbacks(statsRunnable);
            statsHandler.post(KgslLoadFallback::stop);
        } else KgslLoadFallback.stop();
        if (statsThread != null) {
            statsThread.quitSafely();
            statsThread = null;
            statsHandler = null;
        }
    }

    private void ensureVisible() {
        if (userEnabled) {
            if (getVisibility() != VISIBLE) setVisibility(VISIBLE);
            scheduleRedraw();
        }
    }

    private void savePosition() {
        prefs.edit().putFloat(KEY_X, getX()).putFloat(KEY_Y, getY()).apply();
    }

    private void scheduleRedraw() {
        if (!redrawScheduled) {
            redrawScheduled = true;
            uiHandler.postDelayed(redrawRunnable, 400);
        }
    }

    @Override
    protected void onVisibilityChanged(View changedView, int visibility) {
        super.onVisibilityChanged(changedView, visibility);
        if (visibility == VISIBLE && userEnabled) {
            scheduleRedraw();
        } else {
            if (statsHandler != null) statsHandler.post(KgslLoadFallback::stop);
            uiHandler.removeCallbacks(redrawRunnable);
            redrawScheduled = false;
        }
    }

    @Override
    protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        if (visibility == VISIBLE && userEnabled) {
            uiHandler.removeCallbacks(redrawRunnable);
            redrawScheduled = false;
            uiHandler.postDelayed(this::ensureVisible, 150);
        }
    }

    private void loadPrefs() {
        showMask = readShowMask(prefs);
        hudAlpha = prefs.getInt(KEY_ALPHA, 100) / 100f;
        vertical = prefs.getBoolean(KEY_VERT, true);
        float scale = prefs.getFloat(KEY_SCALE, 1f);
        setScaleX(scale);
        setScaleY(scale);
        setX(prefs.getFloat(KEY_X, 16f));
        setY(prefs.getFloat(KEY_Y, 16f));
        userEnabled = false;
        setVisibility(GONE);
    }

    private static int readShowMask(SharedPreferences prefs) {
        int mask;
        if (!prefs.getBoolean(KEY_SHOW_V2, false)) {
            if (prefs.contains(KEY_SHOW)) {
                int legacy = prefs.getInt(KEY_SHOW, LEGACY_SHOW_DEFAULT);
                mask = legacy;
                if ((legacy & SHOW_GPU_USAGE) != 0) mask |= SHOW_GPU_NAME;
                if ((legacy & SHOW_CPU_USAGE) != 0) mask |= SHOW_CPU_TEMP;
                if ((legacy & SHOW_POWER) != 0) {
                    mask |= SHOW_BATTERY_TEMP | SHOW_CHARGE_STATE;
                }
                mask |= SHOW_GRAPH | SHOW_BADGE;
            } else {
                mask = SHOW_DEFAULT;
            }

            prefs.edit()
                    .putInt(KEY_SHOW, mask)
                    .putBoolean(KEY_SHOW_V2, true)
                    .putBoolean(KEY_SHOW_V3, true)
                    .apply();
        } else if (!prefs.getBoolean(KEY_SHOW_V3, false)) {
            mask = prefs.getInt(KEY_SHOW, SHOW_DEFAULT) | SHOW_GRAPH | SHOW_BADGE;
            prefs.edit()
                    .putInt(KEY_SHOW, mask)
                    .putBoolean(KEY_SHOW_V3, true)
                    .apply();
        } else {
            mask = prefs.getInt(KEY_SHOW, SHOW_DEFAULT);
        }

        return mask & SHOW_DEFAULT;
    }

    public static boolean isOptionEnabled(Context context, int bit) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        return (readShowMask(prefs) & bit) != 0;
    }

    public static void setOptionPreference(Context context, int bit, boolean enabled) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        int mask = readShowMask(prefs);
        mask = enabled ? (mask | bit) : (mask & ~bit);
        prefs.edit().putInt(KEY_SHOW, mask).apply();
    }

    public boolean hasSavedPref() {
        return prefs.contains(KEY_VIS);
    }

    public boolean isSavedVisible() {
        return prefs.getBoolean(KEY_VIS, false);
    }

    public boolean isUserEnabled() {
        return userEnabled;
    }

    public void enableByUser() {
        userEnabled = true;
        rendererActive = true;
        prefs.edit().putBoolean(KEY_VIS, true).apply();
        uiHandler.removeCallbacks(redrawRunnable);
        redrawScheduled = false;
        if (!mesaRendererActive) refreshBackendRenderer(true);
        startStatsThread();
        setVisibility(VISIBLE);
        scheduleRedraw();
    }

    public void disableByUser() {
        disableByUser(true);
    }

    public void disableByUser(boolean savePrefs) {
        userEnabled = false;
        stopStatsThread();
        if (savePrefs) prefs.edit().putBoolean(KEY_VIS, false).apply();
        uiHandler.removeCallbacks(redrawRunnable);
        redrawScheduled = false;
        setVisibility(GONE);
    }

    public void resetFromContainer() {
        uiHandler.post(() -> {
            uiHandler.removeCallbacks(redrawRunnable);
            redrawScheduled = false;
            resetFpsTracking();
            mesaRendererActive = false;
            refreshBackendRenderer(true);

            if (userEnabled) {
                setVisibility(VISIBLE);
                scheduleRedraw();
                startStatsThread();
            } else {
                setVisibility(GONE);
                stopStatsThread();
            }
        });
    }

    public void onRendererDetected(String name) {
        rendererActive = true;
        uiHandler.post(() -> {
            if (name != null && !name.trim().isEmpty()) {
                mesaRendererActive = true;
                rendererLabel = name.trim();
                strRend = rendererLabel;
                wDynRend = pRend.measureText(strRend);
                requestRelayout();
            } else {
                mesaRendererActive = false;
                refreshBackendRenderer(true);
            }

            if (userEnabled) {
                startStatsThread();
                setVisibility(VISIBLE);
                scheduleRedraw();
            }
        });
    }

    public void onRendererGone() {
        rendererActive = false;
        uiHandler.post(() -> {
            mesaRendererActive = false;
            refreshBackendRenderer(true);
        });

        uiHandler.postDelayed(() -> {
            if (rendererActive) return;
            resetFpsTracking();
            if (!"0".equals(strFps)) {
                strFps = "0";
                wDynFps = pVal.measureText("0");
            }

            if (userEnabled) {
                invalidate();
                return;
            }

            uiHandler.removeCallbacks(redrawRunnable);
            redrawScheduled = false;
            stopStatsThread();
            setVisibility(GONE);
        }, 400);
    }

    public void setRenderer(String name) {
        if (name == null || name.trim().isEmpty()) return;

        rendererActive = true;
        String clean = name.trim();
        uiHandler.post(() -> {
            mesaRendererActive = true;
            rendererLabel = clean;
            strRend = rendererLabel;
            wDynRend = pRend.measureText(strRend);
            requestRelayout();

            if (userEnabled) {
                startStatsThread();
                if (getVisibility() != VISIBLE) {
                    setVisibility(VISIBLE);
                    scheduleRedraw();
                }
            }
        });
    }

    public void setGpuName(String name) {
        String clean = sanitizeGpuName(name);
        if (!isUsefulGpuName(clean) || clean.equals(gpuNameLabel)) return;

        gpuNameLabel = clean;
        uiHandler.post(() -> {
            wDynGpuName = pGpuName.measureText(gpuNameLabel);
            requestRelayout();
        });
    }

    public void toggleElement(int idx, boolean on) {
        int bit = idxToMask(idx);
        if (bit == 0) return;
        showMask = readShowMask(prefs);
        if (on) showMask |= bit;
        else showMask &= ~bit;
        if (bit == SHOW_GPU_USAGE && !on && statsHandler != null)
            statsHandler.post(KgslLoadFallback::stop);
        prefs.edit().putInt(KEY_SHOW, showMask).apply();
        requestRelayout();
    }

    public float getHudAlpha() {
        return hudAlpha;
    }

    public float getHudScale() {
        return getScaleX();
    }

    public void syncCheckboxes(android.widget.CheckBox cbFps,
            android.widget.CheckBox cbGpu,
            android.widget.CheckBox cbCpuRam,
            android.widget.CheckBox cbBattTemp,
            android.widget.CheckBox cbRenderer,
            android.widget.CheckBox cbRam) {
        showMask = readShowMask(prefs);
        if (cbFps != null) cbFps.setChecked((showMask & SHOW_FPS) != 0);
        if (cbGpu != null) cbGpu.setChecked((showMask & SHOW_GPU_USAGE) != 0);
        if (cbCpuRam != null) cbCpuRam.setChecked((showMask & SHOW_CPU_USAGE) != 0);
        if (cbBattTemp != null) cbBattTemp.setChecked((showMask & SHOW_POWER) != 0);
        if (cbRenderer != null) cbRenderer.setChecked((showMask & SHOW_RENDERER) != 0);
        if (cbRam != null) cbRam.setChecked((showMask & SHOW_RAM) != 0);
    }

    public void setDataSource(Object dataSource) {}

    public void setFrameGenerationSource(VulkanRendererControls source) {
        frameGenerationSource = source;
        generatedCounterPrimed = false;
        lastGeneratedFrames = 0;
    }

    public void setHudScale(float scale, boolean isFinalInput) {
        setPivotX(0f);
        setPivotY(0f);
        setScaleX(scale);
        setScaleY(scale);
        clampToParentBounds(isFinalInput);
        if (isFinalInput) prefs.edit().putFloat(KEY_SCALE, scale).apply();
    }

    public void setHudAlpha(float alpha, boolean isFinalInput) {
        hudAlpha = Math.max(0f, Math.min(1f, alpha));
        if (isFinalInput) prefs.edit().putInt(KEY_ALPHA, (int) (hudAlpha * 100)).apply();
        invalidate();
    }

    public void reset() {
        resetFpsTracking();
        mesaRendererActive = false;
        refreshBackendRenderer(true);
    }

    public void forceReset() {
        showMask = SHOW_DEFAULT;
        hudAlpha = 1.0f;
        vertical = true;
        setScaleX(1.0f);
        setScaleY(1.0f);
        setX(16f);
        setY(16f);
        uiHandler.post(() -> {
            uiHandler.removeCallbacks(redrawRunnable);
            redrawScheduled = false;
            resetFpsTracking();
            dragging = false;
            touchDownMs = 0;
            rendererActive = true;
            userEnabled = true;
            prefs.edit()
                    .putInt(KEY_SHOW, SHOW_DEFAULT)
                    .putInt(KEY_ALPHA, 100)
                    .putBoolean(KEY_VERT, true)
                    .putFloat(KEY_SCALE, 1.0f)
                    .putFloat(KEY_X, 16f)
                    .putFloat(KEY_Y, 16f)
                    .putBoolean(KEY_VIS, true)
                    .putBoolean(KEY_DUAL_CELL, false)
                    .apply();
            if (!mesaRendererActive) refreshBackendRenderer(true);
            startStatsThread();
            setVisibility(VISIBLE);
            scheduleRedraw();
            requestRelayout();
        });
    }

    private void requestRelayout() {
        try {
            requestLayout();
            invalidate();
        } catch (Exception ignored) {}
    }

    private long sampleGeneratedFrames() {
        VulkanRendererControls source = frameGenerationSource;
        boolean active = source != null && source.isFrameGenerationEnabled();
        if (source != null) {
            String eng = source.getFrameGenerationEngine();
            frameGenTag = "lsfg".equalsIgnoreCase(eng) ? "LSFG" : "WFG";
        }
        if (active != frameGenerationActive) {
            frameGenerationActive = active;
            pFps.setColor(C_FPS);
            generatedCounterPrimed = false;
        }

        if (!active) {
            lastGeneratedFrames = 0;
            return 0;
        }

        long current = source.getGeneratedFrameCount();
        if (!generatedCounterPrimed || current < lastGeneratedFrames) {
            lastGeneratedFrames = current;
            generatedCounterPrimed = true;
            return 0;
        }

        long delta = current - lastGeneratedFrames;
        lastGeneratedFrames = current;

        return Math.max(0L, delta);
    }

    private void resetFpsTracking() {
        frameAccum.set(0);
        snapFps = 0;
        generatedFpsText = "";
        lastFpsNs = 0;
        lastGeneratedFrames = 0;
        generatedCounterPrimed = false;
        frameGenerationActive = false;
        synchronized (ftLock) {
            ftHead = 0;
            ftCount = 0;
            lastFrameEventNs = 0L;
            graphCount = 0;
        }
        snapFrameTimeMs = 0f;
        snapOnePctLow = 0f;
        strOnePctLow = "--";
        strFrameTime = "--ms";
        pFps.setColor(C_FPS);
    }

    private int idxToMask(int idx) {
        switch (idx) {
            case 0:
                return SHOW_FPS;
            case 2:
                return SHOW_GPU_USAGE;
            case 3:
                return SHOW_CPU_USAGE;
            case 4:
                return SHOW_POWER;
            case 6:
                return SHOW_RENDERER;
            case 7:
                return SHOW_RAM;
            default:
                return 0;
        }
    }
}
