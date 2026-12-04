package com.frkqr.obdai.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

@Serializable
data class AuthenticatedSupabaseUser(
    val id: String = "",
    val email: String = "",
    @SerialName("user_metadata")
    val userMetadata: JsonObject? = null
) {
    fun resolveDisplayName(): String {
        val rawName = userMetadata?.get("full_name")?.jsonPrimitive?.contentOrNull?.trim()
            ?: userMetadata?.get("name")?.jsonPrimitive?.contentOrNull?.trim()
        if (!rawName.isNullOrBlank()) return rawName
        return email.substringBefore('@').ifBlank { "Conductor obdAI" }
    }
}

@Serializable
data class SupabaseAuthSession(
    @SerialName("access_token")
    val accessToken: String,
    @SerialName("refresh_token")
    val refreshToken: String = "",
    val user: AuthenticatedSupabaseUser = AuthenticatedSupabaseUser()
)

sealed interface SignUpOutcome {
    data class Authenticated(val session: SupabaseAuthSession) : SignUpOutcome
    data class PendingEmailConfirmation(val email: String, val userId: String) : SignUpOutcome
}

data class OAuthCallbackPayload(
    val authCode: String? = null,
    val accessToken: String? = null,
    val refreshToken: String? = null,
    val errorDescription: String? = null
)

@Serializable
data class TenantSummaryDto(
    val id: String,
    val name: String,
    val slug: String,
    @SerialName("tenant_type")
    val tenantType: String
)

@Serializable
data class TenantMembershipRowDto(
    val role: String,
    val tenants: TenantSummaryDto? = null
)

@Serializable
data class TenantAiCredentialRowDto(
    val provider: String,
    @SerialName("default_model")
    val defaultModel: String? = null
)

@Serializable
data class VehicleManualRowDto(
    val id: String,
    val title: String,
    @SerialName("page_count")
    val pageCount: Int? = null,
    @SerialName("indexing_status")
    val indexingStatus: String = "pending",
    @SerialName("storage_object_path")
    val storageObjectPath: String = ""
)

