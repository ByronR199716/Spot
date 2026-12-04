<div align="center">
  <img src="docs/logo.png" alt="Nuvox Logo" width="120" />
  <h1>Nuvox</h1>
  <p><strong>Open-source YouTube & YouTube Music suite for Android and Windows</strong></p>

  <p>
    <strong>English</strong> | <a href="README.es.md">Español</a>
  </p>

  <p>
    <img src="https://img.shields.io/badge/Kotlin-99.6%25-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white" alt="Kotlin" />
    <img src="https://img.shields.io/badge/Jetpack%20Compose-Multiplatform-4285F4?style=for-the-badge&logo=jetpackcompose&logoColor=white" alt="Jetpack Compose" />
    <img src="https://img.shields.io/badge/Android-7.0%2B-3DDC84?style=for-the-badge&logo=android&logoColor=white" alt="Android 7.0+" />
    <img src="https://img.shields.io/badge/Windows-x64%20(libmpv)-0078D6?style=for-the-badge&logo=windows&logoColor=white" alt="Windows" />
  </p>
</div>

---

## Downloads

Each app in the Nuvox suite maintains its own release cycle inside this monorepo:

| App | Platform | Latest Version | Description | Download |
| :--- | :--- | :---: | :--- | :---: |
| **Nuvox** | Android 7.0+ (`.apk`) | `v3.0.7` | YouTube Music, podcasts, audiobooks, live sessions & Spotify import | [Download](https://github.com/nuvox-project/Nuvox/releases/tag/android-v3.0.7) |
| **Nuvox Tube** | Android 7.0+ (`.apk`) | `v1.0.2` | Ad-free YouTube video client with SponsorBlock & Material 3 UI | [Download](https://github.com/nuvox-project/Nuvox/releases/tag/tube-v1.0.2) |
| **Nuvox Desktop** | Windows x64 (`.msi`) | `v1.4.6` | Native Windows client for YouTube & YT Music powered by `libmpv` | [Download](https://github.com/nuvox-project/Nuvox/releases/tag/desktop-v1.4.6) |

---

## Key Features

### Nuvox (Android)
* **All-in-one audio:** YouTube Music playback, podcasts, audiobooks, and live sessions.
* **Spotify Playlist Importer:** Bring your Spotify playlists directly into Nuvox.
* **Library & Discovery:** Smart playlists, quick search filters, and an interactive favorites home widget.

### Nuvox Tube (Android)
* **Ad-free viewing + SponsorBlock:** Skip sponsors, intros, and filler segments automatically.
* **Modern Material 3 Player:** Double-tap seek gestures, unified video cards, and YouTube-style bottom sheets.
* **Smooth Playback:** Tuned ExoPlayer buffering with chunked data sources to prevent stalls.

### Nuvox Desktop (Windows)
* **Native `libmpv` Video Engine:** Hardware-accelerated D3D11 rendering and WASAPI audio with low-latency pause/resize handling.
* **Unified Experience:** Both YouTube Music and Tube playback in a single native Compose Desktop app.
* **Cross-platform Parity:** Shared SponsorBlock support and Spotify playlist import dialog.

---

## Screenshots

### Nuvox Desktop (Windows)
![Nuvox Desktop - Mix & Queue](docs/screenshots/desktop-mix-queue.jpg)
![Nuvox Desktop - Synced Lyrics](docs/screenshots/desktop-lyrics.jpg)
![Nuvox Desktop - Tube](docs/screenshots/desktop-tube.jpg)

### Nuvox Android
<p align="center">
  <img src="docs/screenshots/android-home.jpg" width="30%" alt="Nuvox Android Home" />
  <img src="docs/screenshots/android-player.jpg" width="30%" alt="Nuvox Android Player" />
  <img src="docs/screenshots/android-lyrics.jpg" width="30%" alt="Nuvox Android Lyrics" />
</p>

### Nuvox Tube
<p align="center">
  <img src="docs/screenshots/tube-home.jpg" width="35%" alt="Nuvox Tube Home" />
  <img src="docs/screenshots/tube-player.jpg" width="35%" alt="Nuvox Tube Player" />
</p>

## Project Architecture

```text
Nuvox/
├── app/             # Nuvox Android (YouTube Music, podcasts, audiobooks)
├── app-tube/        # Nuvox Tube Android (YouTube video client)
├── desktop/         # Nuvox Desktop for Windows (Compose Desktop + libmpv)
├── core/            # Shared business logic, SponsorBlock & extractors
├── shared-ui/       # Shared Compose UI components (e.g. Spotify importer)
└── android-shared/  # Shared Android utilities & encrypted session handling