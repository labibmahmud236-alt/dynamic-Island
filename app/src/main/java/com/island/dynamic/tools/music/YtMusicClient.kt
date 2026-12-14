package com.island.dynamic.tools.music

import android.content.Context
import com.island.dynamic.tools.downloader.YoutubeDlEngineHolder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

data class MusicSearchResult(
    val tracks: List<MusicTrack>,
    val playlists: List<MusicPlaylistCard>
)

data class PlaylistDetailsResult(
    val title: String,
    val tracks: List<MusicTrack>
)

/**
 * Pure-Kotlin YouTube Music InnerTube + LRCLIB client inspired by SimpMusic 2.7.0.
 *
 * - Instant search, autocomplete, Home charts/playlists, and Auto-Radio via WEB_REMIX.
 * - 3-tier verified full-stream audio resolution (no 1MB/403 cutoff):
 *     Tier 1: VISIONOS (1.04 + fresh visitorData) -> direct HTTP 200/206 Opus/AAC full song
 *     Tier 2: VISIONOS (1.02 + fresh visitorData) -> backup direct HTTP 200/206 Opus/AAC
 *     Tier 3: Embedded offline yt-dlp + QuickJS fallback -> guaranteed playback on rare tracks
 */
object YtMusicClient {
    private const val WEB_REMIX_VERSION = "1.20250101.01.00"
    private const val WEB_USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
    private const val LINK_PREVIEW_USER_AGENT =
        "facebookexternalhit/1.1 (+http://www.facebook.com/externalhit_uatext.php)"

    private const val VISIONOS_104_VERSION = "1.04"
    private const val VISIONOS_104_UA =
        "com.google.visionos.youtube/1.04(RealityDevice17,1; U; CPU visionOS 26_6_0 like Mac OS X; en_US)"

    private const val VISIONOS_102_VERSION = "1.02"
    private const val VISIONOS_102_UA =
        "com.google.visionos.youtube/1.02(RealityDevice14,1; U; CPU visionOS 25_6_0 like Mac OS X; en_US)"

    private val streamCache = ConcurrentHashMap<String, StreamResolution>()
    private val pendingTrackCache = ConcurrentHashMap<String, MusicTrack>()

    @Volatile
    private var cachedVisitorData: String = ""

    @Volatile
    private var visitorFetchedAtMs: Long = 0L

    private fun countryCode(): String {
        val c = Locale.getDefault().country.uppercase(Locale.US)
        return if (c.length == 2) c else "BD"
    }

    private fun webRemixContext(): JSONObject = JSONObject().put(
        "client",
        JSONObject()
            .put("clientName", "WEB_REMIX")
            .put("clientVersion", WEB_REMIX_VERSION)
            .put("hl", "en")
            .put("gl", countryCode())
    )

    private fun webRemixHeaders(): Map<String, String> = mapOf(
        "User-Agent" to WEB_USER_AGENT,
        "Origin" to "https://music.youtube.com",
        "Referer" to "https://music.youtube.com/",
        "Accept-Language" to "en-US,en;q=0.9"
    )

    private fun youtubeWebContext(): JSONObject = JSONObject().put(
        "client",
        JSONObject()
            .put("clientName", "WEB")
            .put("clientVersion", "2.20260201.01.00")
            .put("hl", "en")
            .put("gl", countryCode())
    )

    private fun youtubeWebHeaders(): Map<String, String> = mapOf(
        "User-Agent" to WEB_USER_AGENT,
        "Origin" to "https://www.youtube.com",
        "Referer" to "https://www.youtube.com/",
        "Accept-Language" to "en-US,en;q=0.9"
    )

    fun invalidateStreamCache(videoId: String) {
        streamCache.keys.filter { it.startsWith("$videoId|") }.forEach { streamCache.remove(it) }
    }

