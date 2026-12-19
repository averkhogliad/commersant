package net.averkhoglyad.commersant.ui.shared.party

import java.math.BigDecimal
import net.averkhoglyad.commersant.core.domain.session.BankOperation
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Состояние банковской панели без Compose: выбор операции, разбор целой суммы,
 * выбор срока и построение интента (design `polish-estate-bank-panels` §2, §7;
 * дельты `add-bank-term` — срок в интенте и степпер 1..11, целые суммы).
 */
class BankPanelStateTest {

    @Test
    fun `default state has no operation no fields and no intent`() {
        val panel = BankPanelState()

        assertNull(panel.operation)
        assertEquals("", panel.amount)
        assertNull(panel.term)
        assertNull(panel.parsedAmount)
        assertNull(panel.parsedWholeAmount)
        assertFalse(panel.canConfirm)
        assertNull(panel.toIntent())
    }

    @Test
    fun `fields without a selected operation are parsed but not confirmable`() {
        val panel = BankPanelState(amount = "100", term = 3)

        assertEquals(BigDecimal("100.00"), panel.parsedAmount)
        assertFalse(panel.canConfirm)
        assertNull(panel.toIntent())
    }

    @Test
    fun `selected operation without a term cannot be confirmed`() {
        val panel = BankPanelState(operation = BankOperationKind.DEPOSIT, amount = "400")

        assertNull(panel.term)
        assertFalse(panel.canConfirm)
        assertNull(panel.toIntent())
    }

    @Test
    fun `selected operation without an amount cannot be confirmed`() {
        val panel = BankPanelState(operation = BankOperationKind.DEPOSIT, term = 3)

        assertEquals("", panel.amount)
        assertNull(panel.parsedAmount)
        assertFalse(panel.canConfirm)
        assertNull(panel.toIntent())
    }

    @Test
    fun `whole amounts build the operation intents with the selected term`() {
        val deposit = BankPanelState(
            operation = BankOperationKind.DEPOSIT,
            amount = "400",
            term = 4,
        )
        val loan = BankPanelState(
            operation = BankOperationKind.LOAN,
            amount = "400",
            term = 2,
        )

        assertTrue(deposit.canConfirm)
        assertEquals(
            BankOperation.OpenDeposit(BigDecimal("400.00"), term = 4),
            deposit.toIntent(),
        )
        assertTrue(loan.canConfirm)
        assertEquals(BankOperation.TakeLoan(BigDecimal("400.00"), term = 2), loan.toIntent())
    }

    @Test
    fun `fractional amounts parse but never confirm`() {
        // Форма дроби не меняет гейт: точка, запятая и субцент — все не целые.
        listOf("0.01", "400.50", "400,5", "400.501", "0.001").forEach { input ->
            val panel = BankPanelState(
                operation = BankOperationKind.DEPOSIT,
                amount = input,
                term = 3,
            )

            assertNull(panel.parsedWholeAmount, "input: $input", )
            assertFalse(panel.canConfirm, "input: $input")
            assertNull(panel.toIntent(), "input: $input")
        }
    }

    @Test
    fun `integer forms with a money scale are whole`() {
        listOf("400", "400.00", " 400 ", "0400").forEach { input ->
            val panel = BankPanelState(
                operation = BankOperationKind.DEPOSIT,
                amount = input,
                term = 3,
            )

            assertEquals(BigDecimal("400.00"), panel.parsedWholeAmount, "input: $input")
            assertTrue(panel.canConfirm, "input: $input")
        }
    }

    @Test
    fun `empty and non-numeric amounts are rejected despite a selected operation`() {
        listOf("", "   ", "abc").forEach { input ->
            val panel = BankPanelState(
                operation = BankOperationKind.DEPOSIT,
                amount = input,
                term = 3,
            )

            assertNull(panel.parsedAmount, "input: $input")
            assertFalse(panel.canConfirm, "input: $input")
            assertNull(panel.toIntent(), "input: $input")
        }
    }

    @Test
    fun `zero and negative amounts are not confirmable`() {
        val zero = depositPanel("0")
        assertEquals(BigDecimal("0.00"), zero.parsedAmount)
        assertFalse(zero.canConfirm)
        assertNull(zero.toIntent())

        val negative = depositPanel("-5")
        assertEquals(BigDecimal("-5.00"), negative.parsedAmount)
        assertFalse(negative.canConfirm)
        assertNull(negative.toIntent())
    }

    @Test
    fun `terms outside the one to eleven range are defensive only`() {
        listOf(BankOperation.MIN_TERM_MONTHS - 1, BankOperation.MAX_TERM_MONTHS + 1).forEach { term ->
            val panel = BankPanelState(
                operation = BankOperationKind.DEPOSIT,
                amount = "400",
                term = term,
            )

            assertFalse(panel.canConfirm, "term: $term")
            assertNull(panel.toIntent(), "term: $term")
        }
    }

    @Test
    fun `range boundaries are confirmable`() {
        listOf(BankOperation.MIN_TERM_MONTHS, BankOperation.MAX_TERM_MONTHS).forEach { bound ->
            val panel = depositPanel("400", term = bound)

            assertTrue(panel.canConfirm, "bound: $bound")
            assertEquals(
                BankOperation.OpenDeposit(BigDecimal("400.00"), term = bound),
                panel.toIntent(),
                "bound: $bound",
            )
        }
    }

    @Test
    fun `lower positive whole boundary is confirmable`() {
        val panel = depositPanel("1", term = 3)

        assertEquals(BigDecimal("1.00"), panel.parsedWholeAmount)
        assertTrue(panel.canConfirm)
        assertEquals(BankOperation.OpenDeposit(BigDecimal("1.00"), term = 3), panel.toIntent())
    }

    @Test
    fun `amount parsing accepts a point a comma and surrounding spaces without a locale`() {
        // Разбор остаётся локаль-независимым для не-UI источников; целостность
        // целой суммы проверяет гейт подтверждения.
        val panel = depositPanel(" 400,5 ")

        assertEquals(BigDecimal("400.50"), panel.parsedAmount)
        assertNull(panel.parsedWholeAmount)
        assertFalse(panel.canConfirm)
    }

    @Test
    fun `amount above the balance is confirmable because the UI does not check the balance`() {
        val panel = depositPanel("50001", term = 3)

        assertEquals(BigDecimal("50001.00"), panel.parsedWholeAmount)
        assertTrue(panel.canConfirm)
        assertEquals(BankOperation.OpenDeposit(BigDecimal("50001.00"), term = 3), panel.toIntent())
    }

    @Test
    fun `switching the operation builds the intent of the new operation`() {
        val deposit = depositPanel("400")
        val loan = deposit.copy(operation = BankOperationKind.LOAN)

        assertEquals(BankOperation.OpenDeposit(BigDecimal("400.00"), term = 3), deposit.toIntent())
        assertEquals(BankOperation.TakeLoan(BigDecimal("400.00"), term = 3), loan.toIntent())
    }

    private fun depositPanel(amount: String, term: Int? = 3): BankPanelState =
        BankPanelState(operation = BankOperationKind.DEPOSIT, amount = amount, term = term)
}
