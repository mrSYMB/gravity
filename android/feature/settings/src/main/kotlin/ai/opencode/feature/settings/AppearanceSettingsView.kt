package ai.opencode.feature.settings

import ai.opencode.core.motion.MotionPresence
import ai.opencode.core.motion.MotionRole
import ai.opencode.core.ui.OpenCodeTopBar
import ai.opencode.core.ui.OpenCodeTopBarBackButton
import ai.opencode.core.ui.rememberOverscrollIfContentScrolls
import ai.opencode.core.motion.rememberReduceMotion
import ai.opencode.core.sharing.SharedKeys
import ai.opencode.core.sharing.shared
import ai.opencode.core.ui.AppTheme
import ai.opencode.core.ui.AppearanceColorScheme
import ai.opencode.core.ui.ChatBubbleStyle
import ai.opencode.core.ui.ComposerChipStyle
import ai.opencode.core.ui.ComposerLevelTint
import ai.opencode.core.ui.ConnectionHeroMode
import ai.opencode.core.ui.DrawerIconStyle
import ai.opencode.core.ui.GravityComposerChipPreview
import ai.opencode.core.ui.GravityDrawerIconVisual
import ai.opencode.core.ui.GravityLedPalette
import ai.opencode.core.ui.GravityShellGlyphVisual
import ai.opencode.core.ui.GravityVibePreset
import ai.opencode.core.ui.GravityVibes
import ai.opencode.core.ui.GravityWorkingGlyphVisual
import ai.opencode.core.ui.OpenCodeIcon
import ai.opencode.core.ui.OpenCodeRadius
import ai.opencode.core.ui.OpenCodeTextStyles
import ai.opencode.core.ui.OpenCodeTheme
import ai.opencode.core.ui.QuotaGaugeStyle
import ai.opencode.core.ui.QuotaGaugeVisual
import ai.opencode.core.ui.QuotaPlacement
import ai.opencode.core.ui.SendButtonStyle
import ai.opencode.core.ui.ShellGlyphStyle
import ai.opencode.core.ui.SFSymbol
import ai.opencode.core.ui.ThemeDefinition
import ai.opencode.core.ui.WorkingGlyphStyle
import ai.opencode.core.ui.rememberThemeDefinition
import ai.opencode.core.ui.ThemeSharedKeys
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import ai.opencode.core.ui.OpenCodeFonts
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Density
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Settings → Appearance: System / Light / Dark mode override and a `Theme` row with a three-dot
 * palette swatch that pushes [ThemesSettingsView] (`Settings › Appearance › Themes`). Choosing a
 * theme or mode re-themes Settings in place: `OpenCodeAppTheme` at the root observes the keys,
 * and Compose cross-fades the colours.
 */
