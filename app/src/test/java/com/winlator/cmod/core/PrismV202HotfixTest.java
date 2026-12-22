package com.winlator.cmod.core;

import android.content.Context;
import android.content.pm.ActivityInfo;
import android.graphics.Rect;
import android.os.SystemClock;
import android.view.MotionEvent;

import com.winlator.cmod.MainActivity;
import com.winlator.cmod.XServerDisplayActivity;
import com.winlator.cmod.container.Container;
import com.winlator.cmod.container.Shortcut;
import com.winlator.cmod.display.AndroidDisplayInputSink;
import com.winlator.cmod.display.NativeDisplayInputSink;
import com.winlator.cmod.display.PointerButton;
import com.winlator.cmod.inputcontrols.Binding;
import com.winlator.cmod.inputcontrols.ControlElement;
import com.winlator.cmod.inputcontrols.ControlsProfile;
import com.winlator.cmod.inputcontrols.PrismGamepadMappingFixesTest;
import com.winlator.cmod.widget.InputControlsView;
import com.winlator.cmod.widget.TouchpadView;
import com.winlator.cmod.xenvironment.components.GuestProgramLauncherComponent;
import com.winlator.cmod.xserver.ScreenInfo;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;

import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, shadows = {
        PrismV202HotfixTest.NativeX11ViewShadow.class,
        com.winlator.cmod.container.AudioDriverMigrationTest.GpuShadow.class
})
public class PrismV202HotfixTest {
    @Implements(value = com.winlator.cmod.widget.NativeX11View.class, isInAndroidSdk = false)
    public static class NativeX11ViewShadow {
        @Implementation
        protected static void __staticInitializer__() {}
    }
    private Context context;

    @Before
    public void setUp() {
        context = RuntimeEnvironment.getApplication();
    }

    @Test
    public void bundledFexCoreIs2612Point1AndExtractsCleanly() throws Exception {
        assertEquals("2612.1", DefaultVersion.FEXCORE);

        File tempRoot = Files.createTempDirectory("fex26121-extract").toFile();
        try {
            boolean ok = TarCompressorUtils.extract(
                    TarCompressorUtils.Type.ZSTD,
                    context,
                    "fexcore/fexcore-2612.1.tzst",
                    tempRoot
            );
            assertTrue("fexcore-2612.1.tzst must extract cleanly", ok);
            File arm64ecDll = new File(tempRoot, "home/xuser/.wine/drive_c/windows/system32/libarm64ecfex.dll");
            File wow64Dll = new File(tempRoot, "home/xuser/.wine/drive_c/windows/system32/libwow64fex.dll");
            File arm64ecSo = new File(tempRoot, "usr/lib/wine/aarch64-unix/libarm64ecfex.so");
            File wow64So = new File(tempRoot, "usr/lib/wine/aarch64-unix/libwow64fex.so");
            assertTrue(arm64ecDll.isFile());
            assertTrue(wow64Dll.isFile());
            assertTrue(arm64ecSo.isFile());
            assertTrue(wow64So.isFile());
            // FEX-2612.1 built from official source with generic ARMv8.0 baseline tuning and #DE handling,
            // not the 4.3MB LSE-hardcoded StevenMXZ build
            assertEquals(5623808L, arm64ecDll.length());
            assertEquals(5029888L, wow64Dll.length());
            // Stripped ELF unix stubs (debug symbols stripped during APK slimming; unchanged from 2612)
            assertEquals(46872L, arm64ecSo.length());
            assertEquals(46872L, wow64So.length());
        } finally {
            FileUtils.delete(tempRoot);
        }
    }

