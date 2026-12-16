package net.averkhoglyad.commersant.ui.shared.party

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import net.averkhoglyad.commersant.core.application.startup.StartGameConfig
import net.averkhoglyad.commersant.core.application.startup.startNewGame
import net.averkhoglyad.commersant.core.domain.session.GameSession
import net.averkhoglyad.commersant.core.ports.random.SeededRandomSource
import net.averkhoglyad.commersant.ui.shared.content.PlayerNameDefaults
import org.junit.jupiter.api.Test
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame

/**
 * Окно биржи без Decompose и тикера: состояние окна и no-op правила входа/выхода
 * (`game/exchange-ui` R1; design `add-exchange-ui` §«Компонент окна»). Проекция
 * истории и текущей цены проверяется в [ExchangeHistoryDisplayTest]. Интервал
 * удержания и эксклюзивность компоненту неизвестны — их синхронизирует координация
 * партии ([PartyComponent]).
 */
class ExchangePanelComponentTest {

    @Test
    fun `starts closed and closing before opening is a no-op`() {
        ExchangeFixture().use { fixture ->
            val component = fixture.component

            assertNull(component.exchangePanel.value)

            component.closeExchangePanel()

            assertNull(component.exchangePanel.value)
        }
    }

    @Test
    fun `opening and closing the window keep the default state`() {
        ExchangeFixture().use { fixture ->
            val component = fixture.component

            component.openExchangePanel()

            val panel = assertNotNull(component.exchangePanel.value)

            component.openExchangePanel()

            assertSame(panel, component.exchangePanel.value, "the second open is a no-op")

            component.closeExchangePanel()

            assertNull(component.exchangePanel.value)

            component.closeExchangePanel()

            assertNull(component.exchangePanel.value, "the second close is a no-op")
        }
    }

    @Test
    fun `the window opens again after closing`() {
        ExchangeFixture().use { fixture ->
            val component = fixture.component

            component.openExchangePanel()
            component.closeExchangePanel()
            component.openExchangePanel()

            assertNotNull(component.exchangePanel.value)
        }
    }

    /**
     * Кейс владеет scope и потоком снимка; подписка компонента на публикации
     * живёт в scope и снимается в [close].
     */
    private class ExchangeFixture(
        session: GameSession = startNewGame(
            PlayerNameDefaults.DEFAULT,
            StartGameConfig(),
            SeededRandomSource(seed = 42),
        ),
    ) : AutoCloseable {

        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)

        private val snapshot = MutableStateFlow(session)

        val component = ExchangePanelComponent(
            snapshot = snapshot,
            scope = scope,
            trade = { error("window state tests must not trade") },
            enqueue = {},
        )

        override fun close() {
            scope.cancel()
        }
    }
}
