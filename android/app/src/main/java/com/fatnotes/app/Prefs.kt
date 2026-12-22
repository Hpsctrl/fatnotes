package com.fatnotes.app

import android.content.Context

/**
 * Saves the user's work and settings on the device. Android may close the app
 * when it is in the background, so state is not kept only in memory.
 */
class Prefs(context: Context) {
    private val sp = context.applicationContext.getSharedPreferences("fatnotes", Context.MODE_PRIVATE)

    var content: String
        get() = sp.getString(KEY_CONTENT, "") ?: ""
        set(value) { sp.edit().putString(KEY_CONTENT, value).apply() }

    var prompt: String
        get() = sp.getString(KEY_PROMPT, "") ?: ""
        set(value) { sp.edit().putString(KEY_PROMPT, value).apply() }

    var customApiKey: String
        get() = sp.getString(KEY_API_KEY, "") ?: ""
        set(value) { sp.edit().putString(KEY_API_KEY, value.trim()).apply() }

    val apiKey: String
        get() = customApiKey.ifBlank { GeminiClient.DEFAULT_API_KEY }

    var activeModel: String
        get() = sp.getString(KEY_ACTIVE_MODEL, "") ?: ""
        set(value) { sp.edit().putString(KEY_ACTIVE_MODEL, value).apply() }

    companion object {
        private const val KEY_CONTENT = "content"
        private const val KEY_PROMPT = "prompt"
        private const val KEY_API_KEY = "api_key"
        private const val KEY_ACTIVE_MODEL = "active_model"
    }
}
