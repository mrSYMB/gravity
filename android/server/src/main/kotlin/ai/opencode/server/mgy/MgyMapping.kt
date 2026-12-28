package ai.opencode.server.mgy

import ai.opencode.server.model.OpenCodeContextReading
import ai.opencode.server.model.OpenCodeContextUsage
import ai.opencode.server.model.OpenCodeJSONValue
import ai.opencode.server.model.OpenCodeModel
import ai.opencode.server.model.OpenCodeModelCatalog
import ai.opencode.server.model.OpenCodeModelRef
import ai.opencode.server.model.OpenCodeProject
import ai.opencode.server.model.OpenCodeSession
import ai.opencode.server.model.OpenCodeToolCall
import ai.opencode.server.model.OpenCodeTranscriptItem
import ai.opencode.server.model.*
import kotlinx.serialization.json.*
import java.net.URI
import java.time.Instant
import java.time.OffsetDateTime

internal data class MgyModelCatalogIndex(
    val catalog: OpenCodeModelCatalog,
    private val groupedToRaw: Map<String, Map<String, String>> = emptyMap(),
    private val groupDefaults: Map<String, String> = emptyMap(),
    private val rawToGrouped: Map<String, OpenCodeModelRef> = emptyMap(),
) {
    fun resolveRawModelID(ref: OpenCodeModelRef): String =
        groupedToRaw[ref.id]?.get(ref.variant) ?: groupDefaults[ref.id] ?: ref.id

    fun toGroupedRef(rawModelID: String): OpenCodeModelRef? = rawToGrouped[rawModelID]
}

/** Pure mappings from mgy's client API into the models the OpenCode UI already consumes. */
internal object MgyMapping {

    private val EFFORT_SUFFIX_REGEX =
        Regex("""^(.*)\s+\((none|minimal|low|medium|high|xhigh|extra\s+high|max|ultra)\)$""", RegexOption.IGNORE_CASE)
    private val OPENAI_NAME_REGEX = Regex("""\b(gpt|o1|o3|o4)\b""", RegexOption.IGNORE_CASE)

    private fun canonicalProviderFor(rawProvider: String, name: String): String? {
        val provider = rawProvider.trim().lowercase()
        when {
            "google" in provider || "gemini" in provider -> return "google"
            "anthropic" in provider || "claude" in provider -> return "anthropic"
            "openai" in provider -> return "openai"
            "xai" in provider || "grok" in provider -> return "xai"
            "deepseek" in provider -> return "deepseek"
            "mistral" in provider -> return "mistral"
        }
        val lowerName = name.lowercase()
        return when {
            "gemini" in lowerName -> "google"
            "claude" in lowerName -> "anthropic"
            OPENAI_NAME_REGEX.containsMatchIn(lowerName) -> "openai"
            else -> null
        }
    }

    fun export(sessionID: String, summary: MgyTrajectorySummary, messages: List<MgyMessage>): ByteArray =
        buildJsonObject {
            put("data", buildJsonObject {
                put("info", buildJsonObject {
                    put("id", sessionID)
                    put("title", sessionIdToTitle(sessionID, summary))
                    put("directory", sessionDirectory(summary).orEmpty())
                    put("time", buildJsonObject {
                        parseInstant(summary.createdTime)?.let { put("created", it.toEpochMilli()) }
                        parseInstant(summary.lastModifiedTime)?.let { put("updated", it.toEpochMilli()) }
                    })
                })
                put("messages", JsonArray(messages.map { message ->
                    buildJsonObject {
                        put("id", message.clientMessageId ?: message.id)
                        put("type", if (message.type == "user") "user" else "assistant")
                        put("text", message.text)
                        put("content", JsonArray(buildList {
                            if (message.text.isNotBlank()) add(buildJsonObject { put("type", "text"); put("text", message.text) })
                            for (tool in message.toolDetails) add(buildJsonObject {
                                put("type", "tool")
                                put("name", tool.name)
                                put("state", buildJsonObject {
                                    put("status", "completed")
                                    put("input", tool.command ?: tool.summary.orEmpty())
                                    put("content", JsonArray(listOf(buildJsonObject {
                                        put("type", "text")
                                        put("text", listOfNotNull(tool.output, tool.markdown, tool.errorText).joinToString("\n"))
                                    })))
                                })
                            })
                        }))
                        // Keep source fields, including attachments, in JSON exports.
                        put("mgy", Json.encodeToJsonElement(message))
                    }
                }))
            })
        }.toString().toByteArray(Charsets.UTF_8)

    fun interactionId(interaction: MgyPendingInteraction): String =
        "${interaction.trajectoryId}:${interaction.stepIndex}:${interaction.substepIndex}:${interaction.type}"

    fun interactionQuestions(interaction: MgyPendingInteraction): List<MgyInteractionQuestion> =
        interaction.questions.ifEmpty {
            listOf(MgyInteractionQuestion(
                question = interaction.prompt ?: interaction.description ?: interaction.title,
                isMultiSelect = interaction.isMultiSelect,
                options = interaction.options,
                hasWriteIn = interaction.hasWriteIn,
                defaultOptionId = interaction.defaultOptionId,
            ))
        }

    fun interactionForm(sessionID: String, interaction: MgyPendingInteraction): OpenCodeFormRequest =
        OpenCodeFormRequest(
            id = interactionId(interaction),
            sessionID = sessionID,
            title = interaction.title.ifBlank { interaction.command ?: interaction.type },
            fields = interactionQuestions(interaction).mapIndexed { index, question ->
                OpenCodeFormField(
                    key = index.toString(),
                    title = question.question,
                    description = listOfNotNull(interaction.command, interaction.target, interaction.reason)
                        .filter { it.isNotBlank() }.distinct().joinToString("\n").ifBlank { null },
                    type = if (question.isMultiSelect) OpenCodeFormFieldType.Multiselect else OpenCodeFormFieldType.String,
                    required = true,
                    options = question.options.map { OpenCodeFormOption(it.id, it.text) }.ifEmpty { null },
                    custom = question.hasWriteIn || question.options.isEmpty(),
                )
            },
        )

