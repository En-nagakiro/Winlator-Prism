<p align="center">
  <img src="logo.png" width="108" alt="Winlator Prism" />
</p>

<h1 align="center">Winlator Prism 5.0 (v2.0)</h1>

<p align="center">
  基于 <a href="https://github.com/StevenMXZ/Winlator-Ludashi">Winlator-Ludashi 5.0</a> 深度打磨的独立开源中文社区发行版（GPL-3.0）<br />
  原生直触屏引擎 · 轻游/Galgame 自动兼容 · 一键运行库与 BGM 修复 · 免文件开箱插帧 · Android 15/16 防杀 · Full / Lite 并存
</p>

---

## 版本选择：Full 完整版 vs Lite 精简版

同一份源码通过 Gradle `productFlavors` 构建两个独立包名版本，**可互相并存**，也可与原版 Winlator / Winlator-Ludashi / CMOD 同机共存安装：

| 对比项 | **Winlator Prism（完整版）** | **Winlator Prism Lite（精简版）** |
| :--- | :--- | :--- |
| **APK 文件名** | `Winlator_Prism_5.0_v2.0.apk` | `Winlator_Prism_5.0_v2.0_Lite.apk` |
| **包名** | `com.winlator.prism` | `com.winlator.prism.lite` |
| **适用人群** | 进阶玩家、参数调优与评测分享 | 新手与轻度/Galgame 玩家，开箱直触即玩 |
| **原生直触屏 + 触屏浮丸 + 场景模板** | 完整支持 | 完整支持 |
| **中文运行库 / BGM 修复 + 闪退急救箱** | 完整支持 | 完整支持 |
| **游戏商店（Steam / GOG / itch.io）** | 完整保留 | 完整保留 |
| **国内 GitHub 镜像加速 & 全量中文** | 完整保留 | 完整保留 |
| **Subreaper 防杀 & 重制虚拟按键** | 完整保留 | 完整保留 |
| **内置免文件 WFG 补帧** | 默认启用 WFG，保留 LSFG 可选 | 单页一键开启 2x WFG 补帧 |
| **容器 / 单游戏配置项** | 完整 7 页容器参数 + 6 页单游戏参数 + 预设编辑器 + Labs | 精简为**单页直觉配置**（场景模板 + 性能档位 + 直触/区域/运行库） |
| **纯净性能报告 & Prism 配置口令** | 完整支持 | 刻意移除，保持轻量纯净 |

---

## 核心特性与改进

### 0. v2.0 重点新增：原生直触引擎、自动兼容层与中文运行库修复中心
- **Prism 原生直触引擎 (`TouchpadView` + `PrismTouchAssistPill`)**：游戏内侧边栏顶置 `直触屏 | 触控板 | 相对鼠标` 实时热切换；单指直点/拖拽零额外延迟、双指轻点右键、双指上下滑回看/滚轮、可选长按右键与触点波纹反馈；配套可折叠半透明「触屏辅助浮丸」（`快进 Ctrl 锁定 / 右键 / 回看 / ESC / 键盘`），适合裸手畅玩视觉小说（Galgame）、策略战棋与轻度 PC 游戏。
- **自动兼容层 (`PrismGameCompatEngine`)**：自动扫描游戏目录并注入常见汉化/Mod 代理 DLL（严格排除图形翻译层 DLL）；补齐简/繁/日三区字体映射与 `FontLink`；识别 Kirikiri、BGI、Siglus、Artemis、YU-RIS、QLIE、CatSystem2、RealLive、Ren'Py、RPG Maker 及经典策略特征并套用开箱场景模板；提供「简体中文 / 日区原版 / 繁体中文」快捷切换。
- **启动异常 / 黑屏兼容急救箱 (`PrismCrashRecovery`)**：早退、黑屏无画面或侧边栏手动触发后，返回主界面一键切换 `WineD3D + CNC-DDraw`、日区区域、FFmpeg 视频软解重试，或直达运行库修复中心。
- **中文运行库与游戏修复中心 (`WindowsComponents`)**：支持中文症状搜索（如 `WMP`、`BGM`、`三国志`、`VC++`），内置「老游戏无 BGM / OP 黑屏修复包」「常用运行库全家桶（ARM64EC 免安装直装版）」「经典 2D / 策略兼容套件」三套一键修复包。
- **MT 文件管理器 / SAF 存档替换修复 (`WinlatorFilesProvider`)**：修复 Android 10+ `"w"` 模式覆写存档不截断导致尾部残留损坏存档，以及非空目录删除失败与移动校验反转的问题。

