<p align="center">
  <img src="logo.png" width="108" alt="Winlator Prism" />
</p>

<h1 align="center">Winlator Prism 5.0 (v2.0)</h1>

<p align="center">
  基于 <a href="https://github.com/StevenMXZ/Winlator-Ludashi">Winlator-Ludashi 5.0</a> 构建的独立开源中文发行版（GPL-3.0）<br />
  原生直触屏与中文输入法桥接 · 68 款一键抄作业预设库 · 60 FPS 默认温控与兼容急救箱 · Steam 离线回退与存档快照 · Android 15/16 防杀与完整容器迁移
</p>

---

## 发行版本说明

自 **v2.0** 起合并为单一统一版本发布，不再单独维护 Lite 精简版（原 Lite 追求的简洁首屏已直接合入主版本，并保留完整的专家设置钻取入口）：

| 项目 | 说明 |
| :--- | :--- |
| **APK 文件名** | `Winlator_Prism_5.0_v2.0.apk`（`562,996,316` 字节 / `536.92 MiB`） |
| **SHA-256** | `1c1584035c0b1eac13a8d87b1b1440c609864194c6e739d97bdef49581e6ce30` |
| **包名** | `com.winlator.prism`（独立签名，可与原版 Winlator / Ludashi / CMOD 同机共存） |
| **界面结构** | 首屏单页高频项 + 白话中文注释；全量专业参数完整收纳于「进阶高级设置（专家区）」 |
| **内置能力** | 原生直触屏与磁吸微图标浮丸、中文输入法桥接、68 款分芯片预设库（一键抄作业）、中文运行库与 BGM 套装、自动加载汉化代理 DLL、Steam/GOG/itch.io 商店与离线回退/云存档快照、5 节点防卡死镜像加速、完整容器备份迁移、Subreaper 防杀、WFG/LSFG 补帧、实时 15 秒性能曲线侧边栏、双主题性能报告与 `PRISM1:` 配置口令 |
| **真机验收状态** | 本次打包期间 ADB 设备离线；自动化单元测试（26 个测试类、125 条用例）、`:app:lintVitalRelease`、`:app:assembleRelease`、三语词条对齐与 APK ZIP 完整性审计已通过，Batch 1 + Batch 2 的视觉渲染、触控手势与实体手柄交互待真机安装验收 |

---

## 核心特性与改进

### 1. Prism 原生直触引擎与磁性触屏辅助浮丸
- **全入口前置与游戏内热切换**：游戏内侧边栏默认直接打开「输入」页，顶部置顶 `直触屏 | 触控板 | 相对鼠标` 三态切换条，局内随时生效并保存至当前游戏或容器；新建默认容器默认启用直触屏；首次进入直触屏会话时在底部显示 4 秒手势引导提示（点击可立即关闭，仅显示一次）。
- **直触手势引擎 (`TouchpadView`)**：移除上游 50ms 点击延迟，采用 0ms 坐标映射与边界钳制；支持单指直点/拖拽、双指轻点右键、双指上下滑滚轮/回看、可选 400ms 单指长按右键及触点波纹反馈。
- **磁性微图标触屏辅助浮丸 (`PrismTouchAssistPill`)**：直触屏模式下悬浮于屏幕边缘，采用 Canvas 几何微图标提供 `快进 (Ctrl 锁定)`、`右键`、`回看 (滚轮↑)`、`ESC`、`键盘` 五项快捷键；支持拖拽松手后自动磁吸靠边、3 秒静置自动柔暗、双色浅/深主题适配与一键折叠为边缘微菱形钮。

