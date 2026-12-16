package com.winlator.cmod.session;

import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.PointerIcon;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.Switch;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.drawerlayout.widget.DrawerLayout;
import androidx.preference.PreferenceManager;

import com.winlator.cmod.R;
import com.winlator.cmod.XServerDisplayActivity;
import com.winlator.cmod.container.Container;
import com.winlator.cmod.container.Shortcut;
import com.winlator.cmod.core.AppUtils;
import com.winlator.cmod.display.AndroidDisplayInputSink;
import com.winlator.cmod.display.PointerButton;
import com.winlator.cmod.inputcontrols.ExternalController;
import com.winlator.cmod.inputcontrols.PrismTouchConfig;
import com.winlator.cmod.math.XForm;
import com.winlator.cmod.ui.ThemedAlertHost;
import com.winlator.cmod.ui.UiStrings;
import com.winlator.cmod.ui.theme.WinlatorLegacyTheme;
import com.winlator.cmod.widget.InputControlsView;
import com.winlator.cmod.widget.PrismImeBridgeView;
import com.winlator.cmod.widget.PrismTouchAssistPill;
import com.winlator.cmod.widget.TouchpadView;
import com.winlator.cmod.widget.XServerRendererView;
import com.winlator.cmod.winhandler.MouseEventFlags;
import com.winlator.cmod.winhandler.WinHandler;

import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * Coordinates all session input surfaces and routing: TouchpadView, Direct-Touch mode
 * & gesture hint, Touch Assist Pill, PrismImeBridgeView soft keyboard, captured pointer
 * mouse events, physical gamepad vibration/key routing, and SessionInputControlsBinder.
 */
public final class SessionInputCoordinator {
    private final XServerDisplayActivity activity;
    private final SessionLifecycleAndCrashHandler lifecycle;
    private final DisplaySurfaceBinder displayBinder;
    private final SessionInputControlsBinder controlsBinder;

    private final float[] xform = XForm.getInstance();
    private Handler handler;
    private SharedPreferences preferences;

    private TouchpadView touchpadView;
    private PrismImeBridgeView imeBridgeView;
    private PrismTouchAssistPill touchAssistPill;
    private View directTouchHintPill;
    private Runnable dismissDirectTouchHintRunnable;

    private boolean softKeyboardVisible;
    private boolean cursorLock;
    private float globalCursorSpeed = 1.0f;
    private boolean isRelativeMouseMovement = false;
    private boolean isMouseDisabled = false;
    private boolean simulateTouchScreen = false;
    private boolean syncingMouseSwitches = false;
    private BooleanSupplier sidebarOpenSupplier = () -> false;
    private PointerIcon systemArrowPointerIcon;
    private PointerIcon hiddenPointerIcon;

    public SessionInputCoordinator(
            @NonNull XServerDisplayActivity activity,
            @NonNull SessionLifecycleAndCrashHandler lifecycle,
            @NonNull DisplaySurfaceBinder displayBinder) {
        this.activity = activity;
        this.lifecycle = lifecycle;
        this.displayBinder = displayBinder;
        this.controlsBinder = new SessionInputControlsBinder(activity);
    }

    public SessionInputControlsBinder getControlsBinder() {
        return controlsBinder;
    }

    @Nullable
    public TouchpadView getTouchpadView() {
        return touchpadView;
    }

    @Nullable
    public InputControlsView getInputControlsView() {
        return controlsBinder.getInputControlsView();
    }

    public boolean isRelativeMouseMovement() {
        return isRelativeMouseMovement;
    }

    public boolean isSimulateTouchScreen() {
        return simulateTouchScreen;
    }

    private SharedPreferences getPreferences() {
        if (preferences == null) {
            preferences = PreferenceManager.getDefaultSharedPreferences(activity);
        }
        return preferences;
    }

    public void setSidebarOpenSupplier(@NonNull BooleanSupplier supplier) {
        this.sidebarOpenSupplier = supplier;
    }

    public boolean isSidebarOpen() {
        return sidebarOpenSupplier != null && sidebarOpenSupplier.getAsBoolean();
    }

