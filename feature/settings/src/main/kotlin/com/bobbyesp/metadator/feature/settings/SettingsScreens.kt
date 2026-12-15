/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.bobbyesp.metadator.core.designsystem.component.SectionHeader
import com.bobbyesp.metadator.core.designsystem.component.ShapedIcon
import com.bobbyesp.metadator.core.designsystem.component.input.NavigationItem
import com.bobbyesp.metadator.core.designsystem.component.input.SwitchItem
import com.bobbyesp.metadator.core.designsystem.component.readableWidth
import com.bobbyesp.metadator.core.designsystem.component.sidesOf
import com.bobbyesp.metadator.core.designsystem.theme.GroupShapes
import com.bobbyesp.metadator.core.designsystem.theme.LogotypeStyle
import com.bobbyesp.metadator.core.designsystem.theme.MetadatorGlyph
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.core.model.UserSettings
import com.bobbyesp.metadator.core.navigation.About
import com.bobbyesp.metadator.core.navigation.AppearanceSettings
import com.bobbyesp.metadator.core.navigation.EditorSettings
import com.bobbyesp.metadator.core.navigation.LibrarySettings
import com.bobbyesp.metadator.core.navigation.LookupSettings
import com.bobbyesp.metadator.core.navigation.Navigator
import com.bobbyesp.metadator.core.navigation.Settings
import com.bobbyesp.metadator.core.ui.R as CoreUiR
import com.bobbyesp.metadator.core.ui.viewmodel.LocalSnackbarHostState
import kotlinx.coroutines.launch
import org.koin.androidx.compose.koinViewModel

private const val APP_NAME = "Metadator"
private const val SOURCE_URL = "https://github.com/BobbyESP/Metadator"
private const val ISSUES_URL = "https://github.com/BobbyESP/Metadator/issues"
private const val PLAY_URL = "https://play.google.com/store/apps/details?id=com.bobbyesp.metadator"

/** Descriptor for a navigation row leading either to a settings page or an external URL. */
private class SettingsLink<T>(
    val title: Int,
    val description: Int,
    val icon: ImageVector,
    val to: T,
)

private val SettingsPages: List<SettingsLink<NavKey>> =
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

