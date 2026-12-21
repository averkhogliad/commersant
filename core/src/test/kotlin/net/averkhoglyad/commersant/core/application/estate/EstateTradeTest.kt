package net.averkhoglyad.commersant.core.application.estate

import net.averkhoglyad.commersant.core.domain.money.MoneyMath
import net.averkhoglyad.commersant.core.domain.session.AssetInsurance
import net.averkhoglyad.commersant.core.domain.session.AssetKeyCatalog
import net.averkhoglyad.commersant.core.domain.session.AssetOffer
import net.averkhoglyad.commersant.core.domain.session.AssetOffers
import net.averkhoglyad.commersant.core.domain.session.Estate
import net.averkhoglyad.commersant.core.domain.session.EstateTradeIntent
import net.averkhoglyad.commersant.core.domain.session.EstateTradeRejectionReason
import net.averkhoglyad.commersant.core.domain.session.EstateTradeResult
import net.averkhoglyad.commersant.core.domain.session.GameSession
import net.averkhoglyad.commersant.core.domain.session.LevelAsset
import net.averkhoglyad.commersant.core.domain.session.OwnedAsset
import net.averkhoglyad.commersant.core.domain.session.StockAsset
import net.averkhoglyad.commersant.core.domain.session.TestGameSessions
import net.averkhoglyad.commersant.core.domain.session.World
import net.averkhoglyad.commersant.core.ports.random.RandomSource
import net.averkhoglyad.commersant.core.ports.random.SeededRandomSource
import java.io.File
import java.math.BigDecimal
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotSame
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * Правила [EstateTrade.apply] по дельте
 * `openspec/changes/refactor-level-asset-vo/specs/game/estate-trade/spec.md`:
 * «Покупка актива по ключу предложения», «Отказ при недостатке средств на покупку по
 * ключу», «Проверки покупки актива по ключу предложения», «Страховка в операции
 * покупки», «Премия страховки», «Процент покрытия страховки», «Продажа актива по ключу
 * целиком», «Отказ на границах запаса», «Единый источник случайности и детерминизм»;
 * запасные сделки сохраняют прежние правила
 * (`openspec/changes/add-estate-trade/specs/game/estate-trade/spec.md`).
 *
 * Фикстура по умолчанию [connected] связна по стоимостям предложений
 * (`car.value == цена предложения car.key`); фикстура [TestGameSessions.assembled]
 * несвязна (D3 плана) — зачисление продажи на ней берётся из входного снимка.
 */
class EstateTradeTest {

    // Покупка уровневого актива: доступность и проверки

    @Test
    fun `every available offer of car and house is bought by key`() {
        val input = connected(balance = MoneyMath.of(1_000_000), carLevel = 0, houseLevel = 0)

        LevelAsset.entries.forEach { asset ->
            offersFor(input, asset).forEach { offer ->
                val random = FixedRandomSource(roll = 0.0)
                val outcome = EstateTrade.apply(
                    EstateTradeIntent.BuyLevelAsset(key = offer.key, insurance = false),
                    input,
                    random,
                )
                val actual = outcome.session

                assertEquals(
                    EstateTradeResult.Accepted,
                    outcome.result,
                    "asset $asset key ${offer.key}",
                )
                assertKeyAndValue(actual, asset, offer.key, offer.price)
                assertEquals(
                    input.player.balance.subtract(offer.price),
                    actual.player.balance,
                    "asset $asset key ${offer.key}",
                )
                assertMoneyScale(actual.player.balance, actual.estate.car.value, actual.estate.house.value)
                assertEquals(listOf("double"), random.calls, "asset $asset key ${offer.key}")
            }
        }
    }

    @Test
    fun `unknown key is rejected as unavailable without consuming random`() {
        val input = connected(balance = MoneyMath.of(1_000_000), carLevel = 3, houseLevel = 3)
        val unknownKeys = listOf("", "unknown", "car.unknown", "property.99")

        unknownKeys.forEach { key ->
            val random = FixedRandomSource(roll = 0.5)
            val outcome = EstateTrade.apply(
                EstateTradeIntent.BuyLevelAsset(key = key, insurance = true),
                input,
                random,
            )

            assertRejected(
                EstateTradeRejectionReason.LEVEL_UNAVAILABLE,
                outcome,
                input,
                "key '$key'",
            )
            assertEquals(emptyList(), random.calls, "key '$key'")
        }
    }

    @Test
    fun `key absent from asset offers is rejected as unavailable`() {
        val base = TestGameSessions.assembled()
        val offersWithoutLevelFive = base.assetOffers
            .withoutKey(LevelAsset.CAR, AssetKeyCatalog.carKey(5))
            .withoutKey(LevelAsset.HOUSE, AssetKeyCatalog.houseKey(5))
        val input = connected(
            balance = MoneyMath.of(1_000_000),
            carLevel = 3,
            houseLevel = 3,
            offers = offersWithoutLevelFive,
        )
        val unavailableKeys = listOf(
            AssetKeyCatalog.carKey(5),
            AssetKeyCatalog.houseKey(5),
        )

        unavailableKeys.forEach { key ->
            val random = FixedRandomSource(roll = 0.5)
            val outcome = EstateTrade.apply(
                EstateTradeIntent.BuyLevelAsset(key = key, insurance = true),
                input,
                random,
            )

            assertRejected(EstateTradeRejectionReason.LEVEL_UNAVAILABLE, outcome, input, "key $key")
            assertEquals(emptyList(), random.calls, "key $key")
        }
    }

    @Test
    fun `broken car offer flag rejects car only and house is not checked`() {
        val brokenAt5 = List(World.BROKEN_CAR_MODELS_COUNT) { index -> index == 5 }
        val input = connected(
            balance = MoneyMath.of(100_000),
            carLevel = 0,
            houseLevel = 0,
            brokenCarModels = brokenAt5,
        )

        val carRandom = FixedRandomSource(roll = 0.5)
        val carOutcome = EstateTrade.apply(
            EstateTradeIntent.BuyLevelAsset(key = AssetKeyCatalog.carKey(5), insurance = false),
            input,
            carRandom,
        )
        assertRejected(EstateTradeRejectionReason.BROKEN_CAR_MODEL, carOutcome, input)
        assertEquals(emptyList(), carRandom.calls)

        val houseRandom = FixedRandomSource(roll = 0.5)
        val houseOutcome = EstateTrade.apply(
            EstateTradeIntent.BuyLevelAsset(key = AssetKeyCatalog.houseKey(5), insurance = false),
            input,
            houseRandom,
        )
        assertEquals(EstateTradeResult.Accepted, houseOutcome.result)
        assertKeyAndValue(
            houseOutcome.session,
            LevelAsset.HOUSE,
            AssetKeyCatalog.houseKey(5),
            valueFor(input.assetOffers, LevelAsset.HOUSE, 5),
        )
        assertEquals(listOf("double"), houseRandom.calls)
    }

