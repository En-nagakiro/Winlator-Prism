package com.winlator.cmod.widget;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Handler;
import android.os.SystemClock;
import android.util.Log;
import android.view.HapticFeedbackConstants;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.PointerIcon;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.widget.FrameLayout;

import androidx.annotation.Nullable;
import androidx.preference.PreferenceManager;

import com.winlator.cmod.R;
import com.winlator.cmod.core.AppUtils;
import com.winlator.cmod.display.AndroidDisplayInputSink;
import com.winlator.cmod.display.PointerButton;
import com.winlator.cmod.inputcontrols.PrismControlsConfig;
import com.winlator.cmod.inputcontrols.PrismTouchConfig;
import com.winlator.cmod.math.Mathf;
import com.winlator.cmod.math.XForm;
import com.winlator.cmod.renderer.ViewTransformation;
import com.winlator.cmod.winhandler.MouseEventFlags;
import com.winlator.cmod.winhandler.WinHandler;

public class TouchpadView extends View {
    private static final byte MAX_FINGERS = 4;
    private static final short MAX_TWO_FINGERS_SCROLL_DISTANCE = 350;
    public static final byte MAX_TAP_TRAVEL_DISTANCE = 10;
    public static final short MAX_TAP_MILLISECONDS = 200;
    public static final float CURSOR_ACCELERATION = 1.25f;
    public static final byte CURSOR_ACCELERATION_THRESHOLD = 6;

    // Prism Native Direct-Touch constants
    private static final long LONG_PRESS_RIGHT_CLICK_MS = 400L;
    private static final long LONG_PRESS_RING_DELAY_MS = 120L;
    private static final long TWO_FINGER_TAP_MAX_MS = 340L;
    private static final long CLICK_PULSE_MS = 32L;
    private static final long RIPPLE_DURATION_MS = 210L;
    private static final int UPDATE_FORM_DELAYED_TIME = 50;

    private static final int DIRECT_IDLE = 0;
    private static final int DIRECT_PENDING = 1;
    private static final int DIRECT_DRAGGING = 2;
    private static final int DIRECT_TWO_FINGER = 3;
    private static final int DIRECT_LONG_PRESS_FIRED = 4;
    private static final int DIRECT_FOUR_FINGER = 5;

    private final Finger[] fingers = new Finger[MAX_FINGERS];
    private byte numFingers = 0;
    private float sensitivity = 1.0f;
    private boolean pointerButtonLeftEnabled = true;
    private boolean pointerButtonRightEnabled = true;
    private Finger fingerPointerButtonLeft;
    private Finger fingerPointerButtonRight;
    private float scrollAccumY = 0;
    private boolean scrolling = false;
    private boolean suppressTwoFingerScroll = false;
    private final AndroidDisplayInputSink inputSink;
    private Runnable fourFingersTapCallback;
    private final float[] xform = XForm.getInstance();
    private boolean simTouchScreen = false;
    private boolean mouseEnabled = true;

    private final float density;
    private final float directDragSlopPx;
    private final float directScrollStepPx;

    // Direct-touch state machine
    private int directState = DIRECT_IDLE;
    private int directPrimaryPointerId = MotionEvent.INVALID_POINTER_ID;
    private int directSecondaryPointerId = MotionEvent.INVALID_POINTER_ID;
    private float directDownRawX;
    private float directDownRawY;
    private int directDownX;
    private int directDownY;
    private long directDownTimeMs;
    private long directTwoFingerDownMs;
    private float directTwoFingerLastMidY;
    private float directTwoFingerScrollAccumPx;
    private boolean directTwoFingerScrolled;
    @Nullable private PointerButton directHeldButton = null;
    private boolean directRightClickMode = false;
    private boolean longPressRightClickEnabled = true;
    private boolean touchRippleEnabled = true;
    private boolean hapticsEnabled = true;

    // Lightweight visual feedback state
    private float rippleX;
    private float rippleY;
    private long rippleStartMs = -1L;
    private boolean rippleIsRightClick = false;
    private boolean showLongPressRing = false;
    private final Paint ripplePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ringTrackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ringArcPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF ringBounds = new RectF();

    private final int[] clampedTmp = new int[2];
    private final int[] touchpadScreenLoc = new int[2];
    private final int[] rendererScreenLoc = new int[2];

    private Handler timeoutHandler;
    private Runnable hideControlsRunnable;
    private SharedPreferences preferences;
    @Nullable private PrismImeBridgeView imeBridgeView;

    private final Runnable longPressRunnable = new Runnable() {
        @Override
        public void run() {
            if (!simTouchScreen || directState != DIRECT_PENDING) return;
            showLongPressRing = false;
            if (directRightClickMode) {
                // Stationary hold in right-click mode becomes continuous right-press
                directState = DIRECT_DRAGGING;
                inputSink.injectPointerWarp(directDownX, directDownY);
                if (pointerButtonRightEnabled) {
                    inputSink.injectPointerButtonPress(PointerButton.BUTTON_RIGHT);
                    directHeldButton = PointerButton.BUTTON_RIGHT;
                }
            } else if (longPressRightClickEnabled) {
                directState = DIRECT_LONG_PRESS_FIRED;
                performDirectHaptic();
                spawnRipple(directDownRawX, directDownRawY, true);
                fireDirectRightClick(directDownX, directDownY);
            } else {
                // Stationary hold becomes continuous left-press when long-press right-click is off
                directState = DIRECT_DRAGGING;
                inputSink.injectPointerWarp(directDownX, directDownY);
                if (pointerButtonLeftEnabled) {
                    inputSink.injectPointerButtonPress(PointerButton.BUTTON_LEFT);
                    directHeldButton = PointerButton.BUTTON_LEFT;
                }
            }
            invalidate();
        }
    };

    private final Runnable startLongPressRingRunnable = new Runnable() {
        @Override
        public void run() {
            if (simTouchScreen && directState == DIRECT_PENDING && longPressRightClickEnabled && !directRightClickMode) {
                showLongPressRing = true;
                postInvalidateOnAnimation();
            }
        }
    };

