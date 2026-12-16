package com.winlator.cmod.widget;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.DisplayCutout;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.Nullable;

import com.winlator.cmod.R;
import com.winlator.cmod.display.DisplayInputSink;
import com.winlator.cmod.display.PointerButton;
import com.winlator.cmod.inputcontrols.PrismControlsConfig;
import com.winlator.cmod.inputcontrols.PrismTouchConfig;
import com.winlator.cmod.ui.theme.WinlatorLegacyTheme;
import com.winlator.cmod.xserver.XKeycode;

import java.util.function.Consumer;

/**
 * Floating magnetic translucent capsule tailored for direct-touch Visual Novels (Galgame),
 * Strategy/SLG, and casual PC games.
 *
 * Upgraded with:
 * - Crisp Canvas-drawn geometric micro-icons (Skip, Right-Click, Scroll-Up, ESC, Keyboard)
 * - Smooth animated magnetic snap to nearest left/right screen edge on finger release
 * - Dual-theme Smoked Charcoal × Champagne Gold & Light Ivory × Champagne Bronze awareness
 * - Auto-dim after idle & 1-tap collapse to an unobtrusive edge diamond
 */
public final class PrismTouchAssistPill extends LinearLayout {
    private static final long IDLE_FADE_DELAY_MS = 3200L;
    private static final long SNAP_DURATION_MS = 240L;
    private static final float ACTIVE_ALPHA = 0.94f;
    private static final float IDLE_ALPHA = 0.36f;

    private static final int GLYPH_HANDLE_COLLAPSED = 0;
    private static final int GLYPH_HANDLE_EXPANDED = 1;
    private static final int GLYPH_SKIP = 2;
    private static final int GLYPH_RCLICK = 3;
    private static final int GLYPH_SCROLL_UP = 4;
    private static final int GLYPH_ESC = 5;
    private static final int GLYPH_KEYBOARD = 6;
    private static final int GLYPH_RCLICK_MODE = 7;

    private final int colorSurface;
    private final int colorBorder;
    private final int colorAccent;
    private final int colorAccentBg;
    private final int colorInkPrimary;
    private final int colorInkMuted;
    private final int colorDivider;

    private final DisplayInputSink inputSink;
    private final Runnable onToggleKeyboard;
    @Nullable private final Consumer<Boolean> onRightClickModeChanged;
    private final SharedPreferences prefs;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final float density;
    private final int touchSlop;

    private final LinearLayout buttonsContainer;
    private final MicroGlyphView collapseHandleGlyph;
    private final FrameLayout collapseHandle;
    private final AssistGlyphButton fastForwardBtn;
    private final AssistGlyphButton rightClickBtn;
    private final AssistGlyphButton rightClickModeBtn;
    private final AssistGlyphButton backlogBtn;
    private final AssistGlyphButton escBtn;
    private final AssistGlyphButton keyboardBtn;

    private boolean collapsed;
    private boolean ctrlLocked = false;
    private boolean rightClickMode = false;
    private boolean positionInitialized = false;

    private float dragStartRawX;
    private float dragStartRawY;
    private float dragStartViewX;
    private float dragStartViewY;
    private boolean dragging = false;
    private AnimatorSet snapAnimator;

    private final Runnable fadeToIdle = () -> {
        if (!ctrlLocked && !rightClickMode && getVisibility() == VISIBLE) {
            animate().alpha(IDLE_ALPHA).setDuration(360L).start();
        }
    };

    public PrismTouchAssistPill(Context context, DisplayInputSink inputSink, Runnable onToggleKeyboard) {
        this(context, inputSink, onToggleKeyboard, null);
    }

