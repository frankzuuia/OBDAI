package com.frkqr.obdai.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Binder
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.view.KeyEvent
import androidx.core.app.NotificationCompat
import com.frkqr.obdai.data.local.ObdAiOfflineDatabase
import com.frkqr.obdai.engine.model.CopilotProviderId
import com.frkqr.obdai.engine.model.LiveTelemetrySnapshot
import com.frkqr.obdai.engine.model.WizardStateSnapshotPayload
import com.frkqr.obdai.engine.voice.AdaptiveCabinVadProcessor
import com.frkqr.obdai.engine.voice.ObdAiCopilotClient
import com.frkqr.obdai.engine.voice.VoiceTurnCoordinator
import com.frkqr.obdai.sync.OfflineFirstDiagnosticRepository
import com.frkqr.obdai.voice.AndroidPlatformTtsEngine
import com.frkqr.obdai.voice.AndroidSpeechRecognizerTranscriber
import com.frkqr.obdai.voice.CabinAudioFocusAndTtsController
import com.frkqr.obdai.voice.HandsFreeVoiceCaptureEngine
import com.frkqr.obdai.voice.SpeechToTextTranscriber
import com.frkqr.obdai.voice.TtsSpeechEnginePort
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

enum class CabinCopilotLifecycleStatus {
    STOPPED,
    LISTENING_SCREEN_LOCK_READY,
    ACTIVE_SPEECH_RECOGNITION,
    PAUSED_MUTED,
    THINKING_COPILOT,
    SPEAKING_TTS,
    ERROR_RECOVERABLE
}

data class CabinCopilotSessionConfig(
    val tenantId: String,
    val bearerAccessToken: String,
    val supabaseUrl: String,
    val supabasePublishableKey: String,
    val provider: CopilotProviderId = CopilotProviderId.GEMINI,
    val model: String? = null,
    val vehicleId: String? = null,
    val detectedDtcId: String? = null,
    val ephemeralProviderApiKey: String? = null,
    val ephemeralSearchApiKey: String? = null,
    val startHardwareMicLoopImmediately: Boolean = false
)

data class CabinCopilotUiState(
    val status: CabinCopilotLifecycleStatus = CabinCopilotLifecycleStatus.STOPPED,
    val wakeLockHeld: Boolean = false,
    val activeWizard: WizardStateSnapshotPayload? = null,
    val partialTranscript: String? = null,
    val lastUserTranscript: String? = null,
    val lastAssistantReply: String? = null,
    val lastErrorMessage: String? = null
)

object CabinVoiceLiveStateBus {
    private val _state = MutableStateFlow(CabinCopilotUiState())
    val state: StateFlow<CabinCopilotUiState> = _state.asStateFlow()

    fun publish(next: CabinCopilotUiState) {
        _state.value = next
    }
}

object CabinRuntimeDependencyRegistry {
    var customCopilotClient: ObdAiCopilotClient? = null
    var customTtsEngine: TtsSpeechEnginePort? = null
    var customSpeechTranscriber: SpeechToTextTranscriber? = null
    var customOfflineRepository: OfflineFirstDiagnosticRepository? = null
    var liveSnapshotProvider: suspend () -> LiveTelemetrySnapshot? = { null }

    fun resetOverrides() {
        customCopilotClient = null
        customTtsEngine = null
        customSpeechTranscriber = null
        customOfflineRepository = null
        liveSnapshotProvider = { null }
        CabinVoiceLiveStateBus.publish(CabinCopilotUiState())
    }
}

class CopilotCabinForegroundService : Service() {

