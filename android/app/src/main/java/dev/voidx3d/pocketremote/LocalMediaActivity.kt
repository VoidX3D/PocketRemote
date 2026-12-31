package dev.voidx3d.pocketremote

import android.Manifest
import android.content.ContentUris
import android.content.Intent
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import java.text.DateFormat
import java.util.Date

private data class LocalMediaItem(val uri: Uri, val name: String, val mime: String?, val size: Long, val modified: Long, val kind: String)

class LocalMediaActivity : ComponentActivity() {
    private val database by lazy { MediaLibraryDb(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme(colorScheme = darkColorScheme(primary = androidx.compose.ui.graphics.Color(0xFFC7C0FF), secondary = androidx.compose.ui.graphics.Color(0xFFB6E4D8))) { MediaLibraryScreen() } }
    }

    @Composable
    private fun MediaLibraryScreen() {
        var category by remember { mutableStateOf("Audio") }
        var query by remember { mutableStateOf("") }
        var items by remember { mutableStateOf(emptyList<LocalMediaItem>()) }
        var history by remember { mutableStateOf(database.recent()) }
        var busy by remember { mutableStateOf(false) }
        var message by remember { mutableStateOf("") }
        var refreshKey by remember { mutableIntStateOf(0) }
        val permissions = remember { requiredPermissions() }
        val hasAccess = when (category) {
            "Audio" -> hasPermission(Manifest.permission.READ_MEDIA_AUDIO, Build.VERSION.SDK_INT >= 33)
            "Video" -> hasPermission(Manifest.permission.READ_MEDIA_VIDEO, Build.VERSION.SDK_INT >= 33) || (Build.VERSION.SDK_INT >= 34 && hasPermission("android.permission.READ_MEDIA_VISUAL_USER_SELECTED", true))
            "Images" -> hasPermission(Manifest.permission.READ_MEDIA_IMAGES, Build.VERSION.SDK_INT >= 33) || (Build.VERSION.SDK_INT >= 34 && hasPermission("android.permission.READ_MEDIA_VISUAL_USER_SELECTED", true))
            else -> true
        }
        val requestAccess = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
            if (result.values.any { it }) refreshKey++ else message = "Media access was not granted. You can still browse files you choose with Android's file picker."
        }
        BackHandler { finish() }
        LaunchedEffect(refreshKey, category) {
            if (!hasAccess && refreshKey == 0) return@LaunchedEffect
            busy = true
            items = queryMedia(category)
            busy = false
        }
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 18.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { finish() }) { Icon(Icons.Outlined.ArrowBack, contentDescription = "Back") }
                    Column(Modifier.weight(1f)) {
                        Text("Local media", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                        Text("On this Android device", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick = { refreshKey++ }) { Icon(Icons.Outlined.Refresh, contentDescription = "Refresh library") }
                }
                Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(20.dp)) {
                    Column(Modifier.fillMaxWidth().padding(15.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Permission-scoped library", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text("PocketRemote indexes media Android lets it read. It does not scan private app folders or bypass Android's media permissions.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { requestAccess.launch(permissions.toTypedArray()) }, enabled = permissions.isNotEmpty()) { Icon(Icons.Outlined.FolderOpen, contentDescription = null); Spacer(Modifier.width(6.dp)); Text(if (hasAccess) "Review access" else "Grant media access") }
                            OutlinedButton(onClick = { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))) }) { Text("App settings") }
                        }
                    }
                }
                OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Search media") }, leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) })
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    listOf("Audio", "Video", "Images", "Recent").forEachIndexed { index, value ->
                        SegmentedButton(selected = category == value, onClick = { category = value }, shape = SegmentedButtonDefaults.itemShape(index, 4)) { Text(value) }
                    }
                }
                if (!hasAccess && category != "Recent") {
                    EmptyMediaState("Media permission needed", "Grant audio, video or image access to browse the matching device library.")
                } else if (busy) {
                    Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                } else {
                    val visible = if (category == "Recent") history.filter { it.name.contains(query, ignoreCase = true) }.map { LocalMediaItem(Uri.parse(it.uri), it.name, it.mimeType, 0, it.lastOpened / 1000, "Recent") } else items.filter { it.name.contains(query, ignoreCase = true) }
                    if (visible.isEmpty()) EmptyMediaState("No media found", "Try another category or refresh after adding files to your device.")
                    else LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 18.dp)) {
                        items(visible, key = { it.uri.toString() }) { media ->
                            Surface(onClick = { openMedia(media); history = database.recent() }, color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .72f), shape = RoundedCornerShape(17.dp)) {
                                Row(Modifier.fillMaxWidth().padding(13.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Surface(shape = RoundedCornerShape(13.dp), color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.size(44.dp)) {
                                        Box(contentAlignment = Alignment.Center) { Icon(when(media.kind) { "Audio" -> Icons.Outlined.AudioFile; "Video" -> Icons.Outlined.VideoFile; "Images" -> Icons.Outlined.Image; else -> Icons.Outlined.History }, contentDescription = null) }
                                    }
                                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                        Text(media.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium, maxLines = 2)
                                        Text(if (media.size > 0) "${formatSize(media.size)} · ${media.mime ?: media.kind}" else media.mime ?: media.kind, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                                    }
                                    Icon(Icons.Outlined.OpenInNew, contentDescription = "Open ${media.name}", tint = MaterialTheme.colorScheme.primary)
                                }
                            }
                        }
                    }
                }
                if (message.isNotBlank()) Text(message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }

    @Composable
    private fun EmptyMediaState(title: String, description: String) {
        Column(Modifier.fillMaxWidth().padding(vertical = 24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Outlined.LibraryMusic, contentDescription = null, modifier = Modifier.size(34.dp), tint = MaterialTheme.colorScheme.primary)
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }

    private fun hasPermission(permission: String, modernPermission: Boolean): Boolean {
        val actual = if (!modernPermission && Build.VERSION.SDK_INT < 33) Manifest.permission.READ_EXTERNAL_STORAGE else permission
        return ContextCompat.checkSelfPermission(this, actual) == PackageManager.PERMISSION_GRANTED
    }

    private fun requiredPermissions(): List<String> = when {
        Build.VERSION.SDK_INT >= 34 -> listOf(Manifest.permission.READ_MEDIA_AUDIO, Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.READ_MEDIA_IMAGES, "android.permission.READ_MEDIA_VISUAL_USER_SELECTED")
        Build.VERSION.SDK_INT >= 33 -> listOf(Manifest.permission.READ_MEDIA_AUDIO, Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.READ_MEDIA_IMAGES)
        else -> listOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    }

    private fun queryMedia(category: String): List<LocalMediaItem> {
        if (category == "Recent") return emptyList()
        val (collection, kind) = when (category) {
            "Audio" -> MediaStore.Audio.Media.EXTERNAL_CONTENT_URI to "Audio"
            "Video" -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI to "Video"
            else -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI to "Images"
        }
        val projection = arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.MIME_TYPE, MediaStore.MediaColumns.SIZE, MediaStore.MediaColumns.DATE_MODIFIED)
        val results = mutableListOf<LocalMediaItem>()
        try {
            contentResolver.query(collection, projection, null, null, "${MediaStore.MediaColumns.DATE_MODIFIED} DESC")?.use { cursor: Cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
                val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.MIME_TYPE)
                val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
                val dateCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_MODIFIED)
                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol); val name = cursor.getString(nameCol) ?: "Unnamed media"
                    results += LocalMediaItem(ContentUris.withAppendedId(collection, id), name, cursor.getString(mimeCol), cursor.getLong(sizeCol), cursor.getLong(dateCol), kind)
                }
            }
        } catch (_: SecurityException) { }
        return results
    }

    private fun openMedia(media: LocalMediaItem) {
        database.recordOpened(media.uri.toString(), media.name, media.mime)
        val intent = Intent(Intent.ACTION_VIEW).setDataAndType(media.uri, media.mime ?: when(media.kind) { "Audio" -> "audio/*"; "Video" -> "video/*"; else -> "image/*" }).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        try { startActivity(intent) } catch (_: Exception) {
            android.widget.Toast.makeText(this, "No app can open this file type.", android.widget.Toast.LENGTH_LONG).show()
        }
    }

    private fun formatSize(size: Long): String {
        if (size < 1024) return "$size B"
        val kb = size / 1024.0
        if (kb < 1024) return "${"%.1f".format(kb)} KB"
        return "${"%.1f".format(kb / 1024)} MB"
    }
}
