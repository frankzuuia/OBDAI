# language: es
Característica: Interfaz Automotriz Dark-OLED en Jetpack Compose, Códigos Divididos, Modal [ Ver ], Wizard 2 Fases y Candado Modo 04
  Como conductor, mecánico de taller o administrador de flotilla en Android
  Quiero operar una cabina nocturna de alto contraste (#0B0F17) con códigos divididos, explicación en lenguaje natural y guía paso a paso de 2 fases
  Para entender cada falla con datos reales del vehículo, diagnosticar antes de comprar piezas y borrar códigos únicamente bajo condiciones físicas seguras

  Escenario: BG5-01 Cabina Dark-OLED con Telemetría Termodinámica, Selector Universal de Escáner y Switch de Voz Bloqueada
    Dado el usuario en la pestaña Cabina con ObdAiCockpitTheme (#0B0F17)
    Cuando visualiza la telemetría viva (RPM, Velocidad, ECT, VE%, STFT/LTFT y Voltaje BMS) y enlaza su escáner (SPP, BLE, Wi-Fi 35000 o USB-OTG)
    Entonces despliega el chip verificado o el aviso de supervivencia para clon ELM327 v2.1 sin falsas alarmas
    Y permite activar en un toque el servicio de escucha con pantalla bloqueada o la cámara multimodal "Ojos en el Motor"

  Escenario: BG5-02 Códigos de Falla Divididos y Apertura del Modal [ Ver ] en Lenguaje Natural
    Dado un escaneo vehicular con hallazgos separados entre Activos (03), Pendientes (07), Permanentes (0A), Modo 06 y UDS (0x19)
    Cuando el usuario entra a la pestaña Fallas y presiona el botón [ Ver ] en una tarjeta como P0171
    Entonces se abre modal_dtc_explanation mostrando en español claro qué significa la falla, su correlación con los sensores reales y si puede seguir manejando (con video estrictamente opcional)

  Escenario: BG5-03 Transición desde [ Indicaciones para reparar ] hacia el Wizard de 2 Fases ([ Comenzar ] -> Paso 1 -> [ Siguiente ])
    Dado el usuario dentro del Modal de explicación de un código de falla que presiona [ Indicaciones para reparar ]
    Cuando se despliega sheet_two_phase_wizard iniciando en FASE 1: DIAGNÓSTICO EXACTO
    Entonces al tocar [ Comenzar ] muestra el Paso 1 con sus advertencias de seguridad para confirmar la pieza exacta antes de gastar
    Y al tocar [ Siguiente ] avanza determinísticamente al Paso 2 y posteriormente hacia FASE 2: REPARACIÓN PASO A PASO Y VERIFICACIÓN en sincronía con el control por voz

  Escenario: BG5-04 Bloqueo Físico en UI del Botón de Borrado Modo 04 cuando RPM > 0 o Falta Confirmación de Verificentro
    Dado el diálogo SafeMode04ClearDialog abierto sobre un vehículo con códigos activos
    Cuando el motor sigue encendido (RPM > 0) o el usuario aún no marca la confirmación explícita de reinicio de monitores de verificación
    Entonces el botón [ Confirmar Borrado Seguro Modo 04 ] permanece físicamente deshabilitado en pantalla
    Y únicamente se habilita cuando RPM == 0.0 en KOEO, existe respaldo forense previo y el usuario confirmó el aviso de verificentro

  Escenario: BG5-05 Semáforo Antifraude en Vista de Auditoría de Compra de Auto Usado
    Dado un vehículo con Check Engine apagado pero con PID 31 menor a 80 km, monitores incompletos o códigos permanentes Modo 0A ocultos
    Cuando el comprador abre la pestaña Auto Usado
    Entonces card_used_car_verdict despliega ALERTA ROJA evidenciando los kilómetros exactos desde el último borrado y los códigos permanentes ocultos

  Escenario: BG5-06 Cifrado Hardware-Backed AES-256-GCM en Android Keystore y Bóveda Multi-Tenant BYOK
    Dado que el usuario configura una llave BYOK de cualquiera de los 7 proveedores IA o sube un manual PDF en la pestaña BYOK / PDF
    Cuando elige almacenamiento local en dispositivo o bóveda compartida del taller/flotilla
    Entonces AndroidKeystoreSecretStore cifra la llave con AES/GCM/NoPadding de 256 bits sin guardar jamás texto plano en SharedPreferences, o la envía por RPC cifrado a Supabase Vault