    @SuppressLint("ResourceType")
    public TouchpadView(Context context, AndroidDisplayInputSink inputSink, Handler timeoutHandler, Runnable hideControlsRunnable) {
        super(context);
        this.inputSink = inputSink;
        this.timeoutHandler = timeoutHandler;
        this.hideControlsRunnable = hideControlsRunnable;
        this.density = context.getResources().getDisplayMetrics().density;
        this.directDragSlopPx = Math.max(ViewConfiguration.get(context).getScaledTouchSlop(), 11f * density);
        this.directScrollStepPx = 18f * density;

        setLayoutParams(new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setBackground(createTransparentBg());
        setClickable(true);
        setFocusable(true);
        setFocusableInTouchMode(false);
        setWillNotDraw(false);
        setPointerIcon(PointerIcon.load(getResources(), R.drawable.hidden_pointer_arrow));
        updateTransformNow();
        this.preferences = PreferenceManager.getDefaultSharedPreferences(context);
        refreshPrismTouchPreferences();

        ripplePaint.setStyle(Paint.Style.STROKE);
        ripplePaint.setStrokeWidth(2.0f * density);

        ringTrackPaint.setStyle(Paint.Style.STROKE);
        ringTrackPaint.setStrokeWidth(2.4f * density);
        ringTrackPaint.setColor(Color.argb(65, 255, 255, 255));

        ringArcPaint.setStyle(Paint.Style.STROKE);
        ringArcPaint.setStrokeWidth(2.8f * density);
        ringArcPaint.setStrokeCap(Paint.Cap.ROUND);
        ringArcPaint.setColor(Color.rgb(212, 186, 139));

        setOnGenericMotionListener((v, event) -> {
            if (event.getToolType(0) == MotionEvent.TOOL_TYPE_STYLUS) {
                return handleStylusHoverEvent(event);
            }
            return false;
        });
    }

    public void refreshPrismTouchPreferences() {
        if (preferences == null) return;
        longPressRightClickEnabled = PrismTouchConfig.isLongPressRightClickEnabled(preferences);
        touchRippleEnabled = PrismTouchConfig.isTouchRippleEnabled(preferences);
        hapticsEnabled = PrismControlsConfig.isHapticsEnabled(preferences);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        updateTransformNow();
    }

    public void updateTransformNow() {
        XServerRendererView rendererView = inputSink.getRendererView();
        int outerW;
        int outerH;
        if (rendererView != null && rendererView.getWidth() > 0 && rendererView.getHeight() > 0) {
            outerW = rendererView.getWidth();
            outerH = rendererView.getHeight();
        } else if (getWidth() > 0 && getHeight() > 0) {
            outerW = getWidth();
            outerH = getHeight();
        } else {
            outerW = AppUtils.getScreenWidth();
            outerH = AppUtils.getScreenHeight();
        }
        updateXform(outerW, outerH, inputSink.getScreenInfo().width, inputSink.getScreenInfo().height);
    }

    private void updateXform(int outerWidth, int outerHeight, int innerWidth, int innerHeight) {
        if (outerWidth <= 0 || outerHeight <= 0 || innerWidth <= 0 || innerHeight <= 0) return;
        ViewTransformation viewTransformation = new ViewTransformation();
        viewTransformation.update(outerWidth, outerHeight, innerWidth, innerHeight);

        float invAspect = 1.0f / viewTransformation.aspect;
        if (inputSink.getRendererView() == null || !inputSink.getRendererView().isFullscreen()) {
            XForm.makeTranslation(xform, -viewTransformation.viewOffsetX, -viewTransformation.viewOffsetY);
            XForm.scale(xform, invAspect, invAspect);
        } else {
            XForm.makeScale(xform, (float) innerWidth / outerWidth, (float) innerHeight / outerHeight);
        }
    }

    public static void mapTouchPointToScreen(float rawX, float rawY,
                                             int touchpadOriginX, int touchpadOriginY,
                                             int rendererOriginX, int rendererOriginY,
                                             int surfaceWidth, int surfaceHeight,
                                             int screenWidth, int screenHeight,
                                             boolean fullscreen,
                                             int[] out) {
        float surfaceX = rawX + (touchpadOriginX - rendererOriginX);
        float surfaceY = rawY + (touchpadOriginY - rendererOriginY);
        NativeX11View.mapSurfacePointToScreen(
                surfaceX, surfaceY,
                surfaceWidth, surfaceHeight,
                screenWidth, screenHeight,
                fullscreen, out);
    }

    private void transformAndClamp(float rawX, float rawY, int[] out) {
        XServerRendererView rendererView = inputSink.getRendererView();
        int surfaceW;
        int surfaceH;
        int touchpadOriginX = 0;
        int touchpadOriginY = 0;
        int rendererOriginX = 0;
        int rendererOriginY = 0;
        boolean fullscreen = false;
        if (rendererView != null && rendererView.getWidth() > 0 && rendererView.getHeight() > 0) {
            surfaceW = rendererView.getWidth();
            surfaceH = rendererView.getHeight();
            fullscreen = rendererView.isFullscreen();
            if (getParent() != null && getParent() == rendererView.getParent()) {
                touchpadOriginX = Math.round(getX());
                touchpadOriginY = Math.round(getY());
                rendererOriginX = Math.round(rendererView.getX());
                rendererOriginY = Math.round(rendererView.getY());
            } else {
                getLocationOnScreen(touchpadScreenLoc);
                rendererView.getLocationOnScreen(rendererScreenLoc);
                touchpadOriginX = touchpadScreenLoc[0];
                touchpadOriginY = touchpadScreenLoc[1];
                rendererOriginX = rendererScreenLoc[0];
                rendererOriginY = rendererScreenLoc[1];
            }
        } else {
            surfaceW = getWidth() > 0 ? getWidth() : AppUtils.getScreenWidth();
            surfaceH = getHeight() > 0 ? getHeight() : AppUtils.getScreenHeight();
            if (rendererView != null) fullscreen = rendererView.isFullscreen();
        }
        mapTouchPointToScreen(
                rawX, rawY,
                touchpadOriginX, touchpadOriginY,
                rendererOriginX, rendererOriginY,
                surfaceW, surfaceH,
                inputSink.getScreenInfo().width, inputSink.getScreenInfo().height,
                fullscreen, out);
    }

    private class Finger {
        private int x;
        private int y;
        private final int startX;
        private final int startY;
        private int lastX;
        private int lastY;
        private final long touchTime;

        public Finger(float x, float y) {
            float[] transformedPoint = XForm.transformPoint(xform, x, y);
            this.x = this.startX = this.lastX = (int) transformedPoint[0];
            this.y = this.startY = this.lastY = (int) transformedPoint[1];
            touchTime = System.currentTimeMillis();
        }

        public void update(float x, float y) {
            lastX = this.x;
            lastY = this.y;
            float[] transformedPoint = XForm.transformPoint(xform, x, y);
            this.x = (int) transformedPoint[0];
            this.y = (int) transformedPoint[1];
        }

        private int deltaX() {
            float dx = (x - lastX) * sensitivity;
            if (Math.abs(dx) > CURSOR_ACCELERATION_THRESHOLD) dx *= CURSOR_ACCELERATION;
            return Mathf.roundPoint(dx);
        }

        private int deltaY() {
            float dy = (y - lastY) * sensitivity;
            if (Math.abs(dy) > CURSOR_ACCELERATION_THRESHOLD) dy *= CURSOR_ACCELERATION;
            return Mathf.roundPoint(dy);
        }

        private boolean isTap() {
            return (System.currentTimeMillis() - touchTime) < MAX_TAP_MILLISECONDS && travelDistance() < MAX_TAP_TRAVEL_DISTANCE;
        }

        private float travelDistance() {
            return (float) Math.hypot(x - startX, y - startY);
        }
    }

    public void setImeBridgeView(@Nullable PrismImeBridgeView imeBridgeView) {
        this.imeBridgeView = imeBridgeView;
    }

    @Override
    public boolean onCheckIsTextEditor() {
        return imeBridgeView != null && imeBridgeView.isImeActive();
    }

    @Override
    public InputConnection onCreateInputConnection(EditorInfo outAttrs) {
        if (imeBridgeView != null && imeBridgeView.isImeActive()) {
            return imeBridgeView.onCreateInputConnection(outAttrs);
        }
        return super.onCreateInputConnection(outAttrs);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (!mouseEnabled) return true;
        if (imeBridgeView == null || !imeBridgeView.isImeActive()) {
            requestFocus();
        }
        resetTouchscreenTimeout();

        int toolType = event.getToolType(0);
        if (toolType == MotionEvent.TOOL_TYPE_STYLUS) {
            return handleStylusEvent(event);
        }
        if (simTouchScreen) {
            return handleDirectTouchEvent(event);
        }
        return handleTouchpadEvent(event);
    }

    private void resetTouchscreenTimeout() {
        if (timeoutHandler != null && hideControlsRunnable != null) {
            timeoutHandler.removeCallbacks(hideControlsRunnable);
            timeoutHandler.postDelayed(hideControlsRunnable, 5000);
        }
    }

    private boolean handleDirectTouchEvent(MotionEvent event) {
        if (event.isFromSource(InputDevice.SOURCE_MOUSE)) {
            if (event.getActionMasked() == MotionEvent.ACTION_MOVE) {
                transformAndClamp(event.getX(), event.getY(), clampedTmp);
                inputSink.injectPointerMove(clampedTmp[0], clampedTmp[1]);
            }
            return true;
        }

        int actionMasked = event.getActionMasked();
        int actionIndex = event.getActionIndex();
        int pointerCount = event.getPointerCount();

        switch (actionMasked) {
            case MotionEvent.ACTION_DOWN: {
                cancelDirectTimers();
                releaseDirectHeldButton();
                directPrimaryPointerId = event.getPointerId(0);
                directSecondaryPointerId = MotionEvent.INVALID_POINTER_ID;
                directDownRawX = event.getX(0);
                directDownRawY = event.getY(0);
                transformAndClamp(directDownRawX, directDownRawY, clampedTmp);
                directDownX = clampedTmp[0];
                directDownY = clampedTmp[1];
                directDownTimeMs = SystemClock.uptimeMillis();
                directState = DIRECT_PENDING;

                // Instant cursor hover/warp at 0ms latency
                inputSink.injectPointerWarp(directDownX, directDownY);
                if (longPressRightClickEnabled && !directRightClickMode) {
                    postDelayed(startLongPressRingRunnable, LONG_PRESS_RING_DELAY_MS);
                }
                postDelayed(longPressRunnable, LONG_PRESS_RIGHT_CLICK_MS);
                break;
            }
            case MotionEvent.ACTION_POINTER_DOWN: {
                cancelDirectTimers();
                if (pointerCount >= 4) {
                    releaseDirectHeldButton();
                    directState = DIRECT_FOUR_FINGER;
                    break;
                }
                if (pointerCount == 2 && !suppressTwoFingerScroll
                        && (directState == DIRECT_PENDING || directState == DIRECT_IDLE)) {
                    // Cancel any pending single-finger tap so 2-finger gesture never clicks dialogue
                    directPrimaryPointerId = event.getPointerId(0);
                    directSecondaryPointerId = event.getPointerId(1);
                    directTwoFingerDownMs = SystemClock.uptimeMillis();
                    directTwoFingerLastMidY = (event.getY(0) + event.getY(1)) * 0.5f;
                    directTwoFingerScrollAccumPx = 0f;
                    directTwoFingerScrolled = false;
                    directState = DIRECT_TWO_FINGER;
                } else if (directState == DIRECT_IDLE && (pointerCount == 1 || suppressTwoFingerScroll)) {
                    int pid = event.getPointerId(actionIndex);
                    directPrimaryPointerId = pid;
                    directSecondaryPointerId = MotionEvent.INVALID_POINTER_ID;
                    directDownRawX = event.getX(actionIndex);
                    directDownRawY = event.getY(actionIndex);
                    transformAndClamp(directDownRawX, directDownRawY, clampedTmp);
                    directDownX = clampedTmp[0];
                    directDownY = clampedTmp[1];
                    directDownTimeMs = SystemClock.uptimeMillis();
                    directState = DIRECT_PENDING;
                    inputSink.injectPointerWarp(directDownX, directDownY);
                }
                break;
            }
            case MotionEvent.ACTION_MOVE: {
                if (directState == DIRECT_PENDING) {
                    int idx = event.findPointerIndex(directPrimaryPointerId);
                    if (idx >= 0) {
                        float rx = event.getX(idx);
                        float ry = event.getY(idx);
                        if (Math.hypot(rx - directDownRawX, ry - directDownRawY) > directDragSlopPx) {
                            cancelDirectTimers();
                            directState = DIRECT_DRAGGING;
                            inputSink.injectPointerWarp(directDownX, directDownY);
                            PointerButton dragButton = directRightClickMode
                                    ? PointerButton.BUTTON_RIGHT
                                    : PointerButton.BUTTON_LEFT;
                            boolean dragEnabled = directRightClickMode
                                    ? pointerButtonRightEnabled
                                    : pointerButtonLeftEnabled;
                            if (dragEnabled) {
                                inputSink.injectPointerButtonPress(dragButton);
                                directHeldButton = dragButton;
                            }
                            transformAndClamp(rx, ry, clampedTmp);
                            inputSink.injectPointerMove(clampedTmp[0], clampedTmp[1]);
                        }
                    }
                } else if (directState == DIRECT_DRAGGING) {
                    int idx = event.findPointerIndex(directPrimaryPointerId);
                    if (idx >= 0) {
                        transformAndClamp(event.getX(idx), event.getY(idx), clampedTmp);
                        inputSink.injectPointerMove(clampedTmp[0], clampedTmp[1]);
                    }
                } else if (directState == DIRECT_TWO_FINGER && pointerCount >= 2 && !suppressTwoFingerScroll) {
                    int idx0 = event.findPointerIndex(directPrimaryPointerId);
                    int idx1 = event.findPointerIndex(directSecondaryPointerId);
                    if (idx0 >= 0 && idx1 >= 0) {
                        float midY = (event.getY(idx0) + event.getY(idx1)) * 0.5f;
                        float dy = midY - directTwoFingerLastMidY;
                        directTwoFingerLastMidY = midY;
                        directTwoFingerScrollAccumPx += dy;
                        while (directTwoFingerScrollAccumPx >= directScrollStepPx) {
                            // Swipe down -> scroll up (natural touch / Galgame backlog)
                            fireScrollStep(PointerButton.BUTTON_SCROLL_UP);
                            directTwoFingerScrollAccumPx -= directScrollStepPx;
                            directTwoFingerScrolled = true;
                        }
                        while (directTwoFingerScrollAccumPx <= -directScrollStepPx) {
                            fireScrollStep(PointerButton.BUTTON_SCROLL_DOWN);
                            directTwoFingerScrollAccumPx += directScrollStepPx;
                            directTwoFingerScrolled = true;
                        }
                    }
                }
                break;
            }
            case MotionEvent.ACTION_POINTER_UP: {
                int liftedId = event.getPointerId(actionIndex);
                if (directState == DIRECT_FOUR_FINGER) {
                    if (pointerCount == 4 && fourFingersTapCallback != null) {
                        fourFingersTapCallback.run();
                    }
                    directState = DIRECT_LONG_PRESS_FIRED;
                } else if (directState == DIRECT_TWO_FINGER && !directTwoFingerScrolled && !suppressTwoFingerScroll) {
                    long elapsed = SystemClock.uptimeMillis() - directTwoFingerDownMs;
                    if (elapsed <= TWO_FINGER_TAP_MAX_MS) {
                        performDirectHaptic();
                        spawnRipple(directDownRawX, directDownRawY, true);
                        fireDirectRightClick(directDownX, directDownY);
                        directTwoFingerScrolled = true; // prevent double-fire on final ACTION_UP
                    }
                } else if (directState == DIRECT_PENDING && liftedId == directPrimaryPointerId) {
                    cancelDirectTimers();
                    float upRawX = event.getX(actionIndex);
                    float upRawY = event.getY(actionIndex);
                    transformAndClamp(upRawX, upRawY, clampedTmp);
                    fireDirectPrimaryTap(upRawX, upRawY, clampedTmp[0], clampedTmp[1]);
                    directPrimaryPointerId = MotionEvent.INVALID_POINTER_ID;
                    directState = DIRECT_IDLE;
                } else if (directState == DIRECT_DRAGGING && liftedId == directPrimaryPointerId) {
                    releaseDirectHeldButton();
                    directState = DIRECT_IDLE;
                }
                break;
            }
            case MotionEvent.ACTION_UP: {
                cancelDirectTimers();
                if (directState == DIRECT_PENDING) {
                    int idx = event.findPointerIndex(directPrimaryPointerId);
                    float upRawX = idx >= 0 ? event.getX(idx) : event.getX();
                    float upRawY = idx >= 0 ? event.getY(idx) : event.getY();
                    transformAndClamp(upRawX, upRawY, clampedTmp);
                    fireDirectPrimaryTap(upRawX, upRawY, clampedTmp[0], clampedTmp[1]);
                } else if (directState == DIRECT_DRAGGING) {
                    releaseDirectHeldButton();
                }
                resetDirectState();
                break;
            }
            case MotionEvent.ACTION_CANCEL: {
                cancelDirectTimers();
                releaseDirectHeldButton();
                resetDirectState();
                break;
            }
        }
        return true;
    }

    private void cancelDirectTimers() {
        removeCallbacks(longPressRunnable);
        removeCallbacks(startLongPressRingRunnable);
        if (showLongPressRing) {
            showLongPressRing = false;
            invalidate();
        }
    }

    private void releaseDirectHeldButton() {
        if (directHeldButton != null) {
            PointerButton button = directHeldButton;
            directHeldButton = null;
            inputSink.injectPointerButtonRelease(button);
        }
    }

    private void fireDirectPrimaryTap(float rawX, float rawY, int x, int y) {
        if (directRightClickMode) {
            spawnRipple(rawX, rawY, true);
            fireDirectRightClick(x, y);
        } else {
            spawnRipple(rawX, rawY, false);
            fireDirectLeftTap(x, y);
        }
    }

    private void resetDirectState() {
        directState = DIRECT_IDLE;
        directPrimaryPointerId = MotionEvent.INVALID_POINTER_ID;
        directSecondaryPointerId = MotionEvent.INVALID_POINTER_ID;
        directTwoFingerScrolled = false;
        directTwoFingerScrollAccumPx = 0f;
    }

    private void fireDirectLeftTap(int x, int y) {
        if (!pointerButtonLeftEnabled) return;
        inputSink.injectPointerWarp(x, y);
        inputSink.injectPointerButtonPress(PointerButton.BUTTON_LEFT);
        postDelayed(() -> inputSink.injectPointerButtonRelease(PointerButton.BUTTON_LEFT), CLICK_PULSE_MS);
    }

    private void fireDirectRightClick(int x, int y) {
        if (!pointerButtonRightEnabled) return;
        inputSink.injectPointerWarp(x, y);
        inputSink.injectPointerButtonPress(PointerButton.BUTTON_RIGHT);
        postDelayed(() -> inputSink.injectPointerButtonRelease(PointerButton.BUTTON_RIGHT), CLICK_PULSE_MS);
    }

    private void fireScrollStep(PointerButton button) {
        inputSink.injectPointerButtonPress(button);
        inputSink.injectPointerButtonRelease(button);
    }

    private void performDirectHaptic() {
        if (hapticsEnabled) {
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS,
                    HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING);
        }
    }