    private PointerIcon getSystemArrowPointerIcon() {
        if (systemArrowPointerIcon == null) {
            systemArrowPointerIcon = PointerIcon.getSystemIcon(activity, PointerIcon.TYPE_ARROW);
        }
        return systemArrowPointerIcon;
    }

    private PointerIcon getHiddenPointerIcon() {
        if (hiddenPointerIcon == null) {
            hiddenPointerIcon = PointerIcon.load(activity.getResources(), R.drawable.hidden_pointer_arrow);
        }
        return hiddenPointerIcon;
    }

    public void releasePointerForSidebar() {
        PointerIcon defaultIcon = getSystemArrowPointerIcon();
        if (touchpadView != null) {
            touchpadView.releasePointerCapture();
            if (touchpadView.hasFocus()) touchpadView.clearFocus();
            touchpadView.setPointerIcon(defaultIcon);
        }
        InputControlsView inputControlsView = controlsBinder.getInputControlsView();
        if (inputControlsView != null) {
            inputControlsView.setPointerIcon(defaultIcon);
        }
    }

    public void restorePointerAfterSidebar() {
        PointerIcon hiddenIcon = getHiddenPointerIcon();
        if (touchpadView != null) {
            touchpadView.setPointerIcon(hiddenIcon);
        }
        InputControlsView inputControlsView = controlsBinder.getInputControlsView();
        if (inputControlsView != null) {
            inputControlsView.setPointerIcon(hiddenIcon);
        }
        if (cursorLock && touchpadView != null && activity.hasWindowFocus()
                && !isImeOpen() && !isSidebarOpen()) {
            touchpadView.requestFocus();
            touchpadView.requestPointerCapture();
        }
    }

    public void initOnCreate(@NonNull Handler mainHandler, @NonNull SharedPreferences prefs) {
        this.handler = mainHandler;
        this.preferences = prefs;
        this.cursorLock = prefs.getBoolean("cursor_lock", true);
        controlsBinder.initManager(prefs);
    }

    public void applyInitialPointerSettings(@Nullable Container container, @Nullable Shortcut shortcut) {
        if (shortcut != null) {
            simulateTouchScreen = shortcut.getExtra("simTouchScreen",
                    container != null ? container.getExtra("simTouchScreen", "0") : "0").equals("1");
            displayBinder.setCursorHidden(shortcut.getExtra("hideCursor").equals("1"));
            isRelativeMouseMovement = !simulateTouchScreen && shortcut.getExtra("enableRelativeMouse").equals("1");
            isMouseDisabled = shortcut.getExtra("disableMouse").equals("1");
        } else if (container != null) {
            simulateTouchScreen = container.getExtra("simTouchScreen", "0").equals("1");
        }
        syncSidebarMouseSwitches();
    }

    public void attachInputViews(
            @NonNull FrameLayout rootView,
            @NonNull XServerRendererView renderer,
            @NonNull DrawerLayout drawerLayout,
            @NonNull Runnable openDrawerAction,
            @Nullable WinHandler winHandler) {
        SharedPreferences prefs = getPreferences();
        AndroidDisplayInputSink inputSink = displayBinder.getInputSink();

        boolean shareAndroidClipboard = prefs.getBoolean("share_android_clipboard", true);
        imeBridgeView = new PrismImeBridgeView(activity, inputSink, shareAndroidClipboard);
        imeBridgeView.setFocusReturnCallback(this::restoreDisplayFocusAfterIme);
        rootView.addView(imeBridgeView);

        globalCursorSpeed = prefs.getFloat("cursor_speed", 1.0f);
        touchpadView = new TouchpadView(
                activity, inputSink, controlsBinder.getTimeoutHandler(), controlsBinder.getHideControlsRunnable());
        touchpadView.setImeBridgeView(imeBridgeView);
        touchpadView.setSensitivity(globalCursorSpeed);
        touchpadView.setMouseEnabled(!isMouseDisabled);
        touchpadView.setFourFingersTapCallback(openDrawerAction);
        touchpadView.setOnCapturedPointerListener(cursorLock ? (view, event) -> {
            handleCapturedPointer(event, winHandler);
            return true;
        } : null);
        touchpadView.setFocusable(true);
        touchpadView.setFocusableInTouchMode(true);
        rootView.addView(touchpadView);
        touchpadView.requestFocus();

        controlsBinder.createAndAttachControlsView(rootView, prefs, touchpadView, inputSink);

        touchAssistPill = new PrismTouchAssistPill(
                activity, inputSink, this::toggleSoftKeyboard, this::onTouchAssistRightClickModeChanged);
        rootView.addView(touchAssistPill);
        updateTouchAssistPillVisibility();
        if (simulateTouchScreen && prefs.getBoolean("remove_loading_bar_when_booting_games", false)) {
            maybeShowDirectTouchGestureHint();
        }

        if (prefs.getBoolean("touchscreen_timeout_enabled", false)) {
            controlsBinder.startTouchscreenTimeout(prefs, touchpadView);
        }

        AppUtils.observeSoftKeyboardVisibility(drawerLayout, visible -> {
            softKeyboardVisible = Boolean.TRUE.equals(visible);
            renderer.setScreenOffsetYRelativeToCursor(softKeyboardVisible);
            if (imeBridgeView != null) {
                imeBridgeView.onImeVisibilityChanged(softKeyboardVisible);
            } else if (!softKeyboardVisible) {
                restoreDisplayFocusAfterIme();
            }
        });
    }

