// Qué hace: Verifica que todas las traducciones en res/values-es mantengan paridad exacta de claves y placeholders con res/values.
// Cómo se usa: Se ejecuta con ./gradlew testDebugUnitTest --tests "*LocalizationParityTest".
package ar.carpincho.launcher

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

class LocalizationParityTest {

    private val formatSpecRegex = Regex("""%(?:\d+\$)?[-#+ 0,(]*\d*(?:\.\d+)?[a-zA-Z%]""")

    private fun resolveResDir(): File {
        val candidates = listOf(
            File("src/main/res"),
            File("app/src/main/res")
        )
        return candidates.firstOrNull { it.isDirectory }
            ?: error("No se encontró el directorio app/src/main/res desde ${File(".").absolutePath}")
    }

    private fun loadStrings(dir: File): Map<String, String> {
        val result = linkedMapOf<String, String>()
        val xmlFiles = dir.listFiles { file ->
            file.isFile && file.name.startsWith("strings") && file.name.endsWith(".xml")
        }?.sortedBy { it.name }.orEmpty()

        val factory = DocumentBuilderFactory.newInstance()
        for (file in xmlFiles) {
            val doc = factory.newDocumentBuilder().parse(file)
            val nodes = doc.getElementsByTagName("string")
            for (i in 0 until nodes.length) {
                val el = nodes.item(i) as Element
                val name = el.getAttribute("name")
                val translatable = el.getAttribute("translatable")
                if (translatable == "false") continue
                result[name] = el.textContent
            }
        }
        return result
    }

    private fun placeholdersOf(value: String): List<String> =
        formatSpecRegex.findAll(value)
            .map { it.value }
            .filter { it != "%%" }
            .sorted()
            .toList()

    @Test
    fun `locales_config xml declara en y es`() {
        val configFile = File(resolveResDir(), "xml/locales_config.xml")
        assertTrue("Falta ${configFile.path}", configFile.isFile)
        val content = configFile.readText()
        assertTrue("Debe declarar locale en", content.contains("""android:name="en""""))
        assertTrue("Debe declarar locale es", content.contains("""android:name="es""""))
    }

    @Test
    fun `values y values-es tienen exactamente las mismas claves`() {
        val resDir = resolveResDir()
        val baseDir = File(resDir, "values")
        val esDir = File(resDir, "values-es")
        assertTrue("Falta ${esDir.path}", esDir.isDirectory)

        val base = loadStrings(baseDir)
        val es = loadStrings(esDir)

        val missingInEs = base.keys - es.keys
        val extraInEs = es.keys - base.keys

        assertTrue("Claves faltantes en values-es: $missingInEs", missingInEs.isEmpty())
        assertTrue("Claves sobrantes en values-es: $extraInEs", extraInEs.isEmpty())
    }

    @Test
    fun `placeholders de formato coinciden entre values y values-es`() {
        val resDir = resolveResDir()
        val base = loadStrings(File(resDir, "values"))
        val es = loadStrings(File(resDir, "values-es"))

        val mismatches = mutableListOf<String>()
        for ((key, baseValue) in base) {
            val esValue = es[key] ?: continue
            val expected = placeholdersOf(baseValue)
            val actual = placeholdersOf(esValue)
            if (expected != actual) {
                mismatches += "$key: base=$expected vs es=$actual"
            }
        }
        assertEquals("Placeholders distintos entre en y es", emptyList<String>(), mismatches)
    }
}
