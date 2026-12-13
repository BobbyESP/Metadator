/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.library

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.FolderOff
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SelectableDropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.computedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.bobbyesp.metadator.core.designsystem.blur.BlurSource
import com.bobbyesp.metadator.core.designsystem.blur.ClearEdge
import com.bobbyesp.metadator.core.designsystem.blur.blurHalo
import com.bobbyesp.metadator.core.designsystem.blur.blurSource
import com.bobbyesp.metadator.core.designsystem.blur.fadingFrost
import com.bobbyesp.metadator.core.designsystem.blur.rememberBlurSource
import com.bobbyesp.metadator.core.designsystem.component.ActionChip
import com.bobbyesp.metadator.core.designsystem.component.ActionMenu
import com.bobbyesp.metadator.core.designsystem.component.Choice
import com.bobbyesp.metadator.core.designsystem.component.ConnectedChoices
import com.bobbyesp.metadator.core.designsystem.component.FloatingActionToolbar
import com.bobbyesp.metadator.core.designsystem.component.FloatingActionToolbarDefaults
import com.bobbyesp.metadator.core.designsystem.component.ItemIcon
import com.bobbyesp.metadator.core.designsystem.component.LoadingScreen
import com.bobbyesp.metadator.core.designsystem.component.MenuAction
import com.bobbyesp.metadator.core.designsystem.component.PlaceholderCard
import com.bobbyesp.metadator.core.designsystem.component.PopupMenu
import com.bobbyesp.metadator.core.designsystem.component.PopupMenuGroup
import com.bobbyesp.metadator.core.designsystem.component.ToggleChip
import com.bobbyesp.metadator.core.designsystem.theme.GroupShapes
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.core.model.SortOrder
import com.bobbyesp.metadator.core.model.Track
import com.bobbyesp.metadator.core.model.TrackCollection
import com.bobbyesp.metadator.core.model.TrackId
import com.bobbyesp.metadator.core.model.TrackSort
import com.bobbyesp.metadator.core.ui.R as CoreUiR
import com.bobbyesp.metadator.core.ui.component.ArtworkImage
import com.bobbyesp.metadator.core.ui.component.CollectionCard
import com.bobbyesp.metadator.core.ui.component.TrackListItem
import com.bobbyesp.metadator.core.ui.snackbar.bottomControl
import kotlin.math.min
import kotlin.math.roundToInt

