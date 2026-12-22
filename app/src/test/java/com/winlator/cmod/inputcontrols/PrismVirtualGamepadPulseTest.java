package com.winlator.cmod.inputcontrols;

import android.content.Context;
import android.os.Looper;

import com.winlator.cmod.widget.InputControlsView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

import java.util.concurrent.TimeUnit;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class PrismVirtualGamepadPulseTest {

    private static InputControlsView createView(ControlsProfile[] profileOut) {
        Context context = RuntimeEnvironment.getApplication();
        InputControlsView view = new InputControlsView(context);
        view.layout(0, 0, 2400, 1080);
        ControlsProfile profile = new ControlsProfile(context, 950);
        view.setProfile(profile);
        if (profileOut != null) profileOut[0] = profile;
        return view;
    }

    @Test
    public void quickVirtualGamepadButtonTapKeepsMinimumPressPulse() {
        ControlsProfile[] holder = new ControlsProfile[1];
        InputControlsView view = createView(holder);
        GamepadState state = holder[0].getGamepadState();

        view.handleInputEvent(Binding.GAMEPAD_BUTTON_A, true);
        assertTrue(state.isPressed(ExternalController.IDX_BUTTON_A));

        view.handleInputEvent(Binding.GAMEPAD_BUTTON_A, false);
        assertTrue("Quick virtual gamepad tap must remain pressed for the minimum pulse",
                state.isPressed(ExternalController.IDX_BUTTON_A));

        Shadows.shadowOf(Looper.getMainLooper()).idleFor(40L, TimeUnit.MILLISECONDS);
        assertTrue("Button must still be held before the minimum pulse elapses",
                state.isPressed(ExternalController.IDX_BUTTON_A));

        Shadows.shadowOf(Looper.getMainLooper()).idleFor(30L, TimeUnit.MILLISECONDS);
        assertFalse("Deferred release must run after the minimum pulse",
                state.isPressed(ExternalController.IDX_BUTTON_A));
    }

    @Test
    public void longVirtualGamepadButtonHoldReleasesImmediately() {
        ControlsProfile[] holder = new ControlsProfile[1];
        InputControlsView view = createView(holder);
        GamepadState state = holder[0].getGamepadState();

        view.handleInputEvent(Binding.GAMEPAD_BUTTON_B, true);
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(80L, TimeUnit.MILLISECONDS);
        assertTrue(state.isPressed(ExternalController.IDX_BUTTON_B));

        view.handleInputEvent(Binding.GAMEPAD_BUTTON_B, false);
        assertFalse("A hold longer than the minimum pulse must release immediately",
                state.isPressed(ExternalController.IDX_BUTTON_B));
    }

    @Test
    public void rePressDuringPendingPulseCancelsReleaseAndRestartsPulse() {
        ControlsProfile[] holder = new ControlsProfile[1];
        InputControlsView view = createView(holder);
        GamepadState state = holder[0].getGamepadState();

        view.handleInputEvent(Binding.GAMEPAD_BUTTON_X, true);
        view.handleInputEvent(Binding.GAMEPAD_BUTTON_X, false);
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(30L, TimeUnit.MILLISECONDS);
        assertTrue(state.isPressed(ExternalController.IDX_BUTTON_X));

        view.handleInputEvent(Binding.GAMEPAD_BUTTON_X, true);
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(50L, TimeUnit.MILLISECONDS);
        assertTrue("Re-press must cancel the pending release and start a fresh pulse",
                state.isPressed(ExternalController.IDX_BUTTON_X));

        view.handleInputEvent(Binding.GAMEPAD_BUTTON_X, false);
        assertTrue(state.isPressed(ExternalController.IDX_BUTTON_X));
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(70L, TimeUnit.MILLISECONDS);
        assertFalse(state.isPressed(ExternalController.IDX_BUTTON_X));
    }

    @Test
    public void quickDpadTapKeepsMinimumPressPulse() {
        ControlsProfile[] holder = new ControlsProfile[1];
        InputControlsView view = createView(holder);
        GamepadState state = holder[0].getGamepadState();

        view.handleDPadInput(true, false, false, false);
        assertTrue(state.dpad[0]);
        view.handleDPadInput(false, false, false, false);
        assertTrue("Quick D-pad tap must remain pressed for the minimum pulse", state.dpad[0]);

        Shadows.shadowOf(Looper.getMainLooper()).idleFor(70L, TimeUnit.MILLISECONDS);
        assertFalse(state.dpad[0]);
    }

    @Test
    public void profileChangeFlushesPendingPulseReleaseImmediately() {
        ControlsProfile[] holder = new ControlsProfile[1];
        InputControlsView view = createView(holder);
        GamepadState state = holder[0].getGamepadState();

        view.handleInputEvent(Binding.GAMEPAD_BUTTON_Y, true);
        view.handleInputEvent(Binding.GAMEPAD_BUTTON_Y, false);
        assertTrue(state.isPressed(ExternalController.IDX_BUTTON_Y));

        view.setProfile(null);
        assertFalse("Switching profile must not leave a deferred gamepad release dangling",
                state.isPressed(ExternalController.IDX_BUTTON_Y));
    }
}
