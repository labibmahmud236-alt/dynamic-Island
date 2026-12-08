package com.island.dynamic.tools.hub

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.speech.tts.TextToSpeech
import androidx.core.content.ContextCompat
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import com.island.dynamic.core.logging.CrashLogger
import com.island.dynamic.data.local.db.AgentDao
import com.island.dynamic.data.local.db.AgentEndpointEntity
import com.island.dynamic.data.repository.SettingsRepository
import com.island.dynamic.domain.model.AgentEndpointUi
import com.island.dynamic.domain.model.WeatherDayForecast
import com.island.dynamic.domain.model.WeatherStateUi
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

@Singleton
class WeatherRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settingsRepository: SettingsRepository,
    private val crashLogger: CrashLogger
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _weatherState = MutableStateFlow(WeatherStateUi())
    val weatherState: StateFlow<WeatherStateUi> = _weatherState.asStateFlow()

    private val _citySuggestions = MutableStateFlow<List<Triple<String, Double, Double>>>(emptyList())
    val citySuggestions: StateFlow<List<Triple<String, Double, Double>>> = _citySuggestions.asStateFlow()

    @SuppressLint("MissingPermission")
    fun refreshWeather() {
        scope.launch {
            val s = settingsRepository.getCurrent()
            var lat = s.weatherLatitude
            var lon = s.weatherLongitude
            var city = s.weatherCityName

            if (s.weatherAutoLocation &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED
            ) {
                val lm = context.getSystemService(LocationManager::class.java)
                val loc = lm?.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
                    ?: lm?.getLastKnownLocation(LocationManager.PASSIVE_PROVIDER)
                if (loc != null) {
                    lat = loc.latitude
                    lon = loc.longitude
                    city = "Current Location"
                }
            }

            _weatherState.value = _weatherState.value.copy(isLoading = true, error = null, cityName = city)
            runCatching {
                val url = "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon" +
                    "&current=temperature_2m,relative_humidity_2m,weather_code,wind_speed_10m" +
                    "&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max,sunrise,sunset" +
                    "&timezone=auto"
                val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 15_000
                    readTimeout = 15_000
                }
                val text = conn.inputStream.bufferedReader().use { it.readText() }
                conn.disconnect()
                parseOpenMeteo(city, text)
            }.onSuccess { parsed ->
                _weatherState.value = parsed
            }.onFailure { t ->
                crashLogger.logError("Weather", "Fetch failed", t)
                _weatherState.value = _weatherState.value.copy(isLoading = false, error = t.message ?: "Offline")
            }
        }
    }

    fun searchCity(query: String) {
        val q = query.trim()
        if (q.length < 2) {
            _citySuggestions.value = emptyList()
            return
        }
        scope.launch {
            runCatching {
                val encoded = URLEncoder.encode(q, "UTF-8")
                val conn = (URL("https://geocoding-api.open-meteo.com/v1/search?name=$encoded&count=6&language=en").openConnection() as HttpURLConnection).apply {
                    connectTimeout = 10_000
                    readTimeout = 10_000
                }
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                conn.disconnect()
                val arr = JSONObject(body).optJSONArray("results") ?: return@runCatching emptyList()
                (0 until arr.length()).map { i ->
                    val o = arr.getJSONObject(i)
                    val label = listOfNotNull(
                        o.optString("name"),
                        o.optString("country").takeIf { it.isNotBlank() }
                    ).joinToString(", ")
                    Triple(label, o.optDouble("latitude"), o.optDouble("longitude"))
                }
            }.onSuccess { list ->
                _citySuggestions.value = list
            }
        }
    }

    fun selectCity(cityName: String, lat: Double, lon: Double) {
        scope.launch {
            settingsRepository.update {
                it.copy(
                    weatherAutoLocation = false,
                    weatherCityName = cityName,
                    weatherLatitude = lat,
                    weatherLongitude = lon
                )
            }
            _citySuggestions.value = emptyList()
            refreshWeather()
        }
    }

    private fun parseOpenMeteo(city: String, raw: String): WeatherStateUi {
        val root = JSONObject(raw)
        val cur = root.getJSONObject("current")
        val daily = root.getJSONObject("daily")
        val times = daily.getJSONArray("time")
        val codes = daily.getJSONArray("weather_code")
        val maxs = daily.getJSONArray("temperature_2m_max")
        val mins = daily.getJSONArray("temperature_2m_min")
        val probs = daily.optJSONArray("precipitation_probability_max")
        val sunrises = daily.optJSONArray("sunrise")
        val sunsets = daily.optJSONArray("sunset")

        val list = (0 until minOf(7, times.length())).map { i ->
            WeatherDayForecast(
                dateLabel = times.getString(i).takeLast(5),
                conditionCode = codes.getInt(i),
                tempMaxC = maxs.getDouble(i),
                tempMinC = mins.getDouble(i),
                precipProbPct = probs?.optInt(i, 0) ?: 0
            )
        }
        val code = cur.optInt("weather_code", 0)
        return WeatherStateUi(
            cityName = city,
            isLoading = false,
            error = null,
            tempC = cur.optDouble("temperature_2m"),
            conditionCode = code,
            conditionText = describeWmoCode(code),
            windKmh = cur.optDouble("wind_speed_10m", 0.0),
            humidityPct = cur.optInt("relative_humidity_2m", 0),
            rainChancePct = list.firstOrNull()?.precipProbPct ?: 0,
            sunriseTime = sunrises?.optString(0)?.substringAfter('T')?.take(5) ?: "--:--",
            sunsetTime = sunsets?.optString(0)?.substringAfter('T')?.take(5) ?: "--:--",
            daily = list,
            updatedAtMs = System.currentTimeMillis()
        )
    }

    fun describeWmoCode(code: Int): String = when (code) {
        0 -> "Clear sky"
        1, 2 -> "Partly cloudy"
        3 -> "Overcast"
        45, 48 -> "Foggy"
        51, 53, 55 -> "Drizzle"
        61, 63, 65 -> "Rain"
        71, 73, 75 -> "Snow"
        80, 81, 82 -> "Rain showers"
        95, 96, 99 -> "Thunderstorm"
        else -> "Fair"
    }
}

