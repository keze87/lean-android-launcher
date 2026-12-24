/**
 * Qué hace: Pruebas UI de Compose para validar GlassSurfaceContainer, AppIconTile y HomeGridPage en distintos tamaños y escalas.
 * Cómo se usa: Ejecutar con ./gradlew connectedDebugAndroidTest o compileDebugAndroidTestKotlin.
 */
package ar.carpincho.launcher

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.FontScale
import androidx.compose.ui.test.ForcedSize
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.then
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import android.content.Context
import ar.carpincho.launcher.data.apps.IconLoadPriority
import ar.carpincho.launcher.data.apps.IconLoader
import ar.carpincho.launcher.domain.model.AppearanceConfig
import ar.carpincho.launcher.domain.model.AppSortMode
import ar.carpincho.launcher.domain.model.GridConfig
import ar.carpincho.launcher.domain.model.GridItem
import ar.carpincho.launcher.domain.model.HomePageModel
import ar.carpincho.launcher.domain.model.IconShape
import ar.carpincho.launcher.domain.model.InstalledApp
import ar.carpincho.launcher.domain.model.LayoutProfile
import ar.carpincho.launcher.domain.model.SurfaceStyle
import ar.carpincho.launcher.domain.model.WeatherState
import ar.carpincho.launcher.domain.model.WeatherWidgetConfig
import ar.carpincho.launcher.ui.components.AppIconTile
import ar.carpincho.launcher.ui.components.GlassSurfaceContainer
import ar.carpincho.launcher.ui.components.LocalReducedGlassEffects
import ar.carpincho.launcher.ui.home.HomeGridCallbacks
import ar.carpincho.launcher.ui.home.HomeGridPage
import ar.carpincho.launcher.widgets.LauncherAppWidgetHostView
import ar.carpincho.launcher.widgets.WidgetHostBridge
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Rule
import org.junit.Test

class GlassAndGridUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val fakeIconLoader = object : IconLoader {
        private val bmp = ImageBitmap(64, 64)
        override fun getCached(
            componentKey: String,
            shape: IconShape,
            useThemedIcons: Boolean,
            themedBgColor: Int,
            themedFgColor: Int,
            legacyBgColor: Int,
            sizePx: Int
        ): ImageBitmap? = bmp

