package com.frkqr.obdai.engine.blackbox

import com.frkqr.obdai.engine.model.EngineOperatingRegime
import com.frkqr.obdai.engine.model.LiveTelemetrySnapshot
import com.frkqr.obdai.engine.model.UrgencyLevel
import com.frkqr.obdai.engine.physics.AutomotiveThermodynamics
import com.frkqr.obdai.engine.physics.ChargingSystemSample
import com.frkqr.obdai.engine.physics.OperatingRegimeInput
import com.frkqr.obdai.engine.physics.ThermalSystemSample
import com.frkqr.obdai.engine.physics.VolumetricEfficiencyInput
import kotlinx.serialization.Serializable

@Serializable
data class ValidatedTelemetryAlert(
    val alertCode: String,
    val urgency: UrgencyLevel,
    val operatingRegimeAtTrigger: EngineOperatingRegime,
    val persistenceSeconds: Int,
    val metricValue: Double,
    val summaryTechnical: String
)

@Serializable
data class TripBlackboxDigest(
    val sampleCount: Int,
    val durationSeconds: Int,
    val distanceKm: Double,
    val maxRpm: Double,
    val maxSpeedKmh: Double,
    val maxCoolantTempC: Double,
    val minBatteryVoltage: Double?,
    val avgVolumetricEfficiencyPct: Double,
    val wotEventsCount: Int,
    val dfcoEventsCount: Int,
    val validatedAlerts: List<ValidatedTelemetryAlert>
)

