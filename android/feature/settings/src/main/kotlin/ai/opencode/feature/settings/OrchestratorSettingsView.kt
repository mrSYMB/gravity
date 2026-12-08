package ai.opencode.feature.settings

import ai.opencode.core.dependencies.dependency
import ai.opencode.core.sharing.SharedKeys
import ai.opencode.core.sharing.shared
import ai.opencode.core.store.observe
import ai.opencode.core.ui.GravityLedPalette
import ai.opencode.core.ui.OpenCodeIcon
import ai.opencode.core.ui.OpenCodeTextStyles
import ai.opencode.core.ui.OpenCodeTheme
import ai.opencode.core.ui.SFSymbol
import ai.opencode.core.ui.ThemeSharedKeys
import ai.opencode.server.gravity.GravityOrchestratorConfig
import ai.opencode.server.gravity.GravityOrchestratorModel
import ai.opencode.server.gravity.GravityRemoteClient
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

internal data class OrchestratorEffortVariant(
    val model: GravityOrchestratorModel,
    val effort: String,
    val label: String,
)

internal data class OrchestratorModelFamily(
    val baseName: String,
    val variants: List<OrchestratorEffortVariant>,
)

private val ORCHESTRATOR_EFFORT_REGEX =
    Regex("""^(.*)\s+\((none|minimal|low|medium|high|xhigh|extra\s+high|max|ultra)\)$""", RegexOption.IGNORE_CASE)

private fun effortOrder(effort: String): Int = when (effort.lowercase()) {
    "low" -> 0
    "medium" -> 1
    "high" -> 2
    "xhigh" -> 3
    "max" -> 4
    "default" -> 5
    else -> 99
}

private fun effortDisplayLabel(effort: String): String = when (effort.lowercase()) {
    "low" -> "Low"
    "medium" -> "Medium"
    "high" -> "High"
    "xhigh" -> "XHigh"
    "max" -> "Max"
    else -> effort.replaceFirstChar { it.uppercase() }
}

internal fun groupOrchestratorModels(models: List<GravityOrchestratorModel>): List<OrchestratorModelFamily> {
    val buckets = LinkedHashMap<String, MutableList<OrchestratorEffortVariant>>()
    for (model in models) {
        val display = model.name.ifBlank { model.id }.trim()
        val match = ORCHESTRATOR_EFFORT_REGEX.matchEntire(display)
        if (match != null) {
            val base = match.groupValues[1].trim()
            val rawEffort = match.groupValues[2].lowercase().replace(Regex("""\s+"""), " ")
            val normEffort = if (rawEffort == "extra high") "xhigh" else rawEffort
            val label = effortDisplayLabel(normEffort)
            buckets.getOrPut(base) { mutableListOf() }
                .add(OrchestratorEffortVariant(model = model, effort = normEffort, label = label))
        } else {
            buckets.getOrPut(display) { mutableListOf() }
                .add(OrchestratorEffortVariant(model = model, effort = "default", label = "Default"))
        }
    }
    return buckets.map { (base, variants) ->
        OrchestratorModelFamily(
            baseName = base,
            variants = variants.sortedBy { effortOrder(it.effort) }.distinctBy { it.effort },
        )
    }
}

private fun pickVariantForFamily(
    family: OrchestratorModelFamily,
    preferredEffort: String?,
    blockedModelID: String? = null,
): OrchestratorEffortVariant? {
    val eligible = family.variants.filter {
        blockedModelID.isNullOrBlank() || !it.model.id.equals(blockedModelID, ignoreCase = true)
    }
    if (eligible.isEmpty()) return null
    if (!preferredEffort.isNullOrBlank()) {
        eligible.firstOrNull { it.effort == preferredEffort }?.let { return it }
    }
    return eligible.firstOrNull { it.effort == "high" }
        ?: eligible.firstOrNull { it.effort == "medium" }
        ?: eligible.firstOrNull()
}

