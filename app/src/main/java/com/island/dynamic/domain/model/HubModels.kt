package com.island.dynamic.domain.model

import kotlinx.serialization.Serializable

@Serializable
enum class HubToolId(
    val displayTitle: String,
    val shortTabLabel: String,
    val defaultEnabled: Boolean = false
) {
    OVERVIEW("Overview", "Overview", true),
    NOW_PLAYING("Now Playing", "Playing", true),
    MUSIC_STREAMER("Music", "Music", true),
    SONG_FINDER("Song Finder", "Find", true),
    FILES_CONVERTER("Files", "Files", true),
    VIDEO_DOWNLOADER("Downloader", "Download", true),
    TIMER("Timer", "Timer", true),
    TODOS("To-Dos", "To-Dos", true),
    NOTES("Note", "Note", true),
    CLIPBOARD("Clipboard", "Clipboard", true),
    SHELF("Shelf", "Shelf", true),
    ASK_AI("Ask", "Ask", true),
    AI_USAGE("AI Usage", "AI Usage", true),
    WEATHER("Weather", "Weather", true),
    LAUNCHER("Launcher", "Launcher", true),
    CAPTURE("Capture", "Capture", true),
    RECORDER("Recorder", "Recorder", true),
    CALENDAR("Calendar", "Calendar", true),
    NOTICES("Notices", "Notices", true),
    AGENTS("Agents", "Agents", true),
    SCREEN_TIME("Screen Time", "Screen", true),
    WALLPAPERS("Wallpapers", "Walls", true),
    TRANSLATE("Translate", "Translate", true),
    CALCULATOR("Calculator & Units", "Calc", true),
    COLOR_PICKER("Colour Picker", "Colour", false),
    WORLD_CLOCKS("World Clocks", "Clocks", false),
    HABITS("Habits", "Habits", false),
    WATER("Water Reminder", "Water", false),
    CAMERA_MIRROR("Camera Mirror", "Camera", false),
    PROMPTER("Prompter", "Prompter", false),
    VAULT("Vault", "Vault", false),
    CODE_SCRATCHPAD("Code Scratchpad", "Code", false),
    HARDWARE("Hardware", "Hardware", false),
    PORTFOLIO("Portfolio", "Portfolio", false),
    PLUGINS("Plugins", "Plugins", false);

    companion object {
        fun defaultEnabledList(): List<HubToolId> = entries.filter { it.defaultEnabled }
    }
}

@Serializable
enum class WizardPreset(val label: String) {
    MUSIC("Music"),
    PRODUCTIVITY("Productivity"),
    AI("AI"),
    CUSTOM("Custom");

    fun toolsForPreset(): List<HubToolId> = when (this) {
        MUSIC -> listOf(
            HubToolId.OVERVIEW,
            HubToolId.NOW_PLAYING,
            HubToolId.MUSIC_STREAMER,
            HubToolId.SONG_FINDER,
            HubToolId.VIDEO_DOWNLOADER,
            HubToolId.RECORDER,
            HubToolId.TIMER,
            HubToolId.WALLPAPERS
        )
        PRODUCTIVITY -> listOf(
            HubToolId.OVERVIEW,
            HubToolId.FILES_CONVERTER,
            HubToolId.VIDEO_DOWNLOADER,
            HubToolId.NOW_PLAYING,
            HubToolId.MUSIC_STREAMER,
            HubToolId.TIMER,
            HubToolId.TODOS,
            HubToolId.NOTES,
            HubToolId.CLIPBOARD,
            HubToolId.SHELF,
            HubToolId.CALENDAR,
            HubToolId.NOTICES,
            HubToolId.LAUNCHER,
            HubToolId.SCREEN_TIME,
            HubToolId.CALCULATOR,
            HubToolId.HABITS
        )
        AI -> listOf(
            HubToolId.OVERVIEW,
            HubToolId.ASK_AI,
            HubToolId.AI_USAGE,
            HubToolId.FILES_CONVERTER,
            HubToolId.TRANSLATE,
            HubToolId.AGENTS,
            HubToolId.CLIPBOARD,
            HubToolId.NOTES
        )
        CUSTOM -> HubToolId.defaultEnabledList()
    }
}

