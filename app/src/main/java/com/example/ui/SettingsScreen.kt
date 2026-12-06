package com.example.ui

import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.SettingsApplications
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material.icons.filled.Tag
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.data.prefs.GatewayPreferences
import com.example.data.prefs.GatewaySettings
import com.example.service.OtpVerificationProcessor
import com.example.service.SystemHealthStatus
import com.example.ui.theme.StatusOnlineGreen
import com.example.ui.theme.StatusWarningAmber

@Composable
fun SettingsScreen(
    settings: GatewaySettings,
    systemHealth: SystemHealthStatus,
    isTestingWebhook: Boolean,
    onSaveSettings: (
        webhookUrl: String,
        webhookSecret: String,
        codePrefix: String,
        codeDigits: Int
    ) -> Unit,
    onToggleKeepAlive: (Boolean) -> Unit,
    onResetDefaults: () -> Unit,
    onSendTestWebhook: (
        webhookUrl: String,
        secretToken: String,
        codePrefix: String,
        codeDigits: Int
    ) -> Unit,
    onOpenNotificationAccess: () -> Unit,
    onRequestSmsPermissions: () -> Unit,
    onRequestUnrestrictedBattery: () -> Unit,
    onRequestPostNotifications: () -> Unit,
    onOpenAppInfoSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    var webhookUrl by remember { mutableStateOf(settings.webhookUrl) }
    var webhookSecret by remember { mutableStateOf(settings.webhookSecret) }
    var showWebhookSecret by remember { mutableStateOf(false) }
    var codePrefix by remember { mutableStateOf(settings.codePrefix) }
    var codeDigits by remember { mutableIntStateOf(settings.codeDigits) }

    LaunchedEffect(settings) {
        webhookUrl = settings.webhookUrl
        webhookSecret = settings.webhookSecret
        codePrefix = settings.codePrefix
        codeDigits = settings.codeDigits
    }

    val sampleCode = remember(codePrefix, codeDigits) {
        OtpVerificationProcessor.buildSampleCode(codePrefix, codeDigits)
    }
    val isInsecureHttp = webhookUrl.trim().startsWith("http://", ignoreCase = true)

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Column {
                Text(
                    text = "Settings",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "Server API link, secret key & 24/7 device permissions",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // 1. Server API Link & Secret Key (Core 2 inputs)
        item {
            SettingsCard(title = "1. Server API & Secret Key") {
                OutlinedTextField(
                    value = webhookUrl,
                    onValueChange = { webhookUrl = it },
                    label = { Text("Server API Link (Webhook URL)") },
                    placeholder = { Text("https://api.yourdomain.com/v1/otp/verify") },
                    supportingText = {
                        if (isInsecureHttp) {
                            Text(
                                text = "Use https:// in production so OTP tokens stay encrypted.",
                                color = StatusWarningAmber
                            )
                        } else {
                            Text("All SMS, WhatsApp & Telegram OTPs are pushed here via HTTP POST.")
                        }
                    },
                    leadingIcon = {
                        Icon(imageVector = Icons.Filled.Link, contentDescription = null)
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("webhook_url_input")
                )

                OutlinedTextField(
                    value = webhookSecret,
                    onValueChange = { webhookSecret = it },
                    label = { Text("Secret Key (Bearer Token)") },
                    placeholder = { Text("Enter your server secret key") },
                    supportingText = {
                        Text("Sent as Authorization: Bearer <secret>. Stored locally on this device only.")
                    },
                    leadingIcon = {
                        Icon(imageVector = Icons.Filled.Key, contentDescription = null)
                    },
                    trailingIcon = {
                        IconButton(onClick = { showWebhookSecret = !showWebhookSecret }) {
                            Icon(
                                imageVector = if (showWebhookSecret) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                contentDescription = if (showWebhookSecret) "Hide secret key" else "Show secret key"
                            )
                        }
                    },
                    visualTransformation = if (showWebhookSecret) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("webhook_secret_input")
                )

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "POST JSON Payload",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = """{"sender":"+15550100000","code":"$sampleCode","message":"VERIFY $sampleCode","channel":"WHATSAPP","timestamp":1735689600000}""",
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Button(
                    onClick = {
                        onSaveSettings(webhookUrl, webhookSecret, codePrefix, codeDigits)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("save_settings_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Save,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Save API Link & Secret Key")
                }

                OutlinedButton(
                    onClick = {
                        onSendTestWebhook(webhookUrl, webhookSecret, codePrefix, codeDigits)
                    },
                    enabled = !isTestingWebhook && webhookUrl.isNotBlank(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("test_webhook_button")
                ) {
                    if (isTestingWebhook) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Testing Server API...")
                    } else {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Send,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Test API Link ($sampleCode)")
                    }
                }
            }
        }

        // 2. All Required Device Permissions & Anti-Battery-Saver Protection
        item {
            SettingsCard(title = "2. Permissions & 24/7 Background Access") {
                PermissionRowItem(
                    icon = Icons.Filled.NotificationsActive,
                    title = "Notification Listener (WhatsApp, Telegram & SMS)",
                    subtitle = if (systemHealth.notificationAccessGranted) {
                        if (systemHealth.listenerServiceBound) {
                            "Granted • Active & reading notifications (read-only)"
                        } else {
                            "Granted • Ready to read incoming verification codes"
                        }
                    } else {
                        "Tap to allow reading WhatsApp, WA Business & Telegram OTPs"
                    },
                    isGranted = systemHealth.notificationAccessGranted,
                    onClick = onOpenNotificationAccess,
                    testTag = "perm_notification_listener"
                )

                PermissionRowItem(
                    icon = Icons.Filled.Sms,
                    title = "SMS Reader (RECEIVE_SMS & READ_SMS)",
                    subtitle = if (systemHealth.allSmsPermissionsGranted) {
                        "Granted • Direct background SMS capture active"
                    } else {
                        "Tap to grant SMS reading permission"
                    },
                    isGranted = systemHealth.allSmsPermissionsGranted,
                    onClick = onRequestSmsPermissions,
                    testTag = "perm_sms_reader"
                )

                PermissionRowItem(
                    icon = Icons.Filled.BatteryChargingFull,
                    title = "Battery Optimization (Unlimited / Unrestricted)",
                    subtitle = if (systemHealth.batteryUnrestricted) {
                        "Unrestricted • Battery saver will not stop OTP Gateway"
                    } else {
                        "Tap to allow unlimited background usage (disable battery saver limit)"
                    },
                    isGranted = systemHealth.batteryUnrestricted,
                    onClick = onRequestUnrestrictedBattery,
                    testTag = "perm_battery_unrestricted"
                )

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    PermissionRowItem(
                        icon = Icons.Filled.Shield,
                        title = "Background Service Notification (Android 13+)",
                        subtitle = if (systemHealth.postNotificationsGranted) {
                            "Granted • Persistent anti-kill status badge enabled"
                        } else {
                            "Allow notification permission so Android keeps the service alive"
                        },
                        isGranted = systemHealth.postNotificationsGranted,
                        onClick = onRequestPostNotifications,
                        testTag = "perm_post_notifications"
                    )
                }

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 10.dp)
                        ) {
                            Text(
                                text = "24/7 Keep-Alive Background Guard",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = if (systemHealth.keepAliveRunning) {
                                    "Running foreground service + Auto-Start on reboot"
                                } else {
                                    "Prevents battery saver & Doze from pausing background capture"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = settings.keepAliveForegroundService,
                            onCheckedChange = onToggleKeepAlive,
                            modifier = Modifier.testTag("toggle_keep_alive")
                        )
                    }
                }

                OutlinedButton(
                    onClick = onOpenAppInfoSettings,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("open_app_info_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.SettingsApplications,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Open App Battery & Auto-Start Info")
                }
            }
        }

        // 3. OTP Code Format & Reset
        item {
            SettingsCard(title = "3. OTP Code Format") {
                OutlinedTextField(
                    value = codePrefix,
                    onValueChange = { raw ->
                        codePrefix = raw.filter { it.isLetterOrDigit() }.uppercase().take(10)
                    },
                    label = { Text("Code Prefix (e.g. OTP, VER, AUTH)") },
                    placeholder = { Text("Leave blank for digits-only OTP") },
                    supportingText = {
                        Text("Matches $sampleCode (case-insensitive). Tap Save above after changing.")
                    },
                    leadingIcon = {
                        Icon(imageVector = Icons.Filled.Tag, contentDescription = null)
                    },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("code_prefix_input")
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GatewayPreferences.SUPPORTED_DIGIT_LENGTHS.forEach { length ->
                        FilterChip(
                            selected = codeDigits == length,
                            onClick = { codeDigits = length },
                            label = { Text("$length digits") },
                            modifier = Modifier.testTag("digits_chip_$length")
                        )
                    }
                }

                OutlinedButton(
                    onClick = onResetDefaults,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("reset_settings_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.RestartAlt,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Clear Saved Secrets & Reset Defaults")
                }
            }
        }

        item { Spacer(modifier = Modifier.height(12.dp)) }
    }
}

@Composable
private fun SettingsCard(
    title: String,
    content: @Composable () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            content()
        }
    }
}

@Composable
private fun PermissionRowItem(
    icon: ImageVector,
    title: String,
    subtitle: String,
    isGranted: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    val accent = if (isGranted) StatusOnlineGreen else StatusWarningAmber
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onClick)
            .minimumInteractiveComponentSize()
            .testTag(testTag),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = accent.copy(alpha = 0.14f)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier
                        .padding(8.dp)
                        .size(20.dp)
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Icon(
                imageVector = if (isGranted) Icons.Filled.CheckCircle else Icons.AutoMirrored.Filled.ArrowForward,
                contentDescription = if (isGranted) "Granted" else "Grant permission",
                tint = if (isGranted) StatusOnlineGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}
