# AGENTS.md — Dynamic Island (Crest Tool-Hub Edition)

> **Purpose:** Single source of truth for AI coding agents (Claude Code, OpenAI Codex, Cursor, Windsurf, Gemini CLI, etc.). Read this file first before scanning the repository so you immediately understand the architecture, exact file locations, build/release rules, and non-negotiable invariants without wasting tokens.

---

## 1. Project Snapshot

- **App Name:** Dynamic Island — Crest Tool-Hub Edition
- **Application ID / Package:** `com.island.dynamic`
- **Current Release:** `v1.0.29` (`versionCode = 30`) — see `app/build.gradle.kts` & `update.json`
- **GitHub Repository:** `https://github.com/labibmahmud236-alt/dynamic-Island`
- **Platform & Toolchain:**
  - Native Android (**Kotlin `2.0.21`**, **Jetpack Compose** BOM `2024.11.00`, Material 3)
  - **AGP `8.7.3`**, **KSP `2.0.21-1.0.28`**, **JDK 17**, `compileSdk = 35`, `targetSdk = 35`, `minSdk = 26`
  - **DI:** Hilt `2.52` (`@HiltAndroidApp`, `@AndroidEntryPoint`, `@HiltViewModel`)
  - **Storage:** Room `2.6.1` (`IslandDatabase`), DataStore Preferences (`SettingsDataStore`), `EncryptedSharedPreferences` (`SecureKeyStore`), `SharedPreferences("island_boot_flags")`
  - **Media / Tools:** Media3 `1.5.1` (ExoPlayer + Transformer), CameraX `1.4.2`, ML Kit (Translate, Language ID, OCR), PDFBox-Android, CommonMark, Jsoup, Zip4j, ZXing, Jump3r, Shizuku `13.1.5`
  - **Local Gradle Modules (`settings.gradle.kts`):** `:app`, `:ytdlp-common`, `:ytdlp-library`, `:ytdlp-ffmpeg` (under `third_party/`)
  - **ABI Splits (`app/build.gradle.kts`):** `arm64-v8a` and `armeabi-v7a` (`isUniversalApk = false`)
  - **Languages:** English (`app/src/main/res/values/strings.xml`) + Bengali (`app/src/main/res/values-bn/strings.xml`), with Bangla numeral formatting (`0-9` → `০-৯`).

---

## 2. Build, Test, Lint & Release Commands

Always verify changes with unit tests (56/56 currently passing across 2 suites) and release lint before finishing:

```bash
# Run all JVM unit tests (fast — 7 FileConverterUnitTests + 49 IslandCoreUnitTests)
./gradlew :app:testDebugUnitTest

# Run Release Lint + build ABI-split release APKs (arm64-v8a & armeabi-v7a)
./gradlew :app:lintVitalRelease :app:assembleRelease
```

- **Build outputs:**
  - `app/build/outputs/apk/release/app-arm64-v8a-release-unsigned.apk`
  - `app/build/outputs/apk/release/app-armeabi-v7a-release-unsigned.apk`
- **Signing & In-Place Updates:**
  - Release APKs MUST be signed with the project's consistent signing keystore using `apksigner sign` (V2/V3) so existing users can update in-place without uninstalling or losing permissions/settings.
  - **NEVER** commit keystores, passwords, or GitHub personal access tokens into the repository or `.git/config`.
- **Release Pipeline Checklist (when cutting a new version `vX.Y.Z`):**
  1. Bump `versionCode` (+1) and `versionName` in `app/build.gradle.kts`.
  2. Run `:app:testDebugUnitTest :app:lintVitalRelease :app:assembleRelease`.
  3. Sign BOTH `arm64-v8a` and `armeabi-v7a` APKs with `apksigner` and verify with `apksigner verify --verbose`.
  4. Generate Smart Delta manifests (`DynamicIsland-vX.Y.Z-<abi>.apk.delta.json`) matching `SmartApkDeltaPatcher.generateDeltaManifestJson()` (ZIP entries ≥ 16 KB with `dataOffset`, `dataLen`, `sha256`, plus full `totalSize` and `apkSha256`).
  5. Update `update.json` (version, changelog, APK & delta URLs, byte sizes) and `README.md` download filenames.
  6. Upload all 4 assets (2 APKs + 2 `.apk.delta.json`) to GitHub Releases under tag `vX.Y.Z`.

