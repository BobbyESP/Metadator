/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.batch.lyrics

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.MusicOff
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.bobbyesp.metadator.core.designsystem.component.SectionHeader
import com.bobbyesp.metadator.core.designsystem.component.input.Choice
import com.bobbyesp.metadator.core.designsystem.component.input.ConnectedChoices
import com.bobbyesp.metadator.core.designsystem.component.input.LabelChip
import com.bobbyesp.metadator.core.designsystem.component.input.RadioItem
import com.bobbyesp.metadator.core.designsystem.component.input.SwitchItem
import com.bobbyesp.metadator.core.designsystem.component.readableWidth
import com.bobbyesp.metadator.core.designsystem.theme.GroupShapes
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.core.domain.lyrics.batch.LyricsOutcome
import com.bobbyesp.metadator.core.domain.lyrics.batch.LyricsScope
import com.bobbyesp.metadator.core.domain.lyrics.batch.LyricsSearchProgress
import com.bobbyesp.metadator.core.ui.component.CoverStack
import com.bobbyesp.metadator.feature.batch.BatchColumns
import com.bobbyesp.metadator.feature.batch.BatchLayout
import com.bobbyesp.metadator.feature.batch.R
import com.bobbyesp.metadator.feature.batch.tools.label

/** Shows stacked album covers and counts of existing synced, plain, and missing lyrics. */
@Composable
internal fun LyricsHeader(state: LyricsBatchState, coverSize: Dp, modifier: Modifier) {
    val overview = state.overview
    Column(
        modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Spacing.large),
    ) {
        CoverStack(overview.covers, size = coverSize)
        FlowRow(
            horizontalArrangement =
                Arrangement.spacedBy(Spacing.small, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(Spacing.small),
            modifier = Modifier.fillMaxWidth(),
        ) {
            if (overview.synced > 0) {
                LabelChip(
                    "${stringResource(R.string.lyrics_kind_synced)} · ${overview.synced}",
                    Icons.Rounded.Sync,
                )
            }
            if (overview.plain > 0) {
                LabelChip(
                    "${stringResource(R.string.lyrics_kind_plain)} · ${overview.plain}",
                    Icons.Rounded.Lyrics,
                )
            }
            if (overview.none > 0) {
                LabelChip(
                    "${stringResource(R.string.lyrics_kind_none)} · ${overview.none}",
                    Icons.Rounded.MusicOff,
                )
            }
        }
    }
}

private val LyricsScope.title: Int
    get() =
        when (this) {
            LyricsScope.WithoutLyrics -> R.string.lyrics_scope_without_lyrics
            LyricsScope.WithoutSynced -> R.string.lyrics_scope_without_synced
            LyricsScope.All -> R.string.lyrics_scope_all
        }

private val LyricsScope.description: Int
    get() =
        when (this) {
            LyricsScope.WithoutLyrics -> R.string.lyrics_scope_without_lyrics_description
            LyricsScope.WithoutSynced -> R.string.lyrics_scope_without_synced_description
            LyricsScope.All -> R.string.lyrics_scope_all_description
        }

