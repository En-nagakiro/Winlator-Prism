package com.winlator.cmod.contents;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.util.Log;

import androidx.annotation.NonNull;

import com.winlator.cmod.core.FileUtils;
import com.winlator.cmod.core.PathSafety;
import com.winlator.cmod.core.TarCompressorUtils;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;

public class ContentsManager {
    public static final String PROFILE_NAME = "profile.json";
    private static final String PREF_REMOTE_URL_PREFIX = "remote_url_entry_";
    private static final String PREF_REMOTE_DRIVER_PREFIX = "remote_driver_url_";
    public static final String REMOTE_PROFILES = "https://raw.githubusercontent.com/StevenMXZ/Winlator-Contents/main/contents.json";
    public static final String[] DXVK_TRUST_FILES = {"${system32}/d3d8.dll", "${system32}/d3d9.dll", "${system32}/d3d10.dll", "${system32}/d3d10_1.dll",
            "${system32}/d3d10core.dll", "${system32}/d3d11.dll", "${system32}/dxgi.dll", "${syswow64}/d3d8.dll", "${syswow64}/d3d9.dll", "${syswow64}/d3d10.dll",
            "${syswow64}/d3d10_1.dll", "${syswow64}/d3d10core.dll", "${syswow64}/d3d11.dll", "${syswow64}/dxgi.dll"};
    public static final String[] VKD3D_TRUST_FILES = {"${system32}/d3d12core.dll", "${system32}/d3d12.dll",
            "${syswow64}/d3d12core.dll", "${syswow64}/d3d12.dll"};
    public static final String[] BOX64_TRUST_FILES = {"${bindir}/box64"};
    public static final String[] D7VK_TRUST_FILES = {"${system32}/ddraw.dll", "${syswow64}/ddraw.dll"};
    public static final String[] WOWBOX64_TRUST_FILES = {"${system32}/wowbox64.dll"};
    public static final String[] FEXCORE_TRUST_FILES = {
            "${system32}/libwow64fex.dll",
            "${system32}/libarm64ecfex.dll",
            "${libdir}/wine/aarch64-unix/libwow64fex.so",
            "${libdir}/wine/aarch64-unix/libarm64ecfex.so"
    };
    private Map<String, String> dirTemplateMap;
    private Map<ContentProfile.ContentType, List<String>> trustedFilesMap;

    private SharedPreferences preferences;

    public enum InstallFailedReason {
        ERROR_NOSPACE,
        ERROR_BADTAR,
        ERROR_NOPROFILE,
        ERROR_BADPROFILE,
        ERROR_MISSINGFILES,
        ERROR_EXIST,
        ERROR_UNTRUSTPROFILE,
        ERROR_UNKNOWN
    }

    public enum ContentDirName {
        CONTENT_MAIN_DIR_NAME("contents"),
        CONTENT_WINE_DIR_NAME("wine"),
        CONTENT_DXVK_DIR_NAME("dxvk"),
        CONTENT_VKD3D_DIR_NAME("vkd3d"),
        CONTENT_BOX64_DIR_NAME("box64");

        private String name;

        ContentDirName(String name) {
            this.name = name;
        }

        @NonNull
        @Override
        public String toString() {
            return name;
        }
    }

    private final Context context;
    private HashMap<ContentProfile.ContentType, List<ContentProfile>> profilesMap;
    private ArrayList<ContentProfile> remoteProfiles;
    private List<ContentProfile> freedrenoReleases = new ArrayList<>();

    public ContentsManager(Context context) {
        this.context = context;
        this.preferences = context.getSharedPreferences("contents_manager_prefs", Context.MODE_PRIVATE);
    }

    public void setGraphicsDriverInstalled(String driverVersion, boolean installed) {
        preferences.edit().putBoolean("graphics_driver_installed_" + driverVersion, installed).apply();
    }

    public void recordRemoteInstall(String remoteUrl, ContentProfile installed) {
        if (remoteUrl == null || remoteUrl.trim().isEmpty() || installed == null) return;
        recordRemoteInstallByEntryName(remoteUrl, getEntryName(installed));
    }

    public void recordRemoteInstallByEntryName(String remoteUrl, String entryName) {
        if (remoteUrl == null || remoteUrl.trim().isEmpty() || entryName == null || entryName.trim().isEmpty()) return;
        preferences.edit().putString(PREF_REMOTE_URL_PREFIX + remoteUrl.trim(), entryName.trim()).commit();
    }

    public String getRecordedEntryForRemoteUrl(String remoteUrl) {
        if (remoteUrl == null || remoteUrl.trim().isEmpty()) return null;
        return preferences.getString(PREF_REMOTE_URL_PREFIX + remoteUrl.trim(), null);
    }

