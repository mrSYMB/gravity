package ai.opencode.server.mgy

import ai.opencode.server.gravity.*
import ai.opencode.server.OpenCodeServer
import ai.opencode.server.OpenCodeClientError
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import java.net.URLEncoder
import java.util.Base64
import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.nio.charset.CodingErrorAction

internal class TerminalUtf8Decoder {
    private val decoder = Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPLACE).onUnmappableCharacter(CodingErrorAction.REPLACE)
    private var pending = byteArrayOf()
    fun decode(bytes: ByteArray): String {
        val input = ByteBuffer.wrap(pending + bytes)
        val output = CharBuffer.allocate(input.remaining() + 1)
        decoder.decode(input, output, false)
        pending = ByteArray(input.remaining()).also { input.get(it) }
        output.flip()
        return output.toString()
    }
}
internal object MgyRemoteClient : GravityRemoteClient {
    private fun api(server: OpenCodeServer) = MgyOpenCodeClient.remoteApi(server)
    private suspend fun call(server: OpenCodeServer, path: String, body: JsonObject? = null, long: Boolean = false) = api(server).remoteRequest(path, body, long)
    private fun payload(vararg values: Pair<String, String>) = buildJsonObject { values.forEach { put(it.first, it.second) } }
    private fun JsonObject.text(key: String) = this[key]?.jsonPrimitive?.contentOrNull.orEmpty()
    private fun JsonObject.number(key: String) = this[key]?.jsonPrimitive?.intOrNull ?: 0
    private fun JsonObject.items(key: String) = (this[key] as? JsonArray).orEmpty().map { it.jsonObject }
    private fun terminal(value: JsonObject) = GravityTerminal(value.text("terminalId").ifBlank { value.text("id") }, value.text("title").ifBlank { value.text("name") }, value.text("cwd"))
    override suspend fun terminals(server: OpenCodeServer) = call(server,"/gateway/terminals").items("terminals").map(::terminal).filter { it.id.isNotBlank() }
    override suspend fun createTerminal(server: OpenCodeServer, sessionID: String): GravityTerminal {
        val value = call(server,"/gateway/terminal/create",payload("conversationId" to sessionID))
        return terminal(value["terminal"]?.jsonObject ?: value).also { if (it.id.isBlank()) throw OpenCodeClientError("Terminal was not created") }
    }
    override fun terminalOutput(server: OpenCodeServer, terminalID: String) = api(server).terminalOutput(terminalID)
    override suspend fun terminalInput(server: OpenCodeServer, terminalID: String, streamID: String, offset: Long, input: String): Long {
        require(input.toByteArray().size <= 32768 && offset >= 0)
        val result=call(server,"/gateway/terminal/input",buildJsonObject { put("terminalId",terminalID);put("inputStreamId",streamID);put("inputOffset",offset.toString());put("input",input) })
        return result["ackedOffset"]?.jsonPrimitive?.longOrNull ?: throw OpenCodeClientError("Terminal input acknowledgement missing")
    }
    override suspend fun terminalResize(server: OpenCodeServer, terminalID: String, columns: Int, rows: Int) {
        call(server,"/gateway/terminal/input",buildJsonObject { put("terminalId",terminalID);put("resize",buildJsonObject { put("cols",columns.coerceIn(20,240));put("rows",rows.coerceIn(8,100)) }) })
    }
    override suspend fun closeTerminal(server: OpenCodeServer, terminalID: String) { call(server,"/gateway/terminal/close",payload("terminalId" to terminalID)) }
    override suspend fun git(server: OpenCodeServer, sessionID: String): GravityGitSnapshot {
        val body=payload("cascadeId" to sessionID)
        val status=call(server,"/gateway/git/status?refresh=1",body)
        val branches=call(server,"/gateway/git/branches",body)
        return GravityGitSnapshot(status.text("branch"),status.text("upstream"),status.number("ahead"),status.number("behind"),
            status.items("files").map { GravityGitFile(it.text("path"),it.text("status"),it["staged"]?.jsonPrimitive?.booleanOrNull ?: false) },
            (branches["branches"] as? JsonArray).orEmpty().map { it.jsonPrimitive.content },status["detached"]?.jsonPrimitive?.booleanOrNull ?: false)
    }
    override suspend fun gitDiff(server: OpenCodeServer, sessionID: String, path: String) = call(server,"/gateway/git/diff",payload("cascadeId" to sessionID,"path" to path)).text("diff")
    override suspend fun gitAction(server: OpenCodeServer, sessionID: String, action: GravityGitAction): GravityGitResult {
        val body=buildJsonObject {
            put("cascadeId",sessionID)
            when(action) {
                is GravityGitAction.Commit -> { require(action.paths.isNotEmpty() && action.message.isNotBlank());put("message",action.message);put("paths",JsonArray(action.paths.map(::JsonPrimitive)));put("push",false) }
                is GravityGitAction.Checkout -> { put("branch",action.branch);put("create",action.create) }
                is GravityGitAction.Discard -> { require(action.paths.isNotEmpty());put("paths",JsonArray(action.paths.map(::JsonPrimitive))) }
                GravityGitAction.Push -> Unit
            }
        }
        val endpoint=when(action) { is GravityGitAction.Commit->"commit";is GravityGitAction.Checkout->"checkout";is GravityGitAction.Discard->"discard";GravityGitAction.Push->"push" }
        val result=call(server,"/gateway/git/$endpoint",body,true)
        return GravityGitResult(result.text("commitId"),result.text("output"))
    }
    private fun tab(value: JsonObject) = GravityBrowserTab(value.text("tabId"),value.text("title"),value.text("url"),value.number("widthPx").coerceAtLeast(1),value.number("heightPx").coerceAtLeast(1))
    override suspend fun browserTabs(server: OpenCodeServer, sessionID: String) = call(server,"/gateway/browser/tabs?cascadeId=${URLEncoder.encode(sessionID,"UTF-8")}").items("tabs").map(::tab).filter { it.id.isNotBlank() }
    override suspend fun browserOpen(server: OpenCodeServer, sessionID: String, tabID: String): GravityBrowserView {
        val result=call(server,"/gateway/browser/open",payload("cascadeId" to sessionID,"tabId" to tabID))
        val id=result.text("sessionId");if(id.isBlank()) throw OpenCodeClientError("Browser view is unavailable")
        return GravityBrowserView(id,result["tab"]?.jsonObject?.let(::tab) ?: GravityBrowserTab(tabID,"",""))
    }
    private fun viewPayload(view: GravityBrowserView) = payload("sessionId" to view.id,"tabId" to view.tab.id)
    override suspend fun browserFrame(server: OpenCodeServer, view: GravityBrowserView): GravityBrowserFrame {
        val result=call(server,"/gateway/browser/frame",viewPayload(view))
        return withContext(Dispatchers.Default) {
            val encoded=result.text("imageData").substringAfter("base64,",result.text("imageData"))
            val mime=result.text("mimeType").ifBlank {"image/jpeg"}.lowercase()
            if(mime !in listOf("image/jpeg","image/png","image/webp")) throw OpenCodeClientError("Unsupported browser frame format")
            val width=result.number("widthPx");val height=result.number("heightPx")
            if(encoded.length !in 1..6_000_000 || width !in 1..1920 || height !in 1..1920) throw OpenCodeClientError("Invalid browser frame")
            GravityBrowserFrame(Base64.getDecoder().decode(encoded),width,height)
        }
    }
    override suspend fun browserRenew(server: OpenCodeServer, view: GravityBrowserView) { call(server,"/gateway/browser/renew",payload("sessionId" to view.id)) }
    override suspend fun browserTake(server: OpenCodeServer, view: GravityBrowserView): GravityBrowserLease {
        val value=call(server,"/gateway/browser/takeover",viewPayload(view));val token=value.text("controlToken")
        if(token.isBlank()) throw OpenCodeClientError("Browser control was not granted")
        return GravityBrowserLease(token,value["controlExpiresUnixMs"]?.jsonPrimitive?.longOrNull ?: 0)
    }
    override suspend fun browserControl(server: OpenCodeServer, view: GravityBrowserView, lease: GravityBrowserLease, action: GravityBrowserAction) {
        require(lease.token.isNotBlank())
        fun event(kind: String, extra: JsonObjectBuilder.()->Unit = {}) = buildJsonObject { put("kind",kind);extra() }
        val body=buildJsonObject {
            put("sessionId",view.id);put("tabId",view.tab.id);put("controlToken",lease.token)
            when(action) {
                is GravityBrowserAction.Navigate -> { val url=java.net.URI(action.url);require(url.scheme in listOf("http","https") && !url.host.isNullOrBlank());put("action","NAVIGATE");put("url",action.url) }
                GravityBrowserAction.Back -> put("action","BACK")
                GravityBrowserAction.Forward -> put("action","FORWARD")
                GravityBrowserAction.Reload -> put("action","RELOAD")
                else -> {
                    put("action","INPUT_EVENT")
                    val events=when(action) {
                        is GravityBrowserAction.Tap -> listOf("POINTER_DOWN","POINTER_UP").map { event(it) { put("xPx",action.x.coerceAtLeast(0));put("yPx",action.y.coerceAtLeast(0));put("button","MOUSE_BUTTON_LEFT") } }
                        is GravityBrowserAction.Scroll -> listOf(event("WHEEL") { put("deltaY",action.delta.coerceIn(-1200,1200));put("xPx",view.tab.width/2);put("yPx",view.tab.height/2) })
                        is GravityBrowserAction.Text -> listOf(event("PASTE") { require(action.text.length<=16000);put("text",action.text) })
                        is GravityBrowserAction.Key -> listOf("KEY_DOWN","KEY_UP").map { event(it) { put("key",action.key) } }
                        else -> emptyList()
                    }
                    put("inputEvents",JsonArray(events))
                }
            }
        }
        call(server,"/gateway/browser/control",body)
    }
    override suspend fun browserRelease(server: OpenCodeServer, view: GravityBrowserView, lease: GravityBrowserLease) { call(server,"/gateway/browser/release",buildJsonObject { put("sessionId",view.id);put("tabId",view.tab.id);put("controlToken",lease.token) }) }
    override suspend fun browserClose(server: OpenCodeServer, view: GravityBrowserView) { call(server,"/gateway/browser/close",payload("sessionId" to view.id)) }

