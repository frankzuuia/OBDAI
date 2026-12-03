package com.frkqr.obdai.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.frkqr.obdai.engine.model.DetectedFaultRecord
import com.frkqr.obdai.engine.model.DtcCategory
import com.frkqr.obdai.engine.model.DtcExplanationModalPayload
import com.frkqr.obdai.engine.model.UrgencyLevel
import com.frkqr.obdai.engine.model.WizardStateSnapshotPayload
import com.frkqr.obdai.ui.components.GlassCard
import com.frkqr.obdai.ui.components.GlassGradientButton
import com.frkqr.obdai.ui.theme.CockpitPalette
import com.frkqr.obdai.ui.viewmodel.CockpitMasterUiState

fun urgencyBadgeColor(urgency: UrgencyLevel): Color =
    when (urgency) {
        UrgencyLevel.SAFE_MONITOR -> CockpitPalette.SafeEmerald
        UrgencyLevel.CAUTION_SERVICE_SOON -> CockpitPalette.CautionAmber
        UrgencyLevel.HIGH_LIMIT_LOAD -> CockpitPalette.HighLoadOrange
        UrgencyLevel.CRITICAL_STOP_NOW -> CockpitPalette.CriticalStopRed
    }

fun categoryLabelEs(category: DtcCategory): String =
    when (category) {
        DtcCategory.MODE_03_ACTIVE -> "Activos (03)"
        DtcCategory.MODE_07_PENDING -> "Pendientes (07)"
        DtcCategory.MODE_0A_PERMANENT -> "Permanentes (0A)"
        DtcCategory.MODE_06_MONITOR -> "Modo 06"
        DtcCategory.UDS_0X19_EXTENDED -> "UDS (0x19)"
    }

