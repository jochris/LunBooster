package com.example.system

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class OverlayMediaCaptureEngine(
    private val context: Context,
    private val scope: CoroutineScope
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val projectionManager =
        context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager

    private val _isRecording = MutableStateFlow(false)
    val isRecording: StateFlow<Boolean> = _isRecording.asStateFlow()

    private val _recordingElapsedSeconds = MutableStateFlow(0)
    val recordingElapsedSeconds: StateFlow<Int> = _recordingElapsedSeconds.asStateFlow()

    private var activeProjection: MediaProjection? = null
    private var activeVirtualDisplay: VirtualDisplay? = null
    private var activeRecorder: MediaRecorder? = null
    private var activeVideoUri: Uri? = null
    private var activeVideoPfd: ParcelFileDescriptor? = null
    private var activeVideoFileName: String? = null
    private var recordingTimerJob: Job? = null

    fun formatElapsed(seconds: Int): String {
        val mins = seconds / 60
        val secs = seconds % 60
        return String.format(Locale.US, "%02d:%02d", mins, secs)
    }

    suspend fun captureScreenshot(
        resultCode: Int,
        resultData: Intent
    ): Result<String> = withContext(Dispatchers.IO) {
        var projection: MediaProjection? = null
        var virtualDisplay: VirtualDisplay? = null
        var imageReader: ImageReader? = null

        runCatching {
            val metrics = context.resources.displayMetrics
            val width = metrics.widthPixels.coerceAtLeast(360)
            val height = metrics.heightPixels.coerceAtLeast(640)
            val densityDpi = metrics.densityDpi

            projection = withContext(Dispatchers.Main) {
                projectionManager.getMediaProjection(resultCode, resultData)?.also { mp ->
                    mp.registerCallback(object : MediaProjection.Callback() {
                        override fun onStop() {
                            runCatching { virtualDisplay?.release() }
                            runCatching { imageReader?.close() }
                        }
                    }, mainHandler)
                }
            } ?: error("MediaProjection unavailable")

            val reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2)
            imageReader = reader

            virtualDisplay = withContext(Dispatchers.Main) {
                projection.createVirtualDisplay(
                    "LunBoosterScreenshot",
                    width,
                    height,
                    densityDpi,
                    DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                    reader.surface,
                    null,
                    mainHandler
                )
            }

            delay(180)
            var image = reader.acquireLatestImage()
            var attempts = 0
            while (image == null && attempts < 8) {
                delay(70)
                image = reader.acquireLatestImage()
                attempts++
            }

            val capturedImage = image ?: error("Failed to acquire screen frame")
            val bitmap = try {
                val plane = capturedImage.planes[0]
                val buffer = plane.buffer
                val pixelStride = plane.pixelStride
                val rowStride = plane.rowStride
                val rowPadding = rowStride - pixelStride * width
                val paddedWidth = width + (rowPadding / pixelStride).coerceAtLeast(0)

                val fullBitmap = Bitmap.createBitmap(paddedWidth, height, Bitmap.Config.ARGB_8888)
                fullBitmap.copyPixelsFromBuffer(buffer)
                if (paddedWidth != width) {
                    val cropped = Bitmap.createBitmap(fullBitmap, 0, 0, width, height)
                    fullBitmap.recycle()
                    cropped
                } else {
                    fullBitmap
                }
            } finally {
                capturedImage.close()
            }

            val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val fileName = "LunBooster_$timestamp.png"
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(
                        MediaStore.Images.Media.RELATIVE_PATH,
                        Environment.DIRECTORY_PICTURES + "/LunBooster"
                    )
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
            }

            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: error("Unable to create MediaStore image entry")

            resolver.openOutputStream(uri)?.use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                out.flush()
            } ?: error("Unable to open image output stream")

            bitmap.recycle()

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val doneValues = ContentValues().apply {
                    put(MediaStore.Images.Media.IS_PENDING, 0)
                }
                resolver.update(uri, doneValues, null, null)
            }

            fileName
        }.also {
            withContext(Dispatchers.Main) {
                runCatching { virtualDisplay?.release() }
                runCatching { imageReader?.close() }
                runCatching { projection?.stop() }
            }
        }
    }

    fun startRecording(
        resultCode: Int,
        resultData: Intent,
        onTick: (Int) -> Unit,
        onStoppedUnexpectedly: () -> Unit
    ): Result<String> {
        if (_isRecording.value) {
            return Result.success(activeVideoFileName ?: "LunBooster_Record.mp4")
        }

        return runCatching {
            val metrics = context.resources.displayMetrics
            val rawW = metrics.widthPixels.coerceAtLeast(360)
            val rawH = metrics.heightPixels.coerceAtLeast(640)
            val scale = if (rawW.coerceAtLeast(rawH) > 1280) {
                1280f / rawW.coerceAtLeast(rawH).toFloat()
            } else {
                1f
            }
            val videoW = (((rawW * scale).toInt() / 16) * 16).coerceAtLeast(320)
            val videoH = (((rawH * scale).toInt() / 16) * 16).coerceAtLeast(320)
            val densityDpi = metrics.densityDpi

            val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val fileName = "LunBooster_Rec_$timestamp.mp4"

            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(
                        MediaStore.Video.Media.RELATIVE_PATH,
                        Environment.DIRECTORY_MOVIES + "/LunBooster"
                    )
                    put(MediaStore.Video.Media.IS_PENDING, 1)
                }
            }

            val resolver = context.contentResolver
            val videoUri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                ?: error("Unable to create MediaStore video entry")
            val pfd = resolver.openFileDescriptor(videoUri, "rw")
                ?: error("Unable to open video file descriptor")

            val projection = projectionManager.getMediaProjection(resultCode, resultData)
                ?: error("MediaProjection unavailable")

            projection.registerCallback(object : MediaProjection.Callback() {
                override fun onStop() {
                    if (_isRecording.value) {
                        stopRecording()
                        onStoppedUnexpectedly()
                    }
                }
            }, mainHandler)

            val recorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(context)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }

            recorder.apply {
                setVideoSource(MediaRecorder.VideoSource.SURFACE)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setVideoEncoder(MediaRecorder.VideoEncoder.H264)
                setVideoSize(videoW, videoH)
                setVideoFrameRate(30)
                setVideoEncodingBitRate(6_000_000)
                setOutputFile(pfd.fileDescriptor)
                prepare()
            }

            val virtualDisplay = projection.createVirtualDisplay(
                "LunBoosterScreenRecorder",
                videoW,
                videoH,
                densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                recorder.surface,
                null,
                mainHandler
            )

            recorder.start()

            activeProjection = projection
            activeVirtualDisplay = virtualDisplay
            activeRecorder = recorder
            activeVideoUri = videoUri
            activeVideoPfd = pfd
            activeVideoFileName = fileName

            _recordingElapsedSeconds.value = 0
            _isRecording.value = true

            recordingTimerJob?.cancel()
            recordingTimerJob = scope.launch(Dispatchers.Main) {
                while (isActive && _isRecording.value) {
                    delay(1000)
                    if (_isRecording.value) {
                        val next = _recordingElapsedSeconds.value + 1
                        _recordingElapsedSeconds.value = next
                        onTick(next)
                    }
                }
            }

            fileName
        }.onFailure {
            cleanupRecordingResources(discardFile = true)
        }
    }

    fun stopRecording(): String? {
        if (!_isRecording.value && activeRecorder == null) return null
        _isRecording.value = false
        recordingTimerJob?.cancel()
        recordingTimerJob = null

        val savedFileName = activeVideoFileName
        val uri = activeVideoUri

        runCatching { activeRecorder?.stop() }
        cleanupRecordingResources(discardFile = false)

        if (uri != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching {
                val values = ContentValues().apply {
                    put(MediaStore.Video.Media.IS_PENDING, 0)
                }
                context.contentResolver.update(uri, values, null, null)
            }
        }
        return savedFileName
    }

    private fun cleanupRecordingResources(discardFile: Boolean) {
        _isRecording.value = false
        recordingTimerJob?.cancel()
        recordingTimerJob = null

        runCatching { activeRecorder?.reset() }
        runCatching { activeRecorder?.release() }
        activeRecorder = null

        runCatching { activeVirtualDisplay?.release() }
        activeVirtualDisplay = null

        val projection = activeProjection
        activeProjection = null
        runCatching { projection?.stop() }

        runCatching { activeVideoPfd?.close() }
        activeVideoPfd = null

        if (discardFile) {
            activeVideoUri?.let { uri ->
                runCatching { context.contentResolver.delete(uri, null, null) }
            }
        }
        activeVideoUri = null
        activeVideoFileName = null
    }
}
