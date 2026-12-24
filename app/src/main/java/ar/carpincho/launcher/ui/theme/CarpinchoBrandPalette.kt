/**
 * Qué hace: Define la paleta de marca oficial de Carpincho Launcher y sus esquemas Material 3 claro/oscuro.
 * Cómo se usa: Consumir los tokens de CarpinchoBrandPalette desde CarpinchoTheme, capas de fondo y componentes de marca.
 */
package ar.carpincho.launcher.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

object CarpinchoBrandPalette {
    val DeepEspresso = Color(0xFF30251F)
    val RoastedCocoa = Color(0xFF3B2D25)
    val WarmBrown = Color(0xFF72513C)
    val Caramel = Color(0xFFC48B54)
    val SoftAmber = Color(0xFFE6B66D)
    val WarmIvory = Color(0xFFF3EDE3)
    val MutedSage = Color(0xFF89947B)

    val DarkCanvas = Color(0xFF17120F)
    val DarkSurface = Color(0xFF201915)
    val DarkSurfaceContainerHigh = Color(0xFF2B221D)
    val DarkSurfaceContainerHighest = Color(0xFF362B24)
    val DarkPrimaryText = Color(0xFF7A4E24)

    val LightCanvas = Color(0xFFFAF6F0)
    val LightSurfaceVariant = Color(0xFFEAE1D3)
    val LightSurfaceContainerHigh = Color(0xFFF1E9DC)
    val LightSurfaceContainerHighest = Color(0xFFE7DDD0)

    val MonochromeInk = Color(0xFF1F1814)

    fun darkColorScheme(): ColorScheme = darkColorScheme(
        primary = SoftAmber,
        onPrimary = DeepEspresso,
        primaryContainer = Color(0xFF563A22),
        onPrimaryContainer = Color(0xFFFFE5BF),
        secondary = Color(0xFFD5BFA8),
        onSecondary = Color(0xFF37291C),
        secondaryContainer = Color(0xFF4D3B2C),
        onSecondaryContainer = WarmIvory,
        tertiary = Color(0xFFA9B69A),
        onTertiary = Color(0xFF222A1B),
        tertiaryContainer = Color(0xFF394430),
        onTertiaryContainer = Color(0xFFD6E3C6),
        background = DarkCanvas,
        onBackground = WarmIvory,
        surface = DarkSurface,
        onSurface = WarmIvory,
        surfaceVariant = DarkSurfaceContainerHigh,
        onSurfaceVariant = Color(0xFFCEC2B5),
        surfaceContainerHigh = DarkSurfaceContainerHigh,
        surfaceContainerHighest = DarkSurfaceContainerHighest,
        outline = Color(0xFF96897C),
        outlineVariant = Color(0xFF4C3F36)
    )

    fun lightColorScheme(): ColorScheme = lightColorScheme(
        primary = DarkPrimaryText,
        onPrimary = Color.White,
        primaryContainer = Color(0xFFF5DEC0),
        onPrimaryContainer = Color(0xFF2C1807),
        secondary = WarmBrown,
        onSecondary = Color.White,
        secondaryContainer = Color(0xFFEDE0D2),
        onSecondaryContainer = Color(0xFF2A1D14),
        tertiary = Color(0xFF57634A),
        onTertiary = Color.White,
        tertiaryContainer = Color(0xFFD9E3CC),
        onTertiaryContainer = Color(0xFF172010),
        background = LightCanvas,
        onBackground = Color(0xFF231B16),
        surface = LightCanvas,
        onSurface = Color(0xFF231B16),
        surfaceVariant = LightSurfaceVariant,
        onSurfaceVariant = Color(0xFF51463C),
        surfaceContainerHigh = LightSurfaceContainerHigh,
        surfaceContainerHighest = LightSurfaceContainerHighest,
        outline = Color(0xFF837569),
        outlineVariant = Color(0xFFD5C8B9)
    )
}
