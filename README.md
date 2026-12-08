<div align="center">

<img src="docs/logo.png" alt="Logo de Nuvox" width="110" />

# Nuvox

**Cliente open-source y sin anuncios de YouTube, YouTube Music, Podcasts y Audiolibros para Android y Windows.**

[![Licencia GPL-3.0](https://img.shields.io/github/license/nuvox-project/Nuvox?style=for-the-badge&color=2ecc71)](LICENSE)
[![Último Release](https://img.shields.io/github/v/release/nuvox-project/Nuvox?style=for-the-badge&color=1db954&label=Release)](https://github.com/nuvox-project/Nuvox/releases/latest)
[![Descargas](https://img.shields.io/github/downloads/nuvox-project/Nuvox/total?style=for-the-badge&color=3498db&label=Descargas)](https://github.com/nuvox-project/Nuvox/releases)
[![Plataformas](https://img.shields.io/badge/Plataformas-Android%20%7C%20Windows-111111?style=for-the-badge)](https://github.com/nuvox-project/Nuvox/releases)

<br />

<img src="docs/banner-hero.png" alt="Nuvox en Windows y Android" width="900" />

</div>

---

## Ecosistema Nuvox

Nuvox reúne **tres aplicaciones** que comparten un núcleo común en Kotlin (`:core`), pensadas para ofrecer reproducción fluida, sin publicidad y con control total sobre tu experiencia:

| Aplicación | Módulo | Plataforma | Enfoque |
| :--- | :---: | :---: | :--- |
| **Nuvox Android** | `:app` | Android | Música, podcasts, audiolibros, letras sincronizadas y modo karaoke |
| **Nuvox Tube** | `:app-tube` | Android | Cliente de video estilo LibreTube con Media3, SponsorBlock, Shorts y multi-cuenta |
| **Nuvox Desktop** | `:desktop` | Windows x64 | Cliente de escritorio nativo (Compose Multiplatform + libmpv) con música y video |

---

## Características principales

### Nuvox Android (Música, Podcasts y Audiolibros)
- **Sin anuncios y reproducción en segundo plano** con controles nativos y soporte para pantalla apagada.
- **Letras sincronizadas y modo karaoke**, con ajuste manual de sincronización y traducción.
- **Podcasts y Audiolibros** integrados con rankings de Spotify Podcast Charts y seguimiento de progreso.
- **Descargas offline** para escuchar sin conexión y modo filtro para entornos educativos.

### Nuvox Tube (Video)
- **Reproductor Media3 / ExoPlayer** con selección de calidad, velocidad y modo solo audio real.
- **SponsorBlock integrado** para saltar intros, patrocinios y segmentos innecesarios automáticamente.
- **Soporte multi-cuenta** con almacenamiento cifrado de sesiones y cambio rápido entre perfiles.
- **Feed de Shorts inteligente** que mezcla suscripciones y descubrimiento sin repetir creadores seguidos.

### Nuvox Desktop (Windows)
- **Interfaz oscura nativa** en Compose Multiplatform con cola de reproducción, Mix Inteligente y sección Tube.
- **Motor libmpv / VLCJ** de bajo consumo con instalador `.msi` listo para usar en Windows x64.

---

## Capturas de pantalla

### Nuvox Android & Nuvox Tube
![Nuvox Android y Nuvox Tube](docs/screenshots/android-showcase.png)

### Nuvox Desktop (Windows)
![Nuvox Desktop](docs/screenshots/desktop-tube.png)

---

## Descarga e instalación

Todas las versiones oficiales se publican en [**GitHub Releases**](https://github.com/nuvox-project/Nuvox/releases):

- **Nuvox Android (`.apk`):** descargalo desde [**Última versión**](https://github.com/nuvox-project/Nuvox/releases/latest) en la sección **Assets**.
- **Nuvox Tube (`.apk`):** disponible en los releases con etiqueta `tube-v*` dentro de [**Releases**](https://github.com/nuvox-project/Nuvox/releases).
- **Nuvox Desktop (`.msi`):** instalador para Windows x64 disponible en los releases `desktop-v*`.

> En Android, habilitá *"Instalar aplicaciones desconocidas"* si tu navegador o gestor de archivos lo solicita.

---

## Compilar desde el código fuente

**Requisitos:** JDK 17 y Android SDK (para los módulos Android).

    git clone https://github.com/nuvox-project/Nuvox.git
    cd Nuvox

    .\gradlew :app:assembleDebug
    .\gradlew :app-tube:assembleDebug

    .\desktop\prepare-windows-runtime.ps1
    .\gradlew :desktop:packageMsi --no-configuration-cache

Para reglas de arquitectura y flujo de trabajo del repositorio, consultá [`AGENTS.md`](AGENTS.md).

---

## Aviso legal

Nuvox es un proyecto independiente de código abierto y **no está afiliado, patrocinado ni respaldado por Google, YouTube ni Spotify**. Todas las marcas pertenecen a sus respectivos propietarios.

## Licencia

Distribuido bajo licencia [**GNU General Public License v3.0 (GPL-3.0)**](LICENSE).