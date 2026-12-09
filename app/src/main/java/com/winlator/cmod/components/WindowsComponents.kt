@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
package com.winlator.cmod.components

import android.content.Context
import androidx.activity.ComponentDialog
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Widgets
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.winlator.cmod.R
import com.winlator.cmod.container.Container
import com.winlator.cmod.core.ContainerSessionGate
import com.winlator.cmod.core.KeyValueSet
import com.winlator.cmod.core.PrismHardwareTuning
import com.winlator.cmod.ui.AtelierIconBadge
import com.winlator.cmod.ui.theme.WinZTheme
import com.winlator.cmod.ui.uiStr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** All entry points operate on the same container prefix, including entry from a game's editor. */
object WindowsComponents {
    @JvmStatic
    @JvmOverloads
    fun show(
        context: Context,
        container: Container,
        highlightBundleIds: List<String> = emptyList()
    ) {
        PrismComponentMetadata.ensureLoaded(context)
        val dialog = ComponentDialog(context)
        dialog.setContentView(ComposeView(context).apply {
            setContent {
                WinZTheme {
                    ComponentsPage(
                        container = container,
                        close = dialog::dismiss,
                        highlightBundleIds = highlightBundleIds.toSet()
                    )
                }
            }
        })
        dialog.setCanceledOnTouchOutside(false)
        dialog.show()
        dialog.window?.setLayout(android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.MATCH_PARENT)
    }

    @JvmStatic
    fun bundleTitles(context: Context, bundleIds: List<String>): List<String> {
        if (bundleIds.isEmpty()) return emptyList()
        PrismComponentMetadata.ensureLoaded(context)
        val isZh = PrismComponentMetadata.isZh(context)
        val byId = PrismComponentMetadata.fixBundles.associateBy { it.id }
        return bundleIds.mapNotNull { id ->
            byId[id]?.let { if (isZh) it.titleZh else it.titleEn }
        }
    }
}

