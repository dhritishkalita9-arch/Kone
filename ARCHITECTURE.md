# BrutalVLC — Phase 1 Feature Parity & Architecture Plan

> **Audit Source:** Static analysis of stock VLC for Android (`v3.7.2`) capabilities, manifest intent filters, media extension parity, and LibVLC JNI bindings.  
> **Engineering Boundary:** Zero decompiled smali/XML code is reused or recompiled. All findings below establish feature parity requirements for a clean-room **Kotlin + Jetpack Compose** implementation targeting `minSdk = 26`, `compileSdk = 35`, `targetSdk = 35`.

---

## 1. Audited Target APK Profile (`VLC.apk`)

| Property | Observed Value in `VLC.apk` |
|---|---|
| **Package Name** | `org.videolan.vlc` |
| **Version** | `3.7.2` (`versionCode = 13070209`) |
| **SDK Bounds** | `minSdkVersion = 32`, `targetSdkVersion = 36`, `compileSdkVersion = 36` |
| **Build Flavor** | `BUILD_TYPE = "vlcBundle"`, Split APK (`requiredSplitTypes = base__abi,base__density`) |
| **Artifact SHA-256** | `ae2f48274c9525e454fe7268c29fa91d148f4f408a67b7fb012a44fccf41489e` (`47,996,867` bytes) |
| **Signature Metadata** | APK Signature Scheme v3 (`1` signer, rotation lineage present, Play distribution source stamp; unverified statically) |
| **Code & Assets** | 6 DEX files (`15,064` classes), `1,964` resources, `592` JNI native method declarations, Room DB schemas (`v27–v30`), HRTF SOFA asset (`dodeca_and_7channel_3DSL_HRTF.sofa`), Lua playlist/art scripts |
| **Native Engine Binding** | `org.videolan.libvlc.LibVLC.loadLibraries()` loads `libc++_shared.so`, `libvlc.so`, `libvlcjni.so` (shipped in the `base__abi` split APK); `MainVersionKt.isVLC4()` returns `false` (confirmed `libvlc 3.x` runtime) |

---

## 2. Media Format, Protocol, Intent & Permission Parity

### 2.1 Supported Media Extensions (Observed in `org.videolan.libvlc.util.Extensions.<clinit>`)

- **Video (`62` extensions):**  
  `.3g2`, `.3gp`, `.3gp2`, `.3gpp`, `.amv`, `.asf`, `.avi`, `.bik`, `.divx`, `.drc`, `.dv`, `.f4v`, `.flv`, `.gvi`, `.gxf`, `.h264`, `.ismv`, `.iso`, `.m1v`, `.m2v`, `.m2t`, `.m2ts`, `.m4v`, `.mkv`, `.mov`, `.mp2`, `.mp2v`, `.mp4`, `.mp4v`, `.mpe`, `.mpeg`, `.mpeg1`, `.mpeg2`, `.mpeg4`, `.mpg`, `.mpv2`, `.mts`, `.mtv`, `.mxf`, `.mxg`, `.nsv`, `.nut`, `.nuv`, `.ogm`, `.ogv`, `.ogx`, `.ps`, `.rec`, `.rm`, `.rmvb`, `.rpl`, `.thp`, `.tod`, `.ts`, `.tts`, `.vob`, `.vro`, `.webm`, `.wm`, `.wmv`, `.wtv`, `.xesc`
- **Audio (`53` extensions):**  
  `.3ga`, `.669`, `.a52`, `.aac`, `.ac3`, `.adt`, `.adts`, `.aif`, `.aifc`, `.aiff`, `.alac`, `.amr`, `.aob`, `.ape`, `.au`, `.awb`, `.caf`, `.dts`, `.flac`, `.it`, `.m4a`, `.m4b`, `.m4p`, `.mid`, `.mka`, `.mlp`, `.mod`, `.mpa`, `.mp1`, `.mp2`, `.mp3`, `.mpc`, `.mpga`, `.oga`, `.ogg`, `.oma`, `.opus`, `.qcp`, `.ra`, `.ram`, `.rmi`, `.s3m`, `.snd`, `.spx`, `.tta`, `.voc`, `.vqf`, `.w64`, `.wav`, `.wma`, `.wv`, `.xa`, `.xm`
