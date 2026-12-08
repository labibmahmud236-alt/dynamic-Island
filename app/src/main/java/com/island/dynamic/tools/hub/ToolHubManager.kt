package com.island.dynamic.tools.hub

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.CalendarContract
import android.Manifest
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.island.dynamic.data.local.db.HabitDao
import com.island.dynamic.data.local.db.HabitEntity
import com.island.dynamic.data.local.db.NoteDao
import com.island.dynamic.data.local.db.NoteEntity
import com.island.dynamic.data.local.db.TodoDao
import com.island.dynamic.data.local.db.TodoProjectEntity
import com.island.dynamic.data.local.db.TodoTaskEntity
import com.island.dynamic.data.local.security.SecureKeyStore
import com.island.dynamic.data.repository.IslandStateCoordinator
import com.island.dynamic.data.repository.NotificationRepository
import com.island.dynamic.data.repository.QuickToggleCommand
import com.island.dynamic.data.repository.SettingsRepository
import com.island.dynamic.data.repository.SystemBridgeHolder
import com.island.dynamic.domain.model.AiProviderType
import com.island.dynamic.domain.model.HabitItemUi
import com.island.dynamic.domain.model.HubToolId
import com.island.dynamic.domain.model.InstalledAppInfo
import com.island.dynamic.domain.model.IslandProfile
import com.island.dynamic.domain.model.QuickNoteUi
import com.island.dynamic.domain.model.TodoItemUi
import com.island.dynamic.domain.model.TodoProjectUi
import com.island.dynamic.domain.model.WallpaperAutoSchedule
import com.island.dynamic.domain.model.WebPluginItem
import com.island.dynamic.tools.capture.CaptureAndRecorderManager
import com.island.dynamic.tools.capture.ScreenTimeRepository
import com.island.dynamic.tools.capture.WallpaperController
import com.island.dynamic.tools.capture.WaterReminderWorker
import com.island.dynamic.tools.converter.ConversionManager
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
data class VaultEntry(
    val id: String,
    val title: String,
    val secretBody: String,
    val createdAtMs: Long
)

data class CalendarEventUi(
    val title: String,
    val startMs: Long,
    val allDay: Boolean
)

/**
 * Central @Singleton facade backing ALL Crest Tool-Hub tabs both inside the system Overlay window
 * (`OverlayWindowHost`) AND inside `MainActivity` without lifecycle-coupled ViewModel overhead.
 */
