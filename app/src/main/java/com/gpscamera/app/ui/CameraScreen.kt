package com.gpscamera.app.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.SensorManager
import android.view.OrientationEventListener
import android.view.Surface
import android.widget.Toast
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.gpscamera.app.R
import com.gpscamera.app.camera.CameraController
import com.gpscamera.app.camera.PhotoQuality
import com.gpscamera.app.camera.VideoQuality
import com.gpscamera.app.gps.GpsRecordRepository
import com.gpscamera.app.gps.GpsRecordService
import com.gpscamera.app.location.LocationTracker
import com.gpscamera.app.location.isUsable
import com.gpscamera.app.media.PHOTO_ALBUM_RELATIVE_PATH
import com.gpscamera.app.media.VIDEO_ALBUM_RELATIVE_PATH
import com.gpscamera.app.media.VideoTrackPoint
import com.gpscamera.app.media.buildWatermarkLines
import com.gpscamera.app.media.savePhoto
import com.gpscamera.app.media.savePhotoJson
import com.gpscamera.app.media.saveVideo
import com.gpscamera.app.media.trackPointFrom
import com.gpscamera.app.overlay.VideoWatermarkEffect
import com.gpscamera.app.overlay.drawWatermark
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.min
import kotlin.math.roundToInt

private const val WATERMARK_TEXT_RATIO = 0.03f
private const val WATERMARK_PADDING_RATIO = 0.02f

private enum class AppTab { PHOTO, VIDEO, GPS_RECORD }

private class RecordingSession(val start_ms: Long) {
    val track: MutableList<VideoTrackPoint> = mutableListOf()
}

