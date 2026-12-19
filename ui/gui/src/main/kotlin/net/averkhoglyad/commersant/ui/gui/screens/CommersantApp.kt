package net.averkhoglyad.commersant.ui.gui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import net.averkhoglyad.commersant.ui.gui.theme.CommersantTheme
import net.averkhoglyad.commersant.ui.gui.theme.CommersantThemeKind
import net.averkhoglyad.commersant.ui.shared.party.RootComponent

/**
 * Корневая точка GUI-адаптера: тема + вёрстка стека состояний root-компонента.
 *
 * Вид темы Modern (тёмная по умолчанию, светлая по кнопке в шапке экрана партии) живёт
 * в состоянии приложения; выбор не сохраняется между запусками. Экраны запуска
 * применяют текущую тему без переключателя.
 */
@Composable
fun CommersantApp(root: RootComponent, modifier: Modifier = Modifier) {
    var themeKind by remember { mutableStateOf(CommersantThemeKind.MODERN_DARK) }
    CommersantTheme(kind = themeKind) {
        RootView(
            root = root,
            themeKind = themeKind,
            onToggleTheme = { themeKind = themeKind.toggled() },
            modifier = modifier,
        )
    }
}
