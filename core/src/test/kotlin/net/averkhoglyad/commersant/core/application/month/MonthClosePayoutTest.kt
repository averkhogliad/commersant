package net.averkhoglyad.commersant.core.application.month

import net.averkhoglyad.commersant.core.domain.event.BankUpdate
import net.averkhoglyad.commersant.core.domain.event.MoneyDelta
import net.averkhoglyad.commersant.core.domain.money.MoneyMath
import net.averkhoglyad.commersant.core.domain.session.BankState
import net.averkhoglyad.commersant.core.domain.session.GameSession
import net.averkhoglyad.commersant.core.domain.session.TestGameSessions
import net.averkhoglyad.commersant.core.ports.random.RandomSource
import java.math.BigDecimal
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * Детерминированный источник случайности: `nextInt` возвращает нижнюю границу,
 * `nextDouble` — `0.9`. Закрытия в тестах не зависят от значений розыгрышей: доли
 * налогов не разыгрываются (май–июль), порог пересчёта цен не пройден.
 */
private object PayoutFixedRandomSource : RandomSource {

    override fun nextInt(fromInclusive: Int, untilExclusive: Int): Int = fromInclusive

    override fun nextDouble(): Double = 0.9
}

/** Месячный слот банка: сумма, ставка начисления и срок (вклад — выплаты, кредит — погашения). */
private data class Slot(
    val sum: String,
    val rate: Double = 0.0,
    val term: Double = 0.0,
)

private val MAY_31 = LocalDate.of(1999, 5, 31)
private val JUNE_1 = LocalDate.of(1999, 6, 1)
private val JUNE_30 = LocalDate.of(1999, 6, 30)
private val JULY_1 = LocalDate.of(1999, 7, 1)
private val JULY_31 = LocalDate.of(1999, 7, 31)
private val AUGUST_1 = LocalDate.of(1999, 8, 1)
private val AUGUST_31 = LocalDate.of(1999, 8, 31)
private val SEPTEMBER_1 = LocalDate.of(1999, 9, 1)

/** Последовательные закрытия мая–августа: счёт «N закрытий» проверяется на них. */
private val MONTH_SEQUENCE = listOf(
    MAY_31 to JUNE_1,
    JUNE_30 to JULY_1,
    JULY_31 to AUGUST_1,
    AUGUST_31 to SEPTEMBER_1,
)

/**
 * Сессия с заданными месячными слотами банка. Итоговые суммы вкладов и кредитов
 * выводятся из сумм слотов; прочие поля снимка — из `TestGameSessions.assembled()`.
 */
private fun session(
    balance: String = "1000.00",
    depositSlots: Map<Int, Slot> = emptyMap(),
    loanSlots: Map<Int, Slot> = emptyMap(),
): GameSession {
    val base = TestGameSessions.assembled()
    val deposits = base.bank.deposits.toMutableList()
    val depositRates = base.bank.depositRates.toMutableList()
    val depositMaturity = base.bank.depositMaturity.toMutableList()
    depositSlots.forEach { (index, slot) ->
        deposits[index] = BigDecimal(slot.sum)
        depositRates[index] = slot.rate
        depositMaturity[index] = slot.term
    }
    val loans = base.bank.loans.toMutableList()
    val loanRates = base.bank.loanRates.toMutableList()
    val loanDue = base.bank.loanDue.toMutableList()
    loanSlots.forEach { (index, slot) ->
        loans[index] = BigDecimal(slot.sum)
        loanRates[index] = slot.rate
        loanDue[index] = slot.term
    }
    return base.copy(
        player = base.player.copy(balance = BigDecimal(balance)),
        bank = base.bank.copy(
            depositsTotal = totalOf(deposits),
            loansTotal = totalOf(loans),
            deposits = deposits,
            loans = loans,
            depositRates = depositRates,
            loanRates = loanRates,
            depositMaturity = depositMaturity,
            loanDue = loanDue,
        ),
    )
}

/** Денежная сумма списка слотов с единственной нормировкой scale 2. */
private fun totalOf(slots: List<BigDecimal>): BigDecimal =
    MoneyMath.normalize(slots.fold(BigDecimal.ZERO) { total, slot -> total.add(slot) })

