/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.player.stacked

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Transition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconToggleButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.core.model.Track
import com.bobbyesp.metadator.core.ui.R as CoreUiR
import com.bobbyesp.metadator.feature.player.R
import com.bobbyesp.metadator.feature.player.components.morphLeavingSpec
import com.bobbyesp.metadator.feature.player.components.morphSettledSpec

/**
 * Closes the player, and opens and closes the lyrics. Over the lyrics, the song the cover and the
 * name have moved up into is drawn by the lyrics view under this bar ([LyricsHeader]), so that they
 * travel within one view; the bar only lays a tap over it, which goes back to the song.
 *
 * @param lyricsShown the switch between the song and the lyrics, which the title follows
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun StackedTopBar(
    lyricsShown: Transition<Boolean>,
    track: Track?,
    onClose: () -> Unit,
    onShowLyricsChange: (Boolean) -> Unit,
    onEditLyrics: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    TopAppBar(
        modifier = modifier,
        colors =
            TopAppBarDefaults.topAppBarColors(
                containerColor = Color.Transparent,
                scrolledContainerColor = Color.Transparent,
            ),
        title = {
            Box(contentAlignment = Alignment.CenterStart) {
                // Show the title again only after the cover leaves the top bar so they do not
                // overlap.
                lyricsShown.AnimatedVisibility(
                    visible = { !it },
                    enter = fadeIn(morphSettledSpec()),
                    exit = fadeOut(morphLeavingSpec()),
                ) {
                    Text(stringResource(CoreUiR.string.now_playing))
                }
                if (lyricsShown.targetState && track != null) {
                    Box(
                        Modifier.fillMaxWidth().height(HeaderTapHeight).clickable(
                            interactionSource = null,
                            indication = null,
                            onClickLabel = stringResource(R.string.hide_lyrics),
                            role = Role.Button,
                        ) {
                            onShowLyricsChange(false)
                        }
                    )
                }
            }
        },
        navigationIcon = {
            IconButton(onClick = onClose, shapes = IconButtonDefaults.shapes()) {
                Icon(Icons.Rounded.KeyboardArrowDown, stringResource(CoreUiR.string.close))
            }
        },
        actions = {
            if (track != null) {
                val showing = lyricsShown.targetState
                if (showing && onEditLyrics != null) {
                    IconButton(onClick = onEditLyrics, shapes = IconButtonDefaults.shapes()) {
                        Icon(
                            Icons.Rounded.EditNote,
                            contentDescription = stringResource(CoreUiR.string.edit_lyrics),
                        )
                    }
                }
                FilledTonalIconToggleButton(
                    checked = showing,
                    onCheckedChange = onShowLyricsChange,
                    shapes = IconButtonDefaults.toggleableShapes(),
                    modifier = Modifier.padding(end = Spacing.small),
                ) {
                    Icon(
                        Icons.Rounded.Lyrics,
                        contentDescription =
                            stringResource(if (showing) R.string.hide_lyrics else R.string.lyrics),
                    )
                }
            }
        },
    )
}

/** Where the bar's title starts and ends, which the lyrics view lines the song up with. */
internal val TopBarTitleStart: Dp = 56.dp
internal val TopBarTitleEnd: Dp = 68.dp

private val HeaderTapHeight = 48.dp
