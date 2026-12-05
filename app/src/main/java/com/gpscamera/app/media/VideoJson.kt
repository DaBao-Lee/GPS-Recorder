package com.gpscamera.app.media

import android.content.Context
import com.gpscamera.app.location.LocationSnapshot
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

const val VIDEO_ALBUM_RELATIVE_PATH = "Download/GPS Recorder"

data class VideoTrackPoint(
    val offset_ms: Long,
    val utc_ms: Long,
    val latitude: Double?,
    val longitude: Double?,
    val altitude_m: Double?,
    val accuracy_m: Double?,
    val speed_mps: Double?,
    val bearing_deg: Double?,
    val provider: String? = null,
    val age_ms: Long? = null,
)

fun trackPointFrom(
    offset_ms: Long,
    utc_ms: Long,
    location: LocationSnapshot?,
): VideoTrackPoint = VideoTrackPoint(
    offset_ms = offset_ms,
    utc_ms = utc_ms,
    latitude = location?.latitude,
    longitude = location?.longitude,
    altitude_m = location?.altitude_m?.takeIf { !it.isNaN() },
    accuracy_m = location?.accuracy_m?.takeIf { !it.isNaN() }?.toDouble(),
    speed_mps = location?.speed_mps?.takeIf { !it.isNaN() },
    bearing_deg = location?.bearing_deg?.takeIf { !it.isNaN() },
    provider = location?.provider?.takeIf { it.isNotBlank() },
    age_ms = location?.let { (utc_ms - it.time_ms).coerceAtLeast(0L) },
)

fun buildVideoJson(
    video_file_name: String,
    start_ms: Long,
    end_ms: Long,
    track: List<VideoTrackPoint>,
    time_zone: TimeZone = TimeZone.getDefault(),
): String {
    val started_at = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.US)
        .apply { this.timeZone = time_zone }
        .format(Date(start_ms))
    return buildString {
        append("{\n")
        append("  \"type\": \"video\",\n")
        append("  \"file\": \"${escapeJson(video_file_name)}\",\n")
        append("  \"started_at\": \"$started_at\",\n")
        append("  \"started_at_ms\": $start_ms,\n")
        append("  \"ended_at_ms\": $end_ms,\n")
        append("  \"duration_ms\": ${(end_ms - start_ms).coerceAtLeast(0L)},\n")
        append("  \"gps_track\": [")
        if (track.isEmpty()) {
            append("]\n")
        } else {
            append("\n")
            track.forEachIndexed { index, point ->
                append(trackPointToJson(point))
                append(if (index == track.lastIndex) "\n" else ",\n")
            }
            append("  ]\n")
        }
        append("}\n")
    }
}

internal fun trackPointToJson(point: VideoTrackPoint): String {
    val gcj02 = if (point.latitude != null && point.longitude != null) {
        wgs84ToGcj02(point.latitude, point.longitude)
    } else {
        null
    }
    return buildString {
        append("    {")
        append("\"offset_ms\": ${point.offset_ms}, ")
        append("\"utc_ms\": ${point.utc_ms}, ")
        append("\"latitude\": ${point.latitude?.let { decimal(it, 6) } ?: "null"}, ")
        append("\"longitude\": ${point.longitude?.let { decimal(it, 6) } ?: "null"}, ")
        append("\"gcj02_latitude\": ${gcj02?.first?.let { decimal(it, 6) } ?: "null"}, ")
        append("\"gcj02_longitude\": ${gcj02?.second?.let { decimal(it, 6) } ?: "null"}, ")
        append("\"altitude_m\": ${point.altitude_m?.let { decimal(it, 1) } ?: "null"}, ")
        append("\"accuracy_m\": ${point.accuracy_m?.let { decimal(it, 1) } ?: "null"}, ")
        append("\"speed_mps\": ${point.speed_mps?.let { decimal(it, 2) } ?: "null"}, ")
        append("\"bearing_deg\": ${point.bearing_deg?.let { decimal(it, 1) } ?: "null"}, ")
        append("\"provider\": ${point.provider?.let { "\"$it\"" } ?: "null"}, ")
        append("\"age_ms\": ${point.age_ms ?: "null"}")
        append("}")
    }
}

suspend fun saveVideoJson(
    context: Context,
    video_file_name: String,
    start_ms: Long,
    end_ms: Long,
    track: List<VideoTrackPoint>,
): String = writeSidecarJson(
    context,
    jsonFileName(video_file_name),
    buildVideoJson(video_file_name, start_ms, end_ms, track),
)
