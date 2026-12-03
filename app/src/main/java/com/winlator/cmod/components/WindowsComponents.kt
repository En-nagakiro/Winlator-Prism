@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
package com.winlator.cmod.components

import android.content.Context
import androidx.activity.ComponentDialog
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.winlator.cmod.R
import com.winlator.cmod.container.Container
import com.winlator.cmod.core.ContainerSessionGate
import com.winlator.cmod.core.KeyValueSet
import com.winlator.cmod.ui.theme.WinZTheme
import com.winlator.cmod.ui.uiStr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

/** All entry points operate on the same container prefix, including entry from a game's editor. */
object WindowsComponents {
    @JvmStatic fun show(context: Context, container: Container) {
        val dialog = ComponentDialog(context)
        dialog.setContentView(ComposeView(context).apply {
            setContent { WinZTheme { ComponentsPage(container, dialog::dismiss) } }
        })
        dialog.setCanceledOnTouchOutside(false)
        dialog.show()
        dialog.window?.setLayout(android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.MATCH_PARENT)
    }
}

/** One compact row; the catalog itself does not expand inside Advanced. */
@Composable fun WindowsComponentsEntry(container: Container?) {
    val context = androidx.compose.ui.platform.LocalContext.current
    TextButton(onClick = { container?.let { WindowsComponents.show(context, it) } },
        enabled = container != null, modifier = Modifier.fillMaxWidth()) {
        Text(uiStr(R.string.prism_wc_title), Modifier.weight(1f))
        Text(if (container == null) uiStr(R.string.prism_wc_save_first) else uiStr(R.string.prism_wc_manage))
    }
}

internal data class PrismFixBundle(
    val id: String,
    val titleZh: String,
    val titleEn: String,
    val descZh: String,
    val descEn: String,
    val keywords: String,
    val componentNames: List<String>,
    val enableNativeWinComponents: Map<String, String> = emptyMap()
)

internal object PrismComponentMetadata {
    val fixBundles: List<PrismFixBundle> = listOf(
        PrismFixBundle(
            id = "bgm_video_pack",
            titleZh = "老游戏无 BGM / OP 播片黑屏修复包",
            titleEn = "Classic BGM / WMP Audio & OP Video Fix Pack",
            descZh = "一键安装 DirectShow + MP3 解码 (l3codecx) + DirectMusic + MIDI 音源 + Media Foundation，并开启原生音视频接管。专治《三国志10》等老游戏无背景音乐、WMP 音频缺失及 Galgame OP 黑屏。",
            descEn = "Installs DirectShow + MP3 codec (l3codecx) + DirectMusic + MIDI + Media Foundation offline and switches native DirectShow/DirectMusic on. Fixes silent BGM & black OP cutscenes on 64-bit Proton 11 ARM64EC.",
            keywords = "wmp windows media player bgm 音乐 无声 三国志 op 黑屏 视频 directshow quartz mp3 midi",
            componentNames = listOf("directshow", "devenum", "l3codecx", "directmusic", "gmdls", "mediafoundation"),
            enableNativeWinComponents = mapOf("directshow" to "1", "directmusic" to "1")
        ),
        PrismFixBundle(
            id = "vc_dx_pack",
            titleZh = "常用运行库全家桶（VC++ 2005–2022 + DX9 + OpenAL）",
            titleEn = "Essential Runtimes (VC++ 2005–2022 + DX9 + OpenAL)",
            descZh = "ARM64EC 免安装直装版，修复缺失 MSVCR100 / MSVCP140 / VCRUNTIME140 / d3dx9_43 / OpenAL32 等弹窗报错。",
            descEn = "Direct DLL installs optimized for Proton 11 ARM64EC. Fixes missing MSVCR/VCRUNTIME/d3dx9/OpenAL32 errors.",
            keywords = "vc++ vcredist msvcp msvcr vcruntime directx dx9 d3dx9 openal 缺运行库 弹窗 报错",
            componentNames = listOf("vcredist2005_dll", "vcredist2008_dll", "vcredist2010_dll", "vcredist2012_dll", "vcredist2013_dll", "vcredist2022_dll", "d3dx9", "oalinst_dll")
        ),
        PrismFixBundle(
            id = "retro_2d_pack",
            titleZh = "经典 2D / 复古策略老游戏兼容套件",
            titleEn = "Retro 2D & Classic Strategy Compatibility Pack",
            descZh = "包含 CNC-DDraw 复古渲染层、DirectPlay 联机组件、MFC42 老界面库与 PhysX，修复老 2D 游戏花屏、切屏崩溃或启动无反应。",
            descEn = "Installs CNC-DDraw, DirectPlay, MFC42, and PhysX for classic 2D & early-2000s Windows games.",
            keywords = "ddraw cnc-ddraw 2d 老游戏 策略 花屏 闪烁 directplay mfc42 physx 英雄无敌 三国志",
            componentNames = listOf("cnc-ddraw", "directplay", "mfc42", "physx")
        )
    )

