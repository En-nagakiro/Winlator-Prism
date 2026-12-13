package com.winlator.cmod.inputcontrols;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PointF;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.Rect;
import android.view.MotionEvent;

import androidx.core.graphics.ColorUtils;

import com.winlator.cmod.core.CubicBezierInterpolator;
import com.winlator.cmod.math.Mathf;
import com.winlator.cmod.widget.InputControlsView;
import com.winlator.cmod.widget.TouchpadView;
import com.winlator.cmod.winhandler.MouseEventFlags;
import com.winlator.cmod.winhandler.WinHandler;
import com.winlator.cmod.xserver.XServer;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.Arrays;

public class ControlElement {
    public static final float STICK_DEAD_ZONE = 0.15f;
    public static final float DPAD_DEAD_ZONE = 0.3f;
    public static final float STICK_SENSITIVITY = 2.0f;
    public static final float STICK_CROSS_ZONE = 0.3f;
    public static final float TRACKPAD_MIN_SPEED = 0.8f;
    public static final float TRACKPAD_MAX_SPEED = 20.0f;
    public static final byte TRACKPAD_ACCELERATION_THRESHOLD = 4;
    public static final short BUTTON_MIN_TIME_TO_KEEP_PRESSED = 300;
    public static final long TRACKPAD_IDLE_ZERO_DELAY_MS = 36L;
    public static final String ANCHOR_LEFT = "left";
    public static final String ANCHOR_RIGHT = "right";
    public static final String ANCHOR_CENTER = "center";
    public static final String ANCHOR_TOP_CENTER = "top_center";
    public static final String TIER_PRIMARY = "primary";
    public static final String TIER_SECONDARY = "secondary";
    public static final String TIER_UTILITY = "utility";
    public enum Type {
        BUTTON, D_PAD, RANGE_BUTTON, STICK, TRACKPAD, DYNAMIC_STICK;

        public static String[] names() {
            Type[] types = values();
            String[] names = new String[types.length];
            for (int i = 0; i < types.length; i++) names[i] = types[i].name().replace("_", "-");
            return names;
        }
    }
    public enum Shape {
        CIRCLE, RECT, ROUND_RECT, SQUARE;

        public static String[] names() {
            Shape[] shapes = values();
            String[] names = new String[shapes.length];
            for (int i = 0; i < shapes.length; i++) names[i] = shapes[i].name().replace("_", " ");
            return names;
        }
    }
    public enum Range {
        FROM_A_TO_Z(26), FROM_0_TO_9(10), FROM_F1_TO_F12(12), FROM_NP0_TO_NP9(10);
        public final byte max;

        Range(int max) {
            this.max = (byte)max;
        }

        public static String[] names() {
            Range[] ranges = values();
            String[] names = new String[ranges.length];
            for (int i = 0; i < ranges.length; i++) names[i] = ranges[i].name().replace("_", " ");
            return names;
        }
    }
    private final InputControlsView inputControlsView;
    private Type type = Type.BUTTON;
    private Shape shape = Shape.CIRCLE;
    private Binding[] bindings = {Binding.NONE, Binding.NONE, Binding.NONE, Binding.NONE};
    private float scale = 1.0f;
    private float deadZone = STICK_DEAD_ZONE;
    private float areaWidthRatio = 0.38f;
    private float areaHeightRatio = 0.64f;
    private float stickRadiusRatio = 0.14f;
    private float touchAreaWidthRatio = 0f;
    private float touchAreaHeightRatio = 0f;
    private float widthRatio = 0f;
    private float heightRatio = 0f;
    private boolean invisibleZone = false;
    private String anchor = null;
    private float normX = Float.NaN;
    private float normY = Float.NaN;
    private boolean useLayoutV2 = false;
    private float dynamicThumbX;
    private float dynamicThumbY;
    private short x;
    private short y;
    private boolean selected = false;
    private boolean toggleSwitch = false;
    private boolean inDrawer = false;
    private String tier = TIER_SECONDARY;
    private float opacity = 1.0f;
    private int customColor = 0; 
    private ColorFilter customColorFilter = null;
    private ColorFilter themeColorFilter = null;
    private int themeColorFilterColor = 1; 
    private boolean mouseMoveMode = false;
    private String customIconPath = null;
    private Bitmap customIconBitmap = null;
    private int currentPointerId = -1;
    private final Rect boundingBox = new Rect();
    private boolean[] states = new boolean[4];
    private boolean boundingBoxNeedsUpdate = true;
    private String text = "";
    private String subText = "";
    private byte iconId;
    private Range range;
    private byte orientation;
    private PointF currentPosition;
    private RangeScroller scroller;
    private CubicBezierInterpolator interpolator;
    private Object touchTime;
    // Prism smooth animation state (zero allocations per frame)
    private float pressAnim = 0f;
    private final float[] dpadAnim = new float[4];
    private float visualStickX = Float.NaN;
    private float visualStickY = Float.NaN;
    private boolean stickSpringActive = false;
    private final Runnable trackpadIdleZeroRunnable = this::resetTrackpadIdleOutput;

    public ControlElement(InputControlsView inputControlsView) {
        this.inputControlsView = inputControlsView;
    }

    private void reset() {
        setBinding(Binding.NONE);
        scroller = null;

        if (type == Type.STICK || type == Type.DYNAMIC_STICK) {
            if (bindings.length < 4) setBindingCount(4);
            bindings[0] = Binding.KEY_W;
            bindings[1] = Binding.KEY_D;
            bindings[2] = Binding.KEY_S;
            bindings[3] = Binding.KEY_A;
        }
        else if(type == Type.D_PAD){
            bindings[0] = Binding.GAMEPAD_DPAD_UP;
            bindings[1] = Binding.GAMEPAD_DPAD_RIGHT;
            bindings[2] = Binding.GAMEPAD_DPAD_DOWN;
            bindings[3] = Binding.GAMEPAD_DPAD_LEFT;
        }
        else if (type == Type.TRACKPAD) {
            bindings[0] = Binding.GAMEPAD_RIGHT_THUMB_UP;
            bindings[1] = Binding.GAMEPAD_RIGHT_THUMB_RIGHT;
            bindings[2] = Binding.GAMEPAD_RIGHT_THUMB_DOWN;
            bindings[3] = Binding.GAMEPAD_RIGHT_THUMB_LEFT;
        }
        else if (type == Type.RANGE_BUTTON) {
            scroller = new RangeScroller(inputControlsView, this);
        }

        text = "";
        subText = "";
        iconId = 0;
        range = null;
        boundingBoxNeedsUpdate = true;
    }

    public Type getType() {
        return type;
    }

    public void setType(Type type) {
        this.type = type;
        reset();
    }

    public int getBindingCount() {
        return bindings.length;
    }

    public int getFirstBindingIndex() {
        for (int i = 0; i < bindings.length; i++) if (bindings[i] != Binding.NONE) return i;
        return 0;
    }

    public int getLastBindingIndex() {
        int last = 0;
        for (int i = 0; i < bindings.length; i++) if (bindings[i] != Binding.NONE) last = i;
        return last;
    }

    public void setBindingCount(int bindingCount) {
        bindings = new Binding[bindingCount];
        setBinding(Binding.NONE);
        states = new boolean[bindingCount];
        boundingBoxNeedsUpdate = true;
    }

    public Shape getShape() {
        return shape;
    }

    public void setShape(Shape shape) {
        this.shape = shape;
        boundingBoxNeedsUpdate = true;
    }

    public Range getRange() {
        return range != null ? range : Range.FROM_A_TO_Z;
    }

    public void setRange(Range range) {
        this.range = range;
    }

    public byte getOrientation() {
        return orientation;
    }

    public void setOrientation(byte orientation) {
        this.orientation = orientation;
        boundingBoxNeedsUpdate = true;
    }

    public boolean isToggleSwitch() {
        return toggleSwitch;
    }

    public void setToggleSwitch(boolean toggleSwitch) {
        this.toggleSwitch = toggleSwitch;
    }

    public boolean isInDrawer() {
        return inDrawer;
    }

    public void setInDrawer(boolean inDrawer) {
        this.inDrawer = inDrawer;
    }

    public String getTier() {
        return tier;
    }

    public void setTier(String tier) {
        if (tier == null) {
            this.tier = TIER_SECONDARY;
            return;
        }
        String normalized = tier.trim().toLowerCase(java.util.Locale.ENGLISH);
        if (TIER_PRIMARY.equals(normalized)) {
            this.tier = TIER_PRIMARY;
        } else if (TIER_UTILITY.equals(normalized)) {
            this.tier = TIER_UTILITY;
        } else {
            this.tier = TIER_SECONDARY;
        }
    }

    public boolean isPrimaryTier() {
        return TIER_PRIMARY.equals(tier);
    }

    public boolean isUtilityTier() {
        return TIER_UTILITY.equals(tier);
    }

    public boolean isMouseMoveMode() {
        return mouseMoveMode;
    }

    public void setMouseMoveMode(boolean mouseMoveMode) {
        this.mouseMoveMode = mouseMoveMode;
    }

    public String getCustomIconPath() {
        return customIconPath;
    }

    public void setCustomIconPath(String path) {
        if (customIconBitmap != null) {
            customIconBitmap.recycle();
            customIconBitmap = null;
        }
        this.customIconPath = path;
    }

    public Binding getBindingAt(int index) {
        return index < bindings.length ? bindings[index] : Binding.NONE;
    }

    public void setBindingAt(int index, Binding binding) {
        if (index >= bindings.length) {
            int oldLength = bindings.length;
            bindings = Arrays.copyOf(bindings, index+1);
            Arrays.fill(bindings, oldLength, bindings.length, Binding.NONE);
            states = new boolean[bindings.length];
            boundingBoxNeedsUpdate = true;
        }
        bindings[index] = binding;
    }

    public void setBinding(Binding binding) {
        Arrays.fill(bindings, binding);
    }

    public float getScale() {
        return scale;
    }

    public void setScale(float scale) {
        this.scale = scale;
        boundingBoxNeedsUpdate = true;
    }

    public float getDeadZone() {
        return deadZone;
    }

    public void setDeadZone(float deadZone) {
        if (Float.isNaN(deadZone) || Float.isInfinite(deadZone)) return;
        this.deadZone = Math.max(0f, Math.min(0.5f, deadZone));
    }

