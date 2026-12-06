package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.prefs.GatewayPreferences
import com.example.service.OtpVerificationProcessor
import com.example.service.SystemStatusHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `read app name string from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("OTP Gateway", appName)
    }

    @Test
    fun `gateway preferences ship with zero hardcoded urls or secrets`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = GatewayPreferences(context)
        prefs.resetToDefaults()

        val defaults = prefs.currentSettings()
        assertTrue(defaults.isGatewayEnabled)
        assertTrue(defaults.keepAliveForegroundService)
        assertEquals("", defaults.webhookUrl)
        assertEquals("", defaults.webhookSecret)
        assertEquals("OTP", defaults.codePrefix)
        assertEquals(6, defaults.codeDigits)
    }

    @Test
    fun `gateway preferences persist api link and secret key and clear on reset`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = GatewayPreferences(context)
        prefs.updateSettings(
            webhookUrl = "https://api.example.com/verify",
            webhookSecret = "sample_token_value",
            codePrefix = "ver",
            codeDigits = 4
        )

        val saved = prefs.currentSettings()
        assertEquals("https://api.example.com/verify", saved.webhookUrl)
        assertEquals("sample_token_value", saved.webhookSecret)
        assertEquals("VER", saved.codePrefix)
        assertEquals(4, saved.codeDigits)

        prefs.resetToDefaults()
        val cleared = prefs.currentSettings()
        assertEquals("", cleared.webhookUrl)
        assertEquals("", cleared.webhookSecret)
    }

    @Test
    fun `webhook payload json includes sender code channel and message`() {
        val json = OtpVerificationProcessor.buildWebhookPayloadJson(
            sender = "+15550100000",
            code = "OTP-849210",
            message = "VERIFY OTP-849210",
            channel = OtpVerificationProcessor.SOURCE_WHATSAPP,
            timestampMs = 1_735_689_600_000L
        )
        assertTrue(json.contains("\"sender\":\"+15550100000\""))
        assertTrue(json.contains("\"code\":\"OTP-849210\""))
        assertTrue(json.contains("\"channel\":\"WHATSAPP\""))
        assertTrue(json.contains("\"timestamp\":1735689600000"))
    }

    @Test
    fun `save contact intent uses clean white label metadata`() {
        val intent = SystemStatusHelper.buildSaveContactIntent("+15550100000", "OTP-849210")
        assertEquals(
            "Verified via OTP Gateway (OTP-849210)",
            intent.getStringExtra(android.provider.ContactsContract.Intents.Insert.NOTES)
        )
    }
}