    @Test
    fun `broken model is checked by car offer flag rather than world index`() {
        val brokenWorld = List(World.BROKEN_CAR_MODELS_COUNT) { index -> index == 5 }
        val withBrokenWorld = connected(
            balance = MoneyMath.of(100_000),
            carLevel = 0,
            houseLevel = 0,
            brokenCarModels = brokenWorld,
        )
        val soundOffer = withBrokenWorld.copy(
            assetOffers = withBrokenWorld.assetOffers.copy(
                cars = withBrokenWorld.assetOffers.cars.map { offer ->
                    if (offer.key == AssetKeyCatalog.carKey(5)) offer.copy(brokenModel = false) else offer
                },
            ),
        )
        val acceptedOutcome = EstateTrade.apply(
            EstateTradeIntent.BuyLevelAsset(key = AssetKeyCatalog.carKey(5), insurance = false),
            soundOffer,
            FixedRandomSource(roll = 0.0),
        )
        assertEquals(EstateTradeResult.Accepted, acceptedOutcome.result)
        assertKeyAndValue(
            acceptedOutcome.session,
            LevelAsset.CAR,
            AssetKeyCatalog.carKey(5),
            valueFor(soundOffer.assetOffers, LevelAsset.CAR, 5),
        )

        val soundWorld = connected(balance = MoneyMath.of(100_000), carLevel = 0, houseLevel = 0)
        val brokenOffer = soundWorld.copy(
            assetOffers = soundWorld.assetOffers.copy(
                cars = soundWorld.assetOffers.cars.map { offer ->
                    if (offer.key == AssetKeyCatalog.carKey(5)) offer.copy(brokenModel = true) else offer
                },
            ),
        )
        val rejectedRandom = FixedRandomSource(roll = 0.5)
        val rejectedOutcome = EstateTrade.apply(
            EstateTradeIntent.BuyLevelAsset(key = AssetKeyCatalog.carKey(5), insurance = false),
            brokenOffer,
            rejectedRandom,
        )
        assertRejected(EstateTradeRejectionReason.BROKEN_CAR_MODEL, rejectedOutcome, brokenOffer)
        assertEquals(emptyList(), rejectedRandom.calls)
    }

    @Test
    fun `broken flag of another car offer does not block purchase`() {
        val brokenAt4 = List(World.BROKEN_CAR_MODELS_COUNT) { index -> index == 4 }
        val input = connected(balance = MoneyMath.of(100_000), carLevel = 0, brokenCarModels = brokenAt4)

        val random = FixedRandomSource(roll = 0.0)
        val outcome = EstateTrade.apply(
            EstateTradeIntent.BuyLevelAsset(key = AssetKeyCatalog.carKey(5), insurance = false),
            input,
            random,
        )

        assertEquals(EstateTradeResult.Accepted, outcome.result)
        assertKeyAndValue(
            outcome.session,
            LevelAsset.CAR,
            AssetKeyCatalog.carKey(5),
            valueFor(input.assetOffers, LevelAsset.CAR, 5),
        )
    }

    @Test
    fun `buy level asset requires strict excess of balance plus current value over target price`() {
        val equalityFromAbsent = connected(
            balance = MoneyMath.of(5_000),
            carLevel = 0,
            houseLevel = 0,
        )
        val equalityWithCurrent = connected(
            balance = MoneyMath.of(5_000),
            carLevel = 3,
            houseLevel = 3,
        )
        val equalitySameLevel = connected(
            balance = MoneyMath.of(0),
            carLevel = 3,
            houseLevel = 3,
        )
        val below = connected(balance = MoneyMath.of(BigDecimal("4999.99")), carLevel = 0)

        val cases = listOf(
            Triple(
                EstateTradeIntent.BuyLevelAsset(AssetKeyCatalog.carKey(1), false),
                equalityFromAbsent,
                "absent asset",
            ),
            Triple(
                EstateTradeIntent.BuyLevelAsset(AssetKeyCatalog.carKey(4), false),
                equalityWithCurrent,
                "with credit",
            ),
            Triple(
                EstateTradeIntent.BuyLevelAsset(AssetKeyCatalog.carKey(3), false),
                equalitySameLevel,
                "same key",
            ),
            Triple(
                EstateTradeIntent.BuyLevelAsset(AssetKeyCatalog.carKey(1), false),
                below,
                "below target",
            ),
        )

        cases.forEach { (intent, input, label) ->
            val random = FixedRandomSource(roll = 0.5)
            val outcome = EstateTrade.apply(intent, input, random)

            assertRejected(EstateTradeRejectionReason.INSUFFICIENT_FUNDS, outcome, input, label)
            assertEquals(emptyList(), random.calls, label)
        }
    }

    @Test
    fun `balance one cent above target price is accepted and leaves one cent`() {
        val input = connected(balance = MoneyMath.of(BigDecimal("5000.01")), carLevel = 0)

        val outcome = EstateTrade.apply(
            EstateTradeIntent.BuyLevelAsset(key = AssetKeyCatalog.carKey(1), insurance = false),
            input,
            FixedRandomSource(roll = 0.0),
        )

        assertEquals(EstateTradeResult.Accepted, outcome.result)
        assertEquals(BigDecimal("0.01"), outcome.session.player.balance)
        assertKeyAndValue(
            outcome.session,
            LevelAsset.CAR,
            AssetKeyCatalog.carKey(1),
            valueFor(input.assetOffers, LevelAsset.CAR, 1),
        )
    }

