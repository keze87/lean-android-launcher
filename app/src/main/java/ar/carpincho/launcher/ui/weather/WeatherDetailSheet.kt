/**
 * Qué hace: Hoja modal unificada y continua de clima con gráficas scrolleables de Temperatura y Precipitaciones
 * en la misma vista (desde la hora actual hacia los próximos días) y resumen diario integrado.
 * Cómo se usa: Abrir al tocar BuiltInWeatherClockWidget pasando WeatherState y WeatherWidgetConfig.
 */
package ar.carpincho.launcher.ui.weather

import androidx.compose.ui.res.stringResource
import ar.carpincho.launcher.R

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import ar.carpincho.launcher.ui.components.Icons
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ar.carpincho.launcher.data.weather.WeatherCache
import ar.carpincho.launcher.data.weather.WttrApi
import ar.carpincho.launcher.domain.model.AppearanceConfig
import ar.carpincho.launcher.domain.model.DayForecast
import ar.carpincho.launcher.domain.model.HourlyTimelineEntry
import ar.carpincho.launcher.domain.model.WeatherState
import ar.carpincho.launcher.domain.model.WeatherWidgetConfig
import ar.carpincho.launcher.domain.model.buildUpcomingHourlyTimeline
import ar.carpincho.launcher.domain.model.isNightNow
import ar.carpincho.launcher.domain.model.parseSunTimeMinutes
import ar.carpincho.launcher.ui.components.LauncherGlassDialogOverlay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

private enum class WeatherDetailTab(val labelResId: Int) {
    TEMP_RAIN(R.string.weather_tab_temp_rain),
    WIND_UV(R.string.weather_tab_wind_uv)
}

private val TempLineColor = Color(0xFFF5B841)
private val PrecipBarColorDark = Color(0xFF5B8DEF)
private val PrecipBarColorLight = Color(0xFF2D68DB)
private val PrecipLabelColorDark = Color(0xFF8AB4F8)
private val PrecipLabelColorLight = Color(0xFF1E56C5)
private val WindLineColor = Color(0xFF4DB6AC)
private val UvBarColorDark = Color(0xFFFF8A65)
private val UvBarColorLight = Color(0xFFD84315)
private val TimelineSlotWidth = 56.dp

/**
 * Devuelve un azul legible para porcentajes de lluvia según si el fondo de la tarjeta es oscuro o claro.
 */
internal fun resolveWeatherPrecipLabelColor(isDarkSurface: Boolean): Color =
    if (isDarkSurface) PrecipLabelColorDark else PrecipLabelColorLight

/**
 * Devuelve un color contrastado para etiquetas del índice UV según el brillo de la superficie.
 */
internal fun resolveWeatherUvLabelColor(isDarkSurface: Boolean): Color =
    if (isDarkSurface) UvBarColorDark else UvBarColorLight

/**
 * Formatea una hora entera (0..23) para el eje horario del gráfico en modo 24h o 12h compacto.
 */
internal fun formatHourlyChartLabel(hour24: Int, use24HourFormat: Boolean): String {
    val safeHour = hour24.coerceIn(0, 23)
    if (use24HourFormat) {
        return "%02dh".format(safeHour)
    }
    return when {
        safeHour == 0 -> "12 a.m."
        safeHour < 12 -> "$safeHour a.m."
        safeHour == 12 -> "12 p.m."
        else -> "${safeHour - 12} p.m."
    }
}

/**
 * Formatea la etiqueta corta del día en la tira resumen ("Hoy", "mié", "jue") desde la fecha ISO yyyy-MM-dd.
 */
internal fun formatShortDayLabel(
    fallbackLabel: String,
    isoDate: String,
    isFirst: Boolean
): String {
    if (isFirst) return "Hoy"
    val localeAr = Locale.forLanguageTag("es-AR")
    val parsed = runCatching {
        SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { isLenient = false }.parse(isoDate.trim())
    }.getOrNull() ?: return fallbackLabel
    return SimpleDateFormat("EEE", localeAr).format(parsed)
        .trimEnd('.')
        .lowercase(localeAr)
        .replaceFirstChar { it.uppercase(localeAr) }
}

internal fun formatHourlyBottomMetricLabel(
    isTempRain: Boolean,
    chanceOfRainPercent: Int,
    uvIndex: Int?
): String = if (isTempRain) "$chanceOfRainPercent%" else (uvIndex?.toString() ?: "--")