    public void clearRecordedInstallsForEntry(String entryName) {
        if (entryName == null || entryName.trim().isEmpty()) return;
        Map<String, ?> all = preferences.getAll();
        if (all == null || all.isEmpty()) return;
        SharedPreferences.Editor editor = preferences.edit();
        boolean changed = false;
        for (Map.Entry<String, ?> entry : all.entrySet()) {
            if (entry.getKey().startsWith(PREF_REMOTE_URL_PREFIX) && entryName.equals(entry.getValue())) {
                editor.remove(entry.getKey());
                changed = true;
            }
        }
        if (changed) editor.apply();
    }

    public void recordRemoteDriverInstall(String remoteUrl, String driverId) {
        if (remoteUrl == null || remoteUrl.trim().isEmpty() || driverId == null || driverId.trim().isEmpty()) return;
        preferences.edit().putString(PREF_REMOTE_DRIVER_PREFIX + remoteUrl.trim(), driverId.trim()).commit();
    }

    public String getRecordedDriverForRemoteUrl(String remoteUrl) {
        if (remoteUrl == null || remoteUrl.trim().isEmpty()) return null;
        return preferences.getString(PREF_REMOTE_DRIVER_PREFIX + remoteUrl.trim(), null);
    }

    public Map<String, List<String>> getRecordedRemoteDriverUrlsByDriverId() {
        Map<String, List<String>> result = new HashMap<>();
        Map<String, ?> all = preferences.getAll();
        if (all == null || all.isEmpty()) return result;
        for (Map.Entry<String, ?> entry : all.entrySet()) {
            String key = entry.getKey();
            if (key == null || !key.startsWith(PREF_REMOTE_DRIVER_PREFIX)) continue;
            Object val = entry.getValue();
            if (!(val instanceof String)) continue;
            String driverId = ((String) val).trim();
            String url = key.substring(PREF_REMOTE_DRIVER_PREFIX.length()).trim();
            if (driverId.isEmpty() || url.isEmpty()) continue;
            List<String> urls = result.get(driverId);
            if (urls == null) {
                urls = new ArrayList<>();
                result.put(driverId, urls);
            }
            urls.add(url);
        }
        return result;
    }

    public void clearRecordedDriverInstall(String driverId) {
        if (driverId == null || driverId.trim().isEmpty()) return;
        Map<String, ?> all = preferences.getAll();
        if (all == null || all.isEmpty()) return;
        SharedPreferences.Editor editor = preferences.edit();
        boolean changed = false;
        for (Map.Entry<String, ?> entry : all.entrySet()) {
            if (entry.getKey().startsWith(PREF_REMOTE_DRIVER_PREFIX) && driverId.equals(entry.getValue())) {
                editor.remove(entry.getKey());
                changed = true;
            }
        }
        if (changed) editor.apply();
    }

    public void pruneStaleRecordedDrivers(java.util.Collection<String> installedDriverIds) {
        Map<String, ?> all = preferences.getAll();
        if (all == null || all.isEmpty()) return;
        java.util.HashSet<String> valid = new java.util.HashSet<>();
        if (installedDriverIds != null) valid.addAll(installedDriverIds);
        SharedPreferences.Editor editor = preferences.edit();
        boolean changed = false;
        for (Map.Entry<String, ?> entry : all.entrySet()) {
            if (entry.getKey().startsWith(PREF_REMOTE_DRIVER_PREFIX)) {
                Object val = entry.getValue();
                if (!(val instanceof String) || !valid.contains(val)) {
                    editor.remove(entry.getKey());
                    changed = true;
                }
            }
        }
        if (changed) editor.apply();
    }

    /**
     * Normalizes remote/local component version strings so upstream catalog typos
     * (e.g. "proton-3.0a.wcp", "3.0.1-gamesir" vs "3.0.1-Gamesir", leading "vkd3d-"/"dxvk-" prefixes,
     * or verCode 0 vs 1 drift) still match the locally installed package.
     */
    public static String normalizeVersionKey(String rawVerName, ContentProfile.ContentType type) {
        if (rawVerName == null) return "";
        String s = rawVerName.trim().toLowerCase(java.util.Locale.ROOT);
        while (s.endsWith(".wcp") || s.endsWith(".xz") || s.endsWith(".zst") || s.endsWith(".tar") || s.endsWith(".zip")) {
            s = s.substring(0, s.lastIndexOf('.'));
        }
        if (type != null) {
            String typePrefix = type.toString().toLowerCase(java.util.Locale.ROOT);
            if (s.startsWith(typePrefix + "-") || s.startsWith(typePrefix + "_")) {
                s = s.substring(typePrefix.length() + 1);
            }
        }
        s = s.replaceAll("[_\\s]+", "-").replaceAll("-{2,}", "-");
        while (s.startsWith("-")) s = s.substring(1);
        while (s.endsWith("-")) s = s.substring(0, s.length() - 1);
        return s;
    }

