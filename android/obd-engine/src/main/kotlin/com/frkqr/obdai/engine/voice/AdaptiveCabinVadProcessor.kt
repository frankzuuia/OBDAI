package com.frkqr.obdai.engine.voice

import kotlin.math.log10
import kotlin.math.sqrt

enum class CabinVadTransition {
    SILENCE_NOISE_FLOOR,
    TTS_SUPPRESSED,
    SPEECH_PRE_ONSET,
    SPEECH_STARTED,
    SPEECH_CONTINUING,
    SPEECH_ENDED
}

data class CabinVadFrameEvaluation(
    val transition: CabinVadTransition,
    val rmsDbfs: Double,
    val noiseFloorDbfs: Double,
    val zeroCrossingRate: Double,
    val speechActive: Boolean,
    val completedUtteranceFrames: Int
)

class AdaptiveCabinVadProcessor(
    private val speechMarginAboveNoiseDb: Double = 11.0,
    private val absoluteMinSpeechDbfs: Double = -42.0,
    private val minOnsetFrames: Int = 3,
    private val hangoverFrames: Int = 15,
    initialNoiseFloorDbfs: Double = -54.0
) {
    private var currentNoiseFloorDbfs: Double = initialNoiseFloorDbfs.coerceIn(-75.0, -28.0)
    private var ttsPlaybackActive: Boolean = false
    private var inSpeechSegment: Boolean = false
    private var consecutiveVoiceCandidateFrames: Int = 0
    private var remainingHangoverFrames: Int = 0
    private var activeUtteranceFrames: Int = 0

    val noiseFloorDbfs: Double
        get() = round2(currentNoiseFloorDbfs)

    val isSpeechCurrentlyActive: Boolean
        get() = inSpeechSegment

    val isTtsMuted: Boolean
        get() = ttsPlaybackActive

    fun setTtsPlaybackActive(active: Boolean) {
        ttsPlaybackActive = active
        if (active) {
            inSpeechSegment = false
            consecutiveVoiceCandidateFrames = 0
            remainingHangoverFrames = 0
            activeUtteranceFrames = 0
        }
    }

    fun reset() {
        inSpeechSegment = false
        consecutiveVoiceCandidateFrames = 0
        remainingHangoverFrames = 0
        activeUtteranceFrames = 0
    }

    fun processPcm16Frame(samples: ShortArray): CabinVadFrameEvaluation {
        if (samples.isEmpty()) {
            return CabinVadFrameEvaluation(
                transition = CabinVadTransition.SILENCE_NOISE_FLOOR,
                rmsDbfs = -96.0,
                noiseFloorDbfs = round2(currentNoiseFloorDbfs),
                zeroCrossingRate = 0.0,
                speechActive = inSpeechSegment,
                completedUtteranceFrames = 0
            )
        }

        val rmsDbfs = computeRmsDbfs(samples)
        val zcr = computeZeroCrossingRate(samples)

        if (ttsPlaybackActive) {
            return CabinVadFrameEvaluation(
                transition = CabinVadTransition.TTS_SUPPRESSED,
                rmsDbfs = rmsDbfs,
                noiseFloorDbfs = round2(currentNoiseFloorDbfs),
                zeroCrossingRate = zcr,
                speechActive = false,
                completedUtteranceFrames = 0
            )
        }

        val effectiveThresholdDbfs = maxOf(
            absoluteMinSpeechDbfs,
            currentNoiseFloorDbfs + speechMarginAboveNoiseDb
        )
        val isHumanVoiceFrame = rmsDbfs >= effectiveThresholdDbfs && zcr in 0.015..0.48

        if (isHumanVoiceFrame) {
            if (!inSpeechSegment) {
                consecutiveVoiceCandidateFrames += 1
                if (consecutiveVoiceCandidateFrames >= minOnsetFrames) {
                    inSpeechSegment = true
                    remainingHangoverFrames = hangoverFrames
                    activeUtteranceFrames = consecutiveVoiceCandidateFrames
                    return CabinVadFrameEvaluation(
                        transition = CabinVadTransition.SPEECH_STARTED,
                        rmsDbfs = rmsDbfs,
                        noiseFloorDbfs = round2(currentNoiseFloorDbfs),
                        zeroCrossingRate = zcr,
                        speechActive = true,
                        completedUtteranceFrames = 0
                    )
                }
                return CabinVadFrameEvaluation(
                    transition = CabinVadTransition.SPEECH_PRE_ONSET,
                    rmsDbfs = rmsDbfs,
                    noiseFloorDbfs = round2(currentNoiseFloorDbfs),
                    zeroCrossingRate = zcr,
                    speechActive = false,
                    completedUtteranceFrames = 0
                )
            } else {
                remainingHangoverFrames = hangoverFrames
                activeUtteranceFrames += 1
                return CabinVadFrameEvaluation(
                    transition = CabinVadTransition.SPEECH_CONTINUING,
                    rmsDbfs = rmsDbfs,
                    noiseFloorDbfs = round2(currentNoiseFloorDbfs),
                    zeroCrossingRate = zcr,
                    speechActive = true,
                    completedUtteranceFrames = 0
                )
            }
        }

        // Frame below human speech criterion
        consecutiveVoiceCandidateFrames = 0

        if (inSpeechSegment) {
            if (remainingHangoverFrames > 0) {
                remainingHangoverFrames -= 1
                activeUtteranceFrames += 1
                return CabinVadFrameEvaluation(
                    transition = CabinVadTransition.SPEECH_CONTINUING,
                    rmsDbfs = rmsDbfs,
                    noiseFloorDbfs = round2(currentNoiseFloorDbfs),
                    zeroCrossingRate = zcr,
                    speechActive = true,
                    completedUtteranceFrames = 0
                )
            }

            val finishedFrames = activeUtteranceFrames
            inSpeechSegment = false
            activeUtteranceFrames = 0
            return CabinVadFrameEvaluation(
                transition = CabinVadTransition.SPEECH_ENDED,
                rmsDbfs = rmsDbfs,
                noiseFloorDbfs = round2(currentNoiseFloorDbfs),
                zeroCrossingRate = zcr,
                speechActive = false,
                completedUtteranceFrames = finishedFrames
            )
        }

        // Stationary cabin noise adaptation (only during confirmed non-speech)
        val updatedFloor = (0.94 * currentNoiseFloorDbfs) + (0.06 * rmsDbfs)
        currentNoiseFloorDbfs = updatedFloor.coerceIn(-75.0, -28.0)

        return CabinVadFrameEvaluation(
            transition = CabinVadTransition.SILENCE_NOISE_FLOOR,
            rmsDbfs = rmsDbfs,
            noiseFloorDbfs = round2(currentNoiseFloorDbfs),
            zeroCrossingRate = zcr,
            speechActive = false,
            completedUtteranceFrames = 0
        )
    }

    internal fun computeRmsDbfs(samples: ShortArray): Double {
        var sumSquares = 0.0
        for (sample in samples) {
            val normalized = sample.toDouble() / 32768.0
            sumSquares += normalized * normalized
        }
        val rms = sqrt(sumSquares / samples.size.toDouble())
        if (rms <= 0.00001585) {
            return -96.0
        }
        return round2((20.0 * log10(rms)).coerceIn(-96.0, 0.0))
    }

    internal fun computeZeroCrossingRate(samples: ShortArray): Double {
        if (samples.size < 2) return 0.0
        var crossings = 0
        var prevPositive = samples[0] >= 0
        for (i in 1 until samples.size) {
            val curPositive = samples[i] >= 0
            if (curPositive != prevPositive) {
                crossings += 1
                prevPositive = curPositive
            }
        }
        return Math.round((crossings.toDouble() / (samples.size - 1).toDouble()) * 1000.0) / 1000.0
    }

    private fun round2(value: Double): Double = Math.round(value * 100.0) / 100.0
}
