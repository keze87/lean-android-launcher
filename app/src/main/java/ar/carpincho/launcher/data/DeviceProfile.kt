/**
 * Qué hace: Centraliza la consulta y caché en memoria del flag de dispositivo low-RAM (`ActivityManager.isLowRamDevice`).
 * Cómo se usa: Llamar DeviceProfile.isLowRamDevice(context) desde capas de app, data o UI.
 */
package ar.carpincho.launcher.data

import android.app.ActivityManager
import android.content.Context

object DeviceProfile {
    @Volatile
    private var cachedIsLowRam: Boolean? = null

    fun isLowRamDevice(context: Context): Boolean {
        cachedIsLowRam?.let { return it }
        val appContext = context.applicationContext ?: context
        val value = (appContext.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager)
            ?.isLowRamDevice == true
        cachedIsLowRam = value
        return value
    }
}