    companion object {
        const val NOTIFICATION_CHANNEL_ID = "obdai_cabin_copilot_channel"
        const val NOTIFICATION_ID = 4401
        private const val MAX_WAKELOCK_DURATION_MS = 4L * 60L * 60L * 1_000L

        const val ACTION_START_CABIN_COPILOT = "com.frkqr.obdai.action.START_CABIN_COPILOT"
        const val ACTION_PAUSE_LISTENING = "com.frkqr.obdai.action.PAUSE_LISTENING"
        const val ACTION_RESUME_LISTENING = "com.frkqr.obdai.action.RESUME_LISTENING"
        const val ACTION_TOGGLE_PLAY_PAUSE = "com.frkqr.obdai.action.TOGGLE_PLAY_PAUSE"
        const val ACTION_TRIGGER_IMMEDIATE_LISTEN = "com.frkqr.obdai.action.TRIGGER_IMMEDIATE_LISTEN"
        const val ACTION_UPDATE_PROVIDER_CONFIG = "com.frkqr.obdai.action.UPDATE_PROVIDER_CONFIG"
        const val ACTION_SUBMIT_SPOKEN_TEXT = "com.frkqr.obdai.action.SUBMIT_SPOKEN_TEXT"
        const val ACTION_STOP_CABIN_COPILOT = "com.frkqr.obdai.action.STOP_CABIN_COPILOT"

        const val EXTRA_TENANT_ID = "extra_tenant_id"
        const val EXTRA_BEARER_TOKEN = "extra_bearer_token"
        const val EXTRA_SUPABASE_URL = "extra_supabase_url"
        const val EXTRA_PUBLISHABLE_KEY = "extra_publishable_key"
        const val EXTRA_PROVIDER = "extra_provider"
        const val EXTRA_MODEL = "extra_model"
        const val EXTRA_VEHICLE_ID = "extra_vehicle_id"
        const val EXTRA_DETECTED_DTC_ID = "extra_detected_dtc_id"
        const val EXTRA_EPHEMERAL_AI_KEY = "extra_ephemeral_ai_key"
        const val EXTRA_EPHEMERAL_SEARCH_KEY = "extra_ephemeral_search_key"
        const val EXTRA_START_HW_MIC = "extra_start_hw_mic"
        const val EXTRA_SPOKEN_TRANSCRIPT = "extra_spoken_transcript"
    }

    inner class LocalCabinBinder : Binder() {
        val service: CopilotCabinForegroundService
            get() = this@CopilotCabinForegroundService
    }

    private val binder = LocalCabinBinder()
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _uiState = MutableStateFlow(CabinCopilotUiState())
    val uiState: StateFlow<CabinCopilotUiState> = _uiState.asStateFlow()

    private var sessionConfig: CabinCopilotSessionConfig? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var mediaSession: MediaSession? = null

    val vadProcessor = AdaptiveCabinVadProcessor()
    private var audioTtsController: CabinAudioFocusAndTtsController? = null
    private var captureEngine: HandsFreeVoiceCaptureEngine? = null
    private var turnCoordinator: VoiceTurnCoordinator? = null
    private var offlineRepository: OfflineFirstDiagnosticRepository? = null
    private var ownedDatabase: ObdAiOfflineDatabase? = null

    private fun emitState(transform: (CabinCopilotUiState) -> CabinCopilotUiState) {
        val updated = transform(_uiState.value)
        _uiState.value = updated
        CabinVoiceLiveStateBus.publish(updated)
    }

