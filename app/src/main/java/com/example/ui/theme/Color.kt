package com.example.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

// =========================================================================
// Modern Material 3 Expressive Base Tokens — Deep Obsidian Slate & Electric Cobalt
// Zero green UI chrome: layered blue-slate surfaces + vibrant cobalt & indigo accents.
// =========================================================================
private val SlateBgTop = Color(0xFF121620)
private val SlateBgMid = Color(0xFF0E121B)
private val SlateBgDeep = Color(0xFF0A0D14)
private val SlateSurface = Color(0xFF141925)
private val SlateSurfaceContainer = Color(0xFF1A2130)
private val SlateSurfaceHigh = Color(0xFF222B3E)
private val SlateSurfaceHighest = Color(0xFF2B364E)
private val SlateOutline = Color(0xFF3A4763)
private val SlateOutlineSubtle = Color(0xFF242D42)

private val CardFillTopDefault = Color(0xFF1A2130)
private val CardFillBottomDefault = Color(0xFF151B28)
private val DockFillTopDefault = Color(0xFF19202F)
private val DockFillBottomDefault = Color(0xFF131824)
private val SpecularTopDefault = Color(0x1EFFFFFF)
private val SpecularMidDefault = Color(0x0AFFFFFF)
private val SpecularBottomDefault = Color(0x45000000)
private val InnerSheenDefault = Color(0x0BFFFFFF)

private val ElevatedBaseDefault = Color(0xFF1B2232)
private val ElevatedTopDefault = Color(0xFF222B3F)
private val ElevatedBottomDefault = Color(0xFF171E2C)
private val ShadowLightDefault = Color(0x2B3B4B6B)
private val ShadowDarkDefault = Color(0xCC06080E)
private val WellFillDefault = Color(0xFF10141F)
private val WellInnerDarkDefault = Color(0xA605070C)
private val WellInnerLightDefault = Color(0x18FFFFFF)

// Electric Cobalt & Deep Indigo Accent System (NO GREEN)
private val CobaltPrimary = Color(0xFF74A2FF)
private val CobaltBright = Color(0xFFA0C0FF)
private val CobaltContainer = Color(0xFF1D3366)
private val CobaltOnPrimary = Color(0xFF061A42)

private val IndigoSecondary = Color(0xFFB4BCFF)
private val AmberTertiary = Color(0xFFF2B078)
private val CoralDanger = Color(0xFFFF7B7B)
private val CoralDangerContainer = Color(0xFF471E24)

private val CrispTextPrimary = Color(0xFFEEF2FA)
private val CrispTextSecondary = Color(0xFF9FAAC2)
private val CrispTextMuted = Color(0xFF6B7791)

// =========================================================================
// Full Curated Modern App Themes (5 Dark Studio Themes + Cloud Daylight Light Mode)
// Zero green UI chrome across all palettes.
// =========================================================================
@Immutable
data class AcasAppThemePalette(
    val id: String,
    val displayName: String,
    val subtitle: String,
    val isDark: Boolean,
    val bgTop: Color,
    val bgMid: Color,
    val bgDeep: Color,
    val surface: Color,
    val surfaceContainer: Color,
    val surfaceHigh: Color,
    val surfaceHighest: Color,
    val outline: Color,
    val outlineSubtle: Color,
    val glassFillTop: Color,
    val glassFillBottom: Color,
    val glassDockTop: Color,
    val glassDockBottom: Color,
    val glassSpecularTop: Color,
    val glassSpecularMid: Color,
    val glassSpecularBottom: Color,
    val glassInnerSheen: Color,
    val neuBase: Color,
    val neuConvexTop: Color,
    val neuConvexBottom: Color,
    val neuLightShadow: Color,
    val neuDarkShadow: Color,
    val neuWellFill: Color,
    val neuWellInnerDark: Color,
    val neuWellInnerLight: Color,
    val accentPrimary: Color,
    val accentBright: Color,
    val accentContainer: Color,
    val onAccent: Color,
    val secondary: Color,
    val tertiary: Color,
    val danger: Color,
    val dangerContainer: Color,
    val premoveAccent: Color,
    val premoveContainer: Color,
    val onPremoveContainer: Color,
    val qualityBrilliant: Color,
    val qualityBest: Color,
    val qualityGood: Color,
    val qualityBook: Color,
    val qualityInaccuracy: Color,
    val qualityMistake: Color,
    val qualityBlunder: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val overheadGlow: Color,
    val ambientWarmth: Color,
    // 2026 Soft Bento Pastel Card & Floating Dock Tokens (Non-Purple Ceramic Slate + Cobalt)
    val cardPeach: Color = if (isDark) Color(0xFF231D1A) else Color(0xFFFDF3EA),
    val cardPeriwinkle: Color = if (isDark) Color(0xFF162133) else Color(0xFFEAF2FE),
    val cardLavender: Color = if (isDark) Color(0xFF172230) else Color(0xFFEFF5FC),
    val cardCeramic: Color = if (isDark) Color(0xFF151C28) else Color(0xFFFFFFFF),
    val dockSurface: Color = if (isDark) Color(0xF5151C29) else Color(0xFAFFFFFF),
    val dockIconInactive: Color = if (isDark) Color(0xFF94A3B8) else Color(0xFF475569),
    val tickActiveWarm: Color = if (isDark) Color(0xFFD6A98F) else Color(0xFFB3704B),
    val tickInactive: Color = if (isDark) Color(0x30FFFFFF) else Color(0xD9FFFFFF),
    /** Hairline border for unselected cards and chips: the palette outline on dark, a faint slate on light. */
    val cardHairline: Color = if (isDark) outlineSubtle else Color(0x140F172A)
)

