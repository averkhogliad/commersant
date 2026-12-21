@file:OptIn(ExperimentalTestApi::class)

package net.averkhoglyad.commersant.ui.gui.screens

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import java.math.BigDecimal
import java.time.LocalDate
import java.util.Locale
import net.averkhoglyad.commersant.ui.shared.content.AssetNames
import net.averkhoglyad.commersant.ui.shared.content.StatusPanel
import net.averkhoglyad.commersant.ui.shared.content.YearGreeting
import net.averkhoglyad.commersant.ui.shared.party.PartyMessage
import net.averkhoglyad.commersant.ui.shared.party.YearGreetingBanner
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

/**
 * Панель состояния после декабрьского перехода: снимок партии от 1.1.2001
 * ([net.averkhoglyad.commersant.core.domain.session.GameSession]) отображается
 * панелью как есть — дата, денежные величины и ставки ровно из снапшота.
 *
 * Обработка годового события состояние не меняет (`add-year-events-ui`,
 * «Обработка не меняет состояние»): новой вёрстки, новых узлов и отдельных полей
 * «итоги года» не появляется. Поздравление подаётся реальным `message` через
 * production-шов [PartyScreen] (`message = …`) — тот же payload, что собирает
 * `PartyComponent`, как месячное сообщение в [MonthPanelTest]. Баннер рисует
 * модальный оверлей экрана из готовых строк сообщения дословно, без склейки;
 * тест утверждает обе отрендеренные строки. Открытое сообщение панель не трогает:
 * при нём панель показывает ровно снапшот, и кейс доказывает независимость панели
 * от открытого сообщения.
 *
 * Локаль тестов фиксирована: название дня недели — слой рендеринга.
 */
class YearPanelTest {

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

    private fun assetText(key: String, value: String): String =
        AssetNames.displayName(key) + " / " + value

    /**
     * Снапшот «после декабря»: дата 1.1.2001, баланс и обязательства пересчитаны,
     * активы, ставки, цены и заметность — новые значения. Значения выбраны так, чтобы не
     * совпадать ни с [TestSessions.startOfDay], ни между собой: отсутствие прежних
     * проверяется точным совпадением текста узла.
     */
    private val afterYear = TestSessions.startOfDay.copy(
        date = LocalDate.of(2001, 1, 1),
        world = TestSessions.startOfDay.world.copy(
            houseTaxMultiplier = 0.10,
            landTaxMultiplier = 0.08,
            incomeTaxRate = 4.0,
            creditInterest = 14,
            debtInterest = 11,
        ).withNewMonthPrices(
            landPrice = BigDecimal("280.00"),
            oilPrice = BigDecimal("33.00"),
        ),
        player = TestSessions.startOfDay.player.copy(
            balance = BigDecimal("61000.00"),
            notability = 7200.0,
        ),
        estate = TestSessions.startOfDay.estate.copy(
            car = TestSessions.startOfDay.estate.car.copy(
                key = "car.vaz-2106",
                value = BigDecimal("3700.00"),
            ),
            house = TestSessions.startOfDay.estate.house.copy(
                key = "property.05",
                value = BigDecimal("11000.00"),
            ),
            oil = 210.0,
            land = 90.0,
        ),
        bank = TestSessions.startOfDay.bank.copy(
            depositsTotal = BigDecimal("1750.00"),
            loansTotal = BigDecimal("4200.00"),
        ),
    )

    /** Значения панели ровно из снапшота: по одному текстовому узлу на каждое. */
    private val panelValues = listOf(
        "61000",                      // баланс
        "1750",                       // «Вам должны» — вклады
        "4200",                       // «Вы должны» — кредиты
        assetText("car.vaz-2106", "3700"), // машина
        assetText("property.05", "11000"), // дом
        "210",                        // нефть
        "90",                         // земля
        "280",                        // цена земли после декабря
        "33",                         // мировая цена нефти после декабря
        "10 %",                       // плата за дом
        "8 %",                        // плата за землю
        "4 %",                        // подоходный налог
        "14 %",                       // процент под кредит
        "11 %",                       // процент под долг
        "7200",                       // BC (заметность)
    )