### 2. 四层“外简内深”设置架构与默认防踩坑保护
针对原版全局设置、容器设置、单游戏设置与侧边栏参数大量重复、新手无从下手的问题，重新划分四层职责，并修正高发默认配置缺陷：
- **全局设置 (`SettingsComposeHost`)**：首屏仅保留外观/语言/商店/镜像加速、组件与备份、游戏库与操控体验、关于 4 组常用项；Box64/FEX 预设、自定义路径、XServer 底层、调试日志、实验功能、重装 ImageFS 与 Labs 默认折叠于「进阶与系统维护」。
- **容器编辑 (`ContainerEditorV2`)**：默认单页仅展示容器底座项（Wine/Proton 版本、默认分辨率与显卡驱动、默认触控与语言区域、Windows 运行库组件）并附中文说明；底部可进入完整 7 页「进阶高级设置（专家区）」。新建容器默认启用 **60 FPS 帧率上限**（附 `30 FPS | 60 FPS | 不限` 快捷切换，避免 2D/Galgame 跑满 200+ 帧过热），且 32 位 WoW64 CPU 亲和默认跳过 `CPU0` 并附中文提示。
- **单游戏编辑 (`ShortcutEditorV2`)**：首屏围绕实际排障与高频调整分为 4 张注释卡（操控方式与虚拟按键、分辨率/拉伸/`30|60|不限` 限帧/补帧/HUD、4 态区域快切 / DXVK 与 WineD3D 切换 / FFmpeg 软解 / 一键「隐藏虚拟机/驱动特征」/ 汉化代理 DLL / 运行库入口、游戏存档）；保留用户手动写入的 `TU_DEBUG` 标志位（如 `deck_emu`、`nolrz`）不再被保存时误删；底部可进入完整 6 页专家区。
- **游戏内侧边栏 (`ModernSidebarHost`)**：默认打开「输入」页，首屏只保留高频开关，次要微调项折叠于各页底部的「更多局内微调」。
- **首次引导自检 (`OnboardingComposeHost` / `OnboardingAccessUi`)**：实时展示检测到的 GPU 与自动匹配的驱动策略（Turnip 或 `System Wrapper + DXVK 1.10.3` 安全回退），并在 Android 13+ 显式引导授予通知权限与忽略电池优化。

### 3. 一键抄作业预设库、中文运行库修复与兼容急救箱
- **68 款游戏预设库（「一键抄作业」，`PrismGamePresets`）**：离线内置 68 款常见游戏配置（独立/轻度 18、Galgame/视觉小说 18、复古策略/老游戏 16、热门 3D/Steam 16），按 `.exe`、文件夹名、中英文别名与 Steam AppID 自动匹配，并依本机芯片档位（骁龙 Turnip / 骁龙 8 至尊与 8s Gen 4 / 天玑 Mali / 通用低配）自动调整驱动与 DXVK 版本；套用时保留本机路径、存档与已装驱动，支持通过镜像按需拉取远程目录并静默回退离线库。
- **中文运行库与游戏修复中心 (`WindowsComponents`)**：全中文组件名、症状说明与关键词搜索（如 `WMP`、`BGM`、`三国志`、`VC++`、`DX9`、`OpenAL`），内置 3 套一键离线修复包（走国内 GitHub 镜像加速，支持逐项回滚）：
  - **老游戏无 BGM / OP 播片黑屏修复包**：`directshow` + `devenum` + `l3codecx` + `directmusic` + `gmdls` + `mediafoundation`，并自动写入原生 `directshow=1,directmusic=1`；
  - **常用运行库全家桶**：自动匹配 Proton 11 ARM64EC 免安装直装版 `vcredist2005–2022_dll` + `d3dx9` + `oalinst_dll`；
  - **经典 2D / 复古策略兼容套件**：`cnc-ddraw` + `directplay` + `mfc42` + `physx`。
