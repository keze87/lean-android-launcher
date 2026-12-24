/**
 * Qué hace: Helpers puros de cálculo de escala, atajos, gestos y backdrop del home extraídos de LauncherRoot.
 * Cómo se usa: Consumidos desde LauncherRoot y cubiertos por tests unitarios sin Android.
 */
package ar.carpincho.launcher.ui.home

import androidx.compose.ui.input.key.Key

internal fun computeEditModePageScale(isEditMode: Boolean): Float = if (isEditMode) 0.88f else 1f

internal fun resolveMouseWheelPageDelta(scrollDeltaX: Float, scrollDeltaY: Float): Int = when {
    scrollDeltaX > 0.2f -> 1
    scrollDeltaX < -0.2f -> -1
    else -> 0
}

internal fun isSearchShortcut(key: Key, isCtrlPressed: Boolean): Boolean =
    isCtrlPressed && key == Key.F

/**
 * Indica si arrastrar al borde derecho debe ofrecer crear una nueva pantalla al final.
 */
internal fun shouldOfferNewPageOnEdgeMove(
    isCyclic: Boolean,
    pageCount: Int,
    currentPageIndex: Int,
    delta: Int
): Boolean {
    if (delta <= 0 || pageCount <= 0) return false
    return if (isCyclic) pageCount <= 1 else currentPageIndex + delta >= pageCount
}

/**
 * Indica si conviene grabar la escena completa (fondo + íconos + widgets) para overlays glass flotantes.
 */
internal fun shouldRecordSceneBackdrop(
    needsGlassBackdrop: Boolean,
    isFolderOpen: Boolean,
    isSearchOpen: Boolean,
    isWeatherOpen: Boolean = false,
    isWidgetPickerOpen: Boolean = false,
    isContextMenuOpen: Boolean = false,
    isAddAppOpen: Boolean = false
): Boolean = needsGlassBackdrop && (
    isFolderOpen || isSearchOpen || isWeatherOpen || isWidgetPickerOpen || isContextMenuOpen || isAddAppOpen
)

/**
 * Evita disparar gestos verticales del home (buscador/notificaciones) cuando se interactúa con un widget scrolleable.
 */
internal fun shouldTriggerHomeVerticalGesture(
    isEditMode: Boolean,
    isTouchingScrollableWidget: Boolean,
    alreadyTriggered: Boolean
): Boolean = !isEditMode && !isTouchingScrollableWidget && !alreadyTriggered

/**
 * Indica si el escritorio inicial está listo para reportar TTFD (estado persistido restaurado y catálogo inicial cargado).
 * No espera a todos los iconos ni a tareas secundarias de fondo/red para no inflar artificialmente el TTFD.
 */
fun isInitialWorkspaceReady(
    isPersistedStateLoaded: Boolean,
    appsCatalogVersion: Long
): Boolean = isPersistedStateLoaded && appsCatalogVersion > 0L