    public PrismTouchAssistPill(
            Context context,
            DisplayInputSink inputSink,
            Runnable onToggleKeyboard,
            @Nullable Consumer<Boolean> onRightClickModeChanged
    ) {
        super(context);
        this.inputSink = inputSink;
        this.onToggleKeyboard = onToggleKeyboard;
        this.onRightClickModeChanged = onRightClickModeChanged;
        this.prefs = PrismTouchConfig.prefs(context);
        this.density = context.getResources().getDisplayMetrics().density;
        this.touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        this.collapsed = PrismTouchConfig.isAssistPillCollapsed(prefs);

        boolean light = WinlatorLegacyTheme.isLight(context);
        boolean proTitanium = WinlatorLegacyTheme.isProTitanium(context);
        if (proTitanium && light) {
            colorSurface = Color.argb(236, 255, 255, 255);
            colorBorder = Color.argb(40, 29, 29, 31);
            colorAccent = Color.rgb(29, 29, 31);
            colorAccentBg = Color.argb(28, 29, 29, 31);
            colorInkPrimary = Color.rgb(29, 29, 31);
            colorInkMuted = Color.argb(170, 29, 29, 31);
            colorDivider = Color.argb(28, 29, 29, 31);
        } else if (proTitanium) {
            colorSurface = Color.argb(222, 20, 20, 22);
            colorBorder = Color.argb(46, 255, 255, 255);
            colorAccent = Color.rgb(245, 245, 247);
            colorAccentBg = Color.argb(46, 255, 255, 255);
            colorInkPrimary = Color.rgb(245, 245, 247);
            colorInkMuted = Color.argb(188, 245, 245, 247);
            colorDivider = Color.argb(38, 255, 255, 255);
        } else if (light) {
            colorSurface = Color.argb(232, 252, 251, 248);
            colorBorder = Color.argb(115, 140, 109, 70);
            colorAccent = Color.rgb(140, 109, 70);
            colorAccentBg = Color.argb(42, 140, 109, 70);
            colorInkPrimary = Color.rgb(28, 27, 24);
            colorInkMuted = Color.argb(188, 28, 27, 24);
            colorDivider = Color.argb(38, 28, 27, 24);
        } else {
            colorSurface = Color.argb(220, 20, 19, 16);
            colorBorder = Color.argb(102, 212, 186, 139);
            colorAccent = Color.rgb(212, 186, 139);
            colorAccentBg = Color.argb(72, 212, 186, 139);
            colorInkPrimary = Color.rgb(245, 242, 236);
            colorInkMuted = Color.argb(198, 245, 242, 236);
            colorDivider = Color.argb(46, 255, 255, 255);
        }

        setOrientation(VERTICAL);
        setGravity(Gravity.CENTER_HORIZONTAL);
        int padH = dp(4);
        int padV = dp(5);
        setPadding(padH, padV, padH, padV);
        setElevation(dp(7));
        setAlpha(ACTIVE_ALPHA);

        GradientDrawable pillBg = new GradientDrawable();
        pillBg.setShape(GradientDrawable.RECTANGLE);
        pillBg.setCornerRadius(dp(18));
        pillBg.setColor(colorSurface);
        pillBg.setStroke(Math.max(1, dp(1)), colorBorder);
        setBackground(pillBg);

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        setLayoutParams(lp);

        collapseHandleGlyph = new MicroGlyphView(context, GLYPH_HANDLE_EXPANDED, colorAccent, colorAccent);
        collapseHandle = createHandleView(collapseHandleGlyph);
        addView(collapseHandle);

        buttonsContainer = new LinearLayout(context);
        buttonsContainer.setOrientation(VERTICAL);
        buttonsContainer.setGravity(Gravity.CENTER_HORIZONTAL);
        addView(buttonsContainer);

        fastForwardBtn = new AssistGlyphButton(context, GLYPH_SKIP,
                context.getString(R.string.prism_touch_pill_skip), colorInkPrimary, colorAccent);
        rightClickBtn = new AssistGlyphButton(context, GLYPH_RCLICK,
                context.getString(R.string.prism_touch_pill_rclick), colorInkMuted, colorAccent);
        rightClickModeBtn = new AssistGlyphButton(context, GLYPH_RCLICK_MODE,
                context.getString(R.string.prism_touch_pill_rclick_mode), colorInkMuted, colorAccent);
        rightClickModeBtn.setContentDescription(context.getString(R.string.prism_touch_right_click_mode));
        backlogBtn = new AssistGlyphButton(context, GLYPH_SCROLL_UP,
                context.getString(R.string.prism_touch_pill_backlog), colorInkMuted, colorAccent);
        escBtn = new AssistGlyphButton(context, GLYPH_ESC, "ESC", colorInkMuted, colorAccent);
        keyboardBtn = new AssistGlyphButton(context, GLYPH_KEYBOARD,
                context.getString(R.string.prism_touch_pill_kbd), colorInkMuted, colorAccent);

        buttonsContainer.addView(fastForwardBtn);
        buttonsContainer.addView(createHairlineDivider());
        buttonsContainer.addView(rightClickBtn);
        buttonsContainer.addView(createHairlineDivider());
        buttonsContainer.addView(rightClickModeBtn);
        buttonsContainer.addView(createHairlineDivider());
        buttonsContainer.addView(backlogBtn);
        buttonsContainer.addView(createHairlineDivider());
        buttonsContainer.addView(escBtn);
        buttonsContainer.addView(createHairlineDivider());
        buttonsContainer.addView(keyboardBtn);

        fastForwardBtn.setOnClickListener(v -> {
            wakeUp();
            haptic();
            setCtrlLocked(!ctrlLocked);
        });

        rightClickBtn.setOnClickListener(v -> {
            wakeUp();
            haptic();
            fireRightClick();
        });

        rightClickModeBtn.setOnClickListener(v -> {
            wakeUp();
            haptic();
            setRightClickMode(!rightClickMode);
        });

        backlogBtn.setOnClickListener(v -> {
            wakeUp();
            haptic();
            fireScrollUp();
        });

        escBtn.setOnClickListener(v -> {
            wakeUp();
            haptic();
            fireKeyTap(XKeycode.KEY_ESC);
        });

        keyboardBtn.setOnClickListener(v -> {
            wakeUp();
            haptic();
            if (onToggleKeyboard != null) onToggleKeyboard.run();
        });

        attachDragAndToggle(collapseHandle);
        applyCollapsedVisuals();
        scheduleIdleFade();
    }

