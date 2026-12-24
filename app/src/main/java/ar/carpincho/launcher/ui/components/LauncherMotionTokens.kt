/**
 * Qué hace: Tokens unificados de animación por resorte (carpetas, hojas, buscador, modo edición) y helper de movimiento reducido.
 * Cómo se usa: Consumir LauncherMotionTokens y resolveEditJiggleDegrees desde LauncherRoot, HomeGridPage, FolderOverlay y hojas.
 */
package ar.carpincho.launcher.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring

object LauncherMotionTokens {
    const val FolderSpringDamping = 0.86f
    const val FolderSpringStiffness = Spring.StiffnessMedium

    const val SheetSpringDamping = 0.88f
    const val SheetSpringStiffness = Spring.StiffnessMediumLow

    const val SearchSpringDamping = 0.88f
    const val SearchSpringStiffness = Spring.StiffnessMediumLow

    const val EditModeSpringDamping = 0.85f
    const val EditModeSpringStiffness = Spring.StiffnessMedium

    fun <T> folderSpring(): SpringSpec<T> = spring(
        dampingRatio = FolderSpringDamping,
        stiffness = FolderSpringStiffness
    )

    fun <T> sheetSpring(): SpringSpec<T> = spring(
        dampingRatio = SheetSpringDamping,
        stiffness = SheetSpringStiffness
    )

    fun <T> searchSpring(): SpringSpec<T> = spring(
        dampingRatio = SearchSpringDamping,
        stiffness = SearchSpringStiffness
    )

    fun <T> editModeSpring(): SpringSpec<T> = spring(
        dampingRatio = EditModeSpringDamping,
        stiffness = EditModeSpringStiffness
    )
}

/**
 * Devuelve el ángulo de temblor en modo edición; lo anula si LocalReducedMotion está activo.
 */
fun resolveEditJiggleDegrees(
    isEditMode: Boolean,
    isCurrentPage: Boolean,
    isReducedMotion: Boolean,
    rawAngle: Float
): Float = if (isEditMode && isCurrentPage && !isReducedMotion) rawAngle else 0f
