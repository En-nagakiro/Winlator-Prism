package com.winlator.cmod;

import android.Manifest;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.Settings;
import android.view.MenuItem;
import android.view.View;
import android.app.NotificationChannel;
import android.app.NotificationManager;

import androidx.annotation.IntRange;
import androidx.annotation.NonNull;
import androidx.appcompat.app.ActionBar;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.preference.PreferenceManager;

import com.winlator.cmod.FileManagerFragment;
import com.winlator.cmod.R;
import com.winlator.cmod.contentdialog.ContentDialog;
import com.winlator.cmod.core.Callback;
import com.winlator.cmod.core.ImageUtils;
import com.winlator.cmod.core.PreloaderDialog;
import com.winlator.cmod.container.ContainerManager;
import com.winlator.cmod.container.Shortcut;
import com.winlator.cmod.ui.container.ContainerCreateComposeFragment;
import com.winlator.cmod.core.WineThemeManager;
import com.winlator.cmod.xenvironment.ImageFsInstaller;
import com.winlator.cmod.services.NotificationService;

import java.io.File;
import java.util.List;

public class MainActivity extends AppCompatActivity {
    public static final @IntRange(from = 1, to = 19) byte CONTAINER_PATTERN_COMPRESSION_LEVEL = 9;
    public static final int PERMISSION_WRITE_EXTERNAL_STORAGE_REQUEST_CODE = 500;
    public static final int PERMISSION_POST_NOTIFICATIONS_REQUEST_CODE = 501;
    public static final byte OPEN_FILE_REQUEST_CODE = 2;
    public static final byte EDIT_INPUT_CONTROLS_REQUEST_CODE = 3;
    public static final byte OPEN_DIRECTORY_REQUEST_CODE = 4;
    public static final byte OPEN_IMAGE_REQUEST_CODE = 5;
    public static final String NOTIFICATION_CHANNEL_ID = com.winlator.cmod.core.PrismNotificationIds.NOTIFICATION_CHANNEL_ID;
    public static final int NOTIFICATION_ID = com.winlator.cmod.core.PrismNotificationIds.MAIN_NOTIFICATION_ID;
    private static final String ORIENTATION_MODE_AUTO = "auto";
    private static final String ORIENTATION_MODE_VERTICAL = "vertical";
    private static final String ORIENTATION_MODE_HORIZONTAL = "horizontal";
    private View mainToolbar;
    private View fragmentContainerView;
    private androidx.compose.ui.platform.ComposeView persistentHeaderView;
    private final com.winlator.cmod.ui.PrismShellController prismShellController = new com.winlator.cmod.ui.PrismShellController();
    private int currentMainTabIndex = -1;
    public final PreloaderDialog preloaderDialog = new PreloaderDialog(this);
    private boolean editInputControls = false;
    private int selectedProfileId;
    private Intent notificationService;
    private SharedPreferences sharedPreferences;
    private ContainerManager containerManager;
    private boolean isDarkMode;
    private boolean detailMode;
    private boolean orientationLocked;
    private boolean legacyStoragePermissionPrompted;
    private String orientationMode = ORIENTATION_MODE_AUTO;
    private static final String PREF_ORIENTATION_LOCKED = "library_orientation_locked";
    private static final String PREF_ORIENTATION_MODE = "library_orientation_mode";

    private void createNotificationChannel() {
        String name = "Winlator";
        String description = com.winlator.cmod.ui.UiStrings.get(com.winlator.cmod.R.string.ui_winlator_xserver_messages);
        int importance = NotificationManager.IMPORTANCE_LOW;
        NotificationChannel channel = new NotificationChannel(NOTIFICATION_CHANNEL_ID, name, importance);
        channel.setDescription(description);
        NotificationManager notificationManager = getSystemService(NotificationManager.class);
        notificationManager.createNotificationChannel(channel);
    }

    @Override
    protected void onResume() {
        super.onResume();
        com.winlator.cmod.core.PrismCrashRecovery.showIfPending(this);
    }

