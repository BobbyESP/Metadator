/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.settings

import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.PolygonShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.BlurLinear
import androidx.compose.material.icons.rounded.BlurOff
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.material.icons.rounded.BrightnessAuto
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOff
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MusicOff
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material.icons.rounded.ViewColumn
import androidx.compose.material.icons.rounded.Wallpaper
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.bobbyesp.metadator.core.designsystem.component.Choice
import com.bobbyesp.metadator.core.designsystem.component.ConnectedChoices
import com.bobbyesp.metadator.core.designsystem.component.NavigationItem
import com.bobbyesp.metadator.core.designsystem.component.RadioItem
import com.bobbyesp.metadator.core.designsystem.component.SectionHeader
import com.bobbyesp.metadator.core.designsystem.component.ShapedIcon
import com.bobbyesp.metadator.core.designsystem.component.SwitchItem
import com.bobbyesp.metadator.core.designsystem.component.ToggleChip
import com.bobbyesp.metadator.core.designsystem.component.TonalTextField
import com.bobbyesp.metadator.core.designsystem.component.readableWidth
import com.bobbyesp.metadator.core.designsystem.component.sidesOf
import com.bobbyesp.metadator.core.designsystem.theme.ExpressiveShapes
import com.bobbyesp.metadator.core.designsystem.theme.GroupShapes
import com.bobbyesp.metadator.core.designsystem.theme.LogotypeStyle
import com.bobbyesp.metadator.core.designsystem.theme.MetadatorGlyph
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.core.designsystem.theme.clipMorphing
import com.bobbyesp.metadator.core.designsystem.theme.isDynamicColorSupported
import com.bobbyesp.metadator.core.designsystem.theme.rememberMorphingShape
import com.bobbyesp.metadator.core.domain.library.FolderEntry
import com.bobbyesp.metadator.core.domain.library.FolderExclusion
import com.bobbyesp.metadator.core.model.BlurPreference
import com.bobbyesp.metadator.core.model.ImmersiveLyricsInfo
import com.bobbyesp.metadator.core.model.ItemKey
import com.bobbyesp.metadator.core.model.MultiValueMode
import com.bobbyesp.metadator.core.model.PaletteStyle
import com.bobbyesp.metadator.core.model.PreferredLyricsFormat
import com.bobbyesp.metadator.core.model.ThemeMode
import com.bobbyesp.metadator.core.model.UserSettings
import com.bobbyesp.metadator.core.model.WriteCacheRecommendation
import com.bobbyesp.metadator.core.model.WriteMode
import com.bobbyesp.metadator.core.navigation.About
import com.bobbyesp.metadator.core.navigation.AppearanceSettings
import com.bobbyesp.metadator.core.navigation.EditorSettings
import com.bobbyesp.metadator.core.navigation.LibrarySettings
import com.bobbyesp.metadator.core.navigation.LookupSettings
import com.bobbyesp.metadator.core.navigation.Navigator
import com.bobbyesp.metadator.core.navigation.Settings
import com.bobbyesp.metadator.core.ui.R as CoreUiR
import com.bobbyesp.metadator.core.ui.component.WriteCacheLimitCard
import com.bobbyesp.metadator.core.ui.component.WriteModeChoices
import com.bobbyesp.metadator.core.ui.viewmodel.LocalSnackbarHostState
import kotlinx.coroutines.launch
import org.koin.androidx.compose.koinViewModel

private const val APP_NAME = "Metadator"
private const val SOURCE_URL = "https://github.com/BobbyESP/Metadator"
private const val ISSUES_URL = "https://github.com/BobbyESP/Metadator/issues"
private const val PLAY_URL = "https://play.google.com/store/apps/details?id=com.bobbyesp.metadator"

/** Preset theme seed colors offered when dynamic color is off, starting with the default. */
private val SeedColors =
    listOf(
        UserSettings.DEFAULT_SEED_COLOR,
        UserSettings.LEGACY_SEED_COLOR,
        0xFF6750A4.toInt(),
        0xFF006A6A.toInt(),
        0xFF8B5000.toInt(),
        0xFFB3261E.toInt(),
        0xFF386A20.toInt(),
        0xFF984061.toInt(),
        0xFF00639B.toInt(),
    )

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

