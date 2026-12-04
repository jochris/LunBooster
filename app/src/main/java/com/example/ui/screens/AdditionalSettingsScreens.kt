package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.model.AdbConnectionStatus
import com.example.data.model.AdbEngineRuntimeState
import com.example.data.model.UserPreferences
import com.example.ui.components.LunTacticalCard
import com.example.ui.components.PastelSectionHeader

@Composable
fun AdditionalSettingsGatewayCard(
    preferences: UserPreferences,
    adbState: AdbEngineRuntimeState,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isConnected = preferences.adbPaired || adbState.status == AdbConnectionStatus.CONNECTED_READY
    val activeModuleCount = listOf(
        preferences.adbForceStopBackground,
        preferences.adbGameModePerformance,
        preferences.adbTrimSystemCache,
        preferences.adbCompileSpeedProfile
    ).count { it }

    val statusColor = if (isConnected) Color(0xFF00F59B) else MaterialTheme.colorScheme.primary
    val statusLabel = if (isConnected) {
        stringResource(R.string.adb_badge_connected)
    } else {
        stringResource(R.string.adb_badge_standby)
    }

    LunTacticalCard(
        modifier = modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .testTag("open_additional_settings_card"),
        accentColor = statusColor,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(CutCornerShape(topStart = 10.dp, bottomEnd = 10.dp))
                    .background(statusColor.copy(alpha = 0.16f))
                    .border(
                        width = 1.dp,
                        color = statusColor.copy(alpha = 0.55f),
                        shape = CutCornerShape(topStart = 10.dp, bottomEnd = 10.dp)
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.Terminal,
                    contentDescription = null,
                    tint = statusColor,
                    modifier = Modifier.size(22.dp)
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = stringResource(R.string.additional_settings_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Surface(
                        color = statusColor.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = statusLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = statusColor,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                }
                Text(
                    text = stringResource(R.string.additional_settings_card_desc, activeModuleCount),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = stringResource(R.string.additional_settings_title),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(24.dp)
            )
        }
    }
}

@Composable
fun AdditionalSettingsScreen(
    preferences: UserPreferences,
    adbState: AdbEngineRuntimeState,
    onNavigateBack: () -> Unit,
    onOpenAdbAdvanced: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onNavigateBack)

    val isConnected = preferences.adbPaired || adbState.status == AdbConnectionStatus.CONNECTED_READY
    val activeModuleCount = listOf(
        preferences.adbForceStopBackground,
        preferences.adbGameModePerformance,
        preferences.adbTrimSystemCache,
        preferences.adbCompileSpeedProfile
    ).count { it }
    val statusColor = when {
        isConnected -> Color(0xFF00F59B)
        adbState.status == AdbConnectionStatus.WAITING_PAIRING ||
            adbState.status == AdbConnectionStatus.PAIRING_IN_PROGRESS -> Color(0xFF00E5FF)
        else -> MaterialTheme.colorScheme.primary
    }
    val statusText = when {
        isConnected -> stringResource(R.string.adb_status_connected_badge)
        adbState.status == AdbConnectionStatus.WAITING_PAIRING -> stringResource(R.string.adb_status_waiting_badge)
        adbState.status == AdbConnectionStatus.PAIRING_IN_PROGRESS -> stringResource(R.string.adb_status_pairing_badge)
        else -> stringResource(R.string.adb_status_disconnected_badge)
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 640.dp),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    IconButton(
                        onClick = onNavigateBack,
                        modifier = Modifier
                            .size(42.dp)
                            .clip(CutCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            .testTag("additional_settings_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.nav_back_desc),
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Column {
                        Text(
                            text = "[ ADVANCED CONFIG // TACTICAL EXTENSION ]",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = stringResource(R.string.additional_settings_title).uppercase(),
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
            }

            item {
                Text(
                    text = stringResource(R.string.additional_settings_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            item {
                PastelSectionHeader(title = stringResource(R.string.section_adb_advanced))
            }

            item {
                LunTacticalCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenAdbAdvanced() }
                        .testTag("open_adb_advanced_screen_card"),
                    accentColor = statusColor,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(50.dp)
                                    .clip(CutCornerShape(topStart = 12.dp, bottomEnd = 12.dp))
                                    .background(statusColor.copy(alpha = 0.16f))
                                    .border(
                                        width = 1.dp,
                                        color = statusColor.copy(alpha = 0.6f),
                                        shape = CutCornerShape(topStart = 12.dp, bottomEnd = 12.dp)
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Terminal,
                                    contentDescription = null,
                                    tint = statusColor,
                                    modifier = Modifier.size(24.dp)
                                )
                            }

                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.adb_advanced_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = stringResource(R.string.adb_advanced_gateway_desc),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = stringResource(R.string.adb_advanced_title),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(26.dp)
                            )
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(statusColor)
                                )
                                Text(
                                    text = statusText,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = statusColor,
                                    fontWeight = FontWeight.Bold
                                )
                            }

                            Text(
                                text = stringResource(R.string.adb_active_modules_summary, activeModuleCount),
                                style = MaterialTheme.typography.labelMedium,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AdbAdvancedSettingsScreen(
    preferences: UserPreferences,
    adbState: AdbEngineRuntimeState,
    onNavigateBack: () -> Unit,
    onStartPortDiscovery: () -> Unit,
    onStopPortDiscovery: () -> Unit,
    onStartNotificationPairing: () -> Unit,
    onCancelPairing: () -> Unit,
    onSubmitManualPairing: (String, Int, Int) -> Unit,
    onDisconnectAdb: () -> Unit,
    onRunOnDemandAdbNow: () -> Unit,
    onToggleAdbEngineEnabled: (Boolean) -> Unit,
    onToggleForceStopBackground: (Boolean) -> Unit,
    onToggleGameModePerformance: (Boolean) -> Unit,
    onToggleTrimSystemCache: (Boolean) -> Unit,
    onToggleCompileSpeedProfile: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onNavigateBack)

    DisposableEffect(Unit) {
        onStartPortDiscovery()
        onDispose {
            onStopPortDiscovery()
        }
    }

    var showManualFallback by rememberSaveable { mutableStateOf(false) }
    var manualCode by rememberSaveable { mutableStateOf("") }
    var manualPairingPort by rememberSaveable(adbState.detectedPairingPort) {
        mutableStateOf(
            if (adbState.detectedPairingPort > 0) adbState.detectedPairingPort.toString() else ""
        )
    }
    var manualConnectPort by rememberSaveable(adbState.detectedConnectPort, preferences.adbLastConnectPort) {
        mutableStateOf(
            when {
                adbState.detectedConnectPort > 0 -> adbState.detectedConnectPort.toString()
                preferences.adbLastConnectPort > 0 -> preferences.adbLastConnectPort.toString()
                else -> "5555"
            }
        )
    }

    val isConnected = preferences.adbPaired || adbState.status == AdbConnectionStatus.CONNECTED_READY
    val isWaitingPairing = adbState.status == AdbConnectionStatus.WAITING_PAIRING ||
        adbState.status == AdbConnectionStatus.PAIRING_IN_PROGRESS
    val isExecuting = adbState.status == AdbConnectionStatus.EXECUTING

    val statusColor = when {
        isExecuting -> Color(0xFFFFD166)
        isConnected -> Color(0xFF00F59B)
        isWaitingPairing -> Color(0xFF00E5FF)
        else -> MaterialTheme.colorScheme.primary
    }

    val statusTitle = when {
        isExecuting -> stringResource(R.string.adb_state_executing_title)
        isConnected -> stringResource(R.string.adb_state_connected_title)
        adbState.status == AdbConnectionStatus.PAIRING_IN_PROGRESS ->
            stringResource(R.string.adb_state_pairing_progress_title)
        isWaitingPairing -> stringResource(R.string.adb_state_waiting_title)
        else -> stringResource(R.string.adb_state_disconnected_title)
    }

    val statusSubtext = adbState.statusDetail.ifBlank {
        if (isConnected) {
            stringResource(R.string.adb_status_ready_sleep_detail)
        } else {
            stringResource(R.string.adb_state_disconnected_subtitle)
        }
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 640.dp),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    IconButton(
                        onClick = onNavigateBack,
                        modifier = Modifier
                            .size(42.dp)
                            .clip(CutCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            .testTag("adb_advanced_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.nav_back_desc),
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Column {
                        Text(
                            text = "[ ON-DEMAND ENGINE // LOCAL WIRELESS ADB ]",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = stringResource(R.string.adb_advanced_title).uppercase(),
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
            }

            item {
                Text(
                    text = stringResource(R.string.adb_advanced_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // 1. Connection & Notification Pairing Console
            item {
                LunTacticalCard(
                    modifier = Modifier.fillMaxWidth(),
                    accentColor = statusColor,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(46.dp)
                                    .clip(CutCornerShape(topStart = 10.dp, bottomEnd = 10.dp))
                                    .background(statusColor.copy(alpha = 0.16f))
                                    .border(
                                        width = 1.dp,
                                        color = statusColor.copy(alpha = 0.6f),
                                        shape = CutCornerShape(topStart = 10.dp, bottomEnd = 10.dp)
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (isConnected) Icons.Filled.CheckCircle else Icons.Filled.WifiTethering,
                                    contentDescription = null,
                                    tint = statusColor,
                                    modifier = Modifier.size(24.dp)
                                )
                            }

                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = statusTitle,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = statusColor,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = statusSubtext,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        // Port Telemetry & Zero-Daemon Pill
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.55f),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                val pairingPortText = if (adbState.detectedPairingPort > 0) {
                                    adbState.detectedPairingPort.toString()
                                } else {
                                    stringResource(R.string.adb_port_auto_label)
                                }
                                val connectPortVal = if (adbState.detectedConnectPort > 0) {
                                    adbState.detectedConnectPort
                                } else {
                                    preferences.adbLastConnectPort
                                }
                                Text(
                                    text = stringResource(
                                        R.string.adb_port_telemetry_format,
                                        pairingPortText,
                                        connectPortVal
                                    ),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontFamily = FontFamily.Monospace,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Surface(
                                    color = Color(0xFF00F59B).copy(alpha = 0.16f),
                                    shape = RoundedCornerShape(6.dp)
                                ) {
                                    Text(
                                        text = stringResource(R.string.adb_zero_load_pill),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color(0xFF00F59B),
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                    )
                                }
                            }
                        }

                        // 3-Step Guide Box
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.65f),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.adb_guide_header),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = stringResource(R.string.adb_guide_step_1),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = stringResource(R.string.adb_guide_step_2),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = stringResource(R.string.adb_guide_step_3),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        // Primary Notification Pairing Button
                        Button(
                            onClick = onStartNotificationPairing,
                            shape = CutCornerShape(topStart = 10.dp, bottomEnd = 10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("start_adb_notification_pairing_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.NotificationsActive,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.adb_start_notif_pairing_btn),
                                fontWeight = FontWeight.Bold
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilledTonalButton(
                                onClick = { showManualFallback = !showManualFallback },
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("toggle_manual_adb_fallback_button")
                            ) {
                                Text(
                                    text = stringResource(R.string.adb_manual_fallback_toggle),
                                    style = MaterialTheme.typography.labelMedium
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Icon(
                                    imageVector = if (showManualFallback) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                            }

                            if (isWaitingPairing) {
                                OutlinedButton(
                                    onClick = onCancelPairing,
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Text(stringResource(R.string.adb_notif_action_cancel))
                                }
                            } else if (isConnected) {
                                OutlinedButton(
                                    onClick = onDisconnectAdb,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.testTag("disconnect_adb_button")
                                ) {
                                    Text(stringResource(R.string.adb_disconnect_btn))
                                }
                            }
                        }

                        AnimatedVisibility(visible = showManualFallback) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 4.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                                Text(
                                    text = stringResource(R.string.adb_manual_fallback_desc),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    OutlinedTextField(
                                        value = manualCode,
                                        onValueChange = { input ->
                                            manualCode = input.filter { it.isDigit() }.take(6)
                                        },
                                        label = { Text(stringResource(R.string.adb_manual_code_label)) },
                                        singleLine = true,
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("adb_manual_code_input")
                                    )
                                    OutlinedTextField(
                                        value = manualPairingPort,
                                        onValueChange = { input ->
                                            manualPairingPort = input.filter { it.isDigit() }.take(5)
                                        },
                                        label = { Text(stringResource(R.string.adb_manual_pair_port_label)) },
                                        singleLine = true,
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("adb_manual_pair_port_input")
                                    )
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    OutlinedTextField(
                                        value = manualConnectPort,
                                        onValueChange = { input ->
                                            manualConnectPort = input.filter { it.isDigit() }.take(5)
                                        },
                                        label = { Text(stringResource(R.string.adb_manual_connect_port_label)) },
                                        singleLine = true,
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("adb_manual_connect_port_input")
                                    )
                                    Button(
                                        onClick = {
                                            val pPort = manualPairingPort.toIntOrNull() ?: 0
                                            val cPort = manualConnectPort.toIntOrNull() ?: 5555
                                            onSubmitManualPairing(manualCode, pPort, cPort)
                                        },
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier
                                            .height(52.dp)
                                            .testTag("submit_manual_adb_pairing_button")
                                    ) {
                                        Text(stringResource(R.string.adb_manual_pair_submit_btn))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 2. On-Demand Optimization Modules Section
            item {
                PastelSectionHeader(title = stringResource(R.string.adb_modules_section_title))
            }

            item {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        // Master Toggle
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Bolt,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                Column {
                                    Text(
                                        text = stringResource(R.string.adb_master_toggle_title),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = stringResource(R.string.adb_master_toggle_desc),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Switch(
                                checked = preferences.adbEngineEnabled,
                                onCheckedChange = onToggleAdbEngineEnabled,
                                modifier = Modifier.testTag("adb_master_toggle_switch")
                            )
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))

                        // Module 1: Force-Stop Heavy Background Apps
                        AdbModuleSwitchRow(
                            icon = Icons.Filled.Memory,
                            title = stringResource(R.string.adb_mod_force_stop_title),
                            commandBadge = "am force-stop <pkg>",
                            description = stringResource(R.string.adb_mod_force_stop_desc),
                            checked = preferences.adbForceStopBackground,
                            enabled = preferences.adbEngineEnabled,
                            onCheckedChange = onToggleForceStopBackground,
                            testTag = "adb_toggle_force_stop"
                        )

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))

                        // Module 2: Lock Android Game Mode Performance API
                        AdbModuleSwitchRow(
                            icon = Icons.Filled.SportsEsports,
                            title = stringResource(R.string.adb_mod_game_mode_title),
                            commandBadge = "cmd game mode performance",
                            description = stringResource(R.string.adb_mod_game_mode_desc),
                            checked = preferences.adbGameModePerformance,
                            enabled = preferences.adbEngineEnabled,
                            onCheckedChange = onToggleGameModePerformance,
                            testTag = "adb_toggle_game_mode"
                        )

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))

                        // Module 3: Clean System Cache & Trim Memory
                        AdbModuleSwitchRow(
                            icon = Icons.Filled.CleaningServices,
                            title = stringResource(R.string.adb_mod_trim_cache_title),
                            commandBadge = "pm trim-caches • send-trim-memory",
                            description = stringResource(R.string.adb_mod_trim_cache_desc),
                            checked = preferences.adbTrimSystemCache,
                            enabled = preferences.adbEngineEnabled,
                            onCheckedChange = onToggleTrimSystemCache,
                            testTag = "adb_toggle_trim_cache"
                        )

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))

                        // Module 4: Compile Speed-Profile for Games
                        AdbModuleSwitchRow(
                            icon = Icons.Filled.Speed,
                            title = stringResource(R.string.adb_mod_speed_profile_title),
                            commandBadge = "cmd package compile -m speed-profile",
                            description = stringResource(R.string.adb_mod_speed_profile_desc),
                            checked = preferences.adbCompileSpeedProfile,
                            enabled = preferences.adbEngineEnabled,
                            onCheckedChange = onToggleCompileSpeedProfile,
                            testTag = "adb_toggle_speed_profile"
                        )
                    }
                }
            }

            // 3. One-Shot Test & Execution Telemetry Card
            item {
                LunTacticalCard(
                    modifier = Modifier.fillMaxWidth(),
                    accentColor = Color(0xFF00E5FF),
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.adb_test_card_title),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = stringResource(R.string.adb_test_card_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        if (adbState.lastExecutionSummary.isNotBlank()) {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.6f),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = adbState.lastExecutionSummary,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontFamily = FontFamily.Monospace,
                                    color = Color(0xFF00F59B),
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        }

                        Button(
                            onClick = onRunOnDemandAdbNow,
                            enabled = !isExecuting,
                            shape = CutCornerShape(topStart = 10.dp, bottomEnd = 10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("run_on_demand_adb_now_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.adb_run_now_btn),
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.4.sp
                            )
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun AdbModuleSwitchRow(
    icon: ImageVector,
    title: String,
    commandBadge: String,
    description: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .padding(top = 2.dp)
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(19.dp)
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.7f),
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(
                        text = commandBadge,
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag)
        )
    }
}
