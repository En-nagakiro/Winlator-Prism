package com.winlator.cmod.inputcontrols;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;

import androidx.annotation.Nullable;
import androidx.preference.PreferenceManager;

import com.winlator.cmod.XServerDisplayActivity;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Objects;

public class ExternalController {
    public static final byte IDX_BUTTON_A = 0;
    public static final byte IDX_BUTTON_B = 1;
    public static final byte IDX_BUTTON_X = 2;
    public static final byte IDX_BUTTON_Y = 3;
    public static final byte IDX_BUTTON_L1 = 4;
    public static final byte IDX_BUTTON_R1 = 5;
    public static final byte IDX_BUTTON_SELECT = 6;
    public static final byte IDX_BUTTON_START = 7;
    public static final byte IDX_BUTTON_L3 = 8;
    public static final byte IDX_BUTTON_R3 = 9;
    public static final byte IDX_BUTTON_L2 = 10;
    public static final byte IDX_BUTTON_R2 = 11;
    private static final float TRIGGER_DEAD_ZONE = 0.02f;
    private static final float TRIGGER_BUTTON_THRESHOLD = 0.5f;
    private static final int VENDOR_MICROSOFT = 0x045E;
    private static final int VENDOR_NINTENDO = 0x057E;
    private static final int VENDOR_SONY = 0x054C;
    private String name;
    private String id;
    private int deviceId = -1;
    private final ArrayList<ExternalControllerBinding> controllerBindings = new ArrayList<>();
    public final GamepadState state = new GamepadState();
    public final GamepadState remappedState = new GamepadState();
    private XServerDisplayActivity activity;



    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }








    // Remove static keyword
    public static final HashMap<Byte, Byte> buttonMappings = new HashMap<>();


    private boolean triggerLPressedViaButton = false;
    private boolean triggerRPressedViaButton = false;
    private boolean seenNegativeLTrigger = false;
    private boolean seenNegativeBrake = false;
    private boolean seenNegativeRTrigger = false;
    private boolean seenNegativeGas = false;
    private boolean analogTriggerLSeen = false;
    private boolean analogTriggerRSeen = false;


    public int getDeviceId() {
        if (this.deviceId != -1) {
            InputDevice cached = InputDevice.getDevice(this.deviceId);
            if (cached == null || !isGameController(cached)
                    || (id != null && !Objects.equals(getDeviceDescriptor(cached), id))) {
                this.deviceId = -1;
            }
        }
        if (this.deviceId == -1) {
            for (int devId : InputDevice.getDeviceIds()) {
                InputDevice device = InputDevice.getDevice(devId);
                if (isGameController(device) && Objects.equals(getDeviceDescriptor(device), id)) {
                    this.deviceId = devId;
                    break;
                }
            }
        }
        return this.deviceId;
    }

    public boolean isConnected() {
        for (int devId : InputDevice.getDeviceIds()) {
            InputDevice device = InputDevice.getDevice(devId);
            if (isGameController(device) && Objects.equals(getDeviceDescriptor(device), id)) return true;
        }
        return false;
    }

    public ExternalControllerBinding getControllerBinding(int keyCode) {
        for (ExternalControllerBinding controllerBinding : controllerBindings) {
            if (controllerBinding.getKeyCode() == keyCode) return controllerBinding;
        }
        return null;
    }

    public ExternalControllerBinding getControllerBindingAt(int index) {
        return controllerBindings.get(index);
    }

    public void addControllerBinding(ExternalControllerBinding controllerBinding) {
        if (getControllerBinding(controllerBinding.getKeyCode()) == null) controllerBindings.add(controllerBinding);
    }

    public int getPosition(ExternalControllerBinding controllerBinding) {
        return controllerBindings.indexOf(controllerBinding);
    }

    public void removeControllerBinding(ExternalControllerBinding controllerBinding) {
        controllerBindings.remove(controllerBinding);
    }

    public void setButtonMapping(byte originalButton, byte mappedButton) {
        buttonMappings.put(originalButton, mappedButton);
        // Remove triggerType handling from here
    }


    public byte getMappedButton(byte originalButton) {
        byte mappedButton = buttonMappings.getOrDefault(originalButton, originalButton);
//        Log.d("ExternalController", "getMappedButton: Original button = " + originalButton + ", Mapped button = " + mappedButton);
        return mappedButton;
    }


    public int getControllerBindingCount() {
        return controllerBindings.size();
    }

    public JSONObject toJSONObject() {
        try {
            if (controllerBindings.isEmpty()) return null;
            JSONObject controllerJSONObject = new JSONObject();
            controllerJSONObject.put("id", id);
            controllerJSONObject.put("name", name);

            JSONArray controllerBindingsJSONArray = new JSONArray();
            for (ExternalControllerBinding controllerBinding : controllerBindings) controllerBindingsJSONArray.put(controllerBinding.toJSONObject());
            controllerJSONObject.put("controllerBindings", controllerBindingsJSONArray);

            return controllerJSONObject;
        }
        catch (JSONException e) {
            return null;
        }
    }

    @Override
    public boolean equals(@Nullable Object obj) {
        return obj instanceof ExternalController ? Objects.equals(((ExternalController) obj).id, this.id) : super.equals(obj);
    }

    static boolean shouldUseRxRyForRightStick(InputDevice device, int source) {
        if (device == null) return false;
        InputDevice.MotionRange rxRange = findMotionRange(device, MotionEvent.AXIS_RX, source);
        InputDevice.MotionRange ryRange = findMotionRange(device, MotionEvent.AXIS_RY, source);
        if (rxRange == null) return false;
        InputDevice.MotionRange zRange = findMotionRange(device, MotionEvent.AXIS_Z, source);
        if (zRange == null) return true;
        if (ryRange != null) {
            InputDevice.MotionRange rzRange = findMotionRange(device, MotionEvent.AXIS_RZ, source);
            // If AXIS_Z is unipolar [0, 1] (used as a trigger) or AXIS_RZ is absent, right stick lives on RX/RY.
            if (rzRange == null || zRange.getMin() >= -0.1f) {
                return true;
            }
        }
        return false;
    }

    private void processJoystickInput(MotionEvent event, int historyPos) {
        state.thumbLX = getCenteredAxis(event, MotionEvent.AXIS_X, historyPos);
        state.thumbLY = getCenteredAxis(event, MotionEvent.AXIS_Y, historyPos);

        InputDevice device = event.getDevice();
        int source = event.getSource();
        if (shouldUseRxRyForRightStick(device, source)) {
            state.thumbRX = getCenteredAxis(event, MotionEvent.AXIS_RX, historyPos);
            state.thumbRY = getCenteredAxis(event, MotionEvent.AXIS_RY, historyPos);
        } else {
            state.thumbRX = getCenteredAxis(event, MotionEvent.AXIS_Z, historyPos);
            state.thumbRY = getCenteredAxis(event, MotionEvent.AXIS_RZ, historyPos);
        }

        if (historyPos == -1) {
            float axisX = getCenteredAxis(event, MotionEvent.AXIS_HAT_X, historyPos);
            float axisY = getCenteredAxis(event, MotionEvent.AXIS_HAT_Y, historyPos);

            state.dpad[0] = axisY <= -0.5f;
            state.dpad[1] = axisX >= 0.5f;
            state.dpad[2] = axisY >= 0.5f;
            state.dpad[3] = axisX <= -0.5f;
        }
    }

    /**
     * Normalizes a single analog trigger axis into [0.0f, 1.0f].
     * Prevents bipolar [-1, 1] descriptors from initializing as 0.5f (half-pressed) on boot
     * before the controller emits its first resting negative value (Ludashi #786).
     */
    public static float normalizeTriggerAxis(float rawValue, float min, float max, float flat, boolean seenNegative) {
        if (!Float.isFinite(rawValue)) return 0.0f;
        float normalized;
        if (min < -0.5f && max > 0.5f) {
            if (!seenNegative) {
                if (rawValue <= 0.0f) return 0.0f;
                normalized = rawValue / max;
            } else {
                normalized = (rawValue - min) / (max - min);
            }
        } else if (max > min) {
            normalized = (rawValue - min) / (max - min);
        } else {
            normalized = rawValue;
        }
        if (!Float.isFinite(normalized) || normalized <= 0.0f) return 0.0f;
        if (normalized > 1.0f) normalized = 1.0f;
        float deadZone = (Float.isFinite(flat) && flat > 0.0f && flat < 0.25f)
                ? Math.max(flat, TRIGGER_DEAD_ZONE)
                : TRIGGER_DEAD_ZONE;
        return normalized <= deadZone ? 0.0f : normalized;
    }

    private static InputDevice.MotionRange findMotionRange(InputDevice device, int axis, int source) {
        if (device == null) return null;
        InputDevice.MotionRange range = device.getMotionRange(axis, source);
        return range != null ? range : device.getMotionRange(axis);
    }

    private static boolean hasTriggerMotionRange(InputDevice device, int source, int primaryAxis, int secondaryAxis) {
        return findMotionRange(device, primaryAxis, source) != null
                || findMotionRange(device, secondaryAxis, source) != null;
    }

    private static boolean isUnipolarTriggerRange(InputDevice.MotionRange range) {
        return range != null && range.getMin() >= -0.1f && range.getMax() > range.getMin();
    }

    private static InputDevice.MotionRange findFallbackTriggerRange(InputDevice device, int source,
                                                                    int primaryAxis, int secondaryAxis,
                                                                    int fallbackAxis) {
        if (hasTriggerMotionRange(device, source, primaryAxis, secondaryAxis)) return null;
        InputDevice.MotionRange range = findMotionRange(device, fallbackAxis, source);
        return isUnipolarTriggerRange(range) ? range : null;
    }

    private static boolean hasTriggerMotionRange(InputDevice device, int source, int primaryAxis,
                                                 int secondaryAxis, int fallbackAxis) {
        return hasTriggerMotionRange(device, source, primaryAxis, secondaryAxis)
                || findFallbackTriggerRange(device, source, primaryAxis, secondaryAxis, fallbackAxis) != null;
    }

    public static float readTriggerValue(MotionEvent event, boolean isLeft) {
        if (event == null) return 0.0f;
        InputDevice device = event.getDevice();
        int source = event.getSource();
        int primaryAxis = isLeft ? MotionEvent.AXIS_LTRIGGER : MotionEvent.AXIS_RTRIGGER;
        int secondaryAxis = isLeft ? MotionEvent.AXIS_BRAKE : MotionEvent.AXIS_GAS;
        int fallbackAxis = isLeft ? MotionEvent.AXIS_Z : MotionEvent.AXIS_RZ;
        float value = 0.0f;
        boolean hasRange = false;

        InputDevice.MotionRange primaryRange = findMotionRange(device, primaryAxis, source);
        if (primaryRange != null) {
            hasRange = true;
            value = Math.max(value, normalizeTriggerAxis(event.getAxisValue(primaryAxis),
                    primaryRange.getMin(), primaryRange.getMax(), primaryRange.getFlat(), false));
        }
        InputDevice.MotionRange secondaryRange = findMotionRange(device, secondaryAxis, source);
        if (secondaryRange != null) {
            hasRange = true;
            value = Math.max(value, normalizeTriggerAxis(event.getAxisValue(secondaryAxis),
                    secondaryRange.getMin(), secondaryRange.getMax(), secondaryRange.getFlat(), false));
        }
        InputDevice.MotionRange fallbackRange = findFallbackTriggerRange(device, source,
                primaryAxis, secondaryAxis, fallbackAxis);
        if (fallbackRange != null) {
            hasRange = true;
            value = Math.max(value, normalizeTriggerAxis(event.getAxisValue(fallbackAxis),
                    fallbackRange.getMin(), fallbackRange.getMax(), fallbackRange.getFlat(), false));
        }
        if (!hasRange) {
            value = Math.max(normalizeTriggerAxis(event.getAxisValue(primaryAxis), 0.0f, 1.0f, 0.0f, false),
                    normalizeTriggerAxis(event.getAxisValue(secondaryAxis), 0.0f, 1.0f, 0.0f, false));
        }
        return value;
    }

    private float readIndependentTrigger(MotionEvent event, InputDevice device, int source,
                                         int primaryAxis, int secondaryAxis, int fallbackAxis, boolean isLeft) {
        float primaryVal = 0.0f;
        float secondaryVal = 0.0f;
        float fallbackVal = 0.0f;
        boolean hasRange = false;

        InputDevice.MotionRange primaryRange = findMotionRange(device, primaryAxis, source);
        if (primaryRange != null) {
            hasRange = true;
            float raw = event.getAxisValue(primaryAxis);
            if (primaryRange.getMin() < -0.5f && raw < -0.05f) {
                if (isLeft) seenNegativeLTrigger = true;
                else seenNegativeRTrigger = true;
            }
            boolean seenNeg = isLeft ? seenNegativeLTrigger : seenNegativeRTrigger;
            primaryVal = normalizeTriggerAxis(raw, primaryRange.getMin(), primaryRange.getMax(),
                    primaryRange.getFlat(), seenNeg);
        }

        InputDevice.MotionRange secondaryRange = findMotionRange(device, secondaryAxis, source);
        if (secondaryRange != null) {
            hasRange = true;
            float raw = event.getAxisValue(secondaryAxis);
            if (secondaryRange.getMin() < -0.5f && raw < -0.05f) {
                if (isLeft) seenNegativeBrake = true;
                else seenNegativeGas = true;
            }
            boolean seenNeg = isLeft ? seenNegativeBrake : seenNegativeGas;
            secondaryVal = normalizeTriggerAxis(raw, secondaryRange.getMin(), secondaryRange.getMax(),
                    secondaryRange.getFlat(), seenNeg);
        }

        InputDevice.MotionRange fallbackRange = findFallbackTriggerRange(device, source,
                primaryAxis, secondaryAxis, fallbackAxis);
        if (fallbackRange != null) {
            hasRange = true;
            fallbackVal = normalizeTriggerAxis(event.getAxisValue(fallbackAxis),
                    fallbackRange.getMin(), fallbackRange.getMax(), fallbackRange.getFlat(), false);
        }

        if (!hasRange) {
            primaryVal = normalizeTriggerAxis(event.getAxisValue(primaryAxis), 0.0f, 1.0f, 0.0f, false);
            secondaryVal = normalizeTriggerAxis(event.getAxisValue(secondaryAxis), 0.0f, 1.0f, 0.0f, false);
        }

        float combined = Math.max(Math.max(primaryVal, secondaryVal), fallbackVal);
        if (combined > 0.0f) {
            if (isLeft) analogTriggerLSeen = true;
            else analogTriggerRSeen = true;
        }
        return combined;
    }

    private void processTriggerButton(MotionEvent event) {
        InputDevice device = event.getDevice();
        int source = event.getSource();

        // Keep L2 (AXIS_LTRIGGER/BRAKE/Z) and R2 (AXIS_RTRIGGER/GAS/RZ) independent so holding
        // both triggers simultaneously never cancels out via a shared axis.
        float l = readIndependentTrigger(event, device, source,
                MotionEvent.AXIS_LTRIGGER, MotionEvent.AXIS_BRAKE, MotionEvent.AXIS_Z, true);
        float r = readIndependentTrigger(event, device, source,
                MotionEvent.AXIS_RTRIGGER, MotionEvent.AXIS_GAS, MotionEvent.AXIS_RZ, false);

        boolean digitalL = triggerLPressedViaButton && !analogTriggerLSeen;
        boolean digitalR = triggerRPressedViaButton && !analogTriggerRSeen;
        if (digitalL && l == 0.0f) {
            l = 1.0f;
        }
        if (digitalR && r == 0.0f) {
            r = 1.0f;
        }

        state.triggerL = l;
        state.triggerR = r;
        state.setPressed(IDX_BUTTON_L2, l >= TRIGGER_BUTTON_THRESHOLD || digitalL);
        state.setPressed(IDX_BUTTON_R2, r >= TRIGGER_BUTTON_THRESHOLD || digitalR);
    }

    public boolean isXboxController() {
        InputDevice device = InputDevice.getDevice(getDeviceId());
        if (device == null) return false;
        if (device.getVendorId() == VENDOR_MICROSOFT && isGameController(device)) return true;
        String devName = device.getName();
        if (devName == null) return false;
        String lower = devName.toLowerCase(Locale.ROOT);
        return lower.contains("xbox") || lower.contains("x-box");
    }

    private void processXboxTriggerButton(MotionEvent event) {
        // Retrieve axis values for triggers
        float l = event.getAxisValue(MotionEvent.AXIS_LTRIGGER) == 0f
                ? event.getAxisValue(MotionEvent.AXIS_BRAKE)
                : event.getAxisValue(MotionEvent.AXIS_LTRIGGER);
        float r = event.getAxisValue(MotionEvent.AXIS_RTRIGGER) == 0f
                ? event.getAxisValue(MotionEvent.AXIS_GAS)
                : event.getAxisValue(MotionEvent.AXIS_RTRIGGER);

        // Simulate full press by setting trigger values to 1.0f when pulled
        if (l > 0.0f) {
            state.triggerL = 1.0f; // Simulate full press
            state.setPressed(IDX_BUTTON_L2, true);
        } else {
            state.triggerL = 0.0f; // Simulate release
            state.setPressed(IDX_BUTTON_L2, false);
        }

        if (r > 0.0f) {
            state.triggerR = 1.0f; // Simulate full press
            state.setPressed(IDX_BUTTON_R2, true);
        } else {
            state.triggerR = 0.0f; // Simulate release
            state.setPressed(IDX_BUTTON_R2, false);
        }
    }



