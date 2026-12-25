/**
 * Qué hace: Pruebas TDD para escalado de íconos en tablet, límites de grilla, carpetas, altura reservada del dock y formato de temperatura.
 * Cómo se usa: Ejecutar con ./gradlew testDebugUnitTest.
 */
package ar.carpincho.launcher

import ar.carpincho.launcher.domain.model.DockConfig
import ar.carpincho.launcher.domain.model.GridConfig
import ar.carpincho.launcher.domain.model.LayoutProfile
import ar.carpincho.launcher.domain.model.PageIndicatorStyle
import ar.carpincho.launcher.domain.model.defaultWeatherClockSpanFor
import ar.carpincho.launcher.ui.components.computeFolderOverlayLayoutSpec
import ar.carpincho.launcher.ui.components.formatTemperatureDisplay
import ar.carpincho.launcher.ui.home.LauncherDimens
import ar.carpincho.launcher.ui.home.computeDockDragTargetIndex
import ar.carpincho.launcher.ui.home.computeEditModeTopBarSpec
import ar.carpincho.launcher.ui.home.computeEffectiveGridIconSizeDp
import ar.carpincho.launcher.ui.search.computeAppSearchGridSpec
import ar.carpincho.launcher.ui.widgets.computeWidgetPickerLayoutSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TabletLayoutSizingTest {

    @Test
    fun `GridConfig permite iconos de hasta 120dp y el perfil tablet arranca con tamano generoso`() {
        assertEquals(120, GridConfig(iconSizeDp = 120).normalized().iconSizeDp)
        assertEquals(120, GridConfig(iconSizeDp = 160).normalized().iconSizeDp)
        assertEquals(36, GridConfig(iconSizeDp = 12).normalized().iconSizeDp)
        assertTrue(GridConfig.defaultFor(LayoutProfile.EXPANDED_LANDSCAPE).iconSizeDp >= 72)
    }

    @Test
    fun `computeEffectiveGridIconSizeDp usa el tamano configurado en tablet y acota sin recortar en celdas chicas`() {
        val tabletIcon = computeEffectiveGridIconSizeDp(
            configuredIconSizeDp = 104,
            cellWidthDp = 140f,
            cellHeightDp = 128f,
            showLabels = true,
            labelGapDp = 4
        )
        assertEquals(104f, tabletIcon, 0.1f)

        val crampedWithLabels = computeEffectiveGridIconSizeDp(
            configuredIconSizeDp = 120,
            cellWidthDp = 82f,
            cellHeightDp = 92f,
            showLabels = true,
            labelGapDp = 4
        )
        assertTrue(crampedWithLabels <= 70f)
        assertTrue(crampedWithLabels >= 24f)

        val crampedNoLabels = computeEffectiveGridIconSizeDp(
            configuredIconSizeDp = 120,
            cellWidthDp = 82f,
            cellHeightDp = 92f,
            showLabels = false,
            labelGapDp = 4
        )
        assertEquals(82f, crampedNoLabels, 0.1f)
    }

    @Test
    fun `computeFolderOverlayLayoutSpec escala ancho e iconos en tablet y acomoda 4 columnas abajo en telefonos`() {
        val tabletFolder = computeFolderOverlayLayoutSpec(
            folderColumns = 4,
            gridIconSizeDp = 96,
            availableWidthDp = 1024f
        )
        assertTrue(tabletFolder.anchorBottom)
        assertTrue(tabletFolder.maxCardWidthDp > 460)
        assertTrue(tabletFolder.iconSizeDp >= 72)

        val narrowPhone4Cols = computeFolderOverlayLayoutSpec(
            folderColumns = 4,
            gridIconSizeDp = 62,
            availableWidthDp = 360f
        )
        assertTrue(narrowPhone4Cols.anchorBottom)
        assertTrue(narrowPhone4Cols.horizontalOuterPaddingDp <= 12)
        assertTrue(narrowPhone4Cols.cardInnerPaddingHorizontalDp <= 12)
        assertTrue(
            "En teléfono de 360dp con 4 columnas el ícono (${narrowPhone4Cols.iconSizeDp}dp) debe entrar cómodo sin recortar",
            narrowPhone4Cols.iconSizeDp in 48..58
        )
        val totalGridWidthOn360 = 360f -
            narrowPhone4Cols.horizontalOuterPaddingDp * 2f -
            narrowPhone4Cols.cardInnerPaddingHorizontalDp * 2f
        val minRequiredFor4Cols = 4f * (narrowPhone4Cols.iconSizeDp + narrowPhone4Cols.cellHorizontalPaddingDp * 2f) +
            3f * narrowPhone4Cols.gridHorizontalSpacingDp
        assertTrue(
            "4 columnas ($minRequiredFor4Cols dp) deben entrar holgadas dentro de $totalGridWidthOn360 dp",
            minRequiredFor4Cols <= totalGridWidthOn360 - 20f
        )

        val widePhone4Cols = computeFolderOverlayLayoutSpec(
            folderColumns = 4,
            gridIconSizeDp = 62,
            availableWidthDp = 412f
        )
        assertTrue(widePhone4Cols.iconSizeDp in 54..62)
    }

    @Test
    fun `computeDockReservedHeightDp acompana iconos grandes del dock`() {
        val smallDock = LauncherDimens.computeDockReservedHeightDp(DockConfig(iconSizeDp = 60))
        val largeDock = LauncherDimens.computeDockReservedHeightDp(
            DockConfig(iconSizeDp = 108, paddingTopDp = 8, paddingBottomDp = 10)
        )
        assertTrue(smallDock >= LauncherDimens.DOCK_RESERVED_HEIGHT_DP)
        assertTrue(largeDock > smallDock)
    }

    @Test
    fun `formatTemperatureDisplay no duplica simbolo de grado cuando ya viene con C o F`() {
        assertEquals("20°C", formatTemperatureDisplay("20°C"))
        assertEquals("+19°C", formatTemperatureDisplay("+19°C"))
        assertEquals("72°F", formatTemperatureDisplay("72°F"))
        assertEquals("20°", formatTemperatureDisplay("20"))
        assertEquals("", formatTemperatureDisplay("  "))
    }

    @Test
    fun `computeEditModeTopBarSpec agranda iconos y muestra etiquetas en todos los botones en tablet`() {
        val tablet = computeEditModeTopBarSpec(availableWidthDp = 960f)
        assertTrue(tablet.showAllActionLabels)
        assertTrue(!tablet.useTwoRowLayout)
        assertTrue(tablet.iconButtonSizeDp >= 48)
        assertTrue(tablet.iconSizeDp >= 20)
        assertTrue(tablet.buttonIconSizeDp >= 18)

        val phone = computeEditModeTopBarSpec(availableWidthDp = 390f)
        assertTrue(!phone.showAllActionLabels)
        assertTrue(phone.useTwoRowLayout)
        assertTrue(phone.iconButtonSizeDp >= 48)
        assertTrue(phone.iconSizeDp >= 20)
        assertTrue(phone.buttonIconSizeDp >= 18)
    }

    @Test
    fun `computeWidgetPickerLayoutSpec amplia ancho alto y columnas en tablets`() {
        val tablet = computeWidgetPickerLayoutSpec(screenWidthDp = 1024f, screenHeightDp = 768f)
        assertTrue(tablet.sheetMaxWidthDp > 640)
        assertTrue(tablet.listMaxHeightDp >= 480)
        assertEquals(2, tablet.gridColumns)

        val phone = computeWidgetPickerLayoutSpec(screenWidthDp = 390f, screenHeightDp = 844f)
        assertEquals(640, phone.sheetMaxWidthDp)
        assertEquals(1, phone.gridColumns)
        assertTrue(phone.listMaxHeightDp >= 360)
    }

    @Test
    fun `computeAppSearchGridSpec usa iconos mas grandes y celdas mas anchas en tablet`() {
        val tablet = computeAppSearchGridSpec(availableWidthDp = 1024f, configuredIconSizeDp = 84)
        assertTrue(tablet.iconSizeDp >= 68)
        assertTrue(tablet.minCellWidthDp >= 116)
        assertEquals(2, tablet.labelMaxLines)

        val phone = computeAppSearchGridSpec(availableWidthDp = 390f, configuredIconSizeDp = 54)
        assertTrue(phone.iconSizeDp >= 54)
        assertTrue(phone.minCellWidthDp >= 92)
        assertEquals(2, phone.labelMaxLines)
    }

    @Test
    fun `EXPANDED_LANDSCAPE usa 4 filas 8 columnas e iconos de 72dp sin aplastarse en tablet 1280x720`() {
        val tabletGrid = GridConfig.defaultFor(LayoutProfile.EXPANDED_LANDSCAPE)
        assertEquals(8, tabletGrid.columns)
        assertEquals(4, tabletGrid.rows)
        assertEquals(72, tabletGrid.iconSizeDp)
        assertEquals(5, tabletGrid.folderColumns)
        assertEquals(4, tabletGrid.folderRows)

        val tabletDock = DockConfig.defaultFor(LayoutProfile.EXPANDED_LANDSCAPE)
        assertEquals(8, tabletDock.maxSlots)
        assertEquals(68, tabletDock.iconSizeDp)

        val cellW = (1280f - tabletGrid.marginHorizontalDp * 2f - tabletGrid.horizontalSpacingDp * (tabletGrid.columns - 1)) / tabletGrid.columns
        val dockReserved = LauncherDimens.computeDockReservedHeightDp(tabletDock)
        val cellH = (720f - dockReserved - tabletGrid.marginVerticalDp * 2f - tabletGrid.verticalSpacingDp * (tabletGrid.rows - 1)) / tabletGrid.rows
        val effectiveIcon = computeEffectiveGridIconSizeDp(
            configuredIconSizeDp = tabletGrid.iconSizeDp,
            cellWidthDp = cellW,
            cellHeightDp = cellH,
            showLabels = tabletGrid.showLabels,
            labelGapDp = tabletGrid.iconLabelGapDp
        )
        assertTrue("El ícono en tablet 1280x720 ($effectiveIcon dp) no debe aplastarse por debajo de 68dp", effectiveIcon >= 68f)
    }

    @Test
    fun `computeFolderOverlayLayoutSpec achica columnas y ancho cuando la carpeta tiene menos apps que folderColumns`() {
        val phoneFull6 = computeFolderOverlayLayoutSpec(
            folderColumns = 6,
            gridIconSizeDp = 62,
            availableWidthDp = 411f,
            itemCount = 8
        )
        assertEquals(6, phoneFull6.effectiveColumns)

        val phoneCompact3 = computeFolderOverlayLayoutSpec(
            folderColumns = 6,
            gridIconSizeDp = 62,
            availableWidthDp = 411f,
            itemCount = 3
        )
        assertEquals(3, phoneCompact3.effectiveColumns)
        assertTrue(
            "Con 3 apps en carpeta de 6 cols el ancho (${phoneCompact3.maxCardWidthDp}) debe ser menor al completo (${phoneFull6.maxCardWidthDp})",
            phoneCompact3.maxCardWidthDp < phoneFull6.maxCardWidthDp
        )
        assertTrue(
            "Con 3 apps en teléfono de 411dp el ancho (${phoneCompact3.maxCardWidthDp}) debe ser menor a ${411 - 24}",
            phoneCompact3.maxCardWidthDp < 411 - 24
        )
        assertTrue(
            "Con 3 apps los íconos (${phoneCompact3.iconSizeDp}dp) deben mantenerse cómodos",
            phoneCompact3.iconSizeDp >= 56
        )

        val tabletFull6 = computeFolderOverlayLayoutSpec(
            folderColumns = 6,
            gridIconSizeDp = 72,
            availableWidthDp = 1024f,
            itemCount = 8
        )
        val tabletCompact3 = computeFolderOverlayLayoutSpec(
            folderColumns = 6,
            gridIconSizeDp = 72,
            availableWidthDp = 1024f,
            itemCount = 3
        )
        assertEquals(3, tabletCompact3.effectiveColumns)
        assertTrue(tabletCompact3.maxCardWidthDp < tabletFull6.maxCardWidthDp)

        val singleView = computeFolderOverlayLayoutSpec(
            folderColumns = 6,
            gridIconSizeDp = 62,
            availableWidthDp = 411f,
            itemCount = 1,
            isEditMode = false
        )
        assertEquals(1, singleView.effectiveColumns)
        assertTrue(singleView.maxCardWidthDp >= 220)

        val singleEdit = computeFolderOverlayLayoutSpec(
            folderColumns = 6,
            gridIconSizeDp = 62,
            availableWidthDp = 411f,
            itemCount = 1,
            isEditMode = true
        )
        assertEquals(1, singleEdit.effectiveColumns)
        assertTrue(singleEdit.maxCardWidthDp >= 280)
    }

    @Test
    fun `LayoutProfile resolve distingue telefono horizontal de tablet usando lado corto y alto`() {
        assertEquals(LayoutProfile.COMPACT_LANDSCAPE, LayoutProfile.resolve(widthDp = 900, heightDp = 400))
        assertEquals(LayoutProfile.COMPACT_PORTRAIT, LayoutProfile.resolve(widthDp = 400, heightDp = 900))
        assertEquals(LayoutProfile.EXPANDED_LANDSCAPE, LayoutProfile.resolve(widthDp = 1280, heightDp = 800))
        assertEquals(LayoutProfile.EXPANDED_PORTRAIT, LayoutProfile.resolve(widthDp = 800, heightDp = 1280))
        assertEquals(LayoutProfile.EXPANDED_PORTRAIT, LayoutProfile.resolve(widthDp = 673, heightDp = 841))
        assertEquals(LayoutProfile.COMPACT_LANDSCAPE, LayoutProfile.resolve(widthDp = 600, heightDp = 400))
        assertEquals(LayoutProfile.COMPACT_LANDSCAPE, LayoutProfile.resolve(widthDp = 840, heightDp = 500))
        assertEquals(LayoutProfile.COMPACT_PORTRAIT, LayoutProfile.resolve(widthDp = 360, heightDp = 800))
        assertEquals(LayoutProfile.COMPACT_PORTRAIT, LayoutProfile.resolve(widthDp = 420, heightDp = 800))
        assertEquals(LayoutProfile.EXPANDED_PORTRAIT, LayoutProfile.resolve(widthDp = 600, heightDp = 600))
        assertEquals(LayoutProfile.EXPANDED_PORTRAIT, LayoutProfile.resolve(widthDp = 640, heightDp = 800))
        assertEquals(LayoutProfile.EXPANDED_PORTRAIT, LayoutProfile.resolve(widthDp = 768, heightDp = 1024))
        assertEquals(LayoutProfile.EXPANDED_PORTRAIT, LayoutProfile.resolve(widthDp = 860, heightDp = 1400))
        assertEquals(LayoutProfile.EXPANDED_LANDSCAPE, LayoutProfile.resolve(widthDp = 1024, heightDp = 768))
        assertEquals(LayoutProfile.EXPANDED_LANDSCAPE, LayoutProfile.resolve(widthDp = 1280, heightDp = 720))

        val compactLandscapeGrid = GridConfig.defaultFor(LayoutProfile.COMPACT_LANDSCAPE)
        assertEquals(6, compactLandscapeGrid.columns)
        assertEquals(3, compactLandscapeGrid.rows)
        val compactLandscapeDock = DockConfig.defaultFor(LayoutProfile.COMPACT_LANDSCAPE)
        assertEquals(5, compactLandscapeDock.maxSlots)

        val landscapePhoneMetrics = ar.carpincho.launcher.domain.model.WindowSpec.resolve(
            widthDp = 900,
            heightDp = 400
        )
        assertEquals(
            ar.carpincho.launcher.domain.model.WindowWidthTier.COMPACT,
            landscapePhoneMetrics.widthTier
        )

        val portraitGrid = GridConfig.defaultFor(LayoutProfile.EXPANDED_PORTRAIT)
        assertEquals(6, portraitGrid.columns)
        assertEquals(6, portraitGrid.rows)
        assertEquals(68, portraitGrid.iconSizeDp)
        assertEquals(5, portraitGrid.folderColumns)
        assertEquals(5, portraitGrid.folderRows)

        val portraitDock = DockConfig.defaultFor(LayoutProfile.EXPANDED_PORTRAIT)
        assertEquals(7, portraitDock.maxSlots)
        assertEquals(64, portraitDock.iconSizeDp)
    }

    @Test
    fun `resolveEffectivePageIndicatorStyle cambia a PILL con 8 o mas paginas en pantalla angosta`() {
        assertEquals(
            PageIndicatorStyle.DOTS,
            ar.carpincho.launcher.ui.home.resolveEffectivePageIndicatorStyle(
                style = PageIndicatorStyle.DOTS,
                pageCount = 5,
                availableWidthDp = 360f
            )
        )
        assertEquals(
            PageIndicatorStyle.PILL,
            ar.carpincho.launcher.ui.home.resolveEffectivePageIndicatorStyle(
                style = PageIndicatorStyle.DOTS,
                pageCount = 8,
                availableWidthDp = 360f
            )
        )
        assertEquals(
            PageIndicatorStyle.DOTS,
            ar.carpincho.launcher.ui.home.resolveEffectivePageIndicatorStyle(
                style = PageIndicatorStyle.DOTS,
                pageCount = 8,
                availableWidthDp = 720f
            )
        )
        assertEquals(
            PageIndicatorStyle.HIDDEN,
            ar.carpincho.launcher.ui.home.resolveEffectivePageIndicatorStyle(
                style = PageIndicatorStyle.HIDDEN,
                pageCount = 9,
                availableWidthDp = 360f
            )
        )
    }

    @Test
    fun `defaultWeatherClockSpanFor usa 4x2 en tablets y 4x1 en telefonos`() {
        assertEquals(4 to 1, defaultWeatherClockSpanFor(4))
        assertEquals(4 to 2, defaultWeatherClockSpanFor(6))
        assertEquals(4 to 2, defaultWeatherClockSpanFor(8))
    }

    @Test
    fun `computeDockDragTargetIndex calcula destino de reordenamiento con clamp seguro`() {
        assertEquals(2, computeDockDragTargetIndex(startIndex = 0, dragOffsetXPx = 180f, slotStepPx = 80f, itemCount = 8))
        assertEquals(0, computeDockDragTargetIndex(startIndex = 2, dragOffsetXPx = -400f, slotStepPx = 80f, itemCount = 8))
        assertEquals(7, computeDockDragTargetIndex(startIndex = 5, dragOffsetXPx = 500f, slotStepPx = 80f, itemCount = 8))
    }

    @Test
    fun `computeGridCellMetrics nunca desborda el contenedor ni siquiera con grilla 10x10 en split-screen`() {
        val scenarios = listOf(
            Triple(332f, 520f, 10 to 10), // teléfono 360dp con 10x10
            Triple(560f, 360f, 8 to 6),   // split-screen horizontal
            Triple(760f, 440f, 10 to 10), // tablet chica landscape
            Triple(1064f, 540f, 8 to 4)   // tablet 1280x720
        )
        for ((maxW, maxH, dims) in scenarios) {
            val (cols, rows) = dims
            val metrics = ar.carpincho.launcher.ui.home.computeGridCellMetrics(
                maxWidthDp = maxW,
                maxHeightDp = maxH,
                columns = cols,
                rows = rows,
                desiredHGapDp = 12f,
                desiredVGapDp = 12f
            )
            val totalW = cols * metrics.cellWidthDp + (cols - 1) * metrics.hGapDp
            val totalH = rows * metrics.cellHeightDp + (rows - 1) * metrics.vGapDp
            assertTrue("Ancho total $totalW no debe exceder $maxW", totalW <= maxW + 0.01f)
            assertTrue("Alto total $totalH no debe exceder $maxH", totalH <= maxH + 0.01f)
        }
    }

    @Test
    fun `computeEffectiveGridIconSizeDp con fontScale 200 por ciento no desborda celda chica`() {
        val iconSize = computeEffectiveGridIconSizeDp(
            configuredIconSizeDp = 62,
            cellWidthDp = 64f,
            cellHeightDp = 56f,
            showLabels = true,
            labelGapDp = 4,
            fontScale = 2.0f
        )
        // Con label de 18*2 = 36dp en celda de 56dp, el ícono debe encogerse para que ícono + etiqueta quepan
        assertTrue("iconSize=$iconSize debe dejar lugar para la etiqueta sin recortar", iconSize + 36f <= 56.5f)
    }

    @Test
    fun `WindowSpec limita ancho maximo de grilla y dock en pantallas ultra anchas`() {
        val compact = ar.carpincho.launcher.domain.model.WindowSpec.resolve(390, 844)
        val medium = ar.carpincho.launcher.domain.model.WindowSpec.resolve(768, 1024)
        val expanded = ar.carpincho.launcher.domain.model.WindowSpec.resolve(1440, 900)

        assertEquals(ar.carpincho.launcher.domain.model.WindowWidthTier.COMPACT, compact.widthTier)
        assertEquals(ar.carpincho.launcher.domain.model.WindowWidthTier.MEDIUM, medium.widthTier)
        assertEquals(ar.carpincho.launcher.domain.model.WindowWidthTier.EXPANDED, expanded.widthTier)
        assertTrue(expanded.maxGridWidthDp <= 1120)
        assertEquals(1120f, ar.carpincho.launcher.ui.home.computeMaxDockWidthDp(1440f), 0.1f)
        assertEquals(720f, ar.carpincho.launcher.ui.home.computeMaxDockWidthDp(720f), 0.1f)
        assertEquals(390f, ar.carpincho.launcher.ui.home.computeMaxDockWidthDp(390f), 0.1f)

        val folderMedium = computeFolderOverlayLayoutSpec(folderColumns = 6, gridIconSizeDp = 72, availableWidthDp = 720f, itemCount = 12)
        assertTrue(folderMedium.maxCardWidthDp <= medium.folderMaxWidthDp)
    }

    @Test
    fun `computeHomeLayout unifica geometria para telefonos tablets foldables split screen e insets`() {
        val devices = listOf(
            400f to 900f,
            900f to 400f,
            1280f to 800f,
            800f to 1280f,
            673f to 841f,
            600f to 400f
        )
        for ((w, h) in devices) {
            val profile = LayoutProfile.resolve(w.toInt(), h.toInt())
            val spec = ar.carpincho.launcher.ui.home.computeHomeLayout(
                windowWidthDp = w,
                windowHeightDp = h,
                insets = ar.carpincho.launcher.ui.home.HomeWindowInsetsDp(top = 24f, bottom = 16f, start = 0f, end = 0f),
                gridConfig = GridConfig.defaultFor(profile),
                dockConfig = DockConfig.defaultFor(profile).copy(position = ar.carpincho.launcher.domain.model.DockPosition.AUTO),
                fontScale = 1f
            )
            assertTrue("cellWidth positive for ${w}x$h", spec.cellWidthDp > 32f)
            assertTrue("cellHeight positive for ${w}x$h", spec.cellHeightDp > 32f)
            assertTrue("icon fits cell for ${w}x$h", spec.effectiveIconSizeDp <= minOf(spec.cellWidthDp, spec.cellHeightDp) + 0.5f)
            assertTrue("labelFontSp in 12..15 for ${w}x$h", spec.labelFontSp in 12f..15f)
            assertTrue("labelSlotHeightDp >= labelFontSp", spec.labelSlotHeightDp >= spec.labelFontSp + 4f)
            val expectedPlacement = if (w / h > 1.3f) {
                ar.carpincho.launcher.domain.model.DockPlacement.END
            } else {
                ar.carpincho.launcher.domain.model.DockPlacement.BOTTOM
            }
            assertEquals("dockPlacement for ${w}x$h", expectedPlacement, spec.dockPlacement)
        }

        // Display cutout reduces available width
        val noCutout = ar.carpincho.launcher.ui.home.computeHomeLayout(
            windowWidthDp = 900f,
            windowHeightDp = 400f,
            insets = ar.carpincho.launcher.ui.home.HomeWindowInsetsDp(),
            gridConfig = GridConfig.defaultFor(LayoutProfile.COMPACT_LANDSCAPE),
            dockConfig = DockConfig.defaultFor(LayoutProfile.COMPACT_LANDSCAPE)
        )
        val withCutout = ar.carpincho.launcher.ui.home.computeHomeLayout(
            windowWidthDp = 900f,
            windowHeightDp = 400f,
            insets = ar.carpincho.launcher.ui.home.HomeWindowInsetsDp(start = 48f, end = 48f),
            gridConfig = GridConfig.defaultFor(LayoutProfile.COMPACT_LANDSCAPE),
            dockConfig = DockConfig.defaultFor(LayoutProfile.COMPACT_LANDSCAPE)
        )
        assertTrue(withCutout.gridWidthDp < noCutout.gridWidthDp)

        val compactShapes = ar.carpincho.launcher.ui.home.LauncherShapeTokens.forWidth(400f)
        val expandedShapes = ar.carpincho.launcher.ui.home.LauncherShapeTokens.forWidth(1280f)
        assertTrue(expandedShapes.cardCornerDp > compactShapes.cardCornerDp)
    }

    @Test
    fun `computeDockMetrics mantiene touch target minimo de 48dp y activa scroll en lugar de achicar a 22dp`() {
        val metrics = ar.carpincho.launcher.ui.home.computeDockMetrics(
            itemCount = 12,
            availableWidthDp = 340f,
            desiredIconDp = 60f
        )
        assertTrue("slotWidthDp=${metrics.slotWidthDp} debe ser >= 48dp", metrics.slotWidthDp >= 48f)
        assertTrue("iconSizeDp=${metrics.iconSizeDp} no debe achicarse a 22dp", metrics.iconSizeDp >= 40f)
        assertTrue("Con 12 ítems en 340dp debe activar scroll", metrics.isScrollable)
    }

    @Test
    fun `resolveGridRenderMetrics reutiliza HomeLayoutSpec cuando entra y ajusta solo si el contenedor real es menor`() {
        val cfg = GridConfig.defaultFor(LayoutProfile.COMPACT_PORTRAIT)
        val dockCfg = DockConfig.defaultFor(LayoutProfile.COMPACT_PORTRAIT)
        val homeLayout = ar.carpincho.launcher.ui.home.computeHomeLayout(
            windowWidthDp = 412f,
            windowHeightDp = 915f,
            gridConfig = cfg,
            dockConfig = dockCfg
        )
        val reused = ar.carpincho.launcher.ui.home.resolveGridRenderMetrics(
            maxWidthDp = homeLayout.gridWidthDp + 4f,
            maxHeightDp = homeLayout.gridHeightDp + 4f,
            gridConfig = cfg,
            homeLayout = homeLayout,
            fontScale = 1f
        )
        assertEquals(homeLayout.cellWidthDp, reused.cellWidthDp, 0.001f)
        assertEquals(homeLayout.cellHeightDp, reused.cellHeightDp, 0.001f)
        assertEquals(homeLayout.effectiveIconSizeDp, reused.effectiveIconSizeDp, 0.001f)

        val constrained = ar.carpincho.launcher.ui.home.resolveGridRenderMetrics(
            maxWidthDp = homeLayout.gridWidthDp,
            maxHeightDp = homeLayout.gridHeightDp - 80f,
            gridConfig = cfg,
            homeLayout = homeLayout,
            fontScale = 1f
        )
        val totalHeight = constrained.cellHeightDp * cfg.rows + constrained.vGapDp * (cfg.rows - 1)
        assertTrue("La grilla no debe desbordar la altura real del contenedor: $totalHeight", totalHeight <= homeLayout.gridHeightDp - 80f + 0.5f)
        assertTrue(constrained.effectiveIconSizeDp <= homeLayout.effectiveIconSizeDp + 0.001f)

        // Si el contenedor real es más alto (por ejemplo, 1 sola página sin indicador ni barra de búsqueda),
        // la grilla debe llenar la altura real y no dejar un hueco fantasma arriba del dock
        val tallerHeight = homeLayout.gridHeightDp + 72f
        val expanded = ar.carpincho.launcher.ui.home.resolveGridRenderMetrics(
            maxWidthDp = homeLayout.gridWidthDp,
            maxHeightDp = tallerHeight,
            gridConfig = cfg,
            homeLayout = homeLayout,
            fontScale = 1f
        )
        val expandedTotalHeight = expanded.cellHeightDp * cfg.rows + expanded.vGapDp * (cfg.rows - 1)
        assertEquals(tallerHeight, expandedTotalHeight, 1f)
    }

    @Test
    fun `computeHomeLayout no reserva espacio para indicador de pagina cuando no corresponde mostrarlo`() {
        val cfg = GridConfig.defaultFor(LayoutProfile.COMPACT_PORTRAIT)
        val dockCfg = DockConfig.defaultFor(LayoutProfile.COMPACT_PORTRAIT)
        val withIndicator = ar.carpincho.launcher.ui.home.computeHomeLayout(
            windowWidthDp = 412f,
            windowHeightDp = 915f,
            gridConfig = cfg,
            dockConfig = dockCfg,
            showPageIndicator = true
        )
        val withoutIndicator = ar.carpincho.launcher.ui.home.computeHomeLayout(
            windowWidthDp = 412f,
            windowHeightDp = 915f,
            gridConfig = cfg,
            dockConfig = dockCfg,
            showPageIndicator = false
        )
        assertEquals(28f, withoutIndicator.gridHeightDp - withIndicator.gridHeightDp, 0.1f)
    }
}
