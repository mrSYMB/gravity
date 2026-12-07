package ai.opencode.feature.session.header

import ai.opencode.core.motion.Motion
import ai.opencode.core.motion.rememberReduceMotion
import ai.opencode.core.ui.OpenCodeTextStyles
import ai.opencode.core.ui.OpenCodeTheme
import ai.opencode.feature.session.R
import ai.opencode.server.mgy.MgyQuota
import ai.opencode.server.mgy.MgyQuotaWindow
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * The account's two quota windows beside the context gauge: the ring is the percentage left, and
 * the label inside names the window. Tapping one explains the exact figure and reset.
 */
@Composable
fun QuotaGauges(quota: MgyQuota, modifier: Modifier = Modifier) {
    val provider = quota.gemini ?: quota.claude ?: return
    val colors = OpenCodeTheme.colors
    Row(
        modifier,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        provider.fiveHour?.let { window ->
            val percent = window.remainingPercent.coerceIn(0.0, 100.0).roundToInt()
            QuotaGauge(
                label = stringResource(R.string.session_quota_five_hour),
                window = window,
                description = stringResource(R.string.session_quota_five_hour_description, percent),
            )
        }
        provider.weekly?.let { window ->
            val percent = window.remainingPercent.coerceIn(0.0, 100.0).roundToInt()
            QuotaGauge(
                label = stringResource(R.string.session_quota_weekly),
                window = window,
                description = stringResource(R.string.session_quota_weekly_description, percent),
            )
        }
    }
}

private const val QUOTA_DOT_COUNT = 12

@Composable
private fun QuotaGauge(label: String, window: MgyQuotaWindow, description: String) {
    var menuOpen by remember { mutableStateOf(false) }
    val colors = OpenCodeTheme.colors
    val reduceMotion = rememberReduceMotion()
    val remaining = window.remainingPercent.coerceIn(0.0, 100.0)
    val animated by animateFloatAsState(
        targetValue = (remaining / 100.0).toFloat(),
        animationSpec = Motion.layout.animation(reduceMotion = reduceMotion),
        label = "quotaGauge",
    )
    val tint = when {
        remaining < 5.0 -> colors.destructive
        remaining < 20.0 -> if (colors.isDark) Color(1f, 0.6235f, 0.0392f) else Color(1f, 0.5843f, 0f)
        else -> colors.text
    }
    Box(
        Modifier
            .size(36.dp)
            .clip(CircleShape)
            .clickable { menuOpen = true }
            .semantics(mergeDescendants = true) { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.matchParentSize()) {
            val ringRadius = size.minDimension / 2f - 2.4.dp.toPx()
            val dotRadius = 1.55.dp.toPx()
            val cx = size.width / 2f
            val cy = size.height / 2f
            val lit = animated * QUOTA_DOT_COUNT
            val dimColor = colors.text.copy(alpha = 0.16f)
            for (i in 0 until QUOTA_DOT_COUNT) {
                val angle = (-Math.PI / 2.0) + (2.0 * Math.PI * i / QUOTA_DOT_COUNT)
                val dotCenter = Offset(
                    x = cx + (ringRadius * cos(angle)).toFloat(),
                    y = cy + (ringRadius * sin(angle)).toFloat(),
                )
                val fill = (lit - i).coerceIn(0f, 1f)
                drawCircle(color = dimColor, radius = dotRadius, center = dotCenter)
                if (fill > 0f) {
                    drawCircle(
                        color = tint.copy(alpha = 0.94f * fill),
                        radius = dotRadius,
                        center = dotCenter,
                    )
                }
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
        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
            DropdownMenuItem(
                text = {
                    Column {
                        Text(stringResource(R.string.session_quota_window, label), style = OpenCodeTextStyles.subheadline, color = colors.text)
                        Text(
                            stringResource(R.string.session_quota_remaining, remaining.roundToInt()),
                            style = OpenCodeTextStyles.footnote,
                            color = colors.secondaryText,
                        )
                        window.resetFriendly?.takeIf { it.isNotBlank() }?.let { reset ->
                            Text(
                                stringResource(R.string.session_quota_reset, reset),
                                style = OpenCodeTextStyles.footnote,
                                color = colors.secondaryText,
                            )
                        }
                    }
                },
                onClick = { menuOpen = false },
            )
        }
    }
}
