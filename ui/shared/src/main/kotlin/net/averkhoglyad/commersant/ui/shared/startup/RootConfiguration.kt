package net.averkhoglyad.commersant.ui.shared.startup

/**
 * Конфигурации стека состояний запуска: меню → ввод имени → партия.
 *
 * Стек ведёт корневой компонент; верстка состояний появится в change `add-gui-layout`.
 */
sealed interface RootConfiguration {

    data object Menu : RootConfiguration

    data object NameInput : RootConfiguration

    /** Партия: движок создаётся точкой сборки при подтверждении имени, payload в конфигурации нет. */
    data object Party : RootConfiguration
}
