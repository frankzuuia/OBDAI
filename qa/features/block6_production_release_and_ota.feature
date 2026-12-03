# language: es
Característica: Firma Criptográfica de APK Directa de Producción (RSA-4096 V2/V3), Actualizador OTA Propio, Portal Aislado obdai.frkqr.com y Cierre Global E2E
  Como dueño y operador de la plataforma obdAI
  Quiero distribuir una APK directa firmada criptográficamente sin depender de Google Play, hospedada en obdai.frkqr.com sin alterar ningún otro proyecto o subdominio existente
  Para instalar y actualizar obdAI en cualquier teléfono Android de forma inmediata, segura y verificada con SHA-256

  Escenario: BG6-01 Generación de Keystore Privado RSA-4096 y Firma APK V2/V3 Verificada con apksigner
    Dado el almacén criptográfico privado local fuera de Git (~/.obdai-keystore/obdai-release-signing.jks)
    Cuando Gradle ejecuta assembleRelease para com.frkqr.obdai v1.0.0
    Entonces produce un paquete APK firmado con esquemas V1, V2 y V3 cuya autenticidad y certificado SHA-256 pasan apksigner verify sin errores

  Escenario: BG6-02 Verificador Integrado de Actualizaciones Directas OTA con Guardia de Identidad y Checksum SHA-256
    Dado DirectApkOtaUpdater consultando https://obdai.frkqr.com/version.json desde el teléfono Android
    Cuando el servidor publica un versionCode mayor al instalado con applicationId com.frkqr.obdai sobre HTTPS
    Entonces detecta la actualización disponible, rechaza cualquier manifiesto ajeno o sin HTTPS y valida la huella SHA-256 exacta del binario descargado

  Escenario: BG6-03 Portal Cloudflare Aislado en obdai.frkqr.com con Descarga Directa, version.json y Digital Asset Links
    Dado el Worker obdai-frkqr-portal configurado exclusivamente con custom_domain obdai.frkqr.com sin tocar ningún otro registro de frkqr.com
    Cuando recibe peticiones hacia /, /download, /version.json y /.well-known/assetlinks.json
    Entonces responde con cabeceras HSTS/nosniff, publica la huella SHA-256 oficial de com.frkqr.obdai y entrega el instalador firmado de producción

  Escenario: BG6-04 Candado Inquebrantable de Intocabilidad sobre Proyectos Existentes en Firebase y Subdominios de Cloudflare
    Dado los scripts automatizados de aprovisionamiento del Bloque 6
    Cuando validan la lista de recursos destino antes de ejecutar cualquier alta
    Entonces bloquean por código cualquier operación que mencione rutas-five-prod-2026, ana-rutas-five-dev-2026 o cualquier subdominio de frkqr.com distinto a obdai.frkqr.com

  Escenario: BG6-05 Salud de Seguridad Cloud en Vivo (Supabase Security Advisor = 0 Warnings Expuestos a Anon)
    Dado el proyecto productivo tdshpcooogbflmsrpojr en Supabase con 19 tablas RLS, Vault y la Edge Function obdai-copilot activa
    Cuando se ejecuta la auditoría de seguridad y pruebas de aislamiento multi-tenant en vivo
    Entonces confirma 0 vulnerabilidades de exposición anónima, bloqueo 403 cruzado entre talleres y operación activa de obdai-copilot

  Escenario: BG6-06 Auditoría Acumulada de las 11 Puertas Globales de Calidad en los 6 Bloques (36/36 Escenarios Gherkin)
    Dado el monorepo completo obdAI (TypeScript obd-core + ai-orchestrator + Edge Function + Portal Worker + Android Kotlin :obd-engine y :app)
    Cuando corre la suite maestra de verificación integral
    Entonces aprueba compilación estricta, 36/36 escenarios Gherkin, cobertura >= 90%, mutation testing real >= 85% (StrykerJS + Pitest), 0 vulnerabilidades npm audit y APK Release firmada lista para instalación física
