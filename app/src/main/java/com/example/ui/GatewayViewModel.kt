package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.GatewayRepository
import com.example.data.local.VerificationLogEntity
import com.example.data.prefs.GatewaySettings
import com.example.service.GatewayKeepAliveService
import com.example.service.OtpNotificationListenerService
import com.example.service.OtpVerificationProcessor
import com.example.service.SystemHealthStatus
import com.example.service.SystemStatusHelper
import com.example.service.WebhookOutcome
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class GatewayViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val repository = GatewayRepository.getInstance(appContext)

    val settings: StateFlow<GatewaySettings> = repository.settingsFlow

    val verificationLogs: StateFlow<List<VerificationLogEntity>> = repository.verificationLogsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val verifiedTodayCount: StateFlow<Int> = repository.observeVerifiedTodayCount()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    val failedTodayCount: StateFlow<Int> = repository.observeFailedTodayCount()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    val totalLogsCount: StateFlow<Int> = repository.totalLogsCountFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    private val _isTestingWebhook = MutableStateFlow(false)
    val isTestingWebhook: StateFlow<Boolean> = _isTestingWebhook.asStateFlow()

    private val _retryingLogId = MutableStateFlow<Long?>(null)
    val retryingLogId: StateFlow<Long?> = _retryingLogId.asStateFlow()

    private val _systemHealth = MutableStateFlow(
        SystemStatusHelper.checkHealth(
            appContext,
            OtpNotificationListenerService.isConnected.value,
            GatewayKeepAliveService.isRunning.value
        )
    )
    val systemHealth: StateFlow<SystemHealthStatus> = _systemHealth.asStateFlow()

    init {
        viewModelScope.launch {
            combine(
                OtpNotificationListenerService.isConnected,
                GatewayKeepAliveService.isRunning
            ) { bound, keepAlive -> bound to keepAlive }
                .collect { (bound, keepAlive) ->
                    _systemHealth.value = SystemStatusHelper.checkHealth(appContext, bound, keepAlive)
                }
        }
    }

    fun refreshSystemHealth() {
        _systemHealth.value = SystemStatusHelper.checkHealth(
            appContext,
            OtpNotificationListenerService.isConnected.value,
            GatewayKeepAliveService.isRunning.value
        )
        syncKeepAliveServiceState()
    }

    fun syncKeepAliveServiceState() {
        val current = settings.value
        if (current.isGatewayEnabled && current.keepAliveForegroundService) {
            if (!GatewayKeepAliveService.isRunning.value &&
                SystemStatusHelper.hasPostNotificationsPermission(appContext)
            ) {
                GatewayKeepAliveService.start(appContext)
            }
        } else if (GatewayKeepAliveService.isRunning.value) {
            GatewayKeepAliveService.stop(appContext)
        }
    }

    fun setGatewayEnabled(enabled: Boolean) {
        repository.preferences.setGatewayEnabled(enabled)
        syncKeepAliveServiceState()
    }

    fun setKeepAliveEnabled(enabled: Boolean) {
        repository.preferences.setKeepAliveEnabled(enabled)
        syncKeepAliveServiceState()
        _systemHealth.value = SystemStatusHelper.checkHealth(
            appContext,
            OtpNotificationListenerService.isConnected.value,
            GatewayKeepAliveService.isRunning.value
        )
    }

    fun saveSettings(
        webhookUrl: String,
        webhookSecret: String,
        codePrefix: String,
        codeDigits: Int
    ) {
        repository.preferences.updateSettings(
            webhookUrl = webhookUrl,
            webhookSecret = webhookSecret,
            codePrefix = codePrefix,
            codeDigits = codeDigits
        )
    }

    fun resetSettingsToDefaults() {
        repository.preferences.resetToDefaults()
        syncKeepAliveServiceState()
    }

    fun deleteLog(id: Long) {
        viewModelScope.launch {
            repository.deleteLog(id)
        }
    }

    fun clearLogs() {
        viewModelScope.launch {
            repository.clearLogs()
        }
    }

    fun sendTestWebhook(
        webhookUrl: String,
        secretToken: String,
        codePrefix: String,
        codeDigits: Int,
        onResult: (String) -> Unit
    ) {
        if (_isTestingWebhook.value) return
        viewModelScope.launch {
            _isTestingWebhook.value = true
            val sampleCode = OtpVerificationProcessor.buildSampleCode(codePrefix, codeDigits)
            val outcome = OtpVerificationProcessor.processIncomingMessage(
                context = appContext,
                senderNumber = "+15550100000",
                messageText = "VERIFY $sampleCode",
                source = OtpVerificationProcessor.SOURCE_MANUAL_TEST,
                bypassToggle = true,
                bypassDedup = true,
                overrideWebhookUrl = webhookUrl,
                overrideSecretToken = secretToken,
                overridePrefix = codePrefix,
                overrideDigits = codeDigits
            )
            when (outcome) {
                is WebhookOutcome.Completed -> {
                    onResult(
                        if (outcome.success) {
                            "API OK (${outcome.code}): ${outcome.summary}"
                        } else {
                            "API failed (${outcome.code}): ${outcome.summary}"
                        }
                    )
                }

                else -> onResult("Test API call did not run.")
            }
            _isTestingWebhook.value = false
        }
    }

    fun retryWebhookPush(log: VerificationLogEntity, onResult: (String) -> Unit) {
        if (_retryingLogId.value != null) return
        viewModelScope.launch {
            _retryingLogId.value = log.id
            val outcome = OtpVerificationProcessor.processIncomingMessage(
                context = appContext,
                senderNumber = log.senderNumber,
                messageText = log.messageText,
                source = log.source,
                bypassToggle = true,
                bypassDedup = true
            )
            when (outcome) {
                is WebhookOutcome.Completed -> {
                    onResult(
                        if (outcome.success) {
                            "Retry succeeded (${outcome.code}): ${outcome.summary}"
                        } else {
                            "Retry failed (${outcome.code}): ${outcome.summary}"
                        }
                    )
                }

                else -> onResult("Could not match code with current prefix/digit settings.")
            }
            _retryingLogId.value = null
        }
    }

    companion object {
        fun factory(application: Application): ViewModelProvider.Factory {
            return object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return GatewayViewModel(application) as T
                }
            }
        }
    }
}
