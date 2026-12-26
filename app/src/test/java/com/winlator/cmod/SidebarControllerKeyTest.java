package com.winlator.cmod;

import android.view.InputDevice;
import android.view.KeyEvent;
import com.winlator.cmod.inputcontrols.ExternalController;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
public class SidebarControllerKeyTest {
    @Test public void controllerBackAndMenuMapToGamepadNotSidebar() {
        assertFalse(sidebar(KeyEvent.KEYCODE_BACK, 0, InputDevice.SOURCE_GAMEPAD));
        assertFalse(sidebar(KeyEvent.KEYCODE_MENU, 0, InputDevice.SOURCE_GAMEPAD));
        assertEquals(ExternalController.IDX_BUTTON_SELECT,
                ExternalController.getButtonIdxByKeyCode(KeyEvent.KEYCODE_BACK));
        assertEquals(ExternalController.IDX_BUTTON_START,
                ExternalController.getButtonIdxByKeyCode(KeyEvent.KEYCODE_MENU));
    }

    @Test public void selectKeyboardBackAndFallbackEventsRemainAvailableToNormalDispatch() {
        assertFalse(sidebar(KeyEvent.KEYCODE_BUTTON_SELECT, 0, InputDevice.SOURCE_GAMEPAD));
        assertFalse(sidebar(KeyEvent.KEYCODE_BACK, 0, InputDevice.SOURCE_KEYBOARD));
        assertFalse(sidebar(KeyEvent.KEYCODE_BACK, KeyEvent.FLAG_FALLBACK, InputDevice.SOURCE_GAMEPAD));
        assertTrue(sidebar(KeyEvent.KEYCODE_BUTTON_MODE, 0, InputDevice.SOURCE_GAMEPAD));
        assertTrue(sidebar(KeyEvent.KEYCODE_HOME, 0, InputDevice.SOURCE_GAMEPAD));
        assertFalse(sidebar(KeyEvent.KEYCODE_HOME, 0, InputDevice.SOURCE_KEYBOARD));
    }

    @Test public void keyboardEventsFromMixedSourcesAreNotRoutedToGamepad() {
        int source = InputDevice.SOURCE_KEYBOARD | InputDevice.SOURCE_GAMEPAD;
        assertFalse(ExternalController.isControllerKeyEvent(key(KeyEvent.KEYCODE_A, KeyEvent.ACTION_DOWN, 0, 0, source)));
        assertFalse(sidebar(KeyEvent.KEYCODE_BACK, 0, source));
        assertFalse(sidebar(KeyEvent.KEYCODE_HOME, 0, source));
        assertTrue(ExternalController.isControllerKeyEvent(key(KeyEvent.KEYCODE_BUTTON_A, KeyEvent.ACTION_DOWN, 0, 0, source)));
        assertTrue(ExternalController.isControllerKeyEvent(key(KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.ACTION_DOWN, 0, 0,
                InputDevice.SOURCE_GAMEPAD)));
    }

    private static boolean sidebar(int code, int flags, int source) {
        return XServerDisplayActivity.isSidebarKey(key(code, KeyEvent.ACTION_DOWN, 0, flags, source));
    }

    private static KeyEvent key(int code, int action, int repeats, int flags, int source) {
        return new KeyEvent(1, 1, action, code, repeats, 0, -1, 0, flags, source);
    }
}
