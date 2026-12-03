package com.example.ui.screens

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.data.local.BoostSessionLogEntity
import com.example.data.model.ActiveGamingSession
import com.example.data.model.AppUpdateInfo
import com.example.data.model.DeviceFastfetchInfo
import com.example.data.model.GameSessionSummary
import com.example.data.model.RemoteNotice
import com.example.data.model.TelemetrySnapshot
import com.example.ui.components.LunTacticalCard
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.TelemetryNumberSmall
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
internal fun DashboardRemoteNoticeBanner(
    notice: RemoteNotice,
    onActionClick: (String) -> Unit,
    onDismiss: (String) -> Unit
) {
    val normalizedType = notice.type.lowercase(Locale.ROOT)
    val accentColor = when (normalizedType) {
        "update" -> Color(0xFFFF2E55)
        "maintenance" -> Color(0xFFFFB020)
        "tip" -> Color(0xFF00E676)
        else -> Color(0xFF00E5FF)
    }
    val badgeRes = when (normalizedType) {
        "update" -> R.string.notice_badge_update
        "maintenance" -> R.string.notice_badge_maintenance
        "tip" -> R.string.notice_badge_tip
        else -> R.string.notice_badge_announcement
    }
    val iconRes = when (normalizedType) {
        "update" -> R.drawable.ic_lun_update_download
        "maintenance" -> R.drawable.ic_lun_thermal_alert
        "tip" -> R.drawable.ic_lun_sparkle_history
        else -> R.drawable.ic_lun_bolt
    }

    LunTacticalCard(
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        accentColor = accentColor,
        active = true,
        chamferDp = 14.dp,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("remote_notice_card_${notice.id}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        shape = CutCornerShape(topStart = 6.dp, bottomEnd = 6.dp),
                        color = accentColor.copy(alpha = 0.18f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                painter = painterResource(id = iconRes),
                                contentDescription = null,
                                tint = accentColor,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = stringResource(badgeRes).uppercase(),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = accentColor,
                                letterSpacing = 0.8.sp
                            )
                        }
                    }

                    if (notice.title.isNotBlank()) {
                        Text(
                            text = notice.title,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                IconButton(
                    onClick = { onDismiss(notice.id) },
                    modifier = Modifier
                        .size(28.dp)
                        .testTag("dismiss_notice_button_${notice.id}")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = stringResource(R.string.notice_dismiss_desc),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            if (notice.message.isNotBlank()) {
                Text(
                    text = notice.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            val actionUrl = notice.actionUrl?.trim().orEmpty()
            if (actionUrl.isNotBlank()) {
                val actionLabel = notice.actionLabel?.takeIf { it.isNotBlank() }
                    ?: stringResource(R.string.notice_action_open_fallback)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    Button(
                        onClick = { onActionClick(actionUrl) },
                        shape = CutCornerShape(topStart = 10.dp, bottomEnd = 10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = accentColor,
                            contentColor = Color(0xFF0A0A10)
                        ),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        modifier = Modifier.testTag("notice_action_button_${notice.id}")
                    ) {
                        Text(
                            text = actionLabel.uppercase(),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun ForceUpdateRequiredDialog(
    updateInfo: AppUpdateInfo,
    onDownloadUpdate: () -> Unit
) {
    AlertDialog(
        onDismissRequest = { /* Mandatory force update cannot be dismissed */ },
        properties = DialogProperties(
            dismissOnBackPress = false,
            dismissOnClickOutside = false
        ),
        icon = {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CutCornerShape(topStart = 12.dp, bottomEnd = 12.dp))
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
                shape = CutCornerShape(topStart = 12.dp, bottomEnd = 12.dp),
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
internal fun DashboardUpdateBanner(
    availableUpdate: AppUpdateInfo?,
    onDismissUpdate: () -> Unit,
    onDownloadUpdate: () -> Unit
) {
    AnimatedVisibility(visible = availableUpdate != null) {
        val update = availableUpdate ?: return@AnimatedVisibility
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_lun_update_download),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.update_banner_title, update.latestVersion),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Text(
                        text = stringResource(R.string.update_banner_body, update.currentVersion),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                    )
                }
                TextButton(
                    onClick = onDismissUpdate,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = stringResource(R.string.update_dismiss_button),
                        style = MaterialTheme.typography.labelMedium
                    )
                }
                Button(
                    onClick = onDownloadUpdate,
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    modifier = Modifier.testTag("download_update_button")
                ) {
                    Text(
                        text = stringResource(R.string.update_download_button),
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }
        }
    }
}

@Composable
internal fun DashboardRestoreBanner(
    visible: Boolean,
    activeGamingSession: ActiveGamingSession?,
    onRestoreNormal: () -> Unit
) {
    AnimatedVisibility(visible = visible) {
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.secondaryContainer,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.secondary.copy(alpha = 0.18f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_lun_restore_normal),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.restore_banner_title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                    Text(
                        text = stringResource(
                            R.string.restore_banner_body,
                            activeGamingSession?.gameName?.ifBlank { "Gaming" }
                                ?: stringResource(R.string.focus_mode_title)
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f)
                    )
                }
                Button(
                    onClick = onRestoreNormal,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.secondary,
                        contentColor = MaterialTheme.colorScheme.onSecondary
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    modifier = Modifier.testTag("restore_normal_button")
                ) {
                    Text(
                        text = stringResource(R.string.restore_normal_button),
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }
        }
    }
}

@Composable
internal fun DashboardSessionSummaryBanner(
    lastSessionSummary: GameSessionSummary?,
    onDismissSessionSummary: () -> Unit
) {
    AnimatedVisibility(visible = lastSessionSummary != null) {
        val summary = lastSessionSummary ?: return@AnimatedVisibility
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.tertiaryContainer,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("session_summary_card")
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.tertiary.copy(alpha = 0.18f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_lun_timer_play),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.session_summary_title, summary.gameName),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onTertiaryContainer
                    )
                    Text(
                        text = stringResource(
                            R.string.session_summary_body,
                            summary.durationMinutes,
                            summary.startTempC,
                            summary.endTempC,
                            summary.batteryDrainPercent,
                            summary.ramFreedMb
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.88f)
                    )
                }
                TextButton(
                    onClick = onDismissSessionSummary,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    modifier = Modifier.testTag("dismiss_session_summary_button")
                ) {
                    Text(
                        text = stringResource(R.string.session_summary_dismiss),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onTertiaryContainer
                    )
                }
            }
        }
    }
}

@Composable
internal fun HeroInlineMetric(
    @DrawableRes iconRes: Int,
    label: String,
    value: String
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.85f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = painterResource(id = iconRes),
                contentDescription = label,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp)
            )
        }
        Column {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = value,
                style = TelemetryNumberSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2
            )
        }
    }
}

