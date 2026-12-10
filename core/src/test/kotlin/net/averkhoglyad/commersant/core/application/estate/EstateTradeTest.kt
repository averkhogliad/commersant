package net.averkhoglyad.commersant.core.application.estate

import net.averkhoglyad.commersant.core.domain.money.MoneyMath
import net.averkhoglyad.commersant.core.domain.session.Estate
import net.averkhoglyad.commersant.core.domain.session.EstateTradeIntent
import net.averkhoglyad.commersant.core.domain.session.EstateTradeRejectionReason
import net.averkhoglyad.commersant.core.domain.session.EstateTradeResult
import net.averkhoglyad.commersant.core.domain.session.GameSession
import net.averkhoglyad.commersant.core.domain.session.LevelAsset
import net.averkhoglyad.commersant.core.domain.session.StockAsset
import net.averkhoglyad.commersant.core.domain.session.TestGameSessions
import net.averkhoglyad.commersant.core.domain.session.World
import java.io.File
import java.math.BigDecimal
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotSame
import kotlin.test.assertSame

/**
 * Правила [EstateTrade.apply] по дельте
 * `openspec/changes/add-estate-trade/specs/game/estate-trade/spec.md`:
 * «Покупка и продажа уровневых активов», «Покупка и продажа запасных активов»,
 * «Явный результат интента», «Отказ при недостатке средств», «Отказ на границах
 * уровней и запаса», «Отказ при неположительной величине», «Детерминированные
 * цены без источника случайности»; границы истории цен
 * (`openspec/changes/add-price-history/specs/game/world/spec.md`, «Торговый интент
 * не пишет историю», «Отказ не меняет историю»).
 *
 * Фикстура по умолчанию [connected] связна по стоимостям уровней
 * (`carValue == prices.carValue(carLevel)`); фикстура [TestGameSessions.assembled]
 * несвязна (D3 плана) — ожидания продажи на ней берутся из входного снимка.
 */
class EstateTradeTest {

    // Покупка и продажа уровневых активов

    @Test
    fun `buy car raises level and debits exactly the target level price`() {
        val input = connected()

        val outcome = EstateTrade.apply(EstateTradeIntent.BuyLevelAsset(LevelAsset.CAR), input)
        val actual = outcome.session

        assertEquals(EstateTradeResult.Accepted, outcome.result)
        assertEquals(4, actual.estate.carLevel)
        assertEquals(input.prices.carValue(4), actual.estate.carValue)
        assertEquals(input.prices.carValue(4), input.player.balance - actual.player.balance)
        assertEquals(MoneyMath.of(80_000), actual.player.balance)
        assertMoneyScale(actual.player.balance, actual.estate.carValue)
        assertEquals(3, input.estate.carLevel, "input snapshot must stay unchanged")
        assertEquals(MoneyMath.of(100_000), input.player.balance, "input snapshot must stay unchanged")
    }

    @Test
    fun `buy house raises level and debits exactly the target level price`() {
        val input = connected()

        val outcome = EstateTrade.apply(EstateTradeIntent.BuyLevelAsset(LevelAsset.HOUSE), input)
        val actual = outcome.session

        assertEquals(EstateTradeResult.Accepted, outcome.result)
        assertEquals(4, actual.estate.houseLevel)
        assertEquals(input.prices.houseValue(4), actual.estate.houseValue)
        assertEquals(input.prices.houseValue(4), input.player.balance - actual.player.balance)
        assertEquals(MoneyMath.of(90_000), actual.player.balance)
        assertMoneyScale(actual.player.balance, actual.estate.houseValue)
    }

    @Test
    fun `buy car from level 6 reaches top level 7 and debits exactly the level 7 price`() {
        val input = connected(carLevel = 6)

        val outcome = EstateTrade.apply(EstateTradeIntent.BuyLevelAsset(LevelAsset.CAR), input)
        val actual = outcome.session

        assertEquals(EstateTradeResult.Accepted, outcome.result)
        assertEquals(7, actual.estate.carLevel)
        assertEquals(input.prices.carValue(7), actual.estate.carValue)
        assertEquals(input.prices.carValue(7), input.player.balance - actual.player.balance)
        assertEquals(MoneyMath.of(65_000), actual.player.balance)
        assertMoneyScale(actual.player.balance, actual.estate.carValue)
        assertEquals(6, input.estate.carLevel, "input snapshot must stay unchanged")
        assertEquals(MoneyMath.of(30_000), input.estate.carValue, "input snapshot must stay unchanged")
    }

