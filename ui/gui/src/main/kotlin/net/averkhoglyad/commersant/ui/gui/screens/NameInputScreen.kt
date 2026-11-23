package net.averkhoglyad.commersant.ui.gui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import net.averkhoglyad.commersant.ui.shared.startup.NameInputComponent

/**
 * Экран «Новая игра»: заголовок, поле ввода имени со значением state,
 * подтверждение и подсказка клавиш (UI-хром).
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
    val state by component.state.collectAsState()
    val fieldFocus = remember { FocusRequester() }

    Surface(modifier = modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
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
            Column(
                modifier = Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = "Новая игра",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )

                OutlinedTextField(
                    value = state.value,
                    onValueChange = component::onNameChange,
                    singleLine = true,
                    modifier = Modifier
                        .padding(top = 16.dp)
                        .width(280.dp)
                        .focusRequester(fieldFocus),
                )

                Button(
                    onClick = component::onConfirm,
                    enabled = state.isConfirmEnabled,
                    modifier = Modifier.padding(top = 16.dp),
                ) {
                    Text(text = "Начать")
                }

                Text(
                    text = "Enter — начать, Esc — назад",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 24.dp),
                )
            }
        }
    }

    LaunchedEffect(Unit) { fieldFocus.requestFocus() }
}
