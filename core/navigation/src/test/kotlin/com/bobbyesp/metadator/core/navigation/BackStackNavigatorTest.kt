/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.navigation

import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import com.bobbyesp.metadator.core.model.CollectionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackStackNavigatorTest {

    @Test
    fun `opening another editor replaces the current editor instead of stacking`() {
        val stack = NavBackStack<NavKey>(Library)
        val navigator = BackStackNavigator(stack, onExit = {})

        navigator.goTo(Editor("content://1"))
        navigator.goTo(Editor("content://2"))

        assertEquals(listOf<NavKey>(Library, Editor("content://2")), stack.toList())
    }

    @Test
    fun `opening lyrics editor from editor stacks above it`() {
        val stack = NavBackStack<NavKey>(Library)
        val navigator = BackStackNavigator(stack, onExit = {})

        val editor = Editor("content://1")
        val lyrics = LyricsEditor("content://1", returnToEditor = true)
        navigator.goTo(editor)
        navigator.goTo(lyrics)

        assertEquals(listOf<NavKey>(Library, editor, lyrics), stack.toList())
    }

    @Test
    fun `opening a non-lyrics destination replaces an active editor`() {
        val stack = NavBackStack<NavKey>(Library)
        val navigator = BackStackNavigator(stack, onExit = {})
        val collection = Collection(CollectionType.Album, "k", "Album")

        navigator.goTo(Editor("content://1"))
        navigator.goTo(collection)

        assertEquals(listOf<NavKey>(Library, collection), stack.toList())
    }

    @Test
    fun `leave guard defers replacing a dirty editor until proceed runs`() {
        val stack = NavBackStack<NavKey>(Library)
        val navigator = BackStackNavigator(stack, onExit = {})
        val first = Editor("content://1")
        val second = Editor("content://2")
        var pendingProceed: (() -> Unit)? = null

        navigator.goTo(first)
        navigator.setLeaveGuard(first) { proceed ->
            pendingProceed = proceed
            true
        }

        navigator.goTo(second)
        assertEquals(listOf<NavKey>(Library, first), stack.toList())

        pendingProceed!!.invoke()
        assertEquals(listOf<NavKey>(Library, second), stack.toList())
    }

    @Test
    fun `switching settings pages replaces the active detail page`() {
        val stack = NavBackStack<NavKey>(Library, Settings)
        val navigator = BackStackNavigator(stack, onExit = {})

        navigator.goTo(AppearanceSettings)
        navigator.goTo(EditorSettings)
        navigator.goTo(About)

        assertEquals(listOf<NavKey>(Library, Settings, About), stack.toList())
    }

    @Test
    fun `popFrom closes collection and trailing editor above it`() {
        val collection = Collection(CollectionType.Album, "k", "Album")
        val editor = Editor("content://1")
        val stack = NavBackStack<NavKey>(Library, collection, editor)
        val navigator = BackStackNavigator(stack, onExit = {})

        navigator.popFrom(collection)

        assertEquals(listOf<NavKey>(Library), stack.toList())
    }

    @Test
    fun `popFrom closes settings and active detail page back to library`() {
        val stack = NavBackStack<NavKey>(Library, Settings, EditorSettings)
        val navigator = BackStackNavigator(stack, onExit = {})

        navigator.popFrom(Settings)

        assertEquals(listOf<NavKey>(Library), stack.toList())
    }

    @Test
    fun `popFrom respects editor leave guard before closing collection`() {
        val collection = Collection(CollectionType.Album, "k", "Album")
        val editor = Editor("content://1")
        val stack = NavBackStack<NavKey>(Library, collection, editor)
        val navigator = BackStackNavigator(stack, onExit = {})
        var guarded = false
        var proceedAction: (() -> Unit)? = null

        navigator.setLeaveGuard(editor) { proceed ->
            guarded = true
            proceedAction = proceed
            true
        }

        navigator.popFrom(collection)
        assertTrue(guarded)
        assertEquals(listOf<NavKey>(Library, collection, editor), stack.toList())

        proceedAction!!.invoke()
        assertEquals(listOf<NavKey>(Library), stack.toList())
    }

    @Test
    fun `goBack at root calls onExit`() {
        val stack = NavBackStack<NavKey>(Library)
        var exited = false
        val navigator = BackStackNavigator(stack, onExit = { exited = true })

        assertFalse(exited)
        navigator.goBack()
        assertTrue(exited)
    }
}