### 1. 零底栏纯净画廊外壳 & 人文暖纸视觉体系
- **Scheme B 零底栏架构（`PrismAtelierShell`）**：彻底移除底部导航栏与原生 Android 顶栏，把全部纵向空间还给游戏海报与功能卡片；顶部融合深色烟晶棱镜微徽标、建筑极细线 `prism` 矢量字标与**轻盈微光胶囊**四页导航，竖屏 / 横屏 / 文件管理器体验高度统一，消除浅色横屏黑块与冷启动系统栏黑闪。
- **双色人文暖纸主题（Editorial Ivory & Charcoal）**：默认「跟随系统」日间暖象牙纸白 / 夜间徕卡炭墨黑，配拉丝香槟青铜点缀（`#8C6D46` / `#D4BA8B`）；游戏库、容器、虚拟控制与设置四大页面全面统一为 `0.5dp` 极细线分组合卡、香槟柔底微图标与自定义开关/滑轨。
- **独立共存签名**：独立包名、应用名、`FileProvider` / `DocumentsProvider` 权限与外置路径隔离，互不覆盖。

### 2. 默认内置开源 WFG 补帧（开箱即用，无需外部文件）
- Full 与 Lite 默认帧生成引擎统一切换为开源内置的 **WFG**，Vulkan 后端下打开开关即可直接体验 2x/3x/4x 帧生成，无需额外寻找或导入第三方文件；性能 HUD 动态显示当前引擎角标（`WFG` / `LSFG`）。
- Full 版继续完整保留 **LSFG** 选项，供已合法购买 Steam 版 *Lossless Scaling* 的玩家自行导入本地 `Lossless.dll`（本项目严格遵守 GPL-3.0 与版权合规边界，不内置任何商业 DLL 或提取着色器缓存）。

### 3. Android 15 / 16 原生 Subreaper 防孤儿进程查杀 (`libsubreaper.so`)
- 在 `app/src/main/cpp/subreaper/` 下以纯原生 ARM64 静态 PIE C 源码构建 `libsubreaper.so`（64KB 段对齐、零 `PT_INTERP` 与外部动态库依赖）。
- 容器启动时通过 `PR_SET_CHILD_SUBREAPER` 将 `wineserver`、`services.exe`、`winedevice.exe`、`plugplay.exe`、`explorer.exe` 等派生守护子进程统一收拢至受管进程树下，显著缓解 Flyme / 澎湃 OS / ColorOS 等 Android 15/16 系统后台孤儿进程查杀；同步修复精简启动模式下遗漏 `winebus:2`、`winehid:2` 导致实体手柄总线服务未拉起的问题。

### 4. 全量简体中文界面 & Wine CP936 中文运行环境
- 100% 补齐 5.0 全部 `values-zh-rCN` 词条，排查并本地化 Compose / Java 残留英文（包含游戏库筛选条、操作弹窗、屏幕方向菜单与侧边栏），支持应用内一键切换中文。
- 修复浅色主题下游戏商店（Steam / GOG / itch.io）背景锁死深色导致字迹不清的问题，以及上游文件管理器在 FUSE 返回重复路径时触发 Compose 重复键闪退的问题。
- 内置文泉驿微米黑（`wqy-microhei.ttc`）并自动配置字体替代；中文环境下自动启用 `LC_ALL=zh_CN.UTF-8`（CP936），修复开始菜单「控制面板 ▸」子菜单及 ANSI 中文软件显示 `？？？`；通过纯 Kotlin 运行时 PE 本地化器（`WinePeLocalizer.kt`）原地汉化 `explorer.exe`、`shell32.dll` 与 4 项 `.cpl` 控制面板组件（不改动上游 Proton 11 压缩包校验值）。

### 5. 国内 GitHub 镜像一键加速引擎 (`GitHubMirrorManager`)
- 统一接管应用内 GitHub 托管下载链路（组件目录、Proton/Wine、Box64/FEXCore/DXVK/VKD3D `.wcp`、Turnip/AdrenoTools 驱动与 Goldberg 组件），不干扰 Steam / GOG / itch.io 官方 CDN 及 `api.github.com`。
- 内置多条国内加速节点 + 自定义反代前缀 + 一键并发测速，支持 HTML 拦截页识别与坏节点自动回退至备用节点及 GitHub 直连，默认智能开启。

### 6. Prism 现代虚拟按键引擎
- 100% 向下兼容既有 `.icp` 配置与手柄映射，彻底重写上层矢量渲染与触控交互：
  - **三套视觉皮肤一键切换**：默认「棱镜玻璃」、可选「极简线框」与「原版经典」；
  - **现代手游级触控手感**：线性马达清脆微震（`EFFECT_TICK` / `EFFECT_CLICK`）、3 秒无操作平滑**静置自动柔暗**、ABXY 相邻键**拇指滑按滚键**、精准圆形/胶囊命中判定；
  - **游戏内所见即所得实时调键位**：侧边栏一键直接在游戏画面上拖拽定位（带中心磁吸线）、双指捏合缩放、切换皮肤与撤销保存；
  - **内置 4 套现代中文预设**（浮动左摇杆标准手柄 / 经典双摇杆 / FPS 键鼠触控 / 极简触屏辅助键），并修复上游 `PC Gamepad` 十字键右键错绑。

