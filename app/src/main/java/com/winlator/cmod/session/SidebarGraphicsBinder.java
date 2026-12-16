package com.winlator.cmod.session;

import android.util.Log;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Spinner;
import android.widget.Switch;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.winlator.cmod.R;
import com.winlator.cmod.XServerDisplayActivity;
import com.winlator.cmod.container.Container;
import com.winlator.cmod.container.Shortcut;
import com.winlator.cmod.core.PrismFrameRatePolicy;
import com.winlator.cmod.lsfg.LosslessScaling;
import com.winlator.cmod.widget.SeekBar;
import com.winlator.cmod.widget.VulkanRendererControls;
import com.winlator.cmod.widget.XServerRendererView;

/**
 * Binds live sidebar graphics controls (FPS limiter, WFG/LSFG frame generation,
 * upscaler/sharpness, PostFX, and preset saving) and persists shortcut/container graphics extras.
 */
public final class SidebarGraphicsBinder {
    private static final int[] FPS_VALUES = {0, 30, 60, 90, 120};
    private static final int[] FRAME_GEN_TARGET_VALUES = {-1, 0, 60, 90, 120, 144, 165};
    private static final int[] FRAME_GEN_MULTIPLIER_VALUES = {2, 3, 4};
    private static final int[] FRAME_GEN_QUALITY_VALUES = {40, 50, 70, 100};

    private final XServerDisplayActivity activity;
    private final DisplaySurfaceBinder displayBinder;
    private final Runnable onRuntimeStatusChanged;

    public SidebarGraphicsBinder(
            @NonNull XServerDisplayActivity activity,
            @NonNull DisplaySurfaceBinder displayBinder,
            @NonNull Runnable onRuntimeStatusChanged) {
        this.activity = activity;
        this.displayBinder = displayBinder;
        this.onRuntimeStatusChanged = onRuntimeStatusChanged;
    }

    public String getGraphicsPreference(String key) {
        Container container = activity.getContainer();
        Shortcut shortcut = activity.getShortcut();
        if ("graphicsFilterMode".equals(key) && shortcut != null) {
            return String.valueOf(shortcut.getRendererFilterMode());
        }
        String fallback = container != null ? container.getExtra(key) : "";
        return shortcut != null ? shortcut.getExtra(key, fallback) : fallback;
    }

    public void putActiveGameExtra(String key, String value) {
        Shortcut shortcut = activity.getShortcut();
        Container container = activity.getContainer();
        if (shortcut != null) shortcut.putExtra(key, value);
        else if (container != null) container.putExtra(key, value);
    }

    public void saveSidebarFrameGeneration(boolean enabled) {
        String value = enabled ? "1" : "0";
        Shortcut shortcut = activity.getShortcut();
        Container container = activity.getContainer();
        if (shortcut != null) {
            shortcut.putExtra("frameGen", value);
            shortcut.saveData();
        } else if (container != null) {
            container.putExtra("frameGen", value);
            container.saveData();
        }
    }

    public void saveSidebarFrameGenerationSettings(int multiplier, int targetRate, int flowScale) {
        String[][] values = {
            {"frameGenMultiplier", String.valueOf(multiplier)},
            {"frameGenTargetRate", String.valueOf(targetRate)},
            {"frameGenFlowScale", String.valueOf(flowScale)}
        };
        Shortcut shortcut = activity.getShortcut();
        Container container = activity.getContainer();
        if (shortcut != null) {
            for (String[] value : values) shortcut.putExtra(value[0], value[1]);
            shortcut.saveData();
        } else if (container != null) {
            for (String[] value : values) container.putExtra(value[0], value[1]);
            container.saveData();
        }
    }