- **自动代理 DLL 注入、中文路径预警与三区字体 (`PrismGameCompatEngine` & `WineUtils`)**：启动时自动扫描 `.exe` 同级目录中的常见汉化/Mod 代理 DLL（如 `version.dll`、`winmm.dll`、`dinput8.dll` 等，默认严格排除图形封装 DLL，并提供单游戏显式开启 `prismAllowGpuProxyDll` 的进阶通道）；启动前检测中文/非 ASCII 路径并弹窗提醒（支持对该游戏忽略）；补全简/繁/日三区字体映射与 `FontLink`。
- **启动异常 / 黑屏兼容急救箱 (`PrismCrashRecovery`)**：进程 15 秒内早退、未检测到可见窗口或侧边栏手动触发后自动弹出，提供浅显中文诊断横幅（缺失 DLL 日志提示、中文路径、Unity 引擎、32 位 FEXCore 崩溃等），支持一键切换 **`FEXCore ↔ Box64`（专治汉化补丁闪退）**、**Unity `-force-gfx-direct` + `WINEDEBUG=-all`**、**`DXVK 2.3.1` 经典回退**、**`X++ ↔ X11` 显示服务切换**、`WineD3D + CNC-DDraw`、日区/中区切换、开启 `FFmpeg` 软解或直达运行库修复中心。
- **存储挂载、相册防污染与完整容器迁移 (`FileUtils` / `StorageBackup` / `WinlatorFilesProvider`)**：
  - 修复 Android 15 外置 TF/SD 卡 SAF 路径解析与静默清空问题（优先调用 `StorageManager`/`StorageVolume`，显式校验所有文件访问权限并给出中文引导）；
  - 导入或启动本地游戏时自动在游戏子目录写入 `.nomedia`（严格跳过存储根目录、`Download`、`DCIM`、`Pictures` 等系统相册目录），避免解包贴图刷爆手机相册；
  - `StorageBackup` 支持导出容器配置、轻量化注册表、桌面快捷方式、图标与存档，并在目标容器不存在时自动重建迁移；
  - 修复 Android 10+ 下 SAF/MT 文件管理器以 `"w"` 模式替换存档时不截断尾部导致存档损坏、非空目录无法删除及移动校验反转的问题。

### 4. 零底栏掌机画廊、Bento 详情页、三段式启动幕布与悬浮驾驶舱侧边栏
- **持久化零底栏画廊外壳 (`PrismAtelierShell` / `MainActivity`)**：将顶部微光胶囊四页导航托管于 Activity 级持久化壳层，切页时顶部指示胶囊以弹簧平滑滑动且不再随 Fragment 重建闪烁；支持日间暖象牙纸白 / 夜间炭墨黑自适应双色主题。
- **掌机优先游戏库与程序化卡带封面 (`BitmapComposeCompat` / `LandscapePagerCore` / `PrismCartridgeCover`)**：
  - 竖屏顶部提供可随滚动收起的 Hero 视觉舞台（带封面主色动态氛围光，浅色象牙主题限制低透明度防脏色）与单手封面 Dock，向下滚动平滑过渡至 2:3 海报网格或紧凑列表；无封面的本地 `.exe` 自动生成带图标微框与等高线纹理的程序化 Prism 卡带封面，并显示单游戏近期平均帧率；
  - 横屏提供 PS5 / SteamOS 风格宽屏主舞台（`Crossfade` 渐变切背景、顶部时间/电量/手柄状态条、底部横向封面带），支持触控滑动与实体手柄导航（方向键切卡、`A` 启动、`X` 详情、`L1/R1` 切主标签）；
  - 详情页 (`GameDetailComposeHost`) 重构为 2×2 等宽数据 Bento 磁贴与双列图形操作网格，集成配置、一键抄作业、运行库/BGM、存档、自定义封面、进入容器与导出/快捷方式。
