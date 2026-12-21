package net.averkhoglyad.commersant.core.application.month

import net.averkhoglyad.commersant.core.application.estate.EstateTrade
import net.averkhoglyad.commersant.core.domain.event.BankUpdate
import net.averkhoglyad.commersant.core.domain.event.MoneyDelta
import net.averkhoglyad.commersant.core.domain.event.MonthClosed
import net.averkhoglyad.commersant.core.domain.event.PriceAsset
import net.averkhoglyad.commersant.core.domain.event.PriceUpdate
import net.averkhoglyad.commersant.core.domain.event.TaxKind
import net.averkhoglyad.commersant.core.domain.money.MoneyMath
import net.averkhoglyad.commersant.core.domain.session.AssetInsurance
import net.averkhoglyad.commersant.core.domain.session.AssetKeyCatalog
import net.averkhoglyad.commersant.core.domain.session.Estate
import net.averkhoglyad.commersant.core.domain.session.EstateTradeIntent
import net.averkhoglyad.commersant.core.domain.session.EstateTradeResult
import net.averkhoglyad.commersant.core.domain.session.GameSession
import net.averkhoglyad.commersant.core.domain.session.LevelAsset
import net.averkhoglyad.commersant.core.domain.session.OwnedAsset
import net.averkhoglyad.commersant.core.domain.session.TestGameSessions
import net.averkhoglyad.commersant.core.ports.random.RandomSource
import net.averkhoglyad.commersant.core.ports.random.SeededRandomSource
import java.math.BigDecimal
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

private val MAY_31 = LocalDate.of(1999, 5, 31)
private val JUNE_1 = LocalDate.of(1999, 6, 1)

/**
 * Источник случайности закрытия мая без условных ветвей: три начисления, отопление,
 * `R1`/`R2` долговой пары блока 5, `R1`/`R2` кредитной пары и порог 6c `0.75`
 * (пересчёта цен нет). Ровно девять розыгрышей; [calls] фиксирует фактический порядок
 * обращений, [remaining] — неопрошенный хвост.
 */
private class EstateRecordingRandomSource : RandomSource {

    private val intQueue = ArrayDeque(listOf(1, 2, 3))
    private val doubleQueue = ArrayDeque(listOf(0.5, 0.0, 0.0, 0.0, 0.0, 0.75))

    /** Журнал фактических обращений в порядке вызова: `int(from,until)` и `double`. */
    val calls = mutableListOf<String>()

    /** Число неопрошенных розыгрышей; ненулевое значение означает нехватку обращений. */
    val remaining: Int get() = intQueue.size + doubleQueue.size

    override fun nextInt(fromInclusive: Int, untilExclusive: Int): Int {
        calls += "int($fromInclusive,$untilExclusive)"
        val value = intQueue.removeFirstOrNull()
            ?: error("unexpected nextInt($fromInclusive, $untilExclusive): no scripted values left")
        check(value in fromInclusive until untilExclusive) {
            "scripted value $value is out of requested range [$fromInclusive, $untilExclusive)"
        }
        return value
    }

    override fun nextDouble(): Double {
        calls += "double"
        return doubleQueue.removeFirstOrNull()
            ?: error("unexpected nextDouble(): no scripted values left")
    }
}

/** Канонический журнал девяти розыгрышей мая без условных ветвей (`MonthDrawOrderTest`). */
private val MAY_NINE_DRAW_ORDER = listOf(
    "int(1,100001)",
    "int(1,100001)",
    "int(1,100001)",
    "double",
    "double",
    "double",
    "double",
    "double",
    "double",
)

/**
 * Источник с фиксированным сидом, журналирующий фактические обращения: доказывает
 * неизменность порядка и числа розыгрышей закрытия на фиксированном сиде.
 */
private class SeededRecordingRandomSource(seed: Long) : RandomSource {

    private val delegate = SeededRandomSource(seed)