    @Test
    fun `panel shows exactly the snapshot values after December`() = runDesktopComposeUiTest {
        setContent { PartyScreen(afterYear, paused = false, onTogglePause = {}) }

        // Новая дата и значения панели — ровно поля снапшота
        onAllNodesWithText("1.1.2001", substring = true).assertCountEquals(1)
        panelValues.forEach { onAllNodesWithText(it).assertCountEquals(1) }

        // Значения прежнего снапшота и прежняя дата не остаются на панели
        val stale = listOf(
            "50000",
            "1200",
            "3000",
            assetText("car.moskvich-412", "2500"),
            assetText("property.03", "8000"),
            "200",
            "250",                        // прежняя цена земли
            "30",                         // прежняя мировая цена нефти
            "7 %",
            "6 %",
            "2 %",
            "12 %",
            "9 %",
            "6000",
        )
        stale.forEach { onAllNodesWithText(it).assertCountEquals(0) }
        onAllNodesWithText("1.1.2000", substring = true).assertCountEquals(0)

        // Форматирование сумм прежнее: денежные BigDecimal — целый вид, без scale 2
        val fractional = listOf(
            "61000.00",
            "1750.00",
            "4200.00",
            assetText("car.vaz-2106", "3700.00"),
            assetText("property.05", "11000.00"),
            "280.00",                     // цена земли — целый вид
            "33.00",                      // мировая цена нефти — целый вид
        )
        fractional.forEach { onAllNodesWithText(it).assertCountEquals(0) }
    }

    @Test
    fun `panel keeps its labels and text node count after December transition`() =
        runDesktopComposeUiTest {
            val session = mutableStateOf(TestSessions.startOfDay)
            setContent { PartyScreen(session.value, paused = false, onTogglePause = {}) }

            // Число текстовых узлов экрана фиксирует структуру панели
            val textNodeCount: () -> Int = {
                onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text))
                    .fetchSemanticsNodes()
                    .size
            }
            val textsBefore = textNodeCount()

            // Декабрьский переход: смена снапшота — актуализация без переверстки
            runOnIdle { session.value = afterYear }

            onAllNodesWithText("1.1.2001", substring = true).assertCountEquals(1)
            onAllNodesWithText("61000").assertCountEquals(1)
            assertEquals(textsBefore, textNodeCount(), "панель не добавляет узлов после декабря")

            // Все подписи контент-слоя общего UI-модуля на месте — ровно по одному разу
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
                StatusPanel.LAND_PRICE,
                StatusPanel.OIL_PRICE,
            )
            labels.forEach { onAllNodesWithText(it).assertCountEquals(1) }

            // Отдельного поля/строки итогов года нет
            val summaryFields = listOf(
                "Итоги года",
                "Итог года",
                "Итоги",
                "Итог",
                "Сводка года",
            )
            summaryFields.forEach { onAllNodesWithText(it).assertCountEquals(0) }
        }

    @Test
    fun `open year greeting does not change panel values`() = runDesktopComposeUiTest {
        // Поздравление — тот же payload, что собирает PartyComponent: баннер из
        // контент-слоя общего UI-модуля, переданный production-параметром
        // PartyScreen(message = …). Посторонних узлов нет; блоки панели читают
        // только снапшот.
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
                session = afterYear,
                paused = false,
                onTogglePause = {},
                message = greeting,
                onConfirmMessage = {},
            )
        }

        // Поздравление действительно открыто и видно
        onAllNodesWithText(YearGreeting.BANNER_PREFIX, useUnmergedTree = true).assertCountEquals(1)
        onAllNodesWithText(YearGreeting.BANNER_SUFFIX, useUnmergedTree = true).assertCountEquals(1)

        // Панель показывает ровно снапшот: поздравление не подмешивает ни баланс, ни итоги
        panelValues.forEach { onAllNodesWithText(it).assertCountEquals(1) }
        onAllNodesWithText("1.1.2001", substring = true).assertCountEquals(1)

        val summaryFields = listOf("Итоги года", "Итог года", "Итоги", "Итог", "Сводка года")
        summaryFields.forEach { onAllNodesWithText(it).assertCountEquals(0) }
    }
}