    private void spawnRipple(float x, float y, boolean isRightClick) {
        if (!touchRippleEnabled) return;
        rippleX = x;
        rippleY = y;
        rippleIsRightClick = isRightClick;
        rippleStartMs = SystemClock.uptimeMillis();
        postInvalidateOnAnimation();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        boolean keepAnimating = false;
        long now = SystemClock.uptimeMillis();

        if (rippleStartMs >= 0L && touchRippleEnabled) {
            long elapsed = now - rippleStartMs;
            if (elapsed < RIPPLE_DURATION_MS) {
                float t = elapsed / (float) RIPPLE_DURATION_MS;
                float eased = 1f - (1f - t) * (1f - t);
                int alpha = Math.round((1f - t) * (rippleIsRightClick ? 210f : 165f));
                float radius = (rippleIsRightClick ? 10f : 7f) * density + eased * (rippleIsRightClick ? 24f : 18f) * density;
                ripplePaint.setColor(rippleIsRightClick
                        ? Color.argb(alpha, 212, 186, 139)
                        : Color.argb(alpha, 245, 242, 236));
                canvas.drawCircle(rippleX, rippleY, radius, ripplePaint);
                if (rippleIsRightClick) {
                    ripplePaint.setColor(Color.argb(alpha / 2, 212, 186, 139));
                    canvas.drawCircle(rippleX, rippleY, radius * 0.65f, ripplePaint);
                }
                keepAnimating = true;
            } else {
                rippleStartMs = -1L;
            }
        }

        if (showLongPressRing && simTouchScreen && directState == DIRECT_PENDING && longPressRightClickEnabled && !directRightClickMode) {
            long held = now - directDownTimeMs;
            float progress = Math.max(0f, Math.min(1f,
                    (held - LONG_PRESS_RING_DELAY_MS) / (float) (LONG_PRESS_RIGHT_CLICK_MS - LONG_PRESS_RING_DELAY_MS)));
            float radius = 22f * density;
            ringBounds.set(directDownRawX - radius, directDownRawY - radius,
                    directDownRawX + radius, directDownRawY + radius);
            canvas.drawCircle(directDownRawX, directDownRawY, radius, ringTrackPaint);
            canvas.drawArc(ringBounds, -90f, progress * 360f, false, ringArcPaint);
            keepAnimating = true;
        }

        if (keepAnimating) {
            postInvalidateOnAnimation();
        }
    }