    fun sessionIdToTitle(id: String, summary: MgyTrajectorySummary): String {
        val explicit = summary.annotations?.title?.trim().orEmpty()
        if (explicit.isNotEmpty()) return explicit
        val fallback = summary.summary?.trim().orEmpty()
        return fallback.ifEmpty { "Untitled session" }
    }

    fun projects(items: List<MgyProject>): List<OpenCodeProject> = items.map { project ->
        OpenCodeProject(
            id = project.id.ifBlank { "folder:${project.path}" },
            name = project.name.ifBlank { folderName(project.path) },
            directory = project.path,
        )
    }

    fun sessions(
        trajectories: Map<String, MgyTrajectorySummary>,
        projects: List<OpenCodeProject>,
    ): List<OpenCodeSession> {
        val byPath = projects.associateBy { normalizePath(it.directory) }
        val known = LinkedHashMap(byPath)
        val sessions = ArrayList<OpenCodeSession>(trajectories.size)
        for ((id, summary) in trajectories) {
            val path = sessionDirectory(summary)
            val project = if (path.isNullOrBlank()) {
                OpenCodeProject(id = "chat", name = "Chat", directory = "")
            } else {
                known.getOrPut(normalizePath(path)) {
                    OpenCodeProject(
                        id = "folder:$path",
                        name = folderName(path),
                        directory = path,
                    )
                }
            }
            sessions += session(id, summary, project)
        }
        return sessions.sortedByDescending { it.updatedAt }
    }

    fun session(
        id: String,
        summary: MgyTrajectorySummary,
        project: OpenCodeProject,
    ): OpenCodeSession {
        val directory = sessionDirectory(summary) ?: project.directory
        val updated = parseInstant(summary.lastModifiedTime)
            ?: parseInstant(summary.createdTime)
            ?: Instant.now()
        val viewed = parseInstant(summary.annotations?.lastUserViewTime)
        val archived = if (summary.annotations?.archived == true) updated.toEpochMilli() else null
        return OpenCodeSession(
            id = id,
            serverTitle = sessionIdToTitle(id, summary),
            projectID = project.id,
            directory = directory,
            updatedAt = updated,
            idleMilliseconds = viewed?.toEpochMilli(),
            viewedMilliseconds = viewed?.toEpochMilli(),
            model = null,
            parentID = summary.trajectoryMetadata?.parentConversationId ?: summary.parentConversationId,
            agent = "antigravity",
            cost = null,
            alwaysNotify = false,
            revertMessageID = null,
            firstPrompt = null,
            archivedMilliseconds = archived,
        )
    }

    fun sessionDirectory(summary: MgyTrajectorySummary): String? {
        val uri = summary.trajectoryMetadata?.workspaceUris?.firstOrNull()
            ?: summary.workspaces.firstOrNull()?.workspaceFolderAbsoluteUri
        return fileUriToPath(uri)
    }

    fun isRunning(summary: MgyTrajectorySummary): Boolean {
        val status = summary.status.orEmpty()
        return status == "CASCADE_RUN_STATUS_RUNNING" ||
            status == "CASCADE_RUN_STATUS_ACTION" ||
            summary.needsInput ||
            summary.hasRunningTasks ||
            summary.runningTaskCount > 0 ||
            summary.hasRunningSubagents ||
            summary.notFullyIdle
    }

    fun isAttention(summary: MgyTrajectorySummary): Boolean =
        summary.needsInput || summary.status == "CASCADE_RUN_STATUS_ACTION"

    fun isRunning(update: MgyStreamUpdate): Boolean {
        val status = update.status.orEmpty()
        return status == "CASCADE_RUN_STATUS_RUNNING" || status == "CASCADE_RUN_STATUS_ACTION"
    }

    fun contextReading(update: MgyStreamUpdate, model: OpenCodeModelRef?): OpenCodeContextReading {
        val meter = update.contextMeter ?: return OpenCodeContextReading.Inconclusive
        if (meter.usedTokens <= 0) return OpenCodeContextReading.Empty
        val ref = model ?: OpenCodeModelRef(
            id = meter.modelName ?: "antigravity",
            providerID = "antigravity",
        )
        return OpenCodeContextReading.Measured(
            OpenCodeContextUsage(tokens = meter.usedTokens.toInt(), model = ref),
        )
    }

    fun catalog(response: MgyModelsResponse): OpenCodeModelCatalog = catalogWithIndex(response).catalog

