# Winlator Prism Release Notes

[简体中文](RELEASE_NOTES.md) | **English**

Open-source Android Windows compatibility layer (**GPL-3.0**, package `com.winlator.prism`).

---

## v6.0.1-caustic (`Caustic`)

Security hardening update for `v6.0.0-caustic` (`Winlator_Prism_6.0.1_Caustic.apk`, package `com.winlator.prism`). Supports direct in-place upgrade while keeping existing containers, components, and saves.

### Security Hardening
- **Path Traversal & Tar Slip Protection**: Added centralized path-containment validation that rejects empty segments, `..`, path separators, and symlink escapes across content package install/read paths, offline component staging, the DocumentsProvider, Adreno driver IDs/library names, and archive extraction. Downloaded or imported archives containing escaping paths or external symlinks are rejected, while system-library symlinks in trusted bundled archives (such as `/system/lib64/libdl.so`) remain supported.
- **Local Request Handler Hardening**: `WineRequestHandler` now binds only to loopback `127.0.0.1:20000` instead of all interfaces; `OPEN_URL` accepts only case-insensitive `http` / `https` URLs and rejects `file`, `content`, `intent`, `javascript`, `market`, and empty/malformed URLs without changing the existing wire protocol.
- **Version Sync**: App version is now `6.0.1-caustic` (versionCode `74`), with in-app About version copy, main header badge, and performance report badge updated to `6.0.1`.

---

## v6.0.0-caustic (`Caustic`)

First stable release under the standalone **Caustic** architecture (`Winlator_Prism_6.0.0_Caustic.apk`, package `com.winlator.prism`). Supports direct in-place upgrade over `5.0-prism-*` while keeping existing containers and saves. APK size drops from 538 MB (`v2.0.3`) to **358 MB** (about **−33%**).

### Architecture & Runtime Foundation
- **Single-Track Native X++ & Slimmer Package**: Standardized on the native X++ display backend and removed legacy Java X11, OpenXR, PRoot, and VirGL modules. Retired GOG, itch.io, Steam Friends chat (preserving Steam achievement popups and sync), and redundant legacy archives; stripped debug symbols and enabled release shrinking for a smaller APK and faster first-run setup.
- **Reliable Exit Teardown & Faster Launches**: Rebuilt container config handling, launch environment construction, and process supervision. Shutdown now terminates the Wine process tree in reverse order and sweeps orphaned processes before launch, fixing Unity and other games that needed force-swiping after exiting once. Skips redundant audio/registry/patch writes on launch and raises the default shader cache limit to `1 GB`.
- **Updated Bundled Runtime Baseline**: Ships with custom-built **FEXCore 2612.1** (generic ARMv8.0 baseline with divide-by-zero exception handling), **Proton 11.0-7 arm64ec**, **DXVK 3.2.1 / 1.10.3**, **VKD3D 3.2**, and **Turnip 27.0.0**. Retired DXVK 2.3.1 and VKD3D 2.14.1 recommendations; legacy configs and snapshots migrate automatically to bundled versions while preserving locally installed old copies.

### Visuals, Motion & UI
- **New Caustic Icon & High Refresh Rate**: Introduced the flat Titanium White / Obsidian Black dual-facet Caustic vector icon (with adaptive icon, Android 13+ monochrome themed icon, and notification mark) and matching vector first-launch convergence animation. Main and secondary screens request native high refresh rates (90/120/144Hz) with upgraded press feedback, transitions, and sidebar motion; removed the redundant Animated Artwork toggle and honor Android's Remove Animations setting directly.
- **Theme & Notification Fixes**: Fixed Follow System staying locked to Titanium Dark. Onboarding, permission, preset, and app notices now use themed in-app toasts so they stay readable in light mode and do not linger into the main screen. Updated the main header badge to `6.0 Caustic`.
- **Streamlined Settings & Hardware Card**: Grouped settings into Appearance & Launch, Components & Storage, Library & Stores, Display & Performance, and Advanced & Maintenance (Expert Mode & Logs and System Behavior & Compatibility live under Advanced). Promoted High Refresh Rate to Display & Performance, pinned Labs to the hardware card, and removed duplicate hardware info. Added readable SoC names (including Snapdragon 8 Elite Gen 6 series, Dimensity 9500 / 9600, Exynos 2600, and Tensor G6), unified Built-in / In use / Ready badges in Component Center, and changed the container Ready dot to a green hollow ring.
- **Search Input & Edge Form Factors**: Fixed search-box cursor jumps, broken IME composition, and typing lag in both Library and Preset Catalog. Added `1:1`, `3:2`, `10:9`, `16:10`, `20:9`, and `21:9` resolution presets, extreme-aspect PiP protection, and layout refinements for foldables, square/4:3 handhelds, narrow cover screens, and ultra-wide displays.

