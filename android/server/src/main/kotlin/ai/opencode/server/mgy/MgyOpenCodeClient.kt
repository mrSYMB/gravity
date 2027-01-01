package ai.opencode.server.mgy

import ai.opencode.core.dependencies.dependency
import ai.opencode.core.sharing.SharedKeys
import ai.opencode.core.sharing.shared
import ai.opencode.server.ServerSharedKeys
import ai.opencode.server.live.MarkdownImageCache
import ai.opencode.server.live.markdownImageCacheKey
import ai.opencode.server.OpenCodeClient
import ai.opencode.server.OpenCodeClientError
import ai.opencode.server.OpenCodeServer
import ai.opencode.server.OpenCodeServerEvent
import ai.opencode.server.ServerID
import ai.opencode.server.model.*
import kotlinx.serialization.json.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flow
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap

/**
 * The `OpenCodeClient` the OpenCode UI runs against, backed by the Gravity gateway.
 *
 * Every navigation, composer and transcript screen still sees the same models and events;
 * only the source of truth changed. mgy's conversations are projected into sessions, its
 * messages and tool details into transcript items, and its model catalog into the picker.
 */
internal object MgyOpenCodeClient {

    private val apis = ConcurrentHashMap<OpenCodeServer, MgyApi>()
    private val selectedModels = ConcurrentHashMap<String, String>()
    private val serverSessionModels = ConcurrentHashMap<String, OpenCodeModelRef>()
    private val userSwitchedSessions = ConcurrentHashMap<String, Long>()
    private val catalogIndexes = ConcurrentHashMap<String, MgyModelCatalogIndex>()

    /** Seeds a new stream; each collector owns its subsequent diff baseline. */
    private val latestSnapshots = ConcurrentHashMap<String, Map<String, MgyTrajectorySummary>>()

    /** Maps replacement clientMessageIds created by Queue->Steer promotion back to the original queued inputID. */
    private val promotedInputAliases = ConcurrentHashMap<String, String>()
    private val aliasToActualClientID = ConcurrentHashMap<String, String>()

    private data class QueuedSendPayload(
        val text: String,
        val attachments: List<OpenCodeOutgoingAttachment>,
        val quotes: List<OpenCodeQuote>,
    )

    private val queuedPayloadsLock = Any()
    private val queuedPayloads = LinkedHashMap<String, QueuedSendPayload>()

    private fun rememberQueuedPayload(id: String, payload: QueuedSendPayload) {
        if (id.isBlank()) return
        synchronized(queuedPayloadsLock) {
            queuedPayloads.remove(id)
            queuedPayloads[id] = payload
            while (queuedPayloads.size > MAX_QUEUED_PAYLOAD_CACHE) {
                val oldest = queuedPayloads.entries.firstOrNull()?.key ?: break
                queuedPayloads.remove(oldest)
            }
        }
    }

    private fun lookupQueuedPayload(vararg ids: String?): QueuedSendPayload? {
        synchronized(queuedPayloadsLock) {
            for (id in ids) {
                if (id.isNullOrBlank()) continue
                queuedPayloads[id]?.let { return it }
            }
        }
        return null
    }

    internal fun resetConnections() {
        apis.values.forEach { it.resetPools() }
    }

    private fun recordPromotedAlias(originalInputID: String, replacementID: String) {
        if (promotedInputAliases.size > 256) promotedInputAliases.clear()
        if (aliasToActualClientID.size > 256) aliasToActualClientID.clear()
        promotedInputAliases[replacementID] = originalInputID
        aliasToActualClientID[originalInputID] = replacementID
    }

    private fun canonicalizePromotedIDs(update: MgyStreamUpdate): MgyStreamUpdate {
        if (promotedInputAliases.isEmpty()) return update
        var changed = false
        val mapped = update.messages.map { message ->
            val cid = message.clientMessageId
            val original = if (cid != null) promotedInputAliases[cid] else null
            if (original != null && original != cid) {
                changed = true
                message.copy(clientMessageId = original)
            } else {
                message
            }
        }
        return if (changed) update.copy(messages = mapped) else update
    }

    internal suspend fun activityGraph(server: OpenCodeServer, sessionID: String) = api(server).activityGraph(sessionID)

    /** The real cascade behind a client-generated new session id, so retries don't duplicate it. */
    private val createdSessions = ConcurrentHashMap<String, OpenCodeSession>()
    private val creationMutex = Mutex()

    internal fun remoteApi(server: OpenCodeServer): MgyApi = api(server)

    internal fun invalidateCatalog(server: OpenCodeServer) {
        catalogIndexes.remove(server.persistenceID)
    }

    private fun api(server: OpenCodeServer): MgyApi =
        apis.getOrPut(server) { MgyApi(server) }

    private fun sessionKey(server: OpenCodeServer, sessionID: String): String =
        "${server.persistenceID}|$sessionID"

    private suspend fun ensureCatalogIndex(server: OpenCodeServer): MgyModelCatalogIndex? =
        catalogIndexes[server.persistenceID]
            ?: runCatching { MgyMapping.catalogWithIndex(api(server).models()) }.getOrNull()
                ?.also { catalogIndexes[server.persistenceID] = it }

    private suspend fun resolveRawModelID(server: OpenCodeServer, ref: OpenCodeModelRef): String? {
        val index = if (catalogIndexes[server.persistenceID] != null) {
            catalogIndexes[server.persistenceID]
        } else {
            ensureCatalogIndex(server)
        }
        val resolved = index?.resolveRawModelID(ref) ?: ref.id
        return resolved.takeUnless { it.startsWith("group:") }
    }

    private fun normalizeModelRef(server: OpenCodeServer, ref: OpenCodeModelRef): OpenCodeModelRef =
        catalogIndexes[server.persistenceID]?.toGroupedRef(ref.id) ?: ref

    private fun savedSessionModel(server: OpenCodeServer, sessionID: String): OpenCodeModelRef? =
        shared(ServerSharedKeys.mgySessionModels).value[sessionKey(server, sessionID)]
            ?.let { normalizeModelRef(server, it) }