@Composable
fun AppearanceSettingsView(store: SettingsStore) {
    val appTheme by remember { shared(ThemeSharedKeys.appTheme).flow }.collectAsState()
    val scheme by remember { shared(ThemeSharedKeys.appearanceColorScheme).flow }.collectAsState()
    val quotaStyleId by remember { shared(SharedKeys.quotaGaugeStyle).flow }.collectAsState()
    val selectedQuotaStyle = remember(quotaStyleId) { QuotaGaugeStyle.fromId(quotaStyleId) }
    val workingStyleId by remember { shared(SharedKeys.workingGlyphStyle).flow }.collectAsState()
    val selectedWorkingStyle = remember(workingStyleId) { WorkingGlyphStyle.fromId(workingStyleId) }
    val workingSpeed by remember { shared(SharedKeys.workingWaveSpeed).flow }.collectAsState()
    val shellStyleId by remember { shared(SharedKeys.shellGlyphStyle).flow }.collectAsState()
    val selectedShellStyle = remember(shellStyleId) { ShellGlyphStyle.fromId(shellStyleId) }
    val shellSpeed by remember { shared(SharedKeys.shellWaveSpeed).flow }.collectAsState()
    val drawerStyleId by remember { shared(SharedKeys.drawerIconStyle).flow }.collectAsState()
    val selectedDrawerStyle = remember(drawerStyleId) { DrawerIconStyle.fromId(drawerStyleId) }
    val composerChipStyleId by remember { shared(SharedKeys.composerChipStyle).flow }.collectAsState()
    val selectedComposerChipStyle = remember(composerChipStyleId) { ComposerChipStyle.fromId(composerChipStyleId) }
    val composerLevelTintId by remember { shared(SharedKeys.composerLevelTint).flow }.collectAsState()
    val selectedComposerLevelTint = remember(composerLevelTintId) { ComposerLevelTint.fromId(composerLevelTintId) }
    val ledPaletteId by remember { shared(SharedKeys.ledPalette).flow }.collectAsState()
    val selectedLedPalette = remember(ledPaletteId) { GravityLedPalette.fromId(ledPaletteId) }
    val sendStyleId by remember { shared(SharedKeys.sendButtonStyle).flow }.collectAsState()
    val selectedSendButtonStyle = remember(sendStyleId) { SendButtonStyle.fromId(sendStyleId) }
    val quotaPlacementId by remember { shared(SharedKeys.quotaPlacement).flow }.collectAsState()
    val selectedQuotaPlacement = remember(quotaPlacementId) { QuotaPlacement.fromId(quotaPlacementId) }
    val chatBubbleStyleId by remember { shared(SharedKeys.chatBubbleStyle).flow }.collectAsState()
    val selectedChatBubbleStyle = remember(chatBubbleStyleId) { ChatBubbleStyle.fromId(chatBubbleStyleId) }
    val heroModeId by remember { shared(SharedKeys.connectionHeroMode).flow }.collectAsState()
    val selectedHeroMode = remember(heroModeId) { ConnectionHeroMode.fromId(heroModeId) }
    val isDark = scheme.resolveIsDark(isSystemInDarkTheme())
    val send = { action: HomeSettingsFeature.Action -> store.send(SettingsFeature.Action.Settings(action)) }
    val modeHeader = stringResource(R.string.settings_appearance_mode_header)

    SettingsPageScaffold(title = stringResource(R.string.settings_appearance_title), store = store) {
        settingsSection(key = "live-preview", header = "Live Preview") {
            StudioLivePreviewCard(
                isDark = isDark,
                ledPalette = selectedLedPalette,
                quotaStyle = selectedQuotaStyle,
                quotaPlacement = selectedQuotaPlacement,
                chatBubbleStyle = selectedChatBubbleStyle,
                workingStyle = selectedWorkingStyle,
                workingSpeed = workingSpeed,
                shellStyle = selectedShellStyle,
                shellSpeed = shellSpeed,
                composerChipStyle = selectedComposerChipStyle,
                sendButtonStyle = selectedSendButtonStyle,
            )
        }
        settingsSection(key = "gravity-vibes", header = "Gravity Studio · Vibes") {
            VibesPresetStrip(
                isDark = isDark,
                currentTheme = appTheme,
                currentLedPalette = selectedLedPalette,
                currentQuotaStyle = selectedQuotaStyle,
                currentQuotaPlacement = selectedQuotaPlacement,
                currentWorkingStyle = selectedWorkingStyle,
                currentShellStyle = selectedShellStyle,
                currentDrawerStyle = selectedDrawerStyle,
                currentChipStyle = selectedComposerChipStyle,
                currentSendStyle = selectedSendButtonStyle,
                onApply = { preset -> send(HomeSettingsFeature.Action.VibePresetApplied(preset)) },
            )
        }
        settingsSection(key = "mode", header = modeHeader) {
            SettingsSegmentedControl(
                options = AppearanceColorScheme.entries,
                selected = scheme,
                title = { it.title },
                onSelect = { send(HomeSettingsFeature.Action.AppearanceColorSchemeChanged(it)) },
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }
        settingsSection(key = "quota-style", header = "Quota Indicators") {
            val styles = QuotaGaugeStyle.entries
            styles.forEachIndexed { index, option ->
                if (index > 0) SettingsDivider(inset = true)
                SettingsRowFrame(
                    onClick = { send(HomeSettingsFeature.Action.QuotaGaugeStyleChanged(option.id)) },
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(Modifier.width(76.dp), contentAlignment = Alignment.CenterStart) {
                            QuotaGaugeVisual(
                                style = option,
                                label = "5h",
                                progress = 0.78f,
                                tint = OpenCodeTheme.colors.text,
                            )
                        }
                        Text(
                            option.label,
                            style = SettingsText.title,
                            color = OpenCodeTheme.colors.text,
                            modifier = Modifier.weight(1f),
                        )
                        if (option == selectedQuotaStyle) {
                            OpenCodeIcon(
                                SFSymbol.Checkmark,
                                contentDescription = null,
                                size = 18.dp,
                                tint = OpenCodeTheme.colors.selection,
                            )
                        }
                    }
                }
            }
            SettingsDivider(inset = true)
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("Placement", style = SettingsText.title, color = OpenCodeTheme.colors.text)
                SettingsSegmentedControl(
                    options = QuotaPlacement.entries,
                    selected = selectedQuotaPlacement,
                    title = { it.label },
                    onSelect = { send(HomeSettingsFeature.Action.QuotaPlacementChanged(it.id)) },
                )
            }
        }
        settingsSection(key = "led-palette", header = "LED Spectrum") {
            val palettes = GravityLedPalette.entries
            palettes.forEachIndexed { index, option ->
                if (index > 0) SettingsDivider(inset = true)
                SettingsRowFrame(
                    onClick = { send(HomeSettingsFeature.Action.LedPaletteChanged(option.id)) },
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            Modifier.width(64.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            for (i in 0 until 5) {
                                Box(
                                    Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(option.spectrum(i / 4f, isDark)),
                                )
                            }
                        }
                        Text(option.label, style = SettingsText.title, color = OpenCodeTheme.colors.text, modifier = Modifier.weight(1f))
                        if (option == selectedLedPalette) {
                            OpenCodeIcon(SFSymbol.Checkmark, contentDescription = null, size = 18.dp, tint = OpenCodeTheme.colors.selection)
                        }
                    }
                }
            }
        }
        settingsSection(key = "working-style", header = "Working Animation") {
            val styles = WorkingGlyphStyle.entries
            styles.forEachIndexed { index, option ->
                if (index > 0) SettingsDivider(inset = true)
                SettingsRowFrame(
                    onClick = { send(HomeSettingsFeature.Action.WorkingGlyphStyleChanged(option.id)) },
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(Modifier.width(54.dp), contentAlignment = Alignment.CenterStart) {
                            GravityWorkingGlyphVisual(
                                style = option,
                                speed = workingSpeed,
                                animate = true,
                                modifier = if (option == WorkingGlyphStyle.FeatheredWave) {
                                    Modifier.size(20.dp)
                                } else {
                                    Modifier.size(width = 32.dp, height = 22.dp)
                                },
                            )
                        }
                        Text(option.label, style = SettingsText.title, color = OpenCodeTheme.colors.text, modifier = Modifier.weight(1f))
                        if (option == selectedWorkingStyle) {
                            OpenCodeIcon(SFSymbol.Checkmark, contentDescription = null, size = 18.dp, tint = OpenCodeTheme.colors.selection)
                        }
                    }
                }
            }
            SettingsDivider(inset = true)
            SpeedSliderRow(
                label = "Speed",
                value = workingSpeed,
                ledPalette = selectedLedPalette,
                isDark = isDark,
                onValueChange = { send(HomeSettingsFeature.Action.WorkingWaveSpeedChanged(it)) },
            )
        }
        settingsSection(key = "shell-style", header = "Shell Capsule Glyph") {
            val styles = ShellGlyphStyle.entries
            styles.forEachIndexed { index, option ->
                if (index > 0) SettingsDivider(inset = true)
                SettingsRowFrame(
                    onClick = { send(HomeSettingsFeature.Action.ShellGlyphStyleChanged(option.id)) },
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(Modifier.width(54.dp), contentAlignment = Alignment.CenterStart) {
                            GravityShellGlyphVisual(
                                style = option,
                                speed = shellSpeed,
                                active = true,
                                animate = true,
                                modifier = Modifier.size(width = if (option == ShellGlyphStyle.LedDisc) 20.dp else 26.dp, height = 18.dp),
                            )
                        }
                        Text(option.label, style = SettingsText.title, color = OpenCodeTheme.colors.text, modifier = Modifier.weight(1f))
                        if (option == selectedShellStyle) {
                            OpenCodeIcon(SFSymbol.Checkmark, contentDescription = null, size = 18.dp, tint = OpenCodeTheme.colors.selection)
                        }
                    }
                }
            }
            SettingsDivider(inset = true)
            SpeedSliderRow(
                label = "Speed",
                value = shellSpeed,
                ledPalette = selectedLedPalette,
                isDark = isDark,
                onValueChange = { send(HomeSettingsFeature.Action.ShellWaveSpeedChanged(it)) },
            )
        }
        settingsSection(key = "drawer-icon-style", header = "Drawer Icons") {
            val styles = DrawerIconStyle.entries
            styles.forEachIndexed { index, option ->
                if (index > 0) SettingsDivider(inset = true)
                SettingsRowFrame(
                    onClick = { send(HomeSettingsFeature.Action.DrawerIconStyleChanged(option.id)) },
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(Modifier.width(40.dp), contentAlignment = Alignment.CenterStart) {
                            GravityDrawerIconVisual(
                                style = option,
                                initial = "L",
                                seed = "preview",
                                muted = false,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                        Text(option.label, style = SettingsText.title, color = OpenCodeTheme.colors.text, modifier = Modifier.weight(1f))
                        if (option == selectedDrawerStyle) {
                            OpenCodeIcon(SFSymbol.Checkmark, contentDescription = null, size = 18.dp, tint = OpenCodeTheme.colors.selection)
                        }
                    }
                }
            }
        }
        settingsSection(key = "composer-chip-style", header = "Composer Model Chip") {
            val styles = ComposerChipStyle.entries
            styles.forEachIndexed { index, option ->
                if (index > 0) SettingsDivider(inset = true)
                SettingsRowFrame(
                    onClick = { send(HomeSettingsFeature.Action.ComposerChipStyleChanged(option.id)) },
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(option.label, style = SettingsText.title, color = OpenCodeTheme.colors.text)
                            GravityComposerChipPreview(style = option)
                        }
                        if (option == selectedComposerChipStyle) {
                            OpenCodeIcon(SFSymbol.Checkmark, contentDescription = null, size = 18.dp, tint = OpenCodeTheme.colors.selection)
                        }
                    }
                }
            }
            SettingsDivider(inset = true)
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("Level Tint", style = SettingsText.title, color = OpenCodeTheme.colors.text)
                SettingsSegmentedControl(
                    options = ComposerLevelTint.entries,
                    selected = selectedComposerLevelTint,
                    title = { it.label },
                    onSelect = { send(HomeSettingsFeature.Action.ComposerLevelTintChanged(it.id)) },
                )
            }
        }
        settingsSection(key = "send-button-style", header = "Send Button") {
            val styles = SendButtonStyle.entries
            styles.forEachIndexed { index, option ->
                if (index > 0) SettingsDivider(inset = true)
                SettingsRowFrame(
                    onClick = { send(HomeSettingsFeature.Action.SendButtonStyleChanged(option.id)) },
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        SendButtonStylePreview(style = option, ledPalette = selectedLedPalette, isDark = isDark)
                        Text(option.label, style = SettingsText.title, color = OpenCodeTheme.colors.text, modifier = Modifier.weight(1f))
                        if (option == selectedSendButtonStyle) {
                            OpenCodeIcon(SFSymbol.Checkmark, contentDescription = null, size = 18.dp, tint = OpenCodeTheme.colors.selection)
                        }
                    }
                }
            }
        }
        settingsSection(key = "chat-bubble-style", header = "Chat Bubbles") {
            ChatBubbleStyle.entries.forEachIndexed { index, option ->
                if (index > 0) SettingsDivider(inset = true)
                SettingsRowFrame(
                    onClick = { send(HomeSettingsFeature.Action.ChatBubbleStyleChanged(option.id)) },
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        ChatBubbleStyleMiniPreview(style = option, ledPalette = selectedLedPalette, isDark = isDark)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                            Text(option.label, style = SettingsText.title, color = OpenCodeTheme.colors.text)
                            Text(option.subtitle, style = SettingsText.summary, color = OpenCodeTheme.colors.secondaryText)
                        }
                        if (option == selectedChatBubbleStyle) {
                            OpenCodeIcon(SFSymbol.Checkmark, contentDescription = null, size = 18.dp, tint = OpenCodeTheme.colors.selection)
                        }
                    }
                }
            }
        }
        settingsSection(key = "connection-hero-mode", header = "Connection Hero") {
            SettingsSegmentedControl(
                options = ConnectionHeroMode.entries,
                selected = selectedHeroMode,
                title = { it.label },
                onSelect = { send(HomeSettingsFeature.Action.ConnectionHeroModeChanged(it.id)) },
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }
    }
}

