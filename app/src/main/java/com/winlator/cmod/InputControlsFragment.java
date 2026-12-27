package com.winlator.cmod;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.ActionBar;
import androidx.appcompat.app.AppCompatActivity;
import androidx.compose.ui.platform.ComposeView;
import androidx.fragment.app.Fragment;
import androidx.preference.PreferenceManager;

import com.winlator.cmod.contentdialog.ContentDialog;
import com.winlator.cmod.core.AppUtils;
import com.winlator.cmod.core.FileUtils;
import com.winlator.cmod.core.HttpUtils;
import com.winlator.cmod.inputcontrols.ControlsProfile;
import com.winlator.cmod.inputcontrols.ExternalController;
import com.winlator.cmod.inputcontrols.InputControlsManager;
import com.winlator.cmod.inputcontrols.PrismControlsConfig;
import com.winlator.cmod.inputcontrols.PrismTouchConfig;
import com.winlator.cmod.ui.inputcontrols.InputControllerItem;
import com.winlator.cmod.ui.inputcontrols.InputControlsCallbacks;
import com.winlator.cmod.ui.inputcontrols.InputControlsComposeHost;
import com.winlator.cmod.ui.inputcontrols.InputControlsModel;
import com.winlator.cmod.ui.inputcontrols.InputProfileItem;
import com.winlator.cmod.widget.InputControlsView;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

public class InputControlsFragment extends Fragment {
    private static final String INPUT_CONTROLS_URL =
            "https://raw.githubusercontent.com/brunodev85/winlator/main/input_controls/%s";
    private static final String ARG_SELECTED_PROFILE_ID = "selected_profile_id";
    private static final String PREF_LAST_PROFILE_ID = "prism_last_controls_profile_id";

    private final Object profileImportLock = new Object();
    private InputControlsManager manager;
    private ControlsProfile currentProfile;
    private SharedPreferences preferences;
    private ComposeView composeView;
    private ArrayList<ExternalController> visibleControllers = new ArrayList<>();
    private int selectedProfileId;

    public InputControlsFragment() {
    }

