package com.frkqr.obdai.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BluetoothSearching
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.frkqr.obdai.BuildConfig
import com.frkqr.obdai.engine.model.CopilotProviderId
import com.frkqr.obdai.engine.model.EngineOperatingRegime
import com.frkqr.obdai.network.TenantSummaryDto
import com.frkqr.obdai.network.VehicleManualRowDto
import com.frkqr.obdai.service.CabinCopilotLifecycleStatus
import com.frkqr.obdai.ui.components.GlassCard
import com.frkqr.obdai.ui.components.GlassGradientButton
import com.frkqr.obdai.ui.components.GlassStatusPill
import com.frkqr.obdai.ui.components.NeonCornerGaugeCard
import com.frkqr.obdai.ui.theme.CockpitPalette
import com.frkqr.obdai.ui.viewmodel.CockpitMasterUiState
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.abs

private fun formatRegimeEs(regime: EngineOperatingRegime): String =
    when (regime) {
        EngineOperatingRegime.KOEO_SWITCH_ON -> "Switch ON (Motor apagado)"
        EngineOperatingRegime.CRANKING -> "Encendiendo arranque"
        EngineOperatingRegime.COLD_OPEN_LOOP -> "Calentando motor (Lazo abierto)"
        EngineOperatingRegime.CLOSED_LOOP_IDLE -> "Ralentí estable (Lazo cerrado)"
        EngineOperatingRegime.CLOSED_LOOP_CRUISE -> "En marcha estable"
        EngineOperatingRegime.WOT_ENRICHMENT -> "Aceleración máxima (Enriquecimiento)"
        EngineOperatingRegime.DFCO_COASTING -> "Corte por inercia (DFCO)"
    }