val AcasAppThemes = listOf(
    AcasAppThemePalette(
        id = "soft_pastel_light",
        displayName = "Daylight Slate",
        subtitle = "Soft white & slate blue",
        isDark = false,
        bgTop = Color(0xFFF8F9FA),
        bgMid = Color(0xFFF2F5F7),
        bgDeep = Color(0xFFE8EEF3),
        surface = Color(0xFFFFFFFF),
        surfaceContainer = Color(0xFFEFF3F6),
        surfaceHigh = Color(0xFFE4EBF0),
        surfaceHighest = Color(0xFFD7E2E9),
        outline = Color(0xFFC1CCD5),
        outlineSubtle = Color(0xFFDFE6EB),
        glassFillTop = Color(0xFFFFFFFF),
        glassFillBottom = Color(0xFFF8F9FA),
        glassDockTop = Color(0xFAFFFFFF),
        glassDockBottom = Color(0xF5F8FAFC),
        glassSpecularTop = Color(0xF2FFFFFF),
        glassSpecularMid = Color(0x66FFFFFF),
        glassSpecularBottom = Color(0x140F172A),
        glassInnerSheen = Color(0x66FFFFFF),
        neuBase = Color(0xFFFFFFFF),
        neuConvexTop = Color(0xFFFFFFFF),
        neuConvexBottom = Color(0xFFEFF3F6),
        neuLightShadow = Color(0xE6FFFFFF),
        neuDarkShadow = Color(0x180F172A),
        neuWellFill = Color(0xFFEEF3F9),
        neuWellInnerDark = Color(0x160F172A),
        neuWellInnerLight = Color(0xD9FFFFFF),
        accentPrimary = Color(0xFF173E67),
        accentBright = Color(0xFF315D83),
        accentContainer = Color(0xFFDFEAF2),
        onAccent = Color(0xFFFFFFFF),
        secondary = Color(0xFF396A8D),
        tertiary = Color(0xFFC26D3A),
        danger = Color(0xFFE11D48),
        dangerContainer = Color(0xFFFFE4E6),
        premoveAccent = Color(0xFF396A8D),
        premoveContainer = Color(0xFFE0F2FE),
        onPremoveContainer = Color(0xFF075985),
        qualityBrilliant = Color(0xFF0891B2),
        qualityBest = Color(0xFF173E67),
        qualityGood = Color(0xFF3B82F6),
        qualityBook = Color(0xFFA67B5B),
        qualityInaccuracy = Color(0xFFD97706),
        qualityMistake = Color(0xFFEA580C),
        qualityBlunder = Color(0xFFE11D48),
        textPrimary = Color(0xFF172633),
        textSecondary = Color(0xFF536676),
        textMuted = Color(0xFF758592),
        overheadGlow = Color(0x0A7DA0CA),
        ambientWarmth = Color(0x067DA0CA),
        cardPeach = Color(0xFFFDF3EA),
        cardPeriwinkle = Color(0xFFF0F5F8),
        cardLavender = Color(0xFFF2F5F7),
        cardCeramic = Color(0xFFFFFFFF),
        dockSurface = Color(0xFAFFFFFF),
        dockIconInactive = Color(0xFF475569),
        tickActiveWarm = Color(0xFFB3704B),
        tickInactive = Color(0xE6FFFFFF)
    ),
    AcasAppThemePalette(
        id = "deep_tide",
        displayName = "Matte Midnight",
        subtitle = "Matte charcoal & muted blue",
        isDark = true,
        bgTop = Color(0xFF242321),
        bgMid = Color(0xFF1C1B19),
        bgDeep = Color(0xFF151514),
        surface = Color(0xFF242320),
        surfaceContainer = Color(0xFF2B2A27),
        surfaceHigh = Color(0xFF353431),
        surfaceHighest = Color(0xFF41403C),
        outline = Color(0xFF77736D),
        outlineSubtle = Color(0xFF46443F),
        glassFillTop = Color(0xFF2D2C29),
        glassFillBottom = Color(0xFF242320),
        glassDockTop = Color(0xFF2B2A27),
        glassDockBottom = Color(0xFF242320),
        glassSpecularTop = Color(0x18FFFFFF),
        glassSpecularMid = Color(0x08FFFFFF),
        glassSpecularBottom = Color(0x52000000),
        glassInnerSheen = Color(0x0AFFFFFF),
        neuBase = Color(0xFF292825),
        neuConvexTop = Color(0xFF353431),
        neuConvexBottom = Color(0xFF1E1D1B),
        neuLightShadow = Color(0x1C8B8881),
        neuDarkShadow = Color(0xAA090909),
        neuWellFill = Color(0xFF1B1A18),
        neuWellInnerDark = Color(0x99090908),
        neuWellInnerLight = Color(0x12FFFFFF),
        accentPrimary = Color(0xFF94C5F1),
        accentBright = Color(0xFFD6EAFB),
        accentContainer = Color(0xFF293D4F),
        onAccent = Color(0xFF102230),
        secondary = Color(0xFFB0C4D4),
        tertiary = Color(0xFFE6B986),
        danger = Color(0xFFFF9AA2),
        dangerContainer = Color(0xFF4A2028),
        premoveAccent = Color(0xFF90BDEA),
        premoveContainer = Color(0xFF283A4A),
        onPremoveContainer = Color(0xFFE0F0FF),
        qualityBrilliant = Color(0xFF8BD5D1),
        qualityBest = Color(0xFF94C5F1),
        qualityGood = Color(0xFFA9C9E2),
        qualityBook = Color(0xFFD3B79A),
        qualityInaccuracy = Color(0xFFF1C66B),
        qualityMistake = Color(0xFFF2A66C),
        qualityBlunder = Color(0xFFFF9AA2),
        textPrimary = Color(0xFFF2F0EC),
        textSecondary = Color(0xFFCCC8C1),
        textMuted = Color(0xFFA7A39B),
        overheadGlow = Color(0x054F7CA3),
        ambientWarmth = Color(0x04B1A89D),
        cardPeach = Color(0xFF2D2925),
        cardPeriwinkle = Color(0xFF292D30),
        cardLavender = Color(0xFF2B2B2B),
        cardCeramic = Color(0xFF292825),
        dockSurface = Color(0xFF242320),
        dockIconInactive = Color(0xFFCCC8C1),
        tickActiveWarm = Color(0xFFD8BCA4),
        tickInactive = Color(0x2EFFFFFF)
    ),
    AcasAppThemePalette(
        id = "midnight_velvet",
        displayName = "Midnight Graphite",
        subtitle = "Warm graphite & soft champagne",
        isDark = true,
        bgTop = Color(0xFF1C1B1A),
        bgMid = Color(0xFF151514),
        bgDeep = Color(0xFF10100F),
        surface = Color(0xFF1D1C1B),
        surfaceContainer = Color(0xFF262523),
        surfaceHigh = Color(0xFF302F2C),
        surfaceHighest = Color(0xFF3B3935),
        outline = Color(0xFF56534C),
        outlineSubtle = Color(0xFF36342F),
        glassFillTop = Color(0xFF292825),
        glassFillBottom = Color(0xFF1D1C1B),
        glassDockTop = Color(0xFF262523),
        glassDockBottom = Color(0xFF1D1C1B),
        glassSpecularTop = Color(0x22FFF5E5),
        glassSpecularMid = Color(0x0AFFF5E5),
        glassSpecularBottom = Color(0x52000000),
        glassInnerSheen = Color(0x0FFFF5E5),
        neuBase = Color(0xFF242320),
        neuConvexTop = Color(0xFF302F2B),
        neuConvexBottom = Color(0xFF1A1917),
        neuLightShadow = Color(0x2E62584B),
        neuDarkShadow = Color(0xCC05070B),
        neuWellFill = Color(0xFF171614),
        neuWellInnerDark = Color(0xAD04060A),
        neuWellInnerLight = Color(0x16FFF5E5),
        accentPrimary = Color(0xFFDFC7A1),
        accentBright = Color(0xFFF1DFC2),
        accentContainer = Color(0xFF514432),
        onAccent = Color(0xFF2B2115),
        secondary = Color(0xFFCFB899),
        tertiary = Color(0xFFF59E0B),
        danger = Color(0xFFFB7185),
        dangerContainer = Color(0xFF4C1D2A),
        premoveAccent = Color(0xFFCFB899),
        premoveContainer = Color(0xFF0C354D),
        onPremoveContainer = Color(0xFFE0F2FE),
        qualityBrilliant = Color(0xFF22D3EE),
        qualityBest = Color(0xFFDFC7A1),
        qualityGood = Color(0xFFCFB899),
        qualityBook = Color(0xFFCFA58C),
        qualityInaccuracy = Color(0xFFFBBF24),
        qualityMistake = Color(0xFFFB923C),
        qualityBlunder = Color(0xFFFB7185),
        textPrimary = Color(0xFFF4F1EC),
        textSecondary = Color(0xFFBDB5A9),
        textMuted = Color(0xFF8E887F),
        overheadGlow = Color(0x12D8B98D),
        ambientWarmth = Color(0x10D2B394),
        cardPeach = Color(0xFF221B18),
        cardPeriwinkle = Color(0xFF282620),
        cardLavender = Color(0xFF282624),
        cardCeramic = Color(0xFF201F1D),
        dockSurface = Color(0xFF1D1C1B),
        dockIconInactive = Color(0xFFBDB5A9),
        tickActiveWarm = Color(0xFFD6A98F),
        tickInactive = Color(0x2EFFFFFF)
    ),
    AcasAppThemePalette(
        id = "warm_obsidian",
        displayName = "Cobalt Slate",
        subtitle = "Obsidian slate & electric cobalt",
        isDark = true,
        bgTop = SlateBgTop,
        bgMid = SlateBgMid,
        bgDeep = SlateBgDeep,
        surface = SlateSurface,
        surfaceContainer = SlateSurfaceContainer,
        surfaceHigh = SlateSurfaceHigh,
        surfaceHighest = SlateSurfaceHighest,
        outline = SlateOutline,
        outlineSubtle = SlateOutlineSubtle,
        glassFillTop = CardFillTopDefault,
        glassFillBottom = CardFillBottomDefault,
        glassDockTop = DockFillTopDefault,
        glassDockBottom = DockFillBottomDefault,
        glassSpecularTop = SpecularTopDefault,
        glassSpecularMid = SpecularMidDefault,
        glassSpecularBottom = SpecularBottomDefault,
        glassInnerSheen = InnerSheenDefault,
        neuBase = ElevatedBaseDefault,
        neuConvexTop = ElevatedTopDefault,
        neuConvexBottom = ElevatedBottomDefault,
        neuLightShadow = ShadowLightDefault,
        neuDarkShadow = ShadowDarkDefault,
        neuWellFill = WellFillDefault,
        neuWellInnerDark = WellInnerDarkDefault,
        neuWellInnerLight = WellInnerLightDefault,
        accentPrimary = CobaltPrimary,
        accentBright = CobaltBright,
        accentContainer = CobaltContainer,
        onAccent = CobaltOnPrimary,
        secondary = IndigoSecondary,
        tertiary = AmberTertiary,
        danger = CoralDanger,
        dangerContainer = CoralDangerContainer,
        premoveAccent = Color(0xFF38BDF8),
        premoveContainer = Color(0xFF0E344D),
        onPremoveContainer = Color(0xFFE0F2FE),
        qualityBrilliant = Color(0xFF26C6DA),
        qualityBest = Color(0xFF5C9CFF),
        qualityGood = Color(0xFF7CA7E8),
        qualityBook = Color(0xFFB59373),
        qualityInaccuracy = Color(0xFFF6C244),
        qualityMistake = Color(0xFFEF8E38),
        qualityBlunder = Color(0xFFE04B4B),
        textPrimary = CrispTextPrimary,
        textSecondary = CrispTextSecondary,
        textMuted = CrispTextMuted,
        overheadGlow = Color(0x0D74A2FF),
        ambientWarmth = Color(0x0CB4BCFF)
    ),
    AcasAppThemePalette(
        id = "nordic_slate",
        displayName = "Nordic Glacier",
        subtitle = "Cool steel & arctic azure",
        isDark = true,
        bgTop = Color(0xFF141B24),
        bgMid = Color(0xFF0F151D),
        bgDeep = Color(0xFF0A0F16),
        surface = Color(0xFF17202B),
        surfaceContainer = Color(0xFF1E2937),
        surfaceHigh = Color(0xFF273445),
        surfaceHighest = Color(0xFF314054),
        outline = Color(0xFF40536B),
        outlineSubtle = Color(0xFF263344),
        glassFillTop = Color(0xFF1F2A38),
        glassFillBottom = Color(0xFF18222E),
        glassDockTop = Color(0xFF1C2634),
        glassDockBottom = Color(0xFF141C27),
        glassSpecularTop = Color(0x20EBF5FF),
        glassSpecularMid = Color(0x0AEBF5FF),
        glassSpecularBottom = Color(0x4D000000),
        glassInnerSheen = Color(0x0DE6F2FF),
        neuBase = Color(0xFF1D2734),
        neuConvexTop = Color(0xFF253242),
        neuConvexBottom = Color(0xFF17202B),
        neuLightShadow = Color(0x303F526A),
        neuDarkShadow = Color(0xCC06090E),
        neuWellFill = Color(0xFF111821),
        neuWellInnerDark = Color(0xAD05080C),
        neuWellInnerLight = Color(0x18E8F4FF),
        accentPrimary = Color(0xFF5CB8FF),
        accentBright = Color(0xFF8FD0FF),
        accentContainer = Color(0xFF153752),
        onAccent = Color(0xFF041D30),
        secondary = Color(0xFFA7B5FF),
        tertiary = Color(0xFFF0B475),
        danger = Color(0xFFFF7A7A),
        dangerContainer = Color(0xFF461F24),
        premoveAccent = Color(0xFFC99BFF),
        premoveContainer = Color(0xFF312247),
        onPremoveContainer = Color(0xFFF0E4FF),
        qualityBrilliant = Color(0xFF26C6DA),
        qualityBest = Color(0xFF5CB8FF),
        qualityGood = Color(0xFF7CB4DB),
        qualityBook = Color(0xFFA898C4),
        qualityInaccuracy = Color(0xFFF4C152),
        qualityMistake = Color(0xFFEB8E3E),
        qualityBlunder = Color(0xFFE04E4E),
        textPrimary = Color(0xFFF0F5FA),
        textSecondary = Color(0xFF9FB0C4),
        textMuted = Color(0xFF6B7C90),
        overheadGlow = Color(0x0D5CB8FF),
        ambientWarmth = Color(0x0CA7B5FF)
    ),
    AcasAppThemePalette(
        id = "midnight_forest",
        displayName = "Deep Sapphire",
        subtitle = "Midnight navy & sapphire sky",
        isDark = true,
        bgTop = Color(0xFF0F1928),
        bgMid = Color(0xFF0B1320),
        bgDeep = Color(0xFF070D17),
        surface = Color(0xFF121D2E),
        surfaceContainer = Color(0xFF18263B),
        surfaceHigh = Color(0xFF20324D),
        surfaceHighest = Color(0xFF2A4061),
        outline = Color(0xFF3A547A),
        outlineSubtle = Color(0xFF223450),
        glassFillTop = Color(0xFF19283D),
        glassFillBottom = Color(0xFF121E2F),
        glassDockTop = Color(0xFF162438),
        glassDockBottom = Color(0xFF0F1929),
        glassSpecularTop = Color(0x20E8F4FF),
        glassSpecularMid = Color(0x0AE8F4FF),
        glassSpecularBottom = Color(0x52000000),
        glassInnerSheen = Color(0x0CE8F4FF),
        neuBase = Color(0xFF162438),
        neuConvexTop = Color(0xFF1F314C),
        neuConvexBottom = Color(0xFF111C2D),
        neuLightShadow = Color(0x30365178),
        neuDarkShadow = Color(0xCC04080F),
        neuWellFill = Color(0xFF0D1624),
        neuWellInnerDark = Color(0xAD03060B),
        neuWellInnerLight = Color(0x18E8F4FF),
        accentPrimary = Color(0xFF38BDF8),
        accentBright = Color(0xFF7DD3FC),
        accentContainer = Color(0xFF0E3854),
        onAccent = Color(0xFF031E30),
        secondary = Color(0xFF60A5FA),
        tertiary = Color(0xFFF5A962),
        danger = Color(0xFFFF7885),
        dangerContainer = Color(0xFF4A1D29),
        premoveAccent = Color(0xFF7DD3FC),
        premoveContainer = Color(0xFF0E3854),
        onPremoveContainer = Color(0xFFE0F2FE),
        qualityBrilliant = Color(0xFF22D3EE),
        qualityBest = Color(0xFF38BDF8),
        qualityGood = Color(0xFF60A5FA),
        qualityBook = Color(0xFFB5957E),
        qualityInaccuracy = Color(0xFFF5C451),
        qualityMistake = Color(0xFFEC9042),
        qualityBlunder = Color(0xFFE5535C),
        textPrimary = Color(0xFFF0F6FC),
        textSecondary = Color(0xFF9CB0C9),
        textMuted = Color(0xFF687E99),
        overheadGlow = Color(0x0E38BDF8),
        ambientWarmth = Color(0x0C60A5FA)
    ),
    AcasAppThemePalette(
        id = "espresso_walnut",
        displayName = "Graphite Amber",
        subtitle = "Carbon graphite & brushed gold",
        isDark = true,
        bgTop = Color(0xFF1B191C),
        bgMid = Color(0xFF141316),
        bgDeep = Color(0xFF0E0D10),
        surface = Color(0xFF1D1B1F),
        surfaceContainer = Color(0xFF252328),
        surfaceHigh = Color(0xFF302D34),
        surfaceHighest = Color(0xFF3C3841),
        outline = Color(0xFF4C4752),
        outlineSubtle = Color(0xFF2F2C33),
        glassFillTop = Color(0xFF262429),
        glassFillBottom = Color(0xFF1D1B20),
        glassDockTop = Color(0xFF232126),
        glassDockBottom = Color(0xFF18171B),
        glassSpecularTop = Color(0x20FFF5E6),
        glassSpecularMid = Color(0x0AFFF5E6),
        glassSpecularBottom = Color(0x52000000),
        glassInnerSheen = Color(0x0CFFF2DE),
        neuBase = Color(0xFF232126),
        neuConvexTop = Color(0xFF2D2A30),
        neuConvexBottom = Color(0xFF1C1A1E),
        neuLightShadow = Color(0x304B4652),
        neuDarkShadow = Color(0xCC09080A),
        neuWellFill = Color(0xFF151417),
        neuWellInnerDark = Color(0xAD070608),
        neuWellInnerLight = Color(0x18FFF0DC),
        accentPrimary = Color(0xFFEAB267),
        accentBright = Color(0xFFF6CB8D),
        accentContainer = Color(0xFF453118),
        onAccent = Color(0xFF241604),
        secondary = Color(0xFF8CB4E8),
        tertiary = Color(0xFFE08C7B),
        danger = Color(0xFFE86F68),
        dangerContainer = Color(0xFF451F1E),
        premoveAccent = Color(0xFFD698F0),
        premoveContainer = Color(0xFF3D2247),
        onPremoveContainer = Color(0xFFF6E3FF),
        qualityBrilliant = Color(0xFF38C2C8),
        qualityBest = Color(0xFFEAB267),
        qualityGood = Color(0xFF8CB4E8),
        qualityBook = Color(0xFFC29A6D),
        qualityInaccuracy = Color(0xFFF2C258),
        qualityMistake = Color(0xFFE88B3E),
        qualityBlunder = Color(0xFFE0524E),
        textPrimary = Color(0xFFF5F3F0),
        textSecondary = Color(0xFFB3AEB8),
        textMuted = Color(0xFF7D7882),
        overheadGlow = Color(0x0CEAB267),
        ambientWarmth = Color(0x0C8CB4E8)
    ),
    AcasAppThemePalette(
        id = "crimson_velvet",
        displayName = "Velvet Rose",
        subtitle = "Obsidian plum & modern rose",
        isDark = true,
        bgTop = Color(0xFF1E161B),
        bgMid = Color(0xFF171115),
        bgDeep = Color(0xFF100C0F),
        surface = Color(0xFF21181E),
        surfaceContainer = Color(0xFF2B2027),
        surfaceHigh = Color(0xFF362831),
        surfaceHighest = Color(0xFF43323D),
        outline = Color(0xFF543F4D),
        outlineSubtle = Color(0xFF34262F),
        glassFillTop = Color(0xFF2C2128),
        glassFillBottom = Color(0xFF21181E),
        glassDockTop = Color(0xFF281E25),
        glassDockBottom = Color(0xFF1B1419),
        glassSpecularTop = Color(0x20FFF0F5),
        glassSpecularMid = Color(0x0AFFF0F5),
        glassSpecularBottom = Color(0x52000000),
        glassInnerSheen = Color(0x0CFFF0F5),
        neuBase = Color(0xFF281E24),
        neuConvexTop = Color(0xFF33262E),
        neuConvexBottom = Color(0xFF20171D),
        neuLightShadow = Color(0x30543F4D),
        neuDarkShadow = Color(0xCC0A0709),
        neuWellFill = Color(0xFF171115),
        neuWellInnerDark = Color(0xAD080507),
        neuWellInnerLight = Color(0x18FFF0F5),
        accentPrimary = Color(0xFFF07B98),
        accentBright = Color(0xFFFFA3B9),
        accentContainer = Color(0xFF4D1E2C),
        onAccent = Color(0xFF2B0712),
        secondary = Color(0xFF9AB8F0),
        tertiary = Color(0xFFF0BE78),
        danger = Color(0xFFFF7A72),
        dangerContainer = Color(0xFF4A201F),
        premoveAccent = Color(0xFFD899F2),
        premoveContainer = Color(0xFF3E224A),
        onPremoveContainer = Color(0xFFF7E3FF),
        qualityBrilliant = Color(0xFF3EC7CC),
        qualityBest = Color(0xFFF07B98),
        qualityGood = Color(0xFF9AB8F0),
        qualityBook = Color(0xFFC49E76),
        qualityInaccuracy = Color(0xFFF2C258),
        qualityMistake = Color(0xFFEB8E42),
        qualityBlunder = Color(0xFFE55350),
        textPrimary = Color(0xFFF7F0F3),
        textSecondary = Color(0xFFB8A4AE),
        textMuted = Color(0xFF826F79),
        overheadGlow = Color(0x0DF07B98),
        ambientWarmth = Color(0x0C9AB8F0)
    ),
    AcasAppThemePalette(
        id = "alabaster_daylight",
        displayName = "Cloud Daylight",
        subtitle = "Clean daylight & vivid cobalt",
        isDark = false,
        bgTop = Color(0xFFF7F9FD),
        bgMid = Color(0xFFF1F4FA),
        bgDeep = Color(0xFFE9EEF7),
        surface = Color(0xFFFFFFFF),
        surfaceContainer = Color(0xFFF3F6FC),
        surfaceHigh = Color(0xFFE9EEF8),
        surfaceHighest = Color(0xFFDFE6F3),
        outline = Color(0xFFC2CCDF),
        outlineSubtle = Color(0xFFDCE3F0),
        glassFillTop = Color(0xFFFFFFFF),
        glassFillBottom = Color(0xFFF5F8FD),
        glassDockTop = Color(0xFFFFFFFF),
        glassDockBottom = Color(0xFFF2F5FB),
        glassSpecularTop = Color(0xE6FFFFFF),
        glassSpecularMid = Color(0x55FFFFFF),
        glassSpecularBottom = Color(0x1A0F1D3A),
        glassInnerSheen = Color(0x4DFFFFFF),
        neuBase = Color(0xFFF3F6FC),
        neuConvexTop = Color(0xFFFFFFFF),
        neuConvexBottom = Color(0xFFEBF0F9),
        neuLightShadow = Color(0xCCFFFFFF),
        neuDarkShadow = Color(0x241B2B4B),
        neuWellFill = Color(0xFFE8EEF8),
        neuWellInnerDark = Color(0x221B2B4B),
        neuWellInnerLight = Color(0xCCFFFFFF),
        accentPrimary = Color(0xFF2B5CE6),
        accentBright = Color(0xFF1E48C4),
        accentContainer = Color(0xFFDCE6FF),
        onAccent = Color(0xFFFFFFFF),
        secondary = Color(0xFF0284C7),
        tertiary = Color(0xFFB86B24),
        danger = Color(0xFFC93B42),
        dangerContainer = Color(0xFFFFDAD9),
        premoveAccent = Color(0xFF0284C7),
        premoveContainer = Color(0xFFE0F2FE),
        onPremoveContainer = Color(0xFF075985),
        qualityBrilliant = Color(0xFF008B9A),
        qualityBest = Color(0xFF2B5CE6),
        qualityGood = Color(0xFF4A72C9),
        qualityBook = Color(0xFF8A6542),
        qualityInaccuracy = Color(0xFFB87F14),
        qualityMistake = Color(0xFFC96414),
        qualityBlunder = Color(0xFFC42D30),
        textPrimary = Color(0xFF141926),
        textSecondary = Color(0xFF4F5A73),
        textMuted = Color(0xFF7D88A1),
        overheadGlow = Color(0x4DFFFFFF),
        ambientWarmth = Color(0x102B5CE6)
    )
)

