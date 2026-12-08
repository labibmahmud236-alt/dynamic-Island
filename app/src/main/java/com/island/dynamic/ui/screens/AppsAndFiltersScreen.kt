package com.island.dynamic.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.island.dynamic.R
import com.island.dynamic.domain.model.IslandSettings
import com.island.dynamic.ui.state.AppRuleRowItem

private val ACCENT_OPTIONS = listOf<Long?>(null, 0xFF5EEAD4, 0xFF38BDF8, 0xFF22C55E, 0xFFA855F7, 0xFFF43F5E)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppsAndFiltersScreen(
    settings: IslandSettings,
    appRows: List<AppRuleRowItem>,
    searchQuery: String,
    onSearchChange: (String) -> Unit,
    onUpdateAppRule: (com.island.dynamic.domain.model.AppRule) -> Unit,
    onUpdateSettings: ((IslandSettings) -> IslandSettings) -> Unit,
    modifier: Modifier = Modifier
) {
    var keywordDraft by remember { mutableStateOf("") }
    var templateDraft by remember { mutableStateOf("") }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(
                text = stringResource(R.string.apps_title),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
        }

        // DND Schedule
        item {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = stringResource(R.string.dnd_schedule_title),
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp
                            )
                            Text(
                                text = String.format(
                                    "%02d:%02d → %02d:%02d",
                                    settings.dndStartHour,
                                    settings.dndStartMinute,
                                    settings.dndEndHour,
                                    settings.dndEndMinute
                                ),
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Switch(
                            checked = settings.dndScheduleEnabled,
                            onCheckedChange = { c -> onUpdateSettings { it.copy(dndScheduleEnabled = c) } }
                        )
                    }
                    if (settings.dndScheduleEnabled) {
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = false,
                                onClick = {
                                    onUpdateSettings { it.copy(dndStartHour = (it.dndStartHour + 1) % 24) }
                                },
                                label = { Text("Start +1h (${settings.dndStartHour}:00)", fontSize = 11.sp) }
                            )
                            FilterChip(
                                selected = false,
                                onClick = {
                                    onUpdateSettings { it.copy(dndEndHour = (it.dndEndHour + 1) % 24) }
                                },
                                label = { Text("End +1h (${settings.dndEndHour}:00)", fontSize = 11.sp) }
                            )
                        }
                    }
                }
            }
        }

        // Ignored Keywords Filter
        item {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = stringResource(R.string.keyword_filter_title),
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = keywordDraft,
                            onValueChange = { keywordDraft = it },
                            placeholder = { Text("e.g. promotion, otp-spam") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = {
                            val kw = keywordDraft.trim()
                            if (kw.isNotEmpty()) {
                                onUpdateSettings { s ->
                                    s.copy(ignoredKeywords = (s.ignoredKeywords + kw).distinct())
                                }
                                keywordDraft = ""
                            }
                        }) {
                            Icon(Icons.Rounded.Add, contentDescription = null)
                        }
                    }
                    if (settings.ignoredKeywords.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            settings.ignoredKeywords.forEach { kw ->
                                InputChip(
                                    selected = true,
                                    onClick = {
                                        onUpdateSettings { s ->
                                            s.copy(ignoredKeywords = s.ignoredKeywords - kw)
                                        }
                                    },
                                    label = { Text(kw, fontSize = 11.sp) },
                                    trailingIcon = { Icon(Icons.Rounded.Close, null, Modifier.size(14.dp)) }
                                )
                            }
                        }
                    }
                }
            }
        }

        // Quick Reply Templates
        item {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = stringResource(R.string.quick_replies_title),
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = templateDraft,
                            onValueChange = { templateDraft = it },
                            placeholder = { Text("Add quick reply phrase...") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = {
                            val t = templateDraft.trim()
                            if (t.isNotEmpty()) {
                                onUpdateSettings { s ->
                                    s.copy(quickReplyTemplates = (s.quickReplyTemplates + t).distinct())
                                }
                                templateDraft = ""
                            }
                        }) {
                            Icon(Icons.Rounded.Add, contentDescription = null)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        settings.quickReplyTemplates.forEach { tpl ->
                            InputChip(
                                selected = false,
                                onClick = {
                                    onUpdateSettings { s ->
                                        s.copy(quickReplyTemplates = s.quickReplyTemplates - tpl)
                                    }
                                },
                                label = { Text(tpl, fontSize = 11.sp) },
                                trailingIcon = { Icon(Icons.Rounded.Close, null, Modifier.size(14.dp)) }
                            )
                        }
                    }
                }
            }
        }

        // Search installed apps
        item {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchChange,
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                placeholder = { Text(stringResource(R.string.search_apps_hint)) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )
        }

        items(appRows, key = { it.app.packageName }) { row ->
            val rule = row.rule
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(row.app.appName, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            Text(
                                row.app.packageName,
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = rule.enabledForIsland,
                            onCheckedChange = { c -> onUpdateAppRule(rule.copy(enabledForIsland = c)) }
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        FilterChip(
                            selected = rule.isPriority,
                            onClick = { onUpdateAppRule(rule.copy(isPriority = !rule.isPriority)) },
                            label = { Text("Priority", fontSize = 11.sp) }
                        )
                        FilterChip(
                            selected = rule.isSilent,
                            onClick = { onUpdateAppRule(rule.copy(isSilent = !rule.isSilent)) },
                            label = { Text("Silent", fontSize = 11.sp) }
                        )
                        FilterChip(
                            selected = rule.isIgnored,
                            onClick = { onUpdateAppRule(rule.copy(isIgnored = !rule.isIgnored)) },
                            label = { Text("Ignore", fontSize = 11.sp) }
                        )
                        FilterChip(
                            selected = rule.hideContent,
                            onClick = { onUpdateAppRule(rule.copy(hideContent = !rule.hideContent)) },
                            label = { Text("Hide Content", fontSize = 11.sp) }
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("Accent:", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        ACCENT_OPTIONS.forEach { argb ->
                            val selected = rule.customAccentColorArgb == argb
                            Box(
                                modifier = Modifier
                                    .size(20.dp)
                                    .clip(CircleShape)
                                    .background(argb?.let { Color(it.toInt()) } ?: Color(0xFF334155))
                                    .border(
                                        width = if (selected) 2.dp else 0.5.dp,
                                        color = if (selected) Color.White else Color.Transparent,
                                        shape = CircleShape
                                    )
                                    .clickable { onUpdateAppRule(rule.copy(customAccentColorArgb = argb)) }
                            )
                        }
                    }
                }
            }
        }
    }
}
