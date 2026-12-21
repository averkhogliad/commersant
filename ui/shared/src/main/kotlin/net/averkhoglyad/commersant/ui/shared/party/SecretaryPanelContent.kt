package net.averkhoglyad.commersant.ui.shared.party

import java.time.LocalDate
import kotlin.math.roundToLong
import net.averkhoglyad.commersant.core.domain.secretary.ObligationJournal
import net.averkhoglyad.commersant.core.domain.secretary.ObligationRow
import net.averkhoglyad.commersant.core.domain.session.GameSession
import net.averkhoglyad.commersant.ui.shared.content.SecretaryMessages

/**
 * Построение готового состояния окна Секретаря из проекции ядра и снимка партии
 * (`game/secretary-ui` R8–R9; design `add-secretary-ui` §«Компонент и GUI-хром»).
 *
 * Единственная точка преобразования значений ядра в представление: подписи видов,
 * обозначения сроков и суммы формируются здесь, верстка только размещает готовые
 * значения. Бизнес-вычислений нет: строки, сроки, суммы и порядок приходят из проекции
 * ядра ([ObligationJournalProjection]), сводка — из полей снимка; форматируются только
 * представление сумм ([PartyMoneyFormat]) и целое представление запасов (правило шапки
 * экрана партии). Даты не форматируются: это слой рендеринга GUI.
 */
internal object SecretaryPanelContent {

    /** Собирает состояние окна из проекции журнала и снимка партии. */
    fun state(journal: ObligationJournal, session: GameSession): SecretaryPanelState =
        SecretaryPanelState(
            summary = summary(session),
            rows = journal.rows.map { row -> rowState(row, session.date) },
        )

    /** Сводка снимка: значения полей как есть, суммы — целыми гроблями. */
    private fun summary(session: GameSession): SecretarySummaryState =
        SecretarySummaryState(
            name = session.player.name,
            balance = PartyMoneyFormat.formatGrobels(session.player.balance),
            houseValue = PartyMoneyFormat.formatGrobels(session.estate.house.value),
            carValue = PartyMoneyFormat.formatGrobels(session.estate.car.value),
            oil = wholeNumber(session.estate.oil),
            land = wholeNumber(session.estate.land),
            date = session.date,
        )

    /**
     * Готовая строка журнала: подпись вида, обозначение срока и сумма по виду строки
     * ядра. Срок и сумма не пересчитываются — берутся из проекции.
     */
    private fun rowState(row: ObligationRow, today: LocalDate): SecretaryRowState =
        when (row) {
            is ObligationRow.LoanRepayment -> SecretaryRowState(
                kind = SecretaryRowKind.LOAN,
                title = SecretaryMessages.KIND_LOAN,
                deadline = SecretaryDeadline.Months(SecretaryMessages.deadlineInMonths(row.termMonths)),
                amount = PartyMoneyFormat.formatGrobels(row.amount),
            )
            is ObligationRow.DepositPayout -> SecretaryRowState(
                kind = SecretaryRowKind.DEPOSIT,
                title = SecretaryMessages.KIND_DEPOSIT,
                deadline = SecretaryDeadline.Months(SecretaryMessages.deadlineInMonths(row.termMonths)),
                amount = PartyMoneyFormat.formatGrobels(row.amount),
            )
            is ObligationRow.Birthday -> SecretaryRowState(
                kind = SecretaryRowKind.BIRTHDAY,
                title = SecretaryMessages.KIND_BIRTHDAY,
                deadline = SecretaryDeadline.Birthday(
                    label = birthdayLabel(row, today),
                    date = row.date,
                ),
                amount = null,
            )
            is ObligationRow.Heating -> SecretaryRowState(
                kind = SecretaryRowKind.HEATING,
                title = SecretaryMessages.KIND_HEATING,
                deadline = SecretaryDeadline.Monthly,
                amount = PartyMoneyFormat.formatGrobels(row.amount),
            )
        }

    /**
     * Обозначение срока дня рождения: «сегодня», только если ближайшая дата совпадает
     * с календарной датой партии; иначе «в течение года».
     *
     * Признак «сегодня» сравнивает дату строки с датой снимка: срок строки в полных
     * календарных месяцах (`termMonths`) равен `0` и для дня рождения меньше чем через
     * месяц, поэтому как предикат «сегодня» он не годится.
     */
    private fun birthdayLabel(row: ObligationRow.Birthday, today: LocalDate): String =
        if (row.date == today) {
            SecretaryMessages.DEADLINE_TODAY
        } else {
            SecretaryMessages.DEADLINE_WITHIN_YEAR
        }

    /** Целое представление запаса — то же правило, что у шапки экрана партии. */
    private fun wholeNumber(value: Double): String = value.roundToLong().toString()
}
