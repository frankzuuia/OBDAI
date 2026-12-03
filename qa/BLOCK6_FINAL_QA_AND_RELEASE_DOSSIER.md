# Bloque 6 Final — Dossier Ejecutivo de Calidad E2E (Bloques 1–6) y Entrega de APK Firmada

## 1. Certificado Criptográfico y Artefacto Oficial de Producción (`v1.0.0`)

- **Identificador Android (`applicationId`):** `com.frkqr.obdai`
- **Dominio Oficial del Proyecto:** `https://obdai.frkqr.com`
- **Backend Multi-Tenant en Vivo:** `https://tdshpcooogbflmsrpojr.supabase.co` (`obdai-copilot` `ACTIVE`)
- **Archivo APK Firmado Local:** `android/app/build/outputs/apk/release/obdAI-v1.0.0-release.apk` (`11.64 MB`)
- **Hash Binario `SHA-256` del APK:** `067bea7efdc9cdb256ee4df5a22611bd37f3f330ef5b6bc3fc49338b15afc3e0`
- **Esquemas de Firma Verificados (`apksigner`):** `APK Signature Scheme v2 = true`, `APK Signature Scheme v3 = true` (`RSA 4096-bit`)
- **Huella `SHA-256` del Certificado de Producción:**
  `32:2B:98:28:9A:D4:2E:48:2E:29:DD:B7:BD:56:59:67:A2:90:57:CA:10:F4:E6:DC:0A:A7:FE:81:DB:FE:C8:D0`

---

## 2. Candados Sagrados de Aislamiento Verificados por Prueba Automatizada (`BG6-04`)

1. **Firebase (`figodidi@gmail.com`):** `qa/scripts/provision-firebase-obdai-isolated.ps1` bloquea por código cualquier lectura o escritura sobre `rutas-five-prod-2026` y `ana-rutas-five-dev-2026`.
2. **Cloudflare (`frkqr.com`):** `qa/scripts/deploy-cloudflare-obdai-only.ps1` y `portal-cloudflare/wrangler.jsonc` bloquean cualquier hostname distinto a `obdai.frkqr.com`, dejando el 100% de tus subdominios existentes intactos.

---

## 3. Matriz Acumulada de las 11 Puertas Globales de Calidad (`Bloques 1–6`)

| Puerta | Requisito Global | Evidencia Medida Final | Estado |
| :--- | :--- | :--- | :--- |
| **1. Pruebas Unitarias** | `obd-core` + `ai-orchestrator` + `portal-cloudflare` (`37/37` Vitest) + Android `:obd-engine` y `:app` (`JUnit 5` + `Robolectric` + `Compose`) | `100%` en verde (`0` fallos) | VERDE |
| **2. Escenarios Gherkin** | Matriz acumulada `BG1-01..06` hasta `BG6-01..06` | **`36/36` escenarios verificados** | VERDE |
| **3. Procedimiento QA** | Comando maestro reproducible único | `npm run qa:block6` (`exit code 0`, `91` tareas) | VERDE |
| **4. Métricas Explícitas** | Cobertura, mutación, defectos (`0`), tamaño APK Release (`11.64 MB`), gasto IA en silencio (`$0`) | Auditadas por bloque (`BLOCK1`..`BLOCK6`) | VERDE |
| **5. Mutation Testing Real** | **StrykerJS** (`2,255` mutantes TS) + **Pitest** (`1,115` mutantes Kotlin) | **`85.66%` TS (`86.99%` cubierto)** y **`85%` Kotlin (`86%` Test Strength)** | VERDE |
| **6. Cobertura Medida** | **V8 Coverage** (TS) + **Kotlinx Kover** (Android) | **`99.84%` TS** y **`93.25%` global / `98%` lógica Android** | VERDE |
| **7. Integración y Contrato** | Supabase `PostgreSQL 17` + `Vault` + `Storage` + `obdai-copilot` + `Room` + `DirectApkOtaUpdater` + `assetlinks.json` | Verificado de punta a punta | VERDE |
| **8. End-to-End Crítico** | Multi-Tenant RLS en vivo + Decodificación NHTSA + Escaneo TCP/Multi-ECU + Borrado Seguro `Modo 04` + Voz en Pantalla Bloqueada + UI Compose | `10/10` suites cloud/guardrails + suites Android en verde | VERDE |
| **9. Seguridad y Supply Chain** | `0` warnings `anon` en Supabase Security Advisor, `AES-256-GCM` Keystore, `RSA-4096` APK V2/V3, `0` vulnerabilidades en `npm audit` | Verificado | VERDE |
| **10. Regresión Forense** | Pre-suscripción `UNDISPATCHED` anti-pérdida de bytes `500 kbps`, modo supervivencia clon `ELM327 v2.1`, preservación `reasoning_content`, anti-eco `TTS` | Verificado | VERDE |
| **11. Gate de Commit/Release** | Todo en verde en `develop` (sin tocar `main`) y APK firmada publicada | Evidencia completa verificada | VERDE |

---

## 4. Comandos de Reproducción Integral y Despliegue Portal

```powershell
# Ejecutar las 11 puertas globales completas (Cloud + TypeScript + Android Release APK)
npm audit
npm run qa:block6

# Publicar únicamente el portal aislado obdai.frkqr.com en Cloudflare (tras npx wrangler login)
powershell -NoProfile -ExecutionPolicy Bypass -File qa/scripts/deploy-cloudflare-obdai-only.ps1
```
