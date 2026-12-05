package com.example.update

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ApkVariantSelectorTest {
    private fun variant(url: String, hash: String = "a".repeat(64), size: Long = 123) =
        JSONObject().put("apkUrl", url).put("apkSha256", hash).put("apkSizeBytes", size)

    @Test fun usesDeviceAbiPriority() {
        val variants = JSONObject()
            .put("armeabi-v7a", variant("https://example.com/arm32.apk"))
            .put("arm64-v8a", variant("https://example.com/arm64.apk"))
        val manifest = JSONObject().put("apkVariants", variants)
        assertEquals("https://example.com/arm64.apk", selectApkVariant(manifest, arrayOf("arm64-v8a", "armeabi-v7a"))?.getString("apkUrl"))
    }

    @Test fun fallsBackToUniversalWhenNoValidVariant() {
        val manifest = JSONObject().put("apkVariants", JSONObject()
            .put("arm64-v8a", variant("https://example.com/arm64.apk", hash = "invalid")))
        assertNull(selectApkVariant(manifest, arrayOf("arm64-v8a")))
        assertNull(selectApkVariant(JSONObject(), arrayOf("arm64-v8a")))
        assertNull(selectApkVariant(manifest, arrayOf("x86_64")))
    }
}
