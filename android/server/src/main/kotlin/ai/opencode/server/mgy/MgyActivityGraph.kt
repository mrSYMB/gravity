package ai.opencode.server.mgy

import ai.opencode.server.gravity.GravityActivityGraph
import ai.opencode.server.gravity.GravityActivityNode
import kotlinx.serialization.Serializable

@Serializable
internal data class MgySwarmGraph(
    val coordinatorId: String = "",
    val members: List<MgySwarmGraphMember> = emptyList(),
)

@Serializable
internal data class MgySwarmGraphMember(
    val name: String = "",
    val conversationId: String = "",
    val model: String = "",
    val role: String = "",
    val status: String = "",
    val lastActivity: String = "",
)

/** Only explicit session ancestry, swarm membership and recorded event order become edges. */
internal fun buildActivityGraph(
    sessionID: String,
    summaries: Map<String, MgyTrajectorySummary>,
    messages: List<MgyMessage>,
    swarm: MgySwarmGraph?,
    capturedAt: String,
): GravityActivityGraph {
    val nodes = linkedMapOf<String, GravityActivityNode>()
    fun state(summary: MgyTrajectorySummary): String = when {
        summary.hasError -> "error"
        MgyMapping.isAttention(summary) -> "waiting"
        MgyMapping.isRunning(summary) -> "running"
        else -> "idle"
    }
    val root = summaries.getValue(sessionID)
    nodes[sessionID] = GravityActivityNode(sessionID, null, MgyMapping.sessionIdToTitle(sessionID, root), "session", state(root))
    // Traverse only proven parent links; cap the graph and guard cyclic or malformed ancestry.
    repeat(8) {
        for ((id, summary) in summaries) {
            val parent = summary.trajectoryMetadata?.parentConversationId ?: summary.parentConversationId
            if (id !in nodes && parent in nodes && nodes.size < 40) {
                nodes[id] = GravityActivityNode(id, parent, MgyMapping.sessionIdToTitle(id, summary), "agent", state(summary))
            }
        }
    }
    val coordinator = swarm?.coordinatorId?.takeIf { it.isNotBlank() }
    if (coordinator != null && coordinator !in nodes) {
        val summary = summaries[coordinator]
        val member = swarm?.members.orEmpty().firstOrNull { it.conversationId == coordinator }
        nodes[coordinator] = GravityActivityNode(coordinator, null,
            summary?.let { MgyMapping.sessionIdToTitle(coordinator, it) } ?: member?.name?.ifBlank { null } ?: coordinator,
            "agent", summary?.let(::state) ?: "unknown")
    }
    if (coordinator != null && coordinator != sessionID && swarm?.members.orEmpty().any { it.conversationId == sessionID }) {
        val parent = root.trajectoryMetadata?.parentConversationId ?: root.parentConversationId
        nodes[sessionID] = nodes.getValue(sessionID).copy(parentID = parent?.takeIf { it in nodes && it != sessionID } ?: coordinator)
    }
    for (member in swarm?.members.orEmpty().take(24)) {
        val id = member.conversationId.ifBlank { "member:${member.name}" }
        if (id == sessionID) continue
        val status = when (member.status) {
            "working" -> "running"
            "waiting", "stuck" -> "waiting"
            "error" -> "error"
            "killed" -> "cancelled"
            else -> "unknown"
        }
        nodes[id] = GravityActivityNode(id, if (id == coordinator) null else nodes[id]?.parentID ?: coordinator, member.name.ifBlank { id }, "agent", status,
            listOf(member.role, member.model, member.lastActivity).filter { it.isNotBlank() }.joinToString(" · ").take(1200))
    }
    var previous = sessionID
    val occurrences = mutableMapOf<String, Int>()
    for ((index, message) in messages.takeLast(12).withIndex()) {
        val tools = message.toolNames.ifEmpty { message.toolDetails.map { it.name } }
        val kind = if (tools.isNotEmpty()) "tool" else message.type.ifBlank { message.role }
        val base = message.id.ifBlank { "${message.stepIndex ?: index}" }
        val occurrence = occurrences.getOrDefault(base, 0)
        occurrences[base] = occurrence + 1
        val id = "event:$base:$occurrence"
        val title = tools.take(3).joinToString(", ").ifBlank { kind.ifBlank { "event" } }
        nodes[id] = GravityActivityNode(id, previous, title, "event", "recorded", (message.text.ifBlank { message.content }).take(1600))
        previous = id
    }
    val ordered = mutableListOf<GravityActivityNode>()
    val seen = mutableSetOf<String>()
    fun append(id: String) {
        if (!seen.add(id)) return
        val node = nodes[id] ?: return
        node.parentID?.let(::append)
        ordered.add(node)
    }
    nodes.keys.forEach(::append)
    return GravityActivityGraph(sessionID, ordered, swarm != null, capturedAt)
}
