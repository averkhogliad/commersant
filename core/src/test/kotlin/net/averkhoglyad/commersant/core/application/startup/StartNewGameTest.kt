package net.averkhoglyad.commersant.core.application.startup

import net.averkhoglyad.commersant.core.domain.money.MoneyMath
import net.averkhoglyad.commersant.core.domain.session.AssetInsurance
import net.averkhoglyad.commersant.core.domain.session.AssetKeyCatalog
import net.averkhoglyad.commersant.core.domain.session.BankState
import net.averkhoglyad.commersant.core.domain.session.Estate
import net.averkhoglyad.commersant.core.domain.session.GameSession
import net.averkhoglyad.commersant.core.domain.session.MonthlyStructures
import net.averkhoglyad.commersant.core.domain.session.OwnedAsset
import net.averkhoglyad.commersant.core.domain.session.Player
import net.averkhoglyad.commersant.core.domain.session.PlayerName
import net.averkhoglyad.commersant.core.domain.session.World
import net.averkhoglyad.commersant.core.ports.random.RandomSource
import net.averkhoglyad.commersant.core.ports.random.SeededRandomSource
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class StartNewGameTest {

    @Test
    fun `initialises world parameters within reference ranges`() {
        val world = newSession(seed = 42).world

        assertInRange(world.houseTaxMultiplier, 0.07, 0.21)
        assertInRange(world.landTaxMultiplier, 0.01, 0.07)
        assertInRange(world.landPrice, 200, 399)
        assertInRange(world.globalOilPrice, 20, 39)
        assertEquals(World.BROKEN_CAR_MODELS_COUNT, world.brokenCarModels.size)
        assertTrue(world.brokenCarModels.none { it })
    }

    @Test
    fun `initialises global parameters within reference ranges`() {
        val world = newSession(seed = 42).world

        assertInRange(world.incomeTaxRate, 1.0, 3.0)
        assertInRange(world.creditInterest.toDouble(), 8.0, 17.0)
        assertInRange(world.debtInterest.toDouble(), 8.0, 17.0)
        assertInRange(world.carPayoutRoll.toDouble(), 50.0, 99.0)
        assertInRange(world.insurancePercent.toDouble(), 50.0, 99.0)
    }

    @Test
    fun `draws unrelated global parameters by separate source calls`() {
        val session = startNewGame("Игрок", StartGameConfig(), SeparateDrawsRandomSource(seed = 42))
        val world = session.world

        assertEquals(8, world.creditInterest)
        assertEquals(9, world.debtInterest)
        assertEquals(50, world.carPayoutRoll)
        assertEquals(51, world.insurancePercent)
        assertEquals(52.0, session.estate.land)
        assertEquals(AssetInsurance(insured = false, coveragePercent = 50), session.estate.car.insurance)
        assertEquals(AssetInsurance(insured = false, coveragePercent = 51), session.estate.house.insurance)
    }

    @Test
    fun `fills estate insurance from world with false flags and no extra draws`() {
        val random = RecordingRandomSource(seed = 42)
        val session = startNewGame("Игрок", StartGameConfig(), random)
        val estate = session.estate
        val world = session.world

        assertFalse(estate.car.insurance.insured)
        assertFalse(estate.house.insurance.insured)
        assertEquals(world.carPayoutRoll, estate.car.insurance.coveragePercent)
        assertEquals(world.insurancePercent, estate.house.insurance.coveragePercent)
        assertEquals(AssetInsurance(insured = false, coveragePercent = 98), estate.car.insurance)
        assertEquals(AssetInsurance(insured = false, coveragePercent = 97), estate.house.insurance)
        assertEquals(START_INT_DRAWS, random.intCalls.size)
        assertEquals(START_DOUBLE_DRAWS, random.doubleCalls)
    }

    @Test
    fun `draws estate levels as one to seven and maps them to catalog keys in unchanged start order`() {
        val random = RecordingRandomSource(seed = 42)
        val session = startNewGame("Игрок", StartGameConfig(), random)

        // Порядок стартовых nextInt: мир 4, истории цен 24, глобальные параметры 5,
        // имущество и баланс 5 (земля, нефть, баланс, авто, дом), паспорт 2.
        assertEquals(0 to 7, random.intCalls[36])
        assertEquals(0 to 7, random.intCalls[37])
        assertEquals(AssetKeyCatalog.carKey(random.intResults[36] + 1), session.estate.car.key)
        assertEquals(AssetKeyCatalog.houseKey(random.intResults[37] + 1), session.estate.house.key)
    }

    @Test
    fun `keeps reference estate keys values insurance and random stream continuation for fixed seed`() {
        val random = SeededRandomSource(seed = 42)
        val session = startNewGame("Игрок", StartGameConfig(), random)
        val estate = session.estate

        assertEquals(AssetKeyCatalog.carKey(2), estate.car.key)
        assertEquals(MoneyMath.of(17_419), estate.car.value)
        assertEquals(AssetKeyCatalog.houseKey(4), estate.house.key)
        assertEquals(MoneyMath.of(1_325_539), estate.house.value)
        assertEquals(AssetInsurance(insured = false, coveragePercent = 98), estate.car.insurance)
        assertEquals(AssetInsurance(insured = false, coveragePercent = 97), estate.house.insurance)
        assertEquals(MoneyMath.MONEY_SCALE, estate.car.value.scale())
        assertEquals(MoneyMath.MONEY_SCALE, estate.house.value.scale())

        // Продолжение того же источника после стартовых 40 целочисленных и 50 дробных
        // розыгрышей: значения совпадают с эталонной последовательностью без смещения.
        assertEquals(88, random.nextInt(fromInclusive = 0, untilExclusive = 100))
        assertEquals(0.07994707793193578, random.nextDouble())
    }

    @Test
    fun `initialises monthly structures with price histories and zeroed finances`() {
        val session = newSession(seed = 42)
        val monthly = session.monthly
        val bank = session.bank

        assertEquals(MonthlyStructures.MONTHS_COUNT, monthly.landHistory.size)
        assertEquals(MonthlyStructures.MONTHS_COUNT, monthly.oilHistory.size)
        monthly.landHistory.forEach { assertInRange(it, 200, 399) }
        monthly.oilHistory.forEach { assertInRange(it, 20, 39) }

        val nonMoneyZeros = listOf(
            bank.loanDue,
            bank.depositMaturity,
            bank.loanRates,
            bank.depositRates,
        )
        nonMoneyZeros.forEach { values ->
            assertEquals(BankState.MONTHS_COUNT, values.size)
            assertTrue(values.all { it == 0.0 })
        }

        val moneyZeros = listOf(bank.deposits, bank.loans)
        moneyZeros.forEach { values ->
            assertEquals(BankState.MONTHS_COUNT, values.size)
            values.forEach { value ->
                assertEquals(MoneyMath.of(0), value)
                assertEquals(MoneyMath.MONEY_SCALE, value.scale())
            }
        }
    }

    @Test
    fun `initialises notability and heating from first player notability`() {
        val session = newSession(seed = 7)
        val notability = session.player.notability

        // Точная нижняя граница формулы — 50000/9; диапазон AC-S4 округляет её до 5556.
        assertInRange(notability, 5_555.5, 11_112.0)
        assertTrue(session.world.heatingOilCost >= BigDecimal.ZERO)
        // Верхняя граница нестрогая: денежное значение округляется до копеек.
        assertTrue(session.world.heatingOilCost <= BigDecimal.valueOf(notability / 4.0))
    }

    @Test
    fun `initialises estate and player finances within reference ranges`() {
        val session = newSession(seed = 42)
        val player = session.player
        val estate = session.estate
        val world = session.world

        assertEquals("Игрок", player.name)
        assertInRange(estate.land, 50.0, 99.0)
        assertInRange(estate.oil, 150.0, 299.0)
        assertInRange(player.balance, 30_000, 79_500)
        assertTrue(estate.car.key in AssetKeyCatalog.carKeys.take(7))
        assertTrue(estate.house.key in AssetKeyCatalog.houseKeys.take(7))
        assertTrue(estate.car.value > BigDecimal.ZERO)
        assertTrue(estate.house.value > BigDecimal.ZERO)
        assertEquals(MoneyMath.of(0), session.bank.depositsTotal)
        assertEquals(MoneyMath.of(0), session.bank.loansTotal)
        assertEquals(MoneyMath.MONEY_SCALE, session.bank.depositsTotal.scale())
        assertEquals(MoneyMath.MONEY_SCALE, session.bank.loansTotal.scale())
        assertEquals(0, player.mafiaPercent)

        val balanceRoll = player.balance
            .subtract(BigDecimal.valueOf(estate.land).multiply(world.landPrice))
            .subtract(MoneyMath.of(20_000))
        assertInRange(balanceRoll, 0, 19_999)
    }

    @Test
    fun `takes estate car and house values from generated asset offers by catalog keys`() {
        val session = newSession(seed = 42)
        val estate = session.estate
        val carOffer = session.assetOffers.cars.single { offer -> offer.key == estate.car.key }
        val houseOffer = session.assetOffers.houses.single { offer -> offer.key == estate.house.key }

        assertEquals(carOffer.price, estate.car.value)
        assertEquals(houseOffer.price, estate.house.value)
        assertEquals(AssetKeyCatalog.carKey(2), estate.car.key)
        assertEquals(AssetKeyCatalog.houseKey(4), estate.house.key)
        assertTrue(estate.car.value > BigDecimal.ZERO)
        assertTrue(estate.house.value > BigDecimal.ZERO)
        assertEquals(MoneyMath.MONEY_SCALE, estate.car.value.scale())
        assertEquals(MoneyMath.MONEY_SCALE, estate.house.value.scale())
    }

    @Test
    fun `estate declares only nested assets and stock fields without numeric levels`() {
        // Карта «имя → тип»: фиксирует состав модели имущества и отсутствие числовых
        // уровней, текстовых полей или ссылок на UI (прецедент — `GameEventTest`).
        val estateFields = Estate::class.java.declaredFields.associate { field -> field.name to field.type }
        assertEquals(
            mapOf<String, Class<*>>(
                "car" to OwnedAsset::class.java,
                "house" to OwnedAsset::class.java,
                "oil" to Double::class.javaPrimitiveType!!,
                "land" to Double::class.javaPrimitiveType!!,
            ),
            estateFields,
        )
        assertTrue(estateFields.values.none { type -> type == Int::class.javaPrimitiveType })
        assertEquals(
            mapOf<String, Class<*>>(
                "key" to String::class.java,
                "value" to BigDecimal::class.java,
                "insurance" to AssetInsurance::class.java,
            ),
            OwnedAsset::class.java.declaredFields.associate { field -> field.name to field.type },
        )
    }

    @Test
    fun `player declares only passport and finance fields`() {
        // Имущество в игроке не дублируется: состав модели фиксируется целиком.
        assertEquals(
            mapOf<String, Class<*>>(
                "name" to String::class.java,
                "notability" to Double::class.javaPrimitiveType!!,
                "balance" to BigDecimal::class.java,
                "birthday" to LocalDate::class.java,
                "mafiaPercent" to Int::class.javaPrimitiveType!!,
            ),
            Player::class.java.declaredFields.associate { field -> field.name to field.type },
        )
    }

    @Test
    fun `normalises every migrated money value to money scale`() {
        val session = newSession(seed = 42)
        val world = session.world
        val estate = session.estate

        val moneyValues = listOf(
            world.landPrice,
            world.globalOilPrice,
            world.heatingOilCost,
            session.player.balance,
            estate.car.value,
            estate.house.value,
            session.bank.depositsTotal,
            session.bank.loansTotal,
        ) + world.landPriceHistory + world.oilPriceHistory +
            session.monthly.landHistory + session.monthly.oilHistory +
            session.bank.deposits + session.bank.loans +
            session.assetOffers.cars.map { it.price } + session.assetOffers.houses.map { it.price }

        moneyValues.forEach { value ->
            assertEquals(MoneyMath.MONEY_SCALE, value.scale(), "$value must have money scale")
        }
    }

    @Test
    fun `normalises zero and negative bank amounts to money scale`() {
        val bank = newSession(seed = 42).bank

        assertEquals(BigDecimal("0.00"), bank.depositsTotal)
        assertEquals(BigDecimal("0.00"), bank.loansTotal)

        val negative = MoneyMath.normalize(BigDecimal("-1200.005"))

        assertEquals(BigDecimal("-1200.01"), negative)
        assertEquals(MoneyMath.MONEY_SCALE, negative.scale())
    }

    @Test
    fun `keeps trunc behaviour of generated asset prices`() {
        val session = newSession(seed = 42)
        val offerPrices = session.assetOffers.cars.map { it.price } + session.assetOffers.houses.map { it.price }

        offerPrices.forEach { value ->
            val truncated = value.setScale(0, RoundingMode.DOWN)

            assertEquals(0, value.compareTo(truncated), "$value must be truncated to whole units")
        }

        // Эталон различия trunc и округления: сид 42.
        // Авто уровня 2 — формула даёт 17419.86…, дробная часть 0.86 (>= 0.5):
        // trunc → 17419.00, HALF_UP дал бы 17420.00.
        // Дом уровня 1 — 158692.73…, дробная часть 0.73 (>= 0.5):
        // trunc → 158692.00, HALF_UP дал бы 158693.00.
        assertEquals(BigDecimal("17419.00"), session.carPrice(2))
        assertEquals(BigDecimal("158692.00"), session.housePrice(1))
    }

    @Test
    fun `generates price tables once per player with expected number of draws`() {
        val random = RecordingRandomSource(seed = 42)

        val session = startNewGame("Игрок", StartGameConfig(), random)

        val threshold = maxOf(
            minOf((session.player.notability / 20.0).toInt() + 6, AssetKeyCatalog.LEVELS_COUNT),
            AssetKeyCatalog.carLevel(requireNotNull(session.estate.car.key)),
            AssetKeyCatalog.houseLevel(requireNotNull(session.estate.house.key)),
        )
        val levelDraws = (1..threshold).sumOf { if (it < 8) 4 else 5 }
        val notabilityAndHeatingDraws = 2

        assertEquals(notabilityAndHeatingDraws + levelDraws, random.doubleCalls)
    }

    @Test
    fun `initialises passport by honest calendar`() {
        val birthday = newSession(seed = 42).player.birthday

        assertEquals(LocalDate.of(2000, 1, 1).year, birthday.year)
        assertTrue(birthday.monthValue in 1..12)
        assertTrue(birthday.dayOfMonth in 1..daysInMonth(birthday.year, birthday.monthValue))
    }

    @Test
    fun `makes the thirty first day reachable`() {
        val birthdayWithThirtyFirstDay = (0L..1_000L)
            .map { newSession(seed = it) }
            .firstOrNull { it.player.birthday.dayOfMonth == 31 }

        assertTrue(birthdayWithThirtyFirstDay != null, "31-е число должно быть достижимо")
    }

    @Test
    fun `uses gregorian month lengths including leap february`() {
        assertEquals(31, daysInMonth(1999, 1))
        assertEquals(28, daysInMonth(1999, 2))
        assertEquals(29, daysInMonth(2000, 2))
        assertEquals(30, daysInMonth(1999, 4))
        assertEquals(31, daysInMonth(1999, 12))
    }

    @Test
    fun `starts party at 1 january 2000`() {
        assertEquals(GameSession.START_DATE, newSession(seed = 42).date)
        assertEquals(LocalDate.of(2000, 1, 1), newSession(seed = 42).date)
    }

    @Test
    fun `reproduces session for the same seed`() {
        assertEquals(newSession(seed = 42), newSession(seed = 42))
    }

    /**
     * Сценарий «Старт партии» (`game/world`): каждый ряд истории содержит ровно одну
     * запись, равную стартовой цене ряда, а текущая цена снимка равна этой записи.
     */
    @Test
    fun `starts every price history with a single entry equal to the drawn price`() {
        val world = newSession(seed = 42).world

        assertEquals(1, world.landPriceHistory.size)
        assertEquals(1, world.oilPriceHistory.size)
        assertEquals(listOf(world.landPrice), world.landPriceHistory)
        assertEquals(listOf(world.globalOilPrice), world.oilPriceHistory)
    }

    /**
     * Детерминизм стартового снимка: при равном источнике случайности равны и ряды
     * истории цен, а не только остальные поля сессии.
     */
    @Test
    fun `reproduces start price histories for the same seed`() {
        val first = newSession(seed = 42).world
        val second = newSession(seed = 42).world

        assertEquals(first.landPriceHistory, second.landPriceHistory)
        assertEquals(first.oilPriceHistory, second.oilPriceHistory)
    }

    @Test
    fun `rejects invalid name before any random draw`() {
        listOf("", "   ", "a".repeat(PlayerName.MAX_LENGTH + 1)).forEach { invalidName ->
            val random = RecordingRandomSource(seed = 42)

            assertFailsWith<IllegalArgumentException> {
                startNewGame(invalidName, StartGameConfig(), random)
            }

            assertTrue(random.intCalls.isEmpty(), "no integer draws expected for '$invalidName'")
            assertEquals(0, random.doubleCalls, "no real draws expected for '$invalidName'")
        }
    }

    @Test
    fun `accepts names with length up to ten characters`() {
        val name = "a".repeat(PlayerName.MAX_LENGTH)

        assertEquals(name, startNewGame(name, StartGameConfig(), SeededRandomSource(42)).player.name)
    }

    @Test
    fun `initialises zero bank state without extra random draws`() {
        val random = RecordingRandomSource(seed = 42)

        val bank = startNewGame("Игрок", StartGameConfig(), random).bank

        assertEquals(MoneyMath.of(0), bank.depositsTotal)
        assertEquals(MoneyMath.of(0), bank.loansTotal)
        assertEquals(MoneyMath.MONEY_SCALE, bank.depositsTotal.scale())
        assertEquals(MoneyMath.MONEY_SCALE, bank.loansTotal.scale())

        (bank.deposits + bank.loans).forEach { value ->
            assertEquals(MoneyMath.of(0), value)
            assertEquals(MoneyMath.MONEY_SCALE, value.scale())
        }
        (bank.loanRates + bank.depositRates + bank.depositMaturity + bank.loanDue).forEach { value ->
            assertEquals(0.0, value)
        }

        val monthlySizes = listOf(
            bank.deposits.size,
            bank.loans.size,
            bank.loanRates.size,
            bank.depositRates.size,
            bank.depositMaturity.size,
            bank.loanDue.size,
        )
        assertEquals(List(6) { BankState.MONTHS_COUNT }, monthlySizes)

        // Создание банковского состояния не добавило целочисленных розыгрышей:
        // стартовый сценарий эталона — 40 обращений `nextInt` (мир 4, истории цен 24,
        // глобальные параметры 5, активы 5, паспорт 2).
        assertEquals(START_INT_DRAWS, random.intCalls.size)
    }

    @Test
    fun `keeps positive current house price at start for degenerate zero price draw`() {
        val session = startNewGame("Игрок", StartGameConfig(), ZeroDoubleRandomSource(seed = 42))
        val estate = session.estate
        val houseKey = requireNotNull(estate.house.key)
        val houseOffer = session.assetOffers.houses.single { offer -> offer.key == houseKey }
        val carKey = requireNotNull(estate.car.key)
        val carOffer = session.assetOffers.cars.single { offer -> offer.key == carKey }

        assertEquals(MoneyMath.MIN_PRICE, houseOffer.price)
        assertEquals(houseOffer.price, estate.house.value)
        assertTrue(estate.house.value >= MoneyMath.MIN_PRICE)
        assertTrue(session.assetOffers.houses.all { offer -> offer.price >= MoneyMath.MIN_PRICE })
        assertEquals(carOffer.price, estate.car.value)
        assertTrue(estate.car.value >= MoneyMath.MIN_PRICE)
        assertTrue(session.assetOffers.cars.all { offer -> offer.price >= MoneyMath.MIN_PRICE })
    }

    @Test
    fun `reproduces bank state and full session for the same seed`() {
        val first = newSession(seed = 42)
        val second = newSession(seed = 42)

        assertEquals(first.bank, second.bank)
        assertEquals(first, second)
    }

    @Test
    fun `keeps reference start values of world parameters and price histories`() {
        val session = newSession(seed = 42)

        assertEquals(16, session.world.creditInterest)
        assertEquals(15, session.world.debtInterest)
        assertEquals(BigDecimal("341.00"), session.world.landPrice)
        assertEquals(BigDecimal("22.00"), session.world.globalOilPrice)
        assertEquals(3.0, session.world.incomeTaxRate)
        assertEquals(
            listOf(269, 252, 279, 258, 344, 226, 369, 210, 350, 345, 316, 216).map { MoneyMath.of(it) },
            session.monthly.landHistory,
        )
        assertEquals(
            listOf(27, 27, 23, 38, 20, 33, 27, 31, 39, 22, 36, 21).map { MoneyMath.of(it) },
            session.monthly.oilHistory,
        )
    }

    private fun newSession(seed: Long): GameSession =
        startNewGame("Игрок", StartGameConfig(), SeededRandomSource(seed))

    private fun GameSession.carPrice(level: Int): BigDecimal =
        assetOffers.cars.single { offer -> offer.key == AssetKeyCatalog.carKey(level) }.price

    private fun GameSession.housePrice(level: Int): BigDecimal =
        assetOffers.houses.single { offer -> offer.key == AssetKeyCatalog.houseKey(level) }.price

    private fun assertInRange(value: Double, min: Double, max: Double) {
        assertTrue(value in min..max, "$value is out of [$min..$max]")
    }

    private fun assertInRange(value: BigDecimal, min: Int, max: Int) {
        assertInRange(value, MoneyMath.of(min), MoneyMath.of(max))
    }

    private fun assertInRange(value: BigDecimal, min: BigDecimal, max: BigDecimal) {
        assertTrue(value >= min && value <= max, "$value is out of [$min..$max]")
    }
}