    @Test
    fun `buy house from level 6 reaches top level 7 and debits exactly the level 7 price`() {
        val input = connected(houseLevel = 6)

        val outcome = EstateTrade.apply(EstateTradeIntent.BuyLevelAsset(LevelAsset.HOUSE), input)
        val actual = outcome.session

        assertEquals(EstateTradeResult.Accepted, outcome.result)
        assertEquals(7, actual.estate.houseLevel)
        assertEquals(input.prices.houseValue(7), actual.estate.houseValue)
        assertEquals(input.prices.houseValue(7), input.player.balance - actual.player.balance)
        assertEquals(MoneyMath.of(82_500), actual.player.balance)
        assertMoneyScale(actual.player.balance, actual.estate.houseValue)
        assertEquals(6, input.estate.houseLevel, "input snapshot must stay unchanged")
        assertEquals(MoneyMath.of(15_000), input.estate.houseValue, "input snapshot must stay unchanged")
    }

    @Test
    fun `sell car credits input snapshot value and reprices to the lower level`() {
        val input = TestGameSessions.assembled()

        val outcome = EstateTrade.apply(EstateTradeIntent.SellLevelAsset(LevelAsset.CAR), input)
        val actual = outcome.session

        assertEquals(EstateTradeResult.Accepted, outcome.result)
        assertEquals(2, actual.estate.carLevel)
        assertEquals(input.estate.carValue, actual.player.balance - input.player.balance)
        assertEquals(MoneyMath.of(120_000), actual.player.balance)
        assertEquals(input.prices.carValue(2), actual.estate.carValue)
        assertMoneyScale(actual.player.balance, actual.estate.carValue)
    }

    @Test
    fun `sell house credits input snapshot value and reprices to the lower level`() {
        val input = TestGameSessions.assembled()

        val outcome = EstateTrade.apply(EstateTradeIntent.SellLevelAsset(LevelAsset.HOUSE), input)
        val actual = outcome.session

        assertEquals(EstateTradeResult.Accepted, outcome.result)
        assertEquals(2, actual.estate.houseLevel)
        assertEquals(input.estate.houseValue, actual.player.balance - input.player.balance)
        assertEquals(MoneyMath.of(110_000), actual.player.balance)
        assertEquals(input.prices.houseValue(2), actual.estate.houseValue)
        assertMoneyScale(actual.player.balance, actual.estate.houseValue)
    }

    // Покупка и продажа запасных активов

    @Test
    fun `buy oil increases stock by amount and debits world price times amount`() {
        val input = connected()
        val amount = 2.5

        val outcome = EstateTrade.apply(EstateTradeIntent.BuyStockAsset(StockAsset.OIL, amount), input)
        val actual = outcome.session

        assertEquals(EstateTradeResult.Accepted, outcome.result)
        assertEquals(input.estate.oil + amount, actual.estate.oil)
        assertEquals(
            MoneyMath.multiplyBy(input.world.globalOilPrice, BigDecimal.valueOf(amount)),
            input.player.balance - actual.player.balance,
        )
        assertEquals(BigDecimal("99937.50"), actual.player.balance)
        assertMoneyScale(actual.player.balance)
    }

    @Test
    fun `buy land increases stock by amount and debits world price times amount`() {
        val input = connected()
        val amount = 30.0

        val outcome = EstateTrade.apply(EstateTradeIntent.BuyStockAsset(StockAsset.LAND, amount), input)
        val actual = outcome.session

        assertEquals(EstateTradeResult.Accepted, outcome.result)
        assertEquals(input.estate.land + amount, actual.estate.land)
        assertEquals(
            MoneyMath.multiplyBy(input.world.landPrice, BigDecimal.valueOf(amount)),
            input.player.balance - actual.player.balance,
        )
        assertEquals(BigDecimal("92500.00"), actual.player.balance)
        assertMoneyScale(actual.player.balance)
    }