    private boolean handleStylusHoverEvent(MotionEvent event) {
        int action = event.getActionMasked();
        switch (action) {
            case MotionEvent.ACTION_HOVER_ENTER:
                Log.d("StylusEvent", "Hover Enter");
                break;
            case MotionEvent.ACTION_HOVER_MOVE:
                transformAndClamp(event.getX(), event.getY(), clampedTmp);
                inputSink.injectPointerMove(clampedTmp[0], clampedTmp[1]);
                break;
            case MotionEvent.ACTION_HOVER_EXIT:
                Log.d("StylusEvent", "Hover Exit");
                break;
            default:
                return false;
        }
        return true;
    }

    private boolean handleStylusEvent(MotionEvent event) {
        int action = event.getActionMasked();
        int buttonState = event.getButtonState();

        switch (action) {
            case MotionEvent.ACTION_DOWN:
                if ((buttonState & MotionEvent.BUTTON_SECONDARY) != 0) {
                    handleStylusRightClick(event);
                } else {
                    handleStylusLeftClick(event);
                }
                break;
            case MotionEvent.ACTION_MOVE:
                handleStylusMove(event);
                break;
            case MotionEvent.ACTION_UP:
                handleStylusUp(event);
                break;
        }
        return true;
    }

    private void handleStylusLeftClick(MotionEvent event) {
        transformAndClamp(event.getX(), event.getY(), clampedTmp);
        inputSink.injectPointerWarp(clampedTmp[0], clampedTmp[1]);
        inputSink.injectPointerButtonPress(PointerButton.BUTTON_LEFT);
    }

