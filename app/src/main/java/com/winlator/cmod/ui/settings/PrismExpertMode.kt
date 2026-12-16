package com.winlator.cmod.ui.settings

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.preference.PreferenceManager

object PrismExpertMode {
    const val PREF_EXPERT_MODE = "prism_expert_mode"

    @JvmStatic
    fun isEnabled(context: Context): Boolean =
        PreferenceManager.getDefaultSharedPreferences(context)
            .getBoolean(PREF_EXPERT_MODE, false)

    @JvmStatic
    fun setEnabled(context: Context, enabled: Boolean) {
        PreferenceManager.getDefaultSharedPreferences(context)
            .edit()
            .putBoolean(PREF_EXPERT_MODE, enabled)
            .apply()
    }
}

@Composable
fun rememberExpertModeEnabled(): Boolean {
    val context = LocalContext.current
    val prefs = remember(context) { PreferenceManager.getDefaultSharedPreferences(context) }
    var enabled by remember(prefs) { mutableStateOf(prefs.getBoolean(PrismExpertMode.PREF_EXPERT_MODE, false)) }
    DisposableEffect(prefs) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { sp, key ->
            if (key == PrismExpertMode.PREF_EXPERT_MODE) {
                enabled = sp.getBoolean(PrismExpertMode.PREF_EXPERT_MODE, false)
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    return enabled
}
