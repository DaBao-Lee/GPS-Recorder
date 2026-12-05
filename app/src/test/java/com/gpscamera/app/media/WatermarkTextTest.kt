package com.gpscamera.app.media

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.TimeZone

class WatermarkTextTest {

    private val utc: TimeZone = TimeZone.getTimeZone("UTC")

    @Test
    fun builds_time_and_location_lines() {
        val lines = buildWatermarkLines(0L, 30.1234564, 120.1234564, true, utc)

        assertEquals(2, lines.size)
        assertEquals("1970-01-01 00:00:00", lines[0])
        assertEquals("GPS: 30.123456, 120.123456", lines[1])
    }

    @Test
    fun keeps_negative_coordinates() {
        val lines = buildWatermarkLines(1_700_000_000_000L, -33.8651431, -151.2099004, true, utc)

        assertEquals("GPS: -33.865143, -151.209900", lines[1])
    }

    @Test
    fun shows_placeholder_when_location_invalid() {
        val lines = buildWatermarkLines(0L, 0.0, 0.0, false, utc)

        assertEquals(INVALID_LOCATION_LINE, lines[1])
        assertEquals("GPS: --", lines[1])
    }

    @Test
    fun zero_zero_is_rendered_when_location_valid() {
        val lines = buildWatermarkLines(0L, 0.0, 0.0, true, utc)

        assertEquals("GPS: 0.000000, 0.000000", lines[1])
    }
}
