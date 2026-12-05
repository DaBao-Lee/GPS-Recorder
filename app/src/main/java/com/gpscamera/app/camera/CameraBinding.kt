package com.gpscamera.app.camera

import android.content.Context
import android.util.Log
import android.util.Size
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.core.UseCaseGroup
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.effects.OverlayEffect
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import java.io.File
import java.util.concurrent.TimeUnit

private const val TAG = "CameraController"

class CameraController(private val context: Context) {

    private var image_capture: ImageCapture? = null
    private var video_capture: VideoCapture<Recorder>? = null
    private var recording: Recording? = null
    private var camera: Camera? = null
    private var bound_preview_view: PreviewView? = null

    fun focus(point_x: Float, point_y: Float) {
        val active_camera = camera ?: return
        val factory = bound_preview_view?.meteringPointFactory ?: return
        val point = factory.createPoint(point_x, point_y)
        val action = FocusMeteringAction.Builder(
            point,
            FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE,
        ).setAutoCancelDuration(3, TimeUnit.SECONDS).build()
        runCatching { active_camera.cameraControl.startFocusAndMetering(action) }
            .onFailure { Log.e(TAG, "对焦失败", it) }
    }

    fun bindPhoto(
        lifecycle_owner: LifecycleOwner,
        preview_view: PreviewView,
        rotation: Int,
        quality: PhotoQuality,
    ) {
        withCameraProvider { camera_provider ->
            val preview = Preview.Builder().build().apply {
                setSurfaceProvider(preview_view.surfaceProvider)
            }
            val capture = ImageCapture.Builder()
                .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                .setJpegQuality(quality.jpeg_quality)
                .setResolutionSelector(
                    ResolutionSelector.Builder()
                        .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
                        .setResolutionStrategy(
                            ResolutionStrategy(
                                Size(quality.target_width, quality.target_height),
                                ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER,
                            ),
                        )
                        .build(),
                )
                .build()
            capture.targetRotation = rotation
            image_capture = capture
            video_capture = null
            bound_preview_view = preview_view
            camera_provider.unbindAll()
            camera = camera_provider.bindToLifecycle(
                lifecycle_owner,
                CameraSelector.DEFAULT_BACK_CAMERA,
                preview,
                capture,
            )
        }
    }

    fun bindVideo(
        lifecycle_owner: LifecycleOwner,
        preview_view: PreviewView,
        effect: OverlayEffect,
        rotation: Int,
        quality: VideoQuality,
    ) {
        withCameraProvider { camera_provider ->
            val preview = Preview.Builder().build().apply {
                setSurfaceProvider(preview_view.surfaceProvider)
            }
            val recorder = Recorder.Builder()
                .setQualitySelector(
                    QualitySelector.from(
                        quality.quality,
                        FallbackStrategy.lowerQualityOrHigherThan(quality.quality),
                    ),
                )
                .setTargetVideoEncodingBitRate(quality.bitrate)
                .build()
            val capture = VideoCapture.withOutput(recorder)
            capture.targetRotation = rotation
            val use_cases = UseCaseGroup.Builder()
                .addUseCase(preview)
                .addUseCase(capture)
                .addEffect(effect)
                .build()
            image_capture = null
            video_capture = capture
            bound_preview_view = preview_view
            camera_provider.unbindAll()
            camera = camera_provider.bindToLifecycle(
                lifecycle_owner,
                CameraSelector.DEFAULT_BACK_CAMERA,
                use_cases,
            )
        }
    }

    private inline fun withCameraProvider(crossinline block: (ProcessCameraProvider) -> Unit) {
        val provider_future = ProcessCameraProvider.getInstance(context)
        provider_future.addListener({
            runCatching { block(provider_future.get()) }
                .onFailure { Log.e(TAG, "相机绑定失败", it) }
        }, ContextCompat.getMainExecutor(context))
    }

    fun updateRotation(rotation: Int) {
        image_capture?.targetRotation = rotation
        video_capture?.targetRotation = rotation
    }

    // 进入纯 GPS 记录页时释放相机，回到照片/视频再由 bind* 重新绑定
    fun unbindAll() {
        image_capture = null
        video_capture = null
        camera = null
        bound_preview_view = null
        withCameraProvider { it.unbindAll() }
    }

    fun takePhoto(output_file: File, on_finished: (Boolean) -> Unit) {
        val capture = image_capture ?: run {
            on_finished(false)
            return
        }
        val options = ImageCapture.OutputFileOptions.Builder(output_file).build()
        capture.takePicture(
            options,
            ContextCompat.getMainExecutor(context),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(output_file_results: ImageCapture.OutputFileResults) {
                    on_finished(true)
                }

                override fun onError(exception: ImageCaptureException) {
                    Log.e(TAG, "拍照失败", exception)
                    on_finished(false)
                }
            },
        )
    }

    fun startRecording(
        output_file: File,
        with_audio: Boolean,
        on_event: (VideoRecordEvent) -> Unit,
    ): Boolean {
        val capture = video_capture ?: return false
        if (recording != null) return false
        var pending = capture.output.prepareRecording(
            context,
            FileOutputOptions.Builder(output_file).build(),
        )
        if (with_audio) {
            pending = runCatching { pending.withAudioEnabled() }.getOrElse { pending }
        }
        recording = pending.start(ContextCompat.getMainExecutor(context)) { event -> on_event(event) }
        return true
    }

    fun stopRecording() {
        recording?.stop()
        recording = null
    }
}
