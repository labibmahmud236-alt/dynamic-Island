package com.island.dynamic.ui.hub.tools

import android.Manifest
import android.app.Activity
import android.app.WallpaperManager
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FiberManualRecord
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.HourglassEmpty
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Reply
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.documentfile.provider.DocumentFile
import com.island.dynamic.domain.model.CustomCalendarEventUi
import com.island.dynamic.domain.model.HubOverlayAction
import com.island.dynamic.domain.model.HubToolId
import com.island.dynamic.domain.model.IslandUiState
import com.island.dynamic.domain.model.ScreenTimeAppRow
import com.island.dynamic.domain.model.WallpaperAutoSchedule
import com.island.dynamic.domain.model.WallpaperFitMode
import com.island.dynamic.domain.model.WallpaperItemUi
import com.island.dynamic.tools.hub.ToolHubManager
import com.island.dynamic.ui.hub.CrestActionHeader
import com.island.dynamic.ui.hub.CrestCard
import com.island.dynamic.ui.hub.CrestChip
import com.island.dynamic.ui.hub.CrestInputField
import com.island.dynamic.ui.hub.CrestPrimaryButton
import com.island.dynamic.ui.hub.CrestTokens
import com.island.dynamic.ui.hub.LocalCrestPalette
import com.island.dynamic.ui.hub.formatByteCount
import com.island.dynamic.ui.hub.formatDurationShort
import com.island.dynamic.ui.hub.hasRuntimePermission
import com.island.dynamic.ui.hub.launchOverlayHubAction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.UUID

@Composable
private fun rememberAppIconBitmap(packageName: String): ImageBitmap? {
    val context = LocalContext.current
    val bmp by produceState<ImageBitmap?>(initialValue = null, packageName) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val drawable = context.packageManager.getApplicationIcon(packageName)
                if (drawable is BitmapDrawable && drawable.bitmap != null) {
                    drawable.bitmap.asImageBitmap()
                } else {
                    val w = drawable.intrinsicWidth.coerceIn(48, 96)
                    val h = drawable.intrinsicHeight.coerceIn(48, 96)
                    val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                    val canvas = Canvas(out)
                    drawable.setBounds(0, 0, canvas.width, canvas.height)
                    drawable.draw(canvas)
                    out.asImageBitmap()
                }
            }.getOrNull()
        }
    }
    return bmp
}

