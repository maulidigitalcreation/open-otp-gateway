package com.example

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.service.OtpVerificationProcessor
import com.example.service.SystemStatusHelper
import com.example.ui.GatewayViewModel
import com.example.ui.SettingsScreen
import com.example.ui.VerificationLogsScreen
import com.example.ui.theme.OtpGatewayTheme
import kotlinx.coroutines.launch

enum class GatewayDestination(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    LOGS("logs", "Logs", Icons.Filled.ReceiptLong, Icons.Outlined.ReceiptLong),
    SETTINGS("settings", "Settings", Icons.Filled.Settings, Icons.Outlined.Settings)
}

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            OtpGatewayTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    OtpGatewayApp()
                }
            }
        }
    }
}

@Composable
private fun OtpGatewayApp() {
    val context = LocalContext.current
    val application = context.applicationContext as android.app.Application
    val viewModel: GatewayViewModel = viewModel(factory = GatewayViewModel.factory(application))

    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val systemHealth by viewModel.systemHealth.collectAsStateWithLifecycle()
    val verificationLogs by viewModel.verificationLogs.collectAsStateWithLifecycle()
    val verifiedTodayCount by viewModel.verifiedTodayCount.collectAsStateWithLifecycle()
    val failedTodayCount by viewModel.failedTodayCount.collectAsStateWithLifecycle()
    val totalLogsCount by viewModel.totalLogsCount.collectAsStateWithLifecycle()
    val isTestingWebhook by viewModel.isTestingWebhook.collectAsStateWithLifecycle()
    val retryingLogId by viewModel.retryingLogId.collectAsStateWithLifecycle()

    var currentDestination by rememberSaveable { mutableStateOf(GatewayDestination.LOGS) }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.refreshSystemHealth()
    }

    BackHandler(enabled = currentDestination != GatewayDestination.LOGS) {
        currentDestination = GatewayDestination.LOGS
    }

    val smsPermissionsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        viewModel.refreshSystemHealth()
        val allGranted = results.values.all { it }
        scope.launch {
            snackbarHostState.showSnackbar(
                if (allGranted) {
                    "SMS Reader permissions granted!"
                } else {
                    "SMS permissions partially denied. Enable SMS in App Info for direct reading."
                }
            )
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.refreshSystemHealth()
        scope.launch {
            snackbarHostState.showSnackbar(
                if (granted) {
                    "Background Keep-Alive notification enabled."
                } else {
                    "Notification permission denied. Enable it in App Info for 24/7 foreground protection."
                }
            )
        }
    }

    val requestSmsPermissions: () -> Unit = {
        smsPermissionsLauncher.launch(
            arrayOf(
                Manifest.permission.RECEIVE_SMS,
                Manifest.permission.READ_SMS
            )
        )
    }

    val requestPostNotifications: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            viewModel.refreshSystemHealth()
        }
    }

    val sampleCode = remember(settings.codePrefix, settings.codeDigits) {
        OtpVerificationProcessor.buildSampleCode(settings.codePrefix, settings.codeDigits)
    }

    val settingsNeedsAttention = !OtpVerificationProcessor.isValidWebhookUrl(settings.webhookUrl) ||
        !systemHealth.allCorePermissionsReady

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavigationRail = maxWidth >= 680.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                if (!useNavigationRail) {
                    NavigationBar {
                        GatewayDestination.entries.forEach { destination ->
                            val selected = currentDestination == destination
                            NavigationBarItem(
                                selected = selected,
                                onClick = { currentDestination = destination },
                                icon = {
                                    DestinationIcon(
                                        destination = destination,
                                        selected = selected,
                                        failedCount = failedTodayCount,
                                        settingsNeedsAttention = settingsNeedsAttention
                                    )
                                },
                                label = { Text(destination.label) },
                                modifier = Modifier.testTag("nav_${destination.route}")
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useNavigationRail) {
                    NavigationRail {
                        GatewayDestination.entries.forEach { destination ->
                            val selected = currentDestination == destination
                            NavigationRailItem(
                                selected = selected,
                                onClick = { currentDestination = destination },
                                icon = {
                                    DestinationIcon(
                                        destination = destination,
                                        selected = selected,
                                        failedCount = failedTodayCount,
                                        settingsNeedsAttention = settingsNeedsAttention
                                    )
                                },
                                label = { Text(destination.label) },
                                modifier = Modifier.testTag("nav_${destination.route}")
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.TopCenter
                ) {
                    val contentModifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 760.dp)

                    when (currentDestination) {
                        GatewayDestination.LOGS -> {
                            VerificationLogsScreen(
                                settings = settings,
                                systemHealth = systemHealth,
                                logs = verificationLogs,
                                verifiedTodayCount = verifiedTodayCount,
                                failedTodayCount = failedTodayCount,
                                totalLogsCount = totalLogsCount,
                                retryingLogId = retryingLogId,
                                sampleCode = sampleCode,
                                onToggleGateway = { enabled ->
                                    viewModel.setGatewayEnabled(enabled)
                                    scope.launch {
                                        snackbarHostState.showSnackbar(
                                            if (enabled) "OTP Gateway active." else "OTP Gateway paused."
                                        )
                                    }
                                },
                                onRetryLog = { log ->
                                    viewModel.retryWebhookPush(log) { msg ->
                                        scope.launch { snackbarHostState.showSnackbar(msg) }
                                    }
                                },
                                onDeleteLog = { id -> viewModel.deleteLog(id) },
                                onClearLogs = {
                                    viewModel.clearLogs()
                                    scope.launch {
                                        snackbarHostState.showSnackbar("Verification logs cleared.")
                                    }
                                },
                                onExportCsv = { list ->
                                    val launched = SystemStatusHelper.launchCsvExport(context, list)
                                    if (!launched) {
                                        scope.launch {
                                            snackbarHostState.showSnackbar("Unable to open CSV share sheet.")
                                        }
                                    }
                                },
                                onSaveContact = { log ->
                                    val launched = SystemStatusHelper.launchSaveContact(
                                        context = context,
                                        senderNumber = log.senderNumber,
                                        verificationCode = log.verificationCode
                                    )
                                    if (!launched) {
                                        scope.launch {
                                            snackbarHostState.showSnackbar("No Contacts app available.")
                                        }
                                    }
                                },
                                onOpenSettings = { currentDestination = GatewayDestination.SETTINGS },
                                modifier = contentModifier
                            )
                        }

                        GatewayDestination.SETTINGS -> {
                            SettingsScreen(
                                settings = settings,
                                systemHealth = systemHealth,
                                isTestingWebhook = isTestingWebhook,
                                onSaveSettings = { url, secret, prefix, digits ->
                                    viewModel.saveSettings(
                                        webhookUrl = url,
                                        webhookSecret = secret,
                                        codePrefix = prefix,
                                        codeDigits = digits
                                    )
                                    scope.launch {
                                        snackbarHostState.showSnackbar("API Link & Secret Key saved locally.")
                                    }
                                },
                                onToggleKeepAlive = { enabled ->
                                    if (enabled && !SystemStatusHelper.hasPostNotificationsPermission(context)) {
                                        requestPostNotifications()
                                    }
                                    viewModel.setKeepAliveEnabled(enabled)
                                    scope.launch {
                                        snackbarHostState.showSnackbar(
                                            if (enabled) {
                                                "24/7 Keep-Alive background guard enabled."
                                            } else {
                                                "Keep-Alive background guard disabled."
                                            }
                                        )
                                    }
                                },
                                onResetDefaults = {
                                    viewModel.resetSettingsToDefaults()
                                    scope.launch {
                                        snackbarHostState.showSnackbar("Secrets cleared and defaults restored.")
                                    }
                                },
                                onSendTestWebhook = { url, secret, prefix, digits ->
                                    viewModel.sendTestWebhook(url, secret, prefix, digits) { msg ->
                                        scope.launch { snackbarHostState.showSnackbar(msg) }
                                    }
                                },
                                onOpenNotificationAccess = {
                                    SystemStatusHelper.openNotificationListenerSettings(context)
                                },
                                onRequestSmsPermissions = requestSmsPermissions,
                                onRequestUnrestrictedBattery = {
                                    SystemStatusHelper.requestUnrestrictedBattery(context)
                                },
                                onRequestPostNotifications = requestPostNotifications,
                                onOpenAppInfoSettings = {
                                    SystemStatusHelper.openAppDetailsSettings(context)
                                },
                                modifier = contentModifier
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DestinationIcon(
    destination: GatewayDestination,
    selected: Boolean,
    failedCount: Int,
    settingsNeedsAttention: Boolean
) {
    val icon = if (selected) destination.selectedIcon else destination.unselectedIcon
    when {
        destination == GatewayDestination.LOGS && failedCount > 0 -> {
            BadgedBox(
                badge = {
                    Badge {
                        Text(if (failedCount > 99) "99+" else failedCount.toString())
                    }
                }
            ) {
                Icon(imageVector = icon, contentDescription = destination.label)
            }
        }

        destination == GatewayDestination.SETTINGS && settingsNeedsAttention -> {
            BadgedBox(badge = { Badge() }) {
                Icon(imageVector = icon, contentDescription = destination.label)
            }
        }

        else -> {
            Icon(imageVector = icon, contentDescription = destination.label)
        }
    }
}
