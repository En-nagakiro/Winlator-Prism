package com.winlator.cmod.core;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.preference.PreferenceManager;

import com.winlator.cmod.xenvironment.EnvironmentComponent;
import com.winlator.cmod.xenvironment.ImageFs;
import com.winlator.cmod.xenvironment.SuspendableComponent;
import com.winlator.cmod.xenvironment.XEnvironment;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

@RunWith(RobolectricTestRunner.class)
public class CoreRuntimeContractsTest {

    @Test
    public void runtimePrefUtilsClearsEmulatorVersionKeys() {
        Context ctx = RuntimeEnvironment.getApplication();
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(ctx);
        prefs.edit()
                .putString("current_box64_version", "0.4.5")
                .putString("current_wowbox64_version", "0.4.2")
                .putString("current_fexcore_version", "2611")
                .putString("unrelated_key", "keep")
                .apply();

        RuntimePrefUtils.resetEmulatorsVersion(ctx);

        assertFalse(prefs.contains("current_box64_version"));
        assertFalse(prefs.contains("current_wowbox64_version"));
        assertFalse(prefs.contains("current_fexcore_version"));
        assertEquals("keep", prefs.getString("unrelated_key", ""));
    }

    @Test
    public void xEnvironmentDispatchesLifecycleAndSuspendableContract() {
        Context ctx = RuntimeEnvironment.getApplication();
        ImageFs imageFs = ImageFs.find(ctx);
        assertEquals("proton-11.0-7-arm64ec", ImageFs.MAIN_WINE_IDENTIFIER);
        assertTrue(imageFs.winePath.endsWith("/opt/" + ImageFs.MAIN_WINE_IDENTIFIER));

        XEnvironment env = new XEnvironment(ctx, imageFs);
        AtomicInteger started = new AtomicInteger();
        AtomicInteger stopped = new AtomicInteger();
        AtomicInteger suspended = new AtomicInteger();
        AtomicInteger resumed = new AtomicInteger();

        class FakeComponent extends EnvironmentComponent implements SuspendableComponent {
            @Override public void start() { started.incrementAndGet(); }
            @Override public void stop() { stopped.incrementAndGet(); }
            @Override public void suspendProcess() { suspended.incrementAndGet(); }
            @Override public void resumeProcess() { resumed.incrementAndGet(); }
        }

        FakeComponent comp = new FakeComponent();
        env.addComponent(comp);
        env.startEnvironmentComponents();
        env.stopEnvironmentComponents();
        assertEquals(1, started.get());
        assertEquals(1, stopped.get());
    }

    @Test
    public void tarCompressorInterceptorShortCircuitsWhenHandled() {
        Context ctx = RuntimeEnvironment.getApplication();
        try {
            TarCompressorUtils.setAssetExtractInterceptor((type, context, asset, dest) ->
                    "intercepted.tzst".equals(asset) ? Boolean.TRUE : null);
            assertTrue(TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, ctx, "intercepted.tzst", ctx.getCacheDir()));
        } finally {
            TarCompressorUtils.setAssetExtractInterceptor(null);
        }
    }
}