@Singleton
class TranslateManager @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var pendingSpeakText: String? = null
    private var pendingSpeakLang: String = TranslateLanguage.ENGLISH

    val supportedLanguages: List<Pair<String, String>> = listOf(
        "auto" to "Detect Language",
        TranslateLanguage.ENGLISH to "English",
        TranslateLanguage.BENGALI to "Bangla (বাংলা)",
        TranslateLanguage.HINDI to "Hindi",
        TranslateLanguage.ARABIC to "Arabic",
        TranslateLanguage.SPANISH to "Spanish",
        TranslateLanguage.FRENCH to "French",
        TranslateLanguage.GERMAN to "German",
        TranslateLanguage.JAPANESE to "Japanese",
        TranslateLanguage.CHINESE to "Chinese",
        TranslateLanguage.RUSSIAN to "Russian",
        TranslateLanguage.URDU to "Urdu"
    )

    suspend fun detectLanguageCode(text: String): String {
        if (text.isBlank()) return TranslateLanguage.ENGLISH
        // Quick Unicode script heuristics before/if ML Kit identifier unavailable
        val hasBengali = text.any { it in '\u0980'..'\u09FF' }
        if (hasBengali) return TranslateLanguage.BENGALI
        val hasArabic = text.any { it in '\u0600'..'\u06FF' }
        if (hasArabic) return TranslateLanguage.ARABIC
        val hasDevanagari = text.any { it in '\u0900'..'\u097F' }
        if (hasDevanagari) return TranslateLanguage.HINDI
        val identifier = LanguageIdentification.getClient()
        return suspendCancellableCoroutine { cont ->
            identifier.identifyLanguage(text)
                .addOnSuccessListener { tag ->
                    identifier.close()
                    val code = TranslateLanguage.fromLanguageTag(tag) ?: TranslateLanguage.ENGLISH
                    if (cont.isActive) cont.resume(code)
                }
                .addOnFailureListener {
                    identifier.close()
                    if (cont.isActive) cont.resume(TranslateLanguage.ENGLISH)
                }
        }
    }

    suspend fun translateOffline(
        text: String,
        sourceCodeOrAuto: String,
        targetCode: String
    ): Result<Pair<String, String>> = withContext(Dispatchers.IO) {
        runCatching {
            val src = if (sourceCodeOrAuto == "auto") detectLanguageCode(text) else sourceCodeOrAuto
            if (src == targetCode) return@runCatching text to src

            val opts = TranslatorOptions.Builder()
                .setSourceLanguage(src)
                .setTargetLanguage(targetCode)
                .build()
            val translator = Translation.getClient(opts)
            val offlineAttempt = runCatching {
                val conditions = DownloadConditions.Builder().build()
                awaitTask(translator.downloadModelIfNeeded(conditions))
                awaitTask(translator.translate(text))
            }
            translator.close()
            if (offlineAttempt.isSuccess) {
                return@runCatching offlineAttempt.getOrThrow() to "$src (Offline)"
            }

            // Fallback to HTTPS MyMemory API if ML Kit model pack cannot download on device
            val fallback = translateOnlineFallback(text, src, targetCode)
            if (fallback.isSuccess) {
                return@runCatching fallback.getOrThrow() to "$src (Online)"
            }
            throw offlineAttempt.exceptionOrNull() ?: fallback.exceptionOrNull() ?: IllegalStateException("Translation failed")
        }
    }

    private fun translateOnlineFallback(text: String, src: String, target: String): Result<String> = runCatching {
        val pair = "${URLEncoder.encode(src, "UTF-8")}|${URLEncoder.encode(target, "UTF-8")}"
        val encoded = URLEncoder.encode(text.take(1500), "UTF-8")
        val conn = (URL("https://api.mymemory.translated.net/get?q=$encoded&langpair=$pair").openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 10_000
        }
        val body = conn.inputStream.bufferedReader().use { it.readText() }
        conn.disconnect()
        val obj = JSONObject(body)
        val out = obj.optJSONObject("responseData")?.optString("translatedText").orEmpty()
        if (out.isBlank()) throw IllegalStateException("Empty translation response")
        out
    }

    fun speak(text: String, langCode: String) {
        if (text.isBlank()) return
        if (tts == null) {
            pendingSpeakText = text
            pendingSpeakLang = langCode
            tts = TextToSpeech(context.applicationContext) { status ->
                ttsReady = status == TextToSpeech.SUCCESS
                if (ttsReady) {
                    val t = pendingSpeakText
                    val l = pendingSpeakLang
                    pendingSpeakText = null
                    if (!t.isNullOrBlank()) {
                        applyTtsLocaleAndSpeak(t, l)
                    }
                }
            }
        } else if (ttsReady) {
            applyTtsLocaleAndSpeak(text, langCode)
        } else {
            pendingSpeakText = text
            pendingSpeakLang = langCode
        }
    }

    private fun applyTtsLocaleAndSpeak(text: String, langCode: String) {
        val res = tts?.setLanguage(Locale(langCode)) ?: TextToSpeech.LANG_NOT_SUPPORTED
        if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
            tts?.language = Locale.ENGLISH
        }
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "island_tts")
    }

    private suspend fun <T> awaitTask(task: com.google.android.gms.tasks.Task<T>): T =
        suspendCancellableCoroutine { cont ->
            task.addOnSuccessListener { if (cont.isActive) cont.resume(it) }
                .addOnFailureListener { if (cont.isActive) cont.resumeWithException(it) }
        }
}

