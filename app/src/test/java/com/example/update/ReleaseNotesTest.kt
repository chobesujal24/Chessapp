package com.example.update

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseNotesTest {
    @Test fun hidesGitMetadataFromOldManifests() {
        assertFalse(isUserFacingReleaseNote("Merge pull request #12 from branch"))
        assertFalse(isUserFacingReleaseNote("merge branch main"))
        assertFalse(isUserFacingReleaseNote("Fix #42"))
        assertFalse(isUserFacingReleaseNote(" "))
        assertTrue(isUserFacingReleaseNote("Improved board analysis and update reliability."))
    }
}
