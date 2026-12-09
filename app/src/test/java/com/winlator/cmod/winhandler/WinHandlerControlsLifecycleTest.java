package com.winlator.cmod.winhandler;

import android.content.Context;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.Switch;

import androidx.preference.PreferenceManager;

import com.winlator.cmod.R;
import com.winlator.cmod.XServerDisplayActivity;
import com.winlator.cmod.core.GPUInformation;
import com.winlator.cmod.core.KeyValueSet;
import com.winlator.cmod.inputcontrols.ControlsProfile;
import com.winlator.cmod.inputcontrols.ExternalController;
import com.winlator.cmod.inputcontrols.FakeInputWriter;
import com.winlator.cmod.inputcontrols.GamepadState;
import com.winlator.cmod.inputcontrols.InputControlsManager;
import com.winlator.cmod.widget.InputControlsView;
import com.winlator.cmod.widget.TouchpadView;
import com.winlator.cmod.xserver.Drawable;
import com.winlator.cmod.xserver.ScreenInfo;
import com.winlator.cmod.xserver.XServer;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.util.ReflectionHelpers;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, shadows = {WinHandlerControlsLifecycleTest.GpuShadow.class, WinHandlerControlsLifecycleTest.DrawableShadow.class})
public class WinHandlerControlsLifecycleTest {
    @Implements(value = GPUInformation.class, isInAndroidSdk = false)
    public static class GpuShadow {
        @Implementation
        protected static void __staticInitializer__() {}

        @Implementation
        protected static String getRenderer(String driver, Context context) {
            return "Test GPU";
        }
    }

    @Implements(value = Drawable.class, isInAndroidSdk = false)
    public static class DrawableShadow {
        @Implementation
        protected static void __staticInitializer__() {}

        @Implementation
        protected long allocate(int width, int height, int format) {
            return 1L;
        }
    }

    @Rule
    public TemporaryFolder temporary = new TemporaryFolder();

    private WinHandler activeWinHandler;

    @After
    public void tearDown() {
        if (activeWinHandler != null) {
            activeWinHandler.closeFakeInputWriter();
            activeWinHandler = null;
        }
    }

    @Test
    public void controlsProfileDetectsVirtualGamepadBeforeLoadElementsAndEagerlyLoadsOnSetProfile() {
        Context context = RuntimeEnvironment.getApplication();
        InputControlsManager manager = new InputControlsManager(context);
        manager.loadProfiles(true);

        ControlsProfile sekiro = manager.getProfileByKey(InputControlsManager.KEY_SEKIRO_PARRY_3D);
        assertNotNull("Sekiro built-in profile must exist", sekiro);
        assertFalse("Freshly loaded profile has not called loadElements yet", sekiro.isElementsLoaded());
        assertTrue("isVirtualGamepad must detect gamepad bindings before onDraw/loadElements", sekiro.isVirtualGamepad());

        ControlsProfile fpsKbMouse = manager.getProfileByKey(InputControlsManager.KEY_FPS_TPS_TOUCH);
        assertNotNull("FPS KB/Mouse built-in profile must exist", fpsKbMouse);
        assertFalse("Freshly loaded KB/Mouse profile must not report virtual gamepad", fpsKbMouse.isVirtualGamepad());

        InputControlsView view = new InputControlsView(context);
        view.layout(0, 0, 2400, 1080);
        view.setProfile(sekiro);
        assertTrue("setProfile on a laid-out view must eagerly load elements", sekiro.isElementsLoaded());
        assertTrue("Loaded Sekiro profile must remain virtual gamepad", sekiro.isVirtualGamepad());
    }

    @Test
    public void hasVirtualGamepadElementsDistinguishesGamepadVsKeyboardAndEmpty() throws Exception {
        JSONArray gamepadArr = new JSONArray().put(new JSONObject()
                .put("type", "BUTTON")
                .put("bindings", new JSONArray().put("GAMEPAD_BUTTON_A")));
        assertTrue(ControlsProfile.hasVirtualGamepadElements(gamepadArr));

        JSONArray kbArr = new JSONArray().put(new JSONObject()
                .put("type", "BUTTON")
                .put("bindings", new JSONArray().put("KEY_SPACE")));
        assertFalse(ControlsProfile.hasVirtualGamepadElements(kbArr));

        JSONArray emptyBindingsArr = new JSONArray().put(new JSONObject()
                .put("type", "BUTTON")
                .put("bindings", new JSONArray()));
        assertFalse(ControlsProfile.hasVirtualGamepadElements(emptyBindingsArr));
        assertFalse(ControlsProfile.hasVirtualGamepadElements(null));
    }

