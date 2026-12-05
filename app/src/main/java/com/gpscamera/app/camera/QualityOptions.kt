package com.gpscamera.app.camera

import androidx.camera.video.Quality
import com.gpscamera.app.R

// 照片清晰度：分辨率 + JPEG 压缩质量，点击在档位间循环
enum class PhotoQuality(
    val label_res: Int,
    val target_width: Int,
    val target_height: Int,
    val jpeg_quality: Int,
) {
    HIGH(R.string.quality_photo_high, 2684, 2016, 95),
    MEDIUM(R.string.quality_photo_medium, 1920, 1440, 90),
    LOW(R.string.quality_photo_low, 1280, 960, 85);

    fun next(): PhotoQuality = entries[(ordinal + 1) % entries.size]

    companion object {
        fun fromKey(key: String?): PhotoQuality =
            entries.firstOrNull { it.name == key } ?: HIGH
    }
}

// 视频清晰度：分辨率 + 目标编码码率（约 8/5/2.5 Mbps）
enum class VideoQuality(
    val label_res: Int,
    val quality: Quality,
    val bitrate: Int,
) {
    HIGH(R.string.quality_video_high, Quality.FHD, 8_000_000),
    MEDIUM(R.string.quality_video_medium, Quality.HD, 5_000_000),
    LOW(R.string.quality_video_low, Quality.SD, 2_500_000);

    fun next(): VideoQuality = entries[(ordinal + 1) % entries.size]

    companion object {
        fun fromKey(key: String?): VideoQuality =
            entries.firstOrNull { it.name == key } ?: HIGH
    }
}