### Presets, Drivers & Compatibility
- **Schema v2 Templates & Engine Baselines**: Migrated all 187 game presets and 10 engine baselines (Unity, Godot Vulkan / OpenGL3, Unreal DX11, DX12, RPG Maker / NW.js, Visual Novel, Classic 2D DirectDraw, OpenGL, Classic 32-bit DX8/DX9) to compatibility launch templates with online sync and offline fallback. Presets no longer lock resolution, FPS, or old component versions and preserve your currently selected driver/DXVK/VKD3D; after recommended components download, a selectable tag lets you explicitly opt in before pressing Apply Preset.
- **Non-Destructive Fallbacks & Narrower Software Decode**: Generic engine baselines and first-import detection no longer force WineD3D. New containers default to hardware/normal video decoding; preset software decoding stays limited to visual novels, retro baselines, and specific titles with known video playback issues.
- **Per-Chip Driver Order & Strict Quick Install**: Refined Turnip recommendation order by GPU family (Adreno 850/845 prefer Rutabaga, 840/830 etc. prefer Gen8 V41, 7xx prefer R4, Samsung keeps OneUI builds, 6xx prefer R4 Unified; removed legacy 26.3 fallbacks). Quick install strictly matches the version shown on the button and no longer rejects valid drivers due to upstream display-name differences.
- **Display & Graphics Fixes**: Default host present mode changed to `fifo` (existing default `mailbox` migrates once on next launch and can still be opted back in), fixing frame stalls on devices that accumulate presentation latency. Fixed DX10.1 games such as *Devil May Cry 4 SE* failing after downgrading to DXVK 1.10.3 and switching back. Updated *Resident Evil 2/3 Remake*, *Resident Evil 7*, and *Resident Evil Village* presets to DX12 + VKD3D.
- **Legacy Games, Cutscenes & Runtimes**: Japanese visual novel auto-locale now triggers only when still inheriting the container default (preserving Chinese patches and manual overrides). Fixed WMV/DirectShow color corruption, shutdown crashes, and 32-bit HD cutscene slowdowns. `TVP(KIRIKIRI) 2 core` visual novels auto-enable CNC-DDraw with a GDI config to prevent black screens. Syncs CommonControls v6 and VC++ 2005/2008 WinSxS manifests on launch and applies `.NET Core / .NET 5+` compatibility defaults.

### Controls, Gamepads & In-Game Experience
- **Direct Touch, Pointer & Keyboard Preset**: Split Controls into separate Direct Touch and Pointer & Mouse sections and moved cursor sensitivity / external pointer capture there. Added an R-Mode toggle beneath Right-Click on the floating touch pill (synced with the sidebar) and promoted Hold for Right-Click / Tap Ripple. Opening the in-game sidebar releases external mouse pointer capture and recaptures on close. Added a full **Standard Keyboard** preset, fixed live binding dropdown refresh in the editor, added a **None** option to clear launch arguments in one tap, and localized FEXCore/Box64 presets.
- **In-Game Sidebar & HUD Redesign**: Restored the `0–120 FPS` limiter slider and custom input under the third (Display/Settings) sidebar tab; regrouped the in-game Input panel with restored profile selection and fixed instant pointer toggle updates. Added **Titanium Dark / Titanium Light** HUD themes with smoked-glass styling; the primary FPS readout now shows interpolated output FPS alongside a `Native` baseline curve.
- **Gamepad Reliability**: Pre-assigns controller slots with Player 1 priority before launch, adds hot-plug debounce, recognizes handheld/virtual gamepads with real controller capabilities, and improves DirectInput exposure plus DualShock/DualSense detection. Fixed virtual/external gamepad trigger and right-stick axis mapping to the standard Xbox `X/Y/Z/RX/RY/RZ` layout, resolving sudden camera pitch-up and dead right stick/triggers in some games after switching to a gamepad control profile.

### Stores, Cache & Diagnostics
- **Experimental Epic Games Module**: Added an Epic Games entry under Settings → Library & Stores supporting browser auth-code sign-in with encrypted tokens, owned Windows library browsing, concurrent CDN downloads with pause/resume, SHA-1 verification/repair, cover art, and shortcut creation/launch. Store filter now covers Steam + Epic. Targets single-player/offline games only; purchasing/claiming, DLC, cloud saves, achievements, EOS online services, and anti-cheat compatibility are not included.
- **Steam & Frame Generation**: Added global and per-game Steam language overrides (Store Default applies to both Steam and Goldberg offline launches), selectable owned DLC installs, in-place error diagnostics, and China-only CDN tail fallback. Imported `Lossless.dll` shader caches can now be updated or removed directly in Settings.
- **Cross-Container Package Cache**: Downloaded runtime installers are cached across containers (validated by size and SHA-256) and can be cleared independently under Storage → Cache.
- **3-Tab Guide & Diagnostics**: Reworked onboarding into **Scope / Quick Fixes / Report**; added a permanent **Compat Rescue** tile in Game Details with PE/engine-based suggestions, automatic backup, and one-tap restore; added a live controller self-check card and last-crash fingerprint summary; separated container desktop (**Start Desktop**) and game shortcut (**Start Window**) launch-curtain copy.

