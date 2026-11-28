package net.averkhoglyad.commersant.core.domain.session

import java.time.LocalDate

/**
 * Иммутабельный снимок партии после стартовой инициализации.
 *
 * Имущество партии — самостоятельное поле [estate] ([Estate]).
 * Банковское состояние вкладов и кредитов — самостоятельное поле [bank] ([BankState]),
 * рядом с паспортом [player] и месячными структурами [monthly].
 *
 * Источник: `docs/original/2 §10`; критерии AC-S3..S9. Игровое время и смену даты
 * ведёт движок (change `add-game-time`), поэтому в снимке хранится только стартовая дата.
 */
data class GameSession(
    val date: LocalDate,
    val world: World,
    val player: Player,
    val estate: Estate,
    val bank: BankState,
    val monthly: MonthlyStructures,
    val prices: AssetPrices,
) {
    companion object {
        /** Стартовая дата партии — 1.1.1999. */
        val START_DATE: LocalDate = LocalDate.of(1999, 1, 1)
    }
}
