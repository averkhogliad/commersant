@file:OptIn(ExperimentalTestApi::class)

package net.averkhoglyad.commersant.ui.gui.screens

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import java.math.BigDecimal
import java.util.Locale
import net.averkhoglyad.commersant.core.domain.session.BankState
import net.averkhoglyad.commersant.core.domain.session.Player
import net.averkhoglyad.commersant.ui.shared.content.StatusPanel
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

/**
 * Источник банковских сумм на панели партии: «Вам должны» читается из
 * [BankState.depositsTotal], «Вы должны» — из [BankState.loansTotal] полного снапшота
 * [net.averkhoglyad.commersant.core.domain.session.GameSession], а не из [Player].
 *
 * Пять сценариев: стартовые суммы из `BankState`, обновление снапшота потоком
 * состояния без события, независимость строк от паспорта игрока, отсутствие
 * отрисовки месячных массивов/ставок/сроков банка и пустые суммы. Сценарий «после
 * месяца» остаётся в [MonthPanelTest] и здесь не дублируется; годовой переход
 * покрыт [YearPanelTest]. Значения выбраны вне существующих проверяемых текстов,
 * поэтому утверждения «прежних сумм нет» остаются точными.
 *
 * Локаль тестов фиксирована, как в остальных тестах панели: название дня недели —
 * слой рендеринга.
 */
class BankPanelTest {

    private lateinit var defaultLocale: Locale

    @BeforeEach
    fun fixLocale() {
        defaultLocale = Locale.getDefault()
        Locale.setDefault(Locale("ru", "RU"))
    }

    @AfterEach
    fun restoreLocale() {
        Locale.setDefault(defaultLocale)
    }

    /**
     * Стартовый снапшот с банковскими суммами вне существующих фикстур: значения
     * не совпадают ни с [TestSessions.startOfDay] (`1200`/`3000`), ни с месячной
     * (`1236`/`3090`) и годовой (`1750`/`4200`) проверками.
     */
    private val start = TestSessions.startOfDay.copy(
        bank = TestSessions.startOfDay.bank.copy(
            depositsTotal = BigDecimal("2468.00"),
            loansTotal = BigDecimal("8642.00"),
        ),
    )

    /** Подписи панели — контент-слой общего UI-модуля; набор не зависит от банковских массивов. */
    private val panelLabels = listOf(
        StatusPanel.TODAY,
        StatusPanel.ON_ACCOUNT,
        StatusPanel.OWED_TO_YOU,
        StatusPanel.YOU_OWE,
        StatusPanel.HOUSE_PAYMENT,
        StatusPanel.LAND_PAYMENT,
        StatusPanel.INCOME_TAX,
        StatusPanel.CREDIT_INTEREST,
        StatusPanel.DEBT_INTEREST,
        StatusPanel.NOTABILITY,
        StatusPanel.CAR,
        StatusPanel.HOUSE,
        StatusPanel.OIL,
        StatusPanel.LAND,
    )

    @Test
    fun `start bank totals are rendered from the snapshot`() = runDesktopComposeUiTest {
        setContent { PartyScreen(start, paused = false, onTogglePause = {}) }

        // «Вам должны» и «Вы должны» — ровно суммы BankState стартового снапшота
        onAllNodesWithText("2468").assertCountEquals(1)
        onAllNodesWithText("8642").assertCountEquals(1)

        // Прежних сумм фикстуры на панели нет
        onAllNodesWithText("1200").assertCountEquals(0)
        onAllNodesWithText("3000").assertCountEquals(0)

        // Подписи строк — контент-слой общего UI-модуля, по одному узлу
        listOf(StatusPanel.OWED_TO_YOU, StatusPanel.YOU_OWE)
            .forEach { onAllNodesWithText(it).assertCountEquals(1) }
    }

    @Test
    fun `snapshot update refreshes bank totals without an event`() = runDesktopComposeUiTest {
        val session = mutableStateOf(start)
        setContent { PartyScreen(session.value, paused = false, onTogglePause = {}) }

        onAllNodesWithText("2468").assertCountEquals(1)
        onAllNodesWithText("8642").assertCountEquals(1)

        // Смена банковского состояния снапшота — без события и оверлея
        runOnIdle {
            session.value = start.copy(
                bank = start.bank.copy(
                    depositsTotal = BigDecimal("1357.00"),
                    loansTotal = BigDecimal("9753.00"),
                ),
            )
        }

        // Новые суммы по одному узлу, прежних нет
        onAllNodesWithText("1357").assertCountEquals(1)
        onAllNodesWithText("9753").assertCountEquals(1)
        onAllNodesWithText("2468").assertCountEquals(0)
        onAllNodesWithText("8642").assertCountEquals(0)

        // Обновление не открывает модальный оверлей сообщений партии
        onAllNodesWithTag(PARTY_MESSAGE_OVERLAY_TAG).assertCountEquals(0)
    }

