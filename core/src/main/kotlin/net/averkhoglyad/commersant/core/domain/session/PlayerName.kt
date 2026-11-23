package net.averkhoglyad.commersant.core.domain.session

/**
 * Правила имени игрока.
 *
 * Оригинал запрашивает имя диалогом «Имя [10 букв] :» и не принимает пустое значение.
 * Источник: `docs/original/2 §10.1`; `docs/adr/0004_engine_ui_contract.md` §3.4.
 */
object PlayerName {

    /** Предельная длина имени в символах. */
    const val MAX_LENGTH: Int = 10

    /** Значение поля по умолчанию в диалоге ввода имени. */
    const val DEFAULT: String = "Игрок"

    /** Имя допустимо, если оно непусто и не длиннее [MAX_LENGTH]. */
    fun isValid(name: String): Boolean = name.isNotBlank() && name.length <= MAX_LENGTH
}
