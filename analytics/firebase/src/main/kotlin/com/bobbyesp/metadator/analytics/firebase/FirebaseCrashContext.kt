/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.analytics.firebase

import android.app.ActivityManager
import android.content.Context
import com.bobbyesp.metadator.analytics.api.CrashContext
import com.bobbyesp.metadator.analytics.api.CrashKey
import com.bobbyesp.metadator.analytics.api.NoCrashContext
import com.bobbyesp.metadator.analytics.api.Param
import com.google.firebase.FirebaseApp
import com.google.firebase.crashlytics.FirebaseCrashlytics

class FirebaseCrashContext private constructor(private val sdk: FirebaseCrashlytics) :
    CrashContext {

    override fun set(key: CrashKey) {
        when (val param = key.param) {
            is Param.Text -> sdk.setCustomKey(param.key, param.value)
            is Param.Number -> sdk.setCustomKey(param.key, param.value)
        }
    }

    companion object {
        /**
         * Returns [NoCrashContext] in builds without `google-services.json`. Process-wide device
         * properties are recorded once during creation.
         */
        fun create(context: Context): CrashContext {
            if (FirebaseApp.getApps(context).isEmpty()) return NoCrashContext
            return FirebaseCrashContext(FirebaseCrashlytics.getInstance()).apply {
                set(
                    CrashKey.HeapLimit(
                        Runtime.getRuntime().maxMemory() / CrashKey.BYTES_PER_MEGABYTE
                    )
                )
                val activities = context.getSystemService(ActivityManager::class.java)
                if (activities != null) set(CrashKey.LowRamDevice(activities.isLowRamDevice))
            }
        }
    }
}
