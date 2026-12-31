package dev.voidx3d.pocketremote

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.util.Calendar

@Composable
internal fun PocketMainScreen(
    appearance: AppearanceSettings,
    onAppearanceChange: (AppearanceSettings) -> Unit,
    profiles: List<ServerProfile>,
    selectedId: String,
    onSelectHost: (String) -> Unit,
    onAddHost: (String, String) -> Unit,
    onRemoveHost: (String) -> Unit,
    onConnect: (ServerProfile) -> Unit,
    onLocalMedia: () -> Unit,
    onMusic: () -> Unit,
    onPermissions: () -> Unit,
    onReplaySetup: () -> Unit,
) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val entries = listOf(
        Triple(0, R.string.nav_home, Icons.Outlined.Home),
        Triple(1, R.string.nav_hosts, Icons.Outlined.Devices),
        Triple(2, R.string.nav_settings, Icons.Outlined.Settings),
    )
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                entries.forEach { (index, label, icon) ->
                    NavigationBarItem(
                        selected = tab == index,
                        onClick = { tab = index },
                        icon = { Icon(icon, contentDescription = null) },
                        label = { Text(stringResource(label)) },
                    )
                }
            }
        },
    ) { padding ->
        when (tab) {
            0 -> HomeTab(
                padding = padding,
                appearance = appearance,
                profiles = profiles,
                selectedId = selectedId,
                onOpenHosts = { tab = 1 },
                onOpenSettings = { tab = 2 },
                onConnect = onConnect,
                onLocalMedia = onLocalMedia,
                onMusic = onMusic,
                onPermissions = onPermissions,
                onReplaySetup = onReplaySetup,
            )
            1 -> HostsTab(
                padding = padding,
                profiles = profiles,
                selectedId = selectedId,
                onSelectHost = onSelectHost,
                onAddHost = onAddHost,
                onRemoveHost = onRemoveHost,
                onConnect = onConnect,
                onOpenPermissions = onPermissions,
            )
            else -> SettingsTab(
                padding = padding,
                appearance = appearance,
                onAppearanceChange = onAppearanceChange,
                onOpenPermissions = onPermissions,
                onReplaySetup = onReplaySetup,
                onLocalMedia = onLocalMedia,
                onMusic = onMusic,
                profilesCount = profiles.size,
            )
        }
    }
}

