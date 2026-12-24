// Qué hace: Mapea enums puros de domain/ a recursos @StringRes localizados para la capa de UI.
// Cómo se usa: Llamar stringResource(enum.labelRes()) en Composables de Ajustes sin acoplar domain/ a Context.
package ar.carpincho.launcher.ui.settings

import androidx.annotation.StringRes
import ar.carpincho.launcher.R
import ar.carpincho.launcher.domain.model.AppSortMode
import ar.carpincho.launcher.domain.model.DockPosition
import ar.carpincho.launcher.domain.model.HomeGestureAction
import ar.carpincho.launcher.domain.model.IconShape
import ar.carpincho.launcher.domain.model.PageDeletionPolicy
import ar.carpincho.launcher.domain.model.PageIndicatorStyle
import ar.carpincho.launcher.domain.model.ScreenOrientationMode
import ar.carpincho.launcher.domain.model.SurfaceStyle
import ar.carpincho.launcher.domain.model.ThemeMode

@StringRes
fun IconShape.labelRes(): Int = when (this) {
    IconShape.CIRCLE -> R.string.enum_icon_shape_circle
    IconShape.SQUIRCLE -> R.string.enum_icon_shape_squircle
    IconShape.ROUNDED_SQUARE -> R.string.enum_icon_shape_rounded_square
    IconShape.TEARDROP -> R.string.enum_icon_shape_teardrop
    IconShape.HEXAGON -> R.string.enum_icon_shape_hexagon
    IconShape.PILL -> R.string.enum_icon_shape_pill
    IconShape.COOKIE -> R.string.enum_icon_shape_cookie
    IconShape.DIAMOND -> R.string.enum_icon_shape_diamond
    IconShape.PENTAGON -> R.string.enum_icon_shape_pentagon
    IconShape.OCTAGON -> R.string.enum_icon_shape_octagon
    IconShape.HEART -> R.string.enum_icon_shape_heart
    IconShape.CLOVER -> R.string.enum_icon_shape_clover
    IconShape.ARCH -> R.string.enum_icon_shape_arch
    IconShape.CLOUDY -> R.string.enum_icon_shape_cloudy
    IconShape.CYLINDER -> R.string.enum_icon_shape_cylinder
    IconShape.FOUR_SIDED_COOKIE -> R.string.enum_icon_shape_four_sided_cookie
    IconShape.LEAF -> R.string.enum_icon_shape_leaf
    IconShape.MEOW -> R.string.enum_icon_shape_meow
    IconShape.PEBBLE -> R.string.enum_icon_shape_pebble
    IconShape.ROUNDED_HEXAGON -> R.string.enum_icon_shape_rounded_hexagon
    IconShape.SQUARE -> R.string.enum_icon_shape_square
    IconShape.STRETCHED -> R.string.enum_icon_shape_stretched
    IconShape.TAPERED_RECT -> R.string.enum_icon_shape_tapered_rect
    IconShape.VESSEL -> R.string.enum_icon_shape_vessel
    IconShape.CARPINCHO -> R.string.enum_icon_shape_carpincho
}

@StringRes
fun HomeGestureAction.labelRes(): Int = when (this) {
    HomeGestureAction.NONE -> R.string.enum_gesture_none
    HomeGestureAction.NOTIFICATIONS -> R.string.enum_gesture_notifications
    HomeGestureAction.SEARCH -> R.string.enum_gesture_search
    HomeGestureAction.ROTATE_WALLPAPER -> R.string.enum_gesture_rotate_wallpaper
    HomeGestureAction.OPEN_SETTINGS -> R.string.enum_gesture_open_settings
    HomeGestureAction.OPEN_WALLPAPERS -> R.string.enum_gesture_open_wallpapers
    HomeGestureAction.QUICK_SETTINGS -> R.string.enum_gesture_quick_settings
    HomeGestureAction.TOGGLE_DOCK -> R.string.enum_gesture_toggle_dock
}

@StringRes
fun DockPosition.labelRes(): Int = when (this) {
    DockPosition.AUTO -> R.string.enum_dock_pos_auto
    DockPosition.BOTTOM -> R.string.enum_dock_pos_bottom
    DockPosition.START -> R.string.enum_dock_pos_start
    DockPosition.END -> R.string.enum_dock_pos_end
}

@StringRes
fun PageIndicatorStyle.labelRes(): Int = when (this) {
    PageIndicatorStyle.DOTS -> R.string.enum_page_indicator_dots
    PageIndicatorStyle.PILL -> R.string.enum_page_indicator_pill
    PageIndicatorStyle.HIDDEN -> R.string.enum_page_indicator_hidden
}

@StringRes
fun PageDeletionPolicy.labelRes(): Int = when (this) {
    PageDeletionPolicy.MOVE_TO_ADJACENT -> R.string.enum_page_delete_adjacent
    PageDeletionPolicy.MOVE_TO_FIRST -> R.string.enum_page_delete_first
    PageDeletionPolicy.DELETE_ITEMS -> R.string.enum_page_delete_items
}

@StringRes
fun AppSortMode.labelRes(): Int = when (this) {
    AppSortMode.MANUAL -> R.string.enum_sort_manual
    AppSortMode.ALPHABETICAL_ASC -> R.string.enum_sort_asc
    AppSortMode.ALPHABETICAL_DESC -> R.string.enum_sort_desc
    AppSortMode.MOST_USED -> R.string.enum_sort_most_used
}

@StringRes
fun ThemeMode.labelRes(): Int = when (this) {
    ThemeMode.SYSTEM -> R.string.enum_theme_system
    ThemeMode.LIGHT -> R.string.enum_theme_light
    ThemeMode.DARK -> R.string.enum_theme_dark
    ThemeMode.WALLPAPER -> R.string.enum_theme_wallpaper
}

@StringRes
fun SurfaceStyle.labelRes(): Int = when (this) {
    SurfaceStyle.STANDARD -> R.string.enum_surface_standard
    SurfaceStyle.FROSTED -> R.string.enum_surface_frosted
    SurfaceStyle.LIQUID_CRYSTAL -> R.string.enum_surface_liquid_crystal
}

@StringRes
fun ScreenOrientationMode.labelRes(): Int = when (this) {
    ScreenOrientationMode.SYSTEM -> R.string.enum_orientation_system
    ScreenOrientationMode.PORTRAIT -> R.string.enum_orientation_portrait
    ScreenOrientationMode.LANDSCAPE -> R.string.enum_orientation_landscape
}
