package com.winlator.cmod.ui

import android.app.Activity
import android.app.Application
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.Display
import kotlin.math.abs

/**
 * Selects and applies the highest refresh-rate display mode matching the active physical resolution.
 *
 * Because AndroidManifest marks the app as `isGame="true"`, many OEM schedulers (HyperOS, ColorOS,
 * OriginOS, Samsung GOS) throttle non-game UI activities down to 60Hz unless `preferredDisplayModeId`
 * is explicitly set on the window.
 */
object PrismDisplayRefreshHelper {
    private const val TAG = "PrismDisplayRefresh"

    data class DisplayModeSpec(
        val modeId: Int,
        val physicalWidth: Int,
        val physicalHeight: Int,
        val refreshRate: Float
    )

    @JvmStatic
    fun selectHighestRefreshMode(
        current: DisplayModeSpec?,
        supported: List<DisplayModeSpec>
    ): DisplayModeSpec? {
        if (supported.isEmpty()) return current
        val sameResolution = if (current != null && current.physicalWidth > 0 && current.physicalHeight > 0) {
            supported.filter {
                it.physicalWidth == current.physicalWidth && it.physicalHeight == current.physicalHeight
            }.ifEmpty { supported }
        } else {
            supported
        }

        var best: DisplayModeSpec? = null
        for (candidate in sameResolution) {
            if (!candidate.refreshRate.isFinite() || candidate.refreshRate <= 0f) continue
            val currentBest = best
            if (currentBest == null) {
                best = candidate
            } else if (candidate.refreshRate > currentBest.refreshRate + 0.1f) {
                best = candidate
            } else if (
                abs(candidate.refreshRate - currentBest.refreshRate) <= 0.1f &&
                current != null &&
                candidate.modeId == current.modeId
            ) {
                best = candidate
            }
        }
        return best ?: current
    }

    @JvmStatic
    fun applyHighestRefreshRate(activity: Activity?): Float {
        if (activity == null) return 60f
        val window = activity.window ?: return 60f
        val display = resolveDisplay(activity) ?: return 60f
        val activeMode = runCatching { display.mode }.getOrNull()
        val supportedModes = runCatching { display.supportedModes }.getOrNull().orEmpty()
        val currentSpec = activeMode?.let {
            DisplayModeSpec(it.modeId, it.physicalWidth, it.physicalHeight, it.refreshRate)
        }
        val specs = supportedModes.map {
            DisplayModeSpec(it.modeId, it.physicalWidth, it.physicalHeight, it.refreshRate)
        }
        val target = selectHighestRefreshMode(currentSpec, specs) ?: return runCatching {
            display.refreshRate.takeIf { it.isFinite() && it > 0f } ?: 60f
        }.getOrDefault(60f)

        val params = window.attributes
        val needsUpdate = params.preferredDisplayModeId != target.modeId ||
            abs(params.preferredRefreshRate - target.refreshRate) > 0.1f
        if (needsUpdate) {
            params.preferredDisplayModeId = target.modeId
            params.preferredRefreshRate = target.refreshRate
            window.attributes = params
            Log.d(TAG, "Applied ${target.refreshRate}Hz (modeId=${target.modeId}) to ${activity.javaClass.simpleName}")
        }
        return target.refreshRate
    }

    @JvmStatic
    fun installForUiActivities(application: Application) {
        application.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            private fun applyIfUiActivity(activity: Activity) {
                // XServerDisplayActivity manages its own refresh policy via DisplaySurfaceBinder.
                if (activity.javaClass.name == "com.winlator.cmod.XServerDisplayActivity") return
                runCatching { applyHighestRefreshRate(activity) }
            }

            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
                applyIfUiActivity(activity)
            }

            override fun onActivityStarted(activity: Activity) {}

            override fun onActivityResumed(activity: Activity) {
                applyIfUiActivity(activity)
            }

            override fun onActivityPaused(activity: Activity) {}
            override fun onActivityStopped(activity: Activity) {}
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
            override fun onActivityDestroyed(activity: Activity) {}
        })
    }

    @Suppress("DEPRECATION")
    private fun resolveDisplay(activity: Activity): Display? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching { activity.display }.getOrNull() ?: activity.windowManager?.defaultDisplay
        } else {
            activity.windowManager?.defaultDisplay
        }
}
