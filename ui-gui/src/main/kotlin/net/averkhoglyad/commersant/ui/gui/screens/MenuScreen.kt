package net.averkhoglyad.commersant.ui.gui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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

/**
 * Экран главного меню запуска: вертикальный список двух пунктов («Новая партия», «Выход»).
 *
 * Выбор — стрелки вверх/вниз, активация — Enter и клик; обе активации транслируются
 * в intents корневого компонента через [onNewParty]/[onExit]. Обработчик клавиатуры
 * — единый на экран (design `add-gui-layout` §«Клавиатурная карта»); иных пунктов
 * и бизнес-условий верстка не содержит.
 */
@Composable
fun MenuScreen(
    onNewParty: () -> Unit,
    onExit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val items = remember(onNewParty, onExit) {
        listOf(
            "Новая партия" to onNewParty,
            "Выход" to onExit,
        )
    }
    var selected by remember { mutableIntStateOf(0) }
    val focus = remember { FocusRequester() }

    Surface(modifier = modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .focusRequester(focus)
                .focusable()
                .onPreviewKeyEvent { event ->
                    if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    when (event.key) {
                        Key.DirectionDown -> {
                            if (selected < items.lastIndex) selected += 1
                            true
                        }
                        Key.DirectionUp -> {
                            if (selected > 0) selected -= 1
                            true
                        }
                        Key.Enter, Key.NumPadEnter -> {
                            items[selected].second()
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
                items.forEachIndexed { index, (label, activate) ->
                    val isFocused = index == selected
                    Text(
                        text = label,
                        style = if (isFocused) {
                            MaterialTheme.typography.titleMedium
                        } else {
                            MaterialTheme.typography.titleSmall
                        },
                        color = if (isFocused) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        modifier = Modifier
                            .clickable {
                                selected = index
                                activate()
                            }
                            .padding(horizontal = 24.dp, vertical = 8.dp),
                    )
                }
            }
        }
    }

    LaunchedEffect(Unit) { focus.requestFocus() }
}
