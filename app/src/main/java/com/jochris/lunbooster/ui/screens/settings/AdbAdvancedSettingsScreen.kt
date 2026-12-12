package com.jochris.lunbooster.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.jochris.lunbooster.R
import com.jochris.lunbooster.data.model.AdbConnectionStatus
import com.jochris.lunbooster.data.model.AdbEngineRuntimeState
import com.jochris.lunbooster.data.model.UserPreferences
import com.jochris.lunbooster.ui.components.PastelSectionHeader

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
    onTestAdbConnection: () -> Unit = {},
    onOpenWirelessDebugging: () -> Unit = {},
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
                adbState.detectedConnectPort in 1024..65535 -> adbState.detectedConnectPort.toString()
                preferences.adbLastConnectPort in 1024..65535 -> preferences.adbLastConnectPort.toString()
                else -> ""
            }
        )
    }

    val isConnected = preferences.adbPaired || adbState.status == AdbConnectionStatus.CONNECTED_READY
    val isWaitingPairing = adbState.status == AdbConnectionStatus.WAITING_PAIRING ||
        adbState.status == AdbConnectionStatus.PAIRING_IN_PROGRESS
    val isExecuting = adbState.status == AdbConnectionStatus.EXECUTING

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

    val scrollState = rememberScrollState()

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 640.dp)
                .verticalScroll(scrollState)
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                IconButton(
                    onClick = onNavigateBack,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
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
                        text = stringResource(R.string.adb_advanced_title),
                        style = MaterialTheme.typography.headlineSmall
                    )
                    Text(
                        text = stringResource(R.string.adb_advanced_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (!adbState.isWirelessDebuggingEnabled) {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.85f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("adb_wireless_disabled_banner")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Warning,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.size(20.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.adb_wireless_off_title),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                                Text(
                                    text = stringResource(R.string.adb_wireless_off_desc),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                            }
                        }
                        FilledTonalButton(
                            onClick = onOpenWirelessDebugging,
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                            modifier = Modifier.testTag("adb_open_dev_options_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Settings,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.adb_open_dev_options_btn))
                        }
                    }
                }
            }

            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (isConnected) Icons.Filled.CheckCircle else Icons.Filled.WifiTethering,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = statusTitle,
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                text = statusSubtext,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    val autoLabel = stringResource(R.string.adb_port_auto_label)
                    val pairPortText = if (adbState.detectedPairingPort in 1024..65535) {
                        adbState.detectedPairingPort.toString()
                    } else {
                        autoLabel
                    }
                    val connectPortNumber = when {
                        adbState.detectedConnectPort in 1024..65535 -> adbState.detectedConnectPort
                        adbState.activePort in 1024..65535 -> adbState.activePort
                        preferences.adbLastConnectPort in 1024..65535 -> preferences.adbLastConnectPort
                        else -> 0
                    }
                    val connectPortText = if (connectPortNumber > 0) {
                        connectPortNumber.toString()
                    } else {
                        autoLabel
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(
                                R.string.adb_port_telemetry_format,
                                pairPortText,
                                connectPortText
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                                .testTag("adb_port_telemetry_badge")
                        )
                        if (adbState.lastPingLatencyMs > 0L) {
                            Text(
                                text = "${adbState.lastPingLatencyMs} ms",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(MaterialTheme.colorScheme.primaryContainer)
                                    .padding(horizontal = 8.dp, vertical = 6.dp)
                                    .testTag("adb_ping_latency_badge")
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilledTonalButton(
                            onClick = onStartNotificationPairing,
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("start_adb_notification_pairing_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.NotificationsActive,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(stringResource(R.string.adb_start_notif_pairing_btn))
                        }

                        if (isWaitingPairing) {
                            OutlinedButton(
                                onClick = onCancelPairing,
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Text(stringResource(R.string.adb_notif_action_cancel))
                            }
                        } else if (isConnected) {
                            OutlinedButton(
                                onClick = onDisconnectAdb,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.testTag("disconnect_adb_button")
                            ) {
                                Text(stringResource(R.string.adb_disconnect_btn))
                            }
                        }
                    }

                    OutlinedButton(
                        onClick = onTestAdbConnection,
                        enabled = !adbState.isTestingConnection && !isExecuting,
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("adb_test_connection_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.NetworkCheck,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (adbState.isTestingConnection) {
                                stringResource(R.string.adb_test_ping_in_progress)
                            } else {
                                stringResource(R.string.adb_test_connection_btn)
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { showManualFallback = !showManualFallback }
                            .padding(vertical = 4.dp)
                            .testTag("toggle_manual_adb_fallback_button"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = stringResource(R.string.adb_manual_fallback_toggle),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Icon(
                            imageVector = if (showManualFallback) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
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
                                    placeholder = { Text(stringResource(R.string.adb_manual_connect_port_placeholder)) },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("adb_manual_connect_port_input")
                                )
                                FilledTonalButton(
                                    onClick = {
                                        val pPort = manualPairingPort.toIntOrNull() ?: 0
                                        val cPort = manualConnectPort.toIntOrNull() ?: 0
                                        onSubmitManualPairing(manualCode, pPort, cPort)
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("submit_manual_adb_pairing_button")
                                ) {
                                    Text(stringResource(R.string.adb_manual_pair_submit_btn))
                                }
                            }
                        }
                    }
                }
            }

            PastelSectionHeader(title = stringResource(R.string.adb_modules_section_title))

            val modulesUnlocked = isConnected && preferences.adbEngineEnabled
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (!isConnected) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                                .testTag("adb_modules_locked_banner"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Lock,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = stringResource(R.string.adb_modules_locked_notice),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    AdbModuleSwitchRow(
                        icon = Icons.Filled.Bolt,
                        title = stringResource(R.string.adb_master_toggle_title),
                        description = stringResource(R.string.adb_master_toggle_desc),
                        checked = isConnected && preferences.adbEngineEnabled,
                        enabled = isConnected,
                        locked = !isConnected,
                        onCheckedChange = onToggleAdbEngineEnabled,
                        testTag = "adb_master_toggle_switch"
                    )

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))

                    AdbModuleSwitchRow(
                        icon = Icons.Filled.Memory,
                        title = stringResource(R.string.adb_mod_force_stop_title),
                        description = stringResource(R.string.adb_mod_force_stop_desc),
                        checked = modulesUnlocked && preferences.adbForceStopBackground,
                        enabled = modulesUnlocked,
                        locked = !isConnected,
                        onCheckedChange = onToggleForceStopBackground,
                        testTag = "adb_toggle_force_stop"
                    )

                    AdbModuleSwitchRow(
                        icon = Icons.Filled.SportsEsports,
                        title = stringResource(R.string.adb_mod_game_mode_title),
                        description = stringResource(R.string.adb_mod_game_mode_desc),
                        checked = modulesUnlocked && preferences.adbGameModePerformance,
                        enabled = modulesUnlocked,
                        locked = !isConnected,
                        onCheckedChange = onToggleGameModePerformance,
                        testTag = "adb_toggle_game_mode"
                    )

                    AdbModuleSwitchRow(
                        icon = Icons.Filled.CleaningServices,
                        title = stringResource(R.string.adb_mod_trim_cache_title),
                        description = stringResource(R.string.adb_mod_trim_cache_desc),
                        checked = modulesUnlocked && preferences.adbTrimSystemCache,
                        enabled = modulesUnlocked,
                        locked = !isConnected,
                        onCheckedChange = onToggleTrimSystemCache,
                        testTag = "adb_toggle_trim_cache"
                    )

                    AdbModuleSwitchRow(
                        icon = Icons.Filled.Speed,
                        title = stringResource(R.string.adb_mod_speed_profile_title),
                        description = stringResource(R.string.adb_mod_speed_profile_desc),
                        checked = modulesUnlocked && preferences.adbCompileSpeedProfile,
                        enabled = modulesUnlocked,
                        locked = !isConnected,
                        onCheckedChange = onToggleCompileSpeedProfile,
                        testTag = "adb_toggle_speed_profile"
                    )
                }
            }

            val canExecuteAdb = isConnected && preferences.adbEngineEnabled && !isExecuting
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .alpha(if (isConnected) 1f else 0.55f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (isConnected) Icons.Filled.PlayArrow else Icons.Filled.Lock,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.adb_test_card_title),
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                text = if (adbState.lastExecutionSummary.isNotBlank()) {
                                    adbState.lastExecutionSummary
                                } else {
                                    stringResource(R.string.adb_test_card_desc)
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Button(
                        onClick = onRunOnDemandAdbNow,
                        enabled = canExecuteAdb,
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(46.dp)
                            .testTag("run_on_demand_adb_now_button")
                    ) {
                        Icon(
                            imageVector = if (isConnected) Icons.Filled.PlayArrow else Icons.Filled.Lock,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.adb_run_now_btn),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

