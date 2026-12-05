package com.gpscamera.app.media

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

private const val SEMI_MAJOR_AXIS = 6378245.0
private const val ECCENTRICITY_SQUARED = 0.00669342162296594323

// WGS-84 → GCJ-02（火星坐标）；中国范围外原样返回，避免境外拍摄被误偏移
fun wgs84ToGcj02(latitude: Double, longitude: Double): Pair<Double, Double> {
    if (isOutsideChina(latitude, longitude)) return latitude to longitude

    var latitude_offset = transformLatitude(longitude - 105.0, latitude - 35.0)
    var longitude_offset = transformLongitude(longitude - 105.0, latitude - 35.0)

    val rad_lat = latitude / 180.0 * Math.PI
    var magic = sin(rad_lat)
    magic = 1 - ECCENTRICITY_SQUARED * magic * magic
    val sqrt_magic = sqrt(magic)

    latitude_offset = latitude_offset * 180.0 /
        ((SEMI_MAJOR_AXIS * (1 - ECCENTRICITY_SQUARED)) / (magic * sqrt_magic) * Math.PI)
    longitude_offset = longitude_offset * 180.0 /
        (SEMI_MAJOR_AXIS / sqrt_magic * cos(rad_lat) * Math.PI)

    return (latitude + latitude_offset) to (longitude + longitude_offset)
}

internal fun isOutsideChina(latitude: Double, longitude: Double): Boolean =
    longitude < 72.004 || longitude > 137.8347 || latitude < 0.8293 || latitude > 55.8271

private fun transformLatitude(x: Double, y: Double): Double {
    var result = -100.0 + 2.0 * x + 3.0 * y + 0.2 * y * y + 0.1 * x * y + 0.2 * sqrt(abs(x))
    result += (20.0 * sin(6.0 * x * Math.PI) + 20.0 * sin(2.0 * x * Math.PI)) * 2.0 / 3.0
    result += (20.0 * sin(y * Math.PI) + 40.0 * sin(y / 3.0 * Math.PI)) * 2.0 / 3.0
    result += (160.0 * sin(y / 12.0 * Math.PI) + 320.0 * sin(y * Math.PI / 30.0)) * 2.0 / 3.0
    return result
}

private fun transformLongitude(x: Double, y: Double): Double {
    var result = 300.0 + x + 2.0 * y + 0.1 * x * x + 0.1 * x * y + 0.1 * sqrt(abs(x))
    result += (20.0 * sin(6.0 * x * Math.PI) + 20.0 * sin(2.0 * x * Math.PI)) * 2.0 / 3.0
    result += (20.0 * sin(x * Math.PI) + 40.0 * sin(x / 3.0 * Math.PI)) * 2.0 / 3.0
    result += (150.0 * sin(x / 12.0 * Math.PI) + 300.0 * sin(x / 30.0 * Math.PI)) * 2.0 / 3.0
    return result
}
