package com.winlator.cmod.inputcontrols;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.AssetManager;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.util.JsonReader;
import android.util.JsonToken;

import androidx.preference.PreferenceManager;

import com.winlator.cmod.core.PrismPaths;
import com.winlator.cmod.core.AppUtils;
import com.winlator.cmod.core.FileUtils;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

public class InputControlsManager {
    // Canonical v5 profile keys (controls-101..112.icp)
    public static final String KEY_SEKIRO_PARRY_3D = "sekiro_parry_3d";
    public static final String KEY_ACTION_3D_MINIMAL = "action_3d_minimal";
    public static final String KEY_FPS_TPS_TOUCH = "fps_tps_touch";
    public static final String KEY_TOUCH_ASSIST_MINIMAL = "touch_assist_minimal";
    public static final String KEY_NINE_SOLS_PARRY_2D = "nine_sols_parry_2d";
    public static final String KEY_HOLLOW_KNIGHT_2D = "hollow_knight_2d";
    public static final String KEY_DMC_COMBO_3D = "dmc_combo_3d";
    public static final String KEY_TWINSTICK_SHOOTER = "twinstick_shooter";
    public static final String KEY_ELDEN_SOULS_3D = "elden_souls_3d";
    public static final String KEY_BLACK_MYTH_WUKONG_3D = "black_myth_wukong_3d";
    public static final String KEY_PLATFORM_2D_MINIMAL = "platform_2d_minimal";
    public static final String KEY_ACTION_ROGUELIKE_GAMEPAD = "action_roguelike_gamepad";
    public static final String KEY_STANDARD_KEYBOARD = "standard_keyboard";

    // Legacy v2 profile key aliases (kept for backward compatibility)
    public static final String KEY_PARRY_2D_NINE_SOLS = "parry_2d_nine_sols";
    public static final String KEY_SOULS_SEKIRO_ARPG = "souls_sekiro_arpg";
    public static final String KEY_METROIDVANIA_2D = "metroidvania_2d";
    public static final String KEY_HACK_SLASH_3D = "hack_slash_3d";
    public static final String KEY_ISOMETRIC_ACTION_SHMUP = "isometric_action_shmup";
    public static final String KEY_STANDARD_GAMEPAD = "standard_gamepad";

    public static final int PRISM_PRESETS_VERSION = 6;
    private static final int MAX_BUILTIN_PRISM_ID = 113;

    private static final Map<String, String> LEGACY_KEY_ALIASES = new HashMap<>();
    private static final Map<Integer, String> LEGACY_V1_SHA256 = new HashMap<>();
    private static final Map<Integer, String> LEGACY_V1_NAMES = new HashMap<>();

