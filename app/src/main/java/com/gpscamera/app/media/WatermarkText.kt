package com.gpscamera.app.media

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

const val INVALID_LOCATION_LINE = "GPS: --"

fun formatWatermarkTime(time_ms: Long, time_zone: TimeZone = TimeZone.getDefault()): String =
    SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).apply {
        this.timeZone = time_zone
    }.format(Date(time_ms))

fun formatWatermarkLocation(latitude: Double, longitude: Double): String =
    String.format(Locale.US, "GPS: %.6f, %.6f", latitude, longitude)

fun buildWatermarkLines(
    time_ms: Long,
    latitude: Double,
    longitude: Double,
    is_location_valid: Boolean,
    time_zone: TimeZone = TimeZone.getDefault(),
): List<String> = listOf(
    formatWatermarkTime(time_ms, time_zone),
    if (is_location_valid) formatWatermarkLocation(latitude, longitude) else INVALID_LOCATION_LINE,
)