    public void finishInputSetupAfterStretch(@Nullable Shortcut shortcut, @Nullable WinHandler winHandler) {
        controlsBinder.applyInitialProfileFromShortcut(
                shortcut, getPreferences(), touchpadView, globalCursorSpeed, winHandler);
        if (touchpadView != null) {
            touchpadView.setSimTouchScreen(simulateTouchScreen);
        }
        displayBinder.applyCursorVisibility(simulateTouchScreen);
        updateTouchAssistPillVisibility();
    }

    public float getControlsCameraSensitivity() {
        return controlsBinder.getControlsCameraSensitivity(getPreferences());
    }

    public void setControlsCameraSensitivity(float value) {
        controlsBinder.setControlsCameraSensitivity(getPreferences(), value);
    }

    public void setupSidebarInputControls(
            @Nullable WinHandler winHandler,
            @NonNull Runnable closeDrawers,
            @NonNull Consumer<Intent> launchControlsEditor) {
        controlsBinder.setupSidebarInputControls(
                getPreferences(), touchpadView, globalCursorSpeed, winHandler, closeDrawers, launchControlsEditor);
    }

    public void simulateConfirmInputControlsDialog(@Nullable WinHandler winHandler) {
        controlsBinder.simulateConfirmInputControlsDialog(getPreferences(), touchpadView, globalCursorSpeed, winHandler);
    }

    public void onControlsEditorReturned() {
        controlsBinder.onControlsEditorReturned();
    }

    public void onPhysicalControllerConnectionChanged(boolean hasPhysicalController, @Nullable WinHandler winHandler) {
        controlsBinder.onPhysicalControllerConnectionChanged(hasPhysicalController, winHandler);
    }

    public void bindSidebarMouseSwitches() {
        Switch swRelativeMouse = activity.findViewById(R.id.SWRelativeMouse);
        if (swRelativeMouse != null) {
            swRelativeMouse.setChecked(isRelativeMouseMovement);
            swRelativeMouse.setOnCheckedChangeListener((btn, checked) -> {
                if (syncingMouseSwitches) return;
                isRelativeMouseMovement = checked;
                AndroidDisplayInputSink sink = displayBinder.getInputSink();
                if (sink != null) sink.setRelativeMouseMovement(isRelativeMouseMovement);
            });
        }

        Switch swHideCursor = activity.findViewById(R.id.SWHideCursor);
        if (swHideCursor != null) {
            swHideCursor.setChecked(displayBinder.isCursorHidden());
            swHideCursor.setOnCheckedChangeListener((btn, checked) -> {
                if (syncingMouseSwitches) return;
                displayBinder.setCursorHidden(checked);
                displayBinder.applyCursorVisibility(simulateTouchScreen);
                Shortcut shortcut = activity.getShortcut();
                if (shortcut != null) {
                    shortcut.putExtra("hideCursor", checked ? "1" : null);
                    shortcut.saveData();
                }
            });
        }

        Switch swDisableMouse = activity.findViewById(R.id.SWDisableMouse);
        if (swDisableMouse != null) {
            swDisableMouse.setChecked(isMouseDisabled);
            swDisableMouse.setOnCheckedChangeListener((btn, checked) -> {
                if (syncingMouseSwitches) return;
                isMouseDisabled = checked;
                if (touchpadView != null) touchpadView.setMouseEnabled(!isMouseDisabled);
            });
        }
    }

