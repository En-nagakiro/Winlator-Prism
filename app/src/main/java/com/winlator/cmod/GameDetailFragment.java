package com.winlator.cmod;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.OneShotPreDrawListener;
import androidx.documentfile.provider.DocumentFile;
import androidx.fragment.app.Fragment;
import androidx.preference.PreferenceManager;

import com.winlator.cmod.container.ContainerManager;
import com.winlator.cmod.container.Shortcut;
import com.winlator.cmod.contents.ContentsManager;
import com.winlator.cmod.core.FileUtils;
import com.winlator.cmod.core.WineInfo;
import com.winlator.cmod.ui.library.GameDetailComposeHost;
import com.winlator.cmod.ui.library.GameSavesComposeDialog;
import com.winlator.cmod.ui.library.LibraryImageCache;
import com.winlator.cmod.ui.library.LocalGameDetailCallbacks;
import com.winlator.cmod.ui.shortcut.ShortcutSettingsComposeDialog;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;

public class GameDetailFragment extends Fragment {
    private static final java.util.concurrent.ExecutorService ARTWORK_IO =
            java.util.concurrent.Executors.newSingleThreadExecutor();
    private final String shortcutPath;
    private Shortcut shortcut;
    private ActivityResultLauncher<String> artworkPickerLauncher;

    public GameDetailFragment() {
        this("");
    }

    public GameDetailFragment(String shortcutPath) {
        this.shortcutPath = shortcutPath;
    }

