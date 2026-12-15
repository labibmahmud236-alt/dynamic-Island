package com.island.dynamic.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.island.dynamic.R
import com.island.dynamic.domain.model.BatteryIconStyle
import com.island.dynamic.domain.model.ChargingAnimationStyle
import com.island.dynamic.domain.model.CrestColorPreset
import com.island.dynamic.domain.model.DoubleTapAction
import com.island.dynamic.domain.model.HubDockStyle
import com.island.dynamic.domain.model.HubIconStyle
import com.island.dynamic.domain.model.InstalledAppInfo
import com.island.dynamic.domain.model.IslandThemeStyle
import com.island.dynamic.domain.model.IslandUiState
import com.island.dynamic.domain.model.LandscapeBehavior
import com.island.dynamic.domain.model.StatusBarBgMode
import com.island.dynamic.domain.model.TimeFormatMode
import com.island.dynamic.overlay.ThemedBatteryIndicator
import androidx.activity.compose.BackHandler
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AutoAwesomeMosaic
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.ColorLens
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.SettingsBackupRestore
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.ViewCarousel
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.graphics.vector.ImageVector
import com.island.dynamic.overlay.displayName
import com.island.dynamic.ui.components.LivePreviewBanner
import com.island.dynamic.ui.hub.AppThemeLivePreviewCard
import com.island.dynamic.ui.hub.AppThemeStyleOptionsCard
import com.island.dynamic.ui.hub.ChargingAnimationLivePlayground
import com.island.dynamic.ui.hub.ChargingAnimationStyleCard
import com.island.dynamic.ui.hub.ClassicThemeSwatchTile
import com.island.dynamic.ui.hub.DesignerThemeKitCard
import com.island.dynamic.ui.hub.GlassGlossinessControlCard
import com.island.dynamic.ui.hub.HubDockStyleLivePlayground
import com.island.dynamic.ui.hub.HubDockStylePreviewCard
import com.island.dynamic.ui.hub.HubIconStylePreviewCard
import com.island.dynamic.ui.hub.resolveCrestPalette
import com.island.dynamic.ui.state.MainViewModel
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private enum class CustomizePage {
    HOME,
    APP_UI_THEME,
    DIMENSIONS,
    THEMES,
    CHARGING_ANIMATIONS,
    HUB_DOCK_STYLE,
    HUB_ICON_STYLE,
    MOTION_GESTURES,
    STATUS_BAR,
    BACKUP_RESTORE
}

private data class CustomizeCategoryMeta(
    val page: CustomizePage,
    val titleRes: Int,
    val subtitleRes: Int,
    val badgeText: String,
    val icon: ImageVector,
    val accentColor: Color
)

