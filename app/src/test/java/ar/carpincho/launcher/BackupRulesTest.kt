/**
 * Qué hace: Pruebas TDD para verificar que las reglas de backup automático excluyan wallpapers y cachés.
 * Cómo se usa: Ejecutar con ./gradlew testDebugUnitTest.
 */
package ar.carpincho.launcher

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class BackupRulesTest {

    private fun resolveXmlFile(relativePath: String): File {
        val direct = File(relativePath)
        if (direct.isFile) return direct
        val fromAppModule = File("app/$relativePath")
        if (fromAppModule.isFile) return fromAppModule
        return direct
    }

    @Test
    fun `backup_rules excluye wallpapers para no romper el limite de Auto Backup`() {
        val xml = resolveXmlFile("src/main/res/xml/backup_rules.xml").readText(Charsets.UTF_8)
        assertTrue(
            "backup_rules.xml debe excluir el directorio wallpapers/",
            xml.contains("""domain="file" path="wallpapers/"""")
        )
        assertTrue(
            "backup_rules.xml debe excluir los logs locales",
            xml.contains("""domain="file" path="logs/"""")
        )
    }

    @Test
    fun `data_extraction_rules excluye wallpapers en cloud-backup y device-transfer`() {
        val xml = resolveXmlFile("src/main/res/xml/data_extraction_rules.xml").readText(Charsets.UTF_8)
        val cloudSection = xml.substringAfter("<cloud-backup>").substringBefore("</cloud-backup>")
        val transferSection = xml.substringAfter("<device-transfer>").substringBefore("</device-transfer>")

        assertTrue(
            "cloud-backup debe excluir wallpapers/",
            cloudSection.contains("""domain="file" path="wallpapers/"""")
        )
        assertTrue(
            "device-transfer debe excluir wallpapers/",
            transferSection.contains("""domain="file" path="wallpapers/"""")
        )
    }
}
