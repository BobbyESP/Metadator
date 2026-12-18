/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.bobbyesp.metadator.core.designsystem.component.SectionHeader
import com.bobbyesp.metadator.core.designsystem.component.TooltipIconButton
import com.bobbyesp.metadator.core.designsystem.component.input.NavigationItem
import com.bobbyesp.metadator.core.designsystem.component.input.SwitchItem
import com.bobbyesp.metadator.core.designsystem.component.readableWidth
import com.bobbyesp.metadator.core.designsystem.component.sidesOf
import com.bobbyesp.metadator.core.designsystem.theme.GroupShapes
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.core.navigation.About
import com.bobbyesp.metadator.core.navigation.AppearanceSettings
import com.bobbyesp.metadator.core.navigation.EditorSettings
import com.bobbyesp.metadator.core.navigation.LibrarySettings
import com.bobbyesp.metadator.core.navigation.LookupSettings
import com.bobbyesp.metadator.core.navigation.Navigator
import com.bobbyesp.metadator.core.navigation.SceneKeys
import com.bobbyesp.metadator.core.navigation.Settings
import com.bobbyesp.metadator.core.navigation.pane.LocalPaneContext
import com.bobbyesp.metadator.core.navigation.pane.TwoPaneDetailSceneStrategy
import com.bobbyesp.metadator.core.ui.R as CoreUiR
import com.bobbyesp.metadator.core.ui.viewmodel.LocalSnackbarHostState
import kotlinx.coroutines.launch
import org.koin.androidx.compose.koinViewModel

/** Descriptor for a navigation row leading to a settings page. */
private class SettingsLink(
    val title: Int,
    val description: Int,
    val icon: ImageVector,
    val to: NavKey,
)

