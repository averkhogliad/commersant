package net.averkhoglyad.commersant.ui.tui

import com.jakewharton.mosaic.runMosaicBlocking
import net.averkhoglyad.commersant.ui.tui.screens.CommersantTui

/**
 * Запуск терминального приложения.
 *
 * Точка входа живёт в отдельном модуле `:app:tui`; адаптер только владеет
 * циклом Mosaic. Запускать из настоящего терминала: Gradle и IDE не дают TTY.
 */
fun runCommersantTui() {
    runMosaicBlocking {
        CommersantTui()
    }
}
