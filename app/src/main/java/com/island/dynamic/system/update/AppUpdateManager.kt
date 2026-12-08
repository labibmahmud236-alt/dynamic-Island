package com.island.dynamic.system.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.island.dynamic.BuildConfig
import com.island.dynamic.core.logging.CrashLogger
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.io.File
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import javax.inject.Inject
import javax.inject.Singleton

@EntryPoint
@InstallIn(SingletonComponent::class)
interface AppUpdateEntryPoint {
    fun appUpdateManager(): AppUpdateManager
}

fun getAppUpdateManager(context: Context): AppUpdateManager =
    EntryPointAccessors.fromApplication(
        context.applicationContext,
        AppUpdateEntryPoint::class.java
    ).appUpdateManager()

data class AppUpdateInfo(
    val tagName: String,
    val versionName: String,
    val versionCode: Int = 0,
    val releaseTitle: String,
    val changelog: String,
    val apkUrl: String,
    val apkSizeBytes: Long = 0L,
    val htmlUrl: String = ""
)

data class AppUpdateUiState(
    val currentVersionName: String = BuildConfig.VERSION_NAME,
    val currentVersionCode: Int = BuildConfig.VERSION_CODE,
    val isChecking: Boolean = false,
    val updateAvailable: Boolean = false,
    val latestRelease: AppUpdateInfo? = null,
    val isDownloading: Boolean = false,
    val downloadProgress: Float = 0f,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val downloadedApkPath: String? = null,
    val needsInstallPermission: Boolean = false,
    val statusMessage: String? = null,
    val errorMessage: String? = null,
    val dismissedForSession: Boolean = false
)

/**
 * Self-contained GitHub Releases In-App Auto-Updater.
 *
 * Uses a 3-tier zero-rate-limit strategy so mobile carrier CGNAT rate limits on api.github.com
 * never block users from receiving updates:
 *  1. Official GitHub Releases REST API (`releases/latest`) — rich changelog + exact asset size
 *  2. GitHub Web redirect (`releases/latest` -> tag) + `releases/expanded_assets/<tag>` — zero API rate limit
 *  3. Repo CDN manifest (`raw.githubusercontent.com/.../main/update.json`) — instant CDN fallback
 *
 * Users download & install the updated APK completely inside the app without ever leaving for GitHub.
 */
