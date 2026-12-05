package com.gpscamera.app.overlay

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface

private const val BACKGROUND_COLOR = 0x80000000.toInt()
private const val LINE_SPACING_RATIO = 0.35f
private const val CORNER_RADIUS_RATIO = 0.75f

fun drawWatermark(
    canvas: Canvas,
    lines: List<String>,
    text_size_px: Float,
    padding_px: Float,
    area_width: Float = canvas.width.toFloat(),
    area_height: Float = canvas.height.toFloat(),
    align_right: Boolean = false,
) {
    if (lines.isEmpty()) return
    val text_paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = text_size_px
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    val line_spacing = text_size_px * LINE_SPACING_RATIO
    val line_height = text_size_px + line_spacing
    val block_height = line_height * lines.size - line_spacing
    val text_width = lines.maxOf { text_paint.measureText(it) }

    val margin = padding_px * 3f
    val left = if (align_right) area_width - margin - text_width else margin
    val bottom = area_height - margin

    val background = RectF(
        left - padding_px,
        bottom - block_height - padding_px,
        left + text_width + padding_px,
        bottom + padding_px,
    )
    val background_paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = BACKGROUND_COLOR }
    val corner_radius = padding_px * CORNER_RADIUS_RATIO
    canvas.drawRoundRect(background, corner_radius, corner_radius, background_paint)

    var baseline = bottom - (lines.size - 1) * line_height
    for (line in lines) {
        val x = if (align_right) {
            left + text_width - text_paint.measureText(line)
        } else {
            left
        }
        canvas.drawText(line, x, baseline, text_paint)
        baseline += line_height
    }
}
