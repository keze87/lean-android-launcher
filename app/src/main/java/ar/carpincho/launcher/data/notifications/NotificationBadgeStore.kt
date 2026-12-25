// Qué hace: Estado reactivo en memoria con la cantidad de notificaciones activas por paquete.
// Cómo se usa: Actualizado por NotificationBadgeService y observado desde Compose con collectAsStateWithLifecycle().
package ar.carpincho.launcher.data.notifications

import ar.carpincho.launcher.domain.model.NotificationBadgeHelper
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.collections.immutable.toImmutableMap
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

object NotificationBadgeStore {
    private val _counts = MutableStateFlow<ImmutableMap<String, Int>>(persistentMapOf())
    val counts: StateFlow<ImmutableMap<String, Int>> = _counts.asStateFlow()

    fun currentCountForComponentKey(componentKey: String): Int =
        NotificationBadgeHelper.countForComponentKey(_counts.value, componentKey)

    fun currentCountForFolder(appKeys: Collection<String>): Int =
        NotificationBadgeHelper.countForFolder(_counts.value, appKeys)

    fun countFlowForComponentKey(componentKey: String): Flow<Int> =
        _counts
            .map { NotificationBadgeHelper.countForComponentKey(it, componentKey) }
            .distinctUntilChanged()

    fun countFlowForFolder(appKeys: Collection<String>): Flow<Int> =
        _counts
            .map { NotificationBadgeHelper.countForFolder(it, appKeys) }
            .distinctUntilChanged()

    fun update(newCounts: Map<String, Int>) {
        val filtered = newCounts
            .filterValues { it > 0 }
            .toImmutableMap()
        if (_counts.value != filtered) {
            _counts.value = filtered
        }
    }

    fun clear() {
        _counts.value = persistentMapOf()
    }
}