@Serializable
enum class ClosedIslandStyle {
    NOTCH,
    CAPSULE,
    LINE
}

@Serializable
enum class IslandScreenEdge {
    TOP,
    BOTTOM,
    LEFT,
    RIGHT
}

@Serializable
enum class IslandOpenBehavior {
    TAP,
    LONG_PRESS,
    SWIPE_DOWN
}

@Serializable
enum class IslandOpenDestination {
    LIVE_ACTIVITY,
    HUB
}

@Serializable
enum class DelaySpeed(val collapseSeconds: Int) {
    FAST(3),
    NORMAL(5),
    PATIENT(9)
}

@Serializable
enum class IslandProfile(val displayName: String) {
    DEFAULT("Default"),
    WORK("Work"),
    STUDY("Study"),
    GAMING("Gaming"),
    SLEEP("Sleep");

    fun suggestedTools(): List<HubToolId> = when (this) {
        DEFAULT -> HubToolId.defaultEnabledList()
        WORK -> listOf(
            HubToolId.OVERVIEW, HubToolId.FILES_CONVERTER, HubToolId.ASK_AI,
            HubToolId.TODOS, HubToolId.NOTES, HubToolId.CLIPBOARD, HubToolId.SHELF,
            HubToolId.TIMER, HubToolId.WORLD_CLOCKS, HubToolId.CALENDAR, HubToolId.NOTICES
        )
        STUDY -> listOf(
            HubToolId.OVERVIEW, HubToolId.FILES_CONVERTER, HubToolId.TIMER,
            HubToolId.NOTES, HubToolId.TRANSLATE, HubToolId.CALCULATOR, HubToolId.HABITS, HubToolId.WATER
        )
        GAMING -> listOf(
            HubToolId.OVERVIEW, HubToolId.NOW_PLAYING, HubToolId.CAPTURE,
            HubToolId.HARDWARE, HubToolId.TIMER
        )
        SLEEP -> listOf(
            HubToolId.OVERVIEW, HubToolId.TIMER, HubToolId.WORLD_CLOCKS, HubToolId.CALENDAR, HubToolId.NOTICES
        )
    }
}

@Serializable
enum class AiProviderType(
    val displayName: String,
    val defaultBaseUrl: String,
    val defaultModel: String
) {
    OPENAI_COMPATIBLE("OpenAI", "https://api.openai.com/v1", "gpt-4o-mini"),
    CLAUDE("Claude", "https://api.anthropic.com/v1", "claude-3-5-sonnet-latest"),
    GEMINI("Gemini", "https://generativelanguage.googleapis.com/v1beta", "gemini-2.0-flash"),
    GROQ("Groq", "https://api.groq.com/openai/v1", "llama-3.3-70b-versatile"),
    OPENROUTER("OpenRouter", "https://openrouter.ai/api/v1", "openai/gpt-4o-mini"),
    DEEPSEEK("DeepSeek", "https://api.deepseek.com", "deepseek-chat"),
    CUSTOM("Custom", "http://127.0.0.1:11434/v1", "llama3.2")
}

@Serializable
enum class AiEffortLevel(val label: String) {
    OFF("Off"),
    LOW("Low"),
    MEDIUM("Medium"),
    HIGH("High"),
    VERY_HIGH("Very High")
}

@Serializable
enum class WallpaperFitMode {
    FILL,
    FIT,
    STRETCH,
    CENTER
}

@Serializable
enum class WallpaperAutoSchedule {
    OFF,
    HOURLY,
    DAILY
}

@Serializable
data class WebPluginItem(
    val id: String,
    val name: String,
    val urlOrPackage: String,
    val isWebMiniApp: Boolean = true,
    val enabled: Boolean = true
)

@Serializable
data class ConversionFileTask(
    val id: String,
    val sourceUri: String,
    val fileName: String,
    val fileSizeBytes: Long,
    val inputFormatId: String,
    val targetFormatId: String? = null,
    val status: ConversionStatus = ConversionStatus.WAITING,
    val progress: Float = 0f,
    val outputUri: String? = null,
    val outputDisplayPath: String? = null,
    val errorMessage: String? = null
)

