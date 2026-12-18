/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.navigation

import androidx.compose.runtime.Composable
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.scene.Scene
import androidx.navigation3.scene.SceneStrategyScope
import com.bobbyesp.metadator.core.model.CollectionType
import com.bobbyesp.metadator.core.navigation.pane.TwoPaneDetailScene
import com.bobbyesp.metadator.core.navigation.pane.TwoPaneDetailSceneStrategy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TwoPaneDetailSceneStrategyTest {

    private fun calculate(
        canShowTwoPanes: Boolean,
        entries: List<NavEntry<NavKey>>,
    ): Scene<NavKey>? {
        val strategy =
            TwoPaneDetailSceneStrategy(
                canShowTwoPanes = canShowTwoPanes,
                hingeBounds = null,
                activeKey = { entries.lastOrNull()?.let { it.contentKey as? NavKey } },
            )
        val scope = SceneStrategyScope<NavKey>()
        return with(strategy) { scope.calculateScene(entries) }
    }

    private fun listEntry(key: NavKey, placeholder: (@Composable () -> Unit)? = null) =
        NavEntry(
            key = key,
            contentKey = key,
            metadata = TwoPaneDetailSceneStrategy.listPane(SceneKeys.Library, placeholder),
        ) {}

    private fun settingsListEntry() =
        NavEntry<NavKey>(
            key = Settings,
            contentKey = Settings,
            metadata =
                TwoPaneDetailSceneStrategy.listPane(SceneKeys.Settings, detailPlaceholder = {}),
        ) {}

    private fun detailEntry(key: NavKey, sceneKey: Any) =
        NavEntry(
            key = key,
            contentKey = key,
            metadata = TwoPaneDetailSceneStrategy.detailPane(sceneKey),
        ) {}

    @Test
    fun `expand on select leaves library alone as sole pane`() {
        val scene = calculate(canShowTwoPanes = true, listOf(listEntry(Library)))
        assertNull(scene)
    }

    @Test
    fun `expand on select shows library beside editor when editor opens`() {
        val editor = Editor("content://1")
        val scene =
            calculate(
                canShowTwoPanes = true,
                listOf(listEntry(Library), detailEntry(editor, SceneKeys.Library)),
            )
        assertTrue(scene is TwoPaneDetailScene)
        val twoPane = scene as TwoPaneDetailScene
        assertEquals(Library, twoPane.listEntry.contentKey)
        assertEquals(editor, twoPane.detailEntry?.contentKey)
        assertEquals(editor, twoPane.activeDetail)
    }

    @Test
    fun `collection fills window until editor opens beside it`() {
        val collection = Collection(CollectionType.Album, "k", "Album")
        val alone =
            calculate(canShowTwoPanes = true, listOf(listEntry(Library), listEntry(collection)))
        assertNull(alone)

        val editor = Editor("content://1")
        val split =
            calculate(
                canShowTwoPanes = true,
                listOf(
                    listEntry(Library),
                    listEntry(collection),
                    detailEntry(editor, SceneKeys.Library),
                ),
            )
                as? TwoPaneDetailScene
        assertNotNull(split)
        assertEquals(collection, split!!.listEntry.contentKey)
        assertEquals(editor, split.detailEntry?.contentKey)
    }

    @Test
    fun `persistent settings list shows two panes immediately and keeps scene key when switching pages`() {
        val initial =
            calculate(
                canShowTwoPanes = true,
                listOf(listEntry(Library), settingsListEntry()),
            )
                as? TwoPaneDetailScene
        assertNotNull(initial)
        assertNull(initial!!.detailEntry)
        assertNotNull(initial.detailPlaceholder)

        val withAppearance =
            calculate(
                canShowTwoPanes = true,
                listOf(
                    listEntry(Library),
                    settingsListEntry(),
                    detailEntry(AppearanceSettings, SceneKeys.Settings),
                ),
            )
                as? TwoPaneDetailScene
        assertNotNull(withAppearance)
        assertEquals(initial.key, withAppearance!!.key)
        assertEquals(AppearanceSettings, withAppearance.detailEntry?.contentKey)
    }

    @Test
    fun `detail without matching list pane stays single pane`() {
        val scene =
            calculate(
                canShowTwoPanes = true,
                listOf(listEntry(Library), detailEntry(LibrarySettings, SceneKeys.Settings)),
            )
        assertNull(scene)
    }

    @Test
    fun `narrow windows never build a two-pane scene`() {
        val scene =
            calculate(
                canShowTwoPanes = false,
                listOf(listEntry(Library), settingsListEntry()),
            )
        assertNull(scene)
    }
}
