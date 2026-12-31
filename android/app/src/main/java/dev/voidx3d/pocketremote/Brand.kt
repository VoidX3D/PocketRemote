package dev.voidx3d.pocketremote

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat

/** A selectable accent palette shared by the light and dark schemes. */
data class PaletteSpec(
    val id: String,
    val label: String,
    val tagline: String,
    val primary: Color,
    val secondary: Color,
    val tertiary: Color,
)

val PocketPalettes = listOf(
    PaletteSpec(
        id = "aurora",
        label = "Aurora",
        tagline = "Lavender, mint and warm peach",
        primary = Color(0xFFC7C0FF),
        secondary = Color(0xFF8CF5D1),
        tertiary = Color(0xFFFFD8A8),
    ),
    PaletteSpec(
        id = "blossom",
        label = "Blossom",
        tagline = "Soft rose, orchid and sand",
        primary = Color(0xFFFFB1C8),
        secondary = Color(0xFFD6BCFF),
        tertiary = Color(0xFFFFD8A8),
    ),
    PaletteSpec(
        id = "ocean",
        label = "Ocean",
        tagline = "Sea glass, sky and periwinkle",
        primary = Color(0xFF8ECDFF),
        secondary = Color(0xFF7CE0D3),
        tertiary = Color(0xFFB4C5FF),
    ),
    PaletteSpec(
        id = "amber",
        label = "Amber",
        tagline = "Golden hour and apricot",
        primary = Color(0xFFFFD08A),
        secondary = Color(0xFFFFB59A),
        tertiary = Color(0xFFB6E4D8),
    ),
    PaletteSpec(
        id = "forest",
        label = "Forest",
        tagline = "Fern, mint and sunlit lime",
        primary = Color(0xFFA9E5A0),
        secondary = Color(0xFF8CF5D1),
        tertiary = Color(0xFFE6E38A),
    ),
    PaletteSpec(
        id = "berry",
        label = "Berry",
        tagline = "Orchid, blush and cool blue",
        primary = Color(0xFFE8B8FF),
        secondary = Color(0xFFFFB1C8),
        tertiary = Color(0xFFA7D8FF),
    ),
)

fun paletteById(id: String): PaletteSpec = PocketPalettes.firstOrNull { it.id == id } ?: PocketPalettes.first()

private fun blend(foreground: Color, background: Color, alpha: Float): Color {
    val a = alpha.coerceIn(0f, 1f)
    return Color(
        red = foreground.red * a + background.red * (1f - a),
        green = foreground.green * a + background.green * (1f - a),
        blue = foreground.blue * a + background.blue * (1f - a),
        alpha = 1f,
    )
}

private fun contentColor(background: Color): Color =
    if (background.luminance() > 0.52f) Color(0xFF17131F) else Color(0xFFFFFFFF)

private fun buildScheme(
    palette: PaletteSpec,
    dark: Boolean,
    pureBlack: Boolean,
    dynamic: Boolean,
    context: android.content.Context,
): ColorScheme {
    if (dynamic && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val base = if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        if (!(dark && pureBlack)) return base
        return base.copy(
            background = Color.Black,
            surface = Color.Black,
            surfaceContainerLowest = Color.Black,
            surfaceContainerLow = Color(0xFF080808),
            surfaceContainer = Color(0xFF101010),
            surfaceContainerHigh = Color(0xFF181818),
            surfaceContainerHighest = Color(0xFF202020),
        )
    }

    val background = when {
        dark && pureBlack -> Color.Black
        dark -> Color(0xFF0F1015)
        else -> Color(0xFFF8F6FB)
    }
    val surface = when {
        dark && pureBlack -> Color.Black
        dark -> Color(0xFF17181F)
        else -> Color(0xFFFFFFFF)
    }
    val containerLowest = when {
        dark && pureBlack -> Color.Black
        dark -> Color(0xFF0B0C11)
        else -> Color(0xFFFFFFFF)
    }
    val containerLow = when {
        dark && pureBlack -> Color(0xFF080808)
        dark -> Color(0xFF121319)
        else -> Color(0xFFF3F0F9)
    }
    val container = when {
        dark && pureBlack -> Color(0xFF101010)
        dark -> Color(0xFF1B1C24)
        else -> Color(0xFFECE8F5)
    }
    val containerHigh = when {
        dark && pureBlack -> Color(0xFF181818)
        dark -> Color(0xFF23242D)
        else -> Color(0xFFE4DFEF)
    }
    val containerHighest = when {
        dark && pureBlack -> Color(0xFF202020)
        dark -> Color(0xFF2B2C36)
        else -> Color(0xFFDCD6E9)
    }
    val onSurface = if (dark) Color(0xFFF0EFF7) else Color(0xFF1B1924)
    val onSurfaceVariant = if (dark) Color(0xFFB8B7C5) else Color(0xFF5C5869)
    val outline = if (dark) Color(0xFF5A5B6B) else Color(0xFF8C879A)
    val outlineVariant = if (dark) Color(0xFF333440) else Color(0xFFD4CEE0)

    fun seedRole(seed: Color): Triple<Color, Color, Pair<Color, Color>> {
        val role = if (dark) seed else blend(seed, Color.Black, 0.36f)
        val onRole = contentColor(role)
        val container = if (dark) blend(seed, background, 0.24f) else blend(seed, Color.White, 0.26f)
        val onContainer = if (dark) blend(seed, Color.White, 0.32f) else blend(seed, Color.Black, 0.62f)
        return Triple(role, onRole, container to onContainer)
    }

    val (primary, onPrimary, primaryPair) = seedRole(palette.primary)
    val (secondary, onSecondary, secondaryPair) = seedRole(palette.secondary)
    val (tertiary, onTertiary, tertiaryPair) = seedRole(palette.tertiary)
    val error = if (dark) Color(0xFFFFB4AB) else Color(0xFF9C2A2A)
    val onError = contentColor(error)
    val errorContainer = if (dark) blend(Color(0xFFFF5449), background, 0.28f) else blend(Color(0xFFFFDAD6), Color.White, 0.2f)

    val base = if (dark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = primary,
        onPrimary = onPrimary,
        primaryContainer = primaryPair.first,
        onPrimaryContainer = primaryPair.second,
        secondary = secondary,
        onSecondary = onSecondary,
        secondaryContainer = secondaryPair.first,
        onSecondaryContainer = secondaryPair.second,
        tertiary = tertiary,
        onTertiary = onTertiary,
        tertiaryContainer = tertiaryPair.first,
        onTertiaryContainer = tertiaryPair.second,
        background = background,
        onBackground = onSurface,
        surface = surface,
        onSurface = onSurface,
        surfaceVariant = containerHighest,
        onSurfaceVariant = onSurfaceVariant,
        surfaceContainerLowest = containerLowest,
        surfaceContainerLow = containerLow,
        surfaceContainer = container,
        surfaceContainerHigh = containerHigh,
        surfaceContainerHighest = containerHighest,
        outline = outline,
        outlineVariant = outlineVariant,
        error = error,
        onError = onError,
        errorContainer = errorContainer,
        onErrorContainer = if (dark) Color(0xFFFFDAD6) else Color(0xFF410002),
    )
}

