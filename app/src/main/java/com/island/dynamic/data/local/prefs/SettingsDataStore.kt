package com.island.dynamic.data.local.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.island.dynamic.domain.model.HubToolId
import com.island.dynamic.domain.model.IslandSettings
import com.island.dynamic.domain.model.StatusBarBgMode
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

private val Context.islandPreferencesDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "dynamic_island_settings"
)

@Singleton
class SettingsDataStore @Inject constructor(
    @ApplicationContext private val context: Context,
    private val json: Json
) {
    private object Keys {
        val SETTINGS_JSON = stringPreferencesKey("settings_json")
        val ORIGINAL_ICON_BLACKLIST = stringPreferencesKey("original_icon_blacklist")
        val HAS_SAVED_BLACKLIST_BACKUP = booleanPreferencesKey("has_saved_blacklist_backup")
        val DOWNLOADER_TOOL_AUTO_ADDED = booleanPreferencesKey("downloader_tool_auto_added")
        val MUSIC_STREAMER_TOOL_AUTO_ADDED = booleanPreferencesKey("music_streamer_tool_auto_added")
    }

    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val initMutex = Mutex()
    @Volatile
    private var loadedFromDisk = false
    private var pendingPersistJob: Job? = null

    private val _settingsFlow = MutableStateFlow(IslandSettings())
    val settingsFlow: Flow<IslandSettings> = _settingsFlow.asStateFlow()

    init {
        ioScope.launch {
            ensureLoaded()
        }
    }

    private suspend fun ensureLoaded() {
        if (loadedFromDisk) return
        initMutex.withLock {
            if (loadedFromDisk) return
            val prefs = context.islandPreferencesDataStore.data.first()
            val raw = prefs[Keys.SETTINGS_JSON]
            val downloaderAddedFlag = prefs[Keys.DOWNLOADER_TOOL_AUTO_ADDED] == true
            val musicAddedFlag = prefs[Keys.MUSIC_STREAMER_TOOL_AUTO_ADDED] == true
            val (migratedBase, changed) = if (raw.isNullOrBlank()) {
                IslandSettings() to false
            } else {
                val sanitized = sanitizeLegacyEnums(raw)
                val decoded = runCatching { json.decodeFromString<IslandSettings>(sanitized) }
                    .getOrDefault(IslandSettings())
                val (m, c) = migrateLegacySettingsIfNeeded(sanitized, decoded)
                m to (c || sanitized != raw)
            }
            val needsDownloaderAutoAdd = !downloaderAddedFlag && HubToolId.VIDEO_DOWNLOADER !in migratedBase.enabledToolsOrder
            val needsMusicAutoAdd = !musicAddedFlag && HubToolId.MUSIC_STREAMER !in migratedBase.enabledToolsOrder
            val finalMigrated = if (needsDownloaderAutoAdd || needsMusicAutoAdd) {
                val currentList = migratedBase.enabledToolsOrder.toMutableList()
                if (needsMusicAutoAdd) {
                    val npIdx = currentList.indexOf(HubToolId.NOW_PLAYING)
                    if (npIdx >= 0) currentList.add(npIdx + 1, HubToolId.MUSIC_STREAMER)
                    else currentList.add(HubToolId.MUSIC_STREAMER)
                }
                if (needsDownloaderAutoAdd) {
                    val filesIdx = currentList.indexOf(HubToolId.FILES_CONVERTER)
                    if (filesIdx >= 0) currentList.add(filesIdx + 1, HubToolId.VIDEO_DOWNLOADER)
                    else currentList.add(HubToolId.VIDEO_DOWNLOADER)
                }
                migratedBase.copy(enabledToolsOrder = currentList.distinct())
            } else {
                migratedBase
            }
            _settingsFlow.value = finalMigrated
            loadedFromDisk = true
            if (changed || needsDownloaderAutoAdd || needsMusicAutoAdd || !downloaderAddedFlag || !musicAddedFlag) {
                runCatching {
                    persistNow(finalMigrated)
                    context.islandPreferencesDataStore.edit {
                        it[Keys.DOWNLOADER_TOOL_AUTO_ADDED] = true
                        it[Keys.MUSIC_STREAMER_TOOL_AUTO_ADDED] = true
                    }
                }
            }
        }
    }

    fun getCurrentSnapshotOrDefault(): IslandSettings = _settingsFlow.value

    suspend fun getCurrentSettings(): IslandSettings {
        ensureLoaded()
        return _settingsFlow.value
    }

    suspend fun updateSettings(transform: (IslandSettings) -> IslandSettings) {
        ensureLoaded()
        _settingsFlow.update(transform)
        // Debounce DataStore disk writes so rapid slider drags stay 60fps in memory without eMMC I/O stutter
        pendingPersistJob?.cancel()
        pendingPersistJob = ioScope.launch {
            delay(220L)
            persistNow(_settingsFlow.value)
        }
    }

    private suspend fun persistNow(settings: IslandSettings) {
        context.islandPreferencesDataStore.edit { prefs ->
            prefs[Keys.SETTINGS_JSON] = json.encodeToString(settings)
        }
    }

    suspend fun exportSettingsJson(): String {
        return json.encodeToString(getCurrentSettings())
    }

    suspend fun importSettingsJson(rawJson: String): Result<IslandSettings> = runCatching {
        val sanitized = sanitizeLegacyEnums(rawJson.trim())
        val decoded = json.decodeFromString<IslandSettings>(sanitized)
        val parsed = decoded.copy(
            enabledToolsOrder = decoded.enabledToolsOrder.distinct().ifEmpty { listOf(HubToolId.OVERVIEW) }
        )
        pendingPersistJob?.cancel()
        loadedFromDisk = true
        _settingsFlow.value = parsed
        persistNow(parsed)
        parsed
    }

    suspend fun resetToDefaults() {
        val defaults = IslandSettings()
        pendingPersistJob?.cancel()
        loadedFromDisk = true
        _settingsFlow.value = defaults
        persistNow(defaults)
    }

    suspend fun saveOriginalIconBlacklistIfAbsent(value: String?) {
        context.islandPreferencesDataStore.edit { prefs ->
            if (prefs[Keys.HAS_SAVED_BLACKLIST_BACKUP] != true) {
                prefs[Keys.ORIGINAL_ICON_BLACKLIST] = value.orEmpty()
                prefs[Keys.HAS_SAVED_BLACKLIST_BACKUP] = true
            }
        }
    }

    suspend fun popOriginalIconBlacklist(): Pair<Boolean, String> {
        val prefs = context.islandPreferencesDataStore.data.first()
        val hasBackup = prefs[Keys.HAS_SAVED_BLACKLIST_BACKUP] == true
        val original = prefs[Keys.ORIGINAL_ICON_BLACKLIST].orEmpty()
        context.islandPreferencesDataStore.edit {
            it.remove(Keys.HAS_SAVED_BLACKLIST_BACKUP)
            it.remove(Keys.ORIGINAL_ICON_BLACKLIST)
        }
        return hasBackup to original
    }

    companion object {
        const val CURRENT_SETTINGS_REVISION = 3

        /**
         * Safely upgrades removed enum token NOTICES_CALENDAR into separate CALENDAR & NOTICES tabs
         * before kotlinx.serialization decodes `List<HubToolId>`.
         */
        fun sanitizeLegacyEnums(rawJson: String): String =
            rawJson.replace("\"NOTICES_CALENDAR\"", "\"CALENDAR\",\"NOTICES\"")

        fun migrateLegacySettingsIfNeeded(
            rawJson: String,
            decoded: IslandSettings
        ): Pair<IslandSettings, Boolean> {
            val sanitizedTools = decoded.enabledToolsOrder.distinct().ifEmpty { listOf(HubToolId.OVERVIEW) }
            val toolsDedupChanged = sanitizedTools.size != decoded.enabledToolsOrder.size
            val base = if (toolsDedupChanged) decoded.copy(enabledToolsOrder = sanitizedTools) else decoded
            val hasRevisionKey = rawJson.contains("\"settingsRevision\"")
            return if (!hasRevisionKey || base.settingsRevision < CURRENT_SETTINGS_REVISION) {
                base.copy(
                    statusBarBgMode = StatusBarBgMode.AUTO,
                    settingsRevision = CURRENT_SETTINGS_REVISION
                ) to true
            } else {
                base to (toolsDedupChanged || rawJson.contains("\"NOTICES_CALENDAR\""))
            }
        }
    }
}
