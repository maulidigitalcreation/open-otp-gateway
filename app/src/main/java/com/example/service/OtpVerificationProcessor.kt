package com.example.service

import android.content.Context
import android.util.Log
import com.example.data.GatewayRepository
import com.example.data.local.VerificationLogEntity
import com.example.data.prefs.GatewayPreferences
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject

private const val TAG = "OtpVerifyProcessor"

sealed interface WebhookOutcome {
    data object Ignored : WebhookOutcome
    data class Duplicate(val code: String) : WebhookOutcome
    data class Completed(
        val code: String,
        val httpStatus: Int,
        val success: Boolean,
        val summary: String
    ) : WebhookOutcome
}

object OtpVerificationProcessor {
    const val SOURCE_SMS_RECEIVER = "SMS_RECEIVER"
    const val SOURCE_SMS_NOTIFICATION = "SMS_NOTIFICATION"
    const val SOURCE_WHATSAPP = "WHATSAPP"
    const val SOURCE_WHATSAPP_BUSINESS = "WHATSAPP_BUSINESS"
    const val SOURCE_TELEGRAM = "TELEGRAM"
    const val SOURCE_MANUAL_TEST = "MANUAL_TEST"

    const val PACKAGE_WHATSAPP = "com.whatsapp"
    const val PACKAGE_WHATSAPP_BUSINESS = "com.whatsapp.w4b"
    const val PACKAGE_TELEGRAM = "org.telegram.messenger"
    const val PACKAGE_TELEGRAM_WEB = "org.telegram.messenger.web"

    val TELEGRAM_PACKAGES = setOf(PACKAGE_TELEGRAM, PACKAGE_TELEGRAM_WEB)

    val SMS_APP_PACKAGES = setOf(
        "com.google.android.apps.messaging",
        "com.samsung.android.messaging",
        "com.android.mms",
        "com.miui.sms",
        "com.oneplus.mms",
        "com.coloros.mms",
        "com.sonyericsson.conversations",
        "com.htc.sense.mms"
    )

    private const val DEDUP_WINDOW_MS = 60_000L
    private val PHONE_CANDIDATE_REGEX = Regex("\\+?\\d[\\d\\s\\-()]{8,18}\\d")
    private val recentCodes = ConcurrentHashMap<String, Long>()

    fun buildSampleCode(
        prefix: String = GatewayPreferences.DEFAULT_CODE_PREFIX,
        digits: Int = GatewayPreferences.DEFAULT_CODE_DIGITS
    ): String {
        val cleanPrefix = GatewayPreferences.sanitizePrefix(prefix)
        val safeDigits = if (digits in GatewayPreferences.SUPPORTED_DIGIT_LENGTHS) {
            digits
        } else {
            GatewayPreferences.DEFAULT_CODE_DIGITS
        }
        val sampleNumber = "84921073".take(safeDigits)
        return if (cleanPrefix.isNotEmpty()) "$cleanPrefix-$sampleNumber" else sampleNumber
    }

    fun buildCodeRegex(
        prefix: String = GatewayPreferences.DEFAULT_CODE_PREFIX,
        digits: Int = GatewayPreferences.DEFAULT_CODE_DIGITS
    ): Regex {
        val cleanPrefix = GatewayPreferences.sanitizePrefix(prefix)
        val safeDigits = if (digits in GatewayPreferences.SUPPORTED_DIGIT_LENGTHS) {
            digits
        } else {
            GatewayPreferences.DEFAULT_CODE_DIGITS
        }
        return if (cleanPrefix.isNotEmpty()) {
            Regex("(?i)\\b(${Regex.escape(cleanPrefix)}-\\d{$safeDigits})\\b")
        } else {
            Regex("\\b(\\d{$safeDigits})\\b")
        }
    }

    fun extractVerificationCode(
        message: String?,
        prefix: String = GatewayPreferences.DEFAULT_CODE_PREFIX,
        digits: Int = GatewayPreferences.DEFAULT_CODE_DIGITS
    ): String? {
        if (message.isNullOrBlank()) return null
        return buildCodeRegex(prefix, digits)
            .find(message)
            ?.groupValues
            ?.getOrNull(1)
            ?.uppercase()
    }

    fun isValidWebhookUrl(rawUrl: String): Boolean {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return false
        return try {
            val uri = URI(trimmed)
            val scheme = uri.scheme?.lowercase()
            (scheme == "https" || scheme == "http") && !uri.host.isNullOrBlank()
        } catch (_: Exception) {
            false
        }
    }

    fun extractBestSender(vararg candidates: String?): String {
        val cleaned = candidates.mapNotNull { raw ->
            raw?.trim()?.takeIf { it.isNotEmpty() }
        }
        for (candidate in cleaned) {
            val unwrapped = candidate
                .removePrefix("tel:")
                .removePrefix("TEL:")
                .substringBefore("@s.whatsapp.net")
                .substringBefore("@c.us")
                .trim()
            val match = PHONE_CANDIDATE_REGEX.find(unwrapped)?.value?.trim()
            if (match != null) {
                val digitCount = match.count { it.isDigit() }
                if (digitCount in 10..15) {
                    return match
                }
            }
        }
        return cleaned.firstOrNull() ?: "Unknown"
    }

    fun sourceDisplayLabel(source: String): String = when (source) {
        SOURCE_SMS_RECEIVER -> "SMS"
        SOURCE_SMS_NOTIFICATION -> "SMS Notif"
        SOURCE_WHATSAPP -> "WhatsApp"
        SOURCE_WHATSAPP_BUSINESS -> "WA Business"
        SOURCE_TELEGRAM -> "Telegram"
        SOURCE_MANUAL_TEST -> "Manual Test"
        else -> source
    }

