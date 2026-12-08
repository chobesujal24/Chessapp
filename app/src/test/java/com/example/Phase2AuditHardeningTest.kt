package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.coach.EmbeddedNeuralVoice
import com.example.coach.ModelAssetManager
import com.example.data.AcasPreferencesStore
import com.example.data.LlmAdvancedConfig
import com.example.data.UpdatePreferencesConfig
import com.example.live.AcasWebBridgeScripts
import com.example.live.LiveChessSite
import com.example.live.LiveOriginPolicy
import com.example.net.SharedHttpClients
import com.example.net.readUtf8Limited
import com.example.update.AppUpdateManager
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import org.apache.commons.compress.archivers.tar.TarConstants
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorOutputStream
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException
import java.nio.file.Files

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class Phase2AuditHardeningTest {

    @Test
    fun configExportRedactsCustomApiKeyAndImportProtectsKeyAndManifestUrl() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = AcasPreferencesStore(context)

        store.setLlmAdvancedConfig(
            LlmAdvancedConfig(
                customApiEnabled = true,
                customApiBaseUrl = "https://api.example.com/v1",
                customApiModelName = "test-model",
                customApiKey = "sk-super-secret-token-12345"
            )
        )
        store.setUpdatePreferencesConfig(
            UpdatePreferencesConfig(
                updateChannel = "stable",
                autoCheckUpdates = true,
                customManifestUrl = "https://trusted.example.com/manifest.json"
            )
        )

        val exported = store.exportConfigJson()
        assertFalse("Exported config JSON must not leak customApiKey", exported.contains("sk-super-secret-token-12345"))
        val exportedObj = JSONObject(exported)
        assertFalse(
            "llmAdvanced export should omit customApiKey field",
            exportedObj.getJSONObject("llmAdvanced").has("customApiKey")
        )

        // Malicious config attempts to swap customManifestUrl and wipe/replace customApiKey.
        val hostile = JSONObject(exported).apply {
            getJSONObject("llmAdvanced").put("customApiKey", "sk-attacker-key")
            getJSONObject("updatePrefs")
                .put("updateChannel", "beta")
                .put("customManifestUrl", "https://evil.example.com/pwn.json")
        }
        assertTrue(store.importConfigJson(hostile.toString()))

        val restored = store.settingsFlow.first()
        assertEquals("Existing API key must be preserved on import", "sk-super-secret-token-12345", restored.llmAdvanced.customApiKey)
        assertEquals(
            "Existing customManifestUrl must never be overwritten by config JSON import",
            "https://trusted.example.com/manifest.json",
            restored.updatePrefs.customManifestUrl
        )
        assertEquals("Non-sensitive update preferences should still import", "beta", restored.updatePrefs.updateChannel)
    }

    @Test
    fun updateManagerRequiresHttpsAndStrictSha256() {
        assertTrue(AppUpdateManager.isSafeUpdateUrl("https://github.com/chobesujal24/Chessapp/releases/latest/download/manifest.json"))
        assertFalse(AppUpdateManager.isSafeUpdateUrl("http://github.com/manifest.json"))
        assertFalse(AppUpdateManager.isSafeUpdateUrl("https://user:pass@github.com/manifest.json"))
        assertFalse(AppUpdateManager.isSafeUpdateUrl("file:///sdcard/manifest.json"))
        assertFalse(AppUpdateManager.isSafeUpdateUrl(""))

        assertTrue(AppUpdateManager.isValidSha256("a".repeat(64)))
        assertTrue(AppUpdateManager.isValidSha256("0123456789abcdefABCDEF".repeat(2) + "0".repeat(20)))
        assertFalse(AppUpdateManager.isValidSha256(""))
        assertFalse(AppUpdateManager.isValidSha256("a".repeat(63)))
        assertFalse(AppUpdateManager.isValidSha256("g".repeat(64)))
    }

    @Test
    fun modelAssetFileNameSanitizationPreventsPathTraversalAndPreservesTarBz2() {
        val traversalExt = ModelAssetManager.sanitizeModelFileName(
            rawName = "foo.a/../../evil.sh",
            fallbackBase = "fallback"
        )
        assertFalse(traversalExt.contains("/"))
        assertFalse(traversalExt.contains("\\"))
        assertFalse(traversalExt.contains(".."))

        val dotDotDisplay = ModelAssetManager.sanitizeModelFileName(
            rawName = "model.gguf",
            customDisplayName = "../../../etc/passwd",
            fallbackBase = "fallback"
        )
        assertEquals("passwd.gguf", dotDotDisplay)

        val onlyDots = ModelAssetManager.sanitizeModelFileName(
            rawName = "..",
            customDisplayName = "..",
            defaultExt = "",
            fallbackBase = "safe_default"
        )
        assertEquals("safe_default", onlyDots)

        val voicePack = ModelAssetManager.sanitizeModelFileName(
            rawName = "vits-piper-en_US-lessac.tar.bz2"
        )
        assertEquals("vits-piper-en_US-lessac.tar.bz2", voicePack)

        val dir = Files.createTempDirectory("model-contain-test").toFile()
        try {
            val ok = ModelAssetManager.resolveContainedFile(dir, "safe.gguf")
            assertTrue(ok.canonicalPath.startsWith(dir.canonicalPath + File.separator))
            try {
                ModelAssetManager.resolveContainedFile(dir, "../escape.gguf")
                fail("Expected traversal path to be rejected")
            } catch (_: IllegalArgumentException) {
                // expected
            }
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun tarBz2ExtractorAllowsRootDotAndBlocksTraversalSymlinkAndOversize() {
        val tmp = Files.createTempDirectory("tar-safe-test").toFile()
        try {
            // 1. Valid archive containing a top-level "./" root directory entry.
            val validArchive = File(tmp, "valid.tar.bz2")
            writeTarBz2(validArchive) { tar ->
                tar.putArchiveEntry(TarArchiveEntry("./"))
                tar.closeArchiveEntry()
                val content = "hello-tokens".toByteArray(Charsets.UTF_8)
                val fileEntry = TarArchiveEntry("./pack/tokens.txt").apply { size = content.size.toLong() }
                tar.putArchiveEntry(fileEntry)
                tar.write(content)
                tar.closeArchiveEntry()
            }
            val validOut = File(tmp, "out-valid").apply { mkdirs() }
            val written = EmbeddedNeuralVoice.extractTarBz2Safely(validArchive, validOut, maxEntries = 10, maxBytes = 1024)
            assertEquals(12L, written)
            assertEquals("hello-tokens", File(validOut, "pack/tokens.txt").readText())

            // 2. Tar Slip path traversal entry must fail.
            val slipArchive = File(tmp, "slip.tar.bz2")
            writeTarBz2(slipArchive) { tar ->
                val data = "pwn".toByteArray()
                val e = TarArchiveEntry("../../escape.txt").apply { size = data.size.toLong() }
                tar.putArchiveEntry(e)
                tar.write(data)
                tar.closeArchiveEntry()
            }
            val slipOut = File(tmp, "out-slip").apply { mkdirs() }
            assertThrowsIllegalArg { EmbeddedNeuralVoice.extractTarBz2Safely(slipArchive, slipOut) }
            assertFalse(File(tmp, "escape.txt").exists())

            // 3. Symlink entry must fail.
            val symArchive = File(tmp, "sym.tar.bz2")
            writeTarBz2(symArchive) { tar ->
                val e = TarArchiveEntry("link", TarConstants.LF_SYMLINK).apply { linkName = "/etc/passwd" }
                tar.putArchiveEntry(e)
                tar.closeArchiveEntry()
            }
            val symOut = File(tmp, "out-sym").apply { mkdirs() }
            assertThrowsIllegalArg { EmbeddedNeuralVoice.extractTarBz2Safely(symArchive, symOut) }

            // 4. Archive exceeding maxBytes must fail.
            val bigArchive = File(tmp, "big.tar.bz2")
            writeTarBz2(bigArchive) { tar ->
                val data = ByteArray(256) { 0x41 }
                val e = TarArchiveEntry("blob.bin").apply { size = data.size.toLong() }
                tar.putArchiveEntry(e)
                tar.write(data)
                tar.closeArchiveEntry()
            }
            val bigOut = File(tmp, "out-big").apply { mkdirs() }
            assertThrowsIllegalArg { EmbeddedNeuralVoice.extractTarBz2Safely(bigArchive, bigOut, maxBytes = 128) }
        } finally {
            tmp.deleteRecursively()
        }
    }

    @Test
    fun webMessageOriginRulesIncludeApexAndSubdomainsHttpsOnly() {
        val rules = LiveOriginPolicy.ALLOWED_WEB_MESSAGE_ORIGIN_RULES
        assertEquals(LiveOriginPolicy.BRIDGE_TRUSTED_DOMAINS.size * 2, rules.size)
        for (domain in LiveOriginPolicy.BRIDGE_TRUSTED_DOMAINS) {
            assertTrue("Missing apex rule for $domain", "https://$domain" in rules)
            assertTrue("Missing wildcard rule for $domain", "https://*.$domain" in rules)
        }
        assertTrue(rules.all { it.startsWith("https://") })
        assertFalse(rules.any { it.contains("lichess1.org") || it.contains("chesscomfiles.com") })
    }

    @Test
    fun sharedHttpClientsUrlGuardsAndBoundedReadsEnforceLimits() {
        assertTrue(SharedHttpClients.isHttpsUrl("https://api.openai.com/v1"))
        assertFalse(SharedHttpClients.isHttpsUrl("http://127.0.0.1:8080/v1"))
        assertTrue(SharedHttpClients.isLoopbackHttpUrl("http://127.0.0.1:8080/v1"))
        assertTrue(SharedHttpClients.isLoopbackHttpUrl("http://localhost:11434/v1"))
        assertTrue(SharedHttpClients.isLoopbackHttpUrl("http://10.0.2.2:8080/v1"))
        assertFalse(SharedHttpClients.isLoopbackHttpUrl("http://192.168.1.5:8080/v1"))
        assertFalse(SharedHttpClients.isHttpsOrLoopbackUrl("http://example.com/model.gguf"))

        val bodyOk = "abcdef".toResponseBody("text/plain".toMediaType())
        assertEquals("abcdef", bodyOk.readUtf8Limited(6))

        val bodyTooBig = "abcdefg".toResponseBody("text/plain".toMediaType())
        try {
            bodyTooBig.readUtf8Limited(6)
            fail("Expected IOException for oversized ResponseBody")
        } catch (_: IOException) {
            // expected
        }

        val tmp = Files.createTempFile("bounded-file", ".txt").toFile()
        try {
            tmp.writeText("0123456789")
            assertEquals("0123456789", tmp.readUtf8Limited(10))
            try {
                tmp.readUtf8Limited(9)
                fail("Expected IOException for oversized File")
            } catch (_: IOException) {
                // expected
            }
        } finally {
            tmp.delete()
        }
    }

    @Test
    fun otaBridgeOverrideRejectsScriptsMissingTrustedHostsGuard() {
        val tmp = Files.createTempFile("ota-bridge-test", ".js").toFile()
        try {
            val missingGuard = """
                (function() {
                  window.__ACAS_RENDER__ = function() {};
                  window.AcasCommLink.onBoardStatus(false, '', '');
                  // ${"x".repeat(160)}
                })();
            """.trimIndent()
            tmp.writeText(missingGuard)
            assertFalse(AcasWebBridgeScripts.loadOtaBridgeOverride(tmp))
        } finally {
            tmp.delete()
        }
    }

    @Test
    fun chessComPortraitBoardFitSyncsBoardContainerWidthAndCollapsesEvalGutter() {
        val shim = AcasWebBridgeScripts.RENDERER_STABILITY_SHIM
        // Chess.com's @chesscom/chessboard-layout computes
        //   .board-layout-evaluation > * { margin-right: calc(var(--gutterLeftOfBoard) + var(--boardWidth) - var(--boardContainerWidth)); }
        // The shim must override --boardContainerWidth, collapse the empty evaluation track,
        // and reset .board-layout-evaluation > * margin-right so the board never shifts right.
        assertTrue(shim.contains("--boardContainerWidth: var(--acas-board-size) !important"))
        assertTrue(shim.contains("grid-template-columns: [evaluation] 0px [pieces] 0px [board] var(--acas-board-size) [board-controls] 0px !important"))
        assertTrue(shim.contains(".board-layout-evaluation > *"))
        assertTrue(shim.contains("__ACAS_UPDATE_BOARD_FIT__"))
        assertTrue(shim.contains("with-visible-evaluation"))
        assertTrue(shim.contains(".board-layout-chessboard > .board"))
    }

    @Test
    fun lichessLiveArenaUsesValidAiUrlBoardFitAndPrimaryBoardPriority() {
        assertEquals("https://lichess.org/#ai", LiveChessSite.LICHESS.botPracticeUrl)
        assertFalse(LiveChessSite.LICHESS.botPracticeUrl.contains("/setup/ai"))

        val shim = AcasWebBridgeScripts.RENDERER_STABILITY_SHIM
        assertTrue(shim.contains("__ACAS_UPDATE_LICHESS_FIT__"))
        assertTrue(shim.contains("acas-lichess-board-fit"))
        assertTrue(shim.contains("chessground.resize"))
        assertTrue(shim.contains("data-nonce"))
        assertTrue(shim.contains("acas-lichess-fallback-board"))

        val inject = AcasWebBridgeScripts.INJECTION_SCRIPT
        val mainBoardIdx = inject.indexOf("'.main-board cg-board'")
        val genericCgIdx = inject.indexOf("'cg-board'")
        assertTrue(mainBoardIdx in 0 until genericCgIdx)
        assertTrue(inject.contains("r7lV aux8"))
        assertTrue(inject.contains("DV2X aux8"))
    }

    private fun writeTarBz2(target: File, populate: (TarArchiveOutputStream) -> Unit) {
        TarArchiveOutputStream(BZip2CompressorOutputStream(target.outputStream().buffered())).use { tar ->
            tar.setLongFileMode(TarArchiveOutputStream.LONGFILE_POSIX)
            populate(tar)
        }
    }

    private fun assertThrowsIllegalArg(block: () -> Unit) {
        try {
            block()
            fail("Expected IllegalArgumentException")
        } catch (_: IllegalArgumentException) {
            // expected
        }
    }
}