    @Test
    public void remoteCatalogSkipsLseHardcodedStevenMxzFex2611_2612And2612Point1WhileKeeping2610() {
        String json = "["
                + "{\"type\":\"FEXCore\",\"verName\":\"2610\",\"verCode\":1,\"remoteUrl\":\"https://github.com/StevenMXZ/Winlator-Contents/raw/refs/heads/main/FEXCore/2610.wcp\"},"
                + "{\"type\":\"FEXCore\",\"verName\":\"2611\",\"verCode\":1,\"remoteUrl\":\"https://github.com/StevenMXZ/Winlator-Contents/raw/refs/heads/main/FEXCore/2611.wcp\"},"
                + "{\"type\":\"FEXCore\",\"verName\":\"2612\",\"verCode\":1,\"remoteUrl\":\"https://github.com/StevenMXZ/Winlator-Contents/raw/refs/heads/main/FEXCore/2612.wcp\"},"
                + "{\"type\":\"FEXCore\",\"verName\":\"2612.1\",\"verCode\":1,\"remoteUrl\":\"https://github.com/StevenMXZ/Winlator-Contents/raw/refs/heads/main/FEXCore/2612.1.wcp\"}"
                + "]";
        List<com.winlator.cmod.contents.ContentProfile> parsed =
                com.winlator.cmod.contents.ContentsManager.parseRemoteProfiles(json);
        assertEquals(1, parsed.size());
        assertEquals("2610", parsed.get(0).verName);
    }

    @Test
    public void retiredBundledFexCoreVersionsMigrateUnlessUserInstalledRemoteCopyExists() {
        assertEquals("2612.1", GuestProgramLauncherComponent.resolveEffectiveFexCoreVersion(null, false));
        assertEquals("2612.1", GuestProgramLauncherComponent.resolveEffectiveFexCoreVersion("", false));
        assertEquals("2612.1", GuestProgramLauncherComponent.resolveEffectiveFexCoreVersion("2611", false));
        assertEquals("2612.1", GuestProgramLauncherComponent.resolveEffectiveFexCoreVersion("2612", false));
        assertEquals("2611", GuestProgramLauncherComponent.resolveEffectiveFexCoreVersion("2611", true));
        assertEquals("2612", GuestProgramLauncherComponent.resolveEffectiveFexCoreVersion("2612", true));
        assertEquals("2610", GuestProgramLauncherComponent.resolveEffectiveFexCoreVersion("2610", true));
    }

    @Test
    public void sidebarDisplayModePersistsForShortcutAndContainerIncludingSoftStretch() throws Exception {
        File containerDir = Files.createTempDirectory("prism-display-mode").toFile();
        try {
            Container container = new Container(1);
            container.setRootDir(containerDir);
            container.setName("Test");
            File desktopDir = container.getDesktopDir();
            assertTrue(desktopDir.mkdirs() || desktopDir.isDirectory());

            File shortcutFile = new File(desktopDir, "Game.desktop");
            FileUtils.writeString(
                    shortcutFile,
                    "[Desktop Entry]\nName=Game\nExec=wine C:\\\\game.exe\nType=Application\n\n[Extra Data]\ngameSettingsSnapshot=1\n"
            );
            Shortcut shortcut = new Shortcut(container, shortcutFile);

            // Persist Soft Stretch (mode 2) on shortcut
            XServerDisplayActivity.persistSidebarDisplayMode(shortcut, container, 2);
            Shortcut reloaded = new Shortcut(container, shortcutFile);
            assertEquals(2, XServerDisplayActivity.resolvePersistedDisplayMode(reloaded, container, true));
            assertEquals(1, XServerDisplayActivity.resolvePersistedDisplayMode(reloaded, container, false));

            // Persist Fit (mode 0) on shortcut
            XServerDisplayActivity.persistSidebarDisplayMode(reloaded, container, 0);
            Shortcut reloadedFit = new Shortcut(container, shortcutFile);
            assertEquals(0, XServerDisplayActivity.resolvePersistedDisplayMode(reloadedFit, container, true));

            // Persist Full Stretch (mode 1) on container (no shortcut)
            XServerDisplayActivity.persistSidebarDisplayMode(null, container, 1);
            assertTrue(container.isFullscreenStretched());
            assertEquals(1, XServerDisplayActivity.resolvePersistedDisplayMode(null, container, true));

            // Persist Soft Stretch (mode 2) on container (no shortcut)
            XServerDisplayActivity.persistSidebarDisplayMode(null, container, 2);
            assertTrue(container.isFullscreenStretched());
            assertEquals(2, XServerDisplayActivity.resolvePersistedDisplayMode(null, container, true));
        } finally {
            FileUtils.delete(containerDir);
        }
    }

