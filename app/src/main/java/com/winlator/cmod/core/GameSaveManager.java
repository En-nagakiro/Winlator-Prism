package com.winlator.cmod.core;

import android.content.Context;
import android.os.Environment;
import android.util.Log;

import androidx.preference.PreferenceManager;

import com.winlator.cmod.container.Shortcut;
import com.winlator.cmod.xenvironment.ImageFs;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * Per-game save discovery, backup and restore.
 *
 * Backups live beside the public artwork directories:
 *   /storage/emulated/0/Winlator/Saves/<Game Name>/
 *
 * Save locations are discovered under the Wine user's common save roots, then persisted in
 * save.json so discovery only has to succeed once. Automatic backups are intentionally scoped:
 * if no per-game root is known they do nothing instead of archiving the whole Wine profile.
 */
public final class GameSaveManager {
    private static final String TAG = "GameSaveManager";
    public static final String EXTRA_ENABLED = "gameSavesEnabled";
    public static final String EXTRA_AUTO_BACKUP = "autoSaveBackup";
    public static final String PREF_ALL_SHORTCUTS = "game_saves_all_shortcuts";
    private static final String AUTO_FILE = "auto-latest.zip";
    private static final String MAP_FILE = "save.json";
    private static final int KEEP_THRESHOLD = 50;

    private static final String[] SAVE_ROOTS = {
            "Documents/My Games",
            "Saved Games",
            "AppData/Roaming",
            "Documents",
            "AppData/Local",
            "AppData/LocalLow"
    };

    private static final String[] IDENTITY_ROOTS = {
            "AppData/Roaming/FLT",
            "AppData/Roaming/GSE Saves/settings"
    };

    private static final Set<String> GENERIC_TOKENS = new HashSet<>(Arrays.asList(
            "game", "games", "main", "start", "launcher", "client", "app", "application",
            "bin", "bin32", "bin64", "data", "setup", "installer", "install", "update", "updater",
            "patch", "loader", "boot", "play", "run", "shipping", "win32", "win64", "x64", "x86",
            "binaries", "release", "retail", "system", "wine", "steam", "default", "saves", "save",
            "saved", "config", "settings", "profiles", "profile", "user", "users", "local", "roaming",
            "游戏", "存档", "数据", "配置", "安装", "启动", "补丁", "系统", "默认", "工具",
            "中文", "汉化", "用户", "设置", "目录"
    ));

    private static final String[] STEAM_APPID_SAVE_PARENTS = {
            "AppData/Roaming/GSE Saves",
            "AppData/Roaming/Goldberg SteamEmu Saves",
            "AppData/Roaming/SmartSteamEmu",
            "Documents/Steam/CODEX",
            "Documents/EMPRESS"
    };

    private static final java.util.regex.Pattern EDITION_SUFFIX_PATTERN = java.util.regex.Pattern.compile(
            "(?i)(?:[\\s:_\\-.]*(?:remake|remastered|definitive\\s*edition|definitive|complete\\s*edition|"
                    + "enhanced\\s*edition|special\\s*edition|directors?\\s*cut|goty|game\\s*of\\s*the\\s*year|"
                    + "ultimate\\s*edition|edition|redux|reloaded|royal|golden|hd|dx|ee|se|vr|"
                    + "重制版|重置版|决定版|终极版|完全版|年度版|加强版))+$"
    );
    private static final java.util.regex.Pattern TRAILING_ARABIC_PATTERN = java.util.regex.Pattern.compile("(?<!\\d)(\\d{1,4})$");
    private static final java.util.regex.Pattern TRAILING_ROMAN_PATTERN = java.util.regex.Pattern.compile(
            "(?i)(?:^|[\\s:_\\-.])(xii|xi|ix|viii|vii|vi|iv|iii|ii|v|x)$"
    );
    private static final java.util.regex.Pattern TRAILING_CJK_NUM_PATTERN = java.util.regex.Pattern.compile(
            "([一二三四五六七八九十壹贰叁肆伍陆柒捌玖拾])$"
    );
    private static final java.util.regex.Pattern SUBTITLE_SPLIT_PATTERN = java.util.regex.Pattern.compile(
            "(?::|：|\\s-\\s|—|–)"
    );

    private GameSaveManager() {}

