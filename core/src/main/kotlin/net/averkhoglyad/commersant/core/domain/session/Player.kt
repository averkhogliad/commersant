package net.averkhoglyad.commersant.core.domain.session

import java.math.BigDecimal
import java.time.LocalDate

/**
 * Снимок игрока после стартовой инициализации.
 *
 * `notability`, `oil` и `land` — не-денежные величины (`Double`); баланс, стоимости
 * активов и банковские суммы — денежные `BigDecimal` со scale 2
 * (`openspec/changes/add-month-events/specs/game/money/spec.md`).
 *
 * `notability` — персональная «заметность» (`oil_price[active]` оригинала), а не рыночная
 * цена нефти. Источник: `docs/original/2 §10.3`, §10.6; критерии AC-S4, AC-S8, AC-S9.
 */
data class Player(
    val name: String,
    /** Персональная заметность, `[5556..11112)`. */
    val notability: Double,
    val balance: BigDecimal,
    /** Запас нефти, `[150..299]`. */
    val oil: Double,
    /** Запас земли, `[50..99]`. */
    val land: Double,
    /** Сумма вкладов; на старте `0.00`. */
    val depositsTotal: BigDecimal,
    /** Сумма кредитов; на старте `0.00`. */
    val loansTotal: BigDecimal,
    /** Уровень авто, `[1..7]`. */
    val carLevel: Int,
    /** Уровень дома, `[1..7]`. */
    val houseLevel: Int,
    val carValue: BigDecimal,
    val houseValue: BigDecimal,
    /** День рождения по честному календарю. */
    val birthday: LocalDate,
    /** Процент мафии; на старте `0`. */
    val mafiaPercent: Int,
)
