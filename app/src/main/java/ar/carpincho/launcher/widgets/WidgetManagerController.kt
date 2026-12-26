/**
 * Qué hace: Controlador de widgets nativos (listado agrupado, cálculo canónico de spans, bind, configure, options y limpieza).
 * Cómo se usa: MainActivity conecta startListening/stopListening y los launchers de BIND/CONFIGURE; UI usa DTOs inmutables.
 */
package ar.carpincho.launcher.widgets

import android.app.ActivityOptions
import android.os.Build
import android.app.Activity
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentCallbacks2
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Bundle
import android.util.Log
import android.util.SizeF
import android.view.ViewGroup
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.createBitmap
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.ceil

@Immutable
data class WidgetProviderOption(
    val providerComponent: String,
    val appPackage: String,
    val appLabel: String,
    val widgetLabel: String,
    val defaultColSpan: Int,
    val defaultRowSpan: Int,
    val minColSpan: Int,
    val minRowSpan: Int,
    val maxColSpan: Int,
    val maxRowSpan: Int,
    val needsConfiguration: Boolean
)

@Immutable
data class WidgetAppGroup(
    val packageName: String,
    val appLabel: String,
    val widgets: ImmutableList<WidgetProviderOption>
)

data class WidgetProviderMetadata(
    val providerComponent: String,
    val appPackage: String,
    val appLabel: String,
    val widgetLabel: String,
    val minWidthDp: Int,
    val minHeightDp: Int,
    val targetCellWidth: Int,
    val targetCellHeight: Int,
    val resizeMode: Int,
    val minResizeWidthDp: Int,
    val minResizeHeightDp: Int,
    val maxResizeWidthDp: Int,
    val maxResizeHeightDp: Int,
    val needsConfiguration: Boolean,
    val supportsTargetCellAndMaxResize: Boolean
)

sealed interface PendingWidgetStep {
    data class ReadyToPlace(
        val appWidgetId: Int,
        val option: WidgetProviderOption,
        val colSpan: Int,
        val rowSpan: Int,
        val targetPageIndex: Int
    ) : PendingWidgetStep

    data class NeedsBindPermission(
        val appWidgetId: Int,
        val option: WidgetProviderOption,
        val colSpan: Int,
        val rowSpan: Int,
        val targetPageIndex: Int,
        val bindIntent: Intent
    ) : PendingWidgetStep

    data class NeedsConfiguration(
        val appWidgetId: Int,
        val option: WidgetProviderOption,
        val colSpan: Int,
        val rowSpan: Int,
        val targetPageIndex: Int,
        val configureIntent: Intent
    ) : PendingWidgetStep
}

private fun dpToCells(dp: Int, cellDp: Float): Int {
    if (dp <= 0) return 1
    return ceil(dp / cellDp).toInt().coerceAtLeast(1)
}

/**
 * Constructor canónico único de WidgetProviderOption compartido entre el picker y la restauración de estado.
 */
