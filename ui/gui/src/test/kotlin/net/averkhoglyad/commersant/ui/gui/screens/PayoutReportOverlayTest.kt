@file:OptIn(ExperimentalTestApi::class)

package net.averkhoglyad.commersant.ui.gui.screens

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onChildren
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import java.math.BigDecimal
import net.averkhoglyad.commersant.core.domain.content.MonthMessages
import net.averkhoglyad.commersant.core.domain.content.YearGreeting
import net.averkhoglyad.commersant.core.domain.event.PayoutDirection
import net.averkhoglyad.commersant.core.domain.event.PayoutItem
import net.averkhoglyad.commersant.core.domain.event.PayoutKind
import net.averkhoglyad.commersant.core.domain.event.PayoutReport
import net.averkhoglyad.commersant.ui.shared.startup.PartyMessage
import net.averkhoglyad.commersant.ui.shared.startup.PayoutReportLine
import net.averkhoglyad.commersant.ui.shared.startup.PayoutReportMessage
import net.averkhoglyad.commersant.ui.shared.startup.PayoutReportMessages
import net.averkhoglyad.commersant.ui.shared.startup.YearGreetingBanner
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Форма отчёта о расходах в общем оверлее сообщений: заголовок, двухколоночные строки
 * «статья — сумма» и отдельная строка «Итого» с тем же выравниванием; подписи прижаты
 * влево, суммы — вправо, правые края сумм строк и итога совпадают — проверка позиций
 * узлов, не размеров шрифта; суммы положительны; одно подтверждение закрывает весь
 * отчёт; пустой отчёт окна не открывает; ветки годового баннера и сообщения результата
 * операции сохраняют прежнюю форму (spec `game/gui-layout`, ADDED «Форма отчёта
 * о расходах в модальном окне»; design `polish-month-report` §«Сообщение-отчёт как
 * структурированные строки»).
 *
 * Сообщение-отчёт собирается фабрикой `ui/shared` из payload, чтобы Compose-тест видел те
 * же строки и суммы, что получает приложение; отдельные строки ожидаются дословно —
 * верстка не собирает тексты и не вычисляет суммы.
 */
class PayoutReportOverlayTest {

    private val taxReport: PartyMessage = assertNotNull(
        PayoutReportMessages.from(
            PayoutReport(
                items = listOf(
                    item(PayoutKind.INCOME_TAX, "-100.00"),
                    item(PayoutKind.HOUSE_BILL, "-200.00"),
                    item(PayoutKind.LAND_BILL, "-300.00"),
                ),
                total = BigDecimal("-600.00"),
            ),
        ),
    )

    private val labels: List<String> = listOf(
        MonthMessages.INCOME_TAX_TITLE,
        MonthMessages.HOUSE_TITLE,
        MonthMessages.LAND_TITLE,
    )

    private val amounts: List<String> = listOf("100", "200", "300")

    private val totalAmount: String = "600"

    @Test
    fun `report form shows title item rows and total as separate text nodes`() =
        runDesktopComposeUiTest {
            setContent {
                PartyScreen(
                    session = TestSessions.startOfDay,
                    paused = false,
                    onTogglePause = {},
                    message = taxReport,
                    onConfirmMessage = {},
                )
            }

            fun reportNode(text: String) = onNode(
                hasText(text) and hasAnyAncestor(hasTestTag(PAYOUT_REPORT_FORM_TAG)),
                useUnmergedTree = true,
            )

            onNodeWithTag(PARTY_MESSAGE_OVERLAY_TAG).assertExists()
            // Заголовок + три строки статей + итог: девять отдельных текстовых узлов.
            onNodeWithTag(PAYOUT_REPORT_FORM_TAG, useUnmergedTree = true)
                .onChildren()
                .assertCountEquals(9)
            onAllNodesWithText(MonthMessages.REPORT_TITLE, useUnmergedTree = true)
                .assertCountEquals(1)
            labels.forEach { label ->
                reportNode(label).assertExists()
            }
            (amounts + totalAmount).forEach { amount ->
                reportNode(amount).assertExists()
            }
            // Доска остаётся под оверлеем — форма отчёта не заменяет экран.
            onAllNodesWithText("У Вас на счету:").assertCountEquals(1)
        }