/** Целочисленных розыгрышей в стартовом сценарии эталона (`reverse/STATE_7.48.md` §8.1.0). */
private const val START_INT_DRAWS: Int = 40

/** Дробных розыгрышей старта: заметность, отопление и таблица стоимостей уровней. */
private const val START_DOUBLE_DRAWS: Int = 50

private class RecordingRandomSource(seed: Long) : RandomSource {

    private val delegate = SeededRandomSource(seed)

    val intCalls: MutableList<Pair<Int, Int>> = mutableListOf()

    var doubleCalls: Int = 0
        private set

    val intResults: MutableList<Int> = mutableListOf()

    override fun nextInt(fromInclusive: Int, untilExclusive: Int): Int {
        intCalls += fromInclusive to untilExclusive
        val value = delegate.nextInt(fromInclusive, untilExclusive)
        intResults += value
        return value
    }

    override fun nextDouble(): Double {
        doubleCalls += 1
        return delegate.nextDouble()
    }
}

/**
 * Возвращает разные значения на каждый вызов в диапазонах, где эталон требует
 * независимых розыгрышей: `(0, 10)` — ставки, `(0, 50)` — земля, выплаты и страховка.
 */
/** Дробные розыгрыши равны нулю: вырожденный случай нулевой цены дома до округления. */
private class ZeroDoubleRandomSource(seed: Long) : RandomSource {

    private val delegate = SeededRandomSource(seed)

    override fun nextInt(fromInclusive: Int, untilExclusive: Int): Int =
        delegate.nextInt(fromInclusive, untilExclusive)

    override fun nextDouble(): Double = 0.0
}

private class SeparateDrawsRandomSource(seed: Long) : RandomSource {

    private val delegate = SeededRandomSource(seed)

    private var interestCalls: Int = 0
    private var payoutCalls: Int = 0

    override fun nextInt(fromInclusive: Int, untilExclusive: Int): Int {
        if (fromInclusive == 0 && untilExclusive == 10) {
            return interestCalls++
        }
        if (fromInclusive == 0 && untilExclusive == 50) {
            return payoutCalls++
        }
        return delegate.nextInt(fromInclusive, untilExclusive)
    }

    override fun nextDouble(): Double = delegate.nextDouble()
}
