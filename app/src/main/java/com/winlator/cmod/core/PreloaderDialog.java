package com.winlator.cmod.core;

import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.os.Build;
import android.os.Environment;
import android.text.TextUtils;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

import com.google.android.material.progressindicator.LinearProgressIndicator;
import com.winlator.cmod.R;
import com.winlator.cmod.container.Container;
import com.winlator.cmod.container.ContainerManager;
import com.winlator.cmod.ui.library.LibraryImageCache;
import com.winlator.cmod.ui.library.PrismOfficialArtworkFetcher;
import com.winlator.cmod.ui.theme.WinlatorLegacyTheme;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class PreloaderDialog {
    public static final int STAGE_PREPARE_ENV = com.winlator.cmod.ui.PrismLaunchStages.STAGE_PREPARE_ENV;
    public static final int STAGE_LOAD_DRIVER = com.winlator.cmod.ui.PrismLaunchStages.STAGE_LOAD_DRIVER;
    public static final int STAGE_START_WINDOW = com.winlator.cmod.ui.PrismLaunchStages.STAGE_START_WINDOW;

    private static final String TAG = "PreloaderDialog";
    private static final String THEGAMESDB_SEARCH = "https://thegamesdb.net/search.php?name=%s&platform_id%%5B%%5D=1";
    private static final String THEGAMESDB_CDN = "https://cdn.thegamesdb.net/images/original/";
    private static final Pattern THEGAMESDB_ANCHOR_PATTERN = Pattern.compile(
            "<a\\b[^>]*href=[\"'][^\"']*game\\.php\\?id=(\\d+)[^\"']*[\"'][^>]*>(.*?)</a>",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL
    );
    private static final Pattern THEGAMESDB_ATTR_TITLE_PATTERN = Pattern.compile(
            "(?:alt|title)=[\"']([^\"']+)[\"']",
            Pattern.CASE_INSENSITIVE
    );
    private static final ExecutorService ARTWORK_EXECUTOR = Executors.newSingleThreadExecutor();

    private final Activity activity;
    private Dialog dialog;
    private Runnable launchCancel;
    private com.winlator.cmod.ui.PrismLaunchCurtainController launchCurtainController;
    private View launchCurtainView;
    private volatile int currentLaunchStage = STAGE_PREPARE_ENV;
    private volatile String launchDiagnosticSummary = "";
    private volatile boolean launchNonSystemRendererDriver = false;

    public void setLaunchCancel(Runnable action) { launchCancel = action; }

    public void setLaunchDiagnosticContext(String summary, boolean nonSystemRendererDriver) {
        this.launchDiagnosticSummary = summary != null ? summary : "";
        this.launchNonSystemRendererDriver = nonSystemRendererDriver;
        if (activity.isFinishing() || activity.isDestroyed()) return;
        activity.runOnUiThread(() -> {
            if (launchCurtainController != null) {
                launchCurtainController.setDiagnosticContext(
                        launchDiagnosticSummary,
                        launchNonSystemRendererDriver
                );
            }
        });
    }
    private Bitmap artworkBitmap;
    private volatile String theGamesDbRequestKey;

    public void setStage(int stage) {
        final int clamped = com.winlator.cmod.ui.PrismLaunchStages.clamp(stage);
        currentLaunchStage = Math.max(currentLaunchStage, clamped);
        if (activity.isFinishing() || activity.isDestroyed()) return;
        activity.runOnUiThread(() -> {
            if (launchCurtainController != null) {
                launchCurtainController.setStage(clamped);
            }
        });
    }

    public PreloaderDialog(Activity activity) {
        this.activity = activity;
    }

    private void create() {
        if (dialog != null) return;
        dialog = new Dialog(activity, android.R.style.Theme_Translucent_NoTitleBar_Fullscreen);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        if (dialog.getWindow() != null) dialog.getWindow().setWindowAnimations(R.style.WinZDialogAnimation);
        dialog.setCancelable(false);
        dialog.setCanceledOnTouchOutside(false);
        dialog.setContentView(R.layout.preloader_dialog);

        Window window = dialog.getWindow();
        if (window != null) {
            window.clearFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE);
            window.clearFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
        }
    }

    public synchronized void show(int textResId) {
        if (activity.isFinishing() || activity.isDestroyed()) return;
        if (isShowing()) return;
        int preservedStage = currentLaunchStage;
        close();
        if (textResId == R.string.starting_up) {
            currentLaunchStage = preservedStage;
        }
        if (dialog == null) create();

        if (textResId == R.string.starting_up) {
            configureLaunchScreen(textResId);
        } else {
            configureStandardPreloader(textResId);
        }

        dialog.setCancelable(textResId == R.string.starting_up && launchCancel != null);
        dialog.setOnCancelListener(d -> { if (launchCancel != null) launchCancel.run(); });
        dialog.show();
        Window window = dialog.getWindow();
        if (window != null) {
            window.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT);
            applyImmersiveFullscreen(window);
        }
    }

    private void applyImmersiveFullscreen(Window window) {
        if (window == null) return;

        WindowCompat.setDecorFitsSystemWindows(window, false);
        WindowInsetsControllerCompat insetsController =
                new WindowInsetsControllerCompat(window, window.getDecorView());
        insetsController.hide(WindowInsetsCompat.Type.systemBars());
        insetsController.setSystemBarsBehavior(
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);

        window.setStatusBarColor(Color.TRANSPARENT);
        window.setNavigationBarColor(Color.TRANSPARENT);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.setNavigationBarContrastEnforced(false);
            window.setStatusBarContrastEnforced(false);
        }

        WindowManager.LayoutParams attrs = window.getAttributes();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            attrs.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            window.setAttributes(attrs);
        }

        window.getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                        | View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
    }

    private void configureLaunchScreen(int textResId) {
        View root = dialog.findViewById(R.id.PreloaderRoot);
        View launchScrim = dialog.findViewById(R.id.LaunchScrim);
        View launchInfo = dialog.findViewById(R.id.LaunchInfo);
        View loadingPanel = dialog.findViewById(R.id.LoadingPanel);
        ImageView artworkView = dialog.findViewById(R.id.LaunchArtwork);
        TextView launchTitle = dialog.findViewById(R.id.LaunchTitle);
        TextView launchStatus = dialog.findViewById(R.id.LaunchStatus);
        LinearProgressIndicator launchProgress = dialog.findViewById(R.id.LaunchProgress);

        detachLaunchCurtain();
        releaseArtwork();
        String launchTitleText = resolveLaunchTitle();
        File userArtwork = getLaunchUserArtworkFile();
        boolean hasUserArtwork = isUsableImageFile(userArtwork);
        File banner = getLaunchBannerFile();
        boolean hasBanner = isUsableImageFile(banner);
        File artwork = hasUserArtwork ? userArtwork
                : hasBanner ? banner : getLaunchCoverFile();
        if (isUsableImageFile(artwork)) artworkBitmap = decodeArtwork(artwork);

        // Prefer Lifecycle-bound Compose Launch Curtain with real 3-stage progress pills.
        com.winlator.cmod.ui.PrismLaunchCurtainController controller =
                new com.winlator.cmod.ui.PrismLaunchCurtainController(
                        launchTitleText,
                        currentLaunchStage,
                        artworkBitmap,
                        launchCancel != null,
                        launchDiagnosticSummary,
                        launchNonSystemRendererDriver,
                        isGameShortcutLaunch()
                );
        View curtain = com.winlator.cmod.ui.PrismLaunchCurtainHost.createView(
                activity,
                controller,
                launchCancel,
                dialog,
                root,
                () -> !ProcessHelper.listRunningWineProcesses().isEmpty()
        );
        if (curtain != null && root instanceof FrameLayout) {
            root.setBackgroundColor(Color.TRANSPARENT);
            loadingPanel.setVisibility(View.GONE);
            launchInfo.setVisibility(View.GONE);
            launchProgress.setVisibility(View.GONE);
            artworkView.setImageDrawable(null);
            artworkView.setVisibility(View.GONE);
            launchScrim.setVisibility(View.GONE);

            launchCurtainController = controller;
            launchCurtainView = curtain;
            ((FrameLayout) root).addView(
                    curtain,
                    new FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                    )
            );
            if (!hasUserArtwork && !hasBanner && banner != null) {
                requestTheGamesDbBanner(launchTitleText, banner);
            }
            return;
        }

        // Defensive fallback if host Activity is not a LifecycleOwner/SavedStateRegistryOwner.
        root.setBackgroundColor(WinlatorLegacyTheme.background(activity));
        loadingPanel.setVisibility(View.GONE);
        launchInfo.setVisibility(View.VISIBLE);
        launchProgress.setVisibility(View.VISIBLE);
        launchProgress.setIndicatorColor(WinlatorLegacyTheme.primary(activity));
        launchProgress.setTrackColor(withAlpha(WinlatorLegacyTheme.primary(activity), 0x35));
        launchTitle.setText(launchTitleText);
        launchStatus.setText(textResId);

        boolean hasArtwork = artworkBitmap != null;
        if (hasArtwork) {
            artworkView.setImageBitmap(artworkBitmap);
            artworkView.setVisibility(View.VISIBLE);
        } else {
            artworkView.setImageDrawable(null);
            artworkView.setVisibility(View.GONE);
        }
        launchScrim.setVisibility(hasArtwork ? View.VISIBLE : View.GONE);
        applyLaunchTextColors(hasArtwork);

        if (!hasUserArtwork && !hasBanner && banner != null) {
            requestTheGamesDbBanner(launchTitleText, banner);
        }
    }

    private void detachLaunchCurtain() {
        if (launchCurtainController != null) {
            launchCurtainController.setArtwork(null);
            launchCurtainController = null;
        }
        if (launchCurtainView != null) {
            ViewGroup parent = (ViewGroup) launchCurtainView.getParent();
            if (parent != null) parent.removeView(launchCurtainView);
            launchCurtainView = null;
        }
    }

    private int withAlpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | ((alpha & 0xFF) << 24);
    }

    private void applyLaunchTextColors(boolean overArtwork) {
        if (dialog == null) return;
        TextView launchTitle = dialog.findViewById(R.id.LaunchTitle);
        TextView launchStatus = dialog.findViewById(R.id.LaunchStatus);
        if (overArtwork) {
            launchTitle.setTextColor(Color.WHITE);
            launchStatus.setTextColor(0xD9FFFFFF);
        } else {
            launchTitle.setTextColor(WinlatorLegacyTheme.onBackground(activity));
            launchStatus.setTextColor(WinlatorLegacyTheme.onSurfaceVariant(activity));
        }
    }

    private void configureStandardPreloader(int textResId) {
        View root = dialog.findViewById(R.id.PreloaderRoot);
        View launchScrim = dialog.findViewById(R.id.LaunchScrim);
        View launchInfo = dialog.findViewById(R.id.LaunchInfo);
        View loadingPanel = dialog.findViewById(R.id.LoadingPanel);
        View launchProgress = dialog.findViewById(R.id.LaunchProgress);
        ImageView artworkView = dialog.findViewById(R.id.LaunchArtwork);
        TextView textView = dialog.findViewById(R.id.TextView);

        detachLaunchCurtain();
        releaseArtwork();
        artworkView.setImageDrawable(null);
        artworkView.setVisibility(View.GONE);
        launchScrim.setVisibility(View.GONE);
        launchInfo.setVisibility(View.GONE);
        launchProgress.setVisibility(View.GONE);
        loadingPanel.setVisibility(View.VISIBLE);
        root.setBackgroundColor(0xB3000000);
        textView.setText(textResId);
    }

    private boolean isGameShortcutLaunch() {
        Intent intent = activity.getIntent();
        if (intent == null) return false;
        return !TextUtils.isEmpty(intent.getStringExtra("shortcut_path"))
                || !TextUtils.isEmpty(intent.getStringExtra("shortcut_name"));
    }

    private String resolveLaunchTitle() {
        Intent intent = activity.getIntent();
        String title = intent != null ? intent.getStringExtra("shortcut_name") : null;
        String shortcutPath = intent != null ? intent.getStringExtra("shortcut_path") : null;

        if (TextUtils.isEmpty(title) && !TextUtils.isEmpty(shortcutPath)) {
            title = FileUtils.getBasename(shortcutPath);
        }

        if (TextUtils.isEmpty(title) && intent != null) {
            int containerId = intent.getIntExtra("container_id", 0);
            if (containerId > 0) {
                try {
                    Container container = new ContainerManager(activity).getContainerById(containerId);
                    if (container != null && !TextUtils.isEmpty(container.getName())) title = container.getName();
                } catch (Exception ignored) {}
            }
        }

        return TextUtils.isEmpty(title) ? activity.getString(R.string.app_name) : com.winlator.cmod.steam.SteamGames.launchTitle(activity, shortcutPath, title);
    }

    private String resolveLaunchBaseName() {
        Intent intent = activity.getIntent();
        if (intent == null) return null;
        String shortcutPath = intent.getStringExtra("shortcut_path");
        if (TextUtils.isEmpty(shortcutPath)) return null;
        String baseName = FileUtils.getBasename(shortcutPath);
        return TextUtils.isEmpty(baseName) ? null : baseName;
    }

    private File getLaunchUserArtworkFile() {
        String baseName = resolveLaunchBaseName();
        if (TextUtils.isEmpty(baseName)) return null;
        return new File(new File(Environment.getExternalStorageDirectory(), "Winlator/icons"),
                baseName + ".user.png");
    }

    private File getLaunchBannerFile() {
        String baseName = resolveLaunchBaseName();
        if (TextUtils.isEmpty(baseName)) return null;
        File dir = new File(Environment.getExternalStorageDirectory(), "Winlator/banners");
        if (!dir.exists()) dir.mkdirs();
        return new File(dir, baseName + ".png");
    }

    private File getLaunchCoverFile() {
        String baseName = resolveLaunchBaseName();
        if (TextUtils.isEmpty(baseName)) return null;
        return new File(new File(Environment.getExternalStorageDirectory(), "Winlator/covers"), baseName + ".png");
    }

    private boolean isUsableImageFile(File file) {
        return file != null && file.isFile() && file.length() > 0;
    }

    private void requestTheGamesDbBanner(String title, File destination) {
        if (TextUtils.isEmpty(title) || destination == null || isUsableImageFile(destination)) return;
        final android.content.Context appContext = activity.getApplicationContext();
        if (!PrismOfficialArtworkFetcher.isAutoDownloadEnabled(appContext)) return;
        final String baseName = resolveLaunchBaseName();
        if (!TextUtils.isEmpty(baseName) && !PrismOfficialArtworkFetcher.shouldFetchOrUpgrade(
                appContext,
                PrismOfficialArtworkFetcher.ArtworkKind.BANNER,
                baseName,
                destination,
                getLaunchUserArtworkFile()
        )) {
            return;
        }
        final Intent intent = activity.getIntent();
        final String shortcutPath = intent != null ? intent.getStringExtra("shortcut_path") : null;
        final int containerId = intent != null ? intent.getIntExtra("container_id", 0) : 0;
        final String requestKey = destination.getAbsolutePath() + "|" + title;
        if (requestKey.equals(theGamesDbRequestKey)) return;
        theGamesDbRequestKey = requestKey;

        ARTWORK_EXECUTOR.execute(() -> {
            boolean saved = false;
            PrismOfficialArtworkFetcher.OfficialFetchOutcome officialOutcome =
                    PrismOfficialArtworkFetcher.OfficialFetchOutcome.NO_OFFICIAL_FOUND;
            String queryTitle = title;
            try {
                com.winlator.cmod.container.Shortcut resolvedShortcut = null;
                File resolvedExeFile = null;
                if (!TextUtils.isEmpty(shortcutPath)) {
                    File desktopFile = new File(shortcutPath);
                    if (desktopFile.isFile()) {
                        ContainerManager cm = new ContainerManager(appContext);
                        Container targetContainer = containerId > 0 ? cm.getContainerById(containerId) : null;
                        if (targetContainer == null) {
                            for (Container c : cm.getContainers()) {
                                if (c.getDesktopDir().equals(desktopFile.getParentFile())) {
                                    targetContainer = c;
                                    break;
                                }
                            }
                        }
                        if (targetContainer != null) {
                            resolvedShortcut = new com.winlator.cmod.container.Shortcut(targetContainer, desktopFile);
                            resolvedExeFile = PrismGameCompatEngine.resolveShortcutExeFile(targetContainer, resolvedShortcut);
                            if (!TextUtils.isEmpty(resolvedShortcut.name)) {
                                queryTitle = resolvedShortcut.name;
                            }
                        }
                    }
                }
                if (!TextUtils.isEmpty(baseName)) {
                    if (resolvedShortcut != null) {
                        officialOutcome = PrismOfficialArtworkFetcher.fetchOfficialArtwork(
                                appContext,
                                resolvedShortcut,
                                PrismOfficialArtworkFetcher.ArtworkKind.BANNER,
                                baseName,
                                destination,
                                resolvedExeFile
                        );
                    } else {
                        officialOutcome = PrismOfficialArtworkFetcher.fetchOfficialArtworkByMetadata(
                                appContext,
                                queryTitle,
                                null,
                                null,
                                null,
                                PrismOfficialArtworkFetcher.ArtworkKind.BANNER,
                                baseName,
                                destination
                        );
                    }
                    saved = officialOutcome == PrismOfficialArtworkFetcher.OfficialFetchOutcome.DOWNLOADED_OFFICIAL;
                }
            } catch (Throwable error) {
                Log.d(TAG, "Official launch backdrop fetch failed: " + error.getMessage());
            }

            if (!saved) {
                try {
                    int gameId = findTheGamesDbGameId(queryTitle);
                    if (gameId > 0) {
                        saved = downloadTheGamesDbHorizontalArtwork(gameId, destination);
                        if (saved && !TextUtils.isEmpty(baseName)) {
                            boolean definitiveNoOfficial =
                                    officialOutcome == PrismOfficialArtworkFetcher.OfficialFetchOutcome.NO_OFFICIAL_FOUND;
                            PrismOfficialArtworkFetcher.markFallbackSaved(
                                    appContext,
                                    PrismOfficialArtworkFetcher.ArtworkKind.BANNER,
                                    baseName,
                                    destination,
                                    definitiveNoOfficial,
                                    PrismOfficialArtworkFetcher.SOURCE_THEGAMESDB_FALLBACK
                            );
                        }
                    }
                } catch (Throwable error) {
                    Log.d(TAG, "TheGamesDB fallback failed: " + error.getMessage());
                }
            }

            final boolean downloaded = saved;
            activity.runOnUiThread(() -> {
                if (requestKey.equals(theGamesDbRequestKey)) theGamesDbRequestKey = null;
                if (downloaded) {
                    LibraryImageCache.notifyArtworkChanged();
                    applyDownloadedLaunchArtwork(destination);
                }
            });
        });
    }

    private int findTheGamesDbGameId(String title) throws Exception {
        String encoded = URLEncoder.encode(title, "UTF-8");
        String searchUrl = String.format(THEGAMESDB_SEARCH, encoded);
        String html = downloadText(searchUrl);
        return parseVerifiedTheGamesDbGameId(title, html);
    }

    static int parseVerifiedTheGamesDbGameId(String queryTitle, String html) {
        if (queryTitle == null || queryTitle.trim().isEmpty() || html == null || html.isEmpty()) return -1;
        Matcher matcher = THEGAMESDB_ANCHOR_PATTERN.matcher(html);
        while (matcher.find()) {
            String idText = matcher.group(1);
            String body = matcher.group(2);
            if (idText == null || body == null) continue;
            int id;
            try {
                id = Integer.parseInt(idText);
            } catch (NumberFormatException ignored) {
                continue;
            }
            if (id <= 0) continue;

            String plain = decodeBasicHtmlEntities(body.replaceAll("<[^>]+>", " "))
                    .replaceAll("\\s+", " ")
                    .trim();
            if (!plain.isEmpty() && PrismOfficialArtworkFetcher.isAcceptableExternalTitleMatch(queryTitle, plain)) {
                return id;
            }

            Matcher attrMatcher = THEGAMESDB_ATTR_TITLE_PATTERN.matcher(body);
            while (attrMatcher.find()) {
                String attrTitle = decodeBasicHtmlEntities(attrMatcher.group(1))
                        .replaceAll("\\s+", " ")
                        .trim();
                if (!attrTitle.isEmpty() && PrismOfficialArtworkFetcher.isAcceptableExternalTitleMatch(queryTitle, attrTitle)) {
                    return id;
                }
            }
        }
        return -1;
    }

    private static String decodeBasicHtmlEntities(String text) {
        if (text == null) return "";
        return text.replace("&amp;", "&")
                .replace("&#039;", "'")
                .replace("&#39;", "'")
                .replace("&apos;", "'")
                .replace("&quot;", "\"")
                .replace("&nbsp;", " ");
    }

    private String downloadText(String urlString) throws Exception {
        HttpURLConnection connection = null;
        BufferedReader reader = null;
        try {
            connection = (HttpURLConnection) new URL(urlString).openConnection();
            connection.setInstanceFollowRedirects(true);
            connection.setConnectTimeout(6000);
            connection.setReadTimeout(8000);
            connection.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android) AppleWebKit/537.36 WinZ/1.0");
            connection.setRequestProperty("Accept", "text/html,application/xhtml+xml");
            int responseCode = connection.getResponseCode();
            if (responseCode < 200 || responseCode >= 300) throw new IllegalStateException("HTTP " + responseCode);

            reader = new BufferedReader(new InputStreamReader(connection.getInputStream()));
            StringBuilder builder = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null && builder.length() < 2_000_000) {
                builder.append(line).append('\n');
            }
            return builder.toString();
        } finally {
            if (reader != null) try { reader.close(); } catch (Exception ignored) {}
            if (connection != null) connection.disconnect();
        }
    }

    private boolean downloadTheGamesDbHorizontalArtwork(int gameId, File destination) {
        String[] categories = {"fanart", "screenshot", "screenshots"};
        for (String category : categories) {
            for (int index = 1; index <= 3; index++) {
                String url = THEGAMESDB_CDN + category + "/" + gameId + "-" + index + ".jpg";
                if (downloadImageAsPng(url, destination)) {
                    Log.d(TAG, "TheGamesDB " + category + " saved for game " + gameId);
                    return true;
                }
            }
        }
        return false;
    }

    private boolean downloadImageAsPng(String urlString, File destination) {
        HttpURLConnection connection = null;
        Bitmap bitmap = null;
        try {
            connection = (HttpURLConnection) new URL(urlString).openConnection();
            connection.setInstanceFollowRedirects(true);
            connection.setConnectTimeout(6000);
            connection.setReadTimeout(10000);
            connection.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android) AppleWebKit/537.36 WinZ/1.0");
            int responseCode = connection.getResponseCode();
            if (responseCode < 200 || responseCode >= 300) return false;

            bitmap = BitmapFactory.decodeStream(connection.getInputStream());
            if (bitmap == null || bitmap.getWidth() <= 0 || bitmap.getHeight() <= 0) return false;
            if (bitmap.getWidth() < bitmap.getHeight()) return false;

            File parent = destination.getParentFile();
            if (parent != null && !parent.exists()) parent.mkdirs();
            try (FileOutputStream output = new FileOutputStream(destination)) {
                if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)) return false;
                output.flush();
            }
            return destination.isFile() && destination.length() > 0;
        } catch (Throwable ignored) {
            if (destination.exists() && destination.length() == 0) destination.delete();
            return false;
        } finally {
            if (bitmap != null) {
                try { if (!bitmap.isRecycled()) bitmap.recycle(); } catch (Exception ignored) {}
            }
            if (connection != null) connection.disconnect();
        }
    }

    private void applyDownloadedLaunchArtwork(File artworkFile) {
        if (!isShowing() || dialog == null || !isUsableImageFile(artworkFile)) return;
        Bitmap replacement = decodeArtwork(artworkFile);
        if (replacement == null) return;

        artworkBitmap = replacement;
        if (launchCurtainController != null) {
            // Do not force-recycle `previous` synchronously while Compose's RenderThread may
            // still have a DisplayList frame in flight (API 28+ NativeAllocationRegistry frees it).
            launchCurtainController.setArtwork(artworkBitmap);
            return;
        }
        ImageView artworkView = dialog.findViewById(R.id.LaunchArtwork);
        View launchScrim = dialog.findViewById(R.id.LaunchScrim);
        artworkView.setImageBitmap(artworkBitmap);
        artworkView.setVisibility(View.VISIBLE);
        launchScrim.setVisibility(View.VISIBLE);
        applyLaunchTextColors(true);
    }

    private Bitmap decodeArtwork(File file) {
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(file.getAbsolutePath(), bounds);
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null;

            int targetWidth = Math.max(1, activity.getResources().getDisplayMetrics().widthPixels);
            int targetHeight = Math.max(1, activity.getResources().getDisplayMetrics().heightPixels);
            int sample = 1;
            while (bounds.outWidth / (sample * 2) >= targetWidth
                    && bounds.outHeight / (sample * 2) >= targetHeight) {
                sample *= 2;
            }

            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inSampleSize = sample;
            options.inPreferredConfig = Bitmap.Config.ARGB_8888;
            return BitmapFactory.decodeFile(file.getAbsolutePath(), options);
        } catch (Throwable ignored) {
            return null;
        }
    }

    public void showOnUiThread(final int textResId) {
        if (activity.isFinishing() || activity.isDestroyed()) return;
        activity.runOnUiThread(() -> show(textResId));
    }

    public synchronized void close() {
        try {
            detachLaunchCurtain();
            if (dialog != null) {
                ImageView artworkView = dialog.findViewById(R.id.LaunchArtwork);
                if (artworkView != null) artworkView.setImageDrawable(null);
                dialog.dismiss();
            }
        } catch (Exception ignored) {}
        theGamesDbRequestKey = null;
        currentLaunchStage = STAGE_PREPARE_ENV;
        releaseArtwork();
    }

    private void releaseArtwork() {
        // Drop reference rather than force-recycling out from under Compose's RenderThread
        // during dialog fade-out; minSdk 28+ reclaims native pixel memory via NativeAllocationRegistry.
        artworkBitmap = null;
    }

    public void closeOnUiThread() {
        activity.runOnUiThread(this::close);
    }

    public boolean isShowing() {
        return dialog != null && dialog.isShowing();
    }
}

