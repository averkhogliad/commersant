@file:OptIn(ExperimentalTestApi::class)

package net.averkhoglyad.commersant.ui.gui.screens

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import java.math.BigDecimal
import java.time.LocalDate
import java.util.Locale
import net.averkhoglyad.commersant.core.domain.session.GameSession
import net.averkhoglyad.commersant.ui.shared.content.AssetNames
import net.averkhoglyad.commersant.ui.shared.content.StatusPanel
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

/**
 * Панель партии после событий срока банка: выплаты вклада и погашения кредита.
 *
 * Значения панели читаются только из полного снапшота
 * [net.averkhoglyad.commersant.core.domain.session.GameSession]: суммы события тест
 * не подаёт, панель их не рендерит. Снапшоты «до/после» собраны явно на основе
 * [TestSessions.startOfDay]; переопределяются только баланс игрока, сумма вкладов и
 * сумма кредитов (в двух «пустых» кейсах — ещё и дата). Остальные поля стартовые и
 * ненулевые, поэтому узел с текстом ровно `0` встречается только в строках вкладов и
 * кредитов.
 *
 * В каждом кейсе новые значения видны по одному узлу, прежние отсутствуют, неизменные
 * банковские суммы остаются по одному узлу; число текстовых узлов до и после смены
 * снапшота совпадает; 16 подписей на месте; ставки `World` не меняются, а ставки и
 * сроки слотов банка не рендерятся. Модального сообщения событие срока не создаёт:
 * `PartyScreen` вызывается без `message`, оверлей не открывается. Локаль тестов
 * фиксирована — название дня недели слой рендеринга.
 */
class BankPayoutPanelTest {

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
     * Снапшот с единственными переопределениями: баланс игрока, сумма вкладов и сумма
     * кредитов. Все прочие поля — стартовые и ненулевые.
     */
    private fun snapshot(
        balance: String,
        depositsTotal: String,
        loansTotal: String,
    ): GameSession = TestSessions.startOfDay.copy(
        player = TestSessions.startOfDay.player.copy(balance = BigDecimal(balance)),
        bank = TestSessions.startOfDay.bank.copy(
            depositsTotal = BigDecimal(depositsTotal),
            loansTotal = BigDecimal(loansTotal),
        ),
    )

    /** Снапшот «до» выплаты, погашения и обоих событий: значения одинаковы. */
    private val beforeTermEvents = snapshot("61000.00", "2400.00", "5000.00")

    /** Выплата вклада `2000.00`: баланс вырос, сумма вкладов уменьшилась. */
    private val afterPayout = snapshot("63000.00", "400.00", "5000.00")

    /** Погашение кредита `3000.00`: баланс уменьшился, сумма кредитов уменьшилась. */
    private val afterRepayment = snapshot("58000.00", "2400.00", "2000.00")

    /** Оба события одного месяца: выплата `2000.00` и погашение `3000.00`. */
    private val afterBothEvents = snapshot("60000.00", "400.00", "2000.00")

    /** Снапшот «до» погашения, уводящего баланс в минус. */
    private val beforeNegativeBalance = snapshot("1000.00", "2400.00", "5000.00")

    /** Погашение `5000.00` при балансе `1000.00`: баланс `-4000.00`, кредитов нет. */
    private val afterNegativeBalance = snapshot("-4000.00", "2400.00", "0.00")

    /** Месяц без событий срока: финансовые строки не меняются. */
    private val monthWithoutEvents = snapshot("61000.00", "2400.00", "5000.00")

    /** Следующий месяц без событий: меняется только дата. */
    private val monthWithoutEventsNext = monthWithoutEvents.copy(date = LocalDate.of(2000, 2, 1))

    /** Нулевые итоги вкладов и кредитов: обе банковские строки показывают `0`. */
    private val zeroTotals = snapshot("61000.00", "0.00", "0.00")

    /** Тот же нулевой банк после смены месяца: меняется только дата. */
    private val zeroTotalsNext = zeroTotals.copy(date = LocalDate.of(2000, 2, 1))

