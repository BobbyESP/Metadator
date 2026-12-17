/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.library

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.PolygonShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.bobbyesp.metadator.core.designsystem.component.ShapedIcon
import com.bobbyesp.metadator.core.designsystem.component.sidesOf
import com.bobbyesp.metadator.core.designsystem.theme.ExpressiveShapes
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.core.designsystem.theme.clipMorphing
import com.bobbyesp.metadator.core.designsystem.theme.rememberEntranceMorph
import com.bobbyesp.metadator.core.model.CollectionType
import com.bobbyesp.metadator.core.navigation.motion.isDestinationSettled
import com.bobbyesp.metadator.core.navigation.motion.overSharedElements
import com.bobbyesp.metadator.core.ui.R as CoreUiR
import com.bobbyesp.metadator.core.ui.component.ArtworkImage

/**
 * The top of a collection page. An album's cover fills it edge to edge, while an artist's picture
 * and a folder's badge sit on a block of the page's accent color. The title lies over the bottom,
 * where the image fades into the page.
 *
 * @param fadeTo the color the image fades into, which the page's wash starts from.
 * @param offset how far the list has scrolled the header, in pixels, read while drawing.
 */
@Composable
internal fun CollectionHero(
    header: CollectionHeaderData,
    height: Dp,
    topInset: Dp,
    offset: () -> Float,
    fadeTo: Color,
    modifier: Modifier = Modifier,
) {
    val fade =
        remember(fadeTo) {
            Brush.verticalGradient(
                0.25f to fadeTo.copy(alpha = 0f),
                0.8f to fadeTo.copy(alpha = 0.92f),
                1f to fadeTo,
            )
        }
    Box(modifier.fillMaxWidth().height(height).clipToBounds()) {
        when (header.type) {
            CollectionType.Album ->
                ArtworkImage(
                    model = header.artwork,
                    contentDescription = null,
                    modifier =
                        Modifier.sharedCoverUnlessLeaving(header.coverKey)
                            .fillMaxSize()
                            .heroParallax(offset),
                    shape = RectangleShape,
                    cacheKey = header.coverKey,
                )

            CollectionType.Artist,
            CollectionType.Folder ->
                Box(
                    Modifier.fillMaxSize()
                        .background(
                            if (header.type == CollectionType.Folder) {
                                MaterialTheme.colorScheme.surfaceContainerHigh
                            } else {
                                MaterialTheme.colorScheme.primaryContainer
                            }
                        )
                        .heroParallax(offset)
                ) {
                    val picture =
                        (height - topInset - TopBarRow - TitleRoom).coerceIn(
                            MinPicture,
                            MaxPicture,
                        )
                    Box(
                        Modifier.align(Alignment.TopCenter)
                            .padding(top = topInset + TopBarRow)
                            .size(picture),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (header.type == CollectionType.Artist) {
                            ArtistPicture(
                                header,
                                Modifier.fillMaxSize(),
                            )
                        } else {
                            ShapedIcon(Icons.Rounded.FolderOpen, size = minOf(picture, FolderBadge))
                        }
                    }
                }
        }
        Box(Modifier.matchParentSize().overSharedElements().background(fade))
        Column(
            Modifier.align(Alignment.BottomStart)
                .overSharedElements()
                .heroTitle(offset, with(LocalDensity.current) { height.toPx() })
                .fillMaxWidth()
                .padding(horizontal = Spacing.screen)
                .padding(bottom = Spacing.small)
        ) {
            Text(
                header.title,
                style = MaterialTheme.typography.displaySmall,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            val subtitle =
                listOfNotNull(
                        header.subtitle,
                        header.songs
                            .takeIf { it > 0 }
                            ?.let { pluralStringResource(R.plurals.song_count, it, it) },
                    )
                    .joinToString(" · ")
            if (subtitle.isNotEmpty()) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * Back button over the header that grows into a plain bar with the title once the header has
 * scrolled away. [progress] goes from 0 to 1 and is read while drawing.
 */
@Composable
internal fun CollectionTopBar(
    title: String,
    padding: PaddingValues,
    progress: () -> Float,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val color = MaterialTheme.colorScheme.surfaceContainer
    Row(
        modifier
            .fillMaxWidth()
            .drawBehind { drawRect(color, alpha = progress()) }
            .padding(top = padding.calculateTopPadding())
            .sidesOf(padding)
            .height(TopBarRow)
            .padding(horizontal = Spacing.small),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FilledTonalIconButton(onClick = onBack, shapes = IconButtonDefaults.shapes()) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(CoreUiR.string.back))
        }
        Text(
            title,
            style = MaterialTheme.typography.titleLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier =
                Modifier.weight(1f).padding(horizontal = Spacing.medium).graphicsLayer {
                    alpha = progress()
                },
        )
    }
}

/**
 * An artist's picture, morphing from a circle into a cookie shape to set artist pages apart from
 * albums. Falls back to a plain circle when smooth polygon clipping is unavailable.
 */
@Composable
private fun ArtistPicture(header: CollectionHeaderData, modifier: Modifier) {
    if (!ExpressiveShapes.isPictureClipSmooth) {
        ArtworkImage(
            header.artwork,
            contentDescription = null,
            modifier = modifier,
            shape = CircleShape,
            cacheKey = header.coverKey,
        )
        return
    }
    val circle = remember { PolygonShape.circle() }
    val cookie = remember { ExpressiveShapes.cookie(12) }
    // The morph waits for the page to arrive so it does not run under the shared cover.
    val shape = rememberEntranceMorph(circle, cookie, enabled = isDestinationSettled())
    ArtworkImage(
        header.artwork,
        contentDescription = null,
        modifier = modifier.clipMorphing(shape),
        shape = RectangleShape,
        cacheKey = header.coverKey,
    )
}

internal val TopBarRow = 64.dp
private val TitleRoom = 120.dp
private val FolderBadge = 180.dp
private val MinPicture = 140.dp
private val MaxPicture = 300.dp