    static {
        LEGACY_KEY_ALIASES.put(KEY_SOULS_SEKIRO_ARPG, KEY_SEKIRO_PARRY_3D);
        LEGACY_KEY_ALIASES.put(KEY_PARRY_2D_NINE_SOLS, KEY_NINE_SOLS_PARRY_2D);
        LEGACY_KEY_ALIASES.put(KEY_METROIDVANIA_2D, KEY_PLATFORM_2D_MINIMAL);
        LEGACY_KEY_ALIASES.put(KEY_HACK_SLASH_3D, KEY_ACTION_3D_MINIMAL);
        LEGACY_KEY_ALIASES.put(KEY_ISOMETRIC_ACTION_SHMUP, KEY_TWINSTICK_SHOOTER);
        LEGACY_KEY_ALIASES.put(KEY_STANDARD_GAMEPAD, KEY_ACTION_3D_MINIMAL);
        LEGACY_V1_SHA256.put(1, "6fa06bf68a71a2ed2c3e5dc14486303f740434ec4779b69e036b2cc9bb78f822");
        LEGACY_V1_SHA256.put(2, "392f969b4c5ae0af01e7ebbe2c3a4388910b1fc10ed867e67195fc6192d2934d");
        LEGACY_V1_SHA256.put(3, "97b816ca6ddf866a155ce16e8c8b1c130c6a29f6dbee9573d33cfe160eb6a85f");
        LEGACY_V1_SHA256.put(4, "a8ea6f7fe475e0e4c2b0102cbe580d20b507ae6c968422366a130e8c9a3ee6cb");
        LEGACY_V1_SHA256.put(101, "20411caea1a7150c8db9fcde824a43a26a029085c371b4197a70ec287ccabe63");
        LEGACY_V1_SHA256.put(102, "5fa3519417cc92fae0d4b624c24726aa9dba5828c6c1c42113fe8944b609e011");
        LEGACY_V1_SHA256.put(103, "909cc9714c948014971ce6f724e086286b6abdfddfd2db46b473b7b56df7c358");
        LEGACY_V1_SHA256.put(104, "49e72a7a5e13b0f68e553ca0783ae7d0d3e810a3c2ccbbffb69d3f524873c794");

        LEGACY_V1_NAMES.put(1, "RTS");
        LEGACY_V1_NAMES.put(2, "Template (12 buttons)");
        LEGACY_V1_NAMES.put(3, "Virtual Gamepad");
        LEGACY_V1_NAMES.put(4, "PC Gamepad");
        LEGACY_V1_NAMES.put(101, "\u68f1\u955c \u00b7 \u6807\u51c6\u624b\u67c4 (\u6d6e\u52a8\u5de6\u6447\u6746)");
        LEGACY_V1_NAMES.put(102, "\u68f1\u955c \u00b7 \u7ecf\u5178\u53cc\u6447\u6746\u624b\u67c4");
        LEGACY_V1_NAMES.put(103, "\u68f1\u955c \u00b7 FPS \u952e\u9f20\u89e6\u63a7");
        LEGACY_V1_NAMES.put(104, "\u68f1\u955c \u00b7 \u6781\u7b80\u89e6\u5c4f\u8f85\u52a9\u952e");
    }