    fun catalogWithIndex(response: MgyModelsResponse): MgyModelCatalogIndex {
        val rawModels = response.models
            .filter { it.id.isNotBlank() }
            .distinctBy { it.id }

        val parsedByModelId = HashMap<String, Pair<String, String>>(rawModels.size)
        val groupedByBaseName = LinkedHashMap<String, LinkedHashMap<String, MgyModel>>()
        for (model in rawModels) {
            val displayName = model.name.ifBlank { model.id }.trim()
            val match = EFFORT_SUFFIX_REGEX.matchEntire(displayName) ?: continue
            val baseName = match.groupValues[1].trim()
            if (baseName.isEmpty()) continue
            val rawEffort = match.groupValues[2].lowercase().replace(Regex("""\s+"""), " ")
            val effort = if (rawEffort == "extra high") "xhigh" else rawEffort
            parsedByModelId[model.id] = baseName to effort
            val bucket = groupedByBaseName.getOrPut(baseName) { LinkedHashMap() }
            bucket.putIfAbsent(effort, model)
        }

        val preferred = response.defaults["gemini"]
            ?: response.modelPreferences?.favoriteModel1
            ?: response.desktopActiveModel

        val groupedToRaw = LinkedHashMap<String, Map<String, String>>()
        val groupDefaults = LinkedHashMap<String, String>()
        val rawToGrouped = LinkedHashMap<String, OpenCodeModelRef>()
        val emittedGroups = HashSet<String>()
        val models = ArrayList<OpenCodeModel>(rawModels.size)

        for (model in rawModels) {
            val parsed = parsedByModelId[model.id]
            val bucket = parsed?.let { groupedByBaseName[it.first] }
            if (parsed != null && bucket != null && bucket.size >= 2) {
                val baseName = parsed.first
                if (!emittedGroups.add(baseName)) continue
                val slug = baseName.lowercase()
                    .replace(Regex("[^a-z0-9]+"), "-")
                    .trim('-')
                    .ifEmpty { baseName.hashCode().toUInt().toString(16) }
                var groupId = "group:$slug"
                if (groupedToRaw.containsKey(groupId)) groupId = "$groupId-${groupedToRaw.size}"

                val sortedVariants = ModelVariant.sorted(bucket.keys.toList())
                val groupModels = bucket.values
                groupedToRaw[groupId] = bucket.mapValues { (_, entry) -> entry.id }
                val preferredInGroup = preferred?.let { target ->
                    groupModels.firstOrNull { it.id == target }?.id
                }
                groupDefaults[groupId] = preferredInGroup
                    ?: bucket["high"]?.id
                    ?: bucket["medium"]?.id
                    ?: groupModels.first().id
                for ((effort, entry) in bucket) {
                    rawToGrouped[entry.id] = OpenCodeModelRef(groupId, "antigravity", effort)
                }

                models += OpenCodeModel(
                    modelID = groupId,
                    providerID = "antigravity",
                    name = baseName,
                    inputs = if (groupModels.any { it.supportsImages }) setOf("image") else emptySet(),
                    contextLimit = groupModels.mapNotNull { it.maxTokens }.maxOrNull(),
                    variants = sortedVariants,
                    canonicalProviderID = groupModels.firstNotNullOfOrNull { canonicalProviderFor(it.provider, baseName) },
                )
            } else {
                val displayName = model.name.ifBlank { model.id }
                models += OpenCodeModel(
                    modelID = model.id,
                    providerID = "antigravity",
                    name = displayName,
                    inputs = if (model.supportsImages) setOf("image") else emptySet(),
                    contextLimit = model.maxTokens,
                    canonicalProviderID = canonicalProviderFor(model.provider, displayName),
                )
            }
        }

        val preferredGroupedID = preferred?.let { rawToGrouped[it]?.id }
        val defaultModel = models.firstOrNull { it.modelID == (preferredGroupedID ?: preferred) }
            ?: models.firstOrNull()
        return MgyModelCatalogIndex(
            catalog = OpenCodeModelCatalog(models = models, defaultModel = defaultModel),
            groupedToRaw = groupedToRaw,
            groupDefaults = groupDefaults,
            rawToGrouped = rawToGrouped,
        )
    }

    fun transcript(update: MgyStreamUpdate): List<OpenCodeTranscriptItem> {
        val running = isRunning(update)
        val items = ArrayList<OpenCodeTranscriptItem>(update.messages.size)
        val lastIndex = update.messages.lastIndex
        update.messages.forEachIndexed { index, message ->
            when (message.type) {
                "user" -> {
                    val messageID = message.clientMessageId ?: message.id
                    val inlineImages = message.media.mapIndexed { offset, raw ->
                        val encoded = if (raw.startsWith("data:")) raw.substringAfter(',') else raw
                        val bytes = runCatching { java.util.Base64.getDecoder().decode(encoded) }.getOrNull()
                        OpenCodeImageAttachment(
                            id = "$messageID-inline-$offset",
                            data = bytes ?: ByteArray(0),
                            isUnavailable = bytes == null,
                        )
                    }
                    val images = if (message.resolvedImages.isNotEmpty()) {
                        message.resolvedImages.mapIndexed { index, resolved ->
                            if (!resolved.isUnavailable && resolved.data.isNotEmpty()) resolved
                            else inlineImages.getOrNull(index)?.takeUnless { it.isUnavailable } ?: resolved
                        } + inlineImages.drop(message.resolvedImages.size)
                    } else {
                        inlineImages
                    }
                    if (images.isNotEmpty()) items += OpenCodeTranscriptItem.UserImages("$messageID-images", images)
                    val quotes = message.quotes.map { OpenCodeQuote(it.text) }
                    if (quotes.isNotEmpty()) {
                        val (mappedQuotes, finalText) = parseInterleavedQuotesAndBricks(quotes, message.text)
                        items += OpenCodeTranscriptItem.UserText(
                            id = message.clientMessageId ?: message.id,
                            text = finalText,
                            quotes = mappedQuotes,
                        )
                    } else {
                        val (inlineQuotes, normalizedText) = extractInlineQuoteBlocks(message.text)
                        if (inlineQuotes.isNotEmpty()) {
                            val (mappedQuotes, finalText) = parseInterleavedQuotesAndBricks(inlineQuotes, normalizedText)
                            items += OpenCodeTranscriptItem.UserText(
                                id = message.clientMessageId ?: message.id,
                                text = finalText,
                                quotes = mappedQuotes,
                            )
                        } else if (message.text.isNotBlank()) {
                            items += OpenCodeTranscriptItem.UserText(
                                id = message.clientMessageId ?: message.id,
                                text = message.text,
                            )
                        }
                    }
                }

                "agent" -> {
                    if (message.text.isNotBlank()) {
                        items += OpenCodeTranscriptItem.AssistantMarkdown(
                            id = message.id,
                            text = rewriteAgentEmbeds(message.text),
                            inProgress = running && index == lastIndex,
                        )
                    }
                }

                "tools" -> {
                    // The next timestamped message closes the batch; the desktop shows how long
                    // the turn worked from exactly this span.
                    val completedAt = update.messages.drop(index + 1).firstNotNullOfOrNull { parseInstant(it.timestamp) }
                    val batchRunning = running && index == lastIndex
                    if (message.toolDetails.isNotEmpty()) {
                        for ((offset, detail) in message.toolDetails.withIndex()) {
                            items += OpenCodeTranscriptItem.Tool(
                                id = "${message.id}-$offset",
                                call = toolCall(
                                    message = message,
                                    detail = detail,
                                    offset = offset,
                                    completedAt = completedAt,
                                    isLastInBatch = offset == message.toolDetails.lastIndex,
                                    batchRunning = batchRunning,
                                ),
                            )
                        }
                    } else if (
                        message.thinkingDuration?.isNotBlank() == true ||
                        message.thinking?.isNotBlank() == true ||
                        message.thinkingBlocks.isNotEmpty() ||
                        message.focusText?.isNotBlank() == true
                    ) {
                        items += OpenCodeTranscriptItem.Tool(
                            id = "${message.id}-thinking",
                            call = thinkingPlaceholderCall(message, completedAt, batchRunning),
                        )
                    }
                }

                "step_plan" -> {
                    message.stepPlan?.let { plan ->
                        items += OpenCodeTranscriptItem.Tool(
                            id = message.id,
                            call = stepPlanCall(message, plan),
                        )
                    }
                }

                "subagent" -> {
                    message.subagent?.let { subagent ->
                        items += OpenCodeTranscriptItem.Tool(
                            id = message.id,
                            call = subagentCall(message, subagent),
                        )
                    }
                }

                "error" -> {
                    items += OpenCodeTranscriptItem.RunError(
                        id = message.id,
                        error = runError(message),
                    )
                }

                "workflow" -> {
                    val text = message.text.ifBlank { "Workflow update" }
                    items += OpenCodeTranscriptItem.Notice(message.id, text)
                }
            }
        }
        return items
    }

