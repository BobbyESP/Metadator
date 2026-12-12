/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.store

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.Instrumentation
import android.graphics.Bitmap
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.util.Log
import android.view.accessibility.AccessibilityNodeInfo
import java.util.Locale

/**
 * What the screenshots ask of the device rather than of the app. The screen is read and touched
 * through the system, in real time, as a person would. The device is a managed one that is thrown
 * away after the run, so nothing is restored.
 */
internal class CaptureDevice(private val instrumentation: Instrumentation) {

    private val automation = instrumentation.uiAutomation
    private val packageName = instrumentation.targetContext.packageName

    fun shell(command: String): String =
        ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand(command)).use {
            it.readBytes().decodeToString()
        }

    /** Keeps the screen on and still. */
    fun prepare() {
        // A node that only carries a test tag is neither important nor named without these.
        automation.serviceInfo =
            automation.serviceInfo.apply {
                flags =
                    flags or
                        AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS or
                        AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS
            }
        shell("input keyevent KEYCODE_WAKEUP")
        shell("wm dismiss-keyguard")
        shell("svc power stayon true")
        shell("settings put global hide_error_dialogs 1")
        shell("settings put global animator_duration_scale 0")
        shell(
            "cmd overlay enable-exclusive --category com.android.internal.systemui.navbar.gestural"
        )

        shell("settings put global sysui_demo_allowed 1")
        // Demo mode no longer hides the icons of notifications.
        shell("cmd statusbar send-disable-flag notification-icons")
    }

    /**
     * Puts up a status bar that says the same in every picture. It is done anew for each one,
     * because a change of theme redraws the bar with some of its icons twice.
     */
    private fun showDemoStatusBar() {
        demo("exit")
        demo("enter")
        demo("clock -e hhmm 0941")
        demo("battery -e level 100 -e plugged false")
        demo("network -e wifi show -e level 4 -e fully true")
        demo("network -e mobile hide")
    }

    private fun demo(command: String) {
        shell("am broadcast -a com.android.systemui.demo -e command $command")
    }

    fun setNightMode(night: Boolean) {
        shell("cmd uimode night ${if (night) "yes" else "no"}")
    }

    /** Sets the app's language as the system settings do, and waits for the app to be told. */
    fun setAppLanguage(locale: Locale) {
        shell(
            "cmd locale set-app-locales $packageName --user current --locales ${locale.toLanguageTag()}"
        )
        waitUntil("the app is in ${locale.toLanguageTag()}") {
            val resources = instrumentation.targetContext.applicationContext.resources
            resources.configuration.locales[0].language == locale.language
        }
    }

    fun waitUntil(what: String, condition: () -> Boolean) {
        val deadline = SystemClock.uptimeMillis() + WAIT_MS
        while (!condition()) {
            check(SystemClock.uptimeMillis() < deadline) { "Timed out waiting until $what" }
            Thread.sleep(POLL_MS)
        }
    }

    /**
     * Waits for something on screen whose text, description, state or action reads exactly [label].
     */
    fun waitFor(label: String): AccessibilityNodeInfo {
        var found: AccessibilityNodeInfo? = null
        waitUntil("the screen shows \"$label\"") {
            // What was read of the screen is kept, and can miss what has been drawn since.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                automation.clearCache()
            }
            found = find(automation.rootInActiveWindow, label)
            found != null
        }
        return checkNotNull(found)
    }

    /** Waits for the Compose node tagged [tag], which shows its tag as its resource id. */
    fun waitForTag(tag: String) {
        waitUntil("the screen holds \"$tag\"") {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                automation.clearCache()
            }
            findTag(automation.rootInActiveWindow, tag)
        }
    }

    private fun findTag(node: AccessibilityNodeInfo?, tag: String): Boolean {
        if (node == null) return false
        if (node.viewIdResourceName == tag) return true
        return (0 until node.childCount).any { findTag(node.getChild(it), tag) }
    }

    /** Clicks what reads [label], or what holds it and can be clicked. */
    fun tap(label: String) {
        // A sheet or a menu that has just appeared may still be on its way to its place.
        waitFor(label)
        Thread.sleep(SETTLE_STEP_MS)
        var node: AccessibilityNodeInfo? = waitFor(label)
        while (node != null && !node.isClickable) node = node.parent
        check(node?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true) {
            "Nothing to click at \"$label\""
        }
    }

    // Walked by hand because the system's own search by text does not look inside Compose.
    private fun find(node: AccessibilityNodeInfo?, label: String): AccessibilityNodeInfo? {
        if (node == null) return null
        val matches =
            node.isVisibleToUser &&
                (node.text?.toString() == label ||
                    node.contentDescription?.toString() == label ||
                    node.stateDescription?.toString() == label ||
                    node.actionList.any { it.label?.toString() == label })
        if (matches) return node
        return (0 until node.childCount).firstNotNullOfOrNull { find(node.getChild(it), label) }
    }

    /**
     * The whole screen once two pictures in a row are alike, since covers and colors arrive off the
     * main thread and nothing says when the last one has.
     */
    fun settledScreenshot(): Bitmap {
        showDemoStatusBar()
        Thread.sleep(SETTLE_STEP_MS)
        var previous = screenshot()
        repeat(SETTLE_TRIES) {
            Thread.sleep(SETTLE_STEP_MS)
            val current = screenshot()
            if (current.sameAs(previous)) return current
            previous = current
        }
        Log.w("StoreCapture", "The screen never came to rest")
        return previous
    }

    private fun screenshot(): Bitmap =
        checkNotNull(automation.takeScreenshot()) { "No screenshot" }
            .copy(Bitmap.Config.ARGB_8888, false)

    private companion object {
        const val WAIT_MS = 30_000L
        const val POLL_MS = 200L
        const val SETTLE_STEP_MS = 700L
        const val SETTLE_TRIES = 12
    }
}
