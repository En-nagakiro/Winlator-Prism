#pragma once
#include "native_magnifier.h"

namespace ludashi::x11 {
struct NativeBackendGeometry {
    float sx{}, sy{}, ox{}, oy{};
    int left{}, top{}, right{}, bottom{};
    bool operator==(const NativeBackendGeometry&) const = default;
    void Update(int outerW, int outerH, int innerW, int innerH, bool stretch, float zoom, int cursorX,
                int cursorY, NativeMagnifierPan &pan, bool imeOffsetY = false) {
        const float fit = std::min(float(outerW) / innerW, float(outerH) / innerH);
        const float baseX = stretch ? float(outerW) / innerW : fit;
        const float baseY = stretch ? float(outerH) / innerH : fit;
        left = stretch ? 0 : int((outerW - innerW * fit) * .5f);
        top = stretch ? 0 : int((outerH - innerH * fit) * .5f);
        right = stretch ? outerW : outerW - left;
        bottom = stretch ? outerH : outerH - top;
        pan.Update(cursorX, cursorY, innerW, innerH, zoom);
        sx = baseX * zoom;
        sy = baseY * zoom;
        ox = left - pan.x * baseX;
        float imeShiftY = 0.f;
        if (imeOffsetY && zoom <= 1.f && !stretch) {
            const float halfH = innerH * .5f;
            imeShiftY = std::clamp(float(cursorY) - halfH * .5f, 0.f, halfH) * baseY;
        }
        oy = top - pan.y * baseY - imeShiftY;
        if (imeShiftY > 0.f) top = std::max(0, top - int(std::ceil(imeShiftY)));
    }
};
} // namespace ludashi::x11
