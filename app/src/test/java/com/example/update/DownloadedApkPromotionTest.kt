package com.example.update

import java.io.File
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DownloadedApkPromotionTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test fun renamePromotesPartFileToFinalApk() {
        val part = temporaryFolder.newFile("acas-42.apk.part").apply { writeBytes(bytes) }
        val apk = File(temporaryFolder.root, "acas-42.apk")
        promoteDownloadedApk(part, apk)
        assertArrayEquals(bytes, apk.readBytes())
        assertFalse(part.exists())
    }

    @Test fun replacesAnExistingFinalApk() {
        val part = temporaryFolder.newFile("new.apk.part").apply { writeBytes(bytes) }
        val apk = temporaryFolder.newFile("new.apk").apply { writeBytes("stale".toByteArray()) }
        promoteDownloadedApk(part, apk)
        assertArrayEquals(bytes, apk.readBytes())
        assertFalse(part.exists())
    }

    @Test fun failedPromotionRethrowsAndLeavesNoPartialApk() {
        // A regular file where the destination's parent directory should be makes both rename
        // and copy fail, so the helper must rethrow without leaving an APK behind.
        val blocker = temporaryFolder.newFile("blocker").apply { writeBytes(bytes) }
        val part = temporaryFolder.newFile("part.apk.part").apply { writeBytes(bytes) }
        val apk = File(blocker, "app.apk")
        assertThrows(Exception::class.java) { promoteDownloadedApk(part, apk) }
        assertFalse(apk.exists())
        // The caller's error path removes the .part file; the helper must not consume it.
        assertTrue(part.exists())
    }

    private val bytes = "verified apk bytes".toByteArray()
}
