package com.jochris.lunbooster.ui.screens

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SettingsBrightness
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.jochris.lunbooster.R
import com.jochris.lunbooster.data.local.QuickChatAppEntity
import com.jochris.lunbooster.data.model.AdbEngineRuntimeState
import com.jochris.lunbooster.data.model.AppUpdateInfo
import com.jochris.lunbooster.data.model.CrosshairColor
import com.jochris.lunbooster.data.model.CrosshairStyle
import com.jochris.lunbooster.data.model.DarkModeOption
import com.jochris.lunbooster.data.model.InstalledAppInfo
import com.jochris.lunbooster.data.model.OverlaySide
import com.jochris.lunbooster.data.model.OverlayStyle
import com.jochris.lunbooster.data.model.RecordedVideoItem
import com.jochris.lunbooster.data.model.RecorderAudioSource
import com.jochris.lunbooster.data.model.RecorderBitrate
import com.jochris.lunbooster.data.model.RecorderFps
import com.jochris.lunbooster.data.model.RecorderResolution
import com.jochris.lunbooster.data.model.ThemePalette
import com.jochris.lunbooster.data.model.UserPreferences
import com.jochris.lunbooster.ui.components.AppIconThumbnail
import com.jochris.lunbooster.ui.components.LunTacticalCard
import com.jochris.lunbooster.ui.components.PastelSectionHeader
import com.jochris.lunbooster.ui.viewmodel.PermissionsStatus

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    preferences: UserPreferences,
    permissions: PermissionsStatus,
    quickChatApps: List<QuickChatAppEntity>,
    installedApps: List<InstalledAppInfo>,
    adbRuntimeState: AdbEngineRuntimeState = AdbEngineRuntimeState(),
    onOpenAdditionalSettings: () -> Unit = {},
    onSelectPalette: (ThemePalette) -> Unit,
    onSelectDarkMode: (DarkModeOption) -> Unit,
    customAppIcon: Bitmap? = null,
    onUploadCustomIcon: (Uri) -> Unit = {},
    onResetCustomIcon: () -> Unit = {},
    onPinCustomIconShortcut: () -> Unit = {},
    onSelectOverlayStyle: (OverlayStyle) -> Unit,
    onSelectOverlaySide: (OverlaySide) -> Unit,
    onToggleAutoDetectGame: (Boolean) -> Unit = {},
    onToggleMiniHud: (Boolean) -> Unit = {},
    onToggleCrosshair: (Boolean) -> Unit = {},
    onSelectCrosshairStyle: (CrosshairStyle) -> Unit = {},
    onSelectCrosshairColor: (CrosshairColor) -> Unit = {},
    isScreenRecording: Boolean = false,
    isRecordingPaused: Boolean = false,
    recordingElapsedSeconds: Int = 0,
    recordedVideos: List<RecordedVideoItem> = emptyList(),
    onToggleRecording: () -> Unit = {},
    onTogglePauseRecording: () -> Unit = {},
    onTakeScreenshot: () -> Unit = {},
    onSelectRecorderAudioSource: (RecorderAudioSource) -> Unit = {},
    onChangeRecorderMicGain: (Int) -> Unit = {},
    onSelectRecorderResolution: (RecorderResolution) -> Unit = {},
    onSelectRecorderFps: (RecorderFps) -> Unit = {},
    onSelectRecorderBitrate: (RecorderBitrate) -> Unit = {},
    onSelectRecorderCountdown: (Int) -> Unit = {},
    onRequestAudioPermission: () -> Unit = {},
    onPlayRecordedVideo: (RecordedVideoItem) -> Unit = {},
    onShareRecordedVideo: (RecordedVideoItem) -> Unit = {},
    onDeleteRecordedVideo: (RecordedVideoItem) -> Unit = {},
    onToggleQuickChatApp: (QuickChatAppEntity, Boolean) -> Unit,
    onAddQuickChatApp: (InstalledAppInfo) -> Unit,
    onRemoveQuickChatApp: (String) -> Unit,
    onTestLaunchQuickChat: (QuickChatAppEntity) -> Unit,
    onGrantDnd: () -> Unit,
    onGrantOverlay: () -> Unit,
    onGrantWriteSettings: () -> Unit = {},
    onGrantUsageStats: () -> Unit = {},
    onGrantNotifications: () -> Unit,
    onOpenFreeformSettings: () -> Unit,
    onPinWidget: () -> Unit,
    currentAppVersion: String = "2.0.0",
    availableUpdate: AppUpdateInfo? = null,
    isCheckingUpdate: Boolean = false,
    onCheckForUpdates: () -> Unit = {},
    onDownloadUpdate: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var showChatPicker by remember { mutableStateOf(false) }
    val iconPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
        onResult = { uri ->
            if (uri != null) {
                onUploadCustomIcon(uri)
            }
        }
    )

    val scrollState = androidx.compose.foundation.rememberScrollState()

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
            Column {
                Text(
                    text = "[ SYSTEM CONFIG // TACTICAL CONSOLE ]",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = stringResource(R.string.settings_title).uppercase(),
                    style = MaterialTheme.typography.headlineMedium
                )
                Text(
                    text = stringResource(R.string.settings_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            PastelSectionHeader(title = stringResource(R.string.recorder_screen_title))

            RecorderSettingsSectionCard(
                preferences = preferences,
                permissions = permissions,
                isRecording = isScreenRecording,
                isRecordingPaused = isRecordingPaused,
                recordingElapsedSeconds = recordingElapsedSeconds,
                recordedVideos = recordedVideos,
                onToggleRecording = onToggleRecording,
                onTogglePauseRecording = onTogglePauseRecording,
                onTakeScreenshot = onTakeScreenshot,
                onSelectAudioSource = onSelectRecorderAudioSource,
                onChangeMicGain = onChangeRecorderMicGain,
                onSelectResolution = onSelectRecorderResolution,
                onSelectFps = onSelectRecorderFps,
                onSelectBitrate = onSelectRecorderBitrate,
                onSelectCountdownSeconds = onSelectRecorderCountdown,
                onRequestAudioPermission = onRequestAudioPermission,
                onPlayVideo = onPlayRecordedVideo,
                onShareVideo = onShareRecordedVideo,
                onDeleteVideo = onDeleteRecordedVideo
            )

            PastelSectionHeader(title = stringResource(R.string.section_appearance))

            AppearanceSettingsCard(
                preferences = preferences,
                onSelectPalette = onSelectPalette,
                onSelectDarkMode = onSelectDarkMode
            )

            PastelSectionHeader(title = stringResource(R.string.section_app_icon))

            AppIconSettingsCard(
                customAppIcon = customAppIcon,
                onLaunchIconPicker = {
                    iconPickerLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                },
                onPinCustomIconShortcut = onPinCustomIconShortcut,
                onResetCustomIcon = onResetCustomIcon
            )

            PastelSectionHeader(title = stringResource(R.string.section_floating_overlay))

            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = stringResource(R.string.overlay_style_label),
                        style = MaterialTheme.typography.titleSmall
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = preferences.overlayStyle == OverlayStyle.EDGE_SIDEBAR,
                            onClick = { onSelectOverlayStyle(OverlayStyle.EDGE_SIDEBAR) },
                            leadingIcon = {
                                Icon(
                                    painter = painterResource(id = R.drawable.ic_lun_edge_sidebar),
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                            },
                            label = { Text(stringResource(R.string.overlay_style_edge)) },
                            modifier = Modifier.testTag("overlay_style_edge")
                        )
                        FilterChip(
                            selected = preferences.overlayStyle == OverlayStyle.FLOATING_BUBBLE,
                            onClick = { onSelectOverlayStyle(OverlayStyle.FLOATING_BUBBLE) },
                            leadingIcon = {
                                Icon(
                                    painter = painterResource(id = R.drawable.ic_lun_floating_bubble),
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                            },
                            label = { Text(stringResource(R.string.overlay_style_bubble)) },
                            modifier = Modifier.testTag("overlay_style_bubble")
                        )
                    }

                    Text(
                        text = stringResource(R.string.overlay_side_label),
                        style = MaterialTheme.typography.titleSmall
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = preferences.overlaySide == OverlaySide.LEFT,
                            onClick = { onSelectOverlaySide(OverlaySide.LEFT) },
                            label = { Text(stringResource(R.string.overlay_side_left)) }
                        )
                        FilterChip(
                            selected = preferences.overlaySide == OverlaySide.RIGHT,
                            onClick = { onSelectOverlaySide(OverlaySide.RIGHT) },
                            label = { Text(stringResource(R.string.overlay_side_right)) }
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier.weight(1f).padding(end = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_lun_auto_detect),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Column {
                                Text(
                                    text = stringResource(R.string.auto_detect_title),
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    text = stringResource(R.string.auto_detect_desc),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Switch(
                            checked = preferences.autoDetectGameEnabled && permissions.hasUsageStatsPermission,
                            onCheckedChange = onToggleAutoDetectGame,
                            modifier = Modifier.testTag("toggle_auto_detect_switch")
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier.weight(1f).padding(end = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_lun_mini_hud),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Column {
                                Text(
                                    text = stringResource(R.string.mini_hud_title),
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    text = stringResource(R.string.mini_hud_desc),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Switch(
                            checked = preferences.miniHudEnabled,
                            onCheckedChange = onToggleMiniHud,
                            modifier = Modifier.testTag("toggle_mini_hud_switch")
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier.weight(1f).padding(end = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_lun_crosshair),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Column {
                                Text(
                                    text = stringResource(R.string.crosshair_title),
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    text = stringResource(R.string.crosshair_desc),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Switch(
                            checked = preferences.crosshairEnabled,
                            onCheckedChange = onToggleCrosshair,
                            modifier = Modifier.testTag("toggle_crosshair_switch")
                        )
                    }

                    Text(
                        text = stringResource(R.string.crosshair_style_label),
                        style = MaterialTheme.typography.titleSmall
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            CrosshairStyle.CROSS_DOT to R.string.crosshair_style_cross,
                            CrosshairStyle.CIRCLE_DOT to R.string.crosshair_style_circle,
                            CrosshairStyle.CHEVRON to R.string.crosshair_style_chevron,
                            CrosshairStyle.DOT_ONLY to R.string.crosshair_style_dot
                        ).forEach { (style, labelRes) ->
                            FilterChip(
                                selected = preferences.crosshairStyle == style,
                                onClick = { onSelectCrosshairStyle(style) },
                                label = { Text(stringResource(labelRes)) },
                                modifier = Modifier.testTag("crosshair_style_${style.name.lowercase()}")
                            )
                        }
                    }

                    Text(
                        text = stringResource(R.string.crosshair_color_label),
                        style = MaterialTheme.typography.titleSmall
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        listOf(
                            CrosshairColor.NEON_GREEN to Color(0xFF00F59B),
                            CrosshairColor.CYAN to Color(0xFF00E5FF),
                            CrosshairColor.RED_CORAL to Color(0xFFFF4D6D),
                            CrosshairColor.GOLD to Color(0xFFFFD166)
                        ).forEach { (colorEnum, swatchColor) ->
                            val selected = preferences.crosshairColor == colorEnum
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(swatchColor)
                                    .border(
                                        width = if (selected) 3.dp else 1.dp,
                                        color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outlineVariant,
                                        shape = CircleShape
                                    )
                                    .clickable { onSelectCrosshairColor(colorEnum) }
                                    .testTag("crosshair_color_${colorEnum.name.lowercase()}"),
                                contentAlignment = Alignment.Center
                            ) {
                                if (selected) {
                                    Icon(
                                        imageVector = Icons.Filled.Check,
                                        contentDescription = null,
                                        tint = Color(0xFF141824),
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }

                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = if (permissions.supportsFreeformWindow) {
                                    stringResource(R.string.freeform_support_yes)
                                } else {
                                    stringResource(R.string.freeform_support_fallback)
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                            if (!permissions.supportsFreeformWindow) {
                                FilledTonalButton(
                                    onClick = onOpenFreeformSettings,
                                    shape = RoundedCornerShape(12.dp),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                    modifier = Modifier.testTag("open_freeform_settings_button")
                                ) {
                                    Text(stringResource(R.string.freeform_open_settings_btn))
                                }
                            }
                        }
                    }
                }
            }

            PastelSectionHeader(
                title = stringResource(R.string.section_quick_chat),
                trailing = {
                    TextButton(
                        onClick = { showChatPicker = true },
                        modifier = Modifier.testTag("customize_chat_apps_button")
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(stringResource(R.string.manage_chat_apps))
                    }
                }
            )

            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = stringResource(R.string.quick_chat_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    if (quickChatApps.isEmpty()) {
                        FilledTonalButton(
                            onClick = { showChatPicker = true },
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_lun_chat_bubbles),
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(stringResource(R.string.manage_chat_apps))
                        }
                    } else {
                        quickChatApps.forEach { app ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { onTestLaunchQuickChat(app) }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                AppIconThumbnail(app.packageName, app.label, size = 38.dp)
                                Text(
                                    text = app.label,
                                    style = MaterialTheme.typography.titleSmall,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Switch(
                                    checked = app.isEnabled,
                                    onCheckedChange = { onToggleQuickChatApp(app, it) }
                                )
                                IconButton(onClick = { onRemoveQuickChatApp(app.packageName) }) {
                                    Icon(
                                        imageVector = Icons.Outlined.Close,
                                        contentDescription = stringResource(R.string.profile_remove),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            PastelSectionHeader(title = stringResource(R.string.section_permissions))

            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    PermissionRow(
                        label = stringResource(R.string.perm_dnd_label),
                        granted = permissions.hasDndAccess,
                        onGrant = onGrantDnd
                    )
                    PermissionRow(
                        label = stringResource(R.string.perm_overlay_label),
                        granted = permissions.hasOverlayPermission,
                        onGrant = onGrantOverlay
                    )
                    PermissionRow(
                        label = stringResource(R.string.perm_write_settings_label),
                        granted = permissions.hasWriteSettingsPermission,
                        onGrant = onGrantWriteSettings
                    )
                    PermissionRow(
                        label = stringResource(R.string.perm_usage_stats_label),
                        granted = permissions.hasUsageStatsPermission,
                        onGrant = onGrantUsageStats
                    )
                    PermissionRow(
                        label = stringResource(R.string.perm_notifications_label),
                        granted = permissions.hasNotificationPermission,
                        onGrant = onGrantNotifications
                    )
                }
            }

            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.primary),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_lun_widget_grid),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.pin_widget_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Text(
                            text = stringResource(R.string.pin_widget_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                        )
                    }
                    Button(
                        onClick = onPinWidget,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.testTag("pin_widget_button")
                    ) {
                        Text(stringResource(R.string.pin_widget_button))
                    }
                }
            }

            PastelSectionHeader(title = stringResource(R.string.additional_settings_title))

            AdditionalSettingsGatewayCard(
                preferences = preferences,
                adbState = adbRuntimeState,
                onClick = onOpenAdditionalSettings
            )

            PastelSectionHeader(title = stringResource(R.string.section_app_updates))

            AppUpdateSettingsCard(
                currentAppVersion = currentAppVersion,
                availableUpdate = availableUpdate,
                isCheckingUpdate = isCheckingUpdate,
                onCheckForUpdates = onCheckForUpdates,
                onDownloadUpdate = onDownloadUpdate
            )

            Spacer(modifier = Modifier.height(12.dp))
        }
    }

    if (showChatPicker) {
        val existing = remember(quickChatApps) { quickChatApps.map { it.packageName }.toSet() }
        val availableApps = remember(installedApps, existing) {
            installedApps.filterNot { it.packageName in existing }
        }
        QuickChatPickerSheet(
            installedApps = availableApps,
            onSelect = { app ->
                onAddQuickChatApp(app)
                showChatPicker = false
            },
            onDismiss = { showChatPicker = false }
        )
    }
}