@Composable
internal fun LibraryScreen(
    state: LibraryState,
    onIntent: (LibraryIntent) -> Unit,
    onOpenTrack: (Track) -> Unit,
    onOpenCollection: (TrackCollection) -> Unit,
    onEditTracks: (List<Track>) -> Unit,
    onFindLyrics: (List<Track>) -> Unit,
    onEditLyrics: (Track) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenLibrarySettings: () -> Unit,
    onOpenFile: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val permission = rememberAudioPermissionState { answer ->
        onIntent(LibraryIntent.PermissionAnswered(answer.reported()))
    }
    LaunchedEffect(permission.status) {
        if (permission.status == PermissionStatus.Granted) onIntent(LibraryIntent.Start)
    }
    BackHandler(enabled = state.selecting) { onIntent(LibraryIntent.ClearSelection) }

    val source = rememberBlurSource()
    val latestState by rememberUpdatedState(state)
    val lists = rememberLibraryLists()
    val motion = MaterialTheme.motionScheme
    val selectionHalo =
        animateFloatAsState(
            targetValue = if (state.selecting) 1f else 0f,
            animationSpec = motion.defaultEffectsSpec(),
            label = "SelectionToolbarHalo",
        )
    // Detach both the selection blur halo and its full-screen blur source whenever the toolbar is
    // gone so normal library scrolling does not record an unused graphics layer.
    val selectionHaloed by
        remember(state.selecting) {
            computedStateOf { state.selecting || selectionHalo.value > 0f }
        }
    val body =
        when {
            permission.status != PermissionStatus.Granted -> LibraryBody.Permission
            state.loading -> LibraryBody.Loading
            else -> LibraryBody.Ready
        }

    Scaffold(
        modifier = modifier,
        // Exclude bottom insets so lists can scroll behind the navigation bar and add their own
        // clearance.
        contentWindowInsets =
            ScaffoldDefaults.contentWindowInsets.only(
                WindowInsetsSides.Horizontal + WindowInsetsSides.Top
            ),
        topBar = {
            AnimatedContent(targetState = state.selecting, label = "LibraryTopBar") { selecting ->
                if (selecting) {
                    SelectionTopBar(
                        count = state.selection.size,
                        onClose = { onIntent(LibraryIntent.ClearSelection) },
                        onSelectAll = { onIntent(LibraryIntent.SelectAll) },
                    )
                } else {
                    SearchTopBar(
                        query = state.filter.search,
                        onQueryChange = { onIntent(LibraryIntent.Search(it)) },
                        enabled = permission.status == PermissionStatus.Granted,
                        onOpenSettings = onOpenSettings,
                        onOpenFile = onOpenFile,
                        onRescan = { onIntent(LibraryIntent.Refresh) },
                    )
                }
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            Box(
                Modifier.fillMaxSize()
                    .then(if (selectionHaloed) Modifier.blurSource(source) else Modifier)
            ) {
                AnimatedContent(
                    targetState = body,
                    transitionSpec = {
                        fadeIn(motion.defaultEffectsSpec()) togetherWith
                            fadeOut(motion.fastEffectsSpec()) using
                            null
                    },
                    label = "LibraryBody",
                ) { stage ->
                    when (stage) {
                        LibraryBody.Permission ->
                            PermissionNeeded(
                                permanentlyDenied =
                                    permission.status == PermissionStatus.PermanentlyDenied,
                                onGrant = permission::request,
                                onOpenFile = onOpenFile,
                            )

                        LibraryBody.Loading -> LoadingScreen()
                        LibraryBody.Ready ->
                            LibraryContent(
                                state = state,
                                lists = lists,
                                bottomClearance = listBottomClearance(state),
                                onIntent = onIntent,
                                onOpenTrack = onOpenTrack,
                                onOpenCollection = onOpenCollection,
                                onOpenLibrarySettings = onOpenLibrarySettings,
                            )
                    }
                }
            }

            SelectionToolbar(
                selecting = state.selecting,
                selectedCount = state.selectedTracks.size,
                playerActive = state.playerActive,
                source = source,
                haloed = selectionHaloed,
                haloStrength = { selectionHalo.value },
                onEdit = { onEditTracks(latestState.selectedTracks) },
                onFindLyrics = { onFindLyrics(latestState.selectedTracks) },
                onEditLyrics = {
                    latestState.selectedTracks.singleOrNull()?.let(onEditLyrics)
                },
                onPlay = { onIntent(LibraryIntent.PlaySelection) },
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }
}

private enum class LibraryBody {
    Permission,
    Loading,
    Ready,
}

/**
 * Search bar with the overflow menu embedded inside the pill so the input gets the full pane width
 * in list-detail layouts. Width is capped to Material's maximum search bar width on large screens
 * and aligned with the tabs and filters below.
 */
@Composable
private fun SearchTopBar(
    query: String,
    onQueryChange: (String) -> Unit,
    enabled: Boolean,
    onOpenSettings: () -> Unit,
    onOpenFile: () -> Unit,
    onRescan: () -> Unit,
) {
    val focusManager = LocalFocusManager.current
    var menuOpen by remember { mutableStateOf(false) }
    Box(
        modifier =
            Modifier.fillMaxWidth()
                .windowInsetsPadding(TopAppBarDefaults.windowInsets)
                .padding(horizontal = Spacing.screen, vertical = Spacing.small)
    ) {
        TextField(
            value = query,
            onValueChange = onQueryChange,
            enabled = enabled,
            modifier = Modifier.widthIn(max = SearchBarMaxWidth).fillMaxWidth(),
            placeholder = {
                Text(
                    stringResource(R.string.search_library),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            trailingIcon = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AnimatedVisibility(
                        visible = query.isNotEmpty(),
                        enter = fadeIn() + scaleIn(),
                        exit = fadeOut() + scaleOut(),
                    ) {
                        IconButton(
                            onClick = {
                                onQueryChange("")
                                focusManager.clearFocus()
                            },
                            shapes = IconButtonDefaults.shapes(),
                        ) {
                            Icon(
                                Icons.Rounded.Clear,
                                contentDescription = stringResource(R.string.clear_search),
                            )
                        }
                    }
                    Box {
                        IconButton(
                            onClick = { menuOpen = true },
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
                                listOfNotNull(
                                    MenuAction(
                                        stringResource(R.string.open_file),
                                        Icons.Rounded.AudioFile,
                                        onClick = onOpenFile,
                                    ),
                                    MenuAction(
                                            stringResource(R.string.rescan_library),
                                            Icons.Rounded.Refresh,
                                            onClick = onRescan,
                                        )
                                        .takeIf { enabled },
                                    MenuAction(
                                        stringResource(CoreUiR.string.settings),
                                        Icons.Rounded.Settings,
                                        onClick = onOpenSettings,
                                    ),
                                ),
                        )
                    }
                }
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
            shape = CircleShape,
            colors =
                TextFieldDefaults.colors(
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    disabledIndicatorColor = Color.Transparent,
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    // Keep the overflow icon active when search is disabled so users can still open
                    // files or settings.
                    disabledTrailingIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                ),
        )
    }
}

/** Maximum width recommended by Material for a search bar. */
private val SearchBarMaxWidth = 720.dp

@Composable
private fun SelectionTopBar(count: Int, onClose: () -> Unit, onSelectAll: () -> Unit) {
    TopAppBar(
        title = { Text(pluralStringResource(R.plurals.selected_count, count, count)) },
        navigationIcon = {
            IconButton(onClick = onClose, shapes = IconButtonDefaults.shapes()) {
                Icon(
                    Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.close_selection),
                )
            }
        },
        actions = {
            IconButton(onClick = onSelectAll, shapes = IconButtonDefaults.shapes()) {
                Icon(
                    Icons.Rounded.SelectAll,
                    contentDescription = stringResource(CoreUiR.string.select_all),
                )
            }
        },
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SelectionToolbar(
    selecting: Boolean,
    selectedCount: Int,
    playerActive: Boolean,
    source: BlurSource,
    haloed: Boolean,
    haloStrength: () -> Float,
    onEdit: () -> Unit,
    onFindLyrics: () -> Unit,
    onEditLyrics: () -> Unit,
    onPlay: () -> Unit,
    modifier: Modifier = Modifier,
) {
    AnimatedVisibility(
        visible = selecting,
        enter = slideInVertically { it } + fadeIn(),
        exit = slideOutVertically { it } + fadeOut(),
        modifier =
            modifier
                .navigationBarsPadding()
                .padding(bottom = selectionToolbarLift(playerActive))
                .then(
                    if (haloed) {
                        Modifier.blurHalo(
                            source = source,
                            shape = FloatingActionToolbarDefaults.HaloShape,
                            strength = haloStrength,
                        )
                    } else Modifier
                ),
    ) {
        FloatingActionToolbar(
            onPrimaryAction = onEdit,
            modifier = Modifier.bottomControl(),
            primaryAction = {
                Icon(
                    Icons.Rounded.Edit,
                    contentDescription = stringResource(R.string.edit_together),
                )
            },
        ) {
            IconButton(onClick = onPlay, shapes = IconButtonDefaults.shapes()) {
                Icon(
                    Icons.Rounded.PlayArrow,
                    contentDescription = stringResource(CoreUiR.string.play),
                )
            }
            IconButton(onClick = onFindLyrics, shapes = IconButtonDefaults.shapes()) {
                Icon(
                    Icons.Rounded.Lyrics,
                    contentDescription = stringResource(CoreUiR.string.lyrics_find),
                )
            }
            if (selectedCount == 1) {
                IconButton(onClick = onEditLyrics, shapes = IconButtonDefaults.shapes()) {
                    Icon(
                        Icons.Rounded.EditNote,
                        contentDescription = stringResource(CoreUiR.string.edit_lyrics),
                    )
                }
            }
        }
    }
}

@Composable
private fun PermissionNeeded(
    permanentlyDenied: Boolean,
    onGrant: () -> Unit,
    onOpenFile: () -> Unit,
) {
    Box(
        Modifier.fillMaxSize().padding(Spacing.extraLarge),
        contentAlignment = Alignment.Center,
    ) {
        PlaceholderCard(
            title = stringResource(R.string.permission_title),
            description =
                stringResource(
                    if (permanentlyDenied) R.string.permission_denied_description
                    else R.string.permission_description
                ),
            icon = Icons.Rounded.LibraryMusic,
            actionText =
                stringResource(
                    if (permanentlyDenied) R.string.permission_open_settings
                    else R.string.permission_grant
                ),
            onAction = onGrant,
            secondaryActionText = stringResource(R.string.open_file),
            onSecondaryAction = onOpenFile,
        )
    }
}

/** Holds each library tab's scroll state so switching tabs preserves scroll position. */
@Stable
private class LibraryLists(
    val songs: LazyListState,
    val albums: LazyGridState,
    val artists: LazyListState,
    val folders: LazyListState,
) {
    /** Returns whether [tab]'s list has scrolled past [px] pixels. */
    fun scrolledPast(tab: LibraryTab, px: Int): Boolean {
        val index: Int
        val offset: Int
        when (tab) {
            LibraryTab.Albums -> {
                index = albums.firstVisibleItemIndex
                offset = albums.firstVisibleItemScrollOffset
            }
            else -> {
                val list =
                    when (tab) {
                        LibraryTab.Artists -> artists
                        LibraryTab.Folders -> folders
                        else -> songs
                    }
                index = list.firstVisibleItemIndex
                offset = list.firstVisibleItemScrollOffset
            }
        }
        return index > 0 || offset >= px
    }

    /**
     * Returns scroll progress away from the top of [tab]'s list as a fraction of [px], clamped
     * to 1.
     */
    fun fromTop(tab: LibraryTab, px: Float): Float {
        val (index, offset) =
            when (tab) {
                LibraryTab.Albums ->
                    albums.firstVisibleItemIndex to albums.firstVisibleItemScrollOffset
                else ->
                    list(tab).let { it.firstVisibleItemIndex to it.firstVisibleItemScrollOffset }
            }
        return if (index > 0) 1f else (offset / px).coerceIn(0f, 1f)
    }

    /**
     * Returns how much scrollable content remains below the viewport in [tab]'s list, as a fraction
     * of [px].
     */
    fun fromEnd(tab: LibraryTab, px: Float): Float {
        val hidden: Int
        if (tab == LibraryTab.Albums) {
            val info = albums.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull() ?: return 0f
            if (last.index < info.totalItemsCount - 1) return 1f
            val bottom = info.visibleItemsInfo.maxOf { it.offset.y + it.size.height }
            hidden = bottom - (info.viewportEndOffset - info.afterContentPadding)
        } else {
            val info = list(tab).layoutInfo
            val last = info.visibleItemsInfo.lastOrNull() ?: return 0f
            if (last.index < info.totalItemsCount - 1) return 1f
            hidden = last.offset + last.size - (info.viewportEndOffset - info.afterContentPadding)
        }
        return (hidden / px).coerceIn(0f, 1f)
    }

    private fun list(tab: LibraryTab): LazyListState =
        when (tab) {
            LibraryTab.Artists -> artists
            LibraryTab.Folders -> folders
            else -> songs
        }
}

@Composable
private fun rememberLibraryLists(): LibraryLists {
    val songs = rememberLazyListState()
    val albums = rememberLazyGridState()
    val artists = rememberLazyListState()
    val folders = rememberLazyListState()
    return remember(songs, albums, artists, folders) {
        LibraryLists(songs, albums, artists, folders)
    }
}

/** Height of the top fade gradient where scrolled list items pass behind the header. */
private val TopFade = 32.dp

/**
 * Maximum share of the viewport height reserved for the bottom edge blur. Portrait rarely hits this
 * cap, whereas landscape needs it so the player clearance does not blur nearly the whole list.
 */
private const val BottomFadeMaxFraction = 0.2f

/**
 * Clearance between the navigation bar and the selection toolbar, lifting it above the mini player
 * when active.
 */
private fun selectionToolbarLift(playerActive: Boolean): Dp =
    if (playerActive) Spacing.floatingClearance - Spacing.small else Spacing.large

/**
 * Computes bottom content padding covering the navigation bar and any floating controls so the last
 * item can always scroll completely into view.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun listBottomClearance(state: LibraryState): Dp {
    val navigationBar = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val floating =
        when {
            state.selecting ->
                selectionToolbarLift(state.playerActive) +
                    FloatingToolbarDefaults.ContainerSize +
                    Spacing.small
            state.playerActive -> Spacing.floatingClearance
            else -> Spacing.large
        }
    return navigationBar + floating
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LibraryContent(
    state: LibraryState,
    lists: LibraryLists,
    bottomClearance: Dp,
    onIntent: (LibraryIntent) -> Unit,
    onOpenTrack: (Track) -> Unit,
    onOpenCollection: (TrackCollection) -> Unit,
    onOpenLibrarySettings: () -> Unit,
) {
    val spatial = MaterialTheme.motionScheme.defaultSpatialSpec<IntOffset>()
    val effects = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    val tabLabels = LibraryTab.entries.map { stringResource(it.label) }
    val tabs =
        remember(tabLabels) {
            LibraryTab.entries.mapIndexed { index, tab -> Choice(tab, tabLabels[index], tab.icon) }
        }
    val currentTab by rememberUpdatedState(state.tab)
    val header = rememberQuickReturnHeader { heightPx -> lists.scrolledPast(currentTab, heightPx) }
    // Reveal the header whenever the tab, filter, or sort changes so it does not cover the top of
    // the new list.
    LaunchedEffect(state.tab, state.filter, state.sort) { header.show() }
    val density = LocalDensity.current
    // Read header.heightPx lazily during list measurement instead of composition so measuring the
    // header first in the Layout below gives the list its final top padding on frame 1.
    val listPadding =
        remember(header, density, bottomClearance) {
            object : PaddingValues {
                override fun calculateLeftPadding(layoutDirection: LayoutDirection) = Spacing.screen

                override fun calculateTopPadding() = with(density) { header.heightPx.toDp() }

                override fun calculateRightPadding(layoutDirection: LayoutDirection) =
                    Spacing.screen

                override fun calculateBottomPadding() = bottomClearance
            }
        }
    val pullState = rememberPullToRefreshState()
    val listSource = rememberBlurSource()
    val surface = MaterialTheme.colorScheme.surface
    val topFadePx = with(density) { TopFade.toPx() }
    val bottomFadePx = with(density) { bottomClearance.toPx() }
    Layout(
        modifier = Modifier.fillMaxSize().clipToBounds().nestedScroll(header.connection),
        content = {
            PullToRefreshBox(
                isRefreshing = state.refreshing,
                onRefresh = { onIntent(LibraryIntent.Refresh) },
                modifier = Modifier.fillMaxSize().blurSource(listSource),
                state = pullState,
                indicator = {
                    PullToRefreshDefaults.Indicator(
                        state = pullState,
                        isRefreshing = state.refreshing,
                        modifier =
                            Modifier.align(Alignment.TopCenter).offset {
                                IntOffset(0, header.visiblePx)
                            },
                    )
                },
            ) {
                when {
                    state.totalTracks == 0 && state.allFoldersHidden ->
                        CenteredPlaceholder(listPadding) {
                            PlaceholderCard(
                                title = stringResource(R.string.all_folders_hidden_title),
                                description =
                                    stringResource(R.string.all_folders_hidden_description),
                                icon = Icons.Rounded.FolderOff,
                                actionText = stringResource(R.string.show_folders),
                                actionIcon = Icons.Rounded.Settings,
                                onAction = onOpenLibrarySettings,
                            )
                        }

                    state.totalTracks == 0 ->
                        CenteredPlaceholder(listPadding) {
                            PlaceholderCard(
                                title = stringResource(R.string.empty_library_title),
                                description = stringResource(R.string.empty_library_description),
                                icon = Icons.Rounded.LibraryMusic,
                                actionText = stringResource(R.string.rescan_library),
                                actionIcon = Icons.Rounded.Refresh,
                                onAction = { onIntent(LibraryIntent.Refresh) },
                            )
                        }

                    state.tracks.isEmpty() ->
                        CenteredPlaceholder(listPadding) {
                            PlaceholderCard(
                                title = stringResource(R.string.no_results_title),
                                description = stringResource(R.string.no_results_description),
                                icon = Icons.Rounded.SearchOff,
                                actionText = stringResource(R.string.clear_filters),
                                onAction = {
                                    onIntent(LibraryIntent.Search(""))
                                    onIntent(LibraryIntent.ClearFilters)
                                },
                            )
                        }

                    else ->
                        AnimatedContent(
                            targetState = state.tab,
                            transitionSpec = {
                                // Slide the incoming tab from the direction of its tab button.
                                val travel =
                                    if (targetState.ordinal > initialState.ordinal) 1 else -1
                                (slideInHorizontally(spatial) { travel * it / 6 } + fadeIn(effects))
                                    .togetherWith(
                                        slideOutHorizontally(spatial) { -travel * it / 6 } +
                                            fadeOut(effects)
                                    )
                            },
                            label = "LibraryTab",
                        ) { tab ->
                            when (tab) {
                                LibraryTab.Songs ->
                                    SongList(
                                        listState = lists.songs,
                                        contentPadding = listPadding,
                                        tracks = state.tracks,
                                        selection = state.selection,
                                        playingId = state.playingId,
                                        playbackRunning = state.playbackRunning,
                                        showFileNames = state.showFileNames,
                                        onIntent = onIntent,
                                        onOpenTrack = onOpenTrack,
                                    )

                                LibraryTab.Albums ->
                                    AlbumGrid(
                                        state.albums,
                                        lists.albums,
                                        listPadding,
                                        onOpenCollection,
                                    )
                                LibraryTab.Artists ->
                                    CollectionList(
                                        state.artists,
                                        lists.artists,
                                        listPadding,
                                        Icons.Rounded.Person,
                                        onOpenCollection,
                                    )

                                LibraryTab.Folders ->
                                    CollectionList(
                                        state.folders,
                                        lists.folders,
                                        listPadding,
                                        Icons.Rounded.FolderOpen,
                                        onOpenCollection,
                                    )
                            }
                        }
                }
            }

            // Blur the bottom edge above the navigation bar while more items remain below the
            // viewport.
            Box(
                Modifier.fillMaxWidth()
                    .layout { measurable, constraints ->
                        val height =
                            min(bottomFadePx, constraints.maxHeight * BottomFadeMaxFraction)
                                .roundToInt()
                        val placeable =
                            measurable.measure(
                                constraints.copy(minHeight = height, maxHeight = height)
                            )
                        layout(placeable.width, placeable.height) { placeable.place(0, 0) }
                    }
                    .fadingFrost(
                        source = listSource,
                        containerColor = surface,
                        clearEdge = ClearEdge.Top,
                        fade = bottomClearance,
                        amount = { lists.fromEnd(currentTab, bottomFadePx) },
                    )
            )
            // Fade list items under the header once scrolled, leaving the first row crisp when at
            // the top.
            Box(
                Modifier.fillMaxWidth()
                    .height(TopFade)
                    .offset { IntOffset(0, header.heightPx + header.offsetPx.roundToInt()) }
                    .drawWithCache {
                        val brush =
                            Brush.verticalGradient(listOf(surface, surface.copy(alpha = 0f)))
                        onDrawBehind {
                            drawRect(brush, alpha = lists.fromTop(currentTab, topFadePx))
                        }
                    }
            )
            // Overlay the quick-return header above the list and shift it during placement as the
            // list scrolls.
            Column(
                Modifier.fillMaxWidth()
                    .offset { IntOffset(0, header.offsetPx.roundToInt()) }
                    .background(surface)
                    // Reveal the header if keyboard navigation or TalkBack moves focus into it
                    // while hidden.
                    .onFocusChanged { if (it.hasFocus) header.show() }
            ) {
                ConnectedChoices(
                    choices = tabs,
                    selected = state.tab,
                    onSelect = { onIntent(LibraryIntent.SelectTab(it)) },
                    modifier =
                        Modifier.fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = Spacing.screen),
                )
                FilterRow(
                    sort = state.sort,
                    needsAttention = state.filter.needsAttention,
                    needsAttentionCount = state.needsAttentionCount,
                    formats = state.formats,
                    selectedFormats = state.filter.formats,
                    onIntent = onIntent,
                )
            }
        },
    ) { measurables, constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        // Measure the header first so the list reads its final top padding in the same layout pass
        // instead of writing heightPx after composition and jumping on frame 2.
        val headerPlaceable = measurables[3].measure(loose)
        header.heightPx = headerPlaceable.height
        val bodyPlaceable = measurables[0].measure(loose)
        val bottomFadePlaceable = measurables[1].measure(loose)
        val topFadePlaceable = measurables[2].measure(loose)
        val width = bodyPlaceable.width
        val height = bodyPlaceable.height
        layout(width, height) {
            bodyPlaceable.placeRelative(0, 0)
            bottomFadePlaceable.placeRelative(0, height - bottomFadePlaceable.height)
            topFadePlaceable.placeRelative(0, 0)
            headerPlaceable.placeRelative(0, 0)
        }
    }
}

@Composable
private fun CenteredPlaceholder(listPadding: PaddingValues, content: @Composable () -> Unit) {
    // Keep the placeholder inside a scrollable container so pull-to-refresh still works on an empty
    // library, and keep top padding lazy so header.heightPx is not read during composition.
    val contentPadding =
        remember(listPadding) {
            object : PaddingValues {
                override fun calculateLeftPadding(layoutDirection: LayoutDirection) =
                    Spacing.extraLarge

                override fun calculateTopPadding() =
                    listPadding.calculateTopPadding() + Spacing.extraLarge

                override fun calculateRightPadding(layoutDirection: LayoutDirection) =
                    Spacing.extraLarge

                override fun calculateBottomPadding() = listPadding.calculateBottomPadding()
            }
        }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = contentPadding,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        item(key = "placeholder", contentType = "placeholder") { content() }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun FilterRow(
    sort: SortOrder,
    needsAttention: Boolean,
    needsAttentionCount: Int,
    formats: List<String>,
    selectedFormats: Set<String>,
    onIntent: (LibraryIntent) -> Unit,
) {
    var sortMenuOpen by remember { mutableStateOf(false) }
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = Spacing.screen, vertical = Spacing.small),
        horizontalArrangement = Arrangement.spacedBy(Spacing.small),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box {
            // Use an action chip rather than a toggle chip because sort opens a menu instead of
            // toggling a filter.
            ActionChip(
                onClick = { sortMenuOpen = true },
                label = stringResource(sort.sort.label),
                icon = Icons.AutoMirrored.Rounded.Sort,
                opensMenu = true,
            )
            PopupMenu(expanded = sortMenuOpen, onDismissRequest = { sortMenuOpen = false }) {
                PopupMenuGroup(index = 0, count = 2) {
                    TrackSort.entries.forEachIndexed { index, option ->
                        SelectableDropdownMenuItem(
                            selected = sort.sort == option,
                            onClick = {
                                onIntent(LibraryIntent.Sort(option))
                                sortMenuOpen = false
                            },
                            text = { Text(stringResource(option.label)) },
                            shapes = MenuDefaults.itemShape(index, TrackSort.entries.size),
                            selectedLeadingIcon = { Icon(Icons.Rounded.Check, null) },
                        )
                    }
                }
                Spacer(Modifier.height(MenuDefaults.GroupSpacing))
                PopupMenuGroup(index = 1, count = 2) {
                    DropdownMenuItem(
                        onClick = {
                            onIntent(LibraryIntent.ToggleSortDirection)
                            sortMenuOpen = false
                        },
                        text = {
                            Text(
                                stringResource(
                                    if (sort.ascending) R.string.sort_descending
                                    else R.string.sort_ascending
                                )
                            )
                        },
                        shape = MenuDefaults.itemShape(0, 1).shape,
                        leadingIcon = {
                            Icon(
                                if (sort.ascending) Icons.Rounded.ArrowDownward
                                else Icons.Rounded.ArrowUpward,
                                null,
                            )
                        },
                    )
                }
            }
        }
        if (needsAttentionCount > 0 || needsAttention) {
            ToggleChip(
                selected = needsAttention,
                onClick = { onIntent(LibraryIntent.ToggleNeedsAttention) },
                label = stringResource(R.string.needs_attention_filter, needsAttentionCount),
                icon = Icons.Rounded.Warning,
            )
        }
        if (formats.size > 1) {
            formats.forEach { format ->
                ToggleChip(
                    selected = format in selectedFormats,
                    onClick = { onIntent(LibraryIntent.ToggleFormat(format)) },
                    label = format.uppercase(),
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalFoundationApi::class)
@Composable
private fun SongList(
    listState: LazyListState,
    contentPadding: PaddingValues,
    tracks: List<Track>,
    selection: Set<TrackId>,
    playingId: TrackId?,
    playbackRunning: Boolean,
    showFileNames: Boolean,
    onIntent: (LibraryIntent) -> Unit,
    onOpenTrack: (Track) -> Unit,
) {
    val selecting = selection.isNotEmpty()
    val shapes = GroupShapes.listItemShapeSet()
    val context = LocalContext.current
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
    ) {
        item(key = "header", contentType = "header") {
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = Spacing.small),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    pluralStringResource(R.plurals.song_count, tracks.size, tracks.size),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                FilledTonalButton(
                    onClick = { onIntent(LibraryIntent.PlayAll(shuffle = true)) },
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Icon(Icons.Rounded.Shuffle, null, Modifier.size(ButtonDefaults.IconSize))
                    Text(
                        stringResource(R.string.shuffle_all),
                        Modifier.padding(start = ButtonDefaults.IconSpacing),
                    )
                }
                FilledIconButton(
                    onClick = { onIntent(LibraryIntent.PlayAll(shuffle = false)) },
                    shapes = IconButtonDefaults.shapes(),
                    modifier = Modifier.padding(start = Spacing.small),
                ) {
                    Icon(
                        Icons.Rounded.PlayArrow,
                        contentDescription = stringResource(R.string.play_all),
                    )
                }
            }
        }
        itemsIndexed(
            tracks,
            key = { _, track -> track.id.value },
            contentType = { _, _ -> "track" },
        ) { index, track ->
            val isPlaying = track.id == playingId
            TrackListItem(
                track = track,
                selected = track.id in selection,
                selecting = selecting,
                isPlaying = isPlaying,
                isPlaybackRunning = isPlaying && playbackRunning,
                showFileName = showFileNames,
                shapes = shapes.of(index, tracks.size),
                onClick = {
                    if (selecting) onIntent(LibraryIntent.ToggleSelection(track.id))
                    else onOpenTrack(track)
                },
                onLongClick = { onIntent(LibraryIntent.ToggleSelection(track.id)) },
                onPlay = { onIntent(LibraryIntent.Play(track)) },
                context = context,
                modifier = Modifier.animateItem(),
            )
        }
    }
}

@Composable
private fun AlbumGrid(
    albums: List<TrackCollection.Album>,
    gridState: LazyGridState,
    contentPadding: PaddingValues,
    onOpen: (TrackCollection) -> Unit,
) {
    val context = LocalContext.current
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 156.dp),
        state = gridState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = contentPadding,
        horizontalArrangement = Arrangement.spacedBy(Spacing.medium),
        verticalArrangement = Arrangement.spacedBy(Spacing.medium),
    ) {
        items(albums, key = { it.key }, contentType = { "album" }) { album ->
            CollectionCard(
                title = album.title,
                subtitle =
                    listOfNotNull(album.artist, album.year?.toString())
                        .joinToString(" · ")
                        .ifEmpty { null },
                artwork = album.artworkRef?.uri,
                onClick = { onOpen(album) },
                context = context,
                modifier = Modifier.animateItem(),
            )
        }
        item(key = "end", span = { GridItemSpan(maxLineSpan) }, contentType = "end") {
            Spacer(Modifier.height(Spacing.small))
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CollectionList(
    collections: List<TrackCollection>,
    listState: LazyListState,
    contentPadding: PaddingValues,
    icon: ImageVector,
    onOpen: (TrackCollection) -> Unit,
) {
    val shapes = GroupShapes.listItemShapeSet()
    val context = LocalContext.current
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
    ) {
        itemsIndexed(
            collections,
            key = { _, it -> it.key },
            contentType = { _, _ -> "collection" },
        ) { index, collection ->
            SegmentedListItem(
                onClick = { onOpen(collection) },
                modifier = Modifier.animateItem(),
                shapes = shapes.of(index, collections.size),
                verticalAlignment = Alignment.CenterVertically,
                colors =
                    ListItemDefaults.segmentedColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                    ),
                leadingContent = {
                    if (collection.artworkRef != null && collection !is TrackCollection.Folder) {
                        ArtworkImage(
                            model = collection.artworkRef?.uri,
                            contentDescription = null,
                            modifier = Modifier.size(52.dp),
                            shape =
                                if (collection is TrackCollection.Artist) CircleShape
                                else MaterialTheme.shapes.medium,
                            context = context,
                        )
                    } else {
                        ItemIcon(icon, Modifier.size(52.dp))
                    }
                },
                supportingContent = {
                    Text(
                        pluralStringResource(
                            R.plurals.song_count,
                            collection.tracks.size,
                            collection.tracks.size,
                        ),
                        maxLines = 1,
                    )
                },
            ) {
                Text(
                    collection.title,
                    style = MaterialTheme.typography.bodyLargeEmphasized,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

private val LibraryTab.label: Int
    get() =
        when (this) {
            LibraryTab.Songs -> R.string.tab_songs
            LibraryTab.Albums -> R.string.tab_albums
            LibraryTab.Artists -> R.string.tab_artists
            LibraryTab.Folders -> R.string.tab_folders
        }

private val LibraryTab.icon: ImageVector
    get() =
        when (this) {
            LibraryTab.Songs -> Icons.Rounded.MusicNote
            LibraryTab.Albums -> Icons.Rounded.Album
            LibraryTab.Artists -> Icons.Rounded.Person
            LibraryTab.Folders -> Icons.Rounded.FolderOpen
        }

private val TrackSort.label: Int
    get() =
        when (this) {
            TrackSort.Title -> R.string.sort_title
            TrackSort.Artist -> R.string.sort_artist
            TrackSort.Album -> R.string.sort_album
            TrackSort.FileName -> R.string.sort_file_name
            TrackSort.DateAdded -> R.string.sort_date_added
            TrackSort.DateModified -> R.string.sort_date_modified
            TrackSort.Duration -> R.string.sort_duration
        }