    private void handleStylusRightClick(MotionEvent event) {
        transformAndClamp(event.getX(), event.getY(), clampedTmp);
        inputSink.injectPointerWarp(clampedTmp[0], clampedTmp[1]);
        inputSink.injectPointerButtonPress(PointerButton.BUTTON_RIGHT);
    }

    private void handleStylusMove(MotionEvent event) {
        transformAndClamp(event.getX(), event.getY(), clampedTmp);
        inputSink.injectPointerMove(clampedTmp[0], clampedTmp[1]);
    }

    private void handleStylusUp(MotionEvent event) {
        inputSink.injectPointerButtonRelease(PointerButton.BUTTON_LEFT);
        inputSink.injectPointerButtonRelease(PointerButton.BUTTON_RIGHT);
    }

    private boolean handleTouchpadEvent(MotionEvent event) {
        int actionIndex = event.getActionIndex();
        int pointerId = event.getPointerId(actionIndex);
        int actionMasked = event.getActionMasked();
        if (pointerId >= MAX_FINGERS) return true;

        switch (actionMasked) {
            case MotionEvent.ACTION_DOWN:
            case MotionEvent.ACTION_POINTER_DOWN:
                if (event.isFromSource(InputDevice.SOURCE_MOUSE)) return true;
                scrollAccumY = 0;
                scrolling = false;
                fingers[pointerId] = new Finger(event.getX(actionIndex), event.getY(actionIndex));
                numFingers++;
                break;
            case MotionEvent.ACTION_MOVE:
                if (event.isFromSource(InputDevice.SOURCE_MOUSE)) {
                    transformAndClamp(event.getX(), event.getY(), clampedTmp);
                    if (inputSink.isRelativeMouseMovement()) {
                        WinHandler wh = inputSink.getWinHandler();
                        if (wh != null) wh.mouseEvent(MouseEventFlags.MOVE, clampedTmp[0], clampedTmp[1], 0);
                    } else {
                        inputSink.injectPointerMove(clampedTmp[0], clampedTmp[1]);
                    }
                } else {
                    for (byte i = 0; i < MAX_FINGERS; i++) {
                        if (fingers[i] != null) {
                            int pointerIndex = event.findPointerIndex(i);
                            if (pointerIndex >= 0) {
                                fingers[i].update(event.getX(pointerIndex), event.getY(pointerIndex));
                                handleFingerMove(fingers[i]);
                            } else {
                                handleFingerUp(fingers[i]);
                                fingers[i] = null;
                                numFingers--;
                            }
                        }
                    }
                }
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_POINTER_UP:
                if (fingers[pointerId] != null) {
                    fingers[pointerId].update(event.getX(actionIndex), event.getY(actionIndex));
                    handleFingerUp(fingers[pointerId]);
                    fingers[pointerId] = null;
                    numFingers--;
                }
                break;
            case MotionEvent.ACTION_CANCEL:
                for (byte i = 0; i < MAX_FINGERS; i++) fingers[i] = null;
                numFingers = 0;
                break;
        }
        return true;
    }