private fun close(
    session: GameSession,
    previousDate: LocalDate = MAY_31,
    nextDate: LocalDate = JUNE_1,
    random: RandomSource = PayoutFixedRandomSource,
): MonthCloseResult = MonthClose.close(
    session = session,
    previousDate = previousDate,
    nextDate = nextDate,
    random = random,
)

/** Несколько последовательных закрытий месяца: снимок каждого входа — выход предыдущего. */
private fun closeMonths(session: GameSession, count: Int): List<MonthCloseResult> {
    val results = mutableListOf<MonthCloseResult>()
    var current = session
    for (index in 0 until count) {
        val (previousDate, nextDate) = MONTH_SEQUENCE[index]
        val result = close(current, previousDate, nextDate)
        results += result
        current = result.session
    }
    return results
}

/**
 * Источник случайности со счётчиками розыгрышей: тест негативного скоупа T2
 * доказывает, что погашение кредита не добавляет и не смещает обращений.
 * Значения совпадают с [PayoutFixedRandomSource].
 */
private class CountingRandomSource : RandomSource {

    /** Диапазоны всех запрошенных `nextInt` в порядке вызова. */
    val intBounds = mutableListOf<IntRange>()

    /** Значения всех запрошенных `nextDouble` в порядке вызова. */
    val doubles = mutableListOf<Double>()

    override fun nextInt(fromInclusive: Int, untilExclusive: Int): Int {
        intBounds += fromInclusive until untilExclusive
        return fromInclusive
    }

    override fun nextDouble(): Double {
        doubles += 0.9
        return 0.9
    }
}

/**
 * Тик сроков, выплата вклада (T1) и погашение кредита (T2) change `add-bank-payouts`:
 * критерии приёмки задач T1 и T2.
 */
class MonthClosePayoutTest {

    // Критерий 1: срок `3` — выплата на третьем закрытии, с начислением того же закрытия.

    @Test
    fun `deposit with term three pays on the third close with the same close accrual`() {
        val original = session(
            depositSlots = mapOf(0 to Slot(sum = "400.00", rate = 10.0, term = 3.0)),
        )

        val closes = closeMonths(original, count = 3)
        val first = closes[0]
        val second = closes[1]
        val third = closes[2]

        // Первые два закрытия: срок тикается, слот начисляется, выплаты нет.
        assertEquals(2.0, first.session.bank.depositMaturity[0], 0.0)
        assertEquals(BigDecimal("440.00"), first.session.bank.deposits[0])
        assertEquals(BigDecimal("440.00"), first.session.bank.depositsTotal)
        assertEquals(BigDecimal("999.97"), first.session.player.balance)
        assertEquals(1.0, second.session.bank.depositMaturity[0], 0.0)
        assertEquals(BigDecimal("484.00"), second.session.bank.deposits[0])
        assertEquals(BigDecimal("484.00"), second.session.bank.depositsTotal)
        assertEquals(BigDecimal("999.94"), second.session.player.balance)

        // Третье закрытие: выплата всего слота, включая проценты 484.00 × 10 / 100.
        // Баланс: 999.94 − 0.03 начислений + 532.40 выплаты.
        assertEquals(0.0, third.session.bank.depositMaturity[0], 0.0)
        assertEquals(BigDecimal("0.00"), third.session.bank.deposits[0])
        assertEquals(BigDecimal("0.00"), third.session.bank.depositsTotal)
        assertEquals(BigDecimal("1532.31"), third.session.player.balance)
    }

    // Критерий 2: «последняя единица» — срок `1` выплачивается в этом же закрытии.

    @Test
    fun `deposit with term one pays in the same close`() {
        val original = session(
            depositSlots = mapOf(3 to Slot(sum = "400.00", rate = 10.0, term = 1.0)),
        )

        val result = close(original)

        assertEquals(0.0, result.session.bank.depositMaturity[3], 0.0)
        assertEquals(BigDecimal("0.00"), result.session.bank.deposits[3])
        assertEquals(BigDecimal("0.00"), result.session.bank.depositsTotal)
        // 1000.00 − 0.03 начислений + 440.00 (слот с процентами этого закрытия).
        assertEquals(BigDecimal("1439.97"), result.session.player.balance)
    }

