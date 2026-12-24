/**
 * Qué hace: Define la solicitud pendiente de guardado de wallpaper cuando se supera el umbral de espacio local.
 * Cómo se usa: Emitido por WallpaperController y observado desde la UI de Ajustes y Home.
 */
package ar.carpincho.launcher.state

import android.net.Uri

sealed interface PendingWallpaperSave {
    val currentSavedBytes: Long

    data class FromUrl(val url: String, override val currentSavedBytes: Long) : PendingWallpaperSave
    data class FromLocalUri(val uri: Uri, override val currentSavedBytes: Long) : PendingWallpaperSave
}