    override fun onBind(intent: Intent?): IBinder = binder

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START_CABIN_COPILOT -> handleStartCabinSession(intent)
            ACTION_PAUSE_LISTENING -> pauseHandsFreeListening()
            ACTION_RESUME_LISTENING -> resumeHandsFreeListening()
            ACTION_TOGGLE_PLAY_PAUSE -> toggleHandsFreeListening()
            ACTION_TRIGGER_IMMEDIATE_LISTEN -> {
                audioTtsController?.interruptAndReleaseFocus()
                captureEngine?.requestImmediateActiveListen()
            }
            ACTION_UPDATE_PROVIDER_CONFIG -> {
                val cur = sessionConfig
                if (cur != null) {
                    val rawProv = intent.getStringExtra(EXTRA_PROVIDER).orEmpty().uppercase()
                    val nextProv = CopilotProviderId.entries.firstOrNull { it.name == rawProv } ?: cur.provider
                    sessionConfig = cur.copy(
                        provider = nextProv,
                        model = intent.getStringExtra(EXTRA_MODEL) ?: cur.model,
                        ephemeralProviderApiKey = intent.getStringExtra(EXTRA_EPHEMERAL_AI_KEY) ?: cur.ephemeralProviderApiKey
                    )
                }
            }
            ACTION_SUBMIT_SPOKEN_TEXT -> {
                val transcript = intent.getStringExtra(EXTRA_SPOKEN_TRANSCRIPT).orEmpty()
                if (transcript.isNotBlank()) {
                    dispatchUserUtterance(transcript)
                }
            }
            ACTION_STOP_CABIN_COPILOT -> stopCabinCopilotAndSelf()
        }
        return START_REDELIVER_INTENT
    }

    private fun handleStartCabinSession(intent: Intent) {
        val tenantId = intent.getStringExtra(EXTRA_TENANT_ID).orEmpty()
        val bearer = intent.getStringExtra(EXTRA_BEARER_TOKEN).orEmpty()
        val supabaseUrl = intent.getStringExtra(EXTRA_SUPABASE_URL).orEmpty()
        val pubKey = intent.getStringExtra(EXTRA_PUBLISHABLE_KEY).orEmpty()
        val providerRaw = intent.getStringExtra(EXTRA_PROVIDER).orEmpty().uppercase()
        val provider = CopilotProviderId.entries.firstOrNull { it.name == providerRaw }
            ?: CopilotProviderId.GEMINI

        val config = CabinCopilotSessionConfig(
            tenantId = tenantId,
            bearerAccessToken = bearer,
            supabaseUrl = supabaseUrl,
            supabasePublishableKey = pubKey,
            provider = provider,
            model = intent.getStringExtra(EXTRA_MODEL),
            vehicleId = intent.getStringExtra(EXTRA_VEHICLE_ID),
            detectedDtcId = intent.getStringExtra(EXTRA_DETECTED_DTC_ID),
            ephemeralProviderApiKey = intent.getStringExtra(EXTRA_EPHEMERAL_AI_KEY),
            ephemeralSearchApiKey = intent.getStringExtra(EXTRA_EPHEMERAL_SEARCH_KEY),
            startHardwareMicLoopImmediately = intent.getBooleanExtra(EXTRA_START_HW_MIC, false)
        )
        sessionConfig = config

        ensureNotificationChannel()
        acquirePartialWakeLock()
        initializeAudioAndCopilotRuntime(config)
        initializeSteeringWheelMediaSession()

        val notification = buildCabinNotification(
            statusText = "Escucha activa con pantalla bloqueada (\$0 en silencio)"
        )
        promoteToForegroundWithTypes(notification)

        updateMediaSessionPlaybackState(isListening = true)
        emitState {
            it.copy(
                status = CabinCopilotLifecycleStatus.LISTENING_SCREEN_LOCK_READY,
                wakeLockHeld = wakeLock?.isHeld == true,
                partialTranscript = null,
                lastErrorMessage = null
            )
        }

        if (config.startHardwareMicLoopImmediately) {
            captureEngine?.startHardwareVadLoop(startWithImmediateListen = true)
        }
    }

    private fun promoteToForegroundWithTypes(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val fgType = ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE or
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            startForeground(NOTIFICATION_ID, notification, fgType)
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun initializeAudioAndCopilotRuntime(config: CabinCopilotSessionConfig) {
        val audioMgr = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val ttsPort = CabinRuntimeDependencyRegistry.customTtsEngine
            ?: AndroidPlatformTtsEngine(applicationContext)
        if (audioTtsController == null) {
            audioTtsController = CabinAudioFocusAndTtsController(
                audioManager = audioMgr,
                vadProcessor = vadProcessor,
                ttsEngine = ttsPort
            )
        }

        val client = CabinRuntimeDependencyRegistry.customCopilotClient
            ?: ObdAiCopilotClient(
                supabaseBaseUrl = config.supabaseUrl,
                supabasePublishableKey = config.supabasePublishableKey
            )

        if (turnCoordinator == null) {
            turnCoordinator = VoiceTurnCoordinator(
                copilotClient = client,
                liveSnapshotProvider = CabinRuntimeDependencyRegistry.liveSnapshotProvider
            )
        }

        if (offlineRepository == null) {
            val customRepo = CabinRuntimeDependencyRegistry.customOfflineRepository
            if (customRepo != null) {
                offlineRepository = customRepo
            } else {
                val db = ObdAiOfflineDatabase.buildPersistent(applicationContext)
                ownedDatabase = db
                offlineRepository = OfflineFirstDiagnosticRepository(db)
            }
        }

        if (captureEngine == null) {
            val stt = CabinRuntimeDependencyRegistry.customSpeechTranscriber
                ?: AndroidSpeechRecognizerTranscriber(
                    appContext = applicationContext,
                    onListeningReady = {
                        emitState {
                            it.copy(
                                status = CabinCopilotLifecycleStatus.ACTIVE_SPEECH_RECOGNITION,
                                lastErrorMessage = null
                            )
                        }
                    },
                    onPartialTranscript = { partial ->
                        emitState { it.copy(partialTranscript = partial) }
                    },
                    onRecognizerError = { _, msg ->
                        emitState {
                            it.copy(
                                status = CabinCopilotLifecycleStatus.ERROR_RECOVERABLE,
                                lastErrorMessage = msg
                            )
                        }
                    }
                )
            captureEngine = HandsFreeVoiceCaptureEngine(
                vadProcessor = vadProcessor,
                speechTranscriber = stt,
                onUtteranceTranscribed = { spoken -> processUserUtteranceAwait(spoken) }
            )
        }
    }

    private fun initializeSteeringWheelMediaSession() {
        if (mediaSession != null) return
        val session = MediaSession(applicationContext, "ObdAiCabinCopilotSession").apply {
            setCallback(
                object : MediaSession.Callback() {
                    override fun onPlay() {
                        resumeHandsFreeListening()
                    }

                    override fun onPause() {
                        pauseHandsFreeListening()
                    }

                    override fun onStop() {
                        stopCabinCopilotAndSelf()
                    }

                    override fun onMediaButtonEvent(mediaButtonIntent: Intent): Boolean {
                        val keyEvent: KeyEvent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            mediaButtonIntent.getParcelableExtra(Intent.EXTRA_KEY_EVENT, KeyEvent::class.java)
                        } else {
                            @Suppress("DEPRECATION")
                            mediaButtonIntent.getParcelableExtra(Intent.EXTRA_KEY_EVENT)
                        }
                        if (keyEvent != null && keyEvent.action == KeyEvent.ACTION_DOWN) {
                            when (keyEvent.keyCode) {
                                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
                                KeyEvent.KEYCODE_HEADSETHOOK -> {
                                    toggleHandsFreeListening()
                                    return true
                                }
                                KeyEvent.KEYCODE_MEDIA_PAUSE -> {
                                    pauseHandsFreeListening()
                                    return true
                                }
                                KeyEvent.KEYCODE_MEDIA_PLAY -> {
                                    resumeHandsFreeListening()
                                    return true
                                }
                            }
                        }
                        return super.onMediaButtonEvent(mediaButtonIntent)
                    }
                }
            )
            isActive = true
        }
        mediaSession = session
    }

    private fun updateMediaSessionPlaybackState(isListening: Boolean) {
        val stateCode = if (isListening) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED
        val pbState = PlaybackState.Builder()
            .setActions(
                PlaybackState.ACTION_PLAY or
                    PlaybackState.ACTION_PAUSE or
                    PlaybackState.ACTION_PLAY_PAUSE or
                    PlaybackState.ACTION_STOP
            )
            .setState(stateCode, PlaybackState.PLAYBACK_POSITION_UNKNOWN, 1.0f)
            .build()
        mediaSession?.setPlaybackState(pbState)
    }

    fun pauseHandsFreeListening() {
        captureEngine?.setPaused(true)
        audioTtsController?.interruptAndReleaseFocus()
        updateMediaSessionPlaybackState(isListening = false)
        refreshForegroundNotification("Micrófono en pausa (toca Reanudar o botón de volante)")
        emitState {
            it.copy(
                status = CabinCopilotLifecycleStatus.PAUSED_MUTED,
                wakeLockHeld = wakeLock?.isHeld == true
            )
        }
    }

    fun resumeHandsFreeListening() {
        captureEngine?.setPaused(false)
        captureEngine?.requestImmediateActiveListen()
        updateMediaSessionPlaybackState(isListening = true)
        refreshForegroundNotification("Escucha activa con pantalla bloqueada (\$0 en silencio)")
        emitState {
            it.copy(
                status = CabinCopilotLifecycleStatus.LISTENING_SCREEN_LOCK_READY,
                wakeLockHeld = wakeLock?.isHeld == true
            )
        }
    }

    fun toggleHandsFreeListening() {
        if (_uiState.value.status == CabinCopilotLifecycleStatus.PAUSED_MUTED) {
            resumeHandsFreeListening()
        } else {
            pauseHandsFreeListening()
        }
    }

    fun dispatchUserUtterance(spokenTranscript: String) {
        serviceScope.launch {
            processUserUtteranceAwait(spokenTranscript)
        }
    }

    suspend fun processUserUtteranceAwait(spokenTranscript: String) {
        val cfg = sessionConfig ?: return
        val coordinator = turnCoordinator ?: return

        emitState {
            it.copy(
                status = CabinCopilotLifecycleStatus.THINKING_COPILOT,
                partialTranscript = null,
                lastUserTranscript = spokenTranscript,
                lastErrorMessage = null
            )
        }
        refreshForegroundNotification("Consultando a ${cfg.provider.name}...")

        try {
            val turnResult = coordinator.submitSpokenUtterance(
                tenantId = cfg.tenantId,
                bearerAccessToken = cfg.bearerAccessToken,
                spokenTranscript = spokenTranscript,
                provider = cfg.provider,
                model = cfg.model,
                vehicleId = cfg.vehicleId,
                detectedDtcId = cfg.detectedDtcId,
                ephemeralProviderApiKey = cfg.ephemeralProviderApiKey,
                ephemeralSearchApiKey = cfg.ephemeralSearchApiKey
            )

            val wizard = turnResult.activeWizard
            if (wizard != null) {
                offlineRepository?.persistWizardSnapshotLocal(
                    tenantId = cfg.tenantId,
                    vehicleId = cfg.vehicleId,
                    wizard = wizard
                )
            }

            emitState {
                it.copy(
                    status = CabinCopilotLifecycleStatus.SPEAKING_TTS,
                    activeWizard = wizard,
                    lastAssistantReply = turnResult.copilotResponse.answerText
                )
            }
            refreshForegroundNotification("Respondiendo en voz alta...")

            audioTtsController?.speakSegmentsWithDucking(turnResult.speechSegments)

            val postStatus = if (captureEngine?.isPaused == true) {
                CabinCopilotLifecycleStatus.PAUSED_MUTED
            } else {
                CabinCopilotLifecycleStatus.LISTENING_SCREEN_LOCK_READY
            }
            refreshForegroundNotification("Escucha activa con pantalla bloqueada (\$0 en silencio)")
            emitState { it.copy(status = postStatus) }
        } catch (e: Exception) {
            emitState {
                it.copy(
                    status = CabinCopilotLifecycleStatus.ERROR_RECOVERABLE,
                    lastErrorMessage = e.message ?: "Error al consultar el copiloto IA"
                )
            }
        }
    }

    private fun acquirePartialWakeLock() {
        if (wakeLock?.isHeld == true) return
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        val lock = pm.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "com.frkqr.obdai:CabinCopilotWakeLock"
        ).apply {
            setReferenceCounted(false)
            acquire(MAX_WAKELOCK_DURATION_MS)
        }
        wakeLock = lock
    }

    private fun releasePartialWakeLock() {
        wakeLock?.let { lock ->
            if (lock.isHeld) {
                runCatching { lock.release() }
            }
        }
        wakeLock = null
    }

    private fun ensureNotificationChannel() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val existing = nm.getNotificationChannel(NOTIFICATION_CHANNEL_ID)
        if (existing == null) {
            val channel = NotificationChannel(
                NOTIFICATION_CHANNEL_ID,
                "obdAI Copiloto de Cabina",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Mantiene activa la conexión OBD-II y voz manos libres con pantalla bloqueada"
                setShowBadge(false)
            }
            nm.createNotificationChannel(channel)
        }
    }

    private fun refreshForegroundNotification(statusText: String) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(NOTIFICATION_ID, buildCabinNotification(statusText))
    }

    private fun buildCabinNotification(statusText: String): Notification {
        val toggleIntent = Intent(this, CopilotCabinForegroundService::class.java).apply {
            action = ACTION_TOGGLE_PLAY_PAUSE
        }
        val togglePending = PendingIntent.getService(
            this,
            101,
            toggleIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, CopilotCabinForegroundService::class.java).apply {
            action = ACTION_STOP_CABIN_COPILOT
        }
        val stopPending = PendingIntent.getService(
            this,
            102,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val isMuted = captureEngine?.isPaused == true
        val toggleLabel = if (isMuted) "Reanudar Voz" else "Pausar Voz"

        return NotificationCompat.Builder(this, NOTIFICATION_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("obdAI Copiloto Automotriz")
            .setContentText(statusText)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .addAction(android.R.drawable.ic_media_pause, toggleLabel, togglePending)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Detener", stopPending)
            .build()
    }

    fun stopCabinCopilotAndSelf() {
        captureEngine?.stopAndRelease()
        captureEngine = null
        audioTtsController?.shutdown()
        audioTtsController = null
        mediaSession?.let {
            runCatching { it.isActive = false }
            runCatching { it.release() }
        }
        mediaSession = null
        releasePartialWakeLock()
        val stopped = CabinCopilotUiState(
            status = CabinCopilotLifecycleStatus.STOPPED,
            wakeLockHeld = false
        )
        _uiState.value = stopped
        CabinVoiceLiveStateBus.publish(stopped)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        captureEngine?.stopAndRelease()
        audioTtsController?.shutdown()
        mediaSession?.let {
            runCatching { it.isActive = false }
            runCatching { it.release() }
        }
        releasePartialWakeLock()
        ownedDatabase?.close()
        ownedDatabase = null
        serviceScope.cancel()
        super.onDestroy()
    }
}
