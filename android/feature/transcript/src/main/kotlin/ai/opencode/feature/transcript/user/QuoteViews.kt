package ai.opencode.feature.transcript.user

import ai.opencode.core.R as CoreR
import ai.opencode.core.sharing.SharedKeys
import ai.opencode.core.sharing.shared
import ai.opencode.core.ui.GravityLedPalette
import ai.opencode.core.ui.OpenCodeAlertDialog
import ai.opencode.core.ui.OpenCodeIcon
import ai.opencode.core.ui.OpenCodeTextStyles
import ai.opencode.core.ui.OpenCodeTheme
import ai.opencode.core.ui.SFSymbol
import ai.opencode.feature.media.TranscriptMetrics
import ai.opencode.feature.transcript.R
import ai.opencode.core.ui.drawerPanHorizontalScroller
import ai.opencode.server.model.OpenCodeQuote
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import java.util.Locale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

fun quoteLine(text: String): String {
    val parts = ArrayList<String>()
    for (line in text.lines()) {
        val trimmed = line.trim()
        if (trimmed.isEmpty() || trimmed.startsWith("```")) continue
        parts.add(trimmed)
    }
    return parts.joinToString(" ")
}

private val QuoteCardStyle = OpenCodeTextStyles.caption1
private val QuoteCardPadding = 8.dp
private val QuoteCardStart = 10.dp
private val QuoteCardGap = 6.dp
private val QuoteCardDetailHeight = 16.dp
private val QuoteCardWidth = 168.dp

/** The card's height at the current font size: two lines and the padding around them. */
@Composable
fun quoteCardHeight(): Dp {
    val line = with(LocalDensity.current) { QuoteCardStyle.lineHeight.toDp() }
    return QuoteCardPadding * 2 + line + QuoteCardGap + maxOf(line, QuoteCardDetailHeight)
}

/**
 * A quote card: the quoted text on the first line, then the comment (when there is one), or
 * “Add Comment” when the composer offers it. The comment lives in the card, as desktop shows it.
 */
