package ai.opencode.feature.transcript.user

import ai.opencode.core.R as CoreR
import ai.opencode.core.sharing.SharedKeys
import ai.opencode.core.sharing.shared
import ai.opencode.core.ui.ChatBubbleStyle
import ai.opencode.core.ui.OpenCodeIcon
import ai.opencode.core.ui.OpenCodeTextStyles
import ai.opencode.core.ui.OpenCodeTheme
import ai.opencode.core.ui.SFSymbol
import ai.opencode.feature.media.TranscriptImagePreview
import ai.opencode.feature.transcript.R
import ai.opencode.server.model.AgentFileReference
import ai.opencode.server.model.OpenCodeImageAttachment
import ai.opencode.server.model.OpenCodeQuote
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

internal data class ParsedTranscriptBrick(
    val number: Int,
    val imageIndices: List<Int>,
    val fileIndices: List<Int> = emptyList(),
    val fileLabels: List<String>,
    val fileSizes: List<String?> = emptyList(),
    val filePaths: List<String?> = emptyList(),
    val body: String,
)

internal data class ParsedBrickMessage(
    val bricks: List<ParsedTranscriptBrick>,
    val trailingText: String,
)

internal fun ParsedBrickMessage.resolvedImageIndices(brick: ParsedTranscriptBrick): List<Int> =
    resolvedAttachmentImageIndices(brick.imageIndices, bricks.flatMap { it.fileIndices }.toSet())

internal fun resolvedAttachmentImageIndices(imageIndices: List<Int>, allFileIndices: Set<Int>): List<Int> =
    imageIndices.map { attIdx -> (attIdx - allFileIndices.count { it < attIdx }).coerceAtLeast(0) }

internal fun ParsedBrickMessage.claimedImageIndices(): Set<Int> =
    bricks.flatMap { resolvedImageIndices(it) }.toSet()

internal fun claimedBrickImageIndices(
    parsedBricks: ParsedBrickMessage?,
    quoteMedia: List<ParsedQuoteBrickMedia>,
): Set<Int> {
    val allFileIndices = buildSet {
        parsedBricks?.bricks?.forEach { addAll(it.fileIndices) }
        quoteMedia.forEach { addAll(it.fileIndices) }
    }
    return buildSet {
        parsedBricks?.bricks?.forEach { addAll(resolvedAttachmentImageIndices(it.imageIndices, allFileIndices)) }
        quoteMedia.forEach { addAll(resolvedAttachmentImageIndices(it.imageIndices, allFileIndices)) }
    }
}

internal data class ParsedQuoteBrickMedia(
    val cleanedComment: String,
    val imageIndices: List<Int> = emptyList(),
    val fileIndices: List<Int> = emptyList(),
    val fileLabels: List<String> = emptyList(),
    val fileSizes: List<String?> = emptyList(),
    val filePaths: List<String?> = emptyList(),
    val pendingImages: List<OpenCodeImageAttachment> = emptyList(),
)

private val BRICK_HEADER_REGEX = Regex("""(?m)^\[Brick\s+(\d+)(?:\s+[—-]\s+(.+?))?\][ \t]*""")
private val QUOTE_ATTACHED_HEADER_REGEX = Regex("""(?m)^\[Attached to quote:\s*(.+?)\][ \t]*(?:\r?\n|$)""")
private val BRICK_IMAGE_REGEX = Regex("""Image\s+#(\d+)(?:\s*\([^)]*\))?""")
private val BRICK_FILE_REGEX = Regex("""File\s+#(\d+)(?:\s*\((.+?)\)(?=\s*(?:,\s*(?:Image|File)\s+#|$)))?""")
private val GATEWAY_ATTACHMENT_FOOTER_REGEX =
    Regex("""(?ms)(?:\r?\n)*📎\s*(?:附件|Attachments|添付ファイル)[^\r\n]*[:：](?:\r?\n-\s*[^\r\n]+)+\s*$""")
private val GATEWAY_ATTACHMENT_LINE_REGEX =
    Regex("""(?m)^-\s*(.+?)(?:\s*\((?:[^,)]+,\s*)?(\d+(?:\.\d+)?\s*(?:B|KB|MB|GB))\)|\s*\([^)]+\))?\s*$""")