@Serializable
enum class ConversionStatus {
    WAITING,
    WORKING,
    DONE,
    ERROR,
    CANCELLED
}

data class TodoProjectUi(
    val id: Long,
    val name: String,
    val openCount: Int
)

data class TodoItemUi(
    val id: Long,
    val projectId: Long,
    val title: String,
    val completed: Boolean,
    val createdAtMs: Long
)

data class QuickNoteUi(
    val id: Long,
    val title: String,
    val body: String,
    val pinned: Boolean,
    val updatedAtMs: Long
)

data class ClipboardItemUi(
    val id: Long,
    val contentType: String, // "TEXT", "LINK", "IMAGE"
    val textContent: String,
    val imagePath: String?,
    val pinned: Boolean,
    val sourcePackage: String,
    val createdAtMs: Long
)

data class ShelfItemUi(
    val id: String,
    val label: String,
    val isFile: Boolean,
    val filePath: String?,
    val textContent: String?,
    val sizeBytes: Long,
    val mimeType: String,
    val addedAtMs: Long
)

data class ChatMessageUi(
    val id: Long,
    val role: String, // "user" / "assistant"
    val content: String,
    val model: String,
    val timestampMs: Long
)

data class WeatherDayForecast(
    val dateLabel: String,
    val conditionCode: Int,
    val tempMaxC: Double,
    val tempMinC: Double,
    val precipProbPct: Int
)

data class WeatherStateUi(
    val cityName: String = "Dhaka",
    val isLoading: Boolean = false,
    val error: String? = null,
    val tempC: Double? = null,
    val conditionCode: Int = 0,
    val conditionText: String = "Tap refresh to load",
    val windKmh: Double = 0.0,
    val humidityPct: Int = 0,
    val rainChancePct: Int = 0,
    val sunriseTime: String = "--:--",
    val sunsetTime: String = "--:--",
    val daily: List<WeatherDayForecast> = emptyList(),
    val updatedAtMs: Long = 0L
)

data class AiUsageSummary(
    val providerId: String,
    val displayName: String,
    val enabled: Boolean,
    val todayTokens: Long = 0L,
    val sevenDaysTokens: Long = 0L,
    val todayCostUsd: Double = 0.0,
    val sevenDaysCostUsd: Double = 0.0,
    val note: String = ""
)

data class HabitItemUi(
    val id: Long,
    val title: String,
    val streakCount: Int,
    val completedDateIso: String
)

data class AgentEndpointUi(
    val id: Long,
    val name: String,
    val url: String,
    val lastStatus: String = "Not checked",
    val isHealthy: Boolean? = null,
    val lastLatencyMs: Long = 0L
)

data class CaptureMediaUi(
    val path: String,
    val name: String,
    val isVideo: Boolean,
    val sizeBytes: Long,
    val modifiedMs: Long
)

data class RecordingItemUi(
    val path: String,
    val name: String,
    val durationMs: Long,
    val sizeBytes: Long,
    val createdAtMs: Long,
    val transcript: String? = null
)

data class ScreenTimeAppRow(
    val packageName: String,
    val appName: String,
    val foregroundMs: Long
)

data class WallpaperItemUi(
    val id: String,
    val title: String,
    val photographer: String,
    val sourceUrlOrPath: String,
    val isLocalFile: Boolean,
    val previewColorHex: Long,
    val category: String = "studio",
    val thumbnailUrl: String = "",
    val isRemote: Boolean = false,
    val width: Int = 0,
    val height: Int = 0,
    val format: String = ""
)

data class WallpaperCategoryUi(
    val id: String,
    val name: String,
    val count: Int = 0
)

data class RemoteWallpaperCatalog(
    val version: Int = 1,
    val lastUpdated: String = "",
    val categories: List<WallpaperCategoryUi> = emptyList(),
    val wallpapers: List<WallpaperItemUi> = emptyList()
)


@Serializable
enum class CrestVisualStyle(val label: String) {
    CREST("Crest"),
    MATERIAL("Material")
}