- **Subtitles (`24` extensions):**  
  `.idx`, `.sub`, `.srt`, `.ssa`, `.ass`, `.smi`, `.utf`, `.utf8`, `.utf-8`, `.rt`, `.aqt`, `.txt`, `.usf`, `.jss`, `.cdg`, `.psb`, `.mpsub`, `.mpl2`, `.pjs`, `.dks`, `.stl`, `.vtt`, `.ttml`, `.mks`
- **Playlists (`6` extensions):**  
  `.m3u`, `.asx`, `.b4s`, `.pls`, `.wpl`, `.xspf`

### 2.2 Manifest Intent Filters, URI Schemes & MIME Types (Observed in `StartActivity` & `PlaybackService`)

Our player `MainActivity` / `PlayerActivity` will register parity `intent-filter` blocks so Android's "Open with" and browser stream handoffs route seamlessly:

- **Launcher & Deep-Link:** `MAIN` (`LAUNCHER`), `VIEW` (`vlclauncher://` or custom `brutalvlc://`), `ACTION_SEND` (`*/*` — "Play with BrutalVLC"), `MEDIA_PLAY_FROM_SEARCH`, `ACTION_SEARCH`.
- **Streaming Schemes (`ACTION_VIEW`, `DEFAULT` + `BROWSABLE`):**  
  `rtmp`, `rtmpe`, `rtmps`, `rtp`, `rtsp`, `mms`, `mmsh`, `icyx`, `httplive`, `udp`, `vlc`
- **File & Network Schemes (`ACTION_VIEW`, `DEFAULT` + `BROWSABLE`):**  
  `file`, `content`, `http`, `https`, `smb`, `ftp`, `ftps`, `ftpes`, `sftp` (plus path-pattern matchers for all 62 video, 53 audio, and 6 playlist extensions).
- **MIME Types:**  
  `video/*`, `audio/*`, `*/rmvb`, `*/avi`, `*/mkv`, `application/3gpp*`, `application/mp4`, `application/mpeg*`, `application/ogg`, `application/sdp`, `application/vnd.3gp*`, `application/vnd.apple.mpegurl`, `application/vnd.dvd*`, `application/vnd.dolby*`, `application/vnd.rn-realmedia*`, `application/x-iso9660-image`, `application/x-extension-mp4`, `application/x-flac`, `application/x-matroska`, `application/x-mpegURL`, `application/x-ogg`, `application/x-quicktimeplayer`, `application/x-shockwave-flash`, `application/xspf+xml`, `misc/ultravox`.
- **Player Activity Configuration:**  
  `android:supportsPictureInPicture="true"`, `android:resizeableActivity="true"`, `android:launchMode="singleTask"`, `android:configChanges="smallestScreenSize|screenSize|uiMode|screenLayout|orientation|navigation|keyboardHidden|keyboard"`.
- **Background Audio Service (`PlaybackService`):**  
  `foregroundServiceType="mediaPlayback"`, `MediaBrowserService` / AndroidX `MediaSessionService`, plus `MediaButtonReceiver` (`ACTION_MEDIA_BUTTON`).

### 2.3 Permissions Audit (VLC Parity vs. Modern Scoped Cleanup)

