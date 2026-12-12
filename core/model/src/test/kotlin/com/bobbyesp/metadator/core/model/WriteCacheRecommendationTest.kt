/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WriteCacheRecommendationTest {

    @Test
    fun smallLibraryGetsSmallRecommendationAndValidZones() {
        val rec =
            WriteCacheRecommendation.forStats(
                trackCount = 50,
                totalBytes = 50L * 8L * MB,
                largestTrackBytes = 12L * MB,
            )

        assertEquals(WriteCacheRecommendation.MIN_MB, rec.minMb)
        assertTrue(rec.yellowThresholdMb > rec.minMb)
        assertTrue(rec.recommendedMb > rec.yellowThresholdMb)
        assertEquals(WriteCacheZone.Low, rec.zoneFor(rec.minMb))
        assertEquals(WriteCacheZone.Moderate, rec.zoneFor(rec.yellowThresholdMb))
        assertEquals(WriteCacheZone.Recommended, rec.zoneFor(rec.recommendedMb))
    }

    @Test
    fun largeLosslessLibraryScalesRecommendationAboveLargestTrack() {
        val rec =
            WriteCacheRecommendation.forStats(
                trackCount = 2_000,
                totalBytes = 2_000L * 45L * MB,
                largestTrackBytes = 120L * MB,
            )

        assertTrue(rec.recommendedMb >= 512)
        assertTrue(rec.recommendedMb >= rec.largestTrackMb * 2)
        assertEquals(WriteCacheZone.Low, rec.zoneFor(64))
        assertEquals(WriteCacheZone.Recommended, rec.zoneFor(rec.recommendedMb))
    }

    @Test
    fun fractionsStayWithinZeroToOne() {
        val rec =
            WriteCacheRecommendation.forStats(
                trackCount = 500,
                totalBytes = 500L * 10L * MB,
                largestTrackBytes = 25L * MB,
            )

        assertEquals(0f, rec.fractionOf(rec.minMb), 0.0001f)
        assertEquals(1f, rec.fractionOf(rec.maxMb), 0.0001f)
        assertTrue(rec.fractionOf(rec.yellowThresholdMb) < rec.fractionOf(rec.recommendedMb))
    }

    private companion object {
        const val MB = 1024L * 1024L
    }
}