    private fun savedDefaultModel(server: OpenCodeServer): OpenCodeModelRef? =
        shared(ServerSharedKeys.mgyDefaultModels).value[server.persistenceID]
            ?.let { normalizeModelRef(server, it) }

    internal suspend fun resolvedSendModel(server: OpenCodeServer, sessionID: String): String? {
        PromptContext.model.current()?.let { ref ->
            resolveRawModelID(server, ref)?.let { return it }
        }
        selectedModels[sessionKey(server, sessionID)]?.takeUnless { it.startsWith("group:") }?.let { return it }
        val ref = savedSessionModel(server, sessionID) ?: return null
        return resolveRawModelID(server, ref)
    }

    private suspend fun resolvedCreateModel(server: OpenCodeServer, sessionID: String): String? =
        resolvedSendModel(server, sessionID)
            ?: savedDefaultModel(server)?.let { resolveRawModelID(server, it) }

    private suspend fun observeServerModel(
        server: OpenCodeServer,
        sessionID: String,
        rawModel: String?,
    ): OpenCodeModelRef? {
        val raw = rawModel?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val index = ensureCatalogIndex(server)
        val ref = index?.toGroupedRef(raw) ?: OpenCodeModelRef(raw, "antigravity")
        val key = sessionKey(server, sessionID)
        serverSessionModels[key] = ref
        val switchedAt = userSwitchedSessions[key]
        val recentlySwitchedByUser = switchedAt != null && System.currentTimeMillis() - switchedAt < USER_SWITCH_GRACE_MILLIS
        if (!recentlySwitchedByUser) {
            selectedModels[key] = raw
            shared(ServerSharedKeys.mgySessionModels).update { it + (key to ref) }
        }
        return ref
    }

    private fun OpenCodeSession.withSavedModel(server: OpenCodeServer): OpenCodeSession =
        if (model != null) this else copy(model = serverSessionModels[sessionKey(server, id)] ?: savedSessionModel(server, id))

    /** The probe shared by the connection screen and ServerLink's address race. */
    internal suspend fun health(server: OpenCodeServer) {
        val status = api(server).status()
        MgyCompatibilityStore.update(server.persistenceID, status.compat)
        if (status.status != "connected" || status.upstream?.is_healthy == false) {
            throw OpenCodeClientError("Gravity is not connected to Antigravity")
        }
    }