@Composable
private fun StudioLivePreviewCard(
    isDark: Boolean,
    ledPalette: GravityLedPalette,
    quotaStyle: QuotaGaugeStyle,
    quotaPlacement: QuotaPlacement,
    chatBubbleStyle: ChatBubbleStyle,
    workingStyle: WorkingGlyphStyle,
    workingSpeed: Float,
    shellStyle: ShellGlyphStyle,
    shellSpeed: Float,
    composerChipStyle: ComposerChipStyle,
    sendButtonStyle: SendButtonStyle,
) {
    val colors = OpenCodeTheme.colors
    val accent = ledPalette.accent(isDark)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(colors.canvas)
            .border(1.dp, colors.border, RoundedCornerShape(16.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                "Session",
                style = OpenCodeTextStyles.caption1.copy(fontWeight = FontWeight.SemiBold),
                color = colors.text,
            )
            if (quotaPlacement == QuotaPlacement.Header) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    QuotaGaugeVisual(style = quotaStyle, label = "5h", progress = 0.84f, tint = colors.text)
                    QuotaGaugeVisual(style = quotaStyle, label = "7d", progress = 0.62f, tint = colors.text)
                }
            } else {
                Text(
                    "Quota · ${quotaPlacement.label}",
                    style = OpenCodeTextStyles.caption2.copy(fontFamily = FontFamily.Monospace),
                    color = colors.secondaryText,
                )
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            ChatBubbleSample(
                text = "Ship Gravity Studio Phase 2",
                style = chatBubbleStyle,
                ledPalette = ledPalette,
                isDark = isDark,
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            GravityWorkingGlyphVisual(
                style = workingStyle,
                speed = workingSpeed,
                animate = true,
                modifier = Modifier.size(width = 28.dp, height = 18.dp),
            )
            Text("Working", style = OpenCodeTextStyles.caption1, color = colors.secondaryText)
            Spacer(Modifier.width(6.dp))
            GravityShellGlyphVisual(
                style = shellStyle,
                speed = shellSpeed,
                active = true,
                animate = true,
                modifier = Modifier.size(width = if (shellStyle == ShellGlyphStyle.LedDisc) 18.dp else 22.dp, height = 16.dp),
            )
            Text("Shell", style = OpenCodeTextStyles.caption1, color = colors.secondaryText)
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(colors.groupedCard)
                .border(1.dp, accent.copy(alpha = 0.25f), RoundedCornerShape(14.dp))
                .padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            GravityComposerChipPreview(style = composerChipStyle)
            SendButtonStylePreview(style = sendButtonStyle, ledPalette = ledPalette, isDark = isDark)
        }
    }
}

