package com.winlator.cmod.widget;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.winlator.cmod.R;
import com.winlator.cmod.inputcontrols.PrismControlsConfig;
import com.winlator.cmod.inputcontrols.PrismTouchConfig;
import com.winlator.cmod.xserver.Pointer;
import com.winlator.cmod.xserver.XKeycode;
import com.winlator.cmod.xserver.XServer;

/**
 * Floating translucent capsule tailored for direct-touch Visual Novels (Galgame),
 * Strategy/SLG, and casual PC games.
 *
 * Provides one-hand quick actions without obscuring artwork:
 * - Fast-Forward (Ctrl hold toggle — glows Champagne Bronze while active)
 * - Right Click (menu / hide dialogue / cancel)
 * - Backlog / Scroll Up (Mouse wheel up)
 * - ESC
 * - Soft Keyboard toggle
 * - Drag handle & 1-tap collapse to an unobtrusive edge tab, with automatic idle fade.
 */
public final class PrismTouchAssistPill extends LinearLayout {
    private static final long IDLE_FADE_DELAY_MS = 3200L;
    private static final float ACTIVE_ALPHA = 0.94f;
    private static final float IDLE_ALPHA = 0.36f;

    private static final int COLOR_SURFACE = Color.argb(214, 24, 23, 22);
    private static final int COLOR_BORDER = Color.argb(95, 212, 186, 139);
    private static final int COLOR_BRONZE = Color.rgb(212, 186, 139);
    private static final int COLOR_BRONZE_BG = Color.argb(72, 212, 186, 139);
    private static final int COLOR_INK_LIGHT = Color.rgb(245, 242, 236);
    private static final int COLOR_INK_MUTED = Color.argb(190, 245, 242, 236);

    private final XServer xServer;
    private final Runnable onToggleKeyboard;
    private final SharedPreferences prefs;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final float density;
    private final int touchSlop;

    private final LinearLayout buttonsContainer;
    private final TextView collapseHandle;
    private final TextView fastForwardBtn;
    private final TextView rightClickBtn;
    private final TextView backlogBtn;
    private final TextView escBtn;
    private final TextView keyboardBtn;

    private boolean collapsed;
    private boolean ctrlLocked = false;
    private boolean positionInitialized = false;

    private float dragStartRawX;
    private float dragStartRawY;
    private float dragStartViewX;
    private float dragStartViewY;
    private boolean dragging = false;

    private final Runnable fadeToIdle = () -> {
        if (!ctrlLocked && getVisibility() == VISIBLE) {
            animate().alpha(IDLE_ALPHA).setDuration(360L).start();
        }
    };

