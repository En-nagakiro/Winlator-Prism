package com.winlator.cmod.epic

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.Base64

class EpicApiException(message: String, val status: Int = 0, val responseBody: String = "") : Exception(message)
class EpicUnauthorizedException(message: String = "Epic login expired") : Exception(message)

data class EpicAsset(
    val appName: String,
    val namespace: String,
    val catalogItemId: String,
    val buildVersion: String,
    val labelName: String = "Live"
)

data class EpicManifestSource(
    val manifestUrls: List<String>,
    val baseUrls: List<String>,
    val manifestHash: String
)

data class EpicImage(val type: String, val url: String, val width: Int = 0, val height: Int = 0)

data class EpicGame(
    val appName: String,
    val title: String,
    val namespace: String,
    val catalogItemId: String,
    val buildVersion: String = "",
    val developer: String = "",
    val images: List<EpicImage> = emptyList(),
    val requiresOwnershipToken: Boolean = false,
    val metadataSynced: Boolean = false
) {
    fun toJson(): JSONObject = JSONObject()
        .put("appName", appName)
        .put("title", title)
        .put("namespace", namespace)
        .put("catalogItemId", catalogItemId)
        .put("buildVersion", buildVersion)
        .put("developer", developer)
        .put("requiresOwnershipToken", requiresOwnershipToken)
        .put("metadataSynced", metadataSynced)
        .put("images", JSONArray().apply {
            images.forEach { image ->
                put(JSONObject().put("type", image.type).put("url", image.url)
                    .put("width", image.width).put("height", image.height))
            }
        })

    companion object {
        fun fromJson(json: JSONObject): EpicGame? {
            val appName = json.optString("appName").trim()
            if (appName.isEmpty()) return null
            val images = json.optJSONArray("images")
            val list = (0 until (images?.length() ?: 0)).mapNotNull { index ->
                val image = images?.optJSONObject(index) ?: return@mapNotNull null
                val url = image.optString("url")
                if (url.isBlank()) null else EpicImage(
                    image.optString("type"), url, image.optInt("width"), image.optInt("height")
                )
            }
            return EpicGame(
                appName = appName,
                title = json.optString("title").ifBlank { appName },
                namespace = json.optString("namespace"),
                catalogItemId = json.optString("catalogItemId"),
                buildVersion = json.optString("buildVersion"),
                developer = json.optString("developer"),
                images = list,
                requiresOwnershipToken = json.optBoolean("requiresOwnershipToken", false),
                metadataSynced = json.optBoolean("metadataSynced", false)
            )
        }
    }
}

/**
 * Minimal Epic Games Launcher web API client (the same public endpoints used by Legendary/Heroic).
 * Epic does not publish an official store API, so these endpoints may change without notice.
 */
object EpicApi {
    private const val CLIENT_ID = "34a02cf8f4414e29b15921876da36f9a"
    private const val CLIENT_SECRET = "daafbccc737745039dffe53d94fc76cf"
    private const val OAUTH_HOST = "account-public-service-prod03.ol.epicgames.com"
    private const val LAUNCHER_HOST = "launcher-public-service-prod06.ol.epicgames.com"
    private const val CATALOG_HOST = "catalog-public-service-prod06.ol.epicgames.com"
    private const val LIBRARY_HOST = "library-service.live.use1a.on.epicgames.com"
    private const val ECOMMERCE_HOST = "ecommerceintegration-public-service-ecomprod02.ol.epicgames.com"
    private const val REDIRECT_URL = "https://www.epicgames.com/id/api/redirect?clientId=$CLIENT_ID&responseType=code"
    const val USER_AGENT = "EpicGamesLauncher/15.18.2-29993784+++Portal+Release-Live"

    fun loginUrl(): String =
        "https://www.epicgames.com/id/login?redirectUrl=" + URLEncoder.encode(REDIRECT_URL, "UTF-8")

    fun authRedirectUrl(): String = REDIRECT_URL

    /** Extracts the authorization code from Epic's redirect JSON, a pasted URL, or a raw code. */
    fun parseAuthorizationCode(raw: String): String? {
        val text = raw.trim()
        if (text.isEmpty()) return null
        runCatching {
            if (text.startsWith("{")) {
                val json = JSONObject(text)
                json.optString("authorizationCode").takeIf { it.isNotBlank() }?.let { return it }
                json.optString("code").takeIf { it.isNotBlank() }?.let { return it }
            }
        }
        Regex("\"authorizationCode\"\\s*:\\s*\"([^\"]+)\"").find(text)?.groupValues?.getOrNull(1)
            ?.takeIf { it.isNotBlank() }?.let { return it }
        runCatching {
            val uri = android.net.Uri.parse(text)
            uri.getQueryParameter("authorizationCode")?.takeIf { it.isNotBlank() }?.let { return it }
            uri.getQueryParameter("code")?.takeIf { it.isNotBlank() }?.let { return it }
        }
        return text.takeIf { candidate -> candidate.length >= 16 && candidate.none { ch -> ch in " \n\r{}" } }
    }