@Composable
fun LauncherToolTab(
    hub: ToolHubManager,
    uiState: IslandUiState,
    isPinned: Boolean,
    onTogglePin: () -> Unit,
    onOpenSettings: () -> Unit,
    onCollapse: () -> Unit
) {
    val apps by hub.installedApps.collectAsState()
    var search by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { if (apps.isEmpty()) hub.refreshInstalledApps() }

    val pinnedSet = uiState.settings.pinnedLauncherPackages.toSet()
    val pinnedApps = apps.filter { it.packageName in pinnedSet }
    val filteredAll = apps.filter {
        search.isBlank() || it.appName.contains(search, true) || it.packageName.contains(search, true)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        CrestActionHeader(
            title = "Launcher",
            subtitle = "${pinnedApps.size}/8 pinned",
            isPinned = isPinned,
            onRefresh = { hub.refreshInstalledApps() },
            onTogglePin = onTogglePin,
            onOpenSettings = onOpenSettings,
            onCollapse = onCollapse
        )

        if (pinnedApps.isNotEmpty()) {
            CrestCard(padding = PaddingValues(10.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    pinnedApps.forEach { app ->
                        val iconBmp = rememberAppIconBitmap(app.packageName)
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .width(56.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    hub.coordinator.launchAppPackage(app.packageName)
                                    onCollapse()
                                }
                                .padding(vertical = 4.dp)
                        ) {
                            if (iconBmp != null) {
                                Image(
                                    bitmap = iconBmp,
                                    contentDescription = app.appName,
                                    modifier = Modifier.size(34.dp).clip(RoundedCornerShape(9.dp))
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(RoundedCornerShape(9.dp))
                                        .background(CrestTokens.CardElevated),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Rounded.Apps, null, tint = CrestTokens.TextPrimary, modifier = Modifier.size(18.dp))
                                }
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                app.appName,
                                color = CrestTokens.TextPrimary,
                                fontSize = 10.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            CrestInputField(search, { search = it }, "Search apps...", modifier = Modifier.weight(1f))
            CrestChip("Rescan", false, onClick = { hub.refreshInstalledApps() })
        }

        filteredAll.take(36).forEach { app ->
            val isPin = app.packageName in pinnedSet
            val iconBmp = rememberAppIconBitmap(app.packageName)
            CrestCard(padding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .clickable {
                                hub.coordinator.launchAppPackage(app.packageName)
                                onCollapse()
                            }
                    ) {
                        if (iconBmp != null) {
                            Image(
                                bitmap = iconBmp,
                                contentDescription = null,
                                modifier = Modifier.size(28.dp).clip(RoundedCornerShape(7.dp))
                            )
                        } else {
                            Icon(Icons.Rounded.Apps, null, tint = CrestTokens.TextSecondary, modifier = Modifier.size(24.dp))
                        }
                        Column {
                            Text(app.appName, color = CrestTokens.TextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Medium, maxLines = 1)
                            Text(app.packageName, color = CrestTokens.TextMuted, fontSize = 9.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .clip(CircleShape)
                            .background(if (isPin) CrestTokens.ToggleGreen else CrestTokens.CardElevated)
                            .clickable { hub.togglePinnedLauncherApp(app.packageName) },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            if (isPin) Icons.Rounded.Check else Icons.Rounded.Add,
                            contentDescription = if (isPin) "Pinned" else "Pin",
                            tint = if (isPin) Color.Black else CrestTokens.TextSecondary,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }
        }
    }
}

/**
 * Pure Calendar tab — matches Crest video (`03:04`-`03:05`): ONLY Calendar grid & events.
 * Zero notifications or clutter inside Calendar!
 */
@Composable
fun CalendarToolTab(
    hub: ToolHubManager,
    uiState: IslandUiState,
    isPinned: Boolean,
    onTogglePin: () -> Unit,
    onOpenSettings: () -> Unit,
    onCollapse: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val systemEvents by hub.calendarEvents.collectAsState()
    val hasCalendarPerm = hasRuntimePermission(context, Manifest.permission.READ_CALENDAR)
    val hasRegistry = LocalActivityResultRegistryOwner.current != null

    val permLauncher = if (hasRegistry) {
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) hub.refreshCalendarEvents()
        }
    } else null

    LaunchedEffect(hasCalendarPerm) {
        if (hasCalendarPerm) hub.refreshCalendarEvents()
    }

    var monthOffset by remember { mutableIntStateOf(0) }
    val todayCal = remember { Calendar.getInstance() }
    val displayCal = remember(monthOffset) {
        Calendar.getInstance().apply {
            set(Calendar.DAY_OF_MONTH, 1)
            add(Calendar.MONTH, monthOffset)
        }
    }
    val year = displayCal.get(Calendar.YEAR)
    val month = displayCal.get(Calendar.MONTH)
    val monthLabel = remember(year, month) {
        SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(displayCal.time)
    }
    val daysInMonth = displayCal.getActualMaximum(Calendar.DAY_OF_MONTH)
    val leadingBlanks = remember(year, month) {
        // Monday-first grid matching Crest reference (M T W T F S S)
        (displayCal.get(Calendar.DAY_OF_WEEK) - Calendar.MONDAY + 7) % 7
    }
    val todayDay = if (monthOffset == 0) todayCal.get(Calendar.DAY_OF_MONTH) else -1
    var selectedDay by remember(monthOffset) {
        mutableIntStateOf(if (monthOffset == 0) todayCal.get(Calendar.DAY_OF_MONTH) else 1)
    }

    val selectedDateIso = remember(year, month, selectedDay) {
        String.format(Locale.US, "%04d-%02d-%02d", year, month + 1, selectedDay)
    }
    val localEvents = uiState.settings.localCalendarEvents
    val eventsForSelectedDay = remember(localEvents, systemEvents, selectedDateIso, year, month, selectedDay) {
        val dayCal = Calendar.getInstance().apply {
            set(year, month, selectedDay, 0, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val dayStart = dayCal.timeInMillis
        val dayEnd = dayStart + 86_400_000L
        val sys = systemEvents.filter { it.startMs in dayStart until dayEnd }
        val loc = localEvents.filter { it.dateIso == selectedDateIso }
        sys to loc
    }
    val eventDayNumbersThisMonth = remember(localEvents, systemEvents, year, month) {
        val set = mutableSetOf<Int>()
        val monthPrefix = String.format(Locale.US, "%04d-%02d-", year, month + 1)
        localEvents.filter { it.dateIso.startsWith(monthPrefix) }.forEach { ev ->
            ev.dateIso.takeLast(2).toIntOrNull()?.let { set.add(it) }
        }
        val evCal = Calendar.getInstance()
        systemEvents.forEach { ev ->
            evCal.timeInMillis = ev.startMs
            if (evCal.get(Calendar.YEAR) == year && evCal.get(Calendar.MONTH) == month) {
                set.add(evCal.get(Calendar.DAY_OF_MONTH))
            }
        }
        set
    }

    var showAddForm by remember { mutableStateOf(false) }
    var newTitle by remember { mutableStateOf("") }
    var newTime by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        CrestActionHeader(
            title = "Calendar",
            subtitle = monthLabel,
            isPinned = isPinned,
            onRefresh = { if (hasCalendarPerm) hub.refreshCalendarEvents() },
            onTogglePin = onTogglePin,
            onOpenSettings = onOpenSettings,
            onCollapse = onCollapse
        )

        // Month calendar card (matching Crest 03:04 reference)
        CrestCard(padding = PaddingValues(10.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { monthOffset-- }, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Rounded.ChevronLeft, "Previous month", tint = CrestTokens.TextSecondary, modifier = Modifier.size(18.dp))
                }
                Text(
                    monthLabel,
                    color = CrestTokens.TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clickable {
                        monthOffset = 0
                        selectedDay = todayCal.get(Calendar.DAY_OF_MONTH)
                    }
                )
                IconButton(onClick = { monthOffset++ }, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Rounded.ChevronRight, "Next month", tint = CrestTokens.TextSecondary, modifier = Modifier.size(18.dp))
                }
            }
            Spacer(Modifier.height(4.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceAround) {
                listOf("M", "T", "W", "T", "F", "S", "S").forEach { d ->
                    Text(d, color = CrestTokens.TextMuted, fontSize = 10.sp, fontWeight = FontWeight.Medium)
                }
            }
            Spacer(Modifier.height(4.dp))
            val cells = List(leadingBlanks) { null } + (1..daysInMonth).toList()
            cells.chunked(7).forEach { week ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 2.dp),
                    horizontalArrangement = Arrangement.SpaceAround
                ) {
                    for (idx in 0..6) {
                        val day = week.getOrNull(idx)
                        val isToday = day != null && day == todayDay
                        val isSel = day != null && day == selectedDay
                        val hasEv = day != null && day in eventDayNumbersThisMonth
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(
                                    when {
                                        isToday -> Color.White
                                        isSel -> CrestTokens.CardElevated
                                        else -> Color.Transparent
                                    }
                                )
                                .then(
                                    if (isSel && !isToday) Modifier.border(1.dp, CrestTokens.ActivePillBg, CircleShape)
                                    else Modifier
                                )
                                .then(if (day != null) Modifier.clickable { selectedDay = day } else Modifier),
                            verticalArrangement = Arrangement.Center
                        ) {
                            Text(
                                text = day?.toString().orEmpty(),
                                color = if (isToday) Color.Black else if (isSel) CrestTokens.TextPrimary else CrestTokens.TextSecondary,
                                fontSize = 11.sp,
                                fontWeight = if (isToday || isSel) FontWeight.Bold else FontWeight.Normal
                            )
                            if (hasEv && !isToday) {
                                Box(
                                    modifier = Modifier
                                        .size(3.dp)
                                        .clip(CircleShape)
                                        .background(CrestTokens.ToggleGreen)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Events for selected day & add event action
        CrestCard(padding = PaddingValues(10.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Events • $selectedDateIso",
                    color = CrestTokens.TextPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
                CrestChip(if (showAddForm) "Cancel" else "+ Add event", false, onClick = { showAddForm = !showAddForm })
            }

            if (showAddForm) {
                Spacer(Modifier.height(6.dp))
                CrestInputField(newTitle, { newTitle = it }, "Event title (e.g. Team standup)")
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    CrestInputField(newTime, { newTime = it }, "Time e.g. 16:00", modifier = Modifier.weight(1f))
                    CrestPrimaryButton("Save", enabled = newTitle.isNotBlank(), onClick = {
                        val item = CustomCalendarEventUi(
                            id = UUID.randomUUID().toString(),
                            title = newTitle.trim(),
                            dateIso = selectedDateIso,
                            timeLabel = newTime.trim().ifBlank { "All day" }
                        )
                        scope.launch {
                            hub.settingsRepository.update { s ->
                                s.copy(localCalendarEvents = listOf(item) + s.localCalendarEvents)
                            }
                        }
                        newTitle = ""
                        newTime = ""
                        showAddForm = false
                    })
                }
            }

            val (daySysEvents, dayLocalEvents) = eventsForSelectedDay
            Spacer(Modifier.height(6.dp))

            if (daySysEvents.isEmpty() && dayLocalEvents.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(Icons.Rounded.CalendarMonth, null, tint = CrestTokens.TextMuted, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.height(4.dp))
                    Text(
                        if (!hasCalendarPerm) "No calendar connected" else "No events on this day",
                        color = CrestTokens.TextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        if (!hasCalendarPerm) "Grant system calendar permission to view device events or add an event above."
                        else "Tap + Add event to schedule something.",
                        color = CrestTokens.TextSecondary,
                        fontSize = 10.5.sp,
                        textAlign = TextAlign.Center
                    )
                    if (!hasCalendarPerm) {
                        Spacer(Modifier.height(8.dp))
                        CrestPrimaryButton("Connect Calendar", onClick = {
                            if (permLauncher != null) permLauncher.launch(Manifest.permission.READ_CALENDAR)
                            else launchOverlayHubAction(context, HubToolId.CALENDAR, HubOverlayAction.REQUEST_CALENDAR_PERMISSION, onCollapse)
                        })
                    }
                }
            } else {
                dayLocalEvents.forEach { ev ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(CrestTokens.ToggleGreen))
                        Text(ev.title, color = CrestTokens.TextPrimary, fontSize = 12.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(ev.timeLabel, color = CrestTokens.TextSecondary, fontSize = 10.5.sp)
                        IconButton(onClick = {
                            scope.launch {
                                hub.settingsRepository.update { s ->
                                    s.copy(localCalendarEvents = s.localCalendarEvents.filterNot { it.id == ev.id })
                                }
                            }
                        }, modifier = Modifier.size(22.dp)) {
                            Icon(Icons.Rounded.Close, null, tint = CrestTokens.TextMuted, modifier = Modifier.size(13.dp))
                        }
                    }
                }
                daySysEvents.forEach { ev ->
                    val dt = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(ev.startMs))
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(CrestTokens.AccentBlue))
                        Text(ev.title, color = CrestTokens.TextPrimary, fontSize = 12.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(if (ev.allDay) "All day" else dt, color = CrestTokens.TextSecondary, fontSize = 10.5.sp)
                    }
                }
            }
        }
    }
}

/**
 * Pure Notices tab — matches Crest video (`03:06`-`03:08`):
 * Shows ONLY Notifications (or clean `"No notices"` empty state). NO Calendar, NO extra chips!
 */
@Composable
fun NoticesToolTab(
    hub: ToolHubManager,
    uiState: IslandUiState,
    isPinned: Boolean,
    onTogglePin: () -> Unit,
    onOpenSettings: () -> Unit,
    onCollapse: () -> Unit
) {
    val palette = LocalCrestPalette.current
    var replyTargetKey by remember { mutableStateOf<String?>(null) }
    var replyText by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        CrestActionHeader(
            title = "Notices",
            subtitle = if (uiState.notifications.isEmpty()) null else "${uiState.notifications.size} notifications",
            isPinned = isPinned,
            onTogglePin = onTogglePin,
            onOpenSettings = onOpenSettings,
            onCollapse = onCollapse,
            leadingExtra = if (uiState.notifications.isNotEmpty()) {
                {
                    CrestChip("Clear all", false, onClick = { hub.coordinator.clearAllNotifications() })
                    Spacer(Modifier.width(4.dp))
                }
            } else null
        )

        if (!uiState.settings.liveNoticesEnabled) {
            CrestCard {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(Icons.Rounded.NotificationsNone, null, tint = palette.textMuted, modifier = Modifier.size(28.dp))
                    Spacer(Modifier.height(6.dp))
                    Text("Live notices paused", color = palette.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(2.dp))
                    Text("Enable Live notices in Settings → Notices to view notifications here.", color = palette.textSecondary, fontSize = 11.sp, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(8.dp))
                    CrestPrimaryButton("Open Settings", onClick = onOpenSettings)
                }
            }
        } else if (uiState.notifications.isEmpty()) {
            CrestCard {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 46.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(Icons.Rounded.NotificationsNone, null, tint = palette.textSecondary, modifier = Modifier.size(30.dp))
                    Spacer(Modifier.height(8.dp))
                    Text("No notices", color = palette.textPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(3.dp))
                    Text(
                        "New notices appear here until cleared.",
                        color = palette.textSecondary,
                        fontSize = 11.5.sp,
                        textAlign = TextAlign.Center
                    )
                }
            }
        } else {
            uiState.notifications.take(20).forEach { n ->
                val timeStr = remember(n.timestampMs) {
                    SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(n.timestampMs))
                }
                CrestCard(padding = PaddingValues(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(n.appName, color = palette.accentBlue, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        Text("• $timeStr", color = palette.textMuted, fontSize = 10.sp)
                        Spacer(Modifier.weight(1f))
                        if (!n.otpCode.isNullOrBlank()) {
                            CrestChip("Copy ${n.otpCode}", true, onClick = {
                                hub.copyPlainText("OTP Code", n.otpCode)
                            })
                        }
                        if (n.hasReplyAction) {
                            IconButton(onClick = {
                                replyTargetKey = if (replyTargetKey == n.key) null else n.key
                                replyText = ""
                            }, modifier = Modifier.size(24.dp)) {
                                Icon(Icons.Rounded.Reply, "Reply", tint = palette.textPrimary, modifier = Modifier.size(14.dp))
                            }
                        }
                        IconButton(onClick = {
                            hub.copyPlainText(n.title, "${n.title}\n${n.text}")
                        }, modifier = Modifier.size(24.dp)) {
                            Icon(Icons.Rounded.ContentCopy, "Copy", tint = palette.textSecondary, modifier = Modifier.size(13.dp))
                        }
                        IconButton(onClick = { hub.coordinator.dismissNotification(n.key) }, modifier = Modifier.size(24.dp)) {
                            Icon(Icons.Rounded.Close, "Dismiss", tint = palette.textMuted, modifier = Modifier.size(14.dp))
                        }
                    }
                    Spacer(Modifier.height(3.dp))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                hub.coordinator.openNotification(n.key)
                                onCollapse()
                            }
                    ) {
                        if (n.title.isNotBlank()) {
                            Text(n.title, color = palette.textPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                        if (n.text.isNotBlank()) {
                            Text(n.text, color = palette.textSecondary, fontSize = 11.5.sp, maxLines = 4, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    if (replyTargetKey == n.key) {
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            CrestInputField(replyText, { replyText = it }, "Reply to ${n.appName}...", modifier = Modifier.weight(1f))
                            IconButton(onClick = {
                                if (hub.coordinator.sendInlineReply(n.key, replyText)) {
                                    replyTargetKey = null
                                    replyText = ""
                                }
                            }, modifier = Modifier.size(30.dp)) {
                                Icon(Icons.AutoMirrored.Rounded.Send, "Send", tint = palette.toggleGreen, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun CaptureToolTab(
    hub: ToolHubManager,
    isPinned: Boolean,
    onTogglePin: () -> Unit,
    onOpenSettings: () -> Unit,
    onCollapse: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val captures by hub.captureManager.captures.collectAsState()
    val isRec by hub.captureManager.isScreenRecording.collectAsState()
    var filterTab by remember { mutableIntStateOf(0) } // 0=All, 1=Screenshots, 2=Videos
    var fps by remember { mutableIntStateOf(30) }
    var includeMic by remember { mutableStateOf(false) }
    var statusMsg by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) { hub.captureManager.refreshCaptures() }

    val hasRegistry = LocalActivityResultRegistryOwner.current != null
    val projRecordLauncher = if (hasRegistry) {
        rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
            val data = res.data
            if (res.resultCode == Activity.RESULT_OK && data != null) {
                hub.captureManager.startScreenRecordingWithProjection(res.resultCode, data, fps = fps, includeMic = includeMic)
                statusMsg = "Screen recording started ($fps fps)"
            }
        }
    } else null
    val projShotLauncher = if (hasRegistry) {
        rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
            val data = res.data
            if (res.resultCode == Activity.RESULT_OK && data != null) {
                hub.captureManager.takeOneShotProjectionScreenshot(res.resultCode, data) { _, msg ->
                    statusMsg = msg
                }
            }
        }
    } else null

    val takeShot: (Long) -> Unit = { delayMs ->
        scope.launch {
            if (delayMs > 0L) {
                statusMsg = "Capturing in ${delayMs / 1000}s..."
                delay(delayMs)
            }
            hub.captureManager.takeInstantAccessibilityScreenshot { ok, msg ->
                if (ok) {
                    statusMsg = "Saved $msg"
                } else if (msg == "NEEDS_PROJECTION") {
                    if (projShotLauncher != null) {
                        val mpm = context.getSystemService(MediaProjectionManager::class.java)
                        mpm?.createScreenCaptureIntent()?.let { projShotLauncher.launch(it) }
                    } else {
                        statusMsg = "Enable Accessibility Service or capture from Hub in app."
                    }
                } else {
                    statusMsg = msg
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        CrestActionHeader(
            title = "Capture",
            subtitle = if (isRec) "Recording…" else "${captures.size} items",
            isPinned = isPinned,
            onRefresh = { hub.captureManager.refreshCaptures() },
            onTogglePin = onTogglePin,
            onOpenSettings = onOpenSettings,
            onCollapse = onCollapse
        )

        // Crest two-row Screenshot & Video toolbar (`03:12`)
        CrestCard(padding = PaddingValues(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Screenshot", color = CrestTokens.TextMuted, fontSize = 11.sp, modifier = Modifier.width(68.dp))
                CrestChip("Capture", false, leadingIcon = Icons.Rounded.CameraAlt, onClick = { takeShot(0L) })
                CrestChip("3s Delay", false, leadingIcon = Icons.Rounded.Timer, onClick = { takeShot(3000L) })
            }
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                Text("Video", color = CrestTokens.TextMuted, fontSize = 11.sp, modifier = Modifier.width(68.dp))
                CrestChip("30 fps", fps == 30, onClick = { fps = 30 })
                CrestChip("60 fps", fps == 60, onClick = { fps = 60 })
                CrestChip("Mic", includeMic, leadingIcon = Icons.Rounded.Mic, onClick = { includeMic = !includeMic })
                CrestChip(
                    label = if (isRec) "Stop" else "● Record",
                    selected = !isRec,
                    leadingIcon = if (isRec) Icons.Rounded.Stop else Icons.Rounded.FiberManualRecord,
                    onClick = {
                        if (isRec) {
                            hub.captureManager.stopScreenRecording()
                            statusMsg = "Screen recording saved"
                        } else if (projRecordLauncher != null) {
                            val mpm = context.getSystemService(MediaProjectionManager::class.java)
                            mpm?.createScreenCaptureIntent()?.let { projRecordLauncher.launch(it) }
                        } else {
                            launchOverlayHubAction(context, HubToolId.CAPTURE, HubOverlayAction.START_SCREEN_RECORD, onCollapse, fps = fps, includeMic = includeMic)
                        }
                    }
                )
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            CrestChip("All", filterTab == 0, onClick = { filterTab = 0 })
            CrestChip("Screenshots", filterTab == 1, onClick = { filterTab = 1 })
            CrestChip("Recordings", filterTab == 2, onClick = { filterTab = 2 })
        }

        if (!statusMsg.isNullOrBlank()) {
            Text(statusMsg!!, color = CrestTokens.AccentBlue, fontSize = 11.sp)
        }

        val visible = captures.filter {
            when (filterTab) {
                1 -> !it.isVideo
                2 -> it.isVideo
                else -> true
            }
        }
        if (visible.isEmpty()) {
            CrestCard {
                Column(modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Nothing captured yet", color = CrestTokens.TextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                    Text("Screenshots and recordings show up here.", color = CrestTokens.TextSecondary, fontSize = 11.sp)
                }
            }
        } else {
            visible.take(15).forEach { cap ->
                val thumb by produceState<ImageBitmap?>(initialValue = null, cap.path) {
                    if (!cap.isVideo) {
                        value = withContext(Dispatchers.IO) {
                            runCatching {
                                val opts = BitmapFactory.Options().apply { inSampleSize = 6 }
                                BitmapFactory.decodeFile(cap.path, opts)?.asImageBitmap()
                            }.getOrNull()
                        }
                    }
                }
                CrestCard(padding = PaddingValues(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (thumb != null) {
                            Image(thumb!!, null, contentScale = ContentScale.Crop, modifier = Modifier.size(40.dp).clip(RoundedCornerShape(8.dp)))
                        } else {
                            Box(
                                modifier = Modifier.size(40.dp).clip(RoundedCornerShape(8.dp)).background(CrestTokens.CardElevated),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(if (cap.isVideo) Icons.Rounded.Videocam else Icons.Rounded.CameraAlt, null, tint = CrestTokens.TextSecondary, modifier = Modifier.size(18.dp))
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(cap.name, color = CrestTokens.TextPrimary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(formatByteCount(cap.sizeBytes), color = CrestTokens.TextMuted, fontSize = 10.sp)
                        }
                        IconButton(onClick = {
                            runCatching {
                                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", File(cap.path))
                                val i = Intent(Intent.ACTION_VIEW).apply {
                                    setDataAndType(uri, if (cap.isVideo) "video/mp4" else "image/png")
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                                context.startActivity(i)
                                onCollapse()
                            }
                        }, modifier = Modifier.size(26.dp)) {
                            Icon(Icons.Rounded.OpenInNew, "Open", tint = CrestTokens.TextSecondary, modifier = Modifier.size(14.dp))
                        }
                        IconButton(
                            onClick = { hub.captureManager.shareFile(cap.path, if (cap.isVideo) "video/mp4" else "image/png") },
                            modifier = Modifier.size(26.dp)
                        ) {
                            Icon(Icons.Rounded.Share, null, tint = CrestTokens.TextPrimary, modifier = Modifier.size(14.dp))
                        }
                        IconButton(onClick = { hub.captureManager.deleteCapture(cap.path) }, modifier = Modifier.size(26.dp)) {
                            Icon(Icons.Rounded.Delete, null, tint = CrestTokens.TextMuted, modifier = Modifier.size(14.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun RecorderToolTab(
    hub: ToolHubManager,
    isPinned: Boolean,
    onTogglePin: () -> Unit,
    onOpenSettings: () -> Unit,
    onCollapse: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val recs by hub.captureManager.recordings.collectAsState()
    val isRec by hub.captureManager.isAudioRecording.collectAsState()
    val isPaused by hub.captureManager.isAudioPaused.collectAsState()
    val elapsedMs by hub.captureManager.audioElapsedMs.collectAsState()
    val amp by hub.captureManager.audioAmplitude.collectAsState()
    val playingPath by hub.captureManager.playingRecordingPath.collectAsState()
    val hasMic = hasRuntimePermission(context, Manifest.permission.RECORD_AUDIO)
    var renameTargetPath by remember { mutableStateOf<String?>(null) }
    var renameText by remember { mutableStateOf("") }
    var aiStatus by remember { mutableStateOf<String?>(null) }

    val hasRegistry = LocalActivityResultRegistryOwner.current != null
    val micPermLauncher = if (hasRegistry) {
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    } else null

    LaunchedEffect(Unit) { hub.captureManager.refreshRecordings() }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        CrestActionHeader(
            title = "Recorder",
            subtitle = if (isRec) (if (isPaused) "Paused" else "Live") else "${recs.size} files",
            isPinned = isPinned,
            onRefresh = { hub.captureManager.refreshRecordings() },
            onTogglePin = onTogglePin,
            onOpenSettings = onOpenSettings,
            onCollapse = onCollapse
        )

        // Controls row matching Crest Recorder (`03:18`)
        CrestCard(padding = PaddingValues(10.dp)) {
            if (isRec) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(if (isPaused) CrestTokens.AccentAmber else CrestTokens.AccentRed)
                    )
                    Text(formatDurationShort(elapsedMs), color = CrestTokens.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    LinearProgressIndicator(
                        progress = { amp.coerceIn(0.05f, 1f) },
                        modifier = Modifier.weight(1f).height(5.dp).clip(RoundedCornerShape(4.dp)),
                        color = CrestTokens.AccentRed,
                        trackColor = CrestTokens.CardElevated
                    )
                    CrestChip(
                        label = if (isPaused) "Resume" else "Pause",
                        selected = isPaused,
                        leadingIcon = if (isPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                        onClick = { hub.captureManager.pauseOrResumeVoiceRecording() }
                    )
                    CrestPrimaryButton(
                        text = "Stop",
                        containerColor = Color.White,
                        contentColor = Color.Black,
                        onClick = { hub.captureManager.stopVoiceRecording() }
                    )
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        if (hasMic) "Ready to record voice memo" else "Mic permission needed",
                        color = CrestTokens.TextSecondary,
                        fontSize = 11.5.sp
                    )
                    CrestPrimaryButton(
                        text = if (!hasMic) "Grant Mic" else "● Record",
                        onClick = {
                            if (!hasMic) {
                                if (micPermLauncher != null) micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                else launchOverlayHubAction(context, HubToolId.RECORDER, HubOverlayAction.REQUEST_MIC_PERMISSION, onCollapse)
                            } else {
                                hub.captureManager.startVoiceRecording()
                            }
                        }
                    )
                }
            }
        }

        if (renameTargetPath != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                CrestInputField(renameText, { renameText = it }, "New filename", modifier = Modifier.weight(1f))
                CrestPrimaryButton("Rename", onClick = {
                    hub.captureManager.renameRecording(renameTargetPath!!, renameText)
                    renameTargetPath = null
                    renameText = ""
                })
            }
        }

        if (!aiStatus.isNullOrBlank()) {
            Text(aiStatus!!, color = CrestTokens.AccentBlue, fontSize = 11.sp)
        }

        recs.forEach { rec ->
            val playing = playingPath == rec.path
            CrestCard(padding = PaddingValues(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    IconButton(onClick = { hub.captureManager.togglePlayback(rec.path) }, modifier = Modifier.size(30.dp)) {
                        Icon(if (playing) Icons.Rounded.Stop else Icons.Rounded.PlayArrow, null, tint = CrestTokens.TextPrimary)
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(rec.name, color = CrestTokens.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        Text("${formatDurationShort(rec.durationMs)} • ${formatByteCount(rec.sizeBytes)}", color = CrestTokens.TextMuted, fontSize = 10.sp)
                    }
                    IconButton(onClick = {
                        renameTargetPath = rec.path
                        renameText = rec.name.substringBeforeLast('.')
                    }, modifier = Modifier.size(26.dp)) {
                        Icon(Icons.Rounded.Edit, null, tint = CrestTokens.TextSecondary, modifier = Modifier.size(14.dp))
                    }
                    IconButton(onClick = { hub.captureManager.shareFile(rec.path, "audio/mp4") }, modifier = Modifier.size(26.dp)) {
                        Icon(Icons.Rounded.Share, null, tint = CrestTokens.TextSecondary, modifier = Modifier.size(14.dp))
                    }
                    IconButton(onClick = { hub.captureManager.deleteRecording(rec.path) }, modifier = Modifier.size(26.dp)) {
                        Icon(Icons.Rounded.Delete, null, tint = CrestTokens.TextMuted, modifier = Modifier.size(14.dp))
                    }
                }
                Spacer(Modifier.height(4.dp))
                CrestChip(
                    label = "Transcribe (Whisper)",
                    selected = false,
                    leadingIcon = Icons.Rounded.AutoAwesome,
                    onClick = {
                        aiStatus = "Transcribing ${rec.name}..."
                        scope.launch {
                            val res = hub.aiEngine.transcribeAudioFile(File(rec.path))
                            if (res.isSuccess) {
                                val tr = res.getOrThrow()
                                hub.captureManager.saveTranscriptForRecording(rec.path, tr)
                                aiStatus = "Transcript saved"
                            } else {
                                aiStatus = res.exceptionOrNull()?.message
                            }
                        }
                    }
                )
                if (!rec.transcript.isNullOrBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(rec.transcript, color = CrestTokens.TextSecondary, fontSize = 11.sp)
                }
            }
        }
    }
}

@Composable
fun ScreenTimeToolTab(
    hub: ToolHubManager,
    isPinned: Boolean,
    onTogglePin: () -> Unit,
    onOpenSettings: () -> Unit,
    onCollapse: () -> Unit
) {
    val context = LocalContext.current
    val hasPerm = hub.screenTimeRepo.hasUsageStatsPermission()
    var totalMs by remember { mutableStateOf(0L) }
    var rows by remember { mutableStateOf<List<ScreenTimeAppRow>>(emptyList()) }
    var hourlyBuckets by remember { mutableStateOf(List(24) { 0f }) }

    LaunchedEffect(hasPerm) {
        if (hasPerm) {
            val (tot, list) = hub.screenTimeRepo.loadDailyScreenTime()
            totalMs = tot
            rows = list
            hourlyBuckets = hub.screenTimeRepo.loadHourlyActivityBuckets()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        CrestActionHeader(
            title = "Screen Time",
            subtitle = if (hasPerm) "Today: ${formatDurationShort(totalMs)}" else "Permission needed",
            isPinned = isPinned,
            onTogglePin = onTogglePin,
            onOpenSettings = onOpenSettings,
            onCollapse = onCollapse
        )

        // 24-Hour timeline bar (`03:42` Crest aesthetic)
        CrestCard(padding = PaddingValues(10.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Today", color = CrestTokens.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                if (hasPerm) {
                    val hrs = totalMs / 3_600_000L
                    val mins = (totalMs % 3_600_000L) / 60_000L
                    Text("${hrs}h ${mins}m", color = CrestTokens.AccentAmber, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(22.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(CrestTokens.CardElevated),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(1.dp)
            ) {
                hourlyBuckets.forEach { frac ->
                    val hFrac = frac.coerceIn(0.08f, 1f)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(if (frac > 0.01f) hFrac else 0.08f)
                            .background(if (frac > 0.01f) CrestTokens.AccentAmber else CrestTokens.SliderTrack)
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                listOf("0", "6", "12", "18", "24").forEach { lbl ->
                    Text(lbl, color = CrestTokens.TextMuted, fontSize = 9.5.sp)
                }
            }
        }

        if (!hasPerm) {
            CrestCard {
                Column(modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Rounded.HourglassEmpty, null, tint = CrestTokens.TextMuted, modifier = Modifier.size(24.dp))
                    Spacer(Modifier.height(6.dp))
                    Text("Screen Time is off", color = CrestTokens.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Text("Grant Usage Access in Android Settings to see daily app breakdown.", color = CrestTokens.TextSecondary, fontSize = 11.sp, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(8.dp))
                    CrestPrimaryButton("Turn on", onClick = {
                        onCollapse()
                        runCatching {
                            context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        }
                    })
                }
            }
        } else {
            val topMs = rows.maxOfOrNull { it.foregroundMs }?.coerceAtLeast(1L) ?: 1L
            rows.forEach { r ->
                val min = (r.foregroundMs / 60_000L).coerceAtLeast(1L)
                val iconBmp = rememberAppIconBitmap(r.packageName)
                CrestCard(padding = PaddingValues(10.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (iconBmp != null) {
                            Image(iconBmp, null, modifier = Modifier.size(22.dp).clip(RoundedCornerShape(6.dp)))
                        }
                        Text(r.appName, color = CrestTokens.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f), maxLines = 1)
                        Text("${min}m", color = CrestTokens.TextSecondary, fontSize = 11.5.sp)
                    }
                    Spacer(Modifier.height(5.dp))
                    LinearProgressIndicator(
                        progress = { (r.foregroundMs.toFloat() / topMs).coerceIn(0.05f, 1f) },
                        modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(4.dp)),
                        color = CrestTokens.AccentAmber,
                        trackColor = CrestTokens.CardElevated
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WallpapersToolTab(
    hub: ToolHubManager,
    uiState: IslandUiState,
    isPinned: Boolean,
    onTogglePin: () -> Unit,
    onOpenSettings: () -> Unit,
    onCollapse: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var subTab by remember { mutableIntStateOf(0) } // 0=Collection, 1=Your folder
    var status by remember { mutableStateOf<String?>(null) }
    var localItems by remember { mutableStateOf<List<WallpaperItemUi>>(emptyList()) }
    var selectedId by remember { mutableStateOf(hub.wallpaperController.curatedWallpapers.firstOrNull()?.id) }

    val hasRegistry = LocalActivityResultRegistryOwner.current != null
    val folderPicker = if (hasRegistry) {
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            if (uri != null) {
                runCatching {
                    context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                scope.launch { hub.settingsRepository.update { it.copy(wallpaperFolderUri = uri.toString()) } }
            }
        }
    } else null

    LaunchedEffect(uiState.settings.wallpaperFolderUri) {
        val uriStr = uiState.settings.wallpaperFolderUri
        if (uriStr.isNotBlank()) {
            val tree = runCatching { DocumentFile.fromTreeUri(context, Uri.parse(uriStr)) }.getOrNull()
            localItems = tree?.listFiles()?.filter { it.isFile && it.type?.startsWith("image/") == true }
                ?.take(15)
                ?.mapIndexed { i, doc ->
                    WallpaperItemUi(
                        id = "local_$i",
                        title = doc.name ?: "Photo $i",
                        photographer = "Your Folder",
                        sourceUrlOrPath = doc.uri.toString(),
                        isLocalFile = true,
                        previewColorHex = 0xFF1F2937
                    )
                }.orEmpty()
        }
    }

    val curated = hub.wallpaperController.curatedWallpapers
    val visibleWalls = if (subTab == 0) curated else localItems
    val selectedWall = (curated + localItems).firstOrNull { it.id == selectedId } ?: visibleWalls.firstOrNull()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        CrestActionHeader(
            title = "Wallpapers",
            subtitle = "${curated.size + localItems.size} ready",
            isPinned = isPinned,
            onTogglePin = onTogglePin,
            onOpenSettings = onOpenSettings,
            onCollapse = onCollapse
        )

        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically, modifier = Modifier.horizontalScroll(rememberScrollState())) {
            CrestChip("Collection", subTab == 0, onClick = { subTab = 0 })
            CrestChip("Your folder", subTab == 1, onClick = { subTab = 1 })
            CrestChip("Folder...", uiState.settings.wallpaperFolderUri.isNotBlank(), leadingIcon = Icons.Rounded.Folder, onClick = {
                if (folderPicker != null) folderPicker.launch(null)
                else launchOverlayHubAction(context, HubToolId.WALLPAPERS, HubOverlayAction.PICK_WALLPAPER_FOLDER, onCollapse)
            })
        }

        // Visual thumbnail grid (`03:48` Crest gallery aesthetic)
        if (visibleWalls.isEmpty()) {
            CrestCard {
                Column(modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("No folder images selected", color = CrestTokens.TextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.height(6.dp))
                    CrestPrimaryButton("Pick Photo Folder", onClick = {
                        if (folderPicker != null) folderPicker.launch(null)
                        else launchOverlayHubAction(context, HubToolId.WALLPAPERS, HubOverlayAction.PICK_WALLPAPER_FOLDER, onCollapse)
                    })
                }
            }
        } else {
            visibleWalls.chunked(3).forEach { rowWalls ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    rowWalls.forEach { wall ->
                        val isSel = selectedWall?.id == wall.id
                        val thumb by produceState<ImageBitmap?>(initialValue = null, wall.id, wall.sourceUrlOrPath) {
                            value = withContext(Dispatchers.IO) {
                                runCatching {
                                    hub.wallpaperController.renderWallpaperBitmap(wall, 160, 240, WallpaperFitMode.FILL).asImageBitmap()
                                }.getOrNull()
                            }
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(64.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(wall.previewColorHex))
                                .border(
                                    width = if (isSel) 2.dp else 1.dp,
                                    color = if (isSel) CrestTokens.ActivePillBg else CrestTokens.BorderDark,
                                    shape = RoundedCornerShape(10.dp)
                                )
                                .clickable { selectedId = wall.id }
                        ) {
                            if (thumb != null) {
                                Image(thumb!!, wall.title, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize())
                            }
                            Text(
                                wall.title,
                                color = Color.White,
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .background(Color.Black.copy(alpha = 0.45f))
                                    .padding(horizontal = 5.dp, vertical = 2.dp)
                            )
                        }
                    }
                    repeat(3 - rowWalls.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }

        if (selectedWall != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                CrestPrimaryButton("Set Home", onClick = {
                    scope.launch {
                        val r = hub.wallpaperController.applyWallpaper(selectedWall, WallpaperManager.FLAG_SYSTEM, uiState.settings.wallpaperFitMode)
                        status = if (r.isSuccess) "Applied ${selectedWall.title} to Home" else "Failed: ${r.exceptionOrNull()?.message}"
                    }
                }, modifier = Modifier.weight(1f))
                CrestChip("Lock", false, onClick = {
                    scope.launch {
                        val r = hub.wallpaperController.applyWallpaper(selectedWall, WallpaperManager.FLAG_LOCK, uiState.settings.wallpaperFitMode)
                        status = if (r.isSuccess) "Applied to Lock Screen" else "Failed"
                    }
                })
                CrestChip("Both", true, onClick = {
                    scope.launch {
                        val r = hub.wallpaperController.applyWallpaper(
                            selectedWall,
                            WallpaperManager.FLAG_SYSTEM or WallpaperManager.FLAG_LOCK,
                            uiState.settings.wallpaperFitMode
                        )
                        status = if (r.isSuccess) "Applied to Home & Lock" else "Failed"
                    }
                })
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
            WallpaperFitMode.entries.forEach { fit ->
                CrestChip(fit.name, uiState.settings.wallpaperFitMode == fit, onClick = {
                    scope.launch { hub.settingsRepository.update { it.copy(wallpaperFitMode = fit) } }
                })
            }
            WallpaperAutoSchedule.entries.forEach { sched ->
                CrestChip("Auto: ${sched.name}", uiState.settings.wallpaperAutoSchedule == sched, onClick = {
                    hub.updateWallpaperSchedule(sched)
                })
            }
        }

        if (!status.isNullOrBlank()) {
            Text(status!!, color = CrestTokens.ToggleGreen, fontSize = 11.sp)
        }
    }
}
