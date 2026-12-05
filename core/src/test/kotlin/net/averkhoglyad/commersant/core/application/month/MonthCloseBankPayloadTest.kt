package net.averkhoglyad.commersant.core.application.month

import net.averkhoglyad.commersant.core.domain.event.BankUpdate
import net.averkhoglyad.commersant.core.domain.event.MoneyDelta
import net.averkhoglyad.commersant.core.domain.event.PayoutDirection
import net.averkhoglyad.commersant.core.domain.event.PayoutKind
import net.averkhoglyad.commersant.core.domain.event.TaxKind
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
 * `nextDouble` — `0.9`. Годится для обычного закрытия месяца: доли налогов не
 * разыгрываются (май), ставка блока 5 не превышает порог clamp-а, порог пересчёта
 * цен не пройден.
 */
private object FixedRandomSource : RandomSource {

    override fun nextInt(fromInclusive: Int, untilExclusive: Int): Int = fromInclusive

    override fun nextDouble(): Double = 0.9
}

/** Источник случайности с журналом обращений: проверка негативного скоупа T3. */
private class RecordingRandomSource : RandomSource {

    val intBounds = mutableListOf<IntRange>()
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

private val MAY_31 = LocalDate.of(1999, 5, 31)
private val JUNE_1 = LocalDate.of(1999, 6, 1)

/** Сессия с балансом `1000.00` и заданными слотами вкладов/кредитов. */
private fun session(
    depositSlots: Map<Int, Pair<String, Double>> = emptyMap(),
    loanSlots: Map<Int, Pair<String, Double>> = emptyMap(),
): GameSession {
    val base = TestGameSessions.assembled()
    val deposits = base.bank.deposits.toMutableList()
    val depositMaturity = base.bank.depositMaturity.toMutableList()
    depositSlots.forEach { (index, slot) ->
        deposits[index] = BigDecimal(slot.first)
        depositMaturity[index] = slot.second
    }
    val loans = base.bank.loans.toMutableList()
    val loanDue = base.bank.loanDue.toMutableList()
    loanSlots.forEach { (index, slot) ->
        loans[index] = BigDecimal(slot.first)
        loanDue[index] = slot.second
    }
    return base.copy(
        player = base.player.copy(balance = BigDecimal("1000.00")),
        bank = base.bank.copy(
            depositsTotal = deposits.fold(BigDecimal.ZERO) { total, sum -> total.add(sum) },
            loansTotal = loans.fold(BigDecimal.ZERO) { total, sum -> total.add(sum) },
            deposits = deposits,
            loans = loans,
            depositMaturity = depositMaturity,
            loanDue = loanDue,
        ),
    )
}

private fun close(session: GameSession, random: RandomSource = FixedRandomSource) = MonthClose.close(
    session = session,
    previousDate = MAY_31,
    nextDate = JUNE_1,
    random = random,
)

class MonthCloseBankPayloadTest {

    @Test
    fun `ordinary month close declares payout fields as null and keeps deposits and loans`() {
        val base = TestGameSessions.assembled()
        // Ненулевые слоты месяца 1 (индекс 0) и их ставки: начисление блока 4 идёт
        // по слотам, поэтому одних итогов фикстуре недостаточно.
        val session = base.copy(
            world = base.world.copy(creditInterest = 10, debtInterest = 20),
            player = base.player.copy(notability = 10.0),
            bank = base.bank.copy(
                depositsTotal = BigDecimal("1000.00"),
                loansTotal = BigDecimal("500.00"),
                deposits = base.bank.deposits.toMutableList().also { it[0] = BigDecimal("1000.00") },
                loans = base.bank.loans.toMutableList().also { it[0] = BigDecimal("500.00") },
                depositRates = base.bank.depositRates.toMutableList().also { it[0] = 10.0 },
                loanRates = base.bank.loanRates.toMutableList().also { it[0] = 20.0 },
            ),
        )

        val bankUpdate = MonthClose.close(
            session = session,
            previousDate = LocalDate.of(1999, 5, 31),
            nextDate = LocalDate.of(1999, 6, 1),
            random = FixedRandomSource,
        ).event.bankUpdate

        assertNull(bankUpdate.depositPayout)
        assertNull(bankUpdate.loanRepayment)
        // RE-формула блока 4: слот вклада 1000.00 + 1000.00 × 10 / 100 = 1100.00,
        // слот кредита 500.00 + 500.00 × 20 / 100 = 600.00; итоги — пересумма слотов.
        assertEquals(
            BankUpdate(
                deposits = MoneyDelta(BigDecimal("1000.00"), BigDecimal("1100.00")),
                loans = MoneyDelta(BigDecimal("500.00"), BigDecimal("600.00")),
            ),
            bankUpdate,
        )
    }

    // T3, критерий 1: выплата заполняет поле суммы выплаты, поле погашения без значения.