@Composable
private fun HomeTab(
    padding: PaddingValues,
    appearance: AppearanceSettings,
    profiles: List<ServerProfile>,
    selectedId: String,
    onOpenHosts: () -> Unit,
    onOpenSettings: () -> Unit,
    onConnect: (ServerProfile) -> Unit,
    onLocalMedia: () -> Unit,
    onMusic: () -> Unit,
    onPermissions: () -> Unit,
    onReplaySetup: () -> Unit,
) {
    val selected = remember(profiles, selectedId) {
        profiles.firstOrNull { it.id == selectedId } ?: profiles.firstOrNull()
    }
    val greeting = remember {
        when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
            in 5..11 -> R.string.home_greeting_morning
            in 12..16 -> R.string.home_greeting_day
            else -> R.string.home_greeting_evening
        }
    }
    Column(
        Modifier
            .fillMaxSize()
            .padding(padding)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(13.dp)) {
            PocketRemoteMark(Modifier.size(52.dp), 17.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(
                    stringResource(greeting),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            BrandPill(stringResource(R.string.app_version))
        }

        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(30.dp))
                .background(
                    Brush.linearGradient(
                        colors = listOf(
                            MaterialTheme.colorScheme.primaryContainer,
                            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.92f),
                            MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.8f),
                        ),
                    ),
                )
                .padding(22.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                BrandPill(
                    stringResource(R.string.home_eyebrow),
                    MaterialTheme.colorScheme.surface.copy(alpha = 0.35f),
                    MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    stringResource(R.string.home_hero_title),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    stringResource(R.string.home_hero_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.86f),
                )
                if (selected != null) {
                    Spacer(Modifier.height(2.dp))
                    Button(
                        onClick = { onConnect(selected) },
                        shape = RoundedCornerShape(18.dp),
                        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
                    ) {
                        Text(stringResource(R.string.action_connect), style = MaterialTheme.typography.titleSmall)
                        Spacer(Modifier.width(8.dp))
                        Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = null, modifier = Modifier.size(19.dp))
                    }
                } else {
                    Button(
                        onClick = onOpenHosts,
                        shape = RoundedCornerShape(18.dp),
                        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
                    ) {
                        Text(stringResource(R.string.action_add_host), style = MaterialTheme.typography.titleSmall)
                        Spacer(Modifier.width(8.dp))
                        Icon(Icons.Outlined.AutoAwesome, contentDescription = null, modifier = Modifier.size(19.dp))
                    }
                }
            }
        }

        if (selected != null) {
            PocketCard(container = MaterialTheme.colorScheme.surfaceContainerLow) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        BrandIconTile(Icons.Outlined.Devices, MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.onSecondaryContainer)
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.home_active_host), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary)
                            Text(selected.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(selected.url, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(onClick = { onConnect(selected) }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(16.dp)) {
                            Text(stringResource(R.string.action_connect))
                        }
                        TextButton(onClick = onOpenHosts) { Text(stringResource(R.string.hosts_title)) }
                    }
                }
            }
        } else {
            ShortcutCard(
                icon = Icons.Outlined.Devices,
                title = stringResource(R.string.home_no_host_title),
                description = stringResource(R.string.home_no_host_body),
                onClick = onOpenHosts,
                trailing = { Icon(Icons.AutoMirrored.Outlined.ArrowForward, contentDescription = null) },
            )
        }

        SectionHeading(stringResource(R.string.home_quick_actions), eyebrow = stringResource(R.string.home_featured_title))
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            ShortcutCard(
                icon = Icons.Outlined.Devices,
                title = stringResource(R.string.home_action_hosts),
                description = stringResource(R.string.home_action_hosts_desc),
                onClick = onOpenHosts,
            )
            ShortcutCard(
                icon = Icons.Outlined.LibraryMusic,
                title = stringResource(R.string.home_action_music),
                description = stringResource(R.string.home_action_music_desc),
                iconContainer = MaterialTheme.colorScheme.secondaryContainer,
                iconContent = MaterialTheme.colorScheme.onSecondaryContainer,
                onClick = onMusic,
            )
            ShortcutCard(
                icon = Icons.Outlined.FolderOpen,
                title = stringResource(R.string.home_action_media),
                description = stringResource(R.string.home_action_media_desc),
                iconContainer = MaterialTheme.colorScheme.tertiaryContainer,
                iconContent = MaterialTheme.colorScheme.onTertiaryContainer,
                onClick = onLocalMedia,
            )
            ShortcutCard(
                icon = Icons.Outlined.Security,
                title = stringResource(R.string.home_action_permissions),
                description = stringResource(R.string.home_action_permissions_desc),
                onClick = onPermissions,
            )
            ShortcutCard(
                icon = Icons.Outlined.Palette,
                title = stringResource(R.string.home_action_appearance),
                description = stringResource(R.string.home_action_appearance_desc),
                onClick = onOpenSettings,
            )
            ShortcutCard(
                icon = Icons.Outlined.AutoAwesome,
                title = stringResource(R.string.home_action_setup),
                description = stringResource(R.string.home_action_setup_desc),
                onClick = onReplaySetup,
            )
        }

        if (profiles.isNotEmpty()) {
            SectionHeading(
                stringResource(R.string.home_saved_hosts),
                trailing = {
                    TextButton(onClick = onOpenHosts) {
                        Text(stringResource(R.string.home_view_all))
                        Spacer(Modifier.width(4.dp))
                        Icon(Icons.AutoMirrored.Outlined.ArrowForward, contentDescription = null, modifier = Modifier.size(16.dp))
                    }
                },
            )
            profiles.take(2).forEach { profile ->
                HostCard(
                    profile = profile,
                    selected = profile.id == selected?.id,
                    onSelect = { onConnect(profile) },
                    onRemove = null,
                )
            }
        }

        PermissionSummaryCard(onClick = onPermissions)

        PocketCard(container = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
                Icon(Icons.Outlined.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        stringResource(R.string.home_security_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                    Text(
                        stringResource(R.string.home_security_body),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.86f),
                    )
                }
            }
        }
    }
}
