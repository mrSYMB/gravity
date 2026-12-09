package ai.opencode.core.ui

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

/**
 * Unified LED emission palette applied across Gravity dot-matrix visuals:
 * Working wave, Shell glyph, Quota gauges, Drawer icons, Composer LED indicators, and Connection Hero.
 */
enum class GravityLedPalette(val id: String, val label: String) {
    Gravity("gravity", "Gravity"),
    NothingRed("nothing-red", "Nothing Red"),
    PureMono("mono", "Pure Mono"),
    PhosphorAmber("amber", "Phosphor Amber"),
    MatrixGreen("matrix", "Matrix Green"),
    CyberCyan("cyan", "Cyber Cyan"),
    ;

    fun spectrum(u: Float, isDark: Boolean = true): Color {
        val stops = ledStops(isDark)
        val t = u.coerceIn(0f, 1f)
        return when {
            t < 0.38f -> lerp(stops[0], stops[1], t / 0.38f)
            t < 0.72f -> lerp(stops[1], stops[2], (t - 0.38f) / 0.34f)
            else -> lerp(stops[2], stops[3], (t - 0.72f) / 0.28f)
        }
    }

    fun accent(isDark: Boolean): Color = when (this) {
        Gravity -> if (isDark) Color(0xFFFAB283) else Color(0xFFD97706)
        NothingRed -> if (isDark) Color(0xFFFF453A) else Color(0xFFD71920)
        PureMono -> if (isDark) Color(0xFFF4F4F5) else Color(0xFF18181B)
        PhosphorAmber -> if (isDark) Color(0xFFFFB300) else Color(0xFFB45309)
        MatrixGreen -> if (isDark) Color(0xFF4ADE80) else Color(0xFF15803D)
        CyberCyan -> if (isDark) Color(0xFF22D3EE) else Color(0xFF0284C7)
    }

    /** Horizontal LED-dot-matrix gradient brush for level/badge typography. */
    fun textGradientBrush(isDark: Boolean): Brush = Brush.horizontalGradient(
        colors = listOf(
            spectrum(0f, isDark),
            spectrum(0.38f, isDark),
            spectrum(0.72f, isDark),
            spectrum(1f, isDark),
        ),
    )

    /** 4 RGB stops passed into the Connection Hero AGSL shader (`c0..c3`). */
    fun waveStops(isDark: Boolean): List<Color> = when (this) {
        Gravity -> if (isDark) {
            listOf(Color(0xFFF0705C), Color(0xFFFAC24D), Color(0xFF3DD6DB), Color(0xFF70ADFF))
        } else {
            listOf(Color(0xFFD63D2E), Color(0xFFDB850F), Color(0xFF0A8F9E), Color(0xFF2470E6))
        }
        else -> ledStops(isDark)
    }

    private fun ledStops(isDark: Boolean): List<Color> = when (this) {
        Gravity -> if (isDark) {
            listOf(Color(0xFFFFC68A), Color(0xFFF5F0E8), Color(0xFF7DD6F5), Color(0xFF60B2E0))
        } else {
            listOf(Color(0xFFD97706), Color(0xFF475569), Color(0xFF0284C7), Color(0xFF0369A1))
        }
        NothingRed -> if (isDark) {
            listOf(Color(0xFFA1A1AA), Color(0xFFF4F4F5), Color(0xFFFF6B63), Color(0xFFD71920))
        } else {
            listOf(Color(0xFF52525B), Color(0xFF18181B), Color(0xFFE11D48), Color(0xFFB91C1C))
        }
        PureMono -> if (isDark) {
            listOf(Color(0xFF71717A), Color(0xFFD4D4D8), Color(0xFFF4F4F5), Color(0xFFFFFFFF))
        } else {
            listOf(Color(0xFF71717A), Color(0xFF3F3F46), Color(0xFF18181B), Color(0xFF09090B))
        }
        PhosphorAmber -> if (isDark) {
            listOf(Color(0xFFD97706), Color(0xFFF59E0B), Color(0xFFFDE68A), Color(0xFFFFFBEB))
        } else {
            listOf(Color(0xFF92400E), Color(0xFFB45309), Color(0xFFD97706), Color(0xFFF59E0B))
        }
        MatrixGreen -> if (isDark) {
            listOf(Color(0xFF16A34A), Color(0xFF4ADE80), Color(0xFF86EFAC), Color(0xFFDCFCE7))
        } else {
            listOf(Color(0xFF14532D), Color(0xFF15803D), Color(0xFF16A34A), Color(0xFF22C55E))
        }
        CyberCyan -> if (isDark) {
            listOf(Color(0xFF0891B2), Color(0xFF22D3EE), Color(0xFF67E8F9), Color(0xFFE0F2FE))
        } else {
            listOf(Color(0xFF0C4A6E), Color(0xFF0369A1), Color(0xFF0284C7), Color(0xFF0891B2))
        }
    }