    public static String normalizeDriverMatchKey(String raw) {
        if (raw == null) return "";
        String s = raw.trim().toLowerCase(java.util.Locale.ROOT);
        if (s.endsWith(".zip")) s = s.substring(0, s.length() - 4);
        return s.replaceAll("[^a-z0-9]+", "");
    }

    public static boolean isSameOrCompatibleType(ContentProfile.ContentType a, ContentProfile.ContentType b) {
        if (a == b) return true;
        return (a == ContentProfile.ContentType.CONTENT_TYPE_WINE && b == ContentProfile.ContentType.CONTENT_TYPE_PROTON)
                || (a == ContentProfile.ContentType.CONTENT_TYPE_PROTON && b == ContentProfile.ContentType.CONTENT_TYPE_WINE);
    }

    public static boolean matchesInstalledProfile(
            ContentProfile local,
            ContentProfile candidate,
            String recordedEntryNameForCandidateUrl
    ) {
        if (local == null || candidate == null || local.remoteUrl != null) return false;
        if (recordedEntryNameForCandidateUrl != null && !recordedEntryNameForCandidateUrl.isEmpty()
                && recordedEntryNameForCandidateUrl.equals(getEntryName(local))) {
            return true;
        }
        if (!isSameOrCompatibleType(local.type, candidate.type)) return false;
        if (local.type == candidate.type) {
            if (local.verName != null && local.verName.equals(candidate.verName) && local.verCode == candidate.verCode) {
                return true;
            }
            String localKey = normalizeVersionKey(local.verName, local.type);
            String candKey = normalizeVersionKey(candidate.verName, candidate.type);
            return !localKey.isEmpty() && localKey.equals(candKey);
        }
        // Cross-type Wine <-> Proton: keep any explicit "wine-"/"proton-" prefix intact so wine-9.20
        // never collides with proton-9.20, while Wine("proton-9.0-arm64ec") matches Proton("proton-9.0-arm64ec.wcp").
        String localKey = normalizeVersionKey(local.verName, null);
        String candKey = normalizeVersionKey(candidate.verName, null);
        return !localKey.isEmpty() && localKey.equals(candKey)
                && (localKey.contains("proton") || localKey.contains("wine") || localKey.contains("arm64ec"));
    }

    public ContentProfile findInstalledMatch(ContentProfile candidate) {
        if (candidate == null || profilesMap == null) return null;
        String recordedEntry = candidate.remoteUrl != null ? getRecordedEntryForRemoteUrl(candidate.remoteUrl) : null;
        // Pass 1: exact same type
        List<ContentProfile> sameType = profilesMap.get(candidate.type);
        if (sameType != null) {
            for (ContentProfile local : sameType) {
                if (matchesInstalledProfile(local, candidate, recordedEntry)) return local;
            }
        }
        // Pass 2: cross-type recorded URL or Wine/Proton compatible match
        for (List<ContentProfile> list : profilesMap.values()) {
            if (list == null || list == sameType) continue;
            for (ContentProfile local : list) {
                if (matchesInstalledProfile(local, candidate, recordedEntry)) return local;
            }
        }
        return null;
    }

    public interface OnInstallFinishedCallback {
        void onFailed(InstallFailedReason reason, Exception e);
        void onSucceed(ContentProfile profile);
    }

    public interface OnInstallProgressCallback {
        void onProgress(int progress);
    }

    public static List<ContentProfile> parseRemoteProfiles(String json) {
        ArrayList<ContentProfile> parsed = new ArrayList<>();
        if (json == null || json.trim().isEmpty()) return parsed;
        try {
            JSONArray content = new JSONArray(json);
            for (int i = 0; i < content.length(); i++) {
                try {
                    JSONObject object = content.getJSONObject(i);
                    String remoteUrl = object.getString("remoteUrl");
                    if ("https://github.com/StevenMXZ/Winlator-Contents/releases/download/1.0/Proton.9.0-x86_64.wcp".equals(remoteUrl)
                            || "https://github.com/StevenMXZ/Winlator-Contents/releases/download/1.0/proton-10-arm64ec.wcp.xz".equals(remoteUrl)
                            || "https://github.com/StevenMXZ/Winlator-Contents/raw/refs/heads/main/FEXCore/2611.wcp".equals(remoteUrl)
                            || "https://github.com/StevenMXZ/Winlator-Contents/raw/refs/heads/main/FEXCore/2612.wcp".equals(remoteUrl)
                            || "https://github.com/StevenMXZ/Winlator-Contents/raw/refs/heads/main/FEXCore/2612.1.wcp".equals(remoteUrl))
                        continue;
                    ContentProfile remoteProfile = new ContentProfile();
                    remoteProfile.remoteUrl = remoteUrl;
                    remoteProfile.type = ContentProfile.ContentType.getTypeByName(object.getString("type"));
                    remoteProfile.verName = object.getString("verName");
                    remoteProfile.verCode = object.getInt("verCode");
                    if (remoteProfile.type != null && remoteProfile.verName != null) {
                        parsed.add(remoteProfile);
                    }
                } catch (JSONException e) {
                    e.printStackTrace();
                }
            }
        } catch (JSONException e) {
            e.printStackTrace();
        }
        return parsed;
    }

