# Android Dynamic Island — Crest Tool-Hub Edition (Native Kotlin + Jetpack Compose)

A production-quality native Android application combining the iPhone-style **Dynamic Island + Custom Status Bar** around your front camera cutout with a complete **Crest Slate + Warm Cream** modular **Tool-Hub** (34 tools), built-in **Island Music** online streaming player, offline multi-site **Video & Audio Downloader**, and **In-App GitHub Auto-Updater**.

## Download APK

Download the latest release directly from **[GitHub Releases](https://github.com/labibmahmud236-alt/dynamic-Island/releases/latest)**.

Once installed, the app automatically checks GitHub Releases on launch and notifies users with an in-app **Update Now** screen (with live download progress and one-tap installation) whenever a newer version is published.

---

## 1. Key Modules & Features

- **Dynamic Island & Custom Status Bar**: Camera-cutout notch, capsule, and line styles, live activities (media, calls, OTP, charging, timer, downloads), external media controller (`Now Playing`), and adaptive status bar overlay.
- **Island Music (`com.island.dynamic.tools.music`)**: Built-in online music, gojol, podcast, and audio-story streamer (Discover, Search with autocomplete & filters, Full Player + Up Next Auto-Radio Queue + LRCLIB Synced Lyrics, Library, Media3 ExoPlayer with chunked Range streaming & `MediaSession` foreground playback). Works alongside external media players without replacing `Now Playing`.
- **Video & Audio Downloader (`com.island.dynamic.tools.downloader`)**: Embedded offline `yt-dlp` + `FFmpeg` + Python + QuickJS engine supporting YouTube, TikTok, Instagram, Facebook, Pinterest, and 1000+ sites (Video 4K/1080p/720p/480p/360p & Audio MP3/M4A/OPUS/WAV, Gallery/Music MediaStore saving, Android Share Sheet target).
- **In-App GitHub Auto-Updater (`com.island.dynamic.system.update`)**: Automatically detects newer releases via GitHub Releases API, GitHub Web Releases (zero API rate-limit fallback), and `update.json`, downloads the APK with live progress inside the app, and launches the native Android installer via `FileProvider`.
- **On-Device File Converter (`com.island.dynamic.tools.converter`)**: Non-destructive Bangla/Unicode codecs (`TXT ↔ PDF ↔ DOCX ↔ MD ↔ HTML ↔ RTF ↔ ODT ↔ EPUB`), PDF tools & OCR, image/audio/video conversion, ZIP & checksums.
- **34 Crest Hub Tools**: Overview, Now Playing, Music, Files, Downloader, Timer, To-Dos, Notes, Clipboard, Shelf (LAN QR), Ask AI, Weather, Launcher, Capture, Recorder, Calendar, Notices, Screen Time, Wallpapers, Translate, Calculator & Units, and more.

---

## 2. How to Publish a New App Update (Triggers In-App Update Automatically)

1. Increment `versionCode` (e.g. `1` → `2`) and `versionName` (e.g. `"1.0.0"` → `"1.0.1"`) in `app/build.gradle.kts`.
2. Build and sign the new release APK (`gradle :app:testDebugUnitTest :app:lintVitalRelease :app:assembleRelease`).
3. Create a new **GitHub Release** tagged `v1.0.1` (matching `versionName`) and upload the signed `.apk` file as a release asset.
4. *(Optional fast CDN mirror)* Update `update.json` in the repo root with the new `tagName`, `versionName`, `versionCode`, `changelog`, `apkUrl`, and `apkSizeBytes`, then push to `main`.

All existing users immediately see the **New Update Available** dialog on opening the app and can update directly inside the app without visiting GitHub.

---

## 3. Build & Sign Steps

- **Android Gradle 8.9** with **JDK 17** (`compileSdk = 35`, `minSdk = 26`).
- Run unit tests: `gradle :app:testDebugUnitTest`
- Build & sign release APK: `gradle :app:assembleRelease` and verify with `apksigner`.

---

## 3. Permissions Explained

- **Display Over Other Apps (`SYSTEM_ALERT_WINDOW`)** & **Accessibility Service**: Renders the Dynamic Island & Custom Status Bar over any screen, provides instant Accessibility screenshot capture & screen color sampling, and detects fullscreen apps.
- **Notification Listener**: Shows Live Notices inside the island, inline replies, OTP quick-copy, and active media controls.
- **Camera / Microphone / Location / Calendar / Usage Access / Wallpaper**: Used **only** inside their respective optional Hub tabs (Camera Mirror, Voice Recorder, Weather GPS, Notices Calendar, Screen Time stats, Wallpapers).

---

## 4. Honest Platform Limitations & Privacy

1. **Zero Default Telemetry**: `installCounterOptIn = false` and `portfolioEnabled = false` by default. API keys and Vault entries stay encrypted locally via Android Keystore.
2. **MKV Video Export**: `ffmpeg-kit` artifacts were retired from public Maven repositories in 2025; audio/video uses Android `Media3 Transformer` + `MediaCodec` (`MP4`, `WEBM`, `GIF`, `WAV`, `MP3`, `M4A`, `AAC`). MKV reading is supported where platform codecs decode it; MKV muxing is intentionally disabled rather than faked.
3. **Bangla OCR vs Bangla PDF Text**: Digital PDF/DOCX/TXT/HTML/MD read and write Bangla Unicode cleanly using bundled `NotoSansBengali.ttf`. For *scanned photo-only* Bangla documents, ML Kit on-device OCR natively ships Latin/Devanagari scripts; use Ask AI Vision or digital text input when scanning pure image Bangla pages.
4. **Android 10+ Clipboard Restriction**: Stock Android blocks background apps from silently reading the clipboard without window focus. Clipboard capture runs automatically whenever the app or Expanded Hub has focus, or on tap of **Read Clipboard**.
5. **System Settings Toggles & Heads-Up Hiding**: Wi-Fi/BT/Mobile Data open Android `Settings.Panel` on API 29+; stock status bar icons can be hidden cleanly using the adaptive status overlay or optional **Shizuku/ADB** `WRITE_SECURE_SETTINGS` (`icon_blacklist`).
