#!/usr/bin/env python3
"""Exercise production LSFG Java configuration methods without Android or a GPU."""
from pathlib import Path
import subprocess
import tempfile
import sys


def method(source, signature):
    start = source.index(signature)
    brace = source.index('{', start)
    depth = 1
    end = brace + 1
    while depth:
        depth += (source[end] == '{') - (source[end] == '}')
        end += 1
    return source[start:end]


def main():
    path = (Path(sys.argv[1]) if len(sys.argv) > 1 else
            Path(__file__).resolve().parents[6] /
            'java/com/winlator/cmod/widget/NativeX11View.java')
    source = path.read_text()
    methods = '\n'.join(
        method(source, signature).replace('@Override ', '') for signature in [
            'private void applyVisualOptions(',
            '@Override public synchronized void setFrameGenerationEngine(',
            '@Override public synchronized void setFrameGenerationConfig(',
            '@Override public synchronized boolean setFrameGenerationEnabled(',
            '@Override public synchronized void setFrameGenerationSettings('])
    harness = r'''
import java.io.File;
class LiveEnableTest {
    long handle = 1;
    boolean destroyed;
    int backend = 0; // 0=Vulkan, 1=EGL, 2=DisplayX
    int filterMode, postFXMode, stretchMode;
    float sharpness = .5f;
    boolean frameGenRequested, frameGenEnabled;
    String frameGenCache;
    String frameGenEngine = "lsfg";
    int frameGenMultiplier = 2, frameGenTargetRate = -1, frameGenFlowScale = 70;
    float frameGenRefresh = 60f;
    long visualRevision;
    final Runnable frameGenCheck = () -> {};
    int visualCalls, postedChecks;
    boolean lastNativeFrameGen;
    String lastNativeCache;
    int lastNativeEngine;
    Object getContext() { return this; }
    boolean isVulkanBackend() { return backend == 0; }
    void removeCallbacks(Runnable r) {}
    void post(Runnable r) { ++postedChecks; }
    long nativeVisualOptions(long h, int filter, int postFX, int stretch, float sharp,
            boolean frameGen, String cachePath, int multiplier, int targetRate,
            int flowScale, float refreshRate, int engine) {
        ++visualCalls;
        lastNativeFrameGen = frameGen;
        lastNativeCache = cachePath;
        lastNativeEngine = engine;
        return visualCalls;
    }
    static void check(boolean result, String label) {
        if (!result) throw new AssertionError(label);
    }
''' + methods + r'''
    public static void main(String[] args) throws Exception {
        File cache = File.createTempFile("lsfg-live-enable-", ".cache");
        try {
            LosslessScaling.cache = cache;
            LiveEnableTest view = new LiveEnableTest();
            view.setFrameGenerationConfig(false, null, 2, -1, 70, 120);
            check(LosslessScaling.resolutions == 0, "disabled start must not resolve cache");
            check(!view.lastNativeFrameGen, "disabled start keeps native FG off");
            check(view.setFrameGenerationEnabled(true), "sidebar enable after disabled start");
            check(view.frameGenRequested && view.lastNativeFrameGen && cache.getAbsolutePath().equals(view.lastNativeCache),
                  "resolved cache must reach native visual options");
            check(LosslessScaling.resolutions == 1, "cache must resolve once on first enable");
            check(view.setFrameGenerationEnabled(false), "disable after enable");
            check(!view.frameGenRequested && !view.lastNativeFrameGen, "disable state");
            check(view.setFrameGenerationEnabled(true), "second enable reuses valid path");
            check(LosslessScaling.resolutions == 1, "valid path must not be resolved again");

            view = new LiveEnableTest();
            view.setFrameGenerationConfig(true, cache.getAbsolutePath(), 2, -1, 70, 120);
            check(view.frameGenRequested && view.lastNativeFrameGen, "enabled startup must work");

            view = new LiveEnableTest();
            view.frameGenCache = "/missing-lsfg-cache";
            check(view.setFrameGenerationEnabled(true), "stale cache path must be resolved again");
            check(cache.getAbsolutePath().equals(view.lastNativeCache), "re-resolved cache reaches native");

            view = new LiveEnableTest();
            LosslessScaling.cache = null;
            check(!view.setFrameGenerationEnabled(true), "missing shaders must reject enable");
            check(!view.frameGenRequested && view.visualCalls == 0, "missing cache must not arm native");
            int resolutions = LosslessScaling.resolutions;
            check(view.setFrameGenerationEnabled(false), "disable with missing cache");
            check(LosslessScaling.resolutions == resolutions, "disable must not resolve cache");

            view = new LiveEnableTest();
            view.backend = 1; // EGL
            LosslessScaling.cache = cache;
            check(!view.setFrameGenerationEnabled(true) && !view.frameGenRequested,
                  "non-Vulkan backend must reject FG");

            view = new LiveEnableTest();
            view.handle = 0;
            check(!view.setFrameGenerationEnabled(true) && !view.frameGenRequested,
                  "zero native handle must reject FG");

            view = new LiveEnableTest();
            view.setFrameGenerationEngine("wfg");
            int beforeWfg = LosslessScaling.resolutions;
            view.setFrameGenerationConfig(true, null, 2, -1, 50, 120);
            check(view.frameGenRequested && view.lastNativeFrameGen && view.lastNativeEngine == 1,
                  "WFG startup without DLL");
            check(view.setFrameGenerationEnabled(false), "WFG disable");
            check(view.setFrameGenerationEnabled(true), "WFG reenable without DLL");
            check(LosslessScaling.resolutions == beforeWfg, "WFG must not resolve LSFG cache");
        } finally { cache.delete(); }
        System.out.println("PASS: NativeX11View LSFG/WFG off/on, cache resolution, and backend guards");
    }
}
class LosslessScaling {
    static File cache; static int resolutions;
    static File resolveCacheFile(Object context, boolean preferFp16) {
        ++resolutions; return cache;
    }
}

'''
    with tempfile.TemporaryDirectory() as directory:
        java=Path(directory)/'LiveEnableTest.java'
        java.write_text(harness)
        # Java 11+ source-file mode also works when javac is not on PATH.
        subprocess.run(['java',str(java)],check=True,timeout=60)

if __name__=='__main__':
    main()
