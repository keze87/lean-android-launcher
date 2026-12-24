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
