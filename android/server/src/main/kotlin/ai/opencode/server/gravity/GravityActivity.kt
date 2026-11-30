package ai.opencode.server.gravity

import ai.opencode.core.dependencies.DependencyKey
import ai.opencode.server.OpenCodeServer
import ai.opencode.server.OpenCodeClientError
import ai.opencode.server.mgy.MgyOpenCodeClient

data class GravityActivityNode(
    val id: String,
    val parentID: String?,
    val title: String,
    val kind: String,
    val status: String,
    val detail: String = "",
)

data class GravityActivityGraph(
    val sessionID: String,
    val nodes: List<GravityActivityNode>,
    val hasSwarm: Boolean,
    val capturedAt: String,
)

class GravityActivityClient(val read: suspend (OpenCodeServer, String) -> GravityActivityGraph) {
    companion object Key : DependencyKey<GravityActivityClient> {
        override val liveValue: GravityActivityClient
            get() = GravityActivityClient { server, id -> MgyOpenCodeClient.activityGraph(server, id) }
        override val testValue = GravityActivityClient { _, _ -> throw OpenCodeClientError("Activity graph is not configured") }
    }
}
