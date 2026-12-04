package com.winlator.cmod.xserver;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;

import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, shadows = WindowManagerDestroyOrderTest.DrawableShadow.class)
public class WindowManagerDestroyOrderTest {
    @Implements(value = Drawable.class, isInAndroidSdk = false)
    public static class DrawableShadow {
        @Implementation
        protected static void __staticInitializer__() {}

        @Implementation
        protected long allocate(int width, int height, int format) {
            return 1L;
        }
    }

    @Test
    public void triggerOnDestroyWindowRunsBeforeWindowAndSubwindowsAreRemoved() throws Exception {
        XServer xServer = new XServer(new ScreenInfo(1280, 720), "egl", null);
        WindowManager wm = xServer.windowManager;
        Window parent = wm.createWindow(100, wm.rootWindow, (short) 0, (short) 0, (short) 640, (short) 480,
                WindowAttributes.WindowClass.INPUT_OUTPUT, wm.drawableManager.getVisual(), (byte) 32, null);
        Window child = wm.createWindow(101, parent, (short) 10, (short) 10, (short) 100, (short) 100,
                WindowAttributes.WindowClass.INPUT_OUTPUT, wm.drawableManager.getVisual(), (byte) 32, null);
        assertNotNull(wm.getWindow(100));
        assertNotNull(wm.getWindow(101));

        AtomicBoolean callbackRan = new AtomicBoolean(false);
        AtomicBoolean stillRegisteredDuringCallback = new AtomicBoolean(false);
        AtomicBoolean parentAttachedDuringCallback = new AtomicBoolean(false);
        AtomicBoolean childStillPresentDuringCallback = new AtomicBoolean(false);

        wm.addOnWindowModificationListener(new WindowManager.OnWindowModificationListener() {
            @Override
            public void onDestroyWindow(Window window) {
                if (window.id == 100) {
                    callbackRan.set(true);
                    stillRegisteredDuringCallback.set(wm.getWindow(100) == window);
                    parentAttachedDuringCallback.set(window.getParent() == wm.rootWindow);
                    childStillPresentDuringCallback.set(wm.getWindow(101) == child);
                }
            }
        });

        wm.destroyWindow(100);

        assertTrue("onDestroyWindow must be invoked", callbackRan.get());
        assertTrue("window must still be registered when onDestroyWindow fires", stillRegisteredDuringCallback.get());
        assertTrue("window parent must still be attached when onDestroyWindow fires", parentAttachedDuringCallback.get());
        assertTrue("child window must still be present when onDestroyWindow fires", childStillPresentDuringCallback.get());
        assertNull("window must be removed after destroyWindow returns", wm.getWindow(100));
        assertNull("subwindow must be removed after destroyWindow returns", wm.getWindow(101));
    }
}
