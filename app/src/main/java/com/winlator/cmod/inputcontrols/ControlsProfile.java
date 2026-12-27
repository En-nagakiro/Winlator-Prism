package com.winlator.cmod.inputcontrols;

import android.content.Context;
import android.view.InputDevice;

import androidx.annotation.NonNull;

import com.winlator.cmod.core.FileUtils;
import com.winlator.cmod.widget.InputControlsView;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

public class ControlsProfile implements Comparable<ControlsProfile> {
    public static final int LAYOUT_VERSION_LEGACY = 1;
    public static final int LAYOUT_VERSION_V2 = 2;
    public static final float DEFAULT_DRAWER_TOGGLE_X = 0.50f;
    public static final float DEFAULT_DRAWER_TOGGLE_Y = 0.068f;

    public final int id;
    private String name;
    private String profileKey;
    private int layoutVersion = LAYOUT_VERSION_LEGACY;
    private int builtinVersion = 0;
    private boolean userModified = false;
    private float drawerToggleX = DEFAULT_DRAWER_TOGGLE_X;
    private float drawerToggleY = DEFAULT_DRAWER_TOGGLE_Y;
    private float cursorSpeed = 1.0f;
    private int themeColor = 0;
    private final ArrayList<ControlElement> elements = new ArrayList<>();
    private final ArrayList<ExternalController> controllers = new ArrayList<>();
    private final List<ControlElement> immutableElements = Collections.unmodifiableList(elements);
    private boolean elementsLoaded = false;
    private boolean controllersLoaded = false;
    private boolean virtualGamepad = false;
    private int cachedElementCount = -1;
    private long cachedElementCountMtime = -1L;
    private long cachedElementCountSize = -1L;
    private Boolean cachedVirtualGamepad = null;
    private long cachedVirtualGamepadMtime = -1L;
    private long cachedVirtualGamepadSize = -1L;
    private final Context context;
    private GamepadState gamepadState;

