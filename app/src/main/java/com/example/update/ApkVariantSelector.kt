package com.example.update

import org.json.JSONObject

/** Select a complete device-compatible APK, or retain the universal manifest fields. */
internal fun selectApkVariant(manifest: JSONObject, supportedAbis: Array<String>): JSONObject? {
    val variants = manifest.optJSONObject("apkVariants") ?: return null
    for (abi in supportedAbis) {
        val variant = variants.optJSONObject(abi) ?: continue
        val url = variant.optString("apkUrl", "")
        val hash = variant.optString("apkSha256", "")
        val size = variant.optLong("apkSizeBytes", 0L)
        if (url.startsWith("https://") && hash.matches(Regex("[0-9a-fA-F]{64}")) && size > 0L) {
            return variant
        }
    }
    return null
}
