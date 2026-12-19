package net.averkhoglyad.commersant.ui.shared.party

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import net.averkhoglyad.commersant.core.application.time.GameEngine
import net.averkhoglyad.commersant.core.domain.session.BankOperation
import net.averkhoglyad.commersant.core.domain.session.BankOperationRejectionReason
import net.averkhoglyad.commersant.ui.shared.content.BankMessages
import org.junit.jupiter.api.Test
import java.math.BigDecimal
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame

/**
 * Банковская панель без Decompose и тикера: состояние шага, подтверждение поверх движка
 * и сообщение результата в общую очередь (design `refactor-party-machinery` D3,
 * ADR 0009 §3.1–§3.2, ADR 0010 §3.3). Интервал удержания компоненту неизвестен —
 * паузу синхронизирует координация партии.
 */
class BankPanelComponentTest {

    @Test
    fun `starts closed and intents before opening are no-ops`() {
        withComponent { component, engine, messages ->
            val before = engine.state.value

            component.selectBankOperation(BankOperationKind.LOAN)
            component.updateBankAmount("100")
            component.cancelBankStep()
            component.confirmBankOperation()

            assertNull(component.bankPanel.value, "intents before opening must not create the panel")
            assertSame(before, engine.state.value)
            assertEquals(emptyList(), messages)
        }
    }

    @Test
    fun `opening and closing the panel keep the default state`() {
        withComponent { component, _, _ ->
            component.openBankPanel()

            val panel = assertNotNull(component.bankPanel.value)
            assertNull(panel.operation)
            assertEquals("", panel.amount)
            assertNull(panel.term)
            assertFalse(panel.canConfirm)

            component.openBankPanel()

            assertEquals(panel, component.bankPanel.value, "the second open is a no-op")

            component.closeBankPanel()

            assertNull(component.bankPanel.value)

            component.closeBankPanel()

            assertNull(component.bankPanel.value, "the second close is a no-op")
        }
    }

    @Test
    fun `selection opens and replaces the step and clears the fields`() {
        withComponent { component, _, _ ->
            component.openBankPanel()
            component.updateBankAmount("100")
            component.updateBankTerm(3)

            component.selectBankOperation(BankOperationKind.DEPOSIT)

            val deposit = assertNotNull(component.bankPanel.value)
            assertEquals(BankOperationKind.DEPOSIT, deposit.operation)
            assertEquals("", deposit.amount)
            assertNull(deposit.term)

            component.updateBankAmount("400")
            component.updateBankTerm(4)
            component.selectBankOperation(BankOperationKind.LOAN)

            val loan = assertNotNull(component.bankPanel.value)
            assertEquals(BankOperationKind.LOAN, loan.operation)
            assertEquals("", loan.amount, "replacing the step clears the amount")
            assertNull(loan.term, "replacing the step clears the term")
        }
    }

    @Test
    fun `cancel closes the step clears the fields and keeps the panel open`() {
        withComponent { component, _, _ ->
            component.openBankPanel()
            component.cancelBankStep()

            assertEquals(
                BankPanelState(),
                component.bankPanel.value,
                "cancelling an unopened step is a no-op",
            )

            component.selectBankOperation(BankOperationKind.LOAN)
            component.updateBankAmount("300")
            component.updateBankTerm(2)
            component.cancelBankStep()

            val panel = assertNotNull(component.bankPanel.value)
            assertNull(panel.operation)
            assertEquals("", panel.amount)
            assertNull(panel.term)
        }
    }

    @Test
    fun `term steps follow the stepper semantics without a chosen term`() {
        withComponent { component, _, _ ->
            component.openBankPanel()
            component.selectBankOperation(BankOperationKind.DEPOSIT)

            // Без выбранного срока «−» не действует, «+» выбирает минимальный.
            component.stepBankTerm(-1)
            assertNull(component.bankPanel.value?.term)

            component.stepBankTerm(+1)
            assertEquals(BankOperation.MIN_TERM_MONTHS, component.bankPanel.value?.term)

            // Границы зажимаются: подъём выше максимума и спуск ниже минимума невозможны.
            repeat(BankOperation.MAX_TERM_MONTHS) { component.stepBankTerm(+1) }
            assertEquals(BankOperation.MAX_TERM_MONTHS, component.bankPanel.value?.term)
            component.stepBankTerm(-1)
            assertEquals(BankOperation.MAX_TERM_MONTHS - 1, component.bankPanel.value?.term)

            // Абсолютный выбор зажимается в диапазон — контрол не производит вне 1..11.
            component.updateBankTerm(12)
            assertEquals(BankOperation.MAX_TERM_MONTHS, component.bankPanel.value?.term)
            component.updateBankTerm(0)
            assertEquals(BankOperation.MIN_TERM_MONTHS, component.bankPanel.value?.term)
            component.updateBankTerm(BankOperation.MIN_TERM_MONTHS + 1)
            assertEquals(BankOperation.MIN_TERM_MONTHS + 1, component.bankPanel.value?.term)
        }
    }

