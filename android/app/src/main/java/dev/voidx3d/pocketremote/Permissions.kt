package dev.voidx3d.pocketremote

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Accessibility
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.Bluetooth
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Security
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.core.content.ContextCompat

enum class PermissionGroup(val label: String, val description: String) {
    ESSENTIALS(
        "Essentials",
        "Optional helpers that make notifications and the phone-side media library more useful.",
    ),
    OPTIONAL(
        "System access",
        "Extra Android capabilities and settings shortcuts. PocketRemote works without them.",
    ),
    BUILT_IN(
        "Built in",
        "Protections and capabilities that are always on without an extra runtime prompt.",
    ),
}

enum class PermissionState {
    GRANTED,
    PARTIAL,
    USER_SELECTED,
    NEEDS_ACTION,
    INCLUDED,
    NOT_REQUIRED,
}

sealed interface PermissionAction {
    data class Runtime(val permissions: List<String>) : PermissionAction
    data class OpenSettings(val action: String, val packageData: Boolean = false) : PermissionAction
}

data class SetupPermission(
    val id: String,
    val group: PermissionGroup,
    val title: String,
    val description: String,
    val icon: ImageVector,
    val state: PermissionState,
    val actionLabel: String? = null,
    val action: PermissionAction? = null,
)

fun permissionReady(state: PermissionState): Boolean = when (state) {
    PermissionState.GRANTED,
    PermissionState.USER_SELECTED,
    PermissionState.INCLUDED,
    PermissionState.NOT_REQUIRED,
    -> true

    PermissionState.PARTIAL,
    PermissionState.NEEDS_ACTION,
    -> false
}

fun isPermissionGranted(context: Context, permission: String): Boolean =
    ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

fun hasNotificationPermission(context: Context): Boolean =
    Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        isPermissionGranted(context, Manifest.permission.POST_NOTIFICATIONS)

fun requiredMediaPermissions(): List<String> = when {
    Build.VERSION.SDK_INT >= 34 -> listOf(
        Manifest.permission.READ_MEDIA_AUDIO,
        Manifest.permission.READ_MEDIA_VIDEO,
        Manifest.permission.READ_MEDIA_IMAGES,
        "android.permission.READ_MEDIA_VISUAL_USER_SELECTED",
    )
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> listOf(
        Manifest.permission.READ_MEDIA_AUDIO,
        Manifest.permission.READ_MEDIA_VIDEO,
        Manifest.permission.READ_MEDIA_IMAGES,
    )
    else -> listOf(Manifest.permission.READ_EXTERNAL_STORAGE)
}

private fun bluetoothRuntimePermissions(): List<String> =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        listOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN)
    } else emptyList()

private fun isIgnoringBatteryOptimizations(context: Context): Boolean {
    val power = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return false
    return power.isIgnoringBatteryOptimizations(context.packageName)
}

private fun enabledSecureSetting(context: Context, key: String): Boolean {
    val value = Settings.Secure.getString(context.contentResolver, key) ?: return false
    return value.split(':').any { it.contains(context.packageName) }
}

