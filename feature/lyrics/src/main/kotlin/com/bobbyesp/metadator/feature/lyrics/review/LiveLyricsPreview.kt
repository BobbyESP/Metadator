/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.lyrics.review

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.bobbyesp.metadator.core.designsystem.component.surface.PlaceholderCard
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.core.model.ItemKey
import com.bobbyesp.metadator.feature.lyrics.R
import com.bobbyesp.metadator.feature.lyrics.components.PreviewPlaybackClock
import com.bobbyesp.metadator.feature.lyrics.components.TabularNumbers
import com.bobbyesp.metadator.feature.lyrics.components.formatCentiseconds
import com.bobbyesp.metadator.lyrics.api.SongLyrics
import com.bobbyesp.metadator.lyrics.api.TimedLine

/**
 * Interactive karaoke & line-synced preview driven by [PreviewPlaybackClock] in the draw phase so
 * word-by-word sweeps run smoothly with zero per-frame recompositions.
 */
@Composable
internal fun LiveLyricsPreview(
    songLyrics: SongLyrics?,
    clock: PreviewPlaybackClock,
    onSeek: (Long) -> Unit,
    bottomClearance: Dp,
    modifier: Modifier = Modifier,
) {
    when (songLyrics) {
        null -> {
            Box(
                modifier.fillMaxSize().padding(Spacing.screen),
                contentAlignment = Alignment.Center,
            ) {
                PlaceholderCard(
                    title = stringResource(R.string.preview_empty_title),
                    description = stringResource(R.string.preview_empty_desc),
                    icon = Icons.Rounded.Lyrics,
                )
            }
        }

        is SongLyrics.Plain -> {
            Box(
                modifier =
                    modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(
                            start = Spacing.screen,
                            end = Spacing.screen,
                            top = Spacing.large,
                            bottom = bottomClearance,
                        )
            ) {
                Text(
                    songLyrics.text,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }

        is SongLyrics.Synced -> {
            val lines = songLyrics.lines
            val activeIndex by
                remember(lines, clock) {
                    derivedStateOf {
                        val t = clock.positionMs
                        lines.indexOfLast { it.startMs <= t && t < it.endMs }.takeIf { it >= 0 }
                            ?: lines.indexOfLast { it.startMs <= t }
                    }
                }
            val listState = rememberLazyListState()
            LaunchedEffect(activeIndex) {
                if (activeIndex in lines.indices) {
                    listState.animateScrollToItem((activeIndex - 1).coerceAtLeast(0))
                }
            }

            LazyColumn(
                state = listState,
                modifier = modifier.fillMaxSize(),
                contentPadding =
                    PaddingValues(
                        start = Spacing.screen,
                        end = Spacing.screen,
                        top = Spacing.large,
                        bottom = bottomClearance,
                    ),
                verticalArrangement = Arrangement.spacedBy(Spacing.small),
            ) {
                itemsIndexed(
                    items = lines,
                    key = { index, line ->
                        ItemKey.of("preview-line", index.toString(), line.startMs.toString())
                    },
                    contentType = { _, _ -> "preview-line" },
                ) { index, line ->
                    val active = index == activeIndex
                    PreviewLyricLineRow(
                        line = line,
                        active = active,
                        clock = clock,
                        onClick = { onSeek(line.startMs) },
                    )
                }
            }
        }
    }
}

@Composable
private fun PreviewLyricLineRow(
    line: TimedLine,
    active: Boolean,
    clock: PreviewPlaybackClock,
    onClick: () -> Unit,
) {
    val palette = rememberPreviewLyricsPalette()
    val scratch = remember(palette.dark) { PreviewSweepScratch(palette.dark) }
    val measurer = rememberTextMeasurer()
    var layout by remember(line.text, active) { mutableStateOf<TextLayoutResult?>(null) }
    val colors = MaterialTheme.colorScheme
    val cardColor =
        if (active) {
            lerp(
                colors.surfaceContainerHigh,
                colors.primaryContainer,
                if (palette.dark) 0.28f else 0.35f,
            )
        } else {
            colors.surfaceContainerLow
        }

    Surface(
        shape = MaterialTheme.shapes.large,
        color = cardColor,
        border = if (active) BorderStroke(1.dp, colors.primary.copy(alpha = 0.32f)) else null,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(Spacing.large),
            verticalArrangement = Arrangement.spacedBy(Spacing.extraSmall),
        ) {
            Text(
                formatCentiseconds(line.startMs),
                style = MaterialTheme.typography.labelMedium.merge(TabularNumbers),
                color = if (active) colors.primary else colors.onSurfaceVariant,
            )
            val baseStyle =
                MaterialTheme.typography.titleLargeEmphasized.copy(
                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                )
            if (!active) {
                Text(
                    line.text,
                    style = baseStyle,
                    color = palette.dim,
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                Text(
                    line.text,
                    style = baseStyle,
                    color = Color.Transparent,
                    onTextLayout = {
                        scratch.rowLayouts.prepare(it, baseStyle, measurer)
                        layout = it
                    },
                    modifier =
                        Modifier.fillMaxWidth().drawWithContent {
                            val textLayout = layout
                            if (textLayout == null) {
                                drawContent()
                                return@drawWithContent
                            }
                            if (line.words.isEmpty()) {
                                drawActiveLineGlow(textLayout, palette, scratch)
                            } else {
                                drawWordSyncedPreview(
                                    layout = textLayout,
                                    words = line.words,
                                    positionMs = clock.positionMs,
                                    palette = palette,
                                    scratch = scratch,
                                )
                            }
                        },
                )
            }
        }
    }
}