fun buildWidgetProviderOption(
    meta: WidgetProviderMetadata,
    gridCols: Int,
    gridRows: Int,
    cellWidthDp: Float,
    cellHeightDp: Float
): WidgetProviderOption {
    val safeGridCols = gridCols.coerceAtLeast(1)
    val safeGridRows = gridRows.coerceAtLeast(1)
    val safeCellW = cellWidthDp.coerceAtLeast(56f)
    val safeCellH = cellHeightDp.coerceAtLeast(56f)

    val defaultCols = if (meta.supportsTargetCellAndMaxResize && meta.targetCellWidth > 0) {
        meta.targetCellWidth
    } else {
        dpToCells(meta.minWidthDp, safeCellW)
    }.coerceIn(1, safeGridCols)

    val defaultRows = if (meta.supportsTargetCellAndMaxResize && meta.targetCellHeight > 0) {
        meta.targetCellHeight
    } else {
        dpToCells(meta.minHeightDp, safeCellH)
    }.coerceIn(1, safeGridRows)

    val canResizeH = (meta.resizeMode and AppWidgetProviderInfo.RESIZE_HORIZONTAL) != 0
    val canResizeV = (meta.resizeMode and AppWidgetProviderInfo.RESIZE_VERTICAL) != 0

    val minCols = if (canResizeH && meta.minResizeWidthDp > 0) {
        dpToCells(meta.minResizeWidthDp, safeCellW).coerceIn(1, defaultCols)
    } else {
        defaultCols
    }
    val minRows = if (canResizeV && meta.minResizeHeightDp > 0) {
        dpToCells(meta.minResizeHeightDp, safeCellH).coerceIn(1, defaultRows)
    } else {
        defaultRows
    }
    val maxCols = if (canResizeH) {
        if (meta.supportsTargetCellAndMaxResize && meta.maxResizeWidthDp > 0) {
            dpToCells(meta.maxResizeWidthDp, safeCellW).coerceIn(defaultCols, safeGridCols)
        } else {
            safeGridCols
        }
    } else {
        defaultCols
    }
    val maxRows = if (canResizeV) {
        if (meta.supportsTargetCellAndMaxResize && meta.maxResizeHeightDp > 0) {
            dpToCells(meta.maxResizeHeightDp, safeCellH).coerceIn(defaultRows, safeGridRows)
        } else {
            safeGridRows
        }
    } else {
        defaultRows
    }

    return WidgetProviderOption(
        providerComponent = meta.providerComponent,
        appPackage = meta.appPackage,
        appLabel = meta.appLabel,
        widgetLabel = meta.widgetLabel,
        defaultColSpan = defaultCols,
        defaultRowSpan = defaultRows,
        minColSpan = minCols,
        minRowSpan = minRows,
        maxColSpan = maxCols,
        maxRowSpan = maxRows,
        needsConfiguration = meta.needsConfiguration
    )
}

interface WidgetPlatformBridge {
    fun startListening(): Boolean
    fun stopListening()
    fun hasProvider(appWidgetId: Int): Boolean
    fun canConfigure(appWidgetId: Int): Boolean = false
    fun createHostView(activityContext: Context, appWidgetId: Int, onLongPress: () -> Unit): LauncherAppWidgetHostView? = null
    fun allocateAppWidgetId(): Int
    fun bindAppWidgetIdIfAllowed(appWidgetId: Int, providerComponent: String): Boolean
    fun deleteAppWidgetId(appWidgetId: Int)
    fun updateAppWidgetOptions(
        appWidgetId: Int,
        minWidthDp: Int,
        maxWidthDp: Int,
        minHeightDp: Int,
        maxHeightDp: Int
    ): Boolean

    fun startConfigureActivity(activity: Activity, appWidgetId: Int, requestCode: Int): Boolean = false
    fun loadInstalledProviders(): List<WidgetProviderMetadata>
    fun findInstalledProvider(providerComponent: String): WidgetProviderMetadata?
    suspend fun loadPreviewBitmap(providerComponent: String): ImageBitmap? = null
}

private class AndroidWidgetPlatformBridge(context: Context) : WidgetPlatformBridge {
    private val appContext = context.applicationContext
    private val appWidgetManager: AppWidgetManager = AppWidgetManager.getInstance(appContext)
    private val host = LauncherAppWidgetHost(appContext)
    @Volatile
    private var cachedProviderInfoByComponent: Map<String, AppWidgetProviderInfo> = emptyMap()

    override fun startListening(): Boolean =
        runCatching {
            host.startListening()
            true
        }.onFailure {
            Log.w(TAG, "No se pudo iniciar AppWidgetHost.startListening", it)
        }.getOrDefault(false)

    override fun stopListening() {
        runCatching { host.stopListening() }
            .onFailure { Log.w(TAG, "No se pudo detener AppWidgetHost.stopListening", it) }
    }

    override fun hasProvider(appWidgetId: Int): Boolean =
        runCatching { appWidgetManager.getAppWidgetInfo(appWidgetId) != null }.getOrDefault(false)

