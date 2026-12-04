package com.winlator.cmod.inputcontrols;

import android.view.InputDevice;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.InputDeviceBuilder;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class ExternalControllerTest {
    @Test
    public void rejectsXiaomiUinputEvenWhenAndroidReportsGamepadSources() {
        assertFalse(ExternalController.isGameController(gamepad("Uinput-xiaomi", false)));
        assertFalse(ExternalController.isGameController(gamepad("ui-input-xiaomi", false)));
    }

    @Test
    public void stillAcceptsPhysicalControllers() {
        assertTrue(ExternalController.isGameController(gamepad("Xbox Wireless Controller", true)));
        assertTrue(ExternalController.isGameController(gamepad("Built-in Gamepad", false)));
    }

    @Test
    public void persistentDeviceBlockingPersistsAcrossReinitialization() {
        InputDevice device = gamepad("Generic Bluetooth Gamepad", true);
        String descriptor = ExternalController.getDeviceDescriptor(device);
        ExternalController.initializeBlockedDevices(org.robolectric.RuntimeEnvironment.getApplication());
        try {
            ExternalController.setBlocked(descriptor, false);
            assertTrue(ExternalController.isGameController(device));
            ExternalController.setBlocked(descriptor, true);
            assertFalse(ExternalController.isGameController(device));
            ExternalController.initializeBlockedDevices(org.robolectric.RuntimeEnvironment.getApplication());
            assertFalse(ExternalController.isGameController(device));
        } finally {
            ExternalController.setBlocked(descriptor, false);
        }
    }

    @Test
    public void rejectsAlphabeticHybridBluetoothKeyboardWithoutGamepadControls() {
        InputDevice btKeyboard = InputDeviceBuilder.newBuilder()
                .setId(42)
                .setName("Logitech K380")
                .setExternal(true)
                .setKeyboardType(InputDevice.KEYBOARD_TYPE_ALPHABETIC)
                .setSources(InputDevice.SOURCE_KEYBOARD | InputDevice.SOURCE_GAMEPAD)
                .build();
        assertFalse(ExternalController.isGameController(btKeyboard));
    }

    @Test
    public void winHandlerEvictsCachedControllerOnceDeviceIsBlocked() throws Exception {
        InputDevice device = gamepad("Cached BT Gamepad", true);
        String descriptor = ExternalController.getDeviceDescriptor(device);
        ExternalController.initializeBlockedDevices(org.robolectric.RuntimeEnvironment.getApplication());
        try {
            ExternalController.setBlocked(descriptor, false);
            ExternalController cached = new ExternalController();
            cached.setId(descriptor);
            cached.setName("Cached BT Gamepad");

            com.winlator.cmod.XServerDisplayActivity activity =
                    org.robolectric.Robolectric.buildActivity(com.winlator.cmod.XServerDisplayActivity.class).get();
            com.winlator.cmod.winhandler.WinHandler handler =
                    new com.winlator.cmod.winhandler.WinHandler(activity);
            java.lang.reflect.Field controllersField =
                    com.winlator.cmod.winhandler.WinHandler.class.getDeclaredField("controllers");
            controllersField.setAccessible(true);
            @SuppressWarnings("unchecked")
            java.util.Map<Integer, ExternalController> map =
                    (java.util.Map<Integer, ExternalController>) controllersField.get(handler);
            map.put(77, cached);

            java.lang.reflect.Method getController =
                    com.winlator.cmod.winhandler.WinHandler.class.getDeclaredMethod("getController", int.class);
            getController.setAccessible(true);
            org.junit.Assert.assertSame(cached, getController.invoke(handler, 77));

            // Once blocked at runtime, cached controller must be evicted and return null.
            ExternalController.setBlocked(descriptor, true);
            org.junit.Assert.assertNull(getController.invoke(handler, 77));
            assertFalse(map.containsKey(77));
        } finally {
            ExternalController.setBlocked(descriptor, false);
        }
    }

    private static InputDevice gamepad(String name, boolean external) {
        return InputDeviceBuilder.newBuilder()
                .setId(1)
                .setName(name)
                .setExternal(external)
                .setSources(InputDevice.SOURCE_GAMEPAD | InputDevice.SOURCE_JOYSTICK)
                .build();
    }
}
