package ai.opencode.core.ui

import ai.opencode.core.sharing.SharedKeys
import ai.opencode.core.sharing.shared
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.cos
import kotlin.math.sin

enum class QuotaGaugeStyle(val id: String, val label: String, val isPill: Boolean = false) {
    Dots24("dots24", "24-Dot Dense"),
    Dots18("dots18", "18-Dot Balanced"),
    Ticks24("ticks24", "24-Tick Dial"),
    Pill("pill", "Dot-Matrix Pill", isPill = true),
    Classic("classic", "Classic Ring"),
    ;

    companion object {
        fun fromId(id: String): QuotaGaugeStyle = entries.firstOrNull { it.id == id } ?: Dots24
    }
}

private val QuotaPillShape = RoundedCornerShape(999.dp)

private fun quotaLedColor(
    u: Float,
    useSpectrum: Boolean,
    fallbackTint: Color,
    palette: GravityLedPalette,
    isDark: Boolean,
): Color = if (useSpectrum) palette.spectrum(u, isDark) else fallbackTint

private fun DrawScope.drawQuotaLedDot(
    center: Offset,
    radius: Float,
    color: Color,
    brightness: Float,
) {
    val b = brightness.coerceIn(0f, 1f)
    if (b <= 0.01f) return
    drawCircle(color = color.copy(alpha = 0.22f * b), radius = radius * 1.9f, center = center)
    drawCircle(color = color.copy(alpha = 0.96f * b), radius = radius, center = center)
}