fun appThemeById(id: String): AcasAppThemePalette =
    AcasAppThemes.firstOrNull { it.id == id } ?: AcasAppThemes.first()

// =========================================================================
// Board Surface Themes (Modern Slate, Ice, Walnut, Indigo & Studio Finishes — No Green Default)
//
// Every board is a *material*, not a flat 2-colour checker: `surfaceStyle` selects the procedural
// texture painter used by ChessgroundBoardCanvas (marble veining, wood grain, bevelled glass,
// brushed metal, cork speckle, woven linen, diagonal stripes, denim twill, woven basket, or tinted
// miniboard patterns). Textures are drawn with vector primitives only — no bitmaps, no per-frame
// allocations — so the 64-square paint loop stays cheap.
// =========================================================================
enum class BoardSurfaceStyle { FLAT, FROST, WOOD_GRAIN, GLASS_BEVEL, NEWSPRINT, MARBLE, BRUSHED_METAL, CORK, LINEN, STRIPES, DENIM, BASKET_WEAVE, MINIBOARD_CHECK }

/**
 * Per-material colour accents layered on top of [BoardThemeColors.lightSquare] / [darkSquare].
 * Kept tiny (2 colours) so the texture painter stays allocation-free at draw time.
 */
@Immutable
data class BoardFinishPalette(
    val stroke: Color,
    val sheen: Color
)