/** Displays the privacy notice and scope controls before starting the lookup. */
@Composable
internal fun SetupCard(state: LyricsBatchState, onIntent: (LyricsBatchIntent) -> Unit) {
    Surface(
        shape = MaterialTheme.shapes.largeIncreased,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    ) {
        Row(
            Modifier.fillMaxWidth().padding(Spacing.large),
            horizontalArrangement = Arrangement.spacedBy(Spacing.medium),
        ) {
            Icon(Icons.Rounded.Shield, contentDescription = null)
            Text(
                stringResource(R.string.lyrics_batch_privacy, state.provider),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
    SectionHeader(stringResource(R.string.lyrics_scope_title))
    Column {
        Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
            LyricsScope.entries.forEachIndexed { index, scope ->
                RadioItem(
                    title = stringResource(scope.title),
                    supportingText = stringResource(scope.description),
                    selected = state.scope == scope,
                    onClick = { onIntent(LyricsBatchIntent.SetScope(scope)) },
                    shapes = GroupShapes.listItemShapes(index, LyricsScope.entries.size),
                )
            }
        }
        val motion = MaterialTheme.motionScheme
        AnimatedVisibility(
            visible = state.scope == LyricsScope.All,
            enter =
                expandVertically(motion.defaultSpatialSpec()) + fadeIn(motion.defaultEffectsSpec()),
            exit = shrinkVertically(motion.fastSpatialSpec()) + fadeOut(motion.fastEffectsSpec()),
        ) {
            SwitchItem(
                title = stringResource(R.string.lyrics_batch_replace_synced),
                supportingText = stringResource(R.string.lyrics_batch_replace_synced_description),
                icon = Icons.Rounded.Sync,
                checked = state.replaceSynced,
                onCheckedChange = { onIntent(LyricsBatchIntent.SetReplaceSynced(it)) },
                modifier = Modifier.padding(top = Spacing.medium),
            )
        }
    }
    val missingInfo = remember(state.targets) { state.targets.count { it.query == null } }
    if (missingInfo > 0) {
        Notice(pluralStringResource(R.plurals.lyrics_batch_missing_info, missingInfo, missingInfo))
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SearchCard(search: LyricsSearchProgress) {
    Surface(
        shape = MaterialTheme.shapes.largeIncreased,
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
    ) {
        Column(
            Modifier.fillMaxWidth().padding(Spacing.large),
            verticalArrangement = Arrangement.spacedBy(Spacing.medium),
        ) {
            Text(
                stringResource(R.string.lyrics_batch_progress, search.searched, search.toSearch),
                style = MaterialTheme.typography.headlineSmallEmphasized,
            )
            LinearWavyProgressIndicator(
                progress = { search.fraction },
                modifier = Modifier.fillMaxWidth(),
            )
            Counts(search)
        }
    }
}

/** Summarizes lookup results and lets the user filter the review list. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ReviewCard(
    search: LyricsSearchProgress,
    filter: LyricsFilter,
    onFilter: (LyricsFilter) -> Unit,
) {
    Surface(
        shape = MaterialTheme.shapes.largeIncreased,
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
    ) {
        Column(
            Modifier.fillMaxWidth().padding(Spacing.large),
            verticalArrangement = Arrangement.spacedBy(Spacing.medium),
        ) {
            Text(
                pluralStringResource(
                    R.plurals.lyrics_batch_found,
                    search.toSearch,
                    search.foundCount,
                    search.toSearch,
                ),
                style = MaterialTheme.typography.headlineSmallEmphasized,
            )
            Counts(search)
        }
    }
    ConnectedChoices(
        choices =
            listOf(
                Choice(
                    LyricsFilter.All,
                    stringResource(R.string.batch_filter_all),
                    Icons.Rounded.DoneAll,
                ),
                Choice(
                    LyricsFilter.Found,
                    stringResource(R.string.lyrics_filter_found),
                    Icons.Rounded.CheckCircle,
                ),
                Choice(
                    LyricsFilter.NotFound,
                    stringResource(R.string.lyrics_filter_rest),
                    Icons.Rounded.SearchOff,
                ),
            ),
        selected = filter,
        onSelect = onFilter,
        fill = true,
    )
    if (search.entries.any { it.outcome == LyricsOutcome.NotSearched }) {
        Notice(stringResource(R.string.lyrics_batch_stopped))
    }
}

/** Displays outcome count chips for all songs queried so far. */
@Composable
private fun Counts(search: LyricsSearchProgress) {
    val counts =
        remember(search) {
            var synced = 0
            var plain = 0
            var same = 0
            var missing = 0
            var failed = 0
            search.entries.forEach {
                when (it.outcome) {
                    LyricsOutcome.FoundSynced -> synced++
                    LyricsOutcome.FoundPlain -> plain++
                    LyricsOutcome.Unchanged -> same++
                    LyricsOutcome.NotFound,
                    LyricsOutcome.Instrumental,
                    LyricsOutcome.KeptSynced -> missing++
                    LyricsOutcome.Offline,
                    is LyricsOutcome.Failed -> failed++
                    else -> Unit
                }
            }
            listOf(synced, plain, same, missing, failed)
        }
    val (synced, plain, same, missing, failed) = counts
    if (counts.sum() == 0) return
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(Spacing.small),
        verticalArrangement = Arrangement.spacedBy(Spacing.small),
    ) {
        if (synced > 0) {
            LabelChip(
                "${stringResource(R.string.lyrics_kind_synced)} · $synced",
                Icons.Rounded.Sync,
            )
        }
        if (plain > 0) {
            LabelChip(
                "${stringResource(R.string.lyrics_kind_plain)} · $plain",
                Icons.Rounded.Lyrics,
            )
        }
        if (same > 0) {
            LabelChip(
                "${stringResource(R.string.lyrics_count_same)} · $same",
                Icons.Rounded.Check,
            )
        }
        if (missing > 0) {
            LabelChip(
                "${stringResource(R.string.lyrics_count_not_found)} · $missing",
                Icons.Rounded.SearchOff,
            )
        }
        if (failed > 0) {
            LabelChip(
                "${stringResource(R.string.lyrics_status_failed)} · $failed",
                Icons.Rounded.CloudOff,
            )
        }
    }
}

@Composable
internal fun Notice(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = Spacing.large),
    )
}

/** Arranges the stage status controls beside (or above) the scrollable song list. */
@Composable
internal fun LyricsContent(
    state: LyricsBatchState,
    layout: BatchLayout,
    onIntent: (LyricsBatchIntent) -> Unit,
    loadLyrics: suspend (Int) -> String?,
) {
    val stage = state.stage
    val reviewing = stage == LyricsStage.Review || stage == LyricsStage.Saving
    var filter by rememberSaveable { mutableStateOf(LyricsFilter.All) }
    var expanded by rememberSaveable { mutableStateOf<Int?>(null) }
    val search = if (stage == LyricsStage.Setup) state.plan else state.search
    val shown =
        remember(search, reviewing, filter) {
            search.entries.withIndex().filter { !reviewing || it.value.matches(filter) }
        }

    BatchColumns(
        layout = layout,
        lead = {
            item(key = "header", contentType = "header") {
                LyricsHeader(
                    state = state,
                    coverSize = if (layout.isTwoColumn) 160.dp else 200.dp,
                    modifier = Modifier.readableWidth().padding(vertical = Spacing.large),
                )
            }
            item(key = "stage", contentType = "stage") {
                val motion = MaterialTheme.motionScheme
                AnimatedContent(
                    targetState = if (reviewing) LyricsStage.Review else stage,
                    transitionSpec = {
                        fadeIn(motion.defaultEffectsSpec()) togetherWith
                            fadeOut(motion.fastEffectsSpec()) using
                            SizeTransform(clip = false) { _, _ -> motion.defaultSpatialSpec() }
                    },
                    modifier = Modifier.readableWidth(),
                    label = "LyricsStageCard",
                ) { shownStage ->
                    Column(verticalArrangement = Arrangement.spacedBy(Spacing.medium)) {
                        when (shownStage) {
                            LyricsStage.Setup -> SetupCard(state, onIntent)
                            LyricsStage.Searching -> SearchCard(state.search)
                            else ->
                                ReviewCard(
                                    search = state.search,
                                    filter = filter,
                                    onFilter = { filter = it },
                                )
                        }
                    }
                }
            }
        },
        main = {
            songs(
                state = state,
                shown = shown,
                reviewing = reviewing,
                expanded = expanded,
                onExpand = { expanded = if (expanded == it) null else it },
                onIntent = onIntent,
                loadLyrics = loadLyrics,
            )
        },
    )
}