    public static final class BackupResult {
        public final boolean ok;
        public final String path;
        public final int fileCount;
        public final boolean wholeProfile;
        public final String error;

        BackupResult(boolean ok, String path, int fileCount, boolean wholeProfile, String error) {
            this.ok = ok;
            this.path = path;
            this.fileCount = fileCount;
            this.wholeProfile = wholeProfile;
            this.error = error;
        }
    }

    public static final class RestoreResult {
        public final boolean ok;
        public final int fileCount;
        public final String error;

        RestoreResult(boolean ok, int fileCount, String error) {
            this.ok = ok;
            this.fileCount = fileCount;
            this.error = error;
        }
    }

    private static final class Candidate {
        final String relPath;
        final int score;

        Candidate(String relPath, int score) {
            this.relPath = relPath;
            this.score = score;
        }
    }

    public static File getGameDir(Shortcut shortcut) {
        File root = new File(Environment.getExternalStorageDirectory(), "Winlator/Saves");
        File named = new File(root, sanitize(shortcut.name));
        if (!named.isDirectory() && (!shortcut.getExtra("gogGameId").isEmpty() || !shortcut.getExtra("ludashiStore").isEmpty())) {
            File legacy = new File(root, sanitize(FileUtils.getBasename(shortcut.file.getPath())));
            if (legacy.isDirectory()) return legacy;
        }
        return named;
    }

    public static boolean isEnabled(Shortcut shortcut) {
        return "1".equals(shortcut.getExtra(EXTRA_ENABLED, "0"));
    }

    public static void setEnabled(Shortcut shortcut, boolean enabled) {
        shortcut.putExtra(EXTRA_ENABLED, enabled ? "1" : "0");
        if (!enabled) shortcut.putExtra(EXTRA_AUTO_BACKUP, "0");
        shortcut.saveData();
    }

    public static boolean isAutoBackupEnabled(Shortcut shortcut) {
        return "1".equals(shortcut.getExtra(EXTRA_AUTO_BACKUP, "0"));
    }

    public static void setAutoBackupEnabled(Shortcut shortcut, boolean enabled) {
        shortcut.putExtra(EXTRA_AUTO_BACKUP, enabled ? "1" : "0");
        if (enabled) shortcut.putExtra(EXTRA_ENABLED, "1");
        shortcut.saveData();
    }

    public static boolean isGlobalAutoBackupEnabled(Context context) {
        return PreferenceManager.getDefaultSharedPreferences(context)
                .getBoolean(PREF_ALL_SHORTCUTS, false);
    }

    public static boolean shouldAutoBackup(Context context, Shortcut shortcut) {
        return isGlobalAutoBackupEnabled(context)
                || (isEnabled(shortcut) && isAutoBackupEnabled(shortcut));
    }

    public static File getLatestBackup(Shortcut shortcut) {
        File dir = getGameDir(shortcut);
        File[] files = dir.listFiles((d, name) -> name.toLowerCase(Locale.ROOT).endsWith(".zip")
                && !name.endsWith(".tmp"));
        if (files == null || files.length == 0) return null;
        File latest = files[0];
        for (int i = 1; i < files.length; i++) {
            if (files[i].lastModified() > latest.lastModified()) latest = files[i];
        }
        return latest;
    }

    public static List<String> getSaveRoots(Shortcut shortcut) {
        List<String> remembered = loadMap(shortcut);
        if (!remembered.isEmpty()) return remembered;
        return rediscoverSaveRoots(shortcut);
    }

    public static List<String> rediscoverSaveRoots(Shortcut shortcut) {
        List<String> roots = discover(shortcut);
        if (!roots.isEmpty()) {
            saveMap(shortcut, roots);
        } else {
            clearMap(shortcut);
        }
        return roots;
    }

    static boolean clearMap(Shortcut shortcut) {
        if (shortcut == null) return false;
        File mapFile = new File(getGameDir(shortcut), MAP_FILE);
        return mapFile.isFile() && mapFile.delete();
    }

