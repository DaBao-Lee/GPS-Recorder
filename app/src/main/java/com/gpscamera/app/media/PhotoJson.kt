package com.gpscamera.app.media

import com.gpscamera.app.location.LocationSnapshot
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

const val PHOTO_ALBUM_RELATIVE_PATH = "Download/GPS Recorder"

fun jsonFileName(photo_file_name: String): String =
    photo_file_name.removeSuffix(".jpg").removeSuffix(".mp4") + ".json"

// 与照片同名的 sidecar JSON：拍摄时间 + 拍摄瞬间的定位
fun buildPhotoJson(
    photo_file_name: String,
    time_ms: Long,
    location: LocationSnapshot?,
    time_zone: TimeZone = TimeZone.getDefault(),
): String {
    val captured_at = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.US)
        .apply { this.timeZone = time_zone }
        .format(Date(time_ms))
    val gps_block = when {
        location == null -> "null"
        else -> buildGpsBlock(location, time_ms)
    }
    return buildString {
        append("{\n")
        append("  \"type\": \"photo\",\n")
        append("  \"file\": \"${escapeJson(photo_file_name)}\",\n")
        append("  \"captured_at\": \"$captured_at\",\n")
        append("  \"captured_at_ms\": $time_ms,\n")
        append("  \"gps\": ")
        append(gps_block)
        append("\n}\n")
    }
}

private fun buildGpsBlock(location: LocationSnapshot, time_ms: Long): String {
    val age_ms = (time_ms - location.time_ms).coerceAtLeast(0L)
    val altitude = if (location.altitude_m.isNaN()) "null" else decimal(location.altitude_m, 1)
    val accuracy = if (location.accuracy_m.isNaN()) "null" else decimal(location.accuracy_m.toDouble(), 1)
    val (gcj02_latitude, gcj02_longitude) = wgs84ToGcj02(location.latitude, location.longitude)
    return buildString {
        append("{\n")
        append("    \"latitude\": ${decimal(location.latitude, 6)},\n")
        append("    \"longitude\": ${decimal(location.longitude, 6)},\n")
        append("    \"gcj02_latitude\": ${decimal(gcj02_latitude, 6)},\n")
        append("    \"gcj02_longitude\": ${decimal(gcj02_longitude, 6)},\n")
        append("    \"altitude_m\": $altitude,\n")
        append("    \"accuracy_m\": $accuracy,\n")
        append("    \"fix_time_ms\": ${location.time_ms},\n")
        append("    \"provider\": ${location.provider.takeIf { it.isNotBlank() }?.let { "\"$it\"" } ?: "null"},\n")
        append("    \"age_ms\": $age_ms\n")
        append("  }")
    }
}

internal fun decimal(value: Double, digits: Int): String =
    String.format(Locale.US, "%.${digits}f", value)

internal fun escapeJson(text: String): String =
    text.replace("\\", "\\\\").replace("\"", "\\\"")

suspend fun savePhotoJson(
    context: android.content.Context,
    photo_file_name: String,
    time_ms: Long,
    location: LocationSnapshot?,
): String = writeSidecarJson(
    context,
    jsonFileName(photo_file_name),
    buildPhotoJson(photo_file_name, time_ms, location),
)