    @Test
    fun `sell oil decreases stock and credits world price times amount`() {
        val input = connected()
        val amount = 2.5

        val outcome = EstateTrade.apply(EstateTradeIntent.SellStockAsset(StockAsset.OIL, amount), input)
        val actual = outcome.session

        assertEquals(EstateTradeResult.Accepted, outcome.result)
        assertEquals(input.estate.oil - amount, actual.estate.oil)
        assertEquals(
            MoneyMath.multiplyBy(input.world.globalOilPrice, BigDecimal.valueOf(amount)),
            actual.player.balance - input.player.balance,
        )
        assertEquals(BigDecimal("100062.50"), actual.player.balance)
        assertMoneyScale(actual.player.balance)
    }

    @Test
    fun `sell land credits the current world price of the snapshot`() {
        val base = connected()
        val input = base.copy(
            world = base.world.withPriceRevision(
                landPrice = MoneyMath.of(400),
                oilPrice = base.world.globalOilPrice,
            ),
        )
        val amount = 10.0

        val outcome = EstateTrade.apply(EstateTradeIntent.SellStockAsset(StockAsset.LAND, amount), input)
        val actual = outcome.session

        assertEquals(EstateTradeResult.Accepted, outcome.result)
        assertEquals(input.estate.land - amount, actual.estate.land)
        assertEquals(MoneyMath.of(4_000), actual.player.balance - input.player.balance)
        assertEquals(BigDecimal("104000.00"), actual.player.balance)
    }

    @Test
    fun `fractional stock amount is rounded half up to money scale`() {
        val input = connected()
        val amount = 0.333

        val outcome = EstateTrade.apply(EstateTradeIntent.BuyStockAsset(StockAsset.OIL, amount), input)
        val actual = outcome.session

        assertEquals(EstateTradeResult.Accepted, outcome.result)
        assertEquals(BigDecimal("8.33"), input.player.balance - actual.player.balance)
        assertEquals(BigDecimal("99991.67"), actual.player.balance)
        assertMoneyScale(actual.player.balance)
    }

    // Границы истории цен

    // Ряды цен не меняются операциями, не меняющими цену
    // (`openspec/changes/add-price-history/specs/game/world/spec.md`).

    @Test
    fun `successful stock buy changes balance and stock but not price history or current prices`() {
        val input = connectedWithPriceHistory()
        val amount = 2.5

        StockAsset.entries.forEach { asset ->
            val outcome = EstateTrade.apply(EstateTradeIntent.BuyStockAsset(asset, amount), input)
            val actual = outcome.session

            assertEquals(EstateTradeResult.Accepted, outcome.result, "asset $asset")
            assertEquals(input.estate.stockOf(asset) + amount, actual.estate.stockOf(asset), "asset $asset")
            assertEquals(
                input.player.balance -
                    MoneyMath.multiplyBy(input.world.stockPrice(asset), BigDecimal.valueOf(amount)),
                actual.player.balance,
                "asset $asset",
            )
            assertEquals(input.world.landPriceHistory, actual.world.landPriceHistory, "asset $asset")
            assertEquals(input.world.oilPriceHistory, actual.world.oilPriceHistory, "asset $asset")
            assertEquals(input.world.landPrice, actual.world.landPrice, "asset $asset")
            assertEquals(input.world.globalOilPrice, actual.world.globalOilPrice, "asset $asset")
        }
    }

