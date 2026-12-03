/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.analytics.api

/**
 * Reports how the app is used, never what it is used on: events and properties are built from
 * closed lists, numbers and ranges, so there is nowhere to put a title, a file name or a URI.
 */
interface Analytics {
    /** Whether this build can report anything: the user has nothing to turn off otherwise. */
    val isAvailable: Boolean

    /** Follows the user's choice. Nothing is collected while it is off. */
    fun setEnabled(enabled: Boolean)

    fun log(event: AnalyticsEvent)

    fun set(property: UserProperty)
}

/** For builds that report nothing. */
object NoAnalytics : Analytics {
    override val isAvailable = false

    override fun setEnabled(enabled: Boolean) = Unit

    override fun log(event: AnalyticsEvent) = Unit

    override fun set(property: UserProperty) = Unit
}
