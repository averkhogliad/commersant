package net.averkhoglyad.commersant.core.domain.session

/**
 * Правила имени игрока.
 *
 * Оригинал запрашивает имя диалогом «Имя [10 букв] :» и не принимает пустое значение.
 * Источник правила: `docs/original/2 §10.1`. Пункт `docs/adr/0004_engine_ui_contract.md`
 * §3.4 отозван в части размещения контента: см. `docs/adr/011_ui_content_layer.md` §3.2.
 */
object PlayerName {

    /** Предельная длина имени в символах. */
    const val MAX_LENGTH: Int = 10

    /** Имя допустимо, если оно непусто и не длиннее [MAX_LENGTH]. */
    fun isValid(name: String): Boolean = name.isNotBlank() && name.length <= MAX_LENGTH
}