---

## 3. Complete Codebase Map (Jump Directly to Files)

All Kotlin sources live under `app/src/main/java/com/island/dynamic/`:

### App Entry & Navigation
- `DynamicIslandApp.kt` — `@HiltAndroidApp`, WorkManager `HiltWorkerFactory`, crash handler bootstrap.
- `MainActivity.kt` — `FragmentActivity` host, 5 bottom tabs (`Home`, `Hub`, `Customize`, `Apps`, `Settings`), First-Run Setup Wizard gate, `ON_RESUME` status refresh + automatic GitHub update check (`AppUpdateManager.checkForUpdatesOnAppOpen()`), activity result pickers (files, folders, screen projection).

### Domain Models (`domain/model/`)
- `IslandSettings.kt` — `@Serializable` master settings model (dimensions, cutout offsets, themes, dock/icon styles, glossiness, gestures, `opensOn`, status bar prefs, language, `settingsRevision = 4`).
- `IslandState.kt` — `IslandUiState`, `IslandPresentationMode` (`IDLE`, `COMPACT_ACTIVITY`, `BANNER`, `EXPANDED_ACTIVITY`, `EXPANDED_QUICK_CONTROLS`, `NOTIFICATION_CENTER`, `EXPANDED_HUB`), `LiveActivityItem`, `StatusBarUiState`, `CutoutGeometry`, `isAccessibilityActive`, `isAboveStatusBarOverlay`.
- `HubModels.kt` — `HubToolId` enum (all 35 tools + `defaultEnabled`), `WizardPreset`, `HubDockStyle` (17 bars), `HubIconStyle` (30 icon packs: 14 Live Animated + 16 Static), `CrestColorPreset` (24 UI themes), `CrestVisualStyle`, `CrestSurfaceStyle`, `HubOverlayAction`, tool state models.
- `AppRule.kt` — Per-app notification/island override rules.

### Data & State (`data/`, `di/`, `core/`)
- `data/repository/IslandStateCoordinator.kt` — **Central `@Singleton` state machine** (`StateFlow<IslandUiState>`): tap/long-press/swipe dispatch, live activities, media/call/timer/notification coordination, hub tool switching.
- `data/repository/SettingsRepository.kt` — DataStore wrapper + synchronous `SharedPreferences("island_boot_flags")` (`isSetupCompletedSync()` / `markSetupCompletedSync()`).
- `data/local/prefs/SettingsDataStore.kt` — JSON-serialized DataStore + schema migrations (`v1`→`v4`, enforcing `opensOn = HUB` default and preserving user overrides).
- `data/local/db/` — `IslandDatabase.kt`, `Entities.kt`, `Daos.kt`, `HubEntities.kt`, `HubDaos.kt` (Room tables for notifications, app rules, notes, todos, clipboard, shelf, habits, water, vault, AI usage, music history/playlists).
- `data/local/security/SecureKeyStore.kt` — Encrypted storage for user AI API keys & Vault secrets.
- `data/repository/NotificationRepository.kt` & `SystemBridgeHolder.kt` — Active/history notifications + runtime action callbacks (lock screen, screenshot, pixel color picker).
- `di/AppModule.kt` — Hilt providers (Room, DataStore, Json, managers).
- `core/util/Formatters.kt` (OTP extractor, Bangla numerals, DND schedule, speed/size formatters), `LocaleHelper.kt`, `core/logging/CrashLogger.kt`.