    @Test
    public void homeOrientationHorizontalUsesSensorLandscapeForTwoWayFlip() {
        assertEquals(
                ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE,
                MainActivity.resolveRequestedOrientation("horizontal", false)
        );
        assertEquals(
                ActivityInfo.SCREEN_ORIENTATION_PORTRAIT,
                MainActivity.resolveRequestedOrientation("vertical", false)
        );
        assertEquals(
                ActivityInfo.SCREEN_ORIENTATION_USER,
                MainActivity.resolveRequestedOrientation("auto", false)
        );
        assertEquals(
                ActivityInfo.SCREEN_ORIENTATION_LOCKED,
                MainActivity.resolveRequestedOrientation("auto", true)
        );
    }

    private InputControlsView createSizedControlsView(int width, int height, TouchpadView touchpad, AndroidDisplayInputSink inputSink) {
        InputControlsView view = new InputControlsView(context, null, null);
        view.setInputSink(inputSink);
        view.setTouchpadView(touchpad);
        view.setShowTouchscreenControls(true);
        view.measure(
                android.view.View.MeasureSpec.makeMeasureSpec(width, android.view.View.MeasureSpec.EXACTLY),
                android.view.View.MeasureSpec.makeMeasureSpec(height, android.view.View.MeasureSpec.EXACTLY)
        );
        view.layout(0, 0, width, height);
        return view;
    }

    @Test
    public void fixedStickAndDpadExpandedHotzoneCapturesRimMissesWithoutStealingDirectButtonHits() {
        AndroidDisplayInputSink inputSink = new NativeDisplayInputSink(new ScreenInfo("1280x720"));
        TouchpadView touchpad = new TouchpadView(context, inputSink, null, null);
        touchpad.layout(0, 0, 2400, 1080);
        InputControlsView view = createSizedControlsView(2400, 1080, touchpad, inputSink);

        ControlsProfile profile = new ControlsProfile(context, 99);
        profile.setLayoutVersion(ControlsProfile.LAYOUT_VERSION_V2);
        ControlElement stick = new ControlElement(view);
        stick.setType(ControlElement.Type.STICK);
        stick.setX(360);
        stick.setY(760);
        stick.setScale(1.0f);
        stick.setBindingAt(0, Binding.GAMEPAD_LEFT_THUMB_UP);
        stick.setBindingAt(1, Binding.GAMEPAD_LEFT_THUMB_RIGHT);
        stick.setBindingAt(2, Binding.GAMEPAD_LEFT_THUMB_DOWN);
        stick.setBindingAt(3, Binding.GAMEPAD_LEFT_THUMB_LEFT);

        Rect stickBox = stick.getBoundingBox();
        float stickRadius = stickBox.width() * 0.5f;

        ControlElement nearbyBtn = new ControlElement(view);
        nearbyBtn.setType(ControlElement.Type.BUTTON);
        nearbyBtn.setShape(ControlElement.Shape.CIRCLE);
        nearbyBtn.setX(Math.round(stickBox.centerX() + stickRadius * 1.45f));
        nearbyBtn.setY(stickBox.centerY());
        nearbyBtn.setScale(1.0f);
        nearbyBtn.setBindingAt(0, Binding.GAMEPAD_BUTTON_L1);

        profile.addElement(stick);
        profile.addElement(nearbyBtn);
        view.setProfile(profile);

        // Touch slightly outside stick rim (1.40x radius to the left — beyond 1.12x tight hit, inside 1.65x hotzone)
        float hotzoneX = stickBox.centerX() - stickRadius * 1.40f;
        float hotzoneY = stickBox.centerY();
        assertFalse("Should be outside tight containsPoint", stick.containsPoint(hotzoneX, hotzoneY));
        assertTrue("Should be inside expanded hotzone", stick.containsExpandedHotzone(hotzoneX, hotzoneY));

        long now = SystemClock.uptimeMillis();
        MotionEvent downHotzone = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, hotzoneX, hotzoneY, 0);
        view.onTouchEvent(downHotzone);
        assertTrue("Expanded hotzone touch must engage fixed stick", stick.isFingerDown());
        assertFalse("Nearby button must not be engaged", nearbyBtn.isFingerDown());