    public static BackupResult backup(Shortcut shortcut, boolean automatic) {
        try {
            File profile = profileDir(shortcut);
            if (!profile.isDirectory()) {
                return new BackupResult(false, null, 0, false, "Wine profile not found");
            }

            List<String> roots = getSaveRoots(shortcut);
            boolean wholeProfile = roots.isEmpty();
            if (automatic && wholeProfile) {
                return new BackupResult(false, null, 0, false, "No per-game save location detected");
            }

            File gameDir = getGameDir(shortcut);
            if (!gameDir.exists() && !gameDir.mkdirs()) {
                return new BackupResult(false, null, 0, wholeProfile, "Could not create save folder");
            }

            File out = automatic
                    ? new File(gameDir, AUTO_FILE)
                    : new File(gameDir, sanitize(shortcut.name) + "_" + System.currentTimeMillis() + ".zip");
            File tmp = new File(gameDir, out.getName() + ".tmp");
            if (tmp.exists()) tmp.delete();

            List<String> effectiveRoots = wholeProfile ? null : new ArrayList<>(roots);
            if (effectiveRoots != null) {
                for (String identityRoot : IDENTITY_ROOTS) {
                    if (new File(profile, identityRoot).exists() && !effectiveRoots.contains(identityRoot)) {
                        effectiveRoots.add(identityRoot);
                    }
                }
            }

            int count = writeZip(profile, effectiveRoots, tmp);
            if (count == 0) {
                tmp.delete();
                return new BackupResult(false, null, 0, wholeProfile, "No save files to back up");
            }

            File bak = new File(gameDir, out.getName() + ".bak");
            boolean hadPrev = out.exists();
            boolean movedToBak = false;
            if (hadPrev) {
                if (bak.exists()) bak.delete();
                movedToBak = out.renameTo(bak);
                if (!movedToBak) {
                    if (!FileUtils.copy(out, bak)) {
                        tmp.delete();
                        bak.delete();
                        return new BackupResult(false, null, count, wholeProfile, "Could not preserve previous backup");
                    }
                    if (!out.delete()) {
                        tmp.delete();
                        bak.delete();
                        return new BackupResult(false, null, count, wholeProfile, "Could not replace previous backup");
                    }
                    movedToBak = true;
                }
            }

            boolean replaced = tmp.renameTo(out);
            if (!replaced) {
                replaced = FileUtils.copy(tmp, out);
                if (replaced) tmp.delete();
            }

            if (!replaced || !out.isFile() || out.length() == 0) {
                out.delete();
                tmp.delete();
                if (movedToBak && bak.isFile()) {
                    if (!bak.renameTo(out)) {
                        if (FileUtils.copy(bak, out)) bak.delete();
                    }
                }
                return new BackupResult(false, null, count, wholeProfile, "Could not finish backup");
            }
            if (movedToBak && bak.exists()) bak.delete();

            return new BackupResult(true, out.getAbsolutePath(), count, wholeProfile, null);
        } catch (Exception e) {
            Log.e(TAG, "Backup failed", e);
            return new BackupResult(false, null, 0, false,
                    e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName());
        }
    }

