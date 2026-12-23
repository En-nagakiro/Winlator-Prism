<p align="center">
  <img src="logo.png" width="108" alt="Winlator Prism" />
</p>

<h1 align="center">Winlator Prism · Caustic (6.0)</h1>

<p align="center">
  <a href="README.md">简体中文</a> | <b>English</b>
</p>

<p align="center">
  Modular open-source Android Windows compatibility layer (GPL-3.0)
</p>

---

## Overview

Winlator Prism is an open-source environment for running Windows games and applications on Android. It uses an independent package ID (`com.winlator.prism`) so it can be installed alongside stock Winlator, Winlator-Ludashi, or Winlator CMOD without conflicts.

Starting from **v2.0**, Prism ships as a single unified build (the separate Lite variant is retired). Common controls and troubleshooting tools are surfaced up front, while expert parameters are grouped inside collapsible advanced sections. See [RELEASE_NOTES_EN.md](RELEASE_NOTES_EN.md) ([中文](RELEASE_NOTES.md)) for version history.

---

## Screenshots

![Game library, 187 presets, and detail page](docs/screenshots/01-library-presets.jpg)

![Minimal dual-thumb touch controls in action gameplay](docs/screenshots/02-touch-gameplay.jpg)

![Adaptive in-game sidebar, native IME input, and performance report](docs/screenshots/03-sidebar-ime-report.jpg)

---

## Key Features