    // Критерий 3: тик всех сроков за одно закрытие; суммы слотов и ставки не меняются.

    @Test
    fun `tick decrements all deposit and loan terms without touching slot sums and rates`() {
        val original = session(
            depositSlots = mapOf(
                0 to Slot(sum = "100.00", rate = 0.0, term = 3.0),
                5 to Slot(sum = "50.00", rate = 0.0, term = 4.0),
            ),
            loanSlots = mapOf(
                1 to Slot(sum = "200.00", rate = 0.0, term = 5.0),
                7 to Slot(sum = "70.00", rate = 0.0, term = 2.0),
            ),
        )

        val result = close(original)

        assertEquals(2.0, result.session.bank.depositMaturity[0], 0.0)
        assertEquals(3.0, result.session.bank.depositMaturity[5], 0.0)
        assertEquals(4.0, result.session.bank.loanDue[1], 0.0)
        assertEquals(1.0, result.session.bank.loanDue[7], 0.0)
        // Нулевые сроки не тикаются и остаются нулевыми.
        assertEquals(0.0, result.session.bank.depositMaturity[1], 0.0)
        assertEquals(0.0, result.session.bank.loanDue[0], 0.0)
        // Месячные суммы слотов тиком не меняются (ставки слотов нулевые), выплаты нет.
        assertEquals(BigDecimal("100.00"), result.session.bank.deposits[0])
        assertEquals(BigDecimal("50.00"), result.session.bank.deposits[5])
        assertEquals(BigDecimal("200.00"), result.session.bank.loans[1])
        assertEquals(BigDecimal("70.00"), result.session.bank.loans[7])
        assertEquals(BigDecimal("150.00"), result.session.bank.depositsTotal)
        assertEquals(BigDecimal("270.00"), result.session.bank.loansTotal)
        assertEquals(BigDecimal("999.97"), result.session.player.balance)
        // Ставки слотов прежние (negative scope: тик их не трогает).
        assertEquals(original.bank.depositRates, result.session.bank.depositRates)
        assertEquals(original.bank.loanRates, result.session.bank.loanRates)
    }

    // Критерий 4: несколько вкладов одного слота — одна выплата суммой слота.

    @Test
    fun `several deposits in one slot pay a single slot sum`() {
        // Слот накопил два вклада по 100.00: 100.00 + 100.00 → 200.00.
        val original = session(
            depositSlots = mapOf(2 to Slot(sum = "200.00", rate = 0.0, term = 1.0)),
        )

        val result = close(original)

        assertEquals(BigDecimal("0.00"), result.session.bank.deposits[2])
        assertEquals(BigDecimal("0.00"), result.session.bank.depositsTotal)
        assertEquals(0.0, result.session.bank.depositMaturity[2], 0.0)
        // 1000.00 − 0.03 начислений + 200.00 одной выплаты.
        assertEquals(BigDecimal("1199.97"), result.session.player.balance)
    }

    // Критерий 5: слот с нулевой суммой и нулевым сроком не тикается и не выплачивается.

    @Test
    fun `zero sum slot with zero term is neither ticked nor paid`() {
        val original = session(
            depositSlots = mapOf(4 to Slot(sum = "0.00", rate = 0.0, term = 0.0)),
        )

        val result = close(original)

        assertEquals(0.0, result.session.bank.depositMaturity[4], 0.0)
        assertEquals(BigDecimal("0.00"), result.session.bank.deposits[4])
        assertEquals(BigDecimal("0.00"), result.session.bank.depositsTotal)
        assertEquals(BigDecimal("999.97"), result.session.player.balance)
        // Payload прежний: нулевые изменения и незаполненные поля срока.
        assertEquals(
            BankUpdate(
                deposits = MoneyDelta(BigDecimal("0.00"), BigDecimal("0.00")),
                loans = MoneyDelta(BigDecimal("0.00"), BigDecimal("0.00")),
            ),
            result.event.bankUpdate,
        )
        assertNull(result.event.bankUpdate.depositPayout)
        assertNull(result.event.bankUpdate.loanRepayment)
    }