    public float getAreaWidthRatio() { return areaWidthRatio; }
    public void setAreaWidthRatio(float value) {
        if (Float.isNaN(value) || Float.isInfinite(value)) return;
        areaWidthRatio = Math.max(0.15f, Math.min(1f, value));
        boundingBoxNeedsUpdate = true;
    }

    public float getAreaHeightRatio() { return areaHeightRatio; }
    public void setAreaHeightRatio(float value) {
        if (Float.isNaN(value) || Float.isInfinite(value)) return;
        areaHeightRatio = Math.max(0.15f, Math.min(1f, value));
        boundingBoxNeedsUpdate = true;
    }

    public float getStickRadiusRatio() { return stickRadiusRatio; }
    public void setStickRadiusRatio(float value) {
        if (Float.isNaN(value) || Float.isInfinite(value)) return;
        stickRadiusRatio = Math.max(0.05f, Math.min(0.3f, value));
    }

    public float getTouchAreaWidthRatio() { return touchAreaWidthRatio; }
    public void setTouchAreaWidthRatio(float value) {
        if (Float.isNaN(value) || Float.isInfinite(value)) return;
        touchAreaWidthRatio = value <= 0f ? 0f : Math.max(0.08f, Math.min(0.85f, value));
    }

    public float getTouchAreaHeightRatio() { return touchAreaHeightRatio; }
    public void setTouchAreaHeightRatio(float value) {
        if (Float.isNaN(value) || Float.isInfinite(value)) return;
        touchAreaHeightRatio = value <= 0f ? 0f : Math.max(0.08f, Math.min(0.85f, value));
    }

    public boolean hasCustomTouchArea() {
        return isFixedDirectionalControl() && (touchAreaWidthRatio > 0f || touchAreaHeightRatio > 0f);
    }

    public Rect getCustomTouchAreaRect() {
        Rect box = getBoundingBox();
        if (inputControlsView == null || !hasCustomTouchArea()) return new Rect(box);
        boolean v2 = isLayoutV2();
        int maxW = Math.max(1, inputControlsView.getMaxWidth());
        int maxH = Math.max(1, inputControlsView.getMaxHeight());
        int wSpan = Math.max(1, v2 ? inputControlsView.getSafeWidth() : maxW);
        int hSpan = Math.max(1, v2 ? inputControlsView.getSafeHeight() : maxH);
        int defaultW = Math.round(box.width() * FIXED_DIRECTIONAL_HOTZONE_MULTIPLIER);
        int defaultH = Math.round(box.height() * FIXED_DIRECTIONAL_HOTZONE_MULTIPLIER);
        int zoneW = touchAreaWidthRatio > 0f ? Math.max(box.width(), Math.round(wSpan * touchAreaWidthRatio)) : defaultW;
        int zoneH = touchAreaHeightRatio > 0f ? Math.max(box.height(), Math.round(hSpan * touchAreaHeightRatio)) : defaultH;
        int hw = zoneW / 2;
        int hh = zoneH / 2;
        int cx = box.centerX();
        int cy = box.centerY();
        int left = Math.max(0, Math.min(box.left, cx - hw));
        int top = Math.max(0, Math.min(box.top, cy - hh));
        int right = Math.min(maxW, Math.max(box.right, cx + hw));
        int bottom = Math.min(maxH, Math.max(box.bottom, cy + hh));
        return new Rect(left, top, right, bottom);
    }

    public float getWidthRatio() { return widthRatio; }
    public void setWidthRatio(float value) {
        if (Float.isNaN(value) || Float.isInfinite(value)) return;
        widthRatio = value <= 0f ? 0f : Math.max(0.15f, Math.min(1f, value));
        boundingBoxNeedsUpdate = true;
    }

    public float getHeightRatio() { return heightRatio; }
    public void setHeightRatio(float value) {
        if (Float.isNaN(value) || Float.isInfinite(value)) return;
        heightRatio = value <= 0f ? 0f : Math.max(0.15f, Math.min(1f, value));
        boundingBoxNeedsUpdate = true;
    }

    public boolean isInvisibleZone() {
        return invisibleZone || isBackgroundCameraZone();
    }

    public void setInvisibleZone(boolean invisibleZone) {
        this.invisibleZone = invisibleZone;
    }

    public boolean isBackgroundCameraZone() {
        return type == Type.TRACKPAD && widthRatio > 0f && heightRatio > 0f;
    }

    public boolean isBackgroundZone() {
        return type == Type.DYNAMIC_STICK || isBackgroundCameraZone();
    }

    public String getAnchor() {
        return anchor;
    }

    public void setAnchor(String anchor) {
        if (anchor == null || anchor.trim().isEmpty()) {
            this.anchor = null;
        } else {
            this.anchor = anchor.trim().toLowerCase(java.util.Locale.ENGLISH);
        }
    }

    public void setNormalizedPosition(float nx, float ny) {
        this.normX = nx;
        this.normY = ny;
    }

    private String resolveEffectiveAnchorForPixels(int safeLeft, int safeW) {
        if (anchor != null && !anchor.isEmpty()) return anchor;
        float ratio = (x - safeLeft) / (float) Math.max(1, safeW);
        if (ratio < 0.38f) return ANCHOR_LEFT;
        if (ratio > 0.62f) return ANCHOR_RIGHT;
        return ANCHOR_CENTER;
    }

    public void syncNormalizedPositionFromPixels() {
        if (inputControlsView == null) return;
        if (isLayoutV2()) {
            int safeLeft = inputControlsView.getSafeLeft();
            int safeTop = inputControlsView.getSafeTop();
            int safeRight = inputControlsView.getSafeRight();
            int safeW = Math.max(1, safeRight - safeLeft);
            int safeH = Math.max(1, inputControlsView.getSafeHeight());
            float designSpan = Math.max(1f, inputControlsView.getDesignSpan());
            if (isBackgroundZone()) {
                normX = (x - safeLeft) / (float) safeW;
            } else {
                String effectiveAnchor = resolveEffectiveAnchorForPixels(safeLeft, safeW);
                if (anchor == null || anchor.isEmpty()) {
                    anchor = effectiveAnchor;
                }
                if (ANCHOR_LEFT.equals(effectiveAnchor)) {
                    normX = (x - safeLeft) / designSpan;
                } else if (ANCHOR_RIGHT.equals(effectiveAnchor)) {
                    normX = 1f - (safeRight - x) / designSpan;
                } else {
                    normX = 0.5f + (x - (safeLeft + safeW * 0.5f)) / designSpan;
                }
            }
            normY = (y - safeTop) / (float) safeH;
        } else {
            int maxW = Math.max(1, inputControlsView.getMaxWidth());
            int maxH = Math.max(1, inputControlsView.getMaxHeight());
            normX = (float) x / maxW;
            normY = (float) y / maxH;
        }
    }

    public void invalidateBoundingBox() {
        this.boundingBoxNeedsUpdate = true;
    }

    private boolean isLayoutV2() {
        if (useLayoutV2) return true;
        ControlsProfile profile = inputControlsView != null ? inputControlsView.getProfile() : null;
        return profile != null && profile.getLayoutVersion() >= ControlsProfile.LAYOUT_VERSION_V2;
    }

    public void applyNormalizedPosition(ControlsProfile profile) {
        if (Float.isNaN(normX) || Float.isNaN(normY) || inputControlsView == null) return;
        boolean v2 = profile != null && profile.getLayoutVersion() >= ControlsProfile.LAYOUT_VERSION_V2;
        this.useLayoutV2 = v2;
        if (!v2) {
            setX((int)(normX * inputControlsView.getMaxWidth()));
            setY((int)(normY * inputControlsView.getMaxHeight()));
            return;
        }

        int safeLeft = inputControlsView.getSafeLeft();
        int safeTop = inputControlsView.getSafeTop();
        int safeRight = inputControlsView.getSafeRight();
        int safeBottom = inputControlsView.getSafeBottom();
        int safeW = Math.max(1, safeRight - safeLeft);
        int safeH = Math.max(1, safeBottom - safeTop);
        float designSpan = inputControlsView.getDesignSpan();

        float px;
        float py = safeTop + normY * safeH;
        if (isBackgroundZone()) {
            px = safeLeft + normX * safeW;
        } else {
            String resolvedAnchor = anchor;
            if (resolvedAnchor == null) {
                if (normX < 0.38f) resolvedAnchor = ANCHOR_LEFT;
                else if (normX > 0.62f) resolvedAnchor = ANCHOR_RIGHT;
                else resolvedAnchor = ANCHOR_CENTER;
            }
            if (ANCHOR_LEFT.equals(resolvedAnchor)) {
                px = safeLeft + normX * designSpan;
            } else if (ANCHOR_RIGHT.equals(resolvedAnchor)) {
                px = safeRight - (1f - normX) * designSpan;
            } else {
                px = safeLeft + safeW * 0.5f + (normX - 0.5f) * designSpan;
            }
        }

        setX(Math.round(px));
        setY(Math.round(py));

        if (!isBackgroundZone()) {
            boundingBoxNeedsUpdate = true;
            Rect box = computeBoundingBox();
            int halfW = box.width() / 2;
            int halfH = box.height() / 2;
            int margin = Math.max(4, Math.round(inputControlsView.getLayoutUnit() * 0.35f));
            int minX = safeLeft + halfW + margin;
            int maxX = safeRight - halfW - margin;
            int minY = safeTop + halfH + margin;
            int maxY = safeBottom - halfH - margin;
            int clampedX = minX <= maxX ? Math.max(minX, Math.min(maxX, x)) : (safeLeft + safeRight) / 2;
            int clampedY = minY <= maxY ? Math.max(minY, Math.min(maxY, y)) : (safeTop + safeBottom) / 2;
            if (clampedX != x || clampedY != y) {
                setX(clampedX);
                setY(clampedY);
                computeBoundingBox();
            }
        } else {
            boundingBoxNeedsUpdate = true;
            computeBoundingBox();
        }
    }

    public boolean isDynamicStickActive() {
        return type == Type.DYNAMIC_STICK && currentPointerId != -1;
    }

