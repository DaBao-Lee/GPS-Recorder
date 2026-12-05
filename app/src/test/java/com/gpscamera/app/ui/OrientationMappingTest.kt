package com.gpscamera.app.ui

import android.view.Surface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OrientationMappingTest {

    private fun feed(
        tracker: StableRotationTracker,
        orientation: Int,
        times: Int = 1,
    ): Int? {
        var changed: Int? = null
        repeat(times) { changed = tracker.onOrientation(orientation) ?: changed }
        return changed
    }

    @Test
    fun portrait_orientations_map_to_rotation_zero() {
        assertEquals(Surface.ROTATION_0, rotationForOrientation(0, Surface.ROTATION_0))
        assertEquals(Surface.ROTATION_0, rotationForOrientation(20, Surface.ROTATION_0))
        assertEquals(Surface.ROTATION_0, rotationForOrientation(340, Surface.ROTATION_0))
        assertEquals(Surface.ROTATION_0, rotationForOrientation(359, Surface.ROTATION_0))
    }

    @Test
    fun quarter_turns_map_to_landscape_rotations() {
        assertEquals(Surface.ROTATION_270, rotationForOrientation(90, Surface.ROTATION_0))
        assertEquals(Surface.ROTATION_270, rotationForOrientation(60, Surface.ROTATION_0))
        assertEquals(Surface.ROTATION_90, rotationForOrientation(270, Surface.ROTATION_0))
        assertEquals(Surface.ROTATION_90, rotationForOrientation(295, Surface.ROTATION_0))
    }

    @Test
    fun transition_angles_keep_current_rotation() {
        assertEquals(Surface.ROTATION_0, rotationForOrientation(45, Surface.ROTATION_0))
        assertEquals(Surface.ROTATION_270, rotationForOrientation(45, Surface.ROTATION_270))
        assertEquals(Surface.ROTATION_0, rotationForOrientation(320, Surface.ROTATION_0))
        assertEquals(Surface.ROTATION_90, rotationForOrientation(320, Surface.ROTATION_90))
    }

    @Test
    fun slight_tilt_never_switches() {
        val tracker = StableRotationTracker()
        feed(tracker, 45, 10)
        assertEquals(Surface.ROTATION_0, tracker.rotation)
        feed(tracker, 59, 10)
        assertEquals(Surface.ROTATION_0, tracker.rotation)
    }

    @Test
    fun real_landscape_switches_after_three_samples() {
        val tracker = StableRotationTracker()
        assertNull(tracker.onOrientation(90))
        assertNull(tracker.onOrientation(90))
        assertEquals(Surface.ROTATION_270, tracker.onOrientation(90))
        assertEquals(Surface.ROTATION_270, tracker.rotation)
    }

    @Test
    fun boundary_jitter_never_switches() {
        val tracker = StableRotationTracker()
        repeat(10) {
            feed(tracker, 90)
            feed(tracker, 40)
        }
        assertEquals(Surface.ROTATION_0, tracker.rotation)
    }

    @Test
    fun landscape_stays_until_clearly_portrait() {
        val tracker = StableRotationTracker(initial_rotation = Surface.ROTATION_270)
        feed(tracker, 40, 10)
        assertEquals(Surface.ROTATION_270, tracker.rotation)
        assertEquals(Surface.ROTATION_0, feed(tracker, 20, 3))
        assertEquals(Surface.ROTATION_0, tracker.rotation)
    }

    @Test
    fun upside_down_maps_to_180() {
        assertEquals(Surface.ROTATION_180, rotationForOrientation(180, Surface.ROTATION_0))
        assertEquals(Surface.ROTATION_180, rotationForOrientation(160, Surface.ROTATION_0))
        assertEquals(Surface.ROTATION_180, rotationForOrientation(200, Surface.ROTATION_0))

        val tracker = StableRotationTracker()
        assertEquals(Surface.ROTATION_180, feed(tracker, 180, 3))
        assertEquals(Surface.ROTATION_180, tracker.rotation)
    }

    @Test
    fun landscape_rotation_detection() {
        assertFalse(isLandscapeRotation(Surface.ROTATION_0))
        assertTrue(isLandscapeRotation(Surface.ROTATION_90))
        assertFalse(isLandscapeRotation(Surface.ROTATION_180))
        assertTrue(isLandscapeRotation(Surface.ROTATION_270))
    }
}
