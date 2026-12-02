# language: es
Característica: Orquestador Cognitivo Serverless, BYOK Multi-IA, Tool Calling Nativo y Búsqueda Web (Bloque 2)
  Como plataforma Enterprise obdAI
  Quiero orquestar los 7 proveedores BYOK usando exclusivamente Tool Calling Nativo, física real y caché inteligente
  Para diagnosticar vehículos con precisión de maestro mecánico sin truncamientos ni alertas falsas

  Escenario: BG2-01 Adaptador universal BYOK para 7 proveedores con preservación de pensamiento intermedio
    Dado que el usuario configura cualquiera de los proveedores "gemini", "claude", "openai", "deepseek", "qwen", "minimax" u "openrouter"
    Cuando el modelo emite razonamiento intermedio ("reasoning_content" o "extra_content") junto con llamadas a herramientas
    Entonces el adaptador conserva íntegros los bloques de razonamiento en el historial y omite límites artificiales bajos de salida

  Escenario: BG2-02 Recuperación técnica automática ante truncamiento por límite físico del modelo
    Dado un turno narrativo donde el proveedor reporta causa real de terminación por longitud ("length" o "max_tokens")
    Cuando "invokeByokLlmTurn" detecta el truncamiento sin llamadas pendientes a herramientas
    Entonces solicita continuación técnica exacta concatenando los segmentos sin duplicar efectos secundarios

  Escenario: BG2-03 Buscador automotriz desacoplado SerpApi -> Serper.dev -> Tavily con caché SHA-256 primero
    Dada una consulta técnica automotriz o de video opcional en YouTube
    Cuando existe una entrada vigente en "automotive_search_cache" bajo la misma llave canónica SHA-256
    Entonces responde desde caché a costo cero incluso si se cambia el proveedor entre "serpapi" y "serper"

  Escenario: BG2-04 Decodificación real de VIN contra NHTSA vPIC e hidratación anónima de catálogo
    Dado un VIN válido de 17 caracteres leído en Modo 09 PID 02
    Cuando no existe aún su descriptor "WMI+VDS+Año" en "powertrain_catalog"
    Entonces consulta NHTSA vPIC, extrae marca, modelo, año, cilindrada y tipo de ignición y lo guarda sin los dígitos de serie 12 al 17

  Escenario: BG2-05 Orquestación multi-ronda con las 7 Tools Nativas del mecánico cuántico
    Dada una sesión con telemetría cruda y códigos divididos
    Cuando el LLM invoca "compute_live_physics_and_audit", "publish_dtc_explanation_modal", "manage_two_phase_repair_wizard" y "request_mode04_clear_gate"
    Entonces el orquestador entrega cálculos termodinámicos exactos, persiste el Modal [Ver], estructura Fase 1 Diagnóstico -> Fase 2 Reparación con voz y exige confirmación humana para Modo 04

  Escenario: BG2-06 Seguridad Multi-Tenant y E2E real contra la Edge Function desplegada obdai-copilot
    Dada la función serverless "obdai-copilot" activa en Supabase
    Cuando "Taller Beta" intenta invocarla sobre el "tenantId" de "Taller Alfa" recibe bloqueo HTTP 403
    Y cuando "Taller Alfa" solicita decodificar un VIN real en "decode_vin_direct" recibe el expediente NHTSA real y la segunda consulta responde desde caché
