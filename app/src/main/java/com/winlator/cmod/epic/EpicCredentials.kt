package com.winlator.cmod.epic

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Epic OAuth tokens stay in private storage encrypted with an Android Keystore key. */
object EpicCredentials {
    private const val ALIAS = "prism-epic"
    private const val FILE = "epic-login"

    private data class Store(
        var activeAccountId: String = "",
        val sessions: MutableList<EpicToken> = mutableListOf()
    )

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance("AES", "AndroidKeyStore").apply {
            init(
                KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .build()
            )
        }.generateKey()
    }

    private fun accountKey(token: EpicToken): String =
        token.accountId.ifBlank { token.refreshToken }

    private fun tokenToJson(token: EpicToken): JSONObject = JSONObject()
        .put("accessToken", token.accessToken)
        .put("refreshToken", token.refreshToken)
        .put("expiresAt", token.expiresAt)
        .put("accountId", token.accountId)
        .put("displayName", token.displayName)

    private fun tokenFromJson(json: JSONObject): EpicToken? {
        val token = EpicToken(
            accessToken = json.optString("accessToken"),
            refreshToken = json.optString("refreshToken"),
            expiresAt = json.optLong("expiresAt"),
            accountId = json.optString("accountId"),
            displayName = json.optString("displayName")
        )
        return token.takeIf { it.accessToken.isNotBlank() && it.refreshToken.isNotBlank() }
    }

    private fun readStore(context: Context): Store? = runCatching {
        val bytes = File(context.noBackupFilesDir, FILE).readBytes()
        check(bytes.size > 12) { "Empty Epic login" }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes.copyOfRange(0, 12)))
        }
        val json = JSONObject(String(cipher.doFinal(bytes.copyOfRange(12, bytes.size)), Charsets.UTF_8))
        val store = Store()
        val sessions = json.optJSONArray("sessions")
        if (sessions != null) {
            for (index in 0 until sessions.length()) {
                sessions.optJSONObject(index)?.let(::tokenFromJson)?.let(store.sessions::add)
            }
            store.activeAccountId = json.optString("activeAccountId")
        } else {
            // Migration path for the original single-account token file.
            tokenFromJson(json)?.let {
                store.sessions.add(it)
                store.activeAccountId = accountKey(it)
            }
        }
        store
    }.getOrNull()

    private fun writeStore(context: Context, store: Store) {
        if (store.sessions.isEmpty()) {
            File(context.noBackupFilesDir, FILE).delete()
            return
        }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
        val json = JSONObject()
            .put("version", 2)
            .put("activeAccountId", store.activeAccountId)
            .put("sessions", JSONArray().apply {
                store.sessions.forEach { put(tokenToJson(it)) }
            })
        val bytes = json.toString().toByteArray(Charsets.UTF_8)
        val file = File(context.noBackupFilesDir, FILE)
        val temp = File(context.noBackupFilesDir, "$FILE.tmp")
        temp.writeBytes(cipher.iv + cipher.doFinal(bytes))
        check(temp.renameTo(file)) { "Could not save Epic login" }
    }

    fun save(context: Context, token: EpicToken) {
        val store = readStore(context) ?: Store()
        val key = accountKey(token)
        store.sessions.removeAll { accountKey(it) == key }
        store.sessions.add(0, token)
        store.activeAccountId = key
        writeStore(context, store)
    }

    fun load(context: Context): EpicToken? {
        val store = readStore(context) ?: return null
        if (store.sessions.isEmpty()) return null
        return store.sessions.firstOrNull { accountKey(it) == store.activeAccountId }
            ?: store.sessions.firstOrNull()
    }

    fun loadAll(context: Context): List<EpicToken> =
        readStore(context)?.sessions?.toList().orEmpty()

    fun accounts(context: Context): List<EpicAccount> =
        loadAll(context).map {
            EpicAccount(it.stableKey, it.accountId, it.displayName.ifBlank { it.accountId })
        }.distinctBy { it.key }

    fun select(context: Context, accountId: String): EpicToken? {
        val store = readStore(context) ?: return null
        val selected = store.sessions.firstOrNull {
            accountKey(it) == accountId || it.accountId == accountId || it.displayName == accountId
        } ?: return null
        store.activeAccountId = accountKey(selected)
        writeStore(context, store)
        return selected
    }

    fun remove(context: Context, token: EpicToken) {
        val store = readStore(context) ?: return
        val key = accountKey(token)
        val before = store.sessions.size
        store.sessions.removeAll { accountKey(it) == key }
        if (store.sessions.size != before && store.activeAccountId == key) {
            store.activeAccountId = store.sessions.firstOrNull()?.let(::accountKey).orEmpty()
        }
        writeStore(context, store)
    }

    fun remove(context: Context, accountId: String) {
        val store = readStore(context) ?: return
        store.sessions.firstOrNull { accountKey(it) == accountId || it.accountId == accountId }?.let {
            remove(context, it)
        }
    }

    fun clear(context: Context) {
        File(context.noBackupFilesDir, FILE).delete()
    }
}

data class EpicToken(
    val accessToken: String,
    val refreshToken: String,
    val expiresAt: Long,
    val accountId: String,
    val displayName: String
) {
    val stableKey: String get() = accountId.ifBlank { refreshToken }
}

data class EpicAccount(
    val key: String,
    val accountId: String,
    val displayName: String
)
