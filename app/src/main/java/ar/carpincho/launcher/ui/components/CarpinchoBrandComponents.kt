/**
 * Qué hace: Proveedor reutilizable de marca Carpincho Launcher (símbolo, lockup tipográfico e ilustraciones de estados vacíos).
 * Cómo se usa: Invocar CarpinchoBrandSymbol, CarpinchoBrandLockup o CarpinchoEmptyStateCard en sheets, diálogos y contenedores.
 */
package ar.carpincho.launcher.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ar.carpincho.launcher.R

enum class EmptyStateKind {
    NO_SEARCH_RESULTS,
    MISSING_WALLPAPER,
    MISSING_WIDGET,
    EMPTY_COLLECTION
}

@Composable
fun CarpinchoBrandSymbol(
    modifier: Modifier = Modifier,
    size: Dp = 32.dp,
    monochrome: Boolean = false,
    tint: Color = MaterialTheme.colorScheme.primary
) {
    if (monochrome) {
        Image(
            painter = painterResource(id = R.drawable.ic_brand_capybara_compact),
            contentDescription = null,
            colorFilter = ColorFilter.tint(tint),
            modifier = modifier.size(size)
        )
    } else {
        Image(
            painter = painterResource(id = R.drawable.ic_brand_capybara_symbol),
            contentDescription = null,
            modifier = modifier.size(size)
        )
    }
}

@Composable
fun CarpinchoBrandLockup(
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    symbolSize: Dp = 34.dp
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(symbolSize + 6.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center
        ) {
            CarpinchoBrandSymbol(size = symbolSize)
        }
        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
                text = buildAnnotatedString {
                    withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)) {
                        append("Carpincho ")
                    }
                    withStyle(SpanStyle(fontWeight = FontWeight.Normal, color = MaterialTheme.colorScheme.onSurfaceVariant)) {
                        append("Launcher")
                    }
                },
                style = MaterialTheme.typography.titleMedium
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}

@Composable
fun CarpinchoEmptyIllustration(
    kind: EmptyStateKind,
    modifier: Modifier = Modifier,
    size: Dp = 64.dp
) {
    val badgeIcon = when (kind) {
        EmptyStateKind.NO_SEARCH_RESULTS -> Icons.Rounded.SearchOff
        EmptyStateKind.MISSING_WALLPAPER -> Icons.Rounded.Wallpaper
        EmptyStateKind.MISSING_WIDGET -> Icons.Rounded.Widgets
        EmptyStateKind.EMPTY_COLLECTION -> Icons.Rounded.CheckCircleOutline
    }
    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(size)
                .clip(RoundedCornerShape(20.dp))
                .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)),
            contentAlignment = Alignment.Center
        ) {
            CarpinchoBrandSymbol(
                size = size * 0.58f,
                monochrome = true,
                tint = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
            )
        }
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .size(size * 0.38f)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surface),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(size * 0.31f)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.secondaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = badgeIcon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(size * 0.19f)
                )
            }
        }
    }
}

@Composable
fun CarpinchoEmptyStateCard(
    kind: EmptyStateKind,
    title: String,
    description: String,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CarpinchoEmptyIllustration(kind = kind)
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (action != null) {
                Spacer(modifier = Modifier.height(4.dp))
                action()
            }
        }
    }
}
