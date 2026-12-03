package com.frkqr.obdai.data.local

import com.frkqr.obdai.engine.model.SystemDomain
import com.frkqr.obdai.engine.model.UrgencyLevel

object SpanishOfflineDtcCatalog {
    val SEED_ENTRIES: List<OfflineDtcDictionaryEntity> = listOf(
        OfflineDtcDictionaryEntity(
            code = "P0171",
            systemDomain = "powertrain",
            defaultUrgency = "caution_service_soon",
            titleEs = "Mezcla demasiado pobre (Banco 1)",
            plainExplanationEs = "El motor recibe más aire no medido o menos gasolina de la necesaria en el Banco 1 y la computadora ya llegó al límite tratando de compensar.",
            commonCausesEs = "Manguera de vacío rota después del MAF, sensor MAF sucio, válvula PCV abierta o baja presión de bomba de gasolina.",
            canDriveAdviceEs = "Puedes circular con precaución a carga moderada hacia revisión; evita acelerones a fondo para no elevar la temperatura en cámara."
        ),
        OfflineDtcDictionaryEntity(
            code = "P0174",
            systemDomain = "powertrain",
            defaultUrgency = "caution_service_soon",
            titleEs = "Mezcla demasiado pobre (Banco 2)",
            plainExplanationEs = "El Banco 2 presenta exceso de oxígeno o falta de combustible respecto a la relación estequiométrica.",
            commonCausesEs = "Fuga de vacío en admisión Banco 2, sensor MAF contaminado o restricción en suministro de combustible.",
            canDriveAdviceEs = "Maneja suave sin exigir alta carga y agenda diagnóstico de Fuel Trims en ralentí vs 2,500 RPM."
        ),
        OfflineDtcDictionaryEntity(
            code = "P0172",
            systemDomain = "powertrain",
            defaultUrgency = "caution_service_soon",
            titleEs = "Mezcla demasiado rica (Banco 1)",
            plainExplanationEs = "Está entrando exceso de gasolina o falta de aire en el Banco 1 y la ECU está recortando inyección al máximo.",
            commonCausesEs = "Inyector goteando, regulador de presión de riel dañado, filtro de aire obstruido o purga EVAP abierta.",
            canDriveAdviceEs = "Conduce distancias cortas; circular mucho tiempo con mezcla rica puede lavar aceite en cilindros y sobrecalentar el catalizador."
        ),
        OfflineDtcDictionaryEntity(
            code = "P0300",
            systemDomain = "powertrain",
            defaultUrgency = "critical_stop_now",
            titleEs = "Fallo de encendido aleatorio en múltiples cilindros",
            plainExplanationEs = "Varios cilindros están dejando de quemar la mezcla aire-combustible, enviando gasolina cruda al convertidor catalítico.",
            commonCausesEs = "Baja presión de gasolina, fuga grande de vacío, bobinas/bujías desgastadas, tiempo fuera de sincronía o baja compresión.",
            canDriveAdviceEs = "Si el Check Engine parpadea o el motor tiembla fuerte, detente en lugar seguro: la gasolina sin quemar funde el catalizador en minutos."
        ),
        OfflineDtcDictionaryEntity(
            code = "P0301",
            systemDomain = "powertrain",
            defaultUrgency = "critical_stop_now",
            titleEs = "Fallo de encendido detectado en Cilindro 1",
            plainExplanationEs = "El cigüeñal pierde aceleración angular justo en la carrera de fuerza del cilindro 1.",
            commonCausesEs = "Bobina de encendido del cilindro 1, bujía dañada, inyector 1 obstruido o pérdida mecánica de compresión.",
            canDriveAdviceEs = "Evita acelerar bajo carga; si la luz MIL parpadea, apaga el motor para proteger el catalizador."
        ),
        OfflineDtcDictionaryEntity(
            code = "P0302",
            systemDomain = "powertrain",
            defaultUrgency = "critical_stop_now",
            titleEs = "Fallo de encendido detectado en Cilindro 2",
            plainExplanationEs = "El cilindro 2 no está aportando combustión efectiva según la variación de velocidad del sensor CKP.",
            commonCausesEs = "Bobina del cilindro 2, bujía abierta/carbonizada, cableado de bobina o inyector del cilindro 2.",
            canDriveAdviceEs = "Limita carga del motor de inmediato; confirma primero intercambiando bobina 2 con otro cilindro antes de comprar refacción."
        ),
        OfflineDtcDictionaryEntity(
            code = "P0303",
            systemDomain = "powertrain",
            defaultUrgency = "critical_stop_now",
            titleEs = "Fallo de encendido detectado en Cilindro 3",
            plainExplanationEs = "Falta de combustión detectada específicamente en el cilindro 3.",
            commonCausesEs = "Bobina cilindro 3, bujía, inyector 3 o sellado de válvulas.",
            canDriveAdviceEs = "No fuerces el motor en subidas; revisa conteo Modo 06 y estado de chispa."
        ),
        OfflineDtcDictionaryEntity(
            code = "P0304",
            systemDomain = "powertrain",
            defaultUrgency = "critical_stop_now",
            titleEs = "Fallo de encendido detectado en Cilindro 4",
            plainExplanationEs = "Falta de combustión detectada específicamente en el cilindro 4.",
            commonCausesEs = "Bobina cilindro 4, bujía, inyector 4 o empaque de cabeza.",
            canDriveAdviceEs = "Reduce carga de inmediato y verifica si la falla migra al intercambiar bobina."
        ),
        OfflineDtcDictionaryEntity(
            code = "P0420",
            systemDomain = "powertrain",
            defaultUrgency = "caution_service_soon",
            titleEs = "Eficiencia del sistema catalítico por debajo del umbral (Banco 1)",
            plainExplanationEs = "El sensor de oxígeno trasero oscila demasiado parecido al delantero, indicando baja capacidad de almacenamiento de oxígeno en el catalizador.",
            commonCausesEs = "Convertidor catalítico degradado por misfires previos/mezcla rica, fuga en tubo de escape cerca del sensor trasero o sensor O2 lento.",
            canDriveAdviceEs = "El auto puede circular sin riesgo inmediato de quedarte tirado, pero no pasará verificación vehicular hasta corregir la causa raíz."
        ),
        OfflineDtcDictionaryEntity(
            code = "P0101",
            systemDomain = "powertrain",
            defaultUrgency = "caution_service_soon",
            titleEs = "Rango o desempeño fuera de parámetro en sensor de flujo de aire (MAF)",
            plainExplanationEs = "La masa de aire medida por el MAF no concuerda con la eficiencia volumétrica calculada con RPM, apertura de cuerpo de aceleración y MAP.",
            commonCausesEs = "Filamento del MAF sucio con polvo/aceite, tubo de admisión agrietado después del MAF o conector sulfatado.",
            canDriveAdviceEs = "Puedes manejar con precaución; antes de reemplazar el sensor revisa fugas de aire y limpia con aerosol dieléctrico exclusivo para MAF."
        ),
        OfflineDtcDictionaryEntity(
            code = "P0128",
            systemDomain = "powertrain",
            defaultUrgency = "caution_service_soon",
            titleEs = "Temperatura de anticongelante por debajo de temperatura regulada del termostato",
            plainExplanationEs = "El motor tarda demasiado en alcanzar su temperatura óptima de operación tras arrancar.",
            commonCausesEs = "Termostato atascado abierto (o retirado previamente) o sensor ECT descalibrado.",
            canDriveAdviceEs = "Seguro circular a corto plazo, pero aumenta el consumo de gasolina e impide completar monitores de emisiones."
        ),
        OfflineDtcDictionaryEntity(
            code = "P0217",
            systemDomain = "powertrain",
            defaultUrgency = "critical_stop_now",
            titleEs = "Condición de sobrecalentamiento del motor",
            plainExplanationEs = "La temperatura del refrigerante superó el umbral crítico de seguridad térmica de la computadora.",
            commonCausesEs = "Fuga de anticongelante, electroventilador sin operar, termostato pegado cerrado o bomba de agua dañada.",
            canDriveAdviceEs = "DETENTE EN LUGAR SEGURO DE INMEDIATO. No abras el tapón del radiador caliente por riesgo de quemadura grave."
        ),
        OfflineDtcDictionaryEntity(
            code = "P0520",
            systemDomain = "powertrain",
            defaultUrgency = "critical_stop_now",
            titleEs = "Falla en circuito/sensor de presión de aceite de motor",
            plainExplanationEs = "La ECU detecta señal fuera de rango o ausencia de presión hidráulica de lubricación.",
            commonCausesEs = "Nivel de aceite muy bajo, bulbo de presión de aceite dañado, cedazo tapado o bomba de aceite desgastada.",
            canDriveAdviceEs = "APAGA EL MOTOR DE INMEDIATO y verifica el nivel en bayoneta antes de volver a encender."
        ),
        OfflineDtcDictionaryEntity(
            code = "P0562",
            systemDomain = "powertrain",
            defaultUrgency = "high_limit_load",
            titleEs = "Voltaje del sistema eléctrico demasiado bajo",
            plainExplanationEs = "El módulo detectó caída de alimentación por debajo del mínimo operativo con motor encendido.",
            commonCausesEs = "Alternador sin cargar bajo demanda, banda accesoria floja/rota, batería agotada o caída de voltaje en cables de tierra.",
            canDriveAdviceEs = "Apaga aire acondicionado y luces no esenciales y dirígete directo a revisión antes de que se apague la inyección."
        ),
        OfflineDtcDictionaryEntity(
            code = "P0700",
            systemDomain = "powertrain",
            defaultUrgency = "high_limit_load",
            titleEs = "Solicitud de encendido de testigo desde módulo de transmisión (TCM)",
            plainExplanationEs = "La computadora de transmisión (`7E9`) guardó un código específico de caja automática/CVT/DCT y pidió al motor encender el Check Engine.",
            commonCausesEs = "Solenoide de cambio, presión hidráulica de transmisión, nivel/degradación de fluido ATF o sensor de velocidad de turbina.",
            canDriveAdviceEs = "Revisa los códigos específicos reportados por el módulo `7E9 TCM Transmisión` y evita remolcar o acelerar brusco."
        ),
        OfflineDtcDictionaryEntity(
            code = "U0100",
            systemDomain = "network",
            defaultUrgency = "high_limit_load",
            titleEs = "Pérdida de comunicación en red CAN con ECM/PCM",
            plainExplanationEs = "Uno de los módulos del vehículo dejó de recibir tramas periódicas CAN de la computadora principal de motor.",
            commonCausesEs = "Falso contacto en tierras de chasis, fusible de alimentación ECM, caída de batería o par trenzado CAN dañado.",
            canDriveAdviceEs = "Inspecciona bornes de batería, tierras y voltaje de módulo antes de reemplazar cualquier computadora."
        )
    )