    /** Журнал фактических обращений в порядке вызова: `int(from,until)` и `double`. */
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

/** Источник-заглушка сделки: записывает значения `nextDouble` и запрещает `nextInt`. */
private class SingleRollRandomSource(private val roll: Double) : RandomSource {

    val rolls = mutableListOf<Double>()

    override fun nextInt(fromInclusive: Int, untilExclusive: Int): Int =
        error("unexpected nextInt($fromInclusive, $untilExclusive)")

    override fun nextDouble(): Double {
        rolls += roll
        return roll
    }
}

/**
 * Сборная сессия закрытия мая с заданным имуществом; прочие поля — фикстура.
 * Заметность `340` даёт ставку блока 5 равной `37` — clamp 6a не потребляется,
 * поэтому скрипт закрытия мая без условных ветвей — ровно девять розыгрышей.
 */
private fun maySessionWithEstate(estate: Estate): GameSession {
    val base = TestGameSessions.assembled(date = MAY_31)
    return base.copy(
        player = base.player.copy(notability = 340.0),
        estate = estate,
    )
}

private fun closeMay(session: GameSession, random: RandomSource): MonthCloseResult =
    MonthClose.close(
        session = session,
        previousDate = MAY_31,
        nextDate = JUNE_1,
        random = random,
    )

private fun ownedAsset(
    key: String?,
    value: String,
    insurance: AssetInsurance,
): OwnedAsset = OwnedAsset(key = key, value = BigDecimal(value), insurance = insurance)

private fun ownedEstate(
    carKey: String?,
    carValue: String,
    carInsurance: AssetInsurance,
    houseKey: String?,
    houseValue: String,
    houseInsurance: AssetInsurance,
    oil: Double = 200.0,
    land: Double = 75.0,
): Estate = Estate(
    car = ownedAsset(key = carKey, value = carValue, insurance = carInsurance),
    house = ownedAsset(key = houseKey, value = houseValue, insurance = houseInsurance),
    oil = oil,
    land = land,
)

private val ABSENT_CAR: OwnedAsset = ownedAsset(
    key = null,
    value = "0.00",
    insurance = AssetInsurance(insured = false, coveragePercent = 50),
)

private val ABSENT_HOUSE: OwnedAsset = ownedAsset(
    key = null,
    value = "0.00",
    insurance = AssetInsurance(insured = false, coveragePercent = 104),
)

/**
 * Раздел состояния имущества в payload `MonthClosed` (дельта `game/month`:
 * «Структурированный payload без текстов», «Раздел состояния имущества в payload»).
 *
 * Доказывается: раздел равен имуществу входного снимка и снимка результата, передаёт
 * ключи (или отсутствие), стоимости и страховку без наименований и не расходует
 * розыгрышей месяца.
 */
class MonthCloseEstatePayloadTest {

    @Test
    fun `month closed estate equals session and result snapshot estate`() {
        val estate = ownedEstate(
            carKey = AssetKeyCatalog.carKey(7),
            carValue = "99999.00",
            carInsurance = AssetInsurance(insured = true, coveragePercent = 85),
            houseKey = AssetKeyCatalog.houseKey(2),
            houseValue = "12345.67",
            houseInsurance = AssetInsurance(insured = false, coveragePercent = 60),
            oil = 299.0,
            land = 50.0,
        )
        val random = EstateRecordingRandomSource()

        val result = closeMay(maySessionWithEstate(estate), random)

        assertEquals(estate, result.event.estate)
        assertEquals(result.session.estate, result.event.estate)
        assertEquals(AssetKeyCatalog.carKey(7), result.event.estate.car.key)
        assertEquals(BigDecimal("99999.00"), result.event.estate.car.value)
        assertEquals(AssetKeyCatalog.houseKey(2), result.event.estate.house.key)
        assertEquals(BigDecimal("12345.67"), result.event.estate.house.value)
        assertEquals(299.0, result.event.estate.oil)
        assertEquals(50.0, result.event.estate.land)
        assertEquals(
            listOf(TaxKind.INCOME, TaxKind.HOUSE, TaxKind.LAND),
            result.event.taxes.map { charge -> charge.kind },
        )
        assertEquals(0, random.remaining)
    }

