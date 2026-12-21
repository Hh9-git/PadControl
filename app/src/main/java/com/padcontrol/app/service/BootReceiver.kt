package com.padcontrol.app.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * 开机广播接收器（用于配合用户自启动策略）。
 * 注：Android 安全机制不允许应用静默开启无障碍服务，系统会在开机后自动拉起已授权的 AccessibilityService。
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            // 无障碍服务由系统自动恢复；此处保留入口供后续开机提醒扩展。
        }
    }
}
