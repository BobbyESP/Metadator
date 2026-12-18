/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.lyrics.sync

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Done
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.bobbyesp.metadator.core.designsystem.blur.BlurDefaults
import com.bobbyesp.metadator.core.designsystem.blur.BlurSource
import com.bobbyesp.metadator.core.designsystem.blur.blurHalo
import com.bobbyesp.metadator.core.designsystem.component.surface.MetadatorBottomSheet
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.core.domain.lyrics.editor.LyricsSync
import com.bobbyesp.metadator.core.ui.R as CoreUiR
import com.bobbyesp.metadator.feature.lyrics.R
import com.bobbyesp.metadator.feature.lyrics.components.PlaybackTimeText
import com.bobbyesp.metadator.feature.lyrics.components.PreviewPlaybackClock
import com.bobbyesp.metadator.feature.lyrics.components.ProgressLine
import com.bobbyesp.metadator.feature.lyrics.components.SyncPlayerExtras
import com.bobbyesp.metadator.feature.lyrics.components.TabularNumbers
import com.bobbyesp.metadator.feature.lyrics.components.TransportControls
import com.bobbyesp.metadator.feature.lyrics.components.formatCentiseconds
import com.bobbyesp.metadator.feature.lyrics.state.LyricsEditorIntent
import com.bobbyesp.metadator.feature.lyrics.state.LyricsEditorIntent.Preview
import com.bobbyesp.metadator.feature.lyrics.state.PreviewTransport
import com.bobbyesp.metadator.feature.lyrics.state.SyncUiState
import com.bobbyesp.metadator.lyrics.api.LyricLineEntry
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

@Immutable
internal class SyncDeckActions(
    val onTouchDown: () -> Unit,
    val onTouchUp: (heldMs: Long) -> Unit,
    val onStepBack: () -> Unit,
    val onSetEnd: () -> Unit,
    val onNudge: (deltaMs: Long) -> Unit,
    val onClearTiming: () -> Unit,
)

/**
 * Unified compact sync deck for phone and narrow layouts, keeping transport, fine nudge controls,
 * and the tap-and-hold pad in one surface so the lyrics stage gets maximum vertical space.
 */
@Composable
internal fun SyncDeck(
    playback: PreviewTransport,
    clock: PreviewPlaybackClock,
    sync: SyncUiState,
    primaryLabel: String,
    targetPreview: String,
    hasTarget: Boolean,
    canSetEnd: Boolean,
    canNudge: Boolean,
    canStepBack: Boolean,
    blurSource: BlurSource?,
    actions: SyncDeckActions,
    onIntent: (LyricsEditorIntent) -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val pausedAtStart by
        remember(playback.isPlaying, clock) {
            derivedStateOf { !playback.isPlaying && clock.positionMs == 0L }
        }
    val shape = MaterialTheme.shapes.extraLarge
    val floating = blurSource != null
    Surface(
        modifier =
            modifier
                .fillMaxWidth()
                .then(if (blurSource != null) Modifier.blurHalo(blurSource, shape) else Modifier),
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shadowElevation = if (floating && !BlurDefaults.isHaloAvailable) FallbackShadow else 0.dp,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            DeckTransportRow(
                playback = playback,
                clock = clock,
                sync = sync,
                onPlayPause = { onIntent(Preview.PlayPause) },
                onOpenSettings = onOpenSettings,
            )
            ProgressLine(
                durationMs = playback.durationMs,
                clock = clock,
                loopRange = playback.loopRange,
            )
            NudgeStrip(
                enabled = canNudge,
                onNudge = actions.onNudge,
                onClearTiming = actions.onClearTiming,
                modifier = Modifier.padding(horizontal = Spacing.small),
            )
            SyncPadRow(
                primaryLabel = primaryLabel,
                targetPreview = targetPreview,
                enabled = hasTarget,
                pausedAtStart = pausedAtStart,
                stepBackEnabled = canStepBack,
                setEndEnabled = canSetEnd,
                actions = actions,
                modifier =
                    Modifier.padding(
                        start = Spacing.small,
                        end = Spacing.small,
                        bottom = Spacing.small,
                    ),
            )
        }
    }
}

