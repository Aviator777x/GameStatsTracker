package com.gamestatstracker.app

import android.app.*
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.*
import android.view.*
import android.widget.TextView
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions

class TrackerService : Service() {
    private lateinit var windowManager: WindowManager
    private lateinit var overlayText: TextView
    private var mediaProjection: MediaProjection? = null
    private var imageReader: ImageReader? = null
    private val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

    private var currentFps = 0
    private var frameCount = 0
    private var lastTime = System.nanoTime()
    private var lastEvent = "Ready"
    private var detectedSubGame = ""

    private val handler = Handler(Looper.getMainLooper())

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        startForegroundNotification()
        setupTopRightOverlay()
        startFpsCounter()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val resultCode = intent?.getIntExtra("RESULT_CODE", Activity.RESULT_CANCELED) ?: return START_NOT_STICKY
        val data = intent.getParcelableExtra<Intent>("DATA") ?: return START_NOT_STICKY
        val pm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        mediaProjection = pm.getMediaProjection(resultCode, data)
        startScreenScanner()
        return START_STICKY
    }

    


private fun startForegroundNotification() {
        val channelId = "tracker_channel"
        val channel = NotificationChannel(channelId, "FPS & Stats Tracker", NotificationManager.IMPORTANCE_LOW)
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        val notification = Notification.Builder(this, channelId)
            .setContentTitle("Game Stats Tracker Active")
            .setContentText("Tracking FPS and screen events")
            .setSmallIcon(android.R.drawable.ic_media_play)
            .build()
        startForeground(1, notification)
    }

    private fun setupTopRightOverlay() {
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        overlayText = TextView(this).apply {
            setBackgroundColor(Color.argb(180, 0, 0, 0))
            setTextColor(Color.GREEN)
            textSize = 13f
            setPadding(18, 10, 18, 10)
            text = "120 FPS | Ready"
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = 20
            y = 40
        }
        windowManager.addView(overlayText, params)
    }

    private fun startFpsCounter() {
        Choreographer.getInstance().postFrameCallback(object : Choreographer.FrameCallback {
            override fun doFrame(frameTimeNanos: Long) {
                frameCount++
                val elapsed = frameTimeNanos - lastTime
                if (elapsed >= 1_000_000_000L) {
                    currentFps = frameCount
                    frameCount = 0
                    lastTime = frameTimeNanos
                    overlayText.text = "$currentFps FPS | $lastEvent"
                    if (currentFps <= 15) {
                        CsvManager.logEvent(this@TrackerService, getCurrentGameName(), currentFps, "FPS Drop ($currentFps)")
                    }
                }
                Choreographer.getInstance().postFrameCallback(this)
            }
        })
    }

    private fun getCurrentGameName(): String {
        val usm = getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val time = System.currentTimeMillis()
        val stats = usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, time - 10000, time)
        val topPkg = stats?.maxByOrNull { it.lastTimeUsed }?.packageName ?: ""
        return when {
            topPkg.contains("roblox") -> if (detectedSubGame.isNotEmpty()) "Roblox: $detectedSubGame" else "Roblox"
            topPkg.contains("fortnite") -> "Fortnite"
            else -> "Game"
        }
    }

    private fun startScreenScanner() {
        val metrics = resources.displayMetrics
        val width = 720
        val height = (metrics.heightPixels * (720f / metrics.widthPixels)).toInt()
        imageReader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2)
        mediaProjection?.createVirtualDisplay(
            "ScreenScanner", width, height, metrics.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, imageReader?.surface, null, null
        )

        handler.postDelayed(object : Runnable {
            override fun run() {
                scanLatestFrame()
                handler.postDelayed(this, 1500L)
            }
        }, 1500L)
    }

    private fun scanLatestFrame() {
        val image = imageReader?.acquireLatestImage() ?: return
        val plane = image.planes[0]
        val buffer = plane.buffer
        val pixelStride = plane.pixelStride
        val rowStride = plane.rowStride
        val rowPadding = rowStride - pixelStride * image.width
        val bitmap = Bitmap.createBitmap(image.width + rowPadding / pixelStride, image.height, Bitmap.Config.ARGB_8888)
        bitmap.copyPixelsFromBuffer(buffer)
        image.close()

        recognizer.process(InputImage.fromBitmap(bitmap, 0))
            .addOnSuccessListener { visionText ->
                for (block in visionText.textBlocks) {
                    val line = block.text.trim()
                    if (line.contains("barrel roll", ignoreCase = true) ||
                        line.contains("victory", ignoreCase = true) ||
                        line.contains("elimination", ignoreCase = true)) {
                        if (line != lastEvent) {
                            lastEvent = line
                            val game = getCurrentGameName()
                            CsvManager.logEvent(this, game, currentFps, line)
                        }
                    } else if (line.contains("project flight", ignoreCase = true) ||
                               line.contains("tesla roadster", ignoreCase = true)) {
                        detectedSubGame = line
                    }
                }
            }
    }

    override fun onDestroy() {
        super.onDestroy()
        windowManager.removeView(overlayText)
        mediaProjection?.stop()
    }
}