    @Test
    fun `deposit term event fills deposit payout and leaves loan repayment unset`() {
        val result = close(session(depositSlots = mapOf(0 to ("200.00" to 1.0))))

        val update = result.event.bankUpdate

        assertEquals(BigDecimal("200.00"), update.depositPayout)
        assertNull(update.loanRepayment)
        // Прежний состав payload: вклады до/после начисления (ставка слота нулевая),
        // кредиты без изменений, три начисления, ценовых обновлений нет.
        assertEquals(MoneyDelta(BigDecimal("200.00"), BigDecimal("200.00")), update.deposits)
        assertEquals(MoneyDelta(BigDecimal("0.00"), BigDecimal("0.00")), update.loans)
        assertEquals(listOf(TaxKind.INCOME, TaxKind.HOUSE, TaxKind.LAND), result.event.taxes.map { it.kind })
        assertEquals(0, result.event.priceUpdates.size)
        // 1000.00 − 0.03 начислений + 200.00 выплаты.
        assertEquals(BigDecimal("1199.97"), result.session.player.balance)
    }

    // T3, критерий 2: погашение заполняет поле суммы погашения, поле выплаты без значения.

    @Test
    fun `loan term event fills loan repayment and leaves deposit payout unset`() {
        val result = close(session(loanSlots = mapOf(2 to ("300.00" to 1.0))))

        val update = result.event.bankUpdate

        assertEquals(BigDecimal("300.00"), update.loanRepayment)
        assertNull(update.depositPayout)
        assertEquals(MoneyDelta(BigDecimal("300.00"), BigDecimal("300.00")), update.loans)
        assertEquals(MoneyDelta(BigDecimal("0.00"), BigDecimal("0.00")), update.deposits)
        // 1000.00 − 0.03 начислений − 300.00 погашения.
        assertEquals(BigDecimal("699.97"), result.session.player.balance)
    }

    // T3, критерий 4 (D3): несколько слотов одного вида в одном закрытии — сумма выплат.

    @Test
    fun `several deposit slots closing in one close carry the summed payout`() {
        val result = close(
            session(
                depositSlots = mapOf(
                    0 to ("100.00" to 1.0),
                    6 to ("100.00" to 1.0),
                ),
            ),
        )

        assertEquals(BigDecimal("200.00"), result.event.bankUpdate.depositPayout)
        assertNull(result.event.bankUpdate.loanRepayment)
        assertEquals(BigDecimal("0.00"), result.session.bank.depositsTotal)
        // 1000.00 − 0.03 начислений + 100.00 + 100.00 одной суммарной выплаты.
        assertEquals(BigDecimal("1199.97"), result.session.player.balance)
    }

    // T3: события срока обоих видов в одном закрытии заполняют каждое своё поле.

    @Test
    fun `deposit payout and loan repayment in one close fill their own fields`() {
        val result = close(
            session(
                depositSlots = mapOf(0 to ("200.00" to 1.0)),
                loanSlots = mapOf(1 to ("300.00" to 1.0)),
            ),
        )

        assertEquals(BigDecimal("200.00"), result.event.bankUpdate.depositPayout)
        assertEquals(BigDecimal("300.00"), result.event.bankUpdate.loanRepayment)
        // 1000.00 − 0.03 начислений + 200.00 выплаты − 300.00 погашения.
        assertEquals(BigDecimal("899.97"), result.session.player.balance)
    }

    // T3, negative scope: заполнение полей не меняет розыгрыши, начисления и цены.

    @Test
    fun `filling payout fields does not change draws taxes or price block`() {
        val withPayoutRandom = RecordingRandomSource()
        val withoutPayoutRandom = RecordingRandomSource()

        val withPayoutResult = close(
            session(depositSlots = mapOf(0 to ("200.00" to 1.0))),
            withPayoutRandom,
        )
        val withoutPayoutResult = close(session(), withoutPayoutRandom)

        assertEquals(withoutPayoutRandom.intBounds, withPayoutRandom.intBounds)
        assertEquals(withoutPayoutRandom.doubles, withPayoutRandom.doubles)
        assertEquals(withoutPayoutResult.event.taxes, withPayoutResult.event.taxes)
        assertEquals(withoutPayoutResult.event.priceUpdates, withPayoutResult.event.priceUpdates)
        assertEquals(withoutPayoutResult.session.world, withPayoutResult.session.world)
    }

    // change add-month-payout-report: банковские пункты и итог связаны с банковским
    // обновлением и начислениями
    @Test
    fun `deposit payout adds a positive receipt item after tax items`() {
        val result = close(session(depositSlots = mapOf(0 to ("200.00" to 1.0))))

        val report = result.event.payoutReport
        val taxesTotal = result.event.taxes.fold(BigDecimal.ZERO) { sum, charge -> sum.add(charge.amount) }

        assertEquals(
            listOf(PayoutKind.INCOME_TAX, PayoutKind.HOUSE_BILL, PayoutKind.LAND_BILL, PayoutKind.DEPOSIT_PAYOUT),
            report.items.map { item -> item.kind },
        )
        val payout = report.items.last()
        assertEquals(BigDecimal("200.00"), payout.amount)
        assertEquals(PayoutDirection.RECEIPT, payout.direction)
        assertEquals(result.event.bankUpdate.depositPayout, payout.amount)
        assertEquals(taxesTotal.negate().add(payout.amount), report.total)
        assertEquals(BigDecimal("199.97"), report.total)
    }