    @Test
    fun `bank totals do not depend on player fields`() = runDesktopComposeUiTest {
        val session = mutableStateOf(start)
        setContent { PartyScreen(session.value, paused = false, onTogglePause = {}) }

        onAllNodesWithText("2468").assertCountEquals(1)
        onAllNodesWithText("8642").assertCountEquals(1)

        // Меняются только поля Player; BankState снапшота не тронут
        runOnIdle {
            session.value = start.copy(
                player = start.player.copy(
                    balance = BigDecimal("77777.00"),
                    notability = 9000.0,
                ),
            )
        }

        // Банковские строки остаются прежними и не задваиваются
        onAllNodesWithText("2468").assertCountEquals(1)
        onAllNodesWithText("8642").assertCountEquals(1)

        // Паспорт игрока не содержит полей банковских сумм
        val bankFieldNames = setOf("depositsTotal", "loansTotal")
        val playerFieldNames = Player::class.java.declaredFields.map { it.name }.toSet()
        assertEquals(
            emptySet(),
            playerFieldNames.intersect(bankFieldNames),
            "Player не должен содержать полей банковских сумм",
        )
    }

    @Test
    fun `monthly bank arrays and terms are not rendered`() = runDesktopComposeUiTest {
        val session = mutableStateOf(start)
        setContent { PartyScreen(session.value, paused = false, onTogglePause = {}) }

        val textNodeCount: () -> Int = {
            onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text))
                .fetchSemanticsNodes()
                .size
        }
        val textsWithEmptyArrays = textNodeCount()
        panelLabels.forEach { onAllNodesWithText(it).assertCountEquals(1) }

        // Ненулевые месячные массивы, ставки и сроки банка в снапшоте
        val filledArrays = BankState(
            depositsTotal = start.bank.depositsTotal,
            loansTotal = start.bank.loansTotal,
            deposits = List(BankState.MONTHS_COUNT) { BigDecimal("9111.00") },
            loans = List(BankState.MONTHS_COUNT) { BigDecimal("9222.00") },
            loanRates = List(BankState.MONTHS_COUNT) { 41.5 },
            depositRates = List(BankState.MONTHS_COUNT) { 41.5 },
            depositMaturity = List(BankState.MONTHS_COUNT) { 51.5 },
            loanDue = List(BankState.MONTHS_COUNT) { 53.5 },
        )
        runOnIdle { session.value = start.copy(bank = filledArrays) }

        // Месячные массивы, ставки и сроки не добавляют ни узлов, ни подписей
        assertEquals(
            textsWithEmptyArrays,
            textNodeCount(),
            "месячные массивы банка не меняют число текстовых узлов",
        )
        panelLabels.forEach { onAllNodesWithText(it).assertCountEquals(1) }

        // Значений месячных массивов, ставок и сроков на панели нет
        listOf("9111", "9222", "41.5", "51.5", "53.5")
            .forEach { onAllNodesWithText(it).assertCountEquals(0) }

        // Суммы вкладов и кредитов остаются прежними
        onAllNodesWithText("2468").assertCountEquals(1)
        onAllNodesWithText("8642").assertCountEquals(1)
    }

    @Test
    fun `zero bank totals render two zeros and keep the rows`() = runDesktopComposeUiTest {
        val zeroTotals = start.copy(
            bank = start.bank.copy(
                depositsTotal = BigDecimal("0.00"),
                loansTotal = BigDecimal("0.00"),
            ),
        )
        val session = mutableStateOf(start)
        setContent { PartyScreen(session.value, paused = false, onTogglePause = {}) }

        val textNodeCount: () -> Int = {
            onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text))
                .fetchSemanticsNodes()
                .size
        }
        val textsBefore = textNodeCount()
        onAllNodesWithText("0").assertCountEquals(0)

        runOnIdle { session.value = zeroTotals }

        // Ровно две строки «Вам должны»/«Вы должны» показывают целый ноль
        onAllNodesWithText("0").assertCountEquals(2)
        onAllNodesWithText("0.00").assertCountEquals(0)

        // Строки и число узлов те же, что и с ненулевыми суммами
        assertEquals(
            textsBefore,
            textNodeCount(),
            "нулевые суммы не меняют число текстовых узлов",
        )
        listOf(StatusPanel.OWED_TO_YOU, StatusPanel.YOU_OWE)
            .forEach { onAllNodesWithText(it).assertCountEquals(1) }
    }
}
