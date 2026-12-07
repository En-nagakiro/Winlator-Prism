package com.winlator.cmod.components

import android.content.Context
import android.util.Log
import com.winlator.cmod.components.ComponentDownloads as Downloader
import org.json.JSONArray
import org.json.JSONObject

/** One install step from a Bottles-format dependency manifest (action + its raw fields). */
class ComponentStep(val action: String, val obj: JSONObject) {
    fun str(key: String, def: String = ""): String = obj.optString(key, def)
    fun bundle(): JSONArray? = obj.optJSONArray("bundle")
}

data class Component(
    val name: String,
    val description: String,
    val provider: String,
    val status: String,            // ready | needs-upstream | pending-manual
    val dependencies: List<String>,
    val steps: List<ComponentStep>,
    /** A recording of what the component's own installer leaves in a prefix (component-snapshots release), or "". */
    val snapshot: String = "",
) {
    val ready: Boolean get() = status == "ready"
}


object ComponentCatalog {
    private const val TAG = "ComponentCatalog"
    const val URL = "https://raw.githubusercontent.com/Other-backup/winlator-imagefs-v2/ludashi-components/components.json"
    const val OVERLAY_ASSET = "prism_components_overlay.json"

    /** The last catalog [load] read, by name: what an install looks dependencies up in. */
    @Volatile
    var byName: Map<String, Component> = emptyMap()
        private set

    fun load(): List<Component> = load(null)

    fun load(context: Context?): List<Component> {
        val upstream = Downloader.downloadString(URL)?.let { raw ->
            runCatching { parseComponents(raw) }.onFailure { Log.w(TAG, "Failed to parse upstream catalog", it) }.getOrNull()
        }.orEmpty()
        val overlay = context?.let { loadOverlay(it) }.orEmpty()
        val merged = mergeCatalogs(upstream, overlay)
        if (merged.isNotEmpty()) byName = merged.associateBy { it.name }
        return merged
    }

    internal fun loadOverlay(context: Context): List<Component> = runCatching {
        context.assets.open(OVERLAY_ASSET).bufferedReader(Charsets.UTF_8).use { parseComponents(it.readText()) }
    }.onFailure {
        Log.w(TAG, "Unable to read bundled overlay $OVERLAY_ASSET", it)
    }.getOrDefault(emptyList())

    internal fun parseComponents(json: String): List<Component> {
        val arr = JSONObject(json).optJSONArray("components") ?: return emptyList()
        val out = ArrayList<Component>(arr.length())
        for (i in 0 until arr.length()) {
            val c = arr.getJSONObject(i)
            val stepsArr = c.optJSONArray("steps") ?: JSONArray()
            val steps = ArrayList<ComponentStep>(stepsArr.length())
            for (j in 0 until stepsArr.length()) {
                val s = stepsArr.getJSONObject(j)
                steps.add(ComponentStep(s.optString("action", ""), s))
            }
            val deps = ArrayList<String>()
            c.optJSONArray("dependencies")?.let { d -> for (k in 0 until d.length()) deps.add(d.optString(k)) }
            val name = c.optString("name").trim()
            if (name.isEmpty()) continue
            out.add(
                Component(
                    name = name,
                    description = c.optString("description"),
                    provider = c.optString("provider"),
                    status = c.optString("status", "ready"),
                    dependencies = deps,
                    steps = steps,
                    snapshot = c.optString("snapshot", ""),
                )
            )
        }
        return out
    }

    /**
     * Merges Prism's bundled overlay on top of the upstream catalog by [Component.name].
     * Existing entries are replaced in-place (preserving upstream order); new entries are appended
     * without duplicates.
     */
    internal fun mergeCatalogs(upstream: List<Component>, overlay: List<Component>): List<Component> {
        if (overlay.isEmpty()) return upstream
        if (upstream.isEmpty()) return overlay.distinctBy { it.name }
        val merged = LinkedHashMap<String, Component>(upstream.size + overlay.size)
        for (item in upstream) merged[item.name] = item
        for (item in overlay) merged[item.name] = item
        return merged.values.toList()
    }
}
