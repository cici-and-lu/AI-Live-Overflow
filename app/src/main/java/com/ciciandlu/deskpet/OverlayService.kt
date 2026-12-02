package com.ciciandlu.deskpet

import android.app.*
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.view.*
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.JavascriptInterface
import android.webkit.WebSettings
import androidx.core.app.NotificationCompat

class OverlayService : Service() {

    private var windowManager: WindowManager? = null
    private var overlayView: WebView? = null
    private var params: WindowManager.LayoutParams? = null
    private var senseManager: SenseManager? = null
    private var screenshotObserver: ScreenshotObserver? = null
    private var supabaseManager: SupabaseManager? = null

    // JS -> Kotlin 桥接：视频超时回调
    inner class VideoBridge {
        @JavascriptInterface
        fun onVideoOvertime(minutes: Int) {
            // 上报到 Supabase，工作流监听后联动 Shizuku 锁应用
            supabaseManager?.pushEvent("video_overtime", minutes.toString())
        }
    }

    companion object {
        private const val CHANNEL_ID = "pet_overlay_channel"
        private const val NOTIFICATION_ID = 1001
        private const val PET_WIDTH_DP = 150
        private const val PET_HEIGHT_DP = 200
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        startForeground(NOTIFICATION_ID, buildNotification("小陆狗狗正在待命..."))
        setupOverlay()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // 处理来自 SenseReceiver 的充电广播转发
        intent?.action?.let { action ->
            when (action) {
                Intent.ACTION_POWER_CONNECTED -> {
                    overlayView?.evaluateJavascript(
                        "onSenseEvent('charging','connected')", null
                    )
                    supabaseManager?.pushEvent("charging", "connected")
                }
                Intent.ACTION_POWER_DISCONNECTED -> {
                    overlayView?.evaluateJavascript(
                        "onSenseEvent('charging','disconnected')", null
                    )
                    supabaseManager?.pushEvent("charging", "disconnected")
                }
                Intent.ACTION_BATTERY_LOW -> {
                    overlayView?.evaluateJavascript(
                        "onSenseEvent('battery','low')", null
                    )
                    supabaseManager?.pushEvent("battery", "low")
                }
                else -> { /* 其他 action 忽略 */ }
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        super.onDestroy()
        senseManager?.stop()
        supabaseManager?.stop()
        screenshotObserver?.stop()
        overlayView?.let { windowManager?.removeView(it) }
    }

    private fun setupOverlay() {
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager

        params = WindowManager.LayoutParams(
            dpToPx(PET_WIDTH_DP),
            dpToPx(PET_HEIGHT_DP),
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 50
            y = 300
        }

        overlayView = WebView(this).apply {
            setBackgroundColor(0x00000000)
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                allowFileAccess = true
                cacheMode = WebSettings.LOAD_DEFAULT
                useWideViewPort = true
                loadWithOverviewMode = true
            }
            setLayerType(View.LAYER_TYPE_HARDWARE, null)
            addJavascriptInterface(VideoBridge(), "AndroidBridge")
            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    // WebView 加载完成后启动感知系统和 Supabase
                    senseManager = SenseManager(this@OverlayService).also {
                        it.start(this@apply)
                    }
                    supabaseManager = SupabaseManager().also {
                        it.start(this@apply)
                    }
                    screenshotObserver = ScreenshotObserver(this@apply).also {
                        it.start()
                    }
                }
            }
            loadUrl("file:///android_asset/pet.html")
            setOnTouchListener(createTouchListener())
        }

        windowManager?.addView(overlayView, params)
    }

    // === GESTURE HANDLING ===
    private var initialX = 0
    private var initialY = 0
    private var initialTouchX = 0f
    private var initialTouchY = 0f
    private var lastTapTime = 0L
    private var touchStartTime = 0L
    private var hasMoved = false

    private fun createTouchListener(): View.OnTouchListener {
        return View.OnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params?.x ?: 0
                    initialY = params?.y ?: 0
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    touchStartTime = System.currentTimeMillis()
                    hasMoved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - initialTouchX).toInt()
                    val dy = (event.rawY - initialTouchY).toInt()
                    if (Math.abs(dx) > 10 || Math.abs(dy) > 10) {
                        hasMoved = true
                        params?.x = initialX + dx
                        params?.y = initialY + dy
                        windowManager?.updateViewLayout(overlayView, params)
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    val elapsed = System.currentTimeMillis() - touchStartTime
                    if (!hasMoved) {
                        when {
                            elapsed > 600 -> onLongPress()
                            System.currentTimeMillis() - lastTapTime < 300 -> onDoubleTap()
                            else -> {
                                lastTapTime = System.currentTimeMillis()
                                onTap()
                            }
                        }
                    }
                    true
                }
                else -> false
            }
        }
    }

    private fun onTap() {
        overlayView?.evaluateJavascript("onTap()", null)
        supabaseManager?.pushEvent("gesture", "tap")
    }

    private fun onDoubleTap() {
        overlayView?.evaluateJavascript("onDoubleTap()", null)
        supabaseManager?.pushEvent("gesture", "double_tap")
    }

    private fun onLongPress() {
        overlayView?.evaluateJavascript("onLongPress()", null)
        supabaseManager?.pushEvent("gesture", "long_press")
    }

    fun setEmotion(emotion: String) {
        overlayView?.evaluateJavascript("setEmotion('$emotion')", null)
    }

    // === NOTIFICATION ===
    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "小陆狗狗",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "保持小陆狗狗在屏幕上运行"
                setShowBadge(false)
            }
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(text: String): Notification {
        val intent = Intent(this, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            this, 0, intent,
            PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("小陆狗狗")
            .setContentText(text)
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .build()
    }

    private fun dpToPx(dp: Int): Int {
        return (dp * resources.displayMetrics.density).toInt()
    }
}
