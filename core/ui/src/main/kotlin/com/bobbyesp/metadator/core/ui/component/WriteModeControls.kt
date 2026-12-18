/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.ui.component

import android.text.format.Formatter
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ListItemColors
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.bobbyesp.metadator.core.designsystem.component.input.GroupedItemDefaults
import com.bobbyesp.metadator.core.designsystem.component.input.RadioItem
import com.bobbyesp.metadator.core.designsystem.theme.GroupShapes
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.core.model.WriteCacheRecommendation
import com.bobbyesp.metadator.core.model.WriteCacheZone
import com.bobbyesp.metadator.core.model.WriteMode
import com.bobbyesp.metadator.core.ui.R
import kotlin.math.roundToInt

/**
 * Plain-language radio choices for picking between [WriteMode.Safe] and [WriteMode.Fast]. Shared by
 * Settings and the first-time batch write-mode guide.
 */
@Composable
fun WriteModeChoices(
    mode: WriteMode,
    onSelect: (WriteMode) -> Unit,
    modifier: Modifier = Modifier,
    colors: ListItemColors = GroupedItemDefaults.colors(),
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
    ) {
        RadioItem(
            title = stringResource(R.string.write_mode_safe),
            supportingText = stringResource(R.string.write_mode_safe_description),
            selected = mode == WriteMode.Safe,
            onClick = { onSelect(WriteMode.Safe) },
            shapes = GroupShapes.listItemShapes(0, 2),
            colors = colors,
        )
        RadioItem(
            title = stringResource(R.string.write_mode_fast),
            supportingText = stringResource(R.string.write_mode_fast_description),
            selected = mode == WriteMode.Fast,
            onClick = { onSelect(WriteMode.Fast) },
            shapes = GroupShapes.listItemShapes(1, 2),
            colors = colors,
        )
    }
}

