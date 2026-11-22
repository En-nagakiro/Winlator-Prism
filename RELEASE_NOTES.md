# Winlator Prism 5.0 v1.0 (`5.0-prism-1.0`) 发布说明

> **构建基准**：基于上游 [StevenMXZ/Winlator-Ludashi](https://github.com/StevenMXZ/Winlator-Ludashi) `5.0` 分支（GPL-3.0 开源）。  
> **双版本发布**（同源双构建，可互不冲突并存安装）：
> - **完整版**：`Winlator_Prism_5.0_v1.0.apk`（`com.winlator.prism` | `5.0-prism-1.0`）— 全量保留 5.0 专业参数与工具
> - **精简版**：`Winlator_Prism_5.0_v1.0_Lite.apk`（`com.winlator.prism.lite` | `5.0-prism-1.0-lite`）— 保留 Steam/GOG/itch.io 商店、镜像加速与 Prism HUD，砍掉 30+ 晦涩底层参数，改为单页一键「均衡推荐 / 高帧性能 / 高兼容兜底」运行模式

## 版本变更清单

### 1. 独立共存、品牌焕新与原生 Subreaper 底座
- 切换为独立共存包名 `com.winlator.prism` 与桌面名 `Winlator Prism`，配套全新冷色调几何棱镜自适应图标与独立 4096-bit 正式签名，可与 `com.ludashi.benchmark`、`com.winlator.cmod` 同机并存。
- 以原生 CMake C 源码在 `app/src/main/cpp/subreaper/` 集成 64KB 对齐静态 PIE `libsubreaper.so`（无 `PT_INTERP` 与外部共享库依赖），通过 `PR_SET_CHILD_SUBREAPER` 统一托管容器内 `wineserver`、`services.exe`、`winedevice.exe`、`plugplay.exe`、`explorer.exe` 等派生子进程，防止孤儿进程逃逸；同时在 `ProcessHelper` 中过滤包装器进程避免误判。
- 修复 `aggressiveServices` 列表遗漏 `winebus:2`、`winehid:2` 导致精简启动模式下实体手柄总线服务未拉起的问题。

### 2. 全量简体中文、纯白主题修复与上游闪退修复
- 补齐全部 5.0 `values-zh-rCN` 资源（1,614 项可翻译词条 100% 覆盖、零占位符错误），并在应用内语言选择器中新增「简体中文」选项，同时统一设置页「应用语言」「游戏平台」「国内 GitHub 镜像加速」的圆角图标卡片风格。
- **修复纯白主题下游戏平台看不清**：改造 `StoreStyle.kt` 适配纯白浅色渐变与高对比 `LocalContentColor`，并将 Steam 图标改为随主题自适应配色。
- **修复文件管理器闪退（上游 Compose `LazyColumn` 重复键缺陷）**：当 Android FUSE / MediaProvider 在 `Download` 等目录返回重复路径条目（如隐藏文件）时，原版 `FileManagerComposeHost` 会抛出 `IllegalArgumentException: Key "..." was already used` 导致点击文件管理器即闪退；现已在 `FileManagerController`、`FileManagerComposeHost`、`StorageActivity` 与 `StoreExecutablePicker` 中做路径去重防护。
- **完善 Wine 中文环境**：内置 `wqy-microhei.ttc`（文泉驿微米黑）并自动配置字体替代；中文环境下自动写入默认 `LC_ALL=zh_CN.UTF-8` / `LANG=zh_CN.UTF-8`（启用内置 `c_936.nls` / CP936），修复开始菜单「控制面板 ▸」子菜单显示 `？？？` 及 ANSI 中文程序乱码；通过 `WinePeLocalizer.kt` 运行时原地本地化 `explorer.exe`、`shell32.dll` 及 4 项 `.cpl` 控制面板组件（保持上游 Proton 11 归档 SHA-256 完整不变）。

### 3. 国内 GitHub 镜像一键加速引擎 (`GitHubMirrorManager`)
- 统一接入组件目录、`.wcp` 包（Box64 / WOWBox64 / FEXCore / DXVK / VKD3D）、Proton 包、Turnip/AdrenoTools 驱动与 Goldberg 组件的 GitHub 下载链路；不干扰 Steam / GOG / itch.io 官方 CDN 与 `api.github.com`。
- 内置 `gh-proxy.org`、`ghfast.top`、`gh-proxy.com` 三条节点 + 自定义反代前缀 + 设置页一键测速，默认智能开启，支持坏节点 / DNS 异常 / HTML 拦截页自动回退至备用节点及 GitHub 直连。

### 4. Prism 极客中文悬浮 HUD (`WinlatorHUD`)
- 升级原生 `WinlatorHUD.java`，实时采集 X++（`onNativeFrames`）与 X11（`onFrame`）帧率，计算实时 **1% Low** 与平均帧时间（`ms`），绘制 60 点帧时间波形折线图（带 16ms / 33ms 参考线）。
- 保留原版拖拽定位、缩放、透明度及双电芯功耗校正（×2），新增动态 FPS / 功耗 / 温度分级配色、`X++` / `LSFG` 后端标签及可开关「PRISM」角标。
- 默认展开「极客波形卡片」，单击悬浮窗即可一键切换「极客波形卡片 ↔ 单行极简条」。

## 上游致谢与许可

基于 [StevenMXZ/Winlator-Ludashi](https://github.com/StevenMXZ/Winlator-Ludashi) 5.0 开源代码二次开发，完整致谢列表与第三方声明见 `README.md` 与 `THIRD_PARTY_NOTICES.txt`。本软件遵循 **GNU General Public License v3.0 (GPL-3.0)** 开源发布。