@Immutable
data class BoardThemeColors(
    val id: String,
    val displayName: String,
    val category: String,
    val lightSquare: Color,
    val darkSquare: Color,
    val highlightFrom: Color,
    val highlightTo: Color,
    val coordLight: Color,
    val coordDark: Color,
    val surfaceStyle: BoardSurfaceStyle = BoardSurfaceStyle.FLAT,
    val finish: BoardFinishPalette? = null
)

val AcasBoardThemes = listOf(
    BoardThemeColors(
        id = "icy_sea",
        displayName = "Icy Sea",
        category = "Modern",
        lightSquare = Color(0xFFDDEBEF),
        darkSquare = Color(0xFF5984A0),
        highlightFrom = Color(0x7874A2FF),
        highlightTo = Color(0x9C4E82E6),
        coordLight = Color(0xFF45677D),
        coordDark = Color(0xFFEAF0F6),
        surfaceStyle = BoardSurfaceStyle.FROST,
        finish = BoardFinishPalette(stroke = Color(0x23617F91), sheen = Color(0x35FFFFFF))
    ),
    BoardThemeColors(
        id = "custom_image", displayName = "Custom Image", category = "Custom",
        lightSquare = Color(0xFFDDEBEF), darkSquare = Color(0xFF5984A0),
        highlightFrom = Color(0x7874A2FF), highlightTo = Color(0x9C4E82E6),
        coordLight = Color(0xFF45677D), coordDark = Color(0xFFEAF0F6)
    ),
    BoardThemeColors(
        id = "club_green", displayName = "Club Green", category = "Classic",
        lightSquare = Color(0xFFEBECD0), darkSquare = Color(0xFF779556),
        highlightFrom = Color(0x78F6F669), highlightTo = Color(0xA6C9CE53),
        coordLight = Color(0xFF55763C), coordDark = Color(0xFFEBECD0)
    ),
    BoardThemeColors(
        id = "classic_green", displayName = "Classic Green", category = "Classic",
        lightSquare = Color(0xFFEEEED2), darkSquare = Color(0xFF769656),
        highlightFrom = Color(0x78F6F669), highlightTo = Color(0xA6C9CE53),
        coordLight = Color(0xFF55763C), coordDark = Color(0xFFF5F5D9)
    ),
    BoardThemeColors(
        id = "tournament_green", displayName = "Tournament", category = "Classic",
        lightSquare = Color(0xFFF4EEDB), darkSquare = Color(0xFF55765A),
        highlightFrom = Color(0x78E8C965), highlightTo = Color(0xA6C4AF47),
        coordLight = Color(0xFF466048), coordDark = Color(0xFFF5F0DE)
    ),
    BoardThemeColors(
        id = "bubblegum", displayName = "Bubblegum", category = "Color",
        lightSquare = Color(0xFFFFE8EE), darkSquare = Color(0xFFD8849F),
        highlightFrom = Color(0x78FFD479), highlightTo = Color(0xA6F4AE72),
        coordLight = Color(0xFF99536E), coordDark = Color(0xFFFFF0F4)
    ),
    BoardThemeColors(
        id = "classic_blue", displayName = "Blue", category = "Color",
        lightSquare = Color(0xFFE7F0F5), darkSquare = Color(0xFF729CB3),
        highlightFrom = Color(0x78F0D76C), highlightTo = Color(0xA6D7BC54),
        coordLight = Color(0xFF496C7F), coordDark = Color(0xFFF2F8FA)
    ),
    BoardThemeColors(
        id = "sandstone", displayName = "Sandstone", category = "Classic",
        lightSquare = Color(0xFFF2DEC2), darkSquare = Color(0xFFB68B69),
        highlightFrom = Color(0x78F2D76C), highlightTo = Color(0xA6D5B955),
        coordLight = Color(0xFF89644B), coordDark = Color(0xFFFFF0D8)
    ),
    BoardThemeColors(
        id = "blue_ocean",
        displayName = "Deep Ocean",
        category = "Modern",
        lightSquare = Color(0xFFE4ECF5),
        darkSquare = Color(0xFF496F9C),
        highlightFrom = Color(0x7880B6F0),
        highlightTo = Color(0x98508FD9),
        coordLight = Color(0xFF496F9C),
        coordDark = Color(0xFFE4ECF5)
    ),
    BoardThemeColors(
        id = "walnut_classic",
        displayName = "Walnut Wood",
        category = "Wood",
        lightSquare = Color(0xFFF0D9B5),
        darkSquare = Color(0xFFB58863),
        highlightFrom = Color(0x78E6C86E),
        highlightTo = Color(0x94C9A84C),
        coordLight = Color(0xFF946B49),
        coordDark = Color(0xFFF0D9B5),
        surfaceStyle = BoardSurfaceStyle.WOOD_GRAIN,
        finish = BoardFinishPalette(stroke = Color(0x247A5329), sheen = Color(0x36FFF6E2))
    ),
    BoardThemeColors(
        id = "glass_board",
        displayName = "Obsidian Glass",
        category = "Studio",
        lightSquare = Color(0xFF59657A),
        darkSquare = Color(0xFF28303E),
        highlightFrom = Color(0x7074A2FF),
        highlightTo = Color(0x945283E8),
        coordLight = Color(0xFF202733),
        coordDark = Color(0xFFB8C6DB),
        surfaceStyle = BoardSurfaceStyle.GLASS_BEVEL,
        finish = BoardFinishPalette(stroke = Color(0x59DDEBFF), sheen = Color(0x4DFFFFFF))
    ),
    BoardThemeColors(
        id = "purple_velvet",
        displayName = "Indigo Velvet",
        category = "Modern",
        lightSquare = Color(0xFFEBE6F5),
        darkSquare = Color(0xFF7B679E),
        highlightFrom = Color(0x78B294E6),
        highlightTo = Color(0x988C6BD1),
        coordLight = Color(0xFF68558A),
        coordDark = Color(0xFFEBE6F5)
    ),
    BoardThemeColors(
        id = "marble_onyx",
        displayName = "Marble & Onyx",
        category = "Studio",
        lightSquare = Color(0xFFDFE3EA),
        darkSquare = Color(0xFF414957),
        highlightFrom = Color(0x7074A2FF),
        highlightTo = Color(0x904C7CE0),
        coordLight = Color(0xFF39404D),
        coordDark = Color(0xFFDFE3EA),
        surfaceStyle = BoardSurfaceStyle.GLASS_BEVEL,
        finish = BoardFinishPalette(stroke = Color(0x66FFFFFF), sheen = Color(0x59FFFFFF))
    ),
    BoardThemeColors(
        id = "dark_wood",
        displayName = "Dark Wood",
        category = "Wood",
        lightSquare = Color(0xFFC8A67D),
        darkSquare = Color(0xFF6A472C),
        highlightFrom = Color(0x75DFBE6B),
        highlightTo = Color(0x94B89443),
        coordLight = Color(0xFF5C3C24),
        coordDark = Color(0xFFDDC09C),
        surfaceStyle = BoardSurfaceStyle.WOOD_GRAIN,
        finish = BoardFinishPalette(stroke = Color(0x2E43180F), sheen = Color(0x3AFFF2E8))
    ),
    BoardThemeColors(
        id = "newspaper_print",
        displayName = "Editorial Mono",
        category = "Editorial",
        lightSquare = Color(0xFFECEEF2),
        darkSquare = Color(0xFF939AA6),
        highlightFrom = Color(0x7074A2FF),
        highlightTo = Color(0x8E5682D9),
        coordLight = Color(0xFF636A75),
        coordDark = Color(0xFFF2F4F8),
        surfaceStyle = BoardSurfaceStyle.NEWSPRINT,
        finish = BoardFinishPalette(stroke = Color(0x2A20201E), sheen = Color(0x30FFFFFF))
    ),
    BoardThemeColors(
        id = "brown_classic",
        displayName = "Classic Maple",
        category = "Wood",
        lightSquare = Color(0xFFEDD6B0),
        darkSquare = Color(0xFF946F51),
        highlightFrom = Color(0x78E2C66E),
        highlightTo = Color(0x94C4A44C),
        coordLight = Color(0xFF805D42),
        coordDark = Color(0xFFEDD6B0),
        surfaceStyle = BoardSurfaceStyle.WOOD_GRAIN,
        finish = BoardFinishPalette(stroke = Color(0x266A4C30), sheen = Color(0x38FFF4E4))
    ),
    BoardThemeColors(
        id = "obsidian_emerald",
        displayName = "Midnight Slate",
        category = "Studio",
        lightSquare = Color(0xFF454E61),
        darkSquare = Color(0xFF252B38),
        highlightFrom = Color(0x6E74A2FF),
        highlightTo = Color(0x904F82E8),
        coordLight = Color(0xFF1F2430),
        coordDark = Color(0xFFA6B2C9)
    ),

    // ---------------------------------------------------------------
    // MATERIAL FINISHES — stone, metal, glass, timber, cork, fabric, weave & pattern
    // Every entry below is a real surface texture, not a flat two-colour swap.
    // ---------------------------------------------------------------
    BoardThemeColors(
        id = "carrara_marble", displayName = "Carrara Marble", category = "Stone",
        lightSquare = Color(0xFFF2F1EC), darkSquare = Color(0xFFADB2B8),
        highlightFrom = Color(0x78F0D76C), highlightTo = Color(0xA6CDB955),
        coordLight = Color(0xFF6C7178), coordDark = Color(0xFFF2F1EC),
        surfaceStyle = BoardSurfaceStyle.MARBLE,
        finish = BoardFinishPalette(stroke = Color(0x2E6E7580), sheen = Color(0x40FFFFFF))
    ),
    BoardThemeColors(
        id = "nero_marquina", displayName = "Nero Marquina", category = "Stone",
        lightSquare = Color(0xFFE7E6E3), darkSquare = Color(0xFF3A3B3D),
        highlightFrom = Color(0x70F6E6A0), highlightTo = Color(0x94D9C173),
        coordLight = Color(0xFF3C3D3F), coordDark = Color(0xFFE7E6E3),
        surfaceStyle = BoardSurfaceStyle.MARBLE,
        finish = BoardFinishPalette(stroke = Color(0x55FFFFFF), sheen = Color(0x33FFFFFF))
    ),
    BoardThemeColors(
        id = "travertine_stone", displayName = "Travertine", category = "Stone",
        lightSquare = Color(0xFFEFE3CE), darkSquare = Color(0xFFC0A886),
        highlightFrom = Color(0x78E8C965), highlightTo = Color(0x94C4AF47),
        coordLight = Color(0xFF8E7A5C), coordDark = Color(0xFFF6EBD8),
        surfaceStyle = BoardSurfaceStyle.MARBLE,
        finish = BoardFinishPalette(stroke = Color(0x2AA98F6B), sheen = Color(0x36FFF7E6))
    ),
    BoardThemeColors(
        id = "slate_quarry", displayName = "Slate Quarry", category = "Stone",
        lightSquare = Color(0xFFB9C2CB), darkSquare = Color(0xFF4C5866),
        highlightFrom = Color(0x7074A2FF), highlightTo = Color(0x905283E8),
        coordLight = Color(0xFF39424E), coordDark = Color(0xFFC9D3DC),
        surfaceStyle = BoardSurfaceStyle.MARBLE,
        finish = BoardFinishPalette(stroke = Color(0x39FFFFFF), sheen = Color(0x2EFFFFFF))
    ),
    BoardThemeColors(
        id = "brushed_steel", displayName = "Brushed Steel", category = "Metal",
        lightSquare = Color(0xFFD6DBE0), darkSquare = Color(0xFF7C8794),
        highlightFrom = Color(0x78F0D76C), highlightTo = Color(0xA6D7BC54),
        coordLight = Color(0xFF5A6472), coordDark = Color(0xFFE9EEF3),
        surfaceStyle = BoardSurfaceStyle.BRUSHED_METAL,
        finish = BoardFinishPalette(stroke = Color(0x40FFFFFF), sheen = Color(0x4DFFFFFF))
    ),
    BoardThemeColors(
        id = "gunmetal_plate", displayName = "Gunmetal", category = "Metal",
        lightSquare = Color(0xFF8E98A6), darkSquare = Color(0xFF3C444F),
        highlightFrom = Color(0x7074A2FF), highlightTo = Color(0x904F82E8),
        coordLight = Color(0xFF252B33), coordDark = Color(0xFFC3CBD6),
        surfaceStyle = BoardSurfaceStyle.BRUSHED_METAL,
        finish = BoardFinishPalette(stroke = Color(0x33DCE7F5), sheen = Color(0x3DFFFFFF))
    ),
    BoardThemeColors(
        id = "champagne_gold", displayName = "Champagne Gold", category = "Metal",
        lightSquare = Color(0xFFF6E9C6), darkSquare = Color(0xFFC9A659),
        highlightFrom = Color(0x78FFE9A8), highlightTo = Color(0xA6E2C266),
        coordLight = Color(0xFF8A6C2C), coordDark = Color(0xFFFFF6DA),
        surfaceStyle = BoardSurfaceStyle.BRUSHED_METAL,
        finish = BoardFinishPalette(stroke = Color(0x458F6E22), sheen = Color(0x52FFF3C4))
    ),
    BoardThemeColors(
        id = "copper_patina", displayName = "Copper Patina", category = "Metal",
        lightSquare = Color(0xFFD9C0A3), darkSquare = Color(0xFF5E8577),
        highlightFrom = Color(0x78F0D76C), highlightTo = Color(0xA6D7BC54),
        coordLight = Color(0xFF3E5B50), coordDark = Color(0xFFEEDCC2),
        surfaceStyle = BoardSurfaceStyle.BRUSHED_METAL,
        finish = BoardFinishPalette(stroke = Color(0x3D2F4E43), sheen = Color(0x45FFFFFF))
    ),
    BoardThemeColors(
        id = "frosted_glass", displayName = "Frosted Glass", category = "Glass",
        lightSquare = Color(0xFFE9F3F7), darkSquare = Color(0xFF8FB6C6),
        highlightFrom = Color(0x78BFE7FF), highlightTo = Color(0x9C6FC3E8),
        coordLight = Color(0xFF4A7688), coordDark = Color(0xFFF2FAFD),
        surfaceStyle = BoardSurfaceStyle.GLASS_BEVEL,
        finish = BoardFinishPalette(stroke = Color(0x66FFFFFF), sheen = Color(0x59FFFFFF))
    ),
    BoardThemeColors(
        id = "sapphire_glass", displayName = "Sapphire Pane", category = "Glass",
        lightSquare = Color(0xFF9FC0E0), darkSquare = Color(0xFF2A4A78),
        highlightFrom = Color(0x70A9D4FF), highlightTo = Color(0x94608EE8),
        coordLight = Color(0xFF1C3557), coordDark = Color(0xFFC7DDF5),
        surfaceStyle = BoardSurfaceStyle.GLASS_BEVEL,
        finish = BoardFinishPalette(stroke = Color(0x59DDEBFF), sheen = Color(0x4DFFFFFF))
    ),
    BoardThemeColors(
        id = "amber_glass", displayName = "Amber Glass", category = "Glass",
        lightSquare = Color(0xFFF6E3C3), darkSquare = Color(0xFFA8702F),
        highlightFrom = Color(0x78FFE1A0), highlightTo = Color(0xA6DBB166),
        coordLight = Color(0xFF7A4E1E), coordDark = Color(0xFFFFF2DB),
        surfaceStyle = BoardSurfaceStyle.GLASS_BEVEL,
        finish = BoardFinishPalette(stroke = Color(0x59FFF0D2), sheen = Color(0x4DFFFFFF))
    ),
    BoardThemeColors(
        id = "oak_barrel", displayName = "Oak Barrel", category = "Wood",
        lightSquare = Color(0xFFE8CDA1), darkSquare = Color(0xFF9C6B3D),
        highlightFrom = Color(0x78E6C86E), highlightTo = Color(0x94C9A84C),
        coordLight = Color(0xFF7A5329), coordDark = Color(0xFFF3E0C0),
        surfaceStyle = BoardSurfaceStyle.WOOD_GRAIN,
        finish = BoardFinishPalette(stroke = Color(0x247A5329), sheen = Color(0x36FFF6E2))
    ),
    BoardThemeColors(
        id = "ebony_wood", displayName = "Ebony Timber", category = "Wood",
        lightSquare = Color(0xFFB99C80), darkSquare = Color(0xFF3A2A21),
        highlightFrom = Color(0x75E0BE6B), highlightTo = Color(0x94B08C43),
        coordLight = Color(0xFF241812), coordDark = Color(0xFFCBAE90),
        surfaceStyle = BoardSurfaceStyle.WOOD_GRAIN,
        finish = BoardFinishPalette(stroke = Color(0x33FFFFFF), sheen = Color(0x2EFFFFFF))
    ),
    BoardThemeColors(
        id = "teak_driftwood", displayName = "Teak Driftwood", category = "Wood",
        lightSquare = Color(0xFFD8C4A5), darkSquare = Color(0xFF8C6F52),
        highlightFrom = Color(0x75DFBE6B), highlightTo = Color(0x94B89443),
        coordLight = Color(0xFF63492F), coordDark = Color(0xFFE7D7BE),
        surfaceStyle = BoardSurfaceStyle.WOOD_GRAIN,
        finish = BoardFinishPalette(stroke = Color(0x266A4C30), sheen = Color(0x38FFF4E4))
    ),
    BoardThemeColors(
        id = "rosewood_grain", displayName = "Rosewood Grain", category = "Wood",
        lightSquare = Color(0xFFE0BFA6), darkSquare = Color(0xFF7B3F30),
        highlightFrom = Color(0x78E9C56B), highlightTo = Color(0x94C9A248),
        coordLight = Color(0xFF5A2C21), coordDark = Color(0xFFF2D9C6),
        surfaceStyle = BoardSurfaceStyle.WOOD_GRAIN,
        finish = BoardFinishPalette(stroke = Color(0x2E43180F), sheen = Color(0x3AFFF2E8))
    ),
    BoardThemeColors(
        id = "cork_board", displayName = "Cork Board", category = "Cork",
        lightSquare = Color(0xFFDDC29A), darkSquare = Color(0xFFB08E62),
        highlightFrom = Color(0x78E8C965), highlightTo = Color(0x94C4AF47),
        coordLight = Color(0xFF7A5B36), coordDark = Color(0xFFF1DFC3),
        surfaceStyle = BoardSurfaceStyle.CORK,
        finish = BoardFinishPalette(stroke = Color(0x2E6E4D24), sheen = Color(0x30FFF6E4))
    ),
    BoardThemeColors(
        id = "burnt_cork", displayName = "Burnt Cork", category = "Cork",
        lightSquare = Color(0xFFC49A6C), darkSquare = Color(0xFF6E4A2C),
        highlightFrom = Color(0x78E6C86E), highlightTo = Color(0x94C9A84C),
        coordLight = Color(0xFF43290F), coordDark = Color(0xFFDDBE96),
        surfaceStyle = BoardSurfaceStyle.CORK,
        finish = BoardFinishPalette(stroke = Color(0x38241109), sheen = Color(0x33FFEAC8))
    ),
    BoardThemeColors(
        id = "linen_sand", displayName = "Sand Linen", category = "Fabric",
        lightSquare = Color(0xFFF0E7D6), darkSquare = Color(0xFFC3AD86),
        highlightFrom = Color(0x78E8C965), highlightTo = Color(0x94C4AF47),
        coordLight = Color(0xFF8C7752), coordDark = Color(0xFFF8F1E4),
        surfaceStyle = BoardSurfaceStyle.LINEN,
        finish = BoardFinishPalette(stroke = Color(0x228B7752), sheen = Color(0x30FFFFFF))
    ),
    BoardThemeColors(
        id = "slate_linen", displayName = "Slate Linen", category = "Fabric",
        lightSquare = Color(0xFFC8CDD4), darkSquare = Color(0xFF5B6472),
        highlightFrom = Color(0x7074A2FF), highlightTo = Color(0x905283E8),
        coordLight = Color(0xFF3A424D), coordDark = Color(0xFFD8DEE6),
        surfaceStyle = BoardSurfaceStyle.LINEN,
        finish = BoardFinishPalette(stroke = Color(0x26FFFFFF), sheen = Color(0x2EFFFFFF))
    ),
    BoardThemeColors(
        id = "indigo_linen", displayName = "Indigo Linen", category = "Fabric",
        lightSquare = Color(0xFFD9D6EC), darkSquare = Color(0xFF5C5488),
        highlightFrom = Color(0x78B294E6), highlightTo = Color(0x988C6BD1),
        coordLight = Color(0xFF413A63), coordDark = Color(0xFFE6E2F5),
        surfaceStyle = BoardSurfaceStyle.LINEN,
        finish = BoardFinishPalette(stroke = Color(0x2AFFFFFF), sheen = Color(0x33FFFFFF))
    ),
    BoardThemeColors(
        id = "candy_stripes", displayName = "Candy Stripes", category = "Pattern",
        lightSquare = Color(0xFFFFE9EF), darkSquare = Color(0xFFD9718F),
        highlightFrom = Color(0x78FFD479), highlightTo = Color(0xA6F4AE72),
        coordLight = Color(0xFF9C4E67), coordDark = Color(0xFFFFF2F6),
        surfaceStyle = BoardSurfaceStyle.STRIPES,
        finish = BoardFinishPalette(stroke = Color(0x55FFFFFF), sheen = Color(0x40FFFFFF))
    ),
    BoardThemeColors(
        id = "mint_stripes", displayName = "Mint Stripes", category = "Pattern",
        lightSquare = Color(0xFFE4F6EC), darkSquare = Color(0xFF5FA983),
        highlightFrom = Color(0x78F6E169), highlightTo = Color(0xA6CDBB53),
        coordLight = Color(0xFF3C7A5C), coordDark = Color(0xFFF0FBF5),
        surfaceStyle = BoardSurfaceStyle.STRIPES,
        finish = BoardFinishPalette(stroke = Color(0x55FFFFFF), sheen = Color(0x40FFFFFF))
    ),
    BoardThemeColors(
        id = "denim_blue", displayName = "Denim Blue", category = "Fabric",
        lightSquare = Color(0xFFD3DDEA), darkSquare = Color(0xFF3F5A80),
        highlightFrom = Color(0x78E8C965), highlightTo = Color(0x94C4AF47),
        coordLight = Color(0xFF2F4560), coordDark = Color(0xFFE6EDF6),
        surfaceStyle = BoardSurfaceStyle.DENIM,
        finish = BoardFinishPalette(stroke = Color(0x3AFFFFFF), sheen = Color(0x2EFFFFFF))
    ),
    BoardThemeColors(
        id = "denim_indigo", displayName = "Denim Indigo", category = "Fabric",
        lightSquare = Color(0xFFB9BFD8), darkSquare = Color(0xFF2E3556),
        highlightFrom = Color(0x7074A2FF), highlightTo = Color(0x904F82E8),
        coordLight = Color(0xFF1C2138), coordDark = Color(0xFFD2D7E8),
        surfaceStyle = BoardSurfaceStyle.DENIM,
        finish = BoardFinishPalette(stroke = Color(0x3AFFFFFF), sheen = Color(0x2EFFFFFF))
    ),
    BoardThemeColors(
        id = "basket_weave", displayName = "Basket Weave", category = "Weave",
        lightSquare = Color(0xFFE7D2AE), darkSquare = Color(0xFFAE8455),
        highlightFrom = Color(0x78E6C86E), highlightTo = Color(0x94C9A84C),
        coordLight = Color(0xFF7C5A32), coordDark = Color(0xFFF4E5C9),
        surfaceStyle = BoardSurfaceStyle.BASKET_WEAVE,
        finish = BoardFinishPalette(stroke = Color(0x2E6E4D24), sheen = Color(0x33FFF6E4))
    ),
    BoardThemeColors(
        id = "seagrass_weave", displayName = "Seagrass Weave", category = "Weave",
        lightSquare = Color(0xFFD9DFAE), darkSquare = Color(0xFF8B9B5C),
        highlightFrom = Color(0x78E8C965), highlightTo = Color(0x94C4AF47),
        coordLight = Color(0xFF5D6B36), coordDark = Color(0xFFEAF0CB),
        surfaceStyle = BoardSurfaceStyle.BASKET_WEAVE,
        finish = BoardFinishPalette(stroke = Color(0x2A4A5A24), sheen = Color(0x30FFFCE4))
    ),
    BoardThemeColors(
        id = "plaid_heather", displayName = "Heather Plaid", category = "Fabric",
        lightSquare = Color(0xFFDCD5E4), darkSquare = Color(0xFF7E7096),
        highlightFrom = Color(0x78B294E6), highlightTo = Color(0x988C6BD1),
        coordLight = Color(0xFF5C5170), coordDark = Color(0xFFEDE8F4),
        surfaceStyle = BoardSurfaceStyle.MINIBOARD_CHECK,
        finish = BoardFinishPalette(stroke = Color(0x33FFFFFF), sheen = Color(0x2EFFFFFF))
    ),
    BoardThemeColors(
        id = "gingham_sky", displayName = "Sky Gingham", category = "Pattern",
        lightSquare = Color(0xFFDCEBF7), darkSquare = Color(0xFF8FB6D4),
        highlightFrom = Color(0x78A9D4FF), highlightTo = Color(0x94608EE8),
        coordLight = Color(0xFF4F7592), coordDark = Color(0xFFF0F8FD),
        surfaceStyle = BoardSurfaceStyle.MINIBOARD_CHECK,
        finish = BoardFinishPalette(stroke = Color(0x3DFFFFFF), sheen = Color(0x30FFFFFF))
    ),
)

