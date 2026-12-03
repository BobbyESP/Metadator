/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.analytics.firebase

import android.content.Context
import android.os.Bundle
import com.bobbyesp.metadator.analytics.api.Analytics
import com.bobbyesp.metadator.analytics.api.AnalyticsEvent
import com.bobbyesp.metadator.analytics.api.NoAnalytics
import com.bobbyesp.metadator.analytics.api.Param
import com.bobbyesp.metadator.analytics.api.UserProperty
import com.google.firebase.FirebaseApp
import com.google.firebase.analytics.FirebaseAnalytics as FirebaseSdk

/**
 * @param collects whether this build sends anything at all. A debug build keeps the switch, so its
 *   screen can be tried, but sends nothing unless it was built to: test runs would otherwise mix
 *   with real use in the reports.
 */
class FirebaseAnalytics
private constructor(private val sdk: FirebaseSdk, private val collects: Boolean) : Analytics {

    override val isAvailable = true

    /**
     * The manifest starts collection off, so nothing is sent before this is called. Turning it off
     * also drops the installation's analytics id, so turning it on again later starts afresh
     * instead of joining what was sent before.
     */
    override fun setEnabled(enabled: Boolean) {
        sdk.setAnalyticsCollectionEnabled(enabled && collects)
        if (!enabled) sdk.resetAnalyticsData()
    }

    override fun log(event: AnalyticsEvent) {
        event.feature?.let { set(UserProperty.Used(it)) }
        val params = Bundle()
        event.params.forEach { param ->
            when (param) {
                is Param.Text -> params.putString(param.key, param.value)
                is Param.Number -> params.putLong(param.key, param.value)
            }
        }
        sdk.logEvent(event.name, params)
    }

    override fun set(property: UserProperty) = sdk.setUserProperty(property.name, property.value)

    companion object {
        /** [NoAnalytics] in a build without `google-services.json`, where Firebase never starts. */
        fun create(context: Context, collects: Boolean = true): Analytics =
            if (FirebaseApp.getApps(context).isEmpty()) NoAnalytics
            else FirebaseAnalytics(FirebaseSdk.getInstance(context), collects)
    }
}
