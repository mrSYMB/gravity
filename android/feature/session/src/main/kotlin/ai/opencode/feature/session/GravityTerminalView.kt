package ai.opencode.feature.session

import ai.opencode.core.ui.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun GravityTerminalView(state: GravityToolsState,send: (GravityToolsAction)->Unit,modifier: Modifier) {
    var choose by remember {mutableStateOf(false)}
    val selected=state.terminals.firstOrNull {it.id==state.terminalID}
    val scroll=rememberScrollState()
    var follow by remember {mutableStateOf(true)}
    LaunchedEffect(state.terminalDocument) {if(follow) scroll.scrollTo(scroll.maxValue)}
    LaunchedEffect(scroll.value,scroll.maxValue) {follow=scroll.value>=scroll.maxValue-80}
    Column(modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth()) {
            Box(Modifier.weight(1f)) {
                TextButton(onClick={choose=true},enabled=!state.busy && state.terminals.isNotEmpty()) { Text(selected?.title ?: stringResource(R.string.session_remote_choose_terminal),maxLines=1) }
                DropdownMenu(expanded=choose,onDismissRequest={choose=false}) {
                    state.terminals.forEach {terminal -> DropdownMenuItem(text={Text(terminal.title.ifBlank {terminal.id.take(8)})},onClick={choose=false;send(GravityToolsAction.SelectTerminal(terminal.id))})}
                }
            }
            TextButton(onClick={send(GravityToolsAction.CreateTerminal)},enabled=!state.busy) {Text(stringResource(R.string.session_remote_new))}
            if(selected!=null) TextButton(onClick={send(GravityToolsAction.AskCloseTerminal)},enabled=!state.busy) {Text(stringResource(R.string.session_remote_finish))}
        }
        Text(stringResource(if(state.terminalConnected) R.string.session_remote_terminal_live else R.string.session_remote_terminal_disconnected),style=OpenCodeTextStyles.footnote,color=OpenCodeTheme.colors.secondaryText)
        if(state.terminals.isEmpty() && !state.loading) Text(stringResource(R.string.session_remote_terminal_empty),style=OpenCodeTextStyles.body)
        Surface(Modifier.weight(1f).fillMaxWidth(),color=OpenCodeSurfaces.commandFill,shape=OpenCodeShape.control) {
            SelectionContainer {
                Box(Modifier.fillMaxSize().verticalScroll(scroll).horizontalScroll(rememberScrollState()).padding(12.dp)) {
                    Text(state.terminalDocument.text.ifBlank {stringResource(R.string.session_remote_terminal_output)},fontFamily=OpenCodeFonts.monospace,fontSize=12.sp,lineHeight=17.sp,color=MaterialTheme.colorScheme.onSurface,softWrap=false)
                }
            }
        }
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            val keys=listOf(R.string.session_remote_interrupt to "\u0003",R.string.session_remote_escape to "\u001b",R.string.session_remote_tab to "\t",R.string.session_remote_up to "\u001b[A",R.string.session_remote_down to "\u001b[B",R.string.session_remote_enter to "\r")
            keys.forEach {(label,key) -> TextButton(onClick={send(GravityToolsAction.SendInput(key))},enabled=state.terminalConnected && !state.busy && state.pendingInput==null) {Text(stringResource(label))} }
        }
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(value=state.terminalDraft,onValueChange={send(GravityToolsAction.TerminalDraft(it))},modifier=Modifier.weight(1f),singleLine=true,
                label={Text(stringResource(R.string.session_remote_input))},enabled=state.terminalConnected && !state.busy && state.pendingInput==null,
                keyboardOptions=KeyboardOptions(capitalization=KeyboardCapitalization.None,autoCorrectEnabled=false,imeAction=ImeAction.Send),keyboardActions=KeyboardActions(onSend={send(GravityToolsAction.SendInput())}))
            TextButton(onClick={send(GravityToolsAction.SendInput())},enabled=state.terminalConnected && !state.busy && (state.terminalDraft.isNotBlank() || state.pendingInput!=null),modifier=Modifier.heightIn(min=56.dp)) {
                Text(stringResource(if(state.pendingInput!=null) R.string.session_remote_retry else R.string.session_remote_send))
            }
        }
        TextButton(onClick={send(GravityToolsAction.SendInput(state.terminalDraft,sendsDraft=true))},enabled=state.terminalConnected && !state.busy && state.pendingInput==null && state.terminalDraft.isNotEmpty()) {Text(stringResource(R.string.session_remote_raw_input))}
    }
}
