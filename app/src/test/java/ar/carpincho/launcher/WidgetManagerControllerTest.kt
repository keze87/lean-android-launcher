/**
 * Qué hace: Pruebas TDD para WidgetManagerController (caché de tamaño ante fallo, limpieza al borrar/liberar,
 * builder canónico de opciones de proveedor y DTOs inmutables) (Ítems H, I, J).
 * Cómo se usa: Ejecutar con ./gradlew testDebugUnitTest.
 */
package ar.carpincho.launcher

import android.appwidget.AppWidgetProviderInfo
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageBitmapConfig
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import ar.carpincho.launcher.widgets.WidgetAppGroup
import ar.carpincho.launcher.widgets.WidgetManagerController
import ar.carpincho.launcher.widgets.WidgetPlatformBridge
import ar.carpincho.launcher.widgets.WidgetProviderMetadata
import ar.carpincho.launcher.widgets.WidgetProviderOption
import ar.carpincho.launcher.widgets.buildWidgetProviderOption
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetManagerControllerTest {

    private class FakeWidgetPlatformBridge(
        var providers: List<WidgetProviderMetadata> = emptyList(),
        var updateOptionsShouldSucceed: Boolean = true
    ) : WidgetPlatformBridge {
        var updateOptionsCalls = 0
        val deletedIds = mutableListOf<Int>()
        var nextAllocatedId = 100
        var bindAllowed = true
        var reconfigurableIds: Set<Int> = emptySet()

        override fun startListening(): Boolean = true
        override fun stopListening() = Unit
        override fun hasProvider(appWidgetId: Int): Boolean = true
        override fun canConfigure(appWidgetId: Int): Boolean = appWidgetId in reconfigurableIds
        override fun allocateAppWidgetId(): Int = nextAllocatedId++
        override fun bindAppWidgetIdIfAllowed(appWidgetId: Int, providerComponent: String): Boolean = bindAllowed
        override fun deleteAppWidgetId(appWidgetId: Int) {
            deletedIds += appWidgetId
        }
        override fun updateAppWidgetOptions(
            appWidgetId: Int,
            minWidthDp: Int,
            maxWidthDp: Int,
            minHeightDp: Int,
            maxHeightDp: Int
        ): Boolean {
            updateOptionsCalls++
            return updateOptionsShouldSucceed
        }
        override fun loadInstalledProviders(): List<WidgetProviderMetadata> = providers
        override fun findInstalledProvider(providerComponent: String): WidgetProviderMetadata? =
            providers.firstOrNull { it.providerComponent == providerComponent }
    }

    private fun sampleMeta(
        component: String = "com.example/.Widget",
        minWidthDp: Int = 180,
        minHeightDp: Int = 110,
        targetCellWidth: Int = 3,
        targetCellHeight: Int = 2,
        resizeMode: Int = AppWidgetProviderInfo.RESIZE_BOTH,
        minResizeWidthDp: Int = 110,
        minResizeHeightDp: Int = 70,
        maxResizeWidthDp: Int = 340,
        maxResizeHeightDp: Int = 300,
        needsConfig: Boolean = true,
        supportsApi31: Boolean = true
    ) = WidgetProviderMetadata(
        providerComponent = component,
        appPackage = component.substringBefore('/'),
        appLabel = "Ejemplo",
        widgetLabel = "Widget",
        minWidthDp = minWidthDp,
        minHeightDp = minHeightDp,
        targetCellWidth = targetCellWidth,
        targetCellHeight = targetCellHeight,
        resizeMode = resizeMode,
        minResizeWidthDp = minResizeWidthDp,
        minResizeHeightDp = minResizeHeightDp,
        maxResizeWidthDp = maxResizeWidthDp,
        maxResizeHeightDp = maxResizeHeightDp,
        needsConfiguration = needsConfig,
        supportsTargetCellAndMaxResize = supportsApi31
    )

    @Test
    fun `H updateWidgetSizeOptions solo cachea el tamano si la llamada a plataforma tiene exito`() {
        val bridge = FakeWidgetPlatformBridge(updateOptionsShouldSucceed = false)
        val controller = WidgetManagerController(bridge)

        // Falla la primera vez -> no debe cachear, la segunda llamada con mismo tamaño debe reintentar
        assertFalse(controller.updateWidgetSizeOptions(appWidgetId = 7, widthDp = 240, heightDp = 120))
        assertEquals(1, bridge.updateOptionsCalls)

        assertFalse(controller.updateWidgetSizeOptions(appWidgetId = 7, widthDp = 240, heightDp = 120))
        assertEquals(2, bridge.updateOptionsCalls)

        // Ahora tiene éxito -> cachea y la siguiente llamada idéntica se omite
        bridge.updateOptionsShouldSucceed = true
        assertTrue(controller.updateWidgetSizeOptions(appWidgetId = 7, widthDp = 240, heightDp = 120))
        assertEquals(3, bridge.updateOptionsCalls)

        assertTrue(controller.updateWidgetSizeOptions(appWidgetId = 7, widthDp = 240, heightDp = 120))
        assertEquals(3, bridge.updateOptionsCalls)
    }

    @Test
    fun `H deleteWidgetId y releaseCachedViews limpian el cache de tamanos para reutilizacion segura de ID`() {
        val bridge = FakeWidgetPlatformBridge(updateOptionsShouldSucceed = true)
        val controller = WidgetManagerController(bridge)

        controller.updateWidgetSizeOptions(appWidgetId = 42, widthDp = 200, heightDp = 100)
        assertEquals(1, bridge.updateOptionsCalls)

        // Al borrar el widget ID 42, si luego se reasigna el mismo ID debe volver a enviar opciones
        controller.deleteWidgetId(42)
        assertEquals(listOf(42), bridge.deletedIds)

        controller.updateWidgetSizeOptions(appWidgetId = 42, widthDp = 200, heightDp = 100)
        assertEquals(2, bridge.updateOptionsCalls)

        // releaseCachedViews también limpia cachés de tamaño
        controller.releaseCachedViews()
        controller.updateWidgetSizeOptions(appWidgetId = 42, widthDp = 200, heightDp = 100)
        assertEquals(3, bridge.updateOptionsCalls)
    }

    @Test
    fun `I buildWidgetProviderOption calcula correctamente spans min default max resize y version de Android`() {
        // API 31+ con targetCell y maxResize explícitos
        val api31 = buildWidgetProviderOption(
            meta = sampleMeta(
                minWidthDp = 100,
                minHeightDp = 100,
                targetCellWidth = 3,
                targetCellHeight = 2,
                resizeMode = AppWidgetProviderInfo.RESIZE_BOTH,
                minResizeWidthDp = 80,
                minResizeHeightDp = 90,
                maxResizeWidthDp = 320,
                maxResizeHeightDp = 380,
                supportsApi31 = true
            ),
            gridCols = 4,
            gridRows = 5,
            cellWidthDp = 80f,
            cellHeightDp = 96f
        )
        assertEquals(3, api31.defaultColSpan)
        assertEquals(2, api31.defaultRowSpan)
        assertEquals(1, api31.minColSpan)
        assertEquals(1, api31.minRowSpan)
        assertEquals(4, api31.maxColSpan)
        assertEquals(4, api31.maxRowSpan)

        // Pre-API 31 ignora targetCellWidth/Height y maxResizeWidth/Height
        val preApi31 = buildWidgetProviderOption(
            meta = sampleMeta(
                minWidthDp = 150,
                minHeightDp = 180,
                targetCellWidth = 4,
                targetCellHeight = 4,
                resizeMode = AppWidgetProviderInfo.RESIZE_HORIZONTAL,
                minResizeWidthDp = 70,
                minResizeHeightDp = 70,
                maxResizeWidthDp = 160,
                maxResizeHeightDp = 190,
                supportsApi31 = false
            ),
            gridCols = 5,
            gridRows = 6,
            cellWidthDp = 80f,
            cellHeightDp = 96f
        )
        assertEquals(2, preApi31.defaultColSpan) // ceil(150/80) = 2
        assertEquals(2, preApi31.defaultRowSpan) // ceil(180/96) = 2
        assertEquals(1, preApi31.minColSpan)
        assertEquals(5, preApi31.maxColSpan) // horizontal resize -> hasta gridCols
        assertEquals(2, preApi31.minRowSpan) // sin resize vertical -> fijo en defaultRowSpan
        assertEquals(2, preApi31.maxRowSpan)

        // Widget no redimensionable: min == default == max
        val fixed = buildWidgetProviderOption(
            meta = sampleMeta(
                targetCellWidth = 2,
                targetCellHeight = 2,
                resizeMode = AppWidgetProviderInfo.RESIZE_NONE,
                minResizeWidthDp = 50,
                minResizeHeightDp = 50,
                supportsApi31 = true
            ),
            gridCols = 4,
            gridRows = 5,
            cellWidthDp = 80f,
            cellHeightDp = 96f
        )
        assertEquals(2, fixed.minColSpan)
        assertEquals(2, fixed.defaultColSpan)
        assertEquals(2, fixed.maxColSpan)
        assertEquals(2, fixed.minRowSpan)
        assertEquals(2, fixed.defaultRowSpan)
        assertEquals(2, fixed.maxRowSpan)
    }

    @Test
    fun `I findProviderOption usa el mismo builder canonico que loadGroupedProviders`() = runTest {
        val meta = sampleMeta(
            component = "com.weather/.ClockWidget",
            targetCellWidth = 3,
            targetCellHeight = 1,
            resizeMode = AppWidgetProviderInfo.RESIZE_HORIZONTAL,
            minResizeWidthDp = 150,
            maxResizeWidthDp = 320,
            needsConfig = true,
            supportsApi31 = true
        )
        val bridge = FakeWidgetPlatformBridge(providers = listOf(meta))
        val controller = WidgetManagerController(bridge)

        val grouped = controller.loadGroupedProviders(
            gridCols = 4,
            gridRows = 5,
            cellWidthDp = 80f,
            cellHeightDp = 96f
        )
        val listedOption = grouped.single().widgets.single()
        val restoredOption = controller.findProviderOption(
            providerComponent = "com.weather/.ClockWidget",
            gridCols = 4,
            gridRows = 5,
            cellWidthDp = 80f,
            cellHeightDp = 96f
        )

        assertNotNull(restoredOption)
        assertEquals(listedOption, restoredOption)
    }

    @Test
    fun `J WidgetProviderOption y WidgetAppGroup son DTOs verdaderamente inmutables sin objetos de framework`() {
        val optionFieldTypes = WidgetProviderOption::class.java.declaredFields.map { it.type }
        assertFalse(
            "WidgetProviderOption no debe contener AppWidgetProviderInfo ni tipos mutables de Android",
            optionFieldTypes.any { it.name.contains("AppWidgetProviderInfo") || it.name.startsWith("android.") }
        )
        assertTrue(
            "Todos los campos de WidgetProviderOption deben ser primitivos, String o Boolean",
            optionFieldTypes.all { it.isPrimitive || it == String::class.java }
        )

        val groupWidgetsField = WidgetAppGroup::class.java.getDeclaredField("widgets")
        assertEquals(
            "WidgetAppGroup.widgets debe usar ImmutableList para garantizar estabilidad real en Compose",
            kotlinx.collections.immutable.ImmutableList::class.java,
            groupWidgetsField.type
        )
    }

    @Test
    fun `loadPreviewBitmap cachea resultados y onTrimMemory limpia la cache`() = runTest {
        var previewLoads = 0
        val sampleBitmap = object : ImageBitmap {
            override val width: Int = 16
            override val height: Int = 16
            override val config: ImageBitmapConfig = ImageBitmapConfig.Argb8888
            override val colorSpace = ColorSpaces.Srgb
            override val hasAlpha: Boolean = true
            override fun readPixels(
                buffer: IntArray,
                startX: Int,
                startY: Int,
                width: Int,
                height: Int,
                bufferOffset: Int,
                stride: Int
            ) = Unit
            override fun prepareToDraw() = Unit
        }
        val bridge = object : WidgetPlatformBridge {
            override fun startListening(): Boolean = true
            override fun stopListening() = Unit
            override fun hasProvider(appWidgetId: Int): Boolean = true
            override fun allocateAppWidgetId(): Int = 1
            override fun bindAppWidgetIdIfAllowed(appWidgetId: Int, providerComponent: String): Boolean = true
            override fun deleteAppWidgetId(appWidgetId: Int) = Unit
            override fun updateAppWidgetOptions(
                appWidgetId: Int,
                minWidthDp: Int,
                maxWidthDp: Int,
                minHeightDp: Int,
                maxHeightDp: Int
            ): Boolean = true
            override fun loadInstalledProviders(): List<WidgetProviderMetadata> = emptyList()
            override fun findInstalledProvider(providerComponent: String): WidgetProviderMetadata? = null
            override suspend fun loadPreviewBitmap(providerComponent: String): ImageBitmap? {
                previewLoads++
                return sampleBitmap
            }
        }
        val controller = WidgetManagerController(bridge)
        assertNotNull(controller.loadPreviewBitmap("com.a/.Widget"))
        assertNotNull(controller.loadPreviewBitmap("com.a/.Widget"))
        assertEquals(1, previewLoads)

        controller.onTrimMemory(android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN)
        assertNotNull(controller.loadPreviewBitmap("com.a/.Widget"))
        assertEquals(2, previewLoads)
    }

    @Test
    fun `canConfigure expone si el widget colocado soporta reconfiguracion`() {
        val bridge = FakeWidgetPlatformBridge().apply {
            reconfigurableIds = setOf(15)
        }
        val controller = WidgetManagerController(bridge)

        assertTrue(controller.canConfigure(15))
        assertFalse(controller.canConfigure(16))
    }

    @Test
    fun `widget host solo intercepta UP o CANCEL tras long press y bloquea long press al moverse`() {
        // Sin long-press activo, los clics y scrolls internos del RemoteViews no se interceptan
        assertFalse(ar.carpincho.launcher.widgets.shouldInterceptWidgetTouch(false, android.view.MotionEvent.ACTION_UP))
        assertFalse(ar.carpincho.launcher.widgets.shouldInterceptWidgetTouch(false, android.view.MotionEvent.ACTION_MOVE))

        // Con long-press activo, intercepta UP/CANCEL para no disparar clic interno al soltar
        assertTrue(ar.carpincho.launcher.widgets.shouldInterceptWidgetTouch(true, android.view.MotionEvent.ACTION_UP))
        assertTrue(ar.carpincho.launcher.widgets.shouldInterceptWidgetTouch(true, android.view.MotionEvent.ACTION_CANCEL))
        assertFalse(ar.carpincho.launcher.widgets.shouldInterceptWidgetTouch(true, android.view.MotionEvent.ACTION_MOVE))

        // Si el dedo se movió más allá del slop o no está adjunto, no dispara long-press
        assertTrue(ar.carpincho.launcher.widgets.shouldTriggerWidgetLongPress(movedBeyondSlop = false, isAttachedToWindow = true))
        assertFalse(ar.carpincho.launcher.widgets.shouldTriggerWidgetLongPress(movedBeyondSlop = true, isAttachedToWindow = true))
        assertFalse(ar.carpincho.launcher.widgets.shouldTriggerWidgetLongPress(movedBeyondSlop = false, isAttachedToWindow = false))
    }

    @Test
    fun `startListening solo marca escucha activa tras exito del bridge y permite reintento`() {
        var failStart = true
        var startCalls = 0
        var stopCalls = 0
        val bridge = object : WidgetPlatformBridge {
            override fun startListening(): Boolean {
                startCalls++
                return !failStart
            }
            override fun stopListening() {
                stopCalls++
            }
            override fun hasProvider(appWidgetId: Int): Boolean = true
            override fun allocateAppWidgetId(): Int = 1
            override fun bindAppWidgetIdIfAllowed(appWidgetId: Int, providerComponent: String): Boolean = true
            override fun deleteAppWidgetId(appWidgetId: Int) = Unit
            override fun updateAppWidgetOptions(
                appWidgetId: Int,
                minWidthDp: Int,
                maxWidthDp: Int,
                minHeightDp: Int,
                maxHeightDp: Int
            ): Boolean = true
            override fun loadInstalledProviders(): List<WidgetProviderMetadata> = emptyList()
            override fun findInstalledProvider(providerComponent: String): WidgetProviderMetadata? = null
        }
        val controller = WidgetManagerController(bridge)

        assertFalse(controller.startListening())
        assertEquals(1, startCalls)
        assertFalse(controller.isListeningActive)

        // Como no quedó escuchando, stopListening no debe propagar ni impedir el reintento
        controller.stopListening()
        assertEquals(0, stopCalls)

        failStart = false
        assertTrue(controller.startListening())
        assertEquals(2, startCalls)
        assertTrue(controller.isListeningActive)

        // Con escucha activa incrementa el conteo sin volver a llamar startListening en el bridge
        assertTrue(controller.startListening())
        assertEquals(2, startCalls)

        // El primer stopListening mantiene viva la escucha para la segunda pantalla
        controller.stopListening()
        assertEquals(0, stopCalls)
        assertTrue(controller.isListeningActive)

        // Recién al soltar el último consumidor se detiene el bridge
        controller.stopListening()
        assertEquals(1, stopCalls)
        assertFalse(controller.isListeningActive)

        // Stops extra son inocuos y no dejan el conteo negativo
        controller.stopListening()
        assertEquals(1, stopCalls)
        assertFalse(controller.isListeningActive)
    }

    @Test
    fun `PendingWidgetTransactionStore persiste y limpia transaccion ante descarte de savedInstanceState`() {
        val dir = kotlin.io.path.createTempDirectory("pending_widget_tx_test").toFile()
        try {
            val file = java.io.File(dir, "pending_widget_tx.json")
            val store = ar.carpincho.launcher.widgets.PendingWidgetTransactionStore(file)
            val tx = ar.carpincho.launcher.widgets.PendingWidgetTransaction(
                mode = ar.carpincho.launcher.widgets.PendingWidgetMode.CONFIGURE,
                appWidgetId = 42,
                providerComponent = "com.example/.ClockWidget",
                colSpan = 4,
                rowSpan = 2,
                targetPageIndex = 1,
                gridCols = 8,
                gridRows = 4,
                cellWidthDp = 120f,
                cellHeightDp = 135f
            )

            assertTrue(store.save(tx))
            val reloaded = ar.carpincho.launcher.widgets.PendingWidgetTransactionStore(file).load()
            assertEquals(tx, reloaded)

            store.clear()
            assertEquals(null, ar.carpincho.launcher.widgets.PendingWidgetTransactionStore(file).load())

            file.writeText("{corrupt json")
            assertEquals(null, store.load())
        } finally {
            dir.deleteRecursively()
        }
    }
}
