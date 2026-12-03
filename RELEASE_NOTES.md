# Winlator Prism 5.0 v2.0 (`5.0-prism-2.0`) 发布说明

> **构建基准**：基于上游 [StevenMXZ/Winlator-Ludashi](https://github.com/StevenMXZ/Winlator-Ludashi) `5.0` 分支（GPL-3.0 开源）。  
> **定位更新**：在保留 Full / Lite 双版本及 WFG 补帧、手柄、商店等全部既有能力的基础上，针对 **Galgame / 视觉小说、策略战棋与轻中度 PC 游戏** 重点重构直触屏操作、自动兼容层与中文运行库修复体验。  
> **双版本安装包**：
> - **完整版**：`Winlator_Prism_5.0_v2.0.apk`（`com.winlator.prism` | `5.0-prism-2.0` | SHA-256: `92df15a50c11bc863189c0acf3c903ecbcaaed35c3041789f493ca2e115d2836`）
> - **精简版**：`Winlator_Prism_5.0_v2.0_Lite.apk`（`com.winlator.prism.lite` | `5.0-prism-2.0-lite` | SHA-256: `5ebd30dbc515a179cae8877cb25955cb8f99f31ce875a4397fa15b540bb64cb8`）

---

## v2.0 核心更新

### 1. Prism 原生直触引擎与触屏辅助浮丸（Full / Lite）
- **全入口前置与游戏内热切换**：
  - 游戏内侧边栏「输入」顶部新增三态紧凑分段条：**`直触屏 | 触控板 | 相对鼠标`**，局内实时切换并自动保存至当前游戏或容器；
  - 容器设置、单游戏设置、游戏库卡片快捷菜单及 **Lite 精简版** 全部露出一级开关；首次引导创建的默认容器默认开启直触屏与视频软解，开箱即用。
- **重写直触手势引擎 (`TouchpadView`)**：
  - 移除上游固定 `50ms` 点击延迟与遗留死代码，改为 0ms 悬停定位 + 坐标边界钳制；
  - 支持单指直点/拖拽框选、双指轻点右键、双指上下滑动滚轮（对话回看/地图缩放）、可选 400ms 单指长按带进度环触发右键，以及轻量化触点波纹反馈。
- **新增可折叠「触屏辅助浮丸」(`PrismTouchAssistPill`)**：
  - 直触屏模式下悬浮于屏幕边缘，提供 **`快进 (Ctrl 锁定)`、`右键`、`回看 (滚轮↑)`、`ESC`、`键盘`** 五项单手高频快捷键；支持自由拖拽记忆位置、3 秒静置自动柔暗、一键折叠为边缘微圆钮不挡立绘。

### 2. 轻中度游戏与 Galgame 自动兼容层 (`PrismGameCompatEngine`)
- **汉化/Mod 代理 DLL 自动加载**：启动前扫描游戏 `.exe` 同级目录，对 `version.dll`、`winmm.dll`、`dinput8.dll`、`dsound.dll`、`msimg32.dll`、`usp10.dll`、`binkw32.dll` 等常见代理与中间件 DLL 自动合并写入 `WINEDLLOVERRIDES="<dll>=n,b"`，同时严格排除 `d3d8/9/10/11/dxgi/ddraw/opengl32/vulkan-1`，不干扰 DXVK/VKD3D/CNC-DDraw。
- **中 / 繁 / 日三区字体映射补齐**：在 `WineUtils`（`.prism_cjk_fonts_v2`）中补全 `MS Gothic`、`MS PGothic`、`MS Mincho`、`Meiryo`、`Yu Gothic`、全角日文字体名与简繁体字体名替换，并配置 `FontLink\SystemLink` 回退链。
- **引擎自动识别与三大开箱场景模式**：从文件管理器添加或直接运行 `.exe` 时，自动识别 Kirikiri、BGI/Ethornell、SiglusEngine、Artemis、YU-RIS、QLIE、CatSystem2、RealLive、Ren'Py、NScripter、LiveMaker、RPG Maker 及经典策略/DDraw 特征并预配参数；单游戏编辑页（Full / Lite）顶置「视觉小说/Gal · 策略/复古老游 · 3D/动作手柄」三选一场景卡与「简体中文 / 日区原版 / 繁体中文」区域快切栏。

### 3. 启动异常 / 黑屏兼容急救箱 (`PrismCrashRecovery`)
- 支持三种触发路径：进程 15 秒内异常退出、快捷方式未检测到可见游戏窗口即退出，或游戏内侧边栏「画面渲染 → 黑屏 / 启动异常 · 兼容急救」手动触发；状态经 `SharedPreferences` 同步落盘，兼容游戏退出后的进程重启机制。
- 返回主界面自动弹出急救弹窗，提供一键切换 `WineD3D + CNC-DDraw` / `DXVK 1.10.3`、切换日区 (`ja_JP.UTF-8`)、开启 `FFmpeg DMO` 视频软解重试，以及直达中文运行库修复中心。

### 4. 中文运行库与游戏修复中心 (`WindowsComponents`)
- 重构运行库页面为全中文名称、症状说明与关键词搜索（支持搜索 `WMP`、`BGM`、`三国志`、`VC++`、`DX9`、`OpenAL` 等），并在游戏卡片快捷菜单与 Lite 版开放入口。
- 顶部新增 3 套**一键场景修复套餐**（走国内 GitHub 镜像加速，支持完整回滚）：
  - **老游戏无 BGM / OP 播片黑屏修复包**：自动安装 `directshow`（`amstream`/`qasf`/`qcap`/`qdvd`/`qedit`/`quartz`）+ `devenum` + `l3codecx`（MP3 DirectShow 解码）+ `directmusic` + `gmdls` + `mediafoundation`，并自动开启容器原生 `directshow=1,directmusic=1`；
  - **常用运行库全家桶**：自动选用 Proton 11 ARM64EC 免安装直装版 `vcredist2005–2022_dll` + `d3dx9` + `oalinst_dll`；
  - **经典 2D / 复古策略兼容套件**：`cnc-ddraw` + `directplay` + `mfc42` + `physx`。

### 5. 修复 MT 文件管理器 / SAF 替换存档损坏问题 (`WinlatorFilesProvider`)
- 修复 `openDocument()` 在 Android 10+ 下以 `"w"` 模式覆写已有存档时不附带 `MODE_TRUNCATE`，导致新存档体积小于旧存档时尾部残留旧字节、游戏校验失败不读取的问题；
- 修复 `deleteDocument()` / `removeDocument()` 无法删除非空存档目录（改为符号链接安全递归删除）及 `moveDocument()` 父目录判断条件写反的问题。

### 6. 验证范围与已知边界
- **已验证**：
  - 单元测试通过（`PrismV2CoreTests`、`SidebarLocaleResourcesTest`、`ComponentRestoreTest`），覆盖 SAF `"w"` 截断/目录递归删除、代理 DLL 白名单与图形 DLL 排除、Kirikiri/KOEI 引擎识别及跨进程急救箱持久化；
  - 真机验证（Xiaomi Pad 5 Pro / 骁龙 870 / Android 14 / 2560×1600）：Full 与 Lite 双包共存安装、Kirikiri 引擎自动识别入库、启动日志确认自动注入 `version,winmm` 并排除 `d3d9`、Wine 中文桌面直触单点与长按右键、触屏辅助浮丸快进锁定与折叠、侧边栏三态热切换、一键离线安装 6 项 BGM 修复包、跨进程重启弹出兼容急救箱，全程无崩溃。
- **已知边界**：
  - 强 DRM / 光盘加密壳（AlphaROM、SoftDenchi、SecuROM、在线激活保护）不在 Wine 通用兼容范围内；
  - 微软 32 位原版 WMP10 安装包受版权与 64 位前缀限制未内置，音频修复包以 DirectShow + MP3 解码 (`l3codecx`) + DirectMusic + MIDI + Media Foundation 组合替代，具体老游戏（如《三国志10》实机音源）仍建议按实际游戏版本核验；
  - 若使用 Root / Shizuku 模式直接替换内部 `/data/data` 文件，仍需注意文件属主权限与自带文件管理器差异。

---

# 历史版本：Winlator Prism 5.0 v1.0 (`5.0-prism-1.0`)

> **构建基准**：基于上游 [StevenMXZ/Winlator-Ludashi](https://github.com/StevenMXZ/Winlator-Ludashi) `5.0` 分支（GPL-3.0 开源）。  
> **双版本发布**（同源独立包名，可彼此共存，也可与原版 Winlator / Ludashi / CMOD 并存安装）：
> - **完整版**：`Winlator_Prism_5.0_v1.0.apk`（`com.winlator.prism` | `5.0-prism-1.0`）— 全量保留 5.0 专业调参、性能报告与 Prism 配置口令
> - **精简版**：`Winlator_Prism_5.0_v1.0_Lite.apk`（`com.winlator.prism.lite` | `5.0-prism-1.0-lite`）— 保留 Steam / GOG / itch.io 商店、镜像加速、Subreaper 防杀与重制虚拟按键，精简为单页直觉配置（均衡推荐 / 高帧性能 / 高兼容兜底 + 一键 2x WFG 补帧）

---

## 版本变更清单

### 1. 零底栏纯净画廊外壳、人文暖纸视觉体系与默认免文件 WFG 补帧
- 独立包名 `com.winlator.prism` / `com.winlator.prism.lite`，配套全新 **哑光炭墨 × 拉丝香槟金烟晶棱镜** 自适应图标与独立 4096-bit 正式签名。
- **方案 B · 零底栏纯净画廊外壳 (`PrismAtelierShell`)**：彻底移除底部导航栏与原生 Android 顶栏，改为自研 Compose 建筑感顶栏（真实烟晶微徽标 + 建筑极细线 `prism` 矢量字标 + 轻盈微光胶囊四页导航，竖屏 / 横屏 / 文件管理完全统一，消除浅色横屏黑块与冷启动系统栏黑闪）；全站游戏库、容器、控制与设置四页视觉语言 100% 统一。
- **人文暖纸风（Editorial Ivory & Charcoal）**：默认「跟随系统（暖纸 / 炭墨）」双色自适应主题，以温润象牙纸白 / 徕卡炭墨黑配香槟青铜点缀贯穿主壳、商店、游戏内侧边栏、虚拟按键与性能 HUD。
- **默认切换内置开源 WFG 补帧引擎**：Full 与 Lite 默认补帧引擎切为开源内置 **WFG**（免外部文件、开箱即用，修复 Lite 一键 2x 补帧并让 HUD 动态显示 `WFG` / `LSFG` 标签）；Full 版保留 `LSFG` 可选，附清晰合法自导提示（严守 GPL-3.0 与版权边界，绝不内置商业 `Lossless.dll`）。

### 2. Android 15 / 16 原生 Subreaper 防孤儿进程查杀
- 在 `app/src/main/cpp/subreaper/` 以原生 CMake C 源码集成 64KB 对齐静态 PIE `libsubreaper.so`（无 `PT_INTERP` 与外部共享库依赖），通过 `PR_SET_CHILD_SUBREAPER` 统一托管容器内 `wineserver`、`services.exe`、`winedevice.exe`、`plugplay.exe`、`explorer.exe` 等派生子进程，缓解 Android 15/16 系统后台孤儿进程查杀；同步适配 `ProcessHelper` 过滤包装器进程避免误判。
- 修复 `aggressiveServices` 遗漏 `winebus:2`、`winehid:2` 导致精简启动模式下实体手柄总线服务未拉起的问题。

### 3. 全量简体中文、纯白主题商店修复与文件管理器闪退修复
- 100% 补齐 5.0 全部 `values-zh-rCN` 词条，排查并本地化游戏库筛选条、操作弹窗、屏幕方向菜单与游戏内侧边栏残留英文，应用内语言选择器新增「简体中文」。
- **修复浅色主题下游戏平台看不清**：改造 `StoreStyle.kt` 适配浅色背景与高对比图标，Steam / GOG / itch.io 页面在浅色与深色下均清晰可读。
- **修复文件管理器闪退**：解决 Android FUSE 返回重复路径导致 Compose `LazyColumn` 重复键崩溃的问题，在 `FileManagerController`、`FileManagerComposeHost`、`StorageActivity` 与 `StoreExecutablePicker` 中统一去重防护。
- **完善 Wine 中文环境**：内置 `wqy-microhei.ttc`（文泉驿微米黑）并自动配置字体替代；中文环境默认启用 `LC_ALL=zh_CN.UTF-8`（CP936），修复开始菜单「控制面板 ▸」及 ANSI 中文程序乱码；通过 `WinePeLocalizer.kt` 运行时原地本地化 `explorer.exe`、`shell32.dll` 与 4 项 `.cpl` 控制面板组件（保持上游 Proton 11 压缩包校验值不变）。

### 4. 国内 GitHub 镜像一键加速引擎 (`GitHubMirrorManager`)
- 统一接入组件目录、`.wcp` 包（Box64 / WOWBox64 / FEXCore / DXVK / VKD3D）、Proton 包、Turnip/AdrenoTools 驱动与 Goldberg 组件的 GitHub 下载链路；不干扰 Steam / GOG / itch.io 官方 CDN 与 `api.github.com`。
- 内置多条国内镜像节点 + 自定义反代前缀 + 设置页一键测速，默认智能开启，遇坏节点 / DNS 异常 / HTML 拦截页自动回退至备用节点与 GitHub 直连。

### 5. Prism 极客悬浮 HUD、纯净性能报告与配置口令
- **极客悬浮 HUD（Full / Lite）**：实时采集 X++ 与 X11 帧率，新增 **1% Low**、60 帧帧时间波形图（16ms / 33ms 参考线）、动态分级配色、`WFG`/`LSFG` 与 `X++` 后端标签，单击悬浮窗一键切换「波形卡片 ↔ 单行极简条」。**修复 HUD 缩放后由方形切换条形飞出屏幕外的问题**（固定左上角缩放锚点 + 全链路 `6dp` 屏幕安全区钳制）。
- **纯净性能报告（Full 完整版专享）**：后台 1Hz 静默低开销记录整局帧率（支持最高 2400 FPS 自适应纵轴）、功耗与温度；侧边栏点击「生成性能报告」通过 `PixelCopy` 抓取实机画面并渲染 **纯净画廊白 + 微蓝点缀** 竖版性能报告，**点击右上角 `WFG` 标签可实时切换插帧输出帧率与原生帧率曲线**，一键保存至 `Pictures/WinlatorPrism` 或分享；游玩满 2 分钟退出时静默缓存最近报告，容器页顶栏可随时回看。
- **Prism 配置口令 `PRISM1:...`（Full 完整版专享）**：性能报告、容器菜单与单游戏菜单支持一键复制紧凑配置口令；导入时自动识别剪贴板口令（支持从整段评论自动提取），先预览参数对照表再一键应用，严格保留本机游戏路径、存档与已装驱动版本。

### 6. Prism 现代虚拟按键引擎
- 100% 向下兼容既有 `.icp` 配置与手柄映射，提供「棱镜玻璃 / 极简线框 / 原版经典」三套皮肤、线性马达微震、3 秒静置自动柔暗、拇指滑按滚键、游戏内实时所见即所得调键位，以及 4 套现代中文预设，修复原版 `PC Gamepad` 十字键右键错绑。

### 7. 底层运行时稳定性加固
- 修复切网 / VPN / 无 DNS 时的容器启动崩溃，优先 IPv4 DNS，中文环境兜底 `223.5.5.5`，清理残留 `.X*-lock` 锁文件；
- 实体手柄热插拔自动接管 Slot 0 (Player 1) 并自动隐显虚拟按键；
- 修复 Android ↔ Wine 剪贴板主线程安全崩溃、非文本 `NPE` 与 `Socket` FD 泄漏，默认开启剪贴板共享；
- 修复划掉多任务残留进程、`/proc` FD 泄漏、`wineserver` 冻结唤醒顺序、切后台停止 HUD 轮询，并接通「后台暂停 Wine」设置与限时防漏 `WakeLock`。

---

## 上游致谢与许可

基于 [StevenMXZ/Winlator-Ludashi](https://github.com/StevenMXZ/Winlator-Ludashi) 5.0 开源代码二次开发，完整致谢与第三方声明见 [README.md](README.md) 与 [THIRD_PARTY_NOTICES.txt](THIRD_PARTY_NOTICES.txt)。遵循 **GNU General Public License v3.0 (GPL-3.0)** 开源发布。