    @Test
    fun `check order reports unavailable key then broken car model before insufficient funds`() {
        val base = TestGameSessions.assembled()
        val offersWithoutCarLevelFive = base.assetOffers.withoutKey(
            LevelAsset.CAR,
            AssetKeyCatalog.carKey(5),
        )
        val brokenAt5 = List(World.BROKEN_CAR_MODELS_COUNT) { index -> index == 5 }

        val allThreeFail = connected(
            balance = MoneyMath.of(0),
            carLevel = 0,
            offers = offersWithoutCarLevelFive,
            brokenCarModels = brokenAt5,
        )
        val unavailableRandom = FixedRandomSource(roll = 0.5)
        assertRejected(
            EstateTradeRejectionReason.LEVEL_UNAVAILABLE,
            EstateTrade.apply(
                EstateTradeIntent.BuyLevelAsset(AssetKeyCatalog.carKey(5), false),
                allThreeFail,
                unavailableRandom,
            ),
            allThreeFail,
            "unavailable key with broken model and no funds",
        )
        assertEquals(emptyList(), unavailableRandom.calls)

        val availableBrokenNoFunds = connected(
            balance = MoneyMath.of(0),
            carLevel = 0,
            brokenCarModels = brokenAt5,
        )
        val brokenRandom = FixedRandomSource(roll = 0.5)
        assertRejected(
            EstateTradeRejectionReason.BROKEN_CAR_MODEL,
            EstateTrade.apply(
                EstateTradeIntent.BuyLevelAsset(AssetKeyCatalog.carKey(5), false),
                availableBrokenNoFunds,
                brokenRandom,
            ),
            availableBrokenNoFunds,
            "available key with broken model and no funds",
        )
        assertEquals(emptyList(), brokenRandom.calls)

        val houseBrokenNoFunds = connected(
            balance = MoneyMath.of(0),
            houseLevel = 0,
            brokenCarModels = brokenAt5,
        )
        val fundsRandom = FixedRandomSource(roll = 0.5)
        assertRejected(
            EstateTradeRejectionReason.INSUFFICIENT_FUNDS,
            EstateTrade.apply(
                EstateTradeIntent.BuyLevelAsset(AssetKeyCatalog.houseKey(5), false),
                houseBrokenNoFunds,
                fundsRandom,
            ),
            houseBrokenNoFunds,
            "house ignores broken car model and fails by funds",
        )
        assertEquals(emptyList(), fundsRandom.calls)
    }

    // Покупка уровневого актива: зачёт стоимости и арифметика

    @Test
    fun `buy car upgrading level credits current value and debits target price`() {
        val input = connected(balance = MoneyMath.of(100_000), carLevel = 3, houseLevel = 3)
        val targetPrice = valueFor(input.assetOffers, LevelAsset.CAR, 5)
        val random = FixedRandomSource(roll = 0.5)

        val outcome = EstateTrade.apply(
            EstateTradeIntent.BuyLevelAsset(key = AssetKeyCatalog.carKey(5), insurance = false),
            input,
            random,
        )
        val actual = outcome.session

        assertEquals(EstateTradeResult.Accepted, outcome.result)
        assertKeyAndValue(actual, LevelAsset.CAR, AssetKeyCatalog.carKey(5), targetPrice)
        assertEquals(
            input.player.balance + input.estate.car.value - targetPrice,
            actual.player.balance,
        )
        assertEquals(MoneyMath.of(90_000), actual.player.balance)
        assertMoneyScale(actual.player.balance, actual.estate.car.value)
        assertEquals(AssetInsurance(insured = false, coveragePercent = 92), actual.estate.car.insurance)
        assertEquals(input.estate.house.insurance, actual.estate.house.insurance)
        assertEquals(AssetKeyCatalog.carKey(3), input.estate.car.key, "input snapshot must stay unchanged")
        assertEquals(MoneyMath.of(100_000), input.player.balance, "input snapshot must stay unchanged")
        assertEquals(listOf("double"), random.calls)
    }

    @Test
    fun `buy house upgrading level credits current value and debits target price`() {
        val input = connected(balance = MoneyMath.of(100_000), houseLevel = 3)
        val targetPrice = valueFor(input.assetOffers, LevelAsset.HOUSE, 5)

        val outcome = EstateTrade.apply(
            EstateTradeIntent.BuyLevelAsset(key = AssetKeyCatalog.houseKey(5), insurance = false),
            input,
            FixedRandomSource(roll = 0.0),
        )
        val actual = outcome.session

        assertEquals(EstateTradeResult.Accepted, outcome.result)
        assertKeyAndValue(actual, LevelAsset.HOUSE, AssetKeyCatalog.houseKey(5), targetPrice)
        assertEquals(MoneyMath.of(95_000), actual.player.balance)
        assertEquals(AssetInsurance(insured = false, coveragePercent = 80), actual.estate.house.insurance)
        assertEquals(input.estate.car.insurance, actual.estate.car.insurance)
        assertMoneyScale(actual.player.balance, actual.estate.house.value)
    }

    @Test
    fun `buy at same level has zero net balance change and overwrites coverage percent`() {
        val input = connected(
            balance = MoneyMath.of(100_000),
            carLevel = 3,
            carInsurance = AssetInsurance(insured = true, coveragePercent = 50),
            houseInsurance = AssetInsurance(insured = true, coveragePercent = 66),
        )

        val outcome = EstateTrade.apply(
            EstateTradeIntent.BuyLevelAsset(key = AssetKeyCatalog.carKey(3), insurance = false),
            input,
            FixedRandomSource(roll = 0.0),
        )
        val actual = outcome.session

        assertEquals(EstateTradeResult.Accepted, outcome.result)
        assertEquals(input.player.balance, actual.player.balance)
        assertKeyAndValue(
            actual,
            LevelAsset.CAR,
            AssetKeyCatalog.carKey(3),
            valueFor(input.assetOffers, LevelAsset.CAR, 3),
        )
        assertEquals(AssetInsurance(insured = false, coveragePercent = 80), actual.estate.car.insurance)
        assertEquals(input.estate.house.insurance, actual.estate.house.insurance)
    }

    @Test
    fun `buy at lower level credits positive difference and sets target level and value`() {
        val input = connected(balance = MoneyMath.of(100_000), carLevel = 5, houseLevel = 5)
        val targetPrice = valueFor(input.assetOffers, LevelAsset.CAR, 2)

        val outcome = EstateTrade.apply(
            EstateTradeIntent.BuyLevelAsset(key = AssetKeyCatalog.carKey(2), insurance = false),
            input,
            FixedRandomSource(roll = 0.0),
        )
        val actual = outcome.session

        assertEquals(EstateTradeResult.Accepted, outcome.result)
        assertKeyAndValue(actual, LevelAsset.CAR, AssetKeyCatalog.carKey(2), targetPrice)
        assertEquals(
            input.player.balance + input.estate.car.value - targetPrice,
            actual.player.balance,
        )
        assertEquals(MoneyMath.of(115_000), actual.player.balance)
        assertMoneyScale(actual.player.balance, actual.estate.car.value)
    }

