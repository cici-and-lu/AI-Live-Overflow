package com.ciciandlu.deskpet

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * 感知系统 - 充电/电量广播接收器
 * 接收充电连接、断开和低电量广播，转发给 OverlayService 处理
 */
class SenseReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val serviceIntent = Intent(context, OverlayService::class.java).apply {
            action = intent.action
        }
        context.startService(serviceIntent)
    }
}