@Composable
fun DividedDtcsScreen(
    uiState: CockpitMasterUiState,
    onSelectCategory: (DtcCategory) -> Unit,
    onTapVerFault: (DetectedFaultRecord) -> Unit,
    onTapOpenMode04Clear: () -> Unit
) {
    val allFaults = uiState.latestScanReport?.allDividedFaultRecords().orEmpty()
    val filtered = allFaults.filter { it.category == uiState.selectedDtcCategoryFilter }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Códigos de Falla Divididos",
                    style = MaterialTheme.typography.titleLarge,
                    color = CockpitPalette.TextPrimary
                )
                Text(
                    text = "${allFaults.size} hallazgos totales • Toca Ver para diagnóstico IA",
                    style = MaterialTheme.typography.bodyMedium,
                    color = CockpitPalette.TextSecondary
                )
            }
            OutlinedButton(
                onClick = onTapOpenMode04Clear,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, CockpitPalette.CautionAmber.copy(alpha = 0.7f)),
                modifier = Modifier.testTag("btn_open_mode04_clear")
            ) {
                Icon(
                    imageVector = Icons.Rounded.DeleteSweep,
                    contentDescription = null,
                    tint = CockpitPalette.CautionAmber,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Borrar (04)", color = CockpitPalette.CautionAmber, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(DtcCategory.entries) { cat ->
                val count = allFaults.count { it.category == cat }
                val selected = uiState.selectedDtcCategoryFilter == cat
                FilterChip(
                    selected = selected,
                    onClick = { onSelectCategory(cat) },
                    modifier = Modifier.testTag("chip_cat_${cat.name}"),
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = CockpitPalette.ElectricCyan.copy(alpha = 0.22f),
                        selectedLabelColor = CockpitPalette.ElectricCyan,
                        containerColor = Color(0x660B1424),
                        labelColor = CockpitPalette.TextSecondary
                    ),
                    border = FilterChipDefaults.filterChipBorder(
                        enabled = true,
                        selected = selected,
                        borderColor = CockpitPalette.SubtleBorder,
                        selectedBorderColor = CockpitPalette.ElectricCyan
                    ),
                    label = { Text("${categoryLabelEs(cat)} [$count]") }
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        if (filtered.isEmpty()) {
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                accentGlowColor = CockpitPalette.SafeEmerald
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(CockpitPalette.SafeEmerald.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = CockpitPalette.SafeEmerald
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = "Sin códigos registrados en ${categoryLabelEs(uiState.selectedDtcCategoryFilter)}.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = CockpitPalette.TextSecondary
                    )
                }
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 100.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(filtered, key = { "${it.ecuAddress}:${it.category}:${it.code}" }) { fault ->
                    val accent = urgencyBadgeColor(fault.urgency)
                    GlassCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("card_dtc_${fault.code}"),
                        accentGlowColor = accent,
                        cornerRadius = 18.dp,
                        contentPadding = PaddingValues(14.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = accent.copy(alpha = 0.16f),
                                        border = BorderStroke(1.dp, accent.copy(alpha = 0.5f))
                                    ) {
                                        Text(
                                            text = fault.code,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = accent,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text(
                                        text = "${fault.ecuModuleName} (${fault.ecuAddress})",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = CockpitPalette.TextSecondary
                                    )
                                }
                                fault.mode02FreezeFrame?.let { ff ->
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = "Freeze Frame: ${ff.engineRpm?.toInt() ?: 0} RPM | ${ff.coolantTempC?.toInt() ?: 0}°C | ${ff.vehicleSpeedKmh?.toInt() ?: 0} km/h",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = CockpitPalette.ElectricCyan
                                    )
                                }
                                fault.mode06TestResult?.let { m06 ->
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = "${m06.monitorName}: ${m06.measuredValue} ${m06.unitLabel} (Máx ${m06.maxLimit})",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = CockpitPalette.CautionAmber
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.width(10.dp))

                            Button(
                                onClick = { onTapVerFault(fault) },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.testTag("btn_ver_${fault.code}"),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = CockpitPalette.ElectricCyan,
                                    contentColor = Color(0xFF002028)
                                )
                            ) {
                                Text("Ver", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun DtcExplanationModalDialog(
    modal: DtcExplanationModalPayload,
    isThinking: Boolean,
    onDismiss: () -> Unit,
    onLaunchRepairWizard: () -> Unit
) {
    val context = LocalContext.current

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        GlassCard(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .testTag("modal_dtc_explanation"),
            cornerRadius = 26.dp,
            accentGlowColor = CockpitPalette.ElectricCyan,
            contentPadding = PaddingValues(20.dp)
        ) {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = CockpitPalette.ElectricCyan)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Diagnóstico IA — Código ${modal.dtcCode}",
                            style = MaterialTheme.typography.titleLarge,
                            color = CockpitPalette.ElectricCyan
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Cerrar", tint = CockpitPalette.TextSecondary)
                    }
                }

                if (isThinking) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Correlacionando sensores en vivo y VIN con IA...",
                        style = MaterialTheme.typography.bodyMedium,
                        color = CockpitPalette.CautionAmber
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "¿Qué significa en lenguaje natural?",
                    style = MaterialTheme.typography.titleMedium,
                    color = CockpitPalette.TextPrimary
                )
                Text(
                    text = modal.plainMeaningEs,
                    style = MaterialTheme.typography.bodyLarge,
                    color = CockpitPalette.TextSecondary,
                    modifier = Modifier.padding(top = 4.dp)
                )

                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "Cruce con tus sensores reales:",
                    style = MaterialTheme.typography.titleMedium,
                    color = CockpitPalette.TextPrimary
                )
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = Color(0x6608101E),
                    border = BorderStroke(1.dp, CockpitPalette.ElectricCyan.copy(alpha = 0.30f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp)
                ) {
                    Text(
                        text = modal.sensorCorrelationEs,
                        style = MaterialTheme.typography.bodyMedium,
                        color = CockpitPalette.ElectricCyan,
                        modifier = Modifier.padding(12.dp)
                    )
                }

                if (modal.rootCausesInThisEngineEs.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "Causas probables en este motor:",
                        style = MaterialTheme.typography.titleMedium,
                        color = CockpitPalette.TextPrimary
                    )
                    for (cause in modal.rootCausesInThisEngineEs) {
                        Text(
                            text = "• $cause",
                            style = MaterialTheme.typography.bodyMedium,
                            color = CockpitPalette.TextSecondary,
                            modifier = Modifier.padding(top = 3.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "¿Puedo seguir manejando?",
                    style = MaterialTheme.typography.titleMedium,
                    color = urgencyBadgeColor(modal.urgency)
                )
                Text(
                    text = modal.canKeepDrivingGuidanceEs,
                    style = MaterialTheme.typography.bodyMedium,
                    color = CockpitPalette.TextPrimary,
                    modifier = Modifier.padding(top = 4.dp)
                )

                if (!modal.optionalReferenceVideoUrl.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedButton(
                        onClick = {
                            runCatching {
                                context.startActivity(
                                    Intent(Intent.ACTION_VIEW, Uri.parse(modal.optionalReferenceVideoUrl))
                                )
                            }
                        },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Ver video de apoyo (Opcional)")
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
                GlassGradientButton(
                    text = "Indicaciones para reparar (Paso a Paso)",
                    icon = Icons.Rounded.Build,
                    startColor = CockpitPalette.SafeEmerald,
                    endColor = CockpitPalette.ElectricCyan,
                    onClick = onLaunchRepairWizard,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("btn_indicaciones_reparar")
                )

                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Cerrar", color = CockpitPalette.TextSecondary)
                }
            }
        }
    }
}