    private void handleFingerUp(Finger finger1) {
        switch (numFingers) {
            case 1:
                if (finger1.isTap()) pressPointerButtonLeft(finger1);
                break;
            case 2:
                Finger finger2 = findSecondFinger(finger1);
                if (finger2 != null && finger1.isTap()) pressPointerButtonRight(finger1);
                break;
            case 4:
                if (fourFingersTapCallback != null) {
                    for (byte i = 0; i < 4; i++) {
                        if (fingers[i] != null && !fingers[i].isTap()) return;
                    }
                    fourFingersTapCallback.run();
                }
                break;
        }

        releasePointerButtonLeft(finger1);
        releasePointerButtonRight(finger1);
    }

    private void handleFingerMove(Finger finger1) {
        boolean skipPointerMove = false;

        Finger finger2 = numFingers == 2 ? findSecondFinger(finger1) : null;
        if (finger2 != null) {
            final float resolutionScale = 1000.0f / Math.min(inputSink.getScreenInfo().width, inputSink.getScreenInfo().height);
            float currDistance = (float) Math.hypot(finger1.x - finger2.x, finger1.y - finger2.y) * resolutionScale;

            if (!suppressTwoFingerScroll && currDistance < MAX_TWO_FINGERS_SCROLL_DISTANCE) {
                scrollAccumY += ((finger1.y + finger2.y) * 0.5f) - (finger1.lastY + finger2.lastY) * 0.5f;

                if (scrollAccumY < -100) {
                    inputSink.injectPointerButtonPress(PointerButton.BUTTON_SCROLL_DOWN);
                    inputSink.injectPointerButtonRelease(PointerButton.BUTTON_SCROLL_DOWN);
                    scrollAccumY = 0;
                } else if (scrollAccumY > 100) {
                    inputSink.injectPointerButtonPress(PointerButton.BUTTON_SCROLL_UP);
                    inputSink.injectPointerButtonRelease(PointerButton.BUTTON_SCROLL_UP);
                    scrollAccumY = 0;
                }
                scrolling = true;
            } else if (currDistance >= MAX_TWO_FINGERS_SCROLL_DISTANCE && !inputSink.isPointerButtonPressed(PointerButton.BUTTON_LEFT) &&
                    finger2.travelDistance() < MAX_TAP_TRAVEL_DISTANCE) {
                pressPointerButtonLeft(finger1);
                skipPointerMove = true;
            }
        }

        if (!scrolling && numFingers <= 2 && !skipPointerMove) {
            int dx = finger1.deltaX();
            int dy = finger1.deltaY();

            if (inputSink.isRelativeMouseMovement()) {
                WinHandler winHandler = inputSink.getWinHandler();
                if (winHandler != null) winHandler.mouseEvent(MouseEventFlags.MOVE, dx, dy, 0);
            } else {
                inputSink.injectPointerMoveDelta(dx, dy);
            }
        }
    }

