package com.winlator.cmod.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class SettingsStructureAndLocalizationTest {

    private fun repoFile(relativePath: String): File {
        val candidates = listOf(
            File(relativePath),
            File("..", relativePath),
        )
        return candidates.firstOrNull { it.isFile }
            ?: error("Could not locate $relativePath from ${File(".").absolutePath}")
    }

    @Test
    fun resolveMappedChoiceLabelMatchesPresetIdsCaseInsensitively() {
        val entries = linkedMapOf(
            "STABILITY" to "稳定性",
            "COMPATIBILITY" to "兼容性",
            "INTERMEDIATE" to "中级",
            "PERFORMANCE" to "性能",
            "EXTREME" to "极限",
        )
        assertEquals("兼容性", resolveMappedChoiceLabel("COMPATIBILITY", entries))
        assertEquals("兼容性", resolveMappedChoiceLabel("Compatibility", entries))
        assertEquals("兼容性", resolveMappedChoiceLabel(" compatibility ", entries))
        assertEquals("性能", resolveMappedChoiceLabel("Performance", entries))
        assertEquals("极限", resolveMappedChoiceLabel("extreme", entries))
    }

    @Test
    fun settingsRemovesStaleXServerPresetsAndPointerControlsMovedToControlsTab() {
        val settingsSrc = repoFile("app/src/main/java/com/winlator/cmod/ui/settings/SettingsComposeHost.kt").readText()
        assertFalse("Obsolete XServer section must be removed from Settings", settingsSrc.contains("R.string.xserver"))
        assertFalse("Global presets block must be removed from Settings", settingsSrc.contains("R.string.ui_presets"))
        assertFalse("Cursor speed must be moved out of Settings", settingsSrc.contains("R.string.ui_cursor_speed"))
        assertFalse("External pointer capture must be moved out of Settings", settingsSrc.contains("R.string.ui_capture_external_pointer"))
        assertFalse("Animated artwork toggle must be removed from Settings", settingsSrc.contains("R.string.ui_animated_artwork"))
        assertFalse("Animated artwork pref key must be removed from Settings", settingsSrc.contains("\"animated_artwork\""))
        assertTrue("Expert mode switch must remain in Settings", settingsSrc.contains("R.string.prism_expert_mode_title"))

        val controlsSrc = repoFile("app/src/main/java/com/winlator/cmod/ui/inputcontrols/InputControlsComposeHost.kt").readText()
        assertTrue("Cursor speed must live in Controls", controlsSrc.contains("R.string.ui_cursor_speed"))
        assertTrue("External pointer capture must live in Controls", controlsSrc.contains("R.string.ui_capture_external_pointer"))
    }

    @Test
    fun zhStringsClarifyExpertModeScopeAndLocalizePresetHints() {
        val zhPolish = repoFile("app/src/main/res/values-zh-rCN/prism_polish_strings.xml").readText()
        val expertHint = Regex("""name="prism_expert_mode_hint">([^<]+)<""").find(zhPolish)?.groupValues?.get(1).orEmpty()
        assertTrue("Expert mode hint should explicitly mention container/game settings: $expertHint",
            expertHint.contains("容器") && expertHint.contains("游戏"))

        val presetHint = Regex("""name="prism_adv_hint_emu_preset">([^<]+)<""").find(zhPolish)?.groupValues?.get(1).orEmpty()
        assertFalse("Chinese preset hint should not leak English Compatibility: $presetHint", presetHint.contains("Compatibility"))
        assertFalse("Chinese preset hint should not leak English Performance: $presetHint", presetHint.contains("Performance"))
        assertTrue("Chinese preset hint should use localized 兼容性/性能: $presetHint",
            presetHint.contains("兼容性") && presetHint.contains("性能"))

        val zhPrism = repoFile("app/src/main/res/values-zh-rCN/prism_strings.xml").readText()
        val advSub = Regex("""name="prism_settings_advanced_sub">([^<]+)<""").find(zhPrism)?.groupValues?.get(1).orEmpty()
        assertFalse("Advanced subtitle should not mention stale XServer: $advSub", advSub.contains("XServer"))
        assertFalse("Advanced subtitle should not mention removed 转译预设: $advSub", advSub.contains("转译预设"))
        assertTrue("Advanced subtitle should mention 专家模式: $advSub", advSub.contains("专家模式"))
    }

    @Test
    fun causticFlatVectorLauncherIconAndInitEmblemAreWired() {
        val bgXml = repoFile("app/src/main/res/values/ic_launcher_background.xml").readText()
        assertTrue("Adaptive icon background should be Titanium White #F5F5F7", bgXml.contains("#F5F5F7"))

        val adaptiveXml = repoFile("app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml").readText()
        assertTrue("Adaptive icon should use caustic foreground vector", adaptiveXml.contains("@drawable/ic_launcher_caustic_foreground"))
        assertTrue("Adaptive icon should provide Android 13+ monochrome layer", adaptiveXml.contains("@drawable/ic_launcher_caustic_monochrome"))

        val initUi = repoFile("app/src/main/java/com/winlator/cmod/ui/onboarding/PrismFirstLaunchInitUi.kt").readText()
        assertTrue("First-launch init screen should animate CausticDualFacetInitEmblem", initUi.contains("CausticDualFacetInitEmblem("))
        assertTrue("First-launch init screen should use monochrome Caustic orbital ring", initUi.contains("monochromeCaustic = true"))
    }
}
