package net.averkhoglyad.commersant.ui.shared.party

import net.averkhoglyad.commersant.core.domain.session.BankOperation
import net.averkhoglyad.commersant.core.domain.session.BankOperationRejectionReason
import net.averkhoglyad.commersant.ui.shared.content.BankMessages
import org.junit.jupiter.api.Test
import java.math.BigDecimal
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * Сообщения результата банковской операции: успех — хром адаптера с целой суммой,
 * отказ — канонические тексты контент-слоя общего UI-модуля для каждой причины движка.
 */
class BankOperationMessagesTest {

    @Test
    fun `opened deposit names the operation and the whole amount`() {
        val message = BankOperationMessages.accepted(BankOperation.OpenDeposit(BigDecimal("400.00")))

        assertNull(message.title)
        assertEquals("Вклад открыт: 400", message.line)
        assertNull(message.yearGreeting)
    }

    @Test
    fun `taken loan rounds the amount half up to whole grobels`() {
        val message = BankOperationMessages.accepted(BankOperation.TakeLoan(BigDecimal("1000.50")))

        assertNull(message.title)
        assertEquals("Заём получен: 1001", message.line)
        assertNull(message.yearGreeting)
    }

    @Test
    fun `zero amount is rendered as a whole zero`() {
        val message = BankOperationMessages.accepted(BankOperation.OpenDeposit(BigDecimal("0.00")))

        assertEquals("Вклад открыт: 0", message.line)
    }

    @Test
    fun `amounts below half a grobel are rounded down`() {
        assertEquals("999", PartyMoneyFormat.formatGrobels(BigDecimal("999.49")))
        assertEquals("Вклад открыт: 999", BankOperationMessages.accepted(BankOperation.OpenDeposit(BigDecimal("999.49"))).line)
    }

    @Test
    fun `amounts at half a grobel are rounded up`() {
        assertEquals("1001", PartyMoneyFormat.formatGrobels(BigDecimal("1000.50")))
        assertEquals("Заём получен: 1001", BankOperationMessages.accepted(BankOperation.TakeLoan(BigDecimal("1000.50"))).line)
    }

    @Test
    fun `amounts above half a grobel are rounded up`() {
        assertEquals("1001", PartyMoneyFormat.formatGrobels(BigDecimal("1000.51")))
        assertEquals("Вклад открыт: 1001", BankOperationMessages.accepted(BankOperation.OpenDeposit(BigDecimal("1000.51"))).line)
    }

    @Test
    fun `format keeps the canonical examples whole`() {
        assertEquals("400", PartyMoneyFormat.formatGrobels(BigDecimal("400.00")))
        assertEquals("1001", PartyMoneyFormat.formatGrobels(BigDecimal("1000.50")))
        assertEquals("999", PartyMoneyFormat.formatGrobels(BigDecimal("999.49")))
    }

    @Test
    fun `every rejection reason maps to the canonical bank refusal`() {
        BankOperationRejectionReason.entries.forEach { reason ->
            val message = BankOperationMessages.rejected(reason)

            assertEquals(BankMessages.SORRY, message.title, "title for $reason")
            assertEquals(BankMessages.TOO_MUCH, message.line, "line for $reason")
            assertNull(message.yearGreeting, "refusal for $reason carries no banner")
        }
    }

    @Test
    fun `rejected out of bounds term maps to the canonical refusal and success omits the term`() {
        assertEquals(
            BankMessages.TOO_MUCH,
            BankOperationMessages.rejected(BankOperationRejectionReason.TERM_OUT_OF_BOUNDS).line,
        )

        // Сообщение успеха называет операцию и сумму; срок в формулировку не входит.
        val message = BankOperationMessages.accepted(BankOperation.OpenDeposit(BigDecimal("400.00"), term = 7))

        assertEquals("Вклад открыт: 400", message.line)
    }
}
