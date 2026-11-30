package ai.opencode.feature.session

import ai.opencode.core.dependencies.dependency
import ai.opencode.core.dependencies.DateClient
import ai.opencode.core.dependencies.Clock
import ai.opencode.core.store.*
import ai.opencode.server.gravity.*
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.seconds

internal fun reduceGravityBrowser(state: GravityToolsState, action: GravityToolsAction): ToolReduced? {
    val client=dependency(GravityRemoteClient)
    val generation=state.generation
    fun changed(state: GravityToolsState,effect: Effect<SessionFeature.Action> = Effect.none())=ToolReduced(state,effect)
    fun release(view: GravityBrowserView,lease: GravityBrowserLease)=Effect.run<SessionFeature.Action> { withContext(NonCancellable) {withTimeoutOrNull(8.seconds) {runCatching {client.browserRelease(state.server,view,lease)}}} }
    return when(action) {
        is GravityToolsAction.BrowserURL -> changed(state.copy(browserURL=action.value.take(4096)))
        is GravityToolsAction.BrowserText -> changed(state.copy(browserText=action.value.take(16000)))
        is GravityToolsAction.SelectTab -> {
            if(state.busy || !state.resumed) return changed(state)
            changed(state.copy(busy=true,error=null,frame=null,browserView=null,browserLease=null,browserEpoch=state.browserEpoch+1),Effect.merge(Effect.cancel(GravityToolEffect(generation,"browser")),cleanupBrowser(state),toolRequest(state) {out ->
                acquireRemote(
                    acquire={client.browserOpen(state.server,state.sessionID,action.id)},
                    dispose={client.browserClose(state.server,it)},
                    transfer={out(SessionFeature.Action.GravityTools(GravityToolsAction.BrowserOpened(generation,state.browserEpoch+1,state.server,it)))},
                )
            }))
        }
        is GravityToolsAction.BrowserOpened -> {
            if(action.generation!=generation || action.epoch!=state.browserEpoch || !state.resumed) return changed(state)
            val view=action.result.getOrNull()
            val clock=dependency(Clock)
            val effect=view?.let {toolRequest(state,"browser") {out ->
                var count=0
                while(true) {
                    val frame=remoteResult {client.browserFrame(state.server,view)}
                    out(SessionFeature.Action.GravityTools(GravityToolsAction.BrowserFrame(generation,action.epoch,view.id,frame)))
                    if(++count%20==0) remoteResult {client.browserRenew(state.server,view)}
                    clock.sleep(1.seconds)
                }
            }} ?: Effect.none()
            changed(state.copy(busy=false,error=remoteError(action.result.exceptionOrNull()),browserView=view,browserURL=view?.tab?.url.orEmpty()),effect)
        }
        is GravityToolsAction.BrowserFrame -> {
            if(action.generation!=generation || action.epoch!=state.browserEpoch || state.browserView?.id!=action.viewID || !state.resumed) return changed(state)
            val expired=state.browserLease?.let {it.expiresAt>0 && it.expiresAt<=dependency(DateClient).now().toEpochMilli()} ?: false
            val frame=action.result.getOrNull()
            changed(state.copy(frame=frame ?: state.frame,error=remoteError(action.result.exceptionOrNull()),browserLease=if(expired)null else state.browserLease,
                browserView=if(frame!=null) state.browserView?.let {it.copy(tab=it.tab.copy(width=frame.width,height=frame.height))} else state.browserView))
        }
        GravityToolsAction.TakeBrowser -> {
            val view=state.browserView ?: return changed(state)
            if(state.busy || !state.resumed) return changed(state)
            changed(state.copy(busy=true,error=null),toolRequest(state) {out ->
                acquireRemote(
                    acquire={client.browserTake(state.server,view)},
                    dispose={client.browserRelease(state.server,view,it)},
                    transfer={out(SessionFeature.Action.GravityTools(GravityToolsAction.BrowserTaken(generation,state.browserEpoch,state.server,view,it)))},
                )
            })
        }
        is GravityToolsAction.BrowserTaken -> if(action.generation!=generation || action.epoch!=state.browserEpoch || state.browserView?.id!=action.view.id) changed(state) else changed(state.copy(busy=false,browserLease=action.result.getOrNull(),error=remoteError(action.result.exceptionOrNull())))
        GravityToolsAction.ReleaseBrowser -> {
            val view=state.browserView ?: return changed(state)
            val lease=state.browserLease ?: return changed(state)
            changed(state.copy(browserLease=null),release(view,lease))
        }
        is GravityToolsAction.ControlBrowser -> {
            val view=state.browserView ?: return changed(state)
            val lease=state.browserLease ?: return changed(state)
            if(state.busy || !state.resumed) return changed(state)
            changed(state.copy(busy=true,error=null),toolRequest(state) {out ->
                out(SessionFeature.Action.GravityTools(GravityToolsAction.BrowserControlled(generation,remoteResult {client.browserControl(state.server,view,lease,action.action)})))
            })
        }
        is GravityToolsAction.BrowserControlled -> {
            if(action.generation!=generation) return changed(state)
            val view=state.browserView;val lease=state.browserLease
            changed(state.copy(busy=false,error=remoteError(action.result.exceptionOrNull()),browserText=if(action.result.isSuccess) "" else state.browserText,browserLease=if(action.result.isFailure)null else lease),
                if(action.result.isFailure && view!=null && lease!=null) release(view,lease) else Effect.none())
        }
        else -> null
    }
}
