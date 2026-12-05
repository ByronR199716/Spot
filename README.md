<div align="center">
  <img src="docs/logo.png" alt="Icono de Nuvox" width="96" />
  <h1>Nuvox</h1>
  <p><strong>YouTube Music y YouTube en aplicaciones nativas, gratuitas y sin anuncios para Android y Windows.</strong></p>
  <p>Construido en Kotlin. Sin navegador oculto, sin servidores propios y con soporte para playlists de Spotify, YouTube y YT Music.</p>

  <p>
    <a href="https://github.com/nuvox-project/Nuvox/releases/latest"><img src="https://img.shields.io/github/v/release/nuvox-project/Nuvox?style=flat-square" alt="Última versión" /></a>
    <a href="https://github.com/nuvox-project/Nuvox/releases"><img src="https://img.shields.io/github/downloads/nuvox-project/Nuvox/total?style=flat-square" alt="Descargas" /></a>
    <img src="https://img.shields.io/badge/plataformas-Android%20%7C%20Windows-blue?style=flat-square" alt="Plataformas" />
    <a href="https://cafecito.app/nuvoxproject"><img src="https://img.shields.io/badge/Apoyar-Cafecito-00A8E8?style=flat-square" alt="Cafecito" /></a>
    <a href="https://ko-fi.com/nuvoxproject"><img src="https://img.shields.io/badge/Support-Ko--fi-FF5E5B?style=flat-square" alt="Ko-fi" /></a>
  </p>

  <p>
    <a href="#por-qué-nuvox">Por qué Nuvox</a> ·
    <a href="#características">Características</a> ·
    <a href="#capturas-de-pantalla">Capturas</a> ·
    <a href="#instalación">Instalación</a> ·
    <a href="#uso">Uso</a> ·
    <a href="#compilar-desde-el-código-fuente">Compilar</a>
  </p>

  <img src="docs/prensa/nuvox-facebook.png" alt="Nuvox en Android y Windows" width="850" />
</div>

---

## Por qué Nuvox

La mayoría de las alternativas te obligan a usar un navegador modificado o apps separadas de distintos desarrolladores. **Nuvox** reúne música, video y escritorio en un solo ecosistema nativo en Kotlin, extrayendo el audio y video directo en tu dispositivo.

| | Nuvox | YouTube / YTM Oficial (Gratis) | Web en Navegador |
| :--- | :---: | :---: | :---: |
| **Sin anuncios** | Sí | No | Con extensiones |
| **Reproducción en segundo plano / solo audio** | Sí | Solo Premium | Limitado |
| **Importar playlists de Spotify y YouTube** | Sí | No | No |
| **App nativa en Android y Windows** | Sí | Solo móvil | No |
| **Sin servidores intermedios ni telemetría** | Sí | No | No |

---

## Ecosistema

El proyecto cuenta con tres aplicaciones que comparten un núcleo común (`:core`):

- **Nuvox Android (`:app`):** reproductor enfocado en música (YouTube Music), videos musicales en segundo plano, biblioteca personal, playlists locales y sincronización de cuenta.
- **Nuvox Tube (`:app-tube`):** cliente de YouTube con modo solo audio, Shorts, canales con pestañas y apertura de enlaces externos.
- **Nuvox Desktop (`:desktop`):** versión nativa para Windows con mini reproductor flotante al minimizar, biblioteca y gestión de playlists.

---

## Características

### Música (Nuvox Android y Desktop)
- **Tu cuenta y biblioteca:** al conectar tu cuenta accedés a tus álbumes guardados y a tu historial de reproducción.
- **Importador de playlists:** pegá un enlace público de **Spotify**, **YouTube** o **YouTube Music** (`/playlist?list=...` o `/watch?v=...&list=...`) y Nuvox detecta automáticamente la plataforma y guarda los temas en una playlist local.
- **Reproducción en segundo plano:** audio continuo al minimizar o apagar la pantalla, incluyendo videos musicales desde Explorar.
- **Mini reproductor flotante (Windows):** controlá la reproducción desde un reproductor compacto al minimizar la ventana.