### Floating Overlay Engine (`overlay/`)
- `OverlayWindowHost.kt` — **Critical!** Manages WindowManager windows (`islandRootContainer` + optional `statusBarView`), `TYPE_ACCESSIBILITY_OVERLAY` vs `TYPE_APPLICATION_OVERLAY`, `computeOverlayTopY()`, `fitInsetsTypes = 0`, `FLAG_BLUR_BEHIND` OEM fallback, `ensureHealthy()` self-healing watchdog, and `IslandHostRootContainer` (native Android `View` `MotionEvent` tap/double-tap/long-press/swipe recognizer for collapsed states).
- `DynamicIslandOverlayContent.kt` — Collapsed pill, split live-activity bubble, notification banner, expanded activity/media/call/quick-controls cards, and `computeTargetIslandBoxSize()`.
- `ChargingBubbleAnimations.kt` — Procedural Jetpack Compose Canvas renderer (`ChargingAnimationOrb` + full-pill `IridescentGlassChargingCapsule` + `shouldShowSecondaryBubble`) for all 10 selectable Charging Animation styles (9 circular bubble styles + full Dynamic Island Iridescent Liquid Glass Capsule) wired across split bubble, compact pill, expanded card, and `OverlayWindowHost`.
- `StatusBarOverlayContent.kt` & `BatteryIconStyles.kt` — Optional custom status bar (time, DL/UL speed, dual-SIM, Wi-Fi, 10 battery styles).
- `IslandThemeEffects.kt` — 9 Dynamic Island border/surface visual effects (Gradient Border, Neon Glow, Glass Blur, AMOLED Adaptive, Material You, etc.).
- `OverlayLifecycleOwner.kt` — Custom `LifecycleOwner` / `ViewModelStoreOwner` / `SavedStateRegistryOwner` for Compose inside WindowManager overlays.

### Android System Services & Updaters (`system/`)
- `accessibility/IslandAccessibilityService.kt` — Hosts `TYPE_ACCESSIBILITY_OVERLAY` (Layer 31, above system status bar), fullscreen/IME detection, auto status-bar color sampling, screenshot & lock-screen global actions. Tracks `activeInstance` (`isRunning()`).
- `service/IslandForegroundService.kt` — Persistent `specialUse` foreground service; starts monitors and attaches fallback `TYPE_APPLICATION_OVERLAY` when Accessibility is inactive.
- `service/BootAndUpdateReceiver.kt` — Auto-restarts service on `BOOT_COMPLETED` / `MY_PACKAGE_REPLACED`.
- `notification/IslandNotificationListenerService.kt` — Captures notifications, OTPs, inline replies, and feeds `MediaSessionMonitor`.
- `media/MediaSessionMonitor.kt` & `media/IslandMediaIntentActivity.kt` — Tracks external + internal media sessions (properly clears pill when playback is stopped/paused/stale) + zero-window headless `ACTION_VIEW` (`audio/*`, `video/*`) handler playing local audio & video-as-audio straight inside Dynamic Island.
- `cutout/CutoutDetector.kt` — Detects front camera cutout rect & status bar height (`computeClampedLeftX`, `computeTopY`).
- `monitor/SystemMonitorsManager.kt` & `quickcontrols/QuickControlsController.kt` — Battery, network speed, SIM, Bluetooth earbuds, DND, Wi-Fi, brightness, volume, flashlight.
- `statusbar/IconBlacklistManager.kt`, `ShizukuShellUserService.kt`, `StatusBarColorResolver.kt` — Rootless system icon hiding via Shizuku/ADB.
- `api/LiveActivityAidlService.kt` & `LiveActivityBroadcastReceiver.kt` — Public external Live Activity API.
- `share/ShareTargetActivity.kt` — Android Share Sheet target ("Convert / Save with Island").
- `tile/IslandToolHubTileService.kt` — Quick Settings Tile to open the Hub.
- `update/AppUpdateManager.kt` & `SmartApkDeltaPatcher.kt` — Checks `raw.githubusercontent.com/.../main/update.json` (fallback GitHub Releases API), reuses ~85–90% unchanged ZIP entries locally from installed APK, downloads only changed HTTP Range chunks, verifies full SHA-256, installs via `FileProvider`.

