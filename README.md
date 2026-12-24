<p align="center">
  <img src="assets/icon.png" alt="Kone app icon" width="112" />
</p>

<h1 align="center">Kone</h1>

<p align="center">
  <strong>LibVLC playback power with a sharp Neo-Brutalist UI.</strong>
</p>

<p align="center">
  A clean-room Android video, audio, and network stream player built from scratch in Kotlin and Jetpack Compose on top of VideoLAN's official <code>libvlc-all</code> SDK.
</p>

<p align="center">
  <img src="https://img.shields.io/badge/version-1.3.1-FFE600?style=flat-square&labelColor=000000" alt="Version 1.3.1" />
  <img src="https://img.shields.io/badge/platform-Android%208.0%2B%20(API%2026--35)-2EFF9B?style=flat-square&labelColor=000000" alt="Android 8.0+" />
  <img src="https://img.shields.io/badge/language-Kotlin%202.0-1E4DFF?style=flat-square&labelColor=000000" alt="Kotlin" />
  <img src="https://img.shields.io/badge/license-GPL--3.0-FF5470?style=flat-square&labelColor=000000" alt="License GPL-3.0" />
</p>

---

## Screenshots

<p align="center">
  <img src="assets/screenshots/player-hud.png" alt="Kone Neo-Brutalist Video Player HUD" width="92%" />
</p>

<p align="center">
  <img src="assets/screenshots/home.png" alt="Kone Home Screen (Folders, Continue Watching & Series)" width="23%" />
  &nbsp;
  <img src="assets/screenshots/library-series.png" alt="Auto-Grouped Series Episode List" width="23%" />
  &nbsp;
  <img src="assets/screenshots/network.png" alt="Network and LAN Streaming" width="23%" />
  &nbsp;
  <img src="assets/screenshots/settings.png" alt="Settings and Engine Controls" width="23%" />
</p>

---

## Features

### Library & Series Organization
- **Folders, Series, Movies & Playlists Views:** Browse by storage folders (`MediaStore` + SAF file picker), auto-grouped **TV Series & Shows** (with whole-series progress bars, `X/Y SEEN • XX%`, and remaining time), **Movies & Collections** (separates feature-length films and franchise sequels from short clips), **Playlists & Favourites**, or all videos.
- **VLC-Style Tap-and-Hold Multi-Select:** Long-press videos or folders for an animated batch action bar: **All, Play, Queue, Seen, Unseen, Playlist, Share, Hide (folders),** and **Group Delete** (single batched Android R+ confirmation dialog).
- **Video Three-Dot (`⋮`) Action Menu:** Play, Play from start, Play all, Play as audio, Add to play queue, Insert next, Download subtitles, Information dialog, Add to playlist (with playlist creation), Favourites toggle, Mark as seen / not played, Browse parent folder, Create launcher shortcut, Share, and Delete.
- **Seen Tracking & Continue Watching:** Automatically marks videos as seen when playback finishes (or manually from the `⋮` menu), displays `SEEN` badges, hides finished items from Continue Watching, advances series resume to the next unwatched episode, and auto-closes straight back to Library when nothing is queued next.
- **Folder Controls:** Respects `.nomedia` (toggleable), lets you hide/unhide folders, live-refreshes via debounced `MediaStore` observer + throttled resume scans, and supports search + 5 sort modes (`A–Z`, `Recent`, `Longest`, `Largest`, `Most Files`).

