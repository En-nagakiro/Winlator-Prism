package com.winlator.cmod.widget;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.winlator.cmod.R;
import com.winlator.cmod.inputcontrols.ControlElement;
import com.winlator.cmod.inputcontrols.ControlsProfile;
import com.winlator.cmod.inputcontrols.PrismControlsConfig;

import java.util.ArrayList;
import java.util.List;

/**
 * Sleek frosted-glass floating toolbar displayed right over the running game frame
 * during Prism's Live In-Game Layout Edit Mode.
 * Supports dragging the toolbar itself, per-control scale stepping, live skin preview cycling,
 * session undo, and instant save-and-resume.
 */
public final class PrismLiveEditToolbar extends LinearLayout {
    private static final class ElementSnapshot {
        final ControlElement element;
        final short x;
        final short y;
        final float scale;

        ElementSnapshot(ControlElement element) {
            this.element = element;
            this.x = element.getX();
            this.y = element.getY();
            this.scale = element.getScale();
        }
    }

    private final InputControlsView controlsView;
    private final Runnable onFinishCallback;
    private final float dp;
    private final List<ElementSnapshot> initialSnapshots = new ArrayList<>();

    private final TextView tvSelection;
    private final TextView btnScaleDown;
    private final TextView btnScaleUp;
    private final TextView btnStyle;
    private final TextView btnUndo;

    private float dragDownRawX;
    private float dragDownRawY;
    private float dragStartTransX;
    private float dragStartTransY;

