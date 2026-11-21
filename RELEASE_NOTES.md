# Winlator 雪豹 5.0 v1.0 (`5.0-leopard-1.0`) 发布说明

> **构建基准**：基于上游 [StevenMXZ/Winlator-Ludashi](https://github.com/StevenMXZ/Winlator-Ludashi) `5.0` 分支（GPL-3.0 开源）。  
> **包名与版本**：`com.winlator.leopard` | `versionCode 68` | `versionName 5.0-leopard-1.0`  
> **状态说明**：本版本已完成 Android 14（小米平板 5 Pro / 骁龙 870）端到端实测；Android 16 / Flyme 12.6 机型需在目标真机完成复测后再正式公开推送 GitHub Release。

## 版本变更清单

### 1. 独立共存与原生 Subreaper 底座
- 切换为独立共存包名 `com.winlator.leopard` 与桌面名「Winlator 雪豹」，配套全新冷色调雪豹自适应图标，可与 `com.ludashi.benchmark`、`com.winlator.cmod` 同机并存。
- 以原生 CMake C 源码在 `app/src/main/cpp/subreaper/` 集成 64KB 对齐静态 PIE `libsubreaper.so`（无 `PT_INTERP` 与外部共享库依赖），通过 `PR_SET_CHILD_SUBREAPER` 统一托管容器内 `wineserver`、`services.exe`、`winedevice.exe`、`plugplay.exe`、`explorer.exe` 等派生子进程，防止孤儿进程逃逸；同时在 `ProcessHelper` 中过滤包装器进程避免误判。
- 修复 `aggressiveServices` 列表遗漏 `winebus:2`、`winehid:2` 导致精简启动模式下实体手柄总线服务未拉起的问题。

### 2. 全量简体中文与 Wine 中文环境
- 补齐全部 5.0 `values-zh-rCN` 资源（701 项基础字符串零占位符错误，以及 X++、LSFG/WFG、Steam/GOG/itch.io、存储管理、侧边栏、HUD 全部扩展资源），并在应用内语言选择器中新增「简体中文」选项。
- 全面排查并替换 Kotlin Compose 及 Java 侧边栏（`OnboardingAccessUi`、`WindowsComponents`、`UpstreamUpdates`、`SidebarCleanupView`、`IngameSidebarThemeLayout`、`MainActivity` 关于弹窗）中的硬编码英文。
- 严格保留 Wine 注册表键名、驱动名与底层键值不被误译。
- 内置 `wqy-microhei.ttc`（文泉驿微米黑）并在容器启动时自动配置字体替代；新增 `WinePeLocalizer.kt` 运行时原地本地化 `explorer.exe`、`shell32.dll` 及 `appwiz.cpl`、`desk.cpl`、`joy.cpl`、`inetcpl.cpl` 显示字符串（不修改上游 Proton 11 归档校验值，亦不触碰 `SHGetFolderPathW` 路径 ID `45..95`）。
- 汉化开始菜单快捷方式并补充「控制面板」与「游戏控制器测试 (`joy.cpl`)」快捷入口。

### 3. 国内 GitHub 镜像一键加速引擎 (`GitHubMirrorManager`)
- 统一接入组件目录、`.wcp` 包（Box64 / WOWBox64 / FEXCore / DXVK / VKD3D）、Proton 包、Turnip/AdrenoTools 驱动与 Goldberg 组件的 GitHub 下载链路；不干扰 Steam / GOG / itch.io 自身 CDN 与 `api.github.com`。
- 内置 `gh-proxy.org`、`ghfast.top`、`gh-proxy.com` 三条实测可用节点 + 自定义反代前缀输入框 + 设置页一键测速。
- 默认智能开启；支持坏节点 / DNS 异常 / HTTP 错误 / HTML 拦截页自动回退至备用节点及 GitHub 直连。

### 4. 雪豹极客中文悬浮 HUD (`WinlatorHUD`)
- 升级原生 `WinlatorHUD.java`，实时采集 X++（`onNativeFrames`）与 X11（`onFrame`）帧率，计算实时 **1% Low** 与平均帧时间（`ms`），绘制 60 点帧时间波形图（带 16ms / 33ms 参考线）。
- 保留原版拖拽定位、缩放、透明度及双电芯功耗校正（×2），新增动态 FPS / 功耗 / 温度分级配色、`X++` / `LSFG` 后端标签及可开关「雪豹」角标。
- 默认展开「极客波形卡片」，单击悬浮窗即可一键切换「极客波形卡片 ↔ 单行极简条」。

## 已实测范围与待复测边界

- **已完成真机闭环验证（小米平板 5 Pro / LineageOS Android 14 / 骁龙 870 / 4KB 页）**：
  - 与 `com.ludashi.benchmark` 同机并存安装与雪豹自适应图标显示；
  - 全部主界面 / 容器编辑 / 设置页 / 镜像测速 / 侧边栏简体中文显示；
  - 容器启动（X++ + Proton 11.0-7 ARM64EC）及 `libsubreaper.so` 完整进程树托管；
  - 实机 3D OpenGL 场景下雪豹 HUD 实时 FPS / 1% Low / 帧时间波形 / 功耗温度渲染及单击折叠、拖拽定位；
  - Wine 任务栏「开始」、控制面板及 4 项 `.cpl` 子项文泉驿中文渲染；
  - 镜像加速一键测速，以及刻意填入失效节点 `https://dead-mirror-node.invalid/` 后的毫秒级自动回退与 `.wcp` 实包拉取；
  - Linux `/system/bin/uinput` 内核级 Xbox 360 实体手柄热插拔、按键与摇杆端到端事件链路。
- **尚未在目标设备复测（请勿提前视为通过）**：
  - Android 16 / Flyme 12.6（如魅族 21 Note）真机 Subreaper 防孤儿回收与 16KB 页兼容复测；
  - 真实蓝牙 / USB-C 实体手柄在魅族 21 Note 上的实机按键手感复测。

## 上游致谢与许可

基于 [StevenMXZ/Winlator-Ludashi](https://github.com/StevenMXZ/Winlator-Ludashi) 5.0 开源代码二次开发，完整致谢列表与第三方声明见 `README.md` 与 `THIRD_PARTY_NOTICES.txt`。本软件遵循 **GNU General Public License v3.0 (GPL-3.0)** 开源发布。
