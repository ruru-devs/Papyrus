package com.papyrus.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.papyrus.app.model.ThemePreset

data class PapyrusReaderPalette(
    val background: Color,
    val surface: Color,
    val text: Color,
    val subtleText: Color,
    val accent: Color
)

fun readerPaletteFor(
    preset: ThemePreset,
    customBgHex: Long = 0xFFFBF9F5,
    customTextHex: Long = 0xFF1F2328
): PapyrusReaderPalette = when (preset) {
    ThemePreset.PAPER_WHITE -> PapyrusReaderPalette(
        background = Color(0xFFFBF9F5),
        surface = Color(0xFFF3EFE6),
        text = Color(0xFF1F2328),
        subtleText = Color(0xFF6B7280),
        accent = Color(0xFFC26D27)
    )
    ThemePreset.SEPIA -> PapyrusReaderPalette(
        background = Color(0xFFF4ECD8),
        surface = Color(0xFFEAE0C8),
        text = Color(0xFF3D2F20),
        subtleText = Color(0xFF7A6652),
        accent = Color(0xFFA65B2A)
    )
    ThemePreset.AMOLED -> PapyrusReaderPalette(
        background = Color(0xFF000000),
        surface = Color(0xFF121214),
        text = Color(0xFFE5E7EB),
        subtleText = Color(0xFF9CA3AF),
        accent = Color(0xFFF59E0B)
    )
    ThemePreset.CUSTOM -> PapyrusReaderPalette(
        background = Color(customBgHex or 0xFF000000),
        surface = Color(customBgHex or 0xFF000000),
        text = Color(customTextHex or 0xFF000000),
        subtleText = Color(0xFF8A8A8E),
        accent = Color(0xFFC26D27)
    )
}

private val LightColors = lightColorScheme(
    primary = Color(0xFF8C4A19),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFF5DFCE),
    onPrimaryContainer = Color(0xFF331804),
    secondary = Color(0xFF5D534A),
    background = Color(0xFFFBF9F5),
    onBackground = Color(0xFF1F2328),
    surface = Color(0xFFF5F1E9),
    onSurface = Color(0xFF1F2328),
    surfaceVariant = Color(0xFFEBE4D8),
    onSurfaceVariant = Color(0xFF575049)
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFE8A468),
    onPrimary = Color(0xFF2B1302),
    primaryContainer = Color(0xFF4A2810),
    onPrimaryContainer = Color(0xFFFDE8D7),
    secondary = Color(0xFFCBC3BA),
    onSecondary = Color(0xFF1F1B17),
    secondaryContainer = Color(0xFF332D28),
    onSecondaryContainer = Color(0xFFEDE6DF),
    background = Color(0xFF121212),
    onBackground = Color(0xFFF3F4F6),
    surface = Color(0xFF1E1E22),
    onSurface = Color(0xFFF3F4F6),
    surfaceVariant = Color(0xFF2A2A30),
    onSurfaceVariant = Color(0xFFD1D5DB)
)

@Composable
fun PapyrusTheme(
    darkTheme: Boolean = false,
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        content = content
    )
}
