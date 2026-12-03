package com.frkqr.obdai.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.frkqr.obdai.engine.model.CopilotProviderId
import com.frkqr.obdai.engine.model.ScannerTransportKind
import com.frkqr.obdai.network.TenantSummaryDto
import com.frkqr.obdai.ui.theme.CockpitPalette
import com.frkqr.obdai.ui.viewmodel.CockpitMasterUiState
import android.content.Intent
import android.net.Uri
import androidx.compose.ui.platform.LocalContext

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LiveCockpitScreen(
    uiState: CockpitMasterUiState,
    onSelectTenant: (TenantSummaryDto, String) -> Unit,
    onSignIn: (String, String) -> Unit,
    onChangeScannerInput: (ScannerTransportKind, String) -> Unit,
    onConnectAndScan: () -> Unit,
    onToggleScreenLockedVoice: (Boolean) -> Unit,
    onRequestEngineBayCamera: () -> Unit
) {
    var emailInput by remember { mutableStateOf("") }
    var passwordInput by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Multi-Tenant Identity & Workspace Selector
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = CockpitPalette.CardSurface),
            border = BorderStroke(1.dp, CockpitPalette.SubtleBorder)
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Text(
                    text = if (uiState.isAuthenticated) {
                        "Tenant Activo: ${uiState.activeTenant?.name ?: "Personal"} (${uiState.activeTenantRole})"
                    } else {
                        "Acceso Multi-Tenant (Conductor / Taller / Flotilla)"
                    },
                    style = MaterialTheme.typography.titleMedium,
                    color = CockpitPalette.ElectricCyan
                )
                if (!uiState.isAuthenticated) {
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = emailInput,
                        onValueChange = { emailInput = it },
                        label = { Text("Correo electrónico") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    OutlinedTextField(
                        value = passwordInput,
                        onValueChange = { passwordInput = it },
                        label = { Text("Contraseña") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Button(
                        onClick = { onSignIn(emailInput, passwordInput) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Entrar a obdAI Cloud")
                    }
                } else if (uiState.availableTenants.size > 1) {
                    Spacer(modifier = Modifier.height(8.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for ((tenant, role) in uiState.availableTenants) {
                            FilterChip(
                                selected = uiState.activeTenant?.id == tenant.id,
                                onClick = { onSelectTenant(tenant, role) },
                                label = { Text("${tenant.name} [${tenant.tenantType}]") }
                            )
                        }
                    }
                }
            }
        }

        // 2. Universal Scanner Connection Bar ("Plug-Anything")
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = CockpitPalette.CardSurface),
            border = BorderStroke(1.dp, CockpitPalette.SubtleBorder)
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Text("Escáner Universal OBD-II / UDS", style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (kind in ScannerTransportKind.entries) {
                        val label = when (kind) {
                            ScannerTransportKind.BLE_GATT -> "BLE 4.0+ Universal"
                            ScannerTransportKind.BLUETOOTH_CLASSIC_SPP -> "BT Clásico SPP"
                            ScannerTransportKind.WIFI_TCP -> "Wi-Fi 35000"
                            ScannerTransportKind.USB_OTG -> "USB-OTG"
                        }
                        FilterChip(
                            selected = uiState.selectedTransport == kind,
                            onClick = { onChangeScannerInput(kind, uiState.scannerAddressInput) },
                            label = { Text(label) }
                        )
                    }
                }
                if (uiState.selectedTransport != ScannerTransportKind.USB_OTG) {
                    Spacer(modifier = Modifier.height(6.dp))
                    OutlinedTextField(
                        value = uiState.scannerAddressInput,
                        onValueChange = { onChangeScannerInput(uiState.selectedTransport, it) },
                        label = { Text("Dirección MAC o IP:Puerto") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                uiState.scannerProfile?.let { prof ->
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = if (prof.isSuspectV21Clone) {
                            "Chip: Clon ELM327 v2.1 detectado -> Modo Supervivencia Seguro Activo (ATS1)"
                        } else {
                            "Chip verificado: ${prof.chipsetFamily} (${prof.firmwareIdRaw})"
                        },
                        color = if (prof.isSuspectV21Clone) CockpitPalette.CautionAmber else CockpitPalette.SafeEmerald,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Button(
                    onClick = onConnectAndScan,
                    enabled = !uiState.isConnectingScanner && !uiState.isRunningFullScan,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("btn_connect_and_full_scan"),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CockpitPalette.ElectricCyan,
                        contentColor = Color(0xFF002229)
                    )
                ) {
                    Text(
                        text = when {
                            uiState.isConnectingScanner -> "Enlazando escáner..."
                            uiState.isRunningFullScan -> "Barrido Multi-ECU en progreso..."
                            else -> "Conectar y Ejecutar Escaneo Total (01-0A + Modo 06)"
                        },
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // 3. Screen-Locked Cabin Voice Copilot + Multimodal Camera
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = CockpitPalette.CardSurface),
            border = BorderStroke(
                1.dp,
                if (uiState.screenLockedVoiceEnabled) CockpitPalette.SafeEmerald else CockpitPalette.SubtleBorder
            )
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Copiloto por Voz (Pantalla Bloqueada)",
                            style = MaterialTheme.typography.titleMedium,
                            color = CockpitPalette.SafeEmerald
                        )
                        Text(
                            text = "Habla con el celular bloqueado • Baja música suave • \$0 en silencio",
                            style = MaterialTheme.typography.bodyMedium,
                            color = CockpitPalette.TextSecondary
                        )
                    }
                    Switch(
                        checked = uiState.screenLockedVoiceEnabled,
                        onCheckedChange = onToggleScreenLockedVoice,
                        modifier = Modifier.testTag("switch_screen_locked_voice")
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedButton(
                    onClick = onRequestEngineBayCamera,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("btn_engine_bay_camera")
                ) {
                    Text("Ojos en el Motor (Fotografiar Pieza / Fuga con IA)")
                }
            }
        }

        // 4. High-Contrast OLED Physics Telemetry Grid ("Zero False Alarms")
        val snap = uiState.liveTelemetry
        val ve = uiState.latestScanReport?.derivedPhysics?.volumetricEfficiencyPct ?: 0.0
        Text(
            text = "Telemetría Termodinámica (${uiState.operatingRegime.name})",
            style = MaterialTheme.typography.titleMedium
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            TelemetryMetricTile("RPM Motor", "${snap.engineRpm.toInt()}", CockpitPalette.ElectricCyan, Modifier.weight(1f))
            TelemetryMetricTile("Velocidad", "${snap.vehicleSpeedKmh.toInt()} km/h", CockpitPalette.TextPrimary, Modifier.weight(1f))
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            TelemetryMetricTile("Temp ECT", "${snap.coolantTempC.toInt()} °C", CockpitPalette.SafeEmerald, Modifier.weight(1f))
            TelemetryMetricTile("VE% Gases", "$ve %", CockpitPalette.ElectricCyan, Modifier.weight(1f))
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            TelemetryMetricTile("STFT / LTFT B1", "${snap.stftBank1Pct}% / ${snap.ltftBank1Pct}%", CockpitPalette.CautionAmber, Modifier.weight(1f))
            val volts = snap.ecuModuleVoltagePid42 ?: snap.pin16BatteryVoltage ?: 0.0
            TelemetryMetricTile("Voltaje BMS", "$volts V", CockpitPalette.SafeEmerald, Modifier.weight(1f))
        }
    }
}

@Composable
private fun TelemetryMetricTile(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = CockpitPalette.CardSurface),
        border = BorderStroke(1.dp, CockpitPalette.SubtleBorder)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(text = label, style = MaterialTheme.typography.bodyMedium, color = CockpitPalette.TextSecondary)
            Spacer(modifier = Modifier.height(4.dp))
            Text(text = value, style = MaterialTheme.typography.titleLarge, color = accent)
        }
    }
}