    public int getDynamicStickRadiusPixels() {
        if (isLayoutV2()) {
            return Math.max(1, (int)(Math.min(inputControlsView.getSafeWidth(),
                    inputControlsView.getSafeHeight()) * stickRadiusRatio * scale));
        }
        return Math.max(1, (int)(Math.min(inputControlsView.getMaxWidth(),
                inputControlsView.getMaxHeight()) * stickRadiusRatio * scale));
    }

    public float getOpacity() {
        return opacity;
    }

    public void setOpacity(float opacity) {
        this.opacity = Math.max(0f, Math.min(1f, opacity));
    }

    public short getX() {
        return x;
    }

    public void setX(int x) {
        this.x = (short)x;
        boundingBoxNeedsUpdate = true;
    }

    public short getY() {
        return y;
    }

    public void setY(int y) {
        this.y = (short)y;
        boundingBoxNeedsUpdate = true;
    }

    public boolean isSelected() {
        return selected;
    }

    public void setSelected(boolean selected) {
        this.selected = selected;
    }

    public String getText() {
        return text;
    }

    public void setText(String text) {
        this.text = text != null ? text : "";
    }

    public String getSubText() {
        return subText;
    }

    public void setSubText(String subText) {
        this.subText = subText != null ? subText.trim() : "";
    }

    public byte getIconId() {
        return iconId;
    }

    public void setIconId(int iconId) {
        this.iconId = (byte)iconId;
    }

    public int getCustomColor() {
        return customColor;
    }

    public void setCustomColor(int customColor) {
        this.customColor = customColor;
        this.customColorFilter = customColor != 0 ? new PorterDuffColorFilter(customColor, PorterDuff.Mode.SRC_IN) : null;
    }

    public boolean hasCustomColor() {
        return customColor != 0;
    }

    public Rect getBoundingBox() {
        if (boundingBoxNeedsUpdate) computeBoundingBox();
        return boundingBox;
    }

    public static final float FIXED_DIRECTIONAL_HOTZONE_MULTIPLIER = 1.65f;

    private Rect computeBoundingBox() {
        boolean v2 = isLayoutV2();
        float unit;
        if (v2) {
            unit = inputControlsView.getLayoutUnit();
        } else {
            float snap = inputControlsView.getSnappingSize();
            int maxW = inputControlsView.getMaxWidth();
            int maxH = inputControlsView.getMaxHeight();
            if (maxH > 0 && maxW > maxH) {
                float heightCapped = Math.max(6f, (maxH * (16f / 9f)) / 100f);
                unit = Math.min(snap, heightCapped);
            } else {
                unit = snap;
            }
        }
        float halfWidth = 0f;
        float halfHeight = 0f;

        switch (type) {
            case BUTTON:
                switch (shape) {
                    case RECT:
                    case ROUND_RECT:
                        halfWidth = v2 ? (unit * 3.8f) : (unit * 4f);
                        halfHeight = v2 ? (unit * 2.5f) : (unit * 2f);
                        break;
                    case SQUARE:
                        halfWidth = v2 ? (unit * 2.8f) : (unit * 2.5f);
                        halfHeight = v2 ? (unit * 2.8f) : (unit * 2.5f);
                        break;
                    case CIRCLE:
                        halfWidth = unit * 3f;
                        halfHeight = unit * 3f;
                        break;
                }
                break;
            case D_PAD: {
                halfWidth = v2 ? (unit * 6.2f) : (unit * 8f);
                halfHeight = v2 ? (unit * 6.2f) : (unit * 8f);
                break;
            }
            case DYNAMIC_STICK: {
                int wSpan = v2 ? inputControlsView.getSafeWidth() : inputControlsView.getMaxWidth();
                int hSpan = v2 ? inputControlsView.getSafeHeight() : inputControlsView.getMaxHeight();
                halfWidth = wSpan * areaWidthRatio * 0.5f;
                halfHeight = hSpan * areaHeightRatio * 0.5f;
                break;
            }
            case TRACKPAD: {
                if (isBackgroundCameraZone()) {
                    int wSpan = v2 ? inputControlsView.getSafeWidth() : inputControlsView.getMaxWidth();
                    int hSpan = v2 ? inputControlsView.getSafeHeight() : inputControlsView.getMaxHeight();
                    halfWidth = wSpan * widthRatio * 0.5f;
                    halfHeight = hSpan * heightRatio * 0.5f;
                } else {
                    halfWidth = v2 ? (unit * 5.6f) : (unit * 6f);
                    halfHeight = v2 ? (unit * 5.6f) : (unit * 6f);
                }
                break;
            }
            case STICK: {
                halfWidth = v2 ? (unit * 5.6f) : (unit * 6f);
                halfHeight = v2 ? (unit * 5.6f) : (unit * 6f);
                break;
            }
            case RANGE_BUTTON: {
                halfWidth = unit * ((bindings.length * 4) / 2f);
                halfHeight = v2 ? (unit * 2.4f) : (unit * 2f);

                if (orientation == 1) {
                    float tmp = halfWidth;
                    halfWidth = halfHeight;
                    halfHeight = tmp;
                }
                break;
            }
        }

        if (!isBackgroundZone()) {
            halfWidth *= scale;
            halfHeight *= scale;
        }
        int hw = Math.round(halfWidth);
        int hh = Math.round(halfHeight);
        boundingBox.set(x - hw, y - hh, x + hw, y + hh);
        boundingBoxNeedsUpdate = false;
        return boundingBox;
    }

    private String getBindingTextAt(int index) {
        Binding binding = getBindingAt(index);
        String text = binding.toString().replace("NUMPAD ", "NP").replace("BUTTON ", "");
        if (text.length() > 7) {
            String[] parts = text.split(" ");
            StringBuilder sb = new StringBuilder();
            for (String part : parts) sb.append(part.charAt(0));
            return (binding.isMouse() ? "M" : "")+ sb;
        }
        else return text;
    }

