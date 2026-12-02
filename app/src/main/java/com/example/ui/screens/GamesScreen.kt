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
import com.example.ui.components.AppIconThumbnail
import com.example.ui.components.LunTacticalCard
import com.example.ui.theme.TelemetryNumberSmall
import androidx.compose.ui.unit.sp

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
    onLaunch: () -> Unit
) {
    val perfLabel = when (profile.performanceMode) {
        PerformanceMode.PERFORMANCE.name -> stringResource(R.string.mode_performance)
        PerformanceMode.SAVER.name -> stringResource(R.string.mode_saver)
        else -> stringResource(R.string.mode_balanced)
    }

    val perfAccent = when (profile.performanceMode) {
        PerformanceMode.PERFORMANCE.name -> MaterialTheme.colorScheme.primary
        PerformanceMode.SAVER.name -> MaterialTheme.colorScheme.tertiary
        else -> MaterialTheme.colorScheme.secondary
    }

    LunTacticalCard(
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        accentColor = perfAccent,
        active = profile.performanceMode == PerformanceMode.PERFORMANCE.name,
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
                        text = "[ ${perfLabel.uppercase()} // ${profile.graphicsPreset} // ${profile.targetFps} FPS ]",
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

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun GameProfileEditorSheet(
    initial: GameProfileEntity,
    onDismiss: () -> Unit,
    onAutoRecommend: (GameProfileEntity) -> GameProfileEntity,
    onApplyGenrePreset: (GameProfileEntity, GameGenrePreset) -> GameProfileEntity,
    onSave: (GameProfileEntity) -> Unit,
    onRemove: () -> Unit
) {
    var draft by remember(initial) { mutableStateOf(initial) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                AppIconThumbnail(draft.packageName, draft.displayName, size = 44.dp)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = draft.displayName,
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = stringResource(R.string.game_profile_sheet_title),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Text(
                text = stringResource(R.string.preset_quick_label),
                style = MaterialTheme.typography.titleSmall
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    GameGenrePreset.MOBA_PING to R.string.preset_moba,
                    GameGenrePreset.HEAVY_OPEN_WORLD to R.string.preset_heavy,
                    GameGenrePreset.CASUAL_SAVER to R.string.preset_casual
                ).forEach { (preset, labelRes) ->
                    FilterChip(
                        selected = draft.genrePreset == preset.name,
                        onClick = { draft = onApplyGenrePreset(draft, preset) },
                        label = { Text(stringResource(labelRes)) }
                    )
                }
            }

            FilledTonalButton(
                onClick = { draft = onAutoRecommend(draft) },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("auto_recommend_profile_button")
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_lun_graphics_magic),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.apply_recommended))
            }

            Text(
                text = stringResource(R.string.performance_mode_label),
                style = MaterialTheme.typography.titleSmall
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    PerformanceMode.SAVER to R.string.mode_saver,
                    PerformanceMode.BALANCED to R.string.mode_balanced,
                    PerformanceMode.PERFORMANCE to R.string.mode_performance
                ).forEach { (mode, resId) ->
                    FilterChip(
                        selected = draft.performanceMode == mode.name,
                        onClick = { draft = draft.copy(performanceMode = mode.name) },
                        label = { Text(stringResource(resId)) }
                    )
                }
            }

            Text(
                text = stringResource(R.string.graphics_preset_label),
                style = MaterialTheme.typography.titleSmall
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    GraphicsPreset.AUTO to R.string.graphics_auto,
                    GraphicsPreset.SMOOTH to R.string.graphics_smooth,
                    GraphicsPreset.BALANCED to R.string.graphics_balanced,
                    GraphicsPreset.HD to R.string.graphics_hd
                ).forEach { (preset, resId) ->
                    FilterChip(
                        selected = draft.graphicsPreset == preset.name,
                        onClick = { draft = draft.copy(graphicsPreset = preset.name) },
                        label = { Text(stringResource(resId)) }
                    )
                }
            }

            Text(
                text = stringResource(R.string.target_fps_label),
                style = MaterialTheme.typography.titleSmall
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(30, 60, 90, 120).forEach { fps ->
                    FilterChip(
                        selected = draft.targetFps == fps,
                        onClick = { draft = draft.copy(targetFps = fps) },
                        label = { Text("$fps FPS") }
                    )
                }
            }

            Text(
                text = "${stringResource(R.string.resolution_scale_label)}: ${draft.resolutionScalePercent}%",
                style = MaterialTheme.typography.titleSmall
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(75, 85, 90, 100).forEach { scale ->
                    FilterChip(
                        selected = draft.resolutionScalePercent == scale,
                        onClick = { draft = draft.copy(resolutionScalePercent = scale) },
                        label = { Text("$scale%") }
                    )
                }
            }

            Text(
                text = stringResource(R.string.advisor_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            ProfileSwitchRow(
                label = stringResource(R.string.profile_focus_toggle),
                checked = draft.enableFocusMode,
                onCheckedChange = { draft = draft.copy(enableFocusMode = it, genrePreset = GameGenrePreset.CUSTOM.name) }
            )
            ProfileSwitchRow(
                label = stringResource(R.string.profile_network_toggle),
                checked = draft.networkPriorityMonitor,
                onCheckedChange = { draft = draft.copy(networkPriorityMonitor = it, genrePreset = GameGenrePreset.CUSTOM.name) }
            )
            ProfileSwitchRow(
                label = stringResource(R.string.profile_sync_toggle),
                checked = draft.pauseAutoSync,
                onCheckedChange = { draft = draft.copy(pauseAutoSync = it, genrePreset = GameGenrePreset.CUSTOM.name) }
            )
            ProfileSwitchRow(
                label = stringResource(R.string.profile_cache_toggle),
                checked = draft.autoCleanCache,
                onCheckedChange = { draft = draft.copy(autoCleanCache = it, genrePreset = GameGenrePreset.CUSTOM.name) }
            )
            ProfileSwitchRow(
                label = stringResource(R.string.profile_overlay_toggle),
                checked = draft.launchFloatingOverlay,
                onCheckedChange = { draft = draft.copy(launchFloatingOverlay = it, genrePreset = GameGenrePreset.CUSTOM.name) }
            )
            ProfileSwitchRow(
                label = stringResource(R.string.profile_autorestore_toggle),
                checked = draft.autoRestoreOnExit,
                onCheckedChange = { draft = draft.copy(autoRestoreOnExit = it) }
            )
            ProfileSwitchRow(
                label = stringResource(R.string.profile_lock_brightness_toggle),
                checked = draft.lockBrightness,
                onCheckedChange = { draft = draft.copy(lockBrightness = it) }
            )

            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = stringResource(R.string.profile_brightness_label),
                        style = MaterialTheme.typography.titleSmall
                    )
                    Text(
                        text = "${draft.targetBrightnessPercent}%",
                        style = TelemetryNumberSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Slider(
                    value = draft.targetBrightnessPercent.toFloat(),
                    onValueChange = { draft = draft.copy(targetBrightnessPercent = it.toInt()) },
                    valueRange = 30f..100f
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                TextButton(
                    onClick = onRemove,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Outlined.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.profile_remove))
                }
                Button(
                    onClick = { onSave(draft) },
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .weight(1.6f)
                        .testTag("save_game_profile_button")
                ) {
                    Text(stringResource(R.string.profile_save))
                }
            }
        }
    }
}

@Composable
private fun ProfileSwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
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
                .padding(end = 12.dp)
        )
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddGamePickerSheet(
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
                text = stringResource(R.string.add_apps_dialog_title),
                style = MaterialTheme.typography.titleLarge
            )
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text(stringResource(R.string.search_games_hint)) },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("search_apps_input")
            )
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(360.dp),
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
                            AppIconThumbnail(app.packageName, app.label, size = 40.dp)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = app.label,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = app.packageName,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (app.isGame) {
                                Surface(
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                    shape = RoundedCornerShape(8.dp)
                                ) {
                                    Text(
                                        text = stringResource(R.string.detected_games_badge),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