@Composable
fun QuoteCard(
    text: String,
    comment: String?,
    offersComment: Boolean,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
    titleEndPadding: Dp = QuoteCardStart,
) {
    val colors = OpenCodeTheme.colors
    val line = quoteLine(text)
    val spoken = line.trimEnd { it in ",;:." }
    val commentText = comment?.trim()?.takeIf { it.isNotEmpty() }
    val description = if (commentText != null) {
        stringResource(R.string.transcript_quote_comment_description, spoken, commentText)
    } else {
        stringResource(R.string.transcript_quote_description, spoken)
    }
    val openLabel = when {
        !offersComment -> stringResource(R.string.transcript_quote_show)
        commentText != null -> stringResource(R.string.transcript_quote_edit_comment)
        else -> stringResource(R.string.transcript_quote_add_comment)
    }
    val density = LocalDensity.current
    val iconSize = with(density) { 12.sp.toDp() }
    // Larger text widens the card a little so its second line still reads.
    val width = QuoteCardWidth * density.fontScale.coerceIn(1f, 1.5f)
    Column(
        modifier
            .width(width)
            .clickable(onClickLabel = openLabel, onClick = onOpen)
            .clearAndSetSemantics {
                contentDescription = description
                role = Role.Button
                onClick(openLabel) { onOpen(); true }
            }
            .padding(start = QuoteCardStart, top = QuoteCardPadding, bottom = QuoteCardPadding),
        verticalArrangement = Arrangement.spacedBy(QuoteCardGap),
    ) {
        Text(
            line,
            style = QuoteCardStyle.copy(fontWeight = FontWeight.Medium),
            color = colors.text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(end = titleEndPadding),
        )
        if (commentText != null) {
            Row(
                Modifier.heightIn(min = QuoteCardDetailHeight).padding(end = QuoteCardStart),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OpenCodeIcon(SFSymbol.BubbleLeft, contentDescription = null, size = iconSize, tint = colors.secondaryText)
                Text(commentText, style = QuoteCardStyle, color = colors.secondaryText, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        } else if (offersComment) {
            Row(
                Modifier.heightIn(min = QuoteCardDetailHeight).padding(end = QuoteCardStart),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OpenCodeIcon(SFSymbol.BubbleLeft, contentDescription = null, size = iconSize, tint = colors.secondaryText)
                Text(stringResource(R.string.transcript_quote_add_comment), style = QuoteCardStyle, color = colors.secondaryText, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
fun QuotePreview(text: String, modifier: Modifier = Modifier, maxLines: Int = Int.MAX_VALUE) {
    val colors = OpenCodeTheme.colors
    Row(modifier.height(IntrinsicSize.Min)) {
        Box(
            Modifier
                .width(2.dp)
                .fillMaxHeight()
                .clip(RoundedCornerShape(1.dp))
                .background(colors.border),
        )
        Text(
            text.trim(),
            style = OpenCodeTextStyles.subheadline,
            color = colors.secondaryText,
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(start = 12.dp),
        )
    }
}

@Composable
private fun QuoteDialog(quote: OpenCodeQuote, onDismiss: () -> Unit) {
    OpenCodeAlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(CoreR.string.common_done)) } },
        title = { Text(stringResource(R.string.transcript_quote)) },
        text = {
            SelectionContainer {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    QuotePreview(quote.text, Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState()))
                    quote.comment?.let { Text(it, style = OpenCodeTextStyles.body, color = OpenCodeTheme.colors.text) }
                }
            }
        },
    )
}

@Composable
internal fun TranscriptQuoteCards(quotes: List<OpenCodeQuote>, trailingCorners: UserSurfaceCorners, modifier: Modifier = Modifier) {
    var opened by remember { mutableStateOf<OpenCodeQuote?>(null) }
    opened?.let { QuoteDialog(it, onDismiss = { opened = null }) }
    val colors = OpenCodeTheme.colors
    val ledPaletteId by remember { shared(SharedKeys.ledPalette).flow }.collectAsState()
    val ledPalette = remember(ledPaletteId) { GravityLedPalette.fromId(ledPaletteId) }
    val ledAccent = remember(ledPalette, colors.isDark) { ledPalette.accent(colors.isDark) }
    val dotColor = colors.text.copy(alpha = 0.065f)
    val badgeShape = RoundedCornerShape(4.dp)

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(TranscriptMetrics.clustered),
    ) {
        for ((index, quote) in quotes.withIndex()) {
            val corners = if (index == quotes.lastIndex) trailingCorners else UserSurfaceCorners.round
            val cardShape = corners.shape(12.dp)
            val cleanedComment = quote.comment?.replace(Regex("""^@\[Quote\]\s*"""), "")?.trim().orEmpty()
            Column(
                modifier = Modifier
                    .widthIn(min = 160.dp, max = 312.dp)
                    .clip(cardShape)
                    .background(colors.canvas.copy(alpha = 0.42f))
                    .border(1.dp, colors.border.copy(alpha = 0.72f), cardShape)
                    .drawBehind {
                        val step = 8.dp.toPx()
                        val dotRadius = 0.75.dp.toPx()
                        var y = step / 2f
                        while (y < size.height) {
                            var x = step / 2f
                            while (x < size.width) {
                                drawCircle(color = dotColor, radius = dotRadius, center = Offset(x, y))
                                x += step
                            }
                            y += step
                        }
                        val barX = 10.dp.toPx()
                        val barInsetY = 8.dp.toPx()
                        val barWidth = 3.dp.toPx()
                        val barHeight = (size.height - barInsetY * 2f).coerceAtLeast(8.dp.toPx())
                        drawRoundRect(
                            color = ledAccent,
                            topLeft = Offset(barX, barInsetY),
                            size = Size(barWidth, barHeight),
                            cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f),
                        )
                    }
                    .clickable { opened = quote }
                    .padding(start = 20.dp, end = 10.dp, top = 8.dp, bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = if (quotes.size > 1) String.format(Locale.US, "QUOTE %02d", index + 1) else "QUOTE",
                        style = OpenCodeTextStyles.caption2.copy(
                            fontFamily = FontFamily.Monospace,
                            fontFeatureSettings = "tnum",
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.7.sp,
                        ),
                        color = colors.secondaryText,
                    )
                    Text(
                        text = "QUOTE",
                        style = OpenCodeTextStyles.caption2.copy(
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = ledAccent,
                        modifier = Modifier
                            .clip(badgeShape)
                            .background(ledAccent.copy(alpha = 0.14f))
                            .border(0.75.dp, ledAccent.copy(alpha = 0.42f), badgeShape)
                            .padding(horizontal = 5.dp, vertical = 1.dp),
                    )
                }
                Text(
                    text = quote.text,
                    style = OpenCodeTextStyles.footnote,
                    color = colors.secondaryText,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (cleanedComment.isNotEmpty()) {
                    Box(Modifier.fillMaxWidth().height(1.dp).background(colors.text.copy(alpha = 0.12f)))
                    Text(
                        text = cleanedComment,
                        style = UserBubbleTextStyle.copy(fontSize = 14.sp, lineHeight = 20.sp),
                        color = colors.text,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
