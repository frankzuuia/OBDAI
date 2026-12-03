package com.frkqr.obdai.ui.screens

import android.content.Intent
import android.net.Uri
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.frkqr.obdai.engine.model.DetectedFaultRecord
import com.frkqr.obdai.engine.model.DtcCategory
import com.frkqr.obdai.engine.model.DtcExplanationModalPayload
import com.frkqr.obdai.engine.model.UrgencyLevel
import com.frkqr.obdai.engine.model.WizardStateSnapshotPayload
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

@OptIn(ExperimentalLayoutApi::class)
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
            .padding(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Códigos de Falla Divididos",
                style = MaterialTheme.typography.titleLarge
            )
            OutlinedButton(
                onClick = onTapOpenMode04Clear,
                modifier = Modifier.testTag("btn_open_mode04_clear"),
                border = BorderStroke(1.dp, CockpitPalette.CautionAmber)
            ) {
                Text("Borrar Fallas (04)", color = CockpitPalette.CautionAmber)
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            for (cat in DtcCategory.entries) {
                val count = allFaults.count { it.category == cat }
                FilterChip(
                    selected = uiState.selectedDtcCategoryFilter == cat,
                    onClick = { onSelectCategory(cat) },
                    modifier = Modifier.testTag("chip_cat_${cat.name}"),
                    label = { Text("${categoryLabelEs(cat)} [$count]") }
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        if (filtered.isEmpty()) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = CockpitPalette.CardSurface)
            ) {
                Text(
                    text = "Sin códigos registrados en ${categoryLabelEs(uiState.selectedDtcCategoryFilter)}.",
                    modifier = Modifier.padding(20.dp),
                    color = CockpitPalette.TextSecondary
                )
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(filtered, key = { "${it.ecuAddress}:${it.category}:${it.code}" }) { fault ->
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("card_dtc_${fault.code}"),
                        colors = CardDefaults.cardColors(containerColor = CockpitPalette.CardSurface),
                        border = BorderStroke(1.dp, urgencyBadgeColor(fault.urgency))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = fault.code,
                                        style = MaterialTheme.typography.titleLarge,
                                        color = urgencyBadgeColor(fault.urgency)
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text(
                                        text = "${fault.ecuModuleName} (${fault.ecuAddress})",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = CockpitPalette.TextSecondary
                                    )
                                }
                                fault.mode02FreezeFrame?.let { ff ->
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = "Freeze Frame: ${ff.engineRpm?.toInt() ?: 0} RPM | ${ff.coolantTempC?.toInt() ?: 0}°C | ${ff.vehicleSpeedKmh?.toInt() ?: 0} km/h",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = CockpitPalette.ElectricCyan
                                    )
                                }
                                fault.mode06TestResult?.let { m06 ->
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = "${m06.monitorName}: ${m06.measuredValue} ${m06.unitLabel} (Máx ${m06.maxLimit})",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = CockpitPalette.CautionAmber
                                    )
                                }
                            }

                            Button(
                                onClick = { onTapVerFault(fault) },
                                modifier = Modifier.testTag("btn_ver_${fault.code}"),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = CockpitPalette.ElectricCyan,
                                    contentColor = Color(0xFF002229)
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
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .testTag("modal_dtc_explanation"),
            shape = MaterialTheme.shapes.large,
            color = CockpitPalette.ElevatedPanel,
            border = BorderStroke(1.dp, CockpitPalette.ElectricCyan)
        ) {
            Column(
                modifier = Modifier
                    .padding(20.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    text = "Diagnóstico IA — Código ${modal.dtcCode}",
                    style = MaterialTheme.typography.titleLarge,
                    color = CockpitPalette.ElectricCyan
                )
                if (isThinking) {
                    Spacer(modifier = Modifier.height(4.dp))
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
                    modifier = Modifier.padding(top = 4.dp)
                )

                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "Cruce con tus sensores reales:",
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    text = modal.sensorCorrelationEs,
                    style = MaterialTheme.typography.bodyMedium,
                    color = CockpitPalette.ElectricCyan,
                    modifier = Modifier.padding(top = 4.dp)
                )

                if (modal.rootCausesInThisEngineEs.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "Causas probables en este motor:",
                        style = MaterialTheme.typography.titleMedium
                    )
                    for (cause in modal.rootCausesInThisEngineEs) {
                        Text(
                            text = "• $cause",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(top = 2.dp)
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
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Ver video de apoyo (Opcional)")
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
                Button(
                    onClick = onLaunchRepairWizard,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("btn_indicaciones_reparar"),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CockpitPalette.SafeEmerald,
                        contentColor = Color(0xFF002611)
                    )
                ) {
                    Text("Indicaciones para reparar (Paso a Paso)", fontWeight = FontWeight.Bold)
                }

                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Cerrar")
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
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .testTag("sheet_two_phase_wizard"),
            shape = MaterialTheme.shapes.large,
            color = CockpitPalette.ElevatedPanel,
            border = BorderStroke(1.dp, CockpitPalette.SafeEmerald)
        ) {
            Column(
                modifier = Modifier
                    .padding(20.dp)
                    .verticalScroll(rememberScrollState())
            ) {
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
                        style = MaterialTheme.typography.bodyLarge
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Button(
                        onClick = onTapComenzar,
                        enabled = !isThinking,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("btn_wizard_comenzar"),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CockpitPalette.SafeEmerald,
                            contentColor = Color(0xFF002611)
                        )
                    ) {
                        Text("Comenzar", fontWeight = FontWeight.Bold)
                    }
                } else {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("card_wizard_active_step"),
                        colors = CardDefaults.cardColors(containerColor = CockpitPalette.CardSurface),
                        border = BorderStroke(1.dp, CockpitPalette.SubtleBorder)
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
                                style = MaterialTheme.typography.bodyLarge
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

                        Button(
                            onClick = onTapSiguiente,
                            enabled = !isThinking,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("btn_wizard_siguiente"),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = CockpitPalette.ElectricCyan,
                                contentColor = Color(0xFF002229)
                            )
                        ) {
                            Text(nextBtnLabel, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Cerrar Asistente")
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
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("dialog_mode04_clear"),
            shape = MaterialTheme.shapes.large,
            color = CockpitPalette.ElevatedPanel,
            border = BorderStroke(1.dp, CockpitPalette.CautionAmber)
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Text(
                    text = "Borrado Profesional de Códigos (Modo 04)",
                    style = MaterialTheme.typography.titleLarge,
                    color = CockpitPalette.CautionAmber
                )
                Spacer(modifier = Modifier.height(10.dp))

                Text(
                    text = "• Switch en ON (KOEO): ${if (uiState.ignitionKoeoConfirmedByUser) "OK" else "FALTA"}\n" +
                        "• Motor Apagado (RPM == 0): ${if (uiState.liveTelemetry.engineRpm == 0.0) "OK (0 RPM)" else "BLOQUEADO (${uiState.liveTelemetry.engineRpm.toInt()} RPM)"}\n" +
                        "• Respaldo Forense Previo: ${if (uiState.latestScanReport != null) "GUARDADO" else "REQUIERE ESCANEO PREVIO"}",
                    style = MaterialTheme.typography.bodyMedium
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
                        modifier = Modifier.testTag("chk_mode04_ack")
                    )
                    Text(
                        text = "Confirmo que borrar reinicia los Monitores de Verificación Vehicular a INCOMPLETO y pone PID 31 en 0 km.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))
                Button(
                    onClick = onExecuteSafeClear,
                    enabled = gate.allowed,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("btn_confirm_mode04_execute"),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CockpitPalette.CriticalStopRed,
                        contentColor = Color.White
                    )
                ) {
                    Text("Confirmar Borrado Seguro Modo 04", fontWeight = FontWeight.Bold)
                }

                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
                    Text("Cancelar")
                }
            }
        }
    }
}
