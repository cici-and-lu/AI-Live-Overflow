package com.ciciandlu.deskpet

import android.os.Environment
import android.os.FileObserver
import android.os.Handler
import android.os.Looper
import android.webkit.WebView
import java.io.File

/**
 * 截图检测器
 *
 * 监听系统截图目录，检测到新截图时通知 WebView 弹气泡。
 * 使用 FileObserver 监听 CLOSE_WRITE 事件，
 * 配合 500ms 防抖避免同一张截图触发多次。
 */
class ScreenshotObserver(private val webView: WebView?) {

    private val handler = Handler(Looper.getMainLooper())
    private val observers = mutableListOf<FileObserver>()
    private var lastTriggerTime = 0L

    // 截图可能存在的目录
    private val screenshotDirs = listOf(
        File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "Screenshots"),
        File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DCIM), "Screenshots"),
        File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "截屏"),
        File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DCIM), "截屏")
    )

    fun start() {
        for (dir in screenshotDirs) {
            if (!dir.exists()) continue
            val observer = object : FileObserver(dir, CLOSE_WRITE) {
                override fun onEvent(event: Int, path: String?) {
                    if (path == null) return
                    val lower = path.lowercase()
                    // 只关心图片文件
                    if (!lower.endsWith(".png") && !lower.endsWith(".jpg") && !lower.endsWith(".jpeg")) return
                    // 防抖：500ms 内不重复触发
                    val now = System.currentTimeMillis()
                    if (now - lastTriggerTime < 500) return
                    lastTriggerTime = now
                    handler.post {
                        webView?.evaluateJavascript("onScreenshot()", null)
                    }
                }
            }
            observer.startWatching()
            observers.add(observer)
        }
    }

    fun stop() {
        for (obs in observers) {
            obs.stopWatching()
        }
        observers.clear()
    }
}
