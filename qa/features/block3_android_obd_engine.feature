# language: es
Característica: Motor Android Universal de Escáneres, Modos 01-0A / Modo 06 / UDS, Borrado Seguro Modo 04 y Room Offline-First
  Como conductor, mecánico o jefe de flotilla usando obdAI en Android
  Quiero conectar cualquier escáner OBD-II físico sin bloqueos por clones, separar respuestas multi-ECU, borrar códigos con seguridad física KOEO y trabajar aun sin señal celular
  Para obtener diagnósticos exactos basados en datos termodinámicos reales y sincronizar sin duplicados al volver internet

  Escenario: BG3-01 Autodescubrimiento BLE Universal (7 perfiles + heurística GATT) y Modo Supervivencia ante Clon ELM327 v2.1
    Dado un escáner BLE desconocido o un adaptador que responde "ELM327 v2.1" rechazando ATS0 y ATAL durante el handshake
    Cuando ScannerProfiler y ScannerHandshakeOrchestrator negocian el canal UART y perfil de ejecución
    Entonces enlaza automáticamente el par GATT (Notify/Indicate + Write) válido ignorando servicios estándar SIG
    Y activa el perfil seguro elm327_v21_clone con espacios encendidos (ATS1), timing conservador ATAT0 y timeout hexadecimal 64 sin colgar el bus CAN

  Escenario: BG3-02 Demultiplexación Multi-ECU con ATH1 y Barrido Completo Modos 01-0A, Modo 06 UASID y UDS 0x19
    Dado un vehículo cuyas computadoras 7E8 (ECM Motor) y 7E9 (TCM Transmisión) responden tramas ISO-TP entrelazadas al mismo tiempo
    Cuando FullVehicleScanOrchestrator ejecuta el barrido integral con ATH1 habilitado
    Entonces reensambla sin mezclar bytes el VIN de 17 caracteres (Modo 09), Freeze Frame (Modo 02) y códigos divididos (Modo 03, 07, 0A y UDS 0x19)
    Y escala matemáticamente los monitores Modo 06 por tabla UASID detectando conteos incipientes de misfire antes de encender el Check Engine

  Escenario: BG3-03 Candado Físico KOEO (RPM == 0) y Re-Escaneo Automático en Borrado de Códigos Modo 04 / UDS 0x14
    Dado un vehículo con códigos activos que solicita ejecutar el borrado de fallas Modo 04
    Cuando el motor sigue encendido (RPM > 0) o falta confirmación explícita de reinicio de monitores de verificación o respaldo previo
    Entonces SafeDtcClearCoordinator bloquea el comando 04 devolviendo las causas exactas de seguridad física
    Y cuando se confirma KOEO con RPM == 0, ejecuta 04, valida respuesta positiva 44 y corre re-escaneo automático diferenciando códigos apagados, permanentes Modo 0A restantes y fallas duras re-enganchadas al instante

  Escenario: BG3-04 Caja Negra Termodinámica en Vivo sin Alertas Falsas por Alternador Inteligente BMS, Termostato Mapeado ni DFCO
    Dado un viaje continuo procesado por TripBlackboxAggregator con desaceleraciones DFCO, voltaje BMS de ahorro (12.5V) y termostato electrónico mapeado (103°C estable)
    Cuando el motor opera dentro de esas ventanas termodinámicas normales
    Entonces no dispara ninguna alerta falsa de sensor O2, alternador ni sobrecalentamiento
    Y sí emite alerta validada cuando el voltaje cae bajo 12.1V por más de 20 segundos a RPM de carga o la temperatura cruza el umbral crítico de forma sostenida

  Escenario: BG3-05 Guardia de Seguridad en Cola Serializada contra Inundación Maliciosa de Tramas y Ruido SEARCHING
    Dado un canal ObdCommandSession recibiendo peticiones concurrentes, ruido transitorio SEARCHING... o una inundación maliciosa sin prompt '>' mayor a 8 KB
    Cuando se despachan comandos hacia el adaptador físico
    Entonces el Mutex serializa estrictamente un comando a la vez en el bus CAN, filtra ecos y líneas SEARCHING...
    Y corta de inmediato cualquier inundación sin prompt devolviendo OVERFLOW_GUARD_TRIGGERED sin agotar la memoria del teléfono

  Escenario: BG3-06 Persistencia Offline-First Multi-Tenant en Room, Diccionario Español sin Señal e Inmutabilidad SQLite Modo 04
    Dado un escaneo y borrado auditado realizados en un sótano o carretera con cero señal de internet
    Cuando OfflineFirstDiagnosticRepository guarda la sesión en ObdAiOfflineDatabase
    Entonces adjunta al instante la explicación base en español del catálogo local offline aislando estrictamente los registros por tenant_id
    Y bloquea a nivel trigger SQLite cualquier intento de UPDATE o DELETE sobre local_dtc_clear_audits mientras encola payloads idempotentes ordenados hacia Supabase
