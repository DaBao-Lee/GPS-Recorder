package com.gpscamera.app.media

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

private const val JSON_MIME_TYPE = "application/json"

// Android 11+ 的 MediaStore 只允许非媒体文件写 Download/，JSON 与照片视频统一落在这里
private const val SIDECAR_RELATIVE_PATH = "Download/GPS Recorder"

// 返回 JSON 实际落点的相对路径，供界面提示
suspend fun writeSidecarJson(
    context: Context,
    json_name: String,
    json_text: String,
): String = withContext(Dispatchers.IO) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        writeViaMediaStore(context, json_name, json_text)
    } else {
        writeLegacy(json_name, json_text)
    }
    SIDECAR_RELATIVE_PATH
}

private fun writeViaMediaStore(context: Context, json_name: String, json_text: String) {
    val resolver = context.contentResolver
    val collection = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
    val values = ContentValues().apply {
        put(MediaStore.MediaColumns.DISPLAY_NAME, json_name)
        put(MediaStore.MediaColumns.MIME_TYPE, JSON_MIME_TYPE)
        put(MediaStore.MediaColumns.RELATIVE_PATH, SIDECAR_RELATIVE_PATH)
        put(MediaStore.MediaColumns.IS_PENDING, 1)
    }
    val uri = resolver.insert(collection, values) ?: throw IOException("无法写入 JSON")
    try {
        resolver.openOutputStream(uri)?.use { it.write(json_text.toByteArray()) }
            ?: throw IOException("无法打开 JSON 文件")
        resolver.update(
            uri,
            ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) },
            null,
            null,
        )
    } catch (e: Exception) {
        resolver.delete(uri, null, null)
        throw e
    }
}

private fun writeLegacy(json_name: String, json_text: String) {
    @Suppress("DEPRECATION")
    val download_dir =
        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
    val album_dir = File(download_dir, "GPS Recorder")
    if (!album_dir.exists() && !album_dir.mkdirs()) throw IOException("无法创建目录")
    File(album_dir, json_name).writeText(json_text)
}
