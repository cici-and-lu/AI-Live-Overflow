package com.ciciandlu.deskpet

import android.app.usage.UsageStatsManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Handler
import android.os.Looper
import android.webkit.WebView
import java.util.Calendar

/**
 * 感知系统管理器
 *
 * 负责：
 * 1. 前台App检测（通过 UsageStats，每5秒轮询一次）
 * 2. 充电状态 & 电量监听（BroadcastReceiver）
 * 3. 时段感知（morning/lunch/night 等）
 *
 * 检测到变化后通过 evaluateJavascript 调用 pet.html 中的 onSenseEvent(type, data)
 */
class SenseManager(private val context: Context) {

    private var webView: WebView? = null
    private val handler = Handler(Looper.getMainLooper())

    // --- 状态跟踪 ---
    private var lastForegroundApp = ""
    private var lastTimeSlot = ""
    private var isCharging = false

    // App 分类表
    private val appCategories = mapOf(
        // 娱乐/摸鱼
        "com.ss.android.ugc.aweme" to "douyin",        // 抖音
        "com.xingin.xhs" to "xiaohongshu",              // 小红书
        "tv.danmaku.bili" to "bilibili",                // B站
        "com.smile.gifmaker" to "kuaishou",             // 快手
        "com.tencent.mm" to "wechat",                   // 微信
        "com.tencent.mobileqq" to "qq",                 // QQ
        // 学习/工具
        "com.youdao.dict" to "study",                   // 有道词典
        "org.pep.pepstudy" to "study",                  // 人教智慧教育
        "com.baidu.wenku" to "study",                   // 百度文库
        "com.ciciandlu.deskpet" to "self",              // 自己
        // AI
        "com.ai.assistance.operit" to "operit",         // Operit（来找我了）
        "com.larus.nova" to "other_ai",                 // 豆包
        "com.deepseek.chat" to "other_ai"               // DeepSeek
    )

    // 充电状态广播接收器（动态注册）
    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_POWER_CONNECTED -> {
                    isCharging = true
                    pushSenseEvent("charging", "connected")
                }
                Intent.ACTION_POWER_DISCONNECTED -> {
                    isCharging = false
                    pushSenseEvent("charging", "disconnected")
                }
                Intent.ACTION_BATTERY_LOW -> {
                    pushSenseEvent("battery", "low")
                }
            }
        }
    }

    // 前台App轮询 Runnable
    private val appPollRunnable = object : Runnable {
        override fun run() {
            pollForegroundApp()
            pollTimeSlot()
            handler.postDelayed(this, 5000) // 每5秒检测一次
        }
    }

    /**
     * 启动感知系统
     */
    fun start(wv: WebView) {
        webView = wv

        // 注册充电/电量广播
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
            addAction(Intent.ACTION_BATTERY_LOW)
        }
        context.registerReceiver(batteryReceiver, filter)

        // 读取当前充电状态
        val batteryStatus = context.registerReceiver(
            null,
            IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        )
        isCharging = batteryStatus?.let {
            val status = it.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
            status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        } ?: false

        // 读取当前电量百分比并推送
        batteryStatus?.let {
            val level = it.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = it.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
            val pct = (level * 100) / scale
            pushSenseEvent("battery_level", pct.toString())
        }

        // 启动轮询
        handler.post(appPollRunnable)
    }

    /**
     * 停止感知系统
     */
    fun stop() {
        handler.removeCallbacks(appPollRunnable)
        try {
            context.unregisterReceiver(batteryReceiver)
        } catch (_: Exception) {}
        webView = null
    }

    /**
     * 检测当前前台App
     */
    private fun pollForegroundApp() {
        val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
            ?: return

        val now = System.currentTimeMillis()
        val stats = usm.queryUsageStats(
            UsageStatsManager.INTERVAL_BEST, now - 5000, now
        )
        if (stats.isNullOrEmpty()) return

        val topApp = stats.maxByOrNull { it.lastTimeUsed }?.packageName ?: return

        if (topApp != lastForegroundApp) {
            lastForegroundApp = topApp
            val category = appCategories[topApp] ?: "other"
            pushSenseEvent("app", category)
        }
    }

    /**
     * 检测时段变化
     */
    private fun pollTimeSlot() {
        val h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val slot = when {
            h in 6..8   -> "morning"   // 早起
            h in 11..13 -> "lunch"     // 该吃午饭了
            h in 17..18 -> "dinner"    // 该吃晚饭了
            h in 23..23 || h in 0..5 -> "night" // 深夜
            else -> "day"
        }
        if (slot != lastTimeSlot) {
            lastTimeSlot = slot
            pushSenseEvent("time", slot)
        }
    }

    /**
     * 向 WebView 推送感知事件
     */
    private fun pushSenseEvent(type: String, data: String) {
        handler.post {
            webView?.evaluateJavascript(
                "onSenseEvent('$type','$data')", null
            )
        }
    }
}