### Tool Engines (`tools/`)
- `tools/hub/ToolHubManager.kt` — Aggregates all Hub tool controllers (`SmallToolsEngine`, `ClipboardAndShelfController`, `AiAndUsageEngine`, `WeatherTranslateAgentsEngine`, `ConversionManager`, `OnlineMusicManager`, `CaptureAndRecorderManager`).
- `tools/music/` — `YtMusicClient.kt`, `OnlineMusicManager.kt`, `OnlineMusicPlaybackService.kt`, `LocalMediaHelper.kt`, `LocalDeviceMediaRepository.kt`, `ChunkedRangeHttpDataSource.kt`, `ArtworkCache.kt`, `MusicModels.kt`, `ShazamSignatureGenerator.kt`, `HumMelodyMatcher.kt`, `SongRecognizerManager.kt` (InnerTube YouTube Music streaming + local Audio & Video-as-Audio Dynamic Island playback + phone & SD card MediaStore audio/video browser + ExoPlayer + MediaSession + 2-page unified Song & Gojol Finder with auto-hybrid phone/ambient capture, voice words & YIN/DTW/Gemini Hum-to-Search).
- `tools/downloader/` — `VideoDownloadManager.kt`, `VideoDownloadService.kt`, `YoutubeDlEngineHolder.kt`, `MediaStoreSaver.kt`, `DownloaderModels.kt` (wraps `third_party/ytdlp-*`).
- `tools/converter/` — `ConversionManager.kt`, `ConversionFormat.kt`, `DocumentCodecs.kt`, `DocumentStructure.kt`, `PdfAndOcrEngine.kt`, `ImageAndMediaCodecs.kt`, `MediaConverter.kt`, `FileActionsToolkit.kt` (offline doc/image/OCR/audio/video conversion with Bangla Unicode font support).
- `tools/capture/MediaAndAudioControllers.kt` — Voice recorder, MediaProjection screen recorder & screenshot capture.

### UI & Theming (`ui/`)
- `ui/theme/Theme.kt` — `DynamicIslandTheme(palette)` (drives BOTH main app & floating overlay from `CrestPalette`; Material You `dynamicColor` is **OFF by default** so OEM wallpaper colors never override the chosen theme).
- `ui/hub/CrestThemeTokens.kt` — `resolveCrestPalette()`, `resolveGlassMetrics(glossiness)`, `GlassStudioBackdrop`, `LocalCrestPalette`, `LocalIsOverlaySurface`. Defines all 24 UI themes (10 Designer UI Kits incl. `Frosted Glass` 0.60–0.90 + 14 Developer Palettes).
- `ui/hub/AppThemeGallery.kt` — `Customize → App & Hub UI Themes` studio + `GlassGlossinessControlCard` (`0.60–0.90` timeline scrubber).
- `ui/hub/ChargingAnimationGallery.kt` — `Customize → Charging Bubble Animations` live preview studio (split-pill mockup + interactive battery `%` scrubber + 10 live-animated style cards).
- `ui/hub/ExpandedToolHubPanel.kt` — Floating & in-app Tool-Hub shell (header, search, profile switcher, pin toggle, active tool router, bottom dock).
- `ui/hub/HubDockNavBar.kt`, `HubStyledIcon.kt` & `AnimatedHubIcons.kt` — 17 animated bottom dock bar styles × 30 icon packs (14 Live Procedural Animated + 16 Static = 510 combinations), with clipped interior indicators, seamless right Settings cap join, and 36 bespoke Canvas animated icons.
- `ui/hub/tools/` — UI tabs for all 35 tools (`MediaAndSystemTabs.kt`, `OnlineMusicTab.kt`, `DeviceMediaBrowserSection.kt`, `SwipeToDeleteComponents.kt`, `SongFinderTab.kt`, `FilesConverterTab.kt`, `VideoDownloaderTab.kt`, `ProductivityTabs.kt`, `AiAndInfoTabs.kt`, `SmallUtilityTabs.kt`).
- `ui/screens/` — `DashboardScreen.kt` (live preview, Above-Status-Bar Accessibility recovery banner, service & custom status bar toggles, permission health, sandbox, app updater card), `CustomizationScreen.kt`, `AppsAndFiltersScreen.kt`, `SettingsHubScreen.kt`, `HistoryAndAdvancedScreen.kt`, `OnboardingScreen.kt`.
- `ui/wizard/FirstRunWizardScreen.kt` — 5-page first-run Crest Setup Wizard.
- `ui/components/AppUpdateDialog.kt` & `LivePreviewBanner.kt`.
- `ui/state/MainViewModel.kt`, `AppsViewModel.kt`, `PermissionHelper.kt`.

