package com.frkqr.obdai.ui.viewmodel

import android.content.Context
import android.content.Intent
import android.util.Base64
import com.frkqr.obdai.BuildConfig
import com.frkqr.obdai.data.local.SpanishOfflineDtcCatalog
import com.frkqr.obdai.engine.clear.DtcClearExecutionResult
import com.frkqr.obdai.engine.clear.Mode04ClearGateResult
import com.frkqr.obdai.engine.clear.Mode04ClearSafetyRequest
import com.frkqr.obdai.engine.clear.SafeDtcClearCoordinator
import com.frkqr.obdai.engine.model.CopilotProviderId
import com.frkqr.obdai.engine.model.CopilotTurnRequest
import com.frkqr.obdai.engine.model.CopilotVisionAttachment
import com.frkqr.obdai.engine.model.DetectedFaultRecord
import com.frkqr.obdai.engine.model.DtcCategory
import com.frkqr.obdai.engine.model.DtcExplanationModalPayload
import com.frkqr.obdai.engine.model.EngineOperatingRegime
import com.frkqr.obdai.engine.model.FullVehicleScanReport
import com.frkqr.obdai.engine.model.LiveTelemetrySnapshot
import com.frkqr.obdai.engine.model.ScannerExecutionProfile
import com.frkqr.obdai.engine.model.ScannerTransportKind
import com.frkqr.obdai.engine.model.WizardStateSnapshotPayload
import com.frkqr.obdai.engine.voice.ObdAiCopilotClient
import com.frkqr.obdai.hardware.AutoScannerDiscoveryEngine
import com.frkqr.obdai.hardware.DiscoveredObdScanner
import com.frkqr.obdai.hardware.ScannerConnectionTarget
import com.frkqr.obdai.hardware.UniversalScannerConnectionManager
import com.frkqr.obdai.hardware.WifiObdEndpoint
import com.frkqr.obdai.network.SignUpOutcome
import com.frkqr.obdai.network.SupabaseAuthSession
import com.frkqr.obdai.network.SupabaseMultiTenantPortalClient
import com.frkqr.obdai.network.TenantSummaryDto
import com.frkqr.obdai.network.VehicleManualRowDto
import com.frkqr.obdai.ota.DirectApkOtaUpdater
import com.frkqr.obdai.ota.DirectApkReleaseManifest
import com.frkqr.obdai.security.AndroidKeystoreSecretStore
import com.frkqr.obdai.service.CabinCopilotLifecycleStatus
import com.frkqr.obdai.service.CabinRuntimeDependencyRegistry
import com.frkqr.obdai.service.CabinVoiceLiveStateBus
import com.frkqr.obdai.service.CopilotCabinForegroundService
import com.frkqr.obdai.sync.OfflineFirstDiagnosticRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.encodeToJsonElement

enum class CockpitBottomTab {
    COCKPIT_LIVE,
    DIVIDED_DTCS,
    USED_CAR_AUDIT,
    BYOK_AND_VIN
}

data class CockpitMasterUiState(
    val hasEnteredWorkspace: Boolean = false,
    val isAuthenticated: Boolean = false,
    val isAuthBusy: Boolean = false,
    val isRegistrationModalOpen: Boolean = false,
    val pendingEmailConfirmationAddress: String? = null,
    val googleOAuthAvailableOnServer: Boolean? = null,
    val userEmail: String = "",
    val userDisplayName: String = "",
    val userId: String = "",
    val bearerToken: String = "",
    val availableTenants: List<Pair<TenantSummaryDto, String>> = emptyList(),
    val activeTenant: TenantSummaryDto? = null,
    val activeTenantRole: String = "owner",
    val activeVehicleId: String? = null,
    val selectedTab: CockpitBottomTab = CockpitBottomTab.COCKPIT_LIVE,

    // Universal Auto-Discovery & Live Telemetry
    val selectedTransport: ScannerTransportKind = ScannerTransportKind.BLE_GATT,
    val scannerAddressInput: String = "",
    val isScannerDiscoverySheetOpen: Boolean = false,
    val isScanningNearbyAdapters: Boolean = false,
    val discoveredScanners: List<DiscoveredObdScanner> = emptyList(),
    val connectedScannerName: String? = null,
    val showAdvancedManualScanner: Boolean = false,
    val scannerProfile: ScannerExecutionProfile? = null,
    val isConnectingScanner: Boolean = false,
    val isRunningFullScan: Boolean = false,
    val latestScanReport: FullVehicleScanReport? = null,
    val latestScanSessionId: String? = null,
    val liveTelemetry: LiveTelemetrySnapshot = LiveTelemetrySnapshot(),
    val operatingRegime: EngineOperatingRegime = EngineOperatingRegime.KOEO_SWITCH_ON,

    // Screen-Locked Cabin Voice & Engine Bay Camera
    val screenLockedVoiceEnabled: Boolean = false,
    val cabinVoiceStatus: CabinCopilotLifecycleStatus = CabinCopilotLifecycleStatus.STOPPED,
    val liveUserTranscript: String? = null,
    val latestCopilotMessageEs: String? = null,
    val isCopilotThinking: Boolean = false,

    // Divided Fault Codes -> [ Ver ] Modal -> [ Indicaciones para reparar ] 2-Phase Wizard
    val selectedDtcCategoryFilter: DtcCategory = DtcCategory.MODE_03_ACTIVE,
    val selectedFaultForModal: DetectedFaultRecord? = null,
    val activeDtcModalPayload: DtcExplanationModalPayload? = null,
    val isWizardSheetOpen: Boolean = false,
    val activeWizard: WizardStateSnapshotPayload? = null,

    // Safe Mode 04 Clear Dialog
    val isMode04DialogOpen: Boolean = false,
    val ignitionKoeoConfirmedByUser: Boolean = true,
    val userAcknowledgedReadinessReset: Boolean = false,
    val latestClearResult: DtcClearExecutionResult? = null,

    // BYOK, Manuals, OTA & VIN
    val selectedProvider: CopilotProviderId = CopilotProviderId.GEMINI,
    val selectedModelInput: String = "",
    val uploadedManuals: List<VehicleManualRowDto> = emptyList(),
    val isUploadingManual: Boolean = false,
    val availableOtaUpdate: DirectApkReleaseManifest? = null,
    val statusBannerMessage: String? = null,
    val errorBannerMessage: String? = null
) {
    fun evaluateCurrentMode04SafetyGate(): Mode04ClearGateResult =
        SafeDtcClearCoordinator.validateSafetyGate(
            Mode04ClearSafetyRequest(
                engineRpm = liveTelemetry.engineRpm,
                ignitionKoeo = ignitionKoeoConfirmedByUser,
                userAcknowledgedReadinessReset = userAcknowledgedReadinessReset,
                preClearSnapshotCaptured = latestScanReport != null
            )
        )
}

