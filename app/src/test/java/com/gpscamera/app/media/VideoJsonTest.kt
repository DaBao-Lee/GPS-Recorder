package com.gpscamera.app.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

class VideoJsonTest {

    private val gmt8 = TimeZone.getTimeZone("GMT+08:00")

    private fun parseGmt8(text: String): Long =
        SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US)
            .apply { timeZone = gmt8 }
            .parse(text)!!
            .time

    @Test
    fun jsonFileName_replaces_mp4_suffix() {
        assertEquals("VID_20261203_140005.json", jsonFileName("VID_20261203_140005.mp4"))
        assertEquals("IMG_1.json", jsonFileName("IMG_1.jpg"))
    }

    @Test
    fun buildVideoJson_writes_meta_and_aligned_timestamps() {
        val start_ms = parseGmt8("2026-12-03T14:00:05")
        val end_ms = start_ms + 6500L
        val json = buildVideoJson("VID_20261203_140005.mp4", start_ms, end_ms, emptyList(), gmt8)

        assertTrue(json.contains("\"type\": \"video\""))
        assertTrue(json.contains("\"file\": \"VID_20261203_140005.mp4\""))
        assertTrue(json.contains("\"started_at_ms\": $start_ms"))
        assertTrue(json.contains("\"ended_at_ms\": $end_ms"))
        assertTrue(json.contains("\"duration_ms\": 6500"))
        assertTrue(json.contains("\"started_at\": \"2026-12-03T14:00:05+08:00\""))
        assertTrue(json.contains("\"gps_track\": []"))
    }

    @Test
    fun buildVideoJson_emits_one_object_per_track_point() {
        val start_ms = parseGmt8("2026-12-03T14:00:05")
        val track = listOf(
            trackPointFrom(0L, start_ms, null),
            trackPointFrom(1_000L, start_ms + 1_000L, null),
            trackPointFrom(2_000L, start_ms + 2_000L, null),
        )
        val json = buildVideoJson("a.mp4", start_ms, start_ms + 3_000L, track, gmt8)
        assertEquals(3, json.split("\"offset_ms\"").size - 1)
        assertTrue(json.contains("\"offset_ms\": 0, \"utc_ms\": $start_ms"))
        assertTrue(json.contains("\"offset_ms\": 1000, \"utc_ms\": ${start_ms + 1_000L}"))
        assertTrue(json.contains("\"offset_ms\": 2000, \"utc_ms\": ${start_ms + 2_000L}"))
    }

    @Test
    fun buildVideoJson_null_location_writes_nulls() {
        val json = buildVideoJson(
            "a.mp4",
            1000L,
            2000L,
            listOf(trackPointFrom(0L, 1000L, null)),
            gmt8,
        )
        assertTrue(json.contains("\"latitude\": null"))
        assertTrue(json.contains("\"longitude\": null"))
        assertTrue(json.contains("\"gcj02_latitude\": null"))
        assertTrue(json.contains("\"gcj02_longitude\": null"))
        assertTrue(json.contains("\"speed_mps\": null"))
        assertTrue(json.contains("\"bearing_deg\": null"))
        assertTrue(json.contains("\"provider\": null"))
        assertTrue(json.contains("\"age_ms\": null"))
    }

    @Test
    fun buildVideoJson_writes_gcj02_for_track_points() {
        val snapshot = com.gpscamera.app.location.LocationSnapshot(
            latitude = 39.908692,
            longitude = 116.397477,
            altitude_m = Double.NaN,
            accuracy_m = Float.NaN,
            time_ms = 1000L,
        )
        val json = buildVideoJson(
            "a.mp4",
            1000L,
            2000L,
            listOf(trackPointFrom(0L, 1000L, snapshot)),
            gmt8,
        )
        assertTrue(json.contains("\"gcj02_latitude\": 39.910095"))
        assertTrue(json.contains("\"gcj02_longitude\": 116.403721"))
    }

    @Test
    fun trackPointFrom_carries_location_fields_and_nan_as_null() {
        val snapshot = com.gpscamera.app.location.LocationSnapshot(
            latitude = 30.1234567,
            longitude = 120.7654321,
            altitude_m = 12.34,
            accuracy_m = 5.5f,
            time_ms = 1000L,
            speed_mps = Double.NaN,
            bearing_deg = 88.8,
            provider = "gps",
        )
        val point = trackPointFrom(500L, 1500L, snapshot)
        assertEquals(500L, point.offset_ms)
        assertEquals(1500L, point.utc_ms)
        assertEquals(30.1234567, point.latitude!!, 1e-9)
        assertEquals(5.5, point.accuracy_m!!, 1e-6)
        assertNull(point.speed_mps)
        assertEquals(88.8, point.bearing_deg!!, 1e-9)
        assertEquals("gps", point.provider)
        assertEquals(500L, point.age_ms)
    }
}