class SupabaseMultiTenantPortalClient(
    supabaseBaseUrl: String,
    private val publishableKey: String,
    private val json: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }
) {
    private val baseUrl = supabaseBaseUrl.trimEnd('/')

    companion object {
        const val NATIVE_OAUTH_REDIRECT_URI = "com.frkqr.obdai://auth-callback"
        const val EMAIL_CONFIRM_REDIRECT_URL = "https://obdai.frkqr.com/auth/confirmed"

        fun buildSignUpPath(redirectUrl: String = EMAIL_CONFIRM_REDIRECT_URL): String {
            val encoded = URLEncoder.encode(redirectUrl, StandardCharsets.UTF_8.name())
            return "/auth/v1/signup?redirect_to=$encoded"
        }

        fun sanitizeStorageFileName(rawFileName: String): String {
            val sb = StringBuilder(rawFileName.length)
            for (ch in rawFileName.trim()) {
                val safe = when {
                    ch.isLetterOrDigit() || ch == '.' || ch == '-' || ch == '_' -> ch
                    else -> '_'
                }
                sb.append(safe)
            }
            val base = sb.toString().trim('_').ifEmpty { "manual_vehiculo.pdf" }
            return if (base.endsWith(".pdf", ignoreCase = true)) base else "$base.pdf"
        }

        fun generatePkceCodeVerifier(): String {
            val bytes = ByteArray(32)
            SecureRandom().nextBytes(bytes)
            return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
        }

        fun computePkceS256Challenge(codeVerifier: String): String {
            val digest = MessageDigest.getInstance("SHA-256")
                .digest(codeVerifier.toByteArray(StandardCharsets.US_ASCII))
            return Base64.getUrlEncoder().withoutPadding().encodeToString(digest)
        }

        fun parseSignUpResponse(rawJson: String, fallbackEmail: String, parser: Json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
            explicitNulls = false
        }): SignUpOutcome {
            val root = parser.parseToJsonElement(rawJson).jsonObject
            val accessToken = root["access_token"]?.jsonPrimitive?.contentOrNull
            if (!accessToken.isNullOrBlank()) {
                return SignUpOutcome.Authenticated(parser.decodeFromString<SupabaseAuthSession>(rawJson))
            }
            val userObj = root["user"]?.jsonObject ?: root
            val userId = userObj["id"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val email = userObj["email"]?.jsonPrimitive?.contentOrNull ?: fallbackEmail.trim()
            return SignUpOutcome.PendingEmailConfirmation(email = email, userId = userId)
        }

        fun parseOAuthCallbackUri(rawUri: String): OAuthCallbackPayload {
            val uri = URI.create(rawUri)
            val queryParams = decodeParams(uri.rawQuery)
            val fragmentParams = decodeParams(uri.rawFragment)

            val err = fragmentParams["error_description"]
                ?: queryParams["error_description"]
                ?: fragmentParams["error"]
                ?: queryParams["error"]

            return OAuthCallbackPayload(
                authCode = queryParams["code"] ?: fragmentParams["code"],
                accessToken = fragmentParams["access_token"] ?: queryParams["access_token"],
                refreshToken = fragmentParams["refresh_token"] ?: queryParams["refresh_token"],
                errorDescription = err
            )
        }

        private fun decodeParams(raw: String?): Map<String, String> {
            if (raw.isNullOrBlank()) return emptyMap()
            return raw.split('&').mapNotNull { pair ->
                if (pair.isBlank()) return@mapNotNull null
                val eq = pair.indexOf('=')
                if (eq < 0) {
                    URLDecoder.decode(pair, StandardCharsets.UTF_8.name()) to ""
                } else {
                    val k = URLDecoder.decode(pair.substring(0, eq), StandardCharsets.UTF_8.name())
                    val v = URLDecoder.decode(pair.substring(eq + 1), StandardCharsets.UTF_8.name())
                    k to v
                }
            }.toMap()
        }
    }

    fun buildGoogleOAuthAuthorizeUrl(
        codeChallenge: String,
        redirectUri: String = NATIVE_OAUTH_REDIRECT_URI
    ): String {
        val encodedRedirect = URLEncoder.encode(redirectUri, StandardCharsets.UTF_8.name())
        return "$baseUrl/auth/v1/authorize" +
            "?provider=google" +
            "&redirect_to=$encodedRedirect" +
            "&code_challenge=$codeChallenge" +
            "&code_challenge_method=s256"
    }

    suspend fun isGoogleOAuthEnabled(): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val resp = executeJsonRequest(
                method = "GET",
                path = "/auth/v1/settings",
                bearerToken = null,
                bodyJson = null
            )
            val root = json.parseToJsonElement(resp).jsonObject
            root["external"]?.jsonObject?.get("google")?.jsonPrimitive?.booleanOrNull == true
        }.getOrDefault(false)
    }

    suspend fun signInWithEmailPassword(email: String, password: String): SupabaseAuthSession =
        withContext(Dispatchers.IO) {
            val payload = buildJsonObject {
                put("email", JsonPrimitive(email.trim()))
                put("password", JsonPrimitive(password))
            }.toString()

            val resp = executeJsonRequest(
                method = "POST",
                path = "/auth/v1/token?grant_type=password",
                bearerToken = null,
                bodyJson = payload
            )
            json.decodeFromString<SupabaseAuthSession>(resp)
        }

    suspend fun refreshSession(refreshToken: String): SupabaseAuthSession =
        withContext(Dispatchers.IO) {
            val payload = buildJsonObject {
                put("refresh_token", JsonPrimitive(refreshToken.trim()))
            }.toString()

            val resp = executeJsonRequest(
                method = "POST",
                path = "/auth/v1/token?grant_type=refresh_token",
                bearerToken = null,
                bodyJson = payload
            )
            json.decodeFromString<SupabaseAuthSession>(resp)
        }

    suspend fun exchangePkceAuthCode(authCode: String, codeVerifier: String): SupabaseAuthSession =
        withContext(Dispatchers.IO) {
            val payload = buildJsonObject {
                put("auth_code", JsonPrimitive(authCode.trim()))
                put("code_verifier", JsonPrimitive(codeVerifier.trim()))
            }.toString()

            val resp = executeJsonRequest(
                method = "POST",
                path = "/auth/v1/token?grant_type=pkce",
                bearerToken = null,
                bodyJson = payload
            )
            json.decodeFromString<SupabaseAuthSession>(resp)
        }

    suspend fun fetchCurrentUser(bearerToken: String): AuthenticatedSupabaseUser =
        withContext(Dispatchers.IO) {
            val resp = executeJsonRequest(
                method = "GET",
                path = "/auth/v1/user",
                bearerToken = bearerToken,
                bodyJson = null
            )
            json.decodeFromString<AuthenticatedSupabaseUser>(resp)
        }

    suspend fun signUpAutoProvisionTenant(
        email: String,
        password: String,
        fullName: String,
        tenantType: String = "personal",
        tenantName: String = ""
    ): SignUpOutcome = withContext(Dispatchers.IO) {
        val payload = buildJsonObject {
            put("email", JsonPrimitive(email.trim()))
            put("password", JsonPrimitive(password))
            put(
                "data",
                buildJsonObject {
                    put("full_name", JsonPrimitive(fullName.trim()))
                    put("tenant_type", JsonPrimitive(tenantType))
                    if (tenantName.isNotBlank()) {
                        put("tenant_name", JsonPrimitive(tenantName.trim()))
                    }
                }
            )
        }.toString()

        val resp = executeJsonRequest(
            method = "POST",
            path = buildSignUpPath(),
            bearerToken = null,
            bodyJson = payload
        )
        parseSignUpResponse(rawJson = resp, fallbackEmail = email, parser = json)
    }

    suspend fun listActiveTenants(bearerToken: String): List<Pair<TenantSummaryDto, String>> =
        withContext(Dispatchers.IO) {
            val resp = executeJsonRequest(
                method = "GET",
                path = "/rest/v1/tenant_members?select=role,tenants(id,name,slug,tenant_type)&is_active=eq.true",
                bearerToken = bearerToken,
                bodyJson = null
            )
            val rows = json.decodeFromString<List<TenantMembershipRowDto>>(resp)
            rows.mapNotNull { row -> row.tenants?.let { it to row.role } }
        }

    suspend fun listEnabledTenantAiCredentials(
        bearerToken: String,
        tenantId: String
    ): List<TenantAiCredentialRowDto> = withContext(Dispatchers.IO) {
        val resp = executeJsonRequest(
            method = "GET",
            path = "/rest/v1/tenant_ai_credentials?select=provider,default_model&tenant_id=eq.$tenantId&is_enabled=eq.true&order=updated_at.desc",
            bearerToken = bearerToken,
            bodyJson = null
        )
        json.decodeFromString<List<TenantAiCredentialRowDto>>(resp)
    }

    suspend fun createOrganizationTenant(
        bearerToken: String,
        name: String,
        slug: String,
        tenantType: String
    ): String = withContext(Dispatchers.IO) {
        val payload = buildJsonObject {
            put("p_name", JsonPrimitive(name.trim()))
            put("p_slug", JsonPrimitive(slug.trim().lowercase()))
            put("p_tenant_type", JsonPrimitive(tenantType))
        }.toString()

        executeJsonRequest(
            method = "POST",
            path = "/rest/v1/rpc/create_organization_tenant",
            bearerToken = bearerToken,
            bodyJson = payload
        ).trim().trim('"')
    }

    suspend fun upsertTenantByokCredentialInVault(
        bearerToken: String,
        tenantId: String,
        providerWire: String,
        rawApiKey: String,
        defaultModel: String?,
        label: String
    ): String = withContext(Dispatchers.IO) {
        val payload = buildJsonObject {
            put("p_tenant_id", JsonPrimitive(tenantId))
            put("p_provider", JsonPrimitive(providerWire.lowercase()))
            put("p_raw_api_key", JsonPrimitive(rawApiKey.trim()))
            if (!defaultModel.isNullOrBlank()) {
                put("p_default_model", JsonPrimitive(defaultModel.trim()))
            }
            put("p_label", JsonPrimitive(label.trim()))
        }.toString()

        executeJsonRequest(
            method = "POST",
            path = "/rest/v1/rpc/upsert_tenant_ai_credential",
            bearerToken = bearerToken,
            bodyJson = payload
        ).trim().trim('"')
    }

    suspend fun listTenantManuals(
        bearerToken: String,
        tenantId: String
    ): List<VehicleManualRowDto> = withContext(Dispatchers.IO) {
        val resp = executeJsonRequest(
            method = "GET",
            path = "/rest/v1/vehicle_manuals?select=id,title,page_count,indexing_status,storage_object_path&tenant_id=eq.$tenantId&order=created_at.desc",
            bearerToken = bearerToken,
            bodyJson = null
        )
        json.decodeFromString<List<VehicleManualRowDto>>(resp)
    }

    suspend fun triggerAutomaticManualIndexing(
        bearerToken: String,
        tenantId: String,
        manualId: String
    ): Int = withContext(Dispatchers.IO) {
        val payload = buildJsonObject {
            put("mode", JsonPrimitive("index_vehicle_manual"))
            put("tenantId", JsonPrimitive(tenantId))
            put("manualId", JsonPrimitive(manualId))
        }.toString()

        val resp = executeJsonRequest(
            method = "POST",
            path = "/functions/v1/obdai-copilot",
            bearerToken = bearerToken,
            bodyJson = payload
        )
        val obj = json.parseToJsonElement(resp).jsonObject
        obj["chunksIndexed"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 0
    }

    suspend fun deleteTenantManual(
        bearerToken: String,
        tenantId: String,
        manualId: String,
        storageObjectPath: String
    ) = withContext(Dispatchers.IO) {
        executeJsonRequest(
            method = "DELETE",
            path = "/rest/v1/vehicle_manuals?id=eq.$manualId&tenant_id=eq.$tenantId",
            bearerToken = bearerToken,
            bodyJson = null
        )
        if (storageObjectPath.isNotBlank()) {
            runCatching {
                executeJsonRequest(
                    method = "DELETE",
                    path = "/storage/v1/object/vehicle-manuals/$storageObjectPath",
                    bearerToken = bearerToken,
                    bodyJson = null
                )
            }
        }
    }

    suspend fun uploadVehicleManualPdf(
        bearerToken: String,
        tenantId: String,
        vehicleId: String?,
        fileName: String,
        manualTitle: String,
        pdfBytes: ByteArray
    ): VehicleManualRowDto = withContext(Dispatchers.IO) {
        val cleanFile = sanitizeStorageFileName(fileName)
        val folder = vehicleId ?: "shared"
        val objectPath = "$tenantId/$folder/$cleanFile"

        val uploadConn = (URI.create("$baseUrl/storage/v1/object/vehicle-manuals/$objectPath").toURL()
            .openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15_000
            readTimeout = 45_000
            doOutput = true
            setRequestProperty("apikey", publishableKey)
            setRequestProperty("Authorization", "Bearer $bearerToken")
            setRequestProperty("Content-Type", "application/pdf")
            setRequestProperty("x-upsert", "true")
        }
        try {
            uploadConn.outputStream.use { out ->
                out.write(pdfBytes)
                out.flush()
            }
            val status = uploadConn.responseCode
            if (status !in 200..299) {
                val err = uploadConn.errorStream?.bufferedReader()?.readText().orEmpty()
                throw IllegalStateException("Storage upload failed ($status): $err")
            }
        } finally {
            uploadConn.disconnect()
        }

        val metadataBody = buildJsonObject {
            put("tenant_id", JsonPrimitive(tenantId))
            if (vehicleId != null) put("vehicle_id", JsonPrimitive(vehicleId))
            put("manual_kind", JsonPrimitive("service_workshop_manual"))
            put("title", JsonPrimitive(manualTitle.trim().ifBlank { cleanFile.removeSuffix(".pdf") }))
            put("storage_object_path", JsonPrimitive(objectPath))
            put("indexing_status", JsonPrimitive("pending"))
        }.toString()

        val insertedJson = executeJsonRequest(
            method = "POST",
            path = "/rest/v1/vehicle_manuals?select=id,title,page_count,indexing_status,storage_object_path",
            bearerToken = bearerToken,
            bodyJson = metadataBody,
            preferHeader = "return=representation"
        )
        val created = json.decodeFromString<List<VehicleManualRowDto>>(insertedJson).first()
        runCatching {
            triggerAutomaticManualIndexing(
                bearerToken = bearerToken,
                tenantId = tenantId,
                manualId = created.id
            )
        }
        listTenantManuals(bearerToken, tenantId).firstOrNull { it.id == created.id } ?: created
    }

    private fun executeJsonRequest(
        method: String,
        path: String,
        bearerToken: String?,
        bodyJson: String?,
        preferHeader: String? = null
    ): String {
        val conn = (URI.create("$baseUrl$path").toURL().openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 12_000
            readTimeout = 25_000
            setRequestProperty("apikey", publishableKey)
            setRequestProperty("Accept", "application/json")
            if (!bearerToken.isNullOrBlank()) {
                setRequestProperty("Authorization", "Bearer $bearerToken")
            }
            if (!preferHeader.isNullOrBlank()) {
                setRequestProperty("Prefer", preferHeader)
            }
            if (bodyJson != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
            }
        }

        try {
            if (bodyJson != null) {
                OutputStreamWriter(conn.outputStream, StandardCharsets.UTF_8).use { writer ->
                    writer.write(bodyJson)
                    writer.flush()
                }
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader(StandardCharsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                throw IllegalStateException("Supabase HTTP $code on $path: $text")
            }
            return text
        } finally {
            conn.disconnect()
        }
    }
}
