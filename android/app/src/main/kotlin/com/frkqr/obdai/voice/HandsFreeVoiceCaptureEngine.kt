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
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

fun interface SpeechToTextTranscriber {
    suspend fun captureSingleSpanishUtterance(localeTag: String): String?
}

class AndroidSpeechRecognizerTranscriber(
    private val appContext: Context
) : SpeechToTextTranscriber {
    override suspend fun captureSingleSpanishUtterance(localeTag: String): String? {
        if (!SpeechRecognizer.isRecognitionAvailable(appContext)) return null
        val mainHandler = Handler(Looper.getMainLooper())
        val deferred = CompletableDeferred<String?>()

        mainHandler.post {
            val recognizer = SpeechRecognizer.createSpeechRecognizer(appContext)
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, localeTag)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
            }
            recognizer.setRecognitionListener(
                object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) = Unit
                    override fun onBeginningOfSpeech() = Unit
                    override fun onRmsChanged(rmsdB: Float) = Unit
                    override fun onBufferReceived(buffer: ByteArray?) = Unit
                    override fun onEndOfSpeech() = Unit
                    override fun onPartialResults(partialResults: Bundle?) = Unit
                    override fun onEvent(eventType: Int, params: Bundle?) = Unit

                    override fun onError(error: Int) {
                        runCatching { recognizer.destroy() }
                        deferred.complete(null)
                    }

                    override fun onResults(results: Bundle?) {
                        val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        val text = matches?.firstOrNull()?.trim()?.takeIf { it.isNotEmpty() }
                        runCatching { recognizer.destroy() }
                        deferred.complete(text)
                    }
                }
            )
            recognizer.startListening(intent)
        }

        return withTimeoutOrNull(12_000L) { deferred.await() }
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

    @Volatile
    private var pausedByUser: Boolean = false

    val isPaused: Boolean
        get() = pausedByUser

    @SuppressLint("MissingPermission")
    fun startHardwareVadLoop() {
        if (captureJob?.isActive == true) return
        pausedByUser = false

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
        audioRecord = record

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

        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        captureScope = scope
        captureJob = scope.launch {
            val frame = ShortArray(FRAME_SAMPLES_20MS)
            record.startRecording()
            try {
                while (isActive) {
                    if (pausedByUser) {
                        kotlinx.coroutines.delay(80L)
                        continue
                    }
                    val readCount = record.read(frame, 0, frame.size)
                    if (readCount <= 0) continue

                    val slice = if (readCount == frame.size) frame else frame.copyOfRange(0, readCount)
                    val eval = vadProcessor.processPcm16Frame(slice)
                    if (eval.transition == CabinVadTransition.SPEECH_STARTED) {
                        runCatching { record.stop() }
                        val spokenText = withContext(Dispatchers.Default) {
                            speechTranscriber.captureSingleSpanishUtterance("es-MX")
                        }
                        vadProcessor.reset()
                        if (!spokenText.isNullOrBlank() && !pausedByUser) {
                            onUtteranceTranscribed(spokenText)
                        }
                        if (isActive && !pausedByUser) {
                            runCatching { record.startRecording() }
                        }
                    }
                }
            } finally {
                runCatching { record.stop() }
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
            vadProcessor.reset()
        }
    }

    fun stopAndRelease() {
        pausedByUser = true
        captureJob?.cancel()
        captureJob = null
        captureScope?.cancel()
        captureScope = null
        runCatching { echoCanceler?.release() }
        echoCanceler = null
        runCatching { noiseSuppressor?.release() }
        noiseSuppressor = null
        runCatching { audioRecord?.stop() }
        runCatching { audioRecord?.release() }
        audioRecord = null
    }
}