@Composable
fun CameraScreen() {
    val context = LocalContext.current
    val lifecycle_owner = LocalLifecycleOwner.current
    val controller = remember { CameraController(context) }
    val location_tracker = remember { LocationTracker(context) }
    val watermark_effect = remember { VideoWatermarkEffect() }
    val preview_view = remember {
        PreviewView(context).apply { scaleType = PreviewView.ScaleType.FILL_CENTER }
    }
    val location_snapshot by location_tracker.location.collectAsState()
    val gps_recording by GpsRecordRepository.is_recording.collectAsState()
    val gps_started_at_ms by GpsRecordRepository.started_at_ms.collectAsState()
    val gps_point_count by GpsRecordRepository.point_count.collectAsState()
    val gps_saved_path by GpsRecordRepository.last_saved_path.collectAsState()
    var now_ms by remember { mutableStateOf(System.currentTimeMillis()) }
    var is_saving by remember { mutableStateOf(false) }
    var tab by rememberSaveable {
        mutableStateOf(AppTab.GPS_RECORD)
    }
    var last_saved_path by rememberSaveable { mutableStateOf<String?>(null) }
    var generate_json by rememberSaveable { mutableStateOf(true) }
    val prefs = remember { context.getSharedPreferences("gps_camera", Context.MODE_PRIVATE) }
    var show_save_hint by remember {
        mutableStateOf(prefs.getBoolean("show_save_hint", true))
    }
    var show_watermark by remember {
        mutableStateOf(prefs.getBoolean("show_watermark", true))
    }
    var photo_quality by remember {
        mutableStateOf(PhotoQuality.fromKey(prefs.getString("photo_quality", null)))
    }
    var video_quality by remember {
        mutableStateOf(VideoQuality.fromKey(prefs.getString("video_quality", null)))
    }
    var tools_expanded by rememberSaveable { mutableStateOf(false) }
    var is_recording by remember { mutableStateOf(false) }
    var record_seconds by remember { mutableStateOf(0) }
    val recording_session = remember { mutableStateOf<RecordingSession?>(null) }
    var focus_point by remember { mutableStateOf<Offset?>(null) }
    var device_rotation by remember { mutableStateOf(Surface.ROTATION_0) }
    val focus_scale = remember { Animatable(1f) }
    val focus_alpha = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val rotation_tracker = remember { StableRotationTracker() }
    val orientation_listener = remember {
        object : OrientationEventListener(context, SensorManager.SENSOR_DELAY_UI) {
            override fun onOrientationChanged(orientation: Int) {
                if (orientation == OrientationEventListener.ORIENTATION_UNKNOWN) return
                val rotation = rotation_tracker.onOrientation(orientation) ?: return
                device_rotation = rotation
                controller.updateRotation(rotation)
            }
        }
    }

    DisposableEffect(Unit) {
        location_tracker.start()
        if (orientation_listener.canDetectOrientation()) {
            orientation_listener.enable()
        }
        onDispose {
            orientation_listener.disable()
            location_tracker.stop()
            watermark_effect.close()
        }
    }
    LaunchedEffect(Unit) {
        while (true) {
            now_ms = System.currentTimeMillis()
            delay(1000L)
        }
    }
    LaunchedEffect(tab, photo_quality, video_quality) {
        when (tab) {
            AppTab.PHOTO -> controller.bindPhoto(
                lifecycle_owner,
                preview_view,
                device_rotation,
                photo_quality,
            )
            AppTab.VIDEO -> controller.bindVideo(
                lifecycle_owner,
                preview_view,
                watermark_effect.effect,
                device_rotation,
                video_quality,
            )
            AppTab.GPS_RECORD -> controller.unbindAll()
        }
    }
    LaunchedEffect(gps_saved_path) {
        val path = gps_saved_path ?: return@LaunchedEffect
        last_saved_path = path
        Toast.makeText(
            context,
            context.getString(R.string.gps_record_saved_hint, path),
            Toast.LENGTH_LONG,
        ).show()
        GpsRecordRepository.clear_last_saved_path()
    }
    LaunchedEffect(is_recording) {
        while (is_recording) {
            val session = recording_session.value
            record_seconds = if (session == null) {
                0
            } else {
                ((System.currentTimeMillis() - session.start_ms) / 1000).toInt()
            }
            delay(250L)
        }
    }
    LaunchedEffect(is_recording) {
        while (is_recording) {
            val session = recording_session.value ?: break
            val sample_time = System.currentTimeMillis()
            val snapshot = location_snapshot.takeIf { it.isUsable(sample_time) }
            session.track.add(
                trackPointFrom(sample_time - session.start_ms, sample_time, snapshot),
            )
            delay(1000L)
        }
    }

    val lines = buildWatermarkLines(
        time_ms = now_ms,
        latitude = location_snapshot?.latitude ?: 0.0,
        longitude = location_snapshot?.longitude ?: 0.0,
        is_location_valid = location_snapshot.isUsable(now_ms),
    )
    LaunchedEffect(lines, tab, show_watermark) {
        if (tab == AppTab.VIDEO) {
            watermark_effect.updateLines(if (show_watermark) lines else emptyList())
        }
    }

    fun triggerFocus(point: Offset) {
        focus_point = point
        controller.focus(point.x, point.y)
        scope.launch {
            focus_scale.snapTo(1.35f)
            focus_alpha.snapTo(1f)
            focus_scale.animateTo(1f, tween(150))
        }
        scope.launch {
            delay(900L)
            focus_alpha.animateTo(0f, tween(200))
        }
    }

    fun capturePhoto() {
        if (is_saving || is_recording) return
        val capture_time = System.currentTimeMillis()
        val snapshot = location_snapshot
        val capture_lines = buildWatermarkLines(
            time_ms = capture_time,
            latitude = snapshot?.latitude ?: 0.0,
            longitude = snapshot?.longitude ?: 0.0,
            is_location_valid = snapshot.isUsable(capture_time),
        )
        val raw_file = File(context.cacheDir, "raw_capture_$capture_time.jpg")
        is_saving = true

        controller.takePhoto(raw_file) { is_success ->
            if (!is_success) {
                is_saving = false
                raw_file.delete()
                Toast.makeText(context, R.string.photo_capture_failed, Toast.LENGTH_SHORT).show()
                return@takePhoto
            }
            scope.launch {
                val result = runCatching {
                    savePhoto(
                        context,
                        raw_file,
                        if (show_watermark) capture_lines else emptyList(),
                        snapshot,
                        capture_time,
                    )
                }.getOrElse { error ->
                    Toast.makeText(
                        context,
                        context.getString(
                            R.string.photo_save_failed,
                            error.message ?: "未知错误",
                        ),
                        Toast.LENGTH_LONG,
                    ).show()
                    is_saving = false
                    return@launch
                }

                val json_path = if (generate_json) {
                    runCatching {
                        savePhotoJson(context, result.display_name, capture_time, snapshot)
                    }.getOrNull()
                } else {
                    null
                }

                if (show_save_hint) {
                    val hint_text = when {
                        json_path != null -> context.getString(
                            R.string.saved_photo_json_hint,
                            PHOTO_ALBUM_RELATIVE_PATH,
                            json_path,
                        )
                        generate_json -> context.getString(
                            R.string.saved_photo_json_failed_hint,
                            PHOTO_ALBUM_RELATIVE_PATH,
                        )
                        else -> context.getString(
                            R.string.saved_photo_hint,
                            PHOTO_ALBUM_RELATIVE_PATH,
                        )
                    }
                    Toast.makeText(context, hint_text, Toast.LENGTH_LONG).show()
                }
                is_saving = false
            }
        }
    }

    fun startVideoRecording() {
        if (is_saving || is_recording) return
        val start_ms = System.currentTimeMillis()
        val session = RecordingSession(start_ms)
        val raw_file = File(context.cacheDir, "raw_video_$start_ms.mp4")
        val with_audio = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED

        val started = controller.startRecording(raw_file, with_audio) { event ->
            if (event is VideoRecordEvent.Finalize) {
                is_recording = false
                record_seconds = 0
                val finished_session = recording_session.value
                recording_session.value = null
                if (event.hasError()) {
                    raw_file.delete()
                    Toast.makeText(
                        context,
                        context.getString(R.string.video_save_failed, "录制错误 ${event.error}"),
                        Toast.LENGTH_LONG,
                    ).show()
                    return@startRecording
                }
                val end_ms = System.currentTimeMillis()
                val snapshot = location_snapshot
                scope.launch {
                    is_saving = true
                    runCatching {
                        saveVideo(
                            context,
                            raw_file,
                            start_ms,
                            end_ms,
                            finished_session?.track ?: emptyList(),
                            snapshot,
                            generate_json,
                        )
                    }.onSuccess { result ->
                        if (show_save_hint) {
                            val hint_text = when {
                                result.json_path != null -> context.getString(
                                    R.string.saved_video_json_hint,
                                    VIDEO_ALBUM_RELATIVE_PATH,
                                    result.json_path,
                                )
                                generate_json -> context.getString(
                                    R.string.saved_video_json_failed_hint,
                                    VIDEO_ALBUM_RELATIVE_PATH,
                                )
                                else -> context.getString(
                                    R.string.saved_video_hint,
                                    VIDEO_ALBUM_RELATIVE_PATH,
                                )
                            }
                            Toast.makeText(context, hint_text, Toast.LENGTH_LONG).show()
                        }
                    }.onFailure { error ->
                        Toast.makeText(
                            context,
                            context.getString(
                                R.string.video_save_failed,
                                error.message ?: "未知错误",
                            ),
                            Toast.LENGTH_LONG,
                        ).show()
                    }
                    is_saving = false
                }
            }
        }

        if (started) {
            recording_session.value = session
            is_recording = true
            record_seconds = 0
        } else {
            raw_file.delete()
            Toast.makeText(context, R.string.video_capture_failed, Toast.LENGTH_SHORT).show()
        }
    }

    fun onShutterClick() {
        when (tab) {
            AppTab.PHOTO -> capturePhoto()
            AppTab.VIDEO -> if (is_recording) controller.stopRecording() else startVideoRecording()
            AppTab.GPS_RECORD -> Unit
        }
    }

    fun selectTab(next_tab: AppTab) {
        if (is_recording || is_saving) return
        tab = next_tab
    }

    fun toggleGpsRecord() {
        if (gps_recording) {
            GpsRecordService.stop(context)
            return
        }
        val has_location = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED || ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        if (!has_location) {
            Toast.makeText(context, R.string.gps_record_need_location, Toast.LENGTH_LONG).show()
            return
        }
        GpsRecordService.start(context)
    }

    fun cycleQuality() {
        if (is_recording) {
            Toast.makeText(context, R.string.quality_locked_recording, Toast.LENGTH_SHORT).show()
            return
        }
        if (is_saving) {
            Toast.makeText(context, R.string.quality_locked_saving, Toast.LENGTH_SHORT).show()
            return
        }
        when (tab) {
            AppTab.PHOTO -> {
                photo_quality = photo_quality.next()
                prefs.edit().putString("photo_quality", photo_quality.name).apply()
            }
            AppTab.VIDEO -> {
                video_quality = video_quality.next()
                prefs.edit().putString("video_quality", video_quality.name).apply()
            }
            AppTab.GPS_RECORD -> Unit
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTapGestures { offset -> triggerFocus(offset) }
                },
        ) {
            AndroidView(
                factory = { preview_view },
                modifier = Modifier.fillMaxSize(),
            )
        }

        if (show_watermark) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawIntoCanvas { canvas ->
                    val short_side = min(size.width, size.height)
                    val text_px = short_side * WATERMARK_TEXT_RATIO
                    val padding_px = short_side * WATERMARK_PADDING_RATIO
                    when (device_rotation) {
                        // 界面锁定竖屏，但成片会跟随手机转成横版；
                        // 预览水印按成片方向绘制，并贴到用户视角的右下角
                        Surface.ROTATION_270 -> withTransform({
                            translate(0f, size.height)
                            rotate(-90f, pivot = Offset.Zero)
                        }) {
                            drawWatermark(
                                canvas.nativeCanvas,
                                lines,
                                text_px,
                                padding_px,
                                area_width = size.height,
                                area_height = size.width,
                                align_right = true,
                            )
                        }
                        Surface.ROTATION_90 -> withTransform({
                            translate(size.width, 0f)
                            rotate(90f, pivot = Offset.Zero)
                        }) {
                            drawWatermark(
                                canvas.nativeCanvas,
                                lines,
                                text_px,
                                padding_px,
                                area_width = size.height,
                                area_height = size.width,
                                align_right = true,
                            )
                        }
                        else -> drawWatermark(
                            canvas.nativeCanvas,
                            lines,
                            text_px,
                            padding_px,
                            align_right = true,
                        )
                    }
                }
            }
        }

        focus_point?.let { point ->
            Box(
                modifier = Modifier
                    .offset {
                        IntOffset(
                            (point.x - 32.dp.toPx()).roundToInt(),
                            (point.y - 32.dp.toPx()).roundToInt(),
                        )
                    }
                    .size(64.dp)
                    .graphicsLayer {
                        scaleX = focus_scale.value
                        scaleY = focus_scale.value
                        alpha = focus_alpha.value
                    }
                    .border(2.dp, Color.White, RoundedCornerShape(8.dp)),
            )
        }

        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                // 状态栏已隐藏，safeDrawing 只保留挖孔/刘海的安全距离
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top))
                .padding(top = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            ToggleChip(
                text = stringResource(R.string.tools_label),
                is_on = tools_expanded,
                on_toggle = { tools_expanded = !tools_expanded },
            )
            if (tools_expanded) {
                Spacer(Modifier.height(8.dp))
                Column(
                    modifier = Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0xB3000000))
                        .padding(10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ToggleChip(
                        text = stringResource(
                            if (generate_json) R.string.json_toggle_on else R.string.json_toggle_off,
                        ),
                        is_on = generate_json,
                        on_toggle = { generate_json = !generate_json },
                    )
                    ToggleChip(
                        text = stringResource(
                            if (show_save_hint) R.string.hint_toggle_on else R.string.hint_toggle_off,
                        ),
                        is_on = show_save_hint,
                        on_toggle = {
                            show_save_hint = !show_save_hint
                            prefs.edit().putBoolean("show_save_hint", show_save_hint).apply()
                        },
                    )
                    ToggleChip(
                        text = stringResource(
                            if (show_watermark) {
                                R.string.watermark_toggle_on
                            } else {
                                R.string.watermark_toggle_off
                            },
                        ),
                        is_on = show_watermark,
                        on_toggle = {
                            show_watermark = !show_watermark
                            prefs.edit().putBoolean("show_watermark", show_watermark).apply()
                        },
                    )
                }
            }
        }

        if (tab == AppTab.GPS_RECORD) {
            GpsRecordPage(
                now_ms = now_ms,
                is_recording = gps_recording,
                started_at_ms = gps_started_at_ms,
                point_count = gps_point_count,
                last_saved_path = last_saved_path,
                on_toggle = { toggleGpsRecord() },
            )
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 36.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (tab != AppTab.GPS_RECORD) {
                if (is_recording) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .background(Color(0xFFE53935), CircleShape),
                        )
                        Text(
                            text = formatRecordingTime(record_seconds),
                            color = Color.White,
                            fontSize = 13.sp,
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                }

                val quality_label = stringResource(
                    when (tab) {
                        AppTab.PHOTO -> photo_quality.label_res
                        AppTab.VIDEO -> video_quality.label_res
                        AppTab.GPS_RECORD -> R.string.gps_record_idle
                    },
                )
                QualityChip(
                    text = stringResource(R.string.quality_chip, quality_label),
                    is_locked = is_recording || is_saving,
                    on_click = { cycleQuality() },
                )
                Spacer(Modifier.height(14.dp))
            }

            Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                ModeLabel(
                    text = stringResource(R.string.mode_gps_record),
                    selected = tab == AppTab.GPS_RECORD,
                    onClick = { selectTab(AppTab.GPS_RECORD) },
                )
                ModeLabel(
                    text = stringResource(R.string.mode_photo),
                    selected = tab == AppTab.PHOTO,
                    onClick = { selectTab(AppTab.PHOTO) },
                )
                ModeLabel(
                    text = stringResource(R.string.mode_video),
                    selected = tab == AppTab.VIDEO,
                    onClick = { selectTab(AppTab.VIDEO) },
                )
            }

            if (tab != AppTab.GPS_RECORD) {
                Spacer(Modifier.height(16.dp))

                val shutter_color = when {
                    is_saving -> Color(0xFF888888)
                    tab == AppTab.PHOTO -> Color.White
                    else -> Color(0xFFE53935)
                }
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .border(4.dp, Color.White, CircleShape)
                        .clip(CircleShape)
                        .clickable(enabled = !is_saving) { onShutterClick() }
                        .padding(6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    if (tab == AppTab.VIDEO && is_recording) {
                        Box(
                            modifier = Modifier
                                .size(26.dp)
                                .background(Color(0xFFE53935), RoundedCornerShape(6.dp)),
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(CircleShape)
                                .background(shutter_color),
                        )
                    }
                }
            }
        }
    }
}

