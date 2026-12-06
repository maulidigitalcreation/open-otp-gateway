package com.example.data.prefs

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class GatewaySettings(
    val isGatewayEnabled: Boolean = true,
    val webhookUrl: String = "",
    val webhookSecret: String = "",
    val codePrefix: String = GatewayPreferences.DEFAULT_CODE_PREFIX,
    val codeDigits: Int = GatewayPreferences.DEFAULT_CODE_DIGITS,
    val keepAliveForegroundService: Boolean = true
)

class GatewayPreferences(context: Context) {
    private val prefs: SharedPreferences = context.applicationContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE
    )

    private val _settings = MutableStateFlow(readSettings())
    val settings: StateFlow<GatewaySettings> = _settings.asStateFlow()

    private val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        _settings.value = readSettings()
    }

    init {
        prefs.registerOnSharedPreferenceChangeListener(listener)
    }

    fun currentSettings(): GatewaySettings = readSettings()

    private fun readSettings(): GatewaySettings {
        val rawDigits = prefs.getInt(KEY_CODE_DIGITS, DEFAULT_CODE_DIGITS)
        val validDigits = if (rawDigits in SUPPORTED_DIGIT_LENGTHS) rawDigits else DEFAULT_CODE_DIGITS
        return GatewaySettings(
            isGatewayEnabled = prefs.getBoolean(KEY_GATEWAY_ENABLED, true),
            webhookUrl = prefs.getString(KEY_WEBHOOK_URL, "").orEmpty().trim(),
            webhookSecret = prefs.getString(KEY_WEBHOOK_SECRET, "").orEmpty().trim(),
            codePrefix = sanitizePrefix(
                prefs.getString(KEY_CODE_PREFIX, DEFAULT_CODE_PREFIX) ?: DEFAULT_CODE_PREFIX
            ),
            codeDigits = validDigits,
            keepAliveForegroundService = prefs.getBoolean(KEY_KEEP_ALIVE_FGS, true)
        )
    }

    fun setGatewayEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_GATEWAY_ENABLED, enabled).apply()
        _settings.value = readSettings()
    }

    fun setKeepAliveEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_KEEP_ALIVE_FGS, enabled).apply()
        _settings.value = readSettings()
    }

    fun updateSettings(
        webhookUrl: String,
        webhookSecret: String,
        codePrefix: String,
        codeDigits: Int
    ) {
        val cleanPrefix = sanitizePrefix(codePrefix)
        val cleanDigits = if (codeDigits in SUPPORTED_DIGIT_LENGTHS) codeDigits else DEFAULT_CODE_DIGITS
        prefs.edit()
            .putString(KEY_WEBHOOK_URL, webhookUrl.trim())
            .putString(KEY_WEBHOOK_SECRET, webhookSecret.trim())
            .putString(KEY_CODE_PREFIX, cleanPrefix)
            .putInt(KEY_CODE_DIGITS, cleanDigits)
            .apply()
        _settings.value = readSettings()
    }

    fun resetToDefaults() {
        prefs.edit().clear().apply()
        _settings.value = readSettings()
    }

    companion object {
        private const val PREFS_NAME = "otp_gateway_prefs"
        private const val KEY_GATEWAY_ENABLED = "gateway_enabled"
        private const val KEY_WEBHOOK_URL = "webhook_url"
        private const val KEY_WEBHOOK_SECRET = "webhook_secret"
        private const val KEY_CODE_PREFIX = "code_prefix"
        private const val KEY_CODE_DIGITS = "code_digits"
        private const val KEY_KEEP_ALIVE_FGS = "keep_alive_fgs"

        const val DEFAULT_CODE_PREFIX = "OTP"
        const val DEFAULT_CODE_DIGITS = 6
        val SUPPORTED_DIGIT_LENGTHS = listOf(4, 6, 8)

        fun sanitizePrefix(raw: String): String {
            return raw.trim()
                .filter { it.isLetterOrDigit() }
                .uppercase()
                .take(10)
        }
    }
}
