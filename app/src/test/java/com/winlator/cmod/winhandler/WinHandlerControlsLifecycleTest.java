package com.winlator.cmod.winhandler;

import android.content.Context;
import android.view.KeyEvent;

import com.winlator.cmod.R;
import com.winlator.cmod.XServerDisplayActivity;
import com.winlator.cmod.core.FileUtils;
import com.winlator.cmod.core.GPUInformation;
import com.winlator.cmod.display.NativeDisplayInputSink;
import com.winlator.cmod.inputcontrols.Binding;
import com.winlator.cmod.inputcontrols.ControlsProfile;
import com.winlator.cmod.inputcontrols.ExternalController;
import com.winlator.cmod.inputcontrols.ExternalControllerBinding;
import com.winlator.cmod.inputcontrols.FakeInputWriter;
import com.winlator.cmod.inputcontrols.GamepadState;
import com.winlator.cmod.inputcontrols.InputControlsManager;
import com.winlator.cmod.session.SessionInputControlsBinder;
import com.winlator.cmod.session.SessionInputCoordinator;
import com.winlator.cmod.widget.InputControlsView;
import com.winlator.cmod.xserver.ScreenInfo;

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
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, shadows = {WinHandlerControlsLifecycleTest.GpuShadow.class})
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

    private static void attachInputControlsView(XServerDisplayActivity activity, InputControlsView icv) {
        SessionInputCoordinator inputCoordinator = ReflectionHelpers.getField(activity, "inputCoordinator");
        SessionInputControlsBinder controlsBinder = inputCoordinator.getControlsBinder();
        ReflectionHelpers.setField(controlsBinder, "inputControlsView", icv);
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

        JSONArray paddedGamepadArr = new JSONArray().put(new JSONObject()
                .put("type", "BUTTON")
                .put("bindings", new JSONArray()
                        .put("GAMEPAD_BUTTON_A")
                        .put("NONE")
                        .put("NONE")
                        .put("NONE")));
        assertTrue("NONE-padded gamepad binding must count as virtual gamepad input",
                ControlsProfile.hasVirtualGamepadElements(paddedGamepadArr));

        JSONArray hybridArr = new JSONArray().put(new JSONObject()
                .put("type", "BUTTON")
                .put("bindings", new JSONArray()
                        .put("GAMEPAD_BUTTON_A")
                        .put("KEY_SPACE")));
        assertTrue("Hybrid gamepad + keyboard binding must expose the gamepad component",
                ControlsProfile.hasVirtualGamepadElements(hybridArr));

        JSONArray kbArr = new JSONArray().put(new JSONObject()
                .put("type", "BUTTON")
                .put("bindings", new JSONArray().put("KEY_SPACE")));
        assertFalse(ControlsProfile.hasVirtualGamepadElements(kbArr));

        JSONArray noneOnlyArr = new JSONArray().put(new JSONObject()
                .put("type", "BUTTON")
                .put("bindings", new JSONArray().put("NONE").put("NONE")));
        assertFalse(ControlsProfile.hasVirtualGamepadElements(noneOnlyArr));

        JSONArray emptyBindingsArr = new JSONArray().put(new JSONObject()
                .put("type", "BUTTON")
                .put("bindings", new JSONArray()));
        assertFalse(ControlsProfile.hasVirtualGamepadElements(emptyBindingsArr));
        assertFalse(ControlsProfile.hasVirtualGamepadElements(null));
    }

    @Test
    public void buttonOnlyPaddedGamepadProfileLoadsAndWritesVirtualGamepadEvents() throws Exception {
        Context context = RuntimeEnvironment.getApplication();
        File profilesDir = InputControlsManager.getProfilesDir(context);
        if (!profilesDir.isDirectory()) profilesDir.mkdirs();
        File profileFile = new File(profilesDir, "controls-901.icp");
        if (profileFile.exists()) profileFile.delete();

        try {
            JSONObject root = new JSONObject();
            root.put("id", 901);
            root.put("name", "Padded Button Pad");
            JSONArray elements = new JSONArray();
            elements.put(new JSONObject()
                    .put("type", "BUTTON")
                    .put("shape", "CIRCLE")
                    .put("x", 0.2)
                    .put("y", 0.4)
                    .put("scale", 1.0)
                    .put("bindings", new JSONArray()
                            .put("GAMEPAD_BUTTON_A")
                            .put("NONE")
                            .put("NONE")
                            .put("NONE")));
            root.put("elements", elements);
            FileUtils.writeString(profileFile, root.toString());

            ControlsProfile profile = new ControlsProfile(context, 901);
            assertTrue(profile.isVirtualGamepad());

            XServerDisplayActivity activity = Robolectric.buildActivity(XServerDisplayActivity.class).get();
            activity.setTheme(R.style.AppTheme);
            InputControlsView icv = new InputControlsView(activity);
            icv.layout(0, 0, 2400, 1080);
            icv.setShowTouchscreenControls(true);
            icv.setProfile(profile);
            assertTrue("setProfile must load padded button-only profile", profile.isElementsLoaded());
            assertTrue("Loaded profile must remain a virtual gamepad", profile.isVirtualGamepad());
            attachInputControlsView(activity, icv);

            File devInputDir = temporary.newFolder("dev_input_padded");
            WinHandler winHandler = new WinHandler(activity);
            activeWinHandler = winHandler;
            winHandler.setFakeInputPath(devInputDir.getAbsolutePath());
            NativeDisplayInputSink sink = new NativeDisplayInputSink(new ScreenInfo("1280x720"));
            sink.setWinHandler(winHandler);
            icv.setInputSink(sink);

            File event0 = new File(devInputDir, "event0");
            long before = event0.length();
            icv.handleInputEvent(Binding.GAMEPAD_BUTTON_A, true);
            assertTrue("Padded gamepad button press must update virtual gamepad state",
                    profile.getGamepadState().isPressed(ExternalController.IDX_BUTTON_A));
            assertTrue("Padded gamepad button press must append fake input events",
                    event0.length() > before);
        } finally {
            profileFile.delete();
        }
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
        attachInputControlsView(activity, icv);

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
    public void midGameProfileReloadPreservesSlot0WriterAndEagerVirtualGamepadState() throws Exception {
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
        attachInputControlsView(activity, icv);

        File devInputDir = temporary.newFolder("dev_input_reload");
        WinHandler winHandler = new WinHandler(activity);
        activeWinHandler = winHandler;
        winHandler.setFakeInputPath(devInputDir.getAbsolutePath());

        winHandler.sendGamepadState();

        File event0 = new File(devInputDir, "event0");
        FakeInputWriter[] writers = ReflectionHelpers.getField(winHandler, "writers");
        FakeInputWriter writerBeforeEdit = writers[0];
        assertNotNull("Writer must be open before editing", writerBeforeEdit);
        assertTrue(event0.isFile());

        // Simulate returning from ControlsEditorActivity: reload profiles, resolve original profile ID,
        // re-bind freshly loaded ControlsProfile without losing virtual gamepad or deleting event0.
        manager.loadProfiles(true);
        ArrayList<ControlsProfile> reloadedProfiles = manager.getProfiles(true);
        int spinnerPos = ControlsProfile.resolveSpinnerPositionForProfileId(reloadedProfiles, sekiro.id);
        assertTrue("Edited Sekiro profile must resolve back to a valid 1-based spinner index", spinnerPos > 0);
        ControlsProfile reloadedSekiro = reloadedProfiles.get(spinnerPos - 1);
        assertEquals(sekiro.id, reloadedSekiro.id);
        assertTrue("Reloaded profile must report isVirtualGamepad before draw", reloadedSekiro.isVirtualGamepad());

        icv.setProfile(reloadedSekiro);
        winHandler.sendGamepadState();

        assertTrue("setProfile must eagerly load elements on reloaded profile", reloadedSekiro.isElementsLoaded());
        assertEquals(sekiro.id, icv.getProfile().id);
        assertTrue("event0 must still exist after profile reload", event0.isFile());
        assertSame("Reloading profile mid-game must keep the exact same open Slot 0 writer",
                writerBeforeEdit, writers[0]);
        assertTrue("Slot 0 writer must remain open", writers[0].isOpen());
    }

    @Test
    public void mergeControllerStateKeepsUnboundRawButtonsAndAxesWithCustomBinding() {
        ExternalController controller = new ExternalController();
        controller.state.setPressed(ExternalController.IDX_BUTTON_START, true);
        controller.state.setPressed(ExternalController.IDX_BUTTON_SELECT, true);
        controller.state.setPressed(ExternalController.IDX_BUTTON_A, true);
        controller.state.thumbLX = 0.5f;

        ExternalControllerBinding keyboardBinding = new ExternalControllerBinding();
        keyboardBinding.setKeyCode(KeyEvent.KEYCODE_BUTTON_B);
        keyboardBinding.setBinding(Binding.KEY_SPACE);
        controller.addControllerBinding(keyboardBinding);

        ExternalControllerBinding gamepadBinding = new ExternalControllerBinding();
        gamepadBinding.setKeyCode(KeyEvent.KEYCODE_BUTTON_Y);
        gamepadBinding.setBinding(Binding.GAMEPAD_BUTTON_X);
        controller.addControllerBinding(gamepadBinding);
        controller.remappedState.setPressed(ExternalController.IDX_BUTTON_X, true);

        GamepadState merged = WinHandler.mergeControllerState(controller);
        assertTrue("Unbound Start must survive custom controller bindings",
                merged.isPressed(ExternalController.IDX_BUTTON_START));
        assertTrue("Unbound Select must survive custom controller bindings",
                merged.isPressed(ExternalController.IDX_BUTTON_SELECT));
        assertTrue("Unbound face button must survive custom controller bindings",
                merged.isPressed(ExternalController.IDX_BUTTON_A));
        assertTrue("Mapped gamepad binding must overlay raw state",
                merged.isPressed(ExternalController.IDX_BUTTON_X));
        assertFalse(merged.isPressed(ExternalController.IDX_BUTTON_B));
        assertEquals(0.5f, merged.thumbLX, 0.001f);
    }

    @Test
    public void resolveSpinnerPositionForProfileIdHandlesMatchMissingAndZero() {
        Context context = RuntimeEnvironment.getApplication();
        ControlsProfile p1 = new ControlsProfile(context, 101);
        ControlsProfile p2 = new ControlsProfile(context, 105);
        ArrayList<ControlsProfile> list = new ArrayList<>(Arrays.asList(p1, p2));

        assertEquals(1, ControlsProfile.resolveSpinnerPositionForProfileId(list, 101));
        assertEquals(2, ControlsProfile.resolveSpinnerPositionForProfileId(list, 105));
        assertEquals(0, ControlsProfile.resolveSpinnerPositionForProfileId(list, 999));
        assertEquals(0, ControlsProfile.resolveSpinnerPositionForProfileId(list, 0));
        assertEquals(0, ControlsProfile.resolveSpinnerPositionForProfileId(null, 101));
    }

    @Test
    public void startStopRaceJoinsReceiverAndVibrationThreadsWithoutUncaughtErrors() throws Exception {
        XServerDisplayActivity activity = Robolectric.buildActivity(XServerDisplayActivity.class).get();
        activity.setTheme(R.style.AppTheme);
        WinHandler winHandler = new WinHandler(activity);
        activeWinHandler = winHandler;
        AtomicReference<Throwable> uncaught = new AtomicReference<>();
        Thread.UncaughtExceptionHandler previous = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, error) -> uncaught.compareAndSet(null, error));
        try {
            for (int i = 0; i < 5; i++) {
                winHandler.start();
                winHandler.stop();
            }
            assertNull("WinHandler receiver stop race must not escape an uncaught exception",
                    uncaught.get());
            Thread receiver = ReflectionHelpers.getField(winHandler, "receiveThread");
            assertTrue(receiver == null || !receiver.isAlive());
            assertNull("WinHandler socket must be cleared after stop", ReflectionHelpers.getField(winHandler, "socket"));

            File devInputDir = temporary.newFolder("dev_input_vibration_stop");
            winHandler.setFakeInputPath(devInputDir.getAbsolutePath());
            winHandler.closeFakeInputWriter();
            Thread vibration = ReflectionHelpers.getField(winHandler, "vibrationThread");
            assertTrue(vibration == null || !vibration.isAlive());
            assertFalse("vibrationRunning must be reset after listener stop",
                    (Boolean) ReflectionHelpers.getField(winHandler, "vibrationRunning"));
        } finally {
            Thread.setDefaultUncaughtExceptionHandler(previous);
            winHandler.stop();
            activeWinHandler = null;
        }
    }
}
