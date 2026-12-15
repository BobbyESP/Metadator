/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.lyrics.sync

import android.os.SystemClock
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bobbyesp.metadator.core.designsystem.blur.BlurSource
import com.bobbyesp.metadator.core.designsystem.blur.blurHalo
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.core.domain.lyrics.editor.LyricsSync
import com.bobbyesp.metadator.feature.lyrics.R

/**
 * What the sync pad's buttons do, built once by the tab so every layout wires them the same way.
 */
@Immutable
internal class SyncPadActions(
    val onTouchDown: () -> Unit,
    val onTouchUp: (heldMs: Long) -> Unit,
    val onStepBack: () -> Unit,
    val onSetEnd: () -> Unit,
)

/**
 * Ergonomic tap-and-hold sync bar. Fires [SyncPadActions.onTouchDown] immediately on pointer down
 * (zero release delay) and [SyncPadActions.onTouchUp] with hold duration in milliseconds on
 * release.
 */
@Composable
internal fun SyncPadBar(
    primaryLabel: String,
    targetPreview: String,
    enabled: Boolean,
    setEndEnabled: Boolean,
    blurSource: BlurSource?,
    actions: SyncPadActions,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalHapticFeedback.current
    val currentActions by rememberUpdatedState(actions)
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
                onClick = actions.onStepBack,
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
                                currentActions.onTouchDown()
                                val up = waitForUpOrCancellation()
                                pressed = false
                                val held =
                                    (SystemClock.elapsedRealtime() - downTime).coerceAtLeast(0L)
                                if (up != null) {
                                    if (held >= LyricsSync.HOLD_END_THRESHOLD_MS) {
                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    }
                                    currentActions.onTouchUp(held)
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
                        Text(
                            targetPreview,
                            style = MaterialTheme.typography.labelSmall,
                            minLines = 1,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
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
}
