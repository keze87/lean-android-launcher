/**
 * Qué hace: Activity unificada de pantalla completa para todas las configuraciones del launcher y el Centro de Fondos.
 * Cómo se usa: Abrir desde MainActivity/LauncherRoot mediante SettingsActivity.createIntent(context, destination, wallpaperTab).
 */
package ar.carpincho.launcher.ui.settings

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.biometric.compose.rememberAuthenticationLauncher
import ar.carpincho.launcher.BuildConfig
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import ar.carpincho.launcher.ui.components.Icons
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import ar.carpincho.launcher.R
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ar.carpincho.launcher.CarpinchoApplication
import ar.carpincho.launcher.data.apps.AppRepository
import ar.carpincho.launcher.data.security.BiometricAuthHelper
import ar.carpincho.launcher.data.security.HiddenAppsLockStore
import ar.carpincho.launcher.ui.components.LocalHighContrastText
import ar.carpincho.launcher.ui.components.LocalReducedGlassEffects
import ar.carpincho.launcher.ui.components.LocalReducedMotion
import ar.carpincho.launcher.ui.components.LocalWindowSpec
import ar.carpincho.launcher.ui.components.rememberWindowSpec
import ar.carpincho.launcher.ui.components.rememberSystemEffectsState
import ar.carpincho.launcher.ui.components.resolveSettingsPaneLayout
import ar.carpincho.launcher.ui.home.LauncherViewModel
import ar.carpincho.launcher.ui.resolveEffectiveOrientation
import ar.carpincho.launcher.ui.theme.CarpinchoTheme
import kotlinx.collections.immutable.toImmutableList
import kotlinx.collections.immutable.toImmutableSet

class SettingsActivity : ComponentActivity() {

    private val viewModel: LauncherViewModel by viewModels {
        (application as CarpinchoApplication).appContainer.launcherViewModelFactory()
    }
    private val lockStore by lazy { HiddenAppsLockStore(this) }

    private val backStackState = mutableStateOf(SettingsBackStack.initial(SettingsDestination.HOME))
    private val wallpaperTabState = mutableStateOf(WallpaperHubTab.EXPLORE)
    private val highlightTargetState = mutableStateOf<String?>(null)
    private val lockEnabledState = mutableStateOf(false)
    private val hiddenAppsUnlockedState = mutableStateOf(false)

