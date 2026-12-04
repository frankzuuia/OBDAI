package com.frkqr.obdai.voice

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import com.frkqr.obdai.engine.voice.AdaptiveCabinVadProcessor
import com.frkqr.obdai.engine.voice.CabinVadTransition
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicBoolean

fun interface SpeechToTextTranscriber {
    suspend fun captureSingleSpanishUtterance(localeTag: String): String?
}

class AndroidSpeechRecognizerTranscriber(
    private val appContext: Context,
    private val onListeningReady: () -> Unit = {},
    private val onPartialTranscript: (String) -> Unit = {},
    private val onRecognizerError: (Int, String) -> Unit = { _, _ -> }
) : SpeechToTextTranscriber {

    override suspend fun captureSingleSpanishUtterance(localeTag: String): String? {
        val mainHandler = Handler(Looper.getMainLooper())
        val deferred = CompletableDeferred<String?>()
        var recognizerInstance: SpeechRecognizer? = null
        var latestPartial: String? = null

        mainHandler.post {
            val recognizer = runCatching {
                SpeechRecognizer.createSpeechRecognizer(appContext)
            }.getOrElse { err ->
                onRecognizerError(-1, err.message ?: "Servicio de reconocimiento de voz no disponible en este teléfono.")
                deferred.complete(null)
                return@post
            }
            recognizerInstance = recognizer

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, localeTag)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, localeTag)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1_400L)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1_100L)
            }

            recognizer.setRecognitionListener(
                object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {
                        onListeningReady()
                    }

                    override fun onBeginningOfSpeech() = Unit
                    override fun onRmsChanged(rmsdB: Float) = Unit
                    override fun onBufferReceived(buffer: ByteArray?) = Unit
                    override fun onEndOfSpeech() = Unit
                    override fun onEvent(eventType: Int, params: Bundle?) = Unit

                    override fun onPartialResults(partialResults: Bundle?) {
                        val partial = partialResults
                            ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            ?.firstOrNull()
                            ?.trim()
                            ?.takeIf { it.isNotEmpty() }
                        if (partial != null) {
                            latestPartial = partial
                            onPartialTranscript(partial)
                        }
                    }

                    override fun onError(error: Int) {
                        runCatching { recognizer.destroy() }
                        val rescued = latestPartial?.takeIf { it.isNotBlank() }
                        if (rescued != null) {
                            deferred.complete(rescued)
                        } else {
                            if (error != SpeechRecognizer.ERROR_NO_MATCH && error != SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
                                onRecognizerError(error, describeSpeechErrorEs(error))
                            }
                            deferred.complete(null)
                        }
                    }

                    override fun onResults(results: Bundle?) {
                        val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        val text = matches?.firstOrNull()?.trim()?.takeIf { it.isNotEmpty() }
                            ?: latestPartial?.takeIf { it.isNotBlank() }
                        runCatching { recognizer.destroy() }
                        deferred.complete(text)
                    }
                }
            )

            runCatching {
                recognizer.startListening(intent)
            }.onFailure { err ->
                runCatching { recognizer.destroy() }
                onRecognizerError(-2, err.message ?: "No se pudo iniciar escucha de voz.")
                deferred.complete(null)
            }
        }

        val outcome = withTimeoutOrNull(14_000L) { deferred.await() }
        if (outcome == null && !deferred.isCompleted) {
            mainHandler.post {
                runCatching { recognizerInstance?.cancel() }
                runCatching { recognizerInstance?.destroy() }
            }
            return latestPartial?.takeIf { it.isNotBlank() }
        }
        return outcome
    }

    companion object {
        fun describeSpeechErrorEs(code: Int): String =
            when (code) {
                SpeechRecognizer.ERROR_AUDIO -> "El micrófono está ocupado por otra aplicación."
                SpeechRecognizer.ERROR_CLIENT -> "Reintentando conexión con el motor de voz..."
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Falta permiso de Micrófono para obdAI."
                SpeechRecognizer.ERROR_NETWORK,
                SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Sin red para transcribir voz."
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Motor de voz ocupado; reintentando..."
                SpeechRecognizer.ERROR_SERVER -> "Servidor de reconocimiento de voz no disponible."
                else -> "Error de reconocimiento de voz ($code)."
            }
    }
}

