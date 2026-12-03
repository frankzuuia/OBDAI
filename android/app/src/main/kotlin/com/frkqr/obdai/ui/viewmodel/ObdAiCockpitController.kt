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
import com.frkqr.obdai.hardware.ScannerConnectionTarget
import com.frkqr.obdai.hardware.UniversalScannerConnectionManager
import com.frkqr.obdai.hardware.WifiObdEndpoint
import com.frkqr.obdai.network.SupabaseMultiTenantPortalClient
import com.frkqr.obdai.network.TenantSummaryDto
import com.frkqr.obdai.ota.DirectApkOtaUpdater
import com.frkqr.obdai.ota.DirectApkReleaseManifest
import com.frkqr.obdai.security.AndroidKeystoreSecretStore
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
    val isAuthenticated: Boolean = false,
    val userEmail: String = "",
    val userId: String = "",
    val bearerToken: String = "",
    val availableTenants: List<Pair<TenantSummaryDto, String>> = emptyList(),
    val activeTenant: TenantSummaryDto? = null,
    val activeTenantRole: String = "owner",
    val activeVehicleId: String? = null,
    val selectedTab: CockpitBottomTab = CockpitBottomTab.COCKPIT_LIVE,

    // Universal Scanner & Live Telemetry
    val selectedTransport: ScannerTransportKind = ScannerTransportKind.BLE_GATT,
    val scannerAddressInput: String = "192.168.0.10:35000",
    val scannerProfile: ScannerExecutionProfile? = null,
    val isConnectingScanner: Boolean = false,
    val isRunningFullScan: Boolean = false,
    val latestScanReport: FullVehicleScanReport? = null,
    val latestScanSessionId: String? = null,
    val liveTelemetry: LiveTelemetrySnapshot = LiveTelemetrySnapshot(),
    val operatingRegime: EngineOperatingRegime = EngineOperatingRegime.KOEO_SWITCH_ON,

    // Screen-Locked Cabin Voice & Engine Bay Camera
    val screenLockedVoiceEnabled: Boolean = false,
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

    // BYOK, OTA & VIN
    val selectedProvider: CopilotProviderId = CopilotProviderId.GEMINI,
    val selectedModelInput: String = "",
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
    private val offlineRepository: OfflineFirstDiagnosticRepository? = null,
    private val keystoreStore: AndroidKeystoreSecretStore? = null,
    private val otaUpdater: DirectApkOtaUpdater = DirectApkOtaUpdater(BuildConfig.OTA_MANIFEST_URL),
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; explicitNulls = false }
    private val _state = MutableStateFlow(CockpitMasterUiState())
    val state: StateFlow<CockpitMasterUiState> = _state.asStateFlow()

    fun selectTab(tab: CockpitBottomTab) {
        _state.update { it.copy(selectedTab = tab, errorBannerMessage = null) }
    }

    fun selectActiveTenant(tenant: TenantSummaryDto, role: String) {
        _state.update {
            it.copy(
                activeTenant = tenant,
                activeTenantRole = role,
                statusBannerMessage = "Espacio activo: ${tenant.name} (${tenant.tenantType})"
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

    fun signIn(email: String, password: String) {
        scope.launch {
            _state.update { it.copy(errorBannerMessage = null, statusBannerMessage = "Iniciando sesión...") }
            runCatching {
                val auth = portalClient.signInWithEmailPassword(email, password)
                keystoreStore?.putSecret("supabase_access_token", auth.accessToken)
                val tenants = portalClient.listActiveTenants(auth.accessToken)
                val primary = tenants.firstOrNull()
                _state.update {
                    it.copy(
                        isAuthenticated = true,
                        userEmail = auth.user.email,
                        userId = auth.user.id,
                        bearerToken = auth.accessToken,
                        availableTenants = tenants,
                        activeTenant = primary?.first,
                        activeTenantRole = primary?.second ?: "owner",
                        statusBannerMessage = "Conectado a ${primary?.first?.name ?: "tu cuenta"}"
                    )
                }
            }.onFailure { err ->
                _state.update { it.copy(errorBannerMessage = err.message ?: "Error al iniciar sesión") }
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
        scope.launch {
            _state.update { it.copy(errorBannerMessage = null, statusBannerMessage = "Creando cuenta y tenant automático...") }
            runCatching {
                val auth = portalClient.signUpAutoProvisionTenant(
                    email = email,
                    password = password,
                    fullName = fullName,
                    tenantType = tenantType,
                    tenantName = tenantName
                )
                keystoreStore?.putSecret("supabase_access_token", auth.accessToken)
                val tenants = portalClient.listActiveTenants(auth.accessToken)
                val primary = tenants.firstOrNull()
                _state.update {
                    it.copy(
                        isAuthenticated = true,
                        userEmail = auth.user.email,
                        userId = auth.user.id,
                        bearerToken = auth.accessToken,
                        availableTenants = tenants,
                        activeTenant = primary?.first,
                        activeTenantRole = primary?.second ?: "owner",
                        statusBannerMessage = "Espacio ${primary?.first?.name ?: tenantName} aprovisionado automáticamente"
                    )
                }
            }.onFailure { err ->
                _state.update { it.copy(errorBannerMessage = err.message ?: "Error al registrar cuenta") }
            }
        }
    }

    fun setScannerConnectionInput(transport: ScannerTransportKind, address: String) {
        _state.update { it.copy(selectedTransport = transport, scannerAddressInput = address) }
    }

    fun connectUniversalScannerAndScan() {
        val mgr = scannerManager ?: return
        val cur = _state.value
        scope.launch {
            _state.update { it.copy(isConnectingScanner = true, errorBannerMessage = null) }
            runCatching {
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
                val runtime = mgr.connectAndHandshake(target)
                _state.update {
                    it.copy(
                        isConnectingScanner = false,
                        isRunningFullScan = true,
                        scannerProfile = runtime.executionProfile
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
                        selectedTab = CockpitBottomTab.DIVIDED_DTCS,
                        statusBannerMessage = "Escaneo completo: ${report.allDividedFaultRecords().size} hallazgos divididos"
                    )
                }
            }.onFailure { err ->
                _state.update {
                    it.copy(
                        isConnectingScanner = false,
                        isRunningFullScan = false,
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

    fun setSelectedAiProvider(provider: CopilotProviderId, modelOverride: String = "") {
        _state.update { it.copy(selectedProvider = provider, selectedModelInput = modelOverride) }
    }

    fun saveByokCredential(
        providerWire: String,
        rawApiKey: String,
        defaultModel: String?,
        saveInTenantCloudVault: Boolean
    ) {
        val cur = _state.value
        if (rawApiKey.trim().length < 8) {
            _state.update { it.copy(errorBannerMessage = "La API Key debe tener al menos 8 caracteres.") }
            return
        }

        if (!saveInTenantCloudVault) {
            keystoreStore?.putSecret("byok_${providerWire.lowercase()}", rawApiKey.trim())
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
            runCatching {
                val path = portalClient.uploadVehicleManualPdf(
                    bearerToken = cur.bearerToken,
                    tenantId = tenantId,
                    vehicleId = cur.activeVehicleId,
                    fileName = fileName,
                    manualTitle = title,
                    pdfBytes = pdfBytes
                )
                _state.update {
                    it.copy(statusBannerMessage = "Manual PDF guardado en bóveda del tenant: $path")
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
