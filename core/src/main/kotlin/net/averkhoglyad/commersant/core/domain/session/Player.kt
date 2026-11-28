package net.averkhoglyad.commersant.core.domain.session

import java.math.BigDecimal
import java.time.LocalDate

/**
 * Снимок игрока после стартовой инициализации.
 *
 * `notability` — не-денежная величина (`Double`); баланс — денежная `BigDecimal` со
 * scale 2 (`openspec/changes/add-month-events/specs/game/money/spec.md`).
 *
 * Имущество партии паспорту игрока не принадлежит: уровни и стоимости авто и дома,
 * запасы нефти и земли хранятся в самостоятельном поле сессии [GameSession.estate]
 * ([Estate], `openspec/changes/add-estate-state/specs/game/estate/spec.md`).
 *
 * Банковские суммы вкладов и кредитов паспорту игрока не принадлежат: они хранятся в
 * едином банковском состоянии партии [BankState] (`GameSession.bank`).
 *
 * `notability` — персональная «заметность» (`oil_price[active]` оригинала), а не рыночная
 * цена нефти. Источник: `docs/original/2 §10.3`, §10.6; критерии AC-S4, AC-S8, AC-S9.
 */
data class Player(
    val name: String,
    /** Персональная заметность, `[5556..11112)`. */
    val notability: Double,
    val balance: BigDecimal,
    /** День рождения по честному календарю. */
    val birthday: LocalDate,
    /** Процент мафии; на старте `0`. */
    val mafiaPercent: Int,
)