    @Test
    fun `report title is exactly the approved header`() = runDesktopComposeUiTest {
        setContent {
            PartyScreen(
                session = TestSessions.startOfDay,
                paused = false,
                onTogglePause = {},
                message = taxReport,
                onConfirmMessage = {},
            )
        }

        assertEquals("С Вас за прошлый месяц", MonthMessages.REPORT_TITLE)
        onAllNodesWithText("С Вас за прошлый месяц", useUnmergedTree = true)
            .assertCountEquals(1)
        onAllNodesWithText("С Вас за прошлый месяц - ", useUnmergedTree = true)
            .assertCountEquals(0)
    }

    @Test
    fun `labels stay left and amounts stay right with equal right edges for rows and total`() =
        runDesktopComposeUiTest {
            setContent {
                PartyScreen(
                    session = TestSessions.startOfDay,
                    paused = false,
                    onTogglePause = {},
                    message = taxReport,
                    onConfirmMessage = {},
                )
            }

            fun reportNode(text: String) = onNode(
                hasText(text) and hasAnyAncestor(hasTestTag(PAYOUT_REPORT_FORM_TAG)),
                useUnmergedTree = true,
            )

            val form = onNodeWithTag(PAYOUT_REPORT_FORM_TAG, useUnmergedTree = true)
                .getBoundsInRoot()
            val labelBounds = labels.map { label ->
                reportNode(label).getBoundsInRoot()
            }
            val amountBounds = amounts.map { amount ->
                reportNode(amount).getBoundsInRoot()
            }
            val totalBounds = reportNode(totalAmount).getBoundsInRoot()

            labelBounds.forEach { bounds ->
                assertEquals(
                    form.left.value,
                    bounds.left.value,
                    POSITION_TOLERANCE,
                    "item label must be pinned to the left edge of the form",
                )
            }
            (amountBounds + totalBounds).forEach { bounds ->
                assertEquals(
                    form.right.value,
                    bounds.right.value,
                    POSITION_TOLERANCE,
                    "amount must be pinned to the right edge of the form",
                )
            }
            val rowRight = amountBounds.first().right.value
            amountBounds.forEach { bounds ->
                assertEquals(
                    rowRight,
                    bounds.right.value,
                    POSITION_TOLERANCE,
                    "amounts of all rows must share the right edge",
                )
            }
            assertEquals(
                rowRight,
                totalBounds.right.value,
                POSITION_TOLERANCE,
                "total amount must share the right edge of the rows",
            )
            labelBounds.forEachIndexed { index, bounds ->
                assertTrue(
                    bounds.right.value < amountBounds[index].left.value,
                    "item label must stay left of its amount",
                )
            }
        }

    @Test
    fun `report without non-zero rows opens no overlay and keeps the status panel`() =
        runDesktopComposeUiTest {
            val emptyReport = PayoutReportMessages.from(
                PayoutReport(
                    items = listOf(item(PayoutKind.INCOME_TAX, "-0.49")),
                    total = BigDecimal("0.00"),
                ),
            )
            assertNull(emptyReport)

            setContent {
                PartyScreen(
                    session = TestSessions.startOfDay,
                    paused = false,
                    onTogglePause = {},
                    message = emptyReport,
                    onConfirmMessage = {},
                )
            }

            onAllNodesWithTag(PARTY_MESSAGE_OVERLAY_TAG).assertCountEquals(0)
            onAllNodesWithTag(PAYOUT_REPORT_FORM_TAG).assertCountEquals(0)
            onAllNodesWithText("У Вас на счету:").assertCountEquals(1)
        }

    @Test
    fun `form renders message rows verbatim without game texts or a computed total`() =
        runDesktopComposeUiTest {
            val literalReport = PartyMessage(
                title = null,
                line = "",
                payoutReport = PayoutReportMessage(
                    title = "Заголовок сообщения",
                    items = listOf(PayoutReportLine(label = "Статья сообщения", amount = "1 000")),
                    total = PayoutReportLine(label = "Итог сообщения", amount = "7"),
                ),
            )
            setContent {
                PartyScreen(
                    session = TestSessions.startOfDay,
                    paused = false,
                    onTogglePause = {},
                    message = literalReport,
                    onConfirmMessage = {},
                )
            }

            listOf("Заголовок сообщения", "Статья сообщения", "1 000", "Итог сообщения", "7")
                .forEach { text ->
                    onAllNodesWithText(text, useUnmergedTree = true).assertCountEquals(1)
                }
            // Вёрстка не подставляет игровые тексты и не складывает сумму строк в итог.
            onAllNodesWithText(MonthMessages.REPORT_TITLE, useUnmergedTree = true)
                .assertCountEquals(0)
            onAllNodesWithText(MonthMessages.TOTAL_TITLE, useUnmergedTree = true)
                .assertCountEquals(0)
            onAllNodesWithText("1 001", useUnmergedTree = true).assertCountEquals(0)
        }