    // Критерий 6: нет повторной выплаты на следующем закрытии.

    @Test
    fun `no repeated payout on the next close after slot and term are reset`() {
        val original = session(
            depositSlots = mapOf(0 to Slot(sum = "100.00", rate = 0.0, term = 1.0)),
        )

        val closes = closeMonths(original, count = 2)
        val first = closes[0]
        val second = closes[1]

        // Первое закрытие: выплата 100.00 слотом целиком.
        assertEquals(BigDecimal("1099.97"), first.session.player.balance)
        assertEquals(BigDecimal("0.00"), first.session.bank.deposits[0])
        assertEquals(BigDecimal("0.00"), first.session.bank.depositsTotal)
        assertEquals(0.0, first.session.bank.depositMaturity[0], 0.0)

        // Второе закрытие: слот и срок обнулены — только начисления месяца.
        assertEquals(BigDecimal("1099.94"), second.session.player.balance)
        assertEquals(BigDecimal("0.00"), second.session.bank.deposits[0])
        assertEquals(BigDecimal("0.00"), second.session.bank.depositsTotal)
        assertEquals(0.0, second.session.bank.depositMaturity[0], 0.0)
    }

    // T2, критерий 1: кредит со сроком `2` погашается на втором закрытии,
    // сумма — слот целиком с процентами того же закрытия.

    @Test
    fun `loan with term two is repaid on the second close with the same close accrual`() {
        val original = session(
            loanSlots = mapOf(0 to Slot(sum = "300.00", rate = 10.0, term = 2.0)),
        )

        val closes = closeMonths(original, count = 2)
        val first = closes[0]
        val second = closes[1]

        // Первое закрытие: срок тикается, слот начисляется, погашения нет.
        assertEquals(1.0, first.session.bank.loanDue[0], 0.0)
        assertEquals(BigDecimal("330.00"), first.session.bank.loans[0])
        assertEquals(BigDecimal("330.00"), first.session.bank.loansTotal)
        assertEquals(BigDecimal("999.97"), first.session.player.balance)

        // Второе закрытие: списание слота целиком (330.00 × 10 / 100 = 363.00).
        // Баланс: 999.97 − 0.03 начислений − 363.00 погашения.
        assertEquals(0.0, second.session.bank.loanDue[0], 0.0)
        assertEquals(BigDecimal("0.00"), second.session.bank.loans[0])
        assertEquals(BigDecimal("0.00"), second.session.bank.loansTotal)
        assertEquals(BigDecimal("636.94"), second.session.player.balance)
        // Начисление закрытия по прежним значениям: 330.00 → 363.00.
        assertEquals(
            MoneyDelta(BigDecimal("330.00"), BigDecimal("363.00")),
            second.event.bankUpdate.loans,
        )
    }

    // T2, критерий 2: отрицательный баланс после погашения, банкротства нет.

    @Test
    fun `repayment of a loan exceeding the balance leaves a negative balance without bankruptcy`() {
        val original = session(
            balance = "50.00",
            loanSlots = mapOf(2 to Slot(sum = "300.00", rate = 0.0, term = 1.0)),
        )

        val result = close(original)

        // Погашение списывает 300.00: 50.00 − 300.00 = −250.00; месячное закрытие
        // дополнительно списывает 0.03 начислений.
        assertEquals(BigDecimal("-250.03"), result.session.player.balance)
        assertEquals(BigDecimal("0.00"), result.session.bank.loans[2])
        assertEquals(BigDecimal("0.00"), result.session.bank.loansTotal)
        assertEquals(0.0, result.session.bank.loanDue[2], 0.0)
        // События движка прежние: одно закрытие месяца с тремя начислениями.
        assertEquals(3, result.event.taxes.size)
    }

    // T2, критерий 3: нет повторного погашения на следующем закрытии.

