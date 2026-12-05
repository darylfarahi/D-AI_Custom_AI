package com.ex.customai.data.preferences

import android.content.Context

data class AppPreferences(
    val systemPrompt: String = "You are a helpful AI assistant.",
    val temperature: Float = 0.7f,
    val maxTokens: Int = 2048,
    val saveChatHistory: Boolean = true,
    val autoScrollChat: Boolean = true,
)

class AppPreferencesStore(context: Context) {
    private val preferences = context.applicationContext
        .getSharedPreferences("app_preferences", Context.MODE_PRIVATE)

    fun load(): AppPreferences {
        return AppPreferences(
            systemPrompt = preferences.getString("system_prompt", "You are a helpful AI assistant.")
                ?: "You are a helpful AI assistant.",
            temperature = preferences.getFloat("temperature", 0.7f),
            maxTokens = preferences.getInt("max_tokens", 2048),
            saveChatHistory = preferences.getBoolean("save_chat_history", true),
            autoScrollChat = preferences.getBoolean("auto_scroll_chat", true),
        )
    }

    fun save(appPreferences: AppPreferences) {
        preferences.edit()
            .putString("system_prompt", appPreferences.systemPrompt)
            .putFloat("temperature", appPreferences.temperature)
            .putInt("max_tokens", appPreferences.maxTokens)
            .putBoolean("save_chat_history", appPreferences.saveChatHistory)
            .putBoolean("auto_scroll_chat", appPreferences.autoScrollChat)
            .apply()
    }
}
