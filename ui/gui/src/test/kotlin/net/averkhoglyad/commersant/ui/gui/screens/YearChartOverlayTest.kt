@file:OptIn(ExperimentalTestApi::class)

package net.averkhoglyad.commersant.ui.gui.screens

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import java.math.BigDecimal
import net.averkhoglyad.commersant.ui.gui.theme.CommersantTheme
import net.averkhoglyad.commersant.ui.gui.theme.CommersantThemeKind
import net.averkhoglyad.commersant.ui.gui.widgets.YEAR_CHART_CANVAS_TAG
import net.averkhoglyad.commersant.ui.gui.widgets.YEAR_CHART_X_AXIS_TAG
import net.averkhoglyad.commersant.ui.gui.widgets.YEAR_CHART_Y_MAX_TAG
import net.averkhoglyad.commersant.ui.gui.widgets.YEAR_CHART_Y_MIN_TAG
import net.averkhoglyad.commersant.ui.gui.widgets.yearChartMonthLabelTag
import net.averkhoglyad.commersant.ui.shared.content.ExchangeMessages
import net.averkhoglyad.commersant.ui.shared.content.MonthMessages
import net.averkhoglyad.commersant.ui.shared.content.YearGreeting
import net.averkhoglyad.commersant.ui.shared.party.PartyMessage
import net.averkhoglyad.commersant.ui.shared.party.YearChartMessage
import net.averkhoglyad.commersant.ui.shared.party.YearGreetingBanner
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Сцена годового графика в GUI (`game/gui-layout`, ADDED «Окно годового графика на
 * основном экране»; design `add-year-price-charts` §«Вёрстка GUI: большое окно с Compose
 * Canvas-графиком»).
 *
 * Проверяются: большое модальное окно поверх основного экрана (панель остаётся позади),
 * заголовок сцены из контент-слоя, линейный Canvas-график с осью X — индексами месяцев
 * 1..k и авто-масштабом оси Y по точкам состояния, кнопка подтверждения, подтверждение
 * кнопкой/Enter/кликом с открытием следующей сцены очереди и полным закрытием окна,
 * отсутствие форм отчёта и обычного сообщения, оформление обеими темами Modern
 * Dark/Light. Строки-заголовки и точки — готовые данные состояния, вёрстка их не
 * пересчитывает.
 */
class YearChartOverlayTest {

    private val oilPoints: List<BigDecimal> = (101..112).map { BigDecimal("$it.00") }
    private val landPoints: List<BigDecimal> = (201..212).map { BigDecimal("$it.00") }

    private val oilChart: PartyMessage =
        chartMessage(label = ExchangeMessages.ROW_OIL, points = oilPoints)
    private val landChart: PartyMessage =
        chartMessage(label = ExchangeMessages.ROW_LAND, points = landPoints)
    private val greeting: PartyMessage = PartyMessage(
        title = null,
        line = "",
        yearGreeting = YearGreetingBanner(
            prefix = YearGreeting.BANNER_PREFIX,
            suffix = YearGreeting.BANNER_SUFFIX,
        ),
    )

    private fun chartMessage(label: String, points: List<BigDecimal>): PartyMessage =
        PartyMessage(
            title = null,
            line = "",
            yearChart = YearChartMessage(label = label, points = points),
        )

    @Test
    fun `year chart renders a big modal window with title plot and accept button above the board`() =
        runDesktopComposeUiTest {
            setContent {
                PartyScreen(
                    session = TestSessions.startOfDay,
                    paused = true,
                    onTogglePause = {},
                    message = oilChart,
                    onConfirmMessage = {},
                )
            }

            onNodeWithTag(YEAR_CHART_OVERLAY_TAG).assertExists()
            onNodeWithTag(YEAR_CHART_WINDOW_TAG, useUnmergedTree = true).assertExists()
            onNodeWithTag(YEAR_CHART_TITLE_TAG, useUnmergedTree = true).assertTextEquals(ExchangeMessages.ROW_OIL)
            onNodeWithTag(YEAR_CHART_CANVAS_TAG, useUnmergedTree = true).assertExists()
            onNodeWithTag(YEAR_CHART_ACCEPT_BUTTON_TAG, useUnmergedTree = true).assertExists()
            onNodeWithTag(YEAR_CHART_ACCEPT_BUTTON_TAG, useUnmergedTree = true).assertIsEnabled()
            // Доска остаётся позади окна — оверлей не заменяет основной экран.
            onAllNodesWithText("У Вас на счету:").assertCountEquals(1)
        }