    public PrismLiveEditToolbar(Context context, InputControlsView controlsView, Runnable onFinishCallback) {
        super(context);
        this.controlsView = controlsView;
        this.onFinishCallback = onFinishCallback;
        this.dp = Math.max(1f, context.getResources().getDisplayMetrics().density);

        captureInitialSnapshot();

        setOrientation(HORIZONTAL);
        setGravity(Gravity.CENTER_VERTICAL);
        int padH = dp(10);
        int padV = dp(7);
        setPadding(padH, padV, padH, padV);
        setElevation(dp(12));

        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xEE141310);
        bg.setCornerRadius(dp(22));
        bg.setStroke(Math.max(1, dp(0.75f)), 0x88D4BA8B);
        setBackground(bg);

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.CENTER_HORIZONTAL
        );
        lp.topMargin = dp(12);
        setLayoutParams(lp);

        // Drag handle
        TextView handle = new TextView(context);
        handle.setText("⋮⋮");
        handle.setTextColor(0x99D4BA8B);
        handle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        handle.setPadding(dp(4), dp(4), dp(6), dp(4));
        handle.setOnTouchListener(this::handleDragTouch);
        addView(handle);

        // Selection label
        tvSelection = new TextView(context);
        tvSelection.setTextColor(0xFFF3EFE7);
        tvSelection.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tvSelection.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        tvSelection.setSingleLine(true);
        tvSelection.setEllipsize(TextUtils.TruncateAt.END);
        tvSelection.setMaxWidth(dp(140));
        tvSelection.setPadding(dp(2), 0, dp(8), 0);
        tvSelection.setOnTouchListener(this::handleDragTouch);
        addView(tvSelection);

        // Scale - / +
        btnScaleDown = createActionChip("－", 0x26D4BA8B, 0xFFF3EFE7, v -> stepSelectedScale(-0.05f));
        addView(btnScaleDown, chipParams(dp(4)));

        btnScaleUp = createActionChip("＋", 0x26D4BA8B, 0xFFF3EFE7, v -> stepSelectedScale(0.05f));
        addView(btnScaleUp, chipParams(dp(6)));

        // Live style cycle chip
        btnStyle = createActionChip("", 0x26D4BA8B, 0xFFE8D5B0, v -> cycleStyle());
        addView(btnStyle, chipParams(dp(6)));

        // Undo chip
        btnUndo = createActionChip(context.getString(R.string.ui_undo), 0x20F3EFE7, 0xFFD0C9BC, v -> restoreInitialSnapshot());
        addView(btnUndo, chipParams(dp(6)));

        // Done primary champagne pill
        TextView btnDone = createActionChip(context.getString(R.string.prism_live_edit_done), 0xFFD4BA8B, 0xFF1A1610, v -> finishEditing());
        btnDone.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        btnDone.setPadding(dp(13), dp(6), dp(13), dp(6));
        addView(btnDone, chipParams(0));

        refreshState();
    }

    private int dp(float v) {
        return Math.round(v * dp);
    }

    private LayoutParams chipParams(int endMargin) {
        LayoutParams p = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.setMarginEnd(endMargin);
        return p;
    }

    private TextView createActionChip(String text, int bgColor, int textColor, OnClickListener listener) {
        TextView tv = new TextView(getContext());
        tv.setText(text);
        tv.setTextColor(textColor);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(dp(9), dp(6), dp(9), dp(6));
        tv.setMinWidth(dp(30));
        GradientDrawable d = new GradientDrawable();
        d.setColor(bgColor);
        d.setCornerRadius(dp(14));
        tv.setBackground(d);
        tv.setOnClickListener(listener);
        return tv;
    }

    private boolean handleDragTouch(View v, MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                dragDownRawX = event.getRawX();
                dragDownRawY = event.getRawY();
                dragStartTransX = getTranslationX();
                dragStartTransY = getTranslationY();
                return true;
            case MotionEvent.ACTION_MOVE:
                setTranslationX(dragStartTransX + (event.getRawX() - dragDownRawX));
                setTranslationY(dragStartTransY + (event.getRawY() - dragDownRawY));
                return true;
            default:
                return false;
        }
    }

    private void captureInitialSnapshot() {
        initialSnapshots.clear();
        ControlsProfile profile = controlsView.getProfile();
        if (profile == null || !profile.isElementsLoaded()) return;
        for (ControlElement el : profile.getElements()) {
            initialSnapshots.add(new ElementSnapshot(el));
        }
    }

    private void restoreInitialSnapshot() {
        ControlsProfile profile = controlsView.getProfile();
        if (profile == null) return;
        for (ElementSnapshot snap : initialSnapshots) {
            snap.element.setX(snap.x);
            snap.element.setY(snap.y);
            snap.element.setScale(snap.scale);
        }
        profile.save();
        controlsView.invalidate();
        refreshState();
    }

    private void stepSelectedScale(float delta) {
        ControlElement sel = controlsView.getSelectedElement();
        if (sel == null || sel.getType() == ControlElement.Type.DYNAMIC_STICK) return;
        float next = Math.max(0.5f, Math.min(2.0f, Math.round((sel.getScale() + delta) * 20f) / 20f));
        sel.setScale(next);
        ControlsProfile profile = controlsView.getProfile();
        if (profile != null) profile.save();
        controlsView.invalidate();
        refreshState();
    }

    private void cycleStyle() {
        int next = (controlsView.getControlsStyle() + 1) % 3;
        controlsView.setControlsStyle(next);
        refreshState();
    }

    public void finishEditing() {
        ControlsProfile profile = controlsView.getProfile();
        if (profile != null) profile.save();
        controlsView.setLiveOverlayEditMode(false);
        if (onFinishCallback != null) onFinishCallback.run();
    }

    public void refreshState() {
        ControlElement sel = controlsView.getSelectedElement();
        boolean canScale = sel != null && sel.getType() != ControlElement.Type.DYNAMIC_STICK;
        if (sel == null) {
            tvSelection.setText(R.string.prism_live_edit_hint);
        } else {
            String label = sel.getDisplayTextInternal();
            if (sel.getType() == ControlElement.Type.DYNAMIC_STICK) {
                label = getContext().getString(R.string.prism_dynamic_stick_zone);
            } else if (sel.getType() == ControlElement.Type.D_PAD) {
                label = "D-PAD";
            } else if (sel.getType() == ControlElement.Type.STICK) {
                label = "STICK";
            } else if (TextUtils.isEmpty(label)) {
                label = sel.getType().name();
            }
            if (canScale) {
                int pct = Math.round(sel.getScale() * 100f);
                tvSelection.setText(label + " · " + pct + "%");
            } else {
                tvSelection.setText(label);
            }
        }
        btnScaleDown.setAlpha(canScale ? 1.0f : 0.35f);
        btnScaleUp.setAlpha(canScale ? 1.0f : 0.35f);
        btnScaleDown.setEnabled(canScale);
        btnScaleUp.setEnabled(canScale);

        int style = controlsView.getControlsStyle();
        int styleRes = style == PrismControlsConfig.STYLE_MINIMAL_OUTLINE
                ? R.string.prism_controls_style_minimal_short
                : (style == PrismControlsConfig.STYLE_CLASSIC
                ? R.string.prism_controls_style_classic_short
                : R.string.prism_controls_style_glass_short);
        btnStyle.setText(styleRes);
    }
}
