package net.averkhoglyad.commersant.ui.shared.startup

import java.math.BigDecimal
import net.averkhoglyad.commersant.core.domain.session.BankOperation
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Состояние банковской панели без Compose: выбор операции, разбор суммы, доступность
 * подтверждения и построение интента (design `polish-estate-bank-panels` §2, §7).
 */
class BankPanelStateTest {

    @Test
    fun `default state has no operation no amount and no intent`() {
        val panel = BankPanelState()

        assertNull(panel.operation)
        assertEquals("", panel.amount)
        assertNull(panel.parsedAmount)
        assertFalse(panel.canConfirm)
        assertNull(panel.toIntent())
    }

    @Test
    fun `amount without a selected operation is parsed but not confirmable`() {
        val panel = BankPanelState(amount = "100")

        assertEquals(BigDecimal("100.00"), panel.parsedAmount)
        assertFalse(panel.canConfirm)
        assertNull(panel.toIntent())
    }

    @Test
    fun `selected operation without an amount cannot be confirmed`() {
        val panel = BankPanelState(operation = BankOperationKind.DEPOSIT)

        assertEquals("", panel.amount)
        assertNull(panel.parsedAmount)
        assertFalse(panel.canConfirm)
        assertNull(panel.toIntent())
    }

    @Test
    fun `loan operation with a comma amount builds the loan intent`() {
        val panel = BankPanelState(
            operation = BankOperationKind.LOAN,
            amount = "400,5",
        )

        assertEquals(BigDecimal("400.50"), panel.parsedAmount)
        assertTrue(panel.canConfirm)
        assertEquals(BankOperation.TakeLoan(BigDecimal("400.50")), panel.toIntent())
    }

    @Test
    fun `deposit operation with a point amount builds the deposit intent`() {
        val panel = BankPanelState(
            operation = BankOperationKind.DEPOSIT,
            amount = "400.5",
        )

        assertEquals(BigDecimal("400.50"), panel.parsedAmount)
        assertTrue(panel.canConfirm)
        assertEquals(BankOperation.OpenDeposit(BigDecimal("400.50")), panel.toIntent())
    }

    @Test
    fun `empty whitespace and non-numeric amounts are rejected despite a selected operation`() {
        listOf("", "   ", "abc").forEach { input ->
            val panel = BankPanelState(
                operation = BankOperationKind.DEPOSIT,
                amount = input,
            )

            assertNull(panel.parsedAmount, "input: $input")
            assertFalse(panel.canConfirm, "input: $input")
            assertNull(panel.toIntent(), "input: $input")
        }
    }

    @Test
    fun `zero negative and sub-cent amounts are not confirmable`() {
        val zero = depositPanel("0")
        assertEquals(BigDecimal("0.00"), zero.parsedAmount)
        assertFalse(zero.canConfirm)
        assertNull(zero.toIntent())

        val negative = depositPanel("-5")
        assertEquals(BigDecimal("-5.00"), negative.parsedAmount)
        assertFalse(negative.canConfirm)
        assertNull(negative.toIntent())

        val subCent = depositPanel("0.001")
        assertEquals(BigDecimal("0.00"), subCent.parsedAmount)
        assertFalse(subCent.canConfirm)
        assertNull(subCent.toIntent())
    }

    @Test
    fun `lower positive boundary is confirmable`() {
        val panel = depositPanel("0.01")

        assertEquals(BigDecimal("0.01"), panel.parsedAmount)
        assertTrue(panel.canConfirm)
        assertEquals(BankOperation.OpenDeposit(BigDecimal("0.01")), panel.toIntent())
    }

    @Test
    fun `amount parsing accepts a point a comma and surrounding spaces without a locale`() {
        val accepted = listOf(
            " 400 " to "400.00",
            "400.5" to "400.50",
            "400,5" to "400.50",
        )

        accepted.forEach { (input, expected) ->
            val panel = depositPanel(input)

            assertEquals(BigDecimal(expected), panel.parsedAmount, "input: $input")
            assertTrue(panel.canConfirm, "input: $input")
            assertEquals(
                BankOperation.OpenDeposit(BigDecimal(expected)),
                panel.toIntent(),
                "input: $input",
            )
        }
    }

    @Test
    fun `amount above the balance is confirmable because the UI does not check the balance`() {
        val panel = depositPanel("500.01")

        assertEquals(BigDecimal("500.01"), panel.parsedAmount)
        assertTrue(panel.canConfirm)
        assertEquals(BankOperation.OpenDeposit(BigDecimal("500.01")), panel.toIntent())
    }

    @Test
    fun `switching the operation builds the intent of the new operation`() {
        val deposit = depositPanel("400.50")
        val loan = deposit.copy(operation = BankOperationKind.LOAN)

        assertEquals(BankOperation.OpenDeposit(BigDecimal("400.50")), deposit.toIntent())
        assertEquals(BankOperation.TakeLoan(BigDecimal("400.50")), loan.toIntent())
    }

    private fun depositPanel(amount: String): BankPanelState =
        BankPanelState(operation = BankOperationKind.DEPOSIT, amount = amount)
}
