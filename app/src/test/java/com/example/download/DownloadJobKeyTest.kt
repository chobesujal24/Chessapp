package com.example.download

import org.junit.Assert.assertEquals
import org.junit.Test

class DownloadJobKeyTest {
    @Test fun mapsActionsToDeduplicationKeys() {
        assertEquals("model:maia3", downloadJobKey(DownloadService.MODEL, "maia3"))
        assertEquals("custom", downloadJobKey(DownloadService.CUSTOM, ""))
        assertEquals("update", downloadJobKey(DownloadService.APK, ""))
        assertEquals("update", downloadJobKey(DownloadService.OTA, "ignored"))
    }

    @Test fun rejectsUnknownActionsAndBlankModelIds() {
        assertEquals("", downloadJobKey(null, "x"))
        assertEquals("", downloadJobKey("com.example.download.CANCEL_ALL", ""))
        assertEquals("", downloadJobKey(DownloadService.MODEL, " "))
    }
}