@Composable
fun TwoPhaseRepairWizardDialog(
    dtcCode: String,
    wizard: WizardStateSnapshotPayload?,
    isThinking: Boolean,
    onTapComenzar: () -> Unit,
    onTapSiguiente: () -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        GlassCard(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .testTag("sheet_two_phase_wizard"),
            cornerRadius = 26.dp,
            accentGlowColor = CockpitPalette.SafeEmerald,
            contentPadding = PaddingValues(20.dp)
        ) {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                val phaseHeader = when (wizard?.currentPhase) {
                    "phase_2_repair" -> "FASE 2: REPARACIÓN PASO A PASO Y VERIFICACIÓN"
                    "completed_verified" -> "REPARACIÓN COMPLETADA Y VERIFICADA"
                    else -> "FASE 1: DIAGNÓSTICO EXACTO (Confirmar falla antes de gastar)"
                }

                Text(
                    text = "Asistente Guiado — $dtcCode",
                    style = MaterialTheme.typography.titleLarge,
                    color = CockpitPalette.SafeEmerald
                )
                Text(
                    text = phaseHeader,
                    style = MaterialTheme.typography.labelLarge,
                    color = CockpitPalette.ElectricCyan,
                    modifier = Modifier.padding(top = 4.dp)
                )
                Text(
                    text = "Control táctil y por voz activo (di \"Comenzar\" o \"Siguiente\").",
                    style = MaterialTheme.typography.bodyMedium,
                    color = CockpitPalette.TextSecondary,
                    modifier = Modifier.padding(top = 4.dp)
                )

                Spacer(modifier = Modifier.height(14.dp))

                val activeStep = wizard?.currentActiveStep()
                if (wizard == null || activeStep == null) {
                    Text(
                        text = if (isThinking) {
                            "Generando plan paso a paso específico para tu vehículo..."
                        } else {
                            "Presiona Comenzar para iniciar el Paso 1 de diagnóstico guiado y confirmar con exactitud la pieza dañada antes de comprar refacciones."
                        },
                        style = MaterialTheme.typography.bodyLarge,
                        color = CockpitPalette.TextPrimary
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    GlassGradientButton(
                        text = "Comenzar",
                        icon = Icons.Rounded.PlayArrow,
                        enabled = !isThinking,
                        startColor = CockpitPalette.SafeEmerald,
                        endColor = CockpitPalette.ElectricCyan,
                        onClick = onTapComenzar,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("btn_wizard_comenzar")
                    )
                } else {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("card_wizard_active_step"),
                        shape = RoundedCornerShape(18.dp),
                        color = Color(0x7708101E),
                        border = BorderStroke(1.dp, CockpitPalette.ElectricCyan.copy(alpha = 0.45f))
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text(
                                text = "Paso ${activeStep.stepOrder} de ${wizard.steps.size}: ${activeStep.title}",
                                style = MaterialTheme.typography.titleMedium,
                                color = CockpitPalette.ElectricCyan
                            )
                            if (!activeStep.safetyWarning.isNullOrBlank()) {
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = "Seguridad: ${activeStep.safetyWarning}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = CockpitPalette.CautionAmber
                                )
                            }
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = activeStep.instructionNatural,
                                style = MaterialTheme.typography.bodyLarge,
                                color = CockpitPalette.TextPrimary
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    if (wizard.currentPhase != "completed_verified") {
                        val nextBtnLabel = if (wizard.currentStepOrder < wizard.steps.size) {
                            "Siguiente (Ir al Paso ${wizard.currentStepOrder + 1})"
                        } else if (wizard.currentPhase == "phase_1_diagnosis") {
                            "Siguiente (Pasar a Fase 2: Reparar)"
                        } else {
                            "Finalizar y Verificar"
                        }

                        GlassGradientButton(
                            text = nextBtnLabel,
                            enabled = !isThinking,
                            onClick = onTapSiguiente,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("btn_wizard_siguiente")
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Cerrar Asistente", color = CockpitPalette.TextSecondary)
                }
            }
        }
    }
}

