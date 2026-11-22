# Winlator Prism 5.0 v1.0 (`5.0-prism-1.0`) 发布说明

> **构建基准**：基于上游 [StevenMXZ/Winlator-Ludashi](https://github.com/StevenMXZ/Winlator-Ludashi) `5.0` 分支（GPL-3.0 开源）。  
> **双版本发布**（同源双构建，可互不冲突并存安装）：
> - **完整版**：`Winlator_Prism_5.0_v1.0.apk`（`com.winlator.prism` | `5.0-prism-1.0`）— 全量保留 5.0 专业参数与工具
> - **精简版**：`Winlator_Prism_5.0_v1.0_Lite.apk`（`com.winlator.prism.lite` | `5.0-prism-1.0-lite`）— 保留 Steam/GOG/itch.io 商店、镜像加速与 Prism HUD，砍掉 30+ 晦涩底层参数，改为单页一键「均衡推荐 / 高帧性能 / 高兼容兜底」运行模式

## 版本变更清单

### 1. 零底栏纯净画廊外壳、人文暖纸视觉体系与默认免文件 WFG 帧生成
- 切换为独立共存包名 `com.winlator.prism` 与桌面名 `Winlator Prism`，配套全新 **哑光炭墨 × 拉丝香槟金棱镜** 自适应图标与独立 4096-bit 正式签名，可与 `com.ludashi.benchmark`、`com.winlator.cmod` 同机并存。
- **方案 B · 零底栏纯净画廊外壳 (`PrismAtelierShell`)**：彻底移除底部导航栏与原生 Android 顶栏，改为自研 Compose 建筑感顶栏（真实烟晶棱镜微徽标 + 建筑极细线 `prism` 矢量字标 + 轻盈微光胶囊四页导航，竖屏/横屏/文件管理完全一致，根治浅色横屏黑块）；全站游戏库、容器、控制与设置四页视觉语言 100% 统一（香槟柔底微图标、`0.5dp` 极细线分组合卡、同源微光胶囊皮肤切换、自定义香槟金开关/滑轨，并补全游戏库内联搜索、筛选胶囊、添加游戏、游戏菜单及屏幕方向菜单全量中文）。
- **全栈人文暖纸风（Editorial Ivory & Charcoal）**：默认「跟随系统（暖纸 / 炭墨）」双色自适应主题，以温润象牙纸白 / 徕卡炭墨黑配克制香槟青铜点缀（`#8C6D46` / `#D4BA8B`）贯穿主壳、商店、游戏内侧边栏、虚拟按键与 HUD；同时修复启动首帧系统栏黑闪。
- **默认切换内置开源 WFG 补帧引擎**：Full 与 Lite 默认帧生成引擎从 `LSFG` 切换为内置开源 **WFG**（免导入外部文件、开箱即用，修复 Lite 一键 2x 补帧并同步更新 HUD 动态显示 `WFG` / `LSFG` 角标）；Full 版保留 `LSFG` 可选，附清晰合法导入提示（严守 GPL-3.0 与版权边界，绝不内置商业 `Lossless.dll`）。
- 以原生 CMake C 源码在 `app/src/main/cpp/subreaper/` 集成 64KB 对齐静态 PIE `libsubreaper.so`（无 `PT_INTERP` 与外部共享库依赖），通过 `PR_SET_CHILD_SUBREAPER` 统一托管容器内 `wineserver`、`services.exe`、`winedevice.exe`、`plugplay.exe`、`explorer.exe` 等派生子进程，防止孤儿进程逃逸；同时在 `ProcessHelper` 中过滤包装器进程避免误判。
- 修复 `aggressiveServices` 列表遗漏 `winebus:2`、`winehid:2` 导致精简启动模式下实体手柄总线服务未拉起的问题。

### 2. 全量简体中文、纯白主题修复与上游闪退修复
- 补齐全部 5.0 `values-zh-rCN` 资源（1,614 项可翻译词条 100% 覆盖、零占位符错误），并在应用内语言选择器中新增「简体中文」选项，同时统一设置页「应用语言」「游戏平台」「国内 GitHub 镜像加速」的圆角图标卡片风格。
- **修复纯白主题下游戏平台看不清**：改造 `StoreStyle.kt` 适配纯白浅色渐变与高对比 `LocalContentColor`，并将 Steam 图标改为随主题自适应配色。
- **修复文件管理器闪退（上游 Compose `LazyColumn` 重复键缺陷）**：当 Android FUSE / MediaProvider 在 `Download` 等目录返回重复路径条目（如隐藏文件）时，原版 `FileManagerComposeHost` 会抛出 `IllegalArgumentException: Key "..." was already used` 导致点击文件管理器即闪退；现已在 `FileManagerController`、`FileManagerComposeHost`、`StorageActivity` 与 `StoreExecutablePicker` 中做路径去重防护。
- **完善 Wine 中文环境**：内置 `wqy-microhei.ttc`（文泉驿微米黑）并自动配置字体替代；中文环境下自动写入默认 `LC_ALL=zh_CN.UTF-8` / `LANG=zh_CN.UTF-8`（启用内置 `c_936.nls` / CP936），修复开始菜单「控制面板 ▸」子菜单显示 `？？？` 及 ANSI 中文程序乱码；通过 `WinePeLocalizer.kt` 运行时原地本地化 `explorer.exe`、`shell32.dll` 及 4 项 `.cpl` 控制面板组件（保持上游 Proton 11 归档 SHA-256 完整不变）。

### 3. 国内 GitHub 镜像一键加速引擎 (`GitHubMirrorManager`)
- 统一接入组件目录、`.wcp` 包（Box64 / WOWBox64 / FEXCore / DXVK / VKD3D）、Proton 包、Turnip/AdrenoTools 驱动与 Goldberg 组件的 GitHub 下载链路；不干扰 Steam / GOG / itch.io 官方 CDN 与 `api.github.com`。
- 内置 `gh-proxy.org`、`ghfast.top`、`gh-proxy.com` 三条节点 + 自定义反代前缀 + 设置页一键测速，默认智能开启，支持坏节点 / DNS 异常 / HTML 拦截页自动回退至备用节点及 GitHub 直连。

### 4. Prism 极客中文悬浮 HUD (`WinlatorHUD`)、性能报告与 Prism 配置口令（Full 专享）
- 升级原生 `WinlatorHUD.java`，实时采集 X++（`onNativeFrames`）与 X11（`onFrame`）帧率，计算实时 **1% Low** 与平均帧时间（`ms`），绘制 60 点帧时间波形折线图（带 16ms / 33ms 参考线）。
- 保留原版拖拽定位、缩放、透明度及双电芯功耗校正（×2），新增动态 FPS / 功耗 / 温度分级配色、`X++` / `WFG` / `LSFG` 后端标签及可开关「PRISM」角标。
- 默认展开「极客波形卡片」，单击悬浮窗即可一键切换「极客波形卡片 ↔ 单行极简条」。
- **性能报告（Full 完整版专享，Lite 保持纯净）**：后台静默 1Hz 采集整局原生/插帧帧率、功耗与温度；在游戏侧边栏点击「生成性能报告」即可通过 `PixelCopy` 实时抓拍画面并渲染 **纯净白 + 微蓝点缀** 竖版性能报告（点击卡片右上角 `WFG` 标签可实时切换查看插帧帧率与原生帧率曲线，一键保存至 `Pictures/WinlatorPrism` 或分享）；游玩满 2 分钟退出后静默缓存最近报告，可在容器页顶栏随时回看。
- **Prism 配置口令 (`PRISM1:...`，Full 完整版专享)**：支持容器/单游戏/报告页一键复制紧凑文本配置口令；导入时自动识别剪贴板口令（支持整段评论自动提取），先预览参数表再一键应用，严格保留本机游戏路径与存档。

### 5. Prism 现代虚拟按键引擎（Full / Lite 双版共享）
- 保持 `.icp` 配置格式与物理手柄映射 100% 向下兼容，重写矢量渲染与触控交互层（零静止重绘开销）。
- **三套皮肤一键切换**：默认「棱镜玻璃」（磨砂玻璃底面 + 1px 冰锐高光边 + ABXY 语义配色 + 一体雕刻十字键 + 摇杆方向光弧 + 按压缩放与松手阻尼回弹 + 矢量 Start/Select 图标）、可选「极简线框」与「原版经典」。
- **全面重构触控手感**：用线性马达清脆短震（`EFFECT_TICK`/`EFFECT_CLICK`）替换原版 50ms 粗震；新增 3 秒无操作平滑「静置自动柔暗」与「拇指滑按滚键」（支持在 ABXY 间无缝滑指触发），并优化圆形按键中心就近命中。
- **游戏内实时调键位**：在游戏侧边栏点击「游戏内实时调键位」，可直接在实时游戏画面上拖拽定位（带中心磁吸辅助线）、双指捏合缩放、随时切换皮肤并一键撤销/完成保存。
- **4 套开箱即用的现代中文预设**：新增「棱镜 · 标准手柄 (浮动左摇杆)」、「棱镜 · 经典双摇杆手柄」、「棱镜 · FPS 键鼠触控」、「棱镜 · 极简触屏辅助键」，并修复原版 `PC Gamepad` 十字键右键误绑 `KEY_3` 的缺陷。

### 6. 底层运行时稳定性加固（非 GUI）
- **修复容器启动 DNS 崩溃与国内解析**：`GuestProgramLauncherComponent` 增加 `LinkProperties` / `dnsServers` 判空保护，优先提取 IPv4 DNS，中文环境无网兜底改用 `223.5.5.5`，并跳过 `libfakeinput.so` 无变化时的重复拷贝与自动清理上次崩溃残留的 `.X*-lock` 锁文件。
- **物理手柄热插拔自动接管 P1 (Slot 0) 与隐显虚拟按键**：补全 `WinHandler.onInputDeviceAdded()`，连上蓝牙/USB 实体手柄时自动释放虚拟手柄的 Player 1 槽位并无感隐藏虚拟按键，断开后自动恢复。
- **修复 Android ↔ Wine 剪贴板崩溃与 FD 泄漏并默认开启**：`WineRequestHandler` 切回主线程安全读写剪贴板、非文本内容改用 `coerceToText()` 防 `NPE`、`Socket` 自动关闭防 FD 泄漏、`ServerSocket` 开启 `SO_REUSEADDR` 防重开绑端口失败；`share_android_clipboard` 默认开启，手机复制中文/账号/激活码进游戏直接 `Ctrl+V` 粘贴。
- **修复多任务划掉残留进程、冻结顺序与后台空转**：`NotificationService.onTaskRemoved()` 先回收 Wine 子进程再退出并本地化通知栏文案；`ProcessHelper` 修复 `/proc/<pid>/stat` FD 泄漏并保证暂停时 `wineserver` 最后冻结、恢复时最先唤醒；`XServerDisplayActivity` 修复手动暂停后息屏亮屏被误解冻的问题、接通设置页既有的「后台暂停 Wine」选项并配限时 `WakeLock`、切后台停止 `WinlatorHUD` 采样轮询，同时在 `onDestroy()` 增加异常退出资源兜底释放。

## 上游致谢与许可

基于 [StevenMXZ/Winlator-Ludashi](https://github.com/StevenMXZ/Winlator-Ludashi) 5.0 开源代码二次开发，完整致谢列表与第三方声明见 `README.md` 与 `THIRD_PARTY_NOTICES.txt`。本软件遵循 **GNU General Public License v3.0 (GPL-3.0)** 开源发布。