    val liveValue: OpenCodeClient = OpenCodeClient(
        health = ::health,
        redeemPairing = GravityPairing::redeem,
        homeSnapshot = { server ->
            val mgy = api(server)
            val projects = MgyMapping.projects(mgy.projects())
            val trajectories = mgy.trajectories().trajectorySummaries
            val sessions = MgyMapping.sessions(trajectories, projects).map { it.withSavedModel(server) }
            val roots = sessions.filter { it.parentID == null && !it.isArchived }
            val activeIDs = trajectories.filterValues { MgyMapping.isRunning(it) }.keys
            latestSnapshots[server.persistenceID] = trajectories
            val parents = activeIDs.mapNotNull { id ->
                trajectories[id]?.trajectoryMetadata?.parentConversationId?.let { id to it }
            }.toMap()
            OpenCodeHomeSnapshot(
                projects = projects,
                sessions = roots,
                activeSessionIDs = activeIDs,
                activeSessionParents = parents.ifEmpty { null },
                nextCursor = null,
            )
        },
        activeSessionParents = { server, activeIDs, _ ->
            if (activeIDs.isEmpty()) {
                emptyMap()
            } else {
                val trajectories = api(server).trajectories().trajectorySummaries
                activeIDs.mapNotNull { id ->
                    trajectories[id]?.trajectoryMetadata?.parentConversationId?.let { id to it }
                }.toMap()
            }
        },
        homeAttention = { server, _, _ ->
            api(server).trajectories().trajectorySummaries
                .filterValues { MgyMapping.isAttention(it) }
                .keys
        },
        searchSessions = { server, query, limit ->
            val text = query.trim()
            val mgy = api(server)
            val projects = MgyMapping.projects(mgy.projects())
            MgyMapping.sessions(mgy.trajectories().trajectorySummaries, projects)
                .filter { it.parentID == null && !it.isArchived && (text.isEmpty() || it.title.contains(text, ignoreCase = true)) }
                .take(limit)
                .map { it.withSavedModel(server) }
        },
        sessionPage = { server, request, limit ->
            val mgy = api(server)
            val projects = MgyMapping.projects(mgy.projects())
            val sessions = MgyMapping.sessions(mgy.trajectories().trajectorySummaries, projects)
                .filter { it.parentID == null && !it.isArchived }
                .map { it.withSavedModel(server) }
            when (request) {
                is OpenCodeSessionPageRequest.Search ->
                    OpenCodeSessionPage(
                        sessions.filter { it.title.contains(request.text, ignoreCase = true) }.take(limit),
                        null,
                    )

                is OpenCodeSessionPageRequest.After -> OpenCodeSessionPage(emptyList(), null)
            }
        },
        transcript = { server, sessionID, limit ->
            val update = canonicalizePromotedIDs(api(server).messages(sessionID, limit, includeImages = true))
            val observedModel = observeServerModel(server, sessionID, update.activeModel)
            ai.opencode.server.live.TranscriptContextCapture.current.current()?.record(
                value = MgyMapping.contextReading(update, observedModel),
                cursor = ai.opencode.server.live.CursorPayload(
                    next = if (update.hasMore) update.nextOffset.toString() else null,
                ),
                messageCount = update.messages.size,
                observedModel = observedModel,
            )
            MgyMapping.transcript(update)
        },
        message = { server, sessionID, messageID ->
            val items = MgyMapping.transcript(canonicalizePromotedIDs(api(server).messages(sessionID, 80, includeImages = true)))
            items.filter { it.id == messageID || it.id.startsWith("$messageID-") }
                .ifEmpty { throw OpenCodeClientError("Message not found", statusCode = 404) }
        },
        sendPrompt = { server, sessionID, text, attachments, files, messageID, delivery ->
            val pasted = attachments.mapNotNull { it.pastedText }
            val prompt = (listOf(promptText(text, files, PromptContext.mentions.current())) + pasted)
                .filter { it.isNotBlank() }.joinToString("\n\n")
            val media = attachments.filter { it.pastedText == null }
            val quotes = PromptContext.quotes.current()
            if (prompt.isBlank() && media.isEmpty() && quotes.isEmpty()) throw OpenCodeClientError("The prompt is empty.")
            val mgy = api(server)
            val running = runningNow(server, sessionID)
            val strategy = if (!running) null else if (delivery == OpenCodeDelivery.Queue) 2 else DELIVERY_NEXT_INVOCATION
            if (strategy != null && (media.isNotEmpty() || quotes.any { it.attachments.isNotEmpty() })) {
                rememberQueuedPayload(messageID, QueuedSendPayload(prompt, media, quotes))
            }
            mgy.sendMessage(sessionID, prompt, resolvedSendModel(server, sessionID), messageID, strategy, media, quotes = quotes)
        },
        sendDeliveredPrompt = { server, sessionID, text, delivery ->
            val messageID = PromptContext.messageID.current() ?: ai.opencode.server.ServerIDClient.currentMessageID()
            val running = runningNow(server, sessionID)
            val strategy = if (!running) null else if (delivery == OpenCodeDelivery.Queue) 2 else 1
            val mgy = api(server)
            val prompt = promptText(text, emptyList(), PromptContext.mentions.current())
            val quotes = PromptContext.quotes.current()
            if (prompt.isBlank() && quotes.isEmpty()) throw OpenCodeClientError("The prompt is empty.")
            mgy.sendMessage(sessionID, prompt, resolvedSendModel(server, sessionID), messageID, strategy, quotes = quotes)
            val admitted = kotlinx.coroutines.withTimeoutOrNull(30_000) {
                while (true) {
                    val update = mgy.messages(sessionID, 30)
                    if (update.messages.any { it.clientMessageId == messageID || it.id == messageID } ||
                        update.queuedMessages.any { it.clientMessageId == messageID || it.id == messageID }) break
                    delay(250)
                }
                true
            }
            if (admitted != true) throw OpenCodeClientError("Gravity acknowledged the message, but delivery is not visible yet.")
            messageID
        },
        assistantReply = { server, sessionID, after -> replyAfter(server, sessionID, after, false) },
        runReply = { server, sessionID, after -> replyAfter(server, sessionID, after, true) },
        uploadFile = { server, _, file, name ->
            flow {
                emit(OpenCodeUploadEvent.Progress(0))
                val path = api(server).upload(file, name)
                emit(OpenCodeUploadEvent.Progress(file.length()))
                emit(OpenCodeUploadEvent.Finished(path))
            }
        },
        waitForIdle = { server, sessionID ->
            kotlinx.coroutines.withTimeout(120_000) {
                while (runningNow(server, sessionID)) delay(1_000)
            }
        },
        isSessionActive = { server, sessionID -> runningNow(server, sessionID) },
        runMessages = { server, sessionID, cursor ->
            val update = canonicalizePromotedIDs(api(server).messages(sessionID, 80, cursor?.toIntOrNull()))
            OpenCodeRunMessagesPage(update.messages.map { message ->
                OpenCodeRunMessage(
                    id = message.clientMessageId ?: message.id,
                    type = if (message.type == "agent") "assistant" else message.type,
                    text = message.text,
                    launches = message.subagent?.let { listOf(OpenCodeRunMessage.Launch(it.conversationId, it.prompt)) }.orEmpty(),
                )
            }, if (update.hasMore) update.nextOffset.toString() else null)
        },
        interrupt = { server, sessionID ->
            if (!runningNow(server, sessionID)) {
                false
            } else {
                api(server).cancel(sessionID)
                true
            }
        },
        createSession = { server, directory, id ->
            val requestedID = id ?: ServerID.newSessionID()
            creationMutex.withLock { createdSession(server, directory, requestedID) }
        },
        deleteSession = { server, sessionID ->
            api(server).deleteCascade(sessionID)
            forgetSession(server, sessionID)
        },
        sessionFamily = { server, root ->
            val mgy = api(server)
            val summaries = mgy.trajectories().trajectorySummaries
            val sessions = MgyMapping.sessions(summaries, MgyMapping.projects(mgy.projects()))
                .map { it.withSavedModel(server) }
            val ids = mutableSetOf(root.id)
            var expanded: Boolean
            do {
                expanded = false
                for (session in sessions) {
                    if (session.parentID in ids && ids.add(session.id)) expanded = true
                }
            } while (expanded)
            OpenCodeSessionFamily(sessions.filter { it.id in ids }, summaries.filter { it.key in ids && MgyMapping.isRunning(it.value) }.keys)
        },
        modelCatalog = { server, _ ->
            val indexed = MgyMapping.catalogWithIndex(api(server).models())
            catalogIndexes[server.persistenceID] = indexed
            val models = indexed.catalog.models
            val savedModel = savedDefaultModel(server)?.let { models.model(it) }
            val recentModel = if (savedModel != null) {
                null
            } else {
                shared(SharedKeys.recentModelIDs).value
                    .asSequence()
                    .mapNotNull { recentID -> models.firstOrNull { it.id == recentID } }
                    .firstOrNull()
            }
            indexed.catalog.copy(defaultModel = savedModel ?: recentModel ?: indexed.catalog.defaultModel)
        },
        listDirectory = { server, path ->
            val result = api(server).directories(path)
            OpenCodeDirectoryListing(
                result["currentPath"]?.jsonPrimitive?.content ?: path.orEmpty(),
                result["entries"]?.jsonArray.orEmpty().mapNotNull { it.jsonObject["path"]?.jsonPrimitive?.content },
            )
        },
        switchModel = { server, sessionID, model ->
            val rawModel = resolveRawModelID(server, model)
            val key = sessionKey(server, sessionID)
            userSwitchedSessions[key] = System.currentTimeMillis()
            if (rawModel != null) selectedModels[key] = rawModel
            serverSessionModels[key] = model
            shared(ServerSharedKeys.mgySessionModels).update { it + (key to model) }
            shared(ServerSharedKeys.mgyDefaultModels).update { it + (server.persistenceID to model) }
            if (rawModel != null) runCatching { api(server).writeActiveModel(sessionID, rawModel) }
        },
        familyPendingRequests = { server, sessionIDs, _ ->
            val forms = sessionIDs.mapNotNull { sessionID ->
                api(server).messages(sessionID, 1).pendingInteraction?.let { MgyMapping.interactionForm(sessionID, it) }
            }
            OpenCodePendingRequests(emptyList(), forms)
        },
        pendingInputs = { server, sessionID ->
            api(server).messages(sessionID, 1).queuedMessages.map { queued ->
                MgyMapping.pendingInput(queued)
            }
        },
        setPendingInputDelivery = { server, sessionID, inputID, delivery ->
            val mgy = api(server)
            val queued = mgy.messages(sessionID, 1).queuedMessages
                .firstOrNull { it.id == inputID || it.clientMessageId == inputID }
            if (queued != null) {
                val extraHeaders = buildMap {
                    queued.clientMessageId?.takeIf { it.isNotBlank() }?.let { put("X-Supersedes-Client-Message-Id", it) }
                    if (queued.id.isNotBlank() && !queued.id.startsWith("queue-")) {
                        put("X-Supersedes-Message-Id", queued.id)
                    }
                }
                val strategy = if (delivery == OpenCodeDelivery.Queue) 2 else DELIVERY_NEXT_INVOCATION
                val replacementID = ai.opencode.server.ServerIDClient.currentMessageID()
                val mapped = MgyMapping.pendingInput(queued)
                val cachedPayload = lookupQueuedPayload(queued.clientMessageId, inputID, aliasToActualClientID[inputID])
                val sendText = cachedPayload?.text ?: mapped.text
                val sendAttachments = cachedPayload?.attachments ?: restoreQueuedAttachments(mgy, queued)
                val sendQuotes = cachedPayload?.quotes ?: mapped.quotes
                if (cachedPayload != null) {
                    rememberQueuedPayload(replacementID, cachedPayload)
                }
                recordPromotedAlias(inputID, replacementID)
                try {
                    mgy.sendMessage(
                        cascadeId = sessionID,
                        text = sendText,
                        model = resolvedSendModel(server, sessionID),
                        clientMessageId = replacementID,
                        deliveryStrategy = strategy,
                        attachments = sendAttachments,
                        quotes = sendQuotes,
                        extraHeaders = extraHeaders,
                    )
                } catch (error: Throwable) {
                    promotedInputAliases.remove(replacementID, inputID)
                    aliasToActualClientID.remove(inputID, replacementID)
                    throw error
                }
                if (queued.id.isNotBlank() && !queued.id.startsWith("queue-")) {
                    runCatching {
                        mgy.rpc("DeleteAgentMessage", buildJsonObject {
                            put("messageId", JsonPrimitive(queued.id))
                            put("recipient", JsonPrimitive(sessionID))
                        })
                    }
                }
            }
        },
        cancelPendingInput = { server, sessionID, inputID ->
            val mgy = api(server)
            val queued = mgy.messages(sessionID, 1).queuedMessages.firstOrNull { it.id == inputID || it.clientMessageId == inputID }
            val supersedeID = queued?.clientMessageId?.takeIf { it.isNotBlank() } ?: inputID
            mgy.rpc(
                method = "DeleteAgentMessage",
                payload = buildJsonObject {
                    put("messageId", JsonPrimitive(queued?.id.orEmpty()))
                    put("recipient", JsonPrimitive(sessionID))
                },
                extraHeaders = mapOf("X-Supersedes-Client-Message-Id" to supersedeID),
            )
        },
        replyPermission = { _, _, _, _, _ -> throw OpenCodeClientError("This operation is unavailable through the current Gravity gateway.") },
        replyForm = { server, sessionID, formID, answers ->
            api(server).replyInteraction(sessionID, formID, answers)
        },
        cancelForm = { server, sessionID, formID, _ ->
            api(server).replyInteraction(sessionID, formID, emptyMap(), skipped = true)
        },
        getSession = { server, sessionID ->
            val mgy = api(server)
            val projects = MgyMapping.projects(mgy.projects())
            val summary = mgy.trajectories().trajectorySummaries[sessionID]
                ?: throw OpenCodeClientError("Session not found", statusCode = 404)
            val project = OpenCodeProject.folder(
                MgyMapping.sessionDirectory(summary).orEmpty(),
                projects,
            )
            MgyMapping.session(sessionID, summary, project).withSavedModel(server)
        },
        notifyPluginStatus = { _ -> OpenCodeNotifyPluginStatus.Missing },
        runningJobs = { server, sessionID ->
            descendantJobs(api(server).trajectories().trajectorySummaries, sessionID)
        },
        cancelJob = { server, jobID ->
            val sessionID = jobID.removePrefix("gravity:cascade:")
            if (sessionID == jobID || sessionID.isBlank()) throw OpenCodeClientError("Unknown Gravity background task")
            api(server).stopSubagent(sessionID)
        },
        runningShells = { server, _ ->
            api(server).backgroundTasks().tasks.map(MgyMapping::shell)
        },
        listsRunningShells = true,
        commitsRevertImmediately = true,
        shell = { server, _, shellID ->
            val (sessionID, taskID) = MgyMapping.shellRef(shellID)
                ?: throw OpenCodeClientError("Unknown Gravity shell", statusCode = 404)
            val task = api(server).backgroundTasks().tasks.firstOrNull {
                it.conversationId == sessionID && (it.taskId == taskID || it.taskId.endsWith("/$taskID"))
            } ?: throw OpenCodeClientError("Shell not found", statusCode = 404)
            MgyMapping.shell(task)
        },
        shellOutput = { server, _, shellID, cursor, limit ->
            val (sessionID, taskID) = MgyMapping.shellRef(shellID)
                ?: throw OpenCodeClientError("Unknown Gravity shell", statusCode = 404)
            // The glyph probe asks for the capture's size only; don't read a full tail for it.
            val maxBytes = if (cursor == Int.MAX_VALUE) 1 else SHELL_LOG_TAIL_BYTES
            MgyMapping.shellOutputPage(
                api(server).backgroundTaskLog(sessionID, taskID, maxBytes = maxBytes),
                cursor,
                limit,
            )
        },
        stopShell = { server, _, shellID ->
            val (sessionID, taskID) = MgyMapping.shellRef(shellID)
                ?: throw OpenCodeClientError("Unknown Gravity shell", statusCode = 404)
            api(server).stopBackgroundTask(sessionID, taskID)
        },
        moveToBackground = { _, _ -> },
        viewSession = { server, sessionID, _ ->
            api(server).updateAnnotations(sessionID, buildJsonObject {
                put("markedAsUnread", JsonPrimitive(false))
                put("lastUserViewTime", JsonPrimitive(Instant.now().toString()))
            })
        },
        contextUsage = { server, sessionID ->
            MgyMapping.contextReading(api(server).messages(sessionID, 1), null)
        },
        renameSession = { server, sessionID, title ->
            api(server).updateAnnotations(sessionID, buildJsonObject {
                put("title", JsonPrimitive(title))
            })
        },
        moveSession = { _, _, _ -> throw OpenCodeClientError("This operation is unavailable through the current Gravity gateway.") },
        archiveSession = { server, sessionID -> api(server).archive(sessionID, true) },
        unarchiveSession = { server, sessionID -> api(server).archive(sessionID, false) },
        archivedSessions = { server, search, limit ->
            val mgy = api(server)
            MgyMapping.sessions(mgy.trajectories().trajectorySummaries, MgyMapping.projects(mgy.projects()))
                .filter { it.isArchived && it.title.contains(search, ignoreCase = true) }
                .take(limit)
        },
        setAlwaysNotify = { _, _, _ -> throw OpenCodeClientError("This operation is unavailable through the current Gravity gateway.") },
        compactSession = { server, sessionID ->
            api(server).sendMessage(
                cascadeId = sessionID,
                text = "",
                model = resolvedSendModel(server, sessionID),
                clientMessageId = ai.opencode.server.ServerIDClient.currentMessageID(),
                commandName = "compact",
            )
        },
        stageRevert = { server, sessionID, messageID ->
            val mgy = api(server)
            val actualID = aliasToActualClientID[messageID]
            fun matchesTarget(message: MgyMessage): Boolean =
                message.id == messageID ||
                    message.clientMessageId == messageID ||
                    (actualID != null && message.clientMessageId == actualID) ||
                    (message.id.isNotBlank() && messageID.startsWith("${message.id}-"))

            var matched: MgyMessage? = null
            var offset: Int? = null
            for (page in 0 until 10) {
                val update = mgy.messages(sessionID, 120, offset)
                matched = update.messages.firstOrNull { it.type == "user" && matchesTarget(it) }
                    ?: update.messages.firstOrNull(::matchesTarget)
                if (matched != null) break
                val next = update.nextOffset.takeIf { update.hasMore } ?: break
                if (offset != null && next <= offset) break
                offset = next
            }
            val stepIndex = matched?.stepIndex
                ?: Regex("""^step-(\d+)(?:-.*)?$""").matchEntire(messageID)?.groupValues?.get(1)?.toIntOrNull()
                ?: throw OpenCodeClientError("Could not locate step index for this message.")
            mgy.executeRevert(sessionID, stepIndex)
        },
        clearRevert = { _, _ -> },
        forkSession = { server, sessionID ->
            val mgy = api(server)
            val id = mgy.fork(sessionID)
            val summaries = mgy.trajectories().trajectorySummaries
            val summary = summaries[id] ?: summaries[sessionID]
                ?: throw OpenCodeClientError("The fork was created, but its source is no longer available.")
            MgyMapping.session(id, summary, OpenCodeProject.folder(MgyMapping.sessionDirectory(summary).orEmpty(), MgyMapping.projects(mgy.projects())))
        },
        exportSession = { server, sessionID ->
            val mgy = api(server)
            val summary = mgy.trajectories().trajectorySummaries[sessionID]
                ?: throw OpenCodeClientError("Session not found", statusCode = 404)
            val pages = mutableListOf<List<MgyMessage>>()
            var offset: Int? = null
            do {
                val update = mgy.messages(sessionID, 100, offset)
                pages += update.messages
                val next = update.nextOffset.takeIf { update.hasMore }
                if (next != null && offset != null && next <= offset) throw OpenCodeClientError("Gravity did not advance the history cursor")
                offset = next
            } while (offset != null)
            MgyMapping.export(sessionID, summary, pages.asReversed().flatten().distinctBy { it.id })
        },
        historyPage = { server, sessionID, cursor ->
            val update = canonicalizePromotedIDs(api(server).messages(sessionID, 80, cursor?.toIntOrNull(), includeImages = true))
            OpenCodeTranscriptPage(MgyMapping.transcript(update), if (update.hasMore) update.nextOffset.toString() else null)
        },
        serverCapabilities = { server ->
            val mgy = api(server)
            OpenCodeServerCapabilities(null, MgyMapping.mcpServers(mgy.mcpStates()), MgyMapping.skills(mgy.skills(null)), emptyList())
        },
        setMCPConnected = { server, name, connected -> api(server).setMcpEnabled(name, connected) },
        startIntegrationOAuth = { _, _ -> throw OpenCodeClientError("Integrations are not mapped yet") },
        integrationOAuthStatus = { _, _, _ -> OpenCodeOAuthStatus.Pending },
        completeIntegrationOAuth = { _, _, _, _ -> throw OpenCodeClientError("This operation is unavailable through the current Gravity gateway.") },
        cancelIntegrationOAuth = { _, _, _ -> throw OpenCodeClientError("This operation is unavailable through the current Gravity gateway.") },
        skills = { server, directory ->
            MgyMapping.skills(api(server).skills(directory?.takeIf { it.isNotBlank() }?.let(::fileURI)))
        },
        agents = { _, _ -> listOf(antigravityAgent()) },
        primaryAgents = { _, _ -> listOf(antigravityAgent()) },
        switchAgent = { _, _, _ -> },
        commands = { server, _ ->
            api(server).commands()["commands"]?.jsonArray.orEmpty().mapNotNull { item ->
                val command = item.jsonObject
                val name = command["name"]?.jsonPrimitive?.content ?: return@mapNotNull null
                OpenCodeAutocompleteCommand(name, command["description"]?.jsonPrimitive?.contentOrNull)
            }.filter { it.name != "btw" }
        },
        findFiles = { server, directory, query, limit ->
            if (directory.isBlank() || limit <= 0) emptyList() else
                MgyMapping.autocompleteFiles(api(server).findFiles(fileURI(directory), query, limit), directory, limit)
        },
        mentionSessions = { server, search, limit ->
            val mgy = api(server)
            val projects = MgyMapping.projects(mgy.projects())
            MgyMapping.sessions(mgy.trajectories().trajectorySummaries, projects)
                .filter { it.parentID == null && !it.isArchived && (search.isBlank() || it.title.contains(search, ignoreCase = true)) }
                .take(limit)
        },
        sendCommand = { server, sessionID, name, text, mentions, delivery ->
            val prompt = promptText(text, emptyList(), mentions)
            val strategy = if (!runningNow(server, sessionID)) null else if (delivery == OpenCodeDelivery.Queue) 2 else 1
            api(server).sendMessage(sessionID, prompt, resolvedSendModel(server, sessionID),
                ai.opencode.server.ServerIDClient.currentMessageID(), strategy, commandName = name)
        },
        cachedMarkdownImage = { dependency(MarkdownImageCache).image("markdown:$it") },
        markdownImage = { server, directory, source, fallback ->
            val cache = dependency(MarkdownImageCache)
            val key = markdownImageCacheKey(server, directory, source)
            val absolute = source.startsWith("/") || source.contains(":")
            val uri = if (absolute || directory.isNullOrBlank()) source else "${directory.trimEnd('/', '\\')}/$source"
            val target = if (directory == null && fallback != null) "${fallback.location}/${fallback.relativePath}" else uri
            try {
                cache.image(key) ?: kotlinx.coroutines.withTimeoutOrNull(5_000) { api(server).imageBytes(target) }
                    ?.also { cache.insert(it, key) }
            } catch (error: kotlinx.coroutines.CancellationException) {
                throw error
            } catch (_: Exception) {
                null
            }
        },
        events = ::events,
    )

