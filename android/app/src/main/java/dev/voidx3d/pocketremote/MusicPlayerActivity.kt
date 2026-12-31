package dev.voidx3d.pocketremote

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Forward10
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.automirrored.outlined.QueueMusic
import androidx.compose.material.icons.outlined.Replay10
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material.icons.outlined.SkipPrevious
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.max

internal data class AudioTrack(
    val uri: Uri,
    val name: String,
    val artist: String,
    val album: String,
    val duration: Long,
)

/** Built-in music player backed by Android's own MediaPlayer and MediaStore index. */
class MusicPlayerActivity : ComponentActivity() {
    companion object {
        fun start(context: Context, uri: Uri, name: String) {
            val intent = Intent(context, MusicPlayerActivity::class.java).apply {
                data = uri
                putExtra("name", name)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(intent)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val appearance = remember { loadAppearance(AppPrefs.get(applicationContext)) }
            PocketRemoteTheme(appearance) {
                MusicPlayerScreen(
                    initialUri = intent.data,
                    initialName = intent.getStringExtra("name"),
                    onBack = { finish() },
                )
            }
        }
    }
}

private fun hasAudioPermission(context: Context): Boolean {
    val permission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.READ_MEDIA_AUDIO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }
    return ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
}

private fun queryAudioTracks(context: Context): List<AudioTrack> {
    val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
    } else {
        MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
    }
    val projection = arrayOf(
        MediaStore.Audio.Media._ID,
        MediaStore.Audio.Media.DISPLAY_NAME,
        MediaStore.Audio.Media.TITLE,
        MediaStore.Audio.Media.ARTIST,
        MediaStore.Audio.Media.ALBUM,
        MediaStore.Audio.Media.DURATION,
    )
    val result = mutableListOf<AudioTrack>()
    try {
        context.contentResolver.query(
            collection,
            projection,
            "${MediaStore.Audio.Media.DURATION} > 0",
            null,
            "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE ASC",
        )?.use { cursor ->
            val idColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val nameColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
            val titleColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
            val artistColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
            val albumColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
            val durationColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
            while (cursor.moveToNext()) {
                val id = cursor.getLong(idColumn)
                val title = cursor.getString(titleColumn)?.takeIf { it.isNotBlank() }
                    ?: cursor.getString(nameColumn)
                    ?: "Audio"
                val artist = cursor.getString(artistColumn)?.takeUnless { it == "<unknown>" || it.isBlank() }
                    ?: ""
                val album = cursor.getString(albumColumn)?.takeUnless { it == "<unknown>" || it.isBlank() }
                    ?: ""
                result += AudioTrack(
                    uri = ContentUris.withAppendedId(collection, id),
                    name = title,
                    artist = artist,
                    album = album,
                    duration = cursor.getLong(durationColumn),
                )
            }
        }
    } catch (_: SecurityException) {
        // Permission can be revoked between check and query.
    }
    return result
}