private val PRESET_SWATCHES = listOf(
    0xFF10131A, 0xFF0F172A, 0xFF1E1B4B, 0xFF064E3B,
    0xFF38BDF8, 0xFF5EEAD4, 0xFFA855F7, 0xFFF43F5E,
    0xFFF59E0B, 0xFF22C55E, 0xFFEC4899, 0xFFE2E8F0
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CustomizationScreen(
    uiState: IslandUiState,
    installedApps: List<InstalledAppInfo>,
    viewModel: MainViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings = uiState.settings

    var currentPage by rememberSaveable { mutableStateOf(CustomizePage.HOME) }
    var iconPackFilter by rememberSaveable { mutableStateOf(0) } // 0=All, 1=Animated, 2=Static
    var chargingPreviewPercent by rememberSaveable { mutableStateOf(50) }
    var showImportDialog by remember { mutableStateOf(false) }
    var importText by remember { mutableStateOf("") }
    var appPickerTarget by remember { mutableStateOf<String?>(null) } // "doubleTap" or "shortcut"

    BackHandler(enabled = currentPage != CustomizePage.HOME) {
        currentPage = CustomizePage.HOME
    }

    val categories = listOf(
        CustomizeCategoryMeta(
            page = CustomizePage.APP_UI_THEME,
            titleRes = R.string.section_app_ui_themes,
            subtitleRes = R.string.cust_cat_app_ui_themes_sub,
            badgeText = "${CrestColorPreset.entries.size} • ${settings.hubColorPreset.displayName}",
            icon = Icons.Rounded.ColorLens,
            accentColor = Color(0xFFF97316)
        ),
        CustomizeCategoryMeta(
            page = CustomizePage.DIMENSIONS,
            titleRes = R.string.section_dimensions,
            subtitleRes = R.string.cust_cat_dimensions_sub,
            badgeText = if (settings.matchCutoutSizeInIdle) "Auto Cutout" else "${settings.idleWidthDp.roundToInt()}×${settings.idleHeightDp.roundToInt()} dp",
            icon = Icons.Rounded.Tune,
            accentColor = Color(0xFF38BDF8)
        ),
        CustomizeCategoryMeta(
            page = CustomizePage.THEMES,
            titleRes = R.string.section_themes,
            subtitleRes = R.string.cust_cat_themes_sub,
            badgeText = themeDisplayName(settings.themeStyle),
            icon = Icons.Rounded.Palette,
            accentColor = Color(0xFFA855F7)
        ),
        CustomizeCategoryMeta(
            page = CustomizePage.CHARGING_ANIMATIONS,
            titleRes = R.string.section_charging_animations,
            subtitleRes = R.string.cust_cat_charging_anim_sub,
            badgeText = "${ChargingAnimationStyle.entries.size} • ${settings.chargingAnimationStyle.displayName}",
            icon = Icons.Rounded.Bolt,
            accentColor = Color(0xFF06B6D4)
        ),
        CustomizeCategoryMeta(
            page = CustomizePage.HUB_DOCK_STYLE,
            titleRes = R.string.section_hub_dock_styles,
            subtitleRes = R.string.cust_cat_hub_dock_sub,
            badgeText = "${HubDockStyle.entries.size} • ${settings.hubDockStyle.displayName}",
            icon = Icons.Rounded.ViewCarousel,
            accentColor = Color(0xFFEC4899)
        ),
        CustomizeCategoryMeta(
            page = CustomizePage.HUB_ICON_STYLE,
            titleRes = R.string.section_hub_icon_styles,
            subtitleRes = R.string.cust_cat_hub_icons_sub,
            badgeText = "${HubIconStyle.entries.size} • ${settings.hubIconStyle.displayName}",
            icon = Icons.Rounded.AutoAwesomeMosaic,
            accentColor = Color(0xFF10B981)
        ),
        CustomizeCategoryMeta(
            page = CustomizePage.MOTION_GESTURES,
            titleRes = R.string.section_motion,
            subtitleRes = R.string.cust_cat_motion_sub,
            badgeText = "${String.format(java.util.Locale.US, "%.1f", settings.animationSpeed)}x • ${settings.autoCollapseSeconds}s",
            icon = Icons.Rounded.TouchApp,
            accentColor = Color(0xFFF59E0B)
        ),
        CustomizeCategoryMeta(
            page = CustomizePage.STATUS_BAR,
            titleRes = R.string.section_status_bar,
            subtitleRes = R.string.cust_cat_statusbar_sub,
            badgeText = "${statusBarBgLabel(settings.statusBarBgMode)} • ${settings.batteryIconStyle.displayName()}",
            icon = Icons.Rounded.BatteryChargingFull,
            accentColor = Color(0xFF22C55E)
        ),
        CustomizeCategoryMeta(
            page = CustomizePage.BACKUP_RESTORE,
            titleRes = R.string.section_backup,
            subtitleRes = R.string.cust_cat_backup_sub,
            badgeText = "JSON",
            icon = Icons.Rounded.SettingsBackupRestore,
            accentColor = Color(0xFF64748B)
        )
    )

    val exportFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val json = viewModel.exportSettingsJson()
                runCatching {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(json.toByteArray(Charsets.UTF_8))
                    }
                }
            }
        }
    }

    val importFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            }.getOrNull()?.let { content ->
                viewModel.importSettingsJson(content)
            }
        }
    }

    val hubPalette = remember(
        settings.hubColorPreset,
        settings.hubStyleMode,
        settings.hubPureBlack,
        settings.hubGlassGlossiness
    ) {
        resolveCrestPalette(settings)
    }

    Column(modifier = modifier.fillMaxSize()) {
        // Pinned Live Preview at top so every slider/theme tweak renders immediately
        // (Hidden on Hub Dock / Icon Style / App UI Theme / Charging Animations pages so each dedicated gallery gets full room)
        if (currentPage != CustomizePage.HUB_DOCK_STYLE &&
            currentPage != CustomizePage.HUB_ICON_STYLE &&
            currentPage != CustomizePage.APP_UI_THEME &&
            currentPage != CustomizePage.CHARGING_ANIMATIONS
        ) {
            LivePreviewBanner(
                uiState = uiState,
                callbacks = viewModel.previewCallbacks,
                onSelectPreviewMode = { viewModel.setPreviewMode(it) },
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
            )
        }

        if (currentPage != CustomizePage.HOME) {
            val activeCat = categories.firstOrNull { it.page == currentPage }
            if (activeCat != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { currentPage = CustomizePage.HOME }) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.cust_back)
                        )
                    }
                    Text(
                        text = stringResource(activeCat.titleRes),
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (currentPage == CustomizePage.HOME) {
                item {
                    Text(
                        text = stringResource(R.string.cust_browse_hint),
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 2.dp, vertical = 2.dp)
                    )
                }
                items(categories, key = { it.page.name }) { category ->
                    CustomizeCategoryCard(
                        category = category,
                        onClick = { currentPage = category.page }
                    )
                }
                item { Spacer(Modifier.height(12.dp)) }
            }

            // App & Floating Hub UI Themes (Crest Default + 9 Designer UI Kits incl. Frosted Glass + 14 Classic Palettes)
            if (currentPage == CustomizePage.APP_UI_THEME) {
                item(key = "app_theme_live_preview") {
                    AppThemeLivePreviewCard(
                        activePreset = settings.hubColorPreset,
                        styleMode = settings.hubStyleMode,
                        pureBlack = settings.hubPureBlack,
                        glassGlossiness = settings.hubGlassGlossiness
                    )
                }
                if (settings.hubColorPreset.isGlassTheme) {
                    item(key = "app_theme_glass_glossiness") {
                        GlassGlossinessControlCard(
                            glossiness = settings.hubGlassGlossiness,
                            isLightGlass = settings.hubColorPreset.isLight,
                            onGlossinessChange = { g ->
                                viewModel.updateSettings { it.copy(hubGlassGlossiness = g.coerceIn(0.60f, 0.90f)) }
                            }
                        )
                    }
                }
                item(key = "app_theme_designer_header") {
                    Text(
                        text = "Designer UI Kits (${CrestColorPreset.designerKits.size}) — transforms the entire App & Floating Dynamic Island Hub instantly",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 2.dp, vertical = 2.dp)
                    )
                }
                items(
                    items = CrestColorPreset.designerKits.chunked(2),
                    key = { row -> "designer_" + row.joinToString("_") { it.name } }
                ) { rowPresets ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        rowPresets.forEach { preset ->
                            DesignerThemeKitCard(
                                preset = preset,
                                selected = settings.hubColorPreset == preset,
                                isMaterial = settings.hubStyleMode == com.island.dynamic.domain.model.CrestVisualStyle.MATERIAL,
                                pureBlack = settings.hubPureBlack,
                                glassGlossiness = settings.hubGlassGlossiness,
                                onClick = {
                                    viewModel.updateSettings { it.copy(hubColorPreset = preset) }
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (rowPresets.size == 1) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
                item(key = "app_theme_style_opts") {
                    AppThemeStyleOptionsCard(
                        styleMode = settings.hubStyleMode,
                        pureBlack = settings.hubPureBlack,
                        onSelectStyle = { st ->
                            viewModel.updateSettings { it.copy(hubStyleMode = st) }
                        },
                        onTogglePureBlack = { enabled ->
                            viewModel.updateSettings { it.copy(hubPureBlack = enabled) }
                        }
                    )
                }
                item(key = "app_theme_classic_header") {
                    Text(
                        text = "Classic & Developer Palettes (${CrestColorPreset.classicPalettes.size})",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 2.dp, vertical = 2.dp)
                    )
                }
                items(
                    items = CrestColorPreset.classicPalettes.chunked(3),
                    key = { row -> "classic_" + row.joinToString("_") { it.name } }
                ) { rowPresets ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        rowPresets.forEach { preset ->
                            ClassicThemeSwatchTile(
                                preset = preset,
                                selected = settings.hubColorPreset == preset,
                                isMaterial = settings.hubStyleMode == com.island.dynamic.domain.model.CrestVisualStyle.MATERIAL,
                                pureBlack = settings.hubPureBlack,
                                onClick = {
                                    viewModel.updateSettings { it.copy(hubColorPreset = preset) }
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        repeat(3 - rowPresets.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
                item(key = "app_theme_bottom_pad") { Spacer(Modifier.height(14.dp)) }
            }

            // Dimensions & Cutout Positioning
            if (currentPage == CustomizePage.DIMENSIONS) {
                item {
                    SectionCard(title = stringResource(R.string.section_dimensions)) {
                    SwitchRow(
                        label = "Auto-Match Camera Cutout in Idle",
                        checked = settings.matchCutoutSizeInIdle,
                        onCheckedChange = { checked ->
                            viewModel.updateSettings { it.copy(matchCutoutSizeInIdle = checked) }
                        }
                    )
                    Text(
                        text = "Tip: Width & Height lock BOTH the idle pill and active music/audio pill to your chosen size so status bar network icons stay visible.",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    LabeledSlider(
                        label = stringResource(R.string.idle_width),
                        value = settings.idleWidthDp,
                        range = 44f..220f,
                        unit = "dp",
                        onValueChange = { v ->
                            viewModel.updateSettings {
                                it.copy(matchCutoutSizeInIdle = false, idleWidthDp = v)
                            }
                        }
                    )
                    LabeledSlider(
                        label = stringResource(R.string.idle_height),
                        value = settings.idleHeightDp,
                        range = 24f..54f,
                        unit = "dp",
                        onValueChange = { v ->
                            viewModel.updateSettings {
                                it.copy(matchCutoutSizeInIdle = false, idleHeightDp = v)
                            }
                        }
                    )
                    LabeledSlider(
                        label = stringResource(R.string.expanded_width),
                        value = settings.expandedWidthDp,
                        range = 280f..390f,
                        unit = "dp",
                        onValueChange = { v ->
                            viewModel.updateSettings { it.copy(expandedWidthDp = v) }
                        }
                    )
                    LabeledSlider(
                        label = stringResource(R.string.expanded_height),
                        value = settings.expandedHeightDp,
                        range = 140f..260f,
                        unit = "dp",
                        onValueChange = { v ->
                            viewModel.updateSettings { it.copy(expandedHeightDp = v) }
                        }
                    )
                    LabeledSlider(
                        label = stringResource(R.string.corner_radius),
                        value = settings.cornerRadiusDp,
                        range = 12f..40f,
                        unit = "dp",
                        onValueChange = { v ->
                            viewModel.updateSettings { it.copy(cornerRadiusDp = v) }
                        }
                    )
                    LabeledSlider(
                        label = stringResource(R.string.offset_x),
                        value = settings.offsetXDp,
                        range = -120f..120f,
                        unit = "dp",
                        onValueChange = { v ->
                            viewModel.updateSettings { it.copy(offsetXDp = v) }
                        }
                    )
                    LabeledSlider(
                        label = stringResource(R.string.offset_y),
                        value = settings.offsetYDp,
                        range = -48f..64f,
                        unit = "dp",
                        onValueChange = { v ->
                            viewModel.updateSettings { it.copy(offsetYDp = v) }
                        }
                    )
                    LabeledSlider(
                        label = stringResource(R.string.top_margin),
                        value = settings.topMarginDp,
                        range = 0f..32f,
                        unit = "dp",
                        onValueChange = { v ->
                            viewModel.updateSettings { it.copy(topMarginDp = v) }
                        }
                    )
                    Spacer(Modifier.height(6.dp))
                    Text("Fine Position Nudge (X: ${settings.offsetXDp.toInt()}dp, Y: ${settings.offsetYDp.toInt()}dp)", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(selected = false, onClick = { viewModel.updateSettings { it.copy(offsetYDp = (it.offsetYDp - 1f).coerceIn(-48f, 64f)) } }, label = { Text("▲ Up") })
                        FilterChip(selected = false, onClick = { viewModel.updateSettings { it.copy(offsetYDp = (it.offsetYDp + 1f).coerceIn(-48f, 64f)) } }, label = { Text("▼ Down") })
                        FilterChip(selected = false, onClick = { viewModel.updateSettings { it.copy(offsetXDp = (it.offsetXDp - 1f).coerceIn(-120f, 120f)) } }, label = { Text("◀ Left") })
                        FilterChip(selected = false, onClick = { viewModel.updateSettings { it.copy(offsetXDp = (it.offsetXDp + 1f).coerceIn(-120f, 120f)) } }, label = { Text("▶ Right") })
                        FilterChip(selected = false, onClick = { viewModel.updateSettings { it.copy(offsetXDp = 0f, offsetYDp = 0f, topMarginDp = 6f) } }, label = { Text("Reset") })
                    }
                }
            }
            }

            // Themes
            if (currentPage == CustomizePage.THEMES) {
            item {
                SectionCard(title = stringResource(R.string.section_themes)) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        IslandThemeStyle.entries.forEach { style ->
                            FilterChip(
                                selected = settings.themeStyle == style,
                                onClick = { viewModel.updateSettings { it.copy(themeStyle = style) } },
                                label = { Text(themeDisplayName(style), fontSize = 11.5.sp) }
                            )
                        }
                    }

                    if (settings.themeStyle == IslandThemeStyle.CUSTOM_SOLID) {
                        Spacer(Modifier.height(8.dp))
                        ColorSwatchPicker(
                            title = "Custom Solid Color",
                            selectedArgb = settings.customSolidColorArgb,
                            onSelect = { c ->
                                viewModel.updateSettings { it.copy(customSolidColorArgb = c) }
                            }
                        )
                    } else if (settings.themeStyle == IslandThemeStyle.GRADIENT_STROKE) {
                        Spacer(Modifier.height(8.dp))
                        ColorSwatchPicker(
                            title = "Gradient Start Color",
                            selectedArgb = settings.gradientStartColorArgb,
                            onSelect = { c ->
                                viewModel.updateSettings { it.copy(gradientStartColorArgb = c) }
                            }
                        )
                        Spacer(Modifier.height(6.dp))
                        ColorSwatchPicker(
                            title = "Gradient End Color",
                            selectedArgb = settings.gradientEndColorArgb,
                            onSelect = { c ->
                                viewModel.updateSettings { it.copy(gradientEndColorArgb = c) }
                            }
                        )
                    } else if (settings.themeStyle == IslandThemeStyle.GLOW_NEON) {
                        Spacer(Modifier.height(8.dp))
                        ColorSwatchPicker(
                            title = "Neon Glow Color",
                            selectedArgb = settings.neonGlowColorArgb,
                            onSelect = { c ->
                                viewModel.updateSettings { it.copy(neonGlowColorArgb = c) }
                            }
                        )
                    }
                }
            }
            }

            // Charging Bubble Animations (Classic Bolt + 9 Live Procedural Animated Orb Styles)
            if (currentPage == CustomizePage.CHARGING_ANIMATIONS) {
                item(key = "charging_anim_playground") {
                    ChargingAnimationLivePlayground(
                        selectedStyle = settings.chargingAnimationStyle,
                        previewPercent = chargingPreviewPercent,
                        onPreviewPercentChange = { chargingPreviewPercent = it },
                        useBanglaNumerals = settings.useBanglaNumerals,
                        reducedMotion = settings.reducedMotion,
                        palette = hubPalette,
                        onTestOnLiveIsland = { viewModel.triggerFakeCharging(chargingPreviewPercent) }
                    )
                }
                item(key = "charging_anim_header") {
                    Text(
                        text = stringResource(
                            R.string.charging_anim_gallery_hint,
                            ChargingAnimationStyle.entries.size
                        ),
                        fontSize = 11.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 2.dp, vertical = 2.dp)
                    )
                }
                val styleRows = ChargingAnimationStyle.entries.chunked(2)
                items(styleRows, key = { row -> row.joinToString("_") { it.name } }) { rowStyles ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        rowStyles.forEach { style ->
                            ChargingAnimationStyleCard(
                                style = style,
                                selected = settings.chargingAnimationStyle == style,
                                previewPercent = chargingPreviewPercent,
                                useBanglaNumerals = settings.useBanglaNumerals,
                                reducedMotion = settings.reducedMotion,
                                palette = hubPalette,
                                onClick = {
                                    viewModel.updateSettings { it.copy(chargingAnimationStyle = style) }
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (rowStyles.size == 1) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
                item(key = "charging_anim_bottom_pad") { Spacer(Modifier.height(14.dp)) }
            }

            // Hub Bottom Dock Bar Styles (17 selectable designer UI styles)
            if (currentPage == CustomizePage.HUB_DOCK_STYLE) {
                item(key = "dock_playground") {
                    HubDockStyleLivePlayground(
                        style = settings.hubDockStyle,
                        iconStyle = settings.hubIconStyle,
                        palette = hubPalette
                    )
                }
                item(key = "dock_gallery_header") {
                    Text(
                        text = "Choose Hub Tool-Bar Style (${HubDockStyle.entries.size} Styles) — applies instantly to both the Floating Dynamic Island Hub & In-App Hub",
                        fontSize = 11.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 2.dp, vertical = 2.dp)
                    )
                }
                items(HubDockStyle.entries, key = { it.name }) { dockStyle ->
                    HubDockStylePreviewCard(
                        style = dockStyle,
                        selected = settings.hubDockStyle == dockStyle,
                        iconStyle = settings.hubIconStyle,
                        palette = hubPalette,
                        onClick = {
                            viewModel.updateSettings { it.copy(hubDockStyle = dockStyle) }
                        }
                    )
                }
                item(key = "dock_bottom_pad") { Spacer(Modifier.height(14.dp)) }
            }

            // Hub Icon Packs (30 selectable icon styles: 14 Live Animated + 16 Static Designer Packs!)
            if (currentPage == CustomizePage.HUB_ICON_STYLE) {
                val allPacks = HubIconStyle.entries
                val animatedCount = allPacks.count { it.isAnimated }
                val staticCount = allPacks.size - animatedCount
                item(key = "icon_playground") {
                    HubDockStyleLivePlayground(
                        style = settings.hubDockStyle,
                        iconStyle = settings.hubIconStyle,
                        palette = hubPalette
                    )
                }
                item(key = "icon_filter_row") {
                    val filterOptions = listOf(
                        0 to "All (${allPacks.size})",
                        1 to "Animated ($animatedCount)",
                        2 to "Static ($staticCount)"
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        filterOptions.forEach { (idx, label) ->
                            FilterChip(
                                selected = iconPackFilter == idx,
                                onClick = { iconPackFilter = idx },
                                label = { Text(label, fontSize = 11.5.sp) }
                            )
                        }
                    }
                }
                item(key = "icon_gallery_header") {
                    Text(
                        text = "Choose from ${allPacks.size} Hub Icon Packs ($animatedCount Live Animated + $staticCount Static) — mixes cleanly with every Dock Bar design",
                        fontSize = 11.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 2.dp, vertical = 2.dp)
                    )
                }
                val visibleIconPacks = when (iconPackFilter) {
                    1 -> allPacks.filter { it.isAnimated }
                    2 -> allPacks.filter { !it.isAnimated }
                    else -> allPacks.filter { it.isAnimated } + allPacks.filter { !it.isAnimated }
                }
                items(visibleIconPacks, key = { it.name }) { iconPack ->
                    HubIconStylePreviewCard(
                        iconStyle = iconPack,
                        selected = settings.hubIconStyle == iconPack,
                        palette = hubPalette,
                        onClick = {
                            viewModel.updateSettings { it.copy(hubIconStyle = iconPack) }
                        }
                    )
                }
                item(key = "icon_bottom_pad") { Spacer(Modifier.height(14.dp)) }
            }

            // Motion, Gestures & Privacy
            if (currentPage == CustomizePage.MOTION_GESTURES) {
            item {
                SectionCard(title = stringResource(R.string.section_motion)) {
                    LabeledSlider(
                        label = stringResource(R.string.anim_speed),
                        value = settings.animationSpeed,
                        range = 0.5f..2.0f,
                        unit = "x",
                        decimals = true,
                        onValueChange = { v -> viewModel.updateSettings { it.copy(animationSpeed = v) } }
                    )
                    LabeledSlider(
                        label = stringResource(R.string.spring_bounciness),
                        value = settings.springDampingRatio,
                        range = 0.45f..0.95f,
                        unit = "",
                        decimals = true,
                        onValueChange = { v -> viewModel.updateSettings { it.copy(springDampingRatio = v) } }
                    )
                    LabeledSlider(
                        label = stringResource(R.string.auto_collapse),
                        value = settings.autoCollapseSeconds.toFloat(),
                        range = 2f..20f,
                        unit = "s",
                        onValueChange = { v ->
                            viewModel.updateSettings { it.copy(autoCollapseSeconds = v.roundToInt().coerceIn(2, 20)) }
                        }
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(3, 5, 8, 10, 15).forEach { sec ->
                            FilterChip(
                                selected = settings.autoCollapseSeconds == sec,
                                onClick = { viewModel.updateSettings { it.copy(autoCollapseSeconds = sec) } },
                                label = { Text("${sec}s", fontSize = 11.sp) }
                            )
                        }
                    }
                    LabeledSlider(
                        label = stringResource(R.string.font_size_scale),
                        value = settings.fontScale,
                        range = 0.85f..1.35f,
                        unit = "x",
                        decimals = true,
                        onValueChange = { v -> viewModel.updateSettings { it.copy(fontScale = v) } }
                    )
                    SwitchRow(
                        label = stringResource(R.string.haptic_feedback),
                        checked = settings.hapticEnabled,
                        onCheckedChange = { c -> viewModel.updateSettings { it.copy(hapticEnabled = c) } }
                    )
                    if (settings.hapticEnabled) {
                        LabeledSlider(
                            label = "Haptic Strength",
                            value = settings.hapticStrength,
                            range = 0.2f..1.0f,
                            unit = "",
                            decimals = true,
                            onValueChange = { v -> viewModel.updateSettings { it.copy(hapticStrength = v) } }
                        )
                    }
                    SwitchRow(
                        label = stringResource(R.string.privacy_hide_content),
                        checked = settings.hideNotificationContent,
                        onCheckedChange = { c -> viewModel.updateSettings { it.copy(hideNotificationContent = c) } }
                    )
                    SwitchRow(
                        label = stringResource(R.string.hide_system_heads_up),
                        checked = settings.hideSystemHeadsUp,
                        onCheckedChange = { c -> viewModel.updateSettings { it.copy(hideSystemHeadsUp = c) } }
                    )
                    SwitchRow(
                        label = "Show Camera/Mic Privacy Dots",
                        checked = settings.showPrivacyDots,
                        onCheckedChange = { c -> viewModel.updateSettings { it.copy(showPrivacyDots = c) } }
                    )
                    SwitchRow(
                        label = stringResource(R.string.show_on_lock_screen),
                        checked = settings.showOnLockScreen,
                        onCheckedChange = { c -> viewModel.updateSettings { it.copy(showOnLockScreen = c) } }
                    )

                    Spacer(Modifier.height(6.dp))
                    Text(stringResource(R.string.landscape_behavior), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        LandscapeBehavior.entries.forEach { b ->
                            FilterChip(
                                selected = settings.landscapeBehavior == b,
                                onClick = { viewModel.updateSettings { it.copy(landscapeBehavior = b) } },
                                label = { Text(b.name, fontSize = 11.sp) }
                            )
                        }
                    }

                    Spacer(Modifier.height(6.dp))
                    Text(stringResource(R.string.double_tap_action), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DoubleTapAction.entries.forEach { act ->
                            FilterChip(
                                selected = settings.doubleTapAction == act,
                                onClick = { viewModel.updateSettings { it.copy(doubleTapAction = act) } },
                                label = { Text(act.name.replace('_', ' '), fontSize = 10.5.sp) }
                            )
                        }
                    }

                    if (settings.doubleTapAction == DoubleTapAction.OPEN_CUSTOM_APP) {
                        OutlinedButton(onClick = { appPickerTarget = "doubleTap" }) {
                            val chosen = installedApps.firstOrNull { it.packageName == settings.doubleTapAppPackage }?.appName
                                ?: settings.doubleTapAppPackage.ifBlank { "Pick App for Double-Tap" }
                            Text("Double-Tap App: $chosen", fontSize = 12.sp)
                        }
                    }

                    Spacer(Modifier.height(6.dp))
                    OutlinedButton(onClick = { appPickerTarget = "shortcut" }) {
                        val chosen = installedApps.firstOrNull { it.packageName == settings.quickShortcutPackage }?.appName
                            ?: settings.quickShortcutPackage.ifBlank { "Pick App" }
                        Text("${stringResource(R.string.quick_shortcut_app)}: $chosen", fontSize = 12.sp)
                    }
                }
            }
            }

            // Custom Status Bar
            if (currentPage == CustomizePage.STATUS_BAR) {
            item {
                SectionCard(title = stringResource(R.string.section_status_bar)) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = settings.statusBarEnabled,
                            onClick = { viewModel.toggleCustomStatusBar(true) },
                            label = { Text(stringResource(R.string.status_bar_mode_app), fontSize = 11.5.sp) }
                        )
                        FilterChip(
                            selected = !settings.statusBarEnabled,
                            onClick = { viewModel.toggleCustomStatusBar(false) },
                            label = { Text(stringResource(R.string.status_bar_mode_system), fontSize = 11.5.sp) }
                        )
                    }
                    SwitchRow(
                        label = stringResource(R.string.status_bar_enabled),
                        checked = settings.statusBarEnabled,
                        onCheckedChange = { c -> viewModel.toggleCustomStatusBar(c) }
                    )
                    SwitchRow(
                        label = stringResource(R.string.status_bar_net_speed),
                        checked = settings.showNetworkSpeed,
                        onCheckedChange = { c -> viewModel.updateSettings { it.copy(showNetworkSpeed = c) } }
                    )
                    SwitchRow(
                        label = stringResource(R.string.status_bar_battery_icon),
                        checked = settings.showBatteryIcon,
                        onCheckedChange = { c -> viewModel.updateSettings { it.copy(showBatteryIcon = c) } }
                    )
                    SwitchRow(
                        label = stringResource(R.string.status_bar_battery_pct),
                        checked = settings.showBatteryPercent,
                        onCheckedChange = { c -> viewModel.updateSettings { it.copy(showBatteryPercent = c) } }
                    )

                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.status_bar_battery_theme),
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        BatteryIconStyle.entries.forEach { style ->
                            val selected = settings.batteryIconStyle == style
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(
                                        if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                                        else MaterialTheme.colorScheme.surfaceVariant
                                    )
                                    .border(
                                        width = if (selected) 1.5.dp else 1.dp,
                                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                                        shape = RoundedCornerShape(12.dp)
                                    )
                                    .clickable {
                                        viewModel.updateSettings { it.copy(batteryIconStyle = style) }
                                    }
                                    .padding(horizontal = 10.dp, vertical = 8.dp)
                            ) {
                                ThemedBatteryIndicator(
                                    style = style,
                                    batteryPercent = uiState.statusBar.batteryPercent,
                                    isCharging = uiState.statusBar.isCharging,
                                    isFastCharging = uiState.statusBar.isFastCharging,
                                    showPercent = true,
                                    showIcon = true,
                                    useBanglaNumerals = settings.useBanglaNumerals,
                                    fgColor = MaterialTheme.colorScheme.onSurface
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = style.displayName(),
                                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontSize = 10.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(4.dp))
                    SwitchRow(
                        label = stringResource(R.string.status_bar_wifi),
                        checked = settings.showWifiIcon,
                        onCheckedChange = { c -> viewModel.updateSettings { it.copy(showWifiIcon = c) } }
                    )
                    SwitchRow(
                        label = stringResource(R.string.status_bar_sim),
                        checked = settings.showSimIcon,
                        onCheckedChange = { c -> viewModel.updateSettings { it.copy(showSimIcon = c) } }
                    )
                    SwitchRow(
                        label = stringResource(R.string.status_bar_autohide_fs),
                        checked = settings.autoHideFullscreen,
                        onCheckedChange = { c -> viewModel.updateSettings { it.copy(autoHideFullscreen = c) } }
                    )
                    SwitchRow(
                        label = stringResource(R.string.status_bar_autohide_kbd),
                        checked = settings.autoHideLandscapeKeyboard,
                        onCheckedChange = { c -> viewModel.updateSettings { it.copy(autoHideLandscapeKeyboard = c) } }
                    )

                    Text("Time Format", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TimeFormatMode.entries.forEach { tf ->
                            FilterChip(
                                selected = settings.timeFormatMode == tf,
                                onClick = { viewModel.updateSettings { it.copy(timeFormatMode = tf) } },
                                label = { Text(tf.name, fontSize = 11.sp) }
                            )
                        }
                    }

                    Text(stringResource(R.string.status_bar_bg_mode), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StatusBarBgMode.entries.forEach { bg ->
                            FilterChip(
                                selected = settings.statusBarBgMode == bg,
                                onClick = { viewModel.updateSettings { it.copy(statusBarBgMode = bg) } },
                                label = { Text(statusBarBgLabel(bg), fontSize = 11.sp) }
                            )
                        }
                    }
                    Text(
                        text = if (settings.advancedIconBlacklistEnabled) {
                            "Advanced icon hiding is active: Auto Match & Transparent blend 100% cleanly without double icons."
                        } else {
                            "Auto Match samples the screen header/wallpaper color cleanly so the phone's default icons are covered without a black strip. For 100% transparent wallpaper blending, enable Advanced Mode in History & Pro."
                        },
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (settings.statusBarBgMode == StatusBarBgMode.CUSTOM) {
                        ColorSwatchPicker(
                            title = "Status Bar Custom Color",
                            selectedArgb = settings.statusBarCustomColorArgb,
                            onSelect = { c ->
                                viewModel.updateSettings { it.copy(statusBarCustomColorArgb = c) }
                            }
                        )
                    }
                }
            }
            }

            // Backup & Restore
            if (currentPage == CustomizePage.BACKUP_RESTORE) {
            item {
                SectionCard(title = stringResource(R.string.section_backup)) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(onClick = { exportFileLauncher.launch("dynamic_island_backup.json") }) {
                            Text(stringResource(R.string.export_settings), fontSize = 12.sp)
                        }
                        OutlinedButton(onClick = {
                            scope.launch {
                                val json = viewModel.exportSettingsJson()
                                viewModel.copyText("Settings JSON", json)
                            }
                        }) {
                            Text("Copy JSON", fontSize = 12.sp)
                        }
                        OutlinedButton(onClick = { importFileLauncher.launch(arrayOf("application/json", "text/plain")) }) {
                            Text(stringResource(R.string.import_settings), fontSize = 12.sp)
                        }
                        OutlinedButton(onClick = { showImportDialog = true }) {
                            Text("Paste JSON", fontSize = 12.sp)
                        }
                        TextButton(onClick = { viewModel.resetSettings() }) {
                            Text(stringResource(R.string.reset_defaults), color = Color(0xFFEF4444))
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
            }
        }
    }

    if (showImportDialog) {
        AlertDialog(
            onDismissRequest = { showImportDialog = false },
            title = { Text("Paste Settings JSON") },
            text = {
                OutlinedTextField(
                    value = importText,
                    onValueChange = { importText = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 120.dp, max = 220.dp),
                    placeholder = { Text("{ ... }") }
                )
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.importSettingsJson(importText)
                    showImportDialog = false
                }) {
                    Text("Import")
                }
            },
            dismissButton = {
                TextButton(onClick = { showImportDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (appPickerTarget != null) {
        AlertDialog(
            onDismissRequest = { appPickerTarget = null },
            title = { Text("Select App") },
            text = {
                LazyColumn(modifier = Modifier.heightIn(max = 320.dp)) {
                    items(installedApps, key = { it.packageName }) { app ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    if (appPickerTarget == "doubleTap") {
                                        viewModel.updateSettings { it.copy(doubleTapAppPackage = app.packageName) }
                                    } else {
                                        viewModel.updateSettings { it.copy(quickShortcutPackage = app.packageName) }
                                    }
                                    appPickerTarget = null
                                }
                                .padding(vertical = 10.dp, horizontal = 4.dp)
                        ) {
                            Text(app.appName, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            Text(app.packageName, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { appPickerTarget = null }) {
                    Text("Close")
                }
            }
        )
    }
}

@Composable
private fun CustomizeCategoryCard(
    category: CustomizeCategoryMeta,
    onClick: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = androidx.compose.foundation.BorderStroke(
            1.dp,
            MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(category.accentColor.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = category.icon,
                    contentDescription = null,
                    tint = category.accentColor,
                    modifier = Modifier.size(22.dp)
                )
            }
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(category.titleRes),
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = stringResource(category.subtitleRes),
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2
                )
                Spacer(Modifier.height(6.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(category.accentColor.copy(alpha = 0.12f))
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = category.badgeText,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = category.accentColor
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun SectionCard(
    title: String,
    content: @Composable () -> Unit
) {
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = androidx.compose.foundation.BorderStroke(
            1.dp,
            MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(title, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            content()
        }
    }
}

@Composable
private fun LabeledSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    unit: String,
    decimals: Boolean = false,
    onValueChange: (Float) -> Unit
) {
    val formatted = if (decimals) {
        String.format(java.util.Locale.US, "%.2f%s", value, unit)
    } else {
        "${value.roundToInt()}$unit"
    }
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(label, fontSize = 13.sp)
            Text(formatted, fontSize = 12.sp, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValueChange,
            valueRange = range
        )
    }
}

@Composable
private fun SwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, fontSize = 13.sp, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(8.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColorSwatchPicker(
    title: String,
    selectedArgb: Long,
    onSelect: (Long) -> Unit
) {
    Column {
        Text(title, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(6.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PRESET_SWATCHES.forEach { argb ->
                val isSelected = selectedArgb == argb
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(Color(argb.toInt()))
                        .border(
                            width = if (isSelected) 2.5.dp else 1.dp,
                            color = if (isSelected) MaterialTheme.colorScheme.primary else Color(0x44FFFFFF),
                            shape = CircleShape
                        )
                        .clickable { onSelect(argb) }
                )
            }
        }
    }
}

private fun statusBarBgLabel(mode: StatusBarBgMode): String = when (mode) {
    StatusBarBgMode.AUTO -> "Auto Match"
    StatusBarBgMode.TRANSPARENT -> "Transparent"
    StatusBarBgMode.BLACK -> "Black"
    StatusBarBgMode.WHITE -> "White"
    StatusBarBgMode.CUSTOM -> "Custom"
}

private fun themeDisplayName(style: IslandThemeStyle): String = when (style) {
    IslandThemeStyle.CLASSIC_BLACK -> "Classic Black"
    IslandThemeStyle.PURE_WHITE -> "Pure White"
    IslandThemeStyle.CUSTOM_SOLID -> "Custom Solid"
    IslandThemeStyle.BLACK_WHITE_STROKE -> "White Stroke"
    IslandThemeStyle.GRADIENT_STROKE -> "Gradient Border"
    IslandThemeStyle.GLOW_NEON -> "Neon Glow"
    IslandThemeStyle.GLASS_BLUR -> "Glass Blur"
    IslandThemeStyle.AMOLED_ADAPTIVE -> "AMOLED Adaptive"
    IslandThemeStyle.MATERIAL_YOU -> "Material You"
}
