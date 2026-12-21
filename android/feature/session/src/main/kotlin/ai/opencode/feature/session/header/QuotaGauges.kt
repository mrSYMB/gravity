package ai.opencode.feature.session.header

import ai.opencode.core.motion.Motion
import ai.opencode.core.motion.rememberReduceMotion
import ai.opencode.core.sharing.SharedKeys
import ai.opencode.core.sharing.shared
import ai.opencode.core.ui.OpenCodeTextStyles
import ai.opencode.core.ui.OpenCodeTheme
import ai.opencode.core.ui.QuotaGaugeStyle
import ai.opencode.core.ui.QuotaGaugeVisual
import ai.opencode.feature.session.R
import ai.opencode.server.mgy.MgyQuota
import ai.opencode.server.mgy.MgyQuotaWindow
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

private val QuotaPillClip = RoundedCornerShape(999.dp)

/**
 * The account's two quota windows beside the context gauge: the indicator shows the percentage left,
 * and the label names the window. Tapping one explains the exact figure and reset.
 */
@Composable
fun QuotaGauges(quota: MgyQuota, modifier: Modifier = Modifier) {
    val provider = quota.gemini ?: quota.claude ?: return
    val styleId by remember { shared(SharedKeys.quotaGaugeStyle).flow }.collectAsState()
    val style = remember(styleId) { QuotaGaugeStyle.fromId(styleId) }
    Row(
        modifier,
        horizontalArrangement = Arrangement.spacedBy(if (style.isPill) 4.dp else 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        provider.fiveHour?.let { window ->
            val percent = window.remainingPercent.coerceIn(0.0, 100.0).roundToInt()
            QuotaGauge(
                style = style,
                label = stringResource(R.string.session_quota_five_hour),
                window = window,
                description = stringResource(R.string.session_quota_five_hour_description, percent),
            )
        }
        provider.weekly?.let { window ->
            val percent = window.remainingPercent.coerceIn(0.0, 100.0).roundToInt()
            QuotaGauge(
                style = style,
                label = stringResource(R.string.session_quota_weekly),
                window = window,
                description = stringResource(R.string.session_quota_weekly_description, percent),
            )
        }
    }
}

@Composable
private fun QuotaGauge(style: QuotaGaugeStyle, label: String, window: MgyQuotaWindow, description: String) {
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
            .clip(if (style.isPill) QuotaPillClip else CircleShape)
            .clickable { menuOpen = true }
            .semantics(mergeDescendants = true) { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        QuotaGaugeVisual(
            style = style,
            label = label,
            progress = animated,
            tint = tint,
        )
        DropdownMenu(
            expanded = menuOpen,
            onDismissRequest = { menuOpen = false },
            shape = RoundedCornerShape(12.dp),
            containerColor = colors.canvas,
            shadowElevation = 8.dp,
            border = BorderStroke(1.dp, colors.border),
        ) {
            DropdownMenuItem(
                text = {
                    Column {
                        Text(stringResource(R.string.session_quota_window, label), style = OpenCodeTextStyles.subheadline, color = colors.text)
                        Text(
                            stringResource(R.string.session_quota_remaining, remaining.roundToInt()),
                            style = OpenCodeTextStyles.footnote,
                            color = colors.secondaryText,
                        )
                        val sanitizedReset = when (val raw = window.resetFriendly?.trim().orEmpty()) {
                            "已就绪", "就绪" -> "Ready"
                            "未知" -> "Unknown"
                            else -> raw
                        }
                        if (sanitizedReset.isNotEmpty()) {
                            Text(
                                stringResource(R.string.session_quota_reset, sanitizedReset),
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
