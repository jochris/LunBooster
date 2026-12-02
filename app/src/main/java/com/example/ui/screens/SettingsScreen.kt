package com.example.ui.screens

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
import com.example.R
import com.example.data.local.QuickChatAppEntity
import com.example.data.model.AppUpdateInfo
import com.example.data.model.CrosshairColor
import com.example.data.model.CrosshairStyle
import com.example.data.model.DarkModeOption
import com.example.data.model.InstalledAppInfo
import com.example.data.model.OverlaySide
import com.example.data.model.OverlayStyle
import com.example.data.model.ThemePalette
import com.example.data.model.UserPreferences
import com.example.ui.components.AppIconThumbnail
import com.example.ui.components.LunTacticalCard
import com.example.ui.components.PastelSectionHeader
import com.example.ui.viewmodel.PermissionsStatus
import androidx.compose.foundation.shape.CutCornerShape

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    preferences: UserPreferences,
    permissions: PermissionsStatus,
    quickChatApps: List<QuickChatAppEntity>,
    installedApps: List<InstalledAppInfo>,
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
    currentAppVersion: String = "1.2.0",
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
            }

            item {
                PastelSectionHeader(title = stringResource(R.string.section_appearance))
            }

            item {
                LunTacticalCard(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    accentColor = MaterialTheme.colorScheme.primary,
                    chamferDp = 16.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.theme_palette_label),
                            style = MaterialTheme.typography.titleSmall
                        )

                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            PaletteCard(
                                name = stringResource(R.string.palette_crimson),
                                primaryDot = Color(0xFFFF2E55),
                                secondaryDot = Color(0xFF00E5FF),
                                selected = preferences.themePalette == ThemePalette.CRIMSON_MECHA,
                                onClick = { onSelectPalette(ThemePalette.CRIMSON_MECHA) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("palette_crimson")
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                PaletteCard(
                                    name = stringResource(R.string.palette_lavender),
                                    primaryDot = Color(0xFF7461E4),
                                    secondaryDot = Color(0xFF33A982),
                                    selected = preferences.themePalette == ThemePalette.LAVENDER_MINT,
                                    onClick = { onSelectPalette(ThemePalette.LAVENDER_MINT) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("palette_lavender")
                                )
                                PaletteCard(
                                    name = stringResource(R.string.palette_sakura),
                                    primaryDot = Color(0xFFD9648B),
                                    secondaryDot = Color(0xFFE29368),
                                    selected = preferences.themePalette == ThemePalette.SAKURA_PEACH,
                                    onClick = { onSelectPalette(ThemePalette.SAKURA_PEACH) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("palette_sakura")
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                PaletteCard(
                                    name = stringResource(R.string.palette_sky),
                                    primaryDot = Color(0xFF4F8FD9),
                                    secondaryDot = Color(0xFFC99A3B),
                                    selected = preferences.themePalette == ThemePalette.SKY_CREAM,
                                    onClick = { onSelectPalette(ThemePalette.SKY_CREAM) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("palette_sky")
                                )
                                PaletteCard(
                                    name = stringResource(R.string.palette_sage),
                                    primaryDot = Color(0xFF4E9A72),
                                    secondaryDot = Color(0xFFC9905B),
                                    selected = preferences.themePalette == ThemePalette.SAGE_SAND,
                                    onClick = { onSelectPalette(ThemePalette.SAGE_SAND) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("palette_sage")
                                )
                            }
                        }

                        Text(
                            text = stringResource(R.string.dark_mode_label),
                            style = MaterialTheme.typography.titleSmall
                        )

                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(
                                Triple(DarkModeOption.SYSTEM, R.string.dark_mode_system, Icons.Filled.SettingsBrightness),
                                Triple(DarkModeOption.LIGHT, R.string.dark_mode_light, Icons.Filled.LightMode),
                                Triple(DarkModeOption.DARK, R.string.dark_mode_dark, Icons.Filled.DarkMode)
                            ).forEach { (option, labelRes, icon) ->
                                FilterChip(
                                    selected = preferences.darkModeOption == option,
                                    onClick = { onSelectDarkMode(option) },
                                    leadingIcon = {
                                        Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp))
                                    },
                                    label = { Text(stringResource(labelRes)) },
                                    modifier = Modifier.testTag("dark_mode_${option.name.lowercase()}")
                                )
                            }
                        }
                    }
                }
            }

            item {
                PastelSectionHeader(title = stringResource(R.string.section_app_icon))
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
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(58.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(Color.White)
                                    .border(
                                        width = 1.5.dp,
                                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.45f),
                                        shape = RoundedCornerShape(16.dp)
                                    )
                            ) {
                                if (customAppIcon != null) {
                                    Image(
                                        bitmap = customAppIcon.asImageBitmap(),
                                        contentDescription = stringResource(R.string.icon_custom_label),
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    Image(
                                        painter = painterResource(id = R.drawable.ic_launcher_logo),
                                        contentDescription = stringResource(R.string.icon_default_label),
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (customAppIcon != null) {
                                        stringResource(R.string.icon_custom_label)
                                    } else {
                                        stringResource(R.string.icon_default_label)
                                    },
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = stringResource(R.string.icon_custom_desc),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilledTonalButton(
                                onClick = {
                                    iconPickerLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                modifier = Modifier.testTag("upload_custom_icon_button")
                            ) {
                                Text(stringResource(R.string.icon_upload_btn))
                            }

                            if (customAppIcon != null) {
                                FilledTonalButton(
                                    onClick = onPinCustomIconShortcut,
                                    shape = RoundedCornerShape(12.dp),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                    modifier = Modifier.testTag("pin_custom_icon_shortcut_button")
                                ) {
                                    Text(stringResource(R.string.icon_pin_shortcut_btn))
                                }

                                TextButton(
                                    onClick = onResetCustomIcon,
                                    shape = RoundedCornerShape(12.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                    modifier = Modifier.testTag("reset_custom_icon_button")
                                ) {
                                    Text(stringResource(R.string.icon_reset_btn))
                                }
                            }
                        }
                    }
                }
            }

            item {
                PastelSectionHeader(title = stringResource(R.string.section_floating_overlay))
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
                        Text(
                            text = stringResource(R.string.overlay_style_label),
                            style = MaterialTheme.typography.titleSmall
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
            }

            item {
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
            }

            item {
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
            }

            item {
                PastelSectionHeader(title = stringResource(R.string.section_permissions))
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
            }

            item {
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
            }

            item {
                PastelSectionHeader(title = stringResource(R.string.section_app_updates))
            }

            item {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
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
                                .size(40.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_lun_update_download),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Text(
                            text = stringResource(R.string.update_current_version, currentAppVersion),
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.weight(1f)
                        )
                        if (availableUpdate != null) {
                            Button(
                                onClick = onDownloadUpdate,
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                modifier = Modifier.testTag("settings_download_update_button")
                            ) {
                                Text("${stringResource(R.string.update_download_button)} v${availableUpdate.latestVersion}")
                            }
                        } else {
                            FilledTonalButton(
                                onClick = onCheckForUpdates,
                                enabled = !isCheckingUpdate,
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                modifier = Modifier.testTag("check_updates_button")
                            ) {
                                Text(
                                    if (isCheckingUpdate) {
                                        stringResource(R.string.update_checking)
                                    } else {
                                        stringResource(R.string.update_check_button)
                                    }
                                )
                            }
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(12.dp)) }
        }
    }

    if (showChatPicker) {
        val existing = remember(quickChatApps) { quickChatApps.map { it.packageName }.toSet() }
        QuickChatPickerSheet(
            installedApps = installedApps.filterNot { it.packageName in existing },
            onSelect = { app ->
                onAddQuickChatApp(app)
                showChatPicker = false
            },
            onDismiss = { showChatPicker = false }
        )
    }
}

