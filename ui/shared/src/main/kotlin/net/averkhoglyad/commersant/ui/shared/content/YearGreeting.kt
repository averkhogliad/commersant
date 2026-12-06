package net.averkhoglyad.commersant.ui.shared.content

/**
 * Тексты годового баннера YearGreeting — контент-слой общего UI-модуля дословно.
 *
 * Источник: `reverse/disasm/strings.txt` @0c46c/@0c475 (CS `0ab6:190C`/`0ab6:1915`),
 * `STATE_7.48` §13.Y: две раздельные строки с сохранёнными граничными пробелами.
 * Склейка частей и число года — не дело ядра: вёрстка собирает баннер сама.
 */
object YearGreeting {

    /** Ведущая часть баннера: `0ab6:190C`; завершающий пробел сохранён. */
    const val BANNER_PREFIX: String = "С Новым "

    /** Завершающая часть баннера: `0ab6:1915`; ведущий пробел сохранён. */
    const val BANNER_SUFFIX: String = " Годом!"
}