private fun formatRecordingTime(seconds: Int): String =
    String.format("%02d:%02d", seconds / 60, seconds % 60)

private fun formatElapsedTime(seconds: Int): String {
    val hours = seconds / 3600
    val minutes = (seconds % 3600) / 60
    val secs = seconds % 60
    return if (hours > 0) {
        String.format("%02d:%02d:%02d", hours, minutes, secs)
    } else {
        String.format("%02d:%02d", minutes, secs)
    }
}

@Composable
private fun GpsRecordPage(
    now_ms: Long,
    is_recording: Boolean,
    started_at_ms: Long?,
    point_count: Int,
    last_saved_path: String?,
    on_toggle: () -> Unit,
) {
    val elapsed_seconds = if (is_recording && started_at_ms != null) {
        ((now_ms - started_at_ms) / 1000).coerceAtLeast(0L).toInt()
    } else {
        0
    }
    Box(modifier = Modifier.fillMaxSize()) {
        // 盖住下面的相机预览并吞掉空白区域的点击
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .pointerInput(Unit) { detectTapGestures { } },
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = 96.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = stringResource(R.string.gps_record_title),
                color = Color.White,
                fontSize = 20.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(18.dp))
            Text(
                text = formatElapsedTime(elapsed_seconds),
                color = Color.White,
                fontSize = 42.sp,
                fontWeight = FontWeight.Light,
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = if (is_recording) {
                    stringResource(R.string.gps_record_points, point_count)
                } else {
                    stringResource(R.string.gps_record_idle)
                },
                color = Color(0x99FFFFFF),
                fontSize = 13.sp,
            )
            Spacer(Modifier.height(36.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(if (is_recording) Color(0xFFE53935) else Color(0xFF2ECC71))
                    .clickable(onClick = on_toggle)
                    .padding(horizontal = 40.dp, vertical = 16.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(
                        if (is_recording) R.string.gps_record_stop else R.string.gps_record_start,
                    ),
                    color = Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Spacer(Modifier.height(16.dp))
            Text(
                text = stringResource(R.string.gps_record_background_hint),
                color = Color(0x66FFFFFF),
                fontSize = 12.sp,
            )
            if (!is_recording && last_saved_path != null) {
                Spacer(Modifier.height(20.dp))
                Text(
                    text = stringResource(R.string.gps_record_last_saved, last_saved_path),
                    color = Color(0x99FFFFFF),
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 32.dp),
                )
            }
        }
    }
}

@Composable
private fun ModeLabel(text: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        text = text,
        color = if (selected) Color.White else Color(0x99FFFFFF),
        fontSize = 15.sp,
        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
        modifier = Modifier
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 6.dp),
    )
}

@Composable
private fun QualityChip(text: String, is_locked: Boolean, on_click: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(Color(0x99000000))
            .clickable(onClick = on_click)
            .padding(horizontal = 14.dp, vertical = 6.dp),
    ) {
        Text(
            text = text,
            color = if (is_locked) Color(0x66FFFFFF) else Color.White,
            fontSize = 13.sp,
        )
    }
}

@Composable
private fun ToggleChip(text: String, is_on: Boolean, on_toggle: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(Color(0x99000000))
            .clickable(onClick = on_toggle)
            .padding(horizontal = 14.dp, vertical = 6.dp),
    ) {
        Text(
            text = text,
            color = if (is_on) Color(0xFF7CFFB2) else Color(0xFFFFB4B4),
            fontSize = 13.sp,
        )
    }
}