@Composable
private fun MusicPlayerScreen(initialUri: Uri?, initialName: String?, onBack: () -> Unit) {
    val context = LocalContext.current
    var permissionGranted by remember { mutableStateOf(hasAudioPermission(context) or (initialUri != null)) }
    var refreshKey by remember { mutableIntStateOf(0) }
    var tracks by remember { mutableStateOf<List<AudioTrack>>(emptyList()) }
    var currentIndex by remember { mutableIntStateOf(0) }
    var currentTrack by remember { mutableStateOf<AudioTrack?>(null) }
    var player by remember { mutableStateOf<MediaPlayer?>(null) }
    var isPrepared by remember { mutableStateOf(false) }
    var isPlaying by remember { mutableStateOf(false) }
    var progressMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        permissionGranted = granted or (initialUri != null)
        refreshKey++
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        permissionGranted = hasAudioPermission(context) or (initialUri != null)
    }

    LaunchedEffect(permissionGranted, refreshKey) {
        if (!permissionGranted) return@LaunchedEffect
        val loaded = withContext(Dispatchers.IO) { queryAudioTracks(context) }.toMutableList()
        if (initialUri != null && loaded.none { it.uri == initialUri }) {
            loaded.add(
                0,
                AudioTrack(
                    uri = initialUri,
                    name = initialName?.substringBeforeLast('.')?.ifBlank { null } ?: "Audio",
                    artist = "",
                    album = "",
                    duration = 0,
                ),
            )
        }
        tracks = loaded
        val preferred = loaded.indexOfFirst { it.uri == initialUri }.takeIf { it >= 0 } ?: 0
        currentIndex = preferred
        currentTrack = loaded.getOrNull(preferred)
    }

    BackHandler { onBack() }

    DisposableEffect(currentTrack?.uri) {
        val track = currentTrack
        if (track == null) {
            onDispose { }
        } else {
            val mp = MediaPlayer()
            player = mp
            isPrepared = false
            isPlaying = false
            progressMs = 0L
            durationMs = 0L
            errorMessage = null
            try {
                mp.setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build(),
                )
                mp.setDataSource(context, track.uri)
                mp.setOnPreparedListener { prepared ->
                    isPrepared = true
                    durationMs = prepared.duration.toLong().coerceAtLeast(0)
                    prepared.start()
                    isPlaying = true
                }
                mp.setOnCompletionListener {
                    if (tracks.size > 1) {
                        currentIndex = (currentIndex + 1) % tracks.size
                        currentTrack = tracks[currentIndex]
                    } else {
                        isPlaying = false
                        progressMs = 0L
                        runCatching { it.seekTo(0) }
                    }
                }
                mp.setOnErrorListener { _, _, _ ->
                    errorMessage = "This audio file could not be played."
                    isPrepared = false
                    isPlaying = false
                    true
                }
                mp.prepareAsync()
            } catch (error: Exception) {
                errorMessage = error.message ?: "This audio file could not be opened."
            }
            onDispose {
                if (player === mp) player = null
                runCatching { mp.release() }
            }
        }
    }

    LaunchedEffect(isPlaying, isPrepared, currentIndex) {
        while (isPlaying && isPrepared) {
            val mp = player ?: break
            runCatching {
                progressMs = mp.currentPosition.toLong().coerceAtLeast(0L)
                val reported = mp.duration.toLong()
                if (reported > 0) durationMs = reported
            }
            delay(350)
        }
    }

    fun selectTrack(index: Int) {
        if (index in tracks.indices) {
            currentIndex = index
            currentTrack = tracks[index]
        }
    }

    fun togglePlay() {
        val mp = player ?: return
        if (!isPrepared) return
        runCatching {
            if (mp.isPlaying) {
                mp.pause()
                isPlaying = false
            } else {
                mp.start()
                isPlaying = true
            }
        }
    }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 20.dp),
        ) {
            Row(
                Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.action_back))
                }
                Text(
                    stringResource(R.string.player_title),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f),
                )
                BrandPill(
                    text = stringResource(R.string.player_library),
                    container = MaterialTheme.colorScheme.surfaceContainerHigh,
                    content = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (!permissionGranted && tracks.isEmpty()) {
                Box(
                    Modifier.fillMaxSize().padding(bottom = 32.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    PocketCard(contentPadding = 24.dp) {
                        Column(
                            Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            BrandIconTile(
                                Icons.Outlined.MusicNote,
                                size = 64.dp,
                                corner = 22.dp,
                                iconSize = 30.dp,
                            )
                            Text(
                                stringResource(R.string.player_permission_needed),
                                style = MaterialTheme.typography.titleLarge,
                                textAlign = TextAlign.Center,
                            )
                            Text(
                                stringResource(R.string.player_no_tracks_body),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                            FilledIconButton(
                                onClick = {
                                    val permission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                        Manifest.permission.READ_MEDIA_AUDIO
                                    } else {
                                        Manifest.permission.READ_EXTERNAL_STORAGE
                                    }
                                    permissionLauncher.launch(permission)
                                },
                                modifier = Modifier.height(48.dp).fillMaxWidth(),
                            ) {
                                Text(stringResource(R.string.player_allow_audio), style = MaterialTheme.typography.titleSmall)
                            }
                        }
                    }
                }
            } else {
                LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    item {
                        NowPlayingArtwork(currentTrack, errorMessage, isPrepared)
                        Spacer(Modifier.height(14.dp))
                        Text(
                            currentTrack?.name ?: stringResource(R.string.player_unknown_title),
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            currentTrack?.artist?.takeIf { it.isNotBlank() }
                                ?: stringResource(R.string.player_unknown_artist),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(10.dp))
                        Slider(
                            value = progressMs.coerceIn(0L, max(1L, durationMs)).toFloat(),
                            onValueChange = { value ->
                                progressMs = value.toLong()
                                player?.takeIf { isPrepared }?.let { mp ->
                                    runCatching { mp.seekTo(value.toInt()) }
                                }
                            },
                            valueRange = 0f..max(1L, durationMs).toFloat(),
                            enabled = isPrepared,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(
                                formatPlayerTime(progressMs),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                formatPlayerTime(durationMs),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            IconButton(
                                onClick = { selectTrack((currentIndex - 1 + tracks.size).mod(tracks.size)) },
                                enabled = tracks.size > 1,
                            ) {
                                Icon(Icons.Outlined.SkipPrevious, stringResource(R.string.player_previous))
                            }
                            FilledIconButton(
                                onClick = {
                                    player?.takeIf { isPrepared }?.let { mp ->
                                        runCatching { mp.seekTo((mp.currentPosition - 10_000).coerceAtLeast(0)) }
                                    }
                                },
                                colors = IconButtonDefaults.filledIconButtonColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    contentColor = MaterialTheme.colorScheme.onSurface,
                                ),
                            ) {
                                Icon(Icons.Outlined.Replay10, stringResource(R.string.player_rewind))
                            }
                            FilledIconButton(
                                onClick = { togglePlay() },
                                enabled = isPrepared,
                                modifier = Modifier.size(72.dp),
                                colors = IconButtonDefaults.filledIconButtonColors(
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary,
                                ),
                            ) {
                                Icon(
                                    if (isPlaying) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                                    if (isPlaying) stringResource(R.string.player_pause) else stringResource(R.string.player_play),
                                    modifier = Modifier.size(36.dp),
                                )
                            }
                            FilledIconButton(
                                onClick = {
                                    player?.takeIf { isPrepared }?.let { mp ->
                                        val target = mp.currentPosition + 10_000
                                        runCatching { mp.seekTo(target.coerceAtMost(max(0, mp.duration))) }
                                    }
                                },
                                colors = IconButtonDefaults.filledIconButtonColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    contentColor = MaterialTheme.colorScheme.onSurface,
                                ),
                            ) {
                                Icon(Icons.Outlined.Forward10, stringResource(R.string.player_forward))
                            }
                            IconButton(
                                onClick = { selectTrack((currentIndex + 1) % tracks.size) },
                                enabled = tracks.size > 1,
                            ) {
                                Icon(Icons.Outlined.SkipNext, stringResource(R.string.player_next))
                            }
                        }
                        errorMessage?.let { message ->
                            Spacer(Modifier.height(8.dp))
                            Text(
                                message,
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        Spacer(Modifier.height(20.dp))
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(Icons.AutoMirrored.Outlined.QueueMusic, null, tint = MaterialTheme.colorScheme.primary)
                            Text(
                                stringResource(R.string.player_track_count, tracks.size),
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                    }
                    if (tracks.isEmpty()) {
                        item {
                            PocketCard(contentPadding = 20.dp) {
                                Text(
                                    stringResource(R.string.player_no_tracks_body),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    } else {
                        items(tracks.size, key = { tracks[it].uri.toString() + it }) { index ->
                            val track = tracks[index]
                            val selected = index == currentIndex
                            Surface(
                                onClick = { selectTrack(index) },
                                shape = RoundedCornerShape(18.dp),
                                color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
                                modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                            ) {
                                Row(
                                    Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    BrandIconTile(
                                        if (selected) Icons.Outlined.MusicNote else Icons.AutoMirrored.Outlined.QueueMusic,
                                        container = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
                                        content = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        size = 38.dp,
                                        corner = 12.dp,
                                        iconSize = 19.dp,
                                    )
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            track.name,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                            color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            listOf(
                                                track.artist.takeIf { it.isNotBlank() } ?: stringResource(R.string.player_unknown_artist),
                                                formatPlayerTime(track.duration),
                                            ).joinToString(" · "),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = .78f) else MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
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
}

@Composable
private fun NowPlayingArtwork(track: AudioTrack?, error: String?, prepared: Boolean) {
    val colors = MaterialTheme.colorScheme
    Box(
        Modifier
            .fillMaxWidth()
            .height(210.dp)
            .clip(RoundedCornerShape(30.dp))
            .background(
                Brush.linearGradient(
                    listOf(colors.primaryContainer, colors.secondaryContainer, colors.tertiaryContainer),
                ),
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(118.dp)
                .clip(CircleShape)
                .background(colors.surface.copy(alpha = .55f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Outlined.MusicNote,
                contentDescription = null,
                tint = colors.primary,
                modifier = Modifier.size(62.dp),
            )
        }
        if (track == null && error == null) {
            BrandPill(
                text = stringResource(R.string.player_no_tracks),
                container = colors.surface.copy(alpha = .78f),
                content = colors.onSurface,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 14.dp),
            )
        }
        if (prepared) {
            BrandPill(
                text = track?.album?.takeIf { it.isNotBlank() } ?: stringResource(R.string.player_title),
                container = colors.surface.copy(alpha = .78f),
                content = colors.onSurface,
                modifier = Modifier.align(Alignment.TopEnd).padding(14.dp),
            )
        }
    }
}

private fun formatPlayerTime(millis: Long): String {
    val safe = max(0L, millis)
    val minutes = TimeUnit.MILLISECONDS.toMinutes(safe)
    val seconds = TimeUnit.MILLISECONDS.toSeconds(safe) % 60
    if (minutes >= 60) {
        val hours = minutes / 60
        return String.format(Locale.US, "%d:%02d:%02d", hours, minutes % 60, seconds)
    }
    return String.format(Locale.US, "%d:%02d", minutes, seconds)
}