class TripBlackboxAggregator(
    private val displacementLiters: Double,
    private val hasSmartAlternatorBms: Boolean = false,
    private val hasMappedThermostat: Boolean = false,
    private val criticalEctThresholdC: Double = 110.0
) {
    private var sampleCount = 0
    private var totalDurationSeconds = 0.0
    private var totalDistanceKm = 0.0
    private var maxRpm = 0.0
    private var maxSpeedKmh = 0.0
    private var maxCoolantTempC = Double.NEGATIVE_INFINITY
    private var minBatteryVoltage: Double? = null
    private var veSum = 0.0
    private var veCount = 0
    private var wotEventsCount = 0
    private var dfcoEventsCount = 0
    private var previousRegime: EngineOperatingRegime? = null
    private var previousCoolantTempC: Double? = null

    private var sustainedLowVoltageSeconds = 0.0
    private var sustainedOverheatSeconds = 0.0
    private val emittedAlertCodes = LinkedHashSet<String>()
    private val alerts = ArrayList<ValidatedTelemetryAlert>()

    fun ingestSample(snapshot: LiveTelemetrySnapshot, deltaSeconds: Double): List<ValidatedTelemetryAlert> {
        if (deltaSeconds <= 0.0) return emptyList()

        sampleCount += 1
        totalDurationSeconds += deltaSeconds
        totalDistanceKm += (snapshot.vehicleSpeedKmh / 3600.0) * deltaSeconds

        if (snapshot.engineRpm > maxRpm) maxRpm = snapshot.engineRpm
        if (snapshot.vehicleSpeedKmh > maxSpeedKmh) maxSpeedKmh = snapshot.vehicleSpeedKmh
        if (snapshot.coolantTempC > maxCoolantTempC) maxCoolantTempC = snapshot.coolantTempC

        val currentVolts = snapshot.ecuModuleVoltagePid42 ?: snapshot.pin16BatteryVoltage
        if (currentVolts != null) {
            val prevMin = minBatteryVoltage
            if (prevMin == null || currentVolts < prevMin) {
                minBatteryVoltage = currentVolts
            }
        }

        val regime = AutomotiveThermodynamics.classifyEngineOperatingRegime(
            OperatingRegimeInput(
                engineRpm = snapshot.engineRpm,
                throttlePositionPct = snapshot.throttlePositionPct,
                coolantTempC = snapshot.coolantTempC,
                vehicleSpeedKmh = snapshot.vehicleSpeedKmh,
                closedLoopActive = snapshot.closedLoopActive
            )
        )

        if (regime == EngineOperatingRegime.WOT_ENRICHMENT && previousRegime != EngineOperatingRegime.WOT_ENRICHMENT) {
            wotEventsCount += 1
        }
        if (regime == EngineOperatingRegime.DFCO_COASTING && previousRegime != EngineOperatingRegime.DFCO_COASTING) {
            dfcoEventsCount += 1
        }
        previousRegime = regime

        if (snapshot.engineRpm > 500.0 && snapshot.mafGramsPerSec > 0.0) {
            val ve = AutomotiveThermodynamics.computeVolumetricEfficiencyPct(
                VolumetricEfficiencyInput(
                    mafGramsPerSec = snapshot.mafGramsPerSec,
                    mapKpa = snapshot.mapKpa,
                    intakeAirTempC = snapshot.intakeAirTempC,
                    engineRpm = snapshot.engineRpm,
                    displacementLiters = displacementLiters
                )
            )
            if (ve > 0.0) {
                veSum += ve
                veCount += 1
            }
        }

        val newlyTriggered = ArrayList<ValidatedTelemetryAlert>()

        if (currentVolts != null && snapshot.engineRpm >= 800.0 && currentVolts < 12.1) {
            sustainedLowVoltageSeconds += deltaSeconds
        } else {
            sustainedLowVoltageSeconds = 0.0
        }

        if (currentVolts != null) {
            val charging = AutomotiveThermodynamics.evaluateChargingSystemPhysics(
                ChargingSystemSample(
                    engineRpm = snapshot.engineRpm,
                    pin16Voltage = snapshot.pin16BatteryVoltage ?: currentVolts,
                    pid42EcuModuleVoltage = snapshot.ecuModuleVoltagePid42,
                    hasSmartAlternatorBms = hasSmartAlternatorBms,
                    sustainedSecondsBelowThreshold = sustainedLowVoltageSeconds.toInt()
                )
            )
            if (charging.chargingUnderLoadConfirmedFault && emittedAlertCodes.add("CHARGING_UNDERLOAD_CONFIRMED")) {
                val alert = ValidatedTelemetryAlert(
                    alertCode = "CHARGING_UNDERLOAD_CONFIRMED",
                    urgency = UrgencyLevel.HIGH_LIMIT_LOAD,
                    operatingRegimeAtTrigger = regime,
                    persistenceSeconds = sustainedLowVoltageSeconds.toInt(),
                    metricValue = currentVolts,
                    summaryTechnical = "Voltaje bajo carga confirmado (${currentVolts}V a ${snapshot.engineRpm.toInt()} RPM por ${sustainedLowVoltageSeconds.toInt()}s)."
                )
                alerts.add(alert)
                newlyTriggered.add(alert)
            }
        }

        val riseRatePerMin = previousCoolantTempC?.let { prev ->
            ((snapshot.coolantTempC - prev) / deltaSeconds) * 60.0
        } ?: 0.0
        previousCoolantTempC = snapshot.coolantTempC

        val thermal = AutomotiveThermodynamics.evaluateThermalSystemPhysics(
            ThermalSystemSample(
                coolantTempC = snapshot.coolantTempC,
                coolantRiseRateDegPerMin = riseRatePerMin,
                vehicleSpeedKmh = snapshot.vehicleSpeedKmh,
                hasMappedThermostat = hasMappedThermostat,
                criticalEctThresholdC = criticalEctThresholdC
            )
        )

        if (thermal.criticalOverheatConfirmed || thermal.thermalRunawaySuspected) {
            sustainedOverheatSeconds += deltaSeconds
            if (sustainedOverheatSeconds >= 10.0) {
                val code = if (thermal.criticalOverheatConfirmed) {
                    "CRITICAL_ECT_OVERHEAT"
                } else {
                    "THERMAL_RUNAWAY_SUSPECTED"
                }
                if (emittedAlertCodes.add(code)) {
                    val alert = ValidatedTelemetryAlert(
                        alertCode = code,
                        urgency = if (thermal.criticalOverheatConfirmed) {
                            UrgencyLevel.CRITICAL_STOP_NOW
                        } else {
                            UrgencyLevel.HIGH_LIMIT_LOAD
                        },
                        operatingRegimeAtTrigger = regime,
                        persistenceSeconds = sustainedOverheatSeconds.toInt(),
                        metricValue = snapshot.coolantTempC,
                        summaryTechnical = "Evento térmico validado (${snapshot.coolantTempC}°C, dECT/dt=${Math.round(riseRatePerMin * 10.0) / 10.0}°C/min)."
                    )
                    alerts.add(alert)
                    newlyTriggered.add(alert)
                }
            }
        } else {
            sustainedOverheatSeconds = 0.0
        }

        return newlyTriggered
    }

    fun buildDigest(): TripBlackboxDigest {
        val avgVe = if (veCount > 0) Math.round((veSum / veCount) * 100.0) / 100.0 else 0.0
        val safeMaxCoolant = if (maxCoolantTempC == Double.NEGATIVE_INFINITY) 0.0 else maxCoolantTempC
        return TripBlackboxDigest(
            sampleCount = sampleCount,
            durationSeconds = totalDurationSeconds.toInt(),
            distanceKm = Math.round(totalDistanceKm * 100.0) / 100.0,
            maxRpm = maxRpm,
            maxSpeedKmh = maxSpeedKmh,
            maxCoolantTempC = safeMaxCoolant,
            minBatteryVoltage = minBatteryVoltage,
            avgVolumetricEfficiencyPct = avgVe,
            wotEventsCount = wotEventsCount,
            dfcoEventsCount = dfcoEventsCount,
            validatedAlerts = alerts.toList()
        )
    }
}