    /** Web-login authorization code exchange (the code pasted from Epic's redirect page). */
    fun authorizationCode(code: String): EpicToken {
        val body = "grant_type=authorization_code&code=${encode(code)}&token_type=eg1"
        return tokenRequest(body)
    }

    /** One-time exchange code grant used by games launched through the Epic Launcher. */
    fun exchangeCode(exchangeCode: String): EpicToken {
        val body = "grant_type=exchange_code&exchange_code=${encode(exchangeCode)}&token_type=eg1"
        return tokenRequest(body)
    }

    /** Exchanges the current launcher session for a short-lived, single-use launch code. */
    fun exchangeLaunchCode(context: Context): String {
        val response = authorizedRequest(
            context,
            "https://$OAUTH_HOST/account/api/oauth/exchange"
        )
        val code = runCatching { JSONObject(response.text).optString("code") }.getOrDefault("")
        if (code.isBlank()) throw EpicApiException("Epic returned an empty exchange code", response.status, response.text)
        return code
    }

    /** Requests the raw ownership verification token (.ovt) required by a few DRM-protected titles. */
    fun fetchOwnershipToken(context: Context, namespace: String, catalogItemId: String): ByteArray {
        val token = validToken(context)
        if (token.accountId.isBlank()) throw EpicApiException("Epic account id is unavailable")
        val url = "https://$ECOMMERCE_HOST/ecommerceintegration/api/public/platforms/EPIC" +
            "/identities/${encodePath(token.accountId)}/ownershipToken"
        val body = "nsCatalogItemId=${encode("$namespace:$catalogItemId")}"
        val response = authorizedRequest(
            context,
            url,
            method = "POST",
            body = body.toByteArray(Charsets.UTF_8),
            contentType = "application/x-www-form-urlencoded"
        )
        if (response.bytes.isEmpty()) throw EpicApiException("Epic returned an empty ownership token")
        return response.bytes
    }