@Composable
private fun DeckTransportRow(
    playback: PreviewTransport,
    clock: PreviewPlaybackClock,
    sync: SyncUiState,
    onPlayPause: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val hasCustomSettings = playback.speed != 1f || sync.loopActiveLine
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .padding(horizontal = Spacing.small, vertical = Spacing.extraSmall),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.small),
    ) {
        FilledIconButton(
            onClick = onPlayPause,
            shapes = IconButtonDefaults.shapes(),
            modifier = Modifier.size(44.dp),
        ) {
            Icon(
                if (playback.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription =
                    stringResource(
                        if (playback.isPlaying) CoreUiR.string.pause else CoreUiR.string.play
                    ),
            )
        }
        PlaybackTimeText(
            positionMs = { clock.positionMs },
            style = MaterialTheme.typography.titleSmallEmphasized,
            color = MaterialTheme.colorScheme.primary,
        )
        Text(
            "/ ${formatCentiseconds(playback.durationMs)}",
            style = MaterialTheme.typography.labelLarge.merge(TabularNumbers),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
        Spacer(Modifier.weight(1f))
        if (playback.speed != 1f) {
            Text(
                "${playback.speed}×",
                style = MaterialTheme.typography.labelMedium.merge(TabularNumbers),
                color = MaterialTheme.colorScheme.primary,
            )
        }
        if (sync.loopActiveLine) {
            Icon(
                Icons.Rounded.RepeatOne,
                contentDescription = stringResource(R.string.sync_loop_line),
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
            )
        }
        FilledTonalIconButton(
            onClick = onOpenSettings,
            shapes = IconButtonDefaults.shapes(),
            colors =
                if (hasCustomSettings) {
                    IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                } else IconButtonDefaults.filledTonalIconButtonColors(),
            modifier = Modifier.size(44.dp),
        ) {
            Icon(Icons.Rounded.Tune, stringResource(R.string.sync_settings))
        }
    }
}

/** Steady contextual fine-tuning strip so timing adjustments never bounce list row heights. */
@Composable
internal fun NudgeStrip(
    enabled: Boolean,
    onNudge: (deltaMs: Long) -> Unit,
    onClearTiming: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(Spacing.extraSmall),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        NudgeSteps.forEach { delta ->
            TextButton(
                onClick = { onNudge(delta) },
                enabled = enabled,
                contentPadding = PaddingValues(horizontal = Spacing.extraSmall),
                modifier = Modifier.weight(1f),
            ) {
                Text(
                    stringResource(R.string.ms_signed, delta),
                    style = MaterialTheme.typography.labelMedium.merge(TabularNumbers),
                    maxLines = 1,
                )
            }
        }
        IconButton(
            onClick = onClearTiming,
            enabled = enabled,
            shapes = IconButtonDefaults.shapes(),
        ) {
            Icon(
                Icons.Rounded.DeleteOutline,
                contentDescription = stringResource(R.string.timing_clear),
            )
        }
    }
}

/**
 * Ergonomic tap-and-hold row with live hold-threshold fill, haptic feedback when reaching
 * [LyricsSync.HOLD_END_THRESHOLD_MS], and automatic play prompt when paused at 0:00.
 */