private fun formatCompactDegree(raw: String): String {
    val clean = raw.trim()
    if (clean.isEmpty() || clean == "--") return "--"
    val numeric = clean.substringBefore("°").trim()
    return if (numeric.isNotEmpty()) "$numeric°" else clean
}

internal fun formatSunTime(raw: String, use24HourFormat: Boolean): String {
    val totalMinutes = parseSunTimeMinutes(raw) ?: return raw
    val hour24 = (totalMinutes / 60).mod(24)
    val minute = totalMinutes.mod(60)
    return if (use24HourFormat) {
        String.format(Locale.US, "%02d:%02d", hour24, minute)
    } else {
        val amPm = if (hour24 < 12) "AM" else "PM"
        val hour12 = when (val h = hour24 % 12) {
            0 -> 12
            else -> h
        }
        String.format(Locale.US, "%d:%02d %s", hour12, minute, amPm)
    }
}

/**
 * Formatea cuán vieja es la información meteorológica para que el usuario sepa si los datos están al día.
 */
internal fun formatWeatherDataAge(lastUpdatedMs: Long, nowMs: Long): String {
    if (lastUpdatedMs <= 0L) return "Sin datos recientes"
    val elapsedMs = (nowMs - lastUpdatedMs).coerceAtLeast(0L)
    val minutes = elapsedMs / 60_000L
    val hours = elapsedMs / 3_600_000L
    val days = elapsedMs / 86_400_000L
    return when {
        minutes < 1L -> "Actualizado hace instantes"
        hours < 1L -> "Actualizado hace $minutes min"
        days < 1L -> "Actualizado hace $hours h"
        else -> "Actualizado hace $days d"
    }
}

/**
 * Resuelve el índice de slot al que debe scrollear al tocar un día en la tira inferior.
 * Para Hoy (dayIndex == 0), si no quedara ningún slot del día 0, vuelve siempre al inicio (0).
 */
internal fun resolveTargetScrollSlotForDay(
    timeline: List<HourlyTimelineEntry>,
    dayIndex: Int
): Int? {
    if (timeline.isEmpty()) return null
    val found = timeline.indexOfFirst { it.dayIndex == dayIndex }
    return when {
        found >= 0 -> found
        dayIndex == 0 -> 0
        else -> null
    }
}

/**
 * Determina si una hora puntual del pronóstico corresponde a horario nocturno según amanecer/atardecer.
 */
internal fun isForecastHourNight(
    hour24: Int,
    sunrise: String,
    sunset: String
): Boolean {
    val safeHourMinutes = hour24.coerceIn(0, 23) * 60
    val sunriseMin = parseSunTimeMinutes(sunrise)
    val sunsetMin = parseSunTimeMinutes(sunset)
    return if (sunriseMin != null && sunsetMin != null && sunriseMin < sunsetMin) {
        safeHourMinutes < sunriseMin || safeHourMinutes >= sunsetMin
    } else {
        hour24 < 6 || hour24 >= 20
    }
}

/**
 * Determina el día activo según la posición actual del scroll horizontal (contemplando el tope derecho en pantallas anchas).
 */
internal fun resolveActiveDayFromScroll(
    scrollValuePx: Int,
    maxScrollValuePx: Int,
    viewportWidthPx: Float,
    slotWidthPx: Float,
    timeline: List<HourlyTimelineEntry>,
    fallbackDayIndex: Int
): Int {
    if (timeline.isEmpty() || slotWidthPx <= 0f || maxScrollValuePx <= 0) {
        return fallbackDayIndex
    }
    if (scrollValuePx <= 2) {
        return timeline.first().dayIndex
    }
    if (scrollValuePx >= maxScrollValuePx - 2) {
        return timeline.last().dayIndex
    }
    val probeX = scrollValuePx + viewportWidthPx * 0.40f
    val approxIndex = (probeX / slotWidthPx).toInt().coerceIn(0, timeline.lastIndex)
    return timeline[approxIndex].dayIndex
}