@Composable
private fun ChatBubbleSample(
    text: String,
    style: ChatBubbleStyle,
    ledPalette: GravityLedPalette,
    isDark: Boolean,
) {
    val colors = OpenCodeTheme.colors
    val accent = ledPalette.accent(isDark)
    val shape = RoundedCornerShape(topStart = 14.dp, topEnd = 6.dp, bottomEnd = 14.dp, bottomStart = 14.dp)
    when (style) {
        ChatBubbleStyle.Classic -> {
            Box(
                modifier = Modifier
                    .clip(shape)
                    .background(colors.userBubble)
                    .padding(horizontal = 11.dp, vertical = 7.dp),
            ) {
                Text(text, style = OpenCodeTextStyles.caption1, color = colors.text)
            }
        }
        ChatBubbleStyle.OledHairline -> {
            Box(
                modifier = Modifier
                    .clip(shape)
                    .background(colors.userBubble.copy(alpha = 0.25f))
                    .border(1.dp, accent.copy(alpha = 0.52f), shape)
                    .padding(horizontal = 11.dp, vertical = 7.dp),
            ) {
                Text(text, style = OpenCodeTextStyles.caption1, color = colors.text)
            }
        }
        ChatBubbleStyle.TerminalMono -> {
            Row(
                modifier = Modifier
                    .clip(shape)
                    .background(colors.userBubble.copy(alpha = 0.72f))
                    .border(1.dp, colors.border, shape)
                    .padding(start = 8.dp, end = 11.dp, top = 7.dp, bottom = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                Box(
                    modifier = Modifier
                        .width(2.5.dp)
                        .height(14.dp)
                        .clip(CircleShape)
                        .background(accent),
                )
                Text(
                    text,
                    style = OpenCodeTextStyles.caption1.copy(fontFamily = FontFamily.Monospace),
                    color = colors.text,
                )
            }
        }
    }
}

@Composable
private fun ChatBubbleStyleMiniPreview(
    style: ChatBubbleStyle,
    ledPalette: GravityLedPalette,
    isDark: Boolean,
) {
    val colors = OpenCodeTheme.colors
    val accent = ledPalette.accent(isDark)
    val shape = RoundedCornerShape(9.dp)
    Box(
        modifier = Modifier
            .size(width = 44.dp, height = 28.dp)
            .clip(shape)
            .background(
                when (style) {
                    ChatBubbleStyle.Classic -> colors.userBubble
                    ChatBubbleStyle.OledHairline -> colors.userBubble.copy(alpha = 0.25f)
                    ChatBubbleStyle.TerminalMono -> colors.userBubble.copy(alpha = 0.72f)
                },
            )
            .then(
                when (style) {
                    ChatBubbleStyle.Classic -> Modifier
                    ChatBubbleStyle.OledHairline -> Modifier.border(1.dp, accent.copy(alpha = 0.55f), shape)
                    ChatBubbleStyle.TerminalMono -> Modifier.border(1.dp, colors.border, shape)
                },
            )
            .padding(horizontal = 7.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        if (style == ChatBubbleStyle.TerminalMono) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Box(Modifier.width(2.dp).height(12.dp).clip(CircleShape).background(accent))
                Box(Modifier.weight(1f).height(3.dp).clip(CircleShape).background(colors.secondaryText.copy(alpha = 0.65f)))
            }
        } else {
            Box(Modifier.fillMaxWidth().height(3.dp).clip(CircleShape).background(colors.secondaryText.copy(alpha = 0.65f)))
        }
    }
}