    @Test
    fun `a fractional amount never calls the engine`() {
        withComponent { component, engine, messages ->
            component.openBankPanel()
            component.selectBankOperation(BankOperationKind.DEPOSIT)
            component.updateBankAmount("400,50")
            component.updateBankTerm(3)
            val before = engine.state.value

            component.confirmBankOperation()

            assertSame(before, engine.state.value, "a fractional amount must not change the snapshot")
            assertEquals(emptyList(), messages, "a fractional amount must not enqueue a message")
        }
    }

    @Test
    fun `confirmation without an intent never calls the engine`() {
        withComponent { component, engine, messages ->
            component.openBankPanel()
            component.updateBankAmount("100")
            val before = engine.state.value
            val panelBefore = component.bankPanel.value

            component.confirmBankOperation()

            assertSame(before, engine.state.value, "an invalid step must not change the snapshot")
            assertEquals(emptyList(), messages, "an invalid step must not enqueue a message")
            assertEquals(panelBefore, component.bankPanel.value, "the panel state stays untouched")
        }
    }

    @Test
    fun `accepted deposit updates the snapshot and enqueues the accepted message`() {
        withComponent { component, engine, messages ->
            component.openBankPanel()
            component.selectBankOperation(BankOperationKind.DEPOSIT)
            component.updateBankAmount("100.00")
            component.updateBankTerm(3)

            component.confirmBankOperation()

            val after = engine.state.value
            assertEquals(BigDecimal("49900.00"), after.player.balance)
            assertEquals(BigDecimal("100.00"), after.bank.depositsTotal)
            assertEquals(
                listOf(BankOperationMessages.accepted(BankOperation.OpenDeposit(BigDecimal("100.00")))),
                messages,
            )
            assertEquals("Вклад открыт: 100", messages.single().line)
            assertNull(messages.single().title)

            val panel = assertNotNull(component.bankPanel.value)
            assertNull(panel.operation, "the step closes after confirmation")
            assertEquals("", panel.amount)
            assertNull(panel.term)
        }
    }

    @Test
    fun `accepted loan credits the balance and enqueues the accepted message`() {
        withComponent { component, engine, messages ->
            component.openBankPanel()
            component.selectBankOperation(BankOperationKind.LOAN)
            component.updateBankAmount("200.00")
            component.updateBankTerm(5)

            component.confirmBankOperation()

            val after = engine.state.value
            assertEquals(BigDecimal("50200.00"), after.player.balance)
            assertEquals(BigDecimal("200.00"), after.bank.loansTotal)
            assertEquals(
                listOf(BankOperationMessages.accepted(BankOperation.TakeLoan(BigDecimal("200.00"), term = 5))),
                messages,
            )
            assertEquals("Заём получен: 200", messages.single().line)
            assertNull(messages.single().title)
        }
    }

    @Test
    fun `a rejected operation keeps the snapshot and enqueues the canonical refusal`() {
        withComponent { component, engine, messages ->
            val before = engine.state.value
            component.openBankPanel()
            component.selectBankOperation(BankOperationKind.DEPOSIT)
            component.updateBankAmount(before.player.balance.add(BigDecimal("1")).toPlainString())
            component.updateBankTerm(3)

            component.confirmBankOperation()

            assertSame(before, engine.state.value, "a rejection must not change the snapshot")
            assertEquals(
                listOf(BankOperationMessages.rejected(BankOperationRejectionReason.INSUFFICIENT_FUNDS)),
                messages,
            )
            assertEquals(BankMessages.SORRY, messages.single().title)
            assertEquals(BankMessages.TOO_MUCH, messages.single().line)

            val panel = assertNotNull(component.bankPanel.value)
            assertNull(panel.operation, "the step closes after a rejection")
            assertEquals("", panel.amount)
            assertNull(panel.term)
        }
    }

    /**
     * Кейс владеет движком на фикстуре `PartyTestHarness` и записывает сообщения,
     * переданные компонентом в общую очередь.
     */
    private fun withComponent(
        block: (BankPanelComponent, GameEngine, MutableList<PartyMessage>) -> Unit,
    ) {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val engine = createEstateEngine(scope)
            val messages = mutableListOf<PartyMessage>()
            val component = BankPanelComponent(engine) { enqueued -> messages += enqueued }
            block(component, engine, messages)
        } finally {
            scope.cancel()
        }
    }
}