//    private void processTriggerButton(MotionEvent event) {
//        // Get the raw analog values of L2 and R2 triggers
//        float l = event.getAxisValue(MotionEvent.AXIS_LTRIGGER) == 0f ? event.getAxisValue(MotionEvent.AXIS_BRAKE) : event.getAxisValue(MotionEvent.AXIS_LTRIGGER);
//        float r = event.getAxisValue(MotionEvent.AXIS_RTRIGGER) == 0f ? event.getAxisValue(MotionEvent.AXIS_GAS) : event.getAxisValue(MotionEvent.AXIS_RTRIGGER);
//
//        // Get the mapped buttons for L2 and R2
//        byte leftTriggerMapped = getMappedButton(IDX_BUTTON_L2);
//        byte rightTriggerMapped = getMappedButton(IDX_BUTTON_R2);
//
//
//
//        // --- Handle button remapping ONLY ---
//        // (Do NOT store original trigger values yet)
//
//        if (leftTriggerMapped == IDX_BUTTON_R2 && rightTriggerMapped == IDX_BUTTON_L2) {
//            // L2 and R2 are swapped
//            state.triggerL = r;
//            state.triggerR = l;
//            state.setPressed(IDX_BUTTON_L2, r == 1.0f);
//            state.setPressed(IDX_BUTTON_R2, l == 1.0f);
////            Log.d("ExternalController", "trigger was swapped");
//        } else {
//        if (leftTriggerMapped != IDX_BUTTON_L2 && leftTriggerMapped != IDX_BUTTON_R2) {
//            // L2 is remapped to a button OTHER than R2
//            state.setPressed(leftTriggerMapped, l > 0.5f);
//            state.triggerL = 0; // Ensure analog value is reset
////            Log.d("ExternalController", "trigger was reset");
//        }
//        if (rightTriggerMapped != IDX_BUTTON_R2 && rightTriggerMapped != IDX_BUTTON_L2) {
//            // R2 is remapped to a button OTHER than L2
//            state.setPressed(rightTriggerMapped, r > 0.5f);
//            state.triggerR = 0; // Ensure analog value is reset
//        }
//
//        // --- Handle trigger cross-mapping ---
//
//        // Reset trigger values to 0 before cross-mapping < Maybe remove this
////        state.triggerL = 0;
////        state.triggerR = 0;
//
//        if (leftTriggerMapped == IDX_BUTTON_R2 && rightTriggerMapped == IDX_BUTTON_L2) {
//            // L2 and R2 are swapped
//            state.triggerL = r;
//            state.triggerR = l;
//        } else if (leftTriggerMapped == IDX_BUTTON_R2 && rightTriggerMapped == IDX_BUTTON_R2) {
//            // BOTH L2 and R2 are mapped to R2
//            state.triggerR = Math.max(l, r);
//        } else if (leftTriggerMapped == IDX_BUTTON_L2 && rightTriggerMapped == IDX_BUTTON_L2) {
//            // BOTH L2 and R2 are mapped to L2
//            state.triggerL = Math.max(l, r);
//        } else {
//            // Not mapping to the same trigger, handle individually
//            if (rightTriggerMapped == IDX_BUTTON_L2) {
//                // R2 is mapped to L2
//                state.triggerL = r;
//            } else if (leftTriggerMapped == IDX_BUTTON_R2) {
//                // L2 is mapped to R2
//                state.triggerR = l;
//            }
//
//            // Set original values if not cross-mapped
//            if (leftTriggerMapped != IDX_BUTTON_R2) {
//                state.triggerL = l;
//            }
//            if (rightTriggerMapped != IDX_BUTTON_L2) {
//                state.triggerR = r;
//            }
//        }
//
//        if (leftTriggerMapped != IDX_BUTTON_L2 && leftTriggerMapped != IDX_BUTTON_R2) {
//            state.triggerL = 0; // Reset L2 analog value if it's mapped to anything else
////            Log.d("ExternalController", "trigger was reset");
//        }
//        if (rightTriggerMapped != IDX_BUTTON_R2 && rightTriggerMapped != IDX_BUTTON_L2) {
//            state.triggerR = 0; // Reset R2 analog value if it's mapped to anything else
//        }
//
//        }
//        // Log for debugging
////        Log.d("ExternalController", "processTriggerButton: L trigger = " + state.triggerL + ", R trigger = " + state.triggerR +
////                ", Mapped L trigger = " + leftTriggerMapped + ", Mapped R trigger = " + rightTriggerMapped);
//    }







