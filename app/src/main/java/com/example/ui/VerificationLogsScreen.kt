package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.VerificationLogEntity
import com.example.data.prefs.GatewaySettings
import com.example.service.OtpVerificationProcessor
import com.example.service.SystemHealthStatus
import com.example.ui.theme.StatusWarningAmber

private enum class LogFilter(val label: String) {
    ALL("All"),
    VERIFIED("Verified"),
    FAILED("Failed"),
    SMS("SMS"),
    WHATSAPP("WhatsApp"),
    TELEGRAM("Telegram")
}

@Composable
fun VerificationLogsScreen(
    settings: GatewaySettings,
    systemHealth: SystemHealthStatus,
    logs: List<VerificationLogEntity>,
    verifiedTodayCount: Int,
    failedTodayCount: Int,
    totalLogsCount: Int,
    retryingLogId: Long?,
    sampleCode: String,
    onToggleGateway: (Boolean) -> Unit,
    onRetryLog: (VerificationLogEntity) -> Unit,
    onDeleteLog: (Long) -> Unit,
    onClearLogs: () -> Unit,
    onExportCsv: (List<VerificationLogEntity>) -> Unit,
    onSaveContact: (VerificationLogEntity) -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedFilter by remember { mutableStateOf(LogFilter.ALL) }
    var searchQuery by remember { mutableStateOf("") }

    val webhookConfigured = OtpVerificationProcessor.isValidWebhookUrl(settings.webhookUrl)
    val missingItems = remember(webhookConfigured, systemHealth) {
        buildList {
            if (!webhookConfigured) add("API Link")
            if (!systemHealth.notificationAccessGranted) add("Notification Listener")
            if (!systemHealth.allSmsPermissionsGranted) add("SMS Reader")
            if (!systemHealth.batteryUnrestricted) add("Unlimited Battery")
        }
    }

    val filteredLogs = remember(logs, selectedFilter, searchQuery) {
        val q = searchQuery.trim().lowercase()
        logs.filter { log ->
            val matchesFilter = when (selectedFilter) {
                LogFilter.ALL -> true
                LogFilter.VERIFIED -> log.success
                LogFilter.FAILED -> !log.success
                LogFilter.SMS -> log.source == OtpVerificationProcessor.SOURCE_SMS_RECEIVER ||
                    log.source == OtpVerificationProcessor.SOURCE_SMS_NOTIFICATION
                LogFilter.WHATSAPP -> log.source == OtpVerificationProcessor.SOURCE_WHATSAPP ||
                    log.source == OtpVerificationProcessor.SOURCE_WHATSAPP_BUSINESS
                LogFilter.TELEGRAM -> log.source == OtpVerificationProcessor.SOURCE_TELEGRAM
            }
            val matchesQuery = q.isEmpty() ||
                log.verificationCode.lowercase().contains(q) ||
                log.senderNumber.lowercase().contains(q) ||
                log.messageText.lowercase().contains(q) ||
                log.responseSummary.lowercase().contains(q)
            matchesFilter && matchesQuery
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            GatewayStatusBanner(
                isEnabled = settings.isGatewayEnabled,
                isFullyReady = missingItems.isEmpty(),
                sampleCode = sampleCode,
                verifiedToday = verifiedTodayCount,
                failedToday = failedTodayCount,
                totalLogs = totalLogsCount,
                onToggleGateway = onToggleGateway
            )
        }

        if (missingItems.isNotEmpty()) {
            item {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(MaterialTheme.shapes.medium)
                        .clickable(onClick = onOpenSettings)
                        .minimumInteractiveComponentSize()
                        .testTag("setup_required_banner"),
                    shape = MaterialTheme.shapes.medium,
                    color = StatusWarningAmber.copy(alpha = 0.13f),
                    border = BorderStroke(1.dp, StatusWarningAmber.copy(alpha = 0.45f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.WarningAmber,
                            contentDescription = null,
                            tint = StatusWarningAmber,
                            modifier = Modifier.size(20.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Setup Required (${missingItems.size} pending)",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Configure: ${missingItems.joinToString(", ")}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                            contentDescription = "Open Settings",
                            tint = StatusWarningAmber,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Verification Logs",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "SMS, WhatsApp, WA Business & Telegram OTP pushes",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (logs.isNotEmpty()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = { onExportCsv(filteredLogs.ifEmpty { logs }) },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("export_csv_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.FileDownload,
                                contentDescription = "Export logs as CSV",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                        IconButton(
                            onClick = onClearLogs,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("clear_logs_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.DeleteSweep,
                                contentDescription = "Clear all verification logs",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        if (logs.isNotEmpty()) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("Search code, sender, message, or response...") },
                        leadingIcon = {
                            Icon(imageVector = Icons.Filled.Search, contentDescription = null)
                        },
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(onClick = { searchQuery = "" }) {
                                    Icon(imageVector = Icons.Filled.Close, contentDescription = "Clear search")
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("logs_search_input")
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        LogFilter.entries.forEach { filter ->
                            FilterChip(
                                selected = selectedFilter == filter,
                                onClick = { selectedFilter = filter },
                                label = { Text(filter.label) },
                                modifier = Modifier.testTag("log_filter_${filter.name.lowercase()}")
                            )
                        }
                    }
                }
            }
        }

        if (filteredLogs.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Filled.Sms,
                    title = if (logs.isEmpty()) "No verification logs yet" else "No matching logs",
                    subtitle = if (logs.isEmpty()) {
                        "Incoming SMS, WhatsApp, WA Business, or Telegram codes like $sampleCode will automatically push to your Server API Link and appear here."
                    } else {
                        "Try clearing your search or switching the channel filter."
                    },
                    actionLabel = if (logs.isEmpty()) "Open Settings" else null,
                    onAction = if (logs.isEmpty()) onOpenSettings else null
                )
            }
        } else {
            items(filteredLogs, key = { it.id }) { log ->
                VerificationLogCard(
                    log = log,
                    isRetrying = retryingLogId == log.id,
                    onRetry = { onRetryLog(log) },
                    onSaveContact = { onSaveContact(log) },
                    onDelete = { onDeleteLog(log.id) }
                )
            }
        }

        item { Spacer(modifier = Modifier.height(12.dp)) }
    }
}

@Composable
private fun GatewayStatusBanner(
    isEnabled: Boolean,
    isFullyReady: Boolean,
    sampleCode: String,
    verifiedToday: Int,
    failedToday: Int,
    totalLogs: Int,
    onToggleGateway: (Boolean) -> Unit
) {
    val statusText = when {
        !isEnabled -> "PAUSED"
        isFullyReady -> "LISTENING 24/7"
        else -> "SETUP NEEDED"
    }
    val statusColor = when {
        !isEnabled -> Color(0xFF94A3B8)
        isFullyReady -> Color(0xFF4ADE80)
        else -> Color(0xFFFBBF24)
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.extraLarge)
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        Color(0xFF043427),
                        Color(0xFF064E3B),
                        Color(0xFF0A2E36)
                    )
                )
            )
            .padding(18.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = Color.White.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.22f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            StatusDot(color = statusColor)
                            Text(
                                text = statusText,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                        }
                    }

                    Text(
                        text = sampleCode,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFFFDE68A)
                    )
                }

                Switch(
                    checked = isEnabled,
                    onCheckedChange = onToggleGateway,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("master_gateway_switch"),
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color(0xFF043427),
                        checkedTrackColor = Color(0xFF5CE0B1),
                        uncheckedThumbColor = Color.White,
                        uncheckedTrackColor = Color.White.copy(alpha = 0.25f)
                    )
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "OTP Gateway",
                    style = MaterialTheme.typography.headlineSmall,
                    color = Color.White
                )
                Text(
                    text = "Read-Only Relay • SMS • WhatsApp • Telegram",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.82f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CompactStatPill("Verified", verifiedToday.toString(), Color(0xFF4ADE80), Modifier.weight(1f))
                CompactStatPill("Failed", failedToday.toString(), Color(0xFFFCA5A5), Modifier.weight(1f))
                CompactStatPill("Total", totalLogs.toString(), Color(0xFF93C5FD), Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun CompactStatPill(
    label: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = Color.White.copy(alpha = 0.11f)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = valueColor
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.78f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