private val SettingsPages: List<SettingsLink> =
    listOf(
        SettingsLink(
            R.string.appearance,
            R.string.appearance_description,
            Icons.Rounded.Palette,
            AppearanceSettings,
        ),
        SettingsLink(
            R.string.library,
            R.string.library_description,
            Icons.Rounded.LibraryMusic,
            LibrarySettings,
        ),
        SettingsLink(
            R.string.editor,
            R.string.editor_description,
            Icons.Rounded.EditNote,
            EditorSettings,
        ),
        SettingsLink(
            R.string.lookup,
            R.string.lookup_description,
            Icons.Rounded.Public,
            LookupSettings,
        ),
        SettingsLink(R.string.about, R.string.about_description, Icons.Rounded.Info, About),
    )

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
fun EntryProviderScope<NavKey>.settingsSection(navigator: Navigator) {
    entry<Settings>(
        metadata =
            TwoPaneDetailSceneStrategy.listPane(
                SceneKeys.Settings,
                detailPlaceholder = {
                    AppearanceSettingsDestination(showBack = false, onBack = {})
                },
            )
    ) {
        val viewModel: SettingsViewModel = koinViewModel()
        val settings by viewModel.settings.collectAsStateWithLifecycle()
        val pane = LocalPaneContext.current
        val activePage =
            if (pane.isSolePane) null
            else pane.activeDetail?.takeIf { it != Settings } ?: AppearanceSettings

        SettingsPage(
            stringResource(CoreUiR.string.settings),
            onBack = { navigator.popFrom(Settings) },
        ) {
            item(key = "pages", contentType = "pages") {
                Column(
                    Modifier.readableWidth(),
                    verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
                ) {
                    SettingsPages.forEachIndexed { index, page ->
                        NavigationItem(
                            title = stringResource(page.title),
                            supportingText = stringResource(page.description),
                            icon = page.icon,
                            onClick = {
                                if (pane.isSolePane || page.to != activePage) {
                                    navigator.goTo(page.to)
                                }
                            },
                            shapes = GroupShapes.listItemShapes(index, SettingsPages.size),
                            selected = page.to == activePage,
                            showChevron = pane.isSolePane,
                        )
                    }
                }
            }
            if (viewModel.reportsUsage) {
                item(key = "privacy-header", contentType = "header") {
                    SectionHeader(stringResource(R.string.privacy), Modifier.readableWidth())
                }
                item(key = "usage-data", contentType = "switch") {
                    SwitchItem(
                        title = stringResource(R.string.share_usage_data),
                        supportingText = stringResource(R.string.share_usage_data_description),
                        icon = Icons.Rounded.Insights,
                        checked = settings.shareUsageData,
                        onCheckedChange = { checked ->
                            viewModel.update { it.copy(shareUsageData = checked) }
                        },
                        modifier = Modifier.readableWidth(),
                    )
                }
            }
        }
    }

    entry<AppearanceSettings>(
        metadata = TwoPaneDetailSceneStrategy.detailPane(SceneKeys.Settings)
    ) {
        AppearanceSettingsDestination(
            showBack = LocalPaneContext.current.providesOwnBackAffordance,
            onBack = navigator::goBack,
        )
    }

    entry<LibrarySettings>(metadata = TwoPaneDetailSceneStrategy.detailPane(SceneKeys.Settings)) {
        val viewModel: SettingsViewModel = koinViewModel()
        val settings by viewModel.settings.collectAsStateWithLifecycle()
        val folders by viewModel.folders.collectAsStateWithLifecycle()
        SettingsPage(
            title = stringResource(R.string.library),
            onBack = navigator::goBack,
            showBack = LocalPaneContext.current.providesOwnBackAffordance,
        ) {
            library(settings, folders, viewModel::update, viewModel::setFolderExcluded)
        }
    }

    entry<EditorSettings>(metadata = TwoPaneDetailSceneStrategy.detailPane(SceneKeys.Settings)) {
        val viewModel: SettingsViewModel = koinViewModel()
        val settings by viewModel.settings.collectAsStateWithLifecycle()
        val recommendation by viewModel.cacheRecommendation.collectAsStateWithLifecycle()
        val safetyCacheBytes by viewModel.safetyCacheBytes.collectAsStateWithLifecycle()
        val snackbar = LocalSnackbarHostState.current
        val scope = androidx.compose.runtime.rememberCoroutineScope()
        val cleared = stringResource(R.string.history_cleared)
        val cacheCleared = stringResource(CoreUiR.string.write_cache_cleared)
        LaunchedEffect(Unit) { viewModel.refreshSafetyCacheUsage() }
        SettingsPage(
            title = stringResource(R.string.editor),
            onBack = navigator::goBack,
            showBack = LocalPaneContext.current.providesOwnBackAffordance,
        ) {
            editor(
                settings = settings,
                recommendation = recommendation,
                safetyCacheBytes = safetyCacheBytes,
                update = viewModel::update,
                onClearSafetyCache = {
                    viewModel.clearSafetyCache {
                        scope.launch { snackbar.showSnackbar(cacheCleared) }
                    }
                },
                onClearHistory = {
                    viewModel.clearHistory { scope.launch { snackbar.showSnackbar(cleared) } }
                },
            )
        }
    }

    entry<LookupSettings>(metadata = TwoPaneDetailSceneStrategy.detailPane(SceneKeys.Settings)) {
        val viewModel: SettingsViewModel = koinViewModel()
        val settings by viewModel.settings.collectAsStateWithLifecycle()
        SettingsPage(
            title = stringResource(R.string.lookup),
            onBack = navigator::goBack,
            showBack = LocalPaneContext.current.providesOwnBackAffordance,
        ) {
            lookupSources(viewModel.providers, settings, viewModel::toggleProvider)
        }
    }

    entry<About>(metadata = TwoPaneDetailSceneStrategy.detailPane(SceneKeys.Settings)) {
        val viewModel: SettingsViewModel = koinViewModel()
        val uriHandler = LocalUriHandler.current
        val snackbar = LocalSnackbarHostState.current
        val scope = rememberCoroutineScope()
        val noBrowser = stringResource(R.string.link_open_failed)
        SettingsPage(
            title = stringResource(R.string.about),
            onBack = navigator::goBack,
            showBack = LocalPaneContext.current.providesOwnBackAffordance,
        ) {
            about(viewModel.appInfo) { url ->
                // Dedicated audio players may have no browser (IllegalArgumentException), and work
                // profiles can block external intents (SecurityException).
                try {
                    uriHandler.openUri(url)
                } catch (_: IllegalArgumentException) {
                    scope.launch { snackbar.showSnackbar(noBrowser) }
                } catch (_: SecurityException) {
                    scope.launch { snackbar.showSnackbar(noBrowser) }
                }
            }
        }
    }
}

@Composable
private fun AppearanceSettingsDestination(showBack: Boolean, onBack: () -> Unit) {
    val viewModel: SettingsViewModel = koinViewModel()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    SettingsPage(
        title = stringResource(R.string.appearance),
        onBack = onBack,
        showBack = showBack,
    ) {
        appearance(settings, viewModel::update)
    }
}

@Composable
private fun SettingsPage(
    title: String,
    onBack: () -> Unit,
    showBack: Boolean = true,
    content: LazyListScope.() -> Unit,
) {
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val backLabel = stringResource(CoreUiR.string.back)
    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text(title) },
                navigationIcon = {
                    if (showBack) {
                        TooltipIconButton(label = backLabel, onClick = onBack) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, backLabel)
                        }
                    }
                },
                scrollBehavior = scrollBehavior,
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().sidesOf(padding),
            contentPadding =
                PaddingValues(
                    top = padding.calculateTopPadding(),
                    bottom = padding.calculateBottomPadding() + Spacing.huge,
                    start = Spacing.screen,
                    end = Spacing.screen,
                ),
            horizontalAlignment = Alignment.CenterHorizontally,
            content = content,
        )
    }
}
