package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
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
import com.example.ui.viewmodel.PermissionsStatus
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

private val TacticalBoxShape = CutCornerShape(topStart = 10.dp, bottomEnd = 10.dp)
private val TacticalTileShape = CutCornerShape(topStart = 8.dp, bottomEnd = 8.dp)

@Composable
fun RecorderSettingsSectionCard(
    preferences: UserPreferences,
    permissions: PermissionsStatus,
    isRecording: Boolean,
    recordingElapsedSeconds: Int,
    recordedVideos: List<RecordedVideoItem>,
    onToggleRecording: () -> Unit,
    onTakeScreenshot: () -> Unit,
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
    var mainExpanded by rememberSaveable { mutableStateOf(false) }
    var audioExpanded by rememberSaveable { mutableStateOf(true) }
    var videoExpanded by rememberSaveable { mutableStateOf(false) }
    var galleryExpanded by rememberSaveable { mutableStateOf(false) }

    val mainArrowRotation by animateFloatAsState(
        targetValue = if (mainExpanded) 180f else 0f,
        animationSpec = tween(220),
        label = "main_recorder_arrow"
    )

    val activeRed = Color(0xFFFF2E55)
    val accentColor = if (isRecording) activeRed else MaterialTheme.colorScheme.primary

    val audioShortLabel = when (preferences.recorderAudioSource) {
        RecorderAudioSource.INTERNAL_AND_MIC -> stringResource(R.string.recorder_audio_both_short)
        RecorderAudioSource.INTERNAL_ONLY -> stringResource(R.string.recorder_audio_internal_short)
        RecorderAudioSource.MIC_ONLY -> stringResource(R.string.recorder_audio_mic_short)
        RecorderAudioSource.MUTE -> stringResource(R.string.recorder_audio_mute_short)
    }

    val videoSummaryLabel = "${preferences.recorderResolution.labelShort} • ${preferences.recorderFps.fps} FPS • ${preferences.recorderBitrate.mbpsLabel}"

    LunTacticalCard(
        modifier = modifier.fillMaxWidth(),
        accentColor = accentColor,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // MASTER ACCORDION HEADER (Open / Close entire Screen Recorder menu)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { mainExpanded = !mainExpanded }
                    .padding(horizontal = 16.dp, vertical = 14.dp)
                    .testTag("settings_recorder_master_header"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(TacticalTileShape)
                        .background(accentColor.copy(alpha = 0.16f))
                        .border(1.dp, accentColor.copy(alpha = 0.55f), TacticalTileShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isRecording) Icons.Filled.FiberManualRecord else Icons.Filled.Videocam,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(22.dp)
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.recorder_screen_title).uppercase(),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        if (isRecording) {
                            Box(
                                modifier = Modifier
                                    .clip(TacticalTileShape)
                                    .background(activeRed)
                                    .padding(horizontal = 7.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = "REC ${formatElapsedSeconds(recordingElapsedSeconds)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = Color.White,
                                    fontSize = 10.sp
                                )
                            }
                        }
                    }

                    Text(
                        text = "$audioShortLabel • $videoSummaryLabel",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(TacticalTileShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                        .border(
                            width = 1.dp,
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
                            shape = TacticalTileShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.ExpandMore,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .size(20.dp)
                            .rotate(mainArrowRotation)
                    )
                }
            }

            AnimatedVisibility(
                visible = mainExpanded,
                enter = expandVertically(animationSpec = tween(220)) + fadeIn(animationSpec = tween(180)),
                exit = shrinkVertically(animationSpec = tween(200)) + fadeOut(animationSpec = tween(150))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                    )

                    // SYMMETRICAL 2-COLUMN QUICK ACTION BUTTONS (Start/Stop Record & Screenshot)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(
                            onClick = onToggleRecording,
                            shape = TacticalTileShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isRecording) activeRed else MaterialTheme.colorScheme.primary,
                                contentColor = if (isRecording) Color.White else MaterialTheme.colorScheme.onPrimary
                            ),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp)
                                .testTag("recorder_primary_action_button")
                        ) {
                            Icon(
                                imageVector = if (isRecording) Icons.Filled.Stop else Icons.Filled.FiberManualRecord,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (isRecording) {
                                    stringResource(
                                        R.string.overlay_record_stop_btn,
                                        formatElapsedSeconds(recordingElapsedSeconds)
                                    ).uppercase()
                                } else {
                                    stringResource(R.string.recorder_start_button).uppercase()
                                },
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        FilledTonalButton(
                            onClick = onTakeScreenshot,
                            shape = TacticalTileShape,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp)
                                .testTag("recorder_quick_screenshot_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.CameraAlt,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.overlay_screenshot_btn).uppercase(),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    // SUB-SECTION 1: AUDIO SOURCE (Collapsible with Arrow)
                    CollapsibleSubPanel(
                        title = stringResource(R.string.recorder_audio_section_title),
                        badgeText = audioShortLabel.uppercase(),
                        icon = when (preferences.recorderAudioSource) {
                            RecorderAudioSource.INTERNAL_AND_MIC -> Icons.Filled.Mic
                            RecorderAudioSource.INTERNAL_ONLY -> Icons.Filled.VolumeUp
                            RecorderAudioSource.MIC_ONLY -> Icons.Filled.Mic
                            RecorderAudioSource.MUTE -> Icons.Filled.VolumeOff
                        },
                        expanded = audioExpanded,
                        onToggle = { audioExpanded = !audioExpanded },
                        testTag = "recorder_subpanel_audio"
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            val needsMicPerm = preferences.recorderAudioSource != RecorderAudioSource.MUTE &&
                                !permissions.hasRecordAudioPermission

                            if (needsMicPerm) {
                                Surface(
                                    shape = TacticalTileShape,
                                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.78f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.MicOff,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onErrorContainer,
                                            modifier = Modifier.size(20.dp)
                                        )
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
                                        Button(
                                            onClick = onRequestAudioPermission,
                                            shape = TacticalTileShape,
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

                            // 2x2 SYMMETRICAL GRID FOR AUDIO SOURCES
                            val audioItems = listOf(
                                AudioGridOption(
                                    source = RecorderAudioSource.INTERNAL_AND_MIC,
                                    title = stringResource(R.string.recorder_audio_both_title),
                                    shortBadge = "GAME + MIC",
                                    icon = Icons.Filled.Mic,
                                    tag = "audio_source_both"
                                ),
                                AudioGridOption(
                                    source = RecorderAudioSource.INTERNAL_ONLY,
                                    title = stringResource(R.string.recorder_audio_internal_title),
                                    shortBadge = "INTERNAL",
                                    icon = Icons.Filled.VolumeUp,
                                    tag = "audio_source_internal"
                                ),
                                AudioGridOption(
                                    source = RecorderAudioSource.MIC_ONLY,
                                    title = stringResource(R.string.recorder_audio_mic_title),
                                    shortBadge = "MIC ONLY",
                                    icon = Icons.Filled.Mic,
                                    tag = "audio_source_mic"
                                ),
                                AudioGridOption(
                                    source = RecorderAudioSource.MUTE,
                                    title = stringResource(R.string.recorder_audio_mute_title),
                                    shortBadge = "MUTE",
                                    icon = Icons.Filled.VolumeOff,
                                    tag = "audio_source_mute"
                                )
                            )

                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                audioItems.chunked(2).forEach { rowItems ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        rowItems.forEach { option ->
                                            SymmetricalAudioCard(
                                                option = option,
                                                selected = preferences.recorderAudioSource == option.source,
                                                onClick = { onSelectAudioSource(option.source) },
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                    }
                                }
                            }

                            // Active Audio Mode Description Box (Symmetrical full-width info bar)
                            val selectedAudioDesc = when (preferences.recorderAudioSource) {
                                RecorderAudioSource.INTERNAL_AND_MIC -> stringResource(R.string.recorder_audio_both_desc)
                                RecorderAudioSource.INTERNAL_ONLY -> stringResource(R.string.recorder_audio_internal_desc)
                                RecorderAudioSource.MIC_ONLY -> stringResource(R.string.recorder_audio_mic_desc)
                                RecorderAudioSource.MUTE -> stringResource(R.string.recorder_audio_mute_desc)
                            }

                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(TacticalTileShape)
                                    .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                                    .border(
                                        width = 1.dp,
                                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                                        shape = TacticalTileShape
                                    )
                                    .padding(horizontal = 12.dp, vertical = 9.dp)
                            ) {
                                Text(
                                    text = selectedAudioDesc,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            // Microphone Gain Slider when Mic is used
                            val showMicGain = preferences.recorderAudioSource == RecorderAudioSource.INTERNAL_AND_MIC ||
                                preferences.recorderAudioSource == RecorderAudioSource.MIC_ONLY

                            AnimatedVisibility(visible = showMicGain) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(TacticalTileShape)
                                        .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                                        .border(
                                            width = 1.dp,
                                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f),
                                            shape = TacticalTileShape
                                        )
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = stringResource(R.string.recorder_mic_gain_label),
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Box(
                                            modifier = Modifier
                                                .clip(TacticalTileShape)
                                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f))
                                                .padding(horizontal = 8.dp, vertical = 2.dp)
                                        ) {
                                            Text(
                                                text = "${preferences.recorderMicGainPercent}%",
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.ExtraBold,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    }

                                    Slider(
                                        value = preferences.recorderMicGainPercent.toFloat(),
                                        onValueChange = { onChangeMicGain((it / 5f).roundToInt() * 5) },
                                        valueRange = 50f..150f,
                                        steps = 19,
                                        colors = SliderDefaults.colors(
                                            thumbColor = MaterialTheme.colorScheme.primary,
                                            activeTrackColor = MaterialTheme.colorScheme.primary
                                        ),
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

                    // SUB-SECTION 2: VIDEO QUALITY & ENCODER (Collapsible with Arrow)
                    CollapsibleSubPanel(
                        title = stringResource(R.string.recorder_video_section_title),
                        badgeText = videoSummaryLabel,
                        icon = Icons.Filled.HighQuality,
                        expanded = videoExpanded,
                        onToggle = { videoExpanded = !videoExpanded },
                        testTag = "recorder_subpanel_video"
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            // RESOLUTION (3 Equal Columns)
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = stringResource(R.string.recorder_resolution_label).uppercase(),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    listOf(
                                        Triple(RecorderResolution.RES_720P, "720P HD", "Safe"),
                                        Triple(RecorderResolution.RES_1080P, "1080P FHD", "Sharp"),
                                        Triple(RecorderResolution.RES_NATIVE, "NATIVE", "1:1")
                                    ).forEach { (res, mainText, subText) ->
                                        SymmetricalSegmentButton(
                                            title = mainText,
                                            subtitle = subText,
                                            selected = preferences.recorderResolution == res,
                                            onClick = { onSelectResolution(res) },
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("recorder_res_${res.name.lowercase()}")
                                        )
                                    }
                                }
                            }

                            // FRAME RATE (2 Equal Columns)
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = stringResource(R.string.recorder_fps_label).uppercase(),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    listOf(
                                        Triple(RecorderFps.FPS_30, "30 FPS", "Standard"),
                                        Triple(RecorderFps.FPS_60, "60 FPS", "Ultra Smooth")
                                    ).forEach { (fpsOption, titleText, subText) ->
                                        SymmetricalSegmentButton(
                                            title = titleText,
                                            subtitle = subText,
                                            selected = preferences.recorderFps == fpsOption,
                                            onClick = { onSelectFps(fpsOption) },
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("recorder_fps_${fpsOption.fps}")
                                        )
                                    }
                                }
                            }

                            // BITRATE (4 Equal Columns)
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = stringResource(R.string.recorder_bitrate_label).uppercase(),
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = stringResource(
                                            R.string.recorder_bitrate_estimate,
                                            ((preferences.recorderBitrate.bps / 1_000_000) * 7.5f).roundToInt()
                                        ),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    RecorderBitrate.entries.forEach { bitrateOption ->
                                        val mbpsVal = bitrateOption.bps / 1_000_000
                                        SymmetricalSegmentButton(
                                            title = "$mbpsVal",
                                            subtitle = "Mbps",
                                            selected = preferences.recorderBitrate == bitrateOption,
                                            onClick = { onSelectBitrate(bitrateOption) },
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("recorder_bitrate_$mbpsVal")
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // SUB-SECTION 3: RECENT RECORDINGS GALLERY (Collapsible with Arrow)
                    CollapsibleSubPanel(
                        title = stringResource(R.string.recorder_gallery_title),
                        badgeText = "${recordedVideos.size} VIDEO",
                        icon = Icons.Filled.VideoLibrary,
                        expanded = galleryExpanded,
                        onToggle = { galleryExpanded = !galleryExpanded },
                        testTag = "recorder_subpanel_gallery"
                    ) {
                        if (recordedVideos.isEmpty()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 12.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Videocam,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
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
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                            }
                        } else {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                recordedVideos.take(8).forEach { video ->
                                    RecordedVideoCompactRow(
                                        video = video,
                                        onPlay = { onPlayVideo(video) },
                                        onShare = { onShareVideo(video) },
                                        onDelete = { onDeleteVideo(video) }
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

private data class AudioGridOption(
    val source: RecorderAudioSource,
    val title: String,
    val shortBadge: String,
    val icon: ImageVector,
    val tag: String
)

@Composable
private fun CollapsibleSubPanel(
    title: String,
    badgeText: String,
    icon: ImageVector,
    expanded: Boolean,
    onToggle: () -> Unit,
    testTag: String,
    content: @Composable () -> Unit
) {
    val arrowRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = tween(200),
        label = "${testTag}_arrow"
    )

    val borderColor = if (expanded) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
    } else {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(TacticalBoxShape)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .border(1.dp, borderColor, TacticalBoxShape)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onToggle)
                .padding(horizontal = 12.dp, vertical = 11.dp)
                .testTag(testTag),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(TacticalTileShape)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(17.dp)
                )
            }

            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Box(
                modifier = Modifier
                    .clip(TacticalTileShape)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f))
                    .border(
                        width = 1.dp,
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.4f),
                        shape = TacticalTileShape
                    )
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            ) {
                Text(
                    text = badgeText,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    fontSize = 10.sp,
                    maxLines = 1
                )
            }

            Icon(
                imageVector = Icons.Filled.ExpandMore,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .size(20.dp)
                    .rotate(arrowRotation)
            )
        }

        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(animationSpec = tween(200)) + fadeIn(animationSpec = tween(160)),
            exit = shrinkVertically(animationSpec = tween(180)) + fadeOut(animationSpec = tween(130))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f)
                )
                content()
            }
        }
    }
}

