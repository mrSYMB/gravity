package ai.opencode.core.ui

import ai.opencode.core.sharing.SharedKeys
import ai.opencode.core.sharing.shared
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

enum class WorkingGlyphStyle(val id: String, val label: String) {
    FeatheredWave("w1", "Luma Veil"),
    DotOrb("w2", "Gravity Dot Orb"),
    HorizonComet("w3", "Horizon Comet"),
    OrganicDrift("w4", "Organic Drift"),
    ;

    companion object {
        fun fromId(id: String): WorkingGlyphStyle = entries.firstOrNull { it.id == id } ?: FeatheredWave
    }
}

enum class ShellGlyphStyle(val id: String, val label: String) {
    LedDisc("a", "Gravity LED Disc"),
    TerminalMatrix("b", "Terminal >_"),
    DotStream("c", "Dot Stream Wave"),
    DualChevron("d", "Dual Chevron >>"),
    ;

    companion object {
        fun fromId(id: String): ShellGlyphStyle = entries.firstOrNull { it.id == id } ?: TerminalMatrix
    }
}

enum class DrawerIconStyle(val id: String, val label: String) {
    DotMonogram("d1", "Dot Monogram"),
    LuminousDot("d2", "Luminous Dot"),
    MicroDotRing("d3", "Micro Dot-Ring"),
    HairlineGlass("d4", "Hairline Glass"),
    DotIdenticon("d5", "3x3 Identicon"),
    MatrixPill("d6", "Matrix Pill"),
    LedBadge("d7", "LED Badge"),
    ;

    companion object {
        fun fromId(id: String): DrawerIconStyle = entries.firstOrNull { it.id == id } ?: DotMonogram
    }
}

enum class ComposerLevelTint(val id: String, val label: String) {
    Bright("bright", "Bright"),
    Model("model", "Model"),
    LedGradient("led", "LED"),
    LedAccent("accent", "Accent"),
    Effort("effort", "Effort"),
    ;

    companion object {
        fun fromId(id: String): ComposerLevelTint = entries.firstOrNull { it.id == id } ?: Bright
    }
}

enum class ComposerChipStyle(val id: String, val label: String) {
    CleanAccent("s1", "S1 · Clean Text"),
    MonoPill("s2", "S2 · Mono Pill"),
    UnifiedCapsule("s3", "S3 · Unified Capsule"),
    LedDots("s4", "S4 · LED Dots"),
    LedBars("s5", "S5 · LED Bars"),
    StatusDotPill("s6", "S6 · Status Dot Pill"),
    MicroDot("s7", "S7 · Micro Dot 3×5"),
    MicroDotPill("s8", "S8 · Micro Dot Pill"),
    TwoLineAccent("c1", "C1 · Two-Line Text"),
    TwoLineLedBar("c2", "C2 · Two-Line LED Bar"),
    TwoLineMicroDot("c3", "C3 · Two-Line Micro Dot"),
    ;

    val isStacked: Boolean
        get() = this == TwoLineAccent || this == TwoLineLedBar || this == TwoLineMicroDot

    companion object {
        fun fromId(id: String): ComposerChipStyle = entries.firstOrNull { it.id == id } ?: CleanAccent
    }
}

@Composable
private fun rememberActiveLedPalette(override: GravityLedPalette?): GravityLedPalette {
    if (override != null) return override
    val id by remember { shared(SharedKeys.ledPalette).flow }.collectAsState()
    return remember(id) { GravityLedPalette.fromId(id) }
}

fun effortStatusDotColor(
    litCount: Int,
    isDark: Boolean,
    palette: GravityLedPalette = GravityLedPalette.Gravity,
): Color = if (palette == GravityLedPalette.Gravity) {
    when (litCount.coerceIn(1, 4)) {
        1 -> if (isDark) Color(0xFF94A3B8) else Color(0xFF64748B)
        2 -> if (isDark) GravityCream else Color(0xFF334155)
        3 -> if (isDark) GravityWarm else Color(0xFFD97706)
        else -> if (isDark) GravityCyan else Color(0xFF0284C7)
    }
} else {
    palette.spectrum((litCount.coerceIn(1, 4) - 1) / 3f, isDark)
}

@Composable
fun GravityLedEffortStrip(
    litCount: Int,
    isBar: Boolean,
    modifier: Modifier = Modifier,
    totalCount: Int = 4,
    paletteOverride: GravityLedPalette? = null,
) {
    val colors = OpenCodeTheme.colors
    val activePalette = rememberActiveLedPalette(paletteOverride)
    val safeLit = litCount.coerceIn(0, totalCount)
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(if (isBar) 2.5.dp else 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (i in 0 until totalCount) {
            val active = i < safeLit
            val segColor = if (active) {
                activePalette.spectrum(i / (totalCount - 1f).coerceAtLeast(1f), colors.isDark)
            } else {
                colors.text.copy(alpha = 0.16f)
            }
            if (isBar) {
                Box(
                    Modifier
                        .width(8.dp)
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(segColor),
                )
            } else {
                Box(
                    Modifier
                        .size(4.5.dp)
                        .clip(CircleShape)
                        .background(segColor),
                )
            }
        }
    }
}

