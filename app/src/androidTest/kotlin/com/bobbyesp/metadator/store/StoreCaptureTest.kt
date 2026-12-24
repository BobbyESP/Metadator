/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.store

import android.Manifest
import android.graphics.Bitmap
import androidx.activity.compose.setContent
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.navigation3.runtime.NavKey
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.bobbyesp.metadator.MainActivity
import com.bobbyesp.metadator.MetadatorApp
import com.bobbyesp.metadator.core.designsystem.blur.BlurLevel
import com.bobbyesp.metadator.core.designsystem.blur.ProvideBlurLevel
import com.bobbyesp.metadator.core.designsystem.theme.MetadatorTheme
import com.bobbyesp.metadator.core.domain.settings.SettingsRepository
import com.bobbyesp.metadator.core.navigation.BatchEditor
import com.bobbyesp.metadator.core.navigation.BatchLyrics
import com.bobbyesp.metadator.core.navigation.Editor
import com.bobbyesp.metadator.core.navigation.Library
import com.bobbyesp.metadator.core.navigation.LyricsEditor
import com.bobbyesp.metadator.core.ui.R as CoreUiR
import com.bobbyesp.metadator.core.ui.viewmodel.LocalSnackbarHostState
import com.bobbyesp.metadator.feature.batch.R as BatchR
import com.bobbyesp.metadator.feature.editor.R as EditorR
import com.bobbyesp.metadator.feature.library.R as LibraryR
import com.bobbyesp.metadator.feature.lyrics.R as LyricsR
import com.bobbyesp.metadator.feature.player.R as PlayerR
import com.bobbyesp.metadator.lyrics.api.SongLyrics
import com.bobbyesp.metadator.player.api.PlayerController
import java.io.File
import java.util.Locale
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.Koin

/**
 * Takes the app's screens for the store's graphics, which `scripts/store/render.mjs` puts inside
 * the devices. Not a test of anything, so it only runs when a `store…` Gradle task asks for it.
 *
 * Each screen is the app's own, opened with the back stack a user would have under it, over the
 * developer's songs ([SampleLibrary]). The pictures are left where the build collects what a test
 * writes, as `<language>/<phone|tablet>/NN.png`.
 */