    public PrismTouchAssistPill(Context context, XServer xServer, Runnable onToggleKeyboard) {
        super(context);
        this.xServer = xServer;
        this.onToggleKeyboard = onToggleKeyboard;
        this.prefs = PrismTouchConfig.prefs(context);
        this.density = context.getResources().getDisplayMetrics().density;
        this.touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        this.collapsed = PrismTouchConfig.isAssistPillCollapsed(prefs);

        setOrientation(VERTICAL);
        setGravity(Gravity.CENTER_HORIZONTAL);
        int padH = dp(4);
        int padV = dp(5);
        setPadding(padH, padV, padH, padV);
        setElevation(dp(6));
        setAlpha(ACTIVE_ALPHA);

        GradientDrawable pillBg = new GradientDrawable();
        pillBg.setShape(GradientDrawable.RECTANGLE);
        pillBg.setCornerRadius(dp(18));
        pillBg.setColor(COLOR_SURFACE);
        pillBg.setStroke(Math.max(1, dp(1)), COLOR_BORDER);
        setBackground(pillBg);

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        setLayoutParams(lp);

        collapseHandle = createHandleView();
        addView(collapseHandle);

        buttonsContainer = new LinearLayout(context);
        buttonsContainer.setOrientation(VERTICAL);
        buttonsContainer.setGravity(Gravity.CENTER_HORIZONTAL);
        addView(buttonsContainer);

        fastForwardBtn = createActionButton(context.getString(R.string.prism_touch_pill_skip), true);
        rightClickBtn = createActionButton(context.getString(R.string.prism_touch_pill_rclick), false);
        backlogBtn = createActionButton(context.getString(R.string.prism_touch_pill_backlog), false);
        escBtn = createActionButton("ESC", false);
        keyboardBtn = createActionButton(context.getString(R.string.prism_touch_pill_kbd), false);

        buttonsContainer.addView(fastForwardBtn);
        buttonsContainer.addView(createHairlineDivider());
        buttonsContainer.addView(rightClickBtn);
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

    private TextView createHandleView() {
        TextView tv = new TextView(getContext());
        tv.setGravity(Gravity.CENTER);
        tv.setMinWidth(dp(36));
        tv.setMinHeight(dp(26));
        tv.setPadding(dp(4), dp(2), dp(4), dp(2));
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setTextColor(COLOR_BRONZE);
        tv.setClickable(true);
        return tv;
    }

    private TextView createActionButton(String label, boolean highlightable) {
        TextView tv = new TextView(getContext());
        tv.setText(label);
        tv.setGravity(Gravity.CENTER);
        tv.setMinWidth(dp(42));
        tv.setMinHeight(dp(34));
        tv.setPadding(dp(6), dp(6), dp(6), dp(6));
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setTextColor(highlightable ? COLOR_INK_LIGHT : COLOR_INK_MUTED);
        tv.setSingleLine(true);
        tv.setClickable(true);
        return tv;
    }

    private View createHairlineDivider() {
        View v = new View(getContext());
        LayoutParams lp = new LayoutParams(dp(24), Math.max(1, (int) (0.7f * density)));
        lp.topMargin = dp(1);
        lp.bottomMargin = dp(1);
        v.setLayoutParams(lp);
        v.setBackgroundColor(Color.argb(46, 255, 255, 255));
        return v;
    }

    private void attachDragAndToggle(View handle) {
        handle.setOnTouchListener((v, event) -> {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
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
                        persistNormalizedPosition();
                    } else {
                        haptic();
                        setCollapsed(!collapsed);
                    }
                    scheduleIdleFade();
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    scheduleIdleFade();
                    return true;
                default:
                    return false;
            }
        });
    }

    private void setCollapsed(boolean value) {
        collapsed = value;
        PrismTouchConfig.setAssistPillCollapsed(prefs, collapsed);
        applyCollapsedVisuals();
        post(this::clampCurrentPosition);
    }

    private void applyCollapsedVisuals() {
        buttonsContainer.setVisibility(collapsed ? GONE : VISIBLE);
        collapseHandle.setText(collapsed ? "❖" : "—");
        collapseHandle.setContentDescription(getContext().getString(
                collapsed ? R.string.prism_touch_pill_expand : R.string.prism_touch_pill_collapse));
    }

    public void setCtrlLocked(boolean locked) {
        if (this.ctrlLocked == locked) return;
        this.ctrlLocked = locked;
        if (xServer != null) {
            if (locked) {
                xServer.injectKeyPress(XKeycode.KEY_CTRL_L);
            } else {
                xServer.injectKeyRelease(XKeycode.KEY_CTRL_L);
            }
        }
        updateCtrlVisuals();
        if (!locked) scheduleIdleFade();
        else wakeUp();
    }

    public boolean isCtrlLocked() {
        return ctrlLocked;
    }

    public void releaseHeldKeys() {
        if (ctrlLocked) {
            setCtrlLocked(false);
        }
    }

    private void updateCtrlVisuals() {
        if (ctrlLocked) {
            GradientDrawable activeBg = new GradientDrawable();
            activeBg.setShape(GradientDrawable.RECTANGLE);
            activeBg.setCornerRadius(dp(11));
            activeBg.setColor(COLOR_BRONZE_BG);
            activeBg.setStroke(Math.max(1, dp(1)), COLOR_BRONZE);
            fastForwardBtn.setBackground(activeBg);
            fastForwardBtn.setTextColor(COLOR_BRONZE);
        } else {
            fastForwardBtn.setBackground(null);
            fastForwardBtn.setTextColor(COLOR_INK_LIGHT);
        }
    }

    private void fireRightClick() {
        if (xServer == null) return;
        xServer.injectPointerButtonPress(Pointer.Button.BUTTON_RIGHT);
        handler.postDelayed(() -> xServer.injectPointerButtonRelease(Pointer.Button.BUTTON_RIGHT), 36L);
    }

    private void fireScrollUp() {
        if (xServer == null) return;
        xServer.injectPointerButtonPress(Pointer.Button.BUTTON_SCROLL_UP);
        handler.postDelayed(() -> xServer.injectPointerButtonRelease(Pointer.Button.BUTTON_SCROLL_UP), 24L);
    }

    private void fireKeyTap(XKeycode keycode) {
        if (xServer == null) return;
        xServer.injectKeyPress(keycode);
        handler.postDelayed(() -> xServer.injectKeyRelease(keycode), 40L);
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
        if (!ctrlLocked) {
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
                int margin = dp(10);
                float availW = Math.max(0, parent.getWidth() - getWidth() - margin * 2);
                float availH = Math.max(0, parent.getHeight() - getHeight() - margin * 2);
                float x = margin + availW * PrismTouchConfig.getAssistPillXRatio(prefs);
                float y = margin + availH * PrismTouchConfig.getAssistPillYRatio(prefs);
                setX(x);
                setY(y);
            }
        } else if (changed) {
            clampCurrentPosition();
        }
    }

    private void clampCurrentPosition() {
        setClampedPosition(getX(), getY());
    }

    private void setClampedPosition(float targetX, float targetY) {
        ViewGroup parent = (ViewGroup) getParent();
        if (parent == null || parent.getWidth() <= 0 || parent.getHeight() <= 0) return;
        int margin = dp(8);
        float maxX = Math.max(margin, parent.getWidth() - getWidth() - margin);
        float maxY = Math.max(margin, parent.getHeight() - getHeight() - margin);
        setX(Math.max(margin, Math.min(maxX, targetX)));
        setY(Math.max(margin, Math.min(maxY, targetY)));
    }

    private void persistNormalizedPosition() {
        ViewGroup parent = (ViewGroup) getParent();
        if (parent == null || parent.getWidth() <= 0 || parent.getHeight() <= 0) return;
        int margin = dp(10);
        float availW = Math.max(1f, parent.getWidth() - getWidth() - margin * 2);
        float availH = Math.max(1f, parent.getHeight() - getHeight() - margin * 2);
        float xRatio = (getX() - margin) / availW;
        float yRatio = (getY() - margin) / availH;
        PrismTouchConfig.saveAssistPillPosition(prefs, xRatio, yRatio);
    }

    @Override
    protected void onDetachedFromWindow() {
        handler.removeCallbacksAndMessages(null);
        releaseHeldKeys();
        super.onDetachedFromWindow();
    }

    private int dp(int value) {
        return Math.round(value * density);
    }
}