    private fun toolCall(
        message: MgyMessage,
        detail: MgyToolDetail,
        offset: Int,
        completedAt: Instant? = null,
        isLastInBatch: Boolean = true,
        batchRunning: Boolean = false,
    ): OpenCodeToolCall {
        val status = toolStatus(detail.status)
        val output = listOfNotNull(detail.output, detail.markdown, detail.errorText)
            .filter { it.isNotBlank() }
            .map { it.take(MAX_TOOL_TEXT) }
        return OpenCodeToolCall(
            callID = "${message.id}-${detail.stepIndex}-$offset",
            messageID = message.id,
            name = toolName(detail),
            status = status,
            input = toolInput(detail),
            output = output,
            error = if (status == OpenCodeToolCall.Status.Error) {
                detail.errorText ?: detail.status.ifBlank { "Tool failed" }
            } else {
                null
            },
            errorType = null,
            metadata = toolMetadata(message, detail, isLastInBatch, batchRunning),
            startedAt = parseInstant(message.startedAt) ?: parseInstant(message.timestamp),
            completedAt = completedAt ?: parseInstant(message.timestamp),
        )
    }

    private fun thinkingPlaceholderCall(
        message: MgyMessage,
        completedAt: Instant? = null,
        batchRunning: Boolean = false,
    ): OpenCodeToolCall {
        val metadata = LinkedHashMap<String, OpenCodeJSONValue>()
        metadata["mgyKind"] = OpenCodeJSONValue.Str("thinking")
        appendBatchMetadata(metadata, message, batchRunning)
        return OpenCodeToolCall(
            callID = "${message.id}-thinking",
            messageID = message.id,
            name = "thinking",
            status = if (batchRunning) OpenCodeToolCall.Status.Running else OpenCodeToolCall.Status.Completed,
            input = OpenCodeJSONValue.Object(emptyMap()),
            output = emptyList(),
            metadata = metadata,
            startedAt = parseInstant(message.startedAt) ?: parseInstant(message.timestamp),
            completedAt = completedAt ?: parseInstant(message.timestamp),
        )
    }

    private fun stepPlanCall(message: MgyMessage, plan: MgyStepPlan): OpenCodeToolCall {
        val todos = plan.items.map { item ->
            OpenCodeJSONValue.Object(
                mapOf(
                    "content" to OpenCodeJSONValue.Str(item.title),
                    "status" to OpenCodeJSONValue.Str(item.status),
                ),
            )
        }
        return OpenCodeToolCall(
            callID = message.id,
            messageID = message.id,
            name = "update_steps",
            status = OpenCodeToolCall.Status.Completed,
            input = OpenCodeJSONValue.Object(
                mapOf("todos" to OpenCodeJSONValue.Array(todos)),
            ),
            output = emptyList(),
            metadata = mapOf(
                "done" to OpenCodeJSONValue.Number(plan.doneCount.toDouble()),
                "total" to OpenCodeJSONValue.Number(plan.totalCount.toDouble()),
            ),
        )
    }

