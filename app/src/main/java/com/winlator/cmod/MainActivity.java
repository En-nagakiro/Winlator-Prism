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
import android.os.StatFs;
import android.provider.Settings;
import android.text.Html;
import android.text.format.Formatter;
import android.text.SpannableString;
import android.text.method.LinkMovementMethod;
import android.text.style.ForegroundColorSpan;
import android.util.Log;
import android.view.MenuItem;
import android.view.View;
import android.widget.TextView;
import android.widget.ProgressBar;
import android.app.NotificationChannel;
import android.app.NotificationManager;

import androidx.annotation.IntRange;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.ActionBar;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.core.view.GravityCompat;
import androidx.drawerlayout.widget.DrawerLayout;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.preference.PreferenceManager;

import com.google.android.material.navigation.NavigationView;
import com.google.android.material.bottomnavigation.BottomNavigationView;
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

public class MainActivity extends AppCompatActivity implements NavigationView.OnNavigationItemSelectedListener {
    public static final @IntRange(from = 1, to = 19) byte CONTAINER_PATTERN_COMPRESSION_LEVEL = 9;
    public static final int PERMISSION_WRITE_EXTERNAL_STORAGE_REQUEST_CODE = 500;
    public static final int PERMISSION_POST_NOTIFICATIONS_REQUEST_CODE = 501;
    public static final byte OPEN_FILE_REQUEST_CODE = 2;
    public static final byte EDIT_INPUT_CONTROLS_REQUEST_CODE = 3;
    public static final byte OPEN_DIRECTORY_REQUEST_CODE = 4;
    public static final byte OPEN_IMAGE_REQUEST_CODE = 5;
    public static final String NOTIFICATION_CHANNEL_ID = "Winlator";
    public static final int NOTIFICATION_ID = 100;
    private static final String ORIENTATION_MODE_AUTO = "auto";
    private static final String ORIENTATION_MODE_VERTICAL = "vertical";
    private static final String ORIENTATION_MODE_HORIZONTAL = "horizontal";
    private DrawerLayout drawerLayout;
    private NavigationView navigationView;
    private BottomNavigationView bottomNavigation;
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
    private boolean syncingBottomNavigation;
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
        com.winlator.cmod.stores.StoreSessions.resumeForLibrary();
        com.winlator.cmod.core.PrismCrashRecovery.showIfPending(this);
    }

    public void relaunchShortcutFromRecovery(@NonNull Shortcut shortcut) {
        if (shortcut.container == null || shortcut.file == null) return;
        Fragment current = getSupportFragmentManager().findFragmentById(R.id.FLFragmentContainer);
        if (current instanceof ShortcutsFragment) {
            ((ShortcutsFragment) current).loadShortcutsList();
        }
        if (!XrActivity.isEnabled(this)) {
            Intent intent = new Intent(this, XServerDisplayActivity.class);
            intent.putExtra("container_id", shortcut.container.id);
            intent.putExtra("shortcut_path", shortcut.file.getAbsolutePath());
            intent.putExtra("shortcut_name", shortcut.name);
            intent.putExtra("disableXinput", shortcut.getExtra("disableXinput", "0"));
            intent.putExtra("native_rendering", shortcut.getRendererNative());
            startActivity(intent);
        } else {
            XrActivity.openIntent(this, shortcut.container.id, shortcut.file.getAbsolutePath());
        }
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

        boolean isBigPictureModeEnabled = sharedPreferences.getBoolean("enable_big_picture_mode", false);

        if (isBigPictureModeEnabled) {
            Intent intent = new Intent(MainActivity.this, BigPictureActivity.class);
            startActivity(intent);
        }

        setContentView(R.layout.main_activity);

        drawerLayout = findViewById(R.id.DrawerLayout);
        navigationView = findViewById(R.id.NavigationView);
        navigationView.setNavigationItemSelectedListener(this);
        navigationView.setBackgroundColor(Color.parseColor("#0B0D12"));
        drawerLayout.setDrawerLockMode(DrawerLayout.LOCK_MODE_LOCKED_CLOSED);

        bottomNavigation = findViewById(R.id.BottomNavigation);
        bottomNavigation.setOnItemSelectedListener(item -> {
            if (syncingBottomNavigation) return true;
            int target;
            if (item.getItemId() == R.id.bottom_nav_library) target = R.id.main_menu_shortcuts;
            else if (item.getItemId() == R.id.bottom_nav_containers) target = R.id.main_menu_containers;
            else if (item.getItemId() == R.id.bottom_nav_controls) target = R.id.main_menu_input_controls;
            else if (item.getItemId() == R.id.bottom_nav_settings) target = R.id.main_menu_settings;
            else return false;
            MenuItem destination = navigationView.getMenu().findItem(target);
            navigationView.setCheckedItem(target);
            return onNavigationItemSelected(destination);
        });
        updateStorageFooter();
        int initialBg = com.winlator.cmod.ui.theme.WinlatorLegacyTheme.background(this);
        boolean initialLight = com.winlator.cmod.ui.theme.WinlatorLegacyTheme.isLight(this);
        getWindow().getDecorView().setBackgroundColor(initialBg);
        drawerLayout.setBackgroundColor(initialBg);
        if (drawerLayout.getChildCount() > 0) drawerLayout.getChildAt(0).setBackgroundColor(initialBg);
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
        if (bottomNavigation != null) bottomNavigation.setVisibility(View.GONE);
        if (mainToolbar != null) mainToolbar.setVisibility(View.GONE);
        setSupportActionBar((androidx.appcompat.widget.Toolbar) mainToolbar);
        ActionBar actionBar = getSupportActionBar();
        if (actionBar != null) {
            actionBar.setDisplayHomeAsUpEnabled(false);
        }

        setNavigationViewItemTextColor(navigationView, Color.WHITE);

        File winlatorDir = new File(SettingsFragment.DEFAULT_WINLATOR_PATH);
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
            onNavigationItemSelected(navigationView.getMenu().findItem(R.id.main_menu_input_controls));
            navigationView.setCheckedItem(R.id.main_menu_input_controls);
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
            onNavigationItemSelected(navigationView.getMenu().findItem(menuItemId));
            navigationView.setCheckedItem(menuItemId);
            selectBottomDestination(menuItemId);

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
                    isBigPictureModeEnabled,
                    installingImageFs)) {
                getWindow().getDecorView().post(() -> com.winlator.cmod.ui.PrismSupportNoticeDialog.showIfNeededOnLaunch(
                        MainActivity.this,
                        isFreshCreate,
                        false,
                        selectedMenuItemId,
                        isBigPictureModeEnabled,
                        installingImageFs));
            }
        }
    }

    private void updateStorageFooter() {
        TextView storageView = findViewById(R.id.TVStorageUsage);
        ProgressBar storageProgress = findViewById(R.id.PBStorageUsage);
        if (storageView == null || storageProgress == null) return;

        File storageRoot = Environment.getExternalStorageDirectory();
        StatFs statFs = new StatFs(storageRoot.getPath());
        long totalBytes = statFs.getTotalBytes();
        long freeBytes = statFs.getAvailableBytes();
        long usedBytes = Math.max(0, totalBytes - freeBytes);
        int usedPercent = totalBytes > 0 ? Math.min(100, Math.round((usedBytes * 100f) / totalBytes)) : 0;

        storageView.setText(Formatter.formatShortFileSize(this, usedBytes) + " / " + Formatter.formatShortFileSize(this, totalBytes));
        storageProgress.setProgress(usedPercent);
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
                    || current instanceof ContainerDetailFragment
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
        if (persistentHeaderView != null) {
            int desiredVisibility = visible ? View.VISIBLE : View.GONE;
            if (persistentHeaderView.getVisibility() != desiredVisibility) {
                persistentHeaderView.setVisibility(desiredVisibility);
            }
        }
        if (fragmentContainerView != null) {
            int topPad = (visible && !onArtwork) ? Math.max(0, heightPx) : 0;
            if (fragmentContainerView.getPaddingTop() != topPad) {
                fragmentContainerView.setPadding(
                        fragmentContainerView.getPaddingLeft(),
                        topPad,
                        fragmentContainerView.getPaddingRight(),
                        fragmentContainerView.getPaddingBottom());
            }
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

    @Override
    public boolean onNavigationItemSelected(@NonNull MenuItem item) {
        int itemId = item.getItemId();
        if (itemId == R.id.main_menu_about) {
            showAboutDialog();
            return true;
        }
        if (itemId == R.id.main_menu_steam) {
            com.winlator.cmod.steam.SteamLibrary.showMenu(this);
            return true;
        }

        setDetailMode(false);
        selectBottomDestination(itemId);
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
        return true;
    }


    private void selectBottomDestination(int menuItemId) {
        if (bottomNavigation == null) return;
        int bottomId = 0;
        if (menuItemId == R.id.main_menu_shortcuts) bottomId = R.id.bottom_nav_library;
        else if (menuItemId == R.id.main_menu_containers) bottomId = R.id.bottom_nav_containers;
        else if (menuItemId == R.id.main_menu_input_controls) bottomId = R.id.bottom_nav_controls;
        else if (menuItemId == R.id.main_menu_settings) bottomId = R.id.bottom_nav_settings;
        if (bottomId != 0 && bottomNavigation.getSelectedItemId() != bottomId) {
            syncingBottomNavigation = true;
            bottomNavigation.setSelectedItemId(bottomId);
            syncingBottomNavigation = false;
        }
    }

    private boolean isLandscapeOrientation() {
        return getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
    }

    public boolean isEditInputControlsMode() {
        return editInputControls;
    }

    public void setBottomNavigationVisible(boolean visible) {
        if (bottomNavigation == null) return;
        // Scheme B (Zero-Bottom-Bar Pure Gallery): bottom navigation stays hidden permanently.
        bottomNavigation.setVisibility(View.GONE);
    }

    public void setMainToolbarVisible(boolean visible) {
        if (mainToolbar == null) return;
        mainToolbar.setVisibility((visible && detailMode && !isLandscapeOrientation()) ? View.VISIBLE : View.GONE);
    }

    public void navigateToMainDestination(int menuItemId) {
        if (navigationView == null) return;
        MenuItem destination = navigationView.getMenu().findItem(menuItemId);
        if (destination == null) return;
        navigationView.setCheckedItem(menuItemId);
        onNavigationItemSelected(destination);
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
        this.detailMode = detail;
        setBottomNavigationVisible(false);
        setMainToolbarVisible(detail);
        prismShellController.setVisible(!detail);
        ActionBar actionBar = getSupportActionBar();
        if (actionBar != null) {
            actionBar.setDisplayHomeAsUpEnabled(detail);
            if (detail) actionBar.setHomeAsUpIndicator(R.drawable.ui_ic_back);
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
                    R.anim.prism_tab_exit
            );
        }
        tx.replace(R.id.FLFragmentContainer, fragment).commit();

        drawerLayout.closeDrawer(GravityCompat.START);
    }

    public void showAboutDialog() {
        com.winlator.cmod.ui.PrismAboutDialog.show(this);
    }

    private void setNavigationViewItemTextColor(NavigationView navigationView, int color) {
        for (int i = 0; i < navigationView.getMenu().size(); i++) {
            MenuItem menuItem = navigationView.getMenu().getItem(i);
            setMenuItemTextColor(menuItem, color);

            if (menuItem.hasSubMenu()) {
                for (int j = 0; j < menuItem.getSubMenu().size(); j++) {
                    MenuItem subMenuItem = menuItem.getSubMenu().getItem(j);
                    setMenuItemTextColor(subMenuItem, color);
                }
            }
        }
    }

    private void setMenuItemTextColor(MenuItem menuItem, int color) {
        SpannableString spanString = new SpannableString(menuItem.getTitle());
        spanString.setSpan(new ForegroundColorSpan(color), 0, spanString.length(), 0);
        menuItem.setTitle(spanString);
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