    public int getBaseFilterMode() {
        Shortcut shortcut = activity.getShortcut();
        Container container = activity.getContainer();
        String shortcutBase = shortcut != null ? shortcut.getExtra("rendererFilterMode", null) : null;
        if (shortcutBase != null && !shortcutBase.isEmpty()) {
            return SessionLifecycleAndCrashHandler.safeParseInt(shortcutBase) == 1 ? 1 : 0;
        }
        if (shortcut != null) {
            String shortcutGfx = shortcut.getExtra("graphicsFilterMode", null);
            if ("1".equals(shortcutGfx)) return 1;
            if ("0".equals(shortcutGfx)) return 0;
        }
        if (container != null) {
            if (container.getRendererFilterMode() == 1) return 1;
            String containerGfx = container.getExtra("graphicsFilterMode", null);
            if ("1".equals(containerGfx)) return 1;
        }
        return 0;
    }

    public void saveSidebarGraphicsState() {
        Container container = activity.getContainer();
        Shortcut shortcut = activity.getShortcut();
        if (!activity.isGraphicsControlsReady() || container == null) return;
        Switch enabled = activity.findViewById(R.id.SWEnableFSR);
        Spinner upscaler = activity.findViewById(R.id.SPUpscalerMode);
        Spinner postFx = activity.findViewById(R.id.SPPostFXMode);
        Spinner fps = activity.findViewById(R.id.SPNativeFPS);
        SeekBar sharpness = activity.findViewById(R.id.SBSharpness);
        if (enabled == null || upscaler == null || postFx == null || sharpness == null) return;
        String[][] values = {
            {"graphicsFilterMode", enabled.isChecked()
                ? String.valueOf(Math.max(0, upscaler.getSelectedItemPosition()) + 2)
                : String.valueOf(getBaseFilterMode())},
            {"graphicsPostFXMode", String.valueOf(Math.max(0, postFx.getSelectedItemPosition()))},
            {"graphicsSharpness", String.valueOf(sharpness.getValue())},
            {"graphicsColorMode", "0"}
        };
        // The modern FPS control owns nativeFpsLimit. Its replacement spinner
        // is absent, so do not create an "Off" override of the container preset.
        if (fps != null) {
            String preset = String.valueOf(Math.max(0, fps.getSelectedItemPosition()));
            if (shortcut != null) shortcut.putExtra("graphicsFpsPreset", preset);
            else container.putExtra("graphicsFpsPreset", preset);
        }
        for (String[] value : values) {
            if (shortcut != null) shortcut.putExtra(value[0], value[1]);
            else container.putExtra(value[0], value[1]);
        }
        if (shortcut != null) shortcut.saveData();
        else container.saveData();
    }

    public void setupControls() {
        final boolean isVulkanRenderer = displayBinder.supportsVulkanRendererEffects();
        applyVulkanPanelVisibility(isVulkanRenderer);

        final XServerRendererView renderer = displayBinder.getXServerView();
        final VulkanRendererControls vkRenderer =
                renderer instanceof VulkanRendererControls ? (VulkanRendererControls) renderer : null;

        Switch swEnableFrameGen = activity.findViewById(R.id.SWEnableFrameGen);
        if (swEnableFrameGen != null && vkRenderer != null) {
            swEnableFrameGen.setTag(null);
            swEnableFrameGen.setText("wfg".equalsIgnoreCase(vkRenderer.getFrameGenerationEngine())
                    ? activity.getString(R.string.prism_sidebar_wfg_frame_generation)
                    : activity.getString(R.string.sidebar_lsfg_frame_generation));
        }

        bindFpsLimiter(renderer, isVulkanRenderer);
        bindSavePresetButton(vkRenderer);

        if (vkRenderer == null || !isVulkanRenderer) return;

        bindFrameGen(vkRenderer, swEnableFrameGen);
        boolean fsrOn = bindUpscalerAndSharpness(vkRenderer);
        bindPostFx(vkRenderer, fsrOn);
        activity.setGraphicsControlsReady(true);
    }