private val BLANK_LINE_REGEX = Regex("""\r?\n\r?\n""")

private data class FooterAttachmentEntry(val path: String?, val size: String?)

private fun extractFooterAttachmentEntries(text: String): Pair<List<FooterAttachmentEntry>, String> {
    val footerMatch = GATEWAY_ATTACHMENT_FOOTER_REGEX.find(text) ?: return emptyList<FooterAttachmentEntry>() to text
    val entries = GATEWAY_ATTACHMENT_LINE_REGEX.findAll(footerMatch.value).map { match ->
        FooterAttachmentEntry(
            path = match.groupValues[1].trim().takeIf { it.isNotEmpty() },
            size = match.groupValues[2].trim().takeIf { it.isNotEmpty() },
        )
    }.toList()
    return entries to text.substring(0, footerMatch.range.first)
}

internal fun stripGatewayAttachmentFooter(text: String): String =
    extractFooterAttachmentEntries(text).second

internal fun parseQuoteBrickMedia(
    quotes: List<OpenCodeQuote>,
    rawText: String,
    messageID: String?,
): List<ParsedQuoteBrickMedia> {
    if (quotes.isEmpty()) return emptyList()
    val (extractedEntries, _) = extractFooterAttachmentEntries(rawText)
    var entryCursor = 0
    return quotes.mapIndexed { quoteIndex, quote ->
        val rawComment = quote.comment?.replace(Regex("""^@\[Quote\]\s*"""), "").orEmpty()
        val headerMatch = QUOTE_ATTACHED_HEADER_REGEX.find(rawComment)
        if (headerMatch != null) {
            val meta = headerMatch.groupValues[1]
            val imageIndices = BRICK_IMAGE_REGEX.findAll(meta)
                .mapNotNull { it.groupValues[1].toIntOrNull()?.minus(1)?.takeIf { idx -> idx >= 0 } }
                .distinct()
                .toList()
            val fileMatches = BRICK_FILE_REGEX.findAll(meta).toList()
            val fileIndices = fileMatches
                .mapNotNull { it.groupValues[1].toIntOrNull()?.minus(1)?.takeIf { idx -> idx >= 0 } }
                .distinct()
                .toList()
            val fileLabels = fileMatches
                .map { it.groupValues[2].trim().ifEmpty { "File" } }
                .toList()
            val entriesForQuote = fileLabels.map { extractedEntries.getOrNull(entryCursor++) }
            val cleaned = rawComment.removeRange(headerMatch.range).trim()
            ParsedQuoteBrickMedia(
                cleanedComment = cleaned,
                imageIndices = imageIndices,
                fileIndices = fileIndices,
                fileLabels = fileLabels,
                fileSizes = entriesForQuote.map { it?.size },
                filePaths = entriesForQuote.map { it?.path },
            )
        } else {
            val pendingImages = ArrayList<OpenCodeImageAttachment>()
            val fileLabels = ArrayList<String>()
            val fileSizes = ArrayList<String?>()
            quote.attachments.forEachIndexed { attIdx, att ->
                if (att.isImage) {
                    pendingImages += OpenCodeImageAttachment(
                        id = "${messageID.orEmpty()}-pending-quote-${quoteIndex + 1}-img-$attIdx",
                        data = att.data,
                        mediaHash = att.mediaHash,
                        name = att.name,
                        mime = att.mime,
                        byteCount = att.byteCount,
                    )
                } else {
                    fileLabels += att.name?.takeIf { it.isNotBlank() } ?: "File"
                    fileSizes += formatPendingByteSize(att.byteCount)
                }
            }
            ParsedQuoteBrickMedia(
                cleanedComment = rawComment.trim(),
                fileLabels = fileLabels,
                fileSizes = fileSizes,
                pendingImages = pendingImages,
            )
        }
    }
}

