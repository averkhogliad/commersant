package net.averkhoglyad.commersant.app.tui

import net.averkhoglyad.commersant.ui.tui.runCommersantTui

/**
 * Точка входа терминального приложения.
 *
 * Хост не знает о Mosaic и Compose: запуск инкапсулирован в `:ui:tui`.
 * Запускать из настоящего терминала: Gradle и IDE не дают TTY.
 */
fun main() = runCommersantTui()