    private fun JsonObject.toOrchestratorModel() = GravityOrchestratorModel(
        id = text("id"),
        name = text("name").ifBlank { text("id") },
        provider = text("provider"),
        enumName = text("enum"),
        orchestratorOptionID = text("orchestratorOptionId"),
    )

    private fun JsonObject.toOrchestratorConfig() = GravityOrchestratorConfig(
        enabled = this["enabled"]?.jsonPrimitive?.booleanOrNull ?: false,
        orchestratorModel = text("orchestratorModel"),
        orchestratorOptionID = text("orchestratorOptionId"),
        executorModel = text("executorModel"),
        executorEnum = text("executorEnum"),
        executorSource = text("executorSource"),
        orchestratorModels = items("orchestratorModels").map { it.toOrchestratorModel() }.filter { it.id.isNotBlank() },
        executorModels = items("executorModels").map { it.toOrchestratorModel() }.filter { it.id.isNotBlank() },
    )

    override suspend fun orchestratorConfig(server: OpenCodeServer): GravityOrchestratorConfig =
        call(server, "/gateway/orchestrator-config").toOrchestratorConfig()

    override suspend fun updateOrchestratorConfig(
        server: OpenCodeServer,
        orchestratorModel: String?,
        executorModel: String?,
    ): GravityOrchestratorConfig {
        val body = buildJsonObject {
            orchestratorModel?.trim()?.takeIf { it.isNotEmpty() }?.let { put("orchestratorModel", it) }
            executorModel?.trim()?.takeIf { it.isNotEmpty() }?.let { put("executorModel", it) }
        }
        require(body.isNotEmpty()) { "orchestratorModel or executorModel is required" }
        val result = call(server, "/gateway/orchestrator-config", body)
        MgyOpenCodeClient.invalidateCatalog(server)
        return result.toOrchestratorConfig()
    }

    private fun JsonObject.toPermissionState(): GravityPermissionState = GravityPermissionState(
        mode = GravityPermissionMode.fromGateway(
            mode = this["mode"]?.jsonPrimitive?.contentOrNull,
            preset = this["preset"]?.jsonPrimitive?.contentOrNull,
        ),
        enableTerminalSandbox = this["enableTerminalSandbox"]?.jsonPrimitive?.booleanOrNull ?: true,
    )

    override suspend fun permissions(server: OpenCodeServer): GravityPermissionState =
        call(server, "/gateway/permissions").toPermissionState()

    override suspend fun setPermissionMode(server: OpenCodeServer, mode: GravityPermissionMode): GravityPermissionState {
        val body = buildJsonObject {
            put("mode", mode.id)
            put("preset", mode.legacyPreset)
        }
        val result = call(server, "/gateway/permissions", body)
        if (result["ok"]?.jsonPrimitive?.booleanOrNull == false) {
            throw OpenCodeClientError(textOrNull(result, "error") ?: "Failed to switch permission mode")
        }
        return result.toPermissionState()
    }

    private fun textOrNull(obj: JsonObject, key: String): String? =
        obj[key]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
}
