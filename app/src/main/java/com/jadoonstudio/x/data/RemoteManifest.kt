package com.jadoonstudio.x.data

import org.json.JSONObject

/**
 * Schema and parser for an optional remote `manifest.json` hosted on GitHub Pages
 * or any HTTPS CDN. Lets the app pick up catalog updates, provider failover order,
 * and feature notices without shipping a new APK.
 *
 * Pure org.json — zero extra dependencies and safe to call from background IO.
 */
data class RemoteManifest(
    val schemaVersion: Int = 1,
    val latestVersionName: String = "",
    val minSupportedVersionCode: Int = 1,
    val notice: String = "",
    val fontsCatalogUrl: String = "",
    val lutsCatalogUrl: String = "",
    val sfxCatalogUrl: String = "",
    val providerFailoverOrder: List<String> = emptyList(),
    val disabledProviders: Set<String> = emptySet()
) {
    fun isProviderEnabled(providerId: String): Boolean =
        providerId.lowercase().trim() !in disabledProviders

    companion object {
        fun parse(jsonText: String): RemoteManifest? = runCatching {
            val obj = JSONObject(jsonText)
            val order = mutableListOf<String>()
            obj.optJSONArray("providerFailoverOrder")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val v = arr.optString(i).trim().lowercase()
                    if (v.isNotBlank()) order.add(v)
                }
            }
            val disabled = mutableSetOf<String>()
            obj.optJSONArray("disabledProviders")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val v = arr.optString(i).trim().lowercase()
                    if (v.isNotBlank()) disabled.add(v)
                }
            }
            RemoteManifest(
                schemaVersion = obj.optInt("schemaVersion", 1),
                latestVersionName = obj.optString("latestVersionName", "").trim(),
                minSupportedVersionCode = obj.optInt("minSupportedVersionCode", 1),
                notice = obj.optString("notice", "").trim(),
                fontsCatalogUrl = obj.optString("fontsCatalogUrl", "").trim(),
                lutsCatalogUrl = obj.optString("lutsCatalogUrl", "").trim(),
                sfxCatalogUrl = obj.optString("sfxCatalogUrl", "").trim(),
                providerFailoverOrder = order,
                disabledProviders = disabled
            )
        }.getOrNull()

        /**
         * Fetches an HTTPS `manifest.json` (must be called on Dispatchers.IO),
         * caches the last valid JSON to [cacheFile], and falls back to the cached copy offline.
         */
        fun fetchOrCached(url: String, cacheFile: java.io.File): RemoteManifest? {
            val cleanUrl = url.trim()
            if (cleanUrl.startsWith("https://")) {
                val fresh = runCatching {
                    val conn = (java.net.URL(cleanUrl).openConnection() as java.net.HttpURLConnection).apply {
                        connectTimeout = 6_000
                        readTimeout = 6_000
                        requestMethod = "GET"
                        setRequestProperty("Accept", "application/json")
                    }
                    try {
                        if (conn.responseCode in 200..299) {
                            conn.inputStream.bufferedReader().use { it.readText() }
                        } else null
                    } finally {
                        conn.disconnect()
                    }
                }.getOrNull()
                if (!fresh.isNullOrBlank()) {
                    val parsed = parse(fresh)
                    if (parsed != null) {
                        runCatching { cacheFile.writeText(fresh) }
                        return parsed
                    }
                }
            }
            return if (cacheFile.exists()) runCatching { parse(cacheFile.readText()) }.getOrNull() else null
        }
    }
}