fun buildSetupPermissions(context: Context): List<SetupPermission> {
    val items = mutableListOf<SetupPermission>()

    // Notifications (Android 13+ runtime permission).
    val notificationGranted = hasNotificationPermission(context)
    items += SetupPermission(
        id = "notifications",
        group = PermissionGroup.ESSENTIALS,
        title = "Notifications",
        description = "Connection and download status alerts. The app works fine without them.",
        icon = Icons.Outlined.Notifications,
        state = when {
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU -> PermissionState.NOT_REQUIRED
            notificationGranted -> PermissionState.GRANTED
            else -> PermissionState.NEEDS_ACTION
        },
        actionLabel = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !notificationGranted) "Allow" else null,
        action = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !notificationGranted) {
            PermissionAction.Runtime(listOf(Manifest.permission.POST_NOTIFICATIONS))
        } else null,
    )

    // Local media (Android 13+ granular media permissions, Android 14+ selected photos).
    val mediaPermissions = requiredMediaPermissions()
    val grantedMedia = mediaPermissions.filter { isPermissionGranted(context, it) }
    val fullMedia = if (Build.VERSION.SDK_INT >= 34) {
        listOf(
            Manifest.permission.READ_MEDIA_AUDIO,
            Manifest.permission.READ_MEDIA_VIDEO,
            Manifest.permission.READ_MEDIA_IMAGES,
        ).all { isPermissionGranted(context, it) }
    } else {
        mediaPermissions.all { isPermissionGranted(context, it) }
    }
    val selectedOnly = Build.VERSION.SDK_INT >= 34 &&
        isPermissionGranted(context, "android.permission.READ_MEDIA_VISUAL_USER_SELECTED") &&
        grantedMedia.isNotEmpty()
    val mediaState = when {
        fullMedia -> PermissionState.GRANTED
        selectedOnly -> PermissionState.USER_SELECTED
        grantedMedia.isNotEmpty() -> PermissionState.PARTIAL
        else -> PermissionState.NEEDS_ACTION
    }
    items += SetupPermission(
        id = "media",
        group = PermissionGroup.ESSENTIALS,
        title = "Local media library",
        description = "Browse audio, videos and images from this phone's MediaStore. PocketRemote never scans private app folders.",
        icon = Icons.Outlined.Image,
        state = mediaState,
        actionLabel = if (fullMedia) null else "Allow",
        action = if (fullMedia) null else PermissionAction.Runtime(mediaPermissions),
    )

    // Bluetooth pairing (Android 12+ nearby devices permissions, older versions are install-time).
    val bluetoothPermissions = bluetoothRuntimePermissions()
    val bluetoothGranted = bluetoothPermissions.isNotEmpty() && bluetoothPermissions.all { isPermissionGranted(context, it) }
    items += SetupPermission(
        id = "bluetooth",
        group = PermissionGroup.OPTIONAL,
        title = "Bluetooth pairing",
        description = "Open Android's Bluetooth settings and pair nearby accessories. Location is never requested.",
        icon = Icons.Outlined.Bluetooth,
        state = when {
            bluetoothPermissions.isEmpty() -> PermissionState.INCLUDED
            bluetoothGranted -> PermissionState.GRANTED
            else -> PermissionState.NEEDS_ACTION
        },
        actionLabel = when {
            !bluetoothGranted -> "Allow"
            else -> "Open settings"
        },
        action = when {
            !bluetoothGranted -> PermissionAction.Runtime(bluetoothPermissions)
            else -> PermissionAction.OpenSettings(Settings.ACTION_BLUETOOTH_SETTINGS)
        },
    )

    // Draw over other apps.
    val overlayGranted = Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(context)
    items += SetupPermission(
        id = "overlay",
        group = PermissionGroup.OPTIONAL,
        title = "Display over other apps",
        description = "Optional floating controls over other apps. Not required for the standard web dashboard.",
        icon = Icons.Outlined.Layers,
        state = if (overlayGranted) PermissionState.GRANTED else PermissionState.NEEDS_ACTION,
        actionLabel = if (overlayGranted) null else "Open settings",
        action = if (overlayGranted) null else PermissionAction.OpenSettings(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            packageData = true,
        ),
    )

    // Battery optimization.
    val batteryFree = Build.VERSION.SDK_INT < Build.VERSION_CODES.M || isIgnoringBatteryOptimizations(context)
    items += SetupPermission(
        id = "battery",
        group = PermissionGroup.OPTIONAL,
        title = "Battery optimization",
        description = "Keep connections reliable in the background. Most phones work well without changing this.",
        icon = Icons.Outlined.BatteryChargingFull,
        state = if (batteryFree) PermissionState.GRANTED else PermissionState.NEEDS_ACTION,
        actionLabel = "Open settings",
        action = PermissionAction.OpenSettings(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
    )

    // Notification access (listener).
    val listenerGranted = enabledSecureSetting(context, "enabled_notification_listeners")
    items += SetupPermission(
        id = "notification_access",
        group = PermissionGroup.OPTIONAL,
        title = "Notification access",
        description = "Not used by the current build. Leave this off unless a future feature explains why it needs it.",
        icon = Icons.Outlined.NotificationsActive,
        state = if (listenerGranted) PermissionState.GRANTED else PermissionState.NEEDS_ACTION,
        actionLabel = if (listenerGranted) "Open settings" else "Open settings",
        action = PermissionAction.OpenSettings("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"),
    )

    // Accessibility services (settings shortcut only).
    val accessibilityGranted = enabledSecureSetting(context, "enabled_accessibility_services")
    items += SetupPermission(
        id = "accessibility",
        group = PermissionGroup.OPTIONAL,
        title = "Accessibility controls",
        description = "Optional shortcuts for assisted touch. The current build has no accessibility service; leave this off.",
        icon = Icons.Outlined.Accessibility,
        state = if (accessibilityGranted) PermissionState.GRANTED else PermissionState.NEEDS_ACTION,
        actionLabel = "Open settings",
        action = PermissionAction.OpenSettings(Settings.ACTION_ACCESSIBILITY_SETTINGS),
    )

    // Always-on protections and capabilities.
    items += SetupPermission(
        id = "network",
        group = PermissionGroup.BUILT_IN,
        title = "Network access",
        description = "Connect to your PocketRemote host over Wi-Fi, LAN, VPN or HTTPS. No location permission is required.",
        icon = Icons.Outlined.Language,
        state = PermissionState.INCLUDED,
    )
    items += SetupPermission(
        id = "storage_modern",
        group = PermissionGroup.BUILT_IN,
        title = "Scoped storage",
        description = when {
            Build.VERSION.SDK_INT >= 34 -> "Android 14+ lets you grant full or selected media access at any time."
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> "Android 13+ separates audio, video and image access."
            else -> "Android 8–12 uses the single storage permission from the Essentials tab."
        },
        icon = Icons.Outlined.FolderOpen,
        state = PermissionState.INCLUDED,
    )
    items += SetupPermission(
        id = "private_session",
        group = PermissionGroup.BUILT_IN,
        title = "Private by default",
        description = "PIN login, one-time pairing codes, revocable sessions and HTTPS/VPN-friendly networking.",
        icon = Icons.Outlined.Lock,
        state = PermissionState.INCLUDED,
    )
    items += SetupPermission(
        id = "app_details",
        group = PermissionGroup.BUILT_IN,
        title = "All app permissions",
        description = "Review or revoke every permission declared by PocketRemote in Android's system settings.",
        icon = Icons.Outlined.Security,
        state = PermissionState.INCLUDED,
        actionLabel = "Open settings",
        action = PermissionAction.OpenSettings(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            packageData = true,
        ),
    )
    return items
}

@Suppress("DEPRECATION")
fun settingsIntent(context: Context, action: PermissionAction.OpenSettings): Intent {
    val intent = Intent(action.action)
    if (action.packageData) {
        intent.data = Uri.parse("package:${context.packageName}")
    }
    if (action.action == Settings.ACTION_APPLICATION_DETAILS_SETTINGS && !action.packageData) {
        intent.data = Uri.parse("package:${context.packageName}")
    }
    return intent
}
