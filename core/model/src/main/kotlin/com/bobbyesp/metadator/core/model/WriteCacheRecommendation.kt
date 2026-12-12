/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.model

import kotlin.math.ceil
import kotlin.math.roundToInt

/** Health zone for the configured safety cache limit relative to the user's library. */
enum class WriteCacheZone {
    /** Too small: causes frequent cache deletions and extra disk writes during batches. */
    Low,

    /** Workable for small edits, though large batches will still evict files often. */
    Moderate,

    /** Recommended for the user's library size and file sizes. */
    Recommended,
}

/**
 * Library-aware bounds and thresholds for the temporary safety cache used in [WriteMode.Safe].
 *
 * The bar spans [minMb]..[maxMb] divided into three zones:
 * - Red ([WriteCacheZone.Low]): `[minMb, yellowThresholdMb)`
 * - Yellow ([WriteCacheZone.Moderate]): `[yellowThresholdMb, recommendedMb)`
 * - Green ([WriteCacheZone.Recommended]): `[recommendedMb, maxMb]`
 */
data class WriteCacheRecommendation(
    val minMb: Int,
    val maxMb: Int,
    val yellowThresholdMb: Int,
    val recommendedMb: Int,
    val largestTrackMb: Int,
    val trackCount: Int,
) {
    fun zoneFor(limitMb: Int): WriteCacheZone =
        when {
            limitMb < yellowThresholdMb -> WriteCacheZone.Low
            limitMb < recommendedMb -> WriteCacheZone.Moderate
            else -> WriteCacheZone.Recommended
        }

    /** Fraction of the slider range `[minMb, maxMb]` where [valueMb] sits. */
    fun fractionOf(valueMb: Int): Float {
        val span = (maxMb - minMb).coerceAtLeast(1)
        return ((valueMb - minMb).toFloat() / span).coerceIn(0f, 1f)
    }

    companion object {
        const val MIN_MB: Int = 32
        const val DEFAULT_MAX_MB: Int = 2048
        const val STEP_MB: Int = 32
        private const val BYTES_PER_MB: Double = 1024.0 * 1024.0

        fun forLibrary(tracks: List<Track>): WriteCacheRecommendation {
            if (tracks.isEmpty()) {
                return forStats(trackCount = 0, totalBytes = 0L, largestTrackBytes = 0L)
            }
            var total = 0L
            var largest = 0L
            for (track in tracks) {
                val size = track.sizeBytes.coerceAtLeast(0L)
                total += size
                if (size > largest) largest = size
            }
            return forStats(
                trackCount = tracks.size,
                totalBytes = total,
                largestTrackBytes = largest,
            )
        }

        fun forStats(
            trackCount: Int,
            totalBytes: Long,
            largestTrackBytes: Long,
        ): WriteCacheRecommendation {
            val largestMb =
                if (largestTrackBytes <= 0L) 0
                else ceil(largestTrackBytes / BYTES_PER_MB).toInt().coerceAtLeast(1)
            val averageMb =
                if (trackCount > 0 && totalBytes > 0L) {
                    (totalBytes.toDouble() / trackCount / BYTES_PER_MB)
                } else 10.0

            val maxMb = maxOf(DEFAULT_MAX_MB, roundUpToStep(largestMb * 4))

            val countBaseMb =
                when {
                    trackCount < 200 -> 128
                    trackCount < 1_000 -> 256
                    trackCount < 3_000 -> 512
                    else -> 768
                }
            val burstMb = roundUpToStep((averageMb * 20.0).roundToInt()).coerceAtMost(1024)
            val largestFloorMb = roundUpToStep(largestMb * 2)
            val recommendedMb =
                maxOf(countBaseMb, burstMb, largestFloorMb).coerceIn(MIN_MB + STEP_MB * 2, maxMb)

            val yellowRaw =
                maxOf(
                    MIN_MB + STEP_MB,
                    roundUpToStep(largestMb),
                    roundUpToStep((recommendedMb * 0.45).roundToInt()),
                )
            val yellowThresholdMb = yellowRaw.coerceIn(MIN_MB + STEP_MB, recommendedMb - STEP_MB)

            return WriteCacheRecommendation(
                minMb = MIN_MB,
                maxMb = maxMb,
                yellowThresholdMb = yellowThresholdMb,
                recommendedMb = recommendedMb,
                largestTrackMb = largestMb,
                trackCount = trackCount,
            )
        }

        private fun roundUpToStep(mb: Int): Int {
            if (mb <= 0) return 0
            return ((mb + STEP_MB - 1) / STEP_MB) * STEP_MB
        }
    }
}