    fun tryClaimCode(code: String, nowMs: Long = System.currentTimeMillis()): Boolean {
        val key = code.trim().uppercase()
        if (recentCodes.size > 200) {
            recentCodes.entries.removeIf { nowMs - it.value > DEDUP_WINDOW_MS }
        }
        val prev = recentCodes[key]
        if (prev != null && nowMs - prev < DEDUP_WINDOW_MS) {
            return false
        }
        recentCodes[key] = nowMs
        return true
    }

    fun clearDedupCache() {
        recentCodes.clear()
    }

    fun buildWebhookPayloadJson(
        sender: String,
        code: String,
        message: String,
        channel: String,
        timestampMs: Long = System.currentTimeMillis()
    ): String {
        val trimmedSender = sender.trim()
        return JSONObject().apply {
            put("sender", trimmedSender)
            put("senderNumber", trimmedSender)
            put("code", code.trim().uppercase())
            put("message", message.trim())
            put("channel", channel)
            put("timestamp", timestampMs)
        }.toString()
    }

    suspend fun processIncomingMessage(
        context: Context,
        senderNumber: String,
        messageText: String,
        source: String,
        bypassToggle: Boolean = false,
        bypassDedup: Boolean = false,
        overrideWebhookUrl: String? = null,
        overrideSecretToken: String? = null,
        overridePrefix: String? = null,
        overrideDigits: Int? = null
    ): WebhookOutcome {
        val repository = GatewayRepository.getInstance(context.applicationContext)
        val settings = repository.preferences.currentSettings()

        if (!bypassToggle && !settings.isGatewayEnabled) {
            return WebhookOutcome.Ignored
        }

        val activePrefix = overridePrefix ?: settings.codePrefix
        val activeDigits = overrideDigits ?: settings.codeDigits
        val code = extractVerificationCode(messageText, activePrefix, activeDigits)
            ?: return WebhookOutcome.Ignored

        if (!bypassDedup && !tryClaimCode(code)) {
            Log.d(TAG, "Skipping duplicate verification code $code from $source")
            return WebhookOutcome.Duplicate(code)
        }

        val cleanSender = senderNumber.trim().ifEmpty { "Unknown" }
        val cleanMessage = messageText.trim()
        val webhookUrl = (overrideWebhookUrl ?: settings.webhookUrl).trim()
        val secretToken = (overrideSecretToken ?: settings.webhookSecret).trim()

        if (!isValidWebhookUrl(webhookUrl)) {
            val summary = "Server API Link is missing or invalid. Configure it in Settings."
            repository.insertLog(
                VerificationLogEntity(
                    senderNumber = cleanSender,
                    verificationCode = code,
                    messageText = cleanMessage,
                    source = source,
                    httpStatus = 0,
                    success = false,
                    responseSummary = summary
                )
            )
            return WebhookOutcome.Completed(code, 0, false, summary)
        }

        val payloadJson = buildWebhookPayloadJson(
            sender = cleanSender,
            code = code,
            message = cleanMessage,
            channel = source
        )
        val postResult = postWithSingleRetry(webhookUrl, secretToken, payloadJson)

        repository.insertLog(
            VerificationLogEntity(
                senderNumber = cleanSender,
                verificationCode = code,
                messageText = cleanMessage,
                source = source,
                httpStatus = postResult.httpStatus,
                success = postResult.success,
                responseSummary = postResult.summary
            )
        )

        return WebhookOutcome.Completed(
            code = code,
            httpStatus = postResult.httpStatus,
            success = postResult.success,
            summary = postResult.summary
        )
    }

    private data class HttpAttemptResult(
        val httpStatus: Int,
        val success: Boolean,
        val summary: String
    )

    private suspend fun postWithSingleRetry(
        webhookUrl: String,
        secretToken: String,
        payloadJson: String
    ): HttpAttemptResult {
        val first = postWebhookOnce(webhookUrl, secretToken, payloadJson)
        if (first.success || first.httpStatus in 400..499) {
            return first
        }
        Log.w(TAG, "Transient API failure (status=${first.httpStatus}), retrying once...")
        delay(1_500L)
        return postWebhookOnce(webhookUrl, secretToken, payloadJson)
    }

    private suspend fun postWebhookOnce(
        webhookUrl: String,
        secretToken: String,
        payloadJson: String
    ): HttpAttemptResult = withContext(Dispatchers.IO) {
        var connection: HttpURLConnection? = null
        try {
            if (!isValidWebhookUrl(webhookUrl)) {
                return@withContext HttpAttemptResult(0, false, "Invalid API URL.")
            }
            connection = (URL(webhookUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 10_000
                readTimeout = 15_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                setRequestProperty("Accept", "application/json")
                if (secretToken.isNotBlank()) {
                    setRequestProperty("Authorization", "Bearer $secretToken")
                }
                setRequestProperty("User-Agent", "OtpGateway-Android/1.0")
            }

            OutputStreamWriter(connection.outputStream, Charsets.UTF_8).use { writer ->
                writer.write(payloadJson)
            }

            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val responseBody = stream?.let {
                BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use { reader ->
                    reader.readText()
                }
            }.orEmpty().trim()

            val ok = status in 200..299
            val summary = when {
                ok && responseBody.isNotEmpty() -> "HTTP $status • ${responseBody.take(140)}"
                ok -> "HTTP $status • Verification confirmed"
                responseBody.isNotEmpty() -> "HTTP $status • ${responseBody.take(140)}"
                else -> "HTTP $status • Server rejected request"
            }
            HttpAttemptResult(status, ok, summary)
        } catch (e: Exception) {
            Log.e(TAG, "Verification API POST failed: ${e.javaClass.simpleName}")
            HttpAttemptResult(-1, false, e.localizedMessage ?: "Network error posting to API")
        } finally {
            connection?.disconnect()
        }
    }
}
