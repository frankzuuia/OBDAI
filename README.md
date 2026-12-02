# obdAI — Enterprise Multi-Tenant Automotive Diagnostic Copilot

Plataforma Multi-Tenant de diagnóstico automotriz asistido por IA (Talleres Mecánicos, Flotillas y Conductores) con compatibilidad universal de escáneres OBD-II/UDS (`Bluetooth Classic SPP`, `BLE Multi-UUID`, `Wi-Fi TCP`, `USB-OTG`), física termodinámica antialertas falsas, voz manos libres con pantalla bloqueada en Android y orquestación multi-modelo BYOK (`Gemini`, `Claude`, `OpenAI`, `DeepSeek`, `Qwen`, `MiniMax`, `OpenRouter` + `SerpApi`/`Serper.dev`).

## Estructura del Monorepo

- `packages/obd-core/`: Contratos multi-tenant, decodificador binario SAE J1979 / J2012 / ISO-TP / Modo `$06` / UDS `0x19`/`0x14`, huella universal de escáneres y motor termodinámico (`VE%`, matriz `STFT+LTFT`, estados `KOEO/ClosedLoop/DFCO`, BMS).
- `supabase/migrations/`: Migraciones SQL versionadas (`PostgreSQL 17`, `pgvector`, `supabase_vault`, `RLS` estricto por `tenant_id` y roles RBAC).
- `supabase/functions/`: Orquestador Serverless con Tool Calling Nativo, BYOK y adaptador de búsqueda web.
- `android/`: Aplicación nativa Android (`Kotlin + Jetpack Compose` + `ForegroundService` de cabina con pantalla bloqueada).
- `qa/`: Escenarios Gherkin, pruebas de integración/seguridad `RLS` reales contra Supabase, mutation testing y reportes de calidad.

## Flujo de Ramas Git

- `main`: Producción protegida.
- `develop`: Desarrollo activo (todo cambio entra primero en `develop` tras aprobar las 11 puertas globales de calidad).
