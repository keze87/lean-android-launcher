/**
 * Qué hace: Subcomponentes reutilizables y formateadores compartidos del widget de clima y reloj (tira horaria, badge, reloj y accesibilidad).
 * Cómo se usa: Invocado desde los layouts de BuiltInWeatherClockWidget.
 */
package ar.carpincho.launcher.ui.components

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ar.carpincho.launcher.R
import ar.carpincho.launcher.domain.model.HourlyForecast
import ar.carpincho.launcher.domain.model.WeatherState
import ar.carpincho.launcher.domain.model.isNightForHour
import ar.carpincho.launcher.ui.weather.formatHourlyChartLabel
import ar.carpincho.launcher.ui.weather.resolveWeatherPrecipLabelColor
import ar.carpincho.launcher.ui.weather.weatherIconForCode
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
internal fun ExpandedHourlyStrip(
    slots: List<HourlyForecast>,
    use24HourFormat: Boolean,
    showCurve: Boolean,
    curveHeight: Dp = 22.dp,
    isLargeWidget: Boolean = false,
    sunrise: String,
    sunset: String
) {
    val colorScheme = MaterialTheme.colorScheme
    val isDarkSurface = colorScheme.surface.luminance() < 0.5f
    val curveColor = Color(0xFFF5B841)
    val rainColor = resolveWeatherPrecipLabelColor(isDarkSurface)

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(if (isLargeWidget) 8.dp else 4.dp)
    ) {
        if (showCurve && slots.size >= 2) {
            val temps = remember(slots) { slots.map { it.tempValue ?: 0f } }
            Spacer(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(curveHeight)
                    .drawWithCache {
                        val w = size.width
                        val h = size.height
                        val colW = w / temps.size
                        val minT = temps.minOrNull() ?: 0f
                        val maxT = temps.maxOrNull() ?: 1f
                        val range = (maxT - minT).coerceAtLeast(3f)
                        val pad = 4.dp.toPx()
                        val usableH = (h - pad * 2f).coerceAtLeast(4f)
                        val pts = temps.mapIndexed { idx, t ->
                            val x = colW * (idx + 0.5f)
                            val norm = ((t - minT) / range).coerceIn(0f, 1f)
                            Offset(x, pad + (1f - norm) * usableH)
                        }
                        val linePath = Path().apply {
                            moveTo(pts.first().x, pts.first().y)
                            for (i in 0 until pts.lastIndex) {
                                val p0 = pts[i]
                                val p1 = pts[i + 1]
                                val midX = (p0.x + p1.x) / 2f
                                cubicTo(midX, p0.y, midX, p1.y, p1.x, p1.y)
                            }
                        }
                        val fillPath = Path().apply {
                            addPath(linePath)
                            lineTo(pts.last().x, h)
                            lineTo(pts.first().x, h)
                            close()
                        }
                        val fillBrush = Brush.verticalGradient(
                            colors = listOf(curveColor.copy(alpha = 0.18f), Color.Transparent),
                            startY = pad,
                            endY = h
                        )
                        val strokeStyle = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                        val dotRadius = 2.5.dp.toPx()
                        onDrawBehind {
                            drawPath(path = fillPath, brush = fillBrush)
                            drawPath(path = linePath, color = curveColor, style = strokeStyle)
                            pts.forEach { p ->
                                drawCircle(color = curveColor, radius = dotRadius, center = p)
                            }
                        }
                    }
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            slots.forEach { slot ->
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(if (isLargeWidget) 4.dp else 2.dp)
                ) {
                    Text(
                        text = formatHourlyChartLabel(slot.hour24, use24HourFormat),
                        style = TextStyle(
                            fontSize = if (isLargeWidget) 11.sp else 10.sp,
                            lineHeight = if (isLargeWidget) 13.sp else 12.sp,
                            fontFeatureSettings = "tnum",
                            color = colorScheme.onSurfaceVariant
                        ),
                        maxLines = 1,
                        textAlign = TextAlign.Center
                    )
                    Icon(
                        imageVector = weatherIconForCode(
                            code = slot.weatherCode,
                            isNight = isNightForHour(slot.hour24, sunrise, sunset)
                        ),
                        contentDescription = null,
                        tint = colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = slot.temp.ensureDegreeSymbol(),
                        style = TextStyle(
                            fontSize = 11.sp,
                            lineHeight = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            fontFeatureSettings = "tnum",
                            color = colorScheme.onSurface
                        ),
                        maxLines = 1,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = "${slot.chanceOfRainPercent}%",
                        style = TextStyle(
                            fontSize = if (isLargeWidget) 10.5.sp else 9.5.sp,
                            lineHeight = if (isLargeWidget) 12.sp else 11.sp,
                            fontWeight = if (isLargeWidget) FontWeight.Medium else FontWeight.Normal,
                            fontFeatureSettings = "tnum",
                            color = rainColor
                        ),
                        maxLines = 1,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}

@Composable
internal fun WeatherIconBadge(
    weather: WeatherState,
    displayMode: WeatherDisplayMode,
    isNight: Boolean,
    containerSize: Dp,
    iconSize: Dp,
    cornerRadius: Dp
) {
    val colorScheme = MaterialTheme.colorScheme
    val containerColor = when (displayMode) {
        WeatherDisplayMode.ERROR_NO_CACHE -> colorScheme.errorContainer.copy(alpha = 0.85f)
        WeatherDisplayMode.INITIAL_LOADING -> colorScheme.surfaceContainerHighest.copy(alpha = 0.70f)
        else -> colorScheme.primaryContainer.copy(alpha = 0.88f)
    }
    val iconTint = when (displayMode) {
        WeatherDisplayMode.ERROR_NO_CACHE -> colorScheme.onErrorContainer
        WeatherDisplayMode.INITIAL_LOADING -> colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
        else -> colorScheme.onPrimaryContainer
    }

    Box(
        modifier = Modifier
            .size(containerSize)
            .clip(RoundedCornerShape(cornerRadius))
            .background(containerColor),
        contentAlignment = Alignment.Center
    ) {
        if (displayMode == WeatherDisplayMode.ERROR_NO_CACHE) {
            Icon(
                imageVector = Icons.Rounded.WifiOff,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(iconSize)
            )
        } else {
            Icon(
                imageVector = weatherIconForCode(weather.weatherCode, isNight),
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(iconSize)
            )
        }
    }
}

@Composable
internal fun OfflineHintIcon(size: Dp) {
    Icon(
        imageVector = Icons.Rounded.WifiOff,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
        modifier = Modifier.size(size)
    )
}

@Composable
internal fun rememberFormattedTime(
    nowMs: Long,
    use24HourFormat: Boolean,
    locale: Locale,
    amPmColor: Color,
    amPmSize: TextUnit
): AnnotatedString {
    val timeFormatter = remember(use24HourFormat, locale) {
        SimpleDateFormat(if (use24HourFormat) "HH:mm" else "h:mm", locale)
    }
    val amPmFormatter = remember(use24HourFormat) {
        if (use24HourFormat) null else SimpleDateFormat("a", Locale.US)
    }
    return remember(nowMs, timeFormatter, amPmFormatter, amPmColor, amPmSize) {
        val date = Date(nowMs)
        if (use24HourFormat) {
            AnnotatedString(timeFormatter.format(date))
        } else {
            val hourMin = timeFormatter.format(date)
            // Sufijo compacto AM/PM para evitar saltos o desbordes del formato extenso "a. m." / "p. m."
            val amPm = amPmFormatter!!.format(date).uppercase(Locale.US)
            buildAnnotatedString {
                append(hourMin)
                append(" ")
                withStyle(
                    SpanStyle(
                        fontSize = amPmSize,
                        fontWeight = FontWeight.Medium,
                        color = amPmColor,
                        letterSpacing = 0.sp
                    )
                ) {
                    append(amPm)
                }
            }
        }
    }
}

/**
 * Formatea una temperatura evitando duplicar el símbolo de grado cuando ya incluye °C o °F.
 */
fun formatTemperatureDisplay(raw: String): String {
    val trimmed = raw.trim()
    return when {
        trimmed.isEmpty() -> ""
        '°' in trimmed -> trimmed
        else -> "$trimmed°"
    }
}

internal fun String.ensureDegreeSymbol(): String = formatTemperatureDisplay(this)

internal fun formatTempRange(minTemp: String, maxTemp: String): String? {
    val cleanMin = minTemp.ensureDegreeSymbol()
    val cleanMax = maxTemp.ensureDegreeSymbol()
    if (cleanMin.isEmpty() && cleanMax.isEmpty()) return null
    return when {
        cleanMin.isNotEmpty() && cleanMax.isNotEmpty() -> "↓$cleanMin ↑$cleanMax"
        cleanMin.isNotEmpty() -> "↓$cleanMin"
        else -> "↑$cleanMax"
    }
}

internal fun buildAccessibilitySummary(
    context: Context,
    time: String,
    date: String,
    displayMode: WeatherDisplayMode,
    temp: String,
    description: String,
    city: String,
    forecastRange: String?
): String = buildString {
    append("$time, $date. ")
    when (displayMode) {
        WeatherDisplayMode.INITIAL_LOADING -> append(context.getString(R.string.weather_a11y_updating))
        WeatherDisplayMode.ERROR_NO_CACHE -> append(context.getString(R.string.weather_a11y_offline))
        WeatherDisplayMode.CACHED_ERROR,
        WeatherDisplayMode.NORMAL -> {
            if (temp.isNotBlank()) append(context.getString(R.string.weather_a11y_temp, temp))
            if (description.isNotBlank()) append("$description. ")
            if (city.isNotBlank()) append(context.getString(R.string.weather_a11y_city, city))
            if (!forecastRange.isNullOrBlank()) append(context.getString(R.string.weather_a11y_range, forecastRange))
            if (displayMode == WeatherDisplayMode.CACHED_ERROR) {
                append(context.getString(R.string.weather_a11y_cached))
            }
        }
    }
}.trim()
