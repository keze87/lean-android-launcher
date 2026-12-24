/**
 * Qué hace: Resuelve coordenadas aproximadas de Android (solo ACCESS_COARSE_LOCATION) y construye la query efectiva para wttr.in.
 * Cómo se usa: Llamar DeviceLocationProvider.getApproxCoordinates(context) desde WeatherSyncCoordinator y usar resolveWeatherQuery().
 */
package ar.carpincho.launcher.data.weather

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import androidx.core.content.ContextCompat
import ar.carpincho.launcher.domain.model.WeatherWidgetConfig
import java.util.Locale

data class ApproxCoordinates(
    val lat: Double,
    val lon: Double
) {
    /**
     * Redondea a 2 decimales (~1.1 km) para proteger privacidad y mejorar reutilización de caché.
     */
    fun toWttrQuery(): String = String.format(Locale.US, "%.2f,%.2f", lat, lon)
}

fun resolveWeatherQuery(
    config: WeatherWidgetConfig,
    coords: ApproxCoordinates?
): String = if (config.useDeviceLocation && coords != null) {
    coords.toWttrQuery()
} else {
    config.city.trim()
}

fun resolveEffectiveCityKey(
    config: WeatherWidgetConfig,
    coords: ApproxCoordinates?
): String = resolveWeatherQuery(config, coords).lowercase(Locale.ROOT)

object DeviceLocationProvider {

    fun hasCoarseLocationPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    fun getApproxCoordinates(context: Context): ApproxCoordinates? {
        if (!hasCoarseLocationPermission(context)) return null
        val manager = context.applicationContext
            .getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            ?: return null
        val providers = buildList {
            add(LocationManager.NETWORK_PROVIDER)
            add(LocationManager.PASSIVE_PROVIDER)
            add(LocationManager.FUSED_PROVIDER)
        }
        val best: Location = providers.mapNotNull { provider ->
            runCatching { manager.getLastKnownLocation(provider) }.getOrNull()
        }.maxByOrNull { it.time } ?: return null
        return ApproxCoordinates(lat = best.latitude, lon = best.longitude)
    }
}