    @Test
    fun `no repeated repayment on the next close after loan slot and due are reset`() {
        val original = session(
            loanSlots = mapOf(0 to Slot(sum = "100.00", rate = 0.0, term = 1.0)),
        )

        val closes = closeMonths(original, count = 2)
        val first = closes[0]
        val second = closes[1]

        // Первое закрытие: погашение 100.00 слотом целиком.
        assertEquals(BigDecimal("899.97"), first.session.player.balance)
        assertEquals(BigDecimal("0.00"), first.session.bank.loans[0])
        assertEquals(BigDecimal("0.00"), first.session.bank.loansTotal)
        assertEquals(0.0, first.session.bank.loanDue[0], 0.0)

        // Второе закрытие: слот и срок обнулены — только начисления месяца.
        assertEquals(BigDecimal("899.94"), second.session.player.balance)
        assertEquals(BigDecimal("0.00"), second.session.bank.loans[0])
        assertEquals(BigDecimal("0.00"), second.session.bank.loansTotal)
        assertEquals(0.0, second.session.bank.loanDue[0], 0.0)
    }

    // T2, критерий 4: вклад со сроком 1 и кредит со сроком 2 тикаются независимо.

    @Test
    fun `deposit term one and loan term two are ticked independently`() {
        val original = session(
            depositSlots = mapOf(1 to Slot(sum = "100.00", rate = 0.0, term = 1.0)),
            loanSlots = mapOf(5 to Slot(sum = "200.00", rate = 0.0, term = 2.0)),
        )

        val closes = closeMonths(original, count = 2)
        val first = closes[0]
        val second = closes[1]

        // Первое закрытие: вклад выплачен, кредит только тикнулся.
        assertEquals(0.0, first.session.bank.depositMaturity[1], 0.0)
        assertEquals(BigDecimal("0.00"), first.session.bank.deposits[1])
        assertEquals(BigDecimal("1099.97"), first.session.player.balance)
        assertEquals(1.0, first.session.bank.loanDue[5], 0.0)
        assertEquals(BigDecimal("200.00"), first.session.bank.loans[5])
        assertEquals(BigDecimal("200.00"), first.session.bank.loansTotal)

        // Второе закрытие: кредит погашен, повторной выплаты вклада нет.
        assertEquals(0.0, second.session.bank.loanDue[5], 0.0)
        assertEquals(BigDecimal("0.00"), second.session.bank.loans[5])
        assertEquals(BigDecimal("0.00"), second.session.bank.loansTotal)
        assertEquals(BigDecimal("899.94"), second.session.player.balance)
        assertEquals(BigDecimal("0.00"), second.session.bank.deposits[1])
        assertEquals(BigDecimal("0.00"), second.session.bank.depositsTotal)
    }

    // T2, критерий 6: нулевые кредитные слоты без срока — без действий.

    @Test
    fun `zero loan slots with zero due produce no repayment`() {
        val original = session(
            loanSlots = mapOf(4 to Slot(sum = "0.00", rate = 0.0, term = 0.0)),
        )

        val result = close(original)

        assertEquals(0.0, result.session.bank.loanDue[4], 0.0)
        assertEquals(BigDecimal("0.00"), result.session.bank.loans[4])
        assertEquals(BigDecimal("0.00"), result.session.bank.loansTotal)
        assertEquals(BigDecimal("999.97"), result.session.player.balance)
        // Payload прежний: нулевые изменения и незаполненные поля срока.
        assertEquals(
            BankUpdate(
                deposits = MoneyDelta(BigDecimal("0.00"), BigDecimal("0.00")),
                loans = MoneyDelta(BigDecimal("0.00"), BigDecimal("0.00")),
            ),
            result.event.bankUpdate,
        )
        assertNull(result.event.bankUpdate.depositPayout)
        assertNull(result.event.bankUpdate.loanRepayment)
    }

    // T2, критерий 6 (продолжение): погашение не добавляет розыгрышей и не меняет
    // начисленные проценты и ценовые блоки.