    companion object {
        fun fromId(id: String): GravityLedPalette = entries.firstOrNull { it.id == id } ?: Gravity
    }
}

/** Shape & surface style for the composer primary Send / Stop button. */
enum class SendButtonStyle(val id: String, val label: String) {
    Squircle("squircle", "Squircle"),
    Circle("circle", "Circle"),
    Outline("outline", "Nothing Outline"),
    Accent("accent", "LED Accent"),
    ;

    companion object {
        fun fromId(id: String): SendButtonStyle = entries.firstOrNull { it.id == id } ?: Squircle
    }
}

/** Where the 5h / 7d quota gauges are rendered. */
enum class QuotaPlacement(val id: String, val label: String) {
    Header("header", "Header"),
    Drawer("drawer", "Drawer"),
    Hidden("hidden", "Hidden"),
    ;

    companion object {
        fun fromId(id: String): QuotaPlacement = entries.firstOrNull { it.id == id } ?: Header
    }
}

/** Visual surface & typography style for user chat bubbles. */
enum class ChatBubbleStyle(val id: String, val label: String, val subtitle: String) {
    Classic("classic", "Classic Fill", "Soft filled bubble"),
    OledHairline("oled-hairline", "OLED Hairline", "Dark surface · LED outline"),
    TerminalMono("terminal-mono", "Terminal Mono", "LED bar · Monospace text"),
    ;

    companion object {
        fun fromId(id: String): ChatBubbleStyle = entries.firstOrNull { it.id == id } ?: Classic
    }
}

/** Layout mode for the Drawer Connection Hero above the search bar. */
enum class ConnectionHeroMode(val id: String, val label: String) {
    Wave("wave", "Live Wave"),
    Compact("compact", "Compact"),
    Hidden("hidden", "Hidden"),
    ;

    companion object {
        fun fromId(id: String): ConnectionHeroMode = entries.firstOrNull { it.id == id } ?: Wave
    }
}

/** Complete 1-tap aesthetic preset in Gravity Studio. */
data class GravityVibePreset(
    val id: String,
    val title: String,
    val subtitle: String,
    val theme: AppTheme,
    val ledPalette: GravityLedPalette,
    val quotaStyle: QuotaGaugeStyle,
    val quotaPlacement: QuotaPlacement,
    val workingStyle: WorkingGlyphStyle,
    val shellStyle: ShellGlyphStyle,
    val drawerStyle: DrawerIconStyle,
    val composerChipStyle: ComposerChipStyle,
    val sendButtonStyle: SendButtonStyle,
    val chatBubbleStyle: ChatBubbleStyle = ChatBubbleStyle.Classic,
    val connectionHeroMode: ConnectionHeroMode = ConnectionHeroMode.Wave,
)

