package com.winlator.cmod.steam

import android.content.Context
import android.graphics.drawable.Drawable
import com.bumptech.glide.Glide
import com.bumptech.glide.RequestBuilder
import com.winlator.cmod.R

data class SteamStoreAssets(
    val libraryCapsule2x: String? = null,
    val libraryCapsule: String? = null,
    val heroCapsule2x: String? = null,
    val heroCapsule: String? = null,
    val libraryHero2x: String? = null,
    val libraryHero: String? = null,
    val rawPageBackground: String? = null,
    val mainCapsule2x: String? = null,
    val mainCapsule: String? = null,
    val header2x: String? = null,
    val header: String? = null
)

object SteamArtwork {
    private val STEAM_ASSET_URL_REGEX = Regex(
        """https://(?:shared(?:\.fastly|\.akamai)?|cdn\.(?:cloudflare|akamai))\.steamstatic\.com/(?:store_item_assets/)?steam/apps/(\d+)/([^?]+)(?:\?.*)?$"""
    )

    private val STORE_ITEM_HOSTS_UNHASHED = listOf(
        "https://shared.fastly.steamstatic.com",
        "https://shared.steamstatic.com"
    )

    private val STORE_ITEM_HOSTS_HASHED = listOf(
        "https://shared.fastly.steamstatic.com",
        "https://shared.steamstatic.com",
        "https://shared.akamai.steamstatic.com"
    )

    private val LEGACY_CDN_HOSTS = listOf(
        "https://cdn.cloudflare.steamstatic.com",
        "https://cdn.akamai.steamstatic.com"
    )

    /**
     * Official Steam portrait (2:3 vertical cover) asset priority chain:
     * 1. Dynamic/hashed library_capsule_2x -> library_600x900_2x.jpg (600x900)
     * 2. Dynamic/hashed library_capsule -> library_600x900.jpg (300x450)
     * 3. Dynamic hero_capsule_2x / hero_capsule (official vertical store capsule)
     * 4. Official store main capsule (capsule_616x353.jpg) -> header.jpg
     */
    fun portraitAssetPaths(assets: SteamStoreAssets? = null): List<String> = buildList {
        addIfValid(assets?.libraryCapsule2x)
        add("library_600x900_2x.jpg")
        addIfValid(assets?.libraryCapsule)
        add("library_600x900.jpg")
        addIfValid(assets?.heroCapsule2x)
        addIfValid(assets?.heroCapsule)
        addIfValid(assets?.mainCapsule2x)
        addIfValid(assets?.mainCapsule)
        add("capsule_616x353.jpg")
        addIfValid(assets?.header2x)
        addIfValid(assets?.header)
        add("header.jpg")
    }.distinct()

    /**
     * Official Steam landscape (wide hero backdrop) asset priority chain:
     * 1. Dynamic/hashed library_hero_2x -> library_hero_2x.jpg (3840x1240)
     * 2. Dynamic/hashed library_hero -> library_hero.jpg (1920x620)
     * 3. Dynamic raw_page_background -> page_bg_raw.jpg (official store page backdrop)
     * 4. Official store main capsule (capsule_616x353.jpg) -> header.jpg
     */
    fun landscapeAssetPaths(assets: SteamStoreAssets? = null): List<String> = buildList {
        addIfValid(assets?.libraryHero2x)
        add("library_hero_2x.jpg")
        addIfValid(assets?.libraryHero)
        add("library_hero.jpg")
        addIfValid(assets?.rawPageBackground)
        add("page_bg_raw.jpg")
        addIfValid(assets?.mainCapsule2x)
        addIfValid(assets?.mainCapsule)
        add("capsule_616x353.jpg")
        addIfValid(assets?.header2x)
        addIfValid(assets?.header)
        add("header.jpg")
    }.distinct()

    fun cdnUrlsForAsset(appId: Int, relativePath: String): List<String> {
        val clean = relativePath.trim().trimStart('/')
        if (appId <= 0 || clean.isEmpty()) return emptyList()
        if (clean.startsWith("https://") || clean.startsWith("http://")) return listOf(clean)
        val isHashedPath = clean.contains('/')
        return buildList {
            val storeHosts = if (isHashedPath) STORE_ITEM_HOSTS_HASHED else STORE_ITEM_HOSTS_UNHASHED
            for (host in storeHosts) {
                add("$host/store_item_assets/steam/apps/$appId/$clean")
            }
            if (!isHashedPath) {
                for (host in LEGACY_CDN_HOSTS) {
                    add("$host/steam/apps/$appId/$clean")
                }
            }
        }.distinct()
    }

    fun portraitUrls(appId: Int, assets: SteamStoreAssets? = null): List<String> =
        portraitAssetPaths(assets).flatMap { cdnUrlsForAsset(appId, it) }.distinct()

    fun landscapeUrls(appId: Int, assets: SteamStoreAssets? = null): List<String> =
        landscapeAssetPaths(assets).flatMap { cdnUrlsForAsset(appId, it) }.distinct()

    fun urls(url: String): List<String> {
        val match = STEAM_ASSET_URL_REGEX.matchEntire(url) ?: return listOf(url)
        val appId = match.groupValues[1].toIntOrNull() ?: return listOf(url)
        val image = match.groupValues[2].trim().trimStart('/')
        val lower = image.lowercase()
        val expanded = when {
            lower.endsWith("library_600x900_2x.jpg") || lower.endsWith("library_600x900.jpg") ||
                lower.endsWith("library_capsule_2x.jpg") || lower.endsWith("library_capsule.jpg") ->
                portraitUrls(appId)
            lower.endsWith("library_hero_2x.jpg") || lower.endsWith("library_hero.jpg") ->
                landscapeUrls(appId)
            else ->
                cdnUrlsForAsset(appId, image) + cdnUrlsForAsset(appId, "header.jpg")
        }
        return (listOf(url) + expanded).distinct()
    }

    fun request(context: Context, url: String): RequestBuilder<Drawable> {
        val glide = Glide.with(context)
        val match = STEAM_ASSET_URL_REGEX.matchEntire(url)
        val candidates = if (match != null) {
            val appId = match.groupValues[1].toIntOrNull()
            val image = match.groupValues[2].trim().trimStart('/')
            if (appId != null && appId > 0) {
                val primary = cdnUrlsForAsset(appId, image)
                val fallback = if (image.equals("header.jpg", ignoreCase = true)) {
                    emptyList()
                } else {
                    listOf(
                        "https://shared.fastly.steamstatic.com/store_item_assets/steam/apps/$appId/header.jpg",
                        "https://cdn.akamai.steamstatic.com/steam/apps/$appId/header.jpg"
                    )
                }
                (primary + fallback).distinct()
            } else {
                listOf(url)
            }
        } else {
            listOf(url)
        }
        return candidates.asReversed().fold<String, RequestBuilder<Drawable>?>(null) { fallback, candidate ->
            glide.load(candidate).let { if (fallback == null) it.error(R.drawable.ic_steam) else it.error(fallback) }
        }!!
    }

    private fun MutableList<String>.addIfValid(path: String?) {
        val clean = path?.trim()?.trimStart('/')
        if (!clean.isNullOrEmpty()) add(clean)
    }
}
