<p align="center">
  <img src="logo.png" width="108" alt="Winlator Prism" />
</p>

<h1 align="center">Winlator Prism · Caustic (6.0.2)</h1>

<p align="center">
  <b>简体中文</b> | <a href="README_EN.md">English</a>
</p>

<p align="center">
  独立模块化开源 Android Windows 兼容层（GPL-3.0）
</p>

---

## 简介

Winlator Prism 是面向 Android 设备的开源 Windows 游戏与程序运行环境，使用独立包名 `com.winlator.prism`，可与原版 Winlator、Winlator-Ludashi 或 Winlator CMOD 同机共存。

自 **v2.0** 起合并为单一完整版本发布，不再单独维护 Lite 分支。常用操作与排障开关前置在首屏，进阶参数收纳于可折叠的「进阶与维护」及各配置页的「高级设置」。版本更新记录见 [RELEASE_NOTES.md](RELEASE_NOTES.md)（[English](RELEASE_NOTES_EN.md)）。

---

## 界面与实机预览

![游戏库、187 款预设与详情页](docs/screenshots/01-library-presets.jpg)

![动作游戏双拇指渐隐键位实机](docs/screenshots/02-touch-gameplay.jpg)

![容器、设置、性能报告与关于](docs/screenshots/03-containers-settings-report.jpg)

---

## 主要功能

- **精简的原生运行底座**
  只保留原生 X++ 显示后端，移除了旧 Java X11、OpenXR、PRoot、VirGL 等历史模块。重做了容器配置、启动环境和子进程托管：退出时按逆序回收 Wine 进程树，启动前清理残留进程，切换多版本 Proton / FEXCore 或异常崩溃后更稳定，包体和首次初始化也轻了不少。

- **外观与流畅度**
  默认跟随系统深浅色切换深/浅主题（另保留多套配色）。主界面和二级页面会按设备能力请求 90/120/144Hz 高刷（尊重系统「移除动画」设置），配合自适应图标、单色主题图标和首次启动动画。

- **掌机游戏库与 Epic Games（实验性）**
  - 竖屏支持网格/列表切换，横屏支持宽屏浏览和手柄导航（方向键选卡、A 启动、X 详情、L1/R1 切页）。自动拉取封面与背景图，保留自定义封面，本地 `.exe` 会自动生成占位图。
  - 实验性接入 Epic Games：支持授权登录、已购库、CDN 断点续传、SHA-1 校验修复和创建快捷方式启动（游戏库支持按 Steam / Epic 筛选）。**目前仅面向单机/离线游戏**，不支持购买领取、DLC、云存档、成就、EOS 在线服务以及 EAC / BattlEye / Denuvo。

- **侧边栏、HUD 与性能报告**
  悬浮侧边栏首页放了常用开关（WFG 补帧、直触屏、性能 HUD、虚拟键盘）和近 15 秒帧率曲线，切到其他页签时自动收成单行遥测条。局内支持实时调键位、切换输入模式、锁帧和任务管理；HUD 可调透明度、缩放和指标。游戏结束后可查看/导出性能报告，也能用 `PRISM1:...` 口令跨设备分享渲染参数（不会覆盖本地路径、存档和驱动）。

- **触控、鼠标与手柄**
  - 原生直触屏：单指点击拖拽、双指轻点右键、双指滑动滚轮，可选长按右键和侧边快捷浮丸（快进、右键、回看、ESC、键盘）。
  - 内置多套通用和游戏专用触屏键位，支持浮动摇杆、隐形滑屏视角、异形屏安全区适配，以及呼出系统输入法直接打中/日文。
  - 启动前预分配手柄槽位并优先占用 P1，支持蓝牙热插拔防抖、DirectInput / winebus 兼容和外接鼠标指针捕获；控制页内置手柄自检（检查实体手柄、无障碍冲突和 XInput 状态），支持一键恢复。