    @Test
    fun `buy level asset arithmetic keeps money scale two with cent prices`() {
        val base = TestGameSessions.assembled()
        val centOffers = base.assetOffers.copy(
            cars = base.assetOffers.cars.mapIndexed { index, offer ->
                offer.copy(
                    price = MoneyMath.of(
                        BigDecimal("1000.00").add(
                            BigDecimal("100.33").multiply(BigDecimal.valueOf((index + 1).toLong())),
                        ),
                    ),
                )
            },
        )
        val input = connected(
            balance = MoneyMath.of(BigDecimal("5000.55")),
            carLevel = 3,
            offers = centOffers,
        )

        val outcome = EstateTrade.apply(
            EstateTradeIntent.BuyLevelAsset(key = AssetKeyCatalog.carKey(5), insurance = false),
            input,
            FixedRandomSource(roll = 0.0),
        )
        val actual = outcome.session

        assertEquals(EstateTradeResult.Accepted, outcome.result)
        assertEquals(BigDecimal("4799.89"), actual.player.balance)
        assertEquals(BigDecimal("1501.65"), actual.estate.car.value)
        assertEquals(AssetKeyCatalog.carKey(5), actual.estate.car.key)
        assertMoneyScale(actual.player.balance, actual.estate.car.value)
    }

    // Страховка в операции покупки: премия и процент

    @Test
    fun `insurance accepted sets flag debits normalized premium and updates coverage percent`() {
        val input = connected(
            balance = MoneyMath.of(25_000),
            carLevel = 0,
            houseLevel = 0,
            houseInsurance = AssetInsurance(insured = true, coveragePercent = 66),
        )
        val random = FixedRandomSource(roll = 0.5)

        val outcome = EstateTrade.apply(
            EstateTradeIntent.BuyLevelAsset(key = AssetKeyCatalog.carKey(4), insurance = true),
            input,
            random,
        )
        val actual = outcome.session

        assertEquals(EstateTradeResult.Accepted, outcome.result)
        assertKeyAndValue(
            actual,
            LevelAsset.CAR,
            AssetKeyCatalog.carKey(4),
            valueFor(input.assetOffers, LevelAsset.CAR, 4),
        )
        assertEquals(AssetInsurance(insured = true, coveragePercent = 92), actual.estate.car.insurance)
        assertEquals(input.estate.house.insurance, actual.estate.house.insurance)
        assertEquals(BigDecimal("500.00"), actual.player.balance)
        assertMoneyScale(actual.player.balance, actual.estate.car.value)
        assertEquals(listOf("double"), random.calls)
    }

    @Test
    fun `insurance declined sets flag false does not debit premium and still overwrites percent`() {
        val input = connected(
            balance = MoneyMath.of(25_000),
            carLevel = 0,
            houseLevel = 0,
            carInsurance = AssetInsurance(insured = true, coveragePercent = 50),
            houseInsurance = AssetInsurance(insured = true, coveragePercent = 66),
        )
        val random = FixedRandomSource(roll = 0.5)

        val outcome = EstateTrade.apply(
            EstateTradeIntent.BuyLevelAsset(key = AssetKeyCatalog.carKey(4), insurance = false),
            input,
            random,
        )
        val actual = outcome.session

        assertEquals(EstateTradeResult.Accepted, outcome.result)
        assertKeyAndValue(
            actual,
            LevelAsset.CAR,
            AssetKeyCatalog.carKey(4),
            valueFor(input.assetOffers, LevelAsset.CAR, 4),
        )
        assertEquals(AssetInsurance(insured = false, coveragePercent = 92), actual.estate.car.insurance)
        assertEquals(input.estate.house.insurance, actual.estate.house.insurance)
        assertEquals(BigDecimal("5000.00"), actual.player.balance)
        assertMoneyScale(actual.player.balance)
        assertEquals(listOf("double"), random.calls)
    }

    @Test
    fun `insurance accepted without funds check allows negative balance`() {
        val input = connected(
            balance = MoneyMath.of(BigDecimal("20000.01")),
            carLevel = 0,
            houseLevel = 0,
        )

        val outcome = EstateTrade.apply(
            EstateTradeIntent.BuyLevelAsset(key = AssetKeyCatalog.carKey(4), insurance = true),
            input,
            FixedRandomSource(roll = 0.5),
        )
        val actual = outcome.session

        assertEquals(EstateTradeResult.Accepted, outcome.result)
        assertEquals(BigDecimal("-4499.99"), actual.player.balance)
        assertTrue(actual.player.balance < BigDecimal.ZERO)
        assertMoneyScale(actual.player.balance)
        assertEquals(AssetInsurance(insured = true, coveragePercent = 92), actual.estate.car.insurance)
    }

    @Test
    fun `premium is normalized half up to scale two`() {
        val base = TestGameSessions.assembled()
        val oddOffers = base.assetOffers.copy(
            cars = base.assetOffers.cars.mapIndexed { index, offer ->
                if (index == 1) offer.copy(price = MoneyMath.of(BigDecimal("12345.67"))) else offer
            },
        )
        val input = connected(
            balance = MoneyMath.of(20_000),
            carLevel = 0,
            houseLevel = 0,
            offers = oddOffers,
        )

        val outcome = EstateTrade.apply(
            EstateTradeIntent.BuyLevelAsset(key = AssetKeyCatalog.carKey(2), insurance = true),
            input,
            FixedRandomSource(roll = 0.5),
        )
        val actual = outcome.session

        assertEquals(EstateTradeResult.Accepted, outcome.result)
        // exactPremium = 12345.67 / 4 × 0.5 + 12345.67 / 10 = 2777.77575 -> 2777.78 HALF_UP
        assertEquals(BigDecimal("4876.55"), actual.player.balance)
        assertEquals(AssetInsurance(insured = true, coveragePercent = 92), actual.estate.car.insurance)
        assertMoneyScale(actual.player.balance, actual.estate.car.value)
    }

    @Test
    fun `premium and coverage percent follow formulas on boundary rolls`() {
        val input = connected(
            balance = MoneyMath.of(100_000),
            carLevel = 0,
            houseLevel = 0,
        )
        val targetPrice = valueFor(input.assetOffers, LevelAsset.CAR, 4)
        val cases = listOf(
            Triple(0.0, BigDecimal("2000.00"), 80),
            Triple(0.25, BigDecimal("3250.00"), 86),
            Triple(0.5, BigDecimal("4500.00"), 92),
            Triple(Math.nextDown(1.0), BigDecimal("7000.00"), 104),
        )

        cases.forEach { (roll, expectedPremium, expectedPercent) ->
            val random = FixedRandomSource(roll)
            val outcome = EstateTrade.apply(
                EstateTradeIntent.BuyLevelAsset(key = AssetKeyCatalog.carKey(4), insurance = true),
                input,
                random,
            )
            val actual = outcome.session
            val baseBalance = input.player.balance - targetPrice

            assertEquals(EstateTradeResult.Accepted, outcome.result, "roll $roll")
            assertEquals(
                baseBalance.subtract(expectedPremium),
                actual.player.balance,
                "roll $roll",
            )
            assertEquals(
                expectedPercent,
                actual.estate.car.insurance.coveragePercent,
                "roll $roll",
            )
            assertTrue(
                actual.estate.car.insurance.coveragePercent in 80..104,
                "roll $roll coverage must stay in 80..104",
            )
            assertMoneyScale(actual.player.balance)
            assertEquals(listOf("double"), random.calls, "roll $roll")
        }
    }