| Category | Observed in `VLC.apk` | Adopted in BrutalVLC (`minSdk 26`, `targetSdk 35`) | Rationale |
|---|---|---|---|
| **Media & Storage** | `READ_MEDIA_VIDEO`, `READ_MEDIA_AUDIO`, `READ_MEDIA_IMAGES`, `READ_EXTERNAL_STORAGE`, `WRITE_EXTERNAL_STORAGE`, `MANAGE_EXTERNAL_STORAGE` | `READ_MEDIA_VIDEO`, `READ_MEDIA_AUDIO` (API 33+); `READ_EXTERNAL_STORAGE` (`maxSdkVersion=32`); `WRITE_EXTERNAL_STORAGE` (`maxSdkVersion=29`); optional `MANAGE_EXTERNAL_STORAGE` | MediaStore covers folder-first video/audio scanning cleanly; `MANAGE_EXTERNAL_STORAGE` is gated as an optional "Deep Folder Scan" toggle (respecting `.nomedia`, sidecar `.srt`/`.ass` auto-load, and in-place clip/sub saves) with SAF `OpenDocumentTree` fallback. |
| **Network & LAN** | `INTERNET`, `ACCESS_NETWORK_STATE`, `CHANGE_NETWORK_STATE` | Same + `ACCESS_WIFI_STATE`, `CHANGE_WIFI_MULTICAST_STATE` | Required for SMB/UPnP/DLNA/mDNS LAN auto-discovery, FTP/SFTP/WebDAV, HTTP streams, and OpenSubtitles REST v1. |
| **Background Audio** | `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_MEDIA_PLAYBACK`, `WAKE_LOCK`, `POST_NOTIFICATIONS`, `MODIFY_AUDIO_SETTINGS`, `BLUETOOTH`, `BLUETOOTH_CONNECT` | Same (`BLUETOOTH` `maxSdkVersion=30`, `BLUETOOTH_CONNECT` API 31+) | Keeps audio-only playback alive with notification controls, audio focus, and BT device disconnect/pause handling. |
| **PiP & Brightness** | `WRITE_SETTINGS`, `SYSTEM_ALERT_WINDOW`, `VIBRATE` | **`VIBRATE` only** (omit `WRITE_SETTINGS` & `SYSTEM_ALERT_WINDOW`) | **UX/Privacy Upgrade:** As verified in `VideoPlayerActivity.changeBrightness`, window brightness uses `WindowManager.LayoutParams.screenBrightness` (`0.01f..1.0f`) which requires **no** system permission. Extra Dim (<0%) is implemented via a black Compose alpha scrim (`0f..0.80f`), and Android PiP uses `enterPictureInPictureMode(PictureInPictureParams)` without overlay permissions. |
| **Omitted Legacy/Unused** | `READ_LOGS`, `RECORD_AUDIO`, `TV EPG`, `RECEIVE_BOOT_COMPLETED`, `REMOTE_ACCESS_CONTROL` | Excluded | Not part of the core touch-first phone/tablet video player scope (keeps permission footprint lean and Play-compliant). |

---

## 3. Playback Engine Selection & Decoder Architecture

### 3.1 Engine Decision: `org.videolan.android:libvlc-all:3.6.5` (Confirmed)

