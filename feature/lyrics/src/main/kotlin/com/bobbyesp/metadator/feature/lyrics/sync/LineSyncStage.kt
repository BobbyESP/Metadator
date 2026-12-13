/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.lyrics.sync

import android.os.SystemClock
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Done
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bobbyesp.metadator.core.designsystem.blur.BlurSource
import com.bobbyesp.metadator.core.designsystem.blur.blurHalo
import com.bobbyesp.metadator.core.designsystem.blur.blurSource
import com.bobbyesp.metadator.core.designsystem.blur.rememberBlurSource
import com.bobbyesp.metadator.core.designsystem.theme.GroupShapes
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.core.model.ItemKey
import com.bobbyesp.metadator.core.ui.snackbar.bottomControl
import com.bobbyesp.metadator.feature.lyrics.LyricsEditorIntent
import com.bobbyesp.metadator.feature.lyrics.R
import com.bobbyesp.metadator.feature.lyrics.components.formatCentiseconds
import com.bobbyesp.metadator.lyrics.api.LyricLineEntry

@Composable
internal fun LineSyncStage(
    lines: List<LyricLineEntry>,
    activeLineIndex: Int,
    onIntent: (LyricsEditorIntent) -> Unit,
    modifier: Modifier = Modifier,
    showBottomPadInline: Boolean = true,
) {
    val listState = rememberLazyListState()
    val blurSource = rememberBlurSource()
    val shapeSet = GroupShapes.listItemShapeSet()

    LaunchedEffect(activeLineIndex, lines.size) {
        if (activeLineIndex in lines.indices) {
            listState.animateScrollToItem((activeLineIndex - 1).coerceAtLeast(0))
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier =
                Modifier.fillMaxSize()
                    .then(if (showBottomPadInline) Modifier.blurSource(blurSource) else Modifier),
            contentPadding =
                PaddingValues(
                    start = Spacing.screen,
                    end = Spacing.screen,
                    top = Spacing.small,
                    bottom =
                        if (showBottomPadInline) Spacing.floatingClearance + 24.dp
                        else Spacing.large,
                ),
            verticalArrangement = Arrangement.spacedBy(Spacing.extraSmall),
        ) {
            itemsIndexed(
                items = lines,
                key = { _, line -> ItemKey.of("sync-line", line.id.toString()) },
                contentType = { _, _ -> "sync-line" },
            ) { index, line ->
                val active = index == activeLineIndex
                Surface(
                    onClick = {
                        onIntent(LyricsEditorIntent.SelectLine(index))
                        line.startMs?.let { onIntent(LyricsEditorIntent.PreviewSeekTo(it)) }
                    },
                    shape = shapeSet.of(index, lines.size).shape,
                    color =
                        if (active) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.surfaceContainerLow,
                    border =
                        if (active) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
                        else null,
                    modifier = Modifier.fillMaxWidth().animateItem(),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(Spacing.medium),
                        verticalArrangement = Arrangement.spacedBy(Spacing.extraSmall),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(Spacing.small),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Surface(
                                shape = CircleShape,
                                color =
                                    if (active) MaterialTheme.colorScheme.primary
                                    else if (line.isTimed)
                                        MaterialTheme.colorScheme.secondaryContainer
                                    else MaterialTheme.colorScheme.surfaceContainerHigh,
                            ) {
                                Text(
                                    buildString {
                                        append(
                                            line.startMs?.let(::formatCentiseconds) ?: "--:--.--"
                                        )
                                        line.endMs?.let {
                                            append(" → ")
                                            append(formatCentiseconds(it))
                                        }
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    color =
                                        if (active) MaterialTheme.colorScheme.onPrimary
                                        else if (line.isTimed)
                                            MaterialTheme.colorScheme.onSecondaryContainer
                                        else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier =
                                        Modifier.padding(
                                            horizontal = Spacing.small,
                                            vertical = 4.dp,
                                        ),
                                )
                            }
                            Text(
                                line.text.ifBlank {
                                    stringResource(R.string.instrumental_break_label)
                                },
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                color =
                                    if (active) MaterialTheme.colorScheme.onPrimaryContainer
                                    else MaterialTheme.colorScheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        if (active && line.isTimed) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(Spacing.extraSmall),
                            ) {
                                listOf(-100L, -50L, 50L, 100L).forEach { delta ->
                                    val label = if (delta > 0) "+${delta}ms" else "${delta}ms"
                                    TextButton(
                                        onClick = {
                                            onIntent(LyricsEditorIntent.SyncNudgeLine(index, delta))
                                        }
                                    ) {
                                        Text(label, style = MaterialTheme.typography.labelMedium)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (showBottomPadInline) {
            val activeLine = lines.getOrNull(activeLineIndex)
            SyncPadBar(
                primaryLabel = stringResource(R.string.sync_tap_line),
                targetPreview = activeLine?.text.orEmpty(),
                enabled = lines.isNotEmpty(),
                blurSource = blurSource,
                onTouchDown = { onIntent(LyricsEditorIntent.SyncTouchDown) },
                onTouchUp = { held -> onIntent(LyricsEditorIntent.SyncTouchUp(held)) },
                onStepBack = { onIntent(LyricsEditorIntent.SyncStepBack) },
                onSetEnd = { onIntent(LyricsEditorIntent.SyncSetEndAndAdvance) },
                modifier =
                    Modifier.align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(horizontal = Spacing.screen, vertical = Spacing.medium)
                        .bottomControl(),
            )
        }
    }
}

/**
 * Ergonomic tap-and-hold sync bar. Fires [onTouchDown] immediately on pointer down (zero release
 * delay) and [onTouchUp] with hold duration in milliseconds on release.
 */
@Composable
internal fun SyncPadBar(
    primaryLabel: String,
    targetPreview: String,
    enabled: Boolean,
    blurSource: BlurSource?,
    onTouchDown: () -> Unit,
    onTouchUp: (heldMs: Long) -> Unit,
    onStepBack: () -> Unit,
    onSetEnd: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalHapticFeedback.current
    val currentDown by rememberUpdatedState(onTouchDown)
    val currentUp by rememberUpdatedState(onTouchUp)
    var pressed by remember { mutableStateOf(false) }

    Surface(
        modifier =
            modifier
                .fillMaxWidth()
                .then(
                    if (blurSource != null) Modifier.blurHalo(blurSource, CircleShape) else Modifier
                ),
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(Spacing.small),
            horizontalArrangement = Arrangement.spacedBy(Spacing.small),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FilledTonalIconButton(
                onClick = onStepBack,
                enabled = enabled,
                shapes = IconButtonDefaults.shapes(),
                modifier = Modifier.size(52.dp),
            ) {
                Icon(Icons.Rounded.Replay, stringResource(R.string.sync_step_back))
            }

            Surface(
                shape = if (pressed) MaterialTheme.shapes.medium else CircleShape,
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
                        .heightIn(min = 56.dp)
                        .semantics { role = Role.Button }
                        .pointerInput(enabled) {
                            if (!enabled) return@pointerInput
                            awaitEachGesture {
                                awaitFirstDown(requireUnconsumed = false)
                                val downTime = SystemClock.elapsedRealtime()
                                pressed = true
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                currentDown()
                                val up = waitForUpOrCancellation()
                                pressed = false
                                val held =
                                    (SystemClock.elapsedRealtime() - downTime).coerceAtLeast(0L)
                                if (up != null) {
                                    if (held >= 220L) {
                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    }
                                    currentUp(held)
                                }
                            }
                        },
            ) {
                Row(
                    modifier =
                        Modifier.fillMaxWidth()
                            .padding(horizontal = Spacing.large, vertical = Spacing.small),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Rounded.TouchApp,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(Spacing.small))
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            primaryLabel,
                            style = MaterialTheme.typography.titleSmallEmphasized,
                            maxLines = 1,
                        )
                        if (targetPreview.isNotBlank()) {
                            Text(
                                targetPreview,
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            FilledTonalIconButton(
                onClick = onSetEnd,
                enabled = enabled,
                shapes = IconButtonDefaults.shapes(),
                modifier = Modifier.size(52.dp),
            ) {
                Icon(Icons.Rounded.Done, stringResource(R.string.sync_set_end))
            }
        }
    }
}
