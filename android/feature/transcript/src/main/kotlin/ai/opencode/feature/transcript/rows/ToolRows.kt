package ai.opencode.feature.transcript.rows

import ai.opencode.core.motion.rememberReduceMotion
import ai.opencode.core.sharing.SharedKeys
import ai.opencode.core.sharing.shared
import ai.opencode.core.ui.GravityWorkingGlyphVisual
import ai.opencode.core.ui.OpenCodeIcon
import ai.opencode.core.ui.OpenCodeIconSize
import ai.opencode.core.ui.OpenCodeTextStyles
import ai.opencode.core.ui.OpenCodeTheme
import ai.opencode.core.ui.RollingNumber
import ai.opencode.core.ui.WorkingGlyphStyle
import ai.opencode.feature.media.AgentFileCards
import ai.opencode.feature.media.FileTypeIcons
import ai.opencode.feature.media.TranscriptImagePreview
import ai.opencode.feature.media.TranscriptMetrics
import ai.opencode.feature.transcript.InlineRowMetrics
import ai.opencode.feature.transcript.LocalTranscriptRowContext
import ai.opencode.feature.transcript.R
import ai.opencode.feature.transcript.TranscriptAction
import ai.opencode.feature.transcript.TranscriptDisclosureState
import ai.opencode.feature.transcript.TranscriptEntry
import ai.opencode.feature.transcript.TranscriptSubagent
import ai.opencode.feature.transcript.list.LocalTranscriptTimelinePaused
import ai.opencode.feature.transcript.markdown.ui.ArrivingText
import ai.opencode.feature.transcript.markdown.ui.BandClock
import ai.opencode.feature.transcript.markdown.ui.DisclosedContent
import ai.opencode.feature.transcript.markdown.ui.DisclosedTransition
import ai.opencode.feature.transcript.markdown.ui.LocalSessionLinks
import ai.opencode.feature.transcript.markdown.ui.MarkdownPresentation
import ai.opencode.feature.transcript.markdown.ui.PresentationOptions
import ai.opencode.feature.transcript.markdown.ui.TranscriptBand
import ai.opencode.feature.transcript.markdown.ui.currentMarkdownStyle
import ai.opencode.feature.transcript.markdown.ui.rememberLinkListener
import ai.opencode.feature.transcript.user.TranscriptDragPayload
import ai.opencode.feature.transcript.user.transcriptDragSource
import ai.opencode.feature.transcript.user.userBubbleInlineText
import ai.opencode.server.model.AgentDisplayName
import ai.opencode.server.model.OpenCodeQuestion
import ai.opencode.server.model.OpenCodeToolCall
import ai.opencode.server.model.OpenCodeTranscriptItem
import ai.opencode.server.model.TranscriptNoticeKind
import ai.opencode.server.model.nonEmpty
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Kind = TranscriptDisclosureState.Kind.Tools

private fun OpenCodeToolCall.isSubagent(): Boolean = name == "subagent" || name == "task"

private fun OpenCodeToolCall.isRunningOrStreaming(): Boolean =
    status == OpenCodeToolCall.Status.Running || status == OpenCodeToolCall.Status.Streaming

// Tool rows

/** iOS `toolView(id:call:)`: a lone subagent card or an answered question; other tools only show in groups. */
@Composable
internal fun ToolView(entry: TranscriptEntry, id: String, call: OpenCodeToolCall, subagents: Map<String, TranscriptSubagent>) {
    if (call.isSubagent()) {
        SubagentToolView(call, subagents)
    } else {
        val questions = call.questions ?: return
        InlineQuestionView(entry, id, call, questions)
    }
}

/**
 * iOS `subagentToolView`: like the desktop card, the glyph alone says this subagent is working;
 * the session's own “Working…” line stays the main run's. Opens the child when it's known.
 */
@Composable
internal fun SubagentToolView(call: OpenCodeToolCall, subagents: Map<String, TranscriptSubagent>, modifier: Modifier = Modifier) {
    val context = LocalTranscriptRowContext.current
    val colors = OpenCodeTheme.colors
    val childID = call.metadata["sessionID"]?.string
    val child = childID?.let { subagents[it] }
    val isKnown = child?.isKnown == true
    val name = AgentDisplayName.of(child?.agent ?: call.input.obj?.get("agent")?.string) ?: TranscriptNoticeKind.Source.Subagent.title
    val running = call.isRunningOrStreaming() || child?.isRunning == true
    val failed = call.status == OpenCodeToolCall.Status.Error
    val workingStyleId by remember { shared(SharedKeys.workingGlyphStyle).flow }.collectAsState()
    val timelinePaused = LocalTranscriptTimelinePaused.current
    val shape = RoundedCornerShape(TranscriptMetrics.cardCornerRadius)
    val failedLabel = stringResource(R.string.transcript_tool_failed)
    val runningLabel = stringResource(R.string.transcript_tool_running)
    val completedLabel = stringResource(R.string.transcript_tool_completed)
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = TranscriptMetrics.minimumHitSide)
            .clip(shape)
            .background(colors.userBubble)
            .clickable(enabled = isKnown, role = Role.Button, onClickLabel = if (isKnown) stringResource(R.string.transcript_subagent_open_click_label) else null) {
                if (childID != null) context.send(TranscriptAction.SubagentTapped(childID))
            }
            .semantics(mergeDescendants = true) {
                stateDescription = if (failed) failedLabel else if (running) runningLabel else completedLabel
            }
            .padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(Modifier.width(18.dp).heightIn(min = 20.dp), contentAlignment = Alignment.Center) {
            if (failed) {
                OpenCodeIcon("exclamationmark.circle.fill", contentDescription = null, size = 16.dp, tint = colors.danger)
            } else {
                GravityWorkingGlyphVisual(
                    style = WorkingGlyphStyle.fromId(workingStyleId),
                    animate = running && !timelinePaused,
                    modifier = Modifier
                        .size(18.dp)
                        .graphicsLayer { alpha = if (running) 1f else 0.72f }
                        .clearAndSetSemantics {},
                )
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(TranscriptMetrics.compact)) {
            Text(name, style = OpenCodeTextStyles.subheadline.copy(fontWeight = FontWeight.Medium), color = colors.text)
            (child?.title ?: call.input.obj?.get("description")?.string)?.let {
                Text(it, style = OpenCodeTextStyles.subheadline, color = colors.secondaryText)
            }
            if (failed) {
                Text(failedLabel, style = OpenCodeTextStyles.caption1.copy(fontWeight = FontWeight.Medium), color = colors.danger)
            }
        }
        if (isKnown) {
            OpenCodeIcon("chevron.right", contentDescription = null, Modifier.align(Alignment.CenterVertically), size = 14.dp, tint = colors.tertiaryText)
        }
    }
}

