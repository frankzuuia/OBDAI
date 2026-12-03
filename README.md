# obdAI — Enterprise Multi-Tenant Automotive Diagnostic Copilot

Plataforma Multi-Tenant de diagnóstico automotriz asistido por IA (Talleres Mecánicos, Flotillas y Conductores) con compatibilidad universal de escáneres OBD-II/UDS (`Bluetooth Classic SPP`, `BLE Multi-UUID`, `Wi-Fi TCP`, `USB-OTG`), física termodinámica antialertas falsas, voz manos libres con pantalla bloqueada en Android y orquestación multi-modelo BYOK (`Gemini`, `Claude`, `OpenAI`, `DeepSeek`, `Qwen`, `MiniMax`, `OpenRouter` + `SerpApi`/`Serper.dev`).

## Estructura del Monorepo

- `packages/obd-core/`: Contratos multi-tenant, decodificador binario SAE J1979 / J2012 / ISO-TP / Modo `$06` / UDS `0x19`/`0x14`, huella universal de escáneres y motor termodinámico (`VE%`, matriz `STFT+LTFT`, estados `KOEO/ClosedLoop/DFCO`, BMS).
- `supabase/migrations/`: Migraciones SQL versionadas (`PostgreSQL 17`, `pgvector`, `supabase_vault`, `RLS` estricto por `tenant_id` y roles RBAC).
- `supabase/functions/`: Orquestador Serverless con Tool Calling Nativo, BYOK y adaptador de búsqueda web.
- `android/`: Aplicación nativa Android (`Kotlin + Jetpack Compose` + `ForegroundService` de cabina con pantalla bloqueada).
- `qa/`: Escenarios Gherkin, pruebas de integración/seguridad `RLS` reales contra Supabase, mutation testing y reportes de calidad.

## Identidad de Aplicación y Candados Sagrados de Aislamiento en Producción

- **Android `applicationId` / `namespace`:** `com.frkqr.obdai`
- **Dominio Oficial del Proyecto:** `https://obdai.frkqr.com` (Cloudflare)
- **Backend Oficial:** Supabase Project `tdshpcooogbflmsrpojr` (`https://tdshpcooogbflmsrpojr.supabase.co`)
- **Candados Estrictos de Infraestructura Compartida (PROHIBIDO TOCAR):**
  1. **Firebase:** Los proyectos productivos existentes `Rutas Five Produccion` (`rutas-five-prod-2026`) y `Ana Rutas Develop` (`ana-rutas-five-dev-2026`) son **100% INTOCABLES** (prohibido leer, modificar o eliminar cualquier recurso en ellos). `obdAI` únicamente utilizará un proyecto Firebase **nuevo y 100% aislado**.
  2. **Cloudflare (`frkqr.com`):** **Prohibido modificar, editar o eliminar** cualquier registro DNS, Worker, Page o subdominio existente en `frkqr.com`. Únicamente está permitido crear de forma aditiva y aislada el subdominio `obdai.frkqr.com`.

## Flujo de Ramas Git

- `main`: Producción protegida.
- `develop`: Desarrollo activo (todo cambio entra primero en `develop` tras aprobar las 11 puertas globales de calidad).
