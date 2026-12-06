package com.example.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.data.GatewayRepository

class BootCompletedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context?, intent: Intent?) {
        if (context == null || intent == null) return
        val action = intent.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) {
            return
        }
        val appContext = context.applicationContext
        val settings = GatewayRepository.getInstance(appContext).preferences.currentSettings()
        if (settings.isGatewayEnabled) {
            GatewayKeepAliveService.requestListenerRebindIfEnabled(appContext)
            if (settings.keepAliveForegroundService) {
                GatewayKeepAliveService.start(appContext)
            }
        }
    }
}
