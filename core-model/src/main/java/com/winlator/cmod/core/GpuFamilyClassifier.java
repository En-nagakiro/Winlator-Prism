package com.winlator.cmod.core;

import java.util.Locale;

public final class GpuFamilyClassifier {
    private GpuFamilyClassifier() {}

    public static boolean isArmMaliFamily(String renderer) {
        if (renderer == null) return false;
        String lower = renderer.toLowerCase(Locale.ROOT);
        return lower.contains("mali") || lower.contains("immortalis");
    }
}