    /** Подписи панели — контент-слой общего UI-модуля; набор не зависит от значений снапшота. */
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
        StatusPanel.LAND_PRICE,
        StatusPanel.OIL_PRICE,
    )

    /** Полей и подписей итогов месяца на панели нет. */
    private val monthSummaryFields = listOf(
        "Итоги месяца",
        "Итог месяца",
        "Итоги",
        "Итог",
        "Месяц",
    )

    /** Видимые ставки `World`: событие срока их не меняет. */
    private val worldRates = listOf("7 %", "6 %", "2 %", "12 %", "9 %")

    /** Неизменные строки панели вне банковских сумм: имущество, цены и заметность. */
    private val stableValues = listOf(
        AssetNames.displayName("car.moskvich-412") + " / 2500",
        AssetNames.displayName("property.03") + " / 8000",
        "200",
        "75",
        "250",
        "30",
        "6000",
    )

    private fun ComposeUiTest.textNodeCount(): Int =
        onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text))
            .fetchSemanticsNodes()
            .size

    private fun ComposeUiTest.assertShownOnce(vararg texts: String) {
        texts.forEach { onAllNodesWithText(it).assertCountEquals(1) }
    }

    private fun ComposeUiTest.assertAbsent(vararg texts: String) {
        texts.forEach { onAllNodesWithText(it).assertCountEquals(0) }
    }

    /**
     * Неизменные строки панели: 16 подписей, ставки `World`, имущество, цены и
     * заметность. Итогов месяца нет. Ставки и сроки слотов банка в стартовой фикстуре
     * нулевые — их представление (`0.0`) на панели отсутствует; денежные массивы
     * слотов не рендерятся в дробном виде (`0.00`).
     */
    private fun ComposeUiTest.assertStablePanelRows() {
        panelLabels.forEach { onAllNodesWithText(it).assertCountEquals(1) }
        monthSummaryFields.forEach { onAllNodesWithText(it).assertCountEquals(0) }
        worldRates.forEach { onAllNodesWithText(it).assertCountEquals(1) }
        stableValues.forEach { onAllNodesWithText(it).assertCountEquals(1) }
        onAllNodesWithText("0.0").assertCountEquals(0)
        onAllNodesWithText("0.00").assertCountEquals(0)
    }

    /** Событие срока не создаёт модального сообщения: оверлея на экране нет. */
    private fun ComposeUiTest.assertNoMessageOverlay() {
        onAllNodesWithTag(PARTY_MESSAGE_OVERLAY_TAG).assertCountEquals(0)
    }

    @Test
    fun `deposit payout updates the panel from the snapshot`() = runDesktopComposeUiTest {
        val session = mutableStateOf(beforeTermEvents)
        setContent { PartyScreen(session.value, paused = false, onTogglePause = {}) }

        val textsBefore = textNodeCount()
        assertShownOnce("61000", "2400", "5000")

        // Выплата вклада 2000.00 применена к снапшоту; событие в тесте не подаётся
        runOnIdle { session.value = afterPayout }

        // Новые значения по одному узлу, прежних нет; кредиты не менялись
        assertShownOnce("63000", "400", "5000")
        assertAbsent("61000", "2400")

        // Нулевых банковских строк нет: нулевые слоты банка не рендерятся
        assertAbsent("0")
        assertStablePanelRows()
        assertNoMessageOverlay()
        assertEquals(textsBefore, textNodeCount(), "выплата не меняет число текстовых узлов")
    }

    @Test
    fun `loan repayment updates the panel from the snapshot`() = runDesktopComposeUiTest {
        val session = mutableStateOf(beforeTermEvents)
        setContent { PartyScreen(session.value, paused = false, onTogglePause = {}) }

        val textsBefore = textNodeCount()
        assertShownOnce("61000", "2400", "5000")

        // Погашение кредита 3000.00 применено к снапшоту; событие в тесте не подаётся
        runOnIdle { session.value = afterRepayment }

        // Новые значения по одному узлу, прежних нет; вклады не менялись
        assertShownOnce("58000", "2000", "2400")
        assertAbsent("61000", "5000")
        assertAbsent("0")
        assertStablePanelRows()
        assertNoMessageOverlay()
        assertEquals(textsBefore, textNodeCount(), "погашение не меняет число текстовых узлов")
    }

    @Test
    fun `deposit payout and loan repayment are shown together`() = runDesktopComposeUiTest {
        val session = mutableStateOf(beforeTermEvents)
        setContent { PartyScreen(session.value, paused = false, onTogglePause = {}) }

        val textsBefore = textNodeCount()
        assertShownOnce("61000", "2400", "5000")

        // Оба события одного месяца применены к снапшоту; событие не подаётся
        runOnIdle { session.value = afterBothEvents }

        // Все три финансовые строки — новые значения, прежних нет
        assertShownOnce("60000", "400", "2000")
        assertAbsent("61000", "2400", "5000")
        assertAbsent("0")
        assertStablePanelRows()
        assertNoMessageOverlay()
        assertEquals(textsBefore, textNodeCount(), "оба события не меняют число текстовых узлов")
    }

    @Test
    fun `negative balance after repayment keeps the panel`() = runDesktopComposeUiTest {
        val session = mutableStateOf(beforeNegativeBalance)
        setContent { PartyScreen(session.value, paused = false, onTogglePause = {}) }

        val textsBefore = textNodeCount()
        assertShownOnce("1000", "2400", "5000")

        // Погашение 5000.00 уводит баланс в минус; снапшот обновлён без события
        runOnIdle { session.value = afterNegativeBalance }

        // Минус — обычное представление суммы; вклады не менялись, кредитов нет
        assertShownOnce("-4000")
        onAllNodesWithText("0").assertCountEquals(1)
        assertShownOnce("2400")
        assertAbsent("1000", "5000", "4000", "-4000.00")

        // Экран остаётся панелью партии: банкротства и завершения партии нет,
        // модального сообщения и паузы не появляется
        assertAbsent("Пауза")
        assertStablePanelRows()
        assertNoMessageOverlay()
        assertEquals(textsBefore, textNodeCount(), "отрицательный баланс не меняет число узлов")
    }

    @Test
    fun `month without term events keeps the panel values`() = runDesktopComposeUiTest {
        val session = mutableStateOf(monthWithoutEvents)
        setContent { PartyScreen(session.value, paused = false, onTogglePause = {}) }

        val textsBefore = textNodeCount()
        assertShownOnce("1.1.2000, Суббота")
        assertShownOnce("61000", "2400", "5000")

        // Закрытие месяца без событий срока: меняется только дата
        runOnIdle { session.value = monthWithoutEventsNext }

        // Финансовые строки не меняются: те же значения по одному узлу
        assertAbsent("1.1.2000, Суббота")
        assertShownOnce("1.2.2000, Вторник")
        assertShownOnce("61000", "2400", "5000")
        assertAbsent("0")
        assertStablePanelRows()
        assertNoMessageOverlay()
        assertEquals(textsBefore, textNodeCount(), "месяц без событий не меняет число узлов")
    }

    @Test
    fun `zero bank totals keep two zero rows without a message`() = runDesktopComposeUiTest {
        val session = mutableStateOf(zeroTotals)
        setContent { PartyScreen(session.value, paused = false, onTogglePause = {}) }

        val textsBefore = textNodeCount()
        assertShownOnce("1.1.2000, Суббота")
        assertShownOnce("61000")
        onAllNodesWithText("0").assertCountEquals(2)
        onAllNodesWithText("0.00").assertCountEquals(0)

        // Тот же нулевой банк после смены месяца: меняется только дата
        runOnIdle { session.value = zeroTotalsNext }

        // Баланс остаётся одним узлом; ровно две банковские строки показывают `0`
        assertAbsent("1.1.2000, Суббота")
        assertShownOnce("1.2.2000, Вторник")
        assertShownOnce("61000")
        onAllNodesWithText("0").assertCountEquals(2)
        onAllNodesWithText("0.00").assertCountEquals(0)
        assertStablePanelRows()
        assertNoMessageOverlay()
        assertEquals(textsBefore, textNodeCount(), "нулевые итоги не меняют число узлов")
    }
}
