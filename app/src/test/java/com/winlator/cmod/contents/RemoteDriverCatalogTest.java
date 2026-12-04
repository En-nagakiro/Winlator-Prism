package com.winlator.cmod.contents;

import android.content.Context;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
public class RemoteDriverCatalogTest {
    private Context context;

    @Before public void setUp() {
        context = RuntimeEnvironment.getApplication();
        RemoteDriverCatalog.clearCache(context);
    }

    @After public void tearDown() {
        RemoteDriverCatalog.clearCache(context);
    }

    @Test public void parallelFetchCachesWithTtlAndFallsBackToStaleOnNetworkFailure() {
        AtomicInteger calls = new AtomicInteger(0);
        String fakeReleaseJson = "[{\"name\":\"Turnip v26.0.0\",\"assets\":[{\"name\":\"turnip.zip\",\"browser_download_url\":\"https://example.com/turnip.zip\"}]}]";

        long t0 = 1_000_000L;
        List<RemoteDriverCatalog.Entry> first = RemoteDriverCatalog.load(context, t0, url -> {
            calls.incrementAndGet();
            return fakeReleaseJson;
        });
        assertFalse(first.isEmpty());
        assertEquals("Turnip v26.0.0", first.get(0).name);
        int initialCalls = calls.get();
        assertTrue(initialCalls >= 1);

        // Cached read without network returns immediately.
        List<RemoteDriverCatalog.Entry> cachedInstant = RemoteDriverCatalog.loadCached(context);
        assertEquals(first.size(), cachedInstant.size());

        // Within TTL, load() hits memory cache without issuing new fetches.
        List<RemoteDriverCatalog.Entry> withinTtl = RemoteDriverCatalog.load(context, t0 + 60_000L, url -> {
            calls.incrementAndGet();
            return fakeReleaseJson;
        });
        assertEquals(first.size(), withinTtl.size());
        assertEquals(initialCalls, calls.get());

        // After TTL expires, if network fails, stale cache is preserved cleanly.
        List<RemoteDriverCatalog.Entry> staleFallback = RemoteDriverCatalog.load(
                context, t0 + RemoteDriverCatalog.CACHE_TTL_MS + 1_000L, url -> {
                    calls.incrementAndGet();
                    throw new java.io.IOException("Offline");
                });
        assertEquals(first.size(), staleFallback.size());
        assertTrue(calls.get() > initialCalls);

        // Rate-limit JSON object or HTML error page must NOT wipe stale cache with an empty list.
        List<RemoteDriverCatalog.Entry> rateLimited = RemoteDriverCatalog.load(
                context, t0 + RemoteDriverCatalog.CACHE_TTL_MS + 2_000L, url -> "{\"message\":\"API rate limit exceeded\"}");
        assertEquals(first.size(), rateLimited.size());
        assertEquals("Turnip v26.0.0", rateLimited.get(0).name);

        // Partial repo failure preserves stale entries from the failed repo while refreshing succeeded repos.
        List<com.winlator.cmod.contentdialog.DriverRepo> repos =
                com.winlator.cmod.contentdialog.RepositoryManagerDialog.loadDriverRepos(context, 0);
        if (repos.size() >= 2) {
            String firstUrl = repos.get(0).apiUrl;
            String updatedJson = "[{\"name\":\"Turnip v27.0.0\",\"assets\":[{\"name\":\"turnip27.zip\",\"browser_download_url\":\"https://example.com/turnip27.zip\"}]}]";
            List<RemoteDriverCatalog.Entry> partial = RemoteDriverCatalog.load(
                    context, t0 + RemoteDriverCatalog.CACHE_TTL_MS + 3_000L,
                    url -> firstUrl.equals(url) ? updatedJson : null);
            assertEquals(first.size(), partial.size());
            boolean hasUpdated = false;
            boolean hasPreservedStale = false;
            for (RemoteDriverCatalog.Entry entry : partial) {
                if ("Turnip v27.0.0".equals(entry.name)) hasUpdated = true;
                if ("Turnip v26.0.0".equals(entry.name)) hasPreservedStale = true;
            }
            assertTrue("Succeeded repo should refresh", hasUpdated);
            assertTrue("Failed repo should retain stale entries", hasPreservedStale);
        }
    }

    @Test public void parsesOnlineFreedrenoReleasesAndDisplayNames() {
        ContentsManager manager = new ContentsManager(context);
        String json = "["
                + "{\"tag_name\":\"freedreno-dri3-dfa64af-10-1\",\"name\":\"Mesa 26.3.0 DRI3\",\"draft\":false,"
                + "\"assets\":[{\"name\":\"Freedreno-DRI3-dfa64af.zip\","
                + "\"browser_download_url\":\"https://github.com/StevenMXZ/Freedreno/releases/download/freedreno-dri3-dfa64af-10-1/Freedreno-DRI3-dfa64af.zip\"}]},"
                + "{\"tag_name\":\"freedreno-dri3-aaaa111-11-0\",\"name\":\"Draft Build\",\"draft\":true,"
                + "\"assets\":[{\"name\":\"Freedreno-DRI3-aaaa111.zip\","
                + "\"browser_download_url\":\"https://github.com/StevenMXZ/Freedreno/releases/download/freedreno-dri3-aaaa111-11-0/Freedreno-DRI3-aaaa111.zip\"}]}"
                + "]";
        manager.setFreedrenoReleases(json);
        List<ContentProfile> profiles = manager.getProfiles(ContentProfile.ContentType.CONTENT_TYPE_FREEDRENO);
        assertEquals(1, profiles.size());
        ContentProfile p = profiles.get(0);
        assertEquals("Freedreno_DRI3-10.1", p.verName);
        assertEquals(1, p.verCode);
        assertEquals("Mesa 26.3.0 DRI3", manager.getFreedrenoDisplayName(p));
    }
}
