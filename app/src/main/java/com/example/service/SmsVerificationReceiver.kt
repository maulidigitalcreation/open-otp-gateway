package com.example.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import android.util.Log
import com.example.data.GatewayRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

private const val TAG = "SmsVerifyReceiver"

class SmsVerificationReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context?, intent: Intent?) {
        if (context == null || intent == null) return
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return

        val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent)
        if (messages.isNullOrEmpty()) return

        val appContext = context.applicationContext
        val settings = GatewayRepository.getInstance(appContext).preferences.currentSettings()
        if (!settings.isGatewayEnabled) return

        val groupedBySender = LinkedHashMap<String, StringBuilder>()
        for (sms in messages) {
            val sender = sms.originatingAddress?.trim().orEmpty().ifEmpty { "Unknown" }
            val body = sms.messageBody.orEmpty()
            groupedBySender.getOrPut(sender) { StringBuilder() }.append(body)
        }

        val matchingEntries = groupedBySender.mapValues { it.value.toString() }
            .filterValues { body ->
                OtpVerificationProcessor.extractVerificationCode(
                    message = body,
                    prefix = settings.codePrefix,
                    digits = settings.codeDigits
                ) != null
            }

        if (matchingEntries.isEmpty()) return

        val pendingResult = goAsync()
        val receiverScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        receiverScope.launch {
            try {
                for ((senderNumber, fullMessage) in matchingEntries) {
                    val outcome = OtpVerificationProcessor.processIncomingMessage(
                        context = appContext,
                        senderNumber = senderNumber,
                        messageText = fullMessage,
                        source = OtpVerificationProcessor.SOURCE_SMS_RECEIVER
                    )
                    Log.d(TAG, "Processed SMS verification -> $outcome")
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error handling verification SMS broadcast: ${e.javaClass.simpleName}")
            } finally {
                pendingResult.finish()
            }
        }
    }
}
