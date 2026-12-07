package br.com.nexusroyale

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.PowerManager
import android.util.DisplayMetrics
import android.view.WindowManager

class CaptureService : Service() {
    companion object {
        const val ACTION_START = "br.com.nexusroyale.START"
        const val EXTRA_RESULT_CODE = "result_code"
        const val EXTRA_RESULT_DATA = "result_data"
        private const val CHANNEL_ID = "nexus_capture"
        private const val NOTIFICATION_ID = 771
    }

    private var projection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var reader: ImageReader? = null
    private var thread: HandlerThread? = null
    private var handler: Handler? = null
    private var overlay: FloatingOverlay? = null
    private lateinit var analyzer: GameAnalyzer
    private lateinit var memory: GameMemory
    private var lastFrameAt = 0L
    private var lastBitmapAt = 0L
    private var screenWidth = 0
    private var screenHeight = 0
    private var density = 1

    override fun onCreate() {
        super.onCreate()
        analyzer = GameAnalyzer(this)
        memory = GameMemory(this)
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action != ACTION_START) return START_NOT_STICKY
        try {
            startAsForeground()
            val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, 0)
            @Suppress("DEPRECATION")
            val data = intent.getParcelableExtra<Intent>(EXTRA_RESULT_DATA)
            if (data == null || resultCode == 0) {
                stopSelf()
                return START_NOT_STICKY
            }
            beginCapture(resultCode, data)
        } catch (e: Exception) {
            android.util.Log.e("NexusRoyale", "Falha ao iniciar captura", e)
            stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun startAsForeground() {
        val notification: Notification = if (Build.VERSION.SDK_INT >= 26) {
            Notification.Builder(this, CHANNEL_ID)
                .setContentTitle("Nexus Royale em execução")
                .setContentText("Analisando a tela e exibindo sugestões. Toques automáticos desativados.")
                .setSmallIcon(android.R.drawable.ic_menu_view)
                .setOngoing(true)
                .build()
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
                .setContentTitle("Nexus Royale em execução")
                .setContentText("Analisando a tela e exibindo sugestões.")
                .setSmallIcon(android.R.drawable.ic_menu_view)
                .setOngoing(true)
                .build()
        }
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIFICATION_ID, notification, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun beginCapture(resultCode: Int, data: Intent) {
        val metrics = DisplayMetrics()
        @Suppress("DEPRECATION")
        val wm = getSystemService(WINDOW_SERVICE) as WindowManager
        @Suppress("DEPRECATION")
        wm.defaultDisplay.getRealMetrics(metrics)
        screenWidth = metrics.widthPixels
        screenHeight = metrics.heightPixels
        density = metrics.densityDpi

        thread = HandlerThread("NexusFrameReader").also { it.start() }
        handler = Handler(thread!!.looper)

        val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        projection = manager.getMediaProjection(resultCode, data)
        projection?.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() {
                stopSelf()
            }
        }, handler)

        reader = ImageReader.newInstance(screenWidth, screenHeight, PixelFormat.RGBA_8888, 2)
        reader?.setOnImageAvailableListener({ imageReader ->
            val now = System.currentTimeMillis()
            val thermalDelay = captureDelay()
            if (now - lastFrameAt < thermalDelay) {
                imageReader.acquireLatestImage()?.close()
                return@setOnImageAvailableListener
            }
            lastFrameAt = now
            var image: Image? = null
            try {
                image = imageReader.acquireLatestImage() ?: return@setOnImageAvailableListener
                val bitmap = imageToBitmap(image)
                if (bitmap != null) {
                    analyzeFrame(bitmap)
                    bitmap.recycle()
                }
            } catch (e: Exception) {
                android.util.Log.w("NexusRoyale", "Frame ignorado: ${e.message}")
            } finally {
                image?.close()
            }
        }, handler)

        virtualDisplay = projection?.createVirtualDisplay(
            "NexusRoyaleDisplay", screenWidth, screenHeight, density,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            reader?.surface, null, handler
        )
        overlay = FloatingOverlay(this, memory)
        overlay?.show()
    }

    private fun captureDelay(): Long {
        val power = getSystemService(POWER_SERVICE) as PowerManager
        if (Build.VERSION.SDK_INT >= 29) {
            return if (power.currentThermalStatus >= PowerManager.THERMAL_STATUS_MODERATE) 1000L else 500L
        }
        return 650L
    }

    private fun imageToBitmap(image: Image): Bitmap? {
        val plane = image.planes.firstOrNull() ?: return null
        val buffer = plane.buffer
        val pixelStride = plane.pixelStride
        val rowStride = plane.rowStride
        val rowPadding = rowStride - pixelStride * screenWidth
        val paddedWidth = screenWidth + rowPadding / pixelStride
        val padded = Bitmap.createBitmap(paddedWidth, screenHeight, Bitmap.Config.ARGB_8888)
        buffer.rewind()
        padded.copyPixelsFromBuffer(buffer)
        val cropped = Bitmap.createBitmap(padded, 0, 0, screenWidth, screenHeight)
        padded.recycle()
        return cropped
    }

    private fun analyzeFrame(bitmap: Bitmap) {
        val now = System.currentTimeMillis()
        if (now - lastBitmapAt < 450L) return
        lastBitmapAt = now
        val scaled = Bitmap.createScaledBitmap(bitmap, minOf(bitmap.width, 720),
            (bitmap.height * (minOf(bitmap.width, 720).toFloat() / bitmap.width)).toInt().coerceAtLeast(1), true)
        try {
            val snapshot = analyzer.analyze(scaled)
            val enemy = memory.updateEnemyElixir()
            overlay?.update(snapshot, enemy, memory.archetype())
        } catch (e: OutOfMemoryError) {
            android.util.Log.e("NexusRoyale", "Memória insuficiente ao analisar quadro", e)
        } catch (e: Exception) {
            android.util.Log.e("NexusRoyale", "Erro de análise", e)
        } finally {
            scaled.recycle()
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel(CHANNEL_ID, "Captura de tela", NotificationManager.IMPORTANCE_LOW)
            (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(channel)
        }
    }

    override fun onDestroy() {
        try { overlay?.hide() } catch (_: Exception) {}
        try { virtualDisplay?.release() } catch (_: Exception) {}
        try { reader?.close() } catch (_: Exception) {}
        try { projection?.stop() } catch (_: Exception) {}
        try { thread?.quitSafely() } catch (_: Exception) {}
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
