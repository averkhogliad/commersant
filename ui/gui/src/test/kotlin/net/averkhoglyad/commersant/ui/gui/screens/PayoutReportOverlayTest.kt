@file:OptIn(ExperimentalTestApi::class)

package net.averkhoglyad.commersant.ui.gui.screens

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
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
import net.averkhoglyad.commersant.ui.shared.startup.PayoutReportMessages
import net.averkhoglyad.commersant.ui.shared.startup.YearGreetingBanner
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

/**
 * Форма отчёта о выплатах в общем оверлее сообщений: заголовок, строки «статья — сумма»
 * и отдельная строка «Итого»; знаки приходят готовыми из формы `ui/shared` и рисуются
 * как есть; одно подтверждение закрывает весь отчёт; пустой отчёт окна не открывает;
 * ветки годового баннера и сообщения результата операции сохраняют прежнюю форму
 * (spec `game/gui-layout`, design `add-month-payout-report` §«Форма отчёта в
 * GUI-оверлее без изменения прежних форм»).
 *
 * Сообщение-отчёт собирается фабрикой T4 из реального payload, чтобы Compose-тест
 * видел те же строки и знаки, что получает приложение; отдельные строки ожидаются
 * дословно — верстка не собирает тексты и не вычисляет суммы.
 */
class PayoutReportOverlayTest {

    private val bothBanksReport: PartyMessage = requireNotNull(
        PayoutReportMessages.from(
            PayoutReport(
                items = listOf(
                    item(PayoutKind.INCOME_TAX, "-100.00", PayoutDirection.WRITE_OFF),
                    item(PayoutKind.HOUSE_BILL, "-200.00", PayoutDirection.WRITE_OFF),
                    item(PayoutKind.LAND_BILL, "-300.00", PayoutDirection.WRITE_OFF),
                    item(PayoutKind.DEPOSIT_PAYOUT, "200.00", PayoutDirection.RECEIPT),
                    item(PayoutKind.LOAN_REPAYMENT, "-300.00", PayoutDirection.WRITE_OFF),
                ),
                total = BigDecimal("-700.00"),
            ),
        ),
    )

    private val reportLines: List<String> =
        listOf(
            "${MonthMessages.INCOME_TAX_TITLE} — -100",
            "${MonthMessages.HOUSE_TITLE} — -200",
            "${MonthMessages.LAND_TITLE} — -300",
            "${MonthMessages.DEPOSIT_PAYOUT_TITLE} — +200",
            "${MonthMessages.LOAN_REPAYMENT_TITLE} — -300",
        )

    private val totalLine: String = "${MonthMessages.TOTAL_TITLE} — -700"

    @Test
    fun `report form shows title item rows and total as separate text nodes`() =
        runDesktopComposeUiTest {
            setContent {
                PartyScreen(
                    session = TestSessions.startOfDay,
                    paused = false,
                    onTogglePause = {},
                    message = bothBanksReport,
                    onConfirmMessage = {},
                )
            }

            onNodeWithTag(PARTY_MESSAGE_OVERLAY_TAG).assertExists()
            // Заголовок + пять строк статей + итог — семь отдельных текстовых узлов.
            onNodeWithTag(PAYOUT_REPORT_FORM_TAG, useUnmergedTree = true)
                .onChildren()
                .assertCountEquals(7)
            onAllNodesWithText(MonthMessages.REPORT_TITLE, useUnmergedTree = true)
                .assertCountEquals(1)
            reportLines.forEach { line ->
                onAllNodesWithText(line, useUnmergedTree = true).assertCountEquals(1)
            }
            onAllNodesWithText(totalLine, useUnmergedTree = true).assertCountEquals(1)
            // Доска остаётся под оверлеем — форма отчёта не заменяет экран.
            onAllNodesWithText("У Вас на счету:").assertCountEquals(1)
        }

    @Test
    fun `charge and loan repayment render with minus deposit payout with plus and negative total with minus`() =
        runDesktopComposeUiTest {
            setContent {
                PartyScreen(
                    session = TestSessions.startOfDay,
                    paused = true,
                    onTogglePause = {},
                    message = bothBanksReport,
                    onConfirmMessage = {},
                )
            }

            onNodeWithText(reportLines[0], useUnmergedTree = true).assertExists()
            onNodeWithText(reportLines[1], useUnmergedTree = true).assertExists()
            onNodeWithText(reportLines[2], useUnmergedTree = true).assertExists()
            onNodeWithText(reportLines[3], useUnmergedTree = true).assertExists()
            onNodeWithText(reportLines[4], useUnmergedTree = true).assertExists()
            onNodeWithText(totalLine, useUnmergedTree = true).assertExists()
        }

    @Test
    fun `enter closes the whole report once and does not apply to the closed report`() =
        runDesktopComposeUiTest {
            val message = mutableStateOf<PartyMessage?>(bothBanksReport)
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
            val message = mutableStateOf<PartyMessage?>(bothBanksReport)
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
    fun `no message keeps the board visible and opens no report overlay`() =
        runDesktopComposeUiTest {
            setContent {
                PartyScreen(
                    session = TestSessions.startOfDay,
                    paused = false,
                    onTogglePause = {},
                    message = null,
                    onConfirmMessage = {},
                )
            }

            onAllNodesWithTag(PARTY_MESSAGE_OVERLAY_TAG).assertCountEquals(0)
            onAllNodesWithTag(PAYOUT_REPORT_FORM_TAG).assertCountEquals(0)
            onAllNodesWithText("У Вас на счету:").assertCountEquals(1)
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
                    message = PartyMessage(title = MonthMessages.HOUSE_TITLE, line = "Вы должны 200"),
                    onConfirmMessage = {},
                )
            }

            onNodeWithText(MonthMessages.HOUSE_TITLE).assertExists()
            onNodeWithText("Вы должны 200").assertExists()
            onAllNodesWithTag(PAYOUT_REPORT_FORM_TAG).assertCountEquals(0)
            onAllNodesWithText(MonthMessages.REPORT_TITLE).assertCountEquals(0)
        }

    private fun item(
        kind: PayoutKind,
        amount: String,
        direction: PayoutDirection,
    ): PayoutItem =
        PayoutItem(
            kind = kind,
            amount = BigDecimal(amount),
            direction = direction,
        )
}
