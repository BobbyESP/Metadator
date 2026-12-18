/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.designsystem.blur

import android.app.ActivityManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.PowerManager
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.computedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.isCrossWindowBlurEnabled
import dev.chrisbanes.haze.HazePerformanceMode
import dev.chrisbanes.haze.LocalHazePerformanceMode
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.blur.LocalHazeBlurStyle
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicReference

/**
 * Current blur capability for this device. Provided once at the theme root via [rememberBlurLevel]
 * and read by every blur modifier so individual components never check device state. Updates live
 * as battery saver, device temperature, or user preference changes.
 *
 * Ordered from least to most blur so `minOf` picks the stricter level.
 */
enum class BlurLevel {
    /**
     * No blur. Frosted surfaces draw their container color nearly opaque, while halos and
     * out-of-focus modifiers do nothing so elements keep their shadows or scrims. Used below
     * Android 12, on Android Go, in battery saver, and when the device is severely throttled.
     */
    Off,

    /**
     * Frosted surfaces only, sampled at quarter resolution. Halos and full-screen overlay blur are
     * disabled to avoid full-screen or per-frame GPU work. Used on entry-level or warm devices, or
     * when the system disables cross-window blur.
     */
    Reduced,

    /** All blur effects enabled at Haze's performance resolution. */
    Full,
}

/**
 * Active [BlurLevel] for the current composition. Read this to switch between blurred and solid
 * visuals (such as a halo vs. an elevation shadow). Override it through [ProvideBlurLevel] so Haze
 * stays in sync.
 */
val LocalBlurLevel = compositionLocalOf {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) BlurLevel.Full else BlurLevel.Off
}

/**
 * Provides [level] to [content] and configures Haze to match, disabling blur at [BlurLevel.Off] and
 * using performance resolution whenever blur is active so any direct `hazeBlur` call stays light on
 * the GPU.
 */
@Composable
fun ProvideBlurLevel(level: BlurLevel, content: @Composable () -> Unit) {
    CompositionLocalProvider(
        LocalBlurLevel provides level,
        LocalHazePerformanceMode provides HazePerformanceMode.Performance,
        LocalHazeBlurStyle provides level.hazeStyle,
        content = content,
    )
}

// Hoisted because Haze styles compare by identity; recreating this per composition forces every
// node to re-resolve.
private val BlurDisabled = HazeBlurStyle { blurEnabled(false) }

private val BlurLevel.hazeStyle: HazeBlurStyle
    get() = if (this == BlurLevel.Off) BlurDisabled else HazeBlurStyle

/**
 * Computes the effective [BlurLevel] by capping [rememberDeviceBlurLevel] at the user's [preferred]
 * setting. Users can ask for less blur than the device supports, never more, so battery saver and
 * thermal throttling still turn blur off.
 */
@Composable
fun rememberBlurLevel(preferred: BlurLevel = BlurLevel.Full): BlurLevel =
    minOf(rememberDeviceBlurLevel(), preferred)

/**
 * Observes the highest [BlurLevel] this device can sustain, reacting live to battery saver, thermal
 * status, and the system cross-window blur setting. Returns [BlurLevel.Full] in previews.
 */
@Composable
fun rememberDeviceBlurLevel(): BlurLevel {
    if (LocalInspectionMode.current) return BlurLevel.Full
    // Always hold the application context here because Binder thermal listeners can keep the
    // PowerManager instance reachable past unregistration, which leaks an Activity context.
    val appContext = LocalContext.current.let { it.applicationContext ?: it }
    // Read outside computedStateOf because the first read registers Compose's listener and writes
    // state immediately, which is disallowed inside a read-only snapshot.
    val windowBlurEnabled = LocalWindowInfo.current.isCrossWindowBlurEnabled
    val signals = remember(appContext) { DeviceBlurSignals(appContext) }
    DisposableEffect(signals) {
        signals.start()
        onDispose { signals.stop() }
    }
    // Derived state avoids recomposing callers when a signal changes without changing the level.
    val level by
        remember(signals, windowBlurEnabled) {
            computedStateOf { signals.levelWith(windowBlurEnabled) }
        }
    return level
}

/**
 * Pure heuristic computing [BlurLevel] from raw device signals so the rules can be unit-tested on
 * the JVM.
 *
 * @param thermalStatus One of `PowerManager.THERMAL_STATUS_*`.
 * @param isWindowBlurEnabled `WindowManager.isCrossWindowBlurEnabled`, which is false when the GPU
 *   cannot afford compositor blur, battery saver is on, video is tunneling, or blur is disabled in
 *   developer options. Although the app renders its own blur, the same GPU constraints apply.
 */