    public void syncSidebarMouseSwitches() {
        syncingMouseSwitches = true;
        try {
            Switch swRelativeMouse = activity.findViewById(R.id.SWRelativeMouse);
            if (swRelativeMouse != null) swRelativeMouse.setChecked(isRelativeMouseMovement);
            Switch swHideCursor = activity.findViewById(R.id.SWHideCursor);
            if (swHideCursor != null) swHideCursor.setChecked(displayBinder.isCursorHidden());
            Switch swDisableMouse = activity.findViewById(R.id.SWDisableMouse);
            if (swDisableMouse != null) swDisableMouse.setChecked(isMouseDisabled);
        } finally {
            syncingMouseSwitches = false;
        }
    }

    public void handleCapturedPointer(@NonNull MotionEvent event, @Nullable WinHandler winHandler) {
        AndroidDisplayInputSink inputSink = displayBinder.getInputSink();
        if (inputSink == null) return;
        switch (event.getAction()) {
            case MotionEvent.ACTION_BUTTON_PRESS: {
                int button = event.getActionButton();
                if (button == MotionEvent.BUTTON_PRIMARY) {
                    if (inputSink.isRelativeMouseMovement() && winHandler != null) {
                        winHandler.mouseEvent(MouseEventFlags.LEFTDOWN, 0, 0, 0);
                    } else {
                        inputSink.injectPointerButtonPress(PointerButton.BUTTON_LEFT);
                    }
                } else if (button == MotionEvent.BUTTON_SECONDARY) {
                    if (inputSink.isRelativeMouseMovement() && winHandler != null) {
                        winHandler.mouseEvent(MouseEventFlags.RIGHTDOWN, 0, 0, 0);
                    } else {
                        inputSink.injectPointerButtonPress(PointerButton.BUTTON_RIGHT);
                    }
                } else if (button == MotionEvent.BUTTON_TERTIARY) {
                    if (inputSink.isRelativeMouseMovement() && winHandler != null) {
                        winHandler.mouseEvent(MouseEventFlags.MIDDLEDOWN, 0, 0, 0);
                    } else {
                        inputSink.injectPointerButtonPress(PointerButton.BUTTON_MIDDLE);
                    }
                }
                break;
            }
            case MotionEvent.ACTION_BUTTON_RELEASE: {
                int button = event.getActionButton();
                if (button == MotionEvent.BUTTON_PRIMARY) {
                    if (inputSink.isRelativeMouseMovement() && winHandler != null) {
                        winHandler.mouseEvent(MouseEventFlags.LEFTUP, 0, 0, 0);
                    } else {
                        inputSink.injectPointerButtonRelease(PointerButton.BUTTON_LEFT);
                    }
                } else if (button == MotionEvent.BUTTON_SECONDARY) {
                    if (inputSink.isRelativeMouseMovement() && winHandler != null) {
                        winHandler.mouseEvent(MouseEventFlags.RIGHTUP, 0, 0, 0);
                    } else {
                        inputSink.injectPointerButtonRelease(PointerButton.BUTTON_RIGHT);
                    }
                } else if (button == MotionEvent.BUTTON_TERTIARY) {
                    if (inputSink.isRelativeMouseMovement() && winHandler != null) {
                        winHandler.mouseEvent(MouseEventFlags.MIDDLEUP, 0, 0, 0);
                    } else {
                        inputSink.injectPointerButtonRelease(PointerButton.BUTTON_MIDDLE);
                    }
                }
                break;
            }
            case MotionEvent.ACTION_MOVE:
            case MotionEvent.ACTION_HOVER_MOVE: {
                float[] p = XForm.transformPoint(xform, event.getX(), event.getY());
                int dx = (int) p[0];
                int dy = (int) p[1];
                if (inputSink.isRelativeMouseMovement() && winHandler != null) {
                    winHandler.mouseEvent(MouseEventFlags.MOVE, dx, dy, 0);
                } else {
                    inputSink.injectPointerMoveDelta(dx, dy);
                }
                break;
            }
            case MotionEvent.ACTION_SCROLL: {
                float scrollY = event.getAxisValue(MotionEvent.AXIS_VSCROLL);
                if (scrollY <= -1.0f) {
                    if (inputSink.isRelativeMouseMovement() && winHandler != null) {
                        winHandler.mouseEvent(MouseEventFlags.WHEEL, 0, 0, (int) scrollY * 270);
                    } else {
                        inputSink.injectPointerButtonPress(PointerButton.BUTTON_SCROLL_DOWN);
                        inputSink.injectPointerButtonRelease(PointerButton.BUTTON_SCROLL_DOWN);
                    }
                } else if (scrollY >= 1.0f) {
                    if (inputSink.isRelativeMouseMovement() && winHandler != null) {
                        winHandler.mouseEvent(MouseEventFlags.WHEEL, 0, 0, (int) scrollY * 270);
                    } else {
                        inputSink.injectPointerButtonPress(PointerButton.BUTTON_SCROLL_UP);
                        inputSink.injectPointerButtonRelease(PointerButton.BUTTON_SCROLL_UP);
                    }
                }
                break;
            }
        }
    }

