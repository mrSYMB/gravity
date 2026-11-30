package ai.opencode.feature.session

import ai.opencode.core.store.StoreOf
import ai.opencode.core.store.observe
import ai.opencode.core.ui.*
import ai.opencode.server.gravity.GravityGitAction
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.LifecycleResumeEffect

@Composable
internal fun SessionGravityTools(store: StoreOf<SessionFeature.State,SessionFeature.Action>) {
    val panel by store.observe {it.gravityTools}
    val sessionID by store.observe {it.session?.id}
    val state=panel ?: return
    fun send(action: GravityToolsAction) {store.send(SessionFeature.Action.GravityTools(action))}
    LaunchedEffect(state.generation,sessionID) { if(state.sessionID!=sessionID) store.send(SessionFeature.Action.GravityToolsClosed) }
    LifecycleResumeEffect(state.generation) {
        send(GravityToolsAction.Resume)
        onPauseOrDispose {send(GravityToolsAction.Pause)}
    }
    Dialog(onDismissRequest={store.send(SessionFeature.Action.GravityToolsClosed)},properties=DialogProperties(usePlatformDefaultWidth=false)) {
        Surface(Modifier.fillMaxSize(),color=MaterialTheme.colorScheme.background) {
            Column(Modifier.safeDrawingPadding().imePadding().padding(horizontal=16.dp)) {
                Row(Modifier.fillMaxWidth().heightIn(min=56.dp),horizontalArrangement=Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(when(state.screen) {GravityToolScreen.Terminal->R.string.session_remote_terminal;GravityToolScreen.Git->R.string.session_remote_git;GravityToolScreen.Browser->R.string.session_remote_browser}),style=OpenCodeTextStyles.title2,modifier=Modifier.weight(1f).padding(top=12.dp))
                    TextButton(onClick={send(GravityToolsAction.Refresh)},enabled=!state.busy) {Text(stringResource(R.string.session_remote_refresh))}
                    TextButton(onClick={store.send(SessionFeature.Action.GravityToolsClosed)}) {Text(stringResource(R.string.session_remote_close))}
                }
                if(state.loading || state.busy) LinearProgressIndicator(Modifier.fillMaxWidth()) else Spacer(Modifier.height(4.dp))
                state.error?.let { Text(it,color=OpenCodeTheme.colors.destructive,style=OpenCodeTextStyles.footnote,modifier=Modifier.fillMaxWidth().heightIn(max=120.dp).verticalScroll(rememberScrollState()).padding(vertical=8.dp)) }
                state.notice?.let {Text(it,style=OpenCodeTextStyles.footnote,color=OpenCodeTheme.colors.secondaryText,modifier=Modifier.padding(vertical=8.dp))}
                when(state.screen) {
                    GravityToolScreen.Terminal -> GravityTerminalView(state,::send,Modifier.weight(1f))
                    GravityToolScreen.Git -> GravityGitView(state,::send,Modifier.weight(1f))
                    GravityToolScreen.Browser -> GravityBrowserView(state,::send,Modifier.weight(1f))
                }
            }
        }
        if(state.closeTerminalConfirmation) OpenCodeAlertDialog(
            onDismissRequest={send(GravityToolsAction.CancelConfirmation)},
            title={Text(stringResource(R.string.session_remote_close_terminal))},
            text={Text(stringResource(R.string.session_remote_close_terminal_body))},
            confirmButton={TextButton(onClick={send(GravityToolsAction.CloseTerminal)}) {Text(stringResource(R.string.session_remote_close_terminal),color=OpenCodeTheme.colors.destructive)}},
            dismissButton={TextButton(onClick={send(GravityToolsAction.CancelConfirmation)}) {Text(stringResource(R.string.session_remote_cancel))}},
        )
        state.confirmation?.let {command ->
            val title=when(command) {is GravityGitAction.Commit->R.string.session_remote_commit;is GravityGitAction.Checkout->if(command.create) R.string.session_remote_create_branch_title else R.string.session_remote_checkout;is GravityGitAction.Discard->R.string.session_remote_discard;GravityGitAction.Push->R.string.session_remote_push}
            val body=when(command) {
                is GravityGitAction.Commit -> command.message+"\n\n"+command.paths.joinToString("\n")
                is GravityGitAction.Checkout -> stringResource(if(command.create) R.string.session_remote_create_branch_body else R.string.session_remote_checkout_body,command.branch)
                is GravityGitAction.Discard -> stringResource(R.string.session_remote_discard_body)+"\n\n"+command.paths.joinToString("\n")
                GravityGitAction.Push -> stringResource(R.string.session_remote_push_body,state.git?.upstream.orEmpty())
            }
            OpenCodeAlertDialog(onDismissRequest={send(GravityToolsAction.CancelConfirmation)},title={Text(stringResource(title))},
                text={Text(body,modifier=Modifier.heightIn(max=360.dp).verticalScroll(rememberScrollState()))},
                confirmButton={TextButton(onClick={send(GravityToolsAction.ConfirmGit)}) {Text(stringResource(title),color=if(command is GravityGitAction.Discard) OpenCodeTheme.colors.destructive else MaterialTheme.colorScheme.primary)}},
                dismissButton={TextButton(onClick={send(GravityToolsAction.CancelConfirmation)}) {Text(stringResource(R.string.session_remote_cancel))}})
        }
    }
}
