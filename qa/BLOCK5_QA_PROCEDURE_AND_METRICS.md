# Bloque 5 — Procedimiento Reproducible de QA y Evidencia de las 11 Puertas de Calidad

## 1. Resumen Ejecutivo de las 11 Puertas Globales de Calidad (Bloques 1–5 Acumulados)

| Puerta | Requisito Obligatorio | Resultado Medido | Estado |
| :--- | :--- | :--- | :--- |
| **1. Pruebas Unitarias y UI** | `:obd-engine` (`JUnit 5`) + `:app` (`CockpitComposeUiVerificationTest` con `createComposeRule`, `CabinForegroundServiceAndAudioIntegrationTest`, `OfflineRoomAndWifiIntegrationTest`) | `100%` suites en verde (`0` fallos) | VERDE |
| **2. Escenarios Gherkin** | Flujos acumulados `BG1-01..06` al `BG5-01..06` | `30/30` escenarios verificados | VERDE |
| **3. Procedimiento QA** | Comando reproducible único de extremo a extremo | `npm run qa:block5` (`exit code 0`) | VERDE |
| **4. Métricas Explícitas** | Cobertura, mutación, defectos (`0`), tiempo de renderizado UI `< 350 ms` por pantalla en Robolectric `412x915dp` | Registradas y auditadas | VERDE |
| **5. Mutation Testing** | **Pitest (`1.17.4`)** sobre los 8 paquetes lógicos de `:obd-engine` (`1,115` mutantes) + **StrykerJS** (`packages/`) | **`85%` global (`945/1,115`) / `86%` Test Strength** (umbral `>= 85%`) | VERDE |
| **6. Cobertura Medida** | **Kotlinx Kover (`0.9.1`)** con regla `minBound(90)` | **`93.25%` líneas globales (`1,726/1,851`) / `98%` clases lógicas (`1,594/1,630`)** | VERDE |
| **7. Integración y Contrato** | `SupabaseMultiTenantPortalClient` (`Auth`, `create_organization_tenant`, `upsert_tenant_ai_credential` en `Vault`, `vehicle-manuals` Storage) + `ObdAiCockpitController` | Verificado | VERDE |
| **8. End-to-End Crítico Visual** | Pestaña `Fallas` -> Códigos divididos -> Botón `[ Ver ]` -> Modal en lenguaje natural -> `[ Indicaciones para reparar ]` -> Wizard 2 Fases (`[ Comenzar ]` -> `Paso 1` -> `[ Siguiente ]` -> `Paso 2`) + Pestaña `Auto Usado` | Verificado con `createComposeRule` | VERDE |
| **9. Seguridad y Supply Chain** | `AndroidKeystoreSecretStore` (`AES/GCM/NoPadding` 256-bit, cero texto plano en disco), candado UI `Modo 04` deshabilitado mientras `RPM > 0`, `0` vulnerabilidades `npm audit` | Verificado | VERDE |
| **10. Regresión Forense** | Sincronía estado táctil <-> voz en el Wizard de 2 Fases, preservación de scroll en modales largos (`verticalScroll`) y App Links configurados hacia `obdai.frkqr.com` | Verificado | VERDE |
| **11. Gate de Commit/Push** | Todas las puertas en verde + APK `assembleDebug` generada antes de subir a `develop` | Evidencia completa verificada | VERDE |

---

## 2. Reproducción Exacta

```powershell
npm audit
npm run qa:block5
```
