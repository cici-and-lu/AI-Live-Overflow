package com.ciciandlu.deskpet

import android.util.Log
import android.webkit.WebView
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.realtime.Realtime
import io.github.jan.supabase.realtime.channel
import io.github.jan.supabase.realtime.postgresChangeFlow
import io.github.jan.supabase.realtime.PostgresAction
import io.github.jan.supabase.realtime.RealtimeChannel
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Supabase 通信管理器
 *
 * 职责：
 * 1. 订阅 pet_commands 表的 INSERT → 收到 AI 指令后调用 WebView 的 aiSpeak()
 * 2. 提供 pushEvent() 把桌宠感知事件写入 pet_events 表
 */
class SupabaseManager {

    companion object {
        private const val TAG = "SupabaseManager"
    }

    private lateinit var client: SupabaseClient
    private var channel: RealtimeChannel? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var webView: WebView? = null

    // === 数据类 ===

    @Serializable
    data class PetCommand(
        val id: Long? = null,
        val text: String,
        val emotion: String = "idle",
        val style: String = "normal",
        val consumed: Boolean = false
    )

    @Serializable
    data class PetEvent(
        val event_type: String,
        val event_data: String
    )

    /**
     * 初始化 Supabase 客户端并连接 Realtime
     */
    fun start(wv: WebView) {
        webView = wv

        val url = BuildConfig.SUPABASE_URL
        val key = BuildConfig.SUPABASE_ANON_KEY

        // 未配置则跳过
        if (url.contains("YOUR_PROJECT") || key.contains("YOUR_ANON_KEY")) {
            Log.w(TAG, "Supabase 未配置，跳过连接。请在 app/build.gradle.kts 中填入你的 URL 和 Key")
            return
        }

        client = createSupabaseClient(url, key) {
            install(Postgrest)
            install(Realtime)
        }

        // 订阅 pet_commands
        subscribeCommands()

        // 消费启动前未读的指令
        consumePendingCommands()
    }

    /**
     * 停止连接
     */
    fun stop() {
        scope.coroutineContext.cancelChildren()
        scope.launch {
            try {
                channel?.unsubscribe()
            } catch (_: Exception) {}
        }
        webView = null
    }

    /**
     * 订阅 pet_commands 表 INSERT 事件
     */
    private fun subscribeCommands() {
        scope.launch {
            try {
                val ch = client.channel("pet-commands")
                channel = ch

                ch.postgresChangeFlow<PostgresAction.Insert>(
                    schema = "public"
                ) {
                    table = "pet_commands"
                }.onEach { action ->
                    handleInsert(action)
                }.launchIn(scope)

                ch.subscribe()
                Log.d(TAG, "Realtime 订阅成功")
            } catch (e: Exception) {
                Log.e(TAG, "Realtime 订阅失败: ${e.message}")
            }
        }
    }

    /**
     * 处理收到的 INSERT 事件
     */
    private suspend fun handleInsert(action: PostgresAction.Insert) {
        try {
            val record = action.record
            val id = record["id"]?.jsonPrimitive?.content?.toLongOrNull() ?: return
            val text = record["text"]?.jsonPrimitive?.content ?: return
            val emotion = record["emotion"]?.jsonPrimitive?.content ?: "idle"
            val style = record["style"]?.jsonPrimitive?.content ?: "normal"

            // ��主线程调用 WebView
            withContext(Dispatchers.Main) {
                webView?.evaluateJavascript(
                    "aiSpeak('${escapeJs(text)}','$emotion','$style')", null
                )
            }

            // 标记已消费
            markConsumed(id)
        } catch (e: Exception) {
            Log.e(TAG, "处理指令失败: ${e.message}")
        }
    }

    /**
     * 启动时消费未读指令
     */
    private fun consumePendingCommands() {
        scope.launch {
            try {
                val commands = client.from("pet_commands")
                    .select {
                        filter { eq("consumed", false) }
                    }
                    .decodeList<PetCommand>()

                for (cmd in commands) {
                    withContext(Dispatchers.Main) {
                        webView?.evaluateJavascript(
                            "aiSpeak('${escapeJs(cmd.text)}','${cmd.emotion}','${cmd.style}')",
                            null
                        )
                    }
                    cmd.id?.let { markConsumed(it) }
                    delay(2000) // 间隔2秒逐条显示
                }
            } catch (e: Exception) {
                Log.e(TAG, "消费待处理指令失败: ${e.message}")
            }
        }
    }

    /**
     * 标记指令已消费
     */
    private suspend fun markConsumed(id: Long) {
        try {
            client.from("pet_commands").update({
                set("consumed", true)
            }) {
                filter { eq("id", id) }
            }
        } catch (e: Exception) {
            Log.e(TAG, "标记消费失败: ${e.message}")
        }
    }

    /**
     * 推送感知事件到 pet_events 表
     */
    fun pushEvent(type: String, data: String) {
        scope.launch {
            try {
                client.from("pet_events").insert(
                    PetEvent(event_type = type, event_data = data)
                )
            } catch (e: Exception) {
                Log.e(TAG, "推送事件失败: ${e.message}")
            }
        }
    }

    /**
     * 转义 JS 字符串中的特殊字符
     */
    private fun escapeJs(s: String): String {
        return s.replace("\\", "\\\\")
            .replace("'", "\\'")
            .replace("\n", "\\n")
            .replace("\r", "")
    }
}