    public void setRemoteProfiles(String json) {
        remoteProfiles = new ArrayList<>(parseRemoteProfiles(json));
        syncContents();
    }

    public static final String FREEDRENO_RELEASES =
            "https://api.github.com/repos/StevenMXZ/Freedreno/releases?per_page=100";

    public void setFreedrenoReleases(String json) {
        try {
            JSONArray releases = new JSONArray(json);
            List<ContentProfile> result = new ArrayList<>();
            java.util.regex.Pattern tagPattern = java.util.regex.Pattern.compile(
                    "freedreno-dri3-([a-f0-9]+)-([0-9]+)-([0-9]+)");
            for (int i = 0; i < releases.length(); i++) {
                JSONObject release = releases.optJSONObject(i);
                if (release == null || release.optBoolean("draft")) continue;
                String tag = release.optString("tag_name");
                java.util.regex.Matcher match = tagPattern.matcher(tag);
                if (!match.matches()) continue;
                String assetName = "Freedreno-DRI3-" + match.group(1) + ".zip";
                String url = "https://github.com/StevenMXZ/Freedreno/releases/download/" + tag + "/" + assetName;
                JSONArray assets = release.optJSONArray("assets");
                if (assets == null) continue;
                for (int j = 0; j < assets.length(); j++) {
                    JSONObject asset = assets.optJSONObject(j);
                    if (asset == null || !assetName.equals(asset.optString("name"))
                            || !url.equals(asset.optString("browser_download_url"))) continue;
                    ContentProfile profile = new ContentProfile();
                    profile.type = ContentProfile.ContentType.CONTENT_TYPE_FREEDRENO;
                    // Same stable package identity as OpenGLDriverManager.install().
                    profile.verName = "Freedreno_DRI3-" + match.group(2) + "." + match.group(3);
                    profile.verCode = 1;
                    profile.desc = release.optString("name", tag);
                    profile.remoteUrl = url;
                    result.add(profile);
                    break;
                }
            }
            freedrenoReleases = result;
            syncContents();
        } catch (JSONException e) {
            Log.w("ContentsManager", "Invalid Freedreno release list", e);
        }
    }

    /** Display the release title for both installed and downloadable copies of the same build. */
    public String getFreedrenoDisplayName(ContentProfile profile) {
        for (ContentProfile release : freedrenoReleases) {
            String recorded = release.remoteUrl != null ? getRecordedEntryForRemoteUrl(release.remoteUrl) : null;
            if ((matchesInstalledProfile(profile, release, recorded)
                    || (release.verCode == profile.verCode && release.verName.equals(profile.verName)))
                    && release.desc != null && !release.desc.trim().isEmpty()) return release.desc;
        }
        if (profile.remoteUrl != null) {
            return profile.desc == null || profile.desc.trim().isEmpty() ? profile.verName : profile.desc;
        }
        return new OpenGLDriverManager(context).versionLabel(getInstallDir(context, profile).getName());
    }