//    public boolean updateStateFromMotionEvent(MotionEvent event) {
//        if (isJoystickDevice(event)) {
//            // Check if the event contains trigger axis data
//            boolean hasTriggerData = event.getAxisValue(MotionEvent.AXIS_LTRIGGER) != 0f ||
//                    event.getAxisValue(MotionEvent.AXIS_RTRIGGER) != 0f ||
//                    event.getAxisValue(MotionEvent.AXIS_BRAKE) != 0f ||
//                    event.getAxisValue(MotionEvent.AXIS_GAS) != 0f;
//
//            if (hasTriggerData) {
////                SharedPreferences preferences = PreferenceManager.getDefaultSharedPreferences(context);
////                triggerType = (byte) preferences.getInt("trigger_type", TRIGGER_IS_BUTTON);
//
//                if (triggerType == TRIGGER_IS_AXIS) {
////                    Log.d("ExternalController", "triggerType is " + triggerType);
//                    processTriggerButton(event);
//                }
//            }
//
//            int historySize = event.getHistorySize();
//            for (int i = 0; i < historySize; i++) {
//                processJoystickInput(event, i);
//            }
//            processJoystickInput(event, -1);
//            return true;
//        }
//        return false;
//    }

    public boolean updateStateFromMotionEvent(MotionEvent event) {
        if (isJoystickDevice(event)) {
            processTriggerButton(event);
            int historySize = event.getHistorySize();
            for (int i = 0; i < historySize; i++) processJoystickInput(event, i);
            processJoystickInput(event, -1);
            return true;
        }
        return false;
    }


    public boolean updateStateFromKeyEvent(KeyEvent event) {
        boolean pressed = event.getAction() == KeyEvent.ACTION_DOWN;
        int keyCode = event.getKeyCode();
        int buttonIdx = getButtonIdxByKeyCode(keyCode);
        if (buttonIdx != -1) {
            if (buttonIdx == IDX_BUTTON_L2) {
                InputDevice device = event.getDevice();
                boolean hasAnalog = hasTriggerMotionRange(device, InputDevice.SOURCE_JOYSTICK,
                        MotionEvent.AXIS_LTRIGGER, MotionEvent.AXIS_BRAKE, MotionEvent.AXIS_Z);
                triggerLPressedViaButton = pressed;
                if (!hasAnalog || !analogTriggerLSeen) {
                    state.triggerL = pressed ? 1.0f : 0.0f;
                    state.setPressed(IDX_BUTTON_L2, pressed);
                } else if (!pressed && state.triggerL == 0.0f) {
                    state.setPressed(IDX_BUTTON_L2, false);
                }
                return true;
            } else if (buttonIdx == IDX_BUTTON_R2) {
                InputDevice device = event.getDevice();
                boolean hasAnalog = hasTriggerMotionRange(device, InputDevice.SOURCE_JOYSTICK,
                        MotionEvent.AXIS_RTRIGGER, MotionEvent.AXIS_GAS, MotionEvent.AXIS_RZ);
                triggerRPressedViaButton = pressed;
                if (!hasAnalog || !analogTriggerRSeen) {
                    state.triggerR = pressed ? 1.0f : 0.0f;
                    state.setPressed(IDX_BUTTON_R2, pressed);
                } else if (!pressed && state.triggerR == 0.0f) {
                    state.setPressed(IDX_BUTTON_R2, false);
                }
                return true;
            } else
                state.setPressed(buttonIdx, pressed);
            return true;
        }

        switch (keyCode) {
            case KeyEvent.KEYCODE_DPAD_UP:
                state.dpad[0] = pressed;
                return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                state.dpad[1] = pressed;
                return true;
            case KeyEvent.KEYCODE_DPAD_DOWN:
                state.dpad[2] = pressed;
                return true;
            case KeyEvent.KEYCODE_DPAD_LEFT:
                state.dpad[3] = pressed;
                return true;
        }
        return false;
    }