fun resolveDarkMode(mode: String, systemDark: Boolean): Boolean = when (mode) {
    AppearanceSettings.MODE_DARK -> true
    AppearanceSettings.MODE_LIGHT -> false
    else -> systemDark
}

private val BaseTypography = Typography()
internal val PocketRemoteTypography = Typography(
    displaySmall = BaseTypography.displaySmall.copy(fontWeight = FontWeight.Bold, letterSpacing = (-1.2).sp),
    headlineLarge = BaseTypography.headlineLarge.copy(fontWeight = FontWeight.Bold, letterSpacing = (-1.0).sp),
    headlineMedium = BaseTypography.headlineMedium.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.6).sp),
    headlineSmall = BaseTypography.headlineSmall.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.3).sp),
    titleLarge = BaseTypography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
    titleMedium = BaseTypography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
    titleSmall = BaseTypography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
    labelSmall = BaseTypography.labelSmall.copy(letterSpacing = 1.1.sp, fontWeight = FontWeight.SemiBold),
)

internal val PocketRemoteShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(26.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

@Composable
internal fun PocketRemoteTheme(appearance: AppearanceSettings, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val systemDark = isSystemInDarkTheme()
    val dark = resolveDarkMode(appearance.mode, systemDark)
    val scheme = buildScheme(
        palette = paletteById(appearance.palette),
        dark = dark,
        pureBlack = appearance.pureBlack,
        dynamic = appearance.dynamicColor,
        context = context,
    )
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            (view.context as? Activity)?.window?.let { window ->
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !dark
                controller.isAppearanceLightNavigationBars = !dark
            }
        }
    }
    MaterialTheme(
        colorScheme = scheme,
        typography = PocketRemoteTypography,
        shapes = PocketRemoteShapes,
        content = content,
    )
}

/**
 * The PocketRemote mark: a rounded midnight-teal tile with three mint signal bars,
 * matching web/icon.svg and the adaptive launcher icon.
 */
@Composable
internal fun PocketRemoteMark(modifier: Modifier = Modifier, corner: Dp = 16.dp) {
    Canvas(modifier) {
        val unit = size.minDimension / 64f
        drawRoundRect(
            brush = Brush.linearGradient(
                colors = listOf(Color(0xFF24564D), Color(0xFF101B2A)),
                start = Offset.Zero,
                end = Offset(size.width, size.height),
            ),
            cornerRadius = CornerRadius(corner.toPx()),
        )
        val mint = Color(0xFF8CF5D1)
        val bars = listOf(
            Triple(17f, 26f, 14f),
            Triple(29.5f, 15f, 34f),
            Triple(42f, 21f, 22f),
        )
        bars.forEach { (x, y, height) ->
            drawRoundRect(
                color = mint,
                topLeft = Offset(x * unit, y * unit),
                size = Size(5f * unit, height * unit),
                cornerRadius = CornerRadius(2.5f * unit),
            )
        }
    }
}
