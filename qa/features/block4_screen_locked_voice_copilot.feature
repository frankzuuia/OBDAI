# language: es
Característica: Copiloto por Voz con Pantalla Bloqueada, VAD $0 en Silencio, AudioFocus Ducking y Control Manos Libres del Wizard
  Como conductor o mecánico operando con las manos ocupadas o el teléfono bloqueado en cabina
  Quiero conversar de forma continua con obdAI sin gastar tokens en silencio, sin que la música del auto se corte de golpe y avanzando el Wizard paso a paso por voz
  Para diagnosticar y reparar fallas de manera segura, fluida y con contexto OBD-II en tiempo real

  Escenario: BG4-01 Calibración Dinámica de Ruido de Motor/Cabina ($0 en Silencio) y Bloqueo Anti-Eco durante TTS
    Dado que AdaptiveCabinVadProcessor recibe muestras PCM de 16 kHz con zumbido constante de motor y aire acondicionado
    Cuando el conductor maneja en silencio o el altavoz del auto está reproduciendo la voz del propio copiloto (ttsPlaybackActive = true)
    Entonces adapta el piso de ruido acústico sin disparar falsos inicios de voz (0 bytes enviados a la IA) y suprime cualquier auto-escucha durante TTS
    Y cuando detecta energía armónica de voz humana sostenida por encima del margen dinámico, abre SPEECH_STARTED, respeta micro-pausas hangover y cierra SPEECH_ENDED limpiamente

  Escenario: BG4-02 Puente HTTP Real con obdai-copilot Inyectando Telemetría Viva y Preservando Razonamiento Multi-Ronda
    Dado un turno hablado enviado a través de VoiceTurnCoordinator y ObdAiCopilotClient con llaves efímeras o de Supabase Vault
    Cuando el usuario pregunta o dicta una instrucción mientras el escáner OBD-II reporta telemetría viva
    Entonces envía el snapshot termodinámico crudo y el estado actual del Wizard al endpoint real /functions/v1/obdai-copilot sin ningún if/else ni regex local
    Y preserva íntegramente reasoningContent y extraContent en updatedMessages para mantener continuidad cognitiva entre rondas

  Escenario: BG4-03 Avance Manos Libres por Voz del Wizard de 2 Fases con Lectura Prioritaria de Seguridad y voiceTtsScript
    Dado un vehículo con un Wizard activo en phase_1_diagnosis que recibe un avance por voz confirmado por obdai-copilot
    Cuando regresa artifacts.latestWizardSnapshot con un nuevo paso o transición hacia phase_2_repair
    Entonces VoiceTurnCoordinator construye la cola de locución anteponiendo cualquier safetyWarning crítico seguido del voiceTtsScript del paso activo
    Y persiste el estado actualizado del Wizard en LocalWizardSessionDao aislado estrictamente por tenant_id

  Escenario: BG4-04 Supervivencia con Pantalla Bloqueada mediante CopilotCabinForegroundService y PARTIAL_WAKE_LOCK Seguro
    Dado que el usuario activa la escucha en cabina y bloquea la pantalla del teléfono
    Cuando CopilotCabinForegroundService inicia con foregroundServiceType connectedDevice|microphone
    Entonces adquiere un PARTIAL_WAKE_LOCK acotado, publica la notificación persistente de cabina y procesa turnos hablados con pantalla apagada
    Y al recibir ACTION_STOP_CABIN_COPILOT u onDestroy libera garantizadamente el WakeLock, el micrófono y la sesión multimedia

  Escenario: BG4-05 Ducking Cooperativo de Música del Estéreo (AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
    Dado que el conductor lleva música reproduciéndose en Spotify o el estéreo Bluetooth del vehículo
    Cuando CabinAudioFocusAndTtsController pronuncia una explicación o paso de reparación
    Entonces solicita AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK bajando suavemente el volumen de fondo mientras habla la IA
    Y abandona puntualmente el AudioFocus en el bloque finally al terminar la locución para restaurar el volumen de la música al 100%

  Escenario: BG4-06 Pausa y Reanudación Instantánea desde Controles del Volante (MediaSession) o Notificación de Bloqueo
    Dado CopilotCabinForegroundService activo en ruta con MediaSession enlazada al Bluetooth del vehículo
    Cuando el conductor presiona el botón Play/Pause del volante (KEYCODE_MEDIA_PLAY_PAUSE / HEADSETHOOK) o el botón de la notificación
    Entonces alterna de inmediato entre PAUSED_MUTED (interrumpiendo locución y silenciando VAD) y LISTENING_SCREEN_LOCK_READY sin desbloquear el celular
