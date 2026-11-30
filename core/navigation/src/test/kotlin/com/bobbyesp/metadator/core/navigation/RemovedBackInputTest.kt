/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.navigation

import androidx.navigationevent.DirectNavigationEventInput
import androidx.navigationevent.NavigationEvent
import androidx.navigationevent.NavigationEventDispatcher
import androidx.navigationevent.NavigationEventHandler
import androidx.navigationevent.NavigationEventInfo
import org.junit.Test

/**
 * A popup removes its back input when its window goes, and the system's progress animation can
 * still report a frame of the gesture to it. See [docs/architecture.md].
 */
class RemovedBackInputTest {

    @Test
    fun `a gesture still reported to a removed input is ignored`() {
        val dispatcher = NavigationEventDispatcher()
        val input = DirectNavigationEventInput()
        dispatcher.addHandler(
            object :
                NavigationEventHandler<NavigationEventInfo>(
                    initialInfo = NavigationEventInfo.None,
                    isBackEnabled = true,
                ) {}
        )
        dispatcher.addInput(input)
        input.backStarted(NavigationEvent())

        dispatcher.removeInput(input)

        input.backProgressed(NavigationEvent(progress = 0.5f))
        input.backCancelled()
    }
}