    private val localWallpaperPicker = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.wallpaper.importLocalWallpaper(uri)
        }
    }

    private val layoutExportPicker = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) viewModel.exportLayoutTo(uri)
    }

    private val layoutImportPicker = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) viewModel.importLayoutFrom(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        lockEnabledState.value = lockStore.isLockEnabled()

        if (savedInstanceState == null) {
            applyLaunchIntent(intent)
        } else {
            val savedStack = savedInstanceState.getStringArrayList(KEY_BACKSTACK)
                ?.map { SettingsDestination.fromRouteKey(it) }
                ?.takeIf { it.isNotEmpty() }
            if (savedStack != null) {
                backStackState.value = SettingsBackStack(savedStack)
            }
            wallpaperTabState.value = WallpaperHubTab.fromRouteKey(
                savedInstanceState.getString(KEY_WALLPAPER_TAB)
            )
        }

        setContent {
            val state by viewModel.state.collectAsStateWithLifecycle()
            val wallpaperPalette by viewModel.wallpaperPalette.collectAsStateWithLifecycle()

            val snackbarHostState = remember { SnackbarHostState() }
            LaunchedEffect(viewModel) {
                viewModel.toastEvents.collect { msg ->
                    snackbarHostState.showSnackbar(msg)
                }
            }

            val backStack by backStackState
            val activeWallpaperTab by wallpaperTabState
            val highlightTargetId by highlightTargetState
            val lockEnabled by lockEnabledState
            val hiddenAppsUnlocked by hiddenAppsUnlockedState
            val deviceSecurityAvailable = remember(backStack.current) {
                BiometricAuthHelper.canAuthenticateWithDevice(this@SettingsActivity)
            }
            val pendingAuthCallbacks = remember {
                mutableStateOf<Pair<() -> Unit, (String) -> Unit>?>(null)
            }
            val authLauncher = rememberAuthenticationLauncher { result ->
                val callbacks = pendingAuthCallbacks.value ?: return@rememberAuthenticationLauncher
                pendingAuthCallbacks.value = null
                BiometricAuthHelper.handleAuthenticationResult(
                    result = result,
                    onSuccess = callbacks.first,
                    onError = callbacks.second
                )
            }
            fun launchDeviceAuth(
                title: String,
                subtitle: String,
                onSuccess: () -> Unit,
                onError: (String) -> Unit
            ) {
                pendingAuthCallbacks.value = onSuccess to onError
                runCatching {
                    authLauncher.launch(BiometricAuthHelper.buildDeviceRequest(title, subtitle))
                }.onFailure {
                    pendingAuthCallbacks.value = null
                    onError("Configurá un bloqueo de pantalla en tu teléfono para usar esta función")
                }
            }
            val destination = backStack.current

            val density = LocalDensity.current
            val containerSize = LocalWindowInfo.current.containerSize
            val config = LocalConfiguration.current
            val screenWidthDp = if (containerSize.width > 0) {
                with(density) { containerSize.width.toDp().value.toInt() }
            } else {
                config.screenWidthDp
            }
            val screenHeightDp = if (containerSize.height > 0) {
                with(density) { containerSize.height.toDp().value.toInt() }
            } else {
                config.screenHeightDp
            }
            val windowSpec = rememberWindowSpec(screenWidthDp, screenHeightDp)
            val separatingFold = windowSpec.fold
            val activeProfile = windowSpec.profile
            val isTwoPaneTablet = shouldUseSettingsTwoPane(windowSpec)
            val twoPaneMetrics = remember(screenWidthDp, separatingFold, density.density) {
                resolveSettingsPaneLayout(
                    windowWidthDp = screenWidthDp,
                    fold = separatingFold,
                    density = density.density,
                    defaultSidebarDp = SettingsTokens.SidebarWidth.value.toInt()
                )
            }
            val detailDestination = if (isTwoPaneTablet && destination == SettingsDestination.HOME) {
                SettingsDestination.APPEARANCE
            } else {
                destination
            }

            fun navigateBack() {
                val popped = if (isTwoPaneTablet) null else backStack.pop()
                if (popped != null) {
                    backStackState.value = popped
                } else {
                    finish()
                }
            }

            BackHandler(enabled = true) {
                navigateBack()
            }

            val systemEffects = rememberSystemEffectsState(this@SettingsActivity)
            val isReducedGlass = systemEffects.reducedGlass(state.appearance.reduceGlassEffects)

            androidx.compose.runtime.LaunchedEffect(state.appearance.orientationMode, windowSpec.widthDp, windowSpec.heightDp, windowSpec.isExternalDisplay) {
                requestedOrientation = resolveEffectiveOrientation(
                    mode = state.appearance.orientationMode,
                    widthDp = windowSpec.widthDp,
                    heightDp = windowSpec.heightDp,
                    isExternalDisplay = windowSpec.isExternalDisplay
                )
            }

            val highlightState = remember(highlightTargetId) {
                SettingsHighlightState(
                    targetId = highlightTargetId,
                    onConsumed = { consumedId ->
                        if (highlightTargetState.value == consumedId) {
                            highlightTargetState.value = null
                        }
                    }
                )
            }

            fun navigateFromSearch(
                nextDestination: SettingsDestination,
                wallpaperTab: WallpaperHubTab?,
                targetId: String?
            ) {
                val updated = SettingsNavigationState(
                    backStack = backStackState.value,
                    wallpaperTab = wallpaperTabState.value,
                    highlightTargetId = highlightTargetState.value
                ).navigateTo(
                    destination = nextDestination,
                    twoPane = isTwoPaneTablet,
                    wallpaperTab = wallpaperTab,
                    targetId = targetId
                )
                backStackState.value = updated.backStack
                wallpaperTabState.value = updated.wallpaperTab
                highlightTargetState.value = updated.highlightTargetId
            }

            CarpinchoTheme(
                appearance = state.appearance,
                wallpaperPalette = wallpaperPalette,
                followWallpaperForSystemBars = false
            ) {
                CompositionLocalProvider(
                    LocalReducedGlassEffects provides isReducedGlass,
                    LocalReducedMotion provides systemEffects.reducedMotion,
                    LocalHighContrastText provides systemEffects.isHighContrastTextEnabled,
                    LocalSettingsHighlight provides highlightState,
                    LocalWindowSpec provides windowSpec
                ) {
                val subtitle = resolveSettingsDestinationSubtitle(
                    destination = detailDestination,
                    activeProfile = activeProfile
                )

                @Composable
                fun DestinationBody(currentDest: SettingsDestination, contentModifier: Modifier) {
                    when (currentDest) {
                            SettingsDestination.HOME -> SettingsHomeContent(
                                state = state,
                                activeProfile = activeProfile,
                                hiddenAppsProtected = lockEnabled,
                                modifier = contentModifier,
                                onNavigate = { next ->
                                    highlightTargetState.value = null
                                    backStackState.value = backStackState.value.push(next)
                                },
                                onNavigateToTarget = ::navigateFromSearch,
                                onOpenDefaultLauncherSettings = {
                                    AppRepository.openDefaultLauncherSettings(this@SettingsActivity)
                                }
                            )

                            SettingsDestination.GRID -> GridSettingsContent(
                                activeProfile = activeProfile,
                                gridConfig = state.gridConfigFor(activeProfile),
                                modifier = contentModifier,
                                onUpdateGrid = { updated ->
                                    viewModel.workspace.updateGridConfig(activeProfile, updated)
                                }
                            )

                            SettingsDestination.PAGES_DOCK -> PagesAndDockSettingsContent(
                                state = state,
                                activeProfile = activeProfile,
                                modifier = contentModifier,
                                onUpdateDock = { updated ->
                                    viewModel.workspace.updateDockConfig(activeProfile, updated)
                                },
                                onAddPage = viewModel.workspace::addPage,
                                onReorderPages = viewModel.workspace::reorderPages,
                                onDeletePage = viewModel.workspace::deletePage,
                                onUpdateCyclicPages = viewModel.workspace::updateCyclicPages,
                                onSelectSortMode = viewModel.workspace::setSortMode,
                                onUpdatePageIndicatorStyle = { style ->
                                    val updated = state.gridConfigFor(activeProfile).copy(pageIndicatorStyle = style)
                                    viewModel.workspace.updateGridConfig(activeProfile, updated)
                                }
                            )

                            SettingsDestination.GESTURES -> GesturesSettingsContent(
                                gestures = state.gestures,
                                modifier = contentModifier,
                                onUpdateGestures = viewModel::updateGestures
                            )

                            SettingsDestination.APPEARANCE -> AppearanceSettingsContent(
                                appearance = state.appearance,
                                modifier = contentModifier,
                                onUpdateAppearance = viewModel::updateAppearance
                            )

                            SettingsDestination.WALLPAPERS -> {
                                val wallpapers by viewModel.wallpapers.collectAsStateWithLifecycle()
                                val savedWallpapers by viewModel.savedWallpapers.collectAsStateWithLifecycle()
                                val wallhavenPageMeta by viewModel.wallhavenPageMeta.collectAsStateWithLifecycle()
                                val wallhavenLoading by viewModel.wallhavenLoading.collectAsStateWithLifecycle()
                                val wallhavenStatus by viewModel.wallhavenStatus.collectAsStateWithLifecycle()
                                val pendingWallpaperSaveWarning by viewModel.pendingWallpaperSaveWarning.collectAsStateWithLifecycle()
                                WallpaperSettingsContent(
                                    wallpaperConfig = state.wallpaperConfig,
                                    wallpapers = wallpapers,
                                    savedWallpapers = savedWallpapers,
                                    pageMeta = wallhavenPageMeta,
                                    isLoading = wallhavenLoading,
                                    statusMessage = wallhavenStatus,
                                    activeTab = if (activeWallpaperTab == WallpaperHubTab.SETTINGS) WallpaperHubTab.EXPLORE else activeWallpaperTab,
                                    pendingWallpaperSaveWarning = pendingWallpaperSaveWarning,
                                    modifier = contentModifier,
                                    onSelectTab = { tab ->
                                        highlightTargetState.value = null
                                        wallpaperTabState.value = tab
                                    },
                                    onOpenWallpaperSettings = {
                                        highlightTargetState.value = null
                                        backStackState.value = backStackState.value.push(SettingsDestination.WALLPAPER_SETTINGS)
                                    },
                                    onApplyFilter = viewModel.wallpaper::applyWallhavenFilter,
                                    onApplyWallpaperUrl = viewModel.wallpaper::applyWallpaperUrl,
                                    onSaveAndSetDefault = viewModel.wallpaper::saveAndSetDefaultWallpaper,
                                    onApplySavedWallpaper = viewModel.wallpaper::applySavedWallpaper,
                                    onDeleteSavedWallpaper = viewModel.wallpaper::deleteSavedWallpaper,
                                    onToggleFavoriteWallpaper = viewModel.wallpaper::toggleFavoriteWallpaper,
                                    onImportLocal = { localWallpaperPicker.launch(arrayOf("image/*")) },
                                    onRotateWallpaperNow = viewModel.wallpaper::rotateWallpaperNow,
                                    onRefreshGallery = viewModel.wallpaper::refreshSavedWallpapers,
                                    onEnsureExploreLoaded = viewModel.wallpaper::ensureWallhavenExploreLoaded,
                                    onOpenPreviewUriChanged = viewModel.wallpaper::updateOpenHubWallpaperUri,
                                    onConfirmPendingWallpaperSave = viewModel.wallpaper::confirmPendingWallpaperSave,
                                    onDismissPendingWallpaperSave = viewModel.wallpaper::dismissPendingWallpaperSave
                                )
                            }

                            SettingsDestination.WALLPAPER_SETTINGS -> {
                                val storageStats by viewModel.wallpaperStorageStats.collectAsStateWithLifecycle()
                                WallpaperPreferencesContent(
                                    wallpaperConfig = state.wallpaperConfig,
                                    storageStats = storageStats,
                                    modifier = contentModifier,
                                    onUpdateWallpaper = { next ->
                                        val resync = next.filter.apiKey != state.wallpaperConfig.filter.apiKey
                                        viewModel.wallpaper.updateWallpaperConfig(next, resync = resync)
                                    },
                                    onClearWallpaperCache = viewModel.wallpaper::clearWallpaperCaches
                                )
                            }

                            SettingsDestination.WEATHER -> {
                                val weather by viewModel.weather.collectAsStateWithLifecycle()
                                LaunchedEffect(Unit) {
                                    viewModel.ensureWeatherRunning()
                                }
                                WeatherSettingsContent(
                                    weatherConfig = state.weatherConfig,
                                    weather = weather,
                                    modifier = contentModifier,
                                    onUpdateWeather = viewModel::updateWeatherConfig
                                )
                            }

                            SettingsDestination.HIDDEN_APPS -> {
                                if (lockEnabled && !hiddenAppsUnlocked) {
                                    HiddenAppsLockedContent(
                                        modifier = contentModifier,
                                        onRequestDeviceUnlock = {
                                            launchDeviceAuth(
                                                title = getString(R.string.auth_unlock_hidden_title),
                                                subtitle = getString(R.string.auth_confirm_device_lock_subtitle),
                                                onSuccess = { hiddenAppsUnlockedState.value = true },
                                                onError = { msg -> viewModel.showToast(msg) }
                                            )
                                        }
                                    )
                                } else {
                                    val installedApps by viewModel.installedApps.collectAsStateWithLifecycle()
                                    val hiddenPackagesImmutable = remember(state.hiddenPackages) {
                                        state.hiddenPackages.toImmutableSet()
                                    }
                                    val installedAppsImmutable = remember(installedApps) {
                                        installedApps.toImmutableList()
                                    }
                                    HiddenAppsSettingsContent(
                                        hiddenPackages = hiddenPackagesImmutable,
                                        installedApps = installedAppsImmutable,
                                        lockEnabled = lockEnabled,
                                        deviceSecurityAvailable = deviceSecurityAvailable,
                                        modifier = contentModifier,
                                        onToggleLock = { enable ->
                                            launchDeviceAuth(
                                                title = getString(
                                                    if (enable) R.string.auth_protect_hidden_title else R.string.auth_remove_protection_title
                                                ),
                                                subtitle = getString(R.string.auth_confirm_device_lock_subtitle),
                                                onSuccess = {
                                                    lockStore.setLockEnabled(enable)
                                                    lockEnabledState.value = enable
                                                    hiddenAppsUnlockedState.value = true
                                                    viewModel.showToast(
                                                        getString(
                                                            if (enable) R.string.auth_protection_enabled else R.string.auth_protection_disabled
                                                        )
                                                    )
                                                },
                                                onError = { msg -> viewModel.showToast(msg) }
                                            )
                                        },
                                        onLaunchApp = viewModel::launchApp,
                                        onUnhidePackage = viewModel.workspace::unhidePackage
                                    )
                                }
                            }

                            SettingsDestination.PRIVACY -> PrivacySettingsContent(
                                trackAppUsageStats = state.trackAppUsageStats,
                                recentCount = state.recentAppKeys.size,
                                launchCountEntries = state.appLaunchCounts.size,
                                modifier = contentModifier,
                                onToggleTracking = viewModel::setTrackAppUsageStats,
                                onClearHistoryAndStats = viewModel::clearSearchHistoryAndStats
                            )

                            SettingsDestination.BACKUP -> BackupSettingsContent(
                                modifier = contentModifier,
                                onExportLayout = {
                                    layoutExportPicker.launch("carpincho-layout.json")
                                },
                                onImportLayout = {
                                    layoutImportPicker.launch(arrayOf("application/json", "text/plain"))
                                }
                            )

                            SettingsDestination.ABOUT -> AboutSettingsContent(
                                versionName = BuildConfig.VERSION_NAME,
                                modifier = contentModifier
                            )
                    }
                }

                if (isTwoPaneTablet) {
                    val palette = rememberSettingsSurfacePalette()
                    Scaffold(
                        containerColor = palette.canvas,
                        snackbarHost = { SnackbarHost(hostState = snackbarHostState) }
                    ) { innerPadding ->
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(innerPadding)
                                .consumeWindowInsets(innerPadding)
                                .imePadding()
                        ) {
                            Column(
                                modifier = Modifier
                                    .width(twoPaneMetrics.sidebarWidthDp.dp)
                                    .fillMaxHeight()
                            ) {
                                Surface(color = palette.canvas) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 10.dp)
                                    ) {
                                        IconButton(onClick = { finish() }) {
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                                contentDescription = androidx.compose.ui.res.stringResource(R.string.action_back)
                                            )
                                        }
                                        Text(
                                            text = androidx.compose.ui.res.stringResource(R.string.settings_dest_home),
                                            style = MaterialTheme.typography.titleLarge,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                                SettingsHomeContent(
                                    state = state,
                                    activeProfile = activeProfile,
                                    hiddenAppsProtected = lockEnabled,
                                    selectedDestination = detailDestination,
                                    showTrailingChevrons = false,
                                    modifier = Modifier.weight(1f),
                                    onNavigate = { next ->
                                        highlightTargetState.value = null
                                        backStackState.value = SettingsBackStack.forTwoPaneSelection(next)
                                    },
                                    onNavigateToTarget = ::navigateFromSearch,
                                    onOpenDefaultLauncherSettings = {
                                        AppRepository.openDefaultLauncherSettings(this@SettingsActivity)
                                    }
                                )
                            }
                            if (twoPaneMetrics.hingeGapDp > 0) {
                                Spacer(modifier = Modifier.width(twoPaneMetrics.hingeGapDp.dp))
                            } else {
                                VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                            }
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                            ) {
                                Surface(color = palette.canvas) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 24.dp, vertical = 12.dp)
                                    ) {
                                        Text(
                                            text = androidx.compose.ui.res.stringResource(detailDestination.titleResId()),
                                            style = MaterialTheme.typography.headlineSmall,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (!subtitle.isNullOrBlank()) {
                                            Text(
                                                text = subtitle,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxWidth(),
                                    contentAlignment = Alignment.TopCenter
                                ) {
                                    AnimatedContent(
                                        targetState = detailDestination,
                                        transitionSpec = { fadeIn() togetherWith fadeOut() },
                                        label = "settings_tablet_detail",
                                        modifier = Modifier
                                            .widthIn(max = SettingsTokens.ExpandedDetailMaxWidth)
                                            .fillMaxSize()
                                    ) { currentDest ->
                                        DestinationBody(currentDest, Modifier.fillMaxSize())
                                    }
                                }
                            }
                        }
                    }
                } else {
                    SettingsScaffold(
                        title = androidx.compose.ui.res.stringResource(destination.titleResId()),
                        subtitle = subtitle,
                        snackbarHostState = snackbarHostState,
                        onNavigateBack = ::navigateBack
                    ) { contentModifier ->
                        AnimatedContent(
                            targetState = destination,
                            transitionSpec = { fadeIn() togetherWith fadeOut() },
                            label = "settings_destination"
                        ) { currentDest ->
                            DestinationBody(currentDest, contentModifier)
                        }
                    }
                }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        applyLaunchIntent(intent)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putStringArrayList(
            KEY_BACKSTACK,
            ArrayList(backStackState.value.stack.map { it.routeKey })
        )
        outState.putString(KEY_WALLPAPER_TAB, wallpaperTabState.value.routeKey)
    }

    override fun onStop() {
        super.onStop()
        viewModel.flushPendingSave()
        hiddenAppsUnlockedState.value = false
    }

    override fun onDestroy() {
        super.onDestroy()
        viewModel.wallpaper.updateOpenHubWallpaperUri(null)
    }

    private fun applyLaunchIntent(launchIntent: Intent?) {
        val rawDest = SettingsDestination.fromRouteKey(launchIntent?.getStringExtra(EXTRA_DESTINATION))
        val tab = WallpaperHubTab.fromRouteKey(launchIntent?.getStringExtra(EXTRA_WALLPAPER_TAB))
        val dest = if (rawDest == SettingsDestination.WALLPAPERS && tab == WallpaperHubTab.SETTINGS) {
            SettingsDestination.WALLPAPER_SETTINGS
        } else {
            rawDest
        }
        backStackState.value = SettingsBackStack.initial(dest)
        wallpaperTabState.value = tab
    }

    companion object {
        const val EXTRA_DESTINATION = "extra_settings_destination"
        const val EXTRA_WALLPAPER_TAB = "extra_wallpaper_tab"

        private const val KEY_BACKSTACK = "settings_backstack"
        private const val KEY_WALLPAPER_TAB = "settings_wallpaper_tab"

        fun createIntent(
            context: Context,
            destination: SettingsDestination = SettingsDestination.HOME,
            wallpaperTab: WallpaperHubTab = WallpaperHubTab.EXPLORE
        ): Intent = Intent(context, SettingsActivity::class.java).apply {
            putExtra(EXTRA_DESTINATION, destination.routeKey)
            putExtra(EXTRA_WALLPAPER_TAB, wallpaperTab.routeKey)
        }
    }
}