    data class LocalizedInfo(val titleZh: String, val descZh: String, val keywords: String = "")

    private val zhMap: Map<String, LocalizedInfo> = mapOf(
        "directshow" to LocalizedInfo("DirectShow 音视频组件（WMP/老游戏音乐核心）", "包含 quartz / amstream / qasf / qcap / qdvd / qedit，修复老游戏无 BGM 与视频无法播放。", "wmp windows media player bgm 音乐 视频"),
        "l3codecx" to LocalizedInfo("MP3 DirectShow 音频解码器", "修复《三国志10》及大量 2000 年代游戏 MP3 背景音乐无声。", "wmp bgm mp3 三国志 音乐 无声"),
        "directmusic" to LocalizedInfo("DirectMusic 经典背景音乐引擎", "修复依赖 DirectMusic 的老策略/RPG 背景音乐静音。", "bgm 音乐 directmusic"),
        "gmdls" to LocalizedInfo("General MIDI 音源库", "修复老游戏与 RPG Maker 的 MIDI 背景音乐无声。", "midi bgm 音乐"),
        "mediafoundation" to LocalizedInfo("Media Foundation 现代媒体框架", "修复 WMV/MP4 过场动画黑屏、Galgame OP 卡死与语音无声。", "wmp wmv mp4 op 视频 黑屏"),
        "quartz" to LocalizedInfo("Quartz DirectShow 核心库", "DirectShow 播放管线核心，老游戏 BGM/播片高频必需组件。", "wmp bgm 音乐 视频"),
        "amstream" to LocalizedInfo("AMStream 多媒体流组件", "DirectShow 音视频流解析支持。", "wmp bgm 视频"),
        "devenum" to LocalizedInfo("DevEnum 媒体设备枚举器", "配合 DirectShow 查找音频与解码滤镜，常与 quartz 同装。", "wmp bgm 音频"),
        "qasf" to LocalizedInfo("QASF Windows Media 流滤镜", "支持 ASF/WMA/WMV 媒体流解析（WMP 音频/视频兼容）。", "wmp wma wmv bgm"),
        "dsound" to LocalizedInfo("DirectSound 原生音频组件", "替换 Wine 内置 DirectSound，排查老游戏音效破音/无声。", "音频 音效 爆音"),
        "dsdmo" to LocalizedInfo("DirectSound DMO 音效滤镜", "支持游戏内混响/均衡器等 DMO 音频效果。", "音频 音效"),
        "d3dx9" to LocalizedInfo("DirectX 9 扩展运行库", "修复缺失 d3dx9_43.dll 等 DX9 老游戏启动报错。", "dx9 directx d3dx9"),
        "d3dx11" to LocalizedInfo("DirectX 11 扩展运行库", "修复缺失 d3dx11_43.dll 等报错。", "dx11 directx"),
        "d3dcompiler_47" to LocalizedInfo("Direct3D 着色器编译器 (47)", "修复缺失 d3dcompiler_47.dll 导致的渲染崩溃。", "dx着色器 shader"),
        "cnc-ddraw" to LocalizedInfo("CNC-DDraw 复古 2D 渲染补丁", "专治老 2D/策略游戏黑屏、花屏、窗口错位与高帧卡顿。", "2d 老游戏 花屏 ddraw"),
        "directplay" to LocalizedInfo("DirectPlay 经典联机组件", "修复《英雄无敌》《帝国时代》等老游戏缺失 dplayx.dll。", "联机 老游戏 dplay"),
        "oalinst" to LocalizedInfo("OpenAL 音频库（免安装直装版）", "修复缺失 OpenAL32.dll 导致的游戏无声或无法启动。", "openal 音频"),
        "physx" to LocalizedInfo("NVIDIA PhysX 物理引擎", "修复早期 3D 游戏缺失 PhysXLoader.dll 报错。", "physx 物理"),
        "xact" to LocalizedInfo("XACT 音频引擎 (32 位)", "修复部分老游戏与 XNA 游戏无背景音乐/崩溃。", "音频 xact bgm"),
        "xaudio2.7" to LocalizedInfo("XAudio 2.7 音频运行库", "修复老 DX9/DX10 游戏音频初始化失败。", "xaudio 音频"),
        "xinput" to LocalizedInfo("XInput 手柄接口库", "补全 Xbox 手柄原生 XInput DLL。", "手柄 xbox"),
        "vcredist2005" to LocalizedInfo("Visual C++ 2005 运行库（直装）", "修复缺失 MSVCR80 / MSVCP80.dll。", "vc++ 运行库 2005"),
        "vcredist2008" to LocalizedInfo("Visual C++ 2008 运行库（直装）", "修复缺失 MSVCR90 / MSVCP90.dll。", "vc++ 运行库 2008"),
        "vcredist2010" to LocalizedInfo("Visual C++ 2010 运行库（直装）", "修复缺失 MSVCR100 / MSVCP100.dll。", "vc++ 运行库 2010"),
        "vcredist2012" to LocalizedInfo("Visual C++ 2012 运行库（直装）", "修复缺失 MSVCR110 / MSVCP110.dll。", "vc++ 运行库 2012"),
        "vcredist2013" to LocalizedInfo("Visual C++ 2013 运行库（直装）", "修复缺失 MSVCR120 / MSVCP120.dll。", "vc++ 运行库 2013"),
        "vcredist2015" to LocalizedInfo("Visual C++ 2015 运行库（直装）", "修复缺失 VCRUNTIME140 / MSVCP140.dll。", "vc++ 运行库 2015"),
        "vcredist2019" to LocalizedInfo("Visual C++ 2019 运行库（直装）", "修复缺失 VCRUNTIME140_1 / MSVCP140.dll。", "vc++ 运行库 2019"),
        "vcredist2022" to LocalizedInfo("Visual C++ 2015–2022 最新运行库（直装）", "涵盖 2015/2017/2019/2022 全部 C++ 运行库（含 MFC）。", "vc++ 运行库 2022"),
        "mfc42" to LocalizedInfo("MFC 4.2 老软件界面库", "修复 2000 年代老软件/Galgame 启动器缺失 mfc42.dll。", "mfc 老游戏"),
        "msxml3" to LocalizedInfo("MSXML 3.0 解析库", "修复依赖老 XML 解析器的脚本与游戏配置报错。", "xml"),
        "msxml6" to LocalizedInfo("MSXML 6.0 解析库", "修复缺失 msxml6.dll 的现代与老游戏。", "xml"),
        "gdiplus" to LocalizedInfo("GDI+ 2D 图形绘制库", "修复 Galgame 启动器/2D 界面图片不显示或乱码。", "2d 界面 galgame"),
        "cjkfonts" to LocalizedInfo("中日韩完整字体包", "补充完整 CJK 字体，进一步消除生僻中日韩字形方块。", "字体 乱码 方块 日文"),
        "mono" to LocalizedInfo("Wine Mono (.NET 开源兼容层)", "支持 Unity / C# / .NET 独立游戏运行。", "dotnet net c#"),
        "gecko" to LocalizedInfo("Wine Gecko (内置网页引擎)", "支持带 HTML 公告/启动界面的游戏。", "网页 ie html"),
        "xna40" to LocalizedInfo("Microsoft XNA 4.0 框架", "修复《星露谷》《泰拉瑞亚》早期版等 XNA 独立游戏。", "xna 独立游戏"),
        "dotnet40" to LocalizedInfo(".NET Framework 4.0", "供依赖旧版 .NET 4 的工具与游戏使用。", "dotnet net"),
        "dotnet48" to LocalizedInfo(".NET Framework 4.8", "供依赖 .NET 4.x 的游戏模组管理器与启动器使用。", "dotnet net"),
        "lavfilters741" to LocalizedInfo("LAV Filters 0.74.1 万能音视频解码器", "开源全能音视频滤镜（需在容器内运行安装向导）。", "wmp 视频 解码器 op 黑屏"),
        "K-Lite" to LocalizedInfo("K-Lite 解码器合集", "经典全能解码器包（需在容器内运行安装向导）。", "wmp 解码器 视频 bgm")
    )