    public static InputControlsFragment newInstance(int selectedProfileId) {
        InputControlsFragment fragment = new InputControlsFragment();
        Bundle args = new Bundle();
        args.putInt(ARG_SELECTED_PROFILE_ID, selectedProfileId);
        fragment.setArguments(args);
        return fragment;
    }

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setHasOptionsMenu(false);
        manager = new InputControlsManager(requireContext());
        selectedProfileId = getArguments() != null
                ? getArguments().getInt(ARG_SELECTED_PROFILE_ID, 0)
                : 0;
        preferences = PreferenceManager.getDefaultSharedPreferences(requireContext());
    }

    @Nullable
    @Override
    public View onCreateView(
            @NonNull LayoutInflater inflater,
            @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState
    ) {
        Context context = requireContext();
        currentProfile = resolveInitialProfile();
        composeView = InputControlsComposeHost.create(context, buildModel(), createCallbacks());
        return composeView;
    }

    @Nullable
    private ControlsProfile resolveInitialProfile() {
        if (selectedProfileId > 0) {
            ControlsProfile explicit = manager.getProfile(selectedProfileId);
            if (explicit != null) return explicit;
        }
        int lastId = preferences != null ? preferences.getInt(PREF_LAST_PROFILE_ID, 0) : 0;
        if (lastId > 0) {
            ControlsProfile saved = manager.getProfile(lastId);
            if (saved != null) return saved;
        }
        ArrayList<ControlsProfile> all = manager.getProfiles();
        return all.isEmpty() ? null : all.get(0);
    }

    private void rememberSelectedProfile(@Nullable ControlsProfile profile) {
        if (preferences != null) {
            preferences.edit().putInt(PREF_LAST_PROFILE_ID, profile != null ? profile.id : 0).apply();
        }
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        if (getActivity() instanceof AppCompatActivity) {
            ActionBar actionBar = ((AppCompatActivity) getActivity()).getSupportActionBar();
            if (actionBar != null) actionBar.setTitle(R.string.input_controls);
        }
    }

    @Nullable
    private MainActivity getAttachedMainActivity() {
        if (!isAdded()) return null;
        Activity activity = getActivity();
        return activity instanceof MainActivity ? (MainActivity) activity : null;
    }

    @Override
    public void onStart() {
        super.onStart();
        if (getActivity() instanceof MainActivity) ((MainActivity) getActivity()).setDetailMode(false);
        refreshCompose();
    }

    @Override
    public void onDestroyView() {
        composeView = null;
        super.onDestroyView();
    }

    @Override
    public void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != MainActivity.OPEN_FILE_REQUEST_CODE
                || resultCode != Activity.RESULT_OK || data == null) return;
        if (!isAdded()) return;
        Context context = getContext();
        if (context == null) return;

        ArrayList<Uri> uris = new ArrayList<>();
        ClipData clipData = data.getClipData();
        if (clipData != null) {
            for (int i = 0; i < clipData.getItemCount(); i++) {
                Uri uri = clipData.getItemAt(i).getUri();
                if (uri != null && !uris.contains(uri)) uris.add(uri);
            }
        } else if (data.getData() != null) {
            uris.add(data.getData());
        }

        ControlsProfile lastImported = null;
        int failed = 0;
        for (Uri uri : uris) {
            try {
                ControlsProfile imported = manager.importProfile(
                        new JSONObject(FileUtils.readString(context, uri)));
                if (imported != null) lastImported = imported;
                else failed++;
            } catch (Exception e) {
                failed++;
            }
        }
        if (lastImported != null) {
            currentProfile = lastImported;
            rememberSelectedProfile(currentProfile);
            refreshCompose();
        }
        if (failed > 0 && isAdded()) {
            String message = getString(R.string.unable_to_import_profile);
            if (uris.size() > 1) message += " (" + failed + "/" + uris.size() + ")";
            AppUtils.showToast(context, message);
        }
    }

    private InputControlsCallbacks createCallbacks() {
        return new InputControlsCallbacks() {
            @Override
            public void onProfileSelected(int profileId) {
                currentProfile = profileId > 0 ? manager.getProfile(profileId) : null;
                rememberSelectedProfile(currentProfile);
                refreshCompose();
            }

            @Override
            public void onOpacityChanged(int percent) {
                int snapped = Math.max(0, Math.min(100, Math.round(percent / 5.0f) * 5));
                preferences.edit().putFloat("overlay_opacity", snapped / 100.0f).apply();
                refreshCompose();
            }

            @Override
            public void onControlsStyleChanged(int style) {
                PrismControlsConfig.setStyle(preferences, style);
                refreshCompose();
            }

            @Override
            public void onIdleFadeChanged(boolean enabled) {
                PrismControlsConfig.setIdleFadeEnabled(preferences, enabled);
                refreshCompose();
            }

            @Override
            public void onSlideAcrossChanged(boolean enabled) {
                PrismControlsConfig.setSlideAcrossEnabled(preferences, enabled);
                refreshCompose();
            }

            @Override
            public void onHapticsChanged(boolean enabled) {
                PrismControlsConfig.setHapticsEnabled(preferences, enabled);
                refreshCompose();
            }

            @Override
            public void onTouchAssistPillChanged(boolean enabled) {
                PrismTouchConfig.setAssistPillEnabled(preferences, enabled);
                refreshCompose();
            }

            @Override
            public void onTouchLongPressRightClickChanged(boolean enabled) {
                PrismTouchConfig.setLongPressRightClickEnabled(preferences, enabled);
                refreshCompose();
            }

            @Override
            public void onTouchRippleChanged(boolean enabled) {
                PrismTouchConfig.setTouchRippleEnabled(preferences, enabled);
                refreshCompose();
            }

            @Override
            public void onCursorSpeedChanged(int percent) {
                int clamped = Math.max(10, Math.min(200, percent));
                preferences.edit().putFloat("cursor_speed", clamped / 100.0f).apply();
                refreshCompose();
            }

            @Override
            public void onCursorLockChanged(boolean enabled) {
                preferences.edit().putBoolean("cursor_lock", enabled).apply();
                refreshCompose();
            }

            @Override
            public void onAddProfile() {
                ContentDialog.prompt(requireContext(), R.string.profile_name, null, name -> {
                    currentProfile = manager.createProfile(name);
                    rememberSelectedProfile(currentProfile);
                    refreshCompose();
                });
            }

            @Override
            public void onEditProfile() {
                if (currentProfile == null) {
                    showNoProfileToast();
                    return;
                }
                ContentDialog.prompt(
                        requireContext(),
                        R.string.profile_name,
                        currentProfile.getName(),
                        name -> {
                            manager.renameProfile(currentProfile, name);
                            refreshCompose();
                        }
                );
            }

            @Override
            public void onDuplicateProfile() {
                if (currentProfile == null) {
                    showNoProfileToast();
                    return;
                }
                ContentDialog.confirm(
                        requireContext(),
                        R.string.do_you_want_to_duplicate_this_profile,
                        () -> {
                            currentProfile = manager.duplicateProfile(currentProfile);
                            rememberSelectedProfile(currentProfile);
                            refreshCompose();
                        }
                );
            }

            @Override
            public void onRemoveProfile() {
                if (currentProfile == null) {
                    showNoProfileToast();
                    return;
                }
                ContentDialog.confirm(
                        requireContext(),
                        R.string.do_you_want_to_remove_this_profile,
                        () -> {
                            manager.removeProfile(currentProfile);
                            ArrayList<ControlsProfile> remaining = manager.getProfiles();
                            currentProfile = remaining.isEmpty() ? null : remaining.get(0);
                            rememberSelectedProfile(currentProfile);
                            refreshCompose();
                        }
                );
            }

            @Override
            public void onImportProfile() {
                showImportOptions();
            }

            @Override
            public void onImportLocalProfile() {
                openProfileFile();
            }

            @Override
            public void onDownloadOnlineProfiles() {
                downloadProfileList();
            }

            @Override
            public void onExportProfile() {
                exportCurrentProfile();
            }

            @Override
            public void onOpenEditor() {
                openControlsEditor();
            }

            @Override
            public void onOpenController(int index) {
                openController(index);
            }

            @Override
            public void onToggleControllerBlocked(int index) {
                if (index < 0 || index >= visibleControllers.size()) return;
                String id = visibleControllers.get(index).getId();
                ExternalController.setBlocked(id, !ExternalController.isBlocked(id));
                refreshCompose();
            }

            @Override
            public void onRemoveController(int index) {
                removeController(index);
            }
        };
    }

    private InputControlsModel buildModel() {
        ArrayList<ControlsProfile> profiles = manager.getProfiles();
        if (currentProfile != null && manager.getProfile(currentProfile.id) == null) {
            currentProfile = profiles.isEmpty() ? null : profiles.get(0);
        }
        ArrayList<InputProfileItem> profileItems = new ArrayList<>();
        for (ControlsProfile profile : profiles) {
            profileItems.add(new InputProfileItem(profile.id, profile.getName(), profile.getElementCount()));
        }

        visibleControllers = collectVisibleControllers();
        ArrayList<InputControllerItem> controllerItems = new ArrayList<>();
        for (int index = 0; index < visibleControllers.size(); index++) {
            ExternalController controller = visibleControllers.get(index);
            controllerItems.add(new InputControllerItem(
                    index,
                    controller.getName(),
                    controller.getControllerBindingCount(),
                    controller.isConnected(),
                    ExternalController.isBlocked(controller.getId())
            ));
        }

        int opacity = Math.round(preferences.getFloat(
                "overlay_opacity",
                InputControlsView.DEFAULT_OVERLAY_OPACITY
        ) * 100.0f);
        int cursorSpeedPercent = Math.round(preferences.getFloat("cursor_speed", 1.0f) * 100.0f);
        boolean cursorLockEnabled = preferences.getBoolean("cursor_lock", true);
        return new InputControlsModel(
                profileItems,
                currentProfile != null ? currentProfile.id : 0,
                opacity,
                controllerItems,
                PrismControlsConfig.getStyle(preferences),
                PrismControlsConfig.isIdleFadeEnabled(preferences),
                PrismControlsConfig.isSlideAcrossEnabled(preferences),
                PrismControlsConfig.isHapticsEnabled(preferences),
                PrismTouchConfig.isAssistPillEnabled(preferences),
                PrismTouchConfig.isLongPressRightClickEnabled(preferences),
                PrismTouchConfig.isTouchRippleEnabled(preferences),
                cursorSpeedPercent,
                cursorLockEnabled
        );
    }

    private ArrayList<ExternalController> collectVisibleControllers() {
        ArrayList<ExternalController> controllers = currentProfile != null
                ? currentProfile.loadControllers()
                : new ArrayList<>();
        for (ExternalController connected : ExternalController.getControllers(true)) {
            if (!controllers.contains(connected)) controllers.add(connected);
        }
        return controllers;
    }

    private void refreshCompose() {
        if (composeView != null && manager != null && preferences != null) {
            InputControlsComposeHost.update(composeView, buildModel());
        }
    }

    private void showNoProfileToast() {
        AppUtils.showToast(requireContext(), R.string.no_profile_selected);
    }

    private void showImportOptions() {
        String[] options = {
                getString(R.string.prism_ctrl_import_local),
                getString(R.string.prism_ctrl_import_online)
        };
        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.import_profile)
                .setItems(options, (dialog, which) -> {
                    if (which == 0) openProfileFile();
                    else downloadProfileList();
                })
                .show();
    }

    private void openProfileFile() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        requireActivity().startActivityFromFragment(
                this,
                intent,
                MainActivity.OPEN_FILE_REQUEST_CODE
        );
    }

    private void exportCurrentProfile() {
        if (currentProfile == null) {
            showNoProfileToast();
            return;
        }
        File exportedFile = manager.exportProfile(currentProfile);
        if (exportedFile != null) {
            AppUtils.showToast(
                    requireContext(),
                    getString(R.string.profile_exported_to) + " " + exportedFile.getPath()
            );
        }
    }

    private void openControlsEditor() {
        if (currentProfile == null) {
            showNoProfileToast();
            return;
        }
        Intent intent = new Intent(requireContext(), ControlsEditorActivity.class);
        intent.putExtra("profile_id", currentProfile.id);
        startActivity(intent);
        requireActivity().overridePendingTransition(R.anim.winz_screen_enter, R.anim.winz_screen_exit);
    }

    private void openController(int index) {
        if (currentProfile == null) {
            showNoProfileToast();
            return;
        }
        if (index < 0 || index >= visibleControllers.size()) return;
        ExternalController controller = visibleControllers.get(index);
        if (ExternalController.isBlocked(controller.getId())) return;
        Intent intent = new Intent(requireContext(), ExternalControllerBindingsActivity.class);
        intent.putExtra("profile_id", currentProfile.id);
        intent.putExtra("controller_id", controller.getId());
        startActivity(intent);
        requireActivity().overridePendingTransition(R.anim.winz_screen_enter, R.anim.winz_screen_exit);
    }

    private void removeController(int index) {
        if (currentProfile == null || index < 0 || index >= visibleControllers.size()) return;
        ExternalController controller = visibleControllers.get(index);
        ContentDialog.confirm(
                requireContext(),
                R.string.do_you_want_to_remove_this_controller,
                () -> {
                    currentProfile.removeController(controller);
                    currentProfile.save();
                    refreshCompose();
                }
        );
    }

    private void downloadSelectedProfiles(String[] items, ArrayList<Integer> positions) {
        MainActivity activity = getAttachedMainActivity();
        if (activity == null) return;
        activity.preloaderDialog.show(R.string.downloading_file);
        AtomicInteger processedItemCount = new AtomicInteger();
        AtomicReference<ControlsProfile> lastDownloaded = new AtomicReference<>();

        for (int position : positions) {
            HttpUtils.download(String.format(INPUT_CONTROLS_URL, items[position]), content -> {
                if (!isAdded()) return;
                try {
                    if (content != null) {
                        ControlsProfile imported;
                        synchronized (profileImportLock) {
                            imported = manager.importProfile(new JSONObject(content));
                        }
                        if (imported != null) lastDownloaded.set(imported);
                    }
                }
                catch (JSONException ignored) {
                }
                if (processedItemCount.incrementAndGet() == positions.size()) {
                    activity.runOnUiThread(() -> {
                        activity.preloaderDialog.close();
                        MainActivity attached = getAttachedMainActivity();
                        if (attached != activity || activity.isFinishing() || activity.isDestroyed()) return;
                        ControlsProfile newest = lastDownloaded.get();
                        if (newest != null) {
                            currentProfile = newest;
                            rememberSelectedProfile(currentProfile);
                        }
                        refreshCompose();
                    });
                }
            });
        }
    }

    private void downloadProfileList() {
        MainActivity activity = getAttachedMainActivity();
        if (activity == null) return;
        activity.preloaderDialog.show(R.string.loading);
        HttpUtils.download(String.format(INPUT_CONTROLS_URL, "index.txt"), content ->
                activity.runOnUiThread(() -> {
                    activity.preloaderDialog.close();
                    MainActivity attached = getAttachedMainActivity();
                    if (attached != activity || activity.isFinishing() || activity.isDestroyed()) return;
                    if (content == null) {
                        AppUtils.showToast(activity, R.string.unable_to_load_profile_list);
                        return;
                    }
                    String[] items = content.split("\\n");
                    ContentDialog.showMultipleChoiceList(
                            activity,
                            R.string.import_profile,
                            items,
                            positions -> {
                                if (!positions.isEmpty()) {
                                    ContentDialog.confirm(
                                            activity,
                                            R.string.do_you_want_to_download_the_selected_profiles,
                                            () -> downloadSelectedProfiles(items, positions)
                                    );
                                }
                            }
                    );
                })
        );
    }
}

