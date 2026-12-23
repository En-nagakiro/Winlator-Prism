package com.winlator.cmod.inputcontrols;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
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
            InputControlsManager.KEY_SEKIRO_PARRY_3D,
            InputControlsManager.KEY_ACTION_3D_MINIMAL,
            InputControlsManager.KEY_FPS_TPS_TOUCH,
            InputControlsManager.KEY_TOUCH_ASSIST_MINIMAL,
            InputControlsManager.KEY_NINE_SOLS_PARRY_2D,
            InputControlsManager.KEY_HOLLOW_KNIGHT_2D,
            InputControlsManager.KEY_DMC_COMBO_3D,
            InputControlsManager.KEY_TWINSTICK_SHOOTER,
            InputControlsManager.KEY_ELDEN_SOULS_3D,
            InputControlsManager.KEY_BLACK_MYTH_WUKONG_3D,
            InputControlsManager.KEY_PLATFORM_2D_MINIMAL,
            InputControlsManager.KEY_ACTION_ROGUELIKE_GAMEPAD,
            InputControlsManager.KEY_STANDARD_KEYBOARD
    };

    private static final String[][] LEGACY_ALIAS_PAIRS = {
            {InputControlsManager.KEY_SOULS_SEKIRO_ARPG, InputControlsManager.KEY_SEKIRO_PARRY_3D},
            {InputControlsManager.KEY_PARRY_2D_NINE_SOLS, InputControlsManager.KEY_NINE_SOLS_PARRY_2D},
            {InputControlsManager.KEY_METROIDVANIA_2D, InputControlsManager.KEY_PLATFORM_2D_MINIMAL},
            {InputControlsManager.KEY_HACK_SLASH_3D, InputControlsManager.KEY_ACTION_3D_MINIMAL},
            {InputControlsManager.KEY_ISOMETRIC_ACTION_SHMUP, InputControlsManager.KEY_TWINSTICK_SHOOTER},
            {InputControlsManager.KEY_STANDARD_GAMEPAD, InputControlsManager.KEY_ACTION_3D_MINIMAL}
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
            new ViewportSpec("16:10 2560x1600 tablet", 2560, 1600, 1.75f, 0, 0, 0, 0, false),
            new ViewportSpec("4:3 2560x1920 tablet", 2560, 1920, 2.0f, 0, 0, 0, 0, false),
            new ViewportSpec("3:2 2496x1664 foldable", 2496, 1664, 2.3f, 0, 0, 0, 0, false)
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
            assertEquals(InputControlsManager.PRISM_PRESETS_VERSION, byKey.getBuiltinVersion());
            assertFalse(byKey.isUserModified());
        }
        for (String[] pair : LEGACY_ALIAS_PAIRS) {
            ControlsProfile aliased = manager.getProfileByKey(pair[0]);
            ControlsProfile canonical = manager.getProfileByKey(pair[1]);
            assertNotNull("Legacy alias must resolve: " + pair[0], aliased);
            assertSame("Legacy alias " + pair[0] + " must resolve to " + pair[1], canonical, aliased);
        }
        assertEquals(0, manager.resolveProfileIdByKey("nonexistent_key"));
        assertEquals(0, manager.resolveProfileIdByKey(null));
    }

    @Test
    public void standardKeyboardProfileIncludesFullAlphabetDigitsAndModifiers() {
        InputControlsManager manager = new InputControlsManager(context);
        ControlsProfile keyboard = manager.getProfileByKey(InputControlsManager.KEY_STANDARD_KEYBOARD);
        assertNotNull(keyboard);
        assertEquals("\u6807\u51c6\u952e\u76d8", keyboard.getName());

        InputControlsView view = new InputControlsView(context);
        view.layout(0, 0, 1920, 1080);
        view.setProfile(keyboard);
        keyboard.loadElements(view);

        Set<Binding> bindings = new HashSet<>();
        for (ControlElement element : keyboard.getElements()) {
            assertFalse("Standard keyboard keys must be visible without a drawer", element.isInDrawer());
            for (int i = 0; i < element.getBindingCount(); i++) {
                Binding binding = element.getBindingAt(i);
                if (binding != Binding.NONE) bindings.add(binding);
            }
        }
        for (char c = 'A'; c <= 'Z'; c++) {
            assertTrue("Missing letter KEY_" + c, bindings.contains(Binding.valueOf("KEY_" + c)));
        }
        for (char d = '0'; d <= '9'; d++) {
            assertTrue("Missing digit KEY_" + d, bindings.contains(Binding.valueOf("KEY_" + d)));
        }
        for (int i = 1; i <= 12; i++) {
            assertTrue("Missing function KEY_F" + i, bindings.contains(Binding.valueOf("KEY_F" + i)));
        }
        Binding[] required = {
                Binding.KEY_SPACE, Binding.KEY_ENTER, Binding.KEY_ESC, Binding.KEY_TAB,
                Binding.KEY_BKSP, Binding.KEY_DEL, Binding.KEY_SHIFT_L, Binding.KEY_SHIFT_R,
                Binding.KEY_CTRL_L, Binding.KEY_ALT_L, Binding.KEY_UP, Binding.KEY_DOWN,
                Binding.KEY_LEFT, Binding.KEY_RIGHT, Binding.KEY_COMMA, Binding.KEY_PERIOD,
                Binding.KEY_SLASH, Binding.KEY_PG_UP, Binding.KEY_PG_DOWN
        };
        for (Binding binding : required) {
            assertTrue("Missing " + binding, bindings.contains(binding));
        }
    }

    @Test
    public void allBundledV2ProfilesPassErgonomicGeometryAcrossAspectRatios() {
        InputControlsManager manager = new InputControlsManager(context);
        ArrayList<ControlsProfile> profiles = manager.getProfiles(true);
        assertTrue(profiles.size() >= 12);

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
                        float requiredDp;
                        if (profile.getBuiltinVersion() >= 4) {
                            if (el.isPrimaryTier()) requiredDp = 56.0f;
                            else if (el.isUtilityTier() || el.isInDrawer()) requiredDp = 38.0f;
                            else requiredDp = 46.0f;
                        } else {
                            requiredDp = el.isInDrawer() ? 38.0f : 42.0f;
                        }
                        assertTrue(tag + " too small: " + minDp + "dp < " + requiredDp + "dp",
                                minDp + 0.1f >= requiredDp);
                    }
                    visible.add(el);
                }

                Rect drawerPill = view.hasDrawerElements() ? view.getDrawerToggleBounds() : null;
                if (drawerPill != null) {
                    assertTrue("Drawer toggle pill intrudes safe area on " + profile.getName(),
                            drawerPill.left >= safeLeft && drawerPill.right <= safeRight
                                    && drawerPill.top >= safeTop && drawerPill.bottom <= safeBottom);
                    for (ControlElement el : visible) {
                        assertFalse("Drawer toggle pill overlaps " + el.getText() + " on " + profile.getName() + " " + vp.name,
                                Rect.intersects(drawerPill, el.getBoundingBox()));
                    }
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
                        boolean bothCircles = e1.getType() == ControlElement.Type.BUTTON && e1.getShape() == ControlElement.Shape.CIRCLE
                                && e2.getType() == ControlElement.Type.BUTTON && e2.getShape() == ControlElement.Shape.CIRCLE;
                        if (!bothCircles) {
                            assertFalse("AABB overlap " + pair + " " + b1 + " vs " + b2, Rect.intersects(b1, b2));
                        }
                        double gapPx = edgeGapPx(e1, b1, e2, b2);
                        assertTrue("Visual overlap " + pair + ": " + gapPx + "px", gapPx >= 0.0);
                        if (vp.enforcePhoneDpSpec) {
                            double gapDp = gapPx / vp.density;
                            assertTrue("Gap below 8dp " + pair + ": " + gapDp + "dp", gapDp + 0.05 >= 8.0);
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
        ShadowLooper.idleMainLooper(80L, TimeUnit.MILLISECONDS);
        assertFalse(sekiro.getGamepadState().isPressed(ExternalController.IDX_BUTTON_R1));
        downBtn.recycle();
        upBtn.recycle();

        // 2. Swiping on open right-half screen must drive thumbRX and auto-zero after ~36ms idle
        float[] openPt = findOpenPointInZone(sekiro, view, cameraZone);
        assertNotNull("Expected open swipe point inside right-half camera zone", openPt);
        float openX = openPt[0];
        float openY = openPt[1];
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

        // User-modified legacy controls-101 is preserved untouched at id 101, AND new sekiro_parry_3d is installed at a free ID
        ControlsProfile preserved101 = manager.getProfile(101);
        assertNotNull(preserved101);
        assertEquals("\u68f1\u955c \u00b7 \u6807\u51c6\u624b\u67c4 (\u6d6e\u52a8\u5de6\u6447\u6746)", preserved101.getName());
        ControlsProfile sekiroInstalled = manager.getProfileByKey(InputControlsManager.KEY_SEKIRO_PARRY_3D);
        assertNotNull("New sekiro_parry_3d must still be installed at a free ID when id 101 is user-modified",
                sekiroInstalled);
        assertNotEquals(101, sekiroInstalled.id);
        assertEquals("\u53ea\u72fc\uff1a\u5f71\u901d\u4e8c\u5ea6", sekiroInstalled.getName());

        // Unmodified legacy controls-102 is cleanly upgraded in-place to v3 action_3d_minimal
        ControlsProfile upgraded102 = manager.getProfile(102);
        assertNotNull(upgraded102);
        assertEquals(InputControlsManager.KEY_ACTION_3D_MINIMAL, upgraded102.getProfileKey());
        assertEquals("\u901a\u7528 3D \u52a8\u4f5c", upgraded102.getName());
        assertEquals(ControlsProfile.LAYOUT_VERSION_V2, upgraded102.getLayoutVersion());
        assertEquals(InputControlsManager.PRISM_PRESETS_VERSION, upgraded102.getBuiltinVersion());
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

    @Test
    public void subTextDrawerFieldsAndRendererDrawRoundTripCleanly() {
        InputControlsView view = new InputControlsView(context);
        view.layout(0, 0, 2400, 1080);

        ControlsProfile profile = new ControlsProfile(context, 901);
        profile.setName("EngineV3Test");
        profile.setLayoutVersion(ControlsProfile.LAYOUT_VERSION_V2);
        profile.setBuiltinVersion(InputControlsManager.PRISM_PRESETS_VERSION);
        profile.setDrawerToggleX(0.48f);
        profile.setDrawerToggleY(0.07f);

        ControlElement parry = new ControlElement(view);
        parry.setType(ControlElement.Type.BUTTON);
        parry.setShape(ControlElement.Shape.CIRCLE);
        parry.setText("\u5f39");
        parry.setSubText("LB");
        parry.setTier(ControlElement.TIER_PRIMARY);
        parry.setToggleSwitch(true);
        parry.setBindingAt(0, Binding.GAMEPAD_BUTTON_L1);
        parry.setNormalizedPosition(0.84f, 0.72f);
        parry.applyNormalizedPosition(profile);
        profile.addElement(parry);

        ControlElement drawerStart = new ControlElement(view);
        drawerStart.setType(ControlElement.Type.BUTTON);
        drawerStart.setShape(ControlElement.Shape.ROUND_RECT);
        drawerStart.setText("\u83dc");
        drawerStart.setSubText("START");
        drawerStart.setInDrawer(true);
        drawerStart.setTier(ControlElement.TIER_UTILITY);
        drawerStart.setBindingAt(0, Binding.GAMEPAD_BUTTON_START);
        drawerStart.setNormalizedPosition(0.32f, 0.14f);
        drawerStart.applyNormalizedPosition(profile);
        profile.addElement(drawerStart);

        ControlElement secondaryFallback = new ControlElement(view);
        secondaryFallback.setType(ControlElement.Type.BUTTON);
        secondaryFallback.setShape(ControlElement.Shape.CIRCLE);
        secondaryFallback.setText("\u8df3");
        secondaryFallback.setTier("unknown_tier_value");
        assertEquals(ControlElement.TIER_SECONDARY, secondaryFallback.getTier());
        secondaryFallback.setBindingAt(0, Binding.GAMEPAD_BUTTON_A);
        secondaryFallback.setNormalizedPosition(0.74f, 0.78f);
        secondaryFallback.applyNormalizedPosition(profile);
        profile.addElement(secondaryFallback);

        ControlElement dynStick = new ControlElement(view);
        dynStick.setType(ControlElement.Type.DYNAMIC_STICK);
        dynStick.setAreaWidthRatio(0.45f);
        dynStick.setAreaHeightRatio(0.70f);
        dynStick.setBindingAt(0, Binding.GAMEPAD_LEFT_THUMB_UP);
        dynStick.setBindingAt(1, Binding.GAMEPAD_LEFT_THUMB_RIGHT);
        dynStick.setBindingAt(2, Binding.GAMEPAD_LEFT_THUMB_DOWN);
        dynStick.setBindingAt(3, Binding.GAMEPAD_LEFT_THUMB_LEFT);
        dynStick.setNormalizedPosition(0.24f, 0.56f);
        dynStick.applyNormalizedPosition(profile);
        profile.addElement(dynStick);

        view.setProfile(profile);
        profile.save();

        ControlsProfile reloaded = InputControlsManager.loadProfile(context, ControlsProfile.getProfileFile(context, 901));
        assertNotNull(reloaded);
        assertEquals(0.48f, reloaded.getDrawerToggleX(), 0.001f);
        assertEquals(0.07f, reloaded.getDrawerToggleY(), 0.001f);
        assertEquals(InputControlsManager.PRISM_PRESETS_VERSION, reloaded.getBuiltinVersion());
        view.setProfile(reloaded);
        reloaded.loadElements(view);

        ControlElement rParry = findElementByBinding(reloaded, Binding.GAMEPAD_BUTTON_L1);
        ControlElement rStart = findElementByBinding(reloaded, Binding.GAMEPAD_BUTTON_START);
        ControlElement rJump = findElementByBinding(reloaded, Binding.GAMEPAD_BUTTON_A);
        assertNotNull(rParry);
        assertNotNull(rStart);
        assertNotNull(rJump);
        assertEquals("\u5f39", rParry.getText());
        assertEquals("LB", rParry.getSubText());
        assertTrue(rParry.isPrimaryTier());
        assertFalse(rParry.isInDrawer());
        assertEquals("START", rStart.getSubText());
        assertTrue(rStart.isUtilityTier());
        assertTrue(rStart.isInDrawer());
        assertEquals(ControlElement.TIER_SECONDARY, rJump.getTier());
        assertFalse(rJump.isPrimaryTier());
        assertFalse(rJump.isUtilityTier());

        // Exercise rendering across Prism Glass, Minimal Outline, Classic, active toggle ring, edit mode, and drawer pill
        Bitmap bmp = Bitmap.createBitmap(2400, 1080, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bmp);
        rParry.setSelected(true);
        for (int style : new int[]{PrismControlsConfig.STYLE_PRISM_GLASS, PrismControlsConfig.STYLE_MINIMAL_OUTLINE, PrismControlsConfig.STYLE_CLASSIC}) {
            view.setControlsStyle(style);
            view.setEditMode(false);
            view.setDrawerExpanded(false);
            view.draw(canvas);
            view.setDrawerExpanded(true);
            view.draw(canvas);
            view.setEditMode(true);
            view.draw(canvas);
        }
        bmp.recycle();
    }

    @Test
    public void collapsibleDrawerHidesBlocksHitTestConsumesToggleAndReleasesHeldPressOnCollapse() {
        InputControlsView view = new InputControlsView(context);
        view.layout(0, 0, 2400, 1080);

        ControlsProfile profile = new ControlsProfile(context, 902);
        profile.setName("DrawerRuntimeTest");
        profile.setLayoutVersion(ControlsProfile.LAYOUT_VERSION_V2);
        profile.setDrawerToggleX(0.50f);
        profile.setDrawerToggleY(0.068f);

        ControlElement attack = new ControlElement(view);
        attack.setType(ControlElement.Type.BUTTON);
        attack.setShape(ControlElement.Shape.CIRCLE);
        attack.setText("\u653b");
        attack.setSubText("RB");
        attack.setBindingAt(0, Binding.GAMEPAD_BUTTON_R1);
        attack.setNormalizedPosition(0.86f, 0.72f);
        attack.applyNormalizedPosition(profile);
        profile.addElement(attack);

        ControlElement drawerMenu = new ControlElement(view);
        drawerMenu.setType(ControlElement.Type.BUTTON);
        drawerMenu.setShape(ControlElement.Shape.ROUND_RECT);
        drawerMenu.setText("\u83dc");
        drawerMenu.setSubText("START");
        drawerMenu.setInDrawer(true);
        drawerMenu.setBindingAt(0, Binding.GAMEPAD_BUTTON_START);
        drawerMenu.setNormalizedPosition(0.32f, 0.16f);
        drawerMenu.applyNormalizedPosition(profile);
        profile.addElement(drawerMenu);

        view.setProfile(profile);
        assertTrue(view.hasDrawerElements());
        assertFalse("Drawer must start collapsed", view.isDrawerExpanded());

        // 1. Tapping drawer button while collapsed must NOT trigger START
        MotionEvent hiddenDown = MotionEvent.obtain(10, 10, MotionEvent.ACTION_DOWN, drawerMenu.getX(), drawerMenu.getY(), 0);
        MotionEvent hiddenUp = MotionEvent.obtain(10, 30, MotionEvent.ACTION_UP, drawerMenu.getX(), drawerMenu.getY(), 0);
        view.onTouchEvent(hiddenDown);
        assertFalse("Collapsed drawer element must not respond to touch",
                profile.getGamepadState().isPressed(ExternalController.IDX_BUTTON_START));
        view.onTouchEvent(hiddenUp);
        hiddenDown.recycle();
        hiddenUp.recycle();

        // 2. Tapping the drawer toggle pill expands the drawer and consumes the touch
        Rect pill = view.getDrawerToggleBounds();
        assertFalse(pill.isEmpty());
        MotionEvent toggleDown = MotionEvent.obtain(50, 50, MotionEvent.ACTION_DOWN, pill.centerX(), pill.centerY(), 0);
        MotionEvent toggleUp = MotionEvent.obtain(50, 70, MotionEvent.ACTION_UP, pill.centerX(), pill.centerY(), 0);
        view.onTouchEvent(toggleDown);
        assertTrue("Tapping toggle pill must expand drawer", view.isDrawerExpanded());
        assertFalse(profile.getGamepadState().isPressed(ExternalController.IDX_BUTTON_R1));
        assertFalse(profile.getGamepadState().isPressed(ExternalController.IDX_BUTTON_START));
        view.onTouchEvent(toggleUp);
        toggleDown.recycle();
        toggleUp.recycle();

        // 3. Holding drawer button while expanded presses START, and collapsing drawer releases it cleanly
        MotionEvent openDown = MotionEvent.obtain(100, 100, MotionEvent.ACTION_DOWN, drawerMenu.getX(), drawerMenu.getY(), 0);
        view.onTouchEvent(openDown);
        assertTrue("Expanded drawer element must respond to touch",
                profile.getGamepadState().isPressed(ExternalController.IDX_BUTTON_START));
        view.setDrawerExpanded(false);
        assertFalse("Collapsing drawer must release any held drawer element",
                profile.getGamepadState().isPressed(ExternalController.IDX_BUTTON_START));
        openDown.recycle();

        // 4. Switching profile resets drawerExpanded to false
        view.setDrawerExpanded(true);
        assertTrue(view.isDrawerExpanded());
        view.setProfile(profile);
        assertFalse("setProfile must reset drawerExpanded to false", view.isDrawerExpanded());
    }

    @Test
    public void cameraSensitivityClampsAndScalesTrackpadGamepadAndMouseAim() {
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(context);
        assertEquals(PrismControlsConfig.CAMERA_SENSITIVITY_MIN, PrismControlsConfig.clampCameraSensitivity(0.05f), 0.0001f);
        assertEquals(PrismControlsConfig.CAMERA_SENSITIVITY_MAX, PrismControlsConfig.clampCameraSensitivity(9.0f), 0.0001f);
        assertEquals(PrismControlsConfig.CAMERA_SENSITIVITY_DEFAULT, PrismControlsConfig.clampCameraSensitivity(Float.NaN), 0.0001f);

        PrismControlsConfig.setCameraSensitivity(prefs, 1.8f);
        assertEquals(1.8f, PrismControlsConfig.getCameraSensitivity(prefs), 0.0001f);

        // 1. Gamepad right-stick TRACKPAD scaling + refreshPrismPreferences must NOT clobber per-game sensitivity
        InputControlsView view = new InputControlsView(context);
        view.layout(0, 0, 2400, 1080);
        assertEquals(1.8f, view.getCameraSensitivity(), 0.0001f);

        ControlsProfile gpProfile = new ControlsProfile(context, 903);
        gpProfile.setName("CameraSensGamepadTest");
        gpProfile.setLayoutVersion(ControlsProfile.LAYOUT_VERSION_V2);
        ControlElement gpTrackpad = new ControlElement(view);
        gpTrackpad.setType(ControlElement.Type.TRACKPAD);
        gpTrackpad.setWidthRatio(0.50f);
        gpTrackpad.setHeightRatio(1.0f);
        gpTrackpad.setInvisibleZone(true);
        gpTrackpad.setNormalizedPosition(0.75f, 0.50f);
        gpTrackpad.applyNormalizedPosition(gpProfile);
        gpProfile.addElement(gpTrackpad);
        view.setProfile(gpProfile);

        // Per-game sensitivity override must survive refreshPrismPreferences() and setProfile()
        view.setCameraSensitivity(0.6f);
        view.refreshPrismPreferences();
        assertEquals("refreshPrismPreferences must not clobber per-game cameraSensitivity",
                0.6f, view.getCameraSensitivity(), 0.0001f);
        view.setProfile(gpProfile);
        assertEquals("setProfile must not clobber per-game cameraSensitivity",
                0.6f, view.getCameraSensitivity(), 0.0001f);
        PrismControlsConfig.setCameraSensitivity(prefs, PrismControlsConfig.CAMERA_SENSITIVITY_DEFAULT);

        view.setCameraSensitivity(0.4f);
        assertEquals(0.4f, view.getCameraSensitivity(), 0.0001f);
        MotionEvent d1 = MotionEvent.obtain(10, 10, MotionEvent.ACTION_DOWN, 1600f, 540f, 0);
        MotionEvent m1 = MotionEvent.obtain(10, 26, MotionEvent.ACTION_MOVE, 1608f, 540f, 0);
        MotionEvent u1 = MotionEvent.obtain(10, 40, MotionEvent.ACTION_UP, 1608f, 540f, 0);
        view.onTouchEvent(d1);
        view.onTouchEvent(m1);
        float lowRx = gpProfile.getGamepadState().thumbRX;
        view.onTouchEvent(u1);
        d1.recycle();
        m1.recycle();
        u1.recycle();

        view.setCameraSensitivity(2.2f);
        assertEquals(2.2f, view.getCameraSensitivity(), 0.0001f);
        MotionEvent d2 = MotionEvent.obtain(60, 60, MotionEvent.ACTION_DOWN, 1600f, 540f, 0);
        MotionEvent m2 = MotionEvent.obtain(60, 76, MotionEvent.ACTION_MOVE, 1608f, 540f, 0);
        MotionEvent u2 = MotionEvent.obtain(60, 90, MotionEvent.ACTION_UP, 1608f, 540f, 0);
        view.onTouchEvent(d2);
        view.onTouchEvent(m2);
        float highRx = gpProfile.getGamepadState().thumbRX;
        view.onTouchEvent(u2);
        d2.recycle();
        m2.recycle();
        u2.recycle();

        assertTrue("Higher cameraSensitivity must increase gamepad right-stick swipe output (" + lowRx + " -> " + highRx + ")",
                highRx > lowRx + 0.05f);

        // 2. Mouse-move TRACKPAD scaling (real onTouchEvent -> ControlElement -> dispatchTrackpadMouseDelta)
        final int[] lastDx = {0};
        InputControlsView mouseView = new InputControlsView(context) {
            @Override
            public void dispatchTrackpadMouseDelta(int dx, int dy) {
                lastDx[0] += dx;
            }
        };
        mouseView.layout(0, 0, 2400, 1080);

        ControlsProfile mouseProfile = new ControlsProfile(context, 904);
        mouseProfile.setName("CameraSensMouseTest");
        mouseProfile.setLayoutVersion(ControlsProfile.LAYOUT_VERSION_V2);
        ControlElement mouseTrackpad = new ControlElement(mouseView);
        mouseTrackpad.setType(ControlElement.Type.TRACKPAD);
        mouseTrackpad.setWidthRatio(0.50f);
        mouseTrackpad.setHeightRatio(1.0f);
        mouseTrackpad.setInvisibleZone(true);
        mouseTrackpad.setBindingAt(0, Binding.MOUSE_MOVE_UP);
        mouseTrackpad.setBindingAt(1, Binding.MOUSE_MOVE_RIGHT);
        mouseTrackpad.setBindingAt(2, Binding.MOUSE_MOVE_DOWN);
        mouseTrackpad.setBindingAt(3, Binding.MOUSE_MOVE_LEFT);
        mouseTrackpad.setNormalizedPosition(0.75f, 0.50f);
        mouseTrackpad.applyNormalizedPosition(mouseProfile);
        mouseProfile.addElement(mouseTrackpad);
        mouseView.setProfile(mouseProfile);

        lastDx[0] = 0;
        mouseView.setCameraSensitivity(0.5f);
        MotionEvent md1 = MotionEvent.obtain(110, 110, MotionEvent.ACTION_DOWN, 1600f, 540f, 0);
        MotionEvent mm1 = MotionEvent.obtain(110, 126, MotionEvent.ACTION_MOVE, 1620f, 540f, 0);
        MotionEvent mu1 = MotionEvent.obtain(110, 140, MotionEvent.ACTION_UP, 1620f, 540f, 0);
        mouseView.onTouchEvent(md1);
        mouseView.onTouchEvent(mm1);
        mouseView.onTouchEvent(mu1);
        int lowMouseDx = lastDx[0];
        md1.recycle();
        mm1.recycle();
        mu1.recycle();

        lastDx[0] = 0;
        mouseView.setCameraSensitivity(2.0f);
        MotionEvent md2 = MotionEvent.obtain(160, 160, MotionEvent.ACTION_DOWN, 1600f, 540f, 0);
        MotionEvent mm2 = MotionEvent.obtain(160, 176, MotionEvent.ACTION_MOVE, 1620f, 540f, 0);
        MotionEvent mu2 = MotionEvent.obtain(160, 190, MotionEvent.ACTION_UP, 1620f, 540f, 0);
        mouseView.onTouchEvent(md2);
        mouseView.onTouchEvent(mm2);
        mouseView.onTouchEvent(mu2);
        int highMouseDx = lastDx[0];
        md2.recycle();
        mm2.recycle();
        mu2.recycle();

        assertTrue("Higher cameraSensitivity must scale mouse swipe aim (" + lowMouseDx + " -> " + highMouseDx + ")",
                lowMouseDx > 0 && highMouseDx >= lowMouseDx * 3);
    }

    @Test
    public void v2ToV3UpgradeUpgradesUnmodifiedBuiltInsInPlaceAndPreservesUserModified() throws Exception {
        File dir = InputControlsManager.getProfilesDir(context);
        dir.mkdirs();

        // Seed unmodified v2 built-in at id 101 (old key parry_2d_nine_sols, builtinVersion absent -> 0)
        JSONObject v2Unmodified = new JSONObject();
        v2Unmodified.put("id", 101);
        v2Unmodified.put("name", "2D \u5f39\u53cd\u52a8\u4f5c\uff08\u4e5d\u65e5\uff09");
        v2Unmodified.put("profileKey", InputControlsManager.KEY_PARRY_2D_NINE_SOLS);
        v2Unmodified.put("layoutVersion", 2);
        v2Unmodified.put("userModified", false);
        v2Unmodified.put("cursorSpeed", 1);
        v2Unmodified.put("elements", new JSONArray());
        FileUtils.writeString(ControlsProfile.getProfileFile(context, 101), v2Unmodified.toString());

        // Seed user-modified v2 profile at id 105 -> must NEVER be overwritten!
        JSONObject v2UserModified = new JSONObject();
        v2UserModified.put("id", 105);
        v2UserModified.put("name", "My Custom HK");
        v2UserModified.put("profileKey", InputControlsManager.KEY_METROIDVANIA_2D);
        v2UserModified.put("layoutVersion", 2);
        v2UserModified.put("userModified", true);
        v2UserModified.put("cursorSpeed", 1);
        v2UserModified.put("elements", new JSONArray());
        FileUtils.writeString(ControlsProfile.getProfileFile(context, 105), v2UserModified.toString());

        SharedPreferences sp = PreferenceManager.getDefaultSharedPreferences(context);
        sp.edit().putInt("inputcontrols_app_version", 1).putInt("prism_presets_version", 2).apply();

        InputControlsManager manager = new InputControlsManager(context);
        manager.getProfiles();

        // 1. Unmodified v2 id=101 cleanly upgraded in-place to v3 sekiro_parry_3d
        ControlsProfile upgraded101 = manager.getProfile(101);
        assertNotNull(upgraded101);
        assertEquals(InputControlsManager.KEY_SEKIRO_PARRY_3D, upgraded101.getProfileKey());
        assertEquals(InputControlsManager.PRISM_PRESETS_VERSION, upgraded101.getBuiltinVersion());
        assertFalse(upgraded101.isUserModified());

        // 2. User-modified id=105 preserved untouched, while v3 nine_sols_parry_2d installed at a free ID (> 111)
        ControlsProfile preserved105 = manager.getProfile(105);
        assertNotNull(preserved105);
        assertEquals("My Custom HK", preserved105.getName());
        assertTrue(preserved105.isUserModified());
        ControlsProfile nineSolsV3 = manager.getProfileByKey(InputControlsManager.KEY_NINE_SOLS_PARRY_2D);
        assertNotNull(nineSolsV3);
        assertTrue("New nine_sols_parry_2d must allocate free ID > 111 when 105 is user-modified", nineSolsV3.id > 111);

        // 3. New bundled profiles 109, 110, 111 and action_roguelike_gamepad installed with current builtinVersion
        ControlsProfile elden = manager.getProfileByKey(InputControlsManager.KEY_ELDEN_SOULS_3D);
        assertNotNull(elden);
        assertEquals(InputControlsManager.PRISM_PRESETS_VERSION, elden.getBuiltinVersion());
        assertNotNull(manager.getProfileByKey(InputControlsManager.KEY_BLACK_MYTH_WUKONG_3D));
        assertNotNull(manager.getProfileByKey(InputControlsManager.KEY_PLATFORM_2D_MINIMAL));
        ControlsProfile roguelike = manager.getProfileByKey(InputControlsManager.KEY_ACTION_ROGUELIKE_GAMEPAD);
        assertNotNull(roguelike);
        assertEquals(InputControlsManager.PRISM_PRESETS_VERSION, roguelike.getBuiltinVersion());

        // 4. Legacy v3 upgrade: unmodified v3 upgrades to current version while userModified v3 stays untouched
        clearProfilesDirAndPrefs();
        dir.mkdirs();
        JSONObject v3Unmodified = new JSONObject();
        v3Unmodified.put("id", 105);
        v3Unmodified.put("name", "\u4e5d\u65e5");
        v3Unmodified.put("profileKey", InputControlsManager.KEY_NINE_SOLS_PARRY_2D);
        v3Unmodified.put("layoutVersion", 2);
        v3Unmodified.put("builtinVersion", 3);
        v3Unmodified.put("userModified", false);
        v3Unmodified.put("cursorSpeed", 1);
        v3Unmodified.put("elements", new JSONArray());
        FileUtils.writeString(ControlsProfile.getProfileFile(context, 105), v3Unmodified.toString());

        JSONObject v3UserModified = new JSONObject();
        v3UserModified.put("id", 101);
        v3UserModified.put("name", "My Custom Sekiro v3");
        v3UserModified.put("profileKey", InputControlsManager.KEY_SEKIRO_PARRY_3D);
        v3UserModified.put("layoutVersion", 2);
        v3UserModified.put("builtinVersion", 3);
        v3UserModified.put("userModified", true);
        v3UserModified.put("cursorSpeed", 1);
        v3UserModified.put("elements", new JSONArray());
        FileUtils.writeString(ControlsProfile.getProfileFile(context, 101), v3UserModified.toString());

        sp.edit().putInt("inputcontrols_app_version", 1).putInt("prism_presets_version", 3).apply();
        InputControlsManager v4Manager = new InputControlsManager(context);
        v4Manager.getProfiles();

        ControlsProfile upgradedNineSols = v4Manager.getProfile(105);
        assertNotNull(upgradedNineSols);
        assertEquals(InputControlsManager.PRISM_PRESETS_VERSION, upgradedNineSols.getBuiltinVersion());
        assertFalse(upgradedNineSols.isUserModified());

        ControlsProfile untouchedSekiro = v4Manager.getProfile(101);
        assertNotNull(untouchedSekiro);
        assertEquals("My Custom Sekiro v3", untouchedSekiro.getName());
        assertTrue(untouchedSekiro.isUserModified());
    }

    @Test
    public void v4ToV5UpgradeRefreshesUnmodifiedBuiltinsInstallsNewRoguelikeAndPreservesUserModified() throws Exception {
        File dir = InputControlsManager.getProfilesDir(context);
        dir.mkdirs();

        JSONObject v4Action3d = new JSONObject();
        v4Action3d.put("id", 102);
        v4Action3d.put("name", "\u901a\u7528 3D \u52a8\u4f5c");
        v4Action3d.put("profileKey", InputControlsManager.KEY_ACTION_3D_MINIMAL);
        v4Action3d.put("layoutVersion", 2);
        v4Action3d.put("builtinVersion", 4);
        v4Action3d.put("userModified", false);
        v4Action3d.put("cursorSpeed", 1);
        v4Action3d.put("elements", new JSONArray());
        FileUtils.writeString(ControlsProfile.getProfileFile(context, 102), v4Action3d.toString());

        JSONObject v4TwinStick = new JSONObject();
        v4TwinStick.put("id", 108);
        v4TwinStick.put("name", "My Custom Twin Stick");
        v4TwinStick.put("profileKey", InputControlsManager.KEY_TWINSTICK_SHOOTER);
        v4TwinStick.put("layoutVersion", 2);
        v4TwinStick.put("builtinVersion", 4);
        v4TwinStick.put("userModified", true);
        v4TwinStick.put("cursorSpeed", 1);
        v4TwinStick.put("elements", new JSONArray());
        FileUtils.writeString(ControlsProfile.getProfileFile(context, 108), v4TwinStick.toString());

        SharedPreferences sp = PreferenceManager.getDefaultSharedPreferences(context);
        sp.edit().putInt("inputcontrols_app_version", 1).putInt("prism_presets_version", 4).apply();
        InputControlsManager manager = new InputControlsManager(context);
        manager.getProfiles();

        ControlsProfile refreshed = manager.getProfile(102);
        assertNotNull(refreshed);
        assertEquals(InputControlsManager.PRISM_PRESETS_VERSION, refreshed.getBuiltinVersion());
        assertFalse(refreshed.isUserModified());
        assertTrue("Unmodified v4 action_3d_minimal should receive the v5 layout",
                refreshed.getElementCount() > 0);

        ControlsProfile preserved = manager.getProfile(108);
        assertNotNull(preserved);
        assertEquals("My Custom Twin Stick", preserved.getName());
        assertTrue(preserved.isUserModified());

        ControlsProfile roguelike = manager.getProfileByKey(InputControlsManager.KEY_ACTION_ROGUELIKE_GAMEPAD);
        assertNotNull("New action_roguelike_gamepad must install on v4 -> v5 upgrade", roguelike);
        assertEquals(InputControlsManager.PRISM_PRESETS_VERSION, roguelike.getBuiltinVersion());
        assertFalse(roguelike.isUserModified());
        assertEquals(112, roguelike.id);
    }

    @Test
    public void bundledProfilesExposeRequiredBindingsHoldSemanticsAndNoVisibleDuplicates() {
        InputControlsManager manager = new InputControlsManager(context);
        InputControlsView view = new InputControlsView(context);
        view.layout(0, 0, 2400, 1080);

        Binding[] standardGamepad = {
                Binding.GAMEPAD_BUTTON_A, Binding.GAMEPAD_BUTTON_B, Binding.GAMEPAD_BUTTON_X, Binding.GAMEPAD_BUTTON_Y,
                Binding.GAMEPAD_BUTTON_L1, Binding.GAMEPAD_BUTTON_R1, Binding.GAMEPAD_BUTTON_L2, Binding.GAMEPAD_BUTTON_R2,
                Binding.GAMEPAD_DPAD_UP, Binding.GAMEPAD_DPAD_RIGHT, Binding.GAMEPAD_DPAD_DOWN, Binding.GAMEPAD_DPAD_LEFT,
                Binding.GAMEPAD_BUTTON_L3, Binding.GAMEPAD_BUTTON_R3,
                Binding.GAMEPAD_BUTTON_SELECT, Binding.GAMEPAD_BUTTON_START,
                Binding.GAMEPAD_LEFT_THUMB_UP, Binding.GAMEPAD_LEFT_THUMB_RIGHT,
                Binding.GAMEPAD_LEFT_THUMB_DOWN, Binding.GAMEPAD_LEFT_THUMB_LEFT
        };
        Binding[] rightStick = {
                Binding.GAMEPAD_RIGHT_THUMB_UP, Binding.GAMEPAD_RIGHT_THUMB_RIGHT,
                Binding.GAMEPAD_RIGHT_THUMB_DOWN, Binding.GAMEPAD_RIGHT_THUMB_LEFT
        };

        for (String key : new String[]{
                InputControlsManager.KEY_ACTION_3D_MINIMAL,
                InputControlsManager.KEY_ACTION_ROGUELIKE_GAMEPAD,
                InputControlsManager.KEY_TWINSTICK_SHOOTER
        }) {
            ControlsProfile profile = manager.getProfileByKey(key);
            assertNotNull("Missing bundled profile " + key, profile);
            view.setProfile(profile);
            profile.loadElements(view);
            java.util.Set<Binding> bindings = collectBindings(profile, true);
            for (Binding required : standardGamepad) {
                assertTrue(key + " must expose " + required, bindings.contains(required));
            }
            if (!InputControlsManager.KEY_ACTION_ROGUELIKE_GAMEPAD.equals(key)) {
                for (Binding required : rightStick) {
                    assertTrue(key + " must expose right-stick binding " + required, bindings.contains(required));
                }
            }
            assertNoVisibleDuplicateBindings(profile, key);
        }

        ControlsProfile fps = manager.getProfileByKey(InputControlsManager.KEY_FPS_TPS_TOUCH);
        assertNotNull(fps);
        view.setProfile(fps);
        fps.loadElements(view);
        java.util.Set<Binding> fpsBindings = collectBindings(fps, true);
        Binding[] requiredFps = {
                Binding.KEY_W, Binding.KEY_A, Binding.KEY_S, Binding.KEY_D,
                Binding.MOUSE_MOVE_UP, Binding.MOUSE_MOVE_RIGHT, Binding.MOUSE_MOVE_DOWN, Binding.MOUSE_MOVE_LEFT,
                Binding.MOUSE_LEFT_BUTTON, Binding.MOUSE_RIGHT_BUTTON, Binding.KEY_SPACE,
                Binding.KEY_R, Binding.KEY_E, Binding.KEY_CTRL_L, Binding.KEY_SHIFT_L,
                Binding.KEY_Q, Binding.KEY_G, Binding.KEY_TAB, Binding.KEY_ESC
        };
        for (Binding required : requiredFps) {
            assertTrue("fps_tps_touch must expose " + required, fpsBindings.contains(required));
        }
        ControlElement aim = findElementByBinding(fps, Binding.MOUSE_RIGHT_BUTTON);
        assertNotNull(aim);
        assertFalse("Aim must stay held (no sticky toggle) on fps_tps_touch", aim.isToggleSwitch());
        ControlElement crouch = findElementByBinding(fps, Binding.KEY_CTRL_L);
        assertNotNull(crouch);
        assertFalse("Crouch must stay held (no sticky toggle) on fps_tps_touch", crouch.isToggleSwitch());
        assertNoVisibleDuplicateBindings(fps, InputControlsManager.KEY_FPS_TPS_TOUCH);
    }

    private static java.util.Set<Binding> collectBindings(ControlsProfile profile, boolean includeDrawer) {
        java.util.HashSet<Binding> result = new java.util.HashSet<>();
        for (ControlElement el : profile.getElements()) {
            if (!includeDrawer && el.isInDrawer()) continue;
            for (int i = 0; i < 4; i++) {
                Binding binding = el.getBindingAt(i);
                if (binding != null && binding != Binding.NONE) result.add(binding);
            }
        }
        return result;
    }

    private static void assertNoVisibleDuplicateBindings(ControlsProfile profile, String key) {
        java.util.HashMap<Binding, String> owners = new java.util.HashMap<>();
        for (ControlElement el : profile.getElements()) {
            if (el.isInDrawer() || el.isBackgroundZone()) continue;
            for (int i = 0; i < 4; i++) {
                Binding binding = el.getBindingAt(i);
                if (binding == null || binding == Binding.NONE) continue;
                String owner = el.getText() + "/" + el.getBindingAt(0);
                String previous = owners.put(binding, owner);
                assertNull(key + " has duplicate visible binding " + binding + ": " + previous + " vs " + owner, previous);
            }
        }
    }

    @Test
    public void independentUtilityAutoFadeFadesDuringCombatAndWakesOnUtilityOrToggle() {
        InputControlsView view = new InputControlsView(context);
        view.layout(0, 0, 2400, 1080);

        ControlsProfile profile = new ControlsProfile(context, 905);
        profile.setName("UtilityFadeTest");
        profile.setLayoutVersion(ControlsProfile.LAYOUT_VERSION_V2);

        ControlElement primaryBtn = new ControlElement(view);
        primaryBtn.setType(ControlElement.Type.BUTTON);
        primaryBtn.setShape(ControlElement.Shape.CIRCLE);
        primaryBtn.setScale(1.18f);
        primaryBtn.setText("\u653b");
        primaryBtn.setTier(ControlElement.TIER_PRIMARY);
        primaryBtn.setBindingAt(0, Binding.GAMEPAD_BUTTON_R1);
        primaryBtn.setNormalizedPosition(0.88f, 0.72f);
        primaryBtn.applyNormalizedPosition(profile);
        profile.addElement(primaryBtn);

        ControlElement secondaryBtn = new ControlElement(view);
        secondaryBtn.setType(ControlElement.Type.BUTTON);
        secondaryBtn.setShape(ControlElement.Shape.CIRCLE);
        secondaryBtn.setScale(0.95f);
        secondaryBtn.setText("\u8df3");
        secondaryBtn.setTier(ControlElement.TIER_SECONDARY);
        secondaryBtn.setBindingAt(0, Binding.GAMEPAD_BUTTON_A);
        secondaryBtn.setNormalizedPosition(0.76f, 0.76f);
        secondaryBtn.applyNormalizedPosition(profile);
        profile.addElement(secondaryBtn);

        ControlElement utilityBtn = new ControlElement(view);
        utilityBtn.setType(ControlElement.Type.BUTTON);
        utilityBtn.setShape(ControlElement.Shape.CIRCLE);
        utilityBtn.setScale(0.75f);
        utilityBtn.setText("\u836f");
        utilityBtn.setTier(ControlElement.TIER_UTILITY);
        utilityBtn.setBindingAt(0, Binding.GAMEPAD_DPAD_UP);
        utilityBtn.setNormalizedPosition(0.54f, 0.84f);
        utilityBtn.applyNormalizedPosition(profile);
        profile.addElement(utilityBtn);

        ControlElement utilityToggle = new ControlElement(view);
        utilityToggle.setType(ControlElement.Type.BUTTON);
        utilityToggle.setShape(ControlElement.Shape.CIRCLE);
        utilityToggle.setScale(0.75f);
        utilityToggle.setText("\u8e72");
        utilityToggle.setTier(ControlElement.TIER_UTILITY);
        utilityToggle.setToggleSwitch(true);
        utilityToggle.setBindingAt(0, Binding.GAMEPAD_BUTTON_L3);
        utilityToggle.setNormalizedPosition(0.44f, 0.84f);
        utilityToggle.applyNormalizedPosition(profile);
        profile.addElement(utilityToggle);

        ControlElement drawerBtn = new ControlElement(view);
        drawerBtn.setType(ControlElement.Type.BUTTON);
        drawerBtn.setShape(ControlElement.Shape.ROUND_RECT);
        drawerBtn.setText("\u83dc");
        drawerBtn.setInDrawer(true);
        drawerBtn.setTier(ControlElement.TIER_UTILITY);
        drawerBtn.setBindingAt(0, Binding.GAMEPAD_BUTTON_START);
        drawerBtn.setNormalizedPosition(0.32f, 0.14f);
        drawerBtn.applyNormalizedPosition(profile);
        profile.addElement(drawerBtn);

        view.setProfile(profile);
        view.setVisibility(android.view.View.VISIBLE);
        assertEquals(1.0f, view.getIdleFadeMultiplier(), 0.001f);
        assertEquals(1.0f, view.getUtilityFadeMultiplier(), 0.001f);

        // 1. After idle delay + animation settle, utility fades down to 0.20f
        ShadowLooper.idleMainLooper(20, TimeUnit.SECONDS);
        assertEquals(PrismControlsConfig.UTILITY_IDLE_FADE_MIN_MULTIPLIER,
                view.getUtilityFadeMultiplier(), 0.015f);
        assertEquals(PrismControlsConfig.IDLE_FADE_MIN_MULTIPLIER,
                view.getIdleFadeMultiplier(), 0.015f);

        // 2. Touching primary combat button wakes global idle fade to 1.0f WITHOUT waking utility row!
        MotionEvent pDown = MotionEvent.obtain(10, 10, MotionEvent.ACTION_DOWN, primaryBtn.getX(), primaryBtn.getY(), 0);
        view.onTouchEvent(pDown);
        ShadowLooper.idleMainLooper(5, TimeUnit.SECONDS);
        assertEquals("Primary touch must wake idleFadeMultiplier", 1.0f, view.getIdleFadeMultiplier(), 0.01f);
        assertEquals(1.0f, view.getFadeMultiplierForElement(primaryBtn), 0.01f);
        assertEquals(1.0f, view.getFadeMultiplierForElement(secondaryBtn), 0.01f);
        assertEquals("Primary touch must NOT wake utilityFadeMultiplier",
                PrismControlsConfig.UTILITY_IDLE_FADE_MIN_MULTIPLIER,
                view.getUtilityFadeMultiplier(), 0.015f);
        assertEquals(PrismControlsConfig.UTILITY_IDLE_FADE_MIN_MULTIPLIER,
                view.getFadeMultiplierForElement(utilityBtn), 0.015f);

        // 3. Actively toggled utility button stays 1.0f even while utility row is faded
        utilityToggle.setSelected(true);
        assertEquals("Active toggled utility button must never fade",
                1.0f, view.getFadeMultiplierForElement(utilityToggle), 0.001f);
        utilityToggle.setSelected(false);

        MotionEvent pUp = MotionEvent.obtain(10, 60, MotionEvent.ACTION_UP, primaryBtn.getX(), primaryBtn.getY(), 0);
        view.onTouchEvent(pUp);
        pDown.recycle();
        pUp.recycle();

        // 4. Touching utility button wakes utilityFadeMultiplier to 1.0f, and releasing fades it back after delay
        MotionEvent uDown = MotionEvent.obtain(100, 100, MotionEvent.ACTION_DOWN, utilityBtn.getX(), utilityBtn.getY(), 0);
        view.onTouchEvent(uDown);
        ShadowLooper.idleMainLooper(5, TimeUnit.SECONDS);
        assertEquals("Utility touch must wake utilityFadeMultiplier to 1.0f",
                1.0f, view.getUtilityFadeMultiplier(), 0.01f);
        assertEquals(1.0f, view.getFadeMultiplierForElement(utilityBtn), 0.01f);

        MotionEvent uUp = MotionEvent.obtain(100, 140, MotionEvent.ACTION_UP, utilityBtn.getX(), utilityBtn.getY(), 0);
        view.onTouchEvent(uUp);
        uDown.recycle();
        uUp.recycle();

        ShadowLooper.idleMainLooper(20, TimeUnit.SECONDS);
        assertEquals(PrismControlsConfig.UTILITY_IDLE_FADE_MIN_MULTIPLIER,
                view.getUtilityFadeMultiplier(), 0.015f);

        // 5. Expanding drawer keeps utility awake; collapsing resumes auto-fade
        view.setDrawerExpanded(true);
        ShadowLooper.idleMainLooper(10, TimeUnit.SECONDS);
        assertEquals("Expanded drawer must keep utilityFadeMultiplier at 1.0f",
                1.0f, view.getUtilityFadeMultiplier(), 0.01f);
        view.setDrawerExpanded(false);
        ShadowLooper.idleMainLooper(20, TimeUnit.SECONDS);
        assertEquals(PrismControlsConfig.UTILITY_IDLE_FADE_MIN_MULTIPLIER,
                view.getUtilityFadeMultiplier(), 0.015f);

        // 6. Edit mode forces 1.0f for all elements
        view.setEditMode(true);
        assertEquals(1.0f, view.getFadeMultiplierForElement(utilityBtn), 0.001f);
    }

    @Test
    public void v4FlagshipOfficialDefaultBindingsMatchVerifiedControls() {
        InputControlsManager manager = new InputControlsManager(context);
        InputControlsView view = new InputControlsView(context);
        view.layout(0, 0, 2400, 1080);

        // 1. Nine Sols (controls-105): 药=DPAD_UP, 弓=Y, 互=B, 蝶=LT, 弹=LB(primary), 斩=X(primary)
        ControlsProfile nineSols = manager.getProfileByKey(InputControlsManager.KEY_NINE_SOLS_PARRY_2D);
        assertNotNull(nineSols);
        view.setProfile(nineSols);
        nineSols.loadElements(view);
        assertElementBindingAndTier(nineSols, "\u5f39", Binding.GAMEPAD_BUTTON_L1, ControlElement.TIER_PRIMARY, false);
        assertElementBindingAndTier(nineSols, "\u65a9", Binding.GAMEPAD_BUTTON_X, ControlElement.TIER_PRIMARY, false);
        assertElementBindingAndTier(nineSols, "\u836f", Binding.GAMEPAD_DPAD_UP, ControlElement.TIER_UTILITY, false);
        assertElementBindingAndTier(nineSols, "\u5f13", Binding.GAMEPAD_BUTTON_Y, ControlElement.TIER_UTILITY, false);
        assertElementBindingAndTier(nineSols, "\u4e92", Binding.GAMEPAD_BUTTON_B, ControlElement.TIER_UTILITY, false);
        assertElementBindingAndTier(nineSols, "\u8776", Binding.GAMEPAD_BUTTON_L2, ControlElement.TIER_UTILITY, false);

        // 2. Sekiro (controls-101): 互=X, 换=Y, 药=DPAD_UP, 攻=RB(primary), 弹=LB(primary)
        ControlsProfile sekiro = manager.getProfileByKey(InputControlsManager.KEY_SEKIRO_PARRY_3D);
        assertNotNull(sekiro);
        view.setProfile(sekiro);
        sekiro.loadElements(view);
        assertElementBindingAndTier(sekiro, "\u653b", Binding.GAMEPAD_BUTTON_R1, ControlElement.TIER_PRIMARY, false);
        assertElementBindingAndTier(sekiro, "\u5f39", Binding.GAMEPAD_BUTTON_L1, ControlElement.TIER_PRIMARY, false);
        assertElementBindingAndTier(sekiro, "\u4e92", Binding.GAMEPAD_BUTTON_X, ControlElement.TIER_UTILITY, false);
        assertElementBindingAndTier(sekiro, "\u6362", Binding.GAMEPAD_BUTTON_Y, ControlElement.TIER_UTILITY, false);
        assertElementBindingAndTier(sekiro, "\u836f", Binding.GAMEPAD_DPAD_UP, ControlElement.TIER_UTILITY, false);

        // 3. Elden Ring / Souls (controls-109): 互=Y promoted out of drawer into utility edge row
        ControlsProfile elden = manager.getProfileByKey(InputControlsManager.KEY_ELDEN_SOULS_3D);
        assertNotNull(elden);
        view.setProfile(elden);
        elden.loadElements(view);
        assertElementBindingAndTier(elden, "\u653b", Binding.GAMEPAD_BUTTON_R1, ControlElement.TIER_PRIMARY, false);
        assertElementBindingAndTier(elden, "\u6eda", Binding.GAMEPAD_BUTTON_B, ControlElement.TIER_PRIMARY, false);
        assertElementBindingAndTier(elden, "\u4e92", Binding.GAMEPAD_BUTTON_Y, ControlElement.TIER_UTILITY, false);

        // 4. Black Myth: Wukong (controls-110): 旋=LT, 酒=LB, 法=RT, 奔=RB (edge row)
        ControlsProfile wukong = manager.getProfileByKey(InputControlsManager.KEY_BLACK_MYTH_WUKONG_3D);
        assertNotNull(wukong);
        view.setProfile(wukong);
        wukong.loadElements(view);
        assertElementBindingAndTier(wukong, "\u8f7b", Binding.GAMEPAD_BUTTON_X, ControlElement.TIER_PRIMARY, false);
        assertElementBindingAndTier(wukong, "\u95ea", Binding.GAMEPAD_BUTTON_B, ControlElement.TIER_PRIMARY, false);
        assertElementBindingAndTier(wukong, "\u6cd5", Binding.GAMEPAD_BUTTON_R2, ControlElement.TIER_SECONDARY, false);
        assertElementBindingAndTier(wukong, "\u65cb", Binding.GAMEPAD_BUTTON_L2, ControlElement.TIER_UTILITY, false);
        assertElementBindingAndTier(wukong, "\u9152", Binding.GAMEPAD_BUTTON_L1, ControlElement.TIER_UTILITY, false);
        assertElementBindingAndTier(wukong, "\u5954", Binding.GAMEPAD_BUTTON_R1, ControlElement.TIER_UTILITY, false);

        // 5. DMC 5/4 (controls-107): 锁=RB(primary), 抓=RT(utility), 蓄=LT(utility)
        ControlsProfile dmc = manager.getProfileByKey(InputControlsManager.KEY_DMC_COMBO_3D);
        assertNotNull(dmc);
        view.setProfile(dmc);
        dmc.loadElements(view);
        assertElementBindingAndTier(dmc, "\u65a9", Binding.GAMEPAD_BUTTON_Y, ControlElement.TIER_PRIMARY, false);
        assertElementBindingAndTier(dmc, "\u9501", Binding.GAMEPAD_BUTTON_R1, ControlElement.TIER_PRIMARY, false);
        assertElementBindingAndTier(dmc, "\u6293", Binding.GAMEPAD_BUTTON_R2, ControlElement.TIER_UTILITY, false);
        assertElementBindingAndTier(dmc, "\u84c4", Binding.GAMEPAD_BUTTON_L2, ControlElement.TIER_UTILITY, false);
    }

    private static void assertElementBindingAndTier(
            ControlsProfile profile, String text, Binding expectedBinding, String expectedTier, boolean expectedInDrawer) {
        ControlElement found = null;
        for (ControlElement el : profile.getElements()) {
            if (text.equals(el.getText())) {
                found = el;
                break;
            }
        }
        assertNotNull("Missing element '" + text + "' in " + profile.getName(), found);
        assertEquals("Wrong binding for '" + text + "' in " + profile.getName(), expectedBinding, found.getBindingAt(0));
        assertEquals("Wrong tier for '" + text + "' in " + profile.getName(), expectedTier, found.getTier());
        assertEquals("Wrong inDrawer for '" + text + "' in " + profile.getName(), expectedInDrawer, found.isInDrawer());
    }

    private static float[] findOpenPointInZone(ControlsProfile profile, InputControlsView view, ControlElement zone) {
        Rect zb = zone.getBoundingBox();
        Rect pill = view.hasDrawerElements() ? view.getDrawerToggleBounds() : null;
        for (int py = zb.top + 40; py <= zb.bottom - 40; py += 40) {
            for (int px = zb.left + 40; px <= zb.right - 40; px += 40) {
                if (pill != null && pill.contains(px, py)) continue;
                boolean blocked = false;
                for (ControlElement el : profile.getElements()) {
                    if (el.isBackgroundZone()) continue;
                    if (el.containsPoint(px, py)) {
                        blocked = true;
                        break;
                    }
                }
                if (!blocked) return new float[]{px, py};
            }
        }
        return null;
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