    private fun subagentCall(message: MgyMessage, subagent: MgySubagent): OpenCodeToolCall {
        val status = when (subagent.status) {
            "running" -> OpenCodeToolCall.Status.Running
            "gone", "error" -> OpenCodeToolCall.Status.Error
            else -> OpenCodeToolCall.Status.Completed
        }
        return OpenCodeToolCall(
            callID = message.id,
            messageID = message.id,
            name = "task",
            status = status,
            input = OpenCodeJSONValue.Object(
                mapOf(
                    "description" to OpenCodeJSONValue.Str(
                        subagent.role ?: subagent.typeName ?: "Subagent",
                    ),
                    "prompt" to OpenCodeJSONValue.Str(subagent.prompt.orEmpty()),
                ),
            ),
            output = emptyList(),
            metadata = mapOf(
                "sessionID" to OpenCodeJSONValue.Str(subagent.conversationId),
                "subagentRole" to OpenCodeJSONValue.Str(subagent.role.orEmpty()),
            ),
        )
    }

    private fun toolName(detail: MgyToolDetail): String = when (detail.kind) {
        "terminal" -> "bash"
        "read" -> "read"
        "edit" -> "edit"
        "search" -> "grep"
        "list" -> "glob"
        "mcp" -> detail.name.ifBlank { "mcp" }
        else -> detail.name.ifBlank { "tool" }
    }

    private fun toolStatus(status: String): OpenCodeToolCall.Status = when (status) {
        "running" -> OpenCodeToolCall.Status.Running
        "error" -> OpenCodeToolCall.Status.Error
        "canceled", "rejected", "failed" -> OpenCodeToolCall.Status.Error
        else -> OpenCodeToolCall.Status.Completed
    }

    private fun toolInput(detail: MgyToolDetail): OpenCodeJSONValue {
        val values = LinkedHashMap<String, OpenCodeJSONValue>()
        when (detail.kind) {
            "terminal" -> {
                val cmd = detail.command?.trim()
                values["command"] = OpenCodeJSONValue.Str(
                    detail.command ?: detail.summary ?: detail.title.orEmpty(),
                )
                val label = detail.title?.trim()?.takeIf { it.isNotEmpty() && it != cmd }
                    ?: detail.summary?.trim()?.takeIf { it.isNotEmpty() && it != cmd }
                if (label != null) values["description"] = OpenCodeJSONValue.Str(label)
                detail.cwd?.takeIf { it.isNotBlank() }?.let { values["cwd"] = OpenCodeJSONValue.Str(it) }
            }

            "read", "edit", "list" -> {
                values["path"] = OpenCodeJSONValue.Str(
                    fileUriToPath(detail.fileUri)
                        ?: detail.fileName
                        ?: detail.summary
                        ?: detail.title.orEmpty(),
                )
                if (detail.startLine > 0) {
                    values["startLine"] = OpenCodeJSONValue.Number(detail.startLine.toDouble())
                }
                if (detail.endLine > 0) {
                    values["endLine"] = OpenCodeJSONValue.Number(detail.endLine.toDouble())
                }
            }

            "search" -> {
                values["pattern"] = OpenCodeJSONValue.Str(
                    detail.summary ?: detail.command ?: detail.title.orEmpty(),
                )
            }

            else -> {
                val description = detail.summary ?: detail.title ?: detail.name
                if (!description.isNullOrBlank()) {
                    values["description"] = OpenCodeJSONValue.Str(description)
                }
            }
        }
        return OpenCodeJSONValue.Object(values)
    }

    private fun toolMetadata(
        message: MgyMessage,
        detail: MgyToolDetail,
        isLastInBatch: Boolean,
        batchRunning: Boolean,
    ): Map<String, OpenCodeJSONValue> {
        val values = LinkedHashMap<String, OpenCodeJSONValue>()
        if (detail.kind.isNotBlank()) values["mgyKind"] = OpenCodeJSONValue.Str(detail.kind)
        if (detail.name.isNotBlank()) values["mgyName"] = OpenCodeJSONValue.Str(detail.name)
        if (detail.stepIndex != 0) values["stepIndex"] = OpenCodeJSONValue.Number(detail.stepIndex.toDouble())
        detail.fileUri?.takeIf { it.isNotBlank() }?.let { values["fileUri"] = OpenCodeJSONValue.Str(it) }
        if (detail.additions > 0) values["additions"] = OpenCodeJSONValue.Number(detail.additions.toDouble())
        if (detail.deletions > 0) values["deletions"] = OpenCodeJSONValue.Number(detail.deletions.toDouble())
        detail.exitCode?.let { values["exitCode"] = OpenCodeJSONValue.Number(it.toDouble()) }
        detail.duration?.takeIf { it.isNotBlank() }?.let { values["duration"] = OpenCodeJSONValue.Str(it) }
        detail.prefix?.let { values["mgyPrefix"] = OpenCodeJSONValue.Str(it.trim()) }
        detail.title?.trim()?.takeIf { it.isNotEmpty() }?.let { values["mgyTitle"] = OpenCodeJSONValue.Str(it) }
        detail.summary?.trim()?.takeIf { it.isNotEmpty() }?.let { values["mgySummary"] = OpenCodeJSONValue.Str(it) }
        detail.fileName?.trim()?.takeIf { it.isNotEmpty() }?.let { values["mgyFileName"] = OpenCodeJSONValue.Str(it) }
        if (detail.startLine > 0) values["mgyStartLine"] = OpenCodeJSONValue.Number(detail.startLine.toDouble())
        if (detail.endLine > 0) values["mgyEndLine"] = OpenCodeJSONValue.Number(detail.endLine.toDouble())
        if (detail.numResults > 0) values["mgyNumResults"] = OpenCodeJSONValue.Number(detail.numResults.toDouble())
        if (detail.hasDiffStats) values["mgyHasDiffStats"] = OpenCodeJSONValue.Bool(true)
        if (isLastInBatch) appendBatchMetadata(values, message, batchRunning)
        return values
    }

