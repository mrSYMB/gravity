package ai.opencode.feature.composer.modelpicker

import ai.opencode.core.motion.Motion
import ai.opencode.core.motion.MotionRollDirection
import ai.opencode.core.motion.MotionTransition
import ai.opencode.core.motion.rememberReduceMotion
import ai.opencode.core.sharing.SharedKeys
import ai.opencode.core.sharing.shared
import ai.opencode.core.ui.ComposerChipStyle
import ai.opencode.core.ui.ComposerLevelTint
import ai.opencode.core.ui.GravityLedEffortStrip
import ai.opencode.core.ui.GravityLedPalette
import ai.opencode.core.ui.GravityLevelWordText
import ai.opencode.core.ui.GravityMicroDotText
import ai.opencode.core.ui.OpenCodeIcon
import ai.opencode.core.ui.OpenCodeTextStyles
import ai.opencode.core.ui.OpenCodeTheme
import ai.opencode.core.ui.SFSymbol
import ai.opencode.core.ui.effortStatusDotColor
import ai.opencode.core.ui.excludedFromDrawerPan
import ai.opencode.core.ui.openCodeTapTarget
import ai.opencode.feature.composer.R
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

/**
 * One Picker's composer chip, the provider's mark, the short model name and the level word dimmed
 * ([OnePickerTunables.LEVEL_ALPHA]). A tap opens One Picker. The name rolls (a few dp of travel, a
 * slight scale and blur) only when [ModelKey] changes, so a level change rolls the word alone, and
 * the chip's width eases with them; neither animates while the picker is shown. Its root-dp frame
 * goes to [OnePickerController.chipFrame].
 *
 * TalkBack: one "Choose model" button whose value is the name and level; on an adjustable model it
 * is also a slider whose steps send [ModelPickerEvent.ModelRowLevelChanged]. Material 3 Expressive:
 * no button chrome of its own, as the composer's other chips.
 *
 * [targetDrop]: how far its target sits below its ink (the composer's `pickerTargetDrop`).
 * [besideAgent]: the chip shares the row with the agent chip and leaves its effort level off.
 */