    public boolean isImeOpen() {
        return softKeyboardVisible || (imeBridgeView != null && imeBridgeView.isImeActive());
    }

    public void openSoftKeyboard(boolean delayForDrawer) {
        if (imeBridgeView == null) {
            AppUtils.showKeyboard(activity);
            return;
        }
        if (touchpadView != null) {
            touchpadView.releasePointerCapture();
        }
        Runnable showAction = () -> {
            if (lifecycle.isStopping() || activity.isFinishing() || activity.isDestroyed()
                    || imeBridgeView == null) return;
            imeBridgeView.openIme();
        };
        if (delayForDrawer && handler != null) {
            handler.postDelayed(showAction, 140L);
        } else {
            showAction.run();
        }
    }

    public void closeSoftKeyboard() {
        softKeyboardVisible = false;
        if (imeBridgeView != null) {
            imeBridgeView.closeIme();
        } else {
            restoreDisplayFocusAfterIme();
        }
    }

    public void toggleSoftKeyboard() {
        if (isImeOpen()) closeSoftKeyboard();
        else openSoftKeyboard(false);
    }

    public void restoreDisplayFocusAfterIme() {
        if (!lifecycle.isActivityResumed() || lifecycle.isStopping()
                || activity.isFinishing() || activity.isDestroyed()) return;
        displayBinder.applyImmersiveDisplayBounds();
        if (touchpadView != null) {
            if (!isSidebarOpen()) {
                touchpadView.requestFocus();
                if (cursorLock && activity.hasWindowFocus()) {
                    touchpadView.requestPointerCapture();
                }
            }
            touchpadView.updateTransformNow();
        }
    }

    public void showVibrationDialog(@Nullable WinHandler winHandler) {
        if (winHandler == null) return;
        int maxControllers = winHandler.getMaxControllers();
        boolean[] checkedItems = new boolean[maxControllers];
        String[] items = new String[maxControllers];
        for (int i = 0; i < maxControllers; i++) {
            items[i] = activity.getString(R.string.vibration_slot, i + 1);
            checkedItems[i] = winHandler.isVibrationEnabledForSlot(i);
        }
        new AlertDialog.Builder(activity)
                .setTitle(R.string.vibration)
                .setMultiChoiceItems(items, checkedItems,
                        (dialog, which, isChecked) -> winHandler.setVibrationEnabledForSlot(which, isChecked))
                .setPositiveButton(R.string.ok, null)
                .show();
    }

