package net.averkhoglyad.commersant.ui.shared.startup

/**
 * Дочерние состояния корневого компонента запуска.
 *
 * Меню не имеет собственного состояния; ввод имени и партия держат компоненты
 * с наблюдаемым состоянием для адаптеров.
 */
sealed interface RootChild {

    data object Menu : RootChild

    class NameInput(val component: NameInputComponent) : RootChild

    class Party(val component: PartyComponent) : RootChild
}
