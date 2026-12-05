package com.gpscamera.app.media

import com.gpscamera.app.location.LocationSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.TimeZone

class PhotoJsonTest {

    private val utc: TimeZone = TimeZone.getTimeZone("UTC")
    private val shanghai: TimeZone = TimeZone.getTimeZone("GMT+08:00")

    private val sample_photo = "IMG_20261203_224502.jpg"

    @Test
    fun json_name_matches_photo_name() {
        assertEquals("IMG_20261203_224502.json", jsonFileName(sample_photo))
    }

    @Test
    fun builds_json_with_gps_block() {
        val location = LocationSnapshot(
            latitude = 32.0824764,
            longitude = 118.6419664,
            altitude_m = 12.34,
            accuracy_m = 8.5f,
            time_ms = -4_000L,
            provider = "gps",
        )
        val json = buildPhotoJson(sample_photo, 0L, location, utc)

        assertTrue(json.contains("\"type\": \"photo\""))
        assertTrue(json.contains("\"file\": \"IMG_20261203_224502.jpg\""))
        assertTrue(json.contains("\"captured_at\": \"1970-01-01T00:00:00Z\""))
        assertTrue(json.contains("\"captured_at_ms\": 0"))
        assertTrue(json.contains("\"latitude\": 32.082476"))
        assertTrue(json.contains("\"longitude\": 118.641966"))
        assertTrue(json.contains("\"gcj02_latitude\": 32.080285"))
        assertTrue(json.contains("\"gcj02_longitude\": 118.647020"))
        assertTrue(json.contains("\"altitude_m\": 12.3"))
        assertTrue(json.contains("\"accuracy_m\": 8.5"))
        assertTrue(json.contains("\"fix_time_ms\": -4000"))
        assertTrue(json.contains("\"provider\": \"gps\""))
        assertTrue(json.contains("\"age_ms\": 4000"))
    }

    @Test
    fun keeps_local_offset_in_captured_at() {
        val json = buildPhotoJson(sample_photo, 0L, null, shanghai)

        assertTrue(json.contains("\"captured_at\": \"1970-01-01T08:00:00+08:00\""))
    }

    @Test
    fun writes_null_gps_when_no_location() {
        val json = buildPhotoJson(sample_photo, 0L, null, utc)

        assertTrue(json.contains("\"gps\": null"))
    }

    @Test
    fun writes_null_for_missing_altitude_and_accuracy() {
        val location = LocationSnapshot(0.0, 0.0, Double.NaN, Float.NaN, 0L)
        val json = buildPhotoJson(sample_photo, 0L, location, utc)

        assertTrue(json.contains("\"latitude\": 0.000000"))
        assertTrue(json.contains("\"altitude_m\": null"))
        assertTrue(json.contains("\"accuracy_m\": null"))
    }
}