// =========================================================================
// Arrow Palettes, Vector Styles, Piece Finishes & Motion Speed Presets
// =========================================================================
@Immutable
data class ArrowStylePalette(
    val id: String,
    val displayName: String,
    val pv1: Color,
    val pv2: Color,
    val pv3: Color,
    val maiaPrediction: Color,
    val premove: Color,
    val threat: Color,
    val humanPrediction: Color = Color(0xDE8B5CF6)
)

val AcasArrowPalettes = listOf(
    ArrowStylePalette(
        id = "acas_classic",
        displayName = "Cobalt Modern",
        pv1 = Color(0xF02563EB),
        pv2 = Color(0xE00284C7),
        pv3 = Color(0xCCF59E0B),
        maiaPrediction = Color(0xDEEA580C),
        premove = Color(0xE638BDF8),
        threat = Color(0xEBE11D48),
        humanPrediction = Color(0xDE7C3AED)
    ),
    ArrowStylePalette(
        id = "chesscom_vivid",
        displayName = "Amber & Azure",
        pv1 = Color(0xF0F5A623),
        pv2 = Color(0xE03B82F6),
        pv3 = Color(0xCC06B6D4),
        maiaPrediction = Color(0xDEE86E58),
        premove = Color(0xE638BDF8),
        threat = Color(0xE8DC3D38),
        humanPrediction = Color(0xDEA855F7)
    ),
    ArrowStylePalette(
        id = "lichess_traditional",
        displayName = "Royal Sapphire",
        pv1 = Color(0xF01D4ED8),
        pv2 = Color(0xE00284C7),
        pv3 = Color(0xCCE68F00),
        maiaPrediction = Color(0xDEEA580C),
        premove = Color(0xE638BDF8),
        threat = Color(0xE8DC2626),
        humanPrediction = Color(0xDE9333EA)
    ),
    ArrowStylePalette(
        id = "emerald_tactical",
        displayName = "Arctic Cyan",
        pv1 = Color(0xEB22B8CF),
        pv2 = Color(0xD964A6D8),
        pv3 = Color(0xBFA882DD),
        maiaPrediction = Color(0xDBE8A849),
        premove = Color(0xE6B474D8),
        threat = Color(0xE6DC5B54),
        humanPrediction = Color(0xDE10B981)
    ),
    ArrowStylePalette(
        id = "high_contrast",
        displayName = "Ivory & Gold",
        pv1 = Color(0xF2F5F0E6),
        pv2 = Color(0xE0E5B95C),
        pv3 = Color(0xCC7FB8E0),
        maiaPrediction = Color(0xDEF08C6A),
        premove = Color(0xE6CC84E0),
        threat = Color(0xEBEE5652),
        humanPrediction = Color(0xDE34D399)
    )
)

