/**
 * Qué hace: Mapea ScreenOrientationMode del dominio a las constantes de ActivityInfo de Android.
 * Cómo se usa: Llamar appearance.orientationMode.toActivityInfoOrientation() desde Activities de UI.
 */
package ar.carpincho.launcher.ui

import android.content.pm.ActivityInfo
import ar.carpincho.launcher.domain.model.ScreenOrientationMode

fun ScreenOrientationMode.toActivityInfoOrientation(): Int = when (this) {
    ScreenOrientationMode.SYSTEM -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    ScreenOrientationMode.PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
    ScreenOrientationMode.LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
}

/**
 * Evita bloquear la orientación en pantallas grandes (tablets/foldables abiertos) o monitores externos.
 */
fun resolveEffectiveOrientation(
    mode: ScreenOrientationMode,
    widthDp: Int,
    heightDp: Int,
    isExternalDisplay: Boolean
): Int {
    if (isExternalDisplay || minOf(widthDp, heightDp) >= 600) {
        return ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    }
    return mode.toActivityInfoOrientation()
}
