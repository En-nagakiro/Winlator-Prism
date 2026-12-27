package com.winlator.cmod.session;

import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.FrameLayout;
import android.widget.Spinner;
import android.widget.Switch;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.winlator.cmod.MainActivity;
import com.winlator.cmod.R;
import com.winlator.cmod.XServerDisplayActivity;
import com.winlator.cmod.container.Container;
import com.winlator.cmod.container.Shortcut;
import com.winlator.cmod.core.AppUtils;
import com.winlator.cmod.display.AndroidDisplayInputSink;
import com.winlator.cmod.inputcontrols.ControlsProfile;
import com.winlator.cmod.inputcontrols.InputControlsManager;
import com.winlator.cmod.inputcontrols.PrismControlsConfig;
import com.winlator.cmod.widget.InputControlsView;
import com.winlator.cmod.widget.PrismLiveEditToolbar;
import com.winlator.cmod.widget.SeekBar;
import com.winlator.cmod.widget.TouchpadView;
import com.winlator.cmod.winhandler.WinHandler;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

/**
 * Manages virtual touchscreen InputControlsView overlay, profile selection,
 * sidebar controls binding, live overlay editor toolbar, touchscreen timeout,
 * and automatic hide/restore when a physical gamepad connects or disconnects.
 */
public final class SessionInputControlsBinder {
    private static final boolean DISABLE_TOUCHSCREEN_AUTO_HIDE = true;

    private final XServerDisplayActivity activity;
    private final Handler timeoutHandler = new Handler(Looper.getMainLooper());

    private InputControlsView inputControlsView;
    private InputControlsManager inputControlsManager;
    private PrismLiveEditToolbar liveEditToolbar;
    private Runnable editInputControlsCallback;
    private Runnable hideControlsRunnable;

    private boolean virtualControlsAutoHiddenByGamepad = false;
    private boolean userManuallyShowedControlsWithGamepad = false;
    private boolean syncingShowControlsSwitch = false;

    public SessionInputControlsBinder(@NonNull XServerDisplayActivity activity) {
        this.activity = activity;
    }

    @Nullable
    public InputControlsView getInputControlsView() {
        return inputControlsView;
    }

    @NonNull
    public Handler getTimeoutHandler() {
        return timeoutHandler;
    }

    @Nullable
    public Runnable getHideControlsRunnable() {
        return hideControlsRunnable;
    }

    public boolean isLiveEditing() {
        return liveEditToolbar != null;
    }

    public boolean finishLiveEditingIfActive() {
        if (liveEditToolbar != null) {
            liveEditToolbar.finishEditing();
            return true;
        }
        return false;
    }

    public void initManager(@NonNull SharedPreferences preferences) {
        hideControlsRunnable = () -> {
            if (DISABLE_TOUCHSCREEN_AUTO_HIDE) return;
            if (preferences.getBoolean("touchscreen_timeout_enabled", false)
                    && inputControlsView != null
                    && inputControlsView.getProfile() != null) {
                inputControlsView.setVisibility(View.GONE);
                Log.d("XServerDisplayActivity", "Touchscreen controls hidden after timeout.");
            }
        };
        inputControlsManager = new InputControlsManager(activity);
    }

    public void createAndAttachControlsView(
            @NonNull FrameLayout rootView,
            @NonNull SharedPreferences preferences,
            @NonNull TouchpadView touchpadView,
            @Nullable AndroidDisplayInputSink inputSink) {
        inputControlsView = new InputControlsView(activity, timeoutHandler, hideControlsRunnable);
        inputControlsView.setOverlayOpacity(
                preferences.getFloat("overlay_opacity", InputControlsView.DEFAULT_OVERLAY_OPACITY));
        inputControlsView.setCameraSensitivity(getControlsCameraSensitivity(preferences));
        inputControlsView.setTouchpadView(touchpadView);
        inputControlsView.setInputSink(inputSink);
        inputControlsView.setVisibility(View.GONE);
        rootView.addView(inputControlsView);
    }