class ObdAiCockpitController(
    private val portalClient: SupabaseMultiTenantPortalClient = SupabaseMultiTenantPortalClient(
        supabaseBaseUrl = BuildConfig.SUPABASE_URL,
        publishableKey = BuildConfig.SUPABASE_PUBLISHABLE_KEY
    ),
    private val copilotClient: ObdAiCopilotClient = ObdAiCopilotClient(
        supabaseBaseUrl = BuildConfig.SUPABASE_URL,
        supabasePublishableKey = BuildConfig.SUPABASE_PUBLISHABLE_KEY
    ),
    private val scannerManager: UniversalScannerConnectionManager? = null,
    private val discoveryEngine: AutoScannerDiscoveryEngine? = null,
    private val offlineRepository: OfflineFirstDiagnosticRepository? = null,
    private val keystoreStore: AndroidKeystoreSecretStore? = null,
    private val otaUpdater: DirectApkOtaUpdater = DirectApkOtaUpdater(BuildConfig.OTA_MANIFEST_URL),
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
) {
    companion object {
        private const val KEY_ACCESS_TOKEN = "supabase_access_token"
        private const val KEY_REFRESH_TOKEN = "supabase_refresh_token"
        private const val KEY_PKCE_VERIFIER = "oauth_pkce_verifier"
        private const val KEY_SELECTED_PROVIDER = "selected_ai_provider"
    }

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; explicitNulls = false }
    private val _state = MutableStateFlow(CockpitMasterUiState())
    val state: StateFlow<CockpitMasterUiState> = _state.asStateFlow()

    init {
        val savedProvRaw = keystoreStore?.getSecret(KEY_SELECTED_PROVIDER)?.uppercase()
        val savedProv = CopilotProviderId.entries.firstOrNull { it.name == savedProvRaw }
        if (savedProv != null) {
            _state.update { it.copy(selectedProvider = savedProv) }
        }

        CabinRuntimeDependencyRegistry.liveSnapshotProvider = {
            _state.value.liveTelemetry
        }

        scope.launch {
            CabinVoiceLiveStateBus.state.collect { voiceState ->
                _state.update { cur ->
                    val liveHeard = voiceState.partialTranscript ?: voiceState.lastUserTranscript
                    cur.copy(
                        cabinVoiceStatus = voiceState.status,
                        screenLockedVoiceEnabled = voiceState.status != CabinCopilotLifecycleStatus.STOPPED,
                        isCopilotThinking = voiceState.status == CabinCopilotLifecycleStatus.THINKING_COPILOT || cur.isCopilotThinking && voiceState.status == CabinCopilotLifecycleStatus.STOPPED,
                        liveUserTranscript = liveHeard ?: cur.liveUserTranscript,
                        latestCopilotMessageEs = voiceState.lastAssistantReply ?: cur.latestCopilotMessageEs,
                        activeWizard = voiceState.activeWizard ?: cur.activeWizard,
                        errorBannerMessage = if (voiceState.status == CabinCopilotLifecycleStatus.ERROR_RECOVERABLE && !voiceState.lastErrorMessage.isNullOrBlank()) {
                            voiceState.lastErrorMessage
                        } else {
                            cur.errorBannerMessage
                        }
                    )
                }
            }
        }
    }

    fun dismissBanners() {
        _state.update { it.copy(errorBannerMessage = null, statusBannerMessage = null) }
    }

    fun selectTab(tab: CockpitBottomTab) {
        _state.update { it.copy(selectedTab = tab, errorBannerMessage = null) }
    }

    fun enterLocalOfflineMode() {
        _state.update {
            it.copy(
                hasEnteredWorkspace = true,
                isRegistrationModalOpen = false,
                errorBannerMessage = null,
                statusBannerMessage = "Modo local activo (escáner sin nube)"
            )
        }
    }

    fun openRegistrationModal() {
        _state.update {
            it.copy(
                isRegistrationModalOpen = true,
                pendingEmailConfirmationAddress = null,
                errorBannerMessage = null
            )
        }
    }

    fun closeRegistrationModal() {
        _state.update {
            it.copy(
                isRegistrationModalOpen = false,
                pendingEmailConfirmationAddress = null
            )
        }
    }

    fun selectActiveTenant(tenant: TenantSummaryDto, role: String) {
        _state.update {
            it.copy(
                activeTenant = tenant,
                activeTenantRole = role,
                statusBannerMessage = "Espacio activo: ${tenant.name}"
            )
        }
        val tok = _state.value.bearerToken
        if (tok.isNotBlank()) {
            scope.launch {
                syncActiveVaultProviderForTenant(tok, tenant.id)
                syncTenantManuals(tok, tenant.id)
            }
        }
    }

    private suspend fun syncTenantManuals(bearerToken: String, tenantId: String) {
        val manuals = runCatching { portalClient.listTenantManuals(bearerToken, tenantId) }
            .getOrDefault(emptyList())
        _state.update { it.copy(uploadedManuals = manuals) }

        val pending = manuals.filter { it.indexingStatus.equals("pending", ignoreCase = true) }
        if (pending.isNotEmpty()) {
            for (m in pending) {
                runCatching { portalClient.triggerAutomaticManualIndexing(bearerToken, tenantId, m.id) }
            }
            val refreshed = runCatching { portalClient.listTenantManuals(bearerToken, tenantId) }
                .getOrDefault(manuals)
            _state.update { it.copy(uploadedManuals = refreshed) }
        }
    }

    private suspend fun syncActiveVaultProviderForTenant(bearerToken: String, tenantId: String) {
        val creds = runCatching { portalClient.listEnabledTenantAiCredentials(bearerToken, tenantId) }
            .getOrDefault(emptyList())
        val top = creds.firstOrNull() ?: return
        val matched = CopilotProviderId.entries.firstOrNull {
            it.name.equals(top.provider.trim(), ignoreCase = true)
        } ?: return
        keystoreStore?.putSecret(KEY_SELECTED_PROVIDER, matched.name)
        _state.update {
            it.copy(
                selectedProvider = matched,
                selectedModelInput = top.defaultModel.orEmpty()
            )
        }
    }

    fun injectScanReportAndLiveState(
        report: FullVehicleScanReport,
        sessionId: String? = "local-scan-session"
    ) {
        _state.update {
            it.copy(
                latestScanReport = report,
                latestScanSessionId = sessionId,
                liveTelemetry = report.liveSnapshot,
                operatingRegime = report.operatingRegime
            )
        }
    }

    fun updateLiveEngineRpm(rpm: Double, koeoSwitchOn: Boolean = true) {
        _state.update { cur ->
            cur.copy(
                liveTelemetry = cur.liveTelemetry.copy(engineRpm = rpm),
                ignitionKoeoConfirmedByUser = koeoSwitchOn
            )
        }
    }

    fun restorePersistedSession() {
        val store = keystoreStore ?: return
        val refreshToken = store.getSecret(KEY_REFRESH_TOKEN)
        val accessToken = store.getSecret(KEY_ACCESS_TOKEN)
        if (refreshToken.isNullOrBlank() && accessToken.isNullOrBlank()) return

        scope.launch {
            _state.update { it.copy(isAuthBusy = true) }
            runCatching {
                val session = if (!refreshToken.isNullOrBlank()) {
                    portalClient.refreshSession(refreshToken)
                } else {
                    val tok = accessToken.orEmpty()
                    val user = portalClient.fetchCurrentUser(tok)
                    SupabaseAuthSession(accessToken = tok, refreshToken = "", user = user)
                }
                applyAuthenticatedSession(session)
            }.onFailure {
                // Expired or revoked session -> stay cleanly on login gate
                store.removeSecret(KEY_ACCESS_TOKEN)
                store.removeSecret(KEY_REFRESH_TOKEN)
                _state.update { it.copy(isAuthBusy = false) }
            }
        }
    }

    fun signIn(email: String, password: String) {
        if (email.isBlank() || password.length < 6) {
            _state.update { it.copy(errorBannerMessage = "Ingresa tu correo y contraseña (mín. 6 caracteres).") }
            return
        }
        scope.launch {
            _state.update { it.copy(isAuthBusy = true, errorBannerMessage = null) }
            runCatching {
                val auth = portalClient.signInWithEmailPassword(email, password)
                applyAuthenticatedSession(auth)
            }.onFailure { err ->
                _state.update {
                    it.copy(
                        isAuthBusy = false,
                        errorBannerMessage = humanizeAuthError(err.message)
                    )
                }
            }
        }
    }

    fun signUpNewAccount(
        email: String,
        password: String,
        fullName: String,
        tenantType: String,
        tenantName: String
    ) {
        if (fullName.isBlank() || email.isBlank() || password.length < 8) {
            _state.update {
                it.copy(errorBannerMessage = "Completa nombre, correo válido y contraseña de al menos 8 caracteres.")
            }
            return
        }
        scope.launch {
            _state.update { it.copy(isAuthBusy = true, errorBannerMessage = null) }
            runCatching {
                when (
                    val outcome = portalClient.signUpAutoProvisionTenant(
                        email = email,
                        password = password,
                        fullName = fullName,
                        tenantType = tenantType,
                        tenantName = tenantName
                    )
                ) {
                    is SignUpOutcome.Authenticated -> applyAuthenticatedSession(outcome.session)
                    is SignUpOutcome.PendingEmailConfirmation -> {
                        _state.update {
                            it.copy(
                                isAuthBusy = false,
                                pendingEmailConfirmationAddress = outcome.email,
                                statusBannerMessage = "Cuenta creada. Revisa tu correo para confirmarla."
                            )
                        }
                    }
                }
            }.onFailure { err ->
                _state.update {
                    it.copy(
                        isAuthBusy = false,
                        errorBannerMessage = humanizeAuthError(err.message)
                    )
                }
            }
        }
    }

    fun startGoogleSignIn(onLaunchExternalUrl: (String) -> Unit) {
        scope.launch {
            _state.update { it.copy(isAuthBusy = true, errorBannerMessage = null) }
            val enabled = portalClient.isGoogleOAuthEnabled()
            _state.update { it.copy(googleOAuthAvailableOnServer = enabled, isAuthBusy = false) }
            if (!enabled) {
                _state.update {
                    it.copy(
                        errorBannerMessage = "Falta activar 'Google' en Supabase Auth -> Providers (Client ID + Redirect com.frkqr.obdai://auth-callback). Mientras tanto puedes crear tu cuenta con correo arriba."
                    )
                }
                return@launch
            }

            val verifier = SupabaseMultiTenantPortalClient.generatePkceCodeVerifier()
            val challenge = SupabaseMultiTenantPortalClient.computePkceS256Challenge(verifier)
            keystoreStore?.putSecret(KEY_PKCE_VERIFIER, verifier)
            val url = portalClient.buildGoogleOAuthAuthorizeUrl(challenge)
            onLaunchExternalUrl(url)
        }
    }

    fun handleOAuthCallbackUri(rawUri: String) {
        val parsed = runCatching { SupabaseMultiTenantPortalClient.parseOAuthCallbackUri(rawUri) }
            .getOrNull() ?: return

        if (!parsed.errorDescription.isNullOrBlank()) {
            _state.update {
                it.copy(isAuthBusy = false, errorBannerMessage = "Google Auth: ${parsed.errorDescription}")
            }
            return
        }

        scope.launch {
            _state.update { it.copy(isAuthBusy = true, errorBannerMessage = null) }
            runCatching {
                val session = when {
                    !parsed.authCode.isNullOrBlank() -> {
                        val verifier = keystoreStore?.getSecret(KEY_PKCE_VERIFIER)
                            ?: throw IllegalStateException("Falta verificador PKCE local para completar Google Sign-In.")
                        keystoreStore.removeSecret(KEY_PKCE_VERIFIER)
                        portalClient.exchangePkceAuthCode(parsed.authCode, verifier)
                    }
                    !parsed.accessToken.isNullOrBlank() -> {
                        val user = portalClient.fetchCurrentUser(parsed.accessToken)
                        SupabaseAuthSession(
                            accessToken = parsed.accessToken,
                            refreshToken = parsed.refreshToken.orEmpty(),
                            user = user
                        )
                    }
                    else -> throw IllegalStateException("Respuesta OAuth sin token ni código.")
                }
                applyAuthenticatedSession(session)
            }.onFailure { err ->
                _state.update {
                    it.copy(
                        isAuthBusy = false,
                        errorBannerMessage = err.message ?: "No se pudo completar acceso con Google"
                    )
                }
            }
        }
    }

    private suspend fun applyAuthenticatedSession(auth: SupabaseAuthSession) {
        keystoreStore?.putSecret(KEY_ACCESS_TOKEN, auth.accessToken)
        if (auth.refreshToken.isNotBlank()) {
            keystoreStore?.putSecret(KEY_REFRESH_TOKEN, auth.refreshToken)
        }
        val tenants = runCatching { portalClient.listActiveTenants(auth.accessToken) }
            .getOrDefault(emptyList())
        val primary = tenants.firstOrNull()
        _state.update {
            it.copy(
                hasEnteredWorkspace = true,
                isAuthenticated = true,
                isAuthBusy = false,
                isRegistrationModalOpen = false,
                pendingEmailConfirmationAddress = null,
                userEmail = auth.user.email,
                userDisplayName = auth.user.resolveDisplayName(),
                userId = auth.user.id,
                bearerToken = auth.accessToken,
                availableTenants = tenants,
                activeTenant = primary?.first,
                activeTenantRole = primary?.second ?: "owner",
                statusBannerMessage = "Conectado a ${primary?.first?.name ?: "tu espacio obdAI"}",
                errorBannerMessage = null
            )
        }
        if (primary != null) {
            syncActiveVaultProviderForTenant(auth.accessToken, primary.first.id)
            syncTenantManuals(auth.accessToken, primary.first.id)
        }
    }

    fun signOut() {
        keystoreStore?.removeSecret(KEY_ACCESS_TOKEN)
        keystoreStore?.removeSecret(KEY_REFRESH_TOKEN)
        _state.update {
            it.copy(
                hasEnteredWorkspace = false,
                isAuthenticated = false,
                isAuthBusy = false,
                userEmail = "",
                userDisplayName = "",
                userId = "",
                bearerToken = "",
                availableTenants = emptyList(),
                activeTenant = null,
                selectedTab = CockpitBottomTab.COCKPIT_LIVE,
                statusBannerMessage = null,
                errorBannerMessage = null
            )
        }
    }

    private fun humanizeAuthError(raw: String?): String {
        val msg = raw.orEmpty()
        return when {
            msg.contains("Invalid login credentials", ignoreCase = true) ->
                "Correo o contraseña incorrectos."
            msg.contains("Email not confirmed", ignoreCase = true) ->
                "Tu correo aún no ha sido confirmado. Revisa tu bandeja de entrada."
            msg.contains("User already registered", ignoreCase = true) ->
                "Este correo ya tiene una cuenta. Inicia sesión con él."
            msg.isBlank() -> "No se pudo conectar con obdAI Cloud."
            else -> msg
        }
    }

    fun openScannerDiscoveryAndScan() {
        _state.update {
            it.copy(
                isScannerDiscoverySheetOpen = true,
                isScanningNearbyAdapters = true,
                discoveredScanners = emptyList(),
                showAdvancedManualScanner = false,
                errorBannerMessage = null
            )
        }

        val engine = discoveryEngine
        if (engine == null) {
            _state.update { it.copy(isScanningNearbyAdapters = false) }
            return
        }

        scope.launch {
            val found = runCatching { engine.discoverAllScanners() }.getOrDefault(emptyList())
            _state.update {
                it.copy(
                    isScanningNearbyAdapters = false,
                    discoveredScanners = found
                )
            }
            // Auto-connect seamlessly if a single unambiguous OBD scanner was detected
            if (found.size == 1 && found.first().confidenceScore >= 80) {
                connectDiscoveredScanner(found.first())
            }
        }
    }

    fun retryScannerDiscovery() {
        openScannerDiscoveryAndScan()
    }

    fun closeScannerDiscoverySheet() {
        _state.update {
            it.copy(
                isScannerDiscoverySheetOpen = false,
                isScanningNearbyAdapters = false
            )
        }
    }

    fun toggleAdvancedManualScanner() {
        _state.update { it.copy(showAdvancedManualScanner = !it.showAdvancedManualScanner) }
    }

    fun connectDiscoveredScanner(scanner: DiscoveredObdScanner) {
        _state.update {
            it.copy(
                selectedTransport = scanner.transport,
                scannerAddressInput = scanner.address,
                connectedScannerName = scanner.displayName,
                isScannerDiscoverySheetOpen = false
            )
        }
        connectToTargetAndScan(scanner.target, friendlyName = scanner.displayName)
    }

    fun setScannerConnectionInput(transport: ScannerTransportKind, address: String) {
        _state.update { it.copy(selectedTransport = transport, scannerAddressInput = address) }
    }

    fun connectUniversalScannerAndScan() {
        val cur = _state.value
        val target = when (cur.selectedTransport) {
            ScannerTransportKind.BLUETOOTH_CLASSIC_SPP ->
                ScannerConnectionTarget.BluetoothClassic(cur.scannerAddressInput.trim())
            ScannerTransportKind.BLE_GATT ->
                ScannerConnectionTarget.BleUniversal(cur.scannerAddressInput.trim())
            ScannerTransportKind.WIFI_TCP -> {
                val host = cur.scannerAddressInput.substringBefore(':').ifBlank { "192.168.0.10" }
                val port = cur.scannerAddressInput.substringAfter(':', "35000").toIntOrNull() ?: 35000
                ScannerConnectionTarget.WifiTcp(WifiObdEndpoint(host, port))
            }
            ScannerTransportKind.USB_OTG ->
                ScannerConnectionTarget.UsbOtg()
        }
        _state.update { it.copy(isScannerDiscoverySheetOpen = false) }
        connectToTargetAndScan(target, friendlyName = cur.selectedTransport.name)
    }

    private fun connectToTargetAndScan(target: ScannerConnectionTarget, friendlyName: String) {
        val mgr = scannerManager ?: return
        scope.launch {
            _state.update {
                it.copy(
                    isConnectingScanner = true,
                    connectedScannerName = friendlyName,
                    errorBannerMessage = null,
                    statusBannerMessage = "Enlazando con $friendlyName..."
                )
            }
            runCatching {
                val runtime = mgr.connectAndHandshake(target)
                _state.update {
                    it.copy(
                        isConnectingScanner = false,
                        isRunningFullScan = true,
                        scannerProfile = runtime.executionProfile,
                        statusBannerMessage = "Escaneando módulos OBD-II / UDS..."
                    )
                }

                val report = runtime.scanOrchestrator.runFullDiagnosticSweep()
                val tenantId = _state.value.activeTenant?.id
                val vehId = _state.value.activeVehicleId ?: "local-vehicle-default"
                val sessionId = if (tenantId != null && offlineRepository != null) {
                    offlineRepository.persistScanReportOfflineFirst(tenantId, vehId, report)
                } else {
                    "ephemeral-scan-session"
                }

                _state.update {
                    it.copy(
                        isRunningFullScan = false,
                        latestScanReport = report,
                        latestScanSessionId = sessionId,
                        liveTelemetry = report.liveSnapshot,
                        operatingRegime = report.operatingRegime,
                        statusBannerMessage = "Escaneo completo: ${report.allDividedFaultRecords().size} hallazgos analizados"
                    )
                }
            }.onFailure { err ->
                _state.update {
                    it.copy(
                        isConnectingScanner = false,
                        isRunningFullScan = false,
                        connectedScannerName = null,
                        errorBannerMessage = err.message ?: "No se pudo enlazar el escáner OBD-II"
                    )
                }
            }
        }
    }

    fun selectDtcCategoryFilter(category: DtcCategory) {
        _state.update { it.copy(selectedDtcCategoryFilter = category) }
    }

    fun openDtcExplanationModal(fault: DetectedFaultRecord) {
        val fallbackOffline = SpanishOfflineDtcCatalog.fallbackForUnknownCode(
            code = fault.code,
            domain = fault.systemDomain,
            urgency = fault.urgency
        )
        val initialModal = DtcExplanationModalPayload(
            dtcCode = fault.code,
            plainMeaningEs = fallbackOffline.plainExplanationEs,
            rootCausesInThisEngineEs = fallbackOffline.commonCausesEs.split(',').map { it.trim() }.filter { it.isNotEmpty() },
            sensorCorrelationEs = "Correlacionando con RPM=${_state.value.liveTelemetry.engineRpm.toInt()}, ECT=${_state.value.liveTelemetry.coolantTempC}°C, STFT=${_state.value.liveTelemetry.stftBank1Pct}%, LTFT=${_state.value.liveTelemetry.ltftBank1Pct}%...",
            urgency = fault.urgency,
            canKeepDrivingGuidanceEs = fallbackOffline.canDriveAdviceEs,
            optionalReferenceVideoUrl = null
        )

        _state.update {
            it.copy(
                selectedFaultForModal = fault,
                activeDtcModalPayload = initialModal
            )
        }

        val cur = _state.value
        val tenantId = cur.activeTenant?.id
        if (tenantId != null && tenantId.length == 36 && cur.bearerToken.isNotBlank()) {
            scope.launch {
                _state.update { it.copy(isCopilotThinking = true) }
                runCatching {
                    val ephemeralKey = keystoreStore?.getSecret("byok_${cur.selectedProvider.name.lowercase()}")
                    val telemetryCtx = buildJsonObject {
                        put("dtcCode", JsonPrimitive(fault.code))
                        put("ecuModuleName", JsonPrimitive(fault.ecuModuleName))
                        put("category", json.encodeToJsonElement(fault.category))
                        put("liveSnapshot", json.encodeToJsonElement(cur.liveTelemetry))
                        cur.latestScanReport?.vin?.let { put("vin", JsonPrimitive(it)) }
                    }
                    val resp = copilotClient.runCopilotTurn(
                        request = CopilotTurnRequest(
                            tenantId = tenantId,
                            provider = cur.selectedProvider,
                            model = cur.selectedModelInput.ifBlank { null },
                            vehicleId = cur.activeVehicleId,
                            userPrompt = "Explica en lenguaje natural para el conductor/técnico el código ${fault.code} (${fault.ecuModuleName}) correlacionando los sensores reales y publica el modal estructurado.",
                            telemetryContext = telemetryCtx
                        ),
                        bearerAccessToken = cur.bearerToken,
                        ephemeralProviderApiKey = ephemeralKey
                    )
                    val aiModal = resp.artifacts.latestModalExplanation
                    _state.update { st ->
                        st.copy(
                            isCopilotThinking = false,
                            activeDtcModalPayload = aiModal ?: st.activeDtcModalPayload?.copy(
                                plainMeaningEs = resp.answerText.ifBlank { initialModal.plainMeaningEs }
                            )
                        )
                    }
                }.onFailure {
                    _state.update { it.copy(isCopilotThinking = false) }
                }
            }
        }
    }

    fun closeDtcExplanationModal() {
        _state.update { it.copy(selectedFaultForModal = null, activeDtcModalPayload = null) }
    }

    fun openRepairWizardFromModal() {
        val fault = _state.value.selectedFaultForModal ?: return
        _state.update {
            it.copy(
                isWizardSheetOpen = true,
                activeWizard = it.activeWizard?.takeIf { w -> w.dtcCode == fault.code }
            )
        }
    }

    fun attachWizardSnapshot(wizard: WizardStateSnapshotPayload) {
        _state.update { it.copy(activeWizard = wizard, isWizardSheetOpen = true) }
    }

    fun startWizardPhase1Diagnosis() {
        val cur = _state.value
        val dtcCode = cur.selectedFaultForModal?.code ?: cur.activeWizard?.dtcCode ?: return
        val existing = cur.activeWizard
        if (existing != null && existing.steps.isNotEmpty()) {
            _state.update {
                it.copy(
                    activeWizard = existing.copy(currentStepOrder = 1)
                )
            }
            return
        }

        val tenantId = cur.activeTenant?.id
        if (tenantId != null && tenantId.length == 36 && cur.bearerToken.isNotBlank()) {
            scope.launch {
                _state.update { it.copy(isCopilotThinking = true) }
                runCatching {
                    val ephemeralKey = keystoreStore?.getSecret("byok_${cur.selectedProvider.name.lowercase()}")
                    val telemetryCtx = buildJsonObject {
                        put("dtcCode", JsonPrimitive(dtcCode))
                        put("liveSnapshot", json.encodeToJsonElement(cur.liveTelemetry))
                        cur.latestScanReport?.vin?.let { put("vin", JsonPrimitive(it)) }
                    }
                    val resp = copilotClient.runCopilotTurn(
                        request = CopilotTurnRequest(
                            tenantId = tenantId,
                            provider = cur.selectedProvider,
                            model = cur.selectedModelInput.ifBlank { null },
                            vehicleId = cur.activeVehicleId,
                            userPrompt = "Inicia Fase 1 (phase_1_diagnosis) paso a paso para diagnosticar la causa raíz exacta de $dtcCode antes de comprar piezas.",
                            telemetryContext = telemetryCtx
                        ),
                        bearerAccessToken = cur.bearerToken,
                        ephemeralProviderApiKey = ephemeralKey
                    )
                    val wiz = resp.artifacts.latestWizardSnapshot
                    if (wiz != null) {
                        offlineRepository?.persistWizardSnapshotLocal(tenantId, cur.activeVehicleId, wiz)
                    }
                    _state.update {
                        it.copy(
                            isCopilotThinking = false,
                            activeWizard = wiz,
                            latestCopilotMessageEs = resp.answerText
                        )
                    }
                }.onFailure { err ->
                    _state.update {
                        it.copy(
                            isCopilotThinking = false,
                            errorBannerMessage = err.message ?: "Error al abrir asistente de reparación"
                        )
                    }
                }
            }
        }
    }

    fun advanceWizardStepByTouch() {
        val wiz = _state.value.activeWizard ?: return
        val nextOrder = wiz.currentStepOrder + 1
        if (nextOrder <= wiz.steps.size) {
            val updated = wiz.copy(currentStepOrder = nextOrder)
            _state.update { it.copy(activeWizard = updated) }
            val tenantId = _state.value.activeTenant?.id
            if (tenantId != null && offlineRepository != null) {
                scope.launch {
                    offlineRepository.persistWizardSnapshotLocal(tenantId, _state.value.activeVehicleId, updated)
                }
            }
        } else if (wiz.currentPhase == "phase_1_diagnosis") {
            requestPhase2RepairTransition(wiz)
        } else {
            _state.update {
                it.copy(
                    activeWizard = wiz.copy(currentPhase = "completed_verified"),
                    statusBannerMessage = "Reparación finalizada. Ejecuta verificación en vivo o borrado seguro Modo 04."
                )
            }
        }
    }

    private fun requestPhase2RepairTransition(wiz: WizardStateSnapshotPayload) {
        val cur = _state.value
        val tenantId = cur.activeTenant?.id
        if (tenantId != null && tenantId.length == 36 && cur.bearerToken.isNotBlank()) {
            scope.launch {
                _state.update { it.copy(isCopilotThinking = true) }
                runCatching {
                    val ephemeralKey = keystoreStore?.getSecret("byok_${cur.selectedProvider.name.lowercase()}")
                    val ctx = buildJsonObject {
                        put("activeWizard", json.encodeToJsonElement(wiz))
                        put("liveSnapshot", json.encodeToJsonElement(cur.liveTelemetry))
                    }
                    val resp = copilotClient.runCopilotTurn(
                        request = CopilotTurnRequest(
                            tenantId = tenantId,
                            provider = cur.selectedProvider,
                            vehicleId = cur.activeVehicleId,
                            userPrompt = "Ya completamos los pasos de diagnóstico Fase 1 para ${wiz.dtcCode}; genera ahora los pasos de reparación y verificación en vivo de Fase 2 (phase_2_repair).",
                            telemetryContext = ctx
                        ),
                        bearerAccessToken = cur.bearerToken,
                        ephemeralProviderApiKey = ephemeralKey
                    )
                    val phase2Wiz = resp.artifacts.latestWizardSnapshot
                    _state.update {
                        it.copy(
                            isCopilotThinking = false,
                            activeWizard = phase2Wiz ?: wiz.copy(currentPhase = "phase_2_repair", currentStepOrder = 1)
                        )
                    }
                }.onFailure {
                    _state.update { it.copy(isCopilotThinking = false) }
                }
            }
        } else {
            _state.update {
                it.copy(activeWizard = wiz.copy(currentPhase = "phase_2_repair", currentStepOrder = 1))
            }
        }
    }

    fun closeRepairWizard() {
        _state.update { it.copy(isWizardSheetOpen = false) }
    }

    fun openMode04ClearDialog() {
        _state.update {
            it.copy(
                isMode04DialogOpen = true,
                userAcknowledgedReadinessReset = false,
                latestClearResult = null
            )
        }
    }

    fun closeMode04ClearDialog() {
        _state.update { it.copy(isMode04DialogOpen = false) }
    }

    fun setMode04ReadinessAcknowledgement(acknowledged: Boolean) {
        _state.update { it.copy(userAcknowledgedReadinessReset = acknowledged) }
    }

    fun executeAuditedMode04Clear() {
        val cur = _state.value
        val gate = cur.evaluateCurrentMode04SafetyGate()
        if (!gate.allowed) {
            _state.update {
                it.copy(errorBannerMessage = "Borrado bloqueado por seguridad: ${gate.blockReasons.joinToString()}")
            }
            return
        }

        val runtime = scannerManager?.activeRuntime
        val preReport = cur.latestScanReport ?: return
        if (runtime == null) return

        scope.launch {
            _state.update { it.copy(isRunningFullScan = true, errorBannerMessage = null) }
            runCatching {
                val clearRes = runtime.safeClearCoordinator.executeAuditedClear(
                    preClearReport = preReport,
                    ignitionKoeoVerified = cur.ignitionKoeoConfirmedByUser,
                    userAcknowledgedReadinessReset = cur.userAcknowledgedReadinessReset,
                    preClearSnapshotPersisted = true
                )
                val tenantId = cur.activeTenant?.id
                val vehId = cur.activeVehicleId
                val preScanId = cur.latestScanSessionId
                if (clearRes.clearedSuccessfully && tenantId != null && vehId != null && preScanId != null && cur.userId.isNotBlank()) {
                    offlineRepository?.persistAuditedClearOfflineFirst(
                        tenantId = tenantId,
                        vehicleId = vehId,
                        authorizedByUserId = cur.userId,
                        preClearScanSessionId = preScanId,
                        preClearReport = preReport,
                        clearResult = clearRes
                    )
                }
                _state.update {
                    it.copy(
                        isRunningFullScan = false,
                        latestClearResult = clearRes,
                        latestScanReport = clearRes.postClearScanReport ?: it.latestScanReport,
                        statusBannerMessage = if (clearRes.clearedSuccessfully) {
                            "Códigos borrados (${clearRes.clearedDtcCodes.size}) y re-escaneo completado."
                        } else {
                            "La ECU rechazó el borrado Modo 04."
                        }
                    )
                }
            }.onFailure { err ->
                _state.update {
                    it.copy(isRunningFullScan = false, errorBannerMessage = err.message)
                }
            }
        }
    }

    fun toggleScreenLockedCabinVoice(context: Context, enable: Boolean) {
        val cur = _state.value
        val intent = Intent(context, CopilotCabinForegroundService::class.java).apply {
            if (enable) {
                action = CopilotCabinForegroundService.ACTION_START_CABIN_COPILOT
                putExtra(CopilotCabinForegroundService.EXTRA_TENANT_ID, cur.activeTenant?.id.orEmpty())
                putExtra(CopilotCabinForegroundService.EXTRA_BEARER_TOKEN, cur.bearerToken)
                putExtra(CopilotCabinForegroundService.EXTRA_SUPABASE_URL, BuildConfig.SUPABASE_URL)
                putExtra(CopilotCabinForegroundService.EXTRA_PUBLISHABLE_KEY, BuildConfig.SUPABASE_PUBLISHABLE_KEY)
                putExtra(CopilotCabinForegroundService.EXTRA_PROVIDER, cur.selectedProvider.name)
                putExtra(CopilotCabinForegroundService.EXTRA_MODEL, cur.selectedModelInput.ifBlank { null })
                putExtra(CopilotCabinForegroundService.EXTRA_VEHICLE_ID, cur.activeVehicleId)
                putExtra(
                    CopilotCabinForegroundService.EXTRA_EPHEMERAL_AI_KEY,
                    keystoreStore?.getSecret("byok_${cur.selectedProvider.name.lowercase()}")
                )
                putExtra(CopilotCabinForegroundService.EXTRA_START_HW_MIC, true)
            } else {
                action = CopilotCabinForegroundService.ACTION_STOP_CABIN_COPILOT
            }
        }
        if (enable) {
            context.startForegroundService(intent)
        } else {
            context.startService(intent)
        }
        _state.update { it.copy(screenLockedVoiceEnabled = enable) }
    }

    fun triggerImmediateVoiceListen(context: Context) {
        val cur = _state.value
        if (!cur.screenLockedVoiceEnabled) {
            toggleScreenLockedCabinVoice(context, true)
        } else {
            val intent = Intent(context, CopilotCabinForegroundService::class.java).apply {
                action = CopilotCabinForegroundService.ACTION_TRIGGER_IMMEDIATE_LISTEN
            }
            context.startService(intent)
        }
    }

    fun submitCopilotVoiceOrTextPrompt(context: Context, rawPrompt: String) {
        val clean = rawPrompt.trim()
        if (clean.isEmpty()) return
        val cur = _state.value
        if (!cur.screenLockedVoiceEnabled) {
            toggleScreenLockedCabinVoice(context, true)
        }
        val intent = Intent(context, CopilotCabinForegroundService::class.java).apply {
            action = CopilotCabinForegroundService.ACTION_SUBMIT_SPOKEN_TEXT
            putExtra(CopilotCabinForegroundService.EXTRA_SPOKEN_TRANSCRIPT, clean)
        }
        context.startService(intent)
    }

    private fun pushProviderUpdateToRunningVoiceService(context: Context?) {
        if (context == null || !_state.value.screenLockedVoiceEnabled) return
        val cur = _state.value
        val intent = Intent(context, CopilotCabinForegroundService::class.java).apply {
            action = CopilotCabinForegroundService.ACTION_UPDATE_PROVIDER_CONFIG
            putExtra(CopilotCabinForegroundService.EXTRA_PROVIDER, cur.selectedProvider.name)
            putExtra(CopilotCabinForegroundService.EXTRA_MODEL, cur.selectedModelInput.ifBlank { null })
            putExtra(
                CopilotCabinForegroundService.EXTRA_EPHEMERAL_AI_KEY,
                keystoreStore?.getSecret("byok_${cur.selectedProvider.name.lowercase()}")
            )
        }
        runCatching { context.startService(intent) }
    }

    fun analyzeEngineBayPhoto(jpegBytes: ByteArray, userNote: String = "Inspecciona esta pieza del motor y cruza con los sensores OBD-II.") {
        val cur = _state.value
        val tenantId = cur.activeTenant?.id ?: return
        if (cur.bearerToken.isBlank()) return

        scope.launch {
            _state.update { it.copy(isCopilotThinking = true, errorBannerMessage = null) }
            runCatching {
                val b64 = Base64.encodeToString(jpegBytes, Base64.NO_WRAP)
                val ephemeralKey = keystoreStore?.getSecret("byok_${cur.selectedProvider.name.lowercase()}")
                val resp = copilotClient.runCopilotTurn(
                    request = CopilotTurnRequest(
                        tenantId = tenantId,
                        provider = cur.selectedProvider,
                        model = cur.selectedModelInput.ifBlank { null },
                        vehicleId = cur.activeVehicleId,
                        userPrompt = userNote,
                        telemetryContext = buildJsonObject {
                            put("liveSnapshot", json.encodeToJsonElement(cur.liveTelemetry))
                        },
                        images = listOf(CopilotVisionAttachment("image/jpeg", b64))
                    ),
                    bearerAccessToken = cur.bearerToken,
                    ephemeralProviderApiKey = ephemeralKey
                )
                _state.update {
                    it.copy(
                        isCopilotThinking = false,
                        latestCopilotMessageEs = resp.answerText,
                        statusBannerMessage = "Foto de motor analizada con ${resp.modelUsed}"
                    )
                }
            }.onFailure { err ->
                _state.update {
                    it.copy(isCopilotThinking = false, errorBannerMessage = err.message)
                }
            }
        }
    }

    fun setSelectedAiProvider(provider: CopilotProviderId, modelOverride: String = "", context: Context? = null) {
        keystoreStore?.putSecret(KEY_SELECTED_PROVIDER, provider.name)
        _state.update { it.copy(selectedProvider = provider, selectedModelInput = modelOverride) }
        pushProviderUpdateToRunningVoiceService(context)
    }

    fun saveByokCredential(
        providerWire: String,
        rawApiKey: String,
        defaultModel: String?,
        saveInTenantCloudVault: Boolean,
        context: Context? = null
    ) {
        val cur = _state.value
        if (rawApiKey.trim().length < 8) {
            _state.update { it.copy(errorBannerMessage = "La API Key debe tener al menos 8 caracteres.") }
            return
        }

        CopilotProviderId.entries.firstOrNull {
            it.name.equals(providerWire.trim(), ignoreCase = true)
        }?.let { matched ->
            keystoreStore?.putSecret(KEY_SELECTED_PROVIDER, matched.name)
            _state.update { it.copy(selectedProvider = matched) }
        }

        if (!saveInTenantCloudVault) {
            keystoreStore?.putSecret("byok_${providerWire.lowercase()}", rawApiKey.trim())
            pushProviderUpdateToRunningVoiceService(context)
            _state.update {
                it.copy(
                    statusBannerMessage = "Llave $providerWire cifrada localmente en Android Keystore (AES-256-GCM).",
                    errorBannerMessage = null
                )
            }
            return
        }

        val tenantId = cur.activeTenant?.id
        if (tenantId == null || cur.bearerToken.isBlank()) {
            _state.update { it.copy(errorBannerMessage = "Inicia sesión para guardar en Supabase Vault del tenant.") }
            return
        }

        scope.launch {
            runCatching {
                portalClient.upsertTenantByokCredentialInVault(
                    bearerToken = cur.bearerToken,
                    tenantId = tenantId,
                    providerWire = providerWire,
                    rawApiKey = rawApiKey,
                    defaultModel = defaultModel,
                    label = "${cur.activeTenant.name} - $providerWire"
                )
                pushProviderUpdateToRunningVoiceService(context)
                _state.update {
                    it.copy(
                        statusBannerMessage = "Llave $providerWire cifrada en Supabase Vault para ${cur.activeTenant.name}.",
                        errorBannerMessage = null
                    )
                }
            }.onFailure { err ->
                _state.update { it.copy(errorBannerMessage = err.message) }
            }
        }
    }

    fun uploadManualPdf(fileName: String, title: String, pdfBytes: ByteArray) {
        val cur = _state.value
        val tenantId = cur.activeTenant?.id ?: return
        if (cur.bearerToken.isBlank()) return
        scope.launch {
            _state.update {
                it.copy(
                    isUploadingManual = true,
                    errorBannerMessage = null,
                    statusBannerMessage = "Subiendo e indexando manual '$title'..."
                )
            }
            runCatching {
                val uploaded = portalClient.uploadVehicleManualPdf(
                    bearerToken = cur.bearerToken,
                    tenantId = tenantId,
                    vehicleId = cur.activeVehicleId,
                    fileName = fileName,
                    manualTitle = title,
                    pdfBytes = pdfBytes
                )
                val allManuals = portalClient.listTenantManuals(cur.bearerToken, tenantId)
                _state.update {
                    it.copy(
                        isUploadingManual = false,
                        uploadedManuals = allManuals,
                        statusBannerMessage = "Manual '${uploaded.title}' indexado y listo para IA."
                    )
                }
            }.onFailure { err ->
                _state.update {
                    it.copy(
                        isUploadingManual = false,
                        errorBannerMessage = err.message
                    )
                }
            }
        }
    }

    fun deleteManualPdf(manual: VehicleManualRowDto) {
        val cur = _state.value
        val tenantId = cur.activeTenant?.id ?: return
        if (cur.bearerToken.isBlank()) return
        scope.launch {
            runCatching {
                portalClient.deleteTenantManual(
                    bearerToken = cur.bearerToken,
                    tenantId = tenantId,
                    manualId = manual.id,
                    storageObjectPath = manual.storageObjectPath
                )
                val remaining = portalClient.listTenantManuals(cur.bearerToken, tenantId)
                _state.update {
                    it.copy(
                        uploadedManuals = remaining,
                        statusBannerMessage = "Manual '${manual.title}' eliminado."
                    )
                }
            }.onFailure { err ->
                _state.update { it.copy(errorBannerMessage = err.message) }
            }
        }
    }

    fun checkDirectOtaUpdate() {
        scope.launch {
            runCatching {
                val res = otaUpdater.checkForDirectUpdate(BuildConfig.VERSION_CODE)
                _state.update {
                    if (res.updateAvailable) {
                        it.copy(
                            availableOtaUpdate = res.latestManifest,
                            statusBannerMessage = "Nueva versión directa disponible: v${res.latestManifest.versionName}"
                        )
                    } else {
                        it.copy(
                            availableOtaUpdate = null,
                            statusBannerMessage = "Ya tienes instalada la última versión (v${BuildConfig.VERSION_NAME})."
                        )
                    }
                }
            }.onFailure { err ->
                _state.update { it.copy(errorBannerMessage = err.message ?: "No se pudo consultar obdai.frkqr.com") }
            }
        }
    }
}