@Singleton
class ToolHubManager @Inject constructor(
    @ApplicationContext val context: Context,
    val coordinator: IslandStateCoordinator,
    val settingsRepository: SettingsRepository,
    val notificationRepository: NotificationRepository,
    val bridgeHolder: SystemBridgeHolder,
    val keyStore: SecureKeyStore,
    val json: Json,
    val conversionManager: ConversionManager,
    val clipboardManager: ClipboardHistoryManager,
    val shelfManager: ShelfManager,
    val aiEngine: AiAssistantEngine,
    val weatherRepo: WeatherRepository,
    val translateManager: TranslateManager,
    val captureManager: CaptureAndRecorderManager,
    val screenTimeRepo: ScreenTimeRepository,
    val wallpaperController: WallpaperController,
    val agentsRepo: AgentsAndPortfolioEngine,
    private val todoDao: TodoDao,
    private val noteDao: NoteDao,
    private val habitDao: HabitDao
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _installedApps = MutableStateFlow<List<InstalledAppInfo>>(emptyList())
    val installedApps: StateFlow<List<InstalledAppInfo>> = _installedApps.asStateFlow()

    private val _calendarEvents = MutableStateFlow<List<CalendarEventUi>>(emptyList())
    val calendarEvents: StateFlow<List<CalendarEventUi>> = _calendarEvents.asStateFlow()

    private val _vaultUnlocked = MutableStateFlow(false)
    val vaultUnlocked: StateFlow<Boolean> = _vaultUnlocked.asStateFlow()

    private val _vaultEntries = MutableStateFlow<List<VaultEntry>>(emptyList())
    val vaultEntries: StateFlow<List<VaultEntry>> = _vaultEntries.asStateFlow()

    val todoProjectsFlow: Flow<List<TodoProjectUi>> = combine(
        todoDao.observeProjects(),
        todoDao.observeAllTasks()
    ) { projects, tasks ->
        projects.map { proj ->
            val open = tasks.count { it.projectId == proj.id && !it.completed }
            TodoProjectUi(id = proj.id, name = proj.name, openCount = open)
        }
    }

    val allTodosFlow: Flow<List<TodoItemUi>> = todoDao.observeAllTasks().map { list ->
        list.map {
            TodoItemUi(it.id, it.projectId, it.title, it.completed, it.createdAtMs)
        }
    }

    val notesFlow: Flow<List<QuickNoteUi>> = noteDao.observeAll().map { list ->
        list.map { QuickNoteUi(it.id, it.title, it.body, it.pinned, it.updatedAtMs) }
    }

    val habitsFlow: Flow<List<HabitItemUi>> = habitDao.observeAll().map { list ->
        list.map { HabitItemUi(it.id, it.title, it.streakCount, it.completedDateIso) }
    }

    init {
        scope.launch {
            if (todoDao.projectCount() == 0) {
                todoDao.insertProject(TodoProjectEntity(name = "Personal"))
            }
            clipboardManager.startListening()
        }
    }

    fun copyPlainText(label: String, text: String) {
        val cm = context.getSystemService(ClipboardManager::class.java) ?: return
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
    }

    fun currentClipboardText(): String {
        val cm = context.getSystemService(ClipboardManager::class.java) ?: return ""
        return runCatching { cm.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty() }.getOrDefault("")
    }

    // --- To-Dos ---
    fun addTodoProject(name: String) {
        val n = name.trim()
        if (n.isEmpty()) return
        scope.launch { todoDao.insertProject(TodoProjectEntity(name = n)) }
    }

    fun addTodoTask(projectId: Long, title: String) {
        val t = title.trim()
        if (t.isEmpty()) return
        scope.launch {
            val targetProj = if (projectId <= 0L) {
                if (todoDao.projectCount() == 0) todoDao.insertProject(TodoProjectEntity(name = "Personal")) else 1L
            } else projectId
            todoDao.insertTask(TodoTaskEntity(projectId = targetProj, title = t))
        }
    }

    fun toggleTodo(taskId: Long, completed: Boolean) {
        scope.launch { todoDao.setTaskCompleted(taskId, completed) }
    }

    fun deleteTodo(taskId: Long) {
        scope.launch { todoDao.deleteTask(taskId) }
    }

    // --- Notes ---
    fun saveNote(id: Long = 0L, title: String, body: String, pinned: Boolean = false) {
        if (title.isBlank() && body.isBlank()) return
        scope.launch {
            noteDao.upsert(
                NoteEntity(
                    id = id,
                    title = title.trim().ifBlank { body.trim().lines().firstOrNull()?.take(36) ?: "Note" },
                    body = body,
                    pinned = pinned,
                    updatedAtMs = System.currentTimeMillis()
                )
            )
        }
    }

    fun togglePinNote(note: QuickNoteUi) {
        scope.launch {
            noteDao.upsert(NoteEntity(note.id, note.title, note.body, !note.pinned, System.currentTimeMillis()))
        }
    }

    fun deleteNote(id: Long) {
        scope.launch { noteDao.delete(id) }
    }

    fun exportNoteViaConverter(note: QuickNoteUi, targetFormatId: String) {
        val content = "# ${note.title}\n\n${note.body}"
        val task = conversionManager.addTextSnippet(note.title, content, "md")
        conversionManager.setTaskTargetFormat(task.id, targetFormatId)
        conversionManager.startBatchConversion()
    }

    // --- Launcher ---
    fun refreshInstalledApps() {
        scope.launch {
            _installedApps.value = notificationRepository.getInstalledApps(includeSystemApps = false)
        }
    }

    fun togglePinnedLauncherApp(pkg: String) {
        scope.launch {
            settingsRepository.update { s ->
                val cur = s.pinnedLauncherPackages.toMutableList()
                if (pkg in cur) cur.remove(pkg)
                else if (cur.size < 8) cur.add(pkg)
                s.copy(pinnedLauncherPackages = cur)
            }
        }
    }

    // --- Habits & Water ---
    fun addHabit(title: String) {
        val t = title.trim()
        if (t.isEmpty()) return
        scope.launch { habitDao.upsert(HabitEntity(title = t)) }
    }

    fun toggleHabitToday(habit: HabitItemUi) {
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val alreadyDone = habit.completedDateIso == today
        val nextStreak = if (alreadyDone) (habit.streakCount - 1).coerceAtLeast(0) else habit.streakCount + 1
        scope.launch {
            habitDao.upsert(
                HabitEntity(
                    id = habit.id,
                    title = habit.title,
                    streakCount = nextStreak,
                    completedDateIso = if (alreadyDone) "" else today
                )
            )
        }
    }

    fun deleteHabit(id: Long) {
        scope.launch { habitDao.delete(id) }
    }

    fun addWaterMl(ml: Int) {
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        scope.launch {
            settingsRepository.update { s ->
                val base = if (s.waterLastResetDate == today) s.waterConsumedTodayMl else 0
                s.copy(
                    waterConsumedTodayMl = (base + ml).coerceIn(0, 10_000),
                    waterLastResetDate = today
                )
            }
        }
    }

    fun toggleWaterReminder(enabled: Boolean) {
        scope.launch {
            settingsRepository.update { it.copy(waterReminderEnabled = enabled) }
            val wm = WorkManager.getInstance(context)
            if (enabled) {
                val req = PeriodicWorkRequestBuilder<WaterReminderWorker>(2, TimeUnit.HOURS).build()
                wm.enqueueUniquePeriodicWork("island_water_worker", ExistingPeriodicWorkPolicy.UPDATE, req)
            } else {
                wm.cancelUniqueWork("island_water_worker")
            }
        }
    }

    // --- Calendar (Android CalendarContract optional) ---
    fun refreshCalendarEvents() {
        val hasPerm = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) ==
            PackageManager.PERMISSION_GRANTED
        if (!hasPerm) return
        scope.launch {
            val events = mutableListOf<CalendarEventUi>()
            val now = System.currentTimeMillis()
            val monthLater = now + 32L * 86_400_000L
            runCatching {
                val projection = arrayOf(
                    CalendarContract.Events.TITLE,
                    CalendarContract.Events.DTSTART,
                    CalendarContract.Events.ALL_DAY
                )
                val sel = "${CalendarContract.Events.DTSTART} >= ? AND ${CalendarContract.Events.DTSTART} <= ?"
                context.contentResolver.query(
                    CalendarContract.Events.CONTENT_URI,
                    projection,
                    sel,
                    arrayOf(now.toString(), monthLater.toString()),
                    "${CalendarContract.Events.DTSTART} ASC"
                )?.use { c ->
                    while (c.moveToNext() && events.size < 40) {
                        val title = c.getString(0) ?: "Event"
                        val start = c.getLong(1)
                        val allDay = c.getInt(2) == 1
                        events.add(CalendarEventUi(title, start, allDay))
                    }
                }
            }
            _calendarEvents.value = events
        }
    }

    // --- Vault (Biometric/PIN + EncryptedSharedPreferences) ---
    fun unlockVaultWithBiometricOrPin(pinAttempt: String? = null): Boolean {
        val ok = if (pinAttempt != null) {
            if (!keyStore.hasVaultPin()) {
                keyStore.setVaultPin(pinAttempt)
                true
            } else {
                keyStore.verifyVaultPin(pinAttempt)
            }
        } else {
            true // Biometric succeeded
        }
        if (ok) {
            _vaultUnlocked.value = true
            _vaultEntries.value = runCatching {
                json.decodeFromString<List<VaultEntry>>(keyStore.getVaultPayloadJson())
            }.getOrDefault(emptyList())
        }
        return ok
    }

    fun lockVault() {
        _vaultUnlocked.value = false
        _vaultEntries.value = emptyList()
    }

    fun addVaultEntry(title: String, secret: String) {
        if (!_vaultUnlocked.value || title.isBlank() || secret.isBlank()) return
        val next = listOf(VaultEntry(java.util.UUID.randomUUID().toString(), title.trim(), secret, System.currentTimeMillis())) + _vaultEntries.value
        _vaultEntries.value = next
        keyStore.setVaultPayloadJson(json.encodeToString(next))
    }

    fun deleteVaultEntry(id: String) {
        if (!_vaultUnlocked.value) return
        val next = _vaultEntries.value.filterNot { it.id == id }
        _vaultEntries.value = next
        keyStore.setVaultPayloadJson(json.encodeToString(next))
    }

    // --- Tools Management, Profiles & Plugins ---
    fun toggleToolEnabled(tool: HubToolId) {
        scope.launch {
            settingsRepository.update { s ->
                val list = s.enabledToolsOrder.toMutableList()
                if (tool in list) {
                    if (list.size > 1) list.remove(tool)
                } else {
                    list.add(tool)
                }
                s.copy(enabledToolsOrder = list)
            }
        }
    }

    fun moveToolOrder(fromIdx: Int, toIdx: Int) {
        scope.launch {
            settingsRepository.update { s ->
                val list = s.enabledToolsOrder.toMutableList()
                if (fromIdx !in list.indices || toIdx !in list.indices) return@update s
                val item = list.removeAt(fromIdx)
                list.add(toIdx, item)
                s.copy(enabledToolsOrder = list)
            }
        }
    }

    fun applyProfile(profile: IslandProfile) {
        scope.launch {
            settingsRepository.update { s ->
                s.copy(
                    activeProfile = profile,
                    enabledToolsOrder = profile.suggestedTools()
                )
            }
        }
    }

    fun addWebPlugin(name: String, urlOrPkg: String, isWeb: Boolean) {
        if (name.isBlank() || urlOrPkg.isBlank()) return
        scope.launch {
            settingsRepository.update { s ->
                val list = s.webPlugins + WebPluginItem(
                    id = "plugin_${System.currentTimeMillis()}",
                    name = name.trim(),
                    urlOrPackage = urlOrPkg.trim(),
                    isWebMiniApp = isWeb
                )
                val tools = (s.enabledToolsOrder + HubToolId.PLUGINS).distinct()
                s.copy(webPlugins = list, enabledToolsOrder = tools)
            }
        }
    }

    fun removeWebPlugin(id: String) {
        scope.launch {
            settingsRepository.update { s ->
                s.copy(webPlugins = s.webPlugins.filterNot { it.id == id })
            }
        }
    }

    fun saveAiSettings(provider: AiProviderType, baseUrl: String, model: String, apiKey: String) {
        if (apiKey.isNotBlank()) keyStore.setAiApiKey(provider.name, apiKey)
        scope.launch {
            settingsRepository.update {
                it.copy(
                    aiProvider = provider,
                    aiBaseUrl = baseUrl.trim().ifBlank { provider.defaultBaseUrl },
                    aiModel = model.trim().ifBlank { provider.defaultModel }
                )
            }
        }
    }

    fun updateWallpaperSchedule(schedule: WallpaperAutoSchedule) {
        scope.launch {
            settingsRepository.update { it.copy(wallpaperAutoSchedule = schedule) }
            wallpaperController.updateAutoSchedule(schedule)
        }
    }

    fun triggerPickScreenColor() {
        bridgeHolder.pickPixelColorHandler?.invoke { _ -> }
    }

    fun sendQuickToggle(cmd: QuickToggleCommand, arg: Int = 0) {
        coordinator.sendQuickToggle(cmd, arg)
    }

    fun openUrlExternal(url: String) {
        runCatching {
            val normalized = if (url.startsWith("http://") || url.startsWith("https://")) url else "https://$url"
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(normalized)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
}