### Touch-First Video Player (`LibVLC 3.6.5`)
- **In-Player Episode Switcher & Autoplay Next:** Floating **EP X/Y** drawer button and **NEXT EP** button (plus **PREV EP / EPISODES / NEXT EP** inside More Tools) let you switch between any episode in a series or queued playlist anytime without exiting playback. Toggle **Autoplay Next Episode** ON/OFF in Settings, the Episode Drawer, or the end-of-episode Up-Next card (`4s` countdown when ON, manual **Play Next / Replay** card when OFF).
- **Exact 1% Volume Precision & Lock:** Gentle fractional swipe (`1%` per `5.5dp`), hardware ceiling-step + LibVLC fine trim for exact integer volume (e.g. exact `30%`), `-5% / -1% / +1% / +5%` buttons, **Lock Swipe**, optional **Allow Volume Boost (>100%)** toggle (capped at `100%` by default), live hardware volume sync, and top/bottom/side system-gesture exclusion zones so pulling down the notification shade never changes volume or brightness.
- **Hold-for-2x with Slide Speed:** Long-press anywhere on the video canvas to jump to `2.0x` (configurable `1.5x–3.0x`) and slide horizontally to adjust speed smoothly.
- **Speed Popover:** On-screen speed chip with `0.05x` step `-` / `+` buttons and quick presets (`0.75x`, `1.0x`, `1.25x`, `1.5x`, `2.0x`, range `0.25x–4.0x`).
- **Smart Seek, Play/Pause & Scaling:** Double-tap center (`36%`) to toggle Play/Pause (or double-tap anywhere via Settings) and double-tap left/right sides (`32%`) to seek (`5s` / `10s` / `15s` / `30s` with tap-stacking), horizontal swipe scrub with live thumbnail preview, `-1F` / `+1F` frame-stepping while paused, pinch-to-zoom (`100%–400%`) + pan, and aspect modes (`FIT`, `FILL`, `16:9`, `4:3`, `1:1`, `ZOOM`).
- **Edge Gestures & Lock:** Left-edge swipe for brightness (including software **Extra Dim** below `0%` for dark rooms); right-edge swipe for volume boost up to `200%`. Smart lock hides controls with a press-and-hold unlock badge.
- **Playback Utilities:** Quick-skip button (`+30s` / `+60s` / `+85s` / `+90s`), seekbar chapter tick markers & chapter sheet, instant **A–B loop**, full-resolution screenshot capture (`Pictures/KONE`), lossless MP4 clip trim export via `MediaMuxer` (`Movies/KONE`), Picture-in-Picture (`PiP`), and background audio playback (`PlaybackService` + notification controls).

### Subtitles, Audio & Memory
- **Upgraded Subtitle Workflow:** Native detached LibVLC subtitle `TextureView` matched 1:1 to video aspect ratio (isolated from video zoom/crop distortion), external `.srt`/`.ass`/`.vtt`/etc. picker, single & dual subtitle Compose overlays with live vertical drag repositioning, millisecond sync controls, size presets, and optional OpenSubtitles REST v1 search/download (using your own free API key entered in Settings).
- **Per-Folder Memory:** Automatically remembers playback speed, decoder (`AUTO`, `HW+`, `HW`, `SW`), aspect ratio, zoom, preferred audio/subtitle tracks, subtitle offset/scale/delay, and Voice Boost *per folder* in Room DB.
- **Audio Tools:** One-tap **Voice Boost (Night Mode)** dialogue clarity EQ curve plus full LibVLC equalizer presets and audio delay sync (`±50ms` / `±100ms`).

### Network & LAN Streaming
- **LAN Auto-Discovery & Saved Bookmarks:** Discover network shares or save server bookmarks for **SMB**, **FTP**, **FTPS**, **FTPES**, **SFTP**, **WebDAV (HTTP/HTTPS)**, **HTTP/HTTPS**, **RTSP**, **RTMP**, and **UDP** streams, plus direct URL playback, interactive login prompt handling, SMBv1 legacy toggle, and configurable network caching (`500–5000ms`).

### Neo-Brutalist UI & Tactile Feel
- **Dual-Surface Theme, App Icon Picker & Direct Launch:** Warm Off-White (`#F4F1EA`) Light Mode and AMOLED Pure Black (`#000000`) Dark Mode with matching system bars, transparent Android 12+ splash (direct launch with no logo popup), lightweight slide/fade tab transitions, and a dedicated **App Icon Picker** (**W2 Orange Glass** default, **Obsidian Dark Glass**, **W3 Flat Orange**).
- **Battery & Stability Optimizations:** Releases LibVLC cleanly on exit, removes `soxr` / custom AudioTrack session ID, raises local file caching to `1500ms`, adds `AudioFocus` + headphone-unplug pause, throttles background notifications, lazily prepares scrub thumbnails, defaults to adaptive refresh rate with a **Force 120Hz** toggle, and includes an optional **Battery Saver `SurfaceView`** video surface toggle.
- **In-App GitHub Updates:** Automatically checks GitHub Releases on launch (toggleable) or manually from **Settings → App Updates**, downloads `app-release.apk` with progress, HTTPS-only host checks, SHA-256 verification, package ID / anti-downgrade / signing certificate verification, and launches Android's installer directly inside Kone.
- **Security Hardening:** Android Keystore AES-256-GCM encryption for saved server passwords and OpenSubtitles API keys, credential-redacted server URLs, explicit confirmation for TLS/SSH prompts, strict HTTPS-only `network_security_config.xml` for remote APIs/updates (while keeping local LAN `http://` streaming), narrowed `FileProvider` (`cache/updates/`), backups disabled (`allowBackup="false"`), private `PlaybackService`, intent/URL/path validation, and client-side rate limits & byte caps.
- **Tactile Feedback:** Solid black borders, hard offset drop shadows, press-down shadow collapse physics, haptic ticks, procedural PCM tactile UI sounds (`NeoSoundEngine`, toggleable in Settings), and adaptive `60Hz` / `120Hz` refresh rate selection.
- **Supported Media Extensions:** `62` video, `53` audio, `24` subtitle, and `6` playlist extensions via `libvlc-all:3.6.5`.

