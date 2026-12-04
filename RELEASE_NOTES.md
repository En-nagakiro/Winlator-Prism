# Winlator Prism 5.0 v2.0 (`5.0-prism-2.0`) 发布说明

> **构建基准**：基于上游 [StevenMXZ/Winlator-Ludashi](https://github.com/StevenMXZ/Winlator-Ludashi) `5.0` 分支（GPL-3.0 开源）。  
> **版本变更**：自 v2.0 起停止维护 Lite 精简版，统一发布单一完整版本；通过“外简内深”四层设置重构，在默认首屏提供低门槛直触体验的同时完整保留全部专家参数。  
> **统一安装包**：
> - `Winlator_Prism_5.0_v2.0.apk`（`com.winlator.prism` | `versionCode 69` | `5.0-prism-2.0` | `562,478,912` 字节）
> - SHA-256：`7f8e6a45e545f53aab08d8f9f43a767aee429f301066fc46aa0a1e6583100977`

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

### 6. 核心防踩坑修复、68 款游戏预设库、原生中文输入法与 Steam 离线回退（v2.0 P0+P1 增量加固）
- **核心默认项与引导修复 (`Container` / `ContainerEditorV2` / `ShortcutEditorV2` / `WinZSettingsLogic` / `Onboarding*`)**：
  - 修复新建容器时 32 位 WoW64 CPU 亲和默认全选（含 `CPU0`）导致部分 32 位老游戏/Galgame 秒退的问题，改为沿用 `getFallbackCPUListWoW64()` 跳过 `CPU0` 并附中文提示；
  - 修复 `cleanContainerEnvironment()` 与渲染模式切换静默清空 `TU_DEBUG` 标志位的问题（完整保留 `deck_emu`、`nolrz` 等用户令牌），并在单游戏主卡片新增一键 **「隐藏虚拟机/驱动特征」** 开关（同步读写 `TU_DEBUG=deck_emu` 与 `FEX_HIDEHYPERVISORBIT=1`）；
  - 新建容器默认启用 **60 FPS 帧率上限**，并在容器与单游戏首屏提供 `30 FPS | 60 FPS | 不限` 快捷按钮，避免 2D/Galgame 跑满高帧率发热耗电；
  - 首次引导界面新增 GPU 自动适配状态横幅，并在 Android 13+ 显式引导授予 `POST_NOTIFICATIONS` 与忽略电池优化权限（`NotificationService` 适配 API 34+ `FOREGROUND_SERVICE_TYPE_SPECIAL_USE` 与缺失权限告警日志）。
- **「一键抄作业」预设库与扩展兼容急救箱 (`PrismGamePresets` / `PrismPresetCatalogDialog` / `PrismCrashRecovery` / `ShortcutsFragment`)**：
  - 离线内置 **68 款** 热门游戏配置预设（独立/轻度 18、Galgame 18、复古策略 16、热门 3D/Steam 16），支持按 AppID / `.exe` / 中英文名与目录自动匹配、按设备芯片档位自动适配驱动与 DXVK、以及走镜像的远程目录静默刷新；入口位于游戏卡片菜单与配置口令对话框旁；
  - `PrismCrashRecovery` 新增 4 项一键重试策略：**`FEXCore ↔ Box64` 切换**（专治 32 位汉化补丁崩溃，自动将预设切至 `COMPATIBILITY`）、**Unity 一键修复**（去重追加 `-force-gfx-direct` + `WINEDEBUG=-all`）、**`DXVK 2.3.1` 经典回退**、**`X++ ↔ X11` 显示服务切换**，并增加基于日志与路径的浅显中文诊断横幅；
  - 启动前新增中文/非 ASCII 路径提醒对话框（支持单游戏忽略），并为高阶用户新增单游戏 `prismAllowGpuProxyDll=1` 选项以放行本地 `d3d9`/`ddraw` 汉化代理。
- **Android 15 TF 卡挂载、自动 `.nomedia`、完整容器迁移与防卡死镜像 (`FileUtils` / `StorageBackup` / `FileManagerController` / `GitHubMirrorManager`)**：
  - 重写 SAF 路径解析，优先通过 `StorageManager`/`StorageVolume` 解析外置 TF/SD 卡路径、校验所有文件访问权限并拦截不可读的 `/mnt/media_rw` 回退，消除选卡后路径静默清空的问题；盘符界面增加 `C:` 卸载清空与 `D:` 小文件性能提示；
  - 从本地导入或直启游戏时自动在游戏子目录生成 `.nomedia`（严格排除存储根目录、`Download`、`DCIM`、`Pictures` 等相册目录）；
  - `StorageBackup` 支持一并备份 `.container` 配置、轻量化 Wine 注册表、快捷方式、图标与封面，并在目标容器缺失时自动重建恢复（保留旧版备份校验兼容性）；
  - `GitHubMirrorManager` 扩充至 5 个国内镜像节点，新增 **15 秒 0 字节卡死看门狗**、HTML 拦截页嗅探与失败节点 5 分钟降权轮换。
- **原生中文输入法桥接、手柄与切屏黑屏修复 (`PrismImeBridgeView` / `ExternalController` / `FakeInputWriter` / `NativeX11View` / `ContainerSessionGate`)**：
  - 新增 `PrismImeBridgeView` 原生 Android IME 桥接，支持直接输入中文/日文字符（主线程剪贴板安全写入 + 自动恢复原剪贴板，未启用剪贴板同步时回退单字 Unicode KeySym）；
  - 修复双向 `[-1, 1]` 扳机开机误报半按与 L2/R2 互相抵消问题，完善 Switch Joy-Con / Xbox 手柄识别并排除带摇杆标记的物理键盘与小米虚拟设备；
  - 修复 `X++` 顶部刘海/状态栏遮挡导致指针无法触达 `y = 0` 标题栏的问题，加固切出应用再返回时的 Surface 重绑与延迟重绘；`ContainerSessionGate` 增加租约令牌与陈旧锁自动回收，并在 `onDestroy`/`finally` 兜底释放。
- **Steam 离线回退与云存档防覆盖快照 (`PrismSteamOffline` / `PrismSteamSaveSnapshot` / `SteamLaunch` / `SteamNativeCloud`)**：
  - 诊断并修复上游离线启动卡死（接入内置 `steam.exe` 离线环境变量、解除无网时单线程 CM 连接阻塞、支持已装游戏无网自动回退本地离线票据或临时 Goldberg 离线配置，不覆盖原 `RealSteam` 偏好；仅在首次需要联网激活/D 加密时给出中文提示）；
  - 在云存档拉取覆写与冲突选择覆盖本地前，自动保存最多 5 份滚动快照至 `prism_cloud_snapshots/<appId>/`，并在云存档面板提供一键恢复入口。

### 7. Round 1–3 增量加固：界面与交互细化、上游原生层同步与底层崩溃防护
- **UI、组件中心与操控面板细化（Round 1–2）**：
  - 精简容器/单游戏帧率控制与专家区注释，扩充运行库组件中心并重排虚拟控制面板；
  - 同步上游 Kotlin/Java 修复，改进设置目录秒开与 UFS 同级存储解析、蓝牙键盘按键路由及 360dp 窄屏中英文排版适配，保持 `values` 与 `values-zh-rCN` 共 2,091 条可翻译词条 100% 对齐。
- **Android 17 / ARM64 BTI `SIGILL` 修复与容器 `wrapper.tzst` 重编（P0-1）**：
  - 通过 `adrenotools-patched.cmake` 与 `adrenotools-container/CMakeLists.txt` 对 `linkernsbypass` 实施惰性初始化（移除 `INIT_ARRAY` 构造函数）、32 条指令扫描上限、修正 `mprotect` 页地址至 `loader_dlopen` 并增加 `HWCAP2_BTI` 落点检测，同时在 `hook_impl.cpp` 调用前校验 `linkernsbypass_load_status()`；
  - 使用 NDK `29.0.14206865` + `-Wl,--as-needed` 重编并重打包 `assets/graphics_driver/wrapper.tzst`（`usr/lib/libadrenotools.so` 与 `usr/lib/libhook_impl.so` 均不含 `libandroid.so` 依赖且无 `INIT_ARRAY`），并更新 `XServerDisplayActivity` 的 `graphicsRuntimeMarker` 以自动刷新旧容器。
- **Rust Steam 客户端与目录估算修复（P0-4 + P1-6）**：
  - 在 `depot_writer.rs` 中忽略外置 exFAT/vfat 卷 `chmod` 返回的 `EPERM`，并在写入常规文件前移除已有符号链接且在 Unix 下启用 `O_NOFOLLOW`；
  - 同步上游 `be68866`：导出 PICS 包 `depot_ids`、按已拥有许可过滤 Depot 体积估算，并在下载前由原生层回调 `onDepotsResolved` 修正进度与 ETA。
- **`X++` 逐帧开销精简、`libsubreaper.so` 加固、双后端 Unicode KeySym 与 `displayx.cpp` 防护（P1-1 / P1-2 / P1-4 / P1-8）**：
  - 同步上游 `75d748f` 精简 `ludashix11` 与 `VulkanRendererContext` 逐帧 CPU/渲染开销；
  - `subreaper.c` 在 `clone()` 前通过 `SYS_prlimit64` 将 `RLIMIT_NOFILE` 软限制提至硬限制（缓解 ESYNC `eventfd: Too many open files`），并在主进程退出后执行最长 3 秒有界回收以防孤儿守护进程无限阻塞容器关闭；`PrismCrashRecovery` 新增 `eventfd: Too many open files` 中文诊断提示；
  - 在传统 Java X11（`Keyboard` / `KeyboardRequests` / `XServer`）与默认 X++（`NativeX11View` / `ludashix11` `KeyState` + `DisplayRuntime::BroadcastMappingNotify`）双后端实现空闲键码动态重映射与 `MappingNotify` 广播，升级 `PrismImeBridgeView.dispatchUnicodeKeySymFallback()` 支持多字 CJK/西里尔/Emoji 注入；
  - 同步 Pipetto `423646c` 补全 `displayx.cpp` 窗口与光标控制空指针检查。

### 8. 验证范围与已知边界
- **已验证（自动化测试、APK 校验与真机实测）**：
  - **Rust 单元测试**：Windows 宿主 `cargo test --locked`（**269/269 通过**）与交叉编译 `aarch64-linux-android` 测试二进制在真机 `c2fb5b5a` 实跑（**272/272 通过，0 失败**，覆盖全部 3 项 `#[cfg(unix)]` `EPERM`/符号链接替换/`O_NOFOLLOW` 用例）；
  - **原生 C++ `ludashix11` 测试（真机 ARM64 实跑）**：交叉编译并在 `c2fb5b5a` 执行 `test_displayx_renderer`、`test_renderer`（4 组子测试）与自定义 X11 协议线缆测试（`MappingNotify` + `KeyPress/KeyRelease` + `GetKeyboardMapping` + 重复按键抑制），全部通过；
  - **Android 单元测试**：全量基线运行 92 个测试类，本次新增与修改套件（`UnicodeKeysymInjectionTest` 含死键/非 Latin-1 回归用例、`PrismInputImeFixesTest`、`SteamCatalogTest`、`SteamDownloadMeterTest`、`PrismCoreFixesTest`、`PrismV2CoreTests`、`PrismCompatPresetsTest`、`XInputWireTest`、`WindowManagerDestroyOrderTest`）全部通过；全量套件中 10 项失败均为 Windows NTFS 宿主既有差异（6 项 POSIX 符号链接/权限/硬链接用例、1 项 `GogTransfersTest`、3 项 Prism 刻意保留 `winebus:2`/`winehid:2` 的 `StartupSelectionTest`）；
  - **Release 构建与 ELF/ZIP 校验**：`:app:lintVitalRelease` 与 `:app:assembleRelease` 通过，APK（1,394 项，562,478,912 字节）包含 `libsubreaper.so`（静态 PIE、0 `PT_INTERP`、0 `NEEDED`、0 重定位、64KB 对齐）、`libludashisteam.so`、`wqy-microhei.ttc`；`libwinlator.so` 未链接 `libludashisteam.so`；`wrapper.tzst` 内 `libadrenotools.so` / `libhook_impl.so` 均无 `libandroid.so`、无 `INIT_ARRAY`，且与 `imagefs.tar.zst` 的 `libc++_shared.so` 零缺失符号；APK 不含任何密钥文件；`values` 与 `values-zh-rCN` 2,091 条词条完全对齐；
  - **真机实测（Xiaomi Pad 5 Pro / 骁龙 870 Adreno 650 / Android 14 / `c2fb5b5a`）**：
    - 容器内实跑原生 Vulkan 探针通过 `wrapper.tzst` 成功枚举 `Wrapper(Turnip Adreno (TM) 650)`（Vulkan `1.3.367`）且 `vkCreateDevice = VK_SUCCESS (0)`；
    - 覆盖安装后 APK 进程与容器内 Wine 进程均经 `hook_impl` 惰性初始化成功加载 `turnip27.0.0/vulkan.ad07xx.so`，`X++` 桌面与 `wfm.exe` 正常渲染（90.07% 非黑屏），Home 切出再返回保持 90.07% 非黑屏；
    - 在关闭「与 Wine 共享 Android 剪贴板」状态下于默认 X++ 内启动 Wine 记事本，通过 Gboard 中文拼音连续提交多字词组，记事本完整按序输出 `你好世界则是政工`（无漏字、无末字重复）；
    - 在 `libsubreaper.so` 下直启 `cmd.exe` 写入标记后自然退出，容器与 `wineserver`/`winedevice.exe` 于约 2 秒内回收完成，残留 Wine/Subreaper 进程为 0；全程 `logcat` 无 `FATAL EXCEPTION`、`SIGILL` 或 `SIGSEGV`。
- **未覆盖盲区**：
  - 尚无 Android 17 / One UI 9 BTI 硬件实机，BTI 保护路径仅通过 ELF `INIT_ARRAY` 消除、ARM64 指令审校与 Android 14 Turnip `vkCreateDevice` 回归验证，未在启用强制 BTI 的 Android 17 实机复现；
  - exFAT 外置 USB/SD 卡（`/mnt/media_rw`）Steam 实机下载与 `be68866` 在线 CDN 下载回调仅覆盖真机 ARM64 Rust 单元测试与 Robolectric 单元测试，未连接真实外置 exFAT 盘与线上 Steam CDN 实测；
  - `ludashix11` EGL 渲染器测试（`test_egl_renderer.cpp`）依赖 Linux Mesa 宿主头文件未在 Windows 宿主直接执行；
  - 本地发布包在未配置 `PRISM_KEYSTORE_PATH` 时回退使用 debug 证书签名，正式分发请通过 CI 或正式 Keystore 签名。
- **已知边界**：
  - 闭源 GPU 驱动限制（天玑 Mali / 麒麟 / 骁龙 8 至尊与 8s Gen 4 Turnip 进展）依赖上游驱动演进，Prism 仅提供安全默认回退与分芯片预设适配；
  - 强 DRM / 反作弊 / 光盘加密壳（Denuvo、内核反作弊、AlphaROM、SoftDenchi、SecuROM、在线激活保护）不在 Wine 通用兼容范围内；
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