// Used N

/** The collapsed Used N header: “Used 12 tools”, or a red “· 1 failed” (iOS `InlineToolGroupHeaderLabel`). */
@Composable
private fun InlineToolGroupHeaderLabel(header: InlineToolGroupHeader, expanded: Boolean, modifier: Modifier = Modifier) {
    if (header.isGravityStyle) {
        GravityToolGroupHeaderLabel(header, expanded, modifier)
        return
    }
    val colors = OpenCodeTheme.colors
    val style = TranscriptFonts.metaFont().copy(fontFeatureSettings = "tnum")
    val failedCount = stringResource(R.string.transcript_tool_group_failed_count, header.failed)
    if (isAccessibilityTextSize()) {
        val text = buildAnnotatedString {
            header.workedFor?.let { withStyle(SpanStyle(color = colors.secondaryText)) { append("$it · ") } }
            withStyle(SpanStyle(color = colors.secondaryText)) { append(header.title) }
            if (header.failed > 0) withStyle(SpanStyle(color = colors.danger)) { append(" · $failedCount") }
            header.cue?.let { withStyle(SpanStyle(color = colors.secondaryText)) { append(" · $it") } }
        }
        Text(text, modifier, style = style)
    } else {
        // Top-aligned, not by baseline: the pieces share one style, so their baselines already
        // agree (RollingNumber's canvas rounds its ascender up, under a pixel). Baseline alignment
        // queried RollingNumber's alignment lines during measure while it swapped its subtree
        // (canvas ↔ crossfaded text on lifecycle and fit changes), which crashes compose-ui
        // 1.12.1 with "LayoutNode N not found in RectList" (b/549552303, fixed in 1.13.0-beta01;
        // found against a live server). Restore alignByBaseline once Compose is on 1.13.
        Row(modifier) {
            header.workedFor?.let {
                Text("$it · ", style = style, color = colors.secondaryText, maxLines = 1, softWrap = false)
            }
            header.plan?.let {
                StepProgressRing(
                    it.progress,
                    Modifier.align(Alignment.CenterVertically).padding(end = 6.dp),
                )
            }
            // RollingNumber falls back to plain text when it doesn't fit (iOS `ViewThatFits`).
            RollingNumber(header.title, style = style, color = colors.secondaryText)
            if (header.failed > 0) {
                RollingNumber(" · $failedCount", style = style, color = colors.danger)
            }
            header.cue?.let {
                Text(" · $it", style = style, color = colors.secondaryText, maxLines = 1, softWrap = false)
            }
            // The desktop's disclosure chevron.
            val reducedMotion = rememberReduceMotion()
            val rotation by animateFloatAsState(
                if (!reducedMotion && expanded) 90f else 0f,
                if (reducedMotion) snap() else DisclosureMotion.animation(expanded),
                label = "ToolGroupChevron",
            )
            OpenCodeIcon(
                if (reducedMotion && expanded) "chevron.down" else "chevron.right",
                contentDescription = null,
                modifier = Modifier.align(Alignment.CenterVertically).padding(start = 4.dp).graphicsLayer { rotationZ = rotation },
                size = 16.dp,
                tint = colors.tertiaryText,
            )
        }
    }
}

/** Antigravity Desktop-style tool group header: focus text + compact duration + chevron. */
@Composable
private fun GravityToolGroupHeaderLabel(header: InlineToolGroupHeader, expanded: Boolean, modifier: Modifier = Modifier) {
    val colors = OpenCodeTheme.colors
    val style = TranscriptFonts.metaFont().copy(fontFeatureSettings = "tnum")
    val failedCount = stringResource(R.string.transcript_tool_group_failed_count, header.failed)
    val unlimited = isAccessibilityTextSize()
    val reducedMotion = rememberReduceMotion()
    val timelinePaused = LocalTranscriptTimelinePaused.current
    var liveDuration by remember(header.startedAt, header.compactDuration, header.isRunning) { mutableStateOf<String?>(null) }
    LaunchedEffect(header.startedAt, header.compactDuration, header.isRunning, timelinePaused) {
        val start = header.startedAt
        if (header.compactDuration == null && header.isRunning && start != null && !timelinePaused) {
            while (true) {
                val elapsed = java.time.Duration.between(start, java.time.Instant.now())
                liveDuration = if (!elapsed.isNegative && elapsed.seconds > 0) formatCompactDuration(elapsed) else null
                kotlinx.coroutines.delay(1_000L)
            }
        }
    }
    val shownDuration = header.compactDuration ?: liveDuration
    val rotation by animateFloatAsState(
        if (!reducedMotion && expanded) 90f else 0f,
        if (reducedMotion) snap() else DisclosureMotion.animation(expanded),
        label = "GravityToolGroupChevron",
    )
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        header.plan?.let {
            StepProgressRing(
                it.progress,
                Modifier.padding(end = 6.dp),
            )
        }
        Text(
            header.focusText ?: header.title,
            Modifier.weight(1f, fill = false),
            style = style,
            color = colors.secondaryText,
            maxLines = if (unlimited) Int.MAX_VALUE else 2,
            overflow = TextOverflow.Ellipsis,
        )
        shownDuration?.let { dur ->
            Text(
                dur,
                Modifier.padding(start = 8.dp),
                style = style,
                color = colors.tertiaryText,
                maxLines = 1,
                softWrap = false,
            )
        }
        if (header.failed > 0) {
            Text(" · $failedCount", style = style, color = colors.danger, maxLines = 1, softWrap = false)
        }
        header.cue?.let {
            Text(" · $it", style = style, color = colors.secondaryText, maxLines = 1, softWrap = false)
        }
        OpenCodeIcon(
            if (reducedMotion && expanded) "chevron.down" else "chevron.right",
            contentDescription = null,
            modifier = Modifier.padding(start = 4.dp).graphicsLayer { rotationZ = rotation },
            size = 15.dp,
            tint = colors.tertiaryText,
        )
    }
}