@RunWith(AndroidJUnit4::class)
class StoreCaptureTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val arguments = InstrumentationRegistry.getArguments()
    private val context = instrumentation.targetContext
    private val device = CaptureDevice(instrumentation)

    private val tablet = context.resources.configuration.smallestScreenWidthDp >= 600

    @Test
    fun captureTheStoreScreens() {
        assumeTrue(arguments.getString("storeCaptures") == "true")

        device.prepare()
        for (permission in
            listOf(
                Manifest.permission.READ_MEDIA_AUDIO,
                Manifest.permission.POST_NOTIFICATIONS,
            )) {
            instrumentation.uiAutomation.grantRuntimePermission(context.packageName, permission)
        }
        val koin = startStoreGraph(context)
        val library = runBlocking { SampleLibrary.create(koin, instrumentation) }
        try {
            koin.answerFrom(library, context)
            // Joined by a plus sign, since a comma does not survive the way to the device.
            val languages = arguments.getString("storeLocales") ?: "en"
            for (language in languages.split('+')) Language(koin, library, language).capture()
        } finally {
            library.remove()
        }
    }

    private inner class Language(
        private val koin: Koin,
        private val library: SampleLibrary,
        private val language: String,
    ) {
        private val locale = Locale.forLanguageTag(if (language == "zh") "zh-CN" else language)
        private val player: PlayerController = koin.get()
        private val editor = Editor(library.featured.ref.uri)
        private val album = library.album.map { it.ref.uri }

        fun capture() {
            device.setAppLanguage(locale)
            if (tablet) captureTablet() else capturePhone()
        }

        private fun capturePhone() {
            // The comparison needs a song with gaps, and the history the saves that fill them.
            onlineSearch("03")
            frame("01", Library) { device.waitFor(library.untaggedTitle) }
            frame("02", Library, editor, dark = false) { waitForEditor() }
            frame("04", Library, BatchEditor(album)) { waitForAlbum() }
            frame("06", Library, BatchLyrics(album), dark = false) { searchAlbumLyrics() }
            frame("07", Library, editor) { openHistory() }
            playing {
                frame("05", Library) {
                    openPlayer()
                    device.tap(string(PlayerR.string.lyrics))
                    device.waitFor(string(PlayerR.string.hide_lyrics))
                }
                frame("08", Library) { openPlayer() }
            }
        }

        private fun captureTablet() {
            val albumName = checkNotNull(library.album.first().album)
            onlineSearch("05")
            frame("01", Library, editor) {
                waitForEditor()
                device.waitFor(library.untaggedTitle)
            }
            frame("02", Library) {
                device.tap(string(LibraryR.string.tab_albums))
                device.tap(albumName)
                device.tap(library.album.last().title)
                waitForEditor()
            }
            frame("03", Library, dark = false) {
                device.tap(string(LibraryR.string.tab_albums))
                device.waitFor(albumName)
            }
            frame("04", Library, LyricsEditor(library.featured.ref.uri)) {
                device.tap(string(LyricsR.string.mode_sync))
                device.waitFor(string(LyricsR.string.sync_play_to_start))
            }
            frame("06", Library, BatchEditor(album), dark = false) { waitForAlbum() }
            // A wide window shows the lyrics beside the song as soon as the player opens.
            playing { frame("07", Library) { openPlayer() } }
        }

        private fun onlineSearch(number: String) {
            runBlocking { library.untidyFeatured() }
            frame(number, Library, editor) {
                device.tap(string(EditorR.string.lookup_find))
                device.tap(string(EditorR.string.lookup_confidence_high))
                device.waitFor(string(EditorR.string.lookup_compare_title))
            }
            runBlocking { library.tidyFeatured() }
        }

        private fun waitForEditor() {
            device.waitFor(string(EditorR.string.lookup_find))
        }

        private fun waitForAlbum() {
            device.waitFor(checkNotNull(library.album.first().album))
        }

        private fun searchAlbumLyrics() {
            val toSearch = library.album.count { it.ref != library.featured.ref }
            device.tap(plural(BatchR.plurals.lyrics_batch_look_up, toSearch))
            val found = library.songsWithLyricsToFind.size
            device.waitFor(plural(BatchR.plurals.lyrics_batch_save, found))
        }

        private fun openHistory() {
            device.tap(string(CoreUiR.string.more_options))
            device.tap(string(EditorR.string.history_title))
            // Opens the latest save, to show what it changed.
            device.tap(string(EditorR.string.history_collapsed))
            device.waitFor(string(EditorR.string.history_restore))
        }

        /** Plays the album from the featured song, stopped on a line of its lyrics. */
        private fun playing(captures: () -> Unit) {
            val songs = (listOf(library.featured) + library.album).distinctBy { it.ref }
            val tracks = runBlocking { library.tracks(songs) }
            val lyrics = SongLyrics.parse(checkNotNull(library.featured.lyrics))
            val lines = (lyrics as SongLyrics.Synced).lines
            val at = lines[minOf(LYRICS_LINE, lines.lastIndex)].startMs + INTO_LINE_MS

            inForeground {
                // Paused before any screen shows it, so that the backdrop has not drifted yet.
                onMain { player.play(tracks) }
                // A seek can be lost on a song that is still getting ready.
                device.waitUntil("the song plays") { player.state.value.positionMs > 0 }
                onMain { player.togglePlayPause() }
                device.waitUntil("the song is paused") { !player.state.value.isPlaying }
                onMain { player.seekTo(at) }
                device.waitUntil("the song is on its line") { player.state.value.positionMs == at }
            }
            try {
                captures()
            } finally {
                inForeground {
                    onMain { player.stop() }
                    device.waitUntil("the player is empty") { !player.state.value.isActive }
                }
            }
        }

        // In the background the player lets go of its connection as soon as it has passed on a
        // command, and stops reporting what became of it.
        private fun inForeground(block: () -> Unit) {
            ActivityScenario.launch(MainActivity::class.java).use {
                device.waitFor(string(LibraryR.string.tab_songs))
                block()
            }
        }

        private fun openPlayer() {
            device.tap(string(PlayerR.string.open_player))
            device.waitFor(string(CoreUiR.string.close))
        }

        private fun frame(
            number: String,
            vararg stack: NavKey,
            dark: Boolean = true,
            reach: () -> Unit,
        ) {
            device.setNightMode(dark)
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                // The picture of where it stopped says more than the label it was waiting for.
                runCatching {
                    // The splash screen only leaves once the app's own content has been drawn.
                    device.waitFor(string(LibraryR.string.tab_songs))
                    scenario.onActivity { activity ->
                        activity.setContent {
                            key(number) {
                                Box(
                                    Modifier.fillMaxSize()
                                        .semantics { testTagsAsResourceId = true }
                                        .testTag(frameTag(number))
                                ) {
                                    StoreApp(koin, stack.toList())
                                }
                            }
                        }
                    }
                    // Until then the activity's own library is still on screen, and a label it
                    // shows too would be found there while the frame's content is still loading.
                    device.waitForTag(frameTag(number))
                    reach()
                }
                    .onFailure { save(device.settledScreenshot(), "$number-failed") }
                    .getOrThrow()
                save(device.settledScreenshot(), number)
            }
        }

        private fun save(picture: Bitmap, number: String) {
            val output =
                arguments.getString("additionalTestOutputDir")?.let(::File)
                    ?: checkNotNull(context.getExternalFilesDir(null))
            val form = if (tablet) "tablet" else "phone"
            val file = File(output, "$language/$form/$number.png")
            file.parentFile?.mkdirs()
            file.outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }

        // The app's own resources, which hold the language set for it. While it has one, Android
        // overrides the locale of any other configuration asked for.
        private fun string(@StringRes id: Int): String =
            context.applicationContext.resources.getString(id)

        private fun plural(id: Int, quantity: Int): String =
            context.applicationContext.resources.getQuantityString(id, quantity, quantity)

        private fun onMain(block: () -> Unit) = instrumentation.runOnMainSync(block)
    }

    private companion object {
        /** The line of the lyrics the player stops on, a few in so that some are sung already. */
        const val LYRICS_LINE = 4
        const val INTO_LINE_MS = 400L

        fun frameTag(number: String) = "store-frame-$number"
    }
}

/** What [MainActivity] shows, opened on [stack]. */
@Composable
private fun StoreApp(koin: Koin, stack: List<NavKey>) {
    val settings by remember {
        koin.get<SettingsRepository>().settings
    }
        .collectAsState(initial = null)
    val current = settings ?: return
    val snackbar = remember { SnackbarHostState() }
    CompositionLocalProvider(LocalSnackbarHostState provides snackbar) {
        MetadatorTheme(current) {
            // Emulators have no blur between windows, which turns part of the app's blur off.
            ProvideBlurLevel(BlurLevel.Full) { MetadatorApp(onExit = {}, startStack = stack) }
        }
    }
}
