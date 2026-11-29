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

// Same palette as the web app (public/index.html).
private val Light = lightColorScheme(
    primary = Color(0xFF1F6F54),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD5EADF),
    onPrimaryContainer = Color(0xFF0D2A1F),
    secondaryContainer = Color(0xFFE6E2D8),
    background = Color(0xFFF6F4EF),
    onBackground = Color(0xFF1F2421),
    surface = Color(0xFFF6F4EF),
    onSurface = Color(0xFF1F2421),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFFFFFFF),
    surfaceContainer = Color(0xFFEFECE5),
    onSurfaceVariant = Color(0xFF667069),
    outline = Color(0xFFDCD8CF),
    outlineVariant = Color(0xFFDCD8CF),
    error = Color(0xFFA53A2E),
)

private val Dark = darkColorScheme(
    primary = Color(0xFF4FB38E),
    onPrimary = Color(0xFF0D1512),
    primaryContainer = Color(0xFF1E4537),
    onPrimaryContainer = Color(0xFFD5EADF),
    secondaryContainer = Color(0xFF2A322E),
    background = Color(0xFF141816),
    onBackground = Color(0xFFE9ECE9),
    surface = Color(0xFF141816),
    onSurface = Color(0xFFE9ECE9),
    surfaceContainerLowest = Color(0xFF101311),
    surfaceContainerLow = Color(0xFF1D2320),
    surfaceContainer = Color(0xFF1D2320),
    onSurfaceVariant = Color(0xFF9AA59E),
    outline = Color(0xFF313A35),
    outlineVariant = Color(0xFF313A35),
    error = Color(0xFFEF8A7C),
)

@Composable
fun ShamelaTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Dark else Light) {
        // The app is Arabic-only: lay it out right-to-left whatever the device language.
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl, content = content)
    }
}
