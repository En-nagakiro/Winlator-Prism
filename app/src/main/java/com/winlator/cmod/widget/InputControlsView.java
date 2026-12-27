package com.winlator.cmod.widget;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Insets;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Point;
import android.graphics.PointF;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.Rect;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.util.Log;
import android.util.SparseArray;
import android.view.DisplayCutout;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.PointerIcon;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.FrameLayout;

import androidx.preference.PreferenceManager;

import com.winlator.cmod.R;
import com.winlator.cmod.inputcontrols.Binding;
import com.winlator.cmod.inputcontrols.ControlElement;
import com.winlator.cmod.inputcontrols.ControlsProfile;
import com.winlator.cmod.inputcontrols.ExternalController;
import com.winlator.cmod.inputcontrols.ExternalControllerBinding;
import com.winlator.cmod.inputcontrols.GamepadState;
import com.winlator.cmod.inputcontrols.PrismControlsConfig;
import com.winlator.cmod.inputcontrols.PrismControlsRenderer;
import com.winlator.cmod.math.Mathf;
import com.winlator.cmod.winhandler.MouseEventFlags;
import com.winlator.cmod.winhandler.WinHandler;
import com.winlator.cmod.display.AndroidDisplayInputSink;
import com.winlator.cmod.display.PointerButton;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Timer;
import java.util.TimerTask;

public class InputControlsView extends View {
    public static final float DEFAULT_OVERLAY_OPACITY = 0.85f;
    private static final byte MOUSE_WHEEL_DELTA = 120;
    private static final boolean AUTO_HIDE_CONTROLS = false;
    private static final long VIRTUAL_GAMEPAD_MIN_PULSE_MS = 60L;
    private boolean editMode = false;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Path path = new Path();
    private final Rect drawClip = new Rect();
    private final ColorFilter colorFilter = new PorterDuffColorFilter(0xff2184ff, PorterDuff.Mode.SRC_IN);
    private final Point cursor = new Point();
    private boolean readyToDraw = false;
    private boolean moveCursor = false;
    private int snappingSize;
    private int safeInsetLeft = 0;
    private int safeInsetTop = 0;
    private int safeInsetRight = 0;
    private int safeInsetBottom = 0;
    private boolean safeInsetsOverriddenForTesting = false;
    private float offsetX;
    private float offsetY;
    private ControlElement selectedElement;
    private ControlsProfile profile;
    private float overlayOpacity = DEFAULT_OVERLAY_OPACITY;
    private TouchpadView touchpadView;
    private AndroidDisplayInputSink inputSink;
    private final android.util.SparseArray<Bitmap> icons = new android.util.SparseArray<>();
    private Timer mouseMoveTimer;
    private final PointF mouseMoveOffset = new PointF();
    private boolean showTouchscreenControls = true;
    private int activeTouchPointerCount = 0;

    private Handler timeoutHandler; // Reference to the activity's timeout handler
    private Runnable hideControlsRunnable; // Runnable to hide the controls

    private SharedPreferences preferences;

    private ControlElement stickElement;

    private boolean focusOnStick = false; // A flag to determine if we are focusing on the stick

    // Prism virtual controls engine state
    private PrismControlsRenderer prismRenderer;
    private int controlsStyle = PrismControlsConfig.STYLE_PRISM_GLASS;
    private boolean idleFadeEnabled = true;
    private boolean slideAcrossEnabled = true;
    private boolean hapticsEnabled = true;
    private float cameraSensitivity = PrismControlsConfig.CAMERA_SENSITIVITY_DEFAULT;
    private boolean drawerExpanded = false;
    private int drawerTogglePointerId = -1;
    private final Rect drawerToggleBounds = new Rect();
    private boolean liveOverlayEditMode = false;
    private Vibrator cachedVibrator;
    private final SparseArray<ControlElement> slideActivePointers = new SparseArray<>();

    // Zero-idle-cost animation & smart idle fade state
    private final Handler prismAnimHandler = new Handler(Looper.getMainLooper());
    private float idleFadeMultiplier = 1.0f;
    private float idleFadeTarget = 1.0f;
    private float utilityFadeMultiplier = 1.0f;
    private float utilityFadeTarget = 1.0f;
    private boolean animScheduled = false;
    private long lastAnimNanos = 0L;

    // Two-finger pinch-to-scale state in editMode
    private boolean pinchScaling = false;
    private float pinchStartDistance = 0f;
    private float pinchStartScale = 1.0f;
    private boolean snapGuideX = false;
    private boolean snapGuideY = false;

    private final Runnable enterIdleFadeRunnable = () -> {
        if (!editMode && idleFadeEnabled && activeTouchPointerCount == 0 && profile != null) {
            idleFadeTarget = PrismControlsConfig.IDLE_FADE_MIN_MULTIPLIER;
            startElementAnimations();
        }
    };

    private final Runnable enterUtilityIdleFadeRunnable = () -> {
        if (!editMode && idleFadeEnabled && profile != null
                && getVisibility() == View.VISIBLE
                && !drawerExpanded
                && !hasActiveUtilityTouch()) {
            utilityFadeTarget = PrismControlsConfig.UTILITY_IDLE_FADE_MIN_MULTIPLIER;
            startElementAnimations();
        }
    };

    private final Runnable animFrameRunnable = new Runnable() {
        @Override
        public void run() {
            animScheduled = false;
            long now = SystemClock.elapsedRealtimeNanos();
            float dtSec = lastAnimNanos == 0L ? (1f / 60f) : ((now - lastAnimNanos) / 1_000_000_000f);
            dtSec = Math.max(0.001f, Math.min(0.05f, dtSec));
            lastAnimNanos = now;

            boolean needsMore = false;
            if (Math.abs(idleFadeMultiplier - idleFadeTarget) > 0.004f) {
                float speed = idleFadeTarget > idleFadeMultiplier ? 22f : 5.5f;
                float factor = 1f - (float) Math.exp(-speed * dtSec);
                idleFadeMultiplier += (idleFadeTarget - idleFadeMultiplier) * factor;
                if (Math.abs(idleFadeMultiplier - idleFadeTarget) <= 0.004f) {
                    idleFadeMultiplier = idleFadeTarget;
                } else {
                    needsMore = true;
                }
            } else {
                idleFadeMultiplier = idleFadeTarget;
            }

            if (Math.abs(utilityFadeMultiplier - utilityFadeTarget) > 0.004f) {
                float speed = utilityFadeTarget > utilityFadeMultiplier ? 24f : 5.0f;
                float factor = 1f - (float) Math.exp(-speed * dtSec);
                utilityFadeMultiplier += (utilityFadeTarget - utilityFadeMultiplier) * factor;
                if (Math.abs(utilityFadeMultiplier - utilityFadeTarget) <= 0.004f) {
                    utilityFadeMultiplier = utilityFadeTarget;
                } else {
                    needsMore = true;
                }
            } else {
                utilityFadeMultiplier = utilityFadeTarget;
            }

            if (profile != null && profile.isElementsLoaded()) {
                for (ControlElement el : profile.getElements()) {
                    if (el.stepAnimations(dtSec)) needsMore = true;
                }
            }

            invalidate();
            if (needsMore) {
                animScheduled = true;
                scheduleAnimFrame();
            } else {
                lastAnimNanos = 0L;
            }
        }
    };

    private void initPrismEngine() {
        cachedVibrator = (Vibrator) getContext().getSystemService(Context.VIBRATOR_SERVICE);
        if (preferences == null) preferences = PreferenceManager.getDefaultSharedPreferences(getContext());
        cameraSensitivity = PrismControlsConfig.getCameraSensitivity(preferences);
        refreshPrismPreferences();
    }

    public void refreshPrismPreferences() {
        if (preferences == null) preferences = PreferenceManager.getDefaultSharedPreferences(getContext());
        controlsStyle = PrismControlsConfig.getStyle(preferences);
        idleFadeEnabled = PrismControlsConfig.isIdleFadeEnabled(preferences);
        slideAcrossEnabled = PrismControlsConfig.isSlideAcrossEnabled(preferences);
        hapticsEnabled = PrismControlsConfig.isHapticsEnabled(preferences);
        if (!idleFadeEnabled || editMode) {
            prismAnimHandler.removeCallbacks(enterIdleFadeRunnable);
            prismAnimHandler.removeCallbacks(enterUtilityIdleFadeRunnable);
            idleFadeTarget = 1.0f;
            idleFadeMultiplier = 1.0f;
            utilityFadeTarget = 1.0f;
            utilityFadeMultiplier = 1.0f;
        } else {
            scheduleIdleFade();
            if (utilityFadeTarget > PrismControlsConfig.UTILITY_IDLE_FADE_MIN_MULTIPLIER) {
                scheduleUtilityIdleFade();
            }
        }
        invalidate();
    }

    public int getControlsStyle() {
        return controlsStyle;
    }

    public void setControlsStyle(int style) {
        controlsStyle = Math.max(PrismControlsConfig.STYLE_PRISM_GLASS,
                Math.min(PrismControlsConfig.STYLE_CLASSIC, style));
        PrismControlsConfig.setStyle(preferences, controlsStyle);
        invalidate();
    }

    public float getCameraSensitivity() {
        return cameraSensitivity;
    }

    public void setCameraSensitivity(float value) {
        this.cameraSensitivity = PrismControlsConfig.clampCameraSensitivity(value);
    }

    public void dispatchTrackpadMouseDelta(int dx, int dy) {
        if (inputSink == null) return;
        WinHandler winHandler = inputSink.getWinHandler();
        if (inputSink.isRelativeMouseMovement() && winHandler != null) {
            winHandler.mouseEvent(MouseEventFlags.MOVE, dx, dy, 0);
        } else {
            inputSink.injectPointerMoveDelta(dx, dy);
        }
    }

