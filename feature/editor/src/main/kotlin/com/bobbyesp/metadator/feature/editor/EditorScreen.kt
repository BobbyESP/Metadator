/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.editor

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import com.bobbyesp.metadator.core.designsystem.blur.BlurDefaults
import com.bobbyesp.metadator.core.designsystem.blur.blurBehindDialogProperties
import com.bobbyesp.metadator.core.designsystem.blur.blurHalo
import com.bobbyesp.metadator.core.designsystem.blur.blurSource
import com.bobbyesp.metadator.core.designsystem.blur.rememberBlurSource
import com.bobbyesp.metadator.core.designsystem.component.LoadingScreen
import com.bobbyesp.metadator.core.designsystem.component.SectionHeader
import com.bobbyesp.metadator.core.designsystem.component.input.isShortcut
import com.bobbyesp.metadator.core.designsystem.component.readableWidth
import com.bobbyesp.metadator.core.designsystem.component.sidesOf
import com.bobbyesp.metadator.core.designsystem.component.surface.FloatingActionToolbarDefaults
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.core.ui.R as CoreUiR
import com.bobbyesp.metadator.core.ui.picker.rememberPickerLaunch
import com.bobbyesp.metadator.core.ui.snackbar.bottomControl
import com.bobbyesp.metadator.feature.editor.components.CoverCard
import com.bobbyesp.metadator.feature.editor.components.FileInfoCard
import com.bobbyesp.metadator.feature.editor.components.LyricsSummary
import com.bobbyesp.metadator.feature.editor.fields.EditorProblem
import com.bobbyesp.metadator.feature.editor.fields.fields
import com.bobbyesp.metadator.tags.api.model.TagField

/** Ordered fields shown in each editor section. */
internal val MainFields =
    listOf(
        TagField.Title,
        TagField.Artist,
        TagField.Album,
        TagField.AlbumArtist,
        TagField.Date,
        TagField.Genre,
    )
internal val CreditFields =
    listOf(
        TagField.Composer,
        TagField.Lyricist,
        TagField.Conductor,
        TagField.Remixer,
        TagField.Performer,
    )
internal val MoreFields =
    listOf(
        TagField.Comment,
        TagField.Bpm,
        TagField.Isrc,
        TagField.Copyright,
        TagField.Label,
        TagField.Grouping,
    )

internal val PositionFields = listOf(TagField.TrackNumber, TagField.DiscNumber)

/** LazyColumn content types so scrolled-off field rows can be recycled by matching inputs. */
internal enum class FieldsContent {
    Header,
    Text,
    Chips,
    Position,
}

/** Standard keys rendered in dedicated sections; all remaining keys appear under "All tags". */
private val KnownKeys: Set<String> =
    TagField.entries.map { it.key }.toSet() + TagField.TrackTotalKeys + TagField.DiscTotalKeys