    public void onWindowFocusChanged(boolean hasFocus) {
        if (hasFocus && !isImeOpen()) {
            displayBinder.applyImmersiveDisplayBounds();
        }
        if (touchpadView == null) return;
        if (isSidebarOpen()) {
            releasePointerForSidebar();
            return;
        }
        if (hasFocus && !isImeOpen() && cursorLock) {
            touchpadView.requestFocus();
            touchpadView.requestPointerCapture();
            touchpadView.postDelayed(() -> {
                if (cursorLock && touchpadView != null && activity.hasWindowFocus()
                        && !touchpadView.hasPointerCapture()
                        && !isImeOpen()
                        && !isSidebarOpen()) {
                    touchpadView.requestFocus();
                    touchpadView.requestPointerCapture();
                }
            }, 100);
        } else if (!hasFocus) {
            touchpadView.releasePointerCapture();
        }
    }

    public boolean handleBackPressed() {
        if (controlsBinder.finishLiveEditingIfActive()) return true;
        if (isImeOpen()) {
            closeSoftKeyboard();
            return true;
        }
        return false;
    }

    public boolean shouldSwallowTouchEvent(boolean drawerOpen, boolean debugDialogShowing) {
        return lifecycle.isPaused() && !drawerOpen && !ThemedAlertHost.isShowing() && !debugDialogShowing;
    }

    public boolean dispatchGenericMotionEvent(@NonNull MotionEvent event, @Nullable WinHandler winHandler) {
        if (isSidebarOpen()) {
            return false;
        }
        if (cursorLock && touchpadView != null && activity.hasWindowFocus()
                && !touchpadView.hasPointerCapture()
                && !isImeOpen()
                && event.isFromSource(InputDevice.SOURCE_MOUSE)) {
            touchpadView.requestFocus();
            touchpadView.requestPointerCapture();
        }

        boolean handledByInputControls = false;
        boolean handledByWinHandler = false;
        boolean handledByTouchpadView = false;

        InputControlsView inputControlsView = controlsBinder.getInputControlsView();
        if (inputControlsView != null && ExternalController.isJoystickDevice(event)) {
            handledByInputControls = inputControlsView.onGenericMotionEvent(event);
        }
        if (!handledByInputControls && winHandler != null) {
            handledByWinHandler = winHandler.onGenericMotionEvent(event);
        }
        if (!handledByInputControls && !handledByWinHandler && touchpadView != null) {
            handledByTouchpadView = touchpadView.onExternalMouseEvent(event);
        }
        return handledByInputControls || handledByWinHandler || handledByTouchpadView;
    }

    public static boolean isSidebarKey(@NonNull KeyEvent event) {
        int code = event.getKeyCode();
        if (code == KeyEvent.KEYCODE_BUTTON_MODE) return true;
        if (code == KeyEvent.KEYCODE_HOME) return ExternalController.isControllerKeyEvent(event);
        return code == KeyEvent.KEYCODE_BACK && (event.getFlags() & KeyEvent.FLAG_FALLBACK) == 0
                && ExternalController.isControllerKeyEvent(event);
    }