@Composable
fun LiveCockpitScreen(
    uiState: CockpitMasterUiState,
    onOpenScannerDiscovery: () -> Unit,
    onToggleScreenLockedVoice: (Boolean) -> Unit,
    onTriggerTalkNow: () -> Unit = {},
    onSubmitPromptText: (String) -> Unit = {},
    onRequestEngineBayCamera: () -> Unit,
    onNavigateToByok: () -> Unit
) {
    var quickPromptInput by remember { mutableStateOf("") }
    val snap = uiState.liveTelemetry
    val ve = uiState.latestScanReport?.derivedPhysics?.volumetricEfficiencyPct ?: 0.0
    val volts = snap.ecuModuleVoltagePid42 ?: snap.pin16BatteryVoltage ?: 0.0
    val scannerLinked = uiState.scannerProfile != null || uiState.latestScanReport != null

    val rpmFormatted = remember(snap.engineRpm) {
        NumberFormat.getIntegerInstance(Locale.US).format(snap.engineRpm.toInt())
    }
    val ltftPrefix = if (snap.ltftBank1Pct > 0.0) "+" else ""
    val ltftText = "$ltftPrefix${snap.ltftBank1Pct.toInt()}%"
    val tempColor = when {
        snap.coolantTempC >= 106.0 -> CockpitPalette.CriticalStopRed
        snap.coolantTempC >= 98.0 -> CockpitPalette.CautionAmber
        else -> CockpitPalette.SafeEmerald
    }
    val ltftEndColor = if (abs(snap.ltftBank1Pct) >= 12.0) CockpitPalette.CautionAmber else CockpitPalette.SafeEmerald
    val voltColor = if (volts in 1.0..11.8) CockpitPalette.CautionAmber else CockpitPalette.SafeEmerald

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Hero Card: Vehicle + 1-Tap Plug-and-Play Scanner Connection (ZERO raw IP/MAC boxes!)
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            accentGlowColor = if (scannerLinked) CockpitPalette.SafeEmerald else CockpitPalette.ElectricCyan
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                GlassStatusPill(
                    text = when {
                        uiState.isConnectingScanner -> "Enlazando..."
                        uiState.isRunningFullScan -> "Escaneando ECUs..."
                        scannerLinked -> uiState.connectedScannerName ?: "Escáner Enlazado"
                        else -> "Listo para enlazar"
                    },
                    dotColor = when {
                        uiState.isConnectingScanner || uiState.isRunningFullScan -> CockpitPalette.CautionAmber
                        scannerLinked -> CockpitPalette.SafeEmerald
                        else -> CockpitPalette.ElectricCyan
                    }
                )

                Text(
                    text = uiState.latestScanReport?.vin ?: "OBD-II / UDS",
                    color = CockpitPalette.TextSecondary,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            Brush.linearGradient(
                                listOf(
                                    CockpitPalette.ElectricCyan.copy(alpha = 0.22f),
                                    CockpitPalette.ElectricBlue.copy(alpha = 0.16f)
                                )
                            )
                        )
                        .border(1.dp, CockpitPalette.ElectricCyan.copy(alpha = 0.35f), RoundedCornerShape(14.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DirectionsCar,
                        contentDescription = null,
                        tint = CockpitPalette.ElectricCyan,
                        modifier = Modifier.size(26.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (scannerLinked) "Vehículo Conectado" else "Conecta tu Escáner OBD-II",
                        style = MaterialTheme.typography.titleLarge,
                        color = CockpitPalette.TextPrimary
                    )
                    Text(
                        text = formatRegimeEs(uiState.operatingRegime),
                        style = MaterialTheme.typography.bodyMedium,
                        color = CockpitPalette.TextSecondary
                    )
                }
            }

            uiState.scannerProfile?.let { prof ->
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = (if (prof.isSuspectV21Clone) CockpitPalette.CautionAmber else CockpitPalette.SafeEmerald).copy(alpha = 0.12f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = if (prof.isSuspectV21Clone) {
                            "Adaptador v2.1 protegido con Modo Supervivencia (ATS1)"
                        } else {
                            "Chip verificado: ${prof.chipsetFamily}"
                        },
                        color = if (prof.isSuspectV21Clone) CockpitPalette.CautionAmber else CockpitPalette.SafeEmerald,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            GlassGradientButton(
                text = when {
                    uiState.isConnectingScanner -> "Conectando adaptador..."
                    uiState.isRunningFullScan -> "Ejecutando barrido Multi-ECU..."
                    scannerLinked -> "Nuevo Escaneo Total"
                    else -> "Conectar Escáner Automático"
                },
                icon = Icons.Rounded.BluetoothSearching,
                enabled = !uiState.isConnectingScanner && !uiState.isRunningFullScan,
                onClick = onOpenScannerDiscovery,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("btn_connect_and_full_scan")
            )
        }

        // 2. Signature Neon Corner Gauge Cards (Exact visual architecture requested by user)
        Text(
            text = "Telemetría en Vivo",
            style = MaterialTheme.typography.titleMedium,
            color = CockpitPalette.TextPrimary,
            modifier = Modifier.padding(horizontal = 2.dp)
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            NeonCornerGaugeCard(
                valueText = rpmFormatted,
                labelText = "RPM",
                progressFraction = (snap.engineRpm / 7_000.0).toFloat(),
                startColor = CockpitPalette.ElectricCyan,
                endColor = CockpitPalette.ElectricCyan,
                modifier = Modifier.weight(1f)
            )
            NeonCornerGaugeCard(
                valueText = "${snap.coolantTempC.toInt()}°C",
                labelText = "Temp",
                progressFraction = (snap.coolantTempC / 130.0).toFloat(),
                startColor = CockpitPalette.SafeEmerald,
                endColor = tempColor,
                modifier = Modifier.weight(1f)
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            NeonCornerGaugeCard(
                valueText = ltftText,
                labelText = "LTFT",
                progressFraction = (0.32 + abs(snap.ltftBank1Pct) / 40.0).toFloat(),
                startColor = CockpitPalette.SafeEmerald,
                endColor = ltftEndColor,
                modifier = Modifier.weight(1f)
            )
            NeonCornerGaugeCard(
                valueText = String.format(Locale.US, "%.1f", volts),
                labelText = "V",
                progressFraction = ((volts - 9.5) / 6.0).toFloat().coerceAtLeast(0.12f),
                startColor = CockpitPalette.SafeEmerald,
                endColor = voltColor,
                modifier = Modifier.weight(1f)
            )
        }

        // Compact secondary telemetry strip
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            MiniGlassMetricPill("Velocidad", "${snap.vehicleSpeedKmh.toInt()} km/h", Modifier.weight(1f))
            MiniGlassMetricPill("STFT B1", "${snap.stftBank1Pct}%", Modifier.weight(1f))
            MiniGlassMetricPill("VE Motor", "$ve%", Modifier.weight(1f))
        }

        // 3. Voice Copilot (Screen-Locked) & Vision Engine Camera
        val voiceStateLabel = when (uiState.cabinVoiceStatus) {
            CabinCopilotLifecycleStatus.ACTIVE_SPEECH_RECOGNITION -> "Escuchando ahora... habla"
            CabinCopilotLifecycleStatus.THINKING_COPILOT -> "Consultando ${uiState.selectedProvider.name}..."
            CabinCopilotLifecycleStatus.SPEAKING_TTS -> "Respondiendo en voz alta..."
            CabinCopilotLifecycleStatus.LISTENING_SCREEN_LOCK_READY -> "En guardia (\$0 en silencio)"
            CabinCopilotLifecycleStatus.PAUSED_MUTED -> "Micrófono en pausa"
            CabinCopilotLifecycleStatus.ERROR_RECOVERABLE -> "Toca Hablar ahora para reintentar"
            CabinCopilotLifecycleStatus.STOPPED -> "Pantalla bloqueada • \$0 en silencio"
        }

        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            accentGlowColor = if (uiState.screenLockedVoiceEnabled) CockpitPalette.SafeEmerald else null
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(
                                if (uiState.screenLockedVoiceEnabled) {
                                    CockpitPalette.SafeEmerald.copy(alpha = 0.22f)
                                } else {
                                    CockpitPalette.ElectricCyan.copy(alpha = 0.14f)
                                }
                            )
                            .clickable { onTriggerTalkNow() },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Mic,
                            contentDescription = "Hablar ahora",
                            tint = if (uiState.screenLockedVoiceEnabled) CockpitPalette.SafeEmerald else CockpitPalette.ElectricCyan
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "Copiloto por Voz",
                                style = MaterialTheme.typography.titleMedium,
                                color = CockpitPalette.TextPrimary
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = CockpitPalette.ElectricCyan.copy(alpha = 0.16f)
                            ) {
                                Text(
                                    text = uiState.selectedProvider.name,
                                    color = CockpitPalette.ElectricCyan,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }
                        Text(
                            text = voiceStateLabel,
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (uiState.cabinVoiceStatus == CabinCopilotLifecycleStatus.ACTIVE_SPEECH_RECOGNITION) {
                                CockpitPalette.SafeEmerald
                            } else {
                                CockpitPalette.TextSecondary
                            }
                        )
                    }
                }
                Switch(
                    checked = uiState.screenLockedVoiceEnabled,
                    onCheckedChange = onToggleScreenLockedVoice,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color(0xFF002412),
                        checkedTrackColor = CockpitPalette.SafeEmerald
                    ),
                    modifier = Modifier.testTag("switch_screen_locked_voice")
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                GlassGradientButton(
                    text = "Hablar ahora",
                    icon = Icons.Rounded.Mic,
                    startColor = CockpitPalette.SafeEmerald,
                    endColor = CockpitPalette.ElectricCyan,
                    onClick = onTriggerTalkNow,
                    modifier = Modifier
                        .weight(1f)
                        .height(46.dp)
                        .testTag("btn_talk_now_voice")
                )

                OutlinedButton(
                    onClick = onRequestEngineBayCamera,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, CockpitPalette.ElectricCyan.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .weight(1f)
                        .height(46.dp)
                        .testTag("btn_engine_bay_camera")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PhotoCamera,
                        contentDescription = null,
                        tint = CockpitPalette.ElectricCyan,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Cámara IA", color = CockpitPalette.TextPrimary, fontWeight = FontWeight.SemiBold)
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Quick cabin prompt bar (works by touch or voice, reads reply aloud too!)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = quickPromptInput,
                    onValueChange = { quickPromptInput = it },
                    placeholder = { Text("O escribe aquí a tu copiloto...", fontSize = 13.sp) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = CockpitPalette.ElectricCyan,
                        unfocusedBorderColor = CockpitPalette.SubtleBorder,
                        focusedTextColor = CockpitPalette.TextPrimary,
                        unfocusedTextColor = CockpitPalette.TextPrimary
                    ),
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = {
                        if (quickPromptInput.isNotBlank()) {
                            onSubmitPromptText(quickPromptInput)
                            quickPromptInput = ""
                        }
                    },
                    modifier = Modifier
                        .size(46.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(CockpitPalette.ElectricCyan.copy(alpha = 0.18f))
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Send,
                        contentDescription = "Enviar",
                        tint = CockpitPalette.ElectricCyan
                    )
                }
            }

            uiState.liveUserTranscript?.let { heard ->
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "Tú: \"$heard\"",
                    style = MaterialTheme.typography.bodyMedium,
                    color = CockpitPalette.TextSecondary
                )
            }

            uiState.latestCopilotMessageEs?.let { copilotMsg ->
                Spacer(modifier = Modifier.height(8.dp))
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = Color(0x66060D1A),
                    border = BorderStroke(1.dp, CockpitPalette.ElectricCyan.copy(alpha = 0.30f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(modifier = Modifier.padding(12.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = CockpitPalette.ElectricCyan,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = copilotMsg,
                            style = MaterialTheme.typography.bodyMedium,
                            color = CockpitPalette.TextPrimary
                        )
                    }
                }
            }
        }

        // Bottom spacing for FloatingGlassBottomBar
        Spacer(modifier = Modifier.height(92.dp))
    }
}