        override suspend fun loadIcon(
            componentKey: String,
            shape: IconShape,
            useThemedIcons: Boolean,
            themedBgColor: Int,
            themedFgColor: Int,
            legacyBgColor: Int,
            sizePx: Int,
            priority: IconLoadPriority
        ): ImageBitmap = bmp
    }

    @Test
    fun glassSurfaceContainer_rendersAllStylesAndReducedEffects() {
        composeRule.setContent {
            MaterialTheme {
                CompositionLocalProvider(LocalReducedGlassEffects provides true) {
                    SurfaceStyle.entries.forEach { style ->
                        GlassSurfaceContainer(
                            appearance = AppearanceConfig(surfaceStyle = style, reduceGlassEffects = true),
                            opacityPercent = 82,
                            shape = RoundedCornerShape(20.dp),
                            modifier = Modifier.size(160.dp, 64.dp)
                        ) {
                            Text("Glass ${style.name}")
                        }
                    }
                }
            }
        }

        SurfaceStyle.entries.forEach { style ->
            composeRule.onNodeWithText("Glass ${style.name}").assertIsDisplayed()
        }
    }

    @Test
    fun appIconTile_rendersCachedIconAndLabel() {
        composeRule.setContent {
            MaterialTheme {
                AppIconTile(
                    componentKey = "pkg.test/.Main",
                    label = "Carpincho",
                    iconCache = fakeIconLoader,
                    iconShape = IconShape.SQUIRCLE,
                    useThemedIcons = false,
                    iconSize = 56.dp,
                    labelGap = 4.dp,
                    showLabel = true
                )
            }
        }

        composeRule.onNodeWithText("Carpincho").assertIsDisplayed()
    }

    @Test
    fun homeGridPage_rendersWithoutCrashAtTabletWidthAnd200PercentFontScale() {
        val page = HomePageModel(
            id = "page-1",
            items = listOf(
                GridItem.AppItem("app-1", "pkg.one/.Main", "pkg.one", col = 0, row = 0),
                GridItem.AppItem("app-2", "pkg.two/.Main", "pkg.two", col = 7, row = 3)
            )
        )
        val apps = persistentMapOf(
            "pkg.one/.Main" to InstalledApp("pkg.one/.Main", "pkg.one", ".Main", "App Uno", "app uno"),
            "pkg.two/.Main" to InstalledApp("pkg.two/.Main", "pkg.two", ".Main", "App Dos", "app dos")
        )

        val fakeWidgetBridge = object : WidgetHostBridge {
            override fun hasProvider(appWidgetId: Int): Boolean = false
            override fun createHostView(
                activityContext: Context,
                appWidgetId: Int,
                onLongPress: () -> Unit
            ): LauncherAppWidgetHostView? = null
            override fun detachHostView(appWidgetId: Int, view: LauncherAppWidgetHostView) = Unit
            override fun updateWidgetSizeOptions(appWidgetId: Int, widthDp: Int, heightDp: Int): Boolean = false
        }
        val foregroundFlow = MutableStateFlow(true)

        composeRule.setContent {
            MaterialTheme {
                DeviceConfigurationOverride(
                    DeviceConfigurationOverride.ForcedSize(DpSize(1024.dp, 600.dp)) then
                        DeviceConfigurationOverride.FontScale(2.0f)
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        HomeGridPage(
                            page = page,
                            gridConfig = GridConfig.defaultFor(LayoutProfile.EXPANDED_LANDSCAPE),
                            appsByKey = apps,
                            iconCache = fakeIconLoader,
                            iconShape = IconShape.SQUIRCLE,
                            useThemedIcons = false,
                            appearance = AppearanceConfig(),
                            weather = WeatherState(),
                            weatherConfig = WeatherWidgetConfig(),
                            isForegroundFlow = foregroundFlow,
                            isEditMode = false,
                            selectedWidgetId = null,
                            widgetController = fakeWidgetBridge,
                            callbacks = HomeGridCallbacks(
                                onEnterEditMode = {},
                                onExitEditMode = {},
                                onLaunchApp = {},
                                onAppLongPress = { _, _ -> },
                                onOpenFolder = { _, _ -> },
                                onOpenWeatherDetail = {},
                                onSelectWidgetForResize = {},
                                onResizeWidget = { _, _ -> true },
                                onMoveItem = { _, _, _ -> },
                                onMoveItemToPageDelta = { _, _ -> },
                                onMergeIntoFolder = { _, _ -> },
                                onDropAppIntoFolder = { _, _ -> },
                                onRemoveItem = {},
                                onDraggingChanged = {}
                            ),
                            canDragToPrevPage = false,
                            canDragToNextPage = false,
                            sortMode = AppSortMode.MANUAL,
                            appLaunchCounts = persistentMapOf(),
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }
        }

        composeRule.onNodeWithText("App Uno").assertIsDisplayed()
        composeRule.onNodeWithText("App Dos").assertIsDisplayed()
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun homeGridPage_keyboardArrowsMoveFocusAndEnterLaunches() {
        var launchedKey: String? = null
        val page = HomePageModel(
            id = "page-1",
            items = listOf(
                GridItem.AppItem("app-1", "pkg.one/.Main", "pkg.one", col = 0, row = 0),
                GridItem.AppItem("app-2", "pkg.two/.Main", "pkg.two", col = 1, row = 0)
            )
        )
        val apps = persistentMapOf(
            "pkg.one/.Main" to InstalledApp("pkg.one/.Main", "pkg.one", ".Main", "App Uno", "app uno"),
            "pkg.two/.Main" to InstalledApp("pkg.two/.Main", "pkg.two", ".Main", "App Dos", "app dos")
        )
        val fakeWidgetBridge = object : WidgetHostBridge {
            override fun hasProvider(appWidgetId: Int): Boolean = false
            override fun createHostView(
                activityContext: Context,
                appWidgetId: Int,
                onLongPress: () -> Unit
            ): LauncherAppWidgetHostView? = null
            override fun detachHostView(appWidgetId: Int, view: LauncherAppWidgetHostView) = Unit
            override fun updateWidgetSizeOptions(appWidgetId: Int, widthDp: Int, heightDp: Int): Boolean = false
        }
        val foregroundFlow = MutableStateFlow(true)

        composeRule.setContent {
            MaterialTheme {
                Box(modifier = Modifier.size(480.dp, 640.dp)) {
                    HomeGridPage(
                        page = page,
                        gridConfig = GridConfig.defaultFor(LayoutProfile.COMPACT_PORTRAIT).copy(showLabels = false),
                        appsByKey = apps,
                        iconCache = fakeIconLoader,
                        iconShape = IconShape.SQUIRCLE,
                        useThemedIcons = false,
                        appearance = AppearanceConfig(),
                        weather = WeatherState(),
                        weatherConfig = WeatherWidgetConfig(),
                        isForegroundFlow = foregroundFlow,
                        isEditMode = false,
                        selectedWidgetId = null,
                        widgetController = fakeWidgetBridge,
                        callbacks = HomeGridCallbacks(
                            onEnterEditMode = {},
                            onExitEditMode = {},
                            onLaunchApp = { launchedKey = it.componentKey },
                            onAppLongPress = { _, _ -> },
                            onOpenFolder = { _, _ -> },
                            onOpenWeatherDetail = {},
                            onSelectWidgetForResize = {},
                            onResizeWidget = { _, _ -> true },
                            onMoveItem = { _, _, _ -> },
                            onMoveItemToPageDelta = { _, _ -> },
                            onMergeIntoFolder = { _, _ -> },
                            onDropAppIntoFolder = { _, _ -> },
                            onRemoveItem = {}
                        ),
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }

        val app1 = composeRule.onNodeWithContentDescription("App Uno")
        app1.requestFocus()
        app1.assertIsFocused()
        app1.performKeyInput { pressKey(Key.DirectionRight) }
        val app2 = composeRule.onNodeWithContentDescription("App Dos")
        app2.assertIsFocused()
        app2.performKeyInput { pressKey(Key.Enter) }
        org.junit.Assert.assertEquals("pkg.two/.Main", launchedKey)
    }
}
