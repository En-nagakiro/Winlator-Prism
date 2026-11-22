package com.winlator.cmod.inputcontrols;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.AssetManager;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Environment;
import android.util.JsonReader;

import androidx.preference.PreferenceManager;

import com.winlator.cmod.SettingsFragment;
import com.winlator.cmod.core.AppUtils;
import com.winlator.cmod.core.FileUtils;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;

public class InputControlsManager {
    private final Context context;
    private ArrayList<ControlsProfile> profiles;
    private int maxProfileId;
    private boolean profilesLoaded = false;

    public InputControlsManager(Context context) {
        this.context = context;
    }

    public static File getProfilesDir(Context context) {
        File profilesDir = new File(context.getFilesDir(), "profiles");
        if (!profilesDir.isDirectory()) profilesDir.mkdir();
        return profilesDir;
    }

    public ArrayList<ControlsProfile> getProfiles() {
        return getProfiles(false);
    }

    public ArrayList<ControlsProfile> getProfiles(boolean ignoreTemplates) {
        if (!profilesLoaded) loadProfiles(ignoreTemplates);
        return profiles;
    }

    private static final int PRISM_PRESETS_VERSION = 1;

    private void copyAssetProfilesIfNeeded() {
        File profilesDir = InputControlsManager.getProfilesDir(context);
        SharedPreferences preferences = PreferenceManager.getDefaultSharedPreferences(context);
        int newVersion = AppUtils.getVersionCode(context);

        if (FileUtils.isEmpty(profilesDir)) {
            FileUtils.copy(context, "inputcontrols/profiles", profilesDir);
            preferences.edit()
                    .putInt("inputcontrols_app_version", newVersion)
                    .putInt("prism_presets_version", PRISM_PRESETS_VERSION)
                    .apply();
            return;
        }

        int oldVersion = preferences.getInt("inputcontrols_app_version", 0);
        int oldPrismPresets = preferences.getInt("prism_presets_version", 0);
        if (oldVersion == newVersion && oldPrismPresets >= PRISM_PRESETS_VERSION) return;
        preferences.edit()
                .putInt("inputcontrols_app_version", newVersion)
                .putInt("prism_presets_version", PRISM_PRESETS_VERSION)
                .apply();

        File[] files = profilesDir.listFiles();
        if (files == null) files = new File[0];

        try {
            AssetManager assetManager = context.getAssets();
            String[] assetFiles = assetManager.list("inputcontrols/profiles");
            if (assetFiles == null) return;
            for (String assetFile : assetFiles) {
                String assetPath = "inputcontrols/profiles/" + assetFile;
                ControlsProfile originProfile = loadProfile(context, assetManager.open(assetPath));
                if (originProfile == null) continue;

                File matchingByIdAndName = null;
                boolean idTakenByUser = false;
                boolean nameAlreadyExists = false;
                for (File file : files) {
                    ControlsProfile targetProfile = loadProfile(context, file);
                    if (targetProfile == null) continue;
                    if (originProfile.id == targetProfile.id) {
                        if (originProfile.getName() != null && originProfile.getName().equals(targetProfile.getName())) {
                            matchingByIdAndName = file;
                        } else {
                            idTakenByUser = true;
                        }
                    }
                    if (originProfile.getName() != null && originProfile.getName().equals(targetProfile.getName())) {
                        nameAlreadyExists = true;
                    }
                }

                if (matchingByIdAndName != null) {
                    FileUtils.copy(context, assetPath, matchingByIdAndName);
                } else if (originProfile.id >= 101 && !idTakenByUser && !nameAlreadyExists) {
                    // Safely install newly bundled Prism modern presets on upgrade without touching user profiles.
                    File dest = ControlsProfile.getProfileFile(context, originProfile.id);
                    FileUtils.copy(context, assetPath, dest);
                }
            }
        }
        catch (IOException e) {}
    }

    public void loadProfiles(boolean ignoreTemplates) {
        File profilesDir = InputControlsManager.getProfilesDir(context);
        copyAssetProfilesIfNeeded();

        ArrayList<ControlsProfile> profiles = new ArrayList<>();
        File[] files = profilesDir.listFiles();
        if (files != null) {
            for (File file : files) {
                ControlsProfile profile = loadProfile(context, file);
                if (!(ignoreTemplates && profile.isTemplate())) profiles.add(profile);
                maxProfileId = Math.max(maxProfileId, profile.id);
            }
        }

        sortAlphabetically(profiles);
        this.profiles = profiles;
        profilesLoaded = true;
    }

    private static boolean isPrismPreset(ControlsProfile p) {
        return p != null && p.getName() != null && p.getName().startsWith("棱镜 · ");
    }

    private static void sortAlphabetically(ArrayList<ControlsProfile> list) {
        Collections.sort(list, (a, b) -> {
            boolean aPrism = isPrismPreset(a);
            boolean bPrism = isPrismPreset(b);
            if (aPrism != bPrism) return aPrism ? -1 : 1;
            if (aPrism) return Integer.compare(a.id, b.id);
            String nameA = a.getName() != null ? a.getName() : "";
            String nameB = b.getName() != null ? b.getName() : "";
            int result = nameA.compareToIgnoreCase(nameB);
            return result != 0 ? result : Integer.compare(a.id, b.id);
        });
    }