@Singleton
class AgentsAndPortfolioEngine @Inject constructor(
    private val agentDao: AgentDao
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val agentsFlow: Flow<List<AgentEndpointUi>> = agentDao.observeAll().map { list ->
        list.map {
            AgentEndpointUi(
                id = it.id,
                name = it.name,
                url = it.url,
                lastStatus = it.lastStatus,
                isHealthy = it.isHealthy,
                lastLatencyMs = it.lastLatencyMs
            )
        }
    }

    fun addAgent(name: String, url: String) {
        if (name.isBlank() || url.isBlank()) return
        scope.launch {
            agentDao.upsert(AgentEndpointEntity(name = name.trim(), url = url.trim()))
        }
    }

    fun deleteAgent(id: Long) {
        scope.launch { agentDao.delete(id) }
    }

    fun checkAgentHealth(agent: AgentEndpointUi) {
        scope.launch {
            val t0 = System.currentTimeMillis()
            val res = runCatching {
                val conn = (URL(agent.url).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 8000
                    readTimeout = 8000
                }
                val code = conn.responseCode
                conn.disconnect()
                code
            }
            val dt = System.currentTimeMillis() - t0
            if (res.isSuccess) {
                val code = res.getOrThrow()
                val ok = code in 200..299
                agentDao.upsert(
                    AgentEndpointEntity(
                        id = agent.id,
                        name = agent.name,
                        url = agent.url,
                        lastStatus = "HTTP $code",
                        isHealthy = ok,
                        lastLatencyMs = dt
                    )
                )
            } else {
                agentDao.upsert(
                    AgentEndpointEntity(
                        id = agent.id,
                        name = agent.name,
                        url = agent.url,
                        lastStatus = res.exceptionOrNull()?.message ?: "Unreachable",
                        isHealthy = false,
                        lastLatencyMs = dt
                    )
                )
            }
        }
    }

    suspend fun fetchGithubSummary(username: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val conn = (URL("https://api.github.com/users/${username.trim()}").openConnection() as HttpURLConnection).apply {
                setRequestProperty("Accept", "application/vnd.github+json")
                connectTimeout = 10_000
            }
            val json = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
            conn.disconnect()
            "${json.optString("login")}: ${json.optInt("public_repos")} repos • ${json.optInt("followers")} followers"
        }
    }

    suspend fun fetchLeetCodeSummary(username: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val conn = (URL("https://leetcode.com/graphql").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                connectTimeout = 10_000
            }
            val query = """{"query":"query { matchedUser(username: \"${username.trim()}\") { submitStats: submitStatsGlobal { acSubmissionNum { difficulty count } } } }"}"""
            conn.outputStream.use { it.write(query.toByteArray()) }
            val json = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
            conn.disconnect()
            val arr = json.optJSONObject("data")?.optJSONObject("matchedUser")
                ?.optJSONObject("submitStats")?.optJSONArray("acSubmissionNum")
            val total = arr?.optJSONObject(0)?.optInt("count", 0) ?: 0
            "${username.trim()}: $total solved problems"
        }
    }
}