@Composable
private fun VibesPresetStrip(
    isDark: Boolean,
    currentTheme: AppTheme,
    currentLedPalette: GravityLedPalette,
    currentQuotaStyle: QuotaGaugeStyle,
    currentQuotaPlacement: QuotaPlacement,
    currentWorkingStyle: WorkingGlyphStyle,
    currentShellStyle: ShellGlyphStyle,
    currentDrawerStyle: DrawerIconStyle,
    currentChipStyle: ComposerChipStyle,
    currentSendStyle: SendButtonStyle,
    onApply: (GravityVibePreset) -> Unit,
) {
    val colors = OpenCodeTheme.colors
    val cardShape = RoundedCornerShape(14.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(
            onClick = { onApply(GravityVibes.randomVibe(excludingTheme = currentTheme, excludingLed = currentLedPalette)) },
            shape = cardShape,
            color = colors.groupedCard.copy(alpha = 0.65f),
            border = androidx.compose.foundation.BorderStroke(1.dp, colors.border),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                OpenCodeIcon(SFSymbol.ArrowTriangle2Circlepath, contentDescription = null, size = 16.dp, tint = currentLedPalette.accent(isDark))
                Text("Shuffle", style = OpenCodeTextStyles.subheadline.copy(fontWeight = FontWeight.SemiBold), color = colors.text)
                Text("Mix vibe", style = OpenCodeTextStyles.caption2, color = colors.secondaryText)
            }
        }
        GravityVibes.all.forEach { preset ->
            val selected = currentTheme == preset.theme &&
                currentLedPalette == preset.ledPalette &&
                currentQuotaStyle == preset.quotaStyle &&
                currentQuotaPlacement == preset.quotaPlacement &&
                currentWorkingStyle == preset.workingStyle &&
                currentShellStyle == preset.shellStyle &&
                currentDrawerStyle == preset.drawerStyle &&
                currentChipStyle == preset.composerChipStyle &&
                currentSendStyle == preset.sendButtonStyle
            Surface(
                onClick = { onApply(preset) },
                shape = cardShape,
                color = if (selected) colors.text.copy(alpha = 0.09f) else colors.canvas,
                border = androidx.compose.foundation.BorderStroke(
                    width = if (selected) 1.5.dp else 1.dp,
                    color = if (selected) preset.ledPalette.accent(isDark) else colors.border,
                ),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                        for (i in 0..2) {
                            Box(Modifier.size(7.dp).clip(CircleShape).background(preset.ledPalette.spectrum(i / 2f, isDark)))
                        }
                    }
                    Text(preset.title, style = OpenCodeTextStyles.subheadline.copy(fontWeight = FontWeight.SemiBold), color = colors.text, maxLines = 1)
                    Text(preset.subtitle, style = OpenCodeTextStyles.caption2, color = colors.secondaryText, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun SendButtonStylePreview(
    style: SendButtonStyle,
    ledPalette: GravityLedPalette,
    isDark: Boolean,
) {
    val colors = OpenCodeTheme.colors
    val shape = if (style == SendButtonStyle.Circle) CircleShape else RoundedCornerShape(10.dp)
    val accent = ledPalette.accent(isDark)
    val bg = when (style) {
        SendButtonStyle.Outline -> Color.Transparent
        SendButtonStyle.Accent -> accent
        else -> colors.sendButtonBackground
    }
    val fg = when (style) {
        SendButtonStyle.Outline -> colors.text
        SendButtonStyle.Accent -> if (accent.luminance() > 0.45f) Color(0xFF111111) else Color.White
        else -> colors.sendButtonForeground
    }
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(shape)
            .background(bg)
            .then(
                if (style == SendButtonStyle.Outline) Modifier.border(1.5.dp, colors.text.copy(alpha = 0.7f), shape) else Modifier,
            ),
        contentAlignment = Alignment.Center,
    ) {
        OpenCodeIcon(SFSymbol.ArrowUp, contentDescription = null, size = 16.dp, tint = fg)
    }
}

private fun snapSpeedForX(x: Float, width: Float, padPx: Float): Float {
    val span = (width - padPx * 2f).coerceAtLeast(1f)
    val u = ((x - padPx) / span).coerceIn(0f, 1f)
    val step = (u * 18f).roundToInt().coerceIn(0, 18)
    return ((4 + step) / 10f).coerceIn(0.4f, 2.2f)
}

@Composable
private fun SpeedSliderRow(
    label: String,
    value: Float,
    ledPalette: GravityLedPalette,
    isDark: Boolean,
    onValueChange: (Float) -> Unit,
) {
    val colors = OpenCodeTheme.colors
    val badgeText = remember(value) { String.format(Locale.US, "%.1fx", value) }
    val clamped = value.coerceIn(0.4f, 2.2f)
    val activeIndex = ((clamped - 0.4f) * 10f).roundToInt().coerceIn(0, 18)
    val currentOnValueChange by rememberUpdatedState(onValueChange)
    SettingsRowFrame {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(label, style = SettingsText.title, color = colors.text)
            Canvas(
                modifier = Modifier
                    .weight(1f)
                    .height(36.dp)
                    .pointerInput(Unit) {
                        val padPx = 8.dp.toPx()
                        detectTapGestures { offset ->
                            currentOnValueChange(snapSpeedForX(offset.x, size.width.toFloat(), padPx))
                        }
                    }
                    .pointerInput(Unit) {
                        val padPx = 8.dp.toPx()
                        detectHorizontalDragGestures(
                            onDragStart = { offset ->
                                currentOnValueChange(snapSpeedForX(offset.x, size.width.toFloat(), padPx))
                            },
                            onHorizontalDrag = { change, _ ->
                                change.consume()
                                currentOnValueChange(snapSpeedForX(change.position.x, size.width.toFloat(), padPx))
                            },
                        )
                    },
            ) {
                val padPx = 8.dp.toPx()
                val span = (size.width - padPx * 2f).coerceAtLeast(1f)
                val cy = size.height / 2f
                val totalSteps = 18
                drawLine(
                    color = colors.text.copy(alpha = 0.08f),
                    start = Offset(padPx, cy),
                    end = Offset(size.width - padPx, cy),
                    strokeWidth = 0.8.dp.toPx(),
                )
                for (i in 0..totalSteps) {
                    val u = i / totalSteps.toFloat()
                    val cx = padPx + u * span
                    val center = Offset(cx, cy)
                    if (i <= activeIndex) {
                        val ledColor = ledPalette.spectrum(u, isDark)
                        if (i == activeIndex) {
                            drawCircle(
                                color = ledColor.copy(alpha = 0.26f),
                                radius = 8.dp.toPx(),
                                center = center,
                            )
                            drawCircle(
                                color = ledColor,
                                radius = 4.6.dp.toPx(),
                                center = center,
                            )
                            drawCircle(
                                color = Color.White.copy(alpha = 0.92f),
                                radius = 1.9.dp.toPx(),
                                center = center,
                            )
                        } else {
                            drawCircle(
                                color = ledColor.copy(alpha = 0.22f),
                                radius = 4.5.dp.toPx(),
                                center = center,
                            )
                            drawCircle(
                                color = ledColor,
                                radius = 2.4.dp.toPx(),
                                center = center,
                            )
                        }
                    } else {
                        drawCircle(
                            color = colors.text.copy(alpha = 0.18f),
                            radius = 2.dp.toPx(),
                            center = center,
                        )
                    }
                }
            }
            Text(
                text = badgeText,
                style = OpenCodeTextStyles.footnote.copy(
                    fontFamily = FontFamily.Monospace,
                    fontFeatureSettings = "tnum",
                ),
                color = colors.secondaryText,
                modifier = Modifier.widthIn(min = 34.dp),
            )
        }
    }
}

/**
 * Settings → Appearance → Themes: the top is a session preview
 * edge to edge in the theme's own canvas, pinned, and the curated theme list scrolls independently
 * beneath it, dissolving across a soft edge.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ThemesSettingsView(store: SettingsStore) {
    val appTheme by remember { shared(ThemeSharedKeys.appTheme).flow }.collectAsState()
    val scheme by remember { shared(ThemeSharedKeys.appearanceColorScheme).flow }.collectAsState()
    val quotaStyleId by remember { shared(SharedKeys.quotaGaugeStyle).flow }.collectAsState()
    val selectedQuotaStyle = remember(quotaStyleId) { QuotaGaugeStyle.fromId(quotaStyleId) }
    val workingStyleId by remember { shared(SharedKeys.workingGlyphStyle).flow }.collectAsState()
    val selectedWorkingStyle = remember(workingStyleId) { WorkingGlyphStyle.fromId(workingStyleId) }
    val workingSpeed by remember { shared(SharedKeys.workingWaveSpeed).flow }.collectAsState()
    val shellStyleId by remember { shared(SharedKeys.shellGlyphStyle).flow }.collectAsState()
    val selectedShellStyle = remember(shellStyleId) { ShellGlyphStyle.fromId(shellStyleId) }
    val shellSpeed by remember { shared(SharedKeys.shellWaveSpeed).flow }.collectAsState()
    val drawerStyleId by remember { shared(SharedKeys.drawerIconStyle).flow }.collectAsState()
    val selectedDrawerStyle = remember(drawerStyleId) { DrawerIconStyle.fromId(drawerStyleId) }
    val isDark = scheme.resolveIsDark(isSystemInDarkTheme())
    val reduceMotion = rememberReduceMotion()
    val colors = OpenCodeTheme.colors
    val canvas = rememberThemeDefinition(appTheme).variant(isDark).canvas.color
    val density = LocalDensity.current
    /** The pinned preview header's height (px), content plus its 14 pt bottom inset. */
    var headerHeight by remember { mutableIntStateOf(0) }

    Scaffold(
        containerColor = colors.groupedCanvas,
        topBar = {
            OpenCodeTopBar(
                title = { Text(stringResource(R.string.settings_themes_title), modifier = Modifier.semantics { heading() }) },
                navigation = { OpenCodeTopBarBackButton(onClick = { store.send(SettingsFeature.Action.BackTapped) }) },
                centerTitle = true,
                containerColor = canvas,
            )
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(top = padding.calculateTopPadding())) {
            val themesList = rememberLazyListState()
            LazyColumn(
                state = themesList,
                overscrollEffect = rememberOverscrollIfContentScrolls(themesList),
                contentPadding = PaddingValues(
                    top = with(density) { headerHeight.toDp() } + AppearanceTunables.softEdgeHeight + 4.dp,
                    bottom = padding.calculateBottomPadding() + 24.dp,
                ),
                modifier = Modifier.fillMaxSize(),
            ) {
                settingsSection(key = "themes") {
                    AppTheme.entries.forEachIndexed { index, theme ->
                        if (index > 0) SettingsDivider(inset = true)
                        ThemeOptionRow(
                            theme = theme,
                            definition = rememberThemeDefinition(theme),
                            isDark = isDark,
                            isSelected = appTheme == theme,
                            onClick = { store.send(SettingsFeature.Action.Settings(HomeSettingsFeature.Action.AppThemeChanged(theme))) },
                        )
                    }
                }
            }
            if (headerHeight > 0) {
                ThemesSoftEdgeBackdrop(
                    header = headerHeight,
                    topBackground = canvas,
                    bottomBackground = colors.groupedCanvas,
                    opaque = colors.highContrast,
                )
            }
            Box(
                Modifier
                    .fillMaxWidth()
                    // No pull-up under the bar: it's opaque, so that would cut the bubble's top.
                    .padding(bottom = SoftEdgeBottomInset)
                    .onSizeChanged { headerHeight = it.height },
            ) {
                // A theme or light/dark change swaps the preview.
                Crossfade(
                    appTheme to isDark,
                    animationSpec = MotionRole.Swap.animation(reduceMotion = reduceMotion),
                    label = "theme-preview",
                ) { (theme, dark) ->
                    AppearanceTranscriptPreview(theme, dark)
                }
            }
        }
    }
}