    @Test
    fun `coverage percent is not distorted by rounded premium at upper roll boundary`() {
        val input = connected(
            balance = MoneyMath.of(25_000),
            carLevel = 0,
            houseLevel = 0,
        )

        val outcome = EstateTrade.apply(
            EstateTradeIntent.BuyLevelAsset(key = AssetKeyCatalog.houseKey(4), insurance = true),
            input,
            FixedRandomSource(roll = Math.nextDown(1.0)),
        )
        val actual = outcome.session
        val targetPrice = valueFor(input.assetOffers, LevelAsset.HOUSE, 4)

        // Rounded premium for 10000.00 at R -> 1 is 3500.00 (would give 105%), while the
        // exact expression gives 104.999... and must truncate to 104.
        assertEquals(BigDecimal("3500.00"), input.player.balance + input.estate.house.value - targetPrice - actual.player.balance)
        assertEquals(104, actual.estate.house.insurance.coveragePercent)
        assertTrue(actual.estate.house.insurance.coveragePercent <= 104)
    }

    @Test
    fun `successful purchase consumes exactly one random real with and without insurance`() {
        listOf(true, false).forEach { insurance ->
            val input = connected(balance = MoneyMath.of(25_000), carLevel = 0)
            val random = FixedRandomSource(roll = 0.5)

            val outcome = EstateTrade.apply(
                EstateTradeIntent.BuyLevelAsset(key = AssetKeyCatalog.carKey(4), insurance = insurance),
                input,
                random,
            )

            assertEquals(EstateTradeResult.Accepted, outcome.result, "insurance $insurance")
            assertEquals(listOf("double"), random.calls, "insurance $insurance")
        }
    }

    // Детерминизм и единый источник случайности

    @Test
    fun `equal snapshots and equal random state produce equal purchase outcomes`() {
        val intent = EstateTradeIntent.BuyLevelAsset(key = AssetKeyCatalog.carKey(5), insurance = true)
        val first = connected(balance = MoneyMath.of(60_000), carLevel = 2)
        val second = connected(balance = MoneyMath.of(60_000), carLevel = 2)
        assertNotSame(first, second)
        assertEquals(first, second)
        val firstRandom = RecordingRandomSource(seed = 123)
        val secondRandom = RecordingRandomSource(seed = 123)

        val firstOutcome = EstateTrade.apply(intent, first, firstRandom)
        val secondOutcome = EstateTrade.apply(intent, second, secondRandom)

        assertEquals(EstateTradeResult.Accepted, firstOutcome.result)
        assertEquals(firstOutcome, secondOutcome)
        assertEquals(listOf("double"), firstRandom.calls)
        assertEquals(firstRandom.calls, secondRandom.calls)
        assertEquals(firstOutcome.session.estate.car.insurance, secondOutcome.session.estate.car.insurance)
    }

    @Test
    fun `stock trades and sale do not consume random and do not shift next purchase roll`() {
        val firstRandom = RecordingRandomSource(seed = 7)
        val secondRandom = RecordingRandomSource(seed = 7)
        val firstInput = connected(balance = MoneyMath.of(100_000))
        val secondInput = connected(balance = MoneyMath.of(100_000))

        assertEquals(
            EstateTradeResult.Accepted,
            EstateTrade.apply(EstateTradeIntent.BuyStockAsset(StockAsset.OIL, 2.5), firstInput, firstRandom).result,
        )
        assertEquals(
            EstateTradeResult.Accepted,
            EstateTrade.apply(EstateTradeIntent.SellStockAsset(StockAsset.LAND, 10.0), firstInput, firstRandom).result,
        )
        assertEquals(
            EstateTradeResult.Rejected(EstateTradeRejectionReason.STOCK_BOUNDS),
            EstateTrade.apply(EstateTradeIntent.SellStockAsset(StockAsset.LAND, 1_000.0), firstInput, firstRandom).result,
        )
        assertEquals(
            EstateTradeResult.Accepted,
            EstateTrade.apply(EstateTradeIntent.SellLevelAsset(LevelAsset.CAR), firstInput, firstRandom).result,
        )
        assertEquals(emptyList(), firstRandom.calls)

        val purchase = EstateTradeIntent.BuyLevelAsset(key = AssetKeyCatalog.houseKey(5), insurance = true)
        val firstPurchase = EstateTrade.apply(purchase, firstInput, firstRandom)
        val secondPurchase = EstateTrade.apply(purchase, secondInput, secondRandom)

        assertEquals(EstateTradeResult.Accepted, firstPurchase.result)
        assertEquals(EstateTradeResult.Accepted, secondPurchase.result)
        assertEquals(listOf("double"), firstRandom.calls)
        assertEquals(secondRandom.calls, firstRandom.calls)
        assertEquals(
            secondPurchase.session.estate.house.insurance,
            firstPurchase.session.estate.house.insurance,
        )
    }

    @Test
    fun `rejected level purchase uses no random and following purchase gets same roll`() {
        val rejectedRandom = FixedRandomSource(roll = 0.5)
        val input = connected(balance = MoneyMath.of(0), carLevel = 0)

        EstateTrade.apply(
            EstateTradeIntent.BuyLevelAsset(key = AssetKeyCatalog.carKey(4), insurance = true),
            input,
            rejectedRandom,
        )
        assertEquals(emptyList(), rejectedRandom.calls)

        val firstRandom = RecordingRandomSource(seed = 42)
        val secondRandom = RecordingRandomSource(seed = 42)
        val funded = connected(balance = MoneyMath.of(50_000), carLevel = 0)

        EstateTrade.apply(
            EstateTradeIntent.BuyLevelAsset(key = AssetKeyCatalog.carKey(4), insurance = true),
            input,
            firstRandom,
        )
        val withRejection = EstateTrade.apply(
            EstateTradeIntent.BuyLevelAsset(key = AssetKeyCatalog.carKey(4), insurance = true),
            funded,
            firstRandom,
        )
        val withoutRejection = EstateTrade.apply(
            EstateTradeIntent.BuyLevelAsset(key = AssetKeyCatalog.carKey(4), insurance = true),
            funded,
            secondRandom,
        )

        assertEquals(EstateTradeResult.Accepted, withRejection.result)
        assertEquals(withoutRejection, withRejection)
        assertEquals(listOf("double"), firstRandom.calls)
        assertEquals(secondRandom.calls, firstRandom.calls)
    }