    @Test
    fun `boundary estate with absent assets and insurance bounds is passed fully into payload`() {
        val boundary = Estate(
            car = ABSENT_CAR,
            house = ABSENT_HOUSE,
            oil = 0.0,
            land = 0.0,
        )
        val random = EstateRecordingRandomSource()

        val result = closeMay(maySessionWithEstate(boundary), random)

        assertEquals(boundary, result.event.estate)
        assertNull(result.event.estate.car.key)
        assertEquals(BigDecimal("0.00"), result.event.estate.car.value)
        assertEquals(MoneyMath.MONEY_SCALE, result.event.estate.car.value.scale())
        assertNull(result.event.estate.house.key)
        assertEquals(BigDecimal("0.00"), result.event.estate.house.value)
        assertEquals(MoneyMath.MONEY_SCALE, result.event.estate.house.value.scale())
        assertEquals(0.0, result.event.estate.oil)
        assertEquals(0.0, result.event.estate.land)
        assertEquals(boundary, result.session.estate)
        assertEquals(0, random.remaining)
    }

    @Test
    fun `estate section consumes no random draws of the month`() {
        val first = EstateRecordingRandomSource()
        val second = EstateRecordingRandomSource()

        closeMay(
            maySessionWithEstate(
                Estate(car = ABSENT_CAR, house = ABSENT_HOUSE, oil = 0.0, land = 0.0),
            ),
            first,
        )
        closeMay(
            maySessionWithEstate(
                ownedEstate(
                    carKey = AssetKeyCatalog.carKey(7),
                    carValue = "99999.00",
                    carInsurance = AssetInsurance(insured = true, coveragePercent = 85),
                    houseKey = AssetKeyCatalog.houseKey(2),
                    houseValue = "12345.67",
                    houseInsurance = AssetInsurance(insured = false, coveragePercent = 60),
                    oil = 299.0,
                    land = 50.0,
                ),
            ),
            second,
        )

        assertEquals(MAY_NINE_DRAW_ORDER, first.calls)
        assertEquals(first.calls, second.calls)
        assertEquals(0, first.remaining)
        assertEquals(0, second.remaining)
    }

    @Test
    fun `absent car key and insurance fields are passed into the payload`() {
        val estate = ownedEstate(
            carKey = null,
            carValue = "0.00",
            carInsurance = AssetInsurance(insured = true, coveragePercent = 104),
            houseKey = AssetKeyCatalog.houseKey(11),
            houseValue = "99999.00",
            houseInsurance = AssetInsurance(insured = true, coveragePercent = 80),
            oil = 150.0,
            land = 99.0,
        )
        val random = EstateRecordingRandomSource()

        val result = closeMay(maySessionWithEstate(estate), random)

        assertEquals(estate, result.event.estate)
        assertEquals(result.session.estate, result.event.estate)
        assertNull(result.event.estate.car.key)
        assertEquals(BigDecimal("0.00"), result.event.estate.car.value)
        assertEquals(AssetInsurance(insured = true, coveragePercent = 104), result.event.estate.car.insurance)
        assertEquals(AssetKeyCatalog.houseKey(11), result.event.estate.house.key)
        assertEquals(BigDecimal("99999.00"), result.event.estate.house.value)
        assertEquals(AssetInsurance(insured = true, coveragePercent = 80), result.event.estate.house.insurance)
        assertEquals(150.0, result.event.estate.oil)
        assertEquals(99.0, result.event.estate.land)
        assertEquals(MAY_NINE_DRAW_ORDER, random.calls)
        assertEquals(0, random.remaining)
    }