//    public boolean updateStateFromKeyEvent(KeyEvent event) {
//        boolean pressed = event.getAction() == KeyEvent.ACTION_DOWN;
//        int keyCode = event.getKeyCode();
//        int buttonIdx = getButtonIdxByKeyCode(keyCode);
//
//        if (buttonIdx != -1) {
//            byte mappedButtonIdx = getMappedButton((byte) buttonIdx);
//
//            if (mappedButtonIdx == IDX_BUTTON_L2) {
//                state.triggerL = pressed ? 1.0f : 0f;
//                state.setPressed(mappedButtonIdx, pressed);
//                triggerLPressedViaButton = pressed;
//            } else if (mappedButtonIdx == IDX_BUTTON_R2) {
//                state.triggerR = pressed ? 1.0f : 0f;
//                state.setPressed(mappedButtonIdx, pressed);
//                triggerRPressedViaButton = pressed;
//            } else {
//                state.setPressed(mappedButtonIdx, pressed);
//            }
//            return true;
//        }
//
//        // Handle D-pad directions with mappings
//        switch (keyCode) {
//            case KeyEvent.KEYCODE_DPAD_UP:
//                state.dpad[0] = pressed && Math.abs(state.thumbLY) < ControlElement.STICK_DEAD_ZONE;
//                return true;
//            case KeyEvent.KEYCODE_DPAD_RIGHT:
//                state.dpad[1] = pressed && Math.abs(state.thumbLX) < ControlElement.STICK_DEAD_ZONE;
//                return true;
//            case KeyEvent.KEYCODE_DPAD_DOWN:
//                state.dpad[2] = pressed && Math.abs(state.thumbLY) < ControlElement.STICK_DEAD_ZONE;
//                return true;
//            case KeyEvent.KEYCODE_DPAD_LEFT:
//                state.dpad[3] = pressed && Math.abs(state.thumbLX) < ControlElement.STICK_DEAD_ZONE;
//                return true;
//        }
//        return false;
//    }




    public static String getDeviceDescriptor(InputDevice device) {
        if (device == null) return "";
        String descriptor = device.getDescriptor();
        if (descriptor != null && !descriptor.isEmpty()) return descriptor;
        String devName = device.getName() != null ? device.getName() : "unknown";
        return "dev:" + device.getVendorId() + ":" + device.getProductId() + ":" + devName;
    }

    private static volatile SharedPreferences blockedPreferences;
    private static volatile java.util.Set<String> blockedDescriptors = java.util.Collections.emptySet();

    public static void initializeBlockedDevices(Context context) {
        if (context == null) return;
        blockedPreferences = context.getApplicationContext().getSharedPreferences("blocked_input_devices", Context.MODE_PRIVATE);
        blockedDescriptors = new HashSet<>(blockedPreferences.getStringSet("descriptors", java.util.Collections.emptySet()));
    }

    public static boolean isBlocked(String descriptor) {
        return descriptor != null && blockedDescriptors.contains(descriptor);
    }

    public static synchronized void setBlocked(String descriptor, boolean blocked) {
        if (descriptor == null || descriptor.isEmpty()) return;
        java.util.Set<String> next = new HashSet<>(blockedDescriptors);
        if (blocked) next.add(descriptor); else next.remove(descriptor);
        blockedDescriptors = next;
        if (blockedPreferences != null) blockedPreferences.edit().putStringSet("descriptors", next).apply();
    }

    public static ArrayList<ExternalController> getControllers() {
        return getControllers(false);
    }

    public static ArrayList<ExternalController> getControllers(boolean includeBlocked) {
        int[] deviceIds = InputDevice.getDeviceIds();
        ArrayList<ExternalController> controllers = new ArrayList<>();
        HashSet<String> seenDescriptors = new HashSet<>();
        for (int i = deviceIds.length - 1; i >= 0; i--) {
            InputDevice device = InputDevice.getDevice(deviceIds[i]);
            if (isControllerCandidate(device)) {
                String descriptor = getDeviceDescriptor(device);
                if (!includeBlocked && isBlocked(descriptor)) continue;
                if (!seenDescriptors.add(descriptor)) continue;
                ExternalController controller = new ExternalController();
                controller.setId(descriptor);
                controller.setName(device.getName());
                controller.deviceId = deviceIds[i];
                controllers.add(controller);
            }
        }
        return controllers;
    }

    public static ExternalController getController(String id) {
        if (id == null) return null;
        for (ExternalController controller : getControllers()) {
            if (id.equals(controller.getId())) return controller;
        }
        return null;
    }

    public static ExternalController getController(int deviceId) {
        InputDevice device = InputDevice.getDevice(deviceId);
        if (!isGameController(device)) return null;

        ExternalController controller = new ExternalController();
        controller.setId(getDeviceDescriptor(device));
        controller.setName(device.getName());
        controller.deviceId = deviceId;
        return controller;
    }

    private static boolean isXboxProductId(int productId) {
        switch (productId) {
            case 0x028E: // Xbox 360 Wired
            case 0x028F: // Xbox 360 Wireless
            case 0x02A1: // Xbox 360 Wireless Receiver
            case 0x0719: // Xbox 360 Wireless Receiver
            case 0x02D1: // Xbox One
            case 0x02DD: // Xbox One (2015 FW)
            case 0x02E3: // Xbox One Elite
            case 0x02EA: // Xbox One S USB
            case 0x02FD: // Xbox One S BT
            case 0x02E0: // Xbox One S BT (old FW)
            case 0x0B00: // Xbox Elite Series 2 USB
            case 0x0B05: // Xbox Elite Series 2 BT
            case 0x0B12: // Xbox Series X|S USB
            case 0x0B13: // Xbox Series X|S BT
            case 0x0B20: // Xbox One/Series BT LE
            case 0x0B22: // Xbox Elite Series 2 BT LE
                return true;
            default:
                return false;
        }
    }

    private static boolean isLikelyKeyboardName(String lowerName) {
        if (lowerName == null || lowerName.isEmpty()) return false;
        if (lowerName.contains("gamepad") || lowerName.contains("joystick")
                || lowerName.contains("controller") || lowerName.contains("joy-con")
                || lowerName.contains("joycon")) {
            return false;
        }
        return lowerName.contains("keyboard") || lowerName.contains("kbd") || lowerName.contains("keypad");
    }

    private static boolean isKnownPhysicalGamepad(InputDevice device, String lowerName, int sources) {
        if (device.getKeyboardType() == InputDevice.KEYBOARD_TYPE_ALPHABETIC) return false;
        int relevantSources = InputDevice.SOURCE_GAMEPAD
                | InputDevice.SOURCE_JOYSTICK
                | InputDevice.SOURCE_DPAD
                | InputDevice.SOURCE_KEYBOARD;
        if ((sources & relevantSources) == 0) return false;
        if (lowerName != null && (lowerName.contains("mouse") || isLikelyKeyboardName(lowerName))) {
            return false;
        }

        int vendorId = device.getVendorId();
        int productId = device.getProductId();

        // Nintendo Switch Joy-Con (L)/(R), Combined Joy-Cons, and Pro Controller (Ludashi #795)
        if (vendorId == VENDOR_NINTENDO
                || (lowerName != null && (lowerName.contains("joy-con")
                || lowerName.contains("joycon")
                || lowerName.contains("nintendo switch")
                || lowerName.contains("pro controller")))) {
            return true;
        }

        // Microsoft Xbox 360 / One / Elite / Series USB & Bluetooth (Ludashi #795)
        if (vendorId == VENDOR_MICROSOFT) {
            if (isXboxProductId(productId)) return true;
            if (lowerName != null && (lowerName.contains("xbox")
                    || lowerName.contains("x-box")
                    || lowerName.contains("xinput")
                    || lowerName.contains("controller")
                    || lowerName.contains("gamepad"))) {
                return true;
            }
        }

        // Sony DualShock / DualSense (may advertise touchpad/mouse alongside gamepad)
        if (vendorId == VENDOR_SONY && lowerName != null
                && (lowerName.contains("wireless controller")
                || lowerName.contains("dualshock")
                || lowerName.contains("dualsense")
                || lowerName.contains("playstation"))) {
            return true;
        }

        return false;
    }

    public static boolean isGameController(InputDevice device) {
        return isControllerCandidate(device) && !isBlocked(getDeviceDescriptor(device));
    }

    private static boolean isSystemNonGamepadName(String lowerName) {
        if (lowerName == null || lowerName.isEmpty()) return false;
        if ("uinput-xiaomi".equals(lowerName) || "ui-input-xiaomi".equals(lowerName)) return true;
        return lowerName.contains("uinput-fpc")
                || lowerName.contains("uinput-goodix")
                || lowerName.contains("uinput-silead")
                || lowerName.contains("uinput-nav")
                || lowerName.contains("fingerprint")
                || lowerName.contains("sec_e-pen")
                || lowerName.contains("wacom")
                || lowerName.contains("stylus")
                || lowerName.contains("touchscreen")
                || lowerName.contains("gpio-keys")
                || lowerName.contains("qpnp_pon")
                || lowerName.contains("pmic_pwrkey")
                || lowerName.contains("hbtp_vm")
                || lowerName.contains("headset")
                || lowerName.contains("earphone")
                || lowerName.contains("avrcp");
    }

    private static boolean isLikelyThirdPartyGamepadName(String lowerName) {
        if (lowerName == null || lowerName.isEmpty()) return false;
        return lowerName.contains("gamepad")
                || lowerName.contains("joystick")
                || lowerName.contains("controller")
                || lowerName.contains("gamesir")
                || lowerName.contains("flydigi")
                || lowerName.contains("beitong")
                || lowerName.contains("8bitdo")
                || lowerName.contains("bigbigwon")
                || lowerName.contains("gulikit")
                || lowerName.contains("mobapad")
                || lowerName.contains("kishi")
                || lowerName.contains("backbone")
                || lowerName.contains("ipega")
                || lowerName.contains("mocute")
                || lowerName.contains("shanwan");
    }

    private static boolean hasAnyGamepadKeys(InputDevice device) {
        for (boolean present : device.hasKeys(KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_BUTTON_B,
                KeyEvent.KEYCODE_BUTTON_X, KeyEvent.KEYCODE_BUTTON_Y,
                KeyEvent.KEYCODE_BUTTON_START, KeyEvent.KEYCODE_BUTTON_SELECT,
                KeyEvent.KEYCODE_BUTTON_L1, KeyEvent.KEYCODE_BUTTON_R1,
                KeyEvent.KEYCODE_BUTTON_L2, KeyEvent.KEYCODE_BUTTON_R2,
                KeyEvent.KEYCODE_BUTTON_THUMBL, KeyEvent.KEYCODE_BUTTON_THUMBR,
                KeyEvent.KEYCODE_BUTTON_1, KeyEvent.KEYCODE_BUTTON_2)) {
            if (present) return true;
        }
        return false;
    }

    private static boolean hasControllerMotionAxis(InputDevice device) {
        if (device == null) return false;
        return device.getMotionRange(MotionEvent.AXIS_X) != null
                || device.getMotionRange(MotionEvent.AXIS_Y) != null
                || device.getMotionRange(MotionEvent.AXIS_Z) != null
                || device.getMotionRange(MotionEvent.AXIS_RX) != null
                || device.getMotionRange(MotionEvent.AXIS_RY) != null
                || device.getMotionRange(MotionEvent.AXIS_RZ) != null
                || device.getMotionRange(MotionEvent.AXIS_HAT_X) != null
                || device.getMotionRange(MotionEvent.AXIS_HAT_Y) != null;
    }

    private static boolean isControllerCandidate(InputDevice device) {
        if (device == null) return false;
        String name = device.getName();
        String lowerName = name != null ? name.toLowerCase(Locale.ROOT) : "";
        // Reject OEM uinput devices, fingerprint/stylus/button/audio nodes that can advertise gamepad sources.
        if (isSystemNonGamepadName(lowerName)) return false;

        int sources = device.getSources();
        if (!device.isVirtual() && isKnownPhysicalGamepad(device, lowerName, sources)) {
            return true;
        }

        // Plain mice can advertise a joystick source; allow composite HID gamepads with mouse/touchpad
        // only when they advertise gamepad buttons or a known gamepad name.
        boolean hasGamepad = (sources & InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD;
        boolean hasRawJoystick = (sources & InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK;
        boolean hasMouse = (sources & InputDevice.SOURCE_MOUSE) != 0;
        boolean hasJoystick = hasRawJoystick && (!hasMouse || isLikelyThirdPartyGamepadName(lowerName) || hasAnyGamepadKeys(device));
        if (!hasGamepad && !hasJoystick) return false;

        // Some handhelds and vendor controllers expose built-in controls as virtual input devices.
        // Accept them only when they actually carry gamepad axes or face buttons (not a bare
        // virtual uinput node); known OEM virtual devices are rejected above or can be blocked.
        if (device.isVirtual()) {
            return !isLikelyKeyboardName(lowerName)
                    && (hasAnyGamepadKeys(device) || hasControllerMotionAxis(device));
        }

        if (device.getKeyboardType() != InputDevice.KEYBOARD_TYPE_ALPHABETIC) {
            if (!hasGamepad && isLikelyKeyboardName(lowerName)) return false;
            return true;
        }

        // Some alphabetic keyboards advertise a gamepad/joystick source without any controller controls.
        for (InputDevice.MotionRange range : device.getMotionRanges()) {
            if ((range.getSource() & InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK) return true;
        }
        return hasAnyGamepadKeys(device);
    }

    public static boolean isControllerKeyEvent(KeyEvent event) {
        if (event == null) return false;
        InputDevice sourceDevice = event.getDevice();
        if (sourceDevice != null && isBlocked(getDeviceDescriptor(sourceDevice))) return false;
        int key = event.getKeyCode();
        if (KeyEvent.isGamepadButton(key)) return true;
        boolean keyboard = event.isFromSource(InputDevice.SOURCE_KEYBOARD);
        if (!keyboard && (event.isFromSource(InputDevice.SOURCE_GAMEPAD)
                || event.isFromSource(InputDevice.SOURCE_JOYSTICK))) return true;

        // Resolve ambiguous navigation keys using the device's capabilities.
        if (key != KeyEvent.KEYCODE_BACK && key != KeyEvent.KEYCODE_HOME
                && (key < KeyEvent.KEYCODE_DPAD_UP || key > KeyEvent.KEYCODE_DPAD_CENTER)) return false;
        return isGameController(sourceDevice) && (sourceDevice.getKeyboardType() != InputDevice.KEYBOARD_TYPE_ALPHABETIC
                || (!keyboard && event.isFromSource(InputDevice.SOURCE_DPAD)));
    }


    public float getCenteredAxis(MotionEvent event, int axis, int historyPos) {
        if (axis == MotionEvent.AXIS_HAT_X || axis == MotionEvent.AXIS_HAT_Y) {
            float value = event.getAxisValue(axis);
            return Math.abs(value) >= 0.5f ? Math.signum(value) : 0.0f;
        }

        InputDevice device = event.getDevice();
        InputDevice.MotionRange range = findMotionRange(device, axis, event.getSource());
        float flat = range != null ? range.getFlat() : 0.0f;
        float value = historyPos < 0 ? event.getAxisValue(axis) : event.getHistoricalAxisValue(axis, historyPos);

        if (Math.abs(value) <= flat) return 0.0f;

        if (axis == MotionEvent.AXIS_X || axis == MotionEvent.AXIS_Y
                || axis == MotionEvent.AXIS_Z || axis == MotionEvent.AXIS_RZ
                || axis == MotionEvent.AXIS_RX || axis == MotionEvent.AXIS_RY) {
             return Math.abs(value) >= ControlElement.STICK_DEAD_ZONE ? value : 0.0f;
        }

        return 0.0f;
    }




    public static boolean isJoystickDevice(MotionEvent event) {
        int source = event.getSource();
        boolean joystickOrGamepad = (source & InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK
                || (source & InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD;
        return joystickOrGamepad && event.getActionMasked() == MotionEvent.ACTION_MOVE;
    }

    public static int getButtonIdxByKeyCode(int keyCode) {
        switch (keyCode) {
            case KeyEvent.KEYCODE_BUTTON_A:
            case KeyEvent.KEYCODE_BUTTON_1:
                return IDX_BUTTON_A;
            case KeyEvent.KEYCODE_BUTTON_B:
            case KeyEvent.KEYCODE_BUTTON_2:
                return IDX_BUTTON_B;
            case KeyEvent.KEYCODE_BUTTON_X:
            case KeyEvent.KEYCODE_BUTTON_3:
                return IDX_BUTTON_X;
            case KeyEvent.KEYCODE_BUTTON_Y:
            case KeyEvent.KEYCODE_BUTTON_4:
                return IDX_BUTTON_Y;
            case KeyEvent.KEYCODE_BUTTON_L1:
            case KeyEvent.KEYCODE_BUTTON_5:
                return IDX_BUTTON_L1;
            case KeyEvent.KEYCODE_BUTTON_R1:
            case KeyEvent.KEYCODE_BUTTON_6:
                return IDX_BUTTON_R1;
            case KeyEvent.KEYCODE_BUTTON_SELECT:
            case KeyEvent.KEYCODE_BUTTON_9:
            case KeyEvent.KEYCODE_BACK:
                return IDX_BUTTON_SELECT;
            case KeyEvent.KEYCODE_BUTTON_START:
            case KeyEvent.KEYCODE_BUTTON_10:
            case KeyEvent.KEYCODE_MENU:
                return IDX_BUTTON_START;
            case KeyEvent.KEYCODE_BUTTON_THUMBL:
            case KeyEvent.KEYCODE_BUTTON_11:
                return IDX_BUTTON_L3;
            case KeyEvent.KEYCODE_BUTTON_THUMBR:
            case KeyEvent.KEYCODE_BUTTON_12:
                return IDX_BUTTON_R3;
            case KeyEvent.KEYCODE_BUTTON_L2:
            case KeyEvent.KEYCODE_BUTTON_7:
                return IDX_BUTTON_L2;
            case KeyEvent.KEYCODE_BUTTON_R2:
            case KeyEvent.KEYCODE_BUTTON_8:
                return IDX_BUTTON_R2;
            default:
                return -1;
        }
    }

    public static int getButtonIdxByName(String name) {
        switch (name) {
            case "A":
                return IDX_BUTTON_A;
            case "B":
                return IDX_BUTTON_B;
            case "X":
                return IDX_BUTTON_X;
            case "Y":
                return IDX_BUTTON_Y;
            case "L1":
                return IDX_BUTTON_L1;
            case "R1":
                return IDX_BUTTON_R1;
            case "SELECT":
                return IDX_BUTTON_SELECT;
            case "START":
                return IDX_BUTTON_START;
            case "L3":
                return IDX_BUTTON_L3;
            case "R3":
                return IDX_BUTTON_R3;
            case "L2":
                return IDX_BUTTON_L2;
            case "R2":
                return IDX_BUTTON_R2;
            default:
                return -1;
        }
    }

}