@Composable
private fun PaletteCard(
    name: String,
    primaryDot: Color,
    secondaryDot: Color,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerLowest
        },
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                shape = RoundedCornerShape(16.dp)
            )
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy((-4).dp)) {
                Box(
                    modifier = Modifier
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(primaryDot)
                )
                Box(
                    modifier = Modifier
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(secondaryDot)
                )
            }
            Text(
                text = name,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (selected) {
                Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
private fun PermissionRow(
    label: String,
    granted: Boolean,
    onGrant: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier
                .weight(1f)
                .padding(end = 8.dp)
        )
        if (granted) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.CheckCircle,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = stringResource(R.string.perm_granted),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.secondary
                )
            }
        } else {
            FilledTonalButton(
                onClick = onGrant,
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
            ) {
                Text(stringResource(R.string.perm_grant_action))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QuickChatPickerSheet(
    installedApps: List<InstalledAppInfo>,
    onSelect: (InstalledAppInfo) -> Unit,
    onDismiss: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(installedApps, query) {
        if (query.isBlank()) installedApps
        else installedApps.filter {
            it.label.contains(query, ignoreCase = true) ||
                it.packageName.contains(query, ignoreCase = true)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = stringResource(R.string.manage_chat_apps),
                style = MaterialTheme.typography.titleLarge
            )
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text(stringResource(R.string.search_games_hint)) },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            )
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(340.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(filtered, key = { it.packageName }) { app ->
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(MaterialTheme.shapes.small)
                            .clickable { onSelect(app) }
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            AppIconThumbnail(app.packageName, app.label, size = 38.dp)
                            Text(
                                text = app.label,
                                style = MaterialTheme.typography.titleSmall,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}
