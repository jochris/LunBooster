package com.example.ui.screens

import android.graphics.Bitmap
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SettingsBrightness
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import com.example.data.model.DarkModeOption
import com.example.data.model.InstalledAppInfo
import com.example.data.model.ThemePalette
import com.example.data.model.UserPreferences
import com.example.ui.components.AppIconThumbnail
import com.example.ui.components.LunTacticalCard

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AppearanceSettingsCard(
    preferences: UserPreferences,
    onSelectPalette: (ThemePalette) -> Unit,
    onSelectDarkMode: (DarkModeOption) -> Unit
) {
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AppIconSettingsCard(
    customAppIcon: Bitmap?,
    onLaunchIconPicker: () -> Unit,
    onPinCustomIconShortcut: () -> Unit,
    onResetCustomIcon: () -> Unit
) {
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
                    onClick = onLaunchIconPicker,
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

@Composable
internal fun PaletteCard(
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
internal fun PermissionRow(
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
internal fun QuickChatPickerSheet(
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AppUpdateSettingsCard(
    currentAppVersion: String,
    githubRepo: String,
    availableUpdate: com.example.data.model.AppUpdateInfo?,
    syncedReleaseInfo: com.example.data.model.AppUpdateInfo?,
    updateStatusText: String?,
    isCheckingUpdate: Boolean,
    onCheckForUpdates: () -> Unit,
    onDownloadUpdate: () -> Unit,
    onUpdateGitHubRepo: (String) -> Unit,
    onOpenGitHubReleases: () -> Unit
) {
    var isEditingRepo by remember { mutableStateOf(false) }
    var repoDraft by remember(githubRepo) { mutableStateOf(githubRepo) }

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
                        painter = painterResource(id = R.drawable.ic_lun_update_download),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.update_current_version, currentAppVersion),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    val remoteInfo = availableUpdate ?: syncedReleaseInfo
                    if (remoteInfo != null) {
                        Text(
                            text = "${stringResource(R.string.update_remote_tag_format, remoteInfo.latestVersion)} • ${remoteInfo.repoSlug.ifBlank { githubRepo }}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    } else {
                        Text(
                            text = "${stringResource(R.string.update_repo_label)}: $githubRepo",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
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

            if (!updateStatusText.isNullOrBlank()) {
                Text(
                    text = updateStatusText,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (availableUpdate != null) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            }

            if (isEditingRepo) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = repoDraft,
                        onValueChange = { repoDraft = it },
                        label = { Text(stringResource(R.string.update_repo_label)) },
                        placeholder = { Text(stringResource(R.string.update_repo_hint)) },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("github_repo_input")
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        TextButton(
                            onClick = {
                                repoDraft = githubRepo
                                isEditingRepo = false
                            }
                        ) {
                            Text(stringResource(android.R.string.cancel))
                        }
                        FilledTonalButton(
                            onClick = {
                                onUpdateGitHubRepo(repoDraft)
                                isEditingRepo = false
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.testTag("save_github_repo_button")
                        ) {
                            Text(stringResource(R.string.update_repo_save_button))
                        }
                    }
                }
            }

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (availableUpdate != null) {
                    androidx.compose.material3.Button(
                        onClick = onDownloadUpdate,
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        modifier = Modifier.testTag("settings_download_update_button")
                    ) {
                        Text("${stringResource(R.string.update_download_button)} v${availableUpdate.latestVersion}")
                    }
                } else if (syncedReleaseInfo != null) {
                    FilledTonalButton(
                        onClick = onDownloadUpdate,
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        modifier = Modifier.testTag("settings_download_update_button")
                    ) {
                        Text(stringResource(R.string.update_reinstall_latest_button, syncedReleaseInfo.latestVersion))
                    }
                }

                if (!isEditingRepo) {
                    TextButton(
                        onClick = {
                            repoDraft = githubRepo
                            isEditingRepo = true
                        },
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier.testTag("edit_github_repo_button")
                    ) {
                        Text(stringResource(R.string.update_repo_edit_button))
                    }
                }

                TextButton(
                    onClick = onOpenGitHubReleases,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    modifier = Modifier.testTag("open_github_releases_button")
                ) {
                    Text(stringResource(R.string.update_open_releases_button))
                }
            }
        }
    }
}

