@file:OptIn(ExperimentalTestApi::class)

package net.averkhoglyad.commersant.ui.gui.screens

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import java.math.BigDecimal
import java.time.LocalDate
import java.util.Locale
import net.averkhoglyad.commersant.core.domain.content.MonthMessages
import net.averkhoglyad.commersant.core.domain.content.StatusPanel
import net.averkhoglyad.commersant.ui.shared.startup.PartyMessage
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

/**
 * Панель состояния после закрытия месяца: значения берутся только из снапшота
 * ([net.averkhoglyad.commersant.core.domain.session.GameSession]), вёрстка не меняется.
 *
 * Снапшот «после месяца» собран явно: баланс уменьшен начислениями, вклады и кредиты
 * начислены процентами, стоимости машины/дома и ставки пересчитаны. Панель обязана
 * показать ровно эти значения — и не показать прежние.
 *
 * Отдельного поля итогов месяца в панели нет: набор подписей и узлов тот же, что до
 * месяца. Локаль тестов фиксирована — названия дней недели слой рендеринга.
 */
class MonthPanelTest {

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
     * Снапшот после закрытия месяца: баланс уменьшен начислениями, вклады/кредиты
     * начислены, стоимости и ставки изменены. Значения выбраны так, чтобы ни одно
     * новое значение не совпадало со старым: отсутствие старых проверяется точно.
     */
    private val afterMonth = TestSessions.startOfDay.copy(
        date = LocalDate.of(1999, 2, 1),
        world = TestSessions.startOfDay.world.copy(
            houseTaxMultiplier = 0.11,
            landTaxMultiplier = 0.08,
            incomeTaxRate = 4.0,
            creditInterest = 13,
            debtInterest = 10,
        ),
        player = TestSessions.startOfDay.player.copy(
            balance = BigDecimal("46000.00"),
            notability = 6500.0,
        ),
        estate = TestSessions.startOfDay.estate.copy(
            carLevel = 3,
            carValue = BigDecimal("3100.00"),
            houseLevel = 4,
            houseValue = BigDecimal("9200.00"),
            oil = 180.0,
            land = 90.0,
        ),
        bank = TestSessions.startOfDay.bank.copy(
            depositsTotal = BigDecimal("1236.00"),
            loansTotal = BigDecimal("3090.00"),
        ),
    )

    /** Тот же месяц, но без пересчёта ставок: ставки совпадают с прежним снапшотом. */
    private val withoutRateRecalculation = afterMonth.copy(world = TestSessions.startOfDay.world)

    @Test
    fun `panel shows exactly the snapshot values after month`() = runDesktopComposeUiTest {
        setContent { PartyScreen(afterMonth, paused = false, onTogglePause = {}) }

        // Баланс, вклады, кредиты, активы и экономика — ровно поля снапшота
        val actualized = listOf(
            "46000",                      // баланс после списания начислений
            "1236",                       // «Вам должны» — вклады с начислением
            "3090",                       // «Вы должны» — кредиты с начислением
            "уровень 3, стоимость 3100",  // машина: уровень и стоимость из снапшота
            "уровень 4, стоимость 9200",  // дом: уровень и стоимость из снапшота
            "180",                        // нефть
            "90",                         // земля
            "11 %",                       // плата за дом
            "8 %",                        // плата за землю
            "4 %",                        // подоходный налог
            "13 %",                       // процент под кредит
            "10 %",                       // процент под долг
            "6500",                       // BC (заметность)
        )
        actualized.forEach { onAllNodesWithText(it).assertCountEquals(1) }

        // Прежние значения месяца не остаются на панели
        val stale = listOf(
            "50000",
            "1200",
            "3000",
            "уровень 2, стоимость 2500",
            "уровень 3, стоимость 8000",
            "200",                        // прежняя нефть
            "75",                         // прежняя земля
            "6000",                       // прежняя заметность (BC)
            "7 %",
            "6 %",
            "2 %",
            "12 %",
            "9 %",
        )
        stale.forEach { onAllNodesWithText(it).assertCountEquals(0) }

        // Форматирование сумм прежнее: денежные BigDecimal — целый вид, без scale 2
        val fractional = listOf(
            "46000.00",
            "1236.00",
            "3090.00",
            "уровень 3, стоимость 3100.00",
            "уровень 4, стоимость 9200.00",
        )
        fractional.forEach { onAllNodesWithText(it).assertCountEquals(0) }
    }

    @Test
    fun `open month message does not change panel values`() = runDesktopComposeUiTest {
        // Сообщение месяца — тот же payload, что собирает PartyComponent (контент ядра),
        // и передаётся через production-параметр PartyScreen(message = …): посторонних
        // узлов-сиблингов нет. Оверлей блоки панели не трогает — они читают снапшот.
        val message = PartyMessage(
            title = MonthMessages.HOUSE_TITLE,
            line = MonthMessages.chargeLine(BigDecimal("200.00")),
        )
        setContent {
            PartyScreen(
                session = afterMonth,
                paused = false,
                onTogglePause = {},
                message = message,
                onConfirmMessage = {},
            )
        }

        // Сообщение действительно открыто: заголовок и строка начисления видны
        onNodeWithText(MonthMessages.HOUSE_TITLE).assertExists()
        onNodeWithText(message.line).assertExists()

        // Панель показывает ровно снапшот: сообщение не подмешивает ни баланс, ни итоги
        val panelValues = listOf(
            "46000",
            "1236",
            "3090",
            "уровень 3, стоимость 3100",
            "уровень 4, стоимость 9200",
            "180",
            "90",
            "11 %",
            "8 %",
            "4 %",
            "13 %",
            "10 %",
            "6500",
        )
        panelValues.forEach { onAllNodesWithText(it).assertCountEquals(1) }
    }

    @Test
    fun `month without rate recalculation keeps previous rates`() = runDesktopComposeUiTest {
        setContent { PartyScreen(withoutRateRecalculation, paused = false, onTogglePause = {}) }

        // Ставки не пересчитывались — панель показывает прежние значения снапшота
        val previousRates = listOf("7 %", "6 %", "2 %", "12 %", "9 %")
        previousRates.forEach { onAllNodesWithText(it).assertCountEquals(1) }

        // Значения пересчитанного месяца при этом не появляются
        val recalculatedRates = listOf("11 %", "8 %", "4 %", "13 %", "10 %")
        recalculatedRates.forEach { onAllNodesWithText(it).assertCountEquals(0) }
    }

    @Test
    fun `panel has no month summary field and keeps its node structure`() = runDesktopComposeUiTest {
        val session = mutableStateOf(TestSessions.startOfDay)
        setContent { PartyScreen(session.value, paused = false, onTogglePause = {}) }

        // Число текстовых узлов экрана фиксирует структуру панели
        val textNodeCount: () -> Int = {
            onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text))
                .fetchSemanticsNodes()
                .size
        }
        val textsBefore = textNodeCount()

        // Смена снапшота на «после месяца» — актуализация без переверстки
        runOnIdle { session.value = afterMonth }

        onAllNodesWithText("46000").assertCountEquals(1)
        assertEquals(textsBefore, textNodeCount(), "панель не добавляет узлов после месяца")

        // Все подписи контента ядра на месте — ровно по одному разу
        val labels = listOf(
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
        labels.forEach { onAllNodesWithText(it).assertCountEquals(1) }

        // Отдельного поля/строки итогов месяца нет
        val summaryFields = listOf(
            "Итоги месяца",
            "Итог месяца",
            "Итоги",
            "Итог",
            "Месяц",
        )
        summaryFields.forEach { onAllNodesWithText(it).assertCountEquals(0) }
    }
}
