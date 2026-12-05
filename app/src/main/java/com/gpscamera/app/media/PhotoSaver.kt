package com.gpscamera.app.media

import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.exifinterface.media.ExifInterface
import com.gpscamera.app.location.LocationSnapshot
import com.gpscamera.app.overlay.drawWatermark
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

// 略高于主摄单张 4096x3072（12.6MP），只防超大图撑爆内存
private const val MAX_SOURCE_PIXELS = 16_000_000
private const val JPEG_QUALITY = 95
private const val WATERMARK_TEXT_RATIO = 0.03f
private const val WATERMARK_PADDING_RATIO = 0.02f

data class PhotoSaveResult(val uri: Uri, val display_name: String)

// 主线程调用，内部切 IO；display_name 是 MediaStore 实际落盘的文件名
suspend fun savePhoto(
    context: Context,
    raw_file: File,
    lines: List<String>,
    location: LocationSnapshot?,
    time_ms: Long,
): PhotoSaveResult = withContext(Dispatchers.IO) {
    try {
        val bitmap = loadRotatedBitmap(raw_file)
        val short_side = min(bitmap.width, bitmap.height).toFloat()
        drawWatermark(
            Canvas(bitmap),
            lines,
            short_side * WATERMARK_TEXT_RATIO,
            short_side * WATERMARK_PADDING_RATIO,
            align_right = true,
        )

        val display_name = "IMG_" +
            SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date(time_ms)) + ".jpg"
        val uri = insertToMediaStore(context, bitmap, display_name)
        // 水印已烧录，EXIF 写失败不丢弃照片
        runCatching { writeExif(context.contentResolver, uri, location, time_ms) }
        bitmap.recycle()
        PhotoSaveResult(uri, queryDisplayName(context.contentResolver, uri) ?: display_name)
    } finally {
        raw_file.delete()
    }
}

private fun queryDisplayName(resolver: ContentResolver, uri: Uri): String? =
    runCatching {
        resolver.query(uri, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
    }.getOrNull()

private fun loadRotatedBitmap(raw_file: File): Bitmap {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(raw_file.absolutePath, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw IOException("无法解析照片")

    var sample_size = 1
    while ((bounds.outWidth / sample_size) * (bounds.outHeight / sample_size) > MAX_SOURCE_PIXELS) {
        sample_size *= 2
    }
    val decoded = BitmapFactory.decodeFile(
        raw_file.absolutePath,
        BitmapFactory.Options().apply {
            inSampleSize = sample_size
            inMutable = true
            inPreferredConfig = Bitmap.Config.ARGB_8888
        },
    ) ?: throw IOException("照片解码失败")

    val orientation = ExifInterface(raw_file).getAttributeInt(
        ExifInterface.TAG_ORIENTATION,
        ExifInterface.ORIENTATION_NORMAL,
    )
    val matrix = Matrix()
    when (orientation) {
        ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
        ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
        ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
        ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
        ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
        ExifInterface.ORIENTATION_TRANSPOSE -> {
            matrix.postRotate(90f)
            matrix.postScale(-1f, 1f)
        }
        ExifInterface.ORIENTATION_TRANSVERSE -> {
            matrix.postRotate(270f)
            matrix.postScale(-1f, 1f)
        }
    }
    if (matrix.isIdentity) return decoded

    val rotated = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
    if (rotated !== decoded) decoded.recycle()
    return if (rotated.isMutable) {
        rotated
    } else {
        rotated.copy(Bitmap.Config.ARGB_8888, true).also { rotated.recycle() }
    }
}

private fun insertToMediaStore(context: Context, bitmap: Bitmap, display_name: String): Uri {
    val resolver = context.contentResolver
    val values = ContentValues().apply {
        put(MediaStore.Images.Media.DISPLAY_NAME, display_name)
        put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            put(MediaStore.Images.Media.RELATIVE_PATH, PHOTO_ALBUM_RELATIVE_PATH)
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
    }
    // Download 下不允许以 Images 集合写入，必须走 Downloads 集合
    val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
    } else {
        MediaStore.Images.Media.EXTERNAL_CONTENT_URI
    }
    val uri = resolver.insert(collection, values) ?: throw IOException("无法写入相册")

    try {
        resolver.openOutputStream(uri)?.use { output ->
            if (!bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, output)) {
                throw IOException("JPEG 编码失败")
            }
        } ?: throw IOException("无法打开相册文件")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            resolver.update(
                uri,
                ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) },
                null,
                null,
            )
        }
    } catch (e: Exception) {
        resolver.delete(uri, null, null)
        throw e
    }
    return uri
}

private fun writeExif(
    resolver: ContentResolver,
    uri: Uri,
    location: LocationSnapshot?,
    time_ms: Long,
) {
    resolver.openFileDescriptor(uri, "rw")?.use { pfd ->
        val exif = ExifInterface(pfd.fileDescriptor)
        val time_text = SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US).format(Date(time_ms))
        exif.setAttribute(ExifInterface.TAG_DATETIME, time_text)
        exif.setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, time_text)
        exif.setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL.toString())

        if (location != null) {
            exif.setAttribute(ExifInterface.TAG_GPS_LATITUDE, toDmsRational(location.latitude))
            exif.setAttribute(
                ExifInterface.TAG_GPS_LATITUDE_REF,
                if (location.latitude >= 0) "N" else "S",
            )
            exif.setAttribute(ExifInterface.TAG_GPS_LONGITUDE, toDmsRational(location.longitude))
            exif.setAttribute(
                ExifInterface.TAG_GPS_LONGITUDE_REF,
                if (location.longitude >= 0) "E" else "W",
            )
            if (!location.altitude_m.isNaN()) {
                exif.setAttribute(
                    ExifInterface.TAG_GPS_ALTITUDE,
                    toDmsRational(abs(location.altitude_m)),
                )
                exif.setAttribute(
                    ExifInterface.TAG_GPS_ALTITUDE_REF,
                    if (location.altitude_m >= 0) "0" else "1",
                )
            }
        }
        exif.saveAttributes()
    }
}

private fun toDmsRational(value: Double): String {
    val absolute = abs(value)
    val degrees = absolute.toInt()
    val minutes_total = (absolute - degrees) * 60
    val minutes = minutes_total.toInt()
    val seconds = (minutes_total - minutes) * 60
    return "$degrees/1,$minutes/1,${(seconds * 1000).roundToInt()}/1000"
}
