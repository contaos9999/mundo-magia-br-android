package br.com.mundomagia.app

import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily

/** Same production palette; centralized for virtual contrast verification. */
internal fun essentialColorScheme() = darkColorScheme(
    primary = Color(0xFFF2CE87),
    onPrimary = Color(0xFF251A0C),
    primaryContainer = Color(0xFF46331D),
    onPrimaryContainer = Color(0xFFFFE4AF),
    secondary = Color(0xFFB7D4CE),
    onSecondary = Color(0xFF122824),
    secondaryContainer = Color(0xFF233B39),
    onSecondaryContainer = Color(0xFFD9F1E9),
    background = Color(0xFF0D111B),
    onBackground = Color(0xFFF6EDE0),
    surface = Color(0xFF171C29),
    onSurface = Color(0xFFF6EDE0),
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