    @Test
    fun `repayment does not change draws, accrued interest or price block`() {
        val withLoan = session(
            loanSlots = mapOf(0 to Slot(sum = "300.00", rate = 10.0, term = 1.0)),
        )
        val withoutLoan = session()
        val withLoanRandom = CountingRandomSource()
        val withoutLoanRandom = CountingRandomSource()

        val withLoanResult = close(withLoan, random = withLoanRandom)
        val withoutLoanResult = close(withoutLoan, random = withoutLoanRandom)

        // Погашение не потребляет ни одного розыгрыша и не смещает последовательность.
        assertEquals(withoutLoanRandom.intBounds, withLoanRandom.intBounds)
        assertEquals(withoutLoanRandom.doubles, withLoanRandom.doubles)
        // Розыгрыш цен не пройден (0.9 ≥ 0.75): цены и ставки прежние.
        assertEquals(withoutLoanResult.session.world, withLoanResult.session.world)
        assertEquals(withoutLoanResult.event.priceUpdates, withLoanResult.event.priceUpdates)
        // Начисленные проценты закрытия прежние: кредитный слот 300.00 → 330.00 до погашения.
        assertEquals(
            MoneyDelta(BigDecimal("300.00"), BigDecimal("330.00")),
            withLoanResult.event.bankUpdate.loans,
        )
        assertEquals(
            MoneyDelta(BigDecimal("0.00"), BigDecimal("0.00")),
            withoutLoanResult.event.bankUpdate.loans,
        )
    }

    // T4, критерий 3: проценты закрывающегося месяца начисляются по прежним значениям
    // при активных на сроке вкладах/кредитах (до тика и закрытий); массивы ставок и
    // цены не пересчитываются.

    @Test
    fun `accrual of the closing month uses pre-tick slot values and keeps rate arrays and prices`() {
        val original = session(
            depositSlots = mapOf(0 to Slot(sum = "1000.00", rate = 10.0, term = 1.0)),
            loanSlots = mapOf(3 to Slot(sum = "500.00", rate = 20.0, term = 2.0)),
        )

        val result = close(original)

        // Блок 4 начисляет по суммам до тика и сохранённым ставкам слотов: вклад
        // 1000.00 → 1100.00, кредит 500.00 → 600.00; выплата вклада того же закрытия
        // несёт сумму слота с начислением 1100.00.
        assertEquals(
            MoneyDelta(BigDecimal("1000.00"), BigDecimal("1100.00")),
            result.event.bankUpdate.deposits,
        )
        assertEquals(
            MoneyDelta(BigDecimal("500.00"), BigDecimal("600.00")),
            result.event.bankUpdate.loans,
        )
        assertEquals(BigDecimal("1100.00"), result.event.bankUpdate.depositPayout)
        assertNull(result.event.bankUpdate.loanRepayment)
        // Кредит со сроком 2 только тикнулся; выплата обнулила слот вклада и его итог.
        assertEquals(BigDecimal("0.00"), result.session.bank.depositsTotal)
        assertEquals(BigDecimal("600.00"), result.session.bank.loansTotal)
        // 1000.00 − 0.03 начислений + 1100.00 выплаты.
        assertEquals(BigDecimal("2099.97"), result.session.player.balance)
        // Массивы ставок слотов и цены прежние: начисление, тик и закрытия их не меняют.
        assertEquals(original.bank.depositRates, result.session.bank.depositRates)
        assertEquals(original.bank.loanRates, result.session.bank.loanRates)
        assertEquals(original.world.landPrice, result.session.world.landPrice)
        assertEquals(original.world.globalOilPrice, result.session.world.globalOilPrice)
        assertEquals(emptyList(), result.event.priceUpdates)
    }

    // T4, критерий 5: пустые слоты не порождают событий срока и не меняют payload.

    @Test
    fun `empty bank slots stay empty and publish no term events`() {
        val result = close(session())

        assertEquals(List(BankState.MONTHS_COUNT) { 0.0 }, result.session.bank.depositMaturity)
        assertEquals(List(BankState.MONTHS_COUNT) { 0.0 }, result.session.bank.loanDue)
        assertEquals(
            List(BankState.MONTHS_COUNT) { BigDecimal("0.00") },
            result.session.bank.deposits,
        )
        assertEquals(
            List(BankState.MONTHS_COUNT) { BigDecimal("0.00") },
            result.session.bank.loans,
        )
        assertEquals(BigDecimal("0.00"), result.session.bank.depositsTotal)
        assertEquals(BigDecimal("0.00"), result.session.bank.loansTotal)
        assertEquals(BigDecimal("999.97"), result.session.player.balance)
        // Payload прежний: нулевые изменения сумм и незаполненные поля срока.
        assertEquals(
            BankUpdate(
                deposits = MoneyDelta(BigDecimal("0.00"), BigDecimal("0.00")),
                loans = MoneyDelta(BigDecimal("0.00"), BigDecimal("0.00")),
            ),
            result.event.bankUpdate,
        )
        assertNull(result.event.bankUpdate.depositPayout)
        assertNull(result.event.bankUpdate.loanRepayment)
    }

