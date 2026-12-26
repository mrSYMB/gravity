package ai.opencode.server.mgy

import kotlinx.serialization.Serializable

// DTOs mirroring the Gravity gateway's client API. Only the fields this bridge uses are
// declared; the JSON reader ignores everything else.

@Serializable
data class MgyStatus(
    val status: String = "",
    val os: String? = null,
    val platform: String? = null,
    val gateway_id: String? = null,
    val gateway_name: String? = null,
    val upstream: MgyUpstream? = null,
    val compat: MgyCompat? = null,
)

/** `POST /gateway/cascade/new` creates the real Antigravity conversation behind a new session. */
@Serializable
data class MgyCreateCascadeResponse(
    val cascadeId: String = "",
    val status: String? = null,
    val error: String? = null,
)

@Serializable
data class MgyUpstream(
    val pid: Int? = null,
    val port: Int? = null,
    val is_healthy: Boolean = false,
    val version: String? = null,
)

@Serializable
data class MgyCompat(
    val version: String? = null,
    val checked: Boolean = false,
    val coreOk: Boolean = false,
    val unavailable: List<String> = emptyList(),
    val missingRpcs: List<String> = emptyList(),
)

/** `GET /gateway/quota`: the two usage windows per model provider, without account identity. */
@Serializable
data class MgyQuota(
    val gemini: MgyQuotaProvider? = null,
    val claude: MgyQuotaProvider? = null,
    val updatedAt: Long = 0,
)

@Serializable
data class MgyQuotaProvider(
    val fiveHour: MgyQuotaWindow? = null,
    val weekly: MgyQuotaWindow? = null,
)

@Serializable
data class MgyQuotaWindow(
    val remainingPercent: Double = 0.0,
    val resetAt: String? = null,
    val resetFriendly: String? = null,
)

@Serializable
internal data class MgySkillsResponse(val skills: List<MgySkill> = emptyList())

@Serializable
internal data class MgySkill(val path: String = "", val name: String = "", val description: String? = null)

@Serializable
internal data class MgyMcpStatesResponse(val states: List<MgyMcpState> = emptyList(), val isLoading: Boolean = false)

@Serializable
internal data class MgyMcpState(
    val spec: MgyMcpSpec = MgyMcpSpec(),
    val status: String = "MCP_SERVER_STATUS_UNSPECIFIED",
    val error: String? = null,
    val authUrl: String? = null,
    val needsPluginSignIn: Boolean = false,
)

@Serializable
internal data class MgyMcpSpec(val serverName: String = "", val disabled: Boolean = false)

@Serializable
internal data class MgyFileSearchResponse(val results: List<MgyFileSearchHit> = emptyList())

@Serializable
internal data class MgyFileSearchHit(
    val path: String = "",
    val relativePath: String = "",
    val uri: String = "",
    val isDirectory: Boolean = false,
)

@Serializable
data class MgyProject(
    val id: String = "",
    val name: String = "",
    val uri: String? = null,
    val path: String = "",
    val isWorkspace: Boolean = false,
    val sessionCount: Int = 0,
    val lastActive: String? = null,
)

@Serializable
data class MgyTrajectorySummaries(
    val trajectorySummaries: Map<String, MgyTrajectorySummary> = emptyMap(),
)

@Serializable
data class MgyTrajectorySummary(
    val summary: String? = null,
    val stepCount: Int = 0,
    val lastModifiedTime: String? = null,
    val createdTime: String? = null,
    val lastUserInputTime: String? = null,
    val trajectoryId: String? = null,
    val status: String? = null,
    val workspaces: List<MgyWorkspace> = emptyList(),
    val annotations: MgyAnnotations? = null,
    val trajectoryMetadata: MgyTrajectoryMetadata? = null,
    val needsInput: Boolean = false,
    val hasError: Boolean = false,
    val errorMessage: String? = null,
    val parentConversationId: String? = null,
    val nestingDepth: Int = 0,
    val hasRunningTasks: Boolean = false,
    val runningTaskCount: Int = 0,
    val hasRunningSubagents: Boolean = false,
    val notFullyIdle: Boolean = false,
    val workspaceName: String? = null,
    val isScheduledTask: Boolean = false,
    val currentBranch: String? = null,
    val isSideQuestion: Boolean = false,
)

@Serializable
data class MgyWorkspace(
    val workspaceFolderAbsoluteUri: String? = null,
)

@Serializable
data class MgyAnnotations(
    val title: String? = null,
    val lastUserViewTime: String? = null,
    val markedAsUnread: Boolean = false,
    val archived: Boolean = false,
    val pinned: Boolean = false,
    val starred: Boolean = false,
)