private fun aboutLinks(isPlayStoreBuild: Boolean): List<SettingsLink<String>> = buildList {
    add(
        SettingsLink(
            R.string.source_code,
            R.string.source_code_description,
            Icons.Rounded.Code,
            SOURCE_URL,
        )
    )
    add(
        SettingsLink(
            R.string.report_issue,
            R.string.report_issue_description,
            Icons.Rounded.BugReport,
            ISSUES_URL,
        )
    )
    if (isPlayStoreBuild) {
        add(SettingsLink(R.string.rate, R.string.rate_description, Icons.Rounded.Star, PLAY_URL))
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
fun EntryProviderScope<NavKey>.settingsSection(navigator: Navigator) {
    entry<Settings> {
        val viewModel: SettingsViewModel = koinViewModel()
        val settings by viewModel.settings.collectAsStateWithLifecycle()
        SettingsPage(stringResource(CoreUiR.string.settings), onBack = navigator::goBack) {
            item(key = "pages", contentType = "pages") {
                Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                    SettingsPages.forEachIndexed { index, page ->
                        NavigationItem(
                            title = stringResource(page.title),
                            supportingText = stringResource(page.description),
                            icon = page.icon,
                            onClick = { navigator.goTo(page.to) },
                            shapes = GroupShapes.listItemShapes(index, SettingsPages.size),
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

    entry<AppearanceSettings> {
        val viewModel: SettingsViewModel = koinViewModel()
        val settings by viewModel.settings.collectAsStateWithLifecycle()
        SettingsPage(stringResource(R.string.appearance), onBack = navigator::goBack) {
            appearance(settings, viewModel::update)
        }
    }

    entry<LibrarySettings> {
        val viewModel: SettingsViewModel = koinViewModel()
        val settings by viewModel.settings.collectAsStateWithLifecycle()
        val folders by viewModel.folders.collectAsStateWithLifecycle()
        SettingsPage(stringResource(R.string.library), onBack = navigator::goBack) {
            library(settings, folders, viewModel::update, viewModel::setFolderExcluded)
        }
    }

    entry<EditorSettings> {
        val viewModel: SettingsViewModel = koinViewModel()
        val settings by viewModel.settings.collectAsStateWithLifecycle()
        val recommendation by viewModel.cacheRecommendation.collectAsStateWithLifecycle()
        val safetyCacheBytes by viewModel.safetyCacheBytes.collectAsStateWithLifecycle()
        val snackbar = LocalSnackbarHostState.current
        val scope = androidx.compose.runtime.rememberCoroutineScope()
        val cleared = stringResource(R.string.history_cleared)
        val cacheCleared = stringResource(CoreUiR.string.write_cache_cleared)
        LaunchedEffect(Unit) { viewModel.refreshSafetyCacheUsage() }
        SettingsPage(stringResource(R.string.editor), onBack = navigator::goBack) {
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

    entry<LookupSettings> {
        val viewModel: SettingsViewModel = koinViewModel()
        val settings by viewModel.settings.collectAsStateWithLifecycle()
        SettingsPage(stringResource(R.string.lookup), onBack = navigator::goBack) {
            item(key = "sources-header", contentType = "header") {
                SectionHeader(stringResource(R.string.lookup_sources))
            }
            item(key = "sources-description", contentType = "description") {
                Text(
                    stringResource(R.string.lookup_sources_description),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier =
                        Modifier.padding(
                            start = Spacing.small,
                            end = Spacing.small,
                            bottom = Spacing.medium,
                        ),
                )
            }
            item(key = "sources", contentType = "sources") {
                Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                    viewModel.providers.forEachIndexed { index, provider ->
                        SwitchItem(
                            title = provider.name,
                            supportingText =
                                stringResource(
                                    when (provider.id) {
                                        UserSettings.PROVIDER_MUSICBRAINZ ->
                                            R.string.provider_musicbrainz_description

                                        UserSettings.PROVIDER_DEEZER ->
                                            R.string.provider_deezer_description

                                        else -> R.string.provider_other_description
                                    }
                                ),
                            icon = Icons.Rounded.Public,
                            checked = provider.id in settings.enabledProviders,
                            onCheckedChange = { viewModel.toggleProvider(provider.id) },
                            shapes = GroupShapes.listItemShapes(index, viewModel.providers.size),
                        )
                    }
                }
            }
        }
    }

    entry<About> {
        val viewModel: SettingsViewModel = koinViewModel()
        val uriHandler = LocalUriHandler.current
        val snackbar = LocalSnackbarHostState.current
        val scope = androidx.compose.runtime.rememberCoroutineScope()
        val noBrowser = stringResource(R.string.link_open_failed)
        val info = viewModel.appInfo
        val links = remember(info.isPlayStoreBuild) { aboutLinks(info.isPlayStoreBuild) }
        SettingsPage(stringResource(R.string.about), onBack = navigator::goBack) {
            item(key = "app", contentType = "app") {
                Column(
                    modifier = Modifier.readableWidth().padding(vertical = Spacing.large),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(Spacing.small),
                ) {
                    ShapedIcon(
                        icon = MetadatorGlyph,
                        size = 120.dp,
                        lobes = 12,
                        modifier = Modifier.padding(bottom = Spacing.small),
                    )
                    Text(APP_NAME, style = LogotypeStyle)
                    Text(
                        stringResource(R.string.version, info.versionName),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            item(key = "links", contentType = "links") {
                Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                    links.forEachIndexed { index, link ->
                        NavigationItem(
                            title = stringResource(link.title),
                            supportingText = stringResource(link.description),
                            icon = link.icon,
                            onClick = {
                                // Dedicated audio players may have no browser
                                // (IllegalArgumentException), and work profiles can block external
                                // intents (SecurityException).
                                try {
                                    uriHandler.openUri(link.to)
                                } catch (_: IllegalArgumentException) {
                                    scope.launch { snackbar.showSnackbar(noBrowser) }
                                } catch (_: SecurityException) {
                                    scope.launch { snackbar.showSnackbar(noBrowser) }
                                }
                            },
                            shapes = GroupShapes.listItemShapes(index, links.size),
                            showChevron = false,
                        )
                    }
                }
            }
            item(key = "credits-header", contentType = "header") {
                SectionHeader(stringResource(R.string.credits))
            }
            item(key = "credits", contentType = "description") {
                Text(
                    stringResource(R.string.credits_description),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = Spacing.small),
                )
            }
            item(key = "made-by", contentType = "made-by") {
                Box(
                    Modifier.fillMaxWidth().padding(Spacing.huge),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        stringResource(R.string.made_by),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsPage(title: String, onBack: () -> Unit, content: LazyListScope.() -> Unit) {
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text(title) },
                navigationIcon = {
                    IconButton(onClick = onBack, shapes = IconButtonDefaults.shapes()) {
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowBack,
                            stringResource(CoreUiR.string.back),
                        )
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
        ) {
            item(key = "width", contentType = "width") { Box(Modifier.readableWidth()) }
            content()
        }
    }
}
