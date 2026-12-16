package com.island.dynamic.domain.model

import kotlinx.serialization.Serializable

@Serializable
enum class IslandThemeStyle {
    CLASSIC_BLACK,
    PURE_WHITE,
    CUSTOM_SOLID,
    BLACK_WHITE_STROKE,
    GRADIENT_STROKE,
    GLOW_NEON,
    GLASS_BLUR,
    AMOLED_ADAPTIVE,
    MATERIAL_YOU
}

@Serializable
enum class LandscapeBehavior {
    HIDE,
    SHRINK,
    KEEP
}

@Serializable
enum class DoubleTapAction {
    NONE,
    LOCK_SCREEN,
    TOGGLE_FLASHLIGHT,
    OPEN_CUSTOM_APP,
    TOGGLE_MEDIA
}

@Serializable
enum class TimeFormatMode {
    SYSTEM,
    H12,
    H24
}

@Serializable
enum class StatusBarBgMode {
    AUTO,
    TRANSPARENT,
    BLACK,
    WHITE,
    CUSTOM
}

@Serializable
enum class BatteryIconStyle {
    IPHONE_PILL,
    IOS_CLASSIC,
    RING_GAUGE,
    SEGMENTED_CELLS,
    HYPEROS_CAPSULE,
    VERTICAL_CAPSULE,
    NEON_BOLT,
    MINIMAL_BADGE,
    DOT_MATRIX,
    CLASSIC_VERTICAL
}

@Serializable
enum class ChargingAnimationStyle(
    val displayName: String,
    val subtitle: String
) {
    CLASSIC_BOLT("Classic Bolt", "Minimal lightning bolt inside the bubble"),
    EMERALD_LIQUID_ORB("Emerald Wave Orb", "Glowing green liquid wave & rising energy particles"),
    NEON_CYAN_LIME_RING("Neon Cyber Ring", "Luminous cyan-to-lime glowing progress ring"),
    AQUA_EMBOSSED_FILL("Aqua Liquid Fill", "Embossed aqua water wave rising by battery %"),
    CHROMA_SPECTRUM_RING("Chroma Spectrum", "Live rainbow hue-cycling progress arc"),
    CYBER_AMBER_RING("Cyber Gold Gauge", "AMOLED golden arc with crisp digital readout"),
    NEOMORPHIC_AURORA_ORB("Neomorphic Aura", "Minimal white disc with orbiting pastel aurora"),
    ULTRAVIOLET_NEON_ARC("Ultraviolet Glow", "Crisp white orb with obsidian-to-magenta arc"),
    MONOCHROME_INK_WAVE("Monochrome Ink", "Editorial B&W ink wave with inverted serif %"),
    IRIDESCENT_LIQUID_GLASS("Iridescent Glass", "Full Dynamic Island glass capsule with rising liquid & live %");

    /** True for designs that fill the entire main Dynamic Island capsule pill instead of a separate circular bubble. */
    val isFullPillStyle: Boolean
        get() = this == IRIDESCENT_LIQUID_GLASS
}

@Serializable
enum class AppLanguage {
    SYSTEM,
    ENGLISH,
    BANGLA
}