@Composable
fun WeatherDetailSheet(
    weather: WeatherState,
    config: WeatherWidgetConfig = WeatherWidgetConfig(),
    onRefresh: () -> Unit,
    onOpenSettings: () -> Unit = {},
    onDismiss: () -> Unit,
    appearance: AppearanceConfig = AppearanceConfig()
) {
    val nowMs = remember(weather.lastUpdatedMs) { System.currentTimeMillis() }
    val effectiveWeather = remember(weather, nowMs) {
        if (weather.lastUpdatedMs > 0L && (nowMs - weather.lastUpdatedMs) >= WeatherCache.MAX_STALE_AGE_MS) {
            WttrApi.errorState(weather.city, "Los datos del clima tienen más de 24 horas")
                .copy(status = weather.status)
        } else {
            weather
        }
    }
    val coroutineScope = rememberCoroutineScope()
    val density = LocalDensity.current
    val containerSize = LocalWindowInfo.current.containerSize
    val screenWidthDp = with(density) { containerSize.width.toDp().value }
    val screenHeightDp = with(density) { containerSize.height.toDp().value }
    val timelineScrollState = rememberScrollState()
    var selectedTab by remember { mutableIntStateOf(0) }
    var selectedDayIndex by remember { mutableIntStateOf(0) }

    val allDays = remember(effectiveWeather.days, effectiveWeather.today, effectiveWeather.tomorrow) {
        if (effectiveWeather.days.isNotEmpty()) {
            effectiveWeather.days
        } else {
            listOfNotNull(effectiveWeather.today, effectiveWeather.tomorrow)
        }
    }
    val safeDayIndex = selectedDayIndex.coerceIn(0, (allDays.size - 1).coerceAtLeast(0))
    val selectedDay = allDays.getOrNull(safeDayIndex)

    val currentHour24 = remember(nowMs) {
        Calendar.getInstance().apply { timeInMillis = nowMs }.get(Calendar.HOUR_OF_DAY)
    }

    val timeline = remember(allDays, currentHour24) {
        buildUpcomingHourlyTimeline(
            days = allDays,
            currentHour24 = currentHour24,
            includeActivePeriod = true
        )
    }

    val currentRainProb = remember(timeline, effectiveWeather.precipMm) {
        timeline.firstOrNull()?.slot?.chanceOfRain?.takeIf { it.isNotBlank() && it != "--" }
            ?: effectiveWeather.precipMm
    }

    val slotWidthPx = with(density) { TimelineSlotWidth.toPx() }
    var chartViewportWidthPx by remember { mutableIntStateOf(0) }
    val activeDayFromScrollState = remember(timeline, slotWidthPx, safeDayIndex) {
        derivedStateOf {
            resolveActiveDayFromScroll(
                scrollValuePx = timelineScrollState.value,
                maxScrollValuePx = timelineScrollState.maxValue,
                viewportWidthPx = chartViewportWidthPx.toFloat(),
                slotWidthPx = slotWidthPx,
                timeline = timeline,
                fallbackDayIndex = safeDayIndex
            )
        }
    }

    LauncherGlassDialogOverlay(
        appearance = appearance,
        onDismiss = onDismiss,
        maxWidthDp = if (screenWidthDp >= 840f) 820.dp else 680.dp,
        maxHeightDp = (screenHeightDp * 0.88f).coerceAtLeast(420f).dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. Ubicación + actualizar + cerrar
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.LocationOn,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = effectiveWeather.areaLabel.ifBlank { effectiveWeather.city },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    IconButton(
                        onClick = onRefresh,
                        enabled = !effectiveWeather.isLoading,
                        modifier = Modifier.size(48.dp)
                    ) {
                        if (effectiveWeather.isLoading) {
                            CircularProgressIndicator(
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(18.dp)
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = stringResource(R.string.weather_refresh_desc),
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    IconButton(
                        onClick = onOpenSettings,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Settings,
                            contentDescription = stringResource(R.string.weather_settings_desc),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.weather_close_desc),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            if (effectiveWeather.errorMessage != null) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.errorContainer
                ) {
                    Text(
                        text = stringResource(R.string.weather_warning_prefix, effectiveWeather.errorMessage),
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }

            // 2. Bloque principal continuo: temperatura + métricas a la izquierda; título/hora/estado a la derecha
            val isNight = isNightNow(effectiveWeather.today?.sunrise.orEmpty(), effectiveWeather.today?.sunset.orEmpty(), nowMs)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1.35f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = weatherIconForCode(effectiveWeather.weatherCode, isNight),
                            contentDescription = effectiveWeather.description,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(50.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        val tempDigits = effectiveWeather.temp.substringBefore("°").trim().ifEmpty { "--" }
                        val unitSuffix = if (config.useFahrenheit) "°F" else "°C"
                        Row(verticalAlignment = Alignment.Top) {
                            Text(
                                text = tempDigits,
                                style = TextStyle(
                                    fontSize = 46.sp,
                                    lineHeight = 48.sp,
                                    fontWeight = FontWeight.Normal,
                                    fontFeatureSettings = "tnum",
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            )
                            Text(
                                text = unitSuffix,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 6.dp, start = 2.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    val metaStyle = MaterialTheme.typography.bodySmall.copy(
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontFeatureSettings = "tnum"
                    )
                    if (effectiveWeather.feelsLike != "--") {
                        Text(stringResource(R.string.weather_feels_like, effectiveWeather.feelsLike), style = metaStyle)
                    }
                    Text(stringResource(R.string.weather_rain_prob, currentRainProb), style = metaStyle)
                    Text(stringResource(R.string.weather_humidity, effectiveWeather.humidity), style = metaStyle)
                    Text(stringResource(R.string.weather_wind, effectiveWeather.wind), style = metaStyle)
                }

                Column(
                    horizontalAlignment = Alignment.End,
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 8.dp)
                ) {
                    Text(
                        text = stringResource(R.string.weather_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = effectiveWeather.description,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.End,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    val isStaleWeather = effectiveWeather.lastUpdatedMs <= 0L || (nowMs - effectiveWeather.lastUpdatedMs) >= 2 * 3_600_000L
                    Text(
                        text = formatWeatherDataAge(effectiveWeather.lastUpdatedMs, nowMs),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isStaleWeather) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        textAlign = TextAlign.End
                    )
                }
            }

            // 3. Pestañas + Gráficas continuas scrolleables (2 gráficas apiladas por pestaña)
            if (timeline.isNotEmpty()) {
                val activeTab = WeatherDetailTab.entries.getOrElse(selectedTab) { WeatherDetailTab.TEMP_RAIN }
                WeatherDetailTabs(
                    selected = activeTab,
                    onSelect = { selectedTab = it.ordinal }
                )
                ScrollableDualWeatherCharts(
                    timeline = timeline,
                    days = allDays,
                    tab = activeTab,
                    use24HourFormat = config.use24HourFormat,
                    scrollState = timelineScrollState,
                    onViewportWidthChanged = { chartViewportWidthPx = it }
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(104.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = stringResource(R.string.weather_no_hourly),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // 4. Tira resumen de próximos días integrada: tocar un día scrollea las gráficas hasta ese día
            if (allDays.isNotEmpty()) {
                val activeDayFromScroll = activeDayFromScrollState.value
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    allDays.forEachIndexed { idx, day ->
                        DaySummaryTile(
                            day = day,
                            isFirst = idx == 0,
                            isSelected = idx == activeDayFromScroll,
                            onClick = {
                                selectedDayIndex = idx
                                val targetSlotIdx = resolveTargetScrollSlotForDay(timeline, idx)
                                if (targetSlotIdx != null) {
                                    coroutineScope.launch {
                                        timelineScrollState.animateScrollTo((targetSlotIdx * slotWidthPx).roundToInt())
                                    }
                                }
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // 5. Pie compacto astronómico y métricas extra
            selectedDay?.let { day ->
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = stringResource(
                            R.string.weather_sun_moon,
                            formatSunTime(day.sunrise, config.use24HourFormat),
                            formatSunTime(day.sunset, config.use24HourFormat),
                            day.moonPhase
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = stringResource(
                            R.string.weather_extra_metrics,
                            effectiveWeather.uvIndex,
                            effectiveWeather.pressure,
                            effectiveWeather.visibility,
                            effectiveWeather.cloudCover
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f)
                    )
                }
            }
        }
    }
}

@Composable
private fun WeatherDetailTabs(
    selected: WeatherDetailTab,
    onSelect: (WeatherDetailTab) -> Unit
) {
    val activeIndicatorColor = if (selected == WeatherDetailTab.TEMP_RAIN) TempLineColor else WindLineColor
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        WeatherDetailTab.entries.forEachIndexed { idx, tab ->
            if (idx > 0) {
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(14.dp)
                        .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f))
                )
            }
            val isSelected = tab == selected
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { onSelect(tab) }
                    .padding(horizontal = 4.dp, vertical = 4.dp)
            ) {
                Text(
                    text = stringResource(tab.labelResId),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (isSelected) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
                Spacer(modifier = Modifier.height(4.dp))
                Box(
                    modifier = Modifier
                        .width(if (isSelected) 96.dp else 0.dp)
                        .height(2.5.dp)
                        .background(if (isSelected) activeIndicatorColor else Color.Transparent)
                )
            }
        }
    }
}

@Composable
private fun ScrollableDualWeatherCharts(
    timeline: List<HourlyTimelineEntry>,
    days: List<DayForecast>,
    tab: WeatherDetailTab,
    use24HourFormat: Boolean,
    scrollState: androidx.compose.foundation.ScrollState,
    onViewportWidthChanged: (Int) -> Unit = {}
) {
    val totalWidth = TimelineSlotWidth * timeline.size
    val dividerColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.40f)
    val isDarkSurface = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val isTempRain = tab == WeatherDetailTab.TEMP_RAIN
    val topLineColor = if (isTempRain) TempLineColor else WindLineColor
    val currentMarkerCenterColor = MaterialTheme.colorScheme.surface
    val currentSlotIndex = remember(timeline) { timeline.indexOfFirst { it.isCurrentPeriod } }
    val bottomBarColor = if (isTempRain) {
        if (isDarkSurface) PrecipBarColorDark else PrecipBarColorLight
    } else {
        if (isDarkSurface) UvBarColorDark else UvBarColorLight
    }
    val bottomLabelColor = if (isTempRain) {
        resolveWeatherPrecipLabelColor(isDarkSurface)
    } else {
        resolveWeatherUvLabelColor(isDarkSurface)
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .onSizeChanged { onViewportWidthChanged(it.width) }
                .horizontalScroll(scrollState)
        ) {
            Column(
                modifier = Modifier.width(totalWidth),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                // Etiquetas de día al inicio de cada jornada
                Row(modifier = Modifier.fillMaxWidth()) {
                    timeline.forEach { entry ->
                        Box(
                            modifier = Modifier.width(TimelineSlotWidth),
                            contentAlignment = Alignment.Center
                        ) {
                            if (entry.isDayStart) {
                                val day = days.getOrNull(entry.dayIndex)
                                val label = if (day != null) {
                                    formatShortDayLabel(day.label, day.date, isFirst = entry.dayIndex == 0)
                                } else {
                                    ""
                                }
                                Text(
                                    text = label.uppercase(Locale.forLanguageTag("es-AR")),
                                    style = TextStyle(
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    ),
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                // Valores superiores (Temperatura o Viento)
                Row(modifier = Modifier.fillMaxWidth()) {
                    timeline.forEach { entry ->
                        val topText = if (isTempRain) {
                            formatCompactDegree(entry.slot.temp)
                        } else {
                            entry.slot.windSpeedValue?.let { "${it.toInt()}" } ?: "--"
                        }
                        Text(
                            text = topText,
                            style = TextStyle(
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                fontFeatureSettings = "tnum",
                                color = MaterialTheme.colorScheme.onSurface
                            ),
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            modifier = Modifier.width(TimelineSlotWidth)
                        )
                    }
                }

                // Gráfica 1: Curva continua (Temperatura o Viento)
                val topValues = remember(timeline, tab) {
                    timeline.map { entry ->
                        if (isTempRain) (entry.slot.tempValue ?: 0f) else (entry.slot.windSpeedValue ?: 0f)
                    }
                }
                Spacer(
                    modifier = Modifier
                        .width(totalWidth)
                        .height(58.dp)
                        .drawWithCache {
                            val count = topValues.size
                            if (count == 0) {
                                return@drawWithCache onDrawBehind {}
                            }
                            val w = size.width
                            val h = size.height
                            val colW = w / count
                            val dividerStrokePx = 1.dp.toPx()
                            val dayDividerXs = buildList {
                                timeline.forEachIndexed { idx, entry ->
                                    if (entry.isDayStart && idx > 0) add(idx * colW)
                                }
                            }
                            val minVal = topValues.minOrNull() ?: 0f
                            val maxVal = topValues.maxOrNull() ?: 1f
                            val range = (maxVal - minVal).coerceAtLeast(4f)
                            val topPad = 8.dp.toPx()
                            val bottomPad = 8.dp.toPx()
                            val usableH = (h - topPad - bottomPad).coerceAtLeast(8f)
                            val pts = topValues.mapIndexed { idx, v ->
                                val x = colW * (idx + 0.5f)
                                val norm = ((v - minVal) / range).coerceIn(0f, 1f)
                                val y = topPad + (1f - norm) * usableH
                                Offset(x, y)
                            }
                            val linePath = Path().apply {
                                moveTo(0f, pts.first().y)
                                lineTo(pts.first().x, pts.first().y)
                                for (i in 0 until pts.lastIndex) {
                                    val p0 = pts[i]
                                    val p1 = pts[i + 1]
                                    val midX = (p0.x + p1.x) / 2f
                                    cubicTo(midX, p0.y, midX, p1.y, p1.x, p1.y)
                                }
                                lineTo(w, pts.last().y)
                            }
                            val areaPath = Path().apply {
                                addPath(linePath)
                                lineTo(w, h)
                                lineTo(0f, h)
                                close()
                            }
                            val areaBrush = Brush.verticalGradient(
                                colors = listOf(
                                    topLineColor.copy(alpha = 0.34f),
                                    topLineColor.copy(alpha = 0.03f)
                                )
                            )
                            val lineStroke = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                            val markerLineColor = topLineColor.copy(alpha = 0.42f)
                            val markerHaloColor = topLineColor.copy(alpha = 0.24f)
                            val markerLineStrokePx = 1.5.dp.toPx()
                            val markerHaloRadiusPx = 8.dp.toPx()
                            val markerOuterRadiusPx = 4.5.dp.toPx()
                            val markerInnerRadiusPx = 2.dp.toPx()
                            val currentPt = pts.getOrNull(currentSlotIndex)
                            onDrawBehind {
                                dayDividerXs.forEach { x ->
                                    drawLine(
                                        color = dividerColor,
                                        start = Offset(x, 0f),
                                        end = Offset(x, h),
                                        strokeWidth = dividerStrokePx
                                    )
                                }
                                if (currentPt != null) {
                                    drawLine(
                                        color = markerLineColor,
                                        start = Offset(currentPt.x, 0f),
                                        end = Offset(currentPt.x, h),
                                        strokeWidth = markerLineStrokePx
                                    )
                                }
                                drawPath(path = areaPath, brush = areaBrush)
                                drawPath(path = linePath, color = topLineColor, style = lineStroke)
                                if (currentPt != null) {
                                    drawCircle(color = markerHaloColor, radius = markerHaloRadiusPx, center = currentPt)
                                    drawCircle(color = topLineColor, radius = markerOuterRadiusPx, center = currentPt)
                                    drawCircle(color = currentMarkerCenterColor, radius = markerInnerRadiusPx, center = currentPt)
                                }
                            }
                        }
                )

                Spacer(modifier = Modifier.height(6.dp))

                // Valores inferiores (Precipitaciones % o Índice UV)
                Row(modifier = Modifier.fillMaxWidth()) {
                    timeline.forEach { entry ->
                        val bottomText = formatHourlyBottomMetricLabel(
                            isTempRain = isTempRain,
                            chanceOfRainPercent = entry.slot.chanceOfRainPercent,
                            uvIndex = entry.slot.uvIndex
                        )
                        Text(
                            text = bottomText,
                            style = TextStyle(
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                fontFeatureSettings = "tnum",
                                color = bottomLabelColor
                            ),
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            modifier = Modifier.width(TimelineSlotWidth)
                        )
                    }
                }

                // Gráfica 2: Barras escalonadas continuas (Precipitaciones o UV)
                val bottomValues = remember(timeline, tab) {
                    timeline.map { entry ->
                        if (isTempRain) entry.slot.chanceOfRainPercent.toFloat() else (entry.slot.uvIndex ?: 0).toFloat()
                    }
                }
                Spacer(
                    modifier = Modifier
                        .width(totalWidth)
                        .height(48.dp)
                        .drawWithCache {
                            val count = bottomValues.size
                            if (count == 0) {
                                return@drawWithCache onDrawBehind {}
                            }
                            val w = size.width
                            val h = size.height
                            val colW = w / count
                            val maxVal = if (isTempRain) {
                                maxOf(100f, bottomValues.maxOrNull() ?: 100f)
                            } else {
                                maxOf(11f, bottomValues.maxOrNull() ?: 11f)
                            }
                            val topPad = 4.dp.toPx()
                            val usableH = (h - topPad).coerceAtLeast(6f)
                            val dividerStrokePx = 1.dp.toPx()
                            val minBarPx = 4.dp.toPx()
                            val zeroBarPx = 1.5.dp.toPx()
                            val dayDividerXs = buildList {
                                timeline.forEachIndexed { idx, entry ->
                                    if (entry.isDayStart && idx > 0) add(idx * colW)
                                }
                            }
                            val stepPath = Path()
                            val bars = ArrayList<Pair<Offset, Size>>(bottomValues.size)
                            bottomValues.forEachIndexed { idx, v ->
                                val frac = (v / maxVal).coerceIn(0f, 1f)
                                val y = h - (frac * usableH).coerceAtLeast(if (v > 0f) minBarPx else zeroBarPx)
                                val xStart = idx * colW
                                val xEnd = (idx + 1) * colW
                                bars.add(Offset(xStart, y) to Size(colW, h - y))
                                if (idx == 0) {
                                    stepPath.moveTo(xStart, y)
                                } else {
                                    stepPath.lineTo(xStart, y)
                                }
                                stepPath.lineTo(xEnd, y)
                            }
                            val barFillColor = bottomBarColor.copy(alpha = 0.24f)
                            val stepStroke = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Butt, join = StrokeJoin.Miter)
                            val currentBarCenterX = if (currentSlotIndex in 0 until count) {
                                colW * (currentSlotIndex + 0.5f)
                            } else {
                                null
                            }
                            val currentBarMarkerColor = bottomBarColor.copy(alpha = 0.45f)
                            val currentBarMarkerStrokePx = 1.5.dp.toPx()
                            onDrawBehind {
                                dayDividerXs.forEach { x ->
                                    drawLine(
                                        color = dividerColor,
                                        start = Offset(x, 0f),
                                        end = Offset(x, h),
                                        strokeWidth = dividerStrokePx
                                    )
                                }
                                bars.forEach { (topLeft, barSize) ->
                                    drawRect(color = barFillColor, topLeft = topLeft, size = barSize)
                                }
                                drawPath(path = stepPath, color = bottomBarColor, style = stepStroke)
                                if (currentBarCenterX != null) {
                                    drawLine(
                                        color = currentBarMarkerColor,
                                        start = Offset(currentBarCenterX, 0f),
                                        end = Offset(currentBarCenterX, h),
                                        strokeWidth = currentBarMarkerStrokePx
                                    )
                                }
                            }
                        }
                )

                // Eje de horas compartido + ícono del clima debajo de cada hora
                Row(modifier = Modifier.fillMaxWidth()) {
                    timeline.forEachIndexed { idx, entry ->
                        val isCurrent = idx == currentSlotIndex
                        val day = days.getOrNull(entry.dayIndex)
                        val isNightSlot = isForecastHourNight(
                            hour24 = entry.slot.hour24,
                            sunrise = day?.sunrise.orEmpty(),
                            sunset = day?.sunset.orEmpty()
                        )
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                            modifier = Modifier.width(TimelineSlotWidth)
                        ) {
                            Text(
                                text = formatHourlyChartLabel(entry.slot.hour24, use24HourFormat),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    color = if (isCurrent) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                                    fontFeatureSettings = "tnum"
                                ),
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Icon(
                                imageVector = weatherIconForCode(entry.slot.weatherCode, isNight = isNightSlot),
                                contentDescription = null,
                                tint = if (isCurrent) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f)
                                },
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DaySummaryTile(
    day: DayForecast,
    isFirst: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(16.dp)
    Surface(
        shape = shape,
        color = if (isSelected) {
            MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.85f)
        } else {
            Color.Transparent
        },
        border = if (isSelected) {
            BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
        } else {
            null
        },
        modifier = modifier
            .clip(shape)
            .clickable(onClick = onClick)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 10.dp)
        ) {
            Text(
                text = formatShortDayLabel(day.label, day.date, isFirst),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface
            )
            val repCode = day.hourly.getOrNull(day.hourly.size / 2)?.weatherCode
                ?: day.hourly.firstOrNull()?.weatherCode
                ?: 113
            Icon(
                imageVector = weatherIconForCode(repCode),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(28.dp)
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = formatCompactDegree(day.maxTemp),
                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = formatCompactDegree(day.minTemp),
                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
