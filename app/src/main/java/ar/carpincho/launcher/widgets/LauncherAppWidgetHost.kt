/**
 * Qué hace: Host oficial de AppWidgets de Android para el launcher, creando LauncherAppWidgetHostView para cada widget.
 * Cómo se usa: WidgetManagerController inicia/detiene la escucha en onStart/onStop de MainActivity.
 */
package ar.carpincho.launcher.widgets

import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetProviderInfo
import android.content.Context

class LauncherAppWidgetHost(context: Context) : AppWidgetHost(context.applicationContext, HOST_ID) {

    override fun onCreateView(
        context: Context,
        appWidgetId: Int,
        appWidget: AppWidgetProviderInfo?
    ): AppWidgetHostView = LauncherAppWidgetHostView(context)

    companion object {
        const val HOST_ID = 1024
    }
}
