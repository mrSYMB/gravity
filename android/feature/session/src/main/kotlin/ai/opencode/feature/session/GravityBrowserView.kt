package ai.opencode.feature.session

import ai.opencode.core.ui.*
import ai.opencode.server.gravity.GravityBrowserAction
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.CachePolicy
import kotlin.math.min

internal fun browserFramePoint(size: IntSize,width: Int,height: Int,point: Offset): Pair<Int,Int>? {
    if(size.width<=0 || size.height<=0 || width<=0 || height<=0) return null
    val scale=min(size.width.toFloat()/width,size.height.toFloat()/height)
    val left=(size.width-width*scale)/2;val top=(size.height-height*scale)/2
    if(point.x<left || point.y<top || point.x>=left+width*scale || point.y>=top+height*scale) return null
    return ((point.x-left)/scale).toInt().coerceIn(0,width-1) to ((point.y-top)/scale).toInt().coerceIn(0,height-1)
}
@Composable
internal fun GravityBrowserView(state: GravityToolsState,send: (GravityToolsAction)->Unit,modifier: Modifier) {
    var choose by remember {mutableStateOf(false)}
    var size by remember {mutableStateOf(IntSize.Zero)}
    val controlled=state.browserLease!=null
    val enabled=controlled && !state.busy
    Column(modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth()) {
            Box(Modifier.weight(1f)) {
                TextButton(onClick={choose=true},enabled=state.tabs.isNotEmpty() && !state.busy) {Text(state.browserView?.tab?.title?.takeIf {it.isNotBlank()} ?: stringResource(R.string.session_remote_tabs),maxLines=1)}
                DropdownMenu(expanded=choose,onDismissRequest={choose=false}) {state.tabs.forEach {tab -> DropdownMenuItem(text={Text(tab.title.ifBlank {tab.url}.take(100),maxLines=2)},onClick={choose=false;send(GravityToolsAction.SelectTab(tab.id))})}}
            }
            if(state.browserView!=null) TextButton(onClick={send(if(controlled) GravityToolsAction.ReleaseBrowser else GravityToolsAction.TakeBrowser)},enabled=!state.busy) {Text(stringResource(if(controlled) R.string.session_remote_release else R.string.session_remote_takeover))}
        }
        if(state.browserView==null) {
            Text(stringResource(R.string.session_remote_browser_empty),style=OpenCodeTextStyles.body)
            OpenCodeSecondaryButton(onClick={send(GravityToolsAction.SelectTab(state.tabs.firstOrNull()?.id.orEmpty()))},enabled=!state.busy) {Text(stringResource(R.string.session_remote_open_browser))}
        }
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(value=state.browserURL,onValueChange={send(GravityToolsAction.BrowserURL(it))},label={Text(stringResource(R.string.session_remote_address))},singleLine=true,modifier=Modifier.weight(1f),enabled=enabled,
                keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Uri,imeAction=ImeAction.Go),keyboardActions=KeyboardActions(onGo={send(GravityToolsAction.ControlBrowser(GravityBrowserAction.Navigate(state.browserURL.trim())))}))
            TextButton(onClick={send(GravityToolsAction.ControlBrowser(GravityBrowserAction.Navigate(state.browserURL.trim())))},enabled=enabled && state.browserURL.isNotBlank(),modifier=Modifier.heightIn(min=56.dp)) {Text(stringResource(R.string.session_remote_go))}
        }
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            TextButton(onClick={send(GravityToolsAction.ControlBrowser(GravityBrowserAction.Back))},enabled=enabled) {Text(stringResource(R.string.session_remote_back))}
            TextButton(onClick={send(GravityToolsAction.ControlBrowser(GravityBrowserAction.Forward))},enabled=enabled) {Text(stringResource(R.string.session_remote_forward))}
            TextButton(onClick={send(GravityToolsAction.ControlBrowser(GravityBrowserAction.Reload))},enabled=enabled) {Text(stringResource(R.string.session_remote_reload))}
            TextButton(onClick={send(GravityToolsAction.ControlBrowser(GravityBrowserAction.Scroll(-420)))},enabled=enabled) {Text(stringResource(R.string.session_remote_up))}
            TextButton(onClick={send(GravityToolsAction.ControlBrowser(GravityBrowserAction.Scroll(420)))},enabled=enabled) {Text(stringResource(R.string.session_remote_down))}
        }
        Text(stringResource(if(controlled) R.string.session_remote_browser_controlled else R.string.session_remote_browser_readonly),style=OpenCodeTextStyles.footnote,color=OpenCodeTheme.colors.secondaryText)
        val frame=state.frame
        Box(Modifier.weight(1f).fillMaxWidth().background(OpenCodeSurfaces.commandFill).onSizeChanged {size=it}
            .pointerInput(enabled,frame?.width,frame?.height,size) {
                detectTapGestures {point -> if(enabled && frame!=null) browserFramePoint(size,frame.width,frame.height,point)?.let {(x,y)->send(GravityToolsAction.ControlBrowser(GravityBrowserAction.Tap(x,y)))} }
            }.pointerInput(enabled) {
                var drag=0f
                detectDragGestures(onDragStart={drag=0f},onDragEnd={if(enabled && kotlin.math.abs(drag)>12) send(GravityToolsAction.ControlBrowser(GravityBrowserAction.Scroll((-drag*2).toInt().coerceIn(-1600,1600))))}) {change,amount ->if(enabled) {change.consume();drag+=amount.y}}
            }) {
            if(frame!=null) AsyncImage(model=ImageRequest.Builder(LocalContext.current).data(frame.bytes).memoryCachePolicy(CachePolicy.DISABLED).diskCachePolicy(CachePolicy.DISABLED).build(),contentDescription=stringResource(R.string.session_remote_browser_frame),modifier=Modifier.fillMaxSize(),contentScale=ContentScale.Fit)
        }
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(value=state.browserText,onValueChange={send(GravityToolsAction.BrowserText(it))},label={Text(stringResource(R.string.session_remote_browser_text))},singleLine=true,modifier=Modifier.weight(1f),enabled=enabled)
            TextButton(onClick={send(GravityToolsAction.ControlBrowser(GravityBrowserAction.Text(state.browserText)))},enabled=enabled && state.browserText.isNotEmpty(),modifier=Modifier.heightIn(min=56.dp)) {Text(stringResource(R.string.session_remote_paste))}
        }
        Row {
            listOf(R.string.session_remote_enter to "Enter",R.string.session_remote_tab to "Tab",R.string.session_remote_escape to "Escape").forEach {(label,key)->TextButton(onClick={send(GravityToolsAction.ControlBrowser(GravityBrowserAction.Key(key)))},enabled=enabled) {Text(stringResource(label))}}
        }
    }
}