    private suspend fun promptText(text: String, files: List<OpenCodeFileReference>, mentions: OpenCodeAutocompleteMentions?): String {
        val skills = mentions?.skills.orEmpty().map { "Use skill: `${it.id}`" }
        return OpenCodePromptPresentation.modelText(
            (listOf(text) + skills).filter { it.isNotBlank() }.joinToString("\n"),
            (files + mentionFiles(mentions)).distinctBy { it.path },
            PromptContext.page.current(),
        )
    }

    private fun mentionFiles(mentions: OpenCodeAutocompleteMentions?): List<OpenCodeFileReference> =
        mentions?.files.orEmpty().mapNotNull { file ->
            MgyMapping.fileUriToPath(file.uri)?.let { path ->
                OpenCodeFileReference(file.name.orEmpty(), "application/octet-stream", path)
            }
        }

    /**
     * mgy's gateway-wide revision stream: a change frame only says the conversation list moved.
     * Home listens for run starts/ends and new or renamed sessions; the open session is told to
     * re-read its transcript. REST stays authoritative, as the OpenCode UI expects.
     */
    private fun events(server: OpenCodeServer): kotlinx.coroutines.flow.Flow<OpenCodeServerEvent> = flow {
        val link = dependency(ai.opencode.server.ServerLinkClient)
        var connected = false
        val key = server.persistenceID
        val mgy = api(server)
        var previous = latestSnapshots[key].orEmpty()
        var lastRead = 0L
        var dirty = false
        var consecutiveTrajectoryFailures = 0
        try { mgy.events().collect { frame ->
            link.noteStreamActivity(server)
            if (!connected) {
                connected = true
                emit(OpenCodeServerEvent.Connected)
            }
            if (frame.type == "hello" || frame.type == "beat" || !frame.unchanged) dirty = true
            val now = System.currentTimeMillis()
            if (!dirty || now - lastRead < EVENT_REFRESH_INTERVAL_MILLIS) return@collect
            dirty = false
            lastRead = now
            val summaries = try {
                mgy.trajectories().trajectorySummaries.also { consecutiveTrajectoryFailures = 0 }
            } catch (error: OpenCodeClientError) {
                dirty = true
                consecutiveTrajectoryFailures += 1
                if (error.statusCode == 401 || consecutiveTrajectoryFailures >= MAX_CONSECUTIVE_TRAJECTORY_FAILURES) {
                    mgy.resetPools()
                    throw error
                }
                return@collect
            }
            publishChanges(previous, summaries)
            // Transcript reads also happen during background prefetch. They cannot identify the
            // visible screen: publish every changed/running ID and let Home route to open screens.
            for ((id, summary) in summaries) {
                val changed = previous[id]?.let(::stamp) != stamp(summary)
                if (changed || MgyMapping.isRunning(summary)) {
                    emit(OpenCodeServerEvent.MessageInvalidated(id))
                }
                // Queue-only revisions need not change the trajectory's step/time/status stamp.
                if (frame.type != "beat" || changed) emit(OpenCodeServerEvent.InputQueueChanged(id, null))
            }
            // A concurrent Home snapshot or another stream must not consume this stream's events.
            previous = summaries
            latestSnapshots[key] = summaries
        } } finally { link.noteStreamEnded(server) }
    }