@Serializable
enum class HubDockStyle(
    val displayName: String,
    val tagline: String,
    val hasFloatingHeadroom: Boolean = false
) {
    CREST_PILL("Crest Classic", "Warm elevated pill with underline", false),
    SLIDE_UNDERLINE("Minimal Underline", "Clean light capsule with sliding indigo bar", false),
    TOP_NOTCH_DOT("Top Notch Drop", "Concave top dip with floating dot & label", true),
    SOFT_SQUARE_CARD("Soft Tile Card", "Frosted light bar with tinted active tile", false),
    CREST_CLEAN_LIGHT("Pure Light Pill", "Bright capsule with bold crimson pill badge", false),
    CRIMSON_RAISED_CARD("Crimson Arch Card", "Vibrant crimson bar with raised active card", false),
    DARK_CRIMSON_WAVE("Dark Neon Wave", "Matte carbon bar with glowing red wave crest", false),
    HOMEBAR_CIRCLE("Homebar Circle", "Matte black pill with gliding pure-white orb", false),
    LIQUID_HILL_BUMP("Liquid Hill Bump", "Dark bar morphing upward around hot-pink orb", true),
    CONCAVE_NEON_ORB("Concave Neon Orb", "U-shaped cutout valley with floating neon-green orb", true),
    FLOATING_RING_NOTCH("Ringed Cutout", "White cutout bar with floating violet-ringed orb", true),
    MAGIC_RING_BLUE("Magic Ring Blue", "Light cutout bar with glowing ocean-blue ring", true),
    MAGIC_RING_PINK("Magic Ring Pink", "Pastel orchid bar with vivid magenta floating ring", true),
    MAGIC_RING_PURPLE("Magic Ring Purple", "Royal purple bar with electric violet floating ring", true),
    MAGIC_RING_LIME("Magic Ring Lime", "Electric chartreuse bar with crisp lime floating ring", true),
    MAGIC_RING_RUBY("Magic Ring Ruby", "Velvet ruby bar with glowing coral-red floating ring", true),
    NEON_SPOTLIGHT_BEAM("Neon Spotlight", "Dark bar with colorful volumetric top light beam", false)
}

