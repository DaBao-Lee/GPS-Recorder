package com.gpscamera.app.media

import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.gpscamera.app.location.LocationSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class VideoSaveResult(
    val display_name: String,
    val json_path: String?,
)

// 停止录制后调用：remux 注入定位 → 存 MediaStore → 写同名 JSON（可选）
suspend fun saveVideo(
    context: Context,
    raw_file: File,
    start_ms: Long,
    end_ms: Long,
    track: List<VideoTrackPoint>,
    location: LocationSnapshot?,
    write_json: Boolean,
): VideoSaveResult = withContext(Dispatchers.IO) {
    val remuxed_file = File(context.cacheDir, raw_file.nameWithoutExtension + "_remux.mp4")
    try {
        remuxWithLocation(raw_file, remuxed_file, location)
        val candidate_name = "VID_" +
            SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date(start_ms)) + ".mp4"
        val final_name = insertVideoToMediaStore(context, remuxed_file, candidate_name)
        val json_path = if (write_json) {
            runCatching { saveVideoJson(context, final_name, start_ms, end_ms, track) }.getOrNull()
        } else {
            null
        }
        VideoSaveResult(final_name, json_path)
    } finally {
        raw_file.delete()
        remuxed_file.delete()
    }
}

private fun remuxWithLocation(input: File, output: File, location: LocationSnapshot?) {
    val extractor = MediaExtractor()
    try {
        extractor.setDataSource(input.absolutePath)
        val muxer = MediaMuxer(output.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        try {
            var rotation = 0
            val track_map = mutableMapOf<Int, Int>()
            for (index in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(index)
                if (format.containsKey(MediaFormat.KEY_ROTATION)) {
                    rotation = format.getInteger(MediaFormat.KEY_ROTATION)
                }
                track_map[index] = muxer.addTrack(format)
            }
            if (location != null) {
                muxer.setLocation(location.latitude.toFloat(), location.longitude.toFloat())
            }
            if (rotation != 0) muxer.setOrientationHint(rotation)
            muxer.start()

            val buffer = ByteBuffer.allocateDirect(1024 * 1024)
            val info = MediaCodec.BufferInfo()
            for ((input_track, output_track) in track_map) {
                extractor.selectTrack(input_track)
                while (true) {
                    val size = extractor.readSampleData(buffer, 0)
                    if (size < 0) break
                    info.set(0, size, extractor.sampleTime, extractor.sampleFlags)
                    muxer.writeSampleData(output_track, buffer, info)
                    extractor.advance()
                }
                extractor.unselectTrack(input_track)
            }
            muxer.stop()
        } finally {
            runCatching { muxer.release() }
        }
    } finally {
        extractor.release()
    }
}

private fun insertVideoToMediaStore(
    context: Context,
    video_file: File,
    display_name: String,
): String {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
        @Suppress("DEPRECATION")
        val download_dir =
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        val album_dir = File(download_dir, "GPS Recorder")
        if (!album_dir.exists() && !album_dir.mkdirs()) throw IOException("无法创建视频目录")
        val target = File(album_dir, display_name)
        FileInputStream(video_file).use { input ->
            FileOutputStream(target).use { output -> input.copyTo(output) }
        }
        MediaScannerConnection.scanFile(context, arrayOf(target.absolutePath), null, null)
        return target.name
    }

    val resolver = context.contentResolver
    val values = ContentValues().apply {
        put(MediaStore.Video.Media.DISPLAY_NAME, display_name)
        put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
        put(MediaStore.Video.Media.RELATIVE_PATH, VIDEO_ALBUM_RELATIVE_PATH)
        put(MediaStore.Video.Media.IS_PENDING, 1)
    }
    val collection = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
    val uri = resolver.insert(collection, values) ?: throw IOException("无法写入视频相册")
    try {
        resolver.openOutputStream(uri)?.use { output ->
            video_file.inputStream().use { input -> input.copyTo(output) }
        } ?: throw IOException("无法打开视频文件")
        resolver.update(
            uri,
            ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) },
            null,
            null,
        )
        return queryDisplayName(resolver, uri) ?: display_name
    } catch (e: Exception) {
        resolver.delete(uri, null, null)
        throw e
    }
}

private fun queryDisplayName(resolver: ContentResolver, uri: Uri): String? =
    runCatching {
        resolver.query(uri, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
    }.getOrNull()