### 7. Prism 极客悬浮 HUD、性能报告与配置口令
- **极客悬浮 HUD（Full / Lite）**：实时展示 FPS、**1% Low**、60 帧帧时间波形图（16ms / 33ms 参考线）、功耗（支持双电芯 ×2 校正）、温度、动态 `WFG`/`LSFG` 与 `X++` 后端标签，单击一键切换「波形卡片 ↔ 单行极简条」。已固定左上角缩放锚点并加入全链路屏幕安全边距约束，修复缩放后由方形切条形时飞出屏幕外的问题。
- **纯净性能报告（Full 完整版专享）**：后台 1Hz 静默低开销记录整局帧率、功耗与温度（即使隐藏 HUD 同样可用）；在游戏侧边栏点击「生成性能报告」通过 `PixelCopy` 实时抓取干净画面，生成 **纯净画廊白 + 微蓝点缀** 竖版性能报告（点击卡片右上角 `WFG` 标签可实时切换「插帧输出帧率 ↔ 原生帧率」曲线与数据，一键保存至 `Pictures/WinlatorPrism` 或分享）；单局游玩满 2 分钟退出时静默缓存最近报告，可在容器页顶栏随时回看，零弹窗打扰。
- **Prism 配置口令 `PRISM1:...`（Full 完整版专享）**：支持在性能报告、容器菜单或单游戏菜单中一键复制紧凑配置口令；导入时自动识别剪贴板口令（支持从整段评论文字中自动提取），预览完整参数对照表后一键应用，严格保留本机原有游戏路径、存档与已装驱动版本。

### 8. 底层运行时稳定性加固
- **DNS 防崩与国内优化**：修复切网 / VPN / 无 DNS 时的空指针与越界闪退，优先提取 IPv4 DNS，中文环境兜底使用 `223.5.5.5`；跳过 `libfakeinput.so` 无变更重复拷贝并自动清理残留 `.X*-lock` 锁文件。
- **实体手柄热插拔无感接管 P1**：接入蓝牙 / USB 实体手柄时自动释放虚拟手柄占用的 Slot 0 并隐去虚拟按键，断开后自动恢复。
- **双向剪贴板防崩并默认打通中文粘贴**：修复子线程访问 `ClipboardManager` 崩溃、非文本 `NPE`、`Socket` FD 泄漏与端口复用问题，默认开启 Android ↔ Wine 剪贴板共享。
- **生命周期与进程防残留**：划掉多任务卡片自动回收 Wine 子进程、修复 `/proc` FD 泄漏、`wineserver` 有序冻结/唤醒、切后台停止 HUD 轮询、接通「后台暂停 Wine」设置并配限时防漏 `WakeLock`。

---

## 常见问题 (FAQ)

- **Q：完整版和精简版怎么选？可以同时装吗？**  
  A：两者包名独立，可同机共存。新手或只想开箱即玩推荐 **Lite 精简版**；需要折腾底层环境变量、导入/分享 `PRISM1:...` 配置口令、生成性能报告或导入自有 `Lossless.dll` 请选 **Full 完整版**。
- **Q：为什么不直接内置 `Lossless.dll`？**  
  A：`Lossless.dll` 属于商业软件 *Lossless Scaling* 的受版权保护二进制文件，随 GPL-3.0 开源项目打包分发构成侵权。Winlator Prism 默认采用开源内置的 **WFG** 引擎实现免文件开箱插帧，同时在 Full 版保留 LSFG 合法自导入口。
- **Q：游戏左上角出现绿色柱状图与 `Draw calls / Barriers` 怎么关？**  
  A：那是 DXVK 底层调试叠加层（`DXVK_HUD`），并非 Prism 性能 HUD。请编辑对应容器或游戏快捷方式，关闭「DXVK 监控叠加层」或在环境变量中删除 `DXVK_HUD`（若游戏目录自带 `dxvk.conf`，删除其中的 `dxvk.hud` 行即可）。

---

## 从源码构建

### 环境要求
- JDK 17（推荐 Eclipse Temurin 17）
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

# 同时编译完整版（Full）与精简版（Lite）
./gradlew :app:assembleFullRelease :app:assembleLiteRelease
```

### GitHub Actions CI 配置
仓库 `.github/workflows/build.yml` 默认通过 GitHub Actions 手动触发（`workflow_dispatch`）运行原生 C++ 测试与 Full + Lite 双版本打包，如需正式签名请先配置以下 Repository Secrets：
- `PRISM_KEYSTORE_B64`：PKCS12 Keystore 的 Base64 编码
- `PRISM_STORE_PASSWORD`：Keystore 密码
- `PRISM_KEY_ALIAS`（可选，默认 `prism`）

---

## 上游致谢与开源许可 (Credits & License)

本项目完整保留上游 Git 提交历史并严格遵循 **[GNU General Public License v3.0](LICENSE)**；第三方组件许可与原版 Winlator MIT 声明完整保留于 [THIRD_PARTY_NOTICES.txt](THIRD_PARTY_NOTICES.txt)。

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