@Composable
internal fun SyncPadRow(
    primaryLabel: String,
    targetPreview: String,
    enabled: Boolean,
    pausedAtStart: Boolean,
    stepBackEnabled: Boolean,
    setEndEnabled: Boolean,
    actions: SyncDeckActions,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalHapticFeedback.current
    val currentActions by rememberUpdatedState(actions)
    val currentPausedAtStart by rememberUpdatedState(pausedAtStart)
    val scope = rememberCoroutineScope()
    val holdProgress = remember { Animatable(0f) }
    var pressed by remember { mutableStateOf(false) }
    var holdReached by remember { mutableStateOf(false) }

    val pressFraction =
        animateFloatAsState(
            targetValue = if (pressed) 1f else 0f,
            animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
            label = "SyncPadPressShape",
        )
    val padShape = remember { PressCornerShape(30.dp, 16.dp, pressFraction) }
    val fillColor = MaterialTheme.colorScheme.primary.copy(alpha = HoldFillAlpha)

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(Spacing.small),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FilledTonalIconButton(
            onClick = actions.onStepBack,
            enabled = stepBackEnabled,
            shapes = IconButtonDefaults.shapes(),
            modifier = Modifier.size(52.dp),
        ) {
            Icon(Icons.Rounded.Replay, stringResource(R.string.sync_step_back))
        }

        Surface(
            shape = padShape,
            color =
                if (!enabled) MaterialTheme.colorScheme.surfaceContainerHighest
                else if (pressed) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.primaryContainer,
            contentColor =
                if (!enabled) MaterialTheme.colorScheme.onSurfaceVariant
                else if (pressed) MaterialTheme.colorScheme.onPrimary
                else MaterialTheme.colorScheme.onPrimaryContainer,
            modifier =
                Modifier.weight(1f)
                    .heightIn(min = 60.dp)
                    .semantics { role = Role.Button }
                    .pointerInput(enabled) {
                        if (!enabled) return@pointerInput
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false)
                            val downTime = SystemClock.elapsedRealtime()
                            val willStamp = !currentPausedAtStart
                            pressed = true
                            holdReached = false
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            var holdJob: Job? = null
                            if (willStamp) {
                                holdJob = scope.launch {
                                    holdProgress.snapTo(0f)
                                    holdProgress.animateTo(
                                        targetValue = 1f,
                                        animationSpec =
                                            tween(
                                                durationMillis =
                                                    LyricsSync.HOLD_END_THRESHOLD_MS.toInt(),
                                                easing = LinearEasing,
                                            ),
                                    )
                                    holdReached = true
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                }
                            }
                            currentActions.onTouchDown()
                            val up = waitForUpOrCancellation()
                            holdJob?.cancel()
                            pressed = false
                            holdReached = false
                            scope.launch { holdProgress.snapTo(0f) }
                            val held = (SystemClock.elapsedRealtime() - downTime).coerceAtLeast(0L)
                            if (up != null) currentActions.onTouchUp(held)
                        }
                    },
        ) {
            Box(
                modifier =
                    Modifier.fillMaxWidth().drawBehind {
                        val fraction = holdProgress.value
                        if (fraction > 0f) {
                            drawRect(
                                color = fillColor,
                                size = Size(size.width * fraction, size.height),
                            )
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Row(
                    modifier =
                        Modifier.fillMaxWidth()
                            .padding(horizontal = Spacing.large, vertical = Spacing.small),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        if (pausedAtStart) Icons.Rounded.PlayArrow else Icons.Rounded.TouchApp,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(Spacing.small))
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text =
                                if (pausedAtStart) stringResource(R.string.sync_play_to_start)
                                else primaryLabel,
                            style = MaterialTheme.typography.titleSmallEmphasized,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text =
                                if (holdReached) stringResource(R.string.sync_release_for_end)
                                else targetPreview,
                            style = MaterialTheme.typography.labelSmall,
                            minLines = 1,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }

        FilledTonalIconButton(
            onClick = actions.onSetEnd,
            enabled = setEndEnabled,
            shapes = IconButtonDefaults.shapes(),
            modifier = Modifier.size(52.dp),
        ) {
            Icon(Icons.Rounded.Done, stringResource(R.string.sync_set_end))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SyncSettingsSheet(
    playback: PreviewTransport,
    clock: PreviewPlaybackClock,
    lines: List<LyricLineEntry>,
    extras: SyncPlayerExtras,
    onIntent: (LyricsEditorIntent) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState =
        rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        )
    MetadatorBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        animateSize = true,
    ) {
        TransportControls(
            playback = playback,
            clock = clock,
            lines = lines,
            sync = extras,
            compact = false,
            onIntent = onIntent,
            modifier =
                Modifier.verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(horizontal = Spacing.large)
                    .padding(bottom = Spacing.extraLarge),
        )
    }
}

@Stable
private class PressCornerShape(
    private val rest: Dp,
    private val pressed: Dp,
    private val fraction: State<Float>,
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        val radius = rest + (pressed - rest) * fraction.value
        return RoundedCornerShape(radius).createOutline(size, layoutDirection, density)
    }
}

private val NudgeSteps = listOf(-100L, -50L, 50L, 100L)
private val FallbackShadow = 3.dp
private const val HoldFillAlpha = 0.22f