    // T4, критерий 5 (assumption A3): сумма слота 0.00 при сроке > 0 закрывается без
    // выплаты/погашения и не меняет payload.

    @Test
    fun `zero sum slot with positive term closes without payout or repayment`() {
        val original = session(
            depositSlots = mapOf(0 to Slot(sum = "0.00", rate = 5.0, term = 1.0)),
            loanSlots = mapOf(1 to Slot(sum = "0.00", rate = 5.0, term = 2.0)),
        )

        val result = close(original)

        // Сроки тикаются и обнуляются, но денежного движения нет: слот нулевой.
        assertEquals(0.0, result.session.bank.depositMaturity[0], 0.0)
        assertEquals(1.0, result.session.bank.loanDue[1], 0.0)
        assertEquals(BigDecimal("0.00"), result.session.bank.deposits[0])
        assertEquals(BigDecimal("0.00"), result.session.bank.loans[1])
        assertEquals(BigDecimal("0.00"), result.session.bank.depositsTotal)
        assertEquals(BigDecimal("0.00"), result.session.bank.loansTotal)
        assertEquals(BigDecimal("999.97"), result.session.player.balance)
        assertEquals(
            BankUpdate(
                deposits = MoneyDelta(BigDecimal("0.00"), BigDecimal("0.00")),
                loans = MoneyDelta(BigDecimal("0.00"), BigDecimal("0.00")),
            ),
            result.event.bankUpdate,
        )
        assertNull(result.event.bankUpdate.depositPayout)
        assertNull(result.event.bankUpdate.loanRepayment)
    }

    // T4, критерий 4: месячный расчёт не создаёт и не пересоздаёт данные сроков —
    // тик только уменьшает существующие сроки и обнуляет наступившие.

    @Test
    fun `tick decrements existing terms only and never creates term data`() {
        val original = session(
            depositSlots = mapOf(0 to Slot(sum = "100.00", term = 3.0)),
            loanSlots = mapOf(2 to Slot(sum = "50.00", term = 2.0)),
        )

        val closes = closeMonths(original, count = 4)

        // Вклад: 3 → 2 → 1 → 0 (выплата на третьем закрытии); кредит: 2 → 1 → 0
        // (погашение на втором); после закрытия сроки не пересоздаются.
        assertEquals(listOf(2.0, 1.0, 0.0, 0.0), closes.map { it.session.bank.depositMaturity[0] })
        assertEquals(listOf(1.0, 0.0, 0.0, 0.0), closes.map { it.session.bank.loanDue[2] })
        closes.forEach { result ->
            result.session.bank.depositMaturity.forEachIndexed { slot, term ->
                if (slot != 0) {
                    assertEquals(0.0, term, 0.0, "deposit slot $slot must not get a term")
                }
            }
            result.session.bank.loanDue.forEachIndexed { slot, term ->
                if (slot != 2) {
                    assertEquals(0.0, term, 0.0, "loan slot $slot must not get a due")
                }
            }
        }
        // События срока происходят один раз и не повторяются на следующем закрытии.
        assertEquals(BigDecimal("50.00"), closes[1].event.bankUpdate.loanRepayment)
        assertEquals(BigDecimal("100.00"), closes[2].event.bankUpdate.depositPayout)
        assertNull(closes[3].event.bankUpdate.depositPayout)
        assertNull(closes[3].event.bankUpdate.loanRepayment)
        assertEquals(BigDecimal("0.00"), closes[3].session.bank.deposits[0])
        assertEquals(BigDecimal("0.00"), closes[3].session.bank.loans[2])
    }
}
