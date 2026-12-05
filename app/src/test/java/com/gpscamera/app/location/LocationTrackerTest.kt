package com.gpscamera.app.location

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocationTrackerTest {

    private fun fix(accuracy: Float, time_ms: Long, provider: String = "gps") =
        LocationSnapshot(
            latitude = 32.0,
            longitude = 118.0,
            altitude_m = Double.NaN,
            accuracy_m = accuracy,
            time_ms = time_ms,
            provider = provider,
        )

    @Test
    fun accepts_first_fix() {
        assertTrue(isBetterFix(null, fix(30f, 1_000L, "network"), 1_000L))
    }

    @Test
    fun rejects_coarse_network_while_gps_fresh() {
        val gps = fix(8f, 10_000L, "gps")
        assertFalse(isBetterFix(gps, fix(30f, 11_000L, "network"), 11_000L))
    }

    @Test
    fun accepts_improved_accuracy() {
        val network = fix(30f, 10_000L, "network")
        assertTrue(isBetterFix(network, fix(8f, 11_000L, "gps"), 11_000L))
    }

    @Test
    fun accepts_same_source_refresh() {
        val network = fix(30f, 10_000L, "network")
        assertTrue(isBetterFix(network, fix(30f, 11_000L, "network"), 11_000L))
    }

    @Test
    fun accepts_worse_fix_after_current_goes_stale() {
        val gps = fix(8f, 10_000L, "gps")
        assertTrue(isBetterFix(gps, fix(30f, 30_000L, "network"), 30_000L))
    }

    @Test
    fun rejects_older_fix() {
        val current = fix(8f, 11_000L, "gps")
        assertFalse(isBetterFix(current, fix(5f, 10_000L, "gps"), 11_000L))
    }

    @Test
    fun rejects_unknown_accuracy_against_known() {
        val current = fix(10f, 10_000L, "gps")
        assertFalse(isBetterFix(current, fix(Float.NaN, 11_000L, "network"), 11_000L))
    }
}