    public void syncContents() {
        profilesMap = new HashMap<>();
        for (ContentProfile.ContentType type : ContentProfile.ContentType.values()) profilesMap.put(type, new LinkedList<>());

        // Phase 1: Load ALL locally installed profiles across every type first so remote deduplication
        // can also match recorded URLs and Wine/Proton cross-type entries accurately.
        java.util.HashSet<String> installedEntryNames = new java.util.HashSet<>();
        for (ContentProfile.ContentType type : ContentProfile.ContentType.values()) {
            List<ContentProfile> profiles = profilesMap.get(type);
            File typeFile = getContentTypeDir(context, type);
            File[] fileList = typeFile.listFiles();
            if (fileList != null) {
                for (File file : fileList) {
                    File proFile = new File(file, PROFILE_NAME);
                    if (proFile.exists() && proFile.isFile()) {
                        ContentProfile profile = readProfile(proFile);
                        if (profile != null) {
                            profiles.add(profile);
                            installedEntryNames.add(getEntryName(profile));
                            Log.d("ContentsManager", "Local profile loaded: " + profile.verName);
                        } else Log.w("ContentsManager", "Invalid local profile at: " + proFile.getAbsolutePath());
                    }
                }
            }
        }

        // Prune recorded remoteUrl -> entryName mappings whose local directory was removed.
        Map<String, ?> allPrefs = preferences.getAll();
        if (allPrefs != null && !allPrefs.isEmpty()) {
            SharedPreferences.Editor editor = preferences.edit();
            boolean pruned = false;
            for (Map.Entry<String, ?> entry : allPrefs.entrySet()) {
                if (entry.getKey().startsWith(PREF_REMOTE_URL_PREFIX)) {
                    Object val = entry.getValue();
                    if (!(val instanceof String) || !installedEntryNames.contains(val)) {
                        editor.remove(entry.getKey());
                        pruned = true;
                    }
                }
            }
            if (pruned) editor.apply();
        }

        // Phase 2: Merge downloadable Freedreno & remote catalog profiles, skipping anything already installed.
        for (ContentProfile.ContentType type : ContentProfile.ContentType.values()) {
            List<ContentProfile> profiles = profilesMap.get(type);
            if (type == ContentProfile.ContentType.CONTENT_TYPE_FREEDRENO) {
                for (ContentProfile remote : freedrenoReleases) {
                    if (findInstalledMatch(remote) == null) profiles.add(remote);
                }
                continue;
            }
            if (remoteProfiles != null) {
                for (ContentProfile remote : remoteProfiles) {
                    if (remote.type == type) {
                        if (findInstalledMatch(remote) == null) {
                            profiles.add(remote);
                            Log.d("ContentsManager", "Remote profile added: " + remote.verName);
                        }
                    }
                }
            }
        }
    }

    public void extraContentFile(Uri uri, OnInstallFinishedCallback callback) {
        extraContentFile(uri, null, callback);
    }

    public void extraContentFile(Uri uri, OnInstallProgressCallback progressCallback,
                                 OnInstallFinishedCallback callback) {
        cleanTmpDir(context);
        File file = getTmpDir(context);
        TarCompressorUtils.OnExtractProgressListener listener = progressCallback == null
                ? null : progressCallback::onProgress;
        boolean ret = TarCompressorUtils.extract(
                TarCompressorUtils.Type.XZ, context, uri, file, null, listener);
        if (!ret) {
            ret = TarCompressorUtils.extract(
                    TarCompressorUtils.Type.ZSTD, context, uri, file, null, listener);
        }
        if (!ret) {
            callback.onFailed(InstallFailedReason.ERROR_BADTAR, null);
            return;
        }
        File proFile = new File(file, PROFILE_NAME);
        if (!proFile.exists()) {
            callback.onFailed(InstallFailedReason.ERROR_NOPROFILE, null);
            return;
        }
        ContentProfile profile = readProfile(proFile);
        if (profile == null) {
            callback.onFailed(InstallFailedReason.ERROR_BADPROFILE, null);
            return;
        }
        String imagefsPath = context.getFilesDir().getAbsolutePath() + "/imagefs";
        for (ContentProfile.ContentFile contentFile : profile.fileList) {
            File tmpFile = resolveContentSource(file, contentFile.source);
            if (tmpFile == null) {
                callback.onFailed(InstallFailedReason.ERROR_MISSINGFILES, null);
                return;
            }
            String realPath = getPathFromTemplate(contentFile.target);
            if (!isSubPath(imagefsPath, realPath) || isSubPath(ContentsManager.getContentDir(context).getAbsolutePath(), realPath) || realPath.contains("dosdevices")) {
                callback.onFailed(InstallFailedReason.ERROR_UNTRUSTPROFILE, null);
                return;
            }
        }
        if (profile.type == ContentProfile.ContentType.CONTENT_TYPE_WINE || profile.type == ContentProfile.ContentType.CONTENT_TYPE_PROTON) {
            File bin = new File(file, profile.wineBinPath);
            File lib = new File(file, profile.wineLibPath);
            File cp = new File(file, profile.winePrefixPack);
            if (!bin.exists() || !bin.isDirectory() || !lib.exists() || !lib.isDirectory() || !cp.exists() || !cp.isFile()) {
                callback.onFailed(InstallFailedReason.ERROR_MISSINGFILES, null);
                return;
            }
        }
        callback.onSucceed(profile);
    }

