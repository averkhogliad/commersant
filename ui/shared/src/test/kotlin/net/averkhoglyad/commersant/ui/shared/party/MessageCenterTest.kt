package net.averkhoglyad.commersant.ui.shared.party

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Единая очередь сообщений без Decompose, тикера и движка: порядок по прибытию,
 * подтверждение текущего сообщения и пустой вход (design `refactor-party-machinery` D3,
 * ADR 0007 §3.5, ADR 0009 §3.4).
 */
class MessageCenterTest {

    @Test
    fun `starts empty and closed`() {
        val center = MessageCenter()

        assertNull(center.message.value)
        assertFalse(center.isOpen)
    }

    @Test
    fun `empty input is a no-op`() {
        val center = MessageCenter()

        center.enqueue(emptyList())

        assertNull(center.message.value)
        assertFalse(center.isOpen, "an empty list must not open the queue")
    }

    @Test
    fun `enqueue shows the first message and keeps the arrival order`() {
        val center = MessageCenter()
        val first = message("первое")
        val second = message("второе")

        center.enqueue(listOf(first, second))

        assertEquals(first, center.message.value, "the first arrived message is shown")
        assertTrue(center.isOpen)

        center.confirmCurrentMessage()

        assertEquals(second, center.message.value, "the next message is shown in arrival order")
        assertTrue(center.isOpen)

        center.confirmCurrentMessage()

        assertNull(center.message.value)
        assertFalse(center.isOpen, "the last confirmation closes the queue")
    }

    @Test
    fun `a message arriving during an open one queues behind it`() {
        val center = MessageCenter()
        val first = message("первое")
        val second = message("второе")
        val third = message("третье")

        center.enqueue(listOf(first))
        center.enqueue(listOf(second, third))

        assertEquals(first, center.message.value, "the open message stays on top")

        center.confirmCurrentMessage()
        assertEquals(second, center.message.value)

        center.confirmCurrentMessage()
        assertEquals(third, center.message.value)
    }

    @Test
    fun `confirmation without an open message is a no-op`() {
        val center = MessageCenter()
        val only = message("единственное")

        center.confirmCurrentMessage()

        assertNull(center.message.value)
        assertFalse(center.isOpen)

        center.enqueue(listOf(only))
        center.confirmCurrentMessage()
        center.confirmCurrentMessage()

        assertNull(center.message.value)
        assertFalse(center.isOpen, "a repeated confirmation must not resurrect the queue")
    }

    private fun message(line: String): PartyMessage = PartyMessage(title = null, line = line)
}