private fun LazyListScope.appearance(
    settings: UserSettings,
    update: ((UserSettings) -> UserSettings) -> Unit,
) {
    item(key = "theme-header", contentType = "header") {
        SectionHeader(stringResource(R.string.theme), Modifier.readableWidth())
    }
    item(key = "theme", contentType = "theme") {
        val system = stringResource(R.string.theme_system)
        val light = stringResource(R.string.theme_light)
        val dark = stringResource(R.string.theme_dark)
        val modes =
            remember(system, light, dark) {
                listOf(
                    Choice(ThemeMode.FollowSystem, system, Icons.Rounded.BrightnessAuto),
                    Choice(ThemeMode.Light, light, Icons.Rounded.LightMode),
                    Choice(ThemeMode.Dark, dark, Icons.Rounded.DarkMode),
                )
            }
        ConnectedChoices(
            choices = modes,
            selected = settings.themeMode,
            onSelect = { mode -> update { it.copy(themeMode = mode) } },
            fill = true,
            modifier = Modifier.readableWidth(),
        )
    }
    item(key = "colors-header", contentType = "header") {
        SectionHeader(stringResource(R.string.colors), Modifier.readableWidth())
    }
    item(key = "colors", contentType = "colors") {
        val dynamicAvailable = isDynamicColorSupported()
        Column(
            Modifier.readableWidth(),
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
        ) {
            SwitchItem(
                title = stringResource(R.string.dynamic_color),
                supportingText = stringResource(R.string.dynamic_color_description),
                icon = Icons.Rounded.Wallpaper,
                checked = settings.useDynamicColor && dynamicAvailable,
                enabled = dynamicAvailable,
                onCheckedChange = { checked -> update { it.copy(useDynamicColor = checked) } },
                shapes = GroupShapes.listItemShapes(0, 3),
            )
            SwitchItem(
                title = stringResource(R.string.pure_black),
                supportingText = stringResource(R.string.pure_black_description),
                icon = Icons.Rounded.Contrast,
                checked = settings.pureBlack,
                onCheckedChange = { checked -> update { it.copy(pureBlack = checked) } },
                shapes = GroupShapes.listItemShapes(1, 3),
            )
            SwitchItem(
                title = stringResource(R.string.color_from_cover),
                supportingText = stringResource(R.string.color_from_cover_description),
                icon = Icons.Rounded.Image,
                checked = settings.colorEditorFromArtwork,
                onCheckedChange = { checked ->
                    update { it.copy(colorEditorFromArtwork = checked) }
                },
                shapes = GroupShapes.listItemShapes(2, 3),
            )
        }
    }
    if (!settings.useDynamicColor || !isDynamicColorSupported()) {
        item(key = "seed-header", contentType = "header") {
            SectionHeader(stringResource(R.string.seed_color), Modifier.readableWidth())
        }
        item(key = "seed", contentType = "seed") {
            SeedColorPicker(settings.seedColor) { color -> update { it.copy(seedColor = color) } }
        }
        item(key = "palette-header", contentType = "header") {
            SectionHeader(stringResource(R.string.palette_style), Modifier.readableWidth())
        }
        item(key = "palette", contentType = "palette") {
            PaletteStylePicker(settings.paletteStyle) { style ->
                update { it.copy(paletteStyle = style) }
            }
        }
    }
    // Hide blur controls below Android 12 because RenderEffect blur is unsupported there.
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        item(key = "blur-header", contentType = "header") {
            SectionHeader(stringResource(R.string.blur), Modifier.readableWidth())
        }
        item(key = "blur", contentType = "blur") {
            val automatic = stringResource(R.string.blur_automatic)
            val light = stringResource(R.string.blur_light)
            val off = stringResource(R.string.blur_off)
            val choices =
                remember(automatic, light, off) {
                    listOf(
                        Choice(BlurPreference.Automatic, automatic, Icons.Rounded.BlurOn),
                        Choice(BlurPreference.Light, light, Icons.Rounded.BlurLinear),
                        Choice(BlurPreference.Off, off, Icons.Rounded.BlurOff),
                    )
                }
            Column(
                Modifier.readableWidth(),
                verticalArrangement = Arrangement.spacedBy(Spacing.small),
            ) {
                ConnectedChoices(
                    choices = choices,
                    selected = settings.blur,
                    onSelect = { blur -> update { it.copy(blur = blur) } },
                    fill = true,
                )
                Text(
                    stringResource(R.string.blur_description),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = Spacing.large),
                )
            }
        }
    }
    item(key = "immersive-lyrics-header", contentType = "header") {
        SectionHeader(
            stringResource(CoreUiR.string.immersive_lyrics_info),
            Modifier.readableWidth(),
        )
    }
    item(key = "immersive-lyrics", contentType = "immersive-lyrics") {
        val side = stringResource(CoreUiR.string.immersive_info_side)
        val top = stringResource(CoreUiR.string.immersive_info_top)
        val hidden = stringResource(CoreUiR.string.immersive_info_hidden)
        val choices =
            remember(side, top, hidden) {
                listOf(
                    Choice(ImmersiveLyricsInfo.Side, side, Icons.Rounded.ViewColumn),
                    Choice(ImmersiveLyricsInfo.Top, top, Icons.Rounded.ViewAgenda),
                    Choice(ImmersiveLyricsInfo.Hidden, hidden, Icons.Rounded.Lyrics),
                )
            }
        Column(
            Modifier.readableWidth(),
            verticalArrangement = Arrangement.spacedBy(Spacing.small),
        ) {
            ConnectedChoices(
                choices = choices,
                selected = settings.immersiveLyricsInfo,
                onSelect = { info -> update { it.copy(immersiveLyricsInfo = info) } },
                fill = true,
            )
            Text(
                stringResource(R.string.immersive_lyrics_info_description),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = Spacing.large),
            )
        }
    }
}