    fun isZh(context: Context): Boolean =
        context.resources.configuration.locales[0]?.language.equals("zh", ignoreCase = true)

    fun title(context: Context, c: Component): String {
        val base = c.name.removeSuffix("_dll")
        val info = zhMap[base]
        return if (isZh(context) && info != null) "${info.titleZh} (${base})" else c.name
    }

    fun description(context: Context, c: Component): String {
        val base = c.name.removeSuffix("_dll")
        val info = zhMap[base]
        return if (isZh(context) && info != null) info.descZh else c.description
    }

    fun matchesQuery(context: Context, c: Component, query: String): Boolean {
        if (query.isBlank()) return true
        val base = c.name.removeSuffix("_dll")
        val info = zhMap[base]
        return c.name.contains(query, ignoreCase = true)
            || c.description.contains(query, ignoreCase = true)
            || (info != null && (info.titleZh.contains(query, ignoreCase = true)
                || info.descZh.contains(query, ignoreCase = true)
                || info.keywords.contains(query, ignoreCase = true)))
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
}

@Composable private fun ComponentsPage(container: Container, close: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    val isZh = remember { PrismComponentMetadata.isZh(context) }
    var catalog by remember { mutableStateOf<List<Component>>(emptyList()) }
    var installed by remember { mutableStateOf<Set<String>>(emptySet()) }
    var loading by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf<String?>(null) }
    var stage by remember { mutableStateOf("") }
    var progress by remember { mutableFloatStateOf(0f) }
    var query by remember { mutableStateOf("") }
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
        catalog = withContext(Dispatchers.IO) { ComponentCatalog.load() }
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
        val targets = bundle.componentNames.mapNotNull { byName[it] }
            .filter { OfflineComponentInstaller.canInstall(it, byName) }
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
                        val label = PrismComponentMetadata.title(context, comp)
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
    val matchingBundles = remember(query, catalog, isZh) {
        if (catalog.isEmpty()) emptyList()
        else PrismComponentMetadata.fixBundles.filter { b ->
            query.isBlank()
                || b.titleZh.contains(query, true)
                || b.titleEn.contains(query, true)
                || b.descZh.contains(query, true)
                || b.keywords.contains(query, true)
        }
    }
    val filteredComponents = remember(catalog, query, installed) {
        catalog.filter { !it.name.endsWith("_dll") && PrismComponentMetadata.matchesQuery(context, it, query) }
            .sortedWith(
                compareBy<Component> { it.name !in installed }
                    .thenBy { !OfflineComponentInstaller.canInstall(PrismComponentMetadata.resolveInstallTarget(it, byName), byName) }
                    .thenBy { it.name }
            )
    }