    @Test
    fun `year chart window covers almost the whole screen`() = runDesktopComposeUiTest {
        setContent {
            PartyScreen(
                session = TestSessions.startOfDay,
                paused = true,
                onTogglePause = {},
                message = oilChart,
                onConfirmMessage = {},
            )
        }

        val root = onRoot().getBoundsInRoot()
        val window = onNodeWithTag(YEAR_CHART_WINDOW_TAG, useUnmergedTree = true).getBoundsInRoot()
        val rootWidth = (root.right - root.left).value
        val rootHeight = (root.bottom - root.top).value
        val windowWidth = (window.right - window.left).value
        val windowHeight = (window.bottom - window.top).value

        assertTrue(
            windowWidth >= rootWidth * 0.8f,
            "chart window must cover almost the full screen width, got $windowWidth of $rootWidth",
        )
        assertTrue(
            windowHeight >= rootHeight * 0.8f,
            "chart window must cover almost the full screen height, got $windowHeight of $rootHeight",
        )
        assertTrue(window.left >= root.left && window.right <= root.right, "window must stay inside the root")
        assertTrue(window.top >= root.top && window.bottom <= root.bottom, "window must stay inside the root")
    }

    @Test
    fun `year chart draws month indices and auto-scaled value bounds from scene points`() =
        runDesktopComposeUiTest {
            setContent {
                PartyScreen(
                    session = TestSessions.startOfDay,
                    paused = true,
                    onTogglePause = {},
                    message = oilChart,
                    onConfirmMessage = {},
                )
            }

            onNodeWithTag(YEAR_CHART_X_AXIS_TAG, useUnmergedTree = true).assertExists()
            for (index in 1..12) {
                onNodeWithTag(yearChartMonthLabelTag(index), useUnmergedTree = true)
                    .assertTextEquals(ExchangeMessages.monthLabel(index))
            }
            // Авто-масштаб оси Y: верх и низ — готовые значения точек состояния.
            onNodeWithTag(YEAR_CHART_Y_MAX_TAG, useUnmergedTree = true).assertTextEquals("112")
            onNodeWithTag(YEAR_CHART_Y_MIN_TAG, useUnmergedTree = true).assertTextEquals("101")
        }

    @Test
    fun `year chart reflects updated state points without computing values in layout`() =
        runDesktopComposeUiTest {
            val message = mutableStateOf(
                chartMessage(
                    label = ExchangeMessages.ROW_LAND,
                    points = listOf(BigDecimal("41.00"), BigDecimal("44.00"), BigDecimal("39.00")),
                ),
            )
            setContent {
                PartyScreen(
                    session = TestSessions.startOfDay,
                    paused = true,
                    onTogglePause = {},
                    message = message.value,
                    onConfirmMessage = {},
                )
            }

            onNodeWithTag(YEAR_CHART_Y_MAX_TAG, useUnmergedTree = true).assertTextEquals("44")
            onNodeWithTag(YEAR_CHART_Y_MIN_TAG, useUnmergedTree = true).assertTextEquals("39")
            for (index in 1..3) {
                onNodeWithTag(yearChartMonthLabelTag(index), useUnmergedTree = true).assertExists()
            }
            onAllNodesWithTag(yearChartMonthLabelTag(4), useUnmergedTree = true).assertCountEquals(0)

            runOnIdle {
                message.value = chartMessage(
                    label = ExchangeMessages.ROW_LAND,
                    points = listOf(BigDecimal("50.00"), BigDecimal("75.00")),
                )
            }

            onNodeWithTag(YEAR_CHART_Y_MAX_TAG, useUnmergedTree = true).assertTextEquals("75")
            onNodeWithTag(YEAR_CHART_Y_MIN_TAG, useUnmergedTree = true).assertTextEquals("50")
            onAllNodesWithTag(yearChartMonthLabelTag(3), useUnmergedTree = true).assertCountEquals(0)
        }

    @Test
    fun `year chart handles a constant series without division by zero`() =
        runDesktopComposeUiTest {
            setContent {
                PartyScreen(
                    session = TestSessions.startOfDay,
                    paused = true,
                    onTogglePause = {},
                    message = chartMessage(
                        label = ExchangeMessages.ROW_OIL,
                        points = listOf(BigDecimal("30.00"), BigDecimal("30.00")),
                    ),
                    onConfirmMessage = {},
                )
            }

            onNodeWithTag(YEAR_CHART_CANVAS_TAG, useUnmergedTree = true).assertExists()
            onNodeWithTag(YEAR_CHART_Y_MAX_TAG, useUnmergedTree = true).assertTextEquals("30")
            onAllNodesWithTag(YEAR_CHART_Y_MIN_TAG, useUnmergedTree = true).assertCountEquals(0)
        }

