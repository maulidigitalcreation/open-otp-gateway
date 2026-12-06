package com.example.service

import android.Manifest
import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.ContactsContract
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.example.data.local.VerificationLogEntity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class SystemHealthStatus(
    val notificationAccessGranted: Boolean = false,
    val smsReceiveGranted: Boolean = false,
    val smsReadGranted: Boolean = false,
    val batteryUnrestricted: Boolean = false,
    val postNotificationsGranted: Boolean = true,
    val listenerServiceBound: Boolean = false,
    val keepAliveRunning: Boolean = false
) {
    val allSmsPermissionsGranted: Boolean
        get() = smsReceiveGranted && smsReadGranted

    val allCorePermissionsReady: Boolean
        get() = notificationAccessGranted && allSmsPermissionsGranted && batteryUnrestricted && postNotificationsGranted
}

object SystemStatusHelper {

    fun checkHealth(
        context: Context,
        listenerBound: Boolean,
        keepAliveRunning: Boolean
    ): SystemHealthStatus {
        return SystemHealthStatus(
            notificationAccessGranted = isNotificationListenerEnabled(context),
            smsReceiveGranted = hasPermission(context, Manifest.permission.RECEIVE_SMS),
            smsReadGranted = hasPermission(context, Manifest.permission.READ_SMS),
            batteryUnrestricted = isBatteryOptimizationIgnored(context),
            postNotificationsGranted = hasPostNotificationsPermission(context),
            listenerServiceBound = listenerBound,
            keepAliveRunning = keepAliveRunning
        )
    }

    private fun hasPermission(context: Context, permission: String): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            permission
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun hasPostNotificationsPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            hasPermission(context, Manifest.permission.POST_NOTIFICATIONS)
        } else {
            true
        }
    }

    fun isNotificationListenerEnabled(context: Context): Boolean {
        val flat = Settings.Secure.getString(
            context.contentResolver,
            "enabled_notification_listeners"
        ) ?: return false
        val expectedComponent = ComponentName(
            context,
            OtpNotificationListenerService::class.java
        ).flattenToString()
        return flat.split(":").any { entry ->
            entry.equals(expectedComponent, ignoreCase = true) ||
                entry.contains(context.packageName, ignoreCase = true)
        }
    }

    fun isBatteryOptimizationIgnored(context: Context): Boolean {
        val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
            ?: return false
        return powerManager.isIgnoringBatteryOptimizations(context.packageName)
    }

    fun openNotificationListenerSettings(context: Context) {
        val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }

    /**
     * Prompts the direct system dialog to exempt OTP Gateway from battery optimizations
     * (unlimited background usage), falling back to Battery Optimization settings or App Info.
     */
    @SuppressLint("BatteryLife")
    fun requestUnrestrictedBattery(context: Context) {
        val directIntent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
            data = Uri.parse("package:${context.packageName}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val launched = runCatching {
            context.startActivity(directIntent)
            true
        }.getOrDefault(false)

        if (!launched) {
            val fallback = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val fallbackLaunched = runCatching {
                context.startActivity(fallback)
                true
            }.getOrDefault(false)
            if (!fallbackLaunched) {
                openAppDetailsSettings(context)
            }
        }
    }

    fun openAppDetailsSettings(context: Context) {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.parse("package:${context.packageName}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }

    fun buildVerificationLogsCsv(logs: List<VerificationLogEntity>): String {
        val dateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
        fun esc(value: String): String = "\"${value.replace("\"", "\"\"").replace("\n", " ")}\""

        return buildString {
            append("Timestamp,Code,Sender,Channel,HTTP Status,Success,Response,Message\n")
            logs.forEach { log ->
                val date = dateFormat.format(Date(log.timestamp))
                append(
                    listOf(
                        esc(date),
                        esc(log.verificationCode),
                        esc(log.senderNumber),
                        esc(OtpVerificationProcessor.sourceDisplayLabel(log.source)),
                        esc(log.httpStatus.toString()),
                        esc(if (log.success) "Success" else "Failed"),
                        esc(log.responseSummary),
                        esc(log.messageText)
                    ).joinToString(",")
                )
                append("\n")
            }
        }
    }

    fun launchCsvExport(context: Context, logs: List<VerificationLogEntity>): Boolean {
        val csv = buildVerificationLogsCsv(logs)
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/csv"
            putExtra(Intent.EXTRA_SUBJECT, "OTP Gateway Verification Logs")
            putExtra(Intent.EXTRA_TEXT, csv)
        }
        val chooser = Intent.createChooser(sendIntent, "Export Verification Logs (CSV)").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(chooser)
            true
        }.getOrDefault(false)
    }

    fun buildSaveContactIntent(senderNumber: String, verificationCode: String): Intent {
        val trimmed = senderNumber.trim()
        val hasPhoneDigits = trimmed.count { it.isDigit() } >= 7
        return Intent(ContactsContract.Intents.Insert.ACTION).apply {
            type = ContactsContract.RawContacts.CONTENT_TYPE
            if (hasPhoneDigits) {
                putExtra(ContactsContract.Intents.Insert.PHONE, trimmed)
                putExtra(ContactsContract.Intents.Insert.NAME, "Verified ($verificationCode)")
            } else {
                putExtra(ContactsContract.Intents.Insert.NAME, trimmed.ifEmpty { "Verified ($verificationCode)" })
            }
            putExtra(
                ContactsContract.Intents.Insert.NOTES,
                "Verified via OTP Gateway ($verificationCode)"
            )
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun launchSaveContact(
        context: Context,
        senderNumber: String,
        verificationCode: String
    ): Boolean {
        val intent = buildSaveContactIntent(senderNumber, verificationCode)
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }
}