    @Test
    fun `enter closes the whole report once and does not apply to the closed report`() =
        runDesktopComposeUiTest {
            val message = mutableStateOf<PartyMessage?>(taxReport)
            var confirmations = 0
            setContent {
                PartyScreen(
                    session = TestSessions.startOfDay,
                    paused = false,
                    onTogglePause = {},
                    message = message.value,
                    onConfirmMessage = {
                        confirmations += 1
                        message.value = null
                    },
                )
            }

            onRoot().performKeyInput { pressKey(Key.Enter) }

            onAllNodesWithTag(PARTY_MESSAGE_OVERLAY_TAG).assertCountEquals(0)
            onAllNodesWithTag(PAYOUT_REPORT_FORM_TAG).assertCountEquals(0)
            assertEquals(1, confirmations)

            onRoot().performKeyInput { pressKey(Key.Enter) }

            assertEquals(1, confirmations)
        }

    @Test
    fun `click on the report overlay closes the whole report once`() =
        runDesktopComposeUiTest {
            val message = mutableStateOf<PartyMessage?>(taxReport)
            var confirmations = 0
            setContent {
                PartyScreen(
                    session = TestSessions.startOfDay,
                    paused = false,
                    onTogglePause = {},
                    message = message.value,
                    onConfirmMessage = {
                        confirmations += 1
                        message.value = null
                    },
                )
            }

            onNodeWithTag(PARTY_MESSAGE_OVERLAY_TAG).performClick()

            onAllNodesWithTag(PAYOUT_REPORT_FORM_TAG).assertCountEquals(0)
            onAllNodesWithTag(PARTY_MESSAGE_OVERLAY_TAG).assertCountEquals(0)
            assertEquals(1, confirmations)
        }

    @Test
    fun `year greeting keeps the previous banner branch and shows no report form`() =
        runDesktopComposeUiTest {
            val greeting = PartyMessage(
                title = null,
                line = "",
                yearGreeting = YearGreetingBanner(
                    prefix = YearGreeting.BANNER_PREFIX,
                    suffix = YearGreeting.BANNER_SUFFIX,
                ),
            )
            setContent {
                PartyScreen(
                    session = TestSessions.startOfDay,
                    paused = true,
                    onTogglePause = {},
                    message = greeting,
                    onConfirmMessage = {},
                )
            }

            onNodeWithTag(YEAR_GREETING_BANNER_TAG, useUnmergedTree = true).assertExists()
            onAllNodesWithTag(PAYOUT_REPORT_FORM_TAG).assertCountEquals(0)
            onAllNodesWithText(MonthMessages.REPORT_TITLE).assertCountEquals(0)
        }

    @Test
    fun `operation result keeps the previous message branch and shows no report form`() =
        runDesktopComposeUiTest {
            setContent {
                PartyScreen(
                    session = TestSessions.startOfDay,
                    paused = false,
                    onTogglePause = {},
                    message = PartyMessage(
                        title = MonthMessages.HOUSE_TITLE,
                        line = MonthMessages.chargeLine(BigDecimal("200.00")),
                    ),
                    onConfirmMessage = {},
                )
            }

            onNodeWithText(MonthMessages.HOUSE_TITLE).assertExists()
            onNodeWithText(MonthMessages.chargeLine(BigDecimal("200.00"))).assertExists()
            onAllNodesWithTag(PAYOUT_REPORT_FORM_TAG).assertCountEquals(0)
            onAllNodesWithText(MonthMessages.REPORT_TITLE).assertCountEquals(0)
        }

    private fun item(
        kind: PayoutKind,
        amount: String,
    ): PayoutItem =
        PayoutItem(
            kind = kind,
            amount = BigDecimal(amount),
            direction = PayoutDirection.WRITE_OFF,
        )

    private companion object {
        /** Допуск сравнения позиций в dp: выравнивание не зависит от размеров шрифта. */
        const val POSITION_TOLERANCE: Float = 1f
    }
}