    private suspend fun kotlinx.coroutines.flow.FlowCollector<OpenCodeServerEvent>.publishChanges(
        previous: Map<String, MgyTrajectorySummary>,
        summaries: Map<String, MgyTrajectorySummary>,
    ) {
        val archived = summaries.filterValues { it.annotations?.archived == true }.keys
        val previousArchived = previous.filterValues { it.annotations?.archived == true }.keys
        for (id in archived - previousArchived) emit(OpenCodeServerEvent.SessionArchiveChanged(id, true))
        for (id in previousArchived - archived) {
            if (id in summaries) emit(OpenCodeServerEvent.SessionArchiveChanged(id, false))
        }
        val attention = summaries.filterValues { MgyMapping.isAttention(it) }.keys
        val previousAttention = previous.filterValues { MgyMapping.isAttention(it) }.keys
        for (id in attention - previousAttention) emit(OpenCodeServerEvent.AttentionChanged(id))
        if ((previousAttention - attention).isNotEmpty()) emit(OpenCodeServerEvent.AttentionChanged(null))
        val running = summaries.filterValues { MgyMapping.isRunning(it) }.keys
        val previousRunning = previous.filterValues { MgyMapping.isRunning(it) }.keys
        for (id in running - previousRunning) emit(OpenCodeServerEvent.ExecutionStarted(id))
        for (id in previousRunning - running) emit(OpenCodeServerEvent.ExecutionEnded(id))

        for ((id, summary) in summaries) {
            val job = childJob(id, summary) ?: continue
            if (previous[id]?.let { childJob(id, it) } != job) emit(OpenCodeServerEvent.JobUpdated(job))
        }
        for (id in previous.keys - summaries.keys) {
            previous[id]?.let { childJob(id, it) }?.let { emit(OpenCodeServerEvent.JobUpdated(it.copy(isRunning = false))) }
            emit(OpenCodeServerEvent.SessionDeleted(id))
        }
        for ((id, summary) in summaries) {
            if (id in previous) continue
            emit(
                OpenCodeServerEvent.SessionCreated(
                    sessionID = id,
                    parentID = summary.trajectoryMetadata?.parentConversationId ?: summary.parentConversationId,
                ),
            )
        }
        for ((id, summary) in summaries) {
            val before = previous[id] ?: continue
            val title = MgyMapping.sessionIdToTitle(id, summary)
            if (MgyMapping.sessionIdToTitle(id, before) != title) emit(OpenCodeServerEvent.SessionRenamed(id, title))
        }
    }

