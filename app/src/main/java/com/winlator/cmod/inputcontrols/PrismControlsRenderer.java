package com.winlator.cmod.inputcontrols;

import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;

import com.winlator.cmod.R;
import com.winlator.cmod.widget.InputControlsView;

/**
 * High-craft vector rendering engine for Winlator Prism virtual controls.
 * Supports two modern styles (Prism Glass & Minimal Outline) while remaining
 * allocation-free per draw frame and 100% compatible with existing .icp profiles.
 */
public final class PrismControlsRenderer {
    // Atelier Editorial Leica Charcoal + Brushed Champagne Gold tokens
    private static final int GLASS_BODY = 0xFF141310;
    private static final int GLASS_BODY_CAP = 0xFF201E19;
    private static final int MINIMAL_VEIL = 0xFF0E0D0A;
    private static final int SHADOW_COLOR = 0xFF000000;
    private static final int RIM_FROST = 0xFFD8CCB8;
    private static final int SPECULAR_WHITE = 0xFFFAF6EE;
    private static final int PRISM_CYAN = 0xFFD4BA8B; // Brushed Champagne Gold
    private static final int PRISM_ICE = 0xFFE8D5B0;  // Warm Champagne Highlight

    // Semantic Xbox face-button accents (tasteful, high-legibility tones)
    private static final int ACCENT_A = 0xFF34D399; // Emerald mint
    private static final int ACCENT_B = 0xFFF87171; // Coral red
    private static final int ACCENT_X = 0xFF60A5FA; // Clear azure
    private static final int ACCENT_Y = 0xFFFBBF24; // Warm amber
    private static final int ACCENT_TRIGGER = 0xFFD4BA8B; // Brushed champagne shoulder

    private final InputControlsView view;
    private final float dp;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    private final Paint subTextPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    private final Path path = new Path();
    private final Path clipPath = new Path();
    private final RectF rectF = new RectF();
    private final RectF arcRectF = new RectF();
    private final DashPathEffect dashedEffect;
    private final DashPathEffect selectionDashEffect;
    private final Typeface labelTypeface;
    private final Typeface subLabelTypeface;
    private String dynamicZoneLabel;

    public PrismControlsRenderer(InputControlsView view) {
        this.view = view;
        this.dp = Math.max(1f, view.getResources().getDisplayMetrics().density);
        this.dashedEffect = new DashPathEffect(new float[]{6f * dp, 5f * dp}, 0f);
        this.selectionDashEffect = new DashPathEffect(new float[]{5f * dp, 3.5f * dp}, 0f);
        this.labelTypeface = Typeface.create("sans-serif-medium", Typeface.BOLD);
        this.subLabelTypeface = Typeface.create("sans-serif", Typeface.NORMAL);
        this.textPaint.setTypeface(labelTypeface);
        this.textPaint.setTextAlign(Paint.Align.CENTER);
        this.subTextPaint.setTypeface(subLabelTypeface);
        this.subTextPaint.setTextAlign(Paint.Align.CENTER);
        try {
            this.dynamicZoneLabel = view.getContext().getString(R.string.prism_dynamic_stick_zone);
        } catch (Exception ignored) {
            this.dynamicZoneLabel = "浮动摇杆区";
        }
    }

    private static int withAlpha(int color, float alpha0to255, float opacity) {
        int a = Math.round(alpha0to255 * opacity);
        if (a < 0) a = 0;
        else if (a > 255) a = 255;
        return (color & 0x00FFFFFF) | (a << 24);
    }

    private static int blendColor(int from, int to, float ratio) {
        if (ratio <= 0f) return from;
        if (ratio >= 1f) return to;
        float inv = 1f - ratio;
        int r = Math.round(((from >> 16) & 0xFF) * inv + ((to >> 16) & 0xFF) * ratio);
        int g = Math.round(((from >> 8) & 0xFF) * inv + ((to >> 8) & 0xFF) * ratio);
        int b = Math.round((from & 0xFF) * inv + (to & 0xFF) * ratio);
        return 0xFF000000 | ((r & 0xFF) << 16) | ((g & 0xFF) << 8) | (b & 0xFF);
    }

    private int resolveSemanticAccent(ControlElement element, String label) {
        if (element.hasCustomColor()) return element.getCustomColor();
        ControlsProfile profile = view.getProfile();
        if (profile != null && profile.getThemeColor() != 0) return profile.getThemeColor();

        Binding b0 = element.getBindingAt(0);
        if (b0 == Binding.GAMEPAD_BUTTON_A || "A".equalsIgnoreCase(label)) return ACCENT_A;
        if (b0 == Binding.GAMEPAD_BUTTON_B || "B".equalsIgnoreCase(label)) return ACCENT_B;
        if (b0 == Binding.GAMEPAD_BUTTON_X || "X".equalsIgnoreCase(label)) return ACCENT_X;
        if (b0 == Binding.GAMEPAD_BUTTON_Y || "Y".equalsIgnoreCase(label)) return ACCENT_Y;
        if (b0 == Binding.GAMEPAD_BUTTON_L1 || b0 == Binding.GAMEPAD_BUTTON_R1
                || b0 == Binding.GAMEPAD_BUTTON_L2 || b0 == Binding.GAMEPAD_BUTTON_R2) {
            return ACCENT_TRIGGER;
        }
        return PRISM_CYAN;
    }

    private boolean isFaceButton(ControlElement element, String label) {
        Binding b0 = element.getBindingAt(0);
        return b0 == Binding.GAMEPAD_BUTTON_A || b0 == Binding.GAMEPAD_BUTTON_B
                || b0 == Binding.GAMEPAD_BUTTON_X || b0 == Binding.GAMEPAD_BUTTON_Y
                || "A".equalsIgnoreCase(label) || "B".equalsIgnoreCase(label)
                || "X".equalsIgnoreCase(label) || "Y".equalsIgnoreCase(label);
    }

    private boolean isTriggerButton(ControlElement element) {
        Binding b0 = element.getBindingAt(0);
        return b0 == Binding.GAMEPAD_BUTTON_L2 || b0 == Binding.GAMEPAD_BUTTON_R2;
    }

    private boolean isSemanticColored(ControlElement element, String label) {
        return element.hasCustomColor()
                || (view.getProfile() != null && view.getProfile().getThemeColor() != 0)
                || isFaceButton(element, label);
    }

    private String formatCleanLabel(ControlElement element, String raw) {
        if (element.getText() != null && !element.getText().isEmpty()) return element.getText();
        Binding b0 = element.getBindingAt(0);
        if (b0 == Binding.GAMEPAD_BUTTON_START) return "";
        if (b0 == Binding.GAMEPAD_BUTTON_SELECT) return "";
        if (b0 == Binding.KEY_SHIFT_L || b0 == Binding.KEY_SHIFT_R) return "SHIFT";
        if (b0 == Binding.KEY_CTRL_L || b0 == Binding.KEY_CTRL_R) return "CTRL";
        if (b0 == Binding.KEY_ALT_L || b0 == Binding.KEY_ALT_R) return "ALT";
        if (b0 == Binding.KEY_ESC) return "ESC";
        if (b0 == Binding.KEY_SPACE) return "SPACE";
        if (b0 == Binding.KEY_ENTER) return "↵";
        if (b0 == Binding.KEY_BKSP) return "⌫";
        if (b0 == Binding.KEY_DEL) return "DEL";
        if (b0 == Binding.MOUSE_LEFT_BUTTON) return "LMB";
        if (b0 == Binding.MOUSE_RIGHT_BUTTON) return "RMB";
        if (b0 == Binding.MOUSE_MIDDLE_BUTTON) return "MMB";
        return raw;
    }

