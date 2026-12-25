/**
 * Qué hace: Activity principal (HOME) del launcher; coordina ciclo de vida de AppWidgetHost,
 * insets edge-to-edge y fondo de ventana sincronizado desde el primer frame.
 * Cómo se usa: Punto de entrada definido en AndroidManifest.xml (con android:theme="@style/Theme.CarpinchoLauncher").
 */
package ar.carpincho.launcher

import android.app.Activity
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Color
import android.os.Bundle
import android.view.KeyEvent
import android.view.WindowManager
import androidx.core.graphics.drawable.toDrawable
import androidx.core.graphics.toColorInt
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.ReportDrawnWhen
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ar.carpincho.launcher.data.persistence.SystemWallpaperBootMirror
import ar.carpincho.launcher.ui.home.LauncherDimens
import ar.carpincho.launcher.ui.home.LauncherRoot
import ar.carpincho.launcher.ui.home.isInitialWorkspaceReady
import ar.carpincho.launcher.ui.resolveEffectiveOrientation
import ar.carpincho.launcher.ui.home.LauncherViewModel
import ar.carpincho.launcher.ui.home.computeHomeLayout
import ar.carpincho.launcher.ui.settings.SettingsActivity
import ar.carpincho.launcher.ui.settings.SettingsDestination
import ar.carpincho.launcher.ui.settings.WallpaperHubTab
import ar.carpincho.launcher.ui.theme.CarpinchoTheme
import ar.carpincho.launcher.widgets.PendingWidgetMode
import ar.carpincho.launcher.widgets.PendingWidgetStep
import ar.carpincho.launcher.widgets.PendingWidgetTransaction
import ar.carpincho.launcher.widgets.PendingWidgetTransactionStore
import ar.carpincho.launcher.widgets.WidgetManagerController
import ar.carpincho.launcher.widgets.WidgetProviderOption
import java.io.File

/**
 * Extrae el carácter imprimible para abrir el buscador desde teclado físico, ignorando teclas de control o atajos.
 */
fun extractSearchTriggerChar(
    action: Int,
    unicodeChar: Int,
    isCtrlPressed: Boolean,
    isAltPressed: Boolean,
    isMetaPressed: Boolean,
    isSystem: Boolean
): Char? {
    if (action != KeyEvent.ACTION_DOWN) return null
    if (isSystem || isCtrlPressed || isAltPressed || isMetaPressed) return null
    if (unicodeChar == 0) return null
    val ch = unicodeChar.toChar()
    if (Character.isISOControl(unicodeChar) || ch.isWhitespace()) return null
    return ch
}

class MainActivity : ComponentActivity() {

    private val viewModel: LauncherViewModel by viewModels {
        (application as CarpinchoApplication).appContainer.launcherViewModelFactory()
    }
    private val homeIntentTrigger = mutableIntStateOf(0)
    private var physicalKeyboardSearchSeq = 0
    private val physicalKeyboardSearchTrigger = mutableStateOf<Pair<Int, String>?>(null)
    private var hasBlockingOverlay = false
    private var lastNightMode: Int = 0
    private var lastDensityDpi: Int = 0

    private var pendingBindStep: PendingWidgetStep.NeedsBindPermission? = null
    private var pendingConfigureStep: PendingWidgetStep.NeedsConfiguration? = null
    private val pendingWidgetTxStore: PendingWidgetTransactionStore by lazy {
        PendingWidgetTransactionStore(File(filesDir, "pending_widget_tx.json"))
    }

    private val widgetBindLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val step = pendingBindStep
        pendingBindStep = null
        if (step == null) {
            pendingWidgetTxStore.clear()
            return@registerForActivityResult
        }

