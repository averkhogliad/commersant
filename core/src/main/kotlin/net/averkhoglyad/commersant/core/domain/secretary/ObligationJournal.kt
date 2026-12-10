package net.averkhoglyad.commersant.core.domain.secretary

import net.averkhoglyad.commersant.core.domain.session.GameSession

/**
 * Иммутабельная проекция журнала обязательств партии (`game/secretary` R1–R5).
 *
 * Журнал — чистая производная полного снимка [GameSession],
 * а не состояние движка (ADR 0004): он не вызывает источник случайности, не меняет
 * снимок и не содержит величин, которых нет в снимке. Строки отсортированы по
 * возрастанию срока, отопление — последняя как повторяющаяся.
 *
 * @property rows строки журнала в порядке отображения; банковские строки и день
 *   рождения — по возрастанию срока, отопление — последнее
 * @property summary денежная сводка горизонта по банковским строкам
 */
data class ObligationJournal(
    val rows: List<ObligationRow>,
    val summary: ObligationSummary,
)