internal fun parseTranscriptBricks(text: String): ParsedBrickMessage? {
    if (!text.contains("[Brick ")) return null
    val (extractedEntries, cleanText) = extractFooterAttachmentEntries(text)
    val matches = BRICK_HEADER_REGEX.findAll(cleanText).toList()
    if (matches.isEmpty()) return null

    val bricks = ArrayList<ParsedTranscriptBrick>(matches.size)
    var trailingText = ""
    var entryCursor = 0

    for (i in matches.indices) {
        val m = matches[i]
        val number = m.groupValues[1].toIntOrNull() ?: (i + 1)
        val meta = m.groupValues[2]
        val imageIndices = BRICK_IMAGE_REGEX.findAll(meta)
            .mapNotNull { it.groupValues[1].toIntOrNull()?.minus(1)?.takeIf { idx -> idx >= 0 } }
            .distinct()
            .toList()
        val fileMatches = BRICK_FILE_REGEX.findAll(meta).toList()
        val fileIndices = fileMatches
            .mapNotNull { it.groupValues[1].toIntOrNull()?.minus(1)?.takeIf { idx -> idx >= 0 } }
            .distinct()
            .toList()
        val fileLabels = fileMatches
            .map { it.groupValues[2].trim().ifEmpty { "File" } }
            .toList()
        val entriesForBrick = fileLabels.map { extractedEntries.getOrNull(entryCursor++) }
        val fileSizes = entriesForBrick.map { it?.size }
        val filePaths = entriesForBrick.map { it?.path }

        val contentStart = m.range.last + 1
        val contentEnd = if (i + 1 < matches.size) matches[i + 1].range.first else cleanText.length
        val rawSlice = if (contentStart <= contentEnd) cleanText.substring(contentStart, contentEnd) else ""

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
            fileIndices = fileIndices,
            fileLabels = fileLabels,
            fileSizes = fileSizes,
            filePaths = filePaths,
            body = body,
        )
    }

    return ParsedBrickMessage(bricks = bricks, trailingText = trailingText)
}

internal data class PendingBrickBundle(
    val parsed: ParsedBrickMessage,
    val images: List<OpenCodeImageAttachment>,
)

internal fun pendingBricksFromQuotes(
    messageID: String,
    quotes: List<OpenCodeQuote>,
    trailingText: String,
): PendingBrickBundle? {
    val brickQuotes = quotes.filter { it.isBrick }
    if (brickQuotes.isEmpty()) return null
    val allImages = ArrayList<OpenCodeImageAttachment>()
    val bricks = brickQuotes.mapIndexed { idx, quote ->
        val imageIndices = ArrayList<Int>()
        val fileLabels = ArrayList<String>()
        val fileSizes = ArrayList<String?>()
        quote.attachments.forEachIndexed { attIdx, att ->
            if (att.isImage) {
                imageIndices += allImages.size
                allImages += OpenCodeImageAttachment(
                    id = "$messageID-pending-brick-${idx + 1}-img-$attIdx",
                    data = att.data,
                    mediaHash = att.mediaHash,
                    name = att.name,
                    mime = att.mime,
                    byteCount = att.byteCount,
                )
            } else {
                fileLabels += att.name?.takeIf { it.isNotBlank() } ?: "File"
                fileSizes += formatPendingByteSize(att.byteCount)
            }
        }
        ParsedTranscriptBrick(
            number = idx + 1,
            imageIndices = imageIndices,
            fileLabels = fileLabels,
            fileSizes = fileSizes,
            body = quote.comment?.trim().orEmpty(),
        )
    }
    return PendingBrickBundle(
        parsed = ParsedBrickMessage(bricks = bricks, trailingText = trailingText.trim()),
        images = allImages,
    )
}

private fun formatPendingByteSize(byteCount: Long?): String? = when {
    byteCount == null || byteCount <= 0L -> null
    byteCount < 1024L -> "$byteCount B"
    byteCount < 1024L * 1024L -> "${byteCount / 1024} KB"
    else -> String.format(Locale.US, "%.1f MB", byteCount / (1024.0 * 1024.0))
}

internal fun brickSummaryBadge(imageCount: Int, fileCount: Int): String = when {
    imageCount > 0 && fileCount > 0 ->
        if (imageCount == 1 && fileCount == 1) "IMG + FILE"
        else "${if (imageCount == 1) "IMG" else "$imageCount IMG"} · ${if (fileCount == 1) "FILE" else "$fileCount FILE"}"
    imageCount > 0 -> if (imageCount == 1) "IMG" else "$imageCount IMG"
    fileCount > 0 -> if (fileCount == 1) "FILE" else "$fileCount FILE"
    else -> "TEXT"
}

