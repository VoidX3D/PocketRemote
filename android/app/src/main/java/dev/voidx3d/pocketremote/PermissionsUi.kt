package dev.voidx3d.pocketremote

import android.content.ActivityNotFoundException
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect

private fun groupReadyCount(rows: List<SetupPermission>, group: PermissionGroup): Pair<Int, Int> {
    val scoped = rows.filter { it.group == group }
    val done = scoped.count {
        it.state in setOf(
            PermissionState.GRANTED,
            PermissionState.USER_SELECTED,
            PermissionState.INCLUDED,
            PermissionState.NOT_REQUIRED,
        )
    }
    return done to scoped.size
}

private fun statusLabel(state: PermissionState): String = when (state) {
    PermissionState.GRANTED -> "Allowed"
    PermissionState.PARTIAL -> "Partial access · more available"
    PermissionState.USER_SELECTED -> "Selected items allowed"
    PermissionState.NEEDS_ACTION -> "Optional · not granted"
    PermissionState.INCLUDED -> "Included"
    PermissionState.NOT_REQUIRED -> "Not required on this Android version"
}

private fun statusIcon(state: PermissionState): ImageVector? = when (state) {
    PermissionState.GRANTED, PermissionState.USER_SELECTED -> Icons.Outlined.CheckCircle
    PermissionState.INCLUDED -> Icons.Outlined.Lock
    else -> null
}

/**
 * Reusable permissions center. Every row queries the real Android permission state,
 * refreshes when the app resumes, and routes runtime requests vs. settings screens safely.
 */
@Composable
internal fun PermissionsPanel(
    modifier: Modifier = Modifier,
    onSummaryChanged: ((ready: Int, total: Int) -> Unit)? = null,
) {
    val context = LocalContext.current
    var refreshKey by remember { mutableIntStateOf(0) }
    var selectedGroupName by rememberSaveable { mutableStateOf(PermissionGroup.ESSENTIALS.name) }
    val selectedGroup = PermissionGroup.valueOf(selectedGroupName)

    val singleLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        refreshKey++
    }
    val multipleLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        refreshKey++
    }
    val settingsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        refreshKey++
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { refreshKey++ }

    val permissions = remember(refreshKey) { buildSetupPermissions(context) }
    val (ready, total) = remember(permissions) {
        val essentials = permissions.filter { it.group == PermissionGroup.ESSENTIALS }
        essentials.count { permissionReady(it.state) } to essentials.size
    }
    LaunchedEffect(permissions) { onSummaryChanged?.invoke(ready, total) }
    val visible = permissions.filter { it.group == selectedGroup }

    fun launchSettings(action: PermissionAction.OpenSettings) {
        try {
            settingsLauncher.launch(settingsIntent(context, action))
        } catch (_: ActivityNotFoundException) {
            try {
                settingsLauncher.launch(Intent(Settings.ACTION_SETTINGS))
            } catch (_: ActivityNotFoundException) {
                refreshKey++
            }
        }
    }

    fun runAction(action: PermissionAction) {
        when (action) {
            is PermissionAction.Runtime -> {
                try {
                    when (action.permissions.size) {
                        0 -> refreshKey++
                        1 -> singleLauncher.launch(action.permissions.first())
                        else -> multipleLauncher.launch(action.permissions.toTypedArray())
                    }
                } catch (_: Exception) {
                    refreshKey++
                }
            }
            is PermissionAction.OpenSettings -> launchSettings(action)
        }
    }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            PermissionGroup.entries.forEachIndexed { index, group ->
                SegmentedButton(
                    selected = selectedGroup == group,
                    onClick = { selectedGroupName = group.name },
                    shape = SegmentedButtonDefaults.itemShape(index, PermissionGroup.entries.size),
                ) {
                    Text(
                        when (group) {
                            PermissionGroup.ESSENTIALS -> "Essentials"
                            PermissionGroup.OPTIONAL -> "System"
                            PermissionGroup.BUILT_IN -> "Built in"
                        },
                        maxLines = 1,
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                selectedGroup.description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            val (groupDone, groupTotal) = remember(permissions, selectedGroup) {
                groupReadyCount(permissions, selectedGroup)
            }
            BrandPill(
                text = if (selectedGroup == PermissionGroup.BUILT_IN) "$groupTotal included" else "$groupDone / $groupTotal",
                container = if (groupDone == groupTotal) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                },
                content = if (groupDone == groupTotal) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            visible.forEach { permission ->
                PermissionCard(permission = permission, onAction = ::runAction)
            }
        }

        if (selectedGroup != PermissionGroup.BUILT_IN) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    "Permissions are optional; every feature explains what it uses. You can change any of these later from Settings and Android system settings.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(14.dp),
                )
            }
        }
    }
}