    override fun canConfigure(appWidgetId: Int): Boolean {
        val info = runCatching { appWidgetManager.getAppWidgetInfo(appWidgetId) }.getOrNull() ?: return false
        if (info.configure == null) return false
        return (info.widgetFeatures and AppWidgetProviderInfo.WIDGET_FEATURE_RECONFIGURABLE) != 0
    }

    override fun createHostView(
        activityContext: Context,
        appWidgetId: Int,
        onLongPress: () -> Unit
    ): LauncherAppWidgetHostView? {
        val info = runCatching { appWidgetManager.getAppWidgetInfo(appWidgetId) }.getOrNull() ?: return null
        return runCatching {
            (host.createView(activityContext, appWidgetId, info) as LauncherAppWidgetHostView).apply {
                setAppWidget(appWidgetId, info)
                onLongPressWidget = onLongPress
            }
        }.onFailure {
            Log.w(TAG, "No se pudo crear host view para appWidgetId=$appWidgetId", it)
        }.getOrNull()
    }

    override fun allocateAppWidgetId(): Int = host.allocateAppWidgetId()

    override fun bindAppWidgetIdIfAllowed(appWidgetId: Int, providerComponent: String): Boolean {
        val component = ComponentName.unflattenFromString(providerComponent) ?: return false
        return runCatching { appWidgetManager.bindAppWidgetIdIfAllowed(appWidgetId, component) }
            .onFailure { Log.w(TAG, "Error en bindAppWidgetIdIfAllowed para $providerComponent", it) }
            .getOrDefault(false)
    }

    override fun deleteAppWidgetId(appWidgetId: Int) {
        runCatching { host.deleteAppWidgetId(appWidgetId) }
            .onFailure { Log.w(TAG, "Error al borrar appWidgetId=$appWidgetId", it) }
    }