- **预设、运行库与排障**
  - 内置 **187 款**游戏预设和 **10 套**引擎/大类基线（Unity、Godot、Unreal DX11、DX12、RPG Maker / NW.js、视觉小说、老 2D DirectDraw、OpenGL、32 位 DX8/DX9），支持在线同步与离线回退。预设只存兼容思路和参数，具体驱动、DXVK/VKD3D、分辨率和帧率仍由本机策略决定；未收录游戏会自动按引擎特征给起步配置，不覆盖手动修改，并支持一键补齐缺失组件与无损还原。
  - 运行库与修复中心支持 Wine Mono 11.3、.NET 10 LTS、常用 VC++、DirectX、音频解码和 2D 兼容包的离线安装与逐项回滚；启动时自动同步 CommonControls v6 / VC 2005/2008 的 WinSxS 清单，自动补齐 .NET 5+ 的 FEX 参数，并识别汉化/Mod 代理 DLL。
  - 保留「兼容急救」入口和三段式使用指南：按 PE 导入表与引擎特征推荐修复项，修改前自动备份；闪退弹窗和诊断复制会带上最近一次异常退出摘要。专家模式默认关闭，底层图形、CPU 亲和性、BCn 模拟、Vulkan 扩展黑名单和日志都收在里面。
  - 内置开源 WFG 帧生成，同时也保留合法自导 LSFG（`Lossless.dll`）的入口。

- **Steam、屏幕适配与系统兼容**
  - 内置 Steam 支持全局/单游戏语言（同步作用于 Steam 与 Goldberg 离线启动）、已购 DLC 按需安装、离线启动回退、云存档防覆盖快照及错误分类，下载保留中国区 CDN 兜底。
  - 适配 1:1 到 21:9、折叠屏等非常规比例（含画中画保护）；局内打开侧边栏自动释放鼠标捕获，关掉后恢复。
  - 内置国内 GitHub 镜像加速与自动回退；适配 **Android 15–17**（含 16KB 内存页与进程隔离）。

---

## 安装与使用