@Serializable
data class IslandSettings(
    // Service & Onboarding
    val serviceEnabled: Boolean = true,
    val onboardingCompleted: Boolean = false,
    val showOnLockScreen: Boolean = true,
    val showOnAlwaysOnDisplay: Boolean = false,
    val landscapeBehavior: LandscapeBehavior = LandscapeBehavior.SHRINK,

    // Dimensions & Cutout Positioning (in dp)
    val idleWidthDp: Float = 112f,
    val idleHeightDp: Float = 34f,
    val expandedWidthDp: Float = 348f,
    val expandedHeightDp: Float = 196f,
    val cornerRadiusDp: Float = 26f,
    val offsetXDp: Float = 0f,
    val offsetYDp: Float = 0f,
    val topMarginDp: Float = 6f,
    val matchCutoutSizeInIdle: Boolean = true,

    // Visual Themes
    val themeStyle: IslandThemeStyle = IslandThemeStyle.CLASSIC_BLACK,
    val chargingAnimationStyle: ChargingAnimationStyle = ChargingAnimationStyle.CLASSIC_BOLT,
    val customSolidColorArgb: Long = 0xFF10131A,
    val gradientStartColorArgb: Long = 0xFF38BDF8,
    val gradientEndColorArgb: Long = 0xFFA855F7,
    val neonGlowColorArgb: Long = 0xFF22D3EE,

    // Animation & Interaction
    val animationSpeed: Float = 1.0f,
    val springDampingRatio: Float = 0.72f,
    val autoCollapseSeconds: Int = 6,
    val fontScale: Float = 1.0f,
    val hapticEnabled: Boolean = true,
    val hapticStrength: Float = 0.75f,
    val notificationSoundEnabled: Boolean = false,
    val hideNotificationContent: Boolean = false,
    val hideSystemHeadsUp: Boolean = false,
    val showPrivacyDots: Boolean = true,

    // Gestures & Shortcuts
    val doubleTapAction: DoubleTapAction = DoubleTapAction.LOCK_SCREEN,
    val doubleTapAppPackage: String = "",
    val quickShortcutPackage: String = "",

    // Custom Status Bar
    val statusBarEnabled: Boolean = true,
    val timeFormatMode: TimeFormatMode = TimeFormatMode.SYSTEM,
    val showBatteryPercent: Boolean = true,
    val showBatteryIcon: Boolean = true,
    val batteryIconStyle: BatteryIconStyle = BatteryIconStyle.IPHONE_PILL,
    val showWifiIcon: Boolean = true,
    val showSimIcon: Boolean = true,
    val showNetworkSpeed: Boolean = true,
    val statusBarBgMode: StatusBarBgMode = StatusBarBgMode.AUTO,
    val statusBarCustomColorArgb: Long = 0xFF0F172A,
    val autoHideFullscreen: Boolean = true,
    val autoHideLandscapeKeyboard: Boolean = true,
    val advancedIconBlacklistEnabled: Boolean = false,

    // DND Schedule & Filters
    val dndScheduleEnabled: Boolean = false,
    val dndStartHour: Int = 23,
    val dndStartMinute: Int = 0,
    val dndEndHour: Int = 7,
    val dndEndMinute: Int = 0,
    val ignoredKeywords: List<String> = emptyList(),
    val quickReplyTemplates: List<String> = listOf(
        "On my way!",
        "Call you back shortly.",
        "Okay 👍",
        "Busy right now"
    ),

    // Localization
    val appLanguage: AppLanguage = AppLanguage.SYSTEM,
    val useBanglaNumerals: Boolean = false,

    // Crest Tool-Hub, Wizard & Extensions
    val hubSetupCompleted: Boolean = false,
    val selectedPreset: WizardPreset = WizardPreset.CUSTOM,
    val enabledToolsOrder: List<HubToolId> = HubToolId.defaultEnabledList(),
    val closedIslandStyle: ClosedIslandStyle = ClosedIslandStyle.CAPSULE,
    val islandScreenEdge: IslandScreenEdge = IslandScreenEdge.TOP,
    val openGestureMode: IslandOpenBehavior = IslandOpenBehavior.TAP,
    val opensOn: IslandOpenDestination = IslandOpenDestination.HUB,
    val closeDelay: DelaySpeed = DelaySpeed.NORMAL,
    val tapPartOpensTool: Boolean = true,
    val liveNoticesEnabled: Boolean = true,
    val showSystemNotifsInIsland: Boolean = true,
    val startOnBoot: Boolean = true,
    val reducedMotion: Boolean = false,
    val ignorePasswordManagerClipboard: Boolean = true,
    val activeProfile: IslandProfile = IslandProfile.DEFAULT,
    val converterOutputFolderUri: String = "",
    val converterIncludeTimestampInName: Boolean = false,

    // AI & Agents
    val aiProvider: AiProviderType = AiProviderType.OPENAI_COMPATIBLE,
    val aiBaseUrl: String = AiProviderType.OPENAI_COMPATIBLE.defaultBaseUrl,
    val aiModel: String = AiProviderType.OPENAI_COMPATIBLE.defaultModel,
    val aiEffort: AiEffortLevel = AiEffortLevel.MEDIUM,
    val aiUsageEnabledProviders: List<String> = listOf("CLAUDE", "CHATGPT", "GEMINI", "GROQ", "OPENROUTER", "DEEPSEEK"),

    // Weather
    val weatherAutoLocation: Boolean = false,
    val weatherCityName: String = "Dhaka",
    val weatherLatitude: Double = 23.8103,
    val weatherLongitude: Double = 90.4125,
    val weatherUseCelsius: Boolean = true,

    // Timer & Water & Habits
    val pomodoroFocusMinutes: Int = 25,
    val pomodoroBreakMinutes: Int = 5,
    val waterDailyGoalMl: Int = 2400,
    val waterConsumedTodayMl: Int = 0,
    val waterLastResetDate: String = "",
    val waterReminderEnabled: Boolean = false,

    // Launcher, Wallpapers & Small Tools
    val pinnedLauncherPackages: List<String> = emptyList(),
    val worldClocks: List<String> = listOf("Asia/Dhaka", "UTC", "America/New_York", "Europe/London", "Asia/Tokyo"),
    val wallpaperFitMode: WallpaperFitMode = WallpaperFitMode.FILL,
    val wallpaperAutoSchedule: WallpaperAutoSchedule = WallpaperAutoSchedule.OFF,
    val wallpaperFolderUri: String = "",

    // Optional Integrations (OFF by default)
    val portfolioEnabled: Boolean = false,
    val portfolioGithubUsername: String = "",
    val portfolioLeetCodeUsername: String = "",
    val portfolioDiscordLabel: String = "",
    val webPlugins: List<WebPluginItem> = emptyList(),
    val gestureToolShortcuts: Map<String, HubToolId> = emptyMap(),

    // Honest opt-in privacy: zero telemetry by default
    val installCounterOptIn: Boolean = false,

    // Internal schema revision for one-time defaults migration
    val hubStyleMode: CrestVisualStyle = CrestVisualStyle.CREST,
    val hubColorPreset: CrestColorPreset = CrestColorPreset.CREST_SLATE,
    val hubDockStyle: HubDockStyle = HubDockStyle.CREST_PILL,
    val hubIconStyle: HubIconStyle = HubIconStyle.CLASSIC_DEFAULT,
    val hubPureBlack: Boolean = false,
    val hubGlassGlossiness: Float = 0.75f,
    val localCalendarEvents: List<CustomCalendarEventUi> = emptyList(),
    val settingsRevision: Int = 4
)