---

## Download / Install

Download the latest compiled Android APK (`arm64-v8a`, Android 8.0+) directly from the [**GitHub Releases**](https://github.com/dhritishkalita9-arch/Kone/releases/latest) page (`app-release.apk`), or build from source below.

---

## Build from Source

### Prerequisites
- **JDK 21** (Temurin / OpenJDK 21 recommended for AGP `8.7.3` + Kotlin `2.0.21`)
- **Android SDK** (`compileSdk = 35`, `minSdk = 26`)
- Android Studio (Ladybug or newer) **or** Gradle CLI (wrapper included)

### Steps
1. **Clone the repository:**
   ```bash
   git clone https://github.com/dhritishkalita9-arch/Kone.git
   cd Kone
   ```
2. **Ensure `local.properties` points to your Android SDK** *(created automatically by Android Studio, or create manually)*:
   ```properties
   sdk.dir=/path/to/your/Android/Sdk
   ```
3. **Build the debug APK:**
   - **macOS / Linux:**
     ```bash
     ./gradlew assembleDebug
     ```
   - **Windows (PowerShell / CMD):**
     ```bat
     .\gradlew.bat assembleDebug
     ```
   The APK will be generated at `app/build/outputs/apk/debug/app-debug.apk`.
4. **Run unit tests:**
   ```bash
   ./gradlew testDebugUnitTest
   ```

> **ABI note:** `app/build.gradle.kts` currently sets `abiFilters += listOf("arm64-v8a")` for 64-bit ARM phones (`arm64-v8a`). Remove or expand that filter in `app/build.gradle.kts` if you need 32-bit `armeabi-v7a` or emulator `x86_64` builds.

---

## Tech Stack

| Layer | Libraries & Versions |
|---|---|
| Language & Async | Kotlin `2.0.21`, Kotlinx Coroutines `1.9.0`, Kotlinx Serialization `1.7.3` |
| UI & Navigation | Jetpack Compose (BOM `2024.12.01`), Material 3, Navigation Compose `2.8.5` |
| Media Engine | VideoLAN `org.videolan.android:libvlc-all:3.6.5`, AndroidX Media `1.7.0` |
| Persistence | Room `2.6.1` (KSP `2.0.21-1.0.28`), DataStore Preferences `1.1.1` |
| Networking | OkHttp `4.12.0` (OpenSubtitles REST v1) |
| Build Tooling | Android Gradle Plugin `8.7.3`, Gradle `8.10.2`, Java 17 bytecode target |

---

## Roadmap / Known Issues

- **Package ID cleanup** (`TODO`: rename internal `applicationId` / namespace from legacy `com.brutal.vlc` to a dedicated production ID before Play Store / F-Droid distribution).
- **Release signing config** (`TODO`: `release` buildType currently uses Android's `debug` signing config for easy sideloading; wire an external `keystore.properties` / CI signing flow before Play Store / F-Droid releases).
- **Multi-ABI & tablet layouts:** Expand `abiFilters` if supporting older 32-bit devices or desktop Android emulators.

---

## Contributing

Contributions, bug reports, and UI suggestions are welcome!
1. Fork the repository.
2. Create a feature branch (`git checkout -b feat/your-change`).
3. Make your changes and run `./gradlew testDebugUnitTest assembleDebug`.
4. Open a Pull Request describing what changed and how you tested it.

---

## Credits & License

- **Playback Engine:** Powered by [LibVLC (`org.videolan.android:libvlc-all`)](https://code.videolan.org/videolan/libvlcjni) by [VideoLAN](https://www.videolan.org/), distributed under the **GNU Lesser General Public License v2.1 (`LGPL-2.1`)**.
- **Inspired by:** [VLC for Android](https://code.videolan.org/videolan/vlc-android) (`GPL-2.0+` / `GPL-3.0+`).
- **Subtitles Search (Optional):** Supports user-supplied keys for the [OpenSubtitles REST API v1](https://opensubtitles.stoplight.io/).
- **License:** Kone is licensed under the **GNU General Public License v3.0 (`GPL-3.0`)** — see [LICENSE](LICENSE) for details.

> **Disclaimer:** Kone is an independent project and is not affiliated with or endorsed by VideoLAN.
