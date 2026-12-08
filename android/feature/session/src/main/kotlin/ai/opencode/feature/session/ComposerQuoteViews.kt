package ai.opencode.feature.session

import ai.opencode.core.R as CoreR
import ai.opencode.core.dependencies.dependency
import ai.opencode.core.motion.MotionPhase
import ai.opencode.core.motion.MotionPose
import ai.opencode.core.motion.MotionRole
import ai.opencode.core.motion.rememberReduceMotion
import ai.opencode.core.sharing.SharedKeys
import ai.opencode.core.sharing.shared
import ai.opencode.core.store.StoreOf
import ai.opencode.core.store.observe
import ai.opencode.core.ui.GravityLedPalette
import ai.opencode.core.ui.OpenCodeIcon
import ai.opencode.core.ui.OpenCodeMinTapTarget
import ai.opencode.core.ui.OpenCodeSurfaces
import ai.opencode.core.ui.OpenCodeTextStyles
import ai.opencode.core.ui.OpenCodeTheme
import ai.opencode.core.ui.SFSymbol
import ai.opencode.core.ui.ThemeSharedKeys
import ai.opencode.core.ui.openCodeTapTarget
import ai.opencode.feature.composer.ComposerQuote
import ai.opencode.feature.composer.DictationClient
import ai.opencode.feature.composer.DictationEnd
import ai.opencode.feature.transcript.R as TranscriptR
import ai.opencode.feature.transcript.user.QuoteCard
import ai.opencode.feature.transcript.user.QuotePreview
import ai.opencode.server.model.OpenCodeOutgoingAttachment
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.placeCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun ComposerQuoteCard(quote: ComposerQuote, radius: Dp, onOpen: () -> Unit) {
    if (quote.isBrick) {
        val scheme by remember { shared(ThemeSharedKeys.appearanceColorScheme).flow }.collectAsState()
        val ledPaletteId by remember { shared(SharedKeys.ledPalette).flow }.collectAsState()
        val isDark = scheme.resolveIsDark(isSystemInDarkTheme())
        val accent = remember(ledPaletteId, isDark) { GravityLedPalette.fromId(ledPaletteId).accent(isDark) }
        val colors = OpenCodeTheme.colors
        val preview = quote.comment?.trim()?.takeIf { it.isNotEmpty() } ?: "Tap to add text, voice, or media"
        Column(
            modifier = Modifier
                .widthIn(min = 140.dp, max = 216.dp)
                .clip(RoundedCornerShape(radius))
                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                .clickable(role = Role.Button, onClick = onOpen)
                .padding(start = 10.dp, end = 26.dp, top = 8.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(Modifier.size(7.dp).clip(CircleShape).background(accent))
                Text(
                    "Brick",
                    style = OpenCodeTextStyles.caption1.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.text,
                    maxLines = 1,
                )
                if (quote.attachments.isNotEmpty()) {
                    Text(
                        "${quote.attachments.size} media",
                        style = OpenCodeTextStyles.caption2.copy(fontWeight = FontWeight.Medium),
                        color = accent,
                        maxLines = 1,
                    )
                }
            }
            Text(
                preview,
                style = OpenCodeTextStyles.caption1,
                color = colors.secondaryText,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        return
    }

    val cardComment = if (quote.attachments.isEmpty()) {
        quote.comment
    } else {
        buildString {
            append("${quote.attachments.size} media")
            quote.comment?.trim()?.takeIf { it.isNotEmpty() }?.let {
                append(" · ")
                append(it)
            }
        }
    }
    QuoteCard(
        quote.text,
        cardComment,
        offersComment = true,
        onOpen = onOpen,
        // The × sits over the top trailing corner.
        titleEndPadding = 26.dp,
        modifier = Modifier.clip(RoundedCornerShape(radius)).background(MaterialTheme.colorScheme.surfaceContainerHighest),
    )
}

private val PanelPadding = 12.dp
private val PanelGap = 8.dp
private val PanelHeaderRoom = 72.dp
private const val MAX_BLOCK_ATTACHMENT_BYTES = 20L * 1024L * 1024L
private const val MAX_BLOCK_IMAGE_EDGE = 1568

/**
 * Desktop's quote comment & Brick editor, drawn in the composer's own window so the keyboard stays
 * up as focus moves between its field and the composer's.
 */
@Composable
internal fun QuoteCommentOverlay(store: StoreOf<SessionFeature.State, SessionFeature.Action>, modifier: Modifier) {
    val host = LocalSessionComposerHost.current ?: return
    val quotes by store.observe { it.pendingQuotes }
    val openedID = host.commentingQuoteID
    val quote = quotes.firstOrNull { it.id == openedID }
    LaunchedEffect(openedID, quote == null) {
        if (openedID != null && quote == null) host.commentingQuoteID = null
    }
    fun close() {
        host.commentingQuoteID = null
        host.focusComposer()
    }
    QuoteCommentPanel(
        quote = quote,
        surfaceInWindow = { host.surfaceInWindow },
        onSave = { id, comment ->
            store.send(SessionFeature.Action.quoteCommented(id, comment))
            close()
        },
        onAddAttachment = { id, attachment ->
            store.send(SessionFeature.Action.quoteAttachmentAdded(id, attachment))
        },
        onRemoveAttachment = { id, attachmentID ->
            store.send(SessionFeature.Action.quoteAttachmentRemoved(id, attachmentID))
        },
        onRemoveEmptyBrick = { id ->
            store.send(SessionFeature.Action.quoteRemoved(id))
        },
        onClose = ::close,
        onKeysLeft = { host.commentingQuoteID = null },
        modifier = modifier,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun QuoteCommentPanel(
    quote: ComposerQuote?,
    surfaceInWindow: () -> androidx.compose.ui.geometry.Rect?,
    onSave: (id: String, comment: String) -> Unit,
    onAddAttachment: (id: String, attachment: OpenCodeOutgoingAttachment) -> Unit,
    onRemoveAttachment: (id: String, attachmentID: String) -> Unit,
    onRemoveEmptyBrick: (id: String) -> Unit,
    onClose: () -> Unit,
    onKeysLeft: () -> Unit,
    modifier: Modifier,
) {
    val visible = remember { MutableTransitionState(false) }
    visible.targetState = quote != null
    var shown by remember { mutableStateOf(quote) }
    if (quote != null) shown = quote
    val current = shown
    var origin by remember { mutableStateOf(Offset.Zero) }
    Box(modifier.onGloballyPositioned { origin = it.positionInWindow() }) {
        if (current == null || (!visible.currentState && !visible.targetState)) return@Box
        val surface = surfaceInWindow() ?: return@Box
        val context = LocalContext.current
        val density = LocalDensity.current
        val reduceMotion = rememberReduceMotion()
        val statusBarTop = WindowInsets.statusBars.getTop(density)
        val scope = rememberCoroutineScope()
        val dictation = remember { dependency(DictationClient) }
        val scheme by remember { shared(ThemeSharedKeys.appearanceColorScheme).flow }.collectAsState()
        val ledPaletteId by remember { shared(SharedKeys.ledPalette).flow }.collectAsState()
        val isDark = scheme.resolveIsDark(isSystemInDarkTheme())
        val accent = remember(ledPaletteId, isDark) { GravityLedPalette.fromId(ledPaletteId).accent(isDark) }

        val field = remember(current.id) { TextFieldState(current.comment.orEmpty()).apply { edit { placeCursorAtEnd() } } }
        val saved = current.comment.orEmpty()
        val unchanged = field.text.toString().trim() == saved.trim()
        val open = quote != null
        val currentOnSave by rememberUpdatedState(onSave)
        val currentOnClose by rememberUpdatedState(onClose)
        val currentOnRemoveEmptyBrick by rememberUpdatedState(onRemoveEmptyBrick)

        var pickingMedia by remember(current.id) { mutableStateOf(false) }
        var recordingPress by remember(current.id) { mutableStateOf<Int?>(null) }
        var dictationJob by remember(current.id) { mutableStateOf<Job?>(null) }
        var blockError by remember(current.id) { mutableStateOf<String?>(null) }

        fun stopDictation(discard: Boolean = false) {
            val press = recordingPress ?: return
            recordingPress = null
            val job = dictationJob
            dictationJob = null
            scope.launch {
                if (discard) {
                    job?.cancel()
                    runCatching { dictation.cancel(press) }
                } else {
                    dictation.ends(press, DictationEnd.Insert)
                    runCatching { dictation.stop(press) }
                    job?.cancel()
                }
            }
        }

        DisposableEffect(current.id) {
            onDispose {
                val press = recordingPress
                recordingPress = null
                dictationJob?.cancel()
                dictationJob = null
                if (press != null) {
                    scope.launch { runCatching { dictation.cancel(press) } }
                }
            }
        }

        fun finishAndSave() {
            if (!open) return
            stopDictation(discard = false)
            val textNow = field.text.toString()
            if (current.isBrick && textNow.trim().isEmpty() && current.attachments.isEmpty()) {
                currentOnRemoveEmptyBrick(current.id)
                currentOnClose()
            } else {
                currentOnSave(current.id, textNow)
            }
        }

        fun dismissPanel() {
            stopDictation(discard = true)
            if (current.isBrick && field.text.toString().trim().isEmpty() && current.attachments.isEmpty()) {
                currentOnRemoveEmptyBrick(current.id)
            }
            currentOnClose()
        }

        val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(4)) { uris ->
            pickingMedia = false
            if (uris.isEmpty() || !open) return@rememberLauncherForActivityResult
            scope.launch {
                for (uri in uris) {
                    val att = withContext(Dispatchers.IO) { loadImageAttachment(context, uri) }
                    if (att != null) {
                        onAddAttachment(current.id, att)
                    } else {
                        blockError = "Unable to read selected image"
                    }
                }
            }
        }

        val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
            pickingMedia = false
            if (uris.isEmpty() || !open) return@rememberLauncherForActivityResult
            scope.launch {
                for (uri in uris) {
                    val att = withContext(Dispatchers.IO) { loadFileAttachment(context, uri) }
                    if (att != null) {
                        onAddAttachment(current.id, att)
                    } else {
                        blockError = "File exceeds 20 MB or could not be read"
                    }
                }
            }
        }

        fun toggleDictation() {
            if (!open) return
            if (recordingPress != null) {
                stopDictation(discard = false)
                return
            }
            blockError = null
            val baseText = field.text.toString()
            val press = dictation.begin()
            recordingPress = press
            dictationJob = scope.launch {
                try {
                    val channel = dictation.start(press)
                    for (partial in channel) {
                        val merged = joinDictatedText(baseText, partial)
                        field.edit {
                            replace(0, length, merged)
                            placeCursorAtEnd()
                        }
                    }
                } catch (c: CancellationException) {
                    throw c
                } catch (e: Exception) {
                    blockError = e.message?.ifBlank { null } ?: "Voice dictation failed"
                } finally {
                    if (recordingPress == press) {
                        recordingPress = null
                    }
                }
            }
        }

        CommentPanelBackHandler(enabled = open, onBack = ::dismissPanel)
        // The keys going down on their own (swiped away) take the panel with them unless a picker is open.
        val imeVisible = WindowInsets.isImeVisible
        var keysWereUp by remember(current.id) { mutableStateOf(false) }
        LaunchedEffect(imeVisible, open, pickingMedia) {
            if (imeVisible) keysWereUp = true else if (keysWereUp && open && !pickingMedia) {
                if (current.isBrick && field.text.toString().trim().isEmpty() && current.attachments.isEmpty()) {
                    currentOnRemoveEmptyBrick(current.id)
                }
                onKeysLeft()
            }
        }

        if (open) {
            // A tap outside closes the panel only while that loses nothing; either way it stays here.
            Box(
                Modifier
                    .matchParentSize()
                    .pointerInput(unchanged) {
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false).consume()
                            if (unchanged) dismissPanel()
                        }
                    },
            )
        }

        val transform = TransformOrigin(0.5f, 1f)
        val enter = if (reduceMotion) {
            fadeIn(MotionRole.Reduced.animation(reduceMotion = true))
        } else {
            fadeIn(MotionRole.MicroIn.animation(MotionPhase.Enter)) +
                scaleIn(MotionRole.MicroIn.animation(MotionPhase.Enter), initialScale = MotionPose.microIn.scale, transformOrigin = transform)
        }
        val exit = if (reduceMotion) {
            fadeOut(MotionRole.Reduced.animation(reduceMotion = true))
        } else {
            fadeOut(MotionRole.MicroOut.animation(MotionPhase.Exit)) +
                scaleOut(MotionRole.MicroOut.animation(MotionPhase.Exit), targetScale = MotionPose.swap.scale, transformOrigin = transform)
        }
        val gap = with(density) { PanelGap.roundToPx() }
        val headerRoom = with(density) { PanelHeaderRoom.roundToPx() }
        AnimatedVisibility(
            visibleState = visible,
            enter = enter,
            exit = exit,
            modifier = Modifier.layout { measurable, _ ->
                val bottom = (surface.top - origin.y).roundToInt() - gap
                val room = (surface.top - statusBarTop).roundToInt() - headerRoom - gap
                val width = surface.width.roundToInt()
                val maxHeight = room.coerceAtLeast((OpenCodeMinTapTarget * 2).roundToPx())
                val placeable = measurable.measure(Constraints(minWidth = width, maxWidth = width, maxHeight = maxHeight))
                layout(placeable.width, placeable.height) {
                    placeable.place((surface.left - origin.x).roundToInt(), bottom - placeable.height)
                }
            },
        ) {
            val colors = OpenCodeTheme.colors
            Surface(
                shape = OpenCodeSurfaces.popoverShape,
                color = OpenCodeSurfaces.color,
                border = OpenCodeSurfaces.border,
                shadowElevation = OpenCodeSurfaces.popoverShadow,
            ) {
                Column(
                    Modifier
                        .heightIn(max = 480.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(start = PanelPadding, top = PanelPadding, end = PanelPadding, bottom = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (current.isBrick) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Box(Modifier.size(8.dp).clip(CircleShape).background(accent))
                            Text(
                                "Brick",
                                style = OpenCodeTextStyles.subheadline.copy(fontWeight = FontWeight.SemiBold),
                                color = colors.text,
                            )
                            Text(
                                "Sub-message block",
                                style = OpenCodeTextStyles.caption1,
                                color = colors.secondaryText,
                            )
                        }
                    } else {
                        QuotePreview(current.text, Modifier, maxLines = 4)
                    }

                    if (current.attachments.isNotEmpty()) {
                        BlockAttachmentStrip(
                            attachments = current.attachments,
                            onRemove = { attID -> onRemoveAttachment(current.id, attID) },
                        )
                    }

                    CommentField(
                        field = field,
                        placeholder = if (current.isBrick) "Describe this block or attach voice/media…" else stringResource(R.string.session_quote_comment_placeholder),
                        onSave = ::finishAndSave,
                    )

                    if (blockError != null) {
                        Text(
                            blockError.orEmpty(),
                            style = OpenCodeTextStyles.caption1,
                            color = colors.danger,
                        )
                    }

                    BlockActionToolbar(
                        isRecording = recordingPress != null,
                        canAddMoreMedia = current.attachments.size < 4,
                        accentColor = accent,
                        saveLabel = when {
                            saved.isNotBlank() -> stringResource(CoreR.string.common_save)
                            field.text.isNotBlank() || current.attachments.isNotEmpty() -> stringResource(TranscriptR.string.transcript_quote_add_comment)
                            else -> stringResource(CoreR.string.common_done)
                        },
                        onPickPhotos = {
                            pickingMedia = true
                            photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                        onPickFiles = {
                            pickingMedia = true
                            filePicker.launch(arrayOf("*/*"))
                        },
                        onToggleDictation = ::toggleDictation,
                        onSave = ::finishAndSave,
                    )
                }
            }
        }
    }
}

@Composable
private fun BlockAttachmentStrip(
    attachments: List<OpenCodeOutgoingAttachment>,
    onRemove: (String) -> Unit,
) {
    val colors = OpenCodeTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        for (att in attachments) {
            Box(Modifier.size(54.dp)) {
                if (att.isImage && att.data.isNotEmpty()) {
                    val bitmap = remember(att.id, att.data.size) {
                        BitmapFactory.decodeByteArray(att.data, 0, att.data.size)?.asImageBitmap()
                    }
                    if (bitmap != null) {
                        Image(
                            bitmap = bitmap,
                            contentDescription = att.name ?: "Image",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(RoundedCornerShape(10.dp))
                                .border(1.dp, colors.border, RoundedCornerShape(10.dp)),
                        )
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                            .border(1.dp, colors.border, RoundedCornerShape(10.dp))
                            .padding(4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        OpenCodeIcon(SFSymbol.Doc, contentDescription = null, size = 16.dp, tint = colors.secondaryText)
                        Text(
                            att.name ?: "File",
                            style = OpenCodeTextStyles.caption2,
                            color = colors.secondaryText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(2.dp)
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.68f))
                        .clickable(role = Role.Button) { onRemove(att.id) },
                    contentAlignment = Alignment.Center,
                ) {
                    OpenCodeIcon(SFSymbol.Xmark, contentDescription = "Remove", size = 10.dp, tint = Color.White)
                }
            }
        }
    }
}

@Composable
private fun BlockActionToolbar(
    isRecording: Boolean,
    canAddMoreMedia: Boolean,
    accentColor: Color,
    saveLabel: String,
    onPickPhotos: () -> Unit,
    onPickFiles: () -> Unit,
    onToggleDictation: () -> Unit,
    onSave: () -> Unit,
) {
    val colors = OpenCodeTheme.colors
    val micTint = if (isRecording) colors.danger else colors.secondaryText
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 36.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        BlockIconAction(
            symbol = SFSymbol.Photo,
            label = "Add photo",
            tint = if (canAddMoreMedia) colors.secondaryText else colors.tertiaryText,
            enabled = canAddMoreMedia,
            onClick = onPickPhotos,
        )
        BlockIconAction(
            symbol = SFSymbol.Doc,
            label = "Add file",
            tint = if (canAddMoreMedia) colors.secondaryText else colors.tertiaryText,
            enabled = canAddMoreMedia,
            onClick = onPickFiles,
        )
        BlockIconAction(
            symbol = if (isRecording) SFSymbol.MicFill else SFSymbol.Mic,
            label = if (isRecording) "Stop dictation" else "Voice dictation",
            tint = micTint,
            highlighted = isRecording,
            onClick = onToggleDictation,
        )
        if (isRecording) {
            Text(
                "Listening…",
                style = OpenCodeTextStyles.caption1.copy(fontWeight = FontWeight.Medium),
                color = colors.danger,
            )
        }
        Spacer(Modifier.weight(1f))
        Box(
            Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(accentColor.copy(alpha = 0.14f))
                .clickable(role = Role.Button, onClickLabel = saveLabel, onClick = onSave)
                .padding(horizontal = 12.dp, vertical = 6.dp)
                .semantics { contentDescription = saveLabel },
            contentAlignment = Alignment.Center,
        ) {
            OpenCodeIcon(SFSymbol.Checkmark, contentDescription = null, size = 16.dp, tint = accentColor)
        }
    }
}

