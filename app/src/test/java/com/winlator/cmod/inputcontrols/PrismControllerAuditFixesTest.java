package com.winlator.cmod.inputcontrols;

import android.content.Context;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;

import com.winlator.cmod.R;
import com.winlator.cmod.XServerDisplayActivity;
import com.winlator.cmod.display.NativeDisplayInputSink;
import com.winlator.cmod.widget.InputControlsView;
import com.winlator.cmod.winhandler.WinHandler;
import com.winlator.cmod.xserver.ScreenInfo;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.InputDeviceBuilder;
import org.robolectric.util.ReflectionHelpers;

import java.io.File;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class PrismControllerAuditFixesTest {

    private static InputDevice genericGamepad(int id, boolean explicitTriggerRanges) {
        InputDeviceBuilder builder = InputDeviceBuilder.newBuilder()
                .setId(id)
                .setName("Generic BT Gamepad")
                .setVendorId(0x1234)
                .setProductId(0x5678)
                .setExternal(true)
                .setSources(InputDevice.SOURCE_GAMEPAD | InputDevice.SOURCE_JOYSTICK)
                .addMotionRange(MotionEvent.AXIS_X, InputDevice.SOURCE_JOYSTICK, -1.0f, 1.0f, 0.0f, 0.0f, 0.0f)
                .addMotionRange(MotionEvent.AXIS_Y, InputDevice.SOURCE_JOYSTICK, -1.0f, 1.0f, 0.0f, 0.0f, 0.0f)
                .addMotionRange(MotionEvent.AXIS_RX, InputDevice.SOURCE_JOYSTICK, -1.0f, 1.0f, 0.0f, 0.0f, 0.0f)
                .addMotionRange(MotionEvent.AXIS_RY, InputDevice.SOURCE_JOYSTICK, -1.0f, 1.0f, 0.0f, 0.0f, 0.0f);
        if (explicitTriggerRanges) {
            builder.addMotionRange(MotionEvent.AXIS_LTRIGGER, InputDevice.SOURCE_JOYSTICK, 0.0f, 1.0f, 0.0f, 0.0f, 0.0f)
                    .addMotionRange(MotionEvent.AXIS_RTRIGGER, InputDevice.SOURCE_JOYSTICK, 0.0f, 1.0f, 0.0f, 0.0f, 0.0f);
        } else {
            builder.addMotionRange(MotionEvent.AXIS_Z, InputDevice.SOURCE_JOYSTICK, 0.0f, 1.0f, 0.0f, 0.0f, 0.0f)
                    .addMotionRange(MotionEvent.AXIS_RZ, InputDevice.SOURCE_JOYSTICK, 0.0f, 1.0f, 0.0f, 0.0f, 0.0f);
        }
        return builder.build();
    }

    private static MotionEvent joystickEvent(InputDevice device, float x, float y, float z, float rz) {
        MotionEvent.PointerProperties properties = new MotionEvent.PointerProperties();
        properties.id = 0;
        properties.toolType = MotionEvent.TOOL_TYPE_UNKNOWN;
        MotionEvent.PointerCoords coords = new MotionEvent.PointerCoords();
        coords.setAxisValue(MotionEvent.AXIS_X, x);
        coords.setAxisValue(MotionEvent.AXIS_Y, y);
        coords.setAxisValue(MotionEvent.AXIS_Z, z);
        coords.setAxisValue(MotionEvent.AXIS_RZ, rz);
        MotionEvent event = MotionEvent.obtain(0L, 0L, MotionEvent.ACTION_MOVE,
                1, new MotionEvent.PointerProperties[]{properties},
                new MotionEvent.PointerCoords[]{coords},
                0, 0, 1f, 1f, device.getId(), 0,
                InputDevice.SOURCE_JOYSTICK | InputDevice.SOURCE_GAMEPAD, 0);
        Shadows.shadowOf(event).setDevice(device);
        return event;
    }

    private static KeyEvent keyEvent(InputDevice device, int action, int keyCode) {
        KeyEvent event = new KeyEvent(0L, 0L, action, keyCode, 0, 0,
                device.getId(), 0, 0, InputDevice.SOURCE_GAMEPAD);
        Shadows.shadowOf(event).setDevice(device);
        return event;
    }

    @Test
    public void unipolarZAndRzTriggersAreReadWhenExplicitTriggerAxesAreAbsent() {
        InputDevice device = genericGamepad(61, false);
        ExternalController controller = new ExternalController();
        MotionEvent event = joystickEvent(device, 0f, 0f, 1.0f, 0.75f);
        try {
            assertTrue(controller.updateStateFromMotionEvent(event));
            assertEquals(1.0f, controller.state.triggerL, 0.001f);
            assertEquals(0.75f, controller.state.triggerR, 0.001f);
            assertTrue(controller.state.isPressed(ExternalController.IDX_BUTTON_L2));
            assertTrue(controller.state.isPressed(ExternalController.IDX_BUTTON_R2));
            assertEquals(1.0f, ExternalController.readTriggerValue(event, true), 0.001f);
            assertEquals(0.75f, ExternalController.readTriggerValue(event, false), 0.001f);
        } finally {
            event.recycle();
        }
    }

    @Test
    public void bipolarZAndRzRightStickAreNotMistakenForTriggers() {
        InputDevice device = InputDeviceBuilder.newBuilder()
                .setId(62)
                .setName("Xbox Layout Gamepad")
                .setExternal(true)
                .setSources(InputDevice.SOURCE_GAMEPAD | InputDevice.SOURCE_JOYSTICK)
                .addMotionRange(MotionEvent.AXIS_X, InputDevice.SOURCE_JOYSTICK, -1f, 1f, 0f, 0f, 0f)
                .addMotionRange(MotionEvent.AXIS_Y, InputDevice.SOURCE_JOYSTICK, -1f, 1f, 0f, 0f, 0f)
                .addMotionRange(MotionEvent.AXIS_Z, InputDevice.SOURCE_JOYSTICK, -1f, 1f, 0f, 0f, 0f)
                .addMotionRange(MotionEvent.AXIS_RZ, InputDevice.SOURCE_JOYSTICK, -1f, 1f, 0f, 0f, 0f)
                .build();
        ExternalController controller = new ExternalController();
        MotionEvent event = joystickEvent(device, 0f, 0f, 0.8f, -0.7f);
        try {
            assertTrue(controller.updateStateFromMotionEvent(event));
            assertEquals(0f, controller.state.triggerL, 0.001f);
            assertEquals(0f, controller.state.triggerR, 0.001f);
            assertFalse(controller.state.isPressed(ExternalController.IDX_BUTTON_L2));
            assertFalse(controller.state.isPressed(ExternalController.IDX_BUTTON_R2));
            assertEquals(0.8f, controller.state.thumbRX, 0.001f);
            assertEquals(-0.7f, controller.state.thumbRY, 0.001f);
        } finally {
            event.recycle();
        }
    }

    @Test
    public void heldDigitalL2AndR2SurviveStickMotionWithAnalogRangesPresent() {
        InputDevice device = genericGamepad(63, true);
        ExternalController controller = new ExternalController();
        controller.updateStateFromKeyEvent(keyEvent(device, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BUTTON_L2));
        controller.updateStateFromKeyEvent(keyEvent(device, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BUTTON_R2));
        assertTrue(controller.state.isPressed(ExternalController.IDX_BUTTON_L2));
        assertTrue(controller.state.isPressed(ExternalController.IDX_BUTTON_R2));

        MotionEvent stickMove = joystickEvent(device, 0.6f, -0.4f, 0f, 0f);
        try {
            assertTrue(controller.updateStateFromMotionEvent(stickMove));
            assertEquals(1.0f, controller.state.triggerL, 0.001f);
            assertEquals(1.0f, controller.state.triggerR, 0.001f);
            assertTrue(controller.state.isPressed(ExternalController.IDX_BUTTON_L2));
            assertTrue(controller.state.isPressed(ExternalController.IDX_BUTTON_R2));
        } finally {
            stickMove.recycle();
        }

        controller.updateStateFromKeyEvent(keyEvent(device, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BUTTON_L2));
        assertFalse(controller.state.isPressed(ExternalController.IDX_BUTTON_L2));
        assertTrue(controller.state.isPressed(ExternalController.IDX_BUTTON_R2));
    }

    @Test
    public void placeholderNoneBindingDoesNotSwallowL3OrEnableMotionCapture() {
        Context context = RuntimeEnvironment.getApplication();
        InputDevice device = genericGamepad(64, false);
        ExternalController controller = new ExternalController();
        controller.setId("none-binding-test");
        controller.setName("Generic BT Gamepad");
        ReflectionHelpers.setField(controller, "deviceId", 64);
        ExternalControllerBinding placeholder = new ExternalControllerBinding();
        placeholder.setKeyCode(KeyEvent.KEYCODE_BUTTON_THUMBL);
        placeholder.setBinding(Binding.NONE);
        controller.addControllerBinding(placeholder);

        assertFalse("A NONE binding must not claim joystick motion events",
                (Boolean) ReflectionHelpers.callStaticMethod(InputControlsView.class,
                        "hasAnyAxisOrTriggerBinding",
                        ReflectionHelpers.ClassParameter.from(ExternalController.class, controller)));

        ControlsProfile profile = new ControlsProfile(context, 98765) {
            @Override
            public ExternalController getController(int deviceId) {
                return controller;
            }
        };
        InputControlsView view = new InputControlsView(context);
        view.layout(0, 0, 2400, 1080);
        view.setProfile(profile);

        KeyEvent l3Down = keyEvent(device, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BUTTON_THUMBL);
        assertFalse("A NONE binding must not swallow L3 key events", view.onKeyEvent(l3Down));

        MotionEvent motion = joystickEvent(device, 0f, 0f, 0.5f, 0f);
        try {
            assertFalse("A NONE binding must not swallow joystick motion events",
                    view.onGenericMotionEvent(motion));
        } finally {
            motion.recycle();
        }
    }

    private static final class RecordingWinHandler extends WinHandler {
        int sendCount;
        ExternalController lastController;

        RecordingWinHandler(XServerDisplayActivity activity) {
            super(activity);
        }

        @Override
        public void sendGamepadState(ExternalController controller) {
            sendCount++;
            lastController = controller;
        }
    }

    @Test
    public void customBindingMotionEventIsConsumedAndStillForwardsUnboundRawState() {
        Context context = RuntimeEnvironment.getApplication();
        InputDevice device = genericGamepad(65, false);
        XServerDisplayActivity activity = Robolectric.buildActivity(XServerDisplayActivity.class).get();
        RecordingWinHandler winHandler = new RecordingWinHandler(activity);
        MotionEvent event = joystickEvent(device, -0.8f, 0f, 1.0f, 0.5f);
        try {
            NativeDisplayInputSink sink = new NativeDisplayInputSink(new ScreenInfo("1280x720"));
            sink.setWinHandler(winHandler);
            InputControlsView view = new InputControlsView(context);
            view.layout(0, 0, 2400, 1080);
            view.setInputSink(sink);

            ExternalController controller = new ExternalController();
            controller.setId("custom-binding-test");
            ReflectionHelpers.setField(controller, "deviceId", 65);
            ExternalControllerBinding keyboardBinding = new ExternalControllerBinding();
            keyboardBinding.setKeyCode(ExternalControllerBinding.getKeyCodeForAxis(MotionEvent.AXIS_X, (byte) -1));
            keyboardBinding.setBinding(Binding.KEY_A);
            controller.addControllerBinding(keyboardBinding);
            ControlsProfile profile = new ControlsProfile(context, 98764) {
                @Override
                public ExternalController getController(int deviceId) {
                    return controller;
                }
            };
            view.setProfile(profile);

            assertTrue("Custom binding must consume the joystick motion event", view.onGenericMotionEvent(event));
            assertEquals("Consumed custom-binding motion must still forward raw state", 1, winHandler.sendCount);
            assertEquals(1.0f, winHandler.lastController.state.triggerL, 0.001f);
            assertEquals(0.5f, winHandler.lastController.state.triggerR, 0.001f);
            assertEquals(-0.8f, winHandler.lastController.state.thumbLX, 0.001f);
        } finally {
            event.recycle();
            winHandler.closeFakeInputWriter();
        }
    }

    @Test
    public void loadControllersMarksLoadedWhenControllersFieldOrFileIsAbsent() throws Exception {
        Context context = RuntimeEnvironment.getApplication();
        File profilesDir = InputControlsManager.getProfilesDir(context);
        if (!profilesDir.isDirectory()) profilesDir.mkdirs();
        File profileFile = new File(profilesDir, "controls-98766.icp");
        if (profileFile.exists()) profileFile.delete();
        try {
            JSONObject root = new JSONObject();
            root.put("id", 98766);
            root.put("name", "No Controllers Field");
            root.put("elements", new JSONArray());
            // Use the same write path as production profiles.
            com.winlator.cmod.core.FileUtils.writeString(profileFile, root.toString());
            ControlsProfile profile = InputControlsManager.loadProfile(context, profileFile);
            assertTrue(profile.loadControllers().isEmpty());
            java.lang.reflect.Field loadedField = ControlsProfile.class.getDeclaredField("controllersLoaded");
            loadedField.setAccessible(true);
            assertTrue("Absent controllers field must mark controllers loaded", loadedField.getBoolean(profile));

            ControlsProfile missing = new ControlsProfile(context, 98767);
            File missingFile = ControlsProfile.getProfileFile(context, 98767);
            if (missingFile.exists()) missingFile.delete();
            assertTrue(missing.loadControllers().isEmpty());
            assertTrue("Missing profile file must mark controllers loaded", loadedField.getBoolean(missing));
        } finally {
            if (profileFile.exists()) profileFile.delete();
        }
    }
}
