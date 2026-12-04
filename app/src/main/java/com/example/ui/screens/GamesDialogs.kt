package com.example.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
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
import com.example.ui.theme.TelemetryNumberSmall
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Restore
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.sp

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun GameProfileEditorSheet(
    initial: GameProfileEntity,
    onDismiss: () -> Unit,
    onAutoRecommend: (GameProfileEntity) -> GameProfileEntity,
    onApplyGenrePreset: (GameProfileEntity, GameGenrePreset) -> GameProfileEntity,
    onBuildPotatoReport: (GameProfileEntity) -> PotatoDownscaleReport? = { null },
    onCopyPotatoAdbCommand: (GameProfileEntity) -> Unit = {},
    onCopyPotatoResetCommand: (GameProfileEntity) -> Unit = {},
    onSave: (GameProfileEntity) -> Unit,
    onRemove: () -> Unit
) {
    var draft by remember(initial) { mutableStateOf(initial) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val potatoAmber = Color(0xFFFFB830)
    val report = remember(draft) { onBuildPotatoReport(draft) }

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
                    GameGenrePreset.POTATO_BURIK to R.string.preset_potato_burik,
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
                    GraphicsPreset.ULTRA_POTATO to (R.string.graphics_ultra_potato to 40),
                    GraphicsPreset.POTATO_BURIK to (R.string.graphics_potato_burik to 50),
                    GraphicsPreset.SMOOTH to (R.string.graphics_smooth to 75),
                    GraphicsPreset.BALANCED to (R.string.graphics_balanced to 90),
                    GraphicsPreset.HD to (R.string.graphics_hd to 100),
                    GraphicsPreset.AUTO to (R.string.graphics_auto to 85)
                ).forEach { (preset, pair) ->
                    val (resId, recommendedScale) = pair
                    FilterChip(
                        selected = draft.graphicsPreset == preset.name,
                        onClick = {
                            draft = draft.copy(
                                graphicsPreset = preset.name,
                                resolutionScalePercent = recommendedScale
                            )
                        },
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
                listOf(
                    40 to "40% (Ultra Burik)",
                    50 to "50% (Burik FPS+)",
                    60 to "60% (Low)",
                    75 to "75%",
                    85 to "85%",
                    100 to "100% (Native)"
                ).forEach { (scale, labelText) ->
                    FilterChip(
                        selected = draft.resolutionScalePercent == scale,
                        onClick = {
                            val updatedGfx = when {
                                scale <= 40 -> GraphicsPreset.ULTRA_POTATO.name
                                scale <= 60 -> GraphicsPreset.POTATO_BURIK.name
                                scale <= 75 -> GraphicsPreset.SMOOTH.name
                                scale < 100 -> GraphicsPreset.BALANCED.name
                                else -> GraphicsPreset.HD.name
                            }
                            draft = draft.copy(
                                resolutionScalePercent = scale,
                                graphicsPreset = updatedGfx
                            )
                        },
                        label = { Text(labelText) }
                    )
                }
            }

            // POTATO GFX ENGINE & DOWNSCALE CALCULATOR CARD
            val tacticalShape = CutCornerShape(topStart = 10.dp, bottomEnd = 10.dp)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(tacticalShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    .border(
                        width = 1.dp,
                        color = if (draft.resolutionScalePercent < 75) potatoAmber.copy(alpha = 0.7f)
                        else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                        shape = tacticalShape
                    )
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_lun_graphics_magic),
                            contentDescription = null,
                            tint = potatoAmber,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = stringResource(R.string.potato_engine_card_title).uppercase(),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.ExtraBold,
                            color = potatoAmber
                        )
                    }
                    if (report != null) {
                        Box(
                            modifier = Modifier
                                .clip(CutCornerShape(topStart = 6.dp, bottomEnd = 6.dp))
                                .background(potatoAmber.copy(alpha = 0.18f))
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = "-${report.gpuLoadReductionPercent}% BEBAN GPU",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.ExtraBold,
                                color = potatoAmber,
                                fontSize = 10.sp
                            )
                        }
                    }
                }

                if (report != null) {
                    Text(
                        text = stringResource(
                            R.string.potato_engine_resolution_readout,
                            report.nativeWidth,
                            report.nativeHeight,
                            report.targetWidth,
                            report.targetHeight,
                            report.scalePercent
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                Text(
                    text = stringResource(R.string.potato_engine_card_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalButton(
                        onClick = { onCopyPotatoAdbCommand(draft) },
                        shape = CutCornerShape(topStart = 8.dp, bottomEnd = 8.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("copy_potato_adb_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.ContentCopy,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.potato_copy_adb_btn),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    TextButton(
                        onClick = { onCopyPotatoResetCommand(draft) },
                        shape = CutCornerShape(topStart = 8.dp, bottomEnd = 8.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier.testTag("copy_potato_reset_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Restore,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = stringResource(R.string.potato_reset_adb_btn),
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }
            }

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
internal fun AddGamePickerSheet(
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
