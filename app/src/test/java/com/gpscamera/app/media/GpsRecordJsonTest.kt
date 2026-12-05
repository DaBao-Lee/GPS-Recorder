package com.gpscamera.app.media

import com.gpscamera.app.location.LocationSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.TimeZone

class GpsRecordJsonTest {

    private val utc: TimeZone = TimeZone.getTimeZone("UTC")

    @Test
    fun file_name_uses_start_time() {
        assertEquals("GPS_19700101_000000.json", gpsRecordFileName(0L, utc))
    }

    @Test
    fun builds_record_with_points_and_gcj02() {
        val start_ms = 1_000L
        val location = LocationSnapshot(
            latitude = 39.908692,
            longitude = 116.397477,
            altitude_m = 12.3,
            accuracy_m = 5.0f,
            time_ms = start_ms,
            provider = "gps",
        )
        val track = listOf(
            trackPointFrom(0L, start_ms, location),
            trackPointFrom(1_000L, start_ms + 1_000L, null),
        )
        val json = buildGpsRecordJson(
            "GPS_19700101_000001.json",
            start_ms,
            start_ms + 2_000L,
            track,
            utc,
        )

        assertTrue(json.contains("\"type\": \"gps_record\""))
        assertTrue(json.contains("\"duration_ms\": 2000"))
        assertTrue(json.contains("\"point_count\": 2"))
        assertTrue(json.contains("\"gcj02_latitude\": 39.910095"))
        assertTrue(json.contains("\"gcj02_longitude\": 116.403721"))
        assertTrue(json.contains("\"latitude\": null"))
    }

    @Test
    fun empty_record_writes_empty_track() {
        val json = buildGpsRecordJson("GPS_19700101_000000.json", 0L, 0L, emptyList(), utc)

        assertTrue(json.contains("\"point_count\": 0"))
        assertTrue(json.contains("\"gps_track\": []"))
    }
}
