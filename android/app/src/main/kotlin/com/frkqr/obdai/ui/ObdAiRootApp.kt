package com.frkqr.obdai.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.frkqr.obdai.ui.screens.ByokVaultAndVinScreen
import com.frkqr.obdai.ui.screens.DividedDtcsScreen
import com.frkqr.obdai.ui.screens.DtcExplanationModalDialog
import com.frkqr.obdai.ui.screens.LiveCockpitScreen
import com.frkqr.obdai.ui.screens.SafeMode04ClearDialog
import com.frkqr.obdai.ui.screens.TwoPhaseRepairWizardDialog
import com.frkqr.obdai.ui.screens.UsedCarFraudAuditScreen
import com.frkqr.obdai.ui.theme.CockpitPalette
import com.frkqr.obdai.ui.theme.ObdAiCockpitTheme
import com.frkqr.obdai.ui.viewmodel.CockpitBottomTab
import com.frkqr.obdai.ui.viewmodel.ObdAiCockpitController

@Composable
fun ObdAiRootApp(
    controller: ObdAiCockpitController,
    onRequestEngineBayCamera: () -> Unit = {},
    onPickManualPdf: () -> Unit = {}
) {
    val uiState by controller.state.collectAsState()
    val context = LocalContext.current

    ObdAiCockpitTheme {
        Scaffold(
            containerColor = CockpitPalette.DeepCarbonBg,
            bottomBar = {
                NavigationBar(containerColor = CockpitPalette.ElevatedPanel) {
                    NavigationBarItem(
                        selected = uiState.selectedTab == CockpitBottomTab.COCKPIT_LIVE,
                        onClick = { controller.selectTab(CockpitBottomTab.COCKPIT_LIVE) },
                        modifier = Modifier.testTag("nav_tab_cockpit"),
                        icon = { Icon(Icons.Default.DirectionsCar, contentDescription = "Cabina") },
                        label = { Text("Cabina") }
                    )
                    NavigationBarItem(
                        selected = uiState.selectedTab == CockpitBottomTab.DIVIDED_DTCS,
                        onClick = { controller.selectTab(CockpitBottomTab.DIVIDED_DTCS) },
                        modifier = Modifier.testTag("nav_tab_dtcs"),
                        icon = { Icon(Icons.Default.Build, contentDescription = "Fallas") },
                        label = { Text("Fallas") }
                    )
                    NavigationBarItem(
                        selected = uiState.selectedTab == CockpitBottomTab.USED_CAR_AUDIT,
                        onClick = { controller.selectTab(CockpitBottomTab.USED_CAR_AUDIT) },
                        modifier = Modifier.testTag("nav_tab_audit"),
                        icon = { Icon(Icons.Default.Security, contentDescription = "Auditoría") },
                        label = { Text("Auto Usado") }
                    )
                    NavigationBarItem(
                        selected = uiState.selectedTab == CockpitBottomTab.BYOK_AND_VIN,
                        onClick = { controller.selectTab(CockpitBottomTab.BYOK_AND_VIN) },
                        modifier = Modifier.testTag("nav_tab_byok"),
                        icon = { Icon(Icons.Default.Settings, contentDescription = "BYOK") },
                        label = { Text("BYOK / PDF") }
                    )
                }
            }
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                uiState.errorBannerMessage?.let { err ->
                    Surface(
                        color = CockpitPalette.CriticalStopRed,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = err,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                        )
                    }
                }
                uiState.statusBannerMessage?.let { msg ->
                    Surface(
                        color = CockpitPalette.CardSurface,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = msg,
                            color = CockpitPalette.ElectricCyan,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                        )
                    }
                }

                Box(modifier = Modifier.fillMaxSize()) {
                    when (uiState.selectedTab) {
                        CockpitBottomTab.COCKPIT_LIVE -> LiveCockpitScreen(
                            uiState = uiState,
                            onSelectTenant = controller::selectActiveTenant,
                            onSignIn = controller::signIn,
                            onChangeScannerInput = controller::setScannerConnectionInput,
                            onConnectAndScan = controller::connectUniversalScannerAndScan,
                            onToggleScreenLockedVoice = { enabled ->
                                controller.toggleScreenLockedCabinVoice(context, enabled)
                            },
                            onRequestEngineBayCamera = onRequestEngineBayCamera
                        )

                        CockpitBottomTab.DIVIDED_DTCS -> DividedDtcsScreen(
                            uiState = uiState,
                            onSelectCategory = controller::selectDtcCategoryFilter,
                            onTapVerFault = controller::openDtcExplanationModal,
                            onTapOpenMode04Clear = controller::openMode04ClearDialog
                        )

                        CockpitBottomTab.USED_CAR_AUDIT -> UsedCarFraudAuditScreen(uiState = uiState)

                        CockpitBottomTab.BYOK_AND_VIN -> ByokVaultAndVinScreen(
                            uiState = uiState,
                            onSelectProvider = controller::setSelectedAiProvider,
                            onSaveByokKey = controller::saveByokCredential,
                            onPickManualPdf = onPickManualPdf,
                            onCheckDirectOta = controller::checkDirectOtaUpdate
                        )
                    }
                }
            }
        }

        val activeModal = uiState.activeDtcModalPayload
        if (activeModal != null && !uiState.isWizardSheetOpen) {
            DtcExplanationModalDialog(
                modal = activeModal,
                isThinking = uiState.isCopilotThinking,
                onDismiss = controller::closeDtcExplanationModal,
                onLaunchRepairWizard = controller::openRepairWizardFromModal
            )
        }

        if (uiState.isWizardSheetOpen) {
            val code = uiState.selectedFaultForModal?.code
                ?: uiState.activeWizard?.dtcCode
                ?: "DTC"
            TwoPhaseRepairWizardDialog(
                dtcCode = code,
                wizard = uiState.activeWizard,
                isThinking = uiState.isCopilotThinking,
                onTapComenzar = controller::startWizardPhase1Diagnosis,
                onTapSiguiente = controller::advanceWizardStepByTouch,
                onDismiss = controller::closeRepairWizard
            )
        }

        if (uiState.isMode04DialogOpen) {
            SafeMode04ClearDialog(
                uiState = uiState,
                onToggleAcknowledge = controller::setMode04ReadinessAcknowledgement,
                onExecuteSafeClear = controller::executeAuditedMode04Clear,
                onDismiss = controller::closeMode04ClearDialog
            )
        }
    }
}