@Composable
fun OrchestratorSettingsView(store: SettingsStore) {
    val server by store.observe { it.server }
    val scheme by remember { shared(ThemeSharedKeys.appearanceColorScheme).flow }.collectAsState()
    val ledPaletteId by remember { shared(SharedKeys.ledPalette).flow }.collectAsState()
    val selectedLedPalette = remember(ledPaletteId) { GravityLedPalette.fromId(ledPaletteId) }
    val isDark = scheme.resolveIsDark(isSystemInDarkTheme())
    val remoteClient = remember { dependency(GravityRemoteClient) }
    val scope = rememberCoroutineScope()

    var config by remember { mutableStateOf<GravityOrchestratorConfig?>(null) }
    var loading by remember { mutableStateOf(true) }
    var savingRole by remember { mutableStateOf<String?>(null) }
    var errorText by remember { mutableStateOf<String?>(null) }
    var reloadTick by remember { mutableIntStateOf(0) }

    LaunchedEffect(server?.persistenceID, reloadTick) {
        val currentServer = server
        if (currentServer == null) {
            config = null
            loading = false
            errorText = "No active server connected."
            return@LaunchedEffect
        }
        loading = true
        errorText = null
        try {
            config = remoteClient.orchestratorConfig(currentServer)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            errorText = e.message?.ifBlank { null } ?: "Unable to load Orchestrator configuration."
        } finally {
            loading = false
        }
    }

    fun applySelection(
        orchestratorModel: String? = null,
        executorModel: String? = null,
        roleLabel: String,
    ) {
        val currentServer = server ?: return
        if (savingRole != null) return
        savingRole = roleLabel
        errorText = null
        scope.launch {
            try {
                config = remoteClient.updateOrchestratorConfig(
                    server = currentServer,
                    orchestratorModel = orchestratorModel,
                    executorModel = executorModel,
                )
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                errorText = e.message?.ifBlank { null } ?: "Failed to update $roleLabel."
            } finally {
                savingRole = null
            }
        }
    }

    SettingsPageScaffold(title = "Orchestrator", store = store) {
        if (loading && config == null) {
            settingsSection(key = "loading") {
                SettingsRowFrame {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = selectedLedPalette.accent(isDark),
                        )
                        Text(
                            "Loading Orchestrator & Executor models…",
                            style = SettingsText.title,
                            color = OpenCodeTheme.colors.secondaryText,
                        )
                    }
                }
            }
            return@SettingsPageScaffold
        }

        val currentConfig = config
        if (currentConfig == null) {
            settingsSection(key = "error") {
                SettingsRowFrame {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            errorText ?: "Orchestrator configuration is unavailable.",
                            style = SettingsText.title,
                            color = OpenCodeTheme.colors.text,
                        )
                        Text(
                            "Make sure Gravity Gateway on your PC is updated and running.",
                            style = SettingsText.summary,
                            color = OpenCodeTheme.colors.secondaryText,
                        )
                    }
                }
                SettingsDivider(inset = true)
                SettingsRowFrame(onClick = { reloadTick++ }) {
                    Text("Retry", style = SettingsText.title, color = selectedLedPalette.accent(isDark))
                }
            }
            return@SettingsPageScaffold
        }

        val orchestratorFamilies = remember(currentConfig.orchestratorModels) {
            groupOrchestratorModels(currentConfig.orchestratorModels)
        }
        val executorFamilies = remember(currentConfig.executorModels) {
            groupOrchestratorModels(currentConfig.executorModels)
        }

        val activeOrchFamily = orchestratorFamilies.firstOrNull { fam ->
            fam.variants.any { it.model.id.equals(currentConfig.orchestratorModel, ignoreCase = true) }
        } ?: orchestratorFamilies.firstOrNull()
        val activeOrchVariant = activeOrchFamily?.variants?.firstOrNull {
            it.model.id.equals(currentConfig.orchestratorModel, ignoreCase = true)
        } ?: activeOrchFamily?.variants?.firstOrNull()

        val activeExecFamily = executorFamilies.firstOrNull { fam ->
            fam.variants.any { it.model.id.equals(currentConfig.executorModel, ignoreCase = true) }
        } ?: executorFamilies.firstOrNull()
        val activeExecVariant = activeExecFamily?.variants?.firstOrNull {
            it.model.id.equals(currentConfig.executorModel, ignoreCase = true)
        } ?: activeExecFamily?.variants?.firstOrNull()

        settingsSection(key = "active-pair", header = "Active Pair") {
            ActivePairCard(
                orchestratorBase = activeOrchFamily?.baseName ?: currentConfig.orchestratorModel.ifBlank { "Unset" },
                orchestratorEffort = activeOrchVariant?.label.orEmpty(),
                executorBase = activeExecFamily?.baseName ?: currentConfig.executorModel.ifBlank { "Unset" },
                executorEffort = activeExecVariant?.label.orEmpty(),
                executorSource = currentConfig.executorSource,
                savingRole = savingRole,
                errorText = errorText,
                ledPalette = selectedLedPalette,
                isDark = isDark,
            )
        }

        if (orchestratorFamilies.isNotEmpty()) {
            settingsSection(
                key = "orchestrator-section",
                header = "Orchestrator",
                footer = {
                    SettingsFooterText(
                        "Plans architecture and coordinates steps. Applied to new sessions and Orchestrator turns.",
                    )
                },
            ) {
                orchestratorFamilies.forEachIndexed { index, family ->
                    if (index > 0) SettingsDivider(inset = true)
                    val isSelected = family.baseName == activeOrchFamily?.baseName
                    SettingsRowFrame(
                        enabled = savingRole == null && !isSelected,
                        onClick = {
                            val nextVariant = pickVariantForFamily(
                                family = family,
                                preferredEffort = activeOrchVariant?.effort,
                            ) ?: return@SettingsRowFrame
                            applySelection(orchestratorModel = nextVariant.model.id, roleLabel = "Orchestrator")
                        },
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text(
                                family.baseName,
                                style = SettingsText.title,
                                color = OpenCodeTheme.colors.text,
                                modifier = Modifier.weight(1f),
                            )
                            if (isSelected) {
                                OpenCodeIcon(
                                    SFSymbol.Checkmark,
                                    contentDescription = null,
                                    size = 18.dp,
                                    tint = selectedLedPalette.accent(isDark),
                                )
                            }
                        }
                    }
                }
                val variants = activeOrchFamily?.variants.orEmpty()
                if (variants.size > 1) {
                    SettingsDivider(inset = true)
                    EffortSelectorRow(
                        label = "Reasoning",
                        variants = variants,
                        selectedModelID = currentConfig.orchestratorModel,
                        blockedModelID = null,
                        enabled = savingRole == null,
                        accentColor = selectedLedPalette.accent(isDark),
                        onSelect = { variant ->
                            if (!variant.model.id.equals(currentConfig.orchestratorModel, ignoreCase = true)) {
                                applySelection(orchestratorModel = variant.model.id, roleLabel = "Orchestrator")
                            }
                        },
                    )
                }
            }
        }

        if (executorFamilies.isNotEmpty()) {
            settingsSection(
                key = "executor-section",
                header = "Executor",
                footer = {
                    SettingsFooterText(
                        "Executes edits, searches, and commands. Synced with Antigravity Desktop on your PC.",
                    )
                },
            ) {
                executorFamilies.forEachIndexed { index, family ->
                    if (index > 0) SettingsDivider(inset = true)
                    val isSelected = family.baseName == activeExecFamily?.baseName
                    val candidate = pickVariantForFamily(
                        family = family,
                        preferredEffort = activeExecVariant?.effort,
                        blockedModelID = currentConfig.orchestratorModel,
                    )
                    SettingsRowFrame(
                        enabled = savingRole == null && !isSelected && candidate != null,
                        onClick = {
                            val nextVariant = candidate ?: return@SettingsRowFrame
                            applySelection(executorModel = nextVariant.model.id, roleLabel = "Executor")
                        },
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().alpha(if (candidate == null && !isSelected) 0.45f else 1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text(
                                family.baseName,
                                style = SettingsText.title,
                                color = OpenCodeTheme.colors.text,
                                modifier = Modifier.weight(1f),
                            )
                            if (isSelected) {
                                OpenCodeIcon(
                                    SFSymbol.Checkmark,
                                    contentDescription = null,
                                    size = 18.dp,
                                    tint = selectedLedPalette.spectrum(0.85f, isDark),
                                )
                            }
                        }
                    }
                }
                val variants = activeExecFamily?.variants.orEmpty()
                if (variants.size > 1) {
                    SettingsDivider(inset = true)
                    EffortSelectorRow(
                        label = "Reasoning",
                        variants = variants,
                        selectedModelID = currentConfig.executorModel,
                        blockedModelID = currentConfig.orchestratorModel,
                        enabled = savingRole == null,
                        accentColor = selectedLedPalette.spectrum(0.85f, isDark),
                        onSelect = { variant ->
                            if (!variant.model.id.equals(currentConfig.executorModel, ignoreCase = true)) {
                                applySelection(executorModel = variant.model.id, roleLabel = "Executor")
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun ActivePairCard(
    orchestratorBase: String,
    orchestratorEffort: String,
    executorBase: String,
    executorEffort: String,
    executorSource: String,
    savingRole: String?,
    errorText: String?,
    ledPalette: GravityLedPalette,
    isDark: Boolean,
) {
    val colors = OpenCodeTheme.colors
    val orchAccent = ledPalette.accent(isDark)
    val execAccent = ledPalette.spectrum(0.85f, isDark)
    val connectorColor = ledPalette.spectrum(0.55f, isDark)
    SettingsRowFrame {
        Column(
            modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            PairEndpointRow(
                role = "ORCHESTRATOR",
                modelName = orchestratorBase,
                effortLabel = orchestratorEffort,
                dotColor = orchAccent,
            )
            Box(
                modifier = Modifier
                    .padding(start = 4.dp)
                    .width(1.5.dp)
                    .height(10.dp)
                    .background(connectorColor.copy(alpha = 0.45f)),
            )
            PairEndpointRow(
                role = "EXECUTOR",
                modelName = executorBase,
                effortLabel = executorEffort,
                dotColor = execAccent,
            )
            Spacer(Modifier.height(2.dp))
            val statusLine = when {
                errorText != null -> errorText
                savingRole != null -> "Saving $savingRole…"
                executorSource == "desktop" -> "Synced with Antigravity Desktop"
                else -> "Using Gateway default executor"
            }
            val statusColor = if (errorText != null) colors.danger else colors.secondaryText
            Text(
                text = statusLine,
                style = OpenCodeTextStyles.footnote,
                color = statusColor,
            )
        }
    }
}

@Composable
private fun PairEndpointRow(
    role: String,
    modelName: String,
    effortLabel: String,
    dotColor: Color,
) {
    val colors = OpenCodeTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(9.dp)
                .clip(CircleShape)
                .background(dotColor),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = role,
                style = OpenCodeTextStyles.caption2.copy(
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 0.8.sp,
                ),
                color = colors.secondaryText,
            )
            Text(
                text = modelName,
                style = SettingsText.title,
                color = colors.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (effortLabel.isNotBlank() && effortLabel != "Default") {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(dotColor.copy(alpha = 0.14f))
                    .border(1.dp, dotColor.copy(alpha = 0.38f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 9.dp, vertical = 4.dp),
            ) {
                Text(
                    text = effortLabel,
                    style = OpenCodeTextStyles.caption1.copy(fontWeight = FontWeight.SemiBold),
                    color = dotColor,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun EffortSelectorRow(
    label: String,
    variants: List<OrchestratorEffortVariant>,
    selectedModelID: String,
    blockedModelID: String?,
    enabled: Boolean,
    accentColor: Color,
    onSelect: (OrchestratorEffortVariant) -> Unit,
) {
    val colors = OpenCodeTheme.colors
    SettingsRowFrame {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(label, style = SettingsText.title, color = colors.text)
            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                variants.forEach { variant ->
                    val isSelected = variant.model.id.equals(selectedModelID, ignoreCase = true)
                    val isBlocked = !blockedModelID.isNullOrBlank() &&
                        variant.model.id.equals(blockedModelID, ignoreCase = true) &&
                        !isSelected
                    val chipBg = if (isSelected) accentColor.copy(alpha = 0.16f) else Color.Transparent
                    val chipBorder = if (isSelected) accentColor else colors.border
                    val chipText = if (isSelected) accentColor else colors.secondaryText
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(9.dp))
                            .background(chipBg)
                            .border(1.dp, chipBorder, RoundedCornerShape(9.dp))
                            .alpha(if (isBlocked) 0.35f else 1f)
                            .clickable(enabled = enabled && !isBlocked) { onSelect(variant) }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = variant.label,
                            style = OpenCodeTextStyles.footnote.copy(
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                            ),
                            color = chipText,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}