@Composable
private fun SeedColorPicker(selected: Int, onSelect: (Int) -> Unit) {
    FlowRow(
        modifier = Modifier.readableWidth().padding(horizontal = Spacing.small),
        horizontalArrangement = Arrangement.spacedBy(Spacing.medium),
        verticalArrangement = Arrangement.spacedBy(Spacing.medium),
    ) {
        SeedColors.forEach { color -> SeedColor(color, color == selected) { onSelect(color) } }
    }
}

/** Color swatch that morphs from a circle into a scalloped cookie shape when selected. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SeedColor(color: Int, selected: Boolean, onClick: () -> Unit) {
    val motion = MaterialTheme.motionScheme
    val swatch = Color(color)
    val scale by
        animateFloatAsState(
            targetValue = if (selected) 1.15f else 1f,
            animationSpec = motion.fastSpatialSpec(),
            label = "SeedScale",
        )
    val toCookie =
        animateFloatAsState(
            targetValue = if (selected) 1f else 0f,
            animationSpec = motion.fastSpatialSpec(),
            label = "SeedShape",
        )
    val circle = remember { PolygonShape.circle() }
    val cookie = remember { ExpressiveShapes.cookie(9) }
    val shape = rememberMorphingShape(circle, cookie) { toCookie.value }
    // Use clipMorphing on a Box instead of Surface(shape = ...), which freezes the initial shape.
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            Modifier.size(52.dp)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .clipMorphing(shape)
                .background(swatch)
                .selectable(selected = selected, role = Role.RadioButton, onClick = onClick),
    ) {
        AnimatedVisibility(
            visible = selected,
            enter = scaleIn(motion.fastSpatialSpec()) + fadeIn(motion.fastEffectsSpec()),
            exit = scaleOut(motion.fastEffectsSpec()) + fadeOut(motion.fastEffectsSpec()),
        ) {
            Icon(
                Icons.Rounded.Check,
                contentDescription = null,
                tint = if (swatch.luminance() > 0.5f) Color.Black else Color.White,
            )
        }
    }
}

@Composable
private fun PaletteStylePicker(selected: PaletteStyle, onSelect: (PaletteStyle) -> Unit) {
    FlowRow(
        modifier = Modifier.readableWidth().padding(horizontal = Spacing.small),
        horizontalArrangement = Arrangement.spacedBy(Spacing.small),
    ) {
        PaletteStyle.entries.forEach { style ->
            ToggleChip(
                selected = style == selected,
                onClick = { onSelect(style) },
                label = stringResource(style.label),
            )
        }
    }
}

private val PaletteStyle.label: Int
    get() =
        when (this) {
            PaletteStyle.TonalSpot -> R.string.palette_tonal_spot
            PaletteStyle.Neutral -> R.string.palette_neutral
            PaletteStyle.Vibrant -> R.string.palette_vibrant
            PaletteStyle.Expressive -> R.string.palette_expressive
            PaletteStyle.Rainbow -> R.string.palette_rainbow
            PaletteStyle.FruitSalad -> R.string.palette_fruit_salad
            PaletteStyle.Monochrome -> R.string.palette_monochrome
            PaletteStyle.Fidelity -> R.string.palette_fidelity
            PaletteStyle.Content -> R.string.palette_content
        }

/**
 * Multi-value separator input. Keeps local text while focused so asynchronous DataStore writes do
 * not fight typing, and reverts to the last saved value if left blank on blur.
 */