    public boolean dispatchKeyEventBeforeSuper(@NonNull KeyEvent event, @Nullable WinHandler winHandler) {
        if (isSidebarKey(event)) {
            if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
                activity.onBackPressed();
            }
            return true;
        }
        if (controlsBinder.onKeyEvent(event)) return true;
        if (winHandler != null && winHandler.onKeyEvent(event)) return true;
        if (imeBridgeView != null && imeBridgeView.onActivityKeyEvent(event)) return true;
        AndroidDisplayInputSink inputSink = displayBinder.getInputSink();
        return inputSink != null && inputSink.dispatchAndroidKeyEvent(event);
    }

    public void updateTouchAssistPillVisibility() {
        if (touchAssistPill == null) return;
        boolean show = simulateTouchScreen && PrismTouchConfig.isAssistPillEnabled(getPreferences());
        if (!show) touchAssistPill.releaseHeldKeys();
        touchAssistPill.setVisibility(show ? View.VISIBLE : View.GONE);
    }

    public int getSidebarPointerMode() {
        if (simulateTouchScreen) return PrismTouchConfig.MODE_DIRECT_TOUCH;
        if (isRelativeMouseMovement) return PrismTouchConfig.MODE_RELATIVE_MOUSE;
        return PrismTouchConfig.MODE_TOUCHPAD;
    }

    public void setSidebarPointerMode(int mode) {
        boolean directTouch = mode == PrismTouchConfig.MODE_DIRECT_TOUCH;
        boolean relativeMouse = mode == PrismTouchConfig.MODE_RELATIVE_MOUSE;
        simulateTouchScreen = directTouch;
        isRelativeMouseMovement = relativeMouse;

        AndroidDisplayInputSink inputSink = displayBinder.getInputSink();
        if (inputSink != null) inputSink.setRelativeMouseMovement(relativeMouse);
        if (touchpadView != null) {
            touchpadView.setSimTouchScreen(directTouch);
            touchpadView.refreshPrismTouchPreferences();
        }
        Switch swRelativeMouse = activity.findViewById(R.id.SWRelativeMouse);
        if (swRelativeMouse != null && swRelativeMouse.isChecked() != relativeMouse) {
            swRelativeMouse.setChecked(relativeMouse);
        }
        displayBinder.applyCursorVisibility(simulateTouchScreen);
        updateTouchAssistPillVisibility();
        if (directTouch) maybeShowDirectTouchGestureHint();
        else dismissDirectTouchHintImmediate();

        Shortcut shortcut = activity.getShortcut();
        Container container = activity.getContainer();
        if (shortcut != null) {
            shortcut.putExtra("simTouchScreen", directTouch ? "1" : "0");
            shortcut.putExtra("enableRelativeMouse", relativeMouse ? "1" : "0");
            shortcut.saveData();
        } else if (container != null) {
            container.putExtra("simTouchScreen", directTouch ? "1" : "0");
            container.saveData();
        }
    }

    public boolean isTouchAssistPillEnabled() {
        return PrismTouchConfig.isAssistPillEnabled(getPreferences());
    }

    public void setTouchAssistPillEnabled(boolean enabled) {
        PrismTouchConfig.setAssistPillEnabled(getPreferences(), enabled);
        updateTouchAssistPillVisibility();
    }

    public boolean isTouchLongPressRightClickEnabled() {
        return PrismTouchConfig.isLongPressRightClickEnabled(getPreferences());
    }

    public void setTouchLongPressRightClickEnabled(boolean enabled) {
        PrismTouchConfig.setLongPressRightClickEnabled(getPreferences(), enabled);
        if (touchpadView != null) touchpadView.refreshPrismTouchPreferences();
    }

    public boolean isTouchVisualRippleEnabled() {
        return PrismTouchConfig.isTouchRippleEnabled(getPreferences());
    }

    public void setTouchVisualRippleEnabled(boolean enabled) {
        PrismTouchConfig.setTouchRippleEnabled(getPreferences(), enabled);
        if (touchpadView != null) touchpadView.refreshPrismTouchPreferences();
    }

    public boolean isDirectRightClickMode() {
        return simulateTouchScreen && touchpadView != null && touchpadView.isDirectRightClickMode();
    }

    public void setDirectRightClickMode(boolean enabled) {
        boolean effective = simulateTouchScreen && enabled;
        if (touchpadView != null) {
            touchpadView.setDirectRightClickMode(effective);
        }
        if (touchAssistPill != null) {
            touchAssistPill.syncRightClickModeVisual(effective);
        }
    }

    private void onTouchAssistRightClickModeChanged(boolean enabled) {
        boolean effective = simulateTouchScreen && enabled;
        if (touchpadView != null) {
            touchpadView.setDirectRightClickMode(effective);
        }
    }

    public void maybeShowDirectTouchGestureHint() {
        if (!simulateTouchScreen || lifecycle.isStopping()
                || activity.isFinishing() || activity.isDestroyed()) return;
        SharedPreferences prefs = getPreferences();
        if (prefs.getBoolean("prism_direct_touch_hint_shown", false)) return;
        FrameLayout rootView = activity.findViewById(R.id.FLXServerDisplay);
        if (rootView == null) return;

        prefs.edit().putBoolean("prism_direct_touch_hint_shown", true).apply();
        dismissDirectTouchHintImmediate();

        float density = activity.getResources().getDisplayMetrics().density;
        boolean light = WinlatorLegacyTheme.isLight(activity);
        boolean proTitanium = WinlatorLegacyTheme.isProTitanium(activity);
        TextView pill = new TextView(activity);
        pill.setText(UiStrings.get(R.string.prism_direct_touch_onetime_hint));
        pill.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        pill.setTextColor(proTitanium
                ? (light ? Color.rgb(29, 29, 31) : Color.rgb(245, 245, 247))
                : (light ? Color.rgb(28, 27, 24) : Color.rgb(246, 243, 236)));
        pill.setGravity(Gravity.CENTER);
        pill.setPadding(Math.round(16 * density), Math.round(9 * density),
                Math.round(16 * density), Math.round(9 * density));
        pill.setElevation(8f * density);
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.RECTANGLE);
        bg.setCornerRadius(20f * density);
        bg.setColor(proTitanium
                ? (light ? Color.argb(236, 255, 255, 255) : Color.argb(222, 20, 20, 22))
                : (light ? Color.argb(236, 252, 251, 248) : Color.argb(226, 20, 19, 16)));
        bg.setStroke(Math.max(1, Math.round(1f * density)), proTitanium
                ? (light ? Color.argb(40, 29, 29, 31) : Color.argb(46, 255, 255, 255))
                : (light ? Color.argb(120, 140, 109, 70) : Color.argb(118, 212, 186, 139)));
        pill.setBackground(bg);

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        lp.bottomMargin = Math.round(22 * density);
        lp.leftMargin = Math.round(20 * density);
        lp.rightMargin = Math.round(20 * density);
        pill.setAlpha(0f);
        pill.setOnClickListener(v -> dismissDirectTouchHintAnimated());

        directTouchHintPill = pill;
        rootView.addView(pill, lp);
        pill.animate().alpha(1f).setDuration(240L).start();

        dismissDirectTouchHintRunnable = this::dismissDirectTouchHintAnimated;
        if (handler != null) {
            handler.postDelayed(dismissDirectTouchHintRunnable, 4000L);
        }
    }

    private void dismissDirectTouchHintAnimated() {
        if (handler != null && dismissDirectTouchHintRunnable != null) {
            handler.removeCallbacks(dismissDirectTouchHintRunnable);
            dismissDirectTouchHintRunnable = null;
        }
        final View pill = directTouchHintPill;
        if (pill == null) return;
        directTouchHintPill = null;
        pill.animate().alpha(0f).setDuration(220L).withEndAction(() -> {
            ViewGroup parent = (ViewGroup) pill.getParent();
            if (parent != null) parent.removeView(pill);
        }).start();
    }

    public void dismissDirectTouchHintImmediate() {
        if (handler != null && dismissDirectTouchHintRunnable != null) {
            handler.removeCallbacks(dismissDirectTouchHintRunnable);
            dismissDirectTouchHintRunnable = null;
        }
        View pill = directTouchHintPill;
        directTouchHintPill = null;
        if (pill != null) {
            pill.animate().cancel();
            ViewGroup parent = (ViewGroup) pill.getParent();
            if (parent != null) parent.removeView(pill);
        }
    }

    public void onPause() {
        if (handler != null && dismissDirectTouchHintRunnable != null) {
            handler.removeCallbacks(dismissDirectTouchHintRunnable);
            dismissDirectTouchHintRunnable = null;
        }
        dismissDirectTouchHintImmediate();
        if (isImeOpen()) closeSoftKeyboard();
        if (touchAssistPill != null) touchAssistPill.releaseHeldKeys();
    }

    public void releaseHeldKeys() {
        if (touchAssistPill != null) touchAssistPill.releaseHeldKeys();
    }

    public void releaseIme() {
        try {
            if (imeBridgeView != null) imeBridgeView.release();
        } catch (Throwable ignored) {}
    }

    public void onDestroy() {
        if (handler != null && dismissDirectTouchHintRunnable != null) {
            handler.removeCallbacks(dismissDirectTouchHintRunnable);
            dismissDirectTouchHintRunnable = null;
        }
        dismissDirectTouchHintImmediate();
        releaseIme();
        controlsBinder.onDestroy();
    }
}