@Composable
fun UsedCarFraudAuditScreen(uiState: CockpitMasterUiState) {
    val report = uiState.latestScanReport
    val audit = report?.derivedPhysics?.usedCarAudit

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Auditoría Antifraude Compra de Auto Usado", style = MaterialTheme.typography.titleLarge)

        if (report == null || audit == null) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = CockpitPalette.CardSurface)
            ) {
                Text(
                    text = "Conecta el escáner en Cabina para auditar kilómetros desde último borrado (PID 31), monitores ocultos y códigos permanentes Modo 0A.",
                    modifier = Modifier.padding(18.dp),
                    color = CockpitPalette.TextSecondary
                )
            }
        } else {
            val suspect = audit.recentClearSuspected || audit.hiddenPermanentFaultDetected
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("card_used_car_verdict"),
                colors = CardDefaults.cardColors(containerColor = CockpitPalette.CardSurface),
                border = BorderStroke(1.5.dp, if (suspect) CockpitPalette.CriticalStopRed else CockpitPalette.SafeEmerald)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = if (suspect) {
                            "ALERTA ROJA: Posible borrado reciente o falla oculta detectada"
                        } else {
                            "UNIDAD ÍNTEGRA: Monitores completos y sin borrado sospechoso"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        color = if (suspect) CockpitPalette.CriticalStopRed else CockpitPalette.SafeEmerald
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text("• Distancia desde último borrado (PID 31): ${audit.pid31KmSinceClear ?: "N/D"} km")
                    Text("• Monitores de verificación incompletos: ${audit.incompleteMonitorsCount}")
                    Text("• Códigos Permanentes Modo 0A ocultos: ${audit.permanentDtcsCount}")
                    Text("• Testigo Check Engine (MIL): ${if (audit.milCheckEngineOn) "ENCENDIDO" else "APAGADO"}")
                    Text("• VIN leído de ECU (Modo 09): ${report.vin ?: "No reportado"}")
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ByokVaultAndVinScreen(
    uiState: CockpitMasterUiState,
    onSelectProvider: (CopilotProviderId, String) -> Unit,
    onSaveByokKey: (String, String, String?, Boolean) -> Unit,
    onPickManualPdf: () -> Unit,
    onCheckDirectOta: () -> Unit = {}
) {
    val context = LocalContext.current
    var apiKeyInput by remember { mutableStateOf("") }
    var modelInput by remember { mutableStateOf(uiState.selectedModelInput) }
    var saveToCloudVault by remember { mutableStateOf(true) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Cerebro Multi-IA (BYOK) y Manuales PDF", style = MaterialTheme.typography.titleLarge)

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = CockpitPalette.CardSurface)
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Text("Proveedor Cognitivo Activo", style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (prov in CopilotProviderId.entries) {
                        FilterChip(
                            selected = uiState.selectedProvider == prov,
                            onClick = { onSelectProvider(prov, modelInput) },
                            label = { Text(prov.name) }
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = modelInput,
                    onValueChange = {
                        modelInput = it
                        onSelectProvider(uiState.selectedProvider, it)
                    },
                    label = { Text("Modelo opcional (vacío = óptimo automático)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = apiKeyInput,
                    onValueChange = { apiKeyInput = it },
                    label = { Text("API Key de ${uiState.selectedProvider.name}") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = saveToCloudVault,
                        onCheckedChange = { saveToCloudVault = it }
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = if (saveToCloudVault) {
                            "Guardar cifrada en Supabase Vault del Tenant"
                        } else {
                            "Guardar solo en este teléfono (Android Keystore AES-256-GCM)"
                        },
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Button(
                    onClick = {
                        onSaveByokKey(
                            uiState.selectedProvider.name.lowercase(),
                            apiKeyInput,
                            modelInput.ifBlank { null },
                            saveToCloudVault
                        )
                        apiKeyInput = ""
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Guardar Llave Cifrada")
                }
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = CockpitPalette.CardSurface)
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Text("Manuales de Servicio PDF (Bóveda Privada RAG)", style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Sube diagramas eléctricos o manuales de taller PDF aislados para este vehículo o taller.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = CockpitPalette.TextSecondary
                )
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedButton(
                    onClick = onPickManualPdf,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Seleccionar y Subir Manual PDF")
                }
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = CockpitPalette.CardSurface)
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Text("Actualización Directa APK (obdai.frkqr.com)", style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(6.dp))
                OutlinedButton(
                    onClick = onCheckDirectOta,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("btn_check_direct_ota")
                ) {
                    Text("Buscar Actualización Directa OTA")
                }
                uiState.availableOtaUpdate?.let { ota ->
                    Spacer(modifier = Modifier.height(8.dp))
                    Button(
                        onClick = {
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(ota.apkDownloadUrl)))
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CockpitPalette.SafeEmerald,
                            contentColor = Color(0xFF002611)
                        )
                    ) {
                        Text("Descargar e Instalar v${ota.versionName}", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
