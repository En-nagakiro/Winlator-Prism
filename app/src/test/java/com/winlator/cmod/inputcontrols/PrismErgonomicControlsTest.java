package com.winlator.cmod.inputcontrols;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Rect;
import android.view.MotionEvent;

import androidx.preference.PreferenceManager;

import com.winlator.cmod.core.FileUtils;
import com.winlator.cmod.widget.InputControlsView;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class PrismErgonomicControlsTest {
    private static final String[] EXPECTED_KEYS = {
            InputControlsManager.KEY_PARRY_2D_NINE_SOLS,
            InputControlsManager.KEY_SOULS_SEKIRO_ARPG,
            InputControlsManager.KEY_FPS_TPS_TOUCH,
            InputControlsManager.KEY_TOUCH_ASSIST_MINIMAL,
            InputControlsManager.KEY_METROIDVANIA_2D,
            InputControlsManager.KEY_HACK_SLASH_3D,
            InputControlsManager.KEY_ISOMETRIC_ACTION_SHMUP,
            InputControlsManager.KEY_STANDARD_GAMEPAD
    };

    private static final class ViewportSpec {
        final String name;
        final int width;
        final int height;
        final float density;
        final int insetLeft;
        final int insetTop;
        final int insetRight;
        final int insetBottom;
        final boolean enforcePhoneDpSpec;

        ViewportSpec(String name, int width, int height, float density,
                     int insetLeft, int insetTop, int insetRight, int insetBottom,
                     boolean enforcePhoneDpSpec) {
            this.name = name;
            this.width = width;
            this.height = height;
            this.density = density;
            this.insetLeft = insetLeft;
            this.insetTop = insetTop;
            this.insetRight = insetRight;
            this.insetBottom = insetBottom;
            this.enforcePhoneDpSpec = enforcePhoneDpSpec;
        }
    }

    private static final ViewportSpec[] VIEWPORTS = {
            new ViewportSpec("16:9 1920x1080", 1920, 1080, 2.75f, 0, 0, 0, 0, true),
            new ViewportSpec("20:9 2400x1080 + cutout/nav", 2400, 1080, 2.50f, 88, 0, 0, 48, true),
            new ViewportSpec("21:9 2520x1080 + cutout/nav", 2520, 1080, 2.625f, 96, 0, 0, 48, true),
            new ViewportSpec("16:10 2560x1600 tablet", 2560, 1600, 1.75f, 0, 0, 0, 0, false)
    };

    private Context context;

    @Before
    public void setUp() {
        context = RuntimeEnvironment.getApplication();
        clearProfilesDirAndPrefs();
    }

    private void clearProfilesDirAndPrefs() {
        File dir = InputControlsManager.getProfilesDir(context);
        File[] files = dir.listFiles();
        if (files != null) {
            for (File f : files) f.delete();
        }
        SharedPreferences sp = PreferenceManager.getDefaultSharedPreferences(context);
        sp.edit()
                .remove("inputcontrols_app_version")
                .remove("prism_presets_version")
                .apply();
    }

    private static double edgeGapPx(ControlElement e1, Rect b1, ControlElement e2, Rect b2) {
        boolean c1 = e1.getType() == ControlElement.Type.STICK
                || e1.getType() == ControlElement.Type.D_PAD
                || (e1.getType() == ControlElement.Type.BUTTON && e1.getShape() == ControlElement.Shape.CIRCLE);
        boolean c2 = e2.getType() == ControlElement.Type.STICK
                || e2.getType() == ControlElement.Type.D_PAD
                || (e2.getType() == ControlElement.Type.BUTTON && e2.getShape() == ControlElement.Shape.CIRCLE);
        if (c1 && c2) {
            double r1 = b1.width() * 0.5;
            double r2 = b2.width() * 0.5;
            double dist = Math.hypot(b1.centerX() - b2.centerX(), b1.centerY() - b2.centerY());
            return dist - r1 - r2;
        }
        int dx = Math.max(0, Math.max(b1.left - b2.right, b2.left - b1.right));
        int dy = Math.max(0, Math.max(b1.top - b2.bottom, b2.top - b1.bottom));
        if (dx == 0 && dy == 0) {
            int ox = Math.min(b1.right, b2.right) - Math.max(b1.left, b2.left);
            int oy = Math.min(b1.bottom, b2.bottom) - Math.max(b1.top, b2.top);
            return -Math.min(ox, oy);
        }
        return Math.hypot(dx, dy);
    }

    @Test
    public void bundledAssetsExcludeDeletedStockGamepadsAndBrandingPrefixes() throws Exception {
        String[] assetFiles = context.getAssets().list("inputcontrols/profiles");
        assertNotNull(assetFiles);
        Set<String> assetSet = new HashSet<>(Arrays.asList(assetFiles));
        assertFalse("Legacy controls-3.icp must be removed", assetSet.contains("controls-3.icp"));
        assertFalse("Legacy controls-4.icp must be removed", assetSet.contains("controls-4.icp"));

        InputControlsManager manager = new InputControlsManager(context);
        ArrayList<ControlsProfile> all = manager.getProfiles();
        assertFalse(all.isEmpty());
        for (ControlsProfile profile : all) {
            assertNotNull(profile.getName());
            assertFalse("Profile name must not carry branding prefix: " + profile.getName(),
                    profile.getName().contains("\u68f1\u955c"));
            assertNotEquals("Virtual Gamepad", profile.getName());
            assertNotEquals("PC Gamepad", profile.getName());
        }

        for (String key : EXPECTED_KEYS) {
            ControlsProfile byKey = manager.getProfileByKey(key);
            assertNotNull("Expected bundled profile for key: " + key, byKey);
            assertEquals(byKey.id, manager.resolveProfileIdByKey(key));
            assertEquals(ControlsProfile.LAYOUT_VERSION_V2, byKey.getLayoutVersion());
            assertFalse(byKey.isUserModified());
        }
        assertEquals(0, manager.resolveProfileIdByKey("nonexistent_key"));
        assertEquals(0, manager.resolveProfileIdByKey(null));
    }

    @Test
    public void allBundledV2ProfilesPassErgonomicGeometryAcrossAspectRatios() {
        InputControlsManager manager = new InputControlsManager(context);
        ArrayList<ControlsProfile> profiles = manager.getProfiles(true);
        assertTrue(profiles.size() >= 9);

        for (ControlsProfile profile : profiles) {
            assertEquals("Expected layoutVersion=2 for " + profile.getName(),
                    ControlsProfile.LAYOUT_VERSION_V2, profile.getLayoutVersion());

            for (ViewportSpec vp : VIEWPORTS) {
                InputControlsView view = new InputControlsView(context);
                view.layout(0, 0, vp.width, vp.height);
                view.setSafeInsetsForTesting(vp.insetLeft, vp.insetTop, vp.insetRight, vp.insetBottom);
                view.setProfile(profile);
                profile.loadElements(view);

                int safeLeft = view.getSafeLeft();
                int safeTop = view.getSafeTop();
                int safeRight = view.getSafeRight();
                int safeBottom = view.getSafeBottom();

                List<ControlElement> visible = new ArrayList<>();
                for (ControlElement el : profile.getElements()) {
                    if (el.isBackgroundZone()) continue;
                    Rect box = el.getBoundingBox();
                    String tag = "[" + profile.getName() + " | " + vp.name + " | " + el.getText() + "/" + el.getBindingAt(0) + "]";

                    assertTrue(tag + " intrudes left safe area: " + box.left + " < " + safeLeft, box.left >= safeLeft);
                    assertTrue(tag + " intrudes right safe area: " + box.right + " > " + safeRight, box.right <= safeRight);
                    assertTrue(tag + " intrudes top safe area: " + box.top + " < " + safeTop, box.top >= safeTop);
                    assertTrue(tag + " intrudes bottom gesture/nav bar: " + box.bottom + " > " + safeBottom, box.bottom <= safeBottom);

                    if (vp.enforcePhoneDpSpec && el.getType() == ControlElement.Type.BUTTON) {
                        float minDp = Math.min(box.width(), box.height()) / vp.density;
                        float requiredDp = (el.getShape() == ControlElement.Shape.CIRCLE && el.getScale() >= 0.96f)
                                ? 48.0f : 44.0f;
                        assertTrue(tag + " too small: " + minDp + "dp < " + requiredDp + "dp",
                                minDp + 0.1f >= requiredDp);
                    }
                    visible.add(el);
                }

                for (int i = 0; i < visible.size(); i++) {
                    ControlElement e1 = visible.get(i);
                    Rect b1 = e1.getBoundingBox();
                    for (int j = i + 1; j < visible.size(); j++) {
                        ControlElement e2 = visible.get(j);
                        Rect b2 = e2.getBoundingBox();
                        String pair = "[" + profile.getName() + " | " + vp.name + "] "
                                + e1.getText() + "(" + e1.getBindingAt(0) + ") <-> "
                                + e2.getText() + "(" + e2.getBindingAt(0) + ")";
                        assertFalse("AABB overlap " + pair + " " + b1 + " vs " + b2, Rect.intersects(b1, b2));
                        double gapPx = edgeGapPx(e1, b1, e2, b2);
                        assertTrue("Visual overlap " + pair + ": " + gapPx + "px", gapPx >= 0.0);
                        if (vp.enforcePhoneDpSpec) {
                            double gapDp = gapPx / vp.density;
                            assertTrue("Gap below 12dp " + pair + ": " + gapDp + "dp", gapDp + 0.05 >= 12.0);
                        }
                    }
                }
            }
        }
    }

    @Test
    public void onSizeChangedReprojectsV2ElementsToNewViewport() {
        InputControlsManager manager = new InputControlsManager(context);
        ControlsProfile sekiro = manager.getProfileByKey(InputControlsManager.KEY_SOULS_SEKIRO_ARPG);
        assertNotNull(sekiro);

        InputControlsView view = new InputControlsView(context);
        view.layout(0, 0, 1920, 1080);
        view.setProfile(sekiro);
        sekiro.loadElements(view);

        ControlElement attack = findElementByBinding(sekiro, Binding.GAMEPAD_BUTTON_R1);
        assertNotNull(attack);
        int x169 = attack.getX();

        // Resize to 20:9 ultrawide: right-anchored combat button must track the new right edge
        view.layout(0, 0, 2400, 1080);
        int x209 = attack.getX();
        assertTrue("Right-anchored Attack button should shift right on 20:9 resize: " + x169 + " -> " + x209,
                x209 > x169 + 300);
    }

    @Test
    public void trackpadSwipeCameraHasBackgroundPriorityAndIdleZeroesAfterDelay() {
        InputControlsManager manager = new InputControlsManager(context);
        ControlsProfile sekiro = manager.getProfileByKey(InputControlsManager.KEY_SOULS_SEKIRO_ARPG);
        assertNotNull(sekiro);

        InputControlsView view = new InputControlsView(context);
        view.layout(0, 0, 2400, 1080);
        view.setSafeInsetsForTesting(88, 0, 0, 48);
        view.setProfile(sekiro);
        sekiro.loadElements(view);

        ControlElement attack = findElementByBinding(sekiro, Binding.GAMEPAD_BUTTON_R1);
        ControlElement cameraZone = null;
        for (ControlElement el : sekiro.getElements()) {
            if (el.isBackgroundCameraZone()) {
                cameraZone = el;
                break;
            }
        }
        assertNotNull(attack);
        assertNotNull("Sekiro profile must include right-half invisible swipe camera TRACKPAD", cameraZone);
        assertTrue("Attack button should lie inside right-half camera zone to verify priority",
                cameraZone.getBoundingBox().contains(attack.getX(), attack.getY()));

        // 1. Touching Attack button must trigger R1, NOT right-stick camera
        MotionEvent downBtn = MotionEvent.obtain(100, 100, MotionEvent.ACTION_DOWN, attack.getX(), attack.getY(), 0);
        view.onTouchEvent(downBtn);
        assertTrue("Foreground Attack button must win hit over background camera zone",
                sekiro.getGamepadState().isPressed(ExternalController.IDX_BUTTON_R1));
        assertEquals(0f, sekiro.getGamepadState().thumbRX, 0.0001f);
        MotionEvent upBtn = MotionEvent.obtain(100, 140, MotionEvent.ACTION_UP, attack.getX(), attack.getY(), 0);
        view.onTouchEvent(upBtn);
        assertFalse(sekiro.getGamepadState().isPressed(ExternalController.IDX_BUTTON_R1));
        downBtn.recycle();
        upBtn.recycle();

        // 2. Swiping on open right-half screen must drive thumbRX and auto-zero after ~36ms idle
        float openX = 1480f;
        float openY = 360f;
        assertTrue(cameraZone.getBoundingBox().contains((int) openX, (int) openY));
        MotionEvent camDown = MotionEvent.obtain(200, 200, MotionEvent.ACTION_DOWN, openX, openY, 0);
        MotionEvent camMove = MotionEvent.obtain(200, 216, MotionEvent.ACTION_MOVE, openX + 60f, openY - 12f, 0);
        view.onTouchEvent(camDown);
        view.onTouchEvent(camMove);
        assertTrue("Swiping right-half camera zone must produce non-zero thumbRX",
                sekiro.getGamepadState().thumbRX > 0.1f);

        // Keep finger down with no further MOVE events; idle-zero timer must stop rotation
        ShadowLooper.idleMainLooper(ControlElement.TRACKPAD_IDLE_ZERO_DELAY_MS + 20L, TimeUnit.MILLISECONDS);
        assertEquals("Camera thumbRX must auto-zero when thumb pauses", 0f, sekiro.getGamepadState().thumbRX, 0.0001f);
        assertEquals("Camera thumbRY must auto-zero when thumb pauses", 0f, sekiro.getGamepadState().thumbRY, 0.0001f);

        MotionEvent camUp = MotionEvent.obtain(200, 300, MotionEvent.ACTION_UP, openX + 60f, openY - 12f, 0);
        view.onTouchEvent(camUp);
        camDown.recycle();
        camMove.recycle();
        camUp.recycle();
    }

    @Test
    public void hiddenTouchscreenControlsIgnoreTouchesAndReleaseActivePresses() {
        InputControlsManager manager = new InputControlsManager(context);
        ControlsProfile nineSols = manager.getProfileByKey(InputControlsManager.KEY_PARRY_2D_NINE_SOLS);
        assertNotNull(nineSols);

        InputControlsView view = new InputControlsView(context);
        view.layout(0, 0, 2400, 1080);
        view.setProfile(nineSols);
        nineSols.loadElements(view);

        ControlElement attack = findElementByBinding(nineSols, Binding.GAMEPAD_BUTTON_X);
        assertNotNull(attack);

        // Hide controls (as happens when a physical controller connects)
        view.setShowTouchscreenControls(false);
        MotionEvent downHidden = MotionEvent.obtain(10, 10, MotionEvent.ACTION_DOWN, attack.getX(), attack.getY(), 0);
        view.onTouchEvent(downHidden);
        assertFalse("Hidden virtual controls must NOT intercept touches",
                nineSols.getGamepadState().isPressed(ExternalController.IDX_BUTTON_X));
        downHidden.recycle();

        // Re-show, hold Attack, then hide mid-press -> must release X so it does not stick
        view.setShowTouchscreenControls(true);
        MotionEvent downVisible = MotionEvent.obtain(50, 50, MotionEvent.ACTION_DOWN, attack.getX(), attack.getY(), 0);
        view.onTouchEvent(downVisible);
        assertTrue(nineSols.getGamepadState().isPressed(ExternalController.IDX_BUTTON_X));
        view.setShowTouchscreenControls(false);
        assertFalse("Hiding touchscreen controls mid-press must release active button state",
                nineSols.getGamepadState().isPressed(ExternalController.IDX_BUTTON_X));
        downVisible.recycle();
    }

    @Test
    public void upgradeRemovesUnmodifiedLegacyGamepadsAndPreservesUserModifiedProfiles() throws Exception {
        File dir = InputControlsManager.getProfilesDir(context);
        dir.mkdirs();

        // 1. Seed unmodified legacy Virtual Gamepad (id=3) -> should be deleted on upgrade
        FileUtils.writeString(ControlsProfile.getProfileFile(context, 3),
                buildLegacyStockProfileJson(3, "Virtual Gamepad", 15, "D_PAD", 0.31, 0.7333, false));

        // 2. Seed USER-MODIFIED PC Gamepad (id=4) -> must be preserved!
        FileUtils.writeString(ControlsProfile.getProfileFile(context, 4),
                buildLegacyStockProfileJson(4, "PC Gamepad", 15, "D_PAD", 0.42, 0.60, true));

        // 3. Seed USER-MODIFIED legacy controls-101 (moved button, no userModified flag yet like real v1!)
        FileUtils.writeString(ControlsProfile.getProfileFile(context, 101),
                buildLegacyStockProfileJson(101, "\u68f1\u955c \u00b7 \u6807\u51c6\u624b\u67c4 (\u6d6e\u52a8\u5de6\u6447\u6746)",
                        15, "DYNAMIC_STICK", 0.29, 0.51, false));

        // 4. Seed UNMODIFIED legacy controls-102 -> should be cleanly upgraded in-place to v2!
        FileUtils.writeString(ControlsProfile.getProfileFile(context, 102),
                buildLegacyStockProfileJson(102, "\u68f1\u955c \u00b7 \u7ecf\u5178\u53cc\u6447\u6746\u624b\u67c4",
                        15, "STICK", 0.135, 0.72, false));

        SharedPreferences sp = PreferenceManager.getDefaultSharedPreferences(context);
        sp.edit().putInt("inputcontrols_app_version", 1).putInt("prism_presets_version", 1).apply();

        InputControlsManager manager = new InputControlsManager(context);
        manager.getProfiles();

        // Unmodified legacy Virtual Gamepad (id 3) is deleted
        assertFalse("Unmodified legacy Virtual Gamepad (id 3) must be deleted on upgrade",
                ControlsProfile.getProfileFile(context, 3).exists());
        assertNull(manager.getProfile(3));

        // User-modified PC Gamepad (id 4) is preserved
        assertTrue("User-modified PC Gamepad (id 4) must be preserved",
                ControlsProfile.getProfileFile(context, 4).exists());
        assertNotNull(manager.getProfile(4));

        // User-modified legacy controls-101 is preserved untouched at id 101, AND new parry_2d_nine_sols is installed at a free ID
        ControlsProfile preserved101 = manager.getProfile(101);
        assertNotNull(preserved101);
        assertEquals("\u68f1\u955c \u00b7 \u6807\u51c6\u624b\u67c4 (\u6d6e\u52a8\u5de6\u6447\u6746)", preserved101.getName());
        ControlsProfile nineSolsInstalled = manager.getProfileByKey(InputControlsManager.KEY_PARRY_2D_NINE_SOLS);
        assertNotNull("New parry_2d_nine_sols must still be installed at a free ID when id 101 is user-modified",
                nineSolsInstalled);
        assertNotEquals(101, nineSolsInstalled.id);
        assertEquals("2D \u5f39\u53cd\u52a8\u4f5c\uff08\u4e5d\u65e5\uff09", nineSolsInstalled.getName());

        // Unmodified legacy controls-102 is cleanly upgraded in-place to 3D 魂系弹反（只狼）
        ControlsProfile upgraded102 = manager.getProfile(102);
        assertNotNull(upgraded102);
        assertEquals(InputControlsManager.KEY_SOULS_SEKIRO_ARPG, upgraded102.getProfileKey());
        assertEquals("3D \u9b42\u7cfb\u5f39\u53cd\uff08\u53ea\u72fc\uff09", upgraded102.getName());
        assertEquals(ControlsProfile.LAYOUT_VERSION_V2, upgraded102.getLayoutVersion());
    }

    @Test
    public void getProfilesIgnoreTemplatesDoesNotPolluteCacheAndRestoreBuiltInWorks() {
        InputControlsManager manager = new InputControlsManager(context);

        // Call ignoreTemplates=true FIRST, then ignoreTemplates=false: template must NOT vanish from cache
        ArrayList<ControlsProfile> withoutTemplates = manager.getProfiles(true);
        ArrayList<ControlsProfile> withTemplates = manager.getProfiles(false);
        assertEquals("Template profile must remain available when ignoreTemplates=false",
                withoutTemplates.size() + 1, withTemplates.size());
        for (ControlsProfile p : withoutTemplates) {
            assertFalse(p.isTemplate());
        }

        // Rename built-in profile -> userModified becomes true -> restoreBuiltInProfileByKey reverts cleanly
        ControlsProfile nineSols = manager.getProfileByKey(InputControlsManager.KEY_PARRY_2D_NINE_SOLS);
        assertNotNull(nineSols);
        String originalName = nineSols.getName();
        manager.renameProfile(nineSols, "My Custom Nine Sols");
        assertTrue(nineSols.isUserModified());

        ControlsProfile restored = manager.restoreBuiltInProfileByKey(InputControlsManager.KEY_PARRY_2D_NINE_SOLS);
        assertNotNull(restored);
        assertEquals(originalName, restored.getName());
        assertFalse(restored.isUserModified());
        assertEquals(ControlsProfile.LAYOUT_VERSION_V2, restored.getLayoutVersion());
    }

    @Test
    public void newlyAddedButtonsInV2ProfileRoundTripWithoutDriftOnUltrawide() {
        InputControlsManager manager = new InputControlsManager(context);
        ControlsProfile profile = manager.getProfileByKey(InputControlsManager.KEY_PARRY_2D_NINE_SOLS);
        assertNotNull(profile);

        InputControlsView view = new InputControlsView(context);
        view.layout(0, 0, 2400, 1080);
        view.setSafeInsetsForTesting(88, 0, 0, 48);
        view.setProfile(profile);
        profile.loadElements(view);

        int[][] testCoords = {{520, 380}, {1220, 500}, {1960, 460}};
        String[] expectedAnchors = {ControlElement.ANCHOR_LEFT, ControlElement.ANCHOR_CENTER, ControlElement.ANCHOR_RIGHT};
        String[] tags = {"NEW_L", "NEW_C", "NEW_R"};
        for (int i = 0; i < testCoords.length; i++) {
            ControlElement added = new ControlElement(view);
            added.setType(ControlElement.Type.BUTTON);
            added.setShape(ControlElement.Shape.CIRCLE);
            added.setScale(1.0f);
            added.setText(tags[i]);
            added.setBindingAt(0, Binding.KEY_J);
            added.setX(testCoords[i][0]);
            added.setY(testCoords[i][1]);
            // Exercise both direct save (addElement path, anchor == null) and post-drag sync path
            if (i == 0) {
                added.syncNormalizedPositionFromPixels();
                assertEquals(expectedAnchors[i], added.getAnchor());
            } else {
                assertNull(added.getAnchor());
            }
            profile.addElement(added);
        }
        profile.save();

        ControlsProfile reloaded = InputControlsManager.loadProfile(context, ControlsProfile.getProfileFile(context, profile.id));
        assertNotNull(reloaded);
        view.setProfile(reloaded);
        reloaded.loadElements(view);

        for (int i = 0; i < testCoords.length; i++) {
            ControlElement found = null;
            for (ControlElement el : reloaded.getElements()) {
                if (tags[i].equals(el.getText())) {
                    found = el;
                    break;
                }
            }
            assertNotNull("Reloaded profile missing " + tags[i], found);
            assertEquals(expectedAnchors[i], found.getAnchor());
            assertTrue("X drifted for " + tags[i] + ": expected " + testCoords[i][0] + " got " + found.getX(),
                    Math.abs(found.getX() - testCoords[i][0]) <= 2);
            assertTrue("Y drifted for " + tags[i] + ": expected " + testCoords[i][1] + " got " + found.getY(),
                    Math.abs(found.getY() - testCoords[i][1]) <= 2);
        }
    }

    @Test
    public void importProfileStripsProfileKeyToPreventDuplicateOwners() throws Exception {
        InputControlsManager manager = new InputControlsManager(context);
        ControlsProfile builtIn = manager.getProfileByKey(InputControlsManager.KEY_PARRY_2D_NINE_SOLS);
        assertNotNull(builtIn);

        JSONObject exported = new JSONObject(FileUtils.readString(ControlsProfile.getProfileFile(context, builtIn.id)));
        exported.put("name", "Imported Nine Sols Copy");
        ControlsProfile imported = manager.importProfile(exported);
        assertNotNull(imported);
        assertNull("Imported profile must have profileKey stripped to avoid duplicate built-in owners",
                imported.getProfileKey());
        assertTrue(imported.isUserModified());
        assertSame("Built-in profileKey lookup must still resolve uniquely to built-in",
                builtIn, manager.getProfileByKey(InputControlsManager.KEY_PARRY_2D_NINE_SOLS));
    }

    private static ControlElement findElementByBinding(ControlsProfile profile, Binding target) {
        for (ControlElement el : profile.getElements()) {
            if (el.getBindingAt(0) == target) return el;
        }
        return null;
    }

    private static String buildLegacyStockProfileJson(
            int id, String name, int count, String firstType, double firstX, double firstY, boolean userModified) throws Exception {
        JSONObject root = new JSONObject();
        root.put("id", id);
        root.put("name", name);
        root.put("cursorSpeed", 1);
        if (userModified) root.put("userModified", true);
        JSONArray arr = new JSONArray();
        for (int i = 0; i < count; i++) {
            JSONObject el = new JSONObject();
            el.put("type", i == 0 ? firstType : "BUTTON");
            el.put("shape", "CIRCLE");
            JSONArray b = new JSONArray();
            b.put("GAMEPAD_BUTTON_A");
            b.put("NONE");
            b.put("NONE");
            b.put("NONE");
            el.put("bindings", b);
            el.put("scale", 1.0);
            el.put("x", i == 0 ? firstX : 0.5);
            el.put("y", i == 0 ? firstY : 0.5);
            el.put("toggleSwitch", false);
            el.put("text", "");
            el.put("iconId", 0);
            arr.put(el);
        }
        root.put("elements", arr);
        return root.toString();
    }
}
