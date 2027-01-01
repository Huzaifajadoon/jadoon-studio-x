package com.jadoonstudio.x.data

import android.content.Context
import com.jadoonstudio.x.agents.AgentAccessMode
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
        get() = prefs.getString("baseUrl_${providerId}", null)
            ?: prefs.getString("baseUrl", "") ?: ""
        set(v) {
            prefs.edit()
                .putString("baseUrl_${providerId}", v)
                .putString("baseUrl", v)
                .apply()
        }

    var model: String
        get() = prefs.getString("model_${providerId}", null)
            ?: prefs.getString("model", "") ?: ""
        set(v) {
            prefs.edit()
                .putString("model_${providerId}", v)
                .putString("model", v)
                .apply()
        }

    var aiTranslate: Boolean
        get() = prefs.getBoolean("aiTranslate", true)
        set(v) { prefs.edit().putBoolean("aiTranslate", v).apply() }

    /** Permission gate mode for AI agents (READ_ONLY / ASK_BEFORE_APPLY / AUTO_ALLOW). */
    var agentAccessMode: AgentAccessMode
        get() {
            val raw = prefs.getString("agentAccessMode", null)
            if (raw != null) {
                return runCatching { AgentAccessMode.valueOf(raw) }.getOrDefault(AgentAccessMode.ASK_BEFORE_APPLY)
            }
            return if (prefs.getBoolean("autoApplyAgentPlans", false)) AgentAccessMode.AUTO_ALLOW
            else AgentAccessMode.ASK_BEFORE_APPLY
        }
        set(v) {
            prefs.edit()
                .putString("agentAccessMode", v.name)
                .putBoolean("autoApplyAgentPlans", v == AgentAccessMode.AUTO_ALLOW)
                .apply()
        }

    /** Safe-zone preview overlay mode: off | reels | title | center. */
    var safeZoneMode: String
        get() = prefs.getString("safeZoneMode", "off") ?: "off"
        set(v) { prefs.edit().putString("safeZoneMode", v).apply() }

    /** Back-compat alias synced with agentAccessMode. */
    var autoApplyAgentPlans: Boolean
        get() = agentAccessMode == AgentAccessMode.AUTO_ALLOW
        set(v) {
            agentAccessMode = if (v) AgentAccessMode.AUTO_ALLOW else AgentAccessMode.ASK_BEFORE_APPLY
        }

    var exportHeight: Int
        get() = prefs.getInt("exportHeight", 1080)
        set(v) { prefs.edit().putInt("exportHeight", v).apply() }

    var exportFps: Int
        get() = prefs.getInt("exportFps", 30)
        set(v) { prefs.edit().putInt("exportFps", v).apply() }

    /** Explicit opt-in required before jadoonx://run deep links can execute commands. */
    var externalControlEnabled: Boolean
        get() = prefs.getBoolean("externalControlEnabled", false)
        set(v) { prefs.edit().putBoolean("externalControlEnabled", v).apply() }

        var rememberKey: Boolean
        get() = prefs.getBoolean("rememberKey", false)
        set(v) {
            prefs.edit().putBoolean("rememberKey", v).apply()
            if (!v) {
                val ed = prefs.edit().remove("keyBlob")
                prefs.all.keys.filter { it.startsWith("keyBlob_") }.forEach { ed.remove(it) }
                ed.apply()
            }
        }

    fun apiKey(forProvider: String = providerId): String {
        sessionKeys[forProvider]?.let { return it }
        if (!rememberKey) return ""
        val blob = prefs.getString("keyBlob_$forProvider", null) ?: return ""
        return KeyVault.decrypt(blob) ?: ""
    }

    fun setApiKey(key: String, forProvider: String = providerId) {
        if (key.isBlank()) sessionKeys.remove(forProvider) else sessionKeys[forProvider] = key
        if (rememberKey && key.isNotBlank()) {
            runCatching { prefs.edit().putString("keyBlob_$forProvider", KeyVault.encrypt(key)).apply() }
        } else {
            prefs.edit().remove("keyBlob_$forProvider").apply()
        }
    }

    var remotePresetsUrl: String
        get() = prefs.getString("remotePresetsUrl", "") ?: ""
        set(v) { prefs.edit().putString("remotePresetsUrl", v.trim()).apply() }

    var remotePresetsJson: String
        get() = prefs.getString("remotePresetsJson", "") ?: ""
        set(v) { prefs.edit().putString("remotePresetsJson", v).apply() }

    init {
        val cached = remotePresetsJson
        if (cached.isNotBlank()) {
            com.jadoonstudio.x.agents.Providers.applyRemoteJson(cached)
        }
    }

    fun crewSettings(): CrewSettings = CrewSettings(
        providerId = providerId,
        baseUrl = baseUrl,
        model = model,
        apiKey = apiKey(),
        aiTranslate = aiTranslate,
        autoApply = autoApplyAgentPlans,
        accessMode = agentAccessMode
    )

        companion object {
        /** Session-only per-provider map: never leaks a key across providers. */
        private val sessionKeys = java.util.concurrent.ConcurrentHashMap<String, String>()
    }
}