/** The plan's progress at the group header, as desktop draws 4/4 steps. */
@Composable
private fun StepProgressRing(progress: Float, modifier: Modifier = Modifier) {
    val colors = OpenCodeTheme.colors
    val ratio = progress.coerceIn(0f, 1f)
    Canvas(modifier.size(14.dp)) {
        val stroke = 1.5.dp.toPx()
        val inset = stroke / 2
        val arcSize = Size(size.width - stroke, size.height - stroke)
        drawCircle(colors.border, radius = (size.minDimension - stroke) / 2, style = Stroke(stroke))
        if (ratio > 0f) {
            drawArc(
                colors.secondaryText,
                startAngle = -90f,
                sweepAngle = 360f * ratio,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(stroke),
            )
        }
    }
}

/** The turn's `update_steps` checklist, under the header that counts it. */
@Composable
private fun StepPlanChecklist(plan: InlineStepPlan, modifier: Modifier = Modifier) {
    val colors = OpenCodeTheme.colors
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .border(0.5.dp, colors.border, shape)
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        for (item in plan.items) {
            val (icon, tint) = when (item.status) {
                InlineStepPlan.Status.Done -> "checkmark.circle" to colors.secondaryText
                InlineStepPlan.Status.InProgress -> "circle.fill" to colors.accent
                InlineStepPlan.Status.Failed -> "xmark.circle" to colors.danger
                InlineStepPlan.Status.Skipped -> "minus.circle.fill" to colors.tertiaryText
                InlineStepPlan.Status.Pending -> "circle" to colors.tertiaryText
            }
            Row(
                Modifier.fillMaxWidth().heightIn(min = 30.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OpenCodeIcon(icon, contentDescription = null, size = 15.dp, tint = tint)
                Text(
                    item.title,
                    Modifier.weight(1f),
                    style = OpenCodeTextStyles.footnote.copy(fontSize = 14.sp, lineHeight = 20.sp),
                    color = if (item.status == InlineStepPlan.Status.Failed) colors.danger else colors.text,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * iOS `inlineToolGroupView`: “Used 12 tools”, opening to one row per tool on the band code and
 * tables use. Grouping, notices and counting are unchanged. [key] is the row's identity, so the
 * group stays open when a member joins ahead of its first one.
 */
@Composable
internal fun InlineToolGroupView(entry: TranscriptEntry, key: String, tools: List<OpenCodeTranscriptItem>, subagents: Map<String, TranscriptSubagent>) {
    val context = LocalTranscriptRowContext.current
    val disclosure = context.disclosure
    val isExpanded = disclosure.isOpen(TranscriptDisclosureState.Kind.ToolGroups, key)
    val images = entry.toolImageAttachments
    val header = InlineToolGroupHeader(tools)
    val plan = header.plan
    val rows = InlineToolRow.rows(tools)
    val expandedLabel = stringResource(R.string.transcript_expanded)
    val collapsedLabel = stringResource(R.string.transcript_collapsed)
    val toolImageLabel = stringResource(R.string.transcript_tool_image)
    Column {
        InlineToolGroupHeaderLabel(
            header,
            isExpanded,
            Modifier
                .fillMaxWidth()
                .rowHitTarget(
                    target = Modifier
                        .rowClickable {
                            disclosure.toggle(TranscriptDisclosureState.Kind.ToolGroups, key, entry.id, crossFades = true)
                        }
                        .clearAndSetSemantics {
                            contentDescription = header.spoken
                            stateDescription = if (isExpanded) expandedLabel else collapsedLabel
                            role = Role.Button
                            onClick { disclosure.toggle(TranscriptDisclosureState.Kind.ToolGroups, key, entry.id, crossFades = true); true }
                        },
                ),
        )
        if (images.isNotEmpty()) {
            ToolImageMosaic(images, Modifier.padding(top = TranscriptMetrics.clustered)) { id ->
                TranscriptImagePreview.fromAttachments(images, id, toolImageLabel, context.server)?.let { context.send(TranscriptAction.PreviewImage(it)) }
            }
        }
        val videos = entry.toolVideoReferences
        if (videos.isNotEmpty()) AgentFileCards(videos, onOpen = { context.send(TranscriptAction.OpenFile(it)) })
        if (header.isGravityStyle) {
            BandClock(isExpanded, Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth().padding(start = 2.dp, top = 4.dp, bottom = 4.dp)) {
                    plan?.let { StepPlanChecklist(it, Modifier.padding(bottom = TranscriptMetrics.clustered)) }
                    for (row in rows) InlineToolRowView(entry, row, subagents)
                    if (header.thinkingDuration != null || header.thinkingText != null) {
                        GravityThinkingFooterRow(entry, key, header)
                    }
                }
            }
        } else {
            DisclosedBand(isExpanded) {
                Column {
                    plan?.let { StepPlanChecklist(it, Modifier.padding(bottom = TranscriptMetrics.clustered)) }
                    for (row in rows) InlineToolRowView(entry, row, subagents)
                }
            }
        }
    }
}

/** Antigravity Desktop-style thinking footer row at the bottom of a tool activity block. */
@Composable
private fun GravityThinkingFooterRow(
    entry: TranscriptEntry,
    key: String,
    header: InlineToolGroupHeader,
) {
    val disclosure = LocalTranscriptRowContext.current.disclosure
    val colors = OpenCodeTheme.colors
    val thinkingKey = "$key-thinking"
    val thinkingText = header.thinkingText
    val canExpand = thinkingText != null
    val expanded = canExpand && disclosure.isOpen(Kind, thinkingKey)
    val label = if (header.isThinkingActive) {
        header.thinkingDuration?.let { "Thinking for $it" } ?: "Thinking"
    } else {
        header.thinkingDuration?.let { "Thought for $it" } ?: "Thought"
    }
    val reducedMotion = rememberReduceMotion()
    val rotation by animateFloatAsState(
        if (!reducedMotion && expanded) 90f else 0f,
        if (reducedMotion) snap() else DisclosureMotion.animation(expanded),
        label = "GravityThinkingChevron",
    )
    val style = OpenCodeTextStyles.subheadline
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                .then(
                    if (canExpand) {
                        Modifier.rowHitTarget(
                            top = 0.dp,
                            bottom = 0.dp,
                            target = Modifier.rowClickable(role = Role.Button) {
                                disclosure.toggle(Kind, thinkingKey, entry.id, crossFades = true)
                            },
                        )
                    } else {
                        Modifier
                    },
                )
                .padding(top = 6.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                label,
                Modifier.inlineRowPulse(header.isThinkingActive),
                style = style,
                color = if (header.isThinkingActive) colors.text else colors.secondaryText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (canExpand) {
                OpenCodeIcon(
                    if (reducedMotion && expanded) "chevron.down" else "chevron.right",
                    contentDescription = null,
                    modifier = Modifier.padding(start = 4.dp).graphicsLayer { rotationZ = rotation },
                    size = 12.dp,
                    tint = colors.tertiaryText,
                )
            }
        }
        if (thinkingText != null) {
            DisclosedContent(expanded) {
                val shape = RoundedCornerShape(10.dp)
                val bodyStyle = OpenCodeTextStyles.footnote
                val marked = remember(thinkingText) { userBubbleInlineText(thinkingText) }
                val containerModifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, bottom = 4.dp)
                    .clip(shape)
                    .background(colors.canvas)
                    .border(0.5.dp, colors.border, shape)
                    .padding(12.dp)
                SelectionContainer {
                    if (marked == null) {
                        Text(
                            thinkingText,
                            containerModifier,
                            style = bodyStyle,
                            color = colors.secondaryText,
                        )
                    } else {
                        val mdStyle = currentMarkdownStyle()
                        val density = LocalDensity.current
                        val targets = LocalSessionLinks.current.targets
                        val listener = rememberLinkListener()
                        val presented = remember(marked, targets, colors, density, mdStyle, bodyStyle) {
                            MarkdownPresentation.present(
                                marked,
                                PresentationOptions(
                                    foreground = colors.secondaryText,
                                    textSize = bodyStyle.fontSize,
                                    tonesBody = false,
                                ),
                                mdStyle,
                                targets,
                                density,
                                listener,
                                siteIcon = null,
                            )
                        }
                        ArrivingText(
                            presented,
                            emptyList(),
                            bodyStyle,
                            colors.secondaryText,
                            containerModifier,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun InlineToolRowView(entry: TranscriptEntry, row: InlineToolRow, subagents: Map<String, TranscriptSubagent>) {
    when (val kind = row.kind) {
        // The subagent card stays a card, in the band.
        is InlineToolRow.Kind.Tool if kind.call.isSubagent() ->
            SubagentToolView(kind.call, subagents, Modifier.padding(vertical = InlineRowMetrics.rowPadding))
        is InlineToolRow.Kind.Notice -> InlineRowLabel(row, Modifier.semantics(mergeDescendants = true) {})
        is InlineToolRow.Kind.Tool -> InlineRowDisclosure(entry, row, listOf(row.id to kind.call))
        is InlineToolRow.Kind.Reads -> InlineRowDisclosure(entry, row, row.memberIDs.zip(kind.calls))
    }
}

@Composable
private fun InlineRowDisclosure(entry: TranscriptEntry, row: InlineToolRow, bodies: List<Pair<String, OpenCodeToolCall>>) {
    val disclosure = LocalTranscriptRowContext.current.disclosure
    val expanded = disclosure.isOpen(Kind, row.id)
    val toggle = { disclosure.toggle(Kind, row.id, entry.id, crossFades = true) }
    val failedLabel = stringResource(R.string.transcript_tool_failed)
    val runningLabel = stringResource(R.string.transcript_tool_running)
    val expandedLabel = stringResource(R.string.transcript_expanded)
    val collapsedLabel = stringResource(R.string.transcript_collapsed)
    var detailFits by remember(row.id) { mutableStateOf(true) }
    Column {
        InlineRowLabel(
            row,
            Modifier
                .rowHitTarget(
                    top = 0.dp,
                    bottom = 0.dp,
                    target = Modifier.rowClickable(
                        role = Role.Button,
                        onClickLabel = if (expanded) stringResource(R.string.transcript_tool_hide_click_label) else stringResource(R.string.transcript_tool_show_click_label),
                        onClick = toggle,
                    ),
                )
                .semantics(mergeDescendants = true) {
                    stateDescription = listOfNotNull(
                        if (row.isFailed) failedLabel else if (row.isRunning) runningLabel else null,
                        if (expanded) expandedLabel else collapsedLabel,
                    ).joinToString(", ")
                },
            expanded = expanded,
            onDetailFits = { detailFits = it },
        )
        DisclosedContent(expanded) {
            Column(Modifier.padding(top = TranscriptMetrics.compact), verticalArrangement = Arrangement.spacedBy(TranscriptMetrics.clustered)) {
                val headerDetail = if (bodies.size == 1 && detailFits) {
                    if (row.isGravityStyle) row.gravityDetail ?: row.detail else row.detail
                } else {
                    null
                }
                for ((id, call) in bodies) ToolBody(entry, id, call, headerDetail)
            }
        }
    }
}

/**
 * The desktop's tool row (`basic-tool.css`): a faint tool glyph, a medium-weight name and a muted
 * detail; only commands are mono, and only failures are marked, in red.
 */
@Composable
private fun InlineRowLabel(
    row: InlineToolRow,
    modifier: Modifier = Modifier,
    expanded: Boolean = false,
    onDetailFits: (Boolean) -> Unit = {},
) {
    if (row.isGravityStyle) {
        GravityInlineRowLabel(row, expanded, modifier, onDetailFits)
        return
    }
    val colors = OpenCodeTheme.colors
    val style = OpenCodeTextStyles.subheadline
    Row(
        modifier.fillMaxWidth().padding(vertical = InlineRowMetrics.rowPadding),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(Modifier.height(with(LocalDensity.current) { style.lineHeight.toDp() }), contentAlignment = Alignment.Center) {
            if (row.detailIsCommand) {
                GravityShellToolGlyph(
                    isRunning = row.isRunning,
                    isFailed = row.isFailed,
                    modifier = Modifier.size(width = 20.dp, height = 16.dp),
                )
            } else {
                OpenCodeIcon(
                    toolGlyph(row),
                    contentDescription = null,
                    size = 16.dp,
                    tint = if (row.isFailed) colors.danger else colors.tertiaryText,
                )
            }
        }
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            InlineRowText(row, style, onDetailFits)
        }
    }
}

/** Antigravity Desktop-style borderless inline tool row (file, command, or other). */
@Composable
private fun GravityInlineRowLabel(
    row: InlineToolRow,
    expanded: Boolean,
    modifier: Modifier = Modifier,
    onDetailFits: (Boolean) -> Unit = {},
) {
    val colors = OpenCodeTheme.colors
    val style = OpenCodeTextStyles.subheadline
    val unlimited = isAccessibilityTextSize()
    val deniedLabel = stringResource(R.string.transcript_tool_denied)
    val reducedMotion = rememberReduceMotion()

    if (row.isGravityFileRow) {
        val fileName = row.gravityFileName!!
        Row(
            modifier.fillMaxWidth().padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            row.gravityPrefix?.let { prefix ->
                Text(
                    prefix,
                    Modifier.inlineRowPulse(row.isRunning),
                    style = style,
                    color = if (row.isFailed) colors.danger else colors.secondaryText,
                    maxLines = 1,
                    softWrap = false,
                )
            }
            Image(
                painter = painterResource(FileTypeIcons.drawableOrDocument(fileName)),
                contentDescription = null,
                modifier = Modifier.size(15.dp),
            )
            Text(
                buildAnnotatedString {
                    withStyle(SpanStyle(color = if (row.isFailed) colors.danger else colors.text.copy(alpha = 0.88f))) {
                        append(fileName)
                    }
                    row.gravityLineRange?.let { range ->
                        withStyle(SpanStyle(color = colors.tertiaryText)) {
                            append(" $range")
                        }
                    }
                    if (row.gravityAdditions > 0) {
                        withStyle(SpanStyle(color = colors.diffAddedText)) {
                            append(" +${row.gravityAdditions}")
                        }
                    }
                    if (row.gravityDeletions > 0) {
                        withStyle(SpanStyle(color = colors.danger)) {
                            append(" -${row.gravityDeletions}")
                        }
                    }
                    if (row.isDenied) {
                        withStyle(SpanStyle(color = colors.secondaryText)) {
                            append(" · $deniedLabel")
                        }
                    }
                },
                Modifier.weight(1f, fill = false),
                style = style,
                maxLines = if (unlimited) Int.MAX_VALUE else 1,
                overflow = TextOverflow.Ellipsis,
                onTextLayout = { onDetailFits(!it.hasVisualOverflow) },
            )
        }
        return
    }

    val rotation by animateFloatAsState(
        if (!reducedMotion && expanded) 90f else 0f,
        if (reducedMotion) snap() else DisclosureMotion.animation(expanded),
        label = "GravityRowChevron",
    )

    if (row.gravityKind == "terminal") {
        Row(
            modifier.fillMaxWidth().padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                buildAnnotatedString {
                    row.gravityPrefix?.let { prefix ->
                        withStyle(SpanStyle(color = if (row.isFailed) colors.danger else colors.secondaryText)) {
                            append("$prefix ")
                        }
                    }
                    row.gravityDetail?.let { detail ->
                        withStyle(SpanStyle(color = if (row.isFailed) colors.danger else colors.text.copy(alpha = 0.84f))) {
                            append(detail)
                        }
                    }
                    row.gravityExitCode?.let { code ->
                        withStyle(SpanStyle(color = colors.tertiaryText)) {
                            append(" · Exited with code $code")
                        }
                    }
                    if (row.isDenied) {
                        withStyle(SpanStyle(color = colors.secondaryText)) {
                            append(" · $deniedLabel")
                        }
                    }
                },
                Modifier.weight(1f, fill = false).inlineRowPulse(row.isRunning),
                style = style,
                maxLines = if (unlimited) Int.MAX_VALUE else 1,
                overflow = TextOverflow.Ellipsis,
                onTextLayout = { onDetailFits(!it.hasVisualOverflow) },
            )
            OpenCodeIcon(
                if (reducedMotion && expanded) "chevron.down" else "chevron.right",
                contentDescription = null,
                modifier = Modifier.padding(start = 4.dp).graphicsLayer { rotationZ = rotation },
                size = 12.dp,
                tint = colors.tertiaryText,
            )
        }
        return
    }

    Row(
        modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val lead = row.gravityPrefix ?: row.name
        Text(
            buildAnnotatedString {
                withStyle(SpanStyle(color = if (row.isFailed) colors.danger else colors.secondaryText)) {
                    append(lead)
                }
                row.gravityDetail?.let { detail ->
                    withStyle(SpanStyle(color = if (row.isFailed) colors.danger else colors.text.copy(alpha = 0.84f))) {
                        append(" $detail")
                    }
                }
                if (row.gravityNumResults > 0) {
                    withStyle(SpanStyle(color = colors.tertiaryText)) {
                        append(" · ${row.gravityNumResults} results")
                    }
                }
                if (row.isDenied) {
                    withStyle(SpanStyle(color = colors.secondaryText)) {
                        append(" · $deniedLabel")
                    }
                }
            },
            Modifier.weight(1f, fill = false).inlineRowPulse(row.isRunning),
            style = style,
            maxLines = if (unlimited) Int.MAX_VALUE else 1,
            overflow = TextOverflow.Ellipsis,
            onTextLayout = { onDetailFits(!it.hasVisualOverflow) },
        )
        OpenCodeIcon(
            if (reducedMotion && expanded) "chevron.down" else "chevron.right",
            contentDescription = null,
            modifier = Modifier.padding(start = 4.dp).graphicsLayer { rotationZ = rotation },
            size = 12.dp,
            tint = colors.tertiaryText,
        )
    }
}

private val ShellWarmGlyph = Color(0xFFFFC68A)
private val ShellCreamGlyph = Color(0xFFF5F0E8)
private val ShellCyanGlyph = Color(0xFF7DD6F5)

/** 7x5 dot-matrix `>_` glyph for Shell tool cards in the Gravity spectrum. */
@Composable
private fun GravityShellToolGlyph(
    isRunning: Boolean,
    isFailed: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = OpenCodeTheme.colors
    val reduceMotion = rememberReduceMotion()
    val pulseState = if (isRunning && !reduceMotion) {
        rememberInfiniteTransition(label = "shellToolGlyph").animateFloat(
            initialValue = 0.38f,
            targetValue = 1.0f,
            animationSpec = infiniteRepeatable(tween(650, easing = LinearEasing), RepeatMode.Reverse),
            label = "shellCursorPulse",
        )
    } else {
        remember { mutableStateOf(if (isRunning) 1f else 0.72f) }
    }
    val dimAlpha = if (isRunning) 0.14f else 0.08f
    val promptAlpha = if (isRunning) 0.96f else 0.76f
    Canvas(modifier.clearAndSetSemantics {}) {
        val cols = 7
        val rows = 5
        val pitchX = size.width / cols
        val pitchY = size.height / rows
        val radius = minOf(pitchX, pitchY) * 0.33f
        val originX = (size.width - (cols - 1) * pitchX) / 2f
        val originY = (size.height - (rows - 1) * pitchY) / 2f
        val dimColor = colors.text.copy(alpha = dimAlpha)
        val cursorAlpha = pulseState.value

        for (r in 0 until rows) {
            for (c in 0 until cols) {
                val center = Offset(originX + c * pitchX, originY + r * pitchY)
                drawCircle(color = dimColor, radius = radius * 0.88f, center = center)
                val isChevron = (c == 0 && (r == 0 || r == 4)) ||
                    (c == 1 && (r == 1 || r == 3)) ||
                    (c == 2 && r == 2)
                val isCursor = r == 4 && (c == 4 || c == 5)
                if (isChevron || isCursor) {
                    val tint = when {
                        isFailed -> colors.danger
                        isCursor -> ShellCyanGlyph
                        c == 0 -> ShellWarmGlyph
                        c == 1 -> ShellCreamGlyph
                        else -> ShellCyanGlyph
                    }
                    val alpha = if (isCursor) cursorAlpha else promptAlpha
                    if (isRunning && !isFailed) {
                        drawCircle(color = tint.copy(alpha = 0.25f * alpha), radius = radius * 1.9f, center = center)
                    }
                    drawCircle(color = tint.copy(alpha = alpha), radius = radius, center = center)
                }
            }
        }
    }
}

/** The tool's glyph, by name (the desktop shows one per tool kind). */
private fun toolGlyph(row: InlineToolRow): String {
    if (row.detailIsCommand) return "terminal"
    if (row.kind is InlineToolRow.Kind.Reads) return "doc.text"
    val name = row.name.lowercase()
    return when {
        // Before "write": todowrite.
        "todo" in name -> "checklist"
        "read" in name -> "doc.text"
        "write" in name -> "doc"
        "edit" in name || "patch" in name -> "pencil"
        "grep" in name || "glob" in name || "search" in name || "find" in name || "list" in name -> "magnifyingglass"
        "fetch" in name || "web" in name -> "globe"
        else -> "hammer.fill"
    }
}

@Composable
private fun RowScope.InlineRowText(row: InlineToolRow, style: TextStyle, onDetailFits: (Boolean) -> Unit) {
    val colors = OpenCodeTheme.colors
    run {
        Text(
            row.name,
            Modifier.alignByBaseline().inlineRowPulse(row.isRunning),
            style = style.copy(fontWeight = FontWeight.Medium),
            color = if (row.isFailed) colors.danger else colors.text,
        )
        val detail = row.detail
        if (detail != null) {
            val unlimited = isAccessibilityTextSize()
            Text(
                detail,
                Modifier.alignByBaseline().weight(1f, fill = false),
                style = if (row.detailIsCommand) TranscriptFonts.toolFont else style,
                color = if (row.isFailed) colors.danger else colors.secondaryText,
                maxLines = if (unlimited) Int.MAX_VALUE else 1,
                overflow = TextOverflow.Ellipsis,
                onTextLayout = { onDetailFits(!it.hasVisualOverflow) },
            )
        }
        // Denying is an answer, not a failure.
        if (row.isDenied) Text(stringResource(R.string.transcript_tool_denied), Modifier.alignByBaseline(), style = style, color = colors.secondaryText)
    }
}

/** iOS `foldedOutputLines`: long output folds after a screenful. */
private const val foldedOutputLines = 10

/**
 * The desktop app's console block (iOS `toolBody`): what ran (command or readable arguments)
 * above a hairline, then the wrapped result. Long output folds after a screenful. Never raw JSON:
 * scalars read as text, structures as compact JSON per argument.
 */
@Composable
private fun ToolBody(entry: TranscriptEntry, id: String, call: OpenCodeToolCall, headerDetail: String? = null) {
    val context = LocalTranscriptRowContext.current
    val colors = OpenCodeTheme.colors
    val shellCommand = if (call.isShell) call.input.obj?.get("command")?.string?.nonEmpty else null
    val command = if (shellCommand == headerDetail) null else shellCommand
    val cwd = call.input.obj?.get("cwd")?.string?.trim()?.trimEnd('\\', '/')?.nonEmpty
    val arguments = call.arguments.filter { (key, value) -> key != "cwd" && value != headerDetail }
    val output = call.output.joinToString("\n").trim('\n', '\r')
    val shape = RoundedCornerShape(10.dp)
    val hasInput = command != null || arguments.isNotEmpty()
    Column(
        Modifier
            .padding(end = TranscriptMetrics.compact, bottom = TranscriptMetrics.clustered)
            .fillMaxWidth()
            .clip(shape)
            // Desktop's terminal card: the page fill inside a hairline, not a nested band.
            .background(colors.canvas)
            .border(0.5.dp, colors.border, shape),
    ) {
        if (hasInput) {
            SelectionContainer {
                Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(TranscriptMetrics.compact)) {
                    if (command != null) CommandCode(cwd, command)
                    for ((key, value) in arguments) {
                        Text(
                            buildAnnotatedString {
                                withStyle(SpanStyle(color = colors.secondaryText)) { append("$key  ") }
                                withStyle(SpanStyle(color = colors.text)) { append(value) }
                            },
                            style = TranscriptFonts.toolFont,
                        )
                    }
                }
            }
        }
        val showsError = call.error != null && (call.decline == null || call.declineReason != null)
        if (output.isNotEmpty() || showsError) {
            if (hasInput) HorizontalDivider(thickness = 0.5.dp, color = colors.border)
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(TranscriptMetrics.standard),
                verticalArrangement = Arrangement.spacedBy(TranscriptMetrics.clustered),
            ) {
                if (output.isNotEmpty()) {
                    val outputKey = "$id-output"
                    val showsAllOutput = context.disclosure.isOpen(Kind, outputKey)
                    val outputLines = output.split("\n").size
                    SelectionContainer {
                        WrappedCode(output, colors.text, maxLines = if (showsAllOutput) Int.MAX_VALUE else foldedOutputLines)
                    }
                    if (outputLines > foldedOutputLines) {
                        Box(
                            Modifier
                                .heightIn(min = TranscriptMetrics.minimumHitSide)
                                .rowHitTarget(top = 0.dp, bottom = 0.dp, target = Modifier.rowClickable { context.disclosure.toggle(Kind, outputKey, entry.id) }),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            Text(
                                if (showsAllOutput) stringResource(R.string.transcript_show_less) else pluralStringResource(R.plurals.transcript_tool_output_show_all, outputLines, outputLines),
                                style = OpenCodeTextStyles.footnote.copy(fontWeight = FontWeight.Medium),
                                color = colors.secondaryText,
                            )
                        }
                    }
                }
                if (call.decline != null) {
                    call.declineReason?.let { reason ->
                        SelectionContainer { Text(reason, style = TranscriptFonts.toolFont, color = colors.secondaryText) }
                    }
                } else {
                    call.error?.let { error ->
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OpenCodeIcon("exclamationmark.circle.fill", contentDescription = null, Modifier.padding(top = 1.dp), size = 14.dp, tint = colors.danger)
                            SelectionContainer { Text(error, style = TranscriptFonts.toolFont, color = colors.danger) }
                        }
                    }
                }
            }
        }
        val file = call.fileReference
        if (file != null && !call.isRunningOrStreaming()) {
            HorizontalDivider(thickness = 0.5.dp, color = colors.border)
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = TranscriptMetrics.minimumHitSide)
                    .transcriptDragSource(
                        TranscriptDragPayload.AgentFile(file, context.server, context.directory),
                        cornerRadius = TranscriptMetrics.controlCornerRadius,
                    )
                    .clickable(role = Role.Button) { context.send(TranscriptAction.OpenFile(file)) }
                    .padding(horizontal = TranscriptMetrics.standard),
                horizontalArrangement = Arrangement.spacedBy(TranscriptMetrics.clustered),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val name = file.name
                val style = OpenCodeTextStyles.footnote.copy(fontWeight = FontWeight.Medium)
                OpenCodeIcon(file.symbolName, contentDescription = null, size = OpenCodeIconSize.small, tint = colors.secondaryText)
                Text(stringResource(R.string.transcript_open_named, name), Modifier.weight(1f), style = style, color = colors.text, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
                OpenCodeIcon("chevron.right", contentDescription = null, size = 14.dp, tint = colors.tertiaryText)
            }
        }
    }
}

@Composable
private fun WrappedCode(text: String, color: Color, maxLines: Int = Int.MAX_VALUE) {
    Text(text, Modifier.fillMaxWidth(), style = TranscriptFonts.toolFont, color = color, maxLines = maxLines, overflow = TextOverflow.Clip)
}

/** Desktop's prompt line: the cwd stays muted, the command is primary text. */
@Composable
private fun CommandCode(cwd: String?, command: String) {
    val colors = OpenCodeTheme.colors
    val text = buildAnnotatedString {
        if (cwd != null) withStyle(SpanStyle(color = colors.tertiaryText)) { append("$cwd> ") }
        withStyle(SpanStyle(color = colors.text)) { append(command) }
    }
    Text(text, Modifier.fillMaxWidth(), style = TranscriptFonts.toolFont)
}

// Answered questions

/**
 * iOS `inlineQuestionView`: “Reply to Maya · Send it”, opening to the draft or question as a muted
 * quote and the options as offered, yours primary with a ✓. The answer leaves the header as it
 * opens, so it shows once.
 */
@Composable
private fun InlineQuestionView(entry: TranscriptEntry, id: String, call: OpenCodeToolCall, questions: List<OpenCodeQuestion>) {
    val disclosure = LocalTranscriptRowContext.current.disclosure
    val colors = OpenCodeTheme.colors
    val expanded = disclosure.isOpen(Kind, id)
    val summary = QuestionRowSummary(questions, call)
    val (lead, value) = summary.parts
    val lines = InlineQuestion.lines(questions, InlineQuestion.options(call), call.questionAnswers, summary.decline != null, summary.reason)
    val toggle = { disclosure.toggle(Kind, id, entry.id, crossFades = true) }
    val style = TranscriptFonts.metaFont()
    val expandedLabel = stringResource(R.string.transcript_expanded)
    val collapsedLabel = stringResource(R.string.transcript_collapsed)
    val hideQuestionLabel = stringResource(R.string.transcript_question_hide_click_label)
    val showQuestionLabel = stringResource(R.string.transcript_question_show_click_label)
    Column {
        val target = Modifier
            .rowClickable(onClick = toggle)
            .clearAndSetSemantics {
                contentDescription = summary.spoken
                stateDescription = if (expanded) expandedLabel else collapsedLabel
                role = Role.Button
                onClick(if (expanded) hideQuestionLabel else showQuestionLabel) { toggle(); true }
            }
        val headerModifier = Modifier.fillMaxWidth().rowHitTarget(target = target)
        if (isAccessibilityTextSize()) {
            Text(
                buildAnnotatedString {
                    withStyle(SpanStyle(color = colors.secondaryText)) { append(lead) }
                    if (!expanded && value != null) withStyle(SpanStyle(color = colors.text)) { append(" · $value") }
                },
                headerModifier,
                style = style,
            )
        } else {
            // Top-aligned (one style, so the baselines agree): baseline alignment while
            // AnimatedVisibility adds or drops its text crashes compose-ui 1.12.1 (b/549552303;
            // see InlineToolGroupHeaderLabel).
            Row(headerModifier) {
                Text(lead, style = style, color = colors.secondaryText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (value != null) {
                    AnimatedVisibility(!expanded, Modifier.weight(1f, fill = false), enter = DisclosedTransition.enter, exit = DisclosedTransition.exit) {
                        Text(" · $value", style = style, color = colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        DisclosedBand(expanded) {
            Column {
                for (line in lines) InlineQuestionLine(line)
            }
        }
    }
}

@Composable
private fun InlineQuestionLine(line: InlineQuestion.Line) {
    val colors = OpenCodeTheme.colors
    val color = when (line.kind) {
        InlineQuestion.Line.Kind.Chosen, InlineQuestion.Line.Kind.Decision -> colors.text
        InlineQuestion.Line.Kind.Header, InlineQuestion.Line.Kind.Prompt, InlineQuestion.Line.Kind.Note -> colors.secondaryText
        InlineQuestion.Line.Kind.Unchosen -> colors.tertiaryText
    }
    Row(
        Modifier.fillMaxWidth().padding(vertical = InlineRowMetrics.rowPadding).semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        SelectionContainer(Modifier.alignByBaseline().weight(1f, fill = false)) {
            Text(
                line.text,
                style = if (line.kind == InlineQuestion.Line.Kind.Header) {
                    OpenCodeTextStyles.caption1.copy(fontWeight = FontWeight.SemiBold)
                } else {
                    OpenCodeTextStyles.subheadline
                },
                color = color,
            )
        }
        if (line.kind == InlineQuestion.Line.Kind.Chosen) {
            OpenCodeIcon("checkmark", contentDescription = stringResource(R.string.transcript_question_chosen_description), Modifier.align(Alignment.CenterVertically).size(12.dp), size = 12.dp, tint = colors.secondaryText)
        }
    }
}

// Bands

/**
 * An opened Used N group's or answered question's band: helper B's [TranscriptBand] on the
 * row's own disclosure spring ([BandClock]), drawn below the row while it closes.
 */
@Composable
private fun DisclosedBand(isOpen: Boolean, content: @Composable () -> Unit) {
    BandClock(isOpen, Modifier.fillMaxWidth()) {
        TranscriptBand(verticalPadding = InlineRowMetrics.bandPadding) { Column { content() } }
    }
}
