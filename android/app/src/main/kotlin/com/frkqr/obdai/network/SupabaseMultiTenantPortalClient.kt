package com.frkqr.obdai.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URI
import java.nio.charset.StandardCharsets

@Serializable
data class AuthenticatedSupabaseUser(
    val id: String,
    val email: String = ""
)

@Serializable
data class SupabaseAuthSession(
    @SerialName("access_token")
    val accessToken: String,
    @SerialName("refresh_token")
    val refreshToken: String = "",
    val user: AuthenticatedSupabaseUser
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

    suspend fun signUpAutoProvisionTenant(
        email: String,
        password: String,
        fullName: String,
        tenantType: String = "personal",
        tenantName: String = ""
    ): SupabaseAuthSession = withContext(Dispatchers.IO) {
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
            path = "/auth/v1/signup",
            bearerToken = null,
            bodyJson = payload
        )
        json.decodeFromString<SupabaseAuthSession>(resp)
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

    suspend fun uploadVehicleManualPdf(
        bearerToken: String,
        tenantId: String,
        vehicleId: String?,
        fileName: String,
        manualTitle: String,
        pdfBytes: ByteArray
    ): String = withContext(Dispatchers.IO) {
        val cleanFile = fileName.replace(' ', '_')
        val folder = vehicleId ?: "shared"
        val objectPath = "$tenantId/$folder/$cleanFile"

        val uploadConn = (URI.create("$baseUrl/storage/v1/object/vehicle-manuals/$objectPath").toURL()
            .openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15_000
            readTimeout = 30_000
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
            put("title", JsonPrimitive(manualTitle.trim()))
            put("storage_object_path", JsonPrimitive(objectPath))
            put("indexing_status", JsonPrimitive("pending"))
        }.toString()

        executeJsonRequest(
            method = "POST",
            path = "/rest/v1/vehicle_manuals",
            bearerToken = bearerToken,
            bodyJson = metadataBody,
            preferHeader = "return=minimal"
        )
        objectPath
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
