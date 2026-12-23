package com.winlator.cmod;

import android.app.Application;
import android.content.res.Configuration;
import android.os.Environment;
import android.os.LocaleList;
import androidx.appcompat.app.AppCompatDelegate;
import com.winlator.cmod.contents.D7VKManager;
import com.winlator.cmod.core.GitHubMirrorManager;
import com.winlator.cmod.core.PrismPaths;
import com.winlator.cmod.core.ProcessHelper;
import com.winlator.cmod.core.TarCompressorUtils;
import com.winlator.cmod.ui.UiStrings;

public final class WinlatorApplication extends Application {
    private LocaleList locales;
    @Override
    public void onCreate() {
        super.onCreate();
        // App themes are resolved by WinlatorThemeType. Keep AppCompat in follow-system
        // mode so the "auto" theme can actually observe the device's light/dark setting.
        AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM);
        ProcessHelper.initNativeLibDir(getApplicationInfo().nativeLibraryDir);
        PrismPaths.setExternalStorageRoot(Environment.getExternalStorageDirectory().getPath());
        TarCompressorUtils.setAssetExtractInterceptor((type, ctx, assetFile, destination) -> {
            if (type == TarCompressorUtils.Type.ZSTD && D7VKManager.isD7VKAssetRequest(assetFile)) {
                return D7VKManager.applyInstalled(ctx, D7VKManager.selectionFromAssetRequest(assetFile), destination);
            }
            return null;
        });
        GitHubMirrorManager.init(this);
        UiStrings.install(this);
        com.winlator.cmod.ui.PrismDisplayRefreshHelper.installForUiActivities(this);
        com.winlator.cmod.inputcontrols.ExternalController.initializeBlockedDevices(this);
        locales = getResources().getConfiguration().getLocales();
    }

    @Override
    public void onConfigurationChanged(Configuration configuration) {
        super.onConfigurationChanged(configuration);
        if (!configuration.getLocales().equals(locales)) {
            locales = configuration.getLocales();
            UiStrings.invalidate();
        }
    }
}
