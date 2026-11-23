package net.averkhoglyad.commersant.ui.gui.screens

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import net.averkhoglyad.commersant.ui.gui.theme.CommersantTheme
import net.averkhoglyad.commersant.ui.shared.startup.RootComponent

/**
 * Корневая точка GUI-адаптера: тема + вёрстка стека состояний root-компонента.
 *
 * Заглушка-каркас («StatusBar», разделы F1–F4/F9) заменена экранами change
 * `add-gui-layout`: меню, «Новая игра», основной игровой экран.
 */
@Composable
fun CommersantApp(root: RootComponent, modifier: Modifier = Modifier) {
    CommersantTheme {
        RootView(root, modifier = modifier)
    }
}