@Serializable
enum class HubIconStyle(
    val displayName: String,
    val tagline: String,
    val isAnimated: Boolean = false
) {
    CLASSIC_DEFAULT("Classic Vector", "Clean adaptive icons matching your active dock bar"),
    AMBER_GLASS("Amber Glass", "Warm golden core overlapped by frosted silver glass"),
    WHITE_DISC_LINE("White Disc Line", "Crisp thin line icon inside 3D white circular disc"),
    PASTEL_FIGMA_GLASS("Pastel Figma Glass", "Vibrant multi-color accent behind milky frosted glass"),
    CHAMPAGNE_SMOKED_GLASS("Champagne Smoke", "Warm rose-champagne backplate under dark smoked glass"),
    RAINBOW_NEON_SPARK("Rainbow Neon", "Cyan-violet-coral glowing gradient wireframe + sparkles"),
    CLAY_3D_COLOR("3D Soft Clay", "Playful colorful 3D soft-clay badges with specular shine"),
    DARK_NEON_SPOT("Dark Neon Spot", "Obsidian frosted squircle with glowing corner LED aura"),
    ALABASTER_NEUMORPHIC("White 3D Relief", "Sculpted matte alabaster 3D embossed clay relief"),
    DREAMY_BLOOM_GLASS("Dreamy Bloom", "Soft pastel luminous gradient with frosted pearl bloom"),
    DARK_GRADIENT_RIM("Gradient Rim", "Dark glossy interior framed by glowing neon contour"),
    EMERALD_CYBER_GLASS("Emerald Glass", "Neon emerald backplate under smoked glass + star glints"),
    TANGERINE_SPLIT_LINE("Tangerine Duotone", "Bold geometric frame fused with warm orange gradient"),
    DARK_SLATE_BADGE("Dark Slate Indigo", "Layered dark-slate badge with indigo tint & pink dot"),
    COBALT_FROSTED_3D("Cobalt Frosted 3D", "Dreamy 3D periwinkle-violet-aqua frosted acrylic glass"),
    MINT_SPLIT_LINE("Mint Duotone", "Bold geometric frame fused with vibrant mint-lime fill"),

    // 14 Live Procedural Animated Icon Packs (inspired by Lordicon Duotone & UI Action Monochrome Stroke)
    ANIM_TEAL_DUOTONE("Animated Teal Duotone", "Crisp slate & living teal duotone kinetic icons", isAnimated = true),
    ANIM_MONO_STROKE("Animated Pure Stroke", "Minimal monochrome UI-action stroke morphing & sweeping arcs", isAnimated = true),
    ANIM_CRIMSON_PULSE("Animated Ruby Pulse", "Sharp ink strokes fused with glowing ruby-crimson motion", isAnimated = true),
    ANIM_CYBER_CYAN("Animated Cyber Cyan", "Electric cyan & sky-blue glowing neon animated vectors", isAnimated = true),
    ANIM_SOLAR_AMBER("Animated Solar Amber", "Warm molten gold & amber kinetic duotone icons", isAnimated = true),
    ANIM_VIOLET_ORBIT("Animated Violet Orbit", "Vivid electric indigo & neon violet animated icons", isAnimated = true),
    ANIM_EMERALD_MATRIX("Animated Emerald Pulse", "Vibrant emerald & neon mint living motion strokes", isAnimated = true),
    ANIM_ROSE_QUARTZ("Animated Rose Bloom", "Soft rose-pink & coral glowing duotone animation", isAnimated = true),
    ANIM_RAINBOW_PRISM("Animated Rainbow Prism", "Per-tool multi-color animated duotone — every tool in its own hue", isAnimated = true),
    ANIM_GLASS_BADGE("Animated Frosted Tile", "Live animated duotone icons inside translucent glass tiles", isAnimated = true),
    ANIM_NEON_CAPSULE("Animated Neon Capsule", "Obsidian dark capsules lit by glowing animated neon strokes", isAnimated = true),
    ANIM_OCEAN_WAVE("Animated Ocean Azure", "Sapphire blue & turquoise seafoam fluid animated vectors", isAnimated = true),
    ANIM_SAKURA_PASTEL("Animated Sakura Pastel", "Airy cherry-blossom & lavender animated pastel badge icons", isAnimated = true),
    ANIM_CHAMPAGNE_LUXE("Animated Champagne Gold", "Crest signature warm champagne & brushed gold kinetic icons", isAnimated = true)
}

@Serializable
enum class CrestSurfaceStyle(val badgeLabel: String) {
    STANDARD("Slate"),
    FROSTED_GLASS("Frosted"),
    NEUMORPHIC_SOFT("Soft 3D"),
    WIREFRAME_MATTE("Wireframe"),
    LIQUID_GLASS("Glass"),
    BOTANICAL_SOFT("Organic"),
    CYBER_GLOW("Cyber");

    val isGlassSurface: Boolean
        get() = this == FROSTED_GLASS || this == LIQUID_GLASS
}

