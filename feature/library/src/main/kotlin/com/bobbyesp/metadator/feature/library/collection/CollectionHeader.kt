/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.library.collection

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.PolygonShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.bobbyesp.metadator.core.common.formatDuration
import com.bobbyesp.metadator.core.designsystem.component.ShapedIcon
import com.bobbyesp.metadator.core.designsystem.component.input.ActionButtonGroup
import com.bobbyesp.metadator.core.designsystem.component.input.GroupAction
import com.bobbyesp.metadator.core.designsystem.component.input.LabelChip
import com.bobbyesp.metadator.core.designsystem.component.readableWidth
import com.bobbyesp.metadator.core.designsystem.component.surface.ActionMenu
import com.bobbyesp.metadator.core.designsystem.component.surface.MenuAction
import com.bobbyesp.metadator.core.designsystem.theme.ExpressiveShapes
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.core.designsystem.theme.clipMorphing
import com.bobbyesp.metadator.core.designsystem.theme.rememberEntranceMorph
import com.bobbyesp.metadator.core.model.CollectionType
import com.bobbyesp.metadator.core.ui.R as CoreUiR
import com.bobbyesp.metadator.core.ui.component.ArtworkImage
import com.bobbyesp.metadator.core.ui.component.CoverCollage
import com.bobbyesp.metadator.feature.library.R
import com.bobbyesp.metadator.feature.library.chrome.SelectionTopBar

/**
 * Standard Material 3 top bar for collection pages, crossfading to [SelectionTopBar] when selecting
 * tracks. Container tint and title opacity are read during draw so scrolling causes no
 * recompositions.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CollectionTopBar(
    title: String,
    selecting: Boolean,
    selectedCount: Int,
    actionsEnabled: Boolean,
    barProgress: () -> Float,
    titleProgress: () -> Float,
    onBack: () -> Unit,
    onClearSelection: () -> Unit,
    onSelectAll: () -> Unit,
    onEditAll: () -> Unit,
    onFindLyrics: () -> Unit,
    onShuffle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    AnimatedContent(
        targetState = selecting,
        modifier = modifier,
        label = "CollectionTopBar",
    ) { isSelecting ->
        if (isSelecting) {
            SelectionTopBar(
                count = selectedCount,
                onClose = onClearSelection,
                onSelectAll = onSelectAll,
            )
        } else {
            var menuOpen by remember { mutableStateOf(false) }
            val scrolledColor = MaterialTheme.colorScheme.surfaceContainer
            TopAppBar(
                title = {
                    Text(
                        text = title,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.graphicsLayer { alpha = titleProgress() },
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack, shapes = IconButtonDefaults.shapes()) {
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(CoreUiR.string.back),
                        )
                    }
                },
                actions = {
                    Box {
                        IconButton(
                            onClick = { menuOpen = true },
                            enabled = actionsEnabled,
                            shapes = IconButtonDefaults.shapes(),
                        ) {
                            Icon(
                                Icons.Rounded.MoreVert,
                                contentDescription = stringResource(CoreUiR.string.more_options),
                            )
                        }
                        ActionMenu(
                            expanded = menuOpen,
                            onDismissRequest = { menuOpen = false },
                            actions =
                                listOf(
                                    MenuAction(
                                        text = stringResource(R.string.collection_edit_all),
                                        icon = Icons.Rounded.Edit,
                                        enabled = actionsEnabled,
                                        onClick = onEditAll,
                                    ),
                                    MenuAction(
                                        text = stringResource(CoreUiR.string.lyrics_find),
                                        icon = Icons.Rounded.Lyrics,
                                        enabled = actionsEnabled,
                                        onClick = onFindLyrics,
                                    ),
                                    MenuAction(
                                        text = stringResource(CoreUiR.string.shuffle),
                                        icon = Icons.Rounded.Shuffle,
                                        enabled = actionsEnabled,
                                        onClick = onShuffle,
                                    ),
                                ),
                        )
                    }
                },
                colors =
                    TopAppBarDefaults.topAppBarColors(
                        containerColor = Color.Transparent,
                        scrolledContainerColor = Color.Transparent,
                    ),
                modifier = Modifier.drawBehind { drawRect(scrolledColor, alpha = barProgress()) },
            )
        }
    }
}

/**
 * Editorial header for an album, artist, or folder. Uses a centered vertical layout in standard and
 * two-column modes, and switches to a compact horizontal layout on short landscape viewports so the
 * song list stays visible above the fold.
 */