    private fun appendBatchMetadata(
        values: MutableMap<String, OpenCodeJSONValue>,
        message: MgyMessage,
        batchRunning: Boolean,
    ) {
        message.focusText?.trim()?.takeIf { it.isNotEmpty() }?.let {
            values["mgyFocusText"] = OpenCodeJSONValue.Str(it)
        }
        val thinkingDuration = message.thinkingDuration?.trim()?.takeIf { it.isNotEmpty() }
            ?: message.thinkingBlocks.lastOrNull()?.duration?.trim()?.takeIf { it.isNotEmpty() }
        thinkingDuration?.let { values["mgyThinkingDuration"] = OpenCodeJSONValue.Str(it) }
        val thinkingText = message.thinking?.trim()?.takeIf { it.isNotEmpty() }
            ?: message.thinkingBlocks
                .mapNotNull { it.text.trim().takeIf { t -> t.isNotEmpty() } }
                .joinToString("\n\n")
                .takeIf { it.isNotEmpty() }
        thinkingText?.let { values["mgyThinkingText"] = OpenCodeJSONValue.Str(it.take(MAX_TOOL_TEXT)) }
        if (thinkingDuration != null || thinkingText != null) {
            val thinkingActive = message.thinkingBlocks.lastOrNull()?.status == "running" ||
                (batchRunning && message.toolDetails.none { it.status == "running" })
            values["mgyThinkingActive"] = OpenCodeJSONValue.Bool(thinkingActive)
        }
    }

    fun parseInstant(value: String?): Instant? {
        val text = value?.trim().orEmpty()
        if (text.isEmpty()) return null
        return try {
            Instant.parse(text)
        } catch (_: Exception) {
            try {
                OffsetDateTime.parse(text).toInstant()
            } catch (_: Exception) {
                null
            }
        }
    }

    /** A gateway background task as the shell UI sees it; its id carries the conversation for later reads. */
    fun shell(task: MgyBackgroundTask): OpenCodeShell {
        val taskID = task.taskId.ifBlank { "task-${task.stepIndex}" }
        return OpenCodeShell(
            id = shellID(task.conversationId, taskID),
            command = task.commandLine?.takeIf { it.isNotBlank() }
                ?: task.toolSummary?.takeIf { it.isNotBlank() }
                ?: task.toolName.orEmpty(),
            sessionID = task.conversationId.takeIf { it.isNotBlank() },
            isListed = true,
            status = OpenCodeShell.Status.Running,
            startedAt = parseInstant(task.startTime),
        )
    }

    fun shellID(sessionID: String, taskID: String): String = "gravity:$sessionID:$taskID"

    fun shellRef(id: String): Pair<String, String>? {
        if (!id.startsWith("gravity:")) return null
        val rest = id.removePrefix("gravity:")
        val separator = rest.indexOf(':')
        if (separator <= 0 || separator == rest.lastIndex) return null
        return rest.substring(0, separator) to rest.substring(separator + 1)
    }

    /**
     * Maps the gateway's newest-bytes log read onto absolute cursors. A cursor older than the
     * returned tail jumps to its first byte; the bytes in between are already gone.
     */
    fun shellOutputPage(log: MgyBackgroundTaskLog, cursor: Int, limit: Int): OpenCodeShellOutputPage {
        val size = log.sizeBytes.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
        if (limit <= 0 || cursor >= size) return OpenCodeShellOutputPage("", size, size)
        val content = log.content.encodeToByteArray()
        val start = (size - content.size).coerceAtLeast(0)
        val from = cursor.coerceAtLeast(start)
        if (from >= size) return OpenCodeShellOutputPage("", size, size)
        val offset = from - start
        var take = minOf(limit, content.size - offset)
        if (take <= 0) return OpenCodeShellOutputPage("", from, size)
        // Never split a UTF-8 character between pages.
        while (take > 0 && offset + take < content.size && (content[offset + take].toInt() and 0xC0) == 0x80) take--
        if (take <= 0) return OpenCodeShellOutputPage("", from, size)
        return OpenCodeShellOutputPage(
            content.copyOfRange(offset, offset + take).decodeToString(),
            from + take,
            size,
        )
    }

    fun skills(response: MgySkillsResponse): List<OpenCodeAutocompleteSkill> = response.skills
        .filter { it.path.isNotBlank() && it.name.isNotBlank() }
        .map { OpenCodeAutocompleteSkill(it.path, it.name, it.description) }
        .distinctBy { it.id }.sortedBy { it.name.lowercase() }

    fun mcpServers(response: MgyMcpStatesResponse): List<OpenCodeMCPServer> = response.states
        .filter { it.spec.serverName.isNotBlank() }.map { state ->
            val status = when {
                state.spec.disabled || state.status == "MCP_SERVER_STATUS_DISABLED_BY_ADMIN" -> OpenCodeMCPServer.Status.Disabled
                state.needsPluginSignIn || !state.authUrl.isNullOrBlank() -> OpenCodeMCPServer.Status.Failed("Sign in to this MCP server in Antigravity on the computer, then reconnect it here.")
                state.status == "MCP_SERVER_STATUS_READY" -> OpenCodeMCPServer.Status.Connected
                state.status == "MCP_SERVER_STATUS_PENDING" || (response.isLoading && state.status == "MCP_SERVER_STATUS_UNSPECIFIED") -> OpenCodeMCPServer.Status.Pending
                state.status == "MCP_SERVER_STATUS_ERROR" -> OpenCodeMCPServer.Status.Failed(state.error ?: "MCP server failed to start")
                else -> OpenCodeMCPServer.Status.Unknown(state.status)
            }
            OpenCodeMCPServer(state.spec.serverName, status, integrationID = null)
        }