@Composable
private fun PermissionCard(
    permission: SetupPermission,
    onAction: (PermissionAction) -> Unit,
) {
    val ready = permission.state in setOf(
        PermissionState.GRANTED,
        PermissionState.USER_SELECTED,
        PermissionState.INCLUDED,
        PermissionState.NOT_REQUIRED,
    )
    val iconContainer = when (permission.state) {
        PermissionState.GRANTED, PermissionState.USER_SELECTED -> MaterialTheme.colorScheme.primary
        PermissionState.INCLUDED -> MaterialTheme.colorScheme.secondaryContainer
        else -> MaterialTheme.colorScheme.surfaceContainerHighest
    }
    val iconContent = when (permission.state) {
        PermissionState.GRANTED, PermissionState.USER_SELECTED -> MaterialTheme.colorScheme.onPrimary
        PermissionState.INCLUDED -> MaterialTheme.colorScheme.onSecondaryContainer
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(13.dp), verticalAlignment = Alignment.Top) {
                BrandIconTile(
                    icon = permission.icon,
                    container = iconContainer,
                    content = iconContent,
                    size = 44.dp,
                    corner = 15.dp,
                    iconSize = 22.dp,
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(permission.title, style = MaterialTheme.typography.titleSmall)
                    Text(
                        permission.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        statusIcon(permission.state)?.let { icon ->
                            Icon(
                                icon,
                                contentDescription = null,
                                tint = if (ready) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(15.dp),
                            )
                        }
                        Text(
                            statusLabel(permission.state),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (ready) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            permission.action?.let { action ->
                val label = permission.actionLabel ?: if (action is PermissionAction.Runtime) "Allow" else "Open settings"
                val description = "$label ${permission.title}"
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    if (action is PermissionAction.Runtime) {
                        FilledTonalButton(
                            onClick = { onAction(action) },
                            modifier = Modifier.semantics { contentDescription = description },
                        ) { Text(label) }
                    } else {
                        OutlinedButton(
                            onClick = { onAction(action) },
                            modifier = Modifier.semantics { contentDescription = description },
                        ) {
                            Text(label)
                            Spacer(Modifier.width(6.dp))
                            Icon(
                                Icons.AutoMirrored.Outlined.OpenInNew,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Compact home/settings summary that opens the full permissions center. */
@Composable
internal fun PermissionSummaryCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var refreshKey by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { refreshKey++ }
    val rows = remember(refreshKey) { buildSetupPermissions(context) }
    val (ready, total) = remember(rows) {
        val essentials = rows.filter { it.group == PermissionGroup.ESSENTIALS }
        essentials.count { permissionReady(it.state) } to essentials.size
    }
    val complete = ready == total
    ShortcutCard(
        icon = if (complete) Icons.Outlined.CheckCircle else Icons.Outlined.Security,
        title = if (complete) "Permissions ready" else "Review permissions",
        description = if (complete) {
            "Essentials are granted · manage system access anytime"
        } else {
            "$ready of $total essential permissions granted · optional extras available"
        },
        modifier = modifier,
        iconContainer = if (complete) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.tertiaryContainer,
        iconContent = if (complete) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onTertiaryContainer,
        trailing = {
            Icon(
                Icons.Outlined.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        onClick = onClick,
    )
}
