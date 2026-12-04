package com.example.system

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
import android.media.MediaFormat
import android.media.MediaMuxer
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
import android.view.Surface
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import com.example.data.model.RecordedVideoItem
import com.example.data.model.RecorderAudioSource
import com.example.data.model.UserPreferences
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
    private var activeInternalEngine: InternalAudioVideoMuxerEngine? = null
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
        prefs: UserPreferences,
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
            val maxEdgeTarget = prefs.recorderResolution.maxLongEdge
            val currentLongEdge = rawW.coerceAtLeast(rawH)
            val scale = if (maxEdgeTarget > 0 && currentLongEdge > maxEdgeTarget) {
                maxEdgeTarget.toFloat() / currentLongEdge.toFloat()
            } else {
                1f
            }
            val videoW = (((rawW * scale).toInt() / 16) * 16).coerceAtLeast(320)
            val videoH = (((rawH * scale).toInt() / 16) * 16).coerceAtLeast(320)
            val densityDpi = metrics.densityDpi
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
                        stopRecording()
                        onStoppedUnexpectedly()
                    }
                }
            }, mainHandler)

            val hasAudioPerm = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED

            val wantInternal = hasAudioPerm && (
                audioSourcePref == RecorderAudioSource.INTERNAL_AND_MIC ||
                    audioSourcePref == RecorderAudioSource.INTERNAL_ONLY
                )
            val wantMic = hasAudioPerm && (
                audioSourcePref == RecorderAudioSource.INTERNAL_AND_MIC ||
                    audioSourcePref == RecorderAudioSource.MIC_ONLY
                )

            var startedWithInternalMuxer = false
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && (wantInternal || wantMic)) {
                runCatching {
                    val internalEngine = InternalAudioVideoMuxerEngine(
                        projection = projection,
                        fd = pfd.fileDescriptor,
                        width = videoW,
                        height = videoH,
                        frameRate = targetFps,
                        videoBitRate = targetBitrate,
                        captureInternalAudio = wantInternal,
                        captureMicAudio = wantMic,
                        micGainPercent = micGainPercent
                    )
                    val inputSurface = internalEngine.prepareAndStart()
                    val vd = projection.createVirtualDisplay(
                        "LunBoosterScreenRecorder",
                        videoW,
                        videoH,
                        densityDpi,
                        DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                        inputSurface,
                        null,
                        mainHandler
                    )
                    activeInternalEngine = internalEngine
                    activeVirtualDisplay = vd
                    startedWithInternalMuxer = true
                }.onFailure {
                    runCatching { activeInternalEngine?.stopAndRelease() }
                    activeInternalEngine = null
                }
            }

            if (!startedWithInternalMuxer) {
                val enableFallbackMic = hasAudioPerm && audioSourcePref != RecorderAudioSource.MUTE &&
                    audioSourcePref != RecorderAudioSource.INTERNAL_ONLY
                val recorder = createAndStartMediaRecorder(
                    fd = pfd.fileDescriptor,
                    videoW = videoW,
                    videoH = videoH,
                    videoFps = targetFps,
                    videoBitrate = targetBitrate,
                    enableMicAudio = enableFallbackMic
                )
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
                activeRecorder = recorder
                activeVirtualDisplay = virtualDisplay
            }

            activeProjection = projection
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

    private fun createAndStartMediaRecorder(
        fd: FileDescriptor,
        videoW: Int,
        videoH: Int,
        videoFps: Int,
        videoBitrate: Int,
        enableMicAudio: Boolean
    ): MediaRecorder {
        if (enableMicAudio) {
            val withAudio = runCatching {
                buildMediaRecorder().apply {
                    setAudioSource(MediaRecorder.AudioSource.MIC)
                    setVideoSource(MediaRecorder.VideoSource.SURFACE)
                    setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                    setVideoEncoder(MediaRecorder.VideoEncoder.H264)
                    setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                    setAudioChannels(2)
                    setAudioSamplingRate(44100)
                    setAudioEncodingBitRate(128_000)
                    setVideoSize(videoW, videoH)
                    setVideoFrameRate(videoFps)
                    setVideoEncodingBitRate(videoBitrate)
                    setOutputFile(fd)
                    prepare()
                }
            }.getOrNull()
            if (withAudio != null) return withAudio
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

    fun stopRecording(): String? {
        if (!_isRecording.value && activeRecorder == null && activeInternalEngine == null) return null
        _isRecording.value = false
        recordingTimerJob?.cancel()
        recordingTimerJob = null

        val savedFileName = activeVideoFileName
        val uri = activeVideoUri

        runCatching { activeInternalEngine?.stopAndRelease() }
        activeInternalEngine = null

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

        runCatching { activeInternalEngine?.stopAndRelease() }
        activeInternalEngine = null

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

/**
 * Captures Internal Game Audio (via AudioPlaybackCaptureConfiguration on Android 10+),
 * Microphone Audio, or both mixed together with configurable microphone gain, and muxes
 * with H.264 surface video into MP4.
 */
@RequiresApi(Build.VERSION_CODES.Q)
private class InternalAudioVideoMuxerEngine(
    private val projection: MediaProjection,
    private val fd: FileDescriptor,
    private val width: Int,
    private val height: Int,
    private val frameRate: Int,
    private val videoBitRate: Int,
    private val captureInternalAudio: Boolean,
    private val captureMicAudio: Boolean,
    private val micGainPercent: Int
) {
    private val sampleRate = 44100
    private val channelCount = 2
    private val audioBitRate = 128_000

    private val running = AtomicBoolean(false)
    private var videoCodec: MediaCodec? = null
    private var audioCodec: MediaCodec? = null
    private var inputSurface: Surface? = null
    private var internalAudioRecord: AudioRecord? = null
    private var micAudioRecord: AudioRecord? = null
    private var muxer: MediaMuxer? = null

    private var audioCaptureThread: Thread? = null
    private var muxerDrainThread: Thread? = null

    @SuppressLint("MissingPermission")
    fun prepareAndStart(): Surface {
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

        val internalRec = if (captureInternalAudio) {
            val playbackConfig = AudioPlaybackCaptureConfiguration.Builder(projection)
                .addMatchingUsage(AudioAttributes.USAGE_GAME)
                .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
                .build()
            runCatching {
                AudioRecord.Builder()
                    .setAudioFormat(audioFormat)
                    .setBufferSizeInBytes(bufferSize)
                    .setAudioPlaybackCaptureConfig(playbackConfig)
                    .build()
                    .takeIf { it.state == AudioRecord.STATE_INITIALIZED }
            }.getOrNull()
        } else {
            null
        }

        val micRec = if (captureMicAudio) {
            runCatching {
                AudioRecord(
                    MediaRecorder.AudioSource.MIC,
                    sampleRate,
                    AudioFormat.CHANNEL_IN_STEREO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufferSize
                ).takeIf { it.state == AudioRecord.STATE_INITIALIZED }
            }.getOrNull()
        } else {
            null
        }

        if (internalRec == null && micRec == null) {
            error("Selected audio source could not be initialized")
        }

        val vFormat = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, videoBitRate)
            setInteger(MediaFormat.KEY_FRAME_RATE, frameRate)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            setLong(MediaFormat.KEY_REPEAT_PREVIOUS_FRAME_AFTER, 100_000L)
        }
        val vCodec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        vCodec.configure(vFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        val surface = vCodec.createInputSurface()
        vCodec.start()

        val aFormat = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sampleRate, channelCount).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, audioBitRate)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
        }
        val aCodec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        aCodec.configure(aFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        aCodec.start()

        val mediaMuxer = MediaMuxer(fd, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)

        videoCodec = vCodec
        audioCodec = aCodec
        inputSurface = surface
        internalAudioRecord = internalRec
        micAudioRecord = micRec
        muxer = mediaMuxer

        runCatching { internalRec?.startRecording() }
        runCatching { micRec?.startRecording() }
        running.set(true)

        val startNanoTime = System.nanoTime()

        audioCaptureThread = Thread({
            val samplesPerRead = 1024 * channelCount
            val internalShorts = ShortArray(samplesPerRead)
            val micShorts = ShortArray(samplesPerRead)
            val mixedBytes = ByteArray(samplesPerRead * 2)

            while (running.get()) {
                val intRead = internalRec?.read(
                    internalShorts,
                    0,
                    samplesPerRead,
                    if (micRec == null) AudioRecord.READ_BLOCKING else AudioRecord.READ_NON_BLOCKING
                ) ?: 0
                val micRead = if (micRec != null) {
                    val mode = if (internalRec == null) AudioRecord.READ_BLOCKING else AudioRecord.READ_NON_BLOCKING
                    micRec.read(micShorts, 0, samplesPerRead, mode)
                } else {
                    0
                }

                val count = maxOf(intRead.coerceAtLeast(0), micRead.coerceAtLeast(0))
                if (count <= 0) {
                    runCatching { Thread.sleep(8) }
                    continue
                }

                var byteIdx = 0
                for (i in 0 until count) {
                    val sInt = if (i < intRead) internalShorts[i].toInt() else 0
                    val sMic = if (i < micRead) (micShorts[i].toInt() * micGainPercent) / 100 else 0
                    val mixed = (sInt + sMic).coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                    mixedBytes[byteIdx++] = (mixed and 0xFF).toByte()
                    mixedBytes[byteIdx++] = ((mixed shr 8) and 0xFF).toByte()
                }

                val totalBytes = count * 2
                val ptsUs = (System.nanoTime() - startNanoTime) / 1000L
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
        }, "LunAudioCaptureThread").apply { start() }

        muxerDrainThread = Thread({
            val vInfo = MediaCodec.BufferInfo()
            val aInfo = MediaCodec.BufferInfo()
            var videoTrackIndex = -1
            var audioTrackIndex = -1
            var muxerStarted = false
            var lastVideoPtsUs = -1L
            var lastAudioPtsUs = -1L

            while (running.get()) {
                var didWork = false

                runCatching {
                    val outIdx = vCodec.dequeueOutputBuffer(vInfo, 5_000L)
                    when {
                        outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            if (!muxerStarted && videoTrackIndex < 0) {
                                videoTrackIndex = mediaMuxer.addTrack(vCodec.outputFormat)
                                if (videoTrackIndex >= 0 && audioTrackIndex >= 0) {
                                    mediaMuxer.start()
                                    muxerStarted = true
                                }
                            }
                            didWork = true
                        }
                        outIdx >= 0 -> {
                            val encodedData = vCodec.getOutputBuffer(outIdx)
                            if (encodedData != null &&
                                (vInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 &&
                                vInfo.size > 0 &&
                                muxerStarted
                            ) {
                                val pts = ((System.nanoTime() - startNanoTime) / 1000L)
                                    .coerceAtLeast(lastVideoPtsUs + 100L)
                                vInfo.presentationTimeUs = pts
                                lastVideoPtsUs = pts
                                encodedData.position(vInfo.offset)
                                encodedData.limit(vInfo.offset + vInfo.size)
                                mediaMuxer.writeSampleData(videoTrackIndex, encodedData, vInfo)
                            }
                            vCodec.releaseOutputBuffer(outIdx, false)
                            didWork = true
                        }
                    }
                }

                runCatching {
                    val outIdx = aCodec.dequeueOutputBuffer(aInfo, 5_000L)
                    when {
                        outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            if (!muxerStarted && audioTrackIndex < 0) {
                                audioTrackIndex = mediaMuxer.addTrack(aCodec.outputFormat)
                                if (videoTrackIndex >= 0 && audioTrackIndex >= 0) {
                                    mediaMuxer.start()
                                    muxerStarted = true
                                }
                            }
                            didWork = true
                        }
                        outIdx >= 0 -> {
                            val encodedData = aCodec.getOutputBuffer(outIdx)
                            if (encodedData != null &&
                                (aInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 &&
                                aInfo.size > 0 &&
                                muxerStarted
                            ) {
                                val pts = aInfo.presentationTimeUs.coerceAtLeast(lastAudioPtsUs + 100L)
                                aInfo.presentationTimeUs = pts
                                lastAudioPtsUs = pts
                                encodedData.position(aInfo.offset)
                                encodedData.limit(aInfo.offset + aInfo.size)
                                mediaMuxer.writeSampleData(audioTrackIndex, encodedData, aInfo)
                            }
                            aCodec.releaseOutputBuffer(outIdx, false)
                            didWork = true
                        }
                    }
                }

                if (!didWork) {
                    runCatching { Thread.sleep(4) }
                }
            }
        }, "LunMuxerDrainThread").apply { start() }

        return surface
    }

    fun stopAndRelease() {
        if (!running.getAndSet(false)) return

        runCatching { audioCaptureThread?.join(450) }
        audioCaptureThread = null

        runCatching { muxerDrainThread?.join(450) }
        muxerDrainThread = null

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

        runCatching { muxer?.stop() }
        runCatching { muxer?.release() }
        muxer = null
    }
}