    fun catalogRequiresOwnershipToken(catalog: JSONObject?): Boolean {
        if (catalog == null) return false
        fun truthy(value: Any?): Boolean = when (value) {
            is Boolean -> value
            is Number -> value.toInt() != 0
            is String -> value.trim().equals("true", true) || value.trim() == "1"
            is JSONObject -> truthy(value.opt("value")) || truthy(value.opt("valueAsString"))
            else -> false
        }
        val custom = catalog.optJSONObject("customAttributes")
        if (custom != null) {
            val keys = custom.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val normalized = key.replace("_", "").replace("-", "").lowercase()
                if (normalized == "ownershiptoken" ||
                    normalized == "requiresownershiptoken" ||
                    normalized == "requiresownership"
                ) {
                    if (truthy(custom.opt(key))) return true
                }
            }
        }
        val keys = catalog.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val normalized = key.replace("_", "").replace("-", "").lowercase()
            if (normalized == "requiresownershiptoken" || normalized == "requiresownership") {
                if (truthy(catalog.opt(key))) return true
            }
        }
        return false
    }

    fun refresh(refreshToken: String): EpicToken {
        val body = "grant_type=refresh_token&refresh_token=${encode(refreshToken)}&token_type=eg1"
        return tokenRequest(body)
    }

    private fun tokenRequest(form: String): EpicToken {
        val basic = Base64.getEncoder().encodeToString("$CLIENT_ID:$CLIENT_SECRET".toByteArray(Charsets.UTF_8))
        val response = request(
            "https://$OAUTH_HOST/account/api/oauth/token",
            method = "POST",
            headers = mapOf(
                "Authorization" to "Basic $basic",
                "Content-Type" to "application/x-www-form-urlencoded"
            ),
            body = form.toByteArray(Charsets.UTF_8)
        )
        if (response.status !in 200..299) {
            val message = runCatching { JSONObject(response.text).optString("errorMessage") }.getOrNull()
            throw EpicApiException(
                message?.takeIf { it.isNotBlank() } ?: "Epic sign-in failed (HTTP ${response.status})",
                response.status, response.text
            )
        }
        val json = JSONObject(response.text)
        val access = json.optString("access_token")
        val refresh = json.optString("refresh_token")
        if (access.isBlank() || refresh.isBlank()) {
            throw EpicApiException("Epic returned incomplete sign-in details", response.status, response.text)
        }
        val expiresIn = json.optLong("expires_in", 3600L).coerceAtLeast(60L)
        val expiresAt = json.optString("expires_at").takeIf { it.isNotBlank() }?.let(::parseEpicTime)
            ?: (System.currentTimeMillis() + expiresIn * 1000L)
        return EpicToken(
            accessToken = access,
            refreshToken = refresh,
            expiresAt = expiresAt,
            accountId = json.optString("account_id"),
            displayName = json.optString("displayName")
        )
    }

    private fun parseEpicTime(value: String): Long? = runCatching {
        val normalized = value.substringBefore('.').replace("Z", "").replace("T", " ")
        val format = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.US)
        format.timeZone = java.util.TimeZone.getTimeZone("UTC")
        format.parse(normalized)?.time
    }.getOrNull()

    @Synchronized
    fun validToken(context: Context, forceRefresh: Boolean = false): EpicToken {
        var saved = EpicCredentials.load(context) ?: throw EpicUnauthorizedException("Sign in to Epic Games first")
        var needsRefresh = forceRefresh
        while (true) {
            if (!needsRefresh && saved.expiresAt - System.currentTimeMillis() > 60_000L) return saved
            try {
                val renewed = refresh(saved.refreshToken)
                val merged = renewed.copy(
                    accountId = renewed.accountId.ifBlank { saved.accountId },
                    displayName = renewed.displayName.ifBlank { saved.displayName }
                )
                EpicCredentials.save(context, merged)
                return merged
            } catch (error: Exception) {
                if (error is EpicApiException && (error.status == 400 || error.status == 401)) {
                    // Only this session is invalid; keep other saved accounts available.
                    EpicCredentials.remove(context, saved)
                    val next = EpicCredentials.load(context)
                    if (next != null) {
                        saved = next
                        needsRefresh = false
                        continue
                    }
                    throw EpicUnauthorizedException("Epic login expired. Please sign in again.")
                }
                throw error
            }
        }
    }

    fun fetchGameAssets(context: Context): List<EpicAsset> {
        val response = authorizedRequest(context, "https://$LAUNCHER_HOST/launcher/api/public/assets/Windows?label=Live")
        val array = JSONArray(response.text)
        return (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            val appName = item.optString("appName").trim()
            if (appName.isEmpty()) return@mapNotNull null
            EpicAsset(
                appName = appName,
                namespace = item.optString("namespace"),
                catalogItemId = item.optString("catalogItemId"),
                buildVersion = item.optString("buildVersion"),
                labelName = item.optString("labelName").ifBlank { "Live" }
            )
        }
    }

    fun fetchLibraryItems(context: Context): List<JSONObject> {
        val records = mutableListOf<JSONObject>()
        var cursor: String? = null
        var guard = 0
        do {
            val url = StringBuilder("https://$LIBRARY_HOST/library/api/public/items?includeMetadata=true")
            if (!cursor.isNullOrBlank()) url.append("&cursor=").append(encode(cursor))
            val response = authorizedRequest(context, url.toString())
            val json = JSONObject(response.text)
            val page = json.optJSONArray("records") ?: JSONArray()
            for (index in 0 until page.length()) page.optJSONObject(index)?.let(records::add)
            cursor = json.optJSONObject("responseMetadata")?.optString("nextCursor")?.takeIf { it.isNotBlank() }
        } while (cursor != null && ++guard < 50)
        return records
    }

    fun fetchCatalogInfo(context: Context, namespace: String, catalogItemId: String): JSONObject? {
        if (namespace.isBlank() || catalogItemId.isBlank()) return null
        val url = "https://$CATALOG_HOST/catalog/api/shared/namespace/${encodePath(namespace)}/bulk/items" +
            "?id=${encode(catalogItemId)}&includeDLCDetails=true&includeMainGameDetails=true&country=US&locale=en"
        val response = authorizedRequest(context, url)
        return runCatching { JSONObject(response.text).optJSONObject(catalogItemId) }.getOrNull()
    }

    fun fetchManifestSource(context: Context, namespace: String, catalogItemId: String, appName: String): EpicManifestSource {
        val url = "https://$LAUNCHER_HOST/launcher/api/public/assets/v2/platform/Windows" +
            "/namespace/${encodePath(namespace)}/catalogItem/${encodePath(catalogItemId)}/app/${encodePath(appName)}/label/Live"
        val response = authorizedRequest(context, url)
        val elements = JSONObject(response.text).optJSONArray("elements")
            ?: throw EpicApiException("Epic manifest response has no elements")
        val element = elements.optJSONObject(0) ?: throw EpicApiException("Epic manifest response is empty")
        val manifestHash = element.optString("hash")
        val manifestUrls = mutableListOf<String>()
        val baseUrls = linkedSetOf<String>()
        val manifests = element.optJSONArray("manifests") ?: JSONArray()
        for (index in 0 until manifests.length()) {
            val manifest = manifests.optJSONObject(index) ?: continue
            val uri = manifest.optString("uri")
            if (uri.isBlank() || !uri.startsWith("https://")) continue
            val base = uri.substringBeforeLast('/', "")
            if (base.isNotBlank()) baseUrls.add(base)
            val params = manifest.optJSONArray("queryParams")
            val query = if (params != null && params.length() > 0) {
                (0 until params.length()).mapNotNull { i ->
                    val p = params.optJSONObject(i) ?: return@mapNotNull null
                    "${p.optString("name")}=${p.optString("value")}"
                }.joinToString("&")
            } else ""
            manifestUrls.add(if (query.isBlank()) uri else "$uri?$query")
        }
        if (manifestUrls.isEmpty() || baseUrls.isEmpty()) throw EpicApiException("Epic returned no CDN manifest URLs")
        return EpicManifestSource(manifestUrls, baseUrls.toList(), manifestHash)
    }

    fun downloadManifest(source: EpicManifestSource): ByteArray {
        var lastError = "No manifest URL available"
        for (url in source.manifestUrls) {
            val response = try {
                request(url)
            } catch (error: Exception) {
                lastError = error.message ?: "Manifest request failed"
                continue
            }
            if (response.status != 200) {
                lastError = "HTTP ${response.status}"
                continue
            }
            val bytes = response.bytes
            if (source.manifestHash.isNotBlank() && sha1Hex(bytes) != source.manifestHash.lowercase()) {
                lastError = "Manifest SHA1 mismatch"
                continue
            }
            return bytes
        }
        throw EpicApiException("Unable to download Epic manifest: $lastError")
    }

    private data class HttpResult(val status: Int, val bytes: ByteArray) {
        val text: String get() = String(bytes, Charsets.UTF_8)
    }

    private fun authorizedRequest(
        context: Context,
        url: String,
        method: String = "GET",
        body: ByteArray? = null,
        contentType: String? = null
    ): HttpResult {
        var token = validToken(context)
        var authRetried = false
        var attempt = 0
        while (true) {
            val headers = linkedMapOf("Authorization" to "bearer ${token.accessToken}")
            if (contentType != null) headers["Content-Type"] = contentType
            val response = try {
                request(url, method, headers, body)
            } catch (error: java.io.IOException) {
                if (attempt < 2) {
                    Thread.sleep(retryDelayMs(attempt++))
                    continue
                }
                throw EpicApiException(error.message ?: "Epic request failed", 0)
            }
            if (response.status == 401 && !authRetried) {
                authRetried = true
                token = validToken(context, forceRefresh = true)
                continue
            }
            if ((response.status == 429 || response.status in 500..599) && attempt < 3) {
                Thread.sleep(retryDelayMs(attempt++))
                continue
            }
            if (response.status !in 200..299) {
                val message = runCatching {
                    val json = JSONObject(response.text)
                    listOf("errorMessage", "message", "errorCode").firstNotNullOfOrNull { key ->
                        json.optString(key).takeIf { it.isNotBlank() }
                    }
                }.getOrNull() ?: "Epic request failed (HTTP ${response.status})"
                throw EpicApiException(message, response.status, response.text)
            }
            return response
        }
    }

    private fun retryDelayMs(attempt: Int): Long {
        val base = (300L shl attempt.coerceIn(0, 4)).coerceAtMost(5_000L)
        return base + (0..150).random()
    }

    private fun request(
        url: String,
        method: String = "GET",
        headers: Map<String, String> = emptyMap(),
        body: ByteArray? = null
    ): HttpResult {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.requestMethod = method
        connection.connectTimeout = 15_000
        connection.readTimeout = 30_000
        connection.instanceFollowRedirects = true
        connection.setRequestProperty("User-Agent", USER_AGENT)
        connection.setRequestProperty("Accept", "application/json, */*")
        headers.forEach { (key, value) -> connection.setRequestProperty(key, value) }
        if (body != null) {
            connection.doOutput = true
            connection.outputStream.use { it.write(body) }
        }
        return try {
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val bytes = stream?.use { it.readBytes() } ?: ByteArray(0)
            HttpResult(status, bytes)
        } finally {
            connection.disconnect()
        }
    }

    private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")
    private fun encodePath(value: String): String = URLEncoder.encode(value, "UTF-8").replace("+", "%20")

    fun sha1Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-1").digest(bytes).joinToString("") { "%02x".format(it) }
}
