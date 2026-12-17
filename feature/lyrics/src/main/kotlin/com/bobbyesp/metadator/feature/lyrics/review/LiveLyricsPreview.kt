/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.lyrics.review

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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import com.bobbyesp.metadator.core.designsystem.component.surface.PlaceholderCard
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.core.model.ItemKey
import com.bobbyesp.metadator.feature.lyrics.R
import com.bobbyesp.metadator.feature.lyrics.components.PreviewPlaybackClock
import com.bobbyesp.metadator.feature.lyrics.components.TabularNumbers
import com.bobbyesp.metadator.feature.lyrics.components.formatCentiseconds
import com.bobbyesp.metadator.lyrics.api.SongLyrics
import com.bobbyesp.metadator.lyrics.api.TimedLine
import com.bobbyesp.metadator.lyrics.api.TimedWord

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
    val activeColor = MaterialTheme.colorScheme.primary
    val sungColor = MaterialTheme.colorScheme.onSurface
    val dimColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.42f)
    var layout by remember(line.text) { mutableStateOf<TextLayoutResult?>(null) }

    Surface(
        shape = MaterialTheme.shapes.large,
        color =
            if (active) MaterialTheme.colorScheme.surfaceContainerHigh
            else MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(Spacing.large),
            verticalArrangement = Arrangement.spacedBy(Spacing.extraSmall),
        ) {
            Text(
                formatCentiseconds(line.startMs),
                style = MaterialTheme.typography.labelMedium.merge(TabularNumbers),
                color =
                    if (active) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val baseStyle =
                MaterialTheme.typography.titleLargeEmphasized.copy(
                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                )
            if (line.words.isEmpty() || !active) {
                Text(
                    line.text,
                    style = baseStyle,
                    color = if (active) activeColor else dimColor,
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                Text(
                    line.text,
                    style = baseStyle,
                    color = dimColor,
                    onTextLayout = { layout = it },
                    modifier =
                        Modifier.fillMaxWidth()
                            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                            .drawWithContent {
                                drawContent()
                                val textLayout = layout ?: return@drawWithContent
                                val pos = clock.positionMs
                                drawWordSweepOverlay(
                                    words = line.words,
                                    positionMs = pos,
                                    layout = textLayout,
                                    activeColor = activeColor,
                                    sungColor = sungColor,
                                )
                            },
                )
            }
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawWordSweepOverlay(
    words: List<TimedWord>,
    positionMs: Long,
    layout: TextLayoutResult,
    activeColor: androidx.compose.ui.graphics.Color,
    sungColor: androidx.compose.ui.graphics.Color,
) {
    val maxIdx = layout.layoutInput.text.length
    words.forEach { word ->
        if (positionMs < word.startMs) return@forEach
        val startChar = word.start.coerceIn(0, maxIdx)
        val endChar = word.end.coerceIn(startChar, maxIdx)
        if (endChar <= startChar) return@forEach

        val progress =
            if (positionMs >= word.endMs || word.endMs <= word.startMs) 1f
            else
                ((positionMs - word.startMs).toFloat() / (word.endMs - word.startMs)).coerceIn(
                    0f,
                    1f,
                )

        val startLine = layout.getLineForOffset(startChar)
        val endLine = layout.getLineForOffset((endChar - 1).coerceAtLeast(startChar))
        for (lineIdx in startLine..endLine) {
            val lineStart = if (lineIdx == startLine) startChar else layout.getLineStart(lineIdx)
            val lineEnd =
                if (lineIdx == endLine) endChar
                else layout.getLineEnd(lineIdx, visibleEnd = true).coerceAtMost(endChar)
            if (lineEnd <= lineStart) continue
            val left = layout.getHorizontalPosition(lineStart, usePrimaryDirection = true)
            val right = layout.getHorizontalPosition(lineEnd, usePrimaryDirection = true)
            val top = layout.getLineTop(lineIdx)
            val bottom = layout.getLineBottom(lineIdx)
            val rect =
                Rect(
                    left = minOf(left, right),
                    top = top,
                    right = maxOf(left, right),
                    bottom = bottom,
                )
            val sweepRight = rect.left + rect.width * progress
            clipRect(rect.left, rect.top, sweepRight, rect.bottom) {
                drawRect(
                    color = if (progress >= 1f) sungColor else activeColor,
                    blendMode = BlendMode.SrcIn,
                )
            }
        }
    }
}