        MotionEvent upHotzone = MotionEvent.obtain(now, now + 20, MotionEvent.ACTION_UP, hotzoneX, hotzoneY, 0);
        view.onTouchEvent(upHotzone);
        assertFalse(stick.isFingerDown());
        downHotzone.recycle();
        upHotzone.recycle();

        // Direct tap on nearby button inside the 1.45x zone must still prioritize the button over stick hotzone
        float btnX = nearbyBtn.getBoundingBox().centerX();
        float btnY = nearbyBtn.getBoundingBox().centerY();
        MotionEvent downBtn = MotionEvent.obtain(now + 40, now + 40, MotionEvent.ACTION_DOWN, btnX, btnY, 0);
        view.onTouchEvent(downBtn);
        assertTrue("Direct button hit must take priority over stick hotzone", nearbyBtn.isFingerDown());
        assertFalse("Stick must not steal direct button hit", stick.isFingerDown());
        downBtn.recycle();
    }

    @Test
    public void holdingVirtualControlSuppressesUnderlyingTwoFingerScroll() {
        AtomicInteger scrollEvents = new AtomicInteger(0);
        AndroidDisplayInputSink inputSink = new PrismGamepadMappingFixesTest.RecordingInputSink(null) {
            @Override
            public void injectPointerButtonPress(PointerButton button) {
                if (button == PointerButton.BUTTON_SCROLL_UP || button == PointerButton.BUTTON_SCROLL_DOWN) {
                    scrollEvents.incrementAndGet();
                }
                super.injectPointerButtonPress(button);
            }
        };

        TouchpadView touchpad = new TouchpadView(context, inputSink, null, null);
        touchpad.layout(0, 0, 2400, 1080);
        touchpad.setSimTouchScreen(true);

        InputControlsView view = createSizedControlsView(2400, 1080, touchpad, inputSink);
        ControlsProfile profile = new ControlsProfile(context, 100);
        profile.setLayoutVersion(ControlsProfile.LAYOUT_VERSION_V2);
        ControlElement btn = new ControlElement(view);
        btn.setType(ControlElement.Type.BUTTON);
        btn.setShape(ControlElement.Shape.CIRCLE);
        btn.setX(260);
        btn.setY(820);
        btn.setScale(1.0f);
        btn.setBindingAt(0, Binding.GAMEPAD_BUTTON_A);
        profile.addElement(btn);
        view.setProfile(profile);

        long t0 = SystemClock.uptimeMillis();
        // Finger 0 holds virtual button
        MotionEvent down0 = MotionEvent.obtain(t0, t0, MotionEvent.ACTION_DOWN, 260f, 820f, 0);
        view.onTouchEvent(down0);
        assertTrue(btn.isFingerDown());
        assertTrue("Touchpad must suppress 2-finger scroll while virtual control is held",
                touchpad.isSuppressTwoFingerScroll());

        // Finger 1 lands on empty space and drags vertically by 300px while Finger 0 stays on button
        MotionEvent.PointerProperties[] props = new MotionEvent.PointerProperties[2];
        props[0] = new MotionEvent.PointerProperties();
        props[0].id = 0;
        props[0].toolType = MotionEvent.TOOL_TYPE_FINGER;
        props[1] = new MotionEvent.PointerProperties();
        props[1].id = 1;
        props[1].toolType = MotionEvent.TOOL_TYPE_FINGER;

        MotionEvent.PointerCoords[] coords = new MotionEvent.PointerCoords[2];
        coords[0] = new MotionEvent.PointerCoords();
        coords[0].x = 260f;
        coords[0].y = 820f;
        coords[1] = new MotionEvent.PointerCoords();
        coords[1].x = 1400f;
        coords[1].y = 500f;

        MotionEvent pDown1 = MotionEvent.obtain(
                t0, t0 + 16,
                MotionEvent.ACTION_POINTER_DOWN | (1 << MotionEvent.ACTION_POINTER_INDEX_SHIFT),
                2, props, coords, 0, 0, 1f, 1f, 0, 0, 0, 0
        );
        view.onTouchEvent(pDown1);

        for (int step = 1; step <= 6; step++) {
            coords[1].y = 500f + step * 50f;
            MotionEvent move = MotionEvent.obtain(
                    t0, t0 + 16 + step * 16, MotionEvent.ACTION_MOVE,
                    2, props, coords, 0, 0, 1f, 1f, 0, 0, 0, 0
            );
            view.onTouchEvent(move);
            move.recycle();
        }
        assertEquals("Holding virtual key + dragging second finger must not emit wheel scroll", 0, scrollEvents.get());

        // Release both pointers -> suppression turns off cleanly
        MotionEvent pUp1 = MotionEvent.obtain(
                t0, t0 + 200,
                MotionEvent.ACTION_POINTER_UP | (1 << MotionEvent.ACTION_POINTER_INDEX_SHIFT),
                2, props, coords, 0, 0, 1f, 1f, 0, 0, 0, 0
        );
        view.onTouchEvent(pUp1);
        MotionEvent up0 = MotionEvent.obtain(t0, t0 + 220, MotionEvent.ACTION_UP, 260f, 820f, 0);
        view.onTouchEvent(up0);
        assertFalse("Suppression must clear after virtual button is released", touchpad.isSuppressTwoFingerScroll());

        down0.recycle();
        pDown1.recycle();
        pUp1.recycle();
        up0.recycle();
    }

    @Test
    public void shortLandscapeOverlapResolverSeparatesCrampedVirtualControls() {
        AndroidDisplayInputSink inputSink = new NativeDisplayInputSink(new ScreenInfo("1280x720"));
        TouchpadView touchpad = new TouchpadView(context, inputSink, null, null);
        InputControlsView view = createSizedControlsView(2400, 1080, touchpad, inputSink);
        view.setSafeInsetsForTesting(88, 0, 0, 48);

        ControlElement topBtn = new ControlElement(view);
        topBtn.setType(ControlElement.Type.BUTTON);
        topBtn.setShape(ControlElement.Shape.CIRCLE);
        topBtn.setX(2100);
        topBtn.setY(600);
        topBtn.setScale(1.0f);

        ControlElement overlappingBtn = new ControlElement(view);
        overlappingBtn.setType(ControlElement.Type.BUTTON);
        overlappingBtn.setShape(ControlElement.Shape.CIRCLE);
        overlappingBtn.setX(2100);
        overlappingBtn.setY(650);
        overlappingBtn.setScale(1.0f);

        List<ControlElement> list = new ArrayList<>();
        list.add(topBtn);
        list.add(overlappingBtn);

        ControlsProfile.resolveShortLandscapeOverlaps(list, view);

        Rect r1 = topBtn.getBoundingBox();
        Rect r2 = overlappingBtn.getBoundingBox();
        double dist = Math.hypot(r1.centerX() - r2.centerX(), r1.centerY() - r2.centerY());
        double minDist = (r1.width() + r2.width()) * 0.5;
        assertTrue("Overlapping controls must be separated cleanly: dist=" + dist + " minDist=" + minDist,
                dist >= minDist - 0.5);
        assertTrue(r1.top >= view.getSafeTop());
        assertTrue(r2.bottom <= view.getSafeBottom());
    }

    @Test
    public void fixedStickAndDpadCustomTouchAreaExpandsHitboxWithoutStealingDirectButtonHits() throws Exception {
        AndroidDisplayInputSink inputSink = new NativeDisplayInputSink(new ScreenInfo("1280x720"));
        TouchpadView touchpad = new TouchpadView(context, inputSink, null, null);
        touchpad.layout(0, 0, 2400, 1080);
        InputControlsView view = createSizedControlsView(2400, 1080, touchpad, inputSink);

        ControlsProfile profile = new ControlsProfile(context, 101);
        profile.setLayoutVersion(ControlsProfile.LAYOUT_VERSION_V2);

        ControlElement stick = new ControlElement(view);
        stick.setType(ControlElement.Type.STICK);
        stick.setX(420);
        stick.setY(700);
        stick.setScale(1.0f);
        stick.setTouchAreaWidthRatio(0.42f);
        stick.setTouchAreaHeightRatio(0.60f);
        stick.setBindingAt(0, Binding.GAMEPAD_LEFT_THUMB_UP);
        stick.setBindingAt(1, Binding.GAMEPAD_LEFT_THUMB_RIGHT);
        stick.setBindingAt(2, Binding.GAMEPAD_LEFT_THUMB_DOWN);
        stick.setBindingAt(3, Binding.GAMEPAD_LEFT_THUMB_LEFT);

        assertTrue(stick.hasCustomTouchArea());
        Rect zone = stick.getCustomTouchAreaRect();
        Rect box = stick.getBoundingBox();
        assertTrue(zone.width() > box.width() * 2);
        assertTrue(zone.height() > box.height() * 2);

        ControlElement dpad = new ControlElement(view);
        dpad.setType(ControlElement.Type.D_PAD);
        dpad.setX(1800);
        dpad.setY(700);
        dpad.setScale(1.0f);
        dpad.setTouchAreaWidthRatio(0.30f);
        dpad.setTouchAreaHeightRatio(0.45f);
        assertTrue(dpad.hasCustomTouchArea());

        // Nearby button sitting inside the stick's expanded custom touch zone
        ControlElement nearbyBtn = new ControlElement(view);
        nearbyBtn.setType(ControlElement.Type.BUTTON);
        nearbyBtn.setShape(ControlElement.Shape.CIRCLE);
        nearbyBtn.setX(zone.right - 60);
        nearbyBtn.setY(box.centerY());
        nearbyBtn.setScale(1.0f);
        nearbyBtn.setBindingAt(0, Binding.GAMEPAD_BUTTON_L1);

        profile.addElement(stick);
        profile.addElement(dpad);
        profile.addElement(nearbyBtn);
        view.setProfile(profile);

        // Far corner inside custom touch area (outside default 1.65x circle) must engage stick
        float farX = zone.left + 20f;
        float farY = zone.top + 20f;
        assertFalse(stick.containsPoint(farX, farY));
        assertTrue(stick.containsExpandedHotzone(farX, farY));

        long now = SystemClock.uptimeMillis();
        MotionEvent downFar = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, farX, farY, 0);
        view.onTouchEvent(downFar);
        assertTrue("Custom touch zone corner must engage fixed stick", stick.isFingerDown());
        MotionEvent upFar = MotionEvent.obtain(now, now + 20, MotionEvent.ACTION_UP, farX, farY, 0);
        view.onTouchEvent(upFar);
        assertFalse(stick.isFingerDown());
        downFar.recycle();
        upFar.recycle();

        // Direct tap on button inside the custom touch area must still prioritize the button
        float btnX = nearbyBtn.getBoundingBox().centerX();
        float btnY = nearbyBtn.getBoundingBox().centerY();
        MotionEvent downBtn = MotionEvent.obtain(now + 40, now + 40, MotionEvent.ACTION_DOWN, btnX, btnY, 0);
        view.onTouchEvent(downBtn);
        assertTrue("Direct button hit must win over custom stick touch area", nearbyBtn.isFingerDown());
        assertFalse("Custom stick touch area must not steal direct button hit", stick.isFingerDown());
        downBtn.recycle();

        // JSON serialization roundtrip preserves touchAreaWidthRatio / touchAreaHeightRatio
        org.json.JSONObject serialized = stick.toJSONObject();
        assertEquals(0.42, serialized.getDouble("touchAreaWidthRatio"), 0.001);
        assertEquals(0.60, serialized.getDouble("touchAreaHeightRatio"), 0.001);
    }

    @Test
    public void loadTimeFexCore2611MigrationUpdatesContainerAndShortcutsUnless2611WcpInstalled() throws Exception {
        File imageFsRoot = com.winlator.cmod.xenvironment.ImageFs.find(context).getRootDir();
        File homeDir = new File(imageFsRoot, "home");
        File containerDir = new File(homeDir, "xuser-99");
        File fexContentDir = com.winlator.cmod.contents.ContentsManager.getContentTypeDir(
                context, com.winlator.cmod.contents.ContentProfile.ContentType.CONTENT_TYPE_FEXCORE);
        FileUtils.delete(containerDir);
        FileUtils.delete(fexContentDir);
        try {
            File desktopDir = new File(containerDir, ".wine/drive_c/users/xuser/Desktop");
            assertTrue(desktopDir.mkdirs() || desktopDir.isDirectory());

            org.json.JSONObject containerJson = new org.json.JSONObject();
            containerJson.put("id", 99);
            containerJson.put("name", "Legacy 2611");
            containerJson.put("fexcoreVersion", "2611");
            org.json.JSONObject extra = new org.json.JSONObject();
            extra.put("fexcoreVersion", "2611");
            containerJson.put("extraData", extra);
            FileUtils.writeString(new File(containerDir, ".container"), containerJson.toString());

            File shortcutFile = new File(desktopDir, "LegacyGame.desktop");
            FileUtils.writeString(
                    shortcutFile,
                    "[Desktop Entry]\nName=LegacyGame\nExec=wine C:\\\\game.exe\nType=Application\n\n"
                            + "[Extra Data]\ngameSettingsSnapshot=1\nfexcoreVersion=2611\n"
            );

            // Case 1: With local 2611 WCP installed -> must preserve 2611 on both container and shortcut
            File installed2611Dir = new File(fexContentDir, "2611-1");
            assertTrue(installed2611Dir.mkdirs() || installed2611Dir.isDirectory());
            FileUtils.writeString(
                    new File(installed2611Dir, com.winlator.cmod.contents.ContentsManager.PROFILE_NAME),
                    "{\"type\":\"FEXCore\",\"versionName\":\"2611\",\"versionCode\":1,\"description\":\"test\",\"files\":[]}"
            );
            assertTrue(com.winlator.cmod.contents.ContentsManager.hasInstalledContentVersion(
                    context, com.winlator.cmod.contents.ContentProfile.ContentType.CONTENT_TYPE_FEXCORE, "2611"));

            com.winlator.cmod.container.ContainerManager mgrWithInstalled =
                    new com.winlator.cmod.container.ContainerManager(context);
            Container preserved = mgrWithInstalled.getContainerById(99);
            assertNotNull(preserved);
            assertEquals("2611", preserved.getFEXCoreVersion());
            List<Shortcut> preservedShortcuts = mgrWithInstalled.loadShortcuts();
            Shortcut preservedSc = preservedShortcuts.stream()
                    .filter(s -> s.file.equals(shortcutFile))
                    .findFirst().orElse(null);
            assertNotNull(preservedSc);
            assertEquals("2611", preservedSc.getExtra("fexcoreVersion"));

            // Case 2: Without local 2611 WCP -> migrates both container & shortcut to 2612.1,
            // while keeping extraData.fexcoreVersion="2611" so launch still extracts the current bundled archive
            FileUtils.delete(fexContentDir);
            assertFalse(com.winlator.cmod.contents.ContentsManager.hasInstalledContentVersion(
                    context, com.winlator.cmod.contents.ContentProfile.ContentType.CONTENT_TYPE_FEXCORE, "2611"));

            com.winlator.cmod.container.ContainerManager mgrMigrated =
                    new com.winlator.cmod.container.ContainerManager(context);
            Container migrated = mgrMigrated.getContainerById(99);
            assertNotNull(migrated);
            assertEquals("2612.1", migrated.getFEXCoreVersion());
            assertEquals("2611", migrated.getExtra("fexcoreVersion"));

            List<Shortcut> migratedShortcuts = mgrMigrated.loadShortcuts();
            Shortcut migratedSc = migratedShortcuts.stream()
                    .filter(s -> s.file.equals(shortcutFile))
                    .findFirst().orElse(null);
            assertNotNull(migratedSc);
            assertEquals("2612.1", migratedSc.getExtra("fexcoreVersion"));
        } finally {
            FileUtils.delete(containerDir);
            FileUtils.delete(fexContentDir);
        }
    }
}