/** Refined Atelier entry row shared by Container & Shortcut editors. */
@Composable
fun WindowsComponentsEntry(container: Container?, hint: String? = null) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val enabled = container != null
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled) { container?.let { WindowsComponents.show(context, it) } }
            .padding(horizontal = 16.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AtelierIconBadge(icon = Icons.Outlined.Extension, active = enabled)
        Spacer(Modifier.width(13.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                uiStr(R.string.prism_wc_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Medium,
                color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (!hint.isNullOrBlank()) {
                Text(
                    hint,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.84f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        Text(
            if (enabled) uiStr(R.string.prism_wc_manage) else uiStr(R.string.prism_wc_save_first),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Medium,
            color = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (enabled) {
            Icon(
                Icons.Outlined.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

internal enum class PrismComponentCategory(val id: String, val labelRes: Int) {
    ALL("all", R.string.prism_wc_cat_all),
    BUNDLES("bundles", R.string.prism_wc_cat_bundles),
    VC_RUNTIME("vc", R.string.prism_wc_cat_vc),
    DIRECTX("dx", R.string.prism_wc_cat_dx),
    AUDIO_VIDEO("av", R.string.prism_wc_cat_av),
    DOTNET("dotnet", R.string.prism_wc_cat_dotnet),
    UI_SYSTEM("sys", R.string.prism_wc_cat_sys),
    INSTALLED("installed", R.string.prism_wc_cat_installed);

    companion object {
        fun fromId(id: String?): PrismComponentCategory =
            entries.firstOrNull { it.id.equals(id?.trim(), ignoreCase = true) } ?: UI_SYSTEM
    }
}

internal data class PrismFixBundle(
    val id: String,
    val titleZh: String,
    val titleEn: String,
    val tagZh: String,
    val tagEn: String,
    val descZh: String,
    val descEn: String,
    val keywords: String,
    val componentNames: List<String>,
    val enableNativeWinComponents: Map<String, String> = emptyMap()
)

internal object PrismComponentMetadata {
    const val ASSET_COMPONENTS_METADATA_PATH = "prism_catalog/prism_components_metadata.json"

    data class LocalizedInfo(
        val titleZh: String,
        val descZh: String,
        val category: PrismComponentCategory,
        val keywords: String = "",
        val isSubComponent: Boolean = false,
        val isLegacy: Boolean = false
    )

    internal data class ComponentMetadataBundle(
        val schemaVersion: Int,
        val fixBundles: List<PrismFixBundle>,
        val catalogMeta: Map<String, LocalizedInfo>
    )

    @Volatile
    private var cachedBundle: ComponentMetadataBundle? = null

    @Volatile
    private var loadedFromJson: Boolean = false

    val fixBundles: List<PrismFixBundle>
        get() = ensureLoaded(null).fixBundles

    internal val catalogMeta: Map<String, LocalizedInfo>
        get() = ensureLoaded(null).catalogMeta

    internal fun isLoadedFromJson(): Boolean {
        ensureLoaded(null)
        return loadedFromJson
    }

    internal fun resetCacheForTest() {
        cachedBundle = null
        loadedFromJson = false
    }

    internal fun ensureLoaded(context: Context? = null): ComponentMetadataBundle {
        val existing = cachedBundle
        if (existing != null && (loadedFromJson || context == null)) {
            return existing
        }
        val raw = PrismHardwareTuning.readCatalogAssetText(context, ASSET_COMPONENTS_METADATA_PATH)
        val parsed = parseMetadataJson(raw)
        if (parsed != null) {
            cachedBundle = parsed
            loadedFromJson = true
            return parsed
        }
        return existing ?: ComponentMetadataBundle(
            schemaVersion = 1,
            fixBundles = emptyList(),
            catalogMeta = emptyMap()
        ).also { cachedBundle = it }
    }

    internal fun parseMetadataJson(jsonText: String?): ComponentMetadataBundle? {
        if (jsonText.isNullOrBlank()) return null
        val root = runCatching { JSONObject(jsonText.trim()) }.getOrNull() ?: return null
        val schemaVersion = root.optInt("schemaVersion", 0)
        if (schemaVersion < 1) return null

        val bundles = ArrayList<PrismFixBundle>()
        root.optJSONArray("fixBundles")?.let { arr ->
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id", "").trim()
                if (id.isEmpty()) continue
                bundles.add(
                    PrismFixBundle(
                        id = id,
                        titleZh = obj.optString("titleZh", "").trim(),
                        titleEn = obj.optString("titleEn", "").trim(),
                        tagZh = obj.optString("tagZh", "").trim(),
                        tagEn = obj.optString("tagEn", "").trim(),
                        descZh = obj.optString("descZh", "").trim(),
                        descEn = obj.optString("descEn", "").trim(),
                        keywords = obj.optString("keywords", "").trim(),
                        componentNames = readJsonStringList(obj.optJSONArray("componentNames")),
                        enableNativeWinComponents = readJsonStringMap(obj.optJSONObject("enableNativeWinComponents"))
                    )
                )
            }
        }

        val meta = LinkedHashMap<String, LocalizedInfo>()
        root.optJSONObject("catalogMeta")?.let { metaObj ->
            val keys = metaObj.keys()
            while (keys.hasNext()) {
                val key = keys.next().trim()
                if (key.isEmpty()) continue
                val item = metaObj.optJSONObject(key) ?: continue
                val titleZh = item.optString("titleZh", "").trim()
                val descZh = item.optString("descZh", "").trim()
                if (titleZh.isEmpty()) continue
                meta[key] = LocalizedInfo(
                    titleZh = titleZh,
                    descZh = descZh,
                    category = PrismComponentCategory.fromId(item.optString("category", "sys")),
                    keywords = item.optString("keywords", "").trim(),
                    isSubComponent = item.optBoolean("isSubComponent", false),
                    isLegacy = item.optBoolean("isLegacy", false)
                )
            }
        }

        if (bundles.isEmpty() && meta.isEmpty()) return null
        return ComponentMetadataBundle(
            schemaVersion = schemaVersion,
            fixBundles = bundles,
            catalogMeta = meta
        )
    }

    private fun readJsonStringList(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        val list = ArrayList<String>(arr.length())
        for (i in 0 until arr.length()) {
            val s = arr.optString(i, "").trim()
            if (s.isNotEmpty()) list.add(s)
        }
        return list
    }

    private fun readJsonStringMap(obj: JSONObject?): Map<String, String> {
        if (obj == null) return emptyMap()
        val map = LinkedHashMap<String, String>(obj.length())
        val keys = obj.keys()
        while (keys.hasNext()) {
            val k = keys.next().trim()
            if (k.isEmpty() || obj.isNull(k)) continue
            val v = obj.optString(k, "").trim()
            if (v.isNotEmpty()) map[k] = v
        }
        return map
    }

    fun isZh(context: Context): Boolean {
        val appLocales = androidx.appcompat.app.AppCompatDelegate.getApplicationLocales()
        val lang = if (!appLocales.isEmpty) appLocales[0]?.language
        else context.resources.configuration.locales[0]?.language
        return lang.equals("zh", ignoreCase = true)
    }

    fun categorize(componentName: String): PrismComponentCategory {
        val base = componentName.removeSuffix("_dll")
        catalogMeta[base]?.let { return it.category }
        val lower = base.lowercase()
        return when {
            lower.startsWith("vcredist") -> PrismComponentCategory.VC_RUNTIME
            lower.startsWith("d3d") || lower.contains("ddraw") || lower.contains("dx8") || lower.contains("physx") || lower.contains("vulkan") -> PrismComponentCategory.DIRECTX
            lower.startsWith("dm") || lower.startsWith("directshow") || lower.startsWith("directmusic") || lower.startsWith("dsound") || lower.startsWith("xaudio") || lower.startsWith("xact") || lower.contains("codec") || lower.contains("lavfilter") || lower.contains("media") || lower.contains("oal") -> PrismComponentCategory.AUDIO_VIDEO
            lower.startsWith("dotnet") || lower.startsWith("mono") || lower.startsWith("xna") || lower.startsWith("powershell") -> PrismComponentCategory.DOTNET
            else -> PrismComponentCategory.UI_SYSTEM
        }
    }

    fun isSubComponent(componentName: String): Boolean =
        catalogMeta[componentName.removeSuffix("_dll")]?.isSubComponent == true

    fun isLegacy(componentName: String): Boolean =
        catalogMeta[componentName.removeSuffix("_dll")]?.isLegacy == true

    /**
     * Splits filtered components into modern/primary vs collapsible legacy entries.
     * When searching or viewing INSTALLED items, everything stays flat so matches are immediately visible.
     */
    fun splitPrimaryAndLegacy(
        components: List<Component>,
        query: String,
        category: PrismComponentCategory
    ): Pair<List<Component>, List<Component>> {
        if (query.isNotBlank() || category == PrismComponentCategory.INSTALLED) {
            return components to emptyList()
        }
        return components.partition { !isLegacy(it.name) }
    }

    fun categoryIcon(category: PrismComponentCategory): ImageVector = when (category) {
        PrismComponentCategory.BUNDLES -> Icons.Outlined.AutoFixHigh
        PrismComponentCategory.VC_RUNTIME -> Icons.Outlined.Memory
        PrismComponentCategory.DIRECTX -> Icons.Outlined.Layers
        PrismComponentCategory.AUDIO_VIDEO -> Icons.Outlined.GraphicEq
        PrismComponentCategory.DOTNET -> Icons.Outlined.Code
        PrismComponentCategory.UI_SYSTEM -> Icons.Outlined.Widgets
        else -> Icons.Outlined.Extension
    }

    fun title(isZh: Boolean, c: Component): String {
        val base = c.name.removeSuffix("_dll")
        val info = catalogMeta[base]
        return if (isZh && info != null) "${info.titleZh} ($base)" else c.name
    }

    fun title(context: Context, c: Component): String = title(isZh(context), c)

    fun description(isZh: Boolean, c: Component): String {
        val base = c.name.removeSuffix("_dll")
        val info = catalogMeta[base]
        return if (isZh && info != null) info.descZh else c.description
    }

    fun description(context: Context, c: Component): String = description(isZh(context), c)

    fun matchesQuery(c: Component, query: String): Boolean {
        val q = query.trim()
        if (q.isEmpty()) return true
        val base = c.name.removeSuffix("_dll")
        val info = catalogMeta[base]
        return c.name.contains(q, ignoreCase = true)
            || c.description.contains(q, ignoreCase = true)
            || (info != null && (info.titleZh.contains(q, ignoreCase = true)
                || info.descZh.contains(q, ignoreCase = true)
                || info.keywords.contains(q, ignoreCase = true)))
    }

    fun matchesQuery(context: Context, c: Component, query: String): Boolean = matchesQuery(c, query)

    fun filterBundles(query: String, category: PrismComponentCategory): List<PrismFixBundle> {
        if (category != PrismComponentCategory.ALL && category != PrismComponentCategory.BUNDLES) {
            return emptyList()
        }
        val q = query.trim()
        if (q.isEmpty()) return fixBundles
        return fixBundles.filter { b ->
            b.titleZh.contains(q, true)
                || b.titleEn.contains(q, true)
                || b.tagZh.contains(q, true)
                || b.tagEn.contains(q, true)
                || b.descZh.contains(q, true)
                || b.descEn.contains(q, true)
                || b.keywords.contains(q, true)
                || b.componentNames.any { it.contains(q, true) }
        }
    }

    fun filterComponents(
        catalog: List<Component>,
        query: String,
        category: PrismComponentCategory,
        offlineOnly: Boolean,
        installed: Set<String>,
        byName: Map<String, Component>
    ): List<Component> {
        if (category == PrismComponentCategory.BUNDLES) return emptyList()
        return catalog.filter { c ->
            if (c.name.endsWith("_dll")) return@filter false
            if (!matchesQuery(c, query)) return@filter false
            val target = resolveInstallTarget(c, byName)
            val isInstalled = c.name in installed || target.name in installed
            if (category == PrismComponentCategory.INSTALLED && !isInstalled) return@filter false
            if (category != PrismComponentCategory.ALL && category != PrismComponentCategory.INSTALLED && categorize(c.name) != category) {
                return@filter false
            }
            if (offlineOnly && !isInstalled && !OfflineComponentInstaller.canInstall(target, byName)) {
                return@filter false
            }
            true
        }.sortedWith(
            compareBy<Component> {
                val target = resolveInstallTarget(it, byName)
                !(it.name in installed || target.name in installed)
            }
                .thenBy { !OfflineComponentInstaller.canInstall(resolveInstallTarget(it, byName), byName) }
                .thenBy { isSubComponent(it.name) }
                .thenBy { it.name.lowercase() }
        )
    }

    /**
     * Resolves an ARM64EC-friendly *_dll direct-copy variant when available so users
     * get fast offline installs for OpenAL and VC++ 2005-2022 instead of greyed-out installers.
     */
    fun resolveInstallTarget(c: Component, byName: Map<String, Component>): Component {
        val dllVariant = byName["${c.name}_dll"]
        if (dllVariant != null && OfflineComponentInstaller.canInstall(dllVariant, byName)) {
            return dllVariant
        }
        return c
    }

    /**
     * Resolves offline-installable target components for a [PrismFixBundle], automatically
     * picking *_dll direct-copy variants when available and deduplicating results.
     */
    fun resolveBundleTargets(bundle: PrismFixBundle, byName: Map<String, Component>): List<Component> =
        bundle.componentNames
            .mapNotNull { raw -> byName[raw]?.let { resolveInstallTarget(it, byName) } }
            .distinctBy { it.name }
            .filter { OfflineComponentInstaller.canInstall(it, byName) }
}

@Composable
private fun ComponentsPage(
    container: Container,
    close: () -> Unit,
    highlightBundleIds: Set<String> = emptySet()
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val configuration = androidx.compose.ui.platform.LocalConfiguration.current
    val scope = rememberCoroutineScope()
    remember(context) { PrismComponentMetadata.ensureLoaded(context) }
    val isZh = remember(configuration) { PrismComponentMetadata.isZh(context) }
    var catalog by remember { mutableStateOf<List<Component>>(emptyList()) }
    var installed by remember { mutableStateOf<Set<String>>(emptySet()) }
    var loading by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf<String?>(null) }
    var stage by remember { mutableStateOf("") }
    var progress by remember { mutableFloatStateOf(0f) }
    var query by remember { mutableStateOf("") }
    var category by remember {
        mutableStateOf(
            if (highlightBundleIds.isNotEmpty()) PrismComponentCategory.BUNDLES
            else PrismComponentCategory.ALL
        )
    }
    var offlineOnly by remember { mutableStateOf(false) }
    var legacyExpanded by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var removing by remember { mutableStateOf<Component?>(null) }
    var removingAll by remember { mutableStateOf(false) }
    var managed by remember { mutableStateOf<List<String>>(emptyList()) }
    val prefs = remember { context.getSharedPreferences("component_installs", Context.MODE_PRIVATE) }

    fun refreshInstalled() {
        managed = ComponentUndo.installedNames(container.rootDir)
        val raw = prefs.getStringSet("c${container.id}", emptySet()).orEmpty().toSet()
        installed = raw + raw.map { it.removeSuffix("_dll") } + managed + managed.map { it.removeSuffix("_dll") }
    }

    LaunchedEffect(Unit) {
        refreshInstalled()
        catalog = withContext(Dispatchers.IO) { ComponentCatalog.load(context) }
        refreshInstalled(); loading = false
        if (catalog.isEmpty()) message = uiStr(R.string.prism_wc_catalog_failed)
    }

    fun applyNativeWinComponents(overrides: Map<String, String>) {
        if (overrides.isEmpty()) return
        val kv = KeyValueSet(container.winComponents)
        overrides.forEach { (k, v) -> kv.put(k, v) }
        container.setWinComponents(kv.toString())
        container.saveData()
    }

    fun operateBundle(bundle: PrismFixBundle) {
        if (busy != null) return
        val byName = ComponentCatalog.byName
        val targets = PrismComponentMetadata.resolveBundleTargets(bundle, byName)
        if (targets.isEmpty()) {
            message = uiStr(R.string.prism_wc_catalog_failed)
            return
        }
        val missing = targets.filter { it.name !in installed && it.name.removeSuffix("_dll") !in installed }
        val toInstall = if (missing.isEmpty()) targets else missing
        if (!ContainerSessionGate.edit(container.id)) { message = uiStr(R.string.prism_wc_close_session); return }

        busy = if (isZh) bundle.titleZh else bundle.titleEn
        progress = 0f
        stage = uiStr(R.string.prism_wc_stage_prepare)
        scope.launch {
            try {
                val summary = withContext(Dispatchers.IO) {
                    val failures = ArrayList<String>()
                    toInstall.forEachIndexed { idx, comp ->
                        val lo = idx.toFloat() / toInstall.size
                        val hi = (idx + 1).toFloat() / toInstall.size
                        val label = PrismComponentMetadata.title(isZh, comp)
                        scope.launch { stage = "(${idx + 1}/${toInstall.size}) $label" }
                        val err = OfflineComponentInstaller.install(
                            context, container, comp, byName,
                            onProgress = { p -> scope.launch { progress = (lo + (hi - lo) * p).coerceIn(0f, 1f) } },
                            onStage = { s -> scope.launch { stage = "(${idx + 1}/${toInstall.size}) $label: $s" } }
                        )
                        if (err != null) {
                            failures.add("${comp.name}: $err")
                        } else {
                            val now = prefs.getStringSet("c${container.id}", emptySet()).orEmpty()
                            prefs.edit().putStringSet("c${container.id}", now + comp.name + comp.name.removeSuffix("_dll")).commit()
                        }
                    }
                    if (failures.isEmpty()) {
                        applyNativeWinComponents(bundle.enableNativeWinComponents)
                        uiStr(R.string.prism_wc_bundle_done, if (isZh) bundle.titleZh else bundle.titleEn)
                    } else {
                        uiStr(R.string.prism_wc_bundle_partial, failures.joinToString("\n"))
                    }
                }
                message = summary
            } catch (e: Exception) {
                message = e.message ?: "Bundle installation failed"
            } finally {
                ContainerSessionGate.edited(container.id)
                refreshInstalled()
                busy = null
            }
        }
    }

    fun operate(component: Component, remove: Boolean) {
        if (busy != null) return
        if (!ContainerSessionGate.edit(container.id)) { message = uiStr(R.string.prism_wc_close_session); return }
        val target = if (remove) component else PrismComponentMetadata.resolveInstallTarget(component, ComponentCatalog.byName)
        busy = target.name; progress = 0f; stage = if (remove) uiStr(R.string.prism_wc_stage_restore) else uiStr(R.string.prism_wc_stage_prepare)
        scope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    if (remove) {
                        val dependents = catalog.filter { it.name in installed && component.name in it.dependencies }.map { it.name }
                        check(dependents.isEmpty()) { "Required by: ${dependents.joinToString()}. Remove these first." }
                        val journals = ComponentUndo.journalsFor(container.rootDir, component.name)
                        check(journals.isNotEmpty()) { "No restore history. Reinstall this component once before removing it." }
                        val notes = journals.flatMap { ComponentUndo.revert(container.rootDir, it) }
                        prefs.edit().putStringSet("c${container.id}", prefs.getStringSet("c${container.id}", emptySet()).orEmpty() - setOf(component.name, "${component.name}_dll")).commit()
                        if (notes.isEmpty()) uiStr(R.string.prism_wc_removed_msg) else notes.joinToString("\n")
                    } else {
                        val error = OfflineComponentInstaller.install(context, container, target,
                            onProgress = { value -> scope.launch { progress = value.coerceIn(0f, 1f) } },
                            onStage = { value -> scope.launch { stage = value } })
                        check(error == null) { error.orEmpty() }
                        val now = prefs.getStringSet("c${container.id}", emptySet()).orEmpty()
                        prefs.edit().putStringSet("c${container.id}", now + component.name + target.name).commit()
                        uiStr(R.string.prism_wc_installed_msg)
                    }
                }
                message = result
            } catch (e: Exception) { message = e.message ?: "Component operation failed" }
            finally { ContainerSessionGate.edited(container.id); refreshInstalled(); busy = null }
        }
    }

    fun removeAll() {
        if (busy != null) return
        if (!ContainerSessionGate.edit(container.id)) { message = uiStr(R.string.prism_wc_close_session); return }
        busy = uiStr(R.string.prism_wc_remove_all); progress = 0f; stage = uiStr(R.string.prism_wc_stage_restore)
        scope.launch {
            try {
                val notes = withContext(Dispatchers.IO) {
                    ComponentUndo.revertAll(container.rootDir, onRemoved = { name ->
                        val key = "c${container.id}"
                        val have = prefs.getStringSet(key, emptySet()).orEmpty()
                        val base = name.removeSuffix("_dll")
                        val removed = if (ComponentUndo.journalsFor(container.rootDir, base).isEmpty())
                            setOf(base, "${base}_dll") else setOf(name)
                        prefs.edit().putStringSet(key, have - removed).commit()
                    }, onProgress = { value -> scope.launch { progress = value } })
                }
                message = if (notes.isEmpty()) uiStr(R.string.prism_wc_removed_all_msg) else notes.joinToString("\n")
            } catch (e: Exception) { message = e.message ?: "Component removal failed" }
            finally { ContainerSessionGate.edited(container.id); refreshInstalled(); busy = null }
        }
    }

    val byName = remember(catalog) { catalog.associateBy { it.name } }
    val installedCount = remember(catalog, installed) {
        catalog.count { !it.name.endsWith("_dll") && (it.name in installed || "${it.name}_dll" in installed) }
    }
    val matchingBundles = remember(query, category, catalog, highlightBundleIds) {
        if (catalog.isEmpty()) emptyList()
        else PrismComponentMetadata.filterBundles(query, category).sortedByDescending { it.id in highlightBundleIds }
    }
    val filteredComponents = remember(catalog, query, category, offlineOnly, installed, byName) {
        PrismComponentMetadata.filterComponents(catalog, query, category, offlineOnly, installed, byName)
    }
    val (primaryComponents, legacyComponents) = remember(filteredComponents, query, category) {
        PrismComponentMetadata.splitPrimaryAndLegacy(filteredComponents, query, category)
    }

    androidx.activity.compose.BackHandler { if (busy == null) close() }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Column {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background,
                        titleContentColor = MaterialTheme.colorScheme.onBackground,
                        navigationIconContentColor = MaterialTheme.colorScheme.onBackground
                    ),
                    title = {
                        Column {
                            Text(uiStr(R.string.prism_wc_title), fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                uiStr(R.string.prism_wc_header_stats, container.name, installedCount),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = close, enabled = busy == null) {
                            Icon(Icons.AutoMirrored.Outlined.ArrowBack, uiStr(R.string.ui_back))
                        }
                    },
                    actions = {
                        if (managed.isNotEmpty()) {
                            TextButton(onClick = { removingAll = true }, enabled = busy == null) {
                                Text(uiStr(R.string.prism_wc_remove_all), color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                )
                HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f))
            }
        }
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text(uiStr(R.string.prism_wc_search_symptom), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                leadingIcon = { Icon(Icons.Outlined.Search, null, modifier = Modifier.size(19.dp)) },
                trailingIcon = if (query.isNotEmpty()) {
                    { IconButton(onClick = { query = "" }) { Icon(Icons.Outlined.Close, null, modifier = Modifier.size(18.dp)) } }
                } else null,
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 10.dp)
            )

            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(PrismComponentCategory.values().toList(), key = { it.id }) { item ->
                    val selected = category == item
                    val label = if (item == PrismComponentCategory.INSTALLED && installedCount > 0) {
                        "${uiStr(item.labelRes)} ($installedCount)"
                    } else {
                        uiStr(item.labelRes)
                    }
                    Surface(
                        onClick = { category = item },
                        shape = CircleShape,
                        color = if (selected) MaterialTheme.colorScheme.surface else Color.Transparent,
                        border = BorderStroke(
                            0.75.dp,
                            if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                            else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)
                        )
                    ) {
                        Text(
                            label,
                            modifier = Modifier.padding(horizontal = 13.dp, vertical = 7.dp),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (category != PrismComponentCategory.BUNDLES && category != PrismComponentCategory.INSTALLED) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = if (loading) "" else uiStr(R.string.prism_wc_item_count, filteredComponents.size),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                        modifier = Modifier.padding(start = 4.dp)
                    )
                    Surface(
                        onClick = { offlineOnly = !offlineOnly },
                        shape = CircleShape,
                        color = if (offlineOnly) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f) else Color.Transparent,
                        border = BorderStroke(
                            0.6.dp,
                            if (offlineOnly) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                            else MaterialTheme.colorScheme.outlineVariant
                        )
                    ) {
                        Row(
                            Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            if (offlineOnly) {
                                Icon(Icons.Outlined.Check, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(14.dp))
                            }
                            Text(
                                uiStr(R.string.prism_wc_offline_only),
                                style = MaterialTheme.typography.labelSmall,
                                color = if (offlineOnly) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            if (busy != null) {
                Surface(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f))
                ) {
                    Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(stage, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                    }
                }
            }

            if (loading) {
                Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 2.5.dp)
                }
            }

            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (matchingBundles.isNotEmpty()) {
                    item("bundles-header") {
                        Text(
                            uiStr(R.string.prism_wc_bundles_section).uppercase(),
                            style = MaterialTheme.typography.labelMedium,
                            letterSpacing = 1.sp,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(start = 4.dp, top = 2.dp)
                        )
                    }
                    items(matchingBundles, key = { "bundle_${it.id}" }) { bundle ->
                        val available = PrismComponentMetadata.resolveBundleTargets(bundle, byName)
                        val missingCount = available.count { it.name !in installed && it.name.removeSuffix("_dll") !in installed }
                        FixBundleCard(
                            bundle = bundle,
                            isZh = isZh,
                            available = available,
                            installed = installed,
                            missingCount = missingCount,
                            highlighted = bundle.id in highlightBundleIds,
                            enabled = available.isNotEmpty() && busy == null,
                            onAction = { operateBundle(bundle) }
                        )
                    }
                    if (filteredComponents.isNotEmpty()) {
                        item("all-header") {
                            Text(
                                uiStr(R.string.prism_wc_all_section).uppercase(),
                                style = MaterialTheme.typography.labelMedium,
                                letterSpacing = 1.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(start = 4.dp, top = 6.dp)
                            )
                        }
                    }
                }

                if (!loading && matchingBundles.isEmpty() && filteredComponents.isEmpty()) {
                    item("empty-state") {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Text(
                                uiStr(R.string.prism_wc_empty_category),
                                modifier = Modifier.padding(20.dp),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                items(primaryComponents, key = { it.name }) { component ->
                    val target = PrismComponentMetadata.resolveInstallTarget(component, byName)
                    val have = component.name in installed || target.name in installed
                    val supported = OfflineComponentInstaller.canInstall(target, byName)
                    val compCategory = PrismComponentMetadata.categorize(component.name)
                    ComponentRowCard(
                        title = PrismComponentMetadata.title(isZh, component),
                        description = PrismComponentMetadata.description(isZh, component),
                        icon = PrismComponentMetadata.categoryIcon(compCategory),
                        installed = have,
                        offlineSupported = supported,
                        busy = busy != null,
                        onRemove = { removing = component },
                        onInstall = { operate(component, false) }
                    )
                }

                if (legacyComponents.isNotEmpty()) {
                    item("legacy-section-toggle") {
                        Surface(
                            onClick = { legacyExpanded = !legacyExpanded },
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 11.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        if (isZh) "经典 / 远古兼容组件 (${legacyComponents.size})"
                                        else "Legacy & Classic Components (${legacyComponents.size})",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Medium
                                    )
                                    Text(
                                        if (isZh) "仅老游戏或特定工具报错时按需安装"
                                        else "Expand only when an older game explicitly requires one",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Icon(
                                    imageVector = if (legacyExpanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    if (legacyExpanded) {
                        items(legacyComponents, key = { "legacy_${it.name}" }) { component ->
                            val target = PrismComponentMetadata.resolveInstallTarget(component, byName)
                            val have = component.name in installed || target.name in installed
                            val supported = OfflineComponentInstaller.canInstall(target, byName)
                            val compCategory = PrismComponentMetadata.categorize(component.name)
                            ComponentRowCard(
                                title = PrismComponentMetadata.title(isZh, component),
                                description = PrismComponentMetadata.description(isZh, component),
                                icon = PrismComponentMetadata.categoryIcon(compCategory),
                                installed = have,
                                offlineSupported = supported,
                                busy = busy != null,
                                onRemove = { removing = component },
                                onInstall = { operate(component, false) }
                            )
                        }
                    }
                }
            }
        }
    }
    message?.let { text ->
        AlertDialog(
            onDismissRequest = { message = null },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text(uiStr(R.string.prism_wc_title)) },
            text = { Text(text) },
            confirmButton = { TextButton(onClick = { message = null }) { Text(uiStr(R.string.ok)) } }
        )
    }
    removing?.let { component ->
        AlertDialog(
            onDismissRequest = { removing = null },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text(uiStr(R.string.prism_wc_remove_one_title, component.name)) },
            text = { Text(uiStr(R.string.prism_wc_remove_one_body, container.name)) },
            confirmButton = { TextButton(onClick = { removing = null; operate(component, true) }) { Text(uiStr(R.string.prism_wc_remove), color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { removing = null }) { Text(uiStr(R.string.cancel)) } }
        )
    }
    if (removingAll) {
        AlertDialog(
            onDismissRequest = { removingAll = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text(uiStr(R.string.prism_wc_remove_all_title)) },
            text = { Text(uiStr(R.string.prism_wc_remove_all_body, container.name)) },
            confirmButton = { TextButton(onClick = { removingAll = false; removeAll() }) { Text(uiStr(R.string.prism_wc_remove), color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { removingAll = false }) { Text(uiStr(R.string.cancel)) } }
        )
    }
}

@Composable
private fun FixBundleCard(
    bundle: PrismFixBundle,
    isZh: Boolean,
    available: List<Component>,
    installed: Set<String>,
    missingCount: Int,
    highlighted: Boolean = false,
    enabled: Boolean,
    onAction: () -> Unit
) {
    val allReady = missingCount == 0 && available.isNotEmpty()
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            if (highlighted) 1.25.dp else 0.75.dp,
            when {
                highlighted -> MaterialTheme.colorScheme.primary.copy(alpha = 0.72f)
                allReady -> MaterialTheme.colorScheme.outlineVariant
                else -> MaterialTheme.colorScheme.primary.copy(alpha = 0.36f)
            }
        ),
        tonalElevation = 0.dp
    ) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AtelierIconBadge(icon = Icons.Outlined.AutoFixHigh, active = !allReady, size = 34.dp)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            if (isZh) bundle.titleZh else bundle.titleEn,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.11f),
                            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f))
                        ) {
                            Text(
                                if (isZh) bundle.tagZh else bundle.tagEn,
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Text(
                        if (isZh) bundle.descZh else bundle.descEn,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Compact preview pills of actually available offline components in this bundle
            val displayComponents = if (available.isNotEmpty()) available.map { it.name } else bundle.componentNames
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    uiStr(R.string.prism_wc_bundle_includes),
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                    modifier = Modifier.padding(end = 2.dp)
                )
                displayComponents.forEach { rawName ->
                    val shortName = rawName.removeSuffix("_dll")
                    val isHave = rawName in installed || shortName in installed
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (isHave) MaterialTheme.colorScheme.primary.copy(alpha = 0.11f)
                        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                    ) {
                        Text(
                            if (isHave) "✓ $shortName" else shortName,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                            color = if (isHave) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                        )
                    }
                }
            }

            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    when {
                        available.isEmpty() -> uiStr(R.string.prism_wc_tag_wine)
                        allReady -> uiStr(R.string.prism_wc_bundle_ready)
                        else -> uiStr(R.string.prism_wc_bundle_missing, missingCount, available.size)
                    },
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (allReady || available.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary
                )
                if (allReady) {
                    OutlinedButton(
                        onClick = onAction,
                        enabled = enabled,
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp)
                    ) {
                        Text(uiStr(R.string.prism_wc_reinstall), style = MaterialTheme.typography.labelMedium)
                    }
                } else {
                    Button(
                        onClick = onAction,
                        enabled = enabled,
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)
                    ) {
                        Text(uiStr(R.string.prism_wc_bundle_install), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
private fun ComponentRowCard(
    title: String,
    description: String,
    icon: ImageVector,
    installed: Boolean,
    offlineSupported: Boolean,
    busy: Boolean,
    onRemove: () -> Unit,
    onInstall: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
        tonalElevation = 0.dp
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(11.dp)) {
                AtelierIconBadge(icon = icon, active = installed || offlineSupported, size = 34.dp)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium)
                    Text(
                        description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    shape = CircleShape,
                    color = when {
                        installed -> MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                        offlineSupported -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                        else -> Color.Transparent
                    },
                    border = if (!installed && !offlineSupported) BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant) else null
                ) {
                    Text(
                        when {
                            installed -> uiStr(R.string.prism_wc_installed)
                            offlineSupported -> uiStr(R.string.prism_wc_tag_offline)
                            else -> uiStr(R.string.prism_wc_tag_wine)
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (installed) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
                Spacer(Modifier.weight(1f))
                if (installed) {
                    TextButton(onClick = onRemove, enabled = !busy) {
                        Text(uiStr(R.string.prism_wc_remove), color = MaterialTheme.colorScheme.error)
                    }
                }
                TextButton(onClick = onInstall, enabled = offlineSupported && !busy) {
                    Text(if (installed) uiStr(R.string.prism_wc_reinstall) else uiStr(R.string.prism_wc_install))
                }
            }
        }
    }
}
