<p align="center">
  <img src="logo.png" width="108" alt="Winlator Prism" />
</p>

<h1 align="center">Winlator Prism · Caustic (6.0.2)</h1>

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

![Containers, settings, performance report, and about dialog](docs/screenshots/03-containers-settings-report.jpg)

---

## Key Features

- **Trimmed-down native runtime**
  Consolidated onto the native X++ display backend and removed legacy modules (Java X11, OpenXR, PRoot, VirGL). Container config, launch env, and child process management were reworked to tear down the Wine process tree in reverse on exit and clear leftover processes before launch, making Proton / FEXCore switching and crash recovery more reliable.

- **Appearance & smooth UI**
  Follows system dark/light mode by default (with additional color themes included). Requests 90/120/144Hz on capable displays across main and secondary screens while respecting the system "Remove animations" setting, alongside adaptive/monochrome icons and a refreshed launch animation.

- **Handheld library & Epic Games (experimental)**
  - Grid and list views in portrait, widescreen browsing and controller navigation in landscape (D-pad to move, A to launch, X for details, L1/R1 to switch tabs). Automatically fetches cover art and backdrops while keeping custom covers intact, and generates placeholder art for local `.exe` files.
  - Experimental Epic Games support: authorization login, owned library, resumable CDN downloads, SHA-1 verification/repair, and shortcut creation (with Steam / Epic filtering). **Offline single-player only**: no store purchasing/claiming, DLC management, cloud saves, achievements, EOS online services, or EAC / BattlEye / Denuvo support.

- **Sidebar, HUD & performance reports**
  The floating sidebar keeps quick toggles (WFG frame gen, direct touch, performance HUD, virtual keyboard) and a 15-second FPS graph on the first tab, collapsing into a compact telemetry bar when you switch tabs. Supports live control editing, input-mode switching, frame capping, and task management in-game. After exiting, view or export performance reports and share rendering settings via `PRISM1:...` codes (without overwriting local paths, saves, or drivers).

- **Touch, mouse & controllers**
  - Native direct touch: single-finger click/drag, two-finger tap for right-click, two-finger scroll, optional long-press right-click, and a collapsible edge pill (fast-forward, right-click, backlog, ESC, keyboard).
  - Built-in generic and game-specific touch layouts with floating joysticks, invisible swipe-look, cutout-safe layouts, and Android IME input for Chinese and Japanese.
  - Pre-allocates controller slots before launch (prioritizing P1) with Bluetooth hot-plug debouncing, DirectInput / winebus fixes, and pointer capture for external mice. Includes a controller self-check (physical devices, accessibility conflicts, XInput status) with one-tap recovery.

- **Presets, runtimes & troubleshooting**
  - Ships with **187 game presets** and **10 engine/category baselines** (Unity, Godot, Unreal DX11, DX12, RPG Maker / NW.js, visual novels, classic 2D DirectDraw, OpenGL, and 32-bit DX8/DX9), with online sync and offline fallback. Presets only describe compatibility settings; drivers, DXVK/VKD3D versions, resolution, and frame caps stay driven by device policy. Unlisted games get sensible engine-based defaults without overwriting manual tweaks, plus one-tap missing-component downloads and lossless rollback.
  - Offline installers and per-item rollback for Wine Mono 11.3, .NET 10 LTS, common VC++ / DirectX runtimes, audio codecs, and 2D fixes. Auto-syncs CommonControls v6 and VC 2005/2008 WinSxS manifests, applies FEX compatibility flags for .NET 5+, and detects translation/mod proxy DLLs.
  - Includes a 3-part guide, a persistent **Compat Rescue** entry (PE-import and engine-based suggestions with automatic backup before changes), crash exit fingerprints in diagnostics, and an off-by-default Expert Mode for low-level graphics, CPU affinity, BCn emulation, Vulkan extension blacklists, and logs.
  - Built-in open-source WFG frame generation, plus bring-your-own LSFG (`Lossless.dll`) support.

- **Steam, aspect ratios & Android compatibility**
  - Built-in Steam integration supports global/per-game language overrides (synced to Goldberg offline launches), selective DLC installs, offline launch fallback, cloud-save snapshots to prevent overwrites, and clearer error categories, with China CDN fallback for downloads.
  - Handles 1:1 through 21:9, foldables, and PiP edge cases; automatically releases external mouse capture when opening the in-game sidebar and restores it on close.
  - Built-in GitHub mirror acceleration with fallback for China; supports **Android 15–17** (including 16KB page sizes and process isolation).

