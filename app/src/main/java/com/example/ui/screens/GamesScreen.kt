package com.example.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.annotation.DrawableRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.GameProfileEntity
import com.example.data.model.GameGenrePreset
import com.example.data.model.GraphicsPreset
import com.example.data.model.InstalledAppInfo
import com.example.data.model.PerformanceMode
import com.example.system.PotatoDownscaleReport
import com.example.ui.components.AppIconThumbnail
import com.example.ui.components.LunTacticalCard
import com.example.ui.theme.TelemetryNumberSmall
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.border

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun GamesScreen(
    gameProfiles: List<GameProfileEntity>,
    installedApps: List<InstalledAppInfo>,
    onAddGame: (InstalledAppInfo) -> Unit,
    onSaveProfile: (GameProfileEntity) -> Unit,
    onRemoveProfile: (String) -> Unit,
    onComputeRecommendation: (GameProfileEntity) -> GameProfileEntity,
    onApplyGenrePreset: (GameProfileEntity, GameGenrePreset) -> GameProfileEntity,
    onTogglePotatoMode: (GameProfileEntity) -> Unit = {},
    onBuildPotatoReport: (GameProfileEntity) -> PotatoDownscaleReport? = { null },
    onCopyPotatoAdbCommand: (GameProfileEntity) -> Unit = {},
    onCopyPotatoResetCommand: (GameProfileEntity) -> Unit = {},
    onLaunchGame: (GameProfileEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    var editingProfile by remember { mutableStateOf<GameProfileEntity?>(null) }
    var showAddAppSheet by remember { mutableStateOf(false) }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 640.dp),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "[ GAME DECK // PROFILE MATRIX ]",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = stringResource(R.string.games_title).uppercase(),
                            style = MaterialTheme.typography.headlineMedium
                        )
                        Text(
                            text = stringResource(R.string.games_subtitle),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    FilledTonalButton(
                        onClick = { showAddAppSheet = true },
                        shape = CutCornerShape(topStart = 10.dp, topEnd = 2.dp, bottomEnd = 10.dp, bottomStart = 2.dp),
                        modifier = Modifier.testTag("add_game_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Add,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(text = stringResource(R.string.add_game_button).uppercase())
                    }
                }
            }

            if (gameProfiles.isEmpty()) {
                item {
                    Surface(
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(64.dp)
                                    .clip(RoundedCornerShape(20.dp))
                                    .background(MaterialTheme.colorScheme.primaryContainer),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    painter = painterResource(id = R.drawable.ic_lun_nav_games),
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(34.dp)
                                )
                            }
                            Text(
                                text = stringResource(R.string.empty_games_title),
                                style = MaterialTheme.typography.titleLarge
                            )
                            Text(
                                text = stringResource(R.string.empty_games_body),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Button(
                                onClick = { showAddAppSheet = true },
                                shape = RoundedCornerShape(16.dp)
                            ) {
                                Icon(Icons.Filled.Add, contentDescription = null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.add_game_button))
                            }
                        }
                    }
                }
            } else {
                items(gameProfiles, key = { it.packageName }) { profile ->
                    GameProfileCard(
                        profile = profile,
                        onConfigure = { editingProfile = profile },
                        onTogglePotato = { onTogglePotatoMode(profile) },
                        onLaunch = { onLaunchGame(profile) }
                    )
                }
            }

            item { Spacer(modifier = Modifier.height(12.dp)) }
        }
    }

    editingProfile?.let { current ->
        GameProfileEditorSheet(
            initial = current,
            onDismiss = { editingProfile = null },
            onAutoRecommend = onComputeRecommendation,
            onApplyGenrePreset = onApplyGenrePreset,
            onBuildPotatoReport = onBuildPotatoReport,
            onCopyPotatoAdbCommand = onCopyPotatoAdbCommand,
            onCopyPotatoResetCommand = onCopyPotatoResetCommand,
            onSave = { updated ->
                onSaveProfile(updated)
                editingProfile = null
            },
            onRemove = {
                onRemoveProfile(current.packageName)
                editingProfile = null
            }
        )
    }

    if (showAddAppSheet) {
        val existingPackages = remember(gameProfiles) { gameProfiles.map { it.packageName }.toSet() }
        AddGamePickerSheet(
            installedApps = installedApps.filterNot { it.packageName in existingPackages },
            onSelect = { app ->
                onAddGame(app)
                showAddAppSheet = false
            },
            onDismiss = { showAddAppSheet = false }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GameProfileCard(
    profile: GameProfileEntity,
    onConfigure: () -> Unit,
    onTogglePotato: () -> Unit,
    onLaunch: () -> Unit
) {
    val isPotatoActive = profile.resolutionScalePercent < 75 ||
        profile.graphicsPreset == GraphicsPreset.POTATO_BURIK.name ||
        profile.graphicsPreset == GraphicsPreset.ULTRA_POTATO.name

    val perfLabel = when (profile.performanceMode) {
        PerformanceMode.PERFORMANCE.name -> stringResource(R.string.mode_performance)
        PerformanceMode.SAVER.name -> stringResource(R.string.mode_saver)
        else -> stringResource(R.string.mode_balanced)
    }

    val potatoAmber = Color(0xFFFFB830)
    val perfAccent = when {
        isPotatoActive -> potatoAmber
        profile.performanceMode == PerformanceMode.PERFORMANCE.name -> MaterialTheme.colorScheme.primary
        profile.performanceMode == PerformanceMode.SAVER.name -> MaterialTheme.colorScheme.tertiary
        else -> MaterialTheme.colorScheme.secondary
    }

    val gfxDisplay = when (profile.graphicsPreset) {
        GraphicsPreset.POTATO_BURIK.name -> stringResource(R.string.graphics_potato_burik).uppercase()
        GraphicsPreset.ULTRA_POTATO.name -> stringResource(R.string.graphics_ultra_potato).uppercase()
        else -> profile.graphicsPreset
    }

    LunTacticalCard(
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        accentColor = perfAccent,
        active = isPotatoActive || profile.performanceMode == PerformanceMode.PERFORMANCE.name,
        chamferDp = 16.dp,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("game_card_${profile.packageName}")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                AppIconThumbnail(
                    packageName = profile.packageName,
                    label = profile.displayName,
                    size = 52.dp
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = profile.displayName.uppercase(),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "[ ${perfLabel.uppercase()} // $gfxDisplay (${profile.resolutionScalePercent}%) // ${profile.targetFps} FPS ]",
                        style = TelemetryNumberSmall,
                        color = perfAccent
                    )
                }
                FilledTonalIconButton(
                    onClick = onConfigure,
                    shape = CutCornerShape(topStart = 8.dp, topEnd = 2.dp, bottomEnd = 8.dp, bottomStart = 2.dp),
                    modifier = Modifier.testTag("configure_game_${profile.packageName}")
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_lun_nav_settings),
                        contentDescription = stringResource(R.string.configure_profile),
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            // 1-TAP POTATO / MODE GRAFIK BURIK QUICK BAR
            val potatoShape = CutCornerShape(topStart = 8.dp, bottomEnd = 8.dp)
            val pixelSavedPct = (100 - ((profile.resolutionScalePercent * profile.resolutionScalePercent) / 100)).coerceIn(0, 88)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(potatoShape)
                    .background(
                        if (isPotatoActive) potatoAmber.copy(alpha = 0.16f)
                        else MaterialTheme.colorScheme.surfaceContainerLowest
                    )
                    .border(
                        width = 1.dp,
                        color = if (isPotatoActive) potatoAmber.copy(alpha = 0.7f)
                        else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                        shape = potatoShape
                    )
                    .clickable(onClick = onTogglePotato)
                    .padding(horizontal = 12.dp, vertical = 9.dp)
                    .testTag("toggle_potato_mode_${profile.packageName}"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_lun_graphics_magic),
                        contentDescription = null,
                        tint = if (isPotatoActive) potatoAmber else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                    Column {
                        Text(
                            text = if (isPotatoActive) {
                                stringResource(
                                    R.string.potato_card_active_title,
                                    profile.resolutionScalePercent,
                                    pixelSavedPct
                                )
                            } else {
                                stringResource(R.string.potato_card_inactive_title)
                            },
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (isPotatoActive) potatoAmber else MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = stringResource(R.string.potato_card_subtitle),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 10.sp
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .clip(potatoShape)
                        .background(
                            if (isPotatoActive) potatoAmber
                            else MaterialTheme.colorScheme.surfaceContainerHigh
                        )
                        .padding(horizontal = 9.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = if (isPotatoActive) "ON • ${profile.resolutionScalePercent}%" else "AKTIFKAN",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.ExtraBold,
                        color = if (isPotatoActive) Color(0xFF141824) else MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 10.sp
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    if (isPotatoActive) {
                        MiniFeatureBadge(
                            R.drawable.ic_lun_graphics_magic,
                            stringResource(R.string.badge_potato_gfx, profile.resolutionScalePercent)
                        )
                    }
                    if (profile.totalPlaytimeMinutes > 0) {
                        val playLabel = if (profile.totalPlaytimeMinutes >= 60) {
                            stringResource(
                                R.string.playtime_hours_mins_format,
                                profile.totalPlaytimeMinutes / 60,
                                profile.totalPlaytimeMinutes % 60
                            )
                        } else {
                            stringResource(R.string.playtime_mins_format, profile.totalPlaytimeMinutes)
                        }
                        MiniFeatureBadge(R.drawable.ic_lun_timer_play, playLabel)
                    }
                    if (profile.enableFocusMode) {
                        MiniFeatureBadge(R.drawable.ic_lun_focus_shield, "DND")
                    }
                    if (profile.networkPriorityMonitor) {
                        MiniFeatureBadge(R.drawable.ic_lun_network_ping, stringResource(R.string.badge_ping))
                    }
                    if (profile.pauseAutoSync) {
                        MiniFeatureBadge(R.drawable.ic_lun_cleaner_broom, stringResource(R.string.badge_nosync))
                    }
                    if (profile.lockBrightness) {
                        MiniFeatureBadge(
                            R.drawable.ic_lun_brightness_lock,
                            stringResource(R.string.badge_brightness_lock, profile.targetBrightnessPercent)
                        )
                    }
                    if (profile.autoRestoreOnExit) {
                        MiniFeatureBadge(R.drawable.ic_lun_restore_normal, stringResource(R.string.badge_restore))
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))

                Button(
                    onClick = onLaunch,
                    shape = CutCornerShape(topStart = 12.dp, topEnd = 2.dp, bottomEnd = 12.dp, bottomStart = 2.dp),
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 9.dp),
                    modifier = Modifier.testTag("launch_game_${profile.packageName}")
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_lun_play_launch),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.launch_game).uppercase(),
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun MiniFeatureBadge(@DrawableRes iconRes: Int, text: String) {
    Surface(
        shape = CutCornerShape(topStart = 6.dp, topEnd = 2.dp, bottomEnd = 6.dp, bottomStart = 2.dp),
        color = MaterialTheme.colorScheme.secondaryContainer
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                painter = painterResource(id = iconRes),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(13.dp)
            )
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer
            )
        }
    }
}
