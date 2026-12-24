/**
 * Qué hace: Generador de Baseline Profile que ejercita arranque en frío, cambio de página, carpetas y buscador.
 * Cómo se usa: Correr ./gradlew :app:generateBaselineProfile en emulador/dispositivo rooteado o userdebug.
 */
package ar.carpincho.launcher.benchmark

import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BaselineProfileGenerator {

    @get:Rule
    val rule = BaselineProfileRule()

    @Test
    fun generate() {
        rule.collect(
            packageName = "ar.carpincho.launcher",
            includeInStartupProfile = true
        ) {
            pressHome()
            startActivityAndWait()
            device.waitForIdle()

            // Cambio de página en el escritorio
            val centerX = device.displayWidth / 2
            val centerY = device.displayHeight / 2
            device.swipe(
                (device.displayWidth * 0.85f).toInt(),
                centerY,
                (device.displayWidth * 0.15f).toInt(),
                centerY,
                18
            )
            device.waitForIdle()
            device.swipe(
                (device.displayWidth * 0.15f).toInt(),
                centerY,
                (device.displayWidth * 0.85f).toInt(),
                centerY,
                18
            )
            device.waitForIdle()

            // Apertura de carpeta si existe alguna visible en el escritorio
            val folderObj = device.findObject(By.descContains("Carpeta"))
            if (folderObj != null) {
                folderObj.click()
                device.waitForIdle()
                device.pressBack()
                device.waitForIdle()
            }

            // Apertura del buscador con gesto hacia arriba
            device.swipe(
                centerX,
                (device.displayHeight * 0.65f).toInt(),
                centerX,
                (device.displayHeight * 0.25f).toInt(),
                15
            )
            device.wait(Until.hasObject(By.pkg("ar.carpincho.launcher")), 1500)
            val searchField = device.findObject(By.focused(true))
            searchField?.text = "calc"
            device.waitForIdle()
            device.pressBack()
            device.waitForIdle()
        }
    }
}
