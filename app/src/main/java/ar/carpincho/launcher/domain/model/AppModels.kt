/**
 * Qué hace: Define los modelos de aplicaciones instaladas y formas uniformes de íconos adaptables.
 * Cómo se usa: AppRepository devuelve listas de InstalledApp; AdaptiveIconCache usa IconShape para aplicar la máscara uniforme.
 */
package ar.carpincho.launcher.domain.model

import androidx.compose.runtime.Immutable

/**
 * Representa una app lanzable sin retener Drawable en el estado UI para evitar fugas de memoria.
 */
@Immutable
data class InstalledApp(
    val componentKey: String,
    val packageName: String,
    val className: String,
    val label: String,
    val normalizedLabel: String,
    val lastUpdateTime: Long = 0L
)

enum class IconShape(val label: String) {
    CIRCLE("Circular"),
    SQUIRCLE("Squircle"),
    ROUNDED_SQUARE("Cuadrada redondeada"),
    TEARDROP("Gota"),
    HEXAGON("Hexágono"),
    PILL("Cápsula"),
    COOKIE("Galleta"),
    DIAMOND("Diamante"),
    PENTAGON("Pentágono"),
    OCTAGON("Octágono"),
    HEART("Corazón"),
    CLOVER("Trébol"),
    ARCH("Arco"),
    CLOUDY("Nube"),
    CYLINDER("Cilindro"),
    FOUR_SIDED_COOKIE("Galleta 4 lados"),
    LEAF("Hoja"),
    MEOW("Gato"),
    PEBBLE("Guijarro"),
    ROUNDED_HEXAGON("Hexágono suave"),
    SQUARE("Cuadrada"),
    STRETCHED("Estirada"),
    TAPERED_RECT("Octógono biselado"),
    VESSEL("Vasija"),
    CARPINCHO("Carpincho")
}

@Immutable
data class AppShortcutItem(
    val id: String,
    val packageName: String,
    val shortLabel: String,
    val longLabel: String
) {
    val displayLabel: String
        get() = shortLabel.trim().ifEmpty { longLabel.trim() }.ifEmpty { id }
}
