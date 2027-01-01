package ai.opencode.server.mgy

import ai.opencode.core.log.AppLog
import ai.opencode.server.OpenCodeClientError
import ai.opencode.server.OpenCodeServer
import ai.opencode.server.TransportSecurity
import ai.opencode.server.model.OpenCodeOutgoingAttachment
import ai.opencode.server.model.OpenCodeFormValue
import ai.opencode.server.model.OpenCodeQuote
import java.util.Base64
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.resumeWithException
import okhttp3.Call
import okhttp3.Callback
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.HttpUrl.Companion.toHttpUrl
import ai.opencode.server.model.OpenCodeImageAttachment
import ai.opencode.server.live.MarkdownImageCache
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.RequestBody.Companion.asRequestBody
import java.io.File
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * A thin client for the `mgy` gateway's existing HTTP/WebSocket API.
 *
 * The gateway is already the Antigravity bridge: it discovers the local language server,
 * authenticates the caller, and exposes conversations, messages, tools, models and live
 * updates. This class only speaks that API; it does not start or configure anything.
 *
 * Auth is the gateway's admin token as a Bearer token. `OpenCodeServer.password` carries it
 * because the OpenCode connection screen already has a password field.
 */
internal class MgyApi(private val server: OpenCodeServer) {
    private val baseUrl = server.url.trim().trimEnd('/')
    private val token = server.password.trim()
        .removePrefix("Bearer ")
        .removePrefix("bearer ")
        .trim()
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        explicitNulls = false
        coerceInputValues = true
    }
    private class HttpPools(
        val base: OkHttpClient,
        val client: OkHttpClient,
        val transcript: OkHttpClient,
        val webSocket: OkHttpClient,
        val remoteMutation: OkHttpClient,
    )

    @Volatile
    private var pools: HttpPools = buildPools()

    private fun buildPools(): HttpPools {
        val base = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .addInterceptor(TransportSecurity.interceptor)
            .build()

        /** Unary calls must not hang the UI; WebSockets live until their flow is cancelled. */
        val client = base.newBuilder()
            .callTimeout(30, TimeUnit.SECONDS)
            .build()

        /** Heavy sessions (large tool outputs / media) can take longer than 30s on the gateway. */
        val transcript = base.newBuilder()
            .readTimeout(90, TimeUnit.SECONDS)
            .callTimeout(95, TimeUnit.SECONDS)
            .build()

        // `/gateway/` is wrapped in the gateway's GzipHandler. OkHttp advertises gzip, so the handler
        // compresses the WebSocket stream and its bytes are read as malformed control frames. Ask for
        // identity on WS requests; keep permessage-deflate off too, the frames are small JSON.
        val webSocket = base.newBuilder()
            .pingInterval(15, TimeUnit.SECONDS)
            .addInterceptor { chain ->
                val request = chain.request()
                if (!request.header("Upgrade").equals("websocket", ignoreCase = true)) {
                    chain.proceed(request)
                } else {
                    chain.proceed(
                        request.newBuilder()
                            .header("Accept-Encoding", "identity")
                            .header("Cache-Control", "no-transform")
                            .removeHeader("Sec-WebSocket-Extensions")
                            .build(),
                    )
                }
            }
            .build()

        val remoteMutation = client.newBuilder().callTimeout(130, TimeUnit.SECONDS).build()
        return HttpPools(base, client, transcript, webSocket, remoteMutation)
    }

    internal fun resetPools() {
        val old = synchronized(this) {
            val previous = pools
            pools = buildPools()
            previous
        }
        old.base.connectionPool.evictAll()
    }

    /** A single-use POST must not be replayed, redirected, or use saved admin credentials. */
    suspend fun redeemPairing(code: String, deviceKey: String): String {
        val body = buildJsonObject {
            put("pairing_code", code)
            put("device_name", "Gravity Android")
            put("platform", "android")
            put("device_key", deviceKey)
        }.toString()
        val pairingClient = pools.client.newBuilder()
            .followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false).build()
        val response = execute(request("POST", "/api/v1/auth/pair", body), pairingClient)
        val token = try { json.parseToJsonElement(response).jsonObject["device_token"]?.jsonPrimitive?.content }
            catch (_: Exception) { null }
        if (token.isNullOrBlank() || !token.matches(Regex("tok_[a-f0-9]{64}"))) {
            throw OpenCodeClientError("Gravity returned an invalid pairing response.")
        }
        return token
    }

    internal suspend fun remoteRequest(path: String, body: JsonObject? = null, longRunning: Boolean = false): JsonObject {
        require(path.startsWith("/gateway/"))
        val reply = execute(request(if (body == null) "GET" else "POST", path, body?.toString())) {
            if (longRunning) it.remoteMutation else it.client
        }
        return withContext(Dispatchers.Default) { if (reply.isBlank()) JsonObject(emptyMap()) else decode<JsonObject>(reply) }
    }

    internal fun terminalOutput(terminalID: String): Flow<ai.opencode.server.gravity.GravityTerminalEvent> = callbackFlow {
        val decoder = TerminalUtf8Decoder()
        val request = request("GET", "/gateway/terminal/stream?terminalId=${URLEncoder.encode(terminalID, "UTF-8")}")
        val socket = pools.webSocket.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) { trySend(ai.opencode.server.gravity.GravityTerminalEvent(connected=true)) }
            override fun onMessage(webSocket: WebSocket, text: String) {
                try {
                    if(text.length>8*1024*1024) throw IllegalArgumentException("Terminal frame too large")
                    val value = json.parseToJsonElement(text).jsonObject
                    if (value["type"]?.jsonPrimitive?.contentOrNull == "error") {
                        close(OpenCodeClientError("Terminal stream failed")); return
                    }
                    val output = value["output"]?.jsonPrimitive?.contentOrNull
                    val decoded = if (output != null) decoder.decode(Base64.getDecoder().decode(output)) else ""
                    val event = ai.opencode.server.gravity.GravityTerminalEvent(decoded,
                        value["title"]?.jsonPrimitive?.contentOrNull, value["exitCode"]?.jsonPrimitive?.intOrNull)
                    if (decoded.isNotEmpty() || event.title != null || event.exitCode != null) {
                        if(trySend(event).isFailure) close(OpenCodeClientError("Terminal output overflow; reconnect to recover scrollback"))
                    }
                    if (event.exitCode != null || value["type"]?.jsonPrimitive?.contentOrNull == "end") close()
                } catch (_: Exception) { close(OpenCodeClientError("Invalid terminal stream response")) }
            }
            override fun onFailure(webSocket: WebSocket, error: Throwable, response: Response?) { close(OpenCodeClientError("Terminal connection lost")) }
            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) { close() }
        })
        awaitClose { socket.cancel() }
    }

    suspend fun activityGraph(sessionID: String): ai.opencode.server.gravity.GravityActivityGraph {
        val summaries = trajectories().trajectorySummaries
        if (sessionID !in summaries) throw OpenCodeClientError("Session not found", statusCode = 404)
        val history = messages(sessionID, limit = 12)
        val swarm = try {
            get<MgySwarmGraph>("/gateway/swarm?cascadeId=${URLEncoder.encode(sessionID, "UTF-8")}&limit=1")
        } catch (error: OpenCodeClientError) {
            if (error.statusCode == 404 || error.statusCode == 501) null else throw error
        }
        return buildActivityGraph(sessionID, summaries, history.messages, swarm, java.time.Instant.now().toString())
    }

    suspend fun status(): MgyStatus = get("/gateway/status")

    suspend fun projects(): List<MgyProject> = get("/gateway/projects")

    suspend fun models(): MgyModelsResponse = post("/gateway/models", "{}")

    suspend fun quota(): MgyQuota = get("/gateway/quota")

    suspend fun commands(): JsonObject = get("/gateway/slash-commands")

    suspend fun findFiles(workspaceUri: String, query: String, limit: Int): MgyFileSearchResponse =
        post("/gateway/search/files", buildJsonObject {
            put("workspaceUri", workspaceUri)
            put("query", query)
            put("maxResults", limit.coerceIn(1, 100))
            put("includeDirectories", false)
        }.toString())

    suspend fun skills(workspaceUri: String?): MgySkillsResponse =
        post("/api/exa.language_server_pb.LanguageServerService/GetAllSkills", buildJsonObject {
            if (!workspaceUri.isNullOrBlank()) put("workspaceUris", JsonArray(listOf(JsonPrimitive(workspaceUri))))
        }.toString())

    suspend fun mcpStates(): MgyMcpStatesResponse =
        post("/api/exa.language_server_pb.LanguageServerService/GetMcpServerStates", "{}")

    suspend fun setMcpEnabled(name: String, enabled: Boolean) {
        post<JsonObject>("/gateway/mcp/toggle", buildJsonObject {
            put("serverName", name)
            put("enabled", enabled)
        }.toString())
    }

    suspend fun trajectories(): MgyTrajectorySummaries =
        post("/api/exa.language_server_pb.LanguageServerService/GetAllCascadeTrajectories", "{}")

    /** Creates the Antigravity conversation a new OpenCode session will live in. */
    suspend fun createCascade(workspaceUri: String?, projectId: String?, model: String?): String {
        val payload = buildJsonObject {
            put("workspaceUri",workspaceUri.orEmpty())
            projectId?.takeIf {it.isNotBlank()}?.let {put("projectId",it)}
                ?: if(workspaceUri.isNullOrBlank()) put("projectId","outside-of-project") else Unit
            put("prompt","")
            if(model!=null) put("model",model)
        }.toString()
        val response = post<MgyCreateCascadeResponse>("/gateway/cascade/new", payload)
        if (response.cascadeId.isBlank()) {
            throw OpenCodeClientError(response.error ?: "Gravity did not create the session")
        }
        return response.cascadeId
    }

    private val imageCache = MarkdownImageCache(16L * 1024 * 1024)

    suspend fun messages(cascadeId: String, limit: Int = 30, offset: Int? = null, includeImages: Boolean = false): MgyStreamUpdate {
        val encoded = URLEncoder.encode(cascadeId, "UTF-8")
        val query = buildString {
            append("/gateway/cascade/messages?cascadeId=").append(encoded)
            append("&limit=").append(limit)
            if (offset != null) append("&offset=").append(offset)
        }
        val update = get<MgyStreamUpdate>(query) { it.transcript }
        if (!includeImages) return update
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
        var previewBytes = 0
        return update.copy(messages = update.messages.map { message ->
            val images = message.imageUrls.mapIndexed { index, uri ->
                val id = "${message.clientMessageId ?: message.id}-image-$index"
                try {
                    val remaining = TimeUnit.NANOSECONDS.toMillis(deadline - System.nanoTime()).coerceAtLeast(1)
                    val fetched = if (previewBytes >= 16 * 1024 * 1024) null else
                        imageCache.image(uri) ?: withTimeoutOrNull(remaining) { imageBytes(uri) }
                    val bytes = fetched?.takeIf { previewBytes + it.size <= 16 * 1024 * 1024 }
                    previewBytes += bytes?.size ?: 0
                    OpenCodeImageAttachment(id, bytes ?: ByteArray(0), isUnavailable = bytes == null)
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    OpenCodeImageAttachment(id, isUnavailable = true)
                }
            }
            message.copy(resolvedImages = images)
        })
    }

    internal suspend fun imageBytes(uri: String): ByteArray {
        imageCache.image(uri)?.let { return it }
        if (uri.startsWith("data:image/")) {
            val encoded = uri.substringAfter(',', "")
            if (encoded.length > 3 * 1024 * 1024) throw OpenCodeClientError("Image exceeds the preview size limit")
            val bytes = Base64.getDecoder().decode(encoded)
            if (bytes.size > 2 * 1024 * 1024) throw OpenCodeClientError("Image exceeds the preview size limit")
            return bytes
        }
        val target = if (uri.startsWith("http://") || uri.startsWith("https://")) uri.toHttpUrl()
            else (baseUrl + "/api/v1/files/raw?uri=" + URLEncoder.encode(MgyMapping.fileUriToPath(uri).orEmpty(), "UTF-8") + "&preview=1").toHttpUrl()
        val base = baseUrl.toHttpUrl()
        val builder = Request.Builder().url(target)
        if (target.scheme == base.scheme && target.host == base.host && target.port == base.port) {
            builder.header("Authorization", "Bearer $token")
        }
        val bytes = suspendCancellableCoroutine<ByteArray> { continuation ->
            val call = pools.client.newCall(builder.build())
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, error: IOException) {
                    if (continuation.isActive) continuation.resumeWithException(error)
                }
                override fun onResponse(call: Call, response: Response) {
                    val result = runCatching {
                        response.use {
                            if (!it.isSuccessful) throw OpenCodeClientError("Could not load image", it.code)
                            it.body.byteStream().use { input ->
                                val content = input.readNBytes(2 * 1024 * 1024 + 1)
                                if (content.size > 2 * 1024 * 1024) throw OpenCodeClientError("Image exceeds the preview size limit")
                                content
                            }
                        }
                    }
                    if (continuation.isActive) continuation.resumeWith(result)
                }
            })
        }
        imageCache.insert(bytes, uri)
        return bytes
    }

    /** Live snapshots for one conversation. Gravity sends full snapshots unless `delta=1` is requested. */
    fun stream(cascadeId: String): Flow<MgyStreamUpdate> = callbackFlow {
        val scheme = if (baseUrl.startsWith("https://", ignoreCase = true)) "wss" else "ws"
        val hostAndPath = baseUrl.substringAfter("://")
        val encoded = URLEncoder.encode(cascadeId, "UTF-8")
        val url = "$scheme://$hostAndPath/gateway/cascade/stream?cascadeId=$encoded&format=messages"
        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $token")
            .build()
        val socket = pools.webSocket.newWebSocket(request, object : WebSocketListener() {
            override fun onMessage(webSocket: WebSocket, text: String) {
                val update = runCatching { json.decodeFromString<MgyStreamUpdate>(text) }.getOrNull() ?: return
                trySend(update)
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                close(OpenCodeClientError("Gravity stream failed: ${t.message ?: "connection lost"}"))
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                close()
            }
        })
        awaitClose { socket.cancel() }
    }

    /** The gateway's conversation-list changes; frames carry only a revision, not list data. */
    fun events(silenceTimeoutMs: Long = EVENTS_SILENCE_TIMEOUT_MS): Flow<MgyEventFrame> = callbackFlow {
        val scheme = if (baseUrl.startsWith("https://", ignoreCase = true)) "wss" else "ws"
        val hostAndPath = baseUrl.substringAfter("://")
        val request = Request.Builder()
            .url("$scheme://$hostAndPath/gateway/events")
            .header("Authorization", "Bearer $token")
            .build()
        val lastFrameAtNanos = AtomicLong(System.nanoTime())
        val socket = pools.webSocket.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                lastFrameAtNanos.set(System.nanoTime())
                val encoding = response.header("Content-Encoding").orEmpty()
                val transfer = response.header("Transfer-Encoding").orEmpty()
                val via = response.header("Via").orEmpty()
                val server = response.header("Server").orEmpty()
                AppLog.stream.notice { "Events open enc=$encoding transfer=$transfer via=$via server=$server" }
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                lastFrameAtNanos.set(System.nanoTime())
                val frame = runCatching { json.decodeFromString<MgyEventFrame>(text) }.getOrNull()
                if (frame == null) {
                    AppLog.stream.notice { "Events frame decode failed" }
                    return
                }
                trySend(frame)
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                AppLog.stream.notice { "Events failed: ${response?.code ?: t::class.java.simpleName} ${t.message.orEmpty().take(120)}" }
                close(OpenCodeClientError("Gravity events connection failed", statusCode = response?.code))
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                AppLog.stream.notice { "Events closed: $code ${reason.take(80)}" }
                close()
            }
        })
        val checkIntervalMs = minOf(5_000L, (silenceTimeoutMs / 4).coerceAtLeast(50L))
        val watchdog = launch {
            while (isActive) {
                delay(checkIntervalMs)
                val elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - lastFrameAtNanos.get())
                if (elapsedMs >= silenceTimeoutMs) {
                    AppLog.stream.notice { "Events silent for ${elapsedMs}ms, cancelling socket" }
                    socket.cancel()
                    close(OpenCodeClientError("Gravity events stream timed out"))
                    break
                }
            }
        }
        awaitClose {
            AppLog.stream.notice { "Events flow closing" }
            watchdog.cancel()
            socket.cancel()
        }
    }

    suspend fun sendMessage(
        cascadeId: String,
        text: String,
        model: String? = null,
        clientMessageId: String? = null,
        /** 1 = steer at the next step, 2 = queue until idle; null sends into an idle cascade. */
        deliveryStrategy: Int? = null,
        attachments: List<OpenCodeOutgoingAttachment> = emptyList(),
        commandName: String? = null,
        quotes: List<OpenCodeQuote> = emptyList(),
        extraHeaders: Map<String, String> = emptyMap(),
    ) {
        val payload = buildString {
            append("{\"cascadeId\":").append(jsonString(cascadeId))
            val allMedia = ArrayList<OpenCodeOutgoingAttachment>()
            fun registerBlockMedia(blockAttachments: List<OpenCodeOutgoingAttachment>): List<String> =
                blockAttachments.map { att ->
                    allMedia += att
                    val idx = allMedia.size
                    val kind = if (att.isImage) "Image" else "File"
                    val name = att.name?.trim()?.takeIf { it.isNotEmpty() }
                    if (name != null) "$kind #$idx ($name)" else "$kind #$idx"
                }

            val items = buildList {
                if (commandName != null) add(buildJsonObject {
                    put("item", buildJsonObject {
                        put("slashCommand", buildJsonObject { put("info", buildJsonObject { put("name", commandName) }) })
                    })
                })
                var brickIndex = 0
                for ((quoteIndex, quote) in quotes.withIndex()) {
                    val mediaLabels = registerBlockMedia(quote.attachments)
                    val trimmedComment = quote.comment?.trim()?.takeIf { it.isNotEmpty() }
                    if (quote.isBrick) {
                        brickIndex += 1
                        val header = if (mediaLabels.isNotEmpty()) {
                            "[Brick $brickIndex — ${mediaLabels.joinToString(", ")}]"
                        } else {
                            "[Brick $brickIndex]"
                        }
                        val blockText = if (trimmedComment != null) "$header\n$trimmedComment\n\n" else "$header\n\n"
                        add(buildJsonObject { put("text", blockText) })
                    } else if (deliveryStrategy != null) {
                        val quotedLines = quote.text.trim()
                            .replace("\r\n", "\n")
                            .lines()
                            .joinToString("\n") { "> $it" }
                        val quoteBlock = "[Quote]\n$quotedLines\n[/Quote]"
                        val blockText = if (mediaLabels.isNotEmpty() && trimmedComment != null) {
                            "$quoteBlock\n[Attached to quote: ${mediaLabels.joinToString(", ")}]\n$trimmedComment\n\n"
                        } else if (mediaLabels.isNotEmpty()) {
                            "$quoteBlock\n[Attached to quote: ${mediaLabels.joinToString(", ")}]\n\n"
                        } else if (trimmedComment != null) {
                            "$quoteBlock\n$trimmedComment\n\n"
                        } else {
                            "$quoteBlock\n\n"
                        }
                        add(buildJsonObject { put("text", blockText) })
                    } else {
                        add(buildJsonObject {
                            put("item", buildJsonObject {
                                put("textBlock", buildJsonObject {
                                    put("content", quote.text)
                                    put("label", "Quote")
                                })
                            })
                        })
                        val isLastNonBrick = quotes.drop(quoteIndex + 1).none { !it.isBrick }
                        val hasBricksAfter = quotes.drop(quoteIndex + 1).any { it.isBrick }
                        if (mediaLabels.isNotEmpty() && trimmedComment != null) {
                            add(buildJsonObject { put("text", "[Attached to quote: ${mediaLabels.joinToString(", ")}]\n$trimmedComment\n\n") })
                        } else if (mediaLabels.isNotEmpty()) {
                            add(buildJsonObject { put("text", "[Attached to quote: ${mediaLabels.joinToString(", ")}]\n\n") })
                        } else if (trimmedComment != null) {
                            add(buildJsonObject { put("text", "$trimmedComment\n\n") })
                        } else if (isLastNonBrick && !hasBricksAfter && text.isNotEmpty()) {
                            add(buildJsonObject { put("text", "\n\n") })
                        }
                    }
                }
                if (text.isNotEmpty()) add(buildJsonObject { put("text", if (commandName == null) text else " $text") })
            }
            allMedia.addAll(attachments)
            append(",\"items\":").append(JsonArray(items))
            if (model != null) append(",\"model\":").append(jsonString(model))
            if (deliveryStrategy != null) append(",\"deliveryStrategy\":").append(deliveryStrategy)
            if (allMedia.isNotEmpty()) {
                val media = JsonArray(allMedia.map { attachment ->
                    if (attachment.data.isEmpty()) throw OpenCodeClientError("The attachment has no local content. Attach the file again.")
                    buildJsonObject {
                        put("inlineData", Base64.getEncoder().encodeToString(attachment.data))
                        put("mimeType", attachment.mime)
                    }
                })
                append(",\"media\":").append(media)
            }
            append('}')
        }
        execute(
            request(
                method = "POST",
                path = "/api/exa.language_server_pb.LanguageServerService/SendUserCascadeMessage",
                body = payload,
                headers = buildMap {
                    clientMessageId?.let { put("X-Client-Message-Id", it) }
                    putAll(extraHeaders)
                },
            ),
        )
    }

    suspend fun executeRevert(cascadeId: String, stepIndex: Int, conversationOnly: Boolean = false) {
        post<JsonObject>("/gateway/cascade/revert/execute", buildJsonObject {
            put("cascadeId", cascadeId)
            put("stepIndex", stepIndex)
            if (conversationOnly) put("conversationOnly", true)
        }.toString())
    }

    suspend fun stopSubagent(conversationID: String) {
        post<JsonObject>("/gateway/subagent/stop", buildJsonObject { put("conversationId", conversationID) }.toString())
    }

    suspend fun backgroundTasks(): MgyBackgroundTasksResponse = get("/gateway/tasks/background")

    suspend fun backgroundTaskLog(conversationID: String, taskID: String, maxBytes: Int): MgyBackgroundTaskLog =
        post("/gateway/tasks/background/log", buildJsonObject {
            put("conversationId", conversationID)
            put("taskId", taskID)
            put("maxBytes", maxBytes)
        }.toString())

    suspend fun stopBackgroundTask(cascadeID: String, taskID: String) {
        post<JsonObject>("/gateway/cascade/task/stop", buildJsonObject {
            put("cascadeId", cascadeID)
            put("taskId", taskID)
        }.toString())
    }

    suspend fun cancel(cascadeId: String) {
        execute(
            request(
                method = "POST",
                path = "/api/exa.language_server_pb.LanguageServerService/CancelCascadeInvocation",
                body = "{\"cascadeId\":${jsonString(cascadeId)}}",
            ),
        )
    }

    suspend fun deleteCascade(cascadeId: String) {
        execute(
            request(
                method = "POST",
                path = "/api/exa.language_server_pb.LanguageServerService/DeleteCascadeTrajectory",
                body = "{\"cascadeId\":${jsonString(cascadeId)}}",
            ),
        )
    }

    suspend fun directories(path: String?): JsonObject =
        get("/gateway/fs/dirs" + (path?.let { "?path=${URLEncoder.encode(it, "UTF-8")}" } ?: ""))

    suspend fun fork(cascadeId: String): String {
        val update = messages(cascadeId, 1)
        val result = post<JsonObject>("/gateway/cascade/fork", buildJsonObject {
            put("cascadeId", cascadeId)
            put("stepIndex", (update.totalSteps - 1).coerceAtLeast(0))
            put("createWorktree", false)
        }.toString())
        return result["cascadeId"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() }
            ?: throw OpenCodeClientError("Gravity could not fork the conversation")
    }

    suspend fun replyInteraction(
        cascadeId: String,
        formID: String,
        answers: Map<String, OpenCodeFormValue>,
        skipped: Boolean = false,
    ) {
        val interaction = messages(cascadeId, 1).pendingInteraction
            ?: throw OpenCodeClientError("This request has already been resolved. Refresh the conversation.")
        if (MgyMapping.interactionId(interaction) != formID) {
            throw OpenCodeClientError("The pending request changed. Review the current request before answering.")
        }
        val questions = MgyMapping.interactionQuestions(interaction)
        val responses = questions.mapIndexed { index, question ->
            val answer = answers[index.toString()]
            val values = when (answer) {
                is OpenCodeFormValue.Str -> listOf(answer.value)
                is OpenCodeFormValue.Strings -> answer.values
                else -> emptyList()
            }
            val selected = values.filter { value -> question.options.any { it.id == value } }
            val writeIn = values.filter { value -> question.options.none { it.id == value } }.joinToString("\n")
            buildJsonObject {
                put("questionIndex", index)
                put("selectedOptionIds", JsonArray(selected.map(::JsonPrimitive)))
                put("writeInResponse", writeIn)
                put("skipped", skipped)
            }
        }
        val first = responses.first()
        val optionId = first["selectedOptionIds"]!!.jsonArray.firstOrNull()?.jsonPrimitive?.content
            ?: if (skipped) "" else "__write_in__"
        val option = interaction.options.firstOrNull { it.id == optionId }
        val permission = interaction.type in setOf("permission", "file_permission")
        val deny = option?.isDeny == true || optionId in setOf("deny", "deny_with_feedback") ||
            (permission && optionId in setOf("5", "__write_in__"))
        val payload = buildJsonObject {
            put("cascadeId", cascadeId)
            put("trajectoryId", interaction.trajectoryId)
            put("stepIndex", interaction.stepIndex)
            put("substepIndex", interaction.substepIndex)
            put("type", interaction.type)
            put("optionId", optionId)
            put("scope", option?.scope ?: 1)
            put("allow", !skipped && !deny)
            put("writeInResponse", first["writeInResponse"]!!)
            put("target", interaction.target.orEmpty())
            put("skipped", skipped)
            put("questionResponses", if (questions.size > 1 || questions.first().isMultiSelect) JsonArray(responses) else JsonNull)
        }
        val result = post<JsonObject>("/gateway/cascade/interaction", payload.toString())
        if (result["status"]?.jsonPrimitive?.content == "error") {
            throw OpenCodeClientError("Gravity could not submit the response")
        }
    }

    suspend fun rpc(method: String, payload: JsonObject, extraHeaders: Map<String, String> = emptyMap()): JsonObject =
        post("/api/exa.language_server_pb.LanguageServerService/$method", payload.toString(), extraHeaders)

    suspend fun writeActiveModel(cascadeId: String, model: String) {
        rpc(
            method = "JetboxWriteState",
            payload = buildJsonObject {
                put("appState", buildJsonObject {
                    put("lastSelectedAgentModel", JsonPrimitive(model))
                })
            },
            extraHeaders = mapOf("X-Cascade-Id" to cascadeId),
        )
    }

    suspend fun updateAnnotations(cascadeId: String, annotations: JsonObject) {
        rpc("UpdateConversationAnnotations", buildJsonObject {
            put("cascadeIds", JsonArray(listOf(JsonPrimitive(cascadeId))))
            put("annotations", annotations)
            put("mergeAnnotations", true)
        })
    }

    suspend fun archive(cascadeId: String, archived: Boolean) {
        updateAnnotations(cascadeId, buildJsonObject { put("archived", archived) })
    }

    suspend fun upload(file: File, name: String): String {
        val request = request("POST", "/api/v1/attachments", "").newBuilder()
            .header("X-File-Name", URLEncoder.encode(name, "UTF-8").replace("+", "%20"))
            .post(file.asRequestBody("application/octet-stream".toMediaType()))
            .build()
        val result = decode<JsonObject>(execute(request))
        return result["path"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() }
            ?: throw OpenCodeClientError("Gravity did not return the uploaded file path")
    }

    private suspend inline fun <reified T> get(path: String, noinline clientSelector: (HttpPools) -> OkHttpClient = { it.client }): T {
        val body = execute(request("GET", path), clientSelector)
        return withContext(Dispatchers.Default) { decode<T>(body) }
    }

    private suspend inline fun <reified T> post(path: String, body: String, extraHeaders: Map<String, String> = emptyMap()): T {
        val response = execute(request("POST", path, body, headers = extraHeaders))
        return withContext(Dispatchers.Default) { decode<T>(response) }
    }

    private inline fun <reified T> decode(body: String): T = try {
        json.decodeFromString<T>(body)
    } catch (error: Exception) {
        throw OpenCodeClientError("Gravity returned an unexpected response: ${error.message ?: "decode failed"}")
    }

    private fun request(
        method: String,
        path: String,
        body: String? = null,
        headers: Map<String, String> = emptyMap(),
    ): Request = try {
        val builder = Request.Builder()
            .url(baseUrl + path)
            .apply { if (token.isNotEmpty()) header("Authorization", "Bearer $token") }
            .header("Accept", "application/json")
            .header("Connect-Protocol-Version", "1")
        for ((name, value) in headers) builder.header(name, value)
        if (body == null) {
            builder.method(method, null).build()
        } else {
            builder.method(method, body.toRequestBody(JSON_MEDIA_TYPE)).build()
        }
    } catch (_: IllegalArgumentException) {
        throw OpenCodeClientError("Invalid Gravity address or token. Check the server URL and paste the token again.")
    }

    private suspend fun execute(request: Request, httpClient: OkHttpClient): String =
        execute(request) { httpClient }

    private suspend fun execute(
        request: Request,
        clientSelector: (HttpPools) -> OkHttpClient = { it.client },
    ): String {
        val endpoint = "${request.method} ${request.url.encodedPath}"
        var last: OpenCodeClientError? = null
        for (attempt in 0 until 3) {
            try {
                val response = clientSelector(pools).newCall(request).awaitReply()
                if (response.code !in 200 until 300) {
                    val detail = runCatching {
                        json.parseToJsonElement(response.body).jsonObject["error"]?.jsonPrimitive?.contentOrNull
                    }.getOrNull()?.trim()?.takeIf { it.isNotEmpty() }?.take(160)
                    val suffix = if (detail != null) " ($detail)" else ""
                    throw OpenCodeClientError(message = "Gravity: HTTP ${response.code} on $endpoint$suffix", statusCode = response.code)
                }
                return response.body
            } catch (error: OpenCodeClientError) {
                if (error.statusCode in RETRYABLE_STATUS && attempt < 2 && canRetry(request)) {
                    last = error
                    delay(500L * (attempt + 1))
                } else {
                    throw error
                }
            } catch (error: IOException) {
                if (attempt < 2 && canRetry(request)) {
                    last = OpenCodeClientError("Couldn’t reach Gravity: ${error.message ?: "connection failed"}")
                    if (attempt == 0) pools.base.connectionPool.evictAll()
                    delay(350L * (attempt + 1))
                } else {
                    throw OpenCodeClientError("Couldn’t reach Gravity: ${error.message ?: "connection failed"}")
                }
            } catch (_: IllegalArgumentException) {
                throw OpenCodeClientError("Invalid Gravity request. Check the server URL and token.")
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                throw OpenCodeClientError("Gravity request failed: ${error.javaClass.simpleName}: ${error.message ?: "unexpected error"}")
            }
        }
        throw last ?: OpenCodeClientError("Couldn’t reach Gravity")
    }

    private data class HttpReply(val code: Int, val body: String)

    private suspend fun Call.awaitReply(): HttpReply = suspendCancellableCoroutine { continuation ->
        continuation.invokeOnCancellation { cancel() }
        enqueue(object : Callback {
            override fun onFailure(call: Call, error: IOException) {
                if (continuation.isActive) continuation.resumeWithException(error)
            }
            override fun onResponse(call: Call, response: Response) {
                val result = runCatching { response.use { HttpReply(it.code, it.body?.string().orEmpty()) } }
                if (continuation.isActive) continuation.resumeWith(result)
            }
        })
    }

    private fun canRetry(request: Request): Boolean =
        request.method == "GET" || request.header("X-Client-Message-Id") != null ||
            request.url.encodedPath == "/gateway/search/files" ||
            request.url.encodedPath.substringAfterLast('/') in setOf("GetAllCascadeTrajectories", "models", "GetAllSkills", "GetMcpServerStates")

    private fun jsonString(value: String): String = buildString {
        append('"')
        for (ch in value) {
            when (ch) {
                '"' -> append("\\\"")
                '\\' -> append("\\\\")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> if (ch < ' ') append("\\u%04x".format(ch.code)) else append(ch)
            }
        }
        append('"')
    }

    companion object {
        const val EVENTS_SILENCE_TIMEOUT_MS = 20_000L
        private val JSON_MEDIA_TYPE = "application/json".toMediaType()
        private val RETRYABLE_STATUS = setOf(502, 503, 504)
    }
}