    public static RestoreResult restoreLatest(Shortcut shortcut) {
        if (shortcut == null || shortcut.container == null) {
            return new RestoreResult(false, 0, "Invalid shortcut");
        }
        File archive = getLatestBackup(shortcut);
        if (archive == null) return new RestoreResult(false, 0, "No backup found");

        int containerId = shortcut.container.id;
        if (!ContainerSessionGate.edit(containerId)) {
            return new RestoreResult(false, 0, "Container is busy; close the running game before restoring saves");
        }

        try {
            File profile = profileDir(shortcut);
            if (!profile.exists() && !profile.mkdirs()) {
                return new RestoreResult(false, 0, "Could not create Wine profile");
            }
            File canonicalProfile = profile.getCanonicalFile();
            String base = canonicalProfile.getPath() + File.separator;
            int written = 0;

            try (ZipInputStream zis = new ZipInputStream(
                    new BufferedInputStream(new FileInputStream(archive)))) {
                ZipEntry entry;
                while ((entry = zis.getNextEntry()) != null) {
                    String rel = remapArchiveEntry(entry.getName());
                    if (rel == null || rel.isEmpty()) {
                        zis.closeEntry();
                        continue;
                    }

                    File out = new File(canonicalProfile, rel).getCanonicalFile();
                    if (!out.getPath().startsWith(base)) {
                        zis.closeEntry();
                        continue;
                    }

                    if (entry.isDirectory()) {
                        out.mkdirs();
                    } else {
                        if (isIdentityPath(rel) && out.isFile()) {
                            zis.closeEntry();
                            continue;
                        }
                        File parent = out.getParentFile();
                        if (parent != null) parent.mkdirs();
                        File tmpOut = new File(parent != null ? parent : canonicalProfile,
                                "." + out.getName() + "." + UUID.randomUUID().toString() + ".tmp");
                        try {
                            try (FileOutputStream fos = new FileOutputStream(tmpOut);
                                 BufferedOutputStream bos = new BufferedOutputStream(fos)) {
                                byte[] buffer = new byte[64 * 1024];
                                int read;
                                while ((read = zis.read(buffer)) != -1) bos.write(buffer, 0, read);
                                bos.flush();
                                try {
                                    fos.getFD().sync();
                                } catch (IOException ignored) {}
                            }
                            try {
                                Files.move(tmpOut.toPath(), out.toPath(),
                                        StandardCopyOption.REPLACE_EXISTING,
                                        StandardCopyOption.ATOMIC_MOVE);
                            } catch (IOException atomicEx) {
                                try {
                                    Files.move(tmpOut.toPath(), out.toPath(),
                                            StandardCopyOption.REPLACE_EXISTING);
                                } catch (IOException moveEx) {
                                    if (!tmpOut.renameTo(out)) {
                                        if (!(out.delete() && tmpOut.renameTo(out))) {
                                            throw moveEx;
                                        }
                                    }
                                }
                            }
                        } catch (IOException e) {
                            tmpOut.delete();
                            throw e;
                        }
                        written++;
                    }
                    zis.closeEntry();
                }
            }
            return new RestoreResult(true, written, null);
        } catch (Exception e) {
            Log.e(TAG, "Restore failed", e);
            return new RestoreResult(false, 0,
                    e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName());
        } finally {
            ContainerSessionGate.edited(containerId);
        }
    }

    private static File profileDir(Shortcut shortcut) {
        return new File(shortcut.container.getRootDir(), ".wine/drive_c/users/" + ImageFs.USER);
    }

    private static int writeZip(File profile, List<String> roots, File out) throws IOException {
        List<File> starts = new ArrayList<>();
        if (roots == null) {
            starts.add(profile);
        } else {
            File profileCanon = profile.getCanonicalFile();
            String base = profileCanon.getPath() + File.separator;
            for (String rel : roots) {
                File f = new File(profileCanon, rel).getCanonicalFile();
                if ((f.getPath().equals(profileCanon.getPath()) || f.getPath().startsWith(base))
                        && f.exists()) starts.add(f);
            }
        }

        int count = 0;
        Set<String> seen = new HashSet<>();
        try (ZipOutputStream zos = new ZipOutputStream(
                new BufferedOutputStream(new FileOutputStream(out)))) {
            ArrayDeque<File> stack = new ArrayDeque<>(starts);
            while (!stack.isEmpty()) {
                File f = stack.removeLast();
                if (!f.exists() || Files.isSymbolicLink(f.toPath())) continue;
                String rel = relative(profile, f);
                if (f.isDirectory()) {
                    if (isNoiseDir(rel)) continue;
                    File[] children = f.listFiles();
                    if (children != null) {
                        for (File child : children) stack.addLast(child);
                    }
                    continue;
                }
                if (isFrontendShortcut(rel)) continue;
                if (!seen.add(rel)) continue;

                zos.putNextEntry(new ZipEntry(rel));
                try (BufferedInputStream in = new BufferedInputStream(new FileInputStream(f))) {
                    byte[] buffer = new byte[64 * 1024];
                    int read;
                    while ((read = in.read(buffer)) != -1) zos.write(buffer, 0, read);
                }
                zos.closeEntry();
                count++;
            }
        }
        return count;
    }

