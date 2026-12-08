package com.papyrus.desktop

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val DarkColors = darkColorScheme(
    primary = Color(0xFFE09F5A),
    onPrimary = Color(0xFF1F160D),
    primaryContainer = Color(0xFF3A2615),
    onPrimaryContainer = Color(0xFFFFE1C2),
    secondary = Color(0xFFB5A08C),
    secondaryContainer = Color(0xFF2B241D),
    onSecondaryContainer = Color(0xFFF0E6DC),
    background = Color(0xFF000000),
    onBackground = Color(0xFFE5E7EB),
    surface = Color(0xFF121212),
    onSurface = Color(0xFFE5E7EB),
    surfaceVariant = Color(0xFF1E1E1E),
    onSurfaceVariant = Color(0xFFB8B2AA)
)

private val LightColors = lightColorScheme(
    primary = Color(0xFF8C4A19),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFF6DFC8),
    onPrimaryContainer = Color(0xFF331904),
    background = Color(0xFFFBF9F5),
    onBackground = Color(0xFF1E2328),
    surface = Color(0xFFFBF9F5),
    onSurface = Color(0xFF1E2328),
    surfaceVariant = Color(0xFFEFEAE2),
    onSurfaceVariant = Color(0xFF534C45)
)

@Composable
fun PapyrusDesktopTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        content = content
    )
}
