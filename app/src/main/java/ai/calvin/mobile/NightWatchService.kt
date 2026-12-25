package ai.calvin.mobile

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import java.io.File
import java.nio.ByteBuffer
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs

/**
 * User-started, visible Night Watch service.
 * Offline motion-triggered event clips are stored in Movies/CALVIN-Night-Watch.
 * This detector identifies motion only; it does not claim to classify people or animals.
 */
class NightWatchService : Service() {
    private var cameraProvider: ProcessCameraProvider? = null
    private var recording: Recording? = null
    private var videoCapture: VideoCapture<Recorder>? = null
    private var lastMotionAt = 0L
    private var previousSample: ByteArray? = null
    private var recordingStartedAt = 0L
    private val busy = AtomicBoolean(false)
    private lateinit var cameraExecutor: ExecutorService
    private val channelId = "calvin_night_watch"

    override fun onCreate() {
        super.onCreate()
        cameraExecutor = Executors.newSingleThreadExecutor()
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopWatch()
            return START_NOT_STICKY
        }
        startForeground(NOTIFICATION_ID, notification("Night Watch is active. Motion events are saved on this device."))
        startCamera()
        return START_STICKY
    }

    private fun startCamera() {
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            try {
                val provider = future.get()
                cameraProvider = provider
                val recorder = Recorder.Builder()
                    .setQualitySelector(QualitySelector.from(Quality.SD))
                    .build()
                val capture = VideoCapture.withOutput(recorder)
                videoCapture = capture
                val analysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                analysis.setAnalyzer(cameraExecutor) { frame ->
                    try { analyse(frame) } finally { frame.close() }
                }
                provider.unbindAll()
                provider.bindToLifecycle(
                    ServiceCameraLifecycleOwner(this),
                    CameraSelector.DEFAULT_BACK_CAMERA,
                    capture,
                    analysis
                )
            } catch (e: Exception) {
                updateNotification("Camera unavailable: ${e.message ?: "check camera permission"}")
                stopSelf()
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun analyse(frame: ImageProxy) {
        val plane = frame.planes.firstOrNull() ?: return
        val buffer = plane.buffer
        val sample = sampleLuma(buffer, frame.width, frame.height, plane.rowStride, plane.pixelStride)
        val old = previousSample
        previousSample = sample
        if (old == null || old.size != sample.size) return
        var changed = 0
        var total = 0
        for (i in sample.indices step 3) {
            total += abs((sample[i].toInt() and 255) - (old[i].toInt() and 255))
            if (abs((sample[i].toInt() and 255) - (old[i].toInt() and 255)) > 24) changed++
        }
        val motion = changed > sample.size / 3 / 16 && total / (sample.size / 3) > 7
        val now = System.currentTimeMillis()
        if (motion) {
            lastMotionAt = now
            if (recording == null && busy.compareAndSet(false, true)) {
                startEventClip()
            }
        } else if (recording != null && now - lastMotionAt > QUIET_STOP_MS) {
            stopEventClip()
        }
        if (recording != null && now - recordingStartedAt > MAX_CLIP_MS) {
            stopEventClip()
        }
    }

    private fun sampleLuma(buffer: ByteBuffer, width: Int, height: Int, rowStride: Int, pixelStride: Int): ByteArray {
        val out = ByteArray(32 * 18)
        val base = buffer.position()
        var n = 0
        for (y in 0 until 18) {
            for (x in 0 until 32) {
                val px = (x * width / 32).coerceAtMost(width - 1)
                val py = (y * height / 18).coerceAtMost(height - 1)
                val index = base + py * rowStride + px * pixelStride
                out[n++] = if (index < buffer.limit()) buffer.get(index) else 0
            }
        }
        return out
    }

    private fun startEventClip() {
        val capture = videoCapture ?: run { busy.set(false); return }
        try {
            val dir = File(getExternalFilesDir(null), "NightWatch").apply { mkdirs() }
            val file = File(dir, "event_${System.currentTimeMillis()}.mp4")
            val options = FileOutputOptions.Builder(file).build()
            recordingStartedAt = System.currentTimeMillis()
            recording = capture.output.prepareRecording(this, options)
                .start(ContextCompat.getMainExecutor(this)) { event ->
                    if (event is VideoRecordEvent.Finalize) {
                        recording = null
                        busy.set(false)
                        updateNotification(if (event.hasError()) "A motion clip could not be saved." else "Saved motion event: ${file.name}")
                    }
                }
            updateNotification("Recording a motion event locally.")
        } catch (_: Exception) {
            recording = null
            busy.set(false)
        }
    }

    private fun stopEventClip() {
        recording?.stop()
        recording = null
        recordingStartedAt = 0L
        busy.set(false)
        updateNotification("Monitoring for motion. Saved clips stay on this device.")
    }

    private fun stopWatch() {
        recording?.stop()
        recording = null
        cameraProvider?.unbindAll()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel(channelId, "CALVIN Night Watch", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun notification(message: String): Notification =
        NotificationCompat.Builder(this, channelId)
            .setSmallIcon(android.R.drawable.ic_menu_camera)
            .setContentTitle("CALVIN Night Watch")
            .setContentText(message)
            .setOngoing(true)
            .build()

    private fun updateNotification(message: String) {
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification(message))
    }

    override fun onDestroy() {
        cameraProvider?.unbindAll()
        cameraExecutor.shutdown()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_STOP = "ai.calvin.mobile.NIGHT_WATCH_STOP"
        const val NOTIFICATION_ID = 7821
        const val QUIET_STOP_MS = 5000L
        const val MAX_CLIP_MS = 60000L
    }
}

private class ServiceCameraLifecycleOwner(service: Service) : LifecycleOwner {
    private val registry = LifecycleRegistry(this)
    override val lifecycle: Lifecycle get() = registry
    init {
        registry.currentState = Lifecycle.State.CREATED
        registry.currentState = Lifecycle.State.STARTED
        registry.currentState = Lifecycle.State.RESUMED
    }
}