1. 从 [GitHub Releases](https://github.com/En-nagakiro/Winlator-Prism/releases) 或 [CNB 国内镜像（免登录直链）](https://cnb.cool/En-nagakiro/Winlator-Prism/-/releases) 下载 `Winlator_Prism_6.0.2_Caustic.apk` 并安装（包名 `com.winlator.prism`）。
2. 首次启动按引导完成 GPU 驱动自动探测、存储访问权限与前台保活/忽略电池优化授权，避免系统后台清理运行中的容器。
3. 在「游戏库」点击右上角 `+` 添加本地 `.exe`，或通过 Steam / Epic Games（实验性）安装游戏。本地游戏建议放在纯英文目录中，减少路径编码错误。
4. 遇到闪退、黑屏、无背景音乐或中文乱码时，可在游戏详情页使用「游戏预设」「运行库 / BGM」或局内侧边栏的「黑屏 / 兼容修复」。

---

## 已知限制与常见问题

- **GPU 驱动支持**：开源 Turnip 驱动主要面向高通骁龙 Adreno GPU（骁龙 8 至尊版支持 Turnip 27、高通 A8xx 驱动或系统驱动回退）；天玑 Mali / Immortalis、三星 Xclipse、麒麟以及暂未获得 Turnip 支持的新款芯片会自动回退至系统驱动，部分 3D 游戏的兼容性与帧率取决于设备厂商的系统驱动能力。
- **强加密与反作弊**：带有内核级反作弊或强 DRM / 光盘加密保护的游戏无法在 Wine 兼容层下正常运行。
- **为何不内置 `Lossless.dll`**：`Lossless.dll` 属于商业软件 *Lossless Scaling* 的受版权保护文件，不能随 GPL-3.0 开源项目分发。应用默认提供开源 WFG 补帧，已购买正版的用户可在设置中手动导入自己的 `Lossless.dll`。
- **卸载与存档备份**：容器内的 C 盘数据会随卸载应用一并清空，重要存档请先使用备份功能导出或存放在外部存储目录。
- **关闭左上角绿色 `Draw calls` 图表**：该图表属于 DXVK 调试叠加层而非 Prism 性能 HUD，可在对应容器或游戏的「高级设置」中关闭「DXVK 监控叠加层」，或移除环境变量中的 `DXVK_HUD` 及游戏目录 `dxvk.conf` 中的 `dxvk.hud` 项。
- **兼容补丁与组件更新**：预设只提供启动与修复参数，不承载全部兼容性。实际修复覆盖应用层探测、Wine 音频/播片运行时补丁与定制构建的 **FEXCore 2612.1**（修复部分加壳游戏的除零异常；旧 FEX profile 可能覆盖内置修复）。提取 CNC-DDraw 时默认预置 GDI 配置，`TVP(KIRIKIRI) 2 core` 视觉小说会自动启用以避免黑屏，如需自定义可通过 `CNC_DDRAW_CONFIG_FILE` 覆盖。

---

## 从源码构建

### 环境要求
- JDK 17 或 JDK 21
- Android SDK：`platforms;android-35`、`build-tools;35.0.0`、`cmake;3.22.1`、`ndk;29.0.14206865`
- `glslangValidator`（用于编译 Vulkan 着色器）
- Rust 工具链及 `aarch64-linux-android` target（用于编译原生 Steam 客户端库）

### 编译命令
```bash
git clone --recursive https://github.com/En-nagakiro/Winlator-Prism.git
cd Winlator-Prism

# 可选：配置正式版签名环境变量（未设置时自动回退为 debug 签名）
export PRISM_KEYSTORE_PATH="/path/to/winlator-prism-release.jks"
export PRISM_STORE_PASSWORD="<store-password>"
export PRISM_KEY_ALIAS="prism"

# 构建 Release APK（输出至 app/build/outputs/apk/release/app-release.apk）
./gradlew :app:assembleRelease
```

### GitHub Actions CI
- `.github/workflows/build.yml` 支持手动触发（`workflow_dispatch`）执行构建与签名打包（Secrets：`PRISM_KEYSTORE_B64`、`PRISM_STORE_PASSWORD`，可选 `PRISM_KEY_ALIAS`，默认 `prism`）。
- `.github/workflows/sync-release-from-cnb.yml` 支持手动触发，将 CNB Releases 的签名 APK 与 SHA-256 校验文件同步至 GitHub Releases。

---

## 上游致谢与开源许可

本项目保留上游提交历史并遵循 **[GNU General Public License v3.0](LICENSE)**；第三方许可与原版 Winlator 声明见 [THIRD_PARTY_NOTICES.txt](THIRD_PARTY_NOTICES.txt)。

特别致谢：
- **[StevenMXZ/Winlator-Ludashi (5.0)](https://github.com/StevenMXZ/Winlator-Ludashi)** — 直接上游项目（X++ 原生渲染后端、Proton 11 ARM64EC、Compose 界面框架、商店集成与 WFG/LSFG 帧生成支持）
- **[brunodev85/winlator](https://github.com/brunodev85/winlator)** — Winlator 原作者
- **[Pipetto-crypto/winlator](https://github.com/Pipetto-crypto/winlator)** — Winlator Bionic 原作者
- **[coffincolors/winlator](https://github.com/coffincolors/winlator)** — Winlator CMOD 维护者
- **Wine** ([winehq.org](https://www.winehq.org/))、**Box86 / Box64** ([ptitSeb](https://github.com/ptitSeb))、**FEX-Emu** ([FEX-Emu/FEX](https://github.com/FEX-Emu/FEX))（以及历史版本曾使用的 **PRoot**，[proot-me.github.io](https://proot-me.github.io)）
- **Mesa (Turnip / Zink / VirGL)** ([mesa3d.org](https://www.mesa3d.org))、**DXVK** ([doitsujin/dxvk](https://github.com/doitsujin/dxvk))、**VKD3D** ([gitlab.winehq.org/wine/vkd3d](https://gitlab.winehq.org/wine/vkd3d))、**D8VK** ([AlpyneDreams/d8vk](https://github.com/AlpyneDreams/d8vk))、**CNC DDraw** ([FunkyFr3sh/cnc-ddraw](https://github.com/FunkyFr3sh/cnc-ddraw))
- **Frame Generation (LSFG)**：改编自 [Eden LSFG 实现](https://git.eden-emu.dev/eden-emu/eden/src/branch/master/src/video_core/frame_gen)
- **WinNative** ([WinNative-Emu/WinNative](https://github.com/WinNative-Emu/WinNative))、**Bannerlator** ([The412Banner/Bannerlator](https://github.com/The412Banner/Bannerlator))、**DroidDeck** ([Droid-Deck/DroidDeck](https://github.com/Droid-Deck/DroidDeck))
- **文泉驿微米黑 (WenQuanYi Micro Hei)** — 开源中文字体（GPLv3 with font exception / Apache 2.0 双许可）
