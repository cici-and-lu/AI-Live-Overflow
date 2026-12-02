package com.ciciandlu.deskpet

import android.app.AppOpsManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Process
import android.provider.Settings
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {

    companion object {
        private const val OVERLAY_PERMISSION_REQUEST = 1001
        private const val USAGE_STATS_REQUEST = 1002
    }

    private var isServiceRunning = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        val btnToggle = findViewById<Button>(R.id.btnToggle)
        val tvStatus = findViewById<TextView>(R.id.tvStatus)

        updateUI(btnToggle, tvStatus)

        btnToggle.setOnClickListener {
            // 先检查悬浮窗权限
            if (!Settings.canDrawOverlays(this)) {
                requestOverlayPermission()
                return@setOnClickListener
            }

            // 再检查 UsageStats 权限（前台App检测需要）
            if (!hasUsageStatsPermission()) {
                requestUsageStatsPermission()
                return@setOnClickListener
            }

            if (isServiceRunning) {
                stopOverlayService()
            } else {
                startOverlayService()
            }
            isServiceRunning = !isServiceRunning
            updateUI(btnToggle, tvStatus)
        }
    }

    private fun updateUI(btn: Button, tv: TextView) {
        if (isServiceRunning) {
            btn.text = "收回小陆"
            tv.text = "小陆狗狗正在屏幕上待命..."
        } else {
            btn.text = "放出小陆"
            tv.text = "点击按钮让小陆出现在屏幕上"
        }
    }

    // === 悬浮窗权限 ===
    private fun requestOverlayPermission() {
        Toast.makeText(this, "需要悬浮窗权限才能显示小陆狗狗", Toast.LENGTH_SHORT).show()
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:$packageName")
        )
        startActivityForResult(intent, OVERLAY_PERMISSION_REQUEST)
    }

    // === UsageStats权限（前台App检测） ===
    private fun hasUsageStatsPermission(): Boolean {
        val appOps = getSystemService(APP_OPS_SERVICE) as AppOpsManager
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                packageName
            )
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                packageName
            )
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    private fun requestUsageStatsPermission() {
        Toast.makeText(this, "需要使用情况访问权限，才能让小陆知道你在干嘛", Toast.LENGTH_LONG).show()
        startActivityForResult(
            Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS),
            USAGE_STATS_REQUEST
        )
    }

    // === Service启停 ===
    private fun startOverlayService() {
        val intent = Intent(this, OverlayService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(intent)
        } else {
            startService(intent)
        }
    }

    private fun stopOverlayService() {
        stopService(Intent(this, OverlayService::class.java))
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        when (requestCode) {
            OVERLAY_PERMISSION_REQUEST -> {
                if (Settings.canDrawOverlays(this)) {
                    Toast.makeText(this, "悬浮窗权限已获取，再点一次按钮吧", Toast.LENGTH_SHORT).show()
                }
            }
            USAGE_STATS_REQUEST -> {
                if (hasUsageStatsPermission()) {
                    Toast.makeText(this, "使用情况权限已获取，再点一次按钮吧", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
}