    @Test
    fun `month closed estate payload carries catalog keys without display names or texts`() {
        val estate = ownedEstate(
            carKey = AssetKeyCatalog.carKey(2),
            carValue = "17419.00",
            carInsurance = AssetInsurance(insured = true, coveragePercent = 85),
            houseKey = AssetKeyCatalog.houseKey(4),
            houseValue = "1325539.00",
            houseInsurance = AssetInsurance(insured = false, coveragePercent = 60),
        )
        val result = closeMay(maySessionWithEstate(estate), EstateRecordingRandomSource())

        assertEquals(AssetKeyCatalog.carKey(2), result.event.estate.car.key)
        assertEquals(AssetKeyCatalog.houseKey(4), result.event.estate.house.key)
        assertEquals(
            listOf("key"),
            OwnedAsset::class.java.declaredFields
                .filter { field -> field.type == String::class.java }
                .map { field -> field.name },
        )
        assertTrue(
            Estate::class.java.declaredFields.none { field -> field.type == String::class.java },
            "Estate must not carry text fields",
        )
        assertTrue(
            MonthClosed::class.java.declaredFields.none { field -> field.type == String::class.java },
            "MonthClosed must not carry text fields",
        )
    }

    @Test
    fun `trades in the month reach the payload without changing month draws or formulas`() {
        val original = maySessionWithEstate(
            ownedEstate(
                carKey = AssetKeyCatalog.carKey(3),
                carValue = "20000.00",
                carInsurance = AssetInsurance(insured = false, coveragePercent = 75),
                houseKey = AssetKeyCatalog.houseKey(3),
                houseValue = "10000.00",
                houseInsurance = AssetInsurance(insured = false, coveragePercent = 75),
            ),
        )
        val buyRandom = SingleRollRandomSource(roll = 0.5)
        val bought = EstateTrade.apply(
            EstateTradeIntent.BuyLevelAsset(
                key = AssetKeyCatalog.houseKey(5),
                insurance = true,
            ),
            original,
            buyRandom,
        )
        assertEquals(EstateTradeResult.Accepted, bought.result)
        assertEquals(listOf(0.5), buyRandom.rolls)
        val sellRandom = SingleRollRandomSource(roll = 0.5)
        val sold = EstateTrade.apply(
            EstateTradeIntent.SellLevelAsset(LevelAsset.CAR),
            bought.session,
            sellRandom,
        )
        assertEquals(EstateTradeResult.Accepted, sold.result)
        assertEquals(emptyList(), sellRandom.rolls)
        val traded = sold.session

        val baselineRandom = EstateRecordingRandomSource()
        val baseline = closeMay(original, baselineRandom)
        val tradedRandom = EstateRecordingRandomSource()
        val result = closeMay(traded, tradedRandom)

        // Сделки месяца отражены в payload: покупка дома со страховкой и продажа авто целиком.
        assertEquals(traded.estate, result.event.estate)
        assertEquals(result.session.estate, result.event.estate)
        assertNull(result.event.estate.car.key)
        assertEquals(BigDecimal("0.00"), result.event.estate.car.value)
        assertEquals(AssetInsurance(insured = false, coveragePercent = 75), result.event.estate.car.insurance)
        assertEquals(AssetKeyCatalog.houseKey(5), result.event.estate.house.key)
        assertEquals(BigDecimal("12500.00"), result.event.estate.house.value)
        assertEquals(AssetInsurance(insured = true, coveragePercent = 92), result.event.estate.house.insurance)

        // Закрытие месяца не добавляет розыгрышей из-за имущества: журнал прежний.
        assertEquals(MAY_NINE_DRAW_ORDER, tradedRandom.calls)
        assertEquals(MAY_NINE_DRAW_ORDER, baselineRandom.calls)
        assertEquals(tradedRandom.calls, baselineRandom.calls)
        assertEquals(0, tradedRandom.remaining)
        assertEquals(0, baselineRandom.remaining)

        // Формулы, начисления, цены и банк не зависят от имущества месяца.
        assertEquals(baseline.event.closedMonth, result.event.closedMonth)
        assertEquals(baseline.event.taxes, result.event.taxes)
        assertEquals(baseline.event.priceUpdates, result.event.priceUpdates)
        assertEquals(baseline.event.bankUpdate, result.event.bankUpdate)
        assertEquals(baseline.event.payoutReport, result.event.payoutReport)
        assertEquals(baseline.session.world, result.session.world)
    }