@Composable
private fun BlockIconAction(
    symbol: SFSymbol,
    label: String,
    tint: Color,
    enabled: Boolean = true,
    highlighted: Boolean = false,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (highlighted) tint.copy(alpha = 0.14f) else Color.Transparent)
            .clickable(enabled = enabled, role = Role.Button, onClickLabel = label, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        OpenCodeIcon(symbol, contentDescription = null, size = 17.dp, tint = tint)
    }
}

@Composable
private fun CommentField(
    field: TextFieldState,
    placeholder: String,
    onSave: () -> Unit,
) {
    val colors = OpenCodeTheme.colors
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    Row(Modifier.heightIn(min = OpenCodeMinTapTarget), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f).padding(vertical = 4.dp)) {
            if (field.text.isEmpty()) {
                Text(placeholder, style = OpenCodeTextStyles.subheadline, color = colors.tertiaryText, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.clearAndSetSemantics {})
            }
            BasicTextField(
                state = field,
                textStyle = OpenCodeTextStyles.subheadline.copy(color = colors.text),
                cursorBrush = SolidColor(colors.accent),
                lineLimits = TextFieldLineLimits.MultiLine(minHeightInLines = 1, maxHeightInLines = 5),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                onKeyboardAction = { onSave() },
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focus)
                    // A hardware Enter saves, as desktop's does; Shift+Enter starts a new line.
                    .onPreviewKeyEvent { event ->
                        val saves = event.key == Key.Enter && !event.isShiftPressed
                        if (saves && event.type == KeyEventType.KeyDown) onSave()
                        saves
                    }
                    .semantics { contentDescription = placeholder },
            )
        }
    }
}

