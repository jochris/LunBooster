package com.example.ui.screens

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.R
import com.example.data.local.BoostSessionLogEntity
import com.example.data.local.GameProfileEntity
import com.example.data.model.ActiveGamingSession
import com.example.data.model.AppUpdateInfo
import com.example.data.model.DeviceFastfetchInfo
import com.example.data.model.GameSessionSummary
import com.example.data.model.TelemetrySnapshot
import com.example.data.model.UserPreferences
import com.example.ui.components.AppIconThumbnail
import com.example.ui.components.LunTacticalCard
import com.example.ui.components.PastelArcGauge
import com.example.ui.components.PastelSectionHeader
import com.example.ui.components.ThermalStatusChip
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.TelemetryNumberMedium
import com.example.ui.theme.TelemetryNumberSmall
import com.example.ui.viewmodel.PermissionsStatus
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DashboardScreen(
    telemetry: TelemetrySnapshot,
    preferences: UserPreferences,
    permissions: PermissionsStatus,
    gameProfiles: List<GameProfileEntity>,
    recentLogs: List<BoostSessionLogEntity>,
    activeGamingSession: ActiveGamingSession?,
    isBoosting: Boolean,
    isFocusModeActive: Boolean,
    isFloatingOverlayActive: Boolean,
    isSmartWatcherActive: Boolean = false,
    onBoostClick: () -> Unit,
    onCleanCacheClick: () -> Unit,
    onOpenStorageSettings: () -> Unit,
    onToggleFocusMode: () -> Unit,
    onToggleFloatingOverlay: () -> Unit,
    onToggleAutoDetectGame: () -> Unit = {},
    onToggleAutoCache: (Boolean) -> Unit,
    onQuickLaunchGame: (GameProfileEntity) -> Unit,
    onNavigateToGames: () -> Unit,
    onRestoreNormal: () -> Unit,
    lastSessionSummary: GameSessionSummary? = null,
    onDismissSessionSummary: () -> Unit = {},
    availableUpdate: AppUpdateInfo? = null,
    onDownloadUpdate: () -> Unit = {},
    onDismissUpdate: () -> Unit = {},
    onRequestFastfetchInfo: (() -> DeviceFastfetchInfo)? = null,
    modifier: Modifier = Modifier
) {
    val boostScale by animateFloatAsState(
        targetValue = if (isBoosting) 0.96f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "boost_btn_scale"
    )

    var showFastfetchDialog by remember { mutableStateOf(false) }
    val showRestoreBanner = activeGamingSession != null || isFocusModeActive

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
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "[ LUN-CORE // TACTICAL GAME SPACE ]",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = stringResource(R.string.app_name).uppercase(),
                                style = MaterialTheme.typography.headlineMedium,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            Text(
                                text = stringResource(R.string.dashboard_subtitle),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        ThermalStatusChip(
                            level = telemetry.thermalLevel,
                            tempCelsius = telemetry.temperatureCelsius
                        )
                    }

                    if (telemetry.selfRamMb > 0f) {
                        val isLight = telemetry.selfRamMb <= 80f
                        Surface(
                            shape = CutCornerShape(topStart = 8.dp, topEnd = 2.dp, bottomEnd = 8.dp, bottomStart = 2.dp),
                            color = if (isLight) {
                                MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.75f)
                            } else {
                                MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.75f)
                            }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    painter = painterResource(id = R.drawable.ic_lun_ram_chip),
                                    contentDescription = null,
                                    tint = if (isLight) {
                                        MaterialTheme.colorScheme.onSecondaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onTertiaryContainer
                                    },
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = stringResource(R.string.self_ram_badge_format, telemetry.selfRamMb).uppercase() +
                                        if (isLight) " // ${stringResource(R.string.self_ram_lightweight_tag).uppercase()}" else "",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isLight) {
                                        MaterialTheme.colorScheme.onSecondaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onTertiaryContainer
                                    }
                                )
                            }
                        }
                    }
                }
            }

            item {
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

            item {
                AnimatedVisibility(visible = showRestoreBanner) {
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

            item {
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

            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    PastelSectionHeader(
                        title = stringResource(R.string.quick_play_title),
                        trailing = {
                            Text(
                                text = stringResource(R.string.quick_play_subtitle),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    )

                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(gameProfiles.take(8), key = { it.packageName }) { profile ->
                            LunTacticalCard(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                accentColor = MaterialTheme.colorScheme.primary,
                                chamferDp = 12.dp,
                                onClick = { onQuickLaunchGame(profile) },
                                modifier = Modifier
                                    .width(92.dp)
                                    .testTag("quick_play_${profile.packageName}")
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 12.dp, horizontal = 8.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    AppIconThumbnail(
                                        packageName = profile.packageName,
                                        label = profile.displayName,
                                        size = 44.dp
                                    )
                                    Text(
                                        text = profile.displayName.uppercase(),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }

                        item {
                            LunTacticalCard(
                                containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                                accentColor = MaterialTheme.colorScheme.primary,
                                chamferDp = 12.dp,
                                onClick = onNavigateToGames,
                                modifier = Modifier
                                    .width(86.dp)
                                    .testTag("quick_play_add_tile")
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 12.dp, horizontal = 8.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(44.dp)
                                            .clip(CutCornerShape(topStart = 10.dp, bottomEnd = 10.dp))
                                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Add,
                                            contentDescription = stringResource(R.string.add_game_button),
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    Text(
                                        text = stringResource(R.string.quick_play_add_tile).uppercase(),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item {
                LunTacticalCard(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    accentColor = MaterialTheme.colorScheme.primary,
                    active = true,
                    chamferDp = 20.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Box(modifier = Modifier.fillMaxWidth()) {
                        Image(
                            painter = painterResource(id = R.drawable.bg_dashboard_hero),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .matchParentSize()
                                .alpha(0.14f)
                        )
                        Box(
                            modifier = Modifier
                                .matchParentSize()
                                .background(
                                    Brush.verticalGradient(
                                        colors = listOf(
                                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f),
                                            MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.94f)
                                        )
                                    )
                                )
                        )

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(CutCornerShape(topStart = 12.dp, bottomEnd = 12.dp))
                                    .clickable { showFastfetchDialog = true }
                                    .padding(6.dp)
                                    .testTag("hero_telemetry_fastfetch_trigger"),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                                ) {
                                    PastelArcGauge(
                                        progress = telemetry.ramPercentExact / 100f,
                                        valueText = String.format("%.1f%%", telemetry.ramPercentExact),
                                        label = stringResource(R.string.ram_label),
                                        size = 138.dp
                                    )

                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(9.dp)
                                    ) {
                                        HeroInlineMetric(
                                            iconRes = R.drawable.ic_lun_ram_chip,
                                            label = stringResource(R.string.ram_label),
                                            value = String.format(
                                                "%.2f / %.2f GB",
                                                telemetry.ramUsedMb / 1024f,
                                                telemetry.ramTotalMb / 1024f
                                            )
                                        )
                                        HeroInlineMetric(
                                            iconRes = R.drawable.ic_lun_cpu_core,
                                            label = stringResource(R.string.cpu_label),
                                            value = if (telemetry.cpuFreqReadable) {
                                                "${telemetry.cpuCurrentMhz} MHz • ${
                                                    stringResource(R.string.cores_format, telemetry.cpuCores)
                                                }"
                                            } else {
                                                "${stringResource(R.string.cores_format, telemetry.cpuCores)} • ${
                                                    stringResource(R.string.cpu_os_restricted)
                                                }"
                                            }
                                        )
                                        HeroInlineMetric(
                                            iconRes = R.drawable.ic_lun_network_ping,
                                            label = stringResource(R.string.ping_label),
                                            value = telemetry.pingMs?.let { "$it ms (${telemetry.networkType})" }
                                                ?: stringResource(R.string.ping_offline)
                                        )
                                    }
                                }

                                Text(
                                    text = "[ ${stringResource(R.string.fastfetch_tap_hint).uppercase()} ]",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.secondary,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.align(Alignment.End)
                                )
                            }

                            Button(
                                onClick = onBoostClick,
                                enabled = !isBoosting,
                                shape = CutCornerShape(topStart = 14.dp, topEnd = 3.dp, bottomEnd = 14.dp, bottomStart = 3.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(54.dp)
                                    .scale(boostScale)
                                    .testTag("boost_now_button")
                            ) {
                                AnimatedContent(targetState = isBoosting, label = "boost_btn_content") { busy ->
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        if (busy) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(20.dp),
                                                strokeWidth = 2.5.dp,
                                                color = MaterialTheme.colorScheme.onPrimary
                                            )
                                            Text(
                                                text = stringResource(R.string.boosting).uppercase(),
                                                style = MaterialTheme.typography.titleMedium,
                                                letterSpacing = 1.sp
                                            )
                                        } else {
                                            Icon(
                                                painter = painterResource(id = R.drawable.ic_lun_boost_rocket),
                                                contentDescription = null,
                                                modifier = Modifier.size(22.dp)
                                            )
                                            Text(
                                                text = "// ${stringResource(R.string.boost_now).uppercase()} //",
                                                style = MaterialTheme.typography.titleMedium,
                                                letterSpacing = 1.1.sp
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item {
                PastelSectionHeader(title = stringResource(R.string.quick_controls_title))
            }

            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Max),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    QuickControlTile(
                        title = stringResource(R.string.focus_mode_title),
                        subtitle = when {
                            !permissions.hasDndAccess -> stringResource(R.string.focus_mode_permission_needed)
                            isFocusModeActive -> stringResource(R.string.focus_mode_active)
                            else -> stringResource(R.string.focus_mode_inactive)
                        },
                        iconRes = R.drawable.ic_lun_focus_shield,
                        active = isFocusModeActive,
                        accentContainer = MaterialTheme.colorScheme.secondaryContainer,
                        onAccentContainer = MaterialTheme.colorScheme.onSecondaryContainer,
                        onClick = onToggleFocusMode,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .testTag("focus_mode_card")
                    )

                    QuickControlTile(
                        title = stringResource(R.string.floating_panel_title),
                        subtitle = when {
                            !permissions.hasOverlayPermission -> stringResource(R.string.floating_permission_needed)
                            isFloatingOverlayActive -> stringResource(R.string.floating_panel_active)
                            else -> stringResource(R.string.floating_panel_inactive)
                        },
                        iconRes = R.drawable.ic_lun_floating_panel,
                        active = isFloatingOverlayActive,
                        accentContainer = MaterialTheme.colorScheme.primaryContainer,
                        onAccentContainer = MaterialTheme.colorScheme.onPrimaryContainer,
                        onClick = onToggleFloatingOverlay,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .testTag("floating_panel_card")
                    )
                }
            }

            item {
                val watcherActive = isSmartWatcherActive && permissions.hasUsageStatsPermission
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = if (watcherActive) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerLow
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(MaterialTheme.shapes.medium)
                        .clickable { onToggleAutoDetectGame() }
                        .testTag("auto_detect_game_card")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    if (watcherActive) {
                                        MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.14f)
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerHigh
                                    }
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_lun_auto_detect),
                                contentDescription = stringResource(R.string.auto_detect_title),
                                tint = if (watcherActive) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.primary
                                },
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.auto_detect_title),
                                style = MaterialTheme.typography.titleMedium,
                                color = if (watcherActive) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                }
                            )
                            Text(
                                text = when {
                                    !permissions.hasUsageStatsPermission -> stringResource(R.string.auto_detect_permission_needed)
                                    watcherActive -> stringResource(R.string.auto_detect_active)
                                    else -> stringResource(R.string.auto_detect_inactive)
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (watcherActive) {
                                    MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }
                        Switch(
                            checked = watcherActive,
                            onCheckedChange = { onToggleAutoDetectGame() },
                            modifier = Modifier.testTag("auto_detect_game_switch")
                        )
                    }
                }
            }

            item {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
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
                                        .size(42.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(MaterialTheme.colorScheme.tertiaryContainer),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        painter = painterResource(id = R.drawable.ic_lun_cleaner_broom),
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                                Column {
                                    Text(
                                        text = stringResource(R.string.auto_cache_title),
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                    Text(
                                        text = stringResource(R.string.auto_cache_subtitle),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Switch(
                                checked = preferences.autoCacheCleanOnStart,
                                onCheckedChange = onToggleAutoCache,
                                modifier = Modifier.testTag("auto_cache_switch")
                            )
                        }

                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Column(modifier = Modifier.padding(end = 8.dp)) {
                                Text(
                                    text = stringResource(R.string.cache_label),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = String.format("%.2f MB", telemetry.appCacheMb),
                                    style = TelemetryNumberMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }

                            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                TextButton(
                                    onClick = onCleanCacheClick,
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                    modifier = Modifier.testTag("clean_cache_button")
                                ) {
                                    Icon(
                                        painter = painterResource(id = R.drawable.ic_lun_cleaner_broom),
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(text = stringResource(R.string.clean_cache_action))
                                }
                                TextButton(
                                    onClick = onOpenStorageSettings,
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                    modifier = Modifier.testTag("open_storage_button")
                                ) {
                                    Icon(
                                        painter = painterResource(id = R.drawable.ic_lun_storage_folder),
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(text = stringResource(R.string.system_storage_action))
                                }
                            }
                        }
                    }
                }
            }

            item {
                PastelSectionHeader(title = stringResource(R.string.recent_boosts_title))
            }

            if (recentLogs.isEmpty()) {
                item {
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(18.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primaryContainer),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    painter = painterResource(id = R.drawable.ic_lun_sparkle_history),
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                            Text(
                                text = stringResource(R.string.no_boost_history),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                items(recentLogs.take(5), key = { it.id }) { log ->
                    BoostLogRow(log = log)
                }
            }

            item { Spacer(modifier = Modifier.height(12.dp)) }
        }
    }

    if (showFastfetchDialog && onRequestFastfetchInfo != null) {
        val fastfetchInfo = remember(showFastfetchDialog) { onRequestFastfetchInfo.invoke() }
        FastfetchSpecsDialog(
            info = fastfetchInfo,
            telemetry = telemetry,
            onDismiss = { showFastfetchDialog = false }
        )
    }
}

@Composable
private fun HeroInlineMetric(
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
private fun QuickControlTile(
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
private fun BoostLogRow(log: BoostSessionLogEntity) {
    val formatter = SimpleDateFormat("HH:mm", Locale.getDefault())
    val timeText = formatter.format(Date(log.timestamp))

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
private fun FastfetchSpecsDialog(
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