/** The soft scroll edge under the pinned preview, at its defaults. */
internal object AppearanceTunables {
    /** Soft edge feather (pt). */
    val softEdgeHeight = 22.dp
    /** Not drawn on Android: the list fades under the gradient alone. */
    val softEdgeBlur = 12.dp
}

private val SoftEdgeBottomInset = 14.dp

/**
 * Soft scroll-edge backdrop behind the pinned split preview: full [topBackground] through
 * `fadeOrigin`, then a smoothstep gradient easing to transparent over the feather below the
 * preview, so scrolling theme rows dissolve before they reach it. Android doesn't blur scrolling
 * content (a plain fading edge, as Android lists use). Under high contrast it is opaque.
 */
@Composable
private fun ThemesSoftEdgeBackdrop(
    header: Int,
    topBackground: Color,
    bottomBackground: Color,
    opaque: Boolean,
) {
    val density = LocalDensity.current
    val bottomInset = with(density) { SoftEdgeBottomInset.toPx() }
    val feather = with(density) { AppearanceTunables.softEdgeHeight.toPx() }
    val headerPx = max(header.toFloat(), 1f)
    val fadeOrigin = max(headerPx - bottomInset, 1f)
    val span = if (opaque) 0f else max(feather, 1f)
    val blurBand = bottomInset + span
    val total = fadeOrigin + blurBand
    val splitStop = (fadeOrigin / total).coerceIn(0f, 1f)

    if (opaque) {
        Box(Modifier.fillMaxWidth().height(with(density) { headerPx.toDp() }).background(topBackground).clearAndSetSemantics { })
        return
    }
    // The feather: the preview's canvas, then the grouped canvas easing to transparent.
    val stops = remember(topBackground, bottomBackground, splitStop) {
        buildList {
            add(0f to topBackground)
            add(splitStop to topBackground)
            val rest = max(1 - splitStop, 0.001f)
            for (step in 1..8) {
                val t = step / 8f
                val ease = 1 - t * t * (3 - 2 * t)
                add(splitStop + rest * t to bottomBackground.copy(alpha = bottomBackground.alpha * ease))
            }
        }.toTypedArray()
    }
    Box(
        Modifier
            .fillMaxWidth()
            .height(with(density) { total.toDp() })
            .clearAndSetSemantics { }
            .background(Brush.verticalGradient(*stops)),
    )
}

