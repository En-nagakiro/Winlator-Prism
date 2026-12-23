<p align="center">
  <img src="logo.png" width="108" alt="Winlator Prism" />
</p>

<h1 align="center">Winlator Prism · Caustic (6.0)</h1>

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

![自适应侧边栏、原生中文输入法与性能报告](docs/screenshots/03-sidebar-ime-report.jpg)

---

## 主要功能

- **Caustic 单轨原生架构与轻量运行底座**：显示后端统一收敛至原生 X++，移除旧 Java X11、OpenXR/PRoot/VirGL 等冗余模块；重构容器配置编解码、启动环境与子进程托管，退出时按逆序回收 Wine 进程树并在启动前清扫异常残留进程，提升多版本 Proton / FEXCore 切换与异常退出恢复稳定性；裁剪调试符号与低频模块，缩小安装包并加快首次初始化。
- **钛白 / 钛黑默认外观、多主题与 Caustic 动效**：默认跟随系统深浅色在「钛白 / 钛黑」间切换，保留「象牙白 / 炭黑 / 纯黑 OLED / 深蓝 / 深红 / 深紫」等配色；启用全新扁平双折面焦散图标（含 Android 自适应图标、Android 13+ 单色主题图标与通知角标）；主界面与二级页面自动请求设备原生高刷新率（90/120/144Hz，遵循系统「移除动画」），升级弹簧按压、胶囊切换、详情页层级转场、侧边栏与弹窗动效，并同步首次启动双折面汇聚初始化动画。
- **竖屏 / 横屏掌机游戏库、Epic Games（实验性）与详情页**：竖屏提供封面主舞台、单手切换条、网格与列表视图；横屏提供宽屏舞台与蓝牙/USB 实体手柄导航（方向键选卡、`A` 启动、`X` 详情、`L1/R1` 切页）；优先拉取官方竖版封面与横版背景图，保留用户自定义封面并支持手动重新拉取，无封面的本地 `.exe` 自动生成标识封面；详情页以 Bento 数据卡片展示游玩时长、近期均帧、存储占用及快捷操作。新增实验性 Epic Games 模块（设置「游戏库与商店」入口），支持浏览器授权码登录与加密令牌、已拥有游戏库、CDN 并发下载/暂停续传、SHA-1 校验修复、自动封面横幅并在选定容器/可执行文件后创建快捷方式启动，游戏平台筛选支持 Steam + Epic；当前仅面向单机/离线游戏，不包含购买领取、DLC 管理、云存档、成就、EOS 在线服务及 EAC/BattlEye/Denuvo 兼容承诺。
- **自适应悬浮侧边栏、主题 HUD 与性能报告**：透明悬浮侧边栏默认首栏提供 2×2 常用控制磁贴（WFG 补帧、直触屏、性能 HUD、虚拟键盘）与近 15 秒实时帧率曲线，切入其余页签时自动收起为单行实时遥测条；局内输入面板按按键方案、触控模式、外观、指针与视角、外接控制器、局内微调分组，支持实时调键位、直触屏/触控板/相对鼠标切换、统一帧率限制与任务管理；HUD 支持钛黑/钛白主题与烟熏玻璃视觉（细描边、顶部微高光、冷色指标点缀，异常值才切换警告色），原有透明度、缩放、指标开关与性能报告联动保留；游戏结束后可查看与导出 Bento 性能报告，并通过 `PRISM1:...` 配置口令在设备间分享渲染与性能参数（不改动本地路径、存档与驱动）。
- **原生直触屏、极简双拇指触屏按键、指针与外接手柄**：直触屏支持单指点击/拖拽、双指轻点右键、双指滑动滚轮、可选长按右键、右键切换模式及可折叠边缘浮丸（快进、右键、回看、ESC、键盘）；控制页将触屏辅助与鼠标设置拆分为「直触屏」「指针与鼠标」，集中管理指针灵敏度、捕获外接鼠标指针与已屏蔽手柄状态，并显示手柄状态自检结果；内置多套游戏专属键位与通用极简方案（双浮动摇杆、隐形滑屏视角、标准手柄键位等），采用单字动作+原键位双行标注、触碰显现的隐形浮动摇杆、角落折叠抽屉及多比例屏幕/挖孔安全区自适应；支持游戏内呼出 Android 系统输入法直接输入中文与日文。
- **开箱兼容、专家模式与排障工具**：
  - 内置 187 款常见 PC 游戏兼容模板与 10 套通用引擎/大类基线预设（覆盖 Unity、Godot Vulkan / OpenGL3、Unreal DX11、DX12、RPG Maker / NW.js、视觉小说、老 2D DirectDraw、OpenGL 与 32 位 DX8/DX9），支持带 schema 版本校验的在线同步与离线回退；预设只描述游戏匹配信息、负载档位、兼容层能力、修复参数、运行库与键位，具体驱动、DXVK/VKD3D 版本、分辨率、帧率、显存与核心调度统一交由设备策略决定；未命中具体游戏名时自动按引擎与可执行文件特征推荐对应大类基线，并在首次导入时应用高确定性防黑屏起步参数（不覆盖手动配置），支持一键下载缺失组件与无损还原预设前配置；
  - 启动前预分配手柄槽位并优先占用 P1，支持蓝牙热插拔防抖、DirectInput 与 winebus 兼容修正，新增手柄状态自检卡检测实体手柄、无障碍服务冲突与全局 XInput 禁用并支持一键恢复；
  - 设置页精简为「外观与启动 / 组件与存储 / 游戏库与商店 / 显示与性能 / 进阶与维护」等分组，高刷新率模式前置至独立分组，专家模式与日志合并为「专家模式与日志」；顶部硬件状态卡展示可读 SoC 名称（含骁龙 8 Gen 2 / 8 Elite Gen 6 / 8 Elite Extreme Gen 6、天玑 9500 / 9600M / 9600 Pro、Exynos 2600 与 Tensor G6 等）、驱动与「会话守护已启用 / 不可用」；容器列表「就绪」使用绿色空心环；专家模式默认关闭，集中管理底层图形、CPU 亲和性、BCn 模拟、Vulkan 扩展黑名单、调试日志与在线组件源；
  - 三段式使用指南（使用须知 / 常见排查 / 反馈诊断）与游戏详情页常驻「兼容急救」入口，基于 PE 导入表与引擎特征推荐修复方案并在修改前自动备份原配置；闪退恢复与诊断复制附最近一次异常退出指纹摘要；
  - 内置开源 **WFG** 帧生成（免外部文件），同时保留合法自导 **LSFG**（`Lossless.dll`）导入、更新与移除入口；
  - 容器 Windows 运行库与音频修复中心包含 Wine Mono 11.3、.NET 10 LTS、常用 VC++、DirectX、音频/解码与 2D 兼容离线安装及逐项回滚；启动时自动同步 CommonControls v6 与 Visual C++ 2005/2008 WinSxS 清单，并为 `.NET Core / .NET 5+` 游戏补齐 FEX 兼容参数；自动识别汉化/Mod 代理 DLL 并提供非英文路径提醒。