- **三段式 Compose 启动幕布 (`PreloaderDialog` / `PrismLaunchCurtainHost`)**：以真实启动检查点驱动三阶段进度胶囊（`准备环境` → `加载驱动与渲染` → `启动游戏窗口`）与取消按钮，并遵守「启动时隐藏加载条」选项。
- **悬浮烟晶亚克力局内侧边栏与双主题性能报告 (`ModernSidebarHost` / `PrismPerformanceReport`)**：
  - 清除侧边栏外层不透明 XML 背景，使 24dp 圆角烟晶亚克力面板悬浮于实时游戏画面之上；顶部内置仅在侧边栏展开时按 1Hz 采样的近 15–18 秒实时 FPS 曲线卡与 4 格快捷开关（`WFG 补帧`、`直触屏`、`性能 HUD`、`输入键盘`）；
  - 性能报告修正版本标识为 `v2.0`，移除违和冰川蓝，支持预览与导出时一键切换「纯净白 / 炭墨金」双色主题；单游戏近期平均帧率在短时局结束时即轻量化持久化至 `prism_game_fps.json`（上限 200 条）。
- **容器硬件铭牌、首次引导品牌屏与关于弹窗 (`ContainersComposeHost` / `OnboardingComposeHost` / `PrismAboutDialog`)**：冷启动首屏先在后台解压并探测内置 Turnip 驱动再判定兼容策略，防止首次安装误判降级；容器卡片与设置页展示兼容层/驱动/转译器/空间铭牌，关于页与 68 款预设库弹窗统一采用透明叠加浮层。

### 5. 默认内置开源 WFG 补帧（免外部文件）
- 默认帧生成引擎设为开源内置 **WFG**，Vulkan 后端开启后即可使用 2x/3x/4x 帧生成，无需额外文件；同时保留 **LSFG** 选项供已购买 Steam 版 *Lossless Scaling* 的用户自行导入本地 `Lossless.dll`（遵循 GPL-3.0，不内置商业 DLL）。

### 6. Android 15 / 16 / 17 原生 Subreaper、BTI 兼容与底层稳定性加固
- **原生 ARM64 Subreaper (`libsubreaper.so`)**：64KB 段对齐静态 PIE、零外部依赖，通过 `PR_SET_CHILD_SUBREAPER` 将 `wineserver`、`services.exe`、`winedevice.exe`、`plugplay.exe`、`explorer.exe` 收拢到受管进程树；启动前自动将 `RLIMIT_NOFILE` 软限制提至硬限制上限以缓解 Wine ESYNC `eventfd` 句柄耗尽，主进程退出后执行最长 3 秒有界回收避免退出游戏后容器残留挂起；同步修复精简启动模式遗漏 `winebus:2`、`winehid:2` 导致实体手柄总线未拉起的问题。
- **Android 17 / ARM64 BTI `SIGILL` 加固 (`adrenotools` / `wrapper.tzst`)**：将 `linkernsbypass` 符号解析改为 `linkernsbypass_load_status()` 首次调用惰性初始化，限制 `dlopen` 指令扫描为 32 条并修正 `mprotect` 目标页与 `HWCAP2_BTI` 落点检查；重编并重打包容器侧 `wrapper.tzst`（`usr/lib/libadrenotools.so`、`usr/lib/libhook_impl.so` 均不依赖 `libandroid.so` 且无 `INIT_ARRAY` 构造函数）。
- **X++ 渲染开销优化与空指针防护**：同步上游 `X++` 逐帧 CPU/渲染路径精简（`ludashix11` + `VulkanRendererContext`），并为 `displayx.cpp` 补全窗口与光标控制空指针检查。

