package dev.voidx3d.pocketremote

import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material3.Icon
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun SettingsTab(
    padding: PaddingValues,
    appearance: AppearanceSettings,
    onAppearanceChange: (AppearanceSettings) -> Unit,
    onOpenPermissions: () -> Unit,
    onReplaySetup: () -> Unit,
    onLocalMedia: () -> Unit,
    onMusic: () -> Unit,
    profilesCount: Int,
) {
    val scheme = MaterialTheme.colorScheme
    val dynamicSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(padding)
            .padding(horizontal = 18.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        VerticalGap(6.dp)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PocketRemoteMark(Modifier.size(46.dp), 15.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(stringResource(R.string.settings_title), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Text(
                    stringResource(R.string.settings_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant,
                )
            }
        }

        PocketCard(container = scheme.surfaceContainerLow) {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                SectionHeading(
                    title = stringResource(R.string.settings_appearance_title),
                    eyebrow = stringResource(R.string.settings_appearance_eyebrow),
                )
                Text(
                    stringResource(R.string.settings_mode_label),
                    style = MaterialTheme.typography.labelLarge,
                    color = scheme.onSurfaceVariant,
                )
                val modes = listOf(
                    AppearanceSettings.MODE_SYSTEM to stringResource(R.string.settings_mode_system),
                    AppearanceSettings.MODE_DARK to stringResource(R.string.settings_mode_dark),
                    AppearanceSettings.MODE_LIGHT to stringResource(R.string.settings_mode_light),
                )
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    modes.forEachIndexed { index, (value, label) ->
                        SegmentedButton(
                            selected = appearance.mode == value,
                            onClick = { onAppearanceChange(appearance.copy(mode = value)) },
                            shape = SegmentedButtonDefaults.itemShape(index, modes.size),
                        ) { Text(label) }
                    }
                }

                Text(
                    stringResource(R.string.settings_palette_label),
                    style = MaterialTheme.typography.labelLarge,
                    color = scheme.onSurfaceVariant,
                )
                val rows = remember { PocketPalettes.chunked(2) }
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    rows.forEach { row ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            row.forEach { palette ->
                                PaletteCard(
                                    palette = palette,
                                    selected = appearance.palette == palette.id,
                                    onClick = { onAppearanceChange(appearance.copy(palette = palette.id)) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            if (row.size == 1) Box(Modifier.weight(1f))
                        }
                    }
                }

                HorizontalDivider(color = scheme.outlineVariant.copy(alpha = .6f))
                SettingSwitchRow(
                    icon = Icons.Outlined.AutoAwesome,
                    title = stringResource(R.string.settings_dynamic_title),
                    description = stringResource(
                        if (dynamicSupported) R.string.settings_dynamic_body else R.string.settings_dynamic_body,
                    ) + if (!dynamicSupported) " (Requires Android 12+)" else "",
                    checked = appearance.dynamicColor && dynamicSupported,
                    enabled = dynamicSupported,
                    onCheckedChange = { onAppearanceChange(appearance.copy(dynamicColor = it)) },
                )
                SettingSwitchRow(
                    icon = Icons.Outlined.Palette,
                    title = stringResource(R.string.settings_pure_black_title),
                    description = stringResource(R.string.settings_pure_black_body),
                    checked = appearance.pureBlack,
                    enabled = true,
                    onCheckedChange = { onAppearanceChange(appearance.copy(pureBlack = it)) },
                )
            }
        }

        SectionHeading(
            title = stringResource(R.string.settings_access_title),
            eyebrow = stringResource(R.string.settings_access_eyebrow),
        )
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            ShortcutCard(
                icon = Icons.Outlined.Security,
                title = stringResource(R.string.settings_permissions_title),
                description = stringResource(R.string.settings_permissions_body),
                iconContainer = scheme.tertiaryContainer,
                iconContent = scheme.onTertiaryContainer,
                trailing = { Icon(Icons.AutoMirrored.Outlined.ArrowForward, null, tint = scheme.primary) },
                onClick = onOpenPermissions,
            )
            ShortcutCard(
                icon = Icons.Outlined.Devices,
                title = if (profilesCount == 1) "1 saved host" else "$profilesCount saved hosts",
                description = stringResource(R.string.hosts_subtitle),
                iconContainer = scheme.primaryContainer,
                iconContent = scheme.onPrimaryContainer,
                trailing = { Icon(Icons.AutoMirrored.Outlined.ArrowForward, null, tint = scheme.primary) },
                onClick = onReplaySetup,
            )
            ShortcutCard(
                icon = Icons.Outlined.LibraryMusic,
                title = stringResource(R.string.settings_music_title),
                description = stringResource(R.string.settings_music_body),
                iconContainer = scheme.secondaryContainer,
                iconContent = scheme.onSecondaryContainer,
                trailing = { Icon(Icons.AutoMirrored.Outlined.ArrowForward, null, tint = scheme.primary) },
                onClick = onMusic,
            )
            ShortcutCard(
                icon = Icons.Outlined.FolderOpen,
                title = stringResource(R.string.settings_media_title),
                description = stringResource(R.string.settings_media_body),
                iconContainer = scheme.secondaryContainer,
                iconContent = scheme.onSecondaryContainer,
                trailing = { Icon(Icons.AutoMirrored.Outlined.ArrowForward, null, tint = scheme.primary) },
                onClick = onLocalMedia,
            )
            ShortcutCard(
                icon = Icons.Outlined.Storage,
                title = stringResource(R.string.settings_storage_title),
                description = stringResource(R.string.settings_storage_body),
                iconContainer = scheme.surfaceContainerHighest,
                iconContent = scheme.onSurfaceVariant,
                onClick = onOpenPermissions,
            )
        }

        PocketCard(container = scheme.surfaceContainerLow) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SectionHeading(
                    title = stringResource(R.string.settings_about_title),
                    eyebrow = stringResource(R.string.settings_about_eyebrow),
                )
                ShortcutCard(
                    icon = Icons.Outlined.Refresh,
                    title = stringResource(R.string.settings_replay_setup),
                    description = stringResource(R.string.settings_replay_setup_body),
                    onClick = onReplaySetup,
                )
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(Icons.Outlined.Info, null, tint = scheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                    Text(
                        "${stringResource(R.string.settings_version)} ${BuildConfigCompat.versionName} · ${stringResource(R.string.app_name)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                }
                Text(
                    stringResource(R.string.settings_build_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
            }
        }
        VerticalGap(14.dp)
    }
}

@Composable
private fun PaletteCard(
    palette: PaletteSpec,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(20.dp),
        color = if (selected) scheme.primaryContainer else scheme.surfaceContainerHigh,
        border = BorderStroke(
            if (selected) 2.dp else 1.dp,
            if (selected) scheme.primary else scheme.outlineVariant,
        ),
    ) {
        Column(Modifier.padding(13.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(palette.primary, palette.secondary, palette.tertiary).forEach { color ->
                    Box(
                        Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(color),
                    )
                }
            }
            Text(
                palette.label,
                style = MaterialTheme.typography.titleSmall,
                color = if (selected) scheme.onPrimaryContainer else scheme.onSurface,
            )
            Text(
                palette.tagline,
                style = MaterialTheme.typography.bodySmall,
                color = if (selected) scheme.onPrimaryContainer.copy(alpha = .8f) else scheme.onSurfaceVariant,
                maxLines = 2,
            )
        }
    }
}

@Composable
private fun SettingSwitchRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    description: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        BrandIconTile(
            icon = icon,
            container = if (enabled) scheme.secondaryContainer else scheme.surfaceContainerHighest,
            content = if (enabled) scheme.onSecondaryContainer else scheme.onSurfaceVariant.copy(alpha = .6f),
            size = 42.dp,
            corner = 14.dp,
            iconSize = 21.dp,
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                title,
                style = MaterialTheme.typography.titleSmall,
                color = if (enabled) scheme.onSurface else scheme.onSurface.copy(alpha = .55f),
            )
            Text(
                description,
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange, enabled = enabled)
    }
}

/** Reads the version name without pulling in a generated BuildConfig reference. */
internal object BuildConfigCompat {
    var versionName: String = "0.5.0-alpha.1"
}