---

## v2.0.3 (`5.0-prism-2.0.3`)

Controls, Steam downloader hardening, and diagnostics update for `v2.0.2` (`Winlator_Prism_5.0_v2.0.3.apk`, package `com.winlator.prism`). Supports direct in-place upgrade while keeping existing containers and saves.

### New & Improved
- **Editable Touch Area for Fixed Stick & D-Pad**: Added **Touch Area Width / Height** sliders (`Default` or `8%–85%`) in the controls editor with a dashed edit-mode preview frame, leaving visual artwork unchanged and preserving direct button tap priority.
- **Steam Downloader CDN Hardening**: Preferred HTTPS CDN edges, filtered unusable and proxy servers, expanded fast failover retries up to 12 servers, and surfaced exact HTTP status codes on download failures.
- **Component Center & Legacy Migration Polish**: Added a read-only built-in `FEXCore 2612` card in the Component Center, and migrated containers/shortcuts referencing retired bundled `2611` to `2612` on load when no local `2611` package is installed.
- **Usage Notice, Self-Troubleshooting & Full Diagnostics Copy**: Added a startup troubleshooting & support-boundary notice dialog (with a toggleable "don't auto-show" checkbox and Settings entry) plus one-tap **Copy Diagnostics** supporting Full Overview, Specific Game, or Specific Container snapshots with automatic redaction of sensitive environment variables (also available in shortcut and container menus).
- **Settings & About Improvements**: Added **Default Start Page** (`Auto / Library / Containers`) under Appearance, pointed **App Updates** directly to the project Releases page, removed stale `v2.0` suffixes from the About dialog, and added the CNB mirror link.

---

## v2.0.2 (`5.0-prism-2.0.2`)

Compatibility and interaction fixes for `v2.0.1` (`Winlator_Prism_5.0_v2.0.2.apk`, package `com.winlator.prism`). Supports direct in-place upgrade over `v2.0` / `v2.0.1` while keeping existing containers and saves.

### Fixes & Improvements
- **Bundled Official PPA FEXCore `2612` (ARMv8.0-A Baseline)**: Replaced the bundled FEXCore runtime with the official PPA `2612` build compiled for baseline ARMv8.0-A (zero hardcoded LSE/RCPC instructions in the DLL), automatically migrating containers pointing to retired bundled `2611` and skipping incompatible remote `2611` / `2612` overrides in the component catalog. Fixes container startup crashes on Snapdragon 680, Snapdragon 888, and similar SoCs while retaining runtime hardware acceleration on flagship chips.
- **In-Game Display Mode Persistence**: Switching **Fit / Fullscreen Stretch / Soft Stretch** in the in-game sidebar now saves immediately to the active shortcut or container and restores on the next launch instead of resetting after swiping the app away.
- **Home Orientation Menu Fixes**: Added a direct **Auto-rotate** option, clarified portrait/landscape orientation labels so they are not mistaken for cover layout switches, and updated **Force landscape** to allow 180° two-way landscape auto-flip instead of locking to one side.
- **Virtual Controls Touch & Short-Landscape Improvements**:
  - Added an expanded hit zone around fixed sticks and D-pads (without overriding direct taps on neighboring buttons) so slight thumb misses do not leak to the underlying touchpad;
  - Suppressed underlying two-finger wheel scroll while any virtual control is held;
  - Added short-wide landscape (e.g. `2400×1080`) anti-overlap separation and height-capped legacy scaling for in-game virtual controls.
- **Subreaper Child Cleanup Hardening**: Added `SIGTERM` parent-death signaling for the primary child spawned by the subreaper process to reduce orphaned Wine processes after abnormal exits.

---

## v2.0.1 (`5.0-prism-2.0.1`)

Hotfix update for `v2.0` (`Winlator_Prism_5.0_v2.0.1.apk`, package `com.winlator.prism`), supporting direct in-place upgrade.