@Composable
fun OnePickerChip(
    state: ModelPickerState,
    controller: OnePickerController,
    onEvent: (ModelPickerEvent) -> Unit,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
    isEnabled: Boolean = true,
    targetDrop: Dp = 0.dp,
    besideAgent: Boolean = false,
) {
    val reduceMotion = rememberReduceMotion()
    val density = LocalDensity.current
    val chooseModelDescription = stringResource(R.string.composer_model_choose_description)
    val key = OnePickerChip.ModelKey(state)
    val scale = state.currentLevelScale
    val levelLabel = state.currentChipLevelLabel
    val animates = !controller.isShown
    val model = state.currentModelInfo
    val level = state.currentLevel
    val value = listOfNotNull(key.shortName, levelLabel).joinToString(", ")
    val chipStyleId by remember { shared(SharedKeys.composerChipStyle).flow }.collectAsState()
    val chipStyle = remember(chipStyleId) { ComposerChipStyle.fromId(chipStyleId) }
    val ledCount = if (scale != null) {
        val count = scale.count.coerceAtLeast(1)
        val idx = scale.index(level).coerceIn(0, count - 1)
        (((idx + 1).toFloat() / count) * 4f).roundToInt().coerceIn(1, 4)
    } else {
        2
    }
    val colors = OpenCodeTheme.colors
    val ledPaletteId by remember { shared(SharedKeys.ledPalette).flow }.collectAsState()
    val ledPalette = remember(ledPaletteId) { GravityLedPalette.fromId(ledPaletteId) }
    val levelTintId by remember { shared(SharedKeys.composerLevelTint).flow }.collectAsState()
    val levelTint = remember(levelTintId) { ComposerLevelTint.fromId(levelTintId) }
    val pillShape = RoundedCornerShape(999.dp)

    val baseChipModifier = modifier
        .excludedFromDrawerPan()
        .onGloballyPositioned { coordinates ->
            val bounds = coordinates.boundsInRoot()
            if (bounds.width > 0f) {
                controller.chipFrame = Rect(
                    bounds.left / density.density,
                    bounds.top / density.density,
                    bounds.right / density.density,
                    bounds.bottom / density.density,
                )
            }
        }
        // The target sits [targetDrop] below the ink: the chip's touch and TalkBack bounds move
        // down and its ink moves back up.
        .offset(y = targetDrop)
        .clickable(enabled = isEnabled, role = Role.Button) { onOpen() }
        .openCodeTapTarget()
        .heightIn(min = 48.dp)
        .animateContentSize(if (animates) Motion.layout.animation(reduceMotion = reduceMotion) else snap())
        .clearAndSetSemantics {
            contentDescription = chooseModelDescription
            stateDescription = value
            role = Role.Button
            onClick { if (isEnabled) onOpen(); isEnabled }
            if (scale != null && model != null) {
                val index = scale.index(level)
                progressBarRangeInfo = ProgressBarRangeInfo(index.toFloat(), 0f..(scale.count - 1).toFloat(), steps = (scale.count - 2).coerceAtLeast(0))
                setProgress { target ->
                    val delta = target.roundToInt() - index
                    if (delta == 0) return@setProgress false
                    onEvent(ModelPickerEvent.ModelRowLevelChanged(model, scale.stepped(level, if (delta > 0) 1 else -1)))
                    true
                }
            }
        }
        .testTag("composer-model")
        .offset(y = -targetDrop)

    if (chipStyle.isStacked) {
        Column(
            modifier = baseChipModifier.padding(vertical = 2.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            OnePickerChipRoll(key, animates, reduceMotion, label = "onePickerName") { rolled ->
                Text(
                    rolled.shortName,
                    style = ChipTextStyle.copy(fontSize = 15.5.sp, lineHeight = 18.sp),
                    color = colors.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (scale != null && !besideAgent && OnePickerTunables.CHIP_SHOWS_LEVEL_WORD && levelLabel != null) {
                OnePickerChipRoll(levelLabel, animates, reduceMotion, label = "onePickerLevel") { word ->
                    when (chipStyle) {
                        ComposerChipStyle.TwoLineAccent -> GravityLevelWordText(
                            word = word,
                            tint = levelTint,
                            palette = ledPalette,
                            litCount = ledCount,
                            style = OpenCodeTextStyles.caption1.copy(
                                fontSize = 11.5.sp,
                                lineHeight = 13.sp,
                                fontWeight = FontWeight.Medium,
                                platformStyle = PlatformTextStyle(includeFontPadding = false),
                            ),
                        )
                        ComposerChipStyle.TwoLineLedBar -> Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            GravityLedEffortStrip(litCount = ledCount, isBar = true)
                            GravityLevelWordText(
                                word = word,
                                tint = levelTint,
                                palette = ledPalette,
                                litCount = ledCount,
                                style = OpenCodeTextStyles.caption1.copy(
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.5.sp,
                                    lineHeight = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                                ),
                            )
                        }
                        ComposerChipStyle.TwoLineMicroDot -> GravityMicroDotText(
                            text = word,
                            tint = levelTint,
                            palette = ledPalette,
                            litCount = ledCount,
                            dotStep = 1.2.dp,
                            dotRadius = 0.45.dp,
                        )
                        else -> Unit
                    }
                }
            }
        }
        return
    }

    val capsuleModifier = if (chipStyle == ComposerChipStyle.UnifiedCapsule) {
        baseChipModifier
            .padding(vertical = 6.dp)
            .clip(pillShape)
            .background(colors.text.copy(alpha = 0.055f))
            .border(1.dp, colors.text.copy(alpha = 0.12f), pillShape)
            .padding(horizontal = 11.dp, vertical = 5.dp)
    } else {
        baseChipModifier
    }

    Row(
        capsuleModifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Only the name gives way when the chip runs out of room: weighted, it's measured after
        // them and ellipsizes into what's left.
        OnePickerChipRoll(key, animates, reduceMotion, label = "onePickerName", modifier = Modifier.weight(1f, fill = false)) { rolled ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                if (OnePickerTunables.CHIP_SHOWS_LOGO && (state.currentModel != null || model != null)) {
                    OnePickerProviderMark(
                        providerID = state.currentModel?.providerID ?: "opencode",
                        canonical = model?.canonicalProviderID,
                        size = 15.dp,
                        tint = colors.secondaryText,
                    )
                }
                Text(
                    rolled.shortName,
                    style = ChipTextStyle,
                    color = colors.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
            }
        }
        if (scale != null && !besideAgent) {
            if (OnePickerTunables.CHIP_SHOWS_ARC) {
                AnimatedLevelArc(scale, level, size = 14.5.dp, color = colors.text.copy(alpha = 0.78f))
            }
            if (OnePickerTunables.CHIP_SHOWS_LEVEL_WORD && levelLabel != null) {
                // Keep natural width so the model name gets every spare dp before ellipsizing.
                OnePickerChipRoll(levelLabel, animates, reduceMotion, label = "onePickerLevel") { word ->
                    when (chipStyle) {
                        ComposerChipStyle.CleanAccent -> Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("·", style = ChipTextStyle, color = colors.tertiaryText)
                            GravityLevelWordText(
                                word = word,
                                tint = levelTint,
                                palette = ledPalette,
                                litCount = ledCount,
                                style = OpenCodeTextStyles.caption1.copy(
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 12.sp,
                                    lineHeight = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                                ),
                            )
                        }
                        ComposerChipStyle.MonoPill -> Box(
                            Modifier
                                .clip(pillShape)
                                .background(colors.text.copy(alpha = 0.08f))
                                .border(1.dp, colors.text.copy(alpha = 0.14f), pillShape)
                                .padding(horizontal = 8.dp, vertical = 3.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            GravityLevelWordText(
                                word = word,
                                tint = levelTint,
                                palette = ledPalette,
                                litCount = ledCount,
                                style = ChipTextStyle.copy(
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 12.sp,
                                    lineHeight = 14.sp,
                                    fontWeight = FontWeight.Medium,
                                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                                ),
                            )
                        }
                        ComposerChipStyle.UnifiedCapsule -> Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(Modifier.width(1.dp).height(13.dp).background(colors.text.copy(alpha = 0.16f)))
                            GravityLevelWordText(
                                word = word,
                                tint = levelTint,
                                palette = ledPalette,
                                litCount = ledCount,
                                style = OpenCodeTextStyles.caption2.copy(
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 12.sp,
                                    lineHeight = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                                ),
                            )
                        }
                        ComposerChipStyle.LedDots -> Row(
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            GravityLedEffortStrip(litCount = ledCount, isBar = false)
                            GravityLevelWordText(
                                word = word,
                                tint = levelTint,
                                palette = ledPalette,
                                litCount = ledCount,
                                style = OpenCodeTextStyles.caption2.copy(
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 12.sp,
                                    lineHeight = 14.sp,
                                    fontWeight = FontWeight.Medium,
                                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                                ),
                            )
                        }
                        ComposerChipStyle.LedBars -> Row(
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            GravityLedEffortStrip(litCount = ledCount, isBar = true)
                            GravityLevelWordText(
                                word = word,
                                tint = levelTint,
                                palette = ledPalette,
                                litCount = ledCount,
                                style = OpenCodeTextStyles.caption2.copy(
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 12.sp,
                                    lineHeight = 14.sp,
                                    fontWeight = FontWeight.Medium,
                                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                                ),
                            )
                        }
                        ComposerChipStyle.StatusDotPill -> Row(
                            Modifier
                                .clip(pillShape)
                                .background(colors.text.copy(alpha = 0.06f))
                                .border(1.dp, colors.text.copy(alpha = 0.12f), pillShape)
                                .padding(horizontal = 8.dp, vertical = 3.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(Modifier.size(5.5.dp).clip(CircleShape).background(effortStatusDotColor(ledCount, colors.isDark, ledPalette)))
                            GravityLevelWordText(
                                word = word,
                                tint = levelTint,
                                palette = ledPalette,
                                litCount = ledCount,
                                style = OpenCodeTextStyles.caption2.copy(
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 12.sp,
                                    lineHeight = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                                ),
                            )
                        }
                        ComposerChipStyle.MicroDot -> Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("·", style = ChipTextStyle, color = colors.tertiaryText)
                            GravityMicroDotText(
                                text = word,
                                tint = levelTint,
                                palette = ledPalette,
                                litCount = ledCount,
                                dotStep = 1.25.dp,
                                dotRadius = 0.48.dp,
                            )
                        }
                        ComposerChipStyle.MicroDotPill -> Box(
                            Modifier
                                .clip(pillShape)
                                .background(colors.text.copy(alpha = 0.055f))
                                .border(1.dp, colors.text.copy(alpha = 0.12f), pillShape)
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            GravityMicroDotText(
                                text = word,
                                tint = levelTint,
                                palette = ledPalette,
                                litCount = ledCount,
                                dotStep = 1.15.dp,
                                dotRadius = 0.44.dp,
                            )
                        }
                        else -> Unit
                    }
                }
            }
        }
        if (OnePickerTunables.CHIP_SHOWS_CHEVRON) {
            OpenCodeIcon(SFSymbol.ChevronDown, null, size = 11.dp, tint = colors.secondaryText)
        }
    }
}

/** Names [OnePickerChip]'s identity: what changes it rolls the name. */
object OnePickerChip {
    /**
     * The chip rolls its name only when the model, its label or its mark changes, never for a level
     * change or the catalogue arriving with the same label.
     */
    data class ModelKey(val id: String, val shortName: String, val icon: String) {
        constructor(state: ModelPickerState) : this(
            id = state.currentModel?.let { "${it.providerID}/${it.id}" } ?: "none",
            shortName = state.currentModelShortName,
            icon = (state.currentModel?.providerID ?: "opencode").let { providerID ->
                OnePickerProviderMark.resolvedAssetName(providerID, state.currentModelInfo?.canonicalProviderID)
                    ?: "fallback:${OnePickerProviderMark.fallbackInitial(providerID)}"
            },
        )
    }
}

private val ChipTextStyle: TextStyle get() = OpenCodeTextStyles.callout.copy(fontSize = 15.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium)

/**
 * The incoming label rolls up from below on the frame the outgoing one rolls away
 * (`motionRoll`), its width following on `layout`; under Reduce Motion, a cross-fade. Not
 * animated ([animates] false: the picker is open) the value is swapped at once.
 */
@Composable
internal fun <T> OnePickerChipRoll(
    target: T,
    animates: Boolean,
    reduceMotion: Boolean,
    label: String,
    modifier: Modifier = Modifier,
    content: @Composable (T) -> Unit,
) {
    val density = LocalDensity.current
    AnimatedContent(
        targetState = target,
        modifier = modifier,
        transitionSpec = {
            if (!animates) {
                (fadeIn(snap()) togetherWith fadeOut(snap())).using(SizeTransform(clip = false) { _, _ -> snap() })
            } else {
                val size = SizeTransform(clip = false) { _, _ -> Motion.layout.animation(reduceMotion = reduceMotion) }
                MotionTransition.roll(MotionRollDirection.Up, reduceMotion, density).content.using(size)
            }
        },
        contentAlignment = Alignment.CenterStart,
        label = label,
    ) { value ->
        content(value)
    }
}