### 7. 全量简体中文、原生输入法桥接、Steam 离线回退、镜像加速与底层稳定性
- **中文与 CP936 运行环境**：补齐 `values-zh-rCN` 词条，内置 `wqy-microhei.ttc` 字体，默认启用 `LC_ALL=zh_CN.UTF-8`（CP936），通过运行时 PE 本地化器（`WinePeLocalizer.kt`）原地汉化 `explorer.exe`、`shell32.dll` 与 4 项 `.cpl` 控制面板组件。
- **原生 Android 中文输入法桥接与非剪贴板 Unicode KeySym 注入 (`PrismImeBridgeView` / `Keyboard` / `ludashix11`)**：在游戏内呼出系统输入法时，ASCII 字符直发 X11 键码，中文/日文字符通过剪贴板安全桥接并保留原剪贴板内容；关闭剪贴板同步时通过空闲键码动态重映射 + `MappingNotify` 在 X11 与默认 X++ 下直接注入 Unicode/CJK/西里尔/Emoji 字符。
- **Steam 下载修复、离线回退与云存档防覆盖快照 (`ludashi-steam-client` / `SteamCatalog` / `PrismSteamOffline` / `PrismSteamSaveSnapshot`)**：在 Rust 下载写入器中忽略 exFAT 外置盘 `chmod` 返回的 `EPERM`、写入常规文件前替换符号链接并使用 `O_NOFOLLOW`；按已拥有 PICS 许可包修正 Depot 体积估算与进度/ETA 统计；无网状态下已安装游戏自动回退本地离线票据或临时 Goldberg 离线配置；云存档覆写本地前自动保留最近 5 份快照并支持恢复。
- **5 节点国内 GitHub 镜像与防卡死看门狗 (`GitHubMirrorManager`)**：内置 5 个常用反代节点，接管组件、`.wcp`、Proton 与驱动下载链路（不干扰商店 CDN）；支持 15 秒 0 字节卡死检测、拦截 HTML 伪装页、失败节点 5 分钟自动降权轮换并最终回退直连。
- **手柄、显示与切屏稳定性加固**：修复双向扳机开机半按与 L2/R2 共享轴互相抵消问题，增强 Switch Joy-Con / Xbox USB 与蓝牙识别并排除带摇杆标志的实体键盘；修复 `X++` 顶部标题栏指针触达（`y = 0`）与切出微信再返回时的黑屏重绘；`ContainerSessionGate` 升级带租约令牌与陈旧锁自动回收，避免异常退出后容器无法再次进入。
- **重制虚拟按键、悬浮 HUD 与性能报告**：向下兼容 `.icp` 配置，提供 3 套皮肤、线性马达短震、静置自动柔暗、ABXY 滑按、局内拖拽调键与 4 套中文预设；HUD 展示 FPS、`1% Low`、帧时间波形、功耗（双电芯 ×2）、温度与 `WFG`/`LSFG` 标签，支持 `PixelCopy` 竖版性能报告与 `PRISM1:...` 配置口令；包含 DNS 兜底（`223.5.5.5`）、实体手柄热插拔 P1 接管、多任务划掉回收子进程与限时 `WakeLock`。

---

## 常见问题 (FAQ)

- **Q：v2.0 为什么没有 Lite 精简版了？**  
  A：v2.0 主版本已将全局、容器、单游戏和侧边栏四层设置重构为“首屏单页高频项 + 底部折叠/钻取专家区”，新手开箱复杂度已与原 Lite 持平，同时保留了全部进阶调参与性能报告能力，因此合并为单一版本维护。
- **Q：为什么不直接内置 `Lossless.dll`？**  
  A：`Lossless.dll` 属于商业软件 *Lossless Scaling* 的受版权保护文件，随 GPL-3.0 开源项目分发构成侵权。Winlator Prism 默认内置开源 **WFG** 补帧，并保留 LSFG 合法自导入口。
- **Q：游戏左上角出现绿色柱状图与 `Draw calls / Barriers` 怎么关？**  
  A：那是 DXVK 底层调试叠加层（`DXVK_HUD`），并非 Prism 性能 HUD。请在对应容器或单游戏的「进阶高级设置（专家区）」中关闭「DXVK 监控叠加层」或在环境变量中删除 `DXVK_HUD`（若游戏目录自带 `dxvk.conf`，删除其中的 `dxvk.hud` 行即可）。

---

## 从源码构建