private fun joinDictatedText(base: String, partial: String): String {
    val cleanPartial = partial.trim()
    if (cleanPartial.isEmpty()) return base
    val trimmedBase = base.trimEnd()
    return if (trimmedBase.isEmpty()) cleanPartial else "$trimmedBase $cleanPartial"
}

private fun resolveUriDisplayName(context: Context, uri: Uri): String? {
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) {
            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0) return cursor.getString(idx)?.takeIf { it.isNotBlank() }
        }
    }
    return uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
}

private fun loadImageAttachment(context: Context, uri: Uri): OpenCodeOutgoingAttachment? {
    val rawBytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
    if (rawBytes.isEmpty() || rawBytes.size > MAX_BLOCK_ATTACHMENT_BYTES) return null
    val decoded = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size) ?: return null
    val longEdge = max(decoded.width, decoded.height)
    val scaled = if (longEdge > MAX_BLOCK_IMAGE_EDGE && longEdge > 0) {
        val ratio = MAX_BLOCK_IMAGE_EDGE.toFloat() / longEdge.toFloat()
        Bitmap.createScaledBitmap(
            decoded,
            (decoded.width * ratio).roundToInt().coerceAtLeast(1),
            (decoded.height * ratio).roundToInt().coerceAtLeast(1),
            true,
        )
    } else {
        decoded
    }
    val out = ByteArrayOutputStream()
    scaled.compress(Bitmap.CompressFormat.JPEG, 82, out)
    if (scaled !== decoded) scaled.recycle()
    decoded.recycle()
    val name = resolveUriDisplayName(context, uri) ?: "image.jpg"
    return OpenCodeOutgoingAttachment(
        data = out.toByteArray(),
        mime = "image/jpeg",
        name = name,
    )
}

private fun loadFileAttachment(context: Context, uri: Uri): OpenCodeOutgoingAttachment? {
    val mime = context.contentResolver.getType(uri)?.ifBlank { null } ?: "application/octet-stream"
    if (mime.startsWith("image/")) return loadImageAttachment(context, uri)
    val rawBytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
    if (rawBytes.isEmpty() || rawBytes.size > MAX_BLOCK_ATTACHMENT_BYTES) return null
    val name = resolveUriDisplayName(context, uri) ?: "attachment"
    return OpenCodeOutgoingAttachment(
        data = rawBytes,
        mime = mime,
        name = name,
    )
}

// In the composer's window the keys hear back first; overlay priority takes it before them.
@Composable
private fun CommentPanelBackHandler(enabled: Boolean, onBack: () -> Unit) {
    val activity = LocalContext.current.findActivity() ?: return
    val currentOnBack by rememberUpdatedState(onBack)
    DisposableEffect(activity, enabled) {
        if (!enabled) return@DisposableEffect onDispose { }
        val callback = OnBackInvokedCallback { currentOnBack() }
        activity.onBackInvokedDispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_OVERLAY, callback)
        onDispose { activity.onBackInvokedDispatcher.unregisterOnBackInvokedCallback(callback) }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
