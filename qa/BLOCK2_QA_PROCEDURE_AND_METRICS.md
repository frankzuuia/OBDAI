# Bloque 2 — Procedimiento Reproducible de QA y Evidencia de Puertas de Calidad

## 1. Resumen Ejecutivo de las 11 Puertas Globales de Calidad (Bloques 1 + 2 Acumulados)

| Puerta | Requisito Obligatorio | Resultado Medido | Estado |
| :--- | :--- | :--- | :--- |
| **1. Pruebas Unitarias** | `obd-core` + `ai-orchestrator` (7 proveedores BYOK, truncamiento, caché SHA-256, 7 tools) | `34/34` tests en `< 100 ms` (`0` fallos) | VERDE |
| **2. Escenarios Gherkin** | Flujos acumulados `BG1-01..06` + `BG2-01..06` | `12/12` escenarios verificados | VERDE |
| **3. Procedimiento QA** | Ejecución determinista de extremo a extremo | `npm run qa:block2` (`exit code 0`) | VERDE |
| **4. Métricas Explícitas** | Cobertura, mutación, defectos (`0`), Edge Function + NHTSA latencia E2E | `Edge + NHTSA ~1.1s` frío / `< 400ms` caché | VERDE |
| **5. Mutation Testing** | StrykerJS sobre los **8 módulos críticos** (`2,255` mutantes) | **`85.66%` total / `86.99%` cubierto** (umbral `>= 85%`) | VERDE |
| **6. Cobertura Medida** | V8 Coverage sobre los 8 módulos críticos | **`99.84%` Stmts / `93.51%` Branch / `100%` Funcs / `99.83%` Lines** | VERDE |
| **7. Integración y Contrato** | Contratos HTTP OpenAI/Anthropic/MiniMax/Qwen/DeepSeek + SerpApi/Serper/Tavily + NHTSA | Verificados con igualdad profunda (`toEqual`) | VERDE |
| **8. End-to-End Crítico** | Edge Function real `https://tdshpcooogbflmsrpojr.supabase.co/functions/v1/obdai-copilot` | `8/8` tests E2E en la nube (`ACTIVE`) | VERDE |
| **9. Seguridad y Supply Chain** | Bloqueo `401` sin JWT, `403` entre `Taller Beta` y `Taller Alfa`, llaves en `Vault`/Keystore, `npm audit` | `0` fugas, `0` vulnerabilidades `npm audit` | VERDE |
| **10. Regresión Forense** | Preservación `reasoning_content` (MiniMax/DeepSeek) y `thought_signature` (Gemini), auto-continuación por `length`/`max_tokens` | Verificado en `ai-orchestrator.test.ts` | VERDE |
| **11. Gate de Commit/Push** | Todas las puertas en verde antes de subir a `develop` | Evidencia completa verificada | VERDE |

---

## 2. Cobertura y Mutación por Módulo (`obd-core` + `ai-orchestrator`)

| Módulo | % Statements | % Branches | % Functions | % Lines | % Mutation Score (Covered) |
| :--- | :--- | :--- | :--- | :--- | :--- |
| `packages/ai-orchestrator/src/llm-gateway.ts` | `100.00%` | `97.02%` | `100.00%` | `100.00%` | **`85.52%`** |
| `packages/ai-orchestrator/src/search-and-vin.ts` | `100.00%` | `89.21%` | `100.00%` | `100.00%` | **`87.31%`** |
| `packages/ai-orchestrator/src/copilot-tools.ts` | `100.00%` | `90.75%` | `100.00%` | `100.00%` | **`75.14%`** |
| `packages/ai-orchestrator/src/orchestrator-loop.ts` | `100.00%` | `95.83%` | `100.00%` | `100.00%` | **`74.47%`** |
| `packages/obd-core/src/vin-signature.ts` | `100.00%` | `95.34%` | `100.00%` | `100.00%` | **`96.32%`** |
| `packages/obd-core/src/thermodynamics.ts` | `100.00%` | `100.00%` | `100.00%` | `100.00%` | **`95.83%`** |
| `packages/obd-core/src/scanner-fingerprint.ts` | `100.00%` | `100.00%` | `100.00%` | `100.00%` | **`89.72%`** |
| `packages/obd-core/src/obd-protocol-decoder.ts` | `99.13%` | `92.13%` | `100.00%` | `99.04%` | **`87.84%`** |
| **Acumulado Global (8 Módulos)** | **`99.84%`** | **`93.51%`** | **`100.00%`** | **`99.83%`** | **`86.99%` (`85.66%` total)** |

---

## 3. Reproducción Exacta

```powershell
npm audit
npm run qa:block2
```
