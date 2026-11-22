package net.averkhoglyad.commersant.app

import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import net.averkhoglyad.commersant.ui.gui.screens.CommersantApp

fun main() = application {
    Window(
        onCloseRequest = ::exitApplication,
        title = "Коммерсантъ",
        state = rememberWindowState(width = 1280.dp, height = 800.dp),
    ) {
        CommersantApp()
    }
}
