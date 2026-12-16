
# Winlator Prism 6.0 (Caustic) OTA Presets & Hardware Rules

Data-only branch hosting online-updatable JSON catalogs for **Winlator Prism 6.0 (Caustic)**:

- presets/prism_game_presets.json — 187 named game presets + 10 universal engine/category baselines (ngineBaselines, including separate Godot Vulkan and Godot OpenGL3 presets)
- presets/prism_hardware_rules.json — Adreno / Xclipse / Mali hardware driver & DXVK/VKD3D rules

Kept separate from prism-5.0 so 5.0 clients (legacy Java X11 / 5.0 preset schema) and 6.0 clients (native X++ single-track / ngineBaselines) stay cleanly isolated.
