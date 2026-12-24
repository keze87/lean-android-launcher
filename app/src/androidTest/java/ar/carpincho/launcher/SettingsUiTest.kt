/**
 * Qué hace: Pruebas UI de Compose para validar semántica accesible y cotas de ancho en Ajustes.
 * Cómo se usa: Ejecutar con ./gradlew connectedDebugAndroidTest o compileDebugAndroidTestKotlin.
 */
package ar.carpincho.launcher

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
import ar.carpincho.launcher.ui.settings.SettingsScaffold
import ar.carpincho.launcher.ui.settings.SettingsSectionHeader
import ar.carpincho.launcher.ui.settings.SettingsSliderRow
import ar.carpincho.launcher.ui.settings.SettingsSwitchRow
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class SettingsUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun settingsSwitchRow_exposesSingleToggleableSwitchAndUpdatesState() {
        composeRule.setContent {
            MaterialTheme {
                var checked by remember { mutableStateOf(false) }
                SettingsSwitchRow(
                    title = "Reducir efectos de vidrio",
                    subtitle = "Mayor contraste y fluidez",
                    checked = checked,
                    onCheckedChange = { checked = it }
                )
            }
        }

        val switchNode = composeRule.onNode(
            SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch),
            useUnmergedTree = false
        )
        switchNode.assertHasClickAction()
        switchNode.assertIsOff()
        switchNode.performClick()
        switchNode.assertIsOn()
    }

    @Test
    fun settingsSectionHeader_exposesHeadingSemantics() {
        composeRule.setContent {
            MaterialTheme {
                SettingsSectionHeader("Superficies y vidrio")
            }
        }

        composeRule.onNodeWithText("Superficies y vidrio")
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
    }

    @Test
    fun settingsSliderRow_exposesLabelAndStateSemantics() {
        composeRule.setContent {
            MaterialTheme {
                var value by remember { mutableIntStateOf(16) }
                SettingsSliderRow(
                    label = "Desenfoque glass",
                    value = value,
                    range = 0..32,
                    unitSuffix = "dp",
                    onValueChange = { value = it }
                )
            }
        }

        composeRule.onNode(
            SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "16 dp")
        ).assertExists()
    }

    @Test
    fun settingsScaffold_boundsContentWidthTo720DpOnWideViewport() {
        composeRule.setContent {
            MaterialTheme {
                val snackbarHostState = remember { SnackbarHostState() }
                Box(modifier = Modifier.width(900.dp)) {
                    SettingsScaffold(
                        title = "Ajustes",
                        snackbarHostState = snackbarHostState,
                        onNavigateBack = {}
                    ) { contentModifier ->
                        Box(modifier = contentModifier.testTag("settings_content_root")) {
                            Text("Contenido")
                        }
                    }
                }
            }
        }

        val bounds = composeRule.onNodeWithTag("settings_content_root").getUnclippedBoundsInRoot()
        assertTrue("Ancho ${bounds.width} debe ser <= 720.dp", bounds.width <= 720.dp)
    }
}
