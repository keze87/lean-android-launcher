/**
 * Qué hace: Mapea códigos meteorológicos de wttr.in e indicador día/noche a íconos Material vectoriales.
 * Cómo se usa: Llamar a weatherIconForCode(code, isNight) desde BuiltInWeatherClockWidget y WeatherDetailSheet.
 */
package ar.carpincho.launcher.ui.weather

import ar.carpincho.launcher.ui.components.Icons
import androidx.compose.ui.graphics.vector.ImageVector

fun weatherIconForCode(code: Int, isNight: Boolean = false): ImageVector = when (code) {
    113 -> if (isNight) Icons.Rounded.NightsStay else Icons.Rounded.WbSunny
    143, 248, 260 -> Icons.Rounded.Air
    179, 182, 185, 227, 230, 323, 326, 329, 332, 335, 338, 368, 371, 374, 377 -> Icons.Rounded.AcUnit
    116, 119, 122 -> Icons.Rounded.Cloud
    200, 386, 389, 392, 395 -> Icons.Rounded.Thunderstorm
    else -> Icons.Rounded.WaterDrop
}