    private static List<String> loadMap(Shortcut shortcut) {
        File mapFile = new File(getGameDir(shortcut), MAP_FILE);
        if (!mapFile.isFile()) return Collections.emptyList();
        try {
            JSONObject json = new JSONObject(FileUtils.readString(mapFile));
            JSONArray arr = json.optJSONArray("roots");
            if (arr == null) return Collections.emptyList();
            File profile = profileDir(shortcut);
            List<String> valid = new ArrayList<>();
            for (int i = 0; i < arr.length(); i++) {
                String rel = arr.optString(i, "");
                if (!rel.isEmpty() && new File(profile, rel).exists()) valid.add(rel);
            }
            return valid;
        } catch (Exception e) {
            return Collections.emptyList();
        }
    }

    private static void saveMap(Shortcut shortcut, List<String> roots) {
        try {
            File dir = getGameDir(shortcut);
            dir.mkdirs();
            JSONObject json = new JSONObject();
            json.put("game", shortcut.name);
            json.put("roots", new JSONArray(roots));
            json.put("updatedAt", System.currentTimeMillis());
            FileUtils.writeString(new File(dir, MAP_FILE), json.toString(2));
        } catch (Exception e) {
            Log.w(TAG, "Could not persist save map", e);
        }
    }

    private static List<String> discover(Shortcut shortcut) {
        File profile = profileDir(shortcut);
        if (!profile.isDirectory()) return Collections.emptyList();

        List<String> rawIds = new ArrayList<>();
        if (shortcut.name != null) rawIds.add(shortcut.name);
        String exe = shortcut.path != null ? shortcut.path.replace('\\', '/') : "";
        int slash = exe.lastIndexOf('/');
        if (slash >= 0) exe = exe.substring(slash + 1);
        int dot = exe.lastIndexOf('.');
        if (dot > 0) exe = exe.substring(0, dot);
        if (!exe.isEmpty()) rawIds.add(exe);
        if (shortcut.wmClass != null) rawIds.add(shortcut.wmClass);

        String steamAppId = shortcut.getExtra("steamAppId", "").trim();
        return discoverInProfile(profile, rawIds, steamAppId);
    }

    static List<String> discoverInProfile(File profile, List<String> rawIdentifiers, String steamAppId) {
        if (profile == null || !profile.isDirectory()) return Collections.emptyList();

        Map<String, Candidate> hits = new LinkedHashMap<>();
        if (steamAppId != null && steamAppId.matches("[1-9][0-9]*")) {
            for (String parentRel : STEAM_APPID_SAVE_PARENTS) {
                File appDir = new File(profile, parentRel + "/" + steamAppId);
                if (appDir.isDirectory()) {
                    String rel = relative(profile, appDir);
                    hits.put(rel, new Candidate(rel, 120));
                }
            }
        }

        List<String> identifiers = new ArrayList<>();
        if (rawIdentifiers != null) {
            for (String raw : rawIdentifiers) addIdentifier(identifiers, raw);
        }

        if (!identifiers.isEmpty()) {
            for (String root : SAVE_ROOTS) {
                File rootDir = new File(profile, root);
                File[] first = rootDir.listFiles();
                if (first == null) continue;
                for (File d1 : first) {
                    if (!d1.isDirectory()) continue;
                    scoreCandidate(profile, d1, identifiers, hits);
                    File[] second = d1.listFiles();
                    if (second != null) {
                        for (File d2 : second) {
                            if (d2.isDirectory()) scoreCandidate(profile, d2, identifiers, hits);
                        }
                    }
                }
            }
        }

        List<Candidate> ranked = new ArrayList<>(hits.values());
        if (ranked.isEmpty()) return Collections.emptyList();
        ranked.sort((a, b) -> Integer.compare(b.score, a.score));
        int topScore = ranked.get(0).score;
        List<String> kept = new ArrayList<>();
        for (Candidate candidate : ranked) {
            if (candidate.score < topScore) break;
            boolean nested = false;
            for (String parent : kept) {
                if (candidate.relPath.equals(parent) || candidate.relPath.startsWith(parent + "/")) {
                    nested = true;
                    break;
                }
            }
            if (!nested) {
                kept.add(candidate.relPath);
                if (topScore < 100) break;
            }
        }
        return kept;
    }