    private void applyVulkanPanelVisibility(boolean isVulkanRenderer) {
        int vis = isVulkanRenderer ? View.VISIBLE : View.GONE;
        setVisibilityIfPresent(R.id.LLSubReshade, vis);
        setVisibilityIfPresent(R.id.VPostFXDivider, vis);
        setVisibilityIfPresent(R.id.LLPostFXOptions, vis);
        setVisibilityIfPresent(R.id.LLFrameGenOptions, vis);
        setVisibilityIfPresent(R.id.SPColorMode, View.GONE);
        setVisibilityIfPresent(R.id.LLStandardOptions, vis);
        setVisibilityIfPresent(R.id.BTSaveGraphicsPreset, View.GONE);
        if (!isVulkanRenderer) {
            setVisibilityIfPresent(R.id.LLUpscalerModeRow, View.GONE);
        }
    }

    private void setVisibilityIfPresent(int viewId, int visibility) {
        View view = activity.findViewById(viewId);
        if (view != null) view.setVisibility(visibility);
    }

    private void bindFpsLimiter(@Nullable XServerRendererView renderer, boolean isVulkanRenderer) {
        Spinner spNativeFPS = activity.findViewById(R.id.SPNativeFPS);
        if (spNativeFPS == null) return;
        View llStandardOptions = activity.findViewById(R.id.LLStandardOptions);
        View llFrameGenOptions = activity.findViewById(R.id.LLFrameGenOptions);

        final String[] fpsLabels = {activity.getString(R.string.ui_off), "30 FPS", "60 FPS", "90 FPS", "120 FPS"};
        ArrayAdapter<String> adapter = SessionHudAndSidebarCoordinator.createSidebarSpinnerAdapter(
                activity, fpsLabels, new int[]{R.string.ui_off, 0, 0, 0, 0});
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spNativeFPS.setAdapter(adapter);

        int resolvedFps = PrismFrameRatePolicy.resolveEffectiveFpsLimit(
                activity.getContainer(), activity.getShortcut());
        int savedFpsPos = 0;
        for (int i = 0; i < FPS_VALUES.length; i++) {
            if (FPS_VALUES[i] == resolvedFps) {
                savedFpsPos = i;
                break;
            }
        }
        spNativeFPS.setSelection(savedFpsPos, false);
        if (renderer != null) renderer.setFpsLimit(resolvedFps);

        final boolean[] userSelectionReady = {false};
        spNativeFPS.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> p, View v, int pos, long id) {
                if (!userSelectionReady[0]) {
                    userSelectionReady[0] = true;
                    return;
                }
                if (llStandardOptions != null) llStandardOptions.setVisibility(isVulkanRenderer ? View.VISIBLE : View.GONE);
                if (llFrameGenOptions != null) llFrameGenOptions.setVisibility(isVulkanRenderer ? View.VISIBLE : View.GONE);
                int fpsLimit = pos < FPS_VALUES.length ? FPS_VALUES[pos] : 0;
                if (renderer != null) renderer.setFpsLimit(fpsLimit);
                PrismFrameRatePolicy.writeActiveTargetFpsLimit(
                        activity.getContainer(), activity.getShortcut(), fpsLimit, true);
                saveSidebarGraphicsState();
            }