    public void finishInstallContent(ContentProfile profile, OnInstallFinishedCallback callback) {
        File installPath;
        try {
            installPath = getInstallDir(context, profile);
        } catch (IllegalArgumentException e) {
            callback.onFailed(InstallFailedReason.ERROR_UNTRUSTPROFILE, e);
            return;
        }
        File tmpPath = getTmpDir(context);

        if (installPath.exists()) {
            File installedProfile = new File(installPath, PROFILE_NAME);
            if (installedProfile.isFile()) {
                cleanTmpDir(context);
                syncContents();
                callback.onFailed(InstallFailedReason.ERROR_EXIST, null);
                return;
            }
            FileUtils.delete(installPath);
        }

        File parent = installPath.getParentFile();
        if ((parent != null && !parent.isDirectory() && !parent.mkdirs())
                || !tmpPath.isDirectory()
                || !tmpPath.renameTo(installPath)) {
            cleanTmpDir(context);
            callback.onFailed(InstallFailedReason.ERROR_UNKNOWN, null);
            return;
        }

        syncContents();
        callback.onSucceed(profile);
    }

    public ContentProfile readProfile(File file) {
        try {
            ContentProfile profile = new ContentProfile();
            JSONObject profileJSONObject = new JSONObject(FileUtils.readString(file));
            String typeName = profileJSONObject.getString(ContentProfile.MARK_TYPE);
            String verName = profileJSONObject.getString(ContentProfile.MARK_VERSION_NAME);
            if (!PathSafety.isSafeSegment(verName)) return null;
            int verCode = profileJSONObject.getInt(ContentProfile.MARK_VERSION_CODE);
            String desc = profileJSONObject.getString(ContentProfile.MARK_DESC);
            JSONArray fileJSONArray = profileJSONObject.getJSONArray(ContentProfile.MARK_FILE_LIST);
            List<ContentProfile.ContentFile> fileList = new ArrayList<>();
            for (int i = 0; i < fileJSONArray.length(); i++) {
                JSONObject contentFileJSONObject = fileJSONArray.getJSONObject(i);
                ContentProfile.ContentFile contentFile = new ContentProfile.ContentFile();
                contentFile.source = contentFileJSONObject.getString(ContentProfile.MARK_FILE_SOURCE);
                contentFile.target = contentFileJSONObject.getString(ContentProfile.MARK_FILE_TARGET);
                fileList.add(contentFile);
            }
            if (typeName.equals(ContentProfile.ContentType.CONTENT_TYPE_WINE.toString()) || typeName.equals(ContentProfile.ContentType.CONTENT_TYPE_PROTON.toString())) {
                JSONObject wineJSONObject = profileJSONObject.getJSONObject(ContentProfile.MARK_WINE);
                profile.wineLibPath = wineJSONObject.getString(ContentProfile.MARK_WINE_LIBPATH);
                profile.wineBinPath = wineJSONObject.getString(ContentProfile.MARK_WINE_BINPATH);
                profile.winePrefixPack = wineJSONObject.getString(ContentProfile.MARK_WINE_PREFIX_PACK);
            }
            profile.type = ContentProfile.ContentType.getTypeByName(typeName);
            if (profile.type == null) return null;
            profile.verName = verName;
            profile.verCode = verCode;
            profile.desc = desc;
            profile.fileList = fileList;
            return profile;
        } catch (Exception e) {
            return null;
        }
    }

    public List<ContentProfile> getProfiles(ContentProfile.ContentType type) {
        if (profilesMap != null) return profilesMap.get(type);
        return null;
    }

    public List<ContentProfile> getInstalledProfiles(ContentProfile.ContentType type) {
        List<ContentProfile> installedProfiles = new ArrayList<>();
        List<ContentProfile> profiles = getProfiles(type);
        if (profiles == null) return installedProfiles;
        for (ContentProfile profile : profiles) if (profile.remoteUrl == null) installedProfiles.add(profile);
        return installedProfiles;
    }

    public static File getInstallDir(Context context, ContentProfile profile) {
        if (profile == null || profile.type == null || !PathSafety.isSafeSegment(profile.verName)) {
            throw new IllegalArgumentException("Unsafe content profile directory");
        }
        try {
            return PathSafety.resolveChild(getContentTypeDir(context, profile.type), profile.verName + "-" + profile.verCode);
        } catch (IOException e) {
            throw new IllegalArgumentException("Unsafe content profile directory", e);
        }
    }

    public static File getContentDir(Context context) {
        return new File(context.getFilesDir(), ContentDirName.CONTENT_MAIN_DIR_NAME.toString());
    }

    public static File getContentTypeDir(Context context, ContentProfile.ContentType type) {
        return new File(getContentDir(context), type.toString());
    }

