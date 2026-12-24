/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.di

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import coil3.imageLoader
import com.bobbyesp.metadator.BuildConfig
import com.bobbyesp.metadator.ScreenReporter
import com.bobbyesp.metadator.analytics.api.CrashContext
import com.bobbyesp.metadator.analytics.api.CrashKey
import com.bobbyesp.metadator.core.common.AppDispatchers
import com.bobbyesp.metadator.core.common.AppInfo
import com.bobbyesp.metadator.core.common.StringProvider
import com.bobbyesp.metadator.core.data.AndroidStringProvider
import com.bobbyesp.metadator.core.data.ContentResolverLyricsTextFiles
import com.bobbyesp.metadator.core.data.DataStoreSettingsRepository
import com.bobbyesp.metadator.core.data.DataStoreUsageStore
import com.bobbyesp.metadator.core.data.FileLyricsDrafts
import com.bobbyesp.metadator.core.data.createSettingsDataStore
import com.bobbyesp.metadator.core.database.MetadatorDatabase
import com.bobbyesp.metadator.core.database.RoomTagBackupStore
import com.bobbyesp.metadator.core.database.RoomTrackTagCache
import com.bobbyesp.metadator.core.database.TagBackupFiles
import com.bobbyesp.metadator.core.domain.analytics.BatchReporter
import com.bobbyesp.metadator.core.domain.analytics.EditReporter
import com.bobbyesp.metadator.core.domain.analytics.LibraryProfiler
import com.bobbyesp.metadator.core.domain.analytics.LyricsEditorReporter
import com.bobbyesp.metadator.core.domain.analytics.SaveRecorder
import com.bobbyesp.metadator.core.domain.analytics.UsageStore
import com.bobbyesp.metadator.core.domain.analytics.UsageTracker
import com.bobbyesp.metadator.core.domain.batch.BatchRunner
import com.bobbyesp.metadator.core.domain.editor.LoadTrackUseCase
import com.bobbyesp.metadator.core.domain.library.ObserveAllFoldersHiddenUseCase
import com.bobbyesp.metadator.core.domain.library.audioQuery
import com.bobbyesp.metadator.core.domain.library.deviceLibrary
import com.bobbyesp.metadator.core.domain.lookup.LookupService
import com.bobbyesp.metadator.core.domain.lyrics.FindLyricsUseCase
import com.bobbyesp.metadator.core.domain.lyrics.LoadLyricsUseCase
import com.bobbyesp.metadator.core.domain.lyrics.LyricsDrafts
import com.bobbyesp.metadator.core.domain.lyrics.LyricsEditorBridge
import com.bobbyesp.metadator.core.domain.lyrics.LyricsTextFiles
import com.bobbyesp.metadator.core.domain.lyrics.PublishLyricsUseCase
import com.bobbyesp.metadator.core.domain.lyrics.batch.FindBatchLyricsUseCase
import com.bobbyesp.metadator.core.domain.lyrics.batch.LoadLyricsTargetsUseCase
import com.bobbyesp.metadator.core.domain.lyrics.editor.OpenLyricsEditorUseCase
import com.bobbyesp.metadator.core.domain.lyrics.editor.RenderLyricsOutputUseCase
import com.bobbyesp.metadator.core.domain.lyrics.editor.SaveEditedLyricsUseCase
import com.bobbyesp.metadator.core.domain.save.LoadEditHistoryUseCase
import com.bobbyesp.metadator.core.domain.save.RestoreBackupUseCase
import com.bobbyesp.metadator.core.domain.save.SaveTagChangesUseCase
import com.bobbyesp.metadator.core.domain.settings.SettingsRepository
import com.bobbyesp.metadator.core.network.HttpClientFactory
import com.bobbyesp.metadator.core.network.KtorArtworkDownloader
import com.bobbyesp.metadator.core.ui.artwork.AndroidArtworkAccentSource
import com.bobbyesp.metadator.core.ui.artwork.ArtworkAccentSource
import com.bobbyesp.metadator.core.ui.component.clearArtworkWashes
import com.bobbyesp.metadator.feature.batch.batchModule
import com.bobbyesp.metadator.feature.editor.editorModule
import com.bobbyesp.metadator.feature.library.libraryModule
import com.bobbyesp.metadator.feature.lyrics.lyricsModule
import com.bobbyesp.metadator.feature.player.playerModule
import com.bobbyesp.metadator.feature.settings.settingsModule
import com.bobbyesp.metadator.library.api.AudioFileInfo
import com.bobbyesp.metadator.library.api.AudioFileOpener
import com.bobbyesp.metadator.library.api.AudioLibrary
import com.bobbyesp.metadator.library.api.MediaIndexer
import com.bobbyesp.metadator.library.api.TrackTagCache
import com.bobbyesp.metadator.library.api.WriteAccess
import com.bobbyesp.metadator.library.mediastore.ActivityResultHost
import com.bobbyesp.metadator.library.mediastore.ContentResolverFileInfo
import com.bobbyesp.metadator.library.mediastore.ContentResolverFileOpener
import com.bobbyesp.metadator.library.mediastore.MediaStoreAudioLibrary
import com.bobbyesp.metadator.library.mediastore.MediaStoreIndexer
import com.bobbyesp.metadator.library.mediastore.MediaStoreWriteAccess
import com.bobbyesp.metadator.library.mediastore.RecoverableAccessCache
import com.bobbyesp.metadator.lookup.api.ArtworkDownloader
import com.bobbyesp.metadator.lookup.deezer.DeezerProvider
import com.bobbyesp.metadator.lookup.musicbrainz.MusicBrainzProvider
import com.bobbyesp.metadator.lyrics.api.LyricsProvider
import com.bobbyesp.metadator.lyrics.api.LyricsPublisher
import com.bobbyesp.metadator.lyrics.lrclib.LrcLibProvider
import com.bobbyesp.metadator.lyrics.lrclib.LrcLibPublisher
import com.bobbyesp.metadator.player.api.AudioPreviewPlayerFactory
import com.bobbyesp.metadator.player.api.PlayerController
import com.bobbyesp.metadator.player.media3.Media3AudioPreviewPlayerFactory
import com.bobbyesp.metadator.player.media3.Media3PlayerController
import com.bobbyesp.metadator.tags.api.TagReader
import com.bobbyesp.metadator.tags.api.TagWriter
import com.bobbyesp.metadator.tags.api.WriteSafetyCache
import com.bobbyesp.metadator.tags.api.WriteSafetySettings
import com.bobbyesp.metadator.tags.api.backup.TagBackupStore
import com.bobbyesp.metadator.tags.taglib.FileWriteSafetyCache
import com.bobbyesp.metadator.tags.taglib.TagLibTagFiles
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.dsl.viewModelOf
import org.koin.core.qualifier.named
import org.koin.dsl.binds
import org.koin.dsl.module