### Fixes & Improvements
- **Windows Runtime Extraction Fix**: Fixed `could not unpack` errors when installing Visual C++ 2005–2013 and other direct runtime archives lacking parent directory entries; added `.tzst` extraction support plus archive magic-byte and error-response validation for mirror downloads.
- **Physical Gamepad Recognition & Mapping**: Allowed composite third-party controllers carrying mouse/touchpad sources, completed generic button (`BUTTON_1..12`) and right-stick axis mappings, stopped handled controller motion events from leaking into mouse mode, prevented multi-node slot collisions, and fixed stick/D-pad-to-keyboard/mouse mapping failures.
- **Legacy Game Audio Compatibility**: Fixed missing in-game BGM in *Romance of the Three Kingdoms X* / *PK* and silent audio in legacy games and visual novels, avoiding broken built-in decoder conflicts.
- **Notification & Startup Stability**: Removed the duplicate hardcoded English notification so only one foreground notification remains; fixed Android 15/16 shared-memory allocation fallback and silent graphics-driver resets when editing existing containers; added recovery guidance for non-system renderer drivers and live status/process probing on slow starts.
- **Multi-Aspect & Short-Landscape UI Scaling**: Added bounded adaptive density scaling for `2400×1080` short-wide screens, high display scaling, and large system fonts, fixing bottom cover crowding, detail button clipping, and launch-curtain / onboarding overlap while keeping normal large screens and tablets unchanged.
- **Steam Download & Folder Improvements**: Separated download tasks from library sync polling, updated Android 14+ foreground service and CA bundle handling, fixed non-English depot language fallback and stale failed-folder locks, and added manual/shortcut external folder selection in store settings.

---

## v2.0 (`5.0-prism-2.0`)

Unified into a single full package (`Winlator_Prism_5.0_v2.0.apk`, package `com.winlator.prism`); the separate Lite edition is retired.

### UI & Visual Overhaul
- **Default Titanium White / Titanium Black Theme**: High-contrast achromatic theme following system light/dark mode by default, keeping Ivory, Charcoal, OLED Black, Deep Blue, Crimson, and Deep Purple available.
- **Persistent Top Capsule Navigation**: Stable tab transitions across Library, Containers, Controls, and Settings with clean rotation handling.
- **Redesigned Portrait & Landscape Library**: Hero stage, one-handed switcher strip, grid/list views, landscape controller navigation, official cover/banner fetching with sequel validation, neutral generated covers for local `.exe` shortcuts, and per-game recent average FPS badges.
- **Bento Detail Page & 3-Stage Launch Curtain**: 2×2 telemetry cards, pinned preset access, dual-column action grid, and cancellable 3-stage launch progress.
- **Hardware Spec Cards & Concise Copy**: Container cards show runtime, driver, translator, resolution, and `C:`/shader storage bars; onboarding adds auto GPU detection; cleaned up redundant UI copy across Chinese and English strings.

### Adaptive Sidebar & Bento Performance Reports
- **Adaptive Overlay Sidebar**: Opens directly to 2×2 quick toggles and a 15-second FPS graph on the Input tab, collapsing to a compact telemetry strip on other tabs; added per-game persisted camera swipe sensitivity.
- **Bento Performance Reports**: Redesigned preview and gallery export showing average FPS, `1% Low`, frame-gen vs. native graph, session duration, power/temperature, driver info, and process-isolation status.

### Controls, Input & Settings Streamlining
- **Zero-Delay Direct Touch & Floating Assist Pill**: Instant tap/drag, two-finger right-click tap, two-finger scroll, optional long-press right-click, and a draggable collapsible edge pill.
- **Native Android IME Support**: Type Chinese, Japanese, and Unicode text directly in-game via the Android system keyboard.
- **Minimal Dual-Thumb Presets**: 7 flagship action/shooter touch layouts and 4 universal minimal layouts with invisible floating sticks, right-half swipe camera, corner utility drawers, notch/gesture safe-area projection, ABXY slide-across, haptics, and automatic physical gamepad takeover.

### Presets, Runtimes & Platform Stability
- **187 Hardware-Adaptive Presets & One-Tap Component Install**: Expanded indie, action, JRPG, and visual novel coverage with online catalog updates, per-GPU/RAM/CPU tuning, one-tap missing component downloads, and lossless pre-preset restore.
- **Windows Runtime & Audio Repair Center**: Added Wine Mono 11.3 and .NET 10 LTS with offline snapshots, CJK font mapping, proxy DLL detection, and crash/black-screen recovery guidance.
- **Storage, Store & Android 15–17 Hardening**: Resolved external-storage Unity black-screen hangs, cold-install driver detection, unified FPS limiting (`30 / 60 / Unlimited / Custom`), 16 KB page alignment, native process isolation, offline Steam fallback with 5 local cloud-save snapshots, and 5-node GitHub mirror failover.

---

## v1.0 (`5.0-prism-1.0`)

- Initial Winlator Prism 5.0 release (`com.winlator.prism`) based on Winlator-Ludashi 5.0.
- Introduced top capsule navigation, open-source WFG frame generation, Android 15/16 subreaper isolation, GitHub download mirrors, Simplified Chinese localization, performance HUD/reports, and `PRISM1:...` config codes.

---

See [README_EN.md](README_EN.md) for full documentation and credits, and [THIRD_PARTY_NOTICES.txt](THIRD_PARTY_NOTICES.txt) for third-party licenses.