        if (result.resultCode == Activity.RESULT_OK) {
            val next = viewModel.widgetController.checkConfigurationStep(
                appWidgetId = step.appWidgetId,
                option = step.option,
                colSpan = step.colSpan,
                rowSpan = step.rowSpan,
                targetPageIndex = step.targetPageIndex
            )
            // handlePendingWidgetStep limpia la transacción al colocar/fallar o la sobreescribe si abre configuración
            handlePendingWidgetStep(next)
        } else {
            pendingWidgetTxStore.clear()
            viewModel.widgetController.deleteWidgetId(step.appWidgetId)
            viewModel.showToast("Permiso de widget cancelado")
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        viewModel.updateWindowMetrics(newConfig.screenWidthDp, newConfig.screenHeightDp)

        val currentNightMode = newConfig.uiMode and Configuration.UI_MODE_NIGHT_MASK
        if (newConfig.densityDpi != lastDensityDpi) {
            lastDensityDpi = newConfig.densityDpi
            lastNightMode = currentNightMode
            viewModel.onIconEnvironmentChanged(clearAll = true)
        } else if (currentNightMode != lastNightMode) {
            lastNightMode = currentNightMode
            viewModel.onIconEnvironmentChanged(clearAll = false)
        }

        val currentLocaleTags = newConfig.locales.toLanguageTags()
        if (currentLocaleTags != lastObservedLocaleTags) {
            lastObservedLocaleTags = currentLocaleTags
            viewModel.refreshInstalledApps()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val initialConfig = resources.configuration
        lastNightMode = initialConfig.uiMode and Configuration.UI_MODE_NIGHT_MASK
        lastDensityDpi = initialConfig.densityDpi
        val initialLocaleTags = initialConfig.locales.toLanguageTags()
        val prevLocaleTags = lastObservedLocaleTags
        lastObservedLocaleTags = initialLocaleTags
        if (prevLocaleTags != null && prevLocaleTags != initialLocaleTags) {
            viewModel.refreshInstalledApps()
        }

        // Lectura sincrónica y barata del último modo de fondo alineada al default (false) para evitar destellos en el primer arranque
        val initialUseSystemWallpaper = SystemWallpaperBootMirror.read(
            this,
            defaultValue = SystemWallpaperBootMirror.DEFAULT_USE_SYSTEM_WALLPAPER
        )
        applyWindowWallpaperBackdrop(initialUseSystemWallpaper)

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT)
        )
        window.isNavigationBarContrastEnforced = false
        super.onCreate(savedInstanceState)

        if (savedInstanceState == null) {
            homeIntentTrigger.intValue = 1
        }
        // Restauramos desde disco por si stateNotNeeded="true" descartó el estado de la Activity
        restorePendingWidgetState()

