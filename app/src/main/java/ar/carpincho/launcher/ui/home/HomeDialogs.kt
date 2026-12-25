/**
 * Qué hace: Diálogos auxiliares del home (agregar app a página, crear carpeta y renombrar carpeta) extraídos de LauncherRoot.
 * Cómo se usa: Renderizados condicionalmente desde LauncherRoot según el estado de HomeOverlayState.
 */
package ar.carpincho.launcher.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import ar.carpincho.launcher.R
import ar.carpincho.launcher.data.apps.IconLoadPriority
import ar.carpincho.launcher.data.apps.IconLoader
import ar.carpincho.launcher.domain.model.AppearanceConfig
import ar.carpincho.launcher.domain.model.IconShape
import ar.carpincho.launcher.domain.model.InstalledApp
import ar.carpincho.launcher.domain.model.SurfaceStyle
import ar.carpincho.launcher.ui.components.AppIconTile
import ar.carpincho.launcher.ui.components.CarpinchoEmptyStateCard
import ar.carpincho.launcher.ui.components.EmptyStateKind
import ar.carpincho.launcher.ui.components.LauncherGlassDialogOverlay
import kotlinx.collections.immutable.ImmutableList

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AddAppPickerDialog(
    pageNumber: Int,
    addableApps: ImmutableList<InstalledApp>,
    iconLoader: IconLoader,
    iconShape: IconShape,
    useThemedIcons: Boolean,
    appearance: AppearanceConfig,
    onSelectApp: (InstalledApp) -> Unit,
    onDismiss: () -> Unit
) {
    val isGlass = appearance.surfaceStyle != SurfaceStyle.STANDARD
    val contentBody: @Composable () -> Unit = {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (isGlass) {
                        Modifier.padding(horizontal = 20.dp, vertical = 16.dp)
                    } else {
                        Modifier.navigationBarsPadding().padding(horizontal = 20.dp, vertical = 12.dp)
                    }
                ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = stringResource(R.string.home_add_app_to_page, pageNumber),
                style = MaterialTheme.typography.titleMedium
            )
            if (addableApps.isEmpty()) {
                CarpinchoEmptyStateCard(
                    kind = EmptyStateKind.EMPTY_COLLECTION,
                    title = stringResource(R.string.home_all_organized_title),
                    description = stringResource(R.string.home_all_organized_desc)
                )
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 84.dp),
                    contentPadding = PaddingValues(vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.heightIn(max = 420.dp)
                ) {
                    items(addableApps, key = { it.componentKey }) { app ->
                        Box(
                            modifier = Modifier.fillMaxWidth(),
                            contentAlignment = Alignment.Center
                        ) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = if (isGlass) Color.Transparent else MaterialTheme.colorScheme.surface,
                                onClick = { onSelectApp(app) }
                            ) {
                                AppIconTile(
                                    componentKey = app.componentKey,
                                    label = app.label,
                                    iconCache = iconLoader,
                                    iconShape = iconShape,
                                    useThemedIcons = useThemedIcons,
                                    iconSize = 52.dp,
                                    labelGap = 4.dp,
                                    showLabel = true,
                                    labelColor = MaterialTheme.colorScheme.onSurface,
                                    priority = IconLoadPriority.FOREGROUND_OVERLAY,
                                    modifier = Modifier.padding(6.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (isGlass) {
        LauncherGlassDialogOverlay(
            appearance = appearance,
            onDismiss = onDismiss,
            maxWidthDp = 680.dp,
            maxHeightDp = 560.dp,
            contentAlignment = Alignment.BottomCenter
        ) {
            contentBody()
        }
    } else {
        val sheetState = rememberBottomSheetState(initialValue = SheetValue.Hidden)
        ModalBottomSheet(
            onDismissRequest = onDismiss,
            sheetState = sheetState,
            sheetMaxWidth = 680.dp
        ) {
            contentBody()
        }
    }
}

@Composable
internal fun RenameFolderDialog(
    initialName: String,
    onRename: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var folderName by remember(initialName) { mutableStateOf(initialName) }
    val focusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    LaunchedEffect(initialName) {
        focusRequester.requestFocus()
        keyboardController?.show()
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.folder_rename_title)) },
        text = {
            OutlinedTextField(
                value = folderName,
                onValueChange = { folderName = it },
                placeholder = { Text(stringResource(R.string.folder_default_name)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Sentences,
                    imeAction = ImeAction.Done
                ),
                keyboardActions = KeyboardActions(
                    onDone = { onRename(folderName.trim().ifEmpty { "Carpeta" }) }
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester)
            )
        },
        confirmButton = {
            Button(onClick = { onRename(folderName.trim().ifEmpty { "Carpeta" }) }) {
                Text(stringResource(R.string.action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

@Composable
internal fun CreateFolderDialog(
    request: PendingFolderCreation,
    onCreate: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var folderName by remember(request) { mutableStateOf("") }
    val focusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    LaunchedEffect(request) {
        focusRequester.requestFocus()
        keyboardController?.show()
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.folder_create_title)) },
        text = {
            OutlinedTextField(
                value = folderName,
                onValueChange = { folderName = it },
                placeholder = { Text(stringResource(R.string.folder_default_name)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Sentences,
                    imeAction = ImeAction.Done
                ),
                keyboardActions = KeyboardActions(
                    onDone = { onCreate(folderName.trim().ifEmpty { "Carpeta" }) }
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester)
            )
        },
        confirmButton = {
            Button(onClick = { onCreate(folderName.trim().ifEmpty { "Carpeta" }) }) {
                Text(stringResource(R.string.folder_create_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}