    /** Decode a file URI once; '+' is a path character, and authority denotes a UNC host. */
    fun fileUriToPath(value: String?): String? {
        val raw = value?.trim().orEmpty()
        if (raw.isEmpty()) return null
        if (!raw.startsWith("file:", ignoreCase = true)) return raw
        val uri = runCatching { URI(raw.replace('\\', '/').replace(" ", "%20")) }.getOrNull()
            ?: return raw
        val authority = uri.authority.orEmpty()
        val path = uri.path ?: return raw
        if (authority.matches(Regex("[A-Za-z]:"))) return (authority + path).replace('/', '\\')
        if (authority.isNotEmpty() && !authority.equals("localhost", ignoreCase = true)) {
            return "\\\\$authority${path.replace('/', '\\')}"
        }
        if (path.matches(Regex("^/[A-Za-z]:.*"))) return path.drop(1).replace('/', '\\')
        if (path.startsWith("//")) return path.replace('/', '\\')
        return path
    }

    /** Use slash-prefixed Windows paths so Android's composer never resolves them on the phone. */
    fun autocompleteFiles(response: MgyFileSearchResponse, directory: String, limit: Int): List<OpenCodeAutocompleteFile> {
        val base = directory.replace('\\', '/').trimEnd('/')
        return response.results.asSequence().filter { !it.isDirectory }.mapNotNull { hit ->
            val path = fileUriToPath(hit.uri.ifBlank { hit.path })?.replace('\\', '/') ?: return@mapNotNull null
            val normalized = if (path.matches(Regex("^/[A-Za-z]:.*"))) path.drop(1) else path
            val absolute = when {
                normalized.matches(Regex("^[A-Za-z]:/.*")) -> "/$normalized"
                normalized.startsWith('/') -> normalized
                else -> return@mapNotNull null
            }
            val relative = if (normalized.startsWith("$base/", ignoreCase = true)) normalized.drop(base.length + 1)
                else hit.relativePath.replace('\\', '/').ifBlank { normalized.substringAfterLast('/') }
            OpenCodeAutocompleteFile(relative, absolute, base)
        }.distinctBy { it.absolutePath }.take(limit.coerceAtLeast(0)).toList()
    }

    fun normalizePath(value: String?): String = value.orEmpty()
        .replace('/', '\\')
        .trimEnd('\\')
        .lowercase()

    fun folderName(value: String?): String {
        val path = value.orEmpty().replace('\\', '/').trimEnd('/')
        return path.substringAfterLast('/').ifEmpty { path.ifEmpty { "Project" } }
    }

    fun pendingInput(queued: MgyQueuedMessage): OpenCodePendingInput {
        val nativeQuotes = queued.quotes.map { OpenCodeQuote(it.text) }
        val (mappedQuotes, finalText) = if (nativeQuotes.isNotEmpty()) {
            parseInterleavedQuotesAndBricks(nativeQuotes, queued.text)
        } else {
            val (inlineQuotes, normalizedText) = extractInlineQuoteBlocks(queued.text)
            if (inlineQuotes.isNotEmpty()) {
                parseInterleavedQuotesAndBricks(inlineQuotes, normalizedText)
            } else {
                emptyList<OpenCodeQuote>() to queued.text
            }
        }
        return OpenCodePendingInput(
            id = queued.clientMessageId ?: queued.id,
            text = finalText,
            delivery = OpenCodeDelivery.Queue,
            quotes = mappedQuotes,
        )
    }

    internal fun extractInlineQuoteBlocks(rawText: String): Pair<List<OpenCodeQuote>, String> {
        val blockRegex = Regex("""(?m)^\[Quote\]\r?\n((?:>[^\r\n]*(?:\r?\n|$))+)\[/Quote\](?:(\r?\n\r?\n)|(\r?\n))?""")
        val matches = blockRegex.findAll(rawText).toList()
        if (matches.isEmpty()) return emptyList<OpenCodeQuote>() to rawText

        val quotes = ArrayList<OpenCodeQuote>(matches.size)
        val sb = StringBuilder(rawText.length)
        var cursor = 0
        for (match in matches) {
            sb.append(rawText, cursor, match.range.first)
            val body = match.groupValues[1]
            val extracted = body.replace("\r\n", "\n")
                .trimEnd('\n')
                .lines()
                .joinToString("\n") { line ->
                    when {
                        line.startsWith("> ") -> line.drop(2)
                        line.startsWith(">") -> line.drop(1)
                        else -> line
                    }
                }
                .trim()
            quotes += OpenCodeQuote(text = extracted)
            val hasDoubleNewline = match.groupValues[2].isNotEmpty()
            sb.append(if (hasDoubleNewline) "@[Quote]\n\n" else "@[Quote]")
            cursor = match.range.last + 1
        }
        sb.append(rawText, cursor, rawText.length)
        return quotes to sb.toString()
    }

