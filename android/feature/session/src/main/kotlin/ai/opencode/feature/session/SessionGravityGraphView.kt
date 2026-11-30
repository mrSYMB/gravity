package ai.opencode.feature.session

import ai.opencode.core.store.observe
import ai.opencode.core.store.StoreOf
import ai.opencode.core.ui.*
import ai.opencode.server.gravity.GravityActivityGraph
import ai.opencode.server.gravity.GravityActivityNode
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.LifecycleResumeEffect

@Composable
internal fun SessionGravityGraph(store: StoreOf<SessionFeature.State, SessionFeature.Action>) {
    val panel by store.observe { it.gravityGraph }
    val currentID by store.observe { it.session?.id }
    val shown = panel ?: return
    LaunchedEffect(shown.sessionID, currentID) {
        if (shown.sessionID != currentID) store.send(SessionFeature.Action.GravityGraphClosed)
    }
    LifecycleResumeEffect(store) {
        store.send(SessionFeature.Action.GravityGraphRefresh)
        onPauseOrDispose { store.send(SessionFeature.Action.GravityGraphPaused) }
    }
    var selectedID by remember(shown.sessionID) { mutableStateOf<String?>(null) }
    val selected = shown.graph?.nodes?.firstOrNull { it.id == selectedID }
    Dialog(onDismissRequest = { store.send(SessionFeature.Action.GravityGraphClosed) },
        properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.safeDrawingPadding().padding(16.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(stringResource(R.string.gravity_graph_title), style = OpenCodeTextStyles.title2,
                        modifier = Modifier.weight(1f).padding(top = 10.dp))
                    TextButton(onClick = { store.send(SessionFeature.Action.GravityGraphRefresh) }) {
                        Text(stringResource(R.string.gravity_graph_refresh))
                    }
                    TextButton(onClick = { store.send(SessionFeature.Action.GravityGraphClosed) }) {
                        Text(stringResource(R.string.gravity_graph_close))
                    }
                }
                if (shown.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                shown.error?.let {
                    Text(it, color = OpenCodeTheme.colors.destructive, style = OpenCodeTextStyles.footnote,
                        modifier = Modifier.padding(vertical = 8.dp))
                }
                val graph = shown.graph
                if (graph != null) {
                    Text(stringResource(if (graph.hasSwarm) R.string.gravity_graph_swarm else R.string.gravity_graph_single),
                        style = OpenCodeTextStyles.footnote, color = OpenCodeTheme.colors.secondaryText,
                        modifier = Modifier.padding(vertical = 12.dp))
                    ActivityTree(graph, Modifier.weight(1f)) { selectedID = it.id }
                }
            }
        }
    }
    if (selected != null) OpenCodeAlertDialog(
        onDismissRequest = { selectedID = null },
        title = { Text(nodeTitle(selected)) },
        text = {
            Column(Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(nodeStatus(selected.status), color = nodeColor(selected.status))
                Text(selected.detail.ifBlank { stringResource(R.string.gravity_graph_no_detail) }, style = OpenCodeTextStyles.body)
            }
        },
        confirmButton = { TextButton(onClick = { selectedID = null }) { Text(stringResource(R.string.gravity_graph_close)) } },
    )
}

/** A bounded native tree. An event edge means recorded order, never an inferred dependency. */
@Composable
private fun ActivityTree(graph: GravityActivityGraph, modifier: Modifier, onChoose: (GravityActivityNode) -> Unit) {
    val nodes = graph.nodes.take(80)
    val index = remember(nodes) { nodes.mapIndexed { i, node -> node.id to i }.toMap() }
    val depth = remember(nodes) {
        nodes.associate { node ->
            var parent = node.parentID
            var level = 0
            val seen = mutableSetOf(node.id)
            while (parent != null && seen.add(parent) && level < 3) {
                level++
                parent = nodes.firstOrNull { it.id == parent }?.parentID
            }
            node.id to level
        }
    }
    val lineColor = OpenCodeTheme.colors.border
    Box(modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
        Box(Modifier.fillMaxWidth().height((nodes.size * 96).dp)) {
            Canvas(Modifier.matchParentSize()) {
                for (node in nodes) {
                    val parent = node.parentID?.let { index[it] } ?: continue
                    val row = index.getValue(node.id)
                    val x = (depth.getValue(node.id) * 20 + 4).dp.toPx()
                    val parentX = (depth.getValue(nodes[parent].id) * 20 + 4).dp.toPx()
                    val parentY = (parent * 96 + 70).dp.toPx()
                    val y = (row * 96 + 38).dp.toPx()
                    drawLine(lineColor, Offset(parentX, parentY), Offset(parentX + 8.dp.toPx(), parentY), 1.dp.toPx())
                    drawLine(lineColor, Offset(parentX, parentY), Offset(parentX, y), 1.dp.toPx())
                    drawLine(lineColor, Offset(parentX, y), Offset(x + 8.dp.toPx(), y), 1.dp.toPx())
                }
            }
            nodes.forEachIndexed { row, node ->
                val indent = (depth.getValue(node.id) * 20 + 12).dp
                Surface(
                    modifier = Modifier.offset(y = (row * 96).dp).padding(start = indent).fillMaxWidth().height(80.dp).clickable { onChoose(node) },
                    color = MaterialTheme.colorScheme.surface, shape = OpenCodeShape.control,
                    border = BorderStroke(1.dp, OpenCodeTheme.colors.border),
                ) {
                    Column(Modifier.padding(horizontal = 12.dp, vertical = 9.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(nodeTitle(node), style = OpenCodeTextStyles.headline, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(nodeStatus(node.status), color = nodeColor(node.status), style = OpenCodeTextStyles.footnote)

                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun nodeStatus(status: String): String = stringResource(when (status) {
    "running" -> R.string.gravity_graph_running
    "waiting" -> R.string.gravity_graph_waiting
    "error" -> R.string.gravity_graph_error
    "idle" -> R.string.gravity_graph_idle
    "cancelled" -> R.string.gravity_graph_cancelled
    "recorded" -> R.string.gravity_graph_recorded
    else -> R.string.gravity_graph_unknown
})

@Composable
private fun nodeColor(status: String): Color = when (status) {
    "running" -> if (OpenCodeTheme.colors.isDark) Color(0xFF30D158) else Color(0xFF248A3D)
    "waiting" -> if (OpenCodeTheme.colors.isDark) Color(0xFFFF9F0A) else Color(0xFFC93400)
    "error" -> OpenCodeTheme.colors.destructive
    else -> OpenCodeTheme.colors.secondaryText
}

@Composable
private fun nodeTitle(node: GravityActivityNode): String {
    if (node.kind != "event") return node.title
    val resource = when (node.title) {
        "user" -> R.string.gravity_graph_user_event
        "agent", "assistant" -> R.string.gravity_graph_agent_event
        "error" -> R.string.gravity_graph_error_event
        "event" -> R.string.gravity_graph_event
        else -> return node.title
    }
    return stringResource(resource)
}
