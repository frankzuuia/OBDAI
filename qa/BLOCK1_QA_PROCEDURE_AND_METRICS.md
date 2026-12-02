# Bloque 1 — Procedimiento Reproducible de QA y Evidencia de Puertas de Calidad

## 1. Resumen Ejecutivo de las 11 Puertas Globales de Calidad

| Puerta | Requisito Obligatorio | Resultado Medido | Estado |
| :--- | :--- | :--- | :--- |
| **1. Pruebas Unitarias** | Lógica de dominio, protocolos OBD-II/UDS, BLE GATT y termodinámica | `20/20` tests en `14 ms` (`0` fallos) | VERDE |
| **2. Escenarios Gherkin** | Flujos Multi-Tenant, casos límite, clones `v2.1`, `Modo 04` y física | `6/6` escenarios verificados (`BG1-01` a `BG1-06`) | VERDE |
| **3. Procedimiento QA** | Comando reproducible único con evidencia determinista | `npm run qa:block1` (`exit code 0`) | VERDE |
| **4. Métricas Explícitas** | Cobertura, mutación, defectos, latencia cloud `p50`/`p95` y supply chain | `p50 = 147.10 ms`, `p95 = 161.56 ms`, `0` defectos | VERDE |
| **5. Mutation Testing** | StrykerJS sobre los 4 módulos críticos (`859` mutantes instrumentados) | **`89.26%` total / `90.06%` cubierto** (umbral `>= 85%`) | VERDE |
| **6. Cobertura Medida** | V8 Coverage sobre rutas críticas de protocolos y física | **`98.79%` Stmts / `94.66%` Branch / `100%` Funcs / `98.70%` Lines** | VERDE |
| **7. Integración y Contrato** | PostgreSQL 17 real (`tdshpcooogbflmsrpojr`), `types` autogenerados | `database.types.ts` sincronizado + `6` migraciones limpias | VERDE |
| **8. End-to-End Crítico** | Auto-tenant signup, RBAC, `pgvector` HNSW, Storage PDF, concurrencia | `5/5` recorridos reales E2E en verde (`7.55 s`) | VERDE |
| **9. Seguridad y Supply Chain** | RLS cruzado (`Taller Alfa` vs `Taller Beta`), `Vault` cero texto plano, `npm audit` | `0` fugas cruzadas, `0` vulnerabilidades `npm audit`, `0` funciones `anon` expuestas | VERDE |
| **10. Regresión Forense** | Clones `ELM327 v2.1`, intercalado `7E8`/`7E9`, BMS `12.5V`, `DFCO`, bulk JSONB | Cubierto en `obd-core.test.ts` + `Migration 06` | VERDE |
| **11. Gate de Commit/Push** | Evidencia completa antes de subir a `develop` | Aprobado con evidencia verificable | VERDE |

---

## 2. Desglose de Cobertura y Mutación por Módulo Crítico (`packages/obd-core`)

| Módulo | % Statements | % Branches | % Functions | % Lines | % Mutation Score (Covered) |
| :--- | :--- | :--- | :--- | :--- | :--- |
| `vin-signature.ts` | `100.00%` | `95.34%` | `100.00%` | `100.00%` | **`96.38%`** |
| `scanner-fingerprint.ts` | `100.00%` | `100.00%` | `100.00%` | `100.00%` | **`92.20%`** |
| `thermodynamics.ts` | `100.00%` | `97.82%` | `100.00%` | `100.00%` | **`89.58%`** |
| `obd-protocol-decoder.ts` | `97.41%` | `89.88%` | `100.00%` | `97.14%` | **`85.66%`** |
| **Global `obd-core`** | **`98.79%`** | **`94.66%`** | **`100.00%`** | **`98.70%`** | **`90.06%`** (`89.26%` total) |

---

## 3. Procedimiento Paso a Paso para Reproducir QA Localmente

1. Configurar `.env` en la raíz a partir de `.env.example` con las llaves públicas del proyecto Supabase (`tdshpcooogbflmsrpojr`) y `OBDAI_QA_PASSWORD`.
2. Instalar dependencias verificando cadena de suministro limpia:
   ```powershell
   npm install
   npm audit
   ```
3. Ejecutar la batería completa de puertas del Bloque 1:
   ```powershell
   npm run qa:block1
   ```
   Este comando ejecuta en orden estricto:
   - `npm run typecheck` (`tsc --noEmit`)
   - `npm run test:coverage` (Vitest + V8 Coverage con umbrales bloqueantes)
   - `npm run test:mutation` (StrykerJS sobre `859` mutantes con umbral bloqueante `85%`)
   - `npm run test:gherkin` (Trazabilidad de escenarios Gherkin `BG1-01..BG1-06`)
   - `npm run test:integration` (Pruebas reales HTTPS contra Auth, PostgREST RLS, `Supabase Vault`, Storage `vehicle-manuals` y `pgvector` HNSW)
