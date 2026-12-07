package com.example.iconstudio

import org.json.JSONObject

enum class IconSourceMode(val label: String) {
    LIBRARY("Icon Library"),
    GALLERY("Gallery Import"),
    TEXT_LOGO("Text / Monogram")
}

enum class IconBackgroundStyle(val label: String) {
    SOLID("Solid"),
    LINEAR_GRADIENT("Linear"),
    RADIAL_GRADIENT("Radial"),
    TRANSPARENT("Transparent")
}

enum class GalleryScaleMode(val label: String) {
    ORIGINAL("Original"),
    FIT("Fit"),
    FILL("Fill"),
    CROP("Crop")
}

enum class LauncherMaskShape(val label: String) {
    SQUIRCLE("Squircle"),
    ROUNDED_SQUARE("Rounded"),
    CIRCLE("Circle"),
    TEARDROP("Teardrop")
}

enum class IconCategory(val label: String) {
    SYSTEM("System"),
    CALCULATOR_UTILITY("Utility"),
    GAMES("Games"),
    MUSIC_AUDIO("Music & Audio"),
    VIDEO_MEDIA("Video & Media"),
    BROWSER_INTERNET("Browser & Web"),
    EDUCATION_PRODUCTIVITY("Productivity"),
    SOCIAL_COMMUNICATION("Social"),
    SECURITY_DEV("Security & Dev"),
    BUSINESS_FINANCE("Business"),
    MINIMAL_PRO("Minimal Pro"),
    STYLE_3D_GLASS("3D & Glass")
}

data class BuiltInIconSpec(
    val id: String,
    val category: IconCategory,
    val label: String,
    val defaultBg1: String,
    val defaultBg2: String,
    val glyph: String
)

