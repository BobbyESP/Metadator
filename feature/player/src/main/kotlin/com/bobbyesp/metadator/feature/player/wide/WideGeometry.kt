/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.player.wide

import androidx.compose.ui.util.lerp
import com.bobbyesp.metadator.core.model.ImmersiveLyricsInfo
import com.bobbyesp.metadator.feature.player.components.CoverArcLift
import com.bobbyesp.metadator.feature.player.components.arcBow
import kotlin.math.roundToInt

/*
 * Where the pieces of the wide player go, as plain arithmetic on sizes in pixels, so that it can be
 * tested without laying anything out. `p` is how far into full screen the player is, from 0 to 1.
 */

/** The sizes the song column is laid out from. */
internal data class SongColumnMetrics(
    val width: Int,
    val height: Int,
    val topBarHeight: Int,
    val textWidth: Int,
    val textHeight: Int,
    val controlsWidth: Int,
    /** 0 where there are no controls under the cover. */
    val controlsHeight: Int,
    val gap: Int,
    val bottomPad: Int,
    val verticalBreath: Int,
    val maxWidth: Int,
    val sideMaxWidth: Int,
    val topBarSlide: Int,
    val controlsSlide: Int,
)

/** Where the header above full-screen lyrics keeps room for the cover and the name. */
internal data class HeaderSlot(
    val thumbX: Int,
    val thumbY: Int,
    val thumbSize: Int,
    val nameX: Int,
    val nameCenterY: Int,
)

internal data class SongColumnPlacement(
    val topBarY: Int,
    val coverX: Int,
    val coverY: Int,
    val coverSide: Int,
    val textX: Int,
    val textY: Int,
    /** How much smaller than measured the name is drawn, from its start and top. */
    val textScale: Float,
    val controlsX: Int,
    val controlsY: Int,
)

/** How wide the name and the controls are laid out, which narrows in the side layout. */
internal fun songColumnInnerWidth(
    width: Int,
    maxWidth: Int,
    sideMaxWidth: Int,
    info: ImmersiveLyricsInfo,
    p: Float,
): Int {
    val normal = minOf(width, maxWidth)
    return if (info == ImmersiveLyricsInfo.Side) lerp(normal, minOf(width, sideMaxWidth), p)
    else normal
}

/**
 * Where everything in the song column goes.
 * - Split, the cover is as large as fits over the name and the controls, all centered.
 * - [ImmersiveLyricsInfo.Side] grows the cover and the name into the middle of the column as the
 *   rest goes.
 * - [ImmersiveLyricsInfo.Top] takes the cover and the name into [slot], the header's, shrinking the
 *   name by [nameScale].
 * - [ImmersiveLyricsInfo.Hidden] leaves the column as it is, since all of it goes.
 */
internal fun songColumnPlacement(
    m: SongColumnMetrics,
    info: ImmersiveLyricsInfo,
    p: Float,
    slot: HeaderSlot?,
    nameScale: Float,
): SongColumnPlacement {
    val side = info == ImmersiveLyricsInfo.Side
    val top = info == ImmersiveLyricsInfo.Top && slot != null
    val normalInner = minOf(m.width, m.maxWidth)
    val sideInner = minOf(m.width, m.sideMaxWidth)

    val normalAvail = (m.height - m.topBarHeight - m.bottomPad).coerceAtLeast(0)
    val controlsBlock = if (m.controlsHeight > 0) m.controlsHeight + m.gap else 0
    val normalCoverSide =
        minOf(
            normalInner,
            (normalAvail - m.textHeight - m.gap - controlsBlock).coerceAtLeast(0),
        )
    val normalGroup = normalCoverSide + m.gap + m.textHeight + controlsBlock
    val normalCoverY = m.topBarHeight + ((normalAvail - normalGroup) / 2).coerceAtLeast(0)
    val normalCoverX = (m.width - normalCoverSide) / 2
    val normalTextY = normalCoverY + normalCoverSide + m.gap
    val normalTextX = (m.width - m.textWidth) / 2

    val chromeAway = side || top
    val topBarY = if (chromeAway) (-m.topBarSlide * p).roundToInt() else 0
    val controlsShift = if (chromeAway) (m.controlsSlide * p).roundToInt() else 0

    return when {
        side -> {
            val sideCoverSide =
                minOf(
                    sideInner,
                    (m.height - m.verticalBreath * 2 - m.textHeight - m.gap).coerceAtLeast(0),
                )
            val sideCoverY =
                ((m.height - (sideCoverSide + m.gap + m.textHeight)) / 2).coerceAtLeast(
                    m.verticalBreath
                )
            val coverSide = lerp(normalCoverSide, sideCoverSide, p).coerceAtLeast(0)
            val coverY = lerp(normalCoverY, sideCoverY, p)
            val textY = coverY + coverSide + m.gap
            SongColumnPlacement(
                topBarY = topBarY,
                coverX = (m.width - coverSide) / 2,
                coverY = coverY,
                coverSide = coverSide,
                textX = normalTextX,
                textY = textY,
                textScale = 1f,
                controlsX = (m.width - m.controlsWidth) / 2,
                controlsY = textY + m.textHeight + m.gap + controlsShift,
            )
        }
        top -> {
            slot!!
            val textScale = lerp(1f, nameScale, p)
            val slotTextY = slot.nameCenterY - (m.textHeight * nameScale / 2f).roundToInt()
            val bow =
                arcBow(
                    dx =
                        (slot.thumbX + slot.thumbSize / 2f) - (normalCoverX + normalCoverSide / 2f),
                    dy =
                        (slot.thumbY + slot.thumbSize / 2f) - (normalCoverY + normalCoverSide / 2f),
                    fraction = p,
                    lift = CoverArcLift,
                )
            SongColumnPlacement(
                topBarY = topBarY,
                coverX = lerp(normalCoverX, slot.thumbX, p) + bow.x.roundToInt(),
                coverY = lerp(normalCoverY, slot.thumbY, p) + bow.y.roundToInt(),
                coverSide = lerp(normalCoverSide, slot.thumbSize, p).coerceAtLeast(0),
                textX = lerp(normalTextX, slot.nameX, p),
                textY = lerp(normalTextY, slotTextY, p),
                textScale = textScale,
                controlsX = (m.width - m.controlsWidth) / 2,
                controlsY = normalTextY + m.textHeight + m.gap + controlsShift,
            )
        }
        else ->
            SongColumnPlacement(
                topBarY = topBarY,
                coverX = normalCoverX,
                coverY = normalCoverY,
                coverSide = normalCoverSide,
                textX = normalTextX,
                textY = normalTextY,
                textScale = 1f,
                controlsX = (m.width - m.controlsWidth) / 2,
                controlsY = normalTextY + m.textHeight + m.gap + controlsShift,
            )
    }
}

