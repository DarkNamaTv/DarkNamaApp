# Liquid

<p align="center">
  <img src="liquid-banner.svg" alt="Liquid banner" width="100%" />
</p>

<p align="center">
  <strong>A unified media and entertainment hub for Android.</strong><br/>
  Movies, series, live TV, music, podcasts, YouTube discovery, and a deeply customizable interface — built for phones, tablets, and Android TV.
</p>

<p align="center">
  <img src="https://img.shields.io/github/downloads/Magickamy/Liquid/total?style=for-the-badge&label=Downloads" alt="Downloads"/>
  <img src="https://img.shields.io/github/languages/top/Magickamy/Liquid?style=for-the-badge&label=Kotlin" alt="Kotlin"/>
  <img src="https://img.shields.io/github/license/Magickamy/Liquid?style=for-the-badge" alt="License"/>
  <img src="https://img.shields.io/github/stars/Magickamy/Liquid?style=for-the-badge" alt="Stars"/>
  <img src="https://img.shields.io/badge/Android-8.0%2B-3DDC84?style=for-the-badge&logo=android&logoColor=white" alt="Android 8.0+"/>
  <img src="https://img.shields.io/badge/UI-Jetpack%20Compose-4285F4?style=for-the-badge" alt="Jetpack Compose"/>
</p>

---

## Overview

Liquid brings different forms of media into one adaptive Android experience. The **Full edition** combines online movie and series discovery, IPTV, local music, podcasts and audiobooks, and YouTube feed integration. It also includes account-based cloud synchronization and the Liqueed visual system.

The interface adapts to touch devices and Android TV, with layouts and navigation designed for both touch input and remote control.

> This repository's Full edition is the feature-complete distribution. A separate Google Play build uses a reduced feature set to meet that distribution's requirements; the two variants are built independently.

## Features

### Movies and TV series
- Browse movie and series catalogs with artwork and detailed metadata.
- Search for titles and explore genres, ratings, descriptions, seasons, and episodes.
- Open available playback sources and choose between supported links and quality options.
- Keep favorites, organize them into groups, and track watched episodes and playback progress.

### IPTV and live channels
- Browse live TV playlists, including Persian-language, country-based, and category-based channel collections.
- Navigate channel lists and launch available streams through the media playback experience.
- Playlist data is provided by public IPTV sources; channel availability depends on the source and region.

### Music player
- Scan and play audio files stored on the device.
- Browse local audio and manage the playback queue.
- Use playback controls including seek, shuffle, repeat, previous, and next.
- View track artwork and playback information.

### Podcasts and audiobooks
- Discover podcasts and search the podcast catalog.
- Subscribe to RSS feeds and refresh episode lists.
- Browse shows and episodes, then play audio in the integrated player.
- Import and manage audiobook feeds, including supported public-domain audiobook sources.
- Keep podcast subscriptions and episode data in the app's local library.

### YouTube integration
- Optionally connect a Google account with read-only YouTube access.
- Browse regional popular videos and recent uploads from subscribed channels.
- Open videos in YouTube or, where supported and installed, SmartTube on the Full edition.
- YouTube feed access is optional and can be disconnected from the app.

### Cloud sync and account
- Sign in to an app account and synchronize supported app data across devices.
- Sync favorites and favorite groups, watched-episode state, playback progress, and supported preferences.
- Background synchronization retries when network access is available.
- Account data is scoped to the signed-in account; local media files and downloaded audio are not uploaded as part of media synchronization.

### Liqueed visual system
- A configurable liquid-glass interface with backdrop blur and edge refraction where the device supports them.
- Live preview and adjustable visual parameters.
- Presets for different glass appearances.
- Consistent styling across surfaces and controls, with app-wide settings.

### Personalization and home experience
- Light, dark, and system appearance options.
- Custom accent colors, fonts, and subtitle appearance.
- Video-player preferences and adaptive layouts.
- Home-screen configuration and supported information widgets.
- Favorites, playback, and settings sections designed to remain usable on large screens.