            @Override
            public void onNothingSelected(AdapterView<?> p) {}
        });
    }

    private void bindSavePresetButton(@Nullable VulkanRendererControls vkRenderer) {
        View btSaveGraphicsPreset = activity.findViewById(R.id.BTSaveGraphicsPreset);
        if (btSaveGraphicsPreset == null) return;
        btSaveGraphicsPreset.setOnClickListener(v -> {
            Container container = activity.getContainer();
            Shortcut shortcut = activity.getShortcut();
            if (container == null) return;

            Spinner spNativeFPS = activity.findViewById(R.id.SPNativeFPS);
            if (spNativeFPS != null) {
                int pos = Math.max(0, spNativeFPS.getSelectedItemPosition());
                int fpsLimit = pos < FPS_VALUES.length ? FPS_VALUES[pos] : 0;
                PrismFrameRatePolicy.writeActiveTargetFpsLimit(container, shortcut, fpsLimit, false);
            }
            if (vkRenderer != null) {
                Switch swEnableFSR = activity.findViewById(R.id.SWEnableFSR);
                Spinner spUpscalerMode = activity.findViewById(R.id.SPUpscalerMode);
                SeekBar sbSharpness = activity.findViewById(R.id.SBSharpness);
                Spinner spPostFXMode = activity.findViewById(R.id.SPPostFXMode);
                Spinner spFrameGenMode = activity.findViewById(R.id.SPFrameGenMode);
                Spinner spFrameGenMultiplier = activity.findViewById(R.id.SPFrameGenMultiplier);
                Spinner spFrameGenQuality = activity.findViewById(R.id.SPFrameGenQuality);

                putActiveGameExtra("graphicsFilterMode",
                        String.valueOf(swEnableFSR != null && swEnableFSR.isChecked()
                                ? (spUpscalerMode != null ? spUpscalerMode.getSelectedItemPosition() + 2 : 2)
                                : getBaseFilterMode()));
                putActiveGameExtra("graphicsSharpness",
                        String.valueOf(sbSharpness != null ? sbSharpness.getValue() : 50f));
                putActiveGameExtra("graphicsPostFXMode",
                        String.valueOf(spPostFXMode != null ? spPostFXMode.getSelectedItemPosition() : 0));
                putActiveGameExtra("graphicsColorMode", "0");

                int modePos = spFrameGenMode != null ? spFrameGenMode.getSelectedItemPosition() : 1;
                int multiplierPos = spFrameGenMultiplier != null ? spFrameGenMultiplier.getSelectedItemPosition() : 0;
                int qualityPos = spFrameGenQuality != null ? spFrameGenQuality.getSelectedItemPosition() : 2;
                modePos = Math.max(0, Math.min(FRAME_GEN_TARGET_VALUES.length - 1, modePos));
                multiplierPos = Math.max(0, Math.min(FRAME_GEN_MULTIPLIER_VALUES.length - 1, multiplierPos));
                qualityPos = Math.max(0, Math.min(FRAME_GEN_QUALITY_VALUES.length - 1, qualityPos));

                putActiveGameExtra("frameGen", vkRenderer.isFrameGenerationRequested() ? "1" : "0");
                putActiveGameExtra("frameGenEngine", vkRenderer.getFrameGenerationEngine());
                putActiveGameExtra("frameGenMultiplier", String.valueOf(FRAME_GEN_MULTIPLIER_VALUES[multiplierPos]));
                putActiveGameExtra("frameGenTargetRate", String.valueOf(FRAME_GEN_TARGET_VALUES[modePos]));
                putActiveGameExtra("frameGenFlowScale", String.valueOf(FRAME_GEN_QUALITY_VALUES[qualityPos]));
            }
            if (shortcut != null) shortcut.saveData();
            else container.saveData();
            Toast.makeText(activity, activity.getString(R.string.sidebar_preset_saved), Toast.LENGTH_SHORT).show();
        });
    }

    private void bindFrameGen(@NonNull VulkanRendererControls vkRenderer, @Nullable Switch swEnableFrameGen) {
        View llFrameGenSettings = activity.findViewById(R.id.LLFrameGenSettings);
        View llFrameGenMultiplierSettings = activity.findViewById(R.id.LLFrameGenMultiplierSettings);
        Spinner spFrameGenMode = activity.findViewById(R.id.SPFrameGenMode);
        Spinner spFrameGenMultiplier = activity.findViewById(R.id.SPFrameGenMultiplier);
        Spinner spFrameGenQuality = activity.findViewById(R.id.SPFrameGenQuality);

        final String[] frameGenModeLabels = {
                activity.getString(R.string.sidebar_automatic_display),
                activity.getString(R.string.ui_fixed_multiplier),
                activity.getString(R.string.sidebar_adaptive_1_d_fps, 60),
                activity.getString(R.string.sidebar_adaptive_1_d_fps, 90),
                activity.getString(R.string.sidebar_adaptive_1_d_fps, 120),
                activity.getString(R.string.sidebar_adaptive_1_d_fps, 144),
                activity.getString(R.string.sidebar_adaptive_1_d_fps, 165)
        };
        final String[] frameGenMultiplierLabels = {"2x", "3x", "4x"};
        final String[] frameGenQualityLabels = {
                activity.getString(R.string.ui_ultra_performance),
                activity.getString(R.string.performance),
                activity.getString(R.string.profile_balanced),
                activity.getString(R.string.ui_quality)
        };

        if (spFrameGenMode != null) {
            ArrayAdapter<String> adapter = SessionHudAndSidebarCoordinator.createSidebarSpinnerAdapter(
                    activity,
                    frameGenModeLabels,
                    new int[]{R.string.sidebar_automatic_display, R.string.ui_fixed_multiplier,
                            R.string.sidebar_adaptive_60_fps, R.string.sidebar_adaptive_90_fps,
                            R.string.sidebar_adaptive_120_fps, R.string.sidebar_adaptive_144_fps,
                            R.string.sidebar_adaptive_165_fps});
            adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
            spFrameGenMode.setAdapter(adapter);
            int selected = 1;
            int targetRate = vkRenderer.getFrameGenerationTargetRate();
            for (int i = 0; i < FRAME_GEN_TARGET_VALUES.length; i++) {
                if (FRAME_GEN_TARGET_VALUES[i] == targetRate) {
                    selected = i;
                    break;
                }
            }
            spFrameGenMode.setSelection(selected, false);
        }
        if (spFrameGenMultiplier != null) {
            ArrayAdapter<String> adapter = SessionHudAndSidebarCoordinator.createSidebarSpinnerAdapter(
                    activity, frameGenMultiplierLabels, null);
            adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
            spFrameGenMultiplier.setAdapter(adapter);
            int multiplier = Math.max(2, Math.min(4, vkRenderer.getFrameGenerationMultiplier()));
            spFrameGenMultiplier.setSelection(multiplier - 2, false);
        }
        if (spFrameGenQuality != null) {
            ArrayAdapter<String> adapter = SessionHudAndSidebarCoordinator.createSidebarSpinnerAdapter(
                    activity,
                    frameGenQualityLabels,
                    new int[]{R.string.ui_ultra_performance, R.string.performance,
                            R.string.profile_balanced, R.string.ui_quality});
            adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
            spFrameGenQuality.setAdapter(adapter);
            int flowScale = vkRenderer.getFrameGenerationFlowScale();
            int selected = 2;
            int smallestDistance = Integer.MAX_VALUE;
            for (int i = 0; i < FRAME_GEN_QUALITY_VALUES.length; i++) {
                int distance = Math.abs(FRAME_GEN_QUALITY_VALUES[i] - flowScale);
                if (distance < smallestDistance) {
                    selected = i;
                    smallestDistance = distance;
                }
            }
            spFrameGenQuality.setSelection(selected, false);
        }

        Runnable updateFrameGenVisibility = () -> {
            boolean enabled = swEnableFrameGen != null && swEnableFrameGen.isChecked();
            if (llFrameGenSettings != null) {
                llFrameGenSettings.setVisibility(enabled ? View.VISIBLE : View.GONE);
            }
            int modePos = spFrameGenMode != null ? spFrameGenMode.getSelectedItemPosition() : 1;
            boolean fixedMultiplier = modePos >= 0
                    && FRAME_GEN_TARGET_VALUES[Math.min(modePos, FRAME_GEN_TARGET_VALUES.length - 1)] == 0;
            if (llFrameGenMultiplierSettings != null) {
                llFrameGenMultiplierSettings.setVisibility(enabled && fixedMultiplier ? View.VISIBLE : View.GONE);
            }
        };
        Runnable applyFrameGenSettings = () -> {
            if (swEnableFrameGen == null || !swEnableFrameGen.isChecked()) return;
            int modePos = spFrameGenMode != null ? spFrameGenMode.getSelectedItemPosition() : 1;
            int multiplierPos = spFrameGenMultiplier != null ? spFrameGenMultiplier.getSelectedItemPosition() : 0;
            int qualityPos = spFrameGenQuality != null ? spFrameGenQuality.getSelectedItemPosition() : 2;
            modePos = Math.max(0, Math.min(FRAME_GEN_TARGET_VALUES.length - 1, modePos));
            multiplierPos = Math.max(0, Math.min(FRAME_GEN_MULTIPLIER_VALUES.length - 1, multiplierPos));
            qualityPos = Math.max(0, Math.min(FRAME_GEN_QUALITY_VALUES.length - 1, qualityPos));
            vkRenderer.setFrameGenerationSettings(
                    FRAME_GEN_MULTIPLIER_VALUES[multiplierPos],
                    FRAME_GEN_TARGET_VALUES[modePos],
                    FRAME_GEN_QUALITY_VALUES[qualityPos]);
        };

        // Opening the sidebar must not overwrite inherited or saved preferences.
        final int[] previousSelections = {
                spFrameGenMode != null ? spFrameGenMode.getSelectedItemPosition() : -1,
                spFrameGenMultiplier != null ? spFrameGenMultiplier.getSelectedItemPosition() : -1,
                spFrameGenQuality != null ? spFrameGenQuality.getSelectedItemPosition() : -1
        };
        Runnable onSelectionChanged = () -> {
            int mode = spFrameGenMode != null ? spFrameGenMode.getSelectedItemPosition() : -1;
            int multiplier = spFrameGenMultiplier != null ? spFrameGenMultiplier.getSelectedItemPosition() : -1;
            int quality = spFrameGenQuality != null ? spFrameGenQuality.getSelectedItemPosition() : -1;
            if (mode == previousSelections[0]
                    && multiplier == previousSelections[1]
                    && quality == previousSelections[2]) return;
            previousSelections[0] = mode;
            previousSelections[1] = multiplier;
            previousSelections[2] = quality;
            if (swEnableFrameGen != null && swEnableFrameGen.isChecked()) {
                applyFrameGenSettings.run();
                saveSidebarFrameGenerationSettings(
                        vkRenderer.getFrameGenerationMultiplier(),
                        vkRenderer.getFrameGenerationTargetRate(),
                        vkRenderer.getFrameGenerationFlowScale());
            }
        };

        if (spFrameGenMode != null) {
            spFrameGenMode.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
                @Override
                public void onItemSelected(AdapterView<?> p, View v, int pos, long id) {
                    updateFrameGenVisibility.run();
                    onSelectionChanged.run();
                }

                @Override
                public void onNothingSelected(AdapterView<?> p) {}
            });
        }
        AdapterView.OnItemSelectedListener applySelection = new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> p, View v, int pos, long id) {
                onSelectionChanged.run();
            }

            @Override
            public void onNothingSelected(AdapterView<?> p) {}
        };
        if (spFrameGenMultiplier != null) spFrameGenMultiplier.setOnItemSelectedListener(applySelection);
        if (spFrameGenQuality != null) spFrameGenQuality.setOnItemSelectedListener(applySelection);

        if (swEnableFrameGen != null) {
            final boolean[] updatingSwitch = {false};
            swEnableFrameGen.setOnCheckedChangeListener((button, checked) -> {
                if (updatingSwitch[0]) return;
                if (checked && !"wfg".equals(vkRenderer.getFrameGenerationEngine())
                        && LosslessScaling.getStatus(activity, true) != LosslessScaling.STATUS_OK) {
                    updatingSwitch[0] = true;
                    swEnableFrameGen.setChecked(false);
                    updatingSwitch[0] = false;
                    updateFrameGenVisibility.run();
                    Toast.makeText(activity,
                            "Import a valid Lossless.dll in the container settings first.",
                            Toast.LENGTH_LONG).show();
                    return;
                }
                if (!vkRenderer.setFrameGenerationEnabled(checked)) {
                    updatingSwitch[0] = true;
                    swEnableFrameGen.setChecked(false);
                    updatingSwitch[0] = false;
                    updateFrameGenVisibility.run();
                    Toast.makeText(activity,
                            "Frame generation could not be enabled with the current Vulkan driver or surface.",
                            Toast.LENGTH_LONG).show();
                    return;
                }
                updateFrameGenVisibility.run();
                if (checked) applyFrameGenSettings.run();
                saveSidebarFrameGeneration(checked);
                Log.i("XServerDisplayActivity",
                        "LSFG runtime toggle: " + (checked ? "enabled" : "disabled"));
            });
            vkRenderer.setOnFrameGenerationStateChangedListener(() -> {
                updatingSwitch[0] = true;
                swEnableFrameGen.setChecked(vkRenderer.isFrameGenerationRequested());
                updatingSwitch[0] = false;
                updateFrameGenVisibility.run();
                onRuntimeStatusChanged.run();
            });
            updatingSwitch[0] = true;
            swEnableFrameGen.setChecked(vkRenderer.isFrameGenerationRequested());
            updatingSwitch[0] = false;
        }
        updateFrameGenVisibility.run();
    }

    private boolean bindUpscalerAndSharpness(@NonNull VulkanRendererControls vkRenderer) {
        Switch swEnableFSR = activity.findViewById(R.id.SWEnableFSR);
        View llUpscalerModeRow = activity.findViewById(R.id.LLUpscalerModeRow);
        Spinner spUpscalerMode = activity.findViewById(R.id.SPUpscalerMode);
        SeekBar sbSharpness = activity.findViewById(R.id.SBSharpness);

        Container container = activity.getContainer();
        Shortcut shortcut = activity.getShortcut();
        final int baseFilterMode = getBaseFilterMode();
        String savedFilter = getGraphicsPreference("graphicsFilterMode");
        int initialFilter = savedFilter.isEmpty()
                ? (shortcut != null ? shortcut.getRendererFilterMode()
                        : container != null ? container.getRendererFilterMode() : 0)
                : SessionLifecycleAndCrashHandler.safeParseInt(savedFilter);
        boolean fsrOn = initialFilter >= 2 && initialFilter <= 5;
        final String[] upscalerLabels = {"SGSR", "FSR", "Lanczos 2", activity.getString(R.string.ui_color_boost)};

        if (spUpscalerMode != null) {
            ArrayAdapter<String> adapter = SessionHudAndSidebarCoordinator.createSidebarSpinnerAdapter(
                    activity, upscalerLabels, new int[]{0, 0, 0, R.string.ui_color_boost});
            adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
            spUpscalerMode.setAdapter(adapter);
            spUpscalerMode.setSelection(fsrOn ? initialFilter - 2 : 0, false);
            spUpscalerMode.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
                @Override
                public void onItemSelected(AdapterView<?> p, View v, int pos, long id) {
                    if (swEnableFSR != null && swEnableFSR.isChecked()) {
                        vkRenderer.setFilterMode(pos + 2);
                    }
                    saveSidebarGraphicsState();
                }

                @Override
                public void onNothingSelected(AdapterView<?> p) {}
            });
        }

        String savedSharp = getGraphicsPreference("graphicsSharpness");
        float initSharp = 50f;
        try {
            float value = Float.parseFloat(savedSharp);
            if (Float.isFinite(value)) initSharp = Math.max(0f, Math.min(100f, value));
        } catch (NumberFormatException ignored) {}
        if (sbSharpness != null) {
            sbSharpness.setValue(initSharp);
            vkRenderer.setSharpness(initSharp / 100f);
            sbSharpness.setOnValueChangeListener((sb, v, isFinal) -> {
                vkRenderer.setSharpness(v / 100f);
                if (isFinal) saveSidebarGraphicsState();
            });
        }

        if (swEnableFSR != null) {
            swEnableFSR.setChecked(fsrOn);
            if (llUpscalerModeRow != null) {
                llUpscalerModeRow.setVisibility(fsrOn ? View.VISIBLE : View.GONE);
            }
            if (spUpscalerMode != null) {
                spUpscalerMode.setVisibility(fsrOn ? View.VISIBLE : View.GONE);
            }
            vkRenderer.setFilterMode(fsrOn
                    ? (spUpscalerMode != null ? spUpscalerMode.getSelectedItemPosition() + 2 : 2)
                    : baseFilterMode);
            swEnableFSR.setOnCheckedChangeListener((btn, checked) -> {
                if (llUpscalerModeRow != null) {
                    llUpscalerModeRow.setVisibility(checked ? View.VISIBLE : View.GONE);
                }
                if (spUpscalerMode != null) {
                    spUpscalerMode.setVisibility(checked ? View.VISIBLE : View.GONE);
                }
                vkRenderer.setFilterMode(checked
                        ? (spUpscalerMode != null ? spUpscalerMode.getSelectedItemPosition() + 2 : 2)
                        : baseFilterMode);
                updateSharpnessVisibility();
                saveSidebarGraphicsState();
            });
        }
        return fsrOn;
    }

    private void bindPostFx(@NonNull VulkanRendererControls vkRenderer, boolean fsrOn) {
        Spinner spPostFXMode = activity.findViewById(R.id.SPPostFXMode);
        final String[] pfxLabels = {activity.getString(R.string.none), "DLS", "CRT", "HDR", "Natural"};
        if (spPostFXMode != null) {
            ArrayAdapter<String> adapter = SessionHudAndSidebarCoordinator.createSidebarSpinnerAdapter(
                    activity, pfxLabels, new int[]{R.string.none, 0, 0, 0, 0});
            adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
            spPostFXMode.setAdapter(adapter);

            String savedPFX = getGraphicsPreference("graphicsPostFXMode");
            int initPFX = SessionLifecycleAndCrashHandler.safeParseInt(savedPFX);
            if (initPFX < 0 || initPFX >= pfxLabels.length) initPFX = 0;

            spPostFXMode.setSelection(initPFX, false);
            vkRenderer.setPostFXMode(initPFX);

            spPostFXMode.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
                @Override
                public void onItemSelected(AdapterView<?> p, View v, int pos, long id) {
                    vkRenderer.setPostFXMode(pos);
                    updateSharpnessVisibility();
                    saveSidebarGraphicsState();
                }

                @Override
                public void onNothingSelected(AdapterView<?> p) {}
            });
        }

        String savedPFXInit = getGraphicsPreference("graphicsPostFXMode");
        boolean dlsRestored = SessionLifecycleAndCrashHandler.safeParseInt(savedPFXInit) == 1;
        int sharpVis = (fsrOn || dlsRestored) ? View.VISIBLE : View.GONE;
        setVisibilityIfPresent(R.id.LBLSharpnessHeader, sharpVis);
        setVisibilityIfPresent(R.id.SBSharpness, sharpVis);
    }

    private void updateSharpnessVisibility() {
        Switch swEnableFSR = activity.findViewById(R.id.SWEnableFSR);
        Spinner spPostFXMode = activity.findViewById(R.id.SPPostFXMode);
        boolean upscalerChecked = swEnableFSR != null && swEnableFSR.isChecked();
        boolean dlsOn = spPostFXMode != null && spPostFXMode.getSelectedItemPosition() == 1;
        int vis = (upscalerChecked || dlsOn) ? View.VISIBLE : View.GONE;
        setVisibilityIfPresent(R.id.LBLSharpnessHeader, vis);
        setVisibilityIfPresent(R.id.SBSharpness, vis);
    }
}