    private static void scoreCandidate(File profile, File dir, List<String> rawIds,
                                       Map<String, Candidate> out) {
        String candidateRaw = dir.getName();
        String candidateName = normalize(candidateRaw);
        if (candidateName.isEmpty()) return;
        int best = 0;
        for (String rawId : rawIds) best = Math.max(best, scoreRaw(rawId, candidateRaw));
        if (best < KEEP_THRESHOLD) return;

        String rel = relative(profile, dir);
        Candidate old = out.get(rel);
        if (old == null || best > old.score) out.put(rel, new Candidate(rel, best));
    }

    private static void addIdentifier(List<String> out, String raw) {
        if (raw == null) return;
        String trimmed = raw.trim();
        String n = normalize(trimmed);
        if (n.isEmpty() || GENERIC_TOKENS.contains(n)) return;
        boolean asciiOnly = n.matches("[\\p{ASCII}]+");
        if (asciiOnly && n.length() < 3) return;
        if (!asciiOnly && n.length() < 2) return;
        for (String existing : out) {
            if (normalize(existing).equals(n)) return;
        }
        out.add(trimmed);
    }

    private static String normalize(String value) {
        if (value == null) return "";
        String lower = value.toLowerCase(Locale.ROOT)
                .replace("®", "").replace("™", "").replace("©", "");
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < lower.length(); i++) {
            char c = lower.charAt(i);
            if (Character.isLetterOrDigit(c)) out.append(c);
        }
        return out.toString();
    }

    static int scoreRaw(String rawA, String rawB) {
        String a = normalize(rawA);
        String b = normalize(rawB);
        if (a.isEmpty() || b.isEmpty()) return 0;
        if (GENERIC_TOKENS.contains(a) || GENERIC_TOKENS.contains(b)) return 0;
        if (a.equals(b)) return 100;
        if (hasConflictingInstallmentNumber(rawA, rawB)) return 0;
        return scoreNormalized(a, b);
    }

    static int score(String a, String b) {
        if (a == null || b == null || a.isEmpty() || b.isEmpty()) return 0;
        if (GENERIC_TOKENS.contains(a) || GENERIC_TOKENS.contains(b)) return 0;
        if (a.equals(b)) return 100;
        if (hasConflictingInstallmentNumber(a, b)) return 0;
        return scoreNormalized(a, b);
    }

    private static int scoreNormalized(String a, String b) {
        int minLen = Math.min(a.length(), b.length());
        int maxLen = Math.max(a.length(), b.length());
        String shorter = a.length() <= b.length() ? a : b;
        boolean shorterAscii = shorter.matches("[\\p{ASCII}]+");
        double lenRatio = (double) minLen / maxLen;
        if (a.contains(b) || b.contains(a)) {
            if (shorterAscii) {
                if (minLen >= 5 && lenRatio >= 0.50) return 70;
            } else {
                if (minLen >= 3 && lenRatio >= 0.60) return 70;
            }
        }

        boolean bothAscii = a.matches("[\\p{ASCII}]+") && b.matches("[\\p{ASCII}]+");
        if (bothAscii && maxLen >= 7) {
            double ratio = 1.0 - (double) levenshtein(a, b) / maxLen;
            if (ratio >= 0.85) return 50;
        }
        return 0;
    }

    static boolean hasConflictingInstallmentNumber(String rawA, String rawB) {
        String numA = extractInstallmentNumber(rawA);
        String numB = extractInstallmentNumber(rawB);
        if (numA == null && numB == null) return false;
        if (numA != null && numB != null) return !numA.equals(numB);
        String present = numA != null ? numA : numB;
        return !"1".equals(present);
    }

    static String extractInstallmentNumber(String raw) {
        String direct = extractTrailingInstallment(raw);
        if (direct != null) return direct;
        if (raw == null) return null;
        java.util.regex.Matcher split = SUBTITLE_SPLIT_PATTERN.matcher(raw);
        if (split.find()) {
            String mainTitle = raw.substring(0, split.start()).trim();
            if (!mainTitle.isEmpty()) {
                return extractTrailingInstallment(mainTitle);
            }
        }
        return null;
    }

    private static String extractTrailingInstallment(String raw) {
        if (raw == null) return null;
        String cleaned = raw.trim()
                .replace("®", "").replace("™", "").replace("©", "");
        if (cleaned.isEmpty()) return null;
        cleaned = EDITION_SUFFIX_PATTERN.matcher(cleaned).replaceAll("").trim();
        if (cleaned.isEmpty()) return null;

        java.util.regex.Matcher roman = TRAILING_ROMAN_PATTERN.matcher(cleaned);
        if (roman.find()) {
            return romanToArabic(roman.group(1));
        }

        java.util.regex.Matcher cjkNum = TRAILING_CJK_NUM_PATTERN.matcher(cleaned);
        if (cjkNum.find()) {
            return cjkNumToArabic(cjkNum.group(1));
        }

        String norm = normalize(cleaned);
        java.util.regex.Matcher arabic = TRAILING_ARABIC_PATTERN.matcher(norm);
        if (arabic.find()) {
            try {
                return String.valueOf(Integer.parseInt(arabic.group(1)));
            } catch (NumberFormatException ignored) {
                return arabic.group(1);
            }
        }
        return null;
    }

    private static String romanToArabic(String roman) {
        switch (roman.toLowerCase(Locale.ROOT)) {
            case "ii": return "2";
            case "iii": return "3";
            case "iv": return "4";
            case "v": return "5";
            case "vi": return "6";
            case "vii": return "7";
            case "viii": return "8";
            case "ix": return "9";
            case "x": return "10";
            case "xi": return "11";
            case "xii": return "12";
            default: return null;
        }
    }

    private static String cjkNumToArabic(String ch) {
        switch (ch) {
            case "一": case "壹": return "1";
            case "二": case "贰": return "2";
            case "三": case "叁": return "3";
            case "四": case "肆": return "4";
            case "五": case "伍": return "5";
            case "六": case "陆": return "6";
            case "七": case "柒": return "7";
            case "八": case "捌": return "8";
            case "九": case "玖": return "9";
            case "十": case "拾": return "10";
            default: return null;
        }
    }

    private static int levenshtein(String a, String b) {
        int[] prev = new int[b.length() + 1];
        int[] cur = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) prev[j] = j;
        for (int i = 1; i <= a.length(); i++) {
            cur[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                int cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                cur[j] = Math.min(Math.min(cur[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost);
            }
            int[] tmp = prev;
            prev = cur;
            cur = tmp;
        }
        return prev[b.length()];
    }

    private static String relative(File profile, File f) {
        String base = profile.getAbsolutePath();
        String path = f.getAbsolutePath();
        if (path.equals(base)) return "";
        String rel = path.substring(Math.min(path.length(), base.length()));
        while (rel.startsWith(File.separator)) rel = rel.substring(1);
        return rel.replace(File.separatorChar, '/');
    }

    private static boolean isNoiseDir(String rel) {
        String p = rel.replace('\\', '/').toLowerCase(Locale.ROOT);
        return p.equals("appdata/local/temp")
                || p.startsWith("appdata/local/temp/")
                || p.equals("appdata/local/crashdumps")
                || p.startsWith("appdata/local/crashdumps/");
    }

    private static boolean isFrontendShortcut(String rel) {
        String p = rel.replace('\\', '/').toLowerCase(Locale.ROOT);
        if (!p.startsWith("desktop/")) return false;
        return p.endsWith(".lnk") || p.endsWith(".desktop") || p.endsWith(".url");
    }

    private static boolean isIdentityPath(String rel) {
        String p = rel.replace('\\', '/');
        for (String root : IDENTITY_ROOTS) {
            if (p.equalsIgnoreCase(root) || p.toLowerCase(Locale.ROOT)
                    .startsWith(root.toLowerCase(Locale.ROOT) + "/")) return true;
        }
        return false;
    }

    private static String remapArchiveEntry(String raw) {
        if (raw == null) return null;
        String p = raw.replace('\\', '/');
        while (p.startsWith("/")) p = p.substring(1);
        if (p.isEmpty()) return null;

        String lower = p.toLowerCase(Locale.ROOT);
        if (lower.startsWith("drive_c/users/")) {
            String[] parts = p.split("/", 4);
            if (parts.length < 4) return null;
            p = parts[3];
        }
        if (p.equals("..") || p.startsWith("../") || p.contains("/../")) return null;
        return p;
    }

    private static String sanitize(String name) {
        if (name == null) return "Game";
        String safe = name.replaceAll("[/\\\\:*?\"<>|]", "_").trim();
        return safe.isEmpty() ? "Game" : safe;
    }
}