    public static boolean hasInstalledContentVersion(
            Context context,
            ContentProfile.ContentType type,
            String version) {
        if (context == null || type == null || version == null || version.trim().isEmpty()) {
            return false;
        }
        String target = version.trim();
        File typeDir = getContentTypeDir(context, type);
        File[] dirs = typeDir.listFiles();
        if (dirs == null) return false;
        for (File dir : dirs) {
            File proFile = new File(dir, PROFILE_NAME);
            if (!proFile.isFile()) continue;
            try {
                JSONObject obj = new JSONObject(FileUtils.readString(proFile));
                String typeName = obj.optString(ContentProfile.MARK_TYPE, "");
                if (!type.toString().equals(typeName)) continue;
                String verName = obj.optString(ContentProfile.MARK_VERSION_NAME, "").trim();
                int verCode = obj.optInt(ContentProfile.MARK_VERSION_CODE, 0);
                String versionId = verName + "-" + verCode;
                if (target.equals(verName) || target.equals(versionId)) {
                    return true;
                }
            } catch (Exception ignored) {}
        }
        return false;
    }

    public static File getTmpDir(Context context) {
        return new File(context.getFilesDir(), "tmp/" + ContentDirName.CONTENT_MAIN_DIR_NAME);
    }

    public static File getSourceFile(Context context, ContentProfile profile, String path) {
        return new File(getInstallDir(context, profile), path);
    }

    public static void cleanTmpDir(Context context) {
        File file = getTmpDir(context);
        FileUtils.delete(file);
        file.mkdirs();
    }

    public List<ContentProfile.ContentFile> getUnTrustedContentFiles(ContentProfile profile) {
        createTrustedFilesMap();
        List<ContentProfile.ContentFile> files = new ArrayList<>();
        for (ContentProfile.ContentFile contentFile : profile.fileList) {
            if (!trustedFilesMap.get(profile.type).contains(Paths.get(getPathFromTemplate(contentFile.target)).toAbsolutePath().normalize().toString())) files.add(contentFile);
        }
        return files;
    }

    private boolean isSubPath(String parent, String child) {
        return Paths.get(child).toAbsolutePath().normalize().startsWith(Paths.get(parent).toAbsolutePath().normalize());
    }

    private File resolveContentSource(File root, String relativePath) {
        try {
            File canonicalRoot = root.getCanonicalFile();
            File sourceFile = new File(root, relativePath).getCanonicalFile();
            if (!sourceFile.isFile()
                    || !isSubPath(canonicalRoot.getAbsolutePath(), sourceFile.getAbsolutePath())) {
                return null;
            }
            return sourceFile;
        } catch (Exception e) {
            Log.e("ContentsManager", "Unable to resolve content source " + relativePath, e);
            return null;
        }
    }

    private void createDirTemplateMap() {
        if (dirTemplateMap == null) {
            dirTemplateMap = new HashMap<>();
            String imagefsPath = context.getFilesDir().getAbsolutePath() + "/imagefs";
            String drivecPath = imagefsPath + "/home/xuser/.wine/drive_c";
            dirTemplateMap.put("${libdir}", imagefsPath + "/usr/lib");
            dirTemplateMap.put("${system32}", drivecPath + "/windows/system32");
            dirTemplateMap.put("${syswow64}", drivecPath + "/windows/syswow64");
            dirTemplateMap.put("${bindir}", imagefsPath + "/usr/bin");
            dirTemplateMap.put("${sharedir}", imagefsPath + "/usr/share");
        }
    }

    private void createTrustedFilesMap() {
        if (trustedFilesMap == null) {
            trustedFilesMap = new HashMap<>();
            for (ContentProfile.ContentType type : ContentProfile.ContentType.values()) {
                List<String> pathList = new ArrayList<>();
                trustedFilesMap.put(type, pathList);
                String[] paths = switch (type) {
                    case CONTENT_TYPE_DXVK -> DXVK_TRUST_FILES;
                    case CONTENT_TYPE_D7VK -> D7VK_TRUST_FILES;
                    case CONTENT_TYPE_VKD3D -> VKD3D_TRUST_FILES;
                    case CONTENT_TYPE_BOX64 -> BOX64_TRUST_FILES;
                    case CONTENT_TYPE_WOWBOX64 -> WOWBOX64_TRUST_FILES;
                    case CONTENT_TYPE_FEXCORE -> FEXCORE_TRUST_FILES;
                    default -> new String[0];
                };
                for (String path : paths) pathList.add(Paths.get(getPathFromTemplate(path)).toAbsolutePath().normalize().toString());
            }
        }
    }