/** Where the header's cover and name are, from where the header is and how tall it is. */
internal fun headerSlot(
    headerX: Int,
    headerY: Int,
    headerHeight: Int,
    paddingStart: Int,
    paddingVertical: Int,
    thumbSize: Int,
    nameGap: Int,
): HeaderSlot {
    val rowTop = headerY + paddingVertical
    val rowHeight = (headerHeight - paddingVertical * 2).coerceAtLeast(thumbSize)
    val thumbX = headerX + paddingStart
    return HeaderSlot(
        thumbX = thumbX,
        thumbY = rowTop + (rowHeight - thumbSize) / 2,
        thumbSize = thumbSize,
        nameX = thumbX + thumbSize + nameGap,
        nameCenterY = rowTop + rowHeight / 2,
    )
}

/** The two columns' widths and where they start, split or on the way to full screen. */
internal data class PanePlacement(
    val songWidth: Int,
    val songX: Int,
    val sideWidth: Int,
    val sideX: Int,
)

internal fun panePlacement(
    totalWidth: Int,
    gap: Int,
    info: ImmersiveLyricsInfo,
    compact: Boolean,
    p: Float,
): PanePlacement {
    val splitSong = ((totalWidth - gap) * SONG_COLUMN_WEIGHT).roundToInt().coerceAtLeast(0)
    val splitSide = (totalWidth - gap - splitSong).coerceAtLeast(0)
    return when (info) {
        ImmersiveLyricsInfo.Side -> {
            val weight = if (compact) COMPACT_SIDE_SONG_WEIGHT else SIDE_SONG_WEIGHT
            val target = ((totalWidth - gap) * weight).roundToInt().coerceAtLeast(0)
            val song = lerp(splitSong, target, p).coerceAtLeast(0)
            PanePlacement(
                songWidth = song,
                songX = 0,
                sideWidth = (totalWidth - gap - song).coerceAtLeast(0),
                sideX = song + gap,
            )
        }
        // Keep the song column at its split width and placed so shared-element ties to the mini
        // bar stay valid while the lyrics pane expands over it.
        ImmersiveLyricsInfo.Top,
        ImmersiveLyricsInfo.Hidden ->
            PanePlacement(
                songWidth = splitSong,
                songX =
                    if (info == ImmersiveLyricsInfo.Hidden) {
                        (-splitSong * SONG_EXIT_SLIDE_FRACTION * p).roundToInt()
                    } else {
                        0
                    },
                sideWidth = lerp(splitSide, totalWidth, p).coerceAtLeast(0),
                sideX = lerp(splitSong + gap, 0, p),
            )
    }
}

private const val SONG_COLUMN_WEIGHT = 0.42f
private const val SIDE_SONG_WEIGHT = 0.38f
private const val COMPACT_SIDE_SONG_WEIGHT = 0.36f
private const val SONG_EXIT_SLIDE_FRACTION = 0.28f