    /**
     * Pure magnetic edge-snap calculation: snaps the capsule horizontally to whichever
     * screen edge (left or right) is closer to the capsule's horizontal center.
     */
    public static float computeMagneticSnapX(float currentX, float pillWidth, float parentWidth, float marginPx) {
        return computeMagneticSnapX(currentX, pillWidth, parentWidth, marginPx, marginPx);
    }

    /**
     * Asymmetric cutout-aware magnetic edge-snap calculation: snaps the capsule horizontally
     * to whichever safe screen edge (left or right) is closer to the capsule's center.
     */
    public static float computeMagneticSnapX(
            float currentX,
            float pillWidth,
            float parentWidth,
            float leftMarginPx,
            float rightMarginPx
    ) {
        if (parentWidth <= 0f) return Math.max(leftMarginPx, currentX);
        float maxX = Math.max(leftMarginPx, parentWidth - pillWidth - rightMarginPx);
        float centerX = currentX + pillWidth * 0.5f;
        return centerX < (parentWidth * 0.5f) ? leftMarginPx : maxX;
    }

    private int[] safeEdgeMargins() {
        int base = dp(8);
        int left = base;
        int top = base;
        int right = base;
        int bottom = base;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            WindowInsets insets = getRootWindowInsets();
            DisplayCutout cutout = insets != null ? insets.getDisplayCutout() : null;
            if (cutout != null) {
                left = Math.max(base, cutout.getSafeInsetLeft() + dp(4));
                top = Math.max(base, cutout.getSafeInsetTop() + dp(4));
                right = Math.max(base, cutout.getSafeInsetRight() + dp(4));
                bottom = Math.max(base, cutout.getSafeInsetBottom() + dp(4));
            }
        }
        return new int[] { left, top, right, bottom };
    }

    private void cancelSnapAnimation() {
        if (snapAnimator != null) {
            snapAnimator.cancel();
            snapAnimator = null;
        }
    }

    private FrameLayout createHandleView(MicroGlyphView glyph) {
        FrameLayout box = new FrameLayout(getContext());
        box.setMinimumWidth(dp(38));
        box.setMinimumHeight(dp(26));
        box.setPadding(dp(4), dp(3), dp(4), dp(3));
        box.setClickable(true);
        FrameLayout.LayoutParams glp = new FrameLayout.LayoutParams(dp(18), dp(18), Gravity.CENTER);
        box.addView(glyph, glp);
        return box;
    }

    private View createHairlineDivider() {
        View v = new View(getContext());
        LayoutParams lp = new LayoutParams(dp(24), Math.max(1, (int) (0.7f * density)));
        lp.topMargin = dp(1);
        lp.bottomMargin = dp(1);
        v.setLayoutParams(lp);
        v.setBackgroundColor(colorDivider);
        return v;
    }

    private void attachDragAndToggle(View handle) {
        handle.setOnTouchListener((v, event) -> {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    cancelSnapAnimation();
                    wakeUp();
                    dragStartRawX = event.getRawX();
                    dragStartRawY = event.getRawY();
                    dragStartViewX = getX();
                    dragStartViewY = getY();
                    dragging = false;
                    return true;
                case MotionEvent.ACTION_MOVE: {
                    float dx = event.getRawX() - dragStartRawX;
                    float dy = event.getRawY() - dragStartRawY;
                    if (!dragging && Math.hypot(dx, dy) > touchSlop) {
                        dragging = true;
                    }
                    if (dragging) {
                        setClampedPosition(dragStartViewX + dx, dragStartViewY + dy);
                    }
                    return true;
                }
                case MotionEvent.ACTION_UP:
                    if (dragging) {
                        snapToNearestEdgeAnimated();
                    } else {
                        haptic();
                        setCollapsed(!collapsed);
                    }
                    scheduleIdleFade();
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    if (dragging) snapToNearestEdgeAnimated();
                    scheduleIdleFade();
                    return true;
                default:
                    return false;
            }
        });
    }

    private void snapToNearestEdgeAnimated() {
        cancelSnapAnimation();
        ViewGroup parent = (ViewGroup) getParent();
        if (parent == null || parent.getWidth() <= 0 || parent.getHeight() <= 0) {
            persistNormalizedPositionFor(getX(), getY());
            return;
        }
        int[] m = safeEdgeMargins();
        float targetX = computeMagneticSnapX(getX(), getWidth(), parent.getWidth(), m[0], m[2]);
        float maxY = Math.max(m[1], parent.getHeight() - getHeight() - m[3]);
        float clampedY = Math.max(m[1], Math.min(maxY, getY()));

        ObjectAnimator animX = ObjectAnimator.ofFloat(this, View.X, targetX);
        ObjectAnimator animY = ObjectAnimator.ofFloat(this, View.Y, clampedY);
        AnimatorSet set = new AnimatorSet();
        set.playTogether(animX, animY);
        set.setDuration(SNAP_DURATION_MS);
        set.setInterpolator(new DecelerateInterpolator(2.0f));
        set.addListener(new AnimatorListenerAdapter() {
            private boolean cancelled = false;
            @Override public void onAnimationCancel(Animator animation) { cancelled = true; }
            @Override public void onAnimationEnd(Animator animation) {
                if (snapAnimator == set) snapAnimator = null;
                if (!cancelled) persistNormalizedPositionFor(targetX, clampedY);
            }
        });
        snapAnimator = set;
        set.start();
    }

    private void setCollapsed(boolean value) {
        collapsed = value;
        PrismTouchConfig.setAssistPillCollapsed(prefs, collapsed);
        applyCollapsedVisuals();
        post(this::snapToNearestEdgeAnimated);
    }

    private void applyCollapsedVisuals() {
        buttonsContainer.setVisibility(collapsed ? GONE : VISIBLE);
        collapseHandleGlyph.setGlyphType(collapsed ? GLYPH_HANDLE_COLLAPSED : GLYPH_HANDLE_EXPANDED);
        collapseHandle.setContentDescription(getContext().getString(
                collapsed ? R.string.prism_touch_pill_expand : R.string.prism_touch_pill_collapse));
    }

    public void setCtrlLocked(boolean locked) {
        if (this.ctrlLocked == locked) return;
        this.ctrlLocked = locked;
        if (inputSink != null) {
            if (locked) {
                inputSink.injectKeyPress(XKeycode.KEY_CTRL_L);
            } else {
                inputSink.injectKeyRelease(XKeycode.KEY_CTRL_L);
            }
        }
        updateCtrlVisuals();
        if (!locked) scheduleIdleFade();
        else wakeUp();
    }

    public boolean isCtrlLocked() {
        return ctrlLocked;
    }

    public void setRightClickMode(boolean enabled) {
        setRightClickModeInternal(enabled, true);
    }

    public void syncRightClickModeVisual(boolean enabled) {
        setRightClickModeInternal(enabled, false);
    }

    private void setRightClickModeInternal(boolean enabled, boolean notifyListener) {
        if (this.rightClickMode == enabled) return;
        this.rightClickMode = enabled;
        updateRightClickModeVisuals();
        if (notifyListener && onRightClickModeChanged != null) {
            onRightClickModeChanged.accept(enabled);
        }
        if (!enabled) scheduleIdleFade();
        else wakeUp();
    }

    public boolean isRightClickMode() {
        return rightClickMode;
    }

    public void releaseHeldKeys() {
        if (ctrlLocked) {
            setCtrlLocked(false);
        }
        if (rightClickMode) {
            setRightClickMode(false);
        }
    }

    private void updateCtrlVisuals() {
        if (ctrlLocked) {
            GradientDrawable activeBg = new GradientDrawable();
            activeBg.setShape(GradientDrawable.RECTANGLE);
            activeBg.setCornerRadius(dp(11));
            activeBg.setColor(colorAccentBg);
            activeBg.setStroke(Math.max(1, dp(1)), colorAccent);
            fastForwardBtn.setBackground(activeBg);
            fastForwardBtn.setTint(colorAccent);
        } else {
            fastForwardBtn.setBackground(null);
            fastForwardBtn.setTint(colorInkPrimary);
        }
    }

    private void updateRightClickModeVisuals() {
        rightClickModeBtn.setActive(rightClickMode);
        if (rightClickMode) {
            GradientDrawable activeBg = new GradientDrawable();
            activeBg.setShape(GradientDrawable.RECTANGLE);
            activeBg.setCornerRadius(dp(11));
            activeBg.setColor(colorAccentBg);
            activeBg.setStroke(Math.max(1, dp(1)), colorAccent);
            rightClickModeBtn.setBackground(activeBg);
            rightClickModeBtn.setTint(colorAccent);
        } else {
            rightClickModeBtn.setBackground(null);
            rightClickModeBtn.setTint(colorInkMuted);
        }
    }

    private void fireRightClick() {
        if (inputSink == null) return;
        inputSink.injectPointerButtonPress(PointerButton.BUTTON_RIGHT);
        handler.postDelayed(() -> inputSink.injectPointerButtonRelease(PointerButton.BUTTON_RIGHT), 36L);
    }

    private void fireScrollUp() {
        if (inputSink == null) return;
        inputSink.injectPointerButtonPress(PointerButton.BUTTON_SCROLL_UP);
        handler.postDelayed(() -> inputSink.injectPointerButtonRelease(PointerButton.BUTTON_SCROLL_UP), 24L);
    }

    private void fireKeyTap(XKeycode keycode) {
        if (inputSink == null) return;
        inputSink.injectKeyPress(keycode);
        handler.postDelayed(() -> inputSink.injectKeyRelease(keycode), 40L);
    }

    private void haptic() {
        if (PrismControlsConfig.isHapticsEnabled(prefs)) {
            performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP,
                    HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING);
        }
    }

    private void wakeUp() {
        handler.removeCallbacks(fadeToIdle);
        animate().cancel();
        setAlpha(ACTIVE_ALPHA);
    }

    private void scheduleIdleFade() {
        handler.removeCallbacks(fadeToIdle);
        if (!ctrlLocked && !rightClickMode) {
            handler.postDelayed(fadeToIdle, IDLE_FADE_DELAY_MS);
        }
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed, l, t, r, b);
        if (!positionInitialized && getWidth() > 0 && getHeight() > 0) {
            ViewGroup parent = (ViewGroup) getParent();
            if (parent != null && parent.getWidth() > 0 && parent.getHeight() > 0) {
                positionInitialized = true;
                int[] m = safeEdgeMargins();
                float availW = Math.max(0, parent.getWidth() - getWidth() - m[0] - m[2]);
                float availH = Math.max(0, parent.getHeight() - getHeight() - m[1] - m[3]);
                float rawX = m[0] + availW * PrismTouchConfig.getAssistPillXRatio(prefs);
                float snappedX = computeMagneticSnapX(rawX, getWidth(), parent.getWidth(), m[0], m[2]);
                float y = m[1] + availH * PrismTouchConfig.getAssistPillYRatio(prefs);
                setX(snappedX);
                setY(y);
            }
        } else if (changed && snapAnimator == null) {
            clampCurrentPosition();
        }
    }

    private void clampCurrentPosition() {
        setClampedPosition(getX(), getY());
    }

    private void setClampedPosition(float targetX, float targetY) {
        ViewGroup parent = (ViewGroup) getParent();
        if (parent == null || parent.getWidth() <= 0 || parent.getHeight() <= 0) return;
        int[] m = safeEdgeMargins();
        float maxX = Math.max(m[0], parent.getWidth() - getWidth() - m[2]);
        float maxY = Math.max(m[1], parent.getHeight() - getHeight() - m[3]);
        setX(Math.max(m[0], Math.min(maxX, targetX)));
        setY(Math.max(m[1], Math.min(maxY, targetY)));
    }

    private void persistNormalizedPositionFor(float targetX, float targetY) {
        ViewGroup parent = (ViewGroup) getParent();
        if (parent == null || parent.getWidth() <= 0 || parent.getHeight() <= 0) return;
        int[] m = safeEdgeMargins();
        float availW = Math.max(1f, parent.getWidth() - getWidth() - m[0] - m[2]);
        float availH = Math.max(1f, parent.getHeight() - getHeight() - m[1] - m[3]);
        float xRatio = (targetX - m[0]) / availW;
        float yRatio = (targetY - m[1]) / availH;
        PrismTouchConfig.saveAssistPillPosition(prefs, xRatio, yRatio);
    }

    @Override
    protected void onDetachedFromWindow() {
        cancelSnapAnimation();
        handler.removeCallbacksAndMessages(null);
        releaseHeldKeys();
        super.onDetachedFromWindow();
    }

    private int dp(int value) {
        return Math.round(value * density);
    }

    private final class AssistGlyphButton extends LinearLayout {
        private final MicroGlyphView glyph;
        private final TextView caption;

        AssistGlyphButton(Context context, int glyphType, String label, int inkColor, int accentColor) {
            super(context);
            setOrientation(VERTICAL);
            setGravity(Gravity.CENTER);
            setMinimumWidth(dp(42));
            setMinimumHeight(dp(35));
            setPadding(dp(5), dp(4), dp(5), dp(3));
            setClickable(true);
            setContentDescription(label);

            glyph = new MicroGlyphView(context, glyphType, inkColor, accentColor);
            addView(glyph, new LayoutParams(dp(16), dp(16)));

            caption = new TextView(context);
            caption.setText(label);
            caption.setGravity(Gravity.CENTER);
            caption.setTextSize(TypedValue.COMPLEX_UNIT_SP, 8.5f);
            caption.setTypeface(Typeface.DEFAULT_BOLD);
            caption.setTextColor(inkColor);
            caption.setSingleLine(true);
            LayoutParams clp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            clp.topMargin = dp(2);
            addView(caption, clp);
        }

        void setTint(int color) {
            glyph.setInkColor(color);
            caption.setTextColor(color);
        }

        void setActive(boolean active) {
            glyph.setActive(active);
        }
    }

    /**
     * Lightweight Canvas-drawn geometric micro-icons (zero drawable/vector XML overhead).
     */
    private final class MicroGlyphView extends View {
        private int glyphType;
        private int inkColor;
        private boolean active = false;
        private final int accentColor;
        private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private final RectF rect = new RectF();

        MicroGlyphView(Context context, int glyphType, int inkColor, int accentColor) {
            super(context);
            this.glyphType = glyphType;
            this.inkColor = inkColor;
            this.accentColor = accentColor;

            strokePaint.setStyle(Paint.Style.STROKE);
            strokePaint.setStrokeCap(Paint.Cap.ROUND);
            strokePaint.setStrokeJoin(Paint.Join.ROUND);
            strokePaint.setStrokeWidth(1.55f * density);
            strokePaint.setColor(inkColor);

            fillPaint.setStyle(Paint.Style.FILL);
            fillPaint.setColor(accentColor);

            textPaint.setTypeface(Typeface.MONOSPACE);
            textPaint.setFakeBoldText(true);
            textPaint.setTextAlign(Paint.Align.CENTER);
            textPaint.setColor(inkColor);
        }

        void setGlyphType(int type) {
            if (this.glyphType != type) {
                this.glyphType = type;
                invalidate();
            }
        }

        void setInkColor(int color) {
            if (this.inkColor != color) {
                this.inkColor = color;
                strokePaint.setColor(color);
                textPaint.setColor(color);
                invalidate();
            }
        }

        void setActive(boolean active) {
            if (this.active != active) {
                this.active = active;
                invalidate();
            }
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth();
            float h = getHeight();
            if (w <= 0f || h <= 0f) return;
            path.reset();

            switch (glyphType) {
                case GLYPH_HANDLE_COLLAPSED: {
                    // 4-point Prism diamond crest
                    float cx = w * 0.5f;
                    float cy = h * 0.5f;
                    float rx = w * 0.34f;
                    float ry = h * 0.38f;
                    path.moveTo(cx, cy - ry);
                    path.lineTo(cx + rx, cy);
                    path.lineTo(cx, cy + ry);
                    path.lineTo(cx - rx, cy);
                    path.close();
                    fillPaint.setColor(accentColor);
                    canvas.drawPath(path, fillPaint);
                    break;
                }
                case GLYPH_HANDLE_EXPANDED: {
                    // Horizontal tactile drag bar
                    float cy = h * 0.5f;
                    strokePaint.setStrokeWidth(2.2f * density);
                    strokePaint.setColor(accentColor);
                    canvas.drawLine(w * 0.22f, cy, w * 0.78f, cy, strokePaint);
                    strokePaint.setStrokeWidth(1.55f * density);
                    strokePaint.setColor(inkColor);
                    break;
                }
                case GLYPH_SKIP: {
                    // Fast-forward double chevrons (>>)
                    path.moveTo(w * 0.16f, h * 0.24f);
                    path.lineTo(w * 0.48f, h * 0.50f);
                    path.lineTo(w * 0.16f, h * 0.76f);
                    path.moveTo(w * 0.50f, h * 0.24f);
                    path.lineTo(w * 0.82f, h * 0.50f);
                    path.lineTo(w * 0.50f, h * 0.76f);
                    canvas.drawPath(path, strokePaint);
                    break;
                }
                case GLYPH_RCLICK: {
                    // Mouse silhouette with top-right quadrant filled in accent
                    rect.set(w * 0.24f, h * 0.12f, w * 0.76f, h * 0.88f);
                    float r = w * 0.24f;
                    canvas.drawRoundRect(rect, r, r, strokePaint);
                    // Right-click highlight zone
                    canvas.save();
                    path.addRoundRect(rect, r, r, Path.Direction.CW);
                    canvas.clipPath(path);
                    fillPaint.setColor(accentColor);
                    canvas.drawRect(w * 0.50f, h * 0.12f, w * 0.76f, h * 0.46f, fillPaint);
                    canvas.restore();
                    canvas.drawLine(w * 0.50f, h * 0.12f, w * 0.50f, h * 0.46f, strokePaint);
                    canvas.drawLine(w * 0.24f, h * 0.46f, w * 0.76f, h * 0.46f, strokePaint);
                    break;
                }
                case GLYPH_RCLICK_MODE: {
                    // Toggle switch pill: knob left when OFF, knob right filled in accent when ON
                    rect.set(w * 0.10f, h * 0.26f, w * 0.90f, h * 0.74f);
                    float r = h * 0.24f;
                    canvas.drawRoundRect(rect, r, r, strokePaint);
                    float cy = h * 0.50f;
                    if (active) {
                        fillPaint.setColor(accentColor);
                        canvas.drawCircle(w * 0.66f, cy, h * 0.16f, fillPaint);
                    } else {
                        canvas.drawCircle(w * 0.34f, cy, h * 0.13f, strokePaint);
                    }
                    break;
                }
                case GLYPH_SCROLL_UP: {
                    // Double upward scroll chevrons
                    path.moveTo(w * 0.24f, h * 0.50f);
                    path.lineTo(w * 0.50f, h * 0.24f);
                    path.lineTo(w * 0.76f, h * 0.50f);
                    path.moveTo(w * 0.24f, h * 0.76f);
                    path.lineTo(w * 0.50f, h * 0.50f);
                    path.lineTo(w * 0.76f, h * 0.76f);
                    canvas.drawPath(path, strokePaint);
                    break;
                }
                case GLYPH_ESC: {
                    // Rounded keycap outline with corner escape arrow
                    rect.set(w * 0.12f, h * 0.16f, w * 0.88f, h * 0.84f);
                    canvas.drawRoundRect(rect, w * 0.18f, w * 0.18f, strokePaint);
                    path.moveTo(w * 0.64f, h * 0.64f);
                    path.lineTo(w * 0.36f, h * 0.36f);
                    path.moveTo(w * 0.36f, h * 0.56f);
                    path.lineTo(w * 0.36f, h * 0.36f);
                    path.lineTo(w * 0.56f, h * 0.36f);
                    canvas.drawPath(path, strokePaint);
                    break;
                }
                case GLYPH_KEYBOARD: {
                    // Rounded keyboard silhouette with keycap ticks + spacebar
                    rect.set(w * 0.10f, h * 0.22f, w * 0.90f, h * 0.78f);
                    canvas.drawRoundRect(rect, w * 0.14f, w * 0.14f, strokePaint);
                    float y1 = h * 0.42f;
                    float y2 = h * 0.62f;
                    canvas.drawLine(w * 0.24f, y1, w * 0.32f, y1, strokePaint);
                    canvas.drawLine(w * 0.44f, y1, w * 0.56f, y1, strokePaint);
                    canvas.drawLine(w * 0.68f, y1, w * 0.76f, y1, strokePaint);
                    canvas.drawLine(w * 0.30f, y2, w * 0.70f, y2, strokePaint);
                    break;
                }
                default:
                    break;
            }
        }
    }
}