### Android TV and large screens
- TV-oriented navigation and layouts.
- D-pad and remote-control focus handling.
- Adaptive interfaces for phones, tablets, and televisions.
- Landscape playback experience.

## Screenshots

<p align="center">
  <img src="Player.jpg" alt="Liquid media player" width="48%"/>
  <img src="Podcast.jpg" alt="Liquid podcasts" width="48%"/>
</p>

## Download

Download the latest **Full edition** APK from GitHub Releases:

<p align="center">
  <a href="https://github.com/Magickamy/Liquid/releases/latest">
    <img src="https://img.shields.io/badge/Download-Full%20Edition%20APK-7C4DFF?style=for-the-badge&logo=android&logoColor=white" alt="Download Full edition"/>
  </a>
</p>

The Full edition is distributed separately from the Google Play variant. Check each release's notes for version-specific changes and compatibility information.

## Requirements

- Android 8.0 (API 24) or later.
- Phone, tablet, or Android TV device.
- Network connection for online catalogs, IPTV streams, podcast discovery, YouTube, and cloud synchronization.
- Google sign-in and YouTube permissions are optional; features that require them remain unavailable until connected.

## Build from source

### Prerequisites
- Android Studio with a compatible Android Gradle Plugin toolchain.
- JDK 11 or the JDK version required by the project's Gradle configuration.
- Android SDK 36.

### Clone
```bash
git clone https://github.com/Magickamy/Liquid.git
cd Liquid
```

Open the project in Android Studio and allow Gradle sync to finish.

### Build the Full edition

Debug APK:
```bash
./gradlew assembleFullDebug
```

Release APK:
```bash
./gradlew assembleFullRelease
```

### Build the Google Play variant

The Play variant is a separate, reduced distribution and is not the feature-complete edition described above.

Android App Bundle:
```bash
./gradlew bundlePlayRelease
```

A signed release build requires the release-signing configuration used by the project. Do not commit keystores, passwords, OAuth secrets, or other credentials to the repository.

## Technology

- **Kotlin** — application language.
- **Jetpack Compose** — declarative UI.
- **AndroidX Media3 / ExoPlayer** — media playback.
- **Room** — structured local data storage.
- **WorkManager** — background synchronization and scheduled work.
- **Kotlin Coroutines and Flow** — asynchronous work and reactive state.
- **OkHttp** — network communication.
- **Coil** — image loading.
- **Cloudflare Workers and D1** — account and synchronization backend.
- **YouTube Data API** — optional read-only YouTube feed integration.

## Architecture

The project is organized around feature and data boundaries:

- `app/src/main` — Android application source.
- `feature/podcasts` — podcast and audiobook data, RSS parsing, and local persistence.
- `core/sync` — account-scoped synchronization engine and conflict reconciliation.
- `data` — application models, repositories, and settings persistence.
- `screens` and `ui` — Compose screens, components, and visual system.
- `backend` — account and synchronization service.
- `.github/workflows` — build, validation, and distribution automation.

## Contributing

Contributions, bug reports, and focused feature proposals are welcome.

1. Fork the repository.
2. Create a branch for your change.
3. Keep changes scoped and include tests where practical.
4. Open a pull request describing the behavior changed and how it was verified.

Please do not include private credentials, signing files, personal account data, or copyrighted media in contributions.

## Privacy and permissions

Liquid uses permissions and connected services only for the features that need them. Examples include media access for local audio playback, network access for online content and synchronization, and optional Google authorization for YouTube features. Review the in-app privacy information and the project's published privacy policy before connecting an account.

## License

This project is distributed under the [MIT License](LICENSE).

## Acknowledgements

- [AndroidX Media3](https://developer.android.com/media/media3)
- [Jetpack Compose](https://developer.android.com/compose)
- [Coil](https://coil-kt.github.io/coil/)
- [iptv-org](https://github.com/iptv-org/iptv) for public IPTV playlist data
- [Apple Podcasts Search API](https://developer.apple.com/library/archive/documentation/AudioVideo/Conceptual/iTuneSearchAPI/) for podcast discovery metadata