internal fun blurLevelOf(
    sdkInt: Int,
    isLowRamDevice: Boolean,
    totalMemoryBytes: Long,
    isPowerSaveMode: Boolean,
    thermalStatus: Int,
    isWindowBlurEnabled: Boolean,
): BlurLevel =
    when {
        // Below Android 12 Haze falls back to a scrim or RenderScript, which lags a frame behind
        // scrolling lists.
        sdkInt < Build.VERSION_CODES.S -> BlurLevel.Off
        isLowRamDevice -> BlurLevel.Off
        isPowerSaveMode -> BlurLevel.Off
        thermalStatus >= PowerManager.THERMAL_STATUS_SEVERE -> BlurLevel.Off
        thermalStatus >= PowerManager.THERMAL_STATUS_MODERATE -> BlurLevel.Reduced
        !isWindowBlurEnabled -> BlurLevel.Reduced
        totalMemoryBytes in 1 until EntryLevelMemoryBytes -> BlurLevel.Reduced
        else -> BlurLevel.Full
    }

// Devices below 3 GiB RAM are treated as entry-level and capped at BlurLevel.Reduced.
private const val EntryLevelMemoryBytes = 3L * 1024 * 1024 * 1024

/**
 * Holds snapshot-backed device signals so updates only recompose readers of the derived level.
 * Active only between [start] and [stop]; [isCrossWindowBlurEnabled] is tracked by Compose and
 * passed into [levelWith].
 */
@Stable
private class DeviceBlurSignals(private val context: Context) {
    private val powerManager = context.getSystemService(PowerManager::class.java)
    private val activityManager = context.getSystemService(ActivityManager::class.java)

    private val isLowRamDevice = activityManager?.isLowRamDevice ?: false
    private val totalMemoryBytes =
        activityManager?.let { manager ->
            ActivityManager.MemoryInfo().also(manager::getMemoryInfo).totalMem
        } ?: 0L

    private var isPowerSaveMode by mutableStateOf(powerManager?.isPowerSaveMode ?: false)
    private var thermalStatus by mutableIntStateOf(PowerManager.THERMAL_STATUS_NONE)

    fun levelWith(isWindowBlurEnabled: Boolean): BlurLevel =
        blurLevelOf(
            sdkInt = Build.VERSION.SDK_INT,
            isLowRamDevice = isLowRamDevice,
            totalMemoryBytes = totalMemoryBytes,
            isPowerSaveMode = isPowerSaveMode,
            thermalStatus = thermalStatus,
            isWindowBlurEnabled = isWindowBlurEnabled,
        )

    private val powerSaveReceiver =
        object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                isPowerSaveMode = powerManager?.isPowerSaveMode ?: false
            }
        }

    private var thermalSubscription: ThermalStatusSubscription? = null

    // No-op below Android 12 or on Android Go, where the blur level is always Off.
    fun start() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || isLowRamDevice) return
        isPowerSaveMode = powerManager?.isPowerSaveMode ?: false
        val filter = IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
        // System broadcasts still reach non-exported receivers on Android 13+.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.registerReceiver(powerSaveReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            context.registerReceiver(powerSaveReceiver, filter)
        }
        powerManager?.let { manager ->
            thermalSubscription =
                ThermalStatusSubscription(manager, context.mainExecutor) { thermalStatus = it }
        }
    }

    fun stop() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || isLowRamDevice) return
        context.unregisterReceiver(powerSaveReceiver)
        thermalSubscription?.cancel()
        thermalSubscription = null
    }
}

/**
 * Kept separate from [DeviceBlurSignals] because `OnThermalStatusChangedListener` does not exist
 * below Android 10 and referencing it there throws at class-load time.
 */
@RequiresApi(Build.VERSION_CODES.Q)
private class ThermalStatusSubscription(
    private val powerManager: PowerManager,
    executor: Executor,
    onChange: (Int) -> Unit,
) {
    // Indirection allows clearing the callback reference on cancel so native Binder stubs left
    // behind in system_server cannot pin the Compose state holder or its objects.
    private val callback = AtomicReference<((Int) -> Unit)?>(onChange)
    private val listener = PowerManager.OnThermalStatusChangedListener { status ->
        callback.get()?.invoke(status)
    }

    init {
        onChange(powerManager.currentThermalStatus)
        powerManager.addThermalStatusListener(executor, listener)
    }

    fun cancel() {
        callback.set(null)
        powerManager.removeThermalStatusListener(listener)
    }
}