data class IconStudioConfig(
    val sourceMode: IconSourceMode = IconSourceMode.LIBRARY,
    val category: IconCategory = IconCategory.SECURITY_DEV,
    val libraryIconId: String = "code_tag",
    val customText: String = "</>",
    val customSubtitle: String = "",
    val bgStyle: IconBackgroundStyle = IconBackgroundStyle.LINEAR_GRADIENT,
    val bgColorHex: String = "#1A6DFF",
    val bgColor2Hex: String = "#0F172A",
    val gradientAngleDeg: Int = 135,
    val fgColorHex: String = "#FFFFFF",
    val maskShape: LauncherMaskShape = LauncherMaskShape.SQUIRCLE,
    val paddingPercent: Float = 0.18f,
    val fgScale: Float = 1.0f,
    val fgOffsetX: Float = 0f,
    val fgOffsetY: Float = 0f,
    val shadowEnabled: Boolean = true,
    val glassHighlight: Boolean = false,
    val borderEnabled: Boolean = false,
    val borderWidthDp: Float = 0f,
    val borderColorHex: String = "#FFFFFF",
    val monochromeEnabled: Boolean = true,
    val galleryScaleMode: GalleryScaleMode = GalleryScaleMode.FILL,
    val galleryCropZoom: Float = 1.0f,
    val galleryOffsetX: Float = 0f,
    val galleryOffsetY: Float = 0f,
    val galleryRemoveBg: Boolean = false,
    val galleryBgTolerance: Int = 36,
    val galleryRoundedOverlay: Boolean = false
) {
    fun withCleanGalleryDefaults(): IconStudioConfig = copy(
        sourceMode = IconSourceMode.GALLERY,
        paddingPercent = 0f,
        fgScale = 1.0f,
        fgOffsetX = 0f,
        fgOffsetY = 0f,
        bgStyle = IconBackgroundStyle.TRANSPARENT,
        shadowEnabled = false,
        glassHighlight = false,
        borderEnabled = false,
        borderWidthDp = 0f,
        galleryScaleMode = GalleryScaleMode.FILL,
        galleryCropZoom = 1.0f,
        galleryOffsetX = 0f,
        galleryOffsetY = 0f,
        galleryRoundedOverlay = false
    )

    fun toJson(): String = JSONObject().apply {
        put("sourceMode", sourceMode.name)
        put("category", category.name)
        put("libraryIconId", libraryIconId)
        put("customText", customText)
        put("customSubtitle", customSubtitle)
        put("bgStyle", bgStyle.name)
        put("bgColorHex", bgColorHex)
        put("bgColor2Hex", bgColor2Hex)
        put("gradientAngleDeg", gradientAngleDeg)
        put("fgColorHex", fgColorHex)
        put("maskShape", maskShape.name)
        put("paddingPercent", paddingPercent.toDouble())
        put("fgScale", fgScale.toDouble())
        put("fgOffsetX", fgOffsetX.toDouble())
        put("fgOffsetY", fgOffsetY.toDouble())
        put("shadowEnabled", shadowEnabled)
        put("glassHighlight", glassHighlight)
        put("borderEnabled", borderEnabled)
        put("borderWidthDp", borderWidthDp.toDouble())
        put("borderColorHex", borderColorHex)
        put("monochromeEnabled", monochromeEnabled)
        put("galleryScaleMode", galleryScaleMode.name)
        put("galleryCropZoom", galleryCropZoom.toDouble())
        put("galleryOffsetX", galleryOffsetX.toDouble())
        put("galleryOffsetY", galleryOffsetY.toDouble())
        put("galleryRemoveBg", galleryRemoveBg)
        put("galleryBgTolerance", galleryBgTolerance)
        put("galleryRoundedOverlay", galleryRoundedOverlay)
    }.toString()

    companion object {
        fun fromJsonOrDefault(jsonStr: String?, fallbackColorHex: String = "#1A6DFF"): IconStudioConfig {
            if (jsonStr.isNullOrBlank()) {
                return IconStudioConfig(
                    bgColorHex = fallbackColorHex,
                    bgColor2Hex = darkenHex(fallbackColorHex)
                )
            }
            return runCatching {
                val obj = JSONObject(jsonStr)
                val parsedBorderW = obj.optDouble("borderWidthDp", 0.0).toFloat().coerceIn(0f, 8f)
                val parsedBorderEnabled = if (obj.has("borderEnabled")) {
                    obj.optBoolean("borderEnabled", false)
                } else {
                    parsedBorderW > 0.1f
                }
                IconStudioConfig(
                    sourceMode = runCatching { IconSourceMode.valueOf(obj.optString("sourceMode")) }.getOrDefault(IconSourceMode.LIBRARY),
                    category = runCatching { IconCategory.valueOf(obj.optString("category")) }.getOrDefault(IconCategory.SECURITY_DEV),
                    libraryIconId = obj.optString("libraryIconId", "code_tag"),
                    customText = obj.optString("customText", "</>"),
                    customSubtitle = obj.optString("customSubtitle", ""),
                    bgStyle = runCatching { IconBackgroundStyle.valueOf(obj.optString("bgStyle")) }.getOrDefault(IconBackgroundStyle.LINEAR_GRADIENT),
                    bgColorHex = obj.optString("bgColorHex", fallbackColorHex),
                    bgColor2Hex = obj.optString("bgColor2Hex", darkenHex(fallbackColorHex)),
                    gradientAngleDeg = obj.optInt("gradientAngleDeg", 135),
                    fgColorHex = obj.optString("fgColorHex", "#FFFFFF"),
                    maskShape = runCatching { LauncherMaskShape.valueOf(obj.optString("maskShape")) }.getOrDefault(LauncherMaskShape.SQUIRCLE),
                    paddingPercent = obj.optDouble("paddingPercent", 0.18).toFloat().coerceIn(0f, 0.38f),
                    fgScale = obj.optDouble("fgScale", 1.0).toFloat().coerceIn(0.5f, 1.8f),
                    fgOffsetX = obj.optDouble("fgOffsetX", 0.0).toFloat().coerceIn(-0.35f, 0.35f),
                    fgOffsetY = obj.optDouble("fgOffsetY", 0.0).toFloat().coerceIn(-0.35f, 0.35f),
                    shadowEnabled = obj.optBoolean("shadowEnabled", true),
                    glassHighlight = obj.optBoolean("glassHighlight", false),
                    borderEnabled = parsedBorderEnabled,
                    borderWidthDp = parsedBorderW,
                    borderColorHex = obj.optString("borderColorHex", "#FFFFFF"),
                    monochromeEnabled = obj.optBoolean("monochromeEnabled", true),
                    galleryScaleMode = runCatching { GalleryScaleMode.valueOf(obj.optString("galleryScaleMode")) }.getOrDefault(GalleryScaleMode.FILL),
                    galleryCropZoom = obj.optDouble("galleryCropZoom", 1.0).toFloat().coerceIn(0.6f, 3.0f),
                    galleryOffsetX = obj.optDouble("galleryOffsetX", 0.0).toFloat().coerceIn(-0.5f, 0.5f),
                    galleryOffsetY = obj.optDouble("galleryOffsetY", 0.0).toFloat().coerceIn(-0.5f, 0.5f),
                    galleryRemoveBg = obj.optBoolean("galleryRemoveBg", false),
                    galleryBgTolerance = obj.optInt("galleryBgTolerance", 36).coerceIn(8, 100),
                    galleryRoundedOverlay = obj.optBoolean("galleryRoundedOverlay", false)
                )
            }.getOrElse {
                IconStudioConfig(bgColorHex = fallbackColorHex, bgColor2Hex = darkenHex(fallbackColorHex))
            }
        }

        fun darkenHex(hex: String): String {
            val clean = hex.removePrefix("#")
            if (clean.length != 6) return "#0F172A"
            val r = (clean.substring(0, 2).toIntOrNull(16) ?: 26) * 55 / 100
            val g = (clean.substring(2, 4).toIntOrNull(16) ?: 109) * 55 / 100
            val b = (clean.substring(4, 6).toIntOrNull(16) ?: 255) * 55 / 100
            return String.format("#%02X%02X%02X", r.coerceIn(0, 255), g.coerceIn(0, 255), b.coerceIn(0, 255))
        }
    }
}

