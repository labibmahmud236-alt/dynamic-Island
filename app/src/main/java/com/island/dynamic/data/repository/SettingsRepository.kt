package com.island.dynamic.data.repository

import com.island.dynamic.data.local.prefs.SettingsDataStore
import com.island.dynamic.domain.model.IslandSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SettingsRepository @Inject constructor(
    private val dataStore: SettingsDataStore
) {
    val settingsFlow: Flow<IslandSettings> = dataStore.settingsFlow
    val isLoadedFlow: StateFlow<Boolean> = dataStore.isLoadedFlow

    fun isSetupCompletedSync(): Boolean = dataStore.isSetupCompletedSync()
    fun markSetupCompletedSync() = dataStore.markSetupCompletedSync()

    fun getCurrentSnapshotOrDefault(): IslandSettings = dataStore.getCurrentSnapshotOrDefault()

    suspend fun getCurrent(): IslandSettings = dataStore.getCurrentSettings()

    suspend fun update(transform: (IslandSettings) -> IslandSettings) {
        dataStore.updateSettings(transform)
    }

    suspend fun exportJson(): String = dataStore.exportSettingsJson()

    suspend fun importJson(json: String): Result<IslandSettings> = dataStore.importSettingsJson(json)

    suspend fun resetDefaults() = dataStore.resetToDefaults()

    suspend fun saveOriginalBlacklistIfAbsent(raw: String?) =
        dataStore.saveOriginalIconBlacklistIfAbsent(raw)

    suspend fun popOriginalBlacklist(): Pair<Boolean, String> =
        dataStore.popOriginalIconBlacklist()
}
