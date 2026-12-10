package com.example.coach

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

class ModelImportPolicyTest {
    @Test fun onlyGgufIsSelectableForLocalInference() {
        assertTrue(ModelAssetManager.isSupportedLocalLlm("model.GGUF"))
        assertFalse(ModelAssetManager.isSupportedLocalLlm("model.onnx"))
        assertFalse(ModelAssetManager.isSupportedLocalLlm("model.gguf.part"))
        assertFalse(ModelAssetManager.isSupportedLocalLlm("model"))
    }

    @Test fun ggufHeaderIsRequiredBeforePromotion() {
        val dir = Files.createTempDirectory("gguf-header-test").toFile()
        try {
            val file = dir.resolve("model.gguf")
            file.writeText("<html>failed download</html>")
            try {
                ModelAssetManager.validateGgufFile(file)
                throw AssertionError("Expected invalid model failure")
            } catch (_: IllegalArgumentException) { }
            file.writeBytes(byteArrayOf(0x47, 0x47, 0x55, 0x46, 3))
            ModelAssetManager.validateGgufFile(file)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun replacementFailurePreservesInstalledModel() {
        val dir = Files.createTempDirectory("model-import-test").toFile()
        try {
            val installed = dir.resolve("model.gguf").apply { writeText("old") }
            val missing = dir.resolve("missing.part")
            try {
                ModelAssetManager.replaceDownloadedModel(missing, installed)
                throw AssertionError("Expected failed promotion")
            } catch (_: IllegalStateException) {
                assertEquals("old", installed.readText())
            }
            val empty = dir.resolve("empty.part").apply { writeBytes(byteArrayOf()) }
            try {
                ModelAssetManager.replaceDownloadedModel(empty, installed)
                throw AssertionError("Expected empty-file failure")
            } catch (_: IllegalStateException) {
                assertEquals("old", installed.readText())
            }
            val completed = dir.resolve("new.part").apply { writeText("new") }
            ModelAssetManager.replaceDownloadedModel(completed, installed)
            assertEquals("new", installed.readText())
        } finally {
            dir.deleteRecursively()
        }
    }
}