    public float getControlsCameraSensitivity(@NonNull SharedPreferences preferences) {
        Shortcut shortcut = activity.getShortcut();
        if (shortcut != null) {
            String raw = shortcut.getExtra("controlsCameraSensitivity", "").trim();
            if (!raw.isEmpty()) {
                try {
                    return PrismControlsConfig.clampCameraSensitivity(Float.parseFloat(raw));
                } catch (NumberFormatException ignored) {}
            }
        }
        Container container = activity.getContainer();
        if (container != null) {
            String raw = container.getExtra("controlsCameraSensitivity", "").trim();
            if (!raw.isEmpty()) {
                try {
                    return PrismControlsConfig.clampCameraSensitivity(Float.parseFloat(raw));
                } catch (NumberFormatException ignored) {}
            }
        }
        return PrismControlsConfig.getCameraSensitivity(preferences);
    }

    public void setControlsCameraSensitivity(@NonNull SharedPreferences preferences, float value) {
        float clamped = PrismControlsConfig.clampCameraSensitivity(value);
        String formatted = String.format(Locale.US, "%.2f", clamped);
        Shortcut shortcut = activity.getShortcut();
        Container container = activity.getContainer();
        if (shortcut != null) {
            shortcut.putExtra("controlsCameraSensitivity", formatted);
            shortcut.saveData();
        } else if (container != null) {
            container.putExtra("controlsCameraSensitivity", formatted);
            container.saveData();
        }
        PrismControlsConfig.setCameraSensitivity(preferences, clamped);
        if (inputControlsView != null) {
            inputControlsView.setCameraSensitivity(clamped);
        }
    }

    @Nullable
    private ControlsProfile resolveShortcutControlsProfile(@Nullable Shortcut sc) {
        if (sc == null || inputControlsManager == null) return null;
        String controlsProfileIdStr = sc.getExtra("controlsProfile", "").trim();
        if (!controlsProfileIdStr.isEmpty()) {
            try {
                int id = Integer.parseInt(controlsProfileIdStr);
                if (id > 0) {
                    ControlsProfile byId = inputControlsManager.getProfile(id);
                    if (byId != null) return byId;
                }
            } catch (NumberFormatException ignored) {}
        }
        String profileKey = sc.getExtra("prismControlsProfileKey", "").trim();
        if (!profileKey.isEmpty()) {
            ControlsProfile byKey = inputControlsManager.getProfileByKey(profileKey);
            if (byKey != null) {
                if (!String.valueOf(byKey.id).equals(controlsProfileIdStr)) {
                    sc.putExtra("controlsProfile", String.valueOf(byKey.id));
                    sc.saveData();
                }
                return byKey;
            }
        }
        return null;
    }

    public static void persistShortcutControlsProfile(@Nullable Shortcut sc, @Nullable ControlsProfile profile) {
        if (sc == null) return;
        if (profile != null && profile.id > 0) {
            sc.putExtra("controlsProfile", String.valueOf(profile.id));
            String key = profile.getProfileKey();
            sc.putExtra("prismControlsProfileKey", (key != null && !key.trim().isEmpty()) ? key.trim() : null);
        } else {
            sc.putExtra("controlsProfile", null);
            sc.putExtra("prismControlsProfileKey", null);
        }
        sc.saveData();
    }

    public static int resolveSpinnerPositionForProfileId(@Nullable List<ControlsProfile> profiles, int targetProfileId) {
        return ControlsProfile.resolveSpinnerPositionForProfileId(profiles, targetProfileId);
    }

    public static int resolveSavedProfileIndex(
            @Nullable List<ControlsProfile> profiles,
            int savedProfileId,
            int savedProfileIndex) {
        if (profiles == null || profiles.isEmpty()) return -1;
        if (savedProfileId > 0) {
            for (int i = 0; i < profiles.size(); i++) {
                if (profiles.get(i).id == savedProfileId) return i;
            }
            return -1;
        }
        if (savedProfileIndex >= 0 && savedProfileIndex < profiles.size()) {
            return savedProfileIndex;
        }
        return -1;
    }

