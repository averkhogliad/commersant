package net.averkhoglyad.commersant.core.application.month

import net.averkhoglyad.commersant.core.domain.event.BankUpdate
import net.averkhoglyad.commersant.core.domain.event.MoneyDelta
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
}
