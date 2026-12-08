package ai.opencode.feature.transcript.user

import ai.opencode.core.sharing.SharedKeys
import ai.opencode.core.sharing.shared
import ai.opencode.core.ui.ChatBubbleStyle
import ai.opencode.core.ui.GravityLedPalette
import ai.opencode.core.ui.OpenCodeIcon
import ai.opencode.core.ui.OpenCodeTextStyles
import ai.opencode.core.ui.OpenCodeTheme
import ai.opencode.core.ui.SFSymbol
import ai.opencode.core.ui.drawerPanHorizontalScroller
import ai.opencode.feature.media.TranscriptImagePreview
import ai.opencode.feature.media.TranscriptMetrics
import ai.opencode.server.model.OpenCodeImageAttachment
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

internal data class ParsedTranscriptBrick(
    val number: Int,
    val imageIndices: List<Int>,
    val fileLabels: List<String>,
    val body: String,
)

internal data class ParsedBrickMessage(
    val bricks: List<ParsedTranscriptBrick>,
    val trailingText: String,
)

private val BRICK_HEADER_REGEX = Regex("""(?m)^\[Brick\s+(\d+)(?:\s+[—-]\s+(.+?))?\][ \t]*""")
private val BRICK_IMAGE_REGEX = Regex("""Image\s+#(\d+)(?:\s*\([^)]*\))?""")
private val BRICK_FILE_REGEX = Regex("""File\s+#\d+(?:\s*\(([^)]+)\))?""")
private val BLANK_LINE_REGEX = Regex("""\r?\n\r?\n""")

internal fun parseTranscriptBricks(text: String): ParsedBrickMessage? {
    if (!text.contains("[Brick ")) return null
    val matches = BRICK_HEADER_REGEX.findAll(text).toList()
    if (matches.isEmpty()) return null

    val bricks = ArrayList<ParsedTranscriptBrick>(matches.size)
    var trailingText = ""

    for (i in matches.indices) {
        val m = matches[i]
        val number = m.groupValues[1].toIntOrNull() ?: (i + 1)
        val meta = m.groupValues[2]
        val imageIndices = BRICK_IMAGE_REGEX.findAll(meta)
            .mapNotNull { it.groupValues[1].toIntOrNull()?.minus(1)?.takeIf { idx -> idx >= 0 } }
            .distinct()
            .toList()
        val fileLabels = BRICK_FILE_REGEX.findAll(meta)
            .map { it.groupValues[1].trim().ifEmpty { "File" } }
            .toList()

        val contentStart = m.range.last + 1
        val contentEnd = if (i + 1 < matches.size) matches[i + 1].range.first else text.length
        val rawSlice = if (contentStart <= contentEnd) text.substring(contentStart, contentEnd) else ""

        val body: String
        if (i + 1 < matches.size) {
            body = rawSlice.trim()
        } else {
            val afterSingleNewline = rawSlice.replaceFirst(Regex("""^\r?\n"""), "")
            if (afterSingleNewline.startsWith("\n") || afterSingleNewline.startsWith("\r\n")) {
                body = ""
                trailingText = afterSingleNewline.trim()
            } else {
                val sep = BLANK_LINE_REGEX.find(afterSingleNewline)
                if (sep != null) {
                    body = afterSingleNewline.substring(0, sep.range.first).trim()
                    trailingText = afterSingleNewline.substring(sep.range.last + 1).trim()
                } else {
                    body = afterSingleNewline.trim()
                }
            }
        }

        bricks += ParsedTranscriptBrick(
            number = number,
            imageIndices = imageIndices,
            fileLabels = fileLabels,
            body = body,
        )
    }

    return ParsedBrickMessage(bricks = bricks, trailingText = trailingText)
}

@Composable
internal fun TranscriptBrickCards(
    messageID: String?,
    bricks: List<ParsedTranscriptBrick>,
    allImages: List<OpenCodeImageAttachment>,
    isPending: Boolean,
    onPreviewImage: (TranscriptImagePreview) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = OpenCodeTheme.colors
    val ledPaletteId by remember { shared(SharedKeys.ledPalette).flow }.collectAsState()
    val ledPalette = remember(ledPaletteId) { GravityLedPalette.fromId(ledPaletteId) }
    val ledAccent = remember(ledPalette, colors.isDark) { ledPalette.accent(colors.isDark) }
    val chatBubbleStyleId by remember { shared(SharedKeys.chatBubbleStyle).flow }.collectAsState()
    val bubbleStyle = remember(chatBubbleStyleId) { ChatBubbleStyle.fromId(chatBubbleStyleId) }

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        for (brick in bricks) {
            val brickImages = brick.imageIndices.mapNotNull { allImages.getOrNull(it) }
            TranscriptBrickCard(
                messageID = messageID,
                brick = brick,
                images = brickImages,
                ledPalette = ledPalette,
                ledAccent = ledAccent,
                bubbleStyle = bubbleStyle,
                isPending = isPending,
                onPreviewImage = onPreviewImage,
            )
        }
    }
}

