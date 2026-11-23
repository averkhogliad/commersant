package net.averkhoglyad.commersant.core.domain.session

import java.time.LocalDate

/**
 * Иммутабельный снимок партии после стартовой инициализации.
 *
 * Источник: `docs/original/2 §10`; критерии AC-S3..S9. Игровое время и смену даты
 * ведёт движок (change `add-game-time`), поэтому в снимке хранится только стартовая дата.
 */
data class GameSession(
    val date: LocalDate,
    val world: World,
    val player: Player,
    val monthly: MonthlyStructures,
    val prices: AssetPrices,
) {
    companion object {
        /** Стартовая дата партии — 1.1.1999. */
        val START_DATE: LocalDate = LocalDate.of(1999, 1, 1)
    }
}
