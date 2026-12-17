/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.lyrics.screen

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import com.bobbyesp.metadator.core.designsystem.component.surface.PlaceholderCard
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.core.ui.R as CoreUiR
import com.bobbyesp.metadator.feature.lyrics.R
import com.bobbyesp.metadator.feature.lyrics.state.LyricsEditorStatus

@Composable
internal fun LyricsEditorProblem(
    status: LyricsEditorStatus,
    onRetry: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val title: String
    val desc: String
    val icon: ImageVector
    when (status) {
        LyricsEditorStatus.NotFound -> {
            title = stringResource(R.string.problem_not_found_title)
            desc = stringResource(R.string.problem_not_found_desc)
            icon = Icons.Rounded.SearchOff
        }
        LyricsEditorStatus.AccessDenied -> {
            title = stringResource(R.string.problem_denied_title)
            desc = stringResource(R.string.problem_denied_desc)
            icon = Icons.Rounded.Error
        }
        LyricsEditorStatus.Unsupported -> {
            title = stringResource(R.string.problem_unsupported_title)
            desc = stringResource(R.string.problem_unsupported_desc)
            icon = Icons.Rounded.Error
        }
        is LyricsEditorStatus.Failed -> {
            title = stringResource(R.string.problem_failed_title)
            desc = status.message.ifBlank { stringResource(R.string.problem_failed_desc) }
            icon = Icons.Rounded.Error
        }
        else -> return
    }
    Box(modifier.fillMaxSize().padding(Spacing.screen), contentAlignment = Alignment.Center) {
        PlaceholderCard(
            title = title,
            description = desc,
            icon = icon,
            isError = true,
            actionText = stringResource(R.string.action_retry),
            onAction = onRetry,
            secondaryActionText = stringResource(CoreUiR.string.close),
            onSecondaryAction = onClose,
        )
    }
}
