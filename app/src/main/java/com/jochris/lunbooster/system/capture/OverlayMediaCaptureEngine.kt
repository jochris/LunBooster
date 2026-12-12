package com.jochris.lunbooster.system

import android.Manifest
import android.annotation.SuppressLint
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.ImageReader
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.Process
import android.provider.MediaStore
import android.util.DisplayMetrics
import android.view.Surface
import android.view.WindowManager
import androidx.core.content.ContextCompat
import com.jochris.lunbooster.data.model.RecordedVideoItem
import com.jochris.lunbooster.data.model.RecorderAudioSource
import com.jochris.lunbooster.data.model.UserPreferences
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
import java.io.FileDescriptor
import java.nio.ByteBuffer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.atomic.AtomicBoolean

class OverlayMediaCaptureEngine(
    private val context: Context,
    private val scope: CoroutineScope
) {
    companion object {
        fun queryRecordedVideos(context: Context): List<RecordedVideoItem> {
            val result = mutableListOf<RecordedVideoItem>()
            runCatching {
                val projection = arrayOf(
                    MediaStore.Video.Media._ID,
                    MediaStore.Video.Media.DISPLAY_NAME,
                    MediaStore.Video.Media.SIZE,
                    MediaStore.Video.Media.DURATION,
                    MediaStore.Video.Media.DATE_ADDED
                )
                val selection = "${MediaStore.Video.Media.DISPLAY_NAME} LIKE ?"
                val selectionArgs = arrayOf("LunBooster_Rec_%")
                val sortOrder = "${MediaStore.Video.Media.DATE_ADDED} DESC"

                context.contentResolver.query(
                    MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                    projection,
                    selection,
                    selectionArgs,
                    sortOrder
                )?.use { cursor ->
                    val idCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
                    val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
                    val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.SIZE)
                    val durCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DURATION)
                    val dateCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DATE_ADDED)

                    while (cursor.moveToNext() && result.size < 20) {
                        val id = cursor.getLong(idCol)
                        val name = cursor.getString(nameCol) ?: "LunBooster_Rec.mp4"
                        val size = cursor.getLong(sizeCol).coerceAtLeast(0L)
                        val duration = cursor.getLong(durCol).coerceAtLeast(0L)
                        val dateAdded = cursor.getLong(dateCol).coerceAtLeast(0L)
                        val uri = ContentUris.withAppendedId(
                            MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                            id
                        ).toString()
                        result.add(
                            RecordedVideoItem(
                                id = id,
                                contentUri = uri,
                                displayName = name,
                                sizeBytes = size,
                                durationMs = duration,
                                dateAddedSec = dateAdded
                            )
                        )
                    }
                }
            }
            return result
        }
    }

    private data class CaptureDisplayMetrics(
        val width: Int,
        val height: Int,
        val densityDpi: Int
    )

    private val mainHandler = Handler(Looper.getMainLooper())
    private val projectionManager =
        context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager

    private val _isRecording = MutableStateFlow(false)
    val isRecording: StateFlow<Boolean> = _isRecording.asStateFlow()

    private val _isPaused = MutableStateFlow(false)
    val isPaused: StateFlow<Boolean> = _isPaused.asStateFlow()

    private val _recordingElapsedSeconds = MutableStateFlow(0)
    val recordingElapsedSeconds: StateFlow<Int> = _recordingElapsedSeconds.asStateFlow()

    private val stopLock = Any()
    private var activeProjection: MediaProjection? = null
    private var activeVirtualDisplay: VirtualDisplay? = null
    private var activeRecorder: MediaRecorder? = null
    private var activeMuxerEngine: HardwareMediaMuxerEngine? = null
    private var activeVideoUri: Uri? = null
    private var activeVideoPfd: ParcelFileDescriptor? = null
    private var activeVideoFileName: String? = null
    private var activeCaptureWidth: Int = 0
    private var activeCaptureHeight: Int = 0
    private var activeCaptureScale: Float = 1f
    private var recordingTimerJob: Job? = null

    fun formatElapsed(seconds: Int): String {
        val mins = seconds / 60
        val secs = seconds % 60
        return String.format(Locale.US, "%02d:%02d", mins, secs)
    }

    private fun resolveRealDisplayMetrics(): CaptureDisplayMetrics {
        val wm = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
        val resMetrics = context.resources.displayMetrics
        val densityDpi = resMetrics.densityDpi.coerceAtLeast(160)
        if (wm != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = runCatching { wm.maximumWindowMetrics.bounds }.getOrNull()
            if (bounds != null && bounds.width() > 0 && bounds.height() > 0) {
                return CaptureDisplayMetrics(
                    width = bounds.width().coerceAtLeast(360),
                    height = bounds.height().coerceAtLeast(360),
                    densityDpi = densityDpi
                )
            }
        }
        val realMetrics = DisplayMetrics()
        @Suppress("DEPRECATION")
        val display = wm?.defaultDisplay
        if (display != null) {
            @Suppress("DEPRECATION")
            runCatching { display.getRealMetrics(realMetrics) }
            if (realMetrics.widthPixels > 0 && realMetrics.heightPixels > 0) {
                return CaptureDisplayMetrics(
                    width = realMetrics.widthPixels.coerceAtLeast(360),
                    height = realMetrics.heightPixels.coerceAtLeast(360),
                    densityDpi = realMetrics.densityDpi.coerceAtLeast(160)
                )
            }
        }
        return CaptureDisplayMetrics(
            width = resMetrics.widthPixels.coerceAtLeast(360),
            height = resMetrics.heightPixels.coerceAtLeast(360),
            densityDpi = densityDpi
        )
    }

    suspend fun captureScreenshot(
        resultCode: Int,
        resultData: Intent
    ): Result<String> = withContext(Dispatchers.IO) {
        var projection: MediaProjection? = null
        var virtualDisplay: VirtualDisplay? = null
        var imageReader: ImageReader? = null

        runCatching {
            val metrics = resolveRealDisplayMetrics()
            val width = metrics.width
            val height = metrics.height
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
        prefs: UserPreferences,
        onTick: (Int) -> Unit,
        onStoppedUnexpectedly: () -> Unit
    ): Result<String> {
        if (_isRecording.value) {
            return Result.success(activeVideoFileName ?: "LunBooster_Record.mp4")
        }

        return runCatching {
            val metrics = resolveRealDisplayMetrics()
            val rawW = metrics.width
            val rawH = metrics.height
            val maxEdgeTarget = prefs.recorderResolution.maxLongEdge
            val currentLongEdge = rawW.coerceAtLeast(rawH)
            val scale = if (maxEdgeTarget > 0 && currentLongEdge > maxEdgeTarget) {
                maxEdgeTarget.toFloat() / currentLongEdge.toFloat()
            } else {
                1f
            }
            val requestedW = (((rawW * scale).toInt() / 16) * 16).coerceAtLeast(320)
            val requestedH = (((rawH * scale).toInt() / 16) * 16).coerceAtLeast(320)
            val scaledDpi = (metrics.densityDpi * scale).toInt().coerceIn(120, metrics.densityDpi)
            val targetFps = prefs.recorderFps.fps
            val targetBitrate = prefs.recorderBitrate.bps
            val audioSourcePref = prefs.recorderAudioSource
            val micGainPercent = prefs.recorderMicGainPercent.coerceIn(50, 150)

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
                        scope.launch(Dispatchers.IO) {
                            stopRecording()
                            withContext(Dispatchers.Main) {
                                onStoppedUnexpectedly()
                            }
                        }
                    }
                }
            }, mainHandler)

            val hasAudioPerm = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED

            val wantInternal = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && hasAudioPerm && (
                audioSourcePref == RecorderAudioSource.INTERNAL_AND_MIC ||
                    audioSourcePref == RecorderAudioSource.INTERNAL_ONLY
                )
            val wantMic = hasAudioPerm && (
                audioSourcePref == RecorderAudioSource.INTERNAL_AND_MIC ||
                    audioSourcePref == RecorderAudioSource.MIC_ONLY
                )

            var startedWithHardwareMuxer = false
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                runCatching {
                    val engine = HardwareMediaMuxerEngine(
                        projection = projection,
                        fd = pfd.fileDescriptor,
                        requestedWidth = requestedW,
                        requestedHeight = requestedH,
                        requestedFrameRate = targetFps,
                        requestedVideoBitRate = targetBitrate,
                        captureInternalAudio = wantInternal,
                        captureMicAudio = wantMic,
                        micGainPercent = micGainPercent
                    )
                    val prepared = engine.prepareAndStart()
                    val vd = projection.createVirtualDisplay(
                        "LunBoosterScreenRecorder",
                        prepared.width,
                        prepared.height,
                        scaledDpi,
                        DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                        prepared.surface,
                        null,
                        mainHandler
                    )
                    activeMuxerEngine = engine
                    activeVirtualDisplay = vd
                    activeCaptureWidth = prepared.width
                    activeCaptureHeight = prepared.height
                    activeCaptureScale = scale
                    startedWithHardwareMuxer = true
                }.onFailure {
                    runCatching { activeMuxerEngine?.stopAndRelease() }
                    activeMuxerEngine = null
                }
            }

            if (!startedWithHardwareMuxer) {
                val enableFallbackMic = hasAudioPerm && audioSourcePref != RecorderAudioSource.MUTE &&
                    audioSourcePref != RecorderAudioSource.INTERNAL_ONLY
                val recorder = createAndStartMediaRecorder(
                    fd = pfd.fileDescriptor,
                    videoW = requestedW,
                    videoH = requestedH,
                    videoFps = targetFps.coerceAtMost(60),
                    videoBitrate = targetBitrate,
                    enableMicAudio = enableFallbackMic
                )
                val virtualDisplay = projection.createVirtualDisplay(
                    "LunBoosterScreenRecorder",
                    requestedW,
                    requestedH,
                    scaledDpi,
                    DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                    recorder.surface,
                    null,
                    mainHandler
                )
                recorder.start()
                activeRecorder = recorder
                activeVirtualDisplay = virtualDisplay
                activeCaptureWidth = requestedW
                activeCaptureHeight = requestedH
                activeCaptureScale = scale
            }

            activeProjection = projection
            activeVideoUri = videoUri
            activeVideoPfd = pfd
            activeVideoFileName = fileName

            _recordingElapsedSeconds.value = 0
            _isPaused.value = false
            _isRecording.value = true

            recordingTimerJob?.cancel()
            recordingTimerJob = scope.launch(Dispatchers.Main) {
                while (isActive && _isRecording.value) {
                    delay(1000)
                    if (_isRecording.value && !_isPaused.value) {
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

    private fun createAndStartMediaRecorder(
        fd: FileDescriptor,
        videoW: Int,
        videoH: Int,
        videoFps: Int,
        videoBitrate: Int,
        enableMicAudio: Boolean
    ): MediaRecorder {
        if (enableMicAudio) {
            for (channels in listOf(2, 1)) {
                val withAudio = runCatching {
                    buildMediaRecorder().apply {
                        setAudioSource(MediaRecorder.AudioSource.MIC)
                        setVideoSource(MediaRecorder.VideoSource.SURFACE)
                        setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                        setVideoEncoder(MediaRecorder.VideoEncoder.H264)
                        setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                        setAudioChannels(channels)
                        setAudioSamplingRate(48000)
                        setAudioEncodingBitRate(if (channels == 2) 192_000 else 128_000)
                        setVideoSize(videoW, videoH)
                        setVideoFrameRate(videoFps)
                        setVideoEncodingBitRate(videoBitrate)
                        setOutputFile(fd)
                        prepare()
                    }
                }.getOrNull()
                if (withAudio != null) return withAudio
            }
        }

        return buildMediaRecorder().apply {
            setVideoSource(MediaRecorder.VideoSource.SURFACE)
            setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            setVideoEncoder(MediaRecorder.VideoEncoder.H264)
            setVideoSize(videoW, videoH)
            setVideoFrameRate(videoFps)
            setVideoEncodingBitRate(videoBitrate)
            setOutputFile(fd)
            prepare()
        }
    }

    private fun buildMediaRecorder(): MediaRecorder =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            MediaRecorder(context)
        } else {
            @Suppress("DEPRECATION")
            MediaRecorder()
        }

    fun togglePauseRecording(): Boolean {
        if (!_isRecording.value) return false
        val nextPaused = !_isPaused.value
        val muxer = activeMuxerEngine
        val recorder = activeRecorder
        val applied = when {
            muxer != null -> {
                muxer.setPaused(nextPaused)
                true
            }
            recorder != null -> {
                runCatching {
                    if (nextPaused) recorder.pause() else recorder.resume()
                    true
                }.getOrDefault(false)
            }
            else -> false
        }
        if (applied) {
            _isPaused.value = nextPaused
        }
        return _isPaused.value
    }

    fun handleOrientationChange() {
        if (!_isRecording.value) return
        val vd = activeVirtualDisplay ?: return
        if (activeCaptureWidth <= 0 || activeCaptureHeight <= 0) return
        val metrics = resolveRealDisplayMetrics()
        val updatedDpi = (metrics.densityDpi * activeCaptureScale)
            .toInt()
            .coerceIn(120, metrics.densityDpi)
        runCatching {
            vd.resize(activeCaptureWidth, activeCaptureHeight, updatedDpi)
        }
    }

    suspend fun stopRecordingAsync(): String? = withContext(Dispatchers.IO) {
        stopRecording()
    }

    fun stopRecording(): String? = synchronized(stopLock) {
        if (!_isRecording.value && activeRecorder == null && activeMuxerEngine == null) return null
        _isRecording.value = false
        _isPaused.value = false
        recordingTimerJob?.cancel()
        recordingTimerJob = null

        val savedFileName = activeVideoFileName
        val uri = activeVideoUri

        runCatching { activeVirtualDisplay?.release() }
        activeVirtualDisplay = null

        runCatching { activeMuxerEngine?.stopAndRelease() }
        activeMuxerEngine = null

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
        _isPaused.value = false
        recordingTimerJob?.cancel()
        recordingTimerJob = null

        runCatching { activeVirtualDisplay?.release() }
        activeVirtualDisplay = null

        runCatching { activeMuxerEngine?.stopAndRelease() }
        activeMuxerEngine = null

        runCatching { activeRecorder?.reset() }
        runCatching { activeRecorder?.release() }
        activeRecorder = null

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
        activeCaptureWidth = 0
        activeCaptureHeight = 0
    }
}

private data class PreparedVideoSurface(
    val surface: Surface,
    val width: Int,
    val height: Int
)

private class HardwareMediaMuxerEngine(
    private val projection: MediaProjection,
    private val fd: FileDescriptor,
    private val requestedWidth: Int,
    private val requestedHeight: Int,
    private val requestedFrameRate: Int,
    private val requestedVideoBitRate: Int,
    private val captureInternalAudio: Boolean,
    private val captureMicAudio: Boolean,
    private val micGainPercent: Int
) {
    private val sampleRate = 48000
    private val channelCount = 2
    private val audioBitRate = 192_000

    private val running = AtomicBoolean(false)
    private val paused = AtomicBoolean(false)
    private val awaitingKeyFrameAfterPause = AtomicBoolean(false)
    private val muxerLock = Any()

    private var videoCodec: MediaCodec? = null
    private var audioCodec: MediaCodec? = null
    private var inputSurface: Surface? = null
    private var internalAudioRecord: AudioRecord? = null
    private var micAudioRecord: AudioRecord? = null
    private var micIsMono: Boolean = false
    private var muxer: MediaMuxer? = null

    private var audioCaptureThread: Thread? = null
    private var micCaptureThread: Thread? = null
    private var videoDrainThread: Thread? = null
    private var audioDrainThread: Thread? = null

    @Volatile
    private var muxerStarted = false
    private var videoTrackIndex = -1
    private var audioTrackIndex = -1
    private var expectAudioTrack = false

    fun setPaused(isPaused: Boolean) {
        val prev = paused.getAndSet(isPaused)
        if (prev && !isPaused) {
            awaitingKeyFrameAfterPause.set(true)
            runCatching {
                val params = Bundle().apply {
                    putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME, 0)
                }
                videoCodec?.setParameters(params)
            }
        }
    }

    private fun selectBestHardwareAvcEncoder(): Pair<MediaCodec, MediaCodecInfo.CodecCapabilities?> {
        val codecList = MediaCodecList(MediaCodecList.REGULAR_CODECS)
        val candidates = codecList.codecInfos.filter { info ->
            info.isEncoder && info.supportedTypes.any { it.equals(MediaFormat.MIMETYPE_VIDEO_AVC, ignoreCase = true) }
        }
        val hardwarePreferred = candidates.firstOrNull { info ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                info.isHardwareAccelerated && !info.isSoftwareOnly
            } else {
                val lower = info.name.lowercase(Locale.US)
                !lower.startsWith("omx.google.") && !lower.startsWith("c2.android.")
            }
        } ?: candidates.firstOrNull()

        if (hardwarePreferred != null) {
            val caps = runCatching {
                hardwarePreferred.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_AVC)
            }.getOrNull()
            val codec = runCatching { MediaCodec.createByCodecName(hardwarePreferred.name) }.getOrNull()
            if (codec != null) return codec to caps
        }

        val fallback = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        val caps = runCatching {
            fallback.codecInfo.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_AVC)
        }.getOrNull()
        return fallback to caps
    }

    private fun resolveAlignedSize(
        width: Int,
        height: Int,
        caps: MediaCodecInfo.CodecCapabilities?
    ): Pair<Int, Int> {
        val videoCaps = caps?.videoCapabilities ?: return width to height
        val wAlign = videoCaps.widthAlignment.coerceAtLeast(2)
        val hAlign = videoCaps.heightAlignment.coerceAtLeast(2)
        val supportedW = videoCaps.supportedWidths
        val supportedH = videoCaps.supportedHeights

        var targetW = ((width / wAlign) * wAlign).coerceIn(supportedW.lower, supportedW.upper)
        var targetH = ((height / hAlign) * hAlign).coerceIn(supportedH.lower, supportedH.upper)

        if (!videoCaps.isSizeSupported(targetW, targetH)) {
            val scaleW = supportedW.upper.toFloat() / targetW.toFloat()
            val scaleH = supportedH.upper.toFloat() / targetH.toFloat()
            val factor = minOf(scaleW, scaleH, 1f)
            targetW = (((targetW * factor).toInt() / wAlign) * wAlign).coerceIn(supportedW.lower, supportedW.upper)
            targetH = (((targetH * factor).toInt() / hAlign) * hAlign).coerceIn(supportedH.lower, supportedH.upper)
        }
        return targetW to targetH
    }

    private fun resolveSafeFps(
        width: Int,
        height: Int,
        fps: Int,
        caps: MediaCodecInfo.CodecCapabilities?
    ): Int {
        val videoCaps = caps?.videoCapabilities ?: return fps.coerceIn(30, 120)
        val supportedRange = runCatching {
            videoCaps.getSupportedFrameRatesFor(width, height)
        }.getOrNull() ?: return fps.coerceIn(30, 120)
        val upper = supportedRange.upper.toInt().coerceAtLeast(30)
        return fps.coerceIn(30, upper)
    }

    private fun resolveSafeBitrate(
        bitrate: Int,
        caps: MediaCodecInfo.CodecCapabilities?
    ): Int {
        val range = caps?.videoCapabilities?.bitrateRange ?: return bitrate
        return bitrate.coerceIn(range.lower, range.upper)
    }

    private fun pickHighestAvcLevel(
        caps: MediaCodecInfo.CodecCapabilities?,
        profile: Int
    ): Int? {
        val levels = caps?.profileLevels?.filter { it.profile == profile } ?: return null
        return levels.maxByOrNull { it.level }?.level
    }

    private fun configureVideoEncoder(
        codec: MediaCodec,
        caps: MediaCodecInfo.CodecCapabilities?,
        width: Int,
        height: Int,
        fps: Int,
        bitrate: Int
    ): MediaCodec {
        val repeatUs = (1_000_000L / fps.coerceAtLeast(1)).coerceIn(8_000L, 33_333L)
        val encoderCaps = caps?.encoderCapabilities

        val highLevel = pickHighestAvcLevel(caps, MediaCodecInfo.CodecProfileLevel.AVCProfileHigh)
        val tier1Format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
            setInteger(MediaFormat.KEY_FRAME_RATE, fps)
            setFloat(MediaFormat.KEY_CAPTURE_RATE, fps.toFloat())
            setFloat(MediaFormat.KEY_OPERATING_RATE, fps.toFloat())
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            setInteger(MediaFormat.KEY_PRIORITY, 0)
            setLong(MediaFormat.KEY_REPEAT_PREVIOUS_FRAME_AFTER, repeatUs)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                setFloat(MediaFormat.KEY_MAX_FPS_TO_ENCODER, fps.toFloat())
                setInteger(MediaFormat.KEY_MAX_B_FRAMES, 0)
            }
            if (encoderCaps != null) {
                when {
                    encoderCaps.isBitrateModeSupported(MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CBR) ->
                        setInteger(MediaFormat.KEY_BITRATE_MODE, MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CBR)
                    encoderCaps.isBitrateModeSupported(MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR) ->
                        setInteger(MediaFormat.KEY_BITRATE_MODE, MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR)
                }
            }
            if (highLevel != null) {
                setInteger(MediaFormat.KEY_PROFILE, MediaCodecInfo.CodecProfileLevel.AVCProfileHigh)
                setInteger(MediaFormat.KEY_LEVEL, highLevel)
            }
        }

        if (runCatching { codec.configure(tier1Format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE) }.isSuccess) {
            return codec
        }

        runCatching { codec.reset() }
        val tier2Format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
            setInteger(MediaFormat.KEY_FRAME_RATE, fps)
            setFloat(MediaFormat.KEY_OPERATING_RATE, fps.toFloat())
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            setInteger(MediaFormat.KEY_PRIORITY, 0)
            setLong(MediaFormat.KEY_REPEAT_PREVIOUS_FRAME_AFTER, repeatUs)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                setFloat(MediaFormat.KEY_MAX_FPS_TO_ENCODER, fps.toFloat())
            }
        }

        if (runCatching { codec.configure(tier2Format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE) }.isSuccess) {
            return codec
        }

        runCatching { codec.reset() }
        val tier3Format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
            setInteger(MediaFormat.KEY_FRAME_RATE, fps)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            setInteger(MediaFormat.KEY_PRIORITY, 0)
        }
        codec.configure(tier3Format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        return codec
    }

    @SuppressLint("MissingPermission")
    fun prepareAndStart(): PreparedVideoSurface {
        val (vCodec, vCaps) = selectBestHardwareAvcEncoder()
        val (safeW, safeH) = resolveAlignedSize(requestedWidth, requestedHeight, vCaps)
        val safeFps = resolveSafeFps(safeW, safeH, requestedFrameRate, vCaps)
        val safeBitrate = resolveSafeBitrate(requestedVideoBitRate, vCaps)

        configureVideoEncoder(vCodec, vCaps, safeW, safeH, safeFps, safeBitrate)
        val surface = vCodec.createInputSurface()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    surface.setFrameRate(
                        safeFps.toFloat(),
                        Surface.FRAME_RATE_COMPATIBILITY_FIXED_SOURCE,
                        Surface.CHANGE_FRAME_RATE_ONLY_IF_SEAMLESS
                    )
                } else {
                    surface.setFrameRate(
                        safeFps.toFloat(),
                        Surface.FRAME_RATE_COMPATIBILITY_FIXED_SOURCE
                    )
                }
            }
        }
        vCodec.start()

        var internalRec: AudioRecord? = null
        var micRec: AudioRecord? = null
        var aCodec: MediaCodec? = null

        if (captureInternalAudio || captureMicAudio) {
            val minBuf = AudioRecord.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_IN_STEREO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(4096)
            val bufferSize = minBuf * 2

            val audioFormat = AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(sampleRate)
                .setChannelMask(AudioFormat.CHANNEL_IN_STEREO)
                .build()

            if (captureInternalAudio && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val playbackConfig = AudioPlaybackCaptureConfiguration.Builder(projection)
                    .addMatchingUsage(AudioAttributes.USAGE_GAME)
                    .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                    .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
                    .build()
                internalRec = runCatching {
                    AudioRecord.Builder()
                        .setAudioFormat(audioFormat)
                        .setBufferSizeInBytes(bufferSize)
                        .setAudioPlaybackCaptureConfig(playbackConfig)
                        .build()
                        .takeIf { it.state == AudioRecord.STATE_INITIALIZED }
                }.getOrNull()
            }

            if (captureMicAudio) {
                micIsMono = false
                micRec = runCatching {
                    AudioRecord(
                        MediaRecorder.AudioSource.MIC,
                        sampleRate,
                        AudioFormat.CHANNEL_IN_STEREO,
                        AudioFormat.ENCODING_PCM_16BIT,
                        bufferSize
                    ).takeIf { it.state == AudioRecord.STATE_INITIALIZED }
                }.getOrNull()

                if (micRec == null) {
                    val monoMinBuf = AudioRecord.getMinBufferSize(
                        sampleRate,
                        AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_16BIT
                    ).coerceAtLeast(2048)
                    micRec = runCatching {
                        AudioRecord(
                            MediaRecorder.AudioSource.MIC,
                            sampleRate,
                            AudioFormat.CHANNEL_IN_MONO,
                            AudioFormat.ENCODING_PCM_16BIT,
                            monoMinBuf * 2
                        ).takeIf { it.state == AudioRecord.STATE_INITIALIZED }
                    }.getOrNull()
                    if (micRec != null) {
                        micIsMono = true
                    }
                }
            }

            if (internalRec != null || micRec != null) {
                val aFormat = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sampleRate, channelCount).apply {
                    setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                    setInteger(MediaFormat.KEY_BIT_RATE, audioBitRate)
                    setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
                }
                aCodec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC).apply {
                    configure(aFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                    start()
                }
            }
        }

        val mediaMuxer = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            MediaMuxer(fd, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        } else {
            error("MediaMuxer FileDescriptor requires API 26+")
        }

        expectAudioTrack = aCodec != null
        videoCodec = vCodec
        audioCodec = aCodec
        inputSurface = surface
        internalAudioRecord = internalRec
        micAudioRecord = micRec
        muxer = mediaMuxer

        runCatching { internalRec?.startRecording() }
        runCatching { micRec?.startRecording() }
        running.set(true)

        if (aCodec != null) {
            startAudioCaptureThread(aCodec, internalRec, micRec)
            startAudioDrainThread(aCodec, mediaMuxer)
        }
        startVideoDrainThread(vCodec, mediaMuxer)

        return PreparedVideoSurface(surface = surface, width = safeW, height = safeH)
    }

    private fun readMicStereoChunk(
        micRec: AudioRecord,
        framesPerRead: Int,
        monoScratch: ShortArray,
        stereoOut: ShortArray
    ): Int {
        return if (micIsMono) {
            val readMono = micRec.read(monoScratch, 0, framesPerRead, AudioRecord.READ_BLOCKING)
            if (readMono <= 0) return readMono
            var dst = 0
            for (i in 0 until readMono) {
                val sample = monoScratch[i]
                stereoOut[dst++] = sample
                stereoOut[dst++] = sample
            }
            readMono * 2
        } else {
            micRec.read(stereoOut, 0, framesPerRead * channelCount, AudioRecord.READ_BLOCKING)
        }
    }

    private fun startAudioCaptureThread(
        aCodec: MediaCodec,
        internalRec: AudioRecord?,
        micRec: AudioRecord?
    ) {
        val framesPerRead = 1024
        val samplesPerRead = framesPerRead * channelCount
        val dualAudioMicQueue: ArrayBlockingQueue<ShortArray>? =
            if (internalRec != null && micRec != null) ArrayBlockingQueue(8) else null

        if (dualAudioMicQueue != null && micRec != null) {
            micCaptureThread = Thread({
                runCatching { Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO) }
                val monoScratch = ShortArray(framesPerRead)
                val stereoScratch = ShortArray(samplesPerRead)
                while (running.get()) {
                    val readCount = readMicStereoChunk(micRec, framesPerRead, monoScratch, stereoScratch)
                    if (readCount <= 0) continue
                    if (paused.get()) {
                        dualAudioMicQueue.clear()
                        continue
                    }
                    val chunk = stereoScratch.copyOf(readCount)
                    if (!dualAudioMicQueue.offer(chunk)) {
                        dualAudioMicQueue.poll()
                        dualAudioMicQueue.offer(chunk)
                    }
                }
            }, "LunMicCaptureThread").apply { start() }
        }

        audioCaptureThread = Thread({
            runCatching { Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO) }
            val internalShorts = ShortArray(samplesPerRead)
            val micMonoScratch = ShortArray(framesPerRead)
            val micShorts = ShortArray(samplesPerRead)
            val mixedBytes = ByteArray(samplesPerRead * 2)
            var totalFramesCaptured = 0L

            while (running.get()) {
                val intRead = if (internalRec != null) {
                    internalRec.read(internalShorts, 0, samplesPerRead, AudioRecord.READ_BLOCKING)
                } else {
                    0
                }

                val micChunk: ShortArray?
                val micRead: Int
                if (dualAudioMicQueue != null) {
                    micChunk = dualAudioMicQueue.poll()
                    micRead = micChunk?.size ?: 0
                } else if (micRec != null) {
                    micChunk = micShorts
                    micRead = readMicStereoChunk(micRec, framesPerRead, micMonoScratch, micShorts)
                } else {
                    micChunk = null
                    micRead = 0
                }

                if (paused.get()) {
                    continue
                }

                val count = maxOf(intRead.coerceAtLeast(0), micRead.coerceAtLeast(0))
                if (count <= 0) {
                    continue
                }

                var byteIdx = 0
                for (i in 0 until count) {
                    val sInt = if (i < intRead) internalShorts[i].toInt() else 0
                    val sMic = if (micChunk != null && i < micRead) {
                        (micChunk[i].toInt() * micGainPercent) / 100
                    } else {
                        0
                    }
                    val mixed = (sInt + sMic).coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                    mixedBytes[byteIdx++] = (mixed and 0xFF).toByte()
                    mixedBytes[byteIdx++] = ((mixed shr 8) and 0xFF).toByte()
                }

                val totalBytes = count * 2
                val ptsUs = (totalFramesCaptured * 1_000_000L) / sampleRate
                totalFramesCaptured += (count / channelCount).coerceAtLeast(1)

                runCatching {
                    val inIndex = aCodec.dequeueInputBuffer(10_000L)
                    if (inIndex >= 0) {
                        val inBuf: ByteBuffer? = aCodec.getInputBuffer(inIndex)
                        if (inBuf != null) {
                            inBuf.clear()
                            val toWrite = minOf(totalBytes, inBuf.remaining())
                            inBuf.put(mixedBytes, 0, toWrite)
                            aCodec.queueInputBuffer(inIndex, 0, toWrite, ptsUs, 0)
                        }
                    }
                }
            }

            runCatching {
                val inIndex = aCodec.dequeueInputBuffer(10_000L)
                if (inIndex >= 0) {
                    val ptsUs = (totalFramesCaptured * 1_000_000L) / sampleRate
                    aCodec.queueInputBuffer(inIndex, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                }
            }
        }, "LunAudioCaptureThread").apply { start() }
    }

    private fun startVideoDrainThread(vCodec: MediaCodec, mediaMuxer: MediaMuxer) {
        videoDrainThread = Thread({
            runCatching { Process.setThreadPriority(Process.THREAD_PRIORITY_DISPLAY) }
            val vInfo = MediaCodec.BufferInfo()
            var baseVideoPtsUs = -1L
            var lastVideoPtsUs = -1L
            var pauseStartRawPtsUs = -1L
            var totalPausedPtsUs = 0L
            var sawEos = false

            while (!sawEos) {
                val outIdx = runCatching { vCodec.dequeueOutputBuffer(vInfo, 10_000L) }.getOrElse { break }
                when {
                    outIdx == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                        if (!running.get()) break
                    }
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        synchronized(muxerLock) {
                            if (!muxerStarted && videoTrackIndex < 0) {
                                videoTrackIndex = mediaMuxer.addTrack(vCodec.outputFormat)
                                maybeStartMuxerLocked(mediaMuxer)
                            }
                        }
                    }
                    outIdx >= 0 -> {
                        val encodedData = runCatching { vCodec.getOutputBuffer(outIdx) }.getOrNull()
                        val isConfig = (vInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
                        val isEos = (vInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                        val isKeyFrame = (vInfo.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME) != 0

                        if (encodedData != null && !isConfig && vInfo.size > 0 && muxerStarted) {
                            val rawPts = vInfo.presentationTimeUs
                            if (paused.get()) {
                                if (pauseStartRawPtsUs < 0L) {
                                    pauseStartRawPtsUs = rawPts
                                }
                            } else {
                                var shouldWrite = true
                                if (awaitingKeyFrameAfterPause.get()) {
                                    if (isKeyFrame) {
                                        awaitingKeyFrameAfterPause.set(false)
                                    } else {
                                        shouldWrite = false
                                    }
                                }
                                if (shouldWrite) {
                                    if (pauseStartRawPtsUs >= 0L) {
                                        val delta = (rawPts - pauseStartRawPtsUs).coerceAtLeast(0L)
                                        totalPausedPtsUs += delta
                                        pauseStartRawPtsUs = -1L
                                    }
                                    if (baseVideoPtsUs < 0L) {
                                        baseVideoPtsUs = rawPts
                                    }
                                    val normalizedPts = (rawPts - baseVideoPtsUs - totalPausedPtsUs)
                                        .coerceAtLeast(if (lastVideoPtsUs < 0L) 0L else lastVideoPtsUs + 1L)
                                    vInfo.presentationTimeUs = normalizedPts
                                    lastVideoPtsUs = normalizedPts
                                    encodedData.position(vInfo.offset)
                                    encodedData.limit(vInfo.offset + vInfo.size)
                                    synchronized(muxerLock) {
                                        if (muxerStarted && videoTrackIndex >= 0) {
                                            runCatching { mediaMuxer.writeSampleData(videoTrackIndex, encodedData, vInfo) }
                                        }
                                    }
                                }
                            }
                        }

                        runCatching { vCodec.releaseOutputBuffer(outIdx, false) }
                        if (isEos) {
                            sawEos = true
                        }
                    }
                }
            }
        }, "LunVideoDrainThread").apply { start() }
    }

    private fun startAudioDrainThread(aCodec: MediaCodec, mediaMuxer: MediaMuxer) {
        audioDrainThread = Thread({
            runCatching { Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO) }
            val aInfo = MediaCodec.BufferInfo()
            var baseAudioPtsUs = -1L
            var lastAudioPtsUs = -1L
            var sawEos = false

            while (!sawEos) {
                val outIdx = runCatching { aCodec.dequeueOutputBuffer(aInfo, 10_000L) }.getOrElse { break }
                when {
                    outIdx == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                        if (!running.get()) break
                    }
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        synchronized(muxerLock) {
                            if (!muxerStarted && audioTrackIndex < 0) {
                                audioTrackIndex = mediaMuxer.addTrack(aCodec.outputFormat)
                                maybeStartMuxerLocked(mediaMuxer)
                            }
                        }
                    }
                    outIdx >= 0 -> {
                        val encodedData = runCatching { aCodec.getOutputBuffer(outIdx) }.getOrNull()
                        val isConfig = (aInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
                        val isEos = (aInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0

                        if (encodedData != null && !isConfig && aInfo.size > 0 && muxerStarted) {
                            val rawPts = aInfo.presentationTimeUs
                            if (baseAudioPtsUs < 0L) {
                                baseAudioPtsUs = rawPts
                            }
                            val pts = (rawPts - baseAudioPtsUs)
                                .coerceAtLeast(if (lastAudioPtsUs < 0L) 0L else lastAudioPtsUs + 1L)
                            aInfo.presentationTimeUs = pts
                            lastAudioPtsUs = pts
                            encodedData.position(aInfo.offset)
                            encodedData.limit(aInfo.offset + aInfo.size)
                            synchronized(muxerLock) {
                                if (muxerStarted && audioTrackIndex >= 0) {
                                    runCatching { mediaMuxer.writeSampleData(audioTrackIndex, encodedData, aInfo) }
                                }
                            }
                        }

                        runCatching { aCodec.releaseOutputBuffer(outIdx, false) }
                        if (isEos) {
                            sawEos = true
                        }
                    }
                }
            }
        }, "LunAudioDrainThread").apply { start() }
    }

    private fun maybeStartMuxerLocked(mediaMuxer: MediaMuxer) {
        if (muxerStarted) return
        val ready = if (expectAudioTrack) {
            videoTrackIndex >= 0 && audioTrackIndex >= 0
        } else {
            videoTrackIndex >= 0
        }
        if (ready) {
            mediaMuxer.start()
            muxerStarted = true
        }
    }

    fun stopAndRelease() {
        if (!running.getAndSet(false)) return
        paused.set(false)

        runCatching { videoCodec?.signalEndOfInputStream() }

        runCatching { micCaptureThread?.join(500) }
        micCaptureThread = null

        runCatching { audioCaptureThread?.join(500) }
        audioCaptureThread = null

        runCatching { videoDrainThread?.join(700) }
        videoDrainThread = null

        runCatching { audioDrainThread?.join(500) }
        audioDrainThread = null

        runCatching { internalAudioRecord?.stop() }
        runCatching { internalAudioRecord?.release() }
        internalAudioRecord = null

        runCatching { micAudioRecord?.stop() }
        runCatching { micAudioRecord?.release() }
        micAudioRecord = null

        runCatching { videoCodec?.stop() }
        runCatching { videoCodec?.release() }
        videoCodec = null

        runCatching { audioCodec?.stop() }
        runCatching { audioCodec?.release() }
        audioCodec = null

        runCatching { inputSurface?.release() }
        inputSurface = null

        synchronized(muxerLock) {
            if (muxerStarted) {
                runCatching { muxer?.stop() }
                muxerStarted = false
            }
            runCatching { muxer?.release() }
            muxer = null
        }
    }
}
