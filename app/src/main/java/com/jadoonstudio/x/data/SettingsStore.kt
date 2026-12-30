package com.jadoonstudio.x.data

import android.content.Context
import com.jadoonstudio.x.agents.CrewSettings

/**
 * Preferences + provider configuration. API keys are SESSION-ONLY by
 * default (memory only, gone on process death). If the user explicitly
 * enables "remember key", it is stored encrypted via KeyVault — never in
 * plain prefs, never in project files, never in logs.
 */
class SettingsStore(context: Context) {

    private val prefs = context.getSharedPreferences("jadoonx_settings", Context.MODE_PRIVATE)

    var providerId: String
        get() = prefs.getString("provider", "local") ?: "local"
        set(v) { prefs.edit().putString("provider", v).apply() }

    var baseUrl: String
        get() = prefs.getString("baseUrl", "") ?: ""
        set(v) { prefs.edit().putString("baseUrl", v).apply() }

    var model: String
        get() = prefs.getString("model", "") ?: ""
        set(v) { prefs.edit().putString("model", v).apply() }

    var aiTranslate: Boolean
        get() = prefs.getBoolean("aiTranslate", true)
        set(v) { prefs.edit().putBoolean("aiTranslate", v).apply() }

    var exportHeight: Int
        get() = prefs.getInt("exportHeight", 1080)
        set(v) { prefs.edit().putInt("exportHeight", v).apply() }

    var exportFps: Int
        get() = prefs.getInt("exportFps", 30)
        set(v) { prefs.edit().putInt("exportFps", v).apply() }

    var rememberKey: Boolean
        get() = prefs.getBoolean("rememberKey", false)
        set(v) {
            prefs.edit().putBoolean("rememberKey", v).apply()
            if (!v) prefs.edit().remove("keyBlob").apply()
        }

    fun apiKey(): String {
        sessionKey?.let { return it }
        if (!rememberKey) return ""
        val blob = prefs.getString("keyBlob", null) ?: return ""
        return KeyVault.decrypt(blob) ?: ""
    }

    fun setApiKey(key: String) {
        sessionKey = key
        if (rememberKey && key.isNotBlank()) {
            runCatching { prefs.edit().putString("keyBlob", KeyVault.encrypt(key)).apply() }
        } else if (!rememberKey) {
            prefs.edit().remove("keyBlob").apply()
        }
    }

    fun crewSettings(): CrewSettings = CrewSettings(
        providerId = providerId,
        baseUrl = baseUrl,
        model = model,
        apiKey = apiKey(),
        aiTranslate = aiTranslate
    )

    companion object {
        /** Session-only by design: never persisted unless rememberKey is on. */
        @Volatile private var sessionKey: String? = null
    }
}