@Composable
private fun SeparatorField(saved: String, onChange: (String) -> Unit, modifier: Modifier) {
    var text by rememberSaveable { mutableStateOf(saved) }
    var focused by remember { mutableStateOf(false) }
    LaunchedEffect(saved, focused) { if (!focused) text = saved }
    TonalTextField(
        value = text,
        onValueChange = { value ->
            if (value.length <= SEPARATOR_MAX_LENGTH) {
                text = value
                if (value.isNotEmpty()) onChange(value)
            }
        },
        label = stringResource(R.string.separator),
        supportingText = stringResource(R.string.separator_description),
        modifier = modifier.onFocusChanged { focused = it.isFocused },
    )
}

private const val SEPARATOR_MAX_LENGTH = 5

private fun LazyListScope.library(
    settings: UserSettings,
    folders: List<FolderEntry>?,
    update: ((UserSettings) -> UserSettings) -> Unit,
    onFolderExcluded: (path: String, excluded: Boolean) -> Unit,
) {
    item(key = "listed", contentType = "switches") {
        Column(
            Modifier.readableWidth(),
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
        ) {
            SwitchItem(
                title = stringResource(R.string.include_non_music),
                supportingText = stringResource(R.string.include_non_music_description),
                icon = Icons.Rounded.Mic,
                checked = settings.includeNonMusic,
                onCheckedChange = { checked -> update { it.copy(includeNonMusic = checked) } },
                shapes = GroupShapes.listItemShapes(0, 3),
            )
            SwitchItem(
                title = stringResource(R.string.include_system_sounds),
                supportingText = stringResource(R.string.include_system_sounds_description),
                icon = Icons.Rounded.Notifications,
                checked = settings.includeSystemSounds,
                onCheckedChange = { checked -> update { it.copy(includeSystemSounds = checked) } },
                shapes = GroupShapes.listItemShapes(1, 3),
            )
            SwitchItem(
                title = stringResource(R.string.show_unsupported_formats),
                supportingText = stringResource(R.string.show_unsupported_formats_description),
                icon = Icons.Rounded.MusicOff,
                checked = settings.showUnsupportedFormats,
                onCheckedChange = { checked ->
                    update { it.copy(showUnsupportedFormats = checked) }
                },
                shapes = GroupShapes.listItemShapes(2, 3),
            )
        }
    }
    item(key = "rows-header", contentType = "header") {
        SectionHeader(stringResource(R.string.library_songs), Modifier.readableWidth())
    }
    item(key = "file-names", contentType = "switch") {
        SwitchItem(
            title = stringResource(R.string.show_file_names),
            supportingText = stringResource(R.string.show_file_names_description),
            icon = Icons.Rounded.Description,
            checked = settings.showFileNames,
            onCheckedChange = { checked -> update { it.copy(showFileNames = checked) } },
            modifier = Modifier.readableWidth(),
        )
    }
    item(key = "folders-header", contentType = "header") {
        SectionHeader(stringResource(R.string.library_folders), Modifier.readableWidth())
    }
    item(key = "folders-description", contentType = "description") {
        Text(
            stringResource(R.string.library_folders_description),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier =
                Modifier.readableWidth()
                    .padding(start = Spacing.small, end = Spacing.small, bottom = Spacing.medium),
        )
    }
    if (folders != null && folders.isEmpty()) {
        item(key = "folders-empty", contentType = "description") {
            Text(
                stringResource(R.string.library_folders_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.readableWidth().padding(horizontal = Spacing.small),
            )
        }
    }
    itemsIndexed(
        items = folders.orEmpty(),
        key = { _, folder -> ItemKey.of("folder", folder.path) },
        contentType = { _, _ -> "folder" },
    ) { index, folder ->
        val included = folder.exclusion == FolderExclusion.Included
        val count =
            pluralStringResource(R.plurals.folder_songs, folder.trackCount, folder.trackCount)
        SwitchItem(
            title = folder.label,
            supportingText =
                if (folder.exclusion == FolderExclusion.ExcludedByParent) {
                    "$count\n${stringResource(R.string.folder_excluded_by_parent)}"
                } else count,
            icon = if (included) Icons.Rounded.Folder else Icons.Rounded.FolderOff,
            checked = included,
            enabled = folder.exclusion != FolderExclusion.ExcludedByParent,
            onCheckedChange = { checked -> onFolderExcluded(folder.path, !checked) },
            shapes = GroupShapes.listItemShapes(index, folders.orEmpty().size),
            modifier =
                Modifier.readableWidth()
                    .padding(
                        start = Spacing.large * folder.depth.coerceAtMost(MAX_FOLDER_INDENT),
                        top = if (index > 0) ListItemDefaults.SegmentedGap else 0.dp,
                    ),
        )
    }
}

/** Maximum folder nesting indent so deeply nested paths stay readable on narrow screens. */
private const val MAX_FOLDER_INDENT = 3

private fun LazyListScope.editor(
    settings: UserSettings,
    recommendation: WriteCacheRecommendation,
    safetyCacheBytes: Long,
    update: ((UserSettings) -> UserSettings) -> Unit,
    onClearSafetyCache: () -> Unit,
    onClearHistory: () -> Unit,
) {
    item(key = "write-mode-header", contentType = "header") {
        SectionHeader(stringResource(CoreUiR.string.write_mode_section), Modifier.readableWidth())
    }
    item(key = "write-mode", contentType = "write-mode") {
        WriteModeChoices(
            mode = settings.writeMode,
            onSelect = { mode -> update { it.copy(writeMode = mode) } },
            modifier = Modifier.readableWidth(),
        )
    }
    item(key = "write-cache", contentType = "write-cache") {
        val motion = MaterialTheme.motionScheme
        AnimatedVisibility(
            visible = settings.writeMode == WriteMode.Safe,
            enter =
                expandVertically(motion.defaultSpatialSpec()) + fadeIn(motion.defaultEffectsSpec()),
            exit = shrinkVertically(motion.fastSpatialSpec()) + fadeOut(motion.fastEffectsSpec()),
        ) {
            WriteCacheLimitCard(
                limitMb = settings.writeCacheLimitMb,
                recommendation = recommendation,
                usedBytes = safetyCacheBytes,
                onLimitChange = { mb -> update { it.copy(writeCacheLimitMb = mb) } },
                onClearCache = onClearSafetyCache,
                modifier = Modifier.readableWidth().padding(top = Spacing.medium),
            )
        }
    }
    item(key = "multi-header", contentType = "header") {
        SectionHeader(stringResource(R.string.multi_values), Modifier.readableWidth())
    }
    item(key = "multi", contentType = "multi") {
        Column(
            Modifier.readableWidth(),
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
        ) {
            RadioItem(
                title = stringResource(R.string.multi_separate),
                supportingText = stringResource(R.string.multi_separate_description),
                selected = settings.multiValueMode == MultiValueMode.Separate,
                onClick = { update { it.copy(multiValueMode = MultiValueMode.Separate) } },
                shapes = GroupShapes.listItemShapes(0, 2),
            )
            RadioItem(
                title = stringResource(R.string.multi_joined),
                supportingText = stringResource(R.string.multi_joined_description),
                selected = settings.multiValueMode == MultiValueMode.Joined,
                onClick = { update { it.copy(multiValueMode = MultiValueMode.Joined) } },
                shapes = GroupShapes.listItemShapes(1, 2),
            )
        }
    }
    item(key = "separator", contentType = "separator") {
        SeparatorField(
            saved = settings.multiValueSeparator,
            onChange = { value -> update { it.copy(multiValueSeparator = value) } },
            modifier = Modifier.readableWidth().padding(top = Spacing.medium),
        )
    }
    item(key = "gap", contentType = "gap") { Box(Modifier.padding(top = Spacing.small)) }
    item(key = "warn-small-cover", contentType = "switch") {
        SwitchItem(
            title = stringResource(R.string.warn_small_cover),
            supportingText = stringResource(R.string.warn_small_cover_description),
            icon = Icons.Rounded.Image,
            checked = settings.warnSmallArtwork,
            onCheckedChange = { checked -> update { it.copy(warnSmallArtwork = checked) } },
            modifier = Modifier.readableWidth(),
        )
    }
    item(key = "lyrics-format-header", contentType = "header") {
        SectionHeader(stringResource(R.string.lyrics_settings_section), Modifier.readableWidth())
    }
    item(key = "lyrics-format-description", contentType = "description") {
        Text(
            stringResource(R.string.lyrics_preferred_format_description),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier =
                Modifier.readableWidth()
                    .padding(start = Spacing.small, end = Spacing.small, bottom = Spacing.medium),
        )
    }
    item(key = "lyrics-format", contentType = "lyrics-format") {
        Column(
            Modifier.readableWidth(),
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
        ) {
            val formats =
                listOf(
                    Triple(
                        PreferredLyricsFormat.EnhancedLrc,
                        CoreUiR.string.lyrics_format_enhanced_lrc,
                        R.string.lyrics_format_enhanced_lrc_description,
                    ),
                    Triple(
                        PreferredLyricsFormat.StandardLrc,
                        CoreUiR.string.lyrics_format_standard_lrc,
                        R.string.lyrics_format_standard_lrc_description,
                    ),
                    Triple(
                        PreferredLyricsFormat.Ttml,
                        CoreUiR.string.lyrics_format_ttml,
                        R.string.lyrics_format_ttml_description,
                    ),
                    Triple(
                        PreferredLyricsFormat.Lyricsfile,
                        CoreUiR.string.lyrics_format_lyricsfile,
                        R.string.lyrics_format_lyricsfile_description,
                    ),
                )
            formats.forEachIndexed { index, (format, titleId, descId) ->
                RadioItem(
                    title = stringResource(titleId),
                    supportingText = stringResource(descId),
                    selected = settings.preferredLyricsFormat == format,
                    onClick = { update { it.copy(preferredLyricsFormat = format) } },
                    shapes = GroupShapes.listItemShapes(index, formats.size),
                )
            }
        }
    }
    item(key = "lrc-options", contentType = "lrc-options") {
        val motion = MaterialTheme.motionScheme
        val isLrc =
            settings.preferredLyricsFormat == PreferredLyricsFormat.EnhancedLrc ||
                settings.preferredLyricsFormat == PreferredLyricsFormat.StandardLrc
        AnimatedVisibility(
            visible = isLrc,
            enter =
                expandVertically(motion.defaultSpatialSpec()) + fadeIn(motion.defaultEffectsSpec()),
            exit = shrinkVertically(motion.fastSpatialSpec()) + fadeOut(motion.fastEffectsSpec()),
        ) {
            val count =
                if (settings.preferredLyricsFormat == PreferredLyricsFormat.EnhancedLrc) 4 else 3
            Column(
                Modifier.readableWidth().padding(top = Spacing.medium),
                verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
            ) {
                SwitchItem(
                    title = stringResource(R.string.lrc_include_headers),
                    supportingText = stringResource(R.string.lrc_include_headers_description),
                    icon = Icons.Rounded.Description,
                    checked = settings.lrcIncludeHeaders,
                    onCheckedChange = { checked ->
                        update { it.copy(lrcIncludeHeaders = checked) }
                    },
                    shapes = GroupShapes.listItemShapes(0, count),
                )
                SwitchItem(
                    title = stringResource(R.string.lrc_millisecond_precision),
                    supportingText = stringResource(R.string.lrc_millisecond_precision_description),
                    icon = Icons.Rounded.Lyrics,
                    checked = settings.lrcMillisecondPrecision,
                    onCheckedChange = { checked ->
                        update { it.copy(lrcMillisecondPrecision = checked) }
                    },
                    shapes = GroupShapes.listItemShapes(1, count),
                )
                SwitchItem(
                    title = stringResource(R.string.lrc_include_gap_markers),
                    supportingText = stringResource(R.string.lrc_include_gap_markers_description),
                    icon = Icons.Rounded.Lyrics,
                    checked = settings.lrcIncludeGapMarkers,
                    onCheckedChange = { checked ->
                        update { it.copy(lrcIncludeGapMarkers = checked) }
                    },
                    shapes = GroupShapes.listItemShapes(2, count),
                )
                if (settings.preferredLyricsFormat == PreferredLyricsFormat.EnhancedLrc) {
                    SwitchItem(
                        title = stringResource(R.string.lrc_include_word_end_times),
                        supportingText =
                            stringResource(R.string.lrc_include_word_end_times_description),
                        icon = Icons.Rounded.Lyrics,
                        checked = settings.lrcIncludeWordEndTimes,
                        onCheckedChange = { checked ->
                            update { it.copy(lrcIncludeWordEndTimes = checked) }
                        },
                        shapes = GroupShapes.listItemShapes(3, 4),
                    )
                }
            }
        }
    }
    item(key = "history-header", contentType = "header") {
        SectionHeader(stringResource(R.string.history), Modifier.readableWidth())
    }
    item(key = "clear-history", contentType = "link") {
        NavigationItem(
            title = stringResource(R.string.clear_history),
            supportingText = stringResource(R.string.clear_history_description),
            icon = Icons.Rounded.DeleteSweep,
            onClick = onClearHistory,
            showChevron = false,
            modifier = Modifier.readableWidth(),
        )
    }
}
