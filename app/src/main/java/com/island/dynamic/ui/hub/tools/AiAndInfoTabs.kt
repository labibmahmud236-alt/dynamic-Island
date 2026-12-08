package com.island.dynamic.ui.hub.tools

import androidx.compose.foundation.background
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
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.mlkit.nl.translate.TranslateLanguage
import com.island.dynamic.domain.model.IslandUiState
import com.island.dynamic.tools.hub.ToolHubManager
import com.island.dynamic.ui.hub.CrestActionHeader
import com.island.dynamic.ui.hub.CrestCard
import com.island.dynamic.ui.hub.CrestChip
import com.island.dynamic.ui.hub.CrestInputField
import com.island.dynamic.ui.hub.CrestIosSwitch
import com.island.dynamic.ui.hub.CrestPrimaryButton
import com.island.dynamic.ui.hub.CrestTokens
import com.island.dynamic.ui.hub.LocalCrestPalette
import kotlinx.coroutines.launch
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AskAiToolTab(
    hub: ToolHubManager,
    uiState: IslandUiState,
    isPinned: Boolean,
    onTogglePin: () -> Unit,
    onOpenSettings: () -> Unit,
    onCollapse: () -> Unit
) {
    val palette = LocalCrestPalette.current
    val scope = rememberCoroutineScope()
    val messages by hub.aiEngine.chatFlow.collectAsState(initial = emptyList())
    val isStreaming by hub.aiEngine.isStreaming.collectAsState()
    val partial by hub.aiEngine.streamingPartialText.collectAsState()
    val lastErr by hub.aiEngine.lastError.collectAsState()
    var prompt by remember { mutableStateOf("") }
    var clipHint by remember { mutableStateOf<String?>(null) }
    val hasKey = hub.aiEngine.hasActiveApiKey()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        CrestActionHeader(
            title = "Ask",
            subtitle = "${uiState.settings.aiProvider.displayName} • ${uiState.settings.aiModel}",
            isPinned = isPinned,
            onRefresh = { scope.launch { hub.aiEngine.clearChat() } },
            onTogglePin = onTogglePin,
            onOpenSettings = onOpenSettings,
            onCollapse = onCollapse
        )

        if (!hasKey) {
            CrestCard(
                containerColor = palette.accentAmber.copy(alpha = 0.14f),
                borderColor = palette.accentAmber.copy(alpha = 0.5f),
                modifier = Modifier.clickable(onClick = onOpenSettings)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.WarningAmber, null, tint = palette.accentAmber, modifier = Modifier.size(16.dp))
                    Text(
                        "Add API key for ${uiState.settings.aiProvider.displayName} in Settings → AI to start chatting.",
                        color = palette.textPrimary,
                        fontSize = 11.sp
                    )
                }
            }
        }

        if (messages.isEmpty() && !isStreaming) {
            // Centered Crest Ask empty state (`02:12`)
            CrestCard(padding = PaddingValues(14.dp)) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        "Ask anything or use the clipboard",
                        color = palette.textSecondary,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(
                            "Summarize" to "Summarize this concisely:\n",
                            "Rephrase" to "Rephrase this clearly:\n",
                            "To English" to "Translate into natural English:\n",
                            "বাংলায়" to "Translate into natural Bangla:\n"
                        ).forEach { (chipLabel, prefix) ->
                            CrestChip(
                                label = chipLabel,
                                selected = false,
                                leadingIcon = Icons.Rounded.AutoAwesome,
                                onClick = {
                                    val clip = hub.currentClipboardText()
                                    if (clip.isNotBlank()) {
                                        clipHint = null
                                        if (hasKey) {
                                            scope.launch { hub.aiEngine.sendPrompt(prefix + clip) }
                                        } else {
                                            prompt = prefix + clip
                                        }
                                    } else {
                                        prompt = prefix
                                        clipHint = "Clipboard empty — type or paste text below"
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }

        if (!clipHint.isNullOrBlank()) {
            Text(clipHint!!, color = palette.textMuted, fontSize = 10.5.sp)
        }

        if (!lastErr.isNullOrBlank()) {
            CrestCard(containerColor = palette.accentRed.copy(alpha = 0.14f), borderColor = palette.accentRed.copy(alpha = 0.5f)) {
                Text(lastErr!!, color = palette.accentRed, fontSize = 11.5.sp)
            }
        }

        if (isStreaming && partial.isNotBlank()) {
            CrestCard(borderColor = palette.accentBlue.copy(alpha = 0.5f)) {
                Text("Streaming…", color = palette.accentBlue, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(4.dp))
                Text(partial, color = palette.textPrimary, fontSize = 12.sp)
            }
        }

        messages.take(16).forEach { msg ->
            val isUser = msg.role == "user"
            CrestCard(
                containerColor = if (isUser) palette.cardElevated else palette.card,
                padding = PaddingValues(10.dp)
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (isUser) "You" else msg.model.ifBlank { "Assistant" },
                        color = if (isUser) palette.accentBlue else palette.toggleGreen,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Icon(
                        Icons.Rounded.ContentCopy,
                        "Copy",
                        tint = palette.textSecondary,
                        modifier = Modifier
                            .size(14.dp)
                            .clickable { hub.copyPlainText("AI Reply", msg.content) }
                    )
                }
                Spacer(Modifier.height(3.dp))
                Text(msg.content, color = palette.textPrimary, fontSize = 12.sp)
            }
        }

        // Bottom rounded input capsule (`02:12`)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            CrestInputField(
                value = prompt,
                onValueChange = { prompt = it; clipHint = null },
                placeholder = "Ask anything...",
                modifier = Modifier.weight(1f),
                trailing = {
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(CircleShape)
                            .background(if (!isStreaming && prompt.isNotBlank()) palette.activePillBg else palette.sliderTrack)
                            .clickable(enabled = !isStreaming && prompt.isNotBlank()) {
                                val q = prompt
                                prompt = ""
                                scope.launch { hub.aiEngine.sendPrompt(q) }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.AutoMirrored.Rounded.Send,
                            "Send",
                            tint = if (!isStreaming && prompt.isNotBlank()) palette.activePillFg else palette.textMuted,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            )
        }
    }
}

@Composable
fun AiUsageToolTab(
    hub: ToolHubManager,
    isPinned: Boolean,
    onTogglePin: () -> Unit,
    onOpenSettings: () -> Unit,
    onCollapse: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val palette = LocalCrestPalette.current
    val summaries by hub.aiEngine.usageSummariesFlow.collectAsState(initial = emptyList())
    val liveCredits = remember { mutableStateMapOf<String, String>() }

    LaunchedEffect(Unit) {
        listOf("OPENROUTER", "DEEPSEEK").forEach { id ->
            hub.aiEngine.fetchLiveProviderCreditNote(id)?.let { liveCredits[id] = it }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        CrestActionHeader(
            title = "AI Usage",
            subtitle = "Tokens & provider balances",
            isPinned = isPinned,
            onRefresh = {
                scope.launch {
                    listOf("OPENROUTER", "DEEPSEEK").forEach { id ->
                        hub.aiEngine.fetchLiveProviderCreditNote(id)?.let { liveCredits[id] = it }
                    }
                }
            },
            onTogglePin = onTogglePin,
            onOpenSettings = onOpenSettings,
            onCollapse = onCollapse
        )

        // Multi-column provider cards (`02:18`)
        summaries.chunked(2).forEach { pair ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                pair.forEach { card ->
                    CrestCard(padding = PaddingValues(10.dp), modifier = Modifier.weight(1f)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text(card.displayName, color = palette.textPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                            CrestIosSwitch(
                                checked = card.enabled,
                                onCheckedChange = { enable ->
                                    scope.launch {
                                        hub.settingsRepository.update { s ->
                                            val next = s.aiUsageEnabledProviders.toMutableList()
                                            if (enable && card.providerId !in next) next.add(card.providerId)
                                            else if (!enable) next.remove(card.providerId)
                                            s.copy(aiUsageEnabledProviders = next)
                                        }
                                    }
                                }
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            liveCredits[card.providerId] ?: card.note,
                            color = palette.textSecondary,
                            fontSize = 10.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (card.enabled) {
                            Spacer(Modifier.height(5.dp))
                            Text("Today: ${card.todayTokens} tok", color = palette.accentBlue, fontSize = 10.5.sp, fontWeight = FontWeight.Medium)
                            Text("7d: ${card.sevenDaysTokens} tok ($${String.format(Locale.US, "%.3f", card.sevenDaysCostUsd)})", color = palette.textMuted, fontSize = 10.sp)
                        }
                        if (card.note.contains("Needs API key")) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "Add key →",
                                color = palette.accentAmber,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.clickable(onClick = onOpenSettings)
                            )
                        }
                    }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
fun WeatherToolTab(
    hub: ToolHubManager,
    uiState: IslandUiState,
    isPinned: Boolean,
    onTogglePin: () -> Unit,
    onOpenSettings: () -> Unit,
    onCollapse: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val state by hub.weatherRepo.weatherState.collectAsState()
    val suggestions by hub.weatherRepo.citySuggestions.collectAsState()
    var cityQuery by remember { mutableStateOf("") }
    val useC = uiState.settings.weatherUseCelsius

    LaunchedEffect(Unit) {
        if (state.tempC == null && !state.isLoading) hub.weatherRepo.refreshWeather()
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        CrestActionHeader(
            title = "Weather",
            subtitle = state.cityName,
            isPinned = isPinned,
            onRefresh = { hub.weatherRepo.refreshWeather() },
            onTogglePin = onTogglePin,
            onOpenSettings = onOpenSettings,
            onCollapse = onCollapse
        )

        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            CrestInputField(
                value = cityQuery,
                onValueChange = {
                    cityQuery = it
                    hub.weatherRepo.searchCity(it)
                },
                placeholder = "Search city (e.g. Dhaka, London)...",
                modifier = Modifier.weight(1f)
            )
            CrestChip(if (useC) "°C" else "°F", true, onClick = {
                scope.launch { hub.settingsRepository.update { it.copy(weatherUseCelsius = !useC) } }
            })
            CrestChip("GPS", uiState.settings.weatherAutoLocation, leadingIcon = Icons.Rounded.MyLocation, onClick = {
                scope.launch {
                    hub.settingsRepository.update { it.copy(weatherAutoLocation = !it.weatherAutoLocation) }
                    hub.weatherRepo.refreshWeather()
                }
            })
        }

        if (suggestions.isNotEmpty()) {
            CrestCard(padding = PaddingValues(8.dp)) {
                suggestions.forEach { (label, lat, lon) ->
                    Text(
                        label,
                        color = CrestTokens.AccentBlue,
                        fontSize = 12.sp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                hub.weatherRepo.selectCity(label, lat, lon)
                                cityQuery = ""
                            }
                            .padding(vertical = 4.dp)
                    )
                }
            }
        }

        CrestCard {
            val tDisplay = state.tempC?.let {
                if (useC) "${String.format(Locale.US, "%.1f", it)}°C"
                else "${String.format(Locale.US, "%.1f", it * 9.0 / 5.0 + 32.0)}°F"
            } ?: "--"
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column {
                    Text(tDisplay, color = CrestTokens.TextPrimary, fontSize = 30.sp, fontWeight = FontWeight.Bold)
                    Text(state.conditionText, color = CrestTokens.TextSecondary, fontSize = 13.sp)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text("Rain ${state.rainChancePct}% • Hum ${state.humidityPct}%", color = CrestTokens.TextSecondary, fontSize = 11.sp)
                    Text("Wind ${state.windKmh.toInt()} km/h", color = CrestTokens.TextSecondary, fontSize = 11.sp)
                    Text("☀ ${state.sunriseTime}  ☾ ${state.sunsetTime}", color = CrestTokens.TextMuted, fontSize = 10.5.sp)
                }
            }
            if (!state.error.isNullOrBlank()) {
                Spacer(Modifier.height(4.dp))
                Text("Error: ${state.error}", color = CrestTokens.AccentRed, fontSize = 11.sp)
            }
        }

        if (state.daily.isNotEmpty()) {
            CrestCard {
                Text("7-Day Forecast", color = CrestTokens.TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                state.daily.forEach { day ->
                    val lo = if (useC) "${day.tempMinC.toInt()}°" else "${(day.tempMinC * 9 / 5 + 32).toInt()}°"
                    val hi = if (useC) "${day.tempMaxC.toInt()}°" else "${(day.tempMaxC * 9 / 5 + 32).toInt()}°"
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 3.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(day.dateLabel, color = CrestTokens.TextPrimary, fontSize = 11.5.sp, modifier = Modifier.width(56.dp))
                        Text(hub.weatherRepo.describeWmoCode(day.conditionCode), color = CrestTokens.TextSecondary, fontSize = 11.sp, modifier = Modifier.weight(1f))
                        Text("${day.precipProbPct}% rain", color = CrestTokens.AccentBlue, fontSize = 10.5.sp, modifier = Modifier.padding(end = 8.dp))
                        Text("$lo / $hi", color = CrestTokens.TextPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }
    }
}

@Composable
fun TranslateToolTab(
    hub: ToolHubManager,
    isPinned: Boolean,
    onTogglePin: () -> Unit,
    onOpenSettings: () -> Unit,
    onCollapse: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val palette = LocalCrestPalette.current
    val langs = hub.translateManager.supportedLanguages
    var sourceCode by remember { mutableStateOf("auto") }
    var targetCode by remember { mutableStateOf(TranslateLanguage.BENGALI) }
    var inputText by remember { mutableStateOf("") }
    var outputText by remember { mutableStateOf("") }
    var statusText by remember { mutableStateOf<String?>(null) }
    var isWorking by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        CrestActionHeader(
            title = "Translate",
            subtitle = "Offline + Online fallback",
            isPinned = isPinned,
            onTogglePin = onTogglePin,
            onOpenSettings = onOpenSettings,
            onCollapse = onCollapse
        )

        // Language selectors (`04:12`)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val srcName = langs.firstOrNull { it.first == sourceCode }?.second ?: "Detect"
            CrestChip("From: $srcName", true, onClick = {
                val idx = langs.indexOfFirst { it.first == sourceCode }
                sourceCode = langs[(idx + 1) % langs.size].first
            })
            IconButton(
                onClick = {
                    val prevSrc = if (sourceCode == "auto") TranslateLanguage.ENGLISH else sourceCode
                    sourceCode = targetCode
                    targetCode = prevSrc
                    if (outputText.isNotBlank()) inputText = outputText
                },
                modifier = Modifier.size(28.dp)
            ) {
                Icon(Icons.Rounded.SwapHoriz, "Swap", tint = palette.textPrimary)
            }
            langs.filter { it.first != "auto" }.forEach { (code, name) ->
                CrestChip(name, targetCode == code, onClick = { targetCode = code })
            }
        }

        // Split dual-card Input / Output layout matching Crest Translate (`04:12`)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            CrestCard(modifier = Modifier.weight(1f), padding = PaddingValues(9.dp)) {
                CrestInputField(
                    value = inputText,
                    onValueChange = { inputText = it.take(5000) },
                    placeholder = "Type or paste text",
                    singleLine = false,
                    minHeight = 82.dp
                )
                Spacer(Modifier.height(6.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("${inputText.length}/5000", color = palette.textMuted, fontSize = 9.5.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Icon(
                            Icons.Rounded.ContentPaste,
                            "Paste",
                            tint = palette.textSecondary,
                            modifier = Modifier.size(14.dp).clickable {
                                val c = hub.currentClipboardText()
                                if (c.isNotBlank()) inputText = c.take(5000)
                            }
                        )
                        if (inputText.isNotEmpty()) {
                            Icon(
                                Icons.Rounded.Close,
                                "Clear",
                                tint = palette.textMuted,
                                modifier = Modifier.size(14.dp).clickable {
                                    inputText = ""; outputText = ""
                                }
                            )
                        }
                    }
                }
            }

            CrestCard(modifier = Modifier.weight(1f), padding = PaddingValues(9.dp)) {
                Box(modifier = Modifier.fillMaxWidth().height(96.dp).verticalScroll(rememberScrollState())) {
                    if (outputText.isBlank()) {
                        Text("Translation", color = palette.textMuted, fontSize = 12.sp)
                    } else {
                        Text(outputText, color = palette.textPrimary, fontSize = 12.5.sp)
                    }
                }
                Spacer(Modifier.height(6.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = {
                        hub.translateManager.speak(outputText.ifBlank { inputText }, targetCode)
                    }, modifier = Modifier.size(24.dp)) {
                        Icon(Icons.AutoMirrored.Rounded.VolumeUp, "Speak", tint = palette.textSecondary, modifier = Modifier.size(14.dp))
                    }
                    IconButton(onClick = { hub.copyPlainText("Translation", outputText) }, modifier = Modifier.size(24.dp)) {
                        Icon(Icons.Rounded.ContentCopy, "Copy", tint = palette.textSecondary, modifier = Modifier.size(14.dp))
                    }
                }
            }
        }

        CrestPrimaryButton(
            text = if (isWorking) "Translating…" else "Translate",
            enabled = inputText.isNotBlank() && !isWorking,
            onClick = {
                isWorking = true
                statusText = "Translating..."
                scope.launch {
                    val res = hub.translateManager.translateOffline(inputText, sourceCode, targetCode)
                    isWorking = false
                    if (res.isSuccess) {
                        val (translated, detected) = res.getOrThrow()
                        outputText = translated
                        statusText = "Source: $detected"
                    } else {
                        statusText = "Error: ${res.exceptionOrNull()?.message}"
                    }
                }
            },
            modifier = Modifier.fillMaxWidth()
        )

        if (!statusText.isNullOrBlank()) {
            Text(statusText!!, color = palette.textSecondary, fontSize = 10.5.sp)
        }
    }
}

@Composable
fun AgentsToolTab(
    hub: ToolHubManager,
    isPinned: Boolean,
    onTogglePin: () -> Unit,
    onOpenSettings: () -> Unit,
    onCollapse: () -> Unit
) {
    val agents by hub.agentsRepo.agentsFlow.collectAsState(initial = emptyList())
    val palette = LocalCrestPalette.current
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("https://") }
    var showAdd by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        CrestActionHeader(
            title = "Agents",
            subtitle = if (agents.isEmpty()) null else "${agents.size} endpoints",
            isPinned = isPinned,
            onRefresh = { agents.forEach { hub.agentsRepo.checkAgentHealth(it) } },
            onTogglePin = onTogglePin,
            onOpenSettings = onOpenSettings,
            onCollapse = onCollapse,
            leadingExtra = {
                CrestChip(if (showAdd) "Done" else "+ Endpoint", showAdd, onClick = { showAdd = !showAdd })
            }
        )

        if (showAdd) {
            CrestCard {
                CrestInputField(name, { name = it }, "Endpoint / Bot name")
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    CrestInputField(url, { url = it }, "https://...", modifier = Modifier.weight(1f))
                    CrestPrimaryButton("Add", enabled = name.isNotBlank() && url.isNotBlank(), onClick = {
                        hub.agentsRepo.addAgent(name, url)
                        name = ""
                        url = "https://"
                        showAdd = false
                    })
                }
            }
        }

        if (agents.isEmpty() && !showAdd) {
            // Centered Crest Agents card (`03:30`) + Quick Add preset
            CrestCard {
                Column(modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("No sessions", color = palette.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(3.dp))
                    Text(
                        "Add a local or remote webhook/agent endpoint to monitor live status here.",
                        color = palette.textSecondary,
                        fontSize = 11.sp,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(8.dp))
                    CrestChip("+ Add Agent Endpoint", true, onClick = { showAdd = true })
                }
            }
        } else {
            agents.forEach { agent ->
                CrestCard(padding = PaddingValues(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(
                            modifier = Modifier
                                .size(9.dp)
                                .clip(CircleShape)
                                .background(
                                    when (agent.isHealthy) {
                                        true -> palette.toggleGreen
                                        false -> palette.accentRed
                                        null -> palette.textMuted
                                    }
                                )
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(agent.name, color = palette.textPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                            Text(
                                "${agent.lastStatus} (${agent.lastLatencyMs} ms)",
                                color = if (agent.isHealthy == false) palette.accentRed else palette.textSecondary,
                                fontSize = 10.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        CrestChip(
                            label = if (agent.isHealthy == false) "Try again" else "Check",
                            selected = false,
                            leadingIcon = Icons.Rounded.Refresh,
                            onClick = { hub.agentsRepo.checkAgentHealth(agent) }
                        )
                        IconButton(onClick = { hub.agentsRepo.deleteAgent(agent.id) }, modifier = Modifier.size(24.dp)) {
                            Icon(Icons.Rounded.Delete, null, tint = palette.textMuted, modifier = Modifier.size(14.dp))
                        }
                    }
                }
            }
        }
    }
}