    private final Context context;
    private ArrayList<ControlsProfile> profiles = new ArrayList<>();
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
        if (!profilesLoaded) loadProfiles(false);
        if (!ignoreTemplates) return profiles;
        ArrayList<ControlsProfile> filtered = new ArrayList<>();
        for (ControlsProfile profile : profiles) {
            if (!profile.isTemplate()) filtered.add(profile);
        }
        return filtered;
    }

    private static String sha256Hex(File file) {
        if (file == null || !file.isFile()) return null;
        try (FileInputStream fis = new FileInputStream(file)) {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] buf = new byte[4096];
            int n;
            while ((n = fis.read(buf)) > 0) {
                md.update(buf, 0, n);
            }
            byte[] digest = md.digest();
            StringBuilder sb = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                sb.append(Character.forDigit((b >>> 4) & 0xF, 16));
                sb.append(Character.forDigit(b & 0xF, 16));
            }
            return sb.toString();
        } catch (Exception e) {
            return null;
        }
    }

    private static boolean matchesLegacyV1StockStructure(File file, int id) {
        String raw = FileUtils.readString(file);
        if (raw == null || raw.isEmpty()) return false;
        try {
            JSONObject obj = new JSONObject(raw);
            if (obj.optBoolean("userModified", false)) return false;
            if (obj.optInt("layoutVersion", 1) != 1) return false;
            String expectedName = LEGACY_V1_NAMES.get(id);
            if (expectedName == null || !expectedName.equals(obj.optString("name", ""))) return false;
            JSONArray elements = obj.optJSONArray("elements");
            if (elements == null) return false;
            int count = elements.length();
            if (id == 3) {
                if (count != 15) return false;
                JSONObject e0 = elements.getJSONObject(0);
                return "D_PAD".equals(e0.optString("type")) && Math.abs(e0.optDouble("x", -1) - 0.31) < 0.002
                        && Math.abs(e0.optDouble("y", -1) - 0.7333) < 0.002;
            }
            if (id == 4) {
                if (count != 15) return false;
                JSONObject e0 = elements.getJSONObject(0);
                return "D_PAD".equals(e0.optString("type")) && Math.abs(e0.optDouble("x", -1) - 0.3592) < 0.002
                        && Math.abs(e0.optDouble("y", -1) - 0.7993) < 0.002;
            }
            if (id == 101) {
                if (count != 15) return false;
                JSONObject e0 = elements.getJSONObject(0);
                return "DYNAMIC_STICK".equals(e0.optString("type")) && Math.abs(e0.optDouble("x", -1) - 0.2) < 0.002
                        && Math.abs(e0.optDouble("y", -1) - 0.62) < 0.002;
            }
            if (id == 102) {
                if (count != 15) return false;
                JSONObject e0 = elements.getJSONObject(0);
                return "STICK".equals(e0.optString("type")) && Math.abs(e0.optDouble("x", -1) - 0.135) < 0.002
                        && Math.abs(e0.optDouble("y", -1) - 0.72) < 0.002;
            }
            if (id == 103) {
                if (count != 10) return false;
                JSONObject e0 = elements.getJSONObject(0);
                return "DYNAMIC_STICK".equals(e0.optString("type")) && Math.abs(e0.optDouble("x", -1) - 0.19) < 0.002
                        && Math.abs(e0.optDouble("y", -1) - 0.64) < 0.002;
            }
            if (id == 104) {
                if (count != 7) return false;
                JSONObject e0 = elements.getJSONObject(0);
                return "BUTTON".equals(e0.optString("type")) && "ESC".equals(e0.optString("text"))
                        && Math.abs(e0.optDouble("x", -1) - 0.072) < 0.002;
            }
            if (id == 1) {
                if (count != 16) return false;
                JSONObject e0 = elements.getJSONObject(0);
                return "BUTTON".equals(e0.optString("type")) && "SQUARE".equals(e0.optString("shape"))
                        && Math.abs(e0.optDouble("x", -1) - 0.1275) < 0.002;
            }
            if (id == 2) {
                return count == 13;
            }
            return false;
        } catch (JSONException e) {
            return false;
        }
    }

    private static boolean isUnmodifiedLegacyV1Stock(File file, ControlsProfile profile) {
        if (file == null || profile == null || profile.isUserModified()) return false;
        String expectedHash = LEGACY_V1_SHA256.get(profile.id);
        if (expectedHash != null && expectedHash.equals(sha256Hex(file))) {
            return true;
        }
        return matchesLegacyV1StockStructure(file, profile.id);
    }

    private static boolean isUnmodifiedUpgradeableBuiltIn(File file, ControlsProfile existing, ControlsProfile origin) {
        if (file == null || existing == null || existing.isUserModified()) return false;
        if (isUnmodifiedLegacyV1Stock(file, existing)) return true;
        if (existing.getProfileKey() != null && !existing.getProfileKey().isEmpty()) {
            int targetVersion = origin != null && origin.getBuiltinVersion() > 0
                    ? origin.getBuiltinVersion()
                    : PRISM_PRESETS_VERSION;
            return existing.getBuiltinVersion() < targetVersion;
        }
        return false;
    }

    private static boolean writeAssetWithId(Context context, String assetPath, File dest, int targetId) {
        String raw = FileUtils.readString(context, assetPath);
        if (raw == null || raw.isEmpty()) return false;
        try {
            JSONObject obj = new JSONObject(raw);
            obj.put("id", targetId);
            obj.remove("userModified");
            FileUtils.writeString(dest, obj.toString());
            return true;
        } catch (JSONException e) {
            return false;
        }
    }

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

        File[] existingFiles = profilesDir.listFiles();
        if (existingFiles == null) existingFiles = new File[0];

        Map<Integer, File> fileById = new HashMap<>();
        Map<Integer, ControlsProfile> profileById = new HashMap<>();
        Map<String, File> fileByKey = new HashMap<>();
        Map<String, ControlsProfile> profileByKey = new HashMap<>();
        int maxExistingId = MAX_BUILTIN_PRISM_ID;

        for (File file : existingFiles) {
            ControlsProfile target = loadProfile(context, file);
            if (target == null) continue;
            if ((target.id == 3 || target.id == 4) && isUnmodifiedLegacyV1Stock(file, target)) {
                // Safely remove unmodified legacy Virtual Gamepad (id 3) / PC Gamepad (id 4).
                file.delete();
                continue;
            }
            maxExistingId = Math.max(maxExistingId, target.id);
            fileById.put(target.id, file);
            profileById.put(target.id, target);
            if (target.getProfileKey() != null) {
                fileByKey.put(target.getProfileKey(), file);
                profileByKey.put(target.getProfileKey(), target);
            }
        }

        try {
            AssetManager assetManager = context.getAssets();
            String[] assetFiles = assetManager.list("inputcontrols/profiles");
            if (assetFiles == null) return;
            for (String assetFile : assetFiles) {
                if (!assetFile.endsWith(".icp")) continue;
                String assetPath = "inputcontrols/profiles/" + assetFile;
                ControlsProfile originProfile;
                try (InputStream is = assetManager.open(assetPath)) {
                    originProfile = loadProfile(context, is);
                }
                if (originProfile == null) continue;

                String originKey = originProfile.getProfileKey();
                if (originKey != null && profileByKey.containsKey(originKey)) {
                    ControlsProfile existingByKey = profileByKey.get(originKey);
                    File existingFile = fileByKey.get(originKey);
                    if (existingByKey != null && !existingByKey.isUserModified() && existingFile != null) {
                        if (existingByKey.id == originProfile.id) {
                            FileUtils.copy(context, assetPath, existingFile);
                        } else {
                            writeAssetWithId(context, assetPath, existingFile, existingByKey.id);
                        }
                    }
                    continue;
                }

                ControlsProfile existingAtId = profileById.get(originProfile.id);
                File existingFileAtId = fileById.get(originProfile.id);
                if (existingAtId == null || existingFileAtId == null) {
                    File dest = ControlsProfile.getProfileFile(context, originProfile.id);
                    FileUtils.copy(context, assetPath, dest);
                    fileById.put(originProfile.id, dest);
                    profileById.put(originProfile.id, originProfile);
                    if (originKey != null) {
                        fileByKey.put(originKey, dest);
                        profileByKey.put(originKey, originProfile);
                    }
                } else if (isUnmodifiedUpgradeableBuiltIn(existingFileAtId, existingAtId, originProfile)) {
                    // Cleanly upgrade unmodified legacy v1 stock or older built-in v2 presets in place,
                    // while never touching userModified profiles.
                    String previousKey = existingAtId.getProfileKey();
                    FileUtils.copy(context, assetPath, existingFileAtId);
                    if (previousKey != null && !previousKey.equals(originKey)
                            && fileByKey.get(previousKey) == existingFileAtId) {
                        fileByKey.remove(previousKey);
                        profileByKey.remove(previousKey);
                    }
                    ControlsProfile upgraded = loadProfile(context, existingFileAtId);
                    if (upgraded != null) {
                        profileById.put(originProfile.id, upgraded);
                        if (originKey != null) {
                            fileByKey.put(originKey, existingFileAtId);
                            profileByKey.put(originKey, upgraded);
                        }
                    } else if (originKey != null) {
                        fileByKey.put(originKey, existingFileAtId);
                        profileByKey.put(originKey, originProfile);
                    }
                } else if (originKey != null) {
                    // Preserve the user's modified profile at originProfile.id untouched, and install
                    // the new built-in ergonomic preset under a free ID so resolveProfileIdByKey works.
                    int freeId = ++maxExistingId;
                    File dest = ControlsProfile.getProfileFile(context, freeId);
                    if (writeAssetWithId(context, assetPath, dest, freeId)) {
                        ControlsProfile installed = loadProfile(context, dest);
                        if (installed != null) {
                            fileById.put(freeId, dest);
                            profileById.put(freeId, installed);
                            fileByKey.put(originKey, dest);
                            profileByKey.put(originKey, installed);
                        }
                    }
                }
            }
        }
        catch (IOException e) {}
    }

    public void loadProfiles(boolean ignoreTemplates) {
        File profilesDir = InputControlsManager.getProfilesDir(context);
        copyAssetProfilesIfNeeded();

        ArrayList<ControlsProfile> loaded = new ArrayList<>();
        maxProfileId = 0;
        File[] files = profilesDir.listFiles();
        if (files != null) {
            for (File file : files) {
                ControlsProfile profile = loadProfile(context, file);
                if (profile == null) continue;
                loaded.add(profile);
                maxProfileId = Math.max(maxProfileId, profile.id);
            }
        }

        sortAlphabetically(loaded);
        this.profiles = loaded;
        profilesLoaded = true;
    }

    private static boolean isPrismPreset(ControlsProfile p) {
        if (p == null) return false;
        if (p.getProfileKey() != null && !p.getProfileKey().isEmpty()) return true;
        return !p.isUserModified() && p.id >= 101 && p.id <= MAX_BUILTIN_PRISM_ID;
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
            data.remove("template");
            data.remove("profileKey");
            data.put("userModified", true);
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
            data.remove("profileKey");
            data.put("userModified", true);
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
            destination = new File(PrismPaths.defaultWinlatorPath(), "profiles/" + profile.getName() + ".icp");
        }
        FileUtils.copy(ControlsProfile.getProfileFile(context, profile.id), destination);
        MediaScannerConnection.scanFile(context, new String[]{destination.getAbsolutePath()}, null, null);
        return destination.isFile() ? destination : null;
    }

    public static ControlsProfile loadProfile(Context context, File file) {
        try {
            return loadProfile(context, new FileInputStream(file));
        }
        catch (IOException | RuntimeException e) {
            return null;
        }
    }

    public static ControlsProfile loadProfile(Context context, InputStream inStream) {
        try (JsonReader reader = new JsonReader(new InputStreamReader(inStream, StandardCharsets.UTF_8))) {
            int profileId = 0;
            String profileName = null;
            String profileKey = null;
            int layoutVersion = ControlsProfile.LAYOUT_VERSION_LEGACY;
            int builtinVersion = 0;
            boolean userModified = false;
            float drawerToggleX = ControlsProfile.DEFAULT_DRAWER_TOGGLE_X;
            float drawerToggleY = ControlsProfile.DEFAULT_DRAWER_TOGGLE_Y;
            float cursorSpeed = 1.0f;
            int themeColor = 0;

            reader.beginObject();
            while (reader.hasNext()) {
                String name = reader.nextName();

                if (name.equals("id")) {
                    profileId = reader.nextInt();
                }
                else if (name.equals("name")) {
                    if (reader.peek() == JsonToken.NULL) {
                        reader.nextNull();
                    } else {
                        profileName = reader.nextString();
                    }
                }
                else if (name.equals("profileKey") || name.equals("prismProfileKey")) {
                    if (reader.peek() == JsonToken.NULL) {
                        reader.nextNull();
                    } else {
                        String candidate = reader.nextString();
                        if (name.equals("profileKey") || profileKey == null || profileKey.isEmpty()) {
                            profileKey = candidate;
                        }
                    }
                }
                else if (name.equals("layoutVersion")) {
                    layoutVersion = reader.nextInt();
                }
                else if (name.equals("builtinVersion")) {
                    builtinVersion = reader.nextInt();
                }
                else if (name.equals("userModified")) {
                    userModified = reader.nextBoolean();
                }
                else if (name.equals("drawerToggleX")) {
                    drawerToggleX = (float) reader.nextDouble();
                }
                else if (name.equals("drawerToggleY")) {
                    drawerToggleY = (float) reader.nextDouble();
                }
                else if (name.equals("cursorSpeed")) {
                    cursorSpeed = (float) reader.nextDouble();
                }
                else if (name.equals("themeColor")) {
                    themeColor = reader.nextInt();
                }
                else {
                    reader.skipValue();
                }
            }
            reader.endObject();

            ControlsProfile profile = new ControlsProfile(context, profileId);
            profile.setName(profileName);
            profile.setProfileKey(profileKey);
            profile.setLayoutVersion(layoutVersion);
            profile.setBuiltinVersion(builtinVersion);
            profile.setUserModified(userModified);
            profile.setDrawerToggleX(drawerToggleX);
            profile.setDrawerToggleY(drawerToggleY);
            profile.setCursorSpeed(cursorSpeed);
            profile.setThemeColor(themeColor);
            return profile;
        }
        catch (IOException | RuntimeException e) {
            return null;
        }
    }

    public ControlsProfile getProfile(int id) {
        for (ControlsProfile profile : getProfiles()) if (profile.id == id) return profile;
        return null;
    }

    public static String resolveCanonicalProfileKey(String profileKey) {
        if (profileKey == null) return null;
        String trimmed = profileKey.trim();
        if (trimmed.isEmpty()) return null;
        String aliased = LEGACY_KEY_ALIASES.get(trimmed);
        return aliased != null ? aliased : trimmed;
    }

    public ControlsProfile getProfileByKey(String profileKey) {
        if (profileKey == null || profileKey.trim().isEmpty()) return null;
        String normalized = profileKey.trim();
        for (ControlsProfile profile : getProfiles()) {
            if (normalized.equals(profile.getProfileKey())) return profile;
        }
        String canonical = resolveCanonicalProfileKey(normalized);
        if (canonical != null && !canonical.equals(normalized)) {
            for (ControlsProfile profile : getProfiles()) {
                if (canonical.equals(profile.getProfileKey())) return profile;
            }
        }
        return null;
    }

    public int resolveProfileIdByKey(String profileKey) {
        ControlsProfile profile = getProfileByKey(profileKey);
        return profile != null ? profile.id : 0;
    }

    public ControlsProfile restoreBuiltInProfileByKey(String profileKey) {
        if (!restoreBuiltInProfileByKey(context, profileKey)) return null;
        loadProfiles(false);
        return getProfileByKey(profileKey);
    }

    public static boolean restoreBuiltInProfileByKey(Context context, String profileKey) {
        if (context == null || profileKey == null || profileKey.trim().isEmpty()) return false;
        String normalized = resolveCanonicalProfileKey(profileKey);
        if (normalized == null || normalized.isEmpty()) return false;
        try {
            AssetManager assetManager = context.getAssets();
            String[] assetFiles = assetManager.list("inputcontrols/profiles");
            if (assetFiles == null) return false;
            for (String assetFile : assetFiles) {
                if (!assetFile.endsWith(".icp")) continue;
                String assetPath = "inputcontrols/profiles/" + assetFile;
                ControlsProfile origin;
                try (InputStream is = assetManager.open(assetPath)) {
                    origin = loadProfile(context, is);
                }
                if (origin == null || !normalized.equals(origin.getProfileKey())) continue;

                File profilesDir = getProfilesDir(context);
                File[] existingFiles = profilesDir.listFiles();
                File targetFile = null;
                int targetId = origin.id;
                int maxId = Math.max(MAX_BUILTIN_PRISM_ID, origin.id);
                boolean originIdTakenByOther = false;
                if (existingFiles != null) {
                    for (File f : existingFiles) {
                        ControlsProfile existing = loadProfile(context, f);
                        if (existing == null) continue;
                        maxId = Math.max(maxId, existing.id);
                        if (normalized.equals(existing.getProfileKey())) {
                            targetFile = f;
                            targetId = existing.id;
                            break;
                        }
                        if (existing.id == origin.id) {
                            originIdTakenByOther = true;
                        }
                    }
                }
                if (targetFile == null) {
                    if (originIdTakenByOther) {
                        targetId = maxId + 1;
                    }
                    targetFile = ControlsProfile.getProfileFile(context, targetId);
                }
                return writeAssetWithId(context, assetPath, targetFile, targetId);
            }
        } catch (IOException ignored) {}
        return false;
    }
}
