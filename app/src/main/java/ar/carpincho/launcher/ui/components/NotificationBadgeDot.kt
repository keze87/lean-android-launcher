// Qué hace: Dibuja el punto/insignia de notificación sobre el ángulo superior derecho de un ícono o carpeta.
// Cómo se usa: Colocar dentro del Box(contentAlignment = Alignment.TopEnd) del ícono cuando showNotificationBadges esté activo.
package ar.carpincho.launcher.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp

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