    public boolean isDrawerExpanded() {
        return drawerExpanded;
    }

    public boolean hasDrawerElements() {
        if (profile == null) return false;
        if (!profile.isElementsLoaded() && getWidth() > 0 && getHeight() > 0) {
            profile.loadElements(this);
        }
        for (ControlElement element : profile.getElements()) {
            if (element.isInDrawer()) return true;
        }
        return false;
    }

    public void setDrawerExpanded(boolean expanded) {
        if (this.drawerExpanded == expanded) return;
        if (!expanded) {
            releaseDrawerElementTouches();
            flushPendingVirtualGamepadReleases();
        }
        this.drawerExpanded = expanded;
        if (expanded) {
            wakeUtilityFromIdleFade();
        } else {
            scheduleUtilityIdleFade();
        }
        invalidate();
    }

    private void releaseDrawerElementTouches() {
        if (profile == null || !profile.isElementsLoaded()) return;
        for (ControlElement el : profile.getElements()) {
            if (!el.isInDrawer()) continue;
            el.cancelPendingCallbacks();
            int pid = el.getCurrentPointerId();
            if (pid != -1) {
                slideActivePointers.remove(pid);
                el.handleTouchUp(pid);
            }
        }
    }

    public Rect getDrawerToggleBounds() {
        computeDrawerToggleBounds();
        return new Rect(drawerToggleBounds);
    }

    private Rect computeDrawerToggleBounds() {
        if (profile == null || getWidth() <= 0 || getHeight() <= 0) {
            drawerToggleBounds.setEmpty();
            return drawerToggleBounds;
        }
        float dp = Math.max(1f, getResources().getDisplayMetrics().density);
        int pillW = Math.round(46f * dp);
        int pillH = Math.round(28f * dp);
        int safeLeft = getSafeLeft();
        int safeTop = getSafeTop();
        int safeRight = getSafeRight();
        int safeBottom = getSafeBottom();
        int safeW = Math.max(1, safeRight - safeLeft);
        int safeH = Math.max(1, safeBottom - safeTop);
        int margin = Math.max(4, Math.round(4f * dp));
        int halfW = pillW / 2;
        int halfH = pillH / 2;

        int rawCx = Math.round(safeLeft + profile.getDrawerToggleX() * safeW);
        int rawCy = Math.round(safeTop + profile.getDrawerToggleY() * safeH);
        int minCx = safeLeft + halfW + margin;
        int maxCx = safeRight - halfW - margin;
        int minCy = safeTop + halfH + margin;
        int maxCy = safeBottom - halfH - margin;
        int cx = minCx <= maxCx ? Math.max(minCx, Math.min(maxCx, rawCx)) : (safeLeft + safeRight) / 2;
        int cy = minCy <= maxCy ? Math.max(minCy, Math.min(maxCy, rawCy)) : (safeTop + safeBottom) / 2;

        drawerToggleBounds.set(cx - halfW, cy - halfH, cx + halfW, cy + halfH);
        return drawerToggleBounds;
    }

    private boolean hitTestDrawerToggle(float x, float y) {
        if (!hasDrawerElements()) return false;
        Rect rect = computeDrawerToggleBounds();
        if (rect.isEmpty()) return false;
        float pad = Math.max(4f, 4f * getResources().getDisplayMetrics().density);
        return x >= rect.left - pad && x <= rect.right + pad
                && y >= rect.top - pad && y <= rect.bottom + pad;
    }

    public PrismControlsRenderer getPrismRenderer() {
        if (prismRenderer == null) prismRenderer = new PrismControlsRenderer(this);
        return prismRenderer;
    }

    public float getIdleFadeMultiplier() {
        return editMode ? 1.0f : idleFadeMultiplier;
    }

    public float getUtilityFadeMultiplier() {
        return editMode ? 1.0f : utilityFadeMultiplier;
    }

    public float getFadeMultiplierForElement(ControlElement element) {
        if (editMode) return 1.0f;
        if (element != null && (element.isFingerDown() || element.isSelected())) return 1.0f;
        if (element != null && element.isUtilityTier()) {
            return Math.min(idleFadeMultiplier, utilityFadeMultiplier);
        }
        return idleFadeMultiplier;
    }

    private boolean hasActiveUtilityTouch() {
        if (drawerTogglePointerId != -1) return true;
        if (profile == null || !profile.isElementsLoaded()) return false;
        for (ControlElement el : profile.getElements()) {
            if (el.isFingerDown() && (el.isUtilityTier() || el.isInDrawer())) return true;
        }
        return false;
    }

    private void wakeUtilityFromIdleFade() {
        prismAnimHandler.removeCallbacks(enterUtilityIdleFadeRunnable);
        if (utilityFadeTarget < 1.0f || utilityFadeMultiplier < 0.995f) {
            utilityFadeTarget = 1.0f;
            startElementAnimations();
        }
    }

    private void scheduleUtilityIdleFade() {
        prismAnimHandler.removeCallbacks(enterUtilityIdleFadeRunnable);
        if (!editMode && idleFadeEnabled && profile != null
                && getVisibility() == View.VISIBLE
                && !drawerExpanded
                && !hasActiveUtilityTouch()) {
            prismAnimHandler.postDelayed(enterUtilityIdleFadeRunnable, PrismControlsConfig.UTILITY_IDLE_FADE_DELAY_MS);
        }
    }

    @Override
    public void setVisibility(int visibility) {
        super.setVisibility(visibility);
        if (visibility == View.VISIBLE) {
            if (!editMode && profile != null) {
                scheduleIdleFade();
                if (utilityFadeTarget > PrismControlsConfig.UTILITY_IDLE_FADE_MIN_MULTIPLIER) {
                    scheduleUtilityIdleFade();
                }
            }
        } else {
            prismAnimHandler.removeCallbacks(enterIdleFadeRunnable);
            prismAnimHandler.removeCallbacks(enterUtilityIdleFadeRunnable);
        }
    }

    private void scheduleAnimFrame() {
        if (isAttachedToWindow()) {
            postOnAnimation(animFrameRunnable);
        } else {
            prismAnimHandler.postDelayed(animFrameRunnable, 16L);
        }
    }

    public void startElementAnimations() {
        if (!animScheduled) {
            animScheduled = true;
            lastAnimNanos = SystemClock.elapsedRealtimeNanos();
            scheduleAnimFrame();
        }
    }

    public void postDelayedOnMain(Runnable action, long delayMillis) {
        prismAnimHandler.postDelayed(action, delayMillis);
    }

    public void removeCallbacksOnMain(Runnable action) {
        prismAnimHandler.removeCallbacks(action);
    }

    private void wakeFromIdleFade() {
        prismAnimHandler.removeCallbacks(enterIdleFadeRunnable);
        if (idleFadeTarget < 1.0f || idleFadeMultiplier < 0.995f) {
            idleFadeTarget = 1.0f;
            startElementAnimations();
        }
    }

    private void scheduleIdleFade() {
        prismAnimHandler.removeCallbacks(enterIdleFadeRunnable);
        if (!editMode && idleFadeEnabled && profile != null && getVisibility() == View.VISIBLE) {
            prismAnimHandler.postDelayed(enterIdleFadeRunnable, PrismControlsConfig.IDLE_FADE_DELAY_MS);
        }
    }

