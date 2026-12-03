package com.frkqr.obdai.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.frkqr.obdai.engine.model.TtsSpeechSegment
import com.frkqr.obdai.engine.voice.AdaptiveCabinVadProcessor
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

interface TtsSpeechEnginePort {
    suspend fun speakUtteranceAndAwait(utteranceId: String, textEs: String): Boolean
    fun stopSpeaking()
    fun shutdown()
}

class AndroidPlatformTtsEngine(
    context: Context,
    locale: Locale = Locale("es", "MX")
) : TtsSpeechEnginePort {
    private val readyDeferred = CompletableDeferred<Boolean>()
    private val pendingCompletions = ConcurrentHashMap<String, CompletableDeferred<Boolean>>()

    private val tts: TextToSpeech = TextToSpeech(context.applicationContext) { status ->
        readyDeferred.complete(status == TextToSpeech.SUCCESS)
    }.also { engine ->
        engine.language = locale
        engine.setOnUtteranceProgressListener(
            object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) = Unit

                override fun onDone(utteranceId: String?) {
                    if (utteranceId != null) {
                        pendingCompletions.remove(utteranceId)?.complete(true)
                    }
                }

                @Deprecated("Deprecated in Android API")
                override fun onError(utteranceId: String?) {
                    if (utteranceId != null) {
                        pendingCompletions.remove(utteranceId)?.complete(false)
                    }
                }

                override fun onError(utteranceId: String?, errorCode: Int) {
                    if (utteranceId != null) {
                        pendingCompletions.remove(utteranceId)?.complete(false)
                    }
                }
            }
        )
    }

    override suspend fun speakUtteranceAndAwait(utteranceId: String, textEs: String): Boolean {
        val ready = withTimeoutOrNull(4_000L) { readyDeferred.await() } ?: false
        if (!ready) return false

        val doneSignal = CompletableDeferred<Boolean>()
        pendingCompletions[utteranceId] = doneSignal
        val queueResult = tts.speak(textEs, TextToSpeech.QUEUE_ADD, null, utteranceId)
        if (queueResult != TextToSpeech.SUCCESS) {
            pendingCompletions.remove(utteranceId)
            return false
        }
        return withTimeoutOrNull(30_000L) { doneSignal.await() } ?: false
    }

    override fun stopSpeaking() {
        runCatching { tts.stop() }
        for ((_, deferred) in pendingCompletions) {
            deferred.complete(false)
        }
        pendingCompletions.clear()
    }

    override fun shutdown() {
        stopSpeaking()
        runCatching { tts.shutdown() }
    }
}

class CabinAudioFocusAndTtsController(
    private val audioManager: AudioManager,
    private val vadProcessor: AdaptiveCabinVadProcessor,
    private val ttsEngine: TtsSpeechEnginePort
) {
    private val speechMutex = Mutex()
    private var lastSubmittedSegments: List<TtsSpeechSegment> = emptyList()

    @Volatile
    private var activeDuckingFocusRequest: AudioFocusRequest? = null

    val isDuckingActive: Boolean
        get() = activeDuckingFocusRequest != null

    val lastSpokenBatch: List<TtsSpeechSegment>
        get() = lastSubmittedSegments

    suspend fun speakSegmentsWithDucking(segments: List<TtsSpeechSegment>): Int = speechMutex.withLock {
        if (segments.isEmpty()) return@withLock 0
        lastSubmittedSegments = segments

        val audioAttrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()

        val focusReq = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(audioAttrs)
            .setWillPauseWhenDucked(false)
            .setOnAudioFocusChangeListener { /* Ducking managed cooperatively with car stereo */ }
            .build()

        val focusGrant = audioManager.requestAudioFocus(focusReq)
        if (
            focusGrant != AudioManager.AUDIOFOCUS_REQUEST_GRANTED &&
            focusGrant != AudioManager.AUDIOFOCUS_REQUEST_DELAYED
        ) {
            return@withLock 0
        }

        activeDuckingFocusRequest = focusReq
        vadProcessor.setTtsPlaybackActive(true)

        var spokenCount = 0
        try {
            for (seg in segments) {
                if (ttsEngine.speakUtteranceAndAwait(seg.utteranceId, seg.textToSpeakEs)) {
                    spokenCount += 1
                }
            }
        } finally {
            vadProcessor.setTtsPlaybackActive(false)
            audioManager.abandonAudioFocusRequest(focusReq)
            activeDuckingFocusRequest = null
        }

        spokenCount
    }

    suspend fun repeatLastBatch(): Int {
        val replay = lastSubmittedSegments
        return if (replay.isNotEmpty()) {
            speakSegmentsWithDucking(replay)
        } else {
            0
        }
    }

    fun interruptAndReleaseFocus() {
        ttsEngine.stopSpeaking()
        vadProcessor.setTtsPlaybackActive(false)
        activeDuckingFocusRequest?.let { req ->
            runCatching { audioManager.abandonAudioFocusRequest(req) }
        }
        activeDuckingFocusRequest = null
    }

    fun shutdown() {
        interruptAndReleaseFocus()
        ttsEngine.shutdown()
    }
}
