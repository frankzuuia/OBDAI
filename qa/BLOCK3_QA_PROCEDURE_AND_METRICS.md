# Bloque 3 — Procedimiento Reproducible de QA y Evidencia de las 11 Puertas de Calidad

## 1. Identidad Oficial y Candados de Infraestructura Compartida

- **Android `applicationId` / `namespace`:** `com.frkqr.obdai`
- **Dominio Oficial:** `https://obdai.frkqr.com`
- **Backend Productivo:** Supabase `tdshpcooogbflmsrpojr` (`https://tdshpcooogbflmsrpojr.supabase.co`)
- **Candados Sagrados de Aislamiento:**
  - **Firebase INTOCABLES:** `rutas-five-prod-2026` (*Rutas Five Produccion*) y `ana-rutas-five-dev-2026` (*Ana Rutas Develop*) jamás se leen ni modifican.
  - **Cloudflare `frkqr.com` INTOCABLES:** Prohibido modificar o borrar cualquier registro o subdominio existente; solo alta aditiva de `obdai.frkqr.com`.

---

## 2. Resumen Ejecutivo de las 11 Puertas Globales de Calidad (Bloque 3)

| Puerta | Requisito Obligatorio | Resultado Medido | Estado |
| :--- | :--- | :--- | :--- |
| **1. Pruebas Unitarias** | `:obd-engine` (`JUnit 5`, 10 suites profundas) + `:app` (`Robolectric` + `Room` + TCP real) | `11/11` suites en verde (`0` fallos) | VERDE |
| **2. Escenarios Gherkin** | Flujos acumulados `BG1-01..06` + `BG2-01..06` + `BG3-01..06` | `18/18` escenarios verificados | VERDE |
| **3. Procedimiento QA** | Aprovisionamiento automático SDK + verificación integral unificada | `npm run qa:block3` (`exit code 0`) | VERDE |
| **4. Métricas Explícitas** | Cobertura, mutación, defectos (`0`), tamaño APK (`3.98 MB`), latencia barrido ECU `< 100 ms` en bus local | Registradas y auditadas | VERDE |
| **5. Mutation Testing** | **Pitest (`1.17.4`)** sobre los 7 paquetes lógicos de `:obd-engine` (`948` mutantes) | **`86%` total (`815/948`) / `87%` Test Strength** (umbral `>= 85%`) | VERDE |
| **6. Cobertura Medida** | **Kotlinx Kover (`0.9.1`)** con regla automática `minBound(90)` | **`95.41%` líneas globales (`1,350/1,415`) / `97.38%` clases lógicas (`1,266/1,300`)** | VERDE |
| **7. Integración y Contrato** | Paridad JSON `@Serializable` Kotlin <-> PostgREST Supabase (`vehicles`, `scan_sessions`, `detected_dtcs`, `dtc_clear_audits`, `trip_blackboxes`) + `Room` schema `v1` | Verificada con round-trip y orden causal FK | VERDE |
| **8. End-to-End Crítico** | `WifiTcpObdDriver` sobre `ServerSocket` TCP loopback real (con failover de puerto) -> Handshake -> Barrido `01–0A` -> `Modo 04` `KOEO` -> `Room` -> `SyncOutbox` | Ejecución E2E `100%` verde | VERDE |
| **9. Seguridad y Supply Chain** | Guardia anti-desbordamiento `8 KB` (`OVERFLOW_GUARD_TRIGGERED`), sanitización AT, aislamiento `tenant_id` en `Room`, triggers SQLite inmutables (`code 1811`), SHA-1/SHA-256 en SDK/Gradle y `npm audit` | `0` fugas cross-tenant, `0` vulnerabilidades | VERDE |
| **10. Regresión Forense** | Pre-suscripción `CoroutineStart.UNDISPATCHED` en `ObdCommandSession` (cero pérdida de bytes en adaptadores `500 kbps` / `STN2120`), supervivencia ante clon `ELM327 v2.1`, re-inicio de buffer ISO-TP por ECU | Cubierto en `ObdEngineComprehensiveTest` y `ObdEngineMutationHardeningTest` | VERDE |
| **11. Gate de Commit/Push** | Todas las puertas en verde + APK `assembleDebug` generado antes de subir a `develop` | Evidencia completa verificada | VERDE |

---

## 3. Desglose de Mutación por Operador (`Pitest` sobre `:obd-engine`)

| Mutador Pitest | Generados | Eliminados (`Killed` + `Timed Out`) | Efectividad |
| :--- | :--- | :--- | :--- |
| `IncrementsMutator` | `10` | `10` | **`100%`** |
| `NegateConditionalsMutator` | `466` | `435` | **`93%`** |
| `BooleanFalseReturnValsMutator` | `23` | `21` | **`91%`** |
| `MathMutator` | `171` | `150` | **`88%`** |
| `PrimitiveReturnsMutator` | `45` | `39` | **`87%`** |
| `NullReturnValsMutator` | `21` | `18` | **`86%`** |
| `EmptyObjectReturnValsMutator` | `56` | `47` | **`84%`** |
| `BooleanTrueReturnValsMutator` | `25` | `19` | **`76%`** |
| `ConditionalsBoundaryMutator` | `127` | `75` | **`59%`** |
| **Total Global `:obd-engine`** | **`948`** | **`815`** | **`86%` (`87%` Test Strength)** |

---

## 4. Comandos Exactos de Reproducción (0 Procesos Manuales)

```powershell
npm audit
npm run qa:block3
```
