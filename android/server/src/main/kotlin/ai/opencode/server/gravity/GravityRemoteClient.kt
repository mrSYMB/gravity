package ai.opencode.server.gravity

import ai.opencode.core.dependencies.DependencyKey
import ai.opencode.server.OpenCodeServer
import ai.opencode.server.OpenCodeClientError
import ai.opencode.server.mgy.MgyRemoteClient
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

data class GravityTerminal(val id: String, val title: String, val cwd: String = "")
data class GravityTerminalEvent(val text: String = "", val title: String? = null, val exitCode: Int? = null, val connected: Boolean = false)
data class GravityGitFile(val path: String, val status: String, val staged: Boolean = false)
data class GravityGitSnapshot(val branch: String, val upstream: String, val ahead: Int, val behind: Int, val files: List<GravityGitFile>, val branches: List<String>, val detached: Boolean)
sealed interface GravityGitAction {
    data class Commit(val message: String, val paths: List<String>) : GravityGitAction
    data object Push : GravityGitAction
    data class Checkout(val branch: String, val create: Boolean) : GravityGitAction
    data class Discard(val paths: List<String>) : GravityGitAction
}
data class GravityGitResult(val commitID: String = "", val output: String = "")
data class GravityBrowserTab(val id: String, val title: String, val url: String, val width: Int = 960, val height: Int = 720)
data class GravityBrowserView(val id: String, val tab: GravityBrowserTab)
data class GravityBrowserLease(val token: String, val expiresAt: Long)
data class GravityBrowserFrame(val bytes: ByteArray, val width: Int, val height: Int)
sealed interface GravityBrowserAction {
    data class Navigate(val url: String) : GravityBrowserAction
    data object Back : GravityBrowserAction
    data object Forward : GravityBrowserAction
    data object Reload : GravityBrowserAction
    data class Tap(val x: Int, val y: Int) : GravityBrowserAction
    data class Scroll(val delta: Int) : GravityBrowserAction
    data class Text(val text: String) : GravityBrowserAction
    data class Key(val key: String) : GravityBrowserAction
}

data class GravityOrchestratorModel(
    val id: String,
    val name: String,
    val provider: String = "",
    val enumName: String = "",
    val orchestratorOptionID: String = "",
)

data class GravityOrchestratorConfig(
    val enabled: Boolean = false,
    val orchestratorModel: String = "",
    val orchestratorOptionID: String = "",
    val executorModel: String = "",
    val executorEnum: String = "",
    val executorSource: String = "",
    val orchestratorModels: List<GravityOrchestratorModel> = emptyList(),
    val executorModels: List<GravityOrchestratorModel> = emptyList(),
)

enum class GravityPermissionMode(
    val id: String,
    val label: String,
    val legacyPreset: String,
) {
    Strict("strict", "Strict", "strict"),
    Default("default", "Default", "sandbox"),
    Auto("auto", "Auto", "auto"),
    Turbo("turbo", "Turbo", "auto"),
    ;

    companion object {
        fun fromGateway(mode: String?, preset: String?): GravityPermissionMode {
            val normalizedMode = mode?.trim()?.lowercase().orEmpty()
            entries.firstOrNull { it.id == normalizedMode }?.let { return it }
            return when (preset?.trim()?.lowercase().orEmpty()) {
                "sandbox" -> Default
                "auto" -> Turbo
                else -> Strict
            }
        }
    }
}

data class GravityPermissionState(
    val mode: GravityPermissionMode = GravityPermissionMode.Default,
    val enableTerminalSandbox: Boolean = true,
)

interface GravityRemoteClient {
    suspend fun terminals(server: OpenCodeServer): List<GravityTerminal> = unavailable()
    suspend fun createTerminal(server: OpenCodeServer, sessionID: String): GravityTerminal = unavailable()
    fun terminalOutput(server: OpenCodeServer, terminalID: String): Flow<GravityTerminalEvent> = emptyFlow()
    suspend fun terminalInput(server: OpenCodeServer, terminalID: String, streamID: String, offset: Long, input: String): Long = unavailable()
    suspend fun terminalResize(server: OpenCodeServer, terminalID: String, columns: Int, rows: Int): Unit = unavailable()
    suspend fun closeTerminal(server: OpenCodeServer, terminalID: String): Unit = unavailable()
    suspend fun git(server: OpenCodeServer, sessionID: String): GravityGitSnapshot = unavailable()
    suspend fun gitDiff(server: OpenCodeServer, sessionID: String, path: String): String = unavailable()
    suspend fun gitAction(server: OpenCodeServer, sessionID: String, action: GravityGitAction): GravityGitResult = unavailable()
    suspend fun browserTabs(server: OpenCodeServer, sessionID: String): List<GravityBrowserTab> = unavailable()
    suspend fun browserOpen(server: OpenCodeServer, sessionID: String, tabID: String): GravityBrowserView = unavailable()
    suspend fun browserFrame(server: OpenCodeServer, view: GravityBrowserView): GravityBrowserFrame = unavailable()
    suspend fun browserRenew(server: OpenCodeServer, view: GravityBrowserView): Unit = unavailable()
    suspend fun browserTake(server: OpenCodeServer, view: GravityBrowserView): GravityBrowserLease = unavailable()
    suspend fun browserControl(server: OpenCodeServer, view: GravityBrowserView, lease: GravityBrowserLease, action: GravityBrowserAction): Unit = unavailable()
    suspend fun browserRelease(server: OpenCodeServer, view: GravityBrowserView, lease: GravityBrowserLease): Unit = unavailable()
    suspend fun browserClose(server: OpenCodeServer, view: GravityBrowserView): Unit = unavailable()
    suspend fun orchestratorConfig(server: OpenCodeServer): GravityOrchestratorConfig = unavailable()
    suspend fun updateOrchestratorConfig(
        server: OpenCodeServer,
        orchestratorModel: String? = null,
        executorModel: String? = null,
    ): GravityOrchestratorConfig = unavailable()
    suspend fun permissions(server: OpenCodeServer): GravityPermissionState = unavailable()
    suspend fun setPermissionMode(server: OpenCodeServer, mode: GravityPermissionMode): GravityPermissionState = unavailable()

    companion object Key : DependencyKey<GravityRemoteClient> {
        override val liveValue: GravityRemoteClient get() = MgyRemoteClient
        override val testValue: GravityRemoteClient = object : GravityRemoteClient {}
    }
}
private fun unavailable(): Nothing = throw OpenCodeClientError("Remote controls are unavailable")
