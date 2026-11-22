# Winlator Prism 5.0

基于 [StevenMXZ/Winlator-Ludashi (5.0)](https://github.com/StevenMXZ/Winlator-Ludashi) 开源代码构建的独立中文社区发行版，遵循 **GNU General Public License v3.0 (GPL-3.0)** 开源协议。

同一份源码通过 Gradle `productFlavors` 同时提供 **完整版（Full）** 与 **精简版（Lite）** 两个独立包名版本，可彼此共存，也可与原版 Winlator / Winlator Ludashi / CMOD 并存安装：

| 版本 | 包名 | 定位与差异 |
| :--- | :--- | :--- |
| **Winlator Prism（完整版）** | `com.winlator.prism` | 完整保留 5.0 全部专业调参项（7 页容器参数、6 页单游戏参数、Box64/FEX 预设编辑器、日志调试、Labs 与实验性选项），适合重度折腾与进阶玩家 |
| **Winlator Prism Lite（精简版）** | `com.winlator.prism.lite` | **做减法、降心智负担**：完整保留 **Steam / GOG / itch.io 游戏商店**、**国内 GitHub 镜像加速**、**Prism 极客悬浮 HUD**、**Subreaper 底座**与全量中文；将容器与单游戏设置精简为**单页直觉配置**（内置「均衡推荐 / 高帧性能 / 高兼容兜底」一键运行模式 + 分辨率/驱动/一键 2x 帧生成），隐藏 30+ 晦涩底层参数与调试菜单 |

## 核心改动与特性

1. **独立共存架构、零底栏纯净画廊外壳与人文暖纸视觉体系**
   - 包名 `com.winlator.prism`，桌面名称 `Winlator Prism`，应用内 `FileProvider`、`DocumentsProvider`、快捷方式广播与外置数据路径均已隔离。
   - **方案 B · 零底栏纯净画廊外壳 (`PrismAtelierShell`)**：彻底移除底部导航栏，把全部纵向视野归还给游戏海报与功能卡片；顶部融合真实烟晶棱镜微徽标、建筑极细线 `prism` 矢量字标（香槟菱形圆点）与**轻盈微光胶囊**四页导航，竖屏/横屏/文件管理无缝统一；游戏库、容器、控制与设置四大页面全面统一为 `0.5dp` 极细线分组合卡、香槟柔底圆角微图标、微光胶囊皮肤切换与自定义香槟金开关/滑轨，同时补齐游戏库筛选条与菜单全量中文。
   - **人文暖纸风（Editorial Ivory & Charcoal）全栈主题**：默认「跟随系统」日间暖象牙纸白 / 夜间徕卡炭墨黑，配克制拉丝香槟青铜点缀（`#8C6D46` / `#D4BA8B`），贯穿主界面、商店、游戏内侧边栏、虚拟按键与性能 HUD，以及全新哑光炭墨香槟金棱镜图标，支持与 `com.ludashi.benchmark` / `com.winlator.cmod` 同机并存。
   - **默认免文件 WFG 帧生成引擎**：Full 与 Lite 默认帧生成引擎切为内置开源 **WFG**（开箱即用、无需导入任何第三方商业文件，Lite 版一键 2x 帧生成即开即生效，HUD 同步动态显示 `WFG` / `LSFG` 引擎角标）；Full 版仍完整保留 `LSFG` 选项，供已购 Steam Lossless Scaling 的玩家自行导入 `Lossless.dll`。

2. **ARM64 原生 Subreaper 进程回收防孤儿 (`libsubreaper.so`)**
   - 在 `app/src/main/cpp/subreaper/` 下以纯原生 ARM64 静态 PIE C 源码构建 `libsubreaper.so`（64KB 段对齐、零 `PT_INTERP` 与外部动态库依赖）。
   - 启动容器时通过 `PR_SET_CHILD_SUBREAPER` 将 `wineserver`、`services.exe`、`winedevice.exe`、`plugplay.exe`、`explorer.exe` 等派生守护子进程统一挂载在同一父进程树下，避免被系统回收或逃逸为 PID 1 孤儿进程，同时对进程列表做了适配防止误判。

3. **5.0 全量简体中文界面、纯白主题商店修复与 Wine 中文运行环境**
   - 完整补齐 5.0 全部中文字符串资源（涵盖 X++ 原生显示后端、LSFG/WFG 帧生成、Steam/GOG/itch.io 商店、存储管理、游戏内侧边栏与性能 HUD），排查并本地化 Compose / Java 硬编码英文界面，支持应用内一键切换语言。
   - 修复上游「纯白」浅色主题下游戏平台（Steam / GOG / itch.io）背景强行锁死深色导致黑字看不清的问题，让商店页面与图标在浅色与深色主题下均具备高对比度可读性。
   - 严格保持 Wine 注册表键名、驱动标识符与底层配置键值不被误翻。
   - 内置文泉驿微米黑（`wqy-microhei.ttc`）并自动写入容器字体替代项；中文环境下自动设置默认 `LC_ALL=zh_CN.UTF-8`（CP936），修复开始菜单「控制面板 ▸」子菜单及 ANSI 中文软件显示 `？？？` 问题；通过纯 Kotlin 运行时 PE 本地化器（`WinePeLocalizer.kt`）原地汉化 `explorer.exe`、`shell32.dll` 与 4 项 `.cpl` 控制面板组件（保持上游 Proton 11 压缩包校验值不变）。

4. **国内 GitHub 镜像一键加速引擎 (`GitHubMirrorManager`)**
   - 统一接管应用内 GitHub 托管下载链路（组件清单、Proton/Wine、Box64/WOWBox64/FEXCore/DXVK/VKD3D `.wcp`、Turnip/AdrenoTools 驱动及 Goldberg 组件），不干扰 Steam / GOG / itch.io 自身 CDN 及 `api.github.com`。
   - 内置多条国内加速节点 + 自定义反代前缀 + 一键并发测速；支持 HTML 错误页识别与坏节点自动回退至备用镜像及 GitHub 直连，默认智能开启。

5. **Prism 极客中文悬浮 HUD (`WinlatorHUD`) 与性能报告 / 配置口令（Full 完整版专享）**
   - 基于原生 `WinlatorHUD` 升级，保留原有拖动与底层 FPS / 功耗 / 温度 / GPU / CPU / WFG·LSFG 数据源。
   - 新增实时 **1% Low 帧率**、**60 帧实时帧时间波形折线图**（带 16ms / 33ms 参考线）、FPS / 温度 / 功耗动态分级配色、`X++` / `X11` 与动态 `WFG`/`LSFG` 状态标签，以及可开关的「PRISM」角标。
   - 默认以「极客波形卡片」形态展示，**单击悬浮窗即可一键切换「极客波形卡片 ↔ 单行极简条」**。
   - **极简纯净「性能报告」生成（Full 完整版）**：后台静默 1Hz 极低开销采集整局数据（隐藏 HUD 时同样可用）；游戏内侧边栏一键 `PixelCopy` 抓拍实机画面，生成**纯净白 + 微蓝点缀**竖版画册性能报告（支持点击右上角 `WFG` 标签实时切换「插帧输出帧率 ↔ 原生帧率」曲线与数据，一键保存相册或分享；单局满 2 分钟退出后自动缓存最近一份报告供首页随时回看，零弹窗打扰）。
   - **Prism 配置口令 (`PRISM1:...`)（Full 完整版）**：支持在性能报告、容器菜单或单游戏菜单中一键复制压缩文本配置口令，或粘贴评论区口令一键安全导入渲染/补帧/性能参数（自动保留本机游戏路径、存档与驱动版本）。

6. **Prism 现代虚拟按键引擎 (`PrismControlsRenderer` + `PrismLiveEditToolbar`)**
   - 100% 向下兼容全部既有 `.icp` 按键配置与物理手柄映射，彻底重写上层视觉绘制、触控手感与实时编辑体验。
   - **三套视觉皮肤一键切换**：默认「**棱镜玻璃**」（半透磨砂深色玻璃 + 1px 冰锐高光边 + ABXY 语义微光 + 一体雕刻十字键 + 摇杆方向光弧与阻尼回弹 + 矢量 Start/Select 图标）、可选「**极简线框**」（超低遮挡主机串流风）与「**原版经典**」。
   - **现代手游级触控手感**：升级线性马达清脆微震（`EFFECT_TICK`/`EFFECT_CLICK` 替代原版 50ms 粗震）、3 秒无操作平滑**静置自动柔暗**（触碰瞬间唤醒）、支持 ABXY 等相邻按键间**拇指滑按滚键**，以及圆形/胶囊精确命中防误触。
   - **游戏内所见即所得实时调键位**：侧边栏一键进入实时编辑模式，直接在当前运行的游戏画面上拖拽位置、双指捏合缩放、实时切换皮肤、撤销与一键保存，无需退回黑屏编辑器。
   - **内置 4 套适配全面屏/平板的现代中文预设**：「棱镜 · 标准手柄 (浮动左摇杆)」、「棱镜 · 经典双摇杆手柄」、「棱镜 · FPS 键鼠触控」、「棱镜 · 极简触屏辅助键」，并修复上游 `PC Gamepad` 十字键右键错绑问题。

7. **底层运行时稳定性与可靠性加固（零 UI 负担）**
   - **DNS 防崩与国内优化**：修复切网/VPN/无 DNS 时 `getLinkProperties()` 未判空与空列表越界导致的容器启动崩溃；优先选用 IPv4 DNS 避免 5G/路由器 IPv6 DNS 阻塞 Wine 解析，中文环境兜底改用国内阿里 DNS (`223.5.5.5`)。
   - **物理手柄热插拔无感接管 P1**：接入蓝牙/USB 实体手柄时自动释放虚拟手柄占用的 Slot 0（Player 1），并自动隐去虚拟按键；所有实体手柄断开后自动恢复虚拟按键（当次手动重新开启则尊重用户选择）。
   - **双向剪贴板防崩并默认打通中文粘贴**：修复 `WineRequestHandler` 子线程访问 `ClipboardManager` 崩溃、非文本剪贴板 `NPE`、每次请求后 `Socket` FD 泄漏与端口复用冲突，默认开启 Android ↔ Wine 原生 UTF-16LE 剪贴板共享。
   - **生命周期与进程防残留**：修复划掉多任务卡片漏杀残留 Wine 子进程、`ProcessHelper` `/proc` FD 泄漏、`wineserver` 冻结/恢复顺序（客户端先停、`wineserver` 先醒）、切屏保留手动暂停状态、切后台停止 HUD 轮询，并接通上游设置中已存在但未生效的「后台暂停 Wine」开关与限时防漏 `WakeLock`。

## 从源码构建

### 本地编译环境要求
- JDK 17（如 Eclipse Temurin 17）
- Android SDK `platforms;android-35`、`build-tools;35.0.0`、`cmake;3.22.1`、`ndk;29.0.14206865`
- `glslangValidator`（用于 Vulkan 着色器编译）
- Rust 工具链及 `aarch64-linux-android` target（用于内置 `libludashisteam.so`）

### 编译命令
```bash
git clone --recursive <repository-url>
cd winlator-prism
# 可选：配置正式版签名环境变量（未设置时 release 将回退为 debug 签名）
export PRISM_KEYSTORE_PATH="/path/to/winlator-prism-release.jks"
export PRISM_STORE_PASSWORD="<store-password>"
export PRISM_KEY_ALIAS="prism"

# 同时编译完整版（Full）与精简版（Lite）
./gradlew :app:assembleFullRelease :app:assembleLiteRelease
```

### GitHub Actions 自动构建
仓库 `.github/workflows/build.yml` 已适配独立签名 Secrets：
- `PRISM_KEYSTORE_B64`：正式版 PKCS12 Keystore 的 Base64 编码内容
- `PRISM_STORE_PASSWORD`：Keystore 密码
- `PRISM_KEY_ALIAS`（可选，默认 `prism`）

## 上游致谢与开源许可 (Credits & License)

本项目保留上游 Git 提交历史并严格遵循 **[GNU General Public License v3.0](LICENSE)**；第三方许可与原版 Winlator MIT 声明完整保留在 [THIRD_PARTY_NOTICES.txt](THIRD_PARTY_NOTICES.txt) 中。

特别致谢以下上游项目与开发者：
- **[StevenMXZ/Winlator-Ludashi (5.0)](https://github.com/StevenMXZ/Winlator-Ludashi)** — 本发行版直接上游底座（X++ 原生渲染后端、Proton 11 ARM64EC、Compose 新 UI、游戏商店与帧生成框架）
- **[brunodev85/winlator](https://github.com/brunodev85/winlator)** — Winlator 原版作者
- **[Pipetto-crypto/winlator](https://github.com/Pipetto-crypto/winlator)** — Winlator Bionic 原作者
- **[coffincolors/winlator](https://github.com/coffincolors/winlator)** — Winlator CMOD 维护者
- **Wine** ([winehq.org](https://www.winehq.org/))、**Box86/Box64** ([ptitSeb](https://github.com/ptitSeb))、**FEX-Emu** ([FEX-Emu/FEX](https://github.com/FEX-Emu/FEX))、**PRoot** ([proot-me.github.io](https://proot-me.github.io))
- **Mesa (Turnip/Zink/VirGL)** ([mesa3d.org](https://www.mesa3d.org))、**DXVK** ([doitsujin/dxvk](https://github.com/doitsujin/dxvk))、**VKD3D** ([gitlab.winehq.org/wine/vkd3d](https://gitlab.winehq.org/wine/vkd3d))、**D8VK** ([AlpyneDreams/d8vk](https://github.com/AlpyneDreams/d8vk))、**CNC DDraw** ([FunkyFr3sh/cnc-ddraw](https://github.com/FunkyFr3sh/cnc-ddraw))
- **Frame Generation (LSFG)**：改编自 [Eden LSFG 实现](https://git.eden-emu.dev/eden-emu/eden/src/branch/master/src/video_core/frame_gen)
- **WinNative** ([WinNative-Emu/WinNative](https://github.com/WinNative-Emu/WinNative))、**Bannerlator** ([The412Banner/Bannerlator](https://github.com/The412Banner/Bannerlator))、**DroidDeck** ([Droid-Deck/DroidDeck](https://github.com/Droid-Deck/DroidDeck))
- **文泉驿微米黑 (WenQuanYi Micro Hei)** — 开源中文字体（GPLv3 with font exception / Apache 2.0 双许可）
