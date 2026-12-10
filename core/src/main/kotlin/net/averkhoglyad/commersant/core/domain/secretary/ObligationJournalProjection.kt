package net.averkhoglyad.commersant.core.domain.secretary

import net.averkhoglyad.commersant.core.domain.money.MoneyMath
import net.averkhoglyad.commersant.core.domain.session.BankState
import net.averkhoglyad.commersant.core.domain.session.GameSession
import java.math.BigDecimal
import java.time.LocalDate
import java.time.Period
import kotlin.math.ceil

/**
 * Чистая проекция журнала обязательств из полного снимка партии (`game/secretary`
 * R1–R5; design `add-secretary-ui` §«Журнал — чистая проекция снимка», §«Горизонт
 * 12 месяцев», §«Состав журнала: без счетов и мафии»).
 *
 * Горизонт — годовой круг банковского состояния: месячные слоты `1..12`
 * ([BankState.MONTHS_COUNT]). В журнал входят:
 * - погашение кредита — ненулевой слот `loans[i]` с положительным сроком `loanDue[i]`;
 * - выплата вклада — ненулевой слот `deposits[i]` с положительным сроком
 *   `depositMaturity[i]`;
 * - ближайший наступающий день рождения игрока `Player.birthday` относительно
 *   календарной даты партии `GameSession.date` (в пределах года; сегодняшний — сегодня);
 * - сезонное отопление `World.heatingOilCost` как повторяющийся расход нефти.
 *
 * Срок банковской строки — целые месяцы до погашения/выплаты, округление срока слота
 * вверх; срок строки дня рождения — полные календарные месяцы до ближайшей даты
 * (у сегодняшней — `0`). Строки упорядочены по возрастанию срока; при равном сроке
 * сохраняется порядок построения — слоты банка по индексу месяца, затем день рождения;
 * отопление всегда последнее. Сводка считает только денежные строки банка.
 *
 * Счета за дом/землю и мафиозные платежи в журнал не входят: их суммы разыгрываются
 * закрытием месяца и заранее неизвестны (design §«Состав журнала: без счетов и
 * мафии»). Вычисление не обращается к источнику случайности и не мутирует снимок.
 */
object ObligationJournalProjection {

    /**
     * Строит журнал обязательств из [session].
     *
     * Проекция детерминирована: равные снимки дают равные журналы, входной снимок
     * остаётся неизменным.
     */
    fun project(session: GameSession): ObligationJournal {
        val rows = buildList {
            addAll(bankRows(session.bank))
            val birthdayDate = nearestBirthday(session.player.birthday, session.date)
            add(
                ObligationRow.Birthday(
                    termMonths = monthsUntil(session.date, birthdayDate),
                    date = birthdayDate,
                ),
            )
            add(ObligationRow.Heating(amount = session.world.heatingOilCost))
        }.sortedWith(compareBy(::sortTerm))

        return ObligationJournal(rows = rows, summary = summarize(rows))
    }

    /**
     * Банковские строки по месячным слотам: кредит и вклад каждого слота, только
     * ненулевая сумма с положительным сроком (`game/secretary` R1).
     */
    private fun bankRows(bank: BankState): List<ObligationRow> {
        val rows = mutableListOf<ObligationRow>()
        for (index in 0 until BankState.MONTHS_COUNT) {
            val deposit = bank.deposits[index]
            val depositMaturity = bank.depositMaturity[index]
            if (deposit > BigDecimal.ZERO && depositMaturity > 0.0) {
                rows += ObligationRow.DepositPayout(
                    termMonths = wholeMonthsUp(depositMaturity),
                    amount = deposit,
                )
            }

            val loan = bank.loans[index]
            val loanDue = bank.loanDue[index]
            if (loan > BigDecimal.ZERO && loanDue > 0.0) {
                rows += ObligationRow.LoanRepayment(
                    termMonths = wholeMonthsUp(loanDue),
                    amount = loan,
                )
            }
        }
        return rows
    }

    /**
     * Ближайшая наступающая дата рождения: день и месяц `birthday` в текущем году
     * партии, а если эта дата уже прошла — в следующем году. Сегодняшняя дата остаётся
     * сегодняшней. 29 февраля в невисокосном году разрешается `LocalDate` последним
     * днём месяца (28 февраля).
     */
    private fun nearestBirthday(birthday: LocalDate, today: LocalDate): LocalDate {
        val thisYear = birthday.withYear(today.year)
        return if (thisYear.isBefore(today)) birthday.withYear(today.year + 1) else thisYear
    }

    /** Полные календарные месяцы между [from] и [to]; у равных дат — `0`. */
    private fun monthsUntil(from: LocalDate, to: LocalDate): Int =
        Period.between(from, to).toTotalMonths().toInt()

    /** Срок слота в целых месяцах с округлением вверх (`1.5` → `2`). */
    private fun wholeMonthsUp(termMonths: Double): Int = ceil(termMonths).toInt()

    /**
     * Ключ сортировки строки: срок в месяцах; повторяющееся отопление ставится после
     * всех срочных строк.
     */
    private fun sortTerm(row: ObligationRow): Int = when (row) {
        is ObligationRow.LoanRepayment -> row.termMonths
        is ObligationRow.DepositPayout -> row.termMonths
        is ObligationRow.Birthday -> row.termMonths
        is ObligationRow.Heating -> Int.MAX_VALUE
    }

    /** Денежная сводка только по банковским строкам (`game/secretary` R3). */
    private fun summarize(rows: List<ObligationRow>): ObligationSummary {
        var payable = BigDecimal.ZERO
        var receivable = BigDecimal.ZERO
        rows.forEach { row ->
            when (row) {
                is ObligationRow.LoanRepayment -> payable += row.amount
                is ObligationRow.DepositPayout -> receivable += row.amount
                is ObligationRow.Birthday, is ObligationRow.Heating -> Unit
            }
        }
        return ObligationSummary(
            payable = MoneyMath.normalize(payable),
            receivable = MoneyMath.normalize(receivable),
            net = MoneyMath.normalize(receivable.subtract(payable)),
        )
    }
}