        setContent {
            val appearance by viewModel.appearance.collectAsStateWithLifecycle()
            val useSystemWallpaper by viewModel.useSystemWallpaper.collectAsStateWithLifecycle()
            val isLoaded by viewModel.isLoaded.collectAsStateWithLifecycle()
            val appsCatalogVersion by viewModel.appsCatalogVersion.collectAsStateWithLifecycle()
            ReportDrawnWhen { isInitialWorkspaceReady(isLoaded, appsCatalogVersion) }
            val wallpaperPalette by viewModel.wallpaperPalette.collectAsStateWithLifecycle()
            val containerSize = androidx.compose.ui.platform.LocalWindowInfo.current.containerSize

            LaunchedEffect(isLoaded, appearance.orientationMode, containerSize) {
                if (containerSize.width > 0 && containerSize.height > 0) {
                    viewModel.updateWindowSizePx(containerSize.width, containerSize.height)
                }
                if (isLoaded) {
                    val isExternal = runCatching {
                        display?.displayId != android.view.Display.DEFAULT_DISPLAY
                    }.getOrDefault(false)
                    val cfg = resources.configuration
                    requestedOrientation = resolveEffectiveOrientation(
                        mode = appearance.orientationMode,
                        widthDp = cfg.screenWidthDp,
                        heightDp = cfg.screenHeightDp,
                        isExternalDisplay = isExternal
                    )
                }
            }

            LaunchedEffect(isLoaded, useSystemWallpaper) {
                if (!SystemWallpaperBootMirror.shouldApplyLoadedWallpaperState(isLoaded)) return@LaunchedEffect
                applyWindowWallpaperBackdrop(useSystemWallpaper)
            }

            CarpinchoTheme(
                appearance = appearance,
                wallpaperPalette = wallpaperPalette
            ) {
                LauncherRoot(
                    vm = viewModel,
                    homeIntentTrigger = homeIntentTrigger.intValue,
                    initialUseSystemWallpaper = initialUseSystemWallpaper,
                    physicalKeyboardSearchTrigger = physicalKeyboardSearchTrigger.value,
                    onOverlayVisibilityChanged = { hasBlockingOverlay = it },
                    onRequestAddNativeWidget = ::startAddNativeWidget,
                    onRequestConfigureNativeWidget = ::startReconfigureNativeWidget,
                    onOpenSettings = {
                        startActivity(SettingsActivity.createIntent(this@MainActivity, SettingsDestination.HOME))
                    },
                    onOpenWallpapers = {
                        startActivity(
                            SettingsActivity.createIntent(
                                this@MainActivity,
                                SettingsDestination.WALLPAPERS,
                                WallpaperHubTab.EXPLORE
                            )
                        )
                    }
                )
            }
        }
    }

    /**
     * Configura las banderas y el fondo de la ventana según si se muestra el wallpaper del sistema
     * o una imagen personalizada dentro del launcher.
     */
    private fun applyWindowWallpaperBackdrop(useSystemWallpaper: Boolean) {
        if (useSystemWallpaper) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER)
            window.setBackgroundDrawable(Color.TRANSPARENT.toDrawable())
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER)
            window.setBackgroundDrawable(CUSTOM_WALLPAPER_FALLBACK_COLOR.toDrawable())
        }
    }

    override fun onStart() {
        super.onStart()
        viewModel.setForeground(true)
        viewModel.widgetController.startListening()
    }

    override fun onStop() {
        super.onStop()
        viewModel.setForeground(false)
        viewModel.flushPendingSave()
        viewModel.widgetController.stopListening()
    }

    private fun buildPendingWidgetTransaction(activeStep: PendingWidgetStep): PendingWidgetTransaction? {
        val state = viewModel.state.value
        val screenW = resources.configuration.screenWidthDp.takeIf { it > 0 }?.toFloat()
        val screenH = resources.configuration.screenHeightDp.takeIf { it > 0 }?.toFloat()
        val activeProfile = if (screenW != null && screenH != null) {
            ar.carpincho.launcher.domain.model.LayoutProfile.resolve(screenW.toInt(), screenH.toInt())
        } else {
            viewModel.activeProfile.value
        }
        val cfg = state.gridConfigFor(activeProfile)
        val effectiveW = screenW ?: (WidgetManagerController.DEFAULT_CELL_WIDTH_DP * cfg.columns)
        val effectiveH = screenH ?: (WidgetManagerController.DEFAULT_CELL_HEIGHT_DP * cfg.rows)
        val layout = computeHomeLayout(
            windowWidthDp = effectiveW,
            windowHeightDp = effectiveH,
            gridConfig = cfg,
            dockConfig = state.dockConfigFor(activeProfile),
            fontScale = resources.configuration.fontScale
        )
        val mode: PendingWidgetMode
        val appWidgetId: Int
        val providerComponent: String
        val colSpan: Int
        val rowSpan: Int
        val targetPageIndex: Int
        when (activeStep) {
            is PendingWidgetStep.NeedsBindPermission -> {
                mode = PendingWidgetMode.BIND
                appWidgetId = activeStep.appWidgetId
                providerComponent = activeStep.option.providerComponent
                colSpan = activeStep.colSpan
                rowSpan = activeStep.rowSpan
                targetPageIndex = activeStep.targetPageIndex
            }
            is PendingWidgetStep.NeedsConfiguration -> {
                mode = PendingWidgetMode.CONFIGURE
                appWidgetId = activeStep.appWidgetId
                providerComponent = activeStep.option.providerComponent
                colSpan = activeStep.colSpan
                rowSpan = activeStep.rowSpan
                targetPageIndex = activeStep.targetPageIndex
            }
            else -> return null
        }
        return PendingWidgetTransaction(
            mode = mode,
            appWidgetId = appWidgetId,
            providerComponent = providerComponent,
            colSpan = colSpan,
            rowSpan = rowSpan,
            targetPageIndex = targetPageIndex,
            gridCols = cfg.columns,
            gridRows = cfg.rows,
            cellWidthDp = layout.cellWidthDp,
            cellHeightDp = layout.cellHeightDp
        )
    }

    private fun restorePendingWidgetState() {
        val tx = pendingWidgetTxStore.load() ?: return

        val option = viewModel.widgetController.findProviderOption(
            providerComponent = tx.providerComponent,
            gridCols = tx.gridCols,
            gridRows = tx.gridRows,
            cellWidthDp = tx.cellWidthDp,
            cellHeightDp = tx.cellHeightDp
        ) ?: run {
            pendingWidgetTxStore.clear()
            viewModel.widgetController.deleteWidgetId(tx.appWidgetId)
            return
        }
        when (tx.mode) {
            PendingWidgetMode.BIND -> {
                pendingBindStep = PendingWidgetStep.NeedsBindPermission(
                    appWidgetId = tx.appWidgetId,
                    option = option,
                    colSpan = tx.colSpan,
                    rowSpan = tx.rowSpan,
                    targetPageIndex = tx.targetPageIndex,
                    bindIntent = Intent()
                )
            }
            PendingWidgetMode.CONFIGURE -> {
                pendingConfigureStep = PendingWidgetStep.NeedsConfiguration(
                    appWidgetId = tx.appWidgetId,
                    option = option,
                    colSpan = tx.colSpan,
                    rowSpan = tx.rowSpan,
                    targetPageIndex = tx.targetPageIndex,
                    configureIntent = Intent()
                )
            }
        }
    }

    @Deprecated("Deprecated en ComponentActivity; requerido por AppWidgetHost")
    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_CONFIGURE_WIDGET) {
            val step = pendingConfigureStep
            pendingConfigureStep = null
            pendingWidgetTxStore.clear()
            if (step == null) return
            if (resultCode == Activity.RESULT_OK) {
                placeReadyWidget(
                    PendingWidgetStep.ReadyToPlace(
                        appWidgetId = step.appWidgetId,
                        option = step.option,
                        colSpan = step.colSpan,
                        rowSpan = step.rowSpan,
                        targetPageIndex = step.targetPageIndex
                    )
                )
            } else {
                viewModel.widgetController.deleteWidgetId(step.appWidgetId)
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (!isChangingConfigurations) {
            viewModel.widgetController.releaseCachedViews()
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (!hasBlockingOverlay) {
            val triggerChar = extractSearchTriggerChar(
                action = event.action,
                unicodeChar = event.unicodeChar,
                isCtrlPressed = event.isCtrlPressed,
                isAltPressed = event.isAltPressed,
                isMetaPressed = event.isMetaPressed,
                isSystem = event.isSystem
            )
            if (triggerChar != null) {
                physicalKeyboardSearchTrigger.value = (++physicalKeyboardSearchSeq) to triggerChar.toString()
                return true
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.action == Intent.ACTION_MAIN) {
            homeIntentTrigger.intValue++
        }
    }

    private fun startAddNativeWidget(
        option: WidgetProviderOption,
        colSpan: Int,
        rowSpan: Int,
        targetPageIndex: Int
    ) {
        val step = viewModel.widgetController.beginAddWidget(option, colSpan, rowSpan, targetPageIndex)
        handlePendingWidgetStep(step)
    }

    private fun startReconfigureNativeWidget(appWidgetId: Int) {
        if (!viewModel.widgetController.launchConfigureActivity(this, appWidgetId, REQUEST_RECONFIGURE_WIDGET)) {
            viewModel.showToast("No se pudo abrir la configuración del widget")
        }
    }

    private fun handlePendingWidgetStep(step: PendingWidgetStep) {
        when (step) {
            is PendingWidgetStep.ReadyToPlace -> {
                pendingWidgetTxStore.clear()
                placeReadyWidget(step)
            }
            is PendingWidgetStep.NeedsBindPermission -> {
                pendingBindStep = step
                buildPendingWidgetTransaction(step)?.let(pendingWidgetTxStore::save)
                runCatching { widgetBindLauncher.launch(step.bindIntent) }
                    .onFailure {
                        pendingBindStep = null
                        pendingWidgetTxStore.clear()
                        viewModel.widgetController.deleteWidgetId(step.appWidgetId)
                        viewModel.showToast("No se pudo solicitar permiso para el widget")
                    }
            }

            is PendingWidgetStep.NeedsConfiguration -> {
                pendingConfigureStep = step
                buildPendingWidgetTransaction(step)?.let(pendingWidgetTxStore::save)
                if (!viewModel.widgetController.launchConfigureActivity(this, step.appWidgetId, REQUEST_CONFIGURE_WIDGET)) {
                    pendingConfigureStep = null
                    pendingWidgetTxStore.clear()
                    viewModel.widgetController.deleteWidgetId(step.appWidgetId)
                    viewModel.showToast("No se pudo abrir la configuración del widget")
                }
            }
        }
    }

    private fun placeReadyWidget(step: PendingWidgetStep.ReadyToPlace) {
        viewModel.placeNativeWidget(
            appWidgetId = step.appWidgetId,
            providerComponent = step.option.providerComponent,
            colSpan = step.colSpan,
            rowSpan = step.rowSpan,
            minColSpan = step.option.minColSpan,
            minRowSpan = step.option.minRowSpan,
            maxColSpan = step.option.maxColSpan,
            maxRowSpan = step.option.maxRowSpan,
            targetPageIndex = step.targetPageIndex
        )
    }

    companion object {
        private const val REQUEST_CONFIGURE_WIDGET = 9001
        private const val REQUEST_RECONFIGURE_WIDGET = 9002

        private val CUSTOM_WALLPAPER_FALLBACK_COLOR = "#17120F".toColorInt()
        @Volatile
        private var lastObservedLocaleTags: String? = null
    }
}