    @Test
    fun `enter confirms year charts in turn and closes the window when the next scene opens`() =
        runDesktopComposeUiTest {
            val message = mutableStateOf<PartyMessage?>(oilChart)
            var confirmations = 0
            setContent {
                PartyScreen(
                    session = TestSessions.startOfDay,
                    paused = true,
                    onTogglePause = {},
                    message = message.value,
                    onConfirmMessage = {
                        confirmations += 1
                        message.value = when (message.value) {
                            oilChart -> landChart
                            landChart -> greeting
                            else -> null
                        }
                    },
                )
            }

            onRoot().performKeyInput { pressKey(Key.Enter) }

            assertEquals(1, confirmations)
            onNodeWithTag(YEAR_CHART_WINDOW_TAG, useUnmergedTree = true).assertExists()
            onNodeWithTag(YEAR_CHART_TITLE_TAG, useUnmergedTree = true).assertTextEquals(ExchangeMessages.ROW_LAND)
            onNodeWithTag(YEAR_CHART_CANVAS_TAG, useUnmergedTree = true).assertExists()
            onNodeWithTag(YEAR_CHART_Y_MAX_TAG, useUnmergedTree = true).assertTextEquals("212")

            // Следующая сцена — поздравление: окно графика закрывается целиком.
            onRoot().performKeyInput { pressKey(Key.Enter) }

            assertEquals(2, confirmations)
            onAllNodesWithTag(YEAR_CHART_OVERLAY_TAG).assertCountEquals(0)
            onAllNodesWithTag(YEAR_CHART_WINDOW_TAG).assertCountEquals(0)
            onAllNodesWithTag(YEAR_CHART_CANVAS_TAG).assertCountEquals(0)
            onAllNodesWithTag(YEAR_CHART_TITLE_TAG).assertCountEquals(0)
            onNodeWithTag(PARTY_MESSAGE_OVERLAY_TAG).assertExists()
            onNodeWithTag(YEAR_GREETING_BANNER_TAG, useUnmergedTree = true).assertExists()

            // Последнее подтверждение скрывает оверлей и возвращает доску.
            onRoot().performKeyInput { pressKey(Key.Enter) }

            assertEquals(3, confirmations)
            onAllNodesWithTag(PARTY_MESSAGE_OVERLAY_TAG).assertCountEquals(0)
            onAllNodesWithTag(YEAR_GREETING_BANNER_TAG, useUnmergedTree = true).assertCountEquals(0)
            onAllNodesWithText("У Вас на счету:").assertCountEquals(1)
        }

    @Test
    fun `numpad enter confirms year chart exactly once`() = runDesktopComposeUiTest {
        var confirmations = 0
        setContent {
            PartyScreen(
                session = TestSessions.startOfDay,
                paused = true,
                onTogglePause = {},
                message = oilChart,
                onConfirmMessage = { confirmations += 1 },
            )
        }

        onRoot().performKeyInput { pressKey(Key.NumPadEnter) }

        assertEquals(1, confirmations)
    }

    @Test
    fun `accept button confirms the year chart once and opens the next scene`() =
        runDesktopComposeUiTest {
            val message = mutableStateOf<PartyMessage?>(oilChart)
            var confirmations = 0
            setContent {
                PartyScreen(
                    session = TestSessions.startOfDay,
                    paused = true,
                    onTogglePause = {},
                    message = message.value,
                    onConfirmMessage = {
                        confirmations += 1
                        message.value = if (message.value == oilChart) landChart else null
                    },
                )
            }

            onNodeWithTag(YEAR_CHART_ACCEPT_BUTTON_TAG, useUnmergedTree = true).performClick()

            assertEquals(1, confirmations)
            onNodeWithTag(YEAR_CHART_WINDOW_TAG, useUnmergedTree = true).assertExists()
            onNodeWithTag(YEAR_CHART_TITLE_TAG, useUnmergedTree = true).assertTextEquals(ExchangeMessages.ROW_LAND)
        }

    @Test
    fun `click on the year chart window area confirms once and opens the next scene`() =
        runDesktopComposeUiTest {
            val message = mutableStateOf<PartyMessage?>(oilChart)
            var confirmations = 0
            setContent {
                PartyScreen(
                    session = TestSessions.startOfDay,
                    paused = true,
                    onTogglePause = {},
                    message = message.value,
                    onConfirmMessage = {
                        confirmations += 1
                        message.value = if (message.value == oilChart) landChart else null
                    },
                )
            }

            onNodeWithTag(YEAR_CHART_WINDOW_TAG, useUnmergedTree = true).performTouchInput { click() }

            assertEquals(1, confirmations)
            onNodeWithTag(YEAR_CHART_TITLE_TAG, useUnmergedTree = true).assertTextEquals(ExchangeMessages.ROW_LAND)
        }