@Composable
fun GravityComposerChipPreview(
    style: ComposerChipStyle,
    modifier: Modifier = Modifier,
    paletteOverride: GravityLedPalette? = null,
    tintOverride: ComposerLevelTint? = null,
) {
    val colors = OpenCodeTheme.colors
    val activePalette = rememberActiveLedPalette(paletteOverride)
    val tintId by remember { shared(SharedKeys.composerLevelTint).flow }.collectAsState()
    val activeTint = tintOverride ?: remember(tintId) { ComposerLevelTint.fromId(tintId) }
    val modelName = "Orchestrator (Neon)"
    val effortWord = "Medium"
    val litCount = 2
    val pillShape = RoundedCornerShape(999.dp)
    val wordStyle = OpenCodeTextStyles.caption2.copy(
        fontFamily = FontFamily.Monospace,
        fontSize = 10.5.sp,
        fontWeight = FontWeight.SemiBold,
        platformStyle = PlatformTextStyle(includeFontPadding = false),
    )

    when (style) {
        ComposerChipStyle.CleanAccent -> Row(
            modifier = modifier,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(modelName, style = OpenCodeTextStyles.caption1.copy(fontWeight = FontWeight.Medium), color = colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("·", style = OpenCodeTextStyles.caption1, color = colors.tertiaryText)
            GravityLevelWordText(effortWord, activeTint, activePalette, litCount, wordStyle)
        }
        ComposerChipStyle.MonoPill -> Row(
            modifier = modifier,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(modelName, style = OpenCodeTextStyles.caption1.copy(fontWeight = FontWeight.Medium), color = colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Box(
                Modifier
                    .clip(pillShape)
                    .background(colors.text.copy(alpha = 0.08f))
                    .border(1.dp, colors.text.copy(alpha = 0.14f), pillShape)
                    .padding(horizontal = 7.dp, vertical = 2.dp),
            ) {
                GravityLevelWordText(effortWord, activeTint, activePalette, litCount, wordStyle)
            }
        }
        ComposerChipStyle.UnifiedCapsule -> Row(
            modifier = modifier
                .clip(pillShape)
                .background(colors.text.copy(alpha = 0.055f))
                .border(1.dp, colors.text.copy(alpha = 0.12f), pillShape)
                .padding(horizontal = 9.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(modelName, style = OpenCodeTextStyles.caption1.copy(fontWeight = FontWeight.Medium), color = colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Box(Modifier.width(1.dp).height(11.dp).background(colors.text.copy(alpha = 0.16f)))
            GravityLevelWordText(effortWord, activeTint, activePalette, litCount, wordStyle)
        }
        ComposerChipStyle.LedDots -> Row(
            modifier = modifier,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(modelName, style = OpenCodeTextStyles.caption1.copy(fontWeight = FontWeight.Medium), color = colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            GravityLedEffortStrip(litCount = litCount, isBar = false, paletteOverride = activePalette)
            GravityLevelWordText(effortWord, activeTint, activePalette, litCount, wordStyle.copy(fontWeight = FontWeight.Medium))
        }
        ComposerChipStyle.LedBars -> Row(
            modifier = modifier,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(modelName, style = OpenCodeTextStyles.caption1.copy(fontWeight = FontWeight.Medium), color = colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            GravityLedEffortStrip(litCount = litCount, isBar = true, paletteOverride = activePalette)
            GravityLevelWordText(effortWord, activeTint, activePalette, litCount, wordStyle.copy(fontWeight = FontWeight.Medium))
        }
        ComposerChipStyle.StatusDotPill -> Row(
            modifier = modifier,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(modelName, style = OpenCodeTextStyles.caption1.copy(fontWeight = FontWeight.Medium), color = colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(
                Modifier
                    .clip(pillShape)
                    .background(colors.text.copy(alpha = 0.06f))
                    .border(1.dp, colors.text.copy(alpha = 0.12f), pillShape)
                    .padding(horizontal = 7.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(5.dp).clip(CircleShape).background(effortStatusDotColor(litCount, colors.isDark, activePalette)))
                GravityLevelWordText(effortWord, activeTint, activePalette, litCount, wordStyle)
            }
        }
        ComposerChipStyle.MicroDot -> Row(
            modifier = modifier,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(modelName, style = OpenCodeTextStyles.caption1.copy(fontWeight = FontWeight.Medium), color = colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("·", style = OpenCodeTextStyles.caption1, color = colors.tertiaryText)
            GravityMicroDotText(
                text = effortWord,
                tint = activeTint,
                palette = activePalette,
                litCount = litCount,
                dotStep = 1.15.dp,
                dotRadius = 0.44.dp,
            )
        }
        ComposerChipStyle.MicroDotPill -> Row(
            modifier = modifier,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(modelName, style = OpenCodeTextStyles.caption1.copy(fontWeight = FontWeight.Medium), color = colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Box(
                Modifier
                    .clip(pillShape)
                    .background(colors.text.copy(alpha = 0.055f))
                    .border(1.dp, colors.text.copy(alpha = 0.12f), pillShape)
                    .padding(horizontal = 7.dp, vertical = 3.5.dp),
                contentAlignment = Alignment.Center,
            ) {
                GravityMicroDotText(
                    text = effortWord,
                    tint = activeTint,
                    palette = activePalette,
                    litCount = litCount,
                    dotStep = 1.05.dp,
                    dotRadius = 0.4.dp,
                )
            }
        }
        ComposerChipStyle.TwoLineAccent -> Column(
            modifier = modifier,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(modelName, style = OpenCodeTextStyles.caption1.copy(fontWeight = FontWeight.Medium), color = colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            GravityLevelWordText(
                effortWord,
                activeTint,
                activePalette,
                litCount,
                OpenCodeTextStyles.caption2.copy(
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                ),
            )
        }
        ComposerChipStyle.TwoLineLedBar -> Column(
            modifier = modifier,
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(modelName, style = OpenCodeTextStyles.caption1.copy(fontWeight = FontWeight.Medium), color = colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                GravityLedEffortStrip(litCount = litCount, isBar = true, paletteOverride = activePalette)
                GravityLevelWordText(effortWord, activeTint, activePalette, litCount, wordStyle.copy(fontSize = 10.sp, fontWeight = FontWeight.Medium))
            }
        }
        ComposerChipStyle.TwoLineMicroDot -> Column(
            modifier = modifier,
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(modelName, style = OpenCodeTextStyles.caption1.copy(fontWeight = FontWeight.Medium), color = colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            GravityMicroDotText(
                text = effortWord,
                tint = activeTint,
                palette = activePalette,
                litCount = litCount,
                dotStep = 1.1.dp,
                dotRadius = 0.42.dp,
            )
        }
    }
}

fun composerLevelTintColor(
    tint: ComposerLevelTint,
    palette: GravityLedPalette,
    litCount: Int,
    isDark: Boolean,
    textColor: Color,
): Color = when (tint) {
    ComposerLevelTint.Bright -> if (isDark) Color(0xFFEBEBF0) else textColor
    ComposerLevelTint.Model -> textColor
    ComposerLevelTint.LedAccent -> palette.accent(isDark)
    ComposerLevelTint.Effort -> effortStatusDotColor(litCount, isDark, palette)
    ComposerLevelTint.LedGradient -> palette.accent(isDark)
}

@Composable
fun GravityLevelWordText(
    word: String,
    tint: ComposerLevelTint,
    palette: GravityLedPalette,
    litCount: Int,
    style: TextStyle,
    modifier: Modifier = Modifier,
) {
    val colors = OpenCodeTheme.colors
    if (tint == ComposerLevelTint.LedGradient) {
        val brush = remember(palette, colors.isDark) { palette.textGradientBrush(colors.isDark) }
        Text(
            text = word,
            style = style.copy(brush = brush),
            maxLines = 1,
            softWrap = false,
            modifier = modifier,
        )
    } else {
        val color = composerLevelTintColor(tint, palette, litCount, colors.isDark, colors.text)
        Text(
            text = word,
            style = style,
            color = color,
            maxLines = 1,
            softWrap = false,
            modifier = modifier,
        )
    }
}

/**
 * Compact 3×5 micro dot-matrix text (~6 dp tall) matching the composer `+` and mic dot density.
 */
@Composable
fun GravityMicroDotText(
    text: String,
    tint: ComposerLevelTint,
    palette: GravityLedPalette,
    litCount: Int,
    modifier: Modifier = Modifier,
    dotStep: Dp = 1.25.dp,
    dotRadius: Dp = 0.48.dp,
    dimAlpha: Float = 0.06f,
) {
    val colors = OpenCodeTheme.colors
    val upper = remember(text) { text.uppercase() }
    val totalCols = remember(upper) {
        if (upper.isEmpty()) 0 else upper.indices.sumOf { i ->
            val w = microDotGlyph(upper[i]).firstOrNull()?.length ?: 3
            if (i < upper.lastIndex) w + 1 else w
        }
    }
    if (totalCols == 0) return
    val width = dotStep * (totalCols - 1).coerceAtLeast(1) + dotRadius * 2f
    val height = dotStep * 4 + dotRadius * 2f
    val solidColor = composerLevelTintColor(tint, palette, litCount, colors.isDark, colors.text)
    Canvas(
        modifier = modifier
            .size(width = width, height = height)
            .semantics { contentDescription = text },
    ) {
        val stepPx = dotStep.toPx()
        val rPx = dotRadius.toPx()
        val dimColor = colors.text.copy(alpha = dimAlpha)
        var colOffset = 0
        for ((index, ch) in upper.withIndex()) {
            val rows = microDotGlyph(ch)
            val glyphWidth = rows.firstOrNull()?.length ?: 3
            for (r in 0 until 5) {
                val row = rows.getOrElse(r) { "" }
                for (c in 0 until glyphWidth) {
                    val lit = c < row.length && row[c] == '#'
                    val colIdx = colOffset + c
                    val dotColor = if (lit) {
                        if (tint == ComposerLevelTint.LedGradient) {
                            val u = if (totalCols > 1) colIdx.toFloat() / (totalCols - 1) else 0f
                            palette.spectrum(u, colors.isDark)
                        } else {
                            solidColor
                        }
                    } else {
                        dimColor
                    }
                    drawCircle(
                        color = dotColor,
                        radius = rPx,
                        center = Offset(rPx + colIdx * stepPx, rPx + r * stepPx),
                    )
                }
            }
            colOffset += glyphWidth
            if (index < upper.lastIndex) {
                for (r in 0 until 5) {
                    drawCircle(
                        color = dimColor,
                        radius = rPx,
                        center = Offset(rPx + colOffset * stepPx, rPx + r * stepPx),
                    )
                }
                colOffset += 1
            }
        }
    }
}

private fun microDotGlyph(ch: Char): List<String> = MICRO_DOT_FONT[ch] ?: MICRO_DOT_SPACE

private val MICRO_DOT_SPACE = listOf("..", "..", "..", "..", "..")

private val MICRO_DOT_FONT: Map<Char, List<String>> = mapOf(
    'A' to listOf(".#.", "#.#", "###", "#.#", "#.#"),
    'B' to listOf("##.", "#.#", "##.", "#.#", "##."),
    'C' to listOf(".##", "#..", "#..", "#..", ".##"),
    'D' to listOf("##.", "#.#", "#.#", "#.#", "##."),
    'E' to listOf("###", "#..", "##.", "#..", "###"),
    'F' to listOf("###", "#..", "##.", "#..", "#.."),
    'G' to listOf(".##", "#..", "#.#", "#.#", ".##"),
    'H' to listOf("#.#", "#.#", "###", "#.#", "#.#"),
    'I' to listOf("###", ".#.", ".#.", ".#.", "###"),
    'J' to listOf("..#", "..#", "..#", "#.#", ".#."),
    'K' to listOf("#.#", "#.#", "##.", "#.#", "#.#"),
    'L' to listOf("#..", "#..", "#..", "#..", "###"),
    'M' to listOf("#...#", "##.##", "#.#.#", "#...#", "#...#"),
    'N' to listOf("#..#", "##.#", "#.##", "#..#", "#..#"),
    'O' to listOf(".#.", "#.#", "#.#", "#.#", ".#."),
    'P' to listOf("##.", "#.#", "##.", "#..", "#.."),
    'Q' to listOf(".#.", "#.#", "#.#", ".##", "..#"),
    'R' to listOf("##.", "#.#", "##.", "#.#", "#.#"),
    'S' to listOf(".##", "#..", ".#.", "..#", "##."),
    'T' to listOf("###", ".#.", ".#.", ".#.", ".#."),
    'U' to listOf("#.#", "#.#", "#.#", "#.#", "###"),
    'V' to listOf("#.#", "#.#", "#.#", "#.#", ".#."),
    'W' to listOf("#...#", "#...#", "#.#.#", "##.##", "#...#"),
    'X' to listOf("#.#", "#.#", ".#.", "#.#", "#.#"),
    'Y' to listOf("#.#", "#.#", ".#.", ".#.", ".#."),
    'Z' to listOf("###", "..#", ".#.", "#..", "###"),
    '0' to listOf("###", "#.#", "#.#", "#.#", "###"),
    '1' to listOf(".#.", "##.", ".#.", ".#.", "###"),
    '2' to listOf("###", "..#", "###", "#..", "###"),
    '3' to listOf("###", "..#", ".##", "..#", "###"),
    '4' to listOf("#.#", "#.#", "###", "..#", "..#"),
    '5' to listOf("###", "#..", "###", "..#", "###"),
    '6' to listOf("###", "#..", "###", "#.#", "###"),
    '7' to listOf("###", "..#", "..#", ".#.", ".#."),
    '8' to listOf("###", "#.#", "###", "#.#", "###"),
    '9' to listOf("###", "#.#", "###", "..#", "###"),
    '-' to listOf("...", "...", "###", "...", "..."),
    '+' to listOf("...", ".#.", "###", ".#.", "..."),
    '.' to listOf("..", "..", "..", "..", ".#"),
    ' ' to MICRO_DOT_SPACE,
)

private val GravityWarm = Color(0xFFFFC68A)
private val GravityCream = Color(0xFFF5F0E8)
private val GravityCyan = Color(0xFF7DD6F5)

/**
 * Renders short uppercase labels as a crisp 5×7 dot-matrix glyph matching the composer's
 * dot-matrix `+`, mic, and send icons.
 */
@Composable
fun GravityDotMatrixText(
    text: String,
    color: Color,
    modifier: Modifier = Modifier,
    dotStep: Dp = 1.8.dp,
    dotRadius: Dp = 0.68.dp,
    dimAlpha: Float = 0.08f,
) {
    val upper = remember(text) { text.uppercase() }
    val totalCols = remember(upper) {
        if (upper.isEmpty()) 0 else upper.indices.sumOf { i ->
            val w = dotMatrixGlyph(upper[i]).firstOrNull()?.length ?: 5
            if (i < upper.lastIndex) w + 1 else w
        }
    }
    if (totalCols == 0) return
    val width = dotStep * (totalCols - 1).coerceAtLeast(1) + dotRadius * 2f
    val height = dotStep * 6 + dotRadius * 2f
    Canvas(
        modifier = modifier
            .size(width = width, height = height)
            .semantics { contentDescription = text },
    ) {
        val stepPx = dotStep.toPx()
        val rPx = dotRadius.toPx()
        val dimColor = color.copy(alpha = dimAlpha)
        var colOffset = 0
        for ((index, ch) in upper.withIndex()) {
            val rows = dotMatrixGlyph(ch)
            val glyphWidth = rows.firstOrNull()?.length ?: 5
            for (r in 0 until 7) {
                val row = rows.getOrElse(r) { "" }
                for (c in 0 until glyphWidth) {
                    val lit = c < row.length && row[c] == '#'
                    drawCircle(
                        color = if (lit) color else dimColor,
                        radius = rPx,
                        center = Offset(rPx + (colOffset + c) * stepPx, rPx + r * stepPx),
                    )
                }
            }
            colOffset += glyphWidth
            if (index < upper.lastIndex) {
                for (r in 0 until 7) {
                    drawCircle(
                        color = dimColor,
                        radius = rPx,
                        center = Offset(rPx + colOffset * stepPx, rPx + r * stepPx),
                    )
                }
                colOffset += 1
            }
        }
    }
}

private fun dotMatrixGlyph(ch: Char): List<String> = DOT_MATRIX_FONT[ch] ?: DOT_MATRIX_SPACE

private val DOT_MATRIX_SPACE = listOf("...", "...", "...", "...", "...", "...", "...")

private val DOT_MATRIX_FONT: Map<Char, List<String>> = mapOf(
    'A' to listOf(".###.", "#...#", "#...#", "#####", "#...#", "#...#", "#...#"),
    'B' to listOf("####.", "#...#", "#...#", "####.", "#...#", "#...#", "####."),
    'C' to listOf(".####", "#....", "#....", "#....", "#....", "#....", ".####"),
    'D' to listOf("####.", "#...#", "#...#", "#...#", "#...#", "#...#", "####."),
    'E' to listOf("#####", "#....", "#....", "####.", "#....", "#....", "#####"),
    'F' to listOf("#####", "#....", "#....", "####.", "#....", "#....", "#...."),
    'G' to listOf(".####", "#....", "#....", "#.###", "#...#", "#...#", ".####"),
    'H' to listOf("#...#", "#...#", "#...#", "#####", "#...#", "#...#", "#...#"),
    'I' to listOf("###", ".#.", ".#.", ".#.", ".#.", ".#.", "###"),
    'J' to listOf("..###", "...#.", "...#.", "...#.", "#..#.", "#..#.", ".##.."),
    'K' to listOf("#...#", "#..#.", "#.#..", "##...", "#.#..", "#..#.", "#...#"),
    'L' to listOf("#....", "#....", "#....", "#....", "#....", "#....", "#####"),
    'M' to listOf("#...#", "##.##", "#.#.#", "#.#.#", "#...#", "#...#", "#...#"),
    'N' to listOf("#...#", "##..#", "#.#.#", "#..##", "#...#", "#...#", "#...#"),
    'O' to listOf(".###.", "#...#", "#...#", "#...#", "#...#", "#...#", ".###."),
    'P' to listOf("####.", "#...#", "#...#", "####.", "#....", "#....", "#...."),
    'Q' to listOf(".###.", "#...#", "#...#", "#...#", "#.#.#", "#..#.", ".##.#"),
    'R' to listOf("####.", "#...#", "#...#", "####.", "#.#..", "#..#.", "#...#"),
    'S' to listOf(".####", "#....", "#....", ".###.", "....#", "....#", "####."),
    'T' to listOf("#####", "..#..", "..#..", "..#..", "..#..", "..#..", "..#.."),
    'U' to listOf("#...#", "#...#", "#...#", "#...#", "#...#", "#...#", ".###."),
    'V' to listOf("#...#", "#...#", "#...#", "#...#", "#...#", ".#.#.", "..#.."),
    'W' to listOf("#...#", "#...#", "#...#", "#.#.#", "#.#.#", "##.##", "#...#"),
    'X' to listOf("#...#", "#...#", ".#.#.", "..#..", ".#.#.", "#...#", "#...#"),
    'Y' to listOf("#...#", "#...#", ".#.#.", "..#..", "..#..", "..#..", "..#.."),
    'Z' to listOf("#####", "....#", "...#.", "..#..", ".#...", "#....", "#####"),
    '0' to listOf(".###.", "#..##", "#.#.#", "#.#.#", "##..#", "#...#", ".###."),
    '1' to listOf(".#.", "##.", ".#.", ".#.", ".#.", ".#.", "###"),
    '2' to listOf(".###.", "#...#", "....#", "..##.", ".#...", "#....", "#####"),
    '3' to listOf("####.", "....#", "....#", ".###.", "....#", "....#", "####."),
    '4' to listOf("#...#", "#...#", "#...#", "#####", "....#", "....#", "....#"),
    '5' to listOf("#####", "#....", "####.", "....#", "....#", "#...#", ".###."),
    '6' to listOf(".###.", "#....", "####.", "#...#", "#...#", "#...#", ".###."),
    '7' to listOf("#####", "....#", "...#.", "..#..", ".#...", ".#...", ".#..."),
    '8' to listOf(".###.", "#...#", "#...#", ".###.", "#...#", "#...#", ".###."),
    '9' to listOf(".###.", "#...#", "#...#", ".####", "....#", "....#", ".###."),
    '-' to listOf(".....", ".....", ".....", ".###.", ".....", ".....", "....."),
    '+' to listOf(".....", "..#..", "..#..", "#####", "..#..", "..#..", "....."),
    '.' to listOf("...", "...", "...", "...", "...", "...", ".#."),
    ' ' to DOT_MATRIX_SPACE,
)

private fun DrawScope.drawSoftLedDot(center: Offset, radius: Float, tint: Color, brightness: Float) {
    val b = brightness.coerceIn(0f, 1f)
    if (b <= 0.025f) return
    drawCircle(
        color = tint.copy(alpha = 0.24f * b),
        radius = radius * 2.15f,
        center = center,
    )
    drawCircle(
        color = tint.copy(alpha = b),
        radius = radius * (0.72f + 0.34f * b),
        center = center,
    )
    if (b > 0.65f) {
        val coreAlpha = ((b - 0.65f) / 0.35f) * 0.85f
        drawCircle(
            color = Color.White.copy(alpha = coreAlpha),
            radius = radius * 0.44f,
            center = center,
        )
    }
}

/**
 * Borderless Gravity Working animations with edge feathering / radial falloff (no hard rectangular dot frame).
 */
@Composable
fun GravityWorkingGlyphVisual(
    style: WorkingGlyphStyle,
    speed: Float = 1f,
    animate: Boolean = true,
    modifier: Modifier = Modifier,
    paletteOverride: GravityLedPalette? = null,
) {
    val activePalette = rememberActiveLedPalette(paletteOverride)
    val isDark = OpenCodeTheme.colors.isDark
    val safeSpeed = speed.coerceIn(0.4f, 2.5f)
    if (style == WorkingGlyphStyle.FeatheredWave) {
        GravityLumaVeilWorkingSquare(
            modifier = modifier,
            isAnimated = animate,
            isDark = isDark,
            speed = safeSpeed,
        )
        return
    }
    val currentSpeed by rememberUpdatedState(safeSpeed)
    var phase by remember { mutableFloatStateOf(0.9f) }
    LaunchedEffect(animate) {
        if (!animate) {
            phase = 0.9f
            return@LaunchedEffect
        }
        var lastNanos = withFrameNanos { it }
        val twoPi = (2.0 * PI).toFloat()
        while (true) {
            withFrameNanos { now ->
                val dt = ((now - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.1f)
                lastNanos = now
                phase = (phase + dt * currentSpeed * (twoPi / 2.2f)) % twoPi
            }
        }
    }

    Canvas(modifier.clearAndSetSemantics {}) {
        when (style) {
            WorkingGlyphStyle.FeatheredWave -> {
                val cols = 11
                val rows = 5
                val stepX = size.width / (cols + 0.6f)
                val stepY = size.height / (rows + 0.6f)
                val ox = (size.width - (cols - 1) * stepX) / 2f
                val oy = (size.height - (rows - 1) * stepY) / 2f
                val r0 = minOf(stepX, stepY) * 0.33f
                for (c in 0 until cols) {
                    val u = c / (cols - 1f)
                    val edgeFade = sin(u * PI).toFloat().coerceIn(0f, 1f).pow(0.75f)
                    val crest = 2.0f + 1.25f * sin(u * PI.toFloat() * 1.65f - phase)
                    val tint = activePalette.spectrum(u, isDark)
                    for (r in 0 until rows) {
                        val d = r - crest
                        val b = exp(-d * d * 1.08f) * edgeFade
                        drawSoftLedDot(Offset(ox + c * stepX, oy + r * stepY), r0, tint, b)
                    }
                }
            }

            WorkingGlyphStyle.DotOrb -> {
                val n = 7
                val step = minOf(size.width, size.height) / (n + 0.8f)
                val ox = (size.width - (n - 1) * step) / 2f
                val oy = (size.height - (n - 1) * step) / 2f
                val r0 = step * 0.33f
                val center = (n - 1) / 2f
                for (r in 0 until n) {
                    for (c in 0 until n) {
                        val dx = c - center
                        val dy = r - center
                        val radial = sqrt(dx * dx + dy * dy) / 3.15f
                        if (radial > 1.05f) continue
                        val falloff = (1f - radial * radial * 0.78f).coerceIn(0f, 1f)
                        val angle = atan2(dy, dx)
                        val swirl = 0.5f + 0.5f * sin(angle * 2f - phase * 1.2f + radial * 2.2f)
                        val pulse = 0.55f + 0.45f * sin(phase - radial * 2.0f)
                        val b = falloff * (0.28f + 0.72f * swirl * pulse)
                        drawSoftLedDot(Offset(ox + c * step, oy + r * step), r0, activePalette.spectrum(c / (n - 1f), isDark), b)
                    }
                }
            }

            WorkingGlyphStyle.HorizonComet -> {
                val cols = 9
                val rows = 3
                val stepX = size.width / (cols + 0.8f)
                val stepY = size.height / (rows + 1.6f)
                val ox = (size.width - (cols - 1) * stepX) / 2f
                val oy = (size.height - (rows - 1) * stepY) / 2f
                val r0 = minOf(stepX, stepY) * 0.29f
                val cycle = (phase / (2f * PI.toFloat()))
                val head = cycle * (cols + 3f) - 1.5f
                for (c in 0 until cols) {
                    val u = c / (cols - 1f)
                    val edgeFade = sin(u * PI).toFloat().coerceIn(0f, 1f).pow(0.55f)
                    val dist = abs(c - head)
                    val comet = exp(-dist * dist * 0.38f)
                    val tint = activePalette.spectrum(u, isDark)
                    for (r in 0 until rows) {
                        val rowWeight = if (r == 1) 1.0f else 0.38f * comet
                        val b = (0.14f + 0.86f * comet) * rowWeight * edgeFade
                        drawSoftLedDot(Offset(ox + c * stepX, oy + r * stepY), r0, tint, b)
                    }
                }
            }

            WorkingGlyphStyle.OrganicDrift -> {
                val cols = 9
                val rows = 5
                val step = minOf(size.width / (cols + 0.6f), size.height / (rows + 0.6f))
                val ox = (size.width - (cols - 1) * step) / 2f
                val oy = (size.height - (rows - 1) * step) / 2f
                val r0 = step * 0.32f
                for (r in 0 until rows) {
                    for (c in 0 until cols) {
                        val nx = (c - 4f) / 4.2f
                        val ny = (r - 2f) / 2.2f
                        val env = exp(-(nx * nx + ny * ny) * 1.05f)
                        val w = 0.5f + 0.5f * sin(nx * 2.6f + phase + cos(ny * 2.1f - phase * 0.8f))
                        val b = env * (0.20f + 0.80f * w)
                        drawSoftLedDot(Offset(ox + c * step, oy + r * step), r0, activePalette.spectrum(c / (cols - 1f), isDark), b)
                    }
                }
            }
        }
    }
}

/**
 * Gravity-themed Shell glyph (`A` LED disc, `B` Terminal `>_`, `C` Dot stream, `D` Dual chevron `>>`).
 */
@Composable
fun GravityShellGlyphVisual(
    style: ShellGlyphStyle,
    speed: Float = 1f,
    active: Boolean = true,
    animate: Boolean = true,
    modifier: Modifier = Modifier,
    paletteOverride: GravityLedPalette? = null,
) {
    val activePalette = rememberActiveLedPalette(paletteOverride)
    val safeSpeed = speed.coerceIn(0.4f, 2.5f)
    val colors = OpenCodeTheme.colors
    val isDark = colors.isDark
    val currentSpeed by rememberUpdatedState(safeSpeed)
    var progress by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(active, animate) {
        if (!active || !animate) {
            progress = 0f
            return@LaunchedEffect
        }
        var lastNanos = withFrameNanos { it }
        while (true) {
            withFrameNanos { now ->
                val dt = ((now - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.1f)
                lastNanos = now
                progress = (progress + dt * currentSpeed / 2.1f) % 1f
            }
        }
    }

    Canvas(modifier.clearAndSetSemantics {}) {
        val dimColor = colors.text.copy(alpha = if (active) 0.13f else 0.08f)

        when (style) {
            ShellGlyphStyle.LedDisc -> {
                val n = 7
                val pitch = minOf(size.width, size.height) * 0.125f
                val ox = (size.width - (n - 1) * pitch) / 2f
                val oy = (size.height - (n - 1) * pitch) / 2f
                val r0 = pitch * 0.34f
                val center = (n - 1) / 2f
                val headCol = if (active) progress * n else 2f
                for (r in 0 until n) {
                    for (c in 0 until n) {
                        val dx = c - center
                        val dy = r - center
                        if (dx * dx + dy * dy > 10.6f) continue
                        val pos = Offset(ox + c * pitch, oy + r * pitch)
                        drawCircle(color = dimColor, radius = r0 * 0.85f, center = pos)
                        val dyAbs = abs(r - 3)
                        if (dyAbs <= 2) {
                            val expected = (((headCol - dyAbs) % n) + n) % n
                            var dCol = abs(c - expected)
                            dCol = minOf(dCol, n - dCol)
                            val b = (1f - dCol * 1.15f).coerceIn(0f, 1f) * if (active) 0.96f else 0.78f
                            drawSoftLedDot(pos, r0, activePalette.spectrum(c / (n - 1f), isDark), b)
                        }
                    }
                }
            }

            ShellGlyphStyle.TerminalMatrix -> {
                val cols = 7
                val rows = 5
                val pitch = minOf(size.width / (cols + 0.6f), size.height / (rows + 0.6f))
                val ox = (size.width - (cols - 1) * pitch) / 2f
                val oy = (size.height - (rows - 1) * pitch) / 2f
                val r0 = pitch * 0.33f
                val cursorPulse = if (active) 0.45f + 0.55f * (0.5f + 0.5f * sin(progress * 4f * PI.toFloat())) else 0.72f
                val scanCol = progress * 9f
                for (r in 0 until rows) {
                    for (c in 0 until cols) {
                        val pos = Offset(ox + c * pitch, oy + r * pitch)
                        drawCircle(color = dimColor, radius = r0 * 0.85f, center = pos)
                        val isChevron = (c == 0 && (r == 0 || r == 4)) || (c == 1 && (r == 1 || r == 3)) || (c == 2 && r == 2)
                        val isCursor = r == 4 && (c == 4 || c == 5)
                        var b = 0f
                        var tint = activePalette.spectrum(c / (cols - 1f), isDark)
                        if (isChevron) {
                            b = if (active) 0.96f else 0.78f
                            tint = lerp(activePalette.spectrum(0.05f, isDark), activePalette.spectrum(0.45f, isDark), c / 2f)
                        }
                        if (isCursor && cursorPulse > b) {
                            b = cursorPulse
                            tint = activePalette.spectrum(0.85f, isDark)
                        }
                        if (active && animate && c >= 3 && r < 4) {
                            val wave = (1f - abs(c - scanCol) * 0.95f).coerceIn(0f, 1f)
                            val rowFade = if (r == 1 || r == 2) 0.82f else 0.42f
                            val ripple = wave * rowFade
                            if (ripple > b) {
                                b = ripple
                                tint = activePalette.spectrum(c / (cols - 1f), isDark)
                            }
                        }
                        drawSoftLedDot(pos, r0, tint, b)
                    }
                }
            }

            ShellGlyphStyle.DotStream -> {
                val cols = 7
                val rows = 5
                val pitch = minOf(size.width / (cols + 0.6f), size.height / (rows + 0.6f))
                val ox = (size.width - (cols - 1) * pitch) / 2f
                val oy = (size.height - (rows - 1) * pitch) / 2f
                val r0 = pitch * 0.34f
                val amp = if (active) 0.85f else 0.32f
                val p = progress * (2f * PI.toFloat())
                for (r in 0 until rows) {
                    val rowFromBottom = rows - 1 - r
                    for (c in 0 until cols) {
                        val pos = Offset(ox + c * pitch, oy + r * pitch)
                        drawCircle(color = dimColor, radius = r0 * 0.85f, center = pos)
                        val u = c / (cols - 1f)
                        val barH = 1.0f + amp * 3.4f * (0.5f + 0.5f * sin(u * PI.toFloat() * 1.9f - p))
                        val b = (barH - rowFromBottom).coerceIn(0f, 1f) * 0.96f
                        drawSoftLedDot(pos, r0, activePalette.spectrum(u, isDark), b)
                    }
                }
            }

            ShellGlyphStyle.DualChevron -> {
                val cols = 9
                val rows = 5
                val pitch = minOf(size.width / (cols + 0.5f), size.height / (rows + 0.6f))
                val ox = (size.width - (cols - 1) * pitch) / 2f
                val oy = (size.height - (rows - 1) * pitch) / 2f
                val r0 = pitch * 0.33f
                val shift = if (active) progress * cols else 1f
                for (r in 0 until rows) {
                    val dy = abs(r - 2)
                    for (c in 0 until cols) {
                        val pos = Offset(ox + c * pitch, oy + r * pitch)
                        drawCircle(color = dimColor, radius = r0 * 0.85f, center = pos)
                        var b = 0f
                        for (offset in intArrayOf(0, 3)) {
                            val head = (((shift + offset - dy) % cols) + cols) % cols
                            var d = c - head
                            if (d > cols / 2f) d -= cols
                            if (d < -cols / 2f) d += cols
                            val v = if (d >= 0f) (1f - d * 1.35f).coerceIn(0f, 1f) else (1f + d * 0.7f).coerceIn(0f, 1f) * if (active) 0.48f else 0.12f
                            if (v > b) b = v
                        }
                        drawSoftLedDot(pos, r0, activePalette.spectrum(c / (cols - 1f), isDark), b * if (active) 0.98f else 0.78f)
                    }
                }
            }
        }
    }
}

private val DrawerPillShape = RoundedCornerShape(7.dp)

private fun drawerTintFor(seed: String, initial: String, palette: GravityLedPalette, isDark: Boolean): Color {
    val hash = (seed.ifEmpty { initial }).hashCode().let { if (it == Int.MIN_VALUE) 0 else abs(it) }
    val stops = floatArrayOf(0.08f, 0.35f, 0.68f, 0.92f)
    return palette.spectrum(stops[hash % stops.size], isDark)
}

/**
 * Renders a project tile icon in one of the 5 Gravity Drawer styles (`D1`–`D5`).
 */
@Composable
fun GravityDrawerIconVisual(
    style: DrawerIconStyle,
    initial: String,
    seed: String,
    muted: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val activePalette = rememberActiveLedPalette(null)
    val isDark = OpenCodeTheme.colors.isDark
    val tint = remember(seed, initial, activePalette, isDark) { drawerTintFor(seed, initial, activePalette, isDark) }
    val alpha = if (muted) 0.62f else 0.95f
    val letter = remember(initial) { initial.trim().firstOrNull()?.uppercaseChar() ?: 'P' }

    if (style == DrawerIconStyle.HairlineGlass) {
        Box(
            modifier = modifier
                .clip(DrawerPillShape)
                .background(tint.copy(alpha = if (muted) 0.06f else 0.13f))
                .border(1.dp, tint.copy(alpha = if (muted) 0.24f else 0.52f), DrawerPillShape)
                .clearAndSetSemantics {},
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = letter.toString(),
                color = tint.copy(alpha = alpha),
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
        return
    }

    val colors = OpenCodeTheme.colors
    Box(modifier.clearAndSetSemantics {}, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            when (style) {
                DrawerIconStyle.DotMonogram -> {
                    val bitmap = monoBitmap5x5(letter)
                    val cols = 5
                    val step = size.minDimension / 6.0f
                    val ox = (size.width - (cols - 1) * step) / 2f
                    val oy = (size.height - (cols - 1) * step) / 2f
                    val dotR = step * 0.33f
                    val dimColor = colors.text.copy(alpha = 0.08f)
                    for (r in 0 until 5) {
                        val rowMask = bitmap[r]
                        for (c in 0 until 5) {
                            val on = ((rowMask shr (4 - c)) and 1) == 1
                            val pos = Offset(ox + c * step, oy + r * step)
                            drawCircle(
                                color = if (on) tint.copy(alpha = alpha) else dimColor,
                                radius = if (on) dotR else dotR * 0.72f,
                                center = pos,
                            )
                        }
                    }
                }

                DrawerIconStyle.LuminousDot -> {
                    val center = Offset(size.width / 2f, size.height / 2f)
                    val r = size.minDimension * 0.20f
                    if (!muted) {
                        drawCircle(color = tint.copy(alpha = 0.24f), radius = r * 2.0f, center = center)
                        drawCircle(color = tint.copy(alpha = alpha), radius = r, center = center)
                        drawCircle(color = Color.White.copy(alpha = 0.80f), radius = r * 0.42f, center = center)
                    } else {
                        drawCircle(color = tint.copy(alpha = 0.14f), radius = r * 1.4f, center = center)
                        drawCircle(color = tint.copy(alpha = 0.72f), radius = r * 0.78f, center = center)
                    }
                }

                DrawerIconStyle.MicroDotRing -> {
                    val count = 10
                    val ringRadius = size.minDimension * 0.39f
                    val cx = size.width / 2f
                    val cy = size.height / 2f
                    val dotR = size.minDimension * 0.044f
                    val dotAlpha = if (muted) 0.34f else 0.85f
                    for (i in 0 until count) {
                        val angle = (-Math.PI / 2.0) + (2.0 * Math.PI * i / count)
                        drawCircle(
                            color = tint.copy(alpha = dotAlpha),
                            radius = dotR,
                            center = Offset(cx + (ringRadius * cos(angle)).toFloat(), cy + (ringRadius * sin(angle)).toFloat()),
                        )
                    }
                }

                DrawerIconStyle.DotIdenticon -> {
                    val hash = (seed.ifEmpty { letter.toString() }).hashCode()
                    val step = size.minDimension / 4.2f
                    val ox = (size.width - 2f * step) / 2f
                    val oy = (size.height - 2f * step) / 2f
                    val r = step * 0.32f
                    val dimColor = colors.text.copy(alpha = 0.10f)
                    // 3x3 pattern with horizontal symmetry on outer columns so every project looks intentional
                    for (row in 0 until 3) {
                        val left = ((hash shr (row * 2)) and 1) == 1
                        val mid = ((hash shr (row * 2 + 1)) and 1) == 1 || row == 1
                        val bits = booleanArrayOf(left, mid, left)
                        for (col in 0 until 3) {
                            val on = bits[col]
                            drawCircle(
                                color = if (on) tint.copy(alpha = alpha) else dimColor,
                                radius = if (on) r else r * 0.70f,
                                center = Offset(ox + col * step, oy + row * step),
                            )
                        }
                    }
                }

                DrawerIconStyle.MatrixPill -> {
                    val corner = CornerRadius(size.minDimension * 0.24f)
                    drawRoundRect(
                        color = tint.copy(alpha = if (muted) 0.06f else 0.12f),
                        cornerRadius = corner,
                    )
                    drawRoundRect(
                        color = tint.copy(alpha = if (muted) 0.24f else 0.50f),
                        cornerRadius = corner,
                        style = Stroke(width = 1.dp.toPx()),
                    )
                    val bitmap = monoBitmap5x5(letter)
                    val step = size.minDimension / 7.8f
                    val ox = (size.width - 4f * step) / 2f
                    val oy = (size.height - 4f * step) / 2f
                    val dotR = step * 0.30f
                    for (row in 0 until 5) {
                        val rowMask = bitmap[row]
                        for (col in 0 until 5) {
                            if (((rowMask shr (4 - col)) and 1) == 1) {
                                drawCircle(
                                    color = tint.copy(alpha = alpha),
                                    radius = dotR,
                                    center = Offset(ox + col * step, oy + row * step),
                                )
                            }
                        }
                    }
                }

                DrawerIconStyle.LedBadge -> {
                    val center = Offset(size.width / 2f, size.height / 2f)
                    drawCircle(
                        color = tint.copy(alpha = if (muted) 0.45f else 0.88f),
                        radius = size.minDimension * 0.47f,
                        center = center,
                    )
                    val bitmap = monoBitmap5x5(letter)
                    val step = size.minDimension / 8.0f
                    val ox = (size.width - 4f * step) / 2f
                    val oy = (size.height - 4f * step) / 2f
                    val dotR = step * 0.28f
                    val ink = colors.canvas.copy(alpha = if (muted) 0.72f else 0.92f)
                    for (row in 0 until 5) {
                        val rowMask = bitmap[row]
                        for (col in 0 until 5) {
                            if (((rowMask shr (4 - col)) and 1) == 1) {
                                drawCircle(
                                    color = ink,
                                    radius = dotR,
                                    center = Offset(ox + col * step, oy + row * step),
                                )
                            }
                        }
                    }
                }

                DrawerIconStyle.HairlineGlass -> Unit
            }
        }
        if (style == DrawerIconStyle.MicroDotRing) {
            Text(
                text = letter.toString(),
                color = colors.text.copy(alpha = alpha),
                fontFamily = FontFamily.Monospace,
                fontSize = 9.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

private fun monoBitmap5x5(ch: Char): IntArray = when (ch) {
    'A', 'А' -> intArrayOf(0b01110, 0b10001, 0b11111, 0b10001, 0b10001)
    'B', 'В' -> intArrayOf(0b11110, 0b10001, 0b11110, 0b10001, 0b11110)
    'C', 'С' -> intArrayOf(0b01111, 0b10000, 0b10000, 0b10000, 0b01111)
    'D' -> intArrayOf(0b11110, 0b10001, 0b10001, 0b10001, 0b11110)
    'E', 'Е' -> intArrayOf(0b11111, 0b10000, 0b11110, 0b10000, 0b11111)
    'F' -> intArrayOf(0b11111, 0b10000, 0b11110, 0b10000, 0b10000)
    'G' -> intArrayOf(0b01111, 0b10000, 0b10111, 0b10001, 0b01110)
    'H', 'Н' -> intArrayOf(0b10001, 0b10001, 0b11111, 0b10001, 0b10001)
    'I' -> intArrayOf(0b01110, 0b00100, 0b00100, 0b00100, 0b01110)
    'J' -> intArrayOf(0b00111, 0b00010, 0b00010, 0b10010, 0b01100)
    'K', 'К' -> intArrayOf(0b10001, 0b10010, 0b11100, 0b10010, 0b10001)
    'L' -> intArrayOf(0b10000, 0b10000, 0b10000, 0b10000, 0b11111)
    'M', 'М' -> intArrayOf(0b10001, 0b11011, 0b10101, 0b10001, 0b10001)
    'N' -> intArrayOf(0b10001, 0b11001, 0b10101, 0b10011, 0b10001)
    'O', 'О', '0' -> intArrayOf(0b01110, 0b10001, 0b10001, 0b10001, 0b01110)
    'P', 'Р' -> intArrayOf(0b11110, 0b10001, 0b11110, 0b10000, 0b10000)
    'Q' -> intArrayOf(0b01110, 0b10001, 0b10101, 0b10010, 0b01101)
    'R' -> intArrayOf(0b11110, 0b10001, 0b11110, 0b10010, 0b10001)
    'S' -> intArrayOf(0b01111, 0b10000, 0b01110, 0b00001, 0b11110)
    'T', 'Т' -> intArrayOf(0b11111, 0b00100, 0b00100, 0b00100, 0b00100)
    'U' -> intArrayOf(0b10001, 0b10001, 0b10001, 0b10001, 0b01110)
    'V' -> intArrayOf(0b10001, 0b10001, 0b10001, 0b01010, 0b00100)
    'W' -> intArrayOf(0b10001, 0b10001, 0b10101, 0b11011, 0b10001)
    'X', 'Х' -> intArrayOf(0b10001, 0b01010, 0b00100, 0b01010, 0b10001)
    'Y' -> intArrayOf(0b10001, 0b01010, 0b00100, 0b00100, 0b00100)
    'Z' -> intArrayOf(0b11111, 0b00010, 0b00100, 0b01000, 0b11111)
    'П' -> intArrayOf(0b11111, 0b10001, 0b10001, 0b10001, 0b10001)
    'Д' -> intArrayOf(0b01110, 0b01010, 0b01010, 0b11111, 0b10001)
    'И' -> intArrayOf(0b10001, 0b10011, 0b10101, 0b11001, 0b10001)
    'Г' -> intArrayOf(0b11111, 0b10000, 0b10000, 0b10000, 0b10000)
    'Л' -> intArrayOf(0b01111, 0b01001, 0b01001, 0b10001, 0b10001)
    'Я' -> intArrayOf(0b01111, 0b10001, 0b01111, 0b01001, 0b10001)
    '1' -> intArrayOf(0b00100, 0b01100, 0b00100, 0b00100, 0b01110)
    '2' -> intArrayOf(0b11110, 0b00001, 0b01110, 0b10000, 0b11111)
    '3' -> intArrayOf(0b11110, 0b00001, 0b01110, 0b00001, 0b11110)
    '4' -> intArrayOf(0b10010, 0b10010, 0b11111, 0b00010, 0b00010)
    '5' -> intArrayOf(0b11111, 0b10000, 0b11110, 0b00001, 0b11110)
    '6' -> intArrayOf(0b01111, 0b10000, 0b11110, 0b10001, 0b01110)
    '7' -> intArrayOf(0b11111, 0b00010, 0b00100, 0b01000, 0b01000)
    '8' -> intArrayOf(0b01110, 0b10001, 0b01110, 0b10001, 0b01110)
    '9' -> intArrayOf(0b01110, 0b10001, 0b01111, 0b00001, 0b11110)
    else -> intArrayOf(0b01110, 0b10001, 0b10101, 0b10001, 0b01110)
}