object IconLibraryCatalog {
    val colorSwatches = listOf(
        "#1A6DFF", "#0EA5E9", "#059669", "#D97706",
        "#D92B2B", "#7C3AED", "#DB2777", "#0F172A",
        "#1E293B", "#0891B2", "#4F46E5", "#16A34A"
    )

    val icons: List<BuiltInIconSpec> = listOf(
        // 1. System
        BuiltInIconSpec("sys_gear", IconCategory.SYSTEM, "System Gear", "#334155", "#0F172A", "GEAR"),
        BuiltInIconSpec("sys_sliders", IconCategory.SYSTEM, "Control Panel", "#1E293B", "#090F1D", "SLIDERS"),
        BuiltInIconSpec("sys_compass", IconCategory.SYSTEM, "Navigator", "#2563EB", "#1E3A8A", "COMPASS"),
        BuiltInIconSpec("sys_grid", IconCategory.SYSTEM, "App Drawer", "#475569", "#1E293B", "GRID"),

        // 2. Calculator & Utility
        BuiltInIconSpec("util_calc", IconCategory.CALCULATOR_UTILITY, "Calculator", "#D97706", "#92400E", "CALC"),
        BuiltInIconSpec("util_gauge", IconCategory.CALCULATOR_UTILITY, "Speed Meter", "#0EA5E9", "#0369A1", "GAUGE"),
        BuiltInIconSpec("util_flash", IconCategory.CALCULATOR_UTILITY, "Power Utility", "#F59E0B", "#B45309", "BOLT"),
        BuiltInIconSpec("util_wrench", IconCategory.CALCULATOR_UTILITY, "Toolbox", "#3B82F6", "#1D4ED8", "WRENCH"),

        // 3. Games & Entertainment
        BuiltInIconSpec("game_pad", IconCategory.GAMES, "Arcade Pad", "#7C3AED", "#4C1D95", "GAMEPAD"),
        BuiltInIconSpec("game_dice", IconCategory.GAMES, "Tabletop Dice", "#E11D48", "#881337", "DICE"),
        BuiltInIconSpec("game_trophy", IconCategory.GAMES, "Championship", "#D97706", "#78350F", "TROPHY"),
        BuiltInIconSpec("game_rocket", IconCategory.GAMES, "Space Launch", "#6366F1", "#312E81", "ROCKET"),

        // 4. Music & Audio
        BuiltInIconSpec("music_note", IconCategory.MUSIC_AUDIO, "Pulse Note", "#DB2777", "#831843", "MUSIC_NOTE"),
        BuiltInIconSpec("music_eq", IconCategory.MUSIC_AUDIO, "Equalizer", "#9333EA", "#581C87", "EQUALIZER"),
        BuiltInIconSpec("music_phones", IconCategory.MUSIC_AUDIO, "Studio Audio", "#0891B2", "#164E63", "HEADPHONES"),
        BuiltInIconSpec("music_disc", IconCategory.MUSIC_AUDIO, "Vinyl Spin", "#1E293B", "#020617", "DISC"),

        // 5. Video & Media
        BuiltInIconSpec("vid_play", IconCategory.VIDEO_MEDIA, "Stream Play", "#DC2626", "#7F1D1D", "PLAY"),
        BuiltInIconSpec("vid_clapper", IconCategory.VIDEO_MEDIA, "Cinema Studio", "#27272A", "#09090B", "CLAPPER"),
        BuiltInIconSpec("vid_cam", IconCategory.VIDEO_MEDIA, "Lens Pro", "#0284C7", "#0C4A6E", "CAMERA"),
        BuiltInIconSpec("vid_tv", IconCategory.VIDEO_MEDIA, "Cast Screen", "#4F46E5", "#1E1B4B", "MONITOR"),

        // 6. Browser & Internet
        BuiltInIconSpec("web_globe", IconCategory.BROWSER_INTERNET, "Web Globe", "#1A6DFF", "#0F172A", "GLOBE"),
        BuiltInIconSpec("web_wifi", IconCategory.BROWSER_INTERNET, "Signal Wave", "#059669", "#064E3B", "WIFI"),
        BuiltInIconSpec("web_link", IconCategory.BROWSER_INTERNET, "Hyperlink", "#2563EB", "#1E40AF", "LINK"),
        BuiltInIconSpec("web_cloud", IconCategory.BROWSER_INTERNET, "Cloud Portal", "#0284C7", "#075985", "CLOUD"),

        // 7. Education & Productivity
        BuiltInIconSpec("edu_book", IconCategory.EDUCATION_PRODUCTIVITY, "Study Reader", "#059669", "#065F46", "BOOK"),
        BuiltInIconSpec("edu_cap", IconCategory.EDUCATION_PRODUCTIVITY, "Academy", "#4338CA", "#1E1B4B", "CAP"),
        BuiltInIconSpec("edu_check", IconCategory.EDUCATION_PRODUCTIVITY, "Task Checklist", "#16A34A", "#14532D", "CHECKLIST"),
        BuiltInIconSpec("edu_cal", IconCategory.EDUCATION_PRODUCTIVITY, "Planner Grid", "#EA580C", "#7C2D12", "CALENDAR"),

        // 8. Social & Communication
        BuiltInIconSpec("soc_chat", IconCategory.SOCIAL_COMMUNICATION, "Chat Bubble", "#0EA5E9", "#0369A1", "CHAT"),
        BuiltInIconSpec("soc_send", IconCategory.SOCIAL_COMMUNICATION, "Direct Send", "#2563EB", "#1D4ED8", "SEND"),
        BuiltInIconSpec("soc_bell", IconCategory.SOCIAL_COMMUNICATION, "Live Alerts", "#F59E0B", "#92400E", "BELL"),
        BuiltInIconSpec("soc_users", IconCategory.SOCIAL_COMMUNICATION, "Community", "#8B5CF6", "#4C1D95", "USERS"),

        // 9. Security & Developer Tools
        BuiltInIconSpec("code_tag", IconCategory.SECURITY_DEV, "Zenix Code </>", "#1A6DFF", "#090F1D", "CODE_TAG"),
        BuiltInIconSpec("dev_shield", IconCategory.SECURITY_DEV, "Vault Shield", "#059669", "#022C22", "SHIELD"),
        BuiltInIconSpec("dev_terminal", IconCategory.SECURITY_DEV, "CLI Terminal", "#0F172A", "#020617", "TERMINAL"),
        BuiltInIconSpec("dev_bug", IconCategory.SECURITY_DEV, "Audit Radar", "#DC2626", "#450A0A", "RADAR"),

        // 10. Business & Finance
        BuiltInIconSpec("fin_wallet", IconCategory.BUSINESS_FINANCE, "Smart Wallet", "#0D9488", "#134E4A", "WALLET"),
        BuiltInIconSpec("fin_chart", IconCategory.BUSINESS_FINANCE, "Analytics Bar", "#2563EB", "#172554", "CHART"),
        BuiltInIconSpec("fin_case", IconCategory.BUSINESS_FINANCE, "Enterprise", "#334155", "#0F172A", "BRIEFCASE"),
        BuiltInIconSpec("fin_coin", IconCategory.BUSINESS_FINANCE, "Ledger Coin", "#CA8A04", "#713F12", "COIN"),

        // 11. Minimal & Professional
        BuiltInIconSpec("min_prism", IconCategory.MINIMAL_PRO, "Zenith Prism", "#18181B", "#09090B", "PRISM"),
        BuiltInIconSpec("min_dot", IconCategory.MINIMAL_PRO, "Focus Ring", "#1E293B", "#0F172A", "FOCUS_RING"),
        BuiltInIconSpec("min_hex", IconCategory.MINIMAL_PRO, "Hex Core", "#0F766E", "#042F2E", "HEXAGON"),
        BuiltInIconSpec("min_diamond", IconCategory.MINIMAL_PRO, "Facet Gem", "#4338CA", "#1E1B4B", "DIAMOND"),

        // 12. 3D, Gradient & Glass
        BuiltInIconSpec("glass_orb", IconCategory.STYLE_3D_GLASS, "Glass Orb", "#3B82F6", "#8B5CF6", "GLASS_ORB"),
        BuiltInIconSpec("glass_cube", IconCategory.STYLE_3D_GLASS, "3D Isometric Cube", "#06B6D4", "#3B82F6", "CUBE_3D"),
        BuiltInIconSpec("glass_layers", IconCategory.STYLE_3D_GLASS, "Frosted Layers", "#EC4899", "#6366F1", "LAYERS"),
        BuiltInIconSpec("glass_aurora", IconCategory.STYLE_3D_GLASS, "Aurora Ring", "#10B981", "#0EA5E9", "AURORA")
    )

    fun byCategory(category: IconCategory): List<BuiltInIconSpec> =
        icons.filter { it.category == category }

    fun findById(id: String): BuiltInIconSpec =
        icons.firstOrNull { it.id == id } ?: icons.first { it.id == "code_tag" }
}