@Composable
internal fun QuickControlTile(
    title: String,
    subtitle: String,
    @DrawableRes iconRes: Int,
    active: Boolean,
    accentContainer: Color,
    onAccentContainer: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    LunTacticalCard(
        containerColor = if (active) accentContainer else MaterialTheme.colorScheme.surfaceContainerLow,
        accentColor = if (active) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
        active = active,
        chamferDp = 14.dp,
        onClick = onClick,
        modifier = modifier.heightIn(min = 148.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CutCornerShape(topStart = 10.dp, bottomEnd = 10.dp))
                        .background(
                            if (active) {
                                onAccentContainer.copy(alpha = 0.16f)
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHigh
                            }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(id = iconRes),
                        contentDescription = title,
                        tint = if (active) onAccentContainer else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                }

                Text(
                    text = if (active) "[ ON ]" else "[ OFF ]",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = if (active) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.outline
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = title.uppercase(),
                    style = MaterialTheme.typography.titleMedium,
                    color = if (active) onAccentContainer else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (active) {
                        onAccentContainer.copy(alpha = 0.85f)
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    minLines = 2,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
internal fun BoostLogRow(log: BoostSessionLogEntity) {
    val timeText = remember(log.timestamp) {
        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(log.timestamp))
    }

    LunTacticalCard(
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        accentColor = MaterialTheme.colorScheme.secondary,
        chamferDp = 10.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .background(MaterialTheme.colorScheme.secondaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_lun_sparkle_history),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Column {
                    Text(
                        text = log.triggerSource,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = stringResource(
                            R.string.boost_summary_format,
                            log.ramFreedMb,
                            log.cacheCleanedMb
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Text(
                text = timeText,
                style = TelemetryNumberSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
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
