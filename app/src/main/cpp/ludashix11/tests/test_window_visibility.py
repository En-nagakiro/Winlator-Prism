#!/usr/bin/env python3
from pathlib import Path
import subprocess
import tempfile


def body(source, marker):
    start = source.index('{', source.index(marker))
    depth, end = 1, start + 1
    while depth:
        depth += (source[end] == '{') - (source[end] == '}')
        end += 1
    return source[start:end]


source = (Path(__file__).resolve().parents[1] / 'src/native_screen.cpp').read_text()
harness = r'''
#include <algorithm>
#include <cassert>
#include <cstdint>
#include <ranges>
#include <string>
#include <string_view>
#include <unordered_map>
#include <vector>

using u32 = uint32_t;
using u64 = uint64_t;
enum class ObjectKind { WindowNode };
struct Property {
    int format{8};
    std::vector<uint8_t> data;
    const std::vector<uint8_t>& GetData() const { return data; }
};
struct WindowNode {
    u32 id{};
    bool mapped{true};
    std::unordered_map<u32, Property> props;
    ObjectKind GetType() const { return ObjectKind::WindowNode; }
    template <typename T> T* As() { return this; }
    bool IsAllAncestorsMapped() const { return mapped; }
    Property* GetProperty(u32 atom) {
        auto it = props.find(atom);
        return it == props.end() ? nullptr : &it->second;
    }
};
struct AtomTable {
    std::unordered_map<std::string, int> byName{
        {"WM_CLASS", 67},
        {"_MESA_DRV_ENGINE_NAME", 201},
        {"_MESA_DRV_GPU_NAME", 202},
        {"OTHER_ATOM", 300},
    };
    int Find(const std::string& name) const {
        auto it = byName.find(name);
        return it == byName.end() ? -1 : it->second;
    }
    std::string Name(u32 atom) const {
        for (const auto& [k, v] : byName) if (u32(v) == atom) return k;
        return "";
    }
};
struct DisplayServerStub {
    AtomTable atoms;
    std::unordered_map<u32, WindowNode*> resources;
    const AtomTable& Atoms() const { return atoms; }
    WindowNode* GetResource(u32 id) {
        auto it = resources.find(id);
        return it == resources.end() ? nullptr : it->second;
    }
};
struct NativeScreen {
    DisplayServerStub server;
    std::vector<std::string> unviewableWMClasses;
    bool hudEnabled{true};
    u32 hudWindow{};
    u64 hudFrames{};
    int invalidates{};
    void PostInvalidate() { ++invalidates; }
    void WindowPropertyChanged(WindowNode* window, u32 atom);
    bool IsWindowFiltered(WindowNode* w) const;
};
'''
harness += 'void NativeScreen::WindowPropertyChanged(WindowNode* window, u32 atom) ' + body(source, 'void NativeScreen::WindowPropertyChanged(') + '\n'
harness += 'bool NativeScreen::IsWindowFiltered(WindowNode* w) const ' + body(source, 'bool NativeScreen::IsWindowFiltered(') + '\n'
harness += r'''
static Property makeProp(std::string_view s, int fmt = 8) {
    Property p; p.format = fmt;
    p.data.assign(s.begin(), s.end());
    return p;
}
int main() {
    NativeScreen screen;
    WindowNode w1{7, true, {}};
    WindowNode w2{8, true, {}};
    screen.server.resources[7] = &w1;
    screen.server.resources[8] = &w2;

    // Empty filter list filters nothing.
    w1.props[67] = makeProp("explorer.exe");
    assert(!screen.IsWindowFiltered(&w1));

    // Late WM_CLASS updates trigger invalidate and match unviewable classes.
    screen.unviewableWMClasses = {"explorer.exe", "wineboot.exe"};
    assert(screen.IsWindowFiltered(&w1));
    screen.WindowPropertyChanged(&w1, 67);
    assert(screen.invalidates == 1);

    w1.props[67] = makeProp("game.exe");
    assert(!screen.IsWindowFiltered(&w1));
    screen.WindowPropertyChanged(&w1, 67);
    assert(screen.invalidates == 2);

    // Non-8-bit or empty WM_CLASS remains safe and unfiltered.
    w1.props[67] = makeProp("explorer.exe", 32);
    assert(!screen.IsWindowFiltered(&w1));
    w1.props[67] = makeProp("");
    assert(!screen.IsWindowFiltered(&w1));

    // Unrelated atom does not invalidate or bind HUD; null window is safe.
    screen.WindowPropertyChanged(&w1, 300);
    screen.WindowPropertyChanged(nullptr, 201);
    assert(screen.invalidates == 2 && screen.hudWindow == 0);

    // _MESA_DRV_ENGINE_NAME binds HUD to w1 and resists stealing while w1 stays mapped.
    w1.props[201] = makeProp("DXVK");
    screen.WindowPropertyChanged(&w1, 201);
    assert(screen.hudWindow == 7);
    w2.props[201] = makeProp("OpenGL");
    screen.WindowPropertyChanged(&w2, 201);
    assert(screen.hudWindow == 7);
    w1.mapped = false;
    screen.WindowPropertyChanged(&w2, 201);
    assert(screen.hudWindow == 8);
}
'''
with tempfile.TemporaryDirectory() as directory:
    cpp = Path(directory) / 'visibility.cpp'
    binary = Path(directory) / 'visibility'
    cpp.write_text(harness)
    subprocess.run(['c++', '-std=c++20', str(cpp), '-o', str(binary)], check=True)
    subprocess.run([str(binary)], check=True)
print('PASS: NativeScreen WM_CLASS filtering, late property invalidation, and HUD window binding')