@Composable
internal fun EditorScreen(
    state: EditorState,
    onIntent: (EditorIntent) -> Unit,
    onFindMetadata: () -> Unit,
    onOpenHistory: () -> Unit,
    onClose: () -> Unit,
    showClose: Boolean,
    modifier: Modifier = Modifier,
    pendingLeave: (() -> Unit)? = null,
    onClearPendingLeave: () -> Unit = {},
) {
    var confirmDiscard by rememberSaveable { mutableStateOf(false) }
    val askDiscard = confirmDiscard || pendingLeave != null
    val isDirty = state.isDirty
    val title =
        if (state.status == EditorStatus.Ready) state.title
        else stringResource(CoreUiR.string.edit_tags)
    val leave = {
        if (isDirty) {
            confirmDiscard = true
        } else {
            onClose()
        }
    }

    NavigationBackHandler(
        state = rememberNavigationEventState(currentInfo = NavigationEventInfo.None),
        isBackEnabled = isDirty,
        onBackCompleted = { confirmDiscard = true },
    )

    val pickCover =
        rememberPickerLaunch(
            rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
                if (uri != null) onIntent(EditorIntent.SetCoverFromUri(uri.toString()))
            }
        )
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    val source = rememberBlurSource()

    Scaffold(
        modifier =
            modifier.nestedScroll(scrollBehavior.nestedScrollConnection).onPreviewKeyEvent { event
                ->
                if (event.isShortcut(Key.S, ctrl = true) && isDirty && !state.saving) {
                    onIntent(EditorIntent.Save)
                    true
                } else false
            },
        topBar = {
            EditorTopBar(
                title = title,
                showClose = showClose,
                canRevert = isDirty,
                canOpenHistory = state.status == EditorStatus.Ready,
                onClose = leave,
                onRevertAll = { onIntent(EditorIntent.RevertAll) },
                onOpenHistory = onOpenHistory,
                scrollBehavior = scrollBehavior,
            )
        },
    ) { padding ->
        val draft = state.draft
        val loaded = state.loaded
        when {
            state.status == EditorStatus.Loading -> LoadingScreen(Modifier.padding(padding))
            state.status != EditorStatus.Ready || draft == null || loaded == null ->
                EditorProblem(
                    state.status,
                    onRetry = { onIntent(EditorIntent.Reload) },
                    onClose = onClose,
                    modifier = Modifier.padding(padding),
                )

            else ->
                Box(
                    Modifier.fillMaxSize()
                        .padding(top = padding.calculateTopPadding())
                        .sidesOf(padding)
                ) {
                    val cover =
                        @Composable { m: Modifier ->
                            CoverCard(
                                title = state.title,
                                artist = state.artist,
                                cover = draft.cover?.data,
                                coverInfo = state.coverInfo,
                                coverChanged = draft.isCoverChanged,
                                hasOriginalCover = draft.original.frontCover != null,
                                loadingCover = state.loadingCover,
                                warnSmall = state.settings.warnSmallArtwork,
                                isPlaying = state.isPlayingThis,
                                onChangeCover = {
                                    pickCover(
                                        PickVisualMediaRequest(
                                            ActivityResultContracts.PickVisualMedia.ImageOnly
                                        )
                                    )
                                },
                                onFindCover = onFindMetadata,
                                onRemoveCover = { onIntent(EditorIntent.RemoveCover) },
                                onRevertCover = { onIntent(EditorIntent.RevertCover) },
                                onPlay = { onIntent(EditorIntent.Play) },
                                modifier = m,
                            )
                        }

                    val lyrics = draft.tags.first(TagField.Lyrics.key).orEmpty()
                    val lyricsSummary = remember(lyrics) { LyricsSummary.fromRaw(lyrics) }
                    val tagKeys = draft.tags.keys
                    val originalKeys = draft.original.tags.keys
                    val otherKeys =
                        remember(tagKeys, originalKeys) {
                            (tagKeys + originalKeys).filter { it !in KnownKeys }.sorted()
                        }

                    val haloAvailable = BlurDefaults.isHaloAvailable
                    BoxWithConstraints(
                        Modifier.fillMaxSize()
                            .imePadding()
                            .then(if (haloAvailable) Modifier.blurSource(source) else Modifier)
                    ) {
                        if (maxWidth >= TwoColumnWidth) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                                Row(
                                    Modifier.fillMaxSize()
                                        .widthIn(
                                            max =
                                                320.dp +
                                                    Spacing.extraLarge +
                                                    Spacing.contentMaxWidth +
                                                    Spacing.extraLarge * 2
                                        )
                                        .padding(horizontal = Spacing.extraLarge)
                                ) {
                                    Column(
                                        Modifier.width(320.dp)
                                            .verticalScroll(rememberScrollState())
                                            .padding(
                                                top = Spacing.large,
                                                bottom = Spacing.floatingClearance,
                                            ),
                                        verticalArrangement =
                                            Arrangement.spacedBy(Spacing.extraLarge),
                                    ) {
                                        cover(Modifier)
                                        FileInfoCard(loaded)
                                    }
                                    LazyColumn(
                                        modifier =
                                            Modifier.weight(1f).padding(start = Spacing.extraLarge),
                                        contentPadding =
                                            PaddingValues(bottom = Spacing.floatingClearance),
                                    ) {
                                        fields(state, draft, otherKeys, lyricsSummary, onIntent)
                                    }
                                }
                            }
                        } else {
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding =
                                    PaddingValues(
                                        start = Spacing.screen,
                                        end = Spacing.screen,
                                        bottom = Spacing.floatingClearance,
                                    ),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                item(key = "cover", contentType = "cover") {
                                    cover(
                                        Modifier.readableWidth().padding(vertical = Spacing.large)
                                    )
                                }
                                fields(state, draft, otherKeys, lyricsSummary, onIntent)
                                item(key = "file-header", contentType = FieldsContent.Header) {
                                    SectionHeader(
                                        stringResource(R.string.section_file),
                                        Modifier.readableWidth(),
                                    )
                                }
                                item(key = "file", contentType = "file") {
                                    FileInfoCard(loaded, Modifier.readableWidth())
                                }
                            }
                        }
                    }

                    EditorToolbar(
                        dirty = isDirty,
                        saving = state.saving,
                        findingLyrics = state.findingLyrics,
                        onSave = { onIntent(EditorIntent.Save) },
                        onFindMetadata = onFindMetadata,
                        onFindLyrics = { onIntent(EditorIntent.FindLyrics) },
                        onRevertAll = { onIntent(EditorIntent.RevertAll) },
                        modifier =
                            Modifier.align(Alignment.BottomCenter)
                                .navigationBarsPadding()
                                .padding(bottom = Spacing.large)
                                .bottomControl()
                                .blurHalo(source, FloatingActionToolbarDefaults.HaloShape),
                    )
                }
        }
    }

    if (askDiscard) {
        val dismissDiscard = {
            confirmDiscard = false
            onClearPendingLeave()
        }
        AlertDialog(
            onDismissRequest = dismissDiscard,
            properties = blurBehindDialogProperties(),
            icon = { Icon(Icons.Rounded.Warning, null) },
            title = { Text(stringResource(R.string.unsaved_title)) },
            text = { Text(stringResource(R.string.unsaved_description)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        val after = pendingLeave
                        confirmDiscard = false
                        onClearPendingLeave()
                        onIntent(EditorIntent.Discard)
                        if (after != null) after() else onClose()
                    }
                ) {
                    Text(stringResource(R.string.unsaved_discard))
                }
            },
            dismissButton = {
                TextButton(onClick = dismissDiscard) {
                    Text(stringResource(R.string.unsaved_keep))
                }
            },
        )
    }
}

private val TwoColumnWidth = 760.dp
