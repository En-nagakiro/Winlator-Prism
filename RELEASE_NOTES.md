# Winlator Prism 5.0 v2.0 (`5.0-prism-2.0`) 发布说明

> **构建基准**：基于上游 [StevenMXZ/Winlator-Ludashi](https://github.com/StevenMXZ/Winlator-Ludashi) `5.0` 分支（GPL-3.0 开源）。  
> **版本变更**：自 v2.0 起停止维护 Lite 精简版，统一发布单一完整版本；通过“外简内深”四层设置重构，在默认首屏提供低门槛直触体验的同时完整保留全部专家参数。  
> **统一安装包**：
> - `Winlator_Prism_5.0_v2.0.apk`（`com.winlator.prism` | `versionCode 69` | `5.0-prism-2.0` | `561,568,972` 字节）
> - SHA-256：`694bb64a8abbdabdb683b0807837f6d6593c23f762529746fd7a84b5428bbe6e`

---

## v2.0 核心更新

### 1. Prism 原生直触引擎与触屏辅助浮丸
- **全入口前置与游戏内热切换**：
  - 游戏内侧边栏默认打开「输入」页，顶部置顶三态紧凑分段条 **`直触屏 | 触控板 | 相对鼠标`**，局内随时切换并自动保存至当前游戏或容器；
  - 容器设置、单游戏设置与游戏库卡片快捷菜单均提供直触屏开关；首次引导创建的默认容器默认开启直触屏与视频软解。
- **重写直触手势引擎 (`TouchpadView`)**：
  - 移除上游固定 `50ms` 点击延迟与遗留无效开关，改为 0ms 坐标映射与边界钳制；
  - 支持单指直点/拖拽框选、双指轻点右键、双指上下滑滚轮（对话回看/地图缩放）、可选 400ms 单指长按带进度环触发右键，以及轻量化触点波纹反馈。
- **新增可折叠「触屏辅助浮丸」(`PrismTouchAssistPill`)**：
  - 直触屏模式下悬浮于屏幕边缘，提供 **`快进 (Ctrl 锁定)`、`右键`、`回看 (滚轮↑)`、`ESC`、`键盘`** 五项高频快捷键；支持拖拽记忆位置、3 秒静置自动柔暗、一键折叠为边缘微圆钮。

### 2. 四层“外简内深”设置重构与版本合并
不再用固定游戏品类预设替用户猜需求，也不再单独维护 Lite 分支，改为把全局、容器、单游戏、游戏内侧边栏四层拆清职责，高频项全部附带白话中文症状说明，专家项完整收纳到折叠/钻取区：
- **全局设置 (`SettingsComposeHost`)**：首屏仅保留 4 组高频项（外观/语言/商店/国内镜像加速、运行库/组件与备份、游戏库与操控体验、关于）；Box64/FEX 预设、自定义路径、XServer 底层、调试日志、实验功能、重装 ImageFS 与 Labs 收纳进默认折叠的「进阶与系统维护」抽屉。
- **容器编辑 (`ContainerEditorV2`)**：默认进入单页精简配置，仅保留容器底座 4 项（基础环境、默认显示与驱动、默认触控与区域、Windows 运行库组件）及中文注释；底部点击「进阶高级设置（专家区）›」进入完整 7 页专家编辑界面。
- **单游戏编辑 (`ShortcutEditorV2`)**：移除强绑三大品类的场景预设卡与入库强行改参；首屏按常见症状拆为 4 张带白话注释的卡片（名称/3 态指针模式/虚拟按键、分辨率/拉伸/限帧/WFG 补帧/HUD、4 态区域快切/DXVK 与 WineD3D 切换/FFmpeg 软解/汉化代理 DLL/运行库入口、游戏存档）；底部点击「进阶高级设置（专家区）›」进入完整 6 页专家编辑界面。
- **游戏内侧边栏 (`ModernSidebarHost`)**：打开默认停留在「输入」页，首屏只露高频控件，低频微调收纳于各页底部的「更多局内微调」折叠抽屉。
- **停止维护 Lite 版**：移除 Gradle `full`/`lite` 双 flavor 及 `app/src/lite/` 目录，CI 与本地构建统一输出 `app-release.apk`（`com.winlator.prism`）。

### 3. 代理 DLL 自动加载、三区字体与启动急救箱
- **汉化/Mod 代理 DLL 自动加载 (`PrismGameCompatEngine`)**：启动前扫描游戏 `.exe` 同级目录，对 `version.dll`、`winmm.dll`、`dinput8.dll`、`dsound.dll`、`msimg32.dll`、`usp10.dll`、`binkw32.dll` 等常见代理与中间件 DLL 自动合并写入 `WINEDLLOVERRIDES="<dll>=n,b"`，同时严格排除 `d3d8/9/10/11/dxgi/ddraw/opengl32/vulkan-1`，不干扰 DXVK/VKD3D/CNC-DDraw。
- **中 / 繁 / 日三区字体映射补齐 (`WineUtils`)**：在 `.prism_cjk_fonts_v2` 中补全 `MS Gothic`、`MS PGothic`、`MS Mincho`、`Meiryo`、`Yu Gothic`、全角日文字体名与简繁体字体名替换，并配置 `FontLink\SystemLink` 回退链。
- **启动异常 / 黑屏兼容急救箱 (`PrismCrashRecovery`)**：支持进程 15 秒内早退、未检测到可见游戏窗口，以及侧边栏手动触发三种入口；状态经 `SharedPreferences.commit()` 同步落盘，跨退出进程重启稳定生效。返回主界面后提供一键切换 `WineD3D + CNC-DDraw` / `DXVK 1.10.3`、切换日区 (`ja_JP.UTF-8`) / 简体中文 (`zh_CN.UTF-8`)、开启 `FFmpeg` 视频软解重试，或直达运行库修复中心。

### 4. 中文运行库与游戏修复中心 (`WindowsComponents`)
- 重构运行库页面为全中文名称、症状说明与关键词搜索（支持搜索 `WMP`、`BGM`、`三国志`、`VC++`、`DX9`、`OpenAL` 等），并在游戏卡片快捷菜单与单游戏编辑页直接提供入口。
- 顶部内置 3 套**一键场景修复套餐**（走国内 GitHub 镜像加速，支持完整回滚）：
  - **老游戏无 BGM / OP 播片黑屏修复包**：自动安装 `directshow`（`amstream`/`qasf`/`qcap`/`qdvd`/`qedit`/`quartz`）+ `devenum` + `l3codecx`（MP3 DirectShow 解码）+ `directmusic` + `gmdls` + `mediafoundation`，并自动开启容器原生 `directshow=1,directmusic=1`；
  - **常用运行库全家桶**：自动选用 Proton 11 ARM64EC 免安装直装版 `vcredist2005–2022_dll` + `d3dx9` + `oalinst_dll`；
  - **经典 2D / 复古策略兼容套件**：`cnc-ddraw` + `directplay` + `mfc42` + `physx`。

### 5. 修复 MT 文件管理器 / SAF 替换存档损坏问题 (`WinlatorFilesProvider`)
- 修复 `openDocument()` 在 Android 10+ 下以 `"w"` 模式覆写已有存档时不附带 `MODE_TRUNCATE`，导致新存档小于旧存档时尾部残留旧字节、游戏校验失败不读取的问题；
- 修复 `deleteDocument()` / `removeDocument()` 无法删除非空存档目录（改为符号链接安全递归删除）及 `moveDocument()` 父目录判断条件写反的问题。

### 6. 验证范围与已知边界
- **已验证（引擎核心与首轮真机实测）**：
  - 单元测试通过（`PrismV2CoreTests`、`SidebarLocaleResourcesTest`、`SidebarControllerKeyTest`、`SidebarSessionStateTest`、`SidebarMeasurementTest`、`AppLanguageSettingsTest`、`ComponentRestoreTest`）；
  - Release 统一包构建与 ZIP 完整性校验通过（`1394` 项，包含 `libsubreaper.so`、`libludashisteam.so`、`wqy-microhei.ttc`，不含任何签名密钥文件）；
  - 真机实测（Xiaomi Pad 5 Pro / 骁龙 870 / Android 14 / 2560×1600）已验证：直触单点与长按右键、触屏辅助浮丸快进锁定与折叠、侧边栏三态热切换、启动日志确认自动注入 `version,winmm` 并排除 `d3d9`、一键离线安装 6 项 BGM 修复包、跨进程重启弹出兼容急救箱。
- **未覆盖盲区**：
  - 本次第二轮改动（四层“外简内深”新 UI 布局与 Lite 合并后的统一 APK）构建期间 ADB 平板处于离线状态，**尚未在真机上目视核验新设置页、单页容器/游戏编辑页与新侧边栏折叠区渲染效果**，待连接真机后进行交互验收。
- **已知边界**：
  - 强 DRM / 光盘加密壳（AlphaROM、SoftDenchi、SecuROM、在线激活保护）不在 Wine 通用兼容范围内；
  - 微软 32 位原版 WMP10 安装包受版权与 64 位前缀限制未内置，音频修复包以 DirectShow + MP3 解码 (`l3codecx`) + DirectMusic + MIDI + Media Foundation 组合替代，具体老游戏（如《三国志10》实机音源）仍建议按实际游戏版本核验；
  - 若使用 Root / Shizuku 模式直接替换内部 `/data/data` 文件，仍需注意文件属主权限与自带文件管理器差异。

---

# 历史版本：Winlator Prism 5.0 v1.0 (`5.0-prism-1.0`)

> **构建基准**：基于上游 [StevenMXZ/Winlator-Ludashi](https://github.com/StevenMXZ/Winlator-Ludashi) `5.0` 分支（GPL-3.0 开源）。  
> **历史双版本发布**（v2.0 起已合并为单一版本）：
> - **完整版**：`Winlator_Prism_5.0_v1.0.apk`（`com.winlator.prism` | `5.0-prism-1.0`）— 保留 5.0 专业调参、性能报告与 Prism 配置口令
> - **精简版**：`Winlator_Prism_5.0_v1.0_Lite.apk`（`com.winlator.prism.lite` | `5.0-prism-1.0-lite`）— 历史精简版本

---

## v1.0 变更摘要

### 1. 零底栏纯净画廊外壳、人文暖纸视觉体系与默认免文件 WFG 补帧
- 独立包名 `com.winlator.prism`，配套哑光炭墨 × 香槟金烟晶棱镜自适应图标与独立 4096-bit 正式签名。
- **方案 B · 零底栏画廊外壳 (`PrismAtelierShell`)**：移除底部导航栏与原生 Android 顶栏，改为顶部微光胶囊四页导航。
- **人文暖纸风（Editorial Ivory & Charcoal）**：默认跟随系统切换暖象牙纸白 / 炭墨黑。
- **默认切换内置开源 WFG 补帧引擎**：开箱免外部文件，保留 LSFG 合法自导入口。

### 2. Android 15 / 16 原生 Subreaper 防孤儿进程查杀
- 集成 64KB 对齐静态 PIE `libsubreaper.so`，通过 `PR_SET_CHILD_SUBREAPER` 统一托管容器内 Wine 守护子进程；修复 `aggressiveServices` 遗漏 `winebus:2`、`winehid:2` 导致实体手柄总线服务未拉起的问题。

### 3. 全量简体中文、浅色主题商店修复与文件管理器闪退修复
- 补齐 5.0 `values-zh-rCN` 词条，改造 `StoreStyle.kt` 适配浅色主题，修复 Android FUSE 返回重复路径导致 Compose `LazyColumn` 重复键崩溃。
- 内置 `wqy-microhei.ttc` 并默认启用 `LC_ALL=zh_CN.UTF-8`（CP936），通过 `WinePeLocalizer.kt` 运行时原地汉化 `explorer.exe`、`shell32.dll` 与 4 项 `.cpl` 控制面板组件。

### 4. 国内 GitHub 镜像一键加速引擎 (`GitHubMirrorManager`)
- 统一接入组件目录、`.wcp` 包、Proton 包、驱动与 Goldberg 组件的 GitHub 下载链路；支持多节点测速、自定义反代前缀与坏节点自动回退。

### 5. 悬浮 HUD、性能报告与配置口令
- **极客悬浮 HUD**：支持 X++ / X11 帧率、`1% Low`、60 帧帧时间波形图、功耗/温度与 `WFG`/`LSFG` 标签，修复缩放切换形态越界。
- **纯净性能报告**：后台 1Hz 记录整局帧率、功耗与温度，通过 `PixelCopy` 抓取画面生成竖版性能报告，支持点击标签切换插帧/原生帧率曲线并保存相册或分享。
- **Prism 配置口令 `PRISM1:...`**：一键复制与剪贴板自动识别导入，保留本机游戏路径、存档与已装驱动。

### 6. 重制虚拟按键引擎与底层稳定性加固
- 向下兼容 `.icp` 配置，支持三套皮肤、线性马达微震、静置自动柔暗、拇指滑按滚键、游戏内所见即所得调键位与 4 套中文预设。
- 修复 DNS 切网空指针崩溃、实体手柄热插拔接管 P1、剪贴板主线程安全崩溃与 FD 泄漏、多任务划掉残留进程与限时 `WakeLock`。

---

## 上游致谢与许可

基于 [StevenMXZ/Winlator-Ludashi](https://github.com/StevenMXZ/Winlator-Ludashi) 5.0 开源代码二次开发，完整致谢与第三方声明见 [README.md](README.md) 与 [THIRD_PARTY_NOTICES.txt](THIRD_PARTY_NOTICES.txt)。遵循 **GNU General Public License v3.0 (GPL-3.0)** 开源发布。
