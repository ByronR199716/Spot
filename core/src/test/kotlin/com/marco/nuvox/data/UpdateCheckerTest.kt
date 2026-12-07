package com.marco.nuvox.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateCheckerTest {
    private val commonUrl = "https://github.com/nuvox-project/Nuvox/releases/tag/common"
    private val desktopUrl = "https://github.com/nuvox-project/Nuvox/releases/tag/desktop-v1.10.0"
    private val tubeUrl = "https://github.com/nuvox-project/Nuvox/releases/tag/tube-v1.0.2"
    private val common = """"latestVersion":"1.9.0","releaseUrl":"$commonUrl""""

    @Test
    fun comparesNumericVersionsAndIgnoresBuildMetadata() {
        assertTrue(UpdateChecker.compareVersions("1.9.0", "1.10.0") < 0)
        assertTrue(UpdateChecker.compareVersions("1.4.7", "1.4.8") < 0)
        assertTrue(UpdateChecker.compareVersions("1.4.8", "1.10.0") < 0)
        assertEquals(0, UpdateChecker.compareVersions("1.10.0", "1.10.0"))
        assertEquals(0, UpdateChecker.compareVersions("v1.10.0+build.1", "1.10.0+build.2"))
        assertTrue(UpdateChecker.compareVersions("1.10.1", "1.10.0") > 0)
    }

    @Test
    fun comparesPrereleaseIdentifiersAccordingToSemVer() {
        val ascending = listOf(
            "1.10.0-alpha", "1.10.0-alpha.1", "1.10.0-alpha.beta", "1.10.0-beta",
            "1.10.0-beta.2", "1.10.0-beta.11", "1.10.0-rc.1", "1.10.0"
        )
        ascending.zipWithNext().forEach { (earlier, later) ->
            assertTrue(UpdateChecker.compareVersions(earlier, later) < 0)
        }
        assertTrue(UpdateChecker.compareVersions("3.0.7-prueba", "3.0.7") < 0)
    }

    @Test
    fun aDismissalSuppressesThatVersionAndOlderOnes() {
        assertFalse(UpdateChecker.isAfterDismissal("1.10.0+new-build", "1.10.0"))
        assertFalse(UpdateChecker.isAfterDismissal("1.9.0", "1.10.0"))
        assertTrue(UpdateChecker.isAfterDismissal("1.11.0", "1.10.0"))
    }

    @Test
    fun parsesCommonManifestAndOptionalFields() {
        val info = UpdateChecker.parseManifest(
            """{$common,"changelog":"Cambios","minSupportedVersion":"1.8.0"}""",
            UpdatePlatform.ANDROID
        )
        assertEquals(AppUpdateInfo("1.9.0", commonUrl, "Cambios", "1.8.0"), info)
    }

    @Test
    fun platformBlockOverridesCommonManifest() {
        val json = """{$common,"desktop":{"latestVersion":"1.10.0","releaseUrl":"$desktopUrl"}}"""
        assertEquals(AppUpdateInfo("1.10.0", desktopUrl), UpdateChecker.parseManifest(json, UpdatePlatform.DESKTOP))
        assertEquals(AppUpdateInfo("1.9.0", commonUrl), UpdateChecker.parseManifest(json, UpdatePlatform.ANDROID))
    }

    @Test
    fun nuvoxTubeReadsOnlyItsOwnBlock() {
        val json = """{$common,"nuvoxtube":{"latestVersion":"1.0.2","releaseUrl":"$tubeUrl"}}"""
        assertEquals(AppUpdateInfo("1.0.2", tubeUrl), UpdateChecker.parseManifest(json, UpdatePlatform.NUVOXTUBE))
        assertTrue(runCatching { UpdateChecker.parseManifest("{$common}", UpdatePlatform.NUVOXTUBE) }.isFailure)
    }

    @Test
    fun rejectsMalformedManifestAndInvalidReleaseData() {
        val invalid = listOf(
            "{",
            "[]",
            """{"latestVersion":"1.x.0","releaseUrl":"$commonUrl"}""",
            """{"latestVersion":"1.9.0","releaseUrl":"http://github.com/test"}""",
            """{"latestVersion":"1.9.0","releaseUrl":"https://github.com.evil.test/release"}""",
            """{$common,"android":null}""",
            """{$common,"android":{"latestVersion":"1.9.0"}}"""
        )
        invalid.forEach { json ->
            assertTrue(json, runCatching { UpdateChecker.parseManifest(json, UpdatePlatform.ANDROID) }.isFailure)
        }
    }
}
