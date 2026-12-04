package com.example.ui.screens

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
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.model.RecordedVideoItem
import com.example.data.model.RecorderAudioSource
import com.example.data.model.RecorderBitrate
import com.example.data.model.RecorderFps
import com.example.data.model.RecorderResolution
import com.example.data.model.UserPreferences
import com.example.ui.components.LunTacticalCard
import com.example.ui.theme.TelemetryNumberSmall
import com.example.ui.viewmodel.PermissionsStatus
import java.util.Locale
import kotlin.math.roundToInt

private val TacticalButtonShape = CutCornerShape(topStart = 12.dp, topEnd = 2.dp, bottomEnd = 12.dp, bottomStart = 2.dp)
private val TacticalOptionShape = CutCornerShape(topStart = 10.dp, topEnd = 2.dp, bottomEnd = 10.dp, bottomStart = 2.dp)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RecorderScreen(
    preferences: UserPreferences,
    permissions: PermissionsStatus,
    isRecording: Boolean,
    recordingElapsedSeconds: Int,
    isFloatingOverlayActive: Boolean,
    recordedVideos: List<RecordedVideoItem>,
    onToggleRecording: () -> Unit,
    onTakeScreenshot: () -> Unit,
    onToggleFloatingOverlay: () -> Unit,
    onSelectAudioSource: (RecorderAudioSource) -> Unit,
    onChangeMicGain: (Int) -> Unit,
    onSelectResolution: (RecorderResolution) -> Unit,
    onSelectFps: (RecorderFps) -> Unit,
    onSelectBitrate: (RecorderBitrate) -> Unit,
    onRequestAudioPermission: () -> Unit,
    onPlayVideo: (RecordedVideoItem) -> Unit,
    onShareVideo: (RecordedVideoItem) -> Unit,
    onDeleteVideo: (RecordedVideoItem) -> Unit,
    modifier: Modifier = Modifier
) {
    val formattedTimer = formatTimerSeconds(recordingElapsedSeconds)
    val audioShortLabel = when (preferences.recorderAudioSource) {
        RecorderAudioSource.INTERNAL_AND_MIC -> stringResource(R.string.recorder_audio_both_short)
        RecorderAudioSource.INTERNAL_ONLY -> stringResource(R.string.recorder_audio_internal_short)
        RecorderAudioSource.MIC_ONLY -> stringResource(R.string.recorder_audio_mic_short)
        RecorderAudioSource.MUTE -> stringResource(R.string.recorder_audio_mute_short)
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
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "[ CAPTURE DECK // MEDIA ENGINE ]",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = stringResource(R.string.recorder_screen_title).uppercase(),
                        style = MaterialTheme.typography.headlineMedium
                    )
                    Text(
                        text = stringResource(R.string.recorder_screen_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // 1. HERO RECORDER CONTROL CARD
            item {
                val statusAccent = if (isRecording) {
                    Color(0xFFFF2E55)
                } else {
                    MaterialTheme.colorScheme.primary
                }
                LunTacticalCard(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    accentColor = statusAccent,
                    active = isRecording,
                    chamferDp = 16.dp,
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
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CutCornerShape(2.dp))
                                        .background(if (isRecording) Color(0xFFFF2E55) else Color(0xFF00F5A0))
                                )
                                Text(
                                    text = if (isRecording) {
                                        stringResource(R.string.recorder_status_recording, formattedTimer).uppercase()
                                    } else {
                                        stringResource(R.string.recorder_status_ready).uppercase()
                                    },
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isRecording) Color(0xFFFF4D6D) else MaterialTheme.colorScheme.onSurface
                                )
                            }

                            Surface(
                                shape = CutCornerShape(topStart = 8.dp, topEnd = 2.dp, bottomEnd = 8.dp, bottomStart = 2.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer
                            ) {
                                Text(
                                    text = "${preferences.recorderResolution.labelShort} • ${preferences.recorderFps.fps}FPS • $audioShortLabel".uppercase(),
                                    style = TelemetryNumberSmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Button(
                                onClick = onToggleRecording,
                                shape = TacticalButtonShape,
                                colors = if (isRecording) {
                                    ButtonDefaults.buttonColors(
                                        containerColor = Color(0xFFFF2E55),
                                        contentColor = Color.White
                                    )
                                } else {
                                    ButtonDefaults.buttonColors()
                                },
                                modifier = Modifier
                                    .weight(1.25f)
                                    .height(48.dp)
                                    .testTag("recorder_start_stop_button")
                            ) {
                                Icon(
                                    painter = painterResource(id = R.drawable.ic_lun_screen_record),
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = if (isRecording) {
                                        stringResource(R.string.overlay_record_stop_btn, formattedTimer).uppercase()
                                    } else {
                                        stringResource(R.string.recorder_start_button).uppercase()
                                    },
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            FilledTonalButton(
                                onClick = onTakeScreenshot,
                                shape = TacticalButtonShape,
                                modifier = Modifier
                                    .weight(0.9f)
                                    .height(48.dp)
                                    .testTag("recorder_screenshot_button")
                            ) {
                                Icon(
                                    painter = painterResource(id = R.drawable.ic_lun_screenshot),
                                    contentDescription = null,
                                    modifier = Modifier.size(17.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = stringResource(R.string.overlay_screenshot_btn).uppercase(),
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.recorder_overlay_shortcut_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            FilledTonalButton(
                                onClick = onToggleFloatingOverlay,
                                shape = TacticalOptionShape,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier.testTag("recorder_toggle_overlay_button")
                            ) {
                                Text(
                                    text = if (isFloatingOverlayActive) {
                                        stringResource(R.string.recorder_overlay_active_btn).uppercase()
                                    } else {
                                        stringResource(R.string.recorder_overlay_enable_btn).uppercase()
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }

            // 2. AUDIO SOURCE CONFIGURATION CARD
            item {
                LunTacticalCard(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    accentColor = MaterialTheme.colorScheme.primary,
                    chamferDp = 16.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "[ AUDIO MATRIX // SUMBER SUARA ]",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = stringResource(R.string.recorder_audio_section_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = stringResource(R.string.recorder_audio_section_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        if (preferences.recorderAudioSource != RecorderAudioSource.MUTE &&
                            !permissions.hasRecordAudioPermission
                        ) {
                            Surface(
                                shape = TacticalOptionShape,
                                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.75f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = stringResource(R.string.recorder_mic_perm_needed_title),
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onErrorContainer
                                        )
                                        Text(
                                            text = stringResource(R.string.recorder_mic_perm_needed_desc),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onErrorContainer
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Button(
                                        onClick = onRequestAudioPermission,
                                        shape = TacticalOptionShape,
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                        modifier = Modifier.testTag("recorder_grant_mic_button")
                                    ) {
                                        Text(
                                            text = stringResource(R.string.perm_grant_action).uppercase(),
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }

                        AudioSourceOptionTile(
                            title = stringResource(R.string.recorder_audio_both_title),
                            subtitle = stringResource(R.string.recorder_audio_both_desc),
                            badge = "GAME + MIC",
                            icon = Icons.Filled.Mic,
                            selected = preferences.recorderAudioSource == RecorderAudioSource.INTERNAL_AND_MIC,
                            onClick = { onSelectAudioSource(RecorderAudioSource.INTERNAL_AND_MIC) },
                            testTag = "audio_source_both"
                        )

                        AudioSourceOptionTile(
                            title = stringResource(R.string.recorder_audio_internal_title),
                            subtitle = stringResource(R.string.recorder_audio_internal_desc),
                            badge = "INTERNAL",
                            icon = Icons.Filled.VolumeUp,
                            selected = preferences.recorderAudioSource == RecorderAudioSource.INTERNAL_ONLY,
                            onClick = { onSelectAudioSource(RecorderAudioSource.INTERNAL_ONLY) },
                            testTag = "audio_source_internal"
                        )

                        AudioSourceOptionTile(
                            title = stringResource(R.string.recorder_audio_mic_title),
                            subtitle = stringResource(R.string.recorder_audio_mic_desc),
                            badge = "MIC ONLY",
                            icon = Icons.Filled.Mic,
                            selected = preferences.recorderAudioSource == RecorderAudioSource.MIC_ONLY,
                            onClick = { onSelectAudioSource(RecorderAudioSource.MIC_ONLY) },
                            testTag = "audio_source_mic"
                        )

                        AudioSourceOptionTile(
                            title = stringResource(R.string.recorder_audio_mute_title),
                            subtitle = stringResource(R.string.recorder_audio_mute_desc),
                            badge = "MUTE",
                            icon = Icons.Filled.MicOff,
                            selected = preferences.recorderAudioSource == RecorderAudioSource.MUTE,
                            onClick = { onSelectAudioSource(RecorderAudioSource.MUTE) },
                            testTag = "audio_source_mute"
                        )

                        if (preferences.recorderAudioSource == RecorderAudioSource.INTERNAL_AND_MIC ||
                            preferences.recorderAudioSource == RecorderAudioSource.MIC_ONLY
                        ) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = stringResource(R.string.recorder_mic_gain_label),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "${preferences.recorderMicGainPercent}%",
                                    style = TelemetryNumberSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Slider(
                                value = preferences.recorderMicGainPercent.toFloat(),
                                onValueChange = { onChangeMicGain((it / 5f).roundToInt() * 5) },
                                valueRange = 50f..150f,
                                modifier = Modifier.testTag("recorder_mic_gain_slider")
                            )
                            Text(
                                text = stringResource(R.string.recorder_mic_gain_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // 3. VIDEO QUALITY CONFIGURATION CARD (RESOLUTION, FPS, BITRATE)
            item {
                val estMbPerMinute = ((preferences.recorderBitrate.bps / 8f) * 60f / (1024f * 1024f)).roundToInt()
                LunTacticalCard(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    accentColor = MaterialTheme.colorScheme.secondary,
                    chamferDp = 16.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "[ VIDEO ENCODER // KUALITAS REKAMAN ]",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = stringResource(R.string.recorder_video_section_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )

                        // Resolution
                        Text(
                            text = stringResource(R.string.recorder_resolution_label),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(
                                RecorderResolution.RES_720P to stringResource(R.string.recorder_res_720p),
                                RecorderResolution.RES_1080P to stringResource(R.string.recorder_res_1080p),
                                RecorderResolution.RES_NATIVE to stringResource(R.string.recorder_res_native)
                            ).forEach { (res, label) ->
                                FilterChip(
                                    selected = preferences.recorderResolution == res,
                                    onClick = { onSelectResolution(res) },
                                    shape = TacticalOptionShape,
                                    label = { Text(label) },
                                    modifier = Modifier.testTag("recorder_res_${res.name}")
                                )
                            }
                        }

                        // Frame rate
                        Text(
                            text = stringResource(R.string.recorder_fps_label),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            RecorderFps.entries.forEach { fpsItem ->
                                FilterChip(
                                    selected = preferences.recorderFps == fpsItem,
                                    onClick = { onSelectFps(fpsItem) },
                                    shape = TacticalOptionShape,
                                    label = { Text("${fpsItem.fps} FPS") },
                                    modifier = Modifier.testTag("recorder_fps_${fpsItem.fps}")
                                )
                            }
                        }

                        // Bitrate
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.recorder_bitrate_label),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = stringResource(R.string.recorder_bitrate_estimate, estMbPerMinute),
                                style = TelemetryNumberSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            RecorderBitrate.entries.forEach { br ->
                                FilterChip(
                                    selected = preferences.recorderBitrate == br,
                                    onClick = { onSelectBitrate(br) },
                                    shape = TacticalOptionShape,
                                    label = { Text(br.mbpsLabel) },
                                    modifier = Modifier.testTag("recorder_bitrate_${br.name}")
                                )
                            }
                        }
                    }
                }
            }

            // 4. RECORDED VIDEOS GALLERY SECTION
            item {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "[ GALLERY // MOVIES/LUNBOOSTER ]",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = stringResource(R.string.recorder_gallery_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            if (recordedVideos.isEmpty()) {
                item {
                    LunTacticalCard(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        accentColor = MaterialTheme.colorScheme.outline,
                        chamferDp = 14.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_lun_screen_record),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(28.dp)
                            )
                            Text(
                                text = stringResource(R.string.recorder_gallery_empty_title),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = stringResource(R.string.recorder_gallery_empty_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                items(recordedVideos, key = { it.id }) { item ->
                    RecordedVideoCard(
                        item = item,
                        onPlay = { onPlayVideo(item) },
                        onShare = { onShareVideo(item) },
                        onDelete = { onDeleteVideo(item) }
                    )
                }
            }

            item { Spacer(modifier = Modifier.height(12.dp)) }
        }
    }
}

@Composable
private fun AudioSourceOptionTile(
    title: String,
    subtitle: String,
    badge: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    val borderColor = if (selected) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)
    }
    val containerColor = if (selected) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f)
    } else {
        MaterialTheme.colorScheme.surfaceContainer
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(TacticalOptionShape)
            .background(containerColor)
            .border(1.2.dp, borderColor, TacticalOptionShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 11.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(TacticalOptionShape)
                .background(
                    if (selected) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.surfaceContainerHighest
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
        }

        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Surface(
                    shape = CutCornerShape(topStart = 5.dp, topEnd = 1.dp, bottomEnd = 5.dp, bottomStart = 1.dp),
                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondaryContainer
                ) {
                    Text(
                        text = badge,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (selected) {
            Icon(
                imageVector = Icons.Filled.Check,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun RecordedVideoCard(
    item: RecordedVideoItem,
    onPlay: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit
) {
    val sizeMb = item.sizeBytes / (1024f * 1024f)
    val durationSec = (item.durationMs / 1000L).toInt().coerceAtLeast(0)
    val durationStr = formatTimerSeconds(durationSec)

    LunTacticalCard(
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        accentColor = MaterialTheme.colorScheme.primary,
        chamferDp = 14.dp,
        onClick = onPlay,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(TacticalOptionShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.PlayArrow,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(24.dp)
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.displayName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = String.format(Locale.US, "%s • %.1f MB", durationStr, sizeMb),
                    style = TelemetryNumberSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            FilledTonalIconButton(
                onClick = onShare,
                shape = TacticalOptionShape,
                modifier = Modifier.size(36.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Share,
                    contentDescription = stringResource(R.string.recorder_share_video),
                    modifier = Modifier.size(17.dp)
                )
            }

            FilledTonalIconButton(
                onClick = onDelete,
                shape = TacticalOptionShape,
                modifier = Modifier.size(36.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.DeleteOutline,
                    contentDescription = stringResource(R.string.recorder_delete_video),
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

private fun formatTimerSeconds(seconds: Int): String {
    val mins = seconds / 60
    val secs = seconds % 60
    return String.format(Locale.US, "%02d:%02d", mins, secs)
}