    @Test
    fun `apply does not create its own random source`() {
        val text = estateTradeSource().readText()

        assertFalse("SeededRandomSource" in text, "EstateTrade must not create SeededRandomSource")
        assertFalse("Random(" in text, "EstateTrade must not create a random generator")
    }

    // Запасные активы (негативный скоуп: поведение и детерминизм не меняются)

    @Test
    fun `buy oil increases stock by amount and debits world price times amount`() {
        val input = connected()
        val amount = 2.5

        val outcome = EstateTrade.apply(
            EstateTradeIntent.BuyStockAsset(StockAsset.OIL, amount),
            input,
            ForbiddenRandomSource(),
        )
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

        val outcome = EstateTrade.apply(
            EstateTradeIntent.BuyStockAsset(StockAsset.LAND, amount),
            input,
            ForbiddenRandomSource(),
        )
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

        val outcome = EstateTrade.apply(
            EstateTradeIntent.SellStockAsset(StockAsset.OIL, amount),
            input,
            ForbiddenRandomSource(),
        )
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

        val outcome = EstateTrade.apply(
            EstateTradeIntent.SellStockAsset(StockAsset.LAND, amount),
            input,
            ForbiddenRandomSource(),
        )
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

        val outcome = EstateTrade.apply(
            EstateTradeIntent.BuyStockAsset(StockAsset.OIL, amount),
            input,
            ForbiddenRandomSource(),
        )
        val actual = outcome.session

        assertEquals(EstateTradeResult.Accepted, outcome.result)
        assertEquals(BigDecimal("8.33"), input.player.balance - actual.player.balance)
        assertEquals(BigDecimal("99991.67"), actual.player.balance)
        assertMoneyScale(actual.player.balance)
    }

    // Границы истории цен (запасные сделки)

