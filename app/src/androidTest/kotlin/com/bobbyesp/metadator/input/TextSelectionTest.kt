/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.input

import android.os.SystemClock
import android.view.MotionEvent
import android.view.ViewConfiguration
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.bobbyesp.metadator.MainActivity
import com.bobbyesp.metadator.core.designsystem.component.input.TonalTextField
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TextSelectionTest {

    @Test
    fun textReplacedDuringALongPressDoesNotCrash() {
        var text by mutableStateOf("Bohemian Rhapsody")
        var bounds = Rect.Zero
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            Thread.sleep(SETTLE_MS)
            scenario.onActivity { activity ->
                activity.setContent {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        TonalTextField(
                            value = text,
                            onValueChange = { text = it },
                            label = "Title",
                            modifier =
                                Modifier.onGloballyPositioned { bounds = it.boundsInWindow() },
                        )
                    }
                }
            }
            Thread.sleep(SETTLE_MS)

            val word = Offset(bounds.left + bounds.width / 3, bounds.top + bounds.height * 0.7f)
            val downTime = SystemClock.uptimeMillis()
            scenario.touch(MotionEvent.ACTION_DOWN, word, downTime)
            Thread.sleep(ViewConfiguration.getLongPressTimeout() + 200L)
            scenario.onActivity { text = "A" }
            Thread.sleep(200)
            scenario.touch(MotionEvent.ACTION_UP, word, downTime)
            Thread.sleep(SETTLE_MS)

            assertEquals(Lifecycle.State.RESUMED, scenario.state)
            assertEquals("A", text)
        }
    }

    private fun ActivityScenario<MainActivity>.touch(action: Int, at: Offset, downTime: Long) {
        onActivity { activity ->
            val event =
                MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), action, at.x, at.y, 0)
            activity.window.decorView.dispatchTouchEvent(event)
            event.recycle()
        }
    }

    private companion object {
        const val SETTLE_MS = 1_500L
    }
}
