package com.winlator.cmod.widget;

import android.content.Context;
import android.content.SharedPreferences;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class HudPreferencesTest {
    private Context context;
    private SharedPreferences prefs;

    @Before public void reset() {
        context = RuntimeEnvironment.getApplication();
        prefs = context.getSharedPreferences(WinlatorHUD.PREFS, Context.MODE_PRIVATE);
        prefs.edit().clear().commit();
    }

    @Test public void editingBeforeFirstActivationDoesNotUndoDisabledMetricsDuringMigration() {
        WinlatorHUD.setOptionPreference(context, WinlatorHUD.SHOW_GPU_NAME, false);
        WinlatorHUD.setOptionPreference(context, WinlatorHUD.SHOW_BATTERY_TEMP, false);
        assertTrue(WinlatorHUD.isOptionEnabled(context, WinlatorHUD.SHOW_GPU_USAGE));
        assertFalse(WinlatorHUD.isOptionEnabled(context, WinlatorHUD.SHOW_GPU_NAME));
        assertFalse(WinlatorHUD.isOptionEnabled(context, WinlatorHUD.SHOW_BATTERY_TEMP));
        assertTrue(prefs.getBoolean("hud_show_v2", false));
    }

    @Test public void rapidIndependentTogglesPreserveTheLatestState() {
        WinlatorHUD.setOptionPreference(context, WinlatorHUD.SHOW_FPS, false);
        WinlatorHUD.setOptionPreference(context, WinlatorHUD.SHOW_RAM, false);
        WinlatorHUD.setOptionPreference(context, WinlatorHUD.SHOW_FPS, true);
        assertTrue(WinlatorHUD.isOptionEnabled(context, WinlatorHUD.SHOW_FPS));
        assertFalse(WinlatorHUD.isOptionEnabled(context, WinlatorHUD.SHOW_RAM));
        assertTrue(WinlatorHUD.isOptionEnabled(context, WinlatorHUD.SHOW_CPU_USAGE));
    }

    @Test public void frameGenCurveRatioReflectsActualGeneratedFrameShare() {
        assertEquals(1f, WinlatorHUD.frameGenCurveRatio(60, 0, true), 0.0001f);
        assertEquals(1f, WinlatorHUD.frameGenCurveRatio(60, 60, false), 0.0001f);
        assertEquals(2f, WinlatorHUD.frameGenCurveRatio(60, 60, true), 0.0001f);
        assertEquals(3f, WinlatorHUD.frameGenCurveRatio(30, 60, true), 0.0001f);
        assertEquals(1f, WinlatorHUD.frameGenCurveRatio(0, 60, true), 0.0001f);
    }

    @Test public void outputCurveFrameTimeStaysOnFrametimeGraphScale() {
        assertEquals(8.35f, WinlatorHUD.outputFrameTimeMs(16.7f, 2f), 0.001f);
        assertEquals(5.5667f, WinlatorHUD.outputFrameTimeMs(16.7f, 3f), 0.001f);
        assertEquals(16.7f, WinlatorHUD.outputFrameTimeMs(16.7f, 1f), 0.001f);
        assertEquals(200f, WinlatorHUD.outputFrameTimeMs(1000f, 2f), 0.001f);
        assertEquals(1f, WinlatorHUD.outputFrameTimeMs(1.5f, 2f), 0.001f);
    }

    @Test public void displayFpsAndCurvePreferOutputFpsWhileFrameGenIsActive() {
        assertEquals(120f, WinlatorHUD.frameGenDisplayFps(60f, 120f, true), 0.001f);
        assertEquals(60f, WinlatorHUD.frameGenDisplayFps(60f, 120f, false), 0.001f);
        float nativeFps = WinlatorHUD.frameTimeToFps(16.7f);
        float outputFps = WinlatorHUD.frameTimeToFps(WinlatorHUD.outputFrameTimeMs(16.7f, 2f));
        assertTrue("Frame-gen curve must plot above the native FPS curve", outputFps > nativeFps);
    }
}