/** Work that must outlive a screen (a batch edit) runs here. */
val AppScope = named("app")

/** The player is driven from the main thread, as Media3 requires. */
val MainScope = named("main")

private val appModule = module {
    single { AppDispatchers() }
    single<CoroutineScope>(AppScope) { CoroutineScope(SupervisorJob() + Dispatchers.Default) }
    single<CoroutineScope>(MainScope) {
        CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    }
    single {
        AppInfo(
            versionName = BuildConfig.VERSION_NAME,
            versionCode = BuildConfig.VERSION_CODE.toLong(),
            isPlayStoreBuild = BuildConfig.FLAVOR == "playstore",
        )
    }
    single<StringProvider> { AndroidStringProvider(androidContext()) }
    single<ArtworkAccentSource> { AndroidArtworkAccentSource(androidContext(), get()) }
    single<DataStore<Preferences>> { createSettingsDataStore(androidContext()) }
    single<SettingsRepository> { DataStoreSettingsRepository(get()) }
    single<UsageStore> { DataStoreUsageStore(get()) }
    single<LyricsDrafts> {
        FileLyricsDrafts(
            File(androidContext().cacheDir, "lyrics-drafts"),
            get(AppScope),
            get<AppDispatchers>().io,
        )
    }
    viewModelOf(::ScreenReporter)
}

