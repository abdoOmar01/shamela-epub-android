package app.shamelaepub.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection

// The web app's palette (public/index.html): green ink on paper, with gold as the third colour.
// Every role is set, because Material fills in any missing one with its own purple.
private val Light = lightColorScheme(
    primary = Color(0xFF1F6F54),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD5EADF),
    onPrimaryContainer = Color(0xFF0D2A1F),
    inversePrimary = Color(0xFF8FD3B5),
    secondary = Color(0xFF56635B),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD9E6DD),
    onSecondaryContainer = Color(0xFF16211B),
    tertiary = Color(0xFF7D5E22),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFF3E3C3),
    onTertiaryContainer = Color(0xFF2C2005),
    error = Color(0xFFA53A2E),
    onError = Color.White,
    errorContainer = Color(0xFFF9DEDA),
    onErrorContainer = Color(0xFF4A120C),
    background = Color(0xFFF6F4EF),
    onBackground = Color(0xFF1F2421),
    surface = Color(0xFFF6F4EF),
    onSurface = Color(0xFF1F2421),
    surfaceVariant = Color(0xFFE4E0D6),
    onSurfaceVariant = Color(0xFF56605A),
    surfaceTint = Color(0xFF1F6F54),
    surfaceDim = Color(0xFFD9D6CE),
    surfaceBright = Color(0xFFFBFAF7),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color.White,
    surfaceContainer = Color(0xFFEFECE5),
    surfaceContainerHigh = Color(0xFFEAE6DD),
    surfaceContainerHighest = Color(0xFFE4E0D6),
    outline = Color(0xFF838A84),
    outlineVariant = Color(0xFFDCD8CF),
    inverseSurface = Color(0xFF2C322E),
    inverseOnSurface = Color(0xFFF0F2EF),
)

private val Dark = darkColorScheme(
    primary = Color(0xFF6CC7A4),
    onPrimary = Color(0xFF0D2A1F),
    primaryContainer = Color(0xFF1E4537),
    onPrimaryContainer = Color(0xFFD5EADF),
    inversePrimary = Color(0xFF1F6F54),
    secondary = Color(0xFFB4C4BA),
    onSecondary = Color(0xFF202A24),
    secondaryContainer = Color(0xFF2F3D35),
    onSecondaryContainer = Color(0xFFD9E6DD),
    tertiary = Color(0xFFDDC08A),
    onTertiary = Color(0xFF3A2B08),
    tertiaryContainer = Color(0xFF52401A),
    onTertiaryContainer = Color(0xFFF3E3C3),
    error = Color(0xFFEF8A7C),
    onError = Color(0xFF4A120C),
    errorContainer = Color(0xFF5C231B),
    onErrorContainer = Color(0xFFF9DEDA),
    background = Color(0xFF141816),
    onBackground = Color(0xFFE9ECE9),
    surface = Color(0xFF141816),
    onSurface = Color(0xFFE9ECE9),
    surfaceVariant = Color(0xFF323A35),
    onSurfaceVariant = Color(0xFFA9B4AD),
    surfaceTint = Color(0xFF6CC7A4),
    surfaceDim = Color(0xFF141816),
    surfaceBright = Color(0xFF353D38),
    surfaceContainerLowest = Color(0xFF101311),
    surfaceContainerLow = Color(0xFF1D2320),
    surfaceContainer = Color(0xFF1D2320),
    surfaceContainerHigh = Color(0xFF272E2A),
    surfaceContainerHighest = Color(0xFF323A35),
    outline = Color(0xFF7C8880),
    outlineVariant = Color(0xFF313A35),
    inverseSurface = Color(0xFFE9ECE9),
    inverseOnSurface = Color(0xFF2C322E),
)

@Composable
fun ShamelaTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (dark) Dark else Light) {
        // The app is Arabic-only: lay it out right-to-left whatever the device language.
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl, content = content)
    }
}
