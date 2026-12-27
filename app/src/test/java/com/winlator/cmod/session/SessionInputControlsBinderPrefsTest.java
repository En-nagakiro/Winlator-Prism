package com.winlator.cmod.session;

import android.content.SharedPreferences;
import android.view.View;

import androidx.preference.PreferenceManager;

import com.winlator.cmod.R;
import com.winlator.cmod.XServerDisplayActivity;
import com.winlator.cmod.inputcontrols.PrismControlsConfig;
import com.winlator.cmod.widget.InputControlsView;
import com.winlator.cmod.widget.SeekBar;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class SessionInputControlsBinderPrefsTest {

    @Test
    public void returningFromMainMenuReloadsSidebarPrefsInsteadOfOverwritingThem() {
        XServerDisplayActivity activity = Robolectric.buildActivity(XServerDisplayActivity.class).get();
        activity.setTheme(R.style.AppTheme);
        activity.setContentView(R.layout.xserver_display_activity);
        SharedPreferences preferences = PreferenceManager.getDefaultSharedPreferences(activity);
        preferences.edit()
                .putBoolean("show_touchscreen_controls_enabled", true)
                .putBoolean("touchscreen_timeout_enabled", false)
                .putBoolean(PrismControlsConfig.KEY_HAPTICS_ENABLED, true)
                .putBoolean(PrismControlsConfig.KEY_IDLE_FADE, true)
                .putBoolean(PrismControlsConfig.KEY_SLIDE_ACROSS, true)
                .putFloat("overlay_opacity", 0.85f)
                .commit();

        SessionInputControlsBinder binder = new SessionInputControlsBinder(activity);
        binder.initManager(preferences);
        InputControlsView controlsView = new InputControlsView(activity);
        controlsView.layout(0, 0, 2400, 1080);
        ReflectionHelpers.setField(binder, "inputControlsView", controlsView);
        binder.setupSidebarInputControls(preferences, null, 1.0f, null, () -> {}, intent -> {});

        View settingsButton = activity.findViewById(R.id.BTInputControlsSettings);
        assertTrue(settingsButton != null);
        settingsButton.performClick();

        // Values edited on MainActivity's Input Controls screen before returning to the game.
        preferences.edit()
                .putBoolean("touchscreen_timeout_enabled", true)
                .putBoolean(PrismControlsConfig.KEY_HAPTICS_ENABLED, false)
                .putBoolean(PrismControlsConfig.KEY_IDLE_FADE, false)
                .putBoolean(PrismControlsConfig.KEY_SLIDE_ACROSS, false)
                .putFloat("overlay_opacity", 0.42f)
                .commit();

        binder.onControlsEditorReturned();

        assertTrue(preferences.getBoolean("touchscreen_timeout_enabled", false));
        assertFalse(preferences.getBoolean(PrismControlsConfig.KEY_HAPTICS_ENABLED, true));
        assertFalse(preferences.getBoolean(PrismControlsConfig.KEY_IDLE_FADE, true));
        assertFalse(preferences.getBoolean(PrismControlsConfig.KEY_SLIDE_ACROSS, true));
        assertEquals(0.42f, preferences.getFloat("overlay_opacity", 0f), 0.001f);

        assertTrue(((android.widget.Switch) activity.findViewById(R.id.SWEnableTouchscreenTimeout)).isChecked());
        assertFalse(((android.widget.Switch) activity.findViewById(R.id.SWEnableTouchscreenHaptics)).isChecked());
        assertFalse(((android.widget.Switch) activity.findViewById(R.id.SWControlsIdleFade)).isChecked());
        assertFalse(((android.widget.Switch) activity.findViewById(R.id.SWControlsSlideAcross)).isChecked());
        SeekBar opacitySlider = activity.findViewById(R.id.SBControlsOpacity);
        assertEquals(42f, opacitySlider.getValue(), 0.001f);
        assertEquals(0.42f, controlsView.getOverlayOpacity(), 0.001f);
    }
}
