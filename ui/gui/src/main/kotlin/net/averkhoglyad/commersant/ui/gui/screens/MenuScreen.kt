package net.averkhoglyad.commersant.ui.gui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.widthIn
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
import net.averkhoglyad.commersant.ui.gui.theme.commersantPalette

/**
 * Экран главного меню запуска: карточка по центру с двумя пунктами («Новая партия»,
 * «Выход»); выбранный пункт подсвечен фоном и цветом акцента.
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
    val p = commersantPalette()
    val items = remember(onNewParty, onExit) {
        listOf(
            "Новая партия" to onNewParty,
            "Выход" to onExit,
        )
    }
    var selected by remember { mutableIntStateOf(0) }
    val focus = remember { FocusRequester() }

    Surface(modifier = modifier.fillMaxSize(), color = p.bg1) {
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
            Surface(
                modifier = Modifier
                    .align(Alignment.Center)
                    .widthIn(min = 320.dp, max = 420.dp)
                    .heightIn(min = 0.dp),
                shape = MaterialTheme.shapes.large,
                color = p.bg1,
                border = BorderStroke(1.dp, p.borderStrong),
                shadowElevation = 16.dp,
            ) {
                Column(modifier = Modifier.padding(vertical = 10.dp)) {
                    items.forEachIndexed { index, (label, activate) ->
                        val isSelected = index == selected
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(color = if (isSelected) p.bg3 else p.bg1)
                                .clickable {
                                    selected = index
                                    activate()
                                }
                                .padding(horizontal = 24.dp, vertical = 10.dp),
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.titleMedium,
                                color = if (isSelected) p.accent else p.fg,
                            )
                        }
                    }
                }
            }
        }
    }

    LaunchedEffect(Unit) { focus.requestFocus() }
}
