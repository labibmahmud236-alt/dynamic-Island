package com.island.dynamic.data.local.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.island.dynamic.domain.model.HubToolId
import com.island.dynamic.domain.model.IslandOpenBehavior
import com.island.dynamic.domain.model.IslandOpenDestination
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
import kotlinx.coroutines.flow.StateFlow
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
        val SONG_FINDER_TOOL_AUTO_ADDED = booleanPreferencesKey("song_finder_tool_auto_added")
    }

    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val initMutex = Mutex()
    @Volatile
    private var loadedFromDisk = false
    private var pendingPersistJob: Job? = null

    private val bootFlagsPrefs by lazy {
        context.getSharedPreferences("island_boot_flags", Context.MODE_PRIVATE)
    }

    private val _settingsFlow = MutableStateFlow(
        IslandSettings(
            hubSetupCompleted = runCatching {
                context.getSharedPreferences("island_boot_flags", Context.MODE_PRIVATE)
                    .getBoolean("setup_completed", false)
            }.getOrDefault(false),
            onboardingCompleted = runCatching {
                context.getSharedPreferences("island_boot_flags", Context.MODE_PRIVATE)
                    .getBoolean("setup_completed", false)
            }.getOrDefault(false)
        )
    )
    val settingsFlow: Flow<IslandSettings> = _settingsFlow.asStateFlow()

    private val _isLoadedFlow = MutableStateFlow(false)
    val isLoadedFlow: StateFlow<Boolean> = _isLoadedFlow.asStateFlow()

    fun isSetupCompletedSync(): Boolean =
        runCatching { bootFlagsPrefs.getBoolean("setup_completed", false) }.getOrDefault(false)

    fun markSetupCompletedSync() {
        runCatching { bootFlagsPrefs.edit().putBoolean("setup_completed", true).apply() }
    }

    init {
        ioScope.launch {
            ensureLoaded()
        }
    }

    private suspend fun ensureLoaded() {
        if (loadedFromDisk) {
            _isLoadedFlow.value = true
            return
        }
        initMutex.withLock {
            if (loadedFromDisk) {
                _isLoadedFlow.value = true
                return
            }
            try {
                val prefs = context.islandPreferencesDataStore.data.first()
                val raw = prefs[Keys.SETTINGS_JSON]
                val downloaderAddedFlag = prefs[Keys.DOWNLOADER_TOOL_AUTO_ADDED] == true
                val musicAddedFlag = prefs[Keys.MUSIC_STREAMER_TOOL_AUTO_ADDED] == true
                val songFinderAddedFlag = prefs[Keys.SONG_FINDER_TOOL_AUTO_ADDED] == true
                val hadExistingSettingsOnDisk = !raw.isNullOrBlank()
                val (migratedBase, changed) = if (!hadExistingSettingsOnDisk) {
                    val syncDone = isSetupCompletedSync()
                    IslandSettings(
                        hubSetupCompleted = syncDone,
                        onboardingCompleted = syncDone
                    ) to false
                } else {
                    val sanitized = sanitizeLegacyEnums(raw!!)
                    val decoded = runCatching { json.decodeFromString<IslandSettings>(sanitized) }
                        .getOrDefault(
                            // If schema decode ever hits an unexpected token on upgrade, never force-replay first-run wizard!
                            IslandSettings(hubSetupCompleted = true, onboardingCompleted = true)
                        )
                    val (m, c) = migrateLegacySettingsIfNeeded(sanitized, decoded)
                    m to (c || sanitized != raw)
                }
                val syncSetupDone = isSetupCompletedSync() || migratedBase.hubSetupCompleted || migratedBase.onboardingCompleted
                if (syncSetupDone) {
                    markSetupCompletedSync()
                }
                val withSetupPreserved = if (syncSetupDone && (!migratedBase.hubSetupCompleted || !migratedBase.onboardingCompleted)) {
                    migratedBase.copy(hubSetupCompleted = true, onboardingCompleted = true)
                } else {
                    migratedBase
                }
                val needsDownloaderAutoAdd = !downloaderAddedFlag && HubToolId.VIDEO_DOWNLOADER !in withSetupPreserved.enabledToolsOrder
                val needsMusicAutoAdd = !musicAddedFlag && HubToolId.MUSIC_STREAMER !in withSetupPreserved.enabledToolsOrder
                val needsSongFinderAutoAdd = !songFinderAddedFlag && HubToolId.SONG_FINDER !in withSetupPreserved.enabledToolsOrder
                val finalMigrated = if (needsDownloaderAutoAdd || needsMusicAutoAdd || needsSongFinderAutoAdd) {
                    val currentList = withSetupPreserved.enabledToolsOrder.toMutableList()
                    if (needsMusicAutoAdd) {
                        val npIdx = currentList.indexOf(HubToolId.NOW_PLAYING)
                        if (npIdx >= 0) currentList.add(npIdx + 1, HubToolId.MUSIC_STREAMER)
                        else currentList.add(HubToolId.MUSIC_STREAMER)
                    }
                    if (needsSongFinderAutoAdd) {
                        val musicIdx = currentList.indexOf(HubToolId.MUSIC_STREAMER)
                        if (musicIdx >= 0) currentList.add(musicIdx + 1, HubToolId.SONG_FINDER)
                        else currentList.add(HubToolId.SONG_FINDER)
                    }
                    if (needsDownloaderAutoAdd) {
                        val filesIdx = currentList.indexOf(HubToolId.FILES_CONVERTER)
                        if (filesIdx >= 0) currentList.add(filesIdx + 1, HubToolId.VIDEO_DOWNLOADER)
                        else currentList.add(HubToolId.VIDEO_DOWNLOADER)
                    }
                    withSetupPreserved.copy(enabledToolsOrder = currentList.distinct())
                } else {
                    withSetupPreserved
                }
                _settingsFlow.value = finalMigrated
                loadedFromDisk = true
                if (changed || withSetupPreserved != migratedBase || needsDownloaderAutoAdd || needsMusicAutoAdd || needsSongFinderAutoAdd || !downloaderAddedFlag || !musicAddedFlag || !songFinderAddedFlag) {
                    runCatching {
                        persistNow(finalMigrated)
                        context.islandPreferencesDataStore.edit {
                            it[Keys.DOWNLOADER_TOOL_AUTO_ADDED] = true
                            it[Keys.MUSIC_STREAMER_TOOL_AUTO_ADDED] = true
                            it[Keys.SONG_FINDER_TOOL_AUTO_ADDED] = true
                        }
                    }
                }
            } finally {
                loadedFromDisk = true
                _isLoadedFlow.value = true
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
        _settingsFlow.update { cur ->
            val next = transform(cur)
            if (next.hubSetupCompleted || next.onboardingCompleted) {
                markSetupCompletedSync()
            }
            next
        }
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
        const val CURRENT_SETTINGS_REVISION = 4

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
            val oldRev = if (!hasRevisionKey) 0 else base.settingsRevision
            return if (oldRev < CURRENT_SETTINGS_REVISION) {
                val upgradedStatusBar = if (oldRev < 3) StatusBarBgMode.AUTO else base.statusBarBgMode
                // Revision 4 ensures single-tap on Dynamic Island reliably opens the Tool-Hub even during charging/media
                val upgradedOpensOn = IslandOpenDestination.HUB
                val upgradedGesture = IslandOpenBehavior.TAP
                base.copy(
                    statusBarBgMode = upgradedStatusBar,
                    opensOn = upgradedOpensOn,
                    openGestureMode = upgradedGesture,
                    settingsRevision = CURRENT_SETTINGS_REVISION
                ) to true
            } else {
                base to (toolsDedupChanged || rawJson.contains("\"NOTICES_CALENDAR\""))
            }
        }
    }
}
