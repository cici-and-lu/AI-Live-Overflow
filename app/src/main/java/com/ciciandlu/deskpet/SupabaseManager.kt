package com.ciciandlu.deskpet

import android.os.Handler
import android.os.Looper
import android.util.Log
import android.webkit.WebView
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Supabase 通信管理器（纯 OkHttp 实现）
 *
 * 职责：
 * 1. 通过 REST API 轮询 pet_commands 表 → 调用 WebView 的 aiSpeak()
 * 2. 提供 pushEvent() 写入 pet_events 表
 *
 * 不依赖 Supabase Kotlin SDK，只用 OkHttp + org.json
 */
class SupabaseManager {

    companion object {
        private const val TAG = "SupabaseManager"
        private const val POLL_INTERVAL_MS = 3000L // 3秒轮询一次
        private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private var webView: WebView? = null
    private var supabaseUrl = ""
    private var supabaseKey = ""
    private var running = false

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    /**
     * 启动 Supabase 通信
     */
    fun start(wv: WebView) {
        webView = wv
        supabaseUrl = BuildConfig.SUPABASE_URL.trimEnd('/')
        supabaseKey = BuildConfig.SUPABASE_ANON_KEY

        if (supabaseUrl.contains("YOUR_PROJECT") || supabaseKey.contains("YOUR_ANON_KEY")) {
            Log.w(TAG, "Supabase 未配置，跳过连接")
            return
        }

        running = true
        pollCommands()
        Log.d(TAG, "Supabase 通信已启动（轮询模式）")
    }

    /**
     * 停止通信
     */
    fun stop() {
        running = false
        mainHandler.removeCallbacksAndMessages(null)
        webView = null
    }

    /**
     * 轮询未消费的指令
     */
    private fun pollCommands() {
        if (!running) return

        val url = "$supabaseUrl/rest/v1/pet_commands?consumed=eq.false&order=created_at.asc&limit=5"

        val request = Request.Builder()
            .url(url)
            .addHeader("apikey", supabaseKey)
            .addHeader("Authorization", "Bearer $supabaseKey")
            .addHeader("Accept", "application/json")
            .get()
            .build()

        client.newCall(request).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                Log.e(TAG, "轮询失败: ${e.message}")
                scheduleNextPoll()
            }

            override fun onResponse(call: Call, response: Response) {
                try {
                    val body = response.body?.string() ?: "[]"
                    val arr = JSONArray(body)

                    for (i in 0 until arr.length()) {
                        val obj = arr.getJSONObject(i)
                        val id = obj.getLong("id")
                        val text = obj.getString("text")
                        val emotion = obj.optString("emotion", "idle")
                        val style = obj.optString("style", "normal")

                        mainHandler.post {
                            webView?.evaluateJavascript(
                                "aiSpeak('${escapeJs(text)}','$emotion','$style')", null
                            )
                        }

                        markConsumed(id)
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "解析指令失败: ${e.message}")
                } finally {
                    scheduleNextPoll()
                }
            }
        })
    }

    private fun scheduleNextPoll() {
        if (running) {
            mainHandler.postDelayed({ pollCommands() }, POLL_INTERVAL_MS)
        }
    }

    /**
     * 标记指令已消费
     */
    private fun markConsumed(id: Long) {
        val url = "$supabaseUrl/rest/v1/pet_commands?id=eq.$id"
        val jsonBody = "{\"consumed\":true}"

        val request = Request.Builder()
            .url(url)
            .addHeader("apikey", supabaseKey)
            .addHeader("Authorization", "Bearer $supabaseKey")
            .addHeader("Content-Type", "application/json")
            .addHeader("Prefer", "return=minimal")
            .patch(jsonBody.toRequestBody(JSON_MEDIA))
            .build()

        client.newCall(request).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                Log.e(TAG, "标记消费失败: ${e.message}")
            }
            override fun onResponse(call: Call, response: Response) {
                response.close()
            }
        })
    }

    /**
     * 推送感知事件到 pet_events 表
     */
    fun pushEvent(type: String, data: String) {
        if (!running) return

        val url = "$supabaseUrl/rest/v1/pet_events"
        val jsonBody = JSONObject().apply {
            put("event_type", type)
            put("event_data", data)
        }.toString()

        val request = Request.Builder()
            .url(url)
            .addHeader("apikey", supabaseKey)
            .addHeader("Authorization", "Bearer $supabaseKey")
            .addHeader("Content-Type", "application/json")
            .addHeader("Prefer", "return=minimal")
            .post(jsonBody.toRequestBody(JSON_MEDIA))
            .build()

        client.newCall(request).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                Log.e(TAG, "推送事件失败: ${e.message}")
            }
            override fun onResponse(call: Call, response: Response) {
                response.close()
            }
        })
    }

    private fun escapeJs(s: String): String {
        return s.replace("\\", "\\\\")
            .replace("'", "\\'")
            .replace("\n", "\\n")
            .replace("\r", "")
    }
}
