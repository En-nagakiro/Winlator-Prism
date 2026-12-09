package com.winlator.cmod.core;

import java.util.Locale;
import java.util.regex.Pattern;

public final class GpuFamilyClassifier {
    private static final Pattern ADRENO_8XX_REGEX =
            Pattern.compile("(?<![0-9])(?:85\\d|84\\d|83\\d|829|825|810|812)(?![0-9])");
    private static final Pattern DEFAULT_SYSMEM_REGEX =
            Pattern.compile("(?<![0-9])(?:83\\d|829|810|812|710|720|722)(?![0-9])");
    private static final Pattern PROPRIETARY_QCOM_REGEX =
            Pattern.compile("(?<![0-9])v?8\\d{2}\\.\\d+", Pattern.CASE_INSENSITIVE);

    private GpuFamilyClassifier() {}

    public static boolean isArmMaliFamily(String renderer) {
        if (renderer == null) return false;
        String lower = renderer.toLowerCase(Locale.ROOT);
        return lower.contains("mali") || lower.contains("immortalis");
    }

    public static boolean isAdreno8xxRenderer(String renderer) {
        if (renderer == null) return false;
        String lower = renderer.toLowerCase(Locale.ROOT);
        return lower.contains("adreno") && ADRENO_8XX_REGEX.matcher(lower).find();
    }

    public static boolean isProprietaryDriverVersion(String version) {
        if (version == null) return false;
        String trimmed = version.trim();
        if (trimmed.isEmpty()) return false;
        if ("System".equalsIgnoreCase(trimmed)) return true;
        String lower = trimmed.toLowerCase(Locale.ROOT);
        return lower.contains("qualcomm") || PROPRIETARY_QCOM_REGEX.matcher(trimmed).find();
    }

    public static boolean defaultNeedsTurnipSysmem(String renderer) {
        if (renderer == null) return false;
        String lower = renderer.toLowerCase(Locale.ROOT);
        return lower.contains("adreno") && DEFAULT_SYSMEM_REGEX.matcher(lower).find();
    }
}