    @Test
    fun `rejected stock buy leaves the snapshot and price history untouched`() {
        val insufficientFunds = connectedWithPriceHistory(balance = BigDecimal("62.49"))
        val nonPositiveAmount = connectedWithPriceHistory()
        val cases = listOf(
            Triple(
                EstateTradeIntent.BuyStockAsset(StockAsset.OIL, 2.5),
                EstateTradeRejectionReason.INSUFFICIENT_FUNDS,
                insufficientFunds,
            ),
            Triple(
                EstateTradeIntent.BuyStockAsset(StockAsset.OIL, 0.0),
                EstateTradeRejectionReason.NON_POSITIVE_AMOUNT,
                nonPositiveAmount,
            ),
            Triple(
                EstateTradeIntent.BuyStockAsset(StockAsset.LAND, -1.0),
                EstateTradeRejectionReason.NON_POSITIVE_AMOUNT,
                nonPositiveAmount,
            ),
        )

        cases.forEach { (intent, reason, input) ->
            val outcome = EstateTrade.apply(intent, input)

            assertRejected(reason, outcome, input, "intent $intent")
            assertEquals(
                input.world.landPriceHistory,
                outcome.session.world.landPriceHistory,
                "intent $intent",
            )
            assertEquals(
                input.world.oilPriceHistory,
                outcome.session.world.oilPriceHistory,
                "intent $intent",
            )
            assertEquals(input.world.landPrice, outcome.session.world.landPrice, "intent $intent")
            assertEquals(input.world.globalOilPrice, outcome.session.world.globalOilPrice, "intent $intent")
        }
    }

    // Отказ при недостатке средств

    @Test
    fun `buy level asset below target price is rejected with insufficient funds`() {
        val input = connected(balance = BigDecimal("19999.99"))

        val outcome = EstateTrade.apply(EstateTradeIntent.BuyLevelAsset(LevelAsset.CAR), input)

        assertRejected(EstateTradeRejectionReason.INSUFFICIENT_FUNDS, outcome, input)
    }

    @Test
    fun `buy stock below trade price is rejected with insufficient funds`() {
        val input = connected(balance = BigDecimal("62.49"))

        val outcome = EstateTrade.apply(EstateTradeIntent.BuyStockAsset(StockAsset.OIL, 2.5), input)

        assertRejected(EstateTradeRejectionReason.INSUFFICIENT_FUNDS, outcome, input)
    }

    @Test
    fun `buy equal to balance is accepted and leaves zero balance`() {
        val levelInput = connected(balance = BigDecimal("20000.00"))
        val levelOutcome = EstateTrade.apply(
            EstateTradeIntent.BuyLevelAsset(LevelAsset.CAR),
            levelInput,
        )

        assertEquals(EstateTradeResult.Accepted, levelOutcome.result)
        assertEquals(BigDecimal("0.00"), levelOutcome.session.player.balance)
        assertEquals(4, levelOutcome.session.estate.carLevel)

        val stockInput = connected(balance = BigDecimal("62.50"))
        val stockOutcome = EstateTrade.apply(
            EstateTradeIntent.BuyStockAsset(StockAsset.OIL, 2.5),
            stockInput,
        )

        assertEquals(EstateTradeResult.Accepted, stockOutcome.result)
        assertEquals(BigDecimal("0.00"), stockOutcome.session.player.balance)
        assertEquals(202.5, stockOutcome.session.estate.oil)
    }

    // Отказ на границах уровней и запаса

    // Критерий диапазона [1..7] фиксируется литералами независимо от констант EstateTrade.

    @Test
    fun `buy at top level is rejected with level bounds before funds check`() {
        val cases = listOf(
            LevelAsset.CAR to connected(balance = MoneyMath.of(0), carLevel = 7),
            LevelAsset.HOUSE to connected(balance = MoneyMath.of(0), houseLevel = 7),
        )

        cases.forEach { (asset, input) ->
            val outcome = EstateTrade.apply(EstateTradeIntent.BuyLevelAsset(asset), input)

            assertRejected(EstateTradeRejectionReason.LEVEL_BOUNDS, outcome, input, "asset $asset")
        }
    }

    @Test
    fun `sell at bottom level is rejected with level bounds`() {
        val input = connected(carLevel = 1, houseLevel = 1)

        LevelAsset.entries.forEach { asset ->
            val outcome = EstateTrade.apply(EstateTradeIntent.SellLevelAsset(asset), input)

            assertRejected(EstateTradeRejectionReason.LEVEL_BOUNDS, outcome, input, "asset $asset")
        }
    }

