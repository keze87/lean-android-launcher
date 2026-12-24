// Qué hace: Estado reactivo en memoria con la cantidad de notificaciones activas por paquete.
// Cómo se usa: Actualizado por NotificationBadgeService y observado desde Compose con collectAsStateWithLifecycle().
package ar.carpincho.launcher.data.notifications

import kotlinx.collections.immutable.ImmutableMap
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.collections.immutable.toImmutableMap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object NotificationBadgeStore {
    private val _counts = MutableStateFlow<ImmutableMap<String, Int>>(persistentMapOf())
    val counts: StateFlow<ImmutableMap<String, Int>> = _counts.asStateFlow()

    fun update(newCounts: Map<String, Int>) {
        _counts.value = newCounts
            .filterValues { it > 0 }
            .toImmutableMap()
    }

    fun clear() {
        _counts.value = persistentMapOf()
    }
}