    internal fun descendantJobs(summaries: Map<String, MgyTrajectorySummary>, root: String): List<OpenCodeJob> {
        val children = summaries.entries.groupBy { it.value.trajectoryMetadata?.parentConversationId ?: it.value.parentConversationId }
        val seen = mutableSetOf(root)
        val queue = java.util.ArrayDeque<String>().apply { add(root) }
        val jobs = mutableListOf<OpenCodeJob>()
        while (queue.isNotEmpty()) {
            for ((id, summary) in children[queue.removeFirst()].orEmpty()) {
                if (!seen.add(id)) continue
                childJob(id, summary)?.takeIf { it.isRunning }?.let(jobs::add)
                queue.add(id)
            }
        }
        return jobs
    }

    internal fun childJob(id: String, summary: MgyTrajectorySummary): OpenCodeJob? {
        val parent = summary.trajectoryMetadata?.parentConversationId ?: summary.parentConversationId ?: return null
        return OpenCodeJob(
            id = "gravity:cascade:$id", kind = OpenCodeJob.Kind.Subagent,
            sessionID = parent, childSessionID = id, isRunning = MgyMapping.isRunning(summary),
            startedAt = summary.createdTime?.let { runCatching { Instant.parse(it) }.getOrNull() },
        )
    }

    private fun stamp(summary: MgyTrajectorySummary): String =
        "${summary.lastModifiedTime.orEmpty()}|${summary.stepCount}|${summary.status.orEmpty()}"

