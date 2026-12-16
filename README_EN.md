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

- **Default Titanium White / Titanium Black Theme & Multi-Theme Support**: Follows system light/dark mode between Titanium White and Titanium Black by default, with Ivory, Charcoal, OLED Black, Deep Blue, Crimson, and Deep Purple also included. Uses a persistent top capsule navigation bar and supports both English and Simplified Chinese.
- **Portrait & Landscape Game Library**:
  - Portrait mode features a hero stage, one-handed switcher strip, and grid/list layouts;
  - Landscape mode provides a widescreen stage with Bluetooth/USB controller navigation (D-pad selection, `A` launch, `X` details, `L1/R1` tabs);
  - Fetches official cover art and banners with strict sequel matching while preserving custom user artwork; generates clean fallback covers for local `.exe` shortcuts; displays playtime, recent average FPS, and storage usage in Bento detail cards.
- **Adaptive In-Game Sidebar & Live Telemetry**: Translucent overlay sidebar opens directly to 2×2 quick tiles (WFG frame generation, direct touch, performance HUD, virtual keyboard) and a 15-second live FPS graph; automatically collapses into a single-line telemetry bar when switching to Graphics, Display, or Performance tabs. Includes instant `Direct Touch / Touchpad / Relative Mouse` switching, unified FPS caps, persisted display aspect modes, camera swipe sensitivity, upscaling, and a task manager.
- **Performance Reports & Config Codes**: Export Bento-style post-session performance reports (average FPS, `1% Low`, frame-gen vs. native FPS graph, power/temperature, driver details) to your gallery, and share rendering/performance settings between devices via `PRISM1:...` config codes without touching local paths, saves, or drivers.
- **Direct Touch, Dual-Thumb Touch Controls & Native IME**: Zero-delay direct touch supports single-finger tap/drag, two-finger right-click tap, two-finger scroll, optional long-press right-click, and a collapsible floating assist pill (`Skip`, `Right-click`, `Backlog`, `ESC`, `Keyboard`). Ships with 7 action/shooter game presets and 4 minimal universal layouts featuring invisible floating sticks, right-half swipe camera, expanded fixed-stick/D-pad touch zones, two-finger scroll suppression while holding virtual buttons, short-landscape anti-overlap layout, and Android system IME input (including Chinese/Japanese text).
- **Out-of-the-Box Compatibility & Recovery Tools**:
  - **187 hardware-adaptive game presets + 10 universal engine baselines** (Unity, Godot Vulkan / OpenGL3, Unreal DX11, Modern DX12, RPG Maker / NW.js, Visual Novel, Classic 2D DirectDraw, Legacy OpenGL, and Classic 32-bit DX8/DX9) with unified online refresh for presets and hardware rules, automatic engine-category fallback and safe first-import defaults for unlisted games, per-device VRAM/CPU/DXVK/VKD3D selection, one-tap missing component downloads, and lossless restore to pre-preset settings;
  - **Built-in open-source WFG frame generation** (no external files required), plus optional import, update, and removal for a user-supplied licensed `Lossless.dll` (LSFG);
  - **Windows Runtime & Audio Repair Center** featuring Wine Mono 11.3, .NET 10 LTS, Visual C++ 2005–2022, DirectX, audio/codec packages, and per-item rollback;
  - **Official PPA ARMv8.0-A FEXCore `2612`** bundled by default for broad SoC compatibility (including Snapdragon 680 / 888) while keeping runtime hardware acceleration on flagship chips;
  - **Crash / Black-Screen Recovery** offering quick switches for translator, DX wrapper, display backend, locale, software decoding, proxy DLL detection, and non-ASCII path warnings.
- **Steam Integration, Edge Form Factors & Android 15–17 Support**: Integrates Steam with global/per-game language overrides, owned DLC selection, offline launch fallback, and local cloud-save protection snapshots; adapts UI layouts and resolution presets across foldables, square/4:3/3:2 handhelds, narrow cover screens, and 21:9 ultra-wide displays; includes GitHub download mirrors with failover, 16 KB page alignment, and Android 15–17 process isolation.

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