---

## Installation & Usage

1. Download `Winlator_Prism_6.0.2_Caustic.apk` (package ID `com.winlator.prism`) from [GitHub Releases](https://github.com/En-nagakiro/Winlator-Prism/releases) or [CNB Mirror (no login required)](https://cnb.cool/En-nagakiro/Winlator-Prism/-/releases).
2. Follow the first-launch onboarding to run GPU driver detection, grant storage access, and allow foreground keep-alive / battery-optimization exemption so Android does not kill active containers in the background.
3. Tap `+` in **Library** to add a local `.exe`, or install games through Steam / Epic Games (experimental). Keep local game folders on ASCII-only paths to avoid Wine path-encoding issues.
4. If a game crashes, black-screens, loses BGM, or renders garbled text, use **Presets**, **Runtimes / BGM** on the game detail page, or the in-game recovery options.

---

## Known Limitations & FAQ

- **GPU Drivers**: Open-source Turnip drivers target Qualcomm Snapdragon Adreno GPUs (Snapdragon 8 Elite supports Turnip 27, Qualcomm A8xx drivers, or system-driver fallback). MediaTek Mali/Immortalis, Samsung Xclipse, Kirin, and unsupported newer GPUs fall back to the system driver, where 3D compatibility and performance depend on the vendor driver.
- **Anti-Cheat & Heavy DRM**: Games with kernel-level anti-cheat or strict DRM/disc protection cannot run under Wine.
- **Why `Lossless.dll` Is Not Bundled**: `Lossless.dll` is proprietary software from *Lossless Scaling* and cannot be redistributed in a GPL-3.0 project. Prism includes open-source WFG frame generation by default; owners of *Lossless Scaling* can import their own `Lossless.dll` in settings.
- **Uninstalling & Save Backups**: Container `C:` drive data is deleted when uninstalling the app. Export saves via backup tools or store them on external storage beforehand.
- **Hiding the Green `Draw calls` Overlay**: That overlay is DXVK's debug HUD rather than Prism's performance HUD. Turn off **DXVK HUD** in the container/game expert settings, or remove `DXVK_HUD` from environment variables / `dxvk.hud` from `dxvk.conf`.
- **Compatibility Patches & Component Updates**: Presets only supply launch and fix arguments; compatibility also relies on app-level probes, runtime Wine audio/video patches, and a custom **FEXCore 2612.1** build (fixes divide-by-zero exceptions used by some protected games; older FEX profiles may override the bundled build). CNC-DDraw ships with a default GDI config auto-enabled for `TVP(KIRIKIRI) 2 core` visual novels to avoid black screens, and respects explicit `CNC_DDRAW_CONFIG_FILE` overrides.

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
- **Wine** ([winehq.org](https://www.winehq.org/)), **Box86 / Box64** ([ptitSeb](https://github.com/ptitSeb)), **FEX-Emu** ([FEX-Emu/FEX](https://github.com/FEX-Emu/FEX)) (and **PRoot**, [proot-me.github.io](https://proot-me.github.io), used in earlier releases)
- **Mesa (Turnip / Zink / VirGL)** ([mesa3d.org](https://www.mesa3d.org)), **DXVK** ([doitsujin/dxvk](https://github.com/doitsujin/dxvk)), **VKD3D** ([gitlab.winehq.org/wine/vkd3d](https://gitlab.winehq.org/wine/vkd3d)), **D8VK** ([AlpyneDreams/d8vk](https://github.com/AlpyneDreams/d8vk)), **CNC DDraw** ([FunkyFr3sh/cnc-ddraw](https://github.com/FunkyFr3sh/cnc-ddraw))
- **Frame Generation (LSFG)**: Adapted from [Eden LSFG](https://git.eden-emu.dev/eden-emu/eden/src/branch/master/src/video_core/frame_gen)
- **WinNative** ([WinNative-Emu/WinNative](https://github.com/WinNative-Emu/WinNative)), **Bannerlator** ([The412Banner/Bannerlator](https://github.com/The412Banner/Bannerlator)), **DroidDeck** ([Droid-Deck/DroidDeck](https://github.com/Droid-Deck/DroidDeck))
- **WenQuanYi Micro Hei** — Open-source CJK font (GPLv3 with font exception / Apache 2.0)
