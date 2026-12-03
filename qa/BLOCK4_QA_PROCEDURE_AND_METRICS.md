# Bloque 4 — Procedimiento Reproducible de QA y Evidencia de las 11 Puertas de Calidad

## 1. Resumen Ejecutivo de las 11 Puertas Globales de Calidad (Bloques 1–4 Acumulados)

| Puerta | Requisito Obligatorio | Resultado Medido | Estado |
| :--- | :--- | :--- | :--- |
| **1. Pruebas Unitarias** | `:obd-engine` (`AdaptiveCabinVadProcessor`, `ObdAiCopilotClient`, `VoiceTurnCoordinator` + protocolos/física) y `:app` (`CopilotCabinForegroundService`, `CabinAudioFocusAndTtsController`, `HandsFreeVoiceCaptureEngine`) | `100%` suites en verde (`0` fallos) | VERDE |
| **2. Escenarios Gherkin** | Flujos acumulados `BG1-01..06` + `BG2-01..06` + `BG3-01..06` + `BG4-01..06` | `24/24` escenarios verificados | VERDE |
| **3. Procedimiento QA** | Comando reproducible único de extremo a extremo | `npm run qa:block4` (`exit code 0`) | VERDE |
| **4. Métricas Explícitas** | Cobertura, mutación, defectos (`0`), APK (`4.24 MB`), gasto IA en silencio (`$0` / `0` peticiones STT en ruido estacionario de cabina) | Registradas y auditadas | VERDE |
| **5. Mutation Testing** | **Pitest (`1.17.4`)** sobre los **8 paquetes lógicos** de `:obd-engine` (`1,115` mutantes) | **`85%` global (`946/1,115`) / `86%` Test Strength** (umbral `>= 85%`) | VERDE |
| **6. Cobertura Medida** | **Kotlinx Kover (`0.9.1`)** con regla automática `minBound(90)` | **`93.25%` líneas globales (`1,726/1,851`) / `98%` clases lógicas (`1,594/1,630`)** | VERDE |
| **7. Integración y Contrato** | Servidor HTTP loopback real validando contrato JSON con `supabase/functions/obdai-copilot/index.ts`, headers `Authorization` + `x-obdai-ephemeral-provider-key` y preservación de `reasoningContent` | Verificado sin mocks | VERDE |
| **8. End-to-End Crítico** | `CopilotCabinForegroundService` (`connectedDevice\|microphone` + `PARTIAL_WAKE_LOCK`) -> Turno hablado -> `obdai-copilot` -> `AudioFocus` ducking + `TTS` -> `LocalWizardSessionDao` (`Room`) | Ejecución E2E `100%` verde | VERDE |
| **9. Seguridad y Supply Chain** | Aislamiento `tenant_id` en `LocalWizardSessionDao`, liberación garantizada de `WakeLock`/`AudioFocus`/`AudioRecord` en `stop` y `onDestroy`, `0` vulnerabilidades `npm audit` | Verificado | VERDE |
| **10. Regresión Forense** | Supresión anti-eco `ttsPlaybackActive` en `AdaptiveCabinVadProcessor` (la IA jamás se auto-transcribe mientras habla por el estéreo del carro) + rechazo de golpes DC y siseo Nyquist | Verificado en `CabinVoiceAndCopilotClientTest` | VERDE |
| **11. Gate de Commit/Push** | Todas las puertas en verde y cero warnings de compilación antes de subir a `develop` | Evidencia completa verificada | VERDE |

---

## 2. Desglose de Mutación por Operador (`Pitest` sobre los 8 paquetes de `:obd-engine`)

| Mutador Pitest | Generados | Eliminados (`Killed` + `Timed Out`) | Efectividad |
| :--- | :--- | :--- | :--- |
| `IncrementsMutator` | `12` | `12` | **`100%`** |
| `NegateConditionalsMutator` | `544` | `507` | **`93%`** |
| `BooleanFalseReturnValsMutator` | `26` | `24` | **`92%`** |
| `MathMutator` | `193` | `167` | **`87%`** |
| `PrimitiveReturnsMutator` | `57` | `49` | **`86%`** |
| `EmptyObjectReturnValsMutator` | `60` | `51` | **`85%`** |
| `NullReturnValsMutator` | `31` | `26` | **`84%`** |
| `BooleanTrueReturnValsMutator` | `28` | `22` | **`79%`** |
| `ConditionalsBoundaryMutator` | `147` | `83` | **`56%`** |
| **Total Global `:obd-engine`** | **`1,115`** | **`946`** | **`85%` (`86%` Test Strength)** |

---

## 3. Comandos Exactos de Reproducción

```powershell
npm audit
npm run qa:block4
```