@Composable
internal fun TranscriptBrickBubble(
    messageID: String?,
    parsed: ParsedBrickMessage?,
    allImages: List<OpenCodeImageAttachment>,
    isPending: Boolean,
    onPreviewImage: (TranscriptImagePreview) -> Unit,
    onOpenFile: ((AgentFileReference) -> Unit)? = null,
    modifier: Modifier = Modifier,
    quotes: List<OpenCodeQuote> = emptyList(),
    rawText: String = "",
    onCopy: (String) -> Unit = {},
    onRevertToHere: (() -> Unit)? = null,
) {
    val colors = OpenCodeTheme.colors
    val chatBubbleStyleId by remember { shared(SharedKeys.chatBubbleStyle).flow }.collectAsState()
    val bubbleStyle = remember(chatBubbleStyleId) { ChatBubbleStyle.fromId(chatBubbleStyleId) }
    var menu by remember { mutableStateOf(false) }
    var openedQuote by remember { mutableStateOf<OpenCodeQuote?>(null) }
    openedQuote?.let { QuoteDialog(it, onDismiss = { openedQuote = null }) }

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
    val quoteMedia = remember(quotes, rawText, messageID) {
        parseQuoteBrickMedia(quotes, rawText, messageID)
    }
    val allFileIndices = remember(parsed, quoteMedia) {
        buildSet {
            parsed?.bricks?.forEach { addAll(it.fileIndices) }
            quoteMedia.forEach { addAll(it.fileIndices) }
        }
    }
    val copyText = remember(rawText, quotes, quoteMedia) {
        val parts = ArrayList<String>()
        quotes.forEachIndexed { idx, quote ->
            val cleaned = quoteMedia.getOrNull(idx)?.cleanedComment.orEmpty()
            parts += if (cleaned.isNotEmpty()) "${quote.text.trim()}\n$cleaned" else quote.text.trim()
        }
        val strippedRaw = stripGatewayAttachmentFooter(rawText).trim()
        if (strippedRaw.isNotEmpty()) parts += strippedRaw
        parts.filter { it.isNotEmpty() }.joinToString("\n\n")
    }
    val hasMenu = !isPending && (copyText.isNotEmpty() || onRevertToHere != null)

    Box(modifier = modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
        Box {
            Row(
                modifier = Modifier
                    .widthIn(min = 160.dp, max = 312.dp)
                    .clip(outerShape)
                    .background(fillColor)
                    .then(if (borderColor != Color.Transparent) Modifier.border(1.dp, borderColor, outerShape) else Modifier)
                    .then(
                        if (hasMenu) {
                            Modifier.combinedClickable(
                                onClick = {},
                                onLongClick = { menu = true },
                            )
                        } else {
                            Modifier
                        },
                    )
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
                Column(
                    modifier = Modifier.weight(1f, fill = false),
                    verticalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    quotes.forEachIndexed { quoteIndex, quote ->
                        val qm = quoteMedia.getOrNull(quoteIndex)
                        val quoteImages = if (qm != null && qm.pendingImages.isNotEmpty()) {
                            qm.pendingImages
                        } else {
                            resolvedAttachmentImageIndices(qm?.imageIndices.orEmpty(), allFileIndices).mapNotNull { allImages.getOrNull(it) }
                        }
                        CompactQuoteBrickSection(
                            messageID = messageID,
                            number = quoteIndex + 1,
                            quote = quote,
                            cleanedComment = qm?.cleanedComment.orEmpty(),
                            images = quoteImages,
                            fileLabels = qm?.fileLabels.orEmpty(),
                            fileSizes = qm?.fileSizes.orEmpty(),
                            filePaths = qm?.filePaths.orEmpty(),
                            bubbleStyle = bubbleStyle,
                            isPending = isPending,
                            onPreviewImage = onPreviewImage,
                            onOpenFile = onOpenFile,
                            onOpen = { openedQuote = quote },
                            onLongClick = if (hasMenu) ({ menu = true }) else null,
                        )
                    }
                    parsed?.bricks?.forEachIndexed { brickIndex, brick ->
                        val brickImages = resolvedAttachmentImageIndices(brick.imageIndices, allFileIndices).mapNotNull { allImages.getOrNull(it) }
                        CompactBrickSection(
                            messageID = messageID,
                            brick = brick.copy(number = quotes.size + brickIndex + 1),
                            images = brickImages,
                            bubbleStyle = bubbleStyle,
                            isPending = isPending,
                            onPreviewImage = onPreviewImage,
                            onOpenFile = onOpenFile,
                        )
                    }
                    val trailingText = parsed?.trailingText?.takeIf { it.isNotEmpty() }
                        ?: stripGatewayAttachmentFooter(rawText).trim().takeIf { parsed == null && it.isNotEmpty() }
                    if (trailingText != null) {
                        TranscriptBrickDottedLine(colors.text.copy(alpha = 0.14f))
                        val textStyle = if (bubbleStyle == ChatBubbleStyle.TerminalMono) {
                            UserBubbleTextStyle.copy(fontFamily = FontFamily.Monospace, fontSize = 14.sp, lineHeight = 21.sp)
                        } else {
                            UserBubbleTextStyle.copy(fontSize = 15.sp, lineHeight = 22.sp)
                        }
                        Text(
                            text = trailingText,
                            style = textStyle,
                            color = colors.text,
                        )
                    }
                }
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

@Composable
private fun CompactQuoteBrickSection(
    messageID: String?,
    number: Int,
    quote: OpenCodeQuote,
    cleanedComment: String,
    images: List<OpenCodeImageAttachment>,
    fileLabels: List<String>,
    fileSizes: List<String?>,
    filePaths: List<String?>,
    bubbleStyle: ChatBubbleStyle,
    isPending: Boolean,
    onPreviewImage: (TranscriptImagePreview) -> Unit,
    onOpenFile: ((AgentFileReference) -> Unit)?,
    onOpen: () -> Unit,
    onLongClick: (() -> Unit)?,
) {
    val colors = OpenCodeTheme.colors
    val cardShape = RoundedCornerShape(12.dp)
    val dotColor = colors.text.copy(alpha = 0.05f)
    val textStyle = if (bubbleStyle == ChatBubbleStyle.TerminalMono) {
        UserBubbleTextStyle.copy(fontFamily = FontFamily.Monospace, fontSize = 13.5.sp, lineHeight = 19.sp)
    } else {
        UserBubbleTextStyle.copy(fontSize = 14.sp, lineHeight = 20.sp)
    }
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
                onClick = onOpen,
                onLongClick = onLongClick,
            )
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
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
        if (cleanedComment.isNotEmpty() || images.isNotEmpty() || fileLabels.isNotEmpty()) {
            Box(Modifier.fillMaxWidth().height(1.dp).background(colors.text.copy(alpha = 0.12f)))
            BrickMediaAndBody(
                imageScopeID = "$messageID-quote-$number",
                body = cleanedComment,
                images = images,
                fileLabels = fileLabels,
                fileSizes = fileSizes,
                filePaths = filePaths,
                textStyle = textStyle,
                isPending = isPending,
                onPreviewImage = onPreviewImage,
                onOpenFile = onOpenFile,
            )
        }
    }
}

@Composable
private fun CompactBrickSection(
    messageID: String?,
    brick: ParsedTranscriptBrick,
    images: List<OpenCodeImageAttachment>,
    bubbleStyle: ChatBubbleStyle,
    isPending: Boolean,
    onPreviewImage: (TranscriptImagePreview) -> Unit,
    onOpenFile: ((AgentFileReference) -> Unit)? = null,
) {
    val colors = OpenCodeTheme.colors
    val cardShape = RoundedCornerShape(12.dp)
    val dotColor = colors.text.copy(alpha = 0.05f)
    val textStyle = if (bubbleStyle == ChatBubbleStyle.TerminalMono) {
        UserBubbleTextStyle.copy(fontFamily = FontFamily.Monospace, fontSize = 13.5.sp, lineHeight = 19.sp)
    } else {
        UserBubbleTextStyle.copy(fontSize = 14.sp, lineHeight = 20.sp)
    }

    Box(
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
            .padding(horizontal = 12.dp, vertical = 9.dp),
    ) {
        BrickMediaAndBody(
            imageScopeID = "$messageID-brick-${brick.number}",
            body = brick.body,
            images = images,
            fileLabels = brick.fileLabels,
            fileSizes = brick.fileSizes,
            filePaths = brick.filePaths,
            textStyle = textStyle,
            isPending = isPending,
            onPreviewImage = onPreviewImage,
            onOpenFile = onOpenFile,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BrickMediaAndBody(
    imageScopeID: String,
    body: String,
    images: List<OpenCodeImageAttachment>,
    fileLabels: List<String>,
    fileSizes: List<String?>,
    filePaths: List<String?>,
    textStyle: androidx.compose.ui.text.TextStyle,
    isPending: Boolean,
    onPreviewImage: (TranscriptImagePreview) -> Unit,
    onOpenFile: ((AgentFileReference) -> Unit)?,
) {
    val colors = OpenCodeTheme.colors
    when {
        images.size == 1 && fileLabels.isEmpty() -> {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (body.isNotEmpty()) {
                    Text(
                        text = body,
                        style = textStyle,
                        color = colors.text,
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    Box(Modifier.weight(1f))
                }
                UserImageAttachmentTile(
                    messageID = imageScopeID,
                    images = images,
                    attachment = images[0],
                    index = 0,
                    side = 44.dp,
                    corners = UserSurfaceCorners.round,
                    isPending = isPending,
                    onPreviewImage = onPreviewImage,
                )
            }
        }

        images.isEmpty() && fileLabels.isEmpty() -> {
            if (body.isNotEmpty()) {
                Text(
                    text = body,
                    style = textStyle,
                    color = colors.text,
                )
            }
        }

        else -> {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (body.isNotEmpty()) {
                    Text(
                        text = body,
                        style = textStyle,
                        color = colors.text,
                    )
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val thumbSide = if (fileLabels.isEmpty()) 38.dp else 36.dp
                    images.forEachIndexed { index, attachment ->
                        UserImageAttachmentTile(
                            messageID = imageScopeID,
                            images = images,
                            attachment = attachment,
                            index = index,
                            side = thumbSide,
                            corners = UserSurfaceCorners.round,
                            isPending = isPending,
                            onPreviewImage = onPreviewImage,
                        )
                    }
                    fileLabels.forEachIndexed { fileIndex, name ->
                        val sizeLabel = fileSizes.getOrNull(fileIndex)
                        val filePath = filePaths.getOrNull(fileIndex)
                        val pillShape = RoundedCornerShape(8.dp)
                        Row(
                            modifier = Modifier
                                .height(36.dp)
                                .clip(pillShape)
                                .background(colors.canvas.copy(alpha = 0.65f))
                                .border(1.dp, colors.border.copy(alpha = 0.85f), pillShape)
                                .then(
                                    if (!isPending && onOpenFile != null && !filePath.isNullOrBlank()) {
                                        Modifier.clickable(role = Role.Button) { onOpenFile(AgentFileReference(filePath)) }
                                    } else {
                                        Modifier
                                    },
                                )
                                .padding(horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            OpenCodeIcon(SFSymbol.Doc, contentDescription = null, size = 12.dp, tint = colors.secondaryText)
                            Text(
                                text = name,
                                style = OpenCodeTextStyles.caption2.copy(fontFamily = FontFamily.Monospace),
                                color = colors.text.copy(alpha = 0.9f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            if (!sizeLabel.isNullOrBlank()) {
                                Text(
                                    text = sizeLabel,
                                    style = OpenCodeTextStyles.caption2.copy(fontFamily = FontFamily.Monospace),
                                    color = colors.secondaryText,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BrickCardHeader(
    number: Int,
    badge: String,
) {
    val colors = OpenCodeTheme.colors
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = String.format(Locale.US, "BRICK %02d", number),
            style = OpenCodeTextStyles.caption2.copy(
                fontFamily = FontFamily.Monospace,
                fontFeatureSettings = "tnum",
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.7.sp,
            ),
            color = colors.text,
        )
        Text(
            text = "· $badge",
            style = OpenCodeTextStyles.caption2.copy(
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Medium,
            ),
            color = colors.secondaryText,
        )
    }
}

@Composable
private fun TranscriptBrickDottedLine(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier.fillMaxWidth().height(2.dp)) {
        val step = 5.dp.toPx()
        val r = 0.7.dp.toPx()
        var x = r
        while (x <= size.width - r) {
            drawCircle(color = color, radius = r, center = Offset(x, size.height / 2f))
            x += step
        }
    }
}
