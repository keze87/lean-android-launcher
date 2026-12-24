// Qué hace: Helpers puros en Kotlin para calcular puntos/conteos de notificaciones por app o carpeta.
// Cómo se usa: Consumido por NotificationBadgeService y la UI de íconos/carpetas.
package ar.carpincho.launcher.domain.model

object NotificationBadgeHelper {

    fun packageFromComponentKey(componentKey: String): String =
        componentKey.substringBefore('/')

    fun countForComponentKey(
        packageCounts: Map<String, Int>,
        componentKey: String
    ): Int = (packageCounts[packageFromComponentKey(componentKey)] ?: 0).coerceAtLeast(0)

    fun countForFolder(
        packageCounts: Map<String, Int>,
        componentKeys: Collection<String>
    ): Int = componentKeys
        .asSequence()
        .map(::packageFromComponentKey)
        .distinct()
        .sumOf { pkg -> (packageCounts[pkg] ?: 0).coerceAtLeast(0) }
}
