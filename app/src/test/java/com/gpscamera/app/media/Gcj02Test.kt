package com.gpscamera.app.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Gcj02Test {

    @Test
    fun beijing_shift_matches_reference() {
        val (latitude, longitude) = wgs84ToGcj02(39.908692, 116.397477)
        assertEquals(39.910095494, latitude, 1e-6)
        assertEquals(116.403720567, longitude, 1e-6)
    }

    @Test
    fun shanghai_and_nanjing_shift_within_expected_range() {
        val (shanghai_lat, shanghai_lng) = wgs84ToGcj02(31.2304, 121.4737)
        assertEquals(31.228457738, shanghai_lat, 1e-6)
        assertEquals(121.478223059, shanghai_lng, 1e-6)

        val (nanjing_lat, nanjing_lng) = wgs84ToGcj02(32.0824764, 118.6419664)
        assertEquals(32.080284724, nanjing_lat, 1e-6)
        assertEquals(118.647019806, nanjing_lng, 1e-6)
    }

    @Test
    fun outside_china_returns_original_coordinates() {
        assertTrue(isOutsideChina(35.681236, 139.767125))
        assertFalse(isOutsideChina(32.0824764, 118.6419664))

        val (tokyo_lat, tokyo_lng) = wgs84ToGcj02(35.681236, 139.767125)
        assertEquals(35.681236, tokyo_lat, 0.0)
        assertEquals(139.767125, tokyo_lng, 0.0)

        val (london_lat, london_lng) = wgs84ToGcj02(51.5074, -0.1278)
        assertEquals(51.5074, london_lat, 0.0)
        assertEquals(-0.1278, london_lng, 0.0)
    }
}
