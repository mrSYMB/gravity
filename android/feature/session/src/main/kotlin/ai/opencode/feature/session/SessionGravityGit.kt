package ai.opencode.feature.session

import ai.opencode.core.dependencies.dependency
import ai.opencode.core.store.*
import ai.opencode.core.strings.localized
import ai.opencode.server.gravity.*

internal fun reduceGravityGit(state: GravityToolsState, action: GravityToolsAction): ToolReduced? {
    val client=dependency(GravityRemoteClient)
    val generation=state.generation
    fun changed(state: GravityToolsState, effect: Effect<SessionFeature.Action> = Effect.none())=ToolReduced(state,effect)
    return when(action) {
        is GravityToolsAction.SelectPath -> if(state.busy) changed(state) else changed(state.copy(selectedPaths=if(action.path in state.selectedPaths) state.selectedPaths-action.path else state.selectedPaths+action.path))
        is GravityToolsAction.CommitMessage -> changed(state.copy(commitMessage=action.value.take(8000)))
        is GravityToolsAction.BranchName -> changed(state.copy(branchName=action.value.take(200)))
        is GravityToolsAction.ReadDiff -> {
            if(state.git?.files?.none {it.path==action.path} != false) return changed(state)
            changed(state.copy(diffPath=action.path,diff=null,error=null),toolRequest(state,"diff") {out ->
                out(SessionFeature.Action.GravityTools(GravityToolsAction.DiffResult(generation,action.path,remoteResult {client.gitDiff(state.server,state.sessionID,action.path)})))
            })
        }
        is GravityToolsAction.DiffResult -> if(action.generation!=generation || state.diffPath!=action.path) changed(state) else changed(state.copy(diff=action.result.getOrNull(),error=remoteError(action.result.exceptionOrNull())))
        GravityToolsAction.CloseDiff -> changed(state.copy(diffPath=null,diff=null,error=null),Effect.cancel(GravityToolEffect(generation,"diff")))
        is GravityToolsAction.AskGit -> {
            if(state.busy || !state.resumed) return changed(state)
            val git=state.git ?: return changed(state)
            when(val command=action.action) {
                is GravityGitAction.Commit -> if(command.message.isBlank() || command.paths.isEmpty() || command.paths.any {p->git.files.none {it.path==p}}) return changed(state)
                is GravityGitAction.Discard -> if(command.paths.isEmpty() || command.paths.any {p->git.files.none {it.path==p}}) return changed(state)
                is GravityGitAction.Checkout -> if(command.branch.isBlank()) return changed(state)
                GravityGitAction.Push -> if(git.detached || git.upstream.isBlank()) return changed(state)
            }
            changed(state.copy(confirmation=action.action))
        }
        GravityToolsAction.ConfirmGit -> {
            val command=state.confirmation ?: return changed(state)
            if(state.busy || !state.resumed) return changed(state)
            changed(state.copy(busy=true,confirmation=null,error=null,notice=null),toolRequest(state) {out ->
                out(SessionFeature.Action.GravityTools(GravityToolsAction.GitResult(generation,remoteResult {client.gitAction(state.server,state.sessionID,command)})))
            })
        }
        is GravityToolsAction.GitResult -> {
            if(action.generation!=generation) return changed(state)
            val success=action.result.isSuccess
            changed(state.copy(busy=false,error=remoteError(action.result.exceptionOrNull()),notice=if(success) localized(R.string.session_remote_git_done) else null,
                commitMessage=if(success) "" else state.commitMessage,selectedPaths=if(success) emptySet() else state.selectedPaths),if(success) toolSend(GravityToolsAction.Refresh) else Effect.none())
        }
        else -> null
    }
}