    androidx.activity.compose.BackHandler { if (busy == null) close() }
    Scaffold(topBar = {
        TopAppBar(title = { Text(uiStr(R.string.prism_wc_title)) }, navigationIcon = {
            TextButton(onClick = close, enabled = busy == null) { Text(uiStr(R.string.ui_back)) }
        }, actions = {
            TextButton(onClick = { removingAll = true }, enabled = busy == null && managed.isNotEmpty()) { Text(uiStr(R.string.prism_wc_remove_all)) }
        })
    }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(uiStr(R.string.prism_wc_shared_hint, container.name), style = MaterialTheme.typography.bodySmall)
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                label = { Text(uiStr(R.string.prism_wc_search_symptom)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            if (busy != null) {
                Text(stage, style = MaterialTheme.typography.bodySmall)
                LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
            }
            if (loading) CircularProgressIndicator()
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 18.dp)) {
                if (matchingBundles.isNotEmpty()) {
                    item("bundles-header") {
                        Text(
                            uiStr(R.string.prism_wc_bundles_section),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                    items(matchingBundles, key = { "bundle_${it.id}" }) { bundle ->
                        val available = bundle.componentNames.mapNotNull { byName[it] }
                            .filter { OfflineComponentInstaller.canInstall(it, byName) }
                        val missingCount = available.count { it.name !in installed && it.name.removeSuffix("_dll") !in installed }
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                            border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
                        ) {
                            Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    if (isZh) bundle.titleZh else bundle.titleEn,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    if (isZh) bundle.descZh else bundle.descEn,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        if (missingCount == 0 && available.isNotEmpty()) uiStr(R.string.prism_wc_bundle_ready)
                                        else uiStr(R.string.prism_wc_bundle_missing, missingCount, available.size),
                                        Modifier.weight(1f),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    FilledTonalButton(
                                        onClick = { operateBundle(bundle) },
                                        enabled = available.isNotEmpty() && busy == null,
                                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp)
                                    ) {
                                        Text(if (missingCount == 0) uiStr(R.string.prism_wc_reinstall) else uiStr(R.string.prism_wc_bundle_install))
                                    }
                                }
                            }
                        }
                    }
                    item("all-header") {
                        Text(
                            uiStr(R.string.prism_wc_all_section),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(top = 6.dp)
                        )
                    }
                }
                items(filteredComponents, key = { it.name }) { component ->
                    val target = PrismComponentMetadata.resolveInstallTarget(component, byName)
                    val have = component.name in installed || target.name in installed
                    val supported = OfflineComponentInstaller.canInstall(target, byName)
                    Surface(shape = MaterialTheme.shapes.medium, tonalElevation = 1.dp) {
                        Column(Modifier.fillMaxWidth().padding(12.dp)) {
                            Text(PrismComponentMetadata.title(context, component), style = MaterialTheme.typography.titleSmall)
                            Text(PrismComponentMetadata.description(context, component), style = MaterialTheme.typography.bodySmall, maxLines = 3)
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text(if (have) uiStr(R.string.prism_wc_installed) else if (supported) uiStr(R.string.prism_wc_offline_ok) else uiStr(R.string.prism_wc_needs_wine),
                                    Modifier.weight(1f), style = MaterialTheme.typography.labelSmall)
                                if (have) TextButton(onClick = { removing = component }, enabled = busy == null) { Text(uiStr(R.string.prism_wc_remove)) }
                                TextButton(onClick = { operate(component, false) }, enabled = supported && busy == null) {
                                    Text(if (have) uiStr(R.string.prism_wc_reinstall) else uiStr(R.string.prism_wc_install))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    message?.let { text -> AlertDialog(onDismissRequest = { message = null }, title = { Text(uiStr(R.string.prism_wc_title)) },
        text = { Text(text) }, confirmButton = { TextButton(onClick = { message = null }) { Text(uiStr(R.string.ok)) } }) }
    removing?.let { component -> AlertDialog(onDismissRequest = { removing = null }, title = { Text(uiStr(R.string.prism_wc_remove_one_title, component.name)) },
        text = { Text(uiStr(R.string.prism_wc_remove_one_body, container.name)) },
        confirmButton = { TextButton(onClick = { removing = null; operate(component, true) }) { Text(uiStr(R.string.prism_wc_remove)) } },
        dismissButton = { TextButton(onClick = { removing = null }) { Text(uiStr(R.string.cancel)) } }) }
    if (removingAll) AlertDialog(onDismissRequest = { removingAll = false }, title = { Text(uiStr(R.string.prism_wc_remove_all_title)) },
        text = { Text(uiStr(R.string.prism_wc_remove_all_body, container.name)) },
        confirmButton = { TextButton(onClick = { removingAll = false; removeAll() }) { Text(uiStr(R.string.prism_wc_remove_all)) } },
        dismissButton = { TextButton(onClick = { removingAll = false }) { Text(uiStr(R.string.cancel)) } })
}