    public void renameProfile(ControlsProfile profile, String name) {
        profile.setName(name);
        profile.save();
        sortAlphabetically(profiles);
    }

    public ControlsProfile createProfile(String name) {
        ControlsProfile profile = new ControlsProfile(context, ++maxProfileId);
        profile.setName(name);
        profile.save();
        profiles.add(profile);
        sortAlphabetically(profiles);
        return profile;
    }

    public ControlsProfile duplicateProfile(ControlsProfile source) {
        String newName;
        for (int i = 1;;i++) {
            newName = source.getName() + " ("+i+")";
            boolean found = false;
            for (ControlsProfile profile : profiles) {
                if (profile.getName().equals(newName)) {
                    found = true;
                    break;
                }
            }
            if (!found) break;
        }

        int newId = ++maxProfileId;
        File newFile = ControlsProfile.getProfileFile(context, newId);

        try {
            JSONObject data = new JSONObject(FileUtils.readString(ControlsProfile.getProfileFile(context, source.id)));
            data.put("id", newId);
            data.put("name", newName);
            if (data.has("template")) data.remove("template");
            FileUtils.writeString(newFile, data.toString());
        }
        catch (JSONException e) {}

        ControlsProfile profile = loadProfile(context, newFile);
        profiles.add(profile);
        sortAlphabetically(profiles);
        return profile;
    }

    public void removeProfile(ControlsProfile profile) {
        File file = ControlsProfile.getProfileFile(context, profile.id);
        if (file.isFile() && file.delete()) profiles.remove(profile);
    }

    public ControlsProfile importProfile(JSONObject data) {
        try {
            if (!data.has("id") || !data.has("name")) return null;
            int newId = ++maxProfileId;
            File newFile = ControlsProfile.getProfileFile(context, newId);
            data.put("id", newId);
            FileUtils.writeString(newFile, data.toString());
            ControlsProfile newProfile = loadProfile(context, newFile);

            int foundIndex = -1;
            for (int i = 0; i < profiles.size(); i++) {
                ControlsProfile profile = profiles.get(i);
                if (profile.getName().equals(newProfile.getName())) {
                    foundIndex = i;
                    break;
                }
            }

            if (foundIndex != -1) {
                profiles.set(foundIndex, newProfile);
            }
            else profiles.add(newProfile);
            sortAlphabetically(profiles);
            return newProfile;
        }
        catch (JSONException e) {
            return null;
        }
    }

    public File exportProfile(ControlsProfile profile) {
        File destination;
        SharedPreferences sp = PreferenceManager.getDefaultSharedPreferences(context);
        String winlatorPath = sp.getString("winlator_path_uri", null);
        if (winlatorPath != null) {
            Uri winlatorUri = Uri.parse(winlatorPath);
            destination = new File(FileUtils.getFilePathFromUri(context, winlatorUri), "profiles/" + profile.getName() + ".icp");
        }
        else {
            destination = new File(SettingsFragment.DEFAULT_WINLATOR_PATH, "profiles/" + profile.getName() + ".icp");
        }
        FileUtils.copy(ControlsProfile.getProfileFile(context, profile.id), destination);
        MediaScannerConnection.scanFile(context, new String[]{destination.getAbsolutePath()}, null, null);
        return destination.isFile() ? destination : null;
    }

    public static ControlsProfile loadProfile(Context context, File file) {
        try {
            return loadProfile(context, new FileInputStream(file));
        }
        catch (FileNotFoundException e) {
            return null;
        }
    }

    public static ControlsProfile loadProfile(Context context, InputStream inStream) {
        try (JsonReader reader = new JsonReader(new InputStreamReader(inStream, StandardCharsets.UTF_8))) {
            int profileId = 0;
            String profileName = null;
            float cursorSpeed = Float.NaN;
            int themeColor = 0;
            int fieldsRead = 0;

            reader.beginObject();
            while (reader.hasNext()) {
                String name = reader.nextName();

                if (name.equals("id")) {
                    profileId = reader.nextInt();
                    fieldsRead++;
                }
                else if (name.equals("name")) {
                    profileName = reader.nextString();
                    fieldsRead++;
                }
                else if (name.equals("cursorSpeed")) {
                    cursorSpeed = (float) reader.nextDouble();
                    fieldsRead++;
                }
                else if (name.equals("themeColor")) {
                    themeColor = reader.nextInt();
                    fieldsRead++;
                }
                else {
                    if (fieldsRead == 4) break;
                    reader.skipValue();
                }
            }

            ControlsProfile profile = new ControlsProfile(context, profileId);
            profile.setName(profileName);
            profile.setCursorSpeed(cursorSpeed);
            profile.setThemeColor(themeColor);
            return profile;
        }
        catch (IOException e) {
            return null;
        }
    }

    public ControlsProfile getProfile(int id) {
        for (ControlsProfile profile : getProfiles()) if (profile.id == id) return profile;
        return null;
    }
}