@Serializable
data class MgyTrajectoryMetadata(
    val workspaceUris: List<String> = emptyList(),
    val projectId: String? = null,
    val createdAt: String? = null,
    val parentConversationId: String? = null,
    val rootConversationId: String? = null,
    val nestingDepth: Int = 0,
)

@Serializable
data class MgyModelsResponse(
    val models: List<MgyModel> = emptyList(),
    val defaults: Map<String, String> = emptyMap(),
    val live: Boolean = false,
    val desktopActiveModel: String? = null,
    val desktopActiveModelName: String? = null,
    val modelPreferences: MgyModelPreferences? = null,
)

@Serializable
data class MgyModelPreferences(
    val favoriteModel1: String? = null,
    val favoriteModel2: String? = null,
    val customized: Boolean = false,
    val source: String? = null,
)

@Serializable
data class MgyModel(
    val id: String = "",
    val name: String = "",
    val provider: String = "",
    val `enum`: String? = null,
    val supportsImages: Boolean = false,
    val thinking: Boolean = false,
    val tag: String? = null,
    val maxTokens: Int? = null,
)

@Serializable
data class MgyStreamUpdate(
    val type: String = "update",
    val rev: Long = 0L,
    val cascadeId: String = "",
    val title: String? = null,
    val status: String = "",
    val hasError: Boolean = false,
    val errorMessage: String? = null,
    val duration: String? = null,
    val totalSteps: Int = 0,
    val totalTools: Int = 0,
    val totalMessages: Int = 0,
    val hasMore: Boolean = false,
    val nextOffset: Int = 0,
    val workspaceUri: String? = null,
    val messages: List<MgyMessage> = emptyList(),
    val turnOutline: List<MgyTurnOutline> = emptyList(),
    val queuedMessages: List<MgyQueuedMessage> = emptyList(),
    val subagents: List<MgySubagent> = emptyList(),
    val parentConversationId: String? = null,
    val subagentRole: String? = null,
    val isFullSnapshot: Boolean = false,
    val pendingInteraction: MgyPendingInteraction? = null,
    val activeModel: String? = null,
    val activeModelName: String? = null,
    val modelDisplayName: String? = null,
    val desktopActiveModel: String? = null,
    val desktopActiveModelName: String? = null,
    val startedAt: String? = null,
    val contextMeter: MgyContextMeter? = null,
    val isScheduledTask: Boolean = false,
)

@Serializable
data class MgyMessage(
    @kotlinx.serialization.Transient
    val resolvedImages: List<ai.opencode.server.model.OpenCodeImageAttachment> = emptyList(),
    val id: String = "",
    val type: String = "user",
    val role: String = "",
    val text: String = "",
    val content: String = "",
    val stepIndex: Int? = null,
    val toolCount: Int = 0,
    val toolNames: List<String> = emptyList(),
    val toolDetails: List<MgyToolDetail> = emptyList(),
    val thinking: String? = null,
    val thinkingDuration: String? = null,
    val thinkingBlocks: List<MgyThinkingBlock> = emptyList(),
    val focusText: String? = null,
    val startedAt: String? = null,
    val media: List<String> = emptyList(),
    val imageUrls: List<String> = emptyList(),
    val artifacts: List<MgyArtifact> = emptyList(),
    val slashCommands: List<MgySlashCommandMention> = emptyList(),
    val quotes: List<MgyQuote> = emptyList(),
    val attemptCount: Int? = null,
    val maxAttempts: Int? = null,
    val model: String? = null,
    val modelName: String? = null,
    val subagent: MgySubagent? = null,
    val stepPlan: MgyStepPlan? = null,
    val timestamp: String? = null,
    val clientMessageId: String? = null,
    val errorKind: String? = null,
    val isOverflow: Boolean = false,
    val isScheduledTask: Boolean = false,
)

@Serializable
data class MgyThinkingBlock(
    val stepIndex: Int = 0,
    val text: String = "",
    val duration: String? = null,
    val status: String? = null,
)

@Serializable
data class MgyArtifact(
    val uri: String = "",
    val title: String = "",
    val summary: String? = null,
)

@Serializable
data class MgyQuote(val text: String = "")

@Serializable
data class MgySlashCommandMention(
    val name: String = "",
    val title: String? = null,
)

@Serializable
data class MgyToolDetail(
    val name: String = "",
    val summary: String? = null,
    val status: String = "",
    val duration: String? = null,
    val stepIndex: Int = 0,
    val kind: String = "",
    val prefix: String? = null,
    val title: String? = null,
    val fileUri: String? = null,
    val fileName: String? = null,
    val startLine: Int = 0,
    val endLine: Int = 0,
    val additions: Int = 0,
    val deletions: Int = 0,
    val hasDiffStats: Boolean = false,
    val numResults: Int = 0,
    val command: String? = null,
    val cwd: String? = null,
    val output: String? = null,
    val numLinesAbove: Int = 0,
    val exitCode: Int? = null,
    val markdown: String? = null,
    val errorText: String? = null,
    val isArtifact: Boolean = false,
)

