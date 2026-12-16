package com.winlator.cmod.inputcontrols;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.PointF;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;

import androidx.preference.PreferenceManager;

import com.winlator.cmod.XServerDisplayActivity;
import com.winlator.cmod.display.AndroidDisplayInputSink;
import com.winlator.cmod.display.NativeDisplayInputSink;
import com.winlator.cmod.display.PointerButton;
import com.winlator.cmod.widget.InputControlsView;
import com.winlator.cmod.widget.TouchpadView;
import com.winlator.cmod.widget.XServerRendererView;
import com.winlator.cmod.winhandler.WinHandler;
import com.winlator.cmod.xserver.ScreenInfo;
import com.winlator.cmod.xserver.XKeycode;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.InputDeviceBuilder;
import org.robolectric.util.ReflectionHelpers;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class PrismGamepadMappingFixesTest {

    public static class RecordingInputSink implements AndroidDisplayInputSink {
        private final NativeDisplayInputSink delegate = new NativeDisplayInputSink(new ScreenInfo("1280x720"));
        private final List<String> keyEvents;

        public RecordingInputSink(List<String> keyEvents) {
            this.keyEvents = keyEvents;
        }

        @Override public ScreenInfo getScreenInfo() { return delegate.getScreenInfo(); }
        @Override public void injectPointerMove(int x, int y) { delegate.injectPointerMove(x, y); }
        @Override public void injectPointerWarp(int x, int y) { delegate.injectPointerWarp(x, y); }
        @Override public void injectPointerMoveDelta(int dx, int dy) { delegate.injectPointerMoveDelta(dx, dy); }
        @Override public void injectPointerButtonPress(PointerButton button) { delegate.injectPointerButtonPress(button); }
        @Override public void injectPointerButtonRelease(PointerButton button) { delegate.injectPointerButtonRelease(button); }
        @Override public boolean isPointerButtonPressed(PointerButton button) { return delegate.isPointerButtonPressed(button); }
        @Override public void syncPointerPositionFromGuest(short x, short y) { delegate.syncPointerPositionFromGuest(x, y); }
        @Override public void injectKeyPress(XKeycode keycode) {
            if (keyEvents != null && keycode != null) keyEvents.add("DOWN:" + keycode.name());
            delegate.injectKeyPress(keycode);
        }
        @Override public void injectKeyPress(XKeycode keycode, int keysym) {
            if (keyEvents != null && keycode != null) keyEvents.add("DOWN:" + keycode.name());
            delegate.injectKeyPress(keycode, keysym);
        }
        @Override public void injectKeyRelease(XKeycode keycode) {
            if (keyEvents != null && keycode != null) keyEvents.add("UP:" + keycode.name());
            delegate.injectKeyRelease(keycode);
        }
        @Override public boolean injectCharacter(int codePoint) { return delegate.injectCharacter(codePoint); }
        @Override public boolean dispatchAndroidKeyEvent(KeyEvent event) { return delegate.dispatchAndroidKeyEvent(event); }
        @Override public boolean isRelativeMouseMovement() { return delegate.isRelativeMouseMovement(); }
        @Override public void setRelativeMouseMovement(boolean enabled) { delegate.setRelativeMouseMovement(enabled); }
        @Override public boolean isSimulateTouchScreen() { return delegate.isSimulateTouchScreen(); }
        @Override public void setSimulateTouchScreen(boolean enabled) { delegate.setSimulateTouchScreen(enabled); }
        @Override public boolean isMouseDisabled() { return delegate.isMouseDisabled(); }
        @Override public void setMouseDisabled(boolean disabled) { delegate.setMouseDisabled(disabled); }
        @Override public WinHandler getWinHandler() { return delegate.getWinHandler(); }
        @Override public void setWinHandler(WinHandler winHandler) { delegate.setWinHandler(winHandler); }
        @Override public XServerRendererView getRendererView() { return delegate.getRendererView(); }
        @Override public void setRendererView(XServerRendererView view) { delegate.setRendererView(view); }
    }

    @Test
    public void genericHidButton1Through12MapToStandardButtons() {
        assertEquals(ExternalController.IDX_BUTTON_A, ExternalController.getButtonIdxByKeyCode(KeyEvent.KEYCODE_BUTTON_1));
        assertEquals(ExternalController.IDX_BUTTON_B, ExternalController.getButtonIdxByKeyCode(KeyEvent.KEYCODE_BUTTON_2));
        assertEquals(ExternalController.IDX_BUTTON_X, ExternalController.getButtonIdxByKeyCode(KeyEvent.KEYCODE_BUTTON_3));
        assertEquals(ExternalController.IDX_BUTTON_Y, ExternalController.getButtonIdxByKeyCode(KeyEvent.KEYCODE_BUTTON_4));
        assertEquals(ExternalController.IDX_BUTTON_L1, ExternalController.getButtonIdxByKeyCode(KeyEvent.KEYCODE_BUTTON_5));
        assertEquals(ExternalController.IDX_BUTTON_R1, ExternalController.getButtonIdxByKeyCode(KeyEvent.KEYCODE_BUTTON_6));
        assertEquals(ExternalController.IDX_BUTTON_L2, ExternalController.getButtonIdxByKeyCode(KeyEvent.KEYCODE_BUTTON_7));
        assertEquals(ExternalController.IDX_BUTTON_R2, ExternalController.getButtonIdxByKeyCode(KeyEvent.KEYCODE_BUTTON_8));
        assertEquals(ExternalController.IDX_BUTTON_SELECT, ExternalController.getButtonIdxByKeyCode(KeyEvent.KEYCODE_BUTTON_9));
        assertEquals(ExternalController.IDX_BUTTON_START, ExternalController.getButtonIdxByKeyCode(KeyEvent.KEYCODE_BUTTON_10));
        assertEquals(ExternalController.IDX_BUTTON_L3, ExternalController.getButtonIdxByKeyCode(KeyEvent.KEYCODE_BUTTON_11));
        assertEquals(ExternalController.IDX_BUTTON_R3, ExternalController.getButtonIdxByKeyCode(KeyEvent.KEYCODE_BUTTON_12));
    }

    @Test
    public void acceptsCompositeThirdPartyGamepadWithMouseSourceWhileRejectingMiceAndSystemNodes() {
        InputDevice flydigiComposite = InputDeviceBuilder.newBuilder()
                .setId(10)
                .setName("Flydigi Vader 4 Pro")
                .setExternal(true)
                .setSources(InputDevice.SOURCE_GAMEPAD | InputDevice.SOURCE_JOYSTICK | InputDevice.SOURCE_MOUSE)
                .build();
        assertTrue("Composite third-party gamepad with mouse source must be accepted",
                ExternalController.isGameController(flydigiComposite));

        InputDevice plainMouse = InputDeviceBuilder.newBuilder()
                .setId(11)
                .setName("Logitech MX Master 3S")
                .setExternal(true)
                .setSources(InputDevice.SOURCE_MOUSE)
                .build();
        assertFalse("Plain external mouse must stay rejected",
                ExternalController.isGameController(plainMouse));

        InputDevice stylus = InputDeviceBuilder.newBuilder()
                .setId(12)
                .setName("Wacom Stylus Pen")
                .setExternal(false)
                .setSources(InputDevice.SOURCE_GAMEPAD | InputDevice.SOURCE_JOYSTICK)
                .build();
        assertFalse("Stylus node must be rejected", ExternalController.isGameController(stylus));

        InputDevice fingerprint = InputDeviceBuilder.newBuilder()
                .setId(13)
                .setName("uinput-fpc-fingerprint")
                .setExternal(false)
                .setSources(InputDevice.SOURCE_GAMEPAD | InputDevice.SOURCE_JOYSTICK)
                .build();
        assertFalse("Fingerprint virtual node must be rejected", ExternalController.isGameController(fingerprint));
    }

    @Test
    public void dpadWorksWhileLeftStickIsDeflectedAndWithHalfHatDeflection() {
        ExternalController controller = new ExternalController();
        MotionEvent event = buildJoystickMotionEvent(99, 0.85f, -0.75f, 0f, 0f, 0.7f, -0.6f);
        try {
            assertTrue(controller.updateStateFromMotionEvent(event));
            assertTrue("Left stick X should be updated", controller.state.thumbLX > 0.5f);
            assertTrue("DPad up should register at hatY=-0.6f even with left stick deflected",
                    controller.state.dpad[0]);
            assertTrue("DPad right should register at hatX=0.7f even with left stick deflected",
                    controller.state.dpad[1]);
            assertFalse(controller.state.dpad[2]);
            assertFalse(controller.state.dpad[3]);
        } finally {
            event.recycle();
        }
    }

    @Test
    public void mouseMoveBindingPreservesTargetDirectionForNegativeAxisOffset() {
        Context context = RuntimeEnvironment.getApplication();
        InputControlsView view = new InputControlsView(context);
        PointF offset = ReflectionHelpers.getField(view, "mouseMoveOffset");

        // Negative stick axis (e.g. AXIS_Z- = -0.8f) bound to MOUSE_MOVE_LEFT must produce negative X.
        view.handleInputEvent(null, Binding.MOUSE_MOVE_LEFT, true, -0.8f, false);
        assertEquals(-0.8f, offset.x, 0.001f);

        // Positive stick axis (e.g. AXIS_Z+ = +0.8f) bound to MOUSE_MOVE_RIGHT must produce positive X.
        view.handleInputEvent(null, Binding.MOUSE_MOVE_RIGHT, true, 0.8f, false);
        assertEquals(0.8f, offset.x, 0.001f);

        // Negative stick axis (e.g. AXIS_RZ- = -0.7f) bound to MOUSE_MOVE_UP must produce negative Y.
        view.handleInputEvent(null, Binding.MOUSE_MOVE_UP, true, -0.7f, false);
        assertEquals(-0.7f, offset.y, 0.001f);

        // Positive stick axis bound to MOUSE_MOVE_DOWN must produce positive Y.
        view.handleInputEvent(null, Binding.MOUSE_MOVE_DOWN, true, 0.7f, false);
        assertEquals(0.7f, offset.y, 0.001f);

        // Releasing zeros offset cleanly.
        view.handleInputEvent(null, Binding.MOUSE_MOVE_LEFT, false, 0f, false);
        view.handleInputEvent(null, Binding.MOUSE_MOVE_UP, false, 0f, false);
        assertEquals(0f, offset.x, 0.001f);
        assertEquals(0f, offset.y, 0.001f);
    }

    @Test
    public void fastOppositeStickFlickReleasesOldKeyAndDoesNotSpamWhileHeld() {
        Context context = RuntimeEnvironment.getApplication();
        final List<String> events = new ArrayList<>();
        AndroidDisplayInputSink recordingSink = new RecordingInputSink(events);

        InputControlsView view = new InputControlsView(context);
        view.setInputSink(recordingSink);

        ExternalController controller = new ExternalController();
        controller.setId("test-controller");
        ReflectionHelpers.setField(controller, "deviceId", 55);

        ExternalControllerBinding left = new ExternalControllerBinding();
        left.setKeyCode(ExternalControllerBinding.getKeyCodeForAxis(MotionEvent.AXIS_X, (byte) -1));
        left.setBinding(Binding.KEY_A);
        controller.addControllerBinding(left);

        ExternalControllerBinding right = new ExternalControllerBinding();
        right.setKeyCode(ExternalControllerBinding.getKeyCodeForAxis(MotionEvent.AXIS_X, (byte) 1));
        right.setBinding(Binding.KEY_D);
        controller.addControllerBinding(right);

        // Hold left across two motion frames: KEY_A must only press once (no 60Hz spam).
        controller.state.thumbLX = -0.9f;
        ReflectionHelpers.callInstanceMethod(view, "processJoystickInput",
                ReflectionHelpers.ClassParameter.from(ExternalController.class, controller));
        controller.state.thumbLX = -0.85f;
        ReflectionHelpers.callInstanceMethod(view, "processJoystickInput",
                ReflectionHelpers.ClassParameter.from(ExternalController.class, controller));

        // Flick straight from left to right without a centered frame in between.
        controller.state.thumbLX = 0.9f;
        ReflectionHelpers.callInstanceMethod(view, "processJoystickInput",
                ReflectionHelpers.ClassParameter.from(ExternalController.class, controller));

        // Return to center.
        controller.state.thumbLX = 0f;
        ReflectionHelpers.callInstanceMethod(view, "processJoystickInput",
                ReflectionHelpers.ClassParameter.from(ExternalController.class, controller));

        assertEquals(
                java.util.Arrays.asList("DOWN:KEY_A", "UP:KEY_A", "DOWN:KEY_D", "UP:KEY_D"),
                events
        );
    }

    @Test
    public void faceButtonOnlyProfileDoesNotSwallowJoystickMotionEvents() {
        Context context = RuntimeEnvironment.getApplication();
        InputControlsView view = new InputControlsView(context);
        ControlsProfile profile = new ControlsProfile(context, 777);
        ExternalController controller = new ExternalController();
        controller.setId("btn-only");
        ReflectionHelpers.setField(controller, "deviceId", 44);
        ExternalControllerBinding btnA = new ExternalControllerBinding();
        btnA.setKeyCode(KeyEvent.KEYCODE_BUTTON_A);
        btnA.setBinding(Binding.KEY_E);
        controller.addControllerBinding(btnA);

        assertFalse(
                "Face-button-only bindings must not claim axis/trigger motion events",
                (Boolean) ReflectionHelpers.callStaticMethod(
                        InputControlsView.class,
                        "hasAnyAxisOrTriggerBinding",
                        ReflectionHelpers.ClassParameter.from(ExternalController.class, controller)
                )
        );

        ExternalControllerBinding stickRight = new ExternalControllerBinding();
        stickRight.setKeyCode(ExternalControllerBinding.getKeyCodeForAxis(MotionEvent.AXIS_Z, (byte) 1));
        stickRight.setBinding(Binding.MOUSE_MOVE_RIGHT);
        controller.addControllerBinding(stickRight);
        assertTrue(
                "Adding an axis binding must enable motion event interception",
                (Boolean) ReflectionHelpers.callStaticMethod(
                        InputControlsView.class,
                        "hasAnyAxisOrTriggerBinding",
                        ReflectionHelpers.ClassParameter.from(ExternalController.class, controller)
                )
        );
    }

    @Test
    public void activityDispatchGenericMotionEventRoutesJoystickToInputControlsView() {
        XServerDisplayActivity activity = Robolectric.buildActivity(XServerDisplayActivity.class).get();
        final boolean[] inputControlsCalled = {false};

        InputControlsView fakeIcv = new InputControlsView(activity) {
            @Override
            public boolean onGenericMotionEvent(MotionEvent event) {
                inputControlsCalled[0] = true;
                return true;
            }
        };
        Object inputCoordinator = ReflectionHelpers.getField(activity, "inputCoordinator");
        Object controlsBinder = ReflectionHelpers.getField(inputCoordinator, "controlsBinder");
        ReflectionHelpers.setField(controlsBinder, "inputControlsView", fakeIcv);

        MotionEvent joystickEvent = buildJoystickMotionEvent(7, 0f, 0f, 0.8f, -0.5f, 0f, 0f);
        try {
            assertTrue(activity.dispatchGenericMotionEvent(joystickEvent));
            assertTrue("Joystick motion events must reach InputControlsView", inputControlsCalled[0]);
        } finally {
            joystickEvent.recycle();
        }
    }

    @Test
    public void winHandlerHonorsXInputToggleAndDeduplicatesCompositeDescriptorSlots() throws Exception {
        Context context = RuntimeEnvironment.getApplication();
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(context);
        prefs.edit().putBoolean("xinput_toggle", true).commit();
        try {
            XServerDisplayActivity activity = Robolectric.buildActivity(XServerDisplayActivity.class).get();
            WinHandler disabledHandler = new WinHandler(activity);
            assertTrue("xinput_toggle=true must initialize xinputDisabled=true",
                    (Boolean) ReflectionHelpers.getField(disabledHandler, "xinputDisabled"));
        } finally {
            prefs.edit().putBoolean("xinput_toggle", false).commit();
        }

        // Composite multi-node deduplication: two deviceIds sharing one descriptor must map to one slot.
        XServerDisplayActivity activity = Robolectric.buildActivity(XServerDisplayActivity.class).get();
        WinHandler handler = new WinHandler(activity);
        Map<String, Integer> descriptorToSlot = ReflectionHelpers.getField(handler, "descriptorToSlot");
        Map<Integer, Integer> deviceToSlot = ReflectionHelpers.getField(handler, "deviceToSlot");

        Method assignSlot = WinHandler.class.getDeclaredMethod("assignSlot", int.class);
        assignSlot.setAccessible(true);
        Method releaseSlot = WinHandler.class.getDeclaredMethod("releaseSlot", int.class);
        releaseSlot.setAccessible(true);

        int slotA = (Integer) assignSlot.invoke(handler, 101);
        assertEquals(0, slotA);
        descriptorToSlot.put("composite-desc-1", slotA);
        // Simulate a second HID sub-device sharing the same slot in deviceToSlot.
        deviceToSlot.put(102, slotA);

        // Disconnecting node 102 while node 101 is still connected must keep slot 0 allocated.
        releaseSlot.invoke(handler, 102);
        assertEquals(Integer.valueOf(0), deviceToSlot.get(101));
        assertEquals(Integer.valueOf(0), descriptorToSlot.get("composite-desc-1"));

        // Disconnecting the last node releases descriptorToSlot cleanly.
        releaseSlot.invoke(handler, 101);
        assertFalse(descriptorToSlot.containsKey("composite-desc-1"));
    }

    @Test
    public void activityDispatchGenericMotionEventDoesNotLeakGamepadEventToTouchpadMouse() {
        XServerDisplayActivity activity = Robolectric.buildActivity(XServerDisplayActivity.class).get();
        final boolean[] winHandlerAccepts = {true};
        final boolean[] touchpadCalled = {false};

        WinHandler fakeWinHandler = new WinHandler(activity) {
            @Override
            public boolean onGenericMotionEvent(MotionEvent event) {
                return winHandlerAccepts[0];
            }
        };
        AndroidDisplayInputSink dummySink = new NativeDisplayInputSink(new ScreenInfo("1280x720"));
        TouchpadView fakeTouchpad = new TouchpadView(activity, dummySink, null, null) {
            @Override
            public boolean onExternalMouseEvent(MotionEvent event) {
                touchpadCalled[0] = true;
                return true;
            }
        };
        Object sessionController = ReflectionHelpers.getField(activity, "sessionController");
        Object inputCoordinator = ReflectionHelpers.getField(activity, "inputCoordinator");
        ReflectionHelpers.setField(sessionController, "winHandler", fakeWinHandler);
        ReflectionHelpers.setField(inputCoordinator, "touchpadView", fakeTouchpad);

        MotionEvent compositeGamepadEvent = buildMotionEventWithSource(
                9, InputDevice.SOURCE_JOYSTICK | InputDevice.SOURCE_MOUSE, 0.7f, -0.4f);
        try {
            assertTrue(activity.dispatchGenericMotionEvent(compositeGamepadEvent));
            assertFalse(
                    "Composite gamepad motion handled by WinHandler must not leak into TouchpadView mouse mode",
                    touchpadCalled[0]
            );
        } finally {
            compositeGamepadEvent.recycle();
        }

        winHandlerAccepts[0] = false;
        MotionEvent pureMouseEvent = buildMotionEventWithSource(
                10, InputDevice.SOURCE_MOUSE, 12f, 24f);
        try {
            assertTrue(activity.dispatchGenericMotionEvent(pureMouseEvent));
            assertTrue("Unhandled external mouse events must still reach TouchpadView", touchpadCalled[0]);
        } finally {
            pureMouseEvent.recycle();
        }
    }

    private static MotionEvent buildMotionEventWithSource(int deviceId, int source, float x, float y) {
        MotionEvent.PointerProperties[] props = new MotionEvent.PointerProperties[1];
        props[0] = new MotionEvent.PointerProperties();
        props[0].id = 0;
        props[0].toolType = MotionEvent.TOOL_TYPE_UNKNOWN;

        MotionEvent.PointerCoords[] coords = new MotionEvent.PointerCoords[1];
        coords[0] = new MotionEvent.PointerCoords();
        coords[0].setAxisValue(MotionEvent.AXIS_X, x);
        coords[0].setAxisValue(MotionEvent.AXIS_Y, y);

        return MotionEvent.obtain(
                0L, 0L, MotionEvent.ACTION_MOVE,
                1, props, coords,
                0, 0, 1f, 1f,
                deviceId, 0,
                source, 0
        );
    }

    private static MotionEvent buildJoystickMotionEvent(
            int deviceId, float x, float y, float z, float rz, float hatX, float hatY) {
        MotionEvent.PointerProperties[] props = new MotionEvent.PointerProperties[1];
        props[0] = new MotionEvent.PointerProperties();
        props[0].id = 0;
        props[0].toolType = MotionEvent.TOOL_TYPE_UNKNOWN;

        MotionEvent.PointerCoords[] coords = new MotionEvent.PointerCoords[1];
        coords[0] = new MotionEvent.PointerCoords();
        coords[0].setAxisValue(MotionEvent.AXIS_X, x);
        coords[0].setAxisValue(MotionEvent.AXIS_Y, y);
        coords[0].setAxisValue(MotionEvent.AXIS_Z, z);
        coords[0].setAxisValue(MotionEvent.AXIS_RZ, rz);
        coords[0].setAxisValue(MotionEvent.AXIS_HAT_X, hatX);
        coords[0].setAxisValue(MotionEvent.AXIS_HAT_Y, hatY);

        return MotionEvent.obtain(
                0L, 0L, MotionEvent.ACTION_MOVE,
                1, props, coords,
                0, 0, 1f, 1f,
                deviceId, 0,
                InputDevice.SOURCE_JOYSTICK | InputDevice.SOURCE_GAMEPAD,
                0
        );
    }
}