class HandsFreeVoiceCaptureEngine(
    private val vadProcessor: AdaptiveCabinVadProcessor,
    private val speechTranscriber: SpeechToTextTranscriber,
    private val onUtteranceTranscribed: suspend (String) -> Unit
) {
    companion object {
        const val SAMPLE_RATE_HZ = 16_000
        const val FRAME_SAMPLES_20MS = 320
    }

    private var captureScope: CoroutineScope? = null
    private var captureJob: Job? = null
    private var audioRecord: AudioRecord? = null
    private var echoCanceler: AcousticEchoCanceler? = null
    private var noiseSuppressor: NoiseSuppressor? = null

    private val immediateListenRequested = AtomicBoolean(false)

    @Volatile
    private var pausedByUser: Boolean = false

    val isPaused: Boolean
        get() = pausedByUser

    fun requestImmediateActiveListen() {
        pausedByUser = false
        immediateListenRequested.set(true)
        // Interrupt blocking AudioRecord.read() immediately so SpeechRecognizer takes over in <100ms
        runCatching { audioRecord?.stop() }
    }

    @SuppressLint("MissingPermission")
    private fun openAndStartAudioRecord(): AudioRecord? = runCatching {
        val minBuf = AudioRecord.getMinBufferSize(
            SAMPLE_RATE_HZ,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(FRAME_SAMPLES_20MS * 4)

        val record = AudioRecord(
            MediaRecorder.AudioSource.VOICE_COMMUNICATION,
            SAMPLE_RATE_HZ,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            minBuf
        )
        if (record.state != AudioRecord.STATE_INITIALIZED) {
            runCatching { record.release() }
            return@runCatching null
        }

        val sessionId = record.audioSessionId
        if (AcousticEchoCanceler.isAvailable()) {
            echoCanceler = runCatching {
                AcousticEchoCanceler.create(sessionId)?.apply { enabled = true }
            }.getOrNull()
        }
        if (NoiseSuppressor.isAvailable()) {
            noiseSuppressor = runCatching {
                NoiseSuppressor.create(sessionId)?.apply { enabled = true }
            }.getOrNull()
        }

        record.startRecording()
        audioRecord = record
        record
    }.getOrNull()

    private fun releaseHardwareAudioRecordCompletely() {
        runCatching { echoCanceler?.release() }
        echoCanceler = null
        runCatching { noiseSuppressor?.release() }
        noiseSuppressor = null
        val rec = audioRecord
        audioRecord = null
        if (rec != null) {
            runCatching { rec.stop() }
            runCatching { rec.release() }
        }
    }

    fun startHardwareVadLoop(startWithImmediateListen: Boolean = false) {
        if (startWithImmediateListen) {
            immediateListenRequested.set(true)
        }
        if (captureJob?.isActive == true) {
            if (startWithImmediateListen) {
                requestImmediateActiveListen()
            }
            return
        }
        pausedByUser = false

        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        captureScope = scope
        captureJob = scope.launch {
            val frame = ShortArray(FRAME_SAMPLES_20MS)
            try {
                while (isActive) {
                    if (pausedByUser || vadProcessor.isTtsMuted) {
                        releaseHardwareAudioRecordCompletely()
                        delay(120L)
                        continue
                    }

                    // 1. Immediate active SpeechRecognizer window (on activation, button tap, or conversational follow-up)
                    if (immediateListenRequested.getAndSet(false)) {
                        releaseHardwareAudioRecordCompletely()
                        delay(90L)
                        val spoken = withContext(Dispatchers.Default) {
                            speechTranscriber.captureSingleSpanishUtterance("es-MX")
                        }
                        vadProcessor.reset()
                        if (!spoken.isNullOrBlank() && !pausedByUser) {
                            onUtteranceTranscribed(spoken)
                            // Automatically open a natural conversational follow-up window after TTS finishes!
                            immediateListenRequested.set(true)
                        }
                        continue
                    }

                    // 2. $0 Silent Standby Hardware VAD Loop (wakes SpeechRecognizer when driver speaks later)
                    val record = audioRecord ?: openAndStartAudioRecord()
                    if (record == null) {
                        // Fallback if OEM denies simultaneous AudioRecord: poll SpeechRecognizer gently
                        delay(400L)
                        val spoken = withContext(Dispatchers.Default) {
                            speechTranscriber.captureSingleSpanishUtterance("es-MX")
                        }
                        if (!spoken.isNullOrBlank() && !pausedByUser) {
                            onUtteranceTranscribed(spoken)
                        }
                        continue
                    }

                    val readCount = record.read(frame, 0, frame.size)
                    if (immediateListenRequested.get()) {
                        releaseHardwareAudioRecordCompletely()
                        continue
                    }
                    if (readCount <= 0) {
                        delay(30L)
                        continue
                    }

                    val slice = if (readCount == frame.size) frame else frame.copyOfRange(0, readCount)
                    val eval = vadProcessor.processPcm16Frame(slice)
                    if (eval.transition == CabinVadTransition.SPEECH_STARTED) {
                        // CRITICAL ANDROID 14-16 FIX: Fully stop AND release AudioRecord so AudioFlinger frees the mic
                        releaseHardwareAudioRecordCompletely()
                        delay(90L)
                        val spokenText = withContext(Dispatchers.Default) {
                            speechTranscriber.captureSingleSpanishUtterance("es-MX")
                        }
                        vadProcessor.reset()
                        if (!spokenText.isNullOrBlank() && !pausedByUser) {
                            onUtteranceTranscribed(spokenText)
                            immediateListenRequested.set(true)
                        }
                    }
                }
            } finally {
                releaseHardwareAudioRecordCompletely()
            }
        }
    }

    suspend fun ingestSyntheticPcmFrameForTesting(samples: ShortArray) {
        if (pausedByUser) return
        val eval = vadProcessor.processPcm16Frame(samples)
        if (eval.transition == CabinVadTransition.SPEECH_STARTED) {
            val spokenText = speechTranscriber.captureSingleSpanishUtterance("es-MX")
            vadProcessor.reset()
            if (!spokenText.isNullOrBlank() && !pausedByUser) {
                onUtteranceTranscribed(spokenText)
            }
        }
    }

    fun setPaused(paused: Boolean) {
        pausedByUser = paused
        if (paused) {
            immediateListenRequested.set(false)
            vadProcessor.reset()
            releaseHardwareAudioRecordCompletely()
        }
    }

    fun stopAndRelease() {
        pausedByUser = true
        immediateListenRequested.set(false)
        captureJob?.cancel()
        captureJob = null
        captureScope?.cancel()
        captureScope = null
        releaseHardwareAudioRecordCompletely()
    }
}