### 环境要求
- JDK 17 或 JDK 21（CI 使用 Eclipse Temurin 17）
- Android SDK：`platforms;android-35`、`build-tools;35.0.0`、`cmake;3.22.1`、`ndk;29.0.14206865`
- `glslangValidator`（用于 Vulkan 着色器编译）
- Rust 工具链及 `aarch64-linux-android` target（用于编译内置 `libludashisteam.so`）

### 编译命令
```bash
git clone --recursive https://github.com/En-nagakiro/Winlator-Prism.git
cd Winlator-Prism

# 可选：配置正式版签名环境变量（未设置时 release 将自动回退为 debug 签名）
export PRISM_KEYSTORE_PATH="/path/to/winlator-prism-release.jks"
export PRISM_STORE_PASSWORD="<store-password>"
export PRISM_KEY_ALIAS="prism"

# 编译统一正式版 APK（输出位于 app/build/outputs/apk/release/app-release.apk）
./gradlew :app:assembleRelease
```

### GitHub Actions CI 配置
仓库 `.github/workflows/build.yml` 通过手动触发（`workflow_dispatch`）运行原生 C++ 测试、Android 单元测试与单版本签名打包，如需正式签名请配置以下 Repository Secrets：
- `PRISM_KEYSTORE_B64`：PKCS12 Keystore 的 Base64 编码
- `PRISM_STORE_PASSWORD`：Keystore 密码
- `PRISM_KEY_ALIAS`（可选，默认 `prism`）

---

## 上游致谢与开源许可 (Credits & License)

本项目完整保留上游 Git 提交历史并严格遵循 **[GNU General Public License v3.0](LICENSE)**；第三方组件许可与原版 Winlator MIT 声明保留于 [THIRD_PARTY_NOTICES.txt](THIRD_PARTY_NOTICES.txt)。

特别致谢：
- **[StevenMXZ/Winlator-Ludashi (5.0)](https://github.com/StevenMXZ/Winlator-Ludashi)** — 本发行版直接上游底座（X++ 原生渲染后端、Proton 11 ARM64EC、Compose 界面架构、游戏平台集成与 WFG/LSFG 帧生成框架）
- **[brunodev85/winlator](https://github.com/brunodev85/winlator)** — Winlator 原版作者
- **[Pipetto-crypto/winlator](https://github.com/Pipetto-crypto/winlator)** — Winlator Bionic 原作者
- **[coffincolors/winlator](https://github.com/coffincolors/winlator)** — Winlator CMOD 维护者
- **Wine** ([winehq.org](https://www.winehq.org/))、**Box86 / Box64** ([ptitSeb](https://github.com/ptitSeb))、**FEX-Emu** ([FEX-Emu/FEX](https://github.com/FEX-Emu/FEX))、**PRoot** ([proot-me.github.io](https://proot-me.github.io))
- **Mesa (Turnip / Zink / VirGL)** ([mesa3d.org](https://www.mesa3d.org))、**DXVK** ([doitsujin/dxvk](https://github.com/doitsujin/dxvk))、**VKD3D** ([gitlab.winehq.org/wine/vkd3d](https://gitlab.winehq.org/wine/vkd3d))、**D8VK** ([AlpyneDreams/d8vk](https://github.com/AlpyneDreams/d8vk))、**CNC DDraw** ([FunkyFr3sh/cnc-ddraw](https://github.com/FunkyFr3sh/cnc-ddraw))
- **Frame Generation (LSFG)**：改编自 [Eden LSFG 实现](https://git.eden-emu.dev/eden-emu/eden/src/branch/master/src/video_core/frame_gen)
- **WinNative** ([WinNative-Emu/WinNative](https://github.com/WinNative-Emu/WinNative))、**Bannerlator** ([The412Banner/Bannerlator](https://github.com/The412Banner/Bannerlator))、**DroidDeck** ([Droid-Deck/DroidDeck](https://github.com/Droid-Deck/DroidDeck))
- **文泉驿微米黑 (WenQuanYi Micro Hei)** — 开源中文字体（GPLv3 with font exception / Apache 2.0 双许可）
