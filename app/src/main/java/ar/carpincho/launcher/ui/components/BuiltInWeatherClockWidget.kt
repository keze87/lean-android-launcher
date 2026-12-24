/**
 * Qué hace: Widget propio integrado a la cuadrícula que muestra hora, fecha configurable y el clima actual/pronóstico de wttr.in.
 * Cómo se usa: Renderizar en HomeGridPage para GridItem.WeatherClockWidgetItem; click abre WeatherDetailSheet.
 */
package ar.carpincho.launcher.ui.components

import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import ar.carpincho.launcher.R

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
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
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ar.carpincho.launcher.domain.model.AppearanceConfig
import ar.carpincho.launcher.domain.model.DayForecast
import ar.carpincho.launcher.domain.model.HourlyForecast
import ar.carpincho.launcher.domain.model.SurfaceStyle
import ar.carpincho.launcher.domain.model.WeatherState
import ar.carpincho.launcher.domain.model.WeatherStatus
import ar.carpincho.launcher.domain.model.WeatherWidgetConfig
import ar.carpincho.launcher.domain.model.buildUpcomingHourlyForecast
import ar.carpincho.launcher.domain.model.isNightForHour
import ar.carpincho.launcher.domain.model.isNightNow
import ar.carpincho.launcher.ui.home.LauncherDimens
import ar.carpincho.launcher.widgets.resolveWidgetLongPressTimeoutMs
import ar.carpincho.launcher.ui.weather.formatHourlyChartLabel
import ar.carpincho.launcher.ui.weather.formatShortDayLabel
import ar.carpincho.launcher.ui.weather.resolveWeatherPrecipLabelColor
import ar.carpincho.launcher.ui.weather.weatherIconForCode
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private val WidgetCornerRadius = LauncherDimens.WIDGET_CORNER_RADIUS_DP.dp
private const val TabularNumbersFeature = "tnum"

private enum class WeatherDisplayMode {
    INITIAL_LOADING,
    ERROR_NO_CACHE,
    CACHED_ERROR,
    NORMAL
}

internal data class ExpandedWeatherInsetStyle(
    val backgroundAlpha: Float,
    val borderAlpha: Float
)

/**
 * Adapta la transparencia y el borde del bloque interno del widget expandido según el estilo glass y tema claro/oscuro.
 */
internal fun computeExpandedWeatherInsetStyle(
    surfaceStyle: SurfaceStyle,
    isDark: Boolean
): ExpandedWeatherInsetStyle = when (surfaceStyle) {
    SurfaceStyle.STANDARD -> ExpandedWeatherInsetStyle(
        backgroundAlpha = 0.56f,
        borderAlpha = 0.25f
    )
    SurfaceStyle.FROSTED -> ExpandedWeatherInsetStyle(
        backgroundAlpha = if (isDark) 0.14f else 0.34f,
        borderAlpha = if (isDark) 0.24f else 0.44f
    )
    SurfaceStyle.LIQUID_CRYSTAL -> ExpandedWeatherInsetStyle(
        backgroundAlpha = if (isDark) 0.12f else 0.30f,
        borderAlpha = if (isDark) 0.34f else 0.54f
    )
}

internal fun shouldStackCompactWeather(maxHeightDp: Float, fontScale: Float): Boolean =
    maxHeightDp >= 96f && fontScale <= 1.15f

/**
 * Decide si el widget tiene altura suficiente para el diseño expandido en dos bandas sin recortar la temperatura.
 */
internal fun shouldUseExpandedWeatherLayout(
    maxWidthDp: Float,
    maxHeightDp: Float,
    fontScale: Float = 1f
): Boolean {
    val scale = fontScale.coerceAtLeast(1f)
    return if (maxWidthDp < 210f) maxHeightDp >= 156f * scale else maxHeightDp >= 172f * scale
}

/**
 * Decide si el widget tiene altura suficiente para sumar la tira horaria con temperatura y precipitaciones sin recortarse.
 */
internal fun shouldShowExpandedHourlyStrip(
    maxWidthDp: Float,
    maxHeightDp: Float,
    fontScale: Float = 1f
): Boolean {
    val scale = fontScale.coerceAtLeast(1f)
    val minHeight = if (maxWidthDp >= 420f) 172f else 235f
    return maxWidthDp >= 220f && maxHeightDp >= minHeight * scale
}

/**
 * Cantidad de franjas horarias de 3h en el widget expandido (8 franjas = 24 horas en tablets/widgets anchos).
 */
internal fun resolveExpandedHourlySlotCount(maxWidthDp: Float): Int = when {
    maxWidthDp >= 440f -> 8
    maxWidthDp >= 285f -> 5
    else -> 4
}

/**
 * Decide si el widget tiene altura para sumar también la fila de próximos días sin dejar espacio vacío.
 */
internal fun shouldShowExpandedDailySummary(
    maxWidthDp: Float,
    maxHeightDp: Float,
    fontScale: Float = 1f
): Boolean {
    val scale = fontScale.coerceAtLeast(1f)
    return maxWidthDp >= 220f && maxHeightDp >= 295f * scale
}

internal fun resolveHorizontalWeatherSecondaryLines(
    maxHeightDp: Float,
    fontScale: Float,
    hasForecast: Boolean,
    hasCity: Boolean
): Pair<Boolean, Boolean> {
    val largeFont = fontScale > 1.15f
    val showForecast = hasForecast && (!largeFont || maxHeightDp >= 116f)
    val showCity = hasCity && (
        (!largeFont && (maxHeightDp >= 76f || !showForecast)) ||
            (largeFont && maxHeightDp >= 86f && !showForecast)
        )
    return showForecast to showCity
}

internal fun formatTwelveHourClockPart(nowMs: Long, locale: Locale): String =
    SimpleDateFormat("h:mm", locale).format(Date(nowMs))