object GravityVibes {
    val all: List<GravityVibePreset> = listOf(
        GravityVibePreset(
            id = "gravity-signature",
            title = "Gravity Signature",
            subtitle = "Amber · Cream · Cyan",
            theme = AppTheme.OpenCode,
            ledPalette = GravityLedPalette.Gravity,
            quotaStyle = QuotaGaugeStyle.Dots24,
            quotaPlacement = QuotaPlacement.Header,
            workingStyle = WorkingGlyphStyle.FeatheredWave,
            shellStyle = ShellGlyphStyle.TerminalMatrix,
            drawerStyle = DrawerIconStyle.DotMonogram,
            composerChipStyle = ComposerChipStyle.CleanAccent,
            sendButtonStyle = SendButtonStyle.Squircle,
            chatBubbleStyle = ChatBubbleStyle.Classic,
            connectionHeroMode = ConnectionHeroMode.Wave,
        ),
        GravityVibePreset(
            id = "nothing-pure",
            title = "Nothing Pure",
            subtitle = "OLED · Crimson LED",
            theme = AppTheme.OpenCode,
            ledPalette = GravityLedPalette.NothingRed,
            quotaStyle = QuotaGaugeStyle.Pill,
            quotaPlacement = QuotaPlacement.Header,
            workingStyle = WorkingGlyphStyle.DotOrb,
            shellStyle = ShellGlyphStyle.LedDisc,
            drawerStyle = DrawerIconStyle.DotMonogram,
            composerChipStyle = ComposerChipStyle.StatusDotPill,
            sendButtonStyle = SendButtonStyle.Outline,
            chatBubbleStyle = ChatBubbleStyle.OledHairline,
            connectionHeroMode = ConnectionHeroMode.Wave,
        ),
        GravityVibePreset(
            id = "phosphor-terminal",
            title = "Phosphor CRT",
            subtitle = "Warm Amber · Bars",
            theme = AppTheme.OpenCode,
            ledPalette = GravityLedPalette.PhosphorAmber,
            quotaStyle = QuotaGaugeStyle.Ticks24,
            quotaPlacement = QuotaPlacement.Header,
            workingStyle = WorkingGlyphStyle.HorizonComet,
            shellStyle = ShellGlyphStyle.TerminalMatrix,
            drawerStyle = DrawerIconStyle.MatrixPill,
            composerChipStyle = ComposerChipStyle.LedBars,
            sendButtonStyle = SendButtonStyle.Accent,
            chatBubbleStyle = ChatBubbleStyle.TerminalMono,
            connectionHeroMode = ConnectionHeroMode.Wave,
        ),
        GravityVibePreset(
            id = "cyber-telemetry",
            title = "Cyber Telemetry",
            subtitle = "Cyan · Drawer Quotas",
            theme = AppTheme.OpenCode,
            ledPalette = GravityLedPalette.CyberCyan,
            quotaStyle = QuotaGaugeStyle.Dots18,
            quotaPlacement = QuotaPlacement.Drawer,
            workingStyle = WorkingGlyphStyle.OrganicDrift,
            shellStyle = ShellGlyphStyle.DotStream,
            drawerStyle = DrawerIconStyle.LedBadge,
            composerChipStyle = ComposerChipStyle.UnifiedCapsule,
            sendButtonStyle = SendButtonStyle.Circle,
            chatBubbleStyle = ChatBubbleStyle.OledHairline,
            connectionHeroMode = ConnectionHeroMode.Compact,
        ),
        GravityVibePreset(
            id = "stealth-minimal",
            title = "Stealth Minimal",
            subtitle = "Pure Mono · Focused",
            theme = AppTheme.OpenCode,
            ledPalette = GravityLedPalette.PureMono,
            quotaStyle = QuotaGaugeStyle.Classic,
            quotaPlacement = QuotaPlacement.Hidden,
            workingStyle = WorkingGlyphStyle.HorizonComet,
            shellStyle = ShellGlyphStyle.DualChevron,
            drawerStyle = DrawerIconStyle.HairlineGlass,
            composerChipStyle = ComposerChipStyle.MonoPill,
            sendButtonStyle = SendButtonStyle.Outline,
            chatBubbleStyle = ChatBubbleStyle.OledHairline,
            connectionHeroMode = ConnectionHeroMode.Compact,
        ),
    )

    @Suppress("UNUSED_PARAMETER")
    fun randomVibe(
        excludingTheme: AppTheme? = null,
        excludingLed: GravityLedPalette? = null,
    ): GravityVibePreset {
        val ledPool = GravityLedPalette.entries.filter { it != excludingLed }.ifEmpty { GravityLedPalette.entries }
        return GravityVibePreset(
            id = "shuffle",
            title = "Shuffle",
            subtitle = "Custom mix",
            theme = AppTheme.OpenCode,
            ledPalette = ledPool.random(),
            quotaStyle = QuotaGaugeStyle.entries.random(),
            quotaPlacement = listOf(QuotaPlacement.Header, QuotaPlacement.Drawer).random(),
            workingStyle = WorkingGlyphStyle.entries.random(),
            shellStyle = ShellGlyphStyle.entries.random(),
            drawerStyle = DrawerIconStyle.entries.random(),
            composerChipStyle = ComposerChipStyle.entries.random(),
            sendButtonStyle = SendButtonStyle.entries.random(),
            chatBubbleStyle = ChatBubbleStyle.entries.random(),
            connectionHeroMode = listOf(ConnectionHeroMode.Wave, ConnectionHeroMode.Compact).random(),
        )
    }
}