    @Test
    fun `loan repayment adds a negative write-off item after tax items`() {
        val result = close(session(loanSlots = mapOf(2 to ("300.00" to 1.0))))

        val report = result.event.payoutReport
        val taxesTotal = result.event.taxes.fold(BigDecimal.ZERO) { sum, charge -> sum.add(charge.amount) }

        assertEquals(
            listOf(PayoutKind.INCOME_TAX, PayoutKind.HOUSE_BILL, PayoutKind.LAND_BILL, PayoutKind.LOAN_REPAYMENT),
            report.items.map { item -> item.kind },
        )
        val repayment = report.items.last()
        assertEquals(BigDecimal("-300.00"), repayment.amount)
        assertEquals(PayoutDirection.WRITE_OFF, repayment.direction)
        assertEquals(result.event.bankUpdate.loanRepayment!!.negate(), repayment.amount)
        assertEquals(taxesTotal.negate().add(repayment.amount), report.total)
        assertEquals(BigDecimal("-300.03"), report.total)
    }

    @Test
    fun `both term events give five rows and the report total follows the sign rule`() {
        val result = close(
            session(
                depositSlots = mapOf(0 to ("200.00" to 1.0)),
                loanSlots = mapOf(1 to ("300.00" to 1.0)),
            ),
        )

        val report = result.event.payoutReport
        val update = result.event.bankUpdate

        assertEquals(
            listOf(
                PayoutKind.INCOME_TAX,
                PayoutKind.HOUSE_BILL,
                PayoutKind.LAND_BILL,
                PayoutKind.DEPOSIT_PAYOUT,
                PayoutKind.LOAN_REPAYMENT,
            ),
            report.items.map { item -> item.kind },
        )
        assertEquals(5, report.items.size)
        assertEquals(update.depositPayout, report.items[3].amount)
        assertEquals(PayoutDirection.RECEIPT, report.items[3].direction)
        assertEquals(update.loanRepayment!!.negate(), report.items[4].amount)
        assertEquals(PayoutDirection.WRITE_OFF, report.items[4].direction)
        assertEquals(
            report.items.fold(BigDecimal.ZERO) { sum, item -> sum.add(item.amount) },
            report.total,
        )
        // −(0.03 начислений) + 200.00 выплаты − 300.00 погашения.
        assertEquals(BigDecimal("-100.03"), report.total)
    }

    @Test
    fun `several deposit slots closing in one close give one summed payout item`() {
        val result = close(
            session(
                depositSlots = mapOf(
                    0 to ("100.00" to 1.0),
                    6 to ("100.00" to 1.0),
                ),
            ),
        )

        val report = result.event.payoutReport

        assertEquals(4, report.items.size)
        assertEquals(1, report.items.count { item -> item.kind == PayoutKind.DEPOSIT_PAYOUT })
        assertEquals(BigDecimal("200.00"), report.items.last().amount)
        assertEquals(result.event.bankUpdate.depositPayout, report.items.last().amount)
    }

    @Test
    fun `zero payout with reached term creates no bank item`() {
        val result = close(
            session(
                depositSlots = mapOf(0 to ("0.00" to 1.0)),
                loanSlots = mapOf(1 to ("0.00" to 1.0)),
            ),
        )

        val report = result.event.payoutReport

        assertEquals(
            listOf(PayoutKind.INCOME_TAX, PayoutKind.HOUSE_BILL, PayoutKind.LAND_BILL),
            report.items.map { item -> item.kind },
        )
        assertNull(result.event.bankUpdate.depositPayout)
        assertNull(result.event.bankUpdate.loanRepayment)
        assertEquals(BigDecimal("-0.03"), report.total)
    }

    @Test
    fun `report tax and bank items match charges and bank update fields`() {
        val result = close(
            session(
                depositSlots = mapOf(0 to ("200.00" to 1.0)),
                loanSlots = mapOf(1 to ("300.00" to 1.0)),
            ),
        )

        val report = result.event.payoutReport
        val update = result.event.bankUpdate
        val taxItems = report.items.filter { item ->
            item.kind == PayoutKind.INCOME_TAX || item.kind == PayoutKind.HOUSE_BILL || item.kind == PayoutKind.LAND_BILL
        }
        val taxesTotal = result.event.taxes.fold(BigDecimal.ZERO) { sum, charge -> sum.add(charge.amount) }
        val taxItemsTotal = taxItems.fold(BigDecimal.ZERO) { sum, item -> sum.add(item.amount) }
        val depositItem = report.items.single { item -> item.kind == PayoutKind.DEPOSIT_PAYOUT }
        val loanItem = report.items.single { item -> item.kind == PayoutKind.LOAN_REPAYMENT }

        assertEquals(taxesTotal.negate(), taxItemsTotal)
        assertEquals(update.depositPayout, depositItem.amount)
        assertEquals(update.loanRepayment!!.negate(), loanItem.amount)
        assertEquals(
            taxesTotal.negate().add(depositItem.amount).add(loanItem.amount),
            report.total,
        )
    }
}