    @Test
    public void winHandlerKeepsSlot0Event0AliveAcrossOscDisableSwitchAndPhysicalHandoff() throws Exception {
        Context context = RuntimeEnvironment.getApplication();
        InputControlsManager manager = new InputControlsManager(context);
        manager.loadProfiles(true);
        ControlsProfile sekiro = manager.getProfileByKey(InputControlsManager.KEY_SEKIRO_PARRY_3D);
        assertNotNull(sekiro);

        XServerDisplayActivity activity = Robolectric.buildActivity(XServerDisplayActivity.class).get();
        activity.setTheme(R.style.AppTheme);
        InputControlsView icv = new InputControlsView(activity);
        icv.layout(0, 0, 2400, 1080);
        icv.setShowTouchscreenControls(true);
        icv.setProfile(sekiro);
        ReflectionHelpers.setField(activity, "inputControlsView", icv);

        File devInputDir = temporary.newFolder("dev_input");
        WinHandler winHandler = new WinHandler(activity);
        activeWinHandler = winHandler;
        winHandler.setFakeInputPath(devInputDir.getAbsolutePath());

        File event0 = new File(devInputDir, "event0");
        assertTrue("prepareNeutralEventFile should create event0", event0.isFile());

        // 1. Initial virtual gamepad press assigns Slot 0
        GamepadState state = sekiro.getGamepadState();
        state.setPressed(ExternalController.IDX_BUTTON_A, true);
        winHandler.sendGamepadState();

        FakeInputWriter[] writers = ReflectionHelpers.getField(winHandler, "writers");
        FakeInputWriter initialWriter = writers[0];
        assertNotNull("Slot 0 writer must be assigned", initialWriter);
        assertTrue("Slot 0 writer must be open", initialWriter.isOpen());
        long sizeAfterPress = event0.length();
        assertTrue("Pressing button A must append evdev events", sizeAfterPress > 216L);

        // 2. Temporarily disabling / hiding controls resets Slot 0 to neutral WITHOUT deleting event0
        icv.setProfile(null);
        winHandler.sendGamepadState();

        assertTrue("event0 must NOT be deleted when OSC is released mid-session", event0.isFile());
        assertSame("Slot 0 writer instance must remain open and reusable", initialWriter, writers[0]);
        assertTrue("Slot 0 writer must stay open after neutral reset", writers[0].isOpen());
        long sizeAfterRelease = event0.length();
        assertTrue("Releasing Slot 0 with held button A must write neutral release events", sizeAfterRelease > sizeAfterPress);

        // 3. Re-enabling Sekiro reuses the exact same open writer and appends cleanly
        ControlsProfile sekiroReloaded = new ControlsProfile(context, sekiro.id);
        sekiroReloaded.setName(sekiro.getName());
        icv.setProfile(sekiroReloaded);
        sekiroReloaded.getGamepadState().setPressed(ExternalController.IDX_BUTTON_B, true);
        winHandler.sendGamepadState();

        assertSame("Re-assigning OSC to Slot 0 must reuse existing open writer", initialWriter, writers[0]);
        assertTrue("Pressing button B after reload must append to same event0", event0.length() > sizeAfterRelease);

        // 4. Physical controller taking Slot 0 and disconnecting keeps event0 alive too
        winHandler.prioritizePhysicalController(42);
        assertTrue("event0 must stay alive during physical controller handoff", event0.isFile());
        assertSame("Physical controller taking Slot 0 must reuse persistent event0 writer", initialWriter, writers[0]);
        ReflectionHelpers.callInstanceMethod(winHandler, "releaseSlot",
                ReflectionHelpers.ClassParameter.from(int.class, 42));
        assertTrue("event0 must stay alive when Slot 0 physical controller disconnects", event0.isFile());
        assertSame(initialWriter, writers[0]);

        // 5. Slot policy: Slot 0 persists mid-session, secondary slots (>0) still destroy on release
        assertTrue(WinHandler.shouldKeepSlotAliveOnRelease(0));
        assertFalse(WinHandler.shouldKeepSlotAliveOnRelease(1));
        assertFalse(WinHandler.shouldKeepSlotAliveOnRelease(2));

        // 6. Full teardown on container exit deletes event0 cleanly
        winHandler.closeFakeInputWriter();
        activeWinHandler = null;
        assertNull("closeFakeInputWriter must clear writer slot", writers[0]);
        assertFalse("closeFakeInputWriter must delete event0 on session exit", event0.exists());
    }