    public GameDetailFragment(@NonNull Shortcut preloadedShortcut) {
        this.shortcutPath = preloadedShortcut.file != null ? preloadedShortcut.file.getPath() : "";
        this.shortcut = preloadedShortcut;
    }

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        artworkPickerLauncher = registerForActivityResult(new ActivityResultContracts.GetContent(), uri -> {
            if (uri != null && shortcut != null) {
                saveCustomArtwork(uri);
            }
        });
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup parent,
                             @Nullable Bundle savedInstanceState) {
        if (shortcut == null) {
            ContainerManager manager = new ContainerManager(requireContext());
            File requestedShortcut = new File(shortcutPath);
            if (requestedShortcut.isFile()) {
                for (com.winlator.cmod.container.Container container : manager.getContainers()) {
                    if (container.getDesktopDir().equals(requestedShortcut.getParentFile())) {
                        shortcut = new Shortcut(container, requestedShortcut);
                        break;
                    }
                }
            }
        }

        if (shortcut == null) {
            getParentFragmentManager().popBackStack();
            return new FrameLayout(requireContext());
        }

        applyDetailChrome();
        if (((AppCompatActivity) requireActivity()).getSupportActionBar() != null) {
            ((AppCompatActivity) requireActivity()).getSupportActionBar().setTitle(shortcut.name);
        }
        String baseName = FileUtils.getBasename(shortcut.file.getPath());
        boolean landscape = isLandscape();
        File userArtwork = new File(Environment.getExternalStorageDirectory(),
                "Winlator/icons/" + baseName + ".user.png");
        File primaryArt = new File(Environment.getExternalStorageDirectory(),
                (landscape ? "Winlator/banners/" : "Winlator/covers/") + baseName + ".png");
        File secondaryArt = new File(Environment.getExternalStorageDirectory(),
                (landscape ? "Winlator/covers/" : "Winlator/banners/") + baseName + ".png");
        String artworkPath = userArtwork.isFile() ? userArtwork.getPath()
                : primaryArt.isFile() ? primaryArt.getPath()
                : secondaryArt.isFile() ? secondaryArt.getPath() : null;
        Bitmap fallback = shortcut.icon;

        View content = GameDetailComposeHost.create(
                requireContext(),
                shortcut.name,
                buildEnvironmentSubtitle(),
                artworkPath,
                fallback,
                "1".equals(shortcut.getExtra("favorite", "0")),
                shortcut,
                new LocalGameDetailCallbacks() {
                    @Override
                    public void onPlay() {
                        runShortcut();
                    }

                    @Override
                    public void onConfigure() {
                        ShortcutSettingsComposeDialog.show(GameDetailFragment.this, shortcut);
                    }

                    @Override
                    public void onPresets() {
                        Activity host = getActivity();
                        if (host != null && shortcut != null) {
                            com.winlator.cmod.ui.report.PrismPresetCatalogHost.showForShortcut(
                                    host, shortcut, GameDetailComposeHost::notifyShortcutMetadataChanged);
                        }
                    }

                    @Override
                    public void onRuntimes() {
                        if (shortcut != null && shortcut.container != null && isAdded()) {
                            com.winlator.cmod.components.WindowsComponents.show(requireContext(), shortcut.container);
                        }
                    }

                    @Override
                    public void onCustomArtwork() {
                        showArtworkOptionsDialog();
                    }

                    @Override
                    public void onArguments() {
                        runContainer();
                    }

                    @Override
                    public void onSaves() {
                        GameSavesComposeDialog.show(GameDetailFragment.this, shortcut);
                    }

                    @Override
                    public void onFavorite(boolean favorite) {
                        shortcut.putExtra("favorite", favorite ? "1" : "0");
                        shortcut.saveData();
                    }

                    @Override
                    public void onHome() {
                        com.winlator.cmod.ui.library.HomeShortcuts.pin(requireActivity(), shortcut);
                    }

                    @Override
                    public void onExport() {
                        exportShortcutFile();
                    }

                    @Override
                    public void onRemove() {
                        com.winlator.cmod.ui.ThemedAlertHost.confirm((androidx.appcompat.app.AppCompatActivity) requireActivity(), getString(R.string.ui_remove_shortcut_title), getString(R.string.do_you_want_to_remove_this_shortcut), getString(R.string.remove), () -> {
                            boolean deleted = shortcut.file.delete();
                            try {
                                String path = shortcut.file.getPath();
                                int dot = path.lastIndexOf('.');
                                if (dot > 0) {
                                    String basePath = path.substring(0, dot);
                                    new File(basePath + ".lnk").delete();
                                    new File(basePath + ".bat").delete();
                                }
                            } catch (Exception ignored) {}
                            if (deleted) {
                                android.content.Context ctx = getContext();
                                if (ctx != null) {
                                    com.winlator.cmod.ui.library.HomeShortcuts.unpin(ctx, shortcut);
                                    String base = FileUtils.getBasename(shortcut.file.getPath());
                                    File extRoot = Environment.getExternalStorageDirectory();
                                    com.winlator.cmod.ui.library.PrismOfficialArtworkFetcher.evictAutoGeneratedArtworkIfStale(
                                            ctx,
                                            com.winlator.cmod.ui.library.PrismOfficialArtworkFetcher.ArtworkKind.COVER,
                                            base,
                                            new File(extRoot, "Winlator/covers/" + base + ".png")
                                    );
                                    com.winlator.cmod.ui.library.PrismOfficialArtworkFetcher.evictAutoGeneratedArtworkIfStale(
                                            ctx,
                                            com.winlator.cmod.ui.library.PrismOfficialArtworkFetcher.ArtworkKind.BANNER,
                                            base,
                                            new File(extRoot, "Winlator/banners/" + base + ".png")
                                    );
                                    com.winlator.cmod.ui.library.PrismOfficialArtworkFetcher.clearArtworkCacheForShortcut(
                                            ctx, base, shortcut.name, null
                                    );
                                    LibraryImageCache.notifyArtworkChanged();
                                }
                                getParentFragmentManager().popBackStack();
                            }
                        }, true);
                    }
                }
        );
        // Wait until the new ComposeView completes its initial composition & layout pass
        // before starting the 120Hz push animation clock, preventing a Frame-0 teleport.
        postponeEnterTransition(80L, java.util.concurrent.TimeUnit.MILLISECONDS);
        OneShotPreDrawListener.add(content, this::startPostponedEnterTransition);
        return content;
    }

    private void showArtworkOptionsDialog() {
        if (!isAdded() || shortcut == null || shortcut.file == null) return;
        String baseName = FileUtils.getBasename(shortcut.file.getPath());
        File userFile = new File(Environment.getExternalStorageDirectory(), "Winlator/icons/" + baseName + ".user.png");
        boolean hasCustom = userFile.isFile() && userFile.length() > 0;
        List<String> items = new ArrayList<>();
        items.add(com.winlator.cmod.ui.UiStrings.get(R.string.prism_artwork_pick_custom));
        items.add(com.winlator.cmod.ui.UiStrings.get(R.string.prism_artwork_refetch_auto));
        if (hasCustom) {
            items.add(com.winlator.cmod.ui.UiStrings.get(R.string.prism_artwork_remove_custom));
        }
        new android.app.AlertDialog.Builder(requireContext())
                .setTitle(com.winlator.cmod.ui.UiStrings.get(R.string.prism_artwork_menu_title))
                .setItems(items.toArray(new String[0]), (dialog, which) -> {
                    if (which == 0) {
                        if (artworkPickerLauncher != null) artworkPickerLauncher.launch("image/*");
                    } else if (which == 1) {
                        refetchAutoArtwork();
                    } else if (which == 2 && hasCustom) {
                        removeCustomArtwork();
                    }
                })
                .setNegativeButton(com.winlator.cmod.ui.UiStrings.get(R.string.cancel), null)
                .show();
    }

    private void removeCustomArtwork() {
        if (!isAdded() || shortcut == null || shortcut.file == null) return;
        final String baseName = FileUtils.getBasename(shortcut.file.getPath());
        final File userFile = new File(Environment.getExternalStorageDirectory(), "Winlator/icons/" + baseName + ".user.png");
        ARTWORK_IO.execute(() -> {
            if (userFile.isFile()) userFile.delete();
            Activity host = getActivity();
            if (host != null && !host.isFinishing() && !host.isDestroyed()) {
                host.runOnUiThread(() -> {
                    LibraryImageCache.notifyArtworkChanged();
                    if (isAdded()) {
                        Toast.makeText(
                                requireContext(),
                                com.winlator.cmod.ui.UiStrings.get(R.string.prism_artwork_custom_removed),
                                Toast.LENGTH_SHORT
                        ).show();
                    }
                });
            }
        });
    }

    private void refetchAutoArtwork() {
        if (!isAdded() || shortcut == null || shortcut.file == null) return;
        final android.content.Context appContext = requireContext().getApplicationContext();
        final Shortcut targetShortcut = shortcut;
        final String baseName = FileUtils.getBasename(targetShortcut.file.getPath());
        Toast.makeText(
                requireContext(),
                com.winlator.cmod.ui.UiStrings.get(R.string.prism_artwork_refetch_started),
                Toast.LENGTH_SHORT
        ).show();
        ARTWORK_IO.execute(() -> {
            File extRoot = Environment.getExternalStorageDirectory();
            File coverFile = new File(extRoot, "Winlator/covers/" + baseName + ".png");
            File bannerFile = new File(extRoot, "Winlator/banners/" + baseName + ".png");
            if (coverFile.getParentFile() != null && !coverFile.getParentFile().exists()) coverFile.getParentFile().mkdirs();
            if (bannerFile.getParentFile() != null && !bannerFile.getParentFile().exists()) bannerFile.getParentFile().mkdirs();
            if (coverFile.isFile()) coverFile.delete();
            if (bannerFile.isFile()) bannerFile.delete();
            File exeFile = com.winlator.cmod.core.PrismGameCompatEngine.resolveShortcutExeFile(targetShortcut.container, targetShortcut);
            String exeName = exeFile != null ? exeFile.getName() : null;
            com.winlator.cmod.ui.library.PrismOfficialArtworkFetcher.clearArtworkCacheForShortcut(
                    appContext, baseName, targetShortcut.name, exeName
            );
            Activity host = getActivity();
            if (host != null && !host.isFinishing() && !host.isDestroyed()) {
                host.runOnUiThread(LibraryImageCache::notifyArtworkChanged);
            }
            try {
                com.winlator.cmod.ui.library.PrismOfficialArtworkFetcher.fetchOfficialArtwork(
                        appContext,
                        targetShortcut,
                        com.winlator.cmod.ui.library.PrismOfficialArtworkFetcher.ArtworkKind.COVER,
                        baseName,
                        coverFile,
                        exeFile
                );
            } catch (Throwable ignored) {}
            try {
                com.winlator.cmod.ui.library.PrismOfficialArtworkFetcher.fetchOfficialArtwork(
                        appContext,
                        targetShortcut,
                        com.winlator.cmod.ui.library.PrismOfficialArtworkFetcher.ArtworkKind.BANNER,
                        baseName,
                        bannerFile,
                        exeFile
                );
            } catch (Throwable ignored) {}
            Activity hostAfter = getActivity();
            if (hostAfter != null && !hostAfter.isFinishing() && !hostAfter.isDestroyed()) {
                hostAfter.runOnUiThread(LibraryImageCache::notifyArtworkChanged);
            }
        });
    }

    private void saveCustomArtwork(@NonNull Uri sourceUri) {
        if (!isAdded() || shortcut == null || shortcut.file == null) return;
        final android.content.Context appContext = requireContext().getApplicationContext();
        final Shortcut targetShortcut = shortcut;
        final String shortcutFilePath = targetShortcut.file.getPath();
        ARTWORK_IO.execute(() -> {
            boolean saved = false;
            Bitmap thumb = null;
            try {
                File targetDir = new File(Environment.getExternalStorageDirectory(), "Winlator/icons");
                if (!targetDir.exists()) targetDir.mkdirs();
                File nomedia = new File(targetDir, ".nomedia");
                if (!nomedia.exists()) {
                    try { nomedia.createNewFile(); } catch (IOException ignored) {}
                }
                String baseName = FileUtils.getBasename(shortcutFilePath);
                File destFile = new File(targetDir, baseName + ".user.png");
                try (InputStream is = appContext.getContentResolver().openInputStream(sourceUri);
                     OutputStream os = new FileOutputStream(destFile)) {
                    if (is == null) throw new IOException("Unable to open image");
                    byte[] buffer = new byte[16 * 1024];
                    int len;
                    while ((len = is.read(buffer)) > 0) os.write(buffer, 0, len);
                }
                thumb = LibraryImageCache.INSTANCE.loadThumbnail(destFile.getPath());
                saved = destFile.isFile() && destFile.length() > 0;
            } catch (Exception ignored) {
                saved = false;
            }
            final boolean ok = saved;
            final Bitmap decodedThumb = thumb;
            Activity host = getActivity();
            if (host != null && !host.isFinishing() && !host.isDestroyed()) {
                host.runOnUiThread(() -> {
                    if (ok) {
                        if (decodedThumb != null) targetShortcut.icon = decodedThumb;
                        LibraryImageCache.notifyArtworkChanged();
                    }
                    if (isAdded()) {
                        Toast.makeText(
                                requireContext(),
                                com.winlator.cmod.ui.UiStrings.get(ok ? R.string.ui_icon_updated : R.string.ui_error_saving_icon),
                                Toast.LENGTH_SHORT
                        ).show();
                    }
                });
            }
        });
    }

    private void exportShortcutFile() {
        if (!isAdded() || shortcut == null || shortcut.file == null || shortcut.container == null) return;
        SharedPreferences sharedPreferences = PreferenceManager.getDefaultSharedPreferences(requireContext());
        String uriString = sharedPreferences.getString("shortcuts_export_path_uri", null);
        File shortcutsDir;
        if (uriString != null) {
            Uri folderUri = Uri.parse(uriString);
            DocumentFile pickedDir = DocumentFile.fromTreeUri(requireContext(), folderUri);
            if (pickedDir == null || !pickedDir.canWrite()) return;
            shortcutsDir = new File(FileUtils.getFilePathFromUri(requireContext(), folderUri));
        } else {
            shortcutsDir = new File(com.winlator.cmod.core.PrismPaths.defaultShortcutExportPath());
        }
        if (!shortcutsDir.exists() && !shortcutsDir.mkdirs()) return;
        File exportFile = new File(shortcutsDir, shortcut.file.getName());
        boolean containerIdFound = false;
        try {
            List<String> lines = new ArrayList<>();
            try (BufferedReader reader = new BufferedReader(new FileReader(shortcut.file))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    if (line.startsWith("container_id:")) {
                        lines.add("container_id:" + shortcut.container.id);
                        containerIdFound = true;
                    } else {
                        lines.add(line);
                    }
                }
            }
            if (!containerIdFound) lines.add("container_id:" + shortcut.container.id);
            try (FileWriter writer = new FileWriter(exportFile, false)) {
                for (String line : lines) writer.write(line + "\n");
                writer.flush();
            }
            Toast.makeText(requireContext(), exportFile.getAbsolutePath(), Toast.LENGTH_LONG).show();
        } catch (IOException ignored) {}
    }

    private String buildEnvironmentSubtitle() {
        String runtime = formatRuntimeLabelFast(shortcut.container != null ? shortcut.container.getWineVersion() : "");
        String renderer = shortcut.getUseDisplayX() ? "DisplayX" : shortcut.getRendererNative() ? "EGL" : "Vulkan";
        return runtime + "  •  " + renderer;
    }

    public static String formatRuntimeLabelFast(@Nullable String rawIdentifier) {
        if (rawIdentifier == null) return "Wine";
        String id = rawIdentifier.trim();
        if (id.isEmpty()) return "Wine";
        String lower = id.toLowerCase(java.util.Locale.ROOT);
        String prefix;
        String rest;
        if (lower.startsWith("proton-")) {
            prefix = "Proton ";
            rest = id.substring(7);
        } else if (lower.startsWith("wine-")) {
            prefix = "Wine ";
            rest = id.substring(5);
        } else {
            return id;
        }
        int lastDash = rest.lastIndexOf('-');
        if (lastDash > 0 && lastDash < rest.length() - 1) {
            String ver = rest.substring(0, lastDash);
            String arch = rest.substring(lastDash + 1);
            if (ver.endsWith(".0")) ver = ver.substring(0, ver.length() - 2);
            return prefix + ver + " " + arch;
        }
        if (rest.endsWith(".0")) rest = rest.substring(0, rest.length() - 2);
        return prefix + rest;
    }

    private void runShortcut() {
        Activity activity = requireActivity();
        Intent intent = new Intent(activity, XServerDisplayActivity.class);
        intent.putExtra("container_id", shortcut.container.id);
        intent.putExtra("shortcut_path", shortcut.file.getPath());
        intent.putExtra("shortcut_name", shortcut.name);
        intent.putExtra("disableXinput", shortcut.getExtra("disableXinput", "0"));
        intent.putExtra("native_rendering", shortcut.getRendererNative());
        activity.startActivity(intent);
    }

    private void runContainer() {
        Activity activity = requireActivity();
        Intent intent = new Intent(activity, XServerDisplayActivity.class);
        intent.putExtra("container_id", shortcut.container.id);
        activity.startActivity(intent);
    }

    private boolean isLandscape() {
        return getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
    }

    private void applyDetailChrome() {
        if (!(getActivity() instanceof MainActivity)) return;
        MainActivity activity = (MainActivity) getActivity();
        activity.setDetailMode(true, false);
    }

    @Override
    public void onResume() {
        super.onResume();
        applyDetailChrome();
    }

    @Override
    public void onPause() {
        if (isRemoving() && getActivity() instanceof MainActivity) {
            ((MainActivity) getActivity()).setDetailMode(false, false);
        }
        super.onPause();
    }
}
