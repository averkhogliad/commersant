@file:OptIn(ExperimentalTestApi::class)

package net.averkhoglyad.commersant.ui.gui.screens

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import java.lang.reflect.Field
import java.lang.reflect.ParameterizedType
import java.math.BigDecimal
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.util.Locale
import kotlinx.coroutines.flow.StateFlow
import net.averkhoglyad.commersant.core.application.estate.EstateTrade
import net.averkhoglyad.commersant.core.domain.session.AssetInsurance
import net.averkhoglyad.commersant.core.domain.session.AssetPrices
import net.averkhoglyad.commersant.core.domain.session.Estate
import net.averkhoglyad.commersant.core.domain.session.EstateTradeIntent
import net.averkhoglyad.commersant.core.domain.session.EstateTradeResult
import net.averkhoglyad.commersant.core.domain.session.GameSession
import net.averkhoglyad.commersant.core.domain.session.LevelAsset
import net.averkhoglyad.commersant.core.domain.session.Player
import net.averkhoglyad.commersant.core.domain.session.StockAsset
import net.averkhoglyad.commersant.core.ports.random.SeededRandomSource
import net.averkhoglyad.commersant.ui.shared.content.StatusPanel
import net.averkhoglyad.commersant.ui.shared.party.PartyComponent
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

/**
 * Источник имущества на панели партии: уровни и стоимости авто и дома, запасы нефти
 * и земли рендерятся из [Estate] полного снапшота [GameSession], а не из [Player]
 * и не из отдельного потока `GameEngine.estate`.
 *
 * Пять сценариев: стартовые значения из `Estate`, значения после сделки, источник —
 * не паспорт игрока, отсутствие подписки на поток имущества, нулевые запасы. Сценарий
 * «после месяца» остаётся в [MonthPanelTest] и здесь не дублируется.
 *
 * Локаль тестов фиксирована, как в остальных тестах панели: название дня недели —
 * слой рендеринга.
 */
class EstatePanelTest {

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
     * Таблицы цен тестового снимка: покупка авто на уровень 7 даёт стоимость
     * `6543.00` (`carByLevel[6]`); продажа дома целиком переводит дом в уровень 0 со
     * стоимостью `0.00`, поэтому таблица дома в сделках не участвует.
     */
    private val tradePrices = AssetPrices(
        carByLevel = List(11) { index ->
            if (index == 6) BigDecimal("6543.00") else BigDecimal("0.00")
        },
        houseByLevel = List(11) { index ->
            if (index == 5) BigDecimal("7654.00") else BigDecimal("0.00")
        },
    )

    /**
     * Стартовый снимок с имуществом вне существующих фикстур: значения не совпадают
     * ни с [TestSessions.startOfDay], ни с месячной и годовой проверками.
     */
    private val start = TestSessions.startOfDay.copy(
        estate = Estate(
            carLevel = 6,
            carValue = BigDecimal("4321.00"),
            houseLevel = 7,
            houseValue = BigDecimal("8765.00"),
            oil = 321.0,
            land = 42.0,
            carInsurance = AssetInsurance(insured = false, coveragePercent = 60),
            houseInsurance = AssetInsurance(insured = false, coveragePercent = 70),
        ),
        prices = tradePrices,
    )

    /** Снимок после трёх принятых сделок: покупка авто, продажа дома, продажа земли. */
    private val afterTrade: GameSession = applyAccepted(
        applyAccepted(
            applyAccepted(
                start,
                EstateTradeIntent.BuyLevelAsset(
                    LevelAsset.CAR,
                    targetLevel = 7,
                    insurance = false,
                ),
            ),
            EstateTradeIntent.SellLevelAsset(LevelAsset.HOUSE),
        ),
        EstateTradeIntent.SellStockAsset(StockAsset.LAND, 10.0),
    )

    @Test
    fun `start estate values are rendered from the snapshot`() = runDesktopComposeUiTest {
        setContent { PartyScreen(start, paused = false, onTogglePause = {}) }

        // Значения имущества — ровно поля Estate стартового снапшота, по одному узлу
        val assetValues = listOf(
            "уровень 6, стоимость 4321",
            "уровень 7, стоимость 8765",
            "321",
            "42",
        )
        assetValues.forEach { onAllNodesWithText(it).assertCountEquals(1) }

        // Подписи существующие, каждая — один текстовый узел
        val assetLabels = listOf(StatusPanel.CAR, StatusPanel.HOUSE, StatusPanel.OIL, StatusPanel.LAND)
        assetLabels.forEach { onAllNodesWithText(it).assertCountEquals(1) }

        // Прежние значения фикстуры на панели не появляются
        val staleValues = listOf(
            "уровень 2, стоимость 2500",
            "уровень 3, стоимость 8000",
            "200",
            "75",
        )
        staleValues.forEach { onAllNodesWithText(it).assertCountEquals(0) }
    }

    @Test
    fun `after trade estate values are rendered from the updated snapshot`() =
        runDesktopComposeUiTest {
            // Ожидаемые значения сверяются с полями Estate, полученного сделками,
            // а не пересчитываются тестом по таблицам цен
            val estate = afterTrade.estate
            assertEquals(7, estate.carLevel)
            assertEquals(BigDecimal("6543.00"), estate.carValue)
            assertEquals(0, estate.houseLevel)
            assertEquals(BigDecimal("0.00"), estate.houseValue)
            assertEquals(321.0, estate.oil)
            assertEquals(32.0, estate.land)

            setContent { PartyScreen(afterTrade, paused = false, onTogglePause = {}) }

            // Панель показывает новые значения имущества, по одному узлу;
            // проданный дом отображается существующей строкой «уровень 0, стоимость 0»
            val updatedValues = listOf(
                "уровень 7, стоимость 6543",
                "уровень 0, стоимость 0",
                "321",
                "32",
            )
            updatedValues.forEach { onAllNodesWithText(it).assertCountEquals(1) }

            // Прежних значений стартового Estate на панели нет
            val staleValues = listOf(
                "уровень 6, стоимость 4321",
                "уровень 7, стоимость 8765",
                "уровень 6, стоимость 7654",
                "42",
            )
            staleValues.forEach { onAllNodesWithText(it).assertCountEquals(0) }
        }