    @Test
    fun `fixed seed month close without trades keeps charges prices bank sums and draw order`() {
        val base = maySessionWithEstate(
            ownedEstate(
                carKey = AssetKeyCatalog.carKey(3),
                carValue = "20000.00",
                carInsurance = AssetInsurance(insured = false, coveragePercent = 75),
                houseKey = AssetKeyCatalog.houseKey(3),
                houseValue = "10000.00",
                houseInsurance = AssetInsurance(insured = false, coveragePercent = 75),
            ),
        )
        val session = base.copy(
            bank = base.bank.copy(
                depositsTotal = BigDecimal("1000.00"),
                loansTotal = BigDecimal("500.00"),
                deposits = base.bank.deposits.toMutableList().also { it[0] = BigDecimal("1000.00") },
                loans = base.bank.loans.toMutableList().also { it[0] = BigDecimal("500.00") },
                depositRates = base.bank.depositRates.toMutableList().also { it[0] = 10.0 },
                loanRates = base.bank.loanRates.toMutableList().also { it[0] = 20.0 },
            ),
        )
        val random = SeededRecordingRandomSource(seed = 42)

        val result = closeMay(session, random)

        assertEquals(session.estate, result.event.estate)
        assertEquals(result.session.estate, result.event.estate)
        assertEquals(
            listOf(
                "int(1,100001)",
                "int(1,100001)",
                "int(1,100001)",
                "double",
                "double",
                "double",
                "double",
                "double",
                "int(0,9)",
                "double",
                "int(0,120)",
                "int(0,200)",
                "int(0,12)",
                "int(0,20)",
                "int(0,20)",
            ),
            random.calls,
        )
        assertEquals(
            listOf(
                TaxKind.INCOME to BigDecimal("83.34"),
                TaxKind.HOUSE to BigDecimal("894.41"),
                TaxKind.LAND to BigDecimal("799.42"),
            ),
            result.event.taxes.map { charge -> charge.kind to charge.amount },
        )
        assertEquals(
            listOf(
                PriceUpdate(
                    asset = PriceAsset.LAND,
                    previous = BigDecimal("250.00"),
                    current = BigDecimal("226.00"),
                ),
                PriceUpdate(
                    asset = PriceAsset.OIL,
                    previous = BigDecimal("25.00"),
                    current = BigDecimal("29.00"),
                ),
            ),
            result.event.priceUpdates,
        )
        assertEquals(BigDecimal("226.00"), result.session.world.landPrice)
        assertEquals(BigDecimal("29.00"), result.session.world.globalOilPrice)
        assertEquals(BigDecimal("12.34"), result.session.world.heatingOilCost)
        assertEquals(68, result.session.world.creditInterest)
        assertEquals(33, result.session.world.debtInterest)
        assertEquals(
            BankUpdate(
                deposits = MoneyDelta(BigDecimal("1000.00"), BigDecimal("1100.00")),
                loans = MoneyDelta(BigDecimal("500.00"), BigDecimal("600.00")),
            ),
            result.event.bankUpdate,
        )
        assertEquals(BigDecimal("1100.00"), result.session.bank.depositsTotal)
        assertEquals(BigDecimal("600.00"), result.session.bank.loansTotal)
        assertEquals(BigDecimal("98222.83"), result.session.player.balance)
    }
}