@Composable
fun SafeMode04ClearDialog(
    uiState: CockpitMasterUiState,
    onToggleAcknowledge: (Boolean) -> Unit,
    onExecuteSafeClear: () -> Unit,
    onDismiss: () -> Unit
) {
    val gate = uiState.evaluateCurrentMode04SafetyGate()
    val permanentCodes = uiState.latestScanReport?.permanentDtcsMode0A?.map { it.code }.orEmpty()

    Dialog(onDismissRequest = onDismiss) {
        GlassCard(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("dialog_mode04_clear"),
            cornerRadius = 24.dp,
            accentGlowColor = CockpitPalette.CautionAmber,
            contentPadding = PaddingValues(20.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = CockpitPalette.CautionAmber)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Borrado Profesional de Códigos (Modo 04)",
                    style = MaterialTheme.typography.titleLarge,
                    color = CockpitPalette.CautionAmber
                )
            }
            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = "• Switch en ON (KOEO): ${if (uiState.ignitionKoeoConfirmedByUser) "OK" else "FALTA"}\n" +
                    "• Motor Apagado (RPM == 0): ${if (uiState.liveTelemetry.engineRpm == 0.0) "OK (0 RPM)" else "BLOQUEADO (${uiState.liveTelemetry.engineRpm.toInt()} RPM)"}\n" +
                    "• Respaldo Forense Previo: ${if (uiState.latestScanReport != null) "GUARDADO" else "REQUIERE ESCANEO PREVIO"}",
                style = MaterialTheme.typography.bodyMedium,
                color = CockpitPalette.TextPrimary
            )

            if (permanentCodes.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Nota Modo 0A: Los códigos permanentes (${permanentCodes.joinToString()}) solo se borran solos al completar el Ciclo de Manejo tras reparar la pieza.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = CockpitPalette.ElectricCyan
                )
            }

            Spacer(modifier = Modifier.height(10.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Checkbox(
                    checked = uiState.userAcknowledgedReadinessReset,
                    onCheckedChange = onToggleAcknowledge,
                    colors = CheckboxDefaults.colors(checkedColor = CockpitPalette.CautionAmber),
                    modifier = Modifier.testTag("chk_mode04_ack")
                )
                Text(
                    text = "Confirmo que borrar reinicia los Monitores de Verificación Vehicular a INCOMPLETO y pone PID 31 en 0 km.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = CockpitPalette.TextSecondary
                )
            }

            Spacer(modifier = Modifier.height(14.dp))
            Button(
                onClick = onExecuteSafeClear,
                enabled = gate.allowed,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("btn_confirm_mode04_execute"),
                colors = ButtonDefaults.buttonColors(
                    containerColor = CockpitPalette.CriticalStopRed,
                    contentColor = Color.White,
                    disabledContainerColor = Color(0xFF283040),
                    disabledContentColor = CockpitPalette.TextMuted
                )
            ) {
                Text("Confirmar Borrado Seguro Modo 04", fontWeight = FontWeight.Bold)
            }

            Spacer(modifier = Modifier.height(8.dp))
            OutlinedButton(
                onClick = onDismiss,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Cancelar", color = CockpitPalette.TextSecondary)
            }
        }
    }
}
