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

自 **v2.0** 起合并为单一完整版本发布，不再单独维护 Lite 分支。常用操作与排障开关前置在首屏，进阶参数收纳于可折叠的「进阶高级设置（专家区）」。版本更新记录见 [RELEASE_NOTES.md](RELEASE_NOTES.md)（[English](RELEASE_NOTES_EN.md)）。

---

## 界面与实机预览

![游戏库、187 款预设与详情页](docs/screenshots/01-library-presets.jpg)

![动作游戏双拇指渐隐键位实机](docs/screenshots/02-touch-gameplay.jpg)

![自适应侧边栏、原生中文输入法与性能报告](docs/screenshots/03-sidebar-ime-report.jpg)

---

## 主要功能

- **钛白 / 钛黑默认外观与多主题切换**：默认跟随系统深浅色在「钛白 / 钛黑」间切换，保留「象牙白 / 炭黑 / 纯黑 OLED / 深蓝 / 深红 / 深紫」等配色；无底栏顶部胶囊导航，完整支持中文与英文界面。
- **竖屏 / 横屏掌机游戏库与详情页**：竖屏提供封面主舞台、单手切换条、网格与列表视图；横屏提供宽屏舞台与蓝牙/USB 实体手柄导航（方向键选卡、`A` 启动、`X` 详情、`L1/R1` 切页）；优先拉取官方竖版封面与横版背景图，保留用户自定义封面并支持手动重新拉取官方封面，无封面的本地 `.exe` 自动生成标识封面；详情页以 Bento 数据卡片展示游玩时长、近期均帧、存储占用及快捷操作。
- **自适应悬浮游戏内侧边栏与实时性能曲线**：透明悬浮侧边栏在默认首栏（输入页）一打开即可看到 2×2 常用控制磁贴（WFG 补帧、直触屏、性能 HUD、虚拟键盘）与近 15 秒实时帧率曲线，切入图形/画面/性能等其余页签时自动收起为单行精简实时遥测条以释放操作空间；支持 `直触屏 / 触控板 / 相对鼠标` 即时切换、全局与局内同步的统一帧率限制、滑动视角灵敏度调节、超分与任务管理器。
- **性能报告与配置口令**：支持在游戏结束后查看与导出 Bento 性能报告（支持钛白 / 钛黑与传统配色、插帧与原生帧率曲线切换、保存相册与分享），并可通过 `PRISM1:...` 配置口令在设备间分享渲染与性能参数（不改动本地路径、存档与驱动）。
- **原生直触屏、极简双拇指触屏按键与中文输入**：直触屏支持单指点击/拖拽、双指轻点右键、双指滑动滚轮、可选长按右键及可折叠边缘浮丸（快进、右键、回看、ESC、键盘）；内置 7 套热门动作/射击旗舰专配键位（含《只狼》《九日》《艾尔登法环 / 魂系列》《空洞骑士 / 丝之歌》《黑神话：悟空》《鬼泣》《FPS / TPS 滑屏射击》）与 4 套通用极简方案（双摇杆射击专用双浮动摇杆，其余 3D/射击统一改用右半屏隐形滑屏视角），按键按使用频率分级大小（高频战斗键紧凑排布、低频辅助排置边缘并在战斗中自动渐隐），采用单字动作+原键位双行标注、触碰显现的隐形浮动摇杆、角落折叠抽屉及多比例屏幕/挖孔安全区自适应，并移除杂乱的旧版通用手柄方案（保留用户自改方案）；支持游戏内呼出 Android 系统输入法直接输入中文与日文。
- **开箱兼容与排障工具**：
  - 内置 187 款常见 PC 游戏预设与 10 套通用引擎/大类基线预设（覆盖 Unity、Godot Vulkan / OpenGL3、Unreal DX11、DX12、RPG Maker / NW.js、视觉小说、老 2D DirectDraw、OpenGL 与 32 位 DX8/DX9），支持在线同步刷新预设与硬件适配规则；未命中具体游戏名时自动按引擎与可执行文件特征推荐对应大类基线，并在首次导入时应用高确定性防黑屏起步参数（不覆盖手动配置）；打开预设列表时自动匹配项置顶展开并高亮边框，区分「实证精调 / 引擎基线」来源并附已知启动提示与单游戏专项修复；按手机 GPU/厂商（Adreno 6xx/7xx/8xx、三星 OneUI、Rutabaga 及高通闭源备选）、物理内存档位与大小核拓扑动态分配显存上限、核心调度和最优 ARM64EC GPLAsync DXVK / VKD3D 组合，支持一键下载缺失组件与无损还原预设前配置；
  - 内置开源 **WFG** 帧生成（免外部文件），同时保留合法自导 **LSFG**（`Lossless.dll`）导入、更新与移除入口；
  - 容器 Windows 运行库与音频修复中心新增 Wine Mono 11.3 与 .NET 10 LTS，支持常用 VC++、DirectX、音频/解码与 2D 兼容离线安装与逐项回滚，经典/远古兼容项默认折叠收纳，并精简桌面开始菜单；
  - 修复外置存储 Unity 及多文件游戏启动黑屏卡死问题；
  - 启动异常或黑屏时自动提供兼容恢复建议（切换转译器、图形翻译层、区域编码或软件视频解码）；
  - 自动识别游戏目录内常见汉化/Mod 代理 DLL，并提供非英文路径提醒。
- **Steam 集成、边缘屏适配与系统兼容**：内置 Steam 商店支持全局/单游戏语言覆盖、已拥有 DLC 选择安装、无网离线启动回退与云存档防覆盖本地快照；适配 1:1 / 4:3 / 3:2 / 16:10 / 21:9 及折叠屏等边缘形态与分辨率；内置国内 GitHub 镜像加速与自动回退；完整适配 Android 15–17（含 16KB 内存页与进程隔离），加固文件操作、容器配置与存档迁移备份。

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
- **关闭左上角绿色 `Draw calls` 图表**：该图表属于 DXVK 调试叠加层而非 Prism 性能 HUD，可在对应容器或游戏的「高级设置（专家区）」中关闭「DXVK 监控叠加层」，或移除环境变量中的 `DXVK_HUD` 及游戏目录 `dxvk.conf` 中的 `dxvk.hud` 项。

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
