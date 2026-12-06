package com.example.service

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import androidx.core.app.NotificationCompat
import com.example.data.GatewayRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

private const val TAG = "OtpListenerService"

/**
 * Read-only NotificationListenerService for OTP verification.
 * Reads incoming verification messages from SMS apps (fallback), WhatsApp,
 * WhatsApp Business, and Telegram, then pushes matching verification codes
 * to the configured webhook URL. Never sends auto-replies.
 */
class OtpNotificationListenerService : NotificationListenerService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onListenerConnected() {
        super.onListenerConnected()
        _isConnected.value = true
        Log.d(TAG, "OTP NotificationListenerService connected.")
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        _isConnected.value = false
        Log.d(TAG, "OTP NotificationListenerService disconnected.")
    }

    override fun onDestroy() {
        super.onDestroy()
        _isConnected.value = false
        serviceScope.cancel()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        val pkg = sbn.packageName ?: return
        val source = resolveChannelSource(pkg) ?: return

        val notification = sbn.notification ?: return
        if ((notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return

        val extras = notification.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()
        val conversationTitle = extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString()
        val isGroupFlag = extras.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION, false)
        val messagingStyle = NotificationCompat.MessagingStyle
            .extractMessagingStyleFromNotification(notification)
        val lastStyleMessage = messagingStyle?.messages?.lastOrNull()
        val lastStylePerson = lastStyleMessage?.person
        val lastStyleSender = lastStylePerson?.name?.toString()

        // Ignore group chats on messaging apps to prevent noisy/forged group triggers
        if (source != OtpVerificationProcessor.SOURCE_SMS_NOTIFICATION) {
            if (isGroupConversation(title, conversationTitle, isGroupFlag, messagingStyle?.isGroupConversation == true)) {
                return
            }
            if (isSelfSent(title, lastStyleSender)) {
                return
            }
        }

        val messageText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()
            ?.takeIf { it.isNotBlank() }
            ?: extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()
                ?.takeIf { it.isNotBlank() }
            ?: lastStyleMessage?.text?.toString()
                ?.takeIf { it.isNotBlank() }
            ?: return

        val repository = GatewayRepository.getInstance(applicationContext)
        val settings = repository.preferences.currentSettings()
        if (!settings.isGatewayEnabled) return

        val code = OtpVerificationProcessor.extractVerificationCode(
            message = messageText,
            prefix = settings.codePrefix,
            digits = settings.codeDigits
        ) ?: return

        val sender = OtpVerificationProcessor.extractBestSender(
            lastStylePerson?.uri,
            lastStylePerson?.key,
            title,
            lastStyleSender,
            extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()
        )

        Log.d(TAG, "Detected verification code $code via $source")
        serviceScope.launch {
            OtpVerificationProcessor.processIncomingMessage(
                context = applicationContext,
                senderNumber = sender,
                messageText = messageText,
                source = source
            )
        }
    }

    companion object {
        private val _isConnected = MutableStateFlow(false)
        val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

        private val SELF_SENDER_NAMES = setOf("you", "me", "saved messages")

        fun resolveChannelSource(packageName: String): String? = when {
            packageName in OtpVerificationProcessor.SMS_APP_PACKAGES ->
                OtpVerificationProcessor.SOURCE_SMS_NOTIFICATION
            packageName == OtpVerificationProcessor.PACKAGE_WHATSAPP ->
                OtpVerificationProcessor.SOURCE_WHATSAPP
            packageName == OtpVerificationProcessor.PACKAGE_WHATSAPP_BUSINESS ->
                OtpVerificationProcessor.SOURCE_WHATSAPP_BUSINESS
            packageName in OtpVerificationProcessor.TELEGRAM_PACKAGES ->
                OtpVerificationProcessor.SOURCE_TELEGRAM
            else -> null
        }

        fun isGroupConversation(
            title: String?,
            conversationTitle: String?,
            extraIsGroup: Boolean,
            styleIsGroup: Boolean
        ): Boolean {
            if (extraIsGroup || styleIsGroup) return true
            val cleanTitle = title?.trim().orEmpty()
            val cleanConv = conversationTitle?.trim().orEmpty()
            if (cleanConv.isNotEmpty() && cleanTitle.isNotEmpty() && !cleanConv.equals(cleanTitle, ignoreCase = true)) {
                return true
            }
            if (cleanTitle.contains(" @ ")) return true
            if (Regex("\\(\\d+\\s+messages?\\)", RegexOption.IGNORE_CASE).containsMatchIn(cleanTitle)) {
                return true
            }
            return false
        }

        fun isSelfSent(title: String?, styleSender: String?): Boolean {
            val cleanTitle = title?.trim()?.lowercase().orEmpty()
            val cleanStyle = styleSender?.trim()?.lowercase().orEmpty()
            return cleanTitle in SELF_SENDER_NAMES || cleanStyle in SELF_SENDER_NAMES
        }
    }
}
