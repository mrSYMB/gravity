package ai.opencode.feature.session

import ai.opencode.core.ui.*
import ai.opencode.server.gravity.GravityGitAction
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun GravityGitView(state: GravityToolsState,send: (GravityToolsAction)->Unit,modifier: Modifier) {
    var branches by remember {mutableStateOf(false)}
    val git=state.git
    Column(modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(8.dp)) {
        git?.let {
            Row(Modifier.fillMaxWidth()) {
                Column(Modifier.weight(1f)) {
                    Text(git.branch.ifBlank {stringResource(R.string.session_remote_detached)},style=OpenCodeTextStyles.headline)
                    Text(git.upstream.ifBlank {stringResource(R.string.session_remote_no_upstream)},style=OpenCodeTextStyles.footnote,color=OpenCodeTheme.colors.secondaryText)
                    Text(stringResource(R.string.session_remote_ahead_behind,git.ahead,git.behind),style=OpenCodeTextStyles.footnote)
                }
                Box {
                    TextButton(onClick={branches=true},enabled=!state.busy) {Text(stringResource(R.string.session_remote_branches))}
                    DropdownMenu(expanded=branches,onDismissRequest={branches=false}) {
                        git.branches.forEach {name -> DropdownMenuItem(text={Text(name)},onClick={branches=false;send(GravityToolsAction.AskGit(GravityGitAction.Checkout(name,false)))},enabled=name!=git.branch) }
                    }
                }
                TextButton(onClick={send(GravityToolsAction.AskGit(GravityGitAction.Push))},enabled=!state.busy && !git.detached && git.upstream.isNotBlank()) {Text(stringResource(R.string.session_remote_push))}
            }
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value=state.branchName,onValueChange={send(GravityToolsAction.BranchName(it))},label={Text(stringResource(R.string.session_remote_branch_name))},singleLine=true,modifier=Modifier.weight(1f),enabled=!state.busy)
                TextButton(onClick={send(GravityToolsAction.AskGit(GravityGitAction.Checkout(state.branchName.trim(),true)))},enabled=!state.busy && state.branchName.isNotBlank(),modifier=Modifier.heightIn(min=56.dp)) {Text(stringResource(R.string.session_remote_create_branch))}
            }
        }
        if(git!=null && git.files.isEmpty()) Text(stringResource(R.string.session_remote_git_clean),style=OpenCodeTextStyles.body,modifier=Modifier.padding(vertical=16.dp))
        LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
            items(git?.files.orEmpty(),key={it.path}) {file ->
                Row(Modifier.fillMaxWidth().heightIn(min=60.dp),horizontalArrangement=Arrangement.spacedBy(4.dp)) {
                    Checkbox(checked=file.path in state.selectedPaths,onCheckedChange={send(GravityToolsAction.SelectPath(file.path))},enabled=!state.busy)
                    Column(Modifier.weight(1f).clickable {send(GravityToolsAction.ReadDiff(file.path))}.padding(vertical=8.dp)) {
                        Text(file.path,style=OpenCodeTextStyles.body,maxLines=2,overflow=TextOverflow.Ellipsis)
                        Text(stringResource(when(file.status) {"ADDED","UNTRACKED"->R.string.session_remote_file_added;"DELETED"->R.string.session_remote_file_deleted;"RENAMED"->R.string.session_remote_file_renamed;"CONFLICT"->R.string.session_remote_file_conflict;else->R.string.session_remote_file_modified}),style=OpenCodeTextStyles.footnote,color=OpenCodeTheme.colors.secondaryText)
                    }
                }
                HorizontalDivider(color=OpenCodeTheme.colors.border)
            }
        }
        if(git!=null) {
            Text(pluralStringResource(R.plurals.session_remote_selected,state.selectedPaths.size,state.selectedPaths.size),style=OpenCodeTextStyles.footnote,color=OpenCodeTheme.colors.secondaryText)
            OutlinedTextField(value=state.commitMessage,onValueChange={send(GravityToolsAction.CommitMessage(it))},modifier=Modifier.fillMaxWidth(),label={Text(stringResource(R.string.session_remote_commit_message))},minLines=1,maxLines=3,enabled=!state.busy)
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
                TextButton(onClick={send(GravityToolsAction.AskGit(GravityGitAction.Discard(state.selectedPaths.toList())))},enabled=state.selectedPaths.isNotEmpty() && !state.busy,colors=ButtonDefaults.textButtonColors(contentColor=OpenCodeTheme.colors.destructive)) {Text(stringResource(R.string.session_remote_discard))}
                OpenCodePrimaryButton(onClick={send(GravityToolsAction.AskGit(GravityGitAction.Commit(state.commitMessage.trim(),state.selectedPaths.toList())))},enabled=state.selectedPaths.isNotEmpty() && state.commitMessage.isNotBlank() && !state.busy) {Text(stringResource(R.string.session_remote_commit))}
            }
        }
    }
    if(state.diffPath!=null) OpenCodeAlertDialog(onDismissRequest={send(GravityToolsAction.CloseDiff)},title={Text(state.diffPath)},
        text={SelectionContainer {Box(Modifier.heightIn(max=460.dp).verticalScroll(rememberScrollState()).horizontalScroll(rememberScrollState())) {Text(state.diff ?: stringResource(R.string.session_remote_loading),fontFamily=OpenCodeFonts.monospace,fontSize=12.sp,softWrap=false)}}},
        confirmButton={TextButton(onClick={send(GravityToolsAction.CloseDiff)}) {Text(stringResource(R.string.session_remote_close))}})
}