    private Finger findSecondFinger(Finger finger) {
        for (byte i = 0; i < MAX_FINGERS; i++) {
            if (fingers[i] != null && fingers[i] != finger) return fingers[i];
        }
        return null;
    }

    private void pressPointerButtonLeft(Finger finger) {
        if (pointerButtonLeftEnabled && !inputSink.isPointerButtonPressed(PointerButton.BUTTON_LEFT)) {
            inputSink.injectPointerButtonPress(PointerButton.BUTTON_LEFT);
            fingerPointerButtonLeft = finger;
        }
    }

    private void pressPointerButtonRight(Finger finger) {
        if (pointerButtonRightEnabled && !inputSink.isPointerButtonPressed(PointerButton.BUTTON_RIGHT)) {
            inputSink.injectPointerButtonPress(PointerButton.BUTTON_RIGHT);
            fingerPointerButtonRight = finger;
        }
    }

    private void releasePointerButtonLeft(final Finger finger) {
        if (pointerButtonLeftEnabled && finger == fingerPointerButtonLeft && inputSink.isPointerButtonPressed(PointerButton.BUTTON_LEFT)) {
            postDelayed(() -> {
                inputSink.injectPointerButtonRelease(PointerButton.BUTTON_LEFT);
                fingerPointerButtonLeft = null;
            }, 30);
        }
    }

    private void releasePointerButtonRight(final Finger finger) {
        if (pointerButtonRightEnabled && finger == fingerPointerButtonRight && inputSink.isPointerButtonPressed(PointerButton.BUTTON_RIGHT)) {
            postDelayed(() -> {
                inputSink.injectPointerButtonRelease(PointerButton.BUTTON_RIGHT);
                fingerPointerButtonRight = null;
            }, 30);
        }
    }

    public void setSensitivity(float sensitivity) {
        this.sensitivity = sensitivity;
    }

    private int lastMouseMoveX;
    private int lastMouseMoveY;

