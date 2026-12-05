package com.gpscamera.app.ui

import android.view.Surface

// 手势方向（OrientationEventListener 的 0=自然方向）→ targetRotation。
// 每个方向两侧留 30° 死区：倾斜到 30°~60° 之间时保持当前方向，只有明显转到位才切换。
internal fun rotationForOrientation(orientation: Int, current_rotation: Int): Int {
    val degrees = ((orientation % 360) + 360) % 360
    return when {
        degrees < 30 || degrees >= 330 -> Surface.ROTATION_0
        degrees in 60..119 -> Surface.ROTATION_270
        degrees in 150..209 -> Surface.ROTATION_180
        degrees in 240..299 -> Surface.ROTATION_90
        else -> current_rotation
    }
}

// 连续 required_samples 次采样都指向同一个新方向后才真正切换，过滤边界处的来回抖动
internal class StableRotationTracker(
    private val required_samples: Int = 3,
    initial_rotation: Int = Surface.ROTATION_0,
) {
    var rotation: Int = initial_rotation
        private set

    private var candidate_rotation: Int = initial_rotation
    private var candidate_count: Int = 0

    // 返回本次切换后的方向；未切换时返回 null
    fun onOrientation(orientation: Int): Int? {
        val target = rotationForOrientation(orientation, rotation)
        if (target == rotation) {
            candidate_rotation = rotation
            candidate_count = 0
            return null
        }
        if (target == candidate_rotation) {
            candidate_count++
        } else {
            candidate_rotation = target
            candidate_count = 1
        }
        if (candidate_count < required_samples) return null
        rotation = candidate_rotation
        candidate_count = 0
        return rotation
    }
}

internal fun isLandscapeRotation(rotation: Int): Boolean =
    rotation == Surface.ROTATION_90 || rotation == Surface.ROTATION_270
