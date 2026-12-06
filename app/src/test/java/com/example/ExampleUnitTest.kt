package com.example

import com.example.data.local.VerificationLogEntity
import com.example.data.prefs.GatewayPreferences
import com.example.service.OtpNotificationListenerService
import com.example.service.OtpVerificationProcessor
import com.example.service.SystemStatusHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {

    @Test
    fun otpExtractor_supportsCustomPrefixDigitLengthsAndDeduplication() {
        assertEquals("OTP-849210", OtpVerificationProcessor.extractVerificationCode("VERIFY OTP-849210"))
        assertEquals("OTP-001122", OtpVerificationProcessor.extractVerificationCode("please verify otp-001122 now"))
        assertEquals(
            "VER-4829",
            OtpVerificationProcessor.extractVerificationCode("Code VER-4829", prefix = "ver", digits = 4)
        )
        assertEquals(
            "849210",
            OtpVerificationProcessor.extractVerificationCode("Your verification code is 849210", prefix = "", digits = 6)
        )
        assertNull(OtpVerificationProcessor.extractVerificationCode("VERIFY OTP-12345"))
        assertNull(OtpVerificationProcessor.extractVerificationCode("VERIFY OTP-1234567"))
        assertNull(OtpVerificationProcessor.extractVerificationCode("OTP is 849210"))
        assertNull(OtpVerificationProcessor.extractVerificationCode(""))

        assertEquals("ACME12", GatewayPreferences.sanitizePrefix(" acme-12!@# "))

        OtpVerificationProcessor.clearDedupCache()
        try {
            val baseTime = 1_000_000L
            assertTrue(OtpVerificationProcessor.tryClaimCode("OTP-849210", nowMs = baseTime))
            assertFalse(OtpVerificationProcessor.tryClaimCode("otp-849210", nowMs = baseTime + 5_000L))
            assertTrue(OtpVerificationProcessor.tryClaimCode("OTP-112233", nowMs = baseTime + 5_000L))
            assertTrue(OtpVerificationProcessor.tryClaimCode("OTP-849210", nowMs = baseTime + 60_001L))
        } finally {
            OtpVerificationProcessor.clearDedupCache()
        }
    }

    @Test
    fun senderExtractionAndChannelResolution_supportSmsWhatsAppAndTelegram() {
        assertEquals(
            "+15550100000",
            OtpVerificationProcessor.extractBestSender("tel:+15550100000", "Alice")
        )
        assertEquals(
            "15550100000",
            OtpVerificationProcessor.extractBestSender("15550100000@s.whatsapp.net", "Bob")
        )
        assertEquals(
            "@alice_user",
            OtpVerificationProcessor.extractBestSender(null, "@alice_user")
        )

        assertEquals(
            OtpVerificationProcessor.SOURCE_WHATSAPP,
            OtpNotificationListenerService.resolveChannelSource(OtpVerificationProcessor.PACKAGE_WHATSAPP)
        )
        assertEquals(
            OtpVerificationProcessor.SOURCE_WHATSAPP_BUSINESS,
            OtpNotificationListenerService.resolveChannelSource(OtpVerificationProcessor.PACKAGE_WHATSAPP_BUSINESS)
        )
        assertEquals(
            OtpVerificationProcessor.SOURCE_TELEGRAM,
            OtpNotificationListenerService.resolveChannelSource(OtpVerificationProcessor.PACKAGE_TELEGRAM)
        )
        assertEquals(
            OtpVerificationProcessor.SOURCE_SMS_NOTIFICATION,
            OtpNotificationListenerService.resolveChannelSource("com.google.android.apps.messaging")
        )
        assertNull(OtpNotificationListenerService.resolveChannelSource("com.instagram.android"))

        assertTrue(OtpNotificationListenerService.isGroupConversation("Team (3 messages)", null, false, false))
        assertTrue(OtpNotificationListenerService.isGroupConversation("Alice @ Support", null, false, false))
        assertFalse(OtpNotificationListenerService.isGroupConversation("Alice", null, false, false))
        assertTrue(OtpNotificationListenerService.isSelfSent("You", null))
        assertTrue(OtpNotificationListenerService.isSelfSent("Alice", "me"))
        assertFalse(OtpNotificationListenerService.isSelfSent("Alice", "Alice"))
    }

    @Test
    fun webhookUrlValidationAndPayloadFormatting_areStrictAndClean() {
        assertTrue(OtpVerificationProcessor.isValidWebhookUrl("https://api.example.com/v1/otp/verify"))
        assertTrue(OtpVerificationProcessor.isValidWebhookUrl("http://192.168.1.10:8080/webhook"))
        assertFalse(OtpVerificationProcessor.isValidWebhookUrl(""))
        assertFalse(OtpVerificationProcessor.isValidWebhookUrl("   "))
        assertFalse(OtpVerificationProcessor.isValidWebhookUrl("ftp://example.com/hook"))
        assertFalse(OtpVerificationProcessor.isValidWebhookUrl("javascript:alert(1)"))

        val csv = SystemStatusHelper.buildVerificationLogsCsv(
            listOf(
                VerificationLogEntity(
                    id = 1L,
                    senderNumber = "+15550100000",
                    verificationCode = "OTP-849210",
                    messageText = "VERIFY OTP-849210",
                    source = OtpVerificationProcessor.SOURCE_TELEGRAM,
                    httpStatus = 200,
                    success = true,
                    responseSummary = "HTTP 200 • Verification confirmed"
                )
            )
        )
        assertTrue(csv.contains("Timestamp,Code,Sender,Channel,HTTP Status,Success,Response,Message"))
        assertTrue(csv.contains("OTP-849210"))
        assertTrue(csv.contains("Telegram"))
    }
}