    public void mouseMove(float x, float y, int action) {
        float[] transformedPoint = XForm.transformPoint(xform, x, y);
        int tx = (int) transformedPoint[0];
        int ty = (int) transformedPoint[1];

        switch (action) {
            case MotionEvent.ACTION_DOWN:
                lastMouseMoveX = tx;
                lastMouseMoveY = ty;
                break;
            case MotionEvent.ACTION_MOVE: {
                float dxF = (tx - lastMouseMoveX) * sensitivity;
                if (Math.abs(dxF) > CURSOR_ACCELERATION_THRESHOLD) dxF *= CURSOR_ACCELERATION;
                float dyF = (ty - lastMouseMoveY) * sensitivity;
                if (Math.abs(dyF) > CURSOR_ACCELERATION_THRESHOLD) dyF *= CURSOR_ACCELERATION;
                int dx = Mathf.roundPoint(dxF);
                int dy = Mathf.roundPoint(dyF);
                lastMouseMoveX = tx;
                lastMouseMoveY = ty;

                if (dx != 0 || dy != 0) {
                    if (inputSink.isRelativeMouseMovement()) {
                        WinHandler wh = inputSink.getWinHandler();
                        if (wh != null) wh.mouseEvent(MouseEventFlags.MOVE, dx, dy, 0);
                    } else {
                        inputSink.injectPointerMoveDelta(dx, dy);
                    }
                }
                break;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
            default:
                break;
        }
    }

    public boolean isPointerButtonLeftEnabled() {
        return pointerButtonLeftEnabled;
    }

    public void setPointerButtonLeftEnabled(boolean pointerButtonLeftEnabled) {
        this.pointerButtonLeftEnabled = pointerButtonLeftEnabled;
    }

    public boolean isPointerButtonRightEnabled() {
        return pointerButtonRightEnabled;
    }

    public void setPointerButtonRightEnabled(boolean pointerButtonRightEnabled) {
        this.pointerButtonRightEnabled = pointerButtonRightEnabled;
    }

    public void setFourFingersTapCallback(Runnable fourFingersTapCallback) {
        this.fourFingersTapCallback = fourFingersTapCallback;
    }

    public boolean onExternalMouseEvent(MotionEvent event) {
        boolean handled = false;
        if (event.isFromSource(InputDevice.SOURCE_MOUSE)) {
            int actionButton = event.getActionButton();
            switch (event.getAction()) {
                case MotionEvent.ACTION_BUTTON_PRESS:
                    if (actionButton == MotionEvent.BUTTON_PRIMARY) {
                        if (inputSink.isRelativeMouseMovement()) {
                            WinHandler wh = inputSink.getWinHandler();
                            if (wh != null) wh.mouseEvent(MouseEventFlags.LEFTDOWN, 0, 0, 0);
                        } else
                            inputSink.injectPointerButtonPress(PointerButton.BUTTON_LEFT);
                    } else if (actionButton == MotionEvent.BUTTON_SECONDARY) {
                        if (inputSink.isRelativeMouseMovement()) {
                            WinHandler wh = inputSink.getWinHandler();
                            if (wh != null) wh.mouseEvent(MouseEventFlags.RIGHTDOWN, 0, 0, 0);
                        } else
                            inputSink.injectPointerButtonPress(PointerButton.BUTTON_RIGHT);
                    } else if (actionButton == MotionEvent.BUTTON_TERTIARY) {
                        if (inputSink.isRelativeMouseMovement()) {
                            WinHandler wh = inputSink.getWinHandler();
                            if (wh != null) wh.mouseEvent(MouseEventFlags.MIDDLEDOWN, 0, 0, 0);
                        } else
                            inputSink.injectPointerButtonPress(PointerButton.BUTTON_MIDDLE);
                    }
                    handled = true;
                    break;
                case MotionEvent.ACTION_BUTTON_RELEASE:
                    if (actionButton == MotionEvent.BUTTON_PRIMARY) {
                        if (inputSink.isRelativeMouseMovement()) {
                            WinHandler wh = inputSink.getWinHandler();
                            if (wh != null) wh.mouseEvent(MouseEventFlags.LEFTUP, 0, 0, 0);
                        } else
                            inputSink.injectPointerButtonRelease(PointerButton.BUTTON_LEFT);
                    } else if (actionButton == MotionEvent.BUTTON_SECONDARY) {
                        if (inputSink.isRelativeMouseMovement()) {
                            WinHandler wh = inputSink.getWinHandler();
                            if (wh != null) wh.mouseEvent(MouseEventFlags.RIGHTUP, 0, 0, 0);
                        } else
                            inputSink.injectPointerButtonRelease(PointerButton.BUTTON_RIGHT);
                    } else if (actionButton == MotionEvent.BUTTON_TERTIARY) {
                        if (inputSink.isRelativeMouseMovement()) {
                            WinHandler wh = inputSink.getWinHandler();
                            if (wh != null) wh.mouseEvent(MouseEventFlags.MIDDLEUP, 0, 0, 0);
                        } else
                            inputSink.injectPointerButtonRelease(PointerButton.BUTTON_MIDDLE);
                    }
                    handled = true;
                    break;
                case MotionEvent.ACTION_MOVE:
                case MotionEvent.ACTION_HOVER_MOVE:
                    transformAndClamp(event.getX(), event.getY(), clampedTmp);
                    if (inputSink.isRelativeMouseMovement()) {
                        WinHandler wh = inputSink.getWinHandler();
                        if (wh != null) wh.mouseEvent(MouseEventFlags.MOVE, clampedTmp[0], clampedTmp[1], 0);
                    } else
                        inputSink.injectPointerMove(clampedTmp[0], clampedTmp[1]);
                    handled = true;
                    break;
                case MotionEvent.ACTION_SCROLL:
                    float scrollY = event.getAxisValue(MotionEvent.AXIS_VSCROLL);
                    if (scrollY <= -1.0f) {
                        if (inputSink.isRelativeMouseMovement()) {
                            WinHandler wh = inputSink.getWinHandler();
                            if (wh != null) wh.mouseEvent(MouseEventFlags.WHEEL, 0, 0, (int) scrollY);
                        } else {
                            inputSink.injectPointerButtonPress(PointerButton.BUTTON_SCROLL_DOWN);
                            inputSink.injectPointerButtonRelease(PointerButton.BUTTON_SCROLL_DOWN);
                        }
                    } else if (scrollY >= 1.0f) {
                        if (inputSink.isRelativeMouseMovement()) {
                            WinHandler wh = inputSink.getWinHandler();
                            if (wh != null) wh.mouseEvent(MouseEventFlags.WHEEL, 0, 0, (int) scrollY);
                        } else {
                            inputSink.injectPointerButtonPress(PointerButton.BUTTON_SCROLL_UP);
                            inputSink.injectPointerButtonRelease(PointerButton.BUTTON_SCROLL_UP);
                        }
                    }
                    handled = true;
                    break;
            }
        }
        return handled;
    }

    public float[] computeDeltaPoint(float lastX, float lastY, float x, float y) {
        final float[] result = {0, 0};

        XForm.transformPoint(xform, lastX, lastY, result);
        lastX = result[0];
        lastY = result[1];

        XForm.transformPoint(xform, x, y, result);
        x = result[0];
        y = result[1];

        result[0] = x - lastX;
        result[1] = y - lastY;
        return result;
    }

    private StateListDrawable createTransparentBg() {
        StateListDrawable stateListDrawable = new StateListDrawable();
        ColorDrawable focusedDrawable = new ColorDrawable(Color.TRANSPARENT);
        ColorDrawable defaultDrawable = new ColorDrawable(Color.TRANSPARENT);
        stateListDrawable.addState(new int[]{android.R.attr.state_focused}, focusedDrawable);
        stateListDrawable.addState(new int[]{}, defaultDrawable);
        return stateListDrawable;
    }

    public void setSuppressTwoFingerScroll(boolean suppress) {
        this.suppressTwoFingerScroll = suppress;
        if (suppress) {
            scrollAccumY = 0;
            scrolling = false;
            if (directState == DIRECT_TWO_FINGER) {
                directTwoFingerScrollAccumPx = 0f;
                directTwoFingerScrolled = false;
                directSecondaryPointerId = MotionEvent.INVALID_POINTER_ID;
                directState = DIRECT_IDLE;
            }
        }
    }

    public boolean isSuppressTwoFingerScroll() {
        return suppressTwoFingerScroll;
    }

    public void setSimTouchScreen(boolean simTouchScreen) {
        if (this.simTouchScreen != simTouchScreen) {
            cancelDirectTimers();
            releaseDirectHeldButton();
            resetDirectState();
            if (!simTouchScreen) {
                directRightClickMode = false;
            }
        }
        this.simTouchScreen = simTouchScreen;
        inputSink.setSimulateTouchScreen(this.simTouchScreen);
        updateTransformNow();
    }

    public boolean isSimTouchScreen() {
        return simTouchScreen;
    }

    public void setDirectRightClickMode(boolean enabled) {
        if (this.directRightClickMode != enabled) {
            cancelDirectTimers();
            releaseDirectHeldButton();
            resetDirectState();
            this.directRightClickMode = enabled;
        }
    }

    public boolean isDirectRightClickMode() {
        return directRightClickMode;
    }

    public void toggleFullscreen() {
        updateTransformNow();
        postDelayed(this::updateTransformNow, UPDATE_FORM_DELAYED_TIME);
    }

    public void setMouseEnabled(boolean enabled) {
        this.mouseEnabled = enabled;
    }
}