@Composable
private fun ThemeOptionRow(
    theme: AppTheme,
    definition: ThemeDefinition,
    isDark: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit,
) {
    // The clickable row merges its title: the theme's name once, then selected.
    SettingsRowFrame(
        Modifier.semantics { selected = isSelected },
        onClick = onClick,
        role = Role.RadioButton,
    ) {
        ThemeSwatchTile(definition, isDark, ThemeSwatchTile.Size.Regular, cardBackground = OpenCodeTheme.colors.groupedCard)
        Text(
            theme.title,
            style = SettingsText.title.copy(fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal),
            color = OpenCodeTheme.colors.text,
            maxLines = if (isAccessibilitySize()) Int.MAX_VALUE else 1,
            modifier = Modifier.weight(1f),
        )
        Box(contentAlignment = Alignment.Center) {
            MotionPresence(isOpen = !isSelected) {
                Box(
                    Modifier
                        .size(20.dp)
                        .border(1.5.dp, OpenCodeTheme.colors.tertiaryText.copy(alpha = 0.65f), CircleShape),
                )
            }
            MotionPresence(isOpen = isSelected) {
                OpenCodeIcon(SFSymbol.CheckmarkCircleFill, contentDescription = null, size = 22.dp, tint = OpenCodeTheme.colors.selection)
            }
        }
    }
}

/** The three overlapping palette dots (canvas, accent, syntax) with card knockout rings. */
object ThemeSwatchTile {
    enum class Size(val dotSize: Dp, val step: Dp, val frameHeight: Dp) {
        Regular(13.dp, 8.5.dp, 29.dp),
        Compact(10.5.dp, 7.dp, 24.dp),
    }
}