    public void applyInitialProfileFromShortcut(
            @Nullable Shortcut shortcut,
            @NonNull SharedPreferences preferences,
            @Nullable TouchpadView touchpadView,
            float globalCursorSpeed,
            @Nullable WinHandler winHandler) {
        if (shortcut == null || inputControlsManager == null) return;
        ControlsProfile profile = resolveShortcutControlsProfile(shortcut);
        if (profile != null) {
            showInputControls(profile, preferences, touchpadView, globalCursorSpeed, winHandler);
        } else {
            hideInputControls(preferences, touchpadView, globalCursorSpeed, winHandler);
        }
    }

    public void setupSidebarInputControls(
            @NonNull SharedPreferences preferences,
            @Nullable TouchpadView touchpadView,
            float globalCursorSpeed,
            @Nullable WinHandler winHandler,
            @NonNull Runnable closeDrawers,
            @NonNull Consumer<Intent> launchControlsEditor) {
        if (inputControlsView == null || inputControlsManager == null) return;

        Spinner spInputControlsProfile = activity.findViewById(R.id.SPInputControlsProfile);
        Spinner spControlsStyle = activity.findViewById(R.id.SPControlsStyle);
        View btQuickEditControls = activity.findViewById(R.id.BTQuickEditControls);
        Switch swShowTouchscreenControls = activity.findViewById(R.id.SWShowTouchscreenControls);
        Switch swControlsIdleFade = activity.findViewById(R.id.SWControlsIdleFade);
        Switch swControlsSlideAcross = activity.findViewById(R.id.SWControlsSlideAcross);
        Switch swEnableTimeout = activity.findViewById(R.id.SWEnableTouchscreenTimeout);
        Switch swEnableHaptics = activity.findViewById(R.id.SWEnableTouchscreenHaptics);
        View btInputControlsSettings = activity.findViewById(R.id.BTInputControlsSettings);
        SeekBar sbControlsOpacity = activity.findViewById(R.id.SBControlsOpacity);

        if (spInputControlsProfile == null) return;

        final int[] lastProfileSpinnerPos = {0};
        IntConsumer loadProfileSpinnerForId = (targetProfileId) -> {
            ArrayList<ControlsProfile> profiles = inputControlsManager.getProfiles(true);
            ArrayList<String> profileItems = new ArrayList<>();
            profileItems.add("-- " + activity.getString(R.string.disabled) + " --");
            for (int i = 0; i < profiles.size(); i++) {
                profileItems.add(profiles.get(i).getName());
            }
            int selectedPosition = resolveSpinnerPositionForProfileId(profiles, targetProfileId);

            int[] profileLabels = new int[profileItems.size()];
            profileLabels[0] = R.string.sidebar_disabled_profile;
            ArrayAdapter<String> adapter = SessionHudAndSidebarCoordinator.createSidebarSpinnerAdapter(
                    activity, profileItems.toArray(new String[0]), profileLabels);
            adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
            spInputControlsProfile.setAdapter(adapter);
            lastProfileSpinnerPos[0] = selectedPosition;
            spInputControlsProfile.setSelection(selectedPosition, false);
        };
        loadProfileSpinnerForId.accept(inputControlsView.getProfile() != null ? inputControlsView.getProfile().id : 0);

        if (spControlsStyle != null) {
            String[] styleNames = new String[]{
                    activity.getString(R.string.prism_controls_style_glass),
                    activity.getString(R.string.prism_controls_style_minimal),
                    activity.getString(R.string.prism_controls_style_classic)
            };
            int[] styleLabelIds = new int[]{
                    R.string.prism_controls_style_glass,
                    R.string.prism_controls_style_minimal,
                    R.string.prism_controls_style_classic
            };
            ArrayAdapter<String> styleAdapter = SessionHudAndSidebarCoordinator.createSidebarSpinnerAdapter(
                    activity, styleNames, styleLabelIds);
            styleAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
            spControlsStyle.setAdapter(styleAdapter);
            spControlsStyle.setSelection(PrismControlsConfig.getStyle(preferences), false);
            spControlsStyle.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
                @Override
                public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                    inputControlsView.setControlsStyle(position);
                }

                @Override
                public void onNothingSelected(AdapterView<?> parent) {}
            });
        }

        if (swShowTouchscreenControls != null) {
            swShowTouchscreenControls.setChecked(inputControlsView.isShowTouchscreenControls());
        }
        if (swControlsIdleFade != null) {
            swControlsIdleFade.setChecked(PrismControlsConfig.isIdleFadeEnabled(preferences));
        }
        if (swControlsSlideAcross != null) {
            swControlsSlideAcross.setChecked(PrismControlsConfig.isSlideAcrossEnabled(preferences));
        }
        if (swEnableTimeout != null) {
            swEnableTimeout.setChecked(preferences.getBoolean("touchscreen_timeout_enabled", false));
        }
        if (swEnableHaptics != null) {
            swEnableHaptics.setChecked(PrismControlsConfig.isHapticsEnabled(preferences));
        }

        if (sbControlsOpacity != null) {
            sbControlsOpacity.setValue(
                    preferences.getFloat("overlay_opacity", InputControlsView.DEFAULT_OVERLAY_OPACITY) * 100f);
            sbControlsOpacity.setOnValueChangeListener((sb, v, isFinal) -> {
                float opacity = v / 100f;
                if (isFinal) preferences.edit().putFloat("overlay_opacity", opacity).apply();
                inputControlsView.setOverlayOpacity(opacity);
                inputControlsView.invalidate();
            });
        }

        final boolean[] syncingSidebarControls = {false};
        Runnable reloadSidebarPreferences = () -> {
            syncingSidebarControls[0] = true;
            try {
                if (swShowTouchscreenControls != null) {
                    swShowTouchscreenControls.setChecked(preferences.getBoolean(
                            "show_touchscreen_controls_enabled",
                            inputControlsView.isShowTouchscreenControls()));
                }
                if (swControlsIdleFade != null) {
                    swControlsIdleFade.setChecked(PrismControlsConfig.isIdleFadeEnabled(preferences));
                }
                if (swControlsSlideAcross != null) {
                    swControlsSlideAcross.setChecked(PrismControlsConfig.isSlideAcrossEnabled(preferences));
                }
                if (swEnableTimeout != null) {
                    swEnableTimeout.setChecked(preferences.getBoolean("touchscreen_timeout_enabled", false));
                }
                if (swEnableHaptics != null) {
                    swEnableHaptics.setChecked(PrismControlsConfig.isHapticsEnabled(preferences));
                }
                float opacity = preferences.getFloat(
                        "overlay_opacity", InputControlsView.DEFAULT_OVERLAY_OPACITY);
                if (sbControlsOpacity != null) {
                    sbControlsOpacity.setValue(opacity * 100f);
                }
                inputControlsView.setOverlayOpacity(opacity);
                inputControlsView.invalidate();
            } finally {
                syncingSidebarControls[0] = false;
            }
        };

        Runnable applySidebarInputControls = () -> {
            if (swShowTouchscreenControls != null) {
                boolean showControls = swShowTouchscreenControls.isChecked();
                inputControlsView.setShowTouchscreenControls(showControls);
                preferences.edit().putBoolean("show_touchscreen_controls_enabled", showControls).apply();
            }

            boolean isTimeoutEnabled = swEnableTimeout != null && swEnableTimeout.isChecked();
            boolean isHapticsEnabled = swEnableHaptics != null && swEnableHaptics.isChecked();
            boolean isIdleFadeEnabled = swControlsIdleFade == null || swControlsIdleFade.isChecked();
            boolean isSlideAcrossEnabled = swControlsSlideAcross == null || swControlsSlideAcross.isChecked();
            int position = spInputControlsProfile.getSelectedItemPosition();
            ArrayList<ControlsProfile> profiles = inputControlsManager.getProfiles(true);
            int selectedProfileId = (position > 0 && position - 1 < profiles.size())
                    ? profiles.get(position - 1).id : 0;
            SharedPreferences.Editor editor = preferences.edit();
            editor.putBoolean("touchscreen_timeout_enabled", isTimeoutEnabled);
            editor.putBoolean(PrismControlsConfig.KEY_HAPTICS_ENABLED, isHapticsEnabled);
            editor.putBoolean(PrismControlsConfig.KEY_IDLE_FADE, isIdleFadeEnabled);
            editor.putBoolean(PrismControlsConfig.KEY_SLIDE_ACROSS, isSlideAcrossEnabled);
            editor.putInt("selected_profile_index", position > 0 && position - 1 < profiles.size() ? position - 1 : -1);
            editor.putInt("selected_profile_id", selectedProfileId);
            editor.apply();

            if (position > 0 && position - 1 < profiles.size()) {
                showInputControls(profiles.get(position - 1), preferences, touchpadView, globalCursorSpeed, winHandler);
            } else {
                hideInputControls(preferences, touchpadView, globalCursorSpeed, winHandler);
            }
            inputControlsView.refreshPrismPreferences();
            inputControlsView.setCameraSensitivity(getControlsCameraSensitivity(preferences));

            if (isTimeoutEnabled && inputControlsView.getVisibility() == View.VISIBLE) {
                startTouchscreenTimeout(preferences, touchpadView);
            } else if (touchpadView != null) {
                touchpadView.setOnTouchListener(null);
            }
        };

        spInputControlsProfile.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                boolean changedByUser = position != lastProfileSpinnerPos[0];
                lastProfileSpinnerPos[0] = position;
                applySidebarInputControls.run();
                Shortcut shortcut = activity.getShortcut();
                if (changedByUser && shortcut != null) {
                    ArrayList<ControlsProfile> profiles = inputControlsManager.getProfiles(true);
                    ControlsProfile chosen = (position > 0 && position - 1 < profiles.size())
                            ? profiles.get(position - 1) : null;
                    persistShortcutControlsProfile(shortcut, chosen);
                }
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {}
        });

        if (swShowTouchscreenControls != null) {
            swShowTouchscreenControls.setOnCheckedChangeListener((buttonView, isChecked) -> {
                if (syncingShowControlsSwitch || syncingSidebarControls[0]) return;
                if (isChecked && winHandler != null && winHandler.hasConnectedPhysicalController()) {
                    userManuallyShowedControlsWithGamepad = true;
                    virtualControlsAutoHiddenByGamepad = false;
                } else if (!isChecked) {
                    userManuallyShowedControlsWithGamepad = false;
                }
                applySidebarInputControls.run();
            });
        }
        if (swControlsIdleFade != null) {
            swControlsIdleFade.setOnCheckedChangeListener((buttonView, isChecked) -> {
                if (!syncingSidebarControls[0]) applySidebarInputControls.run();
            });
        }
        if (swControlsSlideAcross != null) {
            swControlsSlideAcross.setOnCheckedChangeListener((buttonView, isChecked) -> {
                if (!syncingSidebarControls[0]) applySidebarInputControls.run();
            });
        }
        if (swEnableTimeout != null) {
            swEnableTimeout.setOnCheckedChangeListener((buttonView, isChecked) -> {
                if (!syncingSidebarControls[0]) applySidebarInputControls.run();
            });
        }
        if (swEnableHaptics != null) {
            swEnableHaptics.setOnCheckedChangeListener((buttonView, isChecked) -> {
                if (!syncingSidebarControls[0]) applySidebarInputControls.run();
            });
        }

        if (btQuickEditControls != null) {
            btQuickEditControls.setOnClickListener(v -> enterLiveControlsEditMode(preferences, closeDrawers));
        }

        if (btInputControlsSettings != null) {
            btInputControlsSettings.setOnClickListener(v -> {
                int position = spInputControlsProfile.getSelectedItemPosition();
                ArrayList<ControlsProfile> currentProfiles = inputControlsManager.getProfiles(true);
                int editedProfileId = (position > 0 && position - 1 < currentProfiles.size())
                        ? currentProfiles.get(position - 1).id
                        : (inputControlsView.getProfile() != null ? inputControlsView.getProfile().id : 0);
                Intent intent = new Intent(activity, MainActivity.class);
                intent.putExtra("edit_input_controls", true);
                intent.putExtra("selected_profile_id", editedProfileId);
                editInputControlsCallback = () -> {
                    exitLiveControlsEditMode(preferences);
                    inputControlsManager.loadProfiles(true);
                    reloadSidebarPreferences.run();
                    loadProfileSpinnerForId.accept(editedProfileId);
                    applySidebarInputControls.run();
                    activity.refreshSidebarControls();
                };
                launchControlsEditor.accept(intent);
            });
        }
    }

    public void enterLiveControlsEditMode(
            @Nullable SharedPreferences preferences,
            @NonNull Runnable closeDrawers) {
        if (inputControlsView == null) return;
        ControlsProfile activeProfile = inputControlsView.getProfile();
        if (activeProfile == null) {
            AppUtils.showToast(activity, R.string.prism_live_edit_select_profile_first);
            return;
        }
        closeDrawers.run();
        exitLiveControlsEditMode(preferences);

        inputControlsView.setShowTouchscreenControls(true);
        inputControlsView.setVisibility(View.VISIBLE);
        if (!activeProfile.isElementsLoaded() && inputControlsView.getMaxWidth() > 0) {
            activeProfile.loadElements(inputControlsView);
        }
        inputControlsView.setLiveOverlayEditMode(true);

        ViewGroup parent = (ViewGroup) inputControlsView.getParent();
        if (parent != null) {
            liveEditToolbar = new PrismLiveEditToolbar(
                    activity, inputControlsView, () -> exitLiveControlsEditMode(preferences));
            inputControlsView.setOnEditSelectionChangedListener(() -> {
                if (liveEditToolbar != null) liveEditToolbar.refreshState();
            });
            parent.addView(liveEditToolbar);
        }
    }

    public void exitLiveControlsEditMode(@Nullable SharedPreferences preferences) {
        if (inputControlsView != null) {
            inputControlsView.setOnEditSelectionChangedListener(null);
            if (inputControlsView.isLiveOverlayEditMode()) {
                inputControlsView.setLiveOverlayEditMode(false);
            }
        }
        if (liveEditToolbar != null) {
            ViewGroup parent = (ViewGroup) liveEditToolbar.getParent();
            if (parent != null) parent.removeView(liveEditToolbar);
            liveEditToolbar = null;
        }
        Spinner spControlsStyle = activity.findViewById(R.id.SPControlsStyle);
        if (spControlsStyle != null && preferences != null) {
            int style = PrismControlsConfig.getStyle(preferences);
            if (spControlsStyle.getSelectedItemPosition() != style) {
                spControlsStyle.setSelection(style, false);
            }
        }
    }

    public void simulateConfirmInputControlsDialog(
            @NonNull SharedPreferences preferences,
            @Nullable TouchpadView touchpadView,
            float globalCursorSpeed,
            @Nullable WinHandler winHandler) {
        if (inputControlsView == null || inputControlsManager == null) return;
        boolean isShowTouchscreenControls = preferences.getBoolean("show_touchscreen_controls_enabled", false);
        inputControlsView.setShowTouchscreenControls(isShowTouchscreenControls);

        boolean isTimeoutEnabled = preferences.getBoolean("touchscreen_timeout_enabled", false);
        boolean isHapticsEnabled = preferences.getBoolean("touchscreen_haptics_enabled", false);

        SharedPreferences.Editor editor = preferences.edit();
        editor.putBoolean("touchscreen_timeout_enabled", isTimeoutEnabled);
        editor.putBoolean("touchscreen_haptics_enabled", isHapticsEnabled);
        editor.apply();

        ArrayList<ControlsProfile> profiles = inputControlsManager.getProfiles(true);
        int selectedProfileId = preferences.getInt("selected_profile_id", 0);
        int selectedProfileIndex = preferences.getInt("selected_profile_index", -1);
        int resolvedIdx = resolveSavedProfileIndex(profiles, selectedProfileId, selectedProfileIndex);

        if (resolvedIdx >= 0 && resolvedIdx < profiles.size()) {
            ControlsProfile profile = profiles.get(resolvedIdx);
            showInputControls(profile, preferences, touchpadView, globalCursorSpeed, winHandler);
        } else {
            hideInputControls(preferences, touchpadView, globalCursorSpeed, winHandler);
        }

        if (isTimeoutEnabled && inputControlsView.getVisibility() == View.VISIBLE) {
            startTouchscreenTimeout(preferences, touchpadView);
        } else if (touchpadView != null) {
            touchpadView.setOnTouchListener(null);
        }
        Log.d("XServerDisplayActivity", "Input controls simulated confirmation executed.");
    }

    public void startTouchscreenTimeout(
            @NonNull SharedPreferences preferences,
            @Nullable TouchpadView touchpadView) {
        if (hideControlsRunnable != null) {
            timeoutHandler.removeCallbacks(hideControlsRunnable);
        }

        if (DISABLE_TOUCHSCREEN_AUTO_HIDE) {
            Log.d("XServerDisplayActivity", "Touchscreen auto-hide disabled; controls remain visible.");
            if (touchpadView != null) touchpadView.setOnTouchListener(null);
            if (inputControlsView != null && inputControlsView.getProfile() != null) {
                inputControlsView.setVisibility(View.VISIBLE);
            }
            return;
        }

        boolean isTimeoutEnabled = preferences.getBoolean("touchscreen_timeout_enabled", false);
        if (isTimeoutEnabled) {
            if (inputControlsView != null && inputControlsView.getProfile() != null) {
                inputControlsView.setVisibility(View.VISIBLE);
            }
            Log.d("XServerDisplayActivity", "Timeout is enabled, setting up timeout logic.");
            if (touchpadView != null) {
                touchpadView.setOnTouchListener((v, event) -> {
                    int action = event.getActionMasked();
                    if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_MOVE) {
                        if (inputControlsView != null && inputControlsView.getProfile() != null) {
                            inputControlsView.setVisibility(View.VISIBLE);
                        }
                        timeoutHandler.removeCallbacks(hideControlsRunnable);
                        timeoutHandler.postDelayed(hideControlsRunnable, 5000L);
                    }
                    return false;
                });
            }
            timeoutHandler.postDelayed(hideControlsRunnable, 5000L);
        } else {
            Log.d("XServerDisplayActivity", "Timeout is disabled, controls will stay visible.");
            if (inputControlsView != null && inputControlsView.getProfile() != null) {
                inputControlsView.setVisibility(View.VISIBLE);
            }
            if (hideControlsRunnable != null) timeoutHandler.removeCallbacks(hideControlsRunnable);
            if (touchpadView != null) touchpadView.setOnTouchListener(null);
        }
    }

    public void showInputControls(
            @NonNull ControlsProfile profile,
            @Nullable SharedPreferences preferences,
            @Nullable TouchpadView touchpadView,
            float globalCursorSpeed,
            @Nullable WinHandler winHandler) {
        if (hideControlsRunnable != null) {
            timeoutHandler.removeCallbacks(hideControlsRunnable);
        }
        if (inputControlsView == null) return;

        inputControlsView.setProfile(profile);
        if (preferences != null) {
            inputControlsView.setCameraSensitivity(getControlsCameraSensitivity(preferences));
        }
        if (winHandler != null && winHandler.hasConnectedPhysicalController() && !userManuallyShowedControlsWithGamepad) {
            virtualControlsAutoHiddenByGamepad = true;
            inputControlsView.setShowTouchscreenControls(false);
            syncSidebarShowControlsSwitch(false);
        }
        inputControlsView.setVisibility(View.VISIBLE);
        inputControlsView.requestFocus();

        if (touchpadView != null) {
            touchpadView.setSensitivity(profile.getCursorSpeed() * globalCursorSpeed);
            touchpadView.setPointerButtonRightEnabled(false);
        }

        inputControlsView.invalidate();
        if (winHandler != null) winHandler.sendGamepadState();
    }

    public void hideInputControls(
            @Nullable SharedPreferences preferences,
            @Nullable TouchpadView touchpadView,
            float globalCursorSpeed,
            @Nullable WinHandler winHandler) {
        exitLiveControlsEditMode(preferences);
        virtualControlsAutoHiddenByGamepad = false;
        if (hideControlsRunnable != null) {
            timeoutHandler.removeCallbacks(hideControlsRunnable);
        }
        if (inputControlsView == null) return;

        inputControlsView.setShowTouchscreenControls(true);
        inputControlsView.setVisibility(View.GONE);
        inputControlsView.setProfile(null);

        if (touchpadView != null) {
            touchpadView.setSensitivity(globalCursorSpeed);
            touchpadView.setPointerButtonLeftEnabled(true);
            touchpadView.setPointerButtonRightEnabled(true);
        }

        inputControlsView.invalidate();
        if (winHandler != null) winHandler.sendGamepadState();
    }

    public void onPhysicalControllerConnectionChanged(
            boolean hasPhysicalController,
            @Nullable WinHandler winHandler) {
        activity.runOnUiThread(() -> {
            if (activity.isFinishing() || activity.isDestroyed() || inputControlsView == null) return;
            ControlsProfile activeProfile = inputControlsView.getProfile();
            if (hasPhysicalController) {
                if (activeProfile != null && liveEditToolbar == null
                        && !userManuallyShowedControlsWithGamepad
                        && inputControlsView.isShowTouchscreenControls()) {
                    virtualControlsAutoHiddenByGamepad = true;
                    inputControlsView.setShowTouchscreenControls(false);
                    syncSidebarShowControlsSwitch(false);
                    inputControlsView.invalidate();
                }
                if (winHandler != null) winHandler.sendGamepadState();
            } else {
                userManuallyShowedControlsWithGamepad = false;
                if (activeProfile != null && virtualControlsAutoHiddenByGamepad) {
                    virtualControlsAutoHiddenByGamepad = false;
                    inputControlsView.setShowTouchscreenControls(true);
                    syncSidebarShowControlsSwitch(true);
                    inputControlsView.invalidate();
                }
                if (winHandler != null) winHandler.sendGamepadState();
            }
        });
    }

    private void syncSidebarShowControlsSwitch(boolean checked) {
        Switch sw = activity.findViewById(R.id.SWShowTouchscreenControls);
        if (sw == null || sw.isChecked() == checked) return;
        syncingShowControlsSwitch = true;
        try {
            sw.setChecked(checked);
        } finally {
            syncingShowControlsSwitch = false;
        }
    }

    public void onControlsEditorReturned() {
        if (editInputControlsCallback != null) {
            Runnable callback = editInputControlsCallback;
            editInputControlsCallback = null;
            callback.run();
        }
    }

    public boolean onKeyEvent(@NonNull KeyEvent event) {
        return inputControlsView != null && inputControlsView.onKeyEvent(event);
    }

    public void onDestroy() {
        if (hideControlsRunnable != null) {
            timeoutHandler.removeCallbacks(hideControlsRunnable);
        }
    }
}
