package dev.voidx3d.pocketremote

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.RocketLaunch
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private enum class SetupPage(val eyebrow: String, val title: String, val subtitle: String) {
    WELCOME(
        "WELCOME TO POCKETREMOTE",
        "Your devices.\nOne control surface.",
        "A private, self-hosted remote desktop and media library for your own Linux computer. No cloud account, no third-party relay.",
    ),
    PERMISSIONS(
        "STEP 1 · PERMISSIONS",
        "Choose what this phone can access",
        "Review and allow the permissions PocketRemote can use. Everything here is optional and can be changed later in Settings.",
    ),
    PAIRING(
        "STEP 2 · PAIR A HOST",
        "Connect your first host",
        "Save the address of the computer running PocketRemote. You can also skip this and add hosts later from the home screen.",
    ),
}

private data class SetupPalette(
    val stage: Color,
    val onStage: Color,
    val accent: Color,
    val onAccent: Color,
)

@Composable
private fun SetupPage.palette(): SetupPalette {
    val colors = MaterialTheme.colorScheme
    return when (this) {
        SetupPage.WELCOME -> SetupPalette(colors.primaryContainer, colors.onPrimaryContainer, colors.primary, colors.onPrimary)
        SetupPage.PERMISSIONS -> SetupPalette(colors.secondaryContainer, colors.onSecondaryContainer, colors.secondary, colors.onSecondary)
        SetupPage.PAIRING -> SetupPalette(colors.tertiaryContainer, colors.onTertiaryContainer, colors.tertiary, colors.onTertiary)
    }
}

private fun SetupPage.icon(): ImageVector = when (this) {
    SetupPage.WELCOME -> Icons.Outlined.Devices
    SetupPage.PERMISSIONS -> Icons.Outlined.Security
    SetupPage.PAIRING -> Icons.Outlined.Link
}

/**
 * First-run flow inspired by ArchiveTune's onboarding:
 * full-bleed expressive stage, animated progress and a rounded content sheet.
 * Order is intentionally Permissions -> Pairing -> Home.
 */
@Composable
internal fun SetupFlow(
    onSkip: () -> Unit,
    onFinish: (hostName: String, hostUrl: String?) -> Unit,
) {
    var page by rememberSaveable { mutableIntStateOf(0) }
    var hostName by rememberSaveable { mutableStateOf("") }
    var hostUrl by rememberSaveable { mutableStateOf("") }
    var hostError by remember { mutableStateOf<String?>(null) }
    val current = SetupPage.entries[page]
    val palette = current.palette()
    val stageColor by animateColorAsState(palette.stage, label = "setupStage")
    val onStageColor by animateColorAsState(palette.onStage, label = "setupOnStage")
    val accent by animateColorAsState(palette.accent, label = "setupAccent")
    val onAccent by animateColorAsState(palette.onAccent, label = "setupOnAccent")
    val progress by animateFloatAsState((page + 1) / SetupPage.entries.size.toFloat(), label = "setupProgress")

    fun finish() {
        val raw = hostUrl.trim()
        if (raw.isNotEmpty() && normalizeHostUrl(raw) == null) {
            hostError = "Enter a valid http:// or https:// address, or skip this step."
            return
        }
        hostError = null
        onFinish(hostName.trim(), raw.takeIf { it.isNotEmpty() })
    }

    fun next() {
        if (page < SetupPage.entries.lastIndex) {
            page++
        } else {
            finish()
        }
    }

    BackHandler(enabled = page > 0) { page-- }

    BoxWithConstraints(Modifier.fillMaxSize().background(stageColor)) {
        val landscape = maxWidth > maxHeight
        val stageHeight = if (landscape) 166.dp else (maxHeight * 0.34f).coerceIn(214.dp, 292.dp)
        val sheetTop = stageHeight - 28.dp

        SetupStage(
            page = current,
            step = page + 1,
            total = SetupPage.entries.size,
            progress = progress,
            onStageColor = onStageColor,
            accent = accent,
            onAccent = onAccent,
            onBack = { if (page > 0) page-- },
            onSkip = onSkip,
            modifier = Modifier
                .fillMaxWidth()
                .height(stageHeight)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                .padding(horizontal = 16.dp, vertical = 8.dp),
        )

        Surface(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = sheetTop),
            shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 2.dp,
            shadowElevation = 10.dp,
        ) {
            Column(
                Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)),
            ) {
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    AnimatedContent(
                        targetState = current,
                        transitionSpec = {
                            val forward = targetState.ordinal > initialState.ordinal
                            val direction = if (forward) 1 else -1
                            (slideInHorizontally { it * direction / 4 } + fadeIn()) togetherWith
                                (slideOutHorizontally { -it * direction / 4 } + fadeOut())
                        },
                        label = "setupPageContent",
                        modifier = Modifier.fillMaxSize(),
                    ) { shown ->
                        Column(
                            Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(start = 22.dp, end = 22.dp, top = 26.dp, bottom = 18.dp),
                            verticalArrangement = Arrangement.spacedBy(18.dp),
                        ) {
                            SetupPageHeader(shown)
                            when (shown) {
                                SetupPage.WELCOME -> WelcomeContent()
                                SetupPage.PERMISSIONS -> PermissionsPanel()
                                SetupPage.PAIRING -> PairingContent(
                                    hostName = hostName,
                                    hostUrl = hostUrl,
                                    error = hostError,
                                    onHostName = { hostName = it; hostError = null },
                                    onHostUrl = { hostUrl = it; hostError = null },
                                )
                            }
                        }
                    }
                }
                SetupActions(
                    page = current,
                    canFinish = hostUrl.isBlank() || normalizeHostUrl(hostUrl) != null,
                    onSkipAll = onSkip,
                    onSkipPairing = { onFinish("", null) },
                    onNext = ::next,
                )
            }
        }
    }
}