    @Test
    fun `estate rows do not depend on player fields`() = runDesktopComposeUiTest {
        val session = mutableStateOf(start)
        setContent { PartyScreen(session.value, paused = false, onTogglePause = {}) }

        val assetValues = listOf(
            "уровень 6, стоимость 4321",
            "уровень 7, стоимость 8765",
            "321",
            "42",
        )
        assetValues.forEach { onAllNodesWithText(it).assertCountEquals(1) }

        // Меняются только поля Player; Estate снапшота не тронут
        runOnIdle {
            session.value = start.copy(
                player = start.player.copy(
                    balance = BigDecimal("77777.00"),
                    notability = 9000.0,
                ),
            )
        }

        // Строки имущества остаются прежними и не задваиваются
        assetValues.forEach { onAllNodesWithText(it).assertCountEquals(1) }

        // Паспорт игрока не содержит полей имущества
        val estateFieldNames = setOf(
            "carLevel",
            "carValue",
            "houseLevel",
            "houseValue",
            "oil",
            "land",
            "carInsurance",
            "houseInsurance",
        )
        val playerFieldNames = Player::class.java.declaredFields.map { it.name }.toSet()
        assertEquals(
            emptySet(),
            playerFieldNames.intersect(estateFieldNames),
            "Player не должен содержать поля имущества",
        )
    }

    @Test
    fun `panel does not subscribe to a separate estate stream`() {
        val root = repositoryRoot()

        // Исходники GUI и общего UI-слоя не обращаются к отдельному потоку имущества
        val violations = mainSourceFiles(root)
            .filter { path ->
                val source = Files.readString(path)
                "engine.estate" in source || "GameEngine.estate" in source
            }
            .map { root.relativize(it).toString().replace('\\', '/') }
        assertEquals(emptyList(), violations, "GUI-слой не обращается к отдельному потоку имущества")

        // PartyComponent не хранит имущество отдельным полем или потоком
        assertEquals(
            emptyList(),
            estateHoldingFields(PartyComponent::class.java),
            "PartyComponent не хранит Estate или StateFlow<Estate> отдельным полем",
        )
    }

    @Test
    fun `zero stocks render two zeros and keep the rows unchanged`() = runDesktopComposeUiTest {
        val zeroStocks = start.copy(estate = start.estate.copy(oil = 0.0, land = 0.0))
        val session = mutableStateOf(start)
        setContent { PartyScreen(session.value, paused = false, onTogglePause = {}) }

        val textNodeCount: () -> Int = {
            onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text))
                .fetchSemanticsNodes()
                .size
        }
        val rowsBefore = textNodeCount()
        onAllNodesWithText("0").assertCountEquals(0)

        // Нулевые запасы: ровно два узла `0`, набор строк и число узлов прежние
        runOnIdle { session.value = zeroStocks }

        onAllNodesWithText("0").assertCountEquals(2)
        assertEquals(rowsBefore, textNodeCount(), "нулевые запасы не меняют число текстовых узлов")
        listOf(StatusPanel.CAR, StatusPanel.HOUSE, StatusPanel.OIL, StatusPanel.LAND)
            .forEach { onAllNodesWithText(it).assertCountEquals(1) }
    }
}

/** Применяет интент и требует явного принятия: иначе снимок после сделки недостоверен. */
private fun applyAccepted(session: GameSession, intent: EstateTradeIntent): GameSession {
    val outcome = EstateTrade.apply(intent, session, SeededRandomSource(seed = 42))
    assertEquals(EstateTradeResult.Accepted, outcome.result, "сделка $intent должна быть принята")
    return outcome.session
}

/**
 * Корень репозитория ищется по `settings.gradle.kts` среди рабочего каталога и его
 * предков: рабочий каталог Gradle-теста — каталог модуля `ui/gui`, а не корень.
 */
private fun repositoryRoot(): Path {
    var directory: Path? = Paths.get("").toAbsolutePath()
    while (directory != null) {
        if (Files.isRegularFile(directory.resolve("settings.gradle.kts"))) {
            return directory
        }
        directory = directory.parent
    }
    error("settings.gradle.kts не найден среди рабочего каталога и его предков")
}

/** Kotlin-исходники производственного GUI и общего UI-слоя. */
private fun mainSourceFiles(root: Path): List<Path> =
    listOf("ui/gui/src/main", "ui/shared/src/main").flatMap { relative ->
        val directory = root.resolve(relative)
        Files.walk(directory).use { paths ->
            paths
                .filter { Files.isRegularFile(it) && it.fileName.toString().endsWith(".kt") }
                .toList()
        }
    }

/** Имена полей типа [Estate] или `StateFlow<Estate>` у данного класса. */
private fun estateHoldingFields(type: Class<*>): List<String> =
    type.declaredFields
        .filter(::holdsEstate)
        .map { it.name }

private fun holdsEstate(field: Field): Boolean {
    if (field.type == Estate::class.java) {
        return true
    }
    val genericType = field.genericType as? ParameterizedType ?: return false
    return genericType.rawType == StateFlow::class.java &&
        genericType.actualTypeArguments.any { it == Estate::class.java }
}
