/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.domain.library

import com.bobbyesp.metadator.core.model.CollectionType
import com.bobbyesp.metadator.core.model.ContentRef
import com.bobbyesp.metadator.core.model.SortOrder
import com.bobbyesp.metadator.core.model.Track
import com.bobbyesp.metadator.core.model.TrackId
import com.bobbyesp.metadator.core.model.TrackSort
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LibraryQueriesTest {
    private fun track(
        id: Long,
        title: String,
        artist: String? = "Artist",
        album: String? = "Album",
        year: Int? = 2000,
        track: Int? = id.toInt(),
        name: String = "$title.mp3",
        mime: String = "audio/mpeg",
    ) =
        Track(
            id = TrackId(id),
            ref = ContentRef("content://$id"),
            title = title,
            artist = artist,
            album = album,
            albumArtist = artist,
            albumId = 1,
            durationMs = id * 1000,
            trackNumber = track,
            discNumber = null,
            year = year,
            genre = "Rock",
            mimeType = mime,
            sizeBytes = 1,
            displayName = name,
            folder = "Music/$album/",
            dateAddedEpochSeconds = id,
            dateModifiedEpochSeconds = id,
            artworkRef = null,
        )

    private val tracks =
        listOf(
            track(1, "Come Together", artist = "The Beatles", album = "Abbey Road"),
            track(2, "Halo", artist = "Beyoncé", album = null, year = null),
            track(3, "Ünder Pressure", artist = "Queen", name = "under.flac"),
        )

    @Test
    fun `every search term has to match some field`() {
        assertEquals(
            listOf(1L),
            tracks.filtered(LibraryFilter(search = "beatles abbey")).map { it.id.value },
        )
        assertEquals(
            listOf(2L),
            tracks.filtered(LibraryFilter(search = "beyonce")).map { it.id.value },
        )
        assertEquals(
            emptyList<Long>(),
            tracks.filtered(LibraryFilter(search = "beatles queen")).map { it.id.value },
        )
    }

    @Test
    fun `search finds a song by its file name and extension`() {
        val files =
            listOf(
                track(1, "Track 01", name = "01 - Intro (demo).flac"),
                track(2, "Other", name = "other.mp3"),
            )

        fun search(text: String) = files.filtered(LibraryFilter(search = text)).map { it.id.value }

        assertEquals(listOf(1L), search("intro demo"))
        assertEquals(listOf(1L), search(".flac"))
        assertEquals(listOf(1L), search("01 - Intro (demo).flac"))
        assertEquals(listOf(2L), search("other.mp3"))
    }

    @Test
    fun `needs attention leaves out files the app cannot edit`() {
        val files =
            listOf(
                track(1, "Tagless", artist = null),
                track(2, "Melody", artist = null, name = "melody.mid", mime = "audio/midi"),
            )

        assertEquals(
            listOf(1L),
            files.filtered(LibraryFilter(needsAttention = true)).map { it.id.value },
        )
        assertEquals(1, files.count { it.needsFixing })
    }

    @Test
    fun `needs attention finds songs missing essentials`() {
        assertEquals(
            listOf(2L),
            tracks.filtered(LibraryFilter(needsAttention = true)).map { it.id.value },
        )
    }

    @Test
    fun `format filter uses the extension`() {
        assertEquals(
            listOf(3L),
            tracks.filtered(LibraryFilter(formats = setOf("flac"))).map { it.id.value },
        )
    }

    @Test
    fun `sorting ignores accents and puts missing values last`() {
        val byTitle = tracks.sorted(SortOrder(TrackSort.Title), Locale.ENGLISH).map { it.title }
        assertEquals(listOf("Come Together", "Halo", "Ünder Pressure"), byTitle)
        val byAlbum = tracks.sorted(SortOrder(TrackSort.Album, ascending = false), Locale.ENGLISH)
        assertEquals(2L, byAlbum.last().id.value)
    }

    @Test
    fun `file names sort naturally, ignoring case and accents`() {
        val files =
            listOf(
                track(1, "a", name = "10 - Ten.mp3"),
                track(2, "b", name = "2 - Two.mp3"),
                track(3, "c", name = "03 - Three.mp3"),
                track(4, "d", name = "Éclair.mp3"),
                track(5, "e", name = "apple.mp3"),
                track(6, "f", name = "Banana.mp3"),
                track(7, "g", name = "Apple.mp3"),
            )

        val ascending =
            files.sorted(SortOrder(TrackSort.FileName), Locale.ENGLISH).map { it.displayName }
        assertEquals(
            listOf(
                "2 - Two.mp3",
                "03 - Three.mp3",
                "10 - Ten.mp3",
                "Apple.mp3",
                "apple.mp3",
                "Banana.mp3",
                "Éclair.mp3",
            ),
            ascending,
        )
        val descending =
            files.sorted(SortOrder(TrackSort.FileName, ascending = false), Locale.ENGLISH).map {
                it.displayName
            }
        assertEquals(ascending.reversed(), descending)
    }

    @Test
    fun `a long number does not overflow the file name order`() {
        val files =
            listOf(
                track(1, "a", name = "99999999999999999999999.mp3"),
                track(2, "b", name = "100000000000000000000000.mp3"),
            )

        assertEquals(
            listOf(1L, 2L),
            files.sorted(SortOrder(TrackSort.FileName), Locale.ENGLISH).map { it.id.value },
        )
    }

    @Test
    fun `albums group by album artist and title`() {
        val albums = tracks.albums()
        assertEquals(listOf("Abbey Road", "Album"), albums.map { it.title })
    }

    @Test
    fun `sorting by album keeps the tracks of each album together`() {
        val songs =
            listOf(
                track(1, "Dancing Queen", artist = "Queen", album = "Greatest Hits", track = 1),
                track(2, "Waterloo", artist = "ABBA", album = "Greatest Hits", track = 1),
                track(3, "Bohemian", artist = "Queen", album = "Greatest Hits", track = 2),
                track(4, "Mamma Mia", artist = "ABBA", album = "Greatest Hits", track = 2),
            )

        val sorted = songs.sorted(SortOrder(TrackSort.Album), Locale.ENGLISH)

        assertEquals(listOf(2L, 4L, 1L, 3L), sorted.map { it.id.value })
    }

    @Test
    fun `sorting by artist keeps same-titled albums of one artist together`() {
        val songs =
            listOf(
                track(1, "A", artist = "Weezer", album = "Weezer", year = 2001, track = 1),
                track(2, "B", artist = "Weezer", album = "Weezer", year = 1994, track = 1),
                track(3, "C", artist = "Weezer", album = "Weezer", year = 2001, track = 2),
                track(4, "D", artist = "Weezer", album = "Weezer", year = 1994, track = 2),
            )

        val sorted = songs.sorted(SortOrder(TrackSort.Artist), Locale.ENGLISH)

        assertEquals(listOf(2L, 4L, 1L, 3L), sorted.map { it.id.value })
    }

    @Test
    fun `a missing year goes last in both directions`() {
        val songs =
            listOf(
                track(1, "A", year = 2000, track = 1),
                track(2, "B", year = null, track = 2),
                track(3, "C", year = 1990, track = 3),
            )

        fun years(ascending: Boolean) =
            songs.sorted(SortOrder(TrackSort.Album, ascending), Locale.ENGLISH).map { it.year }

        assertEquals(listOf(1990, 2000, null), years(ascending = true))
        assertEquals(listOf(2000, 1990, null), years(ascending = false))
    }

    @Test
    fun `descending still puts songs without a value last`() {
        val songs =
            listOf(
                track(1, "A", album = "Zeta"),
                track(2, "B", album = null),
                track(3, "C", album = "Alpha"),
            )

        val sorted = songs.sorted(SortOrder(TrackSort.Album, ascending = false), Locale.ENGLISH)

        assertEquals(listOf(1L, 3L, 2L), sorted.map { it.id.value })
    }

    @Test
    fun `songs with equal values are ordered by id whatever the input order`() {
        val songs = listOf(track(1, "Same"), track(2, "Same"), track(3, "Same"))

        assertEquals(
            listOf(1L, 2L, 3L),
            songs.reversed().sorted(SortOrder(TrackSort.Title), Locale.ENGLISH).map {
                it.id.value
            },
        )
    }

    @Test
    fun `artist and album names that differ in case make one album and one artist`() {
        val songs =
            listOf(
                track(1, "One", artist = "The Beatles", album = "Abbey Road"),
                track(2, "Two", artist = "The Beatles", album = "Abbey Road"),
                track(3, "Three", artist = "The beatles", album = "Abbey Road"),
            )

        val albums = songs.albums()
        val artists = songs.artists()

        assertEquals(1, albums.size)
        assertEquals("The Beatles", albums.single().artist)
        assertEquals("Abbey Road", albums.single().title)
        assertEquals(3, albums.single().tracks.size)
        assertEquals(1, artists.size)
        assertEquals("The Beatles", artists.single().title)
    }

    @Test
    fun `the spelling shown does not depend on the order of the input`() {
        val songs =
            listOf(
                track(1, "One", artist = "queen", album = "x"),
                track(2, "Two", artist = "Queen", album = "x"),
            )

        assertEquals("Queen", songs.artists().single().title)
        assertEquals("Queen", songs.reversed().artists().single().title)
        assertEquals("Queen", songs.albums().single().artist)
        assertEquals("Queen", songs.reversed().albums().single().artist)
    }

    @Test
    fun `stray spaces do not split an album or an artist`() {
        val songs =
            listOf(
                track(1, "One", artist = "Queen ", album = "Jazz"),
                track(2, "Two", artist = "Queen", album = "Jazz"),
            )

        assertEquals(1, songs.albums().size)
        assertEquals(1, songs.artists().size)
    }

    @Test
    fun `the same accented name in two Unicode forms is one artist and one album`() {
        val composed = "Beyoncé"
        val decomposed = "Beyoncé"
        val songs =
            listOf(
                track(1, "One", artist = composed, album = "Lemonade"),
                track(2, "Two", artist = decomposed, album = "Lemonade"),
            )

        assertEquals(1, songs.artists().size)
        assertEquals(1, songs.albums().size)
    }

    @Test
    fun `names that differ by an accent stay apart`() {
        val songs =
            listOf(
                track(1, "One", artist = "Artist", album = "Café"),
                track(2, "Two", artist = "Artist", album = "Cafe"),
            )

        assertEquals(2, songs.albums().size)
    }

    @Test
    fun `collections with the same title come out in the same order for any input order`() {
        val folderSongs =
            listOf(
                track(1, "One").copy(folder = "Music/Queen/CD1/"),
                track(2, "Two").copy(folder = "Music/ABBA/CD1/"),
            )
        assertEquals(
            folderSongs.folders().map { it.key },
            folderSongs.reversed().folders().map { it.key },
        )

        val albumSongs =
            listOf(
                track(1, "One", artist = "Queen", album = "Greatest Hits"),
                track(2, "Two", artist = "ABBA", album = "Greatest Hits"),
            )
        val albums = albumSongs.albums()
        assertEquals(albums.map { it.key }, albumSongs.reversed().albums().map { it.key })
        assertEquals(listOf("ABBA", "Queen"), albums.map { it.artist })
    }

    @Test
    fun `an untagged folder album shared by several artists gives each artist its own key`() {
        val download =
            listOf(
                track(1, "One", artist = "Artist A", album = "Download"),
                track(2, "Two", artist = "Artist B", album = "Download"),
                track(3, "Three", artist = "Artist A", album = "download"),
            )
        val albums = download.albums()
        assertEquals(2, albums.size)
        assertEquals(albums.size, albums.map { it.key }.distinct().size)
    }

    @Test
    fun `a separator inside a name cannot make two albums share a key`() {
        val albums =
            listOf(
                    track(1, "One", artist = "A:", album = "B"),
                    track(2, "Two", artist = "A", album = ":B"),
                )
                .albums()
        assertEquals(2, albums.size)
        assertEquals(albums.size, albums.map { it.key }.distinct().size)
    }

    @Test
    fun `filtering with an index gives the same songs as filtering without`() {
        val library =
            tracks +
                listOf(
                    track(4, "Tagless", artist = null),
                    track(5, "Melody", artist = null, name = "melody.mid", mime = "audio/midi"),
                    track(6, "BEYONCÉ Live", artist = "Beyoncé Knowles", name = "live.FLAC"),
                )
        val index = LibrarySearchIndex(library)
        val filters =
            listOf(
                LibraryFilter(),
                LibraryFilter(search = "beyonce"),
                LibraryFilter(search = "BEYONCÉ"),
                LibraryFilter(search = "  beatles   abbey "),
                LibraryFilter(search = "under pressure"),
                LibraryFilter(search = "beatles queen"),
                LibraryFilter(search = ".flac"),
                LibraryFilter(search = "!!!"),
                LibraryFilter(search = "rock", needsAttention = true),
                LibraryFilter(needsAttention = true),
                LibraryFilter(formats = setOf("flac")),
                LibraryFilter(search = "beyonce", formats = setOf("flac", "mp3")),
                LibraryFilter(search = "live", needsAttention = true, formats = setOf("flac")),
            )
        for (filter in filters) {
            assertEquals(
                filter.toString(),
                library.filtered(filter).map { it.id.value },
                library.filtered(filter, index).map { it.id.value },
            )
        }
    }

    @Test
    fun `an index finds a song it was not built from`() {
        val index = LibrarySearchIndex(tracks.take(1))
        assertEquals(
            listOf(3L),
            tracks.filtered(LibraryFilter(search = "pressure"), index).map { it.id.value },
        )
    }

    @Test
    fun `single collection lookup matches albums, artists, and folders exactly`() {
        val library =
            listOf(
                track(1, "Come Together", artist = "The Beatles", album = "Abbey Road", track = 2)
                    .copy(folder = "Music/Beatles/"),
                track(2, "Something", artist = "The beatles", album = "Abbey Road", track = 1)
                    .copy(folder = "Music/Beatles/"),
                track(3, "Bohemian Rhapsody", artist = "Queen", album = "Greatest Hits", track = 1)
                    .copy(folder = "Music/Queen/"),
                track(4, "Tagless", artist = null, album = null, year = null)
                    .copy(folder = "Music/Misc/"),
            )

        for (album in library.albums()) {
            assertEquals(album, library.collection(CollectionType.Album, album.key))
        }
        for (artist in library.artists()) {
            assertEquals(artist, library.collection(CollectionType.Artist, artist.key))
        }
        for (folder in library.folders()) {
            assertEquals(folder, library.collection(CollectionType.Folder, folder.key))
        }

        assertNull(library.collection(CollectionType.Album, "missing"))
        assertNull(library.collection(CollectionType.Artist, "missing"))
        assertNull(library.collection(CollectionType.Folder, "missing"))
    }
}
