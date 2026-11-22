# Winlator Prism 5.0 v1.0 (`5.0-prism-1.0`) 发布说明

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
