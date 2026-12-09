package com.winlator.cmod.contents;

import android.content.Context;
import android.net.Uri;
import android.util.Log;

import androidx.preference.PreferenceManager;

import com.winlator.cmod.core.config.DriverRepo;
import com.winlator.cmod.core.config.DriverRepoConfig;
import com.winlator.cmod.core.FileUtils;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

public final class RemoteDriverCatalog {
    private static final String TAG = "RemoteDriverCatalog";
    private static final String DISK_CACHE_NAME = "prism-remote-driver-catalog.json";
    static final long CACHE_TTL_MS = 10L * 60L * 1000L;
    private static final long CONNECT_TIMEOUT_SECONDS = 3L;
    private static final long READ_TIMEOUT_SECONDS = 4L;
    private static final long CALL_TIMEOUT_SECONDS = 5L;

    private static final Object CACHE_LOCK = new Object();
    private static volatile String cachedFingerprint = "";
    private static volatile long cachedTimestampMs = 0L;
    private static volatile List<Entry> cachedEntries = Collections.emptyList();

    private static final OkHttpClient API_CLIENT = new OkHttpClient.Builder()
            .connectTimeout(CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .readTimeout(READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .callTimeout(CALL_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .followRedirects(true)
            .build();

    interface RepoFetcher {
        String fetchJson(String apiUrl) throws Exception;
    }

    private RemoteDriverCatalog() {}

    public static final class Entry {
        public final String repository;
        public final String name;
        public final String url;

        public Entry(String repository, String name, String url) {
            this.repository = repository;
            this.name = name;
            this.url = url;
        }
    }

    public static DriverRepo getStevenMxzRepo() {
        List<com.winlator.cmod.core.DriverRepoConfig> defaults =
                com.winlator.cmod.core.PrismHardwareTuning.getDefaultDriverRepos(null);
        for (com.winlator.cmod.core.DriverRepoConfig cfg : defaults) {
            if (cfg.getId().contains("StevenMXZ") || cfg.getApiUrl().contains("StevenMXZ")) {
                return new DriverRepo(cfg.getName(), cfg.getApiUrl());
            }
        }
        return DriverRepoConfig.getStevenMxzRepo();
    }

    public static List<DriverRepo> loadDriverRepos(Context context, int limit) {
        String json = PreferenceManager.getDefaultSharedPreferences(context)
                .getString(DriverRepoConfig.PREF_CUSTOM_DRIVER_REPOS, "");
        List<DriverRepo> defaultRepos = null;
        if (json == null || json.isEmpty()) {
            List<com.winlator.cmod.core.DriverRepoConfig> configured =
                    com.winlator.cmod.core.PrismHardwareTuning.getDefaultDriverRepos(context);
            if (!configured.isEmpty()) {
                defaultRepos = new ArrayList<>(configured.size());
                for (com.winlator.cmod.core.DriverRepoConfig cfg : configured) {
                    defaultRepos.add(new DriverRepo(cfg.getName(), cfg.getApiUrl()));
                }
            }
        }
        return DriverRepoConfig.parseDriverReposJson(json, limit, defaultRepos);
    }

    public static List<Entry> loadCached(Context context) {
        if (context == null) return Collections.emptyList();
        List<DriverRepo> repos = loadDriverRepos(context, 0);
        String fingerprint = buildFingerprint(repos);
        synchronized (CACHE_LOCK) {
            if (fingerprint.equals(cachedFingerprint) && !cachedEntries.isEmpty()) {
                return new ArrayList<>(cachedEntries);
            }
        }
        CachedSnapshot disk = readDiskCache(context, fingerprint);
        if (disk != null) {
            synchronized (CACHE_LOCK) {
                cachedFingerprint = fingerprint;
                cachedTimestampMs = disk.timestampMs;
                cachedEntries = disk.entries;
            }
            return new ArrayList<>(disk.entries);
        }
        return Collections.emptyList();
    }

    public static List<Entry> load(Context context) {
        return load(context, System.currentTimeMillis(), RemoteDriverCatalog::fetchApiJson);
    }

    static List<Entry> load(Context context, long nowMs, RepoFetcher fetcher) {
        if (context == null) return Collections.emptyList();
        List<DriverRepo> repos = loadDriverRepos(context, 0);
        String fingerprint = buildFingerprint(repos);

        List<Entry> staleFallback = Collections.emptyList();
        synchronized (CACHE_LOCK) {
            if (fingerprint.equals(cachedFingerprint) && !cachedEntries.isEmpty()) {
                if (nowMs - cachedTimestampMs < CACHE_TTL_MS) {
                    return new ArrayList<>(cachedEntries);
                }
                staleFallback = new ArrayList<>(cachedEntries);
            }
        }

        if (staleFallback.isEmpty()) {
            CachedSnapshot disk = readDiskCache(context, fingerprint);
            if (disk != null) {
                synchronized (CACHE_LOCK) {
                    cachedFingerprint = fingerprint;
                    cachedTimestampMs = disk.timestampMs;
                    cachedEntries = disk.entries;
                }
                if (nowMs - disk.timestampMs < CACHE_TTL_MS) {
                    return new ArrayList<>(disk.entries);
                }
                staleFallback = new ArrayList<>(disk.entries);
            }
        }

        List<DriverRepo> activeRepos = new ArrayList<>();
        for (DriverRepo repo : repos) {
            if (repo != null && repo.apiUrl != null && !repo.apiUrl.isEmpty()) {
                activeRepos.add(repo);
            }
        }
        if (activeRepos.isEmpty()) {
            return Collections.emptyList();
        }

        FetchOutcome outcome = fetchAllParallel(activeRepos, staleFallback, fetcher);
        if (!outcome.anySucceeded && !staleFallback.isEmpty()) {
            return staleFallback;
        }

        List<Entry> immutable = Collections.unmodifiableList(new ArrayList<>(outcome.entries));
        if (outcome.anySucceeded && (!immutable.isEmpty() || staleFallback.isEmpty())) {
            synchronized (CACHE_LOCK) {
                cachedFingerprint = fingerprint;
                cachedTimestampMs = nowMs;
                cachedEntries = immutable;
            }
            writeDiskCache(context, fingerprint, nowMs, immutable);
        }
        return new ArrayList<>(immutable);
    }

    static void clearCache(Context context) {
        synchronized (CACHE_LOCK) {
            cachedFingerprint = "";
            cachedTimestampMs = 0L;
            cachedEntries = Collections.emptyList();
        }
        if (context != null) {
            File file = new File(context.getCacheDir(), DISK_CACHE_NAME);
            if (file.exists()) file.delete();
        }
    }

    private static String fetchApiJson(String apiUrl) throws Exception {
        // GitHubMirrorManager intentionally skips api.github.com; keep direct fetch bounded by short timeouts.
        Request request = new Request.Builder()
                .url(apiUrl)
                .header("User-Agent", "Winlator-Prism/5.0")
                .build();
        try (Response response = API_CLIENT.newCall(request).execute()) {
            if (!response.isSuccessful() || response.body() == null) return null;
            return response.body().string();
        }
    }

    private static final class RepoResult {
        final boolean succeeded;
        final List<Entry> entries;

        RepoResult(boolean succeeded, List<Entry> entries) {
            this.succeeded = succeeded;
            this.entries = entries;
        }
    }

    private static final class FetchOutcome {
        final boolean anySucceeded;
        final List<Entry> entries;

        FetchOutcome(boolean anySucceeded, List<Entry> entries) {
            this.anySucceeded = anySucceeded;
            this.entries = entries;
        }
    }

    private static FetchOutcome fetchAllParallel(
            List<DriverRepo> repos,
            List<Entry> staleFallback,
            RepoFetcher fetcher
    ) {
        int threads = Math.max(1, Math.min(4, repos.size()));
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        ArrayList<Future<RepoResult>> futures = new ArrayList<>(repos.size());
        long deadlineNs = System.nanoTime() + TimeUnit.SECONDS.toNanos(CALL_TIMEOUT_SECONDS + 2L);
        try {
            for (DriverRepo repo : repos) {
                Callable<RepoResult> task = () -> {
                    try {
                        String json = fetcher.fetchJson(repo.apiUrl);
                        if (json == null || json.isEmpty()) {
                            return new RepoResult(false, Collections.emptyList());
                        }
                        return new RepoResult(true, parseReleaseEntriesStrict(repo.name, json));
                    } catch (Exception e) {
                        Log.w(TAG, "Driver repo fetch failed (" + repo.name + "): " + e.getMessage());
                        return new RepoResult(false, Collections.emptyList());
                    }
                };
                futures.add(pool.submit(task));
            }

            ArrayList<Entry> aggregated = new ArrayList<>();
            boolean anySucceeded = false;
            for (int i = 0; i < futures.size(); i++) {
                DriverRepo repo = repos.get(i);
                Future<RepoResult> future = futures.get(i);
                boolean repoSucceeded = false;
                try {
                    long remainingNs = Math.max(1L, deadlineNs - System.nanoTime());
                    RepoResult repoResult = future.get(remainingNs, TimeUnit.NANOSECONDS);
                    if (repoResult != null && repoResult.succeeded) {
                        repoSucceeded = true;
                        anySucceeded = true;
                        aggregated.addAll(repoResult.entries);
                    }
                } catch (Exception ignored) {
                    future.cancel(true);
                }
                if (!repoSucceeded && staleFallback != null && !staleFallback.isEmpty()) {
                    for (Entry stale : staleFallback) {
                        if (repo.name != null && repo.name.equals(stale.repository)) {
                            aggregated.add(stale);
                        }
                    }
                }
            }
            return new FetchOutcome(anySucceeded, aggregated);
        } finally {
            pool.shutdownNow();
        }
    }

    static List<Entry> parseReleaseEntries(String repoName, String json) {
        try {
            return parseReleaseEntriesStrict(repoName, json);
        } catch (Exception ignored) {
            return new ArrayList<>();
        }
    }

    private static List<Entry> parseReleaseEntriesStrict(String repoName, String json) throws org.json.JSONException {
        ArrayList<Entry> result = new ArrayList<>();
        JSONArray releases = new JSONArray(json);
        int accepted = 0;
        for (int i = 0; i < releases.length() && accepted < 40; i++) {
            JSONObject release = releases.optJSONObject(i);
            if (release == null) continue;
            JSONArray assets = release.optJSONArray("assets");
            if (assets == null) continue;

            String releaseName = release.optString("name", release.optString("tag_name", "")).trim();
            ArrayList<JSONObject> zipAssets = new ArrayList<>();
            for (int j = 0; j < assets.length(); j++) {
                JSONObject asset = assets.optJSONObject(j);
                if (asset == null) continue;
                String url = asset.optString("browser_download_url", "");
                String assetName = asset.optString("name", "");
                if (!url.isEmpty() && assetName.toLowerCase(Locale.ENGLISH).endsWith(".zip")) {
                    zipAssets.add(asset);
                }
            }

            for (JSONObject asset : zipAssets) {
                if (accepted >= 40) break;
                String url = asset.optString("browser_download_url", "");
                String assetName = asset.optString("name", "");
                String assetLabel = assetName.replaceFirst("(?i)\\.zip$", "").trim();

                String name;
                if (zipAssets.size() > 1) {
                    name = assetLabel.isEmpty() ? releaseName : assetLabel;
                } else {
                    name = releaseName.isEmpty() ? assetLabel : releaseName;
                }
                if (name.isEmpty()) continue;

                result.add(new Entry(repoName, name, url));
                accepted++;
            }
        }
        return result;
    }

    private static String buildFingerprint(List<DriverRepo> repos) {
        StringBuilder sb = new StringBuilder();
        for (DriverRepo repo : repos) {
            if (repo == null) continue;
            sb.append(repo.name == null ? "" : repo.name)
              .append('|')
              .append(repo.apiUrl == null ? "" : repo.apiUrl)
              .append('\n');
        }
        return sb.toString();
    }

    private static final class CachedSnapshot {
        final long timestampMs;
        final List<Entry> entries;

        CachedSnapshot(long timestampMs, List<Entry> entries) {
            this.timestampMs = timestampMs;
            this.entries = entries;
        }
    }

    private static CachedSnapshot readDiskCache(Context context, String expectedFingerprint) {
        try {
            File file = new File(context.getCacheDir(), DISK_CACHE_NAME);
            if (!file.isFile()) return null;
            String raw = FileUtils.readString(file);
            if (raw == null || raw.isEmpty()) return null;
            JSONObject obj = new JSONObject(raw);
            if (!expectedFingerprint.equals(obj.optString("fingerprint", ""))) return null;
            long ts = obj.optLong("timestamp", 0L);
            JSONArray arr = obj.optJSONArray("entries");
            if (arr == null) return null;
            ArrayList<Entry> list = new ArrayList<>(arr.length());
            for (int i = 0; i < arr.length(); i++) {
                JSONObject item = arr.optJSONObject(i);
                if (item == null) continue;
                String name = item.optString("name", "");
                String url = item.optString("url", "");
                if (name.isEmpty() || url.isEmpty()) continue;
                list.add(new Entry(item.optString("repository", ""), name, url));
            }
            return new CachedSnapshot(ts, Collections.unmodifiableList(list));
        } catch (Exception ignored) {
            return null;
        }
    }

    private static void writeDiskCache(Context context, String fingerprint, long timestampMs, List<Entry> entries) {
        try {
            JSONArray arr = new JSONArray();
            for (Entry entry : entries) {
                JSONObject item = new JSONObject();
                item.put("repository", entry.repository);
                item.put("name", entry.name);
                item.put("url", entry.url);
                arr.put(item);
            }
            JSONObject obj = new JSONObject();
            obj.put("fingerprint", fingerprint);
            obj.put("timestamp", timestampMs);
            obj.put("entries", arr);
            File file = new File(context.getCacheDir(), DISK_CACHE_NAME);
            FileUtils.writeString(file, obj.toString());
        } catch (Exception ignored) {
        }
    }

    public static String install(Context context, String url) {
        File archive = new File(context.getCacheDir(), "winz-driver-" + System.nanoTime() + ".zip");
        try (Response response = com.winlator.cmod.core.GitHubMirrorManager.executeWithFallback(new OkHttpClient(), url)) {
            if (!response.isSuccessful() || response.body() == null) return "";
            try (InputStream input = response.body().byteStream(); FileOutputStream output = new FileOutputStream(archive)) {
                byte[] buffer = new byte[64 * 1024];
                int read;
                while ((read = input.read(buffer)) != -1) output.write(buffer, 0, read);
            }
            return new AdrenotoolsManager(context).installDriver(Uri.fromFile(archive));
        } catch (Exception ignored) {
            return "";
        } finally {
            archive.delete();
        }
    }
}
