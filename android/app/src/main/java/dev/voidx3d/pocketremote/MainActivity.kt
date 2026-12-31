package dev.voidx3d.pocketremote

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import java.util.UUID

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val context = LocalContext.current
            val prefs = remember { AppPrefs.get(context) }
            var appearance by remember { mutableStateOf(loadAppearance(prefs)) }
            var setupComplete by remember { mutableStateOf(isSetupComplete(prefs)) }
            var replaySetup by remember { mutableStateOf(false) }
            var profiles by remember { mutableStateOf(loadProfiles(prefs)) }
            var selectedId by remember { mutableStateOf(loadSelectedId(prefs)) }
            var openProfile by remember { mutableStateOf<ServerProfile?>(null) }
            var showPermissionsCenter by remember { mutableStateOf(false) }

            fun persist(next: List<ServerProfile>) {
                profiles = next
                val repaired = saveProfiles(prefs, next)
                selectedId = repaired
                saveSelectedId(prefs, repaired)
            }

            PocketRemoteTheme(appearance) {
                when {
                    !setupComplete || replaySetup -> SetupFlow(
                        onSkip = {
                            markSetupComplete(prefs, true)
                            setupComplete = true
                            replaySetup = false
                        },
                        onFinish = { hostName, hostUrl ->
                            val clean = hostUrl?.let(::normalizeHostUrl)
                            if (clean != null) {
                                val label = hostName.trim().ifBlank {
                                    Uri.parse(clean).host ?: "Remote host"
                                }
                                val existing = profiles.firstOrNull { it.url == clean }
                                if (existing != null) {
                                    selectedId = existing.id
                                    saveSelectedId(prefs, existing.id)
                                } else {
                                    val profile = ServerProfile(UUID.randomUUID().toString(), label, clean)
                                    val next = profiles + profile
                                    profiles = next
                                    saveProfiles(prefs, next)
                                    selectedId = profile.id
                                    saveSelectedId(prefs, profile.id)
                                }
                            }
                            markSetupComplete(prefs, true)
                            setupComplete = true
                            replaySetup = false
                        },
                    )

                    openProfile != null -> WebViewScreen(
                        url = openProfile!!.url,
                        title = openProfile!!.name,
                        onClose = { openProfile = null },
                    )

                    showPermissionsCenter -> PermissionsCenter(onClose = { showPermissionsCenter = false })

                    else -> PocketMainScreen(
                        appearance = appearance,
                        onAppearanceChange = {
                            appearance = it
                            saveAppearance(prefs, it)
                        },
                        profiles = profiles,
                        selectedId = selectedId,
                        onSelectHost = { id ->
                            selectedId = id
                            saveSelectedId(prefs, id)
                        },
                        onAddHost = { name, rawUrl ->
                            val clean = normalizeHostUrl(rawUrl)
                            if (clean != null) {
                                val profile = ServerProfile(
                                    UUID.randomUUID().toString(),
                                    name.trim().ifBlank { Uri.parse(clean).host ?: "Remote host" },
                                    clean,
                                )
                                val next = profiles + profile
                                profiles = next
                                saveProfiles(prefs, next)
                                selectedId = profile.id
                                saveSelectedId(prefs, profile.id)
                            }
                        },
                        onRemoveHost = { id ->
                            persist(profiles.filterNot { it.id == id })
                        },
                        onConnect = { profile ->
                            selectedId = profile.id
                            saveSelectedId(prefs, profile.id)
                            openProfile = profile
                        },
                        onLocalMedia = {
                            context.startActivity(Intent(context, LocalMediaActivity::class.java))
                        },
                        onMusic = {
                            context.startActivity(Intent(context, MusicPlayerActivity::class.java))
                        },
                        onPermissions = { showPermissionsCenter = true },
                        onReplaySetup = { replaySetup = true },
                    )
                }
            }
        }
    }
}