// Binds every engine contract to its implementation in one place so swapping TagLib, the library,
// or a metadata provider only changes this module.
private val engineModule = module {
    single { MetadatorDatabase.build(androidContext()) }
    single<TagBackupStore> {
        RoomTagBackupStore(
            dao = get<MetadatorDatabase>().tagBackups(),
            files = TagBackupFiles(File(androidContext().filesDir, "backups")),
            dispatchers = get(),
        )
    }

    single { RecoverableAccessCache() }
    single { ActivityResultHost() }
    single<AudioFileOpener> { ContentResolverFileOpener(androidContext(), get()) }
    single<TrackTagCache> { RoomTrackTagCache(get<MetadatorDatabase>().trackTags()) }
    single<AudioLibrary> {
        val crashContext = get<CrashContext>()
        deviceLibrary(
            source =
                MediaStoreAudioLibrary(
                    androidContext(),
                    get(),
                    get<SettingsRepository>().audioQuery(),
                    onCounted = { crashContext.set(CrashKey.DeviceLibrary(it.toLong())) },
                ),
            settings = get(),
            reader = get(),
            cache = get(),
            scope = get(AppScope),
        )
    }
    single<AudioFileInfo> { ContentResolverFileInfo(androidContext(), get()) }
    single<WriteAccess> { MediaStoreWriteAccess(androidContext(), get(), get(), get()) }
    single<MediaIndexer> {
        val context = androidContext()
        MediaStoreIndexer(
            context = context,
            dispatchers = get(),
            onRescanned = {
                context.imageLoader.memoryCache?.clear()
                clearArtworkWashes()
            },
        )
    }
    single {
        FileWriteSafetyCache(
            directory = File(androidContext().cacheDir, "write-backup"),
            dispatchers = get(),
        )
    } binds arrayOf(WriteSafetyCache::class)
    single {
        val settingsRepo: SettingsRepository = get()
        TagLibTagFiles(
            opener = get(),
            dispatchers = get(),
            safetyCache = get(),
            writeSettings = {
                val current = settingsRepo.settings.first()
                WriteSafetySettings(current.writeMode, current.writeCacheLimitMb)
            },
        )
    } binds arrayOf(TagReader::class, TagWriter::class)

    single { HttpClientFactory.create(HttpClientFactory.userAgent(BuildConfig.VERSION_NAME)) }
    single<ArtworkDownloader> { KtorArtworkDownloader(get()) }
    single { MusicBrainzProvider(get()) }
    single { DeezerProvider(get()) }
    single<LyricsProvider> { LrcLibProvider(get()) }
    single<LyricsPublisher> { LrcLibPublisher(get(), get<AppDispatchers>().default) }
    single<LyricsTextFiles> { ContentResolverLyricsTextFiles(androidContext(), get()) }

    single<PlayerController> {
        val library: AudioLibrary = get()
        val dispatchers: AppDispatchers = get()
        Media3PlayerController(
            context = androidContext(),
            scope = get(MainScope),
            resolveTracks = { ids -> ids.mapNotNull { library.track(it) } },
            ioDispatcher = dispatchers.io,
        )
    }
    single<AudioPreviewPlayerFactory> { Media3AudioPreviewPlayerFactory(androidContext(), get()) }
}

private val domainModule = module {
    factory { ObserveAllFoldersHiddenUseCase(get(), get()) }
    factory { LoadTrackUseCase(get(), get(), get()) }
    factory { SaveTagChangesUseCase(get(), get(), get(), get(), get()) }
    factory { RestoreBackupUseCase(get(), get(), get(), get(), get()) }
    factory { LoadEditHistoryUseCase(get()) }
    factory { FindLyricsUseCase(get()) }
    factory { PublishLyricsUseCase(get()) }
    factory { OpenLyricsEditorUseCase(get(), get(), get()) }
    factory { SaveEditedLyricsUseCase(get(), get(), get(), get(), get()) }
    factory { RenderLyricsOutputUseCase(get()) }
    factory { LoadLyricsUseCase(get(), get()) }
    factory { LoadLyricsTargetsUseCase(get(), get(), get()) }
    factory { FindBatchLyricsUseCase(get(), settingsRepository = get()) }
    single { LyricsEditorBridge() }
    single { LookupService(listOf(get<MusicBrainzProvider>(), get<DeezerProvider>()), get()) }
    single { BatchRunner(get(AppScope), get(), get()) }

    single { SaveRecorder(get(), get(), get(), get(AppScope)) }
    single { EditReporter(get(), get()) }
    single { LyricsEditorReporter(get(), get()) }
    single { BatchReporter(get(), get(), get()) }
    single { LibraryProfiler(get(), get(), get(), get(AppScope)) }
    single { UsageTracker(get(), get(), get(), get(AppScope)) }
}

val appModules =
    listOf(
        appModule,
        engineModule,
        domainModule,
        analyticsModule,
        libraryModule,
        editorModule,
        lyricsModule,
        batchModule,
        playerModule,
        settingsModule,
    )
