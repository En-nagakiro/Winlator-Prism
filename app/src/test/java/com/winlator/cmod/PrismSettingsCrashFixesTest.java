package com.winlator.cmod;

import android.content.Context;
import android.content.Intent;

import com.winlator.cmod.core.FileUtils;
import com.winlator.cmod.inputcontrols.Binding;
import com.winlator.cmod.inputcontrols.ControlElement;
import com.winlator.cmod.inputcontrols.ControlsProfile;
import com.winlator.cmod.inputcontrols.ExternalController;
import com.winlator.cmod.inputcontrols.InputControlsManager;
import com.winlator.cmod.widget.InputControlsView;

import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class PrismSettingsCrashFixesTest {

    @Test
    public void bindingFromStringHandlesNullUnknownAndAliases() {
        assertEquals(Binding.NONE, Binding.fromString(null));
        assertEquals(Binding.NONE, Binding.fromString(""));
        assertEquals(Binding.NONE, Binding.fromString("NOT_A_BINDING"));
        assertEquals(Binding.KEY_CTRL_L, Binding.fromString("KEY_CTRL"));
        assertEquals(Binding.KEY_SHIFT_L, Binding.fromString("KEY_SHIFT"));
        assertEquals(Binding.KEY_ALT_L, Binding.fromString("KEY_ALT"));
        assertEquals(Binding.KEY_INSERT, Binding.fromString("KEY_INSERT"));
        assertEquals(Binding.KEY_A, Binding.fromString("KEY_A"));
    }

    @Test
    public void loadProfileReturnsNullForMalformedNumericFields() throws Exception {
        Context context = RuntimeEnvironment.getApplication();
        byte[] badId = "{\"id\":\"not-a-number\",\"name\":\"bad\"}".getBytes(StandardCharsets.UTF_8);
        assertNull(InputControlsManager.loadProfile(context, new ByteArrayInputStream(badId)));
        byte[] badSpeed = "{\"id\":123,\"name\":\"bad\",\"cursorSpeed\":\"oops\"}"
                .getBytes(StandardCharsets.UTF_8);
        assertNull(InputControlsManager.loadProfile(context, new ByteArrayInputStream(badSpeed)));

        File badFile = new File(context.getCacheDir(), "bad-profile-91321.icp");
        FileUtils.writeString(badFile, new String(badId, StandardCharsets.UTF_8));
        try {
            assertNull(InputControlsManager.loadProfile(context, badFile));
        } finally {
            badFile.delete();
        }
    }

    @Test
    public void loadControllersAndElementsSkipMalformedEntries() throws Exception {
        Context context = RuntimeEnvironment.getApplication();
        int profileId = 91322;
        File profileFile = ControlsProfile.getProfileFile(context, profileId);
        if (profileFile.exists()) profileFile.delete();
        try {
            JSONObject root = new JSONObject();
            root.put("id", profileId);
            root.put("name", "Malformed Profile");
            JSONObject controller = new JSONObject();
            controller.put("id", "controller-id");
            controller.put("name", "Controller");
            JSONObject badBinding = new JSONObject();
            badBinding.put("keyCode", 96);
            badBinding.put("binding", "NOT_A_BINDING");
            JSONObject goodBinding = new JSONObject();
            goodBinding.put("keyCode", 97);
            goodBinding.put("binding", "KEY_A");
            controller.put("controllerBindings", new org.json.JSONArray().put(badBinding).put(goodBinding));
            root.put("controllers", new org.json.JSONArray().put(controller));

            JSONObject badType = new JSONObject()
                    .put("type", "NOT_A_TYPE")
                    .put("shape", "CIRCLE")
                    .put("x", 0.1)
                    .put("y", 0.1)
                    .put("scale", 1.0)
                    .put("bindings", new org.json.JSONArray().put("KEY_A"));
            JSONObject badRange = new JSONObject()
                    .put("type", "BUTTON")
                    .put("shape", "CIRCLE")
                    .put("x", 0.2)
                    .put("y", 0.2)
                    .put("scale", 1.0)
                    .put("range", "NOT_A_RANGE")
                    .put("bindings", new org.json.JSONArray().put("KEY_A"));
            JSONObject valid = new JSONObject()
                    .put("type", "BUTTON")
                    .put("shape", "CIRCLE")
                    .put("x", 0.3)
                    .put("y", 0.3)
                    .put("scale", 1.0)
                    .put("bindings", new org.json.JSONArray().put("KEY_A").put("NOT_A_BINDING"));
            root.put("elements", new org.json.JSONArray().put(badType).put(badRange).put(valid));
            FileUtils.writeString(profileFile, root.toString());

            ControlsProfile profile = InputControlsManager.loadProfile(context, profileFile);
            assertNotNull(profile);
            ArrayList<ExternalController> controllers = profile.loadControllers();
            assertEquals(1, controllers.size());
            assertEquals(2, controllers.get(0).getControllerBindingCount());
            assertEquals(Binding.NONE,
                    controllers.get(0).getControllerBinding(96).getBinding());
            assertEquals(Binding.KEY_A,
                    controllers.get(0).getControllerBinding(97).getBinding());

            InputControlsView view = new InputControlsView(context);
            view.layout(0, 0, 2400, 1080);
            profile.loadElements(view);
            assertTrue("Unknown enum entries must be skipped while valid elements load",
                    profile.getElements().size() == 1);
            ControlElement element = profile.getElements().get(0);
            assertEquals(ControlElement.Type.BUTTON, element.getType());
            assertEquals(Binding.KEY_A, element.getBindingAt(0));
            assertEquals(Binding.NONE, element.getBindingAt(1));
        } finally {
            if (profileFile.exists()) profileFile.delete();
        }
    }

    @Test
    public void addControllerRejectsNullAndSaveSkipsNullController() throws Exception {
        Context context = RuntimeEnvironment.getApplication();
        int profileId = 91323;
        File profileFile = ControlsProfile.getProfileFile(context, profileId);
        if (profileFile.exists()) profileFile.delete();
        try {
            ControlsProfile profile = new ControlsProfile(context, profileId);
            profile.setName("Null Safe");
            assertNull(profile.addController(null));
            ArrayList<ExternalController> controllers =
                    ReflectionHelpers.getField(profile, "controllers");
            controllers.add(null);
            profile.save();
            assertTrue(profileFile.isFile());
            String saved = FileUtils.readString(profileFile);
            assertNotNull(saved);
            assertFalse(saved.contains("null"));
            assertEquals(0, profile.loadControllers().size());
        } finally {
            if (profileFile.exists()) profileFile.delete();
        }
    }

    @Test
    public void externalControllerBindingsActivityFinishesWhenProfileMissing() {
        Context context = RuntimeEnvironment.getApplication();
        int profileId = 91324;
        File profileFile = ControlsProfile.getProfileFile(context, profileId);
        if (profileFile.exists()) profileFile.delete();
        Intent intent = new Intent(context, ExternalControllerBindingsActivity.class)
                .putExtra("profile_id", profileId)
                .putExtra("controller_id", "missing-controller");
        ActivityController<ExternalControllerBindingsActivity> controller =
                Robolectric.buildActivity(ExternalControllerBindingsActivity.class, intent).create();
        try {
            assertTrue(controller.get().isFinishing());
        } finally {
            controller.destroy();
        }
    }

    @Test
    public void externalControllerBindingsActivityFinishesWhenControllerMissing() throws Exception {
        Context context = RuntimeEnvironment.getApplication();
        int profileId = 91325;
        File profileFile = ControlsProfile.getProfileFile(context, profileId);
        if (profileFile.exists()) profileFile.delete();
        try {
            JSONObject root = new JSONObject()
                    .put("id", profileId)
                    .put("name", "No Controller")
                    .put("elements", new org.json.JSONArray());
            FileUtils.writeString(profileFile, root.toString());
            Intent intent = new Intent(context, ExternalControllerBindingsActivity.class)
                    .putExtra("profile_id", profileId);
            ActivityController<ExternalControllerBindingsActivity> controller =
                    Robolectric.buildActivity(ExternalControllerBindingsActivity.class, intent).create();
            try {
                assertTrue(controller.get().isFinishing());
            } finally {
                controller.destroy();
            }
            assertFalse(ControlsProfile.getProfileFile(context, profileId).length() == 0);
            ControlsProfile reloaded = InputControlsManager.loadProfile(context, profileFile);
            assertNotNull(reloaded);
            assertTrue(reloaded.loadControllers().isEmpty());
        } finally {
            if (profileFile.exists()) profileFile.delete();
        }
    }
}