- **Single-Track Caustic Architecture & Lean Runtime Foundation**: The display backend is consolidated on native X++, retiring legacy Java X11, OpenXR/PRoot/VirGL modules and duplicate libraries; container config codecs, launch environment construction, and child-process lifecycle management were rebuilt, with LIFO Wine process-tree teardown and a pre-launch orphan sweep for more reliable Proton/FEXCore switching and abnormal-exit recovery; trimmed debug symbols and low-frequency modules shrink the APK and speed up first-run setup.
- **Default Titanium White / Titanium Black Theme, Multi-Theme Support & Caustic Motion**: Follows system light/dark mode between Titanium White and Titanium Black by default, with Ivory, Charcoal, OLED Black, Deep Blue, Crimson, and Deep Purple also included. Introduces the flat dual-facet Caustic icon (including Android adaptive icon, Android 13+ monochrome themed icon, and notification badge); automatically requests native high refresh rates (90/120/144Hz, honoring Android's Remove Animations setting) across main and secondary screens, upgrades spring press feedback, capsule switches, hierarchical detail transitions, sidebar and dialog animations, and adds a synchronized dual-facet convergence first-launch animation.
- **Portrait & Landscape Game Library, Epic Games (Experimental) & Details**:
  - Portrait mode features a hero stage, one-handed switcher strip, and grid/list layouts;
  - Landscape mode provides a widescreen stage with Bluetooth/USB controller navigation (D-pad selection, `A` launch, `X` details, `L1/R1` tabs);
  - Fetches official cover art and banners with strict sequel matching while preserving custom user artwork; generates clean fallback covers for local `.exe` shortcuts; displays playtime, recent average FPS, and storage usage in Bento detail cards;
  - Adds an experimental **Epic Games** module (entry under Settings → Library & Stores) with browser authorization-code sign-in and encrypted tokens, owned Windows library, concurrent CDN downloads with pause/resume, SHA-1 verification/repair, automatic cover/banner artwork, and shortcut creation with container/executable selection launched through the existing Wine path; the Store filter covers both Steam and Epic. Currently targets single-player/offline titles only; purchasing/claiming, DLC management, cloud saves, achievements, EOS online services, and EAC/BattlEye/Denuvo compatibility are not included.
- **Adaptive In-Game Sidebar, Themed HUD & Performance Reports**: Translucent overlay sidebar opens to 2×2 quick tiles (WFG frame generation, direct touch, performance HUD, virtual keyboard) and a 15-second live FPS graph, collapsing into a compact telemetry bar on other tabs; the in-game input panel is grouped into Controls Profile, Touch Mode, Appearance, Pointer & Camera, External Controllers, and More Fine-Tuning with live layout editing, instant `Direct Touch / Touchpad / Relative Mouse` switching, unified FPS caps, and a task manager. HUD offers **Titanium Dark / Titanium Light** themes with smoked-glass visuals, hairline borders, top specular highlights, cool metric accents, and warning colors only for abnormal values while preserving opacity, scale, metric toggles, and report linkage. Export post-session Bento performance reports and share rendering/performance settings via `PRISM1:...` config codes without touching local paths, saves, or drivers.
- **Direct Touch, Dual-Thumb Touch Controls, Pointer & External Controllers**: Direct touch supports single-finger tap/drag, two-finger right-click tap, two-finger scroll, optional long-press right-click, right-click mode toggle, and a collapsible floating assist pill (`Skip`, `Right-click`, `Backlog`, `ESC`, `Keyboard`). Controls separates **Direct Touch** and **Pointer & Mouse** into distinct groups with cursor sensitivity, external pointer capture, and blocked-controller status, alongside the controller self-check result. Ships with game-specific control presets and universal minimal layouts (floating dual sticks, invisible swipe camera, standard gamepad diamond, and more) with dual-line action/key labels, touch-revealed floating sticks, corner drawers, multi-aspect/cutout-safe adaptation, and Android system IME input (including Chinese/Japanese text).
- **Out-of-the-Box Compatibility, Expert Mode & Recovery Tools**:
  - **187 game compatibility templates + 10 universal engine baselines** (Unity, Godot Vulkan / OpenGL3, Unreal DX11, Modern DX12, RPG Maker / NW.js, Visual Novel, Classic 2D DirectDraw, Legacy OpenGL, and Classic 32-bit DX8/DX9) with schema-validated online refresh and offline fallback; presets now describe only matching info, workload class, wrapper capability, compatibility fixes, runtimes, and controls, while drivers, DXVK/VKD3D versions, resolution, FPS, VRAM, and CPU scheduling are selected centrally by device policy; automatic engine-category fallback and safe first-import defaults for unlisted games, one-tap missing component downloads, and lossless restore to pre-preset settings;
  - **Controller pre-assignment and compatibility**: controller slots are assigned before launch with Player 1 priority, Bluetooth hot-plug debounce, DirectInput and winebus fixes, plus a live controller self-check card for device detection, Accessibility conflicts, and one-tap recovery of disabled global XInput;
  - **Streamlined Settings & Expert Mode**: grouped into Appearance & Launch, Components & Storage, Library & Stores, Display & Performance, Advanced & Maintenance, etc.; high refresh rate mode is promoted to its own section, Expert Mode and logs share an Expert Mode & Logs card, and the hardware status card shows readable SoC names (including Snapdragon 8 Gen 2 / 8 Elite Gen 6 / 8 Elite Extreme Gen 6, Dimensity 9500 / 9600M / 9600 Pro, Exynos 2600, and Tensor G6), driver status, and Session guard active/unavailable; container "Ready" uses a green hollow ring. Expert Mode stays off by default and gathers low-level graphics, CPU affinity, BCn emulation, Vulkan extension blacklist, debug logs, and online component source;
  - **3-tab user guide** (Scope / Quick Fixes / Report) and a permanent **Compat Rescue** tile in Game Details that recommends fixes from PE imports and engine signatures and snapshots the previous config before changes; crash recovery and copied diagnostics include a normalized last-crash fingerprint;
  - **Built-in open-source WFG frame generation** (no external files required), plus optional import, update, and removal for a user-supplied licensed `Lossless.dll` (LSFG);
  - **Windows Runtime & Audio Repair Center** featuring Wine Mono 11.3, .NET 10 LTS, Visual C++ 2005–2022, DirectX, audio/codec packages, and per-item rollback; syncs CommonControls v6 and Visual C++ 2005/2008 WinSxS manifests on launch and applies `.NET Core / .NET 5+` FEX compatibility defaults; detects common translation/Mod proxy DLLs and warns about non-ASCII paths.
- **Steam Integration, Edge Form Factors & Android 15–17 Support**: Integrates Steam with global/per-game language overrides (Store Default applied to both RealSteam and Goldberg offline launches), owned DLC selection, offline launch fallback, local cloud-save protection snapshots, and in-place error diagnostics; keeps China-only CDN servers as a tail fallback; releases external mouse pointer capture while the in-game sidebar is open and recaptures on close/focus return; adapts UI layouts and resolution presets across 1:1 / 4:3 / 3:2 / 10:9 / 16:10 / 20:9 / 21:9, foldables, square handhelds, narrow cover screens, and ultra-wide displays with extreme-aspect PiP protection; includes GitHub download mirrors with failover, 16 KB page alignment, and Android 15–17 process isolation.

---

## Installation & Usage

1. Download `Winlator_Prism_6.0.0_Caustic.apk` (package ID `com.winlator.prism`) from [GitHub Releases](https://github.com/En-nagakiro/Winlator-Prism/releases) or [CNB Mirror (no login required)](https://cnb.cool/En-nagakiro/Winlator-Prism/-/releases).
2. Follow the first-launch onboarding to run GPU driver detection, grant storage access, and allow foreground keep-alive / battery-optimization exemption so Android does not kill active containers in the background.
3. Tap `+` in **Library** to add a local `.exe`, or sign in to Steam to install games. Keep local game folders on ASCII-only paths to avoid Wine path-encoding issues.
4. If a game crashes, black-screens, loses BGM, or renders garbled text, use **Presets**, **Runtimes / BGM** on the game detail page, or the in-game recovery options.

---

## Known Limitations & FAQ

- **GPU Drivers**: Open-source Turnip drivers target Qualcomm Snapdragon Adreno GPUs (Snapdragon 8 Elite supports Turnip 27, Qualcomm A8xx drivers, or system-driver fallback). MediaTek Mali/Immortalis, Samsung Xclipse, Kirin, and unsupported newer GPUs fall back to the system driver, where 3D compatibility and performance depend on the vendor driver.
- **Anti-Cheat & Heavy DRM**: Games with kernel-level anti-cheat or strict DRM/disc protection cannot run under Wine.
- **Why `Lossless.dll` Is Not Bundled**: `Lossless.dll` is proprietary software from *Lossless Scaling* and cannot be redistributed in a GPL-3.0 project. Prism includes open-source WFG frame generation by default; owners of *Lossless Scaling* can import their own `Lossless.dll` in settings.
- **Uninstalling & Save Backups**: Container `C:` drive data is deleted when uninstalling the app. Export saves via backup tools or store them on external storage beforehand.
- **Hiding the Green `Draw calls` Overlay**: That overlay is DXVK's debug HUD rather than Prism's performance HUD. Turn off **DXVK HUD** in the container/game expert settings, or remove `DXVK_HUD` from environment variables / `dxvk.hud` from `dxvk.conf`.
- **Compatibility Patches & Component Updates**: Presets are launch-argument templates, not the whole compatibility layer. Fixes span app logic (locale, launch env, component probes; generally unaffected by Proton/FEX updates), runtime Wine DLL patches (byte-signature/string anchored and re-evaluated when files change; Proton updates may require refreshing `msacm32` / `quartz` / `winegstreamer` signatures), and a custom FEX build (adds x86 `DIV`/`IDIV` divide-by-zero `#DE` handling on official FEX-2612.1 with generic ARMv8.0 tuning; FEX upgrades require rebasing the patch, and older FEX profiles may override the bundled build). The component strategy is to own the critical version manifest, hashes, mirrors, minimal FEX/Wine patch set, and update regression matrix, while keeping other components pinned to trusted upstream builds with rollback rather than forking everything. CNC-DDraw extraction provisions a Prism-managed GDI config (`renderer=gdi`, `maxfps=60`, `vsync=false`); `TVP(KIRIKIRI) 2 core` visual novels auto-enable CNC-DDraw with that config to avoid black screens from automatic Direct3D9/OpenGL rendering under Wine, and an explicit `CNC_DDRAW_CONFIG_FILE` override is preserved.

---

## Building from Source

### Requirements
- JDK 17 or JDK 21
- Android SDK: `platforms;android-35`, `build-tools;35.0.0`, `cmake;3.22.1`, `ndk;29.0.14206865`
- `glslangValidator` (for Vulkan shader compilation)
- Rust toolchain with `aarch64-linux-android` target (for the native Steam client library)

### Build Commands
```bash
git clone --recursive https://github.com/En-nagakiro/Winlator-Prism.git
cd Winlator-Prism

# Optional: configure release signing (falls back to debug signing when unset)
export PRISM_KEYSTORE_PATH="/path/to/winlator-prism-release.jks"
export PRISM_STORE_PASSWORD="<store-password>"
export PRISM_KEY_ALIAS="prism"

# Build Release APK (outputs app/build/outputs/apk/release/app-release.apk)
./gradlew :app:assembleRelease
```

### GitHub Actions CI
- `.github/workflows/build.yml` supports manual (`workflow_dispatch`) release builds and signing (`PRISM_KEYSTORE_B64`, `PRISM_STORE_PASSWORD`, optional `PRISM_KEY_ALIAS`).
- `.github/workflows/sync-release-from-cnb.yml` supports manual (`workflow_dispatch`) syncing of signed APKs and SHA-256 checksums from CNB Releases to GitHub Releases with full SHA-256 verification.

---

## Credits & License

This repository preserves upstream commit history and is licensed under **[GNU General Public License v3.0](LICENSE)**. See [THIRD_PARTY_NOTICES.txt](THIRD_PARTY_NOTICES.txt) for third-party licenses and original Winlator notices.

Acknowledgments:
- **[StevenMXZ/Winlator-Ludashi (5.0)](https://github.com/StevenMXZ/Winlator-Ludashi)** — Direct upstream (X++ native renderer, Proton 11 ARM64EC, Compose UI, store integration, and WFG/LSFG frame generation)
- **[brunodev85/winlator](https://github.com/brunodev85/winlator)** — Original Winlator author
- **[Pipetto-crypto/winlator](https://github.com/Pipetto-crypto/winlator)** — Original Winlator Bionic author
- **[coffincolors/winlator](https://github.com/coffincolors/winlator)** — Winlator CMOD maintainer
- **Wine** ([winehq.org](https://www.winehq.org/)), **Box86 / Box64** ([ptitSeb](https://github.com/ptitSeb)), **FEX-Emu** ([FEX-Emu/FEX](https://github.com/FEX-Emu/FEX)), **PRoot** ([proot-me.github.io](https://proot-me.github.io))
- **Mesa (Turnip / Zink / VirGL)** ([mesa3d.org](https://www.mesa3d.org)), **DXVK** ([doitsujin/dxvk](https://github.com/doitsujin/dxvk)), **VKD3D** ([gitlab.winehq.org/wine/vkd3d](https://gitlab.winehq.org/wine/vkd3d)), **D8VK** ([AlpyneDreams/d8vk](https://github.com/AlpyneDreams/d8vk)), **CNC DDraw** ([FunkyFr3sh/cnc-ddraw](https://github.com/FunkyFr3sh/cnc-ddraw))
- **Frame Generation (LSFG)**: Adapted from [Eden LSFG](https://git.eden-emu.dev/eden-emu/eden/src/branch/master/src/video_core/frame_gen)
- **WinNative** ([WinNative-Emu/WinNative](https://github.com/WinNative-Emu/WinNative)), **Bannerlator** ([The412Banner/Bannerlator](https://github.com/The412Banner/Bannerlator)), **DroidDeck** ([Droid-Deck/DroidDeck](https://github.com/Droid-Deck/DroidDeck))
- **WenQuanYi Micro Hei** — Open-source CJK font (GPLv3 with font exception / Apache 2.0)
