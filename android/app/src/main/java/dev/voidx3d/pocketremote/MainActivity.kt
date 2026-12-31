package dev.voidx3d.pocketremote

import android.app.DownloadManager
import android.content.Intent
import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import android.webkit.*
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import org.json.JSONArray
import org.json.JSONObject

private data class ServerProfile(val id: String, val name: String, val url: String)
private data class PermissionAction(val title: String, val explanation: String, val action: String)

class MainActivity : ComponentActivity() {
    private var pick: ValueCallback<Array<Uri>>? = null
    private val picker = registerForActivityResult(ActivityResultContracts.GetMultipleContents()) {
        pick?.onReceiveValue(it.toTypedArray()); pick = null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val context = LocalContext.current
            val colors = darkColorScheme(
                primary = androidx.compose.ui.graphics.Color(0xFFC7C0FF),
                onPrimary = androidx.compose.ui.graphics.Color(0xFF28234C),
                primaryContainer = androidx.compose.ui.graphics.Color(0xFF39345E),
                onPrimaryContainer = androidx.compose.ui.graphics.Color(0xFFE8E2FF),
                secondary = androidx.compose.ui.graphics.Color(0xFFB6E4D8),
                onSecondary = androidx.compose.ui.graphics.Color(0xFF17372F),
                tertiary = androidx.compose.ui.graphics.Color(0xFFFFD8A8),
                background = androidx.compose.ui.graphics.Color(0xFF101116),
                surface = androidx.compose.ui.graphics.Color(0xFF191A20),
                surfaceVariant = androidx.compose.ui.graphics.Color(0xFF292A31),
                onSurface = androidx.compose.ui.graphics.Color(0xFFF0EFF7),
                onSurfaceVariant = androidx.compose.ui.graphics.Color(0xFFB8B7C5),
                outline = androidx.compose.ui.graphics.Color(0xFF454650),
                outlineVariant = androidx.compose.ui.graphics.Color(0xFF30313A)
            )
            MaterialTheme(colorScheme = colors) { App() }
        }
    }

    @Composable
    private fun App() {
        val context = LocalContext.current
        val prefs = remember { getSharedPreferences("pocketremote", MODE_PRIVATE) }
        var profiles by remember { mutableStateOf(loadProfiles(prefs)) }
        var selectedId by remember { mutableStateOf(prefs.getString("selected_profile", "") ?: "") }
        var name by remember { mutableStateOf("") }
        var address by remember { mutableStateOf("") }
        var open by remember { mutableStateOf<String?>(null) }
        var showAdd by remember { mutableStateOf(false) }
        var permissionPrompt by remember { mutableStateOf<PermissionAction?>(null) }
        val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
        val scheme = MaterialTheme.colorScheme
        val glow = Brush.linearGradient(listOf(scheme.primaryContainer.copy(alpha = .65f), scheme.background, scheme.tertiaryContainer.copy(alpha = .4f)))

        fun saveProfiles(next: List<ServerProfile>) {
            profiles = next
            val json = JSONArray()
            next.forEach { p -> json.put(JSONObject().put("id", p.id).put("name", p.name).put("url", p.url)) }
            prefs.edit().putString("server_profiles", json.toString()).apply()
            if (selectedId !in next.map { it.id }) selectedId = next.firstOrNull()?.id ?: ""
            prefs.edit().putString("selected_profile", selectedId).apply()
        }
        fun selectProfile(profile: ServerProfile) {
            selectedId = profile.id
            prefs.edit().putString("selected_profile", profile.id).apply()
            open = profile.url
        }

        Box(Modifier.fillMaxSize().background(scheme.background).safeDrawingPadding()) {
            Box(Modifier.matchParentSize().background(glow))
            AnimatedContent(open, label = "screen") { url ->
                if (url != null) {
                    BackHandler { open = null }
                    Column(Modifier.fillMaxSize()) {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Surface(shape = RoundedCornerShape(14.dp), color = scheme.primaryContainer, modifier = Modifier.size(42.dp)) {
                                Box(contentAlignment = Alignment.Center) { Icon(Icons.Outlined.Devices, contentDescription = null, tint = scheme.onPrimaryContainer) }
                            }
                            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                Text("PocketRemote", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                                Text("PRIVATE DEVICE LINK", style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant, letterSpacing = 1.2.sp)
                            }
                            FilledTonalButton(onClick = { open = null }) {
                                Icon(Icons.Outlined.Devices, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(7.dp)); Text("Devices")
                            }
                        }
                        HorizontalDivider(color = scheme.outlineVariant.copy(alpha = .6f))
                        AndroidView({ web(url) }, Modifier.weight(1f), onRelease = { it.destroy() })
                        HorizontalDivider(color = scheme.outlineVariant.copy(alpha = .6f))
                        Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("POCKETREMOTE", style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant, letterSpacing = 1.2.sp, modifier = Modifier.weight(1f))
                            Icon(Icons.Outlined.Security, contentDescription = null, tint = scheme.secondary, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp)); Text("PRIVATE BY DESIGN", style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
                        }
                    }
                } else {
                    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 18.dp), contentPadding = PaddingValues(vertical = 22.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        item {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(13.dp)) {
                                Surface(shape = RoundedCornerShape(19.dp), color = scheme.primaryContainer, modifier = Modifier.size(58.dp)) {
                                    Box(contentAlignment = Alignment.Center) { Icon(Icons.Outlined.Devices, contentDescription = null, tint = scheme.onPrimaryContainer, modifier = Modifier.size(30.dp)) }
                                }
                                Column {
                                    Text("PocketRemote", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold, letterSpacing = (-1.2).sp)
                                    Text("YOUR PRIVATE DEVICE LINK", style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant, letterSpacing = 1.2.sp)
                                }
                            }
                            Spacer(Modifier.height(9.dp))
                            Text("Your devices. One control surface.", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold, color = scheme.onSurface)
                            Text("Connect to trusted computers and servers from one simple workspace.", style = MaterialTheme.typography.bodyLarge, color = scheme.onSurfaceVariant)
                            Spacer(Modifier.height(4.dp))
                            Surface(color = scheme.primaryContainer.copy(alpha = .7f), shape = RoundedCornerShape(999.dp)) {
                                Text("PRIVATE REMOTE ACCESS", modifier = Modifier.padding(horizontal = 13.dp, vertical = 7.dp), style = MaterialTheme.typography.labelMedium, color = scheme.onPrimaryContainer, letterSpacing = 1.sp)
                            }
                        }
                        item {
                            Surface(color = scheme.surface.copy(alpha = .72f), shape = RoundedCornerShape(28.dp), border = BorderStroke(1.dp, scheme.outlineVariant.copy(alpha = .9f))) {
                                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Outlined.Devices, contentDescription = null, tint = scheme.primary, modifier = Modifier.size(24.dp))
                                        Spacer(Modifier.width(10.dp))
                                        Text("Saved hosts", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                                        Surface(color = scheme.primaryContainer, shape = RoundedCornerShape(999.dp)) {
                                            Text("${profiles.size}", modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp), color = scheme.onPrimaryContainer, style = MaterialTheme.typography.labelLarge)
                                        }
                                    }
                                    Text("Save a profile for each computer or PocketRemote host. Profiles stay on this phone.", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                                    if (profiles.isEmpty()) Text("No hosts saved yet.", color = scheme.onSurfaceVariant)
                                }
                            }
                        }
                        items(profiles, key = { it.id }) { profile ->
                            Surface(color = scheme.surface.copy(alpha = .78f), shape = RoundedCornerShape(24.dp), border = BorderStroke(1.dp, if (selectedId == profile.id) scheme.primary.copy(alpha = .85f) else scheme.outlineVariant.copy(alpha = .9f))) {
                                Column(Modifier.fillMaxWidth().padding(15.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Column(Modifier.weight(1f)) {
                                            Text(profile.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium)
                                            Text(profile.url, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                                        }
                                        if (selectedId == profile.id) AssistChip(onClick = {}, label = { Text("Selected") })
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Button(onClick = { selectProfile(profile) }, modifier = Modifier.weight(1f)) {
                                            Icon(Icons.Outlined.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(7.dp)); Text("Connect")
                                        }
                                        OutlinedButton(onClick = { saveProfiles(profiles.filterNot { it.id == profile.id }) }) {
                                            Icon(Icons.Outlined.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(5.dp)); Text("Remove")
                                        }
                                    }
                                }
                            }
                        }
                        item {
                            Button(onClick = { showAdd = !showAdd }, modifier = Modifier.fillMaxWidth()) {
                                Icon(if (showAdd) Icons.Outlined.Close else Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(19.dp))
                                Spacer(Modifier.width(8.dp)); Text(if (showAdd) "Cancel adding host" else "Add a device")
                            }
                        }
                        if (showAdd) item {
                            Surface(color = scheme.surface.copy(alpha = .78f), shape = RoundedCornerShape(24.dp), border = BorderStroke(1.dp, scheme.outlineVariant.copy(alpha = .9f))) {
                                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Outlined.Link, contentDescription = null, tint = scheme.primary, modifier = Modifier.size(22.dp))
                                        Spacer(Modifier.width(9.dp)); Text("New host profile", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                                    }
                                    OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text("Device name") }, placeholder = { Text("My laptop") }, singleLine = true)
                                    OutlinedTextField(address, { address = it }, Modifier.fillMaxWidth(), label = { Text("Host URL") }, placeholder = { Text("https://remote.example.com") }, singleLine = true)
                                    Text("Use HTTPS or a trusted private VPN. Avoid exposing the host directly to the public internet.", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                                    Button(onClick = {
                                        val clean = address.trim().trimEnd('/')
                                        if ((clean.startsWith("https://") || clean.startsWith("http://")) && Uri.parse(clean).host != null) {
                                            val profile = ServerProfile(java.util.UUID.randomUUID().toString(), name.trim().ifBlank { Uri.parse(clean).host ?: "Remote host" }, clean)
                                            saveProfiles(profiles + profile)
                                            selectedId = profile.id
                                            prefs.edit().putString("selected_profile", selectedId).apply()
                                            name = ""; address = ""; showAdd = false
                                        }
                                    }, modifier = Modifier.fillMaxWidth(), enabled = address.trim().let { it.startsWith("https://") || it.startsWith("http://") }) {
                                        Icon(Icons.Outlined.Check, contentDescription = null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Save device")
                                    }
                                }
                            }
                        }
                        item { ShortcutRow("Local media library", "Browse audio, videos and images on this phone using Android's media index") { startActivity(Intent(this@MainActivity, LocalMediaActivity::class.java)) } }
                        item { ShortcutRow("Bluetooth pairing", "Open Android Bluetooth settings to pair nearby devices") { permissionPrompt = PermissionAction("Bluetooth pairing", "Android will handle device discovery and pairing. PocketRemote's current remote-desktop protocol uses the host URL over Wi-Fi, LAN or a trusted VPN; Bluetooth pairing alone does not create a remote-control link. A matching Bluetooth transport must be implemented on both endpoints before Bluetooth can carry a PocketRemote session.", "bluetooth") } }
                        item {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Outlined.Security, contentDescription = null, tint = scheme.primary, modifier = Modifier.size(25.dp))
                                Spacer(Modifier.width(10.dp)); Text("Permission setup", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                            }
                            Text("Choose each permission deliberately. PocketRemote explains why it may be needed before opening Android's system prompt or settings. Optional permissions are not required to save hosts or use the web dashboard.", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                        }
                        item { ShortcutRow("Notifications", if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) "Not granted · optional connection and status alerts" else "Granted or not required on this Android version") { permissionPrompt = PermissionAction("Notifications", "Allow PocketRemote to show connection status and future task alerts. This does not grant access to other apps' notifications.", "notifications") } }
                        item { ShortcutRow("App permissions", "Review permissions currently declared by PocketRemote") { permissionPrompt = PermissionAction("App permissions", "Review Android permissions for PocketRemote. Only enable a permission when a feature you use needs it.", "app") } }
                        item { ShortcutRow("Accessibility service", "Needed only for explicitly enabled assisted touch control") { permissionPrompt = PermissionAction("Accessibility", "An accessibility service can observe screen UI and perform actions. Enable it only if you trust this app and intentionally need the feature. The current build does not implement an accessibility service.", "accessibility") } }
                        item { ShortcutRow("Notification access", "Optional · read notifications only if a future feature needs them") { permissionPrompt = PermissionAction("Notification access", "Notification access can expose messages and alerts from other apps. The current build does not need this permission; leave it disabled unless a clearly explained feature is added.", "notification_access") } }
                        item { ShortcutRow("Display over other apps", "Optional · floating controls") { permissionPrompt = PermissionAction("Display over other apps", "This special access allows an app to draw over other apps. The current build does not require it; only enable it for a future floating-control feature you trust.", "overlay") } }
                        item { ShortcutRow("Battery optimization", "Optional · background reliability may vary by device") { permissionPrompt = PermissionAction("Battery settings", "Exempting an app from battery optimization may increase background battery use. Start with the default setting; change it only if background operation is actually needed.", "battery") } }
                        item { ShortcutRow("Network & internet", "Wi-Fi, hotspot and connectivity") { permissionPrompt = PermissionAction("Network settings", "Open Android network settings to configure connectivity. PocketRemote cannot change protected network settings silently.", "network") } }
                        item { ShortcutRow("Developer options", "Android debugging and development settings") { permissionPrompt = PermissionAction("Developer options", "These settings can expose debugging access. Enable USB or wireless debugging only on devices you control and turn it off when finished.", "developer") } }
                        item { Spacer(Modifier.height(8.dp)); Text("Android control boundaries", style = MaterialTheme.typography.titleMedium); Text("Screen capture requires Android's system consent. Camera, microphone, accessibility, file access and device administration require explicit permissions or user setup. A normal app cannot silently obtain unrestricted access to another phone.", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant) }
                    }
                }
            }
            permissionPrompt?.let { request ->
                AlertDialog(
                    onDismissRequest = { permissionPrompt = null },
                    title = { Text(request.title) },
                    text = { Text(request.explanation) },
                    confirmButton = {
                        TextButton(onClick = {
                            permissionPrompt = null
                            when (request.action) {
                                "notifications" -> if (Build.VERSION.SDK_INT >= 33) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                                "app" -> openSystemSettings(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))
                                "accessibility" -> openSystemSettings(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                                "notification_access" -> openSystemSettings("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS")
                                "overlay" -> if (Build.VERSION.SDK_INT >= 23) openSystemSettings(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
                                "battery" -> if (Build.VERSION.SDK_INT >= 23) openSystemSettings(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                                "network" -> openSystemSettings(Settings.ACTION_WIRELESS_SETTINGS)
                                "developer" -> openSystemSettings(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)
                                "bluetooth" -> openSystemSettings(Settings.ACTION_BLUETOOTH_SETTINGS)
                            }
                        }) { Text(if (request.action == "notifications") "Continue" else "Open settings") }
                    },
                    dismissButton = { TextButton(onClick = { permissionPrompt = null }) { Text("Not now") } }
                )
            }
        }
    }

    @Composable
    private fun ShortcutRow(title: String, description: String, onClick: () -> Unit) {
        Surface(onClick = onClick, color = MaterialTheme.colorScheme.surface.copy(alpha = .72f), shape = RoundedCornerShape(16.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = .10f))) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 17.dp), verticalAlignment = Alignment.CenterVertically) {
                Surface(shape = RoundedCornerShape(13.dp), color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = .65f), modifier = Modifier.size(42.dp)) {
                    Box(contentAlignment = Alignment.Center) { Icon(permissionIcon(title), contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(21.dp)) }
                }
                Spacer(Modifier.width(13.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(title, style = MaterialTheme.typography.titleSmall)
                    Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Icon(Icons.Outlined.ArrowForward, contentDescription = "Open $title", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(21.dp))
            }
        }
    }

    @Composable
    private fun permissionIcon(title: String) = when (title) {
        "Notifications" -> Icons.Outlined.Notifications
        "App permissions" -> Icons.Outlined.Settings
        "Accessibility service" -> Icons.Outlined.Accessibility
        "Notification access" -> Icons.Outlined.NotificationsActive
        "Display over other apps" -> Icons.Outlined.Layers
        "Battery optimization" -> Icons.Outlined.BatteryChargingFull
        "Network & internet" -> Icons.Outlined.Wifi
        "Local media library" -> Icons.Outlined.LibraryMusic
        "Bluetooth pairing" -> Icons.Outlined.Bluetooth
        "Developer options" -> Icons.Outlined.BugReport
        else -> Icons.Outlined.Security
    }

    private fun loadProfiles(prefs: android.content.SharedPreferences): List<ServerProfile> {
        val raw = prefs.getString("server_profiles", null)
        if (raw != null) return try {
            val json = JSONArray(raw)
            (0 until json.length()).mapNotNull { i ->
                val o = json.optJSONObject(i) ?: return@mapNotNull null
                val url = o.optString("url").trim().trimEnd('/')
                if (Uri.parse(url).host.isNullOrBlank() || !(url.startsWith("https://") || url.startsWith("http://"))) null
                else ServerProfile(o.optString("id", java.util.UUID.randomUUID().toString()), o.optString("name", "Remote host"), url)
            }
        } catch (_: Exception) { emptyList() }
        val legacy = prefs.getString("server_url", "")?.trim()?.trimEnd('/') ?: ""
        return if (legacy.isNotBlank() && Uri.parse(legacy).host != null) {
            listOf(ServerProfile("legacy", "Saved host", legacy)).also { list ->
                val json = JSONArray().put(JSONObject().put("id", list[0].id).put("name", list[0].name).put("url", list[0].url))
                prefs.edit().putString("server_profiles", json.toString()).putString("selected_profile", "legacy").apply()
            }
        } else emptyList()
    }

    private fun openSystemSettings(action: String, data: Uri? = null) {
        try { startActivity(Intent(action).apply { if (data != null) this.data = data }) }
        catch (_: Exception) { startActivity(Intent(Settings.ACTION_SETTINGS)) }
    }

    private fun web(url: String) = WebView(this).apply {
        val host = Uri.parse(url).host
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        settings.mediaPlaybackRequiresUserGesture = true
        webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val destination = request.url
                if (destination.host == host && destination.scheme in listOf("http", "https")) return false
                return true
            }
        }
        webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(view: WebView, callback: ValueCallback<Array<Uri>>, params: FileChooserParams): Boolean {
                pick?.onReceiveValue(null); pick = callback; picker.launch("*/*"); return true
            }
        }
        setDownloadListener { link, _, disposition, type, _ ->
            val name = URLUtil.guessFileName(link, disposition, type)
            val request = DownloadManager.Request(Uri.parse(link))
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            if (Build.VERSION.SDK_INT >= 29) request.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name)
            getSystemService(DownloadManager::class.java).enqueue(request)
        }
        loadUrl(url)
    }
}