- **Steam 集成、边缘屏适配与系统兼容**：内置 Steam 商店支持全局/单游戏语言覆盖（跟随商店默认同步生效于 Steam 与 Goldberg 离线启动）、已拥有 DLC 选择安装、无网离线启动回退、云存档防覆盖本地快照与就地错误分类诊断；下载保留中国区 CDN 节点作为尾部兜底；局内打开侧边栏时自动释放外接鼠标指针捕获，关闭或恢复焦点后重新捕获；适配 1:1 / 4:3 / 3:2 / 10:9 / 16:10 / 20:9 / 21:9 及折叠屏等边缘形态与分辨率，并包含极端比例画中画保护；内置国内 GitHub 镜像加速与自动回退；完整适配 Android 15–17（含 16KB 内存页与进程隔离），加固文件操作、容器配置与存档迁移备份。

---

## 安装与使用

1. 从 [GitHub Releases](https://github.com/En-nagakiro/Winlator-Prism/releases) 或 [CNB 国内镜像（免登录直链）](https://cnb.cool/En-nagakiro/Winlator-Prism/-/releases) 下载 `Winlator_Prism_6.0.0_Caustic.apk` 并安装（包名 `com.winlator.prism`）。
2. 首次启动按引导完成 GPU 驱动自动探测、存储访问权限与前台保活/忽略电池优化授权，避免系统后台清理运行中的容器。
3. 在「游戏库」点击右上角 `+` 添加本地 `.exe`，或登录 Steam 安装游戏。本地游戏建议放在纯英文目录中，减少路径编码错误。
4. 遇到闪退、黑屏、无背景音乐或中文乱码时，可在游戏详情页使用「游戏预设」「运行库 / BGM」或局内侧边栏的「黑屏 / 兼容修复」。

---

## 已知限制与常见问题

- **GPU 驱动支持**：开源 Turnip 驱动主要面向高通骁龙 Adreno GPU（骁龙 8 至尊版支持 Turnip 27、高通 A8xx 驱动或系统驱动回退）；天玑 Mali / Immortalis、三星 Xclipse、麒麟以及暂未获得 Turnip 支持的新款芯片会自动回退至系统驱动，部分 3D 游戏的兼容性与帧率取决于设备厂商的系统驱动能力。
- **强加密与反作弊**：带有内核级反作弊或强 DRM / 光盘加密保护的游戏无法在 Wine 兼容层下正常运行。
- **为何不内置 `Lossless.dll`**：`Lossless.dll` 属于商业软件 *Lossless Scaling* 的受版权保护文件，不能随 GPL-3.0 开源项目分发。应用默认提供开源 WFG 补帧，已购买正版的用户可在设置中手动导入自己的 `Lossless.dll`。
- **卸载与存档备份**：容器内的 C 盘数据会随卸载应用一并清空，重要存档请先使用备份功能导出或存放在外部存储目录。
- **关闭左上角绿色 `Draw calls` 图表**：该图表属于 DXVK 调试叠加层而非 Prism 性能 HUD，可在对应容器或游戏的「高级设置」中关闭「DXVK 监控叠加层」，或移除环境变量中的 `DXVK_HUD` 及游戏目录 `dxvk.conf` 中的 `dxvk.hud` 项。
- **兼容补丁与组件更新**：预设只是启动参数模板，不承载全部兼容性。兼容修复分为 App 层逻辑（locale、启动环境与组件探测，基本不随 Proton/FEX 更新失效）、Wine 运行时 DLL 补丁（按字节特征/字符串锚定并在文件变化后重新匹配；Proton 更新若改变二进制特征需重新适配 `msacm32` / `quartz` / `winegstreamer` 补丁）和 FEX 定制构建（修复 x86 `DIV`/`IDIV` 除零 `#DE` 异常，当前基于官方 FEX-2612.1 generic ARMv8.0 构建；升级 FEX 需移植补丁重编，且旧 FEX profile 可能覆盖内置修复）。组件策略是自维护关键组件版本清单、哈希、镜像、最小 FEX/Wine 补丁与更新回归矩阵，其余组件固定可信上游版本并保留回滚，不进行全量 fork。提取 CNC-DDraw 时会预置 Prism 管理的 GDI 配置（`renderer=gdi`、`maxfps=60`、`vsync=false`）；`TVP(KIRIKIRI) 2 core` 视觉小说会自动启用 CNC-DDraw 并使用该配置，避免 Wine 下自动 Direct3D9/OpenGL 渲染黑屏；可用 `CNC_DDRAW_CONFIG_FILE` 覆盖默认配置。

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
仓库工作流 `.github/workflows/build.yml` 支持手动触发（`workflow_dispatch`）执行构建与签名打包。配置正式签名需要以下 Secrets：
- `PRISM_KEYSTORE_B64`：PKCS12 Keystore 的 Base64 编码
- `PRISM_STORE_PASSWORD`：Keystore 密码
- `PRISM_KEY_ALIAS`（可选，默认 `prism`）

---

## 上游致谢与开源许可

本项目保留上游提交历史并遵循 **[GNU General Public License v3.0](LICENSE)**；第三方许可与原版 Winlator 声明见 [THIRD_PARTY_NOTICES.txt](THIRD_PARTY_NOTICES.txt)。

特别致谢：
- **[StevenMXZ/Winlator-Ludashi (5.0)](https://github.com/StevenMXZ/Winlator-Ludashi)** — 直接上游项目（X++ 原生渲染后端、Proton 11 ARM64EC、Compose 界面框架、商店集成与 WFG/LSFG 帧生成支持）
- **[brunodev85/winlator](https://github.com/brunodev85/winlator)** — Winlator 原作者
- **[Pipetto-crypto/winlator](https://github.com/Pipetto-crypto/winlator)** — Winlator Bionic 原作者
- **[coffincolors/winlator](https://github.com/coffincolors/winlator)** — Winlator CMOD 维护者
- **Wine** ([winehq.org](https://www.winehq.org/))、**Box86 / Box64** ([ptitSeb](https://github.com/ptitSeb))、**FEX-Emu** ([FEX-Emu/FEX](https://github.com/FEX-Emu/FEX))、**PRoot** ([proot-me.github.io](https://proot-me.github.io))
- **Mesa (Turnip / Zink / VirGL)** ([mesa3d.org](https://www.mesa3d.org))、**DXVK** ([doitsujin/dxvk](https://github.com/doitsujin/dxvk))、**VKD3D** ([gitlab.winehq.org/wine/vkd3d](https://gitlab.winehq.org/wine/vkd3d))、**D8VK** ([AlpyneDreams/d8vk](https://github.com/AlpyneDreams/d8vk))、**CNC DDraw** ([FunkyFr3sh/cnc-ddraw](https://github.com/FunkyFr3sh/cnc-ddraw))
- **Frame Generation (LSFG)**：改编自 [Eden LSFG 实现](https://git.eden-emu.dev/eden-emu/eden/src/branch/master/src/video_core/frame_gen)
- **WinNative** ([WinNative-Emu/WinNative](https://github.com/WinNative-Emu/WinNative))、**Bannerlator** ([The412Banner/Bannerlator](https://github.com/The412Banner/Bannerlator))、**DroidDeck** ([Droid-Deck/DroidDeck](https://github.com/Droid-Deck/DroidDeck))
- **文泉驿微米黑 (WenQuanYi Micro Hei)** — 开源中文字体（GPLv3 with font exception / Apache 2.0 双许可）
