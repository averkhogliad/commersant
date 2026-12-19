package net.averkhoglyad.commersant.ui.gui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.dp
import net.averkhoglyad.commersant.ui.gui.theme.CommersantNumber
import net.averkhoglyad.commersant.ui.gui.theme.commersantPalette
import net.averkhoglyad.commersant.ui.gui.widgets.AppHint
import net.averkhoglyad.commersant.ui.gui.widgets.AppPrimaryButton
import net.averkhoglyad.commersant.ui.shared.party.NameInputComponent

/**
 * Экран «Новая игра»: карточка по центру с заголовком, полем ввода имени со значением
 * state, подтверждением и подсказкой клавиш (UI-хром).
 *
 * Правка поля немедленно поднимается в state ([NameInputComponent.onNameChange]);
 * правила имени верстка не меняет. Пустое значение — подтверждение disabled
 * визуально, intent не транслируется. Enter — подтверждение, Escape — назад.
 * Обработчик клавиатуры единый на экран.
 */
@Composable
fun NameInputScreen(
    component: NameInputComponent,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val p = commersantPalette()
    val state by component.state.collectAsState()
    val fieldFocus = remember { FocusRequester() }

    Surface(modifier = modifier.fillMaxSize(), color = p.bg1) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .onPreviewKeyEvent { event ->
                    if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    when (event.key) {
                        Key.Enter, Key.NumPadEnter -> {
                            component.onConfirm()
                            true
                        }

                        Key.Escape -> {
                            onBack()
                            true
                        }

                        else -> false
                    }
                },
        ) {
            Surface(
                modifier = Modifier
                    .align(Alignment.Center)
                    .width(360.dp),
                shape = MaterialTheme.shapes.large,
                color = p.bg1,
                border = BorderStroke(1.dp, p.borderStrong),
                shadowElevation = 16.dp,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 28.dp, vertical = 32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = "Новая игра",
                        style = MaterialTheme.typography.headlineSmall,
                        color = p.fg,
                    )

                    OutlinedTextField(
                        value = state.value,
                        onValueChange = component::onNameChange,
                        singleLine = true,
                        textStyle = CommersantNumber.medium,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = p.bg0,
                            unfocusedContainerColor = p.bg0,
                            focusedTextColor = p.fg,
                            unfocusedTextColor = p.fg,
                            cursorColor = p.accent,
                            focusedBorderColor = p.accent,
                            unfocusedBorderColor = p.borderStrong,
                        ),
                        modifier = Modifier
                            .padding(top = 16.dp)
                            .fillMaxWidth()
                            .focusRequester(fieldFocus),
                    )

                    AppPrimaryButton(
                        label = "Начать",
                        onClick = component::onConfirm,
                        enabled = state.isConfirmEnabled,
                        modifier = Modifier.padding(top = 16.dp),
                    )

                    AppHint(
                        text = "Enter — начать, Esc — назад",
                        modifier = Modifier.padding(top = 24.dp),
                    )
                }
            }
        }
    }

    LaunchedEffect(Unit) { fieldFocus.requestFocus() }
}