### Tests (`app/src/test/java/com/island/dynamic/`)
- `IslandCoreUnitTests.kt` (49 tests: OTP, Bangla numerals, DND, cutout geometry, `computeOverlayTopY`, `computeCenteredHorizontalOffsetPx`, `shouldAttachOverlayWindow`, settings migrations, theme/glass metrics, Smart Delta patcher, music client/queue + VISIONOS audio-only HLS parser + strictly scoped YouTube Music/Web 2026 `lockupViewModel`/Mix playlist parsers + Saved Links Vault & Library swipe-delete/undo + local phone/SD card `LocalDeviceMediaRepository`, downloader URL utils + playlist picker & thumbnail derivation, small tools, Song Finder 30s sliding windows + YIN/DTW hum matcher + auto headphone routing + swipe-delete & undo restore, sticky Now Playing retention, 30 Hub icon packs incl. 14 live animated styles, zero/tiny-frame dock geometry crash regression, local audio & video-as-audio intent helper, 10 Charging Bubble Animation styles + waterline math + backward-compatible settings JSON, landscape cutout rejection + fullscreen auto-hide + outside-tap scrim & Back interception policies, and remote `my-wallpaper-library` catalog parser + cache-busting auto-sync + CDN fallback + ID sanitization).
- `FileConverterUnitTests.kt` (7 tests: Markdown/HTML/RTF/DOCX/EPUB/PDF conversion & Bangla text handling).

---

## 4. Critical Guardrails — DO NOT BREAK

Read every rule below before editing related code:

1. **Above-Status-Bar Overlay Z-Order & Cutout-Only Visibility (`OverlayWindowHost.kt`, `IslandForegroundService.kt`):**
   - The floating Dynamic Island overlay ONLY mounts via `TYPE_ACCESSIBILITY_OVERLAY` (Layer 31) when `IslandAccessibilityService.activeInstance != null` (`shouldAttachOverlayWindow()`). When Accessibility is off or paused (e.g., on fresh install or after an APK update on MIUI/HyperOS), the floating pill stays cleanly hidden instead of mounting a misaligned `TYPE_APPLICATION_OVERLAY` below the camera cutout, and immediately appears at the exact camera cutout as soon as Accessibility connects.
   - Keep `params.fitInsetsTypes = 0`, `params.isFitInsetsIgnoringVisibility = true`, and `LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS` on API 30+ so Android 11–15 / MIUI / HyperOS never clip or push the island under the status bar.
   - Never mount `statusBarView` when `settings.statusBarEnabled == false`, and always restack `islandRootContainer` strictly above `statusBarView` when Custom Status Bar is enabled.
2. **Direct Native Collapsed Touch Handling (`IslandHostRootContainer` in `OverlayWindowHost.kt`):**
   - Collapsed (`IDLE` / `COMPACT_ACTIVITY`) taps, double-taps, long-presses, and swipes are handled directly in `FrameLayout.dispatchTouchEvent(MotionEvent)` — **do NOT revert this to Compose `pointerInput`** (Compose pointer scopes cancel/freeze near camera cutouts on MIUI/HyperOS).
   - Default `opensOn` MUST remain `IslandOpenDestination.HUB` (`settingsRevision = 4`) so tapping the pill opens the Tool-Hub reliably even while charging or playing media.
3. **OEM Cross-Window Blur Safety (`FLAG_BLUR_BEHIND`):**
   - Always guard `FLAG_BLUR_BEHIND` with `windowManager.isCrossWindowBlurEnabled` AND keep the `crossWindowBlurSupported = false` catch/retry fallback in both `addView` and `updateViewLayout`, because Xiaomi/MIUI/HyperOS devices can reject `FLAG_BLUR_BEHIND` on overlays.
