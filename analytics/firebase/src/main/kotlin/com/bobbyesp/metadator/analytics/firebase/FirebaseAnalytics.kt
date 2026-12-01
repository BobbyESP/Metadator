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

class FirebaseAnalytics private constructor(private val sdk: FirebaseSdk) : Analytics {

    override val isAvailable = true

    /** The SDK remembers it across launches. */
    override fun setEnabled(enabled: Boolean) = sdk.setAnalyticsCollectionEnabled(enabled)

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
        fun create(context: Context): Analytics =
            if (FirebaseApp.getApps(context).isEmpty()) NoAnalytics
            else FirebaseAnalytics(FirebaseSdk.getInstance(context))
    }
}