    public ControlsProfile(Context context, int id) {
        this.context = context;
        this.id = id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getProfileKey() {
        return profileKey;
    }

    public void setProfileKey(String profileKey) {
        this.profileKey = (profileKey != null && !profileKey.trim().isEmpty()) ? profileKey.trim() : null;
    }

    public int getLayoutVersion() {
        return layoutVersion;
    }

    public void setLayoutVersion(int layoutVersion) {
        this.layoutVersion = layoutVersion >= LAYOUT_VERSION_V2 ? LAYOUT_VERSION_V2 : LAYOUT_VERSION_LEGACY;
    }

    public int getBuiltinVersion() {
        return builtinVersion;
    }

    public void setBuiltinVersion(int builtinVersion) {
        this.builtinVersion = Math.max(0, builtinVersion);
    }

    public float getDrawerToggleX() {
        return drawerToggleX;
    }

    public void setDrawerToggleX(float drawerToggleX) {
        if (Float.isNaN(drawerToggleX) || Float.isInfinite(drawerToggleX)) return;
        this.drawerToggleX = Math.max(0.04f, Math.min(0.96f, drawerToggleX));
    }

    public float getDrawerToggleY() {
        return drawerToggleY;
    }

    public void setDrawerToggleY(float drawerToggleY) {
        if (Float.isNaN(drawerToggleY) || Float.isInfinite(drawerToggleY)) return;
        this.drawerToggleY = Math.max(0.04f, Math.min(0.96f, drawerToggleY));
    }

    public boolean isUserModified() {
        return userModified;
    }

    public void setUserModified(boolean userModified) {
        this.userModified = userModified;
    }

    public float getCursorSpeed() {
        return cursorSpeed;
    }

    public void setCursorSpeed(float cursorSpeed) {
        this.cursorSpeed = cursorSpeed;
    }

    public int getThemeColor() {
        return themeColor;
    }

    public void setThemeColor(int themeColor) {
        this.themeColor = themeColor;
    }

    public static boolean hasVirtualGamepadElements(JSONArray elementsJSONArray) {
        if (elementsJSONArray == null) return false;
        for (int i = 0; i < elementsJSONArray.length(); i++) {
            JSONObject elementJSONObject = elementsJSONArray.optJSONObject(i);
            if (elementJSONObject == null) continue;
            JSONArray bindingsJSONArray = elementJSONObject.optJSONArray("bindings");
            if (bindingsJSONArray == null || bindingsJSONArray.length() == 0) continue;
            for (int j = 0; j < bindingsJSONArray.length(); j++) {
                Binding binding = Binding.fromString(bindingsJSONArray.optString(j, "NONE"));
                if (binding.isGamepad()) return true;
            }
        }
        return false;
    }

    public static int resolveSpinnerPositionForProfileId(List<ControlsProfile> profiles, int targetProfileId) {
        if (profiles == null || targetProfileId <= 0) return 0;
        for (int i = 0; i < profiles.size(); i++) {
            if (profiles.get(i).id == targetProfileId) return i + 1;
        }
        return 0;
    }

    public boolean isVirtualGamepad() {
        if (elementsLoaded) return virtualGamepad;
        if (context == null) return virtualGamepad;
        File file = getProfileFile(context, id);
        if (!file.isFile()) return false;
        long mtime = file.lastModified();
        long size = file.length();
        if (cachedVirtualGamepad != null && cachedVirtualGamepadMtime == mtime && cachedVirtualGamepadSize == size) {
            return cachedVirtualGamepad;
        }
        try {
            JSONObject profileJSONObject = new JSONObject(FileUtils.readString(file));
            boolean detected = hasVirtualGamepadElements(profileJSONObject.optJSONArray("elements"));
            cachedVirtualGamepad = detected;
            cachedVirtualGamepadMtime = mtime;
            cachedVirtualGamepadSize = size;
            return detected;
        } catch (Exception ignored) {
            cachedVirtualGamepad = false;
            cachedVirtualGamepadMtime = -1L;
            cachedVirtualGamepadSize = -1L;
            return false;
        }
    }

    public GamepadState getGamepadState() {
        if (gamepadState == null) gamepadState = new GamepadState();
        return gamepadState;
    }

    public ExternalController addController(String id) {
        ExternalController controller = getController(id);
        if (controller == null) {
            controller = ExternalController.getController(id);
            if (controller == null) return null;
            controllers.add(controller);
        }
        controllersLoaded = true;
        return controller;
    }

    public void removeController(ExternalController controller) {
        if (!controllersLoaded) loadControllers();
        controllers.remove(controller);
    }

    public ExternalController getController(String id) {
        if (!controllersLoaded) loadControllers();
        if (id == null) return null;
        for (ExternalController controller : controllers) {
            if (controller != null && id.equals(controller.getId())) return controller;
        }
        return null;
    }

    public ExternalController getController(int deviceId) {
        InputDevice device = InputDevice.getDevice(deviceId);
        if (!ExternalController.isGameController(device)) return null;
        return getController(ExternalController.getDeviceDescriptor(device));
    }

    @NonNull
    @Override
    public String toString() {
        return name;
    }

    @Override
    public int compareTo(ControlsProfile o) {
        return Integer.compare(id, o.id);
    }

    public boolean isElementsLoaded() {
        return elementsLoaded;
    }

    public void save() {
        File file = getProfileFile(context, id);
        this.userModified = true;

        try {
            JSONObject existingData = (!elementsLoaded || !controllersLoaded) && file.isFile()
                    ? new JSONObject(FileUtils.readString(file)) : null;

            JSONObject data = new JSONObject();
            data.put("id", id);
            data.put("name", name);
            if (profileKey != null && !profileKey.isEmpty()) {
                data.put("profileKey", profileKey);
            } else if (existingData != null && (existingData.has("profileKey") || existingData.has("prismProfileKey"))) {
                String existingKey = existingData.optString("profileKey", "");
                if (existingKey.isEmpty()) existingKey = existingData.optString("prismProfileKey", "");
                if (!existingKey.isEmpty()) {
                    profileKey = existingKey;
                    data.put("profileKey", existingKey);
                }
            }
            if (layoutVersion <= LAYOUT_VERSION_LEGACY && existingData != null && existingData.has("layoutVersion")) {
                setLayoutVersion(existingData.optInt("layoutVersion", LAYOUT_VERSION_LEGACY));
            }
            if (layoutVersion > LAYOUT_VERSION_LEGACY) data.put("layoutVersion", layoutVersion);
            if (builtinVersion <= 0 && existingData != null && existingData.has("builtinVersion")) {
                setBuiltinVersion(existingData.optInt("builtinVersion", 0));
            }
            if (builtinVersion > 0) data.put("builtinVersion", builtinVersion);
            if (existingData != null) {
                if (Float.compare(drawerToggleX, DEFAULT_DRAWER_TOGGLE_X) == 0 && existingData.has("drawerToggleX")) {
                    setDrawerToggleX((float) existingData.optDouble("drawerToggleX", DEFAULT_DRAWER_TOGGLE_X));
                }
                if (Float.compare(drawerToggleY, DEFAULT_DRAWER_TOGGLE_Y) == 0 && existingData.has("drawerToggleY")) {
                    setDrawerToggleY((float) existingData.optDouble("drawerToggleY", DEFAULT_DRAWER_TOGGLE_Y));
                }
            }
            boolean hasDrawer = false;
            for (ControlElement element : elements) {
                if (element.isInDrawer()) {
                    hasDrawer = true;
                    break;
                }
            }
            if (hasDrawer
                    || Float.compare(drawerToggleX, DEFAULT_DRAWER_TOGGLE_X) != 0
                    || Float.compare(drawerToggleY, DEFAULT_DRAWER_TOGGLE_Y) != 0) {
                data.put("drawerToggleX", Float.valueOf(drawerToggleX));
                data.put("drawerToggleY", Float.valueOf(drawerToggleY));
            }
            data.put("userModified", true);
            data.put("cursorSpeed", Float.valueOf(Float.isNaN(cursorSpeed) ? 1.0f : cursorSpeed));
            if (themeColor != 0) data.put("themeColor", themeColor);

            JSONArray elementsJSONArray = new JSONArray();
            if (!elementsLoaded && existingData != null && existingData.has("elements")) {
                elementsJSONArray = existingData.getJSONArray("elements");
            }
            else for (ControlElement element : elements) elementsJSONArray.put(element.toJSONObject());
            data.put("elements", elementsJSONArray);
            cachedElementCount = elementsJSONArray.length();

            JSONArray controllersJSONArray = new JSONArray();
            if (!controllersLoaded && existingData != null && existingData.has("controllers")) {
                controllersJSONArray = existingData.getJSONArray("controllers");
            }
            else {
                for (ExternalController controller : controllers) {
                    if (controller == null) continue;
                    JSONObject controllerJSONObject = controller.toJSONObject();
                    if (controllerJSONObject != null) controllersJSONArray.put(controllerJSONObject);
                }
            }
            if (controllersJSONArray.length() > 0) data.put("controllers", controllersJSONArray);

            FileUtils.writeString(file, data.toString());
            cachedElementCountMtime = file.lastModified();
            cachedElementCountSize = file.length();
            boolean savedVirtualGamepad = hasVirtualGamepadElements(elementsJSONArray);
            if (elementsLoaded) virtualGamepad = savedVirtualGamepad;
            cachedVirtualGamepad = savedVirtualGamepad;
            cachedVirtualGamepadMtime = cachedElementCountMtime;
            cachedVirtualGamepadSize = cachedElementCountSize;
        }
        catch (JSONException e) {}
    }

    public static File getProfileFile(Context context, int id) {
        return new File(InputControlsManager.getProfilesDir(context), "controls-"+id+".icp");
    }

    public void addElement(ControlElement element) {
        elements.add(element);
        elementsLoaded = true;
        cachedElementCount = elements.size();
    }

    public void removeElement(ControlElement element) {
        elements.remove(element);
        elementsLoaded = true;
        cachedElementCount = elements.size();
    }

    public List<ControlElement> getElements() {
        return immutableElements;
    }

    public int getElementCount() {
        if (elementsLoaded) return elements.size();
        File file = getProfileFile(context, id);
        if (!file.isFile()) return 0;
        long mtime = file.lastModified();
        long size = file.length();
        if (cachedElementCount >= 0 && cachedElementCountMtime == mtime && cachedElementCountSize == size) {
            return cachedElementCount;
        }
        try {
            JSONObject profileJSONObject = new JSONObject(FileUtils.readString(file));
            JSONArray arr = profileJSONObject.optJSONArray("elements");
            cachedElementCount = arr != null ? arr.length() : 0;
            cachedElementCountMtime = mtime;
            cachedElementCountSize = size;
        } catch (Exception ignored) {
            cachedElementCount = 0;
            cachedElementCountMtime = -1L;
            cachedElementCountSize = -1L;
        }
        return cachedElementCount;
    }

    public boolean isTemplate() {
        return name != null && name.toLowerCase(Locale.ENGLISH).contains("template");
    }

    public ArrayList<ExternalController> loadControllers() {
        controllers.clear();
        controllersLoaded = false;

        File file = getProfileFile(context, id);
        if (!file.isFile()) {
            controllersLoaded = true;
            return controllers;
        }

        try {
            JSONObject profileJSONObject = new JSONObject(FileUtils.readString(file));
            if (!profileJSONObject.has("controllers")) {
                controllersLoaded = true;
                return controllers;
            }
            JSONArray controllersJSONArray = profileJSONObject.getJSONArray("controllers");
            for (int i = 0; i < controllersJSONArray.length(); i++) {
                JSONObject controllerJSONObject = controllersJSONArray.getJSONObject(i);
                String id = controllerJSONObject.getString("id");
                ExternalController controller = new ExternalController();
                controller.setId(id);
                controller.setName(controllerJSONObject.getString("name"));

                JSONArray controllerBindingsJSONArray = controllerJSONObject.getJSONArray("controllerBindings");
                for (int j = 0; j < controllerBindingsJSONArray.length(); j++) {
                    try {
                        JSONObject controllerBindingJSONObject = controllerBindingsJSONArray.getJSONObject(j);
                        ExternalControllerBinding controllerBinding = new ExternalControllerBinding();
                        controllerBinding.setKeyCode(controllerBindingJSONObject.getInt("keyCode"));
                        controllerBinding.setBinding(Binding.fromString(controllerBindingJSONObject.getString("binding")));
                        controller.addControllerBinding(controllerBinding);
                    } catch (IllegalArgumentException ignored) {
                        // Skip malformed bindings instead of crashing the settings/editor entry.
                    }
                }
                controllers.add(controller);
            }
            controllersLoaded = true;
        }
        catch (JSONException e) {
            e.printStackTrace();
            controllersLoaded = true;
        }
        return controllers;
    }

    public void loadElements(InputControlsView inputControlsView) {
        elements.clear();
        elementsLoaded = false;
        virtualGamepad = false;

        File file = getProfileFile(context, id);
        if (!file.isFile()) return;

        try {
            JSONObject profileJSONObject = new JSONObject(FileUtils.readString(file));
            if (profileJSONObject.has("themeColor")) themeColor = profileJSONObject.getInt("themeColor");
            if (profileJSONObject.has("profileKey")) {
                setProfileKey(profileJSONObject.optString("profileKey", null));
            } else if (profileJSONObject.has("prismProfileKey")) {
                setProfileKey(profileJSONObject.optString("prismProfileKey", null));
            }
            if (profileJSONObject.has("layoutVersion")) setLayoutVersion(profileJSONObject.optInt("layoutVersion", LAYOUT_VERSION_LEGACY));
            if (profileJSONObject.has("builtinVersion")) setBuiltinVersion(profileJSONObject.optInt("builtinVersion", 0));
            if (profileJSONObject.has("drawerToggleX")) setDrawerToggleX((float) profileJSONObject.optDouble("drawerToggleX", DEFAULT_DRAWER_TOGGLE_X));
            if (profileJSONObject.has("drawerToggleY")) setDrawerToggleY((float) profileJSONObject.optDouble("drawerToggleY", DEFAULT_DRAWER_TOGGLE_Y));
            if (profileJSONObject.has("userModified")) userModified = profileJSONObject.optBoolean("userModified", false);
            JSONArray elementsJSONArray = profileJSONObject.getJSONArray("elements");
            for (int i = 0; i < elementsJSONArray.length(); i++) {
                try {
                    JSONObject elementJSONObject = elementsJSONArray.getJSONObject(i);
                    ControlElement element = new ControlElement(inputControlsView);
                    element.setType(ControlElement.Type.valueOf(elementJSONObject.getString("type")));
                    element.setShape(ControlElement.Shape.valueOf(elementJSONObject.getString("shape")));
                    element.setToggleSwitch(elementJSONObject.optBoolean("toggleSwitch", false));
                    float normX = (float) elementJSONObject.getDouble("x");
                    float normY = (float) elementJSONObject.getDouble("y");
                    if (elementJSONObject.has("anchor")) {
                        element.setAnchor(elementJSONObject.optString("anchor", null));
                    }
                    element.setScale((float)elementJSONObject.getDouble("scale"));
                    if ((element.getType() == ControlElement.Type.STICK ||
                            element.getType() == ControlElement.Type.DYNAMIC_STICK) && elementJSONObject.has("deadZone"))
                        element.setDeadZone((float)elementJSONObject.getDouble("deadZone"));
                    if (element.getType() == ControlElement.Type.DYNAMIC_STICK) {
                        if (elementJSONObject.has("areaWidthRatio"))
                            element.setAreaWidthRatio((float)elementJSONObject.getDouble("areaWidthRatio"));
                        if (elementJSONObject.has("areaHeightRatio"))
                            element.setAreaHeightRatio((float)elementJSONObject.getDouble("areaHeightRatio"));
                        if (elementJSONObject.has("stickRadiusRatio"))
                            element.setStickRadiusRatio((float)elementJSONObject.getDouble("stickRadiusRatio"));
                    } else if (element.isFixedDirectionalControl()) {
                        if (elementJSONObject.has("touchAreaWidthRatio"))
                            element.setTouchAreaWidthRatio((float)elementJSONObject.getDouble("touchAreaWidthRatio"));
                        if (elementJSONObject.has("touchAreaHeightRatio"))
                            element.setTouchAreaHeightRatio((float)elementJSONObject.getDouble("touchAreaHeightRatio"));
                    } else if (element.getType() == ControlElement.Type.TRACKPAD) {
                        if (elementJSONObject.has("widthRatio"))
                            element.setWidthRatio((float)elementJSONObject.getDouble("widthRatio"));
                        else if (elementJSONObject.has("areaWidthRatio"))
                            element.setWidthRatio((float)elementJSONObject.getDouble("areaWidthRatio"));
                        if (elementJSONObject.has("heightRatio"))
                            element.setHeightRatio((float)elementJSONObject.getDouble("heightRatio"));
                        else if (elementJSONObject.has("areaHeightRatio"))
                            element.setHeightRatio((float)elementJSONObject.getDouble("areaHeightRatio"));
                        if (elementJSONObject.has("invisibleZone"))
                            element.setInvisibleZone(elementJSONObject.optBoolean("invisibleZone", false));
                    }
                    element.setText(elementJSONObject.optString("text", ""));
                    element.setSubText(elementJSONObject.optString("subText", ""));
                    element.setInDrawer(elementJSONObject.optBoolean("inDrawer", false));
                    element.setTier(elementJSONObject.optString("tier", ControlElement.TIER_SECONDARY));
                    element.setIconId(elementJSONObject.optInt("iconId", 0));
                    if (elementJSONObject.has("range")) element.setRange(ControlElement.Range.valueOf(elementJSONObject.getString("range")));
                    if (elementJSONObject.has("orientation")) element.setOrientation((byte)elementJSONObject.getInt("orientation"));
                    if (elementJSONObject.has("opacity")) element.setOpacity((float)elementJSONObject.getDouble("opacity"));
                    if (elementJSONObject.has("customColor")) element.setCustomColor(elementJSONObject.getInt("customColor"));
                    if (elementJSONObject.has("mouseMoveMode")) element.setMouseMoveMode(elementJSONObject.getBoolean("mouseMoveMode"));
                    if (elementJSONObject.has("customIconPath")) element.setCustomIconPath(elementJSONObject.getString("customIconPath"));

                    JSONArray bindingsJSONArray = elementJSONObject.getJSONArray("bindings");
                    boolean hasGamepadBinding = false;
                    for (int j = 0; j < bindingsJSONArray.length(); j++) {
                        Binding binding = Binding.fromString(bindingsJSONArray.getString(j));
                        element.setBindingAt(j, binding);
                        if (binding.isGamepad()) hasGamepadBinding = true;
                    }

                    element.setNormalizedPosition(normX, normY);
                    element.applyNormalizedPosition(this);

                    if (!virtualGamepad && hasGamepadBinding) virtualGamepad = true;
                    elements.add(element);
                } catch (IllegalArgumentException ignored) {
                    // Skip elements with unknown enum values rather than aborting the editor.
                }
            }
            elementsLoaded = true;
            cachedElementCount = elements.size();
            cachedVirtualGamepad = virtualGamepad;
            cachedVirtualGamepadMtime = file.lastModified();
            cachedVirtualGamepadSize = file.length();
        }
        catch (JSONException e) {
            e.printStackTrace();
        }
    }

    public void reprojectElements(InputControlsView inputControlsView) {
        if (!elementsLoaded || inputControlsView == null) return;
        for (ControlElement element : elements) {
            element.applyNormalizedPosition(this);
        }
        if (!inputControlsView.isEditMode() && inputControlsView.getSafeWidth() > inputControlsView.getSafeHeight()) {
            resolveShortLandscapeOverlaps(elements, inputControlsView);
        }
    }

    private static boolean isCircularControl(ControlElement e) {
        return e.getType() == ControlElement.Type.STICK
                || e.getType() == ControlElement.Type.D_PAD
                || (e.getType() == ControlElement.Type.BUTTON && e.getShape() == ControlElement.Shape.CIRCLE);
    }

    public static void resolveShortLandscapeOverlaps(List<ControlElement> allElements, InputControlsView view) {
        ArrayList<ControlElement> visible = new ArrayList<>();
        for (ControlElement e : allElements) {
            if (!e.isBackgroundZone() && !e.isInDrawer()) {
                visible.add(e);
            }
        }
        int count = visible.size();
        if (count < 2) return;

        int safeLeft = view.getSafeLeft();
        int safeTop = view.getSafeTop();
        int safeRight = view.getSafeRight();
        int safeBottom = view.getSafeBottom();
        int margin = Math.max(4, Math.round(view.getLayoutUnit() * 0.35f));
        int minGap = Math.max(4, Math.round(view.getLayoutUnit() * 0.2f));

        for (int pass = 0; pass < 6; pass++) {
            boolean moved = false;
            for (int i = 0; i < count; i++) {
                ControlElement a = visible.get(i);
                for (int j = i + 1; j < count; j++) {
                    ControlElement b = visible.get(j);
                    android.graphics.Rect ra = a.getBoundingBox();
                    android.graphics.Rect rb = b.getBoundingBox();

                    float pushX = 0f;
                    float pushY = 0f;
                    if (isCircularControl(a) && isCircularControl(b)) {
                        float dx = rb.centerX() - ra.centerX();
                        float dy = rb.centerY() - ra.centerY();
                        float dist = (float) Math.hypot(dx, dy);
                        float touchingDist = (ra.width() + rb.width()) * 0.5f;
                        if (dist >= touchingDist) continue;
                        float overlap = (touchingDist + minGap) - dist;
                        if (dist < 0.001f) {
                            pushY = overlap * 0.5f;
                        } else {
                            pushX = (dx / dist) * overlap * 0.5f;
                            pushY = (dy / dist) * overlap * 0.5f;
                        }
                    } else {
                        int ox = Math.min(ra.right, rb.right) - Math.max(ra.left, rb.left);
                        int oy = Math.min(ra.bottom, rb.bottom) - Math.max(ra.top, rb.top);
                        if (ox <= 0 || oy <= 0) continue;
                        if (oy <= ox) {
                            float dir = rb.centerY() >= ra.centerY() ? 1f : -1f;
                            pushY = dir * (oy + minGap) * 0.5f;
                        } else {
                            float dir = rb.centerX() >= ra.centerX() ? 1f : -1f;
                            pushX = dir * (ox + minGap) * 0.5f;
                        }
                    }

                    int halfWa = ra.width() / 2;
                    int halfHa = ra.height() / 2;
                    int halfWb = rb.width() / 2;
                    int halfHb = rb.height() / 2;

                    int nextAx = clampCoord(Math.round(a.getX() - pushX), safeLeft + halfWa + margin, safeRight - halfWa - margin);
                    int nextAy = clampCoord(Math.round(a.getY() - pushY), safeTop + halfHa + margin, safeBottom - halfHa - margin);
                    int nextBx = clampCoord(Math.round(b.getX() + pushX), safeLeft + halfWb + margin, safeRight - halfWb - margin);
                    int nextBy = clampCoord(Math.round(b.getY() + pushY), safeTop + halfHb + margin, safeBottom - halfHb - margin);

                    if (nextAx != a.getX() || nextAy != a.getY()) {
                        a.setX(nextAx);
                        a.setY(nextAy);
                        moved = true;
                    }
                    if (nextBx != b.getX() || nextBy != b.getY()) {
                        b.setX(nextBx);
                        b.setY(nextBy);
                        moved = true;
                    }
                }
            }
            if (!moved) break;
        }
    }

    private static int clampCoord(int value, int min, int max) {
        if (min > max) return (min + max) / 2;
        return Math.max(min, Math.min(max, value));
    }
}
