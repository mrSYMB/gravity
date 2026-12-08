package ai.opencode.core.ui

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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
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
    if (style.isPill) {
        Row(
            modifier = modifier
                .defaultMinSize(minHeight = 26.dp)
                .clip(QuotaPillShape)
                .background(colors.text.copy(alpha = 0.06f))
                .border(1.dp, colors.text.copy(alpha = 0.10f), QuotaPillShape)
                .padding(horizontal = 7.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                color = colors.text,
                style = OpenCodeTextStyles.caption2.copy(
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                    lineHeight = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFeatureSettings = "tnum",
                ),
            )
            Canvas(Modifier.size(width = 27.dp, height = 8.dp)) {
                val cols = 6
                val rows = 2
                val total = cols * rows
                val dotRadius = 1.4.dp.toPx()
                val stepX = (size.width - dotRadius * 2f) / (cols - 1)
                val stepY = size.height - dotRadius * 2f
                val lit = clamped * total
                val dimColor = colors.text.copy(alpha = 0.16f)
                for (col in 0 until cols) {
                    for (row in 0 until rows) {
                        val idx = col * rows + row
                        val center = Offset(
                            x = dotRadius + col * stepX,
                            y = dotRadius + row * stepY,
                        )
                        drawCircle(color = dimColor, radius = dotRadius, center = center)
                        val fill = (lit - idx).coerceIn(0f, 1f)
                        if (fill > 0f) {
                            drawCircle(color = tint.copy(alpha = 0.94f * fill), radius = dotRadius, center = center)
                        }
                    }
                }
            }
        }
        return
    }

    Box(modifier.size(36.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            val dimColor = colors.text.copy(alpha = 0.16f)
            when (style) {
                QuotaGaugeStyle.Dots24 -> drawDotRing(clamped, 24, 1.02.dp.toPx(), 2.2.dp.toPx(), dimColor, tint)
                QuotaGaugeStyle.Dots18 -> drawDotRing(clamped, 18, 1.24.dp.toPx(), 2.3.dp.toPx(), dimColor, tint)
                QuotaGaugeStyle.Ticks24 -> {
                    val count = 24
                    val cx = size.width / 2f
                    val cy = size.height / 2f
                    val rInner = size.minDimension / 2f - 4.2.dp.toPx()
                    val rOuter = size.minDimension / 2f - 1.5.dp.toPx()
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
                            drawLine(color = tint.copy(alpha = 0.94f * fill), start = start, end = end, strokeWidth = strokeW, cap = StrokeCap.Round)
                        }
                    }
                }
                QuotaGaugeStyle.Classic -> {
                    val stroke = 2.2.dp.toPx()
                    val inset = stroke / 2f
                    val diameter = size.minDimension - stroke
                    drawCircle(color = dimColor, radius = diameter / 2f, style = Stroke(stroke))
                    drawArc(
                        color = tint,
                        startAngle = -90f,
                        sweepAngle = 360f * clamped,
                        useCenter = false,
                        topLeft = Offset(inset, inset),
                        size = Size(diameter, diameter),
                        style = Stroke(stroke, cap = StrokeCap.Round),
                    )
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
                lineHeight = 10.sp,
                fontWeight = FontWeight.SemiBold,
                fontFeatureSettings = "tnum",
            ),
        )
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawDotRing(
    progress: Float,
    count: Int,
    dotRadius: Float,
    insetPx: Float,
    dimColor: Color,
    tint: Color,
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
        drawCircle(color = dimColor, radius = dotRadius, center = dotCenter)
        val fill = (lit - i).coerceIn(0f, 1f)
        if (fill > 0f) {
            drawCircle(color = tint.copy(alpha = 0.94f * fill), radius = dotRadius, center = dotCenter)
        }
    }
}