enum class ArrowShapeStyle(val id: String, val displayName: String) {
    ACAS_GRADIENT("acas_gradient", "Modern Gradient"),
    ACAS_FLAT("acas_flat", "Clean Bold"),
    COLORED_SQUARES("colored_squares", "Colored Squares"),
    MINIMAL_OUTLINE("minimal_outline", "Minimal Hollow");

    companion object {
        fun fromId(id: String): ArrowShapeStyle = when (id) {
            "acas_gradient", "sleek_tapered", "tactical_glow" -> ACAS_GRADIENT
            "acas_flat", "classic_bold" -> ACAS_FLAT
            "colored_squares" -> COLORED_SQUARES
            "minimal_outline" -> MINIMAL_OUTLINE
            else -> ACAS_GRADIENT
        }
    }
}

enum class PieceVisualStyle(
    val id: String,
    val displayName: String,
    val subtitle: String,
    val chessComSlug: String
) {
    NEO("neo", "Neo", "Crisp modern vector", "neo"),
    CLASSIC("classic", "Classic", "Tournament Staunton", "classic"),
    WOOD("wood", "Wood", "Carved maple & walnut", "wood"),
    GLASS("glass", "Glass", "Frosted crystal sheen", "glass"),
    ALPHA("alpha", "Alpha", "Sharp graphic silhouette", "alpha"),
    METAL("metal", "Metal", "Brushed silver & gunmetal", "metal"),
    GOTHIC("gothic", "Gothic", "Royal dark & warm gold", "gothic"),
    ICY_SEA("icy_sea", "Icy Sea", "Glacial frost & deep navy", "icy_sea"),
    MARBLE("marble", "Marble", "Polished stone with grey veining", "marble"),
    CHROME("chrome", "Chrome", "Mirror-polished liquid metal", "chrome"),
    GOLD_LEAF("gold_leaf", "Gold Leaf", "Gilded royal court finish", "gold"),
    CARVED_IVORY("carved_ivory", "Carved Ivory", "Antique hand-turned bone", "ivory"),
    FROST_ICE("frost_ice", "Frost Ice", "Translucent arctic crystal", "frost"),
    NEON_GLOW("neon_glow", "Neon Glow", "Arcade cyan-violet rim light", "neon"),
    CARBON_FIBER("carbon_fiber", "Carbon Fiber", "Racing weave and matte resin", "carbon"),
    PORCELAIN("porcelain", "Porcelain", "Blue-on-white fine china", "porcelain"),
    RUBY_RESIN("ruby_resin", "Ruby Resin", "Deep jewel reds and pink", "ruby"),
    EMERALD_RESIN("emerald_resin", "Emerald Resin", "Forest jade and lime", "emerald"),
    LAPIS_GLASS("lapis_glass", "Lapis Glass", "Cobalt blue cathedral glass", "lapis"),
    ROSE_GOLD("rose_gold", "Rose Gold", "Blush champagne metal", "rose_gold"),
    SANDSTONE_STONE("sandstone_stone", "Sandstone", "Carved desert rock", "sandstone"),
    SLATE_STONE("slate_stone", "Slate", "Split grey roofing stone", "slate"),
    BRONZE_ANTIQUE("bronze_antique", "Bronze Antique", "Patina-aged gallery bronze", "bronze"),
    ONYX_GLOSS("onyx_gloss", "Onyx", "Jet black high-gloss lacquer", "onyx");

    companion object {
        /** Explicit aliases kept for settings/imports written by older app versions. */
        private val ALIASES = mapOf(
            "classic_staunton" to NEO,
            "royal_gold" to WOOD,
            "modern_mono" to ALPHA,
            "tournament_contrast" to METAL
        )

        fun fromId(id: String): PieceVisualStyle {
            ALIASES[id]?.let { return it }
            entries.firstOrNull { it.id == id }?.let { return it }
            // Case/whitespace tolerant match so imported JSON and trimmed prefs still resolve.
            val normalized = id.trim().lowercase()
            entries.firstOrNull { it.id == normalized }?.let { return it }
            val slugMatch = entries.firstOrNull { it.chessComSlug == normalized }
            return slugMatch ?: NEO
        }
    }
}

enum class MotionSpeedPreset(
    val id: String,
    val displayName: String,
    val pieceDurationMs: Int,
    val arrowDurationMs: Int
) {
    INSTANT("instant", "Instant", 0, 0),
    SNAPPY("snappy", "Snappy", 110, 150),
    SMOOTH("smooth", "Smooth", 180, 240),
    FLUID("fluid", "Fluid", 250, 340);

    companion object {
        fun fromId(id: String): MotionSpeedPreset = entries.firstOrNull { it.id == id } ?: SMOOTH
    }
}