    private fun forgetSession(server: OpenCodeServer, sessionID: String) {
        val key = server.persistenceID
        latestSnapshots[key] = latestSnapshots[key].orEmpty() - sessionID
        createdSessions.entries.removeAll { (key, session) -> key.startsWith("${server.persistenceID}|") && session.id == sessionID }
    }

    /** Creates the real Antigravity cascade behind a new session, idempotently for one client id. */
    private suspend fun createdSession(
        server: OpenCodeServer,
        directory: String,
        requestedID: String,
    ): OpenCodeSession {
        val cacheKey = sessionKey(server, requestedID)
        val existing = createdSessions[cacheKey]
        if (existing != null) return existing

        val mgy = api(server)
        val projects = MgyMapping.projects(mgy.projects())
        val project = projectFor(directory, projects)
        val model = resolvedCreateModel(server, requestedID)
        val cascadeID = mgy.createCascade(
            workspaceUri = directory.takeIf { it.isNotBlank() }?.let(::fileURI),
            projectId = project?.id ?: "outside-of-project",
            model = model,
        )
        if (model != null) selectedModels[sessionKey(server, cascadeID)] = model
        savedSessionModel(server, requestedID)?.let { pickedRef ->
            shared(ServerSharedKeys.mgySessionModels).update { it + (sessionKey(server, cascadeID) to pickedRef) }
        }
        return sessionCopy(
            sessionID = cascadeID,
            directory = directory,
            projectID = project?.id ?: "folder:$directory",
        ).also { createdSessions[cacheKey] = it }
    }