4. **First-Run Setup Wizard Must Never Re-Appear After Updates (`MainActivity.kt`, `SettingsRepository.kt`):**
   - Keep `isSettingsLoaded` gating AND the synchronous `SharedPreferences("island_boot_flags")` flag AND `health.minimumReady` auto-skip. Never show the wizard while DataStore is still loading on cold start.
5. **True Accessibility Health Check (`PermissionHelper.kt`):**
   - `accessibilityGranted` requires BOTH `isEnabled(context)` AND `IslandAccessibilityService.isRunning()` (`activeInstance != null`), because MIUI/HyperOS can leave Accessibility listed as enabled in Settings even after killing the process on update.
6. **App-Wide Crest Theme Default (`Theme.kt`, `CrestThemeTokens.kt`):**
   - Keep `DynamicIslandTheme(palette)` unified across the main app AND floating overlay, with Material You `dynamicColor` OFF by default (`Crest Slate` `#1E2225` / `#EDE0C4` default).
7. **Release Build Minification (`app/build.gradle.kts`):**
   - Keep `isMinifyEnabled = false` and `isShrinkResources = false` in `release` unless full ProGuard keep rules are added and tested for Hilt, Jetpack Compose, `kotlinx.serialization`, PDFBox, ML Kit, Shizuku, and `ytdlp-*`.
8. **Smart Delta Updater Contract (`SmartApkDeltaPatcher.kt`, `AppUpdateManager.kt`, `update.json`):**
   - Any APK release uploaded to GitHub Releases MUST include matching `.apk.delta.json` files and update `update.json`. Never break SHA-256 verification before install.
9. **Bilingual Parity:**
   - Every new user-facing string added to `app/src/main/res/values/strings.xml` MUST have a matching Bengali translation in `app/src/main/res/values-bn/strings.xml`.
10. **Third-Party Modules (`third_party/ytdlp-*`):**
    - Treat `third_party/` as read-only vendor code unless the user explicitly asks to modify yt-dlp/FFmpeg bindings.
11. **Media Pill Cleanup (`MediaSessionMonitor.kt`, `OnlineMusicManager.kt`):**
    - Stopped/paused/inactive media sessions MUST clear from the collapsed Dynamic Island pill rather than remaining stuck.
12. **Security & Privacy:**
    - Zero telemetry. Never commit API keys, keystores, or GitHub personal access tokens. Always audit staged files for leaked tokens before committing.

---

## 5. How to Add a New Hub Tool (Exact 5-Step Pattern)

When asked to add a new tool to the Tool-Hub:
1. Add the enum entry to `HubToolId` in `domain/model/HubModels.kt` (set `defaultEnabled` appropriately).
2. Add any Room entity/DAO in `data/local/db/HubEntities.kt` & `HubDaos.kt` (increment `IslandDatabase` version + provide fallback/migration cleanly) or settings fields in `IslandSettings.kt` (with default values so old JSON deserializes cleanly!).
3. Add logic/state in `tools/hub/` (or a new controller injected into `ToolHubManager.kt`).
4. Add the Composable UI tab under `ui/hub/tools/` and wire its route in `ui/hub/ExpandedToolHubPanel.kt` + icon mapping in `ui/hub/HubStyledIcon.kt`.
5. Add English + Bengali strings (`values/strings.xml` & `values-bn/strings.xml`) and unit tests in `IslandCoreUnitTests.kt`, then run `:app:testDebugUnitTest :app:lintVitalRelease`.

---

## 6. Agent Working Protocol

- **Make minimal, surgical edits:** Only modify files directly required for the user's request; never refactor unrelated screens or delete existing tools/themes.
- **Read targeted files only:** Use Section 3 above to open only the 2–5 files relevant to your task instead of scanning the whole repo.
- **Verify every change:** Run `./gradlew :app:testDebugUnitTest` (and `:app:lintVitalRelease` for UI/resource/manifest changes) before reporting completion.
- **Keep this file accurate:** If you add a major module, change `settingsRevision`, bump `versionCode`/`versionName`, or introduce a new invariant, update `AGENTS.md` in the same commit.
