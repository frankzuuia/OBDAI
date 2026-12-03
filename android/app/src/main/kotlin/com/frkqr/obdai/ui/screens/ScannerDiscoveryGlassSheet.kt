package com.frkqr.obdai.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.BluetoothSearching
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.frkqr.obdai.engine.model.ScannerTransportKind
import com.frkqr.obdai.hardware.DiscoveredObdScanner
import com.frkqr.obdai.ui.components.GlassCard
import com.frkqr.obdai.ui.components.GlassGradientButton
import com.frkqr.obdai.ui.theme.CockpitPalette
import com.frkqr.obdai.ui.viewmodel.CockpitMasterUiState

private fun iconForTransport(transport: ScannerTransportKind): ImageVector =
    when (transport) {
        ScannerTransportKind.BLE_GATT -> Icons.Rounded.BluetoothSearching
        ScannerTransportKind.BLUETOOTH_CLASSIC_SPP -> Icons.Rounded.Bluetooth
        ScannerTransportKind.WIFI_TCP -> Icons.Rounded.Wifi
        ScannerTransportKind.USB_OTG -> Icons.Rounded.Usb
    }

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ScannerDiscoveryGlassSheet(
    uiState: CockpitMasterUiState,
    onSelectScanner: (DiscoveredObdScanner) -> Unit,
    onRetryDiscovery: () -> Unit,
    onToggleAdvancedManual: () -> Unit,
    onChangeManualInput: (ScannerTransportKind, String) -> Unit,
    onConnectManual: () -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        GlassCard(
            modifier = Modifier
                .fillMaxWidth(0.93f)
                .testTag("modal_scanner_discovery"),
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
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Conexión Automática OBD-II",
                            style = MaterialTheme.typography.titleLarge,
                            color = CockpitPalette.TextPrimary
                        )
                        Text(
                            text = "Detecta Bluetooth, BLE, USB-OTG y Wi-Fi sin escribir IPs.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = CockpitPalette.TextSecondary
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Cerrar", tint = CockpitPalette.TextSecondary)
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                if (uiState.isScanningNearbyAdapters) {
                    ScannerRadarPulseRow()
                    Spacer(modifier = Modifier.height(12.dp))
                } else if (uiState.discoveredScanners.isEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = Color(0x5508101E),
                        border = BorderStroke(1.dp, CockpitPalette.SubtleBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.BluetoothSearching,
                                contentDescription = null,
                                tint = CockpitPalette.CautionAmber,
                                modifier = Modifier.size(34.dp)
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "No se detectó ningún escáner cerca",
                                style = MaterialTheme.typography.titleMedium,
                                color = CockpitPalette.TextPrimary
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "1. Conecta el adaptador al puerto OBD-II debajo del volante.\n" +
                                    "2. Pon la llave del auto en Switch ON.\n" +
                                    "3. Activa Bluetooth en tu teléfono (o conecta el cable USB / Wi-Fi OBD).",
                                style = MaterialTheme.typography.bodyMedium,
                                color = CockpitPalette.TextSecondary
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            GlassGradientButton(
                                text = "Buscar de nuevo",
                                icon = Icons.Rounded.Refresh,
                                onClick = onRetryDiscovery,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                } else {
                    Text(
                        text = "Escáneres detectados (${uiState.discoveredScanners.size})",
                        style = MaterialTheme.typography.labelLarge,
                        color = CockpitPalette.SafeEmerald
                    )
                    Spacer(modifier = Modifier.height(8.dp))

                    uiState.discoveredScanners.forEach { item ->
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 10.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .clickable { onSelectScanner(item) }
                                .testTag("discovered_scanner_${item.id}"),
                            shape = RoundedCornerShape(18.dp),
                            color = Color(0x88101C32),
                            border = BorderStroke(
                                1.dp,
                                if (item.confidenceScore >= 80) CockpitPalette.ElectricCyan.copy(alpha = 0.65f) else CockpitPalette.SubtleBorder
                            )
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(42.dp)
                                        .clip(CircleShape)
                                        .background(CockpitPalette.ElectricCyan.copy(alpha = 0.14f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = iconForTransport(item.transport),
                                        contentDescription = null,
                                        tint = CockpitPalette.ElectricCyan,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = item.displayName,
                                            style = MaterialTheme.typography.titleMedium,
                                            color = CockpitPalette.TextPrimary
                                        )
                                        if (item.confidenceScore >= 85) {
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Surface(
                                                shape = RoundedCornerShape(50),
                                                color = CockpitPalette.SafeEmerald.copy(alpha = 0.18f)
                                            ) {
                                                Text(
                                                    text = "Auto",
                                                    color = CockpitPalette.SafeEmerald,
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                    }
                                    Text(
                                        text = item.subtitleEs,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = CockpitPalette.TextSecondary
                                    )
                                }
                                Icon(
                                    imageVector = Icons.Rounded.ChevronRight,
                                    contentDescription = "Conectar",
                                    tint = CockpitPalette.ElectricCyan
                                )
                            }
                        }
                    }

                    TextButton(
                        onClick = onRetryDiscovery,
                        modifier = Modifier.align(Alignment.End)
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, tint = CockpitPalette.ElectricCyan, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Volver a escanear", color = CockpitPalette.ElectricCyan)
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                // Hidden unless user explicitly taps "Conexión manual avanzada"
                TextButton(
                    onClick = onToggleAdvancedManual,
                    modifier = Modifier.testTag("btn_toggle_manual_scanner")
                ) {
                    Icon(Icons.Rounded.Tune, contentDescription = null, tint = CockpitPalette.TextSecondary, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (uiState.showAdvancedManualScanner) "Ocultar conexión manual" else "Conexión manual avanzada (IP / MAC)",
                        color = CockpitPalette.TextSecondary,
                        fontSize = 12.5.sp
                    )
                }

                AnimatedVisibility(visible = uiState.showAdvancedManualScanner) {
                    Column(modifier = Modifier.padding(top = 8.dp)) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            for (kind in ScannerTransportKind.entries) {
                                val label = when (kind) {
                                    ScannerTransportKind.BLE_GATT -> "BLE"
                                    ScannerTransportKind.BLUETOOTH_CLASSIC_SPP -> "BT SPP"
                                    ScannerTransportKind.WIFI_TCP -> "Wi-Fi"
                                    ScannerTransportKind.USB_OTG -> "USB-OTG"
                                }
                                FilterChip(
                                    selected = uiState.selectedTransport == kind,
                                    onClick = { onChangeManualInput(kind, uiState.scannerAddressInput) },
                                    label = { Text(label) }
                                )
                            }
                        }
                        if (uiState.selectedTransport != ScannerTransportKind.USB_OTG) {
                            Spacer(modifier = Modifier.height(8.dp))
                            OutlinedTextField(
                                value = uiState.scannerAddressInput,
                                onValueChange = { onChangeManualInput(uiState.selectedTransport, it) },
                                label = {
                                    Text(
                                        if (uiState.selectedTransport == ScannerTransportKind.WIFI_TCP) {
                                            "IP:Puerto (ej. 192.168.0.10:35000)"
                                        } else {
                                            "Dirección MAC (ej. 00:1D:A5:68:98:8B)"
                                        }
                                    )
                                },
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
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        GlassGradientButton(
                            text = "Conectar manualmente",
                            onClick = onConnectManual,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ScannerRadarPulseRow() {
    val transition = rememberInfiniteTransition(label = "scanner_radar")
    val pulseAlpha by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(750, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_alpha"
    )
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = CockpitPalette.ElectricCyan.copy(alpha = 0.10f),
        border = BorderStroke(1.dp, CockpitPalette.ElectricCyan.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(CockpitPalette.ElectricCyan.copy(alpha = 0.2f * pulseAlpha)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.BluetoothSearching,
                    contentDescription = null,
                    tint = CockpitPalette.ElectricCyan,
                    modifier = Modifier.alpha(pulseAlpha)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column {
                Text(
                    text = "Buscando tu escáner en automático...",
                    style = MaterialTheme.typography.titleMedium,
                    color = CockpitPalette.ElectricCyan
                )
                Text(
                    text = "Explorando Bluetooth, BLE, USB-OTG y Wi-Fi",
                    style = MaterialTheme.typography.bodyMedium,
                    color = CockpitPalette.TextSecondary
                )
            }
        }
    }
}