    @Test
    fun `successful stock buy changes balance and stock but not price history or current prices`() {
        val input = connectedWithPriceHistory()
        val amount = 2.5

        StockAsset.entries.forEach { asset ->
            val outcome = EstateTrade.apply(
                EstateTradeIntent.BuyStockAsset(asset, amount),
                input,
                ForbiddenRandomSource(),
            )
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
            val outcome = EstateTrade.apply(intent, input, ForbiddenRandomSource())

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

    // Отказ при недостатке средств (запасные сделки)

    @Test
    fun `buy stock below trade price is rejected with insufficient funds`() {
        val input = connected(balance = BigDecimal("62.49"))

        val outcome = EstateTrade.apply(
            EstateTradeIntent.BuyStockAsset(StockAsset.OIL, 2.5),
            input,
            ForbiddenRandomSource(),
        )

        assertRejected(EstateTradeRejectionReason.INSUFFICIENT_FUNDS, outcome, input)
    }

    @Test
    fun `buy stock equal to balance is accepted and leaves zero balance`() {
        val stockInput = connected(balance = BigDecimal("62.50"))
        val stockOutcome = EstateTrade.apply(
            EstateTradeIntent.BuyStockAsset(StockAsset.OIL, 2.5),
            stockInput,
            ForbiddenRandomSource(),
        )

        assertEquals(EstateTradeResult.Accepted, stockOutcome.result)
        assertEquals(BigDecimal("0.00"), stockOutcome.session.player.balance)
        assertEquals(202.5, stockOutcome.session.estate.oil)
    }

    // Продажа уровневого актива целиком и отказ на границах запаса

    @Test
    fun `sell car liquidates whole asset crediting current value and zeroing level and value`() {
        val input = connected(
            balance = MoneyMath.of(100_000),
            carLevel = 3,
            houseLevel = 5,
            carInsurance = AssetInsurance(insured = true, coveragePercent = 66),
            houseInsurance = AssetInsurance(insured = true, coveragePercent = 77),
        )
        val balanceBefore = input.player.balance
        val carValueBefore = input.estate.car.value

        val outcome = EstateTrade.apply(
            EstateTradeIntent.SellLevelAsset(LevelAsset.CAR),
            input,
            ForbiddenRandomSource(),
        )
        val actual = outcome.session

        assertEquals(EstateTradeResult.Accepted, outcome.result)
        assertEquals(balanceBefore.add(carValueBefore), actual.player.balance)
        assertMoneyScale(actual.player.balance, actual.estate.car.value)
        assertEquals(null, actual.estate.car.key)
        assertEquals(MoneyMath.of(0), actual.estate.car.value)
        assertEquals(input.estate.house.key, actual.estate.house.key)
        assertEquals(input.estate.house.value, actual.estate.house.value)
        assertEquals(input.estate.car.insurance, actual.estate.car.insurance)
        assertEquals(input.estate.house.insurance, actual.estate.house.insurance)
        assertEquals(input.estate.oil, actual.estate.oil)
        assertEquals(input.estate.land, actual.estate.land)
        assertEquals(AssetKeyCatalog.carKey(3), input.estate.car.key, "input snapshot must stay unchanged")
        assertEquals(carValueBefore, input.estate.car.value, "input snapshot must stay unchanged")
        assertEquals(balanceBefore, input.player.balance, "input snapshot must stay unchanged")
    }

    @Test
    fun `sell house from level one liquidates whole asset crediting current value and zeroing fields`() {
        val input = connected(
            balance = MoneyMath.of(100_000),
            carLevel = 4,
            houseLevel = 1,
            carInsurance = AssetInsurance(insured = true, coveragePercent = 55),
            houseInsurance = AssetInsurance(insured = true, coveragePercent = 88),
        )
        val balanceBefore = input.player.balance
        val houseValueBefore = input.estate.house.value

        val outcome = EstateTrade.apply(
            EstateTradeIntent.SellLevelAsset(LevelAsset.HOUSE),
            input,
            ForbiddenRandomSource(),
        )
        val actual = outcome.session

        assertEquals(EstateTradeResult.Accepted, outcome.result)
        assertEquals(balanceBefore.add(houseValueBefore), actual.player.balance)
        assertMoneyScale(actual.player.balance, actual.estate.house.value)
        assertEquals(null, actual.estate.house.key)
        assertEquals(MoneyMath.of(0), actual.estate.house.value)
        assertEquals(input.estate.car.key, actual.estate.car.key)
        assertEquals(input.estate.car.value, actual.estate.car.value)
        assertEquals(input.estate.car.insurance, actual.estate.car.insurance)
        assertEquals(input.estate.house.insurance, actual.estate.house.insurance)
        assertEquals(input.estate.oil, actual.estate.oil)
        assertEquals(input.estate.land, actual.estate.land)
        assertEquals(AssetKeyCatalog.houseKey(1), input.estate.house.key, "input snapshot must stay unchanged")
        assertEquals(houseValueBefore, input.estate.house.value, "input snapshot must stay unchanged")
        assertEquals(balanceBefore, input.player.balance, "input snapshot must stay unchanged")
    }

    @Test
    fun `sell absent asset is rejected with asset absent and snapshot identity`() {
        val cases = listOf(
            LevelAsset.CAR to connected(carLevel = 0, houseLevel = 3),
            LevelAsset.HOUSE to connected(carLevel = 3, houseLevel = 0),
        )

        cases.forEach { (asset, input) ->
            val random = RecordingRandomSource(seed = 7)
            val outcome = EstateTrade.apply(
                EstateTradeIntent.SellLevelAsset(asset),
                input,
                random,
            )

            assertRejected(EstateTradeRejectionReason.ASSET_ABSENT, outcome, input, "asset $asset")
            assertEquals(emptyList(), random.calls, "asset $asset")
        }
    }

    @Test
    fun `sell credits current snapshot value even when detached from price table`() {
        val base = TestGameSessions.assembled()
        val input = base.copy(
            player = base.player.copy(balance = MoneyMath.of(1_000)),
            estate = base.estate.copy(
                car = base.estate.car.copy(
                    key = AssetKeyCatalog.carKey(5),
                    value = MoneyMath.of(BigDecimal("12345.67")),
                    insurance = AssetInsurance(insured = true, coveragePercent = 90),
                ),
            ),
        )

        val outcome = EstateTrade.apply(
            EstateTradeIntent.SellLevelAsset(LevelAsset.CAR),
            input,
            ForbiddenRandomSource(),
        )
        val actual = outcome.session

        assertEquals(EstateTradeResult.Accepted, outcome.result)
        assertEquals(BigDecimal("13345.67"), actual.player.balance)
        assertMoneyScale(actual.player.balance)
        assertEquals(null, actual.estate.car.key)
        assertEquals(MoneyMath.of(0), actual.estate.car.value)
        assertEquals(input.estate.car.insurance, actual.estate.car.insurance)
    }

    @Test
    fun `selling more than available stock is rejected with stock bounds`() {
        val cases = listOf(
            StockAsset.OIL to 200.5,
            StockAsset.LAND to 75.5,
        )

        cases.forEach { (asset, amount) ->
            val input = connected()
            val outcome = EstateTrade.apply(
                EstateTradeIntent.SellStockAsset(asset, amount),
                input,
                ForbiddenRandomSource(),
            )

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

            val outcome = EstateTrade.apply(
                EstateTradeIntent.SellStockAsset(asset, amount),
                input,
                ForbiddenRandomSource(),
            )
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
            val outcome = EstateTrade.apply(
                EstateTradeIntent.SellStockAsset(asset, 1.0),
                input,
                ForbiddenRandomSource(),
            )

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

            val outcome = EstateTrade.apply(intent, input, ForbiddenRandomSource())

            assertRejected(EstateTradeRejectionReason.NON_POSITIVE_AMOUNT, outcome, input, "intent $intent")
        }
    }

    @Test
    fun `nan stock buy amount is rejected as non positive and leaves input snapshot unchanged`() {
        StockAsset.entries.forEach { asset ->
            val input = connected()
            val expected = connected()
            assertNotSame(input, expected)
            assertEquals(expected, input)

            val outcome = EstateTrade.apply(
                EstateTradeIntent.BuyStockAsset(asset, Double.NaN),
                input,
                ForbiddenRandomSource(),
            )

            assertRejected(
                EstateTradeRejectionReason.NON_POSITIVE_AMOUNT,
                outcome,
                input,
                "asset $asset",
            )
            assertEquals(expected.player.balance, outcome.session.player.balance, "asset $asset")
            assertEquals(expected.estate.oil, outcome.session.estate.oil, "asset $asset")
            assertEquals(expected.estate.land, outcome.session.estate.land, "asset $asset")
            assertEquals(expected, outcome.session, "asset $asset")
            assertEquals(expected, input, "asset $asset input snapshot must stay unchanged")
        }
    }

    // Детерминизм

    @Test
    fun `equal snapshots produce equal outcomes for the same intent and random state`() {
        val intents = listOf(
            EstateTradeIntent.BuyLevelAsset(key = AssetKeyCatalog.carKey(5), insurance = true),
            EstateTradeIntent.SellLevelAsset(LevelAsset.HOUSE),
            EstateTradeIntent.BuyStockAsset(StockAsset.OIL, 2.5),
            EstateTradeIntent.SellStockAsset(StockAsset.LAND, 10.0),
        )

        intents.forEach { intent ->
            val first = connected()
            val second = connected()
            assertNotSame(first, second)
            assertEquals(first, second)
            val firstRandom = RecordingRandomSource(seed = 7)
            val secondRandom = RecordingRandomSource(seed = 7)

            val firstOutcome = EstateTrade.apply(intent, first, firstRandom)
            val secondOutcome = EstateTrade.apply(intent, second, secondRandom)

            assertEquals(EstateTradeResult.Accepted, firstOutcome.result, "intent $intent")
            assertEquals(firstOutcome, secondOutcome, "intent $intent")
            assertEquals(firstRandom.calls, secondRandom.calls, "intent $intent")
            if (intent is EstateTradeIntent.BuyLevelAsset) {
                assertEquals(listOf("double"), firstRandom.calls, "intent $intent")
            } else {
                assertEquals(emptyList(), firstRandom.calls, "intent $intent")
            }
        }
    }

    @Test
    fun `sell liquidates asset and next purchase starts from absent key`() {
        LevelAsset.entries.forEach { asset ->
            val afterBuy = EstateTrade.apply(
                EstateTradeIntent.BuyLevelAsset(key = assetKey(asset, 4), insurance = false),
                connected(),
                FixedRandomSource(roll = 0.0),
            )
            assertEquals(EstateTradeResult.Accepted, afterBuy.result, "asset $asset")
            assertOwnedValueMatchesOffers(afterBuy.session, asset)

            val afterSell = EstateTrade.apply(
                EstateTradeIntent.SellLevelAsset(asset),
                afterBuy.session,
                ForbiddenRandomSource(),
            )
            assertEquals(EstateTradeResult.Accepted, afterSell.result, "asset $asset")
            assertKeyAndValue(afterSell.session, asset, null, MoneyMath.of(0))
            assertMoneyScale(
                afterSell.session.player.balance,
                afterSell.session.estate.car.value,
                afterSell.session.estate.house.value,
            )

            val afterBuyAgain = EstateTrade.apply(
                EstateTradeIntent.BuyLevelAsset(key = assetKey(asset, 4), insurance = false),
                afterSell.session,
                FixedRandomSource(roll = 0.0),
            )
            assertEquals(EstateTradeResult.Accepted, afterBuyAgain.result, "asset $asset")
            assertKeyAndValue(
                afterBuyAgain.session,
                asset,
                assetKey(asset, 4),
                valueFor(afterBuyAgain.session.assetOffers, asset, 4),
            )
            assertOwnedValueMatchesOffers(afterBuyAgain.session, asset)
        }
    }

    private fun assertKeyAndValue(
        session: GameSession,
        asset: LevelAsset,
        expectedKey: String?,
        expectedValue: BigDecimal,
    ) {
        val owned = when (asset) {
            LevelAsset.CAR -> session.estate.car
            LevelAsset.HOUSE -> session.estate.house
        }
        assertEquals(expectedKey, owned.key, "${asset.name.lowercase()} key")
        assertEquals(expectedValue, owned.value, "${asset.name.lowercase()} value")
    }

    private fun assertOwnedValueMatchesOffers(session: GameSession, asset: LevelAsset) {
        val owned = when (asset) {
            LevelAsset.CAR -> session.estate.car
            LevelAsset.HOUSE -> session.estate.house
        }
        val key = owned.key
        if (key == null) {
            assertEquals(MoneyMath.of(0), owned.value, "${asset.name.lowercase()} absent value")
            return
        }
        val offer = offersFor(session, asset).single { offer -> offer.key == key }
        assertEquals(
            offer.price,
            owned.value,
            "${asset.name.lowercase()} value must stay connected to the asset offers",
        )
    }

    private fun offersFor(session: GameSession, asset: LevelAsset): List<AssetOffer> =
        when (asset) {
            LevelAsset.CAR -> session.assetOffers.cars
            LevelAsset.HOUSE -> session.assetOffers.houses
        }

    private fun assetKey(asset: LevelAsset, level: Int): String =
        when (asset) {
            LevelAsset.CAR -> AssetKeyCatalog.carKey(level)
            LevelAsset.HOUSE -> AssetKeyCatalog.houseKey(level)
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
     * Связная фикстура: стоимости уровней взяты из предложений [offers] (по умолчанию —
     * предложения [TestGameSessions.assembled]), баланс, уровни и страховка — параметры
     * теста; уровень 0 получает стоимость 0.
     */
    private fun connected(
        balance: BigDecimal = MoneyMath.of(100_000),
        carLevel: Int = 3,
        houseLevel: Int = 3,
        oil: Double = 200.0,
        land: Double = 75.0,
        offers: AssetOffers = TestGameSessions.assembled().assetOffers,
        brokenCarModels: List<Boolean> = List(World.BROKEN_CAR_MODELS_COUNT) { false },
        carInsurance: AssetInsurance = AssetInsurance(insured = false, coveragePercent = 75),
        houseInsurance: AssetInsurance = AssetInsurance(insured = false, coveragePercent = 75),
    ): GameSession {
        val base = TestGameSessions.assembled()
        return base.copy(
            world = base.world.copy(brokenCarModels = brokenCarModels),
            player = base.player.copy(balance = balance),
            estate = base.estate.copy(
                car = ownedAsset(offers, LevelAsset.CAR, carLevel, carInsurance),
                house = ownedAsset(offers, LevelAsset.HOUSE, houseLevel, houseInsurance),
                oil = oil,
                land = land,
            ),
            assetOffers = offers.withBrokenCarModels(brokenCarModels),
        )
    }

    private fun ownedAsset(
        offers: AssetOffers,
        asset: LevelAsset,
        level: Int,
        insurance: AssetInsurance,
    ): OwnedAsset {
        if (level == 0) {
            return OwnedAsset(key = null, value = MoneyMath.of(0), insurance = insurance)
        }
        return OwnedAsset(
            key = assetKey(asset, level),
            value = valueFor(offers, asset, level),
            insurance = insurance,
        )
    }

    private fun valueFor(offers: AssetOffers, asset: LevelAsset, level: Int): BigDecimal {
        if (level == 0) {
            return MoneyMath.of(0)
        }
        val assetOffers = when (asset) {
            LevelAsset.CAR -> offers.cars
            LevelAsset.HOUSE -> offers.houses
        }
        return assetOffers.single { offer -> offer.key == assetKey(asset, level) }.price
    }

    private fun AssetOffers.withoutKey(asset: LevelAsset, key: String): AssetOffers =
        when (asset) {
            LevelAsset.CAR -> copy(cars = cars.filterNot { offer -> offer.key == key })
            LevelAsset.HOUSE -> copy(houses = houses.filterNot { offer -> offer.key == key })
        }

    private fun AssetOffers.withBrokenCarModels(brokenCarModels: List<Boolean>): AssetOffers =
        copy(
            cars = cars.map { offer ->
                offer.copy(brokenModel = brokenCarModels[AssetKeyCatalog.carLevel(offer.key)])
            },
        )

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

/** Источник случайности с фиксированным `RandomReal` и журналом обращений. */
private class FixedRandomSource(private val roll: Double) : RandomSource {

    val calls = mutableListOf<String>()

    override fun nextInt(fromInclusive: Int, untilExclusive: Int): Int =
        error("nextInt must not be called by level purchase")

    override fun nextDouble(): Double {
        calls += "double"
        return roll
    }
}

/** Источник случайности, запрещающий любые розыгрыши. */
private class ForbiddenRandomSource : RandomSource {

    override fun nextInt(fromInclusive: Int, untilExclusive: Int): Int =
        error("random source must not be consumed")

    override fun nextDouble(): Double =
        error("random source must not be consumed")
}

/** Источник случайности с фиксированным сидом и журналом обращений. */
private class RecordingRandomSource(seed: Long) : RandomSource {

    private val delegate = SeededRandomSource(seed)

    val calls = mutableListOf<String>()

    override fun nextInt(fromInclusive: Int, untilExclusive: Int): Int {
        calls += "int($fromInclusive,$untilExclusive)"
        return delegate.nextInt(fromInclusive, untilExclusive)
    }

    override fun nextDouble(): Double {
        calls += "double"
        return delegate.nextDouble()
    }
}
