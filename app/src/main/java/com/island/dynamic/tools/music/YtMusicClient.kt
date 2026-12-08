package com.island.dynamic.tools.music

import android.content.Context
import com.island.dynamic.tools.downloader.YoutubeDlEngineHolder
import kotlinx.coroutines.Dispatchers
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

    private const val VISIONOS_104_VERSION = "1.04"
    private const val VISIONOS_104_UA =
        "com.google.visionos.youtube/1.04(RealityDevice17,1; U; CPU visionOS 26_6_0 like Mac OS X; en_US)"

    private const val VISIONOS_102_VERSION = "1.02"
    private const val VISIONOS_102_UA =
        "com.google.visionos.youtube/1.02(RealityDevice14,1; U; CPU visionOS 25_6_0 like Mac OS X; en_US)"

    private val streamCache = ConcurrentHashMap<String, StreamResolution>()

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

    suspend fun getPlaylistTracks(browseId: String): Result<List<MusicTrack>> = withContext(Dispatchers.IO) {
        runCatching {
            val normalizedId = if (browseId.startsWith("VL") || browseId.startsWith("MPRE") || browseId.startsWith("UC")) {
                browseId
            } else {
                "VL$browseId"
            }
            val body = JSONObject()
                .put("context", webRemixContext())
                .put("browseId", normalizedId)
            val raw = httpPostJson(
                url = "https://music.youtube.com/youtubei/v1/browse?prettyPrint=false",
                body = body.toString(),
                headers = webRemixHeaders()
            )
            parseTracksRecursively(JSONObject(raw), defaultSource = "Playlist")
        }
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
        val resolution = selectBestAudioFormat(
            root = root,
            videoId = videoId,
            qualityPref = qualityPref,
            userAgent = streamUserAgent,
            clientUsed = clientLabel
        ) ?: throw IllegalStateException("No direct audio stream in adaptiveFormats")

        if (!probeStreamPlayableOk(resolution.audioUrl, resolution.userAgent, resolution.contentLength)) {
            throw IllegalStateException("Stream probe rejected (403/timeout)")
        }
        resolution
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
                connectTimeout = 6_000
                readTimeout = 6_000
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