@Composable
internal fun CollectionHero(
    header: CollectionHeaderData,
    actionsEnabled: Boolean,
    compact: Boolean,
    wideColumn: Boolean,
    topPadding: Dp,
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
    onEditAll: () -> Unit,
    onFindLyrics: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tintColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = HeroTintAlpha)
    val tintModifier =
        if (wideColumn) {
            Modifier.clip(MaterialTheme.shapes.extraLarge).heroTint(tintColor)
        } else {
            Modifier.heroTint(tintColor)
        }

    if (compact) {
        Box(
            modifier =
                modifier
                    .fillMaxWidth()
                    .then(tintModifier)
                    .padding(
                        start = Spacing.screen,
                        end = Spacing.screen,
                        top = topPadding + Spacing.small,
                        bottom = Spacing.medium,
                    ),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier.readableWidth(),
                verticalArrangement = Arrangement.spacedBy(Spacing.large),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.large),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CollectionArtwork(
                        header = header,
                        size = CompactArtworkSize,
                        iconSize = CompactBadgeSize,
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(Spacing.small),
                    ) {
                        HeroTitles(header = header, centered = false)
                        HeroFacts(header = header, centered = false)
                    }
                }
                CollectionActions(
                    enabled = actionsEnabled,
                    onPlay = onPlay,
                    onShuffle = onShuffle,
                    onEditAll = onEditAll,
                    onFindLyrics = onFindLyrics,
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                )
            }
        }
        return
    }

    val artworkSize = if (wideColumn) WideArtworkSize else PortraitArtworkSize
    val horizontalPadding = if (wideColumn) Spacing.large else Spacing.screen
    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .then(tintModifier)
                .padding(
                    start = horizontalPadding,
                    end = horizontalPadding,
                    top = topPadding + Spacing.small,
                    bottom = Spacing.large,
                ),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = if (wideColumn) Modifier.fillMaxWidth() else Modifier.readableWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(Spacing.medium),
        ) {
            CollectionArtwork(header = header, size = artworkSize, iconSize = DefaultBadgeSize)
            HeroTitles(header = header, centered = true)
            HeroFacts(header = header, centered = true)
            CollectionActions(
                enabled = actionsEnabled,
                onPlay = onPlay,
                onShuffle = onShuffle,
                onEditAll = onEditAll,
                onFindLyrics = onFindLyrics,
                modifier = Modifier.padding(top = Spacing.extraSmall),
            )
        }
    }
}

