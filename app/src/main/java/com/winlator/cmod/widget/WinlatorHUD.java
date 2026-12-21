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
    public static final String KEY_THEME = "hud_theme";
    public static final String THEME_TITANIUM_DARK = "titanium_dark";
    public static final String THEME_TITANIUM_LIGHT = "titanium_light";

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

    private int C_BG = 0xFF0B0B0E;
    private int C_BORDER = 0xFFFFFFFF;
    private int C_BADGE_BG = 0x00000000;
    private int C_BADGE_FG = 0xFF6E6E73;
    private int C_LSFG_BG = 0x00000000;
    private int C_LSFG_FG = 0xFF7DD3FC;
    private int C_GRAPH_BG = 0x00000000;
    private int C_GRAPH_GRID60 = 0x14FFFFFF;
    private int C_GRAPH_GRID30 = 0x0CFFFFFF;
    private int C_WHITE = 0xFFF5F5F7;
    private int C_MUTED = 0xFFA1A1A6;
    private int C_TERTIARY = 0xFF6E6E73;
    private int C_HAIRLINE = 0x14FFFFFF;
    private int C_SPECULAR = 0x26FFFFFF;
    private int C_GPU_NAME = 0xFF6E6E73;
    private int C_GPU_USAGE = 0xFF7DD3FC;
    private int C_CPU = 0xFFA5B4FC;
    private int C_BATT = 0xFF93C5FD;
    private int C_CHG = 0xFFA1A1A6;
    private int C_TEMP = 0xFFF5F5F7;
    private int C_FPS = 0xFFF5F5F7;
    private int C_FPS_FG = 0xFF7DD3FC;
    private int C_FG_CURVE = 0xFF4ADE80;
    private int C_REND = 0xFFA1A1A6;
    private int C_RAM = 0xFF7DD8C8;
    private int C_SEP = 0xFF6E6E73;
    private int C_WARN = 0xFFF0B56A;
    private int C_HOT = 0xFFEF7D75;
    private int bgAlphaBase = 212;
    private int borderAlphaBase = 34;
    private String hudTheme = THEME_TITANIUM_DARK;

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
    private final Paint pGraphLineOut = new Paint(Paint.ANTI_ALIAS_FLAG);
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
    private final Path graphOutputPath = new Path();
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
    private final float[] graphOutputSamples = new float[GRAPH_POINTS];
    private int graphCount = 0;
    private int graphFgCount = 0;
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
                if (!KEY_SHOW.equals(key) && !KEY_THEME.equals(key)) return;
                uiHandler.post(() -> {
                    if (KEY_THEME.equals(key)) {
                        hudTheme = readTheme(sharedPreferences);
                        applyThemePalette();
                        refreshPaintsAfterTheme();
                        requestRelayout();
                    } else {
                        // Read the latest value: several toggles may change before this runs.
                        int newMask = sharedPreferences.getInt(KEY_SHOW, SHOW_DEFAULT);
                        if (showMask == newMask) return;
                        showMask = newMask;
                        if ((newMask & SHOW_GPU_USAGE) == 0) stopGpuSampling();
                        requestRelayout();
                    }
                });
            };

    private final AtomicInteger frameAccum = new AtomicInteger(0);
    private long lastFpsNs = 0;
    private float snapFps = 0;
    private float snapOutputFps = 0;
    private float snapDisplayFps = 0;
    private String fpsDetailText = "";
    private final Paint pGenerated = new Paint(TEXT_FLAGS);
    private final Paint pCaps = new Paint(TEXT_FLAGS);
    private final Paint pFpsNum = new Paint(TEXT_FLAGS);
    private final Paint pFpsUnit = new Paint(TEXT_FLAGS);
    private final Paint pHeroSide = new Paint(TEXT_FLAGS);
    private final Paint pMetricLabel = new Paint(TEXT_FLAGS);
    private final Paint pMetricValue = new Paint(TEXT_FLAGS);
    private final Paint pBarFps = new Paint(TEXT_FLAGS);
    private final Paint pBarUnit = new Paint(TEXT_FLAGS);
    private final Paint pBarItem = new Paint(TEXT_FLAGS);
    private final Paint pBarLabel = new Paint(TEXT_FLAGS);
    private final Paint pBarAccent = new Paint(TEXT_FLAGS);
    private final Paint pDot = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pRule = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pSpecular = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pGraphGlow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private Shader specularShader = null;
    private float specularShaderWidth = -1f;
    private int frameGenMultiplier = 2;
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
        TS = 10.5f * density;
        TSR = 9.5f * density;
        PAD = 12f * density;
        CORNER = 18f * density;
        GRAPH_H = 44f * density;
        CARD_MIN_W = 252f * density;

        lblRam = safeStr(context, R.string.prism_hud_label_ram, "RAM") + " ";
        lblPwr = safeStr(context, R.string.prism_hud_label_pwr, "PWR") + " ";
        lblBat = safeStr(context, R.string.prism_hud_label_bat, "BAT") + " ";
        lblChg = safeStr(context, R.string.prism_hud_label_chg, "CHG");
        lblBadge = safeStr(context, R.string.prism_hud_badge_text, "PRISM");

        hudTheme = readTheme(prefs);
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

    private static String readTheme(SharedPreferences prefs) {
        String value = prefs.getString(KEY_THEME, THEME_TITANIUM_DARK);
        return THEME_TITANIUM_LIGHT.equals(value) ? THEME_TITANIUM_LIGHT : THEME_TITANIUM_DARK;
    }

    public static String getThemePreference(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        return readTheme(prefs);
    }

    public static void setThemePreference(Context context, String theme) {
        String normalized = THEME_TITANIUM_LIGHT.equals(theme) ? THEME_TITANIUM_LIGHT : THEME_TITANIUM_DARK;
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putString(KEY_THEME, normalized).apply();
    }

    public String getHudTheme() {
        return hudTheme;
    }

    public void setHudTheme(String theme, boolean save) {
        String normalized = THEME_TITANIUM_LIGHT.equals(theme) ? THEME_TITANIUM_LIGHT : THEME_TITANIUM_DARK;
        if (save) prefs.edit().putString(KEY_THEME, normalized).apply();
        if (normalized.equals(hudTheme)) return;
        hudTheme = normalized;
        applyThemePalette();
        refreshPaintsAfterTheme();
        requestRelayout();
    }

    private void applyThemePalette() {
        boolean light = THEME_TITANIUM_LIGHT.equals(hudTheme);
        if (!light) {
            C_BG = 0xFF0B0B0E;
            C_BORDER = 0xFFFFFFFF;
            bgAlphaBase = 212;
            borderAlphaBase = 34;
            C_WHITE = 0xFFF5F5F7;
            C_MUTED = 0xFFA1A1A6;
            C_TERTIARY = 0xFF6E6E73;
            C_HAIRLINE = 0x14FFFFFF;
            C_SPECULAR = 0x26FFFFFF;
            C_GPU_USAGE = 0xFF7DD3FC;
            C_CPU = 0xFFA5B4FC;
            C_RAM = 0xFF7DD8C8;
            C_BATT = 0xFF93C5FD;
            C_CHG = 0xFFA1A1A6;
            C_TEMP = C_WHITE;
            C_FPS = C_WHITE;
            C_FPS_FG = C_GPU_USAGE;
            C_FG_CURVE = 0xFF4ADE80;
            C_REND = 0xFFA1A1A6;
            C_GPU_NAME = 0xFF6E6E73;
            C_SEP = C_TERTIARY;
            C_WARN = 0xFFF0B56A;
            C_HOT = 0xFFEF7D75;
            C_BADGE_BG = 0x00000000;
            C_BADGE_FG = C_TERTIARY;
            C_LSFG_BG = 0x00000000;
            C_LSFG_FG = C_GPU_USAGE;
            C_GRAPH_BG = 0x00000000;
            C_GRAPH_GRID60 = 0x12FFFFFF;
            C_GRAPH_GRID30 = 0x0AFFFFFF;
        } else {
            C_BG = 0xFFEEF0F4;
            C_BORDER = 0xFF1D1D1F;
            bgAlphaBase = 176;
            borderAlphaBase = 34;
            C_WHITE = 0xFF1C1C1E;
            C_MUTED = 0xFF55565B;
            C_TERTIARY = 0xFF6E6F75;
            C_HAIRLINE = 0x161D1D1F;
            C_SPECULAR = 0x8CFFFFFF;
            C_GPU_USAGE = 0xFF0A84C8;
            C_CPU = 0xFF5B6FD6;
            C_RAM = 0xFF168F86;
            C_BATT = 0xFF5D7F9E;
            C_CHG = 0xFF55565B;
            C_TEMP = C_WHITE;
            C_FPS = C_WHITE;
            C_FPS_FG = C_GPU_USAGE;
            C_FG_CURVE = 0xFF15803D;
            C_REND = 0xFF55565B;
            C_GPU_NAME = 0xFF6E6F75;
            C_SEP = C_TERTIARY;
            C_WARN = 0xFFB97712;
            C_HOT = 0xFFC0392F;
            C_BADGE_BG = 0x00000000;
            C_BADGE_FG = C_TERTIARY;
            C_LSFG_BG = 0x00000000;
            C_LSFG_FG = C_GPU_USAGE;
            C_GRAPH_BG = 0x00000000;
            C_GRAPH_GRID60 = 0x141D1D1F;
            C_GRAPH_GRID30 = 0x0C1D1D1F;
        }
        lastBgAlpha = -1;
        specularShader = null;
        specularShaderWidth = -1f;
    }

    private void refreshPaintsAfterTheme() {
        if (pBg != null) pBg.setColor(C_BG);
        if (pBorder != null) pBorder.setColor(C_BORDER);
        if (pVal != null) pVal.setColor(C_WHITE);
        if (pDynVal != null) pDynVal.setColor(C_WHITE);
        if (pMuted != null) pMuted.setColor(C_MUTED);
        if (pRend != null) pRend.setColor(C_REND);
        if (pGpuName != null) pGpuName.setColor(C_GPU_NAME);
        if (pCaps != null) pCaps.setColor(C_MUTED);
        if (pFpsNum != null) pFpsNum.setColor(C_WHITE);
        if (pFpsUnit != null) pFpsUnit.setColor(C_TERTIARY);
        if (pHeroSide != null) pHeroSide.setColor(C_MUTED);
        if (pMetricLabel != null) pMetricLabel.setColor(C_TERTIARY);
        if (pMetricValue != null) pMetricValue.setColor(C_WHITE);
        if (pBarFps != null) pBarFps.setColor(C_WHITE);
        if (pBarUnit != null) pBarUnit.setColor(C_TERTIARY);
        if (pBarItem != null) pBarItem.setColor(C_MUTED);
        if (pBarLabel != null) pBarLabel.setColor(C_TERTIARY);
        if (pBarAccent != null) pBarAccent.setColor(C_GPU_USAGE);
        if (pGenerated != null) pGenerated.setColor(C_FPS_FG);
        if (pGraphLine != null) pGraphLine.setColor(C_FPS_FG);
        if (pGraphLineOut != null) pGraphLineOut.setColor(C_FG_CURVE);
        if (pFps != null) pFps.setColor(C_FPS);
    }

    private void initPaints(float density) {
        Typeface sans = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL);
        Typeface sansMedium = Typeface.create("sans-serif-medium", Typeface.NORMAL);
        Typeface sansLight = Typeface.create("sans-serif-light", Typeface.NORMAL);
        applyThemePalette();

        pBg.setStyle(Paint.Style.FILL);
        pBg.setColor(C_BG);

        pBorder.setStyle(Paint.Style.STROKE);
        pBorder.setStrokeWidth(Math.max(1f, 0.75f * density));
        pBorder.setColor(C_BORDER);

        pRule.setStyle(Paint.Style.FILL);
        pRule.setColor(C_HAIRLINE);

        pSpecular.setStyle(Paint.Style.STROKE);
        pSpecular.setStrokeWidth(Math.max(1f, density * 0.75f));

        pBadgeBg.setStyle(Paint.Style.FILL);
        pBadgeText.setTextSize(8.5f * density);
        pBadgeText.setTypeface(sansMedium);
        pBadgeText.setLetterSpacing(0.12f);
        pBadgeText.setColor(C_TERTIARY);

        pGraphBg.setStyle(Paint.Style.FILL);
        pGraphBg.setColor(C_GRAPH_BG);
        pGraphGrid.setStyle(Paint.Style.STROKE);
        pGraphGrid.setStrokeWidth(Math.max(1f, 0.75f * density));
        pGraphLine.setStyle(Paint.Style.STROKE);
        pGraphLine.setStrokeWidth(Math.max(1.25f * density, 1.25f));
        pGraphLine.setStrokeCap(Paint.Cap.ROUND);
        pGraphLine.setStrokeJoin(Paint.Join.ROUND);
        pGraphLineOut.setStyle(Paint.Style.STROKE);
        pGraphLineOut.setStrokeWidth(Math.max(1.45f * density, 1.45f));
        pGraphLineOut.setStrokeCap(Paint.Cap.ROUND);
        pGraphLineOut.setStrokeJoin(Paint.Join.ROUND);
        pGraphLineOut.setColor(C_FG_CURVE);
        pGraphFill.setStyle(Paint.Style.FILL);
        pGraphLabel.setTextSize(8f * density);
        pGraphLabel.setTypeface(sans);
        pGraphLabel.setColor(C_TERTIARY);

        pCaps.setTextSize(8.5f * density);
        pCaps.setTypeface(sansMedium);
        pCaps.setLetterSpacing(0.12f);
        pCaps.setColor(C_MUTED);

        pFpsNum.setTextSize(31f * density);
        pFpsNum.setTypeface(sansLight);
        pFpsNum.setLetterSpacing(-0.035f);
        pFpsNum.setColor(C_WHITE);

        pFpsUnit.setTextSize(8.5f * density);
        pFpsUnit.setTypeface(sansMedium);
        pFpsUnit.setLetterSpacing(0.14f);
        pFpsUnit.setColor(C_TERTIARY);

        pHeroSide.setTextSize(9.5f * density);
        pHeroSide.setTypeface(sans);
        pHeroSide.setColor(C_MUTED);

        pMetricLabel.setTextSize(8.5f * density);
        pMetricLabel.setTypeface(sansMedium);
        pMetricLabel.setLetterSpacing(0.12f);
        pMetricLabel.setColor(C_TERTIARY);

        pMetricValue.setTextSize(10.5f * density);
        pMetricValue.setTypeface(sansMedium);
        pMetricValue.setColor(C_WHITE);

        pBarFps.setTextSize(15f * density);
        pBarFps.setTypeface(sansMedium);
        pBarFps.setLetterSpacing(-0.025f);
        pBarFps.setColor(C_WHITE);

        pBarUnit.setTextSize(8f * density);
        pBarUnit.setTypeface(sansMedium);
        pBarUnit.setLetterSpacing(0.13f);
        pBarUnit.setColor(C_TERTIARY);

        pBarItem.setTextSize(9.5f * density);
        pBarItem.setTypeface(sans);
        pBarItem.setColor(C_MUTED);

        pBarLabel.setTextSize(8f * density);
        pBarLabel.setTypeface(sansMedium);
        pBarLabel.setLetterSpacing(0.10f);
        pBarLabel.setColor(C_TERTIARY);

        pBarAccent.setTextSize(8.5f * density);
        pBarAccent.setTypeface(sansMedium);
        pBarAccent.setLetterSpacing(0.10f);
        pBarAccent.setColor(C_GPU_USAGE);

        pDot.setStyle(Paint.Style.FILL);
        pGraphGlow.setStyle(Paint.Style.FILL);

        pGenerated.setTextSize(9.5f * density);
        pGenerated.setTypeface(sansMedium);
        pGenerated.setColor(C_FPS_FG);

        pDynVal.setTextSize(TS); pDynVal.setTypeface(sansMedium); pDynVal.setColor(C_WHITE);
        pMuted.setTextSize(TSR); pMuted.setTypeface(sans); pMuted.setColor(C_MUTED);

        pVal.setTextSize(TS); pVal.setTypeface(sansMedium); pVal.setColor(C_WHITE);
        pGpuName.setTextSize(8.5f * density); pGpuName.setTypeface(sansMedium); pGpuName.setLetterSpacing(0.11f); pGpuName.setColor(C_GPU_NAME);
        pGpuUsage.setTextSize(8.5f * density); pGpuUsage.setTypeface(sansMedium); pGpuUsage.setColor(C_GPU_USAGE);
        pCpu.setTextSize(8.5f * density); pCpu.setTypeface(sansMedium); pCpu.setColor(C_CPU);
        pBat.setTextSize(8.5f * density); pBat.setTypeface(sansMedium); pBat.setColor(C_BATT);
        pTmp.setTextSize(TS); pTmp.setTypeface(sansMedium); pTmp.setColor(C_TEMP);
        pFps.setTextSize(TS); pFps.setTypeface(sansMedium); pFps.setColor(C_FPS);
        pRend.setTextSize(8.5f * density); pRend.setTypeface(sansMedium); pRend.setLetterSpacing(0.11f); pRend.setColor(C_REND);
        pRam.setTextSize(8.5f * density); pRam.setTypeface(sansMedium); pRam.setColor(C_RAM);
        pSep.setTextSize(TS); pSep.setTypeface(sans); pSep.setColor(C_SEP);
        pChg.setTextSize(TSR); pChg.setTypeface(sans); pChg.setColor(C_CHG);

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
        wValFps = pBarFps.measureText("999") + pBarUnit.measureText(" FPS") + 8f * density;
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
        snapOutputFps = frameGenerationActive ? ((frames + generated) * 1_000_000_000f / dt) : snapFps;
        snapDisplayFps = frameGenDisplayFps(snapFps, snapOutputFps, frameGenerationActive);
        float outputRatio = frameGenCurveRatio(frames, generated, frameGenerationActive);
        fpsDetailText = frameGenerationActive ? "Native " + Math.max(0, Math.round(snapFps)) : "";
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
                if (outputRatio > 1.01f) {
                    for (int i = 0; i < gCount; i++) {
                        graphOutputSamples[i] = outputFrameTimeMs(graphSamples[i], outputRatio);
                    }
                    graphFgCount = gCount;
                } else {
                    graphFgCount = 0;
                }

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
                graphFgCount = 0;
                strOnePctLow = "--";
                strFrameTime = "--ms";
            }
        }

        strFps = Integer.toString(Math.max(0, Math.round(snapDisplayFps)));
        String fpsDisplay = strFps + fpsDetailText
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
            tl.onSample(snapFps, snapOutputFps, snapOnePctLow, powerW, tempC,
                    frameGenerationActive, frameGenTag, gpuNameLabel, rendererLabel);
        }
    }

    /** Primary HUD readout: post-frame-generation output FPS when active, otherwise native FPS. */
    static float frameGenDisplayFps(float nativeFps, float outputFps, boolean active) {
        return active ? outputFps : nativeFps;
    }

    /** Frame time in milliseconds to FPS for the HUD graph (higher values plot higher on screen). */
    static float frameTimeToFps(float frameTimeMs) {
        return 1000f / Math.max(1f, frameTimeMs);
    }

    /** Ratio of post-frame-generation output frames to source/native frames in a sample window. */
    static float frameGenCurveRatio(int nativeFrames, long generatedFrames, boolean active) {
        if (!active || nativeFrames <= 0 || generatedFrames <= 0) return 1f;
        float ratio = (nativeFrames + generatedFrames) / (float) nativeFrames;
        return ratio > 1.01f ? ratio : 1f;
    }

    /** Effective post-frame-generation frame interval in milliseconds, matching the frametime graph scale. */
    static float outputFrameTimeMs(float nativeFrameMs, float ratio) {
        if (!(ratio > 1.01f) || !(nativeFrameMs > 0f)) return nativeFrameMs;
        return Math.max(1f, Math.min(200f, nativeFrameMs / ratio));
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

    private void ensureSpecularShader(float width) {
        if (specularShader != null && Math.abs(specularShaderWidth - width) < 0.5f) return;
        specularShaderWidth = width;
        specularShader = new LinearGradient(
                0, 0, width, 0,
                new int[]{0x00000000, C_SPECULAR, 0x00000000},
                new float[]{0f, 0.5f, 1f},
                Shader.TileMode.CLAMP);
    }

    private void drawGlassBackground(Canvas canvas, float width, float height, float corner) {
        bgRect.set(0.5f, 0.5f, width - 0.5f, height - 0.5f);
        canvas.drawRoundRect(bgRect, corner, corner, pBg);
        canvas.drawRoundRect(bgRect, corner, corner, pBorder);
        float inset = Math.min(16f * DENSITY, width * 0.25f);
        float specW = width - inset * 2f;
        if (specW > 4f) {
            ensureSpecularShader(specW);
            pSpecular.setShader(specularShader);
            canvas.drawLine(inset, 0.75f, width - inset, 0.75f, pSpecular);
            pSpecular.setShader(null);
        }
    }

    private float graphMaxFps(int count, boolean showOutput) {
        float peak = 30f;
        for (int i = 0; i < count; i++) {
            peak = Math.max(peak, frameTimeToFps(graphSamples[i]));
        }
        if (showOutput) {
            for (int i = 0; i < graphFgCount; i++) {
                peak = Math.max(peak, frameTimeToFps(graphOutputSamples[i]));
            }
        }
        if (peak <= 120f) return 120f;
        if (peak <= 180f) return 180f;
        if (peak <= 240f) return 240f;
        return Math.min(600f, (float) (Math.ceil(peak / 60f) * 60f));
    }

    private void drawFpsGraph(Canvas canvas, float left, float top, float width, float height) {
        int count = graphCount;
        if (count < 2) {
            pGraphLabel.setColor(C_TERTIARY);
            canvas.drawText("Framerate", left + 2f * DENSITY, top + height * 0.62f, pGraphLabel);
            return;
        }
        boolean showOutput = frameGenerationActive && graphFgCount >= 2 && graphFgCount == count;
        float maxFps = graphMaxFps(count, showOutput);
        float plotLeft = left;
        float plotW = Math.max(4f, width);
        float plotTop = top + (showOutput ? 12f : 1.5f) * DENSITY;
        float plotH = Math.max(4f, height - (showOutput ? 13.5f : 3f) * DENSITY);
        float plotBottom = plotTop + plotH;
        float stepX = plotW / Math.max(1, GRAPH_POINTS - 1);
        int startIdx = GRAPH_POINTS - count;

        // Reference guides at half and quarter of the selected FPS range (120 => 60 / 30 FPS).
        float yMid = plotTop + plotH * 0.5f;
        float yLow = plotTop + plotH * 0.75f;
        pGraphGrid.setColor(C_GRAPH_GRID60);
        canvas.drawLine(plotLeft, yMid, plotLeft + plotW, yMid, pGraphGrid);
        pGraphGrid.setColor(C_GRAPH_GRID30);
        canvas.drawLine(plotLeft, yLow, plotLeft + plotW, yLow, pGraphGrid);

        graphPath.reset();
        graphFillPath.reset();
        float firstX = plotLeft + startIdx * stepX;
        float lastX = firstX;
        for (int i = 0; i < count; i++) {
            float fps = Math.max(0f, Math.min(maxFps, frameTimeToFps(graphSamples[i])));
            float px = plotLeft + (startIdx + i) * stepX;
            float py = plotTop + plotH * (1f - fps / maxFps);
            if (i == 0) {
                graphPath.moveTo(px, py);
                graphFillPath.moveTo(px, plotBottom);
                graphFillPath.lineTo(px, py);
            } else {
                graphPath.lineTo(px, py);
                graphFillPath.lineTo(px, py);
            }
            lastX = px;
        }
        graphFillPath.lineTo(lastX, plotBottom);
        graphFillPath.close();

        int lineColor = C_FPS_FG;
        pGraphFill.setShader(new LinearGradient(
                0, plotTop, 0, plotBottom,
                Color.argb(54, Color.red(lineColor), Color.green(lineColor), Color.blue(lineColor)),
                Color.argb(0, Color.red(lineColor), Color.green(lineColor), Color.blue(lineColor)),
                Shader.TileMode.CLAMP));
        canvas.drawPath(graphFillPath, pGraphFill);
        pGraphLine.setColor(lineColor);
        canvas.drawPath(graphPath, pGraphLine);
        drawGraphOutputCurve(canvas, plotLeft, plotTop, plotW, plotH, maxFps, stepX, startIdx);
        drawGraphLegend(canvas, plotLeft, top);
    }

    private void drawGraphOutputCurve(Canvas canvas, float left, float top, float width, float height,
                                      float maxFps, float stepX, int startIdx) {
        if (!frameGenerationActive || graphFgCount < 2 || graphFgCount != graphCount) return;
        graphOutputPath.reset();
        for (int i = 0; i < graphFgCount; i++) {
            float fps = Math.max(0f, Math.min(maxFps, frameTimeToFps(graphOutputSamples[i])));
            float px = left + (startIdx + i) * stepX;
            float py = top + height * (1f - fps / maxFps);
            if (i == 0) graphOutputPath.moveTo(px, py);
            else graphOutputPath.lineTo(px, py);
        }
        pGraphLineOut.setColor(C_FG_CURVE);
        canvas.drawPath(graphOutputPath, pGraphLineOut);
    }

    private void drawGraphLegend(Canvas canvas, float left, float top) {
        if (!frameGenerationActive || graphFgCount < 2 || graphFgCount != graphCount) return;
        float baseY = top + 7f * DENSITY;
        float x = left + 2f * DENSITY;
        float seg = 8f * DENSITY;
        pGraphLine.setColor(C_FPS_FG);
        canvas.drawLine(x, baseY, x + seg, baseY, pGraphLine);
        x += seg + 3f * DENSITY;
        pGraphLabel.setColor(C_FPS_FG);
        String nativeLabel = "Native";
        canvas.drawText(nativeLabel, x, baseY + 2.5f * DENSITY, pGraphLabel);
        x += pGraphLabel.measureText(nativeLabel) + 7f * DENSITY;
        pGraphLineOut.setColor(C_FG_CURVE);
        canvas.drawLine(x, baseY, x + seg, baseY, pGraphLineOut);
        x += seg + 3f * DENSITY;
        pGraphLabel.setColor(C_FG_CURVE);
        String fgLabel = (frameGenTag == null || frameGenTag.isEmpty()) ? "FG" : frameGenTag;
        canvas.drawText(fgLabel, x, baseY + 2.5f * DENSITY, pGraphLabel);
    }

    private void drawSparkline(Canvas canvas, float left, float top, float width, float height) {
        int count = graphCount;
        if (count < 2) {
            pGraphGrid.setColor(C_GRAPH_GRID60);
            canvas.drawLine(left, top + height * 0.6f, left + width, top + height * 0.6f, pGraphGrid);
            return;
        }
        boolean showOutput = frameGenerationActive && graphFgCount >= 2 && graphFgCount == count;
        float maxFps = graphMaxFps(count, showOutput);
        float stepX = width / Math.max(1, GRAPH_POINTS - 1);
        int startIdx = GRAPH_POINTS - count;
        pGraphGrid.setColor(C_GRAPH_GRID60);
        canvas.drawLine(left, top + height * 0.5f, left + width, top + height * 0.5f, pGraphGrid);

        graphPath.reset();
        graphFillPath.reset();
        float lastX = left;
        for (int i = 0; i < count; i++) {
            float fps = Math.max(0f, Math.min(maxFps, frameTimeToFps(graphSamples[i])));
            float px = left + (startIdx + i) * stepX;
            float py = top + height * (1f - fps / maxFps);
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
        int lineColor = C_FPS_FG;
        pGraphFill.setShader(new LinearGradient(
                0, top, 0, top + height,
                Color.argb(40, Color.red(lineColor), Color.green(lineColor), Color.blue(lineColor)),
                Color.argb(0, Color.red(lineColor), Color.green(lineColor), Color.blue(lineColor)),
                Shader.TileMode.CLAMP));
        canvas.drawPath(graphFillPath, pGraphFill);
        pGraphLine.setColor(lineColor);
        canvas.drawPath(graphPath, pGraphLine);
        drawGraphOutputCurve(canvas, left, top, width, height, maxFps, stepX, startIdx);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (getVisibility() != VISIBLE) return;

        try {
            int targetAlpha = (int) (bgAlphaBase * hudAlpha);
            if (targetAlpha != lastBgAlpha) {
                pBg.setAlpha(targetAlpha);
                pBorder.setAlpha(Math.min(255, (int) (borderAlphaBase * hudAlpha)));
                lastBgAlpha = targetAlpha;
            }

            if (vertical) drawVertical(canvas);
            else drawHorizontal(canvas);
        } catch (Exception ignored) {}
    }

    private float drawBarSeparator(Canvas canvas, float x, float centerY) {
        x += 9f * DENSITY;
        pRule.setColor(C_HAIRLINE);
        canvas.drawRect(x, centerY - 7f * DENSITY,
                x + Math.max(1f, 0.75f * DENSITY), centerY + 7f * DENSITY, pRule);
        return x + 9f * DENSITY;
    }

    private float drawBarMetric(Canvas canvas, float x, float centerY, float baseline,
                                int accentColor, String label, String value, int valueColor) {
        pDot.setColor(accentColor);
        canvas.drawCircle(x + 1.5f * DENSITY, centerY, 1.5f * DENSITY, pDot);
        x += 3f * DENSITY + 4f * DENSITY;
        pBarLabel.setColor(C_TERTIARY);
        canvas.drawText(label, x, baseline, pBarLabel);
        x += pBarLabel.measureText(label) + 4f * DENSITY;
        pBarItem.setColor(valueColor);
        canvas.drawText(value, x, baseline, pBarItem);
        x += pBarItem.measureText(value);
        return x;
    }

    private void drawHorizontal(Canvas canvas) {
        float height = getHeight();
        float width = Math.min(getWidth(), measureHorizontalContent());
        float centerY = height * 0.5f;
        float barBaseline = centerY + 5.2f * DENSITY;
        float itemBaseline = centerY + 3.3f * DENSITY;
        drawGlassBackground(canvas, width, height, 13f * DENSITY);

        float x = 13f * DENSITY;
        boolean any = false;

        if ((showMask & SHOW_FPS) != 0) {
            pDot.setColor(C_GPU_USAGE);
            canvas.drawCircle(x + 2f * DENSITY, centerY, 2f * DENSITY, pDot);
            x += 4f * DENSITY + 8f * DENSITY;
            pBarFps.setColor(colorForFps(snapDisplayFps));
            canvas.drawText(strFps, x, barBaseline, pBarFps);
            x += pBarFps.measureText(strFps) + 4f * DENSITY;
            pBarUnit.setColor(C_TERTIARY);
            canvas.drawText("FPS", x, itemBaseline, pBarUnit);
            x += pBarUnit.measureText("FPS");
            if (frameGenerationActive) {
                if (!fpsDetailText.isEmpty()) {
                    x += 6f * DENSITY;
                    pGenerated.setColor(C_FPS_FG);
                    canvas.drawText(fpsDetailText, x, itemBaseline, pGenerated);
                    x += pGenerated.measureText(fpsDetailText);
                }
                String fg = frameGenTag + " " + frameGenMultiplier + "×";
                x += 6f * DENSITY;
                pBarAccent.setColor(C_GPU_USAGE);
                canvas.drawText(fg, x, itemBaseline, pBarAccent);
                x += pBarAccent.measureText(fg);
            }
            any = true;
        }

        if ((showMask & SHOW_GRAPH) != 0) {
            if (any) x = drawBarSeparator(canvas, x, centerY);
            pBarLabel.setColor(C_TERTIARY);
            canvas.drawText("1%L", x, itemBaseline, pBarLabel);
            x += pBarLabel.measureText("1%L") + 4f * DENSITY;
            pBarItem.setColor(C_MUTED);
            canvas.drawText(strOnePctLow, x, itemBaseline, pBarItem);
            x += pBarItem.measureText(strOnePctLow) + 9f * DENSITY;
            pBarLabel.setColor(C_TERTIARY);
            canvas.drawText("FT", x, itemBaseline, pBarLabel);
            x += pBarLabel.measureText("FT") + 4f * DENSITY;
            pBarItem.setColor(C_MUTED);
            canvas.drawText(strFrameTime, x, itemBaseline, pBarItem);
            x += pBarItem.measureText(strFrameTime) + 6f * DENSITY;
            drawSparkline(canvas, x, centerY - 9f * DENSITY, 64f * DENSITY, 18f * DENSITY);
            x += 64f * DENSITY;
            any = true;
        }

        if ((showMask & SHOW_GPU_USAGE) != 0) {
            if (any) x = drawBarSeparator(canvas, x, centerY);
            x = drawBarMetric(canvas, x, centerY, itemBaseline, C_GPU_USAGE, "GPU", strGpu,
                    "N/A".equals(strGpu) ? C_MUTED : C_WHITE);
            any = true;
        }
        if ((showMask & (SHOW_CPU_USAGE | SHOW_CPU_TEMP)) != 0) {
            if (any) x = drawBarSeparator(canvas, x, centerY);
            String value = (showMask & SHOW_CPU_USAGE) != 0 ? strCpuUsage : "";
            if ((showMask & SHOW_CPU_TEMP) != 0) {
                if (!value.isEmpty()) value += " · ";
                value += strCpuTemp;
            }
            int valueColor = ((showMask & SHOW_CPU_USAGE) == 0) ? colorForTempC(snapCpuTemp) : C_WHITE;
            x = drawBarMetric(canvas, x, centerY, itemBaseline, C_CPU, "CPU", value, valueColor);
            any = true;
        }
        if ((showMask & SHOW_RAM) != 0) {
            if (any) x = drawBarSeparator(canvas, x, centerY);
            x = drawBarMetric(canvas, x, centerY, itemBaseline, C_RAM, lblRam.trim(), strRam,
                    "N/A".equals(strRam) ? C_MUTED : C_WHITE);
            any = true;
        }
        if ((showMask & SHOW_POWER) != 0 || ((showMask & SHOW_CHARGE_STATE) != 0 && snapCharging)) {
            if (any) x = drawBarSeparator(canvas, x, centerY);
            String value;
            if ((showMask & SHOW_POWER) != 0) {
                value = strPwr;
                if ((showMask & SHOW_CHARGE_STATE) != 0 && snapCharging) value += " · " + lblChg;
            } else {
                value = lblChg;
            }
            x = drawBarMetric(canvas, x, centerY, itemBaseline, C_BATT, lblPwr.trim(), value,
                    colorForPowerMw(snapMw));
            any = true;
        }
        if ((showMask & SHOW_BATTERY_TEMP) != 0) {
            if (any) x = drawBarSeparator(canvas, x, centerY);
            x = drawBarMetric(canvas, x, centerY, itemBaseline, C_TERTIARY, lblBat.trim(), strTmp,
                    colorForTempC(snapTmp));
        }
    }

    private float drawMetricRow(Canvas canvas, float left, float right, float top, float rowH,
                                int accentColor, String label, String value, int valueColor,
                                String suffix, int suffixColor, boolean last) {
        float centerY = top + rowH * 0.5f;
        float baseline = centerY + 3.3f * DENSITY;
        pDot.setColor(accentColor);
        canvas.drawCircle(left + 1.5f * DENSITY, centerY, 1.5f * DENSITY, pDot);
        pMetricLabel.setColor(C_TERTIARY);
        canvas.drawText(label, left + 8f * DENSITY, baseline, pMetricLabel);
        float mainW = pMetricValue.measureText(value);
        float suffixW = suffix.isEmpty() ? 0f : pMuted.measureText(suffix);
        float gap = suffix.isEmpty() ? 0f : 5f * DENSITY;
        float startX = right - mainW - suffixW - gap;
        pMetricValue.setColor(valueColor);
        canvas.drawText(value, startX, baseline, pMetricValue);
        if (!suffix.isEmpty()) {
            pMuted.setColor(suffixColor);
            canvas.drawText(suffix, startX + mainW + gap, baseline, pMuted);
        }
        if (!last) {
            pRule.setColor(C_HAIRLINE);
            canvas.drawRect(left, top + rowH - Math.max(1f, 0.5f * DENSITY), right, top + rowH, pRule);
        }
        return top + rowH;
    }

    private void drawVertical(Canvas canvas) {
        float padH = 14f * DENSITY;
        float padV = 11f * DENSITY;
        float width = Math.min(getWidth(), measureVerticalReserved());
        float height = getHeight();
        drawGlassBackground(canvas, width, height, CORNER);

        float x = padH;
        float y = padV;
        boolean showHeader = ((showMask & SHOW_RENDERER) != 0) || frameGenerationActive || ((showMask & SHOW_BADGE) != 0);
        if (showHeader) {
            float capsBaseline = y + 8.5f * DENSITY;
            if ((showMask & SHOW_RENDERER) != 0) {
                String backendTag = isNative ? "X++" : "X11";
                String tag = (strRend != null && !strRend.isEmpty())
                        ? backendTag + " · " + strRend.toUpperCase(Locale.US)
                        : backendTag;
                pCaps.setColor(C_MUTED);
                canvas.drawText(tag, x, capsBaseline, pCaps);
            }
            if (frameGenerationActive) {
                String fg = frameGenTag + " " + frameGenMultiplier + "×";
                float tw = pCaps.measureText(fg);
                float tx = width - padH - tw;
                pDot.setColor(C_GPU_USAGE);
                canvas.drawCircle(tx - 7f * DENSITY, capsBaseline - 3f * DENSITY, 1.8f * DENSITY, pDot);
                pCaps.setColor(C_MUTED);
                canvas.drawText(fg, tx, capsBaseline, pCaps);
            } else if ((showMask & SHOW_BADGE) != 0) {
                float tw = pCaps.measureText(lblBadge);
                pCaps.setColor(C_TERTIARY);
                canvas.drawText(lblBadge, width - padH - tw, capsBaseline, pCaps);
            }
            y += 8.5f * DENSITY + 9f * DENSITY;
        }

        if ((showMask & SHOW_FPS) != 0) {
            float heroBase = y + 29f * DENSITY;
            pFpsNum.setColor(colorForFps(snapDisplayFps));
            canvas.drawText(strFps, x, heroBase, pFpsNum);
            float fx = x + pFpsNum.measureText(strFps) + 6f * DENSITY;
            pFpsUnit.setColor(C_TERTIARY);
            canvas.drawText("FPS", fx, heroBase, pFpsUnit);
            fx += pFpsUnit.measureText("FPS");
            if (!fpsDetailText.isEmpty()) {
                pGenerated.setColor(C_FPS_FG);
                canvas.drawText(fpsDetailText.trim(), fx + 6f * DENSITY, heroBase, pGenerated);
            }
            if ((showMask & SHOW_GRAPH) != 0) {
                String line1 = "1%L " + strOnePctLow;
                String line2 = "FT " + strFrameTime;
                pHeroSide.setColor(C_MUTED);
                canvas.drawText(line1, width - padH - pHeroSide.measureText(line1), y + 11f * DENSITY, pHeroSide);
                canvas.drawText(line2, width - padH - pHeroSide.measureText(line2), y + 23f * DENSITY, pHeroSide);
            }
            y += 31f * DENSITY + 8f * DENSITY;
        }

        if ((showMask & SHOW_GRAPH) != 0) {
            drawFpsGraph(canvas, x, y, width - padH * 2f, GRAPH_H);
            y += GRAPH_H + 7f * DENSITY;
        }

        boolean hasGpuName = (showMask & SHOW_GPU_NAME) != 0 && !gpuNameLabel.isEmpty();
        if (hasGpuName) {
            pGpuName.setColor(C_TERTIARY);
            canvas.drawText(gpuNameLabel.toUpperCase(Locale.US), x, y + 8.5f * DENSITY, pGpuName);
            y += 8.5f * DENSITY + 7f * DENSITY;
        }

        boolean hasGpu = (showMask & SHOW_GPU_USAGE) != 0;
        boolean hasCpu = (showMask & (SHOW_CPU_USAGE | SHOW_CPU_TEMP)) != 0;
        boolean hasRam = (showMask & SHOW_RAM) != 0;
        boolean hasPower = (showMask & SHOW_POWER) != 0 || ((showMask & SHOW_CHARGE_STATE) != 0 && snapCharging);
        boolean hasBat = (showMask & SHOW_BATTERY_TEMP) != 0;
        int rowCount = (hasGpu ? 1 : 0) + (hasCpu ? 1 : 0) + (hasRam ? 1 : 0)
                + (hasPower ? 1 : 0) + (hasBat ? 1 : 0);
        if (rowCount > 0) {
            pRule.setColor(C_HAIRLINE);
            canvas.drawRect(x, y, width - padH, y + Math.max(1f, 0.75f * DENSITY), pRule);
            y += 1f * DENSITY + 3f * DENSITY;
            float rowH = 20f * DENSITY;
            int drawn = 0;
            if (hasGpu) {
                drawn++;
                y = drawMetricRow(canvas, x, width - padH, y, rowH, C_GPU_USAGE, "GPU", strGpu,
                        "N/A".equals(strGpu) ? C_MUTED : C_WHITE, "", C_MUTED, drawn == rowCount);
            }
            if (hasCpu) {
                drawn++;
                String main = (showMask & SHOW_CPU_USAGE) != 0 ? strCpuUsage : "";
                String suffix = "";
                if ((showMask & SHOW_CPU_TEMP) != 0) {
                    suffix = (main.isEmpty() ? "" : "· ") + strCpuTemp;
                }
                if (main.isEmpty()) { main = suffix; suffix = ""; }
                y = drawMetricRow(canvas, x, width - padH, y, rowH, C_CPU, "CPU", main,
                        C_WHITE, suffix, colorForTempC(snapCpuTemp), drawn == rowCount);
            }
            if (hasRam) {
                drawn++;
                y = drawMetricRow(canvas, x, width - padH, y, rowH, C_RAM, lblRam.trim(), strRam,
                        "N/A".equals(strRam) ? C_MUTED : C_WHITE, "", C_MUTED, drawn == rowCount);
            }
            if (hasPower) {
                drawn++;
                String main = (showMask & SHOW_POWER) != 0 ? strPwr : "";
                String suffix = "";
                if ((showMask & SHOW_CHARGE_STATE) != 0 && snapCharging) suffix = lblChg;
                if (main.isEmpty()) { main = suffix; suffix = ""; }
                y = drawMetricRow(canvas, x, width - padH, y, rowH, C_BATT, lblPwr.trim(), main,
                        colorForPowerMw(snapMw), suffix, C_MUTED, drawn == rowCount);
            }
            if (hasBat) {
                drawn++;
                y = drawMetricRow(canvas, x, width - padH, y, rowH, C_TERTIARY, lblBat.trim(), strTmp,
                        colorForTempC(snapTmp), "", C_MUTED, drawn == rowCount);
            }
        }
    }

    private float drawSep(Canvas canvas, float x, float baseline) {
        return 0f;
    }
    private float horizontalContentWidth(boolean reserved) {
        float width = 26f * DENSITY;
        float sep = Math.max(1f, 0.75f * DENSITY);
        boolean any = false;

        if ((showMask & SHOW_FPS) != 0) {
            width += 12f * DENSITY;
            width += (reserved ? pBarFps.measureText("999") : pBarFps.measureText(strFps))
                    + 4f * DENSITY + pBarUnit.measureText("FPS");
            if (frameGenerationActive) {
                if (!fpsDetailText.isEmpty()) {
                    width += 6f * DENSITY + pGenerated.measureText(fpsDetailText);
                }
                width += 6f * DENSITY + pBarAccent.measureText(frameGenTag + " " + frameGenMultiplier + "×");
            }
            any = true;
        }
        if ((showMask & SHOW_GRAPH) != 0) {
            if (any) width += 18f * DENSITY + sep;
            width += pBarLabel.measureText("1%L") + 4f * DENSITY
                    + (reserved ? pBarItem.measureText("999") : pBarItem.measureText(strOnePctLow))
                    + 9f * DENSITY;
            width += pBarLabel.measureText("FT") + 4f * DENSITY
                    + (reserved ? pBarItem.measureText("99.9ms") : pBarItem.measureText(strFrameTime))
                    + 6f * DENSITY;
            width += 64f * DENSITY;
            any = true;
        }
        if ((showMask & SHOW_GPU_USAGE) != 0) {
            if (any) width += 18f * DENSITY + sep;
            width += 7f * DENSITY + pBarLabel.measureText("GPU") + 4f * DENSITY
                    + (reserved ? pBarItem.measureText("100%") : pBarItem.measureText(strGpu));
            any = true;
        }
        if ((showMask & (SHOW_CPU_USAGE | SHOW_CPU_TEMP)) != 0) {
            if (any) width += 18f * DENSITY + sep;
            String value;
            if (reserved) {
                value = "100% · 150°C";
            } else {
                value = (showMask & SHOW_CPU_USAGE) != 0 ? strCpuUsage : "";
                if ((showMask & SHOW_CPU_TEMP) != 0) {
                    if (!value.isEmpty()) value += " · ";
                    value += strCpuTemp;
                }
            }
            width += 7f * DENSITY + pBarLabel.measureText("CPU") + 4f * DENSITY
                    + pBarItem.measureText(value);
            any = true;
        }
        if ((showMask & SHOW_RAM) != 0) {
            if (any) width += 18f * DENSITY + sep;
            width += 7f * DENSITY + pBarLabel.measureText(lblRam.trim()) + 4f * DENSITY
                    + (reserved ? pBarItem.measureText("100%") : pBarItem.measureText(strRam));
            any = true;
        }
        if ((showMask & SHOW_POWER) != 0 || ((showMask & SHOW_CHARGE_STATE) != 0 && snapCharging)) {
            if (any) width += 18f * DENSITY + sep;
            String value;
            if (reserved) {
                value = "99.9W · CHG";
            } else if ((showMask & SHOW_POWER) != 0) {
                value = strPwr;
                if ((showMask & SHOW_CHARGE_STATE) != 0 && snapCharging) value += " · " + lblChg;
            } else {
                value = lblChg;
            }
            width += 7f * DENSITY + pBarLabel.measureText(lblPwr.trim()) + 4f * DENSITY
                    + pBarItem.measureText(value);
            any = true;
        }
        if ((showMask & SHOW_BATTERY_TEMP) != 0) {
            if (any) width += 18f * DENSITY + sep;
            width += 7f * DENSITY + pBarLabel.measureText(lblBat.trim()) + 4f * DENSITY
                    + (reserved ? pBarItem.measureText("150°C") : pBarItem.measureText(strTmp));
        }
        return width;
    }

    private float measureHorizontalContent() {
        return horizontalContentWidth(false);
    }

    private float measureHorizontalReserved() {
        return horizontalContentWidth(true);
    }

    private float measureVerticalContent() {
        return measureVerticalReserved();
    }

    private float measureVerticalReserved() {
        float padH = 14f * DENSITY;
        float width = CARD_MIN_W;
        float headerW = padH * 2f;
        if ((showMask & SHOW_RENDERER) != 0) {
            String backendTag = isNative ? "X++" : "X11";
            String tag = (strRend != null && !strRend.isEmpty())
                    ? backendTag + " · " + strRend.toUpperCase(Locale.US)
                    : backendTag;
            headerW += pCaps.measureText(tag);
        }
        if (frameGenerationActive) {
            headerW += 7f * DENSITY + pCaps.measureText(frameGenTag + " " + frameGenMultiplier + "×") + 8f * DENSITY;
        } else if ((showMask & SHOW_BADGE) != 0) {
            headerW += pCaps.measureText(lblBadge) + 8f * DENSITY;
        }
        width = Math.max(width, headerW);

        if ((showMask & SHOW_FPS) != 0) {
            float rowW = padH * 2f + pFpsNum.measureText("999") + 6f * DENSITY + pFpsUnit.measureText("FPS");
            if (frameGenerationActive) {
                rowW += 6f * DENSITY + Math.max(pGenerated.measureText("Native 999"),
                        pGenerated.measureText(fpsDetailText));
            }
            if ((showMask & SHOW_GRAPH) != 0) {
                float sideW = Math.max(pHeroSide.measureText("1%L 999"), pHeroSide.measureText("FT 99.9ms"));
                rowW += 10f * DENSITY + sideW;
            }
            width = Math.max(width, rowW);
        }

        float maxLabel = 0f;
        float maxVal = 0f;
        if ((showMask & SHOW_GPU_USAGE) != 0) {
            maxLabel = Math.max(maxLabel, pMetricLabel.measureText("GPU"));
            maxVal = Math.max(maxVal, pMetricValue.measureText("100%"));
        }
        if ((showMask & (SHOW_CPU_USAGE | SHOW_CPU_TEMP)) != 0) {
            maxLabel = Math.max(maxLabel, pMetricLabel.measureText("CPU"));
            maxVal = Math.max(maxVal, pMetricValue.measureText("100%") + 5f * DENSITY + pMuted.measureText("· 150°C"));
        }
        if ((showMask & SHOW_RAM) != 0) {
            maxLabel = Math.max(maxLabel, pMetricLabel.measureText(lblRam.trim()));
            maxVal = Math.max(maxVal, pMetricValue.measureText("100%"));
        }
        if ((showMask & SHOW_POWER) != 0 || ((showMask & SHOW_CHARGE_STATE) != 0 && snapCharging)) {
            maxLabel = Math.max(maxLabel, pMetricLabel.measureText(lblPwr.trim()));
            maxVal = Math.max(maxVal, pMetricValue.measureText("99.9W") + 5f * DENSITY + pMuted.measureText(lblChg));
        }
        if ((showMask & SHOW_BATTERY_TEMP) != 0) {
            maxLabel = Math.max(maxLabel, pMetricLabel.measureText(lblBat.trim()));
            maxVal = Math.max(maxVal, pMetricValue.measureText("150°C"));
        }
        if (maxLabel > 0f) {
            width = Math.max(width, padH * 2f + 8f * DENSITY + maxLabel + 12f * DENSITY + maxVal);
        }
        return width;
    }

    private float measureVerticalHeight() {
        float padV = 11f * DENSITY;
        float h = padV;
        boolean hasHeader = ((showMask & SHOW_RENDERER) != 0) || frameGenerationActive || ((showMask & SHOW_BADGE) != 0);
        if (hasHeader) h += 8.5f * DENSITY + 9f * DENSITY;
        if ((showMask & SHOW_FPS) != 0) h += 31f * DENSITY + 8f * DENSITY;
        if ((showMask & SHOW_GRAPH) != 0) h += GRAPH_H + 7f * DENSITY;
        if ((showMask & SHOW_GPU_NAME) != 0 && !gpuNameLabel.isEmpty()) h += 8.5f * DENSITY + 7f * DENSITY;
        int rows = 0;
        if ((showMask & SHOW_GPU_USAGE) != 0) rows++;
        if ((showMask & (SHOW_CPU_USAGE | SHOW_CPU_TEMP)) != 0) rows++;
        if ((showMask & SHOW_RAM) != 0) rows++;
        if ((showMask & SHOW_POWER) != 0 || ((showMask & SHOW_CHARGE_STATE) != 0 && snapCharging)) rows++;
        if ((showMask & SHOW_BATTERY_TEMP) != 0) rows++;
        if (rows > 0) h += 1f * DENSITY + 3f * DENSITY + rows * 20f * DENSITY;
        h += padV;
        return Math.max(38f * DENSITY, h);
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        float width = vertical ? Math.max(CARD_MIN_W, measureVerticalReserved()) : measureHorizontalReserved();
        float height = vertical ? measureVerticalHeight() : 38f * DENSITY;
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
                    .putString(KEY_THEME, THEME_TITANIUM_DARK)
                    .apply();
            hudTheme = THEME_TITANIUM_DARK;
            applyThemePalette();
            refreshPaintsAfterTheme();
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
            frameGenMultiplier = Math.max(1, source.getFrameGenerationMultiplier());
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
        snapOutputFps = 0;
        snapDisplayFps = 0;
        fpsDetailText = "";
        lastFpsNs = 0;
        lastGeneratedFrames = 0;
        generatedCounterPrimed = false;
        frameGenerationActive = false;
        synchronized (ftLock) {
            ftHead = 0;
            ftCount = 0;
            lastFrameEventNs = 0L;
            graphCount = 0;
            graphFgCount = 0;
            Arrays.fill(graphOutputSamples, 0f);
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