@Composable
fun ThemeSwatchTile(
    definition: ThemeDefinition,
    isDark: Boolean,
    size: ThemeSwatchTile.Size = ThemeSwatchTile.Size.Regular,
    cardBackground: Color = Color.Transparent,
) {
    val variant = definition.variant(isDark)
    val knockout = if (cardBackground == Color.Transparent) variant.swatchCanvas.color else cardBackground
    val dots = listOf(
        Triple(variant.swatchCanvas.color, variant.swatchRing.color.copy(alpha = 0.95f), 1.dp),
        Triple(variant.swatchAccent.color, variant.swatchRing.color.copy(alpha = 0.35f), 0.5.dp),
        Triple(variant.syntaxKeyword.color, variant.swatchRing.color.copy(alpha = 0.35f), 0.5.dp),
    )
    Box(
        Modifier.width(size.dotSize + size.step * 2).height(size.frameHeight).clearAndSetSemantics {},
        contentAlignment = Alignment.CenterStart,
    ) {
        dots.forEachIndexed { index, (fill, ring, ringWidth) ->
            Box(
                Modifier
                    .offset(x = size.step * index - 1.5.dp)
                    .zIndex(index.toFloat())
                    .size(size.dotSize + 3.dp)
                    .clip(CircleShape)
                    .background(knockout),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier
                        .size(size.dotSize)
                        .clip(CircleShape)
                        .background(fill)
                        .border(ringWidth, ring, CircleShape),
                )
            }
        }
    }
}

/**
 * The real transcript rows for the Themes stage, provided by a module that sees
 * `:feature:transcript` (Home provides it where it hosts Settings). Without one,
 * [ImitationTranscriptPreview] draws the same slice from the theme's palette.
 */
val LocalAppearanceTranscriptPreview = staticCompositionLocalOf<(@Composable () -> Unit)?> { null }

/** The Themes stage. */
@Composable
private fun AppearanceTranscriptPreview(theme: AppTheme, isDark: Boolean) {
    val rows = LocalAppearanceTranscriptPreview.current
    val density = LocalDensity.current
    val previewDescription = stringResource(R.string.settings_themes_preview_description)
    Box(
        Modifier
            .fillMaxWidth()
            .clearAndSetSemantics {
                contentDescription = previewDescription
                stateDescription = theme.title
            }
            // The preview takes no touches.
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
                }
            },
    ) {
        OpenCodeTheme(theme = theme, appearance = if (isDark) AppearanceColorScheme.Dark else AppearanceColorScheme.Light) {
            CompositionLocalProvider(LocalDensity provides Density(density.density, min(density.fontScale, PreviewMaxFontScale))) {
                if (rows != null) rows() else ImitationTranscriptPreview(theme, isDark)
            }
        }
    }
}

/** XLarge body (19 sp) over Large (17 sp). */
private const val PreviewMaxFontScale = 19f / 17f

/** The palette-drawn stand-in for [LocalAppearanceTranscriptPreview] when no host provides rows. */
@Composable
private fun ImitationTranscriptPreview(theme: AppTheme, isDark: Boolean) {
    val v = rememberThemeDefinition(theme).variant(isDark)
    val mono = OpenCodeFonts.monospace
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .padding(top = 8.dp),
    ) {
        Box(Modifier.fillMaxWidth().padding(start = 48.dp), contentAlignment = Alignment.CenterEnd) {
            Surface(
                color = v.userBubble.color,
                shape = RoundedCornerShape(OpenCodeRadius.card),
            ) {
                Text(
                    stringResource(R.string.settings_themes_preview_user_message),
                    style = SettingsText.title,
                    color = v.text.color,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        val fileName = "GravitySession.kt"
        val reply = stringResource(R.string.settings_themes_preview_reply, fileName)
        val fileNameStart = reply.indexOf(fileName)
        Text(
            buildAnnotatedString {
                if (fileNameStart < 0) {
                    append(reply)
                } else {
                    append(reply.substring(0, fileNameStart))
                    withStyle(SpanStyle(fontFamily = mono, background = v.surfaceStrong.color, fontSize = 15.sp)) {
                        append(fileName)
                    }
                    append(reply.substring(fileNameStart + fileName.length))
                }
            },
            style = SettingsText.title,
            color = v.bodyText.color,
        )
        Spacer(Modifier.height(10.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(OpenCodeRadius.sm))
                .background(v.codeBand.color)
                .horizontalScroll(rememberScrollState())
                .padding(12.dp),
        ) {
            Text(
                buildAnnotatedString {
                    withStyle(SpanStyle(color = v.syntaxKeyword.color)) { append("data class ") }
                    withStyle(SpanStyle(color = v.syntaxType.color)) { append("GravitySession") }
                    append("(\n  ")
                    withStyle(SpanStyle(color = v.syntaxKeyword.color)) { append("val ") }
                    append("host: ")
                    withStyle(SpanStyle(color = v.syntaxType.color)) { append("String") }
                    append(",\n  ")
                    withStyle(SpanStyle(color = v.syntaxKeyword.color)) { append("val ") }
                    append("pingMs: ")
                    withStyle(SpanStyle(color = v.syntaxType.color)) { append("Int") }
                    append(",\n  ")
                    withStyle(SpanStyle(color = v.syntaxKeyword.color)) { append("val ") }
                    append("status = ")
                    withStyle(SpanStyle(color = v.syntaxString.color)) {
                        append("\"Connected via Tailscale · Gravity Dot Engine\"")
                    }
                    append("\n)")
                },
                style = SettingsText.summary.copy(fontFamily = mono),
                color = v.text.color,
                softWrap = false,
            )
        }
    }
}