### Video y Solo Audio (Nuvox Tube)
- **Modo solo audio real:** cambiá de video a solo audio ocultando el visualizador para ahorrar datos y batería.
- **Shorts y canales:** soporte integrado para Shorts y navegación por pestañas de canal.
- **Enlaces externos:** apertura directa de links compartidos de YouTube y YouTube Music.

---

## Capturas de pantalla

| Nuvox Android | Nuvox Tube | Nuvox Desktop |
| :---: | :---: | :---: |
| ![Android](docs/screenshots/android-player.jpg) | ![Tube](docs/screenshots/tube-player.jpg) | ![Desktop](docs/screenshots/desktop-mix-queue.jpg) |

---

## Instalación

Todas las descargas están en la página de [**Última versión (Releases)**](https://github.com/nuvox-project/Nuvox/releases/latest), dentro de la sección **Assets**.

### Android (Nuvox Android y Nuvox Tube)
1. Descargá el archivo `.apk` correspondiente desde **Assets**.
2. Abrilo para instalarlo (habilitá *"Instalar apps desconocidas"* si tu navegador te lo pide).
3. Si aparece **Google Play Protect**, tocá **"Más detalles"** → **"Instalar de todas formas"** (normal al distribuirse fuera de Play Store).

### Windows (Nuvox Desktop)
1. Descargá el instalador `.msi` desde **Assets**.
2. Si aparece **Windows SmartScreen** (*"Windows protegió su PC"*), tocá **"Más información"** → **"Ejecutar de todas formas"**.

> **¿Entraste desde Facebook o Instagram y no te deja descargar?**  
> El navegador interno de esas apps suele bloquear archivos `.apk` y `.msi`. Tocá los **3 puntos** arriba a la derecha y elegí **"Abrir en el navegador"** (Chrome o Edge).

---

## Uso

| Para... | Hacé esto |
| :--- | :--- |
| **Conectar tu cuenta** | Entrá a *Ajustes › Cuenta* para sincronizar tus álbumes guardados e historial. |
| **Importar una playlist** | Abrí *Importar playlist* y pegá cualquier enlace público de Spotify, YouTube o YouTube Music. |
| **Escuchar solo audio en Tube** | Desde el reproductor de Nuvox Tube, activá **Solo audio** para ocultar el video. |
| **Reportar un error** | Abrí un ticket en [**Issues**](https://github.com/nuvox-project/Nuvox/issues) indicando dispositivo, versión y captura si es posible. |

---

## Compilar desde el código fuente

Proyecto multimódulo en **Kotlin** (`:core`, `:app`, `:app-tube`, `:desktop`) usando `InnerTube` (`YTMusicApi`) y `NewPipeExtractor`.

```bash
# Clonar el repositorio
git clone [https://github.com/nuvox-project/Nuvox.git](https://github.com/nuvox-project/Nuvox.git)
cd Nuvox

# Compilar módulos
./gradlew :core:compileKotlin :app:compileDebugKotlin :app-tube:compileDebugKotlin :desktop:compileKotlin

# Ejecutar tests unitarios
./gradlew test
```

---

## Notas y limitaciones conocidas

- **macOS:** por el momento Nuvox Desktop solo está disponible para Windows.
- **Sin servidores propios:** el audio y video se resuelven directamente en tu dispositivo; ante cambios de YouTube puede requerir actualizar a la última versión.

---

## Apoyar el proyecto

Nuvox es 100% gratuito y sin funciones pagas. Si te sirve y querés dar una mano voluntaria para mantener el desarrollo:

- **Argentina:** [Cafecito](https://cafecito.app/nuvoxproject)
- **Internacional:** [Ko-fi](https://ko-fi.com/nuvoxproject)

Dejar una ⭐ en el repositorio también ayuda muchísimo a que más gente encuentre el proyecto.

*Proyecto independiente sin afiliación con Google, YouTube ni Spotify.*