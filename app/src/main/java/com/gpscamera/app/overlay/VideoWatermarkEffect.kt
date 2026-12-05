package com.gpscamera.app.overlay

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.PorterDuff
import android.graphics.Rect
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import androidx.camera.core.CameraEffect
import androidx.camera.effects.Frame
import androidx.camera.effects.OverlayEffect
import androidx.core.util.Consumer
import kotlin.math.min

private const val TAG = "VideoWatermarkEffect"

// 把水印逐帧烧进视频。目标只有 VIDEO_CAPTURE，预览水印仍由 Compose 叠加
class VideoWatermarkEffect {

    private val handler_thread = HandlerThread("video-watermark").apply { start() }
    private val handler = Handler(handler_thread.looper)

    @Volatile
    private var lines: List<String> = emptyList()

    val effect = OverlayEffect(
        CameraEffect.VIDEO_CAPTURE,
        0,
        handler,
        Consumer { error -> Log.e(TAG, "水印 effect 出错", error) },
    )

    init {
        effect.setOnDrawListener { frame ->
            drawFrame(frame)
            true
        }
    }

    fun updateLines(new_lines: List<String>) {
        lines = new_lines
    }

    private fun drawFrame(frame: Frame) {
        val canvas = frame.overlayCanvas
        canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)

        val crop = frame.cropRect
        val rotation = frame.rotationDegrees
        val is_quarter_turn = rotation % 180 != 0
        val display_width = if (is_quarter_turn) crop.height() else crop.width()
        val display_height = if (is_quarter_turn) crop.width() else crop.height()

        canvas.save()
        canvas.setMatrix(displayToBufferMatrix(crop, rotation, display_width, frame.isMirroring))

        val short_side = min(display_width, display_height).toFloat()
        drawWatermark(
            canvas,
            lines,
            short_side * 0.03f,
            short_side * 0.02f,
            area_width = display_width.toFloat(),
            area_height = display_height.toFloat(),
            align_right = true,
        )
        canvas.restore()
    }

    // effect 拿到的是旋转前的缓冲区，需把展示坐标映射回缓冲区坐标
    private fun displayToBufferMatrix(
        crop: Rect,
        rotation: Int,
        display_width: Int,
        is_mirroring: Boolean,
    ): Matrix {
        val w = crop.width().toFloat()
        val h = crop.height().toFloat()
        val matrix = Matrix()
        when (rotation) {
            90 -> matrix.setValues(
                floatArrayOf(0f, 1f, 0f, -1f, 0f, h, 0f, 0f, 1f),
            )
            180 -> matrix.setValues(
                floatArrayOf(-1f, 0f, w, 0f, -1f, h, 0f, 0f, 1f),
            )
            270 -> matrix.setValues(
                floatArrayOf(0f, -1f, w, 1f, 0f, 0f, 0f, 0f, 1f),
            )
        }
        if (is_mirroring) {
            matrix.postConcat(
                Matrix().apply { setScale(-1f, 1f, display_width / 2f, 1f) },
            )
        }
        matrix.postTranslate(crop.left.toFloat(), crop.top.toFloat())
        return matrix
    }

    fun close() {
        effect.clearOnDrawListener()
        effect.close()
        handler_thread.quitSafely()
    }
}