    private fun parseInterleavedQuotesAndBricks(
        quotes: List<OpenCodeQuote>,
        rawText: String,
    ): Pair<List<OpenCodeQuote>, String> {
        if (quotes.isEmpty()) return quotes to rawText.trim()
        val footerRegex = Regex("""(?ms)(?:\r?\n)*📎\s*(?:附件|Attachments|添付ファイル)[^\r\n]*[:：](?:\r?\n-\s*[^\r\n]+)+\s*$""")
        val footerMatch = footerRegex.find(rawText)
        val footer = footerMatch?.value?.trim().orEmpty()
        val textWithoutFooter = if (footerMatch != null) rawText.substring(0, footerMatch.range.first) else rawText

        val tokenRegex = Regex("""@\[Quote\]|(?m)^\[Brick\s+\d+[^\]]*\]""")
        val matches = tokenRegex.findAll(textWithoutFooter).toList()
        val updated = quotes.toMutableList()
        val brickSections = ArrayList<String>()
        val trailingParts = ArrayList<String>()

        fun cleanQuoteSeg(s: String): String =
            s.replace("@[Quote]", "").trim()

        if (matches.isEmpty()) {
            val trimmed = textWithoutFooter.trim()
            if (trimmed.isNotEmpty()) {
                if (quotes.size == 1) {
                    val doubleNl = Regex("""\r?\n\r?\n""").find(trimmed)
                    if (doubleNl != null) {
                        val first = trimmed.substring(0, doubleNl.range.first).trim()
                        val rest = trimmed.substring(doubleNl.range.last + 1).trim()
                        updated[0] = updated[0].copy(comment = first.ifEmpty { null })
                        if (rest.isNotEmpty()) trailingParts += rest
                    } else {
                        updated[0] = updated[0].copy(comment = trimmed)
                    }
                } else {
                    trailingParts += trimmed
                }
            }
            val finalNoMatch = (trailingParts + listOfNotNull(footer.ifEmpty { null })).joinToString("\n\n")
            return updated to finalNoMatch
        }

        val leading = textWithoutFooter.substring(0, matches.first().range.first).trim()
        if (leading.isNotEmpty()) trailingParts += leading

        var quoteIndex = 0
        for (k in matches.indices) {
            val token = matches[k]
            val segStart = token.range.last + 1
            val segEnd = if (k + 1 < matches.size) matches[k + 1].range.first else textWithoutFooter.length
            val rawSeg = textWithoutFooter.substring(segStart, segEnd)
            val isLastToken = k == matches.lastIndex

            if (token.value == "@[Quote]") {
                val targetIdx = quoteIndex
                quoteIndex += 1
                if (targetIdx >= updated.size) {
                    val extra = cleanQuoteSeg(rawSeg)
                    if (extra.isNotEmpty()) trailingParts += extra
                    continue
                }
                if (!isLastToken) {
                    updated[targetIdx] = updated[targetIdx].copy(comment = cleanQuoteSeg(rawSeg).ifEmpty { null })
                } else {
                    val normalized = rawSeg.replace("\r\n", "\n")
                    if (normalized.startsWith("\n\n") || normalized.startsWith(" \n\n")) {
                        val rest = cleanQuoteSeg(normalized)
                        if (rest.isNotEmpty()) trailingParts += rest
                    } else {
                        val trimmed = normalized.trim()
                        val splitMatch = Regex("""\n\n""").find(trimmed)
                        if (splitMatch != null) {
                            val comment = cleanQuoteSeg(trimmed.substring(0, splitMatch.range.first)).ifEmpty { null }
                            val rest = cleanQuoteSeg(trimmed.substring(splitMatch.range.last + 1))
                            updated[targetIdx] = updated[targetIdx].copy(comment = comment)
                            if (rest.isNotEmpty()) trailingParts += rest
                        } else {
                            updated[targetIdx] = updated[targetIdx].copy(comment = cleanQuoteSeg(trimmed).ifEmpty { null })
                        }
                    }
                }
            } else {
                val body = rawSeg.trim()
                brickSections += if (body.isNotEmpty()) "${token.value}\n$body" else token.value
            }
        }

        val finalText = (brickSections + trailingParts + listOfNotNull(footer.ifEmpty { null }))
            .filter { it.isNotBlank() }
            .joinToString("\n\n")
        return updated to finalText
    }

    internal fun runError(message: MgyMessage): OpenCodeRunError {
        val type = when (message.errorKind?.trim()?.lowercase()) {
            "context_overflow" -> "provider.invalid-request"
            "rate_limit" -> "provider.rate-limit"
            "quota" -> "provider.quota"
            "auth" -> "provider.auth"
            "timeout" -> "provider.timeout"
            "overloaded", "server_error" -> "provider.internal"
            "network", "transport" -> "provider.transport"
            "content_filter" -> "provider.content-filter"
            else -> "provider.unknown"
        }
        return OpenCodeRunError(
            type = type,
            message = message.text.ifBlank { message.errorKind ?: "Antigravity error" },
        )
    }

    private val AGENT_EMBED_REGEX = Regex(
        """<agent-embed\s+[^>]*src\s*=\s*["']([^"']+)["'][^>]*>(?:\s*</agent-embed>)?""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
    )

    internal fun rewriteAgentEmbeds(text: String): String {
        if (!text.contains("agent-embed", ignoreCase = true)) return text
        val lines = text.split('\n')
        val out = StringBuilder(text.length)
        var inFence = false
        var fenceChar = '\u0000'
        val buffer = StringBuilder()

        fun flushBuffer() {
            if (buffer.isEmpty()) return
            val replaced = AGENT_EMBED_REGEX.replace(buffer.toString()) { match ->
                val src = match.groupValues[1].trim()
                val rawName = src.substringBefore('?').substringBefore('#')
                    .replace('\\', '/')
                    .substringAfterLast('/')
                val label = runCatching { java.net.URLDecoder.decode(rawName, "UTF-8") }.getOrDefault(rawName)
                    .ifBlank { "Embedded view" }
                "[$label]($src)"
            }
            out.append(replaced)
            buffer.setLength(0)
        }

        for ((idx, line) in lines.withIndex()) {
            val withNewline = if (idx < lines.lastIndex) "$line\n" else line
            val trimmed = line.trimStart()
            val startsFence = trimmed.startsWith("```") || trimmed.startsWith("~~~")
            if (!inFence && startsFence) {
                flushBuffer()
                inFence = true
                fenceChar = trimmed[0]
                out.append(withNewline)
            } else if (inFence && trimmed.startsWith("$fenceChar$fenceChar$fenceChar")) {
                inFence = false
                fenceChar = '\u0000'
                out.append(withNewline)
            } else if (inFence) {
                out.append(withNewline)
            } else {
                buffer.append(withNewline)
            }
        }
        flushBuffer()
        return out.toString()
    }

    private const val MAX_TOOL_TEXT = 20_000
}
