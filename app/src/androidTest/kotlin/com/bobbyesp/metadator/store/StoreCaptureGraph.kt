/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.store

import android.content.Context
import android.net.Uri
import com.bobbyesp.metadator.core.domain.analytics.UsageStore
import com.bobbyesp.metadator.core.domain.lookup.LookupService
import com.bobbyesp.metadator.core.domain.settings.SettingsRepository
import com.bobbyesp.metadator.core.model.UserSettings
import com.bobbyesp.metadator.di.appModules
import com.bobbyesp.metadator.lookup.api.ArtworkDownloader
import com.bobbyesp.metadator.lookup.api.DownloadedImage
import com.bobbyesp.metadator.lookup.api.LookupCandidate
import com.bobbyesp.metadator.lookup.api.LookupQuery
import com.bobbyesp.metadator.lookup.api.LookupResult
import com.bobbyesp.metadator.lookup.api.MetadataProvider
import com.bobbyesp.metadator.lyrics.api.Lyrics
import com.bobbyesp.metadator.lyrics.api.LyricsProvider
import com.bobbyesp.metadator.lyrics.api.LyricsQuery
import com.bobbyesp.metadator.lyrics.api.LyricsResult
import com.bobbyesp.metadator.lyrics.api.format.Lrc
import com.bobbyesp.metadator.tags.api.model.TagField
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import org.koin.android.ext.koin.androidContext
import org.koin.core.Koin
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module

/**
 * Starts the app's graph anew with settings of its own, so that the screenshots do not depend on
 * the device's and use the brand's colors rather than the wallpaper's.
 */
internal fun startStoreGraph(context: Context): Koin {
    stopKoin()
    return startKoin {
        androidContext(context.applicationContext)
        modules(appModules + deviceModule())
    }
        .koin
}

private fun deviceModule() = module {
    single<SettingsRepository> { InMemorySettings() }
    // The app's own store holds a file that the graph started before this one still has open.
    single<UsageStore> { NoUsage }
}

/** Replaces what is looked up online with what [library]'s own files say. */
internal fun Koin.answerFrom(library: SampleLibrary, context: Context) {
    val song = library.featured
    val cover = checkNotNull(song.cover)
    val coverFile = File(context.cacheDir, "store-cover").apply { writeBytes(cover.data) }
    val coverUrl = Uri.fromFile(coverFile).toString()

    fun values(field: TagField) = song.tags[field.key]
    val number = values(TagField.TrackNumber).firstOrNull()?.split('/').orEmpty()
    val musicBrainz =
        LookupCandidate(
            providerId = UserSettings.PROVIDER_MUSICBRAINZ,
            providerName = "MusicBrainz",
            id = "1",
            title = song.title,
            artists = values(TagField.Artist),
            album = song.album,
            albumArtists = values(TagField.AlbumArtist).ifEmpty { values(TagField.Artist).take(1) },
            date = values(TagField.Date).firstOrNull(),
            trackNumber = number.getOrNull(0)?.toIntOrNull(),
            trackTotal =
                (number.getOrNull(1)
                        ?: TagField.TrackTotalKeys.firstNotNullOfOrNull { song.tags.first(it) })
                    ?.toIntOrNull(),
            genres = values(TagField.Genre),
            durationMs = song.durationMs,
            artworkUrl = coverUrl,
            artworkThumbnailUrl = coverUrl,
        )
    // Deezer's search gives no genres.
    val deezer =
        musicBrainz.copy(
            providerId = UserSettings.PROVIDER_DEEZER,
            providerName = "Deezer",
            genres = emptyList(),
        )

    loadModules(
        listOf(
            module {
                single {
                    LookupService(listOf(OneMatch(musicBrainz), OneMatch(deezer)), get())
                }
                single<ArtworkDownloader> {
                    object : ArtworkDownloader {
                        override suspend fun download(url: String) =
                            DownloadedImage(cover.data, cover.mimeType)
                    }
                }
                single<LyricsProvider> { LibraryLyrics(library) }
            }
        ),
        allowOverride = true,
    )
}

private class OneMatch(private val candidate: LookupCandidate) : MetadataProvider {
    override val id = candidate.providerId
    override val displayName = candidate.providerName
    override val providesArtwork = true

    override suspend fun search(query: LookupQuery) = LookupResult.Success(listOf(candidate))
}

private class LibraryLyrics(private val library: SampleLibrary) : LyricsProvider {
    override val displayName = "LRCLIB"

    override suspend fun find(query: LyricsQuery): LyricsResult {
        val text = library.lyricsOf(query.title) ?: return LyricsResult.NotFound
        val synced = Lrc.isSynced(text)
        return LyricsResult.Found(
            Lyrics(plain = text.takeUnless { synced }, synced = text.takeIf { synced })
        )
    }
}

private class InMemorySettings : SettingsRepository {
    // The guide of a first batch edit would cover the screen being taken.
    override val settings =
        MutableStateFlow(UserSettings(useDynamicColor = false, hasSeenBatchWriteModeGuide = true))

    override suspend fun update(transform: (UserSettings) -> UserSettings) {
        settings.value = transform(settings.value)
    }
}

private object NoUsage : UsageStore {
    override suspend fun countSave(known: Int) = known + 1

    override suspend fun profiledAt() = Long.MAX_VALUE

    override suspend fun setProfiledAt(epochMillis: Long) = Unit
}
