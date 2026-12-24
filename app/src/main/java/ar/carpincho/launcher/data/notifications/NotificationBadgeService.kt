// Qué hace: Servicio NotificationListenerService para exponer conteo de notificaciones activas por app sin guardar contenido.
// Cómo se usa: El usuario habilita el acceso desde Ajustes -> Apariencia -> Puntos de notificación.
package ar.carpincho.launcher.data.notifications

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

class NotificationBadgeService : NotificationListenerService() {

    override fun onListenerConnected() {
        super.onListenerConnected()
        refreshActiveCounts()
    }

    override fun onListenerDisconnected() {
        NotificationBadgeStore.clear()
        super.onListenerDisconnected()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        refreshActiveCounts()
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        refreshActiveCounts()
    }

    private fun refreshActiveCounts() {
        val active = try {
            activeNotifications
        } catch (_: Throwable) {
            return
        } ?: return

        val counts = HashMap<String, Int>()
        for (sbn in active) {
            val notification = sbn.notification ?: continue
            val isOngoing = (notification.flags and Notification.FLAG_ONGOING_EVENT) != 0
            val isGroupSummary = (notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0
            if (isOngoing || isGroupSummary) continue
            val pkg = sbn.packageName ?: continue
            counts[pkg] = (counts[pkg] ?: 0) + 1
        }
        NotificationBadgeStore.update(counts)
    }

    companion object {
        fun isAccessGranted(context: Context): Boolean {
            val enabled = try {
                Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners")
            } catch (_: Throwable) {
                null
            }.orEmpty()
            val expected = ComponentName(context, NotificationBadgeService::class.java).flattenToString()
            val expectedShort = ComponentName(context, NotificationBadgeService::class.java).flattenToShortString()
            return enabled.split(':').any { entry ->
                entry.equals(expected, ignoreCase = true) || entry.equals(expectedShort, ignoreCase = true)
            }
        }

        fun openAccessSettings(context: Context) {
            val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            try {
                context.startActivity(intent)
            } catch (_: Throwable) {}
        }
    }
}
