# AGENTS.md — Guía operativa para asistentes y colaboradores en Nuvox

Este archivo define las reglas obligatorias de compilación, arquitectura y resguardo de archivos sensibles para el repositorio nuvox-project/Nuvox (licencia GPL-3.0).

## 1. Estructura de módulos
- :core — Lógica compartida Kotlin (YTMusicApi, SessionStorage, YouTubeAccountApi, modelos de datos).
- :android-shared — Implementaciones compartidas de Android (AndroidSessionStorage, utilidades de seguridad).
- :app — Nuvox Android (cliente principal de música/podcasts/audiolibros).
- :app-tube — NuvoxTube (cliente de video estilo LibreTube, Media3/ExoPlayer, SponsorBlock, multi-cuenta).
- :desktop — Nuvox Desktop (Compose Multiplatform para Windows x64, libmpv / VLCJ, empaquetado .msi).

Las versiones vigentes de cada módulo se sincronizan en version.json en la raíz.

## 2. Entorno y reglas de build (Windows PowerShell 5.1)
- JDK obligatorio: JDK 17. Verificar JAVA_HOME antes de correr Gradle si hay múltiples JDK instalados.
- Encoding: Guardar siempre archivos .kt, .md, .json y .ps1 en UTF-8 sin BOM.
- Android (:app y :app-tube): .\gradlew :app:assembleDebug y .\gradlew :app-tube:assembleDebug
- Desktop Windows x64 (.msi):
  1. Preparar runtime: .\desktop\prepare-windows-runtime.ps1
  2. Empaquetar MSI: .\gradlew :desktop:packageMsi --no-configuration-cache
  3. Mantener -Dfile.encoding=UTF-8 en las jvmArgs del empaquetado MSI.

## 3. Archivos restringidos y sensibles (NO leer, modificar ni commitear)
- keystore.properties y cualquier .jks / .keystore / .env / credenciales locales: prohibido incluirlos en commits, logs o respuestas.
- SongClassifier.kt: archivo estrictamente protegido. No inspeccionar, no leer, no refactorizar ni modificar bajo ninguna circunstancia.
- Datos de sesión y cookies: nunca hardcodear cookies ni tokens en código o tests.

## 4. Buenas prácticas de Git y releases
- Revisar git status -s y git diff --staged antes de commitear.
- Mantener version.json alineado con los tags: :app (/releases/latest), :desktop (/releases/tag/desktop-vX.Y.Z), :app-tube (/releases/tag/tube-vX.Y.Z).