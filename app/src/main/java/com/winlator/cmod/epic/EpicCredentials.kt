package com.winlator.cmod.epic

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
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

    fun save(context: Context, token: EpicToken) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
        val bytes = JSONObject()
            .put("accessToken", token.accessToken)
            .put("refreshToken", token.refreshToken)
            .put("expiresAt", token.expiresAt)
            .put("accountId", token.accountId)
            .put("displayName", token.displayName)
            .toString()
            .toByteArray(Charsets.UTF_8)
        val file = File(context.noBackupFilesDir, FILE)
        val temp = File(context.noBackupFilesDir, "$FILE.tmp")
        temp.writeBytes(cipher.iv + cipher.doFinal(bytes))
        check(temp.renameTo(file)) { "Could not save Epic login" }
    }

    fun load(context: Context): EpicToken? = runCatching {
        val bytes = File(context.noBackupFilesDir, FILE).readBytes()
        check(bytes.size > 12) { "Empty Epic login" }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes.copyOfRange(0, 12)))
        }
        val json = JSONObject(String(cipher.doFinal(bytes.copyOfRange(12, bytes.size)), Charsets.UTF_8))
        EpicToken(
            accessToken = json.optString("accessToken"),
            refreshToken = json.optString("refreshToken"),
            expiresAt = json.optLong("expiresAt"),
            accountId = json.optString("accountId"),
            displayName = json.optString("displayName")
        ).takeIf { it.accessToken.isNotBlank() && it.refreshToken.isNotBlank() }
    }.getOrNull()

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
)
