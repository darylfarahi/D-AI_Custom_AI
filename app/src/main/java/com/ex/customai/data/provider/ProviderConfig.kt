package com.ex.customai.data.provider

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** A user-configured API connection. Credentials are never exposed by the UI after saving. */
data class ProviderConfig(
    val id: String,
    val name: String,
    val template: String,
    val baseUrl: String,
    val apiKey: String,
    val chatEndpoint: String,
    val modelId: String,
    val isDefault: Boolean = false,
    val modelsEndpoint: String = "",
    val availableModels: List<String> = emptyList(),
)

/**
 * Stores provider configuration as an AES-GCM encrypted payload. The AES key is generated
 * and retained by Android Keystore; only ciphertext is stored in app-private preferences.
 */
class ProviderConfigStore(context: Context) {
    private val preferences = context.applicationContext
        .getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

    suspend fun load(): List<ProviderConfig> = withContext(Dispatchers.IO) {
        val encrypted = preferences.getString(STORAGE_KEY, null) ?: return@withContext emptyList()
        decode(decrypt(encrypted))
    }

    suspend fun save(providers: List<ProviderConfig>) = withContext(Dispatchers.IO) {
        val encrypted = encrypt(encode(providers))
        check(preferences.edit().putString(STORAGE_KEY, encrypted).commit()) {
            "Could not save provider configuration."
        }
    }

    private fun encode(providers: List<ProviderConfig>): String {
        val array = JSONArray()
        providers.forEach { provider ->
            array.put(
                JSONObject()
                    .put("id", provider.id)
                    .put("name", provider.name)
                    .put("template", provider.template)
                    .put("baseUrl", provider.baseUrl)
                    .put("apiKey", provider.apiKey)
                    .put("chatEndpoint", provider.chatEndpoint)
                    .put("modelId", provider.modelId)
                    .put("isDefault", provider.isDefault)
                    .put("modelsEndpoint", provider.modelsEndpoint)
                    .put("availableModels", JSONArray().apply {
                        provider.availableModels.forEach { model -> put(model) }
                    }),
            )
        }
        return array.toString()
    }

    private fun decode(json: String): List<ProviderConfig> {
        val array = JSONArray(json)
        return List(array.length()) { index ->
            val item = array.getJSONObject(index)
            val templateStr = item.optString("template", "Custom REST API")
            ProviderConfig(
                id = item.getString("id"),
                name = item.getString("name"),
                template = templateStr,
                baseUrl = item.getString("baseUrl"),
                apiKey = item.optString("apiKey"),
                chatEndpoint = item.getString("chatEndpoint"),
                modelId = item.optString("modelId"),
                isDefault = item.optBoolean("isDefault"),
                modelsEndpoint = item.optString("modelsEndpoint", defaultModelsEndpoint(templateStr)),
                availableModels = item.optJSONArray("availableModels")?.let { models ->
                    List(models.length()) { models.optString(it) }.filter(String::isNotBlank)
                }.orEmpty(),
            )
        }
    }

    private fun encrypt(value: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val encrypted = cipher.doFinal(value.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(cipher.iv + encrypted, Base64.NO_WRAP)
    }

    private fun decrypt(value: String): String {
        val payload = Base64.decode(value, Base64.NO_WRAP)
        require(payload.size > GCM_IV_LENGTH_BYTES) { "Stored provider data is invalid." }
        val iv = payload.copyOfRange(0, GCM_IV_LENGTH_BYTES)
        val ciphertext = payload.copyOfRange(GCM_IV_LENGTH_BYTES, payload.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv))
        return String(cipher.doFinal(ciphertext), Charsets.UTF_8)
    }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEY_STORE).apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEY_STORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build(),
        )
        return generator.generateKey()
    }

    private fun defaultModelsEndpoint(template: String): String = when (template) {
        "OpenAI", "OpenAI Compatible API" -> "/v1/models"
        "Anthropic Compatible API" -> "/v1/models"
        "Google Gemini" -> "/v1beta/models"
        else -> ""
    }

    private companion object {
        const val PREFERENCES_NAME = "provider_secure_storage"
        const val STORAGE_KEY = "encrypted_provider_configs"
        const val KEY_ALIAS = "dai_provider_config_key"
        const val ANDROID_KEY_STORE = "AndroidKeyStore"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val GCM_IV_LENGTH_BYTES = 12
        const val GCM_TAG_LENGTH_BITS = 128
    }
}
