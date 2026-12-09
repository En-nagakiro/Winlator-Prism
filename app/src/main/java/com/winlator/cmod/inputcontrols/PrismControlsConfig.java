package com.winlator.cmod.inputcontrols;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.preference.PreferenceManager;

/**
 * Centralized configuration for Winlator Prism's redesigned virtual controls engine.
 * All settings persist via default SharedPreferences so both the in-game sidebar
 * and main Input Controls screen stay instantaneously in sync across Full & Lite editions.
 */
public final class PrismControlsConfig {
    public static final String KEY_STYLE = "prism_controls_style";
    public static final String KEY_IDLE_FADE = "prism_controls_idle_fade";
    public static final String KEY_SLIDE_ACROSS = "prism_controls_slide_across";
    public static final String KEY_HAPTICS_ENABLED = "touchscreen_haptics_enabled";
    public static final String KEY_CAMERA_SENSITIVITY = "prism_controls_camera_sensitivity";

    public static final float CAMERA_SENSITIVITY_MIN = 0.3f;
    public static final float CAMERA_SENSITIVITY_MAX = 2.5f;
    public static final float CAMERA_SENSITIVITY_DEFAULT = 1.0f;

    public static final int STYLE_PRISM_GLASS = 0;
    public static final int STYLE_MINIMAL_OUTLINE = 1;
    public static final int STYLE_CLASSIC = 2;

    public static final long IDLE_FADE_DELAY_MS = 3000L;
    public static final float IDLE_FADE_MIN_MULTIPLIER = 0.36f;
    public static final long UTILITY_IDLE_FADE_DELAY_MS = 2500L;
    public static final float UTILITY_IDLE_FADE_MIN_MULTIPLIER = 0.20f;

    private PrismControlsConfig() {}

    public static int getStyle(SharedPreferences prefs) {
        if (prefs == null) return STYLE_PRISM_GLASS;
        int style = prefs.getInt(KEY_STYLE, STYLE_PRISM_GLASS);
        if (style < STYLE_PRISM_GLASS || style > STYLE_CLASSIC) return STYLE_PRISM_GLASS;
        return style;
    }

    public static int getStyle(Context context) {
        return getStyle(PreferenceManager.getDefaultSharedPreferences(context));
    }

    public static void setStyle(SharedPreferences prefs, int style) {
        if (prefs == null) return;
        int clamped = Math.max(STYLE_PRISM_GLASS, Math.min(STYLE_CLASSIC, style));
        prefs.edit().putInt(KEY_STYLE, clamped).apply();
    }

    public static boolean isIdleFadeEnabled(SharedPreferences prefs) {
        return prefs == null || prefs.getBoolean(KEY_IDLE_FADE, true);
    }

    public static void setIdleFadeEnabled(SharedPreferences prefs, boolean enabled) {
        if (prefs == null) return;
        prefs.edit().putBoolean(KEY_IDLE_FADE, enabled).apply();
    }

    public static boolean isSlideAcrossEnabled(SharedPreferences prefs) {
        return prefs == null || prefs.getBoolean(KEY_SLIDE_ACROSS, true);
    }

    public static void setSlideAcrossEnabled(SharedPreferences prefs, boolean enabled) {
        if (prefs == null) return;
        prefs.edit().putBoolean(KEY_SLIDE_ACROSS, enabled).apply();
    }

    public static boolean isHapticsEnabled(SharedPreferences prefs) {
        return prefs == null || prefs.getBoolean(KEY_HAPTICS_ENABLED, true);
    }

    public static void setHapticsEnabled(SharedPreferences prefs, boolean enabled) {
        if (prefs == null) return;
        prefs.edit().putBoolean(KEY_HAPTICS_ENABLED, enabled).apply();
    }

    public static float clampCameraSensitivity(float value) {
        if (Float.isNaN(value) || Float.isInfinite(value)) return CAMERA_SENSITIVITY_DEFAULT;
        return Math.max(CAMERA_SENSITIVITY_MIN, Math.min(CAMERA_SENSITIVITY_MAX, value));
    }

    public static float getCameraSensitivity(SharedPreferences prefs) {
        if (prefs == null) return CAMERA_SENSITIVITY_DEFAULT;
        return clampCameraSensitivity(prefs.getFloat(KEY_CAMERA_SENSITIVITY, CAMERA_SENSITIVITY_DEFAULT));
    }

    public static float getCameraSensitivity(Context context) {
        if (context == null) return CAMERA_SENSITIVITY_DEFAULT;
        return getCameraSensitivity(PreferenceManager.getDefaultSharedPreferences(context));
    }

    public static void setCameraSensitivity(SharedPreferences prefs, float value) {
        if (prefs == null) return;
        prefs.edit().putFloat(KEY_CAMERA_SENSITIVITY, clampCameraSensitivity(value)).apply();
    }
}
