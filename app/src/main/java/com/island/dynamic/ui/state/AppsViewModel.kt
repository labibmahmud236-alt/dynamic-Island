package com.island.dynamic.ui.state

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.island.dynamic.data.repository.NotificationRepository
import com.island.dynamic.domain.model.AppRule
import com.island.dynamic.domain.model.InstalledAppInfo
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class AppRuleRowItem(
    val app: InstalledAppInfo,
    val rule: AppRule
)

@HiltViewModel
class AppsViewModel @Inject constructor(
    private val notificationRepository: NotificationRepository
) : ViewModel() {

    private val installedApps = MutableStateFlow<List<InstalledAppInfo>>(emptyList())
    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery

    val appRows: StateFlow<List<AppRuleRowItem>> = combine(
        installedApps,
        notificationRepository.appRulesFlow,
        _searchQuery
    ) { apps, rulesMap, query ->
        val trimmed = query.trim().lowercase()
        apps.filter { app ->
            trimmed.isEmpty() ||
                app.appName.lowercase().contains(trimmed) ||
                app.packageName.lowercase().contains(trimmed)
        }.map { app ->
            val rule = rulesMap[app.packageName] ?: AppRule(
                packageName = app.packageName,
                appName = app.appName
            )
            AppRuleRowItem(app, rule)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    init {
        loadApps()
    }

    fun loadApps() {
        viewModelScope.launch {
            installedApps.value = notificationRepository.getInstalledApps(includeSystemApps = false)
        }
    }

    fun setSearchQuery(q: String) {
        _searchQuery.value = q
    }

    fun updateRule(rule: AppRule) {
        viewModelScope.launch {
            notificationRepository.saveAppRule(rule)
        }
    }
}