@OptIn(ExperimentalFoundationApi::class)
internal fun resolveWidgetDatePattern(
    basePattern: String,
    isLargeWidget: Boolean,
    locale: Locale = Locale.forLanguageTag("es-AR")
): String =
    if (isLargeWidget) {
        if (locale.language == "es") "EEEE d 'de' MMMM" else "EEEE, MMMM d"
    } else {
        basePattern.ifBlank { "EEE d MMM" }
    }

internal fun formatWeatherLastUpdatedLabel(lastUpdatedMs: Long, use24HourFormat: Boolean): String? {
    if (lastUpdatedMs <= 0L) return null
    val pattern = if (use24HourFormat) "HH:mm" else "h:mm a"
    val fmt = SimpleDateFormat(pattern, Locale.forLanguageTag("es-AR"))
    return "Actualizado ${fmt.format(Date(lastUpdatedMs))}"
}

@Composable
fun BuiltInWeatherClockWidget(
    weather: WeatherState,
    config: WeatherWidgetConfig,
    isForegroundFlow: StateFlow<Boolean>,
    isEditMode: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    appearance: AppearanceConfig = AppearanceConfig()
) {
    val isForeground by isForegroundFlow.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var timeTickReset by remember { mutableIntStateOf(0) }

    DisposableEffect(context, isForeground) {
        if (!isForeground) return@DisposableEffect onDispose { }
        nowMs = System.currentTimeMillis()
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                nowMs = System.currentTimeMillis()
                timeTickReset++
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
            addAction(Intent.ACTION_DATE_CHANGED)
        }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        onDispose {
            try {
                context.unregisterReceiver(receiver)
            } catch (_: Throwable) {
                // El receiver ya pudo haber sido desregistrado
            }
        }
    }

    // Sincronización precisa al cambio exacto de minuto mientras el launcher está en primer plano.
    LaunchedEffect(isForeground, timeTickReset) {
        if (!isForeground) return@LaunchedEffect
        while (true) {
            nowMs = System.currentTimeMillis()
            val millisToNextMinute = 60_000L - (nowMs % 60_000L)
            delay((millisToNextMinute + 50L).coerceAtLeast(250L))
        }
    }

    val activeLocale = LocalLocale.current.platformLocale
    val rawDatePattern = config.dateFormatPattern.ifBlank { "EEE d MMM" }
    val datePattern = if (ar.carpincho.launcher.domain.model.isSupportedDateFormatPattern(rawDatePattern)) {
        ar.carpincho.launcher.domain.model.normalizeDateFormatPattern(rawDatePattern).ifBlank { "EEE d MMM" }
    } else {
        "EEE d MMM"
    }
    val cachedDateFormatter = remember(datePattern, activeLocale) {
        runCatching { SimpleDateFormat(datePattern, activeLocale) }
            .getOrElse { SimpleDateFormat("EEE d MMM", activeLocale) }
    }
    val dateText = remember(nowMs, cachedDateFormatter, activeLocale) {
        cachedDateFormatter.format(Date(nowMs))
            .replaceFirstChar { it.uppercase(activeLocale) }
    }
    val fullDatePattern = resolveWidgetDatePattern(datePattern, isLargeWidget = true, locale = activeLocale)
    val cachedFullDateFormatter = remember(fullDatePattern, activeLocale) {
        runCatching { SimpleDateFormat(fullDatePattern, activeLocale) }
            .getOrElse { cachedDateFormatter }
    }
    val fullDateText = remember(nowMs, cachedFullDateFormatter, activeLocale) {
        cachedFullDateFormatter.format(Date(nowMs))
            .replaceFirstChar { it.uppercase(activeLocale) }
    }

    val isNight = remember(nowMs, weather.today?.sunrise, weather.today?.sunset) {
        isNightNow(
            sunrise = weather.today?.sunrise.orEmpty(),
            sunset = weather.today?.sunset.orEmpty(),
            nowMs = nowMs
        )
    }

    val displayMode = when {
        weather.status == WeatherStatus.LOADING && weather.lastUpdatedMs == 0L ->
            WeatherDisplayMode.INITIAL_LOADING

        weather.status == WeatherStatus.ERROR && weather.lastUpdatedMs == 0L ->
            WeatherDisplayMode.ERROR_NO_CACHE

        weather.status == WeatherStatus.ERROR && weather.lastUpdatedMs > 0L ->
            WeatherDisplayMode.CACHED_ERROR

        else ->
            WeatherDisplayMode.NORMAL
    }

    val colorScheme = MaterialTheme.colorScheme
    val widgetShape = remember { RoundedCornerShape(WidgetCornerRadius) }

    // Superficie tonal con gradiente sutil adaptado a día/noche/error para legibilidad sobre cualquier wallpaper.
    val backgroundBrush = remember(colorScheme, isNight, displayMode) {
        val baseSurface = colorScheme.surfaceContainerHigh
        val accentTint = when {
            displayMode == WeatherDisplayMode.ERROR_NO_CACHE ->
                lerp(baseSurface, colorScheme.errorContainer, 0.16f)

            isNight ->
                lerp(baseSurface, colorScheme.secondaryContainer, 0.22f)

            else ->
                lerp(baseSurface, colorScheme.primaryContainer, 0.20f)
        }
        Brush.linearGradient(
            colors = listOf(
                baseSurface.copy(alpha = 0.80f),
                accentTint.copy(alpha = 0.78f)
            )
        )
    }

    val spokenTimePattern = if (config.use24HourFormat) "HH:mm" else "h:mm a"
    val spokenTimeFormatter = remember(spokenTimePattern, activeLocale) {
        SimpleDateFormat(spokenTimePattern, activeLocale)
    }
    val spokenTime = remember(nowMs, spokenTimeFormatter) {
        spokenTimeFormatter.format(Date(nowMs))
    }

    val forecastRangeText = remember(config.showForecast, weather.today?.minTemp, weather.today?.maxTemp) {
        if (config.showForecast && weather.today != null) {
            formatTempRange(weather.today.minTemp, weather.today.maxTemp)
        } else {
            null
        }
    }

    val displayTemp = remember(weather.temp, displayMode) {
        when (displayMode) {
            WeatherDisplayMode.INITIAL_LOADING -> "--°"
            WeatherDisplayMode.ERROR_NO_CACHE -> ""
            else -> weather.temp.ensureDegreeSymbol().ifBlank { "--°" }
        }
    }

    val accessibilityDescription = remember(
        spokenTime,
        dateText,
        displayMode,
        displayTemp,
        weather.description,
        weather.city,
        forecastRangeText
    ) {
        buildAccessibilitySummary(
            context = context,
            time = spokenTime,
            date = dateText,
            displayMode = displayMode,
            temp = displayTemp,
            description = weather.description,
            city = weather.city,
            forecastRange = forecastRangeText
        )
    }

    val containerModifier = modifier
        .fillMaxSize()
        .semantics(mergeDescendants = true) {
            contentDescription = accessibilityDescription
        }

    val widgetBody: @Composable () -> Unit = {
        val widgetLongPressMs = resolveWidgetLongPressTimeoutMs(
            LocalViewConfiguration.current.longPressTimeoutMillis
        )
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .strictTapOrLongPress(
                    enabled = !isEditMode,
                    longPressTimeoutMs = widgetLongPressMs,
                    onTap = onClick,
                    onLongPress = onLongClick
                )
        ) {
            val fontScale = LocalDensity.current.fontScale
            when {
                // Modo Expandido (ej. 2×2, 3×2, 4×2+): jerarquía en dos bandas verticales.
                shouldUseExpandedWeatherLayout(maxWidth.value, maxHeight.value, fontScale) -> {
                    ExpandedWeatherClockLayout(
                        nowMs = nowMs,
                        use24HourFormat = config.use24HourFormat,
                        locale = activeLocale,
                        dateText = dateText,
                        fullDateText = fullDateText,
                        weather = weather,
                        displayMode = displayMode,
                        displayTemp = displayTemp,
                        forecastRangeText = forecastRangeText,
                        isNight = isNight,
                        appearance = appearance,
                        maxWidth = maxWidth,
                        maxHeight = maxHeight
                    )
                }

                // Modo Compacto (ej. 2×1): prioridad a hora + fecha corta e ícono + temperatura sin recortes.
                maxWidth < 210.dp && maxHeight < 130.dp -> {
                    CompactWeatherClockLayout(
                        nowMs = nowMs,
                        use24HourFormat = config.use24HourFormat,
                        locale = activeLocale,
                        dateText = dateText,
                        weather = weather,
                        displayMode = displayMode,
                        displayTemp = displayTemp,
                        isNight = isNight,
                        maxWidth = maxWidth,
                        maxHeight = maxHeight
                    )
                }

                // Modo Barra / Horizontal (ej. 3×1, 4×1): reloj protagónico a la izquierda y bloque de clima balanceado a la derecha.
                else -> {
                    HorizontalWeatherClockLayout(
                        nowMs = nowMs,
                        use24HourFormat = config.use24HourFormat,
                        locale = activeLocale,
                        dateText = dateText,
                        weather = weather,
                        displayMode = displayMode,
                        displayTemp = displayTemp,
                        forecastRangeText = forecastRangeText,
                        isNight = isNight,
                        maxWidth = maxWidth,
                        maxHeight = maxHeight
                    )
                }
            }
        }
    }

    if (appearance.surfaceStyle == SurfaceStyle.STANDARD) {
        Surface(
            shape = widgetShape,
            color = Color.Transparent,
            border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.40f)),
            modifier = containerModifier
                .clip(widgetShape)
                .background(backgroundBrush)
        ) {
            widgetBody()
        }
    } else {
        GlassSurfaceContainer(
            appearance = appearance,
            opacityPercent = appearance.widgetOpacityPercent,
            shape = widgetShape,
            tonalElevation = 4.dp,
            shadowElevation = 8.dp,
            modifier = containerModifier
        ) {
            widgetBody()
        }
    }
}