@Serializable
enum class CrestColorPreset(
    val displayName: String,
    val bgHex: Long,
    val cardHex: Long,
    val accentHex: Long,
    val isLight: Boolean,
    val tagline: String = "",
    val surfaceStyle: CrestSurfaceStyle = CrestSurfaceStyle.STANDARD,
    val isDesignerKit: Boolean = false,
    val cardElevatedHex: Long = 0L,
    val borderHex: Long = 0L,
    val textPrimaryHex: Long = 0L,
    val textSecondaryHex: Long = 0L,
    val textMutedHex: Long = 0L,
    val accentFgHex: Long = 0L,
    val secondaryAccentHex: Long = 0L,
    val toggleHex: Long = 0L,
    val sliderTrackHex: Long = 0L,
    val bgGradientEndHex: Long = 0L
) {
    // Default Signature Theme
    CREST_SLATE(
        displayName = "Crest Slate",
        bgHex = 0xFF1E2225,
        cardHex = 0xFF282D32,
        accentHex = 0xFFEDE0C4,
        isLight = false,
        tagline = "Signature dark slate & warm cream gold",
        surfaceStyle = CrestSurfaceStyle.STANDARD,
        isDesignerKit = true,
        cardElevatedHex = 0xFF333940,
        borderHex = 0xFF394148,
        textPrimaryHex = 0xFFF3F4F6,
        textSecondaryHex = 0xFF9EA6AF,
        textMutedHex = 0xFF707982,
        accentFgHex = 0xFF14171A,
        secondaryAccentHex = 0xFF38BDF8,
        toggleHex = 0xFF34D399,
        sliderTrackHex = 0xFF363D43,
        bgGradientEndHex = 0xFF191D20
    ),

    // 9 Designer UI Kit Themes (including Live Adjustable Frosted Glass)
    FROSTED_GLASS(
        displayName = "Frosted Glass",
        bgHex = 0xFF191C22,
        cardHex = 0xFF252932,
        accentHex = 0xFFF3EFE8,
        isLight = false,
        tagline = "Real translucent frosted glass with 0.6–0.9 glossiness",
        surfaceStyle = CrestSurfaceStyle.FROSTED_GLASS,
        isDesignerKit = true,
        cardElevatedHex = 0xFF333944,
        borderHex = 0xFFE6EDF5,
        textPrimaryHex = 0xFFFFFFFF,
        textSecondaryHex = 0xFFE2E8F0,
        textMutedHex = 0xFFC5CFD9,
        accentFgHex = 0xFF14171C,
        secondaryAccentHex = 0xFF93C5FD,
        toggleHex = 0xFF34D399,
        sliderTrackHex = 0xFF3A414E,
        bgGradientEndHex = 0xFF12151A
    ),
    BLUSH_CLAY(
        displayName = "Blush Clay",
        bgHex = 0xFFF0E9E1,
        cardHex = 0xFFFAF7F2,
        accentHex = 0xFFE49D8B,
        isLight = true,
        tagline = "Soft 3D cream clay, dusty peach & pastel mint",
        surfaceStyle = CrestSurfaceStyle.NEUMORPHIC_SOFT,
        isDesignerKit = true,
        cardElevatedHex = 0xFFE8DDD0,
        borderHex = 0xFFDCCEC0,
        textPrimaryHex = 0xFF28211E,
        textSecondaryHex = 0xFF6B5F58,
        textMutedHex = 0xFF94877E,
        accentFgHex = 0xFF2B1813,
        secondaryAccentHex = 0xFF8CCAC0,
        toggleHex = 0xFFE29684,
        sliderTrackHex = 0xFFE1D5C7,
        bgGradientEndHex = 0xFFEAE0D6
    ),
    NORDIC_SLATE(
        displayName = "Nordic Slate",
        bgHex = 0xFF47555A,
        cardHex = 0xFF5A6A70,
        accentHex = 0xFFF4F8FA,
        isLight = false,
        tagline = "Matte blue-grey slate with crisp white wireframe",
        surfaceStyle = CrestSurfaceStyle.WIREFRAME_MATTE,
        isDesignerKit = true,
        cardElevatedHex = 0xFF67787F,
        borderHex = 0xFFD9E6EA,
        textPrimaryHex = 0xFFFFFFFF,
        textSecondaryHex = 0xFFDAE6EA,
        textMutedHex = 0xFFB6C8CE,
        accentFgHex = 0xFF253236,
        secondaryAccentHex = 0xFFB7CFD6,
        toggleHex = 0xFFC7E0E6,
        sliderTrackHex = 0xFF3D4A4F,
        bgGradientEndHex = 0xFF3E4B50
    ),
    LIQUID_GLASS(
        displayName = "Liquid Glass",
        bgHex = 0xFFE9ECF6,
        cardHex = 0xFFF7F9FF,
        accentHex = 0xFF6D54F8,
        isLight = true,
        tagline = "Frosted pearl glass with iris violet & aqua glow",
        surfaceStyle = CrestSurfaceStyle.LIQUID_GLASS,
        isDesignerKit = true,
        cardElevatedHex = 0xFFE2E8FA,
        borderHex = 0xFFB8C6F2,
        textPrimaryHex = 0xFF171928,
        textSecondaryHex = 0xFF555D7A,
        textMutedHex = 0xFF818AA8,
        accentFgHex = 0xFFFFFFFF,
        secondaryAccentHex = 0xFF34CFC3,
        toggleHex = 0xFF34CFC3,
        sliderTrackHex = 0xFFD5DDF2,
        bgGradientEndHex = 0xFFDFE6F8
    ),
    SAGE_DUNE(
        displayName = "Sage Dune",
        bgHex = 0xFFCBD6D0,
        cardHex = 0xFFEEF2ED,
        accentHex = 0xFFD18E52,
        isLight = true,
        tagline = "Misty celadon sage cards with terracotta amber",
        surfaceStyle = CrestSurfaceStyle.BOTANICAL_SOFT,
        isDesignerKit = true,
        cardElevatedHex = 0xFFDCE5DF,
        borderHex = 0xFFB1C1B9,
        textPrimaryHex = 0xFF202C28,
        textSecondaryHex = 0xFF52645E,
        textMutedHex = 0xFF768982,
        accentFgHex = 0xFFFFFFFF,
        secondaryAccentHex = 0xFF679289,
        toggleHex = 0xFF679289,
        sliderTrackHex = 0xFFBFCDC6,
        bgGradientEndHex = 0xFFC0CEC7
    ),
    CORAL_OS(
        displayName = "Coral OS",
        bgHex = 0xFF212E32,
        cardHex = 0xFF2A3B41,
        accentHex = 0xFFFF918A,
        isLight = false,
        tagline = "Tactical dark teal surfaces with glowing coral",
        surfaceStyle = CrestSurfaceStyle.CYBER_GLOW,
        isDesignerKit = true,
        cardElevatedHex = 0xFF34484F,
        borderHex = 0xFF546870,
        textPrimaryHex = 0xFFF5EFEA,
        textSecondaryHex = 0xFFB2C4C8,
        textMutedHex = 0xFF7E9499,
        accentFgHex = 0xFF1A2427,
        secondaryAccentHex = 0xFF8CC084,
        toggleHex = 0xFFFF918A,
        sliderTrackHex = 0xFF1A2529,
        bgGradientEndHex = 0xFF1B262A
    ),
    SOLAR_NEO(
        displayName = "Solar Neo",
        bgHex = 0xFFF2F2EF,
        cardHex = 0xFFFFFFFF,
        accentHex = 0xFFFFBE3B,
        isLight = true,
        tagline = "Pure tactile white neomorphism & sunny gold",
        surfaceStyle = CrestSurfaceStyle.NEUMORPHIC_SOFT,
        isDesignerKit = true,
        cardElevatedHex = 0xFFE9E9E4,
        borderHex = 0xFFE0E0D9,
        textPrimaryHex = 0xFF242421,
        textSecondaryHex = 0xFF6B6B65,
        textMutedHex = 0xFF94948C,
        accentFgHex = 0xFF2B2006,
        secondaryAccentHex = 0xFFF59E0B,
        toggleHex = 0xFFFFB82E,
        sliderTrackHex = 0xFFE2E2DB,
        bgGradientEndHex = 0xFFEBEBE6
    ),
    OLIVE_KIT(
        displayName = "Olive Kit",
        bgHex = 0xFFF3EFE6,
        cardHex = 0xFFFBF9F3,
        accentHex = 0xFF556347,
        isLight = true,
        tagline = "Editorial warm ivory, oat & deep olive green",
        surfaceStyle = CrestSurfaceStyle.BOTANICAL_SOFT,
        isDesignerKit = true,
        cardElevatedHex = 0xFFE8E0CF,
        borderHex = 0xFFD9D0BE,
        textPrimaryHex = 0xFF1F241A,
        textSecondaryHex = 0xFF5E6656,
        textMutedHex = 0xFF88907F,
        accentFgHex = 0xFFFAF8F2,
        secondaryAccentHex = 0xFF9BA88D,
        toggleHex = 0xFF556347,
        sliderTrackHex = 0xFFDCD3C2,
        bgGradientEndHex = 0xFFECE6D9
    ),
    CALM_FOREST(
        displayName = "Calm Forest",
        bgHex = 0xFFFAF9F4,
        cardHex = 0xFFFFFFFF,
        accentHex = 0xFF0F5132,
        isLight = true,
        tagline = "Serene ivory, deep forest green & soft mint",
        surfaceStyle = CrestSurfaceStyle.BOTANICAL_SOFT,
        isDesignerKit = true,
        cardElevatedHex = 0xFFECEAE2,
        borderHex = 0xFFD6D3C8,
        textPrimaryHex = 0xFF0E2419,
        textSecondaryHex = 0xFF4F6458,
        textMutedHex = 0xFF7A8E82,
        accentFgHex = 0xFFFAF9F4,
        secondaryAccentHex = 0xFFB7D9C1,
        toggleHex = 0xFF0F5132,
        sliderTrackHex = 0xFFD6D3C8,
        bgGradientEndHex = 0xFFF2F0E8
    ),

    // Classic & Developer Palettes (kept for full backwards compatibility)
    PURE_BLACK("Pure Black", 0xFF000000, 0xFF111214, 0xFFF3F4F6, false, "AMOLED obsidian black"),
    DARK("Dark", 0xFF141619, 0xFF1E2227, 0xFFF3F4F6, false, "Clean neutral dark"),
    LIGHT("Light", 0xFFF2F4F7, 0xFFFFFFFF, 0xFF111827, true, "Crisp minimal light"),
    ONE_DARK_PRO("One Dark Pro", 0xFF21252B, 0xFF282C34, 0xFF61AFEF, false, "Atom One Dark blue"),
    GITHUB_DARK("GitHub Dark", 0xFF0D1117, 0xFF161B22, 0xFF58A6FF, false, "GitHub midnight dark"),
    GITHUB_LIGHT("GitHub Light", 0xFFF6F8FA, 0xFFFFFFFF, 0xFF0969DA, true, "GitHub clean light"),
    DRACULA("Dracula", 0xFF1E1F29, 0xFF282A36, 0xFFBD93F9, false, "Violet vampire dark"),
    NIGHT_OWL("Night Owl", 0xFF011627, 0xFF0B253A, 0xFF82AAFF, false, "Deep navy blue night"),
    CATPPUCCIN_MOCHA("Catppuccin Mocha", 0xFF181825, 0xFF1E1E2E, 0xFFCBA6F7, false, "Cozy pastel mauve dark"),
    CATPPUCCIN_LATTE("Catppuccin Latte", 0xFFEFF1F5, 0xFFFFFFFF, 0xFF1E66F5, true, "Soft pastel latte light"),
    NORD("Nord", 0xFF2E3440, 0xFF3B4252, 0xFF88C0D0, false, "Arctic frost blue-grey"),
    ROSE_PINE("Rosé Pine", 0xFF191724, 0xFF1F1D2E, 0xFFEBBCBA, false, "Muted rose & twilight"),
    GRUVBOX_DARK("Gruvbox Dark", 0xFF1D2021, 0xFF282828, 0xFFFABD2F, false, "Retro warm amber dark"),
    EVERFOREST("Everforest", 0xFF272E33, 0xFF2D353B, 0xFFA7C080, false, "Soft forest moss dark");

    val isGlassTheme: Boolean
        get() = surfaceStyle.isGlassSurface

    companion object {
        val designerKits: List<CrestColorPreset>
            get() = entries.filter { it.isDesignerKit }

        val classicPalettes: List<CrestColorPreset>
            get() = entries.filter { !it.isDesignerKit }
    }
}

@Serializable
data class CustomCalendarEventUi(
    val id: String,
    val title: String,
    val dateIso: String, // yyyy-MM-dd
    val timeLabel: String = "All day",
    val notes: String = ""
)

enum class HubOverlayAction {
    PICK_CONVERT_FILES,
    PICK_CONVERTER_FOLDER,
    PICK_SHELF_FILES,
    PICK_WALLPAPER_FOLDER,
    PICK_DOWNLOADER_COOKIES,
    START_SCREEN_RECORD,
    START_SONG_INTERNAL_AUDIO,
    REQUEST_MIC_PERMISSION,
    REQUEST_CAMERA_PERMISSION,
    REQUEST_CALENDAR_PERMISSION,
    REQUEST_MEDIA_STORAGE_PERMISSION,
    PICK_COLOR_FROM_IMAGE
}
