package net.averkhoglyad.commersant.ui.tui

import com.jakewharton.mosaic.runMosaic
import kotlinx.coroutines.runBlocking
import net.averkhoglyad.commersant.ui.tui.screens.CommersantTui

/**
 * Точка входа TUI-спайка.
 *
 * Запускать из настоящего терминала: Gradle и IDE не дают TTY.
 */
fun main() = runBlocking {
    runMosaic {
        CommersantTui()
    }
}