    private String getDisplayText() {
        if (text != null && !text.isEmpty()) {
            return text;
        }
        else if (type == Type.BUTTON) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < bindings.length; i++) {
                if (bindings[i] != Binding.NONE) {
                    if (sb.length() > 0) sb.append("+");
                    sb.append(getBindingTextAt(i));
                }
            }
            return sb.length() > 0 ? sb.toString() : getBindingTextAt(0);
        }
        else return getBindingTextAt(0);
    }

    private static float getTextSizeForWidth(Paint paint, String text, float desiredWidth) {
        final byte testTextSize = 48;
        paint.setTextSize(testTextSize);
        return testTextSize * desiredWidth / paint.measureText(text);
    }

    private static String getRangeTextForIndex(Range range, int index) {
        String text = "";
        switch (range) {
            case FROM_A_TO_Z:
                text = String.valueOf((char)(65 + index));
                break;
            case FROM_0_TO_9:
                text = String.valueOf((index + 1) % 10);
                break;
            case FROM_F1_TO_F12:
                text = "F"+(index + 1);
                break;
            case FROM_NP0_TO_NP9:
                text = "NP"+((index + 1) % 10);
                break;
        }
        return text;
    }

    private static Binding getRangeBindingForIndex(Range range, int index) {
        switch (range) {
            case FROM_A_TO_Z:
                return Binding.valueOf("KEY_"+((char)(65 + index)));
            case FROM_0_TO_9:
                return Binding.valueOf("KEY_"+((index + 1) % 10));
            case FROM_F1_TO_F12:
                return Binding.valueOf("KEY_F"+(index + 1));
            case FROM_NP0_TO_NP9:
                return Binding.valueOf("KEY_KP_"+((index + 1) % 10));
            default:
                return Binding.NONE;
        }
    }

    private static int rgba(int a, int r, int g, int b) {
        return ((a & 0xff) << 24) | ((r & 0xff) << 16) | ((g & 0xff) << 8) | (b & 0xff);
    }

    
    
    
    private float getEffectiveOpacity() {
        float base = opacity * inputControlsView.getOverlayOpacity();
        if (inputControlsView.isEditMode()) return Math.max(0.35f, base);
        float idleMul = (currentPointerId != -1) ? 1.0f : inputControlsView.getFadeMultiplierForElement(this);
        return base * idleMul;
    }

    public float getRenderOpacity() {
        return getEffectiveOpacity();
    }

    public float getPressAnim() {
        return pressAnim;
    }

    public float getDpadAnim(int dir) {
        return (dir >= 0 && dir < 4) ? dpadAnim[dir] : 0f;
    }

    public boolean isFingerDown() {
        return currentPointerId != -1;
    }

    public int getCurrentPointerId() {
        return currentPointerId;
    }

    public boolean isSlideEligibleButton() {
        return type == Type.BUTTON && !mouseMoveMode && !toggleSwitch;
    }

    public float getVisualStickX() {
        Rect b = getBoundingBox();
        if (currentPointerId != -1 && currentPosition != null) return currentPosition.x;
        if (stickSpringActive && !Float.isNaN(visualStickX)) return visualStickX;
        return b.centerX();
    }

    public float getVisualStickY() {
        Rect b = getBoundingBox();
        if (currentPointerId != -1 && currentPosition != null) return currentPosition.y;
        if (stickSpringActive && !Float.isNaN(visualStickY)) return visualStickY;
        return b.centerY();
    }

    public float getDynamicAnchorX() {
        return currentPosition != null ? currentPosition.x : x;
    }

    public float getDynamicAnchorY() {
        return currentPosition != null ? currentPosition.y : y;
    }

    public float getDynamicThumbX() {
        return dynamicThumbX;
    }

    public float getDynamicThumbY() {
        return dynamicThumbY;
    }

    public String getDisplayTextInternal() {
        return getDisplayText();
    }

    public RangeScroller getScrollerInternal() {
        return scroller;
    }

    public static String getRangeTextForIndexInternal(Range range, int index) {
        return getRangeTextForIndex(range, index);
    }

    public static Binding getRangeBindingForIndexInternal(Range range, int index) {
        return getRangeBindingForIndex(range, index);
    }

    public void drawIconInternal(Canvas canvas, float cx, float cy, float width, float height, int iconId) {
        drawIcon(canvas, cx, cy, width, height, iconId);
    }

    /**
     * Advances press, D-Pad direction glow, and stick return-to-center spring animations.
     * Returns true ONLY if another frame is needed; guarantees 0% CPU usage when idle.
     */
    public boolean stepAnimations(float dtSec) {
        boolean dirty = false;
        float targetPress = (!inputControlsView.isEditMode() && currentPointerId != -1) ? 1f : 0f;
        if (Math.abs(pressAnim - targetPress) > 0.005f) {
            float speed = targetPress > pressAnim ? 28f : 12f;
            float factor = 1f - (float) Math.exp(-speed * dtSec);
            pressAnim += (targetPress - pressAnim) * factor;
            if (Math.abs(pressAnim - targetPress) <= 0.005f) pressAnim = targetPress;
            else dirty = true;
        } else {
            pressAnim = targetPress;
        }

        if (type == Type.D_PAD) {
            for (int i = 0; i < 4; i++) {
                float target = (states.length > i && states[i]) ? 1f : 0f;
                if (Math.abs(dpadAnim[i] - target) > 0.005f) {
                    float speed = target > dpadAnim[i] ? 30f : 14f;
                    float factor = 1f - (float) Math.exp(-speed * dtSec);
                    dpadAnim[i] += (target - dpadAnim[i]) * factor;
                    if (Math.abs(dpadAnim[i] - target) <= 0.005f) dpadAnim[i] = target;
                    else dirty = true;
                } else {
                    dpadAnim[i] = target;
                }
            }
        }

        if (type == Type.STICK && stickSpringActive) {
            Rect b = getBoundingBox();
            float cx = b.centerX();
            float cy = b.centerY();
            if (currentPointerId != -1 || Float.isNaN(visualStickX) || Float.isNaN(visualStickY)) {
                stickSpringActive = false;
            } else {
                float factor = 1f - (float) Math.exp(-22f * dtSec);
                visualStickX += (cx - visualStickX) * factor;
                visualStickY += (cy - visualStickY) * factor;
                if (Math.hypot(cx - visualStickX, cy - visualStickY) < 0.75f) {
                    visualStickX = cx;
                    visualStickY = cy;
                    stickSpringActive = false;
                } else {
                    dirty = true;
                }
            }
        }
        return dirty;
    }

    
    
    
    private int withAlpha(int color, int alpha) {
        int scaledAlpha = (int)(alpha * getEffectiveOpacity());
        if (scaledAlpha < 0) scaledAlpha = 0;
        if (scaledAlpha > 255) scaledAlpha = 255;
        return (color & 0x00ffffff) | ((scaledAlpha & 0xff) << 24);
    }

    // Keep only the live stick feedback legible with a translucent overlay.
    // The existing draw calls and dirty regions remain unchanged.
    private int withStickFeedbackAlpha(int color, int alpha) {
        float effectiveOpacity = getEffectiveOpacity();
        if (opacity > 0f && inputControlsView.getOverlayOpacity() > 0f)
            effectiveOpacity = Math.max(effectiveOpacity, 0.7f);
        int scaledAlpha = Math.min(255, (int)(alpha * effectiveOpacity));
        return (color & 0x00ffffff) | (scaledAlpha << 24);
    }

    private static final int WINLATOR_BLUE = 0xff2184ff;
    private static final int DARK_SURFACE = 0xff06111d;
    private static final int EDGE_SOFT = 0xff7fa8d8;

    
    
    private int getThemeColor() {
        if (customColor != 0) return customColor;
        ControlsProfile profile = inputControlsView.getProfile();
        int schemeColor = profile != null ? profile.getThemeColor() : 0;
        return schemeColor != 0 ? schemeColor : 0xffffffff;
    }

    private boolean isVisuallyPressed() {
        return selected || currentPointerId != -1;
    }

    private Rect expandedBounds(Rect rect, int padding) {
        return new Rect(rect.left - padding, rect.top - padding, rect.right + padding, rect.bottom + padding);
    }

    private void invalidateSelf() {
        Rect rect = new Rect(getBoundingBox());
        if (inputControlsView.isEditMode() && hasCustomTouchArea()) {
            rect.union(getCustomTouchAreaRect());
        }
        int pad = Math.max(4, inputControlsView.getSnappingSize() * 2);
        if (type == Type.STICK) pad = Math.max(pad, rect.width() / 4);
        if (type == Type.DYNAMIC_STICK) pad = Math.max(pad, getDynamicStickRadiusPixels() * 2);
        inputControlsView.invalidateElement(expandedBounds(rect, pad));
    }

    private void invalidateDynamicThumb(float oldX, float oldY, float newX, float newY) {
        int radius = getDynamicStickRadiusPixels();
        int pad = (int)(radius * 0.6f) + 16;
        if (currentPosition != null) {
            int cx = (int) currentPosition.x;
            int cy = (int) currentPosition.y;
            int fullPad = radius + (int)(radius * 0.5f) + 20;
            inputControlsView.invalidate(cx - fullPad, cy - fullPad, cx + fullPad, cy + fullPad);
            return;
        }
        inputControlsView.invalidate((int)Math.floor(Math.min(oldX, newX)) - pad,
                (int)Math.floor(Math.min(oldY, newY)) - pad,
                (int)Math.ceil(Math.max(oldX, newX)) + pad,
                (int)Math.ceil(Math.max(oldY, newY)) + pad);
    }

    private void setupPaint(Paint paint, Paint.Style style, int color, float strokeWidth) {
        paint.setStyle(style);
        paint.setColor(color);
        paint.setStrokeWidth(strokeWidth);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setColorFilter(null);
        paint.setAntiAlias(true);
    }

    private void drawCenteredText(Canvas canvas, String text, float cx, float cy, float maxWidth, float maxSize, int color) {
        Paint paint = inputControlsView.getPaint();
        int alpha = (color >>> 24) & 0xff;
        setupPaint(paint, Paint.Style.FILL, withAlpha(color, alpha), 0);
        paint.setTextSize(Math.min(getTextSizeForWidth(paint, text, maxWidth), maxSize));
        canvas.drawText(text, cx, cy - ((paint.descent() + paint.ascent()) * 0.5f), paint);
    }

    private int colorForText(String text) {
        return getThemeColor();
    }

    private void drawSoftRoundRect(Canvas canvas, float left, float top, float right, float bottom, float radius, boolean active) {
        Paint paint = inputControlsView.getPaint();

        
        setupPaint(paint, Paint.Style.STROKE, withAlpha(getThemeColor(), active ? 64 : 16), Math.max(1f, inputControlsView.getSnappingSize() * 0.55f * scale));
        canvas.drawRoundRect(left, top, right, bottom, radius, radius, paint);

        setupPaint(paint, Paint.Style.STROKE, withAlpha(EDGE_SOFT, active ? 70 : 28), Math.max(1f, inputControlsView.getSnappingSize() * 0.22f * scale));
        canvas.drawRoundRect(left, top, right, bottom, radius, radius, paint);

        setupPaint(paint, Paint.Style.FILL, active ? withAlpha(getThemeColor(), 190) : withAlpha(DARK_SURFACE, 135), 0);
        canvas.drawRoundRect(left, top, right, bottom, radius, radius, paint);

        
        float inset = Math.max(1f, inputControlsView.getSnappingSize() * 0.35f * scale);
        setupPaint(paint, Paint.Style.STROKE, withAlpha(0xffffffff, active ? 58 : 24), Math.max(1f, inputControlsView.getSnappingSize() * 0.08f * scale));
        canvas.drawRoundRect(left + inset, top + inset, right - inset, bottom - inset, Math.max(0, radius - inset), Math.max(0, radius - inset), paint);
    }

    private void drawSoftCircle(Canvas canvas, float cx, float cy, float radius, boolean active, int accentColor, boolean fillActive) {
        Paint paint = inputControlsView.getPaint();

        setupPaint(paint, Paint.Style.STROKE, withAlpha(getThemeColor(), active ? 72 : 18), Math.max(1f, inputControlsView.getSnappingSize() * 0.55f * scale));
        canvas.drawCircle(cx, cy, radius, paint);

        setupPaint(paint, Paint.Style.STROKE, withAlpha(EDGE_SOFT, active ? 74 : 30), Math.max(1f, inputControlsView.getSnappingSize() * 0.20f * scale));
        canvas.drawCircle(cx, cy, radius, paint);

        setupPaint(paint, Paint.Style.FILL, active && fillActive ? withAlpha(accentColor, 190) : withAlpha(DARK_SURFACE, 140), 0);
        canvas.drawCircle(cx, cy, radius, paint);

        setupPaint(paint, Paint.Style.STROKE, withAlpha(0xffffffff, active ? 44 : 18), Math.max(1f, inputControlsView.getSnappingSize() * 0.08f * scale));
        canvas.drawCircle(cx, cy, radius * 0.88f, paint);
    }

    private void drawTriangle(Canvas canvas, float cx, float cy, float size, int direction, int color) {
        Paint paint = inputControlsView.getPaint();
        Path path = inputControlsView.getPath();
        path.reset();

        if (direction == 0) { 
            path.moveTo(cx, cy - size);
            path.lineTo(cx - size * 0.85f, cy + size * 0.65f);
            path.lineTo(cx + size * 0.85f, cy + size * 0.65f);
        }
        else if (direction == 1) { 
            path.moveTo(cx + size, cy);
            path.lineTo(cx - size * 0.65f, cy - size * 0.85f);
            path.lineTo(cx - size * 0.65f, cy + size * 0.85f);
        }
        else if (direction == 2) { 
            path.moveTo(cx, cy + size);
            path.lineTo(cx - size * 0.85f, cy - size * 0.65f);
            path.lineTo(cx + size * 0.85f, cy - size * 0.65f);
        }
        else { 
            path.moveTo(cx - size, cy);
            path.lineTo(cx + size * 0.65f, cy - size * 0.85f);
            path.lineTo(cx + size * 0.65f, cy + size * 0.85f);
        }
        path.close();

        setupPaint(paint, Paint.Style.FILL, color, 0);
        canvas.drawPath(path, paint);
    }

    private void drawDPadPiece(Canvas canvas, float cx, float cy, float size, int direction, boolean active) {
        float radius = size * 0.28f;
        drawSoftRoundRect(canvas, cx - size * 0.5f, cy - size * 0.5f, cx + size * 0.5f, cy + size * 0.5f, radius, active);
        drawTriangle(canvas, cx, cy, size * 0.22f, direction, active ? withAlpha(0xffffffff, 255) : withAlpha(getThemeColor(), 255));
    }

    private void drawMouseGlyph(Canvas canvas, float cx, float cy, float size, int color) {
        Paint paint = inputControlsView.getPaint();
        float w = size * 0.42f;
        float h = size * 0.62f;
        float r = w * 0.5f;
        setupPaint(paint, Paint.Style.STROKE, color, Math.max(1f, size * 0.035f));
        canvas.drawRoundRect(cx - w * 0.5f, cy - h * 0.5f, cx + w * 0.5f, cy + h * 0.5f, r, r, paint);
        canvas.drawLine(cx, cy - h * 0.48f, cx, cy - h * 0.15f, paint);
    }

    public void draw(Canvas canvas) {
        if (isBackgroundCameraZone()) {
            if (!inputControlsView.isEditMode()) return;
            drawCameraZoneEditorOverlay(canvas);
            return;
        }
        int style = inputControlsView.getControlsStyle();
        if (style != PrismControlsConfig.STYLE_CLASSIC) {
            inputControlsView.getPrismRenderer().drawElement(canvas, this, style);
            return;
        }
        drawClassic(canvas);
    }

    private void drawCameraZoneEditorOverlay(Canvas canvas) {
        int snappingSize = Math.max(1, inputControlsView.getSnappingSize());
        Paint paint = inputControlsView.getPaint();
        Rect box = getBoundingBox();
        float corner = snappingSize * 1.5f;
        int accent = getThemeColor();
        setupPaint(paint, Paint.Style.FILL, withAlpha(accent, selected ? 44 : 20), 0);
        canvas.drawRoundRect(box.left, box.top, box.right, box.bottom, corner, corner, paint);
        setupPaint(paint, Paint.Style.STROKE, withAlpha(accent, selected ? 210 : 105),
                Math.max(1f, snappingSize * 0.15f));
        canvas.drawRoundRect(box.left, box.top, box.right, box.bottom, corner, corner, paint);
        String label = (text != null && !text.isEmpty()) ? text : "滑屏视角区";
        drawCenteredText(canvas, label, box.centerX(), box.centerY(),
                box.width() * 0.8f, snappingSize * 1.8f, withAlpha(accent, 210));
    }

    private void drawClassic(Canvas canvas) {
        int snappingSize = inputControlsView.getSnappingSize();
        Paint paint = inputControlsView.getPaint();
        Rect boundingBox = getBoundingBox();
        float strokeWidth = Math.max(1f, snappingSize * 0.16f * scale);
        boolean active = isVisuallyPressed();

        if (inputControlsView.isEditMode() && hasCustomTouchArea()) {
            Rect zone = getCustomTouchAreaRect();
            float corner = snappingSize * 1.2f;
            int accent = getThemeColor();
            setupPaint(paint, Paint.Style.FILL, withAlpha(accent, selected ? 34 : 16), 0);
            canvas.drawRoundRect(zone.left, zone.top, zone.right, zone.bottom, corner, corner, paint);
            setupPaint(paint, Paint.Style.STROKE, withAlpha(accent, selected ? 185 : 95),
                    Math.max(1f, snappingSize * 0.12f));
            canvas.drawRoundRect(zone.left, zone.top, zone.right, zone.bottom, corner, corner, paint);
        }

        switch (type) {
            case BUTTON: {
                float cx = boundingBox.centerX();
                float cy = boundingBox.centerY();
                float w = boundingBox.width();
                float h = boundingBox.height();

                String label = getDisplayText();
                int accent = colorForText(label);
                boolean faceButton = "A".equalsIgnoreCase(label) || "B".equalsIgnoreCase(label) || "X".equalsIgnoreCase(label) || "Y".equalsIgnoreCase(label);

                switch (shape) {
                    case CIRCLE: {
                        
                        drawSoftCircle(canvas, cx, cy, w * 0.5f, active, accent, true);
                        break;
                    }
                    case RECT:
                    case ROUND_RECT: {
                        float radius = h * 0.45f;
                        drawSoftRoundRect(canvas, boundingBox.left, boundingBox.top, boundingBox.right, boundingBox.bottom, radius, active);
                        break;
                    }
                    case SQUARE: {
                        float radius = snappingSize * 1.05f * scale;
                        drawSoftRoundRect(canvas, boundingBox.left, boundingBox.top, boundingBox.right, boundingBox.bottom, radius, active);
                        break;
                    }
                }

                if (toggleSwitch && selected && !inputControlsView.isEditMode()) {
                    float ringStroke = Math.max(2f, snappingSize * 0.24f * scale);
                    setupPaint(paint, Paint.Style.STROKE, withAlpha(accent, 235), ringStroke);
                    if (shape == Shape.CIRCLE) {
                        canvas.drawCircle(cx, cy, w * 0.5f + ringStroke * 0.35f, paint);
                    } else {
                        float r = shape == Shape.SQUARE ? snappingSize * 1.05f * scale : h * 0.45f;
                        canvas.drawRoundRect(boundingBox.left, boundingBox.top,
                                boundingBox.right, boundingBox.bottom, r, r, paint);
                    }
                }

                if (iconId > 0 || customIconPath != null) {
                    drawIcon(canvas, cx, cy, w, h, iconId);
                }
                else {
                    int textColor = active ? 0xffffffff : accent;
                    if (!label.isEmpty() && !subText.isEmpty()) {
                        float mainMaxSize = Math.min(snappingSize * 1.95f * scale, Math.min(w, h) * 0.40f);
                        float subMaxSize = Math.max(10f, mainMaxSize * 0.44f);
                        float offsetBase = Math.min(w, h);
                        drawCenteredText(canvas, label, cx, cy - offsetBase * 0.12f, w * 0.68f, mainMaxSize, textColor);
                        drawCenteredText(canvas, subText, cx, cy + offsetBase * 0.23f, w * 0.64f, subMaxSize,
                                (textColor & 0x00ffffff) | (174 << 24));
                    } else {
                        drawCenteredText(canvas, label, cx, cy, w * 0.55f, snappingSize * 2.1f * scale, textColor);
                    }
                }
                break;
            }

            case D_PAD: {
                float cx = boundingBox.centerX();
                float cy = boundingBox.centerY();

                
                
                
                
                float base = Math.min(boundingBox.width(), boundingBox.height());
                float piece = base * 0.30f;       
                float dist = piece * 1.15f;       
                float centerSize = piece * 0.26f; 

                
                setupPaint(paint, Paint.Style.FILL, withAlpha(DARK_SURFACE, active ? 72 : 42), 0);
                canvas.drawRoundRect(
                        cx - centerSize * 0.5f,
                        cy - centerSize * 0.5f,
                        cx + centerSize * 0.5f,
                        cy + centerSize * 0.5f,
                        centerSize * 0.22f,
                        centerSize * 0.22f,
                        paint
                );

                drawDPadPiece(canvas, cx, cy - dist, piece, 0, states.length > 0 && states[0]);
                drawDPadPiece(canvas, cx + dist, cy, piece, 1, states.length > 1 && states[1]);
                drawDPadPiece(canvas, cx, cy + dist, piece, 2, states.length > 2 && states[2]);
                drawDPadPiece(canvas, cx - dist, cy, piece, 3, states.length > 3 && states[3]);
                break;
            }

            case RANGE_BUTTON: {
                Range range = getRange();
                float radius = snappingSize * 0.9f * scale;
                float elementSize = scroller.getElementSize();
                float minTextSize = snappingSize * 2 * scale;
                float scrollOffset = scroller.getScrollOffset();
                byte[] rangeIndex = scroller.getRangeIndex();
                Path path = inputControlsView.getPath();
                path.reset();

                drawSoftRoundRect(canvas, boundingBox.left, boundingBox.top, boundingBox.right, boundingBox.bottom, radius, active);

                canvas.save();
                path.addRoundRect(boundingBox.left, boundingBox.top, boundingBox.right, boundingBox.bottom, radius, radius, Path.Direction.CW);
                canvas.clipPath(path);

                
                
                boolean isPressingSegment = currentPointerId != -1 && !scroller.isScrolling();
                Binding pressedBinding = scroller.getBinding();

                if (orientation == 0) {
                    float startX = boundingBox.left - scrollOffset % elementSize;
                    for (byte i = rangeIndex[0]; i < rangeIndex[1]; i++) {
                        int index = i % range.max;
                        String text = getRangeTextForIndex(range, index);
                        boolean segmentPressed = isPressingSegment && pressedBinding == getRangeBindingForIndex(range, index);
                        if (startX < boundingBox.right && startX + elementSize > boundingBox.left) {
                            if (segmentPressed) {
                                setupPaint(paint, Paint.Style.FILL, withAlpha(getThemeColor(), 150), 0);
                                canvas.drawRect(startX, boundingBox.top, startX + elementSize, boundingBox.bottom, paint);
                            }
                            drawCenteredText(canvas, text, startX + elementSize * 0.5f, y, elementSize - strokeWidth * 2, minTextSize, segmentPressed ? 0xffffffff : getThemeColor());
                        }
                        startX += elementSize;
                    }
                }
                else {
                    float startY = boundingBox.top - scrollOffset % elementSize;
                    for (byte i = rangeIndex[0]; i < rangeIndex[1]; i++) {
                        String text = getRangeTextForIndex(range, i);
                        boolean segmentPressed = isPressingSegment && pressedBinding == getRangeBindingForIndex(range, i);
                        if (startY < boundingBox.bottom && startY + elementSize > boundingBox.top) {
                            if (segmentPressed) {
                                setupPaint(paint, Paint.Style.FILL, withAlpha(getThemeColor(), 150), 0);
                                canvas.drawRect(boundingBox.left, startY, boundingBox.right, startY + elementSize, paint);
                            }
                            drawCenteredText(canvas, text, x, startY + elementSize * 0.5f, boundingBox.width() - strokeWidth * 2, minTextSize, segmentPressed ? 0xffffffff : getThemeColor());
                        }
                        startY += elementSize;
                    }
                }
                canvas.restore();
                break;
            }

            case DYNAMIC_STICK: {
                if (inputControlsView.isEditMode()) {
                    float corner = snappingSize * 1.5f;
                    setupPaint(paint, Paint.Style.FILL, withAlpha(getThemeColor(), selected ? 48 : 24), 0);
                    canvas.drawRoundRect(boundingBox.left, boundingBox.top,
                            boundingBox.right, boundingBox.bottom, corner, corner, paint);
                    setupPaint(paint, Paint.Style.STROKE, withAlpha(getThemeColor(), selected ? 210 : 100),
                            Math.max(1f, snappingSize * 0.15f));
                    canvas.drawRoundRect(boundingBox.left, boundingBox.top,
                            boundingBox.right, boundingBox.bottom, corner, corner, paint);
                    drawCenteredText(canvas, "Dynamic Stick", boundingBox.centerX(),
                            boundingBox.centerY(), boundingBox.width() * 0.8f,
                            snappingSize * 1.8f, withAlpha(getThemeColor(), 210));
                }
                if (currentPointerId == -1 || currentPosition == null) break;
                float radius = getDynamicStickRadiusPixels();
                float cx = currentPosition.x;
                float cy = currentPosition.y;
                setupPaint(paint, Paint.Style.FILL, withAlpha(DARK_SURFACE, 118), 0);
                canvas.drawCircle(cx, cy, radius, paint);
                setupPaint(paint, Paint.Style.STROKE, withStickFeedbackAlpha(getThemeColor(), 225),
                        Math.max(1f, snappingSize * 0.22f * scale));
                canvas.drawCircle(cx, cy, radius, paint);
                setupPaint(paint, Paint.Style.FILL, withStickFeedbackAlpha(getThemeColor(), 180), 0);
                canvas.drawCircle(dynamicThumbX, dynamicThumbY, radius * 0.42f, paint);
                setupPaint(paint, Paint.Style.STROKE, withStickFeedbackAlpha(0xffffffff, 245),
                        Math.max(1f, snappingSize * 0.12f * scale));
                canvas.drawCircle(dynamicThumbX, dynamicThumbY, radius * 0.42f, paint);
                break;
            }

            case STICK: {
                float cx = boundingBox.centerX();
                float cy = boundingBox.centerY();
                float outer = boundingBox.height() * 0.5f;
                float innerRing = outer * 0.52f;
                float thumbRadius = outer * 0.42f;

                
                setupPaint(paint, Paint.Style.FILL, withAlpha(DARK_SURFACE, active ? 155 : 118), 0);
                canvas.drawCircle(cx, cy, outer, paint);

                
                setupPaint(paint, Paint.Style.STROKE, withAlpha(EDGE_SOFT, active ? 62 : 26), Math.max(1f, snappingSize * 0.20f * scale));
                canvas.drawCircle(cx, cy, outer * 0.96f, paint);
                setupPaint(paint, Paint.Style.STROKE, withAlpha(getThemeColor(), active ? 72 : 20), Math.max(1f, snappingSize * 0.50f * scale));
                canvas.drawCircle(cx, cy, outer * 0.98f, paint);

                
                setupPaint(paint, Paint.Style.STROKE, currentPointerId != -1
                        ? withStickFeedbackAlpha(getThemeColor(), 235) : withAlpha(getThemeColor(), active ? 235 : 205),
                        Math.max(1f, snappingSize * 0.22f * scale));
                canvas.drawCircle(cx, cy, innerRing, paint);

                float thumbstickX = getCurrentPosition().x;
                float thumbstickY = getCurrentPosition().y;

                setupPaint(paint, Paint.Style.FILL, currentPointerId != -1
                        ? withStickFeedbackAlpha(getThemeColor(), 180) : withAlpha(DARK_SURFACE, 190), 0);
                canvas.drawCircle(thumbstickX, thumbstickY, thumbRadius, paint);

                setupPaint(paint, Paint.Style.STROKE, currentPointerId != -1
                        ? withStickFeedbackAlpha(0xffffffff, 245) : withAlpha(EDGE_SOFT, 45),
                        Math.max(1f, snappingSize * 0.12f * scale));
                canvas.drawCircle(thumbstickX, thumbstickY, thumbRadius * 0.96f, paint);
                break;
            }

            case TRACKPAD: {
                
                float radius = boundingBox.height() * 0.18f;
                drawSoftRoundRect(canvas, boundingBox.left, boundingBox.top, boundingBox.right, boundingBox.bottom, radius, active);
                drawMouseGlyph(canvas, boundingBox.centerX(), boundingBox.centerY(), Math.min(boundingBox.width(), boundingBox.height()) * 0.45f, withAlpha(getThemeColor(), active ? 220 : 95));
                break;
            }
        }
    }

    private void drawIcon(Canvas canvas, float cx, float cy, float width, float height, int iconId) {
        Paint paint = inputControlsView.getPaint();

        Bitmap icon = null;
        boolean isCustom = false;
        if (customIconPath != null) {
            if (customIconBitmap == null || customIconBitmap.isRecycled()) {
                try {
                    customIconBitmap = android.graphics.BitmapFactory.decodeFile(customIconPath);
                } catch (Exception ignored) {}
            }
            if (customIconBitmap != null) {
                icon = customIconBitmap;
                isCustom = true;
            }
        }
        if (icon == null) {
            icon = inputControlsView.getIcon((byte)iconId);
        }
        if (icon == null) return;

        paint.setColor(0xffffffff);
        int iconAlpha = (int)(230 * getEffectiveOpacity());
        paint.setAlpha(Math.max(0, Math.min(255, iconAlpha)));

        if (!isCustom) {
            if (customColorFilter != null) {
                paint.setColorFilter(customColorFilter);
            } else {
                int themeColor = getThemeColor();
                if (themeColorFilter == null || themeColorFilterColor != themeColor) {
                    themeColorFilter = new PorterDuffColorFilter(themeColor, PorterDuff.Mode.SRC_IN);
                    themeColorFilterColor = themeColor;
                }
                paint.setColorFilter(themeColorFilter);
            }
        }

        int margin = (int)(inputControlsView.getSnappingSize() * (shape == Shape.CIRCLE || shape == Shape.SQUARE ? 1.65f : 0.85f) * scale);
        int halfSize = (int)((Math.min(width, height) - margin) * 0.5f);

        Rect srcRect = new Rect(0, 0, icon.getWidth(), icon.getHeight());
        Rect dstRect = new Rect((int)(cx - halfSize), (int)(cy - halfSize), (int)(cx + halfSize), (int)(cy + halfSize));
        canvas.drawBitmap(icon, srcRect, dstRect, paint);
        paint.setColorFilter(null);
        paint.setAlpha(255);
    }

    public JSONObject toJSONObject() {
        try {
            JSONObject elementJSONObject = new JSONObject();
            elementJSONObject.put("type", type.name());
            elementJSONObject.put("shape", shape.name());

            JSONArray bindingsJSONArray = new JSONArray();
            for (Binding binding : bindings) bindingsJSONArray.put(binding.name());

            elementJSONObject.put("bindings", bindingsJSONArray);
            elementJSONObject.put("scale", Float.valueOf(scale));
            if ((type == Type.STICK || type == Type.DYNAMIC_STICK) && deadZone != STICK_DEAD_ZONE)
                elementJSONObject.put("deadZone", deadZone);
            if (type == Type.DYNAMIC_STICK) {
                elementJSONObject.put("areaWidthRatio", areaWidthRatio);
                elementJSONObject.put("areaHeightRatio", areaHeightRatio);
                elementJSONObject.put("stickRadiusRatio", stickRadiusRatio);
            } else if (isFixedDirectionalControl() && hasCustomTouchArea()) {
                if (touchAreaWidthRatio > 0f) elementJSONObject.put("touchAreaWidthRatio", touchAreaWidthRatio);
                if (touchAreaHeightRatio > 0f) elementJSONObject.put("touchAreaHeightRatio", touchAreaHeightRatio);
            } else if (type == Type.TRACKPAD && (widthRatio > 0f || heightRatio > 0f)) {
                elementJSONObject.put("widthRatio", widthRatio);
                elementJSONObject.put("heightRatio", heightRatio);
                if (invisibleZone) elementJSONObject.put("invisibleZone", true);
            }
            if (isLayoutV2()) {
                int safeLeft = inputControlsView.getSafeLeft();
                int safeTop = inputControlsView.getSafeTop();
                int safeRight = inputControlsView.getSafeRight();
                int safeW = Math.max(1, safeRight - safeLeft);
                int safeH = Math.max(1, inputControlsView.getSafeHeight());
                float designSpan = Math.max(1f, inputControlsView.getDesignSpan());
                float outX;
                if (isBackgroundZone()) {
                    if (anchor != null && !anchor.isEmpty()) {
                        elementJSONObject.put("anchor", anchor);
                    }
                    outX = (x - safeLeft) / (float) safeW;
                } else {
                    String effectiveAnchor = resolveEffectiveAnchorForPixels(safeLeft, safeW);
                    if (anchor == null || anchor.isEmpty()) {
                        anchor = effectiveAnchor;
                    }
                    elementJSONObject.put("anchor", effectiveAnchor);
                    if (ANCHOR_LEFT.equals(effectiveAnchor)) {
                        outX = (x - safeLeft) / designSpan;
                    } else if (ANCHOR_RIGHT.equals(effectiveAnchor)) {
                        outX = 1f - (safeRight - x) / designSpan;
                    } else {
                        outX = 0.5f + (x - (safeLeft + safeW * 0.5f)) / designSpan;
                    }
                }
                float outY = (y - safeTop) / (float) safeH;
                elementJSONObject.put("x", outX);
                elementJSONObject.put("y", outY);
            } else {
                if (anchor != null && !anchor.isEmpty()) {
                    elementJSONObject.put("anchor", anchor);
                }
                elementJSONObject.put("x", (float)x / Math.max(1, inputControlsView.getMaxWidth()));
                elementJSONObject.put("y", (float)y / Math.max(1, inputControlsView.getMaxHeight()));
            }
            elementJSONObject.put("toggleSwitch", toggleSwitch);
            elementJSONObject.put("text", text);
            if (!subText.isEmpty()) elementJSONObject.put("subText", subText);
            if (inDrawer) elementJSONObject.put("inDrawer", true);
            if (!TIER_SECONDARY.equals(tier)) elementJSONObject.put("tier", tier);
            elementJSONObject.put("iconId", iconId);
            if (opacity != 1.0f) elementJSONObject.put("opacity", opacity);
            if (customColor != 0) elementJSONObject.put("customColor", customColor);
            if (mouseMoveMode) elementJSONObject.put("mouseMoveMode", true);
            if (customIconPath != null) elementJSONObject.put("customIconPath", customIconPath);

            if (type == Type.RANGE_BUTTON && range != null) {
                elementJSONObject.put("range", range.name());
                if (orientation != 0) elementJSONObject.put("orientation", orientation);
            }
            return elementJSONObject;
        }
        catch (JSONException e) {
            return null;
        }
    }

    public boolean containsPoint(float px, float py) {
        Rect box = getBoundingBox();
        if (inputControlsView.isEditMode()) {
            return box.contains((int)(px + 0.5f), (int)(py + 0.5f));
        }
        if (type == Type.STICK || type == Type.D_PAD
                || (type == Type.BUTTON && shape == Shape.CIRCLE)) {
            float cx = box.centerX();
            float cy = box.centerY();
            float r = Math.min(box.width(), box.height()) * 0.5f * 1.12f;
            float dx = px - cx;
            float dy = py - cy;
            return dx * dx + dy * dy <= r * r;
        }
        if (type == Type.BUTTON) {
            float pad = Math.max(4f, inputControlsView.getSnappingSize() * 0.45f);
            return px >= box.left - pad && px <= box.right + pad
                    && py >= box.top - pad && py <= box.bottom + pad;
        }
        return box.contains((int)(px + 0.5f), (int)(py + 0.5f));
    }

    public float distanceSquaredToCenter(float px, float py) {
        Rect box = getBoundingBox();
        float dx = px - box.centerX();
        float dy = py - box.centerY();
        return dx * dx + dy * dy;
    }

    private boolean isKeepButtonPressedAfterMinTime() {
        Binding binding = getBindingAt(0);
        return !toggleSwitch && (binding == Binding.GAMEPAD_BUTTON_L3 || binding == Binding.GAMEPAD_BUTTON_R3);
    }

    
    
    private void setButtonBindingsActive(boolean active) {
        for (int i = 0; i < bindings.length; i++) {
            if (bindings[i] != Binding.NONE) inputControlsView.handleInputEvent(bindings[i], active);
        }
    }

    public boolean isFixedDirectionalControl() {
        return type == Type.STICK || type == Type.D_PAD;
    }

    public boolean containsExpandedHotzone(float px, float py) {
        if (inputControlsView == null || inputControlsView.isEditMode() || !isFixedDirectionalControl()) {
            return false;
        }
        if (hasCustomTouchArea()) {
            Rect zone = getCustomTouchAreaRect();
            return px >= zone.left && px <= zone.right && py >= zone.top && py <= zone.bottom;
        }
        Rect box = getBoundingBox();
        float cx = box.centerX();
        float cy = box.centerY();
        float r = Math.min(box.width(), box.height()) * 0.5f * FIXED_DIRECTIONAL_HOTZONE_MULTIPLIER;
        float dx = px - cx;
        float dy = py - cy;
        return dx * dx + dy * dy <= r * r;
    }

    public boolean handleTouchDownFromHotzone(int pointerId, float x, float y) {
        if (currentPointerId == -1 && containsExpandedHotzone(x, y)) {
            currentPointerId = pointerId;
            stickSpringActive = false;
            inputControlsView.startElementAnimations();
            invalidateSelf();
            return handleTouchMove(pointerId, x, y);
        }
        return false;
    }

    public boolean handleTouchDown(int pointerId, float x, float y) {
        if (currentPointerId == -1 && containsPoint(x, y)) {
            currentPointerId = pointerId;
            stickSpringActive = false;
            inputControlsView.startElementAnimations();
            invalidateSelf();
            if (type == Type.BUTTON) {
                if (mouseMoveMode) {
                    setButtonBindingsActive(true);
                    inputControlsView.getTouchpadView().mouseMove(x, y, MotionEvent.ACTION_DOWN);
                    invalidateSelf();
                    return true;
                }
                if (isKeepButtonPressedAfterMinTime()) touchTime = System.currentTimeMillis();
                if (!toggleSwitch || !selected) {
                    setButtonBindingsActive(true);
                }
                invalidateSelf();
                return true;
            }
            else if (type == Type.RANGE_BUTTON) {
                scroller.handleTouchDown(x, y);
                invalidateSelf();
                return true;
            }
            else {
                if (type == Type.TRACKPAD || type == Type.DYNAMIC_STICK) {
                    if (currentPosition == null) currentPosition = new PointF();
                    currentPosition.set(x, y);
                }
                if (type == Type.DYNAMIC_STICK) {
                    dynamicThumbX = x;
                    dynamicThumbY = y;
                    invalidateSelf();
                }
                return handleTouchMove(pointerId, x, y);
            }
        }
        else return false;
    }

    private boolean usesNativeGamepadDPad() {
        return type == Type.D_PAD &&
               getBindingAt(0) == Binding.GAMEPAD_DPAD_UP &&
               getBindingAt(1) == Binding.GAMEPAD_DPAD_RIGHT &&
               getBindingAt(2) == Binding.GAMEPAD_DPAD_DOWN &&
               getBindingAt(3) == Binding.GAMEPAD_DPAD_LEFT;
    }

    public boolean handleTouchMove(int pointerId, float x, float y) {
        if (pointerId == currentPointerId && type == Type.BUTTON && mouseMoveMode) {
            inputControlsView.getTouchpadView().mouseMove(x, y, MotionEvent.ACTION_MOVE);
            return true;
        }
        else if (pointerId == currentPointerId && (type == Type.D_PAD || type == Type.STICK || type == Type.TRACKPAD || type == Type.DYNAMIC_STICK)) {
            float deltaX, deltaY;
            Rect boundingBox = getBoundingBox();
            float radius = boundingBox.width() * 0.5f;
            if (type == Type.TRACKPAD) {
                TouchpadView touchpadView = inputControlsView.getTouchpadView();
                if (currentPosition == null) currentPosition = new PointF();
                if (touchpadView != null) {
                    float[] deltaPoint = touchpadView.computeDeltaPoint(currentPosition.x, currentPosition.y, x, y);
                    deltaX = deltaPoint[0];
                    deltaY = deltaPoint[1];
                } else {
                    float fallbackScale = 1280f / Math.max(1, inputControlsView.getWidth());
                    deltaX = (x - currentPosition.x) * fallbackScale;
                    deltaY = (y - currentPosition.y) * fallbackScale;
                }
                currentPosition.set(x, y);
            }
            else {
                float offsetX;
                float offsetY;
                if (type == Type.DYNAMIC_STICK) {
                    radius = getDynamicStickRadiusPixels();
                    offsetX = x - currentPosition.x;
                    offsetY = y - currentPosition.y;
                } else {
                    float localX = x - boundingBox.left;
                    float localY = y - boundingBox.top;
                    offsetX = localX - radius;
                    offsetY = localY - radius;
                }

                float distanceSquared = offsetX * offsetX + offsetY * offsetY;
                if (distanceSquared > radius * radius) {
                    float scale = radius / (float)Math.sqrt(distanceSquared);
                    offsetX *= scale;
                    offsetY *= scale;
                }

                deltaX = Mathf.clamp(offsetX / radius, -1, 1);
                deltaY = Mathf.clamp(offsetY / radius, -1, 1);
            }

            if (type == Type.STICK || type == Type.DYNAMIC_STICK) {
                if (currentPosition == null) currentPosition = new PointF();
                float visualX = type == Type.DYNAMIC_STICK ? currentPosition.x + deltaX * radius
                        : boundingBox.left + deltaX * radius + radius;
                float visualY = type == Type.DYNAMIC_STICK ? currentPosition.y + deltaY * radius
                        : boundingBox.top + deltaY * radius + radius;
                // Keep the analog values precise, but redraw only when the thumb
                // has moved by at least half a screen pixel.
                boolean redraw;
                if (type == Type.DYNAMIC_STICK) {
                    redraw = Math.abs(dynamicThumbX - visualX) >= 0.5f ||
                             Math.abs(dynamicThumbY - visualY) >= 0.5f;
                    if (redraw) {
                        invalidateDynamicThumb(dynamicThumbX, dynamicThumbY, visualX, visualY);
                        dynamicThumbX = visualX;
                        dynamicThumbY = visualY;
                    }
                } else {
                    redraw = Math.abs(currentPosition.x - visualX) >= 0.5f ||
                             Math.abs(currentPosition.y - visualY) >= 0.5f;
                    if (redraw) currentPosition.set(visualX, visualY);
                }
                float adjDeltaX = (Math.abs(deltaX) < Math.abs(deltaY) * STICK_CROSS_ZONE) ? 0 : deltaX;
                float adjDeltaY = (Math.abs(deltaY) < Math.abs(deltaX) * STICK_CROSS_ZONE) ? 0 : deltaY;
                
                Binding firstBinding = getBindingAt(0);
                if (firstBinding.isGamepad()) {
                    float magnitude = (float) Math.sqrt(deltaX * deltaX + deltaY * deltaY);
                    float finalX = 0;
                    float finalY = 0;

                    if (magnitude > deadZone) {
                        float normalizedX = deltaX / magnitude;
                        float normalizedY = deltaY / magnitude;
                        // Keep the legacy response at the default fixed-stick dead zone.
                        // Custom dead zones and the floating stick ramp smoothly from zero.
                        float responseStart = type == Type.STICK && deadZone == STICK_DEAD_ZONE
                                ? 0.01f : deadZone;
                        float scaledMagnitude = Math.max(0f, magnitude - responseStart) * STICK_SENSITIVITY;
                        scaledMagnitude = Math.min(scaledMagnitude, 1.0f);
                        finalX = normalizedX * scaledMagnitude;
                        finalY = normalizedY * scaledMagnitude;
                    }

                    inputControlsView.handleStickInput(firstBinding, finalX, finalY);
                    for (byte i = 0; i < 4; i++) {
                        this.states[i] = true;
                    }
                } else {
                    final boolean up = adjDeltaY <= -deadZone;
                    final boolean right = adjDeltaX >= deadZone;
                    final boolean down = adjDeltaY >= deadZone;
                    final boolean left = adjDeltaX <= -deadZone;
                    for (byte i = 0; i < 4; i++) {
                        float value = i == 1 || i == 3 ? adjDeltaX : adjDeltaY;
                        Binding binding = getBindingAt(i);
                        boolean direction = i == 0 ? up : i == 1 ? right : i == 2 ? down : left;
                        boolean opposite = i == 0 ? down : i == 1 ? left : i == 2 ? up : right;
                        boolean state = binding.isMouseMove() ? (direction || opposite) : direction;
                        if (binding.isMouseMove() || states[i] != state) {
                            inputControlsView.handleInputEvent(binding, state, value);
                        }
                        this.states[i] = state;
                    }
                }
                if (redraw && type == Type.STICK) invalidateSelf();
                return true;
            }
            else if (type == Type.TRACKPAD) {
                float camSens = inputControlsView != null
                        ? inputControlsView.getCameraSensitivity()
                        : PrismControlsConfig.CAMERA_SENSITIVITY_DEFAULT;
                deltaX *= camSens;
                deltaY *= camSens;

                Binding firstBinding = getBindingAt(0);
                if (firstBinding.isGamepad()) {
                    inputControlsView.removeCallbacksOnMain(trackpadIdleZeroRunnable);
                    if (Math.abs(deltaX) < 0.01f && Math.abs(deltaY) < 0.01f) {
                        inputControlsView.handleStickInput(firstBinding, 0f, 0f);
                        for (byte i = 0; i < 4; i++) this.states[i] = false;
                    } else {
                        if (interpolator == null) interpolator = new CubicBezierInterpolator();
                        interpolator.set(0.075f, 0.95f, 0.45f, 0.95f);

                        float valueX = deltaX;
                        float valueY = deltaY;
                        if (Math.abs(valueX) > TRACKPAD_ACCELERATION_THRESHOLD) valueX *= STICK_SENSITIVITY;
                        if (Math.abs(valueY) > TRACKPAD_ACCELERATION_THRESHOLD) valueY *= STICK_SENSITIVITY;

                        float interpX = interpolator.getInterpolation(Math.min(1.0f, Math.abs(valueX / TRACKPAD_MAX_SPEED)));
                        float interpY = interpolator.getInterpolation(Math.min(1.0f, Math.abs(valueY / TRACKPAD_MAX_SPEED)));

                        float finalX = Mathf.clamp(interpX * Mathf.sign(valueX), -1, 1);
                        float finalY = Mathf.clamp(interpY * Mathf.sign(valueY), -1, 1);

                        inputControlsView.handleStickInput(firstBinding, finalX, finalY);
                        for (byte i = 0; i < 4; i++) {
                            this.states[i] = true;
                        }
                        if (finalX != 0f || finalY != 0f) {
                            inputControlsView.postDelayedOnMain(trackpadIdleZeroRunnable, TRACKPAD_IDLE_ZERO_DELAY_MS);
                        }
                    }
                } else {
                    
                    final boolean[] states = {deltaY <= -TRACKPAD_MIN_SPEED, deltaX >= TRACKPAD_MIN_SPEED, deltaY >= TRACKPAD_MIN_SPEED, deltaX <= -TRACKPAD_MIN_SPEED};
                    int cursorDx = 0;
                    int cursorDy = 0;

                    for (byte i = 0; i < 4; i++) {
                        float value = (i == 1 || i == 3 ? deltaX : deltaY);
                        Binding binding = getBindingAt(i);
                        if (Math.abs(value) > TouchpadView.CURSOR_ACCELERATION_THRESHOLD) value *= TouchpadView.CURSOR_ACCELERATION;
                        if (binding == Binding.MOUSE_MOVE_LEFT || binding == Binding.MOUSE_MOVE_RIGHT) {
                            cursorDx = Mathf.roundPoint(value);
                        }
                        else if (binding == Binding.MOUSE_MOVE_UP || binding == Binding.MOUSE_MOVE_DOWN) {
                            cursorDy = Mathf.roundPoint(value);
                        }
                        else {
                            inputControlsView.handleInputEvent(binding, states[i], value);
                            this.states[i] = states[i];
                        }
                    }

                    if (cursorDx != 0 || cursorDy != 0) {
                        inputControlsView.dispatchTrackpadMouseDelta(cursorDx, cursorDy);
                    }
                }
            }
            else {
                boolean dpadStateChanged = false;
                if (usesNativeGamepadDPad()) {
                    // Retain a direction until the finger moves slightly inside
                    // the threshold. This avoids rapid release/press oscillation.
                    final float releaseZone = DPAD_DEAD_ZONE - 0.05f;
                    final boolean up = deltaY <= -(states[0] ? releaseZone : DPAD_DEAD_ZONE);
                    final boolean right = deltaX >= (states[1] ? releaseZone : DPAD_DEAD_ZONE);
                    final boolean down = deltaY >= (states[2] ? releaseZone : DPAD_DEAD_ZONE);
                    final boolean left = deltaX <= -(states[3] ? releaseZone : DPAD_DEAD_ZONE);
                    if (states[0] == up && states[1] == right &&
                        states[2] == down && states[3] == left) return true;
                    inputControlsView.handleDPadInput(up, right, down, left);
                    this.states[0] = up;
                    this.states[1] = right;
                    this.states[2] = down;
                    this.states[3] = left;
                    dpadStateChanged = true;
                }
                else {
                    final boolean up = deltaY <= -DPAD_DEAD_ZONE;
                    final boolean right = deltaX >= DPAD_DEAD_ZONE;
                    final boolean down = deltaY >= DPAD_DEAD_ZONE;
                    final boolean left = deltaX <= -DPAD_DEAD_ZONE;
                    for (byte i = 0; i < 4; i++) {
                        float value = i == 1 || i == 3 ? deltaX : deltaY;
                        Binding binding = getBindingAt(i);
                        boolean state;
                        switch (i) {
                            case 0: state = up; break;
                            case 1: state = right; break;
                            case 2: state = down; break;
                            default: state = left; break;
                        }
                        if (binding.isMouseMove()) {
                            boolean opposite;
                            switch ((i + 2) % 4) {
                                case 0: opposite = up; break;
                                case 1: opposite = right; break;
                                case 2: opposite = down; break;
                                default: opposite = left; break;
                            }
                            state = state || opposite;
                        }
                        inputControlsView.handleInputEvent(binding, state, value);
                        dpadStateChanged |= this.states[i] != state;
                        this.states[i] = state;
                    }
                }
                if (dpadStateChanged) {
                    inputControlsView.triggerTickHaptic();
                    inputControlsView.startElementAnimations();
                    invalidateSelf();
                }
                return true;
            }

            // The trackpad draws only its pressed state, updated on touch down/up.
            // Moving the finger changes the input, but not the trackpad artwork.
            return true;
        }
        else if (pointerId == currentPointerId && type == Type.RANGE_BUTTON) {
            scroller.handleTouchMove(x, y);
            invalidateSelf();
            return true;
        }
        else return false;
    }

    public boolean handleTouchUp(int pointerId) {
        if (pointerId == currentPointerId) {
            if (type == Type.BUTTON) {
                if (mouseMoveMode) {
                    inputControlsView.getTouchpadView().mouseMove(0, 0, MotionEvent.ACTION_UP);
                    setButtonBindingsActive(false);
                    invalidateSelf();
                }
                else if (isKeepButtonPressedAfterMinTime() && touchTime != null) {
                    selected = (System.currentTimeMillis() - (long)touchTime) > BUTTON_MIN_TIME_TO_KEEP_PRESSED;
                    if (!selected) {
                        setButtonBindingsActive(false);
                    }
                    touchTime = null;
                    invalidateSelf();
                }
                else if (!toggleSwitch || selected) {
                    setButtonBindingsActive(false);
                }

                if (!mouseMoveMode && toggleSwitch) {
                    selected = !selected;
                    invalidateSelf();
                }
            }
            else if (type == Type.RANGE_BUTTON || type == Type.D_PAD || type == Type.STICK || type == Type.TRACKPAD || type == Type.DYNAMIC_STICK) {
                if (type == Type.TRACKPAD) {
                    inputControlsView.removeCallbacksOnMain(trackpadIdleZeroRunnable);
                }
                if ((type == Type.STICK || type == Type.DYNAMIC_STICK || type == Type.TRACKPAD) && getBindingAt(0).isGamepad()) {
                    inputControlsView.handleStickInput(getBindingAt(0), 0f, 0f);
                    for (byte i = 0; i < states.length; i++) states[i] = false;
                }
                else if (usesNativeGamepadDPad()) {
                    inputControlsView.handleDPadInput(false, false, false, false);
                    for (byte i = 0; i < states.length; i++) states[i] = false;
                }
                else {
                    for (byte i = 0; i < states.length; i++) {
                        if (states[i]) inputControlsView.handleInputEvent(getBindingAt(i), false);
                        states[i] = false;
                    }
                }

                if (type == Type.RANGE_BUTTON) {
                    scroller.handleTouchUp();
                }
                else if (type == Type.STICK || type == Type.DYNAMIC_STICK) {
                    invalidateSelf();
                }

                if (type == Type.STICK && currentPosition != null) {
                    visualStickX = currentPosition.x;
                    visualStickY = currentPosition.y;
                    stickSpringActive = true;
                }
                if (currentPosition != null) currentPosition = null;
                if (type == Type.DYNAMIC_STICK) {
                    dynamicThumbX = 0;
                    dynamicThumbY = 0;
                }
            }
            currentPointerId = -1;
            inputControlsView.startElementAnimations();
            invalidateSelf();
            return true;
        }
        return false;
    }

    public PointF getCurrentPosition() {
        if (currentPosition == null) {
            currentPosition = new PointF(x, y); 
        }
        return currentPosition;
    }

    
    public void resetTrackpadIdleOutput() {
        if (type == Type.TRACKPAD && currentPointerId != -1 && getBindingAt(0).isGamepad()) {
            inputControlsView.handleStickInput(getBindingAt(0), 0f, 0f);
            for (byte i = 0; i < states.length; i++) states[i] = false;
        }
    }

    public void cancelPendingCallbacks() {
        if (inputControlsView != null) {
            inputControlsView.removeCallbacksOnMain(trackpadIdleZeroRunnable);
        }
    }

    public void setCurrentPosition(float x, float y) {
        if (currentPosition == null) {
            currentPosition = new PointF();
        }
        currentPosition.set(x, y);
        
        invalidateSelf();
    }
}
