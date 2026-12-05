package com.gpscamera.app.gps

import kotlinx.coroutines.flow.MutableStateFlow

// 前台服务与界面在同一进程，用轻量 StateFlow 同步记录状态
object GpsRecordRepository {
    val is_recording = MutableStateFlow(false)
    val started_at_ms = MutableStateFlow<Long?>(null)
    val point_count = MutableStateFlow(0)
    val last_saved_path = MutableStateFlow<String?>(null)

    fun on_started(start_ms: Long) {
        started_at_ms.value = start_ms
        point_count.value = 0
        last_saved_path.value = null
        is_recording.value = true
    }

    fun on_point_count(count: Int) {
        point_count.value = count
    }

    fun on_stopped(saved_path: String?) {
        is_recording.value = false
        started_at_ms.value = null
        point_count.value = 0
        last_saved_path.value = saved_path
    }

    fun clear_last_saved_path() {
        last_saved_path.value = null
    }
}
