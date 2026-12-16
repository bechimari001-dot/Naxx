package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.example.data.MaxThemeStyle

private val EliteDarkColorScheme = darkColorScheme(
    primary = WarmCoralSoft,
    onPrimary = Color.White,
    secondary = WarmAmberGlow,
    tertiary = Color(0xFF00F0FF),
    background = DarkBgTop,
    surface = DarkSurfaceGlass,
    onBackground = DarkTextPrimary,
    onSurface = DarkTextPrimary,
    onSurfaceVariant = DarkTextSecondary
)

private val EliteWarmColorScheme = lightColorScheme(
    primary = WarmCoralPrimary,
    onPrimary = Color.White,
    secondary = WarmPlumAccent,
    tertiary = WarmAmberGlow,
    background = WarmBgTop,
    surface = WarmSurfaceGlass,
    onBackground = WarmTextPrimary,
    onSurface = WarmTextPrimary,
    onSurfaceVariant = WarmTextSecondary
)

private val CyberNeonColorScheme = darkColorScheme(
    primary = NeonPrimary,
    onPrimary = Color(0xFF040714),
    secondary = NeonSecondary,
    tertiary = Color(0xFF10B981),
    background = NeonBgTop,
    surface = NeonSurfaceGlass,
    onBackground = Color(0xFFF0FDFF),
    onSurface = Color(0xFFF0FDFF),
    onSurfaceVariant = Color(0xFF94A3B8)
)

private val CosmicPurpleColorScheme = darkColorScheme(
    primary = PurplePrimary,
    onPrimary = Color.White,
    secondary = PurpleSecondary,
    tertiary = Color(0xFF38BDF8),
    background = PurpleBgTop,
    surface = PurpleSurfaceGlass,
    onBackground = Color(0xFFFAF5FF),
    onSurface = Color(0xFFFAF5FF),
    onSurfaceVariant = Color(0xFFC4B5FD)
)

@Composable
fun MyApplicationTheme(
    themeStyle: MaxThemeStyle = MaxThemeStyle.LIGHT,
    content: @Composable () -> Unit
) {
    val colorScheme = when (themeStyle) {
        MaxThemeStyle.LIGHT -> EliteWarmColorScheme
        MaxThemeStyle.DARK -> EliteDarkColorScheme
        MaxThemeStyle.NEON -> CyberNeonColorScheme
        MaxThemeStyle.PURPLE -> CosmicPurpleColorScheme
    }
    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}