@Composable
private fun HeroTitles(header: CollectionHeaderData, centered: Boolean) {
    val alignment = if (centered) Alignment.CenterHorizontally else Alignment.Start
    val textAlign = if (centered) TextAlign.Center else TextAlign.Start
    Column(
        horizontalAlignment = alignment,
        verticalArrangement = Arrangement.spacedBy(Spacing.extraSmall),
    ) {
        Text(
            text = header.title,
            style = MaterialTheme.typography.headlineMediumEmphasized,
            textAlign = textAlign,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        header.subtitle?.let { subtitle ->
            Text(
                text = subtitle,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = textAlign,
                maxLines = 1,
                overflow =
                    if (header.type == CollectionType.Folder) TextOverflow.MiddleEllipsis
                    else TextOverflow.Ellipsis,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HeroFacts(header: CollectionHeaderData, centered: Boolean) {
    val horizontal =
        if (centered) Arrangement.spacedBy(Spacing.small, Alignment.CenterHorizontally)
        else Arrangement.spacedBy(Spacing.small)
    FlowRow(
        horizontalArrangement = horizontal,
        verticalArrangement = Arrangement.spacedBy(Spacing.small),
    ) {
        if (header.type == CollectionType.Album) {
            header.year?.let { year ->
                LabelChip(year.toString(), Icons.Rounded.CalendarToday)
            }
        }
        if (header.type == CollectionType.Artist && header.albumCount > 0) {
            LabelChip(
                pluralStringResource(R.plurals.album_count, header.albumCount, header.albumCount),
                Icons.Rounded.Album,
            )
        }
        if (header.songs > 0) {
            LabelChip(
                pluralStringResource(R.plurals.song_count, header.songs, header.songs),
                Icons.Rounded.MusicNote,
            )
        }
        if (header.totalDurationMs > 0L) {
            LabelChip(formatDuration(header.totalDurationMs), Icons.Rounded.Schedule)
        }
    }
}

@Composable
private fun CollectionActions(
    enabled: Boolean,
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
    onEditAll: () -> Unit,
    onFindLyrics: () -> Unit,
    modifier: Modifier = Modifier,
) {
    ActionButtonGroup(
        primary =
            GroupAction(
                label = stringResource(CoreUiR.string.play),
                icon = Icons.Rounded.PlayArrow,
                enabled = enabled,
                onClick = onPlay,
            ),
        secondary =
            listOf(
                GroupAction(
                    label = stringResource(R.string.collection_edit_all),
                    icon = Icons.Rounded.Edit,
                    enabled = enabled,
                    onClick = onEditAll,
                ),
                GroupAction(
                    label = stringResource(CoreUiR.string.lyrics_find),
                    icon = Icons.Rounded.Lyrics,
                    labeled = false,
                    enabled = enabled,
                    onClick = onFindLyrics,
                ),
                GroupAction(
                    label = stringResource(CoreUiR.string.shuffle),
                    icon = Icons.Rounded.Shuffle,
                    labeled = false,
                    enabled = enabled,
                    onClick = onShuffle,
                ),
            ),
        modifier = modifier.widthIn(max = ActionsMaxWidth),
    )
}

@Composable
private fun CollectionArtwork(header: CollectionHeaderData, size: Dp, iconSize: Dp) {
    when (header.type) {
        CollectionType.Album ->
            ArtworkImage(
                model = header.artwork,
                contentDescription = null,
                modifier = Modifier.size(size),
                shape = MaterialTheme.shapes.extraLarge,
            )

        CollectionType.Artist ->
            if (header.collageCovers.isEmpty()) {
                Box(Modifier.size(size), contentAlignment = Alignment.Center) {
                    ShapedIcon(Icons.Rounded.Person, size = iconSize)
                }
            } else {
                ArtistPicture(
                    artwork = header.artwork,
                    covers = header.collageCovers,
                    modifier = Modifier.size(size),
                )
            }

        CollectionType.Folder ->
            if (header.collageCovers.isEmpty()) {
                Box(Modifier.size(size), contentAlignment = Alignment.Center) {
                    ShapedIcon(Icons.Rounded.FolderOpen, size = iconSize)
                }
            } else {
                CoverCollage(
                    covers = header.collageCovers,
                    modifier = Modifier.size(size),
                    shape = MaterialTheme.shapes.extraLarge,
                )
            }
    }
}

@Composable
private fun ArtistPicture(artwork: String?, covers: List<String>, modifier: Modifier = Modifier) {
    if (!ExpressiveShapes.isPictureClipSmooth) {
        if (covers.size > 1) {
            CoverCollage(covers = covers, modifier = modifier, shape = CircleShape)
        } else {
            ArtworkImage(
                model = artwork,
                contentDescription = null,
                modifier = modifier,
                shape = CircleShape,
            )
        }
        return
    }
    val circle = remember { PolygonShape.circle() }
    val cookie = remember { ExpressiveShapes.cookie(12) }
    val shape = rememberEntranceMorph(circle, cookie)
    val clipped = modifier.clipMorphing(shape)
    if (covers.size > 1) {
        CoverCollage(covers = covers, modifier = clipped, shape = RectangleShape)
    } else {
        ArtworkImage(
            model = artwork,
            contentDescription = null,
            modifier = clipped,
            shape = RectangleShape,
        )
    }
}

private fun Modifier.heroTint(topColor: Color): Modifier = drawWithCache {
    val brush = Brush.verticalGradient(listOf(topColor, Color.Transparent))
    onDrawBehind { drawRect(brush) }
}

private const val HeroTintAlpha = 0.26f
private val PortraitArtworkSize = 216.dp
private val WideArtworkSize = 240.dp
private val CompactArtworkSize = 112.dp
private val DefaultBadgeSize = 148.dp
private val CompactBadgeSize = 96.dp
private val ActionsMaxWidth = 460.dp
