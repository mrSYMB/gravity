package ai.opencode.feature.session

import ai.opencode.core.dependencies.dependency
import ai.opencode.core.store.*
import ai.opencode.core.strings.localized
import ai.opencode.server.gravity.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal fun SessionFeature.reduceGravityTerminal(state: GravityToolsState, action: GravityToolsAction): ToolReduced? {
    val client=dependency(GravityRemoteClient)
    val generation=state.generation
    fun changed(state: GravityToolsState, effect: Effect<SessionFeature.Action> = Effect.none()) = ToolReduced(state,effect)
    when(action) {
        is GravityToolsAction.TerminalDraft -> return changed(state.copy(terminalDraft=action.value.take(8192)))
        GravityToolsAction.CreateTerminal -> {
            if(state.busy || !state.resumed) return changed(state)
            return changed(state.copy(busy=true,error=null),toolRequest(state) { out ->
                out(SessionFeature.Action.GravityTools(GravityToolsAction.TerminalCreated(generation,remoteResult {client.createTerminal(state.server,state.sessionID)})))
            })
        }
        is GravityToolsAction.TerminalCreated -> {
            if(action.generation!=generation) return changed(state)
            val terminal=action.result.getOrNull()
            return changed(state.copy(busy=false,error=remoteError(action.result.exceptionOrNull()),terminals=terminal?.let {state.terminals+it} ?: state.terminals),terminal?.let {toolSend(GravityToolsAction.SelectTerminal(it.id))} ?: Effect.none())
        }
        is GravityToolsAction.SelectTerminal -> {
            if(state.busy || !state.resumed || state.terminals.none {it.id==action.id}) return changed(state)
            val same=state.terminalID==action.id
            val updated=state.copy(terminalID=action.id,terminalConnected=false,terminalDocument=GravityTerminalDocument(),error=null,
                terminalStreamID=if(same) state.terminalStreamID else uuid.next().toString(),terminalOffset=if(same) state.terminalOffset else 0,pendingInput=if(same) state.pendingInput else null,pendingDraft=if(same) state.pendingDraft else null)
            return changed(updated,toolRequest(state,"terminal") { out ->
                var document=GravityTerminalDocument()
                val result=remoteResult {
                    client.terminalResize(state.server,action.id,80,24)
                    client.terminalOutput(state.server,action.id).collect { event ->
                        if(event.text.isNotEmpty()) document=withContext(Dispatchers.Default) {document.append(event.text)}
                        out(SessionFeature.Action.GravityTools(GravityToolsAction.TerminalEvent(generation,action.id,event,document)))
                    }
                }
                out(SessionFeature.Action.GravityTools(GravityToolsAction.TerminalEnded(generation,action.id,remoteError(result.exceptionOrNull()))))
            })
        }
        is GravityToolsAction.TerminalEvent -> {
            if(action.generation!=generation || action.id!=state.terminalID || !state.resumed) return changed(state)
            return changed(state.copy(terminalDocument=action.document ?: state.terminalDocument.append(action.event.text),
                terminalConnected=action.event.exitCode==null,
                notice=action.event.exitCode?.let {localized(R.string.session_remote_terminal_exit,it)} ?: state.notice))
        }
        is GravityToolsAction.TerminalEnded -> {
            if(action.generation!=generation || action.id!=state.terminalID) return changed(state)
            return changed(state.copy(terminalConnected=false,error=action.error))
        }
        is GravityToolsAction.SendInput -> {
            val id=state.terminalID ?: return changed(state)
            if(state.busy || !state.resumed || !state.terminalConnected) return changed(state)
            val input=state.pendingInput ?: action.input ?: state.terminalDraft.takeIf {it.isNotEmpty()}?.plus("\r") ?: return changed(state)
            return changed(state.copy(busy=true,error=null,pendingInput=input,pendingDraft=if(state.pendingInput!=null) state.pendingDraft else if(action.sendsDraft) state.terminalDraft else null),toolRequest(state) { out ->
                out(SessionFeature.Action.GravityTools(GravityToolsAction.InputResult(generation,id,remoteResult {client.terminalInput(state.server,id,state.terminalStreamID,state.terminalOffset,input)})))
            })
        }
        is GravityToolsAction.InputResult -> {
            if(action.generation!=generation || action.id!=state.terminalID) return changed(state)
            val expected=state.terminalOffset+(state.pendingInput?.toByteArray()?.size ?: 0)
            val ack=action.result.getOrNull()
            if(ack==expected) return changed(state.copy(busy=false,terminalOffset=ack,pendingInput=null,pendingDraft=null,terminalDraft=if(state.pendingDraft!=null && state.terminalDraft==state.pendingDraft) "" else state.terminalDraft,error=null))
            return changed(state.copy(busy=false,error=localized(R.string.session_remote_input_uncertain)))
        }
        GravityToolsAction.AskCloseTerminal -> return changed(state.copy(closeTerminalConfirmation=true))
        GravityToolsAction.CloseTerminal -> {
            val id=state.terminalID ?: return changed(state)
            if(state.busy) return changed(state)
            return changed(state.copy(busy=true,closeTerminalConfirmation=false),Effect.merge(Effect.cancel(GravityToolEffect(generation,"terminal")),toolRequest(state) {out ->
                out(SessionFeature.Action.GravityTools(GravityToolsAction.TerminalClosed(generation,remoteResult {client.closeTerminal(state.server,id)})))
            }))
        }
        is GravityToolsAction.TerminalClosed -> {
            if(action.generation!=generation) return changed(state)
            return changed(state.copy(busy=false,terminalConnected=false,terminalID=null,terminalDocument=GravityTerminalDocument(),pendingInput=null,error=remoteError(action.result.exceptionOrNull())),toolSend(GravityToolsAction.Refresh))
        }
        GravityToolsAction.CancelConfirmation -> return changed(state.copy(closeTerminalConfirmation=false,confirmation=null))
        else -> return null
    }
}