@Serializable
data class MgySubagent(
    val conversationId: String = "",
    val typeName: String? = null,
    val role: String? = null,
    val prompt: String? = null,
    val modelTier: String? = null,
    val runtimeModel: String? = null,
    val stepIndex: Int = 0,
    val status: String? = null,
    val stepCount: Int = 0,
    val title: String? = null,
)

@Serializable
data class MgyStepPlan(
    val anchorStepIndex: Int = 0,
    val items: List<MgyStepPlanItem> = emptyList(),
    val doneCount: Int = 0,
    val totalCount: Int = 0,
    val skippedCount: Int = 0,
    val failedCount: Int = 0,
)

@Serializable
data class MgyStepPlanItem(
    val key: String = "",
    val title: String = "",
    val status: String = "pending",
)

@Serializable
data class MgyQueuedMessage(
    val id: String = "",
    val text: String = "",
    val clientMessageId: String? = null,
    val createdAt: String? = null,
    val quotes: List<MgyQuote> = emptyList(),
    val media: List<String> = emptyList(),
    val imageUrls: List<String> = emptyList(),
)

@Serializable
data class MgyTurnOutline(
    val turnIndex: Int = 0,
    val firstMessageId: String = "",
    val messageOffset: Int = 0,
    val messageCount: Int = 0,
    val startStepIndex: Int? = null,
    val endStepIndex: Int? = null,
    val promptSummary: String = "",
    val totalTools: Int = 0,
    val modelName: String? = null,
    val timestamp: String? = null,
)

@Serializable
data class MgyContextMeter(
    val usedTokens: Long = 0,
    val maxTokens: Long = 0,
    val percentage: Double = 0.0,
    val inputTokens: Long = 0,
    val outputTokens: Long = 0,
    val cacheReadTokens: Long = 0,
    val thinkingTokens: Long = 0,
    val modelName: String? = null,
    val sessionCostUsd: Double = 0.0,
    val isOverflow: Boolean = false,
)

@Serializable
data class MgyPendingInteraction(
    val substepIndex: Int = 0,
    val type: String = "",
    val trajectoryId: String = "",
    val stepIndex: Int = 0,
    val title: String = "",
    val target: String? = null,
    val action: String? = null,
    val description: String? = null,
    val options: List<MgyInteractionOption> = emptyList(),
    val isMultiSelect: Boolean = false,
    val defaultOptionId: String? = null,
    val hasWriteIn: Boolean = false,
    val writeInLabel: String? = null,
    val writeInPlaceholder: String? = null,
    val questions: List<MgyInteractionQuestion> = emptyList(),
    val prompt: String? = null,
    val command: String? = null,
    val reason: String? = null,
)

@Serializable
data class MgyInteractionOption(
    val id: String = "",
    val text: String = "",
    val scope: Int? = null,
    val isDeny: Boolean = false,
    val isDefault: Boolean = false,
)

@Serializable
data class MgyInteractionQuestion(
    val question: String = "",
    val isMultiSelect: Boolean = false,
    val options: List<MgyInteractionOption> = emptyList(),
    val defaultOptionId: String? = null,
    val hasWriteIn: Boolean = false,
    val writeInLabel: String? = null,
    val writeInPlaceholder: String? = null,
)

@Serializable
data class MgyEventFrame(
    val type: String = "",
    val rev: Long = 0L,
    val ts: Long? = null,
    val desktop: String? = null,
    val unchanged: Boolean = false,
)

/** `GET /gateway/tasks/background`: running commands across every conversation. */
@Serializable
data class MgyBackgroundTasksResponse(
    val tasks: List<MgyBackgroundTask> = emptyList(),
)

@Serializable
data class MgyBackgroundTask(
    val conversationId: String = "",
    val conversationTitle: String? = null,
    val workspaceName: String? = null,
    val taskId: String = "",
    val stepIndex: Int = 0,
    val toolName: String? = null,
    val toolSummary: String? = null,
    val commandLine: String? = null,
    val startTime: String? = null,
    val logUri: String? = null,
    val isDaemon: Boolean = false,
)

/** `POST /gateway/tasks/background/log`: the newest bytes of a running task's capture. */
@Serializable
data class MgyBackgroundTaskLog(
    val taskId: String = "",
    val logUri: String = "",
    val content: String = "",
    val truncated: Boolean = false,
    val sizeBytes: Long = 0L,
)
