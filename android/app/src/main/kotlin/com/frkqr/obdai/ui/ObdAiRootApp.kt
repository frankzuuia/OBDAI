package com.frkqr.obdai.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.frkqr.obdai.R
import com.frkqr.obdai.ui.components.AmbientObsidianBackground
import com.frkqr.obdai.ui.components.FloatingGlassBottomBar
import com.frkqr.obdai.ui.components.GlassStatusPill
import com.frkqr.obdai.ui.screens.AuthWelcomeScreen
import com.frkqr.obdai.ui.screens.ByokVaultAndVinScreen
import com.frkqr.obdai.ui.screens.DividedDtcsScreen
import com.frkqr.obdai.ui.screens.DtcExplanationModalDialog
import com.frkqr.obdai.ui.screens.GoogleStyleRegistrationModal
import com.frkqr.obdai.ui.screens.LiveCockpitScreen
import com.frkqr.obdai.ui.screens.SafeMode04ClearDialog
import com.frkqr.obdai.ui.screens.ScannerDiscoveryGlassSheet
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
    onPickManualPdf: () -> Unit = {},
    onLaunchExternalUrl: (String) -> Unit = {}
) {
    val uiState by controller.state.collectAsState()
    val context = LocalContext.current

    ObdAiCockpitTheme {
        if (!uiState.hasEnteredWorkspace) {
            AuthWelcomeScreen(
                uiState = uiState,
                onContinueWithGoogle = { controller.startGoogleSignIn(onLaunchExternalUrl) },
                onSignInWithEmail = controller::signIn,
                onOpenRegistrationModal = controller::openRegistrationModal,
                onEnterLocalOfflineMode = controller::enterLocalOfflineMode,
                onDismissError = controller::dismissBanners
            )

            if (uiState.isRegistrationModalOpen) {
                GoogleStyleRegistrationModal(
                    uiState = uiState,
                    onSubmitRegistration = { email, password, fullName, tenantType, tenantName ->
                        controller.signUpNewAccount(
                            email = email,
                            password = password,
                            fullName = fullName,
                            tenantType = tenantType,
                            tenantName = tenantName
                        )
                    },
                    onDismiss = controller::closeRegistrationModal
                )
            }
        } else {
            val totalFaultsCount = uiState.latestScanReport?.allDividedFaultRecords()?.size ?: 0

            AmbientObsidianBackground {
                Box(modifier = Modifier.fillMaxSize()) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .statusBarsPadding()
                    ) {
                        // Top Glass Brand Header with official obdAI wordmark + account pill
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.obdai_logo_wordmark),
                                contentDescription = "obdAI",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .width(126.dp)
                                    .height(40.dp)
                            )

                            GlassStatusPill(
                                text = if (uiState.isAuthenticated) {
                                    uiState.activeTenant?.name ?: uiState.userDisplayName.ifBlank { "Cuenta" }
                                } else {
                                    "Modo Local"
                                },
                                dotColor = if (uiState.isAuthenticated) CockpitPalette.SafeEmerald else CockpitPalette.ElectricCyan,
                                onClick = { controller.selectTab(CockpitBottomTab.BYOK_AND_VIN) }
                            )
                        }

                        uiState.errorBannerMessage?.let { err ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = CockpitPalette.CriticalStopRed.copy(alpha = 0.22f),
                                border = BorderStroke(1.dp, CockpitPalette.CriticalStopRed.copy(alpha = 0.7f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 4.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = err,
                                        color = Color(0xFFFFD8DF),
                                        style = MaterialTheme.typography.bodyMedium,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(
                                        onClick = controller::dismissBanners,
                                        modifier = Modifier.height(24.dp)
                                    ) {
                                        Icon(Icons.Rounded.Close, contentDescription = "Cerrar", tint = Color(0xFFFFD8DF))
                                    }
                                }
                            }
                        }

                        uiState.statusBannerMessage?.let { msg ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = Color(0xCC111D33),
                                border = BorderStroke(1.dp, CockpitPalette.ElectricCyan.copy(alpha = 0.35f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 4.dp)
                                    .clickable { controller.dismissBanners() }
                            ) {
                                Text(
                                    text = msg,
                                    color = CockpitPalette.ElectricCyan,
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                )
                            }
                        }

                        Box(modifier = Modifier.weight(1f)) {
                            when (uiState.selectedTab) {
                                CockpitBottomTab.COCKPIT_LIVE -> LiveCockpitScreen(
                                    uiState = uiState,
                                    onOpenScannerDiscovery = controller::openScannerDiscoveryAndScan,
                                    onToggleScreenLockedVoice = { enabled ->
                                        controller.toggleScreenLockedCabinVoice(context, enabled)
                                    },
                                    onTriggerTalkNow = {
                                        controller.triggerImmediateVoiceListen(context)
                                    },
                                    onSubmitPromptText = { prompt ->
                                        controller.submitCopilotVoiceOrTextPrompt(context, prompt)
                                    },
                                    onRequestEngineBayCamera = onRequestEngineBayCamera,
                                    onNavigateToByok = { controller.selectTab(CockpitBottomTab.BYOK_AND_VIN) }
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
                                    onSelectTenant = controller::selectActiveTenant,
                                    onSignOut = controller::signOut,
                                    onSelectProvider = { prov, mod ->
                                        controller.setSelectedAiProvider(prov, mod, context)
                                    },
                                    onSaveByokKey = { provWire, rawKey, mod, toVault ->
                                        controller.saveByokCredential(provWire, rawKey, mod, toVault, context)
                                    },
                                    onPickManualPdf = onPickManualPdf,
                                    onDeleteManualPdf = controller::deleteManualPdf,
                                    onCheckDirectOta = controller::checkDirectOtaUpdate
                                )
                            }
                        }
                    }

                    FloatingGlassBottomBar(
                        selectedTab = uiState.selectedTab,
                        activeFaultsCount = totalFaultsCount,
                        onSelectTab = controller::selectTab,
                        modifier = Modifier.align(Alignment.BottomCenter)
                    )
                }
            }

            if (uiState.isScannerDiscoverySheetOpen) {
                ScannerDiscoveryGlassSheet(
                    uiState = uiState,
                    onSelectScanner = controller::connectDiscoveredScanner,
                    onRetryDiscovery = controller::retryScannerDiscovery,
                    onToggleAdvancedManual = controller::toggleAdvancedManualScanner,
                    onChangeManualInput = controller::setScannerConnectionInput,
                    onConnectManual = controller::connectUniversalScannerAndScan,
                    onDismiss = controller::closeScannerDiscoverySheet
                )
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
}