@Composable
private fun TranscriptBrickCard(
    messageID: String?,
    brick: ParsedTranscriptBrick,
    images: List<OpenCodeImageAttachment>,
    ledPalette: GravityLedPalette,
    ledAccent: Color,
    bubbleStyle: ChatBubbleStyle,
    isPending: Boolean,
    onPreviewImage: (TranscriptImagePreview) -> Unit,
) {
    val colors = OpenCodeTheme.colors
    val shape = RoundedCornerShape(18.dp)
    val fillColor = when (bubbleStyle) {
        ChatBubbleStyle.Classic -> colors.userBubble
        ChatBubbleStyle.OledHairline -> colors.userBubble.copy(alpha = 0.25f)
        ChatBubbleStyle.TerminalMono -> colors.userBubble.copy(alpha = 0.72f)
    }
    val borderColor = when (bubbleStyle) {
        ChatBubbleStyle.Classic -> colors.border.copy(alpha = 0.55f)
        ChatBubbleStyle.OledHairline -> ledAccent.copy(alpha = 0.50f)
        ChatBubbleStyle.TerminalMono -> colors.border
    }

    Row(
        modifier = Modifier
            .widthIn(min = 148.dp, max = 312.dp)
            .clip(shape)
            .background(fillColor)
            .border(1.dp, borderColor, shape)
            .padding(horizontal = 11.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (bubbleStyle == ChatBubbleStyle.TerminalMono) {
            Box(
                modifier = Modifier
                    .width(2.5.dp)
                    .height(22.dp)
                    .clip(CircleShape)
                    .background(ledAccent.copy(alpha = 0.85f)),
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                TranscriptBrickDotGlyph(ledPalette = ledPalette, isDark = colors.isDark)
                Text(
                    text = String.format(Locale.US, "BRICK %02d", brick.number),
                    style = OpenCodeTextStyles.caption2.copy(
                        fontFamily = FontFamily.Monospace,
                        fontFeatureSettings = "tnum",
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.7.sp,
                    ),
                    color = colors.secondaryText,
                )
                if (images.isNotEmpty()) {
                    Text(
                        text = if (images.size == 1) "IMG" else "${images.size} IMG",
                        style = OpenCodeTextStyles.caption2.copy(
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = ledAccent,
                        modifier = Modifier
                            .clip(RoundedCornerShape(5.dp))
                            .background(ledAccent.copy(alpha = 0.14f))
                            .padding(horizontal = 5.dp, vertical = 1.dp),
                    )
                }
            }

            if (images.isNotEmpty()) {
                val tileSide = if (images.size == 1) 144.dp else 104.dp
                val scroll = rememberScrollState()
                Row(
                    modifier = Modifier
                        .drawerPanHorizontalScroller(scroll)
                        .horizontalScroll(scroll),
                    horizontalArrangement = Arrangement.spacedBy(TranscriptMetrics.clustered),
                ) {
                    images.forEachIndexed { index, attachment ->
                        UserImageAttachmentTile(
                            messageID = "$messageID-brick-${brick.number}",
                            images = images,
                            attachment = attachment,
                            index = index,
                            side = tileSide,
                            corners = UserSurfaceCorners.round,
                            isPending = isPending,
                            onPreview = onPreviewImage,
                        )
                    }
                }
            }

            if (brick.fileLabels.isNotEmpty()) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    for (name in brick.fileLabels) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(colors.canvas.copy(alpha = 0.6f))
                                .border(1.dp, colors.border, RoundedCornerShape(8.dp))
                                .padding(horizontal = 7.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            OpenCodeIcon(SFSymbol.Doc, contentDescription = null, size = 12.dp, tint = colors.secondaryText)
                            Text(
                                text = name,
                                style = OpenCodeTextStyles.caption2,
                                color = colors.secondaryText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            if (brick.body.isNotEmpty()) {
                val bodyStyle = if (bubbleStyle == ChatBubbleStyle.TerminalMono) {
                    UserBubbleTextStyle.copy(fontFamily = FontFamily.Monospace, fontSize = 14.sp, lineHeight = 21.sp)
                } else {
                    UserBubbleTextStyle.copy(fontSize = 15.sp, lineHeight = 22.sp)
                }
                Text(
                    text = brick.body,
                    style = bodyStyle,
                    color = colors.text,
                )
            }
        }
    }
}

@Composable
private fun TranscriptBrickDotGlyph(
    ledPalette: GravityLedPalette,
    isDark: Boolean,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier.size(width = 14.dp, height = 8.dp)) {
        val cols = 3
        val rows = 2
        val dotR = 1.25.dp.toPx()
        val dx = (size.width - dotR * 2f) / (cols - 1).coerceAtLeast(1)
        val dy = (size.height - dotR * 2f) / (rows - 1).coerceAtLeast(1)
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                val u = (c + r * 0.5f) / 2.5f
                drawCircle(
                    color = ledPalette.spectrum(u.coerceIn(0f, 1f), isDark),
                    radius = dotR,
                    center = Offset(dotR + c * dx, dotR + r * dy),
                )
            }
        }
    }
}