    fun fallbackForUnknownCode(
        code: String,
        domain: SystemDomain,
        urgency: UrgencyLevel
    ): OfflineDtcDictionaryEntity {
        val baseCode = code.substringBefore('-').uppercase()
        val exact = SEED_ENTRIES.firstOrNull { it.code == baseCode }
        if (exact != null) {
            return exact.copy(code = code.uppercase())
        }

        val domainText = when (domain) {
            SystemDomain.POWERTRAIN -> "Tren motriz (Motor / Transmisión)"
            SystemDomain.CHASSIS -> "Chasis (ABS / Estabilidad / Dirección)"
            SystemDomain.BODY -> "Carrocería / Confort / Seguridad pasiva"
            SystemDomain.NETWORK -> "Red de comunicación multiplexada CAN/LIN"
            SystemDomain.MANUFACTURER_CUSTOM -> "Módulo específico de fabricante"
        }

        val advice = when (urgency) {
            UrgencyLevel.CRITICAL_STOP_NOW ->
                "Detén la unidad en un punto seguro antes de continuar; al recuperar internet el copiloto IA correlacionará este código exacto con tu VIN."
            UrgencyLevel.HIGH_LIMIT_LOAD ->
                "Conduce a baja carga sin forzar el vehículo; al recuperar señal se abrirá el análisis específico de armadora."
            else ->
                "Código resguardado localmente sin conexión; apenas haya red el copiloto IA generará la explicación exacta para tu motor y los pasos de diagnóstico."
        }

        return OfflineDtcDictionaryEntity(
            code = code.uppercase(),
            systemDomain = domain.name.lowercase(),
            defaultUrgency = urgency.name.lowercase(),
            titleEs = "Código $code ($domainText)",
            plainExplanationEs = "Falla registrada por la ECU en el dominio de $domainText (modo sin conexión activo).",
            commonCausesEs = "Requiere cruce con datos en vivo del VIN al reconectar red o revisión de boletín técnico OEM.",
            canDriveAdviceEs = advice
        )
    }
}
