package com.winlator.cmod.core;

import com.winlator.cmod.display.PointerButton;
import com.winlator.cmod.math.Mathf;
import com.winlator.cmod.xserver.ScreenInfo;
import com.winlator.cmod.xserver.XKeycode;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class CoreModelPrimitivesTest {

    @Test
    public void keyValueSetPutAndGetUpdatesInPlace() {
        KeyValueSet set = new KeyValueSet("version=2.3.1,framerate=60");
        assertEquals("2.3.1", set.get("version"));
        assertEquals("60", set.get("framerate"));
        set.put("framerate", "120");
        set.put("async", "1");
        assertEquals("120", set.get("framerate"));
        assertTrue(set.getBoolean("async", false));
        assertEquals("version=2.3.1,framerate=120,async=1", set.toString());
    }

    @Test
    public void envVarsIgnoresMalformedTokensWithoutCrashing() {
        EnvVars env = new EnvVars("FOO=1 BADTOKEN =NOKEY BAR=two");
        assertEquals("1", env.get("FOO"));
        assertEquals("two", env.get("BAR"));
        assertFalse(env.has("BADTOKEN"));
        assertFalse(env.has(""));
    }

    @Test
    public void prismPathsAndNotificationIdsArePureJvm() {
        assertEquals("/mnt/sd/Winlator", PrismPaths.defaultWinlatorPath("/mnt/sd/"));
        assertEquals("/mnt/sd/Winlator/Shortcuts", PrismPaths.defaultShortcutExportPath("/mnt/sd"));
        assertEquals("warn,err,fixme", PrismPaths.DEFAULT_WINE_DEBUG_CHANNELS);
        assertEquals("Winlator", PrismNotificationIds.NOTIFICATION_CHANNEL_ID);
        assertEquals(100, PrismNotificationIds.MAIN_NOTIFICATION_ID);
        assertEquals(-1, PrismNotificationIds.SESSION_NOTIFICATION_ID);
    }

    @Test
    public void displayValueTypesAndMathWorkWithoutAndroid() {
        ScreenInfo info = new ScreenInfo("1280x720");
        assertEquals(1280, info.width);
        assertEquals(720, info.height);
        assertEquals((byte) 1, PointerButton.BUTTON_LEFT.code());
        assertEquals(1 << (1 + PointerButton.MAX_BUTTONS), PointerButton.BUTTON_LEFT.flag());
        assertEquals((byte) 9, XKeycode.KEY_ESC.id);
        assertEquals(10f, Mathf.clamp(25f, 0f, 10f), 0.001f);
    }
}
