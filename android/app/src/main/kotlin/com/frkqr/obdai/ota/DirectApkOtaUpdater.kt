package com.frkqr.obdai.ota

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.net.HttpURLConnection
import java.net.URI
import java.nio.charset.StandardCharsets
import java.security.MessageDigest

@Serializable
data class DirectApkReleaseManifest(
    val appId: String = "com.frkqr.obdai",
    val versionCode: Int,
    val versionName: String,
    val apkDownloadUrl: String,
    val sha256Hex: String,
    val publishedAtIso: String,
    val releaseNotesEs: String
)

data class OtaUpdateCheckResult(
    val updateAvailable: Boolean,
    val currentVersionCode: Int,
    val latestManifest: DirectApkReleaseManifest
)

fun interface OtaManifestTransport {
    suspend fun fetchManifestJson(manifestUrl: String): String
}

class HttpUrlOtaManifestTransport : OtaManifestTransport {
    override suspend fun fetchManifestJson(manifestUrl: String): String =
        withContext(Dispatchers.IO) {
            val conn = (URI.create(manifestUrl).toURL().openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 8_000
                readTimeout = 10_000
                setRequestProperty("Accept", "application/json")
            }
            try {
                val code = conn.responseCode
                if (code !in 200..299) {
                    throw IllegalStateException("OTA manifest endpoint returned HTTP $code")
                }
                conn.inputStream.bufferedReader(StandardCharsets.UTF_8).use { it.readText() }
            } finally {
                conn.disconnect()
            }
        }
}

class DirectApkOtaUpdater(
    private val manifestUrl: String = "https://obdai.frkqr.com/version.json",
    private val transport: OtaManifestTransport = HttpUrlOtaManifestTransport(),
    private val json: Json = Json { ignoreUnknownKeys = true }
) {
    suspend fun checkForDirectUpdate(installedVersionCode: Int): OtaUpdateCheckResult {
        val raw = transport.fetchManifestJson(manifestUrl)
        val manifest = json.decodeFromString<DirectApkReleaseManifest>(raw)
        require(manifest.appId == "com.frkqr.obdai") {
            "Rejected OTA manifest for unexpected applicationId ${manifest.appId}"
        }
        require(manifest.apkDownloadUrl.startsWith("https://")) {
            "Direct APK download URL must use HTTPS."
        }
        return OtaUpdateCheckResult(
            updateAvailable = manifest.versionCode > installedVersionCode,
            currentVersionCode = installedVersionCode,
            latestManifest = manifest
        )
    }

    fun verifyDownloadedApkSha256(apkBytes: ByteArray, expectedSha256Hex: String): Boolean {
        val digest = MessageDigest.getInstance("SHA-256").digest(apkBytes)
        val actualHex = buildString(digest.size * 2) {
            for (b in digest) {
                append(((b.toInt() and 0xFF).toString(16)).padStart(2, '0'))
            }
        }
        return actualHex.equals(expectedSha256Hex.trim(), ignoreCase = true)
    }
}
