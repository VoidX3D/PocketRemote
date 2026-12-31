package dev.voidx3d.pocketremote

import android.Manifest
import android.content.ContentUris
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class LocalMediaActivity : ComponentActivity() {
    private val database by lazy { MediaLibraryDb(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val context = LocalContext.current
            val prefs = remember { AppPrefs.get(context) }
            var appearance by remember { mutableStateOf(loadAppearance(prefs)) }
            LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
                appearance = loadAppearance(prefs)
            }
            PocketRemoteTheme(appearance) {
                MediaLibraryScreen(database)
            }
        }
    }
}

private enum class MediaCategory(val labelRes: Int) {
    AUDIO(R.string.media_category_audio),
    VIDEO(R.string.media_category_video),
    IMAGES(R.string.media_category_images),
    RECENT(R.string.media_category_recent),
}

private data class LocalMediaItem(
    val uri: Uri,
    val name: String,
    val mime: String?,
    val size: Long,
    val modified: Long,
    val kind: MediaCategory,
)

@Composable
private fun MediaLibraryScreen(database: MediaLibraryDb) {
    val context = LocalContext.current
    var category by rememberSaveable { mutableStateOf(MediaCategory.AUDIO) }
    var query by rememberSaveable { mutableStateOf("") }
    var refreshKey by rememberSaveable { mutableIntStateOf(0) }
    var media by remember { mutableStateOf<List<LocalMediaItem>>(emptyList()) }
    var history by remember { mutableStateOf<List<MediaHistoryEntry>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var hasAccess by remember { mutableStateOf(hasLocalMediaAccess(context)) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        hasAccess = hasLocalMediaAccess(context)
        refreshKey++
    }
    val documentPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            val name = displayName(context, uri)
            val mime = context.contentResolver.getType(uri)
            database.recordOpened(uri.toString(), name, mime)
            refreshKey++
            DocumentViewerActivity.start(context, uri, name, mime)
        }
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        hasAccess = hasLocalMediaAccess(context)
        refreshKey++
    }
    BackHandler { (context as? ComponentActivity)?.finish() ?: Unit }

    LaunchedEffect(refreshKey, category, hasAccess) {
        history = withContext(Dispatchers.IO) { database.recent() }
        if (!hasAccess || category == MediaCategory.RECENT) {
            media = emptyList()
            loading = false
            return@LaunchedEffect
        }
        loading = true
        media = withContext(Dispatchers.IO) { queryMedia(context, category) }
        loading = false
    }

    val filtered = remember(media, query) {
        val needle = query.trim().lowercase()
        if (needle.isEmpty()) media else media.filter { it.name.lowercase().contains(needle) }
    }
    val filteredHistory = remember(history, query) {
        val needle = query.trim().lowercase()
        if (needle.isEmpty()) history else history.filter { it.name.lowercase().contains(needle) }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(260.dp)
                .background(
                    Brush.verticalGradient(
                        listOf(
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                            Color.Transparent,
                        ),
                    ),
                ),
        )
        Scaffold(
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
        ) { padding ->
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(horizontal = 18.dp),
            ) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    FilledIconButton(
                        onClick = { (context as? ComponentActivity)?.finish() ?: Unit },
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                        ),
                    ) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = stringResource(R.string.action_back)) }
                    Box(Modifier.weight(1f)) {
                        Column {
                            Text(
                                stringResource(R.string.media_title),
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                stringResource(R.string.media_subtitle),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    FilledIconButton(
                        onClick = { documentPicker.launch(arrayOf("*/*")) },
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        ),
                    ) { Icon(Icons.Outlined.FolderOpen, contentDescription = stringResource(R.string.media_open_document)) }
                }

                Spacer(Modifier.height(16.dp))
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text(stringResource(R.string.media_search_hint)) },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(18.dp),
                )
                Spacer(Modifier.height(12.dp))

                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    MediaCategory.entries.forEachIndexed { index, item ->
                        SegmentedButton(
                            selected = category == item,
                            onClick = { category = item },
                            shape = SegmentedButtonDefaults.itemShape(index, MediaCategory.entries.size),
                        ) {
                            Text(
                                stringResource(item.labelRes),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                    }
                }

                if (!hasAccess && category != MediaCategory.RECENT) {
                    Spacer(Modifier.height(16.dp))
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                BrandIconTile(
                                    Icons.Outlined.FolderOpen,
                                    MaterialTheme.colorScheme.secondary,
                                    MaterialTheme.colorScheme.onSecondary,
                                )
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        stringResource(R.string.media_permission_title),
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    )
                                    Text(
                                        stringResource(R.string.media_permission_body),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f),
                                    )
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Button(
                                    onClick = { permissionLauncher.launch(requiredLocalMediaPermissions()) },
                                    modifier = Modifier.weight(1f),
                                ) { Text(stringResource(R.string.media_permission_button)) }
                                FilledTonalButton(
                                    onClick = {
                                        context.startActivity(
                                            Intent(
                                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                                Uri.parse("package:${context.packageName}"),
                                            ),
                                        )
                                    },
                                    modifier = Modifier.weight(1f),
                                ) { Text(stringResource(R.string.action_open_settings)) }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    when {
                        loading -> Column(
                            Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            LinearProgressIndicator(Modifier.fillMaxWidth(0.5f))
                            Spacer(Modifier.height(12.dp))
                            Text(
                                stringResource(R.string.generic_loading),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        category == MediaCategory.RECENT -> RecentList(
                            entries = filteredHistory,
                            queryActive = query.isNotBlank(),
                            onOpen = { entry ->
                                val uri = Uri.parse(entry.uri)
                                database.recordOpened(entry.uri, entry.name, entry.mimeType)
                                refreshKey++
                                when {
                                    entry.mimeType?.startsWith("audio/") == true ->
                                        MusicPlayerActivity.start(context, uri, entry.name)
                                    entry.mimeType?.startsWith("video/") == true ||
                                        entry.mimeType?.startsWith("image/") == true ->
                                        openMedia(context, LocalMediaItem(uri, entry.name, entry.mimeType, 0, 0, MediaCategory.IMAGES))
                                    else -> DocumentViewerActivity.start(context, uri, entry.name, entry.mimeType)
                                }
                            },
                        )

                        !hasAccess -> Box(Modifier.fillMaxSize())

                        filtered.isEmpty() -> EmptyMediaList(
                            title = stringResource(
                                if (query.isNotBlank()) R.string.media_empty_search else R.string.media_empty,
                            ),
                            body = stringResource(R.string.media_empty_body),
                        )

                        else -> LazyColumn(
                            contentPadding = PaddingValues(bottom = 26.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            items(filtered, key = { it.uri.toString() }) { item ->
                                MediaRow(item = item, onClick = {
                                    database.recordOpened(item.uri.toString(), item.name, item.mime)
                                    refreshKey++
                                    if (item.kind == MediaCategory.AUDIO) {
                                        MusicPlayerActivity.start(context, item.uri, item.name)
                                    } else {
                                        openMedia(context, item)
                                    }
                                })
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MediaRow(item: LocalMediaItem, onClick: () -> Unit) {
    val icon = when (item.kind) {
        MediaCategory.AUDIO -> Icons.Outlined.AudioFile
        MediaCategory.VIDEO -> Icons.Outlined.Movie
        MediaCategory.IMAGES -> Icons.Outlined.Image
        MediaCategory.RECENT -> Icons.Outlined.Description
    }
    ShortcutCard(
        icon = icon,
        title = item.name,
        description = listOfNotNull(
            formatSize(item.size).takeIf { item.size > 0 },
            item.mime?.substringBefore(';'),
        ).joinToString(" · "),
        onClick = onClick,
        trailing = {
            Icon(
                Icons.AutoMirrored.Outlined.OpenInNew,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
        },
    )
}

@Composable
private fun RecentList(
    entries: List<MediaHistoryEntry>,
    queryActive: Boolean,
    onOpen: (MediaHistoryEntry) -> Unit,
) {
    if (entries.isEmpty()) {
        EmptyMediaList(
            title = stringResource(if (queryActive) R.string.media_empty_search else R.string.media_recent_empty),
            body = stringResource(R.string.media_empty_body),
        )
        return
    }
    LazyColumn(
        contentPadding = PaddingValues(bottom = 26.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(entries, key = { it.uri }) { entry ->
            val icon = when {
                entry.mimeType?.startsWith("audio/") == true -> Icons.Outlined.LibraryMusic
                entry.mimeType?.startsWith("video/") == true -> Icons.Outlined.VideoLibrary
                entry.mimeType?.startsWith("image/") == true -> Icons.Outlined.Image
                else -> Icons.Outlined.Description
            }
            ShortcutCard(
                icon = icon,
                title = entry.name,
                description = entry.mimeType ?: stringResource(R.string.media_category_recent),
                onClick = { onOpen(entry) },
                trailing = {
                    Icon(
                        Icons.AutoMirrored.Outlined.OpenInNew,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                },
            )
        }
    }
}

@Composable
private fun EmptyMediaList(title: String, body: String) {
    Column(
        Modifier.fillMaxSize().padding(horizontal = 24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        BrandIconTile(
            Icons.Outlined.FolderOpen,
            MaterialTheme.colorScheme.surfaceContainerHigh,
            MaterialTheme.colorScheme.onSurfaceVariant,
            size = 66.dp,
            corner = 22.dp,
            iconSize = 30.dp,
        )
        Spacer(Modifier.height(14.dp))
        Text(title, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(6.dp))
        Text(
            body,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun hasLocalMediaAccess(context: android.content.Context): Boolean =
    requiredLocalMediaPermissions().any { permission ->
        ContextCompat.checkSelfPermission(context, permission) == android.content.pm.PackageManager.PERMISSION_GRANTED
    }

private fun requiredLocalMediaPermissions(): Array<String> = when {
    Build.VERSION.SDK_INT >= 34 -> arrayOf(
        Manifest.permission.READ_MEDIA_AUDIO,
        Manifest.permission.READ_MEDIA_VIDEO,
        Manifest.permission.READ_MEDIA_IMAGES,
        "android.permission.READ_MEDIA_VISUAL_USER_SELECTED",
    )
    Build.VERSION.SDK_INT >= 33 -> arrayOf(
        Manifest.permission.READ_MEDIA_AUDIO,
        Manifest.permission.READ_MEDIA_VIDEO,
        Manifest.permission.READ_MEDIA_IMAGES,
    )
    else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
}

private fun queryMedia(context: android.content.Context, category: MediaCategory): List<LocalMediaItem> {
    val collection = when (category) {
        MediaCategory.AUDIO -> MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        MediaCategory.VIDEO -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        else -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI
    }
    val projection = arrayOf(
        MediaStore.MediaColumns._ID,
        MediaStore.MediaColumns.DISPLAY_NAME,
        MediaStore.MediaColumns.MIME_TYPE,
        MediaStore.MediaColumns.SIZE,
        MediaStore.MediaColumns.DATE_MODIFIED,
    )
    val result = mutableListOf<LocalMediaItem>()
    try {
        context.contentResolver.query(
            collection,
            projection,
            null,
            null,
            "${MediaStore.MediaColumns.DATE_MODIFIED} DESC",
        )?.use { cursor ->
            val idCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
            val nameCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
            val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.MIME_TYPE)
            val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
            val dateCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_MODIFIED)
            while (cursor.moveToNext()) {
                val id = cursor.getLong(idCol)
                result += LocalMediaItem(
                    uri = ContentUris.withAppendedId(collection, id),
                    name = cursor.getString(nameCol) ?: "Untitled",
                    mime = cursor.getString(mimeCol),
                    size = cursor.getLong(sizeCol),
                    modified = cursor.getLong(dateCol),
                    kind = category,
                )
            }
        }
    } catch (_: SecurityException) {
        return emptyList()
    }
    return result
}

private fun openMedia(context: android.content.Context, media: LocalMediaItem) {
    val intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(media.uri, media.mime ?: "*/*")
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    try {
        context.startActivity(intent)
    } catch (_: Exception) {
        Toast.makeText(context, R.string.media_no_handler, Toast.LENGTH_SHORT).show()
    }
}

private fun displayName(context: android.content.Context, uri: Uri): String {
    var name: String? = null
    context.contentResolver.query(uri, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) name = cursor.getString(0)
    }
    return name ?: uri.lastPathSegment?.substringAfterLast('/') ?: "Document"
}

private fun formatSize(size: Long): String = when {
    size <= 0L -> ""
    size < 1024 -> "$size B"
    size < 1024 * 1024 -> "%.1f KB".format(size / 1024.0)
    size < 1024L * 1024 * 1024 -> "%.1f MB".format(size / (1024.0 * 1024.0))
    else -> "%.1f GB".format(size / (1024.0 * 1024.0 * 1024.0))
}
