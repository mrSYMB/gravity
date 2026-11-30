package ai.opencode.feature.session

import ai.opencode.core.dependencies.dependency
import ai.opencode.core.store.*
import ai.opencode.core.strings.localized
import ai.opencode.server.OpenCodeClientError
import ai.opencode.server.gravity.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.seconds

internal suspend fun <T> remoteResult(block: suspend ()->T): Result<T> = try { Result.success(block()) } catch(e: CancellationException) {throw e} catch(e: Exception) {Result.failure(e)}
internal fun remoteError(error: Throwable?): String? = error?.let { localized(R.string.session_remote_failed, it.message?.take(300).orEmpty()) }
internal fun cleanupBrowser(state: GravityToolsState): Effect<SessionFeature.Action> {
    val view=state.browserView ?: return Effect.none()
    val client=dependency(GravityRemoteClient)
    return Effect.run {
        withContext(NonCancellable) {
            state.browserLease?.let { lease -> withTimeoutOrNull(4.seconds) { runCatching { client.browserRelease(state.server,view,lease) } } }
            withTimeoutOrNull(6.seconds) { runCatching { client.browserClose(state.server,view) } }
        }
    }
}
internal fun cancelTools(state: GravityToolsState) = Effect.cancel(listOf("load","operation","terminal","browser","diff").map { GravityToolEffect(state.generation,it) })
internal fun SessionFeature.reduceGravityTools(state: SessionFeature.State, action: SessionFeature.Action): Reduced<SessionFeature.State,SessionFeature.Action>? {
    if(action is SessionFeature.Action.GravityToolsOpened) {
        val id=state.session?.id ?: return Reduced(state)
        val next=state.gravityToolsGeneration+1
        val old=state.gravityTools
        return Reduced(state.copy(gravityToolsGeneration=next,gravityTools=GravityToolsState(next,state.server,id,action.screen)),
            old?.let { Effect.merge(cancelTools(it),cleanupBrowser(it)) } ?: Effect.none())
    }
    if(action==SessionFeature.Action.GravityToolsClosed) {
        val old=state.gravityTools ?: return Reduced(state)
        return Reduced(state.copy(gravityTools=null),Effect.merge(cancelTools(old),cleanupBrowser(old)))
    }
    val input=(action as? SessionFeature.Action.GravityTools)?.action ?: return null
    val client=dependency(GravityRemoteClient)
    val panel=state.gravityTools
    if(input is GravityToolsAction.BrowserOpened && (panel==null || panel.generation!=input.generation || panel.sessionID!=state.session?.id || panel.browserEpoch!=input.epoch || !panel.resumed)) {
        val view=input.result.getOrNull() ?: return Reduced(state)
        return Reduced(state,Effect.run { withContext(NonCancellable) { withTimeoutOrNull(8.seconds) { runCatching {client.browserClose(input.server,view)} } } })
    }
    if(input is GravityToolsAction.BrowserTaken && (panel==null || panel.generation!=input.generation || panel.sessionID!=state.session?.id || panel.browserEpoch!=input.epoch || panel.browserView?.id!=input.view.id || !panel.resumed)) {
        val lease=input.result.getOrNull() ?: return Reduced(state)
        return Reduced(state,Effect.run { withContext(NonCancellable) { withTimeoutOrNull(8.seconds) { runCatching {client.browserRelease(input.server,input.view,lease)} } } })
    }
    if(panel==null || panel.sessionID!=state.session?.id) return Reduced(state)
    fun result(panel: GravityToolsState, effect: Effect<SessionFeature.Action> = Effect.none()) = Reduced(state.copy(gravityTools=panel),effect)
    fun send(action: GravityToolsAction) = Effect.send<SessionFeature.Action>(SessionFeature.Action.GravityTools(action))
    val generation=panel.generation
    fun request(work: String="operation", block: suspend (Send<SessionFeature.Action>)->Unit) = Effect.run(operation=block).cancellable(GravityToolEffect(generation,work),cancelInFlight=true)
    when(input) {
        GravityToolsAction.Resume -> return result(panel.copy(resumed=true),send(GravityToolsAction.Refresh))
        GravityToolsAction.Pause -> return result(panel.copy(resumed=false,busy=false,loading=false,terminalConnected=false,browserView=null,browserLease=null,browserEpoch=panel.browserEpoch+1),Effect.merge(cancelTools(panel),cleanupBrowser(panel)))
        GravityToolsAction.Refresh -> {
            if(!panel.resumed || panel.busy) return result(panel)
            return result(panel.copy(loading=true,error=null),request("load") { out ->
                val data=remoteResult { when(panel.screen) {
                    GravityToolScreen.Terminal -> GravityToolsData.Terminals(client.terminals(panel.server))
                    GravityToolScreen.Git -> GravityToolsData.Git(client.git(panel.server,panel.sessionID))
                    GravityToolScreen.Browser -> GravityToolsData.Tabs(client.browserTabs(panel.server,panel.sessionID))
                } }
                out(SessionFeature.Action.GravityTools(GravityToolsAction.Loaded(generation,data)))
            })
        }
        is GravityToolsAction.Loaded -> {
            if(input.generation!=generation || !panel.resumed) return result(panel)
            val next=panel.copy(loading=false,error=remoteError(input.result.exceptionOrNull()))
            return when(val data=input.result.getOrNull()) {
                is GravityToolsData.Terminals -> result(next.copy(terminals=data.values),panel.terminalID?.takeIf {id->data.values.any {it.id==id}}?.let {send(GravityToolsAction.SelectTerminal(it))} ?: Effect.none())
                is GravityToolsData.Git -> result(next.copy(git=data.value,selectedPaths=next.selectedPaths.intersect(data.value.files.map {it.path}.toSet())))
                is GravityToolsData.Tabs -> result(next.copy(tabs=data.values))
                null -> result(next)
            }
        }
        else -> Unit
    }
    reduceGravityTerminal(panel,input)?.let { return result(it.state,it.effect) }
    reduceGravityGit(panel,input)?.let { return result(it.state,it.effect) }
    reduceGravityBrowser(panel,input)?.let { return result(it.state,it.effect) }
    return result(panel)
}
internal data class ToolReduced(val state: GravityToolsState,val effect: Effect<SessionFeature.Action> = Effect.none())
internal fun toolSend(action: GravityToolsAction) = Effect.send<SessionFeature.Action>(SessionFeature.Action.GravityTools(action))
internal fun toolRequest(state: GravityToolsState,work: String="operation",block: suspend (Send<SessionFeature.Action>)->Unit) = Effect.run(operation=block).cancellable(GravityToolEffect(state.generation,work),cancelInFlight=true)

internal suspend fun <T : Any> acquireRemote(
    acquire: suspend () -> T,
    dispose: suspend (T) -> Unit,
    transfer: suspend (Result<T>) -> Unit,
) {
    var owned: T? = null
    var transferred = false
    try {
        val result = withContext(NonCancellable) {
            withTimeoutOrNull(15.seconds) { remoteResult { acquire().also { owned = it } } }
                ?: Result.failure(OpenCodeClientError("Browser request timed out"))
        }
        currentCoroutineContext().ensureActive()
        transfer(result)
        currentCoroutineContext().ensureActive()
        transferred = true
    } finally {
        if (!transferred) owned?.let { resource ->
            withContext(NonCancellable) { withTimeoutOrNull(6.seconds) { runCatching { dispose(resource) } } }
        }
    }
}