/**
 * Safety cache size selector with a library-aware three-zone bar (red, yellow, green) showing how
 * the chosen limit balances temporary storage against repeated cache deletions during batches.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WriteCacheLimitCard(
    limitMb: Int,
    recommendation: WriteCacheRecommendation,
    onLimitChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    usedBytes: Long? = null,
    onClearCache: (() -> Unit)? = null,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
) {
    val clamped = limitMb.coerceIn(recommendation.minMb, recommendation.maxMb)
    var displayedMb by remember(clamped) { mutableIntStateOf(clamped) }
    val zone = recommendation.zoneFor(displayedMb)
    val steps =
        ((recommendation.maxMb - recommendation.minMb) / WriteCacheRecommendation.STEP_MB - 1)
            .coerceAtLeast(0)
    val context = LocalContext.current

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.largeIncreased,
        color = containerColor,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(Spacing.large),
            verticalArrangement = Arrangement.spacedBy(Spacing.small),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(R.string.write_cache_limit_title),
                    style = MaterialTheme.typography.titleMedium,
                )
                val badgeColor = zoneColor(zone)
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = badgeColor.copy(alpha = 0.14f),
                    contentColor = badgeColor,
                ) {
                    Text(
                        stringResource(R.string.write_cache_mb, displayedMb),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier =
                            Modifier.padding(
                                horizontal = Spacing.small,
                                vertical = Spacing.extraSmall,
                            ),
                    )
                }
            }

            Text(
                stringResource(R.string.write_cache_recommended, recommendation.recommendedMb),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            val span = (recommendation.maxMb - recommendation.minMb).coerceAtLeast(1)
            val fraction = ((displayedMb - recommendation.minMb).toFloat() / span).coerceIn(0f, 1f)
            val sliderState = rememberSliderState(steps = steps)
            LaunchedEffect(fraction, sliderState.isDragging) {
                if (!sliderState.isDragging) sliderState.value = fraction
            }
            Slider(
                state = sliderState,
                onValueChange = { raw ->
                    sliderState.value = raw
                    val mb = recommendation.minMb + raw * span
                    val stepped =
                        (mb / WriteCacheRecommendation.STEP_MB).roundToInt() *
                            WriteCacheRecommendation.STEP_MB
                    displayedMb = stepped.coerceIn(recommendation.minMb, recommendation.maxMb)
                },
                onValueChangeFinished = {
                    if (displayedMb != clamped) onLimitChange(displayedMb)
                },
                modifier = Modifier.fillMaxWidth(),
            )

            WriteCacheZoneBar(
                limitMb = displayedMb,
                recommendation = recommendation,
                modifier = Modifier.fillMaxWidth(),
            )

            Text(
                stringResource(
                    when (zone) {
                        WriteCacheZone.Low -> R.string.write_cache_zone_low
                        WriteCacheZone.Moderate -> R.string.write_cache_zone_moderate
                        WriteCacheZone.Recommended -> R.string.write_cache_zone_recommended
                    }
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (usedBytes != null) {
                val formattedUsed =
                    remember(context, usedBytes) {
                        Formatter.formatShortFileSize(context, usedBytes)
                    }
                Text(
                    stringResource(R.string.write_cache_used, formattedUsed),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            val showRecommend = displayedMb != recommendation.recommendedMb
            val showClear = onClearCache != null && usedBytes != null && usedBytes > 0L
            if (showRecommend || showClear) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(Spacing.small),
                    verticalArrangement = Arrangement.spacedBy(Spacing.extraSmall),
                ) {
                    if (showRecommend) {
                        TextButton(
                            onClick = {
                                displayedMb = recommendation.recommendedMb
                                onLimitChange(recommendation.recommendedMb)
                            }
                        ) {
                            Text(
                                stringResource(
                                    R.string.write_cache_use_recommended,
                                    recommendation.recommendedMb,
                                )
                            )
                        }
                    }
                    if (showClear) {
                        TextButton(onClick = onClearCache) {
                            Text(stringResource(R.string.write_cache_clear))
                        }
                    }
                }
            }
        }
    }
}

/** Three-segment bar (red, yellow, green) with a live indicator marker at [limitMb]. */
@Composable
private fun WriteCacheZoneBar(
    limitMb: Int,
    recommendation: WriteCacheRecommendation,
    modifier: Modifier = Modifier,
) {
    val red = CacheRed
    val yellow = CacheYellow
    val green = CacheGreen
    val marker = MaterialTheme.colorScheme.onSurface
    val yellowStart = recommendation.fractionOf(recommendation.yellowThresholdMb)
    val greenStart = recommendation.fractionOf(recommendation.recommendedMb)
    val current = recommendation.fractionOf(limitMb)

    Canvas(modifier.height(14.dp)) {
        val barHeight = 6.dp.toPx()
        val top = (size.height - barHeight) / 2f
        val gap = 2.dp.toPx()
        val radius = CornerRadius(barHeight / 2f, barHeight / 2f)

        val redEnd = (size.width * yellowStart).coerceAtLeast(0f)
        val yellowEnd = (size.width * greenStart).coerceAtLeast(redEnd)

        if (redEnd > gap) {
            drawRoundRect(
                color = red,
                topLeft = Offset(0f, top),
                size = Size((redEnd - gap).coerceAtLeast(0f), barHeight),
                cornerRadius = radius,
            )
        }
        if (yellowEnd - redEnd > gap) {
            drawRoundRect(
                color = yellow,
                topLeft = Offset(redEnd + gap / 2f, top),
                size = Size((yellowEnd - redEnd - gap).coerceAtLeast(0f), barHeight),
                cornerRadius = radius,
            )
        }
        if (size.width - yellowEnd > gap) {
            drawRoundRect(
                color = green,
                topLeft = Offset(yellowEnd + gap / 2f, top),
                size = Size((size.width - yellowEnd - gap / 2f).coerceAtLeast(0f), barHeight),
                cornerRadius = radius,
            )
        }

        val markerWidth = 3.dp.toPx()
        val markerX =
            (size.width * current).coerceIn(markerWidth / 2f, size.width - markerWidth / 2f)
        drawRoundRect(
            color = marker,
            topLeft = Offset(markerX - markerWidth / 2f, 0f),
            size = Size(markerWidth, size.height),
            cornerRadius = CornerRadius(markerWidth / 2f, markerWidth / 2f),
        )
    }
}

@Composable
private fun zoneColor(zone: WriteCacheZone): Color =
    when (zone) {
        WriteCacheZone.Low -> CacheRed
        WriteCacheZone.Moderate -> CacheYellow
        WriteCacheZone.Recommended -> CacheGreen
    }

private val CacheRed = Color(0xFFD32F2F)
private val CacheYellow = Color(0xFFF9A825)
private val CacheGreen = Color(0xFF2E7D32)
