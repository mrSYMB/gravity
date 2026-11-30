package ai.opencode.feature.session

import ai.opencode.server.OpenCodeServer
import ai.opencode.server.gravity.*

enum class GravityToolScreen { Terminal, Git, Browser }
data class GravityToolsState(
    val generation: Int,
    val server: OpenCodeServer,
    val sessionID: String,
    val screen: GravityToolScreen,
    val resumed: Boolean = false,
    val loading: Boolean = false,
    val busy: Boolean = false,
    val error: String? = null,
    val notice: String? = null,
    val terminals: List<GravityTerminal> = emptyList(),
    val terminalID: String? = null,
    val terminalConnected: Boolean = false,
    val terminalDocument: GravityTerminalDocument = GravityTerminalDocument(),
    val terminalDraft: String = "",
    val terminalStreamID: String = "",
    val terminalOffset: Long = 0,
    val pendingInput: String? = null,
    val pendingDraft: String? = null,
    val git: GravityGitSnapshot? = null,
    val selectedPaths: Set<String> = emptySet(),
    val commitMessage: String = "",
    val branchName: String = "",
    val diffPath: String? = null,
    val diff: String? = null,
    val confirmation: GravityGitAction? = null,
    val closeTerminalConfirmation: Boolean = false,
    val tabs: List<GravityBrowserTab> = emptyList(),
    val browserEpoch: Int = 0,
    val browserView: GravityBrowserView? = null,
    val browserLease: GravityBrowserLease? = null,
    val frame: GravityBrowserFrame? = null,
    val browserURL: String = "",
    val browserText: String = "",
)
sealed interface GravityToolsAction {
    data object Resume : GravityToolsAction
    data object Pause : GravityToolsAction
    data object Refresh : GravityToolsAction
    data class Loaded(val generation: Int, val result: Result<GravityToolsData>) : GravityToolsAction
    data object CreateTerminal : GravityToolsAction
    data class TerminalCreated(val generation: Int, val result: Result<GravityTerminal>) : GravityToolsAction
    data class SelectTerminal(val id: String) : GravityToolsAction
    data class TerminalEvent(val generation: Int, val id: String, val event: GravityTerminalEvent, val document: GravityTerminalDocument? = null) : GravityToolsAction
    data class TerminalEnded(val generation: Int, val id: String, val error: String?) : GravityToolsAction
    data class TerminalDraft(val value: String) : GravityToolsAction
    data class SendInput(val input: String? = null, val sendsDraft: Boolean = input == null) : GravityToolsAction
    data class InputResult(val generation: Int, val id: String, val result: Result<Long>) : GravityToolsAction
    data object AskCloseTerminal : GravityToolsAction
    data object CloseTerminal : GravityToolsAction
    data class TerminalClosed(val generation: Int, val result: Result<Unit>) : GravityToolsAction
    data class SelectPath(val path: String) : GravityToolsAction
    data class CommitMessage(val value: String) : GravityToolsAction
    data class BranchName(val value: String) : GravityToolsAction
    data class ReadDiff(val path: String) : GravityToolsAction
    data class DiffResult(val generation: Int, val path: String, val result: Result<String>) : GravityToolsAction
    data object CloseDiff : GravityToolsAction
    data class AskGit(val action: GravityGitAction) : GravityToolsAction
    data object CancelConfirmation : GravityToolsAction
    data object ConfirmGit : GravityToolsAction
    data class GitResult(val generation: Int, val result: Result<GravityGitResult>) : GravityToolsAction
    data class SelectTab(val id: String) : GravityToolsAction
    data class BrowserOpened(val generation: Int, val epoch: Int, val server: OpenCodeServer, val result: Result<GravityBrowserView>) : GravityToolsAction
    data class BrowserFrame(val generation: Int, val epoch: Int, val viewID: String, val result: Result<GravityBrowserFrame>) : GravityToolsAction
    data object TakeBrowser : GravityToolsAction
    data object ReleaseBrowser : GravityToolsAction
    data class BrowserTaken(val generation: Int, val epoch: Int, val server: OpenCodeServer, val view: GravityBrowserView, val result: Result<GravityBrowserLease>) : GravityToolsAction
    data class BrowserURL(val value: String) : GravityToolsAction
    data class BrowserText(val value: String) : GravityToolsAction
    data class ControlBrowser(val action: GravityBrowserAction) : GravityToolsAction
    data class BrowserControlled(val generation: Int, val result: Result<Unit>) : GravityToolsAction
}
sealed interface GravityToolsData {
    data class Terminals(val values: List<GravityTerminal>) : GravityToolsData
    data class Git(val value: GravityGitSnapshot) : GravityToolsData
    data class Tabs(val values: List<GravityBrowserTab>) : GravityToolsData
}
internal data class GravityToolEffect(val generation: Int, val work: String)
