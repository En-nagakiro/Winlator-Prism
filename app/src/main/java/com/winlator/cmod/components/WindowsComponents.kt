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
import com.winlator.cmod.ui.AtelierIconBadge
import com.winlator.cmod.ui.theme.WinZTheme
import com.winlator.cmod.ui.uiStr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** All entry points operate on the same container prefix, including entry from a game's editor. */
object WindowsComponents {
    @JvmStatic
    @JvmOverloads
    fun show(
        context: Context,
        container: Container,
        highlightBundleIds: List<String> = emptyList()
    ) {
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
    INSTALLED("installed", R.string.prism_wc_cat_installed)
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
    val fixBundles: List<PrismFixBundle> = listOf(
        PrismFixBundle(
            id = "bgm_video_pack",
            titleZh = "老游戏无 BGM / OP 播片黑屏修复包",
            titleEn = "Classic BGM & OP Cutscene Fix Pack",
            tagZh = "音频 · 播片",
            tagEn = "Audio & Video",
            descZh = "一键直装 DirectShow、MP3 解码、DirectMusic、MIDI 音源与 Media Foundation，并自动启用原生音视频接管。",
            descEn = "Installs DirectShow, MP3 codec, DirectMusic, MIDI, and Media Foundation offline and switches native DirectShow/DirectMusic on.",
            keywords = "wmp windows media player bgm 音乐 无声 op 黑屏 视频 directshow quartz mp3 midi",
            componentNames = listOf("directshow", "devenum", "l3codecx", "directmusic", "gmdls", "mediafoundation"),
            enableNativeWinComponents = mapOf("directshow" to "1", "directmusic" to "1")
        ),
        PrismFixBundle(
            id = "vc_dx_pack",
            titleZh = "常用运行库全家桶（VC++ + DX9 + OpenAL）",
            titleEn = "Essential Runtimes (VC++ 2005–2022 + DX9 + OpenAL)",
            tagZh = "通用必备",
            tagEn = "Essentials",
            descZh = "ARM64EC 免安装直装版，修复缺失 MSVCR / MSVCP / VCRUNTIME / d3dx9 / OpenAL32 等启动弹窗。",
            descEn = "Direct DLL installs for Proton ARM64EC. Fixes missing MSVCR, VCRUNTIME, d3dx9, and OpenAL32 errors.",
            keywords = "vc++ vcredist msvcp msvcr vcruntime directx dx9 d3dx9 openal 缺运行库 弹窗 报错 dll",
            componentNames = listOf(
                "vcredist2005_dll", "vcredist2008_dll", "vcredist2010_dll",
                "vcredist2012_dll", "vcredist2013_dll", "vcredist2022_dll",
                "vcredist2022_arm64", "d3dx9", "oalinst_dll"
            )
        ),
        PrismFixBundle(
            id = "galgame_vn_pack",
            titleZh = "Galgame / 视觉小说专项补丁包",
            titleEn = "Visual Novel & Galgame Compatibility Pack",
            tagZh = "Galgame",
            tagEn = "Visual Novel",
            descZh = "补全 GDI+、MFC42、RichEdit、MSXML、WSH 脚本与 MP3/MF 解码，修复吉里吉里/BGI/Siglus 启动器与文字异常。",
            descEn = "Installs GDI+, MFC42, RichEdit, MSXML, WSH57, and media codecs for Kirikiri, BGI, and Siglus visual novels.",
            keywords = "galgame 视觉小说 吉里吉里 krkr siglus bgi softpal 启动器 文字 图片 黑屏 op gdiplus mfc42 richedit msxml",
            componentNames = listOf("gdiplus", "mfc42", "riched20", "msftedit", "msxml3", "msxml6", "wsh57", "l3codecx", "mediafoundation")
        ),
        PrismFixBundle(
            id = "retro_2d_pack",
            titleZh = "经典 2D / 复古策略老游戏兼容套件",
            titleEn = "Retro 2D & Classic Strategy Pack",
            tagZh = "2D · 复古",
            tagEn = "Retro 2D",
            descZh = "包含 CNC-DDraw、DirectPlay、MFC42、DX8VB 与 PhysX，修复老 2D/策略游戏花屏、切屏崩溃或启动无反应。",
            descEn = "Installs CNC-DDraw, DirectPlay, MFC42, DX8VB, and PhysX for classic 2D and early-2000s games.",
            keywords = "ddraw cnc-ddraw 2d 老游戏 策略 复古 花屏 闪烁 联机 directplay mfc42 dx8vb physx",
            componentNames = listOf("cnc-ddraw", "directplay", "mfc42", "dx8vb", "physx")
        ),
        PrismFixBundle(
            id = "dx11_audio_pack",
            titleZh = "DX11 着色器与 3D 音频补全包",
            titleEn = "DX11 Shader Compiler & 3D Audio Pack",
            tagZh = "3D · DX11",
            tagEn = "DX11 & Audio",
            descZh = "补齐 D3DX11、D3DCompiler 43/47、XAudio 2.7 与 XACT 32/64 位，修复 3D 与独立游戏渲染及音效报错（保留内置手柄桥）。",
            descEn = "Installs D3DX11, D3DCompiler 43/47, XAudio 2.7, and XACT (32/64-bit) while keeping the built-in gamepad bridge intact.",
            keywords = "dx11 d3dx11 d3dcompiler shader 着色器 xaudio xact 3d 无声 崩溃",
            componentNames = listOf("d3dx11", "d3dcompiler_43", "d3dcompiler_47", "xaudio2.7", "xact", "xact_x64")
        ),
        PrismFixBundle(
            id = "dotnet_indie_pack",
            titleZh = "独立游戏与 .NET / XNA 框架套件",
            titleEn = "Indie .NET / XNA & Web Launcher Pack",
            tagZh = "独立 · C#",
            tagEn = ".NET & XNA",
            descZh = "安装 Wine Mono、XNA 4.0、Gecko 网页引擎及 WinHTTP/WinINet，支持 C#/XNA 独立游戏与带网页公告的启动器。",
            descEn = "Installs Wine Mono, XNA 4.0, Gecko, WinHTTP, and WinINet for C#/XNA indie titles and HTML launchers.",
            keywords = "mono xna dotnet c# 独立游戏 gecko 网页 启动器 winhttp wininet mod",
            componentNames = listOf("mono", "xna40", "gecko", "winhttp", "wininet")
        )
    )

    data class LocalizedInfo(
        val titleZh: String,
        val descZh: String,
        val category: PrismComponentCategory,
        val keywords: String = "",
        val isSubComponent: Boolean = false,
        val isLegacy: Boolean = false
    )

    internal val catalogMeta: Map<String, LocalizedInfo> = mapOf(
        // Audio & Video / BGM
        "directshow" to LocalizedInfo("DirectShow 音视频核心", "老游戏无 BGM、WMP 音频与过场视频核心组件包。", PrismComponentCategory.AUDIO_VIDEO, "wmp bgm 音乐 视频 quartz"),
        "l3codecx" to LocalizedInfo("MP3 DirectShow 解码器", "修复 2000 年代经典游戏 MP3 格式背景音乐静音或无法播放。", PrismComponentCategory.AUDIO_VIDEO, "wmp bgm mp3 音乐 无声"),
        "directmusic" to LocalizedInfo("DirectMusic 背景音乐引擎", "修复依赖 DirectMusic 的老策略/RPG 背景音乐静音。", PrismComponentCategory.AUDIO_VIDEO, "bgm 音乐 midi"),
        "gmdls" to LocalizedInfo("General MIDI 音源库", "修复老游戏与 RPG Maker 的 MIDI 配乐无声。", PrismComponentCategory.AUDIO_VIDEO, "midi bgm 音乐"),
        "mediafoundation" to LocalizedInfo("Media Foundation 媒体框架", "修复 WMV/MP4 过场黑屏、Galgame OP 卡死与语音缺失。", PrismComponentCategory.AUDIO_VIDEO, "wmp wmv mp4 op 视频 黑屏"),
        "dsound" to LocalizedInfo("DirectSound 原生音频", "替换内置 DirectSound，排查老游戏爆音或静音。", PrismComponentCategory.AUDIO_VIDEO, "音频 音效 爆音"),
        "dsdmo" to LocalizedInfo("DirectSound DMO 滤镜", "支持游戏内混响、均衡器等 DMO 音频效果。", PrismComponentCategory.AUDIO_VIDEO, "音频 音效"),
        "oalinst" to LocalizedInfo("OpenAL 音频库（直装）", "修复缺失 OpenAL32.dll 导致无声或启动闪退。", PrismComponentCategory.AUDIO_VIDEO, "openal 音频"),
        "xact" to LocalizedInfo("XACT 音频引擎 (32 位)", "修复部分老游戏与 XNA 游戏的背景音乐静音或崩溃。", PrismComponentCategory.AUDIO_VIDEO, "音频 xact bgm"),
        "xact_x64" to LocalizedInfo("XACT 音频引擎 (64 位)", "供 64 位游戏使用的 XACT 音频组件。", PrismComponentCategory.AUDIO_VIDEO, "音频 xact 64位"),
        "xaudio2.7" to LocalizedInfo("XAudio 2.7 音频库", "修复 DX9/DX10 游戏音频初始化失败或无声。", PrismComponentCategory.AUDIO_VIDEO, "xaudio 音频"),
        "devenum" to LocalizedInfo("DevEnum 媒体枚举器", "配合 DirectShow 查找解码滤镜，常与 quartz 同装。", PrismComponentCategory.AUDIO_VIDEO, "wmp bgm 音频", isSubComponent = true),
        "quartz" to LocalizedInfo("Quartz DirectShow 库", "DirectShow 播放管线核心 DLL。", PrismComponentCategory.AUDIO_VIDEO, "wmp bgm 视频", isSubComponent = true),
        "amstream" to LocalizedInfo("AMStream 多媒体流", "DirectShow 音视频流解析子组件。", PrismComponentCategory.AUDIO_VIDEO, "wmp 视频", isSubComponent = true),
        "qasf" to LocalizedInfo("QASF Windows Media 滤镜", "ASF/WMA/WMV 媒体流解析子组件。", PrismComponentCategory.AUDIO_VIDEO, "wmp wma wmv", isSubComponent = true),
        "qcap" to LocalizedInfo("QCap 捕获滤镜", "DirectShow 媒体捕获子组件。", PrismComponentCategory.AUDIO_VIDEO, "directshow", isSubComponent = true),
        "qdvd" to LocalizedInfo("QDVD 播放滤镜", "DirectShow DVD/MPEG 播放子组件。", PrismComponentCategory.AUDIO_VIDEO, "directshow 视频", isSubComponent = true),
        "qedit" to LocalizedInfo("QEdit 编辑滤镜", "DirectShow 帧采样与特效子组件。", PrismComponentCategory.AUDIO_VIDEO, "directshow 视频", isSubComponent = true),
        "dmband" to LocalizedInfo("DirectMusic Band 子库", "DirectMusic 乐队轨道子组件。", PrismComponentCategory.AUDIO_VIDEO, "directmusic", isSubComponent = true),
        "dmcompos" to LocalizedInfo("DirectMusic Composer 子库", "DirectMusic 作曲管线子组件。", PrismComponentCategory.AUDIO_VIDEO, "directmusic", isSubComponent = true),
        "dmime" to LocalizedInfo("DirectMusic Performance 子库", "DirectMusic 演奏调度子组件。", PrismComponentCategory.AUDIO_VIDEO, "directmusic", isSubComponent = true),
        "dmloader" to LocalizedInfo("DirectMusic Loader 子库", "DirectMusic 资源加载子组件。", PrismComponentCategory.AUDIO_VIDEO, "directmusic", isSubComponent = true),
        "dmscript" to LocalizedInfo("DirectMusic Script 子库", "DirectMusic 脚本子组件。", PrismComponentCategory.AUDIO_VIDEO, "directmusic", isSubComponent = true),
        "dmstyle" to LocalizedInfo("DirectMusic Style 子库", "DirectMusic 风格子组件。", PrismComponentCategory.AUDIO_VIDEO, "directmusic", isSubComponent = true),
        "dmsynth" to LocalizedInfo("DirectMusic Synth 子库", "DirectMusic 软波表合成器子组件。", PrismComponentCategory.AUDIO_VIDEO, "directmusic", isSubComponent = true),
        "dmusic" to LocalizedInfo("DirectMusic 核心子库", "DirectMusic 底层接口 DLL。", PrismComponentCategory.AUDIO_VIDEO, "directmusic", isSubComponent = true),
        "dmusic32" to LocalizedInfo("DirectMusic 32 位子库", "DirectMusic 32 位兼容接口。", PrismComponentCategory.AUDIO_VIDEO, "directmusic", isSubComponent = true),
        "dswave" to LocalizedInfo("DirectSound Wave 子库", "波形音频解析子组件。", PrismComponentCategory.AUDIO_VIDEO, "directmusic dsound", isSubComponent = true),
        "lavfilters741" to LocalizedInfo("LAV Filters 0.74.1 解码器", "开源全能音视频滤镜（需 Wine 安装向导）。", PrismComponentCategory.AUDIO_VIDEO, "wmp 视频 解码器 op"),
        "lavfilters702" to LocalizedInfo("LAV Filters 0.70.2 解码器", "旧版开源音视频滤镜（需 Wine 安装向导）。", PrismComponentCategory.AUDIO_VIDEO, "wmp 视频 解码器", isLegacy = true),
        "K-Lite" to LocalizedInfo("K-Lite 解码器合集", "经典全能解码器包（需 Wine 安装向导）。", PrismComponentCategory.AUDIO_VIDEO, "wmp 解码器 视频 bgm"),
        "ffdshow" to LocalizedInfo("ffdshow 视频解码器", "经典旧式视频滤镜合集（需 Wine 安装）。", PrismComponentCategory.AUDIO_VIDEO, "解码器 视频", isLegacy = true),
        "quicktime72" to LocalizedInfo("QuickTime 7.2 解码器", "修复依赖 MOV 格式过场的极老游戏。", PrismComponentCategory.AUDIO_VIDEO, "mov 视频 老游戏", isLegacy = true),
        "dirac" to LocalizedInfo("Dirac 视频滤镜", "特定旧游戏使用的 Dirac DirectShow 滤镜。", PrismComponentCategory.AUDIO_VIDEO, "视频 解码", isLegacy = true),

        // DirectX & Graphics
        "d3dx9" to LocalizedInfo("DirectX 9 扩展运行库", "修复缺失 d3dx9_43.dll 等 DX9 老游戏启动报错。", PrismComponentCategory.DIRECTX, "dx9 directx d3dx9"),
        "d3dx11" to LocalizedInfo("DirectX 11 扩展运行库", "修复缺失 d3dx11_43.dll 等 DX11 启动报错。", PrismComponentCategory.DIRECTX, "dx11 directx"),
        "d3dcompiler_47" to LocalizedInfo("D3D 着色器编译器 47", "修复缺失 d3dcompiler_47.dll 导致的渲染闪退。", PrismComponentCategory.DIRECTX, "dx shader 着色器"),
        "d3dcompiler_43" to LocalizedInfo("D3D 着色器编译器 43", "修复 DX10/11 早期游戏缺失 d3dcompiler_43.dll。", PrismComponentCategory.DIRECTX, "dx shader 着色器"),
        "d3dcompiler_46" to LocalizedInfo("D3D 着色器编译器 46", "修复缺失 d3dcompiler_46.dll 的渲染报错。", PrismComponentCategory.DIRECTX, "dx shader 着色器"),
        "d3dcompiler_42" to LocalizedInfo("D3D 着色器编译器 42", "修复老 DX9/10 游戏缺失 d3dcompiler_42.dll。", PrismComponentCategory.DIRECTX, "dx shader 着色器"),
        "cnc-ddraw" to LocalizedInfo("CNC-DDraw 复古 2D 渲染层", "专治老 2D/策略游戏黑屏、花屏、窗口错位与卡顿。", PrismComponentCategory.DIRECTX, "2d 老游戏 花屏 ddraw"),
        "dx8vb" to LocalizedInfo("DirectX 8 VB 接口库", "修复 Visual Basic 编写的经典老游戏缺失 dx8vb.dll。", PrismComponentCategory.DIRECTX, "dx8 老游戏 vb"),
        "physx" to LocalizedInfo("NVIDIA PhysX 物理引擎", "修复早期 3D 游戏缺失 PhysXLoader.dll 报错。", PrismComponentCategory.DIRECTX, "physx 物理"),
        "VulkanRT" to LocalizedInfo("Vulkan Runtime 运行库", "Windows 原生 Vulkan 加载器（需 Wine 安装）。", PrismComponentCategory.DIRECTX, "vulkan"),

        // Visual C++ Runtimes
        "vcredist2022" to LocalizedInfo("Visual C++ 2015–2022（直装）", "涵盖 2015/2017/2019/2022 全部 C++ 与 MFC 运行库。", PrismComponentCategory.VC_RUNTIME, "vc++ vcruntime140 msvcp140 2022"),
        "vcredist2019" to LocalizedInfo("Visual C++ 2019（直装）", "修复缺失 VCRUNTIME140_1 / MSVCP140.dll。", PrismComponentCategory.VC_RUNTIME, "vc++ vcruntime140 2019"),
        "vcredist2015" to LocalizedInfo("Visual C++ 2015（直装）", "修复缺失 VCRUNTIME140 / MSVCP140.dll。", PrismComponentCategory.VC_RUNTIME, "vc++ vcruntime140 2015"),
        "vcredist2013" to LocalizedInfo("Visual C++ 2013（直装）", "修复缺失 MSVCR120 / MSVCP120.dll。", PrismComponentCategory.VC_RUNTIME, "vc++ msvcr120 2013"),
        "vcredist2012" to LocalizedInfo("Visual C++ 2012（直装）", "修复缺失 MSVCR110 / MSVCP110.dll。", PrismComponentCategory.VC_RUNTIME, "vc++ msvcr110 2012"),
        "vcredist2010" to LocalizedInfo("Visual C++ 2010（直装）", "修复缺失 MSVCR100 / MSVCP100.dll。", PrismComponentCategory.VC_RUNTIME, "vc++ msvcr100 2010"),
        "vcredist2008" to LocalizedInfo("Visual C++ 2008（直装）", "修复缺失 MSVCR90 / MSVCP90.dll。", PrismComponentCategory.VC_RUNTIME, "vc++ msvcr90 2008"),
        "vcredist2005" to LocalizedInfo("Visual C++ 2005（直装）", "修复缺失 MSVCR80 / MSVCP80.dll。", PrismComponentCategory.VC_RUNTIME, "vc++ msvcr80 2005"),
        "vcredist6" to LocalizedInfo("Visual C++ 6.0 SP4 运行库", "修复极老 2000 年前后游戏缺失 msvcrt / mfc42。", PrismComponentCategory.VC_RUNTIME, "vc++ vc6 老游戏", isLegacy = true),
        "vcredist6sp6" to LocalizedInfo("Visual C++ 6.0 SP6（安装包）", "VC++ 6 SP6 官方安装包（需 Wine 安装）。", PrismComponentCategory.VC_RUNTIME, "vc++ vc6", isLegacy = true),
        "vcredist2022_arm64" to LocalizedInfo("VC++ 2022 ARM64 注册项", "为 ARM64EC 容器写入 VC++ 2022 注册表标识。", PrismComponentCategory.VC_RUNTIME, "vc++ arm64", isSubComponent = true),

        // .NET / Mono / XNA / Scripting Frameworks
        "mono" to LocalizedInfo("Wine Mono (.NET 开源层)", "支持 Unity / C# / .NET 独立游戏运行。", PrismComponentCategory.DOTNET, "dotnet net c# mono"),
        "mono-11.3.0" to LocalizedInfo("Wine Mono 11.3.0（推荐）", "新版 Wine Mono 开源 .NET 兼容层，带来大量兼容与性能改进。", PrismComponentCategory.DOTNET, "dotnet net c# mono 11"),
        "mono-10.4.1" to LocalizedInfo("Wine Mono 10.4.1", "旧版 Wine Mono 开源 .NET 兼容层。", PrismComponentCategory.DOTNET, "dotnet mono"),
        "mono-10.3.0" to LocalizedInfo("Wine Mono 10.3.0", "旧版 Wine Mono .NET 兼容层。", PrismComponentCategory.DOTNET, "dotnet mono", isSubComponent = true),
        "mono-10.1.0" to LocalizedInfo("Wine Mono 10.1.0", "旧版 Wine Mono .NET 兼容层。", PrismComponentCategory.DOTNET, "dotnet mono", isSubComponent = true, isLegacy = true),
        "xna40" to LocalizedInfo("Microsoft XNA 4.0 框架", "支持依赖 XNA 4.0 框架的早期 2D/3D 独立游戏运行。", PrismComponentCategory.DOTNET, "xna 独立游戏"),
        "xna31" to LocalizedInfo("Microsoft XNA 3.1 框架", "供极早期 XNA 3.1 独立游戏使用。", PrismComponentCategory.DOTNET, "xna 独立游戏", isLegacy = true),
        "dotnet48" to LocalizedInfo(".NET Framework 4.8", "供依赖原生 .NET 4.x 的游戏模组管理器与启动器使用。", PrismComponentCategory.DOTNET, "dotnet net 4.8 mod"),
        "dotnet472" to LocalizedInfo(".NET Framework 4.7.2", "原生 .NET Framework 4.7.2 运行环境。", PrismComponentCategory.DOTNET, "dotnet net"),
        "dotnet462" to LocalizedInfo(".NET Framework 4.6.2", "原生 .NET Framework 4.6.2 运行环境。", PrismComponentCategory.DOTNET, "dotnet net", isSubComponent = true),
        "dotnet461" to LocalizedInfo(".NET Framework 4.6.1", "原生 .NET Framework 4.6.1 运行环境。", PrismComponentCategory.DOTNET, "dotnet net", isSubComponent = true),
        "dotnet46" to LocalizedInfo(".NET Framework 4.6", "原生 .NET Framework 4.6 运行环境。", PrismComponentCategory.DOTNET, "dotnet net", isSubComponent = true),
        "dotnet452" to LocalizedInfo(".NET Framework 4.5.2", "原生 .NET Framework 4.5.2 运行环境。", PrismComponentCategory.DOTNET, "dotnet net", isSubComponent = true),
        "dotnet45" to LocalizedInfo(".NET Framework 4.5", "原生 .NET Framework 4.5 运行环境。", PrismComponentCategory.DOTNET, "dotnet net", isSubComponent = true),
        "dotnet40" to LocalizedInfo(".NET Framework 4.0", "供依赖旧版 .NET 4.0 的游戏与工具使用。", PrismComponentCategory.DOTNET, "dotnet net 4.0"),
        "dotnet35sp1" to LocalizedInfo(".NET Framework 3.5 SP1", "旧游戏使用的 .NET 3.5 SP1（需 Wine 安装）。", PrismComponentCategory.DOTNET, "dotnet net 3.5", isLegacy = true),
        "dotnet35" to LocalizedInfo(".NET Framework 3.5", "旧游戏使用的 .NET 3.5（需 Wine 安装）。", PrismComponentCategory.DOTNET, "dotnet net 3.5", isSubComponent = true, isLegacy = true),
        "dotnet20sp1" to LocalizedInfo(".NET Framework 2.0 SP1", "老工具使用的 .NET 2.0 SP1（需 Wine 安装）。", PrismComponentCategory.DOTNET, "dotnet net 2.0", isSubComponent = true, isLegacy = true),
        "dotnet20" to LocalizedInfo(".NET Framework 2.0", "老工具使用的 .NET 2.0（需 Wine 安装）。", PrismComponentCategory.DOTNET, "dotnet net 2.0", isSubComponent = true, isLegacy = true),
        "dotnetcoredesktop10" to LocalizedInfo(".NET 10.0 Desktop 运行时 (LTS)", "2026 长期支持版 .NET 10 桌面运行时，供现代 C# 启动器与 Mod 工具使用。", PrismComponentCategory.DOTNET, "dotnet net 10 lts mod c#"),
        "dotnetcoredesktop8" to LocalizedInfo(".NET 8.0 Desktop 运行时", "现代 C# 游戏启动器与 Mod 工具所需的 .NET 8。", PrismComponentCategory.DOTNET, "dotnet net 8 mod"),
        "dotnetcoredesktop7" to LocalizedInfo(".NET 7.0 Desktop 运行时", "现代 .NET 7 桌面应用与工具运行时。", PrismComponentCategory.DOTNET, "dotnet net 7"),
        "dotnetcoredesktop6" to LocalizedInfo(".NET 6.0 Desktop 运行时", "主流 Mod 管理器与独立工具所需的 .NET 6。", PrismComponentCategory.DOTNET, "dotnet net 6 mod"),
        "dotnetcoredesktop3" to LocalizedInfo(".NET Core 3.1 Desktop", "旧版 .NET Core 3.1 桌面运行时。", PrismComponentCategory.DOTNET, "dotnet net 3.1", isSubComponent = true, isLegacy = true),
        "dotnetcore3" to LocalizedInfo(".NET Core 3.1 运行时", ".NET Core 3.1 基础运行时。", PrismComponentCategory.DOTNET, "dotnet net 3.1", isSubComponent = true, isLegacy = true),
        "dotnet50" to LocalizedInfo(".NET 5.0 运行时", ".NET 5.0 运行环境。", PrismComponentCategory.DOTNET, "dotnet net 5", isSubComponent = true, isLegacy = true),
        "powershell" to LocalizedInfo("PowerShell 封装层", "为依赖 PowerShell 脚本的启动器提供支持。", PrismComponentCategory.DOTNET, "powershell 脚本"),
        "powershell_core" to LocalizedInfo("PowerShell Core 核心", "PowerShell Core 主程序包。", PrismComponentCategory.DOTNET, "powershell", isSubComponent = true),

        // UI, System, Network & Classic Libraries
        "gdiplus" to LocalizedInfo("GDI+ 2D 图形绘制库", "修复 Galgame 启动器与 2D 界面图片不显示或错位。", PrismComponentCategory.UI_SYSTEM, "2d 界面 galgame"),
        "mfc42" to LocalizedInfo("MFC 4.2 老界面库", "修复 2000 年代软件与 Galgame 启动器缺失 mfc42.dll。", PrismComponentCategory.UI_SYSTEM, "mfc 老游戏 galgame"),
        "mfc40" to LocalizedInfo("MFC 4.0 复古界面库", "修复 90 年代末极老软件缺失 mfc40.dll。", PrismComponentCategory.UI_SYSTEM, "mfc 老游戏", isSubComponent = true, isLegacy = true),
        "riched20" to LocalizedInfo("RichEdit 2.0 富文本控件", "修复老游戏对话框、安装器或公告文本空白/乱码。", PrismComponentCategory.UI_SYSTEM, "文本 乱码 galgame 启动器"),
        "msftedit" to LocalizedInfo("RichEdit 4.1 富文本控件", "修复启动器日志框与多语言文本渲染异常。", PrismComponentCategory.UI_SYSTEM, "文本 启动器 galgame"),
        "msls31" to LocalizedInfo("MS Line Services 排版库", "配合 RichEdit 修复文本换行与排版问题。", PrismComponentCategory.UI_SYSTEM, "文本 排版", isSubComponent = true),
        "msxml6" to LocalizedInfo("MSXML 6.0 解析库", "修复缺失 msxml6.dll 的现代与经典游戏。", PrismComponentCategory.UI_SYSTEM, "xml 报错"),
        "msxml4" to LocalizedInfo("MSXML 4.0 解析库", "修复依赖 MSXML4 的策略与角色扮演老游戏。", PrismComponentCategory.UI_SYSTEM, "xml 报错"),
        "msxml3" to LocalizedInfo("MSXML 3.0 解析库", "修复老游戏配置脚本缺失 msxml3.dll。", PrismComponentCategory.UI_SYSTEM, "xml 报错 galgame"),
        "wsh57" to LocalizedInfo("Windows Script Host 5.7", "修复调用 VBScript/JScript 启动脚本的日系游戏。", PrismComponentCategory.UI_SYSTEM, "脚本 vbs galgame"),
        "directplay" to LocalizedInfo("DirectPlay 经典联机库", "修复依赖 DirectPlay 的经典策略/复古联机游戏缺失 dplayx.dll。", PrismComponentCategory.UI_SYSTEM, "联机 老游戏 dplay"),
        "xinput" to LocalizedInfo("XInput 手柄接口库", "补全 Xbox 手柄原生 XInput DLL（通常保持内置即可）。", PrismComponentCategory.UI_SYSTEM, "手柄 xbox"),
        "gecko" to LocalizedInfo("Wine Gecko 网页引擎", "支持内嵌 HTML 公告与启动界面的游戏。", PrismComponentCategory.UI_SYSTEM, "网页 ie html 启动器"),
        "webview2" to LocalizedInfo("Edge WebView2 网页组件", "现代启动器内嵌网页控件（需 Wine 安装）。", PrismComponentCategory.UI_SYSTEM, "网页 webview 启动器"),
        "winhttp" to LocalizedInfo("WinHTTP 网络服务库", "修复游戏内联网校验或补丁下载报错。", PrismComponentCategory.UI_SYSTEM, "网络 http"),
        "wininet" to LocalizedInfo("WinINet 网络接口库", "修复老启动器与网页接口报错。", PrismComponentCategory.UI_SYSTEM, "网络 http"),
        "urlmon" to LocalizedInfo("URLMon 链接解析库", "修复依赖 IE 内核链接解析的老启动器。", PrismComponentCategory.UI_SYSTEM, "网络 ie", isSubComponent = true, isLegacy = true),
        "iertutil" to LocalizedInfo("IE 运行时工具库", "配合 WinINet/URLMon 修复老软件界面。", PrismComponentCategory.UI_SYSTEM, "ie", isSubComponent = true, isLegacy = true),
        "sqlite3" to LocalizedInfo("SQLite3 数据库库", "补全部分工具与游戏所需的 sqlite3.dll。", PrismComponentCategory.UI_SYSTEM, "数据库 sqlite"),
        "cjkfonts" to LocalizedInfo("中日韩完整字体包", "补充思源黑体 CJK 全字库，消除生僻字方块。", PrismComponentCategory.UI_SYSTEM, "字体 乱码 方块 日文"),
        "XLiveRedist" to LocalizedInfo("Games for Windows LIVE", "修复早期微软系 PC 游戏缺失 xlive.dll。", PrismComponentCategory.UI_SYSTEM, "xlive gfwl 老游戏", isLegacy = true),
        "gfw" to LocalizedInfo("GFWL 官方安装包", "Games for Windows Live 运行库快照。", PrismComponentCategory.UI_SYSTEM, "xlive gfwl", isSubComponent = true, isLegacy = true),
        "win7" to LocalizedInfo("伪装为 Windows 7", "将当前容器的 Wine 系统版本切换为 Windows 7。", PrismComponentCategory.UI_SYSTEM, "系统版本 兼容 win7", isLegacy = true),
        "winXP" to LocalizedInfo("伪装为 Windows XP", "为 2000 年代极老游戏切换 Windows XP 兼容标识。", PrismComponentCategory.UI_SYSTEM, "系统版本 兼容 winxp 老游戏", isLegacy = true),
        "atmlib" to LocalizedInfo("Adobe Type Manager", "字体渲染辅助 DLL。", PrismComponentCategory.UI_SYSTEM, "字体", isSubComponent = true, isLegacy = true),
        "msasn1" to LocalizedInfo("MS ASN.1 编码库", "证书与安全接口辅助 DLL。", PrismComponentCategory.UI_SYSTEM, "系统", isSubComponent = true, isLegacy = true),
        "mspatcha" to LocalizedInfo("MS Patch API 库", "旧版补丁程序校验辅助 DLL。", PrismComponentCategory.UI_SYSTEM, "补丁", isSubComponent = true, isLegacy = true),
        "vbrun6" to LocalizedInfo("Visual Basic 6 运行库", "修复极老 VB6 小游戏与工具。", PrismComponentCategory.UI_SYSTEM, "vb6 老游戏", isLegacy = true),
        "aairruntime" to LocalizedInfo("Adobe/Harman AIR 运行时", "供部分 Flash/AIR 独立游戏使用。", PrismComponentCategory.UI_SYSTEM, "air flash", isLegacy = true),
        "art2kmin" to LocalizedInfo("Access 2000 运行时", "极少数依赖 Access 数据库的老软件。", PrismComponentCategory.UI_SYSTEM, "access", isSubComponent = true, isLegacy = true),
        "art2k7min" to LocalizedInfo("Access 2007 运行时", "极少数依赖 Access 2007 的软件。", PrismComponentCategory.UI_SYSTEM, "access", isSubComponent = true, isLegacy = true),
        "jet40" to LocalizedInfo("MS Jet 4.0 数据库引擎", "老式数据库引擎（需 Wine 安装）。", PrismComponentCategory.UI_SYSTEM, "数据库", isSubComponent = true, isLegacy = true),
        "mdac28" to LocalizedInfo("MDAC 2.8 数据访问组件", "老式数据访问组件（需 Wine 安装）。", PrismComponentCategory.UI_SYSTEM, "数据库", isSubComponent = true, isLegacy = true),
        "ie8_kb2936068" to LocalizedInfo("IE8 兼容补丁", "旧版 IE 兼容更新（需 Wine 安装）。", PrismComponentCategory.UI_SYSTEM, "ie", isSubComponent = true, isLegacy = true)
    )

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
