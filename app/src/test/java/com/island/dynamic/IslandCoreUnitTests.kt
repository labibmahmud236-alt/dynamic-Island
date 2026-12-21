package com.island.dynamic

import com.island.dynamic.core.util.Formatters
import com.island.dynamic.data.local.prefs.SettingsDataStore
import com.island.dynamic.domain.model.BatteryIconStyle
import com.island.dynamic.domain.model.CrestColorPreset
import com.island.dynamic.domain.model.CrestSurfaceStyle
import com.island.dynamic.domain.model.CrestVisualStyle
import com.island.dynamic.domain.model.CutoutGeometry
import com.island.dynamic.domain.model.HubDockStyle
import com.island.dynamic.domain.model.HubIconStyle
import com.island.dynamic.domain.model.HubToolId
import com.island.dynamic.domain.model.IslandOpenBehavior
import com.island.dynamic.domain.model.IslandOpenDestination
import com.island.dynamic.domain.model.IslandPresentationMode
import com.island.dynamic.domain.model.IslandScreenEdge
import com.island.dynamic.domain.model.IslandSettings
import com.island.dynamic.domain.model.IslandThemeStyle
import com.island.dynamic.domain.model.IslandUiState
import com.island.dynamic.domain.model.LiveActivityItem
import com.island.dynamic.domain.model.StatusBarBgMode
import com.island.dynamic.overlay.computeOverlayTopY
import com.island.dynamic.overlay.computeTargetIslandBoxSize
import com.island.dynamic.overlay.rendersPercentInside
import com.island.dynamic.system.cutout.CutoutDetector
import com.island.dynamic.system.update.AppUpdateManager
import com.island.dynamic.system.update.SmartApkDeltaPatcher
import com.island.dynamic.tools.downloader.AudioFormatPreset
import com.island.dynamic.tools.downloader.DownloaderUrlUtils
import com.island.dynamic.tools.downloader.VideoQualityPreset
import com.island.dynamic.tools.hub.SmallToolsEngine
import com.island.dynamic.tools.music.ChunkedRangeHttpDataSource
import com.island.dynamic.tools.music.MusicFormatUtils
import com.island.dynamic.tools.music.MusicQualityPref
import com.island.dynamic.tools.music.MusicQueueNavigator
import com.island.dynamic.tools.music.MusicRepeatMode
import com.island.dynamic.tools.music.MusicSearchFilter
import com.island.dynamic.tools.music.MusicTrack
import com.island.dynamic.tools.music.MusicUrlParser
import com.island.dynamic.tools.music.ShazamSignatureGenerator
import com.island.dynamic.tools.music.SongRecognizerManager
import com.island.dynamic.tools.music.YtMusicClient
import com.island.dynamic.ui.hub.resolveCrestPalette
import com.island.dynamic.ui.hub.resolveGlassMetrics
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IslandCoreUnitTests {

    @Test
    fun `otp extractor detects standard and bangla context codes`() {
        assertEquals(
            "849201",
            Formatters.extractOtpCode("bKash", "Your verification OTP is 849201. Do not share.")
        )
        assertEquals(
            "4519",
            Formatters.extractOtpCode("Alert", "Use security code 4519 to confirm login.")
        )
        assertEquals(
            "778899",
            Formatters.extractOtpCode("বিকাশ", "আপনার ভেরিফিকেশন কোড 778899।")
        )
        assertNull(
            Formatters.extractOtpCode("Dinner", "Let's meet at 2026 road tonight.")
        )
    }

    @Test
    fun `bangla numeral conversion converts digits when enabled`() {
        assertEquals("১২:৪৫", Formatters.toBanglaNumeralsIfNeeded("12:45", useBangla = true))
        assertEquals("৮৫%", Formatters.toBanglaNumeralsIfNeeded("85%", useBangla = true))
        assertEquals("12:45", Formatters.toBanglaNumeralsIfNeeded("12:45", useBangla = false))
    }

    @Test
    fun `dnd schedule handles overnight and daytime ranges correctly`() {
        // Overnight: 23:00 to 07:00
        assertTrue(Formatters.isWithinDndSchedule(23 * 60 + 30, 23, 0, 7, 0))
        assertTrue(Formatters.isWithinDndSchedule(2 * 60 + 15, 23, 0, 7, 0))
        assertFalse(Formatters.isWithinDndSchedule(14 * 60, 23, 0, 7, 0))

        // Daytime: 09:00 to 17:00
        assertTrue(Formatters.isWithinDndSchedule(12 * 60, 9, 0, 17, 0))
        assertFalse(Formatters.isWithinDndSchedule(20 * 60, 9, 0, 17, 0))
    }

    @Test
    fun `cutout clamped horizontal positioning keeps off-center hole punch inside screen`() {
        val leftCornerCutout = CutoutGeometry(
            hasCutout = true,
            centerXpx = 90f,
            topYpx = 18f,
            widthPx = 80f,
            heightPx = 80f,
            screenWidthPx = 1080,
            screenHeightPx = 2400,
            statusBarHeightPx = 96,
            density = 3f
        )
        // Expanded island (900px wide) cannot start at 90 - 450 = -360; must clamp >= padding (24px)
        val clampedLeft = CutoutDetector.computeClampedLeftX(
            cutout = leftCornerCutout,
            islandWidthPx = 900f,
            offsetXDp = 0f,
            edgePaddingDp = 8f
        )
        assertEquals(24, clampedLeft)

        // Centered cutout with small pill stays centered
        val centerCutout = leftCornerCutout.copy(centerXpx = 540f)
        val centeredLeft = CutoutDetector.computeClampedLeftX(
            cutout = centerCutout,
            islandWidthPx = 300f,
            offsetXDp = 0f
        )
        assertEquals(390, centeredLeft)
    }

    @Test
    fun `settings json serialization round trip preserves customization`() {
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val original = IslandSettings(
            idleWidthDp = 128f,
            themeStyle = IslandThemeStyle.GRADIENT_STROKE,
            batteryIconStyle = BatteryIconStyle.HYPEROS_CAPSULE,
            statusBarBgMode = StatusBarBgMode.AUTO,
            useBanglaNumerals = true,
            ignoredKeywords = listOf("promo", "sale")
        )
        val encoded = json.encodeToString(original)
        val decoded = json.decodeFromString<IslandSettings>(encoded)
        assertEquals(original, decoded)
    }

    @Test
    fun `battery icon themes distinguish inside vs outside percentage rendering`() {
        assertTrue(BatteryIconStyle.IPHONE_PILL.rendersPercentInside())
        assertTrue(BatteryIconStyle.HYPEROS_CAPSULE.rendersPercentInside())
        assertTrue(BatteryIconStyle.MINIMAL_BADGE.rendersPercentInside())
        assertFalse(BatteryIconStyle.IOS_CLASSIC.rendersPercentInside())
        assertFalse(BatteryIconStyle.RING_GAUGE.rendersPercentInside())
        assertEquals(10, BatteryIconStyle.entries.size)
    }

    @Test
    fun `default status bar auto-covers screen color and legacy settings migrate to v4`() {
        val defaults = IslandSettings()
        assertEquals(StatusBarBgMode.AUTO, defaults.statusBarBgMode)
        assertEquals(IslandOpenDestination.HUB, defaults.opensOn)
        assertEquals(IslandOpenBehavior.TAP, defaults.openGestureMode)
        assertEquals(SettingsDataStore.CURRENT_SETTINGS_REVISION, defaults.settingsRevision)

        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val v2Raw = """{"idleWidthDp":116.0,"statusBarBgMode":"TRANSPARENT","opensOn":"LIVE_ACTIVITY","settingsRevision":2}"""
        val decoded = json.decodeFromString<IslandSettings>(v2Raw)
        val (migrated, changed) = SettingsDataStore.migrateLegacySettingsIfNeeded(v2Raw, decoded)
        assertTrue(changed)
        assertEquals(StatusBarBgMode.AUTO, migrated.statusBarBgMode)
        assertEquals(IslandOpenDestination.HUB, migrated.opensOn)
        assertEquals(SettingsDataStore.CURRENT_SETTINGS_REVISION, migrated.settingsRevision)

        // v3 preserves custom statusBarBgMode while upgrading opensOn to HUB in v4
        val v3Raw = """{"idleWidthDp":116.0,"statusBarBgMode":"TRANSPARENT","opensOn":"LIVE_ACTIVITY","settingsRevision":3}"""
        val v3Decoded = json.decodeFromString<IslandSettings>(v3Raw)
        val (v3Migrated, v3Changed) = SettingsDataStore.migrateLegacySettingsIfNeeded(v3Raw, v3Decoded)
        assertTrue(v3Changed)
        assertEquals(StatusBarBgMode.TRANSPARENT, v3Migrated.statusBarBgMode)
        assertEquals(IslandOpenDestination.HUB, v3Migrated.opensOn)

        val v4Raw = """{"idleWidthDp":116.0,"statusBarBgMode":"TRANSPARENT","opensOn":"HUB","settingsRevision":4}"""
        val v4Decoded = json.decodeFromString<IslandSettings>(v4Raw)
        val (kept, keptChanged) = SettingsDataStore.migrateLegacySettingsIfNeeded(v4Raw, v4Decoded)
        assertFalse(keptChanged)
        assertEquals(StatusBarBgMode.TRANSPARENT, kept.statusBarBgMode)
    }

    @Test
    fun `network speed formatter renders bytes kb mb and bangla numerals accurately`() {
        assertEquals("0 B/s", Formatters.formatNetworkSpeed(0L, useBanglaNumerals = false))
        assertEquals("13.1 KB/s", Formatters.formatNetworkSpeed(13_414L, useBanglaNumerals = false))
        assertEquals("400 KB/s", Formatters.formatNetworkSpeed(409_600L, useBanglaNumerals = false))
        assertEquals("2.5 MB/s", Formatters.formatNetworkSpeed(2_621_440L, useBanglaNumerals = false))
        assertEquals("১৩.১ KB/s", Formatters.formatNetworkSpeed(13_414L, useBanglaNumerals = true))
    }

    @Test
    fun `cutout topY supports smooth negative upward nudge down to zero edge`() {
        val cutout = CutoutGeometry(
            hasCutout = true,
            centerXpx = 540f,
            topYpx = 24f,
            widthPx = 90f,
            heightPx = 72f,
            screenWidthPx = 1080,
            screenHeightPx = 2400,
            statusBarHeightPx = 96,
            density = 3f
        )
        val neutralY = CutoutDetector.computeTopY(cutout, islandHeightPx = 90f, topMarginDp = 6f, offsetYDp = 0f)
        val nudgedUpY = CutoutDetector.computeTopY(cutout, islandHeightPx = 90f, topMarginDp = 6f, offsetYDp = -5f)
        val clampedZeroY = CutoutDetector.computeTopY(cutout, islandHeightPx = 90f, topMarginDp = 6f, offsetYDp = -40f)
        assertTrue(nudgedUpY < neutralY)
        assertEquals(0, clampedZeroY)
    }

    @Test
    fun `legacy NOTICES_CALENDAR json migrates cleanly into separate CALENDAR and NOTICES tools`() {
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; coerceInputValues = true }
        val legacyRaw = """{"enabledToolsOrder":["OVERVIEW","NOTICES_CALENDAR","FILES_CONVERTER"],"settingsRevision":4}"""
        val sanitized = SettingsDataStore.sanitizeLegacyEnums(legacyRaw)
        val decoded = json.decodeFromString<IslandSettings>(sanitized)
        val (migrated, changed) = SettingsDataStore.migrateLegacySettingsIfNeeded(sanitized, decoded)
        assertTrue(HubToolId.CALENDAR in migrated.enabledToolsOrder)
        assertTrue(HubToolId.NOTICES in migrated.enabledToolsOrder)
        assertFalse(changed)
    }

    @Test
    fun `calc engine evaluates natural language math units time and percentages`() {
        assertEquals("300", SmallToolsEngine.evaluateCalcLine("20% of 1500"))
        assertEquals("15:15", SmallToolsEngine.evaluateCalcLine("14:30 + 45m"))
        assertEquals("12", SmallToolsEngine.evaluateCalcLine("sqrt(144)"))
        assertEquals("212 °F", SmallToolsEngine.evaluateCalcLine("100 c to f"))
        val kmToMiles = SmallToolsEngine.evaluateCalcLine("5 km in miles")
        assertTrue(kmToMiles != null && kmToMiles.startsWith("3.106") && kmToMiles.endsWith("mi"))
        assertEquals("345", SmallToolsEngine.evaluateCalcLine("(250 + 50) * 1.15"))
    }

    @Test
    fun `crest theme palette resolves dark pure black light and material corner radius`() {
        val slate = resolveCrestPalette(IslandSettings())
        assertFalse(slate.isLight)
        assertEquals(14, slate.cardCornerDp)

        val pure = resolveCrestPalette(IslandSettings(hubPureBlack = true))
        assertEquals(androidx.compose.ui.graphics.Color(0xFF000000), pure.bg)

        val lightMat = resolveCrestPalette(
            IslandSettings(
                hubColorPreset = CrestColorPreset.GITHUB_LIGHT,
                hubStyleMode = CrestVisualStyle.MATERIAL
            )
        )
        assertTrue(lightMat.isLight)
        assertTrue(lightMat.isMaterial)
        assertEquals(20, lightMat.cardCornerDp)
    }

    @Test
    fun `downloader url utils extract links detect platforms and expose quality presets`() {
        assertTrue(HubToolId.VIDEO_DOWNLOADER in HubToolId.defaultEnabledList())

        val ytUrl = DownloaderUrlUtils.extractFirstUrl("Watch this cool video: https://youtu.be/dQw4w9WgXcQ?si=abc")
        assertEquals("https://youtu.be/dQw4w9WgXcQ?si=abc", ytUrl)
        assertTrue(DownloaderUrlUtils.isValidHttpUrl(ytUrl))
        assertEquals("YouTube", DownloaderUrlUtils.detectPlatformLabel(ytUrl))

        val bareDomain = DownloaderUrlUtils.extractFirstUrl("www.tiktok.com/@user/video/123456")
        assertEquals("https://www.tiktok.com/@user/video/123456", bareDomain)
        assertEquals("TikTok", DownloaderUrlUtils.detectPlatformLabel(bareDomain))

        assertEquals("Instagram", DownloaderUrlUtils.detectPlatformLabel("https://www.instagram.com/reel/C12345/"))
        assertEquals("Facebook", DownloaderUrlUtils.detectPlatformLabel("https://fb.watch/xyz987/"))
        assertEquals("Pinterest", DownloaderUrlUtils.detectPlatformLabel("https://pin.it/abc123"))

        assertFalse(DownloaderUrlUtils.isValidHttpUrl("not a url"))
        assertEquals("bv*[height<=1080]+ba/b[height<=1080]/b", VideoQualityPreset.P1080.formatSelector)
        assertEquals("mp3", AudioFormatPreset.MP3_320.ytDlpCodec)
        assertEquals("320K", AudioFormatPreset.MP3_320.qualityArg)
    }

    @Test
    fun `online music utils parse durations thumbnails and synced lrc lyrics`() {
        assertTrue(HubToolId.MUSIC_STREAMER in HubToolId.defaultEnabledList())
        assertTrue(HubToolId.NOW_PLAYING in HubToolId.defaultEnabledList())

        assertEquals(239_000L, MusicFormatUtils.parseDurationToMs("3:59"))
        assertEquals(3_665_000L, MusicFormatUtils.parseDurationToMs("1:01:05"))
        assertEquals("3:59", MusicFormatUtils.formatMs(239_000L))
        assertEquals("1:01:05", MusicFormatUtils.formatMs(3_665_000L))

        val upgraded = MusicFormatUtils.upgradeThumbnailUrl(
            "https://lh3.googleusercontent.com/abc=w120-h120-l90-rj",
            "WOcJMtfOl2Y"
        )
        assertTrue(upgraded.contains("=w544-h544-l90-rj"))
        assertEquals(
            "https://i.ytimg.com/vi/WOcJMtfOl2Y/hqdefault.jpg",
            MusicFormatUtils.upgradeThumbnailUrl("", "WOcJMtfOl2Y")
        )

        val lrc = """
            [00:12.50]First line of song
            [00:25.00]Second chorus line
            [01:02.10]Final verse
        """.trimIndent()
        val parsed = MusicFormatUtils.parseLrcLyrics(lrc)
        assertEquals(3, parsed.size)
        assertEquals(12_500L, parsed[0].timeMs)
        assertEquals("Second chorus line", parsed[1].text)
        assertEquals(0, MusicFormatUtils.activeLyricIndex(parsed, 15_000L))
        assertEquals(1, MusicFormatUtils.activeLyricIndex(parsed, 30_000L))
        assertEquals(2, MusicFormatUtils.activeLyricIndex(parsed, 70_000L))
    }

    @Test
    fun `yt music innerTube parsers extract search tracks radio queue and quality audio formats`() {
        val searchJson = """
            {
              "contents": {
                "musicShelfRenderer": {
                  "contents": [
                    {
                      "musicResponsiveListItemRenderer": {
                        "playlistItemData": { "videoId": "WOcJMtfOl2Y" },
                        "flexColumns": [
                          { "musicResponsiveListItemFlexColumnRenderer": { "text": { "runs": [ { "text": "ঐ খুঁটিহীন নীল আকাশ" } ] } } },
                          { "musicResponsiveListItemFlexColumnRenderer": { "text": { "runs": [ { "text": "i Studio" }, { "text": " • " }, { "text": "3:59" } ] } } }
                        ],
                        "thumbnail": {
                          "musicThumbnailRenderer": {
                            "thumbnail": { "thumbnails": [ { "url": "https://yt3.googleusercontent.com/img=w120-h120-l90-rj" } ] }
                          }
                        }
                      }
                    }
                  ]
                }
              }
            }
        """.trimIndent()
        val parsedSearch = YtMusicClient.parseSearchResponse(searchJson, MusicSearchFilter.SONGS)
        assertEquals(1, parsedSearch.tracks.size)
        assertEquals("WOcJMtfOl2Y", parsedSearch.tracks[0].videoId)
        assertEquals("ঐ খুঁটিহীন নীল আকাশ", parsedSearch.tracks[0].title)
        assertEquals("i Studio", parsedSearch.tracks[0].artist)
        assertEquals(239_000L, parsedSearch.tracks[0].durationMs)

        val playerJson = JSONObject(
            """
            {
              "videoDetails": { "lengthSeconds": "240" },
              "streamingData": {
                "expiresInSeconds": "21540",
                "adaptiveFormats": [
                  { "mimeType": "audio/webm; codecs=\"opus\"", "averageBitrate": 58000, "url": "https://audio.example/low" },
                  { "mimeType": "audio/mp4; codecs=\"mp4a.40.2\"", "averageBitrate": 128000, "url": "https://audio.example/med" },
                  { "mimeType": "audio/webm; codecs=\"opus\"", "averageBitrate": 162000, "contentLength": "5798563", "url": "https://audio.example/high" }
                ]
              }
            }
            """.trimIndent()
        )
        val high = YtMusicClient.selectBestAudioFormat(playerJson, "WOcJMtfOl2Y", MusicQualityPref.AUTO_HIGH, "UA", "VISIONOS")
        val med = YtMusicClient.selectBestAudioFormat(playerJson, "WOcJMtfOl2Y", MusicQualityPref.MEDIUM, "UA", "VISIONOS")
        val low = YtMusicClient.selectBestAudioFormat(playerJson, "WOcJMtfOl2Y", MusicQualityPref.DATA_SAVER, "UA", "VISIONOS")
        assertEquals("https://audio.example/high", high?.audioUrl)
        assertEquals(5798563L, high?.contentLength)
        assertEquals("https://audio.example/med", med?.audioUrl)
        assertEquals("https://audio.example/low", low?.audioUrl)
        assertEquals(5798563L, ChunkedRangeHttpDataSource.parseTotalFromContentRange("bytes 0-524287/5798563"))
        assertEquals(-1L, ChunkedRangeHttpDataSource.parseTotalFromContentRange("bytes 0-524287/*"))
    }

    @Test
    fun `github app updater compares semver and parses api web and manifest releases`() {
        assertTrue(AppUpdateManager.isVersionNewer("v1.0.1", 0, "1.0.0", 1))
        assertTrue(AppUpdateManager.isVersionNewer("1.10.0", 0, "1.2.9", 1))
        assertTrue(AppUpdateManager.isVersionNewer("1.0.0", 2, "1.0.0", 1))
        assertFalse(AppUpdateManager.isVersionNewer("v1.0.0", 1, "1.0.0", 1))
        assertFalse(AppUpdateManager.isVersionNewer("0.9.9", 0, "1.0.0", 1))

        val apiJson = """
            {
              "tag_name": "v1.2.0",
              "name": "Dynamic Island v1.2.0",
              "body": "Added new features",
              "draft": false,
              "html_url": "https://github.com/labibmahmud236-alt/dynamic-Island/releases/tag/v1.2.0",
              "assets": [
                {
                  "name": "DynamicIsland-v1.2.0-release.apk",
                  "size": 150000000,
                  "browser_download_url": "https://github.com/labibmahmud236-alt/dynamic-Island/releases/download/v1.2.0/DynamicIsland-v1.2.0-release.apk"
                }
              ]
            }
        """.trimIndent()
        val parsedApi = AppUpdateManager.parseGitHubReleaseApiJson(apiJson)
        assertEquals("1.2.0", parsedApi?.versionName)
        assertEquals(150000000L, parsedApi?.apkSizeBytes)
        assertTrue(parsedApi?.apkUrl?.endsWith(".apk") == true)

        val expandedHtml = """
            <a href="/labibmahmud236-alt/dynamic-Island/releases/download/v1.2.0/DynamicIsland-v1.2.0-release.apk">APK</a>
        """.trimIndent()
        val parsedWeb = AppUpdateManager.parseGitHubExpandedAssetsHtml("v1.2.0", expandedHtml)
        assertEquals("1.2.0", parsedWeb?.versionName)
        assertEquals(
            "https://github.com/labibmahmud236-alt/dynamic-Island/releases/download/v1.2.0/DynamicIsland-v1.2.0-release.apk",
            parsedWeb?.apkUrl
        )

        val manifestJson = """
            {
              "tagName": "v1.3.0",
              "versionName": "1.3.0",
              "versionCode": 4,
              "releaseTitle": "Release 1.3",
              "changelog": "Faster music streaming",
              "apkUrl": "https://github.com/labibmahmud236-alt/dynamic-Island/releases/download/v1.3.0/app.apk",
              "apkSizeBytes": 145000000
            }
        """.trimIndent()
        val parsedManifest = AppUpdateManager.parseUpdateManifestJson(manifestJson)
        assertEquals("1.3.0", parsedManifest?.versionName)
        assertEquals(4, parsedManifest?.versionCode)

        val highest = AppUpdateManager.selectHighestRelease(listOfNotNull(parsedApi, parsedWeb, parsedManifest))
        assertEquals("1.3.0", highest?.versionName)
    }

    @Test
    fun `music url parser and youtube web parsers extract playlists single videos and headers`() {
        val plUrl = "Check out this gojol playlist https://youtube.com/playlist?list=PL0LcMeEuj9ffUHXnQcf88NspyU186A1b3&si=xyz"
        val extractedPl = MusicUrlParser.extractFirstUrl(plUrl)
        assertEquals("PL0LcMeEuj9ffUHXnQcf88NspyU186A1b3", MusicUrlParser.extractYoutubePlaylistId(extractedPl))
        assertTrue(MusicUrlParser.isYoutubeUrl(extractedPl))

        val watchWithList = "https://music.youtube.com/watch?v=2jOUFfFCEyk&list=RDAMVM2jOUFfFCEyk"
        assertEquals("2jOUFfFCEyk", MusicUrlParser.extractYoutubeVideoId(watchWithList))
        assertEquals("RDAMVM2jOUFfFCEyk", MusicUrlParser.extractYoutubePlaylistId(watchWithList))

        assertEquals("QRvb8e9P0Ck", MusicUrlParser.extractYoutubeVideoId("https://youtu.be/QRvb8e9P0Ck?t=12"))
        assertEquals("abcDEF12345", MusicUrlParser.extractYoutubeVideoId("https://youtube.com/shorts/abcDEF12345"))
        assertTrue(MusicUrlParser.isSpotifyOrAppleMusicUrl("https://open.spotify.com/track/4cOdK2wGLETKBW3PvgPWqT"))

        val webSearchJson = """
            {
              "contents": {
                "videoRenderer": {
                  "videoId": "aIT9RO7xhZk",
                  "title": { "runs": [ { "text": "Popular Bangla Gojol Collection" } ] },
                  "ownerText": { "runs": [ { "text": "Tune Hut" } ] },
                  "lengthText": { "simpleText": "1:39:55" },
                  "thumbnail": { "thumbnails": [ { "url": "https://i.ytimg.com/vi/aIT9RO7xhZk/hqdefault.jpg" } ] }
                },
                "playlistRenderer": {
                  "playlistId": "PL0LcMeEuj9ffUHXnQcf88NspyU186A1b3",
                  "title": { "simpleText": "Top Gojol Playlist" },
                  "videoCount": "25"
                }
              }
            }
        """.trimIndent()
        val parsedWeb = YtMusicClient.parseYoutubeWebSearchResponse(webSearchJson)
        assertEquals(1, parsedWeb.tracks.size)
        assertEquals("aIT9RO7xhZk", parsedWeb.tracks[0].videoId)
        assertEquals("Tune Hut", parsedWeb.tracks[0].artist)
        assertEquals(5_995_000L, parsedWeb.tracks[0].durationMs)
        assertEquals(1, parsedWeb.playlists.size)
        assertEquals("VLPL0LcMeEuj9ffUHXnQcf88NspyU186A1b3", parsedWeb.playlists[0].browseId)

        val plHeaderJson = JSONObject("""{"header":{"musicResponsiveHeaderRenderer":{"title":{"runs":[{"text":"My Bangla Gojol Mix"}]}}}}""")
        assertEquals("My Bangla Gojol Mix", YtMusicClient.parsePlaylistHeaderTitle(plHeaderJson))
    }

    @Test
    fun `music queue navigator advances and reverses in strict serial order and restores order after shuffle`() {
        val tenTracks = (1..10).map { i -> MusicTrack(videoId = "vid_$i", title = "Song #$i") }
        val (queue, startIdx) = MusicQueueNavigator.buildSerialQueue(
            track = tenTracks.first(),
            contextQueue = tenTracks,
            existingQueue = emptyList()
        )
        assertEquals(10, queue.size)
        assertEquals(0, startIdx)

        // Pressing Next walks strictly 1 -> 2 -> 3 -> ... -> 10
        var idx = startIdx
        for (expected in 1..9) {
            idx = MusicQueueNavigator.computeNextIndex(idx, queue.size, MusicRepeatMode.OFF, autoAdvanced = false)
            assertEquals(expected, idx)
            assertEquals("vid_${expected + 1}", queue[idx].videoId)
        }
        assertEquals(-1, MusicQueueNavigator.computeNextIndex(9, queue.size, MusicRepeatMode.OFF, autoAdvanced = false))
        assertEquals(0, MusicQueueNavigator.computeNextIndex(9, queue.size, MusicRepeatMode.ALL, autoAdvanced = false))

        // Repeat One stays on same song only on auto-advance, manual Next still moves serially
        assertEquals(3, MusicQueueNavigator.computeNextIndex(3, queue.size, MusicRepeatMode.ONE, autoAdvanced = true))
        assertEquals(4, MusicQueueNavigator.computeNextIndex(3, queue.size, MusicRepeatMode.ONE, autoAdvanced = false))

        // Pressing Previous walks strictly 10 -> 9 -> ... -> 1
        idx = 9
        for (expected in 8 downTo 0) {
            idx = MusicQueueNavigator.computePreviousIndex(idx, queue.size, MusicRepeatMode.OFF)
            assertEquals(expected, idx)
        }
        assertEquals(0, MusicQueueNavigator.computePreviousIndex(0, queue.size, MusicRepeatMode.OFF))
        assertEquals(9, MusicQueueNavigator.computePreviousIndex(0, queue.size, MusicRepeatMode.ALL))

        // Toggling shuffle keeps current track at 0 and restoring serial backup brings back exact 1..10 order
        val (shuffled, shufIdx) = MusicQueueNavigator.buildShuffledQueueKeepingCurrent(
            queue = queue,
            currentIndex = 4,
            random = kotlin.random.Random(42)
        )
        assertEquals(0, shufIdx)
        assertEquals("vid_5", shuffled[0].videoId)
        assertEquals(10, shuffled.map { it.videoId }.distinct().size)

        val (restored, restoredIdx) = MusicQueueNavigator.restoreSerialQueue(
            serialBackup = queue,
            activeQueue = shuffled,
            currentVideoId = "vid_5"
        )
        assertEquals(tenTracks.map { it.videoId }, restored.map { it.videoId })
        assertEquals(4, restoredIdx)
    }

    @Test
    fun `compact media pill honors user configured width and height without covering network icons`() {
        val cutout = CutoutGeometry(
            hasCutout = true,
            centerXpx = 540f,
            topYpx = 18f,
            widthPx = 96f,
            heightPx = 84f,
            screenWidthPx = 1080,
            screenHeightPx = 2400,
            statusBarHeightPx = 96,
            density = 3f
        )
        val media = LiveActivityItem.MediaActivity(
            packageName = "com.island.dynamic",
            appName = "Island Music",
            title = "Long Bangla Gojol Title That Must Never Stretch Pill",
            artist = "Kalarab",
            isPlaying = true,
            positionMs = 15_000L,
            durationMs = 210_000L
        )

        // User manually set 104x29 dp: compact media pill must stay EXACTLY 104x29 dp
        val customState = IslandUiState(
            presentationMode = IslandPresentationMode.COMPACT_ACTIVITY,
            primaryActivity = media,
            cutout = cutout,
            settings = IslandSettings(
                matchCutoutSizeInIdle = false,
                idleWidthDp = 104f,
                idleHeightDp = 29f
            )
        )
        val (customW, customH, _) = computeTargetIslandBoxSize(customState, isPreviewMode = false)
        assertEquals(104f, customW.value, 0.01f)
        assertEquals(29f, customH.value, 0.01f)

        // Auto-match camera cutout mode on 360dp phone: stays safely inside center zone (<= 136dp)
        val autoState = customState.copy(
            settings = IslandSettings(
                matchCutoutSizeInIdle = true,
                idleWidthDp = 112f,
                idleHeightDp = 34f
            )
        )
        val (autoW, autoH, _) = computeTargetIslandBoxSize(autoState, isPreviewMode = false)
        assertTrue("Expected compact width <= 136dp so network icons remain visible, got ${autoW.value}", autoW.value <= 136f)
        assertTrue("Expected compact width >= 88dp, got ${autoW.value}", autoW.value >= 88f)
        assertEquals(28f, autoH.value, 0.01f)
    }

    @Test
    fun `app updater selects abi matched smaller apk and builds contiguous parallel chunks`() {
        val apiJson = """
            {
              "tag_name": "v1.0.3",
              "name": "Dynamic Island v1.0.3",
              "body": "Fast parallel updater + serial music",
              "draft": false,
              "html_url": "https://github.com/labibmahmud236-alt/dynamic-Island/releases/tag/v1.0.3",
              "assets": [
                {
                  "name": "DynamicIsland-v1.0.3-universal.apk",
                  "size": 149000000,
                  "browser_download_url": "https://github.com/labibmahmud236-alt/dynamic-Island/releases/download/v1.0.3/DynamicIsland-v1.0.3-universal.apk"
                },
                {
                  "name": "DynamicIsland-v1.0.3-arm64-v8a.apk",
                  "size": 95000000,
                  "browser_download_url": "https://github.com/labibmahmud236-alt/dynamic-Island/releases/download/v1.0.3/DynamicIsland-v1.0.3-arm64-v8a.apk"
                },
                {
                  "name": "DynamicIsland-v1.0.3-armeabi-v7a.apk",
                  "size": 88000000,
                  "browser_download_url": "https://github.com/labibmahmud236-alt/dynamic-Island/releases/download/v1.0.3/DynamicIsland-v1.0.3-armeabi-v7a.apk"
                }
              ]
            }
        """.trimIndent()

        val arm64Pick = AppUpdateManager.parseGitHubReleaseApiJson(apiJson, listOf("arm64-v8a", "armeabi-v7a"))
        assertEquals("arm64-v8a", arm64Pick?.abiLabel)
        assertEquals(95_000_000L, arm64Pick?.apkSizeBytes)
        assertTrue(arm64Pick?.apkUrl?.endsWith("-arm64-v8a.apk") == true)

        val armv7Pick = AppUpdateManager.parseGitHubReleaseApiJson(apiJson, listOf("armeabi-v7a"))
        assertEquals("armeabi-v7a", armv7Pick?.abiLabel)
        assertTrue(armv7Pick?.apkUrl?.endsWith("-armeabi-v7a.apk") == true)

        val fallbackPick = AppUpdateManager.parseGitHubReleaseApiJson(apiJson, listOf("x86_64"))
        assertEquals("universal", fallbackPick?.abiLabel)
        assertTrue(fallbackPick?.apkUrl?.endsWith("-universal.apk") == true)

        val manifestJson = """
            {
              "tagName": "v1.0.3",
              "versionName": "1.0.3",
              "versionCode": 4,
              "apkUrlArm64": "https://example.com/app-arm64-v8a.apk",
              "apkSizeBytesArm64": 95000000,
              "apkUrlArmv7": "https://example.com/app-armeabi-v7a.apk",
              "apkSizeBytesArmv7": 88000000,
              "apkUrl": "https://example.com/app-universal.apk",
              "apkSizeBytes": 149000000
            }
        """.trimIndent()
        val mArm64 = AppUpdateManager.parseUpdateManifestJson(manifestJson, listOf("arm64-v8a"))
        assertEquals("https://example.com/app-arm64-v8a.apk", mArm64?.apkUrl)
        assertEquals(95_000_000L, mArm64?.apkSizeBytes)

        val chunks = AppUpdateManager.buildDownloadChunks(95_500_000L, 1_048_576L)
        assertEquals(92, chunks.size)
        assertEquals(0L, chunks.first().first)
        assertEquals(95_499_999L, chunks.last().last)
        for (i in 1 until chunks.size) {
            assertEquals(chunks[i - 1].last + 1L, chunks[i].first)
        }
        assertEquals(95_500_000L, chunks.sumOf { it.last - it.first + 1L })
    }

    @Test
    fun `spotify embed and shadhin music link parsers extract playlists tracks audiobooks and meta tags`() {
        // URL detection & Spotify entity extraction
        assertTrue(MusicUrlParser.isShadhinMusicUrl("https://shadhinmusic.com/details/BK/433/?type=AUDIOBOOK"))
        assertTrue(MusicUrlParser.isSupportedMusicLink("https://shadhinmusic.com/details/BK/433/?type=AUDIOBOOK"))
        assertTrue(MusicUrlParser.isSpotifyUrl("https://open.spotify.com/playlist/37i9dQZF1DX0XUfTFmNBRM?si=abc"))
        assertEquals(
            "playlist" to "37i9dQZF1DX0XUfTFmNBRM",
            MusicUrlParser.extractSpotifyEntity("https://open.spotify.com/intl-en/playlist/37i9dQZF1DX0XUfTFmNBRM?si=xyz")
        )
        assertEquals(
            "track" to "4cOdK2wGLETKBW3PvgPWqT",
            MusicUrlParser.extractSpotifyEntity("https://open.spotify.com/track/4cOdK2wGLETKBW3PvgPWqT")
        )

        // Spotify Embed __NEXT_DATA__ playlist parsing
        val spotifyEmbedHtml = """
            <html><body>
            <script id="__NEXT_DATA__" type="application/json">
            {
              "props": {
                "pageProps": {
                  "state": {
                    "data": {
                      "entity": {
                        "type": "playlist",
                        "name": "Hot Hits Hindi",
                        "trackList": [
                          { "title": "Tu Mil Jaaye", "subtitle": "Arijit Singh,\u00A0Ed Sheeran", "duration": 215000 },
                          { "title": "Samjhawan", "subtitle": "Arijit Singh", "duration": 269000 }
                        ]
                      }
                    }
                  }
                }
              }
            }
            </script></body></html>
        """.trimIndent()
        val parsedSpotify = YtMusicClient.parseSpotifyEmbedNextData(spotifyEmbedHtml)
        assertEquals("playlist", parsedSpotify?.entityType)
        assertEquals("Hot Hits Hindi", parsedSpotify?.title)
        assertEquals(2, parsedSpotify?.tracks?.size)
        assertEquals("Tu Mil Jaaye", parsedSpotify?.tracks?.get(0)?.title)
        assertEquals("Arijit Singh, Ed Sheeran", parsedSpotify?.tracks?.get(0)?.artist)

        // Shadhin Music Audiobook metadata parsing (exact real-world structure)
        val shadhinBookHtml = """
            <html><head>
              <meta property="og:title" content="Book : Mayabi Jochnar Bosonte | Author : Mostaque Ahamed"/>
              <meta content="Listen to &#x27;Mayabi Jochnar Bosonte&#x27; by Mostaque Ahamed, narrated by Arin." property="og:description"/>
            </head><body><script>self.__next_f.push([1,"{\"titleBn\":\"মায়াবী জোছনার বসন্তে\"}"])</script></body></html>
        """.trimIndent()
        val shadhinBook = YtMusicClient.parseShadhinHtmlMetadata(
            "https://shadhinmusic.com/details/BK/433/?type=AUDIOBOOK",
            shadhinBookHtml
        )
        assertEquals("Mayabi Jochnar Bosonte", shadhinBook?.title)
        assertEquals("Mostaque Ahamed", shadhinBook?.artistOrAuthor)
        assertEquals("মায়াবী জোছনার বসন্তে", shadhinBook?.banglaTitle)
        assertEquals("Audiobook", shadhinBook?.contentKind)

        // Shadhin Music Song metadata parsing + placeholder rejection
        val shadhinSongHtml = """
            <html><head>
              <meta property="og:title" content="Amar Bhitor Bahire by Habib Wahid | Shadhin Music"/>
            </head></html>
        """.trimIndent()
        val shadhinSong = YtMusicClient.parseShadhinHtmlMetadata("https://shadhinmusic.com/details/S/5521", shadhinSongHtml)
        assertEquals("Amar Bhitor Bahire", shadhinSong?.title)
        assertEquals("Habib Wahid", shadhinSong?.artistOrAuthor)
        assertEquals("Song", shadhinSong?.contentKind)

        val shadhinInvalidHtml = """<meta property="og:title" content="undefined by undefined"/>"""
        assertNull(YtMusicClient.parseShadhinHtmlMetadata("https://shadhinmusic.com/details/S/100", shadhinInvalidHtml))

        // Flexible meta tag order & HTML entity decoding
        assertEquals(
            "Listen to 'Mayabi' & more",
            YtMusicClient.extractHtmlMetaContent("""<meta content="Listen to &#x27;Mayabi&#x27; &amp; more" property="og:description"/>""", "og:description")
        )
    }

    @Test
    fun `spotify embed keeps all 100 tracks including track 1 and shadhin relevance rejects unrelated songs`() {
        val tracksJson = (1..100).joinToString(",") { i ->
            """{"title":"Track Number $i","subtitle":"Artist $i","duration":${180_000 + i * 1000}}"""
        }
        val embed100 = """
            <script id="__NEXT_DATA__">
            {"props":{"pageProps":{"state":{"data":{"entity":{
              "type":"playlist",
              "name":"Top 100 Collection",
              "coverArt":{"sources":[{"url":"https://image-cdn-ak.spotifycdn.com/image/cover100"}]},
              "trackList":[$tracksJson]
            }}}}}}
            </script>
        """.trimIndent()
        val parsed100 = YtMusicClient.parseSpotifyEmbedNextData(embed100)
        assertEquals(100, parsed100?.tracks?.size)
        assertEquals("Track Number 1", parsed100?.tracks?.first()?.title)
        assertEquals("Track Number 100", parsed100?.tracks?.last()?.title)
        assertEquals("https://image-cdn-ak.spotifycdn.com/image/cover100", parsed100?.coverUrl)

        // Shadhin BK/269 skips episode titleBn and flags paid exclusive content
        val bk269Html = """
            <meta property="og:title" content="Book : Muthor Vetor Telesmati | Author : Sheikh Abdul Hakim"/>
            <script>self.__next_f.push([1,"{\"titleBn\":\"মুঠোর ভেতর তেলেসমাতি - পর্ব ০১\",\"isPaid\":false},{\"titleBn\":\"মুঠোর ভেতর তেলেসমাতি\",\"isPaid\":true},{\"isPaid\":true}"])</script>
        """.trimIndent()
        val bk269 = YtMusicClient.parseShadhinHtmlMetadata(
            "https://shadhinmusic.com/details/BK/269/?type=AUDIOBOOK&contentSubType=EPISODE",
            bk269Html
        )
        assertEquals("Muthor Vetor Telesmati", bk269?.title)
        assertEquals("মুঠোর ভেতর তেলেসমাতি", bk269?.banglaTitle)
        assertTrue(bk269?.isPaidExclusive == true)

        // Relevance filter accepts exact matches and strictly rejects unrelated songs
        assertTrue(
            YtMusicClient.isTrackRelevantToQuery(
                candidate = MusicTrack(videoId = "abc12345678", title = "Amar Bhitor Bahire - Habib Wahid", artist = "Habib Wahid"),
                expectedTitles = listOf("Amar Bhitor Bahire"),
                expectedArtist = "Habib Wahid"
            )
        )
        assertFalse(
            YtMusicClient.isTrackRelevantToQuery(
                candidate = MusicTrack(videoId = "tZVYeA7TskM", title = "Muthor Bhetor Tumi Nei | Mahtim Shakib", artist = "Mahtim Shakib"),
                expectedTitles = listOf("Muthor Vetor Telesmati", "মুঠোর ভেতর তেলেসমাতি"),
                expectedArtist = "Sheikh Abdul Hakim"
            )
        )
        assertFalse(
            YtMusicClient.isTrackRelevantToQuery(
                candidate = MusicTrack(videoId = "X-Y-zYLaLu8", title = "বিক্রীত আত্মার শোরুম - পর্ব ০১", artist = "Tahmid"),
                expectedTitles = listOf("Muthor Vetor Telesmati", "মুঠোর ভেতর তেলেসমাতি"),
                expectedArtist = "Sheikh Abdul Hakim"
            )
        )
    }

    @Test
    fun `hub dock styles include all 17 designer variants and persist via island settings json`() {
        assertEquals(17, HubDockStyle.entries.size)
        assertEquals(HubDockStyle.CREST_PILL, IslandSettings().hubDockStyle)

        // Floating orb / liquid hill styles declare top headroom so curves & orbs never clip
        assertTrue(HubDockStyle.LIQUID_HILL_BUMP.hasFloatingHeadroom)
        assertTrue(HubDockStyle.CONCAVE_NEON_ORB.hasFloatingHeadroom)
        assertTrue(HubDockStyle.FLOATING_RING_NOTCH.hasFloatingHeadroom)
        assertTrue(HubDockStyle.MAGIC_RING_BLUE.hasFloatingHeadroom)
        assertTrue(HubDockStyle.MAGIC_RING_PINK.hasFloatingHeadroom)
        assertTrue(HubDockStyle.MAGIC_RING_PURPLE.hasFloatingHeadroom)
        assertTrue(HubDockStyle.MAGIC_RING_LIME.hasFloatingHeadroom)
        assertTrue(HubDockStyle.MAGIC_RING_RUBY.hasFloatingHeadroom)
        assertFalse(HubDockStyle.CREST_PILL.hasFloatingHeadroom)
        assertFalse(HubDockStyle.NEON_SPOTLIGHT_BEAM.hasFloatingHeadroom)

        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        HubDockStyle.entries.forEach { style ->
            val encoded = json.encodeToString(IslandSettings.serializer(), IslandSettings(hubDockStyle = style))
            val decoded = json.decodeFromString(IslandSettings.serializer(), encoded)
            assertEquals(style, decoded.hubDockStyle)
            assertTrue(style.displayName.isNotBlank())
            assertTrue(style.tagline.isNotBlank())
        }
    }

    @Test
    fun `hub icon packs include classic plus all static and animated designer icon styles and persist via settings json`() {
        assertEquals(30, HubIconStyle.entries.size)
        assertEquals(16, HubIconStyle.entries.count { !it.isAnimated })
        assertEquals(14, HubIconStyle.entries.count { it.isAnimated })
        assertEquals(HubIconStyle.CLASSIC_DEFAULT, IslandSettings().hubIconStyle)

        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        HubIconStyle.entries.forEach { pack ->
            val original = IslandSettings(
                hubDockStyle = HubDockStyle.NEON_SPOTLIGHT_BEAM,
                hubIconStyle = pack
            )
            val encoded = json.encodeToString(IslandSettings.serializer(), original)
            val decoded = json.decodeFromString(IslandSettings.serializer(), encoded)
            assertEquals(pack, decoded.hubIconStyle)
            assertEquals(HubDockStyle.NEON_SPOTLIGHT_BEAM, decoded.hubDockStyle)
            assertTrue(pack.displayName.isNotBlank())
            assertTrue(pack.tagline.isNotBlank())
        }
    }

    @Test
    fun `designer ui kit themes include frosted glass plus 8 kits and crest slate with distinct palettes`() {
        assertEquals(10, CrestColorPreset.designerKits.size)
        assertEquals(24, CrestColorPreset.entries.size)

        val expectedKits = listOf(
            CrestColorPreset.CREST_SLATE,
            CrestColorPreset.FROSTED_GLASS,
            CrestColorPreset.BLUSH_CLAY,
            CrestColorPreset.NORDIC_SLATE,
            CrestColorPreset.LIQUID_GLASS,
            CrestColorPreset.SAGE_DUNE,
            CrestColorPreset.CORAL_OS,
            CrestColorPreset.SOLAR_NEO,
            CrestColorPreset.OLIVE_KIT,
            CrestColorPreset.CALM_FOREST
        )
        assertEquals(expectedKits, CrestColorPreset.designerKits)

        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        CrestColorPreset.entries.forEach { preset ->
            val settings = IslandSettings(hubColorPreset = preset, hubGlassGlossiness = 0.80f)
            val encoded = json.encodeToString(IslandSettings.serializer(), settings)
            val decoded = json.decodeFromString(IslandSettings.serializer(), encoded)
            assertEquals(preset, decoded.hubColorPreset)
            assertEquals(0.80f, decoded.hubGlassGlossiness, 0.001f)

            val resolved = resolveCrestPalette(settings)
            assertEquals(preset.isLight, resolved.isLight)
            assertEquals(androidx.compose.ui.graphics.Color(preset.accentHex), resolved.activePillBg)
            assertTrue(resolved.activePillBg != resolved.activePillFg)
            assertTrue(resolved.bg != resolved.textPrimary)
        }

        // Verify signature surface styles for key designer kits
        assertEquals(CrestSurfaceStyle.FROSTED_GLASS, resolveCrestPalette(IslandSettings(hubColorPreset = CrestColorPreset.FROSTED_GLASS)).surfaceStyle)
        assertTrue(CrestColorPreset.FROSTED_GLASS.isGlassTheme)
        assertTrue(CrestColorPreset.LIQUID_GLASS.isGlassTheme)
        assertFalse(CrestColorPreset.BLUSH_CLAY.isGlassTheme)
        assertEquals(CrestSurfaceStyle.NEUMORPHIC_SOFT, resolveCrestPalette(IslandSettings(hubColorPreset = CrestColorPreset.BLUSH_CLAY)).surfaceStyle)
        assertEquals(CrestSurfaceStyle.WIREFRAME_MATTE, resolveCrestPalette(IslandSettings(hubColorPreset = CrestColorPreset.NORDIC_SLATE)).surfaceStyle)
        assertEquals(CrestSurfaceStyle.LIQUID_GLASS, resolveCrestPalette(IslandSettings(hubColorPreset = CrestColorPreset.LIQUID_GLASS)).surfaceStyle)
        assertEquals(CrestSurfaceStyle.CYBER_GLOW, resolveCrestPalette(IslandSettings(hubColorPreset = CrestColorPreset.CORAL_OS)).surfaceStyle)
        assertEquals(CrestSurfaceStyle.BOTANICAL_SOFT, resolveCrestPalette(IslandSettings(hubColorPreset = CrestColorPreset.CALM_FOREST)).surfaceStyle)
    }

    @Test
    fun `glass glossiness metrics smoothly transition across 0_6 0_7 0_8 and 0_9`() {
        val g6 = resolveGlassMetrics(0.60f)
        val g7 = resolveGlassMetrics(0.70f)
        val g8 = resolveGlassMetrics(0.80f)
        val g9 = resolveGlassMetrics(0.90f)

        // Higher glossiness => clearer glass (lower blur & opacity, higher specular rim shine)
        assertTrue(g6.overlayBlurRadiusPx > g7.overlayBlurRadiusPx)
        assertTrue(g7.overlayBlurRadiusPx > g8.overlayBlurRadiusPx)
        assertTrue(g8.overlayBlurRadiusPx > g9.overlayBlurRadiusPx)

        assertTrue(g6.backdropBlurDp > g7.backdropBlurDp)
        assertTrue(g7.backdropBlurDp > g8.backdropBlurDp)
        assertTrue(g8.backdropBlurDp > g9.backdropBlurDp)

        assertTrue(g6.overlayBgAlpha > g7.overlayBgAlpha)
        assertTrue(g7.overlayBgAlpha > g8.overlayBgAlpha)
        assertTrue(g8.overlayBgAlpha > g9.overlayBgAlpha)

        assertTrue(g6.rimHighlightAlpha < g9.rimHighlightAlpha)

        // Clamping safety out of bounds
        assertEquals(0.60f, resolveGlassMetrics(0.10f).glossiness, 0.001f)
        assertEquals(0.90f, resolveGlassMetrics(1.50f).glossiness, 0.001f)
    }

    @Test
    fun `smart apk delta patcher reuses unchanged zip payloads locally and reconstructs exact sha256`() {
        val tmpDir = kotlin.io.path.createTempDirectory("delta_test").toFile()
        try {
            val oldApk = java.io.File(tmpDir, "old.apk")
            val newApk = java.io.File(tmpDir, "new.apk")
            val partApk = java.io.File(tmpDir, "reconstructed.apk.part")

            val sharedNativeLib = ByteArray(320 * 1024) { idx -> ((idx * 37 + 11) and 0xFF).toByte() }
            val sharedFontAsset = ByteArray(128 * 1024) { idx -> ((idx * 17 + 5) and 0xFF).toByte() }
            val oldClassesDex = ByteArray(24 * 1024) { idx -> (idx and 0xFF).toByte() }
            val newClassesDex = ByteArray(28 * 1024) { idx -> ((idx + 99) and 0xFF).toByte() }

            fun writeMockApk(out: java.io.File, dexBytes: ByteArray) {
                java.util.zip.ZipOutputStream(java.io.FileOutputStream(out)).use { zos ->
                    fun putStored(name: String, data: ByteArray) {
                        val crc = java.util.zip.CRC32().apply { update(data) }.value
                        val entry = java.util.zip.ZipEntry(name).apply {
                            method = java.util.zip.ZipEntry.STORED
                            size = data.size.toLong()
                            compressedSize = data.size.toLong()
                            this.crc = crc
                        }
                        zos.putNextEntry(entry)
                        zos.write(data)
                        zos.closeEntry()
                    }
                    putStored("classes.dex", dexBytes)
                    putStored("lib/arm64-v8a/libffmpeg.zip.so", sharedNativeLib)
                    putStored("assets/fonts/NotoSansBengali.ttf", sharedFontAsset)
                }
            }

            writeMockApk(oldApk, oldClassesDex)
            writeMockApk(newApk, newClassesDex)

            val rawManifest = SmartApkDeltaPatcher.generateDeltaManifestJson(newApk)
            val parsedManifest = SmartApkDeltaPatcher.parseManifestJson(rawManifest)
            assertTrue(parsedManifest != null)

            val plan = SmartApkDeltaPatcher.prepareLocalSeedAndMissingRanges(
                installedApkFile = oldApk,
                manifest = parsedManifest!!,
                partFile = partApk
            )

            // Over 85% of bytes (sharedNativeLib + sharedFontAsset) are reused locally!
            assertTrue(plan.reusedLocalBytes >= (320 + 128) * 1024L - 4096L)
            assertTrue(plan.networkFetchBytes < newApk.length() / 4L)

            // Simulate HTTP Range fetch for ONLY the uncovered chunks
            java.io.RandomAccessFile(newApk, "r").use { src ->
                java.io.RandomAccessFile(partApk, "rw").use { dst ->
                    for (range in plan.networkChunks) {
                        val len = (range.last - range.first + 1L).toInt()
                        val buf = ByteArray(len)
                        src.seek(range.first)
                        src.readFully(buf)
                        dst.seek(range.first)
                        dst.write(buf)
                    }
                }
            }

            // Reconstructed file must match the full SHA-256 of newApk bit-for-bit!
            assertTrue(SmartApkDeltaPatcher.verifyFullFileSha256(partApk, plan.expectedApkSha256))
            assertEquals(newApk.length(), partApk.length())
        } finally {
            tmpDir.deleteRecursively()
        }
    }

    @Test
    fun `overlay top Y stays over camera cutout in accessibility mode and clears status bar in fallback mode`() {
        val cutout = CutoutGeometry(
            hasCutout = true,
            centerXpx = 540f,
            topYpx = 24f,
            widthPx = 78f,
            heightPx = 78f,
            screenWidthPx = 1080,
            screenHeightPx = 2400,
            statusBarHeightPx = 108,
            density = 3f
        )

        // TYPE_ACCESSIBILITY_OVERLAY (layer 31 > TYPE_STATUS_BAR layer 15):
        // Docks right over the camera cutout ABOVE the system status bar!
        val a11yTopY = computeOverlayTopY(
            cutout = cutout,
            edge = IslandScreenEdge.TOP,
            isAccessibilityOverlay = true,
            contentHpx = 102,
            padPx = 72,
            topMarginDp = 4f,
            offsetYDp = 0f
        )
        assertTrue("Accessibility overlay should sit in top camera cutout zone (< statusBarH)", a11yTopY < cutout.statusBarHeightPx)

        // Fallback TYPE_APPLICATION_OVERLAY (layer 12 < TYPE_STATUS_BAR layer 15):
        // Automatically clears below statusBarHeightPx + 3dp so taps are NEVER intercepted by system status bar!
        val fallbackTopY = computeOverlayTopY(
            cutout = cutout,
            edge = IslandScreenEdge.TOP,
            isAccessibilityOverlay = false,
            contentHpx = 102,
            padPx = 72,
            topMarginDp = 4f,
            offsetYDp = 0f
        )
        assertEquals(cutout.statusBarHeightPx + 9, fallbackTopY)

        // Larger user offsetYDp is preserved in fallback mode
        val fallbackWithOffset = computeOverlayTopY(
            cutout = cutout,
            edge = IslandScreenEdge.TOP,
            isAccessibilityOverlay = false,
            contentHpx = 102,
            padPx = 72,
            topMarginDp = 4f,
            offsetYDp = 60f
        )
        assertTrue(fallbackWithOffset > fallbackTopY)

        // BOTTOM edge is unaffected by top status bar clearance
        val bottomY = computeOverlayTopY(
            cutout = cutout,
            edge = IslandScreenEdge.BOTTOM,
            isAccessibilityOverlay = false,
            contentHpx = 102,
            padPx = 72,
            topMarginDp = 4f,
            offsetYDp = 0f
        )
        assertTrue(bottomY > 2000)
    }

    @Test
    fun `shazam acoustic signature generator produces valid CRC32 binary and URI from 16kHz PCM`() {
        // Synthesize 4 seconds of multi-tone 16 kHz audio spanning Shazam's 4 frequency bands
        val sampleRate = ShazamSignatureGenerator.SAMPLE_RATE_HZ
        val totalSamples = sampleRate * 4
        val pcm = ShortArray(totalSamples)
        val freqs = doubleArrayOf(380.0, 920.0, 2100.0, 4100.0)
        for (i in 0 until totalSamples) {
            val t = i.toDouble() / sampleRate
            // Modulate bursts so distinct time-frequency peaks occur across frames
            val env = 0.5 + 0.5 * kotlin.math.sin(2.0 * kotlin.math.PI * 1.7 * t)
            var v = 0.0
            for (f in freqs) {
                v += kotlin.math.sin(2.0 * kotlin.math.PI * (f + 40.0 * kotlin.math.sin(2.0 * t)) * t)
            }
            pcm[i] = ((v / freqs.size) * env * 24000.0).toInt().coerceIn(-32767, 32767).toShort()
        }

        val sig = ShazamSignatureGenerator.generateFromPcm16k(pcm)
        assertEquals(sampleRate, sig.sampleRateHz)
        assertTrue("Expected extracted frequency peaks (> 0)", sig.totalPeaks > 0)

        val binary = sig.encodeToBinary()
        assertTrue("Binary signature must verify magic headers & CRC-32", ShazamSignatureGenerator.verifyBinarySignature(binary))

        val uri = sig.encodeToDataUri()
        assertTrue(uri.startsWith(ShazamSignatureGenerator.DATA_URI_PREFIX))
        assertTrue(HubToolId.SONG_FINDER in HubToolId.defaultEnabledList())
    }

    @Test
    fun `song recognizer parses shazam discovery v5 response and handles no match`() {
        val sampleResponse = """
            {
              "matches": [{"id": "53085878"}],
              "track": {
                "key": "53085878",
                "title": "Amar Sonar Bangla",
                "subtitle": "Classic Choir",
                "url": "https://www.shazam.com/track/53085878",
                "genres": {"primary": "World"},
                "images": {
                  "coverart": "https://example.com/art.jpg",
                  "coverarthq": "https://example.com/art_hq.jpg"
                },
                "sections": [
                  {
                    "type": "SONG",
                    "metadata": [
                      {"title": "Album", "text": "Heritage Collection"},
                      {"title": "Released", "text": "2024"}
                    ]
                  }
                ]
              }
            }
        """.trimIndent()

        val parsed = SongRecognizerManager.parseShazamDiscoveryResponse(sampleResponse)
        assertTrue(parsed != null)
        assertEquals("Amar Sonar Bangla", parsed!!.title)
        assertEquals("Classic Choir", parsed.artist)
        assertEquals("https://example.com/art_hq.jpg", parsed.coverUrl)
        assertEquals("Heritage Collection", parsed.album)
        assertEquals("2024", parsed.releaseYear)
        assertEquals("World", parsed.genre)

        assertNull(SongRecognizerManager.parseShazamDiscoveryResponse("""{"matches":[]}"""))
        assertNull(SongRecognizerManager.parseShazamDiscoveryResponse(""))
    }

    @Test
    fun `pcm normalizer removes DC offset boosts quiet room audio and guards pure silence`() {
        val sampleRate = ShazamSignatureGenerator.SAMPLE_RATE_HZ
        val quietSamples = ShortArray(sampleRate * 4) { i ->
            val t = i.toDouble() / sampleRate
            val env = 0.5 + 0.5 * kotlin.math.sin(2.0 * kotlin.math.PI * 1.6 * t)
            val tone = (
                kotlin.math.sin(2.0 * kotlin.math.PI * 440.0 * t) +
                    kotlin.math.sin(2.0 * kotlin.math.PI * 1250.0 * t) +
                    kotlin.math.sin(2.0 * kotlin.math.PI * 2600.0 * t)
                ) / 3.0
            // Simulate quiet speaker across the room (~600 peak) + hardware DC bias (+1200)
            (1200.0 + tone * env * 600.0).toInt().toShort()
        }

        val (normalized, rawPeak) = ShazamSignatureGenerator.normalizePcm16k(quietSamples)
        assertTrue("Expected raw AC peak around ~600 (DC removed)", rawPeak in 400..850)
        val boostedPeak = normalized.maxOf { kotlin.math.abs(it.toInt()) }
        assertTrue("Quiet room audio should be boosted for FFT landmark sensitivity", boostedPeak > 4000)

        // Normalized signature must produce peaks & pass binary CRC32 verification
        val sig = ShazamSignatureGenerator.generateFromPcm16k(quietSamples, applyNormalization = true)
        assertTrue("Normalized quiet audio should yield Shazam peaks", sig.totalPeaks > 0)
        assertTrue(ShazamSignatureGenerator.verifyBinarySignature(sig.encodeToBinary()))

        // Pure silence / tiny noise floor must NOT be amplified
        val silence = ShortArray(2048) { (it % 5).toShort() }
        val (normSilence, silencePeak) = ShazamSignatureGenerator.normalizePcm16k(silence)
        assertTrue(silencePeak < 10)
        assertTrue(normSilence.maxOf { kotlin.math.abs(it.toInt()) } < 10)
    }

    @Test
    fun `song recognizer 30s progressive passes keep optimal sliding windows for early and mid-video matches`() {
        val sr = ShazamSignatureGenerator.SAMPLE_RATE_HZ
        assertEquals(30, SongRecognizerManager.MAX_LISTEN_SECONDS)
        assertTrue("Expected at least 6 progressive passes across 30s", SongRecognizerManager.PASS_CHECKPOINT_SECONDS.size >= 6)
        assertTrue("First pass should trigger quickly (<= 3s)", SongRecognizerManager.PASS_CHECKPOINT_SECONDS.first() <= 3.0f)
        assertTrue("Last checkpoint must be inside 30s window", SongRecognizerManager.PASS_CHECKPOINT_SECONDS.last() < 30.0f)

        // Pass 0 at 2.8s covers 0..2.8s for instant early detection
        val p0 = SongRecognizerManager.computePassWindowRange(0, (sr * 2.8f).toInt(), sr)
        assertEquals(0, p0.first)
        assertEquals((sr * 2.8f).toInt() - 1, p0.last)

        // Pass 2 at 8.2s skips intro (starts at 2.2s -> 6.0s window)
        val p2 = SongRecognizerManager.computePassWindowRange(2, (sr * 8.2f).toInt(), sr)
        assertEquals((sr * 2.2f).toInt(), p2.first)
        assertTrue("Pass 2 window should be ~6s", (p2.last - p2.first + 1) in (sr * 5)..(sr * 7))

        // Mid-reel sliding pass 5 at 19.2s stays within Shazam's 8..10s sweet spot (catches songs starting mid-TikTok/FB reel!)
        val p5 = SongRecognizerManager.computePassWindowRange(5, (sr * 19.2f).toInt(), sr)
        assertTrue("Pass 5 must slide forward past 10s", p5.first >= sr * 10)
        assertTrue("Pass 5 duration should stay <= 10s", (p5.last - p5.first + 1) <= sr * 10)

        // Final 30s pass slices latest 10s cleanly
        val pFinal = SongRecognizerManager.computePassWindowRange(99, sr * 30, sr)
        assertEquals(sr * 20, pFinal.first)
        assertEquals(sr * 30 - 1, pFinal.last)
    }

    @Test
    fun `now playing sticky retention keeps paused track visible until dismissed via X and resumes cleanly`() {
        val playing = LiveActivityItem.MediaActivity(
            packageName = "com.island.dynamic",
            appName = "Island Music",
            title = "Hasbi Rabbi Jallallah",
            artist = "Kalarab",
            isPlaying = true,
            positionMs = 12_000L,
            durationMs = 180_000L
        )
        val paused = playing.copy(isPlaying = false)
        val nextTrack = playing.copy(title = "Tala Al Badru Alayna", isPlaying = false, positionMs = 0L)

        // 1. Playing track sets Now Playing and clears any dismissal
        val (s1, d1) = com.island.dynamic.data.repository.IslandStateCoordinator.resolveNowPlayingUpdate(
            current = null,
            incoming = playing,
            dismissedSignature = "old|sig"
        )
        assertEquals(playing, s1)
        assertNull(d1)

        // 2. Pausing / stopping keeps the track visible in Now Playing (never vanishes!)
        val (s2, d2) = com.island.dynamic.data.repository.IslandStateCoordinator.resolveNowPlayingUpdate(
            current = s1,
            incoming = paused,
            dismissedSignature = d1
        )
        assertEquals(paused, s2)
        assertNull(d2)

        // 3. Pressing Next (briefly isPlaying=false while buffering) transitions cleanly without vanishing!
        val (sNext, _) = com.island.dynamic.data.repository.IslandStateCoordinator.resolveNowPlayingUpdate(
            current = s2,
            incoming = nextTrack,
            dismissedSignature = d2
        )
        assertEquals("Tala Al Badru Alayna", sNext?.title)

        // 4. After user taps corner X (dismissedSignature recorded), repeated paused callbacks do NOT resurrect it
        val dismissedSig = com.island.dynamic.data.repository.IslandStateCoordinator.mediaSignature(paused)
        val (sAfterX, dAfterX) = com.island.dynamic.data.repository.IslandStateCoordinator.resolveNowPlayingUpdate(
            current = null,
            incoming = paused,
            dismissedSignature = dismissedSig
        )
        assertNull(sAfterX)
        assertEquals(dismissedSig, dAfterX)

        // 5. Playing the same track again clears the dismissal and brings it back immediately
        val (sResumed, dResumed) = com.island.dynamic.data.repository.IslandStateCoordinator.resolveNowPlayingUpdate(
            current = null,
            incoming = playing,
            dismissedSignature = dismissedSig
        )
        assertEquals(playing, sResumed)
        assertNull(dResumed)
    }

    @Test
    fun `hub icon styles include 14 live animated packs plus 16 static packs with valid theme palettes`() {
        val allStyles = com.island.dynamic.domain.model.HubIconStyle.entries
        val animatedStyles = allStyles.filter { it.isAnimated }
        val staticStyles = allStyles.filter { !it.isAnimated }

        assertEquals(30, allStyles.size)
        assertEquals(14, animatedStyles.size)
        assertEquals(16, staticStyles.size)
        assertTrue(com.island.dynamic.domain.model.HubIconStyle.ANIM_TEAL_DUOTONE in animatedStyles)
        assertTrue(com.island.dynamic.domain.model.HubIconStyle.ANIM_MONO_STROKE in animatedStyles)

        // Verify every animated pack resolves cleanly across all 35 HubToolIds + Settings (null)
        val distinctAccents = mutableSetOf<Long>()
        animatedStyles.forEach { style ->
            val spec = com.island.dynamic.ui.hub.resolveAnimatedIconTheme(style, HubToolId.SONG_FINDER)
            assertTrue("${style.name} displayName must be non-blank", style.displayName.isNotBlank())
            assertTrue("${style.name} primaryOnLight != primaryOnDark or uses forced badge",
                spec.primaryOnLight != spec.primaryOnDark || spec.badgeStyle != com.island.dynamic.ui.hub.AnimatedBadgeStyle.NONE
            )
            distinctAccents.add(spec.accentOnDark.value.toLong())
        }
        assertTrue("Animated icon packs should cover a rich variety of distinct color accents", distinctAccents.size >= 10)

        // Verify IslandSettings JSON round-trip preserves animated icon style
        val codec = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
        val encoded = codec.encodeToString(
            IslandSettings.serializer(),
            IslandSettings(hubIconStyle = com.island.dynamic.domain.model.HubIconStyle.ANIM_TEAL_DUOTONE)
        )
        val decoded = codec.decodeFromString(IslandSettings.serializer(), encoded)
        assertEquals(com.island.dynamic.domain.model.HubIconStyle.ANIM_TEAL_DUOTONE, decoded.hubIconStyle)
    }

    @Test
    fun `dock geometry helpers never throw on zero tiny narrow or nan dynamic island expansion frames`() {
        val degenerateSizes = listOf(
            0f to 0f,
            1f to 1f,
            4f to 4f,
            10f to 2f,
            104f to 0f,
            104f to 29f,
            300f to 5f,
            360f to 64f,
            1080f to 180f,
            Float.NaN to Float.NaN
        )

        degenerateSizes.forEach { (w, h) ->
            val r = com.island.dynamic.ui.hub.computeSafeCornerRadius(
                requestedPx = 57f,
                halfStrokePx = 1.5f,
                widthPx = w,
                heightPx = h
            )
            assertTrue("Safe corner radius must be finite and >= 0 for ${w}x${h}, got $r", r.isFinite() && r >= 0f)
            if (w.isFinite() && h.isFinite() && w > 3f && h > 3f) {
                assertTrue("Safe corner radius must fit inside ${w}x${h}", r <= minOf(w, h) / 2f)
            }
        }

        // Verify notch / hill center X never throws IllegalArgumentException even when maxRight <= minLeft or narrow
        val narrowBounds = listOf(
            Triple(0f, 0f, 60f),
            Triple(20f, 10f, 60f),
            Triple(20f, 22f, 60f),
            Triple(20f, 40f, 60f),
            Triple(20f, 320f, 60f),
            Triple(Float.NaN, 100f, 60f)
        )
        narrowBounds.forEach { (minLeft, maxRight, halfW) ->
            for (cx in listOf(-50f, 0f, 25f, 150f, 500f, Float.NaN)) {
                val safeCx = com.island.dynamic.ui.hub.computeSafeNotchCenterX(
                    cx = cx,
                    minLeft = minLeft,
                    maxRight = maxRight,
                    halfWidth = halfW
                )
                assertTrue("Safe notch center X must be finite for ($minLeft..$maxRight, cx=$cx)", safeCx.isFinite())
                if (minLeft.isFinite() && maxRight.isFinite() && maxRight > minLeft) {
                    assertTrue("Safe notch center X must lie in [$minLeft, $maxRight], got $safeCx", safeCx in minLeft..maxRight)
                }
            }
        }
    }

    @Test
    fun `local media helper classifies audio and video-as-audio intents cleanly and preserves backward-compatible track json`() {
        // Audio MIME & extension detection
        assertTrue(com.island.dynamic.tools.music.LocalMediaHelper.isAudioMedia("audio/mpeg", "song.mp3"))
        assertTrue(com.island.dynamic.tools.music.LocalMediaHelper.isAudioMedia("application/ogg", "voice.ogg"))
        assertTrue(com.island.dynamic.tools.music.LocalMediaHelper.isAudioMedia(null, "আমার_গজল.m4a"))
        assertFalse(com.island.dynamic.tools.music.LocalMediaHelper.isVideoMedia("audio/mpeg", "song.mp3"))

        // Video-as-audio MIME & extension detection
        assertTrue(com.island.dynamic.tools.music.LocalMediaHelper.isVideoMedia("video/mp4", "lecture.mp4"))
        assertTrue(com.island.dynamic.tools.music.LocalMediaHelper.isVideoMedia("video/x-matroska", "movie.mkv"))
        assertTrue(com.island.dynamic.tools.music.LocalMediaHelper.isVideoMedia(null, "clip_01.webm"))
        assertFalse(com.island.dynamic.tools.music.LocalMediaHelper.isVideoMedia("image/jpeg", "photo.jpg"))
        assertFalse(com.island.dynamic.tools.music.LocalMediaHelper.isAudioMedia("application/pdf", "notes.pdf"))

        // Clean display title extraction (English & Bangla filenames)
        assertEquals(
            "My Favorite Gojol",
            com.island.dynamic.tools.music.LocalMediaHelper.cleanDisplayTitle("My_Favorite_Gojol.mp3")
        )
        assertEquals(
            "বাংলা গজল ২০২৬",
            com.island.dynamic.tools.music.LocalMediaHelper.cleanDisplayTitle("content://provider/files/বাংলা_গজল_২০২৬.mp4")
        )
        assertEquals(
            "Local Audio",
            com.island.dynamic.tools.music.LocalMediaHelper.cleanDisplayTitle("   ")
        )

        // Initial local tracks for Audio vs Video-as-Audio
        val audioTrack = com.island.dynamic.tools.music.LocalMediaHelper.buildInitialLocalTrack(
            uriString = "content://com.android.providers.media.documents/document/audio:42",
            displayName = "Morning_Nasheed.mp3",
            mimeType = "audio/mpeg"
        )
        assertTrue(audioTrack.isLocalMedia)
        assertFalse(audioTrack.isVideoAudioOnly)
        assertTrue(audioTrack.videoId.startsWith("local:"))
        assertEquals("Morning Nasheed", audioTrack.title)
        assertEquals("content://com.android.providers.media.documents/document/audio:42", audioTrack.localUri)

        val videoAudioTrack = com.island.dynamic.tools.music.LocalMediaHelper.buildInitialLocalTrack(
            uriString = "content://com.mi.android.globalFileexplorer/video_clip.mp4",
            displayName = "Quran_Tilawat_4K.mp4",
            mimeType = "video/mp4"
        )
        assertTrue(videoAudioTrack.isLocalMedia)
        assertTrue(videoAudioTrack.isVideoAudioOnly)
        assertEquals("Quran Tilawat 4K", videoAudioTrack.title)
        assertEquals("Video → Audio", videoAudioTrack.sourceLabel)

        // Backward-compatible deserialization of existing online_music_library.json tracks without localUri
        val codec = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
        val legacyJson = """{"videoId":"dQw4w9WgXcQ","title":"Legacy Track","artist":"Artist"}"""
        val decodedLegacy = codec.decodeFromString(com.island.dynamic.tools.music.MusicTrack.serializer(), legacyJson)
        assertFalse(decodedLegacy.isLocalMedia)
        assertFalse(decodedLegacy.isVideoAudioOnly)
        assertEquals("", decodedLegacy.localUri)
    }

    @Test
    fun `overlay stays hidden until accessibility service is active so island never drops below camera cutout`() {
        val a11yType = android.view.WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
        val appOverlayType = android.view.WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY

        // Must NEVER attach fallback TYPE_APPLICATION_OVERLAY (prevents below-camera drop after install/update)
        assertFalse(
            com.island.dynamic.overlay.shouldAttachOverlayWindow(
                serviceEnabled = true,
                windowType = appOverlayType,
                accessibilityActive = false
            )
        )
        assertFalse(
            com.island.dynamic.overlay.shouldAttachOverlayWindow(
                serviceEnabled = true,
                windowType = appOverlayType,
                accessibilityActive = true
            )
        )
        // Must stay hidden while AccessibilityService is paused/inactive or service toggle is OFF
        assertFalse(
            com.island.dynamic.overlay.shouldAttachOverlayWindow(
                serviceEnabled = true,
                windowType = a11yType,
                accessibilityActive = false
            )
        )
        assertFalse(
            com.island.dynamic.overlay.shouldAttachOverlayWindow(
                serviceEnabled = false,
                windowType = a11yType,
                accessibilityActive = true
            )
        )
        // Mounts directly at camera cutout as soon as AccessibilityService connects and service is ON
        assertTrue(
            com.island.dynamic.overlay.shouldAttachOverlayWindow(
                serviceEnabled = true,
                windowType = a11yType,
                accessibilityActive = true
            )
        )
    }

    @Test
    fun `hum melody matcher estimates yin pitch accurately matches transposed melodies and detects headphone audio routes`() {
        val sr = com.island.dynamic.tools.music.HumMelodyMatcher.SAMPLE_RATE_HZ

        // 1. Verify YIN F0 pitch estimator accurately locks onto pure 440 Hz (A4) and 261.63 Hz (C4)
        fun synthTone(freqHz: Double, samples: Int): ShortArray = ShortArray(samples) { i ->
            (kotlin.math.sin(2.0 * kotlin.math.PI * freqHz * i / sr) * 14000.0).toInt().toShort()
        }
        val estA4 = com.island.dynamic.tools.music.HumMelodyMatcher.estimatePitchYin(synthTone(440.0, 640), 0, 640, sr)
        assertNotNull(estA4)
        assertTrue("Expected ~440Hz, got ${estA4!!.freqHz}", kotlin.math.abs(estA4.freqHz - 440f) < 4f)
        assertEquals("A4", estA4.noteName)

        val estC4 = com.island.dynamic.tools.music.HumMelodyMatcher.estimatePitchYin(synthTone(261.63, 640), 0, 640, sr)
        assertNotNull(estC4)
        assertTrue("Expected ~261.6Hz, got ${estC4!!.freqHz}", kotlin.math.abs(estC4.freqHz - 261.63f) < 4f)
        assertEquals("C4", estC4.noteName)

        // 2. Verify key-invariant DTW melody matcher recognizes Hasbi Rabbi even transposed +5 semitones!
        val hasbiIntervals = intArrayOf(0, 2, 1, 2, -2, -1, 1, -1, -2)
        val transposedMidi = mutableListOf(65) // F4 instead of C4 (+5 semitones)
        hasbiIntervals.forEach { d -> transposedMidi.add(transposedMidi.last() + d) }
        val synthContour = com.island.dynamic.tools.music.MelodyContour(
            midiNotes = transposedMidi,
            noteNames = transposedMidi.map(com.island.dynamic.tools.music.HumMelodyMatcher::midiToNoteName),
            semitoneIntervals = hasbiIntervals,
            parsonsCode = "*RUUUDDUDD",
            pitchedFrameRatio = 0.85f
        )
        val matched = com.island.dynamic.tools.music.HumMelodyMatcher.matchCuratedMelody(synthContour)
        assertNotNull("Expected transposed Hasbi Rabbi melody to match", matched)
        assertEquals("Hasbi Rabbi Jallallah", matched!!.title)

        // 3. Verify WAV header encoding (RIFF + WAVE + 44 + 2*N bytes)
        val wav = com.island.dynamic.tools.music.HumMelodyMatcher.encodePcm16kToWavBytes(ShortArray(100))
        assertEquals(44 + 200, wav.size)
        assertEquals("RIFF", String(wav.copyOfRange(0, 4), Charsets.US_ASCII))
        assertEquals("WAVE", String(wav.copyOfRange(8, 12), Charsets.US_ASCII))

        // 4. Verify auto-hybrid headphone route detection
        assertTrue(
            com.island.dynamic.tools.music.SongRecognizerManager.isHeadphoneAudioRoute(
                intArrayOf(android.media.AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP)
            )
        )
        assertFalse(
            com.island.dynamic.tools.music.SongRecognizerManager.isHeadphoneAudioRoute(
                intArrayOf(android.media.AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, android.media.AudioDeviceInfo.TYPE_BUILTIN_EARPIECE)
            )
        )

        // 5. Verify backward-compatible JSON deserialization for RecognizedSongItem without matchedByHum
        val codec = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
        val legacyItemJson = """{"id":"shz_1","title":"Test Gojol","artist":"Artist"}"""
        val decoded = codec.decodeFromString(com.island.dynamic.tools.music.RecognizedSongItem.serializer(), legacyItemJson)
        assertFalse(decoded.matchedByHum)
        assertFalse(decoded.matchedByLyrics)
    }

    @Test
    fun `yt music client parses visionos audio only hls playlists respecting default track and quality preference`() {
        val sampleMasterM3u8 = """
            #EXTM3U
            #EXT-X-INDEPENDENT-SEGMENTS
            #EXT-X-MEDIA:URI="https://manifest.googlevideo.com/api/manifest/hls_playlist/itag/233/index.m3u8",TYPE=AUDIO,GROUP-ID="233",NAME="Default",DEFAULT=YES,AUTOSELECT=YES
            #EXT-X-MEDIA:URI="https://manifest.googlevideo.com/api/manifest/hls_playlist/itag/234/index.m3u8",TYPE=AUDIO,GROUP-ID="234",NAME="Default",DEFAULT=YES,AUTOSELECT=YES
            #EXT-X-MEDIA:URI="https://manifest.googlevideo.com/api/manifest/hls_playlist/itag/235/dub.m3u8",TYPE=AUDIO,GROUP-ID="235",NAME="Spanish Dub",DEFAULT=NO,AUTOSELECT=NO
            #EXT-X-STREAM-INF:BANDWIDTH=1200000,AUDIO="234"
            https://manifest.googlevideo.com/api/manifest/hls_playlist/video/index.m3u8
        """.trimIndent()

        val high = YtMusicClient.parseBestHlsAudioPlaylistUrl(sampleMasterM3u8, com.island.dynamic.tools.music.MusicQualityPref.AUTO_HIGH)
        assertNotNull(high)
        assertEquals("https://manifest.googlevideo.com/api/manifest/hls_playlist/itag/234/index.m3u8", high!!.first)
        assertEquals(128, high.second)

        val saver = YtMusicClient.parseBestHlsAudioPlaylistUrl(sampleMasterM3u8, com.island.dynamic.tools.music.MusicQualityPref.DATA_SAVER)
        assertNotNull(saver)
        assertEquals("https://manifest.googlevideo.com/api/manifest/hls_playlist/itag/233/index.m3u8", saver!!.first)
        assertEquals(48, saver.second)

        assertNull(YtMusicClient.parseBestHlsAudioPlaylistUrl("#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=500\nhttps://example.com/v.m3u8", com.island.dynamic.tools.music.MusicQualityPref.AUTO_HIGH))
    }

    @Test
    fun `song finder swipe delete and undo restore preserve exact history order without duplicates`() {
        val a = com.island.dynamic.tools.music.RecognizedSongItem(id = "s1", title = "Hasbi Rabbi", artist = "Gojol")
        val b = com.island.dynamic.tools.music.RecognizedSongItem(id = "s2", title = "Faasle", artist = "Kaavish")
        val c = com.island.dynamic.tools.music.RecognizedSongItem(id = "s3", title = "Tum Hi Ho", artist = "Arijit")
        val initial = listOf(a, b, c)

        // Delete middle item (index 1)
        val (afterDelete, removed) = SongRecognizerManager.removeHistoryItemFromList(initial, "s2")
        assertNotNull(removed)
        assertEquals(1, removed!!.first)
        assertEquals("s2", removed.second.id)
        assertEquals(listOf("s1", "s3"), afterDelete.map { it.id })

        // Undo restores exact middle index (index 1) without duplicating
        val restored = SongRecognizerManager.restoreHistoryItemsToList(afterDelete, listOf(removed))
        assertEquals(listOf("s1", "s2", "s3"), restored.map { it.id })

        // Bulk clear & full undo restore preserves exact order
        val bulkEntries = initial.mapIndexed { idx, item -> idx to item }
        val restoredAll = SongRecognizerManager.restoreHistoryItemsToList(emptyList(), bulkEntries)
        assertEquals(listOf("s1", "s2", "s3"), restoredAll.map { it.id })
    }

    @Test
    fun `downloader url utils detect playlists derive youtube thumbnails and filter checked playlist entries`() {
        // 1. Playlist detection across YouTube playlist, YT Music playlist, and auto-Mix RD links
        assertTrue(DownloaderUrlUtils.isPlaylistUrl("https://www.youtube.com/playlist?list=PL1234567890abcdef"))
        assertTrue(DownloaderUrlUtils.isPlaylistUrl("https://www.youtube.com/watch?v=laiFsjn6eFI&list=RDlaiFsjn6eFI&start_radio=1"))
        assertTrue(DownloaderUrlUtils.isPlaylistUrl("https://music.youtube.com/playlist?list=OLAK5uy_abcd123456"))
        assertFalse(DownloaderUrlUtils.isPlaylistUrl("https://www.youtube.com/watch?v=laiFsjn6eFI"))
        assertFalse(DownloaderUrlUtils.isPlaylistUrl("https://www.tiktok.com/@user/video/123456789"))

        assertEquals(
            "RDlaiFsjn6eFI",
            DownloaderUrlUtils.extractYoutubePlaylistId("https://www.youtube.com/watch?v=laiFsjn6eFI&list=RDlaiFsjn6eFI&start_radio=1")
        )

        // 2. Thumbnail derivation from both YouTube watch URL AND yt-dlp filename [videoId] bracket
        assertEquals(
            "https://i.ytimg.com/vi/JqLFnz7C_Io/hqdefault.jpg",
            DownloaderUrlUtils.deriveYoutubeThumbnailUrl("https://youtu.be/JqLFnz7C_Io")
        )
        assertEquals(
            "https://i.ytimg.com/vi/laiFsjn6eFI/hqdefault.jpg",
            DownloaderUrlUtils.deriveYoutubeThumbnailUrl(
                sourceUrl = "https://www.youtube.com/playlist?list=PL1234567890",
                fileName = "Hasbi Rabbi Bangla Gojol [laiFsjn6eFI].mp3"
            )
        )

        // 3. Playlist checkbox selection preserves exact playlist order & skips unchecked items
        val entries = listOf(
            com.island.dynamic.tools.downloader.PlaylistEntryItem(id = "v1", url = "https://youtu.be/aaaaaaaaaaa", title = "Gojol 1"),
            com.island.dynamic.tools.downloader.PlaylistEntryItem(id = "v2", url = "https://youtu.be/bbbbbbbbbbb", title = "Gojol 2"),
            com.island.dynamic.tools.downloader.PlaylistEntryItem(id = "v3", url = "https://youtu.be/ccccccccccc", title = "Gojol 3")
        )
        val filtered = DownloaderUrlUtils.filterSelectedEntries(entries, setOf("v3", "v1"))
        assertEquals(listOf("v1", "v3"), filtered.map { it.id })

        // 4. Backward-compatible JSON deserialization for legacy DownloadedMediaItem without thumbnail fields
        val codec = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
        val legacyJson = """{"id":"d1","name":"Test [laiFsjn6eFI].mp4","uri":"content://media/1","isAudio":false,"sourceUrl":"https://youtu.be/laiFsjn6eFI","qualityLabel":"1080p"}"""
        val decoded = codec.decodeFromString(com.island.dynamic.tools.downloader.DownloadedMediaItem.serializer(), legacyJson)
        assertEquals("", decoded.thumbnailUrl)
        assertEquals("", decoded.localThumbPath)
    }

    @Test
    fun `yt music playlist parser scopes strictly to playlist shelf and ignores suggestions and related continuations`() {
        val sampleJson = JSONObject(
            """
            {
              "contents": {
                "twoColumnBrowseResultsRenderer": {
                  "secondaryContents": {
                    "sectionListRenderer": {
                      "contents": [
                        {
                          "musicPlaylistShelfRenderer": {
                            "contents": [
                              {
                                "musicResponsiveListItemRenderer": {
                                  "playlistItemData": {"videoId": "aaaaaaaaaaa"},
                                  "flexColumns": [
                                    {"musicResponsiveListItemFlexColumnRenderer": {"text": {"runs": [{"text": "Gojol One"}]}}},
                                    {"musicResponsiveListItemFlexColumnRenderer": {"text": {"runs": [{"text": "Kalarab • 4:10"}]}}}
                                  ]
                                }
                              },
                              {
                                "musicResponsiveListItemRenderer": {
                                  "playlistItemData": {"videoId": "bbbbbbbbbbb"},
                                  "flexColumns": [
                                    {"musicResponsiveListItemFlexColumnRenderer": {"text": {"runs": [{"text": "Gojol Two"}]}}},
                                    {"musicResponsiveListItemFlexColumnRenderer": {"text": {"runs": [{"text": "Abu Rayhan • 3:45"}]}}}
                                  ]
                                }
                              },
                              {
                                "continuationItemRenderer": {
                                  "continuationEndpoint": {
                                    "continuationCommand": {"token": "REAL_PLAYLIST_PAGE2_TOKEN"}
                                  }
                                }
                              }
                            ]
                          }
                        },
                        {
                          "musicShelfRenderer": {
                            "title": {"runs": [{"text": "Suggestions"}]},
                            "contents": [
                              {
                                "musicResponsiveListItemRenderer": {
                                  "playlistItemData": {"videoId": "zzzzzzzzzzz"},
                                  "flexColumns": [
                                    {"musicResponsiveListItemFlexColumnRenderer": {"text": {"runs": [{"text": "Random Suggested Song"}]}}},
                                    {"musicResponsiveListItemFlexColumnRenderer": {"text": {"runs": [{"text": "Unrelated Artist • 3:00"}]}}}
                                  ]
                                }
                              }
                            ]
                          }
                        }
                      ],
                      "continuations": [
                        {"nextContinuationData": {"continuation": "UNRELATED_RELATED_PLAYLISTS_TOKEN"}}
                      ]
                    }
                  }
                }
              }
            }
            """.trimIndent()
        )

        val (tracks, nextToken) = YtMusicClient.parseYtMusicPlaylistPage(sampleJson, isContinuation = false)
        assertEquals(listOf("aaaaaaaaaaa", "bbbbbbbbbbb"), tracks.map { it.videoId })
        assertEquals("REAL_PLAYLIST_PAGE2_TOKEN", nextToken)

        // When playlist shelf has NO continuation, sectionListRenderer's related continuation must NOT be followed!
        val shortPlaylistJson = JSONObject(
            """
            {
              "contents": {
                "twoColumnBrowseResultsRenderer": {
                  "secondaryContents": {
                    "sectionListRenderer": {
                      "contents": [
                        {
                          "musicPlaylistShelfRenderer": {
                            "contents": [
                              {
                                "musicResponsiveListItemRenderer": {
                                  "playlistItemData": {"videoId": "aaaaaaaaaaa"},
                                  "flexColumns": [
                                    {"musicResponsiveListItemFlexColumnRenderer": {"text": {"runs": [{"text": "Only Track"}]}}},
                                    {"musicResponsiveListItemFlexColumnRenderer": {"text": {"runs": [{"text": "Artist • 2:30"}]}}}
                                  ]
                                }
                              }
                            ]
                          }
                        }
                      ],
                      "continuations": [
                        {"nextContinuationData": {"continuation": "RELATED_SUGGESTIONS_TOKEN"}}
                      ]
                    }
                  }
                }
              }
            }
            """.trimIndent()
        )
        val (shortTracks, shortCont) = YtMusicClient.parseYtMusicPlaylistPage(shortPlaylistJson, isContinuation = false)
        assertEquals(listOf("aaaaaaaaaaa"), shortTracks.map { it.videoId })
        assertNull(shortCont)
    }

    @Test
    fun `youtube web 2026 lockupViewModel playlist parser extracts exact items and ignores recommendations shelf`() {
        val webJson = JSONObject(
            """
            {
              "metadata": {"playlistMetadataRenderer": {"title": "Top Bangla Gojol"}},
              "contents": {
                "twoColumnBrowseResultsRenderer": {
                  "tabs": [
                    {
                      "tabRenderer": {
                        "content": {
                          "sectionListRenderer": {
                            "contents": [
                              {
                                "itemSectionRenderer": {
                                  "contents": [
                                    {
                                      "lockupViewModel": {
                                        "contentId": "-Q_L3nQopvw",
                                        "contentType": "LOCKUP_CONTENT_TYPE_VIDEO",
                                        "contentImage": {
                                          "thumbnailViewModel": {
                                            "image": {"sources": [{"url": "https://i.ytimg.com/vi/-Q_L3nQopvw/hqdefault.jpg"}]},
                                            "overlays": [
                                              {"thumbnailBottomOverlayViewModel": {"badges": [{"thumbnailBadgeViewModel": {"text": "4:55"}}]}}
                                            ]
                                          }
                                        },
                                        "metadata": {
                                          "lockupMetadataViewModel": {
                                            "title": {"content": "Allah Allah | Abu Rayhan"},
                                            "metadata": {
                                              "contentMetadataViewModel": {
                                                "metadataRows": [{"metadataParts": [{"text": {"content": "Holy Tune"}}]}]
                                              }
                                            }
                                          }
                                        }
                                      }
                                    },
                                    {
                                      "lockupViewModel": {
                                        "contentId": "QVNi8lsPZ-A",
                                        "contentType": "LOCKUP_CONTENT_TYPE_VIDEO",
                                        "contentImage": {
                                          "thumbnailViewModel": {
                                            "image": {"sources": [{"url": "https://i.ytimg.com/vi/QVNi8lsPZ-A/hqdefault.jpg"}]},
                                            "overlays": [
                                              {"thumbnailBottomOverlayViewModel": {"badges": [{"thumbnailBadgeViewModel": {"text": "5:12"}}]}}
                                            ]
                                          }
                                        },
                                        "metadata": {
                                          "lockupMetadataViewModel": {
                                            "title": {"content": "Jikrullah | Kalarab"},
                                            "metadata": {
                                              "contentMetadataViewModel": {
                                                "metadataRows": [{"metadataParts": [{"text": {"content": "Holy Tune"}}]}]
                                              }
                                            }
                                          }
                                        }
                                      }
                                    }
                                  ]
                                }
                              },
                              {
                                "continuationItemViewModel": {
                                  "continuationCommand": {
                                    "innertubeCommand": {
                                      "continuationCommand": {"token": "RECOMMENDED_SHELF_TOKEN_IGNORE"}
                                    }
                                  }
                                }
                              }
                            ]
                          }
                        }
                      }
                    }
                  ]
                }
              }
            }
            """.trimIndent()
        )

        assertEquals("Top Bangla Gojol", YtMusicClient.parsePlaylistHeaderTitle(webJson))
        val (tracks, nextToken) = YtMusicClient.parseYoutubeWebPlaylistPage(webJson, isContinuation = false)
        assertEquals(listOf("-Q_L3nQopvw", "QVNi8lsPZ-A"), tracks.map { it.videoId })
        assertEquals("Allah Allah | Abu Rayhan", tracks[0].title)
        assertEquals("Holy Tune", tracks[0].artist)
        assertEquals("4:55", tracks[0].durationText)
        assertNull("Recommendation shelf continuation outside itemSectionRenderer must be ignored", nextToken)
    }

    @Test
    fun `mix playlist panel parser extracts real title seed video id and ignores sidebar videos`() {
        assertEquals("ebZj_nrmH-c", YtMusicClient.extractSeedVideoIdFromMixListId("RDebZj_nrmH-c"))
        assertEquals("ebZj_nrmH-c", YtMusicClient.extractSeedVideoIdFromMixListId("RDAMVMebZj_nrmH-c"))
        assertNull(YtMusicClient.extractSeedVideoIdFromMixListId("RDCLAK5uy_abc1234567890"))

        val mixNextRaw = """
            {
              "contents": {
                "twoColumnWatchNextResults": {
                  "playlist": {
                    "playlist": {
                      "title": "Mix - Barsaat - Banjaare (Official Video)",
                      "contents": [
                        {
                          "playlistPanelVideoRenderer": {
                            "videoId": "ebZj_nrmH-c",
                            "title": {"simpleText": "Barsaat - Banjaare (Official Video)"},
                            "shortBylineText": {"runs": [{"text": "Banjaare"}]},
                            "lengthText": {"simpleText": "3:06"}
                          }
                        },
                        {
                          "playlistPanelVideoRenderer": {
                            "videoId": "RSZ5Vom6AKQ",
                            "title": {"runs": [{"text": "Bairan"}]},
                            "shortBylineText": {"runs": [{"text": "Banjaare"}]},
                            "lengthText": {"simpleText": "3:22"}
                          }
                        }
                      ]
                    }
                  },
                  "secondaryResults": {
                    "secondaryResults": {
                      "results": [
                        {
                          "playlistPanelVideoRenderer": {
                            "videoId": "xxxxxxxxxxx",
                            "title": {"simpleText": "Unrelated Sidebar Item"}
                          }
                        }
                      ]
                    }
                  }
                }
              }
            }
        """.trimIndent()

        val parsed = YtMusicClient.parseNextPlaylistPanel(mixNextRaw)
        assertEquals("Mix - Barsaat - Banjaare (Official Video)", parsed.title)
        assertEquals(listOf("ebZj_nrmH-c", "RSZ5Vom6AKQ"), parsed.tracks.map { it.videoId })
    }

    @Test
    fun `saved music links vault distinguishes playlists from single tracks and supports swipe delete undo`() {
        val track1 = MusicTrack(
            videoId = "ebZj_nrmH-c",
            title = "Barsaat - Banjaare",
            artist = "Banjaare",
            durationText = "3:06",
            thumbnailUrl = "https://i.ytimg.com/vi/ebZj_nrmH-c/hqdefault.jpg"
        )
        val track2 = MusicTrack(
            videoId = "RSZ5Vom6AKQ",
            title = "Bairan",
            artist = "Banjaare",
            durationText = "3:22",
            thumbnailUrl = "https://i.ytimg.com/vi/RSZ5Vom6AKQ/hqdefault.jpg"
        )
        val track3 = MusicTrack(
            videoId = "hHuG7FIKgtc",
            title = "Ishq",
            artist = "Faheem Abdullah",
            durationText = "3:48",
            thumbnailUrl = "https://i.ytimg.com/vi/hHuG7FIKgtc/hqdefault.jpg"
        )

        // 1. YouTube Mix / Playlist link saves as isPlaylist = true with lead cover thumbnail
        val mixImport = com.island.dynamic.tools.music.MusicLinkImportResult(
            title = "Mix - Barsaat - Banjaare",
            subtitle = "25 audio tracks",
            sourceUrl = "https://www.youtube.com/watch?v=ebZj_nrmH-c&list=RDebZj_nrmH-c",
            playlistId = "RDebZj_nrmH-c",
            tracks = listOf(track1, track2),
            startVideoId = "ebZj_nrmH-c"
        )
        val savedMix = com.island.dynamic.tools.music.OnlineMusicManager.buildSavedLinkEntry(mixImport)
        assertTrue(savedMix.isPlaylist)
        assertEquals(2, savedMix.trackCount)
        assertEquals("YouTube", savedMix.platformLabel)
        assertEquals(track1.thumbnailUrl, savedMix.thumbnailUrl)

        // 2. Single YouTube track link saves as isPlaylist = false even when related radio tracks exist in import
        val singleImport = com.island.dynamic.tools.music.MusicLinkImportResult(
            title = "Barsaat - Banjaare",
            subtitle = "Loaded track + 1 related tracks",
            sourceUrl = "https://youtu.be/ebZj_nrmH-c",
            playlistId = null,
            tracks = listOf(track1, track2),
            startVideoId = "ebZj_nrmH-c"
        )
        val savedSingle = com.island.dynamic.tools.music.OnlineMusicManager.buildSavedLinkEntry(singleImport)
        assertFalse(savedSingle.isPlaylist)
        assertEquals(1, savedSingle.trackCount)
        assertEquals("Banjaare", savedSingle.artist)
        assertEquals("3:06", savedSingle.durationText)

        // 3. Backward-compatible JSON deserialization for legacy SavedLinkPlaylist entries
        val codec = Json { ignoreUnknownKeys = true }
        val legacyJson = """{"id":"PL123","title":"Old Saved","sourceUrl":"https://youtube.com/playlist?list=PL123","trackCount":10}"""
        val decodedLegacy = codec.decodeFromString(com.island.dynamic.tools.music.SavedLinkPlaylist.serializer(), legacyJson)
        assertTrue("Legacy entries default cleanly to isPlaylist=true", decodedLegacy.isPlaylist)
        assertEquals("", decodedLegacy.platformLabel)

        // 4. Library & Saved Links Swipe-to-Delete + exact-index Undo restoration
        val libList = listOf(track1, track2, track3)
        val (afterLibDel, removedTrack) = com.island.dynamic.tools.music.OnlineMusicManager.removeTrackAtVideoId(libList, "RSZ5Vom6AKQ")
        assertNotNull(removedTrack)
        assertEquals(1, removedTrack!!.first)
        assertEquals(listOf("ebZj_nrmH-c", "hHuG7FIKgtc"), afterLibDel.map { it.videoId })
        val restoredLib = com.island.dynamic.tools.music.OnlineMusicManager.restoreIndexedTracks(afterLibDel, listOf(removedTrack))
        assertEquals(listOf("ebZj_nrmH-c", "RSZ5Vom6AKQ", "hHuG7FIKgtc"), restoredLib.map { it.videoId })

        val savedList = listOf(savedMix, savedSingle)
        val (afterSavedDel, removedSaved) = com.island.dynamic.tools.music.OnlineMusicManager.removeSavedLinkAtId(savedList, savedMix.id)
        assertNotNull(removedSaved)
        assertEquals(listOf(savedSingle.id), afterSavedDel.map { it.id })
        val restoredSaved = com.island.dynamic.tools.music.OnlineMusicManager.restoreIndexedSavedLinks(afterSavedDel, listOf(removedSaved!!))
        assertEquals(listOf(savedMix.id, savedSingle.id), restoredSaved.map { it.id })
    }

    @Test
    fun `local device media repository classifies audio and video items filters searches and builds playable tracks`() {
        // 1. Runtime permissions across Android 13+ (API 33+) vs Android 8-12 (API 26-32)
        val perms33 = com.island.dynamic.tools.music.LocalDeviceMediaRepository.requiredMediaPermissions(sdkInt = 33)
        assertEquals(
            listOf(android.Manifest.permission.READ_MEDIA_AUDIO, android.Manifest.permission.READ_MEDIA_VIDEO),
            perms33.toList()
        )
        val perms31 = com.island.dynamic.tools.music.LocalDeviceMediaRepository.requiredMediaPermissions(sdkInt = 31)
        assertEquals(listOf(android.Manifest.permission.READ_EXTERNAL_STORAGE), perms31.toList())

        // 2. Folder extraction & resolution formatting (internal storage + SD card paths)
        assertEquals("Gojol", com.island.dynamic.tools.music.LocalDeviceMediaRepository.extractFolderFromPath("/storage/ABCD-1234/Music/Gojol/allah_allah.mp3"))
        assertEquals("Download", com.island.dynamic.tools.music.LocalDeviceMediaRepository.extractFolderFromPath("Download/"))
        assertEquals("1080p", com.island.dynamic.tools.music.LocalDeviceMediaRepository.formatResolutionLabel(1920, 1080))
        assertEquals("720p", com.island.dynamic.tools.music.LocalDeviceMediaRepository.formatResolutionLabel(720, 1280))
        assertEquals("4K", com.island.dynamic.tools.music.LocalDeviceMediaRepository.formatResolutionLabel(3840, 2160))

        // 3. System beep filter keeps real user audio and drops tiny notification beeps
        assertFalse(com.island.dynamic.tools.music.LocalDeviceMediaRepository.isUsableAudioEntry(durationMs = 500L, sizeBytes = 4096L, folderName = "Download"))
        assertFalse(com.island.dynamic.tools.music.LocalDeviceMediaRepository.isUsableAudioEntry(durationMs = 2000L, sizeBytes = 32_000L, folderName = "Notifications"))
        assertTrue(com.island.dynamic.tools.music.LocalDeviceMediaRepository.isUsableAudioEntry(durationMs = 185_000L, sizeBytes = 4_000_000L, folderName = "Download"))

        // 4. Filter, sort, and toMusicTrack conversion for Audio & Video items
        val a1 = com.island.dynamic.tools.music.DeviceMediaItem(
            mediaStoreId = 10L,
            contentUri = "content://media/external/audio/media/10",
            title = "Allah Allah Gojol",
            artist = "Abu Rayhan",
            folderName = "Download",
            durationMs = 295_000L,
            sizeBytes = 5_200_000L,
            dateAddedSec = 200L,
            isVideo = false
        )
        val a2 = com.island.dynamic.tools.music.DeviceMediaItem(
            mediaStoreId = 11L,
            contentUri = "content://media/external/audio/media/11",
            title = "Barsaat",
            artist = "<unknown>",
            folderName = "SD Music",
            durationMs = 186_000L,
            sizeBytes = 3_900_000L,
            dateAddedSec = 500L,
            isVideo = false
        )
        val v1 = com.island.dynamic.tools.music.DeviceMediaItem(
            mediaStoreId = 20L,
            contentUri = "content://media/external/video/media/20",
            title = "Hasbi Rabbi Video",
            folderName = "Camera",
            durationMs = 240_000L,
            sizeBytes = 25_000_000L,
            dateAddedSec = 700L,
            isVideo = true,
            resolution = "1080p"
        )

        val newest = com.island.dynamic.tools.music.LocalDeviceMediaRepository.filterAndSortItems(
            listOf(a1, a2), query = "", sortOrder = com.island.dynamic.tools.music.DeviceMediaSortOrder.NEWEST
        )
        assertEquals(listOf(11L, 10L), newest.map { it.mediaStoreId })

        val byName = com.island.dynamic.tools.music.LocalDeviceMediaRepository.filterAndSortItems(
            listOf(a2, a1), query = "", sortOrder = com.island.dynamic.tools.music.DeviceMediaSortOrder.NAME_ASC
        )
        assertEquals(listOf(10L, 11L), byName.map { it.mediaStoreId })

        val searched = com.island.dynamic.tools.music.LocalDeviceMediaRepository.filterAndSortItems(
            listOf(a1, a2), query = "SD Music", sortOrder = com.island.dynamic.tools.music.DeviceMediaSortOrder.NEWEST
        )
        assertEquals(listOf(11L), searched.map { it.mediaStoreId })

        val audioTrack = a2.toMusicTrack()
        assertTrue(audioTrack.isLocalMedia)
        assertFalse(audioTrack.isVideoAudioOnly)
        assertEquals("SD Music", audioTrack.artist)
        assertEquals("3:06", audioTrack.durationText)

        val videoTrack = v1.toMusicTrack()
        assertTrue(videoTrack.isLocalMedia)
        assertTrue(videoTrack.isVideoAudioOnly)
        assertEquals("Camera • Video Audio", videoTrack.artist)
        assertTrue(videoTrack.thumbnailUrl.startsWith("local_art:"))
    }

    @Test
    fun `charging animation styles provide 10 designs accurate liquid level math and backward compatible json`() {
        val allStyles = com.island.dynamic.domain.model.ChargingAnimationStyle.entries
        assertEquals(10, allStyles.size)
        assertEquals(allStyles.size, allStyles.map { it.displayName }.toSet().size)
        allStyles.forEach { style ->
            assertTrue(style.displayName.isNotBlank())
            assertTrue(style.subtitle.isNotBlank())
            val accent = com.island.dynamic.overlay.chargingStyleAccentColor(style, isFastCharging = true)
            assertTrue(accent.alpha > 0.9f)
        }

        // Fill fraction clamping (0..100 -> 0f..1f)
        assertEquals(0f, com.island.dynamic.overlay.computeChargingFillFraction(-10), 0.0001f)
        assertEquals(0.20f, com.island.dynamic.overlay.computeChargingFillFraction(20), 0.0001f)
        assertEquals(0.50f, com.island.dynamic.overlay.computeChargingFillFraction(50), 0.0001f)
        assertEquals(0.97f, com.island.dynamic.overlay.computeChargingFillFraction(97), 0.0001f)
        assertEquals(1f, com.island.dynamic.overlay.computeChargingFillFraction(150), 0.0001f)

        // Liquid wave waterline mapping (0% below bottom, 50% exact center, 100% above top, safe on 0 diameter)
        val top = 10f
        val diameter = 100f
        assertTrue(com.island.dynamic.overlay.computeWaveWaterlineY(top, diameter, 0f, 4f) > top + diameter)
        assertEquals(top + diameter / 2f, com.island.dynamic.overlay.computeWaveWaterlineY(top, diameter, 0.5f, 4f), 0.001f)
        assertTrue(com.island.dynamic.overlay.computeWaveWaterlineY(top, diameter, 1f, 4f) < top)
        assertEquals(top, com.island.dynamic.overlay.computeWaveWaterlineY(top, 0f, 0.5f, 4f), 0.001f)

        // English & Bangla percentage badge formatting
        assertEquals("50%", com.island.dynamic.overlay.formatChargingBadgeText(50, useBanglaNumerals = false))
        assertEquals("৫০%", com.island.dynamic.overlay.formatChargingBadgeText(50, useBanglaNumerals = true))
        assertEquals("100%", com.island.dynamic.overlay.formatChargingBadgeText(120, useBanglaNumerals = false))

        // Backward-compatible deserialization from legacy settings JSON missing chargingAnimationStyle
        val legacyJson = """{"serviceEnabled":true,"idleWidthDp":112.0}"""
        val decodedLegacy = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
            .decodeFromString<IslandSettings>(legacyJson)
        assertEquals(
            com.island.dynamic.domain.model.ChargingAnimationStyle.CLASSIC_BOLT,
            decodedLegacy.chargingAnimationStyle
        )

        // Round-trip serialization preserves selected charging animation style
        val custom = IslandSettings(
            chargingAnimationStyle = com.island.dynamic.domain.model.ChargingAnimationStyle.IRIDESCENT_LIQUID_GLASS
        )
        val encoded = kotlinx.serialization.json.Json.encodeToString(IslandSettings.serializer(), custom)
        val decoded = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
            .decodeFromString<IslandSettings>(encoded)
        assertEquals(
            com.island.dynamic.domain.model.ChargingAnimationStyle.IRIDESCENT_LIQUID_GLASS,
            decoded.chargingAnimationStyle
        )

        // Full-pill vs circular bubble classification
        assertTrue(com.island.dynamic.domain.model.ChargingAnimationStyle.IRIDESCENT_LIQUID_GLASS.isFullPillStyle)
        assertEquals(1, allStyles.count { it.isFullPillStyle })
        assertFalse(com.island.dynamic.domain.model.ChargingAnimationStyle.EMERALD_LIQUID_ORB.isFullPillStyle)

        // shouldShowSecondaryBubble hides the separate circular charging bubble ONLY for full-pill style
        val chargingItem = LiveActivityItem.ChargingActivity(batteryPercent = 65, isCharging = true, isFastCharging = true)
        val timerItem = LiveActivityItem.TimerActivity(
            id = "t1",
            title = "Timer",
            remainingMs = 60_000L,
            totalMs = 60_000L,
            isPaused = false
        )
        val stateFullPillCharging = IslandUiState(
            presentationMode = IslandPresentationMode.COMPACT_ACTIVITY,
            secondaryActivity = chargingItem,
            settings = IslandSettings(chargingAnimationStyle = com.island.dynamic.domain.model.ChargingAnimationStyle.IRIDESCENT_LIQUID_GLASS)
        )
        assertFalse(com.island.dynamic.overlay.shouldShowSecondaryBubble(stateFullPillCharging))

        val stateCircularCharging = stateFullPillCharging.copy(
            settings = IslandSettings(chargingAnimationStyle = com.island.dynamic.domain.model.ChargingAnimationStyle.EMERALD_LIQUID_ORB)
        )
        assertTrue(com.island.dynamic.overlay.shouldShowSecondaryBubble(stateCircularCharging))

        val stateFullPillTimer = stateFullPillCharging.copy(secondaryActivity = timerItem)
        assertTrue(com.island.dynamic.overlay.shouldShowSecondaryBubble(stateFullPillTimer))

        // Center punch-hole camera cutout guard
        val centerCutout = CutoutGeometry(
            hasCutout = true,
            centerXpx = 540f,
            topYpx = 18f,
            widthPx = 64f,
            heightPx = 64f,
            screenWidthPx = 1080,
            screenHeightPx = 2400,
            statusBarHeightPx = 96,
            density = 3f
        )
        assertTrue(com.island.dynamic.overlay.isCenterCameraCutoutOverPill(centerCutout, IslandSettings(), isPreviewMode = false))
        assertFalse(com.island.dynamic.overlay.isCenterCameraCutoutOverPill(centerCutout, IslandSettings(), isPreviewMode = true))
        assertFalse(com.island.dynamic.overlay.isCenterCameraCutoutOverPill(centerCutout.copy(hasCutout = false), IslandSettings(), isPreviewMode = false))
        assertFalse(com.island.dynamic.overlay.isCenterCameraCutoutOverPill(centerCutout.copy(centerXpx = 120f), IslandSettings(), isPreviewMode = false))
        assertFalse(com.island.dynamic.overlay.isCenterCameraCutoutOverPill(centerCutout, IslandSettings(offsetYDp = 18f), isPreviewMode = false))
    }

    @Test
    fun `landscape cutout rejection fullscreen auto hide and dismiss scrim back interception work cleanly`() {
        // 1. CutoutDetector rejects side punch-hole rotated to left/right edge in landscape
        assertTrue(
            CutoutDetector.isValidTopCutoutCandidate(
                top = 18, bottom = 82, left = 508, right = 572,
                screenW = 1080, screenH = 2400, statusBarH = 96
            )
        )
        // Rotated left-edge punch-hole in landscape (y ≈ screenH / 2) MUST be rejected
        assertFalse(
            CutoutDetector.isValidTopCutoutCandidate(
                top = 508, bottom = 572, left = 18, right = 82,
                screenW = 2400, screenH = 1080, statusBarH = 96
            )
        )
        // Rotated right-edge punch-hole in landscape MUST also be rejected
        assertFalse(
            CutoutDetector.isValidTopCutoutCandidate(
                top = 490, bottom = 560, left = 2310, right = 2380,
                screenW = 2400, screenH = 1080, statusBarH = 96
            )
        )

        // 2. Fullscreen detection allows side camera cutout inset in landscape videos
        assertTrue(
            com.island.dynamic.system.accessibility.IslandAccessibilityService.isFullscreenAppBounds(
                top = 0, width = 2160, height = 1080,
                screenW = 2400, screenH = 1080, statusBarH = 96,
                isLandscape = true, hasTopSystemStatusWindow = false
            )
        )
        assertFalse(
            com.island.dynamic.system.accessibility.IslandAccessibilityService.isFullscreenAppBounds(
                top = 0, width = 2400, height = 1080,
                screenW = 2400, screenH = 1080, statusBarH = 96,
                isLandscape = true, hasTopSystemStatusWindow = true
            )
        )
        assertFalse(
            com.island.dynamic.system.accessibility.IslandAccessibilityService.isFullscreenAppBounds(
                top = 96, width = 1080, height = 2200,
                screenW = 1080, screenH = 2400, statusBarH = 96,
                isLandscape = false, hasTopSystemStatusWindow = false
            )
        )

        // 3. Landscape BANNER stays sleek (<= 388dp) instead of stretching across the entire video
        val landscapeCutout = CutoutGeometry(
            hasCutout = false, centerXpx = 1200f, topYpx = 18f,
            widthPx = 312f, heightPx = 90f,
            screenWidthPx = 2400, screenHeightPx = 1080, statusBarHeightPx = 96, density = 3f
        )
        val bannerState = IslandUiState(
            presentationMode = IslandPresentationMode.BANNER,
            statusBar = com.island.dynamic.domain.model.StatusBarUiState(isLandscape = true),
            cutout = landscapeCutout
        )
        val (bannerW, bannerH, _) = com.island.dynamic.overlay.computeTargetIslandBoxSize(bannerState, isPreviewMode = false)
        assertTrue("Landscape banner width should be <= 388dp, got $bannerW", bannerW.value <= 388f)
        assertEquals(68f, bannerH.value, 0.01f)

        // 4. Fullscreen auto-hide hides IDLE, media pill, and non-call banners, while keeping calls & expanded UI
        val mediaItem = LiveActivityItem.MediaActivity(
            packageName = "com.test", appName = "Music", title = "Song", artist = "Artist",
            isPlaying = true, positionMs = 0L, durationMs = 100_000L
        )
        val callItem = LiveActivityItem.CallActivity(
            callerName = "Ali", callerNumber = "017", isIncoming = true, isOngoing = false, startedAtMs = 0L
        )
        val fsBase = IslandUiState(
            statusBar = com.island.dynamic.domain.model.StatusBarUiState(isFullscreenApp = true, isLandscape = true),
            settings = IslandSettings(autoHideFullscreen = true)
        )
        assertTrue(com.island.dynamic.overlay.shouldHideInFullscreen(fsBase.copy(presentationMode = IslandPresentationMode.IDLE)))
        assertTrue(com.island.dynamic.overlay.shouldHideInFullscreen(fsBase.copy(presentationMode = IslandPresentationMode.COMPACT_ACTIVITY, primaryActivity = mediaItem)))
        assertTrue(com.island.dynamic.overlay.shouldHideInFullscreen(fsBase.copy(presentationMode = IslandPresentationMode.BANNER)))
        assertFalse(com.island.dynamic.overlay.shouldHideInFullscreen(fsBase.copy(presentationMode = IslandPresentationMode.COMPACT_ACTIVITY, primaryActivity = callItem)))
        assertFalse(com.island.dynamic.overlay.shouldHideInFullscreen(fsBase.copy(presentationMode = IslandPresentationMode.EXPANDED_HUB)))
        assertFalse(com.island.dynamic.overlay.shouldHideInFullscreen(fsBase.copy(settings = IslandSettings(autoHideFullscreen = false), presentationMode = IslandPresentationMode.COMPACT_ACTIVITY, primaryActivity = mediaItem)))

        // 5. Dismiss scrim & Back interception policies
        assertFalse(com.island.dynamic.overlay.shouldUseDismissScrim(IslandUiState(presentationMode = IslandPresentationMode.IDLE)))
        assertFalse(com.island.dynamic.overlay.shouldUseDismissScrim(IslandUiState(presentationMode = IslandPresentationMode.COMPACT_ACTIVITY)))
        assertFalse(com.island.dynamic.overlay.shouldUseDismissScrim(IslandUiState(presentationMode = IslandPresentationMode.BANNER)))
        assertTrue(com.island.dynamic.overlay.shouldUseDismissScrim(IslandUiState(presentationMode = IslandPresentationMode.EXPANDED_ACTIVITY)))
        assertTrue(com.island.dynamic.overlay.shouldUseDismissScrim(IslandUiState(presentationMode = IslandPresentationMode.EXPANDED_QUICK_CONTROLS)))
        assertTrue(com.island.dynamic.overlay.shouldUseDismissScrim(IslandUiState(presentationMode = IslandPresentationMode.NOTIFICATION_CENTER)))
        assertTrue(com.island.dynamic.overlay.shouldUseDismissScrim(IslandUiState(presentationMode = IslandPresentationMode.EXPANDED_HUB, isHubPinned = false)))
        assertFalse(com.island.dynamic.overlay.shouldUseDismissScrim(IslandUiState(presentationMode = IslandPresentationMode.EXPANDED_HUB, isHubPinned = true)))

        assertTrue(com.island.dynamic.overlay.shouldInterceptBackForOverlay(IslandUiState(presentationMode = IslandPresentationMode.EXPANDED_ACTIVITY)))
        assertTrue(com.island.dynamic.overlay.shouldInterceptBackForOverlay(IslandUiState(presentationMode = IslandPresentationMode.EXPANDED_QUICK_CONTROLS)))
        assertTrue(com.island.dynamic.overlay.shouldInterceptBackForOverlay(IslandUiState(presentationMode = IslandPresentationMode.NOTIFICATION_CENTER)))
        assertTrue(com.island.dynamic.overlay.shouldInterceptBackForOverlay(IslandUiState(presentationMode = IslandPresentationMode.EXPANDED_HUB, isHubPinned = false, activeHubTool = HubToolId.OVERVIEW)))
        assertFalse(com.island.dynamic.overlay.shouldInterceptBackForOverlay(IslandUiState(presentationMode = IslandPresentationMode.EXPANDED_HUB, isHubPinned = true, activeHubTool = HubToolId.OVERVIEW)))
        // Song Finder without keyboard stays non-focusable so Reels/TikTok/YouTube audio doesn't auto-pause
        assertFalse(com.island.dynamic.overlay.shouldInterceptBackForOverlay(IslandUiState(presentationMode = IslandPresentationMode.EXPANDED_HUB, isHubPinned = false, activeHubTool = HubToolId.SONG_FINDER, hubKeyboardRequested = false)))
        assertTrue(com.island.dynamic.overlay.shouldInterceptBackForOverlay(IslandUiState(presentationMode = IslandPresentationMode.EXPANDED_HUB, isHubPinned = false, activeHubTool = HubToolId.SONG_FINDER, hubKeyboardRequested = true)))
    }

    @Test
    fun `remote wallpaper library catalog parser sanitizes ids builds cdn fallbacks and handles future categories`() {
        val sampleJson = """
            {
              "version": 1,
              "lastUpdated": "2026-12-19T20:38:50Z",
              "categories": [
                {"id": "abstract", "name": "Abstract", "count": 2},
                {"id": "islamic", "name": "Islamic", "count": 1}
              ],
              "wallpapers": [
                {
                  "id": "abstract_001",
                  "name": "Copper Curves",
                  "category": "abstract",
                  "thumbnail": "https://cdn.jsdelivr.net/gh/labibmahmud236-alt/my-wallpaper-library@main/wallpapers/thumbnails/abstract_001.webp",
                  "image": "https://cdn.jsdelivr.net/gh/labibmahmud236-alt/my-wallpaper-library@main/wallpapers/full/abstract_001.webp",
                  "width": 640,
                  "height": 1390,
                  "format": "webp"
                },
                {
                  "id": "islamic_001",
                  "name": "Crescent Glow",
                  "category": "islamic",
                  "image": "https://raw.githubusercontent.com/labibmahmud236-alt/my-wallpaper-library/main/wallpapers/full/islamic_001.jpg",
                  "width": 1080,
                  "height": 2400
                },
                {
                  "id": "broken_no_image",
                  "name": "Invalid"
                }
              ]
            }
        """.trimIndent()

        val cat = com.island.dynamic.tools.capture.WallpaperController.parseRemoteCatalogJson(sampleJson)
        assertEquals(1, cat.version)
        assertEquals(2, cat.wallpapers.size)
        assertEquals(2, cat.categories.size)

        val w1 = cat.wallpapers[0]
        assertEquals("abstract_001", w1.id)
        assertEquals("Copper Curves", w1.title)
        assertEquals("abstract", w1.category)
        assertTrue(w1.isRemote)
        assertEquals("webp", w1.format)
        assertEquals(640, w1.width)
        assertEquals(1390, w1.height)

        val w2 = cat.wallpapers[1]
        assertEquals("jpg", w2.format)
        assertEquals(w2.sourceUrlOrPath, w2.thumbnailUrl)

        // CDN <-> GitHub raw fallback derivation
        val urlsFromCdn = com.island.dynamic.tools.capture.WallpaperController.buildCandidateImageUrls(w1.sourceUrlOrPath)
        assertEquals(2, urlsFromCdn.size)
        assertTrue(urlsFromCdn[0].startsWith("https://cdn.jsdelivr.net/"))
        assertTrue(urlsFromCdn[1].startsWith("https://raw.githubusercontent.com/"))

        val urlsFromRaw = com.island.dynamic.tools.capture.WallpaperController.buildCandidateImageUrls(w2.sourceUrlOrPath)
        assertEquals(2, urlsFromRaw.size)
        assertTrue(urlsFromRaw[0].startsWith("https://raw.githubusercontent.com/"))
        assertTrue(urlsFromRaw[1].startsWith("https://cdn.jsdelivr.net/"))

        // Safe filename sanitization prevents path traversal
        assertEquals(".._.._etc_passwd", com.island.dynamic.tools.capture.WallpaperController.sanitizeWallpaperId("../../etc/passwd"))
        assertEquals("webp", com.island.dynamic.tools.capture.WallpaperController.normalizeWallpaperFormat("exe", "https://example.com/a.bin"))
        assertEquals("png", com.island.dynamic.tools.capture.WallpaperController.normalizeWallpaperFormat("", "https://example.com/pic.PNG?v=2"))

        // Cache-busting URL helper ensures newly added GitHub wallpapers appear immediately
        assertEquals(
            "https://raw.githubusercontent.com/labibmahmud236-alt/my-wallpaper-library/main/wallpapers.json?t=170000",
            com.island.dynamic.tools.capture.WallpaperController.buildCacheBustedCatalogUrl(
                "https://raw.githubusercontent.com/labibmahmud236-alt/my-wallpaper-library/main/wallpapers.json",
                170000L
            )
        )
        assertEquals(
            "https://example.com/wallpapers.json?v=1&t=170000",
            com.island.dynamic.tools.capture.WallpaperController.buildCacheBustedCatalogUrl(
                "https://example.com/wallpapers.json?v=1",
                170000L
            )
        )

        // Centered horizontal window offset stays strictly 0 in both collapsed & expanded states on centered punch-holes
        val centeredCutout = CutoutGeometry(
            hasCutout = true,
            centerXpx = 540f,
            topYpx = 24f,
            widthPx = 64f,
            heightPx = 64f,
            screenWidthPx = 1080,
            screenHeightPx = 2400,
            statusBarHeightPx = 96,
            density = 3f
        )
        assertEquals(
            0,
            com.island.dynamic.overlay.computeCenteredHorizontalOffsetPx(
                cutout = centeredCutout,
                contentWidthPx = 336,
                winWidthPx = 420,
                offsetXDp = 0f
            )
        )
        assertEquals(
            0,
            com.island.dynamic.overlay.computeCenteredHorizontalOffsetPx(
                cutout = centeredCutout,
                contentWidthPx = 1008,
                winWidthPx = 1080,
                offsetXDp = 0f
            )
        )
        // Off-center punch-hole clamps safely inside screen bounds
        val leftCutout = centeredCutout.copy(centerXpx = 140f)
        val collapsedLeftX = com.island.dynamic.overlay.computeCenteredHorizontalOffsetPx(
            cutout = leftCutout,
            contentWidthPx = 336,
            winWidthPx = 420,
            offsetXDp = 0f
        )
        assertTrue("Off-center cutout should stay negative (left of center), got $collapsedLeftX", collapsedLeftX < 0)
        assertTrue("Off-center cutout should not clip off-screen, got $collapsedLeftX", collapsedLeftX >= -((1080 - 420) / 2))
    }
}