    /** The saved project whose folder contains [directory], deepest first. */
    private fun projectFor(directory: String, projects: List<OpenCodeProject>): OpenCodeProject? {
        val target = MgyMapping.normalizePath(directory)
        return projects
            .filter { it.directory.isNotBlank() }
            .filter {
                val folder = MgyMapping.normalizePath(it.directory)
                target == folder || target.startsWith("$folder\\")
            }
            .maxByOrNull { it.directory.length }
    }

    private fun sessionCopy(sessionID: String, directory: String, projectID: String): OpenCodeSession =
        OpenCodeSession(
            id = sessionID,
            serverTitle = "New session",
            projectID = projectID,
            directory = directory,
            updatedAt = Instant.now(),
            agent = "antigravity",
        )

    private fun fileURI(path: String): String {
        val normalized = path.replace('\\', '/')
        if (normalized.startsWith("//")) {
            val server = normalized.removePrefix("//").substringBefore('/')
            val share = normalized.removePrefix("//$server")
            return java.net.URI("file", server, share, null).toASCIIString()
        }
        val absolute = if (normalized.startsWith("/")) normalized else "/$normalized"
        return java.net.URI("file", "", absolute, null).toASCIIString()
    }

    private fun antigravityAgent(): OpenCodeAutocompleteAgent =
        OpenCodeAutocompleteAgent.named(
            name = "antigravity",
            description = "Antigravity agent",
            mode = "primary",
        )

    private suspend fun replyAfter(server: OpenCodeServer, sessionID: String, after: String, acrossSteers: Boolean): String? {
        val update = api(server).messages(sessionID, 80)
        val messages = update.messages
        if (update.hasError) throw OpenCodeClientError(update.errorMessage ?: "Antigravity could not complete this request")
        if (messages.none { it.id == after || it.clientMessageId == after } &&
            update.queuedMessages.any { it.id == after || it.clientMessageId == after }) return null
        val payload = buildJsonObject {
            put("data", JsonArray(messages.asReversed().map { message ->
                buildJsonObject {
                    put("id", message.clientMessageId ?: message.id)
                    put("type", if (message.type == "agent") "assistant" else message.type)
                    put("text", message.text)
                    put("content", JsonArray(listOf(buildJsonObject {
                        put("type", "text")
                        put("text", message.text)
                    })))
                }
            }))
        }
        return OpenCodeClient.assistantReply(payload.toString().toByteArray(Charsets.UTF_8), after, acrossSteers)
    }

    private suspend fun runningNow(server: OpenCodeServer, sessionID: String): Boolean {
        return isActive(server, sessionID)
    }

    private suspend fun isActive(server: OpenCodeServer, sessionID: String): Boolean =
        api(server).trajectories().trajectorySummaries[sessionID]?.let(MgyMapping::isRunning) ?: false

    private suspend fun restoreQueuedAttachments(
        mgy: MgyApi,
        queued: MgyQueuedMessage,
    ): List<OpenCodeOutgoingAttachment> {
        val result = ArrayList<OpenCodeOutgoingAttachment>(maxOf(queued.media.size, queued.imageUrls.size))
        if (queued.imageUrls.isNotEmpty()) {
            for ((index, uri) in queued.imageUrls.withIndex()) {
                val bytes = runCatching { mgy.imageBytes(uri) }.getOrNull()?.takeIf { it.isNotEmpty() }
                if (bytes != null) {
                    result += OpenCodeOutgoingAttachment(data = bytes, mime = sniffImageMime(bytes))
                } else {
                    queued.media.getOrNull(index)?.let(::decodeMediaAttachment)?.let { result += it }
                }
            }
            if (queued.media.size > queued.imageUrls.size) {
                for (index in queued.imageUrls.size until queued.media.size) {
                    decodeMediaAttachment(queued.media[index])?.let { result += it }
                }
            }
        }
        if (result.isEmpty()) {
            for (raw in queued.media) {
                decodeMediaAttachment(raw)?.let { result += it }
            }
        }
        return result
    }

    private fun decodeMediaAttachment(raw: String): OpenCodeOutgoingAttachment? {
        val isDataUri = raw.startsWith("data:")
        val mime = if (isDataUri) {
            raw.substringAfter("data:").substringBefore(';').substringBefore(',').ifBlank { null }
        } else null
        val encoded = if (isDataUri) raw.substringAfter(',') else raw
        val bytes = runCatching { java.util.Base64.getDecoder().decode(encoded) }.getOrNull() ?: return null
        if (bytes.isEmpty()) return null
        return OpenCodeOutgoingAttachment(data = bytes, mime = mime ?: sniffImageMime(bytes))
    }

    private fun sniffImageMime(bytes: ByteArray): String = when {
        bytes.size >= 8 && bytes[0] == 0x89.toByte() && bytes[1] == 'P'.code.toByte() && bytes[2] == 'N'.code.toByte() && bytes[3] == 'G'.code.toByte() -> "image/png"
        bytes.size >= 3 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte() && bytes[2] == 0xFF.toByte() -> "image/jpeg"
        bytes.size >= 6 && bytes[0] == 'G'.code.toByte() && bytes[1] == 'I'.code.toByte() && bytes[2] == 'F'.code.toByte() -> "image/gif"
        bytes.size >= 12 && bytes[0] == 'R'.code.toByte() && bytes[1] == 'I'.code.toByte() && bytes[2] == 'F'.code.toByte() && bytes[3] == 'F'.code.toByte() &&
            bytes[8] == 'W'.code.toByte() && bytes[9] == 'E'.code.toByte() && bytes[10] == 'B'.code.toByte() && bytes[11] == 'P'.code.toByte() -> "image/webp"
        else -> "image/png"
    }

    private const val DELIVERY_NEXT_INVOCATION = 1
    private const val SHELL_LOG_TAIL_BYTES = 64 * 1024
    private const val EVENT_REFRESH_INTERVAL_MILLIS = 800L
    private const val USER_SWITCH_GRACE_MILLIS = 15_000L
    private const val MAX_QUEUED_PAYLOAD_CACHE = 32
    private const val MAX_CONSECUTIVE_TRAJECTORY_FAILURES = 3
}
