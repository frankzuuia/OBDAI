# language: es
Característica: Cimientos Multi-Tenant, Escáneres Universales y Física Automotriz (Bloque 1)
  Como plataforma Enterprise obdAI para Talleres Mecánicos, Flotillas y Conductores
  Quiero aislar criptográficamente cada organización y procesar tramas OBD-II/UDS con física real
  Para garantizar cero fugas de datos entre clientes y cero alertas falsas de diagnóstico

  Escenario: BG1-01 Aprovisionamiento automático cero procesos manuales al registrar usuario
    Dado un usuario nuevo que se registra en autenticación de obdAI
    Cuando se inserta su cuenta en el sistema
    Entonces se crea automáticamente su perfil, su tenant personal y su membresía como "owner"

  Escenario: BG1-02 Aislamiento absoluto RLS Multi-Tenant entre Taller Alfa y Taller Beta
    Dado que existen dos organizaciones activas "Taller Alfa" y "Taller Beta"
    Y "Taller Alfa" registra un vehículo privado con sesión de escaneo, códigos divididos, wizard de 2 fases y manual PDF
    Cuando un usuario autenticado de "Taller Beta" intenta leer, modificar o eliminar cualquier registro o vector de "Taller Alfa"
    Entonces PostgreSQL RLS bloquea el acceso devolviendo cero registros sin fuga de información

  Escenario: BG1-03 Bóveda criptográfica BYOK en Supabase Vault con cero texto plano
    Dado que el "owner" de "Taller Alfa" guarda su API Key de "gemini" o "serpapi" mediante el RPC seguro
    Cuando se consulta la tabla pública "tenant_ai_credentials"
    Entonces solo existe la referencia "vault_secret_id" y los últimos 4 caracteres sin exponer jamás la llave completa
    Y ningún rol "anon" ni "authenticated" puede invocar la función interna de desencriptación del orquestador

  Escenario: BG1-04 Control de roles RBAC e inmutabilidad de auditoría de borrado Modo 04
    Dado un miembro con rol "driver" en una flotilla
    Cuando intenta eliminar un vehículo o registrar una auditoría de borrado de códigos Modo 04
    Entonces la política RLS rechaza la operación por permisos insuficientes
    Y cuando un técnico autorizado registra una auditoría Modo 04 con motor apagado RPM 0 y switch KOEO
    Entonces el registro queda persistido de forma inmutable sin permitir UPDATE ni DELETE posterior

  Escenario: BG1-05 Compatibilidad universal BLE GATT y modo supervivencia ante clones ELM327 v2.1
    Dado un escáner BLE con perfil comercial o servicio UART personalizado desconocido
    Cuando el motor de autodescubrimiento inspecciona sus características GATT y respuesta ATI
    Entonces enlaza el par RX/TX correcto e identifica si es un clon "ELM327 v2.1" activando perfil seguro sin colgar la ECU

  Escenario: BG1-06 Separación Multi-ECU ISO-TP y física termodinámica sin alertas falsas
    Dadas tramas CAN simultáneas intercaladas del motor "7E8" y la transmisión "7E9"
    Y lecturas reales de MAF, MAP, IAT, RPM, Fuel Trims y voltaje de alternador inteligente BMS
    Cuando el motor físico procesa la telemetría
    Entonces separa íntegros los mensajes por ECU, calcula Eficiencia Volumétrica VE% exacta y no dispara falsa falla de alternador en ventana BMS ni durante corte DFCO