    @Test
    fun `selling more than available stock is rejected with stock bounds`() {
        val cases = listOf(
            StockAsset.OIL to 200.5,
            StockAsset.LAND to 75.5,
        )

        cases.forEach { (asset, amount) ->
            val input = connected()
            val outcome = EstateTrade.apply(EstateTradeIntent.SellStockAsset(asset, amount), input)

            assertRejected(EstateTradeRejectionReason.STOCK_BOUNDS, outcome, input, "asset $asset")
        }
    }

    @Test
    fun `selling exactly available stock is accepted and leaves zero`() {
        val cases = listOf(
            Triple(StockAsset.OIL, 200.0, BigDecimal("105000.00")),
            Triple(StockAsset.LAND, 75.0, BigDecimal("118750.00")),
        )

        cases.forEach { (asset, amount, expectedBalance) ->
            val input = connected()

            val outcome = EstateTrade.apply(EstateTradeIntent.SellStockAsset(asset, amount), input)
            val actual = outcome.session

            assertEquals(EstateTradeResult.Accepted, outcome.result, "asset $asset")
            assertEquals(0.0, actual.estate.stockOf(asset), "asset $asset")
            assertEquals(expectedBalance, actual.player.balance, "asset $asset")
            assertMoneyScale(actual.player.balance)
        }
    }

    @Test
    fun `selling with zero stock is rejected with stock bounds`() {
        val input = connected(oil = 0.0, land = 0.0)

        StockAsset.entries.forEach { asset ->
            val outcome = EstateTrade.apply(EstateTradeIntent.SellStockAsset(asset, 1.0), input)

            assertRejected(EstateTradeRejectionReason.STOCK_BOUNDS, outcome, input, "asset $asset")
        }
    }

    // Отказ при неположительной величине

    @Test
    fun `non positive stock amount is rejected for buy and sell`() {
        val intents = buildList {
            StockAsset.entries.forEach { asset ->
                listOf(0.0, -1.0).forEach { amount ->
                    add(EstateTradeIntent.BuyStockAsset(asset, amount))
                    add(EstateTradeIntent.SellStockAsset(asset, amount))
                }
            }
        }

        intents.forEach { intent ->
            val input = connected()

            val outcome = EstateTrade.apply(intent, input)

            assertRejected(EstateTradeRejectionReason.NON_POSITIVE_AMOUNT, outcome, input, "intent $intent")
        }
    }

    // Детерминизм без источника случайности

    @Test
    fun `equal snapshots produce equal outcomes for the same intent`() {
        val intents = listOf(
            EstateTradeIntent.BuyLevelAsset(LevelAsset.CAR),
            EstateTradeIntent.SellLevelAsset(LevelAsset.HOUSE),
            EstateTradeIntent.BuyStockAsset(StockAsset.OIL, 2.5),
            EstateTradeIntent.SellStockAsset(StockAsset.LAND, 10.0),
        )

        intents.forEach { intent ->
            val first = connected()
            val second = connected()
            assertNotSame(first, second)
            assertEquals(first, second)

            val firstOutcome = EstateTrade.apply(intent, first)
            val secondOutcome = EstateTrade.apply(intent, second)

            assertEquals(EstateTradeResult.Accepted, firstOutcome.result, "intent $intent")
            assertEquals(firstOutcome, secondOutcome, "intent $intent")
        }
    }

    @Test
    fun `apply source does not create or accept a random source`() {
        val text = estateTradeSource().readText()

        assertFalse("RandomSource" in text, "EstateTrade must not create or accept RandomSource")
        assertFalse("ports.random" in text, "EstateTrade must not depend on ports.random")
    }

    // Инвариант связности стоимости с таблицей после пары сделок