    @Test
    fun `click on the year chart overlay outside the window confirms once`() =
        runDesktopComposeUiTest {
            var confirmations = 0
            setContent {
                PartyScreen(
                    session = TestSessions.startOfDay,
                    paused = true,
                    onTogglePause = {},
                    message = oilChart,
                    onConfirmMessage = { confirmations += 1 },
                )
            }

            onNodeWithTag(YEAR_CHART_OVERLAY_TAG).performTouchInput { click(Offset(2f, 2f)) }

            assertEquals(1, confirmations)
            onNodeWithTag(YEAR_CHART_WINDOW_TAG, useUnmergedTree = true).assertExists()
        }

    @Test
    fun `year chart uses neither report form nor plain message form`() =
        runDesktopComposeUiTest {
            setContent {
                PartyScreen(
                    session = TestSessions.startOfDay,
                    paused = true,
                    onTogglePause = {},
                    message = oilChart,
                    onConfirmMessage = {},
                )
            }

            onNodeWithTag(YEAR_CHART_WINDOW_TAG, useUnmergedTree = true).assertExists()
            onAllNodesWithTag(PAYOUT_REPORT_FORM_TAG).assertCountEquals(0)
            onAllNodesWithTag(PARTY_MESSAGE_OVERLAY_TAG).assertCountEquals(0)
            onAllNodesWithTag(PARTY_MESSAGE_ACCEPT_BUTTON_TAG).assertCountEquals(0)
            onAllNodesWithTag(YEAR_GREETING_BANNER_TAG, useUnmergedTree = true).assertCountEquals(0)
            onAllNodesWithText("Событие").assertCountEquals(0)
            onAllNodesWithText(MonthMessages.REPORT_TITLE).assertCountEquals(0)
        }

    @Test
    fun `space toggles pause and does not confirm the year chart`() = runDesktopComposeUiTest {
        var confirmations = 0
        var pauses = 0
        setContent {
            PartyScreen(
                session = TestSessions.startOfDay,
                paused = true,
                onTogglePause = { pauses += 1 },
                message = oilChart,
                onConfirmMessage = { confirmations += 1 },
            )
        }

        onRoot().performKeyInput { pressKey(Key.Spacebar) }

        assertEquals(1, pauses)
        assertEquals(0, confirmations)
        onNodeWithTag(YEAR_CHART_WINDOW_TAG, useUnmergedTree = true).assertExists()
    }

    @Test
    fun `year chart window is rendered in both modern themes with the same layout`() =
        runDesktopComposeUiTest {
            val theme = mutableStateOf(CommersantThemeKind.MODERN_DARK)
            setContent {
                CommersantTheme(kind = theme.value) {
                    PartyScreen(
                        session = TestSessions.startOfDay,
                        paused = true,
                        onTogglePause = {},
                        themeKind = theme.value,
                        message = oilChart,
                        onConfirmMessage = {},
                    )
                }
            }

            onNodeWithTag(YEAR_CHART_WINDOW_TAG, useUnmergedTree = true).assertExists()
            onNodeWithTag(YEAR_CHART_TITLE_TAG, useUnmergedTree = true).assertTextEquals(ExchangeMessages.ROW_OIL)
            onNodeWithTag(YEAR_CHART_CANVAS_TAG, useUnmergedTree = true).assertExists()
            val darkBounds = onNodeWithTag(YEAR_CHART_WINDOW_TAG, useUnmergedTree = true).getBoundsInRoot()

            runOnIdle { theme.value = CommersantThemeKind.MODERN_LIGHT }

            onNodeWithTag(YEAR_CHART_WINDOW_TAG, useUnmergedTree = true).assertExists()
            onNodeWithTag(YEAR_CHART_TITLE_TAG, useUnmergedTree = true).assertTextEquals(ExchangeMessages.ROW_OIL)
            onNodeWithTag(YEAR_CHART_CANVAS_TAG, useUnmergedTree = true).assertExists()
            onNodeWithTag(YEAR_CHART_ACCEPT_BUTTON_TAG, useUnmergedTree = true).assertExists()
            val lightBounds = onNodeWithTag(YEAR_CHART_WINDOW_TAG, useUnmergedTree = true).getBoundsInRoot()

            assertEquals(darkBounds.left.value, lightBounds.left.value, 0.5f)
            assertEquals(darkBounds.top.value, lightBounds.top.value, 0.5f)
            assertEquals(darkBounds.right.value, lightBounds.right.value, 0.5f)
            assertEquals(darkBounds.bottom.value, lightBounds.bottom.value, 0.5f)
            onAllNodesWithTag(PAYOUT_REPORT_FORM_TAG).assertCountEquals(0)
        }
}
