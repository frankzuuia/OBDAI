package com.frkqr.obdai

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.frkqr.obdai.engine.model.DerivedScanPhysics
import com.frkqr.obdai.engine.model.DetectedFaultRecord
import com.frkqr.obdai.engine.model.DtcCategory
import com.frkqr.obdai.engine.model.EngineOperatingRegime
import com.frkqr.obdai.engine.model.FullVehicleScanReport
import com.frkqr.obdai.engine.model.IgnitionType
import com.frkqr.obdai.engine.model.LiveTelemetrySnapshot
import com.frkqr.obdai.engine.model.ReadinessSummary
import com.frkqr.obdai.engine.model.SystemDomain
import com.frkqr.obdai.engine.model.UrgencyLevel
import com.frkqr.obdai.engine.model.UsedCarAuditVector
import com.frkqr.obdai.engine.model.WizardStateSnapshotPayload
import com.frkqr.obdai.engine.model.WizardStepPayload
import com.frkqr.obdai.security.AndroidKeystoreSecretStore
import com.frkqr.obdai.ui.ObdAiRootApp
import com.frkqr.obdai.ui.viewmodel.ObdAiCockpitController
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-xxhdpi")
class CockpitComposeUiVerificationTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private fun buildSampleScanReport(rpm: Double): FullVehicleScanReport =
        FullVehicleScanReport(
            vin = "3N1AB7AP8KY250312",
            calibrationId = "MR20DE01",
            supportedPidsHex = listOf("05", "0C", "0D", "31"),
            rawEcuHeadersSeen = listOf("7E8", "7E9"),
            operatingRegime = if (rpm > 0.0) EngineOperatingRegime.CLOSED_LOOP_IDLE else EngineOperatingRegime.KOEO_SWITCH_ON,
            readiness = ReadinessSummary(
                milCheckEngineOn = false,
                ecuReportedDtcCount = 2,
                ignitionType = IgnitionType.SPARK_GASOLINE,
                supportedMonitorsCount = 8,
                incompleteMonitors = listOf("catalyst", "evaporative_system", "oxygen_sensor")
            ),
            liveSnapshot = LiveTelemetrySnapshot(
                engineRpm = rpm,
                vehicleSpeedKmh = 0.0,
                coolantTempC = 91.0,
                stftBank1Pct = 14.2,
                ltftBank1Pct = 21.0,
                pin16BatteryVoltage = 14.1,
                pid31KmSinceClear = 12
            ),
            freezeFrame = null,
            activeDtcsMode03 = listOf(
                DetectedFaultRecord(
                    ecuAddress = "7E8",
                    ecuModuleName = "ECM Motor",
                    code = "P0171",
                    rawHex = "0171",
                    category = DtcCategory.MODE_03_ACTIVE,
                    systemDomain = SystemDomain.POWERTRAIN,
                    isManufacturerSpecific = false,
                    urgency = UrgencyLevel.CAUTION_SERVICE_SOON
                )
            ),
            pendingDtcsMode07 = emptyList(),
            permanentDtcsMode0A = listOf(
                DetectedFaultRecord(
                    ecuAddress = "7E8",
                    ecuModuleName = "ECM Motor",
                    code = "P0302",
                    rawHex = "0302",
                    category = DtcCategory.MODE_0A_PERMANENT,
                    systemDomain = SystemDomain.POWERTRAIN,
                    isManufacturerSpecific = false,
                    urgency = UrgencyLevel.HIGH_LIMIT_LOAD
                )
            ),
            udsExtendedDtcs = emptyList(),
            mode06Monitors = emptyList(),
            derivedPhysics = DerivedScanPhysics(
                volumetricEfficiencyPct = 86.4,
                harnessVoltageDropVolts = 0.05,
                chargingUnderLoadConfirmedFault = false,
                smartAlternatorNormalEconomyWindow = true,
                usedCarAudit = UsedCarAuditVector(
                    pid31KmSinceClear = 12,
                    incompleteMonitorsCount = 3,
                    permanentDtcsCount = 1,
                    activeDtcsCount = 1,
                    milCheckEngineOn = false,
                    recentClearSuspected = true,
                    hiddenPermanentFaultDetected = true
                )
            )
        )

    @Test
    fun `UX-V2 renders Google-style Auth screen, Google registration modal, and auto scanner discovery without raw IP input`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val keystore = AndroidKeystoreSecretStore(context, "test_vault_ui_auth")
        keystore.clearAllSecrets()

        val controller = ObdAiCockpitController(keystoreStore = keystore)
        composeTestRule.setContent {
            ObdAiRootApp(controller = controller)
        }

        // 1. Starts cleanly on modern Auth screen with Google button & Crear cuenta
        composeTestRule.onNodeWithTag("btn_continue_with_google").assertIsDisplayed()
        composeTestRule.onNodeWithTag("btn_open_register_modal").performScrollTo().performClick()

        // 2. Google-style registration modal renders cleanly
        composeTestRule.onNodeWithTag("modal_google_registration").assertIsDisplayed()
        composeTestRule.onNodeWithTag("input_reg_name").assertIsDisplayed()
        composeTestRule.onNodeWithTag("input_reg_email").assertIsDisplayed()
        composeTestRule.onNodeWithTag("input_reg_password").assertIsDisplayed()
        composeTestRule.onNodeWithTag("chip_reg_type_workshop").assertIsDisplayed()

        controller.closeRegistrationModal()
        composeTestRule.waitForIdle()

        // 3. Enter cockpit in local mode -> no raw 192.168.0.10:35000 field on Cockpit; auto-discovery sheet opens on tap
        composeTestRule.onNodeWithTag("btn_enter_local_mode").performScrollTo().performClick()
        composeTestRule.onNodeWithText("192.168.0.10:35000").assertDoesNotExist()
        composeTestRule.onNodeWithTag("btn_connect_and_full_scan").performClick()
        composeTestRule.onNodeWithTag("modal_scanner_discovery").assertIsDisplayed()
        composeTestRule.onNodeWithTag("btn_toggle_manual_scanner").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `BG5-01 BG5-02 BG5-03 renders divided DTCs, opens Ver natural-language Modal, and drives 2-Phase Wizard Comenzar to Siguiente`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val keystore = AndroidKeystoreSecretStore(context, "test_vault_ui_1")
        keystore.clearAllSecrets()

        val controller = ObdAiCockpitController(keystoreStore = keystore)
        controller.enterLocalOfflineMode()
        controller.injectScanReportAndLiveState(buildSampleScanReport(rpm = 2450.0))

        composeTestRule.setContent {
            ObdAiRootApp(controller = controller)
        }

        // Verify signature neon gauge metrics render in Cabina
        composeTestRule.onNodeWithText("2,450").assertIsDisplayed()
        composeTestRule.onNodeWithText("91°C").assertIsDisplayed()
        composeTestRule.onNodeWithText("+21%").assertIsDisplayed()
        composeTestRule.onNodeWithText("14.1").assertIsDisplayed()

        // Switch from Cabina to Divided DTCs tab
        composeTestRule.onNodeWithTag("nav_tab_dtcs").performClick()
        composeTestRule.onNodeWithTag("card_dtc_P0171").assertIsDisplayed()

        // Tap [ Ver ] on P0171 -> opens Natural Language Explanation Modal
        composeTestRule.onNodeWithTag("btn_ver_P0171").performClick()
        composeTestRule.onNodeWithTag("modal_dtc_explanation").assertIsDisplayed()
        composeTestRule.onNodeWithText("Diagnóstico IA — Código P0171").assertIsDisplayed()

        // Tap [ Indicaciones para reparar ] -> opens 2-Phase Wizard in Phase 1 Diagnosis
        composeTestRule.onNodeWithTag("btn_indicaciones_reparar").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("sheet_two_phase_wizard").assertIsDisplayed()
        composeTestRule.onNodeWithTag("btn_wizard_comenzar").performScrollTo().assertIsDisplayed()

        // Pre-seed deterministic 2-step Phase 1 plan and verify [ Comenzar ] -> Paso 1 -> [ Siguiente ] -> Paso 2
        controller.attachWizardSnapshot(
            WizardStateSnapshotPayload(
                wizardId = "wiz-ui-01",
                dtcCode = "P0171",
                currentPhase = "phase_1_diagnosis",
                currentStepOrder = 1,
                steps = listOf(
                    WizardStepPayload(
                        stepOrder = 1,
                        title = "Lectura de Fuel Trims en ralentí vs 2,500 RPM",
                        instructionNatural = "Acelera en neutral a 2,500 RPM y observa si el ajuste cae.",
                        voiceTtsScript = "Paso uno: acelera a dos mil quinientas revoluciones.",
                        safetyWarning = "Freno de mano puesto."
                    ),
                    WizardStepPayload(
                        stepOrder = 2,
                        title = "Inspección de manguera PCV y ducto MAF",
                        instructionNatural = "Revisa abrazaderas flojas o grietas después del sensor MAF.",
                        voiceTtsScript = "Paso dos: inspecciona manguera PCV."
                    )
                )
            )
        )
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("Paso 1 de 2: Lectura de Fuel Trims en ralentí vs 2,500 RPM").assertIsDisplayed()
        composeTestRule.onNodeWithTag("btn_wizard_siguiente").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Paso 2 de 2: Inspección de manguera PCV y ducto MAF").assertIsDisplayed()
    }

    @Test
    fun `BG5-04 BG5-05 BG5-06 enforces Mode 04 UI lock when RPM greater than 0, displays Used Car Fraud alert, and encrypts Keystore secrets`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefsName = "test_vault_ui_2"
        val keystore = AndroidKeystoreSecretStore(context, prefsName)
        keystore.clearAllSecrets()

        // Verify AES-256-GCM encryption in AndroidKeystoreSecretStore (never plaintext on disk)
        val secretApiKey = "sk-live-super-secret-byok-987654"
        keystore.putSecret("byok_gemini", secretApiKey)
        assertEquals(secretApiKey, keystore.getSecret("byok_gemini"))
        val rawStored = context.getSharedPreferences(prefsName, Context.MODE_PRIVATE).getString("byok_gemini", "")!!
        assertFalse(rawStored.contains("sk-live"))
        keystore.removeSecret("byok_gemini")
        assertNull(keystore.getSecret("byok_gemini"))

        val controller = ObdAiCockpitController(keystoreStore = keystore)
        controller.enterLocalOfflineMode()
        controller.injectScanReportAndLiveState(buildSampleScanReport(rpm = 840.0))

        composeTestRule.setContent {
            ObdAiRootApp(controller = controller)
        }

        // Open Mode 04 dialog while engine is running (840 RPM)
        composeTestRule.onNodeWithTag("nav_tab_dtcs").performClick()
        composeTestRule.onNodeWithTag("btn_open_mode04_clear").performClick()
        composeTestRule.onNodeWithTag("dialog_mode04_clear").assertIsDisplayed()
        composeTestRule.onNodeWithTag("btn_confirm_mode04_execute").assertIsNotEnabled()

        // Even if user checks the Readiness acknowledgement box, RPM=840 MUST keep Mode 04 disabled!
        composeTestRule.onNodeWithTag("chk_mode04_ack").performClick()
        composeTestRule.onNodeWithTag("btn_confirm_mode04_execute").assertIsNotEnabled()

        // Once engine is shut off in KOEO (RPM == 0.0), confirm button unlocks!
        controller.updateLiveEngineRpm(rpm = 0.0, koeoSwitchOn = true)
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("btn_confirm_mode04_execute").assertIsEnabled()
        controller.closeMode04ClearDialog()
        composeTestRule.waitForIdle()

        // Switch to Used Car Fraud Audit tab -> verify Red Alert renders
        composeTestRule.onNodeWithTag("nav_tab_audit").performClick()
        composeTestRule.onNodeWithTag("card_used_car_verdict").assertIsDisplayed()
        composeTestRule.onNodeWithText("ALERTA ROJA: Posible borrado reciente o falla oculta detectada").assertIsDisplayed()
    }
}