    override fun updateAppWidgetOptions(
        appWidgetId: Int,
        minWidthDp: Int,
        maxWidthDp: Int,
        minHeightDp: Int,
        maxHeightDp: Int
    ): Boolean {
        val options = Bundle().apply {
            putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, minWidthDp)
            putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, maxWidthDp)
            putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, minHeightDp)
            putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, maxHeightDp)
            putParcelableArrayList(
                AppWidgetManager.OPTION_APPWIDGET_SIZES,
                arrayListOf(SizeF(maxWidthDp.toFloat(), maxHeightDp.toFloat()))
            )
        }
        return runCatching {
            appWidgetManager.updateAppWidgetOptions(appWidgetId, options)
            true
        }.onFailure {
            Log.w(TAG, "No se pudieron actualizar opciones de tamaño para appWidgetId=$appWidgetId", it)
        }.getOrDefault(false)
    }

    // Desde Android 14 el sistema solo abre la configuración si el launcher presta su permiso de lanzamiento;
    // sin esto queda bloqueada (BAL_BLOCK) y el widget se descarta como cancelado
    private fun configureLaunchOptions(): Bundle? =
        resolveConfigureLaunchStartMode(Build.VERSION.SDK_INT)?.let { mode ->
            ActivityOptions.makeBasic().setPendingIntentBackgroundActivityStartMode(mode).toBundle()
        }

    override fun startConfigureActivity(activity: Activity, appWidgetId: Int, requestCode: Int): Boolean {
        return runCatching {
            host.startAppWidgetConfigureActivityForResult(activity, appWidgetId, 0, requestCode, configureLaunchOptions())
            true
        }.onFailure {
            Log.w(TAG, "No se pudo lanzar configuración de widget appWidgetId=$appWidgetId", it)
        }.getOrDefault(false)
    }

    override fun loadInstalledProviders(): List<WidgetProviderMetadata> {
        val providers = runCatching { appWidgetManager.installedProviders }.getOrDefault(emptyList())
        cachedProviderInfoByComponent = providers.mapNotNull { info ->
            val key = info.provider?.flattenToString() ?: return@mapNotNull null
            key to info
        }.toMap()
        return providers.mapNotNull(::toMetadata)
    }

    private fun resolveProviderInfo(providerComponent: String): AppWidgetProviderInfo? {
        cachedProviderInfoByComponent[providerComponent]?.let { return it }
        val providers = runCatching { appWidgetManager.installedProviders }.getOrDefault(emptyList())
        cachedProviderInfoByComponent = providers.mapNotNull { info ->
            val key = info.provider?.flattenToString() ?: return@mapNotNull null
            key to info
        }.toMap()
        return cachedProviderInfoByComponent[providerComponent]
    }

    override fun findInstalledProvider(providerComponent: String): WidgetProviderMetadata? {
        val info = resolveProviderInfo(providerComponent) ?: return null
        return toMetadata(info)
    }

    override suspend fun loadPreviewBitmap(providerComponent: String): ImageBitmap? = withContext(Dispatchers.Default) {
        val info = resolveProviderInfo(providerComponent) ?: return@withContext null
        val density = appContext.resources.displayMetrics.densityDpi
        val drawable = runCatching {
            info.loadPreviewImage(appContext, density) ?: info.loadIcon(appContext, density)
        }.getOrNull() ?: return@withContext null

        val width = drawable.intrinsicWidth.takeIf { it > 0 }?.coerceAtMost(480) ?: 240
        val height = drawable.intrinsicHeight.takeIf { it > 0 }?.coerceAtMost(320) ?: 180
        val bmp = createBitmap(width, height)
        val canvas = Canvas(bmp)
        drawable.setBounds(0, 0, width, height)
        drawable.draw(canvas)
        bmp.asImageBitmap()
    }

    private fun toMetadata(info: AppWidgetProviderInfo): WidgetProviderMetadata? {
        val providerComp = info.provider ?: return null
        val pm = appContext.packageManager
        val pkg = providerComp.packageName
        val appLabel = runCatching {
            val appInfo = pm.getApplicationInfo(pkg, 0)
            pm.getApplicationLabel(appInfo).toString().trim().ifEmpty { pkg }
        }.getOrDefault(pkg)
        val widgetLabel = runCatching {
            info.loadLabel(pm).toString().trim().ifEmpty { providerComp.shortClassName }
        }.getOrDefault(providerComp.shortClassName)

        return WidgetProviderMetadata(
            providerComponent = providerComp.flattenToString(),
            appPackage = pkg,
            appLabel = appLabel,
            widgetLabel = widgetLabel,
            minWidthDp = info.minWidth,
            minHeightDp = info.minHeight,
            targetCellWidth = info.targetCellWidth,
            targetCellHeight = info.targetCellHeight,
            resizeMode = info.resizeMode,
            minResizeWidthDp = info.minResizeWidth,
            minResizeHeightDp = info.minResizeHeight,
            maxResizeWidthDp = info.maxResizeWidth,
            maxResizeHeightDp = info.maxResizeHeight,
            needsConfiguration = info.configure != null,
            supportsTargetCellAndMaxResize = true
        )
    }

    companion object {
        private const val TAG = "WidgetManagerController"
    }
}

interface WidgetHostBridge {
    fun hasProvider(appWidgetId: Int): Boolean
    fun canConfigure(appWidgetId: Int): Boolean = false
    fun createHostView(activityContext: Context, appWidgetId: Int, onLongPress: () -> Unit): LauncherAppWidgetHostView?
    fun detachHostView(appWidgetId: Int, view: LauncherAppWidgetHostView)
    fun updateWidgetSizeOptions(appWidgetId: Int, widthDp: Int, heightDp: Int): Boolean
}