/** Renders one quota indicator in the selected [QuotaGaugeStyle] (`progress` in 0f..1f). */
@Composable
fun QuotaGaugeVisual(
    style: QuotaGaugeStyle,
    label: String,
    progress: Float,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    val clamped = progress.coerceIn(0f, 1f)
    val colors = OpenCodeTheme.colors
    val ledPaletteId by remember { shared(SharedKeys.ledPalette).flow }.collectAsState()
    val palette = remember(ledPaletteId) { GravityLedPalette.fromId(ledPaletteId) }
    val useSpectrum = (tint == colors.text || tint == colors.accent || tint == colors.selection)
    if (style.isPill) {
        Row(
            modifier = modifier
                .defaultMinSize(minHeight = 28.dp)
                .clip(QuotaPillShape)
                .background(colors.groupedCard)
                .border(1.dp, colors.border, QuotaPillShape)
                .padding(horizontal = 10.dp, vertical = 5.dp),
            horizontalArrangement = Arrangement.spacedBy(7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                color = colors.text,
                style = OpenCodeTextStyles.caption2.copy(
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.5.sp,
                    lineHeight = 10.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFeatureSettings = "tnum",
                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                ),
            )
            Canvas(Modifier.size(width = 30.dp, height = 11.dp)) {
                val cols = 7
                val rows = 3
                val total = cols * rows
                val dotRadius = 1.25.dp.toPx()
                val glowPad = dotRadius * 1.3f
                val stepX = (size.width - glowPad * 2f) / (cols - 1)
                val stepY = (size.height - glowPad * 2f) / (rows - 1)
                val lit = clamped * total
                val dimColor = colors.text.copy(alpha = 0.14f)
                for (col in 0 until cols) {
                    val colColor = quotaLedColor(col / (cols - 1f), useSpectrum, tint, palette, colors.isDark)
                    for (row in 0 until rows) {
                        val idx = col * rows + row
                        val center = Offset(
                            x = glowPad + col * stepX,
                            y = glowPad + row * stepY,
                        )
                        drawCircle(color = dimColor, radius = dotRadius * 0.85f, center = center)
                        val fill = (lit - idx).coerceIn(0f, 1f)
                        if (fill > 0f) {
                            drawQuotaLedDot(center, dotRadius, colColor, fill)
                        }
                    }
                }
            }
        }
        return
    }

    Box(modifier.size(36.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            val dimColor = colors.text.copy(alpha = 0.14f)
            when (style) {
                QuotaGaugeStyle.Dots24 -> drawDotRing(clamped, 24, 1.02.dp.toPx(), 2.4.dp.toPx(), dimColor, tint, useSpectrum, palette, colors.isDark)
                QuotaGaugeStyle.Dots18 -> drawDotRing(clamped, 18, 1.24.dp.toPx(), 2.5.dp.toPx(), dimColor, tint, useSpectrum, palette, colors.isDark)
                QuotaGaugeStyle.Ticks24 -> {
                    val count = 24
                    val cx = size.width / 2f
                    val cy = size.height / 2f
                    val rInner = size.minDimension / 2f - 4.4.dp.toPx()
                    val rOuter = size.minDimension / 2f - 1.6.dp.toPx()
                    val strokeW = 1.25.dp.toPx()
                    val lit = clamped * count
                    for (i in 0 until count) {
                        val angle = (-Math.PI / 2.0) + (2.0 * Math.PI * i / count)
                        val cosA = cos(angle).toFloat()
                        val sinA = sin(angle).toFloat()
                        val start = Offset(cx + rInner * cosA, cy + rInner * sinA)
                        val end = Offset(cx + rOuter * cosA, cy + rOuter * sinA)
                        drawLine(color = dimColor, start = start, end = end, strokeWidth = strokeW, cap = StrokeCap.Round)
                        val fill = (lit - i).coerceIn(0f, 1f)
                        if (fill > 0f) {
                            val tickColor = quotaLedColor(i / (count - 1f), useSpectrum, tint, palette, colors.isDark)
                            drawLine(color = tickColor.copy(alpha = 0.24f * fill), start = start, end = end, strokeWidth = strokeW * 2.2f, cap = StrokeCap.Round)
                            drawLine(color = tickColor.copy(alpha = 0.96f * fill), start = start, end = end, strokeWidth = strokeW, cap = StrokeCap.Round)
                        }
                    }
                }
                QuotaGaugeStyle.Classic -> {
                    val stroke = 2.2.dp.toPx()
                    val inset = stroke / 2f
                    val diameter = size.minDimension - stroke
                    val arcTint = quotaLedColor(0.85f, useSpectrum, tint, palette, colors.isDark)
                    drawCircle(color = dimColor, radius = diameter / 2f, style = Stroke(stroke))
                    drawArc(
                        color = arcTint,
                        startAngle = -90f,
                        sweepAngle = 360f * clamped,
                        useCenter = false,
                        topLeft = Offset(inset, inset),
                        size = Size(diameter, diameter),
                        style = Stroke(stroke, cap = StrokeCap.Round),
                    )
                    if (clamped > 0.01f) {
                        val tipAngle = (-Math.PI / 2.0) + (2.0 * Math.PI * clamped)
                        val r = diameter / 2f
                        val tip = Offset(
                            x = size.width / 2f + (r * cos(tipAngle)).toFloat(),
                            y = size.height / 2f + (r * sin(tipAngle)).toFloat(),
                        )
                        drawQuotaLedDot(tip, 1.8.dp.toPx(), arcTint, 1f)
                    }
                }
                QuotaGaugeStyle.Pill -> Unit
            }
        }
        Text(
            text = label,
            color = colors.text,
            style = OpenCodeTextStyles.caption2.copy(
                fontFamily = FontFamily.Monospace,
                fontSize = 9.5.sp,
                lineHeight = 9.5.sp,
                fontWeight = FontWeight.SemiBold,
                fontFeatureSettings = "tnum",
                platformStyle = PlatformTextStyle(includeFontPadding = false),
            ),
        )
    }
}

private fun DrawScope.drawDotRing(
    progress: Float,
    count: Int,
    dotRadius: Float,
    insetPx: Float,
    dimColor: Color,
    tint: Color,
    useSpectrum: Boolean,
    palette: GravityLedPalette,
    isDark: Boolean,
) {
    val ringRadius = size.minDimension / 2f - insetPx
    val cx = size.width / 2f
    val cy = size.height / 2f
    val lit = progress * count
    for (i in 0 until count) {
        val angle = (-Math.PI / 2.0) + (2.0 * Math.PI * i / count)
        val dotCenter = Offset(
            x = cx + (ringRadius * cos(angle)).toFloat(),
            y = cy + (ringRadius * sin(angle)).toFloat(),
        )
        drawCircle(color = dimColor, radius = dotRadius * 0.85f, center = dotCenter)
        val fill = (lit - i).coerceIn(0f, 1f)
        if (fill > 0f) {
            val dotColor = quotaLedColor(i / (count - 1f), useSpectrum, tint, palette, isDark)
            drawQuotaLedDot(dotCenter, dotRadius, dotColor, fill)
        }
    }
}
