package com.winlator.cmod.inputcontrols;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.preference.PreferenceManager;

/**
 * Centralized configuration for Winlator Prism's Native Direct-Touch Engine.
 * Persists via default SharedPreferences so the in-game sidebar, TouchpadView,
 * and PrismTouchAssistPill stay synchronized across Full and Lite builds.
 */
public final class PrismTouchConfig {
    public static final int MODE_TOUCHPAD = 0;
    public static final int MODE_DIRECT_TOUCH = 1;
    public static final int MODE_RELATIVE_MOUSE = 2;

    public static final String KEY_LONG_PRESS_RIGHT_CLICK = "prism_touch_long_press_right_click";
    public static final String KEY_TOUCH_RIPPLE = "prism_touch_visual_ripple";
    public static final String KEY_ASSIST_PILL = "prism_touch_assist_pill";
    public static final String KEY_ASSIST_PILL_COLLAPSED = "prism_touch_assist_pill_collapsed";
    public static final String KEY_ASSIST_PILL_X_RATIO = "prism_touch_assist_pill_x_ratio";
    public static final String KEY_ASSIST_PILL_Y_RATIO = "prism_touch_assist_pill_y_ratio";

    private PrismTouchConfig() {}

    public static SharedPreferences prefs(Context context) {
        return PreferenceManager.getDefaultSharedPreferences(context);
    }

    public static boolean isLongPressRightClickEnabled(SharedPreferences prefs) {
        return prefs == null || prefs.getBoolean(KEY_LONG_PRESS_RIGHT_CLICK, true);
    }

    public static void setLongPressRightClickEnabled(SharedPreferences prefs, boolean enabled) {
        if (prefs == null) return;
        prefs.edit().putBoolean(KEY_LONG_PRESS_RIGHT_CLICK, enabled).apply();
    }

    public static boolean isTouchRippleEnabled(SharedPreferences prefs) {
        return prefs == null || prefs.getBoolean(KEY_TOUCH_RIPPLE, true);
    }

    public static void setTouchRippleEnabled(SharedPreferences prefs, boolean enabled) {
        if (prefs == null) return;
        prefs.edit().putBoolean(KEY_TOUCH_RIPPLE, enabled).apply();
    }

    public static boolean isAssistPillEnabled(SharedPreferences prefs) {
        return prefs == null || prefs.getBoolean(KEY_ASSIST_PILL, true);
    }

    public static void setAssistPillEnabled(SharedPreferences prefs, boolean enabled) {
        if (prefs == null) return;
        prefs.edit().putBoolean(KEY_ASSIST_PILL, enabled).apply();
    }

    public static boolean isAssistPillCollapsed(SharedPreferences prefs) {
        return prefs != null && prefs.getBoolean(KEY_ASSIST_PILL_COLLAPSED, false);
    }

    public static void setAssistPillCollapsed(SharedPreferences prefs, boolean collapsed) {
        if (prefs == null) return;
        prefs.edit().putBoolean(KEY_ASSIST_PILL_COLLAPSED, collapsed).apply();
    }

    public static float getAssistPillXRatio(SharedPreferences prefs) {
        if (prefs == null) return 0.96f;
        float v = prefs.getFloat(KEY_ASSIST_PILL_X_RATIO, 0.96f);
        return Float.isFinite(v) ? Math.max(0f, Math.min(1f, v)) : 0.96f;
    }

    public static float getAssistPillYRatio(SharedPreferences prefs) {
        if (prefs == null) return 0.50f;
        float v = prefs.getFloat(KEY_ASSIST_PILL_Y_RATIO, 0.50f);
        return Float.isFinite(v) ? Math.max(0f, Math.min(1f, v)) : 0.50f;
    }

    public static void saveAssistPillPosition(SharedPreferences prefs, float xRatio, float yRatio) {
        if (prefs == null) return;
        prefs.edit()
                .putFloat(KEY_ASSIST_PILL_X_RATIO, Math.max(0f, Math.min(1f, xRatio)))
                .putFloat(KEY_ASSIST_PILL_Y_RATIO, Math.max(0f, Math.min(1f, yRatio)))
                .apply();
    }
}