@Singleton
class AppUpdateManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val crashLogger: CrashLogger
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow(AppUpdateUiState())
    val state: StateFlow<AppUpdateUiState> = _state.asStateFlow()

    private var checkJob: Job? = null
    private var downloadJob: Job? = null
    private var lastAutoCheckMs: Long = 0L

    fun checkForUpdates(silent: Boolean = false) {
        val now = System.currentTimeMillis()
        if (silent && lastAutoCheckMs > 0L && (now - lastAutoCheckMs) < 15L * 60_000L) {
            return
        }
        if (_state.value.isChecking || _state.value.isDownloading) return

        lastAutoCheckMs = now
        checkJob?.cancel()
        _state.update {
            it.copy(
                isChecking = true,
                errorMessage = null,
                statusMessage = if (silent) it.statusMessage else "Checking for updates...",
                dismissedForSession = if (!silent) false else it.dismissedForSession
            )
        }

        checkJob = scope.launch {
            val candidates = ArrayList<AppUpdateInfo>()
            var lastErr: String? = null

            fetchFromGitHubApi().onSuccess { candidates.add(it) }.onFailure { lastErr = it.message }
            fetchFromGitHubWebRelease().onSuccess { candidates.add(it) }.onFailure { if (lastErr == null) lastErr = it.message }
            fetchFromRawUpdateJson().onSuccess { candidates.add(it) }.onFailure { if (lastErr == null) lastErr = it.message }

            val best = selectHighestRelease(candidates)
            if (best == null) {
                _state.update {
                    it.copy(
                        isChecking = false,
                        statusMessage = if (silent) null else "Could not check updates right now",
                        errorMessage = if (silent) null else (lastErr ?: "No release found yet")
                    )
                }
                return@launch
            }

            val newer = isVersionNewer(
                remoteVersionName = best.versionName,
                remoteVersionCode = best.versionCode,
                currentVersionName = BuildConfig.VERSION_NAME,
                currentVersionCode = BuildConfig.VERSION_CODE
            )

            // Check if APK for this version is already cached on disk
            val cachedApk = targetApkFile(best.tagName)
            val alreadyDownloaded = cachedApk.isFile && cachedApk.length() > 1_000_000L &&
                (best.apkSizeBytes <= 0L || kotlin.math.abs(cachedApk.length() - best.apkSizeBytes) < 1024L * 1024L)

            _state.update {
                it.copy(
                    isChecking = false,
                    updateAvailable = newer && best.apkUrl.isNotBlank(),
                    latestRelease = best,
                    downloadedApkPath = if (alreadyDownloaded) cachedApk.absolutePath else null,
                    needsInstallPermission = false,
                    statusMessage = when {
                        newer -> "New update v${best.versionName} available!"
                        silent -> null
                        else -> "You're up to date (v${BuildConfig.VERSION_NAME})"
                    },
                    errorMessage = null
                )
            }
        }
    }

    fun dismissForSession() {
        _state.update { it.copy(dismissedForSession = true) }
    }

    fun reopenUpdateDialog() {
        _state.update { it.copy(dismissedForSession = false) }
    }

    fun cancelDownload() {
        downloadJob?.cancel()
        downloadJob = null
        _state.update {
            it.copy(
                isDownloading = false,
                downloadProgress = 0f,
                downloadedBytes = 0L,
                statusMessage = "Download cancelled"
            )
        }
    }

    fun downloadAndInstallUpdate() {
        val release = _state.value.latestRelease ?: return
        if (release.apkUrl.isBlank()) {
            _state.update { it.copy(errorMessage = "Release APK download URL is missing") }
            return
        }

        // If already downloaded cleanly, launch installer directly
        val existingPath = _state.value.downloadedApkPath
        if (!existingPath.isNullOrBlank()) {
            val file = File(existingPath)
            if (file.isFile && file.length() > 1_000_000L) {
                launchInstallerOrRequestPermission(file)
                return
            }
        }

        if (_state.value.isDownloading) return

        downloadJob?.cancel()
        _state.update {
            it.copy(
                isDownloading = true,
                downloadProgress = 0f,
                downloadedBytes = 0L,
                totalBytes = release.apkSizeBytes.coerceAtLeast(0L),
                errorMessage = null,
                needsInstallPermission = false,
                statusMessage = "Downloading v${release.versionName}..."
            )
        }

        downloadJob = scope.launch {
            val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
            // Remove older cached APKs to free space
            updatesDir.listFiles()?.forEach { f ->
                if (f.name.endsWith(".apk") || f.name.endsWith(".part")) {
                    runCatching { f.delete() }
                }
            }

            val finalFile = targetApkFile(release.tagName)
            val partFile = File(updatesDir, "${finalFile.name}.part")

            val res = runCatching {
                val conn = openFollowingRedirects(release.apkUrl)
                try {
                    val code = conn.responseCode
                    if (code !in 200..299) {
                        throw IllegalStateException("Download failed (HTTP $code)")
                    }
                    val total = conn.contentLengthLong.takeIf { it > 0L } ?: release.apkSizeBytes
                    var downloaded = 0L
                    var lastEmitMs = 0L
                    val buf = ByteArray(64 * 1024)

                    conn.inputStream.use { input ->
                        FileOutputStream(partFile).use { output ->
                            while (isActive) {
                                val read = input.read(buf)
                                if (read == -1) break
                                output.write(buf, 0, read)
                                downloaded += read
                                val now = System.currentTimeMillis()
                                if (now - lastEmitMs >= 180L || (total > 0L && downloaded >= total)) {
                                    lastEmitMs = now
                                    val frac = if (total > 0L) (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f) else -1f
                                    _state.update {
                                        it.copy(
                                            downloadedBytes = downloaded,
                                            totalBytes = total.coerceAtLeast(downloaded),
                                            downloadProgress = frac
                                        )
                                    }
                                }
                            }
                            output.flush()
                        }
                    }

                    if (!isActive) throw IllegalStateException("Cancelled")
                    if (downloaded < 1_000_000L) {
                        throw IllegalStateException("Downloaded APK file appears incomplete")
                    }
                    if (finalFile.exists()) finalFile.delete()
                    if (!partFile.renameTo(finalFile)) {
                        partFile.copyTo(finalFile, overwrite = true)
                        partFile.delete()
                    }
                    finalFile
                } finally {
                    conn.disconnect()
                }
            }

            res.onSuccess { apkFile ->
                _state.update {
                    it.copy(
                        isDownloading = false,
                        downloadProgress = 1f,
                        downloadedBytes = apkFile.length(),
                        totalBytes = apkFile.length(),
                        downloadedApkPath = apkFile.absolutePath,
                        statusMessage = "Download complete — ready to install",
                        errorMessage = null
                    )
                }
                withContext(Dispatchers.Main) {
                    launchInstallerOrRequestPermission(apkFile)
                }
            }.onFailure { err ->
                runCatching { partFile.delete() }
                crashLogger.logError("AppUpdater", "Update download failed: ${err.message}", err)
                _state.update {
                    it.copy(
                        isDownloading = false,
                        errorMessage = err.message ?: "Download failed. Please retry."
                    )
                }
            }
        }
    }

    fun onResumeCheckInstallPermission() {
        if (!_state.value.needsInstallPermission) return
        val path = _state.value.downloadedApkPath ?: return
        val file = File(path)
        if (file.isFile && canInstallPackages()) {
            _state.update { it.copy(needsInstallPermission = false) }
            launchInstallerIntent(file)
        }
    }

    fun openInstallUnknownAppsSettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val intent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { context.startActivity(intent) }
        }
    }

    private fun canInstallPackages(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching { context.packageManager.canRequestPackageInstalls() }.getOrDefault(true)
        } else true

    private fun launchInstallerOrRequestPermission(apkFile: File) {
        if (!canInstallPackages()) {
            _state.update {
                it.copy(
                    needsInstallPermission = true,
                    statusMessage = "Allow 'Install unknown apps' to finish updating"
                )
            }
            openInstallUnknownAppsSettings()
            return
        }
        launchInstallerIntent(apkFile)
    }

    private fun launchInstallerIntent(apkFile: File) {
        runCatching {
            val contentUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                apkFile
            )
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(contentUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(intent)
        }.onFailure { err ->
            crashLogger.logError("AppUpdater", "Failed to launch installer: ${err.message}", err)
            _state.update { it.copy(errorMessage = "Could not open installer: ${err.message}") }
        }
    }

    private fun targetApkFile(tagName: String): File {
        val safeTag = tagName.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "latest" }
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        return File(dir, "DynamicIsland-$safeTag.apk")
    }

    private fun fetchFromGitHubApi(): Result<AppUpdateInfo> = runCatching {
        val raw = httpGetString(
            url = GITHUB_API_LATEST,
            headers = mapOf(
                "Accept" to "application/vnd.github+json",
                "User-Agent" to USER_AGENT
            )
        )
        parseGitHubReleaseApiJson(raw) ?: throw IllegalStateException("No APK asset in latest GitHub release")
    }

    private fun fetchFromGitHubWebRelease(): Result<AppUpdateInfo> = runCatching {
        // Follow redirect from /releases/latest -> /releases/tag/<tag> (zero API rate limit!)
        val conn = (URL(GITHUB_WEB_LATEST).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            instanceFollowRedirects = false
            connectTimeout = 10_000
            readTimeout = 10_000
            setRequestProperty("User-Agent", USER_AGENT)
        }
        val location = try {
            val code = conn.responseCode
            if (code in 300..399) conn.getHeaderField("Location").orEmpty() else ""
        } finally {
            conn.disconnect()
        }
        val tag = location.substringAfter("/releases/tag/", "").substringBefore("?").trim()
        if (tag.isBlank()) throw IllegalStateException("No GitHub web release tag")

        val expandedUrl = "https://github.com/$REPO_OWNER/$REPO_NAME/releases/expanded_assets/$tag"
        val html = httpGetString(expandedUrl, mapOf("User-Agent" to USER_AGENT))
        parseGitHubExpandedAssetsHtml(tag, html)
            ?: throw IllegalStateException("No APK found in release $tag")
    }

    private fun fetchFromRawUpdateJson(): Result<AppUpdateInfo> = runCatching {
        val raw = httpGetString(
            url = "$RAW_UPDATE_JSON_URL?t=${System.currentTimeMillis() / 60_000L}",
            headers = mapOf("User-Agent" to USER_AGENT)
        )
        parseUpdateManifestJson(raw) ?: throw IllegalStateException("Invalid update.json")
    }

    private fun openFollowingRedirects(startUrl: String): HttpURLConnection {
        var current = startUrl
        repeat(6) {
            val conn = (URL(current).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = false
                connectTimeout = 15_000
                readTimeout = 30_000
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Accept", "application/octet-stream, */*")
            }
            val code = conn.responseCode
            if (code in 300..399) {
                val loc = conn.getHeaderField("Location").orEmpty()
                conn.disconnect()
                if (loc.isBlank()) throw IllegalStateException("Empty redirect location")
                current = if (loc.startsWith("http", ignoreCase = true)) loc else URL(URL(current), loc).toString()
            } else {
                return conn
            }
        }
        throw IllegalStateException("Too many redirects while downloading update")
    }

    private fun httpGetString(url: String, headers: Map<String, String>): String {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            instanceFollowRedirects = true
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

    companion object {
        const val REPO_OWNER = "labibmahmud236-alt"
        const val REPO_NAME = "dynamic-Island"
        const val REPO_URL = "https://github.com/$REPO_OWNER/$REPO_NAME"
        const val GITHUB_API_LATEST = "https://api.github.com/repos/$REPO_OWNER/$REPO_NAME/releases/latest"
        const val GITHUB_WEB_LATEST = "https://github.com/$REPO_OWNER/$REPO_NAME/releases/latest"
        const val RAW_UPDATE_JSON_URL = "https://raw.githubusercontent.com/$REPO_OWNER/$REPO_NAME/main/update.json"
        private const val USER_AGENT = "DynamicIsland-Android/${BuildConfig.VERSION_NAME}"

        private val APK_HREF_REGEX = Regex("""href="(/$REPO_OWNER/$REPO_NAME/releases/download/[^"]+\.apk)"""")

        internal fun normalizeVersion(raw: String): String =
            raw.trim().removePrefix("v").removePrefix("V").substringBefore("-").substringBefore("+").trim()

        internal fun compareSemVer(a: String, b: String): Int {
            val pa = normalizeVersion(a).split(".").map { it.filter(Char::isDigit).toIntOrNull() ?: 0 }
            val pb = normalizeVersion(b).split(".").map { it.filter(Char::isDigit).toIntOrNull() ?: 0 }
            val len = maxOf(pa.size, pb.size)
            for (i in 0 until len) {
                val va = pa.getOrElse(i) { 0 }
                val vb = pb.getOrElse(i) { 0 }
                if (va != vb) return va.compareTo(vb)
            }
            return 0
        }

        internal fun isVersionNewer(
            remoteVersionName: String,
            remoteVersionCode: Int,
            currentVersionName: String,
            currentVersionCode: Int
        ): Boolean {
            if (remoteVersionCode > 0 && currentVersionCode > 0 && remoteVersionCode != currentVersionCode) {
                return remoteVersionCode > currentVersionCode
            }
            return compareSemVer(remoteVersionName, currentVersionName) > 0
        }

        internal fun selectHighestRelease(list: List<AppUpdateInfo>): AppUpdateInfo? {
            if (list.isEmpty()) return null
            return list.maxWithOrNull { a, b ->
                val cmp = compareSemVer(a.versionName, b.versionName)
                if (cmp != 0) cmp
                else if (a.versionCode != b.versionCode) a.versionCode.compareTo(b.versionCode)
                else a.changelog.length.compareTo(b.changelog.length)
            }
        }

        internal fun parseGitHubReleaseApiJson(raw: String): AppUpdateInfo? {
            val obj = JSONObject(raw)
            if (obj.optBoolean("draft", false)) return null
            val tag = obj.optString("tag_name").trim()
            if (tag.isBlank()) return null
            val assets = obj.optJSONArray("assets") ?: return null
            var apkUrl = ""
            var apkSize = 0L
            for (i in 0 until assets.length()) {
                val a = assets.optJSONObject(i) ?: continue
                val name = a.optString("name")
                val dl = a.optString("browser_download_url")
                if (name.endsWith(".apk", ignoreCase = true) && dl.isNotBlank()) {
                    apkUrl = dl
                    apkSize = a.optLong("size", 0L)
                    if (name.contains("release", ignoreCase = true) || name.contains("arm64", ignoreCase = true)) {
                        break
                    }
                }
            }
            if (apkUrl.isBlank()) return null
            return AppUpdateInfo(
                tagName = tag,
                versionName = normalizeVersion(tag),
                versionCode = 0,
                releaseTitle = obj.optString("name").trim().ifBlank { "Dynamic Island $tag" },
                changelog = obj.optString("body").trim().ifBlank { "New features, improvements, and bug fixes." },
                apkUrl = apkUrl,
                apkSizeBytes = apkSize,
                htmlUrl = obj.optString("html_url").trim()
            )
        }

        internal fun parseGitHubExpandedAssetsHtml(tag: String, html: String): AppUpdateInfo? {
            val match = APK_HREF_REGEX.find(html) ?: return null
            val relPath = match.groupValues[1]
            return AppUpdateInfo(
                tagName = tag,
                versionName = normalizeVersion(tag),
                versionCode = 0,
                releaseTitle = "Dynamic Island $tag",
                changelog = "New update available on GitHub Releases.",
                apkUrl = "https://github.com$relPath",
                apkSizeBytes = 0L,
                htmlUrl = "https://github.com/$REPO_OWNER/$REPO_NAME/releases/tag/$tag"
            )
        }

        internal fun parseUpdateManifestJson(raw: String): AppUpdateInfo? {
            val obj = JSONObject(raw)
            val versionName = normalizeVersion(obj.optString("versionName").ifBlank { obj.optString("tagName") })
            val apkUrl = obj.optString("apkUrl").trim()
            if (versionName.isBlank() || apkUrl.isBlank()) return null
            val tag = obj.optString("tagName").trim().ifBlank { "v$versionName" }
            return AppUpdateInfo(
                tagName = tag,
                versionName = versionName,
                versionCode = obj.optInt("versionCode", 0),
                releaseTitle = obj.optString("releaseTitle").trim().ifBlank { "Dynamic Island $tag" },
                changelog = obj.optString("changelog").trim().ifBlank { "New features and bug fixes." },
                apkUrl = apkUrl,
                apkSizeBytes = obj.optLong("apkSizeBytes", 0L),
                htmlUrl = obj.optString("htmlUrl").trim().ifBlank { "https://github.com/$REPO_OWNER/$REPO_NAME/releases/tag/$tag" }
            )
        }
    }
}
