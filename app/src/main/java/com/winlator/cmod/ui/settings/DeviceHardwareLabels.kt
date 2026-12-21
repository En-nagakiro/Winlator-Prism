package com.winlator.cmod.ui.settings

import com.winlator.cmod.R
import java.util.Locale

private val SOC_DISPLAY_NAME_RES: Map<String, Int> = mapOf(
    "SM8950" to R.string.prism_soc_snapdragon_8_elite_gen_6,
    "SM8975" to R.string.prism_soc_snapdragon_8_elite_extreme_gen_6,
    "SM8850" to R.string.prism_soc_snapdragon_8_elite_gen_5,
    "SM8750" to R.string.prism_soc_snapdragon_8_elite,
    "SM8735" to R.string.prism_soc_snapdragon_8s_gen_4,
    "SM8635" to R.string.prism_soc_snapdragon_8s_gen_3,
    "SM8650" to R.string.prism_soc_snapdragon_8_gen_3,
    "SM8550" to R.string.prism_soc_snapdragon_8_gen_2,
    "SM8475" to R.string.prism_soc_snapdragon_8_plus_gen_1,
    "SM8450" to R.string.prism_soc_snapdragon_8_gen_1,
    "SM8350" to R.string.prism_soc_snapdragon_888,
    "SM8250" to R.string.prism_soc_snapdragon_865,
    "SM8150" to R.string.prism_soc_snapdragon_855,
    "SM7675" to R.string.prism_soc_snapdragon_7_plus_gen_3,
    "SM7475" to R.string.prism_soc_snapdragon_7_plus_gen_2,
    "SM7325" to R.string.prism_soc_snapdragon_778g,
    "SM6375" to R.string.prism_soc_snapdragon_695,
    "MT6995" to R.string.prism_soc_dimensity_9600_pro,
    "MT6994" to R.string.prism_soc_dimensity_9600m,
    "MT6993" to R.string.prism_soc_dimensity_9500,
    "MT6991" to R.string.prism_soc_dimensity_9400,
    "MT6989" to R.string.prism_soc_dimensity_9300,
    "MT6985" to R.string.prism_soc_dimensity_9200,
    "MT6983" to R.string.prism_soc_dimensity_9000,
    "S5E9965" to R.string.prism_soc_exynos_2600,
    "TENSOR G6" to R.string.prism_soc_tensor_g6
)

internal fun normalizeSocModel(socModel: String?): String? {
    val cleaned = socModel?.trim()?.uppercase(Locale.ROOT).orEmpty()
    if (cleaned.isEmpty() || cleaned == "UNKNOWN") return null
    if (cleaned.startsWith("TENSOR")) {
        return cleaned.substringBefore('/').trim().replace(Regex("""\s+"""), " ")
    }
    val normalized = cleaned.substringBefore('-').substringBefore(' ').trim()
    if (normalized.isEmpty() || normalized == "UNKNOWN") return null
    return normalized
}

internal fun resolveSocDisplayNameRes(socModel: String?): Int? {
    val normalized = normalizeSocModel(socModel) ?: return null
    return SOC_DISPLAY_NAME_RES[normalized]
}
