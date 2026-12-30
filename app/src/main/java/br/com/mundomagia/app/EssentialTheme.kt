package br.com.mundomagia.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.Font

import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily

/** Same production palette; centralized for virtual contrast verification. */
internal fun essentialColorScheme() = darkColorScheme(
    primary = Color(0xFFE2C17F),
    onPrimary = Color(0xFF010E1F),
    primaryContainer = Color(0xFF59471F),
    onPrimaryContainer = Color(0xFFFFE3A3),
    secondary = Color(0xFFB9D8E8),
    onSecondary = Color(0xFF102638),
    secondaryContainer = Color(0xFF20384B),
    onSecondaryContainer = Color(0xFFE5F1F8),
    background = Color(0xFF010E1F),
    onBackground = Color(0xFFFFFFFF),
    surface = Color(0xFF0B162A),
    onSurface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFF182943),
    onSurfaceVariant = Color(0xFFE9DFCE),
    outline = Color(0xFFB89A58),
    outlineVariant = Color(0xFF786541),
)

@Composable
internal fun essentialTypography(): Typography {
    val defaults = Typography()
    val title = restorationTitleFont()
    val body = restorationBodyFont()

    return defaults.copy(
        displayLarge = defaults.displayLarge.copy(fontFamily = title),
        displayMedium = defaults.displayMedium.copy(fontFamily = title),
        displaySmall = defaults.displaySmall.copy(fontFamily = title),
        headlineLarge = defaults.headlineLarge.copy(fontFamily = title),
        headlineMedium = defaults.headlineMedium.copy(fontFamily = title),
        headlineSmall = defaults.headlineSmall.copy(fontFamily = title),
        titleLarge = defaults.titleLarge.copy(fontFamily = title),
        titleMedium = defaults.titleMedium.copy(fontFamily = title),
        titleSmall = defaults.titleSmall.copy(fontFamily = title),
        bodyLarge = defaults.bodyLarge.copy(fontFamily = body).merge(JustifiedParagraph),
        bodyMedium = defaults.bodyMedium.copy(fontFamily = body).merge(JustifiedParagraph),
        bodySmall = defaults.bodySmall.copy(fontFamily = body).merge(JustifiedParagraph),
        // Buttons merge this over the paragraph style; without its own alignment they came out justified.
        labelLarge = defaults.labelLarge.copy(fontFamily = body, textAlign = androidx.compose.ui.text.style.TextAlign.Center),
        labelMedium = defaults.labelMedium.copy(fontFamily = body),
        labelSmall = defaults.labelSmall.copy(fontFamily = body),
    )
}

@Composable
internal fun restorationBodyFont(): FontFamily {
    val context = LocalContext.current

    return remember(context) {
        runCatching {
            val path = "private_visual/fonts/sofia_pro_regular.ttf"
            context.assets.open(path).close()
            FontFamily(Font(path, context.assets))
        }.getOrElse { FontFamily.SansSerif }
    }
}
