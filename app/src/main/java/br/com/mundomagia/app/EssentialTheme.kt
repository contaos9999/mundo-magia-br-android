package br.com.mundomagia.app

import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily

/** Same production palette; centralized for virtual contrast verification. */
internal fun essentialColorScheme() = darkColorScheme(
    primary = Color(0xFF4A72FA),
    onPrimary = Color(0xFF010E1F),
    primaryContainer = Color(0xFF192858),
    onPrimaryContainer = Color(0xFFFFFFFF),
    secondary = Color(0xFFB7D4CE),
    onSecondary = Color(0xFF122824),
    secondaryContainer = Color(0xFF233B39),
    onSecondaryContainer = Color(0xFFD9F1E9),
    background = Color(0xFF010E1F),
    onBackground = Color(0xFFFFFFFF),
    surface = Color(0xFF17021F),
    onSurface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFF2B3243),
    onSurfaceVariant = Color(0xFFE3D9DE),
    outline = Color(0xFFACA3B0),
    outlineVariant = Color(0xFF4B4657),
)

internal fun essentialTypography(): Typography {
    val defaults = Typography()
    return defaults.copy(
        headlineLarge = defaults.headlineLarge.copy(fontFamily = FontFamily.Serif),
        titleLarge = defaults.titleLarge.copy(fontFamily = FontFamily.Serif),
    )
}
