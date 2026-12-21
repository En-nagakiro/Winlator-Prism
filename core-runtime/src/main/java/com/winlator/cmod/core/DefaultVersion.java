package com.winlator.cmod.core;

public abstract class DefaultVersion {
    public static final String BOX64 = "0.4.5";
    public static final String WOWBOX64 = "0.4.2";
    public static final String FEXCORE = "2612.1";
    public static final String WRAPPER = "System";
    public static final String WRAPPER_ADRENO = "turnip27.0.0";
    public static final String DXVK = GpuFamilyClassifier.isArmMaliFamily(GPUInformation.getRenderer(null, null)) ? "1.10.3" : "3.2.1";
    public static final String D8VK = "1.0";
    public static final String VKD3D = "None";

    /** Bundled FEXCore versions retired from the APK; user-installed copies are preserved. */
    public static boolean isRetiredBundledFexCoreVersion(String version) {
        return "2611".equals(version) || "2612".equals(version);
    }
}
