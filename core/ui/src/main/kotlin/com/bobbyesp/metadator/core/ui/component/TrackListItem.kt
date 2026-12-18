/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.ui.component

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bobbyesp.metadator.core.designsystem.component.PlayingBars
import com.bobbyesp.metadator.core.designsystem.component.TooltipIconButton
import com.bobbyesp.metadator.core.model.Track
import com.bobbyesp.metadator.core.ui.R
import com.bobbyesp.metadator.tags.api.model.isEditable

/**
 * List row for a single track. Tapping opens the editor and the trailing button starts playback.
 * Displays missing essential tags or an uneditable-format note beneath the subtitle when
 * applicable.
 *
 * @param onLongClick Called on a long press, which the library uses to enter selection mode. A row
 *   that has no such action leaves it `null` so TalkBack does not announce a "select" action.
 * @param isPlaybackRunning Whether the playing track is actively playing rather than paused.
 * @param showFileName Shows the file name with extension on its own line, helping distinguish
 *   untagged files that share fallback titles.
 * @param showTrackNumber Replaces the leading artwork thumbnail with a tabular track number (for
 *   album tracklists) that morphs into the selection badge when selected.
 * @param subtitleText Overrides the default artist · album supporting line when the caller already
 *   provides context (such as an album page omitting the repeated album name).
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun TrackListItem(
    track: Track,
    onClick: () -> Unit,
    onPlay: () -> Unit,
    shapes: ListItemShapes,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    selected: Boolean = false,
    selecting: Boolean = false,
    active: Boolean = false,
    isPlaying: Boolean = false,
    isPlaybackRunning: Boolean = isPlaying,
    showFileName: Boolean = false,
    showTrackNumber: Boolean = false,
    subtitleText: String? = null,
    context: Context = LocalContext.current,
) {
    val selectedLabel = if (selected) stringResource(R.string.selected) else null
    val highlighted = active && !selecting
    SegmentedListItem(
        selected = selected,
        onClick = onClick,
        shapes = shapes,
        modifier =
            modifier.semantics {
                if (selectedLabel != null) stateDescription = selectedLabel
            },
        onLongClick = onLongClick,
        onLongClickLabel = if (onLongClick != null) stringResource(R.string.select) else null,
        verticalAlignment = Alignment.CenterVertically,
        colors =
            ListItemDefaults.segmentedColors(
                containerColor =
                    if (highlighted) MaterialTheme.colorScheme.secondaryContainer
                    else MaterialTheme.colorScheme.surfaceContainerLow,
                contentColor =
                    if (highlighted) MaterialTheme.colorScheme.onSecondaryContainer
                    else MaterialTheme.colorScheme.onSurface,
                supportingContentColor =
                    if (highlighted) MaterialTheme.colorScheme.onSecondaryContainer
                    else MaterialTheme.colorScheme.onSurfaceVariant,
            ),
        leadingContent = {
            if (showTrackNumber) {
                TrackNumberBadge(
                    trackNumber = track.trackNumber,
                    selected = selected,
                    isPlaying = isPlaying,
                )
            } else {
                TrackArtwork(track, selected, selecting, context)
            }
        },
        supportingContent = { TrackSubtitle(track, showFileName, subtitleText) },
        trailingContent =
            if (selecting) null
            else {
                {
                    val playLabel = stringResource(R.string.play)
                    TooltipIconButton(label = playLabel, onClick = onPlay) {
                        if (isPlaying) {
                            val nowPlaying = stringResource(R.string.now_playing)
                            PlayingBars(
                                playing = isPlaybackRunning,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.semantics { contentDescription = nowPlaying },
                            )
                        } else {
                            Icon(
                                Icons.Rounded.PlayArrow,
                                contentDescription = playLabel,
                                tint =
                                    if (highlighted) MaterialTheme.colorScheme.onSecondaryContainer
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            },
    ) {
        Text(
            text = track.title,
            style = MaterialTheme.typography.bodyLargeEmphasized,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            color =
                when {
                    isPlaying -> MaterialTheme.colorScheme.primary
                    highlighted -> MaterialTheme.colorScheme.onSecondaryContainer
                    else -> MaterialTheme.colorScheme.onSurface
                },
        )
    }
}

// Morphs the cover into a circular check badge when selected so feedback stays under the user's
// touch. Outside selection mode, skip the per-row animation state so initial list load stays light.
@Composable
private fun TrackArtwork(
    track: Track,
    selected: Boolean,
    selecting: Boolean,
    context: Context,
) {
    val cacheKey = "track:${track.ref.uri}:${track.dateModifiedEpochSeconds}"
    if (!selecting && !selected) {
        ArtworkImage(
            model = track.artworkModel(),
            contentDescription = null,
            modifier = Modifier.size(ArtworkSize),
            shape = DefaultArtworkShape,
            cacheKey = cacheKey,
            context = context,
        )
        return
    }
    val motion = MaterialTheme.motionScheme
    val corner by
        animateDpAsState(
            targetValue = if (selected) ArtworkSize / 2 else 12.dp,
            animationSpec = motion.fastSpatialSpec(),
            label = "ArtworkCorner",
        )
    Box(contentAlignment = Alignment.Center) {
        ArtworkImage(
            model = track.artworkModel(),
            contentDescription = null,
            modifier = Modifier.size(ArtworkSize),
            shape = RoundedCornerShape(corner),
            cacheKey = cacheKey,
            context = context,
        )
        AnimatedVisibility(
            visible = selected,
            enter = scaleIn(motion.fastSpatialSpec()) + fadeIn(motion.fastEffectsSpec()),
            exit = scaleOut(motion.fastEffectsSpec()) + fadeOut(motion.fastEffectsSpec()),
        ) {
            Box(
                Modifier.size(ArtworkSize)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Rounded.Check,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(28.dp),
                )
            }
        }
    }
}

private val ArtworkSize = 52.dp
private val TrackNumberSize = 44.dp
private val DefaultArtworkShape = RoundedCornerShape(12.dp)

@Composable
private fun TrackNumberBadge(trackNumber: Int?, selected: Boolean, isPlaying: Boolean) {
    val motion = MaterialTheme.motionScheme
    Box(modifier = Modifier.size(TrackNumberSize), contentAlignment = Alignment.Center) {
        Text(
            text = trackNumber?.toString() ?: "—",
            style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
            color =
                if (isPlaying) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
        AnimatedVisibility(
            visible = selected,
            enter = scaleIn(motion.fastSpatialSpec()) + fadeIn(motion.fastEffectsSpec()),
            exit = scaleOut(motion.fastEffectsSpec()) + fadeOut(motion.fastEffectsSpec()),
        ) {
            Box(
                Modifier.size(TrackNumberSize)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Rounded.Check,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(24.dp),
                )
            }
        }
    }
}

@Composable
private fun TrackSubtitle(track: Track, showFileName: Boolean, subtitleText: String? = null) {
    val subtitle =
        subtitleText
            ?: run {
                val artist = track.artist ?: stringResource(R.string.unknown_artist)
                val album = track.album ?: stringResource(R.string.unknown_album)
                remember(artist, album) { "$artist · $album" }
            }
    val editable = track.isEditable
    val missing = if (editable) missingTagsText(track.missingFields) else null
    if (editable && missing == null && !showFileName) {
        if (subtitle.isNotEmpty()) Text(subtitle, maxLines = 1, overflow = TextOverflow.Ellipsis)
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        if (subtitle.isNotEmpty()) Text(subtitle, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (showFileName) {
            Text(
                track.displayName,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                // Middle ellipsis keeps the file extension visible at the end.
                overflow = TextOverflow.MiddleEllipsis,
            )
        }
        if (!editable) {
            val formatNote = stringResource(R.string.format_not_editable)
            val text =
                remember(track.fileExtension, formatNote) {
                    if (track.fileExtension.isEmpty()) formatNote
                    else "${track.fileExtension.uppercase()} · $formatNote"
                }
            TrackNote(
                text = text,
                icon = Icons.Rounded.Block,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else if (missing != null) {
            TrackNote(
                text = missing,
                icon = Icons.Rounded.Warning,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}

@Composable
private fun TrackNote(text: String, icon: ImageVector, color: Color) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(14.dp))
        Text(
            text,
            style = MaterialTheme.typography.labelMedium,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** A square cover with a title and a subtitle under it, for album grids and carousels. */
@Composable
fun CollectionCard(
    title: String,
    subtitle: String?,
    artwork: Any?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    context: Context = LocalContext.current,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale =
        animateFloatAsState(
            if (pressed) 0.95f else 1f,
            MaterialTheme.motionScheme.fastSpatialSpec(),
        )
    Surface(
        onClick = onClick,
        modifier =
            modifier.graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
            },
        shape = MaterialTheme.shapes.extraLarge,
        color = Color.Transparent,
        interactionSource = interaction,
    ) {
        Column {
            ArtworkImage(
                model = artwork,
                contentDescription = null,
                modifier = Modifier.fillMaxWidth().aspectRatio(1f),
                shape = MaterialTheme.shapes.extraLarge,
                context = context,
            )
            Column(
                modifier = Modifier.padding(start = 6.dp, end = 6.dp, top = 10.dp, bottom = 6.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (subtitle != null) {
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
