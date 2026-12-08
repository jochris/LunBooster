package com.jochris.lunbooster.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.jochris.lunbooster.R
import com.jochris.lunbooster.data.model.AppUpdateInfo
import com.jochris.lunbooster.data.model.DeviceFastfetchInfo
import com.jochris.lunbooster.data.model.TelemetrySnapshot
import com.jochris.lunbooster.ui.theme.JetBrainsMonoFontFamily

@Composable
internal fun ForceUpdateRequiredDialog(
    updateInfo: AppUpdateInfo,
    onDownloadUpdate: () -> Unit
) {
    AlertDialog(
        onDismissRequest = {  },
        properties = DialogProperties(
            dismissOnBackPress = false,
            dismissOnClickOutside = false
        ),
        icon = {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_lun_update_download),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(26.dp)
                )
            }
        },
        title = {
            Text(
                text = stringResource(R.string.force_update_title, updateInfo.latestVersion),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(
                        R.string.force_update_body,
                        updateInfo.currentVersion,
                        updateInfo.latestVersion
                    ),
                    style = MaterialTheme.typography.bodyMedium
                )
                if (updateInfo.releaseNotes.isNotBlank()) {
                    Text(
                        text = updateInfo.releaseNotes,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onDownloadUpdate,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("force_update_download_button")
            ) {
                Text(
                    text = "${stringResource(R.string.update_download_button).uppercase()} v${updateInfo.latestVersion}",
                    fontWeight = FontWeight.Bold
                )
            }
        }
    )
}

@Composable
internal fun FastfetchSpecsDialog(
    info: DeviceFastfetchInfo,
    telemetry: TelemetrySnapshot,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("fastfetch_dialog")
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(
                            Color(0xFFF28B9C),
                            Color(0xFFF3C77E),
                            Color(0xFF7AD6B4)
                        ).forEach { dotColor ->
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(dotColor)
                            )
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "fastfetch — ${info.userHost}",
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "  /\\\\_/\\\\\n ( o.o )\n  > ^ <\n [LUN OS]",
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                            lineHeight = 14.sp,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = info.userHost,
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "────────────────────",
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.outline
                            )
                            Text(
                                text = info.deviceModel,
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = info.osVersion,
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        val cpuDetail = if (telemetry.cpuFreqReadable) {
                            "${telemetry.cpuCores} cores (${info.cpuAbi}) @ ${telemetry.cpuCurrentMhz} / ${telemetry.cpuMaxMhz} MHz (${telemetry.cpuLoadPercent}%)"
                        } else {
                            "${telemetry.cpuCores} cores (${info.cpuAbi}) • ${stringResource(R.string.cpu_os_restricted)}"
                        }
                        val ramDetail = String.format(
                            "%.2f GB / %.2f GB (%.1f%%) • %d MB free",
                            telemetry.ramUsedMb / 1024f,
                            telemetry.ramTotalMb / 1024f,
                            telemetry.ramPercentExact,
                            telemetry.ramAvailableMb
                        )
                        val storagePercent = ((telemetry.storageUsedGb / telemetry.storageTotalGb) * 100f).coerceIn(0f, 100f)
                        val storageDetail = String.format(
                            "%.1f GB / %.1f GB (%.0f%%)",
                            telemetry.storageUsedGb,
                            telemetry.storageTotalGb,
                            storagePercent
                        )
                        val batteryDetail = buildString {
                            append("${telemetry.batteryPercent}% ")
                            append(
                                if (telemetry.isCharging) "(${stringResource(R.string.battery_charging)})"
                                else "(${stringResource(R.string.battery_discharging)})"
                            )
                            append(" • ${telemetry.batteryVoltageMv} mV")
                            if (telemetry.batteryPowerWatts > 0f) {
                                append(String.format(" • %.2f W", telemetry.batteryPowerWatts))
                            }
                        }
                        val thermalDetail = String.format(
                            "%.1f°C (%s)",
                            telemetry.temperatureCelsius,
                            telemetry.thermalLevel.name
                        )
                        val networkDetail = telemetry.pingMs?.let {
                            "${telemetry.networkType} • $it ms (1.1.1.1:443)"
                        } ?: "${telemetry.networkType} (${stringResource(R.string.ping_offline)})"

                        val appRamDetail = String.format(
                            "%.1f MB PSS • Cache %.2f MB",
                            telemetry.selfRamMb,
                            telemetry.appCacheMb
                        )

                        FastfetchRow(stringResource(R.string.fastfetch_device), info.deviceModel)
                        FastfetchRow(stringResource(R.string.fastfetch_os), info.osVersion)
                        FastfetchRow(stringResource(R.string.fastfetch_kernel), info.kernelVersion)
                        FastfetchRow(stringResource(R.string.fastfetch_uptime), info.uptimeFormatted)
                        FastfetchRow(stringResource(R.string.fastfetch_soc), info.socHardware)
                        FastfetchRow(stringResource(R.string.fastfetch_cpu), cpuDetail)
                        FastfetchRow(stringResource(R.string.fastfetch_display), info.displaySpec)
                        FastfetchRow(stringResource(R.string.fastfetch_memory), ramDetail)
                        FastfetchRow(stringResource(R.string.fastfetch_storage), storageDetail)
                        FastfetchRow(stringResource(R.string.fastfetch_battery), batteryDetail)
                        FastfetchRow(stringResource(R.string.fastfetch_thermal), thermalDetail)
                        FastfetchRow(stringResource(R.string.fastfetch_network), networkDetail)
                        FastfetchRow(stringResource(R.string.fastfetch_app_ram), appRamDetail)
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        listOf(
                            Color(0xFF7461E4),
                            Color(0xFF33A982),
                            Color(0xFFD9648B),
                            Color(0xFF4F8FD9),
                            Color(0xFFE29368),
                            Color(0xFF8CE3C2)
                        ).forEach { swatch ->
                            Box(
                                modifier = Modifier
                                    .size(width = 16.dp, height = 10.dp)
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(swatch)
                            )
                        }
                    }

                    FilledTonalButton(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                        modifier = Modifier.testTag("close_fastfetch_button")
                    ) {
                        Text(stringResource(R.string.fastfetch_close))
                    }
                }
            }
        }
    }
}

@Composable
private fun FastfetchRow(
    keyLabel: String,
    valueText: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = "$keyLabel:",
            fontFamily = JetBrainsMonoFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 11.sp,
            lineHeight = 15.sp,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.width(102.dp)
        )
        Text(
            text = valueText,
            fontFamily = JetBrainsMonoFontFamily,
            fontWeight = FontWeight.Normal,
            fontSize = 11.sp,
            lineHeight = 15.sp,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
    }
}

