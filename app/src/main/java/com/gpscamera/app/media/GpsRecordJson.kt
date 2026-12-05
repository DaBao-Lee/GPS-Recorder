package com.gpscamera.app.media

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

fun gpsRecordFileName(start_ms: Long, time_zone: TimeZone = TimeZone.getDefault()): String {
    val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US)
        .apply { this.timeZone = time_zone }
        .format(Date(start_ms))
    return "GPS_$stamp.json"
}

// 纯 GPS 记录：与视频 JSON 的 gps_track 保持同一套点格式（含 GCJ-02）
fun buildGpsRecordJson(
    file_name: String,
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
        append("  \"type\": \"gps_record\",\n")
        append("  \"file\": \"${escapeJson(file_name)}\",\n")
        append("  \"started_at\": \"$started_at\",\n")
        append("  \"started_at_ms\": $start_ms,\n")
        append("  \"ended_at_ms\": $end_ms,\n")
        append("  \"duration_ms\": ${(end_ms - start_ms).coerceAtLeast(0L)},\n")
        append("  \"point_count\": ${track.size},\n")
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
