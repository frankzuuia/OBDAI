package com.frkqr.obdai

import com.frkqr.obdai.ota.DirectApkOtaUpdater
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.StandardCharsets
import java.security.MessageDigest

class DirectApkOtaUpdaterTest {

    @Test
    fun `BG6-02 detects newer direct APK OTA version, enforces com_frkqr_obdai and HTTPS, and verifies SHA-256`() = runBlocking {
        val sampleApkBytes = "OBDAI-SIGNED-APK-BINARY-PAYLOAD".toByteArray(StandardCharsets.UTF_8)
        val expectedSha = MessageDigest.getInstance("SHA-256")
            .digest(sampleApkBytes)
            .joinToString("") { "%02x".format(it) }

        val updater = DirectApkOtaUpdater(
            manifestUrl = "https://obdai.frkqr.com/version.json",
            transport = {
                """
                {
                  "appId": "com.frkqr.obdai",
                  "versionCode": 101,
                  "versionName": "1.0.1",
                  "apkDownloadUrl": "https://obdai.frkqr.com/download/obdAI-v1.0.1-release.apk",
                  "sha256Hex": "$expectedSha",
                  "publishedAtIso": "2026-12-03T00:00:00Z",
                  "releaseNotesEs": "Mejoras termodinámicas"
                }
                """.trimIndent()
            }
        )

        val checkUpdate = updater.checkForDirectUpdate(installedVersionCode = 100)
        assertTrue(checkUpdate.updateAvailable)
        assertEquals("1.0.1", checkUpdate.latestManifest.versionName)
        assertTrue(updater.verifyDownloadedApkSha256(sampleApkBytes, expectedSha))
        assertFalse(updater.verifyDownloadedApkSha256(sampleApkBytes, "0000deadbeef"))

        val upToDate = updater.checkForDirectUpdate(installedVersionCode = 101)
        assertFalse(upToDate.updateAvailable)

        // Security guard: reject insecure HTTP download URL
        val insecureUpdater = DirectApkOtaUpdater(
            transport = {
                """
                {
                  "appId": "com.frkqr.obdai",
                  "versionCode": 102,
                  "versionName": "1.0.2",
                  "apkDownloadUrl": "http://evil.example/app.apk",
                  "sha256Hex": "$expectedSha",
                  "publishedAtIso": "2026-12-03T00:00:00Z",
                  "releaseNotesEs": "Test"
                }
                """.trimIndent()
            }
        )
        var rejectedInsecure = false
        try {
            insecureUpdater.checkForDirectUpdate(100)
        } catch (_: IllegalArgumentException) {
            rejectedInsecure = true
        }
        assertTrue(rejectedInsecure)
    }
}