    public void triggerTickHaptic() {
        if (!hapticsEnabled || cachedVibrator == null || !cachedVibrator.hasVibrator()) return;
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                cachedVibrator.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK));
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                cachedVibrator.vibrate(VibrationEffect.createOneShot(8, 70));
            } else {
                cachedVibrator.vibrate(8);
            }
        } catch (Exception ignored) {}
    }

    public void triggerClickHaptic() {
        if (!hapticsEnabled || cachedVibrator == null || !cachedVibrator.hasVibrator()) return;
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                cachedVibrator.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK));
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                cachedVibrator.vibrate(VibrationEffect.createOneShot(12, 95));
            } else {
                cachedVibrator.vibrate(12);
            }
        } catch (Exception ignored) {}
    }

    public void setLiveOverlayEditMode(boolean enabled) {
        if (this.liveOverlayEditMode == enabled) return;
        this.liveOverlayEditMode = enabled;
        this.editMode = enabled;
        this.snapGuideX = false;
        this.snapGuideY = false;
        this.pinchScaling = false;
        this.drawerExpanded = false;
        this.drawerTogglePointerId = -1;
        slideActivePointers.clear();
        if (profile != null && profile.isElementsLoaded()) {
            // Release any active finger inputs before toggling mode so nothing gets stuck
            for (ControlElement el : profile.getElements()) {
                int pid = el.getCurrentPointerId();
                if (pid != -1) el.handleTouchUp(pid);
            }
        }
        if (enabled) {
            wakeFromIdleFade();
            wakeUtilityFromIdleFade();
            deselectAllElements();
        } else {
            deselectAllElements();
            scheduleIdleFade();
            scheduleUtilityIdleFade();
        }
        invalidate();
    }

    public boolean isLiveOverlayEditMode() {
        return liveOverlayEditMode;
    }

    public boolean isFocusedOnStick() {
        return focusOnStick;
    }

    public void setFocusOnStick(boolean focus) {
        this.focusOnStick = focus;
        invalidate(); // Redraw the view with the new focus setting
    }



    @SuppressLint("ResourceType")
    public InputControlsView(Context context) {
        super(context);
        setClickable(true);
        setFocusable(true);
        setFocusableInTouchMode(true);
        requestFocus(); // Add this line to request focus
        setBackgroundColor(0x00000000);
        setPointerIcon(PointerIcon.load(getResources(), R.drawable.hidden_pointer_arrow));
        setLayoutParams(new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        preferences = PreferenceManager.getDefaultSharedPreferences(this.getContext());
        initPrismEngine();
    }

    @SuppressLint("ResourceType")
    public InputControlsView(Context context, Handler timeoutHandler, Runnable hideControlsRunnable) {
        super(context);
        this.timeoutHandler = timeoutHandler; // Store the reference to timeout handler
        this.hideControlsRunnable = hideControlsRunnable; // Store the reference to the hide controls runnable
        setClickable(true);
        setFocusable(true);
        setFocusableInTouchMode(true);
        requestFocus(); // Add this line to request focus
        setBackgroundColor(0x00000000);
        setPointerIcon(PointerIcon.load(getResources(), R.drawable.hidden_pointer_arrow));
        setLayoutParams(new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        preferences = PreferenceManager.getDefaultSharedPreferences(this.getContext());
        initPrismEngine();
    }

    public InputControlsView(Context context, boolean focusOnStick) {
        super(context);
        setClickable(true);
        setFocusable(true);
        setFocusableInTouchMode(true);
        requestFocus(); // Add this line to request focus
        setBackgroundColor(0x00000000);
        setPointerIcon(PointerIcon.load(getResources(), R.drawable.hidden_pointer_arrow));

        // If focusOnStick is true, adjust the layout params to match the stick element size
        if (focusOnStick) {
            setLayoutParams(new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        } else {
            setLayoutParams(new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }

        preferences = PreferenceManager.getDefaultSharedPreferences(this.getContext());
        initPrismEngine();
    }


    public void setEditMode(boolean editMode) {
        this.editMode = editMode;
    }

    public boolean isEditMode() {
        return editMode;
    }

    private Runnable onEditBackgroundTapListener;

    private Runnable onEditStartListener, onEditEndListener, onEditSelectionChangedListener;
    public void setOnEditStartListener(Runnable listener) { onEditStartListener = listener; }
    public void setOnEditEndListener(Runnable listener) { onEditEndListener = listener; }
    public void setOnEditSelectionChangedListener(Runnable listener) { onEditSelectionChangedListener = listener; }
    public void selectEditorElement(ControlElement element) { if (editMode) selectElement(element); }

    public void setOnEditBackgroundTapListener(Runnable listener) {
        onEditBackgroundTapListener = listener;
    }

    public void setOverlayOpacity(float overlayOpacity) {
        this.overlayOpacity = overlayOpacity;
    }

    public float getOverlayOpacity() {
        return overlayOpacity;
    }

    public void invalidateElement(Rect rect) {
        if (rect == null) {
            invalidate();
            return;
        }
        invalidate(rect.left, rect.top, rect.right, rect.bottom);
    }

    public int getSnappingSize() {
        if (snappingSize <= 0 && getWidth() > 0) {
            snappingSize = Math.max(1, getWidth() / 100);
        }
        return Math.max(1, snappingSize);
    }

    public int getSafeLeft() {
        int w = Math.max(1, getWidth());
        return Math.max(0, Math.min(safeInsetLeft, (int)(w * 0.12f)));
    }

    public int getSafeRight() {
        int w = Math.max(1, getWidth());
        int rightInset = Math.max(0, Math.min(safeInsetRight, (int)(w * 0.12f)));
        return Math.max(getSafeLeft() + 1, w - rightInset);
    }

    public int getSafeTop() {
        int h = Math.max(1, getHeight());
        return Math.max(0, Math.min(safeInsetTop, (int)(h * 0.10f)));
    }

    public int getSafeBottom() {
        int h = Math.max(1, getHeight());
        int bottomInset = Math.max(0, Math.min(safeInsetBottom, (int)(h * 0.10f)));
        return Math.max(getSafeTop() + 1, h - bottomInset);
    }

    public int getSafeWidth() {
        return Math.max(1, getSafeRight() - getSafeLeft());
    }

    public int getSafeHeight() {
        return Math.max(1, getSafeBottom() - getSafeTop());
    }

    public float getLayoutUnit() {
        int sw = getSafeWidth();
        int sh = getSafeHeight();
        float refH = Math.min(sh, sw * 9f / 16f);
        return Math.max(6f, refH / 46f);
    }

    public float getDesignSpan() {
        int sw = getSafeWidth();
        int sh = getSafeHeight();
        float refH = Math.min(sh, sw * 9f / 16f);
        return Math.min(sw, refH * 16f / 9f);
    }

    public void setSafeInsetsForTesting(int left, int top, int right, int bottom) {
        this.safeInsetsOverriddenForTesting = true;
        this.safeInsetLeft = Math.max(0, left);
        this.safeInsetTop = Math.max(0, top);
        this.safeInsetRight = Math.max(0, right);
        this.safeInsetBottom = Math.max(0, bottom);
        if (profile != null && profile.isElementsLoaded() && getWidth() > 0 && getHeight() > 0) {
            profile.reprojectElements(this);
            invalidate();
        }
    }

    private boolean applySafeInsetsFromWindowInsets(WindowInsets insets) {
        if (safeInsetsOverriddenForTesting || insets == null) return false;
        int left = 0;
        int top = 0;
        int right = 0;
        int bottom = 0;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Insets cutoutAndBars = insets.getInsets(WindowInsets.Type.displayCutout() | WindowInsets.Type.navigationBars());
            Insets gestures = insets.getInsets(WindowInsets.Type.systemGestures());
            left = cutoutAndBars.left;
            top = cutoutAndBars.top;
            right = cutoutAndBars.right;
            bottom = Math.max(cutoutAndBars.bottom, gestures.bottom);
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            DisplayCutout cutout = insets.getDisplayCutout();
            if (cutout != null) {
                left = cutout.getSafeInsetLeft();
                top = cutout.getSafeInsetTop();
                right = cutout.getSafeInsetRight();
                bottom = cutout.getSafeInsetBottom();
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                bottom = Math.max(bottom, insets.getSystemGestureInsets().bottom);
            }
        }
        boolean changed = left != safeInsetLeft || top != safeInsetTop
                || right != safeInsetRight || bottom != safeInsetBottom;
        safeInsetLeft = Math.max(0, left);
        safeInsetTop = Math.max(0, top);
        safeInsetRight = Math.max(0, right);
        safeInsetBottom = Math.max(0, bottom);
        return changed;
    }

    private void updateSafeInsetsFromRoot() {
        if (safeInsetsOverriddenForTesting) return;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            applySafeInsetsFromWindowInsets(getRootWindowInsets());
        }
    }

    @Override
    public WindowInsets onApplyWindowInsets(WindowInsets insets) {
        if (applySafeInsetsFromWindowInsets(insets) && profile != null && profile.isElementsLoaded()
                && getWidth() > 0 && getHeight() > 0) {
            profile.reprojectElements(this);
            invalidate();
        }
        return super.onApplyWindowInsets(insets);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        updateSafeInsetsFromRoot();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (w > 0 && h > 0) {
            snappingSize = Math.max(1, w / 100);
            updateSafeInsetsFromRoot();
            if (profile != null && profile.isElementsLoaded()) {
                profile.reprojectElements(this);
            }
        }
    }

    @Override
    protected synchronized void onDraw(Canvas canvas) {
        int width, height;

        if (stickElement != null && isFocusedOnStick()) {
            // If focusing on the stick, set width and height to the stick's bounding box size
            Rect boundingBox = stickElement.getBoundingBox();
            width = boundingBox.width();
            height = boundingBox.height();
        } else {
            // Default behavior for full screen
            width = getWidth();
            height = getHeight();
        }

        if (width == 0 || height == 0) {
            readyToDraw = false;
            return;
        }

        snappingSize = Math.max(1, width / 100);
        readyToDraw = true;

        if (editMode) {
            drawGrid(canvas);
            drawCursor(canvas);
        }

        if (stickElement != null) {
            // Draw only the stick element if focus mode is active
            stickElement.draw(canvas);
        }

        if (profile != null && showTouchscreenControls && !isFocusedOnStick()) {
            if (!profile.isElementsLoaded()) profile.loadElements(this);
            canvas.getClipBounds(drawClip);
            for (ControlElement element : profile.getElements()) {
                if (element.isBackgroundCameraZone() && !editMode) continue;
                if (!editMode && element.isInDrawer() && !drawerExpanded) continue;
                Rect bounds = element.getBoundingBox();
                // A moving stick invalidates a small part of the overlay. Avoid
                // rebuilding the paint and geometry of every other control.
                if (element.getType() == ControlElement.Type.STICK) {
                    int thumbOverhang = bounds.width() / 4;
                    if (drawClip.right <= bounds.left - thumbOverhang ||
                        drawClip.left >= bounds.right + thumbOverhang ||
                        drawClip.bottom <= bounds.top - thumbOverhang ||
                        drawClip.top >= bounds.bottom + thumbOverhang) continue;
                }
                else if (element.getType() == ControlElement.Type.DYNAMIC_STICK) {
                    if (!editMode && !element.isDynamicStickActive()) continue;
                    int overhang = element.isDynamicStickActive()
                            ? element.getDynamicStickRadiusPixels() * 2 : 0;
                    if (drawClip.right <= bounds.left - overhang ||
                        drawClip.left >= bounds.right + overhang ||
                        drawClip.bottom <= bounds.top - overhang ||
                        drawClip.top >= bounds.bottom + overhang) continue;
                }
                else if (!Rect.intersects(drawClip, bounds)) continue;
                element.draw(canvas);
            }
            if (!editMode && hasDrawerElements()) {
                Rect pillRect = computeDrawerToggleBounds();
                if (!pillRect.isEmpty() && Rect.intersects(drawClip, pillRect)) {
                    float pillFade = drawerExpanded
                            ? 1.0f
                            : Math.min(getIdleFadeMultiplier(), getUtilityFadeMultiplier());
                    float pillOpacity = Math.max(0.45f, overlayOpacity) * pillFade;
                    getPrismRenderer().drawDrawerTogglePill(canvas, pillRect, drawerExpanded, pillOpacity, controlsStyle);
                }
            }
        }

        super.onDraw(canvas);
    }


    public void resetStickPosition() {
        if (stickElement != null) {
            Rect boundingBox = stickElement.getBoundingBox();
            float centerX = boundingBox.centerX();
            float centerY = boundingBox.centerY();

            stickElement.setCurrentPosition(centerX, centerY); // Reset to the center of the bounding box
            invalidate(); // Redraw the stick in the centered position
        }
    }



    public void initializeStickElement(float x, float y, float scale) {
        stickElement = new ControlElement(this);
        stickElement.setType(ControlElement.Type.STICK); // Set type to STICK
        stickElement.setX((int) x);
        stickElement.setY((int) y);
        stickElement.setScale(scale);
        invalidate(); // Force the view to redraw with the stick
    }


    public void updateStickPosition(float x, float y) {
        if (stickElement != null) {
            stickElement.getCurrentPosition().x = x;  // Update the thumbstick's position
            stickElement.getCurrentPosition().y = y;  // Update the thumbstick's position
            invalidate(); // Redraw the view
        }
    }


    public ControlElement getStickElement() {
        return stickElement;
    }

    private void drawGrid(Canvas canvas) {
        int width = getMaxWidth();
        int height = getMaxHeight();
        float cx = Mathf.roundTo(width * 0.5f, snappingSize);
        float cy = Mathf.roundTo(height * 0.5f, snappingSize);

        if (liveOverlayEditMode) {
            // Subtle warm charcoal scrim right over the live game frame!
            canvas.drawColor(0x38100F0C);
            paint.setStyle(Paint.Style.STROKE);
            paint.setAntiAlias(false);
            paint.setStrokeWidth(1f);
            paint.setColor(0x22D4BA8B);
            int step = Math.max(1, snappingSize * 2);
            for (int x = step; x < width; x += step) canvas.drawLine(x, 0, x, height, paint);
            for (int y = step; y < height; y += step) canvas.drawLine(0, y, width, y, paint);

            // Subtle center guide crosshair; lights up brushed champagne when magnetically snapped!
            paint.setStrokeWidth(snapGuideX ? 2f : 1f);
            paint.setColor(snapGuideX ? 0xCCD4BA8B : 0x38D4BA8B);
            canvas.drawLine(cx, 0, cx, height, paint);
            paint.setStrokeWidth(snapGuideY ? 2f : 1f);
            paint.setColor(snapGuideY ? 0xCCD4BA8B : 0x38D4BA8B);
            canvas.drawLine(0, cy, width, cy, paint);
            paint.setAntiAlias(true);
            return;
        }

        if (controlsStyle != PrismControlsConfig.STYLE_CLASSIC) {
            // Sleek Atelier charcoal blueprint canvas for the full Controls Editor
            canvas.drawColor(0xFF0F0F0D);
            paint.setStyle(Paint.Style.STROKE);
            paint.setAntiAlias(false);
            paint.setStrokeWidth(1f);
            paint.setColor(0xFF1D1B17);
            for (int i = 0; i < width; i += snappingSize) {
                canvas.drawLine(i, 0, i, height, paint);
                canvas.drawLine(0, i, width, i, paint);
            }
            paint.setStrokeWidth(snapGuideX ? 2f : 1.2f);
            paint.setColor(snapGuideX ? 0xCCD4BA8B : 0xFF332E25);
            canvas.drawLine(cx, 0, cx, height, paint);
            paint.setStrokeWidth(snapGuideY ? 2f : 1.2f);
            paint.setColor(snapGuideY ? 0xCCD4BA8B : 0xFF332E25);
            canvas.drawLine(0, cy, width, cy, paint);
            paint.setAntiAlias(true);
            return;
        }

        paint.setStyle(Paint.Style.FILL);
        paint.setStrokeWidth(snappingSize * 0.0625f);
        paint.setColor(0xff000000);
        canvas.drawColor(Color.BLACK);

        paint.setAntiAlias(false);
        paint.setColor(0xff303030);

        for (int i = 0; i < width; i += snappingSize) {
            canvas.drawLine(i, 0, i, height, paint);
            canvas.drawLine(0, i, width, i, paint);
        }

        paint.setColor(0xff424242);

        for (int i = 0; i < width; i += snappingSize * 2) {
            canvas.drawLine(cx, i, cx, i + snappingSize, paint);
            canvas.drawLine(i, cy, i + snappingSize, cy, paint);
        }

        paint.setAntiAlias(true);
    }

    private void drawCursor(Canvas canvas) {
        if (liveOverlayEditMode) return; // Clean live overlay without placement crosshair clutter
        paint.setStyle(Paint.Style.FILL);
        paint.setStrokeWidth(snappingSize * 0.0625f);
        paint.setColor(controlsStyle != PrismControlsConfig.STYLE_CLASSIC ? 0x88D4BA8B : 0xffc62828);

        paint.setAntiAlias(false);
        canvas.drawLine(0, cursor.y, getMaxWidth(), cursor.y, paint);
        canvas.drawLine(cursor.x, 0, cursor.x, getMaxHeight(), paint);

        paint.setAntiAlias(true);
    }

    public synchronized boolean addElement() {
        if (editMode && profile != null) {
            ControlElement element = new ControlElement(this);
            element.setX(cursor.x);
            element.setY(cursor.y);
            profile.addElement(element);
            profile.save();
            selectElement(element);
            return true;
        }
        else return false;
    }

    public synchronized boolean removeElement() {
        if (editMode && selectedElement != null && profile != null) {
            profile.removeElement(selectedElement);
            selectedElement = null;
            profile.save();
            invalidate();
            return true;
        }
        else return false;
    }

    public ControlElement getSelectedElement() {
        return selectedElement;
    }

    private synchronized void deselectAllElements() {
        selectedElement = null;
        if (profile != null) {
            for (ControlElement element : profile.getElements()) element.setSelected(false);
        }
    }

    private void selectElement(ControlElement element) {
        deselectAllElements();
        if (element != null) {
            selectedElement = element;
            selectedElement.setSelected(true);
        }
        invalidate();
        if (editMode && onEditSelectionChangedListener != null) onEditSelectionChangedListener.run();
    }

    public synchronized ControlsProfile getProfile() {
        return profile;
    }

    private void releaseActiveTouches() {
        slideActivePointers.clear();
        drawerTogglePointerId = -1;
        if (profile != null && profile.isElementsLoaded()) {
            for (ControlElement el : profile.getElements()) {
                el.cancelPendingCallbacks();
                int pid = el.getCurrentPointerId();
                if (pid != -1) el.handleTouchUp(pid);
            }
        }
    }

    public synchronized void setProfile(ControlsProfile profile) {
        releaseActiveTouches();
        flushPendingVirtualGamepadReleases();
        activeExternalBindings.clear();
        drawerExpanded = false;
        drawerTogglePointerId = -1;
        if (profile != null) {
            this.profile = profile;
            if (getWidth() > 0 && getHeight() > 0) {
                snappingSize = Math.max(1, getWidth() / 100);
                if (!profile.isElementsLoaded()) {
                    profile.loadElements(this);
                }
            }
            Log.d("InputControlsView", "setProfile id=" + profile.id + " name=" + profile.getName()
                    + " virtualGamepad=" + profile.isVirtualGamepad()
                    + " showControls=" + showTouchscreenControls);
            deselectAllElements();
            refreshPrismPreferences();
            wakeFromIdleFade();
            wakeUtilityFromIdleFade();
            scheduleIdleFade();
            scheduleUtilityIdleFade();
        }
        else {
            Log.d("InputControlsView", "setProfile null showControls=" + showTouchscreenControls);
            this.profile = null;
            prismAnimHandler.removeCallbacks(enterIdleFadeRunnable);
            prismAnimHandler.removeCallbacks(enterUtilityIdleFadeRunnable);
        }
    }

    public boolean isShowTouchscreenControls() {
        return showTouchscreenControls;
    }

    public void setShowTouchscreenControls(boolean showTouchscreenControls) {
        if (this.showTouchscreenControls && !showTouchscreenControls) {
            releaseActiveTouches();
            flushPendingVirtualGamepadReleases();
        }
        this.showTouchscreenControls = showTouchscreenControls;
        invalidate();
    }

    public int getPrimaryColor() {
        // Kept for compatibility with ControlElement; visual style now derives from secondary blue.
        return Color.argb((int)(overlayOpacity * 255), 255, 255, 255);
    }

    public int getSecondaryColor() {
        // Winlator-like electric blue used by the app UI. Alpha is handled per primitive.
        return Color.argb(255, 33, 132, 255);
    }

    private synchronized ControlElement intersectElement(float x, float y) {
        if (profile == null) return null;
        ControlElement bestNonDynamic = null;
        float bestDistSq = Float.MAX_VALUE;
        ControlElement fallbackDynamic = null;
        for (ControlElement element : profile.getElements()) {
            if (!element.containsPoint(x, y)) continue;
            if (element.isBackgroundZone()) {
                if (fallbackDynamic == null) fallbackDynamic = element;
            } else {
                float d = element.distanceSquaredToCenter(x, y);
                if (d < bestDistSq) {
                    bestDistSq = d;
                    bestNonDynamic = element;
                }
            }
        }
        return bestNonDynamic != null ? bestNonDynamic : fallbackDynamic;
    }

    public Paint getPaint() {
        return paint;
    }

    public Path getPath() {
        return path;
    }

    public ColorFilter getColorFilter() {
        return colorFilter;
    }

    public TouchpadView getTouchpadView() {
        return touchpadView;
    }

    public void setTouchpadView(TouchpadView touchpadView) {
        this.touchpadView = touchpadView;
    }

    public AndroidDisplayInputSink getInputSink() {
        return inputSink;
    }

    public void setInputSink(AndroidDisplayInputSink inputSink) {
        if (mouseMoveTimer != null) {
            mouseMoveTimer.cancel();
            mouseMoveTimer = null;
        }
        this.inputSink = inputSink;
        updateMouseMoveTimer();
    }

    public int getMaxWidth() {
        return (int)Mathf.roundTo(getWidth(), snappingSize);
    }

    @Override
    protected void onDetachedFromWindow() {
        prismAnimHandler.removeCallbacks(enterIdleFadeRunnable);
        prismAnimHandler.removeCallbacks(enterUtilityIdleFadeRunnable);
        prismAnimHandler.removeCallbacks(animFrameRunnable);
        removeCallbacks(animFrameRunnable);
        animScheduled = false;
        releaseActiveTouches();
        flushPendingVirtualGamepadReleases();
        activeExternalBindings.clear();
        if (mouseMoveTimer != null) {
            mouseMoveTimer.cancel();
            mouseMoveTimer = null;
        }
        super.onDetachedFromWindow();
    }

    public int getMaxHeight() {
        return (int)Mathf.roundTo(getHeight(), snappingSize);
    }

    private synchronized void updateMouseMoveTimer() {
        if (mouseMoveOffset.x == 0 && mouseMoveOffset.y == 0) {
            if (mouseMoveTimer != null) {
                mouseMoveTimer.cancel();
                mouseMoveTimer = null;
            }
            return;
        }
        if (inputSink == null || profile == null || mouseMoveTimer != null) return;
        WinHandler winHandler = inputSink.getWinHandler();
        {
            final float cursorSpeed = profile.getCursorSpeed();
            mouseMoveTimer = new Timer();
            mouseMoveTimer.schedule(new TimerTask() {
                @Override
                public void run() {
                    if (mouseMoveOffset.x != 0 || mouseMoveOffset.y != 0) {// Only move if there's an offset
                        if (inputSink.isRelativeMouseMovement()) {
                            if (winHandler != null)
                                winHandler.mouseEvent(MouseEventFlags.MOVE, (int) (mouseMoveOffset.x * cursorSpeed * 10), (int) (mouseMoveOffset.y * cursorSpeed * 10), 0);
                        } else
                            inputSink.injectPointerMoveDelta(
                                (int) (mouseMoveOffset.x * cursorSpeed * 10),
                                (int) (mouseMoveOffset.y * cursorSpeed * 10)
                            );
                    }
                }
            }, 0, 1000 / 60); // 60 FPS
        }
    }



    private static final class VirtualGamepadPressState {
        int pressCount;
        long firstDownUptimeMs;
        Runnable pendingRelease;
    }

    private final HashMap<Binding, VirtualGamepadPressState> virtualGamepadPressStates = new HashMap<>();
    private final java.util.HashSet<Long> activeExternalBindings = new java.util.HashSet<>();

    private static long externalBindingKey(int deviceId, int keyCode) {
        return (((long) deviceId) << 32) | (keyCode & 0xFFFFFFFFL);
    }

    private static boolean hasEffectiveControllerBinding(ExternalController controller, int keyCode) {
        ExternalControllerBinding controllerBinding = controller.getControllerBinding(keyCode);
        if (controllerBinding == null) return false;
        Binding binding = controllerBinding.getBinding();
        return binding != null && binding != Binding.NONE;
    }

    private static boolean hasAnyAxisOrTriggerBinding(ExternalController controller) {
        final int[] axes = {
                MotionEvent.AXIS_X, MotionEvent.AXIS_Y,
                MotionEvent.AXIS_Z, MotionEvent.AXIS_RZ,
                MotionEvent.AXIS_HAT_X, MotionEvent.AXIS_HAT_Y
        };
        for (int axis : axes) {
            if (hasEffectiveControllerBinding(controller, ExternalControllerBinding.getKeyCodeForAxis(axis, (byte) -1))
                    || hasEffectiveControllerBinding(controller, ExternalControllerBinding.getKeyCodeForAxis(axis, (byte) 1))) {
                return true;
            }
        }
        return hasEffectiveControllerBinding(controller, KeyEvent.KEYCODE_BUTTON_L2)
                || hasEffectiveControllerBinding(controller, KeyEvent.KEYCODE_BUTTON_R2);
    }

    private boolean dispatchExternalAxisBinding(ExternalController controller, int keyCode,
                                                boolean pressed, float value, boolean sendUpdate) {
        ExternalControllerBinding controllerBinding = controller.getControllerBinding(keyCode);
        if (controllerBinding == null) return false;
        Binding binding = controllerBinding.getBinding();
        if (binding == Binding.NONE) return false;

        long stateKey = externalBindingKey(controller.getDeviceId(), keyCode);
        boolean continuous = binding.isMouseMove() || binding.isGamepad();
        if (pressed) {
            boolean newlyActivated = activeExternalBindings.add(stateKey);
            if (continuous || newlyActivated) {
                handleInputEvent(controller, binding, true, value, sendUpdate);
                return binding.isGamepad();
            }
        } else if (activeExternalBindings.remove(stateKey)) {
            handleInputEvent(controller, binding, false, 0f, sendUpdate);
            return binding.isGamepad();
        }
        return false;
    }

    private void processJoystickInput(ExternalController controller) {
        final int[] axes = {
                MotionEvent.AXIS_X, MotionEvent.AXIS_Y,
                MotionEvent.AXIS_Z, MotionEvent.AXIS_RZ,
                MotionEvent.AXIS_HAT_X, MotionEvent.AXIS_HAT_Y
        };
        final float[] values = {
                controller.state.thumbLX, controller.state.thumbLY,
                controller.state.thumbRX, controller.state.thumbRY,
                controller.state.getDPadX(), controller.state.getDPadY()
        };

        for (int i = 0; i < axes.length; i++) {
            float value = values[i];
            if (Math.abs(value) > ControlElement.STICK_DEAD_ZONE) {
                byte sign = Mathf.sign(value);
                // Release the opposite side first so fast flicks across center never stick a key.
                int oppositeKeyCode = ExternalControllerBinding.getKeyCodeForAxis(axes[i], (byte) -sign);
                dispatchExternalAxisBinding(controller, oppositeKeyCode, false, 0f, false);

                int keyCode = ExternalControllerBinding.getKeyCodeForAxis(axes[i], sign);
                dispatchExternalAxisBinding(controller, keyCode, true, value, false);
            } else {
                // Release only bindings that were previously active on this axis.
                for (byte sign = -1; sign <= 1; sign += 2) {
                    int keyCode = ExternalControllerBinding.getKeyCodeForAxis(axes[i], sign);
                    dispatchExternalAxisBinding(controller, keyCode, false, 0f, false);
                }
            }
        }

        // Handle Analog Triggers (L2/R2)
        // We use the binding for the digital button (e.g. KEYCODE_BUTTON_L2) to determine where to map the analog value
        processTriggerInput(controller, controller.state.triggerL, KeyEvent.KEYCODE_BUTTON_L2, false);
        processTriggerInput(controller, controller.state.triggerR, KeyEvent.KEYCODE_BUTTON_R2, false);

        // InputControlsView consumed the event whenever any custom binding exists, so always
        // forward the merged raw/remapped state; otherwise unbound axes and triggers freeze.
        WinHandler winHandler = inputSink != null ? inputSink.getWinHandler() : null;
        if (winHandler != null) {
            winHandler.sendGamepadState(controller);
        }
    }

    private boolean processTriggerInput(ExternalController controller, float value, int keyCode, boolean sendUpdate) {
        boolean isPressed = value > ControlElement.STICK_DEAD_ZONE;
        return dispatchExternalAxisBinding(controller, keyCode, isPressed, isPressed ? value : 0f, sendUpdate);
    }




    @Override
    public boolean dispatchGenericMotionEvent(MotionEvent event) {
        Log.d("InputControlsView", "dispatchGenericMotionEvent called. Source: " + event.getSource());
        return super.dispatchGenericMotionEvent(event);
    }


    @Override
    public boolean onGenericMotionEvent(MotionEvent event) {
        if (!editMode && profile != null && ExternalController.isJoystickDevice(event)) {
            ExternalController controller = profile.getController(event.getDeviceId());
            if (controller != null
                    && hasAnyAxisOrTriggerBinding(controller)
                    && controller.updateStateFromMotionEvent(event)) {
                processJoystickInput(controller);
                return true;
            }
        }

        // Pass the event to the super method if not handled
        return super.onGenericMotionEvent(event);
    }


    @Override
    public boolean onTouchEvent(MotionEvent event) {
        hapticsEnabled = PrismControlsConfig.isHapticsEnabled(preferences);

        // Do not let the auto-hide runnable hide controls while a finger is still down.
        // This fixes controls disappearing under load or while holding a stick/button.
        updateTouchscreenTimeout(event);

        int actionMasked = event.getActionMasked();
        if (!editMode) {
            if (actionMasked == MotionEvent.ACTION_DOWN || actionMasked == MotionEvent.ACTION_POINTER_DOWN) {
                activeTouchPointerCount = event.getPointerCount();
                wakeFromIdleFade();
            } else if (actionMasked == MotionEvent.ACTION_POINTER_UP) {
                activeTouchPointerCount = Math.max(0, event.getPointerCount() - 1);
                if (activeTouchPointerCount == 0) scheduleIdleFade();
            } else if (actionMasked == MotionEvent.ACTION_UP || actionMasked == MotionEvent.ACTION_CANCEL) {
                activeTouchPointerCount = 0;
                scheduleIdleFade();
            }
        }

        if (editMode && readyToDraw) {
            int fineStep = liveOverlayEditMode ? Math.max(1, snappingSize / 2) : Math.max(1, snappingSize);
            switch (actionMasked) {
                case MotionEvent.ACTION_DOWN: {
                    pinchScaling = false;
                    snapGuideX = false;
                    snapGuideY = false;
                    if (onEditStartListener != null) onEditStartListener.run();
                    float x = event.getX();
                    float y = event.getY();

                    ControlElement element = intersectElement(x, y);
                    moveCursor = true;
                    if (element != null) {
                        offsetX = x - element.getX();
                        offsetY = y - element.getY();
                        moveCursor = false;
                    }

                    selectElement(element);
                    if (element == null && onEditBackgroundTapListener != null) onEditBackgroundTapListener.run();
                    break;
                }
                case MotionEvent.ACTION_POINTER_DOWN: {
                    if (selectedElement != null && event.getPointerCount() >= 2
                            && !selectedElement.isBackgroundZone()) {
                        float dx = event.getX(0) - event.getX(1);
                        float dy = event.getY(0) - event.getY(1);
                        float dist = (float) Math.hypot(dx, dy);
                        if (dist > 24f) {
                            pinchScaling = true;
                            pinchStartDistance = dist;
                            pinchStartScale = selectedElement.getScale();
                        }
                    }
                    break;
                }
                case MotionEvent.ACTION_MOVE: {
                    if (selectedElement != null) {
                        if (pinchScaling && event.getPointerCount() >= 2) {
                            float dx = event.getX(0) - event.getX(1);
                            float dy = event.getY(0) - event.getY(1);
                            float dist = (float) Math.hypot(dx, dy);
                            if (pinchStartDistance > 1f) {
                                float rawScale = pinchStartScale * (dist / pinchStartDistance);
                                float clamped = Math.max(0.5f, Math.min(2.0f, Math.round(rawScale * 20f) / 20f));
                                if (Float.compare(selectedElement.getScale(), clamped) != 0) {
                                    selectedElement.setScale(clamped);
                                    if (onEditSelectionChangedListener != null) onEditSelectionChangedListener.run();
                                    invalidate();
                                }
                            }
                        } else if (!pinchScaling) {
                            int rawX = (int) Mathf.roundTo(event.getX() - offsetX, fineStep);
                            int rawY = (int) Mathf.roundTo(event.getY() - offsetY, fineStep);
                            int centerX = (int) Mathf.roundTo(getMaxWidth() * 0.5f, snappingSize);
                            int centerY = (int) Mathf.roundTo(getMaxHeight() * 0.5f, snappingSize);
                            int magTol = Math.max(8, (int) (snappingSize * 0.65f));
                            snapGuideX = Math.abs(rawX - centerX) <= magTol;
                            snapGuideY = Math.abs(rawY - centerY) <= magTol;
                            int clampedX = Math.max(0, Math.min(getMaxWidth(), snapGuideX ? centerX : rawX));
                            int clampedY = Math.max(0, Math.min(getMaxHeight(), snapGuideY ? centerY : rawY));
                            selectedElement.setX(clampedX);
                            selectedElement.setY(clampedY);
                            selectedElement.syncNormalizedPositionFromPixels();
                            invalidate();
                        }
                    }
                    break;
                }
                case MotionEvent.ACTION_POINTER_UP: {
                    if (event.getPointerCount() <= 2) {
                        pinchScaling = false;
                        if (selectedElement != null && event.getPointerCount() == 2) {
                            int remainingIdx = event.getActionIndex() == 0 ? 1 : 0;
                            offsetX = event.getX(remainingIdx) - selectedElement.getX();
                            offsetY = event.getY(remainingIdx) - selectedElement.getY();
                        }
                    }
                    break;
                }
                case MotionEvent.ACTION_CANCEL:
                case MotionEvent.ACTION_UP: {
                    pinchScaling = false;
                    snapGuideX = false;
                    snapGuideY = false;
                    if (selectedElement != null && profile != null) profile.save();
                    if (onEditEndListener != null) onEditEndListener.run();
                    if (moveCursor) cursor.set((int) Mathf.roundTo(event.getX(), snappingSize), (int) Mathf.roundTo(event.getY(), snappingSize));
                    invalidate();
                    break;
                }
            }
        }

        if (!editMode && (!showTouchscreenControls || profile == null)) {
            if (touchpadView != null) touchpadView.onTouchEvent(event);
            return true;
        }

        if (!editMode && profile != null && showTouchscreenControls) {
            int actionIndex = event.getActionIndex();
            int pointerId = event.getPointerId(actionIndex);
            boolean handled = false;

            switch (actionMasked) {
                case MotionEvent.ACTION_DOWN:
                case MotionEvent.ACTION_POINTER_DOWN: {
                    float x = event.getX(actionIndex);
                    float y = event.getY(actionIndex);

                    if (hitTestDrawerToggle(x, y)) {
                        drawerTogglePointerId = pointerId;
                        setDrawerExpanded(!drawerExpanded);
                        triggerClickHaptic();
                        handled = true;
                        syncTouchpadScrollSuppression();
                        break;
                    }

                    if (touchpadView != null) touchpadView.setPointerButtonLeftEnabled(true);
                    boolean disableTouchpadTapClick = (inputSink != null && inputSink.isRelativeMouseMovement());
                    ControlElement bestTarget = null;
                    float bestDistSq = Float.MAX_VALUE;
                    for (ControlElement element : profile.getElements()) {
                        if (element.isInDrawer() && !drawerExpanded) continue;
                        if (touchpadView != null && disableTouchpadTapClick
                                && element.getBindingAt(0) == Binding.MOUSE_LEFT_BUTTON) {
                            touchpadView.setPointerButtonLeftEnabled(false);
                        }
                        // Give visible buttons and other controls strict priority over background
                        // zones (left dynamic stick & right-half invisible swipe camera), choosing
                        // nearest center when touch halos overlap.
                        if (!element.isBackgroundZone()
                                && !element.isFingerDown()
                                && element.containsPoint(x, y)) {
                            float d = element.distanceSquaredToCenter(x, y);
                            if (d < bestDistSq) {
                                bestDistSq = d;
                                bestTarget = element;
                            }
                        }
                    }

                    if (bestTarget != null && bestTarget.handleTouchDown(pointerId, x, y)) {
                        handled = true;
                        if (bestTarget.isUtilityTier() || bestTarget.isInDrawer()) {
                            wakeUtilityFromIdleFade();
                        }
                        if (bestTarget.isSlideEligibleButton()) {
                            slideActivePointers.put(pointerId, bestTarget);
                            triggerTickHaptic();
                        } else {
                            triggerClickHaptic();
                        }
                    }

                    // Stage 2: Dedicated expanded hotzone for fixed sticks and D-pads so
                    // slight thumb misses around the rim engage the directional control instead
                    // of leaking into the underlying touchpad/camera.
                    if (!handled) {
                        ControlElement bestHotzone = null;
                        float bestHotzoneDistSq = Float.MAX_VALUE;
                        for (ControlElement element : profile.getElements()) {
                            if (element.isInDrawer() && !drawerExpanded) continue;
                            if (element.isFixedDirectionalControl()
                                    && !element.isFingerDown()
                                    && element.containsExpandedHotzone(x, y)) {
                                float d = element.distanceSquaredToCenter(x, y);
                                if (d < bestHotzoneDistSq) {
                                    bestHotzoneDistSq = d;
                                    bestHotzone = element;
                                }
                            }
                        }
                        if (bestHotzone != null && bestHotzone.handleTouchDownFromHotzone(pointerId, x, y)) {
                            handled = true;
                            triggerTickHaptic();
                        }
                    }

                    if (!handled) {
                        for (ControlElement element : profile.getElements()) {
                            if (element.isInDrawer() && !drawerExpanded) continue;
                            if (element.isBackgroundZone() &&
                                    element.handleTouchDown(pointerId, x, y)) {
                                handled = true;
                                if (element.getType() == ControlElement.Type.DYNAMIC_STICK) {
                                    triggerTickHaptic();
                                }
                                break;
                            }
                        }
                    }
                    syncTouchpadScrollSuppression();
                    if (!handled && touchpadView != null) touchpadView.onTouchEvent(event);
                    break;
                }
                case MotionEvent.ACTION_MOVE: {
                    boolean forwardMoveToTouchpad = false;
                    for (int i = 0, count = event.getPointerCount(); i < count; i++) {
                        float x = event.getX(i);
                        float y = event.getY(i);
                        int pid = event.getPointerId(i);

                        if (pid == drawerTogglePointerId) {
                            continue;
                        }

                        boolean pointerHandled = false;
                        ControlElement slideOrigin = slideActivePointers.get(pid);
                        if (slideOrigin != null) {
                            pointerHandled = true;
                            if (slideAcrossEnabled) {
                                ControlElement nextBtn = null;
                                float bestDistSq = Float.MAX_VALUE;
                                for (ControlElement candidate : profile.getElements()) {
                                    if (candidate.isInDrawer() && !drawerExpanded) continue;
                                    if (!candidate.isSlideEligibleButton()) continue;
                                    if (candidate != slideOrigin && candidate.isFingerDown()) continue;
                                    if (candidate.containsPoint(x, y)) {
                                        float d = candidate.distanceSquaredToCenter(x, y);
                                        if (d < bestDistSq) {
                                            bestDistSq = d;
                                            nextBtn = candidate;
                                        }
                                    }
                                }
                                if (nextBtn != null && nextBtn != slideOrigin) {
                                    slideOrigin.handleTouchUp(pid);
                                    if (nextBtn.handleTouchDown(pid, x, y)) {
                                        slideActivePointers.put(pid, nextBtn);
                                        if (nextBtn.isUtilityTier() || nextBtn.isInDrawer()) {
                                            wakeUtilityFromIdleFade();
                                        }
                                        triggerTickHaptic();
                                    } else {
                                        slideActivePointers.remove(pid);
                                    }
                                }
                            }
                        } else {
                            for (ControlElement element : profile.getElements()) {
                                if (element.handleTouchMove(pid, x, y)) pointerHandled = true;
                            }
                        }
                        if (!pointerHandled) forwardMoveToTouchpad = true;
                    }
                    syncTouchpadScrollSuppression();
                    if (forwardMoveToTouchpad && touchpadView != null) touchpadView.onTouchEvent(event);
                    break;
                }
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_POINTER_UP:
                    if (pointerId == drawerTogglePointerId) {
                        drawerTogglePointerId = -1;
                        handled = true;
                        if (!drawerExpanded && utilityFadeTarget > PrismControlsConfig.UTILITY_IDLE_FADE_MIN_MULTIPLIER) {
                            scheduleUtilityIdleFade();
                        }
                        syncTouchpadScrollSuppression();
                        break;
                    }
                    slideActivePointers.remove(pointerId);
                    boolean releasedUtility = false;
                    for (ControlElement element : profile.getElements()) {
                        boolean wasUtility = element.getCurrentPointerId() == pointerId
                                && (element.isUtilityTier() || element.isInDrawer());
                        if (element.handleTouchUp(pointerId)) {
                            handled = true;
                            if (wasUtility) releasedUtility = true;
                        }
                    }
                    if (releasedUtility && !drawerExpanded && !hasActiveUtilityTouch()) {
                        scheduleUtilityIdleFade();
                    }
                    syncTouchpadScrollSuppression();
                    if (!handled && touchpadView != null) touchpadView.onTouchEvent(event);
                    break;
                case MotionEvent.ACTION_CANCEL:
                    drawerTogglePointerId = -1;
                    slideActivePointers.clear();
                    for (int i = 0; i < event.getPointerCount(); i++) {
                        int cancelledPointerId = event.getPointerId(i);
                        for (ControlElement element : profile.getElements()) element.handleTouchUp(cancelledPointerId);
                    }
                    if (!drawerExpanded && utilityFadeTarget > PrismControlsConfig.UTILITY_IDLE_FADE_MIN_MULTIPLIER) {
                        scheduleUtilityIdleFade();
                    }
                    syncTouchpadScrollSuppression();
                    if (touchpadView != null) touchpadView.onTouchEvent(event);
                    break;
            }
        }
        return true;
    }

    private boolean hasAnyActiveControlTouch() {
        if (drawerTogglePointerId != -1 || slideActivePointers.size() > 0) return true;
        if (profile == null) return false;
        for (ControlElement element : profile.getElements()) {
            if (element.isFingerDown()) return true;
        }
        return false;
    }

    private void syncTouchpadScrollSuppression() {
        if (touchpadView != null) {
            touchpadView.setSuppressTwoFingerScroll(hasAnyActiveControlTouch());
        }
    }





    private void updateTouchscreenTimeout(MotionEvent event) {
        if (!AUTO_HIDE_CONTROLS || timeoutHandler == null || hideControlsRunnable == null) return;

        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                activeTouchPointerCount = 1;
                timeoutHandler.removeCallbacks(hideControlsRunnable);
                break;
            case MotionEvent.ACTION_POINTER_DOWN:
                activeTouchPointerCount = event.getPointerCount();
                timeoutHandler.removeCallbacks(hideControlsRunnable);
                break;
            case MotionEvent.ACTION_MOVE:
                if (activeTouchPointerCount > 0) {
                    timeoutHandler.removeCallbacks(hideControlsRunnable);
                }
                break;
            case MotionEvent.ACTION_POINTER_UP:
                activeTouchPointerCount = Math.max(0, event.getPointerCount() - 1);
                if (activeTouchPointerCount > 0) {
                    timeoutHandler.removeCallbacks(hideControlsRunnable);
                }
                else {
                    scheduleTouchscreenTimeout();
                }
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                activeTouchPointerCount = 0;
                scheduleTouchscreenTimeout();
                break;
        }
    }

    private void scheduleTouchscreenTimeout() {
        if (!AUTO_HIDE_CONTROLS) {
            if (timeoutHandler != null && hideControlsRunnable != null) {
                timeoutHandler.removeCallbacks(hideControlsRunnable);
            }
            return;
        }
        if (timeoutHandler == null || hideControlsRunnable == null) return;
        timeoutHandler.removeCallbacks(hideControlsRunnable);
        timeoutHandler.postDelayed(hideControlsRunnable, 5000);
    }

    public boolean onKeyEvent(KeyEvent event) {
        if (!ExternalController.isControllerKeyEvent(event)) return false;
        if (profile != null && event.getRepeatCount() == 0) {
            ExternalController controller = profile.getController(event.getDeviceId());
            
            if (controller != null) {
                ExternalControllerBinding controllerBinding = controller.getControllerBinding(event.getKeyCode());
                Binding binding = controllerBinding != null ? controllerBinding.getBinding() : null;

                if (binding != null && binding != Binding.NONE) {
                    int action = event.getAction();

                    if (action == KeyEvent.ACTION_DOWN) {
                        handleInputEvent(controller, binding, true);
                    }
                    else if (action == KeyEvent.ACTION_UP) {
                        handleInputEvent(controller, binding, false);
                    }
                    return true;
                }
            }
        }
        return false;
    }

    public void handleInputEvent(Binding binding, boolean isActionDown) {
        handleInputEvent(null, binding, isActionDown, 0);
    }

    public void handleInputEvent(ExternalController controller, Binding binding, boolean isActionDown) {
        handleInputEvent(controller, binding, isActionDown, 0);
    }

    /**
     * Handle stick input with proper 2D axis management.
     * Use this for analog sticks to avoid per-direction axis conflicts.
     */
    public void handleStickInput(Binding firstBinding, float deltaX, float deltaY) {
        if (!firstBinding.isGamepad() || profile == null) return;

        GamepadState state = profile.getGamepadState();
        WinHandler winHandler = inputSink != null ? inputSink.getWinHandler() : null;

        boolean isLeftStick = firstBinding == Binding.GAMEPAD_LEFT_THUMB_UP ||
                              firstBinding == Binding.GAMEPAD_LEFT_THUMB_DOWN ||
                              firstBinding == Binding.GAMEPAD_LEFT_THUMB_LEFT ||
                              firstBinding == Binding.GAMEPAD_LEFT_THUMB_RIGHT;

        boolean changed;
        if (isLeftStick) {
            changed = Float.compare(state.thumbLX, deltaX) != 0 ||
                      Float.compare(state.thumbLY, deltaY) != 0;
            state.thumbLX = deltaX;
            state.thumbLY = deltaY;
        } else {
            changed = Float.compare(state.thumbRX, deltaX) != 0 ||
                      Float.compare(state.thumbRY, deltaY) != 0;
            state.thumbRX = deltaX;
            state.thumbRY = deltaY;
        }

        if (changed && winHandler != null) {
            winHandler.sendGamepadState();
        }
    }

    public void handleDPadInput(boolean up, boolean right, boolean down, boolean left) {
        if (profile == null) return;
        updateVirtualGamepadDirection(Binding.GAMEPAD_DPAD_UP, up);
        updateVirtualGamepadDirection(Binding.GAMEPAD_DPAD_RIGHT, right);
        updateVirtualGamepadDirection(Binding.GAMEPAD_DPAD_DOWN, down);
        updateVirtualGamepadDirection(Binding.GAMEPAD_DPAD_LEFT, left);
    }

    private void updateVirtualGamepadDirection(Binding binding, boolean pressed) {
        VirtualGamepadPressState state = virtualGamepadPressStates.get(binding);
        int heldCount = state != null ? state.pressCount : 0;
        if (pressed) {
            if (heldCount > 0) return;
            if (!prepareVirtualGamepadEvent(binding, true)) return;
            handleInputEventNow(null, binding, true, 0f, true);
        } else {
            if (heldCount <= 0) return;
            if (!prepareVirtualGamepadEvent(binding, false)) return;
            handleInputEventNow(null, binding, false, 0f, true);
        }
    }

    private boolean prepareVirtualGamepadEvent(Binding binding, boolean isActionDown) {
        VirtualGamepadPressState state = virtualGamepadPressStates.get(binding);
        if (isActionDown) {
            if (state == null) {
                state = new VirtualGamepadPressState();
                virtualGamepadPressStates.put(binding, state);
            }
            if (state.pendingRelease != null) {
                removeCallbacksOnMain(state.pendingRelease);
                state.pendingRelease = null;
            }
            if (state.pressCount == 0) state.firstDownUptimeMs = SystemClock.uptimeMillis();
            state.pressCount++;
            return state.pressCount == 1;
        }

        if (state == null) return true;
        if (state.pressCount > 1) {
            state.pressCount--;
            return false;
        }
        if (state.pressCount <= 0) return false;

        state.pressCount = 0;
        long elapsed = SystemClock.uptimeMillis() - state.firstDownUptimeMs;
        long remaining = VIRTUAL_GAMEPAD_MIN_PULSE_MS - elapsed;
        if (remaining <= 0) {
            if (state.pendingRelease != null) {
                removeCallbacksOnMain(state.pendingRelease);
                state.pendingRelease = null;
            }
            virtualGamepadPressStates.remove(binding);
            return true;
        }

        final VirtualGamepadPressState pendingState = state;
        Runnable release = () -> {
            if (virtualGamepadPressStates.get(binding) != pendingState) return;
            virtualGamepadPressStates.remove(binding);
            pendingState.pressCount = 0;
            pendingState.pendingRelease = null;
            handleInputEventNow(null, binding, false, 0f, true);
        };
        state.pendingRelease = release;
        postDelayedOnMain(release, remaining);
        return false;
    }

    private void flushPendingVirtualGamepadReleases() {
        if (virtualGamepadPressStates.isEmpty()) return;
        List<Map.Entry<Binding, VirtualGamepadPressState>> entries =
                new ArrayList<>(virtualGamepadPressStates.entrySet());
        virtualGamepadPressStates.clear();
        for (Map.Entry<Binding, VirtualGamepadPressState> entry : entries) {
            VirtualGamepadPressState state = entry.getValue();
            if (state.pendingRelease != null) {
                removeCallbacksOnMain(state.pendingRelease);
                state.pendingRelease = null;
            }
            state.pressCount = 0;
            handleInputEventNow(null, entry.getKey(), false, 0f, true);
        }
    }

    public void handleInputEvent(Binding binding, boolean isActionDown, float offset) {
        handleInputEvent(null, binding, isActionDown, offset);
    }

    public void handleInputEvent(ExternalController controller, Binding binding, boolean isActionDown, float offset) {
        handleInputEvent(controller, binding, isActionDown, offset, true);
    }

    public void handleInputEvent(ExternalController controller, Binding binding, boolean isActionDown, float offset, boolean sendUpdate) {
        if (controller == null && sendUpdate && binding != null && binding.isGamepad()) {
            if (!prepareVirtualGamepadEvent(binding, isActionDown)) return;
        }
        handleInputEventNow(controller, binding, isActionDown, offset, sendUpdate);
    }

    private void handleInputEventNow(ExternalController controller, Binding binding, boolean isActionDown, float offset, boolean sendUpdate) {
        if (binding == null || binding == Binding.NONE) return;

        WinHandler winHandler = inputSink != null ? inputSink.getWinHandler() : null;
        if (binding.isGamepad()) {
            if (profile == null && controller == null) return;

            GamepadState state = (controller != null) ? controller.remappedState : profile.getGamepadState();
            boolean stateChanged = false;

            int buttonIdx = binding.ordinal() - Binding.GAMEPAD_BUTTON_A.ordinal();
            if (buttonIdx <= ExternalController.IDX_BUTTON_R2) {
                if (buttonIdx == ExternalController.IDX_BUTTON_L2) {
                    float value = isActionDown ? (offset != 0 ? offset : 1.0f) : 0f;
                    stateChanged = Float.compare(state.triggerL, value) != 0;
                    state.triggerL = value;
                }
                else if (buttonIdx == ExternalController.IDX_BUTTON_R2) {
                    float value = isActionDown ? (offset != 0 ? offset : 1.0f) : 0f;
                    stateChanged = Float.compare(state.triggerR, value) != 0;
                    state.triggerR = value;
                }
                else {
                    stateChanged = state.isPressed(buttonIdx) != isActionDown;
                    if (stateChanged) state.setPressed(buttonIdx, isActionDown);
                }
            }
            else if (binding == Binding.GAMEPAD_LEFT_THUMB_UP || binding == Binding.GAMEPAD_LEFT_THUMB_DOWN) {
                float val = (isActionDown && offset == 0) ? 1.0f : Math.abs(offset);
                float value = isActionDown ? (binding == Binding.GAMEPAD_LEFT_THUMB_UP ? -val : val) : 0;
                stateChanged = Float.compare(state.thumbLY, value) != 0;
                state.thumbLY = value;
            }
            else if (binding == Binding.GAMEPAD_LEFT_THUMB_LEFT || binding == Binding.GAMEPAD_LEFT_THUMB_RIGHT) {
                float val = (isActionDown && offset == 0) ? 1.0f : Math.abs(offset);
                float value = isActionDown ? (binding == Binding.GAMEPAD_LEFT_THUMB_LEFT ? -val : val) : 0;
                stateChanged = Float.compare(state.thumbLX, value) != 0;
                state.thumbLX = value;
            }
            else if (binding == Binding.GAMEPAD_RIGHT_THUMB_UP || binding == Binding.GAMEPAD_RIGHT_THUMB_DOWN) {
                float val = (isActionDown && offset == 0) ? 1.0f : Math.abs(offset);
                float value = isActionDown ? (binding == Binding.GAMEPAD_RIGHT_THUMB_UP ? -val : val) : 0;
                stateChanged = Float.compare(state.thumbRY, value) != 0;
                state.thumbRY = value;
            }
            else if (binding == Binding.GAMEPAD_RIGHT_THUMB_LEFT || binding == Binding.GAMEPAD_RIGHT_THUMB_RIGHT) {
                float val = (isActionDown && offset == 0) ? 1.0f : Math.abs(offset);
                float value = isActionDown ? (binding == Binding.GAMEPAD_RIGHT_THUMB_LEFT ? -val : val) : 0;
                stateChanged = Float.compare(state.thumbRX, value) != 0;
                state.thumbRX = value;
            }
            else if (binding == Binding.GAMEPAD_DPAD_UP || binding == Binding.GAMEPAD_DPAD_RIGHT ||
                     binding == Binding.GAMEPAD_DPAD_DOWN || binding == Binding.GAMEPAD_DPAD_LEFT) {
                int dpadIndex = binding.ordinal() - Binding.GAMEPAD_DPAD_UP.ordinal();
                stateChanged = state.dpad[dpadIndex] != isActionDown;
                state.dpad[dpadIndex] = isActionDown;
            }

            if (winHandler != null && sendUpdate && stateChanged) {
                if (controller != null)
                    winHandler.sendGamepadState(controller);
                else
                    winHandler.sendGamepadState();
            }
        }
        else {
            if (binding == Binding.MOUSE_MOVE_LEFT || binding == Binding.MOUSE_MOVE_RIGHT) {
                float magnitude = offset != 0 ? Math.abs(offset) : 1.0f;
                mouseMoveOffset.x = isActionDown ? (binding == Binding.MOUSE_MOVE_LEFT ? -magnitude : magnitude) : 0;
                updateMouseMoveTimer();
            }
            else if (binding == Binding.MOUSE_MOVE_DOWN || binding == Binding.MOUSE_MOVE_UP) {
                float magnitude = offset != 0 ? Math.abs(offset) : 1.0f;
                mouseMoveOffset.y = isActionDown ? (binding == Binding.MOUSE_MOVE_UP ? -magnitude : magnitude) : 0;
                updateMouseMoveTimer();
            }
            else {
                if (inputSink == null) return;
                PointerButton pointerButton = binding.getPointerButton();
                if (isActionDown) {
                    if (pointerButton != null) {
                        if (inputSink.isRelativeMouseMovement()) {
                            int wheelDelta = pointerButton == PointerButton.BUTTON_SCROLL_UP ? MOUSE_WHEEL_DELTA : (pointerButton == PointerButton.BUTTON_SCROLL_DOWN ? -MOUSE_WHEEL_DELTA : 0);
                            if (winHandler != null) winHandler.mouseEvent(MouseEventFlags.getFlagFor(pointerButton, true), 0, 0, wheelDelta);
                        } else {
                            inputSink.injectPointerButtonPress(pointerButton);
                        }
                    }
                    else inputSink.injectKeyPress(binding.keycode);
                }
                else {
                    if (pointerButton != null) {
                        if (inputSink.isRelativeMouseMovement()) {
                            if (winHandler != null) winHandler.mouseEvent(MouseEventFlags.getFlagFor(pointerButton, false), 0, 0, 0);
                        } else {
                            inputSink.injectPointerButtonRelease(pointerButton);
                        }
                    }
                    else inputSink.injectKeyRelease(binding.keycode);
                }
            }
        }
    }

    public void invalidateIconCache() {
        icons.clear();
    }

    public Bitmap getIcon(byte id) {
        if (id < 0) return null;
        Bitmap cached = icons.get(id);
        if (cached == null) {
            File overrideFile = new File(
                android.os.Environment.getExternalStorageDirectory(),
                "winlator/custom_icons/override_" + id + ".png"
            );
            if (overrideFile.exists()) {
                cached = BitmapFactory.decodeFile(overrideFile.getAbsolutePath());
                if (cached != null) {
                    android.util.Log.i("Icons", "Using custom override for built-in icon " + id);
                    icons.put(id, cached);
                    return cached;
                }
            }
            Context context = getContext();
            try (InputStream is = context.getAssets().open("inputcontrols/icons/"+id+".png")) {
                cached = BitmapFactory.decodeStream(is);
                if (cached != null) icons.put(id, cached);
                else android.util.Log.w("Icons", "Built-in icon " + id + " decoded as null");
            }
            catch (IOException e) {
                android.util.Log.w("Icons", "Built-in icon " + id + " not in assets: " + e.getMessage());
            }
        }
        return cached;
    }
}