    private void resetPaint() {
        paint.setPathEffect(null);
        paint.setColorFilter(null);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
    }

    public void drawElement(Canvas canvas, ControlElement element, int style) {
        boolean minimal = (style == PrismControlsConfig.STYLE_MINIMAL_OUTLINE);
        Rect bounds = element.getBoundingBox();
        float opacity = element.getRenderOpacity();
        if (opacity <= 0.005f && !view.isEditMode()) return;

        if (view.isEditMode() && element.hasCustomTouchArea()) {
            drawFixedTouchZoneEditOverlay(canvas, element);
        }

        switch (element.getType()) {
            case BUTTON:
                drawButton(canvas, element, bounds, opacity, minimal);
                break;
            case D_PAD:
                drawDPad(canvas, element, bounds, opacity, minimal);
                break;
            case STICK:
                drawFixedStick(canvas, element, bounds, opacity, minimal);
                break;
            case DYNAMIC_STICK:
                drawDynamicStick(canvas, element, bounds, opacity, minimal);
                break;
            case TRACKPAD:
                drawTrackpad(canvas, element, bounds, opacity, minimal);
                break;
            case RANGE_BUTTON:
                drawRangeButton(canvas, element, bounds, opacity, minimal);
                break;
        }

        if (view.isEditMode()) {
            if (element.isInDrawer()) {
                drawDrawerEditIndicator(canvas, element, bounds);
            }
            if (element.isSelected()) {
                drawEditSelectionRing(canvas, element, bounds);
            }
        }
    }

    /**
     * Renders the compact translucent corner toggle pill for collapsible secondary drawer controls.
     */
    public void drawDrawerTogglePill(Canvas canvas, Rect bounds, boolean expanded, float opacity, int style) {
        if (bounds == null || bounds.isEmpty() || opacity <= 0.005f) return;
        boolean minimal = (style == PrismControlsConfig.STYLE_MINIMAL_OUTLINE);
        float radius = bounds.height() * 0.5f;
        float active = expanded ? 0.72f : 0f;
        rectF.set(bounds.left, bounds.top, bounds.right, bounds.bottom);
        resetPaint();

        // 1. Protective drop outline
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2.0f * dp);
        paint.setColor(withAlpha(SHADOW_COLOR, minimal ? 44 : 66, opacity));
        canvas.drawRoundRect(rectF, radius, radius, paint);