@Composable
private fun SetupPageHeader(page: SetupPage) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            page.eyebrow,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
            letterSpacing = 1.3.sp,
        )
        Text(
            page.title,
            style = MaterialTheme.typography.headlineLarge,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            page.subtitle,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SetupStage(
    page: SetupPage,
    step: Int,
    total: Int,
    progress: Float,
    onStageColor: Color,
    accent: Color,
    onAccent: Color,
    onBack: () -> Unit,
    onSkip: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (step > 1) {
                FilledIconButton(
                    onClick = onBack,
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                        contentColor = MaterialTheme.colorScheme.onSurface,
                    ),
                ) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back") }
            } else {
                Box(
                    Modifier.size(40.dp).clip(RoundedCornerShape(13.dp))
                        .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.22f)),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Outlined.Lock, contentDescription = null, tint = onStageColor, modifier = Modifier.size(20.dp)) }
            }
            Box(
                Modifier.weight(1f).height(10.dp).clip(CircleShape).background(onStageColor.copy(alpha = 0.18f)),
            ) {
                Box(
                    Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).height(10.dp)
                        .clip(CircleShape).background(accent),
                )
            }
            Text("$step / $total", style = MaterialTheme.typography.labelLarge, color = onStageColor)
            TextButton(onClick = onSkip) { Text("Skip", color = onStageColor) }
        }
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            AnimatedContent(targetState = page, label = "setupHero") { shown ->
                Box(contentAlignment = Alignment.Center) {
                    Box(
                        Modifier.size(92.dp).clip(RoundedCornerShape(34.dp))
                            .background(accent.copy(alpha = 0.22f)),
                    )
                    Box(
                        Modifier.size(70.dp).clip(RoundedCornerShape(26.dp)).background(accent),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (shown == SetupPage.WELCOME) {
                            PocketRemoteMark(Modifier.size(46.dp), 15.dp)
                        } else {
                            Icon(shown.icon(), contentDescription = null, tint = onAccent, modifier = Modifier.size(36.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WelcomeContent() {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BrandPill(
                "LOCAL-FIRST",
                MaterialTheme.colorScheme.primaryContainer,
                MaterialTheme.colorScheme.onPrimaryContainer,
            )
            BrandPill(
                "0.5.0-alpha.1",
                MaterialTheme.colorScheme.surfaceContainerHigh,
                MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        SetupFeature(
            icon = Icons.Outlined.Devices,
            title = "Control your Linux desktop",
            description = "Live screen view with trackpad, direct touch and keyboard control on your private network.",
            tint = MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer,
        )
        SetupFeature(
            icon = Icons.Outlined.FolderOpen,
            title = "Stream your shared library",
            description = "Browse, play and upload media from the one folder you choose to share with PocketRemote.",
            tint = MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer,
        )
        SetupFeature(
            icon = Icons.Outlined.Shield,
            title = "Private by design",
            description = "PIN login, quick pairing, revocable devices and a single-controller policy are built in.",
            tint = MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer,
        )
    }
}

@Composable
private fun PairingContent(
    hostName: String,
    hostUrl: String,
    error: String?,
    onHostName: (String) -> Unit,
    onHostUrl: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        PocketCard(container = MaterialTheme.colorScheme.surfaceContainerLow) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StepBadge("1")
                    Text("Start PocketRemote on your computer", style = MaterialTheme.typography.titleSmall)
                }
                Text(
                    "./rust/target/release/pocketremote",
                    fontFamily = FontFamily.Monospace,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StepBadge("2")
                    Text("Join the same trusted Wi-Fi or private VPN", style = MaterialTheme.typography.bodyMedium)
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StepBadge("3")
                    Text("Enter the host address below and finish setup", style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        OutlinedTextField(
            value = hostName,
            onValueChange = onHostName,
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Device name") },
            placeholder = { Text("My laptop") },
            singleLine = true,
            shape = RoundedCornerShape(18.dp),
        )
        OutlinedTextField(
            value = hostUrl,
            onValueChange = onHostUrl,
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Host address (optional)") },
            placeholder = { Text("http://192.168.1.20:8765") },
            singleLine = true,
            isError = error != null,
            supportingText = {
                Text(error ?: "Use HTTPS or a trusted private VPN. Do not expose plain HTTP to the public internet.")
            },
            shape = RoundedCornerShape(18.dp),
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                Icons.Outlined.Lock,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp),
            )
            Text(
                if (hostUrl.isBlank()) "No host saved yet · you can add one later" else "Will save ${normalizeHostUrl(hostUrl) ?: hostUrl}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun StepBadge(number: String) {
    Box(
        Modifier.size(26.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer),
        contentAlignment = Alignment.Center,
    ) { Text(number, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onPrimaryContainer) }
}

@Composable
private fun SetupFeature(
    icon: ImageVector,
    title: String,
    description: String,
    tint: Pair<Color, Color>,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.Top) {
        BrandIconTile(icon = icon, container = tint.first, content = tint.second, size = 46.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun SetupActions(
    page: SetupPage,
    canFinish: Boolean,
    onSkipAll: () -> Unit,
    onSkipPairing: () -> Unit,
    onNext: () -> Unit,
) {
    Surface(color = MaterialTheme.colorScheme.surface, shadowElevation = 0.dp) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                Modifier.widthIn(max = 560.dp).fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (page == SetupPage.PAIRING) {
                    OutlinedButton(
                        onClick = onSkipPairing,
                        modifier = Modifier.weight(1f).heightIn(min = 52.dp),
                        shape = RoundedCornerShape(18.dp),
                    ) { Text("Skip for now") }
                }
                Button(
                    onClick = onNext,
                    enabled = page != SetupPage.PAIRING || canFinish,
                    modifier = Modifier.weight(1f).heightIn(min = 52.dp),
                    shape = RoundedCornerShape(18.dp),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
                ) {
                    Text(
                        when (page) {
                            SetupPage.WELCOME -> "Get started"
                            SetupPage.PERMISSIONS -> "Continue to pairing"
                            SetupPage.PAIRING -> "Finish setup"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.width(8.dp))
                    Icon(
                        if (page == SetupPage.PAIRING) Icons.Outlined.CheckCircle else Icons.AutoMirrored.Outlined.ArrowForward,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            when (page) {
                SetupPage.PERMISSIONS -> Text(
                    "You can skip any permission now and grant it later.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                SetupPage.PAIRING -> Text(
                    "You can add, remove and switch hosts from the Hosts tab.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                SetupPage.WELCOME -> TextButton(onClick = onSkipAll) { Text("Skip setup for now") }
            }
        }
    }
}
