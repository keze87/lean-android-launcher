/**
 * Qué hace: Interfaz y adaptador para expandir el panel de notificaciones sin acoplar reflexión en la UI.
 * Cómo se usa: Instanciar ReflectionNotificationShadeController(context) en LauncherRoot y SettingsSections.
 */
package ar.carpincho.launcher.ui.home

import android.annotation.SuppressLint
import android.content.Context
import android.util.Log
import java.lang.reflect.Method

interface NotificationShadeController {
    fun isSupported(): Boolean
    fun expandNotificationsPanel(): Boolean
    fun expandSettingsPanel(): Boolean = false
}

class ReflectionNotificationShadeController(
    private val context: Context
) : NotificationShadeController {

    private val resolvedMethod: Pair<Any, Method>? by lazy(LazyThreadSafetyMode.NONE) {
        runCatching {
            @SuppressLint("WrongConstant")
            val statusBarService = context.getSystemService("statusbar")
                ?: return@runCatching null
            @SuppressLint("PrivateApi")
            val statusBarManager = Class.forName("android.app.StatusBarManager")
            val expand = statusBarManager.getMethod("expandNotificationsPanel")
            statusBarService to expand
        }.onFailure { error ->
            Log.w("NotificationShade", "API privada expandNotificationsPanel no disponible", error)
        }.getOrNull()
    }

    private val resolvedSettingsMethod: Pair<Any, Method>? by lazy(LazyThreadSafetyMode.NONE) {
        runCatching {
            @SuppressLint("WrongConstant")
            val statusBarService = context.getSystemService("statusbar")
                ?: return@runCatching null
            @SuppressLint("PrivateApi")
            val statusBarManager = Class.forName("android.app.StatusBarManager")
            val expand = statusBarManager.getMethod("expandSettingsPanel")
            statusBarService to expand
        }.onFailure { error ->
            Log.w("NotificationShade", "API privada expandSettingsPanel no disponible", error)
        }.getOrNull()
    }

    override fun isSupported(): Boolean = resolvedMethod != null

    override fun expandNotificationsPanel(): Boolean {
        val target = resolvedMethod ?: return false
        return runCatching {
            target.second.invoke(target.first)
            true
        }.onFailure { error ->
            Log.w("NotificationShade", "No se pudo expandir el panel de notificaciones", error)
        }.getOrDefault(false)
    }

    override fun expandSettingsPanel(): Boolean {
        val target = resolvedSettingsMethod ?: return false
        return runCatching {
            target.second.invoke(target.first)
            true
        }.onFailure { error ->
            Log.w("NotificationShade", "No se pudo expandir ajustes rápidos", error)
        }.getOrDefault(false)
    }
}