@Composable
private fun CompactWeatherClockLayout(
    nowMs: Long,
    use24HourFormat: Boolean,
    locale: Locale,
    dateText: String,
    weather: WeatherState,
    displayMode: WeatherDisplayMode,
    displayTemp: String,
    isNight: Boolean,
    maxWidth: Dp,
    maxHeight: Dp
) {
    val colorScheme = MaterialTheme.colorScheme
    val isVeryLow = maxHeight < 84.dp
    val timeSize = when {
        maxWidth < 165.dp || isVeryLow -> 22.sp
        else -> 26.sp
    }
    val amPmSize = (timeSize.value * 0.44f).sp
    val timeAnnotated = rememberFormattedTime(
        nowMs = nowMs,
        use24HourFormat = use24HourFormat,
        locale = locale,
        amPmColor = colorScheme.onSurfaceVariant,
        amPmSize = amPmSize
    )

    Row(
        modifier = Modifier
            .fillMaxSize()
            .padding(
                horizontal = if (maxWidth < 170.dp) 10.dp else 12.dp,
                vertical = if (isVeryLow) 6.dp else 8.dp
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 6.dp),
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = timeAnnotated,
                style = TextStyle(
                    fontSize = timeSize,
                    lineHeight = (timeSize.value + 1f).sp,
                    letterSpacing = (-0.8).sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFeatureSettings = TabularNumbersFeature,
                    color = colorScheme.onSurface
                ),
                maxLines = 1,
                softWrap = false
            )
            Spacer(modifier = Modifier.height(2.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = dateText,
                    style = TextStyle(
                        fontSize = 11.sp,
                        lineHeight = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = colorScheme.onSurfaceVariant
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (displayMode == WeatherDisplayMode.CACHED_ERROR) {
                    OfflineHintIcon(size = 11.dp)
                }
            }
        }

        when (displayMode) {
            WeatherDisplayMode.ERROR_NO_CACHE -> {
                WeatherIconBadge(
                    weather = weather,
                    displayMode = displayMode,
                    isNight = isNight,
                    containerSize = 32.dp,
                    iconSize = 17.dp,
                    cornerRadius = 11.dp
                )
            }

            else -> {
                val fontScale = LocalDensity.current.fontScale
                if (shouldStackCompactWeather(maxHeight.value, fontScale)) {
                    Column(
                        horizontalAlignment = Alignment.End,
                        verticalArrangement = Arrangement.Center
                    ) {
                        WeatherIconBadge(
                            weather = weather,
                            displayMode = displayMode,
                            isNight = isNight,
                            containerSize = 28.dp,
                            iconSize = 16.dp,
                            cornerRadius = 9.dp
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = displayTemp,
                            style = TextStyle(
                                fontSize = 17.sp,
                                lineHeight = 19.sp,
                                fontWeight = FontWeight.Bold,
                                fontFeatureSettings = TabularNumbersFeature,
                                color = if (displayMode == WeatherDisplayMode.INITIAL_LOADING) {
                                    colorScheme.onSurface.copy(alpha = 0.50f)
                                } else {
                                    colorScheme.onSurface
                                }
                            ),
                            maxLines = 1
                        )
                    }
                } else {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        WeatherIconBadge(
                            weather = weather,
                            displayMode = displayMode,
                            isNight = isNight,
                            containerSize = 26.dp,
                            iconSize = 15.dp,
                            cornerRadius = 9.dp
                        )
                        Text(
                            text = displayTemp,
                            style = TextStyle(
                                fontSize = 17.sp,
                                lineHeight = 19.sp,
                                fontWeight = FontWeight.Bold,
                                fontFeatureSettings = TabularNumbersFeature,
                                color = if (displayMode == WeatherDisplayMode.INITIAL_LOADING) {
                                    colorScheme.onSurface.copy(alpha = 0.50f)
                                } else {
                                    colorScheme.onSurface
                                }
                            ),
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HorizontalWeatherClockLayout(
    nowMs: Long,
    use24HourFormat: Boolean,
    locale: Locale,
    dateText: String,
    weather: WeatherState,
    displayMode: WeatherDisplayMode,
    displayTemp: String,
    forecastRangeText: String?,
    isNight: Boolean,
    maxWidth: Dp,
    maxHeight: Dp
) {
    val colorScheme = MaterialTheme.colorScheme
    val isLowBar = maxHeight < 86.dp
    val isHeroTablet = maxWidth >= 440.dp
    val isWideBar = maxWidth >= 290.dp
    val timeSize = when {
        isLowBar -> 28.sp
        isHeroTablet -> 42.sp
        isWideBar -> 34.sp
        else -> 30.sp
    }
    val amPmSize = (timeSize.value * 0.42f).sp
    val timeAnnotated = rememberFormattedTime(
        nowMs = nowMs,
        use24HourFormat = use24HourFormat,
        locale = locale,
        amPmColor = colorScheme.onSurfaceVariant,
        amPmSize = amPmSize
    )

    val fontScale = LocalDensity.current.fontScale
    val weatherBlockMaxWidth = (maxWidth * 0.48f).coerceIn(112.dp, if (isHeroTablet) 280.dp else 196.dp)
    val hasValidCity = weather.city.isNotBlank() &&
        displayMode != WeatherDisplayMode.INITIAL_LOADING &&
        displayMode != WeatherDisplayMode.ERROR_NO_CACHE
    val (showForecastLine, showCity) = resolveHorizontalWeatherSecondaryLines(
        maxHeightDp = maxHeight.value,
        fontScale = fontScale,
        hasForecast = forecastRangeText != null,
        hasCity = hasValidCity
    )

    Row(
        modifier = Modifier
            .fillMaxSize()
            .padding(
                horizontal = 16.dp,
                vertical = if (isLowBar) 8.dp else 10.dp
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        // Bloque izquierdo: Reloj protagónico + Fecha.
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 10.dp),
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = timeAnnotated,
                style = TextStyle(
                    fontSize = timeSize,
                    lineHeight = (timeSize.value + 1f).sp,
                    letterSpacing = (-1.0).sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFeatureSettings = TabularNumbersFeature,
                    color = colorScheme.onSurface
                ),
                maxLines = 1,
                softWrap = false
            )
            Spacer(modifier = Modifier.height(2.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = dateText,
                    style = TextStyle(
                        fontSize = 13.sp,
                        lineHeight = 16.sp,
                        fontWeight = FontWeight.Medium,
                        color = colorScheme.onSurfaceVariant
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                // Si la ciudad está oculta o en blanco y hay error con caché, mostramos el indicador junto a la fecha.
                if (displayMode == WeatherDisplayMode.CACHED_ERROR && !showCity) {
                    OfflineHintIcon(size = 12.dp)
                }
            }
        }

        // Bloque derecho: Clima con ancho máximo controlado para no aplastar el reloj con ciudades largas.
        Row(
            modifier = Modifier.widthIn(max = weatherBlockMaxWidth),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.End
        ) {
            WeatherIconBadge(
                weather = weather,
                displayMode = displayMode,
                isNight = isNight,
                containerSize = if (isLowBar) 36.dp else 42.dp,
                iconSize = if (isLowBar) 20.dp else 23.dp,
                cornerRadius = if (isLowBar) 12.dp else 14.dp
            )

            Spacer(modifier = Modifier.width(10.dp))

            when (displayMode) {
                WeatherDisplayMode.ERROR_NO_CACHE -> {
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = stringResource(R.string.weather_offline),
                            style = TextStyle(
                                fontSize = 12.5.sp,
                                lineHeight = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colorScheme.error
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                WeatherDisplayMode.INITIAL_LOADING -> {
                    Text(
                        text = displayTemp,
                        style = TextStyle(
                            fontSize = 22.sp,
                            lineHeight = 24.sp,
                            fontWeight = FontWeight.Bold,
                            fontFeatureSettings = TabularNumbersFeature,
                            color = colorScheme.onSurface.copy(alpha = 0.50f)
                        ),
                        maxLines = 1
                    )
                }

                WeatherDisplayMode.NORMAL,
                WeatherDisplayMode.CACHED_ERROR -> {
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = displayTemp,
                            style = TextStyle(
                                fontSize = if (isLowBar) 20.sp else 22.sp,
                                lineHeight = if (isLowBar) 22.sp else 24.sp,
                                fontWeight = FontWeight.Bold,
                                fontFeatureSettings = TabularNumbersFeature,
                                color = colorScheme.onSurface
                            ),
                            maxLines = 1
                        )

                        if (showForecastLine && forecastRangeText != null) {
                            Text(
                                text = forecastRangeText,
                                style = TextStyle(
                                    fontSize = 10.5.sp,
                                    lineHeight = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    fontFeatureSettings = TabularNumbersFeature,
                                    color = colorScheme.onSurfaceVariant.copy(alpha = 0.90f)
                                ),
                                maxLines = 1
                            )
                        }

                        if (showCity) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                if (displayMode == WeatherDisplayMode.CACHED_ERROR) {
                                    OfflineHintIcon(size = 11.dp)
                                }
                                Text(
                                    text = weather.city,
                                    style = TextStyle(
                                        fontSize = 11.5.sp,
                                        lineHeight = 14.sp,
                                        fontWeight = FontWeight.Normal,
                                        color = colorScheme.onSurfaceVariant
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ExpandedWeatherClockLayout(
    nowMs: Long,
    use24HourFormat: Boolean,
    locale: Locale,
    dateText: String,
    fullDateText: String = dateText,
    weather: WeatherState,
    displayMode: WeatherDisplayMode,
    displayTemp: String,
    forecastRangeText: String?,
    isNight: Boolean,
    appearance: AppearanceConfig,
    maxWidth: Dp,
    maxHeight: Dp
) {
    val colorScheme = MaterialTheme.colorScheme
    val isNarrow = maxWidth < 215.dp
    val isTall = maxHeight >= 195.dp
    val isCompactExpanded = maxHeight < 215.dp
    val isLargeWidget = maxWidth >= 280.dp && maxHeight >= 180.dp

    val timeSize = when {
        isNarrow -> 32.sp
        isCompactExpanded -> 32.sp
        isTall && maxWidth >= 260.dp -> 42.sp
        else -> 36.sp
    }
    val amPmSize = (timeSize.value * 0.40f).sp
    val timeAnnotated = rememberFormattedTime(
        nowMs = nowMs,
        use24HourFormat = use24HourFormat,
        locale = locale,
        amPmColor = colorScheme.onSurfaceVariant,
        amPmSize = amPmSize
    )

    val outerPadding = if (isNarrow || isCompactExpanded) 12.dp else 14.dp
    val showDetailLines = maxHeight >= 185.dp
    val hasCity = showDetailLines && weather.city.isNotBlank()
    val hasDescription = showDetailLines && weather.description.isNotBlank()
    val fontScale = LocalDensity.current.fontScale
    val showHourlyStrip = shouldShowExpandedHourlyStrip(maxWidth.value, maxHeight.value, fontScale)
    val showDailySummary = shouldShowExpandedDailySummary(maxWidth.value, maxHeight.value, fontScale)
    val sourceDays = remember(weather.days, weather.today, weather.tomorrow) {
        if (weather.days.isNotEmpty()) weather.days else listOfNotNull(weather.today, weather.tomorrow)
    }
    val currentHour24 = remember(nowMs) {
        Calendar.getInstance().apply { timeInMillis = nowMs }.get(Calendar.HOUR_OF_DAY)
    }
    val hourlySlotLimit = resolveExpandedHourlySlotCount(maxWidth.value)
    val upcomingSlots = remember(sourceDays, currentHour24, hourlySlotLimit) {
        buildUpcomingHourlyForecast(sourceDays, currentHour24 = currentHour24, maxSlots = hourlySlotLimit)
    }
    val feelsLikeText = remember(weather.feelsLike) {
        weather.feelsLike.trim().takeIf { it.isNotEmpty() && it != "--" }?.ensureDegreeSymbol()
    }
    val nextRainText = upcomingSlots.firstOrNull()?.chanceOfRain?.takeIf { it.isNotBlank() && it != "--" }

    val isDark = colorScheme.surface.luminance() < 0.5f
    val insetStyle = computeExpandedWeatherInsetStyle(appearance.surfaceStyle, isDark)
    val isGlass = appearance.surfaceStyle != SurfaceStyle.STANDARD
    val insetDividerColor = if (isGlass) {
        Color.White.copy(alpha = if (isDark) 0.16f else 0.28f)
    } else {
        colorScheme.outlineVariant.copy(alpha = 0.40f)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(outerPadding),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Banda superior: en widgets anchos (>= 230dp), Reloj+Fecha a la izquierda y Clima actual a la derecha, cohesionado con sus metadatos
        if (maxWidth >= 230.dp) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = timeAnnotated,
                        style = TextStyle(
                            fontSize = timeSize,
                            lineHeight = (timeSize.value + 1f).sp,
                            letterSpacing = (-1.2).sp,
                            fontWeight = FontWeight.SemiBold,
                            fontFeatureSettings = TabularNumbersFeature,
                            color = colorScheme.onSurface
                        ),
                        maxLines = 1,
                        softWrap = false
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    val wideDateText = if (isLargeWidget) fullDateText else dateText
                    val lastUpdatedLabel = remember(weather.lastUpdatedMs, use24HourFormat) {
                        formatWeatherLastUpdatedLabel(weather.lastUpdatedMs, use24HourFormat)
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Text(
                            text = wideDateText,
                            style = TextStyle(
                                fontSize = 13.sp,
                                lineHeight = 16.sp,
                                fontWeight = FontWeight.Medium,
                                color = colorScheme.onSurfaceVariant
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (displayMode == WeatherDisplayMode.CACHED_ERROR && !hasCity) {
                            OfflineHintIcon(size = 12.dp)
                        }
                    }
                    if (hasCity || (isLargeWidget && lastUpdatedLabel != null)) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            if (displayMode == WeatherDisplayMode.CACHED_ERROR) {
                                OfflineHintIcon(size = 11.dp)
                            }
                            val cityAndUpdated = buildList {
                                if (hasCity) add(weather.city)
                                if (isLargeWidget && lastUpdatedLabel != null) add(lastUpdatedLabel)
                            }.joinToString(" • ")
                            Text(
                                text = cityAndUpdated,
                                style = TextStyle(
                                    fontSize = 11.5.sp,
                                    lineHeight = 14.sp,
                                    color = colorScheme.onSurfaceVariant
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(start = 8.dp)
                ) {
                    WeatherIconBadge(
                        weather = weather,
                        displayMode = displayMode,
                        isNight = isNight,
                        containerSize = if (isCompactExpanded) 38.dp else 44.dp,
                        iconSize = if (isCompactExpanded) 21.dp else 24.dp,
                        cornerRadius = 14.dp
                    )
                    Column(horizontalAlignment = Alignment.End) {
                        when (displayMode) {
                            WeatherDisplayMode.ERROR_NO_CACHE -> {
                                Text(
                                    text = stringResource(R.string.weather_offline),
                                    style = TextStyle(
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = colorScheme.error
                                    ),
                                    maxLines = 1
                                )
                            }
                            WeatherDisplayMode.INITIAL_LOADING -> {
                                Text(
                                    text = displayTemp,
                                    style = TextStyle(
                                        fontSize = 22.sp,
                                        fontWeight = FontWeight.Bold,
                                        fontFeatureSettings = TabularNumbersFeature,
                                        color = colorScheme.onSurface.copy(alpha = 0.50f)
                                    ),
                                    maxLines = 1
                                )
                            }
                            WeatherDisplayMode.NORMAL,
                            WeatherDisplayMode.CACHED_ERROR -> {
                                Text(
                                    text = displayTemp,
                                    style = TextStyle(
                                        fontSize = 24.sp,
                                        lineHeight = 26.sp,
                                        fontWeight = FontWeight.Bold,
                                        fontFeatureSettings = TabularNumbersFeature,
                                        color = colorScheme.onSurface
                                    ),
                                    maxLines = 1
                                )
                                if (forecastRangeText != null) {
                                    Text(
                                        text = forecastRangeText,
                                        style = TextStyle(
                                            fontSize = 11.sp,
                                            lineHeight = 14.sp,
                                            fontWeight = FontWeight.Medium,
                                            fontFeatureSettings = TabularNumbersFeature,
                                            color = colorScheme.onSurfaceVariant
                                        ),
                                        maxLines = 1
                                    )
                                }
                                if (hasDescription && !isLargeWidget) {
                                    Text(
                                        text = weather.description,
                                        style = TextStyle(
                                            fontSize = 11.sp,
                                            lineHeight = 14.sp,
                                            color = colorScheme.onSurface.copy(alpha = 0.88f)
                                        ),
                                        maxLines = 2,
                                        textAlign = TextAlign.End,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.widthIn(max = (maxWidth * 0.48f).coerceAtLeast(160.dp))
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (showDetailLines &&
                (displayMode == WeatherDisplayMode.NORMAL || displayMode == WeatherDisplayMode.CACHED_ERROR) &&
                ((isLargeWidget && hasDescription) || feelsLikeText != null || nextRainText != null || weather.humidity != "--" || weather.wind != "--")
            ) {
                val feelsLabel = feelsLikeText?.let { stringResource(R.string.weather_feels_short, it) }
                val rainLabel = nextRainText?.let { stringResource(R.string.weather_rain_short, it) }
                val metaParts = buildList {
                    if (isLargeWidget && hasDescription) add(weather.description)
                    if (feelsLabel != null) add(feelsLabel)
                    if (rainLabel != null) add(rainLabel)
                    if (weather.humidity != "--") add("Hum. ${weather.humidity}")
                    if (maxWidth >= 300.dp && weather.wind != "--") add(weather.wind)
                }
                if (maxWidth >= 340.dp && metaParts.size >= 2) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        metaParts.forEach { part ->
                            Text(
                                text = part,
                                style = TextStyle(
                                    fontSize = 11.sp,
                                    lineHeight = 14.sp,
                                    fontFeatureSettings = TabularNumbersFeature,
                                    color = colorScheme.onSurfaceVariant.copy(alpha = 0.90f)
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                } else {
                    Text(
                        text = metaParts.joinToString(" • "),
                        style = TextStyle(
                            fontSize = 11.sp,
                            lineHeight = 14.sp,
                            fontFeatureSettings = TabularNumbersFeature,
                            color = colorScheme.onSurfaceVariant.copy(alpha = 0.90f)
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            }

            if (showHourlyStrip &&
                (displayMode == WeatherDisplayMode.NORMAL || displayMode == WeatherDisplayMode.CACHED_ERROR) &&
                upcomingSlots.isNotEmpty()
            ) {
                HorizontalDivider(color = insetDividerColor)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    ExpandedHourlyStrip(
                        slots = upcomingSlots,
                        use24HourFormat = use24HourFormat,
                        showCurve = maxHeight >= 255.dp,
                        curveHeight = if (maxHeight >= 310.dp) 54.dp else 24.dp,
                        isLargeWidget = isLargeWidget,
                        sunrise = weather.today?.sunrise.orEmpty(),
                        sunset = weather.today?.sunset.orEmpty()
                    )
                }
            }

            if (showDailySummary &&
                (displayMode == WeatherDisplayMode.NORMAL || displayMode == WeatherDisplayMode.CACHED_ERROR) &&
                sourceDays.size > 1
            ) {
                val dailyFontSp = if (isLargeWidget) 12.sp else 10.5.sp
                val dailyIconSize = if (isLargeWidget) 16.dp else 13.dp
                HorizontalDivider(color = insetDividerColor)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    sourceDays.take(3).forEachIndexed { idx, day ->
                        Row(
                            modifier = Modifier.weight(1f),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = formatShortDayLabel(day.label, day.date, isFirst = idx == 0),
                                style = TextStyle(
                                    fontSize = dailyFontSp,
                                    fontWeight = if (idx == 0) FontWeight.SemiBold else FontWeight.Medium,
                                    color = colorScheme.onSurfaceVariant
                                ),
                                maxLines = 1
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            val repCode = day.hourly.getOrNull(day.hourly.size / 2)?.weatherCode
                                ?: day.hourly.firstOrNull()?.weatherCode
                                ?: 113
                            Icon(
                                imageVector = weatherIconForCode(repCode),
                                contentDescription = null,
                                tint = colorScheme.primary,
                                modifier = Modifier.size(dailyIconSize)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "${day.maxTemp.substringBefore("°")}°/${day.minTemp.substringBefore("°")}°",
                                style = TextStyle(
                                    fontSize = dailyFontSp,
                                    fontFeatureSettings = TabularNumbersFeature,
                                    color = colorScheme.onSurface
                                ),
                                maxLines = 1
                            )
                        }
                    }
                }
            }
            return
        }

        // Banda superior para widgets angostos (< 230dp, ej. 2×2): reloj arriba y clima abajo sin tapar el fondo glass
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = timeAnnotated,
                style = TextStyle(
                    fontSize = timeSize,
                    lineHeight = (timeSize.value + 1f).sp,
                    letterSpacing = (-1.2).sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFeatureSettings = TabularNumbersFeature,
                    color = colorScheme.onSurface
                ),
                maxLines = 1,
                softWrap = false
            )
            Spacer(modifier = Modifier.height(3.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Text(
                    text = dateText,
                    style = TextStyle(
                        fontSize = if (isNarrow) 12.5.sp else 13.5.sp,
                        lineHeight = 17.sp,
                        fontWeight = FontWeight.Medium,
                        color = colorScheme.onSurfaceVariant
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (displayMode == WeatherDisplayMode.CACHED_ERROR && !hasCity) {
                    OfflineHintIcon(size = 12.dp)
                }
            }
        }

        Spacer(modifier = Modifier.height(if (isCompactExpanded) 6.dp else 10.dp))

        val insetBaseColor = if (appearance.surfaceStyle == SurfaceStyle.STANDARD) {
            colorScheme.surfaceContainerHighest
        } else if (isDark) {
            Color.White
        } else {
            colorScheme.surface
        }
        val insetBorderColor = if (appearance.surfaceStyle == SurfaceStyle.STANDARD) {
            colorScheme.outlineVariant
        } else if (isDark) {
            Color.White
        } else {
            colorScheme.onSurface
        }
        val narrowInsetAlpha = if (isGlass) {
            (insetStyle.backgroundAlpha * (appearance.widgetOpacityPercent.coerceIn(15, 100) / 100f)).coerceIn(0.06f, 0.30f)
        } else {
            insetStyle.backgroundAlpha
        }
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = insetBaseColor.copy(alpha = narrowInsetAlpha),
            border = BorderStroke(1.dp, insetBorderColor.copy(alpha = insetStyle.borderAlpha)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        horizontal = if (isNarrow) 10.dp else 12.dp,
                        vertical = if (isCompactExpanded) 6.dp else 10.dp
                    ),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(if (isNarrow) 10.dp else 12.dp)
            ) {
                WeatherIconBadge(
                    weather = weather,
                    displayMode = displayMode,
                    isNight = isNight,
                    containerSize = when {
                        isCompactExpanded -> 38.dp
                        isNarrow -> 40.dp
                        else -> 46.dp
                    },
                    iconSize = when {
                        isCompactExpanded -> 21.dp
                        isNarrow -> 22.dp
                        else -> 26.dp
                    },
                    cornerRadius = if (isNarrow || isCompactExpanded) 12.dp else 15.dp
                )

                when (displayMode) {
                    WeatherDisplayMode.ERROR_NO_CACHE -> {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.Center
                        ) {
                            Text(
                                text = stringResource(R.string.weather_offline),
                                style = TextStyle(
                                    fontSize = 14.sp,
                                    lineHeight = 17.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colorScheme.error
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (!isNarrow) {
                                Text(
                                    text = stringResource(R.string.weather_tap_to_refresh),
                                    style = TextStyle(
                                        fontSize = 11.5.sp,
                                        lineHeight = 14.sp,
                                        color = colorScheme.onSurfaceVariant
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    WeatherDisplayMode.INITIAL_LOADING -> {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.Center
                        ) {
                            Text(
                                text = displayTemp,
                                style = TextStyle(
                                    fontSize = 22.sp,
                                    lineHeight = 25.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFeatureSettings = TabularNumbersFeature,
                                    color = colorScheme.onSurface.copy(alpha = 0.50f)
                                ),
                                maxLines = 1
                            )
                            Text(
                                text = stringResource(R.string.weather_updating),
                                style = TextStyle(
                                    fontSize = 11.5.sp,
                                    lineHeight = 14.sp,
                                    color = colorScheme.onSurfaceVariant.copy(alpha = 0.78f)
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    WeatherDisplayMode.NORMAL,
                    WeatherDisplayMode.CACHED_ERROR -> {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.Center
                        ) {
                            Row(
                                verticalAlignment = Alignment.Bottom,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = displayTemp,
                                    style = TextStyle(
                                        fontSize = if (isNarrow) 22.sp else 25.sp,
                                        lineHeight = if (isNarrow) 24.sp else 27.sp,
                                        fontWeight = FontWeight.Bold,
                                        fontFeatureSettings = TabularNumbersFeature,
                                        color = colorScheme.onSurface
                                    ),
                                    maxLines = 1
                                )
                                if (forecastRangeText != null && !isNarrow) {
                                    Text(
                                        text = forecastRangeText,
                                        style = TextStyle(
                                            fontSize = 11.5.sp,
                                            lineHeight = 16.sp,
                                            fontWeight = FontWeight.Medium,
                                            fontFeatureSettings = TabularNumbersFeature,
                                            color = colorScheme.onSurfaceVariant
                                        ),
                                        maxLines = 1,
                                        modifier = Modifier.padding(bottom = 2.dp)
                                    )
                                }
                            }

                            if (forecastRangeText != null && isNarrow) {
                                Text(
                                    text = forecastRangeText,
                                    style = TextStyle(
                                        fontSize = 10.5.sp,
                                        lineHeight = 13.sp,
                                        fontWeight = FontWeight.Medium,
                                        fontFeatureSettings = TabularNumbersFeature,
                                        color = colorScheme.onSurfaceVariant
                                    ),
                                    maxLines = 1
                                )
                            }

                            if (hasDescription) {
                                Text(
                                    text = weather.description,
                                    style = TextStyle(
                                        fontSize = 12.sp,
                                        lineHeight = 15.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = colorScheme.onSurface.copy(alpha = 0.88f)
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            if (hasCity) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    if (displayMode == WeatherDisplayMode.CACHED_ERROR) {
                                        OfflineHintIcon(size = 11.dp)
                                    }
                                    Text(
                                        text = weather.city,
                                        style = TextStyle(
                                            fontSize = 11.5.sp,
                                            lineHeight = 14.sp,
                                            color = colorScheme.onSurfaceVariant
                                        ),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                }
                            }
                            if (showDetailLines && !isNarrow && (feelsLikeText != null || nextRainText != null)) {
                                val feelsLabel = feelsLikeText?.let { stringResource(R.string.weather_feels_short, it) }
                                val rainLabel = nextRainText?.let { stringResource(R.string.weather_rain_short, it) }
                                val extraMeta = buildList {
                                    if (feelsLabel != null) add(feelsLabel)
                                    if (rainLabel != null) add(rainLabel)
                                }.joinToString(" • ")
                                Text(
                                    text = extraMeta,
                                    style = TextStyle(
                                        fontSize = 11.sp,
                                        lineHeight = 13.5.sp,
                                        fontFeatureSettings = TabularNumbersFeature,
                                        color = colorScheme.onSurfaceVariant.copy(alpha = 0.88f)
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
            if (showHourlyStrip &&
                (displayMode == WeatherDisplayMode.NORMAL || displayMode == WeatherDisplayMode.CACHED_ERROR) &&
                upcomingSlots.isNotEmpty()
            ) {
                HorizontalDivider(color = insetBorderColor.copy(alpha = (insetStyle.borderAlpha * 0.7f).coerceIn(0.10f, 0.35f)))
                ExpandedHourlyStrip(
                    slots = upcomingSlots,
                    use24HourFormat = use24HourFormat,
                    showCurve = maxHeight >= 265.dp,
                    sunrise = weather.today?.sunrise.orEmpty(),
                    sunset = weather.today?.sunset.orEmpty()
                )
            }
            }
        }
    }
}

@Composable
private fun ExpandedHourlyStrip(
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
                            fontFeatureSettings = TabularNumbersFeature,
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
                            fontFeatureSettings = TabularNumbersFeature,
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
                            fontFeatureSettings = TabularNumbersFeature,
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
private fun WeatherIconBadge(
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
private fun OfflineHintIcon(size: Dp) {
    Icon(
        imageVector = Icons.Rounded.WifiOff,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
        modifier = Modifier.size(size)
    )
}

@Composable
private fun rememberFormattedTime(
    nowMs: Long,
    use24HourFormat: Boolean,
    locale: Locale,
    amPmColor: Color,
    amPmSize: TextUnit
): AnnotatedString {
    val timeFormatter = remember(use24HourFormat, locale) {
        if (use24HourFormat) SimpleDateFormat("HH:mm", locale) else null
    }
    val amPmFormatter = remember(use24HourFormat) {
        if (use24HourFormat) null else SimpleDateFormat("a", Locale.US)
    }
    return remember(nowMs, timeFormatter, amPmFormatter, locale, amPmColor, amPmSize) {
        val date = Date(nowMs)
        if (timeFormatter != null) {
            AnnotatedString(timeFormatter.format(date))
        } else {
            val hourMin = formatTwelveHourClockPart(nowMs, locale)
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

private fun String.ensureDegreeSymbol(): String = formatTemperatureDisplay(this)

private fun formatTempRange(minTemp: String, maxTemp: String): String? {
    val cleanMin = minTemp.ensureDegreeSymbol()
    val cleanMax = maxTemp.ensureDegreeSymbol()
    if (cleanMin.isEmpty() && cleanMax.isEmpty()) return null
    return when {
        cleanMin.isNotEmpty() && cleanMax.isNotEmpty() -> "↓$cleanMin ↑$cleanMax"
        cleanMin.isNotEmpty() -> "↓$cleanMin"
        else -> "↑$cleanMax"
    }
}

private fun buildAccessibilitySummary(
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