        // 2. Luminous accent halo when drawer is open
        if (expanded) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(3.2f * dp);
            paint.setColor(withAlpha(PRISM_CYAN, 82f, Math.min(1f, opacity + 0.2f)));
            canvas.drawRoundRect(rectF, radius, radius, paint);
        }

        // 3. Translucent dark glass pill body
        paint.setStyle(Paint.Style.FILL);
        int fill = expanded
                ? blendColor(minimal ? MINIMAL_VEIL : GLASS_BODY, PRISM_CYAN, minimal ? 0.42f : 0.32f)
                : (minimal ? MINIMAL_VEIL : GLASS_BODY);
        float fillAlpha = minimal ? (expanded ? 92f : 38f) : (expanded ? 174f : 124f);
        paint.setColor(withAlpha(fill, fillAlpha, opacity));
        canvas.drawRoundRect(rectF, radius, radius, paint);

        // 4. Fine rim border
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth((expanded ? 1.45f : 1.05f) * dp);
        int rim = expanded ? PRISM_ICE : RIM_FROST;
        paint.setColor(withAlpha(rim, expanded ? 225f : (minimal ? 175f : 122f),
                Math.min(1f, opacity + active * 0.18f)));
        canvas.drawRoundRect(rectF, radius, radius, paint);

        // 5. Crisp glyph: 3-dot ellipsis when collapsed, "收" when expanded
        float cx = bounds.centerX();
        float cy = bounds.centerY();
        if (expanded) {
            drawLabel(canvas, "\u6536", cx, cy, bounds.width() * 0.65f, bounds.height() * 0.50f,
                    withAlpha(SPECULAR_WHITE, 240f, Math.min(1f, opacity + 0.2f)));
        } else {
            float dotR = Math.max(1.8f * dp, bounds.height() * 0.08f);
            float gap = Math.max(6.0f * dp, bounds.width() * 0.18f);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(withAlpha(SPECULAR_WHITE, 215f, Math.min(1f, opacity + 0.15f)));
            canvas.drawCircle(cx - gap, cy, dotR, paint);
            canvas.drawCircle(cx, cy, dotR, paint);
            canvas.drawCircle(cx + gap, cy, dotR, paint);
        }
    }

    private void drawButton(Canvas canvas, ControlElement element, Rect bounds, float opacity, boolean minimal) {
        float cx = bounds.centerX();
        float cy = bounds.centerY();
        float w = bounds.width();
        float h = bounds.height();
        float press = element.getPressAnim();
        boolean toggleLocked = !view.isEditMode() && element.isToggleSwitch() && element.isSelected();
        float effectivePress = toggleLocked ? Math.max(press, 0.72f) : press;

        String rawLabel = element.getDisplayTextInternal();
        String label = formatCleanLabel(element, rawLabel);
        int accent = resolveSemanticAccent(element, rawLabel);
        boolean colored = isSemanticColored(element, rawLabel);
        boolean trigger = isTriggerButton(element);
        int tierBias = element.isPrimaryTier() ? 1 : (element.isUtilityTier() ? -1 : 0);

        // Subtle tactile depression scale
        float scaleFactor = 1f - 0.075f * press;
        canvas.save();
        if (press > 0.001f) {
            canvas.scale(scaleFactor, scaleFactor, cx, cy);
        }

        resetPaint();
        ControlElement.Shape shape = element.getShape();
        if (shape == ControlElement.Shape.CIRCLE) {
            float r = Math.min(w, h) * 0.5f;
            drawCircularBody(canvas, cx, cy, r, effectivePress, accent, colored, opacity, minimal, tierBias);
        } else {
            float cornerR = (shape == ControlElement.Shape.SQUARE)
                    ? Math.min(w, h) * 0.28f
                    : Math.min(w, h) * 0.46f;
            rectF.set(bounds.left, bounds.top, bounds.right, bounds.bottom);
            drawCapsuleBody(canvas, rectF, cornerR, effectivePress, accent, colored, trigger, opacity, minimal, tierBias);
        }

        // Active luminous toggle ring + corner lock indicator when toggleSwitch is locked
        if (toggleLocked) {
            paint.setStyle(Paint.Style.STROKE);
            if (shape == ControlElement.Shape.CIRCLE) {
                float r = Math.min(w, h) * 0.5f;
                paint.setStrokeWidth(4.2f * dp);
                paint.setColor(withAlpha(accent, 92f, Math.min(1f, opacity + 0.25f)));
                canvas.drawCircle(cx, cy, r + 1.4f * dp, paint);
                paint.setStrokeWidth(2.1f * dp);
                paint.setColor(withAlpha(blendColor(accent, SPECULAR_WHITE, 0.30f), 245f,
                        Math.min(1f, opacity + 0.25f)));
                canvas.drawCircle(cx, cy, r - 0.5f * dp, paint);
            } else {
                float cornerR = (shape == ControlElement.Shape.SQUARE)
                        ? Math.min(w, h) * 0.28f
                        : Math.min(w, h) * 0.46f;
                rectF.set(bounds.left, bounds.top, bounds.right, bounds.bottom);
                paint.setStrokeWidth(4.0f * dp);
                paint.setColor(withAlpha(accent, 92f, Math.min(1f, opacity + 0.25f)));
                canvas.drawRoundRect(rectF, cornerR, cornerR, paint);
                paint.setStrokeWidth(2.0f * dp);
                paint.setColor(withAlpha(blendColor(accent, SPECULAR_WHITE, 0.30f), 245f,
                        Math.min(1f, opacity + 0.25f)));
                canvas.drawRoundRect(rectF, cornerR, cornerR, paint);
            }

            float dotR = Math.max(2.6f * dp, Math.min(w, h) * 0.07f);
            float dotX = bounds.right - dotR * 2.4f;
            float dotY = bounds.top + dotR * 2.4f;
            if (shape == ControlElement.Shape.CIRCLE) {
                float r = Math.min(w, h) * 0.5f;
                dotX = cx + r * 0.56f;
                dotY = cy - r * 0.56f;
            }
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(withAlpha(accent, 245, Math.max(0.85f, opacity)));
            canvas.drawCircle(dotX, dotY, dotR, paint);
        }

        // Content: custom bitmap icon > crisp built-in vector glyph > legacy icon > crisp text
        Binding b0 = element.getBindingAt(0);
        boolean hasCustomIcon = element.getCustomIconPath() != null;
        int iconId = element.getIconId();

        if (!hasCustomIcon && isStartGlyph(b0, iconId) && element.getText().isEmpty()) {
            drawStartGlyph(canvas, cx, cy, Math.min(w, h) * 0.44f, effectivePress, accent, opacity);
        } else if (!hasCustomIcon && isSelectGlyph(b0, iconId) && element.getText().isEmpty()) {
            drawSelectGlyph(canvas, cx, cy, Math.min(w, h) * 0.44f, effectivePress, accent, opacity);
        } else if (!hasCustomIcon && iconId >= 2 && iconId <= 5 && element.getText().isEmpty()) {
            int dir = iconId == 3 ? 0 : iconId == 4 ? 1 : iconId == 5 ? 2 : 3;
            drawChevron(canvas, cx, cy, Math.min(w, h) * 0.24f, dir,
                    withAlpha(effectivePress > 0.35f ? SPECULAR_WHITE : (colored ? accent : SPECULAR_WHITE),
                            235, Math.min(1f, opacity + effectivePress * 0.25f)));
        } else if (hasCustomIcon || iconId > 0) {
            element.drawIconInternal(canvas, cx, cy, w, h, iconId);
        } else if (!label.isEmpty()) {
            int textColor = effectivePress > 0.35f
                    ? SPECULAR_WHITE
                    : (colored ? blendColor(SPECULAR_WHITE, accent, tierBias > 0 ? 0.62f : 0.72f) : SPECULAR_WHITE);
            float baseTextAlpha = minimal ? (215f + 40f * effectivePress) : (225f + 30f * effectivePress);
            float textAlpha = Math.max(170f, Math.min(255f, baseTextAlpha + (tierBias > 0 ? 16f : (tierBias < 0 ? -18f : 0f))));
            float effectiveOpacity = Math.min(1f, opacity + effectivePress * 0.25f);
            String subText = element.getSubText();
            if (subText != null && !subText.isEmpty()) {
                float minDim = Math.min(w, h);
                float mainMaxH = minDim * (shape == ControlElement.Shape.CIRCLE ? 0.38f : 0.40f);
                float subMaxH = Math.max(8f * dp, mainMaxH * 0.44f);
                drawLabel(canvas, label, cx, cy - minDim * 0.12f, w * 0.72f, mainMaxH,
                        withAlpha(textColor, textAlpha, effectiveOpacity));
                int subColor = effectivePress > 0.35f
                        ? SPECULAR_WHITE
                        : blendColor(RIM_FROST, SPECULAR_WHITE, 0.35f);
                drawSubLabel(canvas, subText, cx, cy + minDim * 0.23f, w * 0.68f, subMaxH,
                        withAlpha(subColor, textAlpha * 0.68f, effectiveOpacity));
            } else {
                float maxTextH = (shape == ControlElement.Shape.CIRCLE ? Math.min(w, h) * 0.44f : h * 0.46f);
                float maxTextW = w * 0.72f;
                drawLabel(canvas, label, cx, cy, maxTextW, maxTextH,
                        withAlpha(textColor, textAlpha, effectiveOpacity));
            }
        }

        canvas.restore();
    }

    private void drawCircularBody(Canvas canvas, float cx, float cy, float r, float press,
                                  int accent, boolean colored, float opacity, boolean minimal, int tierBias) {
        // 1. Subtle protective drop halo (guarantees legibility on bright white game frames)
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2.6f * dp);
        paint.setColor(withAlpha(SHADOW_COLOR, minimal ? 52 : 76, opacity));
        canvas.drawCircle(cx, cy, r + 0.8f * dp, paint);

        // 2. Active outer luminous bloom when pressed
        if (press > 0.02f) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth((3.8f + 2.2f * press) * dp);
            paint.setColor(withAlpha(accent, 95f * press, Math.min(1f, opacity + 0.25f)));
            canvas.drawCircle(cx, cy, r + 1.2f * dp, paint);
        }

        // 3. Glass body fill
        paint.setStyle(Paint.Style.FILL);
        if (minimal) {
            int fill = press > 0.01f ? blendColor(MINIMAL_VEIL, accent, 0.75f * press) : MINIMAL_VEIL;
            float alpha = Math.max(18f, 34f + (tierBias > 0 ? 10f : (tierBias < 0 ? -8f : 0f)) + 108f * press);
            paint.setColor(withAlpha(fill, alpha, opacity));
        } else {
            int idleBody = colored ? blendColor(GLASS_BODY, accent, tierBias > 0 ? 0.13f : 0.09f) : GLASS_BODY;
            int fill = blendColor(idleBody, accent, 0.62f * press);
            float alpha = Math.max(96f, 136f + (tierBias > 0 ? 14f : (tierBias < 0 ? -20f : 0f)) + 62f * press);
            paint.setColor(withAlpha(fill, alpha, opacity));
        }
        canvas.drawCircle(cx, cy, r, paint);

        // 4. Subtle top specular highlight arc (machined glass refraction)
        if (!minimal) {
            float inset = 1.8f * dp;
            arcRectF.set(cx - r + inset, cy - r + inset, cx + r - inset, cy + r - inset);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1.1f * dp);
            paint.setColor(withAlpha(SPECULAR_WHITE, 52f + 36f * press, opacity));
            canvas.drawArc(arcRectF, 212f, 116f, false, paint);
        }

        // 5. Crisp outer ice/semantic bevel ring
        paint.setStyle(Paint.Style.STROKE);
        float strokeBoost = tierBias > 0 ? 0.32f : (tierBias < 0 ? -0.15f : 0f);
        paint.setStrokeWidth(((minimal ? 1.35f : 1.2f) + strokeBoost) * dp + 0.45f * dp * press);
        int rimIdle = colored ? blendColor(RIM_FROST, accent, minimal ? 0.82f : 0.72f) : RIM_FROST;
        int rimColor = blendColor(rimIdle, SPECULAR_WHITE, (tierBias > 0 ? 0.18f : 0f) + 0.45f * press);
        float rimAlphaBase = minimal ? 195f : 128f;
        float rimAlpha = Math.max(92f, Math.min(255f, rimAlphaBase + (tierBias > 0 ? 28f : (tierBias < 0 ? -22f : 0f)) + (minimal ? 55f : 112f) * press));
        paint.setColor(withAlpha(rimColor, rimAlpha, Math.min(1f, opacity + press * 0.2f)));
        canvas.drawCircle(cx, cy, r - 0.6f * dp, paint);
    }

    private void drawCapsuleBody(Canvas canvas, RectF box, float radius, float press,
                                 int accent, boolean colored, boolean trigger, float opacity, boolean minimal, int tierBias) {
        // 1. Protective drop shadow outline
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2.4f * dp);
        paint.setColor(withAlpha(SHADOW_COLOR, minimal ? 48 : 72, opacity));
        canvas.drawRoundRect(box, radius, radius, paint);

        // 2. Active outer glow
        if (press > 0.02f) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth((3.4f + 2.0f * press) * dp);
            paint.setColor(withAlpha(accent, 92f * press, Math.min(1f, opacity + 0.25f)));
            canvas.drawRoundRect(box, radius, radius, paint);
        }

        // 3. Frosted glass body fill
        paint.setStyle(Paint.Style.FILL);
        if (minimal) {
            int fill = press > 0.01f ? blendColor(MINIMAL_VEIL, accent, 0.72f * press) : MINIMAL_VEIL;
            float alpha = Math.max(18f, 32f + (tierBias > 0 ? 10f : (tierBias < 0 ? -8f : 0f)) + 104f * press);
            paint.setColor(withAlpha(fill, alpha, opacity));
        } else {
            int idleBody = colored ? blendColor(GLASS_BODY, accent, tierBias > 0 ? 0.12f : 0.08f) : GLASS_BODY;
            int fill = blendColor(idleBody, accent, 0.60f * press);
            float alpha = Math.max(94f, 134f + (tierBias > 0 ? 14f : (tierBias < 0 ? -18f : 0f)) + 64f * press);
            paint.setColor(withAlpha(fill, alpha, opacity));
        }
        canvas.drawRoundRect(box, radius, radius, paint);

        // 4. Top specular sheen line (glass highlight or curved trigger crest for L2/R2)
        if (!minimal) {
            float insetX = Math.max(radius * 0.65f, 6f * dp);
            if (box.right - insetX > box.left + insetX) {
                paint.setStyle(Paint.Style.STROKE);
                if (trigger) {
                    paint.setStrokeWidth(2.1f * dp);
                    paint.setColor(withAlpha(blendColor(PRISM_ICE, SPECULAR_WHITE, press),
                            135f + 95f * press, opacity));
                    canvas.drawLine(box.left + insetX, box.top + 1.8f * dp,
                            box.right - insetX, box.top + 1.8f * dp, paint);
                } else {
                    paint.setStrokeWidth(1.0f * dp);
                    paint.setColor(withAlpha(SPECULAR_WHITE, 46f + 32f * press, opacity));
                    canvas.drawLine(box.left + insetX, box.top + 1.5f * dp,
                            box.right - insetX, box.top + 1.5f * dp, paint);
                }
            }
        } else if (trigger) {
            float insetX = Math.max(radius * 0.65f, 6f * dp);
            if (box.right - insetX > box.left + insetX) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(2.0f * dp);
                paint.setColor(withAlpha(PRISM_ICE, 180f, opacity));
                canvas.drawLine(box.left + insetX, box.top + 1.8f * dp,
                        box.right - insetX, box.top + 1.8f * dp, paint);
            }
        }

        // 5. Outer bevel border
        paint.setStyle(Paint.Style.STROKE);
        float strokeBoost = tierBias > 0 ? 0.30f : (tierBias < 0 ? -0.15f : 0f);
        paint.setStrokeWidth(((minimal ? 1.3f : 1.15f) + strokeBoost) * dp + 0.45f * dp * press);
        int rimIdle = colored ? blendColor(RIM_FROST, accent, 0.65f) : RIM_FROST;
        int rimColor = blendColor(rimIdle, SPECULAR_WHITE, (tierBias > 0 ? 0.16f : 0f) + 0.45f * press);
        float rimAlphaBase = minimal ? 190f : 120f;
        float rimAlpha = Math.max(88f, Math.min(255f, rimAlphaBase + (tierBias > 0 ? 26f : (tierBias < 0 ? -20f : 0f)) + (minimal ? 60f : 118f) * press));
        paint.setColor(withAlpha(rimColor, rimAlpha, Math.min(1f, opacity + press * 0.2f)));
        canvas.drawRoundRect(box, radius, radius, paint);
    }

    /**
     * Unified sculpted cross D-Pad with concave center pivot and smooth per-arm directional glow.
     */
    private void drawDPad(Canvas canvas, ControlElement element, Rect bounds, float opacity, boolean minimal) {
        float cx = bounds.centerX();
        float cy = bounds.centerY();
        float size = Math.min(bounds.width(), bounds.height());
        float half = size * 0.48f;
        float armHalf = half * 0.34f;
        float tipR = armHalf * 0.46f;
        float innerR = armHalf * 0.32f;

        int accent = resolveSemanticAccent(element, "");
        float maxDirAnim = 0f;
        for (int i = 0; i < 4; i++) maxDirAnim = Math.max(maxDirAnim, element.getDpadAnim(i));

        buildSculptedCrossPath(path, cx, cy, half, armHalf, tipR, innerR);
        resetPaint();

        // 1. Subtle protective drop outline
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2.6f * dp);
        paint.setColor(withAlpha(SHADOW_COLOR, minimal ? 48 : 74, opacity));
        canvas.drawPath(path, paint);

        // 2. Unified cross glass fill
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(withAlpha(minimal ? MINIMAL_VEIL : GLASS_BODY, minimal ? 32 : 138, opacity));
        canvas.drawPath(path, paint);

        // 3. Per-arm directional highlight clipped neatly inside the unified cross silhouette
        if (maxDirAnim > 0.01f) {
            canvas.save();
            canvas.clipPath(path);
            for (int dir = 0; dir < 4; dir++) {
                float a = element.getDpadAnim(dir);
                if (a <= 0.01f) continue;
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(withAlpha(accent, (minimal ? 128f : 168f) * a, Math.min(1f, opacity + 0.25f)));
                switch (dir) {
                    case 0: // UP
                        rectF.set(cx - armHalf, cy - half, cx + armHalf, cy - armHalf * 0.35f);
                        break;
                    case 1: // RIGHT
                        rectF.set(cx + armHalf * 0.35f, cy - armHalf, cx + half, cy + armHalf);
                        break;
                    case 2: // DOWN
                        rectF.set(cx - armHalf, cy + armHalf * 0.35f, cx + armHalf, cy + half);
                        break;
                    default: // LEFT
                        rectF.set(cx - half, cy - armHalf, cx - armHalf * 0.35f, cy + armHalf);
                        break;
                }
                canvas.drawRoundRect(rectF, tipR * 0.7f, tipR * 0.7f, paint);
            }
            canvas.restore();
        }

        // 4. Crisp outer cross contour
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth((minimal ? 1.35f : 1.15f) * dp);
        int rim = blendColor(RIM_FROST, accent, 0.45f * maxDirAnim);
        paint.setColor(withAlpha(rim, minimal ? 195f : (126f + 78f * maxDirAnim), opacity));
        canvas.drawPath(path, paint);

        // 5. Recessed center pivot ring (subtle hardware detail)
        float centerR = armHalf * 0.50f;
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(0.95f * dp);
        paint.setColor(withAlpha(RIM_FROST, minimal ? 70f : 56f, opacity));
        canvas.drawCircle(cx, cy, centerR, paint);

        // 6. Crisp directional chevron arrows on the 4 arms
        float arrowDist = half * 0.67f;
        float arrowSize = armHalf * 0.42f;
        float[] xs = {cx, cx + arrowDist, cx, cx - arrowDist};
        float[] ys = {cy - arrowDist, cy, cy + arrowDist, cy};
        for (int dir = 0; dir < 4; dir++) {
            float a = element.getDpadAnim(dir);
            int chevronColor = a > 0.25f ? SPECULAR_WHITE : blendColor(RIM_FROST, SPECULAR_WHITE, 0.55f);
            float chevronAlpha = (minimal ? 185f : 175f) + 80f * a;
            drawChevron(canvas, xs[dir], ys[dir], arrowSize, dir,
                    withAlpha(chevronColor, chevronAlpha, Math.min(1f, opacity + a * 0.25f)));
        }
    }

    private static void buildSculptedCrossPath(Path p, float cx, float cy, float h, float a, float tr, float ir) {
        p.reset();
        // Start top arm left side, going clockwise
        p.moveTo(cx - a, cy - h + tr);
        p.quadTo(cx - a, cy - h, cx - a + tr, cy - h);
        p.lineTo(cx + a - tr, cy - h);
        p.quadTo(cx + a, cy - h, cx + a, cy - h + tr);
        // Down to top-right inner corner
        p.lineTo(cx + a, cy - a - ir);
        p.quadTo(cx + a, cy - a, cx + a + ir, cy - a);
        // Right arm
        p.lineTo(cx + h - tr, cy - a);
        p.quadTo(cx + h, cy - a, cx + h, cy - a + tr);
        p.lineTo(cx + h, cy + a - tr);
        p.quadTo(cx + h, cy + a, cx + h - tr, cy + a);
        // Bottom-right inner corner
        p.lineTo(cx + a + ir, cy + a);
        p.quadTo(cx + a, cy + a, cx + a, cy + a + ir);
        // Bottom arm
        p.lineTo(cx + a, cy + h - tr);
        p.quadTo(cx + a, cy + h, cx + a - tr, cy + h);
        p.lineTo(cx - a + tr, cy + h);
        p.quadTo(cx - a, cy + h, cx - a, cy + h - tr);
        // Bottom-left inner corner
        p.lineTo(cx - a, cy + a + ir);
        p.quadTo(cx - a, cy + a, cx - a - ir, cy + a);
        // Left arm
        p.lineTo(cx - h + tr, cy + a);
        p.quadTo(cx - h, cy + a, cx - h, cy + a - tr);
        p.lineTo(cx - h, cy - a + tr);
        p.quadTo(cx - h, cy - a, cx - h + tr, cy - a);
        // Top-left inner corner
        p.lineTo(cx - a - ir, cy - a);
        p.quadTo(cx - a, cy - a, cx - a, cy - a - ir);
        p.close();
    }

    private void drawFixedStick(Canvas canvas, ControlElement element, Rect bounds, float opacity, boolean minimal) {
        float cx = bounds.centerX();
        float cy = bounds.centerY();
        float outer = Math.min(bounds.width(), bounds.height()) * 0.5f;
        float thumbX = element.getVisualStickX();
        float thumbY = element.getVisualStickY();
        float press = element.getPressAnim();
        int accent = resolveSemanticAccent(element, "");
        drawStickPrimitives(canvas, cx, cy, outer, thumbX, thumbY, press, element.getDeadZone(), accent, opacity, minimal);
    }

    private void drawDynamicStick(Canvas canvas, ControlElement element, Rect bounds, float opacity, boolean minimal) {
        int accent = resolveSemanticAccent(element, "");
        resetPaint();

        if (view.isEditMode()) {
            float corner = 16f * dp;
            rectF.set(bounds.left, bounds.top, bounds.right, bounds.bottom);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(withAlpha(accent, element.isSelected() ? 42 : 22, 1f));
            canvas.drawRoundRect(rectF, corner, corner, paint);

            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth((element.isSelected() ? 1.8f : 1.2f) * dp);
            paint.setPathEffect(dashedEffect);
            paint.setColor(withAlpha(accent, element.isSelected() ? 225 : 135, 1f));
            canvas.drawRoundRect(rectF, corner, corner, paint);
            paint.setPathEffect(null);

            // Subtle corner architectural brackets
            float bLen = Math.min(18f * dp, Math.min(bounds.width(), bounds.height()) * 0.14f);
            paint.setStrokeWidth(2.2f * dp);
            paint.setColor(withAlpha(SPECULAR_WHITE, element.isSelected() ? 220 : 120, 1f));
            drawCornerBrackets(canvas, bounds, bLen);

            // Preview ghost stick inside zone
            float previewR = element.getDynamicStickRadiusPixels() * 0.72f;
            float cx = bounds.centerX();
            float cy = bounds.centerY();
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1.1f * dp);
            paint.setColor(withAlpha(accent, 95, 1f));
            canvas.drawCircle(cx, cy, previewR, paint);
            canvas.drawCircle(cx, cy, previewR * 0.38f, paint);

            drawLabel(canvas, dynamicZoneLabel, cx, cy + previewR + 14f * dp,
                    bounds.width() * 0.85f, 13f * dp, withAlpha(SPECULAR_WHITE, 210, 1f));
        }

        if (!element.isDynamicStickActive()) return;
        float radius = element.getDynamicStickRadiusPixels();
        float cx = element.getDynamicAnchorX();
        float cy = element.getDynamicAnchorY();
        float thumbX = element.getDynamicThumbX();
        float thumbY = element.getDynamicThumbY();
        float liveOpacity = Math.max(opacity, Math.min(0.95f, view.getOverlayOpacity() * 1.1f));
        drawStickPrimitives(canvas, cx, cy, radius, thumbX, thumbY, 1f, element.getDeadZone(), accent, liveOpacity, minimal);
    }

    private void drawStickPrimitives(Canvas canvas, float cx, float cy, float outer,
                                     float thumbX, float thumbY, float press, float deadZone,
                                     int accent, float opacity, boolean minimal) {
        resetPaint();
        float dx = thumbX - cx;
        float dy = thumbY - cy;
        float dist = (float) Math.hypot(dx, dy);
        float mag = outer > 1f ? Math.min(1f, dist / outer) : 0f;

        // 1. Protective drop shadow halo
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2.5f * dp);
        paint.setColor(withAlpha(SHADOW_COLOR, minimal ? 44 : 68, opacity));
        canvas.drawCircle(cx, cy, outer + 0.6f * dp, paint);

        // 2. Outer circular basin
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(withAlpha(minimal ? MINIMAL_VEIL : GLASS_BODY,
                minimal ? (24f + 22f * press) : (96f + 36f * press), opacity));
        canvas.drawCircle(cx, cy, outer, paint);

        // 3. Outer precision rim
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth((minimal ? 1.25f : 1.1f) * dp);
        int outerRim = blendColor(RIM_FROST, accent, 0.55f * press);
        paint.setColor(withAlpha(outerRim, minimal ? (160f + 50f * press) : (104f + 78f * press), opacity));
        canvas.drawCircle(cx, cy, outer - 0.5f * dp, paint);

        // 4. Subtle 4 cardinal architectural tick marks (replaces Winlator's distracting thick inner circle!)
        float tickOuter = outer * 0.90f;
        float tickInner = outer * 0.80f;
        paint.setStrokeWidth(1.0f * dp);
        paint.setColor(withAlpha(RIM_FROST, minimal ? 88f : 72f, opacity));
        canvas.drawLine(cx, cy - tickOuter, cx, cy - tickInner, paint);
        canvas.drawLine(cx + tickOuter, cy, cx + tickInner, cy, paint);
        canvas.drawLine(cx, cy + tickOuter, cx, cy + tickInner, paint);
        canvas.drawLine(cx - tickOuter, cy, cx - tickInner, cy, paint);

        // 5. Luminous directional tilt arc along perimeter when tilted beyond deadzone
        if (mag > Math.max(0.08f, deadZone * 0.7f)) {
            float angleDeg = (float) Math.toDegrees(Math.atan2(dy, dx));
            float sweep = 52f + 34f * mag;
            arcRectF.set(cx - outer + 1.0f * dp, cy - outer + 1.0f * dp,
                    cx + outer - 1.0f * dp, cy + outer - 1.0f * dp);
            // Soft bloom arc
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(4.5f * dp);
            paint.setColor(withAlpha(accent, 78f * mag, Math.min(1f, opacity + 0.25f)));
            canvas.drawArc(arcRectF, angleDeg - sweep * 0.5f, sweep, false, paint);
            // Crisp core arc
            paint.setStrokeWidth(2.1f * dp);
            paint.setColor(withAlpha(blendColor(accent, SPECULAR_WHITE, 0.35f * mag),
                    220f * mag, Math.min(1f, opacity + 0.25f)));
            canvas.drawArc(arcRectF, angleDeg - sweep * 0.5f, sweep, false, paint);
        }

        // 6. Sculpted thumb cap
        float thumbR = outer * 0.40f;
        // Soft drop shadow beneath cap
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(withAlpha(SHADOW_COLOR, minimal ? 45 : 88, opacity));
        canvas.drawCircle(thumbX, thumbY + 1.8f * dp, thumbR * 1.04f, paint);

        // Cap body
        if (minimal) {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(withAlpha(blendColor(MINIMAL_VEIL, accent, 0.55f * press),
                    42f + 108f * press, opacity));
            canvas.drawCircle(thumbX, thumbY, thumbR, paint);
        } else {
            paint.setStyle(Paint.Style.FILL);
            int capFill = blendColor(GLASS_BODY_CAP, accent, 0.58f * press);
            paint.setColor(withAlpha(capFill, 178f + 56f * press, Math.min(1f, opacity + press * 0.2f)));
            canvas.drawCircle(thumbX, thumbY, thumbR, paint);

            // Top specular glass crescent on cap
            float capInset = 1.6f * dp;
            arcRectF.set(thumbX - thumbR + capInset, thumbY - thumbR + capInset,
                    thumbX + thumbR - capInset, thumbY + thumbR - capInset);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1.0f * dp);
            paint.setColor(withAlpha(SPECULAR_WHITE, 64f + 44f * press, opacity));
            canvas.drawArc(arcRectF, 210f, 120f, false, paint);
        }

        // Inner concave thumb dimple ring
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(0.95f * dp);
        paint.setColor(withAlpha(SPECULAR_WHITE, minimal ? (75f + 60f * press) : (48f + 54f * press), opacity));
        canvas.drawCircle(thumbX, thumbY, thumbR * 0.64f, paint);

        // Cap outer rim
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth((minimal ? 1.4f : 1.25f) * dp);
        int capRim = blendColor(RIM_FROST, SPECULAR_WHITE, 0.45f + 0.55f * press);
        paint.setColor(withAlpha(capRim, minimal ? (205f + 45f * press) : (152f + 98f * press),
                Math.min(1f, opacity + press * 0.2f)));
        canvas.drawCircle(thumbX, thumbY, thumbR - 0.5f * dp, paint);
    }

    private void drawTrackpad(Canvas canvas, ControlElement element, Rect bounds, float opacity, boolean minimal) {
        float press = element.getPressAnim();
        int accent = resolveSemanticAccent(element, "");
        float cornerR = Math.min(bounds.width(), bounds.height()) * 0.16f;
        rectF.set(bounds.left, bounds.top, bounds.right, bounds.bottom);
        resetPaint();

        drawCapsuleBody(canvas, rectF, cornerR, press, accent, false, false, opacity, minimal, 0);

        // Minimal corner guide ticks
        float bLen = Math.min(10f * dp, Math.min(bounds.width(), bounds.height()) * 0.14f);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1.2f * dp);
        paint.setColor(withAlpha(blendColor(RIM_FROST, accent, press), 110f + 95f * press, opacity));
        Rect insetBounds = new Rect(
                (int) (bounds.left + 8f * dp), (int) (bounds.top + 8f * dp),
                (int) (bounds.right - 8f * dp), (int) (bounds.bottom - 8f * dp));
        if (insetBounds.width() > bLen * 2.5f && insetBounds.height() > bLen * 2.5f) {
            drawCornerBrackets(canvas, insetBounds, bLen);
        }

        // Crisp vector mouse glyph in center
        float cx = bounds.centerX();
        float cy = bounds.centerY();
        float glyphSize = Math.min(bounds.width(), bounds.height()) * 0.36f;
        float mw = glyphSize * 0.56f;
        float mh = glyphSize * 0.84f;
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1.35f * dp);
        paint.setColor(withAlpha(blendColor(RIM_FROST, SPECULAR_WHITE, press), 125f + 115f * press, opacity));
        rectF.set(cx - mw * 0.5f, cy - mh * 0.5f, cx + mw * 0.5f, cy + mh * 0.5f);
        canvas.drawRoundRect(rectF, mw * 0.48f, mw * 0.48f, paint);
        canvas.drawLine(cx, cy - mh * 0.36f, cx, cy - mh * 0.12f, paint);
    }

    private void drawRangeButton(Canvas canvas, ControlElement element, Rect bounds, float opacity, boolean minimal) {
        ControlElement.Range range = element.getRange();
        RangeScroller scroller = element.getScrollerInternal();
        if (range == null || scroller == null) return;

        float press = element.getPressAnim();
        int accent = resolveSemanticAccent(element, "");
        float cornerR = Math.min(bounds.width(), bounds.height()) * 0.32f;
        rectF.set(bounds.left, bounds.top, bounds.right, bounds.bottom);
        resetPaint();

        drawCapsuleBody(canvas, rectF, cornerR, press * 0.4f, accent, false, false, opacity, minimal, 0);

        float elementSize = scroller.getElementSize();
        float scrollOffset = scroller.getScrollOffset();
        byte[] rangeIndex = scroller.getRangeIndex();
        boolean isPressingSegment = element.isFingerDown() && !scroller.isScrolling();
        Binding pressedBinding = scroller.getBinding();
        float maxTextSize = Math.min(bounds.height(), bounds.width()) * 0.42f;

        canvas.save();
        clipPath.reset();
        clipPath.addRoundRect(rectF, cornerR, cornerR, Path.Direction.CW);
        canvas.clipPath(clipPath);

        if (element.getOrientation() == 0) {
            float startX = bounds.left - (scrollOffset % elementSize);
            for (byte i = rangeIndex[0]; i < rangeIndex[1]; i++) {
                int index = i % range.max;
                String cellText = ControlElement.getRangeTextForIndexInternal(range, index);
                boolean segPressed = isPressingSegment
                        && pressedBinding == ControlElement.getRangeBindingForIndexInternal(range, index);
                if (startX < bounds.right && startX + elementSize > bounds.left) {
                    if (segPressed) {
                        paint.setStyle(Paint.Style.FILL);
                        paint.setColor(withAlpha(accent, 170f, Math.min(1f, opacity + 0.2f)));
                        canvas.drawRect(startX, bounds.top, startX + elementSize, bounds.bottom, paint);
                    }
                    // Subtle cell divider
                    if (startX > bounds.left + 2f) {
                        paint.setStyle(Paint.Style.STROKE);
                        paint.setStrokeWidth(0.8f * dp);
                        paint.setColor(withAlpha(RIM_FROST, 56f, opacity));
                        canvas.drawLine(startX, bounds.top + 5f * dp, startX, bounds.bottom - 5f * dp, paint);
                    }
                    drawLabel(canvas, cellText, startX + elementSize * 0.5f, bounds.centerY(),
                            elementSize * 0.78f, maxTextSize,
                            withAlpha(segPressed ? SPECULAR_WHITE : blendColor(RIM_FROST, SPECULAR_WHITE, 0.75f),
                                    segPressed ? 255f : 225f, opacity));
                }
                startX += elementSize;
            }
        } else {
            float startY = bounds.top - (scrollOffset % elementSize);
            for (byte i = rangeIndex[0]; i < rangeIndex[1]; i++) {
                int index = i % range.max;
                String cellText = ControlElement.getRangeTextForIndexInternal(range, index);
                boolean segPressed = isPressingSegment
                        && pressedBinding == ControlElement.getRangeBindingForIndexInternal(range, index);
                if (startY < bounds.bottom && startY + elementSize > bounds.top) {
                    if (segPressed) {
                        paint.setStyle(Paint.Style.FILL);
                        paint.setColor(withAlpha(accent, 170f, Math.min(1f, opacity + 0.2f)));
                        canvas.drawRect(bounds.left, startY, bounds.right, startY + elementSize, paint);
                    }
                    if (startY > bounds.top + 2f) {
                        paint.setStyle(Paint.Style.STROKE);
                        paint.setStrokeWidth(0.8f * dp);
                        paint.setColor(withAlpha(RIM_FROST, 56f, opacity));
                        canvas.drawLine(bounds.left + 5f * dp, startY, bounds.right - 5f * dp, startY, paint);
                    }
                    drawLabel(canvas, cellText, bounds.centerX(), startY + elementSize * 0.5f,
                            bounds.width() * 0.78f, maxTextSize,
                            withAlpha(segPressed ? SPECULAR_WHITE : blendColor(RIM_FROST, SPECULAR_WHITE, 0.75f),
                                    segPressed ? 255f : 225f, opacity));
                }
                startY += elementSize;
            }
        }
        canvas.restore();
    }

    private void drawDrawerEditIndicator(Canvas canvas, ControlElement element, Rect bounds) {
        resetPaint();
        float pad = 2.5f * dp;
        rectF.set(bounds.left - pad, bounds.top - pad, bounds.right + pad, bounds.bottom + pad);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1.2f * dp);
        paint.setPathEffect(dashedEffect);
        paint.setColor(0xBB94A3B8);
        if (element.getType() == ControlElement.Type.STICK
                || (element.getType() == ControlElement.Type.BUTTON && element.getShape() == ControlElement.Shape.CIRCLE)) {
            float r = Math.min(bounds.width(), bounds.height()) * 0.5f + pad;
            canvas.drawCircle(bounds.centerX(), bounds.centerY(), r, paint);
        } else {
            canvas.drawRoundRect(rectF, 8f * dp, 8f * dp, paint);
        }
        paint.setPathEffect(null);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xEED4BA8B);
        canvas.drawCircle(bounds.left + 4f * dp, bounds.top + 4f * dp, 3.0f * dp, paint);
    }

    private void drawFixedTouchZoneEditOverlay(Canvas canvas, ControlElement element) {
        Rect zone = element.getCustomTouchAreaRect();
        if (zone.isEmpty()) return;
        boolean sel = element.isSelected();
        resetPaint();
        rectF.set(zone.left, zone.top, zone.right, zone.bottom);
        float radius = 14f * dp;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(sel ? 0x2467C2FF : 0x12FFFFFF);
        canvas.drawRoundRect(rectF, radius, radius, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth((sel ? 1.6f : 1.1f) * dp);
        paint.setPathEffect(selectionDashEffect);
        paint.setColor(sel ? 0xCC67C2FF : 0x66FFFFFF);
        canvas.drawRoundRect(rectF, radius, radius, paint);
        paint.setPathEffect(null);
    }

    private void drawEditSelectionRing(Canvas canvas, ControlElement element, Rect bounds) {
        resetPaint();
        float pad = 4f * dp;
        rectF.set(bounds.left - pad, bounds.top - pad, bounds.right + pad, bounds.bottom + pad);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1.8f * dp);
        paint.setPathEffect(selectionDashEffect);
        paint.setColor(0xEED4BA8B);
        if (element.getType() == ControlElement.Type.STICK
                || (element.getType() == ControlElement.Type.BUTTON && element.getShape() == ControlElement.Shape.CIRCLE)) {
            float r = Math.min(bounds.width(), bounds.height()) * 0.5f + pad;
            canvas.drawCircle(bounds.centerX(), bounds.centerY(), r, paint);
        } else {
            canvas.drawRoundRect(rectF, 10f * dp, 10f * dp, paint);
        }
        paint.setPathEffect(null);
    }

    private void drawCornerBrackets(Canvas canvas, Rect r, float len) {
        // Top-left
        canvas.drawLine(r.left, r.top + len, r.left, r.top, paint);
        canvas.drawLine(r.left, r.top, r.left + len, r.top, paint);
        // Top-right
        canvas.drawLine(r.right - len, r.top, r.right, r.top, paint);
        canvas.drawLine(r.right, r.top, r.right, r.top + len, paint);
        // Bottom-left
        canvas.drawLine(r.left, r.bottom - len, r.left, r.bottom, paint);
        canvas.drawLine(r.left, r.bottom, r.left + len, r.bottom, paint);
        // Bottom-right
        canvas.drawLine(r.right - len, r.bottom, r.right, r.bottom, paint);
        canvas.drawLine(r.right, r.bottom, r.right, r.bottom - len, paint);
    }

    private static boolean isStartGlyph(Binding b0, int iconId) {
        return b0 == Binding.GAMEPAD_BUTTON_START || iconId == 15;
    }

    private static boolean isSelectGlyph(Binding b0, int iconId) {
        return b0 == Binding.GAMEPAD_BUTTON_SELECT || iconId == 16;
    }

    /** Crisp Xbox-style Menu (Start) 3-bar vector icon. */
    private void drawStartGlyph(Canvas canvas, float cx, float cy, float size, float press, int accent, float opacity) {
        resetPaint();
        float halfW = size * 0.48f;
        float gap = size * 0.30f;
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(1.6f * dp, size * 0.13f));
        paint.setColor(withAlpha(press > 0.35f ? SPECULAR_WHITE : blendColor(RIM_FROST, SPECULAR_WHITE, 0.72f),
                228f, Math.min(1f, opacity + press * 0.2f)));
        canvas.drawLine(cx - halfW, cy - gap, cx + halfW, cy - gap, paint);
        canvas.drawLine(cx - halfW, cy, cx + halfW, cy, paint);
        canvas.drawLine(cx - halfW, cy + gap, cx + halfW, cy + gap, paint);
    }

    /** Crisp Xbox-style View (Select) overlapping windows vector icon. */
    private void drawSelectGlyph(Canvas canvas, float cx, float cy, float size, float press, int accent, float opacity) {
        resetPaint();
        float boxW = size * 0.56f;
        float boxH = size * 0.46f;
        float shift = size * 0.14f;
        float r = size * 0.10f;
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(1.4f * dp, size * 0.11f));
        paint.setColor(withAlpha(press > 0.35f ? SPECULAR_WHITE : blendColor(RIM_FROST, SPECULAR_WHITE, 0.72f),
                228f, Math.min(1f, opacity + press * 0.2f)));
        // Front bottom-right box
        rectF.set(cx - boxW * 0.5f + shift, cy - boxH * 0.5f + shift,
                cx + boxW * 0.5f + shift, cy + boxH * 0.5f + shift);
        canvas.drawRoundRect(rectF, r, r, paint);
        // Back top-left L-outline
        float bl = cx - boxW * 0.5f - shift;
        float bt = cy - boxH * 0.5f - shift;
        float br = cx + boxW * 0.5f - shift;
        float bb = cy + boxH * 0.5f - shift;
        path.reset();
        path.moveTo(bl, bb - boxH * 0.20f);
        path.lineTo(bl, bt + r);
        path.quadTo(bl, bt, bl + r, bt);
        path.lineTo(br - boxW * 0.20f, bt);
        canvas.drawPath(path, paint);
    }

    private void drawChevron(Canvas canvas, float cx, float cy, float size, int direction, int color) {
        resetPaint();
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(1.7f * dp, size * 0.28f));
        paint.setColor(color);
        path.reset();
        float s = size * 0.78f;
        switch (direction) {
            case 0: // UP
                path.moveTo(cx - s, cy + s * 0.42f);
                path.lineTo(cx, cy - s * 0.52f);
                path.lineTo(cx + s, cy + s * 0.42f);
                break;
            case 1: // RIGHT
                path.moveTo(cx - s * 0.42f, cy - s);
                path.lineTo(cx + s * 0.52f, cy);
                path.lineTo(cx - s * 0.42f, cy + s);
                break;
            case 2: // DOWN
                path.moveTo(cx - s, cy - s * 0.42f);
                path.lineTo(cx, cy + s * 0.52f);
                path.lineTo(cx + s, cy - s * 0.42f);
                break;
            default: // LEFT
                path.moveTo(cx + s * 0.42f, cy - s);
                path.lineTo(cx - s * 0.52f, cy);
                path.lineTo(cx + s * 0.42f, cy + s);
                break;
        }
        canvas.drawPath(path, paint);
    }

    private void drawLabel(Canvas canvas, String text, float cx, float cy, float maxWidth, float maxSize, int color) {
        if (text == null || text.isEmpty()) return;
        textPaint.setColor(color);
        textPaint.setTextSize(maxSize);
        float measured = textPaint.measureText(text);
        if (measured > maxWidth && measured > 0f) {
            textPaint.setTextSize(maxSize * (maxWidth / measured));
        }
        float baseline = cy - (textPaint.descent() + textPaint.ascent()) * 0.5f;
        canvas.drawText(text, cx, baseline, textPaint);
    }

    private void drawSubLabel(Canvas canvas, String text, float cx, float cy, float maxWidth, float maxSize, int color) {
        if (text == null || text.isEmpty()) return;
        subTextPaint.setColor(color);
        subTextPaint.setTextSize(maxSize);
        float measured = subTextPaint.measureText(text);
        if (measured > maxWidth && measured > 0f) {
            subTextPaint.setTextSize(maxSize * (maxWidth / measured));
        }
        float baseline = cy - (subTextPaint.descent() + subTextPaint.ascent()) * 0.5f;
        canvas.drawText(text, cx, baseline, subTextPaint);
    }
}