@Composable
private fun SymmetricalAudioCard(
    option: AudioGridOption,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val containerColor = if (selected) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
    } else {
        MaterialTheme.colorScheme.surfaceContainerLowest
    }

    val borderColor = if (selected) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
    }

    Column(
        modifier = modifier
            .heightIn(min = 78.dp)
            .clip(TacticalTileShape)
            .background(containerColor)
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = borderColor,
                shape = TacticalTileShape
            )
            .clickable(onClick = onClick)
            .padding(10.dp)
            .testTag(option.tag),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(TacticalTileShape)
                    .background(
                        if (selected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = option.icon,
                    contentDescription = null,
                    tint = if (selected) {
                        MaterialTheme.colorScheme.onPrimary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.size(16.dp)
                )
            }

            if (selected) {
                Box(
                    modifier = Modifier
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Check,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(12.dp)
                    )
                }
            } else {
                Text(
                    text = option.shortBadge,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = option.title,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.SemiBold,
            color = if (selected) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurface
            },
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            lineHeight = 14.sp
        )
    }
}

@Composable
private fun SymmetricalSegmentButton(
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bg = if (selected) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
    } else {
        MaterialTheme.colorScheme.surfaceContainerLowest
    }
    val border = if (selected) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
    }

    Column(
        modifier = modifier
            .height(54.dp)
            .clip(TacticalTileShape)
            .background(bg)
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = border,
                shape = TacticalTileShape
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.ExtraBold,
            color = if (selected) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurface
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            fontSize = 10.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun RecordedVideoCompactRow(
    video: RecordedVideoItem,
    onPlay: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit
) {
    val dateFormatter = rememberSaveable {
        SimpleDateFormat("dd MMM • HH:mm", Locale.getDefault())
    }
    val formattedDate = dateFormatter.format(Date(video.dateAddedSec * 1000L))
    val sizeMb = String.format(Locale.US, "%.1f MB", video.sizeBytes / (1024f * 1024f))
    val durationLabel = formatElapsedSeconds((video.durationMs / 1000L).toInt())

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(TacticalTileShape)
            .background(MaterialTheme.colorScheme.surfaceContainerLowest)
            .border(
                width = 1.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                shape = TacticalTileShape
            )
            .clickable(onClick = onPlay)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(TacticalTileShape)
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Filled.PlayArrow,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = video.displayName,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "$durationLabel • $sizeMb • $formattedDate",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        IconButton(
            onClick = onShare,
            modifier = Modifier.size(34.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.Share,
                contentDescription = stringResource(R.string.recorder_share_video),
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(17.dp)
            )
        }

        IconButton(
            onClick = onDelete,
            modifier = Modifier.size(34.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.DeleteOutline,
                contentDescription = stringResource(R.string.recorder_delete_video),
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(17.dp)
            )
        }
    }
}

private fun formatElapsedSeconds(totalSeconds: Int): String {
    val mins = (totalSeconds / 60).coerceAtLeast(0)
    val secs = (totalSeconds % 60).coerceAtLeast(0)
    return String.format(Locale.US, "%02d:%02d", mins, secs)
}
