package ai.opencode.feature.session

import ai.opencode.core.dependencies.dependency
import ai.opencode.core.store.Effect
import ai.opencode.core.store.Reduced
import ai.opencode.core.store.cancellable
import ai.opencode.server.OpenCodeClientError
import ai.opencode.server.gravity.GravityActivityClient
import ai.opencode.server.gravity.GravityActivityGraph
import kotlinx.coroutines.CancellationException
import kotlin.time.Duration.Companion.seconds

data class GravityGraphPanel(
    val sessionID: String,
    val graph: GravityActivityGraph? = null,
    val error: String? = null,
    val loading: Boolean = true,
)

internal fun SessionFeature.reduceGravity(state: SessionFeature.State, action: SessionFeature.Action): Reduced<SessionFeature.State, SessionFeature.Action>? = when (action) {
    SessionFeature.Action.GravityGraphOpened -> state.session?.id?.let {
        Reduced(state.copy(gravityGraph = GravityGraphPanel(it)))
    } ?: Reduced(state)
    SessionFeature.Action.GravityGraphClosed -> Reduced(state.copy(gravityGraph = null), Effect.cancel(SessionFeature.CancelID.GravityGraph))
    SessionFeature.Action.GravityGraphPaused -> Reduced(state, Effect.cancel(SessionFeature.CancelID.GravityGraph))
    SessionFeature.Action.GravityGraphRefresh -> {
        val panel = state.gravityGraph
        if (panel == null || panel.sessionID != state.session?.id) Reduced(state) else {
            val client = dependency(GravityActivityClient)
            val server = state.server
            val id = panel.sessionID
            val clock = clock
            Reduced(state.copy(gravityGraph = panel.copy(loading = true)), Effect.run<SessionFeature.Action> { send ->
                while (true) {
                    val result = try { Result.success(client.read(server, id)) }
                    catch (error: CancellationException) { throw error }
                    catch (error: OpenCodeClientError) { Result.failure(error) }
                    catch (_: Exception) { Result.failure(OpenCodeClientError("Couldn’t refresh activity")) }
                    send(SessionFeature.Action.GravityGraphResponse(id, result))
                    clock.sleep(2.seconds)
                }
            }.cancellable(SessionFeature.CancelID.GravityGraph, cancelInFlight = true))
        }
    }
    is SessionFeature.Action.GravityGraphResponse -> {
        val panel = state.gravityGraph
        if (panel?.sessionID != action.sessionID || state.session?.id != action.sessionID) Reduced(state) else {
            Reduced(state.copy(gravityGraph = panel.copy(graph = action.result.getOrNull() ?: panel.graph,
                error = action.result.exceptionOrNull()?.message, loading = false)))
        }
    }
    else -> null
}