We evaluated **`org.videolan.android:libvlc-all:3.6.5`** (stable `3.x` branch matching `VLC.apk`'s `isVLC4() == false`), **`4.0.0-eap29`** (EAP), and **`dev.jdtech.mpv:libmpv:1.1.0`** against all Phase 1–4 requirements:

| Capability | `libvlc-all:3.6.5` (Chosen) | `libmpv` (`dev.jdtech.mpv`) |
|---|---|---|
| **Formats / Codecs (MKV, HEVC 10-bit, AV1, FLAC, chapters)** | Full FFmpeg + `dav1d` + `MediaCodec` | Full FFmpeg + `dav1d` + `MediaCodec` |
| **Styled ASS/SSA Subtitles** | Built-in `libass` subtitle decoder | Built-in `libass` subtitle decoder |
| **SMB / FTP / FTPS / SFTP / WebDAV / DLNA Discovery** | **Native** (`MediaDiscoverer` `upnp`/`dsm`/`mdns`, `MediaBrowser`, `Dialog.Callbacks`, `RendererDiscoverer`) | **Missing** (no UPnP/SMB discovery, no SFTP/SMB client without custom Java libs + local HTTP proxy) |
| **HW / HW+ / SW Decoder Switcher** | **1:1 VLC parity** via `IMedia.setHWDecoderEnabled` & `:no-mediacodec-dr` | `hwdec=mediacodec` / `mediacodec-copy` / `no` |
| **200% Volume Boost & 10-Band EQ** | **Native** `MediaPlayer.setVolume(0..200)` + `MediaPlayer.Equalizer` | `volume` max 130–200 + af lavfi |
| **Frame-Stepping & Dual Subtitles / Live Sub Drag** | Requires engineering layer (see §3.2) | Native `frame-step` & dual sub (`secondary-sid`) |

**Decision:** Standardize on **`org.videolan.android:libvlc-all:3.6.5`** wrapped behind a clean **`PlaybackEngine` Kotlin interface**. Using `libvlc-all:3.6.5` directly preserves 100% of VLC's network protocol stack (SMB/FTP/FTPS/SFTP/WebDAV/DLNA/RTSP/HLS), native `libass` ASS/SSA rendering, 200% software audio boost, 10-band equalizer, and exact `HW / HW+ / SW` decoder toggles, without pulling in unstable `4.0.0-eap` breaking changes or rebuilding VLC's entire network stack for `libmpv`.

### 3.2 Engineering Solutions for `libvlc-all:3.6.5` Edge Features

1. **HW / HW+ / SW Decoder Exposure (`DecoderMode`):**  
   Mirrors `VLCOptions.setMediaOptions` & `VLCOptions.getLibOptions` audited in `VLC.apk`:
   - `AUTO`: `media.setHWDecoderEnabled(true, false)` (or libVLC default auto-fallback per SoC).
   - `HW_PLUS` (`HW+`, full MediaCodec zero-copy direct rendering): `media.setHWDecoderEnabled(true, true)` (no `:no-*-dr` flags).
   - `HW` (hardware decode with safe surface copy): `media.setHWDecoderEnabled(true, true)` + `media.addOption(":no-mediacodec-dr")` + `media.addOption(":no-omxil-dr")`.
   - `SW` (pure software FFmpeg decode, e.g., for hi10p/corrupt streams): `media.setHWDecoderEnabled(false, false)`.
   - Global `LibVLC` flags: `--audio-time-stretch`, `--audio-resampler soxr`, `--audiotrack-session-id=<id>`, `--avcodec-skiploopfilter`, `--subsdec-encoding`, `--smb-force-v1` (user toggle), `--stats`.

2. **Frame-Stepping (`-1 frame` / `+1 frame`) While Paused:**  
   `org.videolan.libvlc.MediaPlayer` (`3.6.5`) does not expose a Java `nextFrame()`/`prevFrame()` method. While paused, `LibVlcPlaybackEngine` computes exact frame duration from the active video track (`frameRateNum / frameRateDen`, defaulting to `1000.0 / 24.0` if VFR/unknown) and performs an accurate non-fast seek via `mediaPlayer.setTime(targetMs, /* fast = */ false)` (clamped to `[0, durationMs]`). *Limitation documented:* precision on non-indexed/long-GOP streams depends on `libvlc`'s accurate-seek demuxer behavior.

3. **Hybrid Subtitle Pipeline (Native `libass` + Compose Overlay for Live Drag, Resize & Dual-Sub):**  
   Because `libvlc 3.6.5` binds subtitle scale at `LibVLC` construction and only allows one active native SPU track (`setSpuTrack`), we implement a **Dual-Path Subtitle Controller**:
   - **Native `libvlc` SPU mode (default for ASS/SSA animations & bitmap PGS/VobSub/DVD subs):** Renders directly via `libvlc`'s `libass`/SPU surface with millisecond sync (`mediaPlayer.setSpuDelay(delayUs)`).
   - **Compose `SubtitleOverlay` mode (used for live vertical drag repositioning, pinch/slider live font scaling, and simultaneous Dual Subtitles):** Parses external or sidecar `.srt` / `.vtt` / `.ass` (dialogue lines) into timed `SubtitleCue` models synchronized against `playerTimeMs + primaryDelayMs` / `secondaryDelayMs`, giving instant 60fps drag positioning, live font sizing, and dual top/bottom subtitle rendering with zero playback restart.

4. **Volume Boost (0–200%), Brightness + Extra Dim, Voice Boost & EQ:**  
   - Volume `0–100%` maps to Android `AudioManager.STREAM_MUSIC` (`0..streamMax`); `101–200%` locks system stream volume at `streamMax` and applies `mediaPlayer.setVolume(101..200)` (exact pattern observed in `VideoPlayerActivity.setAudioVolume`).
   - Brightness `0%–100%` updates `Window.attributes.screenBrightness` (`0.01f..1.0f`); dragging below `0%` engages a Compose software dimming scrim (`Color.Black` alpha `0.0f..0.80f`) for pitch-dark viewing.
   - **One-Tap Voice Boost / Night Mode:** Binds `LoudnessEnhancer` / `DynamicsProcessing` (API 28+) to `audiotrackSessionId` + applies a vocal-clarity `MediaPlayer.Equalizer` curve (`+dB` around `1kHz–4kHz`, compressed dynamic range) when toggled.

5. **Full-Res Screenshot, Live Scrub Thumbnails & Lossless Quick-Trim:**  
   - **Screenshot:** Captures the active video `SurfaceView` via `PixelCopy.request(...)` (API 26+) at native video surface resolution and writes PNG via `MediaStore.Images` (`Pictures/BrutalVLC/`).
   - **Live Scrub Thumbnails:** Debounced `MediaMetadataRetriever.getFrameAtTime(..., OPTION_CLOSEST_SYNC)` on `Dispatchers.IO` with an LRU bitmap cache for local files; falls back to chapter + time badge for network streams.
   - **Lossless Quick-Trim:** Uses Android `MediaExtractor` + `MediaMuxer` (`[startMs, endMs]` aligned to sync frames) to export MP4/M4V/compatible clips to `Movies/BrutalVLC/` with zero re-encoding.

---

## 4. Clean Project Architecture (`MVVM + Clean Architecture`)

```
com.brutal.vlc/
├── BrutalVlcApp.kt                  # Hilt / Manual DI AppContainer, LibVLC singleton lifecycle, notification channels
├── MainActivity.kt                  # Edge-to-edge Neo-Brutalist Compose host, intent router, runtime permissions
├── PlayerActivity.kt                # Dedicated singleTask video player Activity (PiP, brightness, orientation lock)
│
├── core/
│   ├── designsystem/                # Phase 2 Neo-Brutalism Design System
│   │   ├── Color.kt                 # Warm Off-White #F4F1EA, AMOLED #000000, Charcoal #121212, Acid Yellow #FFE600, Electric Mint #2EFF9B, Punch Pink #FF5470
│   │   ├── Type.kt                  # Space Grotesk / Geometric Display + JetBrains Mono for metrics/timestamps
│   │   ├── Theme.kt                 # BrutalTheme (Light, AMOLED Dark, Always-Dark Player HUD)
│   │   ├── Modifiers.kt             # modifier.neoBrutalBox() with 2.5–3dp border, 4dp hard shadow, +3dp press physics + haptic tick
│   │   └── Components.kt            # NeoCard, NeoButton, NeoChip, NeoSlider, NeoBottomSheet, NeoDialog
│   │
│   ├── model/                       # Pure Kotlin domain models
│   │   ├── MediaModels.kt           # VideoItem, FolderGroup, ContinueWatchingItem, ChapterMarker
│   │   ├── PlaybackModels.kt        # PlaybackState, TrackInfo, DecoderMode (AUTO/HW+/HW/SW), AspectMode, ABRange
│   │   ├── SubtitleModels.kt        # SubtitleCue, SubtitleStyleConfig, OpenSubtitleResult
│   │   └── NetworkModels.kt         # NetworkProtocol, NetworkNode, NetworkBookmark
│   │
│   ├── database/                    # Room DB (v1)
│   │   ├── AppDatabase.kt
│   │   ├── entity/
│   │   │   ├── WatchHistoryEntity.kt       # Continue Watching, exact positionMs, codec/resolution metadata
│   │   │   ├── FolderPreferenceEntity.kt   # Per-folder memory (speed, audioLang, subLang, zoom, decoder, voiceBoost, isHidden)
│   │   │   ├── NetworkBookmarkEntity.kt    # Saved SMB/FTP/FTPS/FTPES/SFTP/WebDAV/HTTP/RTSP bookmarks
│   │   │   └── ExternalSubEntity.kt        # Linked primary/secondary external subtitles + delayMs
│   │   └── dao/                     # Reactive Flow DAOs
│   │
│   ├── datastore/                   # Jetpack Preferences DataStore
│   │   └── SettingsRepository.kt    # Theme (Light/AMOLED), default decoder, double-tap sec, quick-skip sec (+85s), gesture toggles
│   │
│   ├── data/                        # Repositories & Scanners
│   │   ├── LocalMediaRepository.kt  # MediaStore video/audio scanner, folder grouping, .nomedia filtering, duration aggregation
│   │   ├── NetworkRepository.kt     # libVLC MediaDiscoverer (UPnP/DLNA, SMB/mDNS) + MediaBrowser + bookmark CRUD
│   │   └── OpenSubtitlesRepository.kt # OpenSubtitles v1 REST client (https://api.opensubtitles.com/api/v1/) via OkHttp
│   │
│   └── playback/                    # Engine Wrapper & Background Services
│       ├── PlaybackEngine.kt        # Engine-agnostic interface (play/pause, seek, rate, frameStep, tracks, AB loop, decoder, EQ)
│       ├── LibVlcPlaybackEngine.kt  # org.videolan.android:libvlc-all:3.6.5 implementation + VLCOptions builder
│       ├── PlaybackService.kt       # MediaSessionService / Foreground mediaPlayback service for background audio & lockscreen
│       ├── AudioEffectsManager.kt   # 10-band EQ + LoudnessEnhancer/DynamicsProcessing Voice Boost
│       ├── SubtitleParser.kt        # SRT, WebVTT, ASS/SSA cue parser for Dual-Sub & Live Drag overlay
│       ├── ScrubThumbnailExtractor.kt # Cached MediaMetadataRetriever frame extractor
│       └── MediaCaptureManager.kt   # PixelCopy full-res screenshot + MediaExtractor/MediaMuxer lossless trim export
│
└── feature/
    ├── library/                     # Folder-first Library, Continue Watching strip, folder hiding, search & sort
    ├── network/                     # LAN auto-discovery (SMB/DLNA), FTP/SFTP/WebDAV/URL stream connector & bookmarks
    ├── player/                      # Fullscreen Video Player, Dark Neo-Brutalist HUD, Touch Gesture Layer, Bottom Sheets
    └── settings/                    # Theme switch, decoder defaults, gesture customization, hidden folders manager
```

---

## 5. Build Milestones Summary (Phases 2–4 Execution Plan)

1. **Milestone 1 (Foundation & Design System):** Scaffold Gradle project (`AGP 8.7.3`, `Kotlin 2.0.21`, `Compose BOM 2024.12.01`, `libvlc-all:3.6.5`, `Room`, `DataStore`, `OkHttp`), author `DESIGN_SYSTEM.md`, and build `core/designsystem` (`NeoCard`, `NeoButton`, `NeoChip`, `NeoSlider`, `neoBrutalBox` tactile press modifier, Light/AMOLED Dark/Player Dark themes).
2. **Milestone 2 (Folder-First Library):** `LocalMediaRepository` (`MediaStore` + `.nomedia` + folder hiding), Room watch history & folder prefs, Continue Watching carousel, folder grid/list with counts & total durations, search & sort.
3. **Milestone 3 (Core Touch-First Player):** `LibVlcPlaybackEngine`, `PlayerActivity`, Always-Dark Neo-Brutalist HUD, persistent clickable Speed Pill (`0.05x`/`0.1x` `-`/`+` + presets), universal **Hold-for-2x with horizontal slide (`1.5x–3.0x`)**, double-tap stacked seek, horizontal swipe scrub with live thumbnail preview box, pinch-to-zoom/pan (fit/fill/crop/up to 400%), left/right edge brightness (+ Extra Dim) & volume (0–200% color shift), screen lock with press-and-hold unlock.
4. **Milestone 4 (VLC Power & QoL Features):** Hybrid subtitle sheet (live vertical drag, resize, ms sync slider, dual-sub toggle, OpenSubtitles v1 search/download), Per-Folder Memory via Room, `HW / HW+ / SW` decoder switcher, chapter ticks & picker, A-B loop & `+85s` quick skip, paused `-1/+1` frame step, One-Tap Voice Boost / Night Mode + EQ, Android PiP, and Background Audio (`PlaybackService`).
5. **Milestone 5 (Network Tab, Capture & Settings):** LAN SMB/DLNA auto-discovery + FTP/FTPS/SFTP/WebDAV/URL streams + bookmarks, full-res screenshot + lossless quick-trim export, and Settings screen.