    @Test
    public void midGameControlsEditCallbackPreservesSelectedProfileAndNeverDeletesEvent0() throws Exception {
        XServerDisplayActivity activity = Robolectric.buildActivity(XServerDisplayActivity.class).get();
        activity.setTheme(R.style.AppTheme);

        InputControlsManager manager = new InputControlsManager(activity);
        manager.loadProfiles(true);
        ControlsProfile sekiro = manager.getProfileByKey(InputControlsManager.KEY_SEKIRO_PARRY_3D);
        assertNotNull(sekiro);

        InputControlsView icv = new InputControlsView(activity);
        icv.layout(0, 0, 2400, 1080);
        icv.setShowTouchscreenControls(true);
        icv.setProfile(sekiro);

        TouchpadView touchpad = new TouchpadView(activity, new XServer(new ScreenInfo("1280x720"), "", new KeyValueSet("")), null, null);
        File devInputDir = temporary.newFolder("dev_input_edit");
        WinHandler winHandler = new WinHandler(activity);
        activeWinHandler = winHandler;
        winHandler.setFakeInputPath(devInputDir.getAbsolutePath());

        ReflectionHelpers.setField(activity, "inputControlsManager", manager);
        ReflectionHelpers.setField(activity, "inputControlsView", icv);
        ReflectionHelpers.setField(activity, "touchpadView", touchpad);
        ReflectionHelpers.setField(activity, "winHandler", winHandler);
        ReflectionHelpers.setField(activity, "preferences", PreferenceManager.getDefaultSharedPreferences(activity));

        LinearLayout root = new LinearLayout(activity);
        Spinner spProfile = new Spinner(activity);
        spProfile.setId(R.id.SPInputControlsProfile);
        root.addView(spProfile);
        Switch swShow = new Switch(activity);
        swShow.setId(R.id.SWShowTouchscreenControls);
        swShow.setChecked(true);
        root.addView(swShow);
        View btSettings = new View(activity);
        btSettings.setId(R.id.BTInputControlsSettings);
        root.addView(btSettings);
        activity.setContentView(root);

        ReflectionHelpers.callInstanceMethod(activity, "setupSidebarInputControls");
        winHandler.sendGamepadState();

        File event0 = new File(devInputDir, "event0");
        FakeInputWriter[] writers = ReflectionHelpers.getField(winHandler, "writers");
        FakeInputWriter writerBeforeEdit = writers[0];
        assertNotNull("Writer must be open before editing", writerBeforeEdit);
        assertTrue(event0.isFile());

        int expectedSpinnerPos = XServerDisplayActivity.resolveSpinnerPositionForProfileId(
                manager.getProfiles(true), sekiro.id);
        assertTrue("Sekiro must be found in spinner list", expectedSpinnerPos > 0);
        assertEquals(expectedSpinnerPos, spProfile.getSelectedItemPosition());

        // Trigger the settings button to register editInputControlsCallback (swallow ActivityResult launch in unit env)
        try {
            btSettings.performClick();
        } catch (Throwable ignored) {
            // ActivityResultLauncher may throw when not attached to a real ActivityResultRegistry;
            // callback is registered right before launch().
        }
        Runnable callback = ReflectionHelpers.getField(activity, "editInputControlsCallback");
        assertNotNull("Clicking BTInputControlsSettings must register editInputControlsCallback", callback);

        // Execute callback as if returning from ControlsEditorActivity
        callback.run();

        assertNotNull("Returning from controls editor must NOT clear active profile", icv.getProfile());
        assertEquals("Returning from controls editor must keep Sekiro profile active", sekiro.id, icv.getProfile().id);
        assertEquals("Overlay must remain visible after editing", View.VISIBLE, icv.getVisibility());
        assertEquals("Spinner must stay on Sekiro instead of resetting to Disabled",
                expectedSpinnerPos, spProfile.getSelectedItemPosition());
        assertTrue("event0 must still exist after returning from editor", event0.isFile());
        assertSame("Returning from controls editor must keep the exact same open Slot 0 writer",
                writerBeforeEdit, writers[0]);
        assertTrue("Slot 0 writer must remain open", writers[0].isOpen());
    }

    @Test
    public void resolveSpinnerPositionForProfileIdHandlesMatchMissingAndZero() {
        Context context = RuntimeEnvironment.getApplication();
        ControlsProfile p1 = new ControlsProfile(context, 101);
        ControlsProfile p2 = new ControlsProfile(context, 105);
        ArrayList<ControlsProfile> list = new ArrayList<>(Arrays.asList(p1, p2));

        assertEquals(1, XServerDisplayActivity.resolveSpinnerPositionForProfileId(list, 101));
        assertEquals(2, XServerDisplayActivity.resolveSpinnerPositionForProfileId(list, 105));
        assertEquals(0, XServerDisplayActivity.resolveSpinnerPositionForProfileId(list, 999));
        assertEquals(0, XServerDisplayActivity.resolveSpinnerPositionForProfileId(list, 0));
        assertEquals(0, XServerDisplayActivity.resolveSpinnerPositionForProfileId(null, 101));
    }
}
