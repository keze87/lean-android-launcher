// Qué hace: Dibuja el punto/insignia de notificación aislado por ítem o carpeta para evitar recomponer grillas enteras.
// Cómo se usa: Colocar AppNotificationBadgeDot / FolderNotificationBadgeDot dentro del Box(TopEnd) de cada ícono.
package ar.carpincho.launcher.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ar.carpincho.launcher.data.notifications.NotificationBadgeStore
import kotlinx.collections.immutable.ImmutableList

@Composable
fun NotificationBadgeDot(
    count: Int,
    modifier: Modifier = Modifier
) {
    if (count <= 0) return
    Box(
        modifier = modifier
            .padding(top = 4.dp, end = 6.dp)
            .size(11.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primary)
            .border(1.5.dp, MaterialTheme.colorScheme.surface, CircleShape)
    )
}

@Composable
fun AppNotificationBadgeDot(
    componentKey: String,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    fallbackContent: (@Composable () -> Unit)? = null
) {
    if (!enabled) {
        fallbackContent?.invoke()
        return
    }
    val count by remember(componentKey) {
        NotificationBadgeStore.countFlowForComponentKey(componentKey)
    }.collectAsStateWithLifecycle(
        initialValue = NotificationBadgeStore.currentCountForComponentKey(componentKey)
    )
    if (count > 0) {
        NotificationBadgeDot(count = count, modifier = modifier)
    } else {
        fallbackContent?.invoke()
    }
}

@Composable
fun FolderNotificationBadgeDot(
    appKeys: ImmutableList<String>,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    fallbackContent: (@Composable () -> Unit)? = null
) {
    if (!enabled || appKeys.isEmpty()) {
        fallbackContent?.invoke()
        return
    }
    val count by remember(appKeys) {
        NotificationBadgeStore.countFlowForFolder(appKeys)
    }.collectAsStateWithLifecycle(
        initialValue = NotificationBadgeStore.currentCountForFolder(appKeys)
    )
    if (count > 0) {
        NotificationBadgeDot(count = count, modifier = modifier)
    } else {
        fallbackContent?.invoke()
    }
}