    suspend fun getVisitorData(forceRefresh: Boolean = false): String = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        if (!forceRefresh && cachedVisitorData.isNotBlank() && (now - visitorFetchedAtMs) < 6L * 3600_000L) {
            return@withContext cachedVisitorData
        }
        val body = JSONObject().put("context", webRemixContext())
        val raw = runCatching {
            httpPostJson(
                url = "https://youtubei.googleapis.com/youtubei/v1/visitor_id?prettyPrint=false",
                body = body.toString(),
                headers = mapOf("User-Agent" to WEB_USER_AGENT)
            )
        }.getOrNull()
        val parsed = raw?.let {
            runCatching { JSONObject(it).optJSONObject("responseContext")?.optString("visitorData").orEmpty() }.getOrDefault("")
        }.orEmpty()
        if (parsed.isNotBlank()) {
            cachedVisitorData = parsed
            visitorFetchedAtMs = now
        }
        cachedVisitorData
    }

    suspend fun getSearchSuggestions(input: String): List<String> = withContext(Dispatchers.IO) {
        val q = input.trim()
        if (q.length < 2) return@withContext emptyList()
        val body = JSONObject()
            .put("context", webRemixContext())
            .put("input", q)
        val raw = runCatching {
            httpPostJson(
                url = "https://music.youtube.com/youtubei/v1/music/get_search_suggestions?prettyPrint=false",
                body = body.toString(),
                headers = webRemixHeaders()
            )
        }.getOrNull() ?: return@withContext emptyList()
        parseSuggestionsJson(raw)
    }

    suspend fun search(query: String, filter: MusicSearchFilter = MusicSearchFilter.ALL): Result<MusicSearchResult> =
        withContext(Dispatchers.IO) {
            runCatching {
                val q = query.trim()
                if (q.isBlank()) return@runCatching MusicSearchResult(emptyList(), emptyList())
                val body = JSONObject()
                    .put("context", webRemixContext())
                    .put("query", q)
                filter.ytMusicParams?.let { body.put("params", it) }

                val raw = httpPostJson(
                    url = "https://music.youtube.com/youtubei/v1/search?prettyPrint=false",
                    body = body.toString(),
                    headers = webRemixHeaders()
                )
                parseSearchResponse(raw, filter)
            }
        }

    /**
     * Searches BOTH YouTube Music (studio songs, albums, curated playlists) AND full YouTube
     * (all Bangla gozols, Urdu naat, indie covers, live audio, podcasts, stories) in parallel
     * so users never hit a limited catalog.
     */
    suspend fun searchCombined(query: String, filter: MusicSearchFilter = MusicSearchFilter.ALL): Result<MusicSearchResult> =
        withContext(Dispatchers.IO) {
            runCatching {
                val q = query.trim()
                if (q.isBlank()) return@runCatching MusicSearchResult(emptyList(), emptyList())
                if (filter == MusicSearchFilter.PLAYLISTS) {
                    return@runCatching search(q, MusicSearchFilter.PLAYLISTS).getOrThrow()
                }
                coroutineScope {
                    val ytMusicDeferred = async { search(q, filter).getOrNull() }
                    val ytSongsDeferred = async {
                        if (filter == MusicSearchFilter.ALL) search(q, MusicSearchFilter.SONGS).getOrNull() else null
                    }
                    val ytPlaylistsDeferred = async {
                        if (filter == MusicSearchFilter.ALL) search(q, MusicSearchFilter.PLAYLISTS).getOrNull() else null
                    }
                    val ytWebDeferred = async {
                        if (filter == MusicSearchFilter.ALL || filter == MusicSearchFilter.VIDEOS) {
                            searchYoutubeWeb(q).getOrNull()
                        } else null
                    }

                    val primary = ytMusicDeferred.await()
                    val songsExtra = ytSongsDeferred.await()
                    val playlistsExtra = ytPlaylistsDeferred.await()
                    val webExtra = ytWebDeferred.await()

                    val mergedTracks = LinkedHashMap<String, MusicTrack>()
                    songsExtra?.tracks?.forEach { mergedTracks.putIfAbsent(it.videoId, it) }
                    primary?.tracks?.forEach { mergedTracks.putIfAbsent(it.videoId, it) }
                    webExtra?.tracks?.forEach { mergedTracks.putIfAbsent(it.videoId, it) }

                    val mergedPlaylists = LinkedHashMap<String, MusicPlaylistCard>()
                    primary?.playlists?.forEach { mergedPlaylists.putIfAbsent(it.browseId, it) }
                    playlistsExtra?.playlists?.forEach { mergedPlaylists.putIfAbsent(it.browseId, it) }
                    webExtra?.playlists?.forEach { mergedPlaylists.putIfAbsent(it.browseId, it) }

                    if (mergedTracks.isEmpty() && mergedPlaylists.isEmpty() && primary == null && webExtra == null) {
                        throw IllegalStateException("Check internet connection")
                    }
                    MusicSearchResult(
                        tracks = mergedTracks.values.toList(),
                        playlists = mergedPlaylists.values.toList()
                    )
                }
            }
        }

    suspend fun searchYoutubeWeb(query: String): Result<MusicSearchResult> = withContext(Dispatchers.IO) {
        runCatching {
            val body = JSONObject()
                .put("context", youtubeWebContext())
                .put("query", query.trim())
            val raw = httpPostJson(
                url = "https://www.youtube.com/youtubei/v1/search?prettyPrint=false",
                body = body.toString(),
                headers = youtubeWebHeaders()
            )
            parseYoutubeWebSearchResponse(raw)
        }
    }

    suspend fun getHomeShelves(): Result<List<MusicShelf>> = withContext(Dispatchers.IO) {
        runCatching {
            val body = JSONObject()
                .put("context", webRemixContext())
                .put("browseId", "FEmusic_home")
            val raw = httpPostJson(
                url = "https://music.youtube.com/youtubei/v1/browse?prettyPrint=false",
                body = body.toString(),
                headers = webRemixHeaders()
            )
            parseHomeShelves(raw)
        }
    }

    /**
     * Loads curated multi-genre playlist shelves (Bangla, Islamic Gojol, Hindi/Bollywood,
     * Urdu/Sufi/Global Charts + YouTube Music Home) in parallel so Discover always displays
     * a massive, organized playlist library right on the front page.
     */
    suspend fun getCuratedDiscoverShelves(): Result<List<MusicShelf>> = withContext(Dispatchers.IO) {
        runCatching {
            val curatedQueries = listOf(
                "Bangla Hit Playlists" to "bangla romantic songs hit playlist",
                "Bangla Gojol & Islamic Playlists" to "bangla islamic gojol nasheed playlist",
                "Hindi & Bollywood Playlists" to "arijit singh bollywood hindi songs playlist",
                "Urdu Naat, Sufi & Global Charts" to "urdu naat sharif sufi top 50 global playlist"
            )
            coroutineScope {
                val shelfJobs = curatedQueries.map { (title, query) ->
                    async {
                        val res = search(query, MusicSearchFilter.PLAYLISTS).getOrNull()
                        val pls = res?.playlists.orEmpty()
                        if (pls.isNotEmpty()) MusicShelf(title = title, playlists = pls) else null
                    }
                }
                val homeJob = async { getHomeShelves().getOrDefault(emptyList()) }

                val out = ArrayList<MusicShelf>()
                shelfJobs.forEach { job -> job.await()?.let { out.add(it) } }
                homeJob.await().forEach { s ->
                    if (s.playlists.isNotEmpty() || s.tracks.isNotEmpty()) out.add(s)
                }
                out
            }
        }
    }

    suspend fun getPlaylistTracks(browseId: String): Result<List<MusicTrack>> =
        getPlaylistDetails(browseId).map { it.tracks }

    suspend fun getPlaylistDetails(
        browseIdOrListId: String,
        seedVideoId: String? = null,
        preferYoutubeWeb: Boolean = false
    ): Result<PlaylistDetailsResult> =
        withContext(Dispatchers.IO) {
            runCatching {
                val rawId = browseIdOrListId.trim()
                val bareListId = rawId.removePrefix("VL")

                // YouTube Mix / Auto-Radio playlists (RD... except curated RDCLAK...) resolve via /youtubei/v1/next.
                // Prefer www.youtube.com/next for regular YouTube Mix links so track order & title match YouTube!
                if (bareListId.startsWith("RD") && !bareListId.startsWith("RDCLAK")) {
                    val effectiveSeed = seedVideoId?.trim()?.takeIf { it.length == 11 }
                        ?: extractSeedVideoIdFromMixListId(bareListId)

                    suspend fun fetchNextMix(useYoutubeWeb: Boolean): PlaylistDetailsResult? = runCatching {
                        val body = JSONObject()
                            .put("context", if (useYoutubeWeb) youtubeWebContext() else webRemixContext())
                            .put("playlistId", bareListId)
                        if (!useYoutubeWeb) body.put("isAudioOnly", true)
                        if (!effectiveSeed.isNullOrBlank()) body.put("videoId", effectiveSeed)
                        val raw = httpPostJson(
                            url = if (useYoutubeWeb) {
                                "https://www.youtube.com/youtubei/v1/next?prettyPrint=false"
                            } else {
                                "https://music.youtube.com/youtubei/v1/next?prettyPrint=false"
                            },
                            body = body.toString(),
                            headers = if (useYoutubeWeb) youtubeWebHeaders() else webRemixHeaders()
                        )
                        val parsed = parseNextPlaylistPanel(raw)
                        if (parsed.tracks.isNotEmpty()) parsed else null
                    }.getOrNull()

                    val primaryMix = fetchNextMix(useYoutubeWeb = preferYoutubeWeb)
                    if (primaryMix != null) return@runCatching primaryMix
                    val fallbackMix = fetchNextMix(useYoutubeWeb = !preferYoutubeWeb)
                    if (fallbackMix != null) return@runCatching fallbackMix
                }

                val normalizedId = if (rawId.startsWith("VL") || rawId.startsWith("MPRE") || rawId.startsWith("UC")) {
                    rawId
                } else {
                    "VL$rawId"
                }

                suspend fun fetchFromYtMusic(): PlaylistDetailsResult? = runCatching {
                    val body = JSONObject()
                        .put("context", webRemixContext())
                        .put("browseId", normalizedId)
                    val raw = httpPostJson(
                        url = "https://music.youtube.com/youtubei/v1/browse?prettyPrint=false",
                        body = body.toString(),
                        headers = webRemixHeaders()
                    )
                    var root = JSONObject(raw)
                    val title = parsePlaylistHeaderTitle(root)
                    val allTracks = LinkedHashMap<String, MusicTrack>()
                    val (firstTracks, firstCont) = parseYtMusicPlaylistPage(root, isContinuation = false)
                    firstTracks.forEach { allTracks.putIfAbsent(it.videoId, it) }

                    var contToken = firstCont
                    var page = 0
                    while (!contToken.isNullOrBlank() && page < 8 && allTracks.size < 800) {
                        page += 1
                        val nextBody = JSONObject()
                            .put("context", webRemixContext())
                            .put("continuation", contToken)
                        val nextRaw = runCatching {
                            httpPostJson(
                                url = "https://music.youtube.com/youtubei/v1/browse?prettyPrint=false",
                                body = nextBody.toString(),
                                headers = webRemixHeaders()
                            )
                        }.getOrNull() ?: break
                        root = JSONObject(nextRaw)
                        val before = allTracks.size
                        val (pageTracks, nextCont) = parseYtMusicPlaylistPage(root, isContinuation = true)
                        pageTracks.forEach { allTracks.putIfAbsent(it.videoId, it) }
                        if (allTracks.size == before) break
                        contToken = nextCont
                    }
                    PlaylistDetailsResult(title = title.ifBlank { "Playlist" }, tracks = allTracks.values.toList())
                }.getOrNull()?.takeIf { it.tracks.isNotEmpty() }

                suspend fun fetchFromYoutubeWeb(): PlaylistDetailsResult? = runCatching {
                    val webBody = JSONObject()
                        .put("context", youtubeWebContext())
                        .put("browseId", normalizedId)
                    val webRaw = httpPostJson(
                        url = "https://www.youtube.com/youtubei/v1/browse?prettyPrint=false",
                        body = webBody.toString(),
                        headers = youtubeWebHeaders()
                    )
                    var webRoot = JSONObject(webRaw)
                    val webTitle = parsePlaylistHeaderTitle(webRoot)
                    val allWebTracks = LinkedHashMap<String, MusicTrack>()
                    val (firstTracks, firstCont) = parseYoutubeWebPlaylistPage(webRoot, isContinuation = false)
                    firstTracks.forEach { allWebTracks.putIfAbsent(it.videoId, it) }

                    var webCont = firstCont
                    var webPage = 0
                    while (!webCont.isNullOrBlank() && webPage < 8 && allWebTracks.size < 800) {
                        webPage += 1
                        val nextBody = JSONObject()
                            .put("context", youtubeWebContext())
                            .put("continuation", webCont)
                        val nextRaw = runCatching {
                            httpPostJson(
                                url = "https://www.youtube.com/youtubei/v1/browse?prettyPrint=false",
                                body = nextBody.toString(),
                                headers = youtubeWebHeaders()
                            )
                        }.getOrNull() ?: break
                        webRoot = JSONObject(nextRaw)
                        val before = allWebTracks.size
                        val (pageTracks, nextCont) = parseYoutubeWebPlaylistPage(webRoot, isContinuation = true)
                        pageTracks.forEach { allWebTracks.putIfAbsent(it.videoId, it) }
                        if (allWebTracks.size == before) break
                        webCont = nextCont
                    }
                    PlaylistDetailsResult(title = webTitle.ifBlank { "YouTube Playlist" }, tracks = allWebTracks.values.toList())
                }.getOrNull()?.takeIf { it.tracks.isNotEmpty() }

                val shouldPreferWeb = preferYoutubeWeb &&
                    !bareListId.startsWith("MPRE") &&
                    !bareListId.startsWith("RDCLAK") &&
                    !bareListId.startsWith("OLAK")

                val result = if (shouldPreferWeb) {
                    fetchFromYoutubeWeb() ?: fetchFromYtMusic()
                } else {
                    fetchFromYtMusic() ?: fetchFromYoutubeWeb()
                }

                result ?: throw IllegalStateException("No playable items found in this playlist")
            }
        }

    /**
     * Resolves ANY pasted YouTube / YouTube Music playlist URL, single song/gojol URL,
     * Spotify (track/playlist/album/artist/episode/short link), Shadhin Music (song/album/playlist/podcast/audiobook),
     * Apple Music, SoundCloud, or general music webpage URL into streamable audio tracks without downloading anything.
     */
    suspend fun resolveFromSharedLink(rawInput: String): Result<MusicLinkImportResult> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanUrl = MusicUrlParser.extractFirstUrl(rawInput)
            if (cleanUrl.isBlank() || (!cleanUrl.startsWith("http://", true) && !cleanUrl.startsWith("https://", true))) {
                throw IllegalArgumentException("Paste a valid YouTube, Spotify, Shadhin Music, or Apple Music link")
            }

            // 1) YouTube / YouTube Music playlists & videos
            val listId = MusicUrlParser.extractYoutubePlaylistId(cleanUrl)
            val videoId = MusicUrlParser.extractYoutubeVideoId(cleanUrl)

            if (!listId.isNullOrBlank()) {
                val preferWeb = !cleanUrl.contains("music.youtube.com", ignoreCase = true)
                val details = getPlaylistDetails(
                    browseIdOrListId = listId,
                    seedVideoId = videoId,
                    preferYoutubeWeb = preferWeb
                ).getOrThrow()
                return@runCatching MusicLinkImportResult(
                    title = details.title,
                    subtitle = "${details.tracks.size} audio tracks ready to stream",
                    sourceUrl = cleanUrl,
                    playlistId = listId,
                    tracks = details.tracks,
                    startVideoId = videoId
                )
            }

            if (!videoId.isNullOrBlank()) {
                val radioTracks = getRadioQueue(videoId).getOrDefault(emptyList())
                val directTrack = radioTracks.firstOrNull { it.videoId == videoId }
                    ?: fetchSingleVideoTrack(videoId).getOrNull()
                    ?: MusicTrack(
                        videoId = videoId,
                        title = "YouTube Audio ($videoId)",
                        artist = "YouTube",
                        thumbnailUrl = MusicFormatUtils.upgradeThumbnailUrl("", videoId),
                        sourceLabel = "Link"
                    )
                val combined = (listOf(directTrack) + radioTracks.filterNot { it.videoId == videoId }).distinctBy { it.videoId }
                return@runCatching MusicLinkImportResult(
                    title = directTrack.title,
                    subtitle = if (combined.size > 1) "Loaded track + ${combined.size - 1} related tracks" else "Single audio track ready to stream",
                    sourceUrl = cleanUrl,
                    playlistId = null,
                    tracks = combined,
                    startVideoId = videoId
                )
            }

            // 2) Spotify (tracks, playlists, albums, artists, episodes & spotify.link short URLs)
            if (MusicUrlParser.isSpotifyUrl(cleanUrl)) {
                return@runCatching resolveSpotifyLink(cleanUrl)
            }

            // 3) Shadhin Music (Bangla songs, albums, playlists, podcasts & audiobooks)
            if (MusicUrlParser.isShadhinMusicUrl(cleanUrl)) {
                return@runCatching resolveShadhinMusicLink(cleanUrl)
            }

            // 4) Apple Music, SoundCloud, JioSaavn, or any other music webpage link
            return@runCatching resolveGenericMusicWebLink(cleanUrl)
        }
    }

    internal data class ExternalTrackSeed(
        val title: String,
        val artist: String = "",
        val durationMs: Long = 0L
    )

    internal data class SpotifyEmbedParsed(
        val entityType: String,
        val title: String,
        val subtitle: String,
        val coverUrl: String = "",
        val tracks: List<ExternalTrackSeed>
    )

    internal data class ShadhinMetaParsed(
        val title: String,
        val banglaTitle: String = "",
        val artistOrAuthor: String = "",
        val contentKind: String = "Music",
        val isPaidExclusive: Boolean = false,
        val trackSeeds: List<ExternalTrackSeed> = emptyList()
    )

    private suspend fun resolveSpotifyLink(originalUrl: String): MusicLinkImportResult {
        // Step 0: Resolve short links (spotify.link / spoti.fi) to canonical open.spotify.com URL
        var canonicalUrl = originalUrl
        var entity = MusicUrlParser.extractSpotifyEntity(canonicalUrl)
        if (entity == null) {
            runCatching {
                val (finalUrl, _) = httpGetWithFinalUrl(
                    startUrl = originalUrl,
                    headers = mapOf("User-Agent" to LINK_PREVIEW_USER_AGENT),
                    maxBytes = 16 * 1024
                )
                canonicalUrl = finalUrl
                entity = MusicUrlParser.extractSpotifyEntity(finalUrl)
            }
        }

        // Step 1: Official Spotify Embed endpoint — preserves EVERY track (no 25-cap, Track #1 guaranteed at index 0!)
        val parsedEmbed = entity?.let { (kind, id) ->
            runCatching {
                val (_, embedHtml) = httpGetWithFinalUrl(
                    startUrl = "https://open.spotify.com/embed/$kind/$id",
                    headers = mapOf("User-Agent" to WEB_USER_AGENT, "Accept-Language" to "en-US,en;q=0.9"),
                    maxBytes = 768 * 1024
                )
                parseSpotifyEmbedNextData(embedHtml)
            }.getOrNull()
        }

        if (parsedEmbed != null) {
            if (parsedEmbed.tracks.isNotEmpty()) {
                val allTracks = buildExternalPlaylistTracksZeroDrop(
                    seeds = parsedEmbed.tracks,
                    fallbackCoverUrl = parsedEmbed.coverUrl,
                    sourceTag = "Spotify",
                    eagerMatchCount = minOf(8, parsedEmbed.tracks.size)
                )
                val label = parsedEmbed.entityType.replaceFirstChar { it.uppercase() }.ifBlank { "Playlist" }
                return MusicLinkImportResult(
                    title = parsedEmbed.title.ifBlank { "Spotify $label" },
                    subtitle = "Spotify $label • ${allTracks.size} tracks ready in exact serial order",
                    sourceUrl = originalUrl,
                    playlistId = entity?.let { "spotify_${it.first}_${it.second}" },
                    tracks = allTracks,
                    startVideoId = allTracks.first().videoId
                )
            }

            // Single track / episode / show from Spotify Embed
            val seed = ExternalTrackSeed(title = parsedEmbed.title, artist = parsedEmbed.subtitle)
            val matchedLead = matchSingleExternalTrack(seed)
            if (matchedLead != null) {
                val exactLead = matchedLead.copy(
                    title = parsedEmbed.title.ifBlank { matchedLead.title },
                    artist = parsedEmbed.subtitle.ifBlank { matchedLead.artist },
                    thumbnailUrl = matchedLead.thumbnailUrl.ifBlank { parsedEmbed.coverUrl },
                    sourceLabel = "Spotify"
                )
                return MusicLinkImportResult(
                    title = exactLead.title,
                    subtitle = "Spotify • Exact audio track ready to stream",
                    sourceUrl = originalUrl,
                    playlistId = entity?.let { "spotify_${it.first}_${it.second}" },
                    tracks = listOf(exactLead),
                    startVideoId = exactLead.videoId
                )
            }
        }

        // Step 2: Spotify oEmbed API (works cleanly even when embed page has no trackList)
        val cleanOembedTarget = entity?.let { (kind, id) -> "https://open.spotify.com/$kind/$id" } ?: canonicalUrl
        var titleCandidate = ""
        var descCandidate = ""
        runCatching {
            val encoded = URLEncoder.encode(cleanOembedTarget, "UTF-8")
            val (_, rawOembed) = httpGetWithFinalUrl(
                startUrl = "https://open.spotify.com/oembed?url=$encoded",
                headers = mapOf("User-Agent" to WEB_USER_AGENT),
                maxBytes = 32 * 1024
            )
            val obj = JSONObject(rawOembed)
            titleCandidate = decodeHtmlEntities(obj.optString("title").trim())
        }

        // Step 3: Link-preview crawler UA on open.spotify.com (returns real og:title + og:description!)
        runCatching {
            val (_, previewHtml) = httpGetWithFinalUrl(
                startUrl = canonicalUrl,
                headers = mapOf("User-Agent" to LINK_PREVIEW_USER_AGENT, "Accept-Language" to "en-US,en;q=0.9"),
                maxBytes = 96 * 1024
            )
            val ogTitle = extractHtmlMetaContent(previewHtml, "og:title")
                .ifBlank { extractHtmlMetaContent(previewHtml, "twitter:title") }
            val ogDesc = extractHtmlMetaContent(previewHtml, "og:description")
                .ifBlank { extractHtmlMetaContent(previewHtml, "description") }
            if (titleCandidate.isBlank() && ogTitle.isNotBlank() && !isGenericSpotifyPlaceholder(ogTitle)) {
                titleCandidate = ogTitle
            }
            if (ogDesc.isNotBlank() && !isGenericSpotifyPlaceholder(ogDesc)) {
                descCandidate = ogDesc
            }
        }

        val cleanTitle = titleCandidate
            .replace(Regex("""\s*[|\-–—]\s*Spotify.*$""", RegexOption.IGNORE_CASE), "")
            .trim()
        val artistHint = descCandidate
            .replace(Regex("""Listen to .+ on Spotify\.?""", RegexOption.IGNORE_CASE), "")
            .substringBefore("·")
            .substringBefore("•")
            .substringBefore("Cover -")
            .replace("and more", "", ignoreCase = true)
            .trim()

        if (cleanTitle.isBlank() || isGenericSpotifyPlaceholder(cleanTitle)) {
            throw IllegalStateException(
                "This Spotify playlist or link is private or account-only. Make the playlist Public in Spotify or share a public song, album, or playlist link."
            )
        }

        val searchQuery = listOf(cleanTitle, artistHint.take(45)).filter { it.isNotBlank() }.joinToString(" ").take(90)
        val found = searchCombined(searchQuery, MusicSearchFilter.ALL).getOrNull()
            ?: searchCombined(cleanTitle, MusicSearchFilter.ALL).getOrThrow()

        var tracks = found.tracks
        if (entity?.first == "playlist" && found.playlists.isNotEmpty()) {
            val plTracks = getPlaylistDetails(found.playlists.first().browseId).getOrNull()?.tracks.orEmpty()
            if (plTracks.size > tracks.size) {
                tracks = plTracks
            }
        }
        if (tracks.isEmpty()) {
            throw IllegalStateException("No matching playable audio found for \"$cleanTitle\"")
        }

        return MusicLinkImportResult(
            title = cleanTitle,
            subtitle = "Spotify • ${tracks.size} playable audio tracks matched",
            sourceUrl = originalUrl,
            playlistId = entity?.let { "spotify_${it.first}_${it.second}" },
            tracks = tracks,
            startVideoId = tracks.first().videoId
        )
    }

    private suspend fun resolveShadhinMusicLink(originalUrl: String): MusicLinkImportResult {
        val (finalUrl, html) = httpGetWithFinalUrl(
            startUrl = originalUrl,
            headers = mapOf("User-Agent" to WEB_USER_AGENT, "Accept-Language" to "en-US,en;q=0.9,bn;q=0.8"),
            maxBytes = 3 * 1024 * 1024
        )
        val meta = parseShadhinHtmlMetadata(finalUrl, html)
            ?: throw IllegalStateException("Could not read song or audiobook details from this Shadhin Music link")

        // If Shadhin page exposes multiple distinct public song titles (album/playlist), keep ALL of them in exact order
        if (meta.trackSeeds.size >= 2 && meta.contentKind != "Audiobook") {
            val allTracks = buildExternalPlaylistTracksZeroDrop(
                seeds = meta.trackSeeds,
                fallbackCoverUrl = "",
                sourceTag = "Shadhin",
                eagerMatchCount = minOf(8, meta.trackSeeds.size)
            )
            return MusicLinkImportResult(
                title = meta.title,
                subtitle = "Shadhin Music (${meta.contentKind}) • ${allTracks.size} tracks in serial order",
                sourceUrl = originalUrl,
                playlistId = null,
                tracks = allTracks,
                startVideoId = allTracks.first().videoId
            )
        }

        // Build targeted Bengali + English search queries
        val queries = LinkedHashSet<String>()
        val mainQuery = listOf(meta.title, meta.artistOrAuthor).filter { it.isNotBlank() }.joinToString(" ").trim()
        if (mainQuery.isNotBlank()) queries.add(mainQuery)
        if (meta.banglaTitle.isNotBlank()) {
            queries.add(listOf(meta.banglaTitle, meta.artistOrAuthor).filter { it.isNotBlank() }.joinToString(" ").trim())
            queries.add(meta.banglaTitle)
        }
        if (meta.contentKind.equals("Audiobook", ignoreCase = true) && mainQuery.isNotBlank()) {
            queries.add("$mainQuery audio book")
        }
        if (meta.title.isNotBlank()) queries.add(meta.title)

        val merged = LinkedHashMap<String, MusicTrack>()
        coroutineScope {
            val jobs = queries.take(3).map { q ->
                async {
                    val yt = searchCombined(q, MusicSearchFilter.ALL).getOrNull()?.tracks.orEmpty()
                    val web = if (yt.size < 4) searchYoutubeWeb(q).getOrNull()?.tracks.orEmpty() else emptyList()
                    yt + web
                }
            }
            jobs.awaitAll().flatten().forEach { tr ->
                merged.putIfAbsent(tr.videoId, tr)
            }
        }

        // STRICT RELEVANCE FILTER: never dump unrelated random songs/gojol for Shadhin-exclusive titles!
        val expectedTitles = listOf(meta.title, meta.banglaTitle).filter { it.isNotBlank() }
        val relevantTracks = merged.values.filter { candidate ->
            isTrackRelevantToQuery(
                candidate = candidate,
                expectedTitles = expectedTitles,
                expectedArtist = meta.artistOrAuthor
            )
        }

        if (relevantTracks.isEmpty()) {
            val displayLabel = if (meta.banglaTitle.isNotBlank()) "${meta.title} (${meta.banglaTitle})" else meta.title
            if (meta.isPaidExclusive || meta.contentKind.equals("Audiobook", ignoreCase = true)) {
                throw IllegalStateException(
                    "\"$displayLabel\" is a Shadhin Music exclusive/paid ${meta.contentKind.lowercase()} and is not publicly available on YouTube. Please listen to Shadhin-exclusive paid content inside the Shadhin Music app."
                )
            }
            throw IllegalStateException(
                "No matching public audio found for \"$displayLabel\" on YouTube. Try a song or playlist that is publicly available."
            )
        }

        val displayTitle = if (meta.artistOrAuthor.isNotBlank() && !meta.title.contains(meta.artistOrAuthor, true)) {
            "${meta.title} • ${meta.artistOrAuthor}"
        } else meta.title

        return MusicLinkImportResult(
            title = displayTitle,
            subtitle = "Shadhin Music (${meta.contentKind}) • ${relevantTracks.size} matched audio tracks",
            sourceUrl = originalUrl,
            playlistId = null,
            tracks = relevantTracks,
            startVideoId = relevantTracks.first().videoId
        )
    }

    private suspend fun resolveGenericMusicWebLink(originalUrl: String): MusicLinkImportResult {
        val previewHtml = runCatching {
            httpGetWithFinalUrl(
                startUrl = originalUrl,
                headers = mapOf("User-Agent" to LINK_PREVIEW_USER_AGENT, "Accept-Language" to "en-US,en;q=0.9"),
                maxBytes = 128 * 1024
            ).second
        }.getOrElse {
            httpGetWithFinalUrl(
                startUrl = originalUrl,
                headers = mapOf("User-Agent" to WEB_USER_AGENT, "Accept-Language" to "en-US,en;q=0.9"),
                maxBytes = 128 * 1024
            ).second
        }

        val rawTitle = extractHtmlMetaContent(previewHtml, "og:title")
            .ifBlank { extractHtmlMetaContent(previewHtml, "twitter:title") }
            .ifBlank { extractHtmlTitleTag(previewHtml) }
        val rawDesc = extractHtmlMetaContent(previewHtml, "og:description")
            .ifBlank { extractHtmlMetaContent(previewHtml, "description") }

        val cleanTitle = rawTitle
            .replace(Regex("""\s*[|\-–—]\s*(?:Apple Music|SoundCloud|JioSaavn|Gaana|Wynk|Deezer|TIDAL|Shadhin Music|Amazon Music).*$""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\s+on\s+(?:Apple Music|Spotify|SoundCloud|Shadhin Music).*$""", RegexOption.IGNORE_CASE), "")
            .trim()
        val hint = rawDesc
            .replace(Regex("""Listen to .+ on (?:Apple Music|Spotify|SoundCloud|Shadhin Music)\.?""", RegexOption.IGNORE_CASE), "")
            .substringBefore("·")
            .substringBefore("•")
            .trim()
            .take(50)

        val searchPhrase = buildString {
            append(cleanTitle)
            if (hint.isNotBlank() && !cleanTitle.contains(hint, ignoreCase = true)) {
                if (isNotEmpty()) append(' ')
                append(hint)
            }
        }.trim().take(95)

        if (searchPhrase.isBlank()) {
            throw IllegalStateException("Could not read title from this music link")
        }

        val found = searchCombined(searchPhrase, MusicSearchFilter.ALL).getOrNull()
            ?.takeIf { it.tracks.isNotEmpty() }
            ?: searchCombined(cleanTitle, MusicSearchFilter.ALL).getOrThrow()

        if (found.tracks.isEmpty()) {
            throw IllegalStateException("No matching playable audio found for \"$cleanTitle\"")
        }

        return MusicLinkImportResult(
            title = cleanTitle.ifBlank { searchPhrase },
            subtitle = "Matched ${found.tracks.size} playable audio tracks",
            sourceUrl = originalUrl,
            playlistId = null,
            tracks = found.tracks,
            startVideoId = found.tracks.first().videoId
        )
    }

    /**
     * Preserves 100% of external playlist/album tracks in EXACT 1:1 serial order (ZERO dropped tracks,
     * Track #1 guaranteed at index 0!). Eagerly pre-resolves the first [eagerMatchCount] tracks for
     * instant playback, while keeping all remaining tracks (e.g. 9..100) as instant-loading pending
     * tracks that resolve automatically on play or warm-resolve ahead of Next.
     */
    private suspend fun buildExternalPlaylistTracksZeroDrop(
        seeds: List<ExternalTrackSeed>,
        fallbackCoverUrl: String,
        sourceTag: String,
        eagerMatchCount: Int = 8
    ): List<MusicTrack> = coroutineScope {
        val eagerSize = eagerMatchCount.coerceIn(0, seeds.size)
        val semaphore = Semaphore(4)
        val eagerMatched = (0 until eagerSize).map { idx ->
            async {
                semaphore.withPermit {
                    idx to matchSingleExternalTrack(seeds[idx])
                }
            }
        }.awaitAll().toMap()

        val usedVideoIds = HashSet<String>()
        val result = ArrayList<MusicTrack>(seeds.size)
        seeds.forEachIndexed { idx, seed ->
            val primaryArtist = seed.artist.split(",", "•", "·").firstOrNull().orEmpty().trim()
            val query = listOf(seed.title, primaryArtist).filter { it.isNotBlank() }.joinToString(" ").trim()
            val durText = if (seed.durationMs > 0L) MusicFormatUtils.formatMs(seed.durationMs) else ""
            val pendingId = "pending:${sourceTag.lowercase()}_${idx}_${(seed.title + seed.artist).hashCode().toUInt()}"

            val matched = eagerMatched[idx]
            if (matched != null && usedVideoIds.add(matched.videoId)) {
                result.add(
                    matched.copy(
                        title = seed.title.ifBlank { matched.title },
                        artist = seed.artist.ifBlank { matched.artist },
                        durationMs = if (seed.durationMs > 0L) seed.durationMs else matched.durationMs,
                        durationText = durText.ifBlank { matched.durationText },
                        thumbnailUrl = matched.thumbnailUrl.ifBlank { fallbackCoverUrl },
                        sourceLabel = sourceTag,
                        resolveQuery = query
                    )
                )
            } else {
                // Keep exact slot (NEVER drop Track #1 or any track!) — resolves transparently when played or warmed
                result.add(
                    MusicTrack(
                        videoId = pendingId,
                        title = seed.title,
                        artist = seed.artist.ifBlank { sourceTag },
                        durationText = durText,
                        durationMs = seed.durationMs,
                        thumbnailUrl = fallbackCoverUrl,
                        sourceLabel = sourceTag,
                        resolveQuery = query
                    )
                )
            }
        }
        result
    }

    /**
     * 4-tier accurate single-track matcher (YT Music SONGS -> YT Music ALL -> YT Web -> stripped title YT Web)
     * so Track #1 and tracks with brackets/remaster tags never fail to match.
     */
    private suspend fun matchSingleExternalTrack(seed: ExternalTrackSeed): MusicTrack? {
        val primaryArtist = seed.artist.split(",", "•", "·").firstOrNull().orEmpty().trim()
        val fullQuery = listOf(seed.title, primaryArtist).filter { it.isNotBlank() }.joinToString(" ").trim()
        if (fullQuery.isBlank()) return null

        val strippedTitle = seed.title
            .replace(Regex("""\s*[\(\[](?:feat\.?|ft\.?|from|remaster|deluxe|version|bonus|explicit|radio)[^\)\]]*[\)\]]""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\s*-\s*(?:From|Remaster|Single|Radio|Live).*$""", RegexOption.IGNORE_CASE), "")
            .trim()
        val cleanQuery = listOf(strippedTitle.ifBlank { seed.title }, primaryArtist)
            .filter { it.isNotBlank() }
            .joinToString(" ")
            .trim()

        return search(fullQuery, MusicSearchFilter.SONGS).getOrNull()?.tracks?.firstOrNull()
            ?: search(fullQuery, MusicSearchFilter.ALL).getOrNull()?.tracks?.firstOrNull()
            ?: searchYoutubeWeb(fullQuery).getOrNull()?.tracks?.firstOrNull()
            ?: if (cleanQuery != fullQuery) {
                search(cleanQuery, MusicSearchFilter.ALL).getOrNull()?.tracks?.firstOrNull()
                    ?: searchYoutubeWeb(cleanQuery).getOrNull()?.tracks?.firstOrNull()
            } else null
            ?: if (strippedTitle.isNotBlank() && strippedTitle != fullQuery) {
                searchYoutubeWeb(strippedTitle).getOrNull()?.tracks?.firstOrNull()
            } else null
    }

    /**
     * Resolves a lazy-loaded external track (`pending:...`) into a real 11-character YouTube videoId.
     */
    suspend fun resolvePlayableTrack(track: MusicTrack): MusicTrack = withContext(Dispatchers.IO) {
        if (!track.isPendingResolve) return@withContext track
        pendingTrackCache[track.videoId]?.let { return@withContext it }

        val seed = ExternalTrackSeed(
            title = track.title,
            artist = track.artist,
            durationMs = track.durationMs
        )
        val fallbackMatch = if (track.resolveQuery.isNotBlank()) {
            searchCombined(track.resolveQuery, MusicSearchFilter.ALL).getOrNull()?.tracks?.firstOrNull()
        } else null
        val matched = matchSingleExternalTrack(seed)
            ?: fallbackMatch
            ?: throw IllegalStateException("Could not find playable audio stream for \"${track.title}\"")

        val upgraded = matched.copy(
            title = track.title.ifBlank { matched.title },
            artist = track.artist.ifBlank { matched.artist },
            durationMs = if (track.durationMs > 0L) track.durationMs else matched.durationMs,
            durationText = track.durationText.ifBlank { matched.durationText },
            thumbnailUrl = matched.thumbnailUrl.ifBlank { track.thumbnailUrl },
            sourceLabel = track.sourceLabel,
            resolveQuery = track.resolveQuery
        )
        pendingTrackCache[track.videoId] = upgraded
        upgraded
    }

    suspend fun resolveAudioStreamForTrack(
        context: Context,
        track: MusicTrack,
        qualityPref: MusicQualityPref = MusicQualityPref.AUTO_HIGH,
        forceRefresh: Boolean = false
    ): Result<Pair<MusicTrack, StreamResolution>> = withContext(Dispatchers.IO) {
        runCatching {
            val readyTrack = resolvePlayableTrack(track)
            val resolution = resolveAudioStream(
                context = context,
                videoId = readyTrack.videoId,
                qualityPref = qualityPref,
                forceRefresh = forceRefresh
            ).getOrThrow()
            readyTrack to resolution
        }
    }

    private val RELEVANCE_STOP_WORDS = setOf(
        "the", "and", "for", "with", "from", "feat", "official", "video", "audio", "song",
        "songs", "music", "full", "part", "book", "audiobook", "story", "episode", "bangla",
        "bengali", "new", "by", "of", "in", "to", "a", "an", "on", "at", "hd", "4k", "mv",
        "পর্ব", "গান", "গল্প", "অডিও", "বুক", "বাংলা", "নতুন", "ফুল", "সকল", "সিজন"
    )

    internal fun tokenizeTitleWords(text: String): List<String> =
        Regex("""[\p{L}\p{N}]+""")
            .findAll(text.lowercase(Locale.ROOT))
            .map { it.value }
            .filter { it.length >= 2 && it !in RELEVANCE_STOP_WORDS }
            .distinct()
            .toList()

    /**
     * Strict relevance checker preventing unrelated random YouTube results from masquerading
     * as a Shadhin Music song/audiobook that does not exist publicly on YouTube.
     */
    internal fun isTrackRelevantToQuery(
        candidate: MusicTrack,
        expectedTitles: List<String>,
        expectedArtist: String
    ): Boolean {
        val candTitleLower = candidate.title.lowercase(Locale.ROOT)
        val candAllLower = "${candidate.title} ${candidate.artist}".lowercase(Locale.ROOT)
        val candTitleTokens = tokenizeTitleWords(candidate.title).toSet()
        val candAllTokens = tokenizeTitleWords(candAllLower).toSet()

        for (rawExpected in expectedTitles) {
            val cleanExpected = rawExpected.trim().lowercase(Locale.ROOT)
            if (cleanExpected.length >= 4 && cleanExpected in candTitleLower) {
                return true
            }
            val expTokens = tokenizeTitleWords(cleanExpected)
            if (expTokens.isEmpty()) continue
            val matchedInTitle = expTokens.count { t ->
                t in candTitleTokens || candTitleLower.contains(t)
            }
            val matchedInAll = expTokens.count { t ->
                t in candAllTokens || candAllLower.contains(t)
            }
            val ratioTitle = matchedInTitle.toDouble() / expTokens.size.toDouble()
            val ratioAll = matchedInAll.toDouble() / expTokens.size.toDouble()
            val enoughTitle = when (expTokens.size) {
                1 -> matchedInTitle == 1
                2 -> matchedInTitle == 2 || (matchedInTitle == 1 && expectedArtist.isNotBlank() && tokenizeTitleWords(expectedArtist).any { it in candAllTokens })
                else -> matchedInTitle >= 2 && ratioTitle >= 0.55
            }
            if (enoughTitle || (expTokens.size >= 2 && matchedInAll == expTokens.size && ratioAll >= 1.0)) {
                return true
            }
        }
        return false
    }

    private fun extractContinuationToken(root: JSONObject): String? {
        var found: String? = null
        fun walk(node: Any?) {
            if (found != null) return
            when (node) {
                is JSONObject -> {
                    node.optJSONObject("continuationCommand")?.optString("token")?.trim()?.takeIf { it.isNotBlank() }?.let {
                        found = it
                        return
                    }
                    node.optJSONObject("nextContinuationData")?.optString("continuation")?.trim()?.takeIf { it.isNotBlank() }?.let {
                        found = it
                        return
                    }
                    val keys = node.keys()
                    while (keys.hasNext() && found == null) {
                        walk(node.opt(keys.next()))
                    }
                }
                is JSONArray -> {
                    for (i in 0 until node.length()) {
                        if (found != null) break
                        walk(node.opt(i))
                    }
                }
            }
        }
        walk(root)
        return found
    }

    private fun isGenericSpotifyPlaceholder(text: String): Boolean {
        val lower = text.trim().lowercase()
        return lower.isBlank() ||
            lower == "spotify" ||
            lower.startsWith("spotify – web player") ||
            lower.startsWith("spotify - web player") ||
            lower.startsWith("page not found") ||
            lower.contains("music for everyone")
    }

    internal fun parseSpotifyEmbedNextData(html: String): SpotifyEmbedParsed? {
        val m = Regex("""<script[^>]+id=["']__NEXT_DATA__["'][^>]*>(.*?)</script>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            .find(html) ?: return null
        val root = runCatching { JSONObject(m.groupValues[1]) }.getOrNull() ?: return null
        val entity = root.optJSONObject("props")
            ?.optJSONObject("pageProps")
            ?.optJSONObject("state")
            ?.optJSONObject("data")
            ?.optJSONObject("entity") ?: return null

        val entityType = entity.optString("type").trim()
        val name = cleanSpotifyText(entity.optString("name"))
        if (name.isBlank()) return null

        val coverUrl = entity.optJSONObject("coverArt")
            ?.optJSONArray("sources")
            ?.optJSONObject(0)
            ?.optString("url")
            ?.trim()
            .orEmpty()
            .ifBlank {
                entity.optJSONObject("visualIdentity")
                    ?.optJSONArray("image")
                    ?.optJSONObject(0)
                    ?.optString("url")
                    ?.trim()
                    .orEmpty()
            }

        val artistNames = ArrayList<String>()
        val artistsArr = entity.optJSONArray("artists")
        if (artistsArr != null) {
            for (i in 0 until artistsArr.length()) {
                val aName = cleanSpotifyText(artistsArr.optJSONObject(i)?.optString("name").orEmpty())
                if (aName.isNotBlank()) artistNames.add(aName)
            }
        }
        val subtitle = artistNames.joinToString(", ")
            .ifBlank { cleanSpotifyText(entity.optString("subtitle")) }

        val seeds = ArrayList<ExternalTrackSeed>()
        val trackList = entity.optJSONArray("trackList")
        if (trackList != null) {
            for (i in 0 until trackList.length()) {
                val item = trackList.optJSONObject(i) ?: continue
                val tTitle = cleanSpotifyText(item.optString("title"))
                val tArtist = cleanSpotifyText(item.optString("subtitle"))
                val dur = item.optLong("duration", 0L)
                if (tTitle.isNotBlank()) {
                    seeds.add(ExternalTrackSeed(title = tTitle, artist = tArtist, durationMs = dur))
                }
            }
        }
        return SpotifyEmbedParsed(
            entityType = entityType,
            title = name,
            subtitle = subtitle,
            coverUrl = coverUrl,
            tracks = seeds
        )
    }

    internal fun parseShadhinHtmlMetadata(url: String, html: String): ShadhinMetaParsed? {
        val ogTitle = extractHtmlMetaContent(html, "og:title")
            .ifBlank { extractHtmlTitleTag(html) }
        val ogDesc = extractHtmlMetaContent(html, "og:description")
            .ifBlank { extractHtmlMetaContent(html, "description") }

        val lowerUrl = url.lowercase()
        val kind = when {
            "/details/bk/" in lowerUrl || "type=aud" in lowerUrl || ogTitle.startsWith("Book :", true) -> "Audiobook"
            "/details/pd/" in lowerUrl || "podcast" in lowerUrl -> "Podcast"
            "/details/p/" in lowerUrl -> "Playlist"
            "/details/r/" in lowerUrl -> "Album"
            "/details/a/" in lowerUrl -> "Artist"
            else -> "Song"
        }

        // Check for Shadhin's placeholder/not-found titles
        val lowerTitle = ogTitle.lowercase()
        if (ogTitle.isBlank() ||
            "undefined by undefined" in lowerTitle ||
            "not found" in lowerTitle ||
            lowerTitle.startsWith("discover curated playlists")
        ) {
            return null
        }

        var cleanTitle = ogTitle
            .replace(Regex("""\s*[|\-–—]\s*Shadhin Music.*$""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\s*-\s*Listen Online.*$""", RegexOption.IGNORE_CASE), "")
            .trim()
        var artistOrAuthor = ""

        // Pattern 1: "Book : Mayabi Jochnar Bosonte | Author : Mostaque Ahamed"
        val bookMatch = Regex("""Book\s*:\s*(.+?)\s*\|\s*Author\s*:\s*(.+)$""", RegexOption.IGNORE_CASE).find(cleanTitle)
        if (bookMatch != null) {
            cleanTitle = bookMatch.groupValues[1].trim()
            artistOrAuthor = bookMatch.groupValues[2].trim()
        } else {
            // Pattern 2: "<Title> by <Artist>"
            val byMatch = Regex("""^(.+?)\s+by\s+(.+)$""", RegexOption.IGNORE_CASE).find(cleanTitle)
            if (byMatch != null) {
                cleanTitle = byMatch.groupValues[1].trim()
                artistOrAuthor = byMatch.groupValues[2].trim()
            } else {
                cleanTitle = cleanTitle
                    .replace(Regex("""^(?:Song|Book|Album|Playlist|Podcast|Artist)\s*:\s*""", RegexOption.IGNORE_CASE), "")
                    .trim()
            }
        }

        if (artistOrAuthor.isBlank() && ogDesc.isNotBlank()) {
            val descBy = Regex("""by\s+([^,.\n|]+)""", RegexOption.IGNORE_CASE).find(ogDesc)
            if (descBy != null) {
                val extracted = descBy.groupValues[1]
                    .replace(Regex("""\s+on\s+Shadhin.*$""", RegexOption.IGNORE_CASE), "")
                    .trim()
                if (!extracted.equals("undefined", ignoreCase = true) && extracted.length in 2..60) {
                    artistOrAuthor = extracted
                }
            }
        }

        // Extract Bengali title from Next.js SSR metadata, skipping episode suffixes like "পর্ব ০১"
        val unesc = html.replace("\\\"", "\"")
        val titleBn = Regex(""""titleBn"\s*:\s*"([^"]{2,100})"""").findAll(unesc)
            .map { decodeHtmlEntities(it.groupValues[1]).trim() }
            .firstOrNull { cand ->
                cand.isNotBlank() &&
                    !cand.contains("পর্ব") &&
                    !cand.equals("null", true) &&
                    !cand.equals("undefined", true)
            }
            .orEmpty()

        val paidTrue = Regex(""""isPaid"\s*:\s*true""").findAll(unesc).count()
        val paidFalse = Regex(""""isPaid"\s*:\s*false""").findAll(unesc).count()
        val isPaidExclusive = paidTrue > 0 && paidTrue >= paidFalse

        // Extract public track names for multi-song playlists/albums if present
        val trackSeeds = ArrayList<ExternalTrackSeed>()
        if (kind == "Playlist" || kind == "Album") {
            val seen = HashSet<String>()
            val songRegex = Regex(""""(?:titleEn|contentName|title)"\s*:\s*"([^"]{2,90})"[^\}]{0,240}"(?:artistName|artists)"\s*:\s*"([^"]{1,80})"""")
            songRegex.findAll(unesc).forEach { m ->
                val t = decodeHtmlEntities(m.groupValues[1]).trim()
                val a = decodeHtmlEntities(m.groupValues[2]).trim()
                if (t.isNotBlank() && !t.equals(cleanTitle, true) && seen.add(t.lowercase())) {
                    trackSeeds.add(ExternalTrackSeed(title = t, artist = a))
                }
            }
        }

        if (cleanTitle.isBlank() || cleanTitle.equals("undefined", true)) return null
        return ShadhinMetaParsed(
            title = cleanTitle,
            banglaTitle = titleBn,
            artistOrAuthor = artistOrAuthor.takeUnless { it.equals("undefined", true) }.orEmpty(),
            contentKind = kind,
            isPaidExclusive = isPaidExclusive,
            trackSeeds = trackSeeds
        )
    }

    internal fun extractHtmlMetaContent(html: String, propertyOrName: String): String {
        val escaped = Regex.escape(propertyOrName)
        val p1 = Regex(
            """<meta[^>]+(?:property|name)=["']$escaped["'][^>]+content=["']([^"']+)["']""",
            RegexOption.IGNORE_CASE
        ).find(html)?.groupValues?.getOrNull(1)
        if (!p1.isNullOrBlank()) return decodeHtmlEntities(p1.trim())

        val p2 = Regex(
            """<meta[^>]+content=["']([^"']+)["'][^>]+(?:property|name)=["']$escaped["']""",
            RegexOption.IGNORE_CASE
        ).find(html)?.groupValues?.getOrNull(1)
        if (!p2.isNullOrBlank()) return decodeHtmlEntities(p2.trim())
        return ""
    }

    internal fun extractHtmlTitleTag(html: String): String {
        val raw = Regex("""<title[^>]*>(.*?)</title>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            .find(html)?.groupValues?.getOrNull(1).orEmpty()
        return decodeHtmlEntities(raw.replace(Regex("\\s+"), " ").trim())
    }

    internal fun decodeHtmlEntities(raw: String): String {
        if (raw.isEmpty()) return ""
        var s = raw
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&apos;", "'")
            .replace("&#x27;", "'")
            .replace("&#39;", "'")
            .replace("&#8217;", "'")
            .replace("&#8216;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&nbsp;", " ")
            .replace("&ndash;", "-")
            .replace("&mdash;", "-")
            .replace('\u00A0', ' ')
        s = Regex("""&#x([0-9a-fA-F]+);""").replace(s) { m ->
            m.groupValues[1].toIntOrNull(16)?.toChar()?.toString() ?: m.value
        }
        s = Regex("""&#(\d+);""").replace(s) { m ->
            m.groupValues[1].toIntOrNull()?.toChar()?.toString() ?: m.value
        }
        return s.replace(Regex("\\s+"), " ").trim()
    }

    private fun cleanSpotifyText(raw: String): String =
        decodeHtmlEntities(raw).replace('\u00A0', ' ').trim()

    private suspend fun fetchSingleVideoTrack(videoId: String): Result<MusicTrack> = runCatching {
        val vd = getVisitorData()
        val payload = JSONObject()
            .put(
                "context",
                JSONObject().put(
                    "client",
                    JSONObject()
                        .put("clientName", "VISIONOS")
                        .put("clientVersion", VISIONOS_104_VERSION)
                        .put("deviceMake", "Apple")
                        .put("deviceModel", "RealityDevice17,1")
                        .put("osName", "visionOS")
                        .put("osVersion", "26.6.0")
                        .put("visitorData", vd)
                        .put("hl", "en")
                        .put("gl", "US")
                )
            )
            .put("videoId", videoId)
            .put("contentCheckOk", true)
            .put("racyCheckOk", true)
        val raw = httpPostJson(
            url = "https://youtubei.googleapis.com/youtubei/v1/player?prettyPrint=false",
            body = payload.toString(),
            headers = mapOf(
                "User-Agent" to VISIONOS_104_UA,
                "X-YouTube-Client-Name" to "101",
                "X-YouTube-Client-Version" to VISIONOS_104_VERSION,
                "X-Goog-Visitor-Id" to vd
            )
        )
        val details = JSONObject(raw).optJSONObject("videoDetails") ?: throw IllegalStateException("Missing videoDetails")
        val title = details.optString("title").ifBlank { "YouTube Audio" }
        val author = details.optString("author").ifBlank { "YouTube" }
        val durMs = (details.optString("lengthSeconds").toLongOrNull() ?: 0L) * 1000L
        MusicTrack(
            videoId = videoId,
            title = title,
            artist = author,
            durationText = if (durMs > 0L) MusicFormatUtils.formatMs(durMs) else "",
            durationMs = durMs,
            thumbnailUrl = MusicFormatUtils.upgradeThumbnailUrl("", videoId),
            sourceLabel = "YouTube Link"
        )
    }

    suspend fun getRadioQueue(videoId: String): Result<List<MusicTrack>> = withContext(Dispatchers.IO) {
        runCatching {
            val body = JSONObject()
                .put("context", webRemixContext())
                .put("videoId", videoId)
                .put("playlistId", "RDAMVM$videoId")
                .put("isAudioOnly", true)
            val raw = httpPostJson(
                url = "https://music.youtube.com/youtubei/v1/next?prettyPrint=false",
                body = body.toString(),
                headers = webRemixHeaders()
            )
            parseNextRadioResponse(raw)
        }
    }

    suspend fun fetchLyrics(title: String, artist: String, durationMs: Long): LyricsPayload? =
        withContext(Dispatchers.IO) {
            runCatching {
                val cleanedTitle = title
                    .replace(Regex("""\s*[\(\[](?:official|music|video|audio|lyrics?|hd|4k|full|mv|feat\.?|ft\.?)[^\)\]]*[\)\]]""", RegexOption.IGNORE_CASE), "")
                    .trim()
                val cleanedArtist = artist.split(",", "&", "•", "|").firstOrNull().orEmpty().trim()
                val query = listOf(cleanedTitle, cleanedArtist).filter { it.isNotBlank() }.joinToString(" ")
                if (query.isBlank()) return@runCatching null

                val url = "https://lrclib.net/api/search?q=${URLEncoder.encode(query, "UTF-8")}"
                val raw = httpGet(url, mapOf("User-Agent" to "DynamicIslandMusic/1.0"))
                val arr = JSONArray(raw)
                if (arr.length() == 0) return@runCatching null

                val targetSec = (durationMs / 1000L).toDouble()
                var bestObj: JSONObject? = null
                var bestScore = Double.NEGATIVE_INFINITY
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val synced = obj.optString("syncedLyrics").trim()
                    val plain = obj.optString("plainLyrics").trim()
                    if (synced.isEmpty() && plain.isEmpty()) continue
                    var score = if (synced.isNotEmpty()) 100.0 else 40.0
                    if (targetSec > 5.0) {
                        val dur = obj.optDouble("duration", -1.0)
                        if (dur > 0.0) {
                            val diff = kotlin.math.abs(dur - targetSec)
                            score -= diff * 0.8
                        }
                    }
                    if (score > bestScore) {
                        bestScore = score
                        bestObj = obj
                    }
                }
                val chosen = bestObj ?: return@runCatching null
                val syncedRaw = chosen.optString("syncedLyrics").trim()
                val plainRaw = chosen.optString("plainLyrics").trim()
                val lines = MusicFormatUtils.parseLrcLyrics(syncedRaw)
                LyricsPayload(
                    synced = lines,
                    plain = plainRaw.ifBlank { lines.joinToString("\n") { it.text } },
                    source = "LRCLIB"
                )
            }.getOrNull()
        }

    /**
     * Resolves a verified, range-seekable direct audio stream URL for [videoId].
     */
    suspend fun resolveAudioStream(
        context: Context,
        videoId: String,
        qualityPref: MusicQualityPref = MusicQualityPref.AUTO_HIGH,
        forceRefresh: Boolean = false
    ): Result<StreamResolution> = withContext(Dispatchers.IO) {
        val cacheKey = "$videoId|${qualityPref.name}"
        val now = System.currentTimeMillis()
        if (!forceRefresh) {
            streamCache[cacheKey]?.takeIf { it.expiresAtMs > now + 60_000L }?.let {
                return@withContext Result.success(it)
            }
        }

        val errors = ArrayList<String>()
        val vd = getVisitorData(forceRefresh = forceRefresh)

        // Tier 1: VISIONOS (1.04 — full HTTP 200 continuous stream + HTTP 206 seeking)
        tryInnerTubeClient(
            clientLabel = "VISIONOS",
            videoId = videoId,
            qualityPref = qualityPref,
            payload = JSONObject()
                .put(
                    "context",
                    JSONObject().put(
                        "client",
                        JSONObject()
                            .put("clientName", "VISIONOS")
                            .put("clientVersion", VISIONOS_104_VERSION)
                            .put("deviceMake", "Apple")
                            .put("deviceModel", "RealityDevice17,1")
                            .put("osName", "visionOS")
                            .put("osVersion", "26.6.0")
                            .put("visitorData", vd)
                            .put("hl", "en")
                            .put("gl", "US")
                    )
                )
                .put("videoId", videoId)
                .put("contentCheckOk", true)
                .put("racyCheckOk", true),
            headers = mapOf(
                "User-Agent" to VISIONOS_104_UA,
                "X-YouTube-Client-Name" to "101",
                "X-YouTube-Client-Version" to VISIONOS_104_VERSION,
                "X-Goog-Visitor-Id" to vd
            ),
            streamUserAgent = VISIONOS_104_UA
        ).onSuccess { resolved ->
            streamCache[cacheKey] = resolved
            return@withContext Result.success(resolved)
        }.onFailure { errors.add("VISIONOS-1.04: ${it.message}") }

        // Tier 2: VISIONOS (1.02 backup)
        tryInnerTubeClient(
            clientLabel = "VISIONOS-B",
            videoId = videoId,
            qualityPref = qualityPref,
            payload = JSONObject()
                .put(
                    "context",
                    JSONObject().put(
                        "client",
                        JSONObject()
                            .put("clientName", "VISIONOS")
                            .put("clientVersion", VISIONOS_102_VERSION)
                            .put("deviceMake", "Apple")
                            .put("deviceModel", "RealityDevice14,1")
                            .put("osName", "visionOS")
                            .put("osVersion", "25.6.0")
                            .put("visitorData", vd)
                            .put("hl", "en")
                            .put("gl", "US")
                    )
                )
                .put("videoId", videoId)
                .put("contentCheckOk", true)
                .put("racyCheckOk", true),
            headers = mapOf(
                "User-Agent" to VISIONOS_102_UA,
                "X-YouTube-Client-Name" to "101",
                "X-YouTube-Client-Version" to VISIONOS_102_VERSION,
                "X-Goog-Visitor-Id" to vd
            ),
            streamUserAgent = VISIONOS_102_UA
        ).onSuccess { resolved ->
            streamCache[cacheKey] = resolved
            return@withContext Result.success(resolved)
        }.onFailure { errors.add("VISIONOS-1.02: ${it.message}") }

        // Tier 3: Embedded offline yt-dlp + QuickJS fallback
        YoutubeDlEngineHolder.resolveAudioStream(context, videoId).onSuccess { yt ->
            val resolved = StreamResolution(
                videoId = videoId,
                audioUrl = yt.url,
                mimeType = yt.mimeType,
                bitrateKbps = yt.bitrateKbps,
                userAgent = yt.userAgent,
                clientUsed = "YT-DLP",
                durationMs = yt.durationMs,
                expiresAtMs = System.currentTimeMillis() + 3L * 3600_000L
            )
            streamCache[cacheKey] = resolved
            return@withContext Result.success(resolved)
        }.onFailure { errors.add("yt-dlp: ${it.message}") }

        Result.failure(IllegalStateException("Could not load audio stream (${errors.joinToString(" | ")})"))
    }

    private fun tryInnerTubeClient(
        clientLabel: String,
        videoId: String,
        qualityPref: MusicQualityPref,
        payload: JSONObject,
        headers: Map<String, String>,
        streamUserAgent: String
    ): Result<StreamResolution> = runCatching {
        val raw = httpPostJson(
            url = "https://youtubei.googleapis.com/youtubei/v1/player?prettyPrint=false",
            body = payload.toString(),
            headers = headers
        )
        val root = JSONObject(raw)
        val status = root.optJSONObject("playabilityStatus")?.optString("status").orEmpty()
        if (status != "OK") {
            val reason = root.optJSONObject("playabilityStatus")?.optString("reason").orEmpty()
            throw IllegalStateException("$status ${reason.take(60)}".trim())
        }

        // Fast path A: Direct range-seekable adaptive audio (Opus/M4A) — verified past 1 MB CDN gate
        val directCandidate = selectBestAudioFormat(
            root = root,
            videoId = videoId,
            qualityPref = qualityPref,
            userAgent = streamUserAgent,
            clientUsed = clientLabel
        )
        if (directCandidate != null &&
            probeStreamPlayableOk(directCandidate.audioUrl, directCandidate.userAgent, directCandidate.contentLength)
        ) {
            return@runCatching directCandidate
        }

        // Fast path B: Audio-only HLS VOD playlist (itag 234 128k AAC / itag 233 48k AAC) from the
        // SAME InnerTube response! Bypassing YouTube's 1 MB progressive PO-Token 403 gate with
        // sub-second startup, HTTP 200 all the way to the last segment, and zero yt-dlp latency.
        val hlsResolution = resolveHlsAudioFromPlayerRoot(
            root = root,
            videoId = videoId,
            qualityPref = qualityPref,
            userAgent = streamUserAgent,
            clientUsed = "$clientLabel-HLS"
        )
        if (hlsResolution != null) {
            return@runCatching hlsResolution
        }

        if (directCandidate == null) {
            throw IllegalStateException("No playable audio stream in adaptiveFormats or HLS")
        }
        throw IllegalStateException("Stream probe rejected (403/timeout) and no HLS fallback")
    }

    private fun resolveHlsAudioFromPlayerRoot(
        root: JSONObject,
        videoId: String,
        qualityPref: MusicQualityPref,
        userAgent: String,
        clientUsed: String
    ): StreamResolution? {
        val streamingData = root.optJSONObject("streamingData") ?: return null
        val hlsMasterUrl = streamingData.optString("hlsManifestUrl").trim()
        if (hlsMasterUrl.isBlank()) return null

        val masterM3u8 = runCatching {
            httpGet(
                url = hlsMasterUrl,
                headers = mapOf("User-Agent" to userAgent)
            )
        }.getOrNull() ?: return null

        val (audioPlaylistUrl, bitrateKbps) = parseBestHlsAudioPlaylistUrl(masterM3u8, qualityPref)
            ?: return null

        val expiresSec = streamingData.optString("expiresInSeconds").toLongOrNull() ?: 14_400L
        val lengthSec = root.optJSONObject("videoDetails")?.optString("lengthSeconds")?.toLongOrNull() ?: 0L
        return StreamResolution(
            videoId = videoId,
            audioUrl = audioPlaylistUrl,
            mimeType = "application/x-mpegURL",
            bitrateKbps = bitrateKbps,
            userAgent = userAgent,
            clientUsed = clientUsed,
            durationMs = lengthSec * 1000L,
            expiresAtMs = System.currentTimeMillis() + (expiresSec.coerceAtMost(14_400L) * 1000L),
            contentLength = -1L,
            isHls = true
        )
    }

    /**
     * Extracts the best audio-only HLS VOD media playlist URL (`TYPE=AUDIO`, preferring `DEFAULT=YES`)
     * from a YouTube master `.m3u8` manifest so ExoPlayer downloads ONLY audio segments (~95 KB AAC)
     * with instant startup and zero video bandwidth.
     */
    internal fun parseBestHlsAudioPlaylistUrl(
        masterM3u8: String,
        qualityPref: MusicQualityPref
    ): Pair<String, Int>? {
        data class HlsAudioTrack(
            val uri: String,
            val groupIdNum: Int,
            val bitrateKbps: Int,
            val isDefault: Boolean
        )

        val uriRegex = Regex("""URI="([^"]+)"""")
        val groupRegex = Regex("""GROUP-ID="([^"]+)"""")
        val tracks = ArrayList<HlsAudioTrack>()

        for (rawLine in masterM3u8.lineSequence()) {
            val line = rawLine.trim()
            if (!line.startsWith("#EXT-X-MEDIA:") || !line.contains("TYPE=AUDIO", ignoreCase = true)) continue
            val uri = uriRegex.find(line)?.groupValues?.getOrNull(1)?.trim().orEmpty()
            if (!uri.startsWith("http", ignoreCase = true)) continue
            val groupRaw = groupRegex.find(line)?.groupValues?.getOrNull(1).orEmpty()
            val groupNum = groupRaw.filter { it.isDigit() }.toIntOrNull() ?: 0
            val isDefault = line.contains("DEFAULT=YES", ignoreCase = true) ||
                !line.contains("DEFAULT=NO", ignoreCase = true)
            val estBitrate = when (groupNum) {
                233 -> 48
                234 -> 128
                235 -> 256
                else -> if (groupNum > 234) 160 else 128
            }
            tracks.add(HlsAudioTrack(uri = uri, groupIdNum = groupNum, bitrateKbps = estBitrate, isDefault = isDefault))
        }

        if (tracks.isEmpty()) return null
        val pool = tracks.filter { it.isDefault }.ifEmpty { tracks }
        val chosen = when (qualityPref) {
            MusicQualityPref.DATA_SAVER -> pool.minByOrNull { it.bitrateKbps }
            MusicQualityPref.MEDIUM, MusicQualityPref.AUTO_HIGH -> pool.maxWithOrNull(
                compareBy<HlsAudioTrack> { it.bitrateKbps }.thenBy { it.groupIdNum }
            )
        } ?: return null

        return chosen.uri to chosen.bitrateKbps
    }

    internal fun selectBestAudioFormat(
        root: JSONObject,
        videoId: String,
        qualityPref: MusicQualityPref,
        userAgent: String,
        clientUsed: String
    ): StreamResolution? {
        val streamingData = root.optJSONObject("streamingData") ?: return null
        val expiresSec = streamingData.optString("expiresInSeconds").toLongOrNull() ?: 14_400L
        val lengthSec = root.optJSONObject("videoDetails")?.optString("lengthSeconds")?.toLongOrNull() ?: 0L
        val adaptive = streamingData.optJSONArray("adaptiveFormats") ?: JSONArray()

        data class Candidate(
            val url: String,
            val mime: String,
            val bitrateKbps: Int,
            val durationMs: Long,
            val contentLength: Long,
            val isDefaultTrack: Boolean,
            val isM4a: Boolean
        )

        val candidates = ArrayList<Candidate>()
        for (i in 0 until adaptive.length()) {
            val f = adaptive.optJSONObject(i) ?: continue
            val mimeFull = f.optString("mimeType")
            if (!mimeFull.startsWith("audio/")) continue
            val url = f.optString("url").trim()
            if (url.isEmpty()) continue
            val audioTrack = f.optJSONObject("audioTrack")
            val isDefault = audioTrack == null || audioTrack.optBoolean("audioIsDefault", true)
            val bitrate = (f.optInt("averageBitrate", 0).takeIf { it > 0 } ?: f.optInt("bitrate", 128_000)) / 1000
            val durMs = f.optString("approxDurationMs").toLongOrNull() ?: (lengthSec * 1000L)
            val contentLen = f.optString("contentLength").toLongOrNull() ?: -1L
            val mimeBase = mimeFull.substringBefore(";").trim()
            candidates.add(
                Candidate(
                    url = url,
                    mime = mimeBase,
                    bitrateKbps = bitrate.coerceAtLeast(32),
                    durationMs = durMs,
                    contentLength = contentLen,
                    isDefaultTrack = isDefault,
                    isM4a = mimeBase.contains("mp4", ignoreCase = true)
                )
            )
        }

        if (candidates.isEmpty()) {
            return null
        }

        val pool = candidates.filter { it.isDefaultTrack }.ifEmpty { candidates }
        val chosen = when (qualityPref) {
            MusicQualityPref.AUTO_HIGH -> pool.maxWithOrNull(
                compareBy<Candidate> { it.bitrateKbps }.thenBy { if (it.isM4a) 1 else 0 }
            )
            MusicQualityPref.MEDIUM, MusicQualityPref.DATA_SAVER -> {
                val underCap = pool.filter { it.bitrateKbps <= qualityPref.maxBitrateKbps }
                if (underCap.isNotEmpty()) {
                    underCap.maxWithOrNull(compareBy<Candidate> { it.bitrateKbps }.thenBy { if (it.isM4a) 1 else 0 })
                } else {
                    pool.minByOrNull { it.bitrateKbps }
                }
            }
        } ?: return null

        return StreamResolution(
            videoId = videoId,
            audioUrl = chosen.url,
            mimeType = chosen.mime,
            bitrateKbps = chosen.bitrateKbps,
            userAgent = userAgent,
            clientUsed = clientUsed,
            durationMs = chosen.durationMs.takeIf { it > 0L } ?: (lengthSec * 1000L),
            expiresAtMs = System.currentTimeMillis() + (expiresSec.coerceAtMost(14_400L) * 1000L),
            contentLength = chosen.contentLength
        )
    }

    /**
     * Verifies the stream URL accepts bounded HTTP Range requests past the 1MB CDN gate
     * and yields actual audio bytes before handing it to ExoPlayer.
     */
    private fun probeStreamPlayableOk(url: String, userAgent: String, contentLength: Long): Boolean {
        val probeStart = if (contentLength > 1_600_000L) 1_500_000L else 0L
        val probeEnd = if (contentLength > 0L) minOf(probeStart + 1023L, contentLength - 1L) else 1023L
        return runCatching {
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 3_000
                readTimeout = 3_000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", userAgent)
                setRequestProperty("Accept-Encoding", "identity")
                setRequestProperty("Range", "bytes=$probeStart-$probeEnd")
            }
            try {
                val code = conn.responseCode
                if (code != 200 && code != 206) return@runCatching false
                val buf = ByteArray(256)
                val read = conn.inputStream.use { it.read(buf) }
                read > 0
            } finally {
                conn.disconnect()
            }
        }.getOrDefault(false)
    }

    internal fun parseSuggestionsJson(raw: String): List<String> {
        val out = LinkedHashSet<String>()
        runCatching {
            val root = JSONObject(raw)
            val contents = root.optJSONArray("contents") ?: return emptyList()
            for (i in 0 until contents.length()) {
                val sec = contents.optJSONObject(i)?.optJSONObject("searchSuggestionsSectionRenderer") ?: continue
                val items = sec.optJSONArray("contents") ?: continue
                for (j in 0 until items.length()) {
                    val sug = items.optJSONObject(j)?.optJSONObject("searchSuggestionRenderer") ?: continue
                    val text = joinRuns(sug.optJSONObject("suggestion")).trim()
                    if (text.isNotBlank()) out.add(text)
                }
            }
        }
        return out.toList().take(8)
    }

    internal fun parseSearchResponse(raw: String, filter: MusicSearchFilter): MusicSearchResult {
        val root = JSONObject(raw)
        val tracks = LinkedHashMap<String, MusicTrack>()
        val playlists = LinkedHashMap<String, MusicPlaylistCard>()
        val defaultSource = when (filter) {
            MusicSearchFilter.SONGS -> "Song"
            MusicSearchFilter.VIDEOS -> "Video"
            else -> "Music"
        }

        fun walk(node: Any?) {
            when (node) {
                is JSONObject -> {
                    node.optJSONObject("musicResponsiveListItemRenderer")?.let { item ->
                        val parsedTrack = parseResponsiveItemAsTrack(item, defaultSource)
                        if (parsedTrack != null) {
                            tracks.putIfAbsent(parsedTrack.videoId, parsedTrack)
                        } else {
                            parseResponsiveItemAsPlaylist(item)?.let { pl ->
                                playlists.putIfAbsent(pl.browseId, pl)
                            }
                        }
                    }
                    node.optJSONObject("musicCardShelfRenderer")?.let { card ->
                        val watchVid = card.optJSONObject("onTap")
                            ?.optJSONObject("watchEndpoint")
                            ?.optString("videoId").orEmpty()
                        if (watchVid.length == 11) {
                            val title = joinRuns(card.optJSONObject("title")).ifBlank { "Top Result" }
                            val sub = joinRuns(card.optJSONObject("subtitle"))
                            val thumb = extractThumb(card.optJSONObject("thumbnail"), watchVid)
                            val durText = extractDurationFromSubtitle(sub)
                            tracks.putIfAbsent(
                                watchVid,
                                MusicTrack(
                                    videoId = watchVid,
                                    title = title,
                                    artist = cleanArtistFromSubtitle(sub, durText),
                                    durationText = durText,
                                    durationMs = MusicFormatUtils.parseDurationToMs(durText),
                                    thumbnailUrl = thumb,
                                    sourceLabel = "Top Result"
                                )
                            )
                        }
                    }
                    val keys = node.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        if (k != "musicResponsiveListItemRenderer") {
                            walk(node.opt(k))
                        }
                    }
                }
                is JSONArray -> {
                    for (i in 0 until node.length()) walk(node.opt(i))
                }
            }
        }

        walk(root)
        return MusicSearchResult(
            tracks = tracks.values.toList(),
            playlists = playlists.values.toList()
        )
    }

    internal fun parseHomeShelves(raw: String): List<MusicShelf> {
        val root = JSONObject(raw)
        val shelves = ArrayList<MusicShelf>()

        fun walk(node: Any?) {
            when (node) {
                is JSONObject -> {
                    node.optJSONObject("musicCarouselShelfRenderer")?.let { car ->
                        val headerTitle = joinRuns(
                            car.optJSONObject("header")
                                ?.optJSONObject("musicCarouselShelfBasicHeaderRenderer")
                                ?.optJSONObject("title")
                        ).ifBlank { "Featured" }
                        val contents = car.optJSONArray("contents") ?: JSONArray()
                        val tracks = ArrayList<MusicTrack>()
                        val playlists = ArrayList<MusicPlaylistCard>()
                        for (i in 0 until contents.length()) {
                            val item = contents.optJSONObject(i) ?: continue
                            item.optJSONObject("musicResponsiveListItemRenderer")?.let { resp ->
                                parseResponsiveItemAsTrack(resp, "Quick Pick")?.let { tracks.add(it) }
                            }
                            item.optJSONObject("musicTwoRowItemRenderer")?.let { two ->
                                val title = joinRuns(two.optJSONObject("title"))
                                val subtitle = joinRuns(two.optJSONObject("subtitle"))
                                val nav = two.optJSONObject("navigationEndpoint")
                                val vid = nav?.optJSONObject("watchEndpoint")?.optString("videoId").orEmpty()
                                val browseId = nav?.optJSONObject("browseEndpoint")?.optString("browseId").orEmpty()
                                val thumb = extractThumb(two.optJSONObject("thumbnailRenderer"), vid)
                                if (vid.length == 11 && title.isNotBlank()) {
                                    tracks.add(
                                        MusicTrack(
                                            videoId = vid,
                                            title = title,
                                            artist = subtitle,
                                            thumbnailUrl = thumb,
                                            sourceLabel = "Featured"
                                        )
                                    )
                                } else if (browseId.isNotBlank() && title.isNotBlank() &&
                                    (browseId.startsWith("VL") || browseId.startsWith("MPRE"))
                                ) {
                                    playlists.add(
                                        MusicPlaylistCard(
                                            browseId = browseId,
                                            title = title,
                                            subtitle = subtitle,
                                            thumbnailUrl = thumb
                                        )
                                    )
                                }
                            }
                        }
                        if (tracks.isNotEmpty() || playlists.isNotEmpty()) {
                            shelves.add(MusicShelf(title = headerTitle, tracks = tracks, playlists = playlists))
                        }
                    }
                    val keys = node.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        if (k != "musicCarouselShelfRenderer") walk(node.opt(k))
                    }
                }
                is JSONArray -> {
                    for (i in 0 until node.length()) walk(node.opt(i))
                }
            }
        }

        walk(root)
        return shelves
    }

    internal fun parseTracksRecursively(root: JSONObject, defaultSource: String): List<MusicTrack> {
        val out = LinkedHashMap<String, MusicTrack>()
        fun walk(node: Any?) {
            when (node) {
                is JSONObject -> {
                    node.optJSONObject("musicResponsiveListItemRenderer")?.let { item ->
                        parseResponsiveItemAsTrack(item, defaultSource)?.let { t ->
                            out.putIfAbsent(t.videoId, t)
                        }
                    }
                    val keys = node.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        if (k != "musicResponsiveListItemRenderer") walk(node.opt(k))
                    }
                }
                is JSONArray -> {
                    for (i in 0 until node.length()) walk(node.opt(i))
                }
            }
        }
        walk(root)
        return out.values.toList()
    }

    internal fun parsePlaylistHeaderTitle(root: JSONObject): String {
        // Check direct 2026 YouTube Web metadata & pageHeaderRenderer first
        root.optJSONObject("metadata")
            ?.optJSONObject("playlistMetadataRenderer")
            ?.optString("title")
            ?.trim()
            ?.takeIf { it.isNotBlank() }
            ?.let { return it }

        root.optJSONObject("header")
            ?.optJSONObject("pageHeaderRenderer")
            ?.let { phr ->
                val dynamicTitle = phr.optJSONObject("content")
                    ?.optJSONObject("pageHeaderViewModel")
                    ?.optJSONObject("title")
                    ?.optJSONObject("dynamicTextViewModel")
                    ?.optJSONObject("text")
                    ?.optString("content")
                    ?.trim()
                    .orEmpty()
                if (dynamicTitle.isNotBlank()) return dynamicTitle
                val pageTitle = phr.optString("pageTitle").trim()
                if (pageTitle.isNotBlank()) return pageTitle
            }

        var found = ""
        fun walk(node: Any?) {
            if (found.isNotBlank()) return
            when (node) {
                is JSONObject -> {
                    for (headerKey in listOf("musicResponsiveHeaderRenderer", "musicDetailHeaderRenderer", "playlistHeaderRenderer")) {
                        node.optJSONObject(headerKey)?.let { hdr ->
                            val titleObj = hdr.optJSONObject("title")
                            val t = joinRuns(titleObj).ifBlank { titleObj?.optString("simpleText").orEmpty() }.trim()
                            if (t.isNotBlank()) {
                                found = t
                                return
                            }
                        }
                    }
                    val keys = node.keys()
                    while (keys.hasNext() && found.isBlank()) {
                        walk(node.opt(keys.next()))
                    }
                }
                is JSONArray -> {
                    for (i in 0 until node.length()) {
                        if (found.isNotBlank()) break
                        walk(node.opt(i))
                    }
                }
            }
        }
        walk(root)
        return found
    }

    internal fun extractSeedVideoIdFromMixListId(bareListId: String): String? {
        val clean = bareListId.trim()
        val candidate = when {
            clean.startsWith("RDAMVM") && clean.length == 17 -> clean.substring(6)
            clean.startsWith("RD") &&
                !clean.startsWith("RDCLAK") &&
                !clean.startsWith("RDEM") &&
                !clean.startsWith("RDMM") &&
                !clean.startsWith("RDQM") &&
                clean.length == 13 -> clean.substring(2)
            else -> null
        }
        return candidate?.takeIf { it.matches(Regex("[A-Za-z0-9_-]{11}")) }
    }

    private fun isSuggestionShelfTitle(title: String): Boolean {
        val lower = title.trim().lowercase(Locale.ROOT)
        if (lower.isBlank()) return false
        return "suggestion" in lower ||
            "recommended" in lower ||
            "related" in lower ||
            "might also like" in lower ||
            "similar" in lower ||
            "more from" in lower
    }

    /**
     * Strictly-scoped YouTube Music playlist parser.
     * Reads ONLY the real playlist shelf (`musicPlaylistShelfRenderer` on page 1, or
     * `appendContinuationItemsAction` / `musicPlaylistShelfContinuation` on continuation pages)
     * and extracts pagination tokens ONLY from inside the playlist shelf — NEVER from
     * `sectionListRenderer.continuations` ("Related playlists" / "Suggestions") so random tracks
     * are NEVER injected into a pasted playlist!
     */
    internal fun parseYtMusicPlaylistPage(
        root: JSONObject,
        isContinuation: Boolean
    ): Pair<List<MusicTrack>, String?> {
        val out = LinkedHashMap<String, MusicTrack>()
        var nextToken: String? = null

        fun parseItemsArray(items: JSONArray?) {
            if (items == null) return
            for (i in 0 until items.length()) {
                val obj = items.optJSONObject(i) ?: continue
                obj.optJSONObject("musicResponsiveListItemRenderer")?.let { item ->
                    parseResponsiveItemAsTrack(item, defaultSource = "Playlist")?.let { t ->
                        out.putIfAbsent(t.videoId, t)
                    }
                }
                if (nextToken == null) {
                    obj.optJSONObject("continuationItemRenderer")?.let { cir ->
                        nextToken = extractContinuationToken(cir)
                    }
                }
            }
        }

        if (isContinuation) {
            val actions = root.optJSONArray("onResponseReceivedActions")
            if (actions != null) {
                for (i in 0 until actions.length()) {
                    val append = actions.optJSONObject(i)?.optJSONObject("appendContinuationItemsAction") ?: continue
                    parseItemsArray(append.optJSONArray("continuationItems"))
                }
            }
            root.optJSONObject("continuationContents")
                ?.optJSONObject("musicPlaylistShelfContinuation")
                ?.let { contShelf ->
                    parseItemsArray(contShelf.optJSONArray("contents"))
                    if (nextToken == null) {
                        contShelf.optJSONArray("continuations")?.let { cArr ->
                            nextToken = extractContinuationToken(JSONObject().put("continuations", cArr))
                        }
                    }
                }
            return out.values.toList() to nextToken
        }

        // Page 1: Locate `musicPlaylistShelfRenderer` strictly (skipping all other shelves & sectionList continuations!)
        var playlistShelf: JSONObject? = null
        fun findPlaylistShelf(node: Any?) {
            if (playlistShelf != null) return
            when (node) {
                is JSONObject -> {
                    node.optJSONObject("musicPlaylistShelfRenderer")?.let {
                        playlistShelf = it
                        return
                    }
                    val keys = node.keys()
                    while (keys.hasNext() && playlistShelf == null) {
                        val k = keys.next()
                        if (k != "musicCarouselShelfRenderer") findPlaylistShelf(node.opt(k))
                    }
                }
                is JSONArray -> {
                    for (i in 0 until node.length()) {
                        if (playlistShelf != null) break
                        findPlaylistShelf(node.opt(i))
                    }
                }
            }
        }
        findPlaylistShelf(root)

        if (playlistShelf != null) {
            parseItemsArray(playlistShelf!!.optJSONArray("contents"))
            if (nextToken == null) {
                playlistShelf!!.optJSONArray("continuations")?.let { cArr ->
                    nextToken = extractContinuationToken(JSONObject().put("continuations", cArr))
                }
            }
            return out.values.toList() to nextToken
        }

        // Album / MPRE fallback: take ONLY the primary non-suggestion `musicShelfRenderer`
        var primaryShelf: JSONObject? = null
        fun findPrimaryMusicShelf(node: Any?) {
            if (primaryShelf != null) return
            when (node) {
                is JSONObject -> {
                    node.optJSONObject("musicShelfRenderer")?.let { shelf ->
                        val shelfTitle = joinRuns(shelf.optJSONObject("title")).trim()
                        if (!isSuggestionShelfTitle(shelfTitle)) {
                            primaryShelf = shelf
                            return
                        }
                    }
                    val keys = node.keys()
                    while (keys.hasNext() && primaryShelf == null) {
                        val k = keys.next()
                        if (k != "musicCarouselShelfRenderer") findPrimaryMusicShelf(node.opt(k))
                    }
                }
                is JSONArray -> {
                    for (i in 0 until node.length()) {
                        if (primaryShelf != null) break
                        findPrimaryMusicShelf(node.opt(i))
                    }
                }
            }
        }
        findPrimaryMusicShelf(root)

        if (primaryShelf != null) {
            parseItemsArray(primaryShelf!!.optJSONArray("contents"))
            if (nextToken == null) {
                primaryShelf!!.optJSONArray("continuations")?.let { cArr ->
                    nextToken = extractContinuationToken(JSONObject().put("continuations", cArr))
                }
            }
        }
        return out.values.toList() to nextToken
    }

    /**
     * Strictly-scoped regular YouTube Web (`www.youtube.com`) playlist parser.
     * Supports BOTH legacy `playlistVideoRenderer` AND 2026 `lockupViewModel` items strictly
     * inside the primary playlist list container, ignoring `sectionListRenderer.contents[1..]`
     * (recommended shelves / `horizontalShelfViewModel`) so ZERO random tracks leak in!
     */
    internal fun parseYoutubeWebPlaylistPage(
        root: JSONObject,
        isContinuation: Boolean
    ): Pair<List<MusicTrack>, String?> {
        val tracks = LinkedHashMap<String, MusicTrack>()
        var nextToken: String? = null

        fun parseSingleWebEntry(obj: JSONObject) {
            obj.optJSONObject("playlistVideoRenderer")?.let { pvr ->
                parsePlaylistVideoRenderer(pvr)?.let { tracks.putIfAbsent(it.videoId, it) }
            }
            obj.optJSONObject("lockupViewModel")?.let { lvm ->
                parseLockupViewModelAsTrack(lvm)?.let { tracks.putIfAbsent(it.videoId, it) }
            }
            if (nextToken == null) {
                obj.optJSONObject("continuationItemRenderer")?.let { cir ->
                    nextToken = extractContinuationToken(cir)
                }
            }
            if (nextToken == null) {
                obj.optJSONObject("continuationItemViewModel")?.let { civm ->
                    nextToken = extractContinuationToken(civm)
                }
            }
        }

        fun parseEntriesArray(arr: JSONArray?) {
            if (arr == null) return
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                parseSingleWebEntry(obj)
            }
        }

        if (isContinuation) {
            val actions = root.optJSONArray("onResponseReceivedActions")
            if (actions != null) {
                for (i in 0 until actions.length()) {
                    val append = actions.optJSONObject(i)?.optJSONObject("appendContinuationItemsAction") ?: continue
                    parseEntriesArray(append.optJSONArray("continuationItems"))
                }
            }
            return tracks.values.toList() to nextToken
        }

        // Page 1: Strictly locate the primary playlist container inside `tabs[0].tabRenderer.content.sectionListRenderer.contents`
        val sectionContents = root.optJSONObject("contents")
            ?.optJSONObject("twoColumnBrowseResultsRenderer")
            ?.optJSONArray("tabs")
            ?.optJSONObject(0)
            ?.optJSONObject("tabRenderer")
            ?.optJSONObject("content")
            ?.optJSONObject("sectionListRenderer")
            ?.optJSONArray("contents")

        if (sectionContents != null) {
            for (s in 0 until sectionContents.length()) {
                val itemSection = sectionContents.optJSONObject(s)?.optJSONObject("itemSectionRenderer") ?: continue
                val ic = itemSection.optJSONArray("contents") ?: continue
                // Check for legacy `playlistVideoListRenderer`
                val pvlr = ic.optJSONObject(0)?.optJSONObject("playlistVideoListRenderer")
                if (pvlr != null) {
                    parseEntriesArray(pvlr.optJSONArray("contents"))
                    if (nextToken == null) {
                        pvlr.optJSONArray("continuations")?.let { cArr ->
                            nextToken = extractContinuationToken(JSONObject().put("continuations", cArr))
                        }
                    }
                    if (tracks.isNotEmpty()) return tracks.values.toList() to nextToken
                }
                // Check for 2026 `lockupViewModel` direct list (skip horizontalShelfViewModel recommendations!)
                if (ic.optJSONObject(0)?.has("horizontalShelfViewModel") == true) continue
                parseEntriesArray(ic)
                if (tracks.isNotEmpty()) return tracks.values.toList() to nextToken
            }
        }

        // Structural fallback for minimal/test JSON trees containing only `playlistVideoListRenderer`
        var fallbackList: JSONObject? = null
        fun findPvlr(node: Any?) {
            if (fallbackList != null) return
            when (node) {
                is JSONObject -> {
                    node.optJSONObject("playlistVideoListRenderer")?.let {
                        fallbackList = it
                        return
                    }
                    val keys = node.keys()
                    while (keys.hasNext() && fallbackList == null) {
                        findPvlr(node.opt(keys.next()))
                    }
                }
                is JSONArray -> {
                    for (i in 0 until node.length()) {
                        if (fallbackList != null) break
                        findPvlr(node.opt(i))
                    }
                }
            }
        }
        findPvlr(root)
        if (fallbackList != null) {
            parseEntriesArray(fallbackList!!.optJSONArray("contents"))
            return tracks.values.toList() to nextToken
        }

        return parseYoutubeWebPlaylistTracks(root) to null
    }

    private fun parsePlaylistVideoRenderer(pvr: JSONObject): MusicTrack? {
        val vid = pvr.optString("videoId").trim()
        if (vid.length != 11) return null
        val titleObj = pvr.optJSONObject("title")
        val title = joinRuns(titleObj).ifBlank { titleObj?.optString("simpleText").orEmpty() }.trim()
        if (title.isBlank()) return null
        val ownerObj = pvr.optJSONObject("shortBylineText")
        val owner = joinRuns(ownerObj).ifBlank { ownerObj?.optString("simpleText").orEmpty() }.trim()
        val lenObj = pvr.optJSONObject("lengthText")
        val durText = lenObj?.optString("simpleText").orEmpty().ifBlank { joinRuns(lenObj) }.trim()
        val thumbs = pvr.optJSONObject("thumbnail")?.optJSONArray("thumbnails")
        val rawThumb = if (thumbs != null && thumbs.length() > 0) {
            thumbs.optJSONObject(thumbs.length() - 1)?.optString("url").orEmpty()
        } else ""
        return MusicTrack(
            videoId = vid,
            title = title,
            artist = owner.ifBlank { "YouTube" },
            durationText = durText,
            durationMs = MusicFormatUtils.parseDurationToMs(durText),
            thumbnailUrl = MusicFormatUtils.upgradeThumbnailUrl(rawThumb, vid),
            sourceLabel = "Playlist"
        )
    }

    private fun parseLockupViewModelAsTrack(lvm: JSONObject): MusicTrack? {
        val contentType = lvm.optString("contentType").trim()
        if (contentType.isNotBlank() && contentType != "LOCKUP_CONTENT_TYPE_VIDEO") return null
        val vid = lvm.optString("contentId").trim()
        if (vid.length != 11) return null

        val metaVm = lvm.optJSONObject("metadata")?.optJSONObject("lockupMetadataViewModel")
        val title = metaVm?.optJSONObject("title")?.optString("content")?.trim().orEmpty()
        if (title.isBlank()) return null

        val artist = metaVm?.optJSONObject("metadata")
            ?.optJSONObject("contentMetadataViewModel")
            ?.optJSONArray("metadataRows")
            ?.optJSONObject(0)
            ?.optJSONArray("metadataParts")
            ?.optJSONObject(0)
            ?.optJSONObject("text")
            ?.optString("content")
            ?.trim()
            .orEmpty()

        val thumbVm = lvm.optJSONObject("contentImage")?.optJSONObject("thumbnailViewModel")
        val sources = thumbVm?.optJSONObject("image")?.optJSONArray("sources")
        val rawThumb = if (sources != null && sources.length() > 0) {
            sources.optJSONObject(sources.length() - 1)?.optString("url").orEmpty()
        } else ""

        var durText = ""
        val overlays = thumbVm?.optJSONArray("overlays")
        if (overlays != null) {
            for (i in 0 until overlays.length()) {
                val badges = overlays.optJSONObject(i)
                    ?.optJSONObject("thumbnailBottomOverlayViewModel")
                    ?.optJSONArray("badges") ?: continue
                for (b in 0 until badges.length()) {
                    val candidate = badges.optJSONObject(b)
                        ?.optJSONObject("thumbnailBadgeViewModel")
                        ?.optString("text")
                        ?.trim()
                        .orEmpty()
                    if (MusicFormatUtils.parseDurationToMs(candidate) > 0L) {
                        durText = candidate
                        break
                    }
                }
                if (durText.isNotBlank()) break
            }
        }

        return MusicTrack(
            videoId = vid,
            title = title,
            artist = artist.ifBlank { "YouTube" },
            durationText = durText,
            durationMs = MusicFormatUtils.parseDurationToMs(durText),
            thumbnailUrl = MusicFormatUtils.upgradeThumbnailUrl(rawThumb, vid),
            sourceLabel = "Playlist"
        )
    }

    internal fun parseNextPlaylistPanel(raw: String): PlaylistDetailsResult {
        val root = JSONObject(raw)
        var title = ""
        val out = LinkedHashMap<String, MusicTrack>()

        fun parsePanelContents(contents: JSONArray?) {
            if (contents == null) return
            for (i in 0 until contents.length()) {
                val vr = contents.optJSONObject(i)?.optJSONObject("playlistPanelVideoRenderer") ?: continue
                val vid = vr.optString("videoId").trim()
                if (vid.length != 11) continue
                val tObj = vr.optJSONObject("title")
                val trackTitle = joinRuns(tObj).ifBlank { tObj?.optString("simpleText").orEmpty() }.ifBlank { "Track" }
                val artist = joinRuns(vr.optJSONObject("shortBylineText"))
                    .ifBlank { joinRuns(vr.optJSONObject("longBylineText")) }
                val lenObj = vr.optJSONObject("lengthText")
                val durText = joinRuns(lenObj).ifBlank { lenObj?.optString("simpleText").orEmpty() }
                val thumbs = vr.optJSONObject("thumbnail")?.optJSONArray("thumbnails")
                val rawThumb = if (thumbs != null && thumbs.length() > 0) {
                    thumbs.optJSONObject(thumbs.length() - 1)?.optString("url").orEmpty()
                } else ""
                out.putIfAbsent(
                    vid,
                    MusicTrack(
                        videoId = vid,
                        title = trackTitle,
                        artist = artist.substringBefore(" • ").trim(),
                        durationText = durText,
                        durationMs = MusicFormatUtils.parseDurationToMs(durText),
                        thumbnailUrl = MusicFormatUtils.upgradeThumbnailUrl(rawThumb, vid),
                        sourceLabel = "Mix"
                    )
                )
            }
        }

        // Case 1: Regular YouTube Web `/next` (`twoColumnWatchNextResults.playlist.playlist`)
        val webPlaylist = root.optJSONObject("contents")
            ?.optJSONObject("twoColumnWatchNextResults")
            ?.optJSONObject("playlist")
            ?.optJSONObject("playlist")
        if (webPlaylist != null) {
            title = webPlaylist.optString("title").trim()
                .ifBlank { joinRuns(webPlaylist.optJSONObject("titleText")).trim() }
            parsePanelContents(webPlaylist.optJSONArray("contents"))
        }

        // Case 2: YouTube Music `/next` (`playlistPanelRenderer` — never scraping related tabs)
        if (out.isEmpty()) {
            var panelObj: JSONObject? = null
            fun findPanel(node: Any?) {
                if (panelObj != null) return
                when (node) {
                    is JSONObject -> {
                        node.optJSONObject("playlistPanelRenderer")?.let {
                            panelObj = it
                            return
                        }
                        val keys = node.keys()
                        while (keys.hasNext() && panelObj == null) {
                            findPanel(node.opt(keys.next()))
                        }
                    }
                    is JSONArray -> {
                        for (i in 0 until node.length()) {
                            if (panelObj != null) break
                            findPanel(node.opt(i))
                        }
                    }
                }
            }
            findPanel(root)
            panelObj?.let { panel ->
                if (title.isBlank()) {
                    title = panel.optString("title").trim()
                        .ifBlank { joinRuns(panel.optJSONObject("titleText")).trim() }
                }
                parsePanelContents(panel.optJSONArray("contents"))
            }
        }

        val finalTitle = title.ifBlank {
            out.values.firstOrNull()?.title?.let { "Mix - $it" } ?: "YouTube Mix"
        }
        return PlaylistDetailsResult(title = finalTitle, tracks = out.values.toList())
    }

    internal fun parseYoutubeWebSearchResponse(raw: String): MusicSearchResult {
        val root = JSONObject(raw)
        val tracks = LinkedHashMap<String, MusicTrack>()
        val playlists = LinkedHashMap<String, MusicPlaylistCard>()

        fun walk(node: Any?) {
            when (node) {
                is JSONObject -> {
                    node.optJSONObject("videoRenderer")?.let { vr ->
                        val vid = vr.optString("videoId").trim()
                        if (vid.length == 11) {
                            val titleObj = vr.optJSONObject("title")
                            val title = joinRuns(titleObj).ifBlank { titleObj?.optString("simpleText").orEmpty() }.trim()
                            val ownerObj = vr.optJSONObject("ownerText") ?: vr.optJSONObject("shortBylineText")
                            val owner = joinRuns(ownerObj).ifBlank { ownerObj?.optString("simpleText").orEmpty() }.trim()
                            val lenObj = vr.optJSONObject("lengthText")
                            val durText = lenObj?.optString("simpleText").orEmpty().ifBlank { joinRuns(lenObj) }.trim()
                            val thumbs = vr.optJSONObject("thumbnail")?.optJSONArray("thumbnails")
                            val rawThumb = if (thumbs != null && thumbs.length() > 0) {
                                thumbs.optJSONObject(thumbs.length() - 1)?.optString("url").orEmpty()
                            } else ""
                            if (title.isNotBlank() && durText.isNotBlank()) {
                                tracks.putIfAbsent(
                                    vid,
                                    MusicTrack(
                                        videoId = vid,
                                        title = title,
                                        artist = owner.ifBlank { "YouTube" },
                                        durationText = durText,
                                        durationMs = MusicFormatUtils.parseDurationToMs(durText),
                                        thumbnailUrl = MusicFormatUtils.upgradeThumbnailUrl(rawThumb, vid),
                                        sourceLabel = "YouTube"
                                    )
                                )
                            }
                        }
                    }
                    node.optJSONObject("playlistRenderer")?.let { pr ->
                        val pid = pr.optString("playlistId").trim()
                        val titleObj = pr.optJSONObject("title")
                        val title = titleObj?.optString("simpleText").orEmpty().ifBlank { joinRuns(titleObj) }.trim()
                        val count = pr.optString("videoCount").trim()
                        val thumbs = pr.optJSONArray("thumbnails")
                            ?.optJSONObject(0)
                            ?.optJSONArray("thumbnails")
                        val rawThumb = if (thumbs != null && thumbs.length() > 0) {
                            thumbs.optJSONObject(thumbs.length() - 1)?.optString("url").orEmpty()
                        } else ""
                        if (pid.isNotBlank() && title.isNotBlank()) {
                            val bid = if (pid.startsWith("VL")) pid else "VL$pid"
                            playlists.putIfAbsent(
                                bid,
                                MusicPlaylistCard(
                                    browseId = bid,
                                    title = title,
                                    subtitle = if (count.isNotBlank()) "$count tracks • YouTube" else "YouTube Playlist",
                                    thumbnailUrl = MusicFormatUtils.upgradeThumbnailUrl(rawThumb)
                                )
                            )
                        }
                    }
                    val keys = node.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        if (k != "videoRenderer" && k != "playlistRenderer") walk(node.opt(k))
                    }
                }
                is JSONArray -> {
                    for (i in 0 until node.length()) walk(node.opt(i))
                }
            }
        }
        walk(root)
        return MusicSearchResult(tracks = tracks.values.toList(), playlists = playlists.values.toList())
    }

    internal fun parseYoutubeWebPlaylistTracks(root: JSONObject): List<MusicTrack> {
        val tracks = LinkedHashMap<String, MusicTrack>()
        fun walk(node: Any?) {
            when (node) {
                is JSONObject -> {
                    node.optJSONObject("playlistVideoRenderer")?.let { pvr ->
                        val vid = pvr.optString("videoId").trim()
                        if (vid.length == 11) {
                            val titleObj = pvr.optJSONObject("title")
                            val title = joinRuns(titleObj).ifBlank { titleObj?.optString("simpleText").orEmpty() }.trim()
                            val ownerObj = pvr.optJSONObject("shortBylineText")
                            val owner = joinRuns(ownerObj).ifBlank { ownerObj?.optString("simpleText").orEmpty() }.trim()
                            val lenObj = pvr.optJSONObject("lengthText")
                            val durText = lenObj?.optString("simpleText").orEmpty().ifBlank { joinRuns(lenObj) }.trim()
                            val thumbs = pvr.optJSONObject("thumbnail")?.optJSONArray("thumbnails")
                            val rawThumb = if (thumbs != null && thumbs.length() > 0) {
                                thumbs.optJSONObject(thumbs.length() - 1)?.optString("url").orEmpty()
                            } else ""
                            if (title.isNotBlank()) {
                                tracks.putIfAbsent(
                                    vid,
                                    MusicTrack(
                                        videoId = vid,
                                        title = title,
                                        artist = owner.ifBlank { "YouTube" },
                                        durationText = durText,
                                        durationMs = MusicFormatUtils.parseDurationToMs(durText),
                                        thumbnailUrl = MusicFormatUtils.upgradeThumbnailUrl(rawThumb, vid),
                                        sourceLabel = "Playlist"
                                    )
                                )
                            }
                        }
                    }
                    val keys = node.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        if (k != "playlistVideoRenderer") walk(node.opt(k))
                    }
                }
                is JSONArray -> {
                    for (i in 0 until node.length()) walk(node.opt(i))
                }
            }
        }
        walk(root)
        return tracks.values.toList()
    }

    internal fun parseNextRadioResponse(raw: String): List<MusicTrack> {
        val out = LinkedHashMap<String, MusicTrack>()
        fun walk(node: Any?) {
            when (node) {
                is JSONObject -> {
                    node.optJSONObject("playlistPanelVideoRenderer")?.let { vr ->
                        val vid = vr.optString("videoId").trim()
                        if (vid.length == 11) {
                            val title = joinRuns(vr.optJSONObject("title")).ifBlank { "Track" }
                            val artist = joinRuns(vr.optJSONObject("shortBylineText"))
                                .ifBlank { joinRuns(vr.optJSONObject("longBylineText")) }
                            val durText = joinRuns(vr.optJSONObject("lengthText"))
                            val thumbs = vr.optJSONObject("thumbnail")?.optJSONArray("thumbnails")
                            val rawThumb = if (thumbs != null && thumbs.length() > 0) {
                                thumbs.optJSONObject(thumbs.length() - 1)?.optString("url").orEmpty()
                            } else ""
                            out.putIfAbsent(
                                vid,
                                MusicTrack(
                                    videoId = vid,
                                    title = title,
                                    artist = artist.substringBefore(" • ").trim(),
                                    durationText = durText,
                                    durationMs = MusicFormatUtils.parseDurationToMs(durText),
                                    thumbnailUrl = MusicFormatUtils.upgradeThumbnailUrl(rawThumb, vid),
                                    sourceLabel = "Radio"
                                )
                            )
                        }
                    }
                    val keys = node.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        if (k != "playlistPanelVideoRenderer") walk(node.opt(k))
                    }
                }
                is JSONArray -> {
                    for (i in 0 until node.length()) walk(node.opt(i))
                }
            }
        }
        walk(JSONObject(raw))
        return out.values.toList()
    }

    private fun parseResponsiveItemAsTrack(item: JSONObject, defaultSource: String): MusicTrack? {
        var videoId = item.optJSONObject("playlistItemData")?.optString("videoId").orEmpty()
        val flex = item.optJSONArray("flexColumns") ?: return null
        val colTexts = ArrayList<String>()
        for (i in 0 until flex.length()) {
            val col = flex.optJSONObject(i)?.optJSONObject("musicResponsiveListItemFlexColumnRenderer") ?: continue
            val textObj = col.optJSONObject("text")
            colTexts.add(joinRuns(textObj))
            if (videoId.isBlank()) {
                val runs = textObj?.optJSONArray("runs")
                if (runs != null) {
                    for (r in 0 until runs.length()) {
                        val vid = runs.optJSONObject(r)
                            ?.optJSONObject("navigationEndpoint")
                            ?.optJSONObject("watchEndpoint")
                            ?.optString("videoId").orEmpty()
                        if (vid.length == 11) {
                            videoId = vid
                            break
                        }
                    }
                }
            }
        }
        if (videoId.isBlank()) {
            videoId = item.optJSONObject("overlay")
                ?.optJSONObject("musicItemThumbnailOverlayRenderer")
                ?.optJSONObject("content")
                ?.optJSONObject("musicPlayButtonRenderer")
                ?.optJSONObject("playNavigationEndpoint")
                ?.optJSONObject("watchEndpoint")
                ?.optString("videoId").orEmpty()
        }
        if (videoId.length != 11) return null

        val title = colTexts.getOrNull(0).orEmpty().trim()
        if (title.isBlank()) return null

        val sub = colTexts.getOrNull(1).orEmpty().trim()
        var durText = extractDurationFromSubtitle(sub)
        if (durText.isBlank()) {
            val fixed = item.optJSONArray("fixedColumns")
            if (fixed != null && fixed.length() > 0) {
                val fText = joinRuns(
                    fixed.optJSONObject(0)
                        ?.optJSONObject("musicResponsiveListItemFixedColumnRenderer")
                        ?.optJSONObject("text")
                )
                durText = extractDurationFromSubtitle(fText).ifBlank { fText.trim() }
            }
        }
        val artist = cleanArtistFromSubtitle(sub, durText)
        val thumb = extractThumb(item.optJSONObject("thumbnail"), videoId)
        val source = when {
            sub.startsWith("Song", ignoreCase = true) -> "Song"
            sub.startsWith("Video", ignoreCase = true) -> "Video"
            sub.startsWith("Episode", ignoreCase = true) || sub.startsWith("Podcast", ignoreCase = true) -> "Podcast"
            else -> defaultSource
        }
        return MusicTrack(
            videoId = videoId,
            title = title,
            artist = artist,
            durationText = durText,
            durationMs = MusicFormatUtils.parseDurationToMs(durText),
            thumbnailUrl = thumb,
            sourceLabel = source
        )
    }

    private fun parseResponsiveItemAsPlaylist(item: JSONObject): MusicPlaylistCard? {
        val browseId = item.optJSONObject("navigationEndpoint")
            ?.optJSONObject("browseEndpoint")
            ?.optString("browseId").orEmpty()
        if (browseId.isBlank() || (!browseId.startsWith("VL") && !browseId.startsWith("MPRE"))) return null
        val flex = item.optJSONArray("flexColumns") ?: return null
        val title = joinRuns(
            flex.optJSONObject(0)
                ?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
                ?.optJSONObject("text")
        ).trim()
        if (title.isBlank()) return null
        val subtitle = joinRuns(
            flex.optJSONObject(1)
                ?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
                ?.optJSONObject("text")
        ).trim()
        val thumb = extractThumb(item.optJSONObject("thumbnail"), "")
        return MusicPlaylistCard(
            browseId = browseId,
            title = title,
            subtitle = subtitle,
            thumbnailUrl = thumb
        )
    }

    private fun joinRuns(obj: JSONObject?): String {
        val runs = obj?.optJSONArray("runs") ?: return ""
        val sb = StringBuilder()
        for (i in 0 until runs.length()) {
            sb.append(runs.optJSONObject(i)?.optString("text").orEmpty())
        }
        return sb.toString()
    }

    private fun extractThumb(thumbnailContainer: JSONObject?, videoId: String): String {
        val thumbs = thumbnailContainer
            ?.optJSONObject("musicThumbnailRenderer")
            ?.optJSONObject("thumbnail")
            ?.optJSONArray("thumbnails")
        val raw = if (thumbs != null && thumbs.length() > 0) {
            thumbs.optJSONObject(thumbs.length() - 1)?.optString("url").orEmpty()
        } else ""
        return MusicFormatUtils.upgradeThumbnailUrl(raw, videoId)
    }

    private fun extractDurationFromSubtitle(subtitle: String): String {
        val parts = subtitle.split("•", "·").map { it.trim() }
        return parts.lastOrNull { MusicFormatUtils.parseDurationToMs(it) > 0L }.orEmpty()
    }

    private fun cleanArtistFromSubtitle(subtitle: String, durationText: String): String {
        val parts = subtitle.split("•", "·")
            .map { it.trim() }
            .filter { part ->
                part.isNotBlank() &&
                    part != durationText &&
                    !part.equals("Song", ignoreCase = true) &&
                    !part.equals("Video", ignoreCase = true) &&
                    !part.equals("Episode", ignoreCase = true) &&
                    !part.endsWith("views", ignoreCase = true) &&
                    !part.endsWith("plays", ignoreCase = true)
            }
        return parts.take(2).joinToString(" • ").ifBlank { "YouTube Music" }
    }

    private fun httpPostJson(url: String, body: String, headers: Map<String, String>): String {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 12_000
            readTimeout = 15_000
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            headers.forEach { (k, v) -> setRequestProperty(k, v) }
        }
        return try {
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.let { BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use { r -> r.readText() } }.orEmpty()
            if (code !in 200..299) {
                throw IllegalStateException("HTTP $code")
            }
            text
        } finally {
            conn.disconnect()
        }
    }

    private fun httpGetWithFinalUrl(
        startUrl: String,
        headers: Map<String, String>,
        maxBytes: Int = 512 * 1024
    ): Pair<String, String> {
        var current = startUrl
        repeat(6) {
            val conn = (URL(current).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = false
                connectTimeout = 12_000
                readTimeout = 25_000
                setRequestProperty("Accept-Encoding", "gzip")
                headers.forEach { (k, v) -> setRequestProperty(k, v) }
            }
            val code = conn.responseCode
            if (code in 300..399) {
                val loc = conn.getHeaderField("Location").orEmpty()
                conn.disconnect()
                if (loc.isBlank()) throw IllegalStateException("Empty redirect location")
                current = if (loc.startsWith("http", ignoreCase = true)) loc else URL(URL(current), loc).toString()
            } else {
                try {
                    val rawStream = if (code in 200..299) conn.inputStream else conn.errorStream
                    val isGzip = conn.contentEncoding?.contains("gzip", ignoreCase = true) == true
                    val stream = if (rawStream != null && isGzip) {
                        java.util.zip.GZIPInputStream(rawStream)
                    } else {
                        rawStream
                    }
                    val buf = ByteArray(16 * 1024)
                    val out = java.io.ByteArrayOutputStream()
                    if (stream != null) {
                        stream.use { input ->
                            var remaining = maxBytes
                            while (remaining > 0) {
                                val read = input.read(buf, 0, minOf(buf.size, remaining))
                                if (read == -1) break
                                out.write(buf, 0, read)
                                remaining -= read
                            }
                        }
                    }
                    val text = out.toString("UTF-8")
                    if (code !in 200..299) throw IllegalStateException("HTTP $code")
                    return current to text
                } finally {
                    conn.disconnect()
                }
            }
        }
        throw IllegalStateException("Too many redirects")
    }

    private fun httpGet(url: String, headers: Map<String, String>): String {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 10_000
            readTimeout = 12_000
            headers.forEach { (k, v) -> setRequestProperty(k, v) }
        }
        return try {
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.let { BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use { r -> r.readText() } }.orEmpty()
            if (code !in 200..299) throw IllegalStateException("HTTP $code")
            text
        } finally {
            conn.disconnect()
        }
    }
}