class WidgetManagerController internal constructor(
    private val bridge: WidgetPlatformBridge
) : WidgetHostBridge {
    constructor(context: Context) : this(AndroidWidgetPlatformBridge(context))

    private val activeViews = mutableMapOf<Int, LauncherAppWidgetHostView>()
    private val lastSentSizeByWidgetId = mutableMapOf<Int, Pair<Int, Int>>()
    private val previewCache = object : LinkedHashMap<String, ImageBitmap>(24, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ImageBitmap>?): Boolean =
            size > MAX_PREVIEW_CACHE_ENTRIES
    }
    private var listenerCount = 0
    val isListeningActive: Boolean
        @Synchronized get() = listenerCount > 0

    @Synchronized
    fun startListening(): Boolean {
        if (listenerCount > 0) {
            listenerCount++
            return true
        }
        val started = bridge.startListening()
        if (started) {
            listenerCount = 1
        }
        return started
    }

    @Synchronized
    fun stopListening() {
        if (listenerCount <= 0) return
        listenerCount--
        if (listenerCount == 0) {
            bridge.stopListening()
        }
    }

    override fun hasProvider(appWidgetId: Int): Boolean = bridge.hasProvider(appWidgetId)

    override fun canConfigure(appWidgetId: Int): Boolean = bridge.canConfigure(appWidgetId)

    override fun createHostView(
        activityContext: Context,
        appWidgetId: Int,
        onLongPress: () -> Unit
    ): LauncherAppWidgetHostView? {
        val existing = activeViews[appWidgetId]
        if (existing != null && existing.parent == null && existing.context === activityContext) {
            existing.onLongPressWidget = onLongPress
            return existing
        }
        val created = bridge.createHostView(activityContext, appWidgetId, onLongPress) ?: return null
        activeViews[appWidgetId] = created
        return created
    }

    override fun detachHostView(appWidgetId: Int, view: LauncherAppWidgetHostView) {
        view.onLongPressWidget = null
        if (activeViews[appWidgetId] === view) {
            activeViews.remove(appWidgetId)
        }
        (view.parent as? ViewGroup)?.removeView(view)
    }

    override fun updateWidgetSizeOptions(appWidgetId: Int, widthDp: Int, heightDp: Int): Boolean {
        if (widthDp <= 0 || heightDp <= 0) return false
        val sizeKey = widthDp to heightDp
        if (lastSentSizeByWidgetId[appWidgetId] == sizeKey) return true
        val minW = (widthDp * 0.9f).toInt().coerceAtLeast(40)
        val minH = (heightDp * 0.9f).toInt().coerceAtLeast(40)
        val ok = bridge.updateAppWidgetOptions(
            appWidgetId = appWidgetId,
            minWidthDp = minW,
            maxWidthDp = widthDp,
            minHeightDp = minH,
            maxHeightDp = heightDp
        )
        if (ok) {
            lastSentSizeByWidgetId[appWidgetId] = sizeKey
        }
        return ok
    }

    fun deleteWidgetId(appWidgetId: Int) {
        activeViews.remove(appWidgetId)?.let { view ->
            view.onLongPressWidget = null
            (view.parent as? ViewGroup)?.removeView(view)
        }
        lastSentSizeByWidgetId.remove(appWidgetId)
        bridge.deleteAppWidgetId(appWidgetId)
    }

    fun releaseCachedViews() {
        activeViews.values.forEach { view ->
            view.onLongPressWidget = null
            (view.parent as? ViewGroup)?.removeView(view)
        }
        activeViews.clear()
        lastSentSizeByWidgetId.clear()
    }

    suspend fun loadGroupedProviders(
        gridCols: Int,
        gridRows: Int,
        cellWidthDp: Float,
        cellHeightDp: Float
    ): List<WidgetAppGroup> = withContext(Dispatchers.IO) {
        bridge.loadInstalledProviders()
            .map { meta ->
                buildWidgetProviderOption(
                    meta = meta,
                    gridCols = gridCols,
                    gridRows = gridRows,
                    cellWidthDp = cellWidthDp,
                    cellHeightDp = cellHeightDp
                )
            }
            .groupBy { it.appPackage }
            .map { (pkg, list) ->
                WidgetAppGroup(
                    packageName = pkg,
                    appLabel = list.first().appLabel,
                    widgets = list.sortedBy { it.widgetLabel.lowercase() }.toImmutableList()
                )
            }
            .sortedBy { it.appLabel.lowercase() }
    }

    suspend fun loadPreviewBitmap(providerComponent: String): ImageBitmap? {
        synchronized(previewCache) {
            previewCache[providerComponent]?.let { return it }
        }
        val loaded = bridge.loadPreviewBitmap(providerComponent) ?: return null
        synchronized(previewCache) {
            previewCache[providerComponent] = loaded
        }
        return loaded
    }

    fun onTrimMemory(level: Int) {
        if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) {
            synchronized(previewCache) {
                previewCache.clear()
            }
        }
    }

    fun beginAddWidget(
        option: WidgetProviderOption,
        colSpan: Int,
        rowSpan: Int,
        targetPageIndex: Int
    ): PendingWidgetStep {
        val appWidgetId = bridge.allocateAppWidgetId()
        val bound = bridge.bindAppWidgetIdIfAllowed(appWidgetId, option.providerComponent)

        if (!bound) {
            val component = ComponentName.unflattenFromString(option.providerComponent)
            val intent = Intent(AppWidgetManager.ACTION_APPWIDGET_BIND).apply {
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, component)
            }
            return PendingWidgetStep.NeedsBindPermission(
                appWidgetId = appWidgetId,
                option = option,
                colSpan = colSpan,
                rowSpan = rowSpan,
                targetPageIndex = targetPageIndex,
                bindIntent = intent
            )
        }
        return checkConfigurationStep(appWidgetId, option, colSpan, rowSpan, targetPageIndex)
    }

    fun checkConfigurationStep(
        appWidgetId: Int,
        option: WidgetProviderOption,
        colSpan: Int,
        rowSpan: Int,
        targetPageIndex: Int
    ): PendingWidgetStep {
        if (option.needsConfiguration) {
            return PendingWidgetStep.NeedsConfiguration(
                appWidgetId = appWidgetId,
                option = option,
                colSpan = colSpan,
                rowSpan = rowSpan,
                targetPageIndex = targetPageIndex,
                configureIntent = Intent()
            )
        }
        return PendingWidgetStep.ReadyToPlace(appWidgetId, option, colSpan, rowSpan, targetPageIndex)
    }

    /**
     * Lanza la actividad de configuración oficial mediante AppWidgetHost para soportar proveedores no exportados.
     */
    fun launchConfigureActivity(activity: Activity, appWidgetId: Int, requestCode: Int): Boolean =
        bridge.startConfigureActivity(activity, appWidgetId, requestCode)

    fun findProviderOption(
        providerComponent: String,
        gridCols: Int,
        gridRows: Int,
        cellWidthDp: Float = DEFAULT_CELL_WIDTH_DP,
        cellHeightDp: Float = DEFAULT_CELL_HEIGHT_DP
    ): WidgetProviderOption? {
        val meta = bridge.findInstalledProvider(providerComponent) ?: return null
        return buildWidgetProviderOption(
            meta = meta,
            gridCols = gridCols,
            gridRows = gridRows,
            cellWidthDp = cellWidthDp,
            cellHeightDp = cellHeightDp
        )
    }

    companion object {
        const val DEFAULT_CELL_WIDTH_DP = 82f
        const val DEFAULT_CELL_HEIGHT_DP = 96f
        private const val MAX_PREVIEW_CACHE_ENTRIES = 24
    }
}

/** Modo con el que se presta el permiso de lanzamiento, o null si la versión no lo necesita. */
@Suppress("DEPRECATION", "InlinedApi")
internal fun resolveConfigureLaunchStartMode(sdkInt: Int): Int? = when {
    sdkInt >= Build.VERSION_CODES.BAKLAVA -> ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_IF_VISIBLE
    sdkInt >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED
    else -> null
}