@Composable
private fun MiniGlassMetricPill(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    GlassCard(
        modifier = modifier,
        cornerRadius = 16.dp,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Text(text = label, color = CockpitPalette.TextMuted, fontSize = 11.sp)
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = value,
            color = CockpitPalette.TextPrimary,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
fun UsedCarFraudAuditScreen(uiState: CockpitMasterUiState) {
    val report = uiState.latestScanReport
    val audit = report?.derivedPhysics?.usedCarAudit

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = "Auditoría Antifraude",
            style = MaterialTheme.typography.headlineMedium,
            color = CockpitPalette.TextPrimary
        )

        if (report == null || audit == null) {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(CockpitPalette.ElectricCyan.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Shield,
                            contentDescription = null,
                            tint = CockpitPalette.ElectricCyan,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(14.dp))
                    Column {
                        Text(
                            text = "Listo para revisar un vehículo",
                            style = MaterialTheme.typography.titleMedium,
                            color = CockpitPalette.TextPrimary
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Conecta tu escáner en Cabina para detectar si borraron fallas antes de venderlo (PID 31), monitores sin completar y códigos permanentes Modo 0A.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = CockpitPalette.TextSecondary
                        )
                    }
                }
            }
        } else {
            val suspect = audit.recentClearSuspected || audit.hiddenPermanentFaultDetected
            val statusColor = if (suspect) CockpitPalette.CriticalStopRed else CockpitPalette.SafeEmerald

            GlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("card_used_car_verdict"),
                accentGlowColor = statusColor
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(statusColor.copy(alpha = 0.18f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (suspect) Icons.Rounded.WarningAmber else Icons.Rounded.VerifiedUser,
                            contentDescription = null,
                            tint = statusColor,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = if (suspect) {
                            "ALERTA ROJA: Posible borrado reciente o falla oculta detectada"
                        } else {
                            "UNIDAD ÍNTEGRA: Monitores completos y sin borrado sospechoso"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        color = statusColor
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    MiniGlassMetricPill(
                        label = "Km desde borrado",
                        value = "${audit.pid31KmSinceClear ?: "N/D"} km",
                        modifier = Modifier.weight(1f)
                    )
                    MiniGlassMetricPill(
                        label = "Monitores pend.",
                        value = "${audit.incompleteMonitorsCount}",
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    MiniGlassMetricPill(
                        label = "Permanentes (0A)",
                        value = "${audit.permanentDtcsCount}",
                        modifier = Modifier.weight(1f)
                    )
                    MiniGlassMetricPill(
                        label = "Check Engine MIL",
                        value = if (audit.milCheckEngineOn) "ENCENDIDO" else "APAGADO",
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                MiniGlassMetricPill(
                    label = "VIN leído desde ECU (Modo 09)",
                    value = report.vin ?: "No reportado",
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        Spacer(modifier = Modifier.height(92.dp))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ByokVaultAndVinScreen(
    uiState: CockpitMasterUiState,
    onSelectTenant: (TenantSummaryDto, String) -> Unit,
    onSignOut: () -> Unit,
    onSelectProvider: (CopilotProviderId, String) -> Unit,
    onSaveByokKey: (String, String, String?, Boolean) -> Unit,
    onPickManualPdf: () -> Unit,
    onDeleteManualPdf: (VehicleManualRowDto) -> Unit = {},
    onCheckDirectOta: () -> Unit = {}
) {
    val context = LocalContext.current
    var apiKeyInput by remember { mutableStateOf("") }
    var apiKeyVisible by remember { mutableStateOf(false) }
    var modelInput by remember { mutableStateOf(uiState.selectedModelInput) }
    var saveToCloudVault by remember { mutableStateOf(uiState.isAuthenticated) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = "Ajustes, Cuenta e IA",
            style = MaterialTheme.typography.headlineMedium,
            color = CockpitPalette.TextPrimary
        )

        // 1. Account & Workspace Glass Card
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            accentGlowColor = if (uiState.isAuthenticated) CockpitPalette.ElectricCyan else CockpitPalette.CautionAmber
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    val initials = (uiState.userDisplayName.ifBlank { uiState.userEmail.ifBlank { "O" } })
                        .first().uppercaseChar().toString()
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(
                                Brush.linearGradient(listOf(CockpitPalette.ElectricCyan, CockpitPalette.ElectricBlue))
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(text = initials, color = Color(0xFF001C26), fontWeight = FontWeight.ExtraBold, fontSize = 18.sp)
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = if (uiState.isAuthenticated) {
                                uiState.userDisplayName.ifBlank { "Cuenta obdAI" }
                            } else {
                                "Modo Local (Sin Cuenta)"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            color = CockpitPalette.TextPrimary
                        )
                        Text(
                            text = if (uiState.isAuthenticated) {
                                "${uiState.userEmail} • ${uiState.activeTenant?.name ?: "Personal"}"
                            } else {
                                "Inicia sesión o regístrate para sincronizar historial e IA"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = CockpitPalette.TextSecondary
                        )
                    }
                }
                IconButton(onClick = onSignOut, modifier = Modifier.testTag("btn_sign_out")) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Logout,
                        contentDescription = if (uiState.isAuthenticated) "Cerrar sesión" else "Ir a Iniciar sesión",
                        tint = CockpitPalette.ElectricCyan
                    )
                }
            }

            if (uiState.availableTenants.size > 1) {
                Spacer(modifier = Modifier.height(10.dp))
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

        // 2. Cerebro Multi-IA (BYOK)
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Key, contentDescription = null, tint = CockpitPalette.ElectricCyan)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Conecta tu Llave de IA (BYOK)",
                    style = MaterialTheme.typography.titleMedium,
                    color = CockpitPalette.TextPrimary
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Pega tu API Key una sola vez (Gemini, OpenAI, Claude, DeepSeek, MiniMax) para desbloquear explicaciones inteligentes y visión del motor.",
                style = MaterialTheme.typography.bodyMedium,
                color = CockpitPalette.TextSecondary
            )

            Spacer(modifier = Modifier.height(10.dp))

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                for (prov in CopilotProviderId.entries) {
                    val selected = uiState.selectedProvider == prov
                    FilterChip(
                        selected = selected,
                        onClick = { onSelectProvider(prov, modelInput) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = CockpitPalette.ElectricCyan.copy(alpha = 0.22f),
                            selectedLabelColor = CockpitPalette.ElectricCyan,
                            containerColor = Color(0x660B1424),
                            labelColor = CockpitPalette.TextPrimary
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = selected,
                            borderColor = CockpitPalette.SubtleBorder,
                            selectedBorderColor = CockpitPalette.ElectricCyan
                        ),
                        label = { Text(prov.name, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium) }
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            OutlinedTextField(
                value = apiKeyInput,
                onValueChange = { apiKeyInput = it },
                label = { Text("API Key de ${uiState.selectedProvider.name}") },
                trailingIcon = {
                    IconButton(onClick = { apiKeyVisible = !apiKeyVisible }) {
                        Icon(
                            imageVector = if (apiKeyVisible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                            contentDescription = "Ver llave",
                            tint = CockpitPalette.TextSecondary
                        )
                    }
                },
                visualTransformation = if (apiKeyVisible) VisualTransformation.None else PasswordVisualTransformation(),
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = CockpitPalette.ElectricCyan,
                    unfocusedBorderColor = CockpitPalette.SubtleBorder,
                    focusedTextColor = CockpitPalette.TextPrimary,
                    unfocusedTextColor = CockpitPalette.TextPrimary
                ),
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(8.dp))

            OutlinedTextField(
                value = modelInput,
                onValueChange = {
                    modelInput = it
                    onSelectProvider(uiState.selectedProvider, it)
                },
                label = { Text("Modelo opcional (vacío = automático)") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = CockpitPalette.ElectricCyan,
                    unfocusedBorderColor = CockpitPalette.SubtleBorder,
                    focusedTextColor = CockpitPalette.TextPrimary,
                    unfocusedTextColor = CockpitPalette.TextPrimary
                ),
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(6.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.clickable { saveToCloudVault = !saveToCloudVault }
            ) {
                Checkbox(
                    checked = saveToCloudVault,
                    onCheckedChange = { saveToCloudVault = it },
                    colors = CheckboxDefaults.colors(checkedColor = CockpitPalette.ElectricCyan)
                )
                Text(
                    text = if (saveToCloudVault) {
                        "Guardar en bóveda privada en la nube (Supabase Vault)"
                    } else {
                        "Guardar solo cifrada en este celular (Keystore AES-256)"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = CockpitPalette.TextSecondary
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            GlassGradientButton(
                text = "Guardar Llave Cifrada",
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
            )
        }

        // 3. PDF Service Manuals
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Description, contentDescription = null, tint = CockpitPalette.SafeEmerald)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Manuales de Servicio PDF",
                    style = MaterialTheme.typography.titleMedium,
                    color = CockpitPalette.TextPrimary
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Sube el manual de usuario o taller para que el copiloto consulte torques, fusibles y diagramas reales.",
                style = MaterialTheme.typography.bodyMedium,
                color = CockpitPalette.TextSecondary
            )

            if (uiState.uploadedManuals.isNotEmpty()) {
                Spacer(modifier = Modifier.height(12.dp))
                for (manual in uiState.uploadedManuals) {
                    val isReady = manual.indexingStatus.equals("ready", ignoreCase = true)
                    val statusTint = if (isReady) CockpitPalette.SafeEmerald else CockpitPalette.CautionAmber
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = Color(0x6608101E),
                        border = BorderStroke(1.dp, statusTint.copy(alpha = 0.35f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Description,
                                contentDescription = null,
                                tint = statusTint,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = manual.title,
                                    color = CockpitPalette.TextPrimary,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 13.5.sp
                                )
                                val pagesLabel = manual.pageCount?.let { "$it págs • " } ?: ""
                                Text(
                                    text = pagesLabel + if (isReady) "Listo para IA" else "Indexando...",
                                    color = statusTint,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                            IconButton(
                                onClick = { onDeleteManualPdf(manual) },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = "Eliminar manual",
                                    tint = CockpitPalette.TextSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            OutlinedButton(
                onClick = onPickManualPdf,
                enabled = !uiState.isUploadingManual,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, CockpitPalette.SafeEmerald.copy(alpha = 0.65f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = if (uiState.isUploadingManual) {
                        "Subiendo e indexando PDF..."
                    } else {
                        "Seleccionar y Subir Manual PDF"
                    },
                    color = CockpitPalette.SafeEmerald,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        // 4. Direct APK OTA Updates (obdai.frkqr.com)
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.SystemUpdate, contentDescription = null, tint = CockpitPalette.ElectricCyan)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Actualización Directa APK",
                        style = MaterialTheme.typography.titleMedium,
                        color = CockpitPalette.TextPrimary
                    )
                }
                Text(
                    text = "v${BuildConfig.VERSION_NAME}",
                    color = CockpitPalette.ElectricCyan,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            OutlinedButton(
                onClick = onCheckDirectOta,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, CockpitPalette.SubtleBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("btn_check_direct_ota")
            ) {
                Text("Buscar Actualización Directa OTA", color = CockpitPalette.TextPrimary)
            }
            uiState.availableOtaUpdate?.let { ota ->
                Spacer(modifier = Modifier.height(10.dp))
                GlassGradientButton(
                    text = "Descargar e Instalar v${ota.versionName}",
                    startColor = CockpitPalette.SafeEmerald,
                    endColor = CockpitPalette.ElectricCyan,
                    onClick = {
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(ota.apkDownloadUrl)))
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        Spacer(modifier = Modifier.height(92.dp))
    }
}