    public void relaunchShortcutFromRecovery(@NonNull Shortcut shortcut) {
        if (shortcut.container == null || shortcut.file == null) return;
        Fragment current = getSupportFragmentManager().findFragmentById(R.id.FLFragmentContainer);
        if (current instanceof ShortcutsFragment) {
            ((ShortcutsFragment) current).loadShortcutsList();
        }
        Intent intent = new Intent(this, XServerDisplayActivity.class);
        intent.putExtra("container_id", shortcut.container.id);
        intent.putExtra("shortcut_path", shortcut.file.getAbsolutePath());
        intent.putExtra("shortcut_name", shortcut.name);
        intent.putExtra("disableXinput", shortcut.getExtra("disableXinput", "0"));
        intent.putExtra("native_rendering", shortcut.getRendererNative());
        startActivity(intent);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        sharedPreferences = PreferenceManager.getDefaultSharedPreferences(this);

        // Persist the default value on first run so all other components
        // (dialogs, fragments) read the correct value instead of their own default
        if (!sharedPreferences.contains("dark_mode")) {
            sharedPreferences.edit().putBoolean("dark_mode", true).apply();
        }

        isDarkMode = sharedPreferences.getBoolean("dark_mode", true);

        if (isDarkMode) {
            AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_YES);
            setTheme(R.style.AppTheme_Dark);
        } else {
            AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_NO);
            setTheme(R.style.AppTheme);
        }

        super.onCreate(savedInstanceState);
        com.winlator.cmod.ui.UiStrings.install(this);
        com.winlator.cmod.ui.toast.ForegroundActivityTracker.install(getApplication());
        orientationLocked = sharedPreferences.getBoolean(PREF_ORIENTATION_LOCKED, false);
        orientationMode = sharedPreferences.getString(PREF_ORIENTATION_MODE, ORIENTATION_MODE_AUTO);
        if (!ORIENTATION_MODE_VERTICAL.equals(orientationMode) && !ORIENTATION_MODE_HORIZONTAL.equals(orientationMode)) {
            orientationMode = ORIENTATION_MODE_AUTO;
        }
        if (orientationLocked || !ORIENTATION_MODE_AUTO.equals(orientationMode)) applyOrientationMode();
        applyImmersiveMode();

        if (!sharedPreferences.getBoolean(OnboardingActivity.PREF_ONBOARDING_COMPLETE, false)) {
            startActivity(new Intent(this, OnboardingActivity.class));
            finish();
            return;
        }

        notificationService = new Intent(this, NotificationService.class);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && (Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(this, android.Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED))
            createNotificationChannel();

        setContentView(R.layout.main_activity);

        int initialBg = com.winlator.cmod.ui.theme.WinlatorLegacyTheme.background(this);
        boolean initialLight = com.winlator.cmod.ui.theme.WinlatorLegacyTheme.isLight(this);
        getWindow().getDecorView().setBackgroundColor(initialBg);
        View rootContainer = findViewById(R.id.MainRootContainer);
        if (rootContainer != null) rootContainer.setBackgroundColor(initialBg);
        View fragmentContainer = findViewById(R.id.FLFragmentContainer);
        fragmentContainerView = fragmentContainer;
        if (fragmentContainer != null) fragmentContainer.setBackgroundColor(initialBg);
        persistentHeaderView = findViewById(R.id.PrismPersistentHeader);
        if (persistentHeaderView != null) {
            prismShellController.setOnLayoutSync((visible, onArtwork, heightPx) -> {
                syncPersistentHeaderLayout(visible, onArtwork, heightPx);
                return kotlin.Unit.INSTANCE;
            });
            com.winlator.cmod.ui.PrismPersistentHeaderHost.attach(this, persistentHeaderView, prismShellController);
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            getWindow().setStatusBarColor(initialBg);
            getWindow().setNavigationBarColor(initialBg);
        }
        androidx.core.view.WindowInsetsControllerCompat insetsCtrl =
                new androidx.core.view.WindowInsetsControllerCompat(getWindow(), getWindow().getDecorView());
        insetsCtrl.setAppearanceLightStatusBars(initialLight);
        insetsCtrl.setAppearanceLightNavigationBars(initialLight);

        mainToolbar = findViewById(R.id.Toolbar);
        if (mainToolbar != null) mainToolbar.setVisibility(View.GONE);
        setSupportActionBar((androidx.appcompat.widget.Toolbar) mainToolbar);
        ActionBar actionBar = getSupportActionBar();
        if (actionBar != null) {
            actionBar.setDisplayHomeAsUpEnabled(false);
        }

        File winlatorDir = new File(com.winlator.cmod.core.PrismPaths.defaultWinlatorPath());
        if (!winlatorDir.exists())
            winlatorDir.mkdirs();

        containerManager = new ContainerManager(this);

        Intent intent = getIntent();
        editInputControls = intent.getBooleanExtra("edit_input_controls", false);
        if (editInputControls) {
            selectedProfileId = intent.getIntExtra("selected_profile_id", 0);
            if (actionBar != null) {
                actionBar.setDisplayHomeAsUpEnabled(true);
                actionBar.setHomeAsUpIndicator(R.drawable.ui_ic_back);
            }
            navigateToMainDestination(R.id.main_menu_input_controls);
        } else {
            int selectedMenuItemId = intent.getIntExtra("selected_menu_item_id", 0);
            int menuItemId;
            if (selectedMenuItemId > 0) {
                menuItemId = selectedMenuItemId;
            } else {
                String startPageMode = com.winlator.cmod.ui.settings.StartPageSettings.getMode(this);
                boolean hasShortcuts = false;
                if (com.winlator.cmod.ui.settings.StartPageSettings.MODE_AUTO.equals(startPageMode)) {
                    List<Shortcut> shortcuts = containerManager.loadShortcuts();
                    hasShortcuts = shortcuts != null && !shortcuts.isEmpty();
                }
                menuItemId = com.winlator.cmod.ui.settings.StartPageSettings.resolveStartDestination(startPageMode, hasShortcuts);
            }

            if (actionBar != null) actionBar.setDisplayHomeAsUpEnabled(false);
            navigateToMainDestination(menuItemId);

            boolean installingImageFs = ImageFsInstaller.installIfNeeded(this, () -> requestAppPermissions());
            if (!installingImageFs) {
                if (Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(this, android.Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)
                    startForegroundService(notificationService);
            }

            final boolean isFreshCreate = savedInstanceState == null;
            if (com.winlator.cmod.ui.PrismSupportNoticeDialog.shouldShowOnLaunch(
                    com.winlator.cmod.ui.PrismSupportNoticeDialog.isStartupSuppressed(this),
                    isFreshCreate,
                    false,
                    selectedMenuItemId,
                    false,
                    installingImageFs)) {
                getWindow().getDecorView().post(() -> com.winlator.cmod.ui.PrismSupportNoticeDialog.showIfNeededOnLaunch(
                        MainActivity.this,
                        isFreshCreate,
                        false,
                        selectedMenuItemId,
                        false,
                        installingImageFs));
            }
        }
    }

    private void showAllFilesAccessDialog() {
        new AlertDialog.Builder(this)
                .setTitle(com.winlator.cmod.ui.UiStrings.get(com.winlator.cmod.R.string.ui_all_files_access_required))
                .setMessage(com.winlator.cmod.ui.UiStrings.get(com.winlator.cmod.R.string.ui_in_order_to_grant_access_to_additional_storage_devices_such_as_us))
                .setPositiveButton(com.winlator.cmod.ui.UiStrings.get(com.winlator.cmod.R.string.ui_okay), (dialog, which) -> {
                    Intent intent = new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION);
                    intent.setData(Uri.parse("package:" + getPackageName()));
                    startActivity(intent);
                })
                .setNegativeButton(com.winlator.cmod.ui.UiStrings.get(com.winlator.cmod.R.string.cancel), null)
                .show();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);

        if (requestCode == PERMISSION_POST_NOTIFICATIONS_REQUEST_CODE) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED)
                startForegroundService(notificationService);
        } else if (requestCode == PERMISSION_WRITE_EXTERNAL_STORAGE_REQUEST_CODE) {
            boolean granted = grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED;
            boolean hasManageAllFiles = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
                    && Environment.isExternalStorageManager();
            if (granted || hasManageAllFiles)
                requestAppPermissions();
            else
                finish();
        }
    }

    @Override
    public void onBackPressed() {
        if (getOnBackPressedDispatcher().hasEnabledCallbacks()) {
            super.onBackPressed();
            return;
        }
        FragmentManager fragmentManager = getSupportFragmentManager();
        if (fragmentManager.getBackStackEntryCount() > 0) {
            fragmentManager.popBackStack();
            return;
        }
        if (editInputControls) {
            super.onBackPressed();
            return;
        }
        finish();
    }

    private void requestAppPermissions() {
        boolean hasWritePermission = ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED;
        boolean hasReadPermission = ContextCompat.checkSelfPermission(this, Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED;
        boolean hasManageAllFiles = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && Environment.isExternalStorageManager();
        boolean hasManageStoragePermission = Build.VERSION.SDK_INT < Build.VERSION_CODES.R || hasManageAllFiles;
        boolean hasPostNotificationPermission = Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(this, android.Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED;

        if ((!hasWritePermission || !hasReadPermission)
                && (!hasManageAllFiles || !legacyStoragePermissionPrompted)) {
            legacyStoragePermissionPrompted = true;
            String[] permissions = new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE, Manifest.permission.READ_EXTERNAL_STORAGE};
            ActivityCompat.requestPermissions(this, permissions, PERMISSION_WRITE_EXTERNAL_STORAGE_REQUEST_CODE);
            return;
        }

        if (!hasPostNotificationPermission) {
            createNotificationChannel();
            String[] permissions = new String[]{Manifest.permission.POST_NOTIFICATIONS};
            ActivityCompat.requestPermissions(this, permissions, PERMISSION_POST_NOTIFICATIONS_REQUEST_CODE);
        }

        if (!hasManageStoragePermission) {
            showAllFilesAccessDialog();
        }
    }

    public boolean isAutoOrientationEnabled() {
        return !orientationLocked && ORIENTATION_MODE_AUTO.equals(orientationMode);
    }

    public void setAutoOrientationMode() {
        orientationLocked = false;
        orientationMode = ORIENTATION_MODE_AUTO;
        persistOrientationPreferences();
        applyOrientationMode();
    }

    public boolean isOrientationLocked() {
        return orientationLocked;
    }

    public boolean isVerticalModeEnabled() {
        return ORIENTATION_MODE_VERTICAL.equals(orientationMode);
    }

    public boolean isHorizontalModeEnabled() {
        return ORIENTATION_MODE_HORIZONTAL.equals(orientationMode);
    }

    public boolean toggleOrientationLock() {
        orientationLocked = !orientationLocked;
        if (orientationLocked) orientationMode = ORIENTATION_MODE_AUTO;
        persistOrientationPreferences();
        applyOrientationMode();
        return orientationLocked;
    }

    public boolean toggleVerticalMode() {
        orientationMode = isVerticalModeEnabled() ? ORIENTATION_MODE_AUTO : ORIENTATION_MODE_VERTICAL;
        orientationLocked = false;
        persistOrientationPreferences();
        applyOrientationMode();
        return isVerticalModeEnabled();
    }

    public boolean toggleHorizontalMode() {
        orientationMode = isHorizontalModeEnabled() ? ORIENTATION_MODE_AUTO : ORIENTATION_MODE_HORIZONTAL;
        orientationLocked = false;
        persistOrientationPreferences();
        applyOrientationMode();
        return isHorizontalModeEnabled();
    }

    private void persistOrientationPreferences() {
        sharedPreferences.edit()
                .putBoolean(PREF_ORIENTATION_LOCKED, orientationLocked)
                .putString(PREF_ORIENTATION_MODE, orientationMode)
                .apply();
    }

    public static int resolveRequestedOrientation(String mode, boolean locked) {
        if (ORIENTATION_MODE_VERTICAL.equals(mode)) {
            return ActivityInfo.SCREEN_ORIENTATION_PORTRAIT;
        }
        if (ORIENTATION_MODE_HORIZONTAL.equals(mode)) {
            return ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE;
        }
        return locked
                ? ActivityInfo.SCREEN_ORIENTATION_LOCKED
                : ActivityInfo.SCREEN_ORIENTATION_USER;
    }

    private void applyOrientationMode() {
        setRequestedOrientation(resolveRequestedOrientation(orientationMode, orientationLocked));
        invalidateOptionsMenu();
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem menuItem) {
        if (menuItem.getItemId() == android.R.id.home) {
            Fragment current = getSupportFragmentManager().findFragmentById(R.id.FLFragmentContainer);
            if (current instanceof com.winlator.cmod.steam.SteamGameDetailFragment
                    || current instanceof GameDetailFragment
                    || current instanceof ContainerOverviewFragment
                    || current instanceof ContainerSectionFragment
                    || current instanceof ContainerCreateComposeFragment) {
                onBackPressed();
                return true;
            }
            if (editInputControls) {
                onBackPressed();
                return true;
            }

            return true;
        } else {
            return super.onOptionsItemSelected(menuItem);
        }
    }

    public void toggleDrawer() {
    }

    public com.winlator.cmod.ui.PrismShellController getPrismShellController() {
        return prismShellController;
    }

    private void syncPersistentHeaderLayout(boolean visible, boolean onArtwork, int heightPx) {
        // Keep persistentHeaderView mounted and FLFragmentContainer full-bleed (paddingTop = 0)
        // permanently: each main tab reserves its own header spacer via PrismShellHeaderSpacer,
        // so pushing/popping full-bleed detail pages never triggers a root layout jump.
        if (persistentHeaderView != null && persistentHeaderView.getVisibility() != View.VISIBLE) {
            persistentHeaderView.setVisibility(View.VISIBLE);
        }
        if (fragmentContainerView != null && fragmentContainerView.getPaddingTop() != 0) {
            fragmentContainerView.setPadding(
                    fragmentContainerView.getPaddingLeft(),
                    0,
                    fragmentContainerView.getPaddingRight(),
                    fragmentContainerView.getPaddingBottom());
        }
    }

    private static int tabIndexForMenuId(int menuItemId) {
        if (menuItemId == R.id.main_menu_shortcuts) return 0;
        if (menuItemId == R.id.main_menu_containers) return 1;
        if (menuItemId == R.id.main_menu_input_controls) return 2;
        if (menuItemId == R.id.main_menu_settings) return 3;
        if (menuItemId == R.id.main_menu_file_manager) return 4;
        return -1;
    }

    public void navigateToMainDestination(int itemId) {
        if (itemId == R.id.main_menu_about) {
            showAboutDialog();
            return;
        }
        if (itemId == R.id.main_menu_steam) {
            com.winlator.cmod.steam.SteamLibrary.showMenu(this);
            return;
        }

        setDetailMode(false);
        prismShellController.setSelectedDestination(itemId);
        FragmentManager fragmentManager = getSupportFragmentManager();
        if (fragmentManager.getBackStackEntryCount() > 0) {
            fragmentManager.popBackStack(null, FragmentManager.POP_BACK_STACK_INCLUSIVE);
        }

        int nextTabIndex = tabIndexForMenuId(itemId);
        boolean animateTransition = currentMainTabIndex >= 0 && nextTabIndex >= 0 && nextTabIndex != currentMainTabIndex;
        boolean reverse = currentMainTabIndex >= 0 && nextTabIndex >= 0 && nextTabIndex < currentMainTabIndex;
        currentMainTabIndex = nextTabIndex;

        switch (itemId) {
            case R.id.main_menu_shortcuts:
                show(new ShortcutsFragment(), reverse, animateTransition);
                break;
            case R.id.main_menu_containers:
                show(new ContainersFragment(), reverse, animateTransition);
                break;
            case R.id.main_menu_input_controls:
                show(InputControlsFragment.newInstance(selectedProfileId), reverse, animateTransition);
                break;
            case R.id.main_menu_file_manager:
                show(new FileManagerFragment(), reverse, animateTransition);
                break;
            case R.id.main_menu_settings:
                show(new SettingsFragment(), reverse, animateTransition);
                break;
        }
    }

    private boolean isLandscapeOrientation() {
        return getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
    }

    public boolean isEditInputControlsMode() {
        return editInputControls;
    }

    public void setBottomNavigationVisible(boolean visible) {
        // Zero-Bottom-Bar shell: bottom navigation has been removed.
    }

    public void setMainToolbarVisible(boolean visible) {
        if (mainToolbar == null) return;
        mainToolbar.setVisibility((visible && detailMode && !isLandscapeOrientation()) ? View.VISIBLE : View.GONE);
    }

    private void applyImmersiveMode() {
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                        | View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) applyImmersiveMode();
    }

    public void setDetailMode(boolean detail) {
        setDetailMode(detail, detail);
    }

    public void setDetailMode(boolean detail, boolean showLegacyToolbar) {
        this.detailMode = detail;
        setBottomNavigationVisible(false);
        setMainToolbarVisible(detail && showLegacyToolbar);
        prismShellController.setVisible(!detail);
        ActionBar actionBar = getSupportActionBar();
        if (actionBar != null) {
            actionBar.setDisplayHomeAsUpEnabled(detail && showLegacyToolbar);
            if (detail && showLegacyToolbar) actionBar.setHomeAsUpIndicator(R.drawable.ui_ic_back);
        }
    }

    private void show(Fragment fragment, boolean reverse) {
        show(fragment, reverse, true);
    }

    private void show(Fragment fragment, boolean reverse, boolean animate) {
        FragmentManager fragmentManager = getSupportFragmentManager();
        androidx.fragment.app.FragmentTransaction tx = fragmentManager.beginTransaction().setReorderingAllowed(true);
        if (animate) {
            tx.setCustomAnimations(
                    reverse ? R.anim.prism_tab_enter_left : R.anim.prism_tab_enter_right,
                    reverse ? R.anim.prism_tab_exit_right : R.anim.prism_tab_exit_left
            );
        }
        tx.replace(R.id.FLFragmentContainer, fragment).commit();
    }

    public void showAboutDialog() {
        com.winlator.cmod.ui.PrismAboutDialog.show(this);
    }

    @Override
    public boolean onKeyDown(int keyCode, android.view.KeyEvent event) {
        if (!detailMode && (keyCode == android.view.KeyEvent.KEYCODE_BUTTON_L1
                || keyCode == android.view.KeyEvent.KEYCODE_BUTTON_R1)) {
            int[] tabs = new int[] {
                    R.id.main_menu_shortcuts,
                    R.id.main_menu_containers,
                    R.id.main_menu_input_controls,
                    R.id.main_menu_settings
            };
            int cur = Math.max(0, Math.min(tabs.length - 1, currentMainTabIndex));
            int delta = (keyCode == android.view.KeyEvent.KEYCODE_BUTTON_R1) ? 1 : -1;
            int next = (cur + delta + tabs.length) % tabs.length;
            navigateToMainDestination(tabs[next]);
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    @Override
    public void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == OPEN_IMAGE_REQUEST_CODE && resultCode == RESULT_OK) {
            Bitmap bitmap = ImageUtils.getBitmapFromUri(this, data.getData(), 1280);
            if (bitmap == null) return;
            File userWallpaperFile = WineThemeManager.getUserWallpaperFile(this);
            ImageUtils.save(bitmap, userWallpaperFile, Bitmap.CompressFormat.PNG, 100);
        }
    }
}
