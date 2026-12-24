/**
 * Qué hace: Persiste en disco de forma atómica la transacción pendiente de vinculación/configuración de widgets nativos.
 * Cómo se usa: Guardar al lanzar bind/configuración desde MainActivity y limpiar al recibir el resultado o cancelar.
 */
package ar.carpincho.launcher.widgets

import org.json.JSONObject
import java.io.File

enum class PendingWidgetMode(val key: String) {
    BIND("bind"),
    CONFIGURE("config");

    companion object {
        fun fromKey(raw: String?): PendingWidgetMode? =
            entries.firstOrNull { it.key == raw }
    }
}

data class PendingWidgetTransaction(
    val mode: PendingWidgetMode,
    val appWidgetId: Int,
    val providerComponent: String,
    val colSpan: Int,
    val rowSpan: Int,
    val targetPageIndex: Int,
    val gridCols: Int,
    val gridRows: Int,
    val cellWidthDp: Float,
    val cellHeightDp: Float
)

/**
 * Almacén independiente de savedInstanceState para no perder transacciones de widgets cuando
 * la Activity HOME usa stateNotNeeded="true".
 */
class PendingWidgetTransactionStore(private val file: File) {

    fun save(tx: PendingWidgetTransaction): Boolean = runCatching {
        file.parentFile?.mkdirs()
        val json = JSONObject().apply {
            put("mode", tx.mode.key)
            put("appWidgetId", tx.appWidgetId)
            put("providerComponent", tx.providerComponent)
            put("colSpan", tx.colSpan)
            put("rowSpan", tx.rowSpan)
            put("targetPageIndex", tx.targetPageIndex)
            put("gridCols", tx.gridCols)
            put("gridRows", tx.gridRows)
            put("cellWidthDp", tx.cellWidthDp.toDouble())
            put("cellHeightDp", tx.cellHeightDp.toDouble())
        }.toString()
        val tmp = File(file.parentFile, "${file.name}.tmp")
        tmp.writeText(json, Charsets.UTF_8)
        if (!tmp.renameTo(file)) {
            file.writeText(json, Charsets.UTF_8)
            tmp.delete()
        }
        true
    }.getOrDefault(false)

    fun load(): PendingWidgetTransaction? = runCatching {
        if (!file.isFile) return null
        val obj = JSONObject(file.readText(Charsets.UTF_8))
        val mode = PendingWidgetMode.fromKey(obj.optString("mode")) ?: return null
        val appWidgetId = obj.optInt("appWidgetId", -1)
        val providerComponent = obj.optString("providerComponent").trim()
        if (appWidgetId < 0 || providerComponent.isEmpty()) return null
        PendingWidgetTransaction(
            mode = mode,
            appWidgetId = appWidgetId,
            providerComponent = providerComponent,
            colSpan = obj.optInt("colSpan", 2).coerceAtLeast(1),
            rowSpan = obj.optInt("rowSpan", 2).coerceAtLeast(1),
            targetPageIndex = obj.optInt("targetPageIndex", 0).coerceAtLeast(0),
            gridCols = obj.optInt("gridCols", 4).coerceAtLeast(1),
            gridRows = obj.optInt("gridRows", 5).coerceAtLeast(1),
            cellWidthDp = obj.optDouble("cellWidthDp", WidgetManagerController.DEFAULT_CELL_WIDTH_DP.toDouble()).toFloat(),
            cellHeightDp = obj.optDouble("cellHeightDp", WidgetManagerController.DEFAULT_CELL_HEIGHT_DP.toDouble()).toFloat()
        )
    }.getOrNull()

    fun clear() {
        try {
            file.delete()
        } catch (_: Throwable) {}
    }
}