    @Test
    fun `level value stays connected to the price table after buy and sell pairs`() {
        LevelAsset.entries.forEach { asset ->
            val buyThenSell = EstateTrade.apply(
                EstateTradeIntent.SellLevelAsset(asset),
                EstateTrade.apply(EstateTradeIntent.BuyLevelAsset(asset), connected()).session,
            ).session
            assertLevelValueMatchesTable(buyThenSell, asset)

            val sellThenBuy = EstateTrade.apply(
                EstateTradeIntent.BuyLevelAsset(asset),
                EstateTrade.apply(EstateTradeIntent.SellLevelAsset(asset), connected()).session,
            ).session
            assertLevelValueMatchesTable(sellThenBuy, asset)
        }
    }

    private fun assertLevelValueMatchesTable(session: GameSession, asset: LevelAsset) {
        when (asset) {
            LevelAsset.CAR -> assertEquals(
                session.prices.carValue(session.estate.carLevel),
                session.estate.carValue,
                "car value must stay connected to the price table",
            )

            LevelAsset.HOUSE -> assertEquals(
                session.prices.houseValue(session.estate.houseLevel),
                session.estate.houseValue,
                "house value must stay connected to the price table",
            )
        }
    }

    private fun assertRejected(
        reason: EstateTradeRejectionReason,
        outcome: EstateTradeOutcome,
        input: GameSession,
        message: String? = null,
    ) {
        assertEquals(EstateTradeResult.Rejected(reason), outcome.result, message)
        assertSame(input, outcome.session, message)
    }

    private fun assertMoneyScale(vararg values: BigDecimal) {
        values.forEach { value ->
            assertEquals(MoneyMath.MONEY_SCALE, value.scale(), "$value must have money scale")
        }
    }

    /**
     * Связная фикстура: стоимости уровней взяты из таблицы [GameSession.prices],
     * баланс и запасы — параметры теста.
     */
    private fun connected(
        balance: BigDecimal = MoneyMath.of(100_000),
        carLevel: Int = 3,
        houseLevel: Int = 3,
        oil: Double = 200.0,
        land: Double = 75.0,
    ): GameSession {
        val base = TestGameSessions.assembled()
        return base.copy(
            player = base.player.copy(balance = balance),
            estate = base.estate.copy(
                carLevel = carLevel,
                carValue = base.prices.carValue(carLevel),
                houseLevel = houseLevel,
                houseValue = base.prices.houseValue(houseLevel),
                oil = oil,
                land = land,
            ),
        )
    }

    /**
     * Связная фикстура с многозаписными рядами цен: текущие цены остаются стартовыми
     * (250 и 25), предыдущие записи отличны от последней. Замена последней записи или
     * дописывание записи торговым интентом становятся наблюдаемыми.
     */
    private fun connectedWithPriceHistory(
        balance: BigDecimal = MoneyMath.of(100_000),
        oil: Double = 200.0,
        land: Double = 75.0,
    ): GameSession {
        val base = connected(balance = balance, oil = oil, land = land)
        return base.copy(
            world = base.world
                .withNewMonthPrices(landPrice = MoneyMath.of(240), oilPrice = MoneyMath.of(24))
                .withNewMonthPrices(
                    landPrice = base.world.landPrice,
                    oilPrice = base.world.globalOilPrice,
                ),
        )
    }

    private fun Estate.stockOf(asset: StockAsset): Double =
        when (asset) {
            StockAsset.OIL -> oil
            StockAsset.LAND -> land
        }

    private fun World.stockPrice(asset: StockAsset): BigDecimal =
        when (asset) {
            StockAsset.OIL -> globalOilPrice
            StockAsset.LAND -> landPrice
        }

    /**
     * Корень модуля `core`: из Gradle рабочий каталог теста — каталог модуля, из IDE —
     * корень репозитория.
     */
    private fun estateTradeSource(): File {
        val root = listOf(File("").absoluteFile, File("core").absoluteFile)
            .firstOrNull { candidate -> File(candidate, "src/main/kotlin").isDirectory }
            ?: error("cannot locate core module root from ${File("").absolutePath}")

        return File(
            root,
            "src/main/kotlin/net/averkhoglyad/commersant/core/application/estate/EstateTrade.kt",
        )
    }
}