    private String getPathFromTemplate(String path) {
        createDirTemplateMap();
        String realPath = path;
        for (String key : dirTemplateMap.keySet()) realPath = realPath.replace(key, dirTemplateMap.get(key));
        return realPath;
    }

    public void removeContent(ContentProfile profile) {
        if (profilesMap.get(profile.type).contains(profile)) {
            clearRecordedInstallsForEntry(getEntryName(profile));
            FileUtils.delete(getInstallDir(context, profile));
            profilesMap.get(profile.type).remove(profile);
            syncContents();
        }
    }

    public static String getEntryName(ContentProfile profile) {
        return profile.type.toString() + '-' + profile.verName + '-' + profile.verCode;
    }

    public ContentProfile getProfileByEntryName(String entryName) {
        if (entryName == null || entryName.isEmpty() || profilesMap == null) return null;
        int firstDashIndex = entryName.indexOf('-');
        if (firstDashIndex <= 0 || firstDashIndex >= entryName.length() - 1) return null;
        ContentProfile.ContentType type = ContentProfile.ContentType.getTypeByName(entryName.substring(0, firstDashIndex));
        if (type == null) return null;
        List<ContentProfile> profiles = profilesMap.get(type);
        if (profiles == null) return null;

        for (ContentProfile profile : profiles) {
            if (entryName.equals(getEntryName(profile))) return profile;
        }

        if (type == ContentProfile.ContentType.CONTENT_TYPE_WINE || type == ContentProfile.ContentType.CONTENT_TYPE_PROTON) return null;

        String versionName = entryName.substring(firstDashIndex + 1);
        ContentProfile bestMatch = null;
        for (ContentProfile profile : profiles) {
            if (profile.remoteUrl == null && versionName.equals(profile.verName)) {
                if (bestMatch == null || profile.verCode > bestMatch.verCode) bestMatch = profile;
            }
        }
        if (bestMatch != null) return bestMatch;

        // Fallback: tolerate upstream casing / .wcp suffix drift (e.g. "3.0.1-gamesir" vs "3.0.1-Gamesir").
        String normalizedTarget = normalizeVersionKey(versionName, type);
        if (!normalizedTarget.isEmpty()) {
            for (ContentProfile profile : profiles) {
                if (profile.remoteUrl == null
                        && normalizedTarget.equals(normalizeVersionKey(profile.verName, type))) {
                    if (bestMatch == null || profile.verCode > bestMatch.verCode) bestMatch = profile;
                }
            }
        }
        return bestMatch;
    }

    public boolean isContentApplied(ContentProfile profile) {
        if (profile.type == ContentProfile.ContentType.CONTENT_TYPE_WINE
                || profile.type == ContentProfile.ContentType.CONTENT_TYPE_PROTON) {
            return true;
        }

        File installDir = getInstallDir(context, profile);
        for (ContentProfile.ContentFile contentFile : profile.fileList) {
            File sourceFile = resolveContentSource(installDir, contentFile.source);
            File targetFile = new File(getPathFromTemplate(contentFile.target));
            if (sourceFile == null || !targetFile.isFile() || targetFile.length() != sourceFile.length()) {
                return false;
            }
        }
        return true;
    }

    public boolean applyContent(ContentProfile profile) {
        if (profile.type == ContentProfile.ContentType.CONTENT_TYPE_WINE
                || profile.type == ContentProfile.ContentType.CONTENT_TYPE_PROTON) {
            return true;
        }

        boolean success = true;
        File installDir = getInstallDir(context, profile);
        for (ContentProfile.ContentFile contentFile : profile.fileList) {
            File sourceFile = resolveContentSource(installDir, contentFile.source);
            File targetFile = new File(getPathFromTemplate(contentFile.target));

            if (sourceFile == null) {
                Log.e("ContentsManager", "Missing or unsafe content source: " + contentFile.source);
                success = false;
                continue;
            }
            if (targetFile.exists() && !targetFile.delete()) {
                Log.e("ContentsManager", "Unable to replace content target: " + targetFile.getAbsolutePath());
                success = false;
                continue;
            }

            boolean copied = FileUtils.copy(sourceFile, targetFile);
            if (!copied || !targetFile.isFile() || targetFile.length() != sourceFile.length()) {
                Log.e("ContentsManager", "Failed to apply content: "
                        + sourceFile.getAbsolutePath() + " -> " + targetFile.getAbsolutePath());
                success = false;
                continue;
            }

            if (profile.type == ContentProfile.ContentType.CONTENT_TYPE_BOX64) {
                FileUtils.chmod(targetFile, 0771);
            }
            Log.d("ContentsManager", "Applied content: "
                    + sourceFile.getAbsolutePath() + " -> " + targetFile.getAbsolutePath());
        }
        return success;
    }
}
