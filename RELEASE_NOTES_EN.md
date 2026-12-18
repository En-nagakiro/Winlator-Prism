# Winlator Prism Release Notes

[简体中文](RELEASE_NOTES.md) | **English**

Open-source Android Windows compatibility layer (**GPL-3.0**, package `com.winlator.prism`).

---

## Unreleased (2026-12-18)

### Shortcuts & Touch
- **Added “None” exec-argument preset**: The shortcut Exec Arguments preset menu now has a localized **None** option at the top to clear all launch arguments in one tap instead of deleting them line by line.
- **Moved direct-touch toggles**: “Hold finger for Right-Click” and “Tap Ripple” moved from More Fine-Tuning into the Touch Mode card directly below “Right-Click Mode”.

### Controller Compatibility
- **Pre-assign controller slots before launch**: Connected gamepads are assigned stable descriptor-keyed slots and input nodes before Wine boots, so games see physical pads on first enumeration and physical pads keep Player 1 over the on-screen virtual pad.
- **Hot-plug and disconnect debounce**: Transient Bluetooth disconnects/reconnects within 400ms no longer tear down the slot and input node immediately; added `onInputDeviceChanged` handling for pads that expose full gamepad capabilities lazily.
- **Accept virtual input devices with real gamepad capabilities**: Built-in handheld controls and vendor virtual pads can now be detected, while system uinput/fingerprint/stylus filters and manual device blocking remain; controller self-check includes them too.
- **DirectInput visibility fix**: Visible DirectInput no longer writes `"override"` (which swaps in Wine's internal XInput HID device and some DirectInput games ignore); registry entries are removed so Wine exposes the pad's own HID gamepad device to DirectInput.
- **Prefer SDL/evdev over hidraw in winebus**: Writes `DisableHidraw=1` before launch so DualShock/DualSense pads that only arrive via hidraw are not dropped inside the container.

### Steam
- **Keep Steam China-only CDN servers as a tail fallback**: Downloads no longer drop `steam_china_only` servers outright; regular HTTPS/HTTP servers are preferred and China-only servers are only tried after those fail, preventing `no usable CDN server` on mainland networks whose directory returns only China-only nodes.

### Epic Games (Experimental)
- **Added experimental Epic Games module**: Settings → Appearance now has an Epic Games entry below Steam (marked Experimental). Supports Epic web OAuth sign-in with encrypted token storage, owned Windows library loading, binary manifest parsing, concurrent CDN chunk downloads, pause/resume, file SHA-1 verification/repair, and automatic cover/banner artwork.
- **Dedicated library and launch flow**: The Epic screen supports search, download progress/speed/ETA, and container/executable selection to create a shortcut and launch through the existing Wine launch path. Epic games can also be filtered in the library Store filter or shown in the main library.
- **Experimental notice and limits**: The first-open dialog, settings page and library all clearly mark this as experimental. Only single-player/offline titles are targeted; purchasing/claiming, DLC management, cloud saves, achievements, EOS online services, and EAC/BattlEye/Denuvo compatibility are not included.
- **Store entry/icon updates**: Settings Steam/Epic entries now use brand logos, the main library "Stores" filter pill uses a combined Steam + Epic logo, and the filter/entry list includes Epic Games.
- **Login and task details**: The built-in WebView login did not work in testing, so login now uses browser sign-in plus pasting the authorization code; removed the duplicate experimental pill next to the header logo (the notice card remains); paused/failed downloads now have a Delete task button that cleans up partial files.
- **Icon and settings polish**: Redrew the Epic icon as the same shield + EPIC GAMES mark as the desktop launcher; added a Steam integration subtitle to the Steam settings row to match the Epic entry.
- **Original logo and trademark notice**: The Epic icon now uses the original first-version shield artwork as a high-resolution PNG alpha mask (avoiding Android vector path parsing artifacts), with the combined Steam + Epic icon updated to match; added a trademark and non-affiliation notice to Epic settings.

### HUD
- **Added HUD appearance themes**: In-game sidebar → HUD → More Fine-Tuning → Appearance now offers **Titanium Dark / Titanium Light** (default Titanium Dark), persisted independently and applied live.
- **Redesigned HUD visuals**: Block and bar states now share smoked-glass material, hairline borders, subtle top specular highlight, and restrained cool accents (GPU ice blue, CPU periwinkle, RAM cool teal, PWR mist blue, ice-blue curve). FPS stays neutral when healthy and only uses warning/hot colors on abnormal values. Transparency, scale, metric toggles, frame-generation badge, and performance report linkage are preserved.
- **Cleaned up stacked HUD fine-tuning headings**: Replaced legacy bare headings with structured Compose cards for enable/style, appearance (theme/scale/opacity), metrics, and action buttons.

### In-Game Input Panel
- **Restored in-game controls profile selection**: Added a top “Controls Profile” card in the Input panel with profile dropdown, full editor entry, and “Edit Layout In-Game”.
- **Regrouped input settings**: Organized into Controls Profile, Touch Mode, Appearance (control style, opacity, show touchscreen controls, idle fade, slide-across, timeout, haptics), Pointer & Camera (camera sensitivity, hide cursor, disable mouse), External Controllers, and More Fine-Tuning (vibration settings).
- **Preserved the top layout**: The telemetry chart and four quick-toggle tiles remain untouched; legacy stacked bare headings are no longer rendered.

---

## v6.0.0-caustic (`Caustic`)

First release under the standalone **Caustic** architecture (`Winlator_Prism_6.0.0_Caustic.apk`, package `com.winlator.prism`). Supports direct in-place upgrade over previous `5.0-prism-*` releases while preserving existing containers and saves.

### Highlights
- **Single-Track Native X++ & Leaner Footprint**: Standardized on the native X++ display backend, retiring legacy Java X11, unused OpenXR/PRoot/VirGL modules, and duplicate native libraries; added native X++ soft-keyboard pan, PiP guard, top-bar cursor mapping, and hover-lag fixes.
- **Modular Runtime Foundation**: Rebuilt container config codecs, launch environment construction, and process lifecycle management for cleaner Proton/FEXCore handling, config migration, and zero-leak exits.
- **Direct-Touch Right-Click Mode Toggle**: Added an **R-Mode** toggle directly beneath Right-Click on the floating touch capsule (synced with the in-game sidebar). While active, single-finger taps and drags send mouse right-click and reset automatically on mode exit or pause.
- **Settings Cleanup & Expert Mode**: Removed error-prone legacy switches (global Disable XInput, DRI3 toggle, hide launch curtain, manual surface format) and moved low-level graphics, CPU affinity, BCn emulation, Vulkan extension blacklist, and developer tools behind an opt-in **Expert Mode** toggle (off by default).
- **3-Tab Guide Sheet & In-Place Diagnostics**:
  - Redesigned the startup dialog into a compact 3-tab guide (**Scope / Quick Fixes / Report**) with collapsible troubleshooting items;
  - Added a permanent **Compat Rescue** action tile in Game Details with game-adaptive PE import & engine detection (Godot, NW.js / RPG Maker, Unity, Classic DirectDraw, OpenGL, MIDI assets, missing runtimes, ESYNC, and media decoding), backed by an automatic pre-rescue snapshot with one-tap restore;
  - Added a live **Controller Status** diagnostic card across Controls, container/shortcut Input settings, and the in-game sidebar to surface detected gamepads, conflicting Android Accessibility services, and one-tap recovery for legacy global XInput disable;
  - Added in-place **Steam error and zero-speed stall diagnostics** across sign-in, library, and downloads (network/VPN TUN routing, auth/Guard, storage permissions, and CDN errors).
- **UI Fixes**: Updated the main header badge to `6.0 Caustic` and separated container launch curtain copy (**Start Desktop**) from game shortcut launches (**Start Window**).
- **APK Slimming & Focused Storefront Scope**: Stripped debug symbols and non-runtime docs from bundled images and drivers, enabled release shrinking, and retired GOG, itch.io, Steam Friends chat (preserving Steam achievement popups and sync), and redundant legacy archives (Proton 9 template, VKD3D 2.8, nGlide) without removing offline core runtimes—shrinking APK size and speeding up first-run unpacking.
- **Unified Settings & Component Center**: Kept the **Labs** shortcut permanently pinned on the Settings hardware card while removing the duplicate hardware info row; unified **Built-in** badges and **In use / Ready** status indicators across all bundled components; moved **Cursor Speed** and **Capture External Pointer** into the Controls tab under **Direct Touch & Pointer**, removed the non-effective global Box64/FEX preset block, redundant **Animated Artwork** switch (now honors Android's Remove Animations setting directly), and obsolete **XServer** section header from Settings, promoted **Expert Mode** to the top of Advanced with clear container/game scope copy, and completed case-insensitive localization for FEXCore/Box64 presets.
- **Steam Language Override, Owned DLCs & LSFG Management**: Added global default and per-game Steam language overrides (with a **Store Default** option, applied to both RealSteam and Goldberg offline launches), selectable installation of owned Steam DLCs, and in-place **Update / Remove** controls for imported `Lossless.dll` shader caches.
- **External Mouse Capture & Edge-Device Resolution Adaptation**: Releases external pointer capture and restores the visible system cursor whenever the in-game sidebar slides open, reliably recapturing on close and focus changes; added `1:1`, `3:2`, `10:9`, `16:10`, `20:9`, and `21:9` resolution presets plus extreme-aspect PiP protection, and refined headers, two-pane breakpoints, dialog height bounds, adaptive density, and sidebar drawer sizing for foldables, square/4:3 handhelds, narrow cover screens, and ultra-wide displays.
- **Engine-Category Fallback, First-Import Guards & Hardware Rules Update**: Added 10 universal engine/category baseline presets (Unity, Godot Vulkan, Godot OpenGL3 Compatibility, Unreal DX11, Modern DX12, RPG Maker MV·MZ / NW.js, Visual Novel, Classic 2D DirectDraw, Legacy OpenGL, and Classic 32-bit DX8/DX9); unlisted games automatically fall back to the matching engine baseline in Presets (with an **Engine** filter pill for manual selection) and receive low-risk first-import defaults without overriding manual user settings or forcing a single Godot render backend; updated hardware rules to Turnip `v27.0.0-R4` / `R4-OneUI` / `Gen8 V41` (retaining R3 fallback compatibility) with unified online refresh for both presets and hardware rules, added RTX 3080 / 4060 / 4070 / 4090, RX 7800 XT, and Intel Arc A770 GPU spoof profiles, and fixed invalid PCI device IDs.
- **WinSxS Side-by-Side Runtimes, .NET Core Guards & Crash Fingerprinting**: Automatically syncs CommonControls v6 and Visual C++ 2005/2008 WinSxS manifests on launch, applies non-overriding `.NET Core / .NET 5+` FEX compatibility defaults, normalizes FEX self-modifying-code flags, and records a normalized last-crash fingerprint in diagnostics snapshots to speed up root-cause triage.
- **Reliable Exit Teardown, Relaunch Fix & Faster Startup**: Isolated guest sessions in a dedicated process group under the subreaper, switched shutdown to strict LIFO teardown (gracefully terminating the Wine tree before releasing audio, native X11, and shared memory), and added a pre-launch orphan sweep so Unity and other titles no longer require force-swiping the app after exiting once; eliminated redundant per-launch audio-library, registry, and DLL-patch disk I/O, raised the default Mesa shader cache limit to `1G`, and added timer-slack alignment plus lightweight TSC scaling for FEX Performance/Extreme presets.
- **Flat Dual-Facet Caustic Icon, High Refresh Rate & First-Launch Animation**: Introduced a minimalist flat Titanium White / Obsidian Black dual-facet Caustic vector icon (with Android adaptive icon, Android 13+ monochrome themed icon, and notification mark support); automatically requests native high refresh rates (90/120/144Hz) across main and secondary UI screens, upgraded tactile press physics, sliding capsules, hierarchical detail transitions, sidebar switching, and expandable panels with critically-damped springs (honoring Android's Remove Animations setting), and updated the first-launch initialization screen with a synchronized vector dual-facet convergence animation and monochrome progress ring.
- **All Latest 5.0 Features Included**: Bundled official PPA ARMv8.0-A **FEXCore 2612** (with automatic `2611` migration), 187 hardware-adaptive game presets with one-tap component install, v4 dual-thumb controls with editable touch zones, hardened Steam CDN downloads, default start page, and sidebar Graphics/ReShade/LSFG polish.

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
