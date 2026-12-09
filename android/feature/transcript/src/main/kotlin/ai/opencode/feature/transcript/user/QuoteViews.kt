package ai.opencode.feature.transcript.user

import ai.opencode.core.R as CoreR
import ai.opencode.core.sharing.SharedKeys
import ai.opencode.core.sharing.shared
import ai.opencode.core.ui.ChatBubbleStyle
import ai.opencode.core.ui.OpenCodeAlertDialog
import ai.opencode.core.ui.OpenCodeIcon
import ai.opencode.core.ui.OpenCodeTextStyles
import ai.opencode.core.ui.OpenCodeTheme
import ai.opencode.core.ui.SFSymbol
import ai.opencode.feature.media.TranscriptMetrics
import ai.opencode.feature.transcript.R
import ai.opencode.server.model.OpenCodeQuote
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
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
internal fun TranscriptQuoteCards(
    quotes: List<OpenCodeQuote>,
    trailingCorners: UserSurfaceCorners,
    modifier: Modifier = Modifier,
    standalone: Boolean = true,
    isPending: Boolean = false,
    onCopy: (String) -> Unit = {},
    onRevertToHere: (() -> Unit)? = null,
) {
    var opened by remember { mutableStateOf<OpenCodeQuote?>(null) }
    var menu by remember { mutableStateOf(false) }
    opened?.let { QuoteDialog(it, onDismiss = { opened = null }) }
    val colors = OpenCodeTheme.colors
    val chatBubbleStyleId by remember { shared(SharedKeys.chatBubbleStyle).flow }.collectAsState()
    val bubbleStyle = remember(chatBubbleStyleId) { ChatBubbleStyle.fromId(chatBubbleStyleId) }
    val dotColor = colors.text.copy(alpha = 0.05f)
    val copyText = remember(quotes) {
        quotes.joinToString("\n\n") { quote ->
            val comment = quote.comment?.replace(Regex("""^@\[Quote\]\s*"""), "")?.trim().orEmpty()
            if (comment.isNotEmpty()) "${quote.text.trim()}\n$comment" else quote.text.trim()
        }
    }
    val hasMenu = !isPending && (copyText.isNotEmpty() || onRevertToHere != null)

    @Composable
    fun QuoteCardsStack(innerModifier: Modifier = Modifier) {
        Column(
            modifier = innerModifier,
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            for ((index, quote) in quotes.withIndex()) {
                val cardShape = if (standalone) {
                    RoundedCornerShape(12.dp)
                } else {
                    (if (index == quotes.lastIndex) trailingCorners else UserSurfaceCorners.round).shape(12.dp)
                }
                val cleanedComment = quote.comment?.replace(Regex("""^@\[Quote\]\s*"""), "")?.trim().orEmpty()
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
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
                        }
                        .combinedClickable(
                            onClick = { opened = quote },
                            onLongClick = if (hasMenu) ({ menu = true }) else null,
                        )
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = String.format(Locale.US, "BRICK %02d", index + 1),
                            style = OpenCodeTextStyles.caption2.copy(
                                fontFamily = FontFamily.Monospace,
                                fontFeatureSettings = "tnum",
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 0.7.sp,
                            ),
                            color = colors.text,
                        )
                        Text(
                            text = "· QUOTE",
                            style = OpenCodeTextStyles.caption2.copy(
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Medium,
                            ),
                            color = colors.secondaryText,
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            Modifier
                                .width(2.dp)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(1.dp))
                                .background(colors.border),
                        )
                        Text(
                            text = quote.text.trim(),
                            style = OpenCodeTextStyles.footnote,
                            color = colors.secondaryText,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (cleanedComment.isNotEmpty()) {
                        Box(Modifier.fillMaxWidth().height(1.dp).background(colors.text.copy(alpha = 0.12f)))
                        val textStyle = if (bubbleStyle == ChatBubbleStyle.TerminalMono) {
                            UserBubbleTextStyle.copy(fontFamily = FontFamily.Monospace, fontSize = 13.5.sp, lineHeight = 19.sp)
                        } else {
                            UserBubbleTextStyle.copy(fontSize = 14.sp, lineHeight = 20.sp)
                        }
                        Text(
                            text = cleanedComment,
                            style = textStyle,
                            color = colors.text,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }

    Box(modifier = modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
        Box {
            if (standalone) {
                val outerShape = RoundedCornerShape(topStart = 20.dp, topEnd = 8.dp, bottomEnd = 20.dp, bottomStart = 20.dp)
                val fillColor = when (bubbleStyle) {
                    ChatBubbleStyle.Classic -> colors.userBubble
                    ChatBubbleStyle.OledHairline -> colors.userBubble.copy(alpha = 0.25f)
                    ChatBubbleStyle.TerminalMono -> colors.userBubble.copy(alpha = 0.72f)
                }
                val borderColor = when (bubbleStyle) {
                    ChatBubbleStyle.Classic -> Color.Transparent
                    ChatBubbleStyle.OledHairline -> colors.text.copy(alpha = 0.22f)
                    ChatBubbleStyle.TerminalMono -> colors.border
                }
                Row(
                    modifier = Modifier
                        .widthIn(min = 160.dp, max = 312.dp)
                        .clip(outerShape)
                        .background(fillColor)
                        .then(if (borderColor != Color.Transparent) Modifier.border(1.dp, borderColor, outerShape) else Modifier)
                        .then(if (hasMenu) Modifier.combinedClickable(onClick = {}, onLongClick = { menu = true }) else Modifier)
                        .padding(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (bubbleStyle == ChatBubbleStyle.TerminalMono) {
                        Box(
                            modifier = Modifier
                                .width(2.5.dp)
                                .height(28.dp)
                                .clip(CircleShape)
                                .background(colors.text.copy(alpha = 0.45f)),
                        )
                    }
                    QuoteCardsStack(Modifier.weight(1f, fill = false))
                }
            } else {
                QuoteCardsStack(Modifier.widthIn(min = 160.dp, max = 312.dp))
            }
            if (hasMenu) {
                UserMessageMenu(menu, { menu = false }) {
                    val dismiss = { menu = false }
                    if (copyText.isNotEmpty()) {
                        UserMenuItem(stringResource(CoreR.string.common_copy), "square.on.square", dismiss) { onCopy(copyText) }
                    }
                    if (onRevertToHere != null) {
                        UserMenuItem(stringResource(R.string.transcript_message_revert_to_here), "arrow.uturn.backward", dismiss, onClick = onRevertToHere)
                    }
                }
            }
        }
    }
}
