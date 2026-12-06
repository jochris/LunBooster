package com.example.ui.screens

import android.os.BatteryManager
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.annotation.DrawableRes
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.TelemetrySample
import com.example.data.model.TelemetrySnapshot
import com.example.data.model.ThermalLevel
import com.example.data.model.UserPreferences
import com.example.ui.components.LunTacticalCard
import com.example.ui.components.PastelArcGauge
import com.example.ui.components.PastelSectionHeader
import com.example.ui.components.PastelSparklineChart
import com.example.ui.theme.TelemetryNumberMedium
import com.example.ui.theme.TelemetryNumberSmall
import com.example.ui.viewmodel.PermissionsStatus
import androidx.compose.foundation.shape.CutCornerShape
import kotlin.math.abs

@Composable
fun BatteryScreen(
    telemetry: TelemetrySnapshot,
    history: List<TelemetrySample>,
    preferences: UserPreferences,
    permissions: PermissionsStatus,
    onToggleThermalAlert: (Boolean) -> Unit,
    onChangeThermalThreshold: (Float) -> Unit,
    onRequestNotificationPermission: () -> Unit,
    modifier: Modifier = Modifier
) {
    val healthLabel = when (telemetry.batteryHealthCode) {
        BatteryManager.BATTERY_HEALTH_GOOD -> stringResource(R.string.health_good)
        BatteryManager.BATTERY_HEALTH_OVERHEAT -> stringResource(R.string.health_overheat)
        BatteryManager.BATTERY_HEALTH_COLD -> stringResource(R.string.health_cold)
        else -> stringResource(R.string.health_unknown)
    }

    val statusLabel = when {
        telemetry.isBatteryFull -> stringResource(R.string.battery_full)
        telemetry.isCharging -> stringResource(R.string.battery_charging)
        else -> stringResource(R.string.battery_discharging)
    }

    val hours = telemetry.estimatedGamingMinutes / 60
    val mins = telemetry.estimatedGamingMinutes % 60
    val estText = if (hours > 0) "${hours}h ${mins}m" else "${mins}m"

    val tipText = when (telemetry.thermalLevel) {
        ThermalLevel.COOL, ThermalLevel.NORMAL -> stringResource(R.string.battery_tip_cool)
        ThermalLevel.WARM -> stringResource(R.string.battery_tip_warm)
        ThermalLevel.HOT -> stringResource(R.string.battery_tip_hot)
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
            item(key = "battery_header") {
                Column {
                    Text(
                        text = "[ POWER CORE // THERMAL TELEMETRY ]",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = stringResource(R.string.battery_title).uppercase(),
                        style = MaterialTheme.typography.headlineMedium
                    )
                    Text(
                        text = stringResource(R.string.battery_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            item(key = "battery_hero_gauge") {
                LunTacticalCard(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    accentColor = MaterialTheme.colorScheme.secondary,
                    active = true,
                    chamferDp = 18.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(18.dp)
                    ) {
                        PastelArcGauge(
                            progress = telemetry.batteryPercent / 100f,
                            valueText = "${telemetry.batteryPercent}%",
                            label = statusLabel,
                            size = 132.dp,
                            accentColor = MaterialTheme.colorScheme.secondary
                        )

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    painter = painterResource(id = R.drawable.ic_lun_nav_battery),
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.size(22.dp)
                                )
                                Text(
                                    text = statusLabel,
                                    style = MaterialTheme.typography.titleMedium
                                )
                            }

                            Surface(
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        painter = painterResource(id = R.drawable.ic_lun_timer_play),
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Column {
                                        Text(
                                            text = stringResource(R.string.battery_est_gaming),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer
                                        )
                                        Text(
                                            text = estText,
                                            style = TelemetryNumberMedium,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item(key = "battery_stat_grid") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        BatteryStatCard(
                            iconRes = R.drawable.ic_lun_power_bolt,
                            label = stringResource(R.string.battery_power_label),
                            value = String.format("%.1f W", telemetry.batteryPowerWatts),
                            modifier = Modifier.weight(1f)
                        )
                        BatteryStatCard(
                            iconRes = R.drawable.ic_lun_thermometer,
                            label = stringResource(R.string.temp_label),
                            value = String.format("%.1f°C", telemetry.temperatureCelsius),
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        BatteryStatCard(
                            iconRes = R.drawable.ic_lun_power_bolt,
                            label = stringResource(R.string.battery_current_label),
                            value = "${if (telemetry.isCharging) "+" else "-"}${abs(telemetry.batteryCurrentMa)} mA",
                            modifier = Modifier.weight(1f)
                        )
                        BatteryStatCard(
                            iconRes = R.drawable.ic_lun_battery_health,
                            label = "${stringResource(R.string.battery_health_label)} • ${telemetry.batteryVoltageMv}mV",
                            value = healthLabel,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            item(key = "battery_sparkline_card") {
                LunTacticalCard(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    accentColor = MaterialTheme.colorScheme.primary,
                    chamferDp = 14.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.battery_trend_title).uppercase(),
                                style = MaterialTheme.typography.titleMedium
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                LegendDot(MaterialTheme.colorScheme.primary, "RAM")
                                LegendDot(MaterialTheme.colorScheme.tertiary, "°C")
                            }
                        }

                        PastelSparklineChart(samples = history)
                    }
                }
            }

            item(key = "battery_thermal_alert_card") {
                LunTacticalCard(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    accentColor = MaterialTheme.colorScheme.tertiary,
                    active = preferences.thermalAlertEnabled,
                    chamferDp = 14.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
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
                                        .size(40.dp)
                                        .clip(RoundedCornerShape(13.dp))
                                        .background(MaterialTheme.colorScheme.tertiaryContainer),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        painter = painterResource(id = R.drawable.ic_lun_thermal_alert),
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                                Column {
                                    Text(
                                        text = stringResource(R.string.thermal_alert_card_title),
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                    Text(
                                        text = stringResource(R.string.thermal_alert_card_desc),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Switch(
                                checked = preferences.thermalAlertEnabled,
                                onCheckedChange = { enabled ->
                                    if (enabled && !permissions.hasNotificationPermission) {
                                        onRequestNotificationPermission()
                                    }
                                    onToggleThermalAlert(enabled)
                                },
                                modifier = Modifier.testTag("thermal_alert_switch")
                            )
                        }

                        if (!permissions.hasNotificationPermission) {
                            TextButton(onClick = onRequestNotificationPermission) {
                                Text(text = stringResource(R.string.perm_grant_action))
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(
                                    R.string.thermal_threshold_format,
                                    preferences.thermalThresholdCelsius
                                ),
                                style = TelemetryNumberSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }

                        Slider(
                            value = preferences.thermalThresholdCelsius,
                            onValueChange = onChangeThermalThreshold,
                            valueRange = 37f..46f,
                            steps = 8,
                            enabled = preferences.thermalAlertEnabled,
                            modifier = Modifier.testTag("thermal_threshold_slider")
                        )
                    }
                }
            }

            item(key = "battery_tips_header") {
                PastelSectionHeader(title = stringResource(R.string.battery_tips_title))
            }

            item(key = "battery_tips_card") {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = tipText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }

            item(key = "battery_bottom_spacer") { Spacer(modifier = Modifier.height(12.dp)) }
        }
    }
}

@Composable
private fun BatteryStatCard(
    @DrawableRes iconRes: Int,
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    LunTacticalCard(
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        accentColor = MaterialTheme.colorScheme.primary,
        chamferDp = 12.dp,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                painter = painterResource(id = iconRes),
                contentDescription = label,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp)
            )
            Text(
                text = value,
                style = TelemetryNumberMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = label.uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun LegendDot(color: androidx.compose.ui.graphics.Color, label: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
