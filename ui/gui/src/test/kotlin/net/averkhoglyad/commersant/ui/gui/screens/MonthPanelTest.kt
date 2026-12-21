@file:OptIn(ExperimentalTestApi::class)

package net.averkhoglyad.commersant.ui.gui.screens

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import java.math.BigDecimal
import java.time.LocalDate
import java.util.Locale
import net.averkhoglyad.commersant.core.domain.session.BankState
import net.averkhoglyad.commersant.ui.shared.content.AssetNames
import net.averkhoglyad.commersant.ui.shared.content.MonthMessages
import net.averkhoglyad.commersant.ui.shared.content.StatusPanel
import net.averkhoglyad.commersant.ui.shared.party.PartyMessage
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

    private fun assetText(key: String, value: String): String =
        AssetNames.displayName(key) + " / " + value

    /**
     * Снапшот после закрытия месяца: баланс уменьшен начислениями, вклады/кредиты
     * начислены, стоимости, ставки и цены изменены. Значения выбраны так, чтобы ни одно
     * новое значение не совпадало со старым: отсутствие старых проверяется точно.
     */
    private val afterMonth = TestSessions.startOfDay.copy(
        date = LocalDate.of(2000, 2, 1),
        world = TestSessions.startOfDay.world.copy(
            houseTaxMultiplier = 0.11,
            landTaxMultiplier = 0.08,
            incomeTaxRate = 4.0,
            creditInterest = 13,
            debtInterest = 10,
        ).withNewMonthPrices(
            landPrice = BigDecimal("310.00"),
            oilPrice = BigDecimal("35.00"),
        ),
        player = TestSessions.startOfDay.player.copy(
            balance = BigDecimal("46000.00"),
            notability = 6500.0,
        ),
        estate = TestSessions.startOfDay.estate.copy(
            car = TestSessions.startOfDay.estate.car.copy(
                key = "car.moskvich-2141",
                value = BigDecimal("3100.00"),
            ),
            house = TestSessions.startOfDay.estate.house.copy(
                key = "property.04",
                value = BigDecimal("9200.00"),
            ),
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

    /**
     * Тот же месяц с пересчитанными ставками, но без обновления цен: снапшот сохраняет
     * прежние цены `250.00`/`30.00` — условный пересчёт при пороге `R ≥ 0.75` их не меняет,
     * обновлений цен в payload события месяца нет.
     */
    private val monthWithoutPriceUpdate = afterMonth.copy(
        world = afterMonth.world.withNewMonthPrices(
            landPrice = BigDecimal("250.00"),
            oilPrice = BigDecimal("30.00"),
        ),
    )

    /**
     * Границы клампа цен на выделенном снапшоте: земля `500.00`, нефть `180.00`, запасы
     * стартовой партии (нефть `200`, земля `75`) — значение `180` встречается в снапшоте
     * ровно один раз, как цена нефти. [afterMonth] не переиспользуется: там `180` — запас.
     */
    private val boundaryPrices = TestSessions.startOfDay.copy(
        world = TestSessions.startOfDay.world.withPriceRevision(
            landPrice = BigDecimal("500.00"),
            oilPrice = BigDecimal("180.00"),
        ),
    )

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

    /** Видимые ставки `World` панели: начисление банка их не меняет. */
    private val visibleWorldRates = listOf("7 %", "6 %", "2 %", "12 %", "9 %")

    /** Первый месячный слот заполнен, остальные — нули: банк «до начисления». */
    private fun <T> monthlySlots(first: T, rest: T): List<T> =
        List(BankState.MONTHS_COUNT) { month -> if (month == 0) first else rest }

    /**
     * Банк «до начисления»: слот вклада `1800.00` со ставкой `10` и сроком `11`,
     * слот кредита `3600.00` со ставкой `20` и сроком `13`; остальные слоты нулевые,
     * итоги равны слотам. Значения вне существующих проверяемых текстов.
     */
    private val beforeAccrual = TestSessions.startOfDay.copy(
        bank = TestSessions.startOfDay.bank.copy(
            depositsTotal = BigDecimal("1800.00"),
            loansTotal = BigDecimal("3600.00"),
            deposits = monthlySlots(BigDecimal("1800.00"), BigDecimal("0.00")),
            loans = monthlySlots(BigDecimal("3600.00"), BigDecimal("0.00")),
            depositRates = monthlySlots(10.0, 0.0),
            loanRates = monthlySlots(20.0, 0.0),
            depositMaturity = monthlySlots(11.0, 0.0),
            loanDue = monthlySlots(13.0, 0.0),
        ),
    )

    /**
     * Снапшот «после начисления»: слоты начислены по сохранённым ставкам
     * (`1800 × 1.10 = 1980`, `3600 × 1.20 = 4320`), итоги пересуммированы из слотов;
     * прочие поля идентичны — панель переключается потоком состояния без события.
     */
    private val afterAccrual = beforeAccrual.copy(
        bank = beforeAccrual.bank.copy(
            depositsTotal = BigDecimal("1980.00"),
            loansTotal = BigDecimal("4320.00"),
            deposits = monthlySlots(BigDecimal("1980.00"), BigDecimal("0.00")),
            loans = monthlySlots(BigDecimal("4320.00"), BigDecimal("0.00")),
        ),
    )

    /**
     * Банк пустого начисления: все слоты `0.00`, ставки и сроки `0.0`, итоги `0.00`;
     * остальные поля снапшота — стартовые и ненулевые.
     */
    private val emptyAccrualBank = TestSessions.startOfDay.bank.copy(
        depositsTotal = BigDecimal("0.00"),
        loansTotal = BigDecimal("0.00"),
        deposits = List(BankState.MONTHS_COUNT) { BigDecimal("0.00") },
        loans = List(BankState.MONTHS_COUNT) { BigDecimal("0.00") },
        depositRates = List(BankState.MONTHS_COUNT) { 0.0 },
        loanRates = List(BankState.MONTHS_COUNT) { 0.0 },
        depositMaturity = List(BankState.MONTHS_COUNT) { 0.0 },
        loanDue = List(BankState.MONTHS_COUNT) { 0.0 },
    )

    private val emptyAccrual = TestSessions.startOfDay.copy(bank = emptyAccrualBank)

    /** Тот же пустой банк после закрытия месяца: меняется только дата. */
    private val emptyAccrualAfterMonth = emptyAccrual.copy(date = LocalDate.of(2000, 2, 1))

    @Test
    fun `panel shows exactly the snapshot values after month`() = runDesktopComposeUiTest {
        setContent { PartyScreen(afterMonth, paused = false, onTogglePause = {}) }

        // Баланс, вклады, кредиты, активы и экономика — ровно поля снапшота
        val actualized = listOf(
            "46000",                      // баланс после списания начислений
            "1236",                       // «Вам должны» — вклады с начислением
            "3090",                       // «Вы должны» — кредиты с начислением
            assetText("car.moskvich-2141", "3100"), // машина: имя по ключу и стоимость из снапшота
            assetText("property.04", "9200"),        // дом: имя по ключу и стоимость из снапшота
            "180",                        // нефть
            "90",                         // земля
            "310",                        // цена земли после пересчёта
            "35",                         // мировая цена нефти после пересчёта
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
            assetText("car.moskvich-412", "2500"),
            assetText("property.03", "8000"),
            "200",                        // прежняя нефть
            "75",                         // прежняя земля
            "250",                        // прежняя цена земли
            "30",                         // прежняя мировая цена нефти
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
            assetText("car.moskvich-2141", "3100.00"),
            assetText("property.04", "9200.00"),
            "310.00",                     // цена земли — целый вид
            "35.00",                      // мировая цена нефти — целый вид
        )
        fractional.forEach { onAllNodesWithText(it).assertCountEquals(0) }

        // Обновление цен не создаёт модального сообщения
        onAllNodesWithTag(PARTY_MESSAGE_OVERLAY_TAG).assertCountEquals(0)
    }

    @Test
    fun `open month message does not change panel values`() = runDesktopComposeUiTest {
        // Сообщение месяца — тот же payload, что собирает PartyComponent (контент-слой общего UI-модуля),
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
            assetText("car.moskvich-2141", "3100"),
            assetText("property.04", "9200"),
            "180",
            "90",
            "310",
            "35",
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
    fun `month with empty price updates keeps the previous prices`() = runDesktopComposeUiTest {
        // Пустые обновления цен: месяц закрылся без обновления цен — снапшот сохранил
        // прежние значения, отдельной UI-ветки «цена не изменилась» нет
        setContent { PartyScreen(monthWithoutPriceUpdate, paused = false, onTogglePause = {}) }

        // Цены земли и нефти — прежние значения снапшота, по одному узлу
        onAllNodesWithText("250").assertCountEquals(1)
        onAllNodesWithText("30").assertCountEquals(1)
        listOf(StatusPanel.LAND_PRICE, StatusPanel.OIL_PRICE)
            .forEach { onAllNodesWithText(it).assertCountEquals(1) }

        // Пересчитанных цен месяца на панели нет
        onAllNodesWithText("310").assertCountEquals(0)
        onAllNodesWithText("35").assertCountEquals(0)

        // Обновления цен без начислений молчаливы: модального сообщения нет
        onAllNodesWithTag(PARTY_MESSAGE_OVERLAY_TAG).assertCountEquals(0)
    }

    @Test
    fun `boundary prices render whole and once`() = runDesktopComposeUiTest {
        // Выделенный снапшот границ клампа: `180` встречается в нём ровно один раз —
        // как цена нефти, а не как запас (`afterMonth` для границы не переиспользуется)
        setContent { PartyScreen(boundaryPrices, paused = false, onTogglePause = {}) }

        onAllNodesWithText("500").assertCountEquals(1)
        onAllNodesWithText("180").assertCountEquals(1)
        listOf(StatusPanel.LAND_PRICE, StatusPanel.OIL_PRICE)
            .forEach { onAllNodesWithText(it).assertCountEquals(1) }

        // Дробного вида цен на панели нет: представление — целые гробли
        onAllNodesWithText("500.00").assertCountEquals(0)
        onAllNodesWithText("180.00").assertCountEquals(0)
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

    @Test
    fun `panel shows accrued bank totals and keeps the visible rates`() = runDesktopComposeUiTest {
        val session = mutableStateOf(beforeAccrual)
        setContent { PartyScreen(session.value, paused = false, onTogglePause = {}) }

        val textNodeCount: () -> Int = {
            onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text))
                .fetchSemanticsNodes()
                .size
        }
        val textsBefore = textNodeCount()

        // «До начисления»: итоги равны слотам вклада и кредита — по одному узлу,
        // прежних сумм фикстуры и подписей слотов на панели нет
        onAllNodesWithText("1800").assertCountEquals(1)
        onAllNodesWithText("3600").assertCountEquals(1)
        listOf("10 %", "20 %", "11", "13").forEach { onAllNodesWithText(it).assertCountEquals(0) }
        visibleWorldRates.forEach { onAllNodesWithText(it).assertCountEquals(1) }
        panelLabels.forEach { onAllNodesWithText(it).assertCountEquals(1) }

        // Смена снапшота на «после начисления»: 1800 × 1.10 = 1980, 3600 × 1.20 = 4320
        runOnIdle { session.value = afterAccrual }

        // Новые итоги видны ровно по одному узлу, прежних сумм на панели нет
        onAllNodesWithText("1980").assertCountEquals(1)
        onAllNodesWithText("4320").assertCountEquals(1)
        onAllNodesWithText("1800").assertCountEquals(0)
        onAllNodesWithText("3600").assertCountEquals(0)

        // Ставки `World` не менялись; ставки и сроки слотов не отображаются
        visibleWorldRates.forEach { onAllNodesWithText(it).assertCountEquals(1) }
        listOf("10 %", "20 %", "11", "13").forEach { onAllNodesWithText(it).assertCountEquals(0) }

        // Дробных денежных форм на панели нет: суммы — целые гробли (scale 0)
        listOf("1800.00", "3600.00", "1980.00", "4320.00")
            .forEach { onAllNodesWithText(it).assertCountEquals(0) }

        // Набор подписей прежний, структура панели не переверстывается
        panelLabels.forEach { onAllNodesWithText(it).assertCountEquals(1) }
        assertEquals(textsBefore, textNodeCount(), "начисление не меняет число текстовых узлов")

        // Банковское обновление не создаёт сообщения и не ставит паузу
        onAllNodesWithTag(PARTY_MESSAGE_OVERLAY_TAG).assertCountEquals(0)
        onAllNodesWithText("Пауза").assertCountEquals(0)
    }

    @Test
    fun `empty accrual keeps two zero bank totals without a message`() = runDesktopComposeUiTest {
        val session = mutableStateOf(emptyAccrual)
        setContent { PartyScreen(session.value, paused = false, onTogglePause = {}) }

        val textNodeCount: () -> Int = {
            onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text))
                .fetchSemanticsNodes()
                .size
        }
        val textsBefore = textNodeCount()

        // Нулевой банк до начисления: ровно строки «Вам должны»/«Вы должны»
        onAllNodesWithText("0").assertCountEquals(2)
        onAllNodesWithText("0.00").assertCountEquals(0)

        // Закрытие месяца без начисления: банк остаётся нулевым, меняется только дата
        runOnIdle { session.value = emptyAccrualAfterMonth }

        // Пустое начисление 0.00 → 0.00: те же два узла `0`, других нет
        onAllNodesWithText("0").assertCountEquals(2)
        onAllNodesWithText("0.00").assertCountEquals(0)

        // Набор подписей прежний, структура панели не меняется
        panelLabels.forEach { onAllNodesWithText(it).assertCountEquals(1) }
        assertEquals(textsBefore, textNodeCount(), "пустое начисление не меняет число текстовых узлов")

        // Банковское обновление не создаёт сообщения и не ставит паузу
        onAllNodesWithTag(PARTY_MESSAGE_OVERLAY_TAG).assertCountEquals(0)
        onAllNodesWithText("Пауза").assertCountEquals(0)
    }
}
